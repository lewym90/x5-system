package pl.lewym90.x5;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Ekran główny Androida (od 1.12.1, włączany w Ustawieniach → System → „X5 jako ekran główny”). Niczego nie pokazuje
 * (przezroczysty) – od razu przekazuje do X5 i znika. Dzięki temu X5 jest zawsze jeden: zwykła aplikacja, do której
 * prowadzi domek radia, a po awarii albo aktualizacji Android sam otwiera X5 od nowa.
 */
public class Dom extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        EkranGlowny.dom(this);
        try {
            startActivity(new Intent(this, Glowna.class).setAction(EkranGlowny.AKCJA_DOM)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Throwable t) { EkranGlowny.zapisz(this, "domek: błąd " + t); }
        finish();
        overridePendingTransition(0, 0);
    }
}
