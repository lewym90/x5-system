package pl.lewym90.x5;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowMediaController;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Głos nawigacji nie może zostawić ciszy: po komunikacie radio albo muzyka z iPhone'a ma grać dalej. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class GlosTest {
    private Application a;
    private ShadowAudioManager sam;
    private MediaController radio;
    private ShadowMediaController sradio;
    private final List<String> wlaczone = new ArrayList<>();
    private Glos glos;

    @Before public void start() {
        a = RuntimeEnvironment.getApplication();
        sam = Shadows.shadowOf((AudioManager) a.getSystemService(Context.AUDIO_SERVICE));
        MediaSession ses = new MediaSession(a, "fm");
        radio = ses.getController();
        sradio = Shadows.shadowOf(radio);
        sradio.setPackageName(Odtwarzacz.P_FM);
        stan(PlaybackState.STATE_PLAYING);
        glos = new Glos(a);
        glos.sesje = () -> Collections.singletonList(radio);
        glos.play = m -> { wlaczone.add(m.getPackageName()); stan(PlaybackState.STATE_PLAYING); };
    }

    private void stan(int s) { sradio.setPlaybackState(new PlaybackState.Builder().setState(s, 0, 1f).build()); }
    private void czekaj(long ms) { ShadowLooper.idleMainLooper(ms, java.util.concurrent.TimeUnit.MILLISECONDS); }

    @Test public void sciszaNaChwileIWlaczaRadioKtoreStanelo() {
        glos.ustawTryb(Glos.SCISZAJ);
        glos.zacznij();
        ShadowAudioManager.AudioFocusRequest r = sam.getLastAudioFocusRequest();
        assertNotNull("brak prośby o fokus", r);
        assertEquals("ma być ściszenie, nie zatrzymanie na stałe", AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, r.durationHint);
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, r.audioFocusRequest.getAudioAttributes().getUsage());
        stan(PlaybackState.STATE_PAUSED);           // radio z radia i tak się zatrzymało
        glos.skoncz();
        czekaj(500);
        assertTrue("fokus oddany za wcześnie", wlaczone.isEmpty());
        czekaj(3000);
        assertNotNull("fokus nie oddany", sam.getLastAbandonedAudioFocusRequest());
        assertEquals("radio nie zostało włączone z powrotem", Collections.singletonList(Odtwarzacz.P_FM), wlaczone);
        czekaj(6000);
        assertEquals("włączone więcej niż raz", 1, wlaczone.size());
    }

    @Test public void dwaKomunikatyPodRzadNieWlaczajaMuzykiMiedzyNimi() {
        glos.ustawTryb(Glos.SCISZAJ);
        glos.zacznij();
        stan(PlaybackState.STATE_PAUSED);
        glos.skoncz();
        czekaj(300);
        glos.zacznij();          // następny komunikat zaraz po pierwszym
        czekaj(2000);
        assertTrue("muzyka włączona w trakcie komunikatów", wlaczone.isEmpty());
        assertNull("fokus oddany między komunikatami", sam.getLastAbandonedAudioFocusRequest());
        glos.skoncz();
        czekaj(4000);
        assertEquals(1, wlaczone.size());
    }

    @Test public void niczegoNieWlaczaGdyMuzykaGraDalej() {
        glos.zacznij();
        glos.skoncz();
        czekaj(7000);
        assertTrue(wlaczone.isEmpty());
    }

    @Test public void niczegoNieWlaczaGdyNicNieGralo() {
        stan(PlaybackState.STATE_PAUSED);
        glos.zacznij();
        glos.skoncz();
        czekaj(7000);
        assertTrue(wlaczone.isEmpty());
    }

    @Test public void szanujePauzeWlasciciela() {
        glos.zacznij();
        glos.uzytkownik();       // właściciel sam wstrzymał muzykę
        stan(PlaybackState.STATE_PAUSED);
        glos.skoncz();
        czekaj(7000);
        assertTrue(wlaczone.isEmpty());
    }

    @Test public void mowNaMuzykeBezFokusu() {
        glos.ustawTryb(Glos.MIESZAJ);
        glos.zacznij();
        assertNull("w trybie „mów na muzykę” nie bierzemy fokusu", sam.getLastAudioFocusRequest());
        glos.skoncz();
        czekaj(7000);
        assertTrue(wlaczone.isEmpty());
    }

    @Test public void zatrzymajIWznow() {
        glos.ustawTryb(Glos.PAUZA);
        glos.zacznij();
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, sam.getLastAudioFocusRequest().durationHint);
        stan(PlaybackState.STATE_PAUSED);
        glos.skoncz();
        czekaj(4000);
        assertEquals(1, wlaczone.size());
    }

    @Test public void wRozmowieNieWlaczaMuzyki() {
        glos.zacznij();
        stan(PlaybackState.STATE_PAUSED);
        ((AudioManager) a.getSystemService(Context.AUDIO_SERVICE)).setMode(AudioManager.MODE_IN_CALL);
        glos.skoncz();
        czekaj(7000);
        assertTrue(wlaczone.isEmpty());
        ((AudioManager) a.getSystemService(Context.AUDIO_SERVICE)).setMode(AudioManager.MODE_NORMAL);
    }

    @Test public void zleNagranieKonczySieBledemIOddajeFokus() {
        final Boolean[] wynik = { null };
        glos.graj("g1", "data:audio/mpeg;base64,", ok -> wynik[0] = ok);
        czekaj(3000);
        assertEquals(Boolean.FALSE, wynik[0]);
    }
}
