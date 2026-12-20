package pl.lewym90.x5;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Porządkowanie tytułów z YouTube przez Bluetooth (1.10). Czysta Java – bez Robolectric. */
public class UtworTest {
    private static void sprawdz(String t, String w, String oczT, String oczW) { sprawdz(t, w, "", oczT, oczW); }
    private static void sprawdz(String t, String w, String album, String oczT, String oczW) {
        String[] r = Utwor.czysc(t, w, album);
        assertEquals("tytuł z „" + t + "”", oczT, r[0]);
        assertEquals("wykonawca z „" + t + "” / „" + w + "”", oczW, r[1]);
    }

    @Test public void youtube() {
        sprawdz("Dawid Podsiadło - Małomiasteczkowy (Official Video)", "DawidPodsiadloVEVO", "Małomiasteczkowy", "Dawid Podsiadło");
        sprawdz("Taylor Swift - Anti-Hero (Official Music Video)", "TaylorSwiftVEVO", "Anti-Hero", "Taylor Swift");
        sprawdz("sanah – Szampan [Official Audio]", "sanah", "Szampan", "sanah");
        sprawdz("Imagine Dragons - Believer (Lyrics)", "7clouds", "Believer", "Imagine Dragons");
        sprawdz("Kwiat Jabłoni - Dziś późno pójdę spać (Oficjalny teledysk)", "Kwiat Jabłoni", "Dziś późno pójdę spać", "Kwiat Jabłoni");
        sprawdz("The Weeknd - Blinding Lights (Official Video 4K)", "The Weeknd", "Blinding Lights", "The Weeknd");
        sprawdz("Linkin Park - Numb [Official Music Video] [4K UPGRADE] – Linkin Park", "Linkin Park", "Numb [4K UPGRADE] – Linkin Park", "Linkin Park");
        sprawdz("Bad Bunny - Monaco | Official Video", "Bad Bunny", "Monaco", "Bad Bunny");
        sprawdz("Song name #shorts #music", "Some Channel", "Song name", "Some Channel");
        sprawdz("Daft Punk - Get Lucky (Official Audio) ft. Pharrell Williams, Nile Rodgers", "Daft Punk", "Get Lucky ft. Pharrell Williams, Nile Rodgers", "Daft Punk");
        sprawdz("Blinding Lights", "The Weeknd - Topic", "Blinding Lights", "The Weeknd");
        sprawdz("Quebonafide - Bubbletea (feat. Daria Zawiałow)", "QueQuality", "Bubbletea (feat. Daria Zawiałow)", "Quebonafide");
        sprawdz("Ed Sheeran - Shape of You (Official Music Video)", "Ed Sheeran", "Shape of You", "Ed Sheeran");
        sprawdz("Coldplay - Yellow (Official Video)", "Warner Music", "Yellow", "Coldplay");
    }

    @Test public void porzadneOpisyBezZmian() {
        sprawdz("Bohemian Rhapsody - Remastered 2011", "Queen", "A Night at the Opera", "Bohemian Rhapsody - Remastered 2011", "Queen");
        sprawdz("Bohemian Rhapsody - Remastered 2011", "Queen", "Bohemian Rhapsody - Remastered 2011", "Queen");
        sprawdz("Anti-Hero", "Taylor Swift", "Anti-Hero", "Taylor Swift");
        sprawdz("Jay-Z", "Someone", "Jay-Z", "Someone");
        sprawdz("Live Forever (Live)", "Oasis", "Live Forever (Live)", "Oasis");
        sprawdz("Love of My Life - Live at Rock in Rio", "Queen", "Love of My Life - Live at Rock in Rio", "Queen");
        sprawdz("Some Song - Acoustic", "Band", "Album", "Some Song - Acoustic", "Band");
        sprawdz("Hey Jude - Remastered 2015", "The Beatles", "1", "Hey Jude - Remastered 2015", "The Beatles");
        sprawdz("Who Wants To Live Forever - Remastered", "Queen", "A Kind Of Magic", "Who Wants To Live Forever - Remastered", "Queen");
        sprawdz("Blink-182 - All The Small Things", "", "All The Small Things", "Blink-182");
        sprawdz("Wonderwall - Remastered", "", "Wonderwall - Remastered", "");
        sprawdz("", "", "", "");
    }
}
