package pl.lewym90.x5;

import android.Manifest;
import android.app.role.RoleManager;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioRecordingConfiguration;
import android.media.AudioTrack;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaMetadata;
import android.media.MicrophoneInfo;
import android.media.MediaRecorder;
import android.media.audiofx.AudioEffect;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Parcel;
import android.provider.Settings;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.telecom.TelecomManager;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * „Co zrobimy sami” (od 1.13) – badanie radia pod własne aplikacje zamiast fabrycznych.
 * Część automatyczna: czyta kod aplikacji producenta (bez uruchamiania – Dex), szuka interfejsów usług, komunikatów,
 * ustawień i adresów; łączy się z usługami producenta, które już działają, i zadaje im TYLKO pytania (metody get/is/has
 * bez parametrów); sprawdza zgody, role, dźwięk, mikrofon, kodeki, Bluetooth, rozpoznawanie mowy, oznaki roota.
 * Część prowadzona (TestWAucie B_*): migawki „przed/po” tego, co robi kierowca w aplikacjach radia.
 * BEZ RYZYKA dla pracy radia (decyzja właściciela 21.12): X5 tylko czyta i patrzy – nie wysyła usługom producenta poleceń
 * sterujących, nie rejestruje się w nich, nie zmienia ustawień, dźwięku ani jasności; do układu MCU nie zagląda.
 * Jedyne działania: nagranie z mikrofonu (zgoda właściciela) i – gdy ktoś zadzwoni – odebranie / rozłączenie przez X5.
 */
final class Badanie {
    static final String P_ZROBIONE = "bad_zrobione";
    static final Handler H = new Handler(Looper.getMainLooper());
    static volatile boolean trwa = false;
    private static final StringBuilder LOG = new StringBuilder();
    /** Interfejsy usług znalezione w kodzie: deskryptor → opis metod. */
    static final Map<String, Dex.Aidl> AIDL = new HashMap<>();
    private static final Map<String, String> AIDL_SKAD = new HashMap<>();
    private static final Set<String> AKCJE = new TreeSet<>();
    static final List<String> POSTEP = new ArrayList<>();
    static volatile int liczbaPakietow = 0, liczbaAidl = 0, liczbaUslug = 0, odpowiadaUslug = 0;

    private Badanie() { }

    // ================================================================== dziennik
    static void log(String s) {
        synchronized (LOG) { if (LOG.length() < 900_000) LOG.append(s).append('\n'); }
    }

    static void postep(String s) {
        synchronized (POSTEP) { POSTEP.add(s); if (POSTEP.size() > 12) POSTEP.remove(0); }
        log("· " + s);
    }

    static List<String> postep() { synchronized (POSTEP) { return new ArrayList<>(POSTEP); } }

    static void start(Context c) {
        synchronized (LOG) { LOG.setLength(0); }
        synchronized (POSTEP) { POSTEP.clear(); }
        trwa = true;
        log("=== CO ZROBIMY SAMI – BADANIE RADIA (od 1.13) ===");
        log("X5 " + BuildConfig.VERSION_NAME + ", " + Mozliwosci.opisCzasu());
    }

    static String raport() { synchronized (LOG) { return "\n" + LOG; } }

    // ================================================================== groupy usług producenta
    static final class Usluga {
        final String grupa, pakiet, klasa, akcja; final boolean tworz;
        Usluga(String grupa, String pakiet, String klasa, String akcja, boolean tworz) { this.grupa = grupa; this.pakiet = pakiet; this.klasa = klasa; this.akcja = akcja; this.tworz = tworz; }
        ComponentName cn() { return new ComponentName(pakiet, klasa); }
        String krotko() { int i = klasa.lastIndexOf('.'); return pakiet.replace("com.", "") + "/" + (i >= 0 ? klasa.substring(i + 1) : klasa); }
    }

    /** Usługi, z którymi rozmawiamy. tworz = false: tylko gdy już działa (nie uruchamiamy np. tunera). */
    static final Usluga[] USLUGI = {
            new Usluga("fm", "com.imotor.fmam", "com.imotor.radiosupport.radio.RadioService", "com.imotor.radio.RadioService", false),
            new Usluga("fm", "com.imotor.fmam", "com.imotor.fmam.service.TaService", null, false),
            new Usluga("auto", "com.clw.vehicleinfos", "com.clw.vehicleinfos.VehicleHelperService", "imotor.intent.action.VEHICLE_SERVICE", true),
            new Usluga("auto", "com.clw.vehicleinfos", "com.clw.vehicleinfos.VehicleService", null, false),
            new Usluga("auto", "com.clw.vehicleinfos", "com.clw.vehicleinfos.AirWindowService", null, false),
            new Usluga("zrodla", "com.clw.vehicleinfos", "com.clw.vehicleinfos.avin.PlaybackService", null, false),
            new Usluga("zrodla", "com.imotor.imtsmartadapter", "com.imotor.imtsmartadapter.AdapterService", "imotor.intent.action.START_SMART_ADAPTER_SERVICE", false),
            new Usluga("zrodla", "com.imotor.music", "com.imotor.music.MediaPlaybackService", null, false),
            new Usluga("inne", "com.imotor.ams", "com.imotor.ams.deviceinfo.DeviceInfoService", null, false),
            new Usluga("inne", "com.imotor.providers.mediafile", "com.imotor.providers.mediafile.MediaFileService", null, false),
            new Usluga("inne", "com.txznet.smartadapter", "com.txznet.smartadapter.aidl.TXZAIDLService", null, false),
    };

    private static final Map<String, IBinder> BINDERY = new HashMap<>();
    private static final Map<String, ServiceConnection> POLACZENIA = new HashMap<>();

    /** Binder usługi (czeka do ms); null, gdy nie działa albo odmówiła. */
    static IBinder binder(Context c, Usluga u, long ms) {
        String k = u.cn().flattenToString();
        synchronized (BINDERY) { IBinder b = BINDERY.get(k); if (b != null && b.isBinderAlive()) return b; }
        final CountDownLatch l = new CountDownLatch(1);
        final IBinder[] w = { null };
        ServiceConnection sc;
        synchronized (BINDERY) { sc = POLACZENIA.get(k); }
        if (sc == null) {
            sc = new ServiceConnection() {
                @Override public void onServiceConnected(ComponentName n, IBinder b) { synchronized (BINDERY) { BINDERY.put(k, b); } w[0] = b; l.countDown(); }
                @Override public void onServiceDisconnected(ComponentName n) { synchronized (BINDERY) { BINDERY.remove(k); } }
            };
            Intent i = new Intent(u.akcja != null ? u.akcja : Intent.ACTION_MAIN).setComponent(u.cn());
            boolean ok;
            try { ok = c.getApplicationContext().bindService(i, sc, u.tworz ? Context.BIND_AUTO_CREATE : 0); }
            catch (Throwable t) { log("  " + u.krotko() + ": połączenie – " + t.getClass().getSimpleName() + ": " + t.getMessage()); return null; }
            if (!ok) { try { c.getApplicationContext().unbindService(sc); } catch (Throwable ignored) { } log("  " + u.krotko() + ": nie da się połączyć"); return null; }
            synchronized (BINDERY) { POLACZENIA.put(k, sc); }
        }
        try { l.await(ms, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        synchronized (BINDERY) { return BINDERY.get(k); }
    }

    static void rozlacz(Context c) {
        synchronized (BINDERY) {
            for (ServiceConnection sc : POLACZENIA.values()) try { c.getApplicationContext().unbindService(sc); } catch (Throwable ignored) { }
            POLACZENIA.clear(); BINDERY.clear();
        }
    }

    // ================================================================== rozmowa z usługą (surowe polecenia, bez kodu producenta)
    private static ExecutorService wykonawca = Executors.newSingleThreadExecutor();

    static <T> T wTerminie(java.util.concurrent.Callable<T> z, long ms, T zamiast) {
        Future<T> f;
        synchronized (Badanie.class) { f = wykonawca.submit(z); }
        try { return f.get(ms, TimeUnit.MILLISECONDS); }
        catch (java.util.concurrent.TimeoutException t) {
            f.cancel(true);
            synchronized (Badanie.class) { wykonawca.shutdownNow(); wykonawca = Executors.newSingleThreadExecutor(); }
            return zamiast;
        } catch (Throwable t) { return zamiast; }
    }

    static String deskryptor(IBinder b) {
        if (b == null) return null;
        return wTerminie(b::getInterfaceDescriptor, 1500, null);
    }

    /** Czy metoda to bezpieczne pytanie: get/is/has bez parametrów. */
    static boolean pytanie(Dex.Metoda m) {
        return m.parametry.length == 0 && !"V".equals(m.zwraca) && m.nazwa.matches("(get|is|has)[A-Z0-9_].*");
    }

    /** Wywołanie metody (polecenie o numerze m.kod) z argumentami prostymi; zwraca odczytaną odpowiedź albo błąd. */
    static String wywolaj(IBinder b, String desk, Dex.Metoda m, Object... arg) {
        return wTerminie(() -> {
            Parcel d = Parcel.obtain(), r = Parcel.obtain();
            try {
                d.writeInterfaceToken(desk);
                for (Object a : arg) {
                    if (a instanceof Integer) d.writeInt((Integer) a);
                    else if (a instanceof Boolean) d.writeInt((Boolean) a ? 1 : 0);
                    else if (a instanceof Long) d.writeLong((Long) a);
                    else if (a instanceof Float) d.writeFloat((Float) a);
                    else if (a instanceof String) d.writeString((String) a);
                    else if (a instanceof IBinder) d.writeStrongBinder((IBinder) a);
                    else if (a instanceof int[]) d.writeIntArray((int[]) a);
                    else d.writeInt(0);
                }
                b.transact(m.kod, d, r, 0);
                r.readException();
                return "V".equals(m.zwraca) ? "ok" : odczyt(r, m.zwraca);
            } catch (Throwable t) {
                return "BŁĄD " + t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            } finally { d.recycle(); r.recycle(); }
        }, 2000, "BRAK ODPOWIEDZI (2 s)");
    }

    static String odczyt(Parcel r, String t) {
        switch (t) {
            case "I": case "S": case "C": return String.valueOf(r.readInt());
            case "B": return String.valueOf(r.readByte());
            case "Z": return String.valueOf(r.readInt() != 0);
            case "J": return String.valueOf(r.readLong());
            case "F": return String.valueOf(r.readFloat());
            case "D": return String.valueOf(r.readDouble());
            case "Ljava/lang/String;": return bezpieczny(r.readString());
            case "[I": { int[] a = r.createIntArray(); return a == null ? "null" : a.length > 40 ? a.length + " liczb: " + java.util.Arrays.toString(java.util.Arrays.copyOf(a, 40)) + "…" : java.util.Arrays.toString(a); }
            case "[F": { float[] a = r.createFloatArray(); return a == null ? "null" : java.util.Arrays.toString(a.length > 40 ? java.util.Arrays.copyOf(a, 40) : a); }
            case "[Ljava/lang/String;": { String[] a = r.createStringArray(); if (a == null) return "null"; List<String> l = new ArrayList<>(); for (String s : a) l.add(bezpieczny(s)); return l.size() > 30 ? l.subList(0, 30) + "… (" + l.size() + ")" : l.toString(); }
            case "Ljava/util/List;": { try { List<String> l = r.createStringArrayList(); if (l != null) return "lista: " + (l.size() > 30 ? l.subList(0, 30) + "…" : l); } catch (Throwable ignored) { } return surowe(r); }
            default: return surowe(r);
        }
    }

    /** Odpowiedź z obiektem: teksty (UTF-16) i pierwsze liczby z surowych bajtów. */
    static String surowe(Parcel r) {
        int od = r.dataPosition(), dl = r.dataSize() - od;
        byte[] raw;
        try { raw = r.marshall(); } catch (Throwable t) { return "obiekt (" + dl + " B, z odnośnikami)"; }
        List<String> teksty = new ArrayList<>();
        StringBuilder s = new StringBuilder();
        for (int i = od; i + 1 < raw.length; i += 2) {
            int ch = (raw[i] & 0xFF) | ((raw[i + 1] & 0xFF) << 8);
            if (ch >= 0x20 && ch < 0x7F || ch >= 0xA0 && ch < 0x2000) s.append((char) ch);
            else { if (s.length() >= 3) teksty.add(bezpieczny(s.toString())); s.setLength(0); }
            if (teksty.size() >= 20) break;
        }
        if (s.length() >= 3) teksty.add(bezpieczny(s.toString()));
        List<Integer> liczby = new ArrayList<>();
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(raw).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int i = od; i + 3 < raw.length && liczby.size() < 16; i += 4) liczby.add(bb.getInt(i));
        return "obiekt " + dl + " B; teksty " + teksty + "; liczby " + liczby;
    }

    private static final Pattern MAC = Pattern.compile("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}");
    private static final Pattern VIN = Pattern.compile("\\b[A-HJ-NPR-Z0-9]{17}\\b");

    static String bezpieczny(String s) {
        if (s == null) return "null";
        s = MAC.matcher(s).replaceAll("(MAC)");
        s = VIN.matcher(s).replaceAll("(VIN)");
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }

    // ================================================================== część 1 – automatyczna
    /** Wołać w osobnym wątku. Trwa zwykle 1–3 min (czytanie kodu aplikacji producenta). */
    static void automatycznie(Context c) {
        long t0 = System.currentTimeMillis();
        try { kodProducenta(c); } catch (Throwable t) { log("KOD PRODUCENTA: błąd " + t); }
        try { uslugiSystemowe(c); } catch (Throwable t) { log("USŁUGI SYSTEMU: błąd " + t); }
        try { uslugiProducenta(c); } catch (Throwable t) { log("USŁUGI PRODUCENTA: błąd " + t); }
        try { dostawcy(c); } catch (Throwable t) { log("DOSTAWCY DANYCH: błąd " + t); }
        try { ustawieniaWszystkie(c); } catch (Throwable t) { log("USTAWIENIA: błąd " + t); }
        try { mozliwosci(c); } catch (Throwable t) { log("MOŻLIWOŚCI: błąd " + t); }
        try { dzwiek(c); } catch (Throwable t) { log("DŹWIĘK: błąd " + t); }
        try { bluetooth(c); } catch (Throwable t) { log("BLUETOOTH: błąd " + t); }
        try { media(c); } catch (Throwable t) { log("MEDIA: błąd " + t); }
        H.post(() -> nasluch(c, true));
        postep("Gotowe w " + Mozliwosci.sek(System.currentTimeMillis() - t0));
    }

    // ------------------------------------------------------------------ kod aplikacji producenta
    private static final String[] PREFIKSY = { "com.imotor.", "com.clw.", "com.txznet.", "com.ex.dabplayer", "com.carletter.", "com.ms.", "com.example.imotor",
            "com.android.factorymode", "com.abupdate" };
    private static final Pattern AKCJA = Pattern.compile("[a-zA-Z][\\w]*(\\.[\\w]+){2,}");
    private static final Pattern KLUCZ = Pattern.compile("[a-z][a-z0-9_]{2,60}");
    private static final Pattern WAZNE = Pattern.compile("(?i).*(radio|fm|_am|am_|rds|freq|band|station|tuner|dab|equal|eq_|_eq|sound|bass|treble|balance|fader|loud|subwoofer|aux|avin|source|bright|backlight|dimm|mcu|vehicle|door|lamp|light|speed|rpm|temp|climate|air|_ac|steer|swc|reverse|parking|acc_|_acc|power|sleep|wake|volume|mute|music|video|phone|call|navi|theme|knob|dsp|amp|preset|scan|seek|carletter|canbus|can_|_can).*");
    private static final Pattern WAZNA_KLASA = Pattern.compile(".*(Radio|Tuner|Rds|Band|Station|Dab|Equal|Sound|Audio|Source|Aux|Avin|Mcu|Can|Vehicle|Car|Door|Light|Air|Climate|Speed|Key|Steer|Bright|Backlight|Manager|Service|Provider|Constant|Config|Setting|Protocol|Cmd|Command).*");

    static boolean producenta(String pkg) {
        for (String p : PREFIKSY) if (pkg.startsWith(p)) return true;
        return false;
    }

    private static void kodProducenta(Context c) {
        log("\n=== KOD APLIKACJI PRODUCENTA (czytany, nie uruchamiany) ===");
        PackageManager pm = c.getPackageManager();
        List<ApplicationInfo> lista = new ArrayList<>();
        for (ApplicationInfo ai : pm.getInstalledApplications(PackageManager.GET_SHARED_LIBRARY_FILES)) if (producenta(ai.packageName)) lista.add(ai);
        Collections.sort(lista, (a, b) -> a.packageName.compareTo(b.packageName));
        liczbaPakietow = lista.size();
        Set<String> biblioteki = new TreeSet<>();
        int nr = 0;
        for (ApplicationInfo ai : lista) {
            nr++;
            postep("Czytam aplikacje radia " + nr + " z " + lista.size() + ": " + ai.packageName);
            log("\n# " + ai.packageName + (ai.enabled ? "" : " (WYŁĄCZONA)") + "  " + ai.sourceDir);
            if (ai.sharedLibraryFiles != null) for (String f : ai.sharedLibraryFiles) { biblioteki.add(f); log("  biblioteka: " + f); }
            List<File> pliki = new ArrayList<>();
            pliki.add(new File(ai.sourceDir));
            if (ai.splitSourceDirs != null) for (String s : ai.splitSourceDirs) pliki.add(new File(s));
            przeczytaj(ai.packageName, pliki, oat(ai.sourceDir), true);
            System.gc();
        }
        // biblioteki producenta używane przez jego aplikacje i jary w /system/framework o „producenckich” nazwach
        Set<File> jary = new java.util.LinkedHashSet<>();
        for (String b : biblioteki) if (!b.contains("/apex/") && !b.endsWith("/framework.jar")) jary.add(new File(b));
        File[] fw = new File("/system/framework").listFiles();
        if (fw != null) for (File f : fw) {
            String n = f.getName().toLowerCase(Locale.ROOT);
            if (n.endsWith(".jar") && n.matches(".*(imotor|imt|clw|txz|vehicle|mcu|car|can|radio|tuner|hw|ext|vendor).*")) jary.add(f);
        }
        log("\n# /system/framework – pliki: " + (fw == null ? "nie do odczytu" : fw.length));
        for (File j : jary) {
            postep("Czytam bibliotekę " + j.getName());
            log("\n# BIBLIOTEKA " + j.getPath());
            przeczytaj("framework", Collections.singletonList(j), oat(j.getPath()), true);
        }
        liczbaAidl = AIDL.size();
        log("\nInterfejsów usług producenta znalezionych w kodzie: " + AIDL.size() + "; komunikatów (akcji) do nasłuchu: " + AKCJE.size());
    }

    /** Kopie kodu po kompilacji (oat/arm*, *.odex, *.vdex) – gdy w APK nie ma classes.dex. */
    static List<File> oat(String zrodlo) {
        List<File> w = new ArrayList<>();
        File f = new File(zrodlo);
        String baza = f.getName().replaceAll("\\.(apk|jar)$", "");
        for (String arch : new String[] { "arm64", "arm" }) {
            for (String roz : new String[] { ".vdex", ".odex" }) {
                File x = new File(f.getParentFile(), "oat/" + arch + "/" + baza + roz);
                if (x.canRead()) w.add(x);
            }
        }
        return w;
    }

    private static void przeczytaj(String pkg, List<File> pliki, List<File> zapas, boolean szczegoly) {
        int dexy = 0;
        TreeSet<String> napisy = new TreeSet<>(), klasy = new TreeSet<>();
        List<Dex.Aidl> aidl = new ArrayList<>();
        for (File f : pliki) {
            if (!f.canRead()) { log("  " + f.getName() + ": nie do odczytu"); continue; }
            try (ZipFile z = new ZipFile(f)) {
                Enumeration<? extends ZipEntry> e = z.entries();
                while (e.hasMoreElements()) {
                    ZipEntry ze = e.nextElement();
                    if (!ze.getName().matches("classes\\d*\\.dex")) continue;
                    byte[] d;
                    try (InputStream in = z.getInputStream(ze)) { d = wszystko(in, (int) Math.max(0, ze.getSize())); }
                    Dex x = Dex.czytaj(d, 0);
                    if (x == null) { log("  " + ze.getName() + ": nie umiem przeczytać"); continue; }
                    dexy++;
                    zbierz(x, napisy, klasy, aidl);
                }
            } catch (Throwable t) { log("  " + f.getName() + ": " + t.getClass().getSimpleName()); }
        }
        if (dexy == 0) for (File f : zapas) {
            try {
                byte[] d = wszystko(new FileInputStream(f), (int) f.length());
                int znal = 0;
                for (int i = 0; i + 8 < d.length; i += 4) {
                    if (d[i] == 'd' && d[i + 1] == 'e' && d[i + 2] == 'x' && d[i + 3] == '\n') {
                        Dex x = Dex.czytaj(d, i);
                        if (x != null) { znal++; dexy++; zbierz(x, napisy, klasy, aidl); }
                    }
                }
                if (znal == 0) { log("  " + f.getName() + ": kod w formacie skompresowanym – tylko napisy"); napisySurowe(d, napisy); }
                else log("  kod z " + f.getName() + " (" + znal + " pliki)");
            } catch (Throwable t) { log("  " + f.getName() + ": " + t.getClass().getSimpleName()); }
        }
        if (dexy == 0 && napisy.isEmpty()) { log("  kodu nie da się przeczytać"); return; }
        for (Dex.Aidl a : aidl) {
            String d = a.deskryptor;
            if (d.startsWith("android.") || d.startsWith("androidx.") || d.startsWith("com.google.") || d.startsWith("com.facebook.")
                    || d.startsWith("com.android.internal") || d.startsWith("android.support.")) continue;
            synchronized (AIDL) { AIDL.put(d, a); AIDL_SKAD.put(d, pkg); }
            log("  USŁUGA " + d + " (" + a.metody.size() + " metod)");
            for (Dex.Metoda m : a.metody) log("    " + m.podpis());
        }
        if (!szczegoly) return;
        int n = 0;
        StringBuilder s = new StringBuilder();
        for (String k : klasy) { if (n++ >= 120) { s.append(" …"); break; } s.append(n == 1 ? "" : ", ").append(k); }
        if (s.length() > 0) log("  klasy: " + s);
        n = 0;
        for (String x : napisy) { if (n++ >= 400) { log("  … (napisów razem " + napisy.size() + ")"); break; } log("  " + x); }
    }

    private static void zbierz(Dex x, Set<String> napisy, Set<String> klasy, List<Dex.Aidl> aidl) {
        for (int i = 0, n = x.ileNapisow(); i < n; i++) {
            String s = x.napis(i);
            String o = ocenNapis(s);
            if (o != null) napisy.add(o);
        }
        for (String k : x.klasy()) {
            if (k.length() < 3 || k.contains("$") || !k.startsWith("L")) continue;
            String n = k.substring(1, k.length() - 1).replace('/', '.');
            if (n.startsWith("android") || n.startsWith("com.google") || n.startsWith("kotlin") || n.startsWith("okhttp") || n.startsWith("com.facebook")) continue;
            String krotka = n.substring(n.lastIndexOf('.') + 1);
            if (WAZNA_KLASA.matcher(krotka).matches()) klasy.add(n);
        }
        aidl.addAll(x.aidl());
    }

    /** Ciekawy napis z kodu → linia raportu (z rodzajem) albo null. */
    static String ocenNapis(String s) {
        if (s == null || s.length() < 4 || s.length() > 160) return null;
        if (s.startsWith("content://")) return "[adres] " + s;
        if (s.startsWith("/dev/") || s.startsWith("/sys/class") || s.startsWith("/sys/devices") || s.startsWith("/proc/")) return "[plik] " + s;
        if (s.matches("(persist|ro|sys|vendor|ctl)\\.[\\w.]+") && WAZNE.matcher(s).matches()) return "[właściwość] " + s;
        if (AKCJA.matcher(s).matches()) {
            boolean producent = s.startsWith("com.imotor") || s.startsWith("imotor.") || s.startsWith("com.clw") || s.startsWith("com.txznet")
                    || s.startsWith("com.qf") || s.startsWith("com.carletter") || s.startsWith("com.ex.") || s.startsWith("android.intent.action.TA")
                    || s.contains(".action.") || s.contains(".intent.");
            String ost = s.substring(s.lastIndexOf('.') + 1);
            boolean wyglada = ost.matches("[A-Z][A-Z0-9_]{2,}") || s.contains(".action.") || s.contains(".intent.");
            if (producent && wyglada && !s.startsWith("android.intent.action.") && !s.startsWith("android.media.") && !s.startsWith("android.bluetooth."))
            { synchronized (AKCJE) { if (AKCJE.size() < 700) AKCJE.add(s); } return "[komunikat] " + s; }
            if (producent && WAZNE.matcher(s).matches() && !s.contains("/")) return "[nazwa] " + s;
            return null;
        }
        if (s.indexOf('_') > 0 && KLUCZ.matcher(s).matches() && WAZNE.matcher(s).matches()) return "[klucz] " + s;
        return null;
    }

    private static void napisySurowe(byte[] d, Set<String> napisy) {
        StringBuilder s = new StringBuilder();
        for (byte x : d) {
            int ch = x & 0xFF;
            if (ch >= 0x20 && ch < 0x7F) s.append((char) ch);
            else { if (s.length() >= 6) { String o = ocenNapis(s.toString()); if (o != null) napisy.add(o); } s.setLength(0); }
        }
    }

    static byte[] wszystko(InputStream in, int rozmiar) throws java.io.IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream(rozmiar > 0 ? rozmiar : 1 << 16);
            byte[] buf = new byte[1 << 16];
            for (int n; (n = i.read(buf)) > 0; ) o.write(buf, 0, n);
            return o.toByteArray();
        }
    }

    // ------------------------------------------------------------------ usługi systemu (lista z ServiceManager)
    private static void uslugiSystemowe(Context c) {
        postep("Sprawdzam usługi systemu radia");
        log("\n=== USŁUGI SYSTEMU (ServiceManager) ===");
        String[] nazwy;
        java.lang.reflect.Method get;
        try {
            Class<?> sm = Class.forName("android.os.ServiceManager");
            nazwy = (String[]) sm.getMethod("listServices").invoke(null);
            get = sm.getMethod("getService", String.class);
        } catch (Throwable t) { log("Lista usług niedostępna: " + t.getClass().getSimpleName()); return; }
        if (nazwy == null) { log("Lista usług: pusta"); return; }
        log("Usług: " + nazwy.length);
        List<String> obce = new ArrayList<>();
        for (String n : nazwy) {
            IBinder b;
            try { b = (IBinder) get.invoke(null, n); } catch (Throwable t) { continue; }
            String d = deskryptor(b);
            boolean standard = d != null && (d.startsWith("android.") || d.startsWith("com.android.internal") || d.startsWith("android.hardware") || d.startsWith("com.android.server"));
            if (!standard || n.matches("(?i).*(imotor|imt|mcu|can|vehicle|car|radio|tuner|clw|txz|qf|eq|dsp|source|knob|key).*")) {
                obce.add(n);
                Dex.Aidl a = d == null ? null : AIDL.get(d);
                log("  " + n + " → " + d + (a == null ? "" : " (metody znane z kodu: " + a.metody.size() + ")"));
            }
        }
        if (obce.isEmpty()) log("  wszystkie usługi systemu są standardowe (Android)");
    }

    // ------------------------------------------------------------------ usługi producenta
    private static void uslugiProducenta(Context c) {
        postep("Pytam usługi producenta (tylko odczyt)");
        log("\n=== USŁUGI PRODUCENTA – PYTANIA (tylko get/is/has bez parametrów) ===");
        liczbaUslug = USLUGI.length; odpowiadaUslug = 0;
        for (Usluga u : USLUGI) {
            IBinder b = binder(c, u, u.tworz ? 3000 : 1500);
            if (b == null) { log("# " + u.krotko() + ": nie działa teraz (X5 jej nie uruchamia)"); continue; }
            odpowiadaUslug++;
            String d = deskryptor(b);
            Dex.Aidl a = d == null ? null : AIDL.get(d);
            log("# " + u.krotko() + " → " + d + (a == null ? " (interfejsu nie ma w przeczytanym kodzie)" : " (" + a.metody.size() + " metod)"));
            if (a != null) pytaj(b, d, a, "  ");
        }
    }

    static Map<String, String> pytaj(IBinder b, String d, Dex.Aidl a, String wciecie) {
        Map<String, String> w = new LinkedHashMap<>();
        int n = 0;
        for (Dex.Metoda m : a.metody) {
            if (!pytanie(m) || n++ >= 80) continue;
            String v = wywolaj(b, d, m);
            w.put(m.nazwa, v);
            if (wciecie != null) log(wciecie + m.nazwa + "() = " + v);
        }
        return w;
    }

    // ------------------------------------------------------------------ dostawcy danych (content://)
    private static void dostawcy(Context c) {
        postep("Czytam dane udostępniane przez radio");
        log("\n=== DOSTAWCY DANYCH PRODUCENTA (tylko odczyt, maks. 25 wierszy) ===");
        Set<String> adresy = new TreeSet<>();
        PackageManager pm = c.getPackageManager();
        for (PackageInfo pi : pm.getInstalledPackages(PackageManager.GET_PROVIDERS)) {
            if (!producenta(pi.packageName) || pi.providers == null) continue;
            for (android.content.pm.ProviderInfo p : pi.providers) if (p.exported && p.authority != null) for (String a : p.authority.split(";")) adresy.add("content://" + a);
        }
        synchronized (LOG) {
            for (String l : LOG.toString().split("\n")) if (l.trim().startsWith("[adres] content://")) adresy.add(l.trim().substring(8).trim());
        }
        int n = 0;
        for (String a : adresy) {
            if (n++ >= 60) break;
            if (a.contains("fileprovider") || a.contains("Facebook")) continue;
            log("# " + a);
            zapytajDostawce(c, a);
        }
        // pamięć ustawień radia: content://isettings/<tabela>/<klucz> albo content://isettings/<tabela> + name=?
        for (String tab : new String[] { "system", "global", "secure", "radio", "fm", "audio", "sound", "eq", "car", "vehicle", "config", "settings", "imotor", "setting", "common" }) {
            String w = zapytajDostawce(c, "content://isettings/" + tab);
            if (w != null && !w.startsWith("BŁĄD")) log("  ↑ content://isettings/" + tab);
        }
    }

    private static String zapytajDostawce(Context c, String adres) {
        try (Cursor k = c.getContentResolver().query(Uri.parse(adres), null, null, null, null)) {
            if (k == null) { log("  brak wyniku"); return "pusto"; }
            String[] kol = k.getColumnNames();
            log("  kolumny: " + java.util.Arrays.toString(kol) + ", wierszy: " + k.getCount());
            int r = 0;
            while (k.moveToNext() && r++ < 25) {
                StringBuilder s = new StringBuilder("  ");
                for (int i = 0; i < kol.length && i < 8; i++) {
                    String v;
                    try { v = k.getType(i) == Cursor.FIELD_TYPE_BLOB ? "(dane)" : k.getString(i); } catch (Throwable t) { v = "?"; }
                    s.append(kol[i]).append('=').append(Mozliwosci.wartosc(kol[i], bezpieczny(v))).append("; ");
                }
                log(s.toString());
            }
            return "ok";
        } catch (Throwable t) {
            String m = t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
            log("  BŁĄD " + (m.length() > 200 ? m.substring(0, 200) : m));
            return "BŁĄD";
        }
    }

    // ------------------------------------------------------------------ ustawienia (całe, do porównań)
    static Map<String, String> ustawienia(Context c) {
        Map<String, String> w = new TreeMap<>();
        ContentResolver cr = c.getContentResolver();
        for (String[] t : new String[][] { { "system", "content://settings/system" }, { "global", "content://settings/global" }, { "secure", "content://settings/secure" } }) {
            try (Cursor k = cr.query(Uri.parse(t[1]), new String[] { "name", "value" }, null, null, null)) {
                if (k == null) continue;
                while (k.moveToNext()) {
                    String n = k.getString(0);
                    if (n == null) continue;
                    w.put(t[0] + "/" + n, Mozliwosci.wartosc(n, k.getString(1)));
                }
            } catch (Throwable ignored) { }
        }
        return w;
    }

    private static void ustawieniaWszystkie(Context c) {
        postep("Spisuję ustawienia systemu");
        log("\n=== USTAWIENIA SYSTEMU – WSZYSTKIE (wrażliwe ukryte) ===");
        for (Map.Entry<String, String> e : ustawienia(c).entrySet()) log("  " + e.getKey() + " = " + e.getValue());
    }

    // ------------------------------------------------------------------ zgody, role, root
    private static void mozliwosci(Context c) {
        postep("Sprawdzam zgody, role i uprawnienia");
        log("\n=== CO X5 MOŻE DOSTAĆ (zgody, role) ===");
        PackageManager pm = c.getPackageManager();
        Object[][] ekrany = {
                { "Zmiana ustawień systemu (jasność)", Settings.ACTION_MANAGE_WRITE_SETTINGS, Settings.System.canWrite(c) },
                { "Dostęp do wszystkich plików", "android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION", Build.VERSION.SDK_INT >= 30 && android.os.Environment.isExternalStorageManager() },
                { "Statystyki użycia aplikacji", Settings.ACTION_USAGE_ACCESS_SETTINGS, null },
                { "Nie przeszkadzać", Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, null },
                { "Optymalizacja baterii", Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, null },
                { "Domyślne aplikacje", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS", null },
                { "Ekran główny", Settings.ACTION_HOME_SETTINGS, null },
                { "Opcje programisty", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, null },
                { "Ułatwienia dostępu", Settings.ACTION_ACCESSIBILITY_SETTINGS, null },
                { "Rozpoznawanie mowy", "android.settings.VOICE_INPUT_SETTINGS", null },
        };
        for (Object[] e : ekrany) {
            boolean jest;
            try { jest = pm.resolveActivity(new Intent((String) e[1]), 0) != null; } catch (Throwable t) { jest = false; }
            log("  " + e[0] + ": ekran w radiu " + (jest ? "JEST" : "brak") + (e[2] == null ? "" : ", X5 ma: " + e[2]));
        }
        for (String z : new String[] { Manifest.permission.RECORD_AUDIO, Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS, Manifest.permission.RECEIVE_SMS, Manifest.permission.ACCESS_FINE_LOCATION })
            log("  zgoda " + z.replace("android.permission.", "") + ": " + (c.checkSelfPermission(z) == PackageManager.PERMISSION_GRANTED ? "TAK" : "nie"));
        if (Build.VERSION.SDK_INT >= 29) try {
            RoleManager rm = (RoleManager) c.getSystemService(Context.ROLE_SERVICE);
            for (String r : new String[] { RoleManager.ROLE_HOME, RoleManager.ROLE_DIALER, RoleManager.ROLE_SMS, RoleManager.ROLE_ASSISTANT, RoleManager.ROLE_BROWSER, RoleManager.ROLE_CALL_SCREENING, RoleManager.ROLE_CALL_REDIRECTION })
                log("  rola " + r.replace("android.app.role.", "") + ": dostępna " + rm.isRoleAvailable(r) + ", X5 ma " + rm.isRoleHeld(r));
        } catch (Throwable t) { log("  role: " + t); }
        // root i tryb deweloperski – tylko sprawdzenie, nic nie używamy
        List<String> su = new ArrayList<>();
        for (String p : new String[] { "/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/vendor/bin/su", "/system/sbin/su", "/data/adb/magisk", "/system/app/Superuser.apk" })
            if (new File(p).exists()) su.add(p);
        log("  root (pliki su/magisk): " + (su.isEmpty() ? "brak" : su));
        Map<String, String> pr = Mozliwosci.wlasciwosci();
        for (String k : new String[] { "ro.debuggable", "ro.secure", "ro.build.type", "ro.build.tags", "ro.adb.secure", "service.adb.tcp.port", "persist.adb.tcp.port",
                "persist.sys.usb.config", "sys.usb.config", "ro.product.cpu.abilist", "ro.config.imt.radio_rds", "persist.sys.reverse" })
            log("  " + k + " = " + (pr.containsKey(k) ? pr.get(k) : "–"));
        for (Map.Entry<String, String> e : pr.entrySet()) {
            String k = e.getKey();
            if (k.matches("(?i).*(imt|imotor|radio|tuner|rds|fm\\b|band|mcu|can|swc|eq|dsp|amp|source|bright|backlight|clw|txz|car).*") && !Diagnostyka.wrazliwe(k))
                log("  [prop] " + k + " = " + bezpieczny(e.getValue()));
        }
        try {
            Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
            log("  opcje programisty włączone: " + Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0)
                    + ", debugowanie USB: " + Settings.Global.getInt(c.getContentResolver(), Settings.Global.ADB_ENABLED, 0));
        } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ dźwięk, mikrofon, efekty, kodeki
    private static void dzwiek(Context c) {
        postep("Sprawdzam dźwięk, mikrofon i efekty");
        log("\n=== DŹWIĘK, MIKROFON, EFEKTY ===");
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        for (int s : new int[] { AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM, AudioManager.STREAM_SYSTEM })
            log("  strumień " + s + ": " + am.getStreamVolume(s) + " / " + am.getStreamMaxVolume(s));
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_ALL))
            log("  urządzenie " + (d.isSink() ? "wyjście" : "wejście") + " typ " + d.getType() + " „" + d.getProductName() + "”" + (Build.VERSION.SDK_INT >= 28 ? " adres " + bezpieczny(d.getAddress()) : ""));
        try { for (MicrophoneInfo m : am.getMicrophones()) log("  mikrofon: " + m.getDescription() + ", typ " + m.getType() + ", położenie " + m.getLocation()); }
        catch (Throwable t) { log("  mikrofony: " + t.getClass().getSimpleName()); }
        try {
            List<AudioRecordingConfiguration> l = am.getActiveRecordingConfigurations();
            log("  teraz nagrywa (inne aplikacje): " + l.size() + (l.isEmpty() ? "" : " – źródło " + l.get(0).getClientAudioSource()));
        } catch (Throwable t) { log("  nagrywanie: " + t); }
        try {
            for (AudioEffect.Descriptor d : AudioEffect.queryEffects()) log("  efekt: " + d.name + " (" + d.implementor + ")" + (d.connectMode.equals(AudioEffect.EFFECT_INSERT) ? "" : " " + d.connectMode));
        } catch (Throwable t) { log("  efekty: " + t); }
        log("  rozpoznawanie mowy: " + SpeechRecognizer.isRecognitionAvailable(c) + (Build.VERSION.SDK_INT >= 31 ? "" : ""));
        try {
            List<android.content.pm.ResolveInfo> r = c.getPackageManager().queryIntentServices(new Intent("android.speech.RecognitionService"), 0);
            for (android.content.pm.ResolveInfo x : r) log("    usługa mowy: " + x.serviceInfo.packageName + "/" + x.serviceInfo.name);
        } catch (Throwable ignored) { }
        try {
            List<String> hw = new ArrayList<>();
            for (MediaCodecInfo ci : new MediaCodecList(MediaCodecList.ALL_CODECS).getCodecInfos()) {
                if (ci.isEncoder()) continue;
                String n = ci.getName();
                boolean sprz = Build.VERSION.SDK_INT >= 29 ? ci.isHardwareAccelerated() : !n.startsWith("OMX.google") && !n.startsWith("c2.android");
                if (sprz) hw.add(String.join("/", ci.getSupportedTypes()));
            }
            log("  sprzętowe dekodery: " + hw);
        } catch (Throwable t) { log("  kodeki: " + t); }
        String[] klucze = { "eq", "bass", "treble", "middle", "balance", "fader", "loudness", "subwoofer", "sound_effect", "dsp", "audio_source", "source", "fm", "radio", "volume", "mcu", "amp", "channel", "mute", "beep" };
        for (String k : klucze) try { String v = am.getParameters(k); if (v != null && !v.isEmpty() && !v.equals(k + "=")) log("  parametr " + k + ": " + v); } catch (Throwable ignored) { }
    }

    // ------------------------------------------------------------------ Bluetooth
    private static void bluetooth(Context c) {
        postep("Sprawdzam Bluetooth (profile)");
        log("\n=== BLUETOOTH – PROFILE ===");
        BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
        if (ba == null) { log("  brak Bluetooth"); return; }
        log("  włączony: " + ba.isEnabled() + ", sparowanych: " + ba.getBondedDevices().size());
        int[][] prof = { { 2 }, { 11 }, { 12 }, { 16 }, { 17 }, { 18 }, { 5 }, { 1 } };
        String[] nazwy = { "A2DP", "A2DP SINK (muzyka z telefonu)", "AVRCP CONTROLLER (sterowanie)", "HFP CLIENT (rozmowy)", "PBAP CLIENT (kontakty)", "MAP CLIENT (SMS-y)", "PAN (internet)", "HEADSET" };
        for (int i = 0; i < prof.length; i++) {
            final int p = prof[i][0];
            final CountDownLatch l = new CountDownLatch(1);
            final String[] w = { "brak odpowiedzi" };
            try {
                boolean ok = ba.getProfileProxy(c, new BluetoothProfile.ServiceListener() {
                    @Override public void onServiceConnected(int pr, BluetoothProfile proxy) {
                        try { List<BluetoothDevice> d = proxy.getConnectedDevices(); w[0] = "JEST, połączonych " + d.size(); } catch (Throwable t) { w[0] = "JEST (" + t.getClass().getSimpleName() + ")"; }
                        try { ba.closeProfileProxy(pr, proxy); } catch (Throwable ignored) { }
                        l.countDown();
                    }
                    @Override public void onServiceDisconnected(int pr) { }
                }, p);
                if (!ok) w[0] = "radio nie ma tego profilu";
                else l.await(2, TimeUnit.SECONDS);
            } catch (Throwable t) { w[0] = t.getClass().getSimpleName(); }
            log("  " + nazwy[i] + ": " + w[0]);
        }
        Map<String, String> pr = Mozliwosci.wlasciwosci();
        for (Map.Entry<String, String> e : pr.entrySet()) if (e.getKey().matches("(?i).*(avrcp|a2dp|bluetooth|bt\\.).*") && !Diagnostyka.wrazliwe(e.getKey()))
            log("  [prop] " + e.getKey() + " = " + bezpieczny(e.getValue()));
    }

    // ------------------------------------------------------------------ odtwarzacze (sesje) – pełny opis
    private static void media(Context c) {
        log("\n=== ODTWARZACZE TERAZ (wszystko, co pokazują) ===");
        for (Map.Entry<String, String> e : sesje(c).entrySet()) log("  " + e.getKey() + " = " + e.getValue());
    }

    static Map<String, String> sesje(Context c) {
        Map<String, String> w = new TreeMap<>();
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            for (MediaController mc : m.getActiveSessions(new ComponentName(c, Sluchacz.class))) {
                String p = "sesja/" + mc.getPackageName();
                PlaybackState st = mc.getPlaybackState();
                w.put(p + "/stan", st == null ? "null" : st.getState() + " akcje 0x" + Long.toHexString(st.getActions()) + " poz " + st.getPosition());
                if (st != null && st.getExtras() != null) for (String k : st.getExtras().keySet()) w.put(p + "/stan." + k, bezpieczny(String.valueOf(st.getExtras().get(k))));
                if (st != null) for (PlaybackState.CustomAction a : st.getCustomActions()) w.put(p + "/akcja." + a.getAction(), String.valueOf(a.getName()));
                MediaMetadata md = mc.getMetadata();
                if (md != null) for (String k : md.keySet()) {
                    Object v;
                    try { v = md.getBitmap(k) != null ? "(obraz " + md.getBitmap(k).getWidth() + "×" + md.getBitmap(k).getHeight() + ")" : md.getText(k) != null ? md.getText(k) : md.getLong(k); }
                    catch (Throwable t) { v = "?"; }
                    w.put(p + "/" + k.replace("android.media.metadata.", ""), bezpieczny(String.valueOf(v)));
                }
                Bundle ex = mc.getExtras();
                if (ex != null) for (String k : ex.keySet()) w.put(p + "/extra." + k, bezpieczny(String.valueOf(ex.get(k))));
                List<android.media.session.MediaSession.QueueItem> q = mc.getQueue();
                if (q != null) w.put(p + "/kolejka", q.size() + (mc.getQueueTitle() == null ? "" : " „" + mc.getQueueTitle() + "”"));
            }
        } catch (Throwable t) { w.put("sesje", "BŁĄD " + t.getClass().getSimpleName()); }
        return w;
    }

    // ================================================================== migawki przed / po
    /** Stan grupy: odpowiedzi usług producenta, odtwarzacze, ustawienia, głośności. */
    static Map<String, String> migawka(Context c, String grupa) {
        Map<String, String> w = new TreeMap<>();
        for (Usluga u : USLUGI) {
            if (grupa != null && !grupa.equals(u.grupa)) continue;
            IBinder b = binder(c, u, 1500);
            if (b == null) continue;
            String d = deskryptor(b);
            Dex.Aidl a = d == null ? null : AIDL.get(d);
            if (a == null) { w.put(u.krotko(), "działa, " + d); continue; }
            for (Map.Entry<String, String> e : pytaj(b, d, a, null).entrySet()) w.put(u.krotko() + "." + e.getKey(), e.getValue());
        }
        w.putAll(sesje(c));
        for (Map.Entry<String, String> e : ustawienia(c).entrySet()) w.put("ust/" + e.getKey(), e.getValue());
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            w.put("dźwięk/muzyka", String.valueOf(am.getStreamVolume(AudioManager.STREAM_MUSIC)));
            w.put("dźwięk/tryb", String.valueOf(am.getMode()));
            w.put("dźwięk/gra", String.valueOf(am.isMusicActive()));
        } catch (Throwable ignored) { }
        return w;
    }

    static List<String> roznice(Map<String, String> a, Map<String, String> b) {
        List<String> w = new ArrayList<>();
        Set<String> k = new TreeSet<>(a.keySet());
        k.addAll(b.keySet());
        for (String x : k) {
            String p = a.get(x), q = b.get(x);
            if (p == null ? q == null : p.equals(q)) continue;
            if (x.endsWith("/stan") && p != null && q != null && p.replaceAll(" poz -?\\d+", "").equals(q.replaceAll(" poz -?\\d+", ""))) continue;
            w.add(x + ": " + (p == null ? "–" : p) + " → " + (q == null ? "–" : q));
        }
        return w;
    }

    /** Linia na ekran: bez długich prefiksów. */
    static String naEkran(String r) {
        String s = r.replace("sesja/", "").replace("ust/system/", "").replace("ust/global/", "").replace("ust/secure/", "")
                .replace("imotor.fmam/", "").replace("clw.vehicleinfos/", "").replace("ex.dabplayer.pad/", "");
        return s.length() > 110 ? s.substring(0, 110) + "…" : s;
    }

    // ------------------------------------------------------------------ nasłuch komunikatów znalezionych w kodzie
    private static BroadcastReceiver odbiornik;

    static void nasluch(Context c, boolean wl) {
        Context a = c.getApplicationContext();
        if (odbiornik != null) try { a.unregisterReceiver(odbiornik); } catch (Throwable ignored) { }
        odbiornik = null;
        if (!wl) return;
        IntentFilter f = new IntentFilter();
        synchronized (AKCJE) { for (String x : AKCJE) f.addAction(x); }
        if (f.countActions() == 0) return;
        odbiornik = new BroadcastReceiver() {
            final Map<String, Long> ost = new HashMap<>();
            @Override public void onReceive(Context cx, Intent i) {
                String ak = i.getAction();
                if (ak == null) return;
                long t = System.currentTimeMillis();
                Long o = ost.get(ak);
                if (o != null && t - o < 1500) return;
                ost.put(ak, t);
                StringBuilder s = new StringBuilder("KOMUNIKAT RADIA: ").append(ak);
                Bundle e = null;
                try { e = i.getExtras(); } catch (Throwable ignored) { }
                if (e != null) for (String k : e.keySet()) { Object v; try { v = e.get(k); } catch (Throwable x) { v = "?"; } s.append("  ").append(k).append('=').append(Mozliwosci.wartosc(k, v)); }
                Mozliwosci.zdarzenie(cx, s.toString());
                log("  " + s);
            }
        };
        try {
            if (Build.VERSION.SDK_INT >= 33) a.registerReceiver(odbiornik, f, Context.RECEIVER_EXPORTED); else a.registerReceiver(odbiornik, f);
            log("Nasłuch " + f.countActions() + " komunikatów znalezionych w kodzie radia");
        } catch (Throwable t) { log("Nasłuch komunikatów: " + t); }
        Mozliwosci.Rejestrator r = Mozliwosci.rej;
        if (r != null) r.testowy(true);
    }

    // ================================================================== mikrofon i mowa
    static volatile int poziom = 0;
    private static short[] nagranie;

    /** Nagrywa ms (w wątku) i zwraca opis: szczyt, średnia, czy cisza. */
    static String nagraj(Context c, long ms) {
        if (c.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return "brak zgody na mikrofon";
        int czest = 16000, min = AudioRecord.getMinBufferSize(czest, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord ar = null;
        try {
            AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
            int inni = am.getActiveRecordingConfigurations().size();
            ar = new AudioRecord(MediaRecorder.AudioSource.MIC, czest, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 4096) * 2);
            if (ar.getState() != AudioRecord.STATE_INITIALIZED) return "mikrofon się nie otworzył";
            short[] all = new short[(int) (czest * ms / 1000)];
            short[] buf = new short[1024];
            ar.startRecording();
            int poz = 0; long suma = 0; int szczyt = 0;
            while (poz < all.length) {
                int n = ar.read(buf, 0, Math.min(buf.length, all.length - poz));
                if (n <= 0) break;
                int lok = 0;
                for (int i = 0; i < n; i++) { int v = Math.abs(buf[i]); all[poz + i] = buf[i]; suma += v; if (v > szczyt) szczyt = v; if (v > lok) lok = v; }
                poz += n;
                poziom = lok;
            }
            ar.stop();
            poziom = 0;
            nagranie = java.util.Arrays.copyOf(all, poz);
            double db = szczyt == 0 ? -99 : 20 * Math.log10(szczyt / 32768.0);
            String w = String.format(Locale.ROOT, "nagrane %.1f s, szczyt %.0f dB, średnio %d%s, innych nagrywających: %d", poz / (double) czest, db,
                    poz == 0 ? 0 : suma / poz, szczyt < 200 ? " – PRAWIE CISZA" : "", inni);
            log("  MIKROFON: " + w);
            return w;
        } catch (Throwable t) { log("  MIKROFON: " + t); return "NIE – " + t.getClass().getSimpleName() + ": " + t.getMessage(); }
        finally { if (ar != null) try { ar.release(); } catch (Throwable ignored) { } }
    }

    static void odtworz() {
        short[] n = nagranie;
        if (n == null || n.length == 0) return;
        new Thread(() -> {
            AudioTrack at = null;
            try {
                at = new AudioTrack(AudioManager.STREAM_MUSIC, 16000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, n.length * 2, AudioTrack.MODE_STATIC);
                at.write(n, 0, n.length);
                at.play();
                Thread.sleep(n.length * 1000L / 16000 + 300);
            } catch (Throwable t) { log("  ODTWARZANIE: " + t); }
            finally { if (at != null) try { at.release(); } catch (Throwable ignored) { } }
        }, "odtworz").start();
    }

    private static SpeechRecognizer rozp;

    interface Wynik { void tekst(String s); }

    /** Rozpoznawanie mowy po polsku (na głównym wątku). */
    static volatile boolean mowaBezInternetu = true;
    static void sluchajMowy(Context c, Wynik w) {
        try {
            if (rozp != null) rozp.destroy();
            rozp = SpeechRecognizer.createSpeechRecognizer(c);
            final long t0 = System.currentTimeMillis();
            rozp.setRecognitionListener(new RecognitionListener() {
                @Override public void onReadyForSpeech(Bundle b) { log("  MOWA: gotowe do słuchania"); }
                @Override public void onBeginningOfSpeech() { }
                @Override public void onRmsChanged(float v) { poziom = (int) Math.max(0, v * 1500); }
                @Override public void onBufferReceived(byte[] b) { }
                @Override public void onEndOfSpeech() { poziom = 0; }
                @Override public void onError(int e) { poziom = 0; String s = "BŁĄD " + e + bladMowy(e); log("  MOWA: " + s); w.tekst(s); }
                @Override public void onResults(Bundle b) {
                    List<String> l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                    String s = l == null || l.isEmpty() ? "(nic)" : l.get(0);
                    log("  MOWA: „" + s + "” po " + Mozliwosci.sek(System.currentTimeMillis() - t0) + (l != null && l.size() > 1 ? ", inne: " + l.subList(1, Math.min(4, l.size())) : ""));
                    w.tekst(s);
                }
                @Override public void onPartialResults(Bundle b) { }
                @Override public void onEvent(int t, Bundle b) { }
            });
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pl-PL")
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
                    .putExtra("android.speech.extra.PREFER_OFFLINE", mowaBezInternetu);
            rozp.startListening(i);
        } catch (Throwable t) { log("  MOWA: " + t); w.tekst("NIE – " + t.getClass().getSimpleName()); }
    }

    private static String bladMowy(int e) {
        switch (e) {
            case SpeechRecognizer.ERROR_NETWORK: case SpeechRecognizer.ERROR_NETWORK_TIMEOUT: return " (internet)";
            case SpeechRecognizer.ERROR_AUDIO: return " (mikrofon)";
            case SpeechRecognizer.ERROR_NO_MATCH: return " (nic nie rozpoznano)";
            case SpeechRecognizer.ERROR_SPEECH_TIMEOUT: return " (cisza)";
            case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: return " (zgoda)";
            case SpeechRecognizer.ERROR_RECOGNIZER_BUSY: return " (zajęte – może PODOFO)";
            case SpeechRecognizer.ERROR_CLIENT: return " (klient)";
            case SpeechRecognizer.ERROR_SERVER: return " (serwer)";
            default: return "";
        }
    }

    static void koniecMowy() { if (rozp != null) try { rozp.destroy(); } catch (Throwable ignored) { } rozp = null; }

    // ================================================================== przeglądanie biblioteki (DAB+, iPhone)
    /** Przegląda usługę z listą (MediaBrowser) do 2 poziomów; czeka do ms. Wołać w osobnym wątku. */
    static String przegladaj(Context c, ComponentName cn, long ms) {
        final StringBuilder s = new StringBuilder();
        final CountDownLatch koniec = new CountDownLatch(1);
        final MediaBrowser[] mb = { null };
        final int[] czeka = { 0 };
        H.post(() -> {
            try {
                mb[0] = new MediaBrowser(c, cn, new MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        String root = mb[0].getRoot();
                        s.append("połączono, korzeń „").append(root).append("”\n");
                        lista(root, 0);
                    }
                    void lista(String id, int poziom) {
                        czeka[0]++;
                        mb[0].subscribe(id, new MediaBrowser.SubscriptionCallback() {
                            @Override public void onChildrenLoaded(String p, List<MediaBrowser.MediaItem> l) {
                                StringBuilder w = new StringBuilder();
                                for (int i = 0; i < poziom; i++) w.append("  ");
                                s.append(w).append("„").append(p).append("”: ").append(l.size()).append(" pozycji");
                                int n = 0;
                                for (MediaBrowser.MediaItem it : l) {
                                    if (n++ < 8) s.append(n == 1 ? " – " : "; ").append(bezpieczny(String.valueOf(it.getDescription().getTitle())))
                                            .append(it.isBrowsable() ? " [folder]" : "").append(it.isPlayable() ? " [graj]" : "")
                                            .append(it.getDescription().getIconBitmap() != null || it.getDescription().getIconUri() != null ? " [obrazek]" : "");
                                }
                                s.append('\n');
                                if (poziom < 1) { int k = 0; for (MediaBrowser.MediaItem it : l) if (it.isBrowsable() && k++ < 3) lista(it.getMediaId(), poziom + 1); }
                                if (--czeka[0] == 0) koniec.countDown();
                            }
                            @Override public void onError(String p) { s.append("„").append(p).append("”: BŁĄD listy\n"); if (--czeka[0] == 0) koniec.countDown(); }
                        });
                    }
                    @Override public void onConnectionFailed() { s.append("nie połączono\n"); koniec.countDown(); }
                    @Override public void onConnectionSuspended() { s.append("rozłączono\n"); }
                }, null);
                mb[0].connect();
            } catch (Throwable t) { s.append("BŁĄD ").append(t).append('\n'); koniec.countDown(); }
        });
        try { koniec.await(ms, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
        if (koniec.getCount() > 0) s.append("(nie wszystko przyszło w ").append(ms / 1000).append(" s)\n");
        H.post(() -> { try { if (mb[0] != null) mb[0].disconnect(); } catch (Throwable ignored) { } });
        String w = s.toString().trim();
        log("  LISTA " + cn.getPackageName() + ":\n    " + w.replace("\n", "\n    "));
        return w;
    }

    // ================================================================== telefon: odbieranie i rozłączanie przez X5
    static String odbierz(Context c) {
        try {
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            tm.acceptRingingCall();
            log("  TELEFON: X5 odbiera (acceptRingingCall)");
            return "ok";
        } catch (Throwable t) { log("  TELEFON odbierz: " + t); return "NIE – " + t.getClass().getSimpleName(); }
    }

    static String rozlaczRozmowe(Context c) {
        try {
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            boolean ok = Build.VERSION.SDK_INT >= 28 && tm.endCall();
            log("  TELEFON: X5 rozłącza (endCall) → " + ok);
            return ok ? "ok" : "nie rozłączyło";
        } catch (Throwable t) { log("  TELEFON rozłącz: " + t); return "NIE – " + t.getClass().getSimpleName(); }
    }

    /** 0 – nic, 2 – dzwoni (dzwonek albo połączenie bez trybu rozmowy), 1 – rozmowa trwa (tryb dźwięku „w rozmowie”). */
    static int stanTelefonu(Context c) {
        try {
            int tryb = ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode();
            if (tryb == AudioManager.MODE_IN_CALL || tryb == AudioManager.MODE_IN_COMMUNICATION) return 1;
            if (tryb == AudioManager.MODE_RINGTONE) return 2;
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            return tm.isInCall() ? 2 : 0;
        } catch (Throwable t) { return -1; }
    }

    static void koniec(Context c) {
        trwa = false;
        koniecMowy();
        rozlacz(c);
        nasluch(c, false);
        Mozliwosci.Rejestrator r = Mozliwosci.rej;
        if (r != null && !Mozliwosci.trwa(c)) r.testowy(false);
    }
}
