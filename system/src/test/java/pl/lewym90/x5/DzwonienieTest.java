package pl.lewym90.x5;

import android.Manifest;
import android.content.Intent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowApplication;
import org.robolectric.shadows.ShadowLooper;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.*;

/** 1.12: „Dzwonię do…” – „Dzwoń teraz” i odliczanie naprawdę dzwonią (do 1.11.2 nic się nie działo), „Anuluj” nie dzwoni. */
@RunWith(RobolectricTestRunner.class)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30)
public class DzwonienieTest {

    private static View znajdz(View v, String tekst) {
        if (v instanceof TextView && tekst.equals(((TextView) v).getText().toString())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View w = znajdz(((ViewGroup) v).getChildAt(i), tekst);
            if (w != null) return w;
        }
        return null;
    }

    /** Przycisk = rodzic napisu (LinearLayout z ikoną i tekstem). */
    private static View przycisk(Glowna a, String tekst) {
        View t = znajdz(a.ekran, tekst);
        assertNotNull("nie ma przycisku " + tekst, t);
        return (View) t.getParent();
    }

    private static Intent nastepneCall(ShadowApplication sa) {
        Intent i;
        while ((i = sa.getNextStartedActivity()) != null) if (Intent.ACTION_CALL.equals(i.getAction())) return i;
        return null;
    }

    @Test public void dzwonTerazIOdliczanie() {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).create().start().resume();
        Glowna a = c.get();
        ShadowApplication sa = Shadows.shadowOf(a.getApplication());
        sa.grantPermissions(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE);
        // dane telefonu już wczytane (inaczej wczytanie przebuduje ekran w trakcie testu)
        Telefon.kontakty = new java.util.ArrayList<>(); Telefon.ostatnie = new java.util.ArrayList<>();
        Telefon.wczytano = System.currentTimeMillis() + 3600_000L;
        a.pokaz("telefon");
        ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS);
        assertNotNull(a.telefon);
        while (sa.getNextStartedActivity() != null) { }

        // „Dzwoń teraz” – od razu
        // (bez czekania: w Robolectric animacja paska przesuwa zegar, więc odliczanie kończy się od razu przy idle)
        a.telefon.dzwon("Bartek Lbn", "+48797999199", "komórka");
        assertTrue(a.telefon.otwartaNakladka());
        przycisk(a, "Dzwoń teraz").performClick();
        Intent i = nastepneCall(sa);
        assertNotNull("„Dzwoń teraz” nie zadzwonił", i);
        assertEquals("+48797999199", i.getData().getSchemeSpecificPart());
        assertFalse(a.telefon.otwartaNakladka());

        // samo odliczanie (2 s)
        a.telefon.dzwon("Mama", "+48601234567", "komórka");
        ShadowLooper.idleMainLooper(2100, TimeUnit.MILLISECONDS);
        i = nastepneCall(sa);
        assertNotNull("odliczanie nie zadzwoniło", i);
        assertEquals("+48601234567", i.getData().getSchemeSpecificPart());

        // „Anuluj” – nic nie dzwoni, także po 2 s
        a.telefon.dzwon("Tomek", "+48615343434", "komórka");
        przycisk(a, "Anuluj").performClick();
        ShadowLooper.idleMainLooper(2500, TimeUnit.MILLISECONDS);
        assertNull(nastepneCall(sa));
        assertFalse(a.telefon.otwartaNakladka());

        // po 5 s X5 sprawdza, czy połączenie trwa, i zapisuje to w raporcie
        ShadowLooper.idleMainLooper(6000, TimeUnit.MILLISECONDS);
        String r = Telefon.raport();
        System.out.println(r);
        assertTrue(r, r.contains("dzwonię (…199) przez system połączeń"));
        assertTrue(r, r.contains("po 5 s nie dzwoni") || r.contains("połączenie trwa"));
        c.pause().stop().destroy();
    }
}
