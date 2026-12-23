package pl.lewym90.x5;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Śledzi, co gra w radiu (iPhone przez Bluetooth, Radio FM, YouTube…) i pozwala tym sterować.
 * DAB+ od 1.14 ignorowany całkowicie (właściciel nie ma anteny – „szkoda zaśmiecać aplikacji”).
 * Obserwuje WSZYSTKIE odtwarzacze naraz – gdy włączysz radio FM, karta przełącza się sama na to, co zaczęło grać ostatnie.
 */
final class Odtwarzacz {
    interface Zmiana { void odswiez(); }

    static final String P_BT = "com.android.bluetooth", P_BT_APL = "com.imotor.btmusic", P_FM = "com.imotor.fmam",
            P_DAB = "com.ex.dabplayer.pad", P_YT = "com.google.android.youtube", P_SPOTIFY = "com.spotify.music";

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private final List<MediaController> wszystkie = new ArrayList<>();
    private final Map<MediaSession.Token, MediaController.Callback> sluchacze = new HashMap<>();
    private final Map<MediaSession.Token, Long> zaczeloGrac = new HashMap<>();
    private MediaController kontroler;
    private Zmiana zmiana;
    private boolean dziala;

    private final MediaSessionManager.OnActiveSessionsChangedListener sesje = this::nowaLista;

    Odtwarzacz(Context c) { this.c = c.getApplicationContext(); }

    void start(Zmiana z) {
        zmiana = z;
        if (dziala) return;
        try {
            msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(c, Sluchacz.class);
            msm.addOnActiveSessionsChangedListener(sesje, cn, h);
            dziala = true;
            nowaLista(msm.getActiveSessions(cn));
        } catch (SecurityException e) { dziala = false; }   // brak dostępu do powiadomień
    }

    void stop() {
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(sesje); } catch (Throwable ignored) { }
        for (MediaController m : wszystkie) { MediaController.Callback cb = sluchacze.get(m.getSessionToken()); if (cb != null) m.unregisterCallback(cb); }
        wszystkie.clear(); sluchacze.clear();
        kontroler = null; dziala = false;
    }

    boolean dostep() { return dziala; }

    /** Lista odtwarzaczy się zmieniła (ktoś doszedł albo zniknął). */
    private void nowaLista(List<MediaController> lista) {
        if (lista == null && msm != null) {
            try { lista = msm.getActiveSessions(new ComponentName(c, Sluchacz.class)); } catch (Throwable t) { lista = null; }
        }
        List<MediaController> nowe = new ArrayList<>();
        if (lista != null) for (MediaController m : lista) if (!m.getPackageName().equals(P_DAB)) nowe.add(m);   // nasza sesja = radio przez internet
        // odpinamy tych, których już nie ma
        for (MediaController s : wszystkie) {
            boolean jest = false;
            for (MediaController n : nowe) if (n.getSessionToken().equals(s.getSessionToken())) jest = true;
            if (!jest) { MediaController.Callback cb = sluchacze.remove(s.getSessionToken()); if (cb != null) s.unregisterCallback(cb); zaczeloGrac.remove(s.getSessionToken()); }
        }
        List<MediaController> wynik = new ArrayList<>();
        for (MediaController n : nowe) {
            MediaController stary = null;
            for (MediaController s : wszystkie) if (s.getSessionToken().equals(n.getSessionToken())) stary = s;
            if (stary != null) { wynik.add(stary); continue; }
            final MediaController k = n;
            final boolean iphone = P_BT.equals(k.getPackageName());
            MediaController.Callback cb = new MediaController.Callback() {
                @Override public void onMetadataChanged(MediaMetadata md) {
                    if (iphone && md != null) { CharSequence t = md.getText(MediaMetadata.METADATA_KEY_TITLE); IphonePierwszy.utwor(c, k, t == null ? "" : t.toString().trim()); }
                    wybierz();
                }
                @Override public void onPlaybackStateChanged(PlaybackState st) {
                    if (iphone && st != null) IphonePierwszy.stan(c, k, st.getState());
                    if (st != null && graStan(st.getState())) { if (!zaczeloGrac.containsKey(k.getSessionToken())) zaczeloGrac.put(k.getSessionToken(), SystemClock.elapsedRealtime()); }
                    else zaczeloGrac.remove(k.getSessionToken());
                    wybierz();
                }
                @Override public void onSessionDestroyed() { nowaLista(null); }
            };
            k.registerCallback(cb, h);
            sluchacze.put(k.getSessionToken(), cb);
            if (graStan(stan(k))) zaczeloGrac.put(k.getSessionToken(), SystemClock.elapsedRealtime() - 1);
            wynik.add(k);
        }
        wszystkie.clear(); wszystkie.addAll(wynik);
        wybierz();
    }

    private static boolean graStan(int s) { return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING || s == PlaybackState.STATE_CONNECTING; }
    private static int stan(MediaController m) { PlaybackState s = m.getPlaybackState(); return s == null ? PlaybackState.STATE_NONE : s.getState(); }

    /** Kogo pokazać: to, co zaczęło grać najpóźniej; jeśli nic nie gra – to, co było pokazane (pauza), albo coś z opisem. */
    private void wybierz() {
        MediaController nowy = null; long najpozniej = Long.MIN_VALUE;
        for (MediaController m : wszystkie) {
            if (!graStan(stan(m))) continue;
            Long t = zaczeloGrac.get(m.getSessionToken());
            long tt = t == null ? 0 : t;
            if (nowy == null || tt > najpozniej) { nowy = m; najpozniej = tt; }
        }
        if (nowy == null && kontroler != null) for (MediaController m : wszystkie) if (m.getSessionToken().equals(kontroler.getSessionToken())) nowy = m;
        if (nowy == null) for (MediaController m : wszystkie) if (m.getMetadata() != null) { nowy = m; break; }
        kontroler = nowy;
        Zmiana z = zmiana; if (z != null) z.odswiez();
    }

    // ---- odczyt
    /** Czy jest co pokazać: odtwarzacz z opisem albo taki, który gra / jest wstrzymany (radio często nie podaje tytułu). */
    boolean jest() {
        if (kontroler == null) return false;
        int s = stan(kontroler);
        return kontroler.getMetadata() != null || graStan(s) || s == PlaybackState.STATE_PAUSED;
    }
    String pakiet() { return kontroler == null ? "" : kontroler.getPackageName(); }
    boolean radio() { return fm() || kontroler != null && pakiet().equals(c.getPackageName()); }
    private boolean fm() { return pakiet().equals(P_FM); }

    /** Nazwa źródła do pokazania nad tytułem, albo null (wtedy nazwa aplikacji). */
    static String zrodlo(String pkg) {
        if (pkg.equals(P_BT) || pkg.equals(P_BT_APL)) return "iPhone · Bluetooth";
        if (pkg.equals(P_FM)) { Stacje.Stacja s = RadioFm.stacja(); return s != null && RadioInternet.maTytul(s) ? s.nazwa : "Radio FM"; }   // przy tytule utworu – stacja
        if (pkg.equals(BuildConfig.APPLICATION_ID)) { Stacje.Stacja s = RadioInternet.stacja; return s != null && RadioInternet.maTytul(s) ? s.nazwa : "Radio przez internet"; }
        if (pkg.equals(P_SPOTIFY)) return "Spotify";
        if (pkg.equals(P_YT)) return "YouTube";
        if (pkg.equals("com.spotify.music")) return "Spotify";
        return null;
    }

    String tytul() { return opis()[0]; }
    String wykonawca() { return opis()[1]; }

    private String opisZ = null;
    private String[] opisNa = { "", "" };
    /** Tytuł i wykonawca; z YouTube (np. przez Bluetooth z iPhone'a) uporządkowane przez Utwor.czysc. */
    private String[] opis() {
        if (fm()) {   // fabryczne radio nie podaje opisu – nazwa stacji z RDS i utwór z jej strumienia
            Stacje.Stacja s = RadioFm.stacja();
            if (s != null) return RadioInternet.maTytul(s) ? new String[] { RadioInternet.tytul, RadioInternet.wykonawca } : new String[] { s.nazwa, Stacje.mhz(s.f) + " MHz" };
        }
        String t = tekst(MediaMetadata.METADATA_KEY_TITLE);
        if (t.isEmpty()) t = tekst(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String a = tekst(MediaMetadata.METADATA_KEY_ARTIST);
        if (a.isEmpty()) a = tekst(MediaMetadata.METADATA_KEY_ALBUM_ARTIST);
        if (a.isEmpty()) a = tekst(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
        boolean r = radio();
        if (a.isEmpty() && r) a = tekst(MediaMetadata.METADATA_KEY_ALBUM);
        if (r) return new String[] { t, a };
        String alb = tekst(MediaMetadata.METADATA_KEY_ALBUM);
        String klucz = t + "\u0001" + a + "\u0001" + alb;
        if (!klucz.equals(opisZ)) { opisNa = Utwor.czysc(t, a, alb); opisZ = klucz; }
        return opisNa;
    }
    /** Album (bez radia – tam w albumie bywa nazwa stacji). */
    String album() { return radio() ? "" : tekst(MediaMetadata.METADATA_KEY_ALBUM); }
    private String tekst(String k) {
        if (kontroler == null || kontroler.getMetadata() == null) return "";
        CharSequence s = kontroler.getMetadata().getText(k);
        return s == null ? "" : s.toString().trim();
    }
    Bitmap okladka() {
        if (kontroler == null || kontroler.getMetadata() == null) return null;
        MediaMetadata m = kontroler.getMetadata();
        Bitmap b = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_ART);
        if (b == null) b = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
        return b;
    }
    long dlugosc() { return kontroler == null || kontroler.getMetadata() == null ? 0 : Math.max(0, kontroler.getMetadata().getLong(MediaMetadata.METADATA_KEY_DURATION)); }
    boolean gra() { return kontroler != null && graStan(stan(kontroler)); }
    long pozycja() {
        PlaybackState s = kontroler == null ? null : kontroler.getPlaybackState();
        if (s == null) return 0;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) p += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        long d = dlugosc();
        return d > 0 ? Math.min(Math.max(p, 0), d) : Math.max(p, 0);
    }
    private long akcje() { PlaybackState s = kontroler == null ? null : kontroler.getPlaybackState(); return s == null ? 0 : s.getActions(); }

    /** Opis wszystkich odtwarzaczy – do raportu. */
    String opisWszystkich() {
        StringBuilder s = new StringBuilder();
        for (MediaController m : wszystkie) s.append("  ").append(m == kontroler ? "▶ " : "  ").append(DiagDodatki.opis(m)).append('\n');
        return s.length() == 0 ? "  (brak odtwarzaczy)\n" : s.toString();
    }

    // ---- źródła (Zrodla)
    MediaController kontrolerDla(String pkg) {
        for (MediaController m : wszystkie) if (m.getPackageName().equals(pkg)) return m;
        return null;
    }

    boolean graPakiet(String pkg) {
        for (MediaController m : wszystkie) if (m.getPackageName().equals(pkg) && graStan(stan(m))) return true;
        return false;
    }

    /** Pauza dla wszystkiego, co gra, poza nowym źródłem (radio FM pomijamy – pauza mogłaby wyciszyć tuner na stałe). */
    void pauzaPozaPakietem(String pkg) {
        for (MediaController m : wszystkie) {
            String p = m.getPackageName();
            if (p.equals(pkg) || p.equals(P_FM) || !graStan(stan(m))) continue;
            try { m.getTransportControls().pause(); } catch (Throwable ignored) { }
        }
    }

    // ---- sterowanie
    void graj() { if (kontroler != null) { steruje(); kontroler.getTransportControls().play(); } }
    void pauza() { if (kontroler != null) { steruje(); kontroler.getTransportControls().pause(); } }

    /** Własne sterowanie X5 – dla „iPhone wygrywa”: iPhone = nasze sterowanie, inne źródło = wybór kierowcy. */
    private void steruje() {
        String p = pakiet();
        if (p.equals(P_BT)) IphonePierwszy.x5Steruje(); else IphonePierwszy.wybrano(c, p, "X5: graj/pauza");
    }
    void przelacz() { if (gra()) pauza(); else graj(); }

    /** W radiu strzałki chodzą po ulubionych X5 (na każdym ekranie tak samo). */
    private boolean ulubiona(int o) { RadioInternet.Skok s = RadioInternet.skok; if (!radio() || s == null || RadioFm.f == 0 && !RadioInternet.aktywne()) return false; s.skok(o); return true; }

    /** Radio FM nie zawsze obsługuje „następny” przez odtwarzacz – wtedy wysyłamy polecenie do usługi radia (jak jego przycisk). */
    void nastepny() {
        if (kontroler == null || ulubiona(1)) return;
        if (pakiet().equals(P_BT)) IphonePierwszy.x5Steruje();
        if (pakiet().equals(P_FM) && (akcje() & PlaybackState.ACTION_SKIP_TO_NEXT) == 0) { radio("com.imotor.radio.ACITON_NEXT_STATION"); return; }
        kontroler.getTransportControls().skipToNext();
    }
    void poprzedni() {
        if (kontroler == null || ulubiona(-1)) return;
        if (pakiet().equals(P_BT)) IphonePierwszy.x5Steruje();
        if (pakiet().equals(P_FM) && (akcje() & PlaybackState.ACTION_SKIP_TO_PREVIOUS) == 0) { radio("com.imotor.radio.ACTION_PREV_STATION"); return; }
        kontroler.getTransportControls().skipToPrevious();
    }
    private void radio(String akcja) { try { c.startService(new Intent(akcja).setPackage(P_FM)); } catch (Throwable ignored) { } }

    /** Do testu: wyślij „następny” bezpośrednio przez odtwarzacz danej aplikacji. */
    String nastepnyPrzez(String pkg) {
        for (MediaController m : wszystkie) if (m.getPackageName().equals(pkg)) { m.getTransportControls().skipToNext(); return "wysłano skipToNext do " + pkg; }
        return "brak odtwarzacza " + pkg;
    }
}
