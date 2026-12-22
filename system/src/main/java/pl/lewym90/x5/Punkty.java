package pl.lewym90.x5;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Przydatne miejsca z całej Polski (stacje paliw, wulkanizacja, parkingi, apteki… – 23 kategorie, OpenStreetMap), od 1.15.
 * Te same pliki, z których korzysta nawigacja (repo nawigacja, data/punkty – automat odświeża je raz w miesiącu).
 * Radio trzyma komplet na dysku, więc wszystko działa bez internetu; pobiera tylko kategorie, które się zmieniły (skrót w index.json).
 * W pamięci są stacje paliw (na mapę) i dwie ostatnio oglądane kategorie, w tablicach – bez obiektu na każdy punkt.
 */
final class Punkty {
    private Punkty() {}

    static final String ADRES = "https://raw.githubusercontent.com/lewym90/nawigacja/main/data/";
    static final int DOBA = 1, LPG = 2, PLATNY = 4, DARMOWY = 8, SOR = 16, AUTEM = 32;

    /** Kategoria rozpakowana: współrzędne ×1e5, słowniki napisów i numery do nich. */
    static final class Zbior {
        int[] la, lo, ni, ai, hi, f;
        String[] n, a, h;
        int ile() { return la.length; }
    }
    static final class Punkt {
        String nazwa, adres, godziny; int f;
        double lat, lon, m;        // m: metry (w linii prostej albo wzdłuż trasy)
        double bok;                // odległość od trasy (tylko „po drodze”)
    }
    static final class Filtr { String marka = ""; boolean calodobowe, lpg, darmowy; }

    static volatile boolean pobiera = false;
    static volatile String blad = null;
    static volatile int postep = 0;     // ile kategorii już sprawdzono w tym pobieraniu

    static File katalog(Context c) { File d = new File(c.getFilesDir(), "punkty"); d.mkdirs(); return d; }
    private static File plik(Context c, String id) { return new File(katalog(c), id + ".json"); }
    static boolean jest(Context c, String id) { return plik(c, id).exists(); }

    /** „213 921 miejsc · z 22.12” – do Ustawień. */
    static String opis(Context c) {
        try {
            JSONObject k = indeks(c).getJSONObject("kat");
            int ile = 0, kat = 0;
            for (Iterator<String> i = k.keys(); i.hasNext(); ) { String id = i.next(); if (jest(c, id)) { ile += k.getJSONObject(id).optInt("ile"); kat++; } }
            if (kat == 0) return "jeszcze nie pobrane – potrzebny raz internet";
            String d = indeks(c).optString("data");
            return String.format(new Locale("pl", "PL"), "%,d", ile).replace('\u00a0', ' ').replace('\u202f', ' ') + " miejsc" + (kat < k.length() ? " (" + kat + " z " + k.length() + " kategorii)" : "")
                    + (d.length() == 10 ? " · z " + Integer.parseInt(d.substring(8)) + "." + d.substring(5, 7) : "");
        } catch (Throwable e) { return "jeszcze nie pobrane – potrzebny raz internet"; }
    }
    static boolean sa(Context c) { return jest(c, "paliwo"); }
    private static JSONObject indeks(Context c) throws Exception { return new JSONObject(Zagrozenia.tekst(new File(katalog(c), "index.json"))); }

    // ================================================================== pobieranie
    /** Raz na tydzień sprawdza, czy są nowsze (sila = od razu: z Ustawień, z ekranu „W pobliżu” i razem z mapą Polski). */
    static void pobierzWTle(Context c, boolean sila, Runnable potem) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        long t = Motyw.prefs(a).getLong("pkt_proba", 0);
        if (pobiera || (!sila && System.currentTimeMillis() - t < 7 * 24 * 3600_000L)) return;
        if ("robolectric".equals(android.os.Build.FINGERPRINT)) return;
        pobiera = true; postep = 0;
        Motyw.prefs(a).edit().putLong("pkt_proba", System.currentTimeMillis()).apply();
        new Thread(() -> {
            try { pobierz(a); blad = null; }
            catch (Throwable e) { blad = SerwerX5.opis(e); Motyw.prefs(a).edit().putLong("pkt_proba", System.currentTimeMillis() - 7 * 24 * 3600_000L + 1800_000L).apply(); }   // spróbuj za pół godziny
            pobiera = false;
            if (potem != null) new android.os.Handler(android.os.Looper.getMainLooper()).post(potem);
        }, "x5-punkty").start();
    }

    /** Każda kategoria osobno i od razu na dysk: przerwany internet nie kasuje tego, co już przyszło. */
    static void pobierz(Context c) throws Exception {
        byte[] ix = Zagrozenia.http(ADRES + "punkty/index.json");
        JSONObject nowe = new JSONObject(new String(ix, StandardCharsets.UTF_8)).getJSONObject("kat");
        try { byte[] s = Zagrozenia.http(ADRES + "slowa.json"); new JSONObject(new String(s, StandardCharsets.UTF_8)).getJSONArray("kat"); zapisz(new File(katalog(c), "slowa.json"), s); Slowa.wczytaj(c, true); } catch (Throwable ignored) { }
        android.content.SharedPreferences pr = c.getSharedPreferences("x5punkty", 0);
        List<String> id = new ArrayList<>();
        for (Iterator<String> i = nowe.keys(); i.hasNext(); ) id.add(i.next());
        Collections.sort(id, (x, y) -> x.equals("paliwo") ? -1 : y.equals("paliwo") ? 1 : x.compareTo(y));   // stacje najpierw – są na mapie
        Exception ost = null;
        for (String k : id) {
            String sha = nowe.getJSONObject(k).optString("sha");
            if (!jest(c, k) || !sha.equals(pr.getString(k, ""))) try {
                byte[] b = Zagrozenia.http(ADRES + "punkty/" + k + ".json");
                if (!skrot(b).startsWith(sha)) throw new IllegalStateException(k + ": plik niekompletny");
                rozpakuj(new JSONObject(new String(b, StandardCharsets.UTF_8)));   // zepsuty plik nie zastąpi dobrego
                zapisz(plik(c, k), b);
                pr.edit().putString(k, sha).apply();
                synchronized (PAMIEC) { PAMIEC.remove(k); }
                if (k.equals("paliwo")) { stacje = null; }
            } catch (Exception e) { ost = e; }
            postep++;
        }
        zapisz(new File(katalog(c), "index.json"), ix);
        if (ost != null) throw ost;
    }

    private static String skrot(byte[] b) throws Exception {
        StringBuilder s = new StringBuilder();
        for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format(Locale.ROOT, "%02x", x));
        return s.toString();
    }

    private static void zapisz(File f, byte[] b) throws Exception {
        File t = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(t)) { o.write(b); }
        if (!t.renameTo(f)) throw new IllegalStateException("zapis " + f.getName());
    }

    // ================================================================== wczytanie
    private static final LinkedHashMap<String, Zbior> PAMIEC = new LinkedHashMap<String, Zbior>(4, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Zbior> e) { return size() > 2; }
    };

    /** Kategoria z dysku (wątek w tle – większe czytają się na radiu ok. sekundy). null = nie pobrana. */
    static Zbior zbior(Context c, String id) {
        synchronized (PAMIEC) { Zbior z = PAMIEC.get(id); if (z != null) return z; }
        File f = plik(c, id);
        if (!f.exists()) return null;
        try {
            Zbior z = rozpakuj(new JSONObject(Zagrozenia.tekst(f)));
            synchronized (PAMIEC) { PAMIEC.put(id, z); }
            return z;
        } catch (Throwable e) { blad = SerwerX5.opis(e); return null; }
    }

    static Zbior rozpakuj(JSONObject j) throws Exception {
        Zbior z = new Zbior();
        z.la = liczby(j, "la"); z.lo = liczby(j, "lo"); z.ni = liczby(j, "ni"); z.ai = liczby(j, "ai"); z.hi = liczby(j, "hi"); z.f = liczby(j, "f");
        z.n = napisy(j, "n"); z.a = napisy(j, "a"); z.h = napisy(j, "h");
        int n = z.la.length;
        if (n == 0 || z.lo.length != n || z.ni.length != n || z.ai.length != n || z.hi.length != n || z.f.length != n) throw new IllegalStateException("zły plik punktów");
        for (int i = 1; i < n; i++) { z.la[i] += z.la[i - 1]; z.lo[i] += z.lo[i - 1]; }
        return z;
    }
    private static int[] liczby(JSONObject j, String k) throws Exception { JSONArray a = j.getJSONArray(k); int[] w = new int[a.length()]; for (int i = 0; i < w.length; i++) w[i] = a.getInt(i); return w; }
    private static String[] napisy(JSONObject j, String k) throws Exception { JSONArray a = j.getJSONArray(k); String[] w = new String[a.length()]; for (int i = 0; i < w.length; i++) w[i] = a.getString(i); return w; }

    private static Punkt punkt(Zbior z, int i, double m) {
        Punkt p = new Punkt();
        p.lat = z.la[i] / 1e5; p.lon = z.lo[i] / 1e5; p.nazwa = z.n[z.ni[i]]; p.adres = z.a[z.ai[i]]; p.godziny = z.h[z.hi[i]]; p.f = z.f[i]; p.m = m;
        return p;
    }

    // ================================================================== szukanie
    private static boolean pasuje(Zbior z, int i, Filtr f, String marka) {
        if (f == null) return true;
        if (f.calodobowe && (z.f[i] & DOBA) == 0 || f.lpg && (z.f[i] & LPG) == 0 || f.darmowy && (z.f[i] & DARMOWY) == 0) return false;
        return marka.isEmpty() || prosto(z.n[z.ni[i]]).contains(marka);
    }
    private static String prosto(String s) { return Slowa.bezOgonkow(s).replace(" ", ""); }

    /** Najbliższe w linii prostej: najwyżej maks punktów, nie dalej niż promień (m). */
    static List<Punkt> najblizsze(Zbior z, double lat, double lon, double promien, int maks, Filtr f) {
        double kx = 111195 * Math.cos(Math.toRadians(lat)) / 1e5, ky = 111195 / 1e5;
        double cla = lat * 1e5, clo = lon * 1e5, dla = promien / ky, dlo = promien / kx;
        String marka = f == null ? "" : prosto(f.marka);
        List<double[]> l = new ArrayList<>();
        for (int i = 0; i < z.ile(); i++) {
            double y = z.la[i] - cla, x = z.lo[i] - clo;
            if (y > dla || y < -dla || x > dlo || x < -dlo || !pasuje(z, i, f, marka)) continue;
            double m = Math.hypot(x * kx, y * ky);
            if (m <= promien) l.add(new double[] { m, i });
        }
        Collections.sort(l, (a, b) -> Double.compare(a[0], b[0]));
        List<Punkt> w = new ArrayList<>();
        for (int i = 0; i < l.size() && i < maks; i++) w.add(punkt(z, (int) l.get(i)[1], l.get(i)[0]));
        return w;
    }

    /** Przy trasie przed autem (trasa: lon, lat, lon, lat…): do 1200 m w bok i 150 km naprzód, najbliższy trasie na każde 2 km. */
    static List<Punkt> naTrasie(Zbior z, double[] t, double lat, double lon, int maks, Filtr f) {
        int n = t.length / 2;
        double[] cum = new double[n];
        double naj = Double.MAX_VALUE, jestem = 0;
        for (int i = 0; i + 1 < n; i++) {
            cum[i + 1] = cum[i] + Zagrozenia.odl(t[2 * i + 1], t[2 * i], t[2 * i + 3], t[2 * i + 2]);
            double[] r = rzut(t, i, lat, lon);
            if (r[0] < naj) { naj = r[0]; jestem = cum[i] + r[1] * (cum[i + 1] - cum[i]); }
        }
        final double kom = 0.02;
        Map<Long, Set<Integer>> siatka = new HashMap<>();
        for (int i = 0; i + 1 < n; i++) {
            if (cum[i + 1] < jestem || cum[i] > jestem + 150000) continue;
            int k = Math.max(1, (int) Math.ceil((cum[i + 1] - cum[i]) / 800));
            for (int j = 0; j <= k; j++) {
                long kl = klucz((int) Math.floor((t[2 * i] + (t[2 * i + 2] - t[2 * i]) * j / k) / kom), (int) Math.floor((t[2 * i + 1] + (t[2 * i + 3] - t[2 * i + 1]) * j / k) / kom));
                Set<Integer> s = siatka.get(kl); if (s == null) siatka.put(kl, s = new HashSet<>()); s.add(i);
            }
        }
        String marka = f == null ? "" : prosto(f.marka);
        Map<Integer, double[]> km = new HashMap<>();   // co 2 km: {odległość od trasy, wzdłuż, numer}
        for (int i = 0; i < z.ile(); i++) {
            double la = z.la[i] / 1e5, lo = z.lo[i] / 1e5, bok = Double.MAX_VALUE, wz = 0;
            int kx = (int) Math.floor(lo / kom), ky = (int) Math.floor(la / kom);
            for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
                Set<Integer> s = siatka.get(klucz(kx + dx, ky + dy));
                if (s != null) for (int o : s) { double[] r = rzut(t, o, la, lo); if (r[0] < bok) { bok = r[0]; wz = cum[o] + r[1] * (cum[o + 1] - cum[o]); } }
            }
            if (bok > 1200 || wz < jestem + 100 || wz > jestem + 150000 || !pasuje(z, i, f, marka)) continue;
            int k = (int) (wz / 2000);
            double[] b = km.get(k);
            if (b == null || bok < b[0]) km.put(k, new double[] { bok, wz, i });
        }
        List<double[]> l = new ArrayList<>(km.values());
        Collections.sort(l, (a, b) -> Double.compare(a[1], b[1]));
        List<Punkt> w = new ArrayList<>();
        for (int i = 0; i < l.size() && i < maks; i++) { Punkt p = punkt(z, (int) l.get(i)[2], l.get(i)[1] - jestem); p.bok = l.get(i)[0]; w.add(p); }
        return w;
    }
    private static long klucz(int x, int y) { return ((long) x << 32) ^ (y & 0xffffffffL); }

    /** Odległość punktu od odcinka nr i trasy (m) i miejsce na odcinku (0–1). */
    private static double[] rzut(double[] t, int i, double lat, double lon) {
        double mLa = 111195, mLo = mLa * Math.cos(Math.toRadians(lat));
        double ax = (t[2 * i] - lon) * mLo, ay = (t[2 * i + 1] - lat) * mLa, ux = (t[2 * i + 2] - t[2 * i]) * mLo, uy = (t[2 * i + 3] - t[2 * i + 1]) * mLa;
        double l2 = ux * ux + uy * uy, k = l2 == 0 ? 0 : Math.max(0, Math.min(1, -(ax * ux + ay * uy) / l2));
        return new double[] { Math.hypot(ax + ux * k, ay + uy * k), k };
    }

    // ================================================================== stacje paliw na mapie
    private static volatile Zbior stacje;
    private static volatile boolean stacjeWToku = false;

    /** Stacje do promM metrów – do rysowania na mapie. Za pierwszym razem wczytuje je w tle i oddaje pustą listę (potem = odrysuj). */
    static List<Punkt> stacje(Context c, double lat, double lon, double promM, Runnable potem) {
        Zbior z = stacje;
        if (z != null) return najblizsze(z, lat, lon, promM, 40, null);
        if (!stacjeWToku && sa(c)) {
            stacjeWToku = true;
            final Context a = c.getApplicationContext();
            new Thread(() -> { try { stacje = rozpakuj(new JSONObject(Zagrozenia.tekst(plik(a, "paliwo")))); } catch (Throwable ignored) { } stacjeWToku = false; if (stacje != null && potem != null) potem.run(); }, "x5-stacje").start();
        }
        return null;
    }
    static void ustawStacje(Zbior z) { stacje = z; }

    // ================================================================== opis i godziny
    private static final List<String> DNI = java.util.Arrays.asList("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su");
    private static final Pattern CZESC = Pattern.compile("^((?:(?:Mo|Tu|We|Th|Fr|Sa|Su)(?:-(?:Mo|Tu|We|Th|Fr|Sa|Su))?,?\\s*)*(?:PH)?,?)\\s*(off|closed|(?:\\d{1,2}:\\d{2}\\s*-\\s*\\d{1,2}:\\d{2}\\+?,?\\s*)+)$");
    private static final Pattern GODZ = Pattern.compile("(\\d{1,2}):(\\d{2})\\s*-\\s*(\\d{1,2}):(\\d{2})");

    /** 1 = otwarte, 0 = zamknięte, -1 = nie wiadomo (brak godzin albo złożony zapis). Jak otwarte() w js/punkty.js. */
    static int otwarte(String h, Calendar d) {
        if (h == null || h.isEmpty()) return -1;
        if (h.trim().equals("24/7")) return 1;
        int dzis = (d.get(Calendar.DAY_OF_WEEK) + 5) % 7, wcz = (dzis + 6) % 7, t = d.get(Calendar.HOUR_OF_DAY) * 60 + d.get(Calendar.MINUTE);
        int[][][] plan = new int[7][][];
        boolean cos = false;
        for (String cz0 : h.split(";")) {
            String cz = cz0.trim();
            if (cz.isEmpty() || cz.startsWith("PH")) continue;
            Matcher m = CZESC.matcher(cz);
            if (!m.matches()) return -1;
            boolean[] dni = new boolean[7]; boolean ktorys = false;
            for (String x0 : m.group(1).split(",")) {
                String x = x0.trim();
                if (x.isEmpty() || x.equals("PH")) continue;
                String[] ab = x.split("-");
                int i = DNI.indexOf(ab[0]), k = DNI.indexOf(ab[ab.length - 1]);
                if (i < 0 || k < 0) return -1;
                for (; ; i = (i + 1) % 7) { dni[i] = true; if (i == k) break; }
                ktorys = true;
            }
            List<int[]> g = new ArrayList<>();
            Matcher q = GODZ.matcher(m.group(2));
            while (q.find()) g.add(new int[] { Integer.parseInt(q.group(1)) * 60 + Integer.parseInt(q.group(2)), Integer.parseInt(q.group(3)) * 60 + Integer.parseInt(q.group(4)) });
            for (int i = 0; i < 7; i++) if (dni[i] || !ktorys) { plan[i] = g.toArray(new int[0][]); cos = true; }
        }
        if (!cos) return -1;
        if (plan[dzis] != null) for (int[] g : plan[dzis]) if (g[1] > g[0] ? t >= g[0] && t < g[1] : t >= g[0]) return 1;
        if (plan[wcz] != null) for (int[] g : plan[wcz]) if (g[1] <= g[0] && t < g[1]) return 1;
        return 0;
    }

    /** „Lipowa 3, Lublin, całą dobę, LPG”. */
    static String opis(Punkt p, Calendar teraz) {
        int o = (p.f & DOBA) != 0 ? 2 : otwarte(p.godziny, teraz);
        String[] cz = { p.adres, o == 2 ? "całą dobę" : o == 1 ? "otwarte" : o == 0 ? "zamknięte" : "", (p.f & LPG) != 0 ? "LPG" : "", (p.f & PLATNY) != 0 ? "płatny" : "",
                (p.f & DARMOWY) != 0 ? "darmowy" : "", (p.f & SOR) != 0 ? "SOR" : "", (p.f & AUTEM) != 0 ? "okienko dla aut" : "" };
        StringBuilder s = new StringBuilder();
        for (String x : cz) if (!x.isEmpty()) s.append(s.length() > 0 ? ", " : "").append(x);
        return s.toString();
    }

    static String metry(double m) {
        if (m < 1000) return Math.max(10, Math.round(m / 10) * 10) + " m";
        return m < 10000 ? String.format(new Locale("pl", "PL"), "%.1f km", m / 1000) : Math.round(m / 1000) + " km";
    }
}
