package pl.lewym90.x5;

import org.json.JSONArray;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Drugie słuchanie tego samego nagrania (od 1.25): „zadzwoń do…” tylko pośród kontaktów, „jedź na…” tylko pośród okolicznych ulic i polskich miast.
 * Krótka lista możliwych nazw daje dużo pewniejszy wynik niż rozpoznawanie dowolnej mowy, a wszystko zostaje w radiu.
 */
final class Nazwy {
    static final int KONTAKTY = 0, ULICE = 1, MIASTA = 2, GOTOWE = 3;
    static final class Trafienie { int nr; double ocena; }
    static final class Wynik { final List<Trafienie> l = new ArrayList<>(); int numer = 0; String tekst = ""; double pewnosc; Trafienie pierwsze() { return l.isEmpty() ? null : l.get(0); } }

    final String gramatyka;
    private static final class Haslo { int nr; final List<Set<String>> slowa = new ArrayList<>(); int pominiete, rodzaj; double ranga; boolean przyblizone; }
    private final List<Haslo> hasla = new ArrayList<>();
    private final Map<String, Integer> ile = new HashMap<>();
    private final Set<String> tlo = new HashSet<>();           // słowa poleceń, nie nazw
    private static final Set<String> TYTULY = new HashSet<>(Arrays.asList("aleja aleje plac rondo osiedle ulica profesora doktora doktor księdza generała pułkownika majora kapitana porucznika marszałka biskupa kardynała świętego świętej świętych hetmana króla prezydenta inżyniera imienia rotmistrza".split(" ")));
    private static final Set<String> PRZYIMKI = new HashSet<>(Arrays.asList("nad pod przy koło dla jedź trasa".split(" ")));
    private static final String[] PRZED_K = { "zadzwoń do", "dzwoń do", "połącz z", "telefon do" }, PRZED_U = { "jedź na", "prowadź na", "zawieź mnie na", "jedź na ulicę", "nawiguj na", "trasa na", "jedź do", "prowadź do", "zawieź mnie do", "nawiguj do", "trasa do", "jedziemy do", "jedziemy na" };
    private static final String[] TRASA = { "przez", "nie przez", "omijając", "omiń", "bez", "trasą", "drogą", "drogą krajową", "krajową", "autostradą", "ekspresową", "drogą ekspresową", "trasą es", "drogą es", "drogą numer", "autostradą a", "trasą a", "zawsze", "ale nie przez", "a nie przez", "nie na", "ale nie", "a potem", "potem", "i", "tylko", "jedynką", "dwójką", "trójką", "czwórką", "piątką", "szóstką", "siódemką", "ósemką", "dziesiątką", "a czwórką", "a jedynką", "a dwójką", "es siódemką", "jedź przez", "jedź trasą", "jedziemy przez" };

    /** nazwy[i] = nazwa i jej rodzaj; numer w wyniku = i. */
    Nazwy(Odmiana.Zna z, List<String> nazwy, List<Integer> rodzaje) {
        LinkedHashSet<String> f = new LinkedHashSet<>();
        boolean kon = rodzaje.contains(KONTAKTY), adr = !kon;
        for (String p : kon ? PRZED_K : PRZED_U) { f.add(p); tlo.addAll(Arrays.asList(p.split(" "))); }
        if (adr) for (String p : TRASA) { boolean ok = true; for (String w : p.split(" ")) if (!z.slowo(w)) ok = false; if (ok) { f.add(p); tlo.addAll(Arrays.asList(p.split(" "))); } }
        Map<String, List<String>> gen = new HashMap<>(), bie = new HashMap<>();
        int miast = 0, nrM = 0; for (int r : rodzaje) if (r == MIASTA) miast++;
        for (int i = 0; i < nazwy.size(); i++) {
            int r = rodzaje.get(i); Haslo h = new Haslo(); h.nr = i; h.rodzaj = r; if (r == MIASTA) h.ranga = .15 * nrM++ / miast;      // miasta od największego: „do Chełma” to Chełm, nie Chełmek
            if (r == GOTOWE) {                                      // „domu”, „biedronki”, „stacji paliw” – dokładnie tak, jak się mówi
                for (String w : nazwy.get(i).split(" ")) if (w.length() > 2) h.slowa.add(new LinkedHashSet<>(Arrays.asList(w)));
                if (!h.slowa.isEmpty()) { hasla.add(h); f.add("do " + nazwy.get(i)); f.add(nazwy.get(i)); }
                continue;
            }
            List<String> dop = new ArrayList<>(), bier = new ArrayList<>(), mian = new ArrayList<>();
            for (String w : Odmiana.male(nazwy.get(i)).split(" ")) {
                if (w.length() < 3 || PRZYIMKI.contains(w) || r == ULICE && TYTULY.contains(w)) continue;
                List<String> g = gen.get(w); if (g == null) gen.put(w, g = Odmiana.znane(z, Odmiana.dopelniacz(w), w, 2));
                List<String> b = bie.get(w); if (b == null) bie.put(w, b = r == KONTAKTY ? Odmiana.znane(z, Odmiana.narzednik(w), w, 1) : Odmiana.znane(z, Odmiana.biernik(w), w, 2));
                Set<String> s = new LinkedHashSet<>(g); s.addAll(b); if (z.slowo(w)) s.add(w);
                if (s.isEmpty()) { h.pominiete++; continue; }
                if (!Odmiana.dopelniacz(w).containsAll(g) && !g.contains(w)) h.przyblizone = true;
                h.slowa.add(s); dop.add(g.isEmpty() ? s.iterator().next() : g.get(0)); bier.add(b.isEmpty() ? s.iterator().next() : b.get(0)); mian.add(z.slowo(w) ? w : s.iterator().next());
            }
            if (h.slowa.isEmpty()) continue;
            hasla.add(h);
            f.add(String.join(" ", dop)); f.add(String.join(" ", bier)); f.add(String.join(" ", mian));
            if (r == KONTAKTY) f.add("do " + String.join(" ", dop)); else if (r == MIASTA) { f.add("do " + String.join(" ", dop)); String b = String.join(" ", bier); f.add("przez " + b); f.add("nie przez " + b); f.add("na " + b); f.add("omijając " + b); } else { f.add("na " + String.join(" ", bier)); f.add("ulicę " + String.join(" ", bier)); f.add("ulica " + String.join(" ", mian)); }
            for (Set<String> s : h.slowa) { f.addAll(s); }
            // „na Staszica” zamiast „na Stanisława Staszica”
            if (r == ULICE && dop.size() > 1) f.add("na " + dop.get(dop.size() - 1));
        }
        for (Haslo h : hasla) { Set<String> w = new HashSet<>(); for (Set<String> s : h.slowa) w.addAll(s); for (String x : w) { Integer n = ile.get(x); ile.put(x, n == null ? 1 : n + 1); } }
        if (adr) { for (String x : LICZBY) if (z.slowo(x)) f.add(x); for (int i = 2; i < 10; i++) for (int k = 1; k < 10; k++) f.add(DZ[i] + " " + JED[k]); for (int i = 1; i < 20; i++) { String l = i < 10 ? JED[i] : NAST[i - 10]; f.add("trasą es " + l); if (i < 10) f.add("autostradą a " + l); f.add("drogą " + l); } for (String x : new String[] { "sto", "dwieście", "numer", "ulicę", "ulica", "w" }) if (z.slowo(x)) f.add(x); }
        JSONArray a = new JSONArray(); for (String x : f) a.put(x); a.put("[unk]");
        gramatyka = a.toString();
    }

    int ile() { return hasla.size(); }

    /** Które nazwy zgadzają się z tym, co usłyszało radio; równe oceny = kierowca wybiera sam. */
    Wynik rozumiej(String tekst, double pewnosc) {
        Wynik w = new Wynik(); w.tekst = tekst; w.pewnosc = pewnosc;
        List<String> s = new ArrayList<>(), licz = new ArrayList<>();
        String po = tekst;                                              // nazwa zaczyna się po „do” albo „na”; to przed nią bywa źle usłyszane
        for (String x : new String[] { " do ", " na ", " z " }) { int i = (" " + tekst).indexOf(x); if (i >= 0 && i + x.length() - 1 < tekst.length()) { po = tekst.substring(i + x.length() - 1); break; } }
        for (String x : po.split(" ")) if (!x.isEmpty()) { if (Arrays.asList(LICZBY).contains(x) && !ile.containsKey(x)) licz.add(x); else if (ile.containsKey(x) && !tlo.contains(x)) s.add(x); }
        w.numer = liczba(licz);
        if (s.isEmpty()) return w;
        double suma = 0; for (String x : s) suma += waga(x);
        for (Haslo h : hasla) {
            double traf = 0, wsz = 0, uz = 0; Set<String> zuz = new HashSet<>();
            for (Set<String> f : h.slowa) {
                double naj = 0; String kt = null;
                for (String x : f) naj = Math.max(naj, waga(x));
                for (String x : s) if (!zuz.contains(x) && f.contains(x)) { kt = x; break; }
                wsz += naj; if (kt != null) { zuz.add(kt); traf += naj; uz += waga(kt); }
            }
            if (traf == 0) continue;
            Trafienie t = new Trafienie(); t.nr = h.nr;
            double cz = uz / suma, pel = traf / wsz;                       // ile z usłyszanego pasuje i ile z nazwy padło
            t.ocena = cz * (.7 + .3 * pel) - .02 * h.pominiete - h.ranga - (h.przyblizone ? .12 : 0) + (h.rodzaj == GOTOWE ? .1 : 0) - (h.rodzaj == MIASTA && w.numer > 0 ? .3 : 0);
            if (cz > .6) w.l.add(t);
        }
        w.l.sort((a, b) -> Double.compare(b.ocena, a.ocena));
        return w;
    }

    /** Miasta z kawałka zdania, po kolei („przez rzeszów tarnów” – słowo „i” często ginie). Puste = żadnego takiego nie ma na liście. */
    List<Trafienie> miasta(String kawalek) {
        List<Trafienie> w = new ArrayList<>(); String[] x = kawalek.split(" ");
        for (int i = 0; i < x.length; ) {
            Trafienie naj = null; int uz = 1;
            for (int k = Math.min(3, x.length - i); k >= 1; k--) { Trafienie t = dokladnie(Arrays.copyOfRange(x, i, i + k)); if (t != null && (naj == null || t.ocena > naj.ocena + .05)) { naj = t; uz = k; } }
            if (naj != null) w.add(naj); i += uz;
        }
        return w;
    }
    private Trafienie dokladnie(String[] s) {
        Trafienie naj = null;
        for (Haslo h : hasla) {
            if (h.rodzaj != MIASTA) continue; int traf = 0; Set<String> zuz = new HashSet<>();
            for (Set<String> f : h.slowa) for (String x : s) if (!zuz.contains(x) && f.contains(x)) { zuz.add(x); traf++; break; }
            if (traf < s.length) continue; double o = traf / (double) (h.slowa.size() + h.pominiete) - h.ranga;
            if (naj == null || o > naj.ocena) { naj = new Trafienie(); naj.nr = h.nr; naj.ocena = o; }
        }
        return naj != null && naj.ocena >= .4 ? naj : null;
    }

    /**
     * Oba tory razem (surowy i oczyszczony): najlepsze nazwy bez powtórzeń. Pierwsza jest pewna, gdy słyszały ją oba tory
     * albo jeden bardzo wyraźnie, a drugi nie słyszał nic innego; inaczej X5 pyta, którą.
     */
    static final class Razem { final List<Trafienie> l = new ArrayList<>(); int numer; boolean pewne; String tekst = ""; }
    Razem razem(TorMowy.Wynik[] tory) {
        Razem r = new Razem(); Map<Integer, Trafienie> naj = new HashMap<>(); int[] pierwsze = { -1, -1, -1 }; double[] oc = new double[3], dr = new double[3]; int n0 = 0; double p0 = -1;
        for (int i = 0; i < Math.min(3, tory.length); i++) {
            if (tory[i] == null) continue;
            Wynik w = rozumiej(tory[i].tekst, tory[i].pewnoscSlow);
            for (Trafienie t : w.l) { double o = t.ocena * w.pewnosc; Trafienie s = naj.get(t.nr); if (s == null) { s = new Trafienie(); s.nr = t.nr; naj.put(t.nr, s); r.l.add(s); } s.ocena += o; }
            if (!w.l.isEmpty()) { pierwsze[i] = w.l.get(0).nr; oc[i] = w.l.get(0).ocena * w.pewnosc; if (w.l.size() > 1) dr[i] = w.l.get(1).ocena * w.pewnosc; }
            if (oc[i] > p0) { p0 = oc[i]; r.tekst = w.tekst; n0 = w.numer; }
        }
        r.numer = n0;
        r.l.sort((a, b) -> Double.compare(b.ocena, a.ocena));
        if (r.l.isEmpty()) return r;
        int p = r.l.get(0).nr; double drugi = r.l.size() > 1 ? r.l.get(1).ocena : 0, pie = r.l.get(0).ocena;
        boolean oba = pierwsze[0] == p && pierwsze[1] == p, dwa = (pierwsze[0] == p ? 1 : 0) + (pierwsze[1] == p ? 1 : 0) + (pierwsze[2] == p ? 1 : 0) >= 2, sam = (pierwsze[0] == -1 || pierwsze[1] == -1) && pie >= .9;
        r.pewne = (oba && pie >= 1.2 || sam || dwa && pierwsze[2] == p && pie >= 1.3) && pie - drugi > .1;
        return r;
    }

    private double waga(String x) { Integer n = ile.get(x); return n == null ? 0 : 1 / (1 + Math.log(n)); }

    // ================================================================== numery domów
    private static final String[] JED = { "", "jeden", "dwa", "trzy", "cztery", "pięć", "sześć", "siedem", "osiem", "dziewięć" };
    private static final String[] NAST = { "dziesięć", "jedenaście", "dwanaście", "trzynaście", "czternaście", "piętnaście", "szesnaście", "siedemnaście", "osiemnaście", "dziewiętnaście" };
    private static final String[] DZ = { "", "", "dwadzieścia", "trzydzieści", "czterdzieści", "pięćdziesiąt", "sześćdziesiąt", "siedemdziesiąt", "osiemdziesiąt", "dziewięćdziesiąt" };
    private static final String[] STA = { "", "sto", "dwieście", "trzysta", "czterysta", "pięćset", "sześćset", "siedemset", "osiemset", "dziewięćset" };
    static final String[] LICZBY;
    static { List<String> l = new ArrayList<>(); for (String[] t : new String[][] { JED, NAST, DZ, STA }) for (String x : t) if (!x.isEmpty()) l.add(x); LICZBY = l.toArray(new String[0]); }

    /** „dwadzieścia trzy” → 23, „sto pięć” → 105; 0 = brak. */
    static int liczba(List<String> s) {
        int w = 0;
        for (String x : s) {
            int k;
            if ((k = Arrays.asList(STA).indexOf(x)) > 0) { if (w % 1000 != 0) break; w += k * 100; }
            else if ((k = Arrays.asList(DZ).indexOf(x)) > 0) { if (w % 100 != 0) break; w += k * 10; }
            else if ((k = Arrays.asList(NAST).indexOf(x)) >= 0) { if (w % 100 != 0) break; w += 10 + k; }
            else if ((k = Arrays.asList(JED).indexOf(x)) > 0) { if (w % 10 != 0 || w % 100 == 10) break; w += k; }
        }
        return w;
    }
    static int liczbaZ(String t) { List<String> l = new ArrayList<>(); for (String x : t.split(" ")) if (Arrays.asList(LICZBY).contains(x)) l.add(x); return liczba(l); }
}
