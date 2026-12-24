package pl.lewym90.x5;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.audiofx.LoudnessEnhancer;

/**
 * Osobne głośności (od 1.25). Muzyka = główna głośność radia. Nawigacja: X5 sam gra jej głos, więc sam go ścisza albo wzmacnia
 * względem głównej (70% = jak dotąd). Rozmowy = głośność połączeń Androida (Rozmowa.ustawGlos).
 */
final class Glosnosci {
    static final String P_NAWI = "glos_nawi"; static final float ZWYKLA = .7f;
    private static volatile int cel = -1;
    private Glosnosci() { }

    static void muzyka(Context c, int v) {
        if (cel == v) return;
        cel = v; PasekGlosnosci.cicho(); PasekGlosnosci.glosnosc = v;
        Asystent.ROB.execute(() -> { if (cel != v) return; Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", v); PasekGlosnosci.cicho(); if (cel == v) cel = -1; });   // przy szybkim ruchu idzie tylko ostatnia
    }

    static void czytaj(Context c, Runnable potem) {
        Asystent.ROB.execute(() -> {
            Integer v = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba(); int[] z = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolumeRange").zakres();
            Mowa.H.post(() -> { if (v != null) PasekGlosnosci.glosnosc = v; if (z != null) PasekGlosnosci.max = Math.max(1, z[1]); potem.run(); });
        });
    }

    static float nawigacja(Context c) { return Motyw.prefs(c).getFloat(P_NAWI, ZWYKLA); }
    static void nawigacja(Context c, float v) { Motyw.prefs(c).edit().putFloat(P_NAWI, v).apply(); }

    /** Mnożnik odtwarzacza 0…1 (poniżej zwykłej). */
    static float mnoznik(Context c) { float v = nawigacja(c) / ZWYKLA; return v >= 1 ? 1 : (float) Math.pow(v, 1.6); }
    /** Wzmocnienie ponad zwykłą, w setnych decybela: do +9 dB. */
    static int wzmocnienie(Context c) { float v = nawigacja(c); return v <= ZWYKLA ? 0 : Math.round((v - ZWYKLA) / (1 - ZWYKLA) * 900); }

    /** Wzmacniacz dla jednej sesji dźwięku; null = niepotrzebny albo radio go nie ma. */
    static LoudnessEnhancer wzmacniacz(Context c, int sesja) {
        int w = wzmocnienie(c); if (w <= 0 || sesja <= 0) return null;
        try { LoudnessEnhancer e = new LoudnessEnhancer(sesja); e.setTargetGain(w); e.setEnabled(true); return e; } catch (Throwable t) { return null; }
    }
    static void zwolnij(LoudnessEnhancer e) { if (e != null) try { e.release(); } catch (Throwable ignored) { } }
    static void ustaw(MediaPlayer p, Context c) { float m = mnoznik(c); try { p.setVolume(m, m); } catch (Throwable ignored) { } }
}
