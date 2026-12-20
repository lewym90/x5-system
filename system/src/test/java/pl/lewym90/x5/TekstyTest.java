package pl.lewym90.x5;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Skracanie napisów na kartach Startu: dopiski wydania w tytułach i „godz.” w czasie jazdy. */
public class TekstyTest {

    @Test public void tytulBezDopiskow() {
        assertEquals("Don't Stop Me Now", StartNowy.krotkiTytul("Don't Stop Me Now - Remastered 2011"));
        assertEquals("Bohemian Rhapsody", StartNowy.krotkiTytul("Bohemian Rhapsody - Remastered 2011"));
        assertEquals("Hotel California", StartNowy.krotkiTytul("Hotel California (2013 Remaster)"));
        assertEquals("Wonderwall", StartNowy.krotkiTytul("Wonderwall (Remastered)"));
        assertEquals("Blinding Lights", StartNowy.krotkiTytul("Blinding Lights (Radio Edit)"));
        assertEquals("Hey Jude", StartNowy.krotkiTytul("Hey Jude - Remastered 2015"));
        assertEquals("Imagine", StartNowy.krotkiTytul("Imagine – 2010 Digital Remaster"));
        assertEquals("Strawberry Fields", StartNowy.krotkiTytul("Strawberry Fields [Mono Version]"));
        // treść utworu zostaje
        assertEquals("Bohemian Rhapsody (Live at Wembley Stadium, 13 July 1986)", StartNowy.krotkiTytul("Bohemian Rhapsody (Live at Wembley Stadium, 13 July 1986) – Remastered 2011"));
        assertEquals("Jolka, Jolka pamiętasz", StartNowy.krotkiTytul("Jolka, Jolka pamiętasz"));
        assertEquals("Remaster", StartNowy.krotkiTytul("Remaster"));
        assertEquals("Mono", StartNowy.krotkiTytul("Mono"));
        assertEquals("", StartNowy.krotkiTytul(""));
    }

    @Test public void czasKrotko() {
        assertEquals("13 h 47 min", StartNowy.krotko("13 godz. 47 min"));
        assertEquals("1 h", StartNowy.krotko("1 godz."));
        assertEquals("25 min", StartNowy.krotko("25 min"));
        assertEquals("Przyjazd 23:59 · 1 234 km · 2 h 5 min", StartNowy.krotko("Przyjazd 23:59 · 1 234 km · 2 godz. 5 min"));
    }

    @Test public void czasUtworu() {
        assertEquals("3:58", Glowna.czasUtworu(238_000));
        assertEquals("0:05", Glowna.czasUtworu(5_000));
        assertEquals("1:06:39", Glowna.czasUtworu(3_999_000));
    }
}
