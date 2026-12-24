package pl.lewym90.x5;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.location.Location;
import android.location.LocationManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.webkit.ConsoleMessage;
import android.webkit.GeolocationPermissions;
import android.webkit.JavascriptInterface;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Własna nawigacja właściciela (lewym90.github.io/nawigacja) wbudowana w X5 System.
 * Strona żyje cały czas w warstwie POD ekranem X5: gdy na wierzchu jest Start, dalej prowadzi i mówi,
 * a manewr, czas dojazdu i linię trasy wysyła do kafelka mapy (most „X5” ↔ js/x5.js w repo nawigacji).
 * Schowana warstwa ma przezroczystość 0 – system jej nie rysuje (nie obciąża radia), ale strona działa.
 */
final class Nawigacja {
    static final String ADRES = "https://lewym90.github.io/nawigacja/";

    /** Warstwa pod ekranem X5. Zakryta nie przyjmuje dotyku – stuknięcie w puste miejsce Startu nie trafi w mapę. */
    static final class Warstwa extends FrameLayout {
        boolean zakryta = true;
        Warstwa(Context c) { super(c); }
        @Override public boolean dispatchTouchEvent(MotionEvent e) { return !zakryta && super.dispatchTouchEvent(e); }
    }

    private final Glowna g;
    final Warstwa warstwa;
    WebView web;
    private TextView przycisk;
    private LinearLayout plansza;
    private TextView planszaTytul, planszaOpis, planszaGuzik;
    boolean widoczna = false;
    boolean gotowa = false;
    private String blad = null;
    private Location ostatnia;
    private long ostatniGps = 0;
    private final List<Runnable> poGotowosci = new ArrayList<>();
    Runnable zmiana;

    // prowadzenie (z mostu)
    boolean prowadzi = false, symulacja = false;
    String ikona = "", dyst = "", tekst = "", znak = "", eta = "", zostalo = "", czas = "", lim = "";
    /** Pasy ruchu przy manewrze: [aktywny 0/1, kąty strzałek…] na pas, null = brak; pasyMij = mijane skrzyżowanie. */
    int[][] pasy = null; boolean pasyMij = false;
    /** Długość trasy na początku prowadzenia (km) – do paska postępu na Starcie. */
    double kmStart = 0;
    /** Moje adresy i ostatnie cele z nawigacji: [nazwa, opis, lat, lon, rodzaj (home/work/other/recent)]. */
    final List<String[]> cele = new ArrayList<>();

    // głos telefonu
    private TextToSpeech tts;
    private boolean ttsGotowe = false;
    private int ttsJezyk = -99;
    final Glos glos;
    private String ttsMowi = null;   // numer wypowiedzi, która trwa (do oddania fokusu przy przerwaniu)

    // do raportu
    private long tUtworzenia = 0;
    long msStrona = -1, msGotowa = -1;
    int fixy, fixyWTle, manewry, manewryWTle, mowy, mowyWTle, bledyMowy, awarie, wczytania;
    String klatkiNa = "brak pomiaru", klatkiPod = "brak pomiaru", klatkiTlo = "brak pomiaru";
    private final ArrayDeque<String> konsola = new ArrayDeque<>();

    Nawigacja(Glowna g) {
        this.g = g;
        glos = new Glos(g);
        warstwa = new Warstwa(g);
        warstwa.setAlpha(0f);
    }

    // ================================================================== tworzenie strony
    @SuppressLint({ "SetJavaScriptEnabled", "AddJavascriptInterface" })
    void utworz() {
        if (web != null) return;
        tUtworzenia = SystemClock.elapsedRealtime();
        gotowa = false; blad = null;
        try {
            web = new WebView(g);
        } catch (Throwable t) {
            web = null;
            blad = "Brak przeglądarki systemowej (Android System WebView): " + t.getClass().getSimpleName();
            pokazPlansze();
            return;
        }
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setDatabaseEnabled(true);
        s.setGeolocationEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);
        s.setTextZoom(100);
        s.setUserAgentString(s.getUserAgentString() + " X5System/" + BuildConfig.VERSION_NAME);
        if (Build.VERSION.SDK_INT >= 26) web.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        web.setBackgroundColor(0xFF071426);
        web.setOverScrollMode(View.OVER_SCROLL_NEVER);
        web.addJavascriptInterface(new Most(), "X5");
        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onGeolocationPermissionsShowPrompt(String origin, GeolocationPermissions.Callback cb) { cb.invoke(origin, true, false); }
            @Override public boolean onConsoleMessage(ConsoleMessage cm) {
                if (cm.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    String src = cm.sourceId() == null ? "" : cm.sourceId().replaceAll("^.*/", "");
                    synchronized (konsola) { konsola.addLast(cm.message() + " (" + src + ":" + cm.lineNumber() + ")"); while (konsola.size() > 12) konsola.removeFirst(); }
                }
                return true;
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                Uri u = r.getUrl();
                if ("lewym90.github.io".equals(u.getHost())) return false;
                try { g.startActivity(new Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); } catch (Throwable ignored) { }
                return true;
            }
            @Override public void onPageFinished(WebView v, String url) {
                if (msStrona < 0) msStrona = SystemClock.elapsedRealtime() - tUtworzenia;
            }
            @Override public void onReceivedError(WebView v, WebResourceRequest r, WebResourceError e) {
                if (!r.isForMainFrame()) return;
                blad = "Brak połączenia z nawigacją (" + e.getDescription() + "). Włącz internet z iPhone'a (Hotspot).";
                gotowa = false;
                pokazPlansze();
            }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) {
                awarie++;
                g.dopiszDiag("NAWIGACJA: strona padła (" + (Build.VERSION.SDK_INT >= 26 && d.didCrash() ? "awaria" : "zamknięta przez system") + ") – wczytuję od nowa");
                g.h.post(() -> { zniszczWeb(); utworz(); });
                return true;
            }
        });
        warstwa.addView(web, 0, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        dodajPrzycisk();
        pokazPlansze();
        ttsStart();
        wczytania++;
        web.loadUrl(ADRES);
        // na wolnym radiu i słabym internecie: po 30 s pokaż, co jest nie tak, i daj „Spróbuj ponownie”
        g.h.postDelayed(() -> { if (web != null && !gotowa && blad == null) { blad = "Nawigacja wczytuje się bardzo długo. Sprawdź internet z iPhone'a (Hotspot)."; pokazPlansze(); } }, 30000);
    }

    private void zniszczWeb() {
        if (web == null) return;
        try { warstwa.removeView(web); web.stopLoading(); web.destroy(); } catch (Throwable ignored) { }
        web = null; gotowa = false;
    }

    void zniszcz() {
        zniszczWeb();
        if (tts != null) { try { tts.shutdown(); } catch (Throwable ignored) { } tts = null; }
        koniecMowy(ttsMowi);
        glos.zatrzymajGracz(false);
    }

    /** „Wczytaj od nowa”: kasuje zapamiętaną wersję strony (nie mapy i zdjęcia), żeby od razu wczytać najnowszą. */
    void odswiez() {
        if (web == null) { utworz(); return; }
        gotowa = false; blad = null; pokazPlansze();
        web.evaluateJavascript("(async()=>{try{for(const k of await caches.keys())if(k.startsWith('nav-v'))await caches.delete(k);"
                + "for(const r of await navigator.serviceWorker.getRegistrations())await r.unregister();}catch(e){}})()", v -> g.h.postDelayed(() -> {
                    if (web != null) { wczytania++; tUtworzenia = SystemClock.elapsedRealtime(); msStrona = -1; web.clearCache(false); web.loadUrl(ADRES); }
                }, 400));
    }

    // ================================================================== widok
    void pokaz(boolean tak) {
        widoczna = tak;
        if (tak) utworz();
        warstwa.zakryta = !tak;
        warstwa.setAlpha(tak ? 1f : 0f);
        if (web != null) {
            web.setFocusable(tak); web.setFocusableInTouchMode(tak);
            if (tak) web.requestFocus();
            else {
                web.clearFocus();
                try { ((InputMethodManager) g.getSystemService(Context.INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(web.getWindowToken(), 0); } catch (Throwable ignored) { }
            }
        }
        if (tak) { odswiezPrzycisk(); pokazPlansze(); }
        powiedzCzyPod();
    }

    /** Strona wie, że mapa jest schowana (pod Startem albo X5 w tle): wtedy kamera nie liczy się co klatkę. */
    void powiedzCzyPod() {
        if (web != null && gotowa) web.evaluateJavascript("window.__x5&&__x5.pod&&__x5.pod(" + !(widoczna && g.naWierzchu()) + ")", null);
    }

    /** Okrągły „X5” w prawym górnym rogu nawigacji – wraca na Start. Można go przeciągnąć (zapamiętuje miejsce). */
    @SuppressLint("ClickableViewAccessibility")
    private void dodajPrzycisk() {
        if (przycisk != null) return;
        przycisk = Ui.tekst(g, "X5", 25, 0xFFFFFFFF, Ui.J600);
        przycisk.setGravity(Gravity.CENTER);
        przycisk.setElevation(10);
        final int rozm = 66;
        SharedPreferences pr = Motyw.prefs(g);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(rozm, rozm);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.leftMargin = pr.getInt("nawi_x5_x", 1280 - 16 - rozm);
        lp.topMargin = pr.getInt("nawi_x5_y", 16);
        warstwa.addView(przycisk, lp);
        final float[] st = new float[4];
        final boolean[] ciagnie = { false };
        przycisk.setOnTouchListener((v, e) -> {
            FrameLayout.LayoutParams l = (FrameLayout.LayoutParams) v.getLayoutParams();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: st[0] = e.getRawX(); st[1] = e.getRawY(); st[2] = l.leftMargin; st[3] = l.topMargin; ciagnie[0] = false; v.setAlpha(0.8f); return true;
                case MotionEvent.ACTION_MOVE:
                    float dx = e.getRawX() - st[0], dy = e.getRawY() - st[1];
                    if (Math.abs(dx) + Math.abs(dy) > 14) ciagnie[0] = true;
                    if (ciagnie[0]) {
                        l.leftMargin = (int) Math.max(0, Math.min(warstwa.getWidth() - rozm, st[2] + dx));
                        l.topMargin = (int) Math.max(0, Math.min(warstwa.getHeight() - rozm, st[3] + dy));
                        v.setLayoutParams(l);
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setAlpha(1f);
                    if (ciagnie[0]) Motyw.prefs(g).edit().putInt("nawi_x5_x", l.leftMargin).putInt("nawi_x5_y", l.topMargin).apply();
                    else if (e.getActionMasked() == MotionEvent.ACTION_UP) g.wrocZNawigacji();
                    return true;
            }
            return false;
        });
        odswiezPrzycisk();
    }

    private void odswiezPrzycisk() {
        if (przycisk == null) return;
        GradientDrawable k = new GradientDrawable();
        k.setShape(GradientDrawable.OVAL);
        k.setColor(g.m.akcent);
        k.setStroke(3, 0xE6FFFFFF);
        przycisk.setBackground(k);
        przycisk.setTextColor(g.m.ciemny ? 0xFF111111 : 0xFFFFFFFF);
        przycisk.bringToFront();
    }

    /** Karta „Wczytuję…” albo błąd z przyciskiem „Spróbuj ponownie”. Znika, gdy strona zgłosi gotowość. */
    private void pokazPlansze() {
        boolean trzeba = web == null || !gotowa || blad != null;
        if (!trzeba) { if (plansza != null) plansza.setVisibility(View.GONE); return; }
        if (plansza == null) {
            plansza = Ui.pion(g, 14);
            plansza.setGravity(Gravity.CENTER_HORIZONTAL);
            plansza.setPadding(44, 34, 44, 34);
            plansza.setBackground(Ui.pelne(0xF20B1F38, 26, 0x4D74CFFF, 1));
            planszaTytul = Ui.tekst(g, "", 30, 0xFFF5FAFF, Ui.J500);
            planszaTytul.setGravity(Gravity.CENTER);
            plansza.addView(planszaTytul);
            planszaOpis = Ui.tekst(g, "", 20, 0xFFA9C2DA, Ui.J400);
            planszaOpis.setGravity(Gravity.CENTER); planszaOpis.setSingleLine(false); planszaOpis.setMaxLines(3); planszaOpis.setMaxWidth(640);
            plansza.addView(planszaOpis);
            planszaGuzik = Ui.tekst(g, "Spróbuj ponownie", 22, 0xFF04202C, Ui.J600);
            planszaGuzik.setGravity(Gravity.CENTER); planszaGuzik.setPadding(36, 0, 36, 0);
            planszaGuzik.setBackground(Ui.pelne(0xFF00D9FF, 30, 0, 0));
            planszaGuzik.setOnClickListener(v -> { blad = null; if (web == null) utworz(); else { gotowa = false; pokazPlansze(); wczytania++; tUtworzenia = SystemClock.elapsedRealtime(); msStrona = -1; web.loadUrl(ADRES); } });
            plansza.addView(planszaGuzik, Ui.lpM(Ui.WRAP, 62, 0, 10, 0, 0));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
            warstwa.addView(plansza, lp);
        }
        plansza.setVisibility(View.VISIBLE);
        if (blad != null) {
            planszaTytul.setText("Nawigacja się nie wczytała");
            planszaOpis.setText(blad);
            planszaGuzik.setVisibility(View.VISIBLE);
        } else {
            planszaTytul.setText("Wczytuję nawigację…");
            planszaOpis.setText("Pierwszy raz potrzebny jest internet. Potem większość działa z pamięci.");
            planszaGuzik.setVisibility(View.GONE);
        }
        plansza.bringToFront();
        if (przycisk != null) przycisk.bringToFront();
    }

    // ================================================================== GPS z radia → strona
    void pozycja(Location l) {
        if (l == null) return;
        boolean gps = LocationManager.GPS_PROVIDER.equals(l.getProvider());
        long t = SystemClock.elapsedRealtime();
        if (gps) ostatniGps = t;
        else if (t - ostatniGps < 10000) return;     // jest świeży GPS – przybliżona pozycja z sieci tylko by przeszkadzała
        ostatnia = l;
        if (web == null || !gotowa) return;
        float v = l.hasSpeed() ? l.getSpeed() : -1f;
        float kurs = l.hasBearing() && v > 0.8f ? l.getBearing() : -1f;
        String alt = l.hasAltitude() ? String.format(Locale.ROOT, "%.1f", l.getAltitude()) : "NaN";
        web.evaluateJavascript(String.format(Locale.ROOT, "window.__x5&&__x5.fix(%.7f,%.7f,%.1f,%.2f,%.1f,%s,%d)",
                l.getLatitude(), l.getLongitude(), l.hasAccuracy() ? l.getAccuracy() : -1f, v, kurs, alt, System.currentTimeMillis()), null);
        fixy++;
        if (!g.naWierzchu()) fixyWTle++;
    }

    // ================================================================== „Do domu”
    interface Wynik { void wynik(String w); }
    private Wynik wynikDomu;

    /** „Zostało 6,7 km” / „850 m” → kilometry (0, gdy nie da się odczytać). */
    static int[][] pasy(org.json.JSONArray a) {
        if (a == null || a.length() < 2) return null;
        try {
            int[][] w = new int[a.length()][];
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONArray l = a.getJSONArray(i);
                w[i] = new int[l.length()];
                for (int k = 0; k < l.length(); k++) w[i][k] = l.getInt(k);
            }
            return w;
        } catch (Exception e) { return null; }
    }

    static double km(String s) {
        if (s == null) return 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("([0-9]+(?:[.,][0-9]+)?)\\s*(km|m)\\b").matcher(s.replace('\u00a0', ' '));
        if (!m.find()) return 0;
        double v = Double.parseDouble(m.group(1).replace(',', '.'));
        return m.group(2).equals("m") ? v / 1000 : v;
    }

    /** Odległość do manewru w metrach z napisu („350 m”, „1,2 km”); -1 = nie wiadomo. */
    static int metry(String s) { double k = km(s); return k <= 0 ? -1 : (int) Math.round(k * 1000); }

    /** Prowadź do miejsca z listy celów (stuknięcie na Starcie). */
    void jedz(double lat, double lon, String nazwa, String opis, Wynik w) {
        utworz();
        Runnable r = () -> {
            wynikDomu = w;
            web.evaluateJavascript("window.__x5&&__x5.jedz?__x5.jedz(" + String.format(Locale.ROOT, "%.7f,%.7f", lat, lon) + "," + JSONObject.quote(nazwa) + "," + JSONObject.quote(opis)
                    + ").then(r=>X5.wynik('dom',String(r)),e=>X5.wynik('dom','blad')):X5.wynik('dom','stara')", null);
        };
        if (gotowa && web != null) r.run(); else poGotowosci.add(r);
    }

    /** Miejsce z „W pobliżu”: w prowadzeniu postój po drodze (cel zostaje), bez prowadzenia zwykły cel. */
    void zajedz(double lat, double lon, String nazwa, String opis, Wynik w) {
        utworz();
        Runnable r = () -> {
            wynikDomu = w;
            web.evaluateJavascript("window.__x5&&(__x5.zajedz||__x5.jedz)?(__x5.zajedz||__x5.jedz)(" + String.format(Locale.ROOT, "%.7f,%.7f", lat, lon) + "," + JSONObject.quote(nazwa) + "," + JSONObject.quote(opis)
                    + ").then(r=>X5.wynik('dom',String(r)),e=>X5.wynik('dom','blad')):X5.wynik('dom','stara')", null);
        };
        if (gotowa && web != null) r.run(); else poGotowosci.add(r);
    }

    /** Zdanie dowolnymi słowami do nawigacji („omiń korki”, „zjadłbym coś po drodze”). Odpowiedź do powiedzenia: "" = nic, null = nie zrozumiała. */
    private final java.util.Map<String, Wynik> polecenia = new java.util.HashMap<>();
    private int nrPolecenia = 0;
    void polecenie(String tekst, Wynik w) {
        utworz();
        final String id = "p" + (++nrPolecenia);
        polecenia.put(id, w);
        Runnable r = () -> web.evaluateJavascript("window.__x5&&__x5.polecenie?__x5.polecenie('" + id + "'," + JSONObject.quote(tekst) + "):X5.odpowiedz('" + id + "','null')", null);
        if (gotowa && web != null) r.run(); else poGotowosci.add(r);
        g.h.postDelayed(() -> { Wynik x = polecenia.remove(id); if (x != null) x.wynik(null); }, 25000);
    }

    /** Trasa po swojemu (przez miasto, drogą, omijając). zapas = to samo zdaniem, dla starszej strony nawigacji. */
    void trasa(String json, String zapas, Wynik w) {
        utworz();
        final String id = "p" + (++nrPolecenia);
        polecenia.put(id, w);
        Runnable r = () -> web.evaluateJavascript("window.__x5&&__x5.trasa?__x5.trasa('" + id + "'," + JSONObject.quote(json) + "):window.__x5&&__x5.polecenie?__x5.polecenie('" + id + "'," + JSONObject.quote(zapas) + "):X5.odpowiedz('" + id + "','null')", null);
        if (gotowa && web != null) r.run(); else poGotowosci.add(r);
        g.h.postDelayed(() -> { Wynik x = polecenia.remove(id); if (x != null) x.wynik(null); }, 45000);     // układanie długiej trasy potrafi potrwać
    }

    /** Wyszukiwanie w nawigacji: z adresem (np. miejsce z Kalendarza) albo puste („Dokąd jedziemy?”). */
    void szukaj(String tekst) {
        utworz();
        Runnable r = () -> web.evaluateJavascript("window.__x5&&__x5.szukaj&&__x5.szukaj(" + JSONObject.quote(tekst == null ? "" : tekst) + ")", null);
        if (gotowa && web != null) g.h.postDelayed(r, 150); else poGotowosci.add(r);
    }

    void doDomu(double lat, double lon, Wynik w) {
        utworz();
        Runnable r = () -> {
            wynikDomu = w;
            String a = Double.isNaN(lat) ? "NaN" : String.format(Locale.ROOT, "%.7f", lat), b = Double.isNaN(lon) ? "NaN" : String.format(Locale.ROOT, "%.7f", lon);
            web.evaluateJavascript("window.__x5&&__x5.home?__x5.home(" + a + "," + b + ").then(r=>X5.wynik('dom',String(r)),e=>X5.wynik('dom','blad')):X5.wynik('dom','stara')", null);
        };
        if (gotowa && web != null) r.run(); else poGotowosci.add(r);
    }

    // ================================================================== głos telefonu (syntezator Androida)
    private void ttsStart() {
        if (tts != null) return;
        try {
            tts = new TextToSpeech(g.getApplicationContext(), st -> g.h.post(() -> {
                if (tts == null) return;
                ttsGotowe = st == TextToSpeech.SUCCESS;
                if (!ttsGotowe) return;
                try {
                    ttsJezyk = tts.setLanguage(new Locale("pl", "PL"));
                    tts.setAudioAttributes(Glos.atrybuty());
                } catch (Throwable ignored) { }
                tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String id) { g.h.post(() -> zdarzenieMowy(id, "start")); }
                    @Override public void onDone(String id) { g.h.post(() -> { koniecMowy(id); zdarzenieMowy(id, "end"); }); }
                    @Override public void onError(String id) { g.h.post(() -> { koniecMowy(id); bledyMowy++; zdarzenieMowy(id, "error"); }); }
                    @Override public void onStop(String id, boolean przerwane) { g.h.post(() -> koniecMowy(id)); }
                });
            }));
        } catch (Throwable t) { tts = null; }
    }

    private void mowTeraz(String id, String t, float tempo, float ton, float glosnosc) {
        if (tts == null || !ttsGotowe) { bledyMowy++; zdarzenieMowy(id, "error"); return; }
        mowy++;
        if (!g.naWierzchu()) mowyWTle++;
        koniecMowy(ttsMowi);          // QUEUE_FLUSH przerywa poprzednią
        glos.zatrzymajGracz(true);
        ttsMowi = id;
        glos.zacznij();
        try {
            tts.setSpeechRate(Math.max(0.5f, Math.min(2f, tempo)));
            tts.setPitch(Math.max(0.5f, Math.min(2f, ton)));
            Bundle b = new Bundle();
            b.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, Math.max(0f, Math.min(1f, glosnosc)) * Glosnosci.mnoznik(g));
            if (ttsSesja == 0) ttsSesja = ((android.media.AudioManager) g.getSystemService(android.content.Context.AUDIO_SERVICE)).generateAudioSessionId();
            if (ttsSesja > 0) b.putInt(TextToSpeech.Engine.KEY_PARAM_SESSION_ID, ttsSesja);
            Glosnosci.zwolnij(ttsWzm); ttsWzm = Glosnosci.wzmacniacz(g, ttsSesja);
            if (tts.speak(t, TextToSpeech.QUEUE_FLUSH, b, id) != TextToSpeech.SUCCESS) { koniecMowy(id); bledyMowy++; zdarzenieMowy(id, "error"); }
        } catch (Throwable e) { koniecMowy(id); bledyMowy++; zdarzenieMowy(id, "error"); }
    }

    /** Komunikat X5 System (SMS z iPhone'a) głosem telefonu – ze ściszeniem muzyki jak wskazówka nawigacji. */
    private int ttsSesja = 0; private android.media.audiofx.LoudnessEnhancer ttsWzm;
    void powiedz(String t) {
        ttsStart();
        if (tts == null) return;
        if (ttsGotowe) mowTeraz("wiadomosc", t, 1f, 1f, 1f);
        else g.h.postDelayed(() -> { if (ttsGotowe) mowTeraz("wiadomosc", t, 1f, 1f, 1f); }, 2000);
    }

    private void zdarzenieMowy(String id, String typ) {
        if (web == null || id == null) return;
        String nr = id.replaceAll("[^0-9]", "");
        if (nr.isEmpty()) return;
        web.evaluateJavascript("window.__x5&&__x5.ttsEv('" + nr + "','" + typ + "')", null);
    }

    /** Koniec wypowiedzi głosu telefonu: oddaje fokus tylko raz na wypowiedź. */
    private void koniecMowy(String id) {
        if (id == null || !id.equals(ttsMowi)) return;
        ttsMowi = null;
        glos.skoncz();
    }

    /** Nagranie Marka albo Zofii (albo sygnał) ze strony: gra Android, nie WebView. */
    private void grajNagranie(String id, String dane) {
        if (tts != null && ttsMowi != null) { try { tts.stop(); } catch (Throwable ignored) { } koniecMowy(ttsMowi); }
        mowy++;
        if (!g.naWierzchu()) mowyWTle++;
        final String nr = id.replaceAll("[^A-Za-z0-9]", "");
        if (web != null) web.evaluateJavascript("window.__x5&&__x5.grajEv&&__x5.grajEv('" + nr + "','start')", null);
        glos.graj(nr, dane, ok -> {
            if (!ok) bledyMowy++;
            if (web != null) web.evaluateJavascript("window.__x5&&__x5.grajEv&&__x5.grajEv('" + nr + "','" + (ok ? "end" : "error") + "')", null);
        });
    }

    /** Próbka z ustawień: jeden komunikat głosem telefonu, tak jak w czasie jazdy. */
    void probka() {
        ttsStart();
        g.h.postDelayed(() -> mowTeraz("9999", "Za trzysta metrów skręć w prawo w ulicę Nadbystrzycką.", 1f, 1f, 1f), tts != null && ttsGotowe ? 0 : 1500);
    }

    // ================================================================== most: strona → X5 System
    private final class Most {
        @JavascriptInterface public void gotowe(String wersja) {
            g.h.post(() -> {
                gotowa = true; blad = null;
                msGotowa = SystemClock.elapsedRealtime() - tUtworzenia;
                g.dopiszDiag("NAWIGACJA: gotowa po " + msGotowa + " ms (most " + wersja + ")");
                pokazPlansze();
                powiedzCzyPod();
                if (ostatnia != null) pozycja(ostatnia);
                List<Runnable> r = new ArrayList<>(poGotowosci);
                poGotowosci.clear();
                for (Runnable x : r) x.run();
            });
        }

        @JavascriptInterface public void manewr(String json) {
            g.h.post(() -> {
                try {
                    JSONObject o = new JSONObject(json);
                    boolean byl = prowadzi;
                    prowadzi = o.optBoolean("on");
                    symulacja = o.optBoolean("sym");
                    pasy = pasy(o.optJSONArray("pasy")); pasyMij = o.optInt("pasyMij", 0) == 1;
                    ikona = o.optString("ikona"); dyst = o.optString("dyst"); tekst = o.optString("tekst"); znak = o.optString("znak");
                    eta = o.optString("eta"); zostalo = o.optString("zostalo"); czas = o.optString("czas"); lim = o.optString("lim");
                    double km = km(zostalo);
                    if (prowadzi && (!byl || km > kmStart)) kmStart = km;
                    if (!prowadzi) { ikona = dyst = tekst = znak = eta = zostalo = czas = lim = ""; kmStart = 0; pasy = null; MapaView.trasa(null); }
                    manewry++;
                    if (!g.naWierzchu()) manewryWTle++;
                } catch (Throwable ignored) { }
                if (zmiana != null) zmiana.run();
            });
        }

        @JavascriptInterface public void cele(String json) {
            List<String[]> l = new ArrayList<>();
            try {
                JSONArray a = new JSONArray(json);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    l.add(new String[] { o.optString("main"), o.optString("sub"), String.valueOf(o.optDouble("lat")), String.valueOf(o.optDouble("lng")), o.optString("kind") });
                }
            } catch (Throwable ignored) { }
            g.h.post(() -> { cele.clear(); cele.addAll(l); if (zmiana != null) zmiana.run(); });
        }

        @JavascriptInterface public void trasa(String json) {
            double[] t = null;
            try {
                if (json != null && !json.isEmpty()) {
                    JSONArray a = new JSONArray(json);
                    t = new double[a.length()];
                    for (int i = 0; i < t.length; i++) t[i] = a.getDouble(i);
                }
            } catch (Throwable ignored) { t = null; }
            final double[] tt = t;
            g.h.post(() -> { MapaView.trasa(tt); if (zmiana != null) zmiana.run(); });
        }

        @JavascriptInterface public void mow(String id, String t, float tempo, float ton, float glosnosc) {
            g.h.post(() -> mowTeraz(id, t, tempo, ton, glosnosc));
        }

        @JavascriptInterface public void ucisz() {
            g.h.post(() -> { if (tts != null) try { tts.stop(); } catch (Throwable ignored) { } koniecMowy(ttsMowi); glos.zatrzymajGracz(false); });
        }

        @JavascriptInterface public void graj(String id, String dane) {
            if (id == null || dane == null) return;
            g.h.post(() -> grajNagranie(id, dane));
        }

        @JavascriptInterface public void klatki(int fps, int maks, boolean ukryta) {
            g.h.post(() -> {
                String s = fps + " kl./s, najdłuższa przerwa " + maks + " ms" + (ukryta ? " (strona ukryta)" : "");
                if (widoczna && g.naWierzchu()) klatkiNa = s;
                else if (g.naWierzchu()) klatkiPod = s;
                else klatkiTlo = s;
            });
        }

        @JavascriptInterface public void odpowiedz(String id, String json) {
            String t = null;
            try { if (json != null && !json.equals("null")) t = new JSONArray("[" + json + "]").getString(0); } catch (Throwable ignored) { }
            final String o = t;
            g.h.post(() -> { Wynik x = polecenia.remove(id); if (x != null) x.wynik(o); });
        }

        @JavascriptInterface public void wynik(String co, String w) {
            g.h.post(() -> { if ("dom".equals(co) && wynikDomu != null) { Wynik x = wynikDomu; wynikDomu = null; x.wynik(w); } });
        }
    }

    // ================================================================== opis do kafelka, powiadomienia i raportu
    /** Krótki tekst do powiadomienia: „300 m · Skręć w prawo · przyjazd 14:13”. */
    String krotko() {
        StringBuilder s = new StringBuilder();
        if (!dyst.isEmpty()) s.append(dyst);
        if (!tekst.isEmpty()) s.append(s.length() > 0 ? " · " : "").append(tekst);
        if (!eta.isEmpty()) s.append(s.length() > 0 ? " · " : "").append("przyjazd ").append(eta);
        return s.length() == 0 ? "Nawigacja prowadzi" : s.toString();
    }

    String opis() {
        StringBuilder s = new StringBuilder("\n=== MOJA NAWIGACJA (strona w X5 System) ===\n");
        String wv = "?";
        try { if (Build.VERSION.SDK_INT >= 26 && WebView.getCurrentWebViewPackage() != null) wv = WebView.getCurrentWebViewPackage().packageName + " " + WebView.getCurrentWebViewPackage().versionName; } catch (Throwable ignored) { }
        s.append("Przeglądarka: ").append(wv).append('\n');
        s.append("Strona: ").append(web == null ? "nie otwarta" : gotowa ? "gotowa" : "wczytuje się").append(", wczytań ").append(wczytania)
                .append(", wczytanie ").append(msStrona < 0 ? "-" : msStrona + " ms").append(", gotowa po ").append(msGotowa < 0 ? "-" : msGotowa + " ms")
                .append(", awarie ").append(awarie).append(blad == null ? "" : ", błąd: " + blad).append('\n');
        s.append("Prowadzi: ").append(prowadzi ? (symulacja ? "tak (symulacja)" : "tak") + " – " + krotko() : "nie").append('\n');
        s.append("GPS do nawigacji: ").append(fixy).append(" pozycji (gdy X5 w tle: ").append(fixyWTle).append(")\n");
        s.append("Wskazówki do kafelka: ").append(manewry).append(" (gdy X5 w tle: ").append(manewryWTle).append(")\n");
        s.append("Głos telefonu: ").append(tts == null ? "brak" : ttsGotowe ? "gotowy" : "nie wystartował").append(", polski: ")
                .append(ttsJezyk == -99 ? "?" : ttsJezyk >= 0 ? "jest" : ttsJezyk == TextToSpeech.LANG_MISSING_DATA ? "brak danych" : "brak").append(", wypowiedzi ")
                .append(mowy).append(" (w tle ").append(mowyWTle).append("), błędy ").append(bledyMowy).append('\n');
        s.append(glos.opis());
        s.append("Płynność mapy: na wierzchu ").append(klatkiNa).append("; pod Startem ").append(klatkiPod).append("; X5 w tle ").append(klatkiTlo).append('\n');
        synchronized (konsola) { if (!konsola.isEmpty()) { s.append("Błędy strony:\n"); for (String x : konsola) s.append("   ").append(x).append('\n'); } }
        return s.toString();
    }
}
