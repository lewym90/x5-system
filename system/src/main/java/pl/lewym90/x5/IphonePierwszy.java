package pl.lewym90.x5;

import android.content.Context;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * „iPhone wygrywa” (od 1.14). Radio nie oddaje głośników iPhone'owi, gdy to telefon zaczyna grać – od razu go
 * zatrzymuje; dopiero „graj” z radia (X5 albo fabryczna Muzyka BT) przejmuje dźwięk. Właściciel (21.12): „zawsze, nawet
 * jak gra radio – włączam muzykę z iPhone'a i ma grać iPhone”. X5 patrzy na odtwarzacz iPhone'a (sesja Bluetooth):
 * gdy zaczyna grać albo przychodzi nowy utwór, robi to samo co jego „graj” (sposób 1 – odtwarzacz).
 * Tylko w tę stronę: gdy kierowca sam wybierze inne źródło (X5, aplikacja radia), przez chwilę X5 nie wraca do iPhone'a.
 */
final class IphonePierwszy {
    static final String P_WL = "iphone_wygrywa", P_DROGA = "iphone_droga";
    static final String[] DROGI = { "„graj” do iPhone'a", "X5 przejmuje dźwięk i „graj”", "pauza radia FM i „graj”", "otwarcie Muzyki BT i „graj”" };
    /** Po wyborze innego źródła przez kierowcę – tyle czasu nie przełączamy na iPhone'a. */
    static final long PO_WYBORZE = 8000;
    /** Po własnym sterowaniu iPhone'em (następny, pauza…) – zmiany w sesji to nasze, nie kierowcy. */
    static final long PO_X5 = 4000;
    private static final long PRZERWA = 5000;

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final List<String> HISTORIA = new ArrayList<>();
    static volatile long wybranoInne = 0, x5Steruje = 0, ostatnio = 0;
    static volatile String wybranoCo = "";
    static volatile int przelaczen = 0, udanych = 0;
    private static String ostTytul = null;
    private static int ostStan = -1;

    private IphonePierwszy() { }

    static boolean wlaczone(Context c) { return Motyw.prefs(c).getBoolean(P_WL, true); }

    static void ustaw(Context c, boolean wl) {
        Motyw.prefs(c).edit().putBoolean(P_WL, wl).apply();
        zapisz(c, wl ? "włączone przez kierowcę" : "wyłączone przez kierowcę");
    }

    /** Kierowca wybrał źródło (X5 albo okno aplikacji radia na ekranie). */
    static void wybrano(Context c, String pkg, String skad) {
        if (Odtwarzacz.P_BT.equals(pkg) || Odtwarzacz.P_BT_APL.equals(pkg)) { x5Steruje = System.currentTimeMillis(); return; }
        wybranoInne = System.currentTimeMillis();
        wybranoCo = pkg;
        zapisz(c, "wybrano inne źródło: " + pkg + " (" + skad + ")");
    }

    static void x5Steruje() { x5Steruje = System.currentTimeMillis(); }

    /** Odtwarzacz: zmiana stanu w sesji iPhone'a. */
    static void stan(Context c, MediaController bt, int nowy) {
        int stary = ostStan;
        ostStan = nowy;
        if (stary == nowy) return;
        zapisz(c, "iPhone: stan " + nazwaStanu(stary) + " → " + nazwaStanu(nowy));
        // pierwszy stan po starcie X5 to nie ruch kierowcy (chyba że X5 działa już dłużej – wtedy sesja iPhone'a właśnie się pojawiła)
        boolean dawno = android.os.SystemClock.elapsedRealtime() - android.os.Process.getStartElapsedRealtime() > 20_000;
        if (nowy == PlaybackState.STATE_PLAYING && stary != PlaybackState.STATE_PLAYING && (stary != -1 || dawno)) sygnal(c, bt, "iPhone zaczął grać");
    }

    /** Odtwarzacz: nowy opis w sesji iPhone'a. Zwykła zmiana utworu (iPhone gra dalej) – nic nie robimy. */
    static void utwor(Context c, MediaController bt, String tytul) {
        if (tytul == null || tytul.isEmpty()) return;
        String stary = ostTytul;
        ostTytul = tytul;
        if (stary == null || stary.equals(tytul)) return;
        if (graBt(bt)) return;
        zapisz(c, "iPhone: nowy utwór, a radio go nie gra");
        sygnal(c, bt, "nowy utwór na iPhonie");
    }

    private static boolean graBt(MediaController bt) {
        try { PlaybackState s = bt.getPlaybackState(); return s != null && s.getState() == PlaybackState.STATE_PLAYING; } catch (Throwable t) { return false; }
    }

    /**
     * Radio zatrzymuje iPhone'a zwykle w ułamku sekundy po starcie – „graj” wysyłamy po 0,7 s (tak jak przycisk w X5,
     * który działa), a po 2,5 s sprawdzamy; jak nie gra – jeszcze raz.
     */
    private static void sygnal(Context c, MediaController bt, String powod) {
        long t = System.currentTimeMillis();
        if (!wlaczone(c)) { zapisz(c, powod + " – wyłączone, nic nie robię"); return; }
        if (rozmowa(c)) { zapisz(c, powod + " – trwa rozmowa, nic nie robię"); return; }
        if (t - x5Steruje < PO_X5) { zapisz(c, powod + " – to X5 sterował iPhone'em, nic nie robię"); return; }
        if (t - wybranoInne < PO_WYBORZE) { zapisz(c, powod + " – przed chwilą wybrałeś " + wybranoCo + ", nie przełączam"); return; }
        if (t - ostatnio < PRZERWA) return;
        ostatnio = t; przelaczen++;
        final Context a = c.getApplicationContext();
        H.postDelayed(() -> graj(a, bt, powod, 0), 700);
    }

    private static void graj(Context a, MediaController bt, String powod, int proba) {
        x5Steruje = System.currentTimeMillis();
        int d = proba == 1 ? 1 : Motyw.prefs(a).getInt(P_DROGA, 0);
        try { droga(a, bt, d); }
        catch (Throwable e) { zapisz(a, powod + " – błąd: " + e.getClass().getSimpleName()); return; }
        zapisz(a, powod + " → X5 przełącza na iPhone'a („graj”" + (d > 0 ? ", droga: " + DROGI[d] : "") + ")");
        H.postDelayed(() -> {
            PlaybackState s = null;
            try { s = bt.getPlaybackState(); } catch (Throwable ignored) { }
            boolean gra = s != null && s.getState() == PlaybackState.STATE_PLAYING;
            zapisz(a, "po 2,5 s: iPhone " + (gra ? "GRA ✓" : "nie gra (stan " + (s == null ? "?" : nazwaStanu(s.getState())) + ")"));
            if (gra) udanych++;
            else if (proba == 0 && System.currentTimeMillis() - wybranoInne > PO_WYBORZE) graj(a, bt, powod, 1);
        }, 2500);
    }

    /** Drogi do oddania głośników iPhone'owi – numer sprawdzonej w teście zapamiętany w P_DROGA. */
    static void droga(Context c, MediaController bt, int nr) {
        x5Steruje = System.currentTimeMillis();
        if (nr == 1) {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            android.media.AudioFocusRequest r = new android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setOnAudioFocusChangeListener(x -> { }, H).build();
            am.requestAudioFocus(r);
            H.postDelayed(() -> { am.abandonAudioFocusRequest(r); if (bt != null) bt.getTransportControls().play(); }, 400);
            return;
        }
        if (nr == 2) try {
            android.media.session.MediaSessionManager m = (android.media.session.MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController k : m.getActiveSessions(new android.content.ComponentName(c, Sluchacz.class))) if (k.getPackageName().equals(Odtwarzacz.P_FM)) k.getTransportControls().pause();
        } catch (Throwable ignored) { }
        if (nr == 3) try {
            android.content.Intent i = c.getPackageManager().getLaunchIntentForPackage(Odtwarzacz.P_BT_APL);
            if (i != null) c.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable ignored) { }
        if (bt != null) H.postDelayed(() -> { try { bt.getTransportControls().play(); } catch (Throwable ignored) { } }, nr == 0 ? 0 : 900);
    }

    private static boolean rozmowa(Context c) {
        try {
            int m = ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode();
            return m == AudioManager.MODE_RINGTONE || m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION;
        } catch (Throwable t) { return false; }
    }

    static String nazwaStanu(int s) {
        switch (s) {
            case -1: return "?";
            case PlaybackState.STATE_NONE: return "brak";
            case PlaybackState.STATE_STOPPED: return "stop";
            case PlaybackState.STATE_PAUSED: return "pauza";
            case PlaybackState.STATE_PLAYING: return "gra";
            case PlaybackState.STATE_BUFFERING: return "wczytuje";
            case PlaybackState.STATE_CONNECTING: return "łączy";
            case PlaybackState.STATE_ERROR: return "błąd";
            default: return String.valueOf(s);
        }
    }

    static void zapisz(Context c, String s) {
        synchronized (HISTORIA) {
            HISTORIA.add(new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s);
            if (HISTORIA.size() > 80) HISTORIA.remove(0);
        }
        try { Mozliwosci.zdarzenie(c, "IPHONE: " + s); } catch (Throwable ignored) { }
    }

    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== IPHONE WYGRYWA (od 1.14) ===\n");
        s.append("Włączone: ").append(wlaczone(c)).append(", przełączeń: ").append(przelaczen).append(", udanych: ").append(udanych).append('\n');
        synchronized (HISTORIA) { for (String h : HISTORIA) s.append("  ").append(h).append('\n'); }
        return s.toString();
    }
}
