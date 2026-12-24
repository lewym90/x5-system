package pl.lewym90.x5;

import android.content.Context;

import org.json.JSONArray;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Nazwy, których X5 nasłuchuje po „zadzwoń do…” i „jedź na…” (od 1.25): kontakty z telefonu, ulice wokół auta z mapy w radiu, miasta z bazy miejsc.
 * Układane w tle i odnawiane po 5 km, żeby po poleceniu nic już nie czekało. Nic nie wychodzi z radia.
 */
final class Adresy {
    private Adresy() { }
    static volatile Nazwy kontakty, miejsca;
    static volatile List<Telefon.Kontakt> osoby = new ArrayList<>();
    static volatile List<String> nazwy = new ArrayList<>(); static volatile List<Integer> rodzaje = new ArrayList<>(); static volatile List<double[]> gdzie = new ArrayList<>();   // gdzie: współrzędne miast, null dla reszty
   
    private static volatile boolean robi = false; private static double la = Double.NaN, lo; private static List<Telefon.Kontakt> kontaktyZ;
    private static final Map<Long, Set<String>> KAFLE = new HashMap<>();
    static double[] pozycja() { return Double.isNaN(la) ? null : new double[] { la, lo }; }
    static Odmiana.Zna zna;                                   // testy podstawiają własny

    private static Odmiana.Zna zna(Context c) throws Exception {
        if (zna != null) return zna;
        final org.vosk.Model m = Mowa.model(c);
        final com.sun.jna.Function f = com.sun.jna.NativeLibrary.getInstance("vosk").getFunction("vosk_model_find_word");
        return w -> f.invokeInt(new Object[] { m.getPointer(), w }) >= 0;
    }

    /** Sprawdza, czy listy są świeże; budowanie w tle. */
    static void przygotuj(Glowna g) {
        if (robi || Mowa.TEST || !Haslo.gotowe(g)) return;
        final double a = g.lat, o = g.lon; final List<Telefon.Kontakt> t = Telefon.kontakty;
        boolean kon = Telefon.zgoda(g) && (kontakty == null || t != null && (kontaktyZ == null || t.size() != kontaktyZ.size())), msc = !Double.isNaN(a) && (miejsca == null || Double.isNaN(la) || Zagrozenia.odl(la, lo, a, o) > 5000);
        if (!kon && !msc) return;
        robi = true; final Context c = g.getApplicationContext();
        Thread w = new Thread(() -> {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
            try {
                if (kon) { List<Telefon.Kontakt> k = t != null ? t : Telefon.czytajKontakty(c.getContentResolver()); kontakty(c, k); if (Telefon.kontakty == null) Telefon.kontakty = k; kontaktyZ = Telefon.kontakty; }
                if (msc) { miejsca(c, a, o); la = a; lo = o; }
            } catch (Throwable e) { Asystent.log("lista nazw: " + e); }
            robi = false;
        }, "x5-nazwy");
        w.start();
    }

    static void kontakty(Context c, List<Telefon.Kontakt> k) throws Exception {
        List<String> n = new ArrayList<>(); List<Integer> r = new ArrayList<>(); List<Telefon.Kontakt> os = new ArrayList<>();
        for (Telefon.Kontakt x : k) if (!x.numery.isEmpty() && !Odmiana.male(x.nazwa).isEmpty()) { os.add(x); n.add(x.nazwa); r.add(Nazwy.KONTAKTY); }
        if (n.isEmpty()) return;
        Nazwy z = new Nazwy(zna(c), n, r);
        osoby = os; kontakty = z;
        Asystent.log("kontakty do rozpoznawania: " + z.ile() + " z " + k.size());
    }

    static void miejsca(Context c, double a, double o) throws Exception {
        long t0 = System.currentTimeMillis();
        List<String> n = new ArrayList<>(); List<Integer> r = new ArrayList<>(); List<double[]> gd = new ArrayList<>();
        for (String u : ulice(c, a, o)) { n.add(u); r.add(Nazwy.ULICE); gd.add(null); }
        int ul = n.size();
        JSONArray m; try (InputStream in = c.getAssets().open("glos/miasta.json")) { m = new JSONArray(new String(Badanie.wszystko(in, 0), StandardCharsets.UTF_8)); }
        for (int i = 0; i < m.length(); i++) { JSONArray x = m.getJSONArray(i); if (mylace(m, i, a, o)) continue; if (x.getInt(1) >= 15 || Zagrozenia.odl(a, o, x.getDouble(2), x.getDouble(3)) < 40_000) { n.add(x.getString(0)); r.add(Nazwy.MIASTA); gd.add(new double[] { x.getDouble(2), x.getDouble(3) }); } }
        for (String x : Sluch.polecenia(c).cele()) { n.add(x); r.add(Nazwy.GOTOWE); gd.add(null); }
        Nazwy z = new Nazwy(zna(c), n, r);
        nazwy = n; rodzaje = r; gdzie = gd; miejsca = z; la = a; lo = o;
        Asystent.log("miejsca do rozpoznawania: " + z.ile() + ", w tym ulic " + ul + ", ułożone w " + (System.currentTimeMillis() - t0) + " ms");
    }

    /** Lubin przy Lublinie: nazwa różna o jedną literę od większego i bliższego miasta tylko przeszkadza (adres można wtedy wpisać). */
    static boolean mylace(JSONArray m, int i, double a, double o) throws Exception {
        JSONArray x = m.getJSONArray(i); String n = x.getString(0); double d = Zagrozenia.odl(a, o, x.getDouble(2), x.getDouble(3)); if (d < 40_000 || n.length() < 5) return false;
        for (int j = 0; j < i; j++) { JSONArray y = m.getJSONArray(j); String k = y.getString(0); if (Math.abs(k.length() - n.length()) <= 1 && jednaLitera(k, n) && Zagrozenia.odl(a, o, y.getDouble(2), y.getDouble(3)) < d) return true; }
        return false;
    }
    private static boolean jednaLitera(String a, String b) {
        if (a.length() < b.length()) { String t = a; a = b; b = t; } int i = 0; while (i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        return a.length() == b.length() ? a.substring(Math.min(a.length(), i + 1)).equals(b.substring(Math.min(b.length(), i + 1))) : a.substring(i + 1).equals(b.substring(i));
    }

    /** Ulice w promieniu ok. 8 km: z mapy Polski w radiu, a bez niej z adresów w bazie miejsc. */
    static Set<String> ulice(Context c, double a, double o) {
        Set<String> w = new LinkedHashSet<>();
        if (MapaOffline.jest(c)) {
            double n = 1 << DrogaPrzed.Z, rr = Math.toRadians(a);
            int tx = (int) Math.floor((o + 180) / 360 * n), ty = (int) Math.floor((1 - Math.log(Math.tan(rr) + 1 / Math.cos(rr)) / Math.PI) / 2 * n);
            Set<Long> teraz = new HashSet<>();
            for (int d = 0; d <= 5; d++) for (int x = tx - d; x <= tx + d; x++) for (int y = ty - d; y <= ty + d; y++) {
                if (Math.max(Math.abs(x - tx), Math.abs(y - ty)) != d) continue;
                long k = (long) x << 20 | y; teraz.add(k);
                Set<String> s = KAFLE.get(k);
                if (s == null) { s = zKafla(MapaOffline.kafel14(c, x, y)); KAFLE.put(k, s); }
                w.addAll(s);
            }
            KAFLE.keySet().retainAll(teraz);
        }
        if (w.size() < 20) for (String id : new String[] { "market", "paliwo", "apteka", "restauracja" }) {
            Punkty.Zbior z = Punkty.zbior(c, id); if (z == null) continue;
            for (Punkty.Punkt p : Punkty.najblizsze(z, a, o, 10_000, 400, null)) { String u = p.adres.split(",")[0].replaceAll("\\s+\\d.*$", "").trim(); if (p.adres.contains(",") && dobra(u)) w.add(u); }
        }
        return w;
    }

    /** Gdzie jesteśmy: { ulica albo numer drogi, miejscowość } – z mapy w radiu, bez internetu; puste = nie wiadomo. */
    static String[] tu(Context c, double a, double o) {
        String ul = "", mi = ""; double nd = 60, n = 1 << DrogaPrzed.Z, skala = Math.cos(Math.toRadians(a)) * DrogaPrzed.C;
        int tx = DrogaPrzed.kafelX(o), ty = DrogaPrzed.kafelY(a); double px = DrogaPrzed.mx(o) / DrogaPrzed.C + .5, py = .5 - DrogaPrzed.my(a) / DrogaPrzed.C;
        try {
            byte[] d = MapaOffline.kafel14(c, tx, ty);
            if (d != null) for (MapaOffline.Mvt.Cecha f : MapaOffline.Mvt.czytaj(d)) {
                if (!"transportation_name".equals(f.warstwa) || f.geom == null || f.nazwa.isEmpty() && f.ref.isEmpty()) continue;
                int[] q = f.geom; int x = 0, y = 0; double sx = 0, sy = 0; boolean ma = false;
                for (int i = 0; i < q.length; ) {
                    int cmd = q[i] & 7, ile = q[i++] >>> 3; if (cmd != 1 && cmd != 2) break;
                    for (int k = 0; k < ile && i + 1 < q.length; k++) {
                        x += q[i] >>> 1 ^ -(q[i++] & 1); y += q[i] >>> 1 ^ -(q[i++] & 1);
                        double u = (tx + x / (double) f.extent) / n - px, v = (ty + y / (double) f.extent) / n - py;
                        if (cmd == 2 && ma) { double dx = u - sx, dy = v - sy, l = dx * dx + dy * dy, t = l == 0 ? 0 : Math.max(0, Math.min(1, -(sx * dx + sy * dy) / l)), m = Math.hypot(sx + t * dx, sy + t * dy) * skala; if (m < nd) { nd = m; ul = f.nazwa.isEmpty() ? "Droga " + f.ref : f.nazwa + (f.ref.isEmpty() ? "" : " (" + f.ref + ")"); } }
                        sx = u; sy = v; ma = true;
                    }
                }
            }
        } catch (Throwable ignored) { }
        try (InputStream in = c.getAssets().open("glos/miasta.json")) {
            JSONArray m = new JSONArray(new String(Badanie.wszystko(in, 0), StandardCharsets.UTF_8)); double naj = 1e9;
            for (int i = 0; i < m.length(); i++) { JSONArray x = m.getJSONArray(i); double d = Zagrozenia.odl(a, o, x.getDouble(2), x.getDouble(3)), w = d - Math.min(8000, Math.sqrt(x.getInt(1)) * 120); if (w < naj) { naj = w; mi = d < 2500 + Math.sqrt(x.getInt(1)) * 100 ? x.getString(0) : x.getString(0) + ", " + Punkty.metry(d) + " stąd"; } }
        } catch (Throwable ignored) { }
        return new String[] { ul, mi };
    }

    static Set<String> zKafla(byte[] d) {
        Set<String> w = new LinkedHashSet<>();
        if (d != null) try { for (MapaOffline.Mvt.Cecha f : MapaOffline.Mvt.czytaj(d)) if ("transportation_name".equals(f.warstwa) && f.nazwa != null && dobra(f.nazwa)) w.add(f.nazwa); } catch (Throwable ignored) { }
        return w;
    }
    private static boolean dobra(String u) { return u.length() > 2 && !u.matches("[A-Z]{0,2}\\d.*|.*(Węzeł|Most|Wiadukt|Tunel|ścieżka|Obwodnica).*"); }

    static void wyczysc() { kontakty = miejsca = null; la = Double.NaN; kontaktyZ = null; osoby = new ArrayList<>(); nazwy = new ArrayList<>(); rodzaje = new ArrayList<>(); KAFLE.clear(); zna = null; }
}
