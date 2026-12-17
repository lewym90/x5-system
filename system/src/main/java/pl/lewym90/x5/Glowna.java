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

    private static final Locale PL = new Locale("pl", "PL");
    private static final int W = 1280, H = 720;
    private static final int KOD_GORA = KeyEvent.KEYCODE_CALL, KOD_DOL = 292, KOD_GLOS = KeyEvent.KEYCODE_MEDIA_NEXT;
    private static final String P_MAPS = "com.google.android.apps.maps", P_CARPLAY = "com.carletter.car";

    private final Handler h = new Handler(Looper.getMainLooper());
    private Motyw m;
    private FrameLayout root, ekran;
    private String biezacy = "start", sekcja = "wyglad";

    // dane
    private Dane.Pogoda pogoda;
    private List<Dane.Wpis> wpisy;
    private String bladKalendarza = null;
    private double lat = Double.NaN, lon = Double.NaN;
    private float kurs = 0, predkosc = 0;
    private String miasto = "";
    private long pogodaPobrana = 0, kalendarzPobrany = 0;
    private boolean pobieraPogode, pobieraKalendarz, pasJasny;

    private Odtwarzacz odt;
    private final Serwer serwer = new Serwer();
    private LocationManager lm;

    // widoki aktualizowane na bieżąco (null, gdy dany ekran nie jest pokazany)
    private TextView tvZegar, tvData, tvTemp, tvMiasto, tvStatus, tvL2, tvL3, tvZegarMaly;
    private ImageView ivPogoda, ivStatus, ivL2;
    private LinearLayout chip, boxKal;
    private MapaView mapa;
    private Widoki.Kompas kompas;
    private LinearLayout manewr, eta;
    private TextView tvManewr, tvManewrTekst, tvEta, tvPredkosc, tvGps;
    private ImageView ivOkladka, ivPlay;
    private TextView tvZrodlo, tvTytul, tvWyk, tvT1, tvT2;
    private Widoki.Pasek pasek;
    private LinearLayout muzykaTresc, muzykaBrak;
    private TextView tvBrakTytul, tvBrakOpis;
    private TextView tvLog;
    private ScrollView logScroll;
    private ImageView ivQr;

    // diagnostyka
    private final StringBuilder diagLog = new StringBuilder();
    private volatile String raportDiag = "";
    private BroadcastReceiver nasluch;
    private Runnable nasluchZywy;
    private long nasluchDo = 0;

    private static final Map<String, Bitmap> OBRAZY = new HashMap<>();

    // ================================================================== cykl życia
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.czcionki(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        pelnyEkran();
        root = new FrameLayout(this);
        ekran = new FrameLayout(this);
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
        serwer.start();
        Sluchacz.zmiana = () -> h.post(this::odswiezNawigacje);
        zbuduj();
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 1);
    }

    @Override protected void onResume() {
        super.onResume();
        pelnyEkran();
        odt.start(() -> h.post(this::odswiezMuzyke));
        startLokalizacji();
        h.removeCallbacks(tik); h.post(tik);
        pobierzPogode(); pobierzKalendarz();
        odswiezMuzyke(); odswiezNawigacje();
    }

    @Override protected void onPause() {
        super.onPause();
        h.removeCallbacks(tik);
        odt.stop();
        if (lm != null) try { lm.removeUpdates(lokalizacja); } catch (Throwable ignored) { }
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        serwer.stop();
        Sluchacz.zmiana = null;
        zakonczNasluch();
    }

    @Override public void onWindowFocusChanged(boolean f) { super.onWindowFocusChanged(f); if (f) pelnyEkran(); }

    @Override public void onRequestPermissionsResult(int kod, String[] u, int[] w) {
        if (kod == 1) startLokalizacji();
        if (kod == 2) uruchomTesty();
    }

    @Override public void onBackPressed() {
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
                if (t - pogodaPobrana > 15 * 60_000L) pobierzPogode();
                if (t - kalendarzPobrany > 5 * 60_000L) pobierzKalendarz(); else odswiezKalendarz();
                if (Sluchacz.nawigacja != null && t - Sluchacz.nawigacjaCzas > 10 * 60_000L) { Sluchacz.nawigacja = null; odswiezNawigacje(); }
            }
            odswiezPostep();
            if (nasluchDo > 0 && t > nasluchDo) { zakonczNasluch(); if (biezacy.equals("ustawienia")) zbuduj(); }
            h.postDelayed(this, 1000 - (t % 1000) + 5);
        }
    };

    private void odswiezZegar() {
        Date d = new Date();
        String g = new SimpleDateFormat("H:mm", PL).format(d);
        if (tvZegar != null) tvZegar.setText(g);
        if (tvZegarMaly != null) tvZegarMaly.setText(g);
        if (tvData != null) tvData.setText(new SimpleDateFormat("EEEE, d MMMM", PL).format(d).toUpperCase(PL));
    }

    // ================================================================== budowa ekranów
    private void pokaz(String co) { biezacy = co; zbuduj(); }

    private void zbuduj() {
        m = Motyw.wczytaj(this, pogoda == null ? null : pogoda.noc(System.currentTimeMillis()));
        root.setBackgroundColor(m.bg);
        ekran.setBackgroundColor(m.bg);
        ekran.removeAllViews();
        tvZegar = tvData = tvTemp = tvMiasto = tvStatus = tvL2 = tvL3 = tvZegarMaly = null;
        ivPogoda = ivStatus = ivL2 = null; chip = boxKal = null; mapa = null; kompas = null; manewr = eta = null;
        tvManewr = tvManewrTekst = tvEta = tvPredkosc = tvGps = null;
        ivOkladka = ivPlay = null; tvZrodlo = tvTytul = tvWyk = tvT1 = tvT2 = null; pasek = null; muzykaTresc = muzykaBrak = null;
        tvBrakTytul = tvBrakOpis = null; tvLog = null; logScroll = null; ivQr = null;
        switch (biezacy) {
            case "muzyka": ekranMuzyka(); break;
            case "aplikacje": ekranAplikacje(); break;
            case "ustawienia": ekranUstawienia(); break;
            default: ekranStart();
        }
        odswiezZegar(); odswiezPogode(); odswiezKalendarz(); odswiezMuzyke(); odswiezNawigacje(); odswiezPozycje();
    }

    // ------------------------------------------------------------------ START
    private void ekranStart() {
        boolean zdjecie = m.tloZdjecie();
        boolean pasCiemny = zdjecie || m.ciemny;
        pasJasny = !pasCiemny;
        int bTxt = pasCiemny ? 0xFFEEE8E2 : m.txt, bSub = pasCiemny ? 0xFFD0C8C0 : m.sub, bDim = pasCiemny ? 0xFFB3AAA1 : m.dim;
        int wysPasa = (!m.ciemny && zdjecie) ? 196 : 210;

        FrameLayout pas = Ui.w(ekran, new FrameLayout(this), 0, 0, W, wysPasa);
        if (zdjecie) {
            pas.setBackgroundColor(0xFF07080A);
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_XY);
            iv.setImageBitmap(obraz(m.plikTla()));
            pas.addView(iv, new FrameLayout.LayoutParams(W, 210));
            View g = new View(this);
            g.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] { 0xEB07080A, 0xCC07080A, 0x0007080A }));
            pas.addView(g, new FrameLayout.LayoutParams(900, wysPasa));
        } else {
            pas.addView(new Widoki.Niebo(this, m.ciemny), new FrameLayout.LayoutParams(W, 210));
        }
        if (wysPasa == 210) {
            View f = new View(this);
            f.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { m.bg & 0x00FFFFFF, m.bg }));
            Ui.w(pas, f, 0, 174, W, 36);
        }

        LinearLayout rzad = Ui.poziom(this, 0);
        Ui.w(ekran, rzad, 40, 0, 1180, 196);

        LinearLayout zeg = Ui.pion(this, 0);
        tvZegar = Ui.tekst(this, "", 112, bTxt, Ui.ZEGAR);
        tvZegar.setFontFeatureSettings("lnum");
        zeg.addView(tvZegar);
        tvData = Ui.tekst(this, "", 15, bTxt, Ui.J400);
        tvData.setLetterSpacing(0.27f);
        zeg.addView(tvData, Ui.lpM(Ui.WRAP, Ui.WRAP, 2, 10, 0, 0));
        zeg.addView(Ui.kreska(this, m.akcent), Ui.lpM(46, 2, 2, 12, 0, 0));
        rzad.addView(zeg, Ui.lp(Ui.WRAP, Ui.WRAP));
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
        rzad.addView(dr, Ui.lp(Ui.WRAP, Ui.WRAP));

        // karty
        kartaKalendarz(20, 210, 372, 380);
        kartaMapa(408, 210, 464, 380);
        kartaMuzyka(888, 210, 372, 380, false);
        dok(null);
    }

    private void kartaKalendarz(int x, int y, int w, int hh) {
        FrameLayout k = Ui.w(ekran, new FrameLayout(this), x, y, w, hh);
        k.setBackground(Ui.karta(m));
        boxKal = Ui.pion(this, 0);
        boxKal.setPadding(22, 20, 22, 20);
        k.addView(boxKal, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        k.setOnClickListener(v -> { if (adresKalendarza().isEmpty()) { sekcja = "kalendarz"; pokaz("ustawienia"); } else { kalendarzPobrany = 0; pobierzKalendarz(); } });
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
        r1.addView(Ui.ikona(this, R.drawable.ic_turn, m.txt, 40));
        tvManewr = Ui.tekst(this, "", 40, m.txt, Ui.J300);
        r1.addView(tvManewr);
        manewr.addView(r1);
        tvManewrTekst = Ui.tekst(this, "", 18, m.sub, Ui.J400);
        tvManewrTekst.setMaxWidth(w - 70);
        manewr.addView(tvManewrTekst);
        FrameLayout.LayoutParams lm1 = new FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP);
        lm1.leftMargin = 14; lm1.topMargin = 14;
        k.addView(manewr, lm1);

        kompas = new Widoki.Kompas(this, m.akcent, m.nakladka, m.txt, m.dim);
        Ui.w(k, kompas, w - 80, 14, 66, 66);

        eta = Ui.poziom(this, 14);
        eta.setPadding(18, 0, 18, 0);
        eta.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        tvEta = Ui.tekst(this, "", 22, m.txt, Ui.J400);
        eta.addView(tvEta);
        FrameLayout.LayoutParams le = new FrameLayout.LayoutParams(w - 28, 56);
        le.leftMargin = 14; le.topMargin = hh - 70;
        k.addView(eta, le);

        tvPredkosc = Ui.tekst(this, "", 22, m.txt, Ui.J400);
        tvPredkosc.setPadding(16, 0, 16, 0);
        tvPredkosc.setGravity(Gravity.CENTER_VERTICAL);
        tvPredkosc.setBackground(Ui.pelne(m.nakladka, 14, m.ramka, 1));
        FrameLayout.LayoutParams lpk = new FrameLayout.LayoutParams(Ui.WRAP, 48);
        lpk.leftMargin = 14; lpk.topMargin = hh - 62;
        k.addView(tvPredkosc, lpk);

        TextView atr = Ui.tekst(this, "© OpenStreetMap © CARTO", 11, m.dim, Ui.J400);
        atr.setGravity(Gravity.END);
        Ui.w(k, atr, w - 200, hh - 20, 190, 16);

        k.setOnClickListener(v -> uruchom(P_MAPS, "Mapy Google"));
    }

    private void kartaMuzyka(int x, int y, int w, int hh, boolean duza) {
        FrameLayout k = Ui.w(ekran, new FrameLayout(this), x, y, w, hh);
        if (!duza) { k.setBackground(Ui.karta(m)); k.setOnClickListener(v -> pokaz("muzyka")); }

        muzykaTresc = Ui.pion(this, 0);
        muzykaTresc.setPadding(duza ? 0 : 20, duza ? 0 : 20, duza ? 0 : 20, duza ? 0 : 16);
        k.addView(muzykaTresc, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));

        ivOkladka = new ImageView(this);
        ivOkladka.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.zaokraglij(ivOkladka, duza ? 14 : 10);
        tvZrodlo = Ui.etykieta(this, "", m.dim);
        tvZrodlo.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 13);
        tvTytul = Ui.tekst(this, "", duza ? 56 : 28, m.txt, Ui.J500);
        tvWyk = Ui.tekst(this, "", duza ? 27 : 19, m.sub, Ui.J400);
        pasek = new Widoki.Pasek(this, m.akcent, m.ciemny ? 0x29FFFFFF : 0x1F000000, m.ciemny ? 0xFFF2EDE8 : m.akcent);
        tvT1 = Ui.tekst(this, "0:00", duza ? 17 : 15, m.dim, Ui.J400);
        tvT2 = Ui.tekst(this, "0:00", duza ? 17 : 15, m.dim, Ui.J400);
        LinearLayout post = Ui.poziom(this, 12);
        post.addView(tvT1);
        post.addView(pasek, Ui.lpW(0, 20, 1));
        post.addView(tvT2);

        int duzy = duza ? 108 : 84, maly = duza ? 84 : 66;
        LinearLayout ster = Ui.poziom(this, duza ? 44 : 34);
        ster.setGravity(Gravity.CENTER_VERTICAL | (duza ? Gravity.START : Gravity.CENTER_HORIZONTAL));
        ImageView prev = przyciskOkragly(R.drawable.ic_prev, maly, false);
        prev.setOnClickListener(v -> odt.poprzedni());
        ivPlay = przyciskOkragly(R.drawable.ic_pause, duzy, true);
        ivPlay.setOnClickListener(v -> odt.przelacz());
        ImageView next = przyciskOkragly(R.drawable.ic_next, maly, false);
        next.setOnClickListener(v -> odt.nastepny());
        ster.addView(prev, Ui.lp(maly, maly)); ster.addView(ivPlay, Ui.lp(duzy, duzy)); ster.addView(next, Ui.lp(maly, maly));

        if (duza) {
            LinearLayout r = Ui.poziom(this, 52);
            r.setGravity(Gravity.CENTER_VERTICAL);
            FrameLayout okl = new FrameLayout(this);
            okl.addView(ivOkladka, new FrameLayout.LayoutParams(440, 440));
            r.addView(okl, Ui.lp(440, 440));
            LinearLayout pr = Ui.pion(this, 0);
            LinearLayout chipy = Ui.poziom(this, 10);
            String[][] zr = { { "iPhone · Bluetooth", "" }, { "Radio FM", "com.imotor.fmam" }, { "DAB+", "com.ex.dabplayer.pad" }, { "Spotify", "com.spotify.music" } };
            for (String[] z : zr) {
                TextView c = Ui.tekst(this, z[0], 17, z[1].isEmpty() ? m.txt : m.sub, Ui.J400);
                c.setPadding(18, 0, 18, 0); c.setGravity(Gravity.CENTER_VERTICAL);
                c.setBackground(z[1].isEmpty() ? Ui.pelne(m.akcentA(0x29), 22, m.akcent, 1) : Ui.pelne(0, 22, m.ciemny ? 0x24FFFFFF : 0x1F000000, 1));
                if (!z[1].isEmpty()) c.setOnClickListener(v -> uruchom(z[1], z[0]));
                chipy.addView(c, Ui.lp(Ui.WRAP, 44));
            }
            pr.addView(chipy);
            pr.addView(tvZrodlo, Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 30, 0, 0));
            pr.addView(tvTytul, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
            pr.addView(tvWyk, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 8, 0, 0));
            pr.addView(post, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 34, 0, 0));
            LinearLayout dol = Ui.poziom(this, 0);
            dol.addView(ster, Ui.lpW(0, Ui.WRAP, 1));
            LinearLayout kor = Ui.poziom(this, 10);
            kor.setPadding(22, 0, 22, 0);
            kor.setBackground(Ui.kafel(m));
            kor.addView(Ui.ikona(this, R.drawable.ic_eq, m.txt, 28));
            kor.addView(Ui.tekst(this, "Korektor", 19, m.txt, Ui.J400));
            kor.setOnClickListener(v -> korektor());
            dol.addView(kor, Ui.lp(Ui.WRAP, 64));
            pr.addView(dol, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 30, 0, 0));
            r.addView(pr, Ui.lpW(0, Ui.WRAP, 1));
            muzykaTresc.addView(r, Ui.lp(Ui.MATCH, Ui.MATCH));
            muzykaTresc.setGravity(Gravity.CENTER_VERTICAL);
        } else {
            LinearLayout r = Ui.poziom(this, 18);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.addView(ivOkladka, Ui.lp(132, 132));
            LinearLayout pr = Ui.pion(this, 2);
            pr.addView(tvZrodlo);
            pr.addView(tvTytul, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 6, 0, 0));
            pr.addView(tvWyk);
            r.addView(pr, Ui.lpW(0, Ui.WRAP, 1));
            muzykaTresc.addView(r);
            muzykaTresc.addView(post, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 22, 0, 0));
            View luz = new View(this);
            muzykaTresc.addView(luz, Ui.lpW(Ui.MATCH, 0, 1));
            muzykaTresc.addView(ster, Ui.lp(Ui.MATCH, Ui.WRAP));
        }

        // brak dostępu albo nic nie gra
        muzykaBrak = Ui.pion(this, 10);
        muzykaBrak.setGravity(Gravity.CENTER);
        muzykaBrak.setPadding(24, 24, 24, 24);
        muzykaBrak.addView(Ui.ikona(this, R.drawable.ic_music, m.akcent, duza ? 64 : 44));
        tvBrakTytul = Ui.tekst(this, "", duza ? 32 : 24, m.txt, Ui.J500);
        tvBrakTytul.setGravity(Gravity.CENTER);
        tvBrakOpis = Ui.tekst(this, "", duza ? 20 : 17, m.sub, Ui.J400);
        tvBrakOpis.setGravity(Gravity.CENTER); tvBrakOpis.setSingleLine(false); tvBrakOpis.setMaxLines(3);
        muzykaBrak.addView(tvBrakTytul); muzykaBrak.addView(tvBrakOpis, Ui.lp(Ui.MATCH, Ui.WRAP));
        k.addView(muzykaBrak, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
    }

    private ImageView przyciskOkragly(int ikona, int rozm, boolean glowny) {
        ImageView v = new ImageView(this);
        v.setImageResource(ikona);
        v.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        int pad = Math.round(rozm * (glowny ? 0.31f : 0.27f));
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
        } else v.setColorFilter(m.txt);
        return v;
    }

    private void dok(String aktywny) {
        String[][] el = { { "carplay", "Apple CarPlay" }, { "phone", "Telefon" }, { "radio", "Radio" }, { "eq", "Korektor" }, { "car", "Samochód" }, { "apps", "Aplikacje" } };
        int[] ik = { R.drawable.ic_carplay, R.drawable.ic_phone, R.drawable.ic_radio, R.drawable.ic_eq, R.drawable.ic_car, R.drawable.ic_apps };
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

    private void akcjaDoku(int i) {
        switch (i) {
            case 0: uruchom(P_CARPLAY, "CarPlay"); break;
            case 1: if (!uruchomCicho("com.imotor.contacts")) if (!uruchomCicho("com.imotor.dialer")) toast("Brak aplikacji telefonu"); break;
            case 2: uruchom("com.imotor.fmam", "Radio"); break;
            case 3: korektor(); break;
            case 4: if (!skladnik("com.clw.vehicleinfos", "com.clw.vehicleinfos.VehicleInfos")) uruchom("com.clw.vehicleinfos", "Informacje o aucie"); break;
            case 5: pokaz(biezacy.equals("aplikacje") ? "start" : "aplikacje"); break;
        }
    }

    private void naglowek(String tytul) {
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
    }

    // ------------------------------------------------------------------ MUZYKA
    private void ekranMuzyka() {
        naglowek("Muzyka");
        kartaMuzyka(40, 96, W - 80, 494, true);
        dok(null);
    }

    // ------------------------------------------------------------------ APLIKACJE
    private void ekranAplikacje() {
        naglowek("Aplikacje");
        Object[][] a = {
                { R.drawable.ic_maps, "Mapy Google", "nawigacja", P_MAPS },
                { R.drawable.ic_offline, "HERE WeGo", "nawigacja bez internetu", "com.here.app.maps" },
                { R.drawable.ic_spot, "Spotify", "muzyka w sieci", "com.spotify.music" },
                { R.drawable.ic_yt, "YouTube", "filmy i muzyka", "com.google.android.youtube" },
                { R.drawable.ic_dsp, "AI DSP", "efekty dźwięku", "com.txznet.viper" },
                { R.drawable.ic_cam, "Kamera cofania", "podgląd z tyłu", "com.imotor.backcar" },
                { R.drawable.ic_web, "Chrome", "przeglądarka", "com.android.chrome" },
                { R.drawable.ic_sliders, "Ustawienia", "wygląd, kalendarz, diagnostyka", "#ustawienia" },
                { R.drawable.ic_gear, "Ustawienia radia", "system producenta", "#ustawienia-radia" },
                { R.drawable.ic_back, "Ekran fabryczny", "menu radia producenta", "#fabryczny" },
        };
        int sz = (W - 40 - 4 * 14) / 5, wy = (492 - 14) / 2;
        for (int i = 0; i < a.length; i++) {
            String cel = (String) a[i][3], nazwa = (String) a[i][1];
            boolean jest = cel.startsWith("#") || zainstalowana(cel);
            LinearLayout t = Ui.pion(this, 0);
            t.setPadding(22, 24, 22, 22);
            t.setBackground(Ui.gradient(m.ciemny ? 0xFF1B1B1F : 0xFFFFFFFF, m.ciemny ? 0xFF0F0F12 : 0xFFF3F4F6, 18, m.ramka, 1));
            FrameLayout ik = new FrameLayout(this);
            ik.setBackground(Ui.pelne(m.akcentA(0x1F), 18, m.akcentA(0x59), 1));
            ImageView iv = Ui.ikona(this, (Integer) a[i][0], m.ciemny ? 0xFFF2C49B : m.akcent, 32);
            ik.addView(iv, new FrameLayout.LayoutParams(32, 32, Gravity.CENTER));
            t.addView(ik, Ui.lp(64, 64));
            t.addView(new View(this), Ui.lpW(1, 0, 1));
            t.addView(Ui.tekst(this, (String) a[i][1], 23, m.txt, Ui.J500));
            t.addView(Ui.tekst(this, jest ? (String) a[i][2] : "nie zainstalowano", 16, m.dim, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 4, 0, 0));
            if (!jest) t.setAlpha(0.45f);
            t.setOnClickListener(v -> {
                switch (cel) {
                    case "#ustawienia": pokaz("ustawienia"); break;
                    case "#ustawienia-radia": try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } break;
                    case "#fabryczny": ekranFabryczny(); break;
                    default: uruchom(cel, nazwa);
                }
            });
            Ui.w(ekran, t, 20 + (i % 5) * (sz + 14), 94 + (i / 5) * (wy + 14), sz, wy);
        }
        dok("Aplikacje");
    }

    // ------------------------------------------------------------------ USTAWIENIA
    private void ekranUstawienia() {
        naglowek("Ustawienia");
        String[][] sek = { { "wyglad", "Wygląd" }, { "kalendarz", "Kalendarz" }, { "kierownica", "Kierownica" }, { "system", "System" }, { "diagnostyka", "Diagnostyka" } };
        int[] ik = { R.drawable.ic_palette, R.drawable.ic_calendar, R.drawable.ic_wheel, R.drawable.ic_info, R.drawable.ic_pulse };
        LinearLayout nav = Ui.pion(this, 6);
        nav.setPadding(14, 14, 14, 14);
        nav.setBackground(Ui.karta(m));
        for (int i = 0; i < sek.length; i++) {
            boolean akt = sek[i][0].equals(sekcja);
            LinearLayout r = Ui.poziom(this, 14);
            r.setPadding(18, 0, 18, 0);
            if (akt) r.setBackground(Ui.pelne(m.akcentA(0x24), 14, 0, 0));
            r.addView(Ui.ikona(this, ik[i], akt ? m.akcent : m.sub, 26));
            r.addView(Ui.tekst(this, sek[i][1], 21, akt ? m.txt : m.sub, akt ? Ui.J500 : Ui.J400));
            final String s = sek[i][0];
            r.setOnClickListener(v -> { sekcja = s; zbuduj(); });
            nav.addView(r, Ui.lp(Ui.MATCH, 64));
        }
        Ui.w(ekran, nav, 20, 94, 320, 494);
        FrameLayout panel = Ui.w(ekran, new FrameLayout(this), 356, 94, W - 376, 494);
        panel.setBackground(Ui.karta(m));
        LinearLayout p = Ui.pion(this, 0);
        p.setPadding(28, 24, 28, 24);
        panel.addView(p, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        switch (sekcja) {
            case "kalendarz": panelKalendarz(p); break;
            case "kierownica": panelKierownica(p); break;
            case "system": panelSystem(p); break;
            case "diagnostyka": panelDiagnostyka(p); break;
            default: panelWyglad(p);
        }
        dok(null);
    }

    private TextView tytulSekcji(LinearLayout p, String t, String opis) {
        LinearLayout r = Ui.poziom(this, 14);
        r.addView(Ui.tekst(this, t, 22, m.txt, Ui.J500));
        TextView o = Ui.tekst(this, opis, 16, m.dim, Ui.J400);
        r.addView(o);
        p.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, p.getChildCount() == 0 ? 0 : 26, 0, 12));
        return o;
    }

    private void panelWyglad(LinearLayout p) {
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
        p.addView(seg, Ui.lp(620, Ui.WRAP));

        tytulSekcji(p, "Kolor", "przyciski, trasa na mapie, podświetlenia");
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
            c.addView(Ui.tekst(this, Motyw.NAZWY_KOLOROW[i], 16, akt ? m.txt : m.dim, Ui.J400));
            final int nr = i;
            c.setOnClickListener(v -> { Motyw.prefs(this).edit().putInt("kolor", nr).apply(); zbuduj(); });
            kol.addView(c, Ui.lp(96, Ui.WRAP));
        }
        p.addView(kol);

        tytulSekcji(p, "Tło górnego pasa", "na ekranie Start");
        LinearLayout tla = Ui.poziom(this, 16);
        for (int i = 0; i < Motyw.TLA.length; i++) {
            boolean akt = Motyw.TLA[i].equals(m.tlo);
            LinearLayout c = Ui.pion(this, 8);
            FrameLayout ramka = new FrameLayout(this);
            ramka.setPadding(3, 3, 3, 3);
            ramka.setBackground(Ui.pelne(0, 14, akt ? m.akcent : m.ramka, akt ? 3 : 1));
            View podglad;
            if (Motyw.TLA[i].equals("niebo")) podglad = new Widoki.Niebo(this, m.ciemny);
            else {
                ImageView iv = new ImageView(this);
                Bitmap b = obraz("tla/pas-" + Motyw.TLA[i] + "-" + Motyw.KOLORY[m.kolor] + ".jpg");
                if (b != null) iv.setImageBitmap(Bitmap.createBitmap(b, b.getWidth() - 470, 0, 470, b.getHeight()));
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                podglad = iv;
            }
            Ui.zaokraglij(podglad, 11);
            ramka.addView(podglad, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            c.addView(ramka, Ui.lp(176, 76));
            c.addView(Ui.tekst(this, Motyw.NAZWY_TEL[i], 16, akt ? m.txt : m.dim, Ui.J400));
            final String t = Motyw.TLA[i];
            c.setOnClickListener(v -> { Motyw.prefs(this).edit().putString("tlo", t).apply(); zbuduj(); });
            tla.addView(c, Ui.lp(176, Ui.WRAP));
        }
        p.addView(tla);
    }

    private void panelKalendarz(LinearLayout p) {
        String adres = adresKalendarza();
        tytulSekcji(p, "Kalendarz", adres.isEmpty() ? "nie połączono" : (bladKalendarza != null ? "błąd: " + bladKalendarza : "połączono ✓"));
        LinearLayout r = Ui.poziom(this, 28);
        r.setGravity(Gravity.TOP);
        ImageView qr = new ImageView(this);
        String ip = Serwer.adres();
        if (ip != null) qr.setImageBitmap(kodQR("http://" + ip + ":" + Serwer.PORT + "/", 300));
        r.addView(qr, Ui.lp(300, 300));
        LinearLayout kroki = Ui.pion(this, 12);
        String[] k = {
                "1. iPhone musi być w tej samej sieci co radio (hotspot iPhone'a, z którego radio ma internet).",
                "2. Zeskanuj kod aparatem iPhone'a" + (ip != null ? " albo wpisz w Safari:  http://" + ip + ":" + Serwer.PORT : "") + ".",
                "3. W Scriptable otwórz skrypt „Kalendarz”, skopiuj linijkę z DATA_URL.",
                "4. Wklej ją na stronie w Safari i stuknij „Zapisz w radiu”.",
        };
        for (String s : k) {
            TextView t = Ui.tekst(this, s, 19, m.sub, Ui.J400);
            t.setSingleLine(false); t.setMaxLines(3);
            kroki.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        }
        if (!adres.isEmpty()) {
            TextView od = Ui.tekst(this, "Odłącz kalendarz", 18, m.txt, Ui.J400);
            od.setPadding(20, 0, 20, 0); od.setGravity(Gravity.CENTER_VERTICAL);
            od.setBackground(Ui.kafel(m));
            od.setOnClickListener(v -> { Motyw.prefs(this).edit().remove("kalendarz").apply(); wpisy = null; zbuduj(); });
            kroki.addView(od, Ui.lpM(Ui.WRAP, 56, 0, 10, 0, 0));
        }
        r.addView(kroki, Ui.lpW(0, Ui.WRAP, 1));
        p.addView(r);
        if (ip == null) p.addView(Ui.tekst(this, "Radio nie jest połączone z żadną siecią Wi-Fi.", 18, 0xFFFF8A78, Ui.J400));
    }

    private void panelKierownica(LinearLayout p) {
        tytulSekcji(p, "Przyciski na kierownicy", "działają, gdy na ekranie jest X5 System");
        String[][] r = { { "▲  górny", "następny utwór" }, { "▼  dolny", "poprzedni utwór" }, { "przycisk głosowy", "otwiera Apple CarPlay" }, { "+ / −", "głośność (jak dotąd)" }, { "R/T", "nie wysyła sygnału do radia" } };
        for (String[] x : r) {
            LinearLayout w = Ui.poziom(this, 0);
            w.addView(Ui.tekst(this, x[0], 21, m.txt, Ui.J500), Ui.lp(260, Ui.WRAP));
            w.addView(Ui.tekst(this, x[1], 21, m.sub, Ui.J400));
            p.addView(w, Ui.lpM(Ui.MATCH, 58, 0, 0, 0, 0));
            p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
        }
        TextView o = Ui.tekst(this, "Gdy otwarty jest CarPlay albo inna aplikacja, przyciski działają jak dotychczas.", 17, m.dim, Ui.J400);
        o.setSingleLine(false);
        p.addView(o, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 16, 0, 0));
    }

    private void panelSystem(LinearLayout p) {
        tytulSekcji(p, "System", "X5 System " + BuildConfig.VERSION_NAME);
        boolean lok = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        wierszSystemu(p, "Lokalizacja (mapa, pogoda, kompas)", lok ? "włączona ✓" : "wyłączona", lok ? null : "Zezwól",
                () -> requestPermissions(new String[] { Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION }, 1));
        wierszSystemu(p, "Dostęp do powiadomień (muzyka, manewry)", Sluchacz.polaczony ? "włączony ✓" : "wyłączony", "Otwórz",
                () -> { try { startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });
        wierszSystemu(p, "Sklep Play", "", "Otwórz", () -> uruchom("com.android.vending", "Sklep Play"));
        wierszSystemu(p, "Ustawienia radia (producenta)", "", "Otwórz", () -> { try { startActivity(new Intent(Settings.ACTION_SETTINGS)); } catch (Throwable e) { toast("Nie udało się otworzyć"); } });
        wierszSystemu(p, "Ekran fabryczny radia", "", "Otwórz", this::ekranFabryczny);
    }

    private void wierszSystemu(LinearLayout p, String a, String b, String przycisk, Runnable r) {
        LinearLayout w = Ui.poziom(this, 14);
        LinearLayout t = Ui.pion(this, 2);
        t.addView(Ui.tekst(this, a, 20, m.txt, Ui.J400));
        if (!b.isEmpty()) t.addView(Ui.tekst(this, b, 16, b.contains("✓") ? 0xFF4FBF8F : 0xFFFF8A78, Ui.J400));
        w.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        if (przycisk != null) {
            TextView btn = Ui.tekst(this, przycisk, 18, m.txt, Ui.J400);
            btn.setPadding(22, 0, 22, 0); btn.setGravity(Gravity.CENTER_VERTICAL);
            btn.setBackground(Ui.kafel(m));
            btn.setOnClickListener(v -> r.run());
            w.addView(btn, Ui.lp(Ui.WRAP, 52));
        }
        p.addView(w, Ui.lpM(Ui.MATCH, 72, 0, 0, 0, 0));
        p.addView(Ui.kreska(this, m.ramka), Ui.lp(Ui.MATCH, 1));
    }

    private void panelDiagnostyka(LinearLayout p) {
        tytulSekcji(p, "Diagnostyka", "sprawdza radio, telefon i moduł auta – nic nie zmienia");
        LinearLayout r = Ui.poziom(this, 12);
        String[] t = { "1. Testy", "2. Zgody", nasluchDo > 0 ? "3. Zakończ" : "3. Nasłuch 5 min", "4. Test radia FM", "5. Wyślij raport" };
        for (int i = 0; i < t.length; i++) {
            TextView b = Ui.tekst(this, t[i], 18, m.txt, Ui.J500);
            b.setGravity(Gravity.CENTER);
            b.setBackground((i == 0 && raportDiag.isEmpty()) || (i == 2 && nasluchDo > 0) ? Ui.kafelAkcent(m) : Ui.kafel(m));
            final int nr = i;
            b.setOnClickListener(v -> {
                if (nr == 0) uruchomTesty();
                else if (nr == 1) zgody();
                else if (nr == 2) { if (nasluchDo > 0) { zakonczNasluch(); zbuduj(); } else { startNasluchu(); zbuduj(); } }
                else if (nr == 3) testRadia();
                else wyslijRaport();
            });
            r.addView(b, Ui.lpW(0, 58, 1));
        }
        p.addView(r, Ui.lp(Ui.MATCH, 58));
        LinearLayout dol = Ui.poziom(this, 18);
        dol.setGravity(Gravity.TOP);
        if (nasluchDo > 0) {
            TextView lst = Ui.tekst(this, LISTA_NASLUCHU, 16, m.txt, Ui.J400);
            lst.setSingleLine(false); lst.setEllipsize(null); lst.setLineSpacing(3, 1);
            lst.setPadding(16, 12, 16, 12);
            lst.setBackground(Ui.pelne(m.akcentA(0x14), 14, m.akcentA(0x4D), 1));
            dol.addView(lst, Ui.lp(520, Ui.MATCH));
        }
        logScroll = new ScrollView(this);
        tvLog = Ui.tekst(this, diagLog.length() == 0 ? opisDiagnostyki() : diagLog.toString(), 16, m.sub, Ui.J400);
        tvLog.setSingleLine(false); tvLog.setEllipsize(null);
        tvLog.setLineSpacing(4, 1);
        logScroll.addView(tvLog);
        dol.addView(logScroll, Ui.lpW(0, Ui.MATCH, 1));
        ivQr = new ImageView(this);
        dol.addView(ivQr, Ui.lp(240, 240));
        ivQr.setVisibility(View.GONE);
        p.addView(dol, Ui.lpM(Ui.MATCH, 0, 0, 16, 0, 0));
        ((LinearLayout.LayoutParams) dol.getLayoutParams()).weight = 1;
        if (!raportDiag.isEmpty() && serwer.raport.length() > 0) pokazQrRaportu();
        logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN));
    }

    private String opisDiagnostyki() {
        return "Pełny test – za jednym razem sprawdzimy wszystko, czego potrzebujemy do kolejnych wersji:\n"
                + "1. „1. Testy” – zgódź się na kontakty, historię połączeń i telefon (do raportu trafiają tylko liczby, bez nazwisk i numerów). Około 1 minuty.\n"
                + "2. „2. Zgody” – włącz po kolei: Klawisze w tle, Nakładkę i Dostęp do powiadomień (każdy otwiera ustawienia – włącz X5 System i wróć).\n"
                + "3. „3. Nasłuch 5 min” – w tym czasie wykonaj listę, która pojawi się tutaj (przyciski, radio, nawigacja, drzwi, światła, telefon, CarPlay).\n"
                + "4. „4. Test radia FM” – najpierw włącz Radio FM, wróć tutaj i sprawdź, czy X5 System potrafi zmieniać stacje.\n"
                + "5. „5. Wyślij raport” – zeskanuj kod iPhone'em, pobierz plik i wrzuć go do czatu z Claude.";
    }

    private void zgody() {
        String[] opcje = { "Klawisze w tle (Ułatwienia dostępu)", "Nakładka nad innymi aplikacjami", "Dostęp do powiadomień (muzyka)" };
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Włącz X5 System na liście, potem wróć")
                .setItems(opcje, (d, w) -> {
                    String akcja = w == 0 ? Settings.ACTION_ACCESSIBILITY_SETTINGS : w == 1 ? Settings.ACTION_MANAGE_OVERLAY_PERMISSION : Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS;
                    Intent i = new Intent(akcja);
                    if (w == 1) i.setData(android.net.Uri.parse("package:" + getPackageName()));
                    try { startActivity(i); dopiszDiag("Zgody: otwarto „" + opcje[w] + "”"); }
                    catch (Throwable e) { dopiszDiag("Zgody: nie da się otworzyć „" + opcje[w] + "”: " + e.getClass().getSimpleName()); toast("To radio nie pozwala otworzyć tych ustawień"); }
                }).show();
    }

    private void testRadia() {
        String[] opcje = { "Następna stacja", "Poprzednia stacja", "Zmień pasmo (FM/AM)" };
        String[] akcje = { "com.imotor.radio.ACITON_NEXT_STATION", "com.imotor.radio.ACTION_PREV_STATION", "com.imotor.radio.ACTION_SWITCH_BAND" };
        new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Najpierw włącz Radio FM. Co sprawdzić?")
                .setItems(opcje, (d, w) -> {
                    dopiszDiag("TEST RADIA: " + DiagDodatki.radio(this, akcje[w]));
                    h.postDelayed(() -> new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                            .setTitle("„" + opcje[w] + "” – czy radio zareagowało?")
                            .setPositiveButton("Tak, zmieniło się", (x, y) -> dopiszDiag("TEST RADIA – odpowiedź: TAK, " + opcje[w] + " działa"))
                            .setNegativeButton("Nic się nie stało", (x, y) -> dopiszDiag("TEST RADIA – odpowiedź: NIE, " + opcje[w] + " nie działa"))
                            .show(), 2500);
                }).show();
    }

    private void pokazNakladke() {
        if (!Settings.canDrawOverlays(this)) { dopiszDiag("NAKŁADKA: brak zgody"); return; }
        try {
            android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            TextView v = Ui.tekst(this, "  X5 · test nakładki  ", 22, 0xFF111111, Ui.J600);
            v.setBackground(Ui.pelne(0xFFFF9A2E, 16, 0, 0));
            v.setPadding(16, 10, 16, 10);
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(Ui.WRAP, Ui.WRAP,
                    android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    android.graphics.PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START; lp.x = 24; lp.y = 24;
            wm.addView(v, lp);
            dopiszDiag("NAKŁADKA: pokazana nad " + Klawisze.naEkranie + " (pomarańczowy napis w lewym górnym rogu – widziałeś?)");
            h.postDelayed(() -> { try { wm.removeView(v); } catch (Throwable ignored) { } }, 5000);
        } catch (Throwable e) { dopiszDiag("NAKŁADKA: BŁĄD " + e); }
    }

    // ================================================================== odświeżanie zawartości
    private void odswiezPogode() {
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
        TextView ty = Ui.tekst(this, a.tytul, 32, m.txt, Ui.J500);
        ty.setSingleLine(false); ty.setMaxLines(2); ty.setLineSpacing(0, 1.05f);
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
            boxKal.addView(Ui.kreska(this, m.ciemny ? 0x1AFFFFFF : 0x14000000), Ui.lpM(Ui.MATCH, 1, 0, 14, 0, 10));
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
                c.addView(Ui.tekst(this, b.tytul, 22, m.txt, Ui.J400));
                r.addView(c, Ui.lpW(0, Ui.WRAP, 1));
                boxKal.addView(r, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 4, 0, 4));
            }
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

    private static String odliczanie(Dane.Wpis a, long t) {
        if (a.calyDzien) return "cały dzień";
        if (a.startMs <= t) return "trwa do " + a.koniec;
        long min = (a.startMs - t + 59_999) / 60_000;
        if (min < 60) return "za " + min + " min";
        if (min < 24 * 60) return "za " + (min / 60) + " godz." + (min % 60 > 0 ? " " + (min % 60) + " min" : "");
        long dni = Math.round((a.startMs - t) / 86_400_000.0);
        return dni <= 1 ? "jutro" : "za " + dni + " dni";
    }

    private void odswiezMuzyke() {
        if (muzykaTresc == null) return;
        boolean dostep = odt.dostep() || Sluchacz.polaczony;
        if (!odt.dostep() && Sluchacz.polaczony) odt.start(() -> h.post(this::odswiezMuzyke));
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
            tvBrakOpis.setText("Włącz muzykę na iPhonie – pojawi się tutaj.");
            muzykaBrak.setOnClickListener(null);
            muzykaBrak.setClickable(false);
            return;
        }
        muzykaTresc.setVisibility(View.VISIBLE); muzykaBrak.setVisibility(View.GONE);
        String pkg = odt.pakiet();
        tvZrodlo.setText(pkg.equals("com.android.bluetooth") || pkg.contains("btmusic") ? "IPHONE · BLUETOOTH" : nazwaAplikacji(pkg).toUpperCase(PL));
        String tyt = odt.tytul(), wyk = odt.wykonawca();
        tvTytul.setText(tyt.isEmpty() ? "—" : tyt);
        tvWyk.setText(wyk);
        ivPlay.setImageResource(odt.gra() ? R.drawable.ic_pause : R.drawable.ic_play);
        Bitmap b = odt.okladka();
        if (b == null) b = Dane.okladkaZPamieci(wyk + "|" + tyt);
        if (b != null) ivOkladka.setImageBitmap(b);
        else {
            ivOkladka.setImageBitmap(obraz("tla/winyl.jpg"));
            if (!tyt.isEmpty() && !Dane.okladkiBrak(wyk + "|" + tyt)) {
                final String kw = wyk, kt = tyt;
                new Thread(() -> { Bitmap o = Dane.okladka(kw, kt); if (o != null) h.post(() -> { if (kt.equals(odt.tytul())) odswiezMuzyke(); }); }, "okladka").start();
            }
        }
        odswiezPostep();
    }

    private void odswiezPostep() {
        if (pasek == null || !odt.jest()) return;
        long d = odt.dlugosc(), p = odt.pozycja();
        pasek.czesc(d > 0 ? p / (float) d : 0);
        tvT1.setText(czasUtworu(p));
        tvT2.setText(d > 0 ? czasUtworu(d) : "");
    }

    private static String czasUtworu(long ms) { long s = ms / 1000; return (s / 60) + ":" + String.format(Locale.ROOT, "%02d", s % 60); }

    private void odswiezNawigacje() {
        if (manewr == null) return;
        String[] n = Sluchacz.nawigacja;
        if (n != null && !(n[0].isEmpty() && n[1].isEmpty())) {
            manewr.setVisibility(View.VISIBLE);
            tvManewr.setText(n[0]);
            tvManewrTekst.setText(n[1]);
            tvManewrTekst.setVisibility(n[1].isEmpty() ? View.GONE : View.VISIBLE);
            if (!n[2].isEmpty()) { eta.setVisibility(View.VISIBLE); tvEta.setText(n[2]); tvPredkosc.setVisibility(View.GONE); }
            else { eta.setVisibility(View.GONE); }
        } else {
            manewr.setVisibility(View.GONE);
            eta.setVisibility(View.GONE);
        }
        odswiezPozycje();
    }

    private void odswiezPozycje() {
        if (mapa != null && !Double.isNaN(lat) && maFix) { mapa.pozycja(lat, lon, kurs); tvGps.setVisibility(View.GONE); }
        if (kompas != null) kompas.kurs(kurs);
        if (tvPredkosc != null) {
            boolean pokaz = maFix && (eta == null || eta.getVisibility() != View.VISIBLE);
            tvPredkosc.setVisibility(pokaz ? View.VISIBLE : View.GONE);
            tvPredkosc.setText(Math.round(predkosc * 3.6f) + " km/h");
        }
    }

    // ================================================================== lokalizacja i pobieranie
    private boolean maFix = false;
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
        double staraLat = lat, staraLon = lon;
        lat = l.getLatitude(); lon = l.getLongitude();
        maFix = true;
        predkosc = l.hasSpeed() ? l.getSpeed() : 0;
        if (l.hasBearing() && predkosc > 1.5f) kurs = l.getBearing();
        odswiezPozycje();
        float[] d = new float[1];
        if (!Double.isNaN(staraLat)) Location.distanceBetween(staraLat, staraLon, lat, lon, d);
        if (pogoda == null || d[0] > 5000) {
            Motyw.prefs(this).edit().putLong("lat", Double.doubleToLongBits(lat)).putLong("lon", Double.doubleToLongBits(lon)).apply();
            if (d[0] > 5000) pogodaPobrana = 0;
            pobierzPogode();
            pobierzMiasto();
        }
    }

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

    private String adresKalendarza() { return Motyw.prefs(this).getString("kalendarz", ""); }

    private void pobierzKalendarz() {
        String a = adresKalendarza();
        if (a.isEmpty() || pobieraKalendarz) { odswiezKalendarz(); return; }
        pobieraKalendarz = true;
        new Thread(() -> {
            try {
                List<Dane.Wpis> w = Dane.kalendarz(a);
                h.post(() -> { wpisy = w; bladKalendarza = null; kalendarzPobrany = System.currentTimeMillis(); odswiezKalendarz(); });
            } catch (Throwable t) {
                final String b = t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
                h.post(() -> { bladKalendarza = b; kalendarzPobrany = System.currentTimeMillis() - 4 * 60_000L; odswiezKalendarz(); });
            }
            pobieraKalendarz = false;
        }, "kalendarz").start();
    }

    // ================================================================== przyciski kierownicy
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (nasluchDo > 0) dopiszDiag((e.getAction() == KeyEvent.ACTION_DOWN ? "▼ " : "▲ ") + "KLAWISZ " + KeyEvent.keyCodeToString(k) + " (kod " + k + ", scan " + e.getScanCode() + ")");
        if (k == KOD_GORA || k == KOD_DOL || k == KOD_GLOS) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                if (k == KOD_GORA) odt.nastepny();
                else if (k == KOD_DOL) odt.poprzedni();
                else uruchom(P_CARPLAY, "CarPlay");
            }
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    // ================================================================== diagnostyka
    private void dopiszDiag(String s) {
        String l = Diagnostyka.czas().substring(0, 8) + "  " + s + "\n";
        h.post(() -> {
            diagLog.append(l);
            if (diagLog.length() > 200_000) diagLog.delete(0, 50_000);
            if (tvLog != null) { tvLog.append(l); if (logScroll != null) logScroll.post(() -> logScroll.fullScroll(View.FOCUS_DOWN)); }
        });
    }

    private void uruchomTesty() {
        boolean k = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
        boolean c = checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
        boolean tel = checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED;
        if ((!k || !c || !tel) && !Motyw.prefs(this).getBoolean("pytano_tel2", false)) {
            Motyw.prefs(this).edit().putBoolean("pytano_tel2", true).apply();
            requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_STATE }, 2);
            return;
        }
        if (tvLog != null && diagLog.length() == 0) tvLog.setText("");
        dopiszDiag("Start testów…");
        new Thread(() -> {
            String r;
            try {
                String dod;
                try { dod = DiagDodatki.statyczne(getApplicationContext(), this::dopiszDiag); } catch (Throwable t2) { dod = "BŁĄD testów dodatkowych: " + android.util.Log.getStackTraceString(t2); }
                r = Diagnostyka.testy(getApplicationContext(), this::dopiszDiag);
                int i = r.indexOf("\n=== RAPORT PODSTAWOWY");
                r = i > 0 ? r.substring(0, i) + dod + r.substring(i) : r + dod;
            }
            catch (Throwable t) { r = "BŁĄD: " + android.util.Log.getStackTraceString(t); }
            raportDiag = r;
            dopiszDiag("✓ Testy gotowe (" + (r.length() / 1024) + " KB). Teraz „2. Zgody”, potem „3. Nasłuch 5 min”.");
        }, "testy").start();
    }

    private static final String LISTA_NASLUCHU = "Zrób po kolei (wracaj: Home → X5 System):\n"
            + "1) kierownica: ▲, ▼, głosowy, R/T, +, −\n"
            + "2) Radio → zmień stację → wróć\n"
            + "3) Muzyka → DAB+ → wróć\n"
            + "4) Mapy Google → nawigacja do „Lublin” → poczekaj na manewr → wróć\n"
            + "5) otwórz i zamknij drzwi kierowcy\n"
            + "6) włącz i wyłącz światła mijania\n"
            + "7) zadzwoń z iPhone'a (poczta głosowa) → rozłącz\n"
            + "8) CarPlay → ▲, ▼, głosowy → wróć\n"
            + "9) jeśli bezpiecznie: wsteczny na kilka sekund\n"
            + "Gotowe? „3. Zakończ”.";

    private void startNasluchu() {
        if (raportDiag.isEmpty() && Raport.AKCJE_PRODUCENTA.isEmpty()) { dopiszDiag("Najpierw zrób „1. Testy”."); return; }
        zakonczNasluch();
        if (tvLog != null && diagLog.length() == 0) tvLog.setText("");
        dopiszDiag("=== NASŁUCH 5 MIN – lista kroków po lewej ===");
        nasluch = Diagnostyka.nasluch(this, this::dopiszDiag);
        nasluchZywy = DiagDodatki.nasluchNaZywo(getApplicationContext(), s -> {
            dopiszDiag(s);
            if (s.startsWith("NA EKRANIE: com.carletter")) h.post(this::pokazNakladke);
        });
        nasluchDo = System.currentTimeMillis() + 300_000;
    }

    private void zakonczNasluch() {
        if (nasluch != null) { try { unregisterReceiver(nasluch); } catch (Throwable ignored) { } nasluch = null; }
        if (nasluchZywy != null) { nasluchZywy.run(); nasluchZywy = null; }
        if (nasluchDo > 0) {
            nasluchDo = 0;
            StringBuilder s = new StringBuilder("=== KONIEC NASŁUCHU. Powiadomienia z tego czasu: ===\n");
            synchronized (Sluchacz.DZIENNIK) { for (String x : Sluchacz.DZIENNIK) s.append("   ").append(x).append('\n'); }
            dopiszDiag(s.toString());
            dopiszDiag("Gotowe. Teraz „4. Test radia FM”, potem „5. Wyślij raport”.");
        }
    }

    private void wyslijRaport() {
        if (raportDiag.isEmpty()) { dopiszDiag("Najpierw zrób „1. Testy”."); return; }
        String muz = "\n=== MUZYKA TERAZ ===\nźródło: " + odt.pakiet() + ", tytuł: " + (odt.tytul().isEmpty() ? "-" : "jest") + ", okładka z BT: " + (odt.okladka() != null) + ", gra: " + odt.gra() + "\n";
        String naw = "Nawigacja Google: " + (Sluchacz.nawigacja != null ? String.join(" | ", Sluchacz.nawigacja) : "brak") + "\n";
        String poz = "GPS: " + (maFix ? "jest" : "brak") + ", kurs " + Math.round(kurs) + "°, prędkość " + Math.round(predkosc * 3.6f) + " km/h\n";
        serwer.raport = raportDiag + muz + naw + poz + "\n=== DZIENNIK (testy + nasłuch) ===\n" + diagLog;
        pokazQrRaportu();
        dopiszDiag("Raport gotowy do pobrania – zeskanuj kod po prawej.");
    }

    private void pokazQrRaportu() {
        if (ivQr == null) return;
        String ip = Serwer.adres();
        if (ip == null) { dopiszDiag("Radio nie ma sieci Wi-Fi – połącz z hotspotem iPhone'a."); return; }
        ivQr.setImageBitmap(kodQR("http://" + ip + ":" + Serwer.PORT + "/", 240));
        ivQr.setVisibility(View.VISIBLE);
    }

    // ================================================================== pomocnicze
    private Bitmap obraz(String plik) {
        synchronized (OBRAZY) {
            Bitmap b = OBRAZY.get(plik);
            if (b != null) return b;
            try (java.io.InputStream in = getAssets().open(plik)) { b = BitmapFactory.decodeStream(in); } catch (Throwable t) { return null; }
            if (OBRAZY.size() > 12) OBRAZY.clear();
            OBRAZY.put(plik, b);
            return b;
        }
    }

    private Bitmap kodQR(String t, int rozm) {
        try {
            BitMatrix mx = new QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, rozm, rozm);
            Bitmap b = Bitmap.createBitmap(rozm, rozm, Bitmap.Config.RGB_565);
            for (int x = 0; x < rozm; x++) for (int y = 0; y < rozm; y++) b.setPixel(x, y, mx.get(x, y) ? Color.BLACK : Color.WHITE);
            return b;
        } catch (Throwable e) { return null; }
    }

    private boolean zainstalowana(String pkg) {
        try { getPackageManager().getPackageInfo(pkg, 0); return true; } catch (Throwable t) { return false; }
    }

    private String nazwaAplikacji(String pkg) {
        try { return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString(); } catch (Throwable t) { return pkg; }
    }

    private boolean uruchomCicho(String pkg) {
        try {
            Intent i = getPackageManager().getLaunchIntentForPackage(pkg);
            if (i == null) return false;
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
            return true;
        } catch (Throwable t) { return false; }
    }

    private void uruchom(String pkg, String nazwa) { if (!uruchomCicho(pkg)) toast("Brak aplikacji: " + nazwa); }

    private boolean skladnik(String pkg, String klasa) {
        try { startActivity(new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName(pkg, klasa)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (Throwable t) { return false; }
    }

    private void korektor() {
        try { startActivity(new Intent("com.imotor.settings.SOUND_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return; } catch (ActivityNotFoundException | SecurityException ignored) { }
        uruchom("com.imotor.soundequalizer", "Korektor");
    }

    private void ekranFabryczny() {
        for (String pkg : new String[] { "com.imotor.launcher3", "com.android.launcher3" }) {
            try {
                Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (getPackageManager().resolveActivity(i, 0) != null) { startActivity(i); return; }
            } catch (Throwable ignored) { }
        }
        toast("Nie znalazłem ekranu fabrycznego");
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
