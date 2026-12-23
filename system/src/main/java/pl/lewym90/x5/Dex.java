package pl.lewym90.x5;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Czytnik pliku dex (kod aplikacji Androida) – tylko do odczytu, bez uruchamiania czegokolwiek (od 1.13).
 * Wyciąga: napisy (nazwy komunikatów, ustawień, adresy), nazwy klas oraz interfejsy usług (AIDL): nazwę interfejsu,
 * metody z numerami poleceń (TRANSACTION_*) i typami. Dzięki temu X5 wie, o co i jak zapytać usługę radia,
 * nie ładując kodu producenta do siebie.
 */
final class Dex {
    final ByteBuffer b;
    private final int nStr, oStr, nTyp, oTyp, nProto, oProto, nPole, oPole, nMet, oMet, nKl, oKl;
    private final String[] napisyPam;

    static final class Metoda {
        String nazwa, zwraca; String[] parametry; int kod;
        String podpis() {
            StringBuilder s = new StringBuilder(nazwa).append('(');
            for (int i = 0; i < parametry.length; i++) s.append(i > 0 ? ", " : "").append(krotkiTyp(parametry[i]));
            return s.append(") → ").append(krotkiTyp(zwraca)).append("  [").append(kod).append(']').toString();
        }
    }

    static final class Aidl {
        String deskryptor, klasa; final List<Metoda> metody = new ArrayList<>();
        Metoda metoda(int kod) { for (Metoda m : metody) if (m.kod == kod) return m; return null; }
    }

    private Dex(ByteBuffer b) {
        this.b = b;
        nStr = b.getInt(56); oStr = b.getInt(60); nTyp = b.getInt(64); oTyp = b.getInt(68);
        nProto = b.getInt(72); oProto = b.getInt(76); nPole = b.getInt(80); oPole = b.getInt(84);
        nMet = b.getInt(88); oMet = b.getInt(92); nKl = b.getInt(96); oKl = b.getInt(100);
        napisyPam = new String[nStr];
    }

    /** null, gdy to nie jest zwykły dex (np. „cdex” albo uszkodzony). */
    static Dex czytaj(byte[] d, int od) {
        if (d == null || d.length - od < 112) return null;
        if (d[od] != 'd' || d[od + 1] != 'e' || d[od + 2] != 'x' || d[od + 3] != '\n') return null;
        ByteBuffer b = ByteBuffer.wrap(d, od, d.length - od).slice().order(ByteOrder.LITTLE_ENDIAN);
        try {
            int rozmiar = b.getInt(32);
            if (rozmiar <= 0 || rozmiar > b.capacity()) return null;
            b.limit(rozmiar);
            Dex x = new Dex(b);
            if (x.nStr < 0 || x.oStr < 0 || x.oStr + 4L * x.nStr > rozmiar) return null;
            return x;
        } catch (Throwable t) { return null; }
    }

    int ileNapisow() { return nStr; }

    // ------------------------------------------------------------------ podstawy
    private int uleb(int[] poz) {
        int w = 0, s = 0, v;
        do { v = b.get(poz[0]++) & 0xFF; w |= (v & 0x7F) << s; s += 7; } while ((v & 0x80) != 0 && s < 35);
        return w;
    }

    String napis(int i) {
        if (i < 0 || i >= nStr) return "?";
        String n = napisyPam[i];
        if (n != null) return n;
        try {
            int[] p = { b.getInt(oStr + 4 * i) };
            int dl = uleb(p);
            StringBuilder s = new StringBuilder(Math.min(dl, 512));
            int k = p[0];
            while (s.length() < dl && s.length() < 4096) {
                int a = b.get(k++) & 0xFF;
                if (a == 0) break;
                if (a < 0x80) s.append((char) a);
                else if ((a & 0xE0) == 0xC0) { int c2 = b.get(k++) & 0x3F; s.append((char) (((a & 0x1F) << 6) | c2)); }
                else { int c2 = b.get(k++) & 0x3F, c3 = b.get(k++) & 0x3F; s.append((char) (((a & 0x0F) << 12) | (c2 << 6) | c3)); }
            }
            n = s.toString();
        } catch (Throwable t) { n = "?"; }
        napisyPam[i] = n;
        return n;
    }

    String typ(int i) { return i < 0 || i >= nTyp ? "?" : napis(b.getInt(oTyp + 4 * i)); }

    private String zwracaProto(int p) { return typ(b.getInt(oProto + 12 * p + 4)); }

    private String[] parametryProto(int p) {
        int off = b.getInt(oProto + 12 * p + 8);
        if (off == 0) return new String[0];
        int n = b.getInt(off);
        String[] w = new String[Math.max(0, Math.min(n, 64))];
        for (int i = 0; i < w.length; i++) w[i] = typ(b.getShort(off + 4 + 2 * i) & 0xFFFF);
        return w;
    }

    /** Wszystkie klasy zdefiniowane w tym pliku (deskryptory „Lcom/x/Y;”). */
    List<String> klasy() {
        List<String> w = new ArrayList<>(nKl);
        for (int i = 0; i < nKl; i++) w.add(typ(b.getInt(oKl + 32 * i)));
        return w;
    }

    // ------------------------------------------------------------------ interfejsy usług (AIDL)
    List<Aidl> aidl() {
        List<Aidl> w = new ArrayList<>();
        Map<Integer, List<Integer>> metodyKlasy = null;
        for (int i = 0; i < nKl; i++) {
            int kd = oKl + 32 * i;
            String nazwa = typ(b.getInt(kd));
            if (!nazwa.endsWith("$Stub;")) continue;
            int nadI = b.getInt(kd + 8);
            if (nadI < 0 || !"Landroid/os/Binder;".equals(typ(nadI))) continue;
            Map<String, Object> stale = staleStatyczne(kd);
            String inter = nazwa.substring(0, nazwa.length() - "$Stub;".length()) + ";";
            Aidl a = new Aidl();
            a.klasa = inter;
            Object d = stale.get("DESCRIPTOR");
            if (!(d instanceof String)) {
                int ik = klasaIndeks(inter);
                if (ik >= 0) d = staleStatyczne(oKl + 32 * ik).get("DESCRIPTOR");
            }
            a.deskryptor = d instanceof String ? (String) d : inter.substring(1, inter.length() - 1).replace('/', '.');
            if (metodyKlasy == null) metodyKlasy = metodyWgKlas();
            int typInter = typIndeks(inter);
            List<Integer> mm = metodyKlasy.get(typInter);
            if (mm != null) for (int m : mm) {
                int om = oMet + 8 * m;
                String n = napis(b.getInt(om + 4));
                Object kod = stale.get("TRANSACTION_" + n);
                if (!(kod instanceof Integer)) continue;
                int proto = b.getShort(om + 2) & 0xFFFF;
                Metoda x = new Metoda();
                x.nazwa = n; x.kod = (Integer) kod; x.zwraca = zwracaProto(proto); x.parametry = parametryProto(proto);
                a.metody.add(x);
            }
            a.metody.sort((p, q) -> Integer.compare(p.kod, q.kod));
            w.add(a);
        }
        return w;
    }

    private Map<Integer, List<Integer>> metodyWgKlas() {
        Map<Integer, List<Integer>> m = new HashMap<>();
        for (int i = 0; i < nMet; i++) {
            int k = b.getShort(oMet + 8 * i) & 0xFFFF;
            List<Integer> l = m.get(k);
            if (l == null) { l = new ArrayList<>(); m.put(k, l); }
            l.add(i);
        }
        return m;
    }

    private int typIndeks(String deskryptor) {
        for (int i = 0; i < nTyp; i++) if (deskryptor.equals(typ(i))) return i;
        return -1;
    }

    private int klasaIndeks(String deskryptor) {
        for (int i = 0; i < nKl; i++) if (deskryptor.equals(typ(b.getInt(oKl + 32 * i)))) return i;
        return -1;
    }

    /** Stałe statyczne klasy (nazwa pola → Integer / Long / String / Boolean), bez uruchamiania klasy. */
    Map<String, Object> staleStatyczne(int kd) {
        Map<String, Object> w = new HashMap<>();
        try {
            int dane = b.getInt(kd + 24), wart = b.getInt(kd + 28);
            if (dane == 0) return w;
            int[] p = { dane };
            int nStat = uleb(p);
            uleb(p); uleb(p); uleb(p);
            int[] pola = new int[nStat];
            int idx = 0;
            for (int i = 0; i < nStat; i++) { idx += uleb(p); uleb(p); pola[i] = idx; }
            if (wart == 0) return w;
            int[] q = { wart };
            int n = uleb(q);
            for (int i = 0; i < n && i < nStat; i++) {
                Object v = wartosc(q);
                String nazwa = napis(b.getInt(oPole + 8 * pola[i] + 4));
                if (v != null) w.put(nazwa, v);
            }
        } catch (Throwable ignored) { }
        return w;
    }

    /** Jedna wartość z encoded_array (pozycja przesuwa się); null dla typów, których nie potrzebujemy. */
    private Object wartosc(int[] p) {
        int h = b.get(p[0]++) & 0xFF;
        int typ = h & 0x1F, arg = h >> 5, dl = arg + 1;
        switch (typ) {
            case 0x00: case 0x02: case 0x03: case 0x04: { long v = czytajLiczbe(p, dl, typ != 0x03); return (int) v; }
            case 0x06: return czytajLiczbe(p, dl, true);
            case 0x10: case 0x11: case 0x15: case 0x16: case 0x18: case 0x19: case 0x1a: case 0x1b: p[0] += dl; return null;
            case 0x17: { long v = czytajLiczbe(p, dl, false); return napis((int) v); }
            case 0x1c: { int n = uleb(p); for (int i = 0; i < n; i++) wartosc(p); return null; }
            case 0x1d: { uleb(p); int n = uleb(p); for (int i = 0; i < n; i++) { uleb(p); wartosc(p); } return null; }
            case 0x1e: return null;
            case 0x1f: return arg != 0;
            default: return null;
        }
    }

    private long czytajLiczbe(int[] p, int dl, boolean zeZnakiem) {
        long v = 0;
        for (int i = 0; i < dl; i++) v |= (long) (b.get(p[0]++) & 0xFF) << (8 * i);
        if (zeZnakiem && dl < 8) { int s = 64 - 8 * dl; v = (v << s) >> s; }
        return v;
    }

    /** Numer polecenia usługi (TRANSACTION_x) z klasy „…$Stub” – null, gdy tej klasy nie ma w tym pliku. */
    Integer kodPolecenia(String stub, String nazwa) {
        int k = klasaIndeks(stub);
        if (k < 0) return null;
        Object v = staleStatyczne(oKl + 32 * k).get("TRANSACTION_" + nazwa);
        return v instanceof Integer ? (Integer) v : null;
    }

    // ------------------------------------------------------------------ od 1.14: stałe klas i nazwy parametrów
    /** Stałe (static final) wszystkich klas, których pełna nazwa pasuje do wzorca: „pakiet.Klasa” → (pole → wartość). */
    Map<String, Map<String, Object>> stale(java.util.regex.Pattern wzor) {
        Map<String, Map<String, Object>> w = new java.util.TreeMap<>();
        for (int i = 0; i < nKl; i++) {
            int kd = oKl + 32 * i;
            String n = typ(b.getInt(kd));
            if (n.length() < 3 || !n.startsWith("L")) continue;
            String kl = n.substring(1, n.length() - 1).replace('/', '.');
            if (!wzor.matcher(kl).matches()) continue;
            Map<String, Object> s = staleStatyczne(kd);
            if (!s.isEmpty()) w.put(kl, new java.util.TreeMap<>(s));
        }
        return w;
    }

    /**
     * Nazwy parametrów metod (z informacji dla debugera, jeśli producent ich nie usunął) w klasach pasujących do wzorca:
     * „Klasa.metoda/liczbaParametrów” → nazwy (null tam, gdzie nazwy brak). Dzięki temu wiadomo, w jakiej kolejności
     * podać np. pasmo i częstotliwość.
     */
    Map<String, String[]> nazwyParametrow(java.util.regex.Pattern wzor) {
        Map<String, String[]> w = new HashMap<>();
        for (int i = 0; i < nKl; i++) {
            int kd = oKl + 32 * i;
            String n = typ(b.getInt(kd));
            if (n.length() < 3 || !n.startsWith("L")) continue;
            String kl = n.substring(1, n.length() - 1).replace('/', '.');
            if (!wzor.matcher(kl).matches()) continue;
            int dane = b.getInt(kd + 24);
            if (dane == 0) continue;
            try {
                int[] p = { dane };
                int st = uleb(p), in = uleb(p), dm = uleb(p), vm = uleb(p);
                for (int f = 0; f < st + in; f++) { uleb(p); uleb(p); }
                for (int lista = 0; lista < 2; lista++) {
                    int ile = lista == 0 ? dm : vm, idx = 0;
                    for (int k = 0; k < ile; k++) {
                        idx += uleb(p); uleb(p); int kod = uleb(p);
                        if (kod == 0 || idx < 0 || idx >= nMet) continue;
                        int dbg = b.getInt(kod + 8);
                        if (dbg == 0) continue;
                        int[] q = { dbg };
                        uleb(q);
                        int np = uleb(q);
                        if (np <= 0 || np > 32) continue;
                        String[] nazwy = new String[np];
                        boolean jest = false;
                        for (int j = 0; j < np; j++) { int s = uleb(q) - 1; if (s >= 0 && s < nStr) { nazwy[j] = napis(s); jest = true; } }
                        if (!jest) continue;
                        int om = oMet + 8 * idx;
                        String nm = napis(b.getInt(om + 4));
                        w.put(kl + "." + nm + "/" + np, nazwy);
                    }
                }
            } catch (Throwable ignored) { }
        }
        return w;
    }

    /** „Lcom/imotor/radio/IRadio;” → „IRadio”, „[I” → „int[]”. */
    static String krotkiTyp(String t) {
        if (t == null) return "?";
        int tab = 0;
        while (t.startsWith("[")) { tab++; t = t.substring(1); }
        String w;
        switch (t) {
            case "V": w = "void"; break; case "Z": w = "boolean"; break; case "B": w = "byte"; break; case "S": w = "short"; break;
            case "C": w = "char"; break; case "I": w = "int"; break; case "J": w = "long"; break; case "F": w = "float"; break; case "D": w = "double"; break;
            default:
                w = t.startsWith("L") && t.endsWith(";") ? t.substring(1, t.length() - 1) : t;
                int i = w.lastIndexOf('/');
                if (i >= 0) w = w.substring(i + 1);
        }
        StringBuilder s = new StringBuilder(w);
        for (int i = 0; i < tab; i++) s.append("[]");
        return s.toString();
    }
}
