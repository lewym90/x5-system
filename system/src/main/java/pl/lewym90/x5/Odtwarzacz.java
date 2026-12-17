package pl.lewym90.x5;

import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import java.util.List;

/** Śledzi muzykę grającą w radiu (iPhone przez Bluetooth, Spotify, YouTube…) i pozwala nią sterować. */
final class Odtwarzacz {
    interface Zmiana { void odswiez(); }

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private MediaSessionManager msm;
    private MediaController kontroler;
    private Zmiana zmiana;
    private boolean dziala;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { powiadom(); }
        @Override public void onPlaybackStateChanged(PlaybackState s) { powiadom(); }
        @Override public void onSessionDestroyed() { wybierz(null); }
    };
    private final MediaSessionManager.OnActiveSessionsChangedListener sesje = this::wybierz;

    Odtwarzacz(Context c) { this.c = c.getApplicationContext(); }

    void start(Zmiana z) {
        zmiana = z;
        if (dziala) return;
        try {
            msm = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(c, Sluchacz.class);
            msm.addOnActiveSessionsChangedListener(sesje, cn, h);
            wybierz(msm.getActiveSessions(cn));
            dziala = true;
        } catch (SecurityException e) { dziala = false; }   // brak dostępu do powiadomień
    }

    void stop() {
        try { if (msm != null) msm.removeOnActiveSessionsChangedListener(sesje); } catch (Throwable ignored) { }
        if (kontroler != null) kontroler.unregisterCallback(cb);
        kontroler = null; dziala = false;
    }

    boolean dostep() { return dziala; }

    private void wybierz(List<MediaController> lista) {
        if (lista == null && msm != null) {
            try { lista = msm.getActiveSessions(new ComponentName(c, Sluchacz.class)); } catch (Throwable t) { lista = null; }
        }
        MediaController nowy = null;
        if (lista != null) {
            for (MediaController m : lista) {
                if (m.getPackageName().equals(c.getPackageName())) continue;
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) { nowy = m; break; }
                if (nowy == null) nowy = m;
            }
        }
        if (kontroler != null && nowy != null && kontroler.getSessionToken().equals(nowy.getSessionToken())) { powiadom(); return; }
        if (kontroler != null) kontroler.unregisterCallback(cb);
        kontroler = nowy;
        if (kontroler != null) kontroler.registerCallback(cb, h);
        powiadom();
    }

    private void powiadom() { Zmiana z = zmiana; if (z != null) z.odswiez(); }

    // ---- odczyt
    boolean jest() { return kontroler != null && kontroler.getMetadata() != null; }
    String pakiet() { return kontroler == null ? "" : kontroler.getPackageName(); }
    String tytul() { return tekst(MediaMetadata.METADATA_KEY_TITLE); }
    String wykonawca() {
        String a = tekst(MediaMetadata.METADATA_KEY_ARTIST);
        return a.isEmpty() ? tekst(MediaMetadata.METADATA_KEY_ALBUM_ARTIST) : a;
    }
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
        return b;
    }
    long dlugosc() { return kontroler == null || kontroler.getMetadata() == null ? 0 : Math.max(0, kontroler.getMetadata().getLong(MediaMetadata.METADATA_KEY_DURATION)); }
    boolean gra() { PlaybackState s = kontroler == null ? null : kontroler.getPlaybackState(); return s != null && s.getState() == PlaybackState.STATE_PLAYING; }
    long pozycja() {
        PlaybackState s = kontroler == null ? null : kontroler.getPlaybackState();
        if (s == null) return 0;
        long p = s.getPosition();
        if (s.getState() == PlaybackState.STATE_PLAYING) p += (long) ((SystemClock.elapsedRealtime() - s.getLastPositionUpdateTime()) * s.getPlaybackSpeed());
        long d = dlugosc();
        return d > 0 ? Math.min(Math.max(p, 0), d) : Math.max(p, 0);
    }

    // ---- sterowanie
    void graj() { if (kontroler != null) kontroler.getTransportControls().play(); }
    void pauza() { if (kontroler != null) kontroler.getTransportControls().pause(); }
    void przelacz() { if (gra()) pauza(); else graj(); }
    void nastepny() { if (kontroler != null) kontroler.getTransportControls().skipToNext(); }
    void poprzedni() { if (kontroler != null) kontroler.getTransportControls().skipToPrevious(); }
}
