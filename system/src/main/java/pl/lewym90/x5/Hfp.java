package pl.lewym90.x5;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Context;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Dzwonienie wprost przez Bluetooth (profil HFP client = 16, ukryta klasa BluetoothHeadsetClient) – zapas, gdy system
 * połączeń Androida nie zadzwoni (od 1.12). Radio z raportu 19.12: konto HFP iPhone'a w Telecom jest, ale domyślnej
 * aplikacji telefonu brak. Wynik (OK albo powód) trafia do raportu diagnostyki – sekcja DZWONIENIE.
 */
final class Hfp {
    static final int HEADSET_CLIENT = 16;

    interface Wynik { void gotowe(String w); }

    private Hfp() { }

    static void dzwon(Context c, String nr, Wynik wynik) {
        final BluetoothAdapter a;
        try { a = BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { wynik.gotowe("brak Bluetooth – " + t.getClass().getSimpleName()); return; }
        if (a == null) { wynik.gotowe("brak Bluetooth"); return; }
        boolean ruszyl;
        try {
            ruszyl = a.getProfileProxy(c.getApplicationContext(), new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int profil, BluetoothProfile proxy) {
                    String w;
                    try {
                        List<BluetoothDevice> u = proxy.getConnectedDevices();
                        if (u == null || u.isEmpty()) w = "iPhone nie jest połączony jako telefon (HFP)";
                        else {
                            Method m = proxy.getClass().getMethod("dial", BluetoothDevice.class, String.class);
                            Object r = m.invoke(proxy, u.get(0), nr);
                            w = r != null ? "OK – dzwoni przez Bluetooth" : "radio nie przyjęło numeru (dial zwrócił null)";
                        }
                    } catch (InvocationTargetException e) {
                        Throwable p = e.getCause() != null ? e.getCause() : e;
                        w = "odmowa – " + p.getClass().getSimpleName() + ": " + p.getMessage();
                    } catch (Throwable t) { w = "niedostępne – " + t.getClass().getSimpleName() + ": " + t.getMessage(); }
                    try { a.closeProfileProxy(profil, proxy); } catch (Throwable ignored) { }
                    wynik.gotowe(w);
                }
                @Override public void onServiceDisconnected(int profil) { }
            }, HEADSET_CLIENT);
        } catch (Throwable t) { wynik.gotowe("profil HFP niedostępny – " + t.getClass().getSimpleName()); return; }
        if (!ruszyl) wynik.gotowe("radio nie udostępnia profilu HFP");
    }
}
