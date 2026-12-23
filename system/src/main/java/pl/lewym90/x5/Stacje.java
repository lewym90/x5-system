package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Stacje radiowe (od 1.22): katalog (assets/radio/stacje.json: nazwy, RDS, strumienie; nadajniki Lublina i Krakowa), rozpoznawanie po RDS,
 * ulubione, to, co radio samo usłyszało w trasie, logo i adresy strumieni z Radio Browser (darmowy, bez konta).
 * Ulubiona to STACJA, nie częstotliwość: w Lublinie RMF FM to 89,3, w Krakowie to samo stuknięcie włączy 96,0.
 */
final class Stacje {
    static final class Stacja {
        String id, nazwa, kafel; int f;                      // f = częstotliwość ×100 (8930) tam, gdzie teraz jesteśmy; 0 = tu tylko przez internet
        int sila;                                            // 3 duży nadajnik, 2 miejski, 1 daleki, 0 usłyszana w trasie
        final List<String> rds = new ArrayList<>(), szukaj = new ArrayList<>(), url = new ArrayList<>();
        String logo = "";
        boolean znana() { return !id.startsWith("#"); }
        boolean internet() { return znana() && (!url.isEmpty() || !szukaj.isEmpty()); }
    }
    private static final class Region { String n; double lat, lon; final List<int[]> fm = new ArrayList<>(); final List<String> id = new ArrayList<>(); }
    /** Ostatni pomiar odbioru: częstotliwość → {jakość 1–5, chwila}. */
    static final class Pomiar { int jakosc; long t; double lat, lon; String nazwa = ""; }

    static final int ILE_ULUBIONYCH = 7;
    private static final String P_ULUB = "radio_ulubione", P_POM = "radio_pomiary";
    private static final double PROMIEN = 60_000;            // tak daleko od miasta lista jego nadajników ma sens
    private static final List<Stacja> KATALOG = new ArrayList<>();
    private static final List<Region> REGIONY = new ArrayList<>();
    static volatile double lat = Double.NaN, lon = Double.NaN;
    private static Region region;
    private static double rLat = Double.NaN, rLon;

    private Stacje() { }

    static synchronized void wczytaj(Context c) {
        if (!KATALOG.isEmpty()) return;
        try (InputStream in = c.getAssets().open("radio/stacje.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            JSONObject j = new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8));
            JSONArray a = j.getJSONArray("stacje");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i); Stacja s = new Stacja();
                s.id = x.getString("id"); s.nazwa = x.getString("n"); s.kafel = x.getString("k").replace('|', '\n'); s.logo = x.optString("logo");
                lista(x.getJSONArray("rds"), s.rds); lista(x.getJSONArray("szukaj"), s.szukaj); lista(x.getJSONArray("url"), s.url);
                KATALOG.add(s);
            }
            a = j.getJSONArray("regiony");
            for (int i = 0; i < a.length(); i++) {
                JSONObject x = a.getJSONObject(i); Region r = new Region();
                r.n = x.getString("n"); r.lat = x.getDouble("lat"); r.lon = x.getDouble("lon");
                JSONArray f = x.getJSONArray("fm");
                for (int k = 0; k < f.length(); k++) { JSONArray w = f.getJSONArray(k); r.fm.add(new int[] { w.getInt(0), w.getInt(2) }); r.id.add(w.getString(1)); }
                REGIONY.add(r);
            }
        } catch (Exception e) { throw new IllegalStateException("radio/stacje.json", e); }
        // gdzie byliśmy ostatnio – zanim GPS złapie pozycję po odpaleniu
        String[] g = Motyw.prefs(c).getString("radio_miejsce", "").split(";");
        if (Double.isNaN(lat) && g.length == 2) try { lat = Double.parseDouble(g[0]); lon = Double.parseDouble(g[1]); } catch (NumberFormatException ignored) { }
    }

    private static void lista(JSONArray a, List<String> l) throws Exception { for (int i = 0; i < a.length(); i++) l.add(a.getString(i)); }

    /** Pozycja z GPS. Zwraca true, gdy zmienił się region (inne częstotliwości ulubionych). */
    static synchronized boolean pozycja(Context c, double la, double lo) {
        lat = la; lon = lo;
        if (!Double.isNaN(rLat) && Zagrozenia.odl(rLat, rLon, la, lo) < 3000) return false;
        rLat = la; rLon = lo;
        Motyw.prefs(c).edit().putString("radio_miejsce", String.format(Locale.ROOT, "%.3f;%.3f", la, lo)).apply();
        Region r = szukajRegionu();
        boolean zm = r != region; region = r;
        return zm;
    }

    private static Region szukajRegionu() {
        if (Double.isNaN(lat)) return null;
        Region n = null; double d0 = PROMIEN;
        for (Region r : REGIONY) { double d = Zagrozenia.odl(r.lat, r.lon, lat, lon); if (d < d0) { d0 = d; n = r; } }
        return n;
    }
    private static Region region() { if (region == null) region = szukajRegionu(); return region; }
    static synchronized String miasto() { Region r = region(); return r == null ? null : r.n; }
    /** Testy i zmiana miejsca. */
    static synchronized void zapomnijMiejsce() { lat = Double.NaN; rLat = Double.NaN; region = null; }

    static Stacja katalog(String id) { for (Stacja s : KATALOG) if (s.id.equals(id)) return s; return null; }

    static Stacja katalogDo(Context c, String id) { wczytaj(c); return katalog(id); }

    private static Stacja kopia(Stacja k, int f, int sila) {
        Stacja s = new Stacja(); s.id = k.id; s.nazwa = k.nazwa; s.kafel = k.kafel; s.logo = k.logo; s.f = f; s.sila = sila;
        s.rds.addAll(k.rds); s.szukaj.addAll(k.szukaj); s.url.addAll(k.url);
        return s;
    }

    static String mhz(int f) { return String.format(Locale.ROOT, f % 10 == 0 ? "%.1f" : "%.2f", f / 100.0).replace('.', ','); }

    /** Stacja nieznana katalogowi: nazwa z RDS albo sama częstotliwość. */
    static Stacja nieznana(int f, String ps) {
        Stacja s = new Stacja(); String n = ps == null ? "" : ps.trim();
        s.id = "#" + f; s.f = f; s.nazwa = n.isEmpty() ? "Stacja " + mhz(f) : n; s.kafel = n.isEmpty() ? mhz(f) : n.replace(' ', '\n');
        return s;
    }

    // ================================================================== rozpoznawanie
    static String klucz(String ps) {
        return ps == null ? "" : Normalizer.normalize(ps.toLowerCase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD).replaceAll("[^a-z0-9]", "");
    }

    /** Która stacja nadaje pod tą nazwą RDS (nazwy bywają przewijane: „Zlote”, „Przeboje”). */
    static Stacja poRds(String ps) {
        String k = klucz(ps);
        if (k.length() < 3) return null;
        for (Stacja s : KATALOG) for (String w : s.rds) if (w.endsWith("*") ? k.startsWith(w.substring(0, w.length() - 1)) : k.equals(w)) return s;
        return null;
    }

    /** Stacja na częstotliwości: najpierw RDS, potem wykaz nadajników okolicy, potem to, co X5 już tu słyszał, na końcu sama liczba. */
    static Stacja stacja(Context c, int f, List<String> ps) {
        Region r = region(); Stacja wyk = null;
        if (r != null) for (int i = 0; i < r.fm.size(); i++) if (Math.abs(r.fm.get(i)[0] - f) <= 5) { Stacja k = katalog(r.id.get(i)); if (k != null) wyk = kopia(k, f, r.fm.get(i)[1]); }
        if (ps != null) for (int i = ps.size() - 1; i >= 0; i--) { Stacja k = poRds(ps.get(i)); if (k != null) return kopia(k, f, wyk != null && wyk.id.equals(k.id) ? wyk.sila : 0); }
        if (wyk != null) return wyk;
        Pomiar p = pomiar(c, f);
        if (p != null && !p.nazwa.isEmpty()) { Stacja k = poRds(p.nazwa); return k != null ? kopia(k, f, 0) : nieznana(f, p.nazwa); }
        return nieznana(f, ps == null || ps.isEmpty() ? "" : ps.get(ps.size() - 1));
    }

    /** Najlepsza częstotliwość stacji w okolicy; 0 = tu jej nie ma na FM. */
    static int czestotliwosc(Context c, String id) {
        int naj = 0, s0 = -1;
        for (Stacja s : wOkolicy(c)) {
            if (!s.id.equals(id)) continue;
            Pomiar p = pomiar(c, s.f);
            int w = s.sila * 10 + (p == null ? 0 : p.jakosc * 4);
            if (w > s0) { s0 = w; naj = s.f; }
        }
        return naj;
    }

    /** Wszystkie stacje w okolicy: wykaz nadajników + usłyszane; najlepiej odbierane najpierw. */
    static List<Stacja> wOkolicy(Context c) {
        List<Stacja> l = new ArrayList<>(); Set<Integer> byly = new HashSet<>();
        Region r = region();
        if (r != null) for (int i = 0; i < r.fm.size(); i++) { Stacja k = katalog(r.id.get(i)); if (k == null) continue; l.add(kopia(k, r.fm.get(i)[0], r.fm.get(i)[1])); byly.add(r.fm.get(i)[0]); }
        for (Map.Entry<Integer, Pomiar> e : pomiary(c).entrySet()) {
            Pomiar p = e.getValue(); int f = e.getKey();
            if (p.jakosc < 2 || !blisko(p)) continue;
            boolean jest = false; for (int b : byly) if (Math.abs(b - f) <= 5) jest = true;
            if (jest || p.nazwa.isEmpty()) continue;
            Stacja k = poRds(p.nazwa); l.add(k != null ? kopia(k, f, 0) : nieznana(f, p.nazwa));
        }
        final Map<Stacja, Integer> w = new HashMap<>();
        for (Stacja s : l) { Pomiar p = pomiar(c, s.f); w.put(s, p == null ? s.sila * 10 + 5 : p.jakosc * 10 + s.sila); }
        Collections.sort(l, (a, b) -> { int x = Integer.compare(w.get(b), w.get(a)); return x != 0 ? x : Integer.compare(a.f, b.f); });
        return l;
    }

    // ================================================================== pomiary odbioru
    private static Map<Integer, Pomiar> pomiary;
    private static boolean blisko(Pomiar p) { return Double.isNaN(lat) || Zagrozenia.odl(p.lat, p.lon, lat, lon) < 30_000; }

    private static synchronized Map<Integer, Pomiar> pomiary(Context c) {
        if (pomiary != null) return new HashMap<>(pomiary);
        pomiary = new HashMap<>();
        try {
            JSONArray a = new JSONArray(Motyw.prefs(c).getString(P_POM, "[]"));
            for (int i = 0; i < a.length(); i++) { JSONArray x = a.getJSONArray(i); Pomiar p = new Pomiar(); p.jakosc = x.getInt(1); p.t = x.getLong(2); p.lat = x.getDouble(3); p.lon = x.getDouble(4); p.nazwa = x.getString(5); pomiary.put(x.getInt(0), p); }
        } catch (Exception ignored) { }
        return new HashMap<>(pomiary);
    }

    /** Pomiar z tej okolicy, nie starszy niż 30 dni. */
    static Pomiar pomiar(Context c, int f) { Pomiar p = pomiary(c).get(f); return p == null || !blisko(p) || System.currentTimeMillis() - p.t > 30 * 86_400_000L ? null : p; }

    static synchronized void zmierzono(Context c, int f, int jakosc, String nazwa) {
        pomiary(c);
        if (Double.isNaN(lat)) return;
        Pomiar s = pomiary.get(f), p = new Pomiar();
        p.jakosc = jakosc; p.t = System.currentTimeMillis(); p.lat = lat; p.lon = lon;
        p.nazwa = nazwa != null && !nazwa.isEmpty() ? nazwa : s != null && blisko(s) ? s.nazwa : "";
        if (s != null && s.jakosc == p.jakosc && s.nazwa.equals(p.nazwa) && p.t - s.t < 10 * 60_000L && blisko(s)) return;
        pomiary.put(f, p);
        try {
            JSONArray a = new JSONArray();
            for (Map.Entry<Integer, Pomiar> e : pomiary.entrySet()) { Pomiar x = e.getValue(); a.put(new JSONArray().put(e.getKey()).put(x.jakosc).put(x.t).put(x.lat).put(x.lon).put(x.nazwa)); }
            Motyw.prefs(c).edit().putString(P_POM, a.toString()).apply();
        } catch (Exception ignored) { }
    }

    static synchronized void zapomnijPomiary(Context c) { pomiary = null; Motyw.prefs(c).edit().remove(P_POM).apply(); }

    // ================================================================== ulubione
    static List<Stacja> ulubione(Context c) {
        List<Stacja> l = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(Motyw.prefs(c).getString(P_ULUB, "[\"rmf\",\"zet\",\"eska\",\"maxx\",\"freee\",\"eskarock\"]"));
            for (int i = 0; i < a.length() && l.size() < ILE_ULUBIONYCH; i++) {
                Object o = a.get(i);
                if (o instanceof String) { Stacja k = katalog((String) o); if (k != null) l.add(kopia(k, czestotliwosc(c, k.id), 0)); }
                else { JSONObject j = (JSONObject) o; Stacja s = nieznana(j.getInt("f"), j.getString("n")); l.add(s); }
            }
        } catch (Exception ignored) { }
        return l;
    }

    static boolean ulubiona(Context c, String id) { for (Stacja s : ulubione(c)) if (s.id.equals(id)) return true; return false; }

    /** Dodaje na wolne miejsce (nr < 0) albo wstawia z powrotem na dawne; false = wszystkie miejsca zajęte. */
    static boolean dodaj(Context c, Stacja s, int nr) {
        List<Stacja> l = ulubione(c);
        if (ulubiona(c, s.id)) return true;
        if (l.size() >= ILE_ULUBIONYCH) return false;
        l.add(nr < 0 ? l.size() : Math.min(nr, l.size()), s); zapisz(c, l); return true;
    }

    /** Zwraca miejsce, z którego usunięto. */
    static int usun(Context c, String id) {
        List<Stacja> l = ulubione(c);
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) { l.remove(i); zapisz(c, l); return i; }
        return -1;
    }

    private static void zapisz(Context c, List<Stacja> l) {
        JSONArray a = new JSONArray();
        try { for (Stacja s : l) if (s.znana()) a.put(s.id); else a.put(new JSONObject().put("f", s.f).put("n", s.nazwa.startsWith("Stacja ") ? "" : s.nazwa)); } catch (Exception ignored) { }
        Motyw.prefs(c).edit().putString(P_ULUB, a.toString()).apply();
    }

    // ================================================================== Radio Browser: strumienie i logo
    private static final String[] SERWERY = { "https://de1.api.radio-browser.info", "https://all.api.radio-browser.info", "https://de2.api.radio-browser.info" };

    private static boolean wZapisie(String url) { String u = url.toLowerCase(Locale.ROOT); return u.startsWith("http") && !u.contains(".pls") && !u.contains(".m3u?") && !u.endsWith(".m3u"); }

    /** „Radio Freee 89.9 FM” i „Radio Freee” to ta sama stacja. */
    private static String bezLiczb(String n) { return klucz(n.replaceAll("\\d+[.,]\\d+|\\b(?i:fm|mhz|kbps|\\d{2,3} ?kbps)\\b", " ")); }

    /** Z odpowiedzi Radio Browser: adresy od najlepszego (dokładna nazwa, 96–192 kb/s MP3/AAC) i logo. Zwraca [adresy…]; logo w logoZ[0]. */
    static List<String> wybierz(String json, List<String> nazwy, String[] logoZ) throws Exception {
        JSONArray a = new JSONArray(json); List<Object[]> w = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject x = a.getJSONObject(i);
            String n = klucz(x.optString("name")), u = x.optString("url_resolved", x.optString("url")).trim(), k = x.optString("codec").toUpperCase(Locale.ROOT);
            int nr = -1; for (int j = 0; j < nazwy.size(); j++) if (n.equals(klucz(nazwy.get(j))) || bezLiczb(x.optString("name")).equals(bezLiczb(nazwy.get(j)))) { nr = j; break; }
            if (nr < 0) continue;
            String fav = x.optString("favicon").trim();
            if (logoZ != null && logoZ[0].isEmpty() && fav.startsWith("http") && !fav.endsWith(".ico") && !fav.endsWith(".svg") && !fav.contains("google.com/imgres")) logoZ[0] = fav;
            if (!wZapisie(u) || x.optInt("lastcheckok", 1) == 0) continue;
            int br = x.optInt("bitrate"); double p = -nr * 10 + (br >= 96 && br <= 200 ? 6 : br > 200 ? 2 : br >= 48 ? 3 : 1) + (k.startsWith("MP3") ? 2 : k.startsWith("AAC") ? 1 : -4) + (x.optInt("hls") == 1 ? -1 : 0) + Math.min(2, Math.log10(1 + x.optInt("clickcount")));
            w.add(new Object[] { p, u });
        }
        Collections.sort(w, (x, y) -> Double.compare((Double) y[0], (Double) x[0]));
        LinkedHashSet<String> o = new LinkedHashSet<>(); for (Object[] x : w) o.add((String) x[1]);
        return new ArrayList<>(o);
    }

    private static String pytaj(String nazwa) throws Exception {
        Exception b = null;
        for (String s : SERWERY) try { return Dane.tekst(s + "/json/stations/search?countrycode=PL&hidebroken=true&order=clickcount&reverse=true&limit=40&name=" + URLEncoder.encode(nazwa, "UTF-8")); } catch (Exception e) { b = e; }
        throw b;
    }

    /** Adresy strumienia do wypróbowania po kolei (nie na wątku ekranu): świeże z Radio Browser (raz na 7 dni), potem wbudowane. */
    static List<String> strumienie(Context c, Stacja s, boolean odNowa) {
        android.content.SharedPreferences p = Motyw.prefs(c);
        String kl = "radio_url_" + s.id;
        LinkedHashSet<String> u = new LinkedHashSet<>();
        String dobry = p.getString("radio_dobry_" + s.id, ""); if (!dobry.isEmpty() && !odNowa) u.add(dobry);
        String[] z = p.getString(kl, "").split("\n"); long t = p.getLong(kl + "_t", 0);
        if (!odNowa && System.currentTimeMillis() - t < 7 * 86_400_000L) { for (String x : z) if (!x.isEmpty()) u.add(x); }
        else try {
            List<String> n = new ArrayList<>(); String[] logo = { "" };
            // wariant z miasta („Radio Eska Lublin”) jest pierwszy na liście nazw; krótsza nazwa znajduje wszystkie naraz
            List<String> nazwy = new ArrayList<>(s.szukaj); String m = miasto();
            if (m != null) Collections.sort(nazwy, (x, y) -> Boolean.compare(y.contains(m), x.contains(m)));
            Set<String> pyt = new LinkedHashSet<>(); for (String x : nazwy) { boolean zawarta = false; for (String y : nazwy) if (!y.equals(x) && x.startsWith(y)) zawarta = true; if (!zawarta) pyt.add(x); }
            for (String x : pyt) n.addAll(wybierz(pytaj(x), nazwy, logo));
            StringBuilder b = new StringBuilder(); int i = 0; for (String x : new LinkedHashSet<>(n)) if (i++ < 5) { b.append(x).append('\n'); u.add(x); }
            p.edit().putString(kl, b.toString()).putLong(kl + "_t", System.currentTimeMillis()).apply();
            if (!logo[0].isEmpty() && s.logo.isEmpty()) p.edit().putString("radio_logo_" + s.id, logo[0]).apply();
        } catch (Exception e) { for (String x : z) if (!x.isEmpty()) u.add(x); }
        u.addAll(s.url);
        return new ArrayList<>(u);
    }

    // ---- logo
    private static final Map<String, Bitmap> LOGA = new HashMap<>();
    private static final Set<String> W_TOKU = new HashSet<>();
    private static File plikLogo(Context c, String id) { return new File(new File(c.getFilesDir(), "radio"), "logo-" + id + ".png"); }

    /** Logo z pamięci radia albo null (wtedy kafelek z nazwą). */
    static Bitmap logo(Context c, Stacja s) {
        if (!s.znana()) return null;
        synchronized (LOGA) { if (LOGA.containsKey(s.id)) return LOGA.get(s.id); }
        Bitmap b = null; File f = plikLogo(c, s.id);
        if (f.length() > 0) try { b = BitmapFactory.decodeFile(f.getPath()); } catch (Throwable ignored) { }
        synchronized (LOGA) { LOGA.put(s.id, b); }
        return b;
    }

    /** Pobiera brakujące logo stacji z listy (raz na 7 dni próba); gotowe = na wątku ekranu, gdy coś doszło. */
    static void pobierzLoga(Context c, List<Stacja> l, Runnable gotowe) {
        List<Stacja> brak = new ArrayList<>(); long t = System.currentTimeMillis();
        for (Stacja s : l) if (s.znana() && logo(c, s) == null && t - Motyw.prefs(c).getLong("radio_logo_t_" + s.id, 0) > 7 * 86_400_000L) synchronized (W_TOKU) { if (W_TOKU.add(s.id)) brak.add(s); }
        if (brak.isEmpty()) return;
        new Thread(() -> {
            boolean cos = false;
            for (Stacja s : brak) {
                try {
                    String u = s.logo;
                    if (u.isEmpty()) { strumienie(c, s, false); u = Motyw.prefs(c).getString("radio_logo_" + s.id, ""); }
                    if (!u.isEmpty()) {
                        byte[] d = Dane.pobierz(u, 12000);
                        Bitmap b = BitmapFactory.decodeByteArray(d, 0, d.length);
                        if (b != null && Math.max(b.getWidth(), b.getHeight()) >= 110 && Math.min(b.getWidth(), b.getHeight()) >= 36) {   // mniejsze byłyby rozmyte na dużym kafelku
                            Bitmap m = kwadrat(b);
                            File f = plikLogo(c, s.id); f.getParentFile().mkdirs();
                            try (FileOutputStream o = new FileOutputStream(f)) { m.compress(Bitmap.CompressFormat.PNG, 100, o); }
                            synchronized (LOGA) { LOGA.put(s.id, m); }
                            cos = true;
                        }
                    }
                    Motyw.prefs(c).edit().putLong("radio_logo_t_" + s.id, System.currentTimeMillis()).apply();
                } catch (Throwable ignored) { }   // brak zasięgu – spróbuje przy następnym otwarciu ekranu
                synchronized (W_TOKU) { W_TOKU.remove(s.id); }
            }
            if (cos) new android.os.Handler(android.os.Looper.getMainLooper()).post(gotowe);
        }, "x5-loga").start();
    }

    /** Kwadrat 320 px: logo w całości; tło białe pod przezroczystym (jasne logo na przezroczystym – ciemne), przy pełnym obrazie bez marginesu. */
    static Bitmap kwadrat(Bitmap b) {
        int n = 320, w = b.getWidth(), h = b.getHeight();
        long jas = 0, ile = 0, prz = 0;
        for (int y = 0; y < h; y += Math.max(1, h / 40)) for (int x = 0; x < w; x += Math.max(1, w / 40)) {
            int k = b.getPixel(x, y), a = k >>> 24;
            if (a < 128) { prz++; continue; }
            jas += ((k >> 16 & 255) * 3 + (k >> 8 & 255) * 6 + (k & 255)) / 10; ile++;
        }
        boolean pelne = prz == 0; int tlo = ile > 0 && jas / ile > 215 && !pelne ? 0xFF23262C : 0xFFFFFFFF;
        if (pelne) { int r = b.getPixel(0, 0); if (r == b.getPixel(w - 1, 0) && r == b.getPixel(0, h - 1) && r == b.getPixel(w - 1, h - 1)) tlo = r; }
        Bitmap o = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(o); c.drawColor(tlo);
        float m = pelne && Math.abs(w - h) < w / 10 ? 0 : n * .1f, sk = Math.min((n - 2 * m) / w, (n - 2 * m) / h), sw = w * sk, sh = h * sk;
        c.drawBitmap(b, new Rect(0, 0, w, h), new RectF((n - sw) / 2, (n - sh) / 2, (n + sw) / 2, (n + sh) / 2), new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG));
        return o;
    }

    /** Okładka do kart Muzyki: logo albo nazwa na kafelku w barwach wyglądu. */
    static Bitmap okladka(Context c, Stacja s, Motyw m) {
        Bitmap l = logo(c, s);
        if (l != null) return l;
        String k = "okl|" + s.id + "|" + m.styl + m.ciemny + m.akcent;
        synchronized (LOGA) { Bitmap b = LOGA.get(k); if (b != null) return b; }
        int n = 400; Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); Canvas cv = new Canvas(b); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, n, n, m.akcentTint1, m.ciemny ? 0xFF0B0B0E : 0xFFFFFFFF, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, n, n, p); p.setShader(null);
        p.setColor(m.ciemny ? 0xFFEEE8E2 : 0xFF1A1C20); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.J600 == null ? Typeface.DEFAULT_BOLD : Ui.J600);
        String[] w = s.kafel.split("\n"); float t = 120; p.setTextSize(t);
        for (String x : w) while (p.measureText(x) > n * .8f && t > 30) p.setTextSize(t -= 2);
        float y = n / 2f - (w.length - 1) * t * .55f + t * .36f;
        for (String x : w) { cv.drawText(x, n / 2f, y, p); y += t * 1.1f; }
        synchronized (LOGA) { LOGA.put(k, b); }
        return b;
    }
}
