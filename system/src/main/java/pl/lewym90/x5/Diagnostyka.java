package pl.lewym90.x5;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.CallLog;
import android.provider.ContactsContract;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Zwiad 2 wbudowany w system: sprawdza, czym da się sterować (radio FM/DAB, telefon BT, moduł auta CAN, korektor).
 * Tylko CZYTA. Nie zapisuje niczego w systemie radia i nie wysyła poleceń do aplikacji producenta.
 */
final class Diagnostyka {
    interface Log { void dopisz(String s); }

    static final String[] PRODUCENT = { "com.imotor", "com.clw", "com.txznet", "com.carletter", "com.ex.dabplayer", "com.android.bluetooth" };
    private static final String[] WRAZLIWE = { "serial", "mac", "imei", "bdaddr", "ssid", "password", "token", "uuid", "account", "address", "number", "phone_num", "pin", "android_id" };
    private static final String[] SLOWA = { "eq", "bass", "treb", "sound", "audio", "fm", "radio", "freq", "band", "can", "door", "car", "vehic", "steer", "swc", "key",
            "dsp", "viper", "imotor", "backcar", "rvc", "light", "ill", "bright", "dab", "bt", "blue", "amp", "fader", "balance", "loud", "volume", "mcu", "canbus" };

    static boolean producent(String pkg) { for (String p : PRODUCENT) if (pkg.startsWith(p)) return true; return false; }

    static String czas() { return new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()); }

    static boolean wrazliwe(String k) {
        String m = k.toLowerCase(Locale.ROOT);
        for (String w : WRAZLIWE) if (m.contains(w)) return true;
        return false;
    }
    private static boolean ciekawe(String k) {
        String m = k.toLowerCase(Locale.ROOT);
        for (String w : SLOWA) if (m.contains(w)) return true;
        return false;
    }

    /** Testy statyczne (kilka sekund). */
    static String testy(Context c, Log log) {
        StringBuilder s = new StringBuilder();
        s.append("=== X5 SYSTEM – DIAGNOSTYKA (Zwiad 2) ===\n").append(new Date()).append("\n");
        s.append("Wersja X5 System: ").append(BuildConfig.VERSION_NAME).append(", Android API ").append(Build.VERSION.SDK_INT).append('\n');

        log.dopisz("Uprawnienia…");
        s.append("\n=== UPRAWNIENIA ===\n");
        for (String p : new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG })
            s.append(p.replace("android.permission.", "")).append(": ").append(c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED ? "TAK" : "nie").append('\n');
        s.append("Dostęp do powiadomień: ").append(Sluchacz.polaczony ? "TAK" : "nie").append('\n');

        log.dopisz("Kontakty i historia połączeń…");
        s.append("\n=== TELEFON: KONTAKTY I HISTORIA (tylko liczby, bez nazwisk i numerów) ===\n");
        ContentResolver cr = c.getContentResolver();
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor k = cr.query(ContactsContract.RawContacts.CONTENT_URI, new String[] { ContactsContract.RawContacts.ACCOUNT_TYPE }, null, null, null)) {
                Map<String, Integer> typy = new TreeMap<>();
                if (k != null) while (k.moveToNext()) { String t = String.valueOf(k.getString(0)); typy.put(t, typy.getOrDefault(t, 0) + 1); }
                s.append("Kontakty w Androidzie wg konta: ").append(typy.isEmpty() ? "brak" : typy.toString()).append('\n');
            } catch (Throwable t) { s.append("Kontakty: błąd ").append(t).append('\n'); }
            try (Cursor k = cr.query(ContactsContract.Contacts.CONTENT_URI, new String[] { ContactsContract.Contacts._ID, ContactsContract.Contacts.STARRED }, null, null, null)) {
                int n = 0, gw = 0;
                if (k != null) while (k.moveToNext()) { n++; if (k.getInt(1) == 1) gw++; }
                s.append("Kontakty razem: ").append(n).append(", ulubione (gwiazdka): ").append(gw).append('\n');
            } catch (Throwable t) { s.append("Kontakty razem: błąd ").append(t).append('\n'); }
        } else s.append("Kontakty: brak zgody\n");
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED) {
            try (Cursor k = cr.query(CallLog.Calls.CONTENT_URI, new String[] { CallLog.Calls.TYPE, CallLog.Calls.DATE }, null, null, CallLog.Calls.DATE + " DESC")) {
                int n = 0; long ost = 0; Map<Integer, Integer> typy = new TreeMap<>();
                if (k != null) while (k.moveToNext()) { n++; if (n == 1) ost = k.getLong(1); typy.put(k.getInt(0), typy.getOrDefault(k.getInt(0), 0) + 1); }
                s.append("Historia połączeń w Androidzie: ").append(n).append(" wpisów, typy ").append(typy)
                        .append(n > 0 ? ", najnowszy " + new Date(ost) : "").append('\n');
            } catch (Throwable t) { s.append("Historia połączeń: błąd ").append(t).append('\n'); }
        } else s.append("Historia połączeń: brak zgody\n");

        log.dopisz("Aplikacje producenta…");
        s.append("\n=== APLIKACJE PRODUCENTA: SKŁADNIKI DOSTĘPNE Z ZEWNĄTRZ ===\n");
        PackageManager pm = c.getPackageManager();
        List<String> autorytety = new ArrayList<>();
        int flagi = PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES | PackageManager.GET_RECEIVERS | PackageManager.GET_PROVIDERS;
        for (PackageInfo pi : pm.getInstalledPackages(0)) {
            if (!producent(pi.packageName)) continue;
            try {
                PackageInfo d = pm.getPackageInfo(pi.packageName, flagi);
                s.append("# ").append(d.packageName).append("  v").append(d.versionName).append('\n');
                if (d.activities != null) for (ActivityInfo a : d.activities) if (a.exported) s.append("  activity ").append(a.name).append(a.permission != null ? "  [wymaga " + a.permission + "]" : "").append('\n');
                if (d.services != null) for (ServiceInfo a : d.services) if (a.exported) s.append("  service ").append(a.name).append(a.permission != null ? "  [wymaga " + a.permission + "]" : "").append('\n');
                if (d.receivers != null) for (ActivityInfo a : d.receivers) if (a.exported) s.append("  receiver ").append(a.name).append(a.permission != null ? "  [wymaga " + a.permission + "]" : "").append('\n');
                if (d.providers != null) for (ProviderInfo a : d.providers) {
                    s.append("  provider ").append(a.authority).append(a.exported ? " (dostępny)" : " (prywatny)")
                            .append(a.readPermission != null ? "  [odczyt: " + a.readPermission + "]" : "").append(a.writePermission != null ? "  [zapis: " + a.writePermission + "]" : "").append('\n');
                    if (a.exported && a.authority != null) for (String au : a.authority.split(";")) autorytety.add(au);
                }
            } catch (Throwable t) { s.append("  błąd: ").append(t).append('\n'); }
        }

        log.dopisz("Dostawcy danych producenta…");
        s.append("\n=== ODCZYT DOSTAWCÓW DANYCH PRODUCENTA (próba) ===\n");
        String[] sciezki = { "", "/", "/data", "/settings", "/info", "/radio", "/fm", "/status", "/vehicle", "/car", "/contacts", "/calllog", "/eq", "/sound" };
        for (String au : autorytety) {
            for (String p : sciezki) {
                try (Cursor k = cr.query(Uri.parse("content://" + au + p), null, null, null, null)) {
                    if (k == null) continue;
                    s.append("content://").append(au).append(p).append(" → ").append(k.getCount()).append(" wierszy, kolumny: ").append(String.join(",", k.getColumnNames())).append('\n');
                    int r = 0;
                    while (k.moveToNext() && r < 3) {
                        StringBuilder w = new StringBuilder("    ");
                        for (int i = 0; i < k.getColumnCount(); i++) {
                            String nazwa = k.getColumnName(i);
                            String v;
                            try { v = wrazliwe(nazwa) ? "(ukryte)" : String.valueOf(k.getString(i)); } catch (Throwable t) { v = "(bin)"; }
                            if (v.length() > 40) v = v.substring(0, 40) + "…";
                            w.append(nazwa).append('=').append(v).append("; ");
                        }
                        s.append(w).append('\n'); r++;
                    }
                } catch (Throwable t) {
                    if (p.isEmpty()) s.append("content://").append(au).append(" → ").append(t.getClass().getSimpleName()).append(": ").append(String.valueOf(t.getMessage()).replace('\n', ' ')).append('\n');
                }
            }
        }

        log.dopisz("Ustawienia systemu…");
        s.append("\n=== USTAWIENIA SYSTEMU (nazwy z kluczowymi słowami + wartości) ===\n");
        for (String tab : new String[] { "system", "global", "secure" }) {
            try (Cursor k = cr.query(Uri.parse("content://settings/" + tab), new String[] { "name", "value" }, null, null, null)) {
                if (k == null) { s.append(tab).append(": brak\n"); continue; }
                int n = 0, pok = 0;
                StringBuilder w = new StringBuilder();
                while (k.moveToNext()) {
                    n++;
                    String nazwa = String.valueOf(k.getString(0));
                    if (!ciekawe(nazwa) || wrazliwe(nazwa)) continue;
                    String v = String.valueOf(k.getString(1));
                    if (v.length() > 80) v = v.substring(0, 80) + "…";
                    w.append("  ").append(nazwa).append(" = ").append(v).append('\n'); pok++;
                }
                s.append("[").append(tab).append("] ").append(n).append(" wpisów, pokazane ").append(pok).append(":\n").append(w);
            } catch (Throwable t) { s.append(tab).append(": błąd ").append(t.getClass().getSimpleName()).append(": ").append(t.getMessage()).append('\n'); }
        }

        log.dopisz("Dźwięk…");
        s.append("\n=== DŹWIĘK ===\n");
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            s.append("Głośność muzyki: ").append(am.getStreamVolume(AudioManager.STREAM_MUSIC)).append(" / ").append(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)).append('\n');
            s.append("Tryb audio: ").append(am.getMode()).append(", muzyka aktywna: ").append(am.isMusicActive()).append('\n');
            for (String k : new String[] { "eq", "bass", "treble", "balance", "fader", "loudness", "sound_effect", "dsp", "audio_source", "fm", "radio", "volume", "mcu" })
                try { String v = am.getParameters(k); if (v != null && !v.isEmpty()) s.append("parametr ").append(k).append(": ").append(v).append('\n'); } catch (Throwable ignored) { }
        } catch (Throwable t) { s.append("błąd: ").append(t).append('\n'); }

        try { s.append(RadioFm.raport()); } catch (Throwable t) { s.append("RADIO FM: błąd ").append(t).append('\n'); }
        try { s.append(KameraCofania.raport(c)); } catch (Throwable t) { s.append("KAMERA COFANIA: błąd ").append(t).append('\n'); }
        try { s.append(PoOdpaleniu.raport(c)); } catch (Throwable t) { s.append("PO ODPALENIU: błąd ").append(t).append('\n'); }
        try { s.append(EkranGlowny.raport(c)); } catch (Throwable t) { s.append("EKRAN GŁÓWNY: błąd ").append(t).append('\n'); }
        try { s.append(IphonePierwszy.raport(c)); } catch (Throwable t) { s.append("IPHONE: błąd ").append(t).append('\n'); }
        s.append(NieboZywe.raport());
        try { s.append(OtwarteAplikacje.raport(c)); } catch (Throwable t) { s.append("OTWARTE APLIKACJE: błąd ").append(t).append('\n'); }
        s.append(Telefon.raport());
        try { s.append(Rozmowa.raport(c)); s.append(PasekGlosnosci.raport(c)); s.append(Asystent.raport(c)); } catch (Throwable t) { s.append("ROZMOWA: błąd ").append(t).append('\n'); }

        log.dopisz("Wi-Fi i internet…");
        s.append("\n=== WI-FI I INTERNET (od 1.11) ===\n");
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            s.append("Wi-Fi włączone: ").append(wm.isWifiEnabled()).append('\n');
            @SuppressWarnings("deprecation") android.net.wifi.WifiInfo wi = wm.getConnectionInfo();
            if (wi != null) s.append("połączone z: ").append(wi.getSSID()).append(", sygnał ").append(wi.getRssi()).append(" dBm, ").append(wi.getFrequency()).append(" MHz\n");
            int net = StatusIkony.internet(c);
            s.append("internet: ").append(net == 2 ? "jest" : net == 1 ? "sieć bez internetu" : "brak").append('\n');
            s.append("okienko Wi-Fi (Settings.Panel): ").append(android.os.Build.VERSION.SDK_INT >= 29
                    && c.getPackageManager().resolveActivity(new android.content.Intent(android.provider.Settings.Panel.ACTION_WIFI), 0) != null ? "jest" : "brak – otwieram pełne ustawienia").append('\n');
            s.append(StatusIkony.HISTORIA);
        } catch (Throwable t) { s.append("błąd: ").append(t).append('\n'); }

        log.dopisz("Bluetooth dla przejściówki OBD…");
        s.append(ObdBt.raport(c));

        log.dopisz("Manifesty producenta (akcje do nasłuchu)…");
        s.append("\n=== RAPORT PODSTAWOWY (jak X5 Zwiad 1) ===\n");
        try { s.append(Raport.pelny(c, co -> log.dopisz("Raport: " + co))); } catch (Throwable t) { s.append("błąd raportu: ").append(t).append('\n'); }
        return s.toString();
    }

    /** Nasłuch komunikatów producenta (radio, CAN, telefon) – zwraca odbiornik do wyrejestrowania. */
    static BroadcastReceiver nasluch(Context c, Log log) {
        IntentFilter f = new IntentFilter();
        int n = 0;
        for (String a : Raport.AKCJE_PRODUCENTA) { if (n++ > 900) break; f.addAction(a); }
        for (String a : new String[] { "android.media.VOLUME_CHANGED_ACTION", "android.intent.action.HEADSET_PLUG", "android.bluetooth.device.action.ACL_CONNECTED",
                "android.bluetooth.device.action.ACL_DISCONNECTED", "android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED",
                "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED", "android.bluetooth.headsetclient.profile.action.CONNECTION_STATE_CHANGED",
                "android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED", "android.bluetooth.avrcp-controller.profile.action.CONNECTION_STATE_CHANGED",
                "android.bluetooth.pbapclient.profile.action.CONNECTION_STATE_CHANGED", "android.intent.action.PHONE_STATE", "android.intent.action.SCREEN_ON",
                "android.intent.action.SCREEN_OFF", "android.intent.action.ACTION_POWER_CONNECTED", "android.intent.action.ACTION_SHUTDOWN" })
            f.addAction(a);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context cx, Intent i) {
                StringBuilder s = new StringBuilder("KOMUNIKAT: ").append(i.getAction());
                Bundle e = i.getExtras();
                if (e != null) {
                    s.append("  {");
                    for (String k : e.keySet()) {
                        Object v;
                        try { v = e.get(k); } catch (Throwable t) { v = "?"; }
                        String w = wrazliwe(k) ? "(ukryte)" : String.valueOf(v);
                        if (w.length() > 60) w = w.substring(0, 60) + "…";
                        s.append(k).append('=').append(w).append("; ");
                    }
                    s.append('}');
                }
                log.dopisz(s.toString());
            }
        };
        if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(r, f, Context.RECEIVER_EXPORTED); else c.registerReceiver(r, f);
        log.dopisz("Nasłuchuję " + f.countActions() + " rodzajów komunikatów.");
        return r;
    }

    private Diagnostyka() {}
}
