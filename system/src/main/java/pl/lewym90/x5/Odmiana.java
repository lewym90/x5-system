package pl.lewym90.x5;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Odmiana nazwisk, ulic i miejscowości (od 1.25): „Anna Nowicka” → „do Anny Nowickiej”, „Lipowa” → „na Lipową”, „Łódź” → „do Łodzi”.
 * Reguły tworzą kandydatów z zapasem, a zostają tylko słowa, które zna model mowy – błędnych form model nie ma.
 */
final class Odmiana {
    interface Zna { boolean slowo(String w); }
    private static final String[] KONCE = { "a", "ą", "ej", "y", "i", "e", "", "u", "ie", "ów", "ego", "owa" };
    private Odmiana() { }

    private static void d(Set<String> s, String... w) { for (String x : w) s.add(x); }
    private static String bez(String w, int n) { return w.substring(0, w.length() - n); }

    /** Dopełniacz: „do kogo, czego”. */
    static Set<String> dopelniacz(String w) {
        Set<String> s = new LinkedHashSet<>(); int n = w.length();
        if (n < 3) { s.add(w); return s; }
        String t = bez(w, 1);
        if (w.equals("białystok")) { d(s, "białegostoku"); return s; } if (w.equals("krasnystaw")) { d(s, "krasnegostawu"); return s; } if (w.equals("wysokie")) d(s, "wysokiego");
        if (w.endsWith("ski") || w.endsWith("cki") || w.endsWith("dzki")) d(s, w + "ego");
        else if (w.endsWith("ska") || w.endsWith("cka") || w.endsWith("dzka")) d(s, t + "iej", t + "i");
        else if (w.endsWith("skie") || w.endsWith("ckie")) d(s, t + "ego", bez(w, 2) + "ich", w + "go");
        else if (w.endsWith("ia")) d(s, t, t + "i", bez(w, 2) + "i", t + "ej");
        else if (w.endsWith("ja")) d(s, t.substring(0, n - 2) + "i", t + "i", t + "ej");
        else if (w.endsWith("ka") || w.endsWith("ga")) d(s, t + "i", t + "iej", t + "y");
        else if (w.endsWith("a")) d(s, t + "y", t + "ej", t + "i");
        else if (w.endsWith("y")) d(s, t + "ego", w + "ego", t + "ych", t, t + "ów");
        else if (w.endsWith("i")) d(s, w + "ego", t, w + "ch", t + "ów");
        else if (w.endsWith("ie")) d(s, t, t + "ego", bez(w, 2), t + "a", t + "ich", w + "go", t + "ch");
        else if (w.endsWith("e")) d(s, w + "go", t, t + "a", t + "ego", t + "ych", t + "y");
        else if (w.endsWith("o")) d(s, t + "a", t + "y", w);
        else if (w.endsWith("eł")) d(s, bez(w, 2) + "ła", w + "a", w + "u");
        else if (w.endsWith("iec")) d(s, bez(w, 3) + "ca", bez(w, 3) + "ńca", w + "a");
        else if (w.endsWith("ec")) d(s, bez(w, 2) + "ca", w + "a");
        else if (w.endsWith("ek")) d(s, bez(w, 2) + "ka", bez(w, 2) + "ku", w + "a", w + "u");
        else if (w.endsWith("er")) d(s, bez(w, 2) + "ra", w + "a", w + "u");
        else if (w.endsWith("ów")) d(s, bez(w, 2) + "owa", w + "a");
        else if (w.endsWith("ódź")) d(s, bez(w, 3) + "odzi");
        else if (w.endsWith("dź")) d(s, bez(w, 2) + "dzi", bez(w, 2) + "dzia");
        else if (w.endsWith("ść")) d(s, bez(w, 2) + "ści", bez(w, 2) + "ścia");
        else if (w.endsWith("ń")) d(s, t + "nia", t + "ni");
        else if (w.endsWith("ś")) d(s, t + "sia", t + "si");
        else if (w.endsWith("ź")) d(s, t + "zia", t + "zi");
        else if (w.endsWith("ć")) d(s, t + "cia", t + "ci");
        else d(s, w + "a", w + "u", w + "ia", w + "i", w + "y", w.contains("ó") ? w.replace('ó', 'o') + "a" : w + "a");
        return s;
    }

    /** Biernik: „na jaką ulicę”, „przez”. */
    static Set<String> biernik(String w) {
        Set<String> s = new LinkedHashSet<>();
        if (w.endsWith("a")) d(s, bez(w, 1) + "ą", bez(w, 1) + "ę"); else s.add(w);
        return s;
    }

    /** Narzędnik: „połącz z kim”. */
    static Set<String> narzednik(String w) {
        Set<String> s = new LinkedHashSet<>(); String t = w.isEmpty() ? w : bez(w, 1);
        if (w.endsWith("a")) d(s, t + "ą"); else if (w.endsWith("ek")) d(s, bez(w, 2) + "kiem"); else if (w.endsWith("eł")) d(s, bez(w, 2) + "łem"); else if (w.endsWith("er")) d(s, bez(w, 2) + "rem", w + "em");
        else if (w.endsWith("i") || w.endsWith("y")) d(s, w + "m"); else if (w.endsWith("k") || w.endsWith("g")) d(s, w + "iem"); else if (w.endsWith("ń")) d(s, t + "niem"); else d(s, w + "em");
        return s;
    }

    /** Formy słowa znane modelowi w kolejności: odmienione, na końcu mianownik. */
    static List<String> znane(Zna z, Set<String> formy, String w, int maks) {
        List<String> l = new ArrayList<>();
        for (String x : formy) if (l.size() < maks && !x.equals(w) && z.slowo(x)) l.add(x);
        if (l.isEmpty() && z.slowo(w)) l.add(w);
        // nazwy, której model nie zna („Nałęczowska”), szukamy po słowie prawie takim samym („nałęczowa”)
        if (l.isEmpty() && w.length() >= 6) for (int u = 1; u <= 3 && l.isEmpty(); u++) for (String k : KONCE) { String x = bez(w, u) + k; if (x.length() >= 5 && l.size() < maks && z.slowo(x)) l.add(x); }
        return l;
    }

    static String male(String s) { return s.toLowerCase(new Locale("pl", "PL")).replaceAll("[^a-ząćęłńóśźż ]", " ").replaceAll("\\s+", " ").trim(); }
}
