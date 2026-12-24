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
    static volatile List<String> nazwy = new ArrayList<>(); static volatile List<Integer> rodzaje = new ArrayList<>();
    private static volatile boolean robi = false; private static double la = Double.NaN, lo; private static List<Telefon.Kontakt> kontaktyZ;
    private static final Map<Long, Set<String>> KAFLE = new HashMap<>();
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
        List<String> n = new ArrayList<>(); List<Integer> r = new ArrayList<>();
        for (String u : ulice(c, a, o)) { n.add(u); r.add(Nazwy.ULICE); }
        int ul = n.size();
        JSONArray m; try (InputStream in = c.getAssets().open("glos/miasta.json")) { m = new JSONArray(new String(Badanie.wszystko(in, 0), StandardCharsets.UTF_8)); }
        for (int i = 0; i < m.length(); i++) { JSONArray x = m.getJSONArray(i); if (x.getInt(1) >= 15 || Zagrozenia.odl(a, o, x.getDouble(2), x.getDouble(3)) < 40_000) { n.add(x.getString(0)); r.add(Nazwy.MIASTA); } }
        for (String x : Sluch.polecenia(c).cele()) { n.add(x); r.add(Nazwy.GOTOWE); }
        Nazwy z = new Nazwy(zna(c), n, r);
        nazwy = n; rodzaje = r; miejsca = z;
        Asystent.log("miejsca do rozpoznawania: " + z.ile() + ", w tym ulic " + ul + ", ułożone w " + (System.currentTimeMillis() - t0) + " ms");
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

    static Set<String> zKafla(byte[] d) {
        Set<String> w = new LinkedHashSet<>();
        if (d != null) try { for (MapaOffline.Mvt.Cecha f : MapaOffline.Mvt.czytaj(d)) if ("transportation_name".equals(f.warstwa) && f.nazwa != null && dobra(f.nazwa)) w.add(f.nazwa); } catch (Throwable ignored) { }
        return w;
    }
    private static boolean dobra(String u) { return u.length() > 2 && !u.matches("[A-Z]{0,2}\\d.*|.*(Węzeł|Most|Wiadukt|Tunel|ścieżka|Obwodnica).*"); }

    static void wyczysc() { kontakty = miejsca = null; la = Double.NaN; kontaktyZ = null; osoby = new ArrayList<>(); nazwy = new ArrayList<>(); rodzaje = new ArrayList<>(); KAFLE.clear(); zna = null; }
}
