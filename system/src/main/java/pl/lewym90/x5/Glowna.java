package pl.lewym90.x5;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import android.net.Uri;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** X5 System – cały ekran radia. Ekrany budowane w kodzie (bez plików układu), w pikselach 1280×720. */
public class Glowna extends Activity {

    static final Locale PL = new Locale("pl", "PL");
    static final int W = 1280, H = 720;
    // kody przycisków kierownicy z testu 1.0 (▲ = CALL, ▼ = MEDIA_MODE, głosowy = MEDIA_NEXT); test w aucie może je nadpisać
    static final int KOD_GORA = KeyEvent.KEYCODE_CALL, KOD_DOL = 292, KOD_GLOS = KeyEvent.KEYCODE_MEDIA_NEXT;
    /** Dwa sposoby otwarcia CarPlay: ekran producenta „Połączenie telefoniczne → CarPlay” i aplikacja CarLetter. */
    static final String[][] CARPLAY = { { "com.imotor.phoneconnect", "com.imotor.phoneconnect.Carplay" }, { "com.carletter.car", "com.carletter.car.ui.CarletterActivity" } };
    static final String P_GMAPS = "com.google.android.apps.maps", P_HERE = "com.here.app.maps";
    /** Nawigacja otwierana z mapy na Starcie – pierwsza zainstalowana, chyba że wybrano inną w Ustawieniach. */
    static final String[] NAWI_KOLEJNOSC = { "net.osmand.plus", "net.osmand", P_HERE, P_GMAPS };

    final Handler h = new Handler(Looper.getMainLooper());
    final Zrodla zrodla = new Zrodla(this);   // włączanie źródeł muzyki bez aplikacji producenta
    Motyw m;
    FrameLayout root, ekran;
    String biezacy = "start";
    String sekcja = "dozrobienia";
    private boolean nocPasa;           // stan nieba na pasie, gdy był budowany ekran
    private Widoki.Niebo niebo;        // „żywe niebo” na pasie Startu (null, gdy go nie ma)
    StartNowy start;                   // nowy wygląd Startu (A–D) albo null = obecny
    KartaKalendarza karta;             // otwarta karta Kalendarza na Starcie albo null
    Telefon telefon;                   // ekran Telefon (od 1.8), gdy otwarty
    private StartZegary.TarczaMuzyki tarczaMuz;   // „Zegary X5”: okładka w tarczy na ekranie Muzyka
    boolean kalOtwarty;                // karta ma być otwarta (przetrwa przebudowę ekranu)
    OtwarteAplikacje otwarte;          // panel „Otwarte aplikacje” (od 1.14) albo null
    boolean aplOtwarte;                // panel ma być otwarty (przetrwa przebudowę ekranu)
    SprawdzKierownice kierownica;      // „Sprawdź przyciski” kierownicy (null = nie trwa)
    Nawigacja nawi;                    // moja nawigacja (strona lewym90.github.io/nawigacja) – warstwa pod ekranem
    private String poNawigacji = "start";   // dokąd wraca przycisk „X5” z nawigacji
    private boolean usluga = false;          // działa usługa „nawigacja prowadzi”
    boolean naWierzchu = false;
    static volatile Glowna ja;          // działający ekran X5 (dla okien rozmowy i paska głośności)
    volatile long zszedl = 0;           // kiedy X5 ostatnio zszedł z ekranu
    /** Czy X5 jest teraz na ekranie (do testu możliwości: usługa w tle sprawdza, czy pokazywanie się udało). */
    static volatile boolean widoczna = false;
    boolean zewnetrzna = false;   // X5 właśnie otworzył inną aplikację (nawigację, radio…) – wtedy pokazujemy przycisk powrotu
    private View powrot;

    // dane
    Dane.Pogoda pogoda;
    List<Dane.Wpis> wpisy;
    String bladKalendarza = null;
    double lat = Double.NaN, lon = Double.NaN;
    float kurs = 0, predkosc = 0;
    String miasto = "";
    private long pogodaPobrana = 0, kalendarzPobrany = 0;
    private boolean pobieraPogode, pobieraKalendarz, pasJasny;

    Odtwarzacz odt;
    final Serwer serwer = new Serwer();
    private LocationManager lm;

    // widoki aktualizowane na bieżąco (null, gdy dany ekran nie jest pokazany)
    private TextView tvZegar, tvData, tvTemp, tvMiasto, tvStatus, tvL2, tvL3, tvZegarMaly;
    private Widoki.Pasy pasyKlas;
    private ImageView ivPogoda, ivStatus, ivL2;
    private LinearLayout chip, boxKal;
    private MapaView mapa;
    Styl wyglad;                       // tło, nagłówek, dok i przyciski ekranów w wybranym wyglądzie (od 1.8)
    private LinearLayout manewr, eta, chipCarPlay, chipyZrodel;
    private TextView tvManewr, tvManewrTekst, tvEta, tvPredkosc, tvGps;
    private ImageView ivManewr;
    private ImageView ivOkladka, ivPlay;
    private TextView tvZrodlo, tvTytul, tvWyk, tvAlbum, tvT1, tvT2;
    private boolean muzykaDuza;
    private TextView tvMapa;
    private LinearLayout mapaGuziki;
    private String mapaStan = "";
    private int szerTytulu, szerWyk;
    private Widoki.Pasek pasek;
    private LinearLayout muzykaTresc, muzykaBrak, postep;
    private TextView tvBrakTytul, tvBrakOpis;
    private TextView tvLog;
    private ScrollView logScroll;
    private ImageView ivQr;

    // diagnostyka
    final StringBuilder diagLog = new StringBuilder();
    volatile String raportDiag = "";
    private BroadcastReceiver nasluch;
    private Runnable nasluchZywy;
    private long nasluchDo = 0;

    private static final Map<String, Bitmap> OBRAZY = new HashMap<>();
    /** Warstwa nad ekranem: nowa wersja, fotoradary, SMS (od 1.10). */
    Wierzch wierzch;
    /** Ikonki przy zegarze (Wi-Fi, jazda służbowa) – od 1.11 na każdym ekranie. */
    StatusIkony status;
    private android.net.ConnectivityManager.NetworkCallback siec;

    // ================================================================== cykl życia
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        EkranGlowny.pilnujAwarii(this);
        try { Sterowanie.poStarcie(this); } catch (Throwable ignored) { }   // przerwana próba „Sterowanie radiem” – powrót wartości
        Ui.czcionki(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pelnyEkran();
        ja = this;
        root = new FrameLayout(this);
        ekran = new FrameLayout(this);
        ekran.setClickable(true);   // puste miejsca ekranu nie przepuszczają stuknięć do schowanej nawigacji
        nawi = new Nawigacja(this);
        nawi.zmiana = this::nawiZmiana;
        root.addView(nawi.warstwa, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(ekran, new FrameLayout.LayoutParams(W, H));
        root.addOnLayoutChangeListener((v, l, t, r, bt, ol, ot, or, ob) -> skaluj());
        setContentView(root);
        SharedPreferences p = Motyw.prefs(this);
        lat = Double.longBitsToDouble(p.getLong("lat", Double.doubleToLongBits(51.2465)));
        lon = Double.longBitsToDouble(p.getLong("lon", Double.doubleToLongBits(22.5684)));
        miasto = p.getString("miasto", "");
        odt = new Odtwarzacz(this);
        serwer.kalendarz = adres -> h.post(() -> {
            Motyw.prefs(this).edit().putString("kalendarz", adres).apply();
            kalendarzPobrany = 0; bladKalendarza = null;
            Toast.makeText(this, "Kalendarz połączony", Toast.LENGTH_LONG).show();
            pobierzKalendarz();
            if (biezacy.equals("ustawienia")) zbuduj();
        });
        serwer.kod = () -> KodDzwieku.raport(this);
        serwer.start();
        Sluch.posprzataj(this);
        RadioFm.zmiana = this::radioZmiana;
        RadioInternet.skok = o -> RadioEkran.skok(this, o);
        RadioInternet.powrot = f -> RadioEkran.naFm(this, f);
        RadioFm.start(this);
        Sluchacz.zmiana = () -> h.post(this::odswiezNawigacje);
        // od 1.4 domyślnie moja nawigacja (raz przestawiamy także wcześniejszy wybór OsmAnd / HERE / Google)
        if (!p.getBoolean("nawi_14", false)) p.edit().putString("nawi", NAWI_WLASNA).putBoolean("nawi_14", true).apply();
        if (getIntent() != null && "nawigacja".equals(getIntent().getStringExtra("ekran"))) biezacy = "nawigacja";
        zbuduj();
        // nawigację wczytujemy chwilę po starcie, żeby po stuknięciu mapy była od razu gotowa
        h.postDelayed(() -> { if (nawiWlasna() && !isFinishing()) nawi.utworz(); }, 6000);
        Aktualizacja.sluchacz = () -> { if (wierzch != null) wierzch.aktualizacja(); if ("ustawienia".equals(biezacy) && ("system".equals(sekcja) || "dozrobienia".equals(sekcja))) zbuduj(); };
        Fotoradary.ekran = a -> { if (wierzch != null) wierzch.alert(a); };
        Komunikaty.glos = nawi.glos;
        MapaView.dlugie = () -> Fotoradary.zglos(this, nawi.prowadzi ? limitNawi() : 0);
        Zagrozenia.pobierzWTle(this, false);
        Punkty.pobierzWTle(this, false, null);
        Stacje.pobierzWykaz(this);
        Jazda.odbiorca = (kto, nr, tekst) -> h.post(() -> { if (wierzch != null) wierzch.sms(kto, nr, tekst); });
        Komputer.sluchacz = () -> h.post(() -> { if (ekran != null) pasekStacji(); });
        Kilometrowka.sluchacz = () -> h.post(() -> {
            if (status != null) status.odswiez();
            if ("ustawienia".equals(biezacy) && "kilometrowka".equals(sekcja) && !Okna.otwarte(this)) zbuduj();
        });
        try {
            siec = new android.net.ConnectivityManager.NetworkCallback() {
                @Override public void onAvailable(android.net.Network n) { h.post(Glowna.this::zmianaSieci); }
                @Override public void onLost(android.net.Network n) { h.post(Glowna.this::zmianaSieci); }
                @Override public void onCapabilitiesChanged(android.net.Network n, android.net.NetworkCapabilities c) { h.post(Glowna.this::zmianaSieci); }
            };
            ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).registerDefaultNetworkCallback(siec);
        } catch (Throwable ignored) { siec = null; }
        StatusIkony.zapiszZmiane(this);
        Kilometrowka.bicie(this);   // jazda służbowa sprzed zgaszenia auta kończy się, zanim cokolwiek pokażemy
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        naWierzchu = true;
        Rozmowa.start(this); Rozmowa.x5(true);
        if (pogodaEkran != null) pogodaEkran.niebo.invalidate();
        widoczna = true;
        zewnetrzna = false;
        ukryjPowrot();
        pelnyEkran();
        Klawisze.przechwyt = this::obsluzKlawisz;
        Mozliwosci.x5Widoczny(this);
        PoOdpaleniu.x5Widoczny(this);
        EkranGlowny.x5Widoczny(this);
        // po długim postoju X5 zaczyna od Startu (chyba że trwa test albo moja nawigacja prowadzi)
        if (PoOdpaleniu.doStartu) {
            PoOdpaleniu.doStartu = false;
            if (kierownica == null && Sprawdzian.czesc < 0 && !biezacy.equals("start") && !(biezacy.equals("nawigacja") && nawi.prowadzi)) { biezacy = "start"; kalOtwarty = false; zbuduj(); }
        }
        if (biezacy.equals("ustawienia") || biezacy.equals("sprawdzian") && !Okna.otwarte(this)) zbuduj();
        Sluchacz.przypnij(this);
        odt.start(() -> h.post(this::odswiezMuzyke));
        startLokalizacji();
        h.removeCallbacks(tik); h.post(tik);
        pobierzPogode(); pobierzKalendarz();
        odswiezMuzyke(); odswiezNawigacje();
        nawi.powiedzCzyPod();
        Jazda.start(this);
        Aktualizacja.sprawdz(this, false);
        Aktualizacja.poZgodzie(this);
    }

    @Override protected void onPause() {
        super.onPause();
        if (szybkie != null) szybkie.obudz();
        naWierzchu = false; zszedl = System.currentTimeMillis();
        widoczna = false;
        Rozmowa.x5(false);
        Asystent.przerwij(this); Haslo.stop();
        nawi.powiedzCzyPod();
        Klawisze.przechwyt = null;
        if (zewnetrzna && !isFinishing()) pokazPowrot();
        h.removeCallbacks(tik);
        // gdy moja nawigacja prowadzi, GPS zostaje włączony także w tle (usługa „nawigacja prowadzi” trzyma pełną częstotliwość)
        if (lm != null && !nawi.prowadzi) try { lm.removeUpdates(lokalizacja); } catch (Throwable ignored) { }
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && "nawigacja".equals(i.getStringExtra("ekran"))) pokaz("nawigacja");
        if (i != null && EkranGlowny.AKCJA_DOM.equals(i.getAction())) przyciskDom();
    }

    /** Domek radia (od 1.12.1, gdy X5 jest ekranem głównym): jak na telefonie – na Start. */
    private void przyciskDom() {
        if (kierownica != null) return;                     // sprawdzanie przycisków trwa
        if (Sprawdzian.czesc >= 0 && !naWierzchu) return;  // wrócił domkiem z radia – test czeka w tym samym miejscu
        if (EkranGlowny.autoZgaszone(this)) return;        // to radio przed snem, nie kierowca – ekran zostaje jak był
        if (telefon != null && telefon.otwartaNakladka()) telefon.zamknijNakladke();
        if (Asystent.zajety()) { Asystent.zamknij(this); return; }
        if (szybkie != null && szybkie.wygaszony()) { szybkie.obudz(); return; }
        if (szybkie != null && szybkie.otwarty()) { szybkie.zamknij(); return; }
        if (otwarte != null && otwarte.otwarty()) { otwarte.zamknijPanel(); return; }
        if (biezacy.equals("nawigacja")) { wrocZNawigacji(); return; }
        if (biezacy.equals("start") && karta != null) { karta.zamknij(); return; }
        if (!biezacy.equals("start")) pokaz("start");
    }

    @Override protected void onActivityResult(int kod, int wynik, Intent dane) {
        super.onActivityResult(kod, wynik, dane);
        if (kod == EkranGlowny.KOD_ROLI) { EkranGlowny.wynikRoli(this, wynik); if (biezacy.equals("ustawienia")) zbuduj(); }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if (ja == this) ja = null;
        try { Sterowanie.sprzatnij(this); } catch (Throwable ignored) { }
        RadioInternet.zatrzymaj(); RadioFm.zmiana = null; RadioInternet.skok = null; RadioInternet.powrot = null; RadioFm.stop();
        serwer.stop();
        odt.stop();
        ukryjPowrot();
        nawi.zniszcz();
        if (usluga) { usluga = false; NawiUsluga.stop(this); }
        if (lm != null) try { lm.removeUpdates(lokalizacja); } catch (Throwable ignored) { }
        Sluchacz.zmiana = null;
        Aktualizacja.sluchacz = null; Fotoradary.ekran = null; Jazda.odbiorca = null; Komunikaty.glos = null; MapaView.dlugie = null;
        Kilometrowka.sluchacz = null; Komputer.sluchacz = null;
        if (siec != null) try { ((android.net.ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE)).unregisterNetworkCallback(siec); } catch (Throwable ignored) { }
        zakonczNasluch();
    }

    @Override public void onWindowFocusChanged(boolean f) {
        super.onWindowFocusChanged(f);
        if (f) pelnyEkran();
        try { KameraCofania.fokusX5(this, f); } catch (Throwable ignored) { }
    }

    @Override public void onRequestPermissionsResult(int kod, String[] u, int[] w) {
        if (kod == 1) startLokalizacji();
        if (kod == 4 || kod == 2) { Telefon.wczytano = 0; Telefon.kontakty = null; }
        if ((kod == 4 || kod == 5) && biezacy.equals("telefon")) zbuduj();
        if (kod == 6 || kod == 8) Jazda.start(this);
        if (kod == 9 && Haslo.mikrofon(this)) Asystent.zacznij(this, "przycisk");
        if (biezacy.equals("ustawienia") || biezacy.equals("sprawdzian")) zbuduj();
    }

    @Override public void onBackPressed() {
        if (Asystent.zajety()) { Asystent.zamknij(this); return; }
        if (szybkie != null && szybkie.wygaszony()) { szybkie.obudz(); return; }
        if (szybkie != null && szybkie.otwarty()) { szybkie.zamknij(); return; }
        if (otwarte != null && otwarte.otwarty()) { otwarte.zamknijPanel(); return; }
        if (biezacy.equals("start") && karta != null) { karta.zamknij(); return; }
        if (telefon != null && telefon.otwartaNakladka()) { telefon.zamknijNakladke(); return; }
        if (biezacy.equals("kierownica")) { koniecKierownicy(); return; }
        if (biezacy.equals("sprawdzian") && sprawdzian != null) { sprawdzian.wstecz(); return; }
        if (biezacy.equals("nawigacja")) { wrocZNawigacji(); return; }
        if (biezacy.equals("komputer") && KomputerEkran.form != null) { KomputerEkran.form = null; zbuduj(); return; }
        if (biezacy.equals("radio") && RadioEkran.wstecz()) { zbuduj(); return; }
        if (!biezacy.equals("start")) { pokaz("start"); return; }
        // na Starcie przycisk Wstecz nic nie robi – to jest ekran główny
    }

    private void pelnyEkran() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void skaluj() {
        int rw = root.getWidth(), rh = root.getHeight();
        if (rw == 0 || rh == 0) return;
        float s = Math.min(rw / (float) W, rh / (float) H);
        ekran.setPivotX(0); ekran.setPivotY(0);
        ekran.setScaleX(s); ekran.setScaleY(s);
        ekran.setTranslationX((rw - W * s) / 2f); ekran.setTranslationY((rh - H * s) / 2f);
    }

    // ================================================================== zegar i odświeżanie
    private long ostatniaMinuta = -1;
    private final Runnable tik = new Runnable() {
        @Override public void run() {
            long t = System.currentTimeMillis();
            long minuta = t / 60000;
            if (minuta != ostatniaMinuta) {
                ostatniaMinuta = minuta;
                odswiezZegar();
                if (m != null && m.tryb.equals("auto") && pogoda != null && pogoda.noc(t) != m.ciemny) { zbuduj(); }
                ustawNiebo();
                SzybkieUstawienia.zastosuj(Glowna.this);
                if (pogodaEkran != null) { pobierzCel(); if (!szybkieOtwarte && minuta % 10 == 0) zbuduj(); }   // „teraz” i pora dnia idą z czasem
                if (t - pogodaPobrana > 15 * 60_000L) pobierzPogode();
                Aktualizacja.sprawdz(Glowna.this, false);
                if (t - kalendarzPobrany > 5 * 60_000L) pobierzKalendarz(); else odswiezKalendarz();
                if (Sluchacz.nawigacja != null && t - Sluchacz.nawigacjaCzas > 10 * 60_000L) { Sluchacz.nawigacja = null; odswiezNawigacje(); }
                // mapa Polski skończyła się pobierać, gdy nie było otwartych Ustawień – podmień i przerysuj Start
                if (Motyw.prefs(Glowna.this).contains("mapa_dl") && PobieranieMapy.stan(Glowna.this)[0] == android.app.DownloadManager.STATUS_SUCCESSFUL && biezacy.equals("start")) zbuduj();
            }
            odswiezPostep();
            if (szybkie != null && szybkie.wygaszony() && rozmowa()) szybkie.obudz();   // dzwoni telefon
            if (RadioInternet.stan == RadioInternet.PAUZA && odt.graPakiet(Odtwarzacz.P_FM)) RadioInternet.zatrzymaj();
            boolean fm = odt.graPakiet(Odtwarzacz.P_FM) && !RadioInternet.aktywne();
            RadioFm.tik(fm);
            if (biezacy.equals("radio") || biezacy.equals("start") || biezacy.equals("muzyka")) RadioInternet.tytuly(Glowna.this, fm || RadioInternet.aktywne() ? RadioEkran.teraz() : null);
            if (radioEkran != null) radioEkran.odswiez();
            if (Asystent.zajety() && (rozmowa() || Rozmowa.stan != Rozmowa.BRAK)) Asystent.przerwij(Glowna.this);
            Haslo.sprawdz(Glowna.this); if (t / 1000 % 10 == 0) Adresy.przygotuj(Glowna.this);
            if (sprawdzian != null) sprawdzian.tik();
            h.postDelayed(this, 1000 - (t % 1000) + 5);
        }
    };

    private void odswiezZegar() {
        if (start != null) start.odswiez(StartNowy.ZEGAR);
        Date d = new Date();
        String g = new SimpleDateFormat("H:mm", PL).format(d);
        if (tvZegar != null) tvZegar.setText(g);
        if (tvZegarMaly != null) tvZegarMaly.setText(g);
        if (tvData != null) tvData.setText(new SimpleDateFormat("EEEE, d MMMM", PL).format(d).toUpperCase(PL));
    }

    // ================================================================== budowa ekranów
    void pokaz(String co) { if (szybkie != null) szybkie.zamknij(); if (!co.equals("kierownica")) kierownica = null; if (!co.equals("sprawdzian")) Sprawdzian.opusc(this, false); if (!co.equals("komputer")) KomputerEkran.form = null; if (!co.equals("start")) kalOtwarty = false; biezacy = co; zbuduj(); }

    /** Czy jest noc – ze wschodu i zachodu słońca (pogoda), a zanim przyjdzie – z kalendarza. Niezależne od motywu. */
    boolean nocTeraz() { return pogoda != null && pogoda.wschod > 0 ? pogoda.noc(System.currentTimeMillis()) : Motyw.nocZegar(); }

    void zbuduj() {
        m = Motyw.wczytaj(this, pogoda == null ? null : pogoda.noc(System.currentTimeMillis()));
        Motyw.ostatni = m;
        Ui.czcionkiStylu(this, m.styl);
        PasekGlosnosci.przygotuj(); Rozmowa.odswiez();
        wyglad = new Styl(this);
        nocPasa = nocTeraz();
        boolean naw = biezacy.equals("nawigacja");
        root.setBackgroundColor(m.bg);
        ekran.setBackgroundColor(m.bg);
        if (status != null) status.usun();
        ekran.removeAllViews();
        ekran.setClipChildren(true); ekran.setClipToPadding(true);   // „Ceramika” to wyłącza (cienie) – po zmianie wyglądu przewijane listy wychodziły poza swoje pole
        status = new StatusIkony(this);
        start = null; karta = null; telefon = null; tarczaMuz = null; otwarte = null; poblize = null; pogodaEkran = null; komputer = null; sprawdzian = null; radioEkran = null;
        ekran.setVisibility(naw ? View.GONE : View.VISIBLE);
        nawi.pokaz(naw);
        tvZegar = tvData = tvTemp = tvMiasto = tvStatus = tvL2 = tvL3 = tvZegarMaly = null;
        ivPogoda = ivStatus = ivL2 = null; chip = boxKal = null; mapa = null; manewr = eta = null; niebo = null;
        tvManewr = tvManewrTekst = tvEta = tvPredkosc = tvGps = null; ivManewr = null;
        ivOkladka = ivPlay = null; tvZrodlo = tvTytul = tvWyk = tvAlbum = tvT1 = tvT2 = null; tvMapa = null; mapaGuziki = null; mapaStan = ""; pasek = null; muzykaTresc = muzykaBrak = postep = null;
        tvBrakTytul = tvBrakOpis = null; tvLog = null; logScroll = null; ivQr = null; chipCarPlay = null; chipyZrodel = null;
        switch (biezacy) {
            case "kierownica": if (kierownica == null) kierownica = new SprawdzKierownice(this); kierownica.buduj(); break;
            case "muzyka": ekranMuzyka(); break;
            case "aplikacje": ekranAplikacje(); break;
            case "telefon": ekranTelefon(); break;
            case "poblize": ekranPoblize(); break;
            case "komputer": ekranKomputer(); break;
            case "pogoda": ekranPogoda(); break;
            case "radio": ekranRadio(); break;
            case "sprawdzian": sprawdzian = new Sprawdzian(this); sprawdzian.buduj(ekran); break;
            case "ustawienia": ekranUstawienia(); break;
            case "nawigacja": break;   // cały ekran to strona nawigacji (warstwa pod spodem)
            default: ekranStart();
        }
        odswiezZegar(); odswiezPogode(); odswiezKalendarz(); odswiezMuzyke(); odswiezNawigacje(); odswiezPozycje();
        if (m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(ekran);   // cienie kart wychodzą poza ich obrys
        status.dodaj();
        pasekStacji();
        if (aplOtwarte && !naw) pokazOtwarte();
        if (szybkieOtwarte && !naw) pokazSzybkie();
        SzybkieUstawienia.zastosuj(this);
        if (wierzch == null) wierzch = new Wierzch(this);
        wierzch.doEkranu();
        Asystent.odswiez(this); Haslo.sprawdz(this);
    }

    /** Panel „Otwarte aplikacje” (przycisk przy zegarze). */
    void pokazOtwarte() {
        if (otwarte == null) otwarte = new OtwarteAplikacje(this);
        otwarte.pokaz();
    }

    // ------------------------------------------------------------------ START
    private void ekranStart() {
        String styl = StartNowy.styl(this);
        if (!styl.equals(StartNowy.KLASYCZNY)) {
            start = StartNowy.utworz(this, styl);
            ekran.setBackgroundColor(start.tlo());
            root.setBackgroundColor(start.tlo());
            start.buduj();
            if (kalOtwarty) { karta = new KartaKalendarza(this, styl); karta.pokaz(); }
            return;
        }
        boolean zdjecie = m.tloZdjecie();
        // pas zawsze w jasności motywu (zdjęcie i żywe niebo); niebo pokazuje prawdziwą porę dnia i pogodę
        boolean pasCiemny = m.ciemny;
        pasJasny = !pasCiemny;
        int bTxt = pasCiemny ? 0xFFEEE8E2 : 0xFF1A1C20, bSub = pasCiemny ? 0xFFD0C8C0 : 0xFF454B54, bDim = pasCiemny ? 0xFFB3AAA1 : 0xFF646B75;

        FrameLayout pas = Ui.w(ekran, new FrameLayout(this), 0, 0, W, 210);
        if (zdjecie) {
            pas.setBackgroundColor(m.bg);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageBitmap(obraz(m.plikTla()));
            pas.addView(iv, new FrameLayout.LayoutParams(W, 210));
            int b = m.bg & 0x00FFFFFF;
            View g = new View(this);
            g.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { 0xEB000000 | b, 0xCC000000 | b, b }));
            pas.addView(g, new FrameLayout.LayoutParams(900, 210));
        } else {
            float[] sn = stanNieba();
            niebo = new Widoki.Niebo(this, m.ciemny, sn[0] > 0, pogoda == null ? 1 : pogoda.kod, sn[1], sn[2] > 0);
            pas.addView(niebo, new FrameLayout.LayoutParams(W, 210));
        }
        View f = new View(this);
        f.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { m.bg & 0x00FFFFFF, m.bg }));
        Ui.w(pas, f, 0, 174, W, 36);

        LinearLayout rzad = Ui.poziom(this, 0);
        Ui.w(ekran, rzad, 40, 0, 880, 196);   // do x 920: dalej w pasie jest auto / znak BMW / słońce – napisy pogody nie wchodzą na obraz

        LinearLayout zeg = Ui.pion(this, 0);
        tvZegar = Ui.tekst(this, "", 112, bTxt, Ui.ZEGAR);
        tvZegar.setFontFeatureSettings("lnum");
        tvZegar.setEllipsize(null);
        // WRAP, nie domyślne MATCH: inaczej LinearLayout dawał zegarowi szerokość daty i „22:44” się ucinało
        zeg.addView(tvZegar, Ui.lp(Ui.WRAP, Ui.WRAP));
        tvData = Ui.tekst(this, "", 15, bTxt, Ui.J400);
        tvData.setLetterSpacing(0.27f);
        zeg.addView(tvData, Ui.lpM(Ui.WRAP, Ui.WRAP, 2, 10, 0, 0));
        zeg.addView(Ui.kreska(this, m.akcent), Ui.lpM(46, 2, 2, 12, 0, 0));
        rzad.addView(zeg, Ui.lp(Ui.WRAP, Ui.WRAP));
        rzad.addView(new View(this), Ui.lp(96, 1));   // miejsce na ikonki przy zegarze
        status.przy(tvZegar, false, true);
        rzad.addView(Ui.kreska(this, pasCiemny ? 0x24FFFFFF : 0x24000000), Ui.lpM(1, 104, 30, 0, 30, 0));

        LinearLayout pog = Ui.poziom(this, 14);
        ivPogoda = new ImageView(this);
        pog.addView(ivPogoda, Ui.lp(58, 48));
        LinearLayout pt = Ui.pion(this, 4);
        tvTemp = Ui.tekst(this, "–", 50, bTxt, Ui.J300);
        tvMiasto = Ui.tekst(this, "", 17, bSub, Ui.J400);
        pt.addView(tvTemp); pt.addView(tvMiasto);
        pog.addView(pt);
        rzad.addView(pog, Ui.lp(Ui.WRAP, Ui.WRAP));
        doPogody(pog);
        rzad.addView(Ui.kreska(this, pasCiemny ? 0x24FFFFFF : 0x24000000), Ui.lpM(1, 104, 30, 0, 30, 0));

        LinearLayout dr = Ui.pion(this, 0);
        chip = Ui.poziom(this, 8);
        chip.setPadding(12, 6, 12, 6);
        ivStatus = Ui.ikona(this, R.drawable.ic_warn, 0xFFFF8A78, 19);
        chip.addView(ivStatus);
        tvStatus = Ui.tekst(this, "…", 17, 0xFFFF8A78, Ui.J600);
        tvStatus.setLetterSpacing(0.06f);
        chip.addView(tvStatus);
        dr.addView(chip, Ui.lp(Ui.WRAP, Ui.WRAP));
        LinearLayout l2 = Ui.poziom(this, 8);
        ivL2 = Ui.ikona(this, R.drawable.ic_snow, pasCiemny ? 0xFFD6E4F5 : 0xFF285A8C, 19);
        l2.addView(ivL2);
        tvL2 = Ui.tekst(this, "", 19, pasCiemny ? 0xFFD6E4F5 : 0xFF285A8C, Ui.J400);
        l2.addView(tvL2);
        dr.addView(l2, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 10, 0, 0));
        tvL3 = Ui.tekst(this, "", 17, bDim, Ui.J400);
        dr.addView(tvL3, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 6, 0, 0));
        rzad.addView(dr, Ui.lpW(0, Ui.WRAP, 1));   // długa linia pogody skraca się sama – zegar nigdy („22:4…” przy szerokich cyfrach)

        // karty
        kartaKalendarz(20, 210, 372, 380);
        kartaMapa(408, 210, 464, 380);
        kartaMuzyka(888, 210, 372, 380, false);
        dok(null);
        if (kalOtwarty) { karta = new KartaKalendarza(this, styl); karta.pokaz(); }
    }

    private void kartaKalendarz(int x, int y, int w, int hh) {
        FrameLayout k = Ui.w(ekran, new FrameLayout(this), x, y, w, hh);
        k.setBackground(Ui.karta(m));
        boxKal = Ui.pion(this, 0);
        boxKal.setPadding(22, 20, 22, 20);
        k.addView(boxKal, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        k.setOnClickListener(v -> { if (adresKalendarza().isEmpty()) { sekcja = "kalendarz"; pokaz("ustawienia"); } else pokazKalendarz(); });
    }

    private void kartaMapa(int x, int y, int w, int hh) {
        FrameLayout k = Ui.w(ekran, new FrameLayout(this), x, y, w, hh);
        k.setBackground(Ui.karta(m));
        Ui.zaokraglij(k, 18);
        mapa = new MapaView(this, m.ciemny, m.akcent);
        k.addView(mapa, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        View ramka = new View(this);
        ramka.setBackground(Ui.pelne(0, 18, m.ciemny ? m.akcentA(0x42) : 0x14000000, 1));
        k.addView(ramka, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        tvGps = Ui.tekst(this, "Szukam sygnału GPS…", 18, m.sub, Ui.J400);
        tvGps.setGravity(Gravity.CENTER);
        Ui.w(k, tvGps, 0, hh / 2 - 12, w, 30);

        manewr = Ui.pion(this, 4);
        manewr.setPadding(16, 12, 20, 14);
        manewr.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        LinearLayout r1 = Ui.poziom(this, 12);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        ivManewr = Ui.ikona(this, R.drawable.ic_turn, m.txt, 52);
        r1.addView(ivManewr, Ui.lp(52, 52));
        tvManewr = Ui.tekst(this, "", 40, m.txt, Ui.J300);
        r1.addView(tvManewr);
        manewr.addView(r1);
        tvManewrTekst = Ui.tekst(this, "", 19, m.sub, Ui.J400);
        tvManewrTekst.setMaxWidth(w - 130);
        tvManewrTekst.setSingleLine(false); tvManewrTekst.setMaxLines(2);
        manewr.addView(tvManewrTekst);
        pasyKlas = new Widoki.Pasy(this, 46, 52, m.txt, (m.txt & 0xFFFFFF) | 0x4D000000, (m.txt & 0xFFFFFF) | 0x33000000, m.akcentA(m.ciemny ? 0x38 : 0x26), Ui.J400);
        manewr.addView(pasyKlas, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 10, 0, 0));
        FrameLayout.LayoutParams lm1 = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        lm1.leftMargin = 14; lm1.topMargin = 14;
        k.addView(manewr, lm1);


        eta = Ui.poziom(this, 14);
        eta.setPadding(18, 0, 18, 0);
        eta.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        tvEta = Ui.auto(Ui.tekst(this, "", 22, m.txt, Ui.J400), 15);
        eta.setGravity(Gravity.CENTER_VERTICAL);
        eta.addView(tvEta, Ui.lpW(0, Ui.WRAP, 1));
        FrameLayout.LayoutParams le = new FrameLayout.LayoutParams(w - 28, 56);
        le.leftMargin = 14; le.topMargin = hh - 70;
        k.addView(eta, le);

        tvPredkosc = Ui.tekst(this, "", 22, m.txt, Ui.J400);
        tvPredkosc.setPadding(16, 0, 16, 0);
        tvPredkosc.setGravity(Gravity.CENTER_VERTICAL);
        tvPredkosc.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        FrameLayout.LayoutParams lpk = new FrameLayout.LayoutParams(Ui.WRAP, 48);
        lpk.leftMargin = 14; lpk.topMargin = hh - 62;
        tvPredkosc.setOnClickListener(v -> otworzKomputer());
        k.addView(tvPredkosc, lpk);

        TextView atr = Ui.tekst(this, MapaView.zrodlo(this), 11, m.dim, Ui.J400);
        atr.setGravity(Gravity.END);
        Ui.w(k, atr, w - 300, hh - 20, 290, 16);

        // stuknięcie mapy otwiera nawigację (OsmAnd / HERE / Google); gdy prowadzi, na mapie widać manewr i czas dojazdu
        chipCarPlay = Ui.poziom(this, 8);
        chipCarPlay.setPadding(12, 0, 16, 0);
        chipCarPlay.setGravity(Gravity.CENTER_VERTICAL);
        chipCarPlay.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        chipCarPlay.addView(Ui.ikona(this, R.drawable.ic_nav, m.akcent, 24));
        chipCarPlay.addView(Ui.tekst(this, !nawiWlasna() && nawiPakiet().isEmpty() ? "Brak nawigacji – Ustawienia" : "Dokąd jedziemy?", 17, m.txt, Ui.J400));
        FrameLayout.LayoutParams lc = new FrameLayout.LayoutParams(Ui.WRAP, 44);
        lc.leftMargin = 14; lc.topMargin = 14;
        k.addView(chipCarPlay, lc);

        k.setOnClickListener(v -> otworzNawigacje());
    }

    private void kartaMuzyka(int x, int y, int w, int hh, boolean duza) {
        FrameLayout k = Ui.w(ekran, new FrameLayout(this), x, y, w, hh);
        if (!duza) { k.setBackground(Ui.karta(m)); k.setOnClickListener(v -> pokaz("muzyka")); }
        muzykaDuza = duza;

        ivOkladka = new ImageView(this);
        ivOkladka.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.zaokraglij(ivOkladka, duza ? 18 : 12);
        tvZrodlo = Ui.etykieta(this, "", m.dim);
        tvZrodlo.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, duza ? 15 : 13);
        tvTytul = Ui.tekst(this, "", duza ? 54 : 27, m.txt, Ui.J500);
        tvTytul.setLineSpacing(0, 1.02f);
        tvWyk = Ui.tekst(this, "", duza ? 30 : 21, m.sub, Ui.J400);
        tvAlbum = Ui.tekst(this, "", 22, m.dim, Ui.J400);
        pasek = new Widoki.Pasek(this, m.akcent, m.ciemny ? 0x29FFFFFF : 0x1F000000, m.ciemny ? 0xFFF2EDE8 : m.akcent);
        tvT1 = Ui.tekst(this, "0:00", duza ? 20 : 15, m.dim, Ui.J400);
        tvT2 = Ui.tekst(this, "0:00", duza ? 20 : 15, m.dim, Ui.J400);
        postep = Ui.poziom(this, 14);
        postep.setGravity(Gravity.CENTER_VERTICAL);
        postep.addView(tvT1);
        postep.addView(pasek, Ui.lpW(0, duza ? 26 : 20, 1));
        postep.addView(tvT2);

        // poprzedni / graj / następny – duże, okrągłe pola do stukania w jeździe
        int duzy = duza ? 128 : 88, maly = duza ? 104 : 72;
        LinearLayout ster = Ui.poziom(this, duza ? 30 : 26);
        ster.setGravity(Gravity.CENTER_VERTICAL | (duza ? Gravity.START : Gravity.CENTER_HORIZONTAL));
        ImageView prev = przyciskOkragly(R.drawable.ic_prev, maly, false);
        prev.setOnClickListener(v -> odt.poprzedni());
        ivPlay = przyciskOkragly(R.drawable.ic_pause, duzy, true);
        ivPlay.setOnClickListener(v -> { if (odt.gra()) nawi.glos.uzytkownik(); odt.przelacz(); });
        ImageView next = przyciskOkragly(R.drawable.ic_next, maly, false);
        next.setOnClickListener(v -> odt.nastepny());
        ster.addView(prev, Ui.lp(maly, maly)); ster.addView(ivPlay, Ui.lp(duzy, duzy)); ster.addView(next, Ui.lp(maly, maly));

        muzykaTresc = Ui.pion(this, 0);
        FrameLayout obszar;   // tu stoi treść albo „Nic nie gra”
        if (duza) {
            // okładka na całą wysokość po lewej, po prawej tytuł w całości, pasek i sterowanie
            int ok = hh - 8;
            if (m.styl.equals(StartNowy.CERAMIKA)) { View c = new View(this); c.setBackground(Ceramika.karta(m.ciemny, 18)); Ui.w(k, c, 0, 4, ok, ok); }   // okładka unosi się jak karta
            Ui.w(k, ivOkladka, 0, 4, ok, ok);
            if (m.styl.equals(StartNowy.ZEGARY)) {   // jak tarcza muzyki na Starcie: okładka w chromie, łuk postępu, stuknięcie = graj / pauza
                tarczaMuz = new StartZegary.TarczaMuzyki(this, Ui.J400, !m.ciemny);
                Ui.w(k, tarczaMuz, 0, 4, ok, ok);
                ivOkladka.setVisibility(View.INVISIBLE);
                tarczaMuz.setOnClickListener(v -> { if (odt.gra()) nawi.glos.uzytkownik(); odt.przelacz(); });
            }
            int px = ok + 40;
            szerTytulu = w - px; szerWyk = w - px;
            obszar = Ui.w(k, new FrameLayout(this), px, 4, w - px, ok);
            muzykaTresc.addView(tvZrodlo);
            muzykaTresc.addView(tvTytul, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
            muzykaTresc.addView(tvWyk, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 10, 0, 0));
            muzykaTresc.addView(tvAlbum, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
            muzykaTresc.addView(new View(this), Ui.lpW(Ui.MATCH, 0, 1));
            if (tarczaMuz == null) muzykaTresc.addView(postep, Ui.lp(Ui.MATCH, Ui.WRAP));   // w tarczy postęp jest na łuku
            LinearLayout dol = Ui.poziom(this, 12);
            dol.setGravity(Gravity.CENTER_VERTICAL);
            dol.addView(ster, Ui.lpW(0, duzy, 1));
            LinearLayout boki = Ui.pion(this, 12);
            boki.addView(przyciskTekstowy(R.drawable.ic_apps, "Aplikacja", v -> otworzZrodlo()), Ui.lp(206, 58));
            boki.addView(przyciskTekstowy(R.drawable.ic_eq, "Korektor", v -> korektor()), Ui.lp(206, 58));
            dol.addView(boki, Ui.lp(Ui.WRAP, Ui.WRAP));
            muzykaTresc.addView(dol, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 24, 0, 0));
            obszar.addView(muzykaTresc, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        } else {
            // u góry okładka i wykonawca, pod spodem tytuł na całą szerokość karty (dwie linie), pasek, sterowanie
            obszar = k;
            muzykaTresc.setPadding(20, 20, 20, 16);
            int wew = w - 40, ok = 112;
            szerTytulu = wew; szerWyk = wew - ok - 16;
            LinearLayout r = Ui.poziom(this, 16);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(ivOkladka, Ui.lp(ok, ok));
            LinearLayout pr = Ui.pion(this, 6);
            pr.addView(tvZrodlo);
            pr.addView(tvWyk);
            r.addView(pr, Ui.lpW(0, Ui.WRAP, 1));
            muzykaTresc.addView(r);
            muzykaTresc.addView(tvTytul, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
            muzykaTresc.addView(new View(this), Ui.lpW(Ui.MATCH, 0, 1));
            muzykaTresc.addView(postep, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
            muzykaTresc.addView(ster, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 0));
            k.addView(muzykaTresc, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        }

        // brak dostępu albo nic nie gra
        muzykaBrak = Ui.pion(this, 12);
        muzykaBrak.setGravity(Gravity.CENTER);
        muzykaBrak.setPadding(24, 24, 24, 24);
        muzykaBrak.addView(Ui.ikona(this, R.drawable.ic_music, m.akcent, duza ? 72 : 44));
        tvBrakTytul = Ui.tekst(this, "", duza ? 38 : 24, m.txt, Ui.J500);
        tvBrakTytul.setGravity(Gravity.CENTER);
        tvBrakOpis = Ui.tekst(this, "", duza ? 23 : 17, m.sub, Ui.J400);
        tvBrakOpis.setGravity(Gravity.CENTER); tvBrakOpis.setSingleLine(false); tvBrakOpis.setMaxLines(3);
        muzykaBrak.addView(tvBrakTytul); muzykaBrak.addView(tvBrakOpis, Ui.lp(Ui.MATCH, Ui.WRAP));
        obszar.addView(muzykaBrak, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    private LinearLayout przyciskTekstowy(int ikona, String tekst, View.OnClickListener l) {
        LinearLayout b = Ui.poziom(this, 10);
        b.setPadding(22, 0, 22, 0);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(Ui.kafel(m));
        b.addView(Ui.ikona(this, ikona, m.txt, 28));
        b.addView(Ui.tekst(this, tekst, 19, m.txt, Ui.J400));
        b.setOnClickListener(l);
        return b;
    }

    private void odswiezChipy() {
        if (chipyZrodel == null) return;
        chipyZrodel.removeAllViews();
        String pkg = odt.jest() ? odt.pakiet() : "", wl = zrodla.wlaczane();
        for (String[] z : Zrodla.LISTA) {
            if (!zrodla.jest(z)) continue;
            boolean akt = wl.isEmpty() && !pkg.isEmpty() && (pkg.equals(z[1]) || pkg.equals(z[2]));
            boolean teraz = wl.equals(z[1]);
            TextView c = Ui.tekst(this, teraz ? z[0] + " – włączam…" : z[0], 19, akt || teraz ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
            c.setPadding(22, 0, 22, 0); c.setGravity(Gravity.CENTER_VERTICAL);
            c.setBackground(akt || teraz ? Ui.pelne(m.akcentA(0x29), 24, m.akcent, 2) : Ui.pelne(0, 24, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
            c.setOnClickListener(v -> zrodla.wlacz(z));
            chipyZrodel.addView(c, Ui.lp(Ui.WRAP, 50));
        }
    }

    /** Po „dawnym sposobie” (aplikacja producenta na chwilę): wracamy, jeśli ta aplikacja dalej jest na ekranie. */
    void wrocZAplikacji(String pkg) { if (!naWierzchu && (Klawisze.naEkranie.isEmpty() || Klawisze.naEkranie.equals(pkg))) wrocNaWierzch(); }

    private void otworzZrodlo() {
        String pkg = odt.jest() ? odt.pakiet() : "";
        if (pkg.equals(Odtwarzacz.P_BT)) pkg = Odtwarzacz.P_BT_APL;
        if (pkg.isEmpty() || !uruchomCicho(pkg)) toast("Najpierw wybierz źródło u góry");
    }

    /** Okładka zastępcza dla radia: ikona radia na tle w kolorze motywu. */
    Bitmap okladkaRadia(String podpis) {
        String klucz = "radio|" + podpis + "|" + m.akcent + "|" + m.ciemny;
        synchronized (OBRAZY) { Bitmap b = OBRAZY.get(klucz); if (b != null) return b; }
        int n = 400;
        Bitmap b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        p.setShader(new android.graphics.LinearGradient(0, 0, n, n, m.akcentTint1, m.ciemny ? 0xFF0B0B0E : 0xFFFFFFFF, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, n, n, p);
        p.setShader(null);
        android.graphics.drawable.Drawable d = getDrawable(R.drawable.ic_radio);
        if (d != null) {
            d = d.mutate(); d.setTint(m.akcent);
            d.setBounds(n / 2 - 80, 92, n / 2 + 80, 252); d.draw(c);
        }
        p.setColor(m.ciemny ? 0xFFEEE8E2 : 0xFF1A1C20);
        p.setTextSize(44); p.setTextAlign(android.graphics.Paint.Align.CENTER);
        p.setTypeface(Ui.J500);
        c.drawText(podpis, n / 2f, 318, p);
        synchronized (OBRAZY) { OBRAZY.put(klucz, b); }
        return b;
    }

    ImageView przyciskOkragly(int ikona, int rozm, boolean glowny) {
        if (!m.klasyczny()) return (ImageView) wyglad.guzik(ikona, rozm, glowny);
        ImageView v = new ImageView(this);
        v.setImageResource(ikona);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);   // ikona rośnie razem z przyciskiem (CENTER_INSIDE zostawiał 24 px)
        int pad = Math.round(rozm * (glowny ? 0.32f : 0.30f));
        v.setPadding(pad, pad, pad, pad);
        if (glowny) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
            g.setGradientRadius(rozm / 2f);
            g.setColors(new int[] { m.akcentA(m.ciemny ? 0x47 : 0x26), m.akcentA(0) });
            g.setStroke(2, m.akcent);
            v.setBackground(g);
            v.setColorFilter(m.ciemny ? 0xFFF2EDE8 : m.akcent);
        } else {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(m.ciemny ? 0x14FFFFFF : 0xFFFFFFFF);
            g.setStroke(1, m.ciemny ? 0x29FFFFFF : 0x24000000);
            v.setBackground(g);
            v.setElevation(m.ciemny ? 0 : 2);
            v.setColorFilter(m.txt);
        }
        return v;
    }

    private void dok(String aktywny) {
        if (!m.klasyczny()) { wyglad.dok(ekran, aktywny); return; }
        String[][] el = { { "dom", "Do domu" }, { "phone", "Telefon" }, { "radio", "Radio" }, { "eq", "Korektor" }, { "cal", "Kalendarz" }, { "apps", "Aplikacje" } };
        int[] ik = { R.drawable.ic_home, R.drawable.ic_phone, R.drawable.ic_radio, R.drawable.ic_eq, R.drawable.ic_calendar, R.drawable.ic_apps };
        int sz = (W - 40 - 5 * 14) / 6;
        for (int i = 0; i < el.length; i++) {
            LinearLayout b = Ui.poziom(this, 12);
            b.setGravity(Gravity.CENTER);
            boolean akc = i == 0, akt = el[i][1].equals(aktywny);
            if (akc) b.setBackground(Ui.kafelAkcent(m));
            else if (akt) b.setBackground(Ui.gradient(m.akcentTint1, m.kafel2, 16, m.akcentA(0x8C), 1));
            else b.setBackground(Ui.kafel(m));
            int kol = akc || akt ? (m.ciemny ? 0xFFF6EEE6 : m.txt) : m.txt;
            b.addView(Ui.ikona(this, ik[i], kol, 34));
            b.addView(Ui.tekst(this, el[i][1], 19, kol, Ui.J400));
            final int nr = i;
            b.setOnClickListener(v -> akcjaDoku(nr));
            Ui.w(ekran, b, 20 + i * (sz + 14), 610, sz, 94);
        }
    }

    void akcjaDoku(int i) {
        switch (i) {
            case 0: doDomu(); break;
            case 1: pokaz(biezacy.equals("telefon") ? "start" : "telefon"); break;
            case 2: otworzRadio(); break;
            case 3: korektor(); break;
            case 4: pokazKalendarz(); break;
            case 5: aplStrona = 0; pokaz(biezacy.equals("aplikacje") ? "start" : "aplikacje"); break;
        }
    }

    /** Kafelek „Kalendarz” w doku: otwiera albo zamyka kartę Kalendarza na Starcie (z innego ekranu – przechodzi na Start). */
    void pokazKalendarz() {
        if (!biezacy.equals("start")) { kalOtwarty = true; pokaz("start"); pobierzJesliStary(); return; }
        if (karta != null) { karta.zamknij(); return; }
        kalOtwarty = true;
        karta = new KartaKalendarza(this, StartNowy.styl(this));
        karta.pokaz();
        pobierzJesliStary();
    }

    private void pobierzJesliStary() { if (!adresKalendarza().isEmpty() && System.currentTimeMillis() - kalendarzPobrany > 60_000L) pobierzKalendarz(); }

    void kartaZamknieta(KartaKalendarza k) { if (karta == k) { karta = null; kalOtwarty = false; } }

    /** „Prowadź” przy wpisie z Kalendarza: nawigacja z wpisanym miejscem. */
    void prowadzDoWpisu(Dane.Wpis a) {
        otworzNawigacje();
        if (nawiWlasna() && a != null && !a.miejsce.isEmpty()) nawi.szukaj(a.miejsce);
    }

    void pobierzKalendarzTeraz() { kalendarzPobrany = 0; bladKalendarza = null; odswiezKalendarz(); pobierzKalendarz(); }

    /** Ustawienia → Samochód: przyciski na kierownicy, przejściówka OBD przez Bluetooth i ekrany auta z aplikacji producenta. */
    private void panelSamochod(LinearLayout p) {
        tytulSekcji(p, "Przyciski na kierownicy", "działają, gdy na ekranie jest X5 System");
        SharedPreferences pr = Motyw.prefs(this);
        String[][] r = {
                { "▲  górny", "następny utwór / stacja", "kod " + pr.getInt("klaw_gora", KOD_GORA) },
                { "▼  dolny", "poprzedni utwór / stacja", "kod " + pr.getInt("klaw_dol", KOD_DOL) },
                { "przycisk głosowy", "otwiera nawigację", "kod " + pr.getInt("klaw_glos", KOD_GLOS) },
                { "+ / −", "głośność (jak dotąd)", "" } };
        for (String[] x : r) {
            LinearLayout w = Ui.poziom(this, 0);
            w.setGravity(Gravity.CENTER_VERTICAL);
            w.addView(Ui.tekst(this, x[0], 20, m.txt, Ui.J500), Ui.lp(230, Ui.WRAP));
            w.addView(Ui.auto(Ui.tekst(this, x[1], 20, m.sub, Ui.J400), 14), Ui.lpW(0, Ui.WRAP, 1));
            w.addView(Ui.tekst(this, x[2], 15, m.dim, Ui.J400));
            p.addView(w, Ui.lp(Ui.MATCH, 52));
            p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
        }
        wiersz(p, "Pierwszeństwo przed radiem (Ułatwienia dostępu)", Klawisze.dziala ? "włączone – ▼ nie przełącza radia na jego Muzykę"
                : "wyłączone – czasem ▼ przełączy radio na jego Muzykę", Klawisze.dziala ? OK : INFO, Klawisze.dziala ? "Otwórz" : "Włącz",
                () -> { try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });
        wiersz(p, "Sprawdź przyciski", "naciśniesz po kolei każdy przycisk – zobaczysz, czy działa", INFO, "Sprawdź", () -> { kierownica = new SprawdzKierownice(this); pokaz("kierownica"); });

        tytulSekcji(p, "Diagnostyka auta (OBD)", "przejściówka Deep OBD przez Bluetooth – moduł w przygotowaniu");
        ObdBt.Wynik obd = ObdBt.sprawdz(this);
        wiersz(p, "Czy radio połączy się z przejściówką", obd.wiersz, obd.werdykt == ObdBt.TAK ? OK : INFO, "Sprawdź ponownie", this::zbuduj);
        uwaga(p, "Sprawdzaj z iPhone'em połączonym z radiem. Wynik jest też w Diagnostyce → raport.");

        if (KameraCofania.jest(this)) {
            tytulSekcji(p, "Kamera cofania", "bez kamery radio przy wstecznym zasłania ekran napisem o braku urządzenia");
            boolean bl = KameraCofania.blokada(this);
            wiersz(p, "Zamykaj pusty ekran kamery", KameraCofania.opis(this), bl ? OK : INFO, bl ? "Wyłącz" : "Włącz",
                    () -> { KameraCofania.ustaw(this, !bl); toast(bl ? "Kamera cofania znów działa – najpóźniej po następnym odpaleniu" : "Pusty ekran kamery będzie zamykany"); zbuduj(); });
            String ost = KameraCofania.ostatnio(this);
            if (bl && !ost.isEmpty()) uwaga(p, "Ostatnio: " + ost + ".");
            uwaga(p, "Podłączysz kiedyś kamerę? Stuknij tu „Wyłącz” – radio znów pokaże obraz przy wstecznym.");
        }

        tytulSekcji(p, "Ekrany auta z radia", "z aplikacji producenta radia");
        String[][] a = {
                { "com.clw.vehicleinfos.VehicleInfos", "Informacje o aucie", "dane z magistrali CAN" },
                { "com.clw.vehicleinfos.Door", "Drzwi i klapa", "co jest otwarte" },
                { "com.clw.vehicleinfos.OriginalVehicleInfos", "Oryginalne informacje auta", "ekran zgodny z BMW" } };
        int ile = 0;
        for (String[] x : a) {
            final String kl = x[0];
            boolean jest = getPackageManager().resolveActivity(new Intent().setComponent(new ComponentName("com.clw.vehicleinfos", kl)), 0) != null;
            if (!jest) continue;   // tylko ekrany, które są w tym radiu
            ile++;
            wiersz(p, x[1], x[2], INFO, "Otwórz", () -> { if (!skladnik("com.clw.vehicleinfos", kl)) uruchom("com.clw.vehicleinfos", "Informacje o aucie"); });
        }
        if (ile == 0) uwaga(p, "W tym radiu aplikacja producenta nie ma ekranu z informacjami o aucie – ma tylko ustawienia fabryczne modułu CAN, których X5 System nie rusza.");
    }

    private void naglowek(String tytul) {
        if (!m.klasyczny()) {
            wyglad.tlo(ekran);
            if (wyglad.mapa != null) mapa = wyglad.mapa;
            tvZegarMaly = wyglad.naglowek(ekran, tytul);
            status.przy(tvZegarMaly, true, false);
            return;
        }
        FrameLayout n = Ui.w(ekran, new FrameLayout(this), 0, 0, W, 76);
        n.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { m.ciemny ? 0xFF120F0D : 0xFFE4E7EB, m.bg }));
        Ui.w(ekran, Ui.kreska(this, m.ciemny ? m.akcentA(0x38) : 0x1A000000), 0, 75, W, 1);
        FrameLayout dom = Ui.w(ekran, new FrameLayout(this), 20, 11, 76, 54);
        dom.setBackground(Ui.kafel(m));
        ImageView di = Ui.ikona(this, R.drawable.ic_home, m.txt, 28);
        dom.addView(di, new FrameLayout.LayoutParams(28, 28, Gravity.CENTER));
        dom.setOnClickListener(v -> pokaz("start"));
        TextView t = Ui.tekst(this, tytul.toUpperCase(PL), 20, m.txt, Ui.J400);
        t.setLetterSpacing(0.35f);
        Ui.w(ekran, t, 116, 26, 600, 28);
        tvZegarMaly = Ui.tekst(this, "", 38, m.txt, Ui.ZEGAR);
        tvZegarMaly.setFontFeatureSettings("lnum");
        tvZegarMaly.setGravity(Gravity.END);
        Ui.w(ekran, tvZegarMaly, W - 228, 14, 200, 48);
        status.przy(tvZegarMaly, true, false);
    }

    // ------------------------------------------------------------------ MUZYKA
    private void ekranMuzyka() {
        naglowek("Muzyka");
        // źródła w pasku tytułu – widać je zawsze, także gdy nic nie gra
        chipyZrodel = Ui.poziom(this, 10);
        chipyZrodel.setGravity(Gravity.CENTER_VERTICAL);
        Ui.w(ekran, chipyZrodel, 300, 13, 720, 50);
        kartaMuzyka(40, 90, W - 80, Math.min(504, dolTresci() - 90), true);
        dok(null);
    }

    /** Dół treści ekranu: nad dokiem z odstępem („Ceramika” ma wyższy dok – treść kończy się wyżej). */
    int dolTresci() { return (m.klasyczny() ? 610 : wyglad.dokGora) - 16; }

    // ------------------------------------------------------------------ TELEFON
    private void ekranTelefon() {
        naglowek("Telefon");
        int mx = m.klasyczny() ? 20 : wyglad.margines();
        int dolT = Math.min(594, (m.klasyczny() ? 610 : wyglad.dokGora) - 16);
        telefon = new Telefon(this);
        telefon.buduj(ekran, mx, 92, W - 2 * mx, dolT - 92);
        dok("Telefon");
    }

    // ------------------------------------------------------------------ RADIO FM
    RadioEkran radioEkran;
    private void ekranRadio() {
        naglowek("Radio FM");
        radioEkran = new RadioEkran(this);
        radioEkran.buduj(ekran);
        dok("Radio");
    }
    /** „Radio” w doku: ekran radia; jak fabryczne – od razu gra. */
    void otworzRadio() {
        if (biezacy.equals("radio")) { pokaz("start"); return; }
        RadioEkran.widok = RadioEkran.GLOWNY;
        if (!odt.graPakiet(Odtwarzacz.P_FM) && !RadioInternet.aktywne()) { IphonePierwszy.wybrano(this, Odtwarzacz.P_FM, "X5: Radio FM"); zrodla.wlacz(Zrodla.LISTA[1]); }
        pokaz("radio");
    }
    private void radioZmiana() {
        if (radioEkran != null) radioEkran.odswiez();
        String k = RadioInternet.aktywne() + "|" + RadioFm.f + "|" + RadioInternet.tytul + "|" + (RadioFm.stacja() == null ? "" : RadioFm.stacja().nazwa);
        if (!k.equals(radioKlucz)) { radioKlucz = k; odswiezMuzyke(); }
    }
    private String radioKlucz = "";

    // ------------------------------------------------------------------ KOMPUTER
    KomputerEkran komputer;
    private void ekranKomputer() {
        naglowek(KomputerEkran.tytul());
        int mx = m.klasyczny() ? 20 : wyglad.margines();
        komputer = new KomputerEkran(this);
        komputer.buduj(ekran, mx, 92, W - 2 * mx, Math.min(594, dolTresci()) - 92);
        dok(null);
    }
    /** Stuknięcie prędkości na Starcie. */
    void otworzKomputer() { KomputerEkran.form = null; KomputerEkran.karta = 0; pokaz("komputer"); }
    /** „Tankuję” z paska przy stacji. */
    void tankuje() { tankuje(""); }
    void tankuje(String litry) { KomputerEkran.karta = 1; KomputerEkran.form = null; biezacy = "komputer"; new KomputerEkran(this).tankuje(null, litry); }
    /** km/h; na postoju 0 (GPS „pływa”), bez sygnału -1. */
    float predkoscTeraz() { return !maFix ? -1 : predkosc * 3.6f < 3 ? 0 : predkosc * 3.6f; }

    private View wPasekStacji;
    void pasekStacji() {
        if (wPasekStacji != null && wPasekStacji.getParent() != null) ((android.view.ViewGroup) wPasekStacji.getParent()).removeView(wPasekStacji);
        wPasekStacji = biezacy.equals("kierownica") ? null : KomputerEkran.pasek(this);
        if (wPasekStacji == null) return;
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(W, 144, Gravity.TOP);
        lp.topMargin = H - 144;
        (biezacy.equals("nawigacja") ? root : ekran).addView(wPasekStacji, lp);
    }

    // ------------------------------------------------------------------ W POBLIŻU
    WPoblizu poblize;
    PogodaEkran pogodaEkran;           // ekran Pogoda (od 1.18), gdy na ekranie
    PogodaEkran.Cel celPogoda;         // pogoda u celu trasy (tylko gdy moja nawigacja prowadzi)
    SzybkieUstawienia szybkie;
    boolean szybkieOtwarte = false;

    /** Panel „Szybkie ustawienia” (ikonka przy zegarze). */
    void pokazSzybkie() {
        if (szybkie == null) szybkie = new SzybkieUstawienia(this);
        szybkie.pokaz();
    }

    void ekranPogoda() {
        pogodaEkran = new PogodaEkran(this);
        tvZegarMaly = pogodaEkran.buduj(ekran);
        status.naNiebie = true;
        status.przy(tvZegarMaly, true, false);
        pobierzCel();
        if (pogoda == null || System.currentTimeMillis() - pogodaPobrana > 5 * 60_000L) pobierzPogode();
    }

    /** Stuknięcie w pogodę na Starcie (każdy wygląd). */
    void doPogody(View v) {
        if (v == null) return;
        v.setOnClickListener(x -> pokaz("pogoda"));
        StartNowy.nacisk(v);
    }

    private boolean pobieraCel = false;
    private long celPobrany = 0;
    /** Pogoda w miejscu, do którego prowadzi moja nawigacja: koniec trasy z mapy, raz na kwadrans albo po zmianie celu. */
    private void pobierzCel() {
        double[] tr = nawi.prowadzi ? MapaView.trasaLonLat() : null;
        if (tr == null || tr.length < 4) { celPogoda = null; return; }
        final double lo = tr[tr.length - 2], la = tr[tr.length - 1];
        PogodaEkran.Cel c = celPogoda;
        boolean ten = c != null && Zagrozenia.odl(c.lat, c.lon, la, lo) < 1500;
        if (pobieraCel || ten && System.currentTimeMillis() - celPobrany < 15 * 60_000L) return;
        if (!ten) celPogoda = null;
        pobieraCel = true;
        new Thread(() -> {
            PogodaEkran.Cel n = new PogodaEkran.Cel();
            n.lat = la; n.lon = lo;
            try {
                n.p = Dane.pogoda(la, lo);
                if (ten) n.nazwa = c.nazwa;
                if (n.nazwa.isEmpty() && Geocoder.isPresent()) try {
                    List<Address> a = new Geocoder(this, PL).getFromLocation(la, lo, 1);
                    if (a != null && !a.isEmpty()) { String x = a.get(0).getLocality(); if (x == null) x = a.get(0).getSubAdminArea(); if (x != null) n.nazwa = x; }
                } catch (Throwable ignored) { }
            } catch (Throwable ignored) { n = null; }
            final PogodaEkran.Cel w = n;
            h.post(() -> {
                pobieraCel = false;
                if (w == null) return;
                celPogoda = w; celPobrany = System.currentTimeMillis();
                if (pogodaEkran != null) pogodaEkran.pokazCel();
            });
        }, "pogoda-cel").start();
    }

    Sprawdzian sprawdzian;             // „Sprawdź w aucie” (od 1.17), gdy na ekranie
    private void ekranPoblize() {
        naglowek("W pobliżu");
        int mx = m.klasyczny() ? 20 : wyglad.margines();
        poblize = new WPoblizu(this);
        poblize.buduj(ekran, mx, 92, W - 2 * mx, Math.min(594, dolTresci()) - 92);
        dok("Aplikacje");
    }

    /** „Prowadź” z „W pobliżu”: moja nawigacja (w prowadzeniu – postój po drodze) albo wybrana aplikacja. */
    void prowadzDoPunktu(double la, double lo, String nazwa, String opis) {
        if (!nawiWlasna()) {
            String p = nawiPakiet();
            if (p.isEmpty()) { otworzNawigacje(); return; }
            String n = android.net.Uri.encode(nazwa), wsp = String.format(Locale.ROOT, "%.6f,%.6f", la, lo);
            String u = p.startsWith("net.osmand") ? String.format(Locale.ROOT, "osmand.api://navigate?dest_lat=%.6f&dest_lon=%.6f&dest_name=%s&profile=car&force=true", la, lo, n)
                    : p.equals(P_GMAPS) ? "google.navigation:q=" + wsp + "&mode=d" : "geo:" + wsp + "?q=" + wsp + "(" + n + ")";
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); zewnetrzna = true; }
            catch (Throwable t) { toast("Nawigacja nie przyjęła celu"); }
            return;
        }
        otworzNawigacje();
        nawi.zajedz(la, lo, nazwa, opis, w -> {
            if (w.equals("ok") || w.equals("postoj") || w.equals("prowadzi")) return;
            toast(w.equals("brak-gps") ? "Czekam na sygnał GPS – spróbuj za chwilę" : w.equals("brak-trasy") ? "Nie udało się wyznaczyć trasy – sprawdź internet" : "Nawigacja nie przyjęła celu (" + w + ")");
        });
    }

    // ------------------------------------------------------------------ APLIKACJE
    private void ekranAplikacje() {
        naglowek("Aplikacje");
        Object[][][] a = { {
                { R.drawable.ic_pin, "W pobliżu", "stacje, parkingi", "#poblize" },
                { R.drawable.ic_predkosc, "Komputer", "jazda i paliwo", "#komputer" },
                { 0, "Pogoda", "", "#pogoda" },
                { R.drawable.ic_teczka, "Kilometrówka", "", "#kilometrowka" },
                { R.drawable.ic_sliders, "Ustawienia", "X5 System", "#ustawienia" },
        }, {
                { R.drawable.ic_carplay, "Apple CarPlay", "iPhone na ekranie", "#carplay" },
                { R.drawable.ic_maps, "Mapy Google", "nawigacja Google", P_GMAPS },
                { R.drawable.ic_nav, "OsmAnd", "nawigacja bez internetu", "#osmand" },
                { R.drawable.ic_offline, "HERE WeGo", "nawigacja bez internetu", P_HERE },
                { R.drawable.ic_spot, "Spotify", "muzyka w sieci", "com.spotify.music" },
                { R.drawable.ic_yt, "YouTube", "filmy i muzyka", "com.google.android.youtube" },
                { R.drawable.ic_web, "Chrome", "przeglądarka", "com.android.chrome" },
                { R.drawable.ic_dsp, "AI DSP", "efekty dźwięku", "com.txznet.viper" },
                { R.drawable.ic_cam, "Kamera cofania", "podgląd z tyłu", "com.imotor.backcar" },
                { R.drawable.ic_gear, "Ustawienia radia", "producenta", "#ustawienia-radia" },
                { R.drawable.ic_back, "Ekran fabryczny", "menu producenta", "#fabryczny" },
        } };
        View[] kr = new View[2];
        Strony st = new Strony(this, W, 2, aplStrona, nr -> { aplStrona = nr; kropki(kr, nr); });
        int gora = 92, wysTr = dolTresci() - gora;
        Ui.w(ekran, st, 0, gora, W, wysTr);
        int kol = 7, sz = (W - 40 - (kol - 1) * 14) / kol, wy = (Math.min(488, wysTr - 26) - 14) / 2;
        for (int s = 0; s < 2; s++) for (int i = 0; i < a[s].length; i++) {
            Object[] x = a[s][i];
            String cel = (String) x[3], nazwa = (String) x[1];
            boolean jest = cel.equals("#osmand") ? !osmand().isEmpty() : cel.equals("#carplay") ? zainstalowana("com.carletter.car") || zainstalowana("com.imotor.phoneconnect")
                    : cel.startsWith("#") || zainstalowana(cel);
            View t = cel.equals("#pogoda") ? kafelekPogody(sz, wy) : kafelekAplikacji((Integer) x[0], nazwa, cel, jest ? (String) x[2] : cel.equals("#osmand") ? "stuknij – zainstaluj" : "nie zainstalowano", sz);
            if (!jest && !cel.equals("#osmand")) t.setAlpha(0.45f);
            t.setOnClickListener(v -> otworzKafelek(cel, nazwa));
            StartNowy.nacisk(t);
            Ui.w(st.strona(s), t, 20 + (i % kol) * (sz + 14), 2 + (i / kol) * (wy + 14), sz, wy);
        }
        // kropki stron – także do stuknięcia
        LinearLayout k = Ui.poziom(this, 10);
        k.setGravity(Gravity.CENTER);
        for (int i = 0; i < 2; i++) { kr[i] = new View(this); k.addView(kr[i], Ui.lp(10, 10)); }
        kropki(kr, aplStrona);
        k.setOnClickListener(v -> st.idz(1 - aplStrona, 320));
        k.setContentDescription("Zmień stronę");
        Ui.w(ekran, k, W / 2 - 80, dolTresci() - 24, 160, 28);
        zyweKafelki();
        dok("Aplikacje");
    }

    static int aplStrona = 0;
    private TextView tvAplPaliwo, tvAplKomputer, tvAplPogoda; private ImageView ivAplPogoda; private FrameLayout aplPogoda; private String aplScena = ""; private float aplR; private int aplSz, aplWy;

    private void kropki(View[] k, int nr) {
        for (int i = 0; i < k.length; i++) {
            k[i].setBackground(Ui.pelne(i == nr ? m.akcent : (m.txt & 0xFFFFFF) | 0x59000000, 5, 0, 0));
            k[i].setLayoutParams(Ui.lp(i == nr ? 34 : 10, 10));
        }
    }

    private LinearLayout kafelekAplikacji(int ikona, String nazwa, String cel, String opis, int sz) {
        LinearLayout t = Ui.pion(this, 0);
        t.setPadding(16, 20, 12, 18);
        t.setBackground(m.klasyczny() ? Ui.gradient(m.ciemny ? 0xFF1B1B1F : 0xFFFFFFFF, m.ciemny ? 0xFF0F0F12 : 0xFFF3F4F6, 18, m.ramka, 1)
                : m.styl.equals(StartNowy.ZEGARY) ? Ui.kafel(m) : Ui.karta(m));
        FrameLayout ik = new FrameLayout(this);
        ik.setBackground(Ui.pelne(m.akcentA(0x1F), 18, m.akcentA(0x59), 1));
        ImageView iv = Ui.ikona(this, ikona, m.klasyczny() && m.ciemny ? 0xFFF2C49B : m.akcent, 32);
        ik.addView(iv, new FrameLayout.LayoutParams(32, 32, Gravity.CENTER));
        t.addView(ik, Ui.lp(64, 64));
        t.addView(new View(this), Ui.lpW(1, 0, 1));
        TextView tn = Ui.tekst(this, "", 20, m.txt, Ui.J500);
        Ui.dopasuj(tn, nazwa, sz - 28, 20, 14, nazwa.indexOf(' ') > 0 ? 2 : 1);   // szersze czcionki (Szyba) – mniejsze litery albo druga linia zamiast „…”
        t.addView(tn);
        TextView to = Ui.tekst(this, "", 16, m.dim, Ui.J400);
        Ui.dopasuj(to, opis, sz - 30, 16, 13, 2);
        t.addView(to, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 4, 0, 0));
        if (cel.equals("#poblize")) tvAplPaliwo = to;
        if (cel.equals("#komputer")) tvAplKomputer = to;
        if (cel.equals("#kilometrowka")) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            double km = Kilometrowka.suma(Kilometrowka.miesiac(this, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH) + 1));
            Ui.dopasuj(to, Kilometrowka.trwa(this) ? "jazda trwa" : new SimpleDateFormat("LLLL", PL).format(c.getTime()) + ": " + Math.round(km) + " km", sz - 30, 16, 13, 2);
        }
        return t;
    }

    /** Kafelek „Pogoda”: kawałek tego samego nieba co na jej ekranie, aktualna ikona i temperatura. */
    private FrameLayout kafelekPogody(int sz, int wy) {
        FrameLayout f = new FrameLayout(this);
        float r = m.styl.equals(StartNowy.NASTROJ) ? 30 : m.klasyczny() ? 18 : m.styl.equals(StartNowy.ZEGARY) ? 14 : 24;
        aplPogoda = f; aplR = r; aplSz = sz; aplWy = wy;
        ivAplPogoda = new ImageView(this);
        Ui.w(f, ivAplPogoda, 12, 14, 72, 72);
        LinearLayout t = Ui.pion(this, 4);
        TextView n = Ui.tekst(this, "Pogoda", 20, 0xFFFFFFFF, Ui.J500);
        tvAplPogoda = Ui.tekst(this, "", 16, 0xE6FFFFFF, Ui.J400);
        for (TextView v : new TextView[] { n, tvAplPogoda }) { v.setShadowLayer(8, 0, 1, 0x80000000); t.addView(v); }
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sz - 28, Ui.WRAP, Gravity.BOTTOM);
        lp.leftMargin = 16; lp.bottomMargin = 18;
        f.addView(t, lp);
        aplScena = "";
        return f;
    }

    private void odswiezKafelekPogody() {
        if (aplPogoda == null || !biezacy.equals("aplikacje")) return;
        long t = System.currentTimeMillis();
        String s = Prognoza.scena(pogoda, t);
        if (!s.equals(aplScena)) {
            aplScena = s;
            Bitmap b = NieboZywe.obraz(this, s);
            // środek obrazu: szczyt, las i kawałek jeziora
            aplPogoda.setBackground(b != null ? kafelNieba(b) : Ui.pelne(0xFF2A3A52, aplR, 0, 0));
        }
        if (pogoda == null) { ivAplPogoda.setImageDrawable(null); tvAplPogoda.setText("pobieram…"); return; }
        boolean noc = pogoda.noc(t);
        ivAplPogoda.setImageResource(Prognoza.ikona(pogoda.kod, noc, pogoda.temp, false));
        Ui.dopasuj(tvAplPogoda, Prognoza.st(pogoda.temp) + ", " + Prognoza.opis(pogoda.kod, noc, pogoda.temp).toLowerCase(PL), 137, 16, 13, 2);
    }

    /** Wycinek nieba z zaokrąglonymi rogami i przyciemnieniem pod napisem – jeden gotowy obrazek. */
    private android.graphics.drawable.Drawable kafelNieba(Bitmap b) {
        Bitmap w = Bitmap.createBitmap(aplSz, aplWy, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(w);
        android.graphics.Paint q = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
        android.graphics.BitmapShader s = new android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
        android.graphics.Matrix mx = new android.graphics.Matrix();
        float k = aplWy / 340f;
        mx.setTranslate(-(640 - aplSz / k / 2), -150); mx.postScale(k, k);
        s.setLocalMatrix(mx);
        q.setShader(s);
        c.drawRoundRect(0, 0, aplSz, aplWy, aplR, aplR, q);
        q.setShader(new android.graphics.LinearGradient(0, aplWy * 0.35f, 0, aplWy, 0x00101826, 0xB8101826, android.graphics.Shader.TileMode.CLAMP));
        c.drawRoundRect(0, 0, aplSz, aplWy, aplR, aplR, q);
        return new android.graphics.drawable.BitmapDrawable(getResources(), w);
    }

    /** Świeże dane na kafelkach strony 1: najbliższa stacja i zasięg (liczone w tle). */
    private void zyweKafelki() {
        final TextView pal = tvAplPaliwo, kom = tvAplKomputer;
        final double la = lat, lo = lon;
        final android.content.Context c = getApplicationContext();
        new Thread(() -> {
            String p = null, k = null;
            try {
                if (!Double.isNaN(la) && Punkty.jest(c, "paliwo")) {
                    List<Punkty.Punkt> l = Punkty.najblizsze(Punkty.zbior(c, "paliwo"), la, lo, 40000, 1, new Punkty.Filtr());
                    if (!l.isEmpty()) p = (l.get(0).nazwa.isEmpty() ? "Stacja" : l.get(0).nazwa) + ", " + Punkty.metry(l.get(0).m);
                }
            } catch (Throwable ignored) { }
            try { double z = Komputer.zasieg(c); if (z >= 0) k = "zasięg " + Komputer.liczba(z) + " km"; } catch (Throwable ignored) { }
            final String pp = p, kk = k;
            h.post(() -> {
                if (pp != null && pal.isAttachedToWindow()) Ui.dopasuj(pal, pp, 135, 16, 13, 2);
                if (kk != null && kom.isAttachedToWindow()) Ui.dopasuj(kom, kk, 135, 16, 13, 2);
            });
        }, "x5-kafelki").start();
    }

    private void otworzKafelek(String cel, String nazwa) {
        switch (cel) {
            case "#poblize": pokaz("poblize"); break;
            case "#komputer": KomputerEkran.form = null; pokaz("komputer"); break;
            case "#pogoda": pokaz("pogoda"); break;
            case "#kilometrowka": sekcja = "kilometrowka"; pokaz("ustawienia"); break;
            case "#carplay": carPlay(); break;
            case "#osmand": if (!uruchomCicho(osmand())) sklep("net.osmand"); break;
            case "#ustawienia": pokaz("ustawienia"); break;
            case "#ustawienia-radia": try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } break;
            case "#fabryczny": ekranFabryczny(); break;
            default: uruchom(cel, nazwa);
        }
    }

    // ------------------------------------------------------------------ USTAWIENIA
    /** Sekcje Ustawień (od 1.10.1): „Do zrobienia” na początku, potem tematami – wszystko o mapie w „Mapie” itd. */
    static final String[][] SEKCJE = { { "dozrobienia", "Do zrobienia" }, { "wyglad", "Wygląd" }, { "mapa", "Mapa" }, { "fotoradary", "Fotoradary" },
            { "kalendarz", "Kalendarz" }, { "telefon", "Telefon" }, { "samochod", "Samochód" }, { "kilometrowka", "Kilometrówka" }, { "system", "System" },
            { "diagnostyka", "Diagnostyka" } };
    private static final int[] SEKCJE_IK = { R.drawable.ic_check, R.drawable.ic_palette, R.drawable.ic_maps, R.drawable.ic_warn, R.drawable.ic_calendar,
            R.drawable.ic_phone, R.drawable.ic_car, R.drawable.ic_flag, R.drawable.ic_info, R.drawable.ic_pulse };

    private void ekranUstawienia() {
        naglowek("Ustawienia");
        if (sekcja.equals("nawigacja")) sekcja = "mapa";            // dawne nazwy sekcji
        if (sekcja.equals("kierownica")) sekcja = "samochod";
        boolean znana = false;
        for (String[] x : SEKCJE) if (x[0].equals(sekcja)) znana = true;
        if (!znana) sekcja = "dozrobienia";
        int doZrobienia = 0;
        for (Zadanie z : doZrobienia()) if (!z.opcjonalne) doZrobienia++;
        int hU = Math.min(494, dolTresci() - 94);
        // lewa kolumna: 10 kafelków w 2 kolumnach – duże pola do stuknięcia w jeździe
        LinearLayout nav = Ui.pion(this, 6);
        nav.setPadding(10, 10, 10, 10);
        nav.setBackground(Ui.karta(m));
        int wysK = (hU - 20 - 4 * 6) / 5;
        for (int rz = 0; rz < 5; rz++) {
            LinearLayout r = Ui.poziom(this, 6);
            for (int k = 0; k < 2; k++) {
                int i = rz * 2 + k;
                boolean akt = SEKCJE[i][0].equals(sekcja);
                FrameLayout kaf = new FrameLayout(this);
                if (akt) kaf.setBackground(Ui.pelne(m.akcentA(0x2A), 14, m.akcentA(0x80), 1));
                else kaf.setBackground(Ui.pelne(m.ciemny ? 0x08FFFFFF : 0x06000000, 14, 0, 0));
                LinearLayout c = Ui.pion(this, 4);
                c.setGravity(Gravity.CENTER);
                c.addView(Ui.ikona(this, SEKCJE_IK[i], akt ? m.akcent : m.sub, 26), Ui.lp(26, 26));
                TextView t = Ui.auto(Ui.tekst(this, SEKCJE[i][1], 17, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400), 13);
                t.setGravity(Gravity.CENTER);
                c.addView(t, Ui.lpM(Ui.MATCH, Ui.WRAP, 6, 0, 6, 0));
                kaf.addView(c, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
                if (i == 0) {   // ile jeszcze do zrobienia (albo ✓)
                    TextView zn = Ui.tekst(this, doZrobienia > 0 ? String.valueOf(doZrobienia) : "✓", 16, 0xFFFFFFFF, Ui.J600);
                    zn.setGravity(Gravity.CENTER);
                    zn.setBackground(StartNowy.owal(doZrobienia > 0 ? kolorUwaga() : kolorOk(), 0, 0));
                    kaf.addView(zn, new FrameLayout.LayoutParams(28, 28, Gravity.TOP | Gravity.END));
                    ((FrameLayout.LayoutParams) zn.getLayoutParams()).setMargins(0, 8, 8, 0);
                }
                final String sk = SEKCJE[i][0];
                kaf.setOnClickListener(v -> { sekcja = sk; zbuduj(); });
                r.addView(kaf, Ui.lpW(0, Ui.MATCH, 1));
            }
            nav.addView(r, Ui.lp(Ui.MATCH, wysK));
        }
        Ui.w(ekran, nav, 20, 94, 320, hU);
        FrameLayout panel = Ui.w(ekran, new FrameLayout(this), 356, 94, W - 376, hU);
        panel.setBackground(Ui.karta(m));
        LinearLayout p = Ui.pion(this, 0);
        p.setPadding(28, 22, 28, 22);
        if (sekcja.equals("diagnostyka")) panel.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        else {   // dłuższe sekcje przewijają się palcem
            ScrollView sv = new ScrollView(this);
            sv.setFillViewport(true); sv.setVerticalScrollBarEnabled(false); sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
            sv.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP));
            panel.addView(sv, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        }
        switch (sekcja) {
            case "wyglad": panelWyglad(p); break;
            case "mapa": panelMapa(p); break;
            case "fotoradary": panelFotoradary(p); break;
            case "kalendarz": panelKalendarz(p); break;
            case "telefon": panelTelefon(p); break;
            case "samochod": panelSamochod(p); break;
            case "kilometrowka": panelKilometrowka(p); break;
            case "system": panelSystem(p); break;
            case "diagnostyka": panelDiagnostyka(p); break;
            default: panelDoZrobienia(p);
        }
        dok(null);
    }

    int kolorOk() { return m.ciemny ? 0xFF5CCB8F : 0xFF2E8B57; }
    int kolorUwaga() { return m.ciemny ? 0xFFF2B04C : 0xFFB86E00; }

    static final int INFO = 0, OK = 1, UWAGA = 2;

    /**
     * Wiersz Ustawień: co to jest, w jakim jest stanie (zielony = gotowe, bursztynowy = do zrobienia, szary = informacja)
     * i jeden przycisk. Przycisk wyróżniony, gdy to coś do zrobienia. Długie napisy zmniejszają litery, nie ucinają się.
     */
    private void wiersz(LinearLayout p, String tytul, String opis, int stan, String przycisk, Runnable r) {
        LinearLayout w = Ui.poziom(this, 16);
        w.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout t = Ui.pion(this, 3);
        t.addView(Ui.auto(Ui.tekst(this, tytul, 20, m.txt, Ui.J500), 15), Ui.lp(Ui.MATCH, Ui.WRAP));
        if (!opis.isEmpty()) {
            int kol = stan == OK ? kolorOk() : stan == UWAGA ? kolorUwaga() : m.dim;
            t.addView(Ui.auto(Ui.tekst(this, (stan == OK ? "✓  " : "") + opis, 16, kol, Ui.J400), 12), Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        if (przycisk != null) {
            boolean glowny = stan == UWAGA;
            TextView btn = Ui.tekst(this, przycisk, 18, glowny ? m.naAkc : m.txt, glowny ? Ui.J500 : Ui.J400);
            btn.setPadding(24, 0, 24, 0); btn.setGravity(Gravity.CENTER);
            btn.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
            btn.setOnClickListener(v -> r.run());
            StartNowy.nacisk(btn);
            w.addView(btn, Ui.lp(Ui.WRAP, 52));
        }
        p.addView(w, Ui.lpM(Ui.MATCH, 74, 0, 0, 0, 0));
        p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
    }

    /** Akapit wyjaśnienia pod wierszami (kilka linii, mniejsze litery). */
    private void uwaga(LinearLayout p, String tekst) {
        TextView o = Ui.tekst(this, tekst, 17, m.dim, Ui.J400);
        o.setSingleLine(false); o.setMaxLines(4); o.setLineSpacing(3, 1);
        p.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 12, 0, 0));
    }

    // ------------------------------------------------------------------ Do zrobienia
    static final class Zadanie {
        String tytul, opis, przycisk, gotoweNazwa; Runnable akcja; boolean opcjonalne, gotowe;
    }

    private Zadanie zad(List<Zadanie> l, boolean gotowe, String nazwa, String tytul, String opis, String przycisk, Runnable akcja, boolean opcjonalne) {
        Zadanie z = new Zadanie();
        z.gotowe = gotowe; z.gotoweNazwa = nazwa; z.tytul = tytul; z.opis = opis; z.przycisk = przycisk; z.akcja = akcja; z.opcjonalne = opcjonalne;
        l.add(z);
        return z;
    }

    private boolean zgoda(String p) { return checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED; }

    /** Wszystko, co trzeba raz ustawić – w kolejności, w jakiej najlepiej to zrobić. Gotowe punkty mają gotowe = true. */
    List<Zadanie> doZrobienia() {
        List<Zadanie> l = new ArrayList<>();
        if (Aktualizacja.nowa != null) zad(l, false, "", "Zainstaluj nową wersję " + Aktualizacja.nowa, Aktualizacja.opis.isEmpty() ? "jedno stuknięcie, potem X5 System sam się otworzy" : Aktualizacja.opis,
                "Zainstaluj", () -> Aktualizacja.instaluj(this), false);
        zad(l, EkranGlowny.wlaczone(this), "ekran główny", "Ustaw X5 jako ekran główny radia", "domek na radiu i powrót radia prowadzą do X5 · Android zapyta o zgodę",
                "Włącz", () -> { EkranGlowny.wlacz(this); zbuduj(); }, false);
        zad(l, Sprawdzian.wszystko(this), "sprawdzenie mikrofonu", "Sprawdź w aucie, czy X5 Cię rozumie",
                "6 krótkich zdań, około 3 minut · z nagrań Claude dostroi „Hej BMW”", "Otwórz", this::otworzSprawdzian, false);
        zad(l, Mowa.jest(this), "rozumienie mowy", Mowa.pobiera ? "Pobieram rozumienie mowy – " + Math.max(0, Mowa.procent) + "%" : "Pobierz rozumienie mowy dla „Hej BMW”", "53 MB raz, potem działa bez internetu",
                Mowa.pobiera ? "Odśwież" : "Pobierz", () -> { if (!Mowa.pobiera) Mowa.pobierz(this); h.postDelayed(this::zbuduj, 1500); }, false);
        zad(l, Haslo.mikrofon(this), "mikrofon", "Zezwól na mikrofon", "do „Hej BMW” i przycisku mikrofonu przy zegarze", "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.RECORD_AUDIO }, 10), false);
        for (Komputer.Serwis s : Komputer.serwis(this)) {   // zbliżający się albo spóźniony serwis z Komputera
            Komputer.Termin t = Komputer.termin(s, Komputer.przebieg(this), System.currentTimeMillis());
            if (t.alarm > 0) zad(l, false, "", s.nazwa + ": " + t.kiedy, t.opis, "Otwórz", () -> { KomputerEkran.karta = 2; pokaz("komputer"); }, false);
        }
        boolean lok = zgoda(Manifest.permission.ACCESS_FINE_LOCATION);
        zad(l, lok, "lokalizacja", "Zezwól na lokalizację", "mapa, prędkość, pogoda i fotoradary", "Zezwól",
                () -> requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 1), false);
        boolean mapa = MapaOffline.jest(this);
        long[] st = mapa ? new long[] { -1, 0, 0 } : PobieranieMapy.stan(this);
        boolean pobiera = st[0] == android.app.DownloadManager.STATUS_RUNNING || st[0] == android.app.DownloadManager.STATUS_PENDING || st[0] == android.app.DownloadManager.STATUS_PAUSED;
        zad(l, mapa, "mapa Polski", pobiera ? "Pobieram mapę Polski – " + (st[2] > 0 ? st[1] * 100 / st[2] : 0) + "%" : "Pobierz mapę Polski bez internetu",
                pobiera ? "możesz w tym czasie jeździć – mapa sama się włączy" : "mapa na Starcie i fotoradary bez zasięgu · ok. 0,9 GB, najlepiej przez Wi-Fi",
                pobiera ? "Pokaż" : "Pobierz", pobiera ? () -> { sekcja = "mapa"; zbuduj(); } : () -> { pobierzMape(); zbuduj(); }, false);
        String mamM = Motyw.prefs(this).getString("mapa_wersja", ""), nowaM = PobieranieMapy.opis == null ? "" : PobieranieMapy.opis.optString("wersja");
        if (mapa && !pobiera && !nowaM.isEmpty() && !mamM.isEmpty() && !nowaM.equals(mamM))
            zad(l, false, "", "Zaktualizuj mapę Polski", "jest nowsza z " + nowaM + " – razem z nią najnowsze fotoradary", "Aktualizuj", () -> { pobierzMape(); zbuduj(); }, false);
        boolean fr = Fotoradary.wlaczone(this);
        if (fr) {
            zad(l, Zagrozenia.jest() || Motyw.prefs(this).getLong("fr_pobrane", 0) > 0, "fotoradary", Zagrozenia.pobiera ? "Pobieram fotoradary…" : "Pobierz fotoradary", "ok. 2 MB z internetu – potem działają bez zasięgu",
                    "Pobierz", () -> { Zagrozenia.pobierzWTle(this, true); toast("Pobieram fotoradary…"); h.postDelayed(this::zbuduj, 4000); }, false);
            int gl = Komunikaty.ileGlosow(this), wsz = Komunikaty.ZDANIA.size();
            zad(l, gl >= wsz, "głos ostrzeżeń", "Pobierz głos ostrzeżeń", "lektor jak w nawigacji – raz, potem mówi bez internetu (" + gl + " z " + wsz + ")",
                    "Pobierz", () -> { Komunikaty.pobierzGlosy(this); toast("Pobieram głos – potrzebny internet"); h.postDelayed(this::zbuduj, 6000); }, false);
        }
        zad(l, !adresKalendarza().isEmpty(), "Kalendarz", "Połącz Kalendarz", "plan dnia na Starcie, „Prowadź” i „Zadzwoń” do klienta", "Połącz",
                () -> { sekcja = "kalendarz"; zbuduj(); }, false);
        boolean tel = Telefon.zgoda(this) && zgoda(Manifest.permission.CALL_PHONE);
        zad(l, tel, "telefon", "Zezwól na kontakty i dzwonienie", "ekran Telefon i dzwonienie przez iPhone'a", "Zezwól",
                () -> requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE,
                        Manifest.permission.CALL_PHONE }, 4), false);
        zad(l, zgoda(Manifest.permission.RECEIVE_SMS), "SMS-y", "Włącz SMS-y z iPhone'a na ekranie", "na iPhonie też: Bluetooth → ⓘ przy radiu → Pokaż powiadomienia",
                "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.RECEIVE_SMS }, 6), false);
        zad(l, Sluchacz.wlaczony(this), "dostęp do powiadomień", "Włącz dostęp do powiadomień", "tytuły muzyki, a po komunikatach muzyka gra dalej", "Otwórz",
                () -> { try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } }, false);
        boolean dom = Motyw.prefs(this).contains("dom_lat");
        zad(l, dom, "dom", "Ustaw dom", "stań autem pod domem – „Do domu” poprowadzi tam jednym stuknięciem", "Ustaw tutaj", this::ustawDom, false);
        boolean tlo = android.os.Build.VERSION.SDK_INT < 29 || zgoda(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        if (lok) zad(l, tlo, "lokalizacja zawsze", "Zezwól na lokalizację „zawsze”", "fotoradary i kilometrówka także, gdy na ekranie jest inna aplikacja",
                "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.ACCESS_BACKGROUND_LOCATION }, 8), false);
        zad(l, Klawisze.dziala, "Ułatwienia dostępu", "Włącz X5 System w Ułatwieniach dostępu", "przycisk otwartych aplikacji przy zegarze, powrót X5 nad ekran radia, ▼ na kierownicy",
                "Otwórz", () -> { try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } }, false);
        zad(l, !Motyw.prefs(this).getString("kil_nr", "").isEmpty(), "dane auta", "Wpisz dane auta do kilometrówki (opcjonalnie)",
                "numer rejestracyjny, kierowca i stan licznika – trafią na wydruk ewidencji", "Wpisz", () -> { sekcja = "kilometrowka"; zbuduj(); }, true);
        List<Zadanie> w = new ArrayList<>();
        for (Zadanie z : l) if (!z.gotowe) w.add(z);
        gotoweOstatnio = new ArrayList<>();
        for (Zadanie z : l) if (z.gotowe) gotoweOstatnio.add(z.gotoweNazwa);
        return w;
    }

    private List<String> gotoweOstatnio = new ArrayList<>();

    private void panelDoZrobienia(LinearLayout p) {
        List<Zadanie> l = doZrobienia();
        if (l.isEmpty()) {
            tytulSekcji(p, "Wszystko gotowe", "X5 System jest ustawiony – niczego nie musisz robić");
            LinearLayout r = Ui.poziom(this, 18);
            r.setGravity(Gravity.CENTER_VERTICAL);
            TextView zn = Ui.tekst(this, "✓", 40, 0xFFFFFFFF, Ui.J600);
            zn.setGravity(Gravity.CENTER);
            zn.setBackground(StartNowy.owal(kolorOk(), 0, 0));
            r.addView(zn, Ui.lp(72, 72));
            TextView t = Ui.tekst(this, "Gdy coś będzie wymagało Twojej uwagi (np. nowa wersja), pojawi się tutaj i na kafelku „Do zrobienia”.", 19, m.sub, Ui.J400);
            t.setSingleLine(false); t.setMaxLines(3);
            r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            p.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 8));
        } else {
            int wym = 0;
            for (Zadanie z : l) if (!z.opcjonalne) wym++;
            tytulSekcji(p, "Do zrobienia", wym > 0 ? "zrób po kolei – gotowe punkty same znikają" : "zostały tylko rzeczy opcjonalne");
            int nr = 1;
            for (Zadanie z : l) wiersz(p, (nr++) + ".  " + z.tytul, z.opis, z.opcjonalne ? INFO : UWAGA, z.przycisk, z.akcja);
        }
        if (!gotoweOstatnio.isEmpty()) uwaga(p, "Gotowe: " + String.join(", ", gotoweOstatnio) + ".");
    }

    private TextView tytulSekcji(LinearLayout p, String t, String opis) {
        LinearLayout r = Ui.pion(this, 2);
        r.addView(Ui.auto(Ui.tekst(this, t, 23, m.txt, Ui.J600), 16), Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView o = Ui.auto(Ui.tekst(this, opis, 16, m.dim, Ui.J400), 12);
        if (!opis.isEmpty()) r.addView(o, Ui.lp(Ui.MATCH, Ui.WRAP));
        p.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, p.getChildCount() == 0 ? 0 : 28, 0, 10));
        return o;
    }

    private void panelWyglad(LinearLayout p) {
        String stylAkt = StartNowy.styl(this);
        tytulSekcji(p, "Wygląd Startu", "gdy nawigacja prowadzi, Start sam pokazuje manewr");
        LinearLayout wy = Ui.poziom(this, 14);
        for (int i = 0; i < StartNowy.STYLE.length; i++) {
            String id = StartNowy.STYLE[i];
            boolean akt = id.equals(stylAkt);
            LinearLayout c = Ui.pion(this, 8);
            FrameLayout ramka = new FrameLayout(this);
            ramka.setPadding(3, 3, 3, 3);
            ramka.setBackground(Ui.pelne(0, 12, akt ? m.akcent : m.ramka, akt ? 3 : 1));
            ImageView pg = new ImageView(this);
            pg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Bitmap pb = m.ciemny ? null : obraz("podglad/styl-" + id + "-jasny.jpg");
            pg.setImageBitmap(pb != null ? pb : obraz("podglad/styl-" + id + ".jpg"));
            Ui.zaokraglij(pg, 9);
            ramka.addView(pg, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            c.addView(ramka, Ui.lp(Ui.MATCH, 92));
            c.addView(Ui.tekst(this, StartNowy.NAZWY[i], 17, akt ? m.txt : m.dim, akt ? Ui.J500 : Ui.J400));
            c.setOnClickListener(v -> { Motyw.prefs(this).edit().putString("styl_startu", id).apply(); zbuduj(); });
            wy.addView(c, Ui.lpW(0, Ui.WRAP, 1));
        }
        p.addView(wy, Ui.lp(Ui.MATCH, Ui.WRAP));

        boolean nowy = !stylAkt.equals(StartNowy.KLASYCZNY);
        tytulSekcji(p, "Motyw", m.tryb.equals("auto") ? (pogoda != null ? "jasny w dzień, ciemny od zachodu słońca (dziś " + new SimpleDateFormat("H:mm", PL).format(new Date(pogoda.zachod)) + ")" : "jasny w dzień, ciemny od zachodu słońca") : "");
        LinearLayout seg = Ui.poziom(this, 6);
        seg.setPadding(6, 6, 6, 6);
        seg.setBackground(Ui.pelne(m.ciemny ? 0x0AFFFFFF : 0x08000000, 16, m.ramka, 1));
        String[][] tr = { { "auto", "Automatyczny" }, { "jasny", "Jasny" }, { "ciemny", "Ciemny" } };
        for (String[] t : tr) {
            boolean akt = m.tryb.equals(t[0]);
            TextView b = Ui.tekst(this, t[1], 19, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400);
            b.setGravity(Gravity.CENTER);
            if (akt) b.setBackground(Ui.pelne(m.akcentA(0x2E), 12, m.akcent, 1));
            b.setOnClickListener(v -> { Motyw.prefs(this).edit().putString("tryb", t[0]).apply(); zbuduj(); });
            seg.addView(b, Ui.lpW(0, 52, 1));
        }
        p.addView(seg, Ui.lp(Ui.MATCH, Ui.WRAP));

        tytulSekcji(p, "Kolor", nowy ? "przyciski i trasa na mapie (w „Zegarach X5”, „Szybie” i „Ceramice” kolory są stałe)" : "przyciski, trasa na mapie, podświetlenia");
        LinearLayout kol = Ui.poziom(this, 8);
        int[] probki = { 0xFFE9A066, 0xFFFF9A2E, 0xFF5EC8FF, 0xFFE4E7EB, 0xFF3DD6A3, 0xFFA98BFF };
        for (int i = 0; i < Motyw.KOLORY.length; i++) {
            boolean akt = i == m.kolor;
            LinearLayout c = Ui.pion(this, 8);
            c.setGravity(Gravity.CENTER_HORIZONTAL);
            View kolko = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL); g.setColor(probki[i]);
            if (akt) g.setStroke(4, m.txt);
            kolko.setBackground(g);
            c.addView(kolko, Ui.lp(56, 56));
            c.addView(Ui.tekst(this, Motyw.NAZWY_KOLOROW[i], 17, akt ? m.txt : m.dim, akt ? Ui.J500 : Ui.J400));
            final int nr = i;
            c.setOnClickListener(v -> { Motyw.prefs(this).edit().putInt("kolor", nr).apply(); zbuduj(); });
            kol.addView(c, Ui.lpW(0, Ui.WRAP, 1));
        }
        p.addView(kol, Ui.lp(Ui.MATCH, Ui.WRAP));

        tytulSekcji(p, "Tło górnego pasa", "na Starcie „Obecny” i „Zegary X5”");
        LinearLayout tla = Ui.poziom(this, 16);
        for (int i = 0; i < Motyw.TLA.length; i++) {
            boolean akt = Motyw.TLA[i].equals(m.tlo);
            LinearLayout c = Ui.pion(this, 8);
            FrameLayout ramka = new FrameLayout(this);
            ramka.setPadding(3, 3, 3, 3);
            ramka.setBackground(Ui.pelne(0, 14, akt ? m.akcent : m.ramka, akt ? 3 : 1));
            // podgląd: prawa część pasa (tam stoi auto / znak / słońce), jak na Starcie
            ImageView podglad = new ImageView(this);
            Bitmap b;
            if (Motyw.TLA[i].equals("niebo")) {
                float[] sn = stanNieba();
                Widoki.Niebo nb = new Widoki.Niebo(this, m.ciemny, sn[0] > 0, pogoda == null ? 1 : pogoda.kod, sn[1], sn[2] > 0);
                nb.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(210, View.MeasureSpec.EXACTLY));
                nb.layout(0, 0, W, 210);
                b = Bitmap.createBitmap(W, 210, Bitmap.Config.ARGB_8888);
                nb.draw(new android.graphics.Canvas(b));
            } else b = obraz("tla/pas-" + Motyw.TLA[i] + "-" + Motyw.KOLORY[m.kolor] + (m.ciemny ? "" : "-jasny") + ".jpg");
            if (b != null) podglad.setImageBitmap(Bitmap.createBitmap(b, b.getWidth() - 470, 0, 470, b.getHeight()));
            podglad.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.zaokraglij(podglad, 11);
            ramka.addView(podglad, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            c.addView(ramka, Ui.lp(Ui.MATCH, 80));
            c.addView(Ui.tekst(this, Motyw.NAZWY_TEL[i], 17, akt ? m.txt : m.dim, akt ? Ui.J500 : Ui.J400));
            final String t = Motyw.TLA[i];
            c.setOnClickListener(v -> { Motyw.prefs(this).edit().putString("tlo", t).apply(); zbuduj(); });
            tla.addView(c, Ui.lpW(0, Ui.WRAP, 1));
        }
        p.addView(tla, Ui.lp(Ui.MATCH, Ui.WRAP));
    }

    private void panelKalendarz(LinearLayout p) {
        String adres = adresKalendarza();
        tytulSekcji(p, "Kalendarz", "plan dnia na Starcie, „Prowadź” i „Zadzwoń” do klienta");
        if (!adres.isEmpty()) {
            String st = bladKalendarza != null ? "nie mogę pobrać: " + bladKalendarza
                    : "połączony" + (kalendarzPobrany > 0 ? ", pobrany o " + new SimpleDateFormat("H:mm", PL).format(new Date(kalendarzPobrany)) : "");
            wiersz(p, "Twój kalendarz", st, bladKalendarza != null ? UWAGA : OK, "Pobierz teraz", () -> { pobierzKalendarzTeraz(); toast("Pobieram kalendarz…"); h.postDelayed(this::zbuduj, 3000); });
            wiersz(p, "Odłącz kalendarz", "plan zniknie ze Startu – połączysz go znów kodem poniżej", INFO, "Odłącz",
                    () -> { Motyw.prefs(this).edit().remove("kalendarz").apply(); wpisy = null; Kilometrowka.plan = null;
                        //noinspection ResultOfMethodCallIgnored
                        new java.io.File(getFilesDir(), "kalendarz.json").delete(); zbuduj(); });
        }
        tytulSekcji(p, adres.isEmpty() ? "Jak połączyć" : "Połącz inny kalendarz", "raz, iPhone'em");
        LinearLayout r = Ui.poziom(this, 28);
        r.setGravity(Gravity.TOP);
        ImageView qr = new ImageView(this);
        String ip = Serwer.adres();
        if (ip != null) qr.setImageBitmap(kodQR("http://" + ip + ":" + Serwer.PORT + "/", 260));
        r.addView(qr, Ui.lp(260, 260));
        LinearLayout kroki = Ui.pion(this, 12);
        String[] k = {
                "1. Radio ma internet z hotspotu iPhone'a – tak jak teraz.",
                "2. Zeskanuj ten kod aparatem iPhone'a" + (ip != null ? " (albo wpisz w Safari:  http://" + ip + ":" + Serwer.PORT + ")" : "") + ".",
                "3. Na stronie wklej adres kalendarza, który dostałeś w czacie od Claude.",
                "4. Stuknij „Zapisz w radiu”. Plan pojawi się na Starcie.",
        };
        for (String x : k) {
            TextView t = Ui.tekst(this, x, 18, m.sub, Ui.J400);
            t.setSingleLine(false); t.setMaxLines(3);
            kroki.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        r.addView(kroki, Ui.lpW(0, Ui.WRAP, 1));
        p.addView(r);
        if (ip == null) uwaga(p, "Radio nie jest połączone z żadną siecią Wi-Fi – włącz hotspot w iPhonie.");
        if (Serwer.blad != null) uwaga(p, "Strona w radiu nie działa (" + Serwer.blad + ") – uruchom radio ponownie.");
    }

    /** Ustawienia → Telefon: kontakty i dzwonienie przez iPhone'a, SMS-y na ekranie. */
    private void panelTelefon(LinearLayout p) {
        tytulSekcji(p, "Telefon", "iPhone połączony z radiem przez Bluetooth");
        boolean tel = Telefon.zgoda(this) && zgoda(Manifest.permission.CALL_PHONE);
        wiersz(p, "Kontakty, ostatnie połączenia i dzwonienie", tel ? "włączone – ekran Telefon i „Zadzwoń” w Kalendarzu" : "wyłączone – ekran Telefon będzie pusty",
                tel ? OK : UWAGA, tel ? null : "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG,
                        Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE }, 4));

        boolean rz = Rozmowa.wlaczony(this);
        wiersz(p, "Ekran rozmowy X5", !rz ? "wyłączony – dzwoniący telefon pokazuje radio" : !Klawisze.dziala ? "włącz „X5 System” w Ułatwieniach dostępu – inaczej zostaje ekran radia" : "włączony – przy prowadzeniu tylko pasek na dole",
                rz ? Klawisze.dziala ? OK : UWAGA : INFO, rz && !Klawisze.dziala ? "Otwórz" : rz ? "Wyłącz" : "Włącz", () -> { if (rz && !Klawisze.dziala) ulatwienia(); else { Motyw.prefs(this).edit().putBoolean(Rozmowa.P_WL, !rz).apply(); Rozmowa.odswiez(); zbuduj(); } });

        tytulSekcji(p, "SMS-y", "nowy SMS pokazuje się na górze ekranu");
        boolean smsZ = zgoda(Manifest.permission.RECEIVE_SMS);
        boolean czyt = Motyw.prefs(this).getBoolean("sms_czytaj", true);
        wiersz(p, "SMS-y z iPhone'a na ekranie", smsZ ? "włączone" + (Jazda.smsOdebrane > 0 ? " – odebrane od uruchomienia: " + Jazda.smsOdebrane : "") : "wyłączone",
                smsZ ? OK : UWAGA, smsZ ? null : "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.RECEIVE_SMS }, 6));
        if (smsZ) wiersz(p, "Czytaj SMS-y na głos", czyt ? "tak – nadawca i treść, muzyka gra dalej" : "nie – tylko na ekranie", czyt ? OK : INFO,
                czyt ? "Wyłącz" : "Włącz", () -> { Motyw.prefs(this).edit().putBoolean("sms_czytaj", !czyt).apply(); zbuduj(); });
        uwaga(p, "Na iPhonie raz: Ustawienia → Bluetooth → ⓘ przy radiu → włącz „Pokaż powiadomienia”. "
                + "Odpisać z radia się nie da – iPhone nie pozwala wysyłać SMS-ów przez Bluetooth.");
    }

    /** Ustawienia → Fotoradary: ostrzeżenia, dane, głos, zgłaszanie. */
    private void panelFotoradary(LinearLayout p) {
        boolean fr = Fotoradary.wlaczone(this);
        tytulSekcji(p, "Ostrzeżenia", "zawsze – także bez prowadzenia i bez internetu");
        wiersz(p, "Ostrzegaj przed fotoradarami", fr ? "włączone – fotoradary i odcinkowe głosem, kamery na czerwonym tylko na ekranie" : "wyłączone",
                fr ? OK : UWAGA, fr ? "Wyłącz" : "Włącz", () -> { Motyw.prefs(this).edit().putBoolean("fotoradary", !fr).apply(); if (!fr) Jazda.start(this); zbuduj(); });
        if (!fr) { uwaga(p, "Gdy włączysz, X5 System pobierze dane i głos – potrzebny raz internet."); return; }

        tytulSekcji(p, "Dane", "GITD, OpenStreetMap i Twoje zgłoszenia · same odświeżają się raz na dobę");
        String dane = Zagrozenia.pobiera ? "pobieram najnowsze…" : Zagrozenia.opis(this) + (Zagrozenia.blad != null ? " – ostatnio błąd: " + Zagrozenia.blad : "");
        wiersz(p, "W radiu", dane, Zagrozenia.jest() ? OK : UWAGA, "Pobierz najnowsze",
                () -> { Zagrozenia.pobierzWTle(this, true); toast("Pobieram najnowsze dane o fotoradarach…"); h.postDelayed(this::zbuduj, 4000); });

        tytulSekcji(p, "Głos", "ostrzeżenia mówią bez internetu, muzyka po nich gra dalej");
        String lek = Motyw.prefs(this).getString("fr_lektor", "marek");
        String lekN = "zofia".equals(lek) ? "Zofia" : "Marek";
        int gl = Komunikaty.ileGlosow(this), wsz = Komunikaty.ZDANIA.size();
        wiersz(p, "Lektor: " + lekN + " (jak w nawigacji)", gl >= wsz ? "gotowy w radiu" : "pobrano " + gl + " z " + wsz + " zdań – do tego czasu same dźwięki",
                gl >= wsz ? OK : UWAGA, gl >= wsz ? ("zofia".equals(lek) ? "Zmień na Marka" : "Zmień na Zofię") : "Pobierz",
                gl >= wsz ? () -> { Motyw.prefs(this).edit().putString("fr_lektor", "zofia".equals(lek) ? "marek" : "zofia").apply(); Komunikaty.pobierzGlosy(this);
                                toast("Pobieram nowy głos – potrzebny internet"); h.postDelayed(this::zbuduj, 6000); zbuduj(); }
                        : () -> { Komunikaty.pobierzGlosy(this); toast("Pobieram głos – potrzebny internet"); h.postDelayed(this::zbuduj, 6000); });
        wiersz(p, "Posłuchaj ostrzeżenia", "tak brzmi ostrzeżenie przed fotoradarem 50", INFO, "Posłuchaj",
                () -> Komunikaty.powiedz(this, 1, Komunikaty.GONG, "fotoradar", "lim50"));
        wiersz(p, "Gdy prowadzi nawigacja", "ostrzega ona sama (głos nawigacji) – X5 System pokazuje tylko kartę", INFO, null, null);

        tytulSekcji(p, "Zgłoś fotoradar", "którego nie ma w danych");
        uwaga(p, "Jadąc obok niego, przytrzymaj palec na mapie na Starcie. Dodasz go z ograniczeniem z nawigacji. "
                + "Pomyłkę cofniesz, stukając kartę „Zgłoszony” w ciągu 8 sekund.");
    }

    /** Miesiąc pokazywany w Ustawieniach → Kilometrówka (rok × 12 + miesiąc 0–11); -1 = bieżący. */
    private int kilMiesiac = -1;
    static final String[] MIESIACE = { "Styczeń", "Luty", "Marzec", "Kwiecień", "Maj", "Czerwiec", "Lipiec", "Sierpień", "Wrzesień",
            "Październik", "Listopad", "Grudzień" };
    static final String[] MIESIACE_D = { "stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września",
            "października", "listopada", "grudnia" };

    static String jazd(int n) {
        return n == 1 ? "1 jazda" : n % 10 >= 2 && n % 10 <= 4 && (n % 100 < 10 || n % 100 >= 20) ? n + " jazdy" : n + " jazd";
    }

    /**
     * Ustawienia → Kilometrówka (od 1.11): jazdy służbowe zapisane w radiu – bez internetu. Miesiąc z podsumowaniem, lista jazd
     * (stuknięcie = cel wyjazdu), „Na telefon” (kody QR do Dziennika Auta), dane auta do ewidencji. Serwer X5 – opcjonalnie, na dole.
     */
    private void panelKilometrowka(LinearLayout p) {
        SharedPreferences pr = Motyw.prefs(this);
        java.util.Calendar teraz = java.util.Calendar.getInstance();
        int biez = teraz.get(java.util.Calendar.YEAR) * 12 + teraz.get(java.util.Calendar.MONTH);
        int km0 = kilMiesiac < 0 ? biez : kilMiesiac;
        int rok = km0 / 12, mies = km0 % 12 + 1;
        List<Kilometrowka.Trasa> trasy = Kilometrowka.miesiac(this, rok, mies);

        tytulSekcji(p, "Jazdy służbowe", "zaczynasz teczką przy zegarze – koniec: drugie stuknięcie albo zgaszenie auta");
        if (Kilometrowka.trwa(this)) {
            wiersz(p, "Teraz trwa jazda służbowa", "od " + new SimpleDateFormat("H:mm", PL).format(new Date(Kilometrowka.odKiedy(this)))
                    + String.format(PL, " · %.1f km", Kilometrowka.kmTeraz(this)), OK, "Zakończ", () -> Okna.koniecJazdy(this));
        }
        // miesiąc: ◀ Grudzień 2026 ▶ · podsumowanie · Na telefon
        LinearLayout mr = Ui.poziom(this, 12);
        mr.setGravity(Gravity.CENTER_VERTICAL);
        TextView wstecz = Ui.tekst(this, "‹", 34, m.txt, Ui.J400);
        wstecz.setGravity(Gravity.CENTER); wstecz.setBackground(Ui.kafel(m));
        wstecz.setOnClickListener(v -> { kilMiesiac = km0 - 1; zbuduj(); });
        mr.addView(wstecz, Ui.lp(56, 56));
        LinearLayout mt = Ui.pion(this, 2);
        mt.addView(Ui.auto(Ui.tekst(this, MIESIACE[mies - 1] + " " + rok, 24, m.txt, Ui.J600), 16), Ui.lp(Ui.MATCH, Ui.WRAP));
        double suma = Kilometrowka.suma(trasy);
        mt.addView(Ui.auto(Ui.tekst(this, trasy.isEmpty() ? "brak jazd służbowych" : jazd(trasy.size()) + " · " + String.format(PL, "%.1f km", suma)
                + " · " + Kilometrowka.dni(trasy) + (Kilometrowka.dni(trasy) == 1 ? " dzień" : " dni"), 17, m.sub, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
        mr.addView(mt, Ui.lpW(0, Ui.WRAP, 1));
        TextView dalej = Ui.tekst(this, "›", 34, km0 >= biez ? m.dim : m.txt, Ui.J400);
        dalej.setGravity(Gravity.CENTER); dalej.setBackground(Ui.kafel(m));
        dalej.setAlpha(km0 >= biez ? 0.4f : 1f);
        if (km0 < biez) dalej.setOnClickListener(v -> { kilMiesiac = km0 + 1; zbuduj(); });
        mr.addView(dalej, Ui.lp(56, 56));
        if (!trasy.isEmpty()) {
            TextView tel = Ui.tekst(this, "Na telefon", 18, m.naAkc, Ui.J500);
            tel.setGravity(Gravity.CENTER); tel.setPadding(24, 0, 24, 0);
            tel.setBackground(Ui.kafelAkcent(m));
            StartNowy.nacisk(tel);
            final List<Kilometrowka.Trasa> tt = trasy;
            tel.setOnClickListener(v -> Okna.kodyKilometrowki(this, MIESIACE[mies - 1] + " " + rok,
                    Kilometrowka.kody(Kilometrowka.eksport(this, rok, mies)), tt.size(), Kilometrowka.suma(tt)));
            mr.addView(tel, Ui.lp(Ui.WRAP, 56));
        }
        p.addView(mr, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 10));
        p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
        if (trasy.isEmpty()) {
            uwaga(p, km0 == biez ? "W tym miesiącu nie ma jeszcze jazd służbowych. Jadąc służbowo, stuknij teczkę obok zegara – zaświeci się, a radio zacznie zapisywać trasę."
                    : "W tym miesiącu nie ma jazd służbowych.");
        } else {
            SimpleDateFormat fd = new SimpleDateFormat("EEE d.MM", PL), fg = new SimpleDateFormat("H:mm", PL);
            for (int i = trasy.size() - 1; i >= 0; i--) {
                Kilometrowka.Trasa t = trasy.get(i);
                LinearLayout w = Ui.poziom(this, 16);
                w.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout kiedy = Ui.pion(this, 2);
                kiedy.addView(Ui.tekst(this, fd.format(new Date(t.start)), 18, m.txt, Ui.J500));
                kiedy.addView(Ui.tekst(this, fg.format(new Date(t.start)) + "–" + fg.format(new Date(t.koniec)), 15, m.dim, Ui.J400));
                w.addView(kiedy, Ui.lp(120, Ui.WRAP));
                LinearLayout co = Ui.pion(this, 2);
                String trasa = (t.skad.isEmpty() ? "?" : t.skad) + "  →  " + (t.dokad.isEmpty() ? "?" : t.dokad);
                co.addView(Ui.auto(Ui.tekst(this, trasa, 18, m.txt, Ui.J400), 13), Ui.lp(Ui.MATCH, Ui.WRAP));
                co.addView(Ui.auto(Ui.tekst(this, t.cel.isEmpty() ? "dodaj cel wyjazdu" : t.cel, 15, t.cel.isEmpty() ? kolorUwaga() : m.sub, Ui.J400), 12),
                        Ui.lp(Ui.MATCH, Ui.WRAP));
                w.addView(co, Ui.lpW(0, Ui.WRAP, 1));
                w.addView(Ui.tekst(this, String.format(PL, "%.1f km", t.km), 19, m.txt, Ui.J500));
                final long id = t.start;
                final String cel = t.cel;
                w.setOnClickListener(v -> Okna.tekst(this, "Cel wyjazdu", fd.format(new Date(id)) + " · " + trasa, cel,
                        android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES,
                        x -> { Kilometrowka.zmien(this, id, "cel", x); zbuduj(); }));
                p.addView(w, Ui.lp(Ui.MATCH, 70));
                p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
            }
            uwaga(p, "Stuknij jazdę, żeby wpisać cel. Cel i adres radio bierze samo z Kalendarza, gdy jedziesz na spotkanie z planu. Miejscowość i numer domu dopisze telefon.");
        }

        tytulSekcji(p, "Dane do ewidencji", "wpisujesz raz – trafiają na wydruk w Dzienniku Auta");
        String nr = pr.getString("kil_nr", ""), kier = pr.getString("kil_kier", "");
        wiersz(p, "Numer rejestracyjny", nr.isEmpty() ? "nie wpisany" : nr, nr.isEmpty() ? INFO : OK, nr.isEmpty() ? "Wpisz" : "Zmień",
                () -> Okna.tekst(this, "Numer rejestracyjny", "np. LU 12345", nr, android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS,
                        x -> { pr.edit().putString("kil_nr", x.toUpperCase(PL)).apply(); zbuduj(); }));
        wiersz(p, "Kierowca", kier.isEmpty() ? "nie wpisany" : kier, kier.isEmpty() ? INFO : OK, kier.isEmpty() ? "Wpisz" : "Zmień",
                () -> Okna.tekst(this, "Kierowca", "imię i nazwisko", kier, android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS,
                        x -> { pr.edit().putString("kil_kier", x).apply(); zbuduj(); }));
        boolean lic = pr.contains("kil_licznik");
        wiersz(p, "Stan licznika", lic ? String.format(PL, "%,d km", pr.getLong("kil_licznik", 0)) + " – wpisany "
                        + new SimpleDateFormat("d.MM.yyyy", PL).format(new Date(pr.getLong("kil_licznik_t", 0))) : "przepisz z licznika auta – np. na początku miesiąca",
                lic ? OK : INFO, lic ? "Zmień" : "Wpisz",
                () -> Okna.tekst(this, "Stan licznika", "tyle, ile pokazuje licznik auta – w kilometrach", lic ? String.valueOf(pr.getLong("kil_licznik", 0)) : "",
                        android.text.InputType.TYPE_CLASS_NUMBER, x -> {
                            try { pr.edit().putLong("kil_licznik", Long.parseLong(x.replaceAll("[^0-9]", ""))).putLong("kil_licznik_t", System.currentTimeMillis()).apply(); }
                            catch (Throwable e) { toast("Wpisz same cyfry"); }
                            zbuduj();
                        }));
        boolean tlo = android.os.Build.VERSION.SDK_INT < 29 || zgoda(Manifest.permission.ACCESS_BACKGROUND_LOCATION);
        wiersz(p, "Zapis także pod inną aplikacją", tlo ? "włączony – trasa zapisuje się, gdy na ekranie jest np. nawigacja z Aplikacji"
                        : "tylko gdy na ekranie jest X5 System", tlo ? OK : UWAGA, tlo ? null : "Zezwól",
                () -> requestPermissions(new String[] { Manifest.permission.ACCESS_BACKGROUND_LOCATION }, 8));

        tytulSekcji(p, "Serwer X5 (opcjonalnie)", "„gdzie zaparkowałem” na WhatsAppie i raporty – kilometrówka go nie potrzebuje");
        boolean sx = SerwerX5.polaczony(this);
        String sxOpis = !sx ? "niepołączony – kod dostaniesz na serwerze:  sudo x5 paruj"
                : "połączony" + (Jazda.ostatniaWysylka > 0 ? ", ostatnio wysłano o " + new SimpleDateFormat("H:mm", PL).format(new Date(Jazda.ostatniaWysylka)) : "")
                + (Jazda.ostatniBlad.isEmpty() ? "" : " – błąd: " + Jazda.ostatniBlad);
        wiersz(p, "Serwer X5", sxOpis, sx ? (Jazda.ostatniBlad.isEmpty() ? OK : UWAGA) : INFO, sx ? "Połącz ponownie" : "Wpisz kod", () -> Okna.kod(this));
    }

    private void panelSystem(LinearLayout p) {
        tytulSekcji(p, "X5 System " + BuildConfig.VERSION_NAME, "aktualizuje się z GitHuba jednym stuknięciem");
        String akt = Aktualizacja.pobiera ? "pobieram " + Aktualizacja.nowa + (Aktualizacja.procent >= 0 ? " – " + Aktualizacja.procent + "%" : "…")
                : Aktualizacja.nowa != null ? "jest nowa " + Aktualizacja.nowa + (Aktualizacja.opis.isEmpty() ? "" : " – " + Aktualizacja.opis)
                : Aktualizacja.blad != null ? "nie mogę sprawdzić: " + Aktualizacja.blad : "masz najnowszą";
        wiersz(p, "Aktualizacja", akt, Aktualizacja.nowa != null || Aktualizacja.blad != null ? UWAGA : OK,
                Aktualizacja.pobiera ? null : Aktualizacja.nowa != null ? "Zainstaluj" : "Sprawdź",
                () -> { if (Aktualizacja.nowa != null) Aktualizacja.instaluj(this); else { Aktualizacja.sprawdz(this, true); toast("Sprawdzam na GitHubie…"); } });

        tytulSekcji(p, "Ekran główny radia", "domek na radiu prowadzi do X5 – ekran radia zostaje pod ręką niżej");
        boolean eg = EkranGlowny.wlaczone(this), egOk = eg && EkranGlowny.x5Domyslny(this);
        wiersz(p, "X5 jako ekran główny", EkranGlowny.opis(this), egOk ? OK : eg ? UWAGA : INFO, eg ? "Przywróć ekran radia" : "Włącz",
                () -> { if (eg) { EkranGlowny.przywroc(this, "kierowca w Ustawieniach"); toast("Domek prowadzi znów do ekranu radia"); }
                        else EkranGlowny.wlacz(this);
                        zbuduj(); });
        if (eg && !egOk) wiersz(p, "Zgoda Androida", "Android zapyta: „X5 System jako ekran główny?” – wybierz X5 System", UWAGA, "Zatwierdź",
                () -> EkranGlowny.zatwierdz(this));

        tytulSekcji(p, "Po odpaleniu auta", "X5 nie budzi radia – reaguje tylko na start, który radio robi samo");
        boolean po = PoOdpaleniu.wlaczone(this);
        wiersz(p, "X5 sam na ekranie", po ? "włączone – po odpaleniu radio od razu pokazuje X5 System" : "wyłączone – po odpaleniu radio pokazuje swój ekran",
                po ? OK : INFO, po ? "Wyłącz" : "Włącz", () -> { PoOdpaleniu.ustaw(this, !po); if (!po) Jazda.start(this); zbuduj(); });
        String alarm = PoOdpaleniu.alarm(this);
        wiersz(p, "Akumulator – sen radia", alarm.isEmpty() ? PoOdpaleniu.opisSnu(this) : "radio nie zasnęło po zgaszeniu – " + alarm,
                alarm.isEmpty() ? (PoOdpaleniu.postoje(this).isEmpty() ? INFO : OK) : UWAGA, null, null);
        uwaga(p, "Po zgaszeniu radio czuwa chwilę i zasypia – X5 tego nie blokuje i nie budzi go na postoju. Każdy postój jest zapisany w raporcie diagnostyki.");

        tytulSekcji(p, "Zgody", "bez nich część rzeczy nie działa");
        boolean lok = zgoda(Manifest.permission.ACCESS_FINE_LOCATION);
        wiersz(p, "Lokalizacja", lok ? "włączona – mapa, prędkość, pogoda, fotoradary" : "wyłączona – mapa i fotoradary nie działają", lok ? OK : UWAGA,
                lok ? null : "Zezwól", () -> requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 1));
        boolean pow = Sluchacz.wlaczony(this);
        wiersz(p, "Dostęp do powiadomień", pow ? "włączony – tytuły muzyki, manewry, muzyka gra po komunikatach" : "wyłączony – brak tytułów muzyki",
                pow ? OK : UWAGA, pow ? "Otwórz" : "Włącz",
                () -> { try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });

        tytulSekcji(p, "Asystent „Hej BMW”", "głos zostaje w radiu, nic nie idzie do internetu");
        boolean hw = Haslo.wlaczone(this), hg = Haslo.gotowe(this);
        wiersz(p, "Reaguj na „Hej BMW”", !hw ? "wyłączone – zostaje przycisk mikrofonu przy zegarze" : !hg ? "brakuje mikrofonu albo rozumienia mowy – patrz „Do zrobienia”" : !Haslo.blad.isEmpty() && !Haslo.slucha() ? "włączone, ale " + Haslo.blad : "włączone – słucha, gdy X5 jest na ekranie",
                !hw ? INFO : hg ? OK : UWAGA, hw ? "Wyłącz" : "Włącz", () -> { Motyw.prefs(this).edit().putBoolean(Haslo.P_WL, !hw).apply(); zbuduj(); });

        tytulSekcji(p, "Muzyka", "");
        boolean ip = IphonePierwszy.wlaczone(this);
        wiersz(p, "iPhone wygrywa", ip ? "puścisz utwór na iPhonie – radio od razu gra iPhone'a, nawet gdy grało radio FM" : "wyłączone – po puszczeniu na iPhonie trzeba stuknąć „graj” w X5",
                ip ? OK : INFO, ip ? "Wyłącz" : "Włącz", () -> { IphonePierwszy.ustaw(this, !ip); zbuduj(); });
        boolean pg = PasekGlosnosci.wlaczony(this);
        wiersz(p, "Pasek głośności X5", !pg ? "wyłączony – głośność pokazuje radio" : !Klawisze.dziala ? "włącz „X5 System” w Ułatwieniach dostępu – inaczej zostaje pasek radia" : "włączony – zamiast okienka radia",
                pg ? Klawisze.dziala ? OK : UWAGA : INFO, pg && !Klawisze.dziala ? "Otwórz" : pg ? "Wyłącz" : "Włącz", () -> { if (pg && !Klawisze.dziala) ulatwienia(); else { Motyw.prefs(this).edit().putBoolean(PasekGlosnosci.P_WL, !pg).apply(); if (pg) PasekGlosnosci.stop(); else if (Klawisze.ja != null) PasekGlosnosci.start(Klawisze.ja); zbuduj(); } });
        boolean zrApl = Motyw.prefs(this).getBoolean("zr_aplikacja", true);
        wiersz(p, "Gdy źródło muzyki nie włączy się samo", zrApl ? "otwieram na 3 s aplikację producenta i wracam" : "nic nie otwieram", zrApl ? OK : INFO,
                zrApl ? "Wyłącz" : "Włącz", () -> { Motyw.prefs(this).edit().putBoolean("zr_aplikacja", !zrApl).apply(); zbuduj(); });

        tytulSekcji(p, "Radio", "ustawienia producenta – X5 System ich nie zmienia");
        wiersz(p, "Ustawienia Androida", "Wi-Fi, Bluetooth, dźwięk, data", INFO, "Otwórz",
                () -> { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });
        wiersz(p, "Ekran fabryczny radia", "Start producenta, gdyby był potrzebny", INFO, "Otwórz", this::ekranFabryczny);
    }

    private void panelDiagnostyka(LinearLayout p) {
        tytulSekcji(p, "Raport dla Claude", "X5 sam zbiera, co się dzieje w radiu – około minuty, niczego nie zmienia");
        LinearLayout r = Ui.poziom(this, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView start = Ui.tekst(this, raportTrwa ? "Zbieram… chwilę" : "Zrób raport", 22, m.naAkc, Ui.J500);
        start.setGravity(Gravity.CENTER); start.setPadding(34, 0, 34, 0);
        start.setBackground(Ui.kafelAkcent(m));
        start.setOnClickListener(v -> zrobRaport());
        r.addView(start, Ui.lp(Ui.WRAP, 68));
        if (serwer.raport.length() > 0) {
            TextView qr = Ui.tekst(this, "Pokaż kod do pobrania raportu", 19, m.txt, Ui.J400);
            qr.setGravity(Gravity.CENTER); qr.setPadding(26, 0, 26, 0);
            qr.setBackground(Ui.kafel(m));
            qr.setOnClickListener(v -> { if (ivQr != null) pokazQrRaportu(); });
            r.addView(qr, Ui.lp(Ui.WRAP, 68));
        }
        p.addView(r, Ui.lp(Ui.MATCH, 68));
        p.addView(new View(this), Ui.lp(Ui.MATCH, 8));
        boolean spr = Sprawdzian.wszystko(this);
        wiersz(p, "Sprawdź mikrofon", spr ? "zrobione – możesz powtórzyć" : "6 krótkich zdań w aucie, około 3 minut", spr ? OK : INFO, "Otwórz", this::otworzSprawdzian);
        if (SerwerX5.polaczony(this)) {
            LinearLayout r2 = Ui.poziom(this, 14);
            r2.setGravity(Gravity.CENTER_VERTICAL);
            TextView wr = Ui.tekst(this, "Wyślij raport na serwer", 19, m.txt, Ui.J400);
            wr.setGravity(Gravity.CENTER); wr.setPadding(26, 0, 26, 0);
            wr.setBackground(Ui.kafel(m));
            wr.setOnClickListener(v -> wyslijRaport());
            r2.addView(wr, Ui.lp(Ui.WRAP, 60));
            TextView zw = Ui.tekst(this, "Zwiad radia → serwer", 19, m.txt, Ui.J400);
            zw.setGravity(Gravity.CENTER); zw.setPadding(26, 0, 26, 0);
            zw.setBackground(Ui.kafel(m));
            zw.setOnClickListener(v -> zwiad());
            r2.addView(zw, Ui.lp(Ui.WRAP, 60));
            p.addView(r2, Ui.lpM(Ui.MATCH, 60, 0, 12, 0, 0));
        }
        LinearLayout dol = Ui.poziom(this, 18);
        dol.setGravity(Gravity.TOP);
        logScroll = new ScrollView(this);
        tvLog = Ui.tekst(this, diagLog.length() == 0 ? "Stuknij „Zrób raport”. Gdy będzie gotowy, pokaże się kod QR – zeskanujesz go iPhone'em i pobierzesz plik." : diagLog.toString(), 16, m.sub, Ui.J400);
        tvLog.setSingleLine(false); tvLog.setEllipsize(null);
        tvLog.setLineSpacing(4, 1);
        logScroll.addView(tvLog);
        dol.addView(logScroll, Ui.lpW(0, Ui.MATCH, 1));
        ivQr = new ImageView(this);
        dol.addView(ivQr, Ui.lp(240, 240));
        ivQr.setVisibility(View.GONE);
        p.addView(dol, Ui.lpM(Ui.MATCH, 0, 0, 16, 0, 0));
        ((LinearLayout.LayoutParams) dol.getLayoutParams()).weight = 1;
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private void ulatwienia() { try { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } }

    void otworzSprawdzian() { Sprawdzian.raport = false; pokaz("sprawdzian"); }

    void koniecKierownicy() { kierownica = null; sekcja = "samochod"; pokaz("ustawienia"); }

    private boolean raportTrwa = false;
    private void zrobRaport() {
        if (raportTrwa) return;
        raportTrwa = true;
        zbuduj();
        testyAutomatyczne(() -> {
            raportTrwa = false;
            zlozRaport("");
            if (biezacy.equals("ustawienia") && sekcja.equals("diagnostyka")) { zbuduj(); pokazQrRaportu(); }
        });
    }

    // ================================================================== odświeżanie zawartości
    /** {noc 1/0, miejsce słońca lub księżyca na łuku 0..1, złota godzina 1/0} – ze wschodu i zachodu słońca z pogody. */
    float[] stanNieba() {
        long t = System.currentTimeMillis();
        Dane.Pogoda p = pogoda;
        if (p == null || p.wschod <= 0 || p.zachod <= p.wschod) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            float godz = c.get(java.util.Calendar.HOUR_OF_DAY) + c.get(java.util.Calendar.MINUTE) / 60f;
            boolean noc = Motyw.nocZegar();
            return new float[] { noc ? 1 : 0, noc ? ((godz + 7) % 24) / 14f : (godz - 7) / 10f, 0 };
        }
        long dzien = p.zachod - p.wschod, dzienMs = 86_400_000L;
        if (t >= p.wschod && t < p.zachod) {
            boolean zl = t - p.wschod < 50 * 60_000L || p.zachod - t < 50 * 60_000L;
            return new float[] { 0, (t - p.wschod) / (float) dzien, zl ? 1 : 0 };
        }
        long od = t >= p.zachod ? t - p.zachod : t - (p.zachod - dzienMs);
        return new float[] { 1, od / (float) (dzienMs - dzien), 0 };
    }

    private void ustawNiebo() {
        if (niebo == null) return;
        float[] sn = stanNieba();
        niebo.ustaw(sn[0] > 0, pogoda == null ? 1 : pogoda.kod, sn[1], sn[2] > 0);
    }

    private void odswiezPogode() {
        ustawNiebo();
        if (start != null) start.odswiez(StartNowy.POGODA);
        if (pogodaEkran != null) { if (pogodaEkran.nowe()) h.post(() -> { if (pogodaEkran != null && pogodaEkran.nowe()) zbuduj(); }); else pogodaEkran.podpis(); }
        odswiezKafelekPogody();
        if (tvTemp == null) return;
        Dane.Pogoda p = pogoda;
        if (p == null) { tvTemp.setText("–"); tvMiasto.setText(miasto.isEmpty() ? "pobieram pogodę…" : miasto); chip.setVisibility(View.INVISIBLE); tvL2.setText(""); tvL3.setText(""); ivL2.setVisibility(View.INVISIBLE); return; }
        long t = System.currentTimeMillis();
        ivPogoda.setImageResource(Dane.ikonaPogody(p.kod, p.noc(t)));
        tvTemp.setText(Dane.minus(Math.round(p.temp)) + "°C");
        tvMiasto.setText((miasto.isEmpty() ? "" : miasto + " · ") + "odcz. " + Dane.minus(Math.round(p.odcz)) + "°");
        chip.setVisibility(View.VISIBLE);
        int kol = p.poziom == 2 ? (pasJasny ? 0xFFC2311E : 0xFFFF8A78) : p.poziom == 1 ? (pasJasny ? 0xFFA45F00 : 0xFFFFC46B) : (pasJasny ? 0xFF1F8A5B : 0xFF7FD8B4);
        chip.setBackground(Ui.pelne(pasJasny ? 0xF2FFFFFF : (kol & 0xFFFFFF) | 0x24000000, 10, (kol & 0xFFFFFF) | 0x8C000000, 1));
        tvStatus.setText(p.status); tvStatus.setTextColor(kol);
        ivStatus.setImageResource(p.poziom == 0 ? R.drawable.ic_check : R.drawable.ic_warn);
        ivStatus.setColorFilter(kol);
        tvL2.setText(p.linia2);
        boolean mroz = p.linia2.contains("°");
        ivL2.setVisibility(mroz ? View.VISIBLE : View.GONE);
        tvL3.setText(p.linia3);
    }

    private void odswiezKalendarz() {
        if (start != null) start.odswiez(StartNowy.KAL);
        if (karta != null) karta.odswiez();
        if (boxKal == null) return;
        boxKal.removeAllViews();
        LinearLayout gl = Ui.poziom(this, 0);
        gl.addView(Ui.etykieta(this, "KALENDARZ", m.dim), Ui.lpW(0, Ui.WRAP, 1));
        TextView licz = Ui.tekst(this, "", 16, m.dim, Ui.J400);
        gl.addView(licz);
        boxKal.addView(gl, Ui.lp(Ui.MATCH, Ui.WRAP));
        String adres = adresKalendarza();
        if (adres.isEmpty()) {
            boxKal.addView(new View(this), Ui.lpW(1, 0, 1));
            boxKal.addView(Ui.ikona(this, R.drawable.ic_calendar, m.akcent, 44));
            boxKal.addView(Ui.tekst(this, "Połącz z Kalendarzem", 26, m.txt, Ui.J500), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 14, 0, 0));
            TextView o = Ui.tekst(this, "Stuknij tutaj – pokażę kod do zeskanowania iPhone'em.", 18, m.sub, Ui.J400);
            o.setSingleLine(false);
            boxKal.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
            boxKal.addView(new View(this), Ui.lpW(1, 0, 1));
            return;
        }
        List<Dane.Wpis> w = wpisy;
        if (w == null) {
            boxKal.addView(Ui.tekst(this, bladKalendarza != null ? "Nie mogę pobrać planu (" + bladKalendarza + ")" : "Pobieram plan…", 18, m.sub, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 24, 0, 0));
            return;
        }
        long t = System.currentTimeMillis();
        String dzis = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t));
        Calendar jc = Calendar.getInstance(); jc.add(Calendar.DAY_OF_MONTH, 1);
        String jutro = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(jc.getTime());
        int nDzis = 0, nJutro = 0;
        List<Dane.Wpis> nadch = new ArrayList<>();
        for (Dane.Wpis x : w) {
            if (x.data.equals(dzis)) nDzis++;
            if (x.data.equals(jutro)) nJutro++;
            if (x.koniecMs > t && !(x.calyDzien && x.data.compareTo(dzis) < 0)) nadch.add(x);
        }
        Collections.sort(nadch, (a, b) -> {
            int c = a.data.compareTo(b.data);
            if (c != 0) return c;
            if (a.calyDzien != b.calyDzien) return a.calyDzien ? 1 : -1;
            return Long.compare(a.startMs, b.startMs);
        });
        licz.setText("dziś " + nDzis + " · jutro " + nJutro);
        if (nadch.isEmpty()) {
            boxKal.addView(new View(this), Ui.lpW(1, 0, 1));
            boxKal.addView(Ui.tekst(this, "Brak planów", 28, m.txt, Ui.J500));
            boxKal.addView(Ui.tekst(this, "na najbliższe 5 tygodni", 18, m.sub, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 6, 0, 0));
            boxKal.addView(new View(this), Ui.lpW(1, 0, 1));
            return;
        }
        Dane.Wpis a = nadch.get(0);
        int kolor = a.kolor != 0 ? a.kolor : m.akcent;
        LinearLayout duzy = Ui.poziom(this, 16);
        duzy.setGravity(Gravity.TOP);
        duzy.addView(Ui.kreska(this, kolor), Ui.lp(4, Ui.MATCH));
        LinearLayout tx = Ui.pion(this, 0);
        boolean trwa = !a.calyDzien && a.startMs <= t;
        String etyk = dzien(a.data, dzis, jutro) + " · " + (a.calyDzien ? "CAŁY DZIEŃ" : trwa ? "TERAZ · DO " + a.koniec : a.start);
        TextView e = Ui.tekst(this, etyk, 16, m.akcent, Ui.J600);
        e.setLetterSpacing(0.12f);
        tx.addView(e);
        TextView ty = Ui.tekst(this, "", 32, m.txt, Ui.J500);
        Ui.dopasuj(ty, a.tytul, 372 - 44 - 20, 32, 22, 2);
        ty.setLineSpacing(0, 1.05f);
        tx.addView(ty, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 0));
        if (!a.miejsce.isEmpty()) {
            LinearLayout mj = Ui.poziom(this, 6);
            mj.addView(Ui.ikona(this, R.drawable.ic_pin, m.sub, 18));
            mj.addView(Ui.tekst(this, a.miejsce, 18, m.sub, Ui.J400));
            tx.addView(mj, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
        }
        tx.addView(Ui.tekst(this, odliczanie(a, t), 21, m.akcent, Ui.J400), Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
        duzy.addView(tx, Ui.lpW(0, Ui.WRAP, 1));
        boxKal.addView(duzy, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 14, 0, 0));
        if (nadch.size() > 1) {
            View kreska = Ui.kreska(this, m.ciemny ? 0x1AFFFFFF : 0x14000000);
            boxKal.addView(kreska, Ui.lpM(Ui.MATCH, 1, 0, 14, 0, 10));
            for (int i = 1; i < Math.min(3, nadch.size()); i++) {
                Dane.Wpis b = nadch.get(i);
                LinearLayout r = Ui.poziom(this, 12);
                r.setGravity(Gravity.TOP);
                View kr = new View(this);
                GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(b.kolor != 0 ? b.kolor : m.akcent);
                kr.setBackground(g);
                r.addView(kr, Ui.lpM(9, 9, 0, 8, 0, 0));
                LinearLayout c = Ui.pion(this, 0);
                TextView l = Ui.tekst(this, dzien(b.data, dzis, jutro) + " · " + (b.calyDzien ? "CAŁY DZIEŃ" : b.start), 15, m.dim, Ui.J400);
                l.setLetterSpacing(0.08f);
                c.addView(l);
                TextView bt = Ui.tekst(this, "", 22, m.txt, Ui.J400);
                Ui.dopasuj(bt, b.tytul, 372 - 44 - 21, 22, 17, 1);   // szer. karty − marginesy − kropka; długi tytuł: mniejsze litery zamiast „…”
                c.addView(bt);
                r.addView(c, Ui.lpW(0, Ui.WRAP, 1));
                boxKal.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 4));
                // długi pierwszy wpis (2 linie tytułu i adres) – kolejny nie wchodzi pod dół karty, tylko go nie ma
                if (!Ui.miesci(boxKal, 372, 380)) { boxKal.removeView(r); break; }
            }
            if (boxKal.getChildAt(boxKal.getChildCount() - 1) == kreska) boxKal.removeView(kreska);
        }
    }

    private static String dzien(String d, String dzis, String jutro) {
        if (d.equals(dzis)) return "DZIŚ";
        if (d.equals(jutro)) return "JUTRO";
        try {
            Date x = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(d);
            return new SimpleDateFormat("EEE d MMM", PL).format(x).replace(".", "").toUpperCase(PL);
        } catch (Exception e) { return d; }
    }

    static String odliczanie(Dane.Wpis a, long t) {
        if (a.calyDzien) return "cały dzień";
        if (a.startMs <= t) return "trwa do " + a.koniec;
        long min = (a.startMs - t + 59_999) / 60_000;
        if (min < 60) return "za " + min + " min";
        if (min < 24 * 60) return "za " + (min / 60) + " godz." + (min % 60 > 0 ? " " + (min % 60) + " min" : "");
        long dni = Math.round((a.startMs - t) / 86_400_000.0);
        return dni <= 1 ? "jutro" : "za " + dni + " dni";
    }

    void odswiezMuzykeTeraz() { odswiezMuzyke(); }

    private void odswiezMuzyke() {
        if (start != null) start.odswiez(StartNowy.MUZ);
        if (wyglad != null) wyglad.odswiezTlo();
        if (muzykaTresc == null) return;
        if (!odt.dostep() && (Sluchacz.polaczony || Sluchacz.wlaczony(this))) odt.start(() -> h.post(this::odswiezMuzyke));
        odswiezChipy();
        if (muzykaDuza && ivOkladka != null && (!odt.dostep() || !odt.jest())) { ivOkladka.setImageBitmap(obraz("tla/winyl.jpg")); ivOkladka.setAlpha(0.55f); if (tarczaMuz != null) tarczaMuz.ustaw(null, -1, "", false); }
        if (!odt.dostep()) {
            muzykaTresc.setVisibility(View.INVISIBLE); muzykaBrak.setVisibility(View.VISIBLE);
            tvBrakTytul.setText("Muzyka");
            tvBrakOpis.setText("Stuknij tutaj i włącz „X5 System” w dostępie do powiadomień – wtedy zobaczysz, co gra.");
            muzykaBrak.setOnClickListener(v -> { try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });
            return;
        }
        if (!odt.jest()) {
            muzykaTresc.setVisibility(View.INVISIBLE); muzykaBrak.setVisibility(View.VISIBLE);
            tvBrakTytul.setText("Nic nie gra");
            tvBrakOpis.setText(chipyZrodel != null ? "Wybierz źródło u góry albo włącz muzykę na iPhonie." : "Stuknij, żeby wybrać: iPhone albo Radio FM.");
            muzykaBrak.setOnClickListener(null);
            muzykaBrak.setClickable(false);
            return;
        }
        muzykaTresc.setVisibility(View.VISIBLE); muzykaBrak.setVisibility(View.GONE);
        String pkg = odt.pakiet();
        String zr = Odtwarzacz.zrodlo(pkg);
        if (zr == null) zr = nazwaAplikacji(pkg);
        String tyt = odt.tytul(), wyk = odt.wykonawca();
        boolean radio = odt.radio();
        if (radio && tyt.isEmpty()) { tyt = wyk.isEmpty() ? zr : wyk; if (tyt.equals(wyk)) wyk = ""; }
        tvZrodlo.setText(zr.toUpperCase(PL));
        // tytuł i wykonawca w całości: mniejsze litery zamiast „…”
        Ui.dopasuj(tvTytul, tyt.isEmpty() ? "—" : muzykaDuza ? tyt : StartNowy.krotkiTytul(tyt), szerTytulu, muzykaDuza ? 54 : 27, muzykaDuza ? 34 : 19, 2);
        Ui.dopasuj(tvWyk, wyk, szerWyk, muzykaDuza ? 30 : 21, muzykaDuza ? 22 : 16, 2);
        tvWyk.setVisibility(wyk.isEmpty() ? View.GONE : View.VISIBLE);
        if (tvAlbum != null) {
            String alb = odt.album();
            if (alb.equalsIgnoreCase(tyt) || alb.equalsIgnoreCase(wyk)) alb = "";
            tvAlbum.setText(alb);
            tvAlbum.setVisibility(alb.isEmpty() || !muzykaDuza ? View.GONE : View.VISIBLE);
        }
        ivOkladka.setAlpha(1f);
        ivPlay.setImageResource(odt.gra() ? R.drawable.ic_pause : R.drawable.ic_play);
        Bitmap b = odt.okladka();
        if (b == null && !radio) b = Dane.okladkaZPamieci(wyk + "|" + tyt);
        if (b != null) ivOkladka.setImageBitmap(b);
        else if (radio) ivOkladka.setImageBitmap(RadioEkran.teraz() != null ? Stacje.okladka(this, RadioEkran.teraz(), m) : okladkaRadia(zr));
        else {
            ivOkladka.setImageBitmap(obraz("tla/winyl.jpg"));
            // jedno szukanie okładki na utwór (bez tego każde odświeżenie – pauza, postęp – zaczynało nowe pobieranie)
            if (!tyt.isEmpty() && !Dane.okladkiBrak(wyk + "|" + tyt) && szukaneOkladki.add(wyk + "|" + tyt)) {
                final String kw = wyk, kt = tyt;
                new Thread(() -> { Bitmap o = Dane.okladka(kw, kt); h.post(() -> { szukaneOkladki.remove(kw + "|" + kt); if (o != null && kt.equals(odt.tytul())) odswiezMuzyke(); }); }, "okladka").start();
            }
        }
        if (tarczaMuz != null) {
            long dl = odt.dlugosc(), po = odt.pozycja();
            tarczaMuz.ustaw(b != null ? b : radio ? okladkaRadia(zr) : null, dl > 0 ? po / (float) dl : -1, dl > 0 ? czasUtworu(po) + " / " + czasUtworu(dl) : "", odt.gra());
        }
        odswiezPostep();
    }

    private void odswiezPostep() {
        if (start != null) start.odswiez(StartNowy.POSTEP);
        if (pasek == null || !odt.jest()) return;
        long d = odt.dlugosc(), p = odt.pozycja();
        // radio i transmisje na żywo nie mają długości – wtedy bez paska
        if (postep != null) postep.setVisibility(d > 0 ? View.VISIBLE : View.INVISIBLE);
        pasek.czesc(d > 0 ? p / (float) d : 0);
        if (tarczaMuz != null) tarczaMuz.postep(d > 0 ? p / (float) d : -1, d > 0 ? czasUtworu(p) + " / " + czasUtworu(d) : "");
        tvT1.setText(czasUtworu(p));
        tvT2.setText(d > 0 ? czasUtworu(d) : "");
    }

    static String czasUtworu(long ms) {
        long s = ms / 1000;
        if (s >= 3600) return (s / 3600) + ":" + String.format(Locale.ROOT, "%02d:%02d", s / 60 % 60, s % 60);   // podcasty i audiobooki
        return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60);
    }

    // ================================================================== dane dla nowych wyglądów Startu (StartNowy)
    /** Co gra – jedna paczka dla nowych wyglądów (te same zasady co karta muzyki obecnego Startu). */
    static final class Muz {
        boolean dostep, jest, gra, radio, zastepcza;
        String zrodlo = "", tytul = "", wyk = "", pakiet = "", klucz = "";
        Bitmap okladka;
        long poz, dl;
    }
    private final java.util.Set<String> szukaneOkladki = new java.util.HashSet<>();

    Muz muzyka() {
        Muz s = new Muz();
        if (!odt.dostep() && (Sluchacz.polaczony || Sluchacz.wlaczony(this))) odt.start(() -> h.post(this::odswiezMuzyke));
        s.dostep = odt.dostep();
        s.jest = s.dostep && odt.jest();
        if (!s.jest) return s;
        s.pakiet = odt.pakiet();
        String zr = Odtwarzacz.zrodlo(s.pakiet);
        if (zr == null) zr = nazwaAplikacji(s.pakiet);
        String tyt = odt.tytul(), wyk = odt.wykonawca();
        s.radio = odt.radio();
        if (s.radio && tyt.isEmpty()) { tyt = wyk.isEmpty() ? zr : wyk; if (tyt.equals(wyk)) wyk = ""; }
        s.zrodlo = zr; s.tytul = tyt; s.wyk = wyk; s.gra = odt.gra();
        s.klucz = s.pakiet + "|" + wyk + "|" + tyt;
        Bitmap b = odt.okladka();
        if (b == null && !s.radio) b = Dane.okladkaZPamieci(wyk + "|" + tyt);
        if (b == null && s.radio) { Stacje.Stacja st = RadioEkran.teraz(); b = st != null ? Stacje.okladka(this, st, m) : okladkaRadia(zr); s.zastepcza = true; }
        if (b == null) {
            s.zastepcza = true;
            final String kw = wyk, kt = tyt;
            if (!tyt.isEmpty() && !Dane.okladkiBrak(kw + "|" + kt) && szukaneOkladki.add(kw + "|" + kt))
                new Thread(() -> { Bitmap o = Dane.okladka(kw, kt); h.post(() -> { szukaneOkladki.remove(kw + "|" + kt); if (o != null && kt.equals(odt.tytul())) odswiezMuzyke(); }); }, "okladka").start();
        }
        s.okladka = b;
        s.dl = odt.dlugosc(); s.poz = odt.pozycja();
        return s;
    }

    /** Nadchodzące wpisy z Kalendarza (najbliższy pierwszy); pusta lista = brak, null = jeszcze nie pobrane albo niepodłączone. */
    List<Dane.Wpis> nadchodzace() {
        List<Dane.Wpis> w = wpisy;
        if (w == null) return null;
        long t = System.currentTimeMillis();
        String dzis = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t));
        List<Dane.Wpis> n = new ArrayList<>();
        for (Dane.Wpis x : w) if (x.koniecMs > t && !(x.calyDzien && x.data.compareTo(dzis) < 0)) n.add(x);
        Collections.sort(n, (a, b) -> {
            int c = a.data.compareTo(b.data);
            if (c != 0) return c;
            if (a.calyDzien != b.calyDzien) return a.calyDzien ? 1 : -1;
            return Long.compare(a.startMs, b.startMs);
        });
        return n;
    }

    /** „Dziś 19:30”, „Jutro, cały dzień”, „Teraz, do 20:00”, „Pon 22 gru 9:00”. */
    String kiedy(Dane.Wpis a) {
        long t = System.currentTimeMillis();
        String dzis = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t));
        Calendar jc = Calendar.getInstance(); jc.add(Calendar.DAY_OF_MONTH, 1);
        String jutro = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(jc.getTime());
        if (!a.calyDzien && a.startMs <= t) return "Teraz, do " + a.koniec;
        String d = dzien(a.data, dzis, jutro);
        d = d.isEmpty() ? d : d.charAt(0) + d.substring(1).toLowerCase(PL);
        return a.calyDzien ? d + ", cały dzień" : d + " " + a.start;
    }

    private void odswiezNawigacje() {
        if (start != null) start.odswiez(StartNowy.NAWI);
        if (manewr == null) return;
        if (nawi.prowadzi) {
            manewr.setVisibility(View.VISIBLE);
            if (chipCarPlay != null) chipCarPlay.setVisibility(View.GONE);
            tvManewr.setText(nawi.dyst.isEmpty() ? "–" : nawi.dyst);
            ivManewr.clearColorFilter();
            ivManewr.setImageBitmap(Widoki.strzalka(nawi.ikona, nawi.tekst, 104, m.akcent));
            String t = nawi.tekst + (nawi.znak.isEmpty() ? "" : " · " + nawi.znak);
            tvManewrTekst.setText(t);
            tvManewrTekst.setVisibility(t.isEmpty() ? View.GONE : View.VISIBLE);
            pasyKlas.ustaw(nawi.pasy, nawi.pasyMij);
            StringBuilder e = new StringBuilder();
            if (!nawi.eta.isEmpty()) e.append("Przyjazd ").append(nawi.eta);
            if (!nawi.zostalo.isEmpty()) e.append(e.length() > 0 ? "  ·  " : "").append(nawi.zostalo);
            if (!nawi.czas.isEmpty()) e.append(e.length() > 0 ? "  ·  " : "").append(StartNowy.krotko(nawi.czas));
            if (e.length() > 0) { eta.setVisibility(View.VISIBLE); tvEta.setText(e.toString()); tvPredkosc.setVisibility(View.GONE); }
            else eta.setVisibility(View.GONE);
            odswiezPozycje();
            return;
        }
        String[] n = Sluchacz.nawigacja;
        if (n != null && !(n[0].isEmpty() && n[1].isEmpty())) {
            manewr.setVisibility(View.VISIBLE);
            if (chipCarPlay != null) chipCarPlay.setVisibility(View.GONE);
            tvManewr.setText(n[0]);
            android.graphics.Bitmap ik = Sluchacz.nawigacjaIkona;
            if (ik != null) { ivManewr.clearColorFilter(); ivManewr.setImageBitmap(ik); }
            else { ivManewr.setImageResource(R.drawable.ic_turn); ivManewr.setColorFilter(m.txt); }
            tvManewrTekst.setText(n[1]);
            tvManewrTekst.setVisibility(n[1].isEmpty() ? View.GONE : View.VISIBLE);
            pasyKlas.ustaw(null, false);
            if (!n[2].isEmpty()) { eta.setVisibility(View.VISIBLE); tvEta.setText(StartNowy.krotko(n[2])); tvPredkosc.setVisibility(View.GONE); }
            else { eta.setVisibility(View.GONE); }
        } else {
            manewr.setVisibility(View.GONE);
            eta.setVisibility(View.GONE);
            if (chipCarPlay != null) chipCarPlay.setVisibility(View.VISIBLE);
        }
        odswiezPozycje();
    }

    private void odswiezPozycje() {
        if (start != null) start.odswiez(StartNowy.POZ);
        if (poblize != null && maFix) poblize.odswiez();
        if (komputer != null) komputer.odswiez();
        if (mapa != null && !Double.isNaN(lat) && maFix) { mapa.pozycja(lat, lon, kurs); if (tvGps != null) tvGps.setVisibility(View.GONE); }
        if (tvPredkosc != null) {
            // na postoju GPS „pływa” (0–2 km/h) – prędkość pokazujemy dopiero w ruchu
            boolean pokaz = maFix && predkosc * 3.6f >= 4 && (eta == null || eta.getVisibility() != View.VISIBLE);
            tvPredkosc.setVisibility(pokaz ? View.VISIBLE : View.GONE);
            tvPredkosc.setText(Math.round(predkosc * 3.6f) + " km/h");
        }
    }

    // ================================================================== lokalizacja i pobieranie
    boolean maFix = false;
    private final LocationListener lokalizacja = new LocationListener() {
        @Override public void onLocationChanged(Location l) { nowaPozycja(l); }
        @Override public void onProviderEnabled(String p) { }
        @Override public void onProviderDisabled(String p) { }
        @Override public void onStatusChanged(String p, int s, Bundle b) { }
    };

    private void startLokalizacji() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return;
        try {
            lm = (LocationManager) getSystemService(LOCATION_SERVICE);
            Location ost = null;
            for (String pr : lm.getProviders(true)) {
                Location l = lm.getLastKnownLocation(pr);
                if (l != null && (ost == null || l.getTime() > ost.getTime())) ost = l;
            }
            if (ost != null) nowaPozycja(ost);
            if (lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, lokalizacja);
            if (lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER) && lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER))
                lm.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 0, lokalizacja);
        } catch (Throwable ignored) { }
    }

    private void nowaPozycja(Location l) {
        nawi.pozycja(l);
        lat = l.getLatitude(); lon = l.getLongitude();
        if (Stacje.pozycja(this, lat, lon)) radioZmiana();
        maFix = true;
        predkosc = l.hasSpeed() ? l.getSpeed() : 0;
        if (l.hasBearing() && predkosc > 1.5f) kurs = l.getBearing();
        odswiezPozycje();
        // odległość od miejsca, dla którego jest pogoda – nie od poprzedniej pozycji sprzed sekundy (do 1.17 w trasie miasto się nie zmieniało)
        float[] d = new float[1];
        if (!Double.isNaN(pogLat)) Location.distanceBetween(pogLat, pogLon, lat, lon, d);
        if (pogoda == null || d[0] > 5000) {
            Motyw.prefs(this).edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).apply();
            pogLat = lat; pogLon = lon;
            if (d[0] > 5000) pogodaPobrana = 0;
            pobierzPogode();
            pobierzMiasto();
        }
    }

    private double pogLat = Double.NaN, pogLon = Double.NaN;
    private boolean pobieraMiasto = false;
    private void pobierzMiasto() {
        if (pobieraMiasto || !Geocoder.isPresent()) return;
        pobieraMiasto = true;
        final double la = lat, lo = lon;
        new Thread(() -> {
            try {
                List<Address> a = new Geocoder(this, PL).getFromLocation(la, lo, 1);
                if (a != null && !a.isEmpty()) {
                    String n = a.get(0).getLocality();
                    if (n == null) n = a.get(0).getSubAdminArea();
                    if (n != null) { final String nn = n; h.post(() -> { miasto = nn; Motyw.prefs(this).edit().putString("miasto", nn).apply(); odswiezPogode(); }); }
                }
            } catch (Throwable ignored) { }
            pobieraMiasto = false;
        }, "miasto").start();
    }

    private void pobierzPogode() {
        if (pobieraPogode || Double.isNaN(lat)) return;
        pobieraPogode = true;
        final double la = lat, lo = lon;
        new Thread(() -> {
            try {
                Dane.Pogoda p = Dane.pogoda(la, lo);
                h.post(() -> {
                    boolean bylaNoc = m != null && m.ciemny;
                    pogoda = p; pogodaPobrana = System.currentTimeMillis();
                    if (m != null && m.tryb.equals("auto") && p.noc(System.currentTimeMillis()) != bylaNoc) zbuduj(); else odswiezPogode();
                });
            } catch (Throwable ignored) { h.post(() -> pogodaPobrana = System.currentTimeMillis() - 13 * 60_000L); }
            pobieraPogode = false;
        }, "pogoda").start();
    }

    /** Ograniczenie z prowadzenia („50”), 0 = brak. */
    int limitNawi() { try { String d = nawi.lim.replaceAll("\\D", ""); return d.isEmpty() ? 0 : Integer.parseInt(d); } catch (Throwable e) { return 0; } }

    String adresKalendarza() { return Motyw.prefs(this).getString("kalendarz", ""); }

    /** Plan na dziś i 2 kolejne dni dla Serwera X5 (cel trasy w kilometrówce): [{d, items:[{t, l, s, e, ad}]}]. */
    static String agendaDlaSerwera(List<Dane.Wpis> w) {
        try {
            java.util.TreeMap<String, org.json.JSONArray> dni = new java.util.TreeMap<>();
            long t = System.currentTimeMillis();
            String od = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t - 86400_000L));
            String doo = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new Date(t + 3 * 86400_000L));
            for (Dane.Wpis x : w) {
                if (x.zadanie || x.data.compareTo(od) < 0 || x.data.compareTo(doo) > 0) continue;
                org.json.JSONArray a = dni.get(x.data);
                if (a == null) dni.put(x.data, a = new org.json.JSONArray());
                a.put(new org.json.JSONObject().put("t", x.tytul).put("l", x.miejsce).put("s", x.start).put("e", x.koniec).put("ad", x.calyDzien ? 1 : 0));
            }
            org.json.JSONArray r = new org.json.JSONArray();
            for (java.util.Map.Entry<String, org.json.JSONArray> e : dni.entrySet()) r.put(new org.json.JSONObject().put("d", e.getKey()).put("items", e.getValue()));
            return r.toString();
        } catch (Throwable e) { return null; }
    }

    /** Połączenie z dowolnego miejsca (SMS, wpis w Kalendarzu) – przez iPhone'a (HFP), jak na ekranie Telefon. */
    void zadzwon(String nr, String nazwa) {
        if (nr == null || nr.isEmpty()) return;
        if (checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] { Manifest.permission.CALL_PHONE }, 5);
            toast("Zezwól X5 System na dzwonienie i stuknij jeszcze raz");
            return;
        }
        Telefon.polaczZ(this, nr);
    }

    /** Plan z kopii w radiu (po starcie bez internetu). */
    private void kalendarzZKopii() {
        if (wpisy != null || adresKalendarza().isEmpty()) return;
        try {
            java.io.File f = new java.io.File(getFilesDir(), "kalendarz.json");
            if (!f.exists()) return;
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            try (java.io.FileInputStream in = new java.io.FileInputStream(f)) { byte[] b = new byte[8192]; for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n); }
            wpisy = Dane.kalendarzZTekstu(o.toString("UTF-8"));
            Kilometrowka.plan = wpisy;
        } catch (Throwable ignored) { }
    }

    private void pobierzKalendarz() {
        kalendarzZKopii();
        String a = adresKalendarza();
        if (a.isEmpty() || pobieraKalendarz) { odswiezKalendarz(); return; }
        pobieraKalendarz = true;
        new Thread(() -> {
            try {
                String tekst = Dane.tekst(a);
                List<Dane.Wpis> w = Dane.kalendarzZTekstu(tekst);
                // kopia w radiu: plan na Starcie i cel w kilometrówce działają też bez internetu (od 1.11)
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(new java.io.File(getFilesDir(), "kalendarz.json"))) { o.write(tekst.getBytes("UTF-8")); }
                catch (Throwable ignored) { }
                Kilometrowka.plan = w;
                h.post(() -> { wpisy = w; bladKalendarza = null; kalendarzPobrany = System.currentTimeMillis(); odswiezKalendarz(); Jazda.agenda = agendaDlaSerwera(w); });
            } catch (Throwable t) {
                final String b = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                h.post(() -> { bladKalendarza = b; kalendarzPobrany = System.currentTimeMillis() - 4 * 60_000L; odswiezKalendarz(); });
            }
            pobieraKalendarz = false;
        }, "kalendarz").start();
    }

    // ================================================================== przyciski kierownicy
    private long ostDown = -1; private int ostKod = -1; private boolean ostWynik = false;

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (obsluzKlawisz(e, false)) return true;
        return super.dispatchKeyEvent(e);
    }

    /**
     * Wspólna obsługa: z usługi dostępności (zanim zobaczy klawisz radio) i z okna (gdy usługa wyłączona).
     * Ten sam klawisz może przyjść obiema drogami – liczy się raz.
     */
    boolean obsluzKlawisz(KeyEvent e, boolean zUslugi) {
        RadioFm.klawisz = System.currentTimeMillis();
        int k = e.getKeyCode();
        if (e.getDownTime() == ostDown && k == ostKod) {
            if (e.getAction() == KeyEvent.ACTION_UP) ostDown = -1;
            return ostWynik;
        }
        boolean wynik;
        if (kierownica != null && kierownica.chceKlawisze()) wynik = kierownica.klawisz(e, zUslugi);
        else if (rozmowa()) wynik = false;     // dzwoni albo trwa rozmowa – przyciski (np. ▲ = odbierz) zostają dla radia
        else {
            SharedPreferences p = Motyw.prefs(this);
            int gora = p.getInt("klaw_gora", KOD_GORA), dol = p.getInt("klaw_dol", KOD_DOL), glos = p.getInt("klaw_glos", KOD_GLOS);
            wynik = k == gora || k == dol || k == glos;
            if (wynik && e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == gora) odt.nastepny();
                else if (k == dol) odt.poprzedni();
                else h.post(this::otworzNawigacje);
            }
        }
        if (zUslugi) { ostDown = e.getDownTime(); ostKod = k; ostWynik = wynik; }
        return wynik;
    }

    boolean rozmowa() {
        try {
            int tryb = ((android.media.AudioManager) getSystemService(AUDIO_SERVICE)).getMode();
            return tryb == android.media.AudioManager.MODE_RINGTONE || tryb == android.media.AudioManager.MODE_IN_CALL
                    || tryb == android.media.AudioManager.MODE_IN_COMMUNICATION;
        } catch (Throwable t) { return false; }
    }

    // ================================================================== CarPlay i powrót
    boolean carPlayWariant(int i) { return skladnik(CARPLAY[i][0], CARPLAY[i][1]); }

    void carPlay() {
        int w = Motyw.prefs(this).getInt("carplay", 0);
        if (w < 0 || w > 1) w = 0;
        if (carPlayWariant(w) || carPlayWariant(1 - w) || uruchomCicho("com.imotor.phoneconnect") || uruchomCicho("com.carletter.car")) return;
        toast("Nie udało się otworzyć CarPlay");
    }

    // ================================================================== nawigacja
    String osmand() { return zainstalowana("net.osmand.plus") ? "net.osmand.plus" : zainstalowana("net.osmand") ? "net.osmand" : ""; }

    /** Aplikacja nawigacji: wybrana w Ustawieniach (jeśli jest), inaczej pierwsza zainstalowana: OsmAnd, HERE WeGo, Mapy Google. */
    String nawiPakiet() {
        String p = Motyw.prefs(this).getString("nawi", "");
        if (!p.isEmpty() && zainstalowana(p)) return p;
        for (String q : NAWI_KOLEJNOSC) if (zainstalowana(q)) return q;
        return "";
    }

    static final String NAWI_WLASNA = "x5";
    /** Moja nawigacja (strona w X5 System) – domyślnie od 1.4; OsmAnd / HERE / Google do wyboru w Ustawieniach. */
    boolean nawiWlasna() { String p = Motyw.prefs(this).getString("nawi", NAWI_WLASNA); return p.isEmpty() || p.equals(NAWI_WLASNA); }

    /** Zmiana stanu prowadzenia w mojej nawigacji: kafelek na Starcie, usługa „nawigacja prowadzi”, powiadomienie. */
    private void nawiZmiana() {
        Fotoradary.prowadzenie = nawi.prowadzi;
        if (nawi.prowadzi != usluga) {
            usluga = nawi.prowadzi;
            if (usluga) { NawiUsluga.start(this, nawi.krotko()); dopiszDiag("NAWIGACJA: prowadzi – " + nawi.krotko()); if (karta != null) karta.zamknij(); }
            else { NawiUsluga.stop(this); dopiszDiag("NAWIGACJA: koniec prowadzenia"); if (!naWierzchu && lm != null) try { lm.removeUpdates(lokalizacja); } catch (Throwable ignored) { } }
        } else if (usluga) NawiUsluga.odswiez(this, nawi.krotko());
        odswiezNawigacje();
        if (mapa != null) mapa.invalidate();
    }

    /** Przycisk „X5” w nawigacji (i Wstecz): powrót na Start albo do testu, z którego ją otwarto. */
    void wrocZNawigacji() {
        String dokad = poNawigacji;
        poNawigacji = "start";
        pokaz("start");
    }

    void otworzNawigacje() {
        if (nawiWlasna()) {
            if (biezacy.equals("nawigacja")) return;
            poNawigacji = "start";
            pokaz("nawigacja");
            return;
        }
        String p = nawiPakiet();
        if (p.isEmpty()) { toast("Brak aplikacji do nawigacji – zainstaluj OsmAnd"); sekcja = "mapa"; pokaz("ustawienia"); return; }
        uruchom(p, nazwaAplikacji(p));
    }

    /** „Do domu”: nawigacja od razu prowadzi do miejsca zapisanego w Ustawieniach → Mapa → Dom. */
    void doDomu() {
        SharedPreferences pr = Motyw.prefs(this);
        if (nawiWlasna()) {
            // dom z „Moje adresy” w nawigacji, a gdy go tam nie ma – dom ustawiony w X5 System
            double la = pr.contains("dom_lat") ? Double.longBitsToDouble(pr.getLong("dom_lat", 0)) : Double.NaN;
            double lo = pr.contains("dom_lon") ? Double.longBitsToDouble(pr.getLong("dom_lon", 0)) : Double.NaN;
            otworzNawigacje();
            if (nawi.prowadzi) return;
            nawi.doDomu(la, lo, w -> {
                dopiszDiag("DO DOMU (moja nawigacja): " + w);
                switch (w) {
                    case "ok": case "prowadzi": break;
                    case "brak-domu": toast("Zapisz dom: w nawigacji wpisz adres domu i w „Opcje trasy” stuknij „Dom”"); break;
                    case "brak-gps": toast("Czekam na sygnał GPS – stuknij „Do domu” za chwilę"); break;
                    case "brak-trasy": toast("Nie udało się wyznaczyć trasy do domu – sprawdź internet"); break;
                    default: toast("Nawigacja nie przyjęła celu (" + w + ")");
                }
            });
            return;
        }
        if (!pr.contains("dom_lat")) { toast("Najpierw ustaw dom: Ustawienia → Mapa → Dom"); sekcja = "mapa"; pokaz("ustawienia"); return; }
        double la = Double.longBitsToDouble(pr.getLong("dom_lat", 0)), lo = Double.longBitsToDouble(pr.getLong("dom_lon", 0));
        String p = nawiPakiet();
        if (p.isEmpty()) { otworzNawigacje(); return; }
        String u;
        if (p.startsWith("net.osmand")) u = "osmand.api://navigate?dest_lat=" + la + "&dest_lon=" + lo + "&dest_name=Dom&profile=car&force=true";
        else if (p.equals(P_GMAPS)) u = "google.navigation:q=" + la + "," + lo + "&mode=d";
        else u = "geo:" + la + "," + lo + "?q=" + la + "," + lo + "(Dom)";
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(u)).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            zewnetrzna = true;
            dopiszDiag("DO DOMU: " + p + " ← " + u.replaceAll("[0-9]+\\.[0-9]+", "…"));
        } catch (Throwable t) { toast("Nawigacja nie przyjęła celu – otwieram ją"); otworzNawigacje(); }
    }

    void sklep(String pkg) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable t) {
            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (Throwable t2) { toast("Nie udało się otworzyć Sklepu Play"); }
        }
    }

    /** Ustawienia → Mapa: mapa Polski w radiu, która nawigacja, dom, głos nawigacji a muzyka. */
    private void panelMapa(LinearLayout p) {
        tytulSekcji(p, "Mapa Polski w radiu", "mapa na Starcie i fotoradary działają bez zasięgu");
        LinearLayout mr = Ui.poziom(this, 14);
        mr.setGravity(Gravity.CENTER_VERTICAL);
        tvMapa = Ui.tekst(this, "", 18, m.txt, Ui.J400);
        tvMapa.setSingleLine(false); tvMapa.setMaxLines(3);
        mr.addView(tvMapa, Ui.lpW(0, Ui.WRAP, 1));
        mapaGuziki = Ui.poziom(this, 12);
        mr.addView(mapaGuziki, Ui.lp(Ui.WRAP, 56));
        p.addView(mr, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 4));
        PobieranieMapy.pobierzOpis(() -> h.post(this::odswiezMape));
        odswiezMape();
        h.postDelayed(tikMapy, 1000);
        uwaga(p, "Razem z mapą X5 System pobiera najnowsze fotoradary i miejsca. Nowa wersja mapy pojawia się tu sama – wtedy „Aktualizuj”.");
        wiersz(p, "Miejsca: stacje, parkingi, apteki…", Punkty.pobiera ? "pobieram… " + Punkty.postep + " z " + Slowa.kategorie(this).size()
                : Punkty.opis(this) + (Punkty.blad != null ? " – ostatnio błąd: " + Punkty.blad : ""), Punkty.sa(this) ? OK : UWAGA, Punkty.sa(this) ? "Sprawdź nowsze" : "Pobierz",
                () -> { Punkty.pobierzWTle(this, true, () -> { if (biezacy.equals("ustawienia")) zbuduj(); }); toast("Pobieram miejsca z całej Polski…"); h.postDelayed(this::zbuduj, 500); });

        tytulSekcji(p, "Nawigacja", "otwiera się po stuknięciu mapy na Starcie i przyciskiem głosowym");
        boolean wlasna = nawiWlasna();
        String wybrana = wlasna ? NAWI_WLASNA : nawiPakiet();
        LinearLayout r = Ui.poziom(this, 10);
        String os = osmand();
        String[][] apki = { { NAWI_WLASNA, "Moja nawigacja" }, { os.isEmpty() ? "net.osmand" : os, "OsmAnd" }, { P_HERE, "HERE WeGo" }, { P_GMAPS, "Mapy Google" } };
        for (String[] a : apki) {
            boolean jest = a[0].equals(NAWI_WLASNA) || zainstalowana(a[0]), akt = a[0].equals(wybrana);
            TextView c = Ui.auto(Ui.tekst(this, (akt ? "✓ " : "") + a[1] + (jest ? "" : " ↓"), 18, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400), 13);
            c.setGravity(Gravity.CENTER); c.setPadding(10, 0, 10, 0);
            c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 26, m.akcent, 2) : Ui.pelne(0, 26, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
            c.setOnClickListener(v -> {
                if (!jest) { sklep(a[0]); return; }
                Motyw.prefs(this).edit().putString("nawi", a[0]).apply();
                if (a[0].equals(NAWI_WLASNA)) nawi.utworz();
                zbuduj();
            });
            r.addView(c, Ui.lpW(0, 54, 1));
        }
        p.addView(r, Ui.lp(Ui.MATCH, 54));
        if (wlasna) {
            String st = nawi.web == null ? "jeszcze nie otwarta" : nawi.gotowa ? (nawi.prowadzi ? "prowadzi – " + nawi.krotko() : "gotowa") : "wczytuje się…";
            wiersz(p, "Moja nawigacja (lewym90.github.io/nawigacja)", "teraz: " + st, INFO, "Wczytaj od nowa",
                    () -> { nawi.odswiez(); toast("Wczytuję najnowszą wersję nawigacji"); });
        } else uwaga(p, "Na Starcie w kafelku mapy widać wtedy następny manewr, odległość i czas dojazdu. Najwięcej podaje OsmAnd "
                + "(strzałkę, ulicę, czas) – działa bez internetu, mapy województw pobierasz w nim raz.");

        SharedPreferences pr = Motyw.prefs(this);
        boolean dom = pr.contains("dom_lat");
        tytulSekcji(p, "Dom", "dla przycisku „Do domu” na dole ekranu");
        if (dom) wiersz(p, pr.getString("dom_adres", "zapisany"), "„Do domu” prowadzi tutaj", OK, "Usuń",
                () -> { Motyw.prefs(this).edit().remove("dom_lat").remove("dom_lon").remove("dom_adres").apply(); zbuduj(); });
        wiersz(p, dom ? "Zmień dom" : "Dom nie ustawiony", "stań autem pod domem i stuknij „Ustaw tutaj”", dom ? INFO : UWAGA, "Ustaw tutaj", this::ustawDom);

        if (wlasna) {
            tytulSekcji(p, "Głos nawigacji a muzyka", "co robi radio albo muzyka z iPhone'a, gdy nawigacja mówi");
            LinearLayout gm = Ui.poziom(this, 10);
            gm.setGravity(Gravity.CENTER_VERTICAL);
            String tr = nawi.glos.tryb();
            String[][] tryby = { { Glos.SCISZAJ, "Ściszaj muzykę" }, { Glos.PAUZA, "Zatrzymaj i wznów" }, { Glos.MIESZAJ, "Mów na muzykę" } };
            for (String[] t : tryby) {
                boolean akt = t[0].equals(tr);
                TextView c = Ui.auto(Ui.tekst(this, (akt ? "✓ " : "") + t[1], 18, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400), 13);
                c.setGravity(Gravity.CENTER); c.setPadding(10, 0, 10, 0);
                c.setBackground(akt ? Ui.pelne(m.akcentA(0x2E), 26, m.akcent, 2) : Ui.pelne(0, 26, m.ciemny ? 0x33FFFFFF : 0x2E000000, 1));
                c.setOnClickListener(v -> { nawi.glos.ustawTryb(t[0]); zbuduj(); });
                gm.addView(c, Ui.lpW(0, 54, 1));
            }
            p.addView(gm, Ui.lp(Ui.MATCH, 54));
            wiersz(p, "Posłuchaj", "włącz radio albo muzykę – po komunikacie ma grać dalej", INFO, "Posłuchaj",
                    () -> { nawi.probka(); toast("Włącz radio albo muzykę – po komunikacie ma grać dalej"); });
            if (!Sluchacz.wlaczony(this)) uwaga(p, "Włącz dostęp do powiadomień (Ustawienia → System) – bez tego po komunikacie nie da się pewnie włączyć muzyki z powrotem.");
        }
    }

    private final Runnable tikMapy = new Runnable() {
        @Override public void run() {
            if (tvMapa == null || !biezacy.equals("ustawienia")) return;
            odswiezMape();
            h.postDelayed(this, 1000);
        }
    };

    /** Stan mapy Polski w Ustawieniach: pobieranie z postępem, zainstalowana (z wersją), nowa wersja albo brak. */
    private void odswiezMape() {
        if (tvMapa == null) return;
        long[] st = PobieranieMapy.stan(this);
        boolean jest = MapaOffline.jest(this);
        org.json.JSONObject o = PobieranieMapy.opis;
        String mam = Motyw.prefs(this).getString("mapa_wersja", "");
        String nowa = o == null ? "" : o.optString("wersja");
        String tekst, klucz;
        java.util.List<Object[]> guziki = new java.util.ArrayList<>();
        int s = (int) st[0];
        if (s == android.app.DownloadManager.STATUS_RUNNING || s == android.app.DownloadManager.STATUS_PENDING || s == android.app.DownloadManager.STATUS_PAUSED) {
            int pr = st[2] > 0 ? (int) (st[1] * 100 / st[2]) : 0;
            tekst = "Pobieram mapę: " + pr + "%  (" + PobieranieMapy.mb(st[1]) + " z " + PobieranieMapy.mb(st[2]) + ")"
                    + (s == android.app.DownloadManager.STATUS_PAUSED ? " – czekam na internet" : s == android.app.DownloadManager.STATUS_PENDING ? " – zaczynam" : "");
            klucz = "pob";
            guziki.add(new Object[] { R.drawable.ic_x, "Przerwij", (Runnable) () -> { PobieranieMapy.anuluj(this); odswiezMape(); } });
        } else if (jest) {
            tekst = "✓  W radiu: " + PobieranieMapy.mb(MapaOffline.plik(this).length()) + (mam.isEmpty() ? "" : ", z " + mam)
                    + (!nowa.isEmpty() && !nowa.equals(mam) ? "  ·  jest nowsza z " + nowa : "");
            klucz = "jest" + nowa + mam;
            if (!nowa.isEmpty() && !nowa.equals(mam)) guziki.add(new Object[] { R.drawable.ic_offline, "Aktualizuj", (Runnable) this::pobierzMape });
            guziki.add(new Object[] { R.drawable.ic_x, "Usuń", (Runnable) () -> { PobieranieMapy.usun(this); zbuduj(); } });
        } else if (o != null) {
            tekst = (s == android.app.DownloadManager.STATUS_FAILED ? "Pobieranie się nie udało – spróbuj jeszcze raz. " : "")
                    + "Mapa Polski: " + PobieranieMapy.mb(o.optLong("rozmiar")) + ", z " + nowa + ". Pobierz raz, najlepiej przez Wi-Fi.";
            klucz = "moge" + s;
            guziki.add(new Object[] { R.drawable.ic_offline, "Pobierz", (Runnable) this::pobierzMape });
        } else {
            tekst = PobieranieMapy.opisPobrany == 0 ? "Sprawdzam, czy mapa jest na GitHubie…" : "Mapy jeszcze nie ma na GitHubie albo radio nie ma internetu.";
            klucz = "brak" + PobieranieMapy.opisPobrany;
            if (PobieranieMapy.opisPobrany != 0) guziki.add(new Object[] { R.drawable.ic_web, "Sprawdź", (Runnable) () -> {
                PobieranieMapy.opisPobrany = 0; PobieranieMapy.opis = null; odswiezMape(); PobieranieMapy.pobierzOpis(() -> h.post(this::odswiezMape)); } });
        }
        tvMapa.setText(tekst);
        tvMapa.setTextColor(jest && (nowa.isEmpty() || nowa.equals(mam)) ? kolorOk() : m.txt);
        if (klucz.equals(mapaStan)) return;
        mapaStan = klucz;
        mapaGuziki.removeAllViews();
        for (Object[] g : guziki) {
            Runnable r = (Runnable) g[2];
            mapaGuziki.addView(przyciskTekstowy((Integer) g[0], (String) g[1], v -> r.run()), Ui.lp(Ui.WRAP, 58));
        }
    }

    private void pobierzMape() {
        if (PobieranieMapy.start(this)) toast("Pobieram mapę Polski – postęp widać tutaj i w powiadomieniu");
        else toast("Nie udało się zacząć pobierania");
        mapaStan = "";
        odswiezMape();
    }

    private void ustawDom() {
        if (!maFix || Double.isNaN(lat)) { toast("Brak sygnału GPS – spróbuj za chwilę"); return; }
        final double la = lat, lo = lon;
        Motyw.prefs(this).edit().putLong("dom_lat", Double.doubleToLongBits(la)).putLong("dom_lon", Double.doubleToLongBits(lo))
                .putString("dom_adres", "zapisany w miejscu, gdzie stało auto").apply();
        toast("Dom zapisany");
        zbuduj();
        new Thread(() -> {
            try {
                List<Address> a = new Geocoder(this, PL).getFromLocation(la, lo, 1);
                if (a != null && !a.isEmpty()) {
                    Address x = a.get(0);
                    String ul = x.getThoroughfare() == null ? "" : x.getThoroughfare() + (x.getSubThoroughfare() == null ? "" : " " + x.getSubThoroughfare());
                    String ms = x.getLocality() == null ? "" : x.getLocality();
                    String adres = (ul + (ul.isEmpty() || ms.isEmpty() ? "" : ", ") + ms).trim();
                    if (!adres.isEmpty()) h.post(() -> { Motyw.prefs(this).edit().putString("dom_adres", adres).apply(); if (biezacy.equals("ustawienia")) zbuduj(); });
                }
            } catch (Throwable ignored) { }
        }, "dom").start();
    }

    /**
     * Okrągły przycisk „X5” nad nawigacją i innymi aplikacjami otwartymi z X5 System – stuknięcie wraca na Start.
     * Można go przeciągnąć w inne miejsce (zapamiętuje). Wymaga zgody „Wyświetlanie nad innymi aplikacjami”.
     */
    private void pokazPowrot() {
        if (powrot != null || !Settings.canDrawOverlays(this)) return;
        try {
            Context ac = getApplicationContext();
            android.view.WindowManager wm = (android.view.WindowManager) ac.getSystemService(WINDOW_SERVICE);
            boolean spr = Sprawdzian.czesc >= 0;      // z testu: szeroki przycisk z napisem, żeby było jasne, dokąd wraca
            int rozm = 84, szer = spr ? 250 : 84;
            TextView b = Ui.tekst(ac, spr ? "Wróć do testu" : "X5", 26, m.ciemny ? 0xFF111111 : 0xFFFFFFFF, Ui.J600);
            b.setGravity(Gravity.CENTER);
            GradientDrawable g = new GradientDrawable();
            g.setCornerRadius(rozm / 2f); g.setColor(m.akcent); g.setStroke(3, 0xCCFFFFFF);
            b.setBackground(g);
            b.setElevation(8);
            android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
            SharedPreferences pr = Motyw.prefs(this);
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(szer, rozm,
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START;
            lp.x = Math.min(pr.getInt("powrot_x", dm.widthPixels - rozm - 16), dm.widthPixels - szer - (spr ? 16 : 0));
            lp.y = Math.min(pr.getInt("powrot_y", dm.heightPixels / 2 - rozm / 2), dm.heightPixels - rozm);
            final float[] start = new float[4];
            final boolean[] ciagnie = { false };
            b.setOnTouchListener((v, e) -> {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        start[0] = e.getRawX(); start[1] = e.getRawY(); start[2] = lp.x; start[3] = lp.y; ciagnie[0] = false; return true;
                    case android.view.MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - start[0], dy = e.getRawY() - start[1];
                        if (Math.abs(dx) + Math.abs(dy) > 14) ciagnie[0] = true;
                        if (ciagnie[0]) { lp.x = (int) (start[2] + dx); lp.y = (int) (start[3] + dy); try { wm.updateViewLayout(v, lp); } catch (Throwable ignored) { } }
                        return true;
                    case android.view.MotionEvent.ACTION_UP:
                        if (ciagnie[0]) Motyw.prefs(this).edit().putInt("powrot_x", lp.x).putInt("powrot_y", lp.y).apply();
                        else { if (!biezacy.equals("sprawdzian")) pokaz("start"); wrocNaWierzch(); }
                        return true;
                }
                return false;
            });
            wm.addView(b, lp);
            powrot = b;
        } catch (Throwable t) { powrot = null; }
    }

    private void ukryjPowrot() {
        if (powrot == null) return;
        try { ((android.view.WindowManager) getApplicationContext().getSystemService(WINDOW_SERVICE)).removeView(powrot); } catch (Throwable ignored) { }
        powrot = null;
    }

    /** Przywraca X5 System na ekran (np. po przełączeniu źródła w aplikacji producenta). */
    void wrocNaWierzch() {
        try { startActivity(new Intent(this, Glowna.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); }
        catch (Throwable t) { dopiszDiag("POWRÓT: błąd " + t); }
    }

    boolean naWierzchu() { return naWierzchu; }

    // ================================================================== diagnostyka
    private void zmianaSieci() {
        StatusIkony.zapiszZmiane(this);
        if (status != null) status.odswiez();
    }

    void dopiszDiag(String s) {
        String l = Diagnostyka.czas().substring(0, 8) + "  " + s + "\n";
        h.post(() -> {
            diagLog.append(l);
            if (diagLog.length() > 200_000) diagLog.delete(0, 50_000);
            if (tvLog != null) { tvLog.append(l); if (logScroll != null) logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN)); }
        });
    }

    /** Testy automatyczne (około minuty) – w osobnym wątku; po zakończeniu woła gotowe na głównym wątku. */
    void testyAutomatyczne(Runnable gotowe) {
        new Thread(() -> {
            String r;
            try {
                String dod;
                try { dod = DiagDodatki.statyczne(getApplicationContext(), this::dopiszDiag); } catch (Throwable t2) { dod = "BŁĄD testów dodatkowych: " + android.util.Log.getStackTraceString(t2); }
                try { Mozliwosci.sprawdz(getApplicationContext(), this::dopiszDiag); dod += Mozliwosci.tekstAuto; } catch (Throwable t3) { dod += "\nBŁĄD sprawdzenia możliwości: " + t3; }
                r = Diagnostyka.testy(getApplicationContext(), this::dopiszDiag);
                int i = r.indexOf("\n=== RAPORT PODSTAWOWY");
                r = i > 0 ? r.substring(0, i) + dod + r.substring(i) : r + dod;
            }
            catch (Throwable t) { r = "BŁĄD: " + android.util.Log.getStackTraceString(t); }
            raportDiag = r;
            dopiszDiag("✓ Testy automatyczne gotowe (" + (r.length() / 1024) + " KB)");
            h.post(gotowe);
        }, "testy").start();
    }

    void startNasluchu() {
        zakonczNasluch();
        nasluch = Diagnostyka.nasluch(this, this::dopiszDiag);
        nasluchZywy = DiagDodatki.nasluchNaZywo(getApplicationContext(), this::dopiszDiag);
        nasluchDo = System.currentTimeMillis() + 30 * 60_000L;
    }

    void zakonczNasluch() {
        if (nasluch != null) { try { unregisterReceiver(nasluch); } catch (Throwable ignored) { } nasluch = null; }
        if (nasluchZywy != null) { nasluchZywy.run(); nasluchZywy = null; }
        if (nasluchDo > 0) {
            nasluchDo = 0;
            StringBuilder s = new StringBuilder("=== POWIADOMIENIA Z CZASU TESTU ===\n");
            synchronized (Sluchacz.DZIENNIK) { for (String x : Sluchacz.DZIENNIK) s.append("   ").append(x).append('\n'); }
            dopiszDiag(s.toString());
        }
    }

    /** Składa raport (testy + odpowiedzi + dziennik) i udostępnia go na stronie w radiu. */
    void zlozRaport(String odpowiedzi) {
        String muz = "\n=== MUZYKA TERAZ ===\npokazuję: " + odt.pakiet() + ", tytuł: " + (odt.tytul().isEmpty() ? "-" : "jest") + ", okładka: " + (odt.okladka() != null) + ", gra: " + odt.gra() + "\n" + odt.opisWszystkich();
        String poz = "GPS: " + (maFix ? "jest" : "brak") + ", kurs " + Math.round(kurs) + "°, prędkość " + Math.round(predkosc * 3.6f) + " km/h\n";
        String naw = "Nawigacja: wybrana " + (nawiWlasna() ? "moja nawigacja (strona)" : nawiPakiet()) + ", dom " + (Motyw.prefs(this).contains("dom_lat") ? "ustawiony" : "brak")
                + ", ostatnie powiadomienie: " + (Sluchacz.nawigacjaSurowe.isEmpty() ? "brak" : Sluchacz.nawigacjaSurowe) + "\n";
        String zgody = naw + "Zgody: dostępność=" + Klawisze.dziala + ", powiadomienia=" + Sluchacz.polaczony + ", nakładka=" + Settings.canDrawOverlays(this)
                + ", serwer=" + (Serwer.blad == null ? "ok" : Serwer.blad) + ", wersja " + BuildConfig.VERSION_NAME + "\n";
        serwer.nagrania = "";
        serwer.raport = "X5 SYSTEM " + BuildConfig.VERSION_NAME + " – RAPORT\n" + zgody + "\n=== ODPOWIEDZI ===\n" + odpowiedzi
                + "\n" + raportDiag + muz + poz + nawi.opis() + "\n=== DZIENNIK TESTU ===\n" + diagLog + "\n" + stanUslug();
        if (SerwerX5.polaczony(this)) wyslijRaport();
    }

    /** Kod raportu z serwera (do pokazania na końcu testu); null = nie wysłany. */
    volatile String raportKod = null;

    private String stanUslug() {
        return "=== USŁUGI 1.10 ===\nSerwer X5: " + (SerwerX5.polaczony(this) ? "połączony" : "nie") + ", punkty wysłane: " + Jazda.wyslanePunkty
                + ", błąd: " + (Jazda.ostatniBlad.isEmpty() ? "-" : Jazda.ostatniBlad) + ", licznik GPS: " + String.format(Locale.ROOT, "%.1f km", Jazda.kmLicznik)
                + "\nSMS: zgoda " + (checkSelfPermission(Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED) + ", odebrane " + Jazda.smsOdebrane
                + ", MAP w radiu: " + DiagDodatki.mapKlient(this)
                + "\n" + Fotoradary.opis() + "\nAktualizacja: " + (Aktualizacja.nowa == null ? "brak nowszej" : Aktualizacja.nowa) + "\n";
    }

    /** Raport na Serwer X5 (z testu albo bieżący: dziennik i stan usług). */
    void wyslijRaport() {
        String r = serwer.raport.isEmpty() ? "X5 SYSTEM " + BuildConfig.VERSION_NAME + " – RAPORT BIEŻĄCY\n" + Raport.podsumowanie(this) + "\n\n" + nawi.opis()
                + "\n" + odt.opisWszystkich() + "\n" + stanUslug() + "\n=== DZIENNIK ===\n" + diagLog : serwer.raport;
        dopiszDiag("RAPORT: wysyłam na serwer (" + (r.length() / 1024) + " KB)…");
        SerwerX5.raport(this, r, (ok, kod) -> {
            raportKod = ok ? kod : null;
            dopiszDiag(ok ? "RAPORT na serwerze: " + kod + " – napisz Claude „raport X5 " + kod + "”" : "RAPORT: nie wysłany – " + kod);
            if (biezacy.equals("sprawdzian")) zbuduj();
        });
    }

    private volatile boolean zwiadTrwa = false;
    void zwiad() {
        if (zwiadTrwa) { toast("Zwiad już trwa"); return; }
        zwiadTrwa = true;
        dopiszDiag("ZWIAD: zbieram aplikacje producenta i wysyłam na serwer (to potrwa kilka minut, internet z hotspotu)…");
        new Thread(() -> {
            String w;
            try { w = Zwiad.wyslij(getApplicationContext(), s2 -> h.post(() -> dopiszDiag("   " + s2))); }
            catch (Throwable t) { w = "ZWIAD: błąd – " + SerwerX5.opis(t); }
            final String ww = w;
            h.post(() -> { zwiadTrwa = false; dopiszDiag(ww); });
        }, "x5-zwiad").start();
    }

    void pokazQrRaportu() {
        if (ivQr == null) return;
        String ip = Serwer.adres();
        if (ip == null) { dopiszDiag("Radio nie ma sieci Wi-Fi – połącz z hotspotem iPhone'a."); return; }
        ivQr.setImageBitmap(kodQR("http://" + ip + ":" + Serwer.PORT + "/", 240));
        ivQr.setVisibility(View.VISIBLE);
    }

    // ================================================================== pomocnicze
    Bitmap obraz(String plik) {
        synchronized (OBRAZY) {
            Bitmap b = OBRAZY.get(plik);
            if (b != null) return b;
            try (java.io.InputStream in = getAssets().open(plik)) { b = BitmapFactory.decodeStream(in); } catch (Throwable t) { return null; }
            if (OBRAZY.size() > 12) OBRAZY.clear();
            OBRAZY.put(plik, b);
            return b;
        }
    }

    Bitmap kodQR(String t, int rozm) {
        try {
            BitMatrix mx = new QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, rozm, rozm);
            Bitmap b = Bitmap.createBitmap(rozm, rozm, Bitmap.Config.RGB_565);
            for (int x = 0; x < rozm; x++) for (int y = 0; y < rozm; y++) b.setPixel(x, y, mx.get(x, y) ? Color.BLACK : Color.WHITE);
            return b;
        } catch (Throwable e) { return null; }
    }

    boolean zainstalowana(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Throwable t) { return false; }
    }

    String nazwaAplikacji(String pkg) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Throwable t) { return pkg; }
    }

    boolean uruchomCicho(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            zewnetrzna = true;
            return true;
        } catch (Throwable t) { return false; }
    }

    void uruchom(String pkg, String nazwa) { if (!uruchomCicho(pkg)) toast("Brak aplikacji: " + nazwa); }

    boolean skladnik(String pkg, String klasa) {
        try { startActivity(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(pkg, klasa)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); zewnetrzna = true; return true; }
        catch (Throwable t) { return false; }
    }

    void korektor() {
        try { startActivity(new Intent("com.imotor.settings.SOUND_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (ActivityNotFoundException | SecurityException ignored) { }
        uruchom("com.imotor.soundequalizer", "Korektor");
    }

    private void ekranFabryczny() {
        // po nazwie (nie przez domek – ten prowadzi do X5, gdy X5 jest ekranem głównym); X5 nie wraca nad niego sam
        if (!EkranGlowny.otworzEkranRadia(this)) toast("Nie znalazłem ekranu fabrycznego");
    }

    void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
