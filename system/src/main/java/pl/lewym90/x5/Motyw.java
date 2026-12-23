package pl.lewym90.x5;

import android.content.Context;
import android.content.SharedPreferences;

/** Kolory i ustawienia wyglądu. Jeden obiekt na cały ekran – przy zmianie ekran jest budowany od nowa. */
final class Motyw {

    static final String[] KOLORY = { "miedz", "bursztyn", "blekit", "srebro", "szmaragd", "fiolet" };
    static final String[] NAZWY_KOLOROW = { "Miedź", "Bursztyn", "Błękit", "Srebro", "Szmaragd", "Fiolet" };
    private static final int[] AKCENT_CIEMNY = { 0xFFE9A066, 0xFFFF9A2E, 0xFF5EC8FF, 0xFFE4E7EB, 0xFF3DD6A3, 0xFFA98BFF };
    private static final int[] AKCENT_JASNY = { 0xFFB8692F, 0xFFC25F00, 0xFF0A84D8, 0xFF2B2F36, 0xFF0E9F74, 0xFF6E4BE0 };
    private static final int[] TINT_JASNY_1 = { 0xFFF7E9DD, 0xFFFFEDD6, 0xFFE1F1FD, 0xFFE6E8EB, 0xFFDDF5EC, 0xFFECE6FD };
    private static final int[] TINT_JASNY_2 = { 0xFFEFDAC7, 0xFFFCDDB6, 0xFFCCE6F9, 0xFFD6DAE0, 0xFFC6EDDF, 0xFFDDD4FA };
    private static final int[] TINT_CIEMNY_1 = { 0xFF2A1E15, 0xFF2E1C0A, 0xFF0F2232, 0xFF2A2D33, 0xFF0D2A24, 0xFF221A3E };
    private static final int[] TINT_CIEMNY_2 = { 0xFF120F0D, 0xFF140D06, 0xFF0A121A, 0xFF141518, 0xFF081412, 0xFF110E1E };

    static final String[] TLA = { "bmw", "x5", "droga", "niebo" };
    static final String[] NAZWY_TEL = { "Znaczek BMW", "X5", "Nocna droga", "Żywe niebo" };

    // ustawienia
    final String tryb;      // auto | jasny | ciemny
    final int kolor;        // indeks w KOLORY
    final String tlo;       // bmw | x5 | droga | niebo
    final boolean ciemny;   // wynik (dla auto zależy od pory dnia)

    /** Wygląd Startu (Ustawienia → Wygląd): od 1.8 każdy ekran aplikacji idzie za nim – barwy, karty, przyciski, czcionki. */
    final String styl;

    // paleta
    final int bg, karta1, karta2, ramka, ramkaAkcent, txt, sub, dim, akcent, akcentTint1, akcentTint2, kafel1, kafel2, nakladka;
    /** Tekst i ikony na przycisku głównym (kafelAkcent). */
    final int naAkc;

    private Motyw(String tryb, int kolor, String tlo, boolean ciemny, String styl) {
        this.tryb = tryb; this.kolor = kolor; this.tlo = tlo; this.ciemny = ciemny; this.styl = styl;
        int ak = ciemny ? AKCENT_CIEMNY[kolor] : AKCENT_JASNY[kolor];
        switch (styl) {
            case StartNowy.MAPA:   // szkło nad mapą
                if (ciemny) { bg = 0xFF0B0D11; karta1 = 0xE00E1218; karta2 = 0xE60B0E14; kafel1 = 0x17FFFFFF; kafel2 = 0x0DFFFFFF; ramka = 0x1FFFFFFF;
                    txt = 0xFFEEF1F5; sub = 0xFFA3ACB9; dim = 0xFF7F8895; nakladka = 0xEB0B0E14; naAkc = 0xFF1A1006; }
                else { bg = 0xFFE9ECEF; karta1 = 0xE6FFFFFF; karta2 = 0xEBFFFFFF; kafel1 = 0x0D000000; kafel2 = 0x08000000; ramka = 0x1A0F172A;
                    txt = 0xFF1A1D23; sub = 0xFF5B6472; dim = 0xFF737C89; nakladka = 0xF2FFFFFF; naAkc = 0xFFFFFFFF; }
                akcent = ak; akcentTint1 = StartNowy.jasniej(ak); akcentTint2 = ak;
                break;
            case StartNowy.ZEGARY:   // czarny lakier, chrom, pomarańczowe podświetlenie jak w konsoli E53 (kolor stały)
                if (ciemny) { bg = 0xFF000000; karta1 = 0xFF1B1C20; karta2 = 0xFF08080A; kafel1 = 0xFF2B2D31; kafel2 = 0xFF101113; ramka = 0x1FFFFFFF;
                    txt = 0xFFF2F3F5; sub = 0xFF9A9EA6; dim = 0xFF7A7E86; nakladka = 0xEB08080A; naAkc = 0xFFF2F3F5; }
                else { bg = 0xFFE3E5E9; karta1 = 0xFFFCFCFD; karta2 = 0xFFE3E5E9; kafel1 = 0xFFFFFFFF; kafel2 = 0xFFD7DADF; ramka = 0x33000000;
                    txt = 0xFF16181C; sub = 0xFF5E636B; dim = 0xFF7D828A; nakladka = 0xF2FCFCFD; naAkc = 0xFF16181C; }
                akcent = StartZegary.led(!ciemny); akcentTint1 = kafel1; akcentTint2 = kafel2;
                break;
            case StartNowy.NASTROJ:   // barwy okładki w tle, mleczne karty, czarne albo białe pigułki
                if (ciemny) { bg = 0xFF0D0B1A; karta1 = 0xB3191428; karta2 = 0xC7140F22; kafel1 = 0x1FFFFFFF; kafel2 = 0x14FFFFFF; ramka = 0x29FFFFFF;
                    txt = 0xFFFFFFFF; sub = 0xBFFFFFFF; dim = 0x8CFFFFFF; nakladka = 0xE6151124; naAkc = 0xFF1A1430; akcentTint1 = akcentTint2 = 0xFFFFFFFF; }
                else { bg = 0xFFEEF0F5; karta1 = 0xD9FFFFFF; karta2 = 0xE6FFFFFF; kafel1 = 0xA6FFFFFF; kafel2 = 0x99FFFFFF; ramka = 0x1A000000;
                    txt = 0xFF15121E; sub = 0xB815121E; dim = 0x8C15121E; nakladka = 0xF2FFFFFF; naAkc = 0xFFFFFFFF; akcentTint1 = akcentTint2 = 0xFF15121E; }
                akcent = ak;
                break;
            case StartNowy.SZYBA:   // wyświetlacz na szybie: lodowy błękit (noc) albo granat (dzień), cienkie linie
                if (ciemny) { bg = 0xFF03050B; karta1 = 0xE6070B16; karta2 = 0xF203050B; kafel1 = 0x14D6F4FF; kafel2 = 0x0AD6F4FF; ramka = 0x33D6F4FF;
                    txt = 0xFFD6F4FF; sub = 0xB3D6F4FF; dim = 0x80D6F4FF; nakladka = 0xF203050B; naAkc = 0xFF03050B; akcent = 0xFF8FE6FF; akcentTint1 = akcentTint2 = 0xFFD6F4FF; }
                else { bg = 0xFFC9D2DC; karta1 = 0xF2F7FAFD; karta2 = 0xEBE6ECF3; kafel1 = 0x99FFFFFF; kafel2 = 0x80FFFFFF; ramka = 0x330B2545;
                    txt = 0xFF0B2545; sub = 0xB30B2545; dim = 0x8C0B2545; nakladka = 0xF2F7FAFD; naAkc = 0xFFFFFFFF; akcent = 0xFF1F6FD1; akcentTint1 = akcentTint2 = 0xFF0B2545; }
                break;
            case StartNowy.CERAMIKA:   // matowa ceramika (jasna albo grafitowa), stała miedź
                if (ciemny) { bg = 0xFF221F1D; karta1 = 0xFF322E2B; karta2 = 0xFF2A2724; kafel1 = 0xFF38332F; kafel2 = 0xFF2D2926; ramka = 0x1AFFF0E1;
                    txt = 0xFFF2EDE7; sub = 0xFFAAA197; dim = 0xFF8C837A; nakladka = 0xF22A2724; naAkc = 0xFFFFFFFF; }
                else { bg = 0xFFEEEAE6; karta1 = 0xFFF8F6F3; karta2 = 0xFFEFEBE7; kafel1 = 0xFFFAF8F5; kafel2 = 0xFFEFEBE6; ramka = 0x1F3C2D23;
                    txt = 0xFF26221F; sub = 0xFF6F6760; dim = 0xFF877F78; nakladka = 0xF2F8F6F3; naAkc = 0xFFFFFFFF; }
                akcent = Ceramika.miedz(ciemny); akcentTint1 = Ceramika.miedz1(ciemny); akcentTint2 = Ceramika.miedz2(ciemny);
                break;
            default:
                if (ciemny) {
                    bg = 0xFF07080A; karta1 = 0xFF17171A; karta2 = 0xFF0D0D10; kafel1 = 0xFF1D1D21; kafel2 = 0xFF101013;
                    ramka = 0x1FFFFFFF; txt = 0xFFEEE8E2; sub = 0xFFD0C8C0; dim = 0xFFB3AAA1; nakladka = 0xEB0C0C0E;
                    akcentTint1 = TINT_CIEMNY_1[kolor]; akcentTint2 = TINT_CIEMNY_2[kolor]; naAkc = 0xFFF6EEE6;
                } else {
                    bg = 0xFFECEEF1; karta1 = 0xFFFFFFFF; karta2 = 0xFFF5F6F8; kafel1 = 0xFFFFFFFF; kafel2 = 0xFFF1F2F4;
                    ramka = 0x1A14181E; txt = 0xFF1A1C20; sub = 0xFF454B54; dim = 0xFF646B75; nakladka = 0xF2FFFFFF;
                    akcentTint1 = TINT_JASNY_1[kolor]; akcentTint2 = TINT_JASNY_2[kolor]; naAkc = txt;
                }
                akcent = ak;
        }
        ramkaAkcent = (akcent & 0x00FFFFFF) | 0x66000000;
    }

    boolean klasyczny() { return styl.equals(StartNowy.KLASYCZNY); }

    /** Akcent wybranego koloru w wersji na ciemne tło (nowe wyglądy Startu są zawsze ciemne). */
    static int akcentCiemny(int kolor) { return AKCENT_CIEMNY[kolor < 0 || kolor >= AKCENT_CIEMNY.length ? 1 : kolor]; }

    int akcentA(int alfa) { return (akcent & 0x00FFFFFF) | (alfa << 24); }

    /** W jasnym motywie – jasna wersja zdjęcia (obiekt na jasnym tle), w ciemnym – oryginał. */
    String plikTla() { return "tla/pas-" + tlo + "-" + KOLORY[kolor] + (ciemny ? "" : "-jasny") + ".jpg"; }
    boolean tloZdjecie() { return !tlo.equals("niebo"); }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("x5", Context.MODE_PRIVATE); }

    // przybliżony wschód i zachód słońca w Polsce (czas lokalny, godziny) – zanim przyjdzie pogoda
    private static final double[] WSCHOD = { 7.6, 7.0, 6.1, 6.0, 5.1, 4.4, 4.5, 5.2, 6.0, 6.9, 6.8, 7.5 };
    private static final double[] ZACHOD = { 15.9, 16.8, 17.7, 19.5, 20.3, 21.0, 21.0, 20.3, 19.2, 18.0, 16.1, 15.5 };

    static boolean nocZegar() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        int mc = k.get(java.util.Calendar.MONTH);
        double g = k.get(java.util.Calendar.HOUR_OF_DAY) + k.get(java.util.Calendar.MINUTE) / 60.0;
        return g < WSCHOD[mc] || g >= ZACHOD[mc];
    }

    /** Ostatnio pokazany wygląd X5 – dla okien, które żyją poza ekranem (rozmowa, pasek głośności). */
    static volatile Motyw ostatni;
    static Motyw teraz(Context c) { Motyw m = ostatni; return m != null && m.styl.equals(StartNowy.styl(c)) && (m.tryb.equals("auto") || m.tryb.equals(prefs(c).getString("tryb", "auto"))) ? m : wczytaj(c, null); }

    /** jestNoc: z pogody (wschód/zachód słońca) – null, gdy jeszcze nie wiadomo. */
    static Motyw wczytaj(Context c, Boolean jestNoc) {
        SharedPreferences p = prefs(c);
        String tryb = p.getString("tryb", "auto");
        int kolor = p.getInt("kolor", 1);
        if (kolor < 0 || kolor >= KOLORY.length) kolor = 1;
        String tlo = p.getString("tlo", "bmw");
        boolean ciemny;
        if (tryb.equals("jasny")) ciemny = false;
        else if (tryb.equals("ciemny")) ciemny = true;
        else {
            if (jestNoc != null) ciemny = jestNoc;
            else ciemny = nocZegar();
        }
        return new Motyw(tryb, kolor, tlo, ciemny, StartNowy.styl(c));
    }
}
