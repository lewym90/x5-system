package pl.lewym90.x5;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.database.ContentObserver;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

/**
 * Sygnały radia, których słucha usługa Jazda (od 1.12): zapłon, zgaszenie, uśpienie, obudzenie i wsteczny.
 * Wszystko na zdarzeniach – bez sprawdzania co chwilę, więc nic nie budzi radia, gdy śpi (akumulator).
 * Z testu możliwości (21.12): radio ogłasza stan komunikatem com.txznet.smartadapter.recv (status = car.on / car.off /
 * sleep / wakeup / reverse.enter / reverse.quit), ustawieniem acc_state (1/0) i carletter_reserve_state (wsteczny),
 * a po obudzeniu wysyła imotor WAKEUP_START/FINISHED, USER_PRESENT i SCREEN_ON.
 */
final class SygnalyRadia {
    static final String TXZ = "com.txznet.smartadapter.recv";
    static final String USTAWIENIE_ZAPLON = "acc_state";

    private final Context c;
    private final Handler h = new Handler(Looper.getMainLooper());
    private BroadcastReceiver odbiornik;
    private ContentObserver zaplon, wsteczny;

    SygnalyRadia(Context c) { this.c = c; }

    void start() {
        IntentFilter f = new IntentFilter(TXZ);
        for (String a : new String[] { "imotor.intent.action.WAKEUP_START", "imotor.intent.action.WAKEUP_FINISHED",
                "com.qf.action.ACC_ON", "com.qf.action.ACC_OFF", Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON }) f.addAction(a);
        odbiornik = new BroadcastReceiver() {
            @Override public void onReceive(Context cx, Intent i) {
                try { odebrano(cx, i); } catch (Throwable ignored) { }
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(odbiornik, f, Context.RECEIVER_EXPORTED); else c.registerReceiver(odbiornik, f);
        } catch (Throwable t) { PoOdpaleniu.zapisz(c, "Nie da się słuchać sygnałów radia: " + t); }

        zaplon = new ContentObserver(h) {
            @Override public void onChange(boolean sam) {
                int v = ustawienie(c, USTAWIENIE_ZAPLON);
                if (v == 1) PoOdpaleniu.zaplon(c, "zapłon (ustawienie radia)");
                else if (v == 0) PoOdpaleniu.zgaszenie(c, "zgaszenie (ustawienie radia)");
            }
        };
        wsteczny = new ContentObserver(h) {
            @Override public void onChange(boolean sam) { if (KameraCofania.wsteczny(c)) KameraCofania.zablokuj(c, "wsteczny (ustawienie radia)"); }
        };
        try {
            c.getContentResolver().registerContentObserver(Settings.System.getUriFor(USTAWIENIE_ZAPLON), false, zaplon);
            c.getContentResolver().registerContentObserver(Settings.System.getUriFor(KameraCofania.USTAWIENIE_WSTECZNY), false, wsteczny);
        } catch (Throwable t) { PoOdpaleniu.zapisz(c, "Nie da się obserwować ustawień radia: " + t); }
        h.postDelayed(() -> KameraCofania.zablokuj(c, "start X5"), 8000);
    }

    void stop() {
        h.removeCallbacksAndMessages(null);
        try { if (odbiornik != null) c.unregisterReceiver(odbiornik); } catch (Throwable ignored) { }
        try { if (zaplon != null) c.getContentResolver().unregisterContentObserver(zaplon); } catch (Throwable ignored) { }
        try { if (wsteczny != null) c.getContentResolver().unregisterContentObserver(wsteczny); } catch (Throwable ignored) { }
        odbiornik = null; zaplon = null; wsteczny = null;
    }

    static int ustawienie(Context c, String klucz) {
        try { return Settings.System.getInt(c.getContentResolver(), klucz, -1); } catch (Throwable t) { return -1; }
    }

    /** Jeden komunikat radia → blokada kamery i X5 po odpaleniu. */
    static void odebrano(Context cx, Intent i) {
        String a = i.getAction();
        if (a == null) return;
        if (TXZ.equals(a)) {
            String st = null;
            try { st = i.getStringExtra("status"); } catch (Throwable ignored) { }
            if (st == null) return;
            switch (st) {
                case "reverse.enter": KameraCofania.zablokuj(cx, "wsteczny (sygnał radia)"); break;
                case "car.on": PoOdpaleniu.zaplon(cx, "zapłon (sygnał radia)"); KameraCofania.poStarcie(cx); break;
                case "wakeup": PoOdpaleniu.zaplon(cx, "obudzenie (sygnał radia)"); KameraCofania.poStarcie(cx); break;
                case "car.off": PoOdpaleniu.zgaszenie(cx, "zgaszenie (sygnał radia)"); break;
                case "sleep": PoOdpaleniu.zasypia(cx); break;
                default: break;
            }
            return;
        }
        switch (a) {
            case "imotor.intent.action.WAKEUP_START":
            case "imotor.intent.action.WAKEUP_FINISHED":
            case "com.qf.action.ACC_ON":
                PoOdpaleniu.zaplon(cx, "obudzenie (" + Mozliwosci.krotko(a) + ")");
                KameraCofania.poStarcie(cx);
                break;
            case "com.qf.action.ACC_OFF":
                PoOdpaleniu.zgaszenie(cx, "zgaszenie (" + Mozliwosci.krotko(a) + ")");
                break;
            default:   // USER_PRESENT, SCREEN_ON – start tylko wtedy, gdy radio naprawdę spało
                PoOdpaleniu.ekran(cx, Mozliwosci.krotko(a));
        }
    }
}
