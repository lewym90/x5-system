package pl.lewym90.x5;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Porządkuje tytuł i wykonawcę z YouTube (od 1.10). Przez Bluetooth iPhone podaje tytuł filmu i nazwę kanału, np.
 * „Dawid Podsiadło – Małomiasteczkowy (Official Video)” / „DawidPodsiadloVEVO” → „Małomiasteczkowy” / „Dawid Podsiadlo”.
 * Porządne opisy (Spotify, YouTube Music) zostają bez zmian.
 */
final class Utwor {
    private Utwor() {}

    /** Dopiski filmów: „(Official Video)”, „[Official Music Video 4K]”, „(Lyrics)”, „(Oficjalny teledysk)”, „(Audio)”… */
    private static final Pattern NAWIAS = Pattern.compile(
            "\\s*[(\\[【]\\s*(?:(?:the\\s+)?official|oficjalny|oficjalne|offizielles|clip\\s+officiel|video\\s+oficial)?\\s*"
            + "(?:hd\\s+|4k\\s+|hq\\s+)?(?:music\\s+|lyrics?\\s+|lyric\\s+|audio\\s+|animated\\s+|performance\\s+)?"
            + "(?:video|videoclip|clip|audio|lyrics?|lyric\\s+video|visuali[sz]er|teledysk|wideoklip|musikvideo|hd|hq|4k|full\\s+hd|1080p|official)"
            + "(?:\\s+(?:hd|hq|4k|remastered(?:\\s+4k)?|\\d{4}))?\\s*[)\\]】]",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Ogony bez nawiasu: „… | Official Video”, „… - Official Audio”, „… #shorts”. */
    private static final Pattern OGON = Pattern.compile(
            "\\s*(?:\\||[-–—])\\s*(?:official|oficjalny|oficjalne)\\b.*$|\\s*\\|\\s*(?:lyrics?|audio|video|teledysk|tekst)\\b.*$|\\s+#\\S+(?:\\s+#\\S+)*\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern SAMO_OFFICIAL = Pattern.compile("\\s+(?:official\\s+(?:music\\s+)?(?:video|audio)|oficjalny\\s+teledysk)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern MYSLNIK = Pattern.compile("\\s+[-–—]\\s+|\\s*[-–—]{2}\\s*|\\s+-(?=\\S)|(?<=\\S)-\\s+");
    private static final Pattern KANAL_OGON = Pattern.compile(
            "\\s*(?:[-–—]\\s*topic|vevo|\\s+official(?:\\s+channel)?|\\s+oficjalny(?:\\s+kanał)?)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** Kanały wytwórni i stacji – ich nazwa to nie wykonawca. */
    private static final Pattern ETYKIETA = Pattern.compile("(?:\\bmusic|\\brecords|\\btv|\\bentertainment|\\bmuzyka|\\bnagrania)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** Prawa część „A – B”, która jest wersją utworu, a nie tytułem: „Live at Wembley”, „Acoustic”, „Radio Edit”. */
    private static final Pattern WERSJA = Pattern.compile(
            "^(?:live\\b|acoustic|akustycznie|unplugged|instrumental|demo\\b|bonus|remix|edit\\b|from\\s|z\\s+filmu|.*\\b(?:version|wersja|mix|edit|remaster(?:ed)?|session|sessions)\\b)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    static String[] czysc(String tytul, String wykonawca) { return czysc(tytul, wykonawca, ""); }

    /** {tytuł, wykonawca} do pokazania. Pusty album = najpewniej film z YouTube (Spotify i Apple Music zawsze podają album). */
    static String[] czysc(String tytul, String wykonawca, String album) {
        String t = tytul == null ? "" : tytul.trim();
        String w = wykonawca == null ? "" : wykonawca.trim();
        if (t.isEmpty()) return new String[] { t, w };
        String kanal = kanal(w);
        boolean kanalowy = w.isEmpty() || !kanal.equals(w) || ETYKIETA.matcher(w).find();
        String tt = bezDopiskow(t);
        // „Wykonawca – Tytuł” w tytule filmu
        String[] cz = MYSLNIK.split(tt, 2);
        // „… – Remastered 2011” to nie wykonawca i tytuł
        if (cz.length == 2 && MYSLNIK.split(StartNowy.krotkiTytul(tt), 2).length == 2 && !cz[0].trim().isEmpty() && !cz[1].trim().isEmpty()) {
            String lewy = cz[0].trim(), prawy = cz[1].trim();
            boolean film = album == null || album.trim().isEmpty();
            if (kanalowy || podobne(lewy, kanal) || podobne(lewy, w) || zawiera(lewy, kanal) || (film && !WERSJA.matcher(prawy).find())) {
                return new String[] { bezDopiskow(prawy), lewy };
            }
        }
        return new String[] { tt.isEmpty() ? t : tt, kanalowy && !kanal.isEmpty() ? kanal : w };
    }

    static String bezDopiskow(String t) {
        String k = NAWIAS.matcher(t).replaceAll("");
        k = OGON.matcher(k).replaceAll("");
        k = SAMO_OFFICIAL.matcher(k).replaceAll("");
        k = k.replaceAll("\\s{2,}", " ").trim();
        while (k.endsWith("-") || k.endsWith("–") || k.endsWith("|")) k = k.substring(0, k.length() - 1).trim();
        return k.isEmpty() ? t.trim() : k;
    }

    /** Nazwa kanału bez „VEVO”, „ - Topic”, „Official”; „DawidPodsiadloVEVO” → „Dawid Podsiadlo”. */
    static String kanal(String w) {
        if (w == null) return "";
        String k = w.trim(), przed = k;
        for (int i = 0; i < 3; i++) { String n = KANAL_OGON.matcher(k).replaceAll("").trim(); if (n.equals(k)) break; k = n; }
        if (k.isEmpty()) return przed;
        if (!k.equals(przed) && !k.contains(" ")) k = k.replaceAll("(?<=\\p{Ll})(?=\\p{Lu})", " ");   // sklejone słowa z VEVO
        return k;
    }

    private static String klucz(String s) {
        return java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT), java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "").replace("ł", "l").replaceAll("[^\\p{L}\\p{N}]", "");
    }
    private static boolean podobne(String a, String b) { String x = klucz(a), y = klucz(b); return !x.isEmpty() && x.equals(y); }
    private static boolean zawiera(String a, String b) {
        String x = klucz(a), y = klucz(b);
        return y.length() >= 4 && x.length() >= 4 && (x.contains(y) || y.contains(x));
    }
}
