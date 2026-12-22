package pl.lewym90.x5;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rozumienie dowolnych słów („złapałem gumę”, „zjadłbym coś po drodze”, „omiń korki”, „jedź na Lipową 12”) – od 1.15.
 * Słownik slowa.json jest wspólny z nawigacją (repo nawigacja, data/slowa.json; ten sam algorytm w js/slowa.js – zmiany robić w obu).
 * Kopia jest w APK, nowszą radio pobiera razem z punktami.
 */
final class Slowa {
    private Slowa() {}

    static final class Kat { String id, jeden, tytul, krotko, grupa; int kolor; Pattern[] w; }
    static final class Wynik {
        String typ, id, marka = "", tekst;              // typ: polecenie (id), punkty (id = kategoria), cel (tekst)
        boolean podrodze, calodobowe, lpg, darmowy;
        @Override public String toString() { return typ + ":" + (id != null ? id : tekst) + (marka.isEmpty() ? "" : "/" + marka); }
    }
    private static final class Marka { String k, n; Pattern w; }

    private static List<Kat> kat = new ArrayList<>();
    private static List<Marka> marki = new ArrayList<>();
    private static List<Kat> polecenia = new ArrayList<>();
    private static Pattern podrodze, calodobowe, lpg, darmowy, prowadz;
    private static boolean wczytane = false;

    /** Słownik pobrany z nawigacji, a gdy go nie ma albo jest zepsuty – ten z APK. */
    static synchronized void wczytaj(Context c, boolean odNowa) {
        if (wczytane && !odNowa) return;
        File f = new File(Punkty.katalog(c), "slowa.json");
        if (f.exists()) try { ustaw(new JSONObject(Zagrozenia.tekst(f))); return; } catch (Throwable ignored) { }
        try (InputStream in = c.getAssets().open("punkty/slowa.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            ustaw(new JSONObject(new String(o.toByteArray(), StandardCharsets.UTF_8)));
        } catch (Throwable ignored) { }
    }

    static synchronized void ustaw(JSONObject j) throws Exception {
        List<Kat> k = new ArrayList<>(), p = new ArrayList<>();
        List<Marka> m = new ArrayList<>();
        JSONArray a = j.getJSONArray("kat");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Kat x = new Kat();
            x.id = o.getString("id"); x.jeden = o.getString("jeden"); x.tytul = o.getString("tytul"); x.krotko = o.getString("krotko"); x.grupa = o.getString("grupa");
            x.kolor = android.graphics.Color.parseColor(o.getString("kolor"));
            x.w = wzory(o.getJSONArray("w"));
            k.add(x);
        }
        a = j.getJSONArray("marki");
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Marka x = new Marka(); x.k = o.getString("k"); x.n = o.getString("n"); x.w = Pattern.compile(o.getString("w")); m.add(x); }
        a = j.getJSONArray("polecenia");
        for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); Kat x = new Kat(); x.id = o.getString("id"); x.w = wzory(o.getJSONArray("w")); p.add(x); }
        Pattern a1 = Pattern.compile(j.getString("podrodze")), a2 = Pattern.compile(j.getString("calodobowe")), a3 = Pattern.compile(j.getString("lpg")),
                a4 = Pattern.compile(j.getString("darmowy")), a5 = Pattern.compile(j.getString("prowadz"));
        if (k.isEmpty()) throw new IllegalStateException("pusty słownik");
        kat = k; marki = m; polecenia = p; podrodze = a1; calodobowe = a2; lpg = a3; darmowy = a4; prowadz = a5;
        wczytane = true;
    }

    private static Pattern[] wzory(JSONArray a) throws Exception {
        Pattern[] w = new Pattern[a.length()];
        for (int i = 0; i < w.length; i++) w[i] = Pattern.compile(a.getString(i));
        return w;
    }

    static List<Kat> kategorie(Context c) { wczytaj(c, false); return kat; }
    static Kat kategoria(Context c, String id) { for (Kat k : kategorie(c)) if (k.id.equals(id)) return k; return null; }

    /** Małe litery bez ogonków i znaków, pojedyncze odstępy. */
    static String bezOgonkow(String s) {
        if (s == null) return "";
        String t = java.text.Normalizer.normalize(s.toLowerCase(Locale.ROOT).replace('ł', 'l'), java.text.Normalizer.Form.NFD);
        StringBuilder b = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char z = t.charAt(i);
            if (z >= 0x300 && z <= 0x36f) continue;
            boolean ok = z >= 'a' && z <= 'z' || z >= '0' && z <= '9';
            if (ok) b.append(z); else if (b.length() > 0 && b.charAt(b.length() - 1) != ' ') b.append(' ');
        }
        return b.toString().trim();
    }

    private static boolean jest(Pattern[] w, String t) { for (Pattern p : w) if (p.matcher(t).find()) return true; return false; }
    private static final Pattern ADRES = Pattern.compile("\\b(ulic|ul|aleja|alej|al|plac|osiedl|os|rondo)\\w*\\b");

    static Wynik rozumiej(String tekst) {
        String t = bezOgonkow(tekst);
        if (t.isEmpty() || prowadz == null) return null;
        Kat pol = null, k = null; Marka mk = null;
        for (Kat p : polecenia) if (jest(p.w, t)) { pol = p; break; }
        boolean adres = prowadz.matcher(t).find() && ADRES.matcher(t).find();
        for (Marka m : marki) if (m.w.matcher(t).find()) { mk = m; break; }
        for (Kat x : kat) if (mk != null ? x.id.equals(mk.k) : jest(x.w, t)) { k = x; break; }
        Wynik w = new Wynik();
        if (pol != null && !(k != null && (pol.id.equals("korki") || pol.id.equals("ile")))) { w.typ = "polecenie"; w.id = pol.id; return w; }
        if (k != null && !adres) {
            w.typ = "punkty"; w.id = k.id; w.marka = mk == null ? "" : mk.n;
            w.podrodze = podrodze.matcher(t).find(); w.calodobowe = calodobowe.matcher(t).find();
            w.lpg = k.id.equals("paliwo") && lpg.matcher(t).find(); w.darmowy = darmowy.matcher(t).find();
            return w;
        }
        if (pol != null) { w.typ = "polecenie"; w.id = pol.id; return w; }
        String cel = cel(tekst);
        if (cel == null) return null;
        w.typ = "cel"; w.tekst = cel;
        return w;
    }

    /** „Zawieź mnie na Lipową 12 w Lublinie” → „Lipową 12 w Lublinie”. Bez słów o jeździe: null. */
    static String cel(String tekst) {
        String[] s = tekst.trim().split("\\s+");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length; i++) { if (i > 0) b.append(' '); b.append(bezOgonkow(s[i])); }
        Matcher m = prowadz.matcher(b);
        if (!m.find()) return null;
        int ile = b.substring(0, m.end()).trim().split(" ").length;
        StringBuilder r = new StringBuilder();
        for (int i = ile; i < s.length; i++) { if (r.length() > 0) r.append(' '); r.append(s[i]); }
        int f = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        String x = Pattern.compile("^(na|do|pod|w|przed|ulicę|ulice|ulicy|adres)\\s+", f).matcher(r).replaceFirst("");
        x = Pattern.compile("^(ulicę|ulice|ulicy|adres)\\s+", f).matcher(x).replaceFirst("").replaceFirst("[.!?]+$", "").trim();
        return x.length() >= 3 ? x : null;
    }
}
