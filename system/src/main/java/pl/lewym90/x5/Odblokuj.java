package pl.lewym90.x5;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Rect;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.provider.Settings;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.muntashirakon.adb.AdbConnection;
import io.github.muntashirakon.adb.AdbStream;
import io.github.muntashirakon.adb.PairingConnectionCtx;

/**
 * Jednorazowa zgoda na zmianę dźwięku radia (WRITE_SECURE_SETTINGS). Usługa dźwięku radia odrzuca bez niej każdą zmianę
 * (raport 22.12). Zgodę daje sam Android przez „Debugowanie bezprzewodowe”: X5 łączy się z radiem, na którym działa,
 * wykonuje JEDNO polecenie „pm grant” dla siebie i wyłącza debugowanie. Bez roota, bez zmian w systemie.
 */
final class Odblokuj {
    static final String ZGODA = Manifest.permission.WRITE_SECURE_SETTINGS;
    static final String P_PROG = "odbl_programista_byl";   // czy opcje programisty były włączone, zanim zaczęliśmy

    /** Co kierowca ma teraz zrobić. */
    static final int WIFI = 0, PROGRAMISTA = 1, DEBUGOWANIE = 2, PAROWANIE = 3, LACZE = 4, GOTOWE = 5;

    static volatile boolean aktywne = false;     // X5 prowadzi przez ustawienia (karta na dole, czytanie kodu z okna)
    static volatile boolean lacze = false;
    static volatile String blad = null;
    static volatile String kodReczny = null;
    private static volatile String kodUzyty = "";
    private static volatile int portLaczenia = 0;
    private static volatile boolean sparowane = false;

    private Odblokuj() { }

    static boolean jest(Context c) { return c.checkSelfPermission(ZGODA) == PackageManager.PERMISSION_GRANTED; }

    static int globalne(Context c, String k) { try { return Settings.Global.getInt(c.getContentResolver(), k, 0); } catch (Throwable t) { return 0; } }
    static boolean programista(Context c) { return globalne(c, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) == 1; }
    static boolean debugowanie(Context c) { return globalne(c, "adb_wifi_enabled") == 1; }

    /** Debugowanie bezprzewodowe działa tylko, gdy radio jest połączone z Wi-Fi (np. hotspotem iPhone'a). */
    static boolean wifi(Context c) {
        try {
            ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : m.getAllNetworks()) { NetworkCapabilities k = m.getNetworkCapabilities(n); if (k != null && k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return true; }
        } catch (Throwable ignored) { }
        return false;
    }

    static int krok(Context c) {
        if (jest(c)) return GOTOWE;
        if (lacze) return LACZE;
        if (!wifi(c)) return WIFI;
        if (!programista(c)) return PROGRAMISTA;
        if (!debugowanie(c)) return DEBUGOWANIE;
        return PAROWANIE;
    }

    static void zacznij(Context c) {
        if (!Motyw.prefs(c).contains(P_PROG)) Motyw.prefs(c).edit().putBoolean(P_PROG, programista(c)).apply();
        blad = null; kodReczny = null; kodUzyty = ""; portLaczenia = 0; sparowane = false;
        aktywne = true;
        Sterowanie.log("  odblokowanie: Wi-Fi " + wifi(c) + ", opcje programisty " + programista(c) + ", debugowanie bezprzewodowe " + debugowanie(c));
    }

    static void przerwij() { aktywne = false; }

    // ================================================================== okno parowania: kod i port z ekranu
    static final class Okno { String kod; int port; int portGlowny; }

    private static final Pattern KOD = Pattern.compile("\\d{3}[ \\u00A0]?\\d{3}"), ADRES = Pattern.compile("(?:\\d{1,3}(?:\\.\\d{1,3}){3}|\\[[0-9a-fA-F:]+])\\s*:\\s*(\\d{4,5})");

    /** Z napisów na ekranie ustawień: sześć cyfr kodu i port za adresem. Kod jest tylko w okienku parowania. */
    static Okno zNapisow(List<String> napisy) {
        Okno o = new Okno();
        for (String s : napisy) { String t = s.trim(); if (KOD.matcher(t).matches()) o.kod = t.replaceAll("\\D", ""); }
        for (String s : napisy) {
            Matcher m = ADRES.matcher(s);
            while (m.find()) { int p = Integer.parseInt(m.group(1)); if (p > 1023 && p < 65536) { if (o.kod != null) o.port = p; else o.portGlowny = p; } }
        }
        return o;
    }

    private static void zbierz(AccessibilityNodeInfo n, List<String> l, int gleb) {
        if (n == null || gleb > 30 || l.size() > 400) return;
        if (n.getText() != null) l.add(n.getText().toString());
        for (int i = 0; i < n.getChildCount(); i++) zbierz(n.getChild(i), l, gleb + 1);
    }

    /** Napisy z okien Ustawień Androida (tylko w czasie odblokowania). Okienko parowania jest osobnym oknem – czytamy je samo. */
    static Okno czytajEkran() {
        Klawisze k = Klawisze.ja;
        Okno w = new Okno();
        if (k == null || !aktywne) return w;
        try {
            for (AccessibilityWindowInfo o : k.getWindows()) {
                AccessibilityNodeInfo n = o.getRoot();
                if (n == null || n.getPackageName() == null || !n.getPackageName().toString().contains("settings")) continue;
                List<String> l = new ArrayList<>();
                zbierz(n, l, 0);
                Okno x = zNapisow(l);
                if (x.kod != null) { w.kod = x.kod; w.port = x.port; }
                if (x.portGlowny > 0) w.portGlowny = x.portGlowny;
            }
        } catch (Throwable t) { Sterowanie.log("  okno parowania: " + t.getClass().getSimpleName()); }
        return w;
    }

    /** Co sekundę w czasie odblokowania: gdy na ekranie jest kod (albo kierowca go wpisał) – paruje, łączy i nadaje zgodę. */
    static void tik(Context c, Runnable poZmianie) {
        if (!aktywne || lacze) return;
        if (jest(c)) { aktywne = false; poZmianie.run(); return; }
        if (!debugowanie(c)) return;
        Okno o = czytajEkran();
        if (o.portGlowny > 0) portLaczenia = o.portGlowny;
        String kod = kodReczny != null ? kodReczny : o.kod;
        if (kod == null || kod.equals(kodUzyty)) return;
        kodUzyty = kod; kodReczny = null;
        final Context a = c.getApplicationContext();
        final int port = o.port;
        lacze = true; blad = null;
        poZmianie.run();
        new Thread(() -> {
            String b;
            try { b = wykonaj(a, kod, port); } catch (Throwable t) { b = opis(t); }
            blad = b; lacze = false;
            if (b == null) aktywne = false;
            Sterowanie.log("  odblokowanie: " + (b == null ? "ZGODA JEST ✓" : "nie udało się – " + b));
            Sterowanie.H.post(poZmianie);
        }, "odblokuj").start();
    }

    private static String opis(Throwable t) { return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage()); }

    // ================================================================== parowanie i polecenie
    /** null = udało się; inaczej powód po polsku. */
    static String wykonaj(Context c, String kod, int portParowania) throws Exception {
        long t0 = System.currentTimeMillis();
        Klucz k = klucz(c);
        String ip = adresWifi(c);
        if (!sparowane) {
            Set<Integer> porty = new LinkedHashSet<>();
            if (portParowania > 0) porty.add(portParowania);
            else { porty.addAll(mdns(c, "_adb-tls-pairing._tcp", 4000)); if (porty.isEmpty()) porty.addAll(otwarte("127.0.0.1", 32768, 60999)); }
            Sterowanie.log("  parowanie: porty " + porty.size() + (portParowania > 0 ? " (z ekranu)" : ""));
            String b = "nie znalazłem okienka parowania – czy jest otwarte?";
            for (int p : porty) {
                for (String host : new String[] { "127.0.0.1", ip }) {
                    if (host == null || sparowane) continue;
                    try { paruj(host, p, kod, k); sparowane = true; }
                    catch (Throwable t) { b = "radio nie przyjęło kodu"; Sterowanie.log("  parowanie: " + opis(t)); }
                }
                if (sparowane) break;
            }
            if (!sparowane) return b;
            Sterowanie.log("  sparowane po " + (System.currentTimeMillis() - t0) + " ms");
        }
        Set<Integer> porty = new LinkedHashSet<>();
        if (portLaczenia > 0) porty.add(portLaczenia);
        for (int proba = 0; proba < 3; proba++) {
            if (proba == 1 || porty.isEmpty()) porty.addAll(mdns(c, "_adb-tls-connect._tcp", 4000));
            if (proba == 2) porty.addAll(otwarte("127.0.0.1", 32768, 60999));
            for (int p : porty) for (String host : new String[] { "127.0.0.1", ip }) {
                if (host == null) continue;
                try {
                    String w = polecenie(host, p, k, "pm grant " + c.getPackageName() + " " + ZGODA);
                    Sterowanie.log("  pm grant: " + (w.isEmpty() ? "bez uwag" : w));
                    for (int i = 0; i < 20 && !jest(c); i++) Thread.sleep(100);
                    if (jest(c)) { posprzataj(c); return null; }
                    return "radio nie dało zgody" + (w.isEmpty() ? "" : " (" + w + ")");
                } catch (Throwable t) { Sterowanie.log("  łączenie: " + opis(t)); }
            }
        }
        return "sparowane, ale radio nie przyjęło połączenia";
    }

    /** Debugowanie było potrzebne na chwilę – X5 je wyłącza, a opcje programisty zostawia tak, jak były. */
    static void posprzataj(Context c) {
        try {
            Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", 0);
            if (!Motyw.prefs(c).getBoolean(P_PROG, true)) Settings.Global.putInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0);
        } catch (Throwable t) { Sterowanie.log("  sprzątanie po odblokowaniu: " + opis(t)); }
        Sterowanie.log("  debugowanie bezprzewodowe wyłączone: " + !debugowanie(c) + ", opcje programisty: " + programista(c));
    }

    static void paruj(String host, int port, String kod, Klucz k) throws Exception {
        final PairingConnectionCtx p = new PairingConnectionCtx(host, port, kod.getBytes(StandardCharsets.UTF_8), k.prywatny, k.cert, "X5System");
        ograniczony(() -> { try { p.start(); return null; } finally { p.close(); } }, 15);
    }

    static String polecenie(String host, int port, Klucz k, String cmd) throws Exception {
        return ograniczony(() -> {
            try (AdbConnection a = AdbConnection.create(host, port, k.prywatny, k.cert)) {
                if (!a.connect(10, TimeUnit.SECONDS, true)) throw new java.io.IOException("brak połączenia");
                AdbStream s = a.open("shell:" + cmd + " 2>&1; echo KONIEC");
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                try { for (int n; (n = s.read(b, 0, b.length)) >= 0; ) { o.write(b, 0, n); if (o.toString("UTF-8").contains("KONIEC")) break; } }
                catch (java.io.IOException e) { if (o.size() == 0) throw e; }   // radio zamknęło strumień po wykonaniu
                return o.toString("UTF-8").replace("KONIEC", "").trim();
            }
        }, 20);
    }

    private static <T> T ograniczony(java.util.concurrent.Callable<T> z, int sek) throws Exception {
        ExecutorService e = Executors.newSingleThreadExecutor();
        try { return e.submit(z).get(sek, TimeUnit.SECONDS); }
        catch (java.util.concurrent.ExecutionException x) { throw x.getCause() instanceof Exception ? (Exception) x.getCause() : x; }
        finally { e.shutdownNow(); }
    }

    // ================================================================== szukanie portów
    private static String adresWifi(Context c) {
        try {
            ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            for (Network n : m.getAllNetworks()) {
                NetworkCapabilities k = m.getNetworkCapabilities(n);
                if (k == null || !k.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) continue;
                for (LinkAddress l : m.getLinkProperties(n).getLinkAddresses()) if (l.getAddress() instanceof java.net.Inet4Address) return l.getAddress().getHostAddress();
            }
        } catch (Throwable ignored) { }
        return null;
    }

    /** Porty ogłaszane w sieci przez to radio (inne urządzenia w hotspocie pomijamy – łączymy się tylko z 127.0.0.1 i własnym adresem). */
    private static List<Integer> mdns(Context c, String typ, long ms) {
        final List<Integer> w = Collections.synchronizedList(new ArrayList<>());
        final String moj = adresWifi(c);
        NsdManager.DiscoveryListener l = null;
        NsdManager n = null;
        try {
            final NsdManager m = n = (NsdManager) c.getSystemService(Context.NSD_SERVICE);
            l = new NsdManager.DiscoveryListener() {
                @Override public void onServiceFound(NsdServiceInfo i) {
                    try {
                        m.resolveService(i, new NsdManager.ResolveListener() {
                            @Override public void onServiceResolved(NsdServiceInfo r) { if (moj == null || r.getHost() == null || moj.equals(r.getHost().getHostAddress())) w.add(r.getPort()); }
                            @Override public void onResolveFailed(NsdServiceInfo r, int e) { }
                        });
                    } catch (Throwable ignored) { }
                }
                @Override public void onServiceLost(NsdServiceInfo i) { }
                @Override public void onDiscoveryStarted(String s) { }
                @Override public void onDiscoveryStopped(String s) { }
                @Override public void onStartDiscoveryFailed(String s, int e) { }
                @Override public void onStopDiscoveryFailed(String s, int e) { }
            };
            m.discoverServices(typ, NsdManager.PROTOCOL_DNS_SD, l);
            long t = System.currentTimeMillis();
            while (w.isEmpty() && System.currentTimeMillis() - t < ms) Thread.sleep(100);
        } catch (Throwable t) { Sterowanie.log("  szukanie w sieci: " + t.getClass().getSimpleName()); }
        finally { if (n != null && l != null) try { n.stopServiceDiscovery(l); } catch (Throwable ignored) { } }
        return new ArrayList<>(w);
    }

    /** Ostatnia droga: otwarte porty samego radia (tylko 127.0.0.1). */
    static List<Integer> otwarte(String host, int od, int dok) {
        final List<Integer> w = Collections.synchronizedList(new ArrayList<>());
        ExecutorService e = Executors.newFixedThreadPool(24);
        for (int p = od; p <= dok; p++) {
            final int port = p;
            e.execute(() -> { try (Socket s = new Socket()) { s.connect(new InetSocketAddress(host, port), 300); w.add(port); } catch (Throwable ignored) { } });
        }
        e.shutdown();
        try { e.awaitTermination(30, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        e.shutdownNow();
        Collections.sort(w);
        return new ArrayList<>(w);
    }

    // ================================================================== klucz X5 (powstaje w radiu, nigdzie nie wychodzi)
    static final class Klucz { PrivateKey prywatny; Certificate cert; }

    static synchronized Klucz klucz(Context c) throws Exception {
        File fk = new File(c.getFilesDir(), "adb-klucz"), fc = new File(c.getFilesDir(), "adb-cert");
        CertificateFactory cf = CertificateFactory.getInstance("X.509");
        Klucz k = new Klucz();
        if (fk.exists() && fc.exists()) try {
            k.prywatny = KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(plik(fk)));
            k.cert = cf.generateCertificate(new ByteArrayInputStream(plik(fc)));
            return k;
        } catch (Throwable ignored) { }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(2048);
        java.security.KeyPair p = g.generateKeyPair();
        byte[] der = certyfikat(p);
        k.prywatny = p.getPrivate();
        k.cert = cf.generateCertificate(new ByteArrayInputStream(der));
        zapisz(fk, p.getPrivate().getEncoded()); zapisz(fc, der);
        return k;
    }

    private static byte[] plik(File f) throws Exception { try (FileInputStream i = new FileInputStream(f)) { return Badanie.wszystko(i, (int) f.length()); } }
    private static void zapisz(File f, byte[] b) throws Exception { try (FileOutputStream o = new FileOutputStream(f)) { o.write(b); } }

    /** Najprostszy certyfikat X.509 podpisany samym sobą (Android nie ma do tego publicznej klasy). */
    static byte[] certyfikat(java.security.KeyPair p) throws Exception {
        byte[] alg = der(0x30, der(0x06, new byte[] { 0x2A, (byte) 0x86, 0x48, (byte) 0x86, (byte) 0xF7, 0x0D, 0x01, 0x01, 0x0B }), der(0x05));   // sha256WithRSA
        byte[] nazwa = der(0x30, der(0x31, der(0x30, der(0x06, new byte[] { 0x55, 0x04, 0x03 }), der(0x0C, "X5System".getBytes(StandardCharsets.UTF_8)))));
        byte[] waznosc = der(0x30, der(0x17, "200101000000Z".getBytes(StandardCharsets.US_ASCII)), der(0x17, "491231235959Z".getBytes(StandardCharsets.US_ASCII)));
        byte[] tbs = der(0x30, der(0xA0, der(0x02, new byte[] { 2 })), der(0x02, BigInteger.valueOf(System.currentTimeMillis()).toByteArray()), alg, nazwa, waznosc, nazwa, p.getPublic().getEncoded());
        Signature s = Signature.getInstance("SHA256withRSA");
        s.initSign(p.getPrivate()); s.update(tbs);
        byte[] podpis = s.sign(), z = new byte[podpis.length + 1];
        System.arraycopy(podpis, 0, z, 1, podpis.length);
        return der(0x30, tbs, alg, der(0x03, z));
    }

    private static byte[] der(int typ, byte[]... czesci) {
        ByteArrayOutputStream t = new ByteArrayOutputStream(), o = new ByteArrayOutputStream();
        for (byte[] c : czesci) t.write(c, 0, c.length);
        int n = t.size();
        o.write(typ);
        if (n < 128) o.write(n); else if (n < 256) { o.write(0x81); o.write(n); } else { o.write(0x82); o.write(n >> 8); o.write(n & 255); }
        o.write(t.toByteArray(), 0, n);
        return o.toByteArray();
    }
}
