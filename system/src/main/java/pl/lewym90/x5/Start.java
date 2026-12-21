package pl.lewym90.x5;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Zapisuje, kiedy radio się uruchomiło (do diagnostyki: czy radio się wyłącza, czy tylko usypia).
 *  Ekranu nie otwiera; od 1.10 włącza tylko usługę Jazda (kilometrówka, parkowanie, SMS-y), jeśli jest włączona. */
public class Start extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        Motyw.prefs(c).edit().putLong("start_radia", System.currentTimeMillis()).putString("start_akcja", String.valueOf(i.getAction()))
                .putInt("start_ile", Motyw.prefs(c).getInt("start_ile", 0) + 1).apply();
        Mozliwosci.sygnal(c, String.valueOf(i.getAction()));
        Jazda.start(c);
        // od 1.12: po pełnym starcie radia (albo gdy radio wyśle sygnał zapłonu do aplikacji) – X5 na ekran
        PoOdpaleniu.zaplon(c, "start radia (" + Mozliwosci.krotko(String.valueOf(i.getAction())) + ")");
    }
}
