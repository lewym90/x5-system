package pl.lewym90.x5;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.Context;
import android.content.pm.PackageInfo;

import java.util.Set;

/**
 * Czy radio da radę połączyć się po Bluetooth z przejściówką OBD (Deep OBD do E53), gdy iPhone jest podłączony (od 1.10).
 * W części radii telefon obsługuje osobny moduł producenta, a Android nie ma własnego Bluetooth – wtedy przejściówka po BT
 * się nie podłączy. Nic nie łączy i niczego nie paruje: tylko patrzy, co widzi Android.
 */
final class ObdBt {
    private ObdBt() {}

    static final int TAK = 1, CHYBA = 2, NIE = -1, NIE_WIEM = 0;

    // ukryte w SDK stałe profili „samochodowych” (strona radia)
    private static final int A2DP_SINK = 11, AVRCP_CONTROLLER = 12, HEADSET_CLIENT = 16, PBAP_CLIENT = 17, MAP_CLIENT = 18;

    static final class Wynik {
        int werdykt = NIE_WIEM;
        String krotko = "", wiersz = "";
        final StringBuilder szczegoly = new StringBuilder();
    }

    static Wynik sprawdz(Context c) {
        Wynik w = new Wynik();
        StringBuilder s = w.szczegoly;
        BluetoothAdapter a;
        try { a = BluetoothAdapter.getDefaultAdapter(); } catch (Throwable t) { a = null; s.append("BluetoothAdapter: błąd ").append(t).append('\n'); }
        if (a == null) {
            w.werdykt = NIE;
            w.wiersz = "NIE – radio nie ma Bluetooth dla przejściówek, zostaje kabel";
            w.krotko = "NIE – Android w radiu nie ma własnego Bluetooth (telefon obsługuje osobny moduł). Przejściówka po Bluetooth się nie podłączy, zostaje kabel.";
            s.append("Android Bluetooth: brak\n");
            producent(c, s);
            return w;
        }
        boolean wl = false;
        try { wl = a.isEnabled(); } catch (Throwable t) { s.append("isEnabled: ").append(t.getClass().getSimpleName()).append('\n'); }
        s.append("Android Bluetooth: jest, ").append(wl ? "włączony" : "WYŁĄCZONY").append('\n');
        int telefonyAndroid = 0, inne = 0;
        boolean iphone = false;
        try {
            Set<BluetoothDevice> sp = a.getBondedDevices();
            if (sp != null) for (BluetoothDevice d : sp) {
                BluetoothClass k = d.getBluetoothClass();
                boolean tel = k != null && k.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE;
                String n = String.valueOf(d.getName());
                if (n.toLowerCase(java.util.Locale.ROOT).contains("iphone")) { iphone = true; tel = true; }
                if (tel) telefonyAndroid++; else inne++;
                s.append("  sparowane: ").append(tel ? "telefon" : "inne urządzenie").append(" (klasa ")
                        .append(k == null ? "?" : Integer.toHexString(k.getDeviceClass())).append(")\n");   // bez nazw i adresów
            }
            s.append("Sparowane w Androidzie: telefony ").append(telefonyAndroid).append(", inne ").append(inne).append(iphone ? ", w tym iPhone" : "").append('\n');
        } catch (Throwable t) { s.append("Lista sparowanych: ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append('\n'); }
        boolean profilTel = false;
        int[] profile = { BluetoothProfile.HEADSET, BluetoothProfile.A2DP, A2DP_SINK, AVRCP_CONTROLLER, HEADSET_CLIENT, PBAP_CLIENT, MAP_CLIENT };
        String[] nazwy = { "HEADSET", "A2DP", "A2DP_SINK (muzyka z telefonu)", "AVRCP_CONTROLLER", "HEADSET_CLIENT (rozmowy)", "PBAP_CLIENT (kontakty)", "MAP_CLIENT (SMS)" };
        for (int i = 0; i < profile.length; i++) {
            try {
                int st = a.getProfileConnectionState(profile[i]);
                s.append("  profil ").append(nazwy[i]).append(": ").append(st == BluetoothProfile.STATE_CONNECTED ? "połączony" : st == BluetoothProfile.STATE_CONNECTING ? "łączy" : "nie").append('\n');
                if (st == BluetoothProfile.STATE_CONNECTED && (profile[i] == HEADSET_CLIENT || profile[i] == A2DP_SINK || profile[i] == PBAP_CLIENT)) profilTel = true;
            } catch (Throwable t) { s.append("  profil ").append(nazwy[i]).append(": ").append(t.getClass().getSimpleName()).append('\n'); }
        }
        producent(c, s);
        if (!wl) {
            w.werdykt = NIE_WIEM;
            w.wiersz = "nie wiem – Bluetooth Androida wyłączony";
            w.krotko = "NIE WIEM – Bluetooth Androida jest wyłączony. Włącz Bluetooth i podłącz iPhone'a, potem powtórz test.";
        } else if (profilTel || (iphone && telefonyAndroid > 0)) {
            w.werdykt = TAK;
            w.wiersz = "TAK ✓ – przejściówka podłączy się obok iPhone'a";
            w.krotko = "TAK – iPhone łączy się przez Bluetooth Androida, więc przejściówkę OBD da się podłączyć obok niego.";
        } else if (telefonyAndroid == 0) {
            w.werdykt = CHYBA;
            w.wiersz = "prawdopodobnie tak ✓ – pewność po sparowaniu przejściówki";
            w.krotko = "PRAWDOPODOBNIE TAK – Android ma własny Bluetooth, a iPhone idzie innym modułem. Pewność da dopiero sparowanie przejściówki.";
        } else {
            w.werdykt = NIE_WIEM;
            w.wiersz = "nie wiem – podłącz iPhone'a i sprawdź ponownie";
            w.krotko = "NIE WIEM – telefon jest sparowany w Androidzie, ale teraz nie jest połączony. Podłącz iPhone'a i powtórz test.";
        }
        return w;
    }

    /** Aplikacje producenta od Bluetooth (osobny moduł telefonu zwykle ma swoją). */
    private static void producent(Context c, StringBuilder s) {
        try {
            for (PackageInfo p : c.getPackageManager().getInstalledPackages(0)) {
                String n = p.packageName.toLowerCase(java.util.Locale.ROOT);
                if ((n.contains("bt") || n.contains("bluetooth")) && !n.startsWith("com.google") && !n.equals(c.getPackageName()))
                    s.append("  aplikacja: ").append(p.packageName).append('\n');
            }
        } catch (Throwable ignored) { }
    }

    static String raport(Context c) {
        Wynik w = sprawdz(c);
        return "\n=== BLUETOOTH DLA PRZEJŚCIÓWKI OBD (Deep OBD E53) ===\nWynik: " + w.krotko + "\n" + w.szczegoly;
    }
}
