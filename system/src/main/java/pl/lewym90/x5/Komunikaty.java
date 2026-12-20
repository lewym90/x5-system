package pl.lewym90.x5;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Komunikaty o fotoradarach (od 1.10): dźwięk zwracający uwagę + zdania lektora, sklejane z krótkich nagrań.
 * Nagrania działają bez internetu: radio pobiera je raz z serwera nawigacji (głos Marka, jak w nawigacji) albo bierze
 * nagrania właściciela (glos/wlasne). Muzyka i radio tylko się ściszają na czas komunikatu i grają dalej – fokus audio
 * idzie przez Glos, tak samo jak głos nawigacji.
 */
final class Komunikaty {
    private Komunikaty() {}

    static final String TTS = "https://188-68-247-201.sslip.io/nav-tts";

    /** Klucz nagrania -> zdanie. Kolejność = kolejność w bloku do wygenerowania (cięcie nagrań właściciela). */
    static final Map<String, String> ZDANIA = new LinkedHashMap<>();
    static final int[] LIMITY = { 20, 30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130, 140 };
    static final int[] ZWOLNIJ_DO = { 30, 40, 50, 60, 70, 80, 90, 100, 110, 120, 130 };
    private static final String[] DOPELNIACZ = { "dwudziestu", "trzydziestu", "czterdziestu", "pięćdziesięciu", "sześćdziesięciu", "siedemdziesięciu",
            "osiemdziesięciu", "dziewięćdziesięciu", "stu", "stu dziesięciu", "stu dwudziestu", "stu trzydziestu", "stu czterdziestu" };
    static {
        ZDANIA.put("fotoradar", "Uwaga, fotoradar.");
        ZDANIA.put("odcinek", "Odcinkowy pomiar prędkości.");
        ZDANIA.put("koniec", "Koniec odcinkowego pomiaru prędkości.");
        ZDANIA.put("zwolnij", "Zwolnij!");
        ZDANIA.put("norma", "Średnia prędkość w normie.");
        ZDANIA.put("przekroczona", "Średnia prędkość przekroczona.");
        ZDANIA.put("zgloszony", "Fotoradar zgłoszony.");
        for (int i = 0; i < LIMITY.length; i++) ZDANIA.put("lim" + LIMITY[i], "Ograniczenie do " + DOPELNIACZ[i] + ".");
        for (int v : ZWOLNIJ_DO) ZDANIA.put("do" + v, "Zwolnij do " + DOPELNIACZ[Arrays.binarySearch(LIMITY, v)] + ".");
    }

    // dźwięki z assets/dzwieki
    static final String GONG = "@gong", ALARM = "@alarm", ODCINEK = "@odcinek", KONIEC = "@koniec", ZGLOSZONE = "@zgloszone";

    private static final Handler H = new Handler(Looper.getMainLooper());
    static volatile Glos glos;                 // głos nawigacji (wspólny fokus audio); gdy brak – własny
    private static Glos wlasny;
    private static Context ctx;
    private static MediaPlayer gracz;
    private static final List<String> kolejka = new ArrayList<>();
    private static int priorytetTeraz = -1;
    private static boolean fokus = false;
    static volatile int zagrane = 0, bledy = 0;
    static volatile String ostatni = "";

    static File katalog(Context c) { File d = new File(c.getFilesDir(), "glos/fr"); d.mkdirs(); return d; }
    static File wlasne(Context c) { File d = new File(c.getFilesDir(), "glos/wlasne"); d.mkdirs(); return d; }

    /** Plik nagrania: najpierw nagrania właściciela, potem pobrane z serwera. null = brak (zostaje sam dźwięk). */
    static File plik(Context c, String klucz) {
        for (String e : new String[] { ".mp3", ".wav", ".m4a", ".ogg" }) { File f = new File(wlasne(c), klucz + e); if (f.exists() && f.length() > 500) return f; }
        File f = new File(katalog(c), klucz + ".mp3");
        return f.exists() && f.length() > 500 ? f : null;
    }

    static int ileGlosow(Context c) { int n = 0; for (String k : ZDANIA.keySet()) if (plik(c, k) != null) n++; return n; }

    static String limit(int v) { return v >= 20 && v <= 140 && Arrays.binarySearch(LIMITY, v) >= 0 ? "lim" + v : null; }

    /** „Zwolnij do …” w dół do pełnych dziesiątek (31 → 30); poniżej 30 – null. */
    static String zwolnijDo(double v) {
        if (Double.isNaN(v) || v >= 135) return null;
        int d = (int) (Math.floor(v / 10) * 10);
        if (d < 30) return null;
        return "do" + Math.min(130, d);
    }

    /**
     * Gra komunikat: elementy to dźwięki (@gong…) i klucze nagrań. Wyższy priorytet przerywa niższy; równy czeka (najwyżej jeden).
     * Priorytety: 0 – informacja, 1 – ostrzeżenie, 2 – „Zwolnij!”.
     */
    static void powiedz(Context c, int priorytet, String... elementy) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        H.post(() -> {
            ctx = a;
            List<String> l = new ArrayList<>();
            for (String e : elementy) if (e != null) l.add(e);
            if (l.isEmpty()) return;
            ostatni = String.join(" ", l);
            if (gracz != null) {
                if (priorytet > priorytetTeraz) { zatrzymaj(); }
                else { kolejka.clear(); kolejka.addAll(l); return; }
            }
            kolejka.clear(); kolejka.addAll(l);
            priorytetTeraz = priorytet;
            dalej();
        });
    }

    private static Glos g() {
        Glos x = glos;
        if (x != null) return x;
        if (wlasny == null) wlasny = new Glos(ctx);
        return wlasny;
    }

    private static void dalej() {
        while (!kolejka.isEmpty()) {
            String e = kolejka.remove(0);
            MediaPlayer mp = new MediaPlayer();
            try {
                mp.setAudioAttributes(Glos.atrybuty());
                if (e.startsWith("@")) {
                    try (AssetFileDescriptor fd = ctx.getAssets().openFd("dzwieki/" + e.substring(1) + ".wav")) { mp.setDataSource(fd.getFileDescriptor(), fd.getStartOffset(), fd.getLength()); }
                } else {
                    File f = plik(ctx, e);
                    if (f == null) { mp.release(); continue; }
                    mp.setDataSource(f.getPath());
                }
                mp.prepare();
            } catch (Throwable t) { bledy++; try { mp.release(); } catch (Throwable ignored) { } continue; }
            if (!fokus) { fokus = true; g().zacznij(); }
            gracz = mp;
            mp.setOnCompletionListener(p -> { if (gracz == p) { gracz = null; try { p.release(); } catch (Throwable ignored) { } H.postDelayed(Komunikaty::dalej, 60); } });
            mp.setOnErrorListener((p, x, y) -> { bledy++; if (gracz == p) { gracz = null; try { p.release(); } catch (Throwable ignored) { } H.post(Komunikaty::dalej); } return true; });
            try { mp.start(); zagrane++; } catch (Throwable t) { bledy++; gracz = null; try { mp.release(); } catch (Throwable ignored) { } continue; }
            return;
        }
        koniec();
    }

    private static void zatrzymaj() {
        MediaPlayer p = gracz;
        gracz = null;
        if (p != null) { try { p.stop(); } catch (Throwable ignored) { } try { p.release(); } catch (Throwable ignored) { } }
        kolejka.clear();
    }

    private static void koniec() {
        priorytetTeraz = -1;
        if (fokus) { fokus = false; try { g().skoncz(); } catch (Throwable ignored) { } }
    }

    // ================================================================== nagrania z serwera nawigacji
    private static volatile boolean pobiera = false;

    /** Brakujące nagrania głosem z serwera nawigacji (raz; potem leżą w radiu). W tle, bez błędów na ekranie. */
    static void pobierzGlosy(Context c) {
        final Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        if (pobiera || "robolectric".equals(android.os.Build.FINGERPRINT)) return;
        String lektor = Motyw.prefs(a).getString("fr_lektor", "marek");
        File kat = katalog(a);
        if (!lektor.equals(Motyw.prefs(a).getString("fr_lektor_pobrany", ""))) { File[] f = kat.listFiles(); if (f != null) for (File x : f) x.delete(); }
        boolean brak = false;
        for (String k : ZDANIA.keySet()) if (plik(a, k) == null) { brak = true; break; }
        if (!brak) return;
        pobiera = true;
        new Thread(() -> {
            int ok = 0;
            for (Map.Entry<String, String> e : ZDANIA.entrySet()) {
                if (plik(a, e.getKey()) != null) continue;
                try {
                    byte[] b = Zagrozenia.http(TTS + "?t=" + URLEncoder.encode(e.getValue(), "UTF-8") + "&v=" + lektor);
                    if (b.length < 500) continue;
                    File tmp = new File(kat, e.getKey() + ".tmp");
                    try (FileOutputStream o = new FileOutputStream(tmp)) { o.write(b); }
                    if (tmp.renameTo(new File(kat, e.getKey() + ".mp3"))) ok++;
                    Thread.sleep(250);
                } catch (Throwable t) { bledy++; }
            }
            if (ok > 0) Motyw.prefs(a).edit().putString("fr_lektor_pobrany", lektor).apply();
            pobiera = false;
        }, "x5-glosy").start();
    }
}
