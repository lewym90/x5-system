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

    // ================================================================== od 1.23: polecenia, których Android nie udostępnia aplikacjom z nazwy
    private static final String DESK = "android.bluetooth.IBluetoothHeadsetClient", STUB = "Landroid/bluetooth/IBluetoothHeadsetClient$Stub;";
    static final String[] POLECENIA = { "sendDTMF", "rejectCall" };
    private static volatile android.os.IBinder usluga;
    static android.os.IBinder testUsluga;                      // testy
    private static volatile boolean czyta = false;

    private static String klucz(String n) { return "hfp_kod_" + n; }

    /** Numer polecenia odczytany z Androida TEGO radia (nigdy zgadywany); 0 = jeszcze nie przeczytany, −1 = nie da się. */
    static int kod(Context c, String n) {
        android.content.SharedPreferences p = Motyw.prefs(c);
        return android.os.Build.FINGERPRINT.equals(p.getString("hfp_kod_android", "")) ? p.getInt(klucz(n), 0) : 0;
    }

    /** W tle, raz na wersję Androida: plik framework.jar ma ok. 30 MB, więc czytamy go część po części i pamiętamy wynik. */
    static void czytajKody(Context c) {
        if (czyta || kod(c, POLECENIA[0]) != 0) return;
        czyta = true;
        Thread t = new Thread(() -> {
            java.util.Map<String, Integer> w = new java.util.HashMap<>();
            try (java.util.zip.ZipFile z = new java.util.zip.ZipFile("/system/framework/framework.jar")) {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> e = z.entries();
                while (w.isEmpty() && e.hasMoreElements()) {
                    java.util.zip.ZipEntry ze = e.nextElement();
                    if (!ze.getName().matches("classes\\d*\\.dex")) continue;
                    try (java.io.InputStream in = z.getInputStream(ze)) { kody(Dex.czytaj(Badanie.wszystko(in, (int) Math.max(0, ze.getSize())), 0), w); }
                }
            } catch (Throwable x) { Rozmowa.log("kod Androida: " + x.getClass().getSimpleName()); }
            zapamietajKody(c, w);
            czyta = false;
        }, "hfp-kody");
        t.setPriority(Thread.MIN_PRIORITY); t.start();
    }

    static void kody(Dex d, java.util.Map<String, Integer> w) { if (d != null) for (String n : POLECENIA) { Integer k = d.kodPolecenia(STUB, n); if (k != null && k > 0 && k < 100) w.put(n, k); } }

    static void zapamietajKody(Context c, java.util.Map<String, Integer> w) {
        android.content.SharedPreferences.Editor e = Motyw.prefs(c).edit().putString("hfp_kod_android", android.os.Build.FINGERPRINT);
        for (String n : POLECENIA) e.putInt(klucz(n), w.containsKey(n) ? w.get(n) : -1);
        e.apply();
        Rozmowa.log("polecenia telefonu w tym Androidzie: " + w);
    }

    /** Usługa telefonu Bluetooth w radiu – ta sama, z której korzysta Android. Nie na głównym wątku. */
    private static android.os.IBinder usluga(Context c) throws Exception {
        if (testUsluga != null) return testUsluga;
        android.os.IBinder b = usluga;
        if (b != null && b.isBinderAlive()) return b;
        final java.util.concurrent.CountDownLatch l = new java.util.concurrent.CountDownLatch(1);
        android.content.Intent i = new android.content.Intent(DESK).setPackage("com.android.bluetooth");
        android.content.ServiceConnection s = new android.content.ServiceConnection() {
            @Override public void onServiceConnected(android.content.ComponentName n, android.os.IBinder x) { usluga = x; l.countDown(); }
            @Override public void onServiceDisconnected(android.content.ComponentName n) { usluga = null; }
        };
        if (!c.getApplicationContext().bindService(i, s, Context.BIND_AUTO_CREATE)) return null;
        l.await(2, java.util.concurrent.TimeUnit.SECONDS);
        return usluga;
    }

    /** Klawisz 0–9, * lub # w czasie rozmowy (infolinie). null = poszło, inaczej powód. */
    static String klawisz(Context c, BluetoothDevice d, char x) { return polecenie(c, "sendDTMF", d, (byte) x); }
    /** Odrzuca połączenie przychodzące albo drugie, oczekujące – trwającej rozmowy nie rusza. */
    static String odrzuc(Context c, BluetoothDevice d) { return polecenie(c, "rejectCall", d, null); }

    private static String polecenie(Context c, String n, BluetoothDevice d, Byte arg) {
        int k = kod(c, n);
        if (k <= 0) { if (k == 0) czytajKody(c); return k == 0 ? "jeszcze czytam Androida radia" : "ten Android tego nie ma"; }
        if (d == null) return "iPhone nie jest połączony jako telefon";
        android.os.Parcel p = android.os.Parcel.obtain(), r = android.os.Parcel.obtain();
        try {
            android.os.IBinder b = usluga(c);
            if (b == null) return "radio nie udostępnia usługi telefonu";
            if (!DESK.equals(b.getInterfaceDescriptor())) return "inna usługa: " + b.getInterfaceDescriptor();
            p.writeInterfaceToken(DESK); p.writeInt(1); d.writeToParcel(p, 0);
            if (arg != null) p.writeByte(arg);
            b.transact(k, p, r, 0); r.readException();
            return r.readInt() != 0 ? null : "radio odmówiło";
        } catch (Throwable t) { return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage()); }
        finally { p.recycle(); r.recycle(); }
    }

    /** Połączenie z komunikatu Bluetooth: {numer kolejny, stan, wychodzące 0/1} i numer telefonu; null = nie do odczytania. */
    static Rozmowa.Linia linia(android.os.Parcelable x) {
        if (x == null) return null;
        android.os.Parcel p = android.os.Parcel.obtain();
        try {
            x.writeToParcel(p, 0); p.setDataPosition(0);
            p.readParcelable(BluetoothDevice.class.getClassLoader());
            Rozmowa.Linia l = new Rozmowa.Linia();
            l.id = p.readInt(); String u = p.readString(); l.stan = p.readInt(); l.numer = p.readString(); p.readInt(); int w = p.readInt();
            if (u != null && u.length() == 36 && l.stan >= 0 && l.stan <= 7 && (w == 0 || w == 1)) { l.wychodzace = w == 1; return l; }
        } catch (Throwable ignored) { } finally { p.recycle(); }
        // zapas: producent zmienił układ – stan jest też w opisie obiektu
        String[] n = { "ACTIVE", "HELD", "DIALING", "ALERTING", "INCOMING", "WAITING", "HELD_BY_RESPONSE_AND_HOLD", "TERMINATED" };
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("mState: ?(\\w+)").matcher(String.valueOf(x)), i = java.util.regex.Pattern.compile("mId: ?(\\d+)").matcher(String.valueOf(x));
        if (!m.find()) return null;
        Rozmowa.Linia l = new Rozmowa.Linia(); l.stan = -1; l.id = i.find() ? Integer.parseInt(i.group(1)) : 1;
        for (int k = 0; k < n.length; k++) if (n[k].equals(m.group(1))) l.stan = k;
        l.wychodzace = String.valueOf(x).contains("mOutgoing: true");
        return l.stan < 0 ? null : l;
    }
}
