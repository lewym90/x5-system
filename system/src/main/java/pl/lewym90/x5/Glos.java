package pl.lewym90.x5;

import android.content.ComponentName;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Base64;
import android.view.KeyEvent;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Głos nawigacji a muzyka i radio.
 *
 * Do 1.4.3 nagrania Marka i Zofii grał WebView. Przeglądarka brała przy tym fokus audio „na stałe” (jak odtwarzacz
 * muzyki), więc radio FM i muzyka z iPhone'a zatrzymywały się i już nie wracały. Teraz każdy komunikat (nagranie
 * i głos telefonu) idzie przez tę klasę:
 *  1. przed komunikatem zapamiętujemy, co grało;
 *  2. bierzemy fokus tylko na chwilę, jako wskazówka nawigacji (muzyka ma się ściszyć, a nie zatrzymać);
 *  3. po komunikacie oddajemy fokus, a jeśli to, co grało, mimo to stoi – sami włączamy je z powrotem (play).
 *
 * Tryby (Ustawienia → Mapa → „Głos nawigacji a muzyka”):
 *  - „sciszaj” (domyślnie): muzyka ciszej na czas komunikatu;
 *  - „pauza”: muzyka staje na czas komunikatu i wraca;
 *  - „mieszaj”: bez fokusu – głos idzie na muzykę, nic się nie ścisza ani nie zatrzymuje.
 */
final class Glos {
    static final String SCISZAJ = "sciszaj", PAUZA = "pauza", MIESZAJ = "mieszaj";
    private static final long ODDAJ_PO_MS = 700;       // przerwa między komunikatami, przy której fokus zostaje
    private static final long[] SPRAWDZ_PO_MS = { 900, 2500, 5000 };

    interface Koniec { void koniec(boolean ok); }
    interface Sesje { List<MediaController> lista(); }
    interface Play { void play(MediaController m); }

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final AudioManager am;
    private AudioFocusRequest fokus;
    private String fokusTryb = null;
    private boolean maFokus = false;
    private int mowi = 0;                               // ile komunikatów trwa (głos telefonu + nagrania)
    private final List<MediaController> grali = new ArrayList<>();
    private boolean muzykaGrala = false;
    private long tKoniec = 0;
    private MediaPlayer gracz; private android.media.audiofx.LoudnessEnhancer wzm;
    private Koniec graczKoniec;

    /** Skąd brać listę odtwarzaczy i jak je włączać (w testach podmieniane). */
    Sesje sesje = this::sesjeSystemu;
    Play play = m -> m.getTransportControls().play();

    // do raportu
    int komunikaty, wznowienia, klawiszPlay, bledyGrania;
    private final ArrayDeque<String> dziennik = new ArrayDeque<>();

    Glos(Context c) {
        this.c = c.getApplicationContext();
        am = (AudioManager) this.c.getSystemService(Context.AUDIO_SERVICE);
    }

    String tryb() {
        String t = Motyw.prefs(c).getString("glos_muzyka", SCISZAJ);
        return PAUZA.equals(t) || MIESZAJ.equals(t) ? t : SCISZAJ;
    }

    void ustawTryb(String t) { Motyw.prefs(c).edit().putString("glos_muzyka", t).apply(); }

    static AudioAttributes atrybuty() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
    }

    // ================================================================== początek i koniec komunikatu
    /** Wołane tuż przed każdym komunikatem. */
    void zacznij() {
        h.removeCallbacks(oddaj);
        mowi++;
        komunikaty++;
        if (maFokus) return;
        zapamietajCoGra();
        String t = tryb();
        if (MIESZAJ.equals(t) || Build.VERSION.SDK_INT < 26) { loguj("komunikat bez fokusu (" + opisGrajacych() + ")"); return; }
        try {
            if (fokus == null || !t.equals(fokusTryb)) {
                fokus = new AudioFocusRequest.Builder(PAUZA.equals(t) ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(atrybuty()).setWillPauseWhenDucked(false).setAcceptsDelayedFocusGain(false)
                        .setOnAudioFocusChangeListener(z -> { }, h).build();
                fokusTryb = t;
            }
            maFokus = am.requestAudioFocus(fokus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            loguj("fokus " + (PAUZA.equals(t) ? "na chwilę" : "ze ściszeniem") + (maFokus ? "" : " ODMÓWIONY") + " (" + opisGrajacych() + ")");
        } catch (Throwable e) { maFokus = false; loguj("fokus: błąd " + e.getClass().getSimpleName()); }
    }

    /** Wołane po każdym komunikacie (także po błędzie i przerwaniu). */
    void skoncz() {
        if (mowi > 0) mowi--;
        if (mowi > 0) return;
        h.removeCallbacks(oddaj);
        h.postDelayed(oddaj, ODDAJ_PO_MS);
    }

    private final Runnable oddaj = this::oddajTeraz;

    private void oddajTeraz() {
        if (mowi > 0) return;
        if (maFokus && fokus != null && Build.VERSION.SDK_INT >= 26) {
            try { am.abandonAudioFocusRequest(fokus); } catch (Throwable ignored) { }
            maFokus = false;
        }
        tKoniec = SystemClock.elapsedRealtime();
        for (long d : SPRAWDZ_PO_MS) h.postDelayed(this::wznowJesliStoi, d);
    }

    /** Właściciel sam wstrzymał muzykę (przycisk w X5 System) – wtedy jej nie włączamy z powrotem. */
    void uzytkownik() { grali.clear(); muzykaGrala = false; }

    // ================================================================== co grało i powrót
    private List<MediaController> sesjeSystemu() {
        try {
            MediaSessionManager msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> l = msm.getActiveSessions(new ComponentName(c, Sluchacz.class));
            return l == null ? new ArrayList<>() : l;
        } catch (Throwable e) { return null; }   // brak dostępu do powiadomień
    }

    private static boolean gra(MediaController m) {
        PlaybackState s = m.getPlaybackState();
        int st = s == null ? PlaybackState.STATE_NONE : s.getState();
        return st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING;
    }

    private void zapamietajCoGra() {
        grali.clear();
        List<MediaController> l = sesje.lista();
        if (l != null) for (MediaController m : l) if (!m.getPackageName().equals(c.getPackageName()) && gra(m)) grali.add(m);
        boolean mg = false;
        try { mg = am.isMusicActive(); } catch (Throwable ignored) { }
        muzykaGrala = mg && grali.isEmpty();
    }

    private void wznowJesliStoi() {
        if (mowi > 0 || maFokus) return;
        if (SystemClock.elapsedRealtime() - tKoniec > 6000) return;
        try {   // dzwoni albo trwa rozmowa: muzyki nie włączamy
            int m = am.getMode();
            if (m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE) return;
        } catch (Throwable ignored) { }
        for (MediaController m : new ArrayList<>(grali)) {
            try {
                if (gra(m)) { grali.remove(m); continue; }
                PlaybackState s = m.getPlaybackState();
                int st = s == null ? PlaybackState.STATE_NONE : s.getState();
                if (st == PlaybackState.STATE_PAUSED || st == PlaybackState.STATE_STOPPED || st == PlaybackState.STATE_NONE) {
                    play.play(m);
                    wznowienia++;
                    loguj("wznawiam " + m.getPackageName() + " (stał po komunikacie)");
                }
            } catch (Throwable e) { grali.remove(m); }
        }
        if (muzykaGrala) {
            boolean teraz = false;
            try { teraz = am.isMusicActive(); } catch (Throwable ignored) { }
            if (!teraz) {
                muzykaGrala = false;
                try {
                    long t = SystemClock.uptimeMillis();
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                    am.dispatchMediaKeyEvent(new KeyEvent(t, t, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                    klawiszPlay++;
                    loguj("muzyka ucichła po komunikacie – klawisz PLAY (bez dostępu do powiadomień)");
                } catch (Throwable ignored) { }
            }
        }
    }

    private String opisGrajacych() {
        if (grali.isEmpty()) return muzykaGrala ? "coś grało, nie wiadomo co" : "nic nie grało";
        StringBuilder s = new StringBuilder("grało: ");
        for (int i = 0; i < grali.size(); i++) s.append(i > 0 ? ", " : "").append(grali.get(i).getPackageName());
        return s.toString();
    }

    // ================================================================== nagrania (Marek, Zofia) i sygnały
    /** Gra nagranie przysłane ze strony jako adres data: (base64). Koniec zgłasza zawsze, także po błędzie. */
    void graj(String id, String dane, Koniec k) {
        zatrzymajGracz(false);
        final File plik;
        try {
            int przecinek = dane.indexOf(',');
            String typ = dane.startsWith("data:") && przecinek > 0 ? dane.substring(5, przecinek) : "";
            byte[] b = Base64.decode(przecinek > 0 ? dane.substring(przecinek + 1) : dane, Base64.DEFAULT);
            File kat = new File(c.getCacheDir(), "glos");
            if (!kat.isDirectory() && !kat.mkdirs()) throw new IllegalStateException("katalog");
            plik = new File(kat, (typ.contains("wav") ? "k.wav" : typ.contains("ogg") ? "k.ogg" : "k.mp3"));
            try (FileOutputStream o = new FileOutputStream(plik)) { o.write(b); }
        } catch (Throwable e) { bledyGrania++; loguj("nagranie: złe dane"); k.koniec(false); return; }
        final MediaPlayer mp = new MediaPlayer();
        gracz = mp; graczKoniec = k;
        try {
            mp.setAudioAttributes(atrybuty());
            mp.setDataSource(plik.getPath());
            mp.setOnPreparedListener(p -> {
                if (gracz != p) return;
                Glosnosci.ustaw(p, c); Glosnosci.zwolnij(wzm); wzm = Glosnosci.wzmacniacz(c, p.getAudioSessionId());
                zacznij();
                // chwila na ściszenie muzyki, zanim padnie pierwsze słowo
                h.postDelayed(() -> { if (gracz == p) try { p.start(); } catch (Throwable e) { koniecGracza(p, false); } }, maFokus ? 180 : 0);
            });
            mp.setOnCompletionListener(p -> koniecGracza(p, true));
            mp.setOnErrorListener((p, a, b) -> { bledyGrania++; loguj("nagranie: błąd odtwarzania " + a + "/" + b); koniecGracza(p, false); return true; });
            mp.prepareAsync();
        } catch (Throwable e) { bledyGrania++; loguj("nagranie: " + e.getClass().getSimpleName()); gracz = null; try { mp.release(); } catch (Throwable ignored) { } k.koniec(false); }
    }

    private void koniecGracza(MediaPlayer p, boolean ok) {
        if (gracz != p) return;
        Koniec k = graczKoniec;
        gracz = null; graczKoniec = null; Glosnosci.zwolnij(wzm); wzm = null;
        try { p.release(); } catch (Throwable ignored) { }
        skoncz();
        if (k != null) k.koniec(ok);
    }

    /** Przerwanie (ważniejszy komunikat, koniec prowadzenia). */
    void zatrzymajGracz(boolean zglos) {
        MediaPlayer p = gracz;
        if (p == null) return;
        Koniec k = graczKoniec;
        gracz = null; graczKoniec = null; Glosnosci.zwolnij(wzm); wzm = null;
        try { p.stop(); } catch (Throwable ignored) { }
        try { p.release(); } catch (Throwable ignored) { }
        skoncz();
        if (zglos && k != null) k.koniec(false);
    }

    // ================================================================== raport
    private void loguj(String s) {
        synchronized (dziennik) {
            dziennik.addLast(new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()) + " " + s);
            while (dziennik.size() > 14) dziennik.removeFirst();
        }
    }

    String opis() {
        StringBuilder s = new StringBuilder("Głos a muzyka: tryb ").append(tryb()).append(", komunikatów ").append(komunikaty)
                .append(", wznowień muzyki ").append(wznowienia).append(", klawisz PLAY ").append(klawiszPlay)
                .append(", błędy nagrań ").append(bledyGrania).append('\n');
        synchronized (dziennik) { for (String x : dziennik) s.append("   ").append(x).append('\n'); }
        return s.toString();
    }
}
