package pl.lewym90.x5;

import java.util.HashMap;
import java.util.Map;

/**
 * Co kierowca miał na myśli (od 1.26): głosują trzy słuchania tego samego zdania – lista poleceń surowa i oczyszczona oraz dyktowanie dowolnych słów.
 * Lista słów wygrywa w hałasie, dyktowanie – gdy ktoś mówi po swojemu. Zgoda dwóch z trzech wystarcza; gdy zdania są podzielone, X5 pyta.
 * Progi zmierzone na 389 zdaniach spoza listy (narzedzia/mowa/luzne.txt): cicho 89% od razu dobrze i 1% źle, przedtem 46% i 7%.
 */
final class Rozum {
    static final double PROG = 1.5, PRZEWAGA = 1.35;
    private static final double[] WAGA = { .9, 1, 1.4 };
    private Rozum() { }

    /** Oba słowniki słyszą to samo i to wyraźnie – na dyktowanie nie trzeba czekać. */
    static boolean oczywiste(TorMowy.Wynik a, TorMowy.Wynik b) {
        Polecenia.Wynik x = a.polecenie, y = b.polecenie;
        return x.id != null && x.id.equals(y.id) && !x.remis && !y.remis && Math.min(x.pewnosc * a.pewnoscSlow, y.pewnosc * b.pewnoscSlow) >= .85;
    }

    /** t = { surowy, oczyszczony, dyktowanie albo null }. */
    static TorMowy.Wynik glosuj(TorMowy.Wynik... t) {
        Map<String, Double> s = new HashMap<>(); int ile = 0;
        for (int i = 0; i < t.length; i++) {
            if (t[i] == null || t[i].polecenie.id == null) continue; ile++;
            Polecenia.Wynik p = t[i].polecenie; double c = t[i].pewnoscSlow;
            dodaj(s, p.id, WAGA[i] * Math.pow(p.pewnosc * (p.remis ? .7 : 1), 1.5) * Math.pow(c, 1.5));
            if (p.id2 != null) dodaj(s, p.id2, .25 * WAGA[i] * Math.pow(p.pewnosc2, 1.5) * c);
        }
        String n = null; double a = 0, b = 0; String n2 = null;
        for (Map.Entry<String, Double> e : s.entrySet()) { double v = e.getValue(); if (v > a) { b = a; n2 = n; a = v; n = e.getKey(); } else if (v > b) { b = v; n2 = e.getKey(); } }
        TorMowy.Wynik naj = null; double mx = -1;
        for (TorMowy.Wynik x : t) if (x != null && n != null && n.equals(x.polecenie.id)) { double v = x.polecenie.pewnosc * x.pewnoscSlow * (x.polecenie.remis ? .7 : 1); if (v > mx) { mx = v; naj = x; } }
        if (naj == null) { for (TorMowy.Wynik x : t) if (x != null && (naj == null || x.tekst.length() > naj.tekst.length())) naj = x; return naj; }
        TorMowy.Wynik w = new TorMowy.Wynik(); w.tekst = naj.tekst; w.pewnoscSlow = naj.pewnoscSlow; w.oczyszczony = naj.oczyszczony; w.dowolna = naj.dowolna; w.liczenieMs = naj.liczenieMs;
        Polecenia.Wynik p = new Polecenia.Wynik(), q = naj.polecenie; p.id = q.id; p.nazwa = q.nazwa; p.tekst = q.tekst; p.pewnosc = q.pewnosc; p.remis = q.remis; p.wzor = q.wzor; p.id2 = q.id2; p.nazwa2 = q.nazwa2; p.pewnosc2 = q.pewnosc2;
        for (TorMowy.Wynik x : t) if (x != null && n2 != null && n2.equals(x.polecenie.id)) { p.id2 = n2; p.nazwa2 = x.polecenie.nazwa; p.pewnosc2 = x.polecenie.pewnosc; }
        w.polecenie = p; w.zgoda = a >= (t.length > 2 && t[2] != null ? PROG : 1.0) && a > b * PRZEWAGA && mx >= .7;
        return w;
    }
    private static void dodaj(Map<String, Double> m, String k, double v) { Double x = m.get(k); m.put(k, x == null ? v : x + v); }
}
