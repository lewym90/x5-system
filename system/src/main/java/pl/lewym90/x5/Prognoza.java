package pl.lewym90.x5;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * Co mówi prognoza (od 1.18, ekran Pogoda): które niebo pokazać, zdanie pod temperaturą, ostrzeżenie dla kierowcy,
 * kolumny „24 godziny”. Same obliczenia, bez widoków – sprawdza je PogodaTest.
 */
final class Prognoza {
    static final long H = 3600_000L;

    static boolean snieg(int k) { return k >= 71 && k <= 77 || k == 85 || k == 86; }
    static boolean marznie(int k) { return k == 56 || k == 57 || k == 66 || k == 67; }
    static boolean mgla(int k) { return k == 45 || k == 48; }
    static boolean burza(int k) { return k >= 95; }
    static boolean opad(int k) { return k >= 51; }
    private static boolean pada(Dane.Godz g) { return opad(g.kod) || g.opad > 0.1; }

    // ================================================================== niebo
    /** Nazwa sceny w assets/niebo. */
    static String scena(Dane.Pogoda p, long t) {
        if (p == null) return Motyw.nocZegar() ? "chmury-noc" : "chmury-dzien";
        boolean noc = p.noc(t);
        int k = p.kod;
        if (burza(k)) return "burza";
        if (snieg(k)) return noc ? "snieg-noc" : "snieg";
        if (mgla(k)) return noc ? "mgla-noc" : "mgla";
        if (opad(k)) return noc ? "deszcz-noc" : "deszcz";
        if (k == 3) return noc ? "pochmurno-noc" : "pochmurno";
        if (noc) return k == 2 ? "chmury-noc" : "czysta-noc";
        if (p.temp <= 0) return "slisko";
        // ostatnia godzina przed zachodem i pół godziny po wschodzie – niskie, złote słońce
        if (p.wschod > 0 && (p.zachod - t < H || t - p.wschod < H / 2)) return "slonce-wieczor";
        return k == 2 ? "chmury-dzien" : "slonce-dzien";
    }

    /** Szron na brzegach ekranu – mróz bez padającego śniegu. */
    static boolean szron(Dane.Pogoda p) { return p != null && p.temp <= 0 && !opad(p.kod); }

    static String opis(int k, boolean noc, double temp) {
        if (k <= 1) return noc ? "Bezchmurna noc" : temp <= 0 ? "Mróz i słońce" : "Słonecznie";
        if (k == 2) return "Trochę chmur";
        if (k == 3) return "Pochmurno";
        if (k == 45) return "Mgła";
        if (k == 48) return "Marznąca mgła";
        if (marznie(k)) return "Marznący deszcz";
        if (k >= 51 && k <= 57) return "Mżawka";
        if (k == 65 || k == 82) return "Ulewa";
        if (k == 80 || k == 81) return "Przelotny deszcz";
        if (k >= 61 && k <= 67) return "Deszcz";
        if (k == 75 || k == 86) return "Mocny śnieg";
        if (snieg(k)) return "Śnieg";
        if (k == 96 || k == 99) return "Burza z gradem";
        return burza(k) ? "Burza" : "Pochmurno";
    }

    static int ikona(int k, boolean noc, double temp, boolean jasny) {
        if (burza(k)) return jasny ? R.drawable.pi_burza_j : R.drawable.pi_burza;
        if (snieg(k)) return jasny ? R.drawable.pi_snieg_j : R.drawable.pi_snieg;
        if (marznie(k) || k == 48) return jasny ? R.drawable.pi_lod_j : R.drawable.pi_lod;
        if (k == 45) return jasny ? R.drawable.pi_mgla_j : R.drawable.pi_mgla;
        if (k >= 51 && k <= 55) return jasny ? R.drawable.pi_mzawka_j : R.drawable.pi_mzawka;
        if (opad(k)) return jasny ? R.drawable.pi_deszcz_j : R.drawable.pi_deszcz;
        if (k == 3) return jasny ? R.drawable.pi_chmury_j : R.drawable.pi_chmury;
        if (k == 2) return noc ? (jasny ? R.drawable.pi_czesc_noc_j : R.drawable.pi_czesc_noc) : jasny ? R.drawable.pi_czesc_j : R.drawable.pi_czesc;
        return noc ? (jasny ? R.drawable.pi_noc_j : R.drawable.pi_noc) : jasny ? R.drawable.pi_slonce_j : R.drawable.pi_slonce;
    }

    // ================================================================== zdania
    static String st(double x) { return Dane.minus(Math.round(x)) + "°"; }
    static String godz(long t) { return new SimpleDateFormat("H:mm", StartNowy.PL).format(new Date(t)); }

    /** Godziny od bieżącej (pełna godzina, która trwa) do przodu. */
    static List<Dane.Godz> odTeraz(Dane.Pogoda p, long t) {
        List<Dane.Godz> w = new ArrayList<>();
        for (Dane.Godz g : p.godziny) if (g.t > t - H) w.add(g);
        return w;
    }

    /** Pierwsza z dwóch kolejnych godzin bez opadu; 0 = pada dłużej niż ile godzin. */
    private static long koniecOpadu(List<Dane.Godz> l, int ile) {
        for (int i = 1; i < l.size() - 1 && i <= ile; i++) if (!pada(l.get(i)) && !pada(l.get(i + 1))) return l.get(i).t;
        return 0;
    }

    static String zdanie(Dane.Pogoda p, long t) {
        String o = "Odczuwalna " + st(p.odcz) + ", ";
        List<Dane.Godz> l = odTeraz(p, t);
        if (l.size() < 4) return o + p.linia2.replace(" · ", ", ").toLowerCase(StartNowy.PL);
        boolean sn = snieg(p.kod);
        if (opad(p.kod)) {
            double cm = 0;
            for (int i = 1; i < l.size() && i <= 12; i++) cm += l.get(i).snieg;
            if (sn && cm >= 1) return o + "w 12 godzin spadnie około " + Math.round(cm) + " cm";
            long k = koniecOpadu(l, 14);
            return o + (k == 0 ? "będzie padać długo" : (burza(p.kod) ? "burza potrwa do około " : "przestanie padać około ") + godz(k));
        }
        if (mgla(p.kod)) for (int i = 1; i < l.size() && i <= 14; i++) if (!mgla(l.get(i).kod)) return o + "mgła zniknie około " + godz(l.get(i).t);
        for (int i = 1; i < l.size() && i <= 12; i++) {
            Dane.Godz g = l.get(i);
            if (pada(g) && (g.szansa < 0 || g.szansa >= 35)) return o + (burza(g.kod) ? "burza" : snieg(g.kod) || g.snieg > 0 ? "śnieg" : "deszcz") + " od około " + godz(g.t);
        }
        if (p.noc(t)) {
            double mn = 99;
            for (Dane.Godz g : l) { if (g.t > t && !p.nocO(g.t)) break; mn = Math.min(mn, g.temp); }
            if (mn < 99) return o + "w nocy do " + st(mn);
        }
        if (!p.dni.isEmpty()) return o + "dziś od " + st(p.dni.get(0).min) + " do " + st(p.dni.get(0).max);
        return o + "bez opadów";
    }

    /** Droga może być śliska: koło zera i mokro (padało w ostatnich 4 godzinach, zaraz popada albo bardzo wilgotno). */
    static boolean slisko(List<Dane.Godz> l, int i) {
        Dane.Godz g = l.get(i);
        if (marznie(g.kod) || g.kod == 48) return true;
        if (g.temp > 1.5) return false;
        if (g.wilg >= 90) return true;
        for (int k = Math.max(0, i - 4); k <= Math.min(l.size() - 1, i + 1); k++) if (pada(l.get(k))) return true;
        return false;
    }

    /** Jedno najważniejsze ostrzeżenie dla kierowcy albo null. */
    static String ostrzezenie(Dane.Pogoda p, long t) {
        List<Dane.Godz> l = odTeraz(p, t);
        int n = Math.min(l.size(), 13);
        if (marznie(p.kod)) return "Marznący deszcz, bardzo ślisko";
        for (int i = 1; i < n; i++) if (marznie(l.get(i).kod)) return "Marznący deszcz od około " + godz(l.get(i).t);
        double por = Double.isNaN(p.poryw) ? 0 : p.poryw;
        for (int i = 0; i < Math.min(4, n); i++) if (!Double.isNaN(l.get(i).poryw)) por = Math.max(por, l.get(i).poryw);
        if (burza(p.kod)) return por >= 60 ? "Porywy wiatru do " + piatki(por) + " km/h" : "Burza w okolicy";
        if (snieg(p.kod)) return "Śnieg na drodze";
        boolean teraz = "UWAGA ŚLISKO".equals(p.status) || n > 0 && p.temp <= 1.5 && slisko(l, 0);
        if (teraz) {
            for (int i = 1; i < n - 1; i++) if (!slisko(l, i) && !slisko(l, i + 1)) return "Do " + godz(l.get(i).t) + " ślisko na drodze";
            return "Ślisko na drodze";
        }
        double wi = n > 0 ? l.get(0).widz : Double.NaN;
        if (mgla(p.kod)) return wi < 1000 ? "Widoczność około " + Math.max(50, Math.round(wi / 50) * 50) + " m" : "Mgła na drodze";
        for (int i = 1; i < n; i++) if (burza(l.get(i).kod)) return "Burza od około " + godz(l.get(i).t);
        if (por >= 60) return "Porywy wiatru do " + piatki(por) + " km/h";
        for (int i = 1; i < n; i++) if (slisko(l, i)) return "Od " + godz(l.get(i).t) + " może być ślisko";
        return null;
    }
    private static long piatki(double x) { return Math.round(x / 5) * 5; }

    private static final String[] KIER = { "z północy", "z płn.-wsch.", "ze wschodu", "z płd.-wsch.", "z południa", "z płd.-zach.", "z zachodu", "z płn.-zach." };
    static String szczegoly(Dane.Pogoda p) {
        String k = Double.isNaN(p.wiatrKier) || p.wiatr < 1 ? "" : " " + KIER[(int) Math.round(((p.wiatrKier % 360) + 360) % 360 / 45) % 8];
        return "Wiatr " + Math.round(p.wiatr) + " km/h" + k + ", wilgotność " + Math.round(p.wilg) + "%"
                + (p.wschod > 0 ? ", wschód " + godz(p.wschod) + ", zachód " + godz(p.zachod) : "");
    }

    // ================================================================== 24 godziny
    static final class Kol { long t; double temp; int kod, szansa; boolean noc; String et; }

    /** 12 kolumn co 2 godziny; z pary godzin bierze gorszą pogodę i większą szansę opadu, żeby nic nie wypadło pomiędzy. */
    static List<Kol> kolumny(Dane.Pogoda p, long t) {
        List<Dane.Godz> l = odTeraz(p, t);
        List<Kol> w = new ArrayList<>();
        for (int i = 0; i < l.size() && w.size() < 12; i += 2) {
            Dane.Godz a = l.get(i), b = i + 1 < l.size() ? l.get(i + 1) : a;
            Kol k = new Kol();
            k.t = a.t; k.temp = i == 0 ? p.temp : a.temp;
            k.kod = i == 0 ? p.kod : pada(b) && !pada(a) && b.szansa >= 50 || waga(b.kod) > waga(a.kod) && opad(a.kod) ? b.kod : a.kod;
            k.szansa = Math.max(a.szansa, b.szansa);
            k.noc = i == 0 ? p.noc(t) : p.nocO(a.t);
            k.et = i == 0 ? "teraz" : godz(a.t);
            w.add(k);
        }
        return w;
    }
    private static int waga(int k) { return burza(k) ? 5 : marznie(k) ? 4 : snieg(k) ? 3 : opad(k) ? 2 : 0; }

    /** Barwa temperatury: od fioletu mrozu przez zieleń do czerwieni upału. */
    static int barwa(double t) {
        double[] s = { -12, -2, 6, 14, 24, 33 };
        int[] k = { 0xFF6E8CFF, 0xFF78C8FF, 0xFF82E1BE, 0xFFFFD65A, 0xFFFF9632, 0xFFFF503C };
        if (t <= s[0]) return k[0];
        for (int i = 0; i < 5; i++) if (t <= s[i + 1]) return StartNowy.mieszaj(k[i], k[i + 1], (float) ((t - s[i]) / (s[i + 1] - s[i])));
        return k[5];
    }

    /** Godzina prognozy najbliższa chwili t (pogoda u celu); null, gdy prognoza tak daleko nie sięga. */
    static Dane.Godz o(Dane.Pogoda p, long t) {
        Dane.Godz b = null;
        for (Dane.Godz g : p.godziny) if (Math.abs(g.t - t) <= H && (b == null || Math.abs(g.t - t) < Math.abs(b.t - t))) b = g;
        return b;
    }

    /** „18:42” z nawigacji → najbliższa taka chwila (po północy – jutro); 0 = nie wiadomo. */
    static long przyjazd(String eta, long t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}):(\\d{2})").matcher(eta == null ? "" : eta);
        if (!m.find()) return 0;
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.setTimeInMillis(t);
        k.set(java.util.Calendar.HOUR_OF_DAY, Integer.parseInt(m.group(1))); k.set(java.util.Calendar.MINUTE, Integer.parseInt(m.group(2))); k.set(java.util.Calendar.SECOND, 0);
        if (k.getTimeInMillis() < t - 5 * 60_000L) k.add(java.util.Calendar.DAY_OF_MONTH, 1);
        return k.getTimeInMillis();
    }

    private Prognoza() { }
}
