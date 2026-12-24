package pl.lewym90.x5;

import android.Manifest;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.PixelFormat;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.ContactsContract;
import android.telecom.TelecomManager;
import android.telephony.TelephonyManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Ekran rozmowy X5 (od 1.23, projekt przyjęty 22.12). Stan bierze z dwóch źródeł naraz: Androida (dzwoni / trwa / koniec, numer)
 * i Bluetooth (wybieranie, odebranie, druga rozmowa). Okno leży nad fabrycznym ekranem telefonu, który działa pod spodem –
 * gdy radio czegoś nie wykona, X5 schodzi z ekranu i zostawia fabryczny. Przy prowadzeniu tylko pasek na dole.
 */
final class Rozmowa {
    static final int BRAK = 0, DZWONI = 1, WYBIERA = 2, TRWA = 3, KONIEC = 4;
    static final String P_WL = "rozmowa_x5", P_WYCISZ = "rozmowa_wyciszona", DIALER = "com.imotor.dialer";
    // stany połączenia w Bluetooth
    static final int L_TRWA = 0, L_CZEKA = 1, L_WYBIERA = 2, L_DZWONI_TAM = 3, L_PRZYCHODZI = 4, L_DRUGA = 5, L_KONIEC = 7;

    static final class Linia { int id, stan; String numer = ""; boolean wychodzace; }
    static final class Osoba { String numer = "", nazwa = "", typ = "", spotkanie = "", opis = ""; Bitmap zdjecie;
        String kto() { return !nazwa.isEmpty() ? nazwa : numer.isEmpty() ? "Numer ukryty" : Telefon.ladny(numer); } }

    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final ExecutorService ROB = Executors.newSingleThreadExecutor();
    private static final List<String> HIST = new ArrayList<>();
    static long zegar = -1;                                    // testy
    static long teraz() { return zegar >= 0 ? zegar : SystemClock.elapsedRealtime(); }

    private static Context app;
    private static BroadcastReceiver odb;
    // co mówi radio
    private static int tel = 0; private static String telNumer = "";
    private static final TreeMap<Integer, Linia> LINIE = new TreeMap<>();
    static int dzwiek = -1;                                    // 0 = gra w iPhonie, 2 = w aucie
    // co pokazujemy
    static int stan = BRAK;
    static boolean druga = false, pasek = false, klawiatura = false, wyciszony = false, pomin = false, kamera = false;
    static Osoba osoba = new Osoba(), czekajaca = null;
    static long od = 0;                                        // odkąd trwa
    static String uwaga = "", robi = "", wybrane = "";
    static int glos = -1, glosMax = 15;
    private static int ignorowana = -1, powrotow = 0; private static boolean odebrana = false, odrzucona = false;
    // nieodebrane
    static Osoba nieodebrane; static long nieodebraneKiedy = 0;

    private Rozmowa() { }

    static boolean wlaczony(Context c) { return Motyw.prefs(c).getBoolean(P_WL, true); }

    static void log(String s) {
        String l = new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s;
        synchronized (HIST) { HIST.add(l); if (HIST.size() > 150) HIST.remove(0); }
    }

    // ================================================================== nasłuch
    static void start(Context c) {
        if (odb != null) return;
        app = c.getApplicationContext();
        odb = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) { try { komunikat(i); } catch (Throwable t) { log("komunikat: " + t); } } };
        IntentFilter f = new IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED);
        f.addAction("android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED");
        f.addAction("android.bluetooth.headsetclient.profile.action.AUDIO_STATE_CHANGED");
        try { if (android.os.Build.VERSION.SDK_INT >= 33) app.registerReceiver(odb, f, Context.RECEIVER_EXPORTED); else app.registerReceiver(odb, f); }
        catch (Throwable t) { odb = null; return; }
        try { Sterowanie.przygotujTelefon(app); } catch (Throwable ignored) { }
        H.postDelayed(() -> Hfp.czytajKody(app), 90_000);      // spokojnie po starcie, żeby nie zwalniać X5
        boolean trwa = false;
        try { TelephonyManager t = (TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE); tel = t.getCallState(); trwa = tel != 0; } catch (Throwable ignored) { }
        if (!trwa && Motyw.prefs(app).getBoolean(P_WYCISZ, false)) wycisz(false);   // X5 zniknął w czasie rozmowy z wyciszonym mikrofonem
        if (trwa) { przelicz(); if (stan == TRWA) od = -1; }       // X5 wystartował w środku rozmowy – czasu nie zna
    }

    private static void komunikat(Intent i) {
        String a = String.valueOf(i.getAction());
        if (a.equals(TelephonyManager.ACTION_PHONE_STATE_CHANGED)) {
            String s = i.getStringExtra(TelephonyManager.EXTRA_STATE), n = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER);
            telefon(TelephonyManager.EXTRA_STATE_RINGING.equals(s) ? 1 : TelephonyManager.EXTRA_STATE_OFFHOOK.equals(s) ? 2 : 0, n);
        } else if (a.endsWith("AG_CALL_CHANGED")) {
            android.os.Parcelable x = i.getParcelableExtra("android.bluetooth.headsetclient.extra.CALL");
            Linia l = Hfp.linia(x);
            if (l == null) { log("Bluetooth: nieczytelne połączenie"); return; }
            linia(l);
        } else if (a.endsWith("AUDIO_STATE_CHANGED")) {
            int s = i.getIntExtra("android.bluetooth.profile.extra.STATE", -1);
            if (s == 0 || s == 2) { log("dźwięk rozmowy: " + (s == 2 ? "w aucie" : "w iPhonie")); dzwiek = s; if (s == 2) robi = ""; odswiez(); H.postDelayed(Rozmowa::odswiez, 2600); }
        }
    }

    static void telefon(int s, String n) {
        if (n != null && !n.isEmpty()) telNumer = n;
        if (s != tel) log("Android: " + (s == 1 ? "dzwoni" : s == 2 ? "rozmowa" : "koniec"));
        tel = s;
        if (s == 0) { LINIE.clear(); telNumer = ""; }
        przelicz();
    }

    static void linia(Linia l) {
        if (l.numer == null) l.numer = "";
        Linia b = LINIE.get(l.id);
        if (b == null || b.stan != l.stan) log("Bluetooth: połączenie " + l.id + (l.wychodzace ? " wychodzące" : " przychodzące") + ", stan " + l.stan);
        if (l.stan == L_KONIEC) { LINIE.remove(l.id); if (l.id == ignorowana) ignorowana = -1; } else LINIE.put(l.id, l);
        przelicz();
        if (l.stan == L_KONIEC && LINIE.isEmpty()) H.postDelayed(() -> { if (LINIE.isEmpty() && stanAndroida() == 0) telefon(0, ""); }, 3000);   // gdyby Android nie dał znać
    }

    private static int stanAndroida() { try { return ((TelephonyManager) app.getSystemService(Context.TELEPHONY_SERVICE)).getCallState(); } catch (Throwable t) { return tel; } }

    private static Linia wStanie(int... s) { for (Linia l : LINIE.values()) if (l.id != ignorowana) for (int x : s) if (l.stan == x) return l; return null; }

    /** Z obu źródeł: co się dzieje. Bluetooth jest o sekundę szybszy i wie więcej, Android jest pewniejszy przy końcu. */
    private static void przelicz() {
        Linia dz = wStanie(L_PRZYCHODZI, L_DRUGA), tr = wStanie(L_TRWA), wy = wStanie(L_WYBIERA, L_DZWONI_TAM), cz = wStanie(L_CZEKA, 6);
        int n;
        if (dz != null && (dz.stan == L_DRUGA || tel != 2 || tr == null)) n = tel == 2 && tr == null && cz == null && dz.stan == L_PRZYCHODZI ? TRWA : DZWONI;
        else if (tr != null) n = TRWA;
        else if (wy != null) n = WYBIERA;
        else if (cz != null) n = TRWA;
        else n = tel == 1 && ignorowana < 0 ? DZWONI : tel != 0 ? TRWA : BRAK;
        boolean dr = n == DZWONI && (tr != null || cz != null);
        Linia kto = n == DZWONI ? dz : tr != null ? tr : wy != null ? wy : cz;
        String nr = kto != null && !kto.numer.isEmpty() ? kto.numer : dr ? "" : telNumer;
        ustaw(n, dr, nr, n == TRWA && tr != null && cz != null ? cz.numer : null);
    }

    private static void ustaw(int n, boolean dr, String nr, String czeka) {
        int byl = stan;
        if (n == BRAK) {
            if (byl == BRAK || byl == KONIEC) return;
            log("koniec" + (od > 0 ? " po " + czas() : ""));
            if (byl == DZWONI && !odebrana && !odrzucona) { nieodebrane = osoba; nieodebraneKiedy = System.currentTimeMillis(); }
            if (wyciszony) wycisz(false);
            stan = KONIEC; druga = false; robi = ""; odswiez();
            H.postDelayed(() -> { if (stan == KONIEC) { wyczysc(); odswiez(); } }, 700);
            return;
        }
        if (byl == BRAK || byl == KONIEC) nowa();
        if (n == TRWA && byl != TRWA && od == 0) { od = teraz(); }
        if (n == TRWA || dr) odebrana = true;
        if (n == TRWA && byl == DZWONI && !druga) nieodebrane = null;
        if (byl != n || dr != druga) { robi = ""; uwaga = ""; if (n == TRWA) czytajGlos(); if (n != TRWA) klawiatura = false; }
        stan = n; druga = dr;
        boolean ta = !osoba.numer.isEmpty() && (nr.isEmpty() ? !dr : koncowka9(nr).equals(koncowka9(osoba.numer)));   // „+48…” i bez kierunkowego to ta sama osoba
        if (!ta && !nr.equals(osoba.numer)) { osoba = new Osoba(); osoba.numer = nr; dopelnij(osoba); }
        if (czeka == null) czekajaca = null; else if (czekajaca == null || !czekajaca.numer.equals(czeka)) { czekajaca = new Osoba(); czekajaca.numer = czeka; dopelnij(czekajaca); }
        odswiez();
        if (byl == BRAK || byl == KONIEC) { H.removeCallbacks(TIK); H.post(TIK); }
    }

    private static void nowa() {
        wyczysc();
        Glowna g = Glowna.ja;
        String e = Klawisze.naEkranie;
        pomin = e.equals("com.imotor.phoneconnect") || e.equals("com.carletter.car");   // CarPlay ma własny ekran rozmowy
        boolean x5 = g != null && (g.naWierzchu || e.equals(DIALER) && System.currentTimeMillis() - g.zszedl < 4000);
        pasek = x5 && g.nawi != null && g.nawi.prowadzi;
        log("nowe połączenie, na ekranie: " + (x5 ? "X5" : e) + (pasek ? ", prowadzenie – pasek na dole" : "") + (pomin ? " – CarPlay, X5 nic nie pokazuje" : ""));
        if (g != null && g.szybkie != null) g.szybkie.obudz();
        // po awarii X5 mikrofon mógł zostać wyciszony – rozmowa zawsze zaczyna się z głosem
        ROB.execute(() -> { if (Boolean.TRUE.equals(Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "isMicMuted").tak())) { log("mikrofon był wyciszony przed rozmową – włączam"); mikrofon(false); } });
        Hfp.czytajKody(app);
        if (Sterowanie.hfp() == null) Sterowanie.przygotujTelefon(app);
    }

    private static void wyczysc() {
        stan = BRAK; druga = pasek = klawiatura = odebrana = odrzucona = pomin = false; osoba = new Osoba(); czekajaca = null; od = 0;
        uwaga = robi = wybrane = ""; dzwiek = -1; ignorowana = -1; powrotow = 0;
    }

    /** Testy: wszystko od zera. */
    static void odNowa() { wyczysc(); LINIE.clear(); tel = 0; telNumer = ""; nieodebrane = null; wyciszony = kamera = false; glos = -1; RozmowaEkran.zdejmij(); }

    private static final Runnable TIK = new Runnable() {
        @Override public void run() {
            if (stan == BRAK && nieodebrane == null) return;
            RozmowaEkran.tik();
            if (nieodebrane != null) odswiez();
            H.postDelayed(this, 1000);
        }
    };

    // ================================================================== kto dzwoni
    private static void dopelnij(Osoba o) {
        spotkanie(o);
        final String nr = o.numer;
        if (nr.isEmpty() || app == null || app.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return;
        ROB.execute(() -> {
            String n = "", t = ""; Bitmap z = null;
            try (Cursor k = app.getContentResolver().query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(nr)),
                    new String[] { ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.TYPE, ContactsContract.PhoneLookup.LABEL, ContactsContract.PhoneLookup.PHOTO_URI }, null, null, null)) {
                if (k != null && k.moveToFirst()) {
                    n = k.getString(0) == null ? "" : k.getString(0).trim(); t = Telefon.typNumeru(k.getInt(1), k.getString(2));
                    String u = k.getString(3);
                    if (u != null) try (java.io.InputStream in = app.getContentResolver().openInputStream(Uri.parse(u))) { z = BitmapFactory.decodeStream(in); } catch (Throwable ignored) { }
                }
            } catch (Throwable e) { log("kontakty: " + e.getClass().getSimpleName()); }
            final String fn = n, ft = t == null ? "" : t; final Bitmap fz = z;
            H.post(() -> { if (!fn.isEmpty()) o.nazwa = fn; o.typ = ft; o.zdjecie = fz; odswiez(); });
        });
    }

    static String koncowka9(String n) { String c = n == null ? "" : n.replaceAll("\\D", ""); return c.length() > 9 ? c.substring(c.length() - 9) : c; }

    /** Najbliższe spotkanie z tą osobą z Kalendarza (numer klienta we wpisie): od dziś, także to sprzed chwili. */
    static void spotkanie(Osoba o) {
        List<Dane.Wpis> pl = Kilometrowka.plan;
        String k = koncowka9(o.numer);
        if (pl == null || k.length() < 9) return;
        long t = System.currentTimeMillis();
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        String dzis = f.format(new Date(t));
        Dane.Wpis naj = null;
        for (Dane.Wpis x : pl) {
            if (x.zadanie || !k.equals(koncowka9(x.telefon)) || x.data.compareTo(dzis) < 0) continue;
            if (!x.calyDzien && x.koniecMs > 0 && x.koniecMs < t - 2 * 3600_000L) continue;
            if (naj == null || (x.data + x.start).compareTo(naj.data + naj.start) < 0) naj = x;
        }
        if (naj == null) return;
        Calendar j = Calendar.getInstance(); j.setTimeInMillis(t); j.add(Calendar.DAY_OF_MONTH, 1);
        String d;
        if (naj.data.equals(dzis)) d = "dziś"; else if (naj.data.equals(f.format(j.getTime()))) d = "jutro";
        else try { d = new SimpleDateFormat("EEEE, d MMMM", Glowna.PL).format(f.parse(naj.data)); } catch (Exception e) { d = naj.data; }
        o.spotkanie = "Spotkanie " + d + (naj.calyDzien || naj.start.isEmpty() ? "" : " o " + naj.start);
        o.opis = naj.tytul + (naj.miejsce.isEmpty() ? "" : ", " + naj.miejsce);
    }

    // ================================================================== przyciski
    static void odbierz() {
        if (stan != DZWONI || !robi.isEmpty()) return;
        robi = "Odbieram…"; log("X5: odbierz"); odswiez();
        final boolean dr = druga;
        ROB.execute(() -> {
            try { ((TelecomManager) app.getSystemService(Context.TELECOM_SERVICE)).acceptRingingCall(); } catch (Throwable t) { log("  Android odmówił: " + t.getClass().getSimpleName()); }
            if (minelo(2500, () -> stan != DZWONI)) return;
            log("  nadal dzwoni – próbuję przyciskiem słuchawki");
            sluchawka();
            if (!minelo(2500, () -> stan != DZWONI)) H.post(() -> oddajRadiu(dr ? "Odbierz drugą rozmowę na ekranie radia" : "Odbierz na ekranie radia"));
        });
    }

    static void odrzuc() {
        if (stan != DZWONI || robi.equals("Odrzucam…")) return;
        robi = "Odrzucam…"; odrzucona = true; log("X5: odrzuć" + (druga ? " drugą" : "")); odswiez();
        if (druga) {   // „rozłącz” Androida mogłoby skończyć trwającą rozmowę – tylko polecenie dla czekającej, inaczej zostaje bez odpowiedzi
            final Linia l = wStanie(L_DRUGA, L_PRZYCHODZI);
            ROB.execute(() -> {
                String w = Hfp.odrzuc(app, urzadzenie()); log("  odrzucenie drugiej: " + (w == null ? "ok" : w));
                H.post(() -> { if (l != null) ignorowana = l.id; if (w != null) { uwaga = "Druga osoba usłyszy, że nie odbierasz"; H.postDelayed(() -> { uwaga = ""; odswiez(); }, 5000); } robi = ""; przelicz(); });
            });
            return;
        }
        zakoncz("Odrzuć na ekranie radia");
    }

    static void rozlacz() {
        if (stan != TRWA && stan != WYBIERA || robi.equals("Rozłączam…")) return;
        robi = "Rozłączam…"; log("X5: rozłącz"); odswiez();
        zakoncz("Rozłącz na ekranie radia");
    }

    private static void zakoncz(String zapas) {
        final int ile = LINIE.size();
        ROB.execute(() -> {
            boolean ok = false;
            try { ok = ((TelecomManager) app.getSystemService(Context.TELECOM_SERVICE)).endCall(); } catch (Throwable t) { log("  Android odmówił: " + t.getClass().getSimpleName()); }
            java.util.function.BooleanSupplier koniec = () -> stan == BRAK || stan == KONIEC || ile > 1 && LINIE.size() < ile;
            if (minelo(ok ? 3500 : 1200, koniec)) { H.post(() -> { robi = ""; odswiez(); }); return; }
            log("  nadal trwa – jeszcze raz");
            try { ((TelecomManager) app.getSystemService(Context.TELECOM_SERVICE)).endCall(); } catch (Throwable ignored) { }
            if (!minelo(2500, koniec)) H.post(() -> oddajRadiu(zapas));
        });
    }

    private static boolean minelo(long ms, java.util.function.BooleanSupplier ok) {
        long t0 = SystemClock.elapsedRealtime();
        while (SystemClock.elapsedRealtime() - t0 < ms) { if (ok.getAsBoolean()) return true; try { Thread.sleep(100); } catch (InterruptedException e) { return true; } }
        return ok.getAsBoolean();
    }

    private static void sluchawka() {
        try {
            AudioManager a = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK)); a.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK));
        } catch (Throwable t) { log("  przycisk słuchawki: " + t.getClass().getSimpleName()); }
    }

    /** X5 schodzi z ekranu, zostaje fabryczny telefon – do końca tego połączenia. */
    static void oddajRadiu(String powod) {
        if (stan == BRAK || stan == KONIEC) return;
        log("oddaję ekran radiu: " + powod);
        pomin = true; robi = ""; odswiez();
        try { Intent i = app.getPackageManager().getLaunchIntentForPackage(DIALER); if (i == null) i = new Intent(Intent.ACTION_MAIN).setClassName(DIALER, DIALER + ".TelecomActivity"); app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable t) { log("  ekran radia: " + t.getClass().getSimpleName()); }
        try { android.widget.Toast.makeText(app, powod, android.widget.Toast.LENGTH_LONG).show(); } catch (Throwable ignored) { }
    }

    static void wycisz(boolean w) {
        wyciszony = w;
        Motyw.prefs(app).edit().putBoolean(P_WYCISZ, w).apply();
        odswiez();
        ROB.execute(() -> {
            boolean jest = mikrofon(w);
            H.post(() -> { if (jest != wyciszony) { wyciszony = jest; if (stan == TRWA || stan == WYBIERA) powiedz(w ? "Radio nie wyciszyło mikrofonu" : "Radio nie włączyło mikrofonu"); } odswiez(); });
        });
    }

    private static boolean mikrofon(boolean w) {
        AudioManager a = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        boolean jest = w;
        for (int i = 0; i < 3; i++) {
            String o = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMicMuted", w).tekst;
            try { a.setMicrophoneMute(w); } catch (Throwable ignored) { }
            Boolean r = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "isMicMuted").tak();
            jest = r != null ? r : a.isMicrophoneMute();
            log("  mikrofon " + (w ? "wyciszony" : "włączony") + ": " + o + ", radio mówi " + r);
            if (jest == w) break;
            try { Thread.sleep(200); } catch (InterruptedException e) { break; }
        }
        return jest;
    }

    private static void powiedz(String t) { uwaga = t; odswiez(); H.postDelayed(() -> { if (uwaga.equals(t)) { uwaga = ""; odswiez(); } }, 5000); }

    static boolean naIphonie() { return dzwiek == 0 && stan == TRWA && (od <= 0 || teraz() - od > 2500); }

    static void przenies(boolean naIphone) {
        if (stan != TRWA || !robi.isEmpty()) return;
        robi = naIphone ? "Przenoszę na iPhone'a…" : "Przenoszę do auta…"; log("X5: " + robi); odswiez();
        ROB.execute(() -> {
            String w = ProbyNowe.dzwiekRozmowy(!naIphone); log("  dźwięk: " + w);
            boolean ok = w.equals(naIphone ? "w telefonie" : "w aucie");
            if (ok && !naIphone && !wyciszony) mikrofon(false);   // po powrocie rozmówca ma nas słyszeć
            H.post(() -> { robi = ""; if (ok) dzwiek = naIphone ? 0 : 2; else powiedz(naIphone ? "Radio nie przeniosło. Przełącz na iPhonie." : "Radio nie przeniosło. Wybierz auto na iPhonie."); odswiez(); });
        });
    }

    private static BluetoothDevice urzadzenie() {
        try { Object h = Sterowanie.hfp(); List<?> u = h == null ? null : (List<?>) h.getClass().getMethod("getConnectedDevices").invoke(h); return u == null || u.isEmpty() ? null : (BluetoothDevice) u.get(0); } catch (Throwable t) { return null; }
    }

    static void klawisz(char x) {
        wybrane = wybrane.length() > 17 ? wybrane.substring(1) + x : wybrane + x; odswiez();
        ROB.execute(() -> { String w = Hfp.klawisz(app, urzadzenie(), x); if (w != null) { log("klawisz: " + w); H.post(() -> powiedz("Radio nie przyjęło klawisza. Użyj iPhone'a.")); } else log("klawisz poszedł"); });
    }

    // ------------------------------------------------------------------ głośność rozmowy (test 23.12: strumienie 0 i 6)
    private static void czytajGlos() {
        try { AudioManager a = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE); glosMax = Math.max(1, a.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)); glos = a.getStreamVolume(AudioManager.STREAM_VOICE_CALL); } catch (Throwable ignored) { }
    }

    static int maksGlos(Context c) { if (app == null) app = c.getApplicationContext(); if (glos < 0) czytajGlos(); return glosMax; }
    static int czytajGlos(Context c) { if (app == null) app = c.getApplicationContext(); czytajGlos(); return Math.max(1, glos); }
    static void ustawGlos(Context c, int v) { if (app == null) app = c.getApplicationContext(); ustawGlos(v); }
    static void ustawGlos(int v) {
        final int x = Math.max(1, Math.min(glosMax, v)); glos = x;
        ROB.execute(() -> { if (x != glos) return; AudioManager a = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE); for (int s : new int[] { AudioManager.STREAM_VOICE_CALL, 6 }) try { a.setStreamVolume(s, x, 0); } catch (Throwable t) { log("głośność rozmowy: " + t.getClass().getSimpleName()); } });
    }

    /** Zmiana przyciskiem (kierownica, radio) w czasie rozmowy: suwak na ekranie albo pasek głośności. */
    static void glosnosc(Context c, int strumien, int v) {
        if (stan == BRAK || strumien != AudioManager.STREAM_VOICE_CALL && glos == v) return;
        glos = v; RozmowaEkran.suwak();
        pasekGlosnosci(c);
    }

    /** true = trwa rozmowa, więc fabryczne okienko pokazuje jej głośność (nie muzyki). */
    static boolean pasekGlosnosci(Context c) {
        if (stan != TRWA && stan != WYBIERA) return false;
        if (glos < 0) czytajGlos();
        if (pasek || pomin || klawiatura || !RozmowaEkran.widac()) PasekGlosnosci.rozmowa(glos, glosMax);
        return true;
    }

    // ================================================================== okno
    static void zwin(boolean z) {
        pasek = z; klawiatura = false; powrotow = 0; log(z ? "zwinięta do paska" : "cały ekran"); odswiez();
        if (z) wrocX5();
    }

    /** Domek albo wstecz na radiu w czasie rozmowy: chce coś zobaczyć – zostaje pasek. */
    static void przyciskRadia(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN || pasek || pomin || stan != TRWA && stan != WYBIERA) return;
        if (e.getKeyCode() == KeyEvent.KEYCODE_HOME || e.getKeyCode() == KeyEvent.KEYCODE_BACK) H.post(() -> { if (klawiatura && e.getKeyCode() == KeyEvent.KEYCODE_BACK) { klawiatura = false; odswiez(); } else zwin(true); });
    }

    /** Aplikacja na ekranie się zmieniła (usługa dostępności). */
    static void okno(String p) {
        H.post(() -> {
            boolean k = p.equals(KameraCofania.PAKIET) && !KameraCofania.blokada(app);
            if (k != kamera) { kamera = k; odswiez(); }        // cofanie z kamerą: obraz ważniejszy
            if (p.equals(DIALER) && pasek && !pomin && stan != BRAK && stan != KONIEC) wrocX5();
        });
    }

    /** Pasek na dole ma sens tylko nad X5: fabryczny ekran telefonu schodzi. Gdy wraca uparcie – pokazujemy cały ekran X5. */
    private static void wrocX5() {
        if (++powrotow > 5) { log("ekran radia wraca uparcie – cały ekran X5"); pasek = false; odswiez(); return; }
        H.postDelayed(() -> {
            Glowna g = Glowna.ja;
            if (!pasek || pomin || stan == BRAK || g != null && g.naWierzchu) return;
            try { if (g != null) g.wrocNaWierzch(); else app.startActivity(new Intent(app, Glowna.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); } catch (Throwable t) { log("powrót X5: " + t.getClass().getSimpleName()); }
            H.postDelayed(() -> { Glowna x = Glowna.ja; if (pasek && !pomin && stan != BRAK && stan != KONIEC && Klawisze.naEkranie.equals(DIALER) && (x == null || !x.naWierzchu)) wrocX5(); }, 1300);
        }, 120);
    }

    /** X5 wszedł na ekran albo zszedł: pasek „Nieodebrane” tylko nad X5. */
    static void x5(boolean widac) { if (nieodebrane != null) { odswiez(); if (widac) { H.removeCallbacks(TIK); H.post(TIK); } } }

    static void odNowaNasluch() { if (odb != null) try { app.unregisterReceiver(odb); } catch (Throwable ignored) { } odb = null; H.removeCallbacksAndMessages(null); odNowa(); }

    static void bezUslugi() { RozmowaEkran.zdejmij(); }

    static void zamknijNieodebrane() { nieodebrane = null; odswiez(); }

    static void oddzwon() {
        Osoba o = nieodebrane; Glowna g = Glowna.ja;
        nieodebrane = null; odswiez();
        if (o != null && g != null && !o.numer.isEmpty()) new Telefon(g).polacz(o.kto(), o.numer);
    }

    static boolean pokazNieodebrane() {
        if (nieodebrane == null || stan != BRAK) return false;
        Glowna g = Glowna.ja;
        long t = System.currentTimeMillis() - nieodebraneKiedy;
        if (t > (g != null && g.nawi != null && g.nawi.prowadzi ? 20_000L : 180_000L)) { nieodebrane = null; return false; }
        return g != null && g.naWierzchu;
    }

    static String kiedyNieodebrane() { long m = (System.currentTimeMillis() - nieodebraneKiedy) / 60_000; return m < 1 ? "Nieodebrane przed chwilą" : "Nieodebrane, " + m + " min temu"; }

    static String czas() { long s = od <= 0 ? 0 : (teraz() - od) / 1000; return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60); }

    static void odswiez() {
        if (Looper.myLooper() != Looper.getMainLooper()) { H.post(Rozmowa::odswiez); return; }
        if (app == null) return;
        try { RozmowaEkran.pokaz(app); } catch (Throwable t) { log("ekran: " + t); RozmowaEkran.zdejmij(); }
    }

    static String raport(Context c) {
        StringBuilder s = new StringBuilder("\n=== EKRAN ROZMOWY X5 (bez nazwisk i numerów) ===\n").append(wlaczony(c) ? "włączony" : "wyłączony").append(", klawiatura w rozmowie: ").append(Hfp.kod(c, "sendDTMF") > 0 ? "polecenie znane" : Hfp.kod(c, "sendDTMF") == 0 ? "jeszcze nie przeczytane" : "brak w tym Androidzie").append('\n');
        synchronized (HIST) { if (HIST.isEmpty()) s.append("  żadnej rozmowy od startu X5\n"); for (String l : HIST) s.append("  ").append(l).append('\n'); }
        return s.toString();
    }
}
