package pl.lewym90.x5zwiad;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.FeatureInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.XmlResourceParser;
import android.hardware.Sensor;
import android.hardware.SensorManager;
import android.location.LocationManager;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.media.audiofx.AudioEffect;
import android.net.Uri;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Environment;
import android.os.StatFs;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

import org.xmlpull.v1.XmlPullParser;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Zbiera informacje o radiu. Tylko CZYTA – niczego nie zmienia, nie instaluje i nie usuwa.
 */
final class Raport {

    interface Postep { void krok(String co); }

    /** Akcje z manifestów aplikacji producenta – później nasłuchujemy ich w teście przycisków. */
    static final TreeSet<String> AKCJE_PRODUCENTA = new TreeSet<>();

    private static final String NS = "http://schemas.android.com/apk/res/android";
    private static final String[] POMIN = {
            "com.google.", "com.android.vending", "com.android.providers.", "com.android.inputmethod",
            "com.android.cts", "com.android.internal", "com.android.theme.", "android.auto_generated",
            "com.android.overlay", "android.overlay"
    };
    private static final String[] WRAZLIWE = { "serial", "mac", "imei", "bdaddr", "ssid", "password", "token", "uuid", "account" };

    static String podsumowanie(Context c) {
        StringBuilder s = new StringBuilder();
        s.append("Android (prawdziwy): API ").append(Build.VERSION.SDK_INT).append(" = Android ").append(androidZApi(Build.VERSION.SDK_INT));
        s.append("\nAndroid (deklarowany): ").append(Build.VERSION.RELEASE);
        if (!Build.VERSION.RELEASE.startsWith(androidZApi(Build.VERSION.SDK_INT).split("[ .]")[0])) s.append("   <- wersja podana przez producenta nie zgadza się z prawdziwą");
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        s.append("\nRAM (prawdziwy): ").append(String.format(Locale.US, "%.2f GB", mi.totalMem / 1073741824.0));
        StatFs fs = new StatFs(Environment.getDataDirectory().getPath());
        s.append("\nPamięć na dane: ").append(String.format(Locale.US, "%.1f GB, wolne %.1f GB", fs.getTotalBytes() / 1e9, fs.getAvailableBytes() / 1e9));
        s.append("\nProcesor: ").append(Runtime.getRuntime().availableProcessors()).append(" rdzenie, ").append(plik("/proc/cpuinfo", "Hardware"))
                .append(" / ").append(Build.HARDWARE).append(" / ").append(Build.BOARD);
        DisplayMetrics dm = new DisplayMetrics();
        Display d = ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay();
        d.getRealMetrics(dm);
        s.append("\nEkran: ").append(dm.widthPixels).append("×").append(dm.heightPixels).append(", gęstość ").append(dm.densityDpi)
                .append(" dpi, ").append(Math.round(d.getRefreshRate())).append(" Hz");
        return s.toString();
    }

    static String pelny(Context c, Postep p) {
        StringBuilder s = new StringBuilder();
        p.krok("System");
        s.append("=== URZĄDZENIE ===\n");
        s.append(podsumowanie(c)).append('\n');
        s.append("Producent/model: ").append(Build.MANUFACTURER).append(" / ").append(Build.MODEL).append(" / ").append(Build.DEVICE).append(" / ").append(Build.PRODUCT).append('\n');
        s.append("Fingerprint: ").append(Build.FINGERPRINT).append('\n');
        s.append("Kompilacja: ").append(Build.DISPLAY).append(", poprawki: ").append(Build.VERSION.SECURITY_PATCH).append('\n');
        s.append("ABI: ").append(String.join(",", Build.SUPPORTED_ABIS)).append('\n');
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        s.append("Limit pamięci na aplikację: ").append(am.getMemoryClass()).append(" MB (duża: ").append(am.getLargeMemoryClass())
                .append(" MB), słabe urządzenie: ").append(am.isLowRamDevice()).append('\n');

        p.krok("Procesor i grafika");
        s.append("\n=== PROCESOR ===\n");
        for (int i = 0; i < Runtime.getRuntime().availableProcessors(); i++) {
            String f = czytaj("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq").trim();
            String mhz; try { mhz = (Long.parseLong(f) / 1000) + " MHz"; } catch (Throwable t) { mhz = "?"; }
            s.append("cpu").append(i).append(" max: ").append(mhz).append('\n');
        }
        s.append(pierwsze(czytaj("/proc/cpuinfo"), 30)).append('\n');
        s.append(pierwsze(czytaj("/proc/meminfo"), 6)).append('\n');
        s.append("GPU: ").append(gpu()).append('\n');

        p.krok("Ustawienia systemu (getprop)");
        s.append("\n=== WŁAŚCIWOŚCI SYSTEMU (bez numerów seryjnych i adresów) ===\n");
        for (String l : wykonaj("getprop").split("\n")) {
            String m = l.toLowerCase(Locale.ROOT);
            boolean wraz = false;
            for (String w : WRAZLIWE) if (m.contains(w)) { wraz = true; break; }
            if (!wraz && !l.trim().isEmpty()) s.append(l).append('\n');
        }

        p.krok("Funkcje sprzętu");
        PackageManager pm = c.getPackageManager();
        s.append("\n=== FUNKCJE SPRZĘTU ===\n");
        List<String> f = new ArrayList<>();
        for (FeatureInfo fi : pm.getSystemAvailableFeatures()) if (fi.name != null) f.add(fi.name);
        Collections.sort(f);
        s.append(String.join("\n", f)).append('\n');

        p.krok("Czujniki i GPS");
        s.append("\n=== GPS I CZUJNIKI ===\n");
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        s.append("Dostawcy położenia: ").append(lm.getAllProviders()).append('\n');
        if (Build.VERSION.SDK_INT >= 28) s.append("GPS: ").append(lm.getGnssHardwareModelName()).append(", rok ").append(lm.getGnssYearOfHardware()).append('\n');
        SensorManager sm = (SensorManager) c.getSystemService(Context.SENSOR_SERVICE);
        for (Sensor se : sm.getSensorList(Sensor.TYPE_ALL)) s.append("czujnik: ").append(se.getName()).append(" (").append(se.getStringType()).append(")\n");

        p.krok("Dźwięk");
        s.append("\n=== DŹWIĘK ===\n");
        AudioManager au = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        s.append("Częstotliwość wyjścia: ").append(au.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE))
                .append(" Hz, bufor: ").append(au.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)).append('\n');
        for (int st : new int[]{AudioManager.STREAM_MUSIC, AudioManager.STREAM_VOICE_CALL, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_ALARM})
            s.append("strumień ").append(st).append(": głośność ").append(au.getStreamVolume(st)).append('/').append(au.getStreamMaxVolume(st)).append('\n');
        for (AudioDeviceInfo ad : au.getDevices(AudioManager.GET_DEVICES_ALL))
            s.append("urządzenie audio: ").append(ad.isSink() ? "wyjście " : "wejście ").append("typ ").append(ad.getType()).append(" ").append(ad.getProductName()).append('\n');
        try {
            for (AudioEffect.Descriptor e : AudioEffect.queryEffects())
                s.append("efekt: ").append(e.name).append(" / ").append(e.implementor).append('\n');
        } catch (Throwable t) { s.append("efekty: błąd ").append(t).append('\n'); }

        p.krok("Kto obsługuje co");
        s.append("\n=== KTO OBSŁUGUJE CO ===\n");
        s.append(kto(pm, "Ekran główny (launcher)", new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), true));
        s.append(kto(pm, "Korektor (panel efektów audio)", new Intent("android.media.action.DISPLAY_AUDIO_EFFECT_CONTROL_PANEL"), true));
        s.append(kto(pm, "Mapy (geo:)", new Intent(Intent.ACTION_VIEW, Uri.parse("geo:52.2,21.0")), true));
        s.append(kto(pm, "Muzyka", new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), true));
        s.append(kto(pm, "Przyciski multimediów (odbiorniki)", new Intent(Intent.ACTION_MEDIA_BUTTON), false));
        s.append(ktoUslugi(pm, "Usługi muzyczne (MediaBrowserService)", new Intent("android.media.browse.MediaBrowserService")));
        s.append(kto(pm, "Przeglądarka", new Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), true));

        p.krok("Aplikacje");
        s.append("\n=== APLIKACJE ===\n");
        List<PackageInfo> pakiety = pm.getInstalledPackages(0);
        Collections.sort(pakiety, (a, b) -> a.packageName.compareTo(b.packageName));
        for (PackageInfo pi : pakiety) {
            ApplicationInfo ai = pi.applicationInfo;
            boolean sys = ai != null && (ai.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
            Intent start = pm.getLaunchIntentForPackage(pi.packageName);
            s.append(sys ? "[sys] " : "[uż.] ").append(pi.packageName).append("  ").append(ai != null ? pm.getApplicationLabel(ai) : "")
                    .append("  v").append(pi.versionName).append(start != null ? "  (ma ikonę)" : "")
                    .append(ai != null && !ai.enabled ? "  WYŁĄCZONA" : "").append('\n');
        }

        s.append("\n=== SKŁADNIKI I AKCJE APLIKACJI PRODUCENTA ===\n");
        int n = 0;
        for (PackageInfo pi : pakiety) {
            if (pomin(pi.packageName)) continue;
            n++;
            if (n % 5 == 0) p.krok("Aplikacje producenta: " + n);
            String m = manifest(c, pi.packageName);
            if (!m.isEmpty()) s.append("# ").append(pi.packageName).append('\n').append(m);
        }
        s.append("\nRazem akcji do nasłuchu w teście przycisków: ").append(AKCJE_PRODUCENTA.size()).append('\n');
        return s.toString();
    }

    private static boolean pomin(String pkg) {
        for (String x : POMIN) if (pkg.startsWith(x)) return true;
        return pkg.equals("android");
    }

    /** Czyta binarny AndroidManifest innej aplikacji (publiczne API, bez uprawnień specjalnych). */
    private static String manifest(Context c, String pkg) {
        StringBuilder s = new StringBuilder();
        try {
            Context pc = c.createPackageContext(pkg, 0);
            XmlResourceParser x = pc.getAssets().openXmlResourceParser("AndroidManifest.xml");
            String skladnik = null, typ = null;
            List<String> akcje = new ArrayList<>();
            int ev;
            while ((ev = x.next()) != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    String t = x.getName();
                    if (t.equals("activity") || t.equals("activity-alias") || t.equals("service") || t.equals("receiver") || t.equals("provider")) {
                        typ = t; skladnik = x.getAttributeValue(NS, "name"); akcje.clear();
                        if (t.equals("provider")) { String a = x.getAttributeValue(NS, "authorities"); if (a != null) akcje.add("authority=" + a); }
                    } else if (t.equals("action") && skladnik != null) {
                        String a = x.getAttributeValue(NS, "name");
                        if (a != null) { akcje.add(a); if (!a.startsWith("android.")) AKCJE_PRODUCENTA.add(a); }
                    } else if (t.equals("uses-permission") && skladnik == null) {
                        String a = x.getAttributeValue(NS, "name");
                        if (a != null && !a.startsWith("android.permission.")) s.append("  uprawnienie: ").append(a).append('\n');
                    }
                } else if (ev == XmlPullParser.END_TAG && typ != null && x.getName().equals(typ)) {
                    s.append("  ").append(typ).append(' ').append(skladnik);
                    if (!akcje.isEmpty()) s.append("  <- ").append(String.join(", ", akcje));
                    s.append('\n');
                    typ = null; skladnik = null;
                }
            }
            x.close();
        } catch (Throwable t) {
            s.append("  (nie udało się odczytać: ").append(t.getClass().getSimpleName()).append(")\n");
        }
        return s.toString();
    }

    private static String kto(PackageManager pm, String nazwa, Intent i, boolean aktywnosci) {
        StringBuilder s = new StringBuilder(nazwa).append(":\n");
        List<ResolveInfo> l = aktywnosci ? pm.queryIntentActivities(i, PackageManager.MATCH_ALL) : pm.queryBroadcastReceivers(i, 0);
        if (l.isEmpty()) s.append("  (brak)\n");
        for (ResolveInfo r : l) {
            String pkg = r.activityInfo != null ? r.activityInfo.packageName + "/" + r.activityInfo.name : String.valueOf(r);
            s.append("  ").append(pkg).append('\n');
        }
        return s.toString();
    }

    private static String ktoUslugi(PackageManager pm, String nazwa, Intent i) {
        StringBuilder s = new StringBuilder(nazwa).append(":\n");
        List<ResolveInfo> l = pm.queryIntentServices(i, 0);
        if (l.isEmpty()) s.append("  (brak)\n");
        for (ResolveInfo r : l) s.append("  ").append(new ComponentName(r.serviceInfo.packageName, r.serviceInfo.name).flattenToShortString()).append('\n');
        return s.toString();
    }

    static String androidZApi(int api) {
        Map<Integer, String> m = new LinkedHashMap<>();
        m.put(24, "7.0"); m.put(25, "7.1"); m.put(26, "8.0"); m.put(27, "8.1"); m.put(28, "9"); m.put(29, "10"); m.put(30, "11");
        m.put(31, "12"); m.put(32, "12L"); m.put(33, "13"); m.put(34, "14"); m.put(35, "15"); m.put(36, "16");
        String v = m.get(api);
        return v != null ? v : "? (API " + api + ")";
    }

    private static String gpu() {
        try {
            EGLDisplay d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] v = new int[2];
            EGL14.eglInitialize(d, v, 0, v, 1);
            EGLConfig[] cf = new EGLConfig[1];
            int[] n = new int[1];
            EGL14.eglChooseConfig(d, new int[]{EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE}, 0, cf, 0, 1, n, 0);
            EGLContext ctx = EGL14.eglCreateContext(d, cf[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
            EGLSurface sf = EGL14.eglCreatePbufferSurface(d, cf[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            EGL14.eglMakeCurrent(d, sf, sf, ctx);
            String r = GLES20.glGetString(GLES20.GL_RENDERER) + " / " + GLES20.glGetString(GLES20.GL_VENDOR) + " / " + GLES20.glGetString(GLES20.GL_VERSION);
            EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
            EGL14.eglDestroySurface(d, sf);
            EGL14.eglDestroyContext(d, ctx);
            EGL14.eglTerminate(d);
            return r;
        } catch (Throwable t) { return "nie udało się odczytać (" + t.getClass().getSimpleName() + ")"; }
    }

    static String czytaj(String sciezka) {
        File f = new File(sciezka);
        StringBuilder s = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
            String l; while ((l = r.readLine()) != null) s.append(l).append('\n');
        } catch (Throwable t) { /* brak dostępu */ }
        return s.toString();
    }

    private static String plik(String sciezka, String klucz) {
        for (String l : czytaj(sciezka).split("\n")) if (l.startsWith(klucz)) { int i = l.indexOf(':'); return i > 0 ? l.substring(i + 1).trim() : l; }
        return "?";
    }

    private static String pierwsze(String t, int n) {
        String[] l = t.split("\n");
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < Math.min(n, l.length); i++) s.append(l[i]).append('\n');
        return s.toString();
    }

    static String wykonaj(String cmd) {
        StringBuilder s = new StringBuilder();
        try {
            Process pr = Runtime.getRuntime().exec(cmd);
            try (BufferedReader r = new BufferedReader(new InputStreamReader(pr.getInputStream()))) {
                String l; while ((l = r.readLine()) != null) s.append(l).append('\n');
            }
            pr.waitFor();
        } catch (Throwable t) { s.append("(błąd: ").append(t).append(")\n"); }
        return s.toString();
    }

    private Raport() {}
}
