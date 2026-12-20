package pl.lewym90.x5;

import android.Manifest;
import android.app.ActivityManager;
import android.app.role.RoleManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.location.GnssStatus;
import android.location.LocationManager;
import android.media.MediaMetadata;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.telecom.PhoneAccountHandle;
import android.telecom.TelecomManager;

import java.io.File;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Dodatkowe testy (wersja 1.1): ekran główny, uruchamianie aplikacji producenta, telefon, DAB, sieć, GPS, nakładki, klawisze w tle. */
final class DiagDodatki {
    static boolean pominDab = false;   // tylko w teście na komputerze (symulator nie ma usługi DAB)

    static String statyczne(Context c, Diagnostyka.Log log) {
        StringBuilder s = new StringBuilder();
        PackageManager pm = c.getPackageManager();

        log.dopisz("Ekran główny…");
        s.append("\n=== EKRAN GŁÓWNY (HOME) ===\n");
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ResolveInfo dom = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        s.append("Domyślny teraz: ").append(dom == null || dom.activityInfo == null ? "brak" : dom.activityInfo.packageName + "/" + dom.activityInfo.name).append('\n');
        for (ResolveInfo r : pm.queryIntentActivities(home, 0)) s.append("  kandydat: ").append(r.activityInfo.packageName).append('/').append(r.activityInfo.name).append('\n');
        if (Build.VERSION.SDK_INT >= 29) try {
            RoleManager rm = (RoleManager) c.getSystemService(Context.ROLE_SERVICE);
            s.append("Rola HOME dostępna: ").append(rm.isRoleAvailable(RoleManager.ROLE_HOME)).append(", rola DIALER: ").append(rm.isRoleAvailable(RoleManager.ROLE_DIALER)).append('\n');
        } catch (Throwable t) { s.append("RoleManager: ").append(t).append('\n'); }

        log.dopisz("Aplikacje producenta do otwierania…");
        s.append("\n=== CZY DA SIĘ OTWORZYĆ (bez otwierania) ===\n");
        Object[][] cele = {
                { "CarPlay (CarLetter)", pm.getLaunchIntentForPackage("com.carletter.car") },
                { "Radio FM", pm.getLaunchIntentForPackage("com.imotor.fmam") },
                { "DAB+", pm.getLaunchIntentForPackage("com.ex.dabplayer.pad") },
                { "BT Telefon", pm.getLaunchIntentForPackage("com.imotor.contacts") },
                { "Muzyka BT producenta", pm.getLaunchIntentForPackage("com.imotor.btmusic") },
                { "Korektor (akcja)", new Intent("com.imotor.settings.SOUND_SETTINGS") },
                { "Auto: informacje", new Intent().setComponent(new ComponentName("com.clw.vehicleinfos", "com.clw.vehicleinfos.VehicleInfos")) },
                { "Auto: drzwi", new Intent().setComponent(new ComponentName("com.clw.vehicleinfos", "com.clw.vehicleinfos.Door")) },
                { "Auto: oryginalne info", new Intent().setComponent(new ComponentName("com.clw.vehicleinfos", "com.clw.vehicleinfos.OriginalVehicleInfos")) },
                { "Auto: kompas", new Intent().setComponent(new ComponentName("com.clw.vehicleinfos", "com.clw.vehicleinfos.Compass")) },
                { "Kierownica (SWC)", pm.getLaunchIntentForPackage("com.imotor.steerwheel") },
                { "Kierownica: ustawienia", new Intent().setComponent(new ComponentName("com.imotor.steerwheel", "com.imotor.steerwheel.SettingsActivity")) },
                { "Kamera cofania", pm.getLaunchIntentForPackage("com.imotor.backcar") },
                { "Wybieranie numeru (DIAL)", new Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")) },
                { "Dzwonienie (CALL)", new Intent(Intent.ACTION_CALL, Uri.parse("tel:123")) },
                { "Nawigacja Google (google.navigation:)", new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=Lublin")) },
                { "Mapa (geo:)", new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=Lublin")) },
        };
        for (Object[] x : cele) {
            Intent i = (Intent) x[1];
            String w;
            if (i == null) w = "brak";
            else {
                List<ResolveInfo> r = pm.queryIntentActivities(i, 0);
                if (r.isEmpty()) w = "NIE";
                else {
                    StringBuilder b = new StringBuilder("TAK →");
                    for (ResolveInfo ri : r) b.append(' ').append(ri.activityInfo.packageName).append(ri.activityInfo.exported ? "" : "(prywatne)");
                    w = b.toString();
                }
            }
            s.append(x[0]).append(": ").append(w).append('\n');
        }
        s.append("Usługa radia FM (sterowanie stacjami): ").append(usluga(pm, new Intent("com.imotor.radio.ACITON_NEXT_STATION").setPackage("com.imotor.fmam"))).append('\n');
        s.append("Usługa DAB (sterowanie): ").append(usluga(pm, new Intent("dab.extra.ctrl.action").setPackage("com.ex.dabplayer.pad"))).append('\n');
        s.append("Usługa DAB (lista stacji, MediaBrowser): ").append(usluga(pm, new Intent("android.media.browse.MediaBrowserService").setPackage("com.ex.dabplayer.pad"))).append('\n');
        s.append("Usługa modułu auta: ").append(usluga(pm, new Intent("imotor.intent.action.VEHICLE_SERVICE").setPackage("com.clw.vehicleinfos"))).append('\n');

        log.dopisz("Telefon (Telecom)…");
        s.append("\n=== TELEFON: SYSTEM POŁĄCZEŃ ANDROIDA ===\n");
        try {
            TelecomManager tm = (TelecomManager) c.getSystemService(Context.TELECOM_SERVICE);
            s.append("Domyślna aplikacja telefonu: ").append(tm.getDefaultDialerPackage()).append('\n');
            if (c.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED) {
                List<PhoneAccountHandle> k = tm.getCallCapablePhoneAccounts();
                s.append("Konta do dzwonienia: ").append(k.size()).append('\n');
                for (PhoneAccountHandle h : k) {
                    android.telecom.PhoneAccount a = tm.getPhoneAccount(h);
                    s.append("  ").append(h.getComponentName().getPackageName()).append(" / ").append(h.getComponentName().getShortClassName())
                            .append(a != null ? "  etykieta: " + a.getLabel() + ", możliwości: " + a.getCapabilities() : "").append('\n');
                }
                s.append("Trwa rozmowa: ").append(tm.isInCall()).append('\n');
            } else s.append("Konta: brak zgody (READ_PHONE_STATE)\n");
        } catch (Throwable t) { s.append("Telecom: ").append(t).append('\n'); }

        log.dopisz("Zgody dodatkowe…");
        s.append("\n=== ZGODY DODATKOWE ===\n");
        s.append("Nakładka nad innymi aplikacjami: ").append(Settings.canDrawOverlays(c) ? "TAK" : "nie").append('\n');
        String dost = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        s.append("Klawisze w tle (dostępność) włączone: ").append(dost != null && dost.contains(c.getPackageName()) ? "TAK" : "nie").append(", usługa połączona: ").append(Klawisze.dziala).append('\n');
        s.append("Włączone usługi dostępności: ").append(dost == null || dost.isEmpty() ? "brak" : dost).append('\n');
        String sl = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        s.append("Aplikacje z dostępem do powiadomień: ").append(sl == null ? "brak" : sl).append('\n');

        log.dopisz("Start radia…");
        s.append("\n=== START RADIA ===\n");
        long st = Motyw.prefs(c).getLong("start_radia", 0);
        s.append("Ostatni sygnał startu odebrany: ").append(st == 0 ? "jeszcze nie (radio nie uruchamiało się od instalacji)" : new Date(st) + " (" + Motyw.prefs(c).getString("start_akcja", "") + "), razem " + Motyw.prefs(c).getInt("start_ile", 0)).append('\n');
        s.append("Czas od włączenia systemu: ").append(android.os.SystemClock.elapsedRealtime() / 60000).append(" min\n");

        log.dopisz("Sieć…");
        s.append("\n=== INTERNET (czas odpowiedzi) ===\n");
        String[][] adresy = { { "pogoda", "https://api.open-meteo.com/v1/forecast?latitude=51.25&longitude=22.57&current=temperature_2m" },
                { "mapa", "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/16/21803/37192" }, { "nawigacja", "https://lewym90.github.io/nawigacja/js/x5.js" }, { "okładki", "https://itunes.apple.com/search?term=test&limit=1" },
                { "google", "https://www.google.com/generate_204" } };
        for (String[] a : adresy) {
            long t0 = System.currentTimeMillis();
            try { byte[] d = Dane.pobierz(a[1], 10000); s.append(a[0]).append(": OK ").append(System.currentTimeMillis() - t0).append(" ms, ").append(d.length).append(" B\n"); }
            catch (Throwable t) { s.append(a[0]).append(": BŁĄD ").append(t.getMessage()).append(" po ").append(System.currentTimeMillis() - t0).append(" ms\n"); }
        }
        String kal = Motyw.prefs(c).getString("kalendarz", "");
        if (!kal.isEmpty()) {
            long t0 = System.currentTimeMillis();
            try { Dane.pobierz(kal, 10000); s.append("kalendarz: OK ").append(System.currentTimeMillis() - t0).append(" ms\n"); }
            catch (Throwable t) { s.append("kalendarz: BŁĄD ").append(t.getMessage()).append('\n'); }
        } else s.append("kalendarz: nie połączono\n");

        log.dopisz("GPS…");
        s.append("\n=== GPS ===\n");
        s.append(gnssMigawka(c)).append('\n');

        log.dopisz("DAB+ (lista stacji)…");
        s.append("\n=== DAB+: LISTA STACJI PRZEZ MediaBrowser ===\n");
        s.append(pominDab ? "(pominięte)" : dab(c)).append('\n');

        log.dopisz("Odtwarzacze…");
        if (c instanceof Glowna) s.append("\n=== ŹRÓDŁA MUZYKI (włączanie z X5, od 1.8) ===\n").append(Zrodla.opis((Glowna) c));
        s.append("\n=== AKTYWNE ODTWARZACZE (MediaSession) ===\n");
        s.append(sesje(c)).append('\n');

        log.dopisz("Temperatura i pamięć…");
        s.append("\n=== TEMPERATURA I PAMIĘĆ ===\n");
        File[] strefy = new File("/sys/class/thermal").listFiles();
        if (strefy != null) for (File f : strefy) {
            if (!f.getName().startsWith("thermal_zone")) continue;
            String typ = Raport.czytaj(f.getPath() + "/type").trim(), t = Raport.czytaj(f.getPath() + "/temp").trim();
            if (!t.isEmpty()) s.append(f.getName()).append(" ").append(typ).append(": ").append(t).append('\n');
        }
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); am.getMemoryInfo(mi);
        Runtime r = Runtime.getRuntime();
        s.append("RAM wolny: ").append(mi.availMem / 1048576).append(" MB, X5 System używa: ").append((r.totalMemory() - r.freeMemory()) / 1048576).append(" MB z ").append(r.maxMemory() / 1048576).append(" MB\n");

        log.dopisz("Porty sprzętowe…");
        s.append("\n=== PORTY (CAN/MCU/szeregowe) ===\n");
        File[] dev = new File("/dev").listFiles();
        if (dev != null) for (File f : dev) {
            String n = f.getName();
            if (n.startsWith("ttyS") || n.startsWith("ttyACM") || n.startsWith("ttyUSB") || n.contains("can") || n.contains("mcu") || n.contains("spi") || n.contains("i2c"))
                s.append(n).append("  odczyt: ").append(f.canRead()).append(", zapis: ").append(f.canWrite()).append('\n');
        }
        return s.toString();
    }

    private static String usluga(PackageManager pm, Intent i) {
        List<ResolveInfo> r = pm.queryIntentServices(i, 0);
        if (r.isEmpty()) return "NIE";
        ResolveInfo x = r.get(0);
        return "TAK (" + x.serviceInfo.name + (x.serviceInfo.exported ? ", dostępna" : ", PRYWATNA") + (x.serviceInfo.permission != null ? ", wymaga " + x.serviceInfo.permission : "") + ")";
    }

    static String gnssMigawka(Context c) {
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return "brak zgody na lokalizację";
        StringBuilder s = new StringBuilder();
        try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            s.append("Dostawcy: ").append(lm.getAllProviders()).append(", włączeni: ").append(lm.getProviders(true)).append('\n');
            android.location.Location l = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            s.append("Ostatnia pozycja GPS: ").append(l == null ? "brak" : "sprzed " + (System.currentTimeMillis() - l.getTime()) / 1000 + " s, dokładność " + Math.round(l.getAccuracy()) + " m").append('\n');
            if (Build.VERSION.SDK_INT >= 28) s.append("Sprzęt GNSS: ").append(lm.getGnssHardwareModelName()).append(", rok ").append(lm.getGnssYearOfHardware()).append('\n');
            final int[] w = { -1, -1 };
            CountDownLatch cd = new CountDownLatch(1);
            Handler h = new Handler(Looper.getMainLooper());
            GnssStatus.Callback cb = new GnssStatus.Callback() {
                @Override public void onSatelliteStatusChanged(GnssStatus st) {
                    int u = 0; for (int i = 0; i < st.getSatelliteCount(); i++) if (st.usedInFix(i)) u++;
                    w[0] = st.getSatelliteCount(); w[1] = u; cd.countDown();
                }
            };
            h.post(() -> { try { lm.registerGnssStatusCallback(cb, h); } catch (SecurityException ignored) { } });
            cd.await(8, TimeUnit.SECONDS);
            h.post(() -> lm.unregisterGnssStatusCallback(cb));
            s.append("Satelity: ").append(w[0] < 0 ? "brak danych w 8 s" : w[0] + " widocznych, " + w[1] + " użytych");
        } catch (Throwable t) { s.append("błąd: ").append(t); }
        return s.toString();
    }

    static String dab(Context c) {
        StringBuilder s = new StringBuilder();
        CountDownLatch cd = new CountDownLatch(1);
        Handler h = new Handler(Looper.getMainLooper());
        final MediaBrowser[] mb = new MediaBrowser[1];
        h.post(() -> {
            try {
                mb[0] = new MediaBrowser(c, new ComponentName("com.ex.dabplayer.pad", "com.ex.dabplayer.pad.service.DabMediaService"), new MediaBrowser.ConnectionCallback() {
                    @Override public void onConnected() {
                        String root = mb[0].getRoot();
                        s.append("Połączono. Korzeń: ").append(root).append('\n');
                        mb[0].subscribe(root, new MediaBrowser.SubscriptionCallback() {
                            @Override public void onChildrenLoaded(String id, List<MediaBrowser.MediaItem> dzieci) {
                                s.append("Pozycji: ").append(dzieci.size()).append('\n');
                                int n = 0;
                                for (MediaBrowser.MediaItem it : dzieci) { if (n++ >= 15) break; s.append("  ").append(it.getDescription().getTitle()).append(it.isBrowsable() ? " [folder]" : "").append(it.isPlayable() ? " [gra]" : "").append('\n'); }
                                cd.countDown();
                            }
                            @Override public void onError(String id) { s.append("Błąd listy\n"); cd.countDown(); }
                        });
                    }
                    @Override public void onConnectionFailed() { s.append("Odmowa połączenia (usługa prywatna albo wymaga uprawnień)\n"); cd.countDown(); }
                    @Override public void onConnectionSuspended() { s.append("Przerwane\n"); cd.countDown(); }
                }, null);
                mb[0].connect();
            } catch (Throwable t) { s.append("błąd: ").append(t).append('\n'); cd.countDown(); }
        });
        try { if (!cd.await(10, TimeUnit.SECONDS)) s.append("Brak odpowiedzi w 10 s\n"); } catch (InterruptedException ignored) { }
        h.post(() -> { try { if (mb[0] != null) mb[0].disconnect(); } catch (Throwable ignored) { } });
        return s.toString();
    }

    /** Czy stos Bluetooth radia ma klienta wiadomości (MAP) – bez niego SMS-y z iPhone'a nie przyjdą. */
    static String mapKlient(Context c) {
        try {
            android.content.res.Resources r = c.getPackageManager().getResourcesForApplication("com.android.bluetooth");
            int id = r.getIdentifier("profile_supported_mapmce", "bool", "com.android.bluetooth");
            return id == 0 ? "nie wiem (brak wpisu)" : r.getBoolean(id) ? "tak" : "NIE – radio nie odbiera SMS-ów po Bluetooth";
        } catch (Throwable t) { return "nie wiem (" + t.getClass().getSimpleName() + ")"; }
    }

    static String sesje(Context c) {
        StringBuilder s = new StringBuilder();
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> l = m.getActiveSessions(new ComponentName(c, Sluchacz.class));
            s.append("Sesji: ").append(l.size()).append('\n');
            for (MediaController k : l) s.append("  ").append(opis(k)).append('\n');
        } catch (SecurityException e) { s.append("brak dostępu do powiadomień – nie da się sprawdzić\n"); }
        return s.toString();
    }

    static String opis(MediaController k) {
        StringBuilder s = new StringBuilder(k.getPackageName());
        PlaybackState st = k.getPlaybackState();
        s.append(" stan=").append(st == null ? "?" : st.getState()).append(" akcje=0x").append(st == null ? "?" : Long.toHexString(st.getActions()));
        MediaMetadata md = k.getMetadata();
        if (md != null) {
            boolean jawne = Diagnostyka.producent(k.getPackageName()) && !k.getPackageName().equals("com.android.bluetooth");
            CharSequence t = md.getText(MediaMetadata.METADATA_KEY_TITLE), a = md.getText(MediaMetadata.METADATA_KEY_ARTIST);
            s.append(" tytuł=").append(t == null ? "-" : jawne ? "„" + t + "”" : "jest").append(" wyk.=").append(a == null ? "-" : jawne ? "„" + a + "”" : "jest")
                    .append(" okładka=").append(md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || md.getBitmap(MediaMetadata.METADATA_KEY_ART) != null)
                    .append(" pola=").append(md.keySet());
        } else s.append(" (bez opisu)");
        try {
            if (k.getQueueTitle() != null) s.append(" kolejka=„").append(k.getQueueTitle()).append('”');
            if (Diagnostyka.producent(k.getPackageName()) && !k.getPackageName().equals("com.android.bluetooth")) {
                s.append(paczka(" dodatki=", k.getExtras()));
                if (st != null) {
                    s.append(paczka(" dodatkiStanu=", st.getExtras()));
                    if (!st.getCustomActions().isEmpty()) {
                        s.append(" własneAkcje=[");
                        for (PlaybackState.CustomAction a : st.getCustomActions()) s.append(a.getAction()).append(' ');
                        s.append(']');
                    }
                }
                if (md != null) for (String key : md.keySet()) {
                    CharSequence t = md.getText(key);
                    if (t != null) s.append(' ').append(key.replace("android.media.metadata.", "")).append("=„").append(t).append('”');
                    else if (key.contains("DURATION") || key.contains("NUM") || key.contains("YEAR")) s.append(' ').append(key.replace("android.media.metadata.", "")).append('=').append(md.getLong(key));
                }
            }
        } catch (Throwable ignored) { }
        return s.toString();
    }

    private static String paczka(String nazwa, android.os.Bundle b) {
        if (b == null || b.isEmpty()) return "";
        StringBuilder s = new StringBuilder(nazwa).append('{');
        for (String key : b.keySet()) { Object o = b.get(key); s.append(key).append('=').append(o instanceof android.graphics.Bitmap ? "[obraz]" : String.valueOf(o)).append("; "); }
        return s.append('}').toString();
    }

    /** Nasłuch zmian odtwarzaczy (np. zmiana stacji radia) i satelitów. Zwraca obiekt do zatrzymania. */
    static Runnable nasluchNaZywo(Context c, Diagnostyka.Log log) {
        Handler h = new Handler(Looper.getMainLooper());
        List<Runnable> sprzatanie = new ArrayList<>();
        try {
            MediaSessionManager m = (MediaSessionManager) c.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(c, Sluchacz.class);
            List<MediaController> sledzone = new ArrayList<>();
            MediaSessionManager.OnActiveSessionsChangedListener zm = lista -> {
                if (lista == null) return;
                StringBuilder b = new StringBuilder("ODTWARZACZE: ");
                for (MediaController k : lista) {
                    b.append(k.getPackageName()).append("; ");
                    boolean jest = false;
                    for (MediaController x : sledzone) if (x.getSessionToken().equals(k.getSessionToken())) jest = true;
                    if (!jest) {
                        sledzone.add(k);
                        k.registerCallback(new MediaController.Callback() {
                            @Override public void onMetadataChanged(MediaMetadata md) { log.dopisz("ODTWARZACZ ZMIANA: " + opis(k)); }
                            @Override public void onPlaybackStateChanged(PlaybackState st) { log.dopisz("ODTWARZACZ STAN: " + k.getPackageName() + " stan=" + (st == null ? "?" : st.getState())); }
                        }, h);
                    }
                }
                log.dopisz(b.toString());
            };
            m.addOnActiveSessionsChangedListener(zm, cn, h);
            zm.onActiveSessionsChanged(m.getActiveSessions(cn));
            sprzatanie.add(() -> m.removeOnActiveSessionsChangedListener(zm));
        } catch (Throwable t) { log.dopisz("Odtwarzacze: brak dostępu (" + t.getClass().getSimpleName() + ")"); }
        if (c.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) try {
            LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
            final long[] ost = { 0 };
            GnssStatus.Callback g = new GnssStatus.Callback() {
                @Override public void onSatelliteStatusChanged(GnssStatus st) {
                    if (System.currentTimeMillis() - ost[0] < 30000) return;
                    ost[0] = System.currentTimeMillis();
                    int u = 0; for (int i = 0; i < st.getSatelliteCount(); i++) if (st.usedInFix(i)) u++;
                    log.dopisz("GPS: " + st.getSatelliteCount() + " satelitów, użytych " + u);
                }
            };
            lm.registerGnssStatusCallback(g, h);
            sprzatanie.add(() -> lm.unregisterGnssStatusCallback(g));
        } catch (Throwable t) { log.dopisz("GPS nasłuch: " + t.getClass().getSimpleName()); }
        Klawisze.odbiorca = log::dopisz;
        sprzatanie.add(() -> Klawisze.odbiorca = null);
        return () -> { for (Runnable r : sprzatanie) try { r.run(); } catch (Throwable ignored) { } };
    }

    /** Polecenie dla radia FM (następna/poprzednia stacja, pasmo) – jak przycisk w aplikacji radia. */
    static String radio(Context c, String akcja) {
        try {
            c.startService(new Intent(akcja).setPackage("com.imotor.fmam"));
            return "wysłano " + akcja;
        } catch (Throwable t) { return "BŁĄD " + akcja + ": " + t.getClass().getSimpleName() + " " + t.getMessage(); }
    }

    private DiagDodatki() {}
}
