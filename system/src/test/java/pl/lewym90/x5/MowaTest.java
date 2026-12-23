package pl.lewym90.x5;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Random;

import static org.junit.Assert.*;

/** Od 1.21: rozumienie poleceń, filtr szumu, dwa kanały mikrofonu. Rozpoznawanie na nagraniach z dmuchawą: narzedzia/mowa. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class MowaTest {
    private static final String[][] ZDANIA = {
            { "zadzwoń do mamy", "tel.zadzwon" }, { "prowadź do domu", "nawi.dom" }, { "następna piosenka", "muzyka.nastepna" }, { "jaka będzie jutro pogoda", "pogoda" },
            { "zatankowałem siedemdziesiąt litrów", "auto.tankowanie" }, { "zatankować czterdzieści pięć litrów", "auto.tankowanie" }, { "gdzie zaparkowałem", "auto.parking" },
            { "gdzie zaparkować", "auto.parking" }, { "znajdź parking", "punkty.parking" }, { "stacja paliw", "punkty.paliwo" }, { "złapałem gumę", "punkty.gumy" }, { "włącz muzykę", "muzyka.graj" },
            { "wyłącz muzykę", "muzyka.pauza" }, { "trochę ciszej", "glos.mniej" }, { "zgłoś fotoradar", "droga.radar" }, { "ile mogę tu jechać", "droga.limit" }, { "która godzina", "godzina" },
            { "zakończ jazdę służbową", "jazda.koniec" }, { "zakończ trasę", "nawi.koniec" }, { "wracamy do domu", "nawi.dom" }, { "co mam dziś w kalendarzu", "kalendarz.dzis" }, { "puść coś innego", "muzyka.nastepna" }, { "chce mi się kawy", "punkty.kawiarnia" }, { "ile jeszcze przejadę", "auto.zasieg" }, { "znajdź restaurację po drodze", "punkty.restauracja" } };

    @Test public void polecenia() throws Exception {
        Polecenia p = Sluch.polecenia(RuntimeEnvironment.getApplication());
        assertTrue(p.ile() >= 90); assertTrue(p.gramatyka.contains("prowadź do domu") && p.gramatyka.contains("[unk]"));
        StringBuilder zle = new StringBuilder();
        for (String[] z : ZDANIA) { Polecenia.Wynik w = p.rozumiej(z[0]); if (!z[1].equals(w.id) || w.remis) zle.append(z[0]).append(" → ").append(w).append('\n'); }
        assertEquals("", zle.toString());
        for (String id : Sprawdzian.SENS) assertTrue(id, p.zna(id));
        // niepełne i niejednoznaczne: X5 prosi o powtórzenie, nie zgaduje
        for (String t : new String[] { "", "gdzie jest najbliższa", "muszę", "do", "włącz", "za" }) { TorMowy.Wynik w = new TorMowy.Wynik(); w.pewnoscSlow = 1; w.polecenie = p.rozumiej(t); assertFalse(t + " → " + w.polecenie, w.pewny()); }
    }

    @Test public void filtrZdejmujeSzumIZostawiaGlos() {
        Random r = new Random(3);
        float[] x = new float[32000];
        for (int i = 0; i < x.length; i++) x[i] = (float) (r.nextGaussian() * 1000 + (i >= 16000 && i < 24000 ? 4000 * Math.sin(2 * Math.PI * 700 * i / 16000) : 0));
        Odszum o = new Odszum();
        for (int i = 0; i < x.length; i += 1600) { float[] k = java.util.Arrays.copyOfRange(x, i, i + 1600); o.licz(k, 1600); System.arraycopy(k, 0, x, i, 1600); }
        double sz = moc(x, 9000, 15000), gl = moc(x, 18000, 23000);
        assertTrue("szum " + sz, sz < 350); assertTrue("głos " + gl, gl > 2300 && gl < 3200);
    }

    @Test public void dwaKanalyMikrofonu() {
        // lewy: sam szum; prawy: mowa – średnia i lewy mają mniejszy odstęp
        Random r = new Random(5);
        Sluch.Probki p = new Sluch.Probki(48000, 2);
        float[][] o = new float[3][32000];
        for (int b = 0; b < 20; b++) {
            short[] we = new short[9600];
            for (int i = 0; i < 4800; i++) { int t = b * 4800 + i; we[2 * i] = (short) (r.nextGaussian() * 1500); we[2 * i + 1] = (short) (r.nextGaussian() * 300 + (b >= 8 && b < 16 ? 5000 * Math.sin(2 * Math.PI * 900 * t / 48000.0) : 0)); }
            float[][] k = p.dodaj(we);
            for (int j = 0; j < 3; j++) System.arraycopy(k[j], 0, o[j], b * 1600, 1600);
        }
        double l = Sluch.odstep(o[0]), pr = Sluch.odstep(o[1]), s = Sluch.odstep(o[2]);
        assertTrue(l + " " + pr + " " + s, pr > s + 3 && s > l && l < 3);
        assertEquals("ton bez strat i skoków", 5000 / Math.sqrt(2), moc(o[1], 14000, 24000), 150);
    }

    @Test public void probkiMulaw() {
        for (int v : new int[] { 0, 5, -5, 300, -1000, 12000, -32767, 32767 }) {
            int u = ~Sluch.ulaw((short) v) & 0xff, e = u >> 4 & 7, d = ((u & 15) << 3) + 132 << e; d -= 132; if ((u & 0x80) != 0) d = -d;
            assertEquals(v, d, Math.abs(v) * .04 + 8);
        }
    }

    private static double moc(float[] x, int a, int b) { double s = 0; for (int i = a; i < b; i++) s += x[i] * x[i]; return Math.sqrt(s / (b - a)); }
}
