package pl.lewym90.x5;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;

/**
 * Jazda w tle (od 1.10): przez cały czas, gdy radio jest włączone, liczy kilometry z GPS. Od 1.11 prowadzi kilometrówkę jazd
 * służbowych w radiu (Kilometrowka) i co 10 s „bije serce” – przerwa znaczy, że auto było zgaszone.
 * Z Serwerem X5 co kilkanaście sekund zapisuje też punkt: punkty czekają w pliku (bez internetu też) i trafiają na Serwer X5 – tam powstają trasy do kilometrówki i powiadomienie
 * „X5 zaparkowane” przez Gońca. Ta sama usługa odbiera SMS-y z iPhone'a (Bluetooth MAP) i pilnuje fotoradarów.
 */
public class Jazda extends Service implements LocationListener {
    private long pktSpr = 0;   // kiedy ostatnio sprawdzano, czy pora na nowsze miejsca „W pobliżu”
    private static final int ID = 6;
    private static final String KANAL = "jazda";
    static final String SMS_AKCJA = "android.bluetooth.mapmce.profile.action.MESSAGE_RECEIVED";
    static final String SMS_NADAWCA = "android.bluetooth.mapmce.profile.extra.SENDER_CONTACT_NAME";
    static final String SMS_NADAWCA_URI = "android.bluetooth.mapmce.profile.extra.SENDER_CONTACT_URI";

    static volatile boolean dziala = false;
    /** Plan z Kalendarza (dni z wpisami) – Glowna wstawia po pobraniu; idzie na serwer z najbliższą paczką punktów. */
    static volatile String agenda = null;
    private static volatile String agendaWyslana = null;
    /** Do diagnostyki i Ustawień. */
    static volatile long ostatniaWysylka = 0, wyslanePunkty = 0;
    static volatile String ostatniBlad = "";
    static volatile int smsOdebrane = 0;
    static volatile double kmLicznik = 0;

    interface Odbiorca { void sms(String kto, String numer, String tekst); }
    static volatile Odbiorca odbiorca;

    private final Handler h = new Handler(Looper.getMainLooper());
    private LocationManager lm;
    private Location ostatnia;
    private boolean jedzie = false;
    private long stoiOd = 0, ostatniPunkt = 0;
    private float kurs = 0;
    private File plik;
    private boolean wysyla = false;
    private BroadcastReceiver sms;
    private final Object zamek = new Object();   // plik punktów: dopisywanie (GPS) i obcinanie po wysyłce

    static void start(Context c) {
        if (!potrzebna(c)) return;
        try {
            Intent i = new Intent(c, Jazda.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (Throwable ignored) { }
    }

    static void stop(Context c) { try { c.stopService(new Intent(c, Jazda.class)); } catch (Throwable ignored) { } }

    /** Usługa ma sens, gdy coś z niej korzysta: Serwer X5, fotoradary, jazda służbowa, SMS-y albo test możliwości radia. */
    static boolean potrzebna(Context c) {
        return Komputer.wlaczony(c) || SerwerX5.polaczony(c) || Fotoradary.wlaczone(c) || Kilometrowka.trwa(c) || Mozliwosci.trwa(c) || KameraCofania.blokada(c) || PoOdpaleniu.wlaczone(c)
                || c.checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED;
    }

    static void stopJesliNiepotrzebna(Context c) { if (dziala && !potrzebna(c)) stop(c); }

    @Override public void onCreate() {
        super.onCreate();
        dziala = true;
        plik = new File(getFilesDir(), "punkty.jsonl");
        kmLicznik = Double.longBitsToDouble(Motyw.prefs(this).getLong("j_km", Double.doubleToLongBits(0)));
        try { startForeground(ID, powiadomienie()); } catch (Throwable ignored) { }
        lm = (LocationManager) getSystemService(LOCATION_SERVICE);
        gps();
        sms = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { odebranySms(i); } };
        try {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(sms, new IntentFilter(SMS_AKCJA), Context.RECEIVER_EXPORTED);
            else registerReceiver(sms, new IntentFilter(SMS_AKCJA));
        } catch (Throwable ignored) { }
        h.postDelayed(wysylka, 5000);
        // kilometrówka: przerwa od ostatniego bicia = auto było zgaszone → jazda się kończy
        Kilometrowka.bicie(this);
        h.postDelayed(bicie, 10_000);
        wylaczenie = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { Kilometrowka.zakoncz(c, true); } };
        try { registerReceiver(wylaczenie, new IntentFilter(Intent.ACTION_SHUTDOWN)); } catch (Throwable ignored) { }
        // od 1.11.1: sygnały budzenia radia (zawsze) i test możliwości radia (tylko w czasie testu)
        rejestrator = new Mozliwosci.Rejestrator(this);
        rejestrator.start();
        // od 1.11.2/1.12: sygnały radia – zapłon, zgaszenie, sen, obudzenie (X5 po odpaleniu) i wsteczny (blokada kamery)
        sygnaly = new SygnalyRadia(this);
        sygnaly.start();
    }

    private SygnalyRadia sygnaly;

    private Mozliwosci.Rejestrator rejestrator;

    private BroadcastReceiver wylaczenie;
    private final Runnable bicie = new Runnable() {
        @Override public void run() { Kilometrowka.bicie(Jazda.this); h.postDelayed(this, 10_000); }
    };

    @Override public int onStartCommand(Intent i, int f, int id) { gps(); return START_STICKY; }

    private boolean gpsWlaczony = false;
    /** GPS raz na zawsze; ponowne start() po nadaniu zgody na lokalizację włącza go bez restartu usługi. */
    private void gps() {
        if (gpsWlaczony || lm == null || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try { lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, this, Looper.getMainLooper()); gpsWlaczony = true; }
        catch (Throwable t) { ostatniBlad = "GPS: " + SerwerX5.opis(t); }
        try { nmea = (z, kiedy) -> Komputer.nmea(z); lm.addNmeaListener(nmea, h); } catch (Throwable ignored) { }   // wysokość n.p.m.
    }
    private android.location.OnNmeaMessageListener nmea;

    @Override public void onDestroy() {
        dziala = false;
        h.removeCallbacksAndMessages(null);
        try { if (lm != null) { lm.removeUpdates(this); if (nmea != null) lm.removeNmeaListener(nmea); } } catch (Throwable ignored) { }
        try { unregisterReceiver(sms); } catch (Throwable ignored) { }
        try { if (wylaczenie != null) unregisterReceiver(wylaczenie); } catch (Throwable ignored) { }
        if (rejestrator != null) rejestrator.stop();
        if (sygnaly != null) sygnaly.stop();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    private Notification powiadomienie() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            if (nm.getNotificationChannel(KANAL) == null) {
                NotificationChannel k = new NotificationChannel(KANAL, "Fotoradary i kilometrówka", NotificationManager.IMPORTANCE_MIN);
                k.setShowBadge(false);
                nm.createNotificationChannel(k);
            }
            b = new Notification.Builder(this, KANAL);
        } else b = new Notification.Builder(this);
        PendingIntent pi = PendingIntent.getActivity(this, 6, new Intent(this, Glowna.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return b.setSmallIcon(R.drawable.ic_car).setContentTitle("X5 System").setContentText("Fotoradary, kilometrówka i parkowanie")
                .setContentIntent(pi).setOngoing(true).build();
    }

    // ================================================================== GPS → licznik i punkty
    @Override public void onLocationChanged(Location l) {
        long teraz = System.currentTimeMillis();
        boolean dokladna = !l.hasAccuracy() || l.getAccuracy() <= 35;
        float v = l.hasSpeed() ? l.getSpeed() * 3.6f : 0;
        if (l.hasBearing() && v > 5) kurs = l.getBearing();
        if (dokladna) {
            double metry = 0;
            if (ostatnia != null) {
                float d = ostatnia.distanceTo(l);
                float dt = Math.max(0.001f, (l.getTime() - ostatnia.getTime()) / 1000f);
                // stojąc GPS „pływa” o kilka metrów – liczymy tylko w ruchu i bez skoków (> 250 km/h)
                if (d / dt < 70 && (v >= 3 || d > 25)) { metry = d; kmLicznik += d / 1000.0; Kilometrowka.metry(this, d); }
            }
            ostatnia = l;
            Kilometrowka.pozycja(this, l, v);
            Mozliwosci.gps(this, l);
            Komputer.pozycja(this, l, v, metry);
        }
        if (v >= 3) {
            stoiOd = 0;
            if (!jedzie) { jedzie = true; punkt(l, v, teraz); }
            else if (teraz - ostatniPunkt >= 15000) punkt(l, v, teraz);
        } else {
            if (jedzie) {
                if (stoiOd == 0) stoiOd = teraz;
                if (teraz - stoiOd >= 4000) {   // stanął: punkt postoju od razu na serwer (radio może zaraz zgasnąć)
                    jedzie = false;
                    punkt(l, 0, teraz);
                    h.removeCallbacks(wysylka);
                    h.post(wysylka);
                }
            } else if (teraz - ostatniPunkt >= 120000) punkt(l, 0, teraz);
        }
        Fotoradary.pozycja(this, l, v);
        if (System.currentTimeMillis() - pktSpr > 10 * 60_000L) { pktSpr = System.currentTimeMillis(); Punkty.pobierzWTle(this, false, null); Stacje.wczytaj(this); Stacje.pobierzWykaz(this); }
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { }
    @Override public void onProviderDisabled(String p) { }

    private void punkt(Location l, float v, long teraz) {
        ostatniPunkt = teraz;
        // bez Serwera X5 punktów nikt nie odbierze – wcześniej plik rósł bez końca
        if (!SerwerX5.polaczony(this)) { Motyw.prefs(this).edit().putLong("j_km", Double.doubleToLongBits(kmLicznik)).apply(); return; }
        try {
            JSONObject j = new JSONObject().put("t", teraz).put("lat", l.getLatitude()).put("lon", l.getLongitude())
                    .put("v", Math.round(v * 10) / 10.0).put("kurs", Math.round(kurs)).put("km", Math.round(kmLicznik * 1000) / 1000.0)
                    .put("dok", l.hasAccuracy() ? Math.round(l.getAccuracy()) : -1);
            synchronized (zamek) { try (FileWriter w = new FileWriter(plik, true)) { w.write(j.toString()); w.write('\n'); } }
            Motyw.prefs(this).edit().putLong("j_km", Double.doubleToLongBits(kmLicznik)).apply();
        } catch (Throwable ignored) { }
    }

    // ================================================================== wysyłka na serwer
    private final Runnable wysylka = new Runnable() {
        @Override public void run() {
            h.removeCallbacks(this);
            h.postDelayed(this, jedzie ? 30000 : 120000);
            if (wysyla || !SerwerX5.polaczony(Jazda.this)) return;
            boolean agendaNowa = agenda != null && !agenda.equals(agendaWyslana);
            if ((!plik.exists() || plik.length() == 0) && !agendaNowa) return;
            wysyla = true;
            final Context c = getApplicationContext();
            final String ag = agenda;
            new Thread(() -> {
                try { wyslij(c, ag); } catch (Throwable t) { ostatniBlad = SerwerX5.opis(t); }
                h.post(() -> wysyla = false);
            }, "x5-punkty").start();
        }
    };

    private void wyslij(Context c, String ag) throws Exception {
        List<String> linie = new ArrayList<>();
        synchronized (zamek) {
            if (plik.exists()) try (BufferedReader r = new BufferedReader(new FileReader(plik))) {
                for (String s; (s = r.readLine()) != null; ) if (!s.trim().isEmpty()) linie.add(s);
            }
        }
        int ile = Math.min(linie.size(), 2000);
        JSONArray a = new JSONArray();
        for (int i = 0; i < ile; i++) try { a.put(new JSONObject(linie.get(i))); } catch (Throwable ignored) { }
        JSONObject j = new JSONObject().put("punkty", a);
        if (ag != null && !ag.equals(agendaWyslana)) j.put("agenda", new JSONArray(ag));
        String[] r = SerwerX5.json(c, "/punkty", j.toString());
        if (!"200".equals(r[0])) { ostatniBlad = "serwer: " + r[0]; return; }
        ostatniBlad = "";
        ostatniaWysylka = System.currentTimeMillis();
        wyslanePunkty += ile;
        if (ag != null) agendaWyslana = ag;
        // usuń wysłane (dopisane w międzyczasie zostają)
        synchronized (zamek) {
            List<String> teraz = new ArrayList<>();
            try (BufferedReader rd = new BufferedReader(new FileReader(plik))) { for (String s; (s = rd.readLine()) != null; ) if (!s.trim().isEmpty()) teraz.add(s); }
            File tmp = new File(plik.getPath() + ".tmp");
            try (FileOutputStream o = new FileOutputStream(tmp)) {
                for (int i = ile; i < teraz.size(); i++) { o.write(teraz.get(i).getBytes("UTF-8")); o.write('\n'); }
            }
            //noinspection ResultOfMethodCallIgnored
            tmp.renameTo(plik);
        }
    }

    // ================================================================== SMS-y z iPhone'a (Bluetooth MAP)
    private void odebranySms(Intent i) {
        smsOdebrane++;
        String kto = i.getStringExtra(SMS_NADAWCA);
        String uri = i.getStringExtra(SMS_NADAWCA_URI);
        String numer = uri == null ? "" : uri.replace("tel:", "").trim();
        String tekst = i.getStringExtra(Intent.EXTRA_TEXT);
        if (tekst == null) tekst = "";
        if (kto == null || kto.isEmpty()) kto = numer.isEmpty() ? "Nieznany numer" : numer;
        Odbiorca o = odbiorca;
        if (o != null) o.sms(kto, numer, tekst);
    }
}
