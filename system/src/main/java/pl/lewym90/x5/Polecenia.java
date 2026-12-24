package pl.lewym90.x5;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Co X5 rozumie głosem (od 1.21): 90 poleceń po kilkadziesiąt zwrotów (assets/glos/polecenia.json, źródło: narzedzia/mowa/polecenia.txt).
 * Z tych zwrotów powstaje słownik dla rozpoznawania – radio szuka tylko słów, które mają sens w aucie – a potem ten sam zbiór
 * mówi, o które polecenie chodziło, także gdy kierowca powie to inaczej albo część słów zginie w szumie.
 */
final class Polecenia {
    static final class Wynik {
        String id, nazwa = "", id2, nazwa2 = "", tekst = ""; double pewnosc, pewnosc2; boolean remis, wzor;   // id2: drugie najbliższe, na pytanie „o co chodziło?”
        @Override public String toString() { return id == null ? "nic" : id + " " + Math.round(pewnosc * 100) + "%" + (remis ? " (niejednoznaczne)" : ""); }
    }
    private static final class Zwrot { int nr; int[] s; double waga; }

    private static final Set<String> LICZBY = new HashSet<>(Arrays.asList(("jeden dwa trzy cztery piec szesc siedem osiem dziewiec dziesiec jedenascie dwanascie trzynascie czternascie pietnascie "
            + "szesnascie siedemnascie osiemnascie dziewietnascie dwadziescia trzydziesci czterdziesci piecdziesiat szescdziesiat siedemdziesiat osiemdziesiat dziewiecdziesiat sto dwiescie trzysta czterysta piecset szescset").split(" ")));
    private static final Set<String> WTRACENIA = new HashSet<>(Arrays.asList("po drodze mi mnie sie prosze troche czy no to tak a i jeszcze teraz dla".split(" ")));   // nic nie zmieniają
    private static final Set<String> OGOLNE = new HashSet<>(Arrays.asList("gdzie gdzies jest jestem sa najblizsza najblizszy najblizsze najtansza jakas jakis jakies szukam szukaj znajdz musze chce chcialbym moge mozna potrzebuje do na w z tu tutaj".split(" ")));   // same z siebie nie mówią, o co chodzi
    private static final double OBCE = 0.34;                       // waga słowa, którego nie ma w żadnym zwrocie

    final String gramatyka;                                         // dla rozpoznawania mowy
    private final List<String> id = new ArrayList<>(), nazwy = new ArrayList<>(), slowa = new ArrayList<>(), teksty = new ArrayList<>();
    private final List<Zwrot> zwroty = new ArrayList<>();
    private final double[] waga;
    private static final class Wzor { String id; java.util.regex.Pattern r; }
    private final List<Wzor> wzory = new ArrayList<>();             // znaczenie po słowach kluczowych (narzedzia/mowa/wzory.txt), pierwszy pasujący wygrywa

    Polecenia(String json) throws Exception {
        JSONArray a = new JSONObject(json).getJSONArray("polecenia"), gr = new JSONArray();
        Map<String, Integer> nr = new HashMap<>();
        List<Set<Integer>> uzyte = new ArrayList<>();
        Set<String> bylo = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONArray p = a.getJSONArray(i), z = p.getJSONArray(2);
            id.add(p.getString(0)); nazwy.add(p.getString(1));
            Set<Integer> w = new HashSet<>();
            for (int j = 0; j < z.length(); j++) {
                gr.put(z.getString(j)); if (p.getString(0).startsWith("nawi") || p.getString(0).startsWith("punkty")) teksty.add(z.getString(j));
                LinkedHashSet<Integer> s = new LinkedHashSet<>();
                for (String x : slowa(z.getString(j))) { Integer n = nr.get(x); if (n == null) { nr.put(x, n = slowa.size()); slowa.add(x); } s.add(n); }
                if (!bylo.add(i + " " + s)) continue;
                Zwrot q = new Zwrot(); q.nr = i; q.s = new int[s.size()];
                int k = 0; for (int n : s) q.s[k++] = n;
                zwroty.add(q); w.addAll(s);
            }
            uzyte.add(w);
        }
        JSONArray wz = new JSONObject(json).optJSONArray("wzory");
        for (int i = 0; wz != null && i < wz.length(); i++) { Wzor x = new Wzor(); x.id = wz.getJSONArray(i).getString(0); String r = wz.getJSONArray(i).getString(1); x.r = r.equals("{czest}") ? null : java.util.regex.Pattern.compile(r); wzory.add(x); }
        gr.put("[unk]");
        gramatyka = gr.toString();
        int[] ile = new int[slowa.size()];
        for (Set<Integer> w : uzyte) for (int n : w) ile[n]++;
        waga = new double[ile.length];                              // słowo z wielu poleceń („włącz”) mówi mało, z jednego („fotoradar”) – dużo
        for (int i = 0; i < ile.length; i++) waga[i] = Math.log(1 + (double) id.size() / ile[i]) / Math.log(1 + id.size());
        for (Zwrot z : zwroty) for (int n : z.s) z.waga += waga[n];
    }

    static String prosto(String s) {
        return Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^a-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
    }

    private static String[] slowa(String t) {
        String p = prosto(t);
        if (p.isEmpty()) return new String[0];
        String[] w = p.split(" ");
        for (int i = 0; i < w.length; i++) {
            if (LICZBY.contains(w[i])) w[i] = "#";
            else if (w[i].equals("zatankowalem") || w[i].equals("tankowalem")) w[i] = "zatankowac";
            else if (w[i].equals("zaparkowalem")) w[i] = "zaparkowac";
        }
        return w;
    }

    /** To samo słowo w innej odmianie: „piosenkę” i „piosenka”. */
    private static double podobne(String a, String b) {
        if (a.equals(b)) return 1;
        if (a.length() < 4 || b.length() < 4 || a.startsWith("jest") || b.startsWith("jest")) return 0;      // „gdzie jest” to nie „gdzie jestem”
        int n = 0, m = Math.max(a.length(), b.length());
        while (n < a.length() && n < b.length() && a.charAt(n) == b.charAt(n)) n++;
        return n >= 4 && m - n <= 2 ? .9 : n >= 5 && m - n <= 4 ? .75 : 0;
    }

    /** Najpierw wzory znaczeń (dowolny szyk i odmiana), a gdy żaden nie pasuje – podobieństwo do znanych zwrotów. */
    Wynik rozumiej(String tekst) {
        Wynik f = podobienstwo(tekst); if (wzory.isEmpty()) return f;
        String t = prosto(tekst), traf = null; if (t.isEmpty()) return f;
        for (Wzor x : wzory) if (x.r == null ? czestotliwosc(t) > 0 : x.r.matcher(t).find()) { traf = x.id; break; }
        if (traf == null) return f;
        int nr = id.indexOf(traf); if (nr < 0) return f;
        String stare = f.id;
        if (!traf.equals(f.id)) { f.id2 = f.id; f.nazwa2 = f.nazwa; f.pewnosc2 = f.pewnosc; }
        // zwykła prośba ma kilka słów; w długim zdaniu jedno słowo kluczowe znaczy mniej
        f.id = traf; f.nazwa = nazwy.get(nr); f.pewnosc = Math.max(traf.equals(stare) ? f.pewnosc : 0, t.split(" ").length <= 7 ? .95 : .85); f.remis = false; f.wzor = true;
        return f;
    }

    /** „dziewięćdziesiąt trzy i trzy”, „sto jeden przecinek pięć” → 93300 kHz; 0 = to nie częstotliwość FM. */
    static int czestotliwosc(String t) {
        String[] w = prosto(t).split(" "); int c = 0, i = 0;
        for (; i < w.length; i++) { int k = LICZ.indexOf(w[i]); if (w[i].matches("\\d{2,3}")) c = Integer.parseInt(w[i]); else if (w[i].equals("sto")) c = 100; else if (k >= 20) c += (k - 18) * 10; else if (k > 0 && (c == 100 || c >= 80 && k < 10 && c % 10 == 0)) c += k; else if (c >= 87) break; else c = 0; }
        if (c < 87 || c > 108) return 0;
        for (int j = i; j < w.length && j < i + 2; j++) { int k = w[j].matches("\\d") ? Integer.parseInt(w[j]) : LICZ.indexOf(w[j]); if (k >= 0 && k < 10 && j > i) return c * 1000 + k * 100; if (!w[j].matches("i|przecinek|kropka|a")) break; }
        return prosto(t).matches(".*(czestotliw|megaherc|fm).*") ? c * 1000 : 0;
    }
    private static final List<String> LICZ = Arrays.asList(("zero jeden dwa trzy cztery piec szesc siedem osiem dziewiec dziesiec jedenascie dwanascie trzynascie czternascie pietnascie szesnascie siedemnascie osiemnascie dziewietnascie "
            + "dwadziescia trzydziesci czterdziesci piecdziesiat szescdziesiat siedemdziesiat osiemdziesiat dziewiecdziesiat").split(" "));

    Wynik podobienstwo(String tekst) {
        Wynik w = new Wynik(); w.tekst = tekst;
        LinkedHashSet<String> s = new LinkedHashSet<>(Arrays.asList(slowa(tekst)));
        if (s.isEmpty()) return w;
        double suma = 0;
        double[] trafia = new double[slowa.size()];
        for (String x : s) {
            double q = OBCE;
            for (int i = 0; i < trafia.length; i++) { double p = podobne(slowa.get(i), x); if (p > trafia[i]) trafia[i] = p; if (p == 1) q = waga[i]; }
            suma += WTRACENIA.contains(x) ? .08 : q;
        }
        double naj = 0; int nr = -1, nr2 = -1; double drugi = 0;
        for (Zwrot z : zwroty) {
            double h = 0;
            boolean tresc = false;                              // samo „trochę” albo „proszę” o niczym nie mówi
            for (int n : z.s) { h += waga[n] * trafia[n]; if (trafia[n] > 0 && !WTRACENIA.contains(slowa.get(n)) && !OGOLNE.contains(slowa.get(n)) && !slowa.get(n).equals("#")) tresc = true; }
            if (h == 0 || !tresc) continue;
            double f = 2 * h / (suma + z.waga);
            if (f > naj + 1e-9) { if (z.nr != nr) { drugi = naj; nr2 = nr; } naj = f; nr = z.nr; }
            else if (z.nr != nr && f > drugi) { drugi = f; nr2 = z.nr; }
        }
        if (nr < 0) return w;
        w.id = id.get(nr); w.nazwa = nazwy.get(nr); w.pewnosc = Math.min(1, naj); w.remis = naj - drugi < 0.02; if (nr2 >= 0) { w.id2 = id.get(nr2); w.nazwa2 = nazwy.get(nr2); w.pewnosc2 = drugi; }
        return w;
    }

    /** Cele, które X5 zna z nazwy („domu”, „biedronki”, „stacji paliw”) – do drugiego słuchania zdań „jedź do…”. */
    List<String> cele() {
        Set<String> w = new LinkedHashSet<>();
        for (int i = 0; i < teksty.size(); i++) { String t = teksty.get(i); for (String p : new String[] { "jedź do ", "jedź na ", "prowadź do " }) if (t.startsWith(p) && t.length() > p.length()) w.add(t.substring(p.length())); }
        w.remove("miasta"); w.remove("ulicę");
        return new ArrayList<>(w);
    }

    /** O jeździe albo dzwonieniu mówi już pierwsze słowo – reszty zdania X5 słucha drugi raz, wśród nazw. */
    static boolean oJezdzie(String t) { return (" " + prosto(t)).matches(".* (jedz|jedzmy|jedziemy|pojedziemy|pojedz|jade|prowadz|poprowadz|zawiez|wiez|zabierz|kieruj|lecimy|ruszamy|skocz|dojechac|trasa|jechac|nawigacja)( .*)?") && !prosto(t).matches("(wylacz|zakoncz|koniec|skoncz|wycisz|przerwij|anuluj|omijaj|omin|inna|szybsza|jak|pokaz|otworz|wlacz|ile|gdzie|czy|kiedy).*"); }
    /** „przez Rzeszów”, „omiń Radom”, „trasą S19”: w zdaniu mogą być miasta i drogi. */
    static boolean oTrasie(String t) { String p = prosto(t); return (" " + p).matches(".* (przez|omijaj\\w*|omin\\w*|ominac|trasa|autostrada|krajowa|zawsze|zapomnij|\\w+nastka|siodemka|dwojka|czworka|osemka|szostka) .*") && !p.matches(".*\\b(kork|zator|platn|oplat|piosenk|utwor|kawalek|radi|stacj|cala|szybsz|inna).*"); }
    static boolean oDzwonieniu(String t) { return (" " + prosto(t)).matches(".* (zadzwon|dzwon|polacz|polaczyc|telefon) (do|z|mnie).*"); }

    int ile() { return id.size(); }
    boolean zna(String i) { return id.contains(i); }
}
