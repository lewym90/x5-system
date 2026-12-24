package pl.lewym90.x5;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Zdania o przebiegu trasy (od 1.26): „do Krakowa przez Rzeszów”, „na Rzeszów i Kraków”, „trasą S19”, „siódemką”, „omiń Radom”, „zawsze jedź przez Rzeszów”.
 * Zdanie dzieli się na kawałki słowami, które coś znaczą, więc szyk jest dowolny. Ten sam pomysł działa w nawigacji (js/trasa.js) – zmiany robić w obu.
 */
final class Trasa {
    static final int CEL = 0, PRZEZ = 1, OMIN = 2;
    static final class Kawalek { int rola; String t; Kawalek(int r, String t) { rola = r; this.t = t; } @Override public String toString() { return "CPO".charAt(rola) + ":" + t; } }

    final List<Kawalek> miejsca = new ArrayList<>(); final Set<String> drogi = new LinkedHashSet<>(), ominDrogi = new LinkedHashSet<>();
    boolean pustyCel; boolean dom, praca, platne, autostrady, zapamietaj, zapomnij, ulubiona, jedz; String pref = "";

    private static final Set<String> POTEM = zbior("i oraz a potem pozniej dalej nastepnie plus tez takze");
    private static final Set<String> PYL = zbior("prosze mnie nas tam teraz sobie juz miasto miasta miejscowosc raczej najlepiej tylko koniecznie troche chce chcialbym wole moze byle zeby ale to tym razem tak jadac jechac jazda pojechac jedz jezdz jedziemy jade pojedz pojedzmy pojedziemy jezdzic jezdzimy jezdze prowadz poprowadz mi dzisiaj dzis zawsze od by centrum okolice okolic kierunek kierunku strone sie bardzo no wjedz zajedz lecimy lec ruszamy ruszaj trasa droga mam musze ulice ulica nawiguj zawiez kieruj dojechac wiez zabierz skocz unk");
    private static final String[][] RZECZ = { { "jedynk", "1" }, { "dwojk", "2" }, { "trojk", "3" }, { "czwork", "4" }, { "piatk", "5" }, { "szostk", "6" }, { "siodemk", "7" }, { "osemk", "8" }, { "dziewiatk", "9" }, { "dziesiatk", "10" }, { "jedenastk", "11" }, { "dwunastk", "12" }, { "trzynastk", "13" }, { "czternastk", "14" }, { "pietnastk", "15" }, { "szesnastk", "16" }, { "siedemnastk", "17" }, { "osiemnastk", "18" }, { "dziewietnastk", "19" }, { "dwudziestk", "20" }, { "piecdziesiatk", "50" } };
    private static final List<String> LICZ = Arrays.asList(("zero jeden dwa trzy cztery piec szesc siedem osiem dziewiec dziesiec jedenascie dwanascie trzynascie czternascie pietnascie szesnascie siedemnascie osiemnascie dziewietnascie "
            + "dwadziescia trzydziesci czterdziesci piecdziesiat szescdziesiat siedemdziesiat osiemdziesiat dziewiecdziesiat").split(" "));
    private static Set<String> zbior(String s) { return new HashSet<>(Arrays.asList(s.split(" "))); }

    private static String rzecz(String w) { for (String[] r : RZECZ) if (w.startsWith(r[0]) && w.length() <= r[0].length() + 2) return r[1]; return null; }

    /** Numer drogi od słowa i: { numer, ile słów } albo null. „es dziewiętnaście”, „a cztery”, „drogą krajową siedemdziesiąt cztery”, „siódemką”. */
    static String[] numer(String[] w, int i) {
        int n = w.length, k = i; String lit = "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(a|s|dk|dw)(\\d{1,3})").matcher(w[k]);
        if (m.matches()) return new String[] { (m.group(1).length() == 1 ? m.group(1).toUpperCase(java.util.Locale.ROOT) : "") + Integer.parseInt(m.group(2)), "1" };
        if (w[k].matches("s|es|eska|eske|eski|esce")) { lit = "S"; k++; } else if (w[k].matches("a|autostrad\\w*")) { lit = "A"; k++; } else if (w[k].matches("ekspresow\\w*")) { lit = "S"; k++; }
        else if (w[k].matches("dk|krajow\\w*|de")) { k++; if (k < n && w[k].equals("ka")) k++; }
        while (k < n && k < i + 5 && w[k].matches("tras\\w*|drog\\w*|numer\\w*|nr|a|es|s|krajow\\w*")) { if (w[k].equals("a")) lit = "A"; if (w[k].equals("es") || w[k].equals("s")) lit = "S"; k++; }
        if (k >= n) return null;
        if (w[k].matches("\\d{1,3}")) return new String[] { lit + Integer.parseInt(w[k]), String.valueOf(k + 1 - i) };
        String r = rzecz(w[k]); if (r != null) return new String[] { lit + r, String.valueOf(k + 1 - i) };
        int l = LICZ.indexOf(w[k]), v = 0; if (l < 1) return null;
        if (l < 20) { v = l; k++; } else { v = (l - 18) * 10; k++; int j = k < n ? LICZ.indexOf(w[k]) : -1; if (j > 0 && j < 10) { v += j; k++; } }
        return new String[] { lit + v, String.valueOf(k - i) };
    }

    private int rola = 4; private final List<String[]> buf = new ArrayList<>();   // 4 = początek zdania, przed pierwszym „do”: „inowrocławia autostradą…”, „warszawa przez radom”
    private void koniec() {
        List<String[]> l = new ArrayList<>(buf); buf.clear(); if (l.isEmpty() && rola == CEL) pustyCel = true; if (l.isEmpty() || rola < 0) return;
        List<List<String[]>> cz = new ArrayList<>(); cz.add(new ArrayList<>());
        for (String[] x : l) { if (POTEM.contains(x[1])) cz.add(new ArrayList<>()); else cz.get(cz.size() - 1).add(x); }
        for (List<String[]> c : cz) {
            while (!c.isEmpty() && PYL.contains(c.get(0)[1])) c.remove(0);
            while (!c.isEmpty() && PYL.contains(c.get(c.size() - 1)[1]) && !(c.size() > 1 && c.get(c.size() - 1)[1].equals("wole") && c.get(c.size() - 2)[0].endsWith("ą"))) c.remove(c.size() - 1);
            StringBuilder s = new StringBuilder(); for (String[] x : c) s.append(s.length() > 0 ? " " : "").append(x[0]);
            if (s.length() < 2) continue;
            if (rola == 4) { poczatek = s.toString(); continue; }
            int r = rola == 3 ? CEL : rola; miejsca.add(new Kawalek(r, s.toString())); na.add(rola == 3);
        }
    }
    String poczatek = "";
    private final List<Boolean> na = new ArrayList<>();          // kawałek po „na” (gdy jest też „do”, to miasto po drodze)

    /** null = w zdaniu nie ma nic o przebiegu trasy. */
    static Trasa rozbierz(String tekst) {
        String t0 = tekst.toLowerCase(java.util.Locale.ROOT).replaceAll("[,;.!?]+", " ").replaceAll("\\s+", " ").trim(); if (t0.isEmpty()) return null;
        Trasa o = new Trasa();
        if (t0.matches(".*(najszybszą|jak najszybciej).*")) o.pref = "fast"; else if (t0.contains("najkrótszą")) o.pref = "short";
        t0 = t0.replaceAll("(jak )?najszybciej|najszybszą( trasą| drogą)?|najkrótszą( trasą| drogą)?", " ");
        String t1 = t0.replaceAll("(^| )(moją|ulubioną|swoją|zwykłą|naszą|stałą)( (trasą|drogą))|(^| )(tak )?(jak|tam gdzie) (zwykle|zawsze|lubię|zazwyczaj|ostatnio)", " ");
        if (!t1.equals(t0)) o.ulubiona = true;
        String[] org = t1.trim().split("\\s+"), w = new String[org.length]; int n = w.length; for (int i = 0; i < n; i++) w[i] = Polecenia.prosto(org[i]).replace(" ", "");
        String c = String.join(" ", w); if (c.trim().isEmpty()) return null;
        if (c.matches(".*\\b(zapomnij|usun|skasuj|kasuj|wyczysc) (\\w+ ){0,3}(tras|droge|drogi).*")) o.zapomnij = true;
        if (c.matches(".*\\b(zapamietaj|zapisz|zachowaj|ustaw) (\\w+ ){0,4}(tras|droge|ulubion).*") && !c.matches(".*\\bustaw (trase|nawigacje|droge) (do|na)\\b.*") || c.matches(".*\\b(zawsze|na stale|za kazdym razem|tak chce jezdzic)\\b.*") || c.matches(".*\\bzapamietaj\\b.*\\b(do|przez|trasa)\\b.*")) o.zapamietaj = true;
        if (o.zapomnij) o.zapamietaj = false;
        o.jedz = c.matches(".*\\b(jedz|jedzmy|jedziemy|pojedzmy|pojedz|prowadz|poprowadz|nawiguj|ruszamy|ruszaj|lecimy|zawiez|kieruj)\\b.*");
        for (int i = 0; i < n; i++) {
            String x = w[i]; if (x.isEmpty()) continue; String nast = i + 1 < n ? w[i + 1] : "";
            if (x.matches("omijajac|omijaj|omijac|omin|ominmy|ominac|omijamy|unikaj|unikajac|unikac|pomijajac|pomin|pominieciem|objedz|objezdzajac|objechac|bez")) { o.na(OMIN); continue; }
            if (x.equals("z") && nast.equals("pominieciem")) continue;
            if (x.equals("nie")) {
                int k = i + 1; while (k < n && k < i + 4 && !w[k].matches("(przez|na|do|tras|drog|autostrad).*")) k++;
                boolean num = i + 1 < n && numer(w, i + 1) != null;
                if (k < n && w[k].matches("(przez|na|tras\\w*|drog\\w*|autostrad\\w*)") || num) { o.na(OMIN); if (k < n && w[k].matches("przez|na")) i = k; }
                continue;
            }
            if (x.matches("przez|via|poprzez|zahaczajac|zahacz")) { o.na(PRZEZ); if (nast.equals("o")) i++; if (x.equals("via") && nast.startsWith("carpati")) { o.drogi.add("S19"); o.rola = -1; i++; } continue; }
            String nz = x.startsWith("zakopiank") ? "47" : x.startsWith("gierkowk") ? "A1" : x.startsWith("berlink") ? "22" : null;
            if (nz != null) { o.koniec(); (o.rola == OMIN ? o.ominDrogi : o.drogi).add(nz); if (o.rola != OMIN) o.rola = -1; continue; }
            boolean wAdresie = (o.rola == CEL || o.rola == 3) && !o.buf.isEmpty() && (x.matches("\\d.*") || LICZ.contains(x));      // numer domu
            String prz = i > 0 ? w[i - 1] : "";
            if (!wAdresie && !x.equals("de")) {
                String[] nr = numer(w, i);
                boolean pewna = x.matches("(tras|drog|autostrad|ekspresow|krajow|szos).*|es|eska|s|dk|(a|s|dk)\\d+") || rzecz(x) != null || o.rola == PRZEZ || o.rola == OMIN || prz.matches("(tras|drog|autostrad|ekspresow|krajow).*") || x.equals("a") && nr != null && nr[0].startsWith("A");
                if (nr != null && pewna && !(x.equals("a") && !nr[0].startsWith("A"))) { o.koniec(); (o.rola == OMIN ? o.ominDrogi : o.drogi).add(nr[0]); i += Integer.parseInt(nr[1]) - 1; if (o.rola != OMIN && o.rola != PRZEZ) o.rola = -1; continue; }
            }
            if (x.startsWith("autostrad") || x.startsWith("ekspresow")) { if (o.rola == OMIN) o.autostrady = true; else { o.koniec(); o.pref = "fast"; o.rola = -1; } continue; }
            if (o.rola == OMIN && x.matches("(platn|oplat|bramek|bramk).*")) { o.platne = true; continue; }
            if (x.matches("(tras|drog|szos|krajow).*")) { if (o.rola != OMIN) o.na(-1); continue; }
            if (x.equals("do") || x.equals("w") && nast.matches("strone|kierunku")) {
                if (x.equals("w")) i++;
                String d = i + 1 < n ? w[i + 1] : "";
                if (d.matches("domu|domku")) { o.koniec(); o.dom = true; o.rola = -1; i++; continue; }
                if (d.matches("pracy|roboty|biura|firmy")) { o.koniec(); o.praca = true; o.rola = -1; i++; continue; }
                o.na(CEL); continue;
            }
            if (x.equals("na") || x.equals("kierunek")) {
                if (nast.matches("stale|pewno|razie|teraz")) { i++; continue; }
                if (o.rola == CEL && !o.buf.isEmpty()) {              // „do Lublina na Lipową 12”: dalszy ciąg adresu
                    StringBuilder s = new StringBuilder(); int k = i + 1; while (k < n && !w[k].matches("przez|via|omijajac|tras\\w*|drog\\w*|nie|bez|do")) s.append(w[k++]).append(' ');
                    String j = s.toString().trim(); boolean lb = j.matches(".*\\d.*") || Nazwy.liczbaZ(String.join(" ", Arrays.copyOfRange(org, Math.min(n, i + 1), k))) > 0;
                    if (lb || j.matches(".*\\b(ulic|alej|plac|osiedl|rond).*") || k == i + 2 && org[i + 1].endsWith("ą")) { o.buf.add(new String[] { org[i], x }); continue; }
                }
                o.na(3); continue;
            }
            if (x.equals("zawsze")) continue;
            if (o.rola >= 0) o.buf.add(new String[] { org[i], x });
        }
        o.koniec();
        // cel: ostatnie „do”, a bez niego ostatnie „na”; wcześniejsze to miasta po drodze
        int cel = -1; if (!o.dom && !o.praca) { for (int i = 0; i < o.miejsca.size(); i++) if (o.miejsca.get(i).rola == CEL && !o.na.get(i)) cel = i; if (cel < 0) for (int i = 0; i < o.miejsca.size(); i++) if (o.miejsca.get(i).rola == CEL) cel = i; }
        for (int i = 0; i < o.miejsca.size(); i++) if (i != cel && o.miejsca.get(i).rola == CEL) o.miejsca.get(i).rola = PRZEZ;
        for (java.util.Iterator<Kawalek> i = o.miejsca.iterator(); i.hasNext(); ) { Kawalek k = i.next(); if (k.rola == OMIN && Polecenia.prosto(k.t).matches("(korki|korkow|korek|zator\\w*|wypadek|miasta|swiatel|ten|tego|stad|muzyk\\w*|piosenk\\w*|dzwieku?)( .*)?")) i.remove(); }
        boolean cos = !o.drogi.isEmpty() || !o.ominDrogi.isEmpty() || o.zapamietaj || o.zapomnij, jestCel = cel >= 0 || o.dom || o.praca;
        for (Kawalek k : o.miejsca) if (k.rola != CEL) cos = true;
        return cos || jestCel && (o.platne || o.autostrady || !o.pref.isEmpty() || o.ulubiona) ? o : null;
    }
    private void na(int r) { koniec(); rola = r; }

    // ================================================================== z trzech słuchań jedna trasa
    /** Miejsca już rozpoznane: numery z listy Adresów. cel = -1, gdy w zdaniu go nie było. */
    static final class Wybrana {
        int cel = -1; boolean celNieznany, pewna; String celTekst = ""; final List<Integer> przez = new ArrayList<>(), omin = new ArrayList<>(); Trasa z; int braki; double ocena; String tekst = "";
        /** Wszystko, co z tego zdania wynikło, osobno – żeby dało się porównać trzy słuchania. */
        Set<String> czesci() {
            Set<String> s = new LinkedHashSet<>(); if (cel >= 0) s.add("C" + cel); for (int x : przez) s.add("P" + x); for (int x : omin) s.add("O" + x); for (String d : z.drogi) s.add("D" + d.replaceAll("^S(?=\\d)", "")); for (String d : z.ominDrogi) s.add("X" + d);
            if (z.dom) s.add("dom"); if (z.praca) s.add("praca"); if (z.zapomnij) s.add("zapomnij"); return s;
        }
        @Override public String toString() { return "cel " + (cel >= 0 ? "jest" : "brak") + ", przez " + przez.size() + ", drogi " + z.drogi + ", omijam " + omin.size() + " " + z.ominDrogi + (pewna ? ", pewna" : ", niepewna"); }
    }

    /** t = { lista nazw surowa, oczyszczona, dyktowanie }; gdzie = współrzędne miast (jak w Adresach), tu = pozycja auta albo null. null = zdanie nie jest o przebiegu trasy. */
    static Wybrana zloz(Nazwy nz, TorMowy.Wynik[] t, List<double[]> gdzie, double[] tu) {
        List<Wybrana> l = new ArrayList<>(); boolean niePrzez = false;
        if (t.length > 2 && t[2] != null) niePrzez = Polecenia.prosto(t[2].tekst).matches(".*\\b(nie|panie|banie) (przez|przed|na)\\b.*");
        for (TorMowy.Wynik x : t) {
            if (x == null || x.tekst.isEmpty()) continue; Trasa z = rozbierz(x.tekst); if (z == null) continue;
            Wybrana w = new Wybrana(); w.z = z; w.tekst = x.tekst; int ile = 0;
            for (Kawalek k : z.miejsca) {
                ile++; List<Nazwy.Trafienie> m = nz.miasta(k.t);
                if (k.rola == CEL) {
                    boolean adres = Nazwy.liczbaZ(k.t) > 0 || k.t.matches(".*\\d.*");
                    if (m.isEmpty() || adres) { Nazwy.Wynik q = nz.rozumiej("do " + k.t, 1); m = new ArrayList<>(); if (q.pierwsze() != null && q.pierwsze().ocena > .6) { m.add(q.pierwsze()); w.celTekst = q.numer > 0 ? String.valueOf(q.numer) : ""; } }
                    if (m.isEmpty()) { w.celNieznany = true; w.braki++; } else { w.cel = m.get(m.size() - 1).nr; for (int i = 0; i + 1 < m.size(); i++) if (!w.przez.contains(m.get(i).nr)) w.przez.add(m.get(i).nr); }
                } else if (m.isEmpty()) w.braki++; else for (Nazwy.Trafienie q : m) { List<Integer> g = k.rola == OMIN ? w.omin : w.przez; if (!g.contains(q.nr)) g.add(q.nr); }
            }
            if (w.cel < 0 && !z.dom && !z.praca) { List<Nazwy.Trafienie> m = nz.miasta(z.poczatek); if (!m.isEmpty()) { w.cel = m.get(m.size() - 1).nr; w.braki++; } else if (z.pustyCel) { w.celNieznany = true; w.braki++; } }
            // „a nie przez Radom”: lista słów gubi „nie”, dyktowanie je słyszy
            if (niePrzez && w.omin.isEmpty() && z.ominDrogi.isEmpty() && !w.przez.isEmpty() && x != t[2]) w.omin.add(w.przez.remove(w.przez.size() - 1));
            w.omin.removeAll(w.przez); w.przez.remove((Integer) w.cel);
            // miasto kompletnie nie po drodze (Września w drodze z Lublina do Krakowa) to przesłyszenie
            if (tu != null && gdzie != null && w.cel >= 0 && gdzie.get(w.cel) != null) for (int p : w.przez) { double[] c = gdzie.get(w.cel), v = gdzie.get(p); double prosto = Zagr.odl(tu, c), naokolo = Zagr.odl(tu, v) + Zagr.odl(v, c); if (naokolo > prosto * 1.9 + 60_000) w.braki++; }
            boolean cos = !w.przez.isEmpty() || !w.omin.isEmpty() || !z.drogi.isEmpty() || !z.ominDrogi.isEmpty() || z.zapamietaj || z.zapomnij || (w.cel >= 0 || z.dom || z.praca) && (z.platne || z.autostrady || z.ulubiona || !z.pref.isEmpty());
            if (!cos) continue;
            w.ocena = x.pewnoscSlow * (1 - .35 * w.braki) + .06 * w.czesci().size(); l.add(w);
        }
        if (l.isEmpty()) return null;
        Wybrana naj = null; double nw = -1;
        for (Wybrana a : l) { double o = a.ocena; Set<String> c = a.czesci(); for (Wybrana b : l) if (b != a) { Set<String> d = b.czesci(); if (d.equals(c)) o += b.ocena; else if (!d.isEmpty() && c.containsAll(d)) o += .85 * b.ocena; } if (o > nw) { nw = o; naj = a; } }
        // pewna: nic nie brakuje, a każdą część słyszały dwa razy albo raz, ale bardzo wyraźnie
        boolean ok = naj.braki == 0 && !naj.celNieznany; double cn = 0; for (int i = 0; i < l.size(); i++) if (l.get(i) == naj) cn = naj.ocena - .06 * naj.czesci().size();
        for (String x : naj.czesci()) { int n = 0; for (Wybrana b : l) if (b.czesci().contains(x)) n++; if (n < 2 && cn < .93) ok = false; }
        naj.pewna = ok; return naj;
    }
    private static final class Zagr { static double odl(double[] a, double[] b) { double k = Math.cos(Math.toRadians((a[0] + b[0]) / 2)); return Math.hypot(a[0] - b[0], (a[1] - b[1]) * k) * 111_195; } }

    String cel() { for (Kawalek k : miejsca) if (k.rola == CEL) return k.t; return ""; }

    /** „przez Rzeszów, trasą S19, omijając Radom”. */
    static String opis(List<String> przez, Set<String> drogi, List<String> omin) {
        List<String> c = new ArrayList<>();
        if (!przez.isEmpty()) c.add("przez " + razem(przez));
        List<String> d = new ArrayList<>(); for (String x : drogi) d.add((x.startsWith("A") ? "autostradą " : x.startsWith("S") ? "trasą " : "drogą ") + x); if (!d.isEmpty()) c.add(razem(d));
        if (!omin.isEmpty()) c.add("omijając " + razem(omin));
        return String.join(", ", c);
    }
    private static String razem(List<String> l) { return l.size() < 2 ? String.join("", l) : String.join(", ", l.subList(0, l.size() - 1)) + " i " + l.get(l.size() - 1); }

    @Override public String toString() { return (dom ? "DOM " : "") + (praca ? "PRACA " : "") + miejsca + (drogi.isEmpty() ? "" : " D" + drogi) + (ominDrogi.isEmpty() ? "" : " OD" + ominDrogi) + (platne ? " bezplatnych" : "") + (autostrady ? " bezautostrad" : "") + (zapamietaj ? " ZAP" : "") + (zapomnij ? " ZAPOMNIJ" : "") + (ulubiona ? " ULUB" : "") + (pref.isEmpty() ? "" : " " + pref); }
}
