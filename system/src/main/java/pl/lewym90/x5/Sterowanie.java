package pl.lewym90.x5;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.net.Uri;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.provider.ContactsContract;
import android.provider.Settings;
import android.telephony.TelephonyManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * „Sterowanie radiem” (od 1.14) – test pod własne aplikacje X5: Radio FM, Korektor, ekran rozmowy, panel otwartych
 * aplikacji i asystent głosowy. Zgoda właściciela 21.12 (19:43 „Zgadzam się”): odczyt → jedno polecenie → odczyt →
 * powrót do poprzedniej wartości. Ryzyko małe, ale nie zerowe.
 * <p>
 * X5 woła usługi systemu radia (ServiceManager) surowymi poleceniami – numery i typy bierze z kodu producenta
 * (Dex, czytany, nie uruchamiany), a gdy go nie przeczyta – z tabeli z raportu 1.13.1.
 * <p>
 * NIGDY (lista zamknięta – patrz DOZWOLONE): napięcia i konfiguracja ekranu LCD, rozdzielczość/obrót, region radia,
 * zasilanie wzmacniacza, wentylator, pamięć radia, MCU, zasilanie i wyłączanie, ustawianie źródła w module auta,
 * automatyczne strojenie z zapisem (nadpisałoby ulubione), nasłuch klawiszy (przyciski kierownicy).
 */
final class Sterowanie {
    static final String P_ZROBIONE = "ster_zrobione", P_KILL = "ster_killapp", P_COFNIJ = "ster_cofnij", P_MIKRO = "ster_mikro";
    static final String RADIO = "com.imotor.framework.radio.ILocalRadio", RADIO_CB = "com.imotor.framework.radio.ILocalRadioCallback",
            AUDIO = "com.imotor.framework.media.IIMAudioService", AUDIO_CB = "com.imotor.framework.media.IIMVolumeCallback",
            SPRZET = "com.imotor.framework.hardware.IIMHardwareService", APL = "com.imotor.framework.app.IIMAppStateService",
            APL_CB = "com.imotor.framework.app.IAppStateCallback", AUTO = "com.imotor.framework.vehicle.IIMVehicleInterface",
            AUTO_CB = "com.imotor.framework.vehicle.IVehicleRemoteSignalListener";
    static final String U_RADIO = "im_radio_service", U_AUDIO = "im_audio_service", U_SPRZET = "im_hardware_service",
            U_APL = "im_app_state", U_AUTO = "im_vehicle_system_service";
    static final String GALERIA = "com.android.gallery3d";

    /** Jedyne polecenia zmieniające coś, które X5 w ogóle wyśle. Reszta: tylko get/is/has/support. */
    static final Set<String> DOZWOLONE = new HashSet<>(Arrays.asList(
            "playRadio", "radioCmd", "stopSeek", "setFMSeekSensitivity", "setRdsEnabled", "setRadioANT",
            "setState",   // tylko przez przelacznikRadia: numer stanu ze stałej w kodzie radia (AF, mono, LOC) i powrót
            "saveFreqToBand", "registerCallback", "unregisterCallback",
            "setSubwooferLevel", "setSubwooferLPFValue", "setNaviAudioRate",   // od 1.14.2 (ProbyNowe)
            "setBass", "setMiddle", "setTreble", "setMicType", "setMicVolume", "setEqValues", "setBalance", "setLoudnessOn", "setMasterVolume", "setMicMuted",
            "registerVolumeCallback", "unregisterVolumeCallback", "registerAppStateCallback", "unregisterAppStateCallback", "killApp",
            "registerSignalListener", "unregisterSignalListener"));

    static final Handler H = new Handler(Looper.getMainLooper());
    private static final StringBuilder LOG = new StringBuilder();
    private static final List<String> POSTEP = new ArrayList<>();
    static volatile boolean trwa = false;

    private Sterowanie() { }

    // ================================================================== dziennik
    static void log(String s) { synchronized (LOG) { if (LOG.length() < 2_000_000) LOG.append(s).append('\n'); } }

    static void postep(String s) {
        synchronized (POSTEP) { POSTEP.add(s); if (POSTEP.size() > 8) POSTEP.remove(0); }
        log("· " + s);
    }

    static List<String> postep() { synchronized (POSTEP) { return new ArrayList<>(POSTEP); } }

    static String czas() { return new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date()); }

    static String raport() { synchronized (LOG) { return "\n" + LOG; } }

    static void start(Context c) {
        synchronized (LOG) { LOG.setLength(0); }
        synchronized (POSTEP) { POSTEP.clear(); }
        synchronized (ZDARZENIA) { ZDARZENIA.clear(); }
        trwa = true;
        log("=== STEROWANIE RADIEM (od 1.14) ===");
        log("X5 " + BuildConfig.VERSION_NAME + ", " + Mozliwosci.opisCzasu());
        log("Zasada: odczyt → jedno polecenie → odczyt → powrót do poprzedniej wartości. Polecenia spoza listy DOZWOLONE X5 nie wysyła.");
    }

    // ================================================================== wiedza z kodu producenta (czytany, nie uruchamiany)
    static final Map<String, Dex.Aidl> AIDL = new HashMap<>();
    static final Map<String, Map<String, Object>> STALE = new TreeMap<>();
    static final Map<String, String[]> NAZWY = new HashMap<>();
    static volatile boolean kodPrzeczytany = false;

    private static final Pattern KLASY_FW = Pattern.compile("com\\.imotor\\.(framework|services|common)\\..*|com\\.android\\.server\\.(imotor|audio|radio)\\..*");
    private static final Pattern KLASY_APK = Pattern.compile("(?i).*\\.(\\w*(const|cmd|command|def|band|radio|tuner|eq|equal|audio|sound|mic|status|key|preset|station)\\w*)");
    private static final Pattern NAZWY_KLASY = Pattern.compile("com\\.imotor\\.(framework|services)\\.(radio|media|hardware|app|vehicle|audio)\\..*|com\\.imotor\\.services\\..*");

    static void czytajKod(Context c) {
        if (kodPrzeczytany) return;
        long t0 = System.currentTimeMillis();
        List<File> jary = new ArrayList<>();
        for (String n : new String[] { "com.imotor.framework.jar", "com.imotor.services.jar", "com.imotor.common.jar" }) jary.add(new File("/system/framework", n));
        for (File j : jary) { postep("Czytam " + j.getName()); czytajPlik(j, true); }
        PackageManager pm = c.getPackageManager();
        for (String pkg : new String[] { "com.imotor.fmam", "com.imotor.soundequalizer", "com.imotor.btmusic", "com.imotor.dialer" }) {
            try {
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                postep("Czytam " + pkg);
                czytajPlik(new File(ai.sourceDir), false);
            } catch (Throwable t) { log("  " + pkg + ": " + t.getClass().getSimpleName()); }
        }
        kodPrzeczytany = true;
        log("Kod przeczytany w " + (System.currentTimeMillis() - t0) / 1000 + " s: interfejsów " + AIDL.size() + ", klas ze stałymi " + STALE.size() + ", metod z nazwami parametrów " + NAZWY.size());
    }

    private static void czytajPlik(File f, boolean fw) {
        List<Dex> dexy = new ArrayList<>();
        if (f.canRead()) {
            try (ZipFile z = new ZipFile(f)) {
                java.util.Enumeration<? extends ZipEntry> e = z.entries();
                while (e.hasMoreElements()) {
                    ZipEntry ze = e.nextElement();
                    if (!ze.getName().matches("classes\\d*\\.dex")) continue;
                    try (InputStream in = z.getInputStream(ze)) {
                        Dex x = Dex.czytaj(Badanie.wszystko(in, (int) Math.max(0, ze.getSize())), 0);
                        if (x != null) dexy.add(x);
                    }
                }
            } catch (Throwable t) { log("  " + f.getName() + ": " + t.getClass().getSimpleName()); }
        } else log("  " + f.getName() + ": nie do odczytu");
        if (dexy.isEmpty()) for (File o : Badanie.oat(f.getPath())) {
            try (FileInputStream in = new FileInputStream(o)) {
                byte[] d = Badanie.wszystko(in, (int) o.length());
                for (int i = 0; i + 8 < d.length; i += 4)
                    if (d[i] == 'd' && d[i + 1] == 'e' && d[i + 2] == 'x' && d[i + 3] == '\n') { Dex x = Dex.czytaj(d, i); if (x != null) dexy.add(x); }
            } catch (Throwable t) { log("  " + o.getName() + ": " + t.getClass().getSimpleName()); }
        }
        if (dexy.isEmpty()) { log("  " + f.getName() + ": kodu nie da się przeczytać"); return; }
        for (Dex x : dexy) {
            for (Dex.Aidl a : x.aidl()) if (a.deskryptor.startsWith("com.imotor.") || a.deskryptor.startsWith("com.clw.")) synchronized (AIDL) { if (!AIDL.containsKey(a.deskryptor) || AIDL.get(a.deskryptor).metody.isEmpty()) AIDL.put(a.deskryptor, a); }
            Map<String, Map<String, Object>> st = x.stale(fw ? KLASY_FW : KLASY_APK);
            synchronized (STALE) { STALE.putAll(st); }
            Map<String, String[]> nz = x.nazwyParametrow(fw ? NAZWY_KLASY : Pattern.compile("(?!)"));
            synchronized (NAZWY) { NAZWY.putAll(nz); }
        }
    }

    // ================================================================== usługi systemu radia
    static final Map<String, IBinder> BINDERY = new HashMap<>();

    static IBinder binder(String nazwa) {
        synchronized (BINDERY) { IBinder b = BINDERY.get(nazwa); if (b != null && b.isBinderAlive()) return b; }
        IBinder b;
        try { b = (IBinder) Class.forName("android.os.ServiceManager").getMethod("getService", String.class).invoke(null, nazwa); }
        catch (Throwable t) { b = null; }
        if (b != null) synchronized (BINDERY) { BINDERY.put(nazwa, b); }
        return b;
    }

    /** Tabela z raportu 1.13.1 (com.imotor.framework.jar) – gdy w radiu nie uda się przeczytać kodu. nazwa:kod:zwraca:parametry */
    private static final String[][] ZNANE = {
            { RADIO, "registerCallback:1:I:Ljava/lang/String;,@", "unregisterCallback:2:I:Ljava/lang/String;,@", "radioCmd:3:I:I", "getPlayingFreq:4:I:",
                    "playRadio:5:I:I,I", "getArea:7:I:", "getFMSeekSensitivity:9:I:", "setFMSeekSensitivity:10:I:I", "getAMSeekSensitivity:11:I:", "getRadioImplType:13:I:", "stopSeek:14:I:",
                    "saveFreqToBand:16:I:I,I,I", "isRdsEnabled:18:Z:", "setRdsEnabled:19:I:Z", "setState:23:I:I,I", "isBandModeValid:21:Z:I", "getState:22:I:I", "getBandTypeInfo:24:O:I" },
            { AUDIO, "isMuted:5:Z:", "getMasterVolumeRange:8:O:", "setMasterVolume:9:V:I", "getMasterVolume:11:I:", "setMicMuted:12:V:Z", "isMicMuted:13:Z:",
                    "setMicVolume:14:V:I", "getMicVolume:16:I:", "setNaviAudioRate:21:V:I", "getNaviAudioRate:22:I:", "getSpeedCompLevel:26:I:", "registerVolumeCallback:33:Z:@", "unregisterVolumeCallback:34:Z:@",
                    "getBalanceRectWidthHeight:36:[I:", "getBalancePos:37:[I:", "getSpeakersInfos:38:[Ljava/lang/String;:", "setBalance:39:[Ljava/lang/String;:I,I",
                    "getEqItemHzs:40:[Ljava/lang/String;:", "getEqStyles:41:[I:", "getEqItemRange:42:O:", "getCurrentEqStyle:43:I:", "getDefaultEqStyle:44:I:",
                    "setEqValues:45:V:I,[I", "getEqValues:46:[I:I", "getEqQValues:47:[I:I", "getBassRange:54:O:", "setBass:55:V:I", "getBass:56:I:",
                    "getMiddleRange:65:O:", "setMiddle:66:V:I", "getMiddle:67:I:", "getTrebleRange:74:O:", "setTreble:75:V:I", "getTreble:76:I:", "getLoudnessRange:80:O:", "setLoudnessOn:81:V:Z",
                    "isLoudnessOn:82:Z:", "getLoudness:84:I:", "isSubwooferEnabled:91:Z:", "getSubwooferLevel:93:I:", "setSubwooferLevel:94:Z:I", "getDefaultSubwooferLevel:95:I:", "setSubwooferLPFValue:109:Z:I", "getSubwooferLPFValue:110:I:", "getDefaultSubwooferLPFValue:111:I:", "getTopAudioFocusPkg:103:Ljava/lang/String;:",
                    "getAudioFocusStack:104:Ljava/util/List;:", "getOutputDevice:116:I:", "getRadioState:118:I:", "getStreamVolumeOffset:120:I:I",
                    "getStreamVolumeOffsetRange:121:O:I" },
            { SPRZET, "isBacklightOn:4:Z:", "getLcdBacklightRange:7:O:", "getLcdBacklight:8:I:", "getDisplayType:20:I:", "setRadioANT:32:Z:Z", "isRadioANT:33:Z:", "setMicType:35:Z:I", "getMicType:36:I:",
                    "getBrightnessRange:37:O:", "getDefaultBrightness:38:I:", "getBrightness:39:I:", "getSaturationRange:41:O:", "getSaturation:43:I:",
                    "getContrastRange:45:O:", "getContrast:47:I:", "getHueRange:49:O:", "getHue:51:I:", "getColorTempRange:53:O:", "getColorTemp:55:I:",
                    "getCpuTemperature:67:I:" },
            { APL, "getTopAppInfo:1:O:", "registerAppStateCallback:2:Z:@", "unregisterAppStateCallback:3:Z:@", "killApp:4:Z:Ljava/lang/String;",
                    "isAudioFocusGain:7:Z:Ljava/lang/String;" },
            { AUTO, "registerSignalListener:8:V:@", "unregisterSignalListener:9:V:@", "isSignalOn:10:Z:I", "getIntSignalState:11:I:I", "getVehicleSpeed:17:I:" },
            { RADIO_CB, "onStatus:1:V:I,Landroid/os/Bundle;" },
            { AUDIO_CB, "masterVolumeChanged:1:V:I", "masterMuteChanged:2:V:Z" },
            { APL_CB, "onTopAppChangedProxy:1:V:Ljava/lang/String;,I,Z", "onTopActivityChangedProxy:2:V:Ljava/lang/String;,Ljava/lang/String;,I,Z",
                    "onAppPreKilled:3:V:Ljava/lang/String;,I", "onAudibleAppChanged:4:V:Ljava/lang/String;,Z", "onGisAudioStatusChanged:5:V:Z",
                    "onWindowFocusStateChanged:6:V:Ljava/lang/String;,Ljava/lang/String;,Z", "onAppCreated:7:V:Ljava/lang/String;,I",
                    "onAudioStackChanged:8:V:Ljava/lang/String;,Ljava/lang/String;,Z" },
            { AUTO_CB, "onVehicleSignal:1:V:I,Z", "onIntVehicleSignal:2:V:I,I", "onDoubleVehicleSignal:3:V:I,D", "onStringVehicleSignal:4:V:I,Ljava/lang/String;" },
    };

    static Dex.Aidl interfejs(String desk) {
        Dex.Aidl a;
        synchronized (AIDL) { a = AIDL.get(desk); }
        if (a != null && !a.metody.isEmpty()) return a;
        for (String[] z : ZNANE) {
            if (!z[0].equals(desk)) continue;
            Dex.Aidl w = new Dex.Aidl();
            w.deskryptor = desk;
            for (int i = 1; i < z.length; i++) {
                String[] p = z[i].split(":", -1);
                Dex.Metoda m = new Dex.Metoda();
                m.nazwa = p[0]; m.kod = Integer.parseInt(p[1]);
                m.zwraca = p[2].equals("O") ? "Lobiekt;" : p[2];
                m.parametry = p[3].isEmpty() ? new String[0] : p[3].replace("@", "Landroid/os/IBinder;").split(",");
                w.metody.add(m);
            }
            return w;
        }
        return null;
    }

    static Dex.Metoda metoda(String desk, String nazwa, int n) {
        Dex.Aidl a = interfejs(desk);
        if (a == null) return null;
        for (Dex.Metoda m : a.metody) if (m.nazwa.equals(nazwa) && m.parametry.length == n) return m;
        return null;
    }

    static Dex.Metoda metoda(String desk, int kod) { Dex.Aidl a = interfejs(desk); return a == null ? null : a.metoda(kod); }

    static boolean dozwolona(String nazwa) { return DOZWOLONE.contains(nazwa) || nazwa.matches("(get|is|has|support)[A-Z0-9_].*"); }

    /** Odpowiedź usługi: tekst (jak w raporcie) i pierwsze liczby z odpowiedzi (do zakresów i obiektów). */
    static final class Odp {
        String tekst = "?"; int[] inty = new int[0]; boolean ok;
        Integer liczba() { try { return Integer.valueOf(tekst.trim()); } catch (Throwable t) { return null; } }
        Boolean tak() { return ok && (tekst.equals("true") || tekst.equals("false")) ? tekst.equals("true") : null; }
        /** int[] z odpowiedzi „[1, 2, 3]” (dla typu [I liczby z odpowiedzi: długość, potem wartości). */
        int[] tablica() {
            if (!ok || inty.length == 0 || inty[0] < 0) return null;
            int n = inty[0];
            if (n > inty.length - 1) {   // dłuższa niż 15 – z tekstu
                try { String s = tekst.substring(tekst.indexOf('[') + 1, tekst.indexOf(']')); String[] t = s.split(",\\s*"); int[] w = new int[t.length]; for (int i = 0; i < t.length; i++) w[i] = Integer.parseInt(t[i].trim()); return w; }
                catch (Throwable e) { return null; }
            }
            return Arrays.copyOfRange(inty, 1, 1 + n);
        }
        /** Zakres (obiekt Range): [obecny=1, min, max, …]. */
        int[] zakres() { return ok && inty.length >= 3 && inty[0] == 1 && inty[1] <= inty[2] ? new int[] { inty[1], inty[2] } : null; }
        @Override public String toString() { return tekst; }
    }

    static Odp wolaj(String usl, String desk, String nazwa, Object... arg) {
        Odp o = new Odp();
        if (!dozwolona(nazwa)) { o.tekst = "ZABLOKOWANE (spoza listy)"; log("  ✕ " + nazwa + " – zablokowane"); return o; }
        IBinder b = binder(usl);
        if (b == null) { o.tekst = "BRAK USŁUGI " + usl; return o; }
        Dex.Metoda m = metoda(desk, nazwa, arg.length);
        if (m == null) { o.tekst = "BRAK METODY " + nazwa + "/" + arg.length; return o; }
        Odp w = Badanie.wTerminie(() -> {
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            Odp x = new Odp();
            try {
                d.writeInterfaceToken(desk);
                for (Object a : arg) {
                    if (a instanceof Integer) d.writeInt((Integer) a);
                    else if (a instanceof Boolean) d.writeInt((Boolean) a ? 1 : 0);
                    else if (a instanceof String) d.writeString((String) a);
                    else if (a instanceof IBinder) d.writeStrongBinder((IBinder) a);
                    else if (a instanceof int[]) d.writeIntArray((int[]) a);
                    else d.writeInt(0);
                }
                b.transact(m.kod, d, r, 0);
                r.readException();
                int od = r.dataPosition(), n = Math.max(0, Math.min(16, (r.dataSize() - od) / 4));
                x.inty = new int[n];
                for (int i = 0; i < n; i++) x.inty[i] = r.readInt();
                r.setDataPosition(od);
                x.tekst = "V".equals(m.zwraca) ? "ok" : m.zwraca.equals("Lobiekt;") ? "obiekt " + Arrays.toString(x.inty) : Badanie.odczyt(r, m.zwraca);
                x.ok = true;
            } catch (Throwable t) {
                x.tekst = "BŁĄD " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            } finally { d.recycle(); r.recycle(); }
            return x;
        }, 2500, null);
        if (w == null) { o.tekst = "BRAK ODPOWIEDZI (2,5 s)"; return o; }
        return w;
    }

    /** Wołanie z wpisem do dziennika. */
    static Odp wolajL(String usl, String desk, String nazwa, Object... arg) {
        Odp o = wolaj(usl, desk, nazwa, arg);
        StringBuilder a = new StringBuilder();
        for (Object x : arg) { if (a.length() > 0) a.append(", "); a.append(x instanceof int[] ? Arrays.toString((int[]) x) : x instanceof IBinder ? "słuchacz" : String.valueOf(x)); }
        log("  " + czas() + "  " + nazwa + "(" + a + ") = " + o.tekst);
        return o;
    }

    static Odp radio(String n, Object... a) { return wolajL(U_RADIO, RADIO, n, a); }
    static Odp audio(String n, Object... a) { return wolajL(U_AUDIO, AUDIO, n, a); }
    static Odp sprzet(String n, Object... a) { return wolajL(U_SPRZET, SPRZET, n, a); }

    /** Nazwy parametrów metody (z kodu), np. playRadio/2 → [band, freq]; null, gdy producent je usunął. */
    static String[] nazwyParametrow(String metoda, int n) {
        String k = "." + metoda + "/" + n;
        synchronized (NAZWY) {
            for (Map.Entry<String, String[]> e : NAZWY.entrySet()) if (e.getKey().endsWith(k) && e.getKey().contains("Proxy")) return e.getValue();
            for (Map.Entry<String, String[]> e : NAZWY.entrySet()) if (e.getKey().endsWith(k) && e.getKey().contains(".radio.")) return e.getValue();
            for (Map.Entry<String, String[]> e : NAZWY.entrySet()) if (e.getKey().endsWith(k)) return e.getValue();
        }
        return null;
    }

    /** Stała z kodu radia: pierwsza, której nazwa pasuje do wzorca (w klasach o nazwie pasującej do „klasy”). */
    static Map.Entry<String, Integer> stala(String klasy, String wzor) {
        Pattern k = Pattern.compile(klasy), w = Pattern.compile(wzor);
        synchronized (STALE) {
            for (Map.Entry<String, Map<String, Object>> e : STALE.entrySet()) {
                if (!k.matcher(e.getKey()).find()) continue;
                for (Map.Entry<String, Object> f : e.getValue().entrySet())
                    if (f.getValue() instanceof Integer && w.matcher(f.getKey()).matches())
                        return new java.util.AbstractMap.SimpleEntry<>(e.getKey().substring(e.getKey().lastIndexOf('.') + 1) + "." + f.getKey(), (Integer) f.getValue());
            }
        }
        return null;
    }

    // ================================================================== przywracanie po awarii (zapisane w ustawieniach X5)
    /** Zapamiętuje, jak wrócić – gdyby X5 padł w trakcie próby, przywróci przy następnym starcie. */
    static void zapamietaj(Context c, JSONObject j) {
        SharedPreferences p = Motyw.prefs(c);
        try {
            JSONArray a = new JSONArray(p.getString(P_COFNIJ, "[]"));
            a.put(j);
            p.edit().putString(P_COFNIJ, a.toString()).commit();
        } catch (Throwable ignored) { }
    }

    static JSONObject usl(String u, String d, String m, Object... arg) {
        JSONObject j = new JSONObject();
        try {
            j.put("u", u); j.put("d", d); j.put("m", m);
            JSONArray a = new JSONArray();
            for (Object x : arg) {
                if (x instanceof int[]) { JSONArray t = new JSONArray(); for (int v : (int[]) x) t.put(v); a.put(t); } else a.put(x);
            }
            j.put("a", a);
        } catch (Throwable ignored) { }
        return j;
    }

    static void zapomnij(Context c) { Motyw.prefs(c).edit().remove(P_COFNIJ).commit(); }

    /** Glowna.onCreate: przerwana próba – wracamy do zapisanych wartości. */
    static void poStarcie(Context c) {
        String s = Motyw.prefs(c).getString(P_COFNIJ, null);
        if (s == null || zajety()) return;   // ekran X5 zbudował się od nowa w trakcie próby – ona sama wróci
        zapomnij(c);
        final Context a = c.getApplicationContext();
        new Thread(() -> {
            try { Mozliwosci.zdarzenie(a, "STEROWANIE: przerwana próba – przywracam: " + s); przywroc(a, new JSONArray(s)); }
            catch (Throwable t) { Mozliwosci.zdarzenie(a, "STEROWANIE: przywracanie – " + t); }
        }, "sterowanie-przywroc").start();
    }

    /** Przywraca w odwrotnej kolejności. */
    static void przywroc(Context c, JSONArray a) throws Exception {
        for (int i = a.length() - 1; i >= 0; i--) {
            JSONObject j = a.getJSONObject(i);
            if (j.has("u")) {
                JSONArray x = j.getJSONArray("a");
                Object[] arg = new Object[x.length()];
                for (int k = 0; k < x.length(); k++) {
                    Object v = x.get(k);
                    if (v instanceof JSONArray) { JSONArray t = (JSONArray) v; int[] w = new int[t.length()]; for (int q = 0; q < w.length; q++) w[q] = t.getInt(q); arg[k] = w; }
                    else arg[k] = v;
                }
                wolajL(j.getString("u"), j.getString("d"), j.getString("m"), arg);
            } else if (j.has("s")) {
                try { Settings.System.putInt(c.getContentResolver(), j.getString("s"), j.getInt("v")); } catch (Throwable ignored) { }
            } else if (j.has("g")) {
                try { ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).setStreamVolume(j.getInt("g"), j.getInt("v"), 0); } catch (Throwable ignored) { }
            } else if (j.has("bt")) {
                try { BluetoothAdapter b = BluetoothAdapter.getDefaultAdapter(); if (!b.isEnabled()) b.enable(); } catch (Throwable ignored) { }
            } else if (j.has("wf")) {
                try { ((android.net.wifi.WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE)).setWifiEnabled(true); } catch (Throwable ignored) { }
            } else if (j.has("mik")) {
                try { ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).setMicrophoneMute(j.getBoolean("mik")); } catch (Throwable ignored) { }
            }
        }
    }

    // ================================================================== nasłuch: usługi radia i komunikaty
    static final List<String> ZDARZENIA = new ArrayList<>();
    static final List<Bundle> PACZKI_RADIA = new ArrayList<>();
    static volatile Bundle fm;   // ostatni com.imotor.intent.MEDIA_INFO dla radia (Media_Type=1)
    static volatile String numer;   // numer dzwoniącego (z komunikatów)

    static void zdarzenie(String kto, String opis) {
        String l = czas() + "  " + kto + ": " + opis;
        synchronized (ZDARZENIA) { ZDARZENIA.add(l); if (ZDARZENIA.size() > 800) ZDARZENIA.remove(0); }
        log("  » " + l);
    }

    static List<String> zdarzenia(int ile) {
        synchronized (ZDARZENIA) { return new ArrayList<>(ZDARZENIA.subList(Math.max(0, ZDARZENIA.size() - ile), ZDARZENIA.size())); }
    }

    /** Słuchacz usługi radia: dekoduje wywołania po typach z kodu (int, boolean, tekst, Bundle). */
    static final class Sluch extends Binder {
        final String desk, kto;
        Sluch(String desk, String kto) { this.desk = desk; this.kto = kto; attachInterface(null, desk); }

        @Override protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) {
            if (code == INTERFACE_TRANSACTION) { if (reply != null) reply.writeString(desk); return true; }
            String opis;
            try {
                data.enforceInterface(desk);
                Dex.Metoda m = metoda(desk, code);
                StringBuilder s = new StringBuilder(m == null ? "#" + code : m.nazwa).append('(');
                if (m == null) s.append(Badanie.surowe(data));
                else for (int i = 0; i < m.parametry.length; i++) { if (i > 0) s.append(", "); s.append(argument(data, m.parametry[i], kto)); }
                opis = s.append(')').toString();
            } catch (Throwable t) { opis = "#" + code + " (" + t.getClass().getSimpleName() + ")"; }
            zdarzenie(kto, opis);
            if ((flags & FLAG_ONEWAY) == 0 && reply != null) reply.writeNoException();
            return true;
        }
    }

    private static String argument(Parcel d, String t, String kto) {
        switch (t) {
            case "I": return String.valueOf(d.readInt());
            case "Z": return String.valueOf(d.readInt() != 0);
            case "J": return String.valueOf(d.readLong());
            case "D": return String.valueOf(d.readDouble());
            case "F": return String.valueOf(d.readFloat());
            case "Ljava/lang/String;": return bez(d.readString());
            case "Landroid/os/Bundle;": {
                if (d.readInt() == 0) return "null";
                int poz = d.dataPosition();
                try {
                    Bundle b = Bundle.CREATOR.createFromParcel(d);
                    b.setClassLoader(Sterowanie.class.getClassLoader());
                    String s = opisPaczki(b);
                    if (kto.equals("RADIO")) synchronized (PACZKI_RADIA) { PACZKI_RADIA.add(b); if (PACZKI_RADIA.size() > 60) PACZKI_RADIA.remove(0); }
                    return s;
                } catch (Throwable e) { d.setDataPosition(poz); return Badanie.surowe(d); }
            }
            default: return Badanie.surowe(d);
        }
    }

    /** Bez numerów telefonów (ciągi 7+ cyfr) i adresów MAC – raport idzie poza radio. */
    static String bez(String s) { return s == null ? null : Badanie.bezpieczny(s).replaceAll("\\+?\\d[\\d \\-]{5,}\\d", "(numer)"); }

    static String opisPaczki(Bundle b) {
        StringBuilder s = new StringBuilder("{");
        for (String k : new java.util.TreeSet<>(b.keySet())) {
            Object v;
            try { v = b.get(k); } catch (Throwable e) { v = "?"; }
            if (s.length() > 1) s.append(", ");
            s.append(k).append('=');
            if (v instanceof int[]) s.append(Arrays.toString((int[]) v));
            else if (v instanceof String[]) s.append(Arrays.toString((String[]) v));
            else if (v instanceof Object[]) s.append(Arrays.toString((Object[]) v));
            else s.append(Mozliwosci.wartosc(k, v));
        }
        return bez(s.append('}').toString());
    }

    private static final List<Sluch> SLUCHACZE = new ArrayList<>();
    private static BroadcastReceiver odbiornik;

    static final String[] KOMUNIKATY = {
            "com.imotor.intent.MEDIA_INFO", "com.imotor.intent.MEDIA_PLAY_STATE", "com.imotor.intent.MEDIA_APP_EXIT", "com.imotor.intent.AUDIO_FOCUS_STATE",
            "com.imotor.btmusic.AUDIO_FOCUS_CHANGE", "com.imotor.intent.action.A2DP_PLAYING_STATE", "imotor.intent.action.ACTION_EQ_CHANGED",
            "com.imotor.media.VOLUME_CHANGED_ACTION", "imotor.intent.action.AVRCP_MEDIA_INFO", "imotor.intent.action.AVRCP_MEDIA_PLAYING_INFO",
            "imotor.intent.action.AVRCP_NOTIFICATION_CHANGED", "com.imotor.intent.action.ACTION_HFP_RINGER_STATE_CHANGED",
            "com.imotor.intent.action.BLUETOOTH_CONNNECTION_STATE_CHANGE", "imotor.intent.action.BACKLIGHT_ON", "imotor.intent.action.BACKLIGHT_OFF",
            "android.bluetooth.a2dp-sink.profile.action.PLAYING_STATE_CHANGED", "android.bluetooth.a2dp-sink.profile.action.AUDIO_CONFIG_CHANGED",
            TelephonyManager.ACTION_PHONE_STATE_CHANGED, "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED",
            "android.bluetooth.headsetclient.profile.action.AG_EVENT", "android.media.VOLUME_CHANGED_ACTION",
            "com.imotor.intent.POWER_MODE", "com.imotor.intent.VEHICLE_INFO" };

    /** Włącza słuchaczy usług (radio, dźwięk, aplikacje, auto) i komunikatów. Bez klawiszy – kierownica nietknięta. */
    static void sluchaj(Context c) {
        przestan(c);
        Sluch r = new Sluch(RADIO_CB, "RADIO"), a = new Sluch(AUDIO_CB, "DŹWIĘK"), p = new Sluch(APL_CB, "APLIKACJE"), v = new Sluch(AUTO_CB, "AUTO");
        synchronized (SLUCHACZE) { SLUCHACZE.addAll(Arrays.asList(r, a, p, v)); }
        radio("registerCallback", c.getPackageName(), r);
        audio("registerVolumeCallback", a);
        wolajL(U_APL, APL, "registerAppStateCallback", p);
        wolajL(U_AUTO, AUTO, "registerSignalListener", v);
        IntentFilter f = new IntentFilter();
        for (String k : KOMUNIKATY) f.addAction(k);
        odbiornik = new BroadcastReceiver() {
            final Map<String, String> ost = new HashMap<>();
            @Override public void onReceive(Context cx, Intent i) {
                String ak = i.getAction();
                if (ak == null) return;
                Bundle e = null;
                try { e = i.getExtras(); } catch (Throwable ignored) { }
                if (ak.equals("com.imotor.intent.MEDIA_INFO") && e != null && e.getInt("Media_Type", -1) == 1) fm = new Bundle(e);
                if (e != null) for (String k : e.keySet()) {
                    if (!k.toUpperCase(Locale.ROOT).contains("NUMBER")) continue;
                    Object nv = e.get(k);
                    if (nv instanceof String && !((String) nv).isEmpty()) numer = (String) nv;
                }
                String s = e == null ? "" : opisPaczki(e);
                if (s.equals(ost.get(ak))) return;   // RDS przewija nazwę – te same paczki pomijamy
                ost.put(ak, s);
                zdarzenie("KOMUNIKAT", ak.substring(ak.lastIndexOf('.') + 1) + " " + s);
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 33) c.getApplicationContext().registerReceiver(odbiornik, f, Context.RECEIVER_EXPORTED);
            else c.getApplicationContext().registerReceiver(odbiornik, f);
        } catch (Throwable t) { log("Nasłuch komunikatów: " + t); }
    }

    static void przestan(Context c) {
        List<Sluch> l;
        synchronized (SLUCHACZE) { l = new ArrayList<>(SLUCHACZE); SLUCHACZE.clear(); }
        for (Sluch s : l) {
            switch (s.kto) {
                case "RADIO": radio("unregisterCallback", c.getPackageName(), s); break;
                case "DŹWIĘK": audio("unregisterVolumeCallback", s); break;
                case "APLIKACJE": wolajL(U_APL, APL, "unregisterAppStateCallback", s); break;
                case "AUTO": wolajL(U_AUTO, AUTO, "unregisterSignalListener", s); break;
            }
        }
        if (odbiornik != null) try { c.getApplicationContext().unregisterReceiver(odbiornik); } catch (Throwable ignored) { }
        odbiornik = null;
    }

    // ================================================================== część automatyczna (~3 min, tylko odczyt)
    static void automatycznie(Context c) {
        czytajKod(c);
        postep("Spisuję stałe z kodu radia");
        log("\n=== STAŁE Z KODU RADIA (polecenia, pasma, style korektora, kanały dźwięku, mikrofony) ===");
        int n = 0;
        synchronized (STALE) {
            for (Map.Entry<String, Map<String, Object>> e : STALE.entrySet()) {
                if (n > 2500) { log("  … (ucięte)"); break; }
                log("# " + e.getKey());
                for (Map.Entry<String, Object> f : e.getValue().entrySet()) {
                    Object v = f.getValue();
                    log("    " + f.getKey() + " = " + (v instanceof String ? "„" + Badanie.bezpieczny((String) v) + "”" : v));
                    n++;
                }
            }
        }
        log("\n=== NAZWY PARAMETRÓW (kolejność liczb w poleceniach) ===");
        for (String m : new String[] { "playRadio/2", "saveFreqToBand/3", "playRadioIndex/3", "setBalance/2", "setEqValues/2", "switchAudioChannel/2", "registerCallback/2", "getState/1", "getBandTypeInfo/1" }) {
            String[] p = m.split("/");
            String[] nz = nazwyParametrow(p[0], Integer.parseInt(p[1]));
            log("  " + m + " → " + (nz == null ? "nie wiadomo (producent usunął nazwy)" : Arrays.toString(nz)));
        }
        for (Object[] u : new Object[][] { { U_RADIO, RADIO }, { U_AUDIO, AUDIO }, { U_SPRZET, SPRZET }, { U_APL, APL }, { U_AUTO, AUTO } }) {
            String usl = (String) u[0], desk = (String) u[1];
            postep("Pytam " + usl);
            log("\n=== " + usl + " – " + desk + " (tylko odczyt) ===");
            if (binder(usl) == null) { log("  usługi nie ma"); continue; }
            Dex.Aidl a = interfejs(desk);
            if (a == null) { log("  interfejsu nie znam"); continue; }
            for (Dex.Metoda m : a.metody) if (m.parametry.length == 0 && !"V".equals(m.zwraca) && m.nazwa.matches("(get|is|has|support)[A-Z0-9_].*")) wolajL(usl, desk, m.nazwa);
        }
        postep("Pytam o pasma, style korektora, kanały i sygnały auta");
        log("\n=== PYTANIA Z PARAMETREM ===");
        for (int k = 0; k <= 7; k++) { radio("isBandModeValid", k); radio("getBandTypeInfo", k); }
        for (int k = 0; k <= 31; k++) radio("getState", k);
        int[] style = audio("getEqStyles").tablica();
        if (style != null) for (int i = 0; i < style.length && i < 24; i++) { audio("getEqValues", style[i]); audio("getEqQValues", style[i]); }
        for (int k = 0; k <= 10; k++) { audio("getStreamVolumeOffset", k); audio("getStreamVolumeOffsetRange", k); }
        for (String p : new String[] { Odtwarzacz.P_FM, Odtwarzacz.P_BT_APL, c.getPackageName() }) wolajL(U_APL, APL, "isAudioFocusGain", p);
        List<Integer> sygnaly = new ArrayList<>();
        synchronized (STALE) {
            for (Map.Entry<String, Map<String, Object>> e : STALE.entrySet())
                if (e.getKey().contains(".vehicle.")) for (Map.Entry<String, Object> f : e.getValue().entrySet())
                    if (f.getValue() instanceof Integer && f.getKey().matches("(?i).*(SIGNAL|SIG_|ILL|BRAKE|REVERSE|DOOR|LIGHT|ACC|PARK).*") && !sygnaly.contains(f.getValue()) && sygnaly.size() < 120) sygnaly.add((Integer) f.getValue());
        }
        if (sygnaly.isEmpty()) for (int k = 0; k <= 40; k++) sygnaly.add(k);
        log("Sygnały auta do odczytu: " + sygnaly);
        for (int id : sygnaly) { wolajL(U_AUTO, AUTO, "isSignalOn", id); wolajL(U_AUTO, AUTO, "getIntSignalState", id); }
        postep("Czytam ustawienia radia (isettings)");
        log("\n=== USTAWIENIA RADIA (isettings / settings) ===");
        Pattern wazne = Pattern.compile("(?i).*(radio|fm|am_|eq|sound|balance|loud|bass|treble|middle|subwoofer|volume|mic|bright|preset|band|freq|station|rds).*");
        ContentResolver cr = c.getContentResolver();
        for (String adr : new String[] { "content://isettings/system", "content://isettings/global", "content://isettings/secure",
                "content://settings/system", "content://settings/global" }) {
            try (Cursor k = cr.query(Uri.parse(adr), null, null, null, null)) {
                if (k == null) { log("  " + adr + ": brak"); continue; }
                int in = k.getColumnIndex("name"), iv = k.getColumnIndex("value"), ile = 0;
                while (k.moveToNext() && in >= 0 && iv >= 0) {
                    String nm = k.getString(in);
                    if (nm == null || !wazne.matcher(nm).matches()) continue;
                    log("  " + adr.substring(10) + "/" + nm + " = " + Mozliwosci.wartosc(nm, k.getString(iv)));
                    ile++;
                }
                log("  " + adr + ": " + ile + " pozycji o radiu i dźwięku");
            } catch (Throwable t) { log("  " + adr + ": " + t.getClass().getSimpleName()); }
        }
        postep("Dźwięk Androida i wejścia mikrofonu");
        log("\n=== DŹWIĘK ANDROIDA ===");
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        for (int s = 0; s <= 10; s++) try { log("  strumień " + s + ": " + am.getStreamVolume(s) + " z " + am.getStreamMaxVolume(s)); } catch (Throwable ignored) { }
        log("  tryb " + am.getMode() + ", mikrofon wyciszony: " + am.isMicrophoneMute());
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS))
            log("  wejście: typ " + d.getType() + " „" + d.getProductName() + "” adres " + d.getAddress() + " częstotliwości " + Arrays.toString(d.getSampleRates()) + " kanały " + Arrays.toString(d.getChannelCounts()));
        log("\n=== KONTAKTY (zdjęcia do ekranu połączenia) ===\n  " + ProbyNowe.zdjecia(c));
        log("  SMS-y po Bluetooth w radiu: " + DiagDodatki.mapKlient(c));
        postep("Włączam nasłuch radia i dźwięku");
        log("\n=== NASŁUCH (od teraz do końca testu) ===");
        sluchaj(c);
        postep("Gotowe");
    }

    // ================================================================== radio FM – pomocnicze
    static Integer czestotliwosc() { Integer f = freq(); log("  " + czas() + "  częstotliwość = " + f); return f; }

    /** Z usługi radia, a gdy nie odpowiada – z komunikatu, który radio samo rozsyła (Media_Title „95.60” → 9560). */
    static Integer freq() {
        Integer f = wolaj(U_RADIO, RADIO, "getPlayingFreq").liczba();
        if (f != null && f > 0) return f;
        try { return (int) Math.round(Double.parseDouble(String.valueOf(fm.get("Media_Title")).trim().replace(',', '.')) * 100); }
        catch (Throwable t) { return null; }
    }

    /** Pasmo z ostatniego komunikatu radia (Media_Album 0 = FM1, 1 = FM2). */
    static int pasmo() { Bundle b = fm; if (b == null) return 0; try { return Integer.parseInt(String.valueOf(b.get("Media_Album")).trim()); } catch (Throwable t) { return 0; } }

    static String stacja() {
        Bundle b = fm;
        if (b == null) return "";
        Object t = b.get("Media_Title"), p = b.get("Media_PsName");
        return (t == null ? "" : String.valueOf(t).trim().replace('.', ',') + " MHz") + (p == null || String.valueOf(p).trim().isEmpty() ? "" : "  „" + String.valueOf(p).trim() + "”");
    }

    /** Ile jednostek radia to 1 MHz (z odczytu częstotliwości i tytułu z komunikatu; inaczej z zakresu liczby). */
    static int skala(int f) {
        Bundle b = fm;
        try {
            double mhz = Double.parseDouble(String.valueOf(b.get("Media_Title")).replace(',', '.'));
            if (mhz > 60 && mhz < 120) { long s = Math.round(f / mhz); if (s == 10 || s == 100 || s == 1000 || s == 1_000_000) return (int) s; }
        } catch (Throwable ignored) { }
        if (f >= 600 && f <= 1200) return 10;
        if (f >= 6000 && f <= 12000) return 100;
        if (f >= 60000 && f <= 120000) return 1000;
        return 1_000_000;
    }

    static String mhz(int f, int skala) { return String.format(Locale.ROOT, "%.2f", f / (double) skala).replace('.', ','); }

    /** Czeka do ms, aż radio poda częstotliwość cel (albo inną niż „nie”); zwraca ostatni odczyt. */
    static Integer czekajNa(Integer cel, Integer nie, long ms) {
        long t0 = System.currentTimeMillis();
        Integer f = null;
        while (System.currentTimeMillis() - t0 < ms) {
            f = freq();
            if (f != null && cel != null && f.equals(cel)) return f;
            if (f != null && nie != null && !f.equals(nie)) return f;
            try { Thread.sleep(250); } catch (InterruptedException e) { break; }
        }
        log("  " + czas() + "  getPlayingFreq() = " + f);
        return f;
    }

    /** Kolejność (pasmo, częstotliwość)? Z nazw parametrów; null = nie wiadomo. */
    static Boolean pasmoPierwsze() {
        String[] n = nazwyParametrow("playRadio", 2);
        if (n == null || n[0] == null || n[1] == null) return null;
        if (n[0].matches("(?i).*(band|wave|type|mode).*") || n[1].matches("(?i).*fre.*")) return true;
        if (n[0].matches("(?i).*fre.*") || n[1].matches("(?i).*(band|wave|type|mode).*")) return false;
        return null;
    }

    static volatile Boolean kolejnosc = null;   // ustalona w próbie strojenia
    static volatile Integer pasmoStrojenia = null;   // gdy radio nie przyjmuje numeru pasma z komunikatu – to, które przyjęło

    /** Nastawia częstotliwość (z ustaloną albo sprawdzaną kolejnością) – zwraca opis. */
    static String nastaw(int pasmo, int f) {
        if (pasmoStrojenia != null) pasmo = pasmoStrojenia;
        Boolean k = kolejnosc != null ? kolejnosc : pasmoPierwsze();
        if (k == null) k = true;
        radio("playRadio", k ? pasmo : f, k ? f : pasmo);
        Integer w = czekajNa(f, null, 2500);
        if (w != null && w == f) { kolejnosc = k; return "ok"; }
        if (kolejnosc == null && pasmoPierwsze() == null) {   // nie wiadomo, w jakiej kolejności – druga próba odwrotnie
            radio("playRadio", k ? f : pasmo, k ? pasmo : f);
            w = czekajNa(f, null, 2500);
            if (w != null && w == f) { kolejnosc = !k; return "ok (odwrotna kolejność liczb)"; }
        }
        if (kolejnosc == null) for (int b = 0; b <= 5; b++) {   // tylko pasma, które radio samo uznaje za swoje
            if (b == pasmo || !Boolean.TRUE.equals(wolaj(U_RADIO, RADIO, "isBandModeValid", b).tak())) continue;
            radio("playRadio", k ? b : f, k ? f : b);
            w = czekajNa(f, null, 2000);
            if (w != null && w == f) { kolejnosc = k; pasmoStrojenia = b; return "ok (pasmo " + b + ")"; }
        }
        return "NIE UDAŁO SIĘ, radio podaje " + w;
    }

    private static String wroc(int[] st) {
        String w = nastaw(st[1], st[0]);
        return "wracam na " + mhz(st[0], st[2]) + " → " + w + (w.startsWith("NIE") ? " – ustaw swoją stację w radiu" : "");
    }

    /** Ulubione stacje z paczek radia: tablica liczb w zakresie częstotliwości (ostatnia znaleziona). */
    static int[] ulubione(int skala) {
        List<Bundle> l;
        synchronized (PACZKI_RADIA) { l = new ArrayList<>(PACZKI_RADIA); }
        Collections.reverse(l);
        for (Bundle b : l) for (String k : b.keySet()) {
            Object v;
            try { v = b.get(k); } catch (Throwable t) { continue; }
            int[] t = null;
            if (v instanceof int[]) t = (int[]) v;
            else if (v instanceof ArrayList) { ArrayList<?> a = (ArrayList<?>) v; t = new int[a.size()]; for (int i = 0; i < t.length; i++) t[i] = a.get(i) instanceof Integer ? (Integer) a.get(i) : -1; }
            if (t == null || t.length < 5 || t.length > 40) continue;
            int ok = 0;
            for (int x : t) if (x >= 76 * skala && x <= 108 * skala) ok++;
            if (ok * 2 >= t.length) return t;
        }
        return null;
    }

    // ================================================================== próby
    interface Zadanie { String zrob() throws Exception; }
    interface Potrzebna { boolean sprawdz(Map<String, String> odpowiedzi); }

    /** Czy próba zawiodła: nie wykonała się albo kierowca odpowiedział, że nic nie dała. */
    static boolean zawiodla(Proba p, Map<String, String> o) {
        String x = p.klucz == null ? null : o.get(p.klucz);
        return !p.udana() || x != null && x.matches("Nie|Nic|Nic się nie zmieniło|Nie wiem");
    }

    /** Pominięcie próby z powodem (np. nie znamy polecenia). */
    static final class Pomin extends Exception { Pomin(String s) { super(s); } }

    static final class Proba {
        final String tytul, opis;
        String klucz, pytanie; String[] opcje;
        String klucz2, pytanie2; String[] opcje2;
        volatile String postep;    // co się właśnie dzieje (duży napis w czasie próby)
        int sek;
        Zadanie zrob, cofnij;
        volatile int stan;   // 0 czeka, 1 robi, 2 trzyma, 3 wraca, 4 gotowe
        volatile String wynik, powrot;
        volatile long trzymaDo;
        boolean potwierdz;
        boolean mozeStop;          // długa próba (jazda) – przycisk „Zakończ”
        volatile boolean stop;
        String zapas;              // próba zapasowa: czego dotyczy (na ekranie)
        Potrzebna potrzebna;       // null = zawsze; inaczej tylko, gdy poprzednia droga zawiodła
        Proba zapas(String czego, Potrzebna p) { zapas = czego; potrzebna = p; return this; }
        boolean udana() { return stan == 4 && wynik != null && !wynik.startsWith("pominięte") && !wynik.startsWith("błąd") && !wynik.contains("NIE UDAŁO"); }
        volatile boolean zmiana;   // zrob już coś zmienił – tylko wtedy wracamy
        Proba(String tytul, String opis, int sek) { this.tytul = tytul; this.opis = opis; this.sek = sek; }
        Proba pyt(String klucz, String pytanie, String... opcje) { this.klucz = klucz; this.pytanie = pytanie; this.opcje = opcje; return this; }
        Proba pyt2(String klucz, String pytanie, String... opcje) { klucz2 = klucz; pytanie2 = pytanie; opcje2 = opcje; return this; }
    }

    private static volatile Thread watek;

    /** Próba w tle: zrób → trzymaj sek → wróć. Odśwież woła się na wątku ekranu po każdej zmianie stanu. */
    static void uruchom(Context c, Proba p, Runnable odswiez) {
        if (watek != null && watek.isAlive()) return;
        p.stan = 1; p.wynik = null; p.powrot = null; p.zmiana = false; p.stop = false; p.postep = null;
        H.post(odswiez);
        final Context a = c.getApplicationContext();
        watek = new Thread(() -> {
            log("\n--- PRÓBA: " + p.tytul + " (" + czas() + ") ---");
            try { p.wynik = p.zrob.zrob(); }
            catch (Pomin e) { p.wynik = "pominięte: " + e.getMessage(); }
            catch (Throwable t) { p.wynik = "błąd: " + t; }
            log("  WYNIK: " + p.wynik);
            if (p.cofnij != null && p.zmiana) {
                p.stan = 2; p.trzymaDo = System.currentTimeMillis() + p.sek * 1000L;
                H.post(odswiez);
                try { Thread.sleep(p.sek * 1000L); } catch (InterruptedException ignored) { log("  (powrót wcześniej)"); }
                p.stan = 3; H.post(odswiez);
                try { p.powrot = p.cofnij.zrob(); } catch (Throwable t) { p.powrot = "błąd: " + t; }
                log("  POWRÓT: " + p.powrot);
                zapomnij(a);
            }
            p.stan = 4;
            H.post(odswiez);
        }, "sterowanie");
        watek.start();
    }

    /** Wróć od razu (przerwanie testu albo „Wróć teraz”). */
    static void wrocTeraz() { Thread w = watek; if (w != null && w.isAlive()) w.interrupt(); }

    static boolean zajety() { Thread w = watek; return w != null && w.isAlive(); }

    // ------------------------------------------------------------------ Radio FM
    static List<Proba> probyFm(Context c) {
        List<Proba> l = new ArrayList<>();
        final int[] st = new int[3];   // częstotliwość przed, pasmo, skala

        Proba p = new Proba("Strojenie innej stacji", "X5 nastawi inną stację na 6 s (RMF FM 89,3 albo Złote Przeboje 95,6), potem wróci na Twoją.", 6)
                .pyt("FM – strojenie", "Słychać było inną stację, a potem znowu Twoją?", "Tak", "Tylko zmianę", "Nic się nie zmieniło");
        p.zrob = () -> {
            Integer f0 = czestotliwosc();
            if (f0 == null) throw new Pomin("radio nie podaje częstotliwości – czy gra radio FM?");
            st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
            int cel = Math.abs(f0 - (int) Math.round(89.3 * st[2])) < st[2] / 10 ? (int) Math.round(95.6 * st[2]) : (int) Math.round(89.3 * st[2]);
            zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", st[1], f0));   // kolejność do poprawki niżej – przy awarii lepsza próba niż nic
            p.zmiana = true;
            String w = nastaw(st[1], cel);
            if (kolejnosc != null && !kolejnosc) { zapomnij(c); zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", f0, st[1])); }
            return "było " + mhz(f0, st[2]) + " MHz (pasmo " + st[1] + ", 1 MHz = " + st[2] + "), nastawiam " + mhz(cel, st[2]) + " → " + w
                    + (kolejnosc == null ? "" : ", kolejność: " + (kolejnosc ? "(pasmo, częstotliwość)" : "(częstotliwość, pasmo)"));
        };
        p.cofnij = () -> wroc(st);
        l.add(p);

        for (int kier = 0; kier < 2; kier++) {
            final boolean gora = kier == 0;
            Proba s = new Proba("Szukanie stacji " + (gora ? "w górę" : "w dół"), "X5 każe radiu szukać następnej stacji " + (gora ? "w górę" : "w dół") + ", trzyma ją 5 s i wraca na Twoją.", 5)
                    .pyt("FM – szukanie " + (gora ? "w górę" : "w dół"), "Radio przeskoczyło na inną stację i wróciło?", "Tak", "Tylko przeskoczyło", "Nic");
            s.zrob = () -> {
                Map.Entry<String, Integer> k = stala("\\.radio\\.", gora ? "(?i).*SEEK.*(UP|NEXT|FORWARD|INC|ADD).*|(?i).*(NEXT|UP)_?SEEK.*" : "(?i).*SEEK.*(DOWN|PREV|BACK|DEC|SUB).*|(?i).*(PREV|DOWN)_?SEEK.*");
                if (k == null) throw new Pomin("w kodzie radia nie ma stałej „szukaj " + (gora ? "w górę" : "w dół") + "”");
                Integer f0 = czestotliwosc();
                if (f0 == null) throw new Pomin("radio nie podaje częstotliwości");
                st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
                zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", kolejnosc == null || kolejnosc ? st[1] : f0, kolejnosc == null || kolejnosc ? f0 : st[1]));
                s.zmiana = true;
                radio("radioCmd", k.getValue());
                Integer f1 = czekajNa(null, f0, 9000);
                return k.getKey() + " = " + k.getValue() + " → było " + mhz(f0, st[2]) + ", jest " + (f1 == null ? "?" : mhz(f1, st[2])) + " MHz";
            };
            s.cofnij = () -> { radio("stopSeek"); return wroc(st); };
            l.add(s);
        }
        for (int kier = 0; kier < 2; kier++) {
            final boolean gora = kier == 0;
            Proba s = new Proba("Krok " + (gora ? "+" : "−") + "0,05 MHz", "X5 przestroi radio o jeden krok " + (gora ? "w górę" : "w dół") + " na 4 s (stacja może zaszumieć) i wróci.", 4)
                    .pyt("FM – krok " + (gora ? "w górę" : "w dół"), "Słychać było zmianę (szum albo cichszą stację)?", "Tak", "Nie", "Nie wiem");
            s.zrob = () -> {
                Integer f0 = czestotliwosc();
                if (f0 == null) throw new Pomin("radio nie podaje częstotliwości");
                st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
                zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", kolejnosc == null || kolejnosc ? st[1] : f0, kolejnosc == null || kolejnosc ? f0 : st[1]));
                Map.Entry<String, Integer> k = stala("\\.radio\\.", gora ? "(?i).*(STEP|TUNE|FINE).*(UP|NEXT|INC|ADD|FORWARD).*|(?i).*(UP|NEXT|INC)_?(STEP|TUNE).*" : "(?i).*(STEP|TUNE|FINE).*(DOWN|PREV|DEC|SUB|BACK).*|(?i).*(DOWN|PREV|DEC)_?(STEP|TUNE).*");
                s.zmiana = true;
                if (k != null) {
                    radio("radioCmd", k.getValue());
                    Integer f1 = czekajNa(null, f0, 2500);
                    if (f1 != null && !f1.equals(f0)) return k.getKey() + " = " + k.getValue() + " → " + mhz(f0, st[2]) + " → " + mhz(f1, st[2]) + " MHz";
                    log("  polecenie kroku nie zmieniło częstotliwości – nastawiam wprost");
                }
                int krok = Math.max(1, st[2] / 20), cel = gora ? f0 + krok : f0 - krok;
                return (k == null ? "stałej „krok” brak – " : "") + "nastawiam wprost " + mhz(cel, st[2]) + " MHz → " + nastaw(st[1], cel);
            };
            s.cofnij = () -> wroc(st);
            l.add(s);
        }

        Proba z = new Proba("Zapis ulubionej", "X5 zapisze grającą stację w to samo miejsce na liście ulubionych, w którym już jest – nic się nie zmieni. Sprawdzamy tylko, czy zapis działa.", 0)
                .pyt("FM – zapis ulubionej", "Lista ulubionych w radiu wygląda tak samo jak przed?", "Tak", "Nie", "Nie sprawdzałem");
        z.potwierdz = true;
        z.zrob = () -> {
            String[] n = nazwyParametrow("saveFreqToBand", 3);
            if (n == null) throw new Pomin("nie wiem, w jakiej kolejności podać pasmo, miejsce i częstotliwość – nie ryzykuję ulubionych");
            int ip = -1, ii = -1, ifr = -1;
            for (int i = 0; i < 3; i++) {
                String x = n[i] == null ? "" : n[i];
                if (x.matches("(?i).*fre.*")) ifr = i; else if (x.matches("(?i).*(band|wave).*")) ip = i; else if (x.matches("(?i).*(idx|index|pos|num|preset|no|item|which).*")) ii = i;
            }
            if (ip < 0 || ii < 0 || ifr < 0) throw new Pomin("nazwy parametrów niejasne " + Arrays.toString(n) + " – nie ryzykuję ulubionych");
            Integer f0 = czestotliwosc();
            if (f0 == null) throw new Pomin("radio nie podaje częstotliwości");
            int sk = skala(f0);
            int[] u = ulubione(sk);
            if (u == null) throw new Pomin("radio nie podało listy ulubionych – nie wiem, w którym miejscu jest ta stacja");
            int miejsce = -1;
            for (int i = 0; i < u.length; i++) if (u[i] == f0) { miejsce = i; break; }
            if (miejsce < 0) throw new Pomin("grającej stacji nie ma na liście ulubionych " + Arrays.toString(u));
            Object[] a = new Object[3];
            a[ip] = pasmo(); a[ii] = miejsce; a[ifr] = f0;
            Odp o = radio("saveFreqToBand", a);
            Thread.sleep(1500);
            int[] po = ulubione(sk);
            return "ulubione " + Arrays.toString(u) + ", stacja " + mhz(f0, sk) + " w miejscu " + miejsce + " → " + o + (po == null ? "" : ", po zapisie " + Arrays.toString(po) + (Arrays.equals(po, u) ? " (bez zmian ✓)" : " (INNE!)"));
        };
        l.add(z);

        Proba r = new Proba("Odczyt: RDS, sygnał, czułość", "Tylko odczyt – X5 nic nie zmienia.", 0)
                .pyt("FM – odczyt zgodny", "Częstotliwość i nazwa stacji niżej zgadzają się z tym, co gra?", "Tak", "Nie");
        r.zrob = () -> {
            StringBuilder s = new StringBuilder();
            Integer f = czestotliwosc();
            if (f != null) s.append("Radio podaje ").append(mhz(f, skala(f))).append(" MHz").append(stacja().isEmpty() ? "" : ", komunikat radia: " + stacja()).append('\n');
            s.append("RDS: ").append(radio("isRdsEnabled")).append(", czułość szukania FM ").append(radio("getFMSeekSensitivity"))
                    .append(", AM ").append(radio("getAMSeekSensitivity")).append(", tuner ").append(radio("getRadioImplType")).append(", region ").append(radio("getArea"));
            List<String> stany = new ArrayList<>();
            for (int k = 0; k <= 31; k++) { Odp o = wolaj(U_RADIO, RADIO, "getState", k); if (o.ok && !"0".equals(o.tekst)) stany.add(k + "=" + o.tekst); }
            log("  getState ≠ 0: " + stany);
            s.append("\nStany radia ≠ 0: ").append(stany.isEmpty() ? "brak" : String.join(", ", stany));
            return s.toString();
        };
        l.add(r);
        zapasyFm(c, l, st);
        for (Proba x : l) if (x.mozeStop) { l.remove(x); l.add(x); break; }   // jazda na końcu – reszta na postoju
        return l;
    }

    // ------------------------------------------------------------------ Korektor i dźwięk (z muzyką z iPhone'a)
    static List<Proba> probyDzwiek(Context c) {
        List<Proba> l = new ArrayList<>();
        final int[] v = new int[2];
        final int[][] t = new int[1][];

        Proba b = new Proba("Bas", "X5 podbije bas na 5 s, potem wróci.", 5).pyt("Dźwięk – bas", "Słychać było więcej basu?", "Tak", "Nie", "Nie wiem");
        b.zrob = () -> {
            Integer b0 = audio("getBass").liczba();
            if (b0 == null) throw new Pomin("korektor nie podaje basu");
            int[] z = audio("getBassRange").zakres();
            int max = z == null ? b0 + 6 : z[1], min = z == null ? b0 - 6 : z[0];
            int cel = b0 + 6 <= max ? b0 + 6 : Math.max(min, b0 - 6);
            v[0] = b0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBass", b0));
            b.zmiana = true;
            audio("setBass", cel);
            return "bas " + b0 + " (zakres " + (z == null ? "?" : z[0] + "…" + z[1]) + ") → " + cel + ", teraz " + audio("getBass");
        };
        b.cofnij = () -> { audio("setBass", v[0]); return "bas z powrotem " + v[0] + " → " + audio("getBass"); };
        l.add(b);

        Proba e = new Proba("Korektor – niskie pasma", "X5 podniesie niskie pasma korektora na 5 s, potem wróci.", 5)
                .pyt("Dźwięk – pasma korektora", "Słychać było zmianę?", "Tak", "Nie", "Nie wiem");
        e.zrob = () -> {
            Integer s0 = audio("getCurrentEqStyle").liczba();
            if (s0 == null) throw new Pomin("korektor nie podaje stylu");
            int[] w0 = audio("getEqValues", s0).tablica();
            if (w0 == null || w0.length == 0) throw new Pomin("korektor nie podaje wartości pasm");
            int[] z = audio("getEqItemRange").zakres();
            int max = z == null ? 12 : z[1], min = z == null ? -12 : z[0];
            int[] w1 = w0.clone();
            int ile = Math.max(1, w1.length / 3), podb = Math.max(2, (max - min) / 4);
            for (int i = 0; i < ile; i++) w1[i] = Math.min(max, w1[i] + podb);
            v[0] = s0; t[0] = w0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setEqValues", s0, w0));
            e.zmiana = true;
            audio("setEqValues", s0, w1);
            return "styl " + s0 + ", pasma " + Arrays.toString(w0) + " (zakres " + (z == null ? "?" : z[0] + "…" + z[1]) + ") → " + Arrays.toString(w1) + ", teraz " + audio("getEqValues", s0) + ", styl " + audio("getCurrentEqStyle");
        };
        e.cofnij = () -> { audio("setEqValues", v[0], t[0]); return "pasma z powrotem " + audio("getEqValues", v[0]) + ", styl " + audio("getCurrentEqStyle") + (String.valueOf(v[0]).equals(audio("getCurrentEqStyle").tekst) ? " ✓" : " (INNY STYL!)"); };
        l.add(e);

        Proba bl = new Proba("Balans w lewo", "X5 przesunie dźwięk w lewo na 5 s, potem wróci.", 5)
                .pyt("Dźwięk – balans", "Dźwięk przeszedł na lewą stronę?", "Tak", "Na prawą", "Do przodu/tyłu", "Nic");
        bl.zrob = () -> {
            int[] p = audio("getBalancePos").tablica(), r = audio("getBalanceRectWidthHeight").tablica();
            if (p == null || p.length < 2) throw new Pomin("korektor nie podaje balansu");
            String[] n = nazwyParametrow("setBalance", 2);
            v[0] = p[0]; v[1] = p[1];
            int szer = r != null && r.length >= 1 ? r[0] : 20;
            int x = Math.max(0, p[0] - Math.max(2, szer / 3));
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBalance", p[0], p[1]));
            bl.zmiana = true;
            Odp o = audio("setBalance", x, p[1]);
            return "balans " + Arrays.toString(p) + " w polu " + (r == null ? "?" : Arrays.toString(r)) + (n == null ? "" : ", parametry " + Arrays.toString(n)) + " → (" + x + ", " + p[1] + "): " + o + ", teraz " + audio("getBalancePos");
        };
        bl.cofnij = () -> { audio("setBalance", v[0], v[1]); return "balans z powrotem → " + audio("getBalancePos"); };
        l.add(bl);

        Proba ld = new Proba("Loudness", "X5 przełączy loudness (wzmocnienie basów i sopranów przy cichym graniu) na 5 s, potem wróci.", 5)
                .pyt("Dźwięk – loudness", "Słychać było zmianę?", "Tak", "Nie", "Nie wiem");
        ld.zrob = () -> {
            Boolean on = audio("isLoudnessOn").tak();
            if (on == null) throw new Pomin("korektor nie podaje loudness");
            v[0] = on ? 1 : 0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setLoudnessOn", on));
            ld.zmiana = true;
            audio("setLoudnessOn", !on);
            return "loudness " + (on ? "włączony" : "wyłączony") + " → " + (!on ? "włączam" : "wyłączam") + ", teraz " + audio("isLoudnessOn") + ", poziom " + audio("getLoudness");
        };
        ld.cofnij = () -> { audio("setLoudnessOn", v[0] == 1); return "loudness z powrotem → " + audio("isLoudnessOn"); };
        l.add(ld);

        Proba g = new Proba("Głośność", "X5 podgłośni o 3 kreski na 4 s, potem wróci.", 4)
                .pyt("Dźwięk – głośność", "Było głośniej?", "Tak", "Nie");
        g.zrob = () -> {
            Integer g0 = audio("getMasterVolume").liczba();
            if (g0 == null) throw new Pomin("radio nie podaje głośności");
            int[] z = audio("getMasterVolumeRange").zakres();
            int cel = Math.min(z == null ? g0 + 3 : z[1], g0 + 3);
            v[0] = g0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setMasterVolume", g0));
            g.zmiana = true;
            audio("setMasterVolume", cel);
            return "głośność " + g0 + " (zakres " + (z == null ? "?" : z[0] + "…" + z[1]) + ") → " + cel + ", teraz " + audio("getMasterVolume");
        };
        g.cofnij = () -> { audio("setMasterVolume", v[0]); return "głośność z powrotem → " + audio("getMasterVolume"); };
        l.add(g);

        final android.media.audiofx.Equalizer[] eq = new android.media.audiofx.Equalizer[1];
        Proba a = new Proba("Korektor Androida", "X5 włączy korektor Androida (warstwa nad radiem) z mocnym basem na 5 s, potem go wyłączy.", 5)
                .pyt("Dźwięk – korektor Androida", "Słychać było więcej basu?", "Tak", "Nie", "Nie wiem");
        a.zrob = () -> {
            android.media.audiofx.Equalizer q = new android.media.audiofx.Equalizer(1000, 0);
            short[] r = q.getBandLevelRange();
            short n = q.getNumberOfBands();
            StringBuilder s = new StringBuilder("pasm " + n + ", zakres " + r[0] + "…" + r[1] + " mB:");
            for (short i = 0; i < n; i++) s.append(' ').append(q.getCenterFreq(i) / 1000).append("Hz");
            eq[0] = q;
            a.zmiana = true;
            q.setEnabled(true);
            for (short i = 0; i < Math.min(2, n); i++) q.setBandLevel(i, r[1]);
            eq[0] = q;
            return s.append(" → dwa najniższe na maksimum").toString();
        };
        a.cofnij = () -> { try { eq[0].setEnabled(false); eq[0].release(); } catch (Throwable ignored) { } eq[0] = null; return "korektor Androida wyłączony"; };
        l.add(a);
        zapasyDzwiek(c, l);
        ProbyNowe.dzwiek(c, l);
        return l;
    }

    // ================================================================== próby zapasowe i podgląd (od 21.12: „przewiduj i od razu dodawaj testy”)
    /**
     * Kierowca robi coś w fabrycznej aplikacji, a X5 co 0,4 s czyta podane odczyty i zapisuje każdą zmianę – gdy własne
     * polecenie X5 nie działa, widać, co robi radio. Kończy się po powrocie do X5 albo po sek.
     */
    static String podgladaj(Glowna g, Runnable otworz, int sek, Map<String, java.util.concurrent.Callable<String>> odczyty) throws Exception {
        Map<String, String> ust = Badanie.ustawienia(g), ost = new HashMap<>();
        for (Map.Entry<String, java.util.concurrent.Callable<String>> e : odczyty.entrySet()) ost.put(e.getKey(), e.getValue().call());
        List<String> zmiany = new ArrayList<>();
        H.post(() -> { try { otworz.run(); } catch (Throwable t) { log("  nie udało się otworzyć: " + t); } });
        long t0 = System.currentTimeMillis();
        boolean wyszedl = false;
        while (System.currentTimeMillis() - t0 < sek * 1000L) {
            Thread.sleep(400);
            if (!g.naWierzchu()) wyszedl = true;
            else if (wyszedl || System.currentTimeMillis() - t0 > 8000) break;
            for (Map.Entry<String, java.util.concurrent.Callable<String>> e : odczyty.entrySet()) {
                String v = e.getValue().call(), o = ost.get(e.getKey());
                if (v.equals(o)) continue;
                ost.put(e.getKey(), v);
                String z = e.getKey() + ": " + o + " → " + v;
                log("  » " + czas() + "  " + z);
                if (zmiany.size() < 200) zmiany.add(z);
            }
        }
        H.post(g::wrocNaWierzch);
        if (!wyszedl) throw new Pomin("aplikacja się nie otworzyła");
        for (String z : Badanie.roznice(ust, Badanie.ustawienia(g))) { log("  ustawienie: " + bez(z)); zmiany.add(bez(z)); }
        return zmiany.isEmpty() ? "X5 nie zobaczył żadnej zmiany" : "X5 zobaczył zmian: " + zmiany.size() + "\n" + String.join("\n", zmiany.subList(0, Math.min(4, zmiany.size())));
    }

    private static void zapasyFm(Context c, List<Proba> l, int[] st) {
        final Proba strojenie = l.get(0), gora = l.get(1), dol = l.get(2);

        Proba n = new Proba("Następna stacja – inna droga", "X5 przełączy na następną stację przez odtwarzacz radia, potrzyma 5 s i wróci.", 5)
                .pyt("FM – następna przez odtwarzacz", "Radio przeskoczyło na inną stację i wróciło?", "Tak", "Tylko przeskoczyło", "Nic")
                .zapas("szukanie albo strojenie nie zadziałało", o -> zawiodla(gora, o) || zawiodla(dol, o) || zawiodla(strojenie, o));
        n.zrob = () -> {
            if (!(c instanceof Glowna)) throw new Pomin("brak odtwarzacza");
            Integer f0 = czestotliwosc();
            if (f0 == null) throw new Pomin("radio nie podaje częstotliwości");
            st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
            n.zmiana = true;
            String w = ((Glowna) c).odt.nastepnyPrzez(Odtwarzacz.P_FM);
            Integer f1 = czekajNa(null, f0, 6000);
            return w + ": było " + mhz(f0, st[2]) + ", jest " + (f1 == null ? "?" : mhz(f1, st[2])) + (f0.equals(f1) ? " – NIE UDAŁO SIĘ" : "");
        };
        n.cofnij = () -> {
            android.media.session.MediaController m = ((Glowna) c).odt.kontrolerDla(Odtwarzacz.P_FM);
            if (m != null) m.getTransportControls().skipToPrevious();
            Integer f = czekajNa(st[0], null, 6000);
            return f != null && f == st[0] ? "wróciło na " + mhz(f, st[2]) : wroc(st);
        };
        l.add(n);

        Proba u = new Proba("Ulubione X5 i siła sygnału", "X5 przejdzie po kilku stacjach z własnej listy i po pustych miejscach (ok. 20 s, będzie szumieć), potem wróci. Własne ulubione nie potrzebują listy radia.", 1)
                .pyt("FM – ulubione X5", "Słychać było kilka różnych stacji po kolei?", "Tak", "Nie");
        u.zrob = () -> {
            Integer f0 = czestotliwosc();
            if (f0 == null) throw new Pomin("radio nie podaje częstotliwości");
            st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
            boolean k = kolejnosc == null || kolejnosc;
            zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", k ? st[1] : f0, k ? f0 : st[1]));
            u.zmiana = true;
            StringBuilder s = new StringBuilder();
            int ok = 0;
            for (double m : new double[] { 89.3, 87.6, 95.6, 94.5, 107.0, 107.9 }) {
                long t0 = System.currentTimeMillis();
                String w = nastaw(st[1], (int) Math.round(m * st[2]));
                long t = System.currentTimeMillis() - t0;
                Thread.sleep(1500);
                List<String> stany = new ArrayList<>();
                for (int i = 0; i <= 31; i++) { Odp o = wolaj(U_RADIO, RADIO, "getState", i); if (o.ok) stany.add(i + "=" + o.tekst); }
                log("  " + m + " MHz: " + w + " po " + t + " ms, nazwa „" + stacja() + "”, stany " + stany);
                if (w.startsWith("ok")) ok++;
                else if (ok == 0) return s + "NIE UDAŁO SIĘ nastawić " + m + " (" + w + ")";
                s.append(m).append(" ").append(t).append(" ms; ");
            }
            return "nastawione " + ok + " z 6: " + s;
        };
        u.cofnij = () -> wroc(st);
        l.add(u);

        l.add(korektorAndroida("Korektor Androida na radiu FM", "FM – korektor Androida", c));
        odbior(c, l);

        if (c instanceof Glowna) {
            final Glowna g = (Glowna) c;
            Proba p = new Proba("Podgląd fabrycznego radia", "X5 otworzy radio i będzie patrzył. Zrób po kolei: szukaj następnej stacji, stuknij 3 różne ulubione, na ostatniej przytrzymaj tę samą ulubioną (zapis). Wróć „domkiem” – albo X5 wróci po 90 s.", 0)
                    .pyt("FM – podgląd", "Udało się zrobić wszystko po kolei?", "Tak", "Bez zapisu", "Nie");
            p.zrob = () -> {
                Map<String, java.util.concurrent.Callable<String>> o = new LinkedHashMap<>();
                o.put("częstotliwość", () -> String.valueOf(freq()));
                o.put("stacja", Sterowanie::stacja);
                for (int i = 0; i <= 31; i++) { final int k = i; o.put("stan " + k, () -> wolaj(U_RADIO, RADIO, "getState", k).tekst); }
                String w = podgladaj(g, () -> g.uruchomCicho(Odtwarzacz.P_FM), 90, o);
                Integer f = freq();
                int[] ul = f == null ? null : ulubione(skala(f));
                return w + "\nlista ulubionych z radia: " + (ul == null ? "brak" : Arrays.toString(ul));
            };
            l.add(p);
        }
    }

    // ------------------------------------------------------------------ odbiór FM (od 1.14.1): antena, sygnał, przeskakiwanie
    /** Stacje w Lublinie (wykazy z 22.12.2026) – do rozpoznania w przeglądzie pasma. */
    static final double[] LUBLIN = { 87.9, 89.3, 89.9, 90.8, 91.8, 92.9, 93.8, 95.6, 97.0, 98.2, 99.0, 101.1, 102.2, 103.6, 104.2, 106.1, 107.0, 107.6 };

    static int[] stany() {
        int[] w = new int[32];
        for (int i = 0; i < 32; i++) { Integer v = wolaj(U_RADIO, RADIO, "getState", i).liczba(); w[i] = v == null ? Integer.MIN_VALUE : v; }
        return w;
    }

    private static String opisStanow(int[] s) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length; i++) if (s[i] != Integer.MIN_VALUE && s[i] != 0) b.append(b.length() > 0 ? " " : "").append(i).append('=').append(s[i]);
        return b.length() == 0 ? "same zera" : b.toString();
    }

    private static String roznicaStanow(int[] a, int[] b) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) s.append(s.length() > 0 ? ", " : "").append(i).append(": ").append(a[i]).append(" → ").append(b[i]);
        return s.length() == 0 ? "bez zmian" : s.toString();
    }

    /** Strojenie bez czekania na potwierdzenie (przegląd pasma). */
    private static void szybko(int pasmo, int f) {
        if (pasmoStrojenia != null) pasmo = pasmoStrojenia;
        boolean k = kolejnosc == null || kolejnosc;
        wolaj(U_RADIO, RADIO, "playRadio", k ? pasmo : f, k ? f : pasmo);
    }

    private static void zapiszPowrot(Context c, int[] st) throws Pomin {
        Integer f0 = czestotliwosc();
        if (f0 == null) throw new Pomin("radio nie podaje częstotliwości – czy gra radio FM?");
        st[0] = f0; st[1] = pasmo(); st[2] = skala(f0);
        boolean k = kolejnosc == null || kolejnosc;
        zapamietaj(c, usl(U_RADIO, RADIO, "playRadio", k ? st[1] : f0, k ? f0 : st[1]));
    }

    /** Numer stanu, który w przeglądzie zmieniał się najbardziej – najpewniej siła sygnału; -1, gdy żaden. */
    static int stanSygnalu(List<int[]> przeglad) {
        int naj = -1, ile = 3;
        for (int i = 0; i < 32; i++) {
            Set<Integer> r = new HashSet<>();
            for (int[] p : przeglad) if (p[i] != Integer.MIN_VALUE && p[i] >= -130 && p[i] <= 255) r.add(p[i]);
            if (r.size() > ile) { ile = r.size(); naj = i; }
        }
        return naj;
    }

    private static void odbior(Context c, List<Proba> l) {
        final int[] st = new int[3];

        Proba a = new Proba("Zasilanie anteny", "X5 włączy radio na słabszą stację (Eska 103,6), a potem na 8 s przełączy zasilanie anteny. Dźwięk może na chwilę zniknąć – to normalne.", 8)
                .pyt("Odbiór – zasilanie anteny", "Co się stało po przełączeniu?", "Lepiej", "Gorzej", "Bez zmian", "Zniknął dźwięk");
        final Boolean[] ant = new Boolean[1];
        a.zrob = () -> {
            ant[0] = sprzet("isRadioANT").tak();
            if (ant[0] == null) throw new Pomin("radio nie podaje, czy zasila antenę");
            zapiszPowrot(c, st);
            zapamietaj(c, usl(U_SPRZET, SPRZET, "setRadioANT", ant[0]));
            a.zmiana = true;
            nastaw(st[1], (int) Math.round(103.6 * st[2]));
            Thread.sleep(4000);
            int[] przed = stany();
            Odp o = sprzet("setRadioANT", !ant[0]);
            Thread.sleep(2500);
            return "zasilanie anteny było " + (ant[0] ? "WŁĄCZONE" : "WYŁĄCZONE") + ", teraz " + (ant[0] ? "wyłączam" : "włączam") + ": " + o + ", radio podaje " + sprzet("isRadioANT") + "\nstany: " + roznicaStanow(przed, stany());
        };
        a.cofnij = () -> { sprzet("setRadioANT", ant[0]); return "zasilanie anteny z powrotem: " + sprzet("isRadioANT") + "; " + wroc(st); };
        l.add(a);

        String[][] moje = { { "RMF FM", "89.3" }, { "Radio ZET", "107.0" }, { "ESKA", "103.6" }, { "Radio Freee", "89.9" } };
        for (String[] m : moje) {
            Proba p = new Proba("Odbiór: " + m[0] + " " + m[1].replace('.', ','), "X5 nastawi tę stację na 10 s i zmierzy odbiór. Posłuchaj, czy gra czysto.", 1)
                    .pyt("Odbiór – " + m[0], "Jak grała?", "Czysto", "Trochę szumi", "Trzeszczy", "Nie słychać", "To inna stacja");
            p.zrob = () -> {
                zapiszPowrot(c, st);
                p.zmiana = true;
                int cel = (int) Math.round(Double.parseDouble(m[1]) * st[2]);
                String w = nastaw(st[1], cel);
                int skoki = 0;
                for (int i = 0; i < 9; i++) {
                    Thread.sleep(1000);
                    Integer f = freq();
                    if (f != null && f != cel) { skoki++; log("  SKOK na " + mhz(f, st[2])); }
                    log("  " + (i + 1) + " s: " + opisStanow(stany()));
                }
                return w + ", nazwa: " + stacja() + ", przeskoków: " + skoki;
            };
            p.cofnij = () -> wroc(st);
            l.add(p);
        }

        Proba s = new Proba("Przegląd całego pasma", "X5 przejdzie po kolei od 87,5 do 108 MHz i zapisze siłę sygnału (ok. 3 min, będzie szumieć – ścisz). Tak powstanie lista „Wszystkie stacje”.", 1);
        s.zrob = () -> {
            zapiszPowrot(c, st);
            s.zmiana = true;
            List<int[]> stany = new ArrayList<>();
            List<Integer> cz = new ArrayList<>();
            log("  PRZEGLĄD co 0,1 MHz:");
            for (int d = 875; d <= 1080; d++) {
                int f = Math.round(d * (st[2] / 10f));
                szybko(st[1], f);
                Thread.sleep(300);
                Integer jest = freq();
                int[] x = stany();
                stany.add(x); cz.add(jest);
                log("  " + d / 10 + "," + d % 10 + (jest != null && jest == f ? "" : " (radio: " + jest + ")") + "  " + opisStanow(x));
                if (d == 885) { int dobre = 0; for (int i = 0; i < cz.size(); i++) if (cz.get(i) != null && cz.get(i) == Math.round((875 + i) * (st[2] / 10f))) dobre++; if (dobre == 0) throw new Pomin("radio nie przyjmuje strojenia"); }
            }
            int nr = stanSygnalu(stany);
            log("  STACJE (po 5 s na nazwę):");
            StringBuilder n = new StringBuilder();
            for (double x : LUBLIN) {
                int f = (int) Math.round(x * st[2]);
                szybko(st[1], f);
                Set<String> nazwy = new java.util.LinkedHashSet<>();
                for (int i = 0; i < 10; i++) { Thread.sleep(500); Bundle b = fm; if (i > 2 && b != null) nazwy.add(String.valueOf(b.get("Media_PsName")).trim()); }
                log("  " + x + ": " + nazwy + "  " + opisStanow(stany()));
                nazwy.remove(""); nazwy.remove("null");
                if (!nazwy.isEmpty()) n.append(n.length() > 0 ? ", " : "").append(nazwy.iterator().next());
            }
            return "zmierzone 206 miejsc; " + (nr < 0 ? "żaden odczyt nie wygląda na siłę sygnału" : "siła sygnału to najpewniej odczyt nr " + nr) + "\nnazwy: " + (n.length() == 0 ? "brak" : n);
        };
        s.cofnij = () -> wroc(st);
        l.add(s);

        final Proba af = przelacznikRadia(c, "Skakanie po częstotliwościach", "Radio samo szuka innej częstotliwości, gdy stacja słabnie (skrót AF). X5 przełączy to na 6 s i wróci.", "AF", "(?i)(.*_)?AF(_.*)?");
        l.add(af);
        Proba r = new Proba("Skakanie – inna droga", "X5 wyłączy na 6 s odczyt RDS (nazwy stacji i skakanie), potem włączy.", 6)
                .pyt("Odbiór – bez RDS", "Radio grało dalej tę samą stację?", "Tak", "Nie").zapas("w radiu nie ma osobnego przełącznika skakania", o -> !af.udana());
        final Boolean[] rds = new Boolean[1];
        r.zrob = () -> {
            rds[0] = radio("isRdsEnabled").tak();
            if (rds[0] == null) throw new Pomin("radio nie podaje, czy RDS działa");
            zapamietaj(c, usl(U_RADIO, RADIO, "setRdsEnabled", rds[0]));
            int[] przed = stany();
            r.zmiana = true;
            radio("setRdsEnabled", !rds[0]);
            Thread.sleep(500);
            return "RDS " + (rds[0] ? "działał" : "był wyłączony") + ", teraz " + radio("isRdsEnabled") + "; stany: " + roznicaStanow(przed, stany());
        };
        r.cofnij = () -> { radio("setRdsEnabled", rds[0]); return "RDS z powrotem: " + radio("isRdsEnabled"); };
        l.add(r);
        final Proba mono = przelacznikRadia(c, "Mono zamiast stereo", "Mono zwykle mniej szumi na słabej stacji. X5 przełączy na 6 s i wróci. Słuchaj szumu.", "mono", "(?i)(.*_)?(MONO|STEREO|ST)(_.*)?");
        l.add(mono);
        final Proba loc = przelacznikRadia(c, "Tylko mocne stacje", "Szukanie zatrzymuje się tylko na mocnych stacjach (skrót LOC). X5 przełączy na 6 s i wróci.", "tylko mocne", "(?i)(.*_)?(LOC|LOCAL|DX|LOC_?DX)(_.*)?");
        l.add(loc);

        Proba q = new Proba("Czułość szukania", "X5 trzy razy zmieni czułość i za każdym razem poszuka 4 stacji (ok. 1 min), potem wróci.", 1);
        final Integer[] cz0 = new Integer[1];
        q.zrob = () -> {
            cz0[0] = radio("getFMSeekSensitivity").liczba();
            if (cz0[0] == null) throw new Pomin("radio nie podaje czułości");
            Map.Entry<String, Integer> k = stala("\\.radio\\.", "(?i).*SEEK.*(UP|NEXT|FORWARD|INC|ADD).*|(?i).*(NEXT|UP)_?SEEK.*");
            zapiszPowrot(c, st);
            zapamietaj(c, usl(U_RADIO, RADIO, "setFMSeekSensitivity", cz0[0]));
            q.zmiana = true;
            StringBuilder w = new StringBuilder();
            for (int v : new int[] { cz0[0], cz0[0] + 1, Math.max(0, cz0[0] - 1) }) {
                radio("setFMSeekSensitivity", v);
                Integer jest = radio("getFMSeekSensitivity").liczba();
                w.append("czułość ").append(v).append(jest != null && jest == v ? "" : " (radio nie przyjęło)").append(": ");
                nastaw(st[1], Math.round(875 * (st[2] / 10f)));
                for (int i = 0; i < 4; i++) {
                    Integer f = freq();
                    if (k != null) radio("radioCmd", k.getValue());
                    else if (c instanceof Glowna) ((Glowna) c).odt.nastepnyPrzez(Odtwarzacz.P_FM);
                    else break;
                    Thread.sleep(400);
                    Integer n = czekajNa(null, f, 6000), po;
                    for (int j = 0; j < 12 && n != null; j++) { Thread.sleep(400); po = freq(); if (n.equals(po)) break; n = po; }   // aż przestanie szukać
                    w.append(n == null ? "?" : mhz(n, st[2])).append(' ');
                }
                w.append('\n');
            }
            return w.toString().trim();
        };
        q.cofnij = () -> { radio("stopSeek"); radio("setFMSeekSensitivity", cz0[0]); return "czułość z powrotem: " + radio("getFMSeekSensitivity") + "; " + wroc(st); };
        l.add(q);

        if (c instanceof Glowna) {
            final Glowna g = (Glowna) c;
            Proba p = new Proba("Podgląd przycisków w fabrycznym radiu", "X5 otworzy radio i będzie patrzył. Stuknij po kolei każdy przycisk ze skrótem (AF, TA, LOC, ST, PTY…) – dwa razy, żeby wrócił. Potem „domek”.", 0)
                    .pyt("Odbiór – podgląd skrótów", "Jakie skróty tam były?", "AF, TA i inne", "Tylko kilka", "Nie było żadnych")
                    .zapas("X5 nie znalazł w radiu któregoś przełącznika", o -> !af.udana() || !mono.udana() || !loc.udana());
            p.zrob = () -> {
                Map<String, java.util.concurrent.Callable<String>> o = new LinkedHashMap<>();
                for (int i = 0; i <= 31; i++) { final int k = i; o.put("stan " + k, () -> wolaj(U_RADIO, RADIO, "getState", k).tekst); }
                o.put("RDS", () -> wolaj(U_RADIO, RADIO, "isRdsEnabled").tekst);
                return podgladaj(g, () -> g.uruchomCicho(Odtwarzacz.P_FM), 90, o);
            };
            l.add(p);
        }

        Proba j = new Proba("Jazda próbna", "X5 włączy słabszą stację (Eska 103,6). Stuknij „Zrób” i dopiero potem rusz. Jedź 5–10 minut i NIE dotykaj ekranu. X5 zapisze, kiedy radio gubi stację i przeskakuje. Zatrzymaj się i stuknij „Zakończ”.", 0)
                .pyt("Odbiór – jazda", "Radio samo zmieniło stację w czasie jazdy?", "Tak", "Nie", "Tylko trzeszczało");
        j.mozeStop = true;
        j.zrob = () -> {
            zapiszPowrot(c, st);
            j.zmiana = true;
            String w = nastaw(st[1], (int) Math.round(103.6 * st[2]));
            int sk = st[2], skoki = 0, s0 = 0;
            Integer ost = freq();
            int[] x0 = stany();
            for (; s0 < 20 * 60 && !j.stop; s0++) {
                Thread.sleep(1000);
                Integer f = freq();
                int[] x = stany();
                if (f != null && !f.equals(ost)) { skoki++; log("  " + czas() + "  SKOK " + mhz(ost, sk) + " → " + mhz(f, sk) + "  „" + stacja() + "”, stany przed: " + opisStanow(x0)); ost = f; }
                if (!Arrays.equals(x, x0)) log("  " + czas() + "  " + roznicaStanow(x0, x));
                x0 = x;
            }
            return "strojenie: " + w + "; zapisane " + s0 / 60 + " min " + s0 % 60 + " s, przeskoków: " + skoki;
        };
        j.cofnij = () -> wroc(st);
        l.add(j);
    }

    /**
     * Przełącznik radia (AF, mono, LOC): numer TYLKO ze stałej w kodzie radia – nic nie zgadujemy, bo nieznane polecenie
     * mogłoby np. nadpisać ulubione. Stała polecenia → radioCmd (drugi raz = powrót), stała stanu → setState z powrotem.
     */
    static Proba przelacznikRadia(Context c, String tytul, String opis, String krotko, String wzor) {
        Proba p = new Proba(tytul, opis, 6).pyt("Odbiór – " + krotko, "Jak grało po przełączeniu?", "Lepiej", "Gorzej", "Bez różnicy");
        final Runnable[] powrot = new Runnable[1];
        final int[][] przed = new int[1][];
        p.zrob = () -> {
            Map.Entry<String, Integer> cmd = null, stan = null;
            synchronized (STALE) {
                for (Map.Entry<String, Map<String, Object>> e : STALE.entrySet()) {
                    if (!e.getKey().matches("(?i).*radio.*")) continue;
                    for (Map.Entry<String, Object> f : e.getValue().entrySet()) {
                        String n = f.getKey();
                        if (!(f.getValue() instanceof Integer) || !n.matches(wzor) || n.matches("(?i).*(STORE|SAVE|SCAN|AUTO|SEEK|AREA|FREQ|BAND).*")) continue;
                        Map.Entry<String, Integer> x = new java.util.AbstractMap.SimpleEntry<>(n, (Integer) f.getValue());
                        log("  stała: " + e.getKey() + "." + n + " = " + f.getValue());
                        if (n.matches("(?i).*(CMD|COMMAND|KEY).*")) { if (cmd == null) cmd = x; }
                        else if (n.matches("(?i).*(STATE|STATUS).*") && x.getValue() >= 0 && x.getValue() < 64) { if (stan == null) stan = x; }
                    }
                }
            }
            if (cmd == null && stan == null) throw new Pomin("w kodzie radia nie ma takiego przełącznika pod czytelną nazwą");
            przed[0] = stany();
            if (stan != null) {
                Integer v = radio("getState", stan.getValue()).liczba();
                if (v != null && (v == 0 || v == 1)) {
                    final int nr = stan.getValue(), v0 = v;
                    zapamietaj(c, usl(U_RADIO, RADIO, "setState", nr, v0));
                    p.zmiana = true;
                    powrot[0] = () -> radio("setState", nr, v0);
                    radio("setState", nr, 1 - v0);
                    Thread.sleep(500);
                    Integer t = radio("getState", nr).liczba();
                    if (t != null && t == 1 - v0) return stan.getKey() + ": " + v0 + " → " + t;
                    powrot[0].run();
                    if (cmd == null) return stan.getKey() + ": NIE UDAŁO SIĘ, radio zostaje przy " + t;
                }
            }
            if (cmd == null) throw new Pomin("przełącznik jest, ale radio nie podaje jego stanu");
            final int k = cmd.getValue();
            p.zmiana = true;
            radio("radioCmd", k);
            Thread.sleep(700);
            int[] po = stany();
            boolean zmienil = !Arrays.equals(przed[0], po);
            powrot[0] = () -> { if (zmienil) radio("radioCmd", k); };
            return cmd.getKey() + ": stany " + roznicaStanow(przed[0], po) + (zmienil ? "" : " – NIE UDAŁO SIĘ");
        };
        p.cofnij = () -> { if (powrot[0] != null) powrot[0].run(); Thread.sleep(500); return "z powrotem: " + roznicaStanow(przed[0], stany()); };
        return p;
    }

    private static Proba korektorAndroida(String tytul, String klucz, Context c) {
        final android.media.audiofx.Equalizer[] eq = new android.media.audiofx.Equalizer[1];
        Proba a = new Proba(tytul, "X5 włączy na 5 s korektor Androida z mocnym basem na tym, co teraz gra, potem go wyłączy.", 5).pyt(klucz, "Słychać było więcej basu?", "Tak", "Nie", "Nie wiem");
        a.zrob = () -> {
            eq[0] = new android.media.audiofx.Equalizer(1000, 0);
            a.zmiana = true;
            short max = eq[0].getBandLevelRange()[1];
            for (short i = 0; i < Math.min(2, eq[0].getNumberOfBands()); i++) eq[0].setBandLevel(i, max);
            eq[0].setEnabled(true);
            return "dwa najniższe pasma na maksimum (" + max + " mB)";
        };
        a.cofnij = () -> { try { eq[0].setEnabled(false); eq[0].release(); } catch (Throwable ignored) { } return "korektor Androida wyłączony"; };
        return a;
    }

    /** Zwykłe pokrętło korektora: odczyt, +/−6, powrót. */
    private static Proba pokretlo(Context c, String tytul, String nazwa) {
        final int[] v = new int[1];
        Proba p = new Proba(tytul, "X5 mocno zmieni „" + tytul.toLowerCase(Locale.ROOT) + "” na 5 s, potem wróci.", 5).pyt("Dźwięk – " + tytul.toLowerCase(Locale.ROOT), "Słychać było zmianę?", "Tak", "Nie", "Nie wiem");
        p.zrob = () -> {
            Integer b0 = audio("get" + nazwa).liczba();
            if (b0 == null) throw new Pomin("korektor nie podaje wartości");
            int[] z = audio("get" + nazwa + "Range").zakres();
            int cel = z == null ? b0 + 6 : b0 + 6 <= z[1] ? b0 + 6 : Math.max(z[0], b0 - 6);
            v[0] = b0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "set" + nazwa, b0));
            p.zmiana = true;
            audio("set" + nazwa, cel);
            Odp po = audio("get" + nazwa);
            return b0 + " → " + cel + ", teraz " + po + (String.valueOf(cel).equals(po.tekst) ? "" : " – NIE UDAŁO SIĘ");
        };
        p.cofnij = () -> { audio("set" + nazwa, v[0]); return "z powrotem → " + audio("get" + nazwa); };
        return p;
    }

    private static void zapasyDzwiek(Context c, List<Proba> l) {
        final Proba glosnosc = l.get(4), android = l.get(5);
        l.add(pokretlo(c, "Soprany", "Treble"));
        l.add(pokretlo(c, "Środek", "Middle"));

        final int[] v = new int[2];
        Proba f = new Proba("Balans na tył", "X5 przesunie dźwięk na tył auta na 5 s, potem wróci.", 5).pyt("Dźwięk – przód/tył", "Dokąd przeszedł dźwięk?", "Na tył", "Na przód", "Na bok", "Nic");
        f.zrob = () -> {
            int[] p = audio("getBalancePos").tablica(), r = audio("getBalanceRectWidthHeight").tablica();
            if (p == null || p.length < 2) throw new Pomin("korektor nie podaje balansu");
            v[0] = p[0]; v[1] = p[1];
            int wys = r != null && r.length >= 2 ? r[1] : 20, y = Math.min(Math.max(wys, p[1]), p[1] + Math.max(2, wys / 3));
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBalance", p[0], p[1]));
            f.zmiana = true;
            audio("setBalance", p[0], y);
            return Arrays.toString(p) + " → (" + p[0] + ", " + y + "), teraz " + audio("getBalancePos");
        };
        f.cofnij = () -> { audio("setBalance", v[0], v[1]); return "z powrotem → " + audio("getBalancePos"); };
        l.add(f);

        final int[][] w0 = new int[1][];
        Proba s = new Proba("Gotowy styl korektora", "X5 przełączy na 5 s na inny gotowy styl (np. rock) z jego własnymi wartościami, potem wróci na Twój.", 5).pyt("Dźwięk – styl korektora", "Słychać było zmianę?", "Tak", "Nie", "Nie wiem");
        s.zrob = () -> {
            Integer s0 = audio("getCurrentEqStyle").liczba();
            int[] style = audio("getEqStyles").tablica();
            if (s0 == null || style == null) throw new Pomin("korektor nie podaje stylów");
            w0[0] = audio("getEqValues", s0).tablica();
            if (w0[0] == null) throw new Pomin("korektor nie podaje wartości pasm");
            for (int x : style) {
                int[] wx = x == s0 ? null : audio("getEqValues", x).tablica();
                if (wx == null || Arrays.equals(wx, w0[0])) continue;
                v[0] = s0;
                zapamietaj(c, usl(U_AUDIO, AUDIO, "setEqValues", s0, w0[0]));
                s.zmiana = true;
                audio("setEqValues", x, wx);
                Odp po = audio("getCurrentEqStyle");
                return "styl " + s0 + " → " + x + " " + Arrays.toString(wx) + ", teraz " + po + (String.valueOf(x).equals(po.tekst) ? "" : " – NIE UDAŁO SIĘ");
            }
            throw new Pomin("nie ma innego stylu");
        };
        s.cofnij = () -> { audio("setEqValues", v[0], w0[0]); return "z powrotem → styl " + audio("getCurrentEqStyle"); };
        l.add(s);

        final AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        Proba g = new Proba("Głośność – inna droga", "X5 podgłośni sposobem Androida na 4 s, potem wróci.", 4).pyt("Dźwięk – głośność Androida", "Było głośniej?", "Tak", "Nie")
                .zapas("głośność radia nie zadziałała", o -> zawiodla(glosnosc, o));
        g.zrob = () -> {
            v[0] = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            JSONObject j = new JSONObject(); j.put("g", AudioManager.STREAM_MUSIC); j.put("v", v[0]); zapamietaj(c, j);
            g.zmiana = true;
            am.setStreamVolume(AudioManager.STREAM_MUSIC, Math.min(am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), v[0] + 2), 0);
            return v[0] + " → " + am.getStreamVolume(AudioManager.STREAM_MUSIC) + " z " + am.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        };
        g.cofnij = () -> { am.setStreamVolume(AudioManager.STREAM_MUSIC, v[0], 0); return "z powrotem " + am.getStreamVolume(AudioManager.STREAM_MUSIC); };
        l.add(g);

        final android.media.audiofx.AudioEffect[] ef = new android.media.audiofx.AudioEffect[1];
        Proba b = new Proba("Bas – inna droga", "X5 włączy na 5 s „Bass Boost” Androida, potem go wyłączy.", 5).pyt("Dźwięk – Bass Boost", "Słychać było więcej basu?", "Tak", "Nie", "Nie wiem")
                .zapas("korektor Androida nie zadziałał", o -> zawiodla(android, o));
        b.zrob = () -> {
            android.media.audiofx.BassBoost x = new android.media.audiofx.BassBoost(1000, 0);
            ef[0] = x; b.zmiana = true;
            x.setStrength((short) 1000); x.setEnabled(true);
            return "Bass Boost na maksimum, siła " + x.getRoundedStrength();
        };
        b.cofnij = () -> { ef[0].setEnabled(false); ef[0].release(); return "Bass Boost wyłączony"; };
        l.add(b);

        if (c instanceof Glowna) {
            final Glowna gl = (Glowna) c;
            Proba p = new Proba("Podgląd fabrycznego korektora", "X5 otworzy korektor i będzie patrzył. Zmień po kolei: styl, jeden suwak, balans, loudness – i ustaw z powrotem. Wróć „domkiem” – albo X5 wróci po 90 s.", 0)
                    .pyt("Dźwięk – podgląd", "Udało się wszystko pozmieniać i ustawić z powrotem?", "Tak", "Nie wszystko");
            p.zrob = () -> {
                Map<String, java.util.concurrent.Callable<String>> o = new LinkedHashMap<>();
                for (String x : new String[] { "getCurrentEqStyle", "getBass", "getMiddle", "getTreble", "getBalancePos", "isLoudnessOn", "getLoudness", "isSubwooferEnabled", "getSubwooferLevel", "getSpeedCompLevel", "getNaviAudioRate", "getMasterVolume" })
                    o.put(x.replaceFirst("^get", ""), () -> wolaj(U_AUDIO, AUDIO, x).tekst);
                o.put("pasma", () -> { Integer q = wolaj(U_AUDIO, AUDIO, "getCurrentEqStyle").liczba(); return q == null ? "?" : wolaj(U_AUDIO, AUDIO, "getEqValues", q).tekst; });
                return podgladaj(gl, gl::korektor, 90, o);
            };
            l.add(p);
        }
    }

    /** Ekran: jasność samego okna X5 – nie potrzebuje żadnej zgody. */
    static Proba probaJasnoscOkna(Glowna g) {
        Proba p = new Proba("Przyciemnienie samego X5", "X5 przyciemni tylko swój ekran na 3 s – bez zmiany ustawień radia.", 3).pyt("Ekran – jasność okna X5", "Ekran przyciemniał i wrócił?", "Tak", "Nic");
        p.zrob = () -> { p.zmiana = true; H.post(() -> jasnoscOkna(g, 0.05f)); return "jasność okna X5 5%"; };
        p.cofnij = () -> { H.post(() -> jasnoscOkna(g, -1f)); return "jasność okna z powrotem"; };
        return p;
    }

    private static void jasnoscOkna(Glowna g, float j) { android.view.WindowManager.LayoutParams a = g.getWindow().getAttributes(); a.screenBrightness = j; g.getWindow().setAttributes(a); }

    /** iPhone nie wygrał sam: X5 próbuje kolejnych dróg i zapamiętuje pierwszą, po której iPhone gra dalej. */
    static String iphoneInneDrogi(Glowna g) throws InterruptedException {
        StringBuilder s = new StringBuilder();
        for (int nr = 1; nr < IphonePierwszy.DROGI.length; nr++) {
            final int k = nr;
            log("  " + czas() + "  iPhone – droga " + k + ": " + IphonePierwszy.DROGI[k]);
            H.post(() -> IphonePierwszy.droga(g, g.odt.kontrolerDla(Odtwarzacz.P_BT), k));
            Thread.sleep(5000);
            boolean gra = g.odt.graPakiet(Odtwarzacz.P_BT);
            s.append(IphonePierwszy.DROGI[k]).append(": ").append(gra ? "GRA ✓" : "nie").append('\n');
            log("  → " + (gra ? "iPhone gra" : "nie gra") + ", fokus " + wolaj(U_AUDIO, AUDIO, "getTopAudioFocusPkg"));
            if (k == 3) H.post(g::wrocNaWierzch);
            if (gra) { Motyw.prefs(g).edit().putInt(IphonePierwszy.P_DROGA, k).apply(); break; }
        }
        return s.toString().trim();
    }

    /** Żadne nagranie nie było wyraźne: te same nagrania przy innym rodzaju mikrofonu radia (potem powrót). */
    static void mikroInnyRodzaj(Context c) {
        Integer t0 = sprzet("getMicType").liczba();
        if (t0 == null) { log("  radio nie podaje rodzaju mikrofonu – nie ma do czego wracać, więc nie zmieniam"); return; }
        java.util.TreeSet<Integer> rodzaje = new java.util.TreeSet<>();
        synchronized (STALE) {
            for (Map<String, Object> m : STALE.values()) for (Map.Entry<String, Object> e : m.entrySet())
                if (e.getValue() instanceof Integer && e.getKey().matches("(?i).*MIC_?(TYPE|IN|OUT|EXT|INT).*") && (Integer) e.getValue() >= 0 && (Integer) e.getValue() <= 5) rodzaje.add((Integer) e.getValue());
        }
        if (rodzaje.isEmpty()) { rodzaje.add(0); rodzaje.add(1); }
        rodzaje.remove(t0);
        List<Nagranie> l = new ArrayList<>();
        zapamietaj(c, usl(U_SPRZET, SPRZET, "setMicType", t0));
        mikroIle = rodzaje.size() * 4; mikroNr = 0;
        try {
            for (int t : rodzaje) {
                sprzet("setMicType", t);
                Thread.sleep(500);
                for (int z : new int[] { 1, 6, 7, 9 }) {
                    mikroNr++;
                    Nagranie n = ust(z, 16000, 1, null);
                    n.opis += " · rodzaj mikrofonu " + t;
                    nagraj(n);
                    log("  " + n.opis + " → " + (n.blad != null ? "BŁĄD " + n.blad : String.format(Locale.ROOT, "ocena %.1f, cisza %.0f, głos %.0f", n.ocena, n.cisza, n.glos)));
                    l.add(n);
                }
            }
        } catch (InterruptedException ignored) {
        } finally {
            sprzet("setMicType", t0);
            log("  rodzaj mikrofonu z powrotem: " + sprzet("getMicType"));
            zapomnij(c);
            poziom = 0;
        }
        synchronized (NAGRANIA) { NAGRANIA.clear(); NAGRANIA.addAll(l); }
    }

    /** Po rozmowie: czy numer jest w historii radia (ostatnia droga, gdy w czasie dzwonienia go nie było). */
    static void poRozmowie(Context c) {
        if (c.checkSelfPermission(Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) return;
        try (Cursor k = c.getContentResolver().query(android.provider.CallLog.Calls.CONTENT_URI, new String[] { "number", "date", "type" }, null, null, "date DESC")) {
            if (k != null && k.moveToFirst()) log("  HISTORIA: ostatnie połączenie sprzed " + (System.currentTimeMillis() - k.getLong(1)) / 1000 + " s, typ " + k.getInt(2) + ", numer " + (k.getString(0) == null ? "brak" : Telefon.koncowka(k.getString(0))));
            else log("  HISTORIA: pusta");
        } catch (Throwable t) { log("  HISTORIA: " + t.getClass().getSimpleName()); }
    }

    // ------------------------------------------------------------------ Ekran
    static Proba probaJasnosc(Context c) {
        final int[] v = new int[2];
        Proba p = new Proba("Przyciemnienie ekranu", "X5 przyciemni ekran na 3 s, potem wróci.", 3).pyt("Ekran – przyciemnienie", "Ekran przyciemniał i wrócił?", "Tak", "Tylko przyciemniał", "Nic");
        p.zrob = () -> {
            if (!Settings.System.canWrite(c)) throw new Pomin("brak zgody na zmianę ustawień");
            ContentResolver cr = c.getContentResolver();
            v[0] = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, 128);
            v[1] = Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            JSONObject a = new JSONObject(); a.put("s", Settings.System.SCREEN_BRIGHTNESS_MODE); a.put("v", v[1]); zapamietaj(c, a);
            JSONObject b = new JSONObject(); b.put("s", Settings.System.SCREEN_BRIGHTNESS); b.put("v", v[0]); zapamietaj(c, b);
            p.zmiana = true;
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, 0);
            int cel = Math.max(8, v[0] / 4);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, cel);
            return "jasność " + v[0] + " (tryb " + (v[1] == 1 ? "automatyczny" : "ręczny") + ") → " + cel + "; usługa ekranu: " + sprzet("getBrightness") + ", podświetlenie " + sprzet("getLcdBacklight");
        };
        p.cofnij = () -> {
            ContentResolver cr = c.getContentResolver();
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS, v[0]);
            Settings.System.putInt(cr, Settings.System.SCREEN_BRIGHTNESS_MODE, v[1]);
            return "jasność z powrotem " + Settings.System.getInt(cr, Settings.System.SCREEN_BRIGHTNESS, -1);
        };
        return p;
    }

    static String opisEkranu() {
        StringBuilder s = new StringBuilder();
        String[][] r = { { "Jasność", "getBrightness", "getBrightnessRange" }, { "Kontrast", "getContrast", "getContrastRange" }, { "Nasycenie", "getSaturation", "getSaturationRange" },
                { "Odcień", "getHue", "getHueRange" }, { "Temperatura barw", "getColorTemp", "getColorTempRange" }, { "Podświetlenie", "getLcdBacklight", "getLcdBacklightRange" } };
        for (String[] x : r) {
            Odp v = sprzet(x[1]);
            int[] z = sprzet(x[2]).zakres();
            s.append(x[0]).append(": ").append(v).append(z == null ? "" : "  (" + z[0] + "…" + z[1] + ")").append('\n');
        }
        s.append("Temperatura procesora: ").append(sprzet("getCpuTemperature"));
        return s.toString();
    }

    // ------------------------------------------------------------------ Otwarte aplikacje (Galeria)
    static boolean zamykanieRadiem(Context c) { return Motyw.prefs(c).getBoolean(P_KILL, false); }

    static String zamknijAplikacje(String pkg) { return wolajL(U_APL, APL, "killApp", pkg).tekst; }

    static List<Proba> probyAplikacje(Glowna g) {
        List<Proba> l = new ArrayList<>();
        for (int s = 0; s < 2; s++) {
            final boolean radiem = s == 1;
            Proba p = new Proba(radiem ? "Zamykanie poleceniem radia" : "Zamykanie sposobem Androida",
                    "X5 otworzy Galerię, po 4 s wróci tutaj i zamknie ją " + (radiem ? "poleceniem radia" : "sposobem Androida") + ". Patrzymy, ile pamięci się zwolni.", 0);
            if (radiem) p.pyt("Aplikacje – Galeria", "Galeria się otworzyła i X5 wrócił?", "Tak", "Nie");
            p.zrob = () -> {
                final String[] ktora = { GALERIA };
                long m0 = OtwarteAplikacje.pamiec(g)[0];
                final java.util.concurrent.atomic.AtomicBoolean ok = new java.util.concurrent.atomic.AtomicBoolean();
                H.post(() -> { for (String x : new String[] { GALERIA, "com.android.chrome", "com.google.android.apps.maps" }) if (g.uruchomCicho(x)) { ktora[0] = x; ok.set(true); break; } });
                Thread.sleep(4000);
                if (!ok.get()) throw new Pomin("żadna aplikacja do próby się nie otworzyła");
                long m1 = OtwarteAplikacje.pamiec(g)[0];
                H.post(g::wrocNaWierzch);
                Thread.sleep(1500);
                String w = radiem ? "radio killApp: " + zamknijAplikacje(ktora[0]) : OtwarteAplikacje.zamknijTeraz(g, ktora[0]);
                if (radiem) Motyw.prefs(g).edit().putBoolean(P_KILL, w.endsWith("true")).apply();
                Thread.sleep(2500);
                long m2 = OtwarteAplikacje.pamiec(g)[0];
                return "wolna pamięć: przed " + OtwarteAplikacje.gb(m0) + ", z otwartą Galerią " + OtwarteAplikacje.gb(m1) + ", po zamknięciu " + OtwarteAplikacje.gb(m2)
                        + " (" + ((m2 - m1) / 1048576) + " MB odzyskane); " + w + (radiem ? (w.endsWith("true") ? " → panel będzie używał polecenia radia" : " → panel zostaje przy sposobie Androida") : "");
            };
            l.add(p);
        }
        Proba w = new Proba("Zamykanie przez ekran Androida", "X5 otworzy ekran „Informacje o aplikacji” Galerii. Stuknij tam „Wymuś zatrzymanie” → „OK” i wróć „domkiem”.", 0)
                .pyt("Aplikacje – wymuś zatrzymanie", "Przycisk „Wymuś zatrzymanie” dał się stuknąć?", "Tak", "Był szary", "Nie było go")
                .zapas("polecenie radia nie zamyka aplikacji", o -> !zamykanieRadiem(g));
        w.zrob = () -> {
            long m0 = OtwarteAplikacje.pamiec(g)[0];
            String s = podgladaj(g, () -> { g.zewnetrzna = true; g.startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + GALERIA)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }, 45, new LinkedHashMap<>());
            boolean stop = (g.getPackageManager().getApplicationInfo(GALERIA, 0).flags & ApplicationInfo.FLAG_STOPPED) != 0;
            return "Galeria zatrzymana: " + (stop ? "tak" : "nie") + ", odzyskane " + (OtwarteAplikacje.pamiec(g)[0] - m0) / 1048576 + " MB" + (s.isEmpty() ? "" : "\n" + s);
        };
        l.add(w);
        return l;
    }

    // ------------------------------------------------------------------ telefon
    static Object hfp() { return hfp; }
    private static Object hfp;   // BluetoothHeadsetClient (ukryty w SDK – przez refleksję)

    static void przygotujTelefon(Context c) {
        try {
            BluetoothAdapter.getDefaultAdapter().getProfileProxy(c.getApplicationContext(), new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int p, BluetoothProfile prx) { hfp = prx; }
                @Override public void onServiceDisconnected(int p) { hfp = null; }
            }, Hfp.HEADSET_CLIENT);
        } catch (Throwable t) { log("  HFP: " + t.getClass().getSimpleName()); }
    }

    /** Kto dzwoni – ze wszystkich źródeł; do dziennika z końcówką numeru. */
    static String ktoDzwoni(Context c) {
        List<String> zrodla = new ArrayList<>();
        String nr = numer;
        if (nr != null) zrodla.add("komunikat");
        Object h = hfp;
        if (h != null) try {
            List<?> u = (List<?>) h.getClass().getMethod("getConnectedDevices").invoke(h);
            if (u != null) for (Object d : u) {
                List<?> pol = (List<?>) h.getClass().getMethod("getCurrentCalls", BluetoothDevice.class).invoke(h, d);
                if (pol != null) for (Object x : pol) {
                    String n = (String) x.getClass().getMethod("getNumber").invoke(x);
                    if (n != null && !n.isEmpty()) { if (nr == null) nr = n; zrodla.add("Bluetooth (HFP)"); }
                }
            }
        } catch (Throwable t) { zrodla.add("HFP: " + t.getClass().getSimpleName()); }
        String zPow = Sluchacz.ktoDzwoni();
        if (zPow != null) zrodla.add("powiadomienie radia");
        String okno = Klawisze.tekstOkna;
        if (!okno.isEmpty()) log("  okno rozmowy radia podaje tekst: " + bez(okno));
        if (nr == null && zPow != null) { log("  KTO DZWONI: z powiadomienia radia"); return zPow; }
        if (nr == null) { log("  KTO DZWONI: numeru brak (" + String.join(", ", zrodla) + ")"); return null; }
        String nazwa = null;
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
            try (Cursor k = c.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(nr)),
                    new String[] { ContactsContract.PhoneLookup.DISPLAY_NAME }, null, null, null)) {
                if (k != null && k.moveToFirst()) nazwa = k.getString(0);
            } catch (Throwable ignored) { }
        log("  KTO DZWONI: numer " + Telefon.koncowka(nr) + " (" + String.join(", ", zrodla) + ")" + (nazwa == null ? ", w kontaktach brak" : ", w kontaktach jest"));
        return nazwa != null ? nazwa : nr;
    }

    /** Wycisza mój mikrofon na 3 s (radio + Android) – w rozmowie. */
    static String wyciszMnie(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        Boolean r0 = audio("isMicMuted").tak();
        boolean a0 = am.isMicrophoneMute();
        try { JSONObject j = new JSONObject(); j.put("mik", a0); zapamietaj(c, j); } catch (Throwable ignored) { }
        if (r0 != null) zapamietaj(c, usl(U_AUDIO, AUDIO, "setMicMuted", r0));
        Integer v0 = audio("getMicVolume").liczba();
        if (v0 != null) zapamietaj(c, usl(U_AUDIO, AUDIO, "setMicVolume", v0));
        // wszystkie drogi naraz: jak rozmówca słyszy mimo to – żadna nie działa i nie ma czego dalej sprawdzać
        audio("setMicMuted", true);
        am.setMicrophoneMute(true);
        if (v0 != null) audio("setMicVolume", 0);
        String w = "radio: " + audio("isMicMuted") + ", Android: " + am.isMicrophoneMute();
        try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
        if (v0 != null) audio("setMicVolume", v0);
        audio("setMicMuted", r0 != null && r0);
        am.setMicrophoneMute(a0);
        zapomnij(c);
        return "wyciszony (" + w + ") → po 3 s z powrotem: radio " + audio("isMicMuted") + ", Android " + am.isMicrophoneMute();
    }

    /** Głośniej rozmowa o 2 kreski na 3 s. */
    static String glosniejRozmowa(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int[] s = { AudioManager.STREAM_VOICE_CALL, 6 };
        int[] v = new int[2];
        StringBuilder w = new StringBuilder();
        Integer g0 = audio("getMasterVolume").liczba();
        if (g0 != null) {   // trzecia droga: głośność główna radia
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setMasterVolume", g0));
            int[] z = audio("getMasterVolumeRange").zakres();
            audio("setMasterVolume", Math.min(z == null ? g0 + 3 : z[1], g0 + 3));
            w.append("główna ").append(g0).append(" → ").append(audio("getMasterVolume")).append("; ");
        }
        for (int i = 0; i < 2; i++) {
            v[i] = am.getStreamVolume(s[i]);
            try { JSONObject j = new JSONObject(); j.put("g", s[i]); j.put("v", v[i]); zapamietaj(c, j); } catch (Throwable ignored) { }
            try { am.setStreamVolume(s[i], Math.min(am.getStreamMaxVolume(s[i]), v[i] + 2), 0); } catch (Throwable t) { w.append(t.getClass().getSimpleName()).append(' '); }
            w.append("strumień ").append(s[i]).append(": ").append(v[i]).append(" → ").append(am.getStreamVolume(s[i])).append(" z ").append(am.getStreamMaxVolume(s[i])).append("; ");
        }
        try { Thread.sleep(3000); } catch (InterruptedException ignored) { }
        for (int i = 0; i < 2; i++) try { am.setStreamVolume(s[i], v[i], 0); } catch (Throwable ignored) { }
        if (g0 != null) audio("setMasterVolume", g0);
        zapomnij(c);
        return w + "po 3 s z powrotem " + am.getStreamVolume(s[0]) + " / " + am.getStreamVolume(s[1]);
    }

    // ------------------------------------------------------------------ mikrofon: nagrania w wielu ustawieniach
    static final class Nagranie {
        String opis; int zrodlo, hz, kanaly; AudioDeviceInfo urz;
        short[] probki; double ocena, cisza, glos, szczyt; String blad;
    }

    static final List<Nagranie> NAGRANIA = new ArrayList<>();
    static volatile int mikroNr = 0, mikroIle = 0;
    static volatile int poziom = 0;

    private static String zrodlo(int z) {
        switch (z) { case 0: return "DEFAULT"; case 1: return "MIC"; case 5: return "CAMCORDER"; case 6: return "VOICE_RECOGNITION"; case 7: return "VOICE_COMMUNICATION"; case 9: return "UNPROCESSED"; default: return String.valueOf(z); }
    }

    /** Do ~30 ustawień × 2 s. W tle; mikroNr/mikroIle pokazują postęp. */
    static void mikroMacierz(Context c) {
        List<Nagranie> l = new ArrayList<>();
        int[] zr = { 1, 6, 7, 5, 9, 0 }, hz = { 16000, 44100, 48000 };
        for (int z : zr) for (int h : hz) l.add(ust(z, h, 1, null));
        for (int z : zr) l.add(ust(z, 48000, 2, null));
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            int t = d.getType();
            if (t == AudioDeviceInfo.TYPE_FM_TUNER || t == AudioDeviceInfo.TYPE_HDMI || t == AudioDeviceInfo.TYPE_TV_TUNER || t == AudioDeviceInfo.TYPE_TELEPHONY) continue;
            for (int h : new int[] { 16000, 48000 }) if (l.size() < 30) l.add(ust(1, h, 1, d));
            if (l.size() < 30) l.add(ust(7, 16000, 1, d));
        }
        synchronized (NAGRANIA) { NAGRANIA.clear(); }
        mikroIle = l.size();
        log("\n=== MIKROFON – " + l.size() + " ustawień po 2 s ===");
        for (int i = 0; i < l.size(); i++) {
            mikroNr = i + 1;
            Nagranie n = l.get(i);
            nagraj(n);
            log("  " + n.opis + " → " + (n.blad != null ? "BŁĄD " + n.blad : String.format(Locale.ROOT, "ocena %.1f, cisza %.0f, głos %.0f, szczyt %.0f", n.ocena, n.cisza, n.glos, n.szczyt)));
            synchronized (NAGRANIA) { NAGRANIA.add(n); }
        }
        poziom = 0;
    }

    private static Nagranie ust(int z, int h, int k, AudioDeviceInfo d) {
        Nagranie n = new Nagranie();
        n.zrodlo = z; n.hz = h; n.kanaly = k; n.urz = d;
        n.opis = zrodlo(z) + " " + h / 1000 + (h % 1000 == 0 ? "" : "," + h % 1000 / 100) + " kHz " + (k == 1 ? "mono" : "stereo") + (d == null ? "" : " · wejście " + d.getType() + " „" + d.getProductName() + "”");
        return n;
    }

    private static void nagraj(Nagranie n) {
        int kan = n.kanaly == 1 ? AudioFormat.CHANNEL_IN_MONO : AudioFormat.CHANNEL_IN_STEREO;
        int min = AudioRecord.getMinBufferSize(n.hz, kan, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) { n.blad = "nieobsługiwane (" + min + ")"; return; }
        AudioRecord ar = null;
        try {
            ar = new AudioRecord(n.zrodlo, n.hz, kan, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, n.hz * n.kanaly / 5 * 2));
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) { n.blad = "nie da się otworzyć"; return; }
            if (n.urz != null) ar.setPreferredDevice(n.urz);
            short[] w = new short[n.hz * n.kanaly * 2];
            ar.startRecording();
            int jest = 0;
            long t0 = System.currentTimeMillis();
            while (jest < w.length && System.currentTimeMillis() - t0 < 3500) {
                int r = ar.read(w, jest, Math.min(2048, w.length - jest));
                if (r < 0) { n.blad = "odczyt " + r; break; }
                long s = 0; for (int i = jest; i < jest + r; i++) s += Math.abs(w[i]);
                if (r > 0) poziom = (int) (s / r);
                jest += r;
            }
            ar.stop();
            n.probki = Arrays.copyOf(w, jest);
            ocen(n);
        } catch (Throwable t) { n.blad = t.getClass().getSimpleName(); }
        finally { if (ar != null) try { ar.release(); } catch (Throwable ignored) { } }
    }

    /** Ocena: głośność części z mową (90. percentyl ramek 50 ms) do szumu (20. percentyl) – stały szum daje ~1. */
    static void ocen(Nagranie n) {
        short[] p = n.probki;
        int ramka = Math.max(1, n.hz * n.kanaly / 20);
        List<Double> r = new ArrayList<>();
        double szczyt = 0;
        for (int i = 0; i + ramka <= p.length; i += ramka) {
            double s = 0;
            for (int j = i; j < i + ramka; j++) { s += (double) p[j] * p[j]; szczyt = Math.max(szczyt, Math.abs(p[j])); }
            r.add(Math.sqrt(s / ramka));
        }
        if (r.size() < 5) { n.blad = "za krótkie"; return; }
        Collections.sort(r);
        n.cisza = r.get(r.size() / 5); n.glos = r.get(r.size() * 9 / 10); n.szczyt = szczyt;
        n.ocena = n.glos < 40 ? 0 : (n.glos + 1) / (n.cisza + 1);
    }

    /** Trzy najlepsze nagrania (najwyższa ocena). */
    static List<Nagranie> najlepsze() {
        List<Nagranie> l = new ArrayList<>();
        synchronized (NAGRANIA) { for (Nagranie n : NAGRANIA) if (n.blad == null && n.probki != null) l.add(n); }
        Collections.sort(l, (a, b) -> Double.compare(b.ocena, a.ocena));
        return l.subList(0, Math.min(3, l.size()));
    }

    /** Odtwarza nagranie (wzmocnione do słyszalnego poziomu, najwyżej ×8). */
    static void odtworz(Nagranie n) {
        if (n == null || n.probki == null) return;
        new Thread(() -> {
            AudioTrack t = null;
            try {
                double wz = Math.min(8, 24000 / Math.max(1, n.szczyt));
                short[] p = new short[n.probki.length];
                for (int i = 0; i < p.length; i++) p[i] = (short) Math.max(-32767, Math.min(32767, n.probki[i] * wz));
                int kan = n.kanaly == 1 ? AudioFormat.CHANNEL_OUT_MONO : AudioFormat.CHANNEL_OUT_STEREO;
                t = new AudioTrack(AudioManager.STREAM_MUSIC, n.hz, kan, AudioFormat.ENCODING_PCM_16BIT, p.length * 2, AudioTrack.MODE_STATIC);
                t.write(p, 0, p.length);
                t.play();
                Thread.sleep(p.length * 1000L / n.hz / n.kanaly + 300);
            } catch (Throwable e) { log("  odtwarzanie: " + e); }
            finally { if (t != null) try { t.release(); } catch (Throwable ignored) { } }
        }, "sterowanie-odtworz").start();
    }

    // ================================================================== koniec
    static void koniec(Context c) {
        wrocTeraz();
        przestan(c);
        Badanie.koniecMowy();
        Mowa.zwolnij();
        trwa = false;
        synchronized (NAGRANIA) { for (Nagranie n : NAGRANIA) n.probki = null; }
        log("\n=== ZDARZENIA Z NASŁUCHU: " + ZDARZENIA.size() + " (w dzienniku wyżej, znak »)");
    }

    /** Sprzątanie przy zamykaniu X5 (Glowna.onDestroy): słuchacze precz, przerwana próba wraca. */
    static void sprzatnij(Context c) {
        Mowa.stop();
        if (!trwa && SLUCHACZE.isEmpty()) return;
        wrocTeraz();
        przestan(c);
    }
}
