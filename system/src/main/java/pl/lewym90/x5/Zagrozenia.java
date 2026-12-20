package pl.lewym90.x5;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Baza fotoradarów, odcinkowych pomiarów i kamer na czerwonym (od 1.10) – ta sama co w nawigacji: pliki, które nawigacja
 * buduje co noc (OpenStreetMap + oficjalne źródła GITD/CANARD + własne poprawki), plus zgłoszenia z radia.
 * Radio trzyma kopię w pamięci, więc działa bez internetu; odświeża ją raz na dobę, gdy ma internet, i przy pobraniu mapy.
 * Scalanie jak w nawigacji (js/hazards.js mergeSources): to samo urządzenie z dwóch źródeł bywa do ~120 m obok.
 */
final class Zagrozenia {
    private Zagrozenia() {}

    static final String ADRES = "https://raw.githubusercontent.com/lewym90/nawigacja/main/data/";
    static final String[] PLIKI = { "hazards.osm.json", "hazards.gitd.json", "hazards.local.json" };
    static final int FOTORADAR = 0, CZERWONE = 1, ODCINEK = 2;   // ODCINEK: punkt odcinkowego bez pary (tylko ostrzeżenie)

    static final class Punkt {
        String id, zrodlo;
        int typ, limit;            // limit 0 = nieznany
        double lat, lon;
        float kier = Float.NaN;    // kierunek z OSM (stopnie), NaN = brak
        long zgloszono;            // > 0: zgłoszenie z radia
    }

    static final class Odcinek {
        String id, zrodlo;
        double aLat, aLon, bLat, bLon;
        int limit;
        boolean obie;              // GITD nie podaje kierunku – mierzy w obie strony
    }

    private static volatile Punkt[] punkty = new Punkt[0];
    private static volatile Odcinek[] odcinki = new Odcinek[0];
    private static volatile Map<Long, List<Punkt>> siatka = new HashMap<>();
    private static volatile boolean wczytane = false;
    static volatile String blad = null;
    static volatile boolean pobiera = false;

    static File katalog(Context c) { File d = new File(c.getFilesDir(), "fotoradary"); d.mkdirs(); return d; }
    private static File zgloszenia(Context c) { return new File(katalog(c), "zgloszenia.json"); }

    static int ileFotoradarow() { int n = 0; for (Punkt p : punkty) if (p.typ != CZERWONE) n++; return n; }
    static int ileCzerwonych() { int n = 0; for (Punkt p : punkty) if (p.typ == CZERWONE) n++; return n; }
    static int ileOdcinkow() { return odcinki.length; }
    static boolean jest() { return punkty.length + odcinki.length > 0; }
    static Odcinek[] odcinki() { return odcinki; }

    /** „z 20.12, 1287 urządzeń” – do Ustawień. */
    static String opis(Context c) {
        long t = Motyw.prefs(c).getLong("fr_pobrane", 0);
        if (!wczytane) wczytaj(c);
        if (!jest()) return t == 0 ? "jeszcze nie pobrane – potrzebny raz internet" : "brak danych";
        return ileFotoradarow() + " fotoradarów, " + ileOdcinkow() + " odcinkowych, " + ileCzerwonych() + " kamer na czerwonym"
                + (t > 0 ? " · z " + new SimpleDateFormat("d.MM", Locale.ROOT).format(new Date(t)) : "");
    }

    // ================================================================== zapytania
    private static long komorka(double lat, double lon) { return ((long) Math.floor(lat * 100) << 32) ^ ((long) Math.floor(lon * 100) + 100000L); }

    /** Punkty do promM metrów od miejsca (siatka 0,01°). */
    static List<Punkt> wPoblizu(double lat, double lon, double promM) {
        List<Punkt> w = new ArrayList<>();
        Map<Long, List<Punkt>> s = siatka;
        int dy = (int) Math.ceil(promM / 1100.0), dx = (int) Math.ceil(promM / (1110.0 * Math.max(0.2, Math.cos(Math.toRadians(lat)))));
        int y0 = (int) Math.floor(lat * 100), x0 = (int) Math.floor(lon * 100);
        for (int y = y0 - dy; y <= y0 + dy; y++) for (int x = x0 - dx; x <= x0 + dx; x++) {
            List<Punkt> l = s.get(((long) y << 32) ^ (x + 100000L));
            if (l == null) continue;
            for (Punkt p : l) if (odl(lat, lon, p.lat, p.lon) <= promM) w.add(p);
        }
        return w;
    }

    static double odl(double la1, double lo1, double la2, double lo2) {
        double r = Math.PI / 180, dla = (la2 - la1) * r, dlo = (lo2 - lo1) * r;
        double a = Math.sin(dla / 2) * Math.sin(dla / 2) + Math.cos(la1 * r) * Math.cos(la2 * r) * Math.sin(dlo / 2) * Math.sin(dlo / 2);
        return 2 * 6371000 * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    static float namiar(double la1, double lo1, double la2, double lo2) {
        double r = Math.PI / 180, y = Math.sin((lo2 - lo1) * r) * Math.cos(la2 * r);
        double x = Math.cos(la1 * r) * Math.sin(la2 * r) - Math.sin(la1 * r) * Math.cos(la2 * r) * Math.cos((lo2 - lo1) * r);
        return (float) ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360);
    }

    // ================================================================== wczytanie i scalenie
    static synchronized void wczytaj(Context c) {
        wczytane = true;
        try {
            File d = katalog(c);
            JSONObject osm = czytaj(new File(d, PLIKI[0])), gitd = czytaj(new File(d, PLIKI[1])), local = czytaj(new File(d, PLIKI[2]));
            JSONArray zg = null;
            File z = zgloszenia(c);
            if (z.exists()) try { zg = new JSONArray(tekst(z)); } catch (Throwable ignored) { }
            ustaw(scal(new JSONObject[] { osm, gitd }, local, zg));
        } catch (Throwable e) { blad = SerwerX5.opis(e); }
    }

    private static void ustaw(Object[] w) {
        @SuppressWarnings("unchecked") List<Punkt> p = (List<Punkt>) w[0];
        @SuppressWarnings("unchecked") List<Odcinek> o = (List<Odcinek>) w[1];
        Map<Long, List<Punkt>> s = new HashMap<>();
        for (Punkt x : p) { long k = komorka(x.lat, x.lon); List<Punkt> l = s.get(k); if (l == null) s.put(k, l = new ArrayList<>()); l.add(x); }
        punkty = p.toArray(new Punkt[0]);
        odcinki = o.toArray(new Odcinek[0]);
        siatka = s;
    }

    private static JSONObject czytaj(File f) {
        if (!f.exists() || f.length() < 2) return null;
        try { return new JSONObject(tekst(f)); } catch (Throwable e) { return null; }
    }

    /** Scalenie warstw (pierwsza wygrywa, z kolejnych dopełniamy limit i kierunek), potem własne poprawki i zgłoszenia. */
    static Object[] scal(JSONObject[] warstwy, JSONObject local, JSONArray zgloszenia) {
        List<Punkt> pk = new ArrayList<>();
        List<Odcinek> od = new ArrayList<>();
        Map<Long, List<Punkt>> kom = new HashMap<>();
        Set<String> id = new HashSet<>();
        for (JSONObject w : warstwy) {
            if (w == null) continue;
            JSONArray cam = w.optJSONArray("cameras");
            if (cam != null) for (int i = 0; i < cam.length(); i++) {
                Punkt c = punkt(cam.optJSONObject(i));
                if (c == null || id.contains(c.id)) continue;
                Punkt dup = null;
                long cy = (long) Math.floor(c.lat * 500), cx = (long) Math.floor(c.lon * 500);
                for (long dx = -1; dx <= 1 && dup == null; dx++) for (long dy = -1; dy <= 1 && dup == null; dy++) {
                    List<Punkt> l = kom.get(((cy + dy) << 32) ^ (cx + dx + 1_000_000L));
                    if (l != null) for (Punkt o : l)
                        if ((o.typ == CZERWONE) == (c.typ == CZERWONE) && odl(o.lat, o.lon, c.lat, c.lon) <= (o.zrodlo.equals(c.zrodlo) ? 40 : 120)) { dup = o; break; }
                }
                if (dup != null) {
                    if (dup.limit == 0 && c.limit > 0) dup.limit = c.limit;
                    if (Float.isNaN(dup.kier) && !Float.isNaN(c.kier)) dup.kier = c.kier;
                    continue;
                }
                id.add(c.id);
                pk.add(c);
                long k = (cy << 32) ^ (cx + 1_000_000L);
                List<Punkt> l = kom.get(k); if (l == null) kom.put(k, l = new ArrayList<>()); l.add(c);
            }
            JSONArray sec = w.optJSONArray("sections");
            if (sec != null) for (int i = 0; i < sec.length(); i++) {
                Odcinek s = odcinek(sec.optJSONObject(i));
                if (s == null || id.contains(s.id)) continue;
                Odcinek dup = null;
                for (Odcinek o : od) {
                    double tol = o.zrodlo.equals(s.zrodlo) ? 150 : 400;
                    boolean wprost = odl(o.aLat, o.aLon, s.aLat, s.aLon) <= tol && odl(o.bLat, o.bLon, s.bLat, s.bLon) <= tol;
                    boolean odwr = (o.obie || s.obie) && odl(o.aLat, o.aLon, s.bLat, s.bLon) <= tol && odl(o.bLat, o.bLon, s.aLat, s.aLon) <= tol;
                    if (wprost || odwr) { dup = o; break; }
                }
                if (dup != null) { if (dup.limit == 0 && s.limit > 0) dup.limit = s.limit; if (s.obie) dup.obie = true; continue; }
                id.add(s.id);
                od.add(s);
            }
        }
        // własne poprawki z nawigacji: wycisz, nadpisz, dodaj
        if (local != null) {
            Set<String> cisza = new HashSet<>();
            JSONArray sp = local.optJSONArray("suppress");
            if (sp != null) for (int i = 0; i < sp.length(); i++) cisza.add(sp.optString(i));
            if (!cisza.isEmpty()) {
                for (int i = pk.size() - 1; i >= 0; i--) if (cisza.contains(pk.get(i).id)) pk.remove(i);
                for (int i = od.size() - 1; i >= 0; i--) if (cisza.contains(od.get(i).id)) od.remove(i);
            }
            JSONArray lc = local.optJSONArray("cameras");
            if (lc != null) for (int i = 0; i < lc.length(); i++) {
                Punkt c = punkt(lc.optJSONObject(i));
                if (c == null) continue;
                c.zrodlo = "own";
                for (int j = pk.size() - 1; j >= 0; j--) if (pk.get(j).id.equals(c.id)) pk.remove(j);
                pk.add(c);
            }
            JSONArray ls = local.optJSONArray("sections");
            if (ls != null) for (int i = 0; i < ls.length(); i++) {
                Odcinek s = odcinek(ls.optJSONObject(i));
                if (s == null) continue;
                s.zrodlo = "own";
                for (int j = od.size() - 1; j >= 0; j--) if (od.get(j).id.equals(s.id)) od.remove(j);
                od.add(s);
            }
        }
        // zgłoszenia z tego radia
        if (zgloszenia != null) for (int i = 0; i < zgloszenia.length(); i++) {
            Punkt c = punkt(zgloszenia.optJSONObject(i));
            if (c == null) continue;
            c.zrodlo = "x5";
            c.zgloszono = zgloszenia.optJSONObject(i).optLong("t", 1);
            pk.add(c);
        }
        return new Object[] { pk, od };
    }

    private static Punkt punkt(JSONObject o) {
        if (o == null) return null;
        Punkt p = new Punkt();
        p.id = o.optString("id", "");
        p.zrodlo = o.optString("source", "?");
        String t = o.optString("type", "camera");
        p.typ = "redlight".equals(t) ? CZERWONE : "section".equals(t) ? ODCINEK : FOTORADAR;
        p.lat = o.optDouble("lat", Double.NaN);
        p.lon = o.optDouble("lng", o.optDouble("lon", Double.NaN));
        p.limit = o.isNull("limit") ? 0 : o.optInt("limit", 0);
        if (p.limit < 20 || p.limit > 140) p.limit = 0;
        if (!o.isNull("dir") && o.has("dir")) { double k = o.optDouble("dir", Double.NaN); if (!Double.isNaN(k)) p.kier = (float) k; }
        if (Double.isNaN(p.lat) || Double.isNaN(p.lon) || p.id.isEmpty()) return null;
        return p;
    }

    private static Odcinek odcinek(JSONObject o) {
        if (o == null) return null;
        JSONArray a = o.optJSONArray("start"), b = o.optJSONArray("end");
        if (a == null || b == null || a.length() < 2 || b.length() < 2) return null;
        Odcinek s = new Odcinek();
        s.id = o.optString("id", "");
        s.zrodlo = o.optString("source", "?");
        s.aLon = a.optDouble(0); s.aLat = a.optDouble(1); s.bLon = b.optDouble(0); s.bLat = b.optDouble(1);
        s.limit = o.isNull("limit") ? 0 : o.optInt("limit", 0);
        s.obie = o.optBoolean("bidir", false) || "gitd".equals(s.zrodlo);
        if (s.id.isEmpty() || odl(s.aLat, s.aLon, s.bLat, s.bLon) < 150) return null;
        return s;
    }

    // ================================================================== pobieranie
    /** Raz na dobę, gdy jest internet (sila = od razu, np. po pobraniu mapy albo z Ustawień). */
    static void pobierzWTle(Context c, boolean sila) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        long t = Motyw.prefs(a).getLong("fr_proba", 0);
        if (pobiera || (!sila && System.currentTimeMillis() - t < 20 * 3600_000L)) return;
        if ("robolectric".equals(android.os.Build.FINGERPRINT)) return;
        pobiera = true;
        Motyw.prefs(a).edit().putLong("fr_proba", System.currentTimeMillis()).apply();
        new Thread(() -> {
            try { pobierz(a); blad = null; }
            catch (Throwable e) { blad = SerwerX5.opis(e); Motyw.prefs(a).edit().putLong("fr_proba", System.currentTimeMillis() - 19 * 3600_000L).apply(); }   // spróbuj znowu za godzinę
            pobiera = false;
            Komunikaty.pobierzGlosy(a);
        }, "x5-fotoradary").start();
    }

    /** Pobiera pliki (nowy plik zastępuje stary tylko, gdy jest poprawnym JSON-em z danymi). */
    static void pobierz(Context c) throws Exception {
        File d = katalog(c);
        int ok = 0;
        Exception ost = null;
        for (String n : PLIKI) {
            try {
                byte[] b = http(ADRES + n);
                JSONObject j = new JSONObject(new String(b, StandardCharsets.UTF_8));
                boolean lokalny = n.contains("local");
                int ile = (j.optJSONArray("cameras") == null ? 0 : j.optJSONArray("cameras").length()) + (j.optJSONArray("sections") == null ? 0 : j.optJSONArray("sections").length());
                if (!lokalny && ile < 20) throw new IllegalStateException(n + ": za mało danych");
                File tmp = new File(d, n + ".tmp");
                try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
                if (!tmp.renameTo(new File(d, n))) throw new IllegalStateException("zapis " + n);
                ok++;
            } catch (Exception e) { ost = e; }
        }
        if (ok == 0) throw ost != null ? ost : new IllegalStateException("brak danych");
        Motyw.prefs(c).edit().putLong("fr_pobrane", System.currentTimeMillis()).apply();
        wczytaj(c);
        wyslijZgloszenia(c);
    }

    static byte[] http(String adres) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres).openConnection();
        k.setConnectTimeout(15000); k.setReadTimeout(60000);
        k.setRequestProperty("User-Agent", "X5System/" + BuildConfig.VERSION_NAME);
        int kod = k.getResponseCode();
        if (kod != 200) throw new IllegalStateException("HTTP " + kod);
        try (InputStream in = k.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    static String tekst(File f) throws Exception {
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            for (int n; (n = in.read(buf)) > 0; ) o.write(buf, 0, n);
            return new String(o.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ================================================================== zgłoszenia z radia
    /** Fotoradar tam, gdzie jest auto (kierunek jazdy, limit, jeśli znany). Zwraca id – do cofnięcia. */
    static synchronized String zglos(Context c, double lat, double lon, float kurs, int limit) {
        String id = "x5:" + System.currentTimeMillis();
        try {
            File f = zgloszenia(c);
            JSONArray a = f.exists() ? new JSONArray(tekst(f)) : new JSONArray();
            JSONObject o = new JSONObject().put("id", id).put("type", "camera").put("lat", Math.round(lat * 1e6) / 1e6).put("lng", Math.round(lon * 1e6) / 1e6)
                    .put("t", System.currentTimeMillis()).put("wyslane", false);
            if (!Float.isNaN(kurs)) o.put("dir", Math.round(kurs));
            if (limit >= 20 && limit <= 140) o.put("limit", limit);
            a.put(o);
            zapisz(f, a);
        } catch (Throwable e) { blad = SerwerX5.opis(e); }
        wczytaj(c);
        final Context ac = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        new Thread(() -> wyslijZgloszenia(ac), "x5-zglos").start();
        return id;
    }

    static synchronized void cofnij(Context c, String id) {
        try {
            File f = zgloszenia(c);
            if (!f.exists()) return;
            JSONArray a = new JSONArray(tekst(f)), n = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!id.equals(a.optJSONObject(i).optString("id"))) n.put(a.optJSONObject(i));
            zapisz(f, n);
        } catch (Throwable ignored) { }
        wczytaj(c);
    }

    private static void zapisz(File f, JSONArray a) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(a.toString().getBytes(StandardCharsets.UTF_8)); }
        if (!tmp.renameTo(f)) throw new IllegalStateException("zapis zgłoszeń");
    }

    /** Niewysłane zgłoszenia na Serwer X5 (gdy radio jest z nim połączone) – trafiają też do nawigacji. */
    static void wyslijZgloszenia(Context c) {
        if (!SerwerX5.polaczony(c)) return;
        try {
            File f = zgloszenia(c);
            if (!f.exists()) return;
            JSONArray a;
            synchronized (Zagrozenia.class) { a = new JSONArray(tekst(f)); }
            JSONArray nowe = new JSONArray();
            for (int i = 0; i < a.length(); i++) if (!a.optJSONObject(i).optBoolean("wyslane")) nowe.put(a.optJSONObject(i));
            if (nowe.length() == 0) return;
            String[] r = SerwerX5.json(c, "/zgloszenia", new JSONObject().put("zgloszenia", nowe).toString());
            if (!"200".equals(r[0])) return;
            synchronized (Zagrozenia.class) {
                JSONArray b = new JSONArray(tekst(f));
                Set<String> w = new HashSet<>();
                for (int i = 0; i < nowe.length(); i++) w.add(nowe.optJSONObject(i).optString("id"));
                for (int i = 0; i < b.length(); i++) if (w.contains(b.optJSONObject(i).optString("id"))) b.optJSONObject(i).put("wyslane", true);
                zapisz(f, b);
            }
        } catch (Throwable ignored) { }
    }

    /** Do testów: dane prosto z JSON-ów. */
    static void ustawDoTestu(JSONObject[] warstwy, JSONObject local, JSONArray zg) { ustaw(scal(warstwy, local, zg)); wczytane = true; }
}
