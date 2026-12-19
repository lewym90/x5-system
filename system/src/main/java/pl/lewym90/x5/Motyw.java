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

    // paleta
    final int bg, karta1, karta2, ramka, ramkaAkcent, txt, sub, dim, akcent, akcentTint1, akcentTint2, kafel1, kafel2, nakladka;

    private Motyw(String tryb, int kolor, String tlo, boolean ciemny) {
        this.tryb = tryb; this.kolor = kolor; this.tlo = tlo; this.ciemny = ciemny;
        if (ciemny) {
            bg = 0xFF07080A; karta1 = 0xFF17171A; karta2 = 0xFF0D0D10; kafel1 = 0xFF1D1D21; kafel2 = 0xFF101013;
            ramka = 0x1FFFFFFF; txt = 0xFFEEE8E2; sub = 0xFFD0C8C0; dim = 0xFFB3AAA1; nakladka = 0xEB0C0C0E;
            akcent = AKCENT_CIEMNY[kolor]; akcentTint1 = TINT_CIEMNY_1[kolor]; akcentTint2 = TINT_CIEMNY_2[kolor];
        } else {
            bg = 0xFFECEEF1; karta1 = 0xFFFFFFFF; karta2 = 0xFFF5F6F8; kafel1 = 0xFFFFFFFF; kafel2 = 0xFFF1F2F4;
            ramka = 0x1A14181E; txt = 0xFF1A1C20; sub = 0xFF454B54; dim = 0xFF646B75; nakladka = 0xF2FFFFFF;
            akcent = AKCENT_JASNY[kolor]; akcentTint1 = TINT_JASNY_1[kolor]; akcentTint2 = TINT_JASNY_2[kolor];
        }
        ramkaAkcent = (akcent & 0x00FFFFFF) | 0x66000000;
    }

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
        return new Motyw(tryb, kolor, tlo, ciemny);
    }
}
