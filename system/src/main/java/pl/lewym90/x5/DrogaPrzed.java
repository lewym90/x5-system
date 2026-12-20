package pl.lewym90.x5;

import android.content.Context;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * „Droga przed autem” bez prowadzenia (od 1.10): z mapy offline w radiu (kafle wektorowe, warstwa transportation)
 * dopasowuje auto do drogi i idzie nią do przodu – na końcu odcinka drogi wybiera to, co jedzie najbardziej prosto
 * (tak robią Yanosik i Waze bez trasy). Fotoradar ostrzega tylko wtedy, gdy leży na tej drodze. Skręcisz – droga
 * przed autem się zmienia i ostrzeżenie znika. Bez mapy w radiu zwraca null (wtedy Fotoradary patrzą tylko na kierunek).
 *
 * Współrzędne w metrach Merkatora (EPSG:3857); prawdziwe metry = metry Merkatora × cos(szerokości).
 */
final class DrogaPrzed {
    private DrogaPrzed() {}

    static final double C = 40075016.68557849;
    static final int Z = 14;

    static double mx(double lon) { return lon / 360.0 * C; }
    static double my(double lat) { double r = Math.toRadians(Math.max(-85, Math.min(85, lat))); return Math.log(Math.tan(Math.PI / 4 + r / 2)) * C / (2 * Math.PI); }
    static int kafelX(double lon) { return (int) Math.floor((lon + 180) / 360 * (1 << Z)); }
    static int kafelY(double lat) { double r = Math.toRadians(lat); return (int) Math.floor((1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << Z)); }

    /** Linia drogi z kafla: punkty w metrach Merkatora i ramka do szybkiego odrzucania. */
    static final class Linia {
        double[] x, y;
        double x0, y0, x1, y1;
        boolean szeroka;           // autostrada / ekspresowa / krajowa – szerszy pas na fotoradary z boku
        void ramka() {
            x0 = y0 = Double.MAX_VALUE; x1 = y1 = -Double.MAX_VALUE;
            for (int i = 0; i < x.length; i++) { x0 = Math.min(x0, x[i]); x1 = Math.max(x1, x[i]); y0 = Math.min(y0, y[i]); y1 = Math.max(y1, y[i]); }
        }
        boolean blisko(double px, double py, double m) { return px >= x0 - m && px <= x1 + m && py >= y0 - m && py <= y1 + m; }
    }

    /** Droga przed autem: punkty (Merkator), odległość od auta w prawdziwych metrach, szerokość pasa na odcinku. */
    static final class Sciezka {
        double[] x, y, s;
        boolean[] szeroka;
        int n;
        double dlugosc() { return n == 0 ? 0 : s[n - 1]; }
    }

    private static final java.util.Set<String> DROGI = new java.util.HashSet<>(java.util.Arrays.asList(
            "motorway", "trunk", "primary", "secondary", "tertiary", "minor", "service", "busway",
            "motorway_construction", "trunk_construction", "primary_construction"));
    private static final java.util.Set<String> SZEROKIE = new java.util.HashSet<>(java.util.Arrays.asList("motorway", "trunk", "primary"));

    private static final Map<Long, List<Linia>> KAFLE = new LinkedHashMap<Long, List<Linia>>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, List<Linia>> e) { return size() > 25; }
    };

    /** Drogi z jednego kafla 14 (null = brak mapy / błąd; pusta lista = kafel bez dróg albo poza mapą). Woła się z wątku Fotoradarów. */
    static List<Linia> linie(Context c, int tx, int ty) {
        long k = ((long) tx << 20) | ty;
        synchronized (KAFLE) { List<Linia> l = KAFLE.get(k); if (l != null) return l; }
        byte[] d = MapaOffline.kafel14(c, tx, ty);
        if (d == null) { if (!MapaOffline.jest(c)) return null; List<Linia> p = new ArrayList<>(); synchronized (KAFLE) { KAFLE.put(k, p); } return p; }
        List<Linia> w;
        try { w = z(MapaOffline.Mvt.czytaj(d), tx, ty); } catch (Throwable e) { w = new ArrayList<>(); }
        synchronized (KAFLE) { KAFLE.put(k, w); }
        return w;
    }

    static void wyczysc() { synchronized (KAFLE) { KAFLE.clear(); } }

    /** Cechy kafla -> linie dróg w metrach Merkatora. */
    static List<Linia> z(List<MapaOffline.Mvt.Cecha> cechy, int tx, int ty) {
        List<Linia> w = new ArrayList<>();
        double n = 1 << Z;
        for (MapaOffline.Mvt.Cecha f : cechy) {
            if (!"transportation".equals(f.warstwa) || f.typ != 2 || !DROGI.contains(f.klasa)) continue;
            boolean sz = SZEROKIE.contains(f.klasa.replace("_construction", ""));
            int[] g = f.geom;
            int x = 0, y = 0, i = 0;
            List<double[]> pts = new ArrayList<>();
            while (i < g.length) {
                int cmd = g[i] & 7, cnt = g[i] >>> 3;
                i++;
                if (cmd == 1 || cmd == 2) {
                    for (int k = 0; k < cnt && i + 1 < g.length; k++) {
                        x += zz(g[i++]); y += zz(g[i++]);
                        if (cmd == 1 && pts.size() > 1) { dodaj(w, pts, sz); }
                        if (cmd == 1) pts = new ArrayList<>();
                        double u = (tx + x / (double) f.extent) / n, v = (ty + y / (double) f.extent) / n;
                        pts.add(new double[] { (u - 0.5) * C, (0.5 - v) * C });
                    }
                } else if (cmd == 7) { /* zamknięcie – drogi to linie */ }
                else break;
            }
            if (pts.size() > 1) dodaj(w, pts, sz);
        }
        return w;
    }

    private static int zz(int v) { return (v >>> 1) ^ -(v & 1); }

    private static void dodaj(List<Linia> w, List<double[]> pts, boolean sz) {
        Linia l = new Linia();
        l.x = new double[pts.size()]; l.y = new double[pts.size()];
        for (int i = 0; i < pts.size(); i++) { l.x[i] = pts.get(i)[0]; l.y[i] = pts.get(i)[1]; }
        l.szeroka = sz;
        l.ramka();
        w.add(l);
    }

    static float namiar(double dx, double dy) { return (float) ((Math.toDegrees(Math.atan2(dx, dy)) + 360) % 360); }
    static float roznica(float a, float b) { float d = (b - a) % 360; if (d > 180) d -= 360; if (d < -180) d += 360; return Math.abs(d); }

    /**
     * Droga przed autem na dlugosc metrów. null = brak mapy, kafel się nie wczytał albo auto nie stoi na żadnej drodze
     * (np. parking) – wtedy ostrzegamy tylko po kierunku.
     */
    static Sciezka sciezka(Context c, double lat, double lon, float kurs, double dlugosc) {
        int tx = kafelX(lon), ty = kafelY(lat);
        List<Linia> wokol = new ArrayList<>();
        for (int dx = -1; dx <= 1; dx++) for (int dy = -1; dy <= 1; dy++) {
            List<Linia> l = linie(c, tx + dx, ty + dy);
            if (l == null) return null;
            wokol.addAll(l);
        }
        return sciezka(wokol, lat, lon, kurs, dlugosc);
    }

    /** To samo na gotowych liniach (testy). */
    static Sciezka sciezka(List<Linia> wokol, double lat, double lon, float kurs, double dlugosc) {
        double k = Math.cos(Math.toRadians(lat));
        double px = mx(lon), py = my(lat);
        // 1. dopasowanie do drogi: blisko (do 30 m) i w kierunku jazdy (do 40°, w którąkolwiek stronę linii)
        Linia bl = null; int bs = -1, bk = 0; double bt = 0, bw = Double.MAX_VALUE;
        double m30 = 30 / k;
        for (Linia l : wokol) {
            if (!l.blisko(px, py, m30)) continue;
            for (int i = 0; i + 1 < l.x.length; i++) {
                double ax = l.x[i], ay = l.y[i], dx = l.x[i + 1] - ax, dy = l.y[i + 1] - ay, L = dx * dx + dy * dy;
                if (L < 1e-6) continue;
                double t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / L));
                double d = Math.hypot(ax + t * dx - px, ay + t * dy - py) * k;
                if (d > 30) continue;
                float b = namiar(dx, dy), r = roznica(kurs, b);
                int kier; float rr;
                if (r <= 40) { kier = 1; rr = r; } else if (180 - r <= 40) { kier = -1; rr = 180 - r; } else continue;
                double w = d + rr * 0.5;
                if (w < bw) { bw = w; bl = l; bs = i; bk = kier; bt = t; }
            }
        }
        if (bl == null) return null;
        // 2. idziemy drogą do przodu
        List<double[]> pts = new ArrayList<>();
        List<Boolean> sz = new ArrayList<>();
        double x = bl.x[bs] + bt * (bl.x[bs + 1] - bl.x[bs]), y = bl.y[bs] + bt * (bl.y[bs + 1] - bl.y[bs]);
        pts.add(new double[] { x, y }); sz.add(bl.szeroka);
        double dl = 0;
        Linia l = bl; int kier = bk; int j = kier > 0 ? bs + 1 : bs;
        float brg = namiar(l.x[bs + 1] - l.x[bs], l.y[bs + 1] - l.y[bs]);
        if (kier < 0) brg = (brg + 180) % 360;
        int skoki = 0;
        while (dl < dlugosc) {
            if (j >= 0 && j < l.x.length) {
                double nx = l.x[j], ny = l.y[j];
                double d = Math.hypot(nx - x, ny - y) * k;
                if (d > 0.5) { brg = namiar(nx - x, ny - y); dl += d; x = nx; y = ny; pts.add(new double[] { x, y }); sz.add(l.szeroka); }
                j += kier;
                continue;
            }
            // koniec tej linii: ciąg dalszy, który jedzie najbardziej prosto (do 55°)
            if (++skoki > 25) break;
            double m8 = 8 / k;
            Linia nl = null; int ns = -1, nk = 0; double ntx = 0, nty = 0, nw = Double.MAX_VALUE;
            for (Linia m : wokol) {
                if (m == l || !m.blisko(x, y, m8)) continue;
                for (int i = 0; i + 1 < m.x.length; i++) {
                    double ax = m.x[i], ay = m.y[i], dx = m.x[i + 1] - ax, dy = m.y[i + 1] - ay, L = dx * dx + dy * dy;
                    if (L < 1e-6) continue;
                    double t = Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / L));
                    double qx = ax + t * dx, qy = ay + t * dy;
                    double d = Math.hypot(qx - x, qy - y) * k;
                    if (d > 8) continue;
                    float b = namiar(dx, dy);
                    for (int kk = -1; kk <= 1; kk += 2) {
                        // musi zostać kawałek drogi w tę stronę
                        double reszta = kk > 0 ? (1 - t) * Math.sqrt(L) * k + (i + 1 < m.x.length - 1 ? 1 : 0) : t * Math.sqrt(L) * k + (i > 0 ? 1 : 0);
                        if (reszta < 0.5) continue;
                        float ob = kk > 0 ? b : (b + 180) % 360;
                        float skret = roznica(brg, ob);
                        if (skret > 55) continue;
                        double w = skret + d * 3 + (m.szeroka != l.szeroka ? 8 : 0);
                        if (w < nw) { nw = w; nl = m; ns = i; nk = kk; ntx = qx; nty = qy; }
                    }
                }
            }
            if (nl == null) break;
            double d = Math.hypot(ntx - x, nty - y) * k;
            dl += d; x = ntx; y = nty; pts.add(new double[] { x, y }); sz.add(nl.szeroka);
            l = nl; kier = nk; j = nk > 0 ? ns + 1 : ns;
        }
        if (pts.size() < 2) return null;
        Sciezka s = new Sciezka();
        s.n = pts.size();
        s.x = new double[s.n]; s.y = new double[s.n]; s.s = new double[s.n]; s.szeroka = new boolean[s.n];
        for (int i = 0; i < s.n; i++) {
            s.x[i] = pts.get(i)[0]; s.y[i] = pts.get(i)[1]; s.szeroka[i] = sz.get(i);
            s.s[i] = i == 0 ? 0 : s.s[i - 1] + Math.hypot(s.x[i] - s.x[i - 1], s.y[i] - s.y[i - 1]) * k;
        }
        return s;
    }

    /** Rzut punktu na drogę przed autem: {odległość od osi (m), odległość od auta wzdłuż drogi (m), kierunek drogi, szeroka 0/1}. */
    static double[] rzut(Sciezka p, double lat, double lon) {
        double k = Math.cos(Math.toRadians(lat));
        double px = mx(lon), py = my(lat);
        double best = Double.MAX_VALUE, wzdluz = 0, brg = 0, szer = 0;
        for (int i = 0; i + 1 < p.n; i++) {
            double ax = p.x[i], ay = p.y[i], dx = p.x[i + 1] - ax, dy = p.y[i + 1] - ay, L = dx * dx + dy * dy;
            if (L < 1e-9) continue;
            double t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / L));
            double d = Math.hypot(ax + t * dx - px, ay + t * dy - py) * k;
            if (d < best) { best = d; wzdluz = p.s[i] + t * (p.s[i + 1] - p.s[i]); brg = namiar(dx, dy); szer = p.szeroka[i] ? 1 : 0; }
        }
        return new double[] { best, wzdluz, brg, szer };
    }
}
