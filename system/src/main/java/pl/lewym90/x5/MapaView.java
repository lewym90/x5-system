package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.View;

import java.io.File;
import java.io.FileOutputStream;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lekka mapa na kafelku Startu: mapa Polski z radia (bez internetu) albo kafle Esri (szara mapa „Canvas”).
 * Od 1.5 obraca się w kierunku jazdy – to, co przed autem, jest zawsze u góry, a strzałka auta patrzy w górę.
 * Obrót i przesuw są płynne (między pozycjami z GPS mapa jedzie sama), a nazwy ulic zawsze czyta się od lewej do prawej.
 * Kafelki trzymane w pamięci i na dysku, więc po pierwszej jeździe okolica działa bez internetu.
 */
final class MapaView extends View {
    /** Podpis źródła mapy do rogu kafelka. */
    static String zrodlo(Context c) { return MapaOffline.jest(c) ? "© OpenMapTiles © OpenStreetMap" : "Esri, HERE, Garmin, © OpenStreetMap"; }

    private static final int Z = 16, T = 256;
    private static final LruCache<String, Bitmap> PAMIEC = new LruCache<>(72);
    private static final ExecutorService POBIERANIE = Executors.newFixedThreadPool(2);
    private static final Set<String> W_TOKU = new HashSet<>();
    private static final java.util.Map<String, Long> BLAD = new java.util.HashMap<>();

    private final Handler h = new Handler(Looper.getMainLooper());
    private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint pOff = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);   // mapa z radia – już w kolorach motywu
    private final Paint strz = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tlo = new Paint();
    private final Path strzalka = new Path();
    private final File katalog;
    private final boolean ciemny;
    private final int akcent;
    private double lat = Double.NaN, lon;
    private float kurs = 0;
    // płynność: pokazywane położenie (piksele świata przy Z) i obrót mapy, doganiające GPS
    private double wx = Double.NaN, wy, odX, odY, doX, doY;
    private long tOd = 0, tDo = 1000, tKlatka = 0;
    private float obrot = Float.NaN;          // kierunek mapy w stopniach (0 = północ u góry)
    private final android.graphics.RectF prost = new android.graphics.RectF();
    private final Paint linia = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path droga = new Path();

    /** Trasa z mojej nawigacji (pary lon, lat) – przeliczona raz na piksele świata przy powiększeniu Z. null = brak. */
    private static volatile double[] trasaXY;
    private static volatile double[] trasaLL;   // ta sama trasa w stopniach (lon, lat…) – „W pobliżu” szuka po drodze
    static double[] trasaLonLat() { return trasaLL; }
    static void trasa(double[] lonLat) {
        if (lonLat == null || lonLat.length < 4) { trasaXY = null; trasaLL = null; return; }
        double[] xy = new double[lonLat.length - (lonLat.length & 1)];
        for (int i = 0; i + 1 < lonLat.length; i += 2) { xy[i] = tx(lonLat[i], Z) * T; xy[i + 1] = ty(lonLat[i + 1], Z) * T; }
        trasaXY = xy; trasaLL = java.util.Arrays.copyOf(lonLat, xy.length);
    }
    static boolean maTrase() { return trasaXY != null; }

    private final int paleta;           // MapaOffline.JASNA / CIEMNA / GRANAT
    private final boolean poswiata;     // trasa ze świeceniem (nowe wyglądy Startu)
    private final boolean ceramika;     // „Ceramika”: miedziana wstęga trasy i biały krążek auta z cieniem
    private float autoX = 0.5f, autoY = 0.70f;

    MapaView(Context c, boolean ciemny, int akcent) { this(c, MapaOffline.paleta(ciemny), akcent, false); }

    MapaView(Context c, int paleta, int akcent, boolean poswiata) {
        super(c);
        this.paleta = paleta; this.ciemny = paleta != MapaOffline.JASNA && paleta != MapaOffline.CERAMIKA; this.akcent = akcent; this.poswiata = poswiata;
        this.ceramika = paleta == MapaOffline.CERAMIKA || paleta == MapaOffline.CERAMIKA_NOC;
        katalog = new File(c.getCacheDir(), ciemny ? "mapa2-c" : "mapa2-j");
        katalog.mkdirs();
        usunStare(c);
        tlo.setColor(paleta == MapaOffline.GRANAT ? 0xFF0C111E : paleta == MapaOffline.CERAMIKA_NOC ? 0xFF2B2825 : paleta == MapaOffline.CERAMIKA ? 0xFFEBE8E4 : ciemny ? 0xFF101112 : 0xFFEAEBEC);
        // szara mapa Esri jest jasnoszara (tło ~#474747) – przyciemniamy ją do czerni ekranu; jasną lekko schładzamy; granat: ciemna i zabarwiona na niebiesko
        float[] mx = paleta == MapaOffline.GRANAT
                ? new float[] { 1.25f, 0, 0, 0, -78, 0, 1.4f, 0, 0, -80, 0, 0, 1.85f, 0, -92, 0, 0, 0, 1, 0 }
                : paleta == MapaOffline.CERAMIKA_NOC ? new float[] { 1.62f, 0, 0, 0, -82, 0, 1.6f, 0, 0, -86, 0, 0, 1.58f, 0, -92, 0, 0, 0, 1, 0 }
                : paleta == MapaOffline.CERAMIKA ? new float[] { 0.99f, 0, 0, 0, 2, 0, 0.985f, 0, 0, -1, 0, 0, 0.97f, 0, -4, 0, 0, 0, 1, 0 }
                : ciemny
                ? new float[] { 1.6f, 0, 0, 0, -97, 0, 1.6f, 0, 0, -96, 0, 0, 1.6f, 0, -94, 0, 0, 0, 1, 0 }
                : new float[] { 0.985f, 0, 0, 0, -1, 0, 0.985f, 0, 0, 0, 0, 0, 0.985f, 0, 3, 0, 0, 0, 1, 0 };
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(mx));
        strz.setColor(akcent);
        strzalka.moveTo(0, -16); strzalka.lineTo(12, 13); strzalka.lineTo(0, 6); strzalka.lineTo(-12, 13); strzalka.close();
        // przytrzymanie = zgłoś fotoradar; zwykłe stuknięcie idzie dalej do karty z mapą (jak dotąd)
        setOnLongClickListener(v -> { Runnable r = dlugie; if (r == null) return false; performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); r.run(); return true; });
        setOnClickListener(v -> { android.view.ViewParent pr = getParent(); while (pr instanceof View) { View pv = (View) pr; if (pv.hasOnClickListeners()) { pv.performClick(); return; } pr = pv.getParent(); } });
    }

    /** Przytrzymanie palca na mapie (od 1.10): „Zgłoś fotoradar” – ustawia Glowna. */
    static volatile Runnable dlugie;

    private static boolean posprzatane = false;
    /** Kafelki CARTO z wersji 1.1 (z napisem „API KEY REQUIRED”) – kasujemy raz. */
    private static void usunStare(Context c) {
        if (posprzatane) return;
        posprzatane = true;
        for (String n : new String[] { "mapa-c", "mapa-j" }) {
            File d = new File(c.getCacheDir(), n);
            File[] f = d.listFiles();
            if (f != null) for (File x : f) x.delete();
            d.delete();
        }
    }

    void pozycja(double la, double lo, float kurs) {
        boolean pierwsza = Double.isNaN(lat);
        boolean nowa = pierwsza || la != lat || lo != lon;
        this.lat = la; this.lon = lo;
        if (!Float.isNaN(kurs)) this.kurs = kurs;
        if (nowa) {
            double nx = tx(lo, Z) * T, ny = ty(la, Z) * T;
            long t = android.os.SystemClock.uptimeMillis();
            if (Double.isNaN(wx) || Math.hypot(nx - wx, ny - wy) > 600) { wx = nx; wy = ny; odX = doX = nx; odY = doY = ny; tOd = t; tDo = 1; }
            else { odX = wx; odY = wy; doX = nx; doY = ny; tDo = Math.max(250, Math.min(1500, t - tOd)); tOd = t; }   // jedzie od tego, co widać, do nowej pozycji w czasie między pozycjami
        }
        if (Float.isNaN(obrot)) obrot = this.kurs;
        if (pierwsza || isShown()) invalidate();
    }

    /** Gdzie na mapie stoi auto (ułamek szerokości i wysokości) – na pełnym ekranie przesunięte od paneli. */
    void auto(float fx, float fy) { autoX = fx; autoY = fy; invalidate(); }

    /** Do testów i zrzutów: od razu pokaż docelowe położenie i kierunek. */
    void bezAnimacji() { if (!Double.isNaN(doX)) { wx = doX; wy = doY; tDo = 1; } obrot = kurs; invalidate(); }

    private static float roznica(float a, float b) { float d = (b - a) % 360; if (d > 180) d -= 360; if (d < -180) d += 360; return d; }

    private static double tx(double lon, int z) { return (lon + 180) / 360 * (1 << z); }
    private static double ty(double lat, int z) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << z);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        c.drawRect(0, 0, w, hh, tlo);
        if (Double.isNaN(lat)) return;
        // 1. płynny przesuw i obrót
        long t = android.os.SystemClock.uptimeMillis();
        float k = tDo <= 1 ? 1f : Math.min(1f, (t - tOd) / (float) tDo);
        wx = odX + (doX - odX) * k; wy = odY + (doY - odY) * k;
        float dt = tKlatka == 0 ? 0.016f : Math.min(0.2f, (t - tKlatka) / 1000f);
        tKlatka = t;
        float d = roznica(obrot, kurs);
        obrot = Math.abs(d) < 0.3f ? kurs : obrot + d * (1f - (float) Math.exp(-dt / 0.45f));   // obrót dogania kierunek jazdy w ~1 s
        boolean ruch = k < 1f || obrot != kurs;
        // 2. mapa obrócona wokół auta; auto niżej, żeby było widać więcej drogi przed nim
        float sx = w * autoX, sy = hh * autoY;
        double ox = wx - sx, oy = wy - sy;            // świat → ekran (przed obrotem)
        float r = (float) Math.hypot(Math.max(sx, w - sx), Math.max(sy, hh - sy)) + 2;
        c.save();
        c.rotate(-obrot, sx, sy);
        int x0 = (int) Math.floor((wx - r) / T), x1 = (int) Math.floor((wx + r) / T);
        int y0 = (int) Math.floor((wy - r) / T), y1 = (int) Math.floor((wy + r) / T);
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) {
            float px = (float) (x * T - ox), py = (float) (y * T - oy);
            if (!wKole(px + T / 2f - sx, py + T / 2f - sy, r + T * 0.71f)) continue;
            Bitmap b = kafel(x, y);
            if (b == null) continue;
            prost.set(px, py, px + T, py + T);
            // kafle z mapy w radiu mają już kolory motywu; kafle Esri przyciemniamy filtrem
            c.drawBitmap(b, null, prost, MapaOffline.nasz(b) ? pOff : p);
        }
        // nazwy ulic (tylko mapa z radia) – nad kaflami, zawsze czytelne
        if (MapaOffline.jest(getContext())) {
            for (int x = x0 >> 2; x <= x1 >> 2; x++) for (int y = y0 >> 2; y <= y1 >> 2; y++) {
                float px = (float) (x * 4 * T - ox), py = (float) (y * 4 * T - oy);
                if (!wKole(px + 2 * T - sx, py + 2 * T - sy, r + T * 2.9f)) continue;
                java.util.List<MapaOffline.Napis> l = MapaOffline.napisyGotowe(x, y);
                if (l == null) { napisyWTle(x, y); continue; }
                MapaOffline.rysujNapisy(c, l, px, py, paleta, -obrot);
            }
        }
        rysujTrase(c, ox, oy, sx, sy, r);
        rysujStacje(c, ox, oy, sx, sy, r);
        rysujZagrozenia(c, ox, oy, sx, sy, r);
        c.restore();
        // 3. auto: strzałka zawsze w górę (mapa kręci się pod nią)
        if (ceramika) { krazek(c, sx, sy, roznica(obrot, kurs)); if (ruch && isShown()) postInvalidateDelayed(33); return; }
        c.save();
        c.translate(sx, sy);
        c.rotate(roznica(obrot, kurs));
        strz.setColor(ciemny ? Color.BLACK : Color.WHITE);
        strz.setStyle(Paint.Style.STROKE); strz.setStrokeWidth(6); strz.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(strzalka, strz);
        strz.setStyle(Paint.Style.FILL); strz.setColor(akcent);
        c.drawPath(strzalka, strz);
        c.restore();
        if (ruch && isShown()) postInvalidateDelayed(33);   // ~30 klatek na sekundę, tylko gdy mapa się przesuwa albo obraca
    }

    private static boolean wKole(float dx, float dy, float r) { return dx * dx + dy * dy <= r * r; }

    private static final Set<String> NAPISY_W_TOKU = new HashSet<>();
    private void napisyWTle(int x14, int y14) {
        final String k = x14 + "/" + y14;
        synchronized (NAPISY_W_TOKU) { if (!NAPISY_W_TOKU.add(k)) return; }
        final Context ctx = getContext().getApplicationContext();
        POBIERANIE.execute(() -> {
            try { MapaOffline.napisy14(ctx, x14, y14); } catch (Throwable ignored) { }
            synchronized (NAPISY_W_TOKU) { NAPISY_W_TOKU.remove(k); }
            h.post(this::invalidate);
        });
    }

    /** Fotoradary, kamery na czerwonym i końce odcinkowych pomiarów na mapie – zawsze „na stojąco” (od 1.10). */
    private final Paint zn = new Paint(Paint.ANTI_ALIAS_FLAG);
    private java.util.List<Zagrozenia.Punkt> blisko = new java.util.ArrayList<>();
    private double bliskoLat = Double.NaN, bliskoLon;
    private void rysujZagrozenia(Canvas c, double ox, double oy, float sx, float sy, float r) {
        if (!Zagrozenia.jest()) return;
        double mPx = 156543.03392 * Math.cos(Math.toRadians(lat)) / (1 << Z) * 256.0 / T;   // metry na piksel
        double prom = r * mPx + 100;
        if (Double.isNaN(bliskoLat) || Zagrozenia.odl(bliskoLat, bliskoLon, lat, lon) > 150) { blisko = Zagrozenia.wPoblizu(lat, lon, Math.min(6000, prom + 300)); bliskoLat = lat; bliskoLon = lon; }
        for (Zagrozenia.Punkt z : blisko) znaczek(c, tx(z.lon, Z) * T - ox, ty(z.lat, Z) * T - oy, sx, sy, r, z.typ == Zagrozenia.CZERWONE ? 'c' : z.typ == Zagrozenia.ODCINEK ? 'o' : 'f', z.limit);
        for (Zagrozenia.Odcinek s : Zagrozenia.odcinki()) {
            if (Zagrozenia.odl(lat, lon, s.aLat, s.aLon) < prom) znaczek(c, tx(s.aLon, Z) * T - ox, ty(s.aLat, Z) * T - oy, sx, sy, r, 'o', s.limit);
            if (Zagrozenia.odl(lat, lon, s.bLat, s.bLon) < prom) znaczek(c, tx(s.bLon, Z) * T - ox, ty(s.bLat, Z) * T - oy, sx, sy, r, 'o', s.limit);
        }
    }

    /** Stacje paliw (od 1.15): dystrybutor w kółku i nazwa pod spodem, „na stojąco”. Inne miejsca są w „W pobliżu”. */
    private java.util.List<Punkty.Punkt> stacje;
    private double stLat = Double.NaN, stLon;
    private void rysujStacje(Canvas c, double ox, double oy, float sx, float sy, float r) {
        if (stacje == null || Zagrozenia.odl(stLat, stLon, lat, lon) > 150) {
            double mPx = 156543.03392 * Math.cos(Math.toRadians(lat)) / (1 << Z) * 256.0 / T;
            stacje = Punkty.stacje(getContext(), lat, lon, Math.min(5000, r * mPx + 250), this::postInvalidate);
            stLat = lat; stLon = lon;
        }
        if (stacje == null) return;
        for (Punkty.Punkt s : stacje) {
            float x = (float) (tx(s.lon, Z) * T - ox), y = (float) (ty(s.lat, Z) * T - oy);
            if (!wKole(x - sx, y - sy, r)) continue;
            c.save(); c.translate(x, y); c.rotate(obrot);
            zn.setStyle(Paint.Style.FILL); zn.setColor(0x33000000); c.drawCircle(0, 1.5f, 15, zn);
            zn.setColor(0xFFFFFFFF); c.drawCircle(0, 0, 14.5f, zn);
            zn.setColor(0xFFE07A1F); c.drawCircle(0, 0, 12.5f, zn);
            zn.setStyle(Paint.Style.STROKE); zn.setStrokeWidth(1.7f); zn.setStrokeCap(Paint.Cap.ROUND); zn.setColor(0xFFFFFFFF);
            c.drawRect(-6, -6.5f, 1, 6.5f, zn);
            c.drawLine(1, 0, 3.5f, 0.8f, zn); c.drawLine(3.5f, 0.8f, 4, 4.5f, zn); c.drawLine(4, 4.5f, 6.3f, 4.2f, zn); c.drawLine(6.3f, 4.2f, 6.3f, -2, zn); c.drawLine(6.3f, -2, 3.8f, -4.6f, zn);
            zn.setStyle(Paint.Style.FILL); c.drawRect(-4.4f, -4.8f, -0.6f, -1.6f, zn);
            if (!s.nazwa.isEmpty()) {
                zn.setTypeface(Ui.J600); zn.setTextAlign(Paint.Align.CENTER); zn.setTextSize(14);
                zn.setStyle(Paint.Style.STROKE); zn.setStrokeWidth(3.5f); zn.setStrokeJoin(Paint.Join.ROUND); zn.setColor(ciemny ? 0xE6000000 : 0xF2FFFFFF);
                c.drawText(s.nazwa, 0, 29, zn);
                zn.setStyle(Paint.Style.FILL); zn.setColor(ciemny ? 0xFFF3C79B : 0xFF8A4A10); c.drawText(s.nazwa, 0, 29, zn);
            }
            c.restore();
        }
    }

    private void znaczek(Canvas c, double px, double py, float sx, float sy, float r, char typ, int limit) {
        float x = (float) px, y = (float) py;
        if (!wKole(x - sx, y - sy, r)) return;
        c.save();
        c.translate(x, y);
        c.rotate(obrot);   // mapa jest obrócona – znak stoi prosto
        float R = 17;
        zn.setStyle(Paint.Style.FILL);
        zn.setColor(0x40000000);
        c.drawCircle(0, 2, R + 1, zn);
        if (typ == 'c') {
            zn.setColor(0xFF242424);
            c.drawRoundRect(-8, -R, 8, R, 6, 6, zn);
            zn.setColor(0xFFFF3B30); c.drawCircle(0, -10, 4.5f, zn);
            zn.setColor(0xFF6A5A1E); c.drawCircle(0, 0, 4.5f, zn);
            zn.setColor(0xFF24552F); c.drawCircle(0, 10, 4.5f, zn);
        } else {
            zn.setColor(0xFFFFFFFF); c.drawCircle(0, 0, R, zn);
            zn.setStyle(Paint.Style.STROKE); zn.setStrokeWidth(4.5f); zn.setColor(typ == 'o' ? 0xFF1F6FE0 : 0xFFE0261E);
            c.drawCircle(0, 0, R - 2.5f, zn);
            zn.setStyle(Paint.Style.FILL); zn.setColor(0xFF111111);
            if (limit > 0) {
                zn.setTypeface(Ui.J600); zn.setTextAlign(Paint.Align.CENTER); zn.setTextSize(limit >= 100 ? 12.5f : 15);
                Paint.FontMetrics fm = zn.getFontMetrics();
                c.drawText(String.valueOf(limit), 0, -(fm.ascent + fm.descent) / 2f, zn);
            } else if (typ == 'o') {
                zn.setTypeface(Ui.J600); zn.setTextAlign(Paint.Align.CENTER); zn.setTextSize(11);
                c.drawText("OPP", 0, 4, zn);
            } else {
                c.drawRoundRect(-8, -4, 8, 6, 2, 2, zn); c.drawRect(-3, -7, 3, -4, zn);
                zn.setColor(0xFFFFFFFF); c.drawCircle(0, 1, 3, zn);
            }
        }
        c.restore();
    }

    private void rysujTrase(Canvas c, double ox, double oy, float sx, float sy, float r) {
        double[] t = trasaXY;
        if (t == null) return;
        droga.rewind();
        float px = 0, py = 0;
        boolean pin = false, pen = false;
        float rr = r + 300;
        for (int i = 0; i + 1 < t.length; i += 2) {
            float x = (float) (t[i] - ox), y = (float) (t[i + 1] - oy);
            boolean in = wKole(x - sx, y - sy, rr);
            if (in || pin) {
                if (!pen) { if (i > 0) droga.moveTo(px, py); else droga.moveTo(x, y); pen = true; }
                droga.lineTo(x, y);
            } else pen = false;
            px = x; py = y; pin = in;
        }
        linia.setStyle(Paint.Style.STROKE); linia.setStrokeCap(Paint.Cap.ROUND); linia.setStrokeJoin(Paint.Join.ROUND);
        if (poswiata) {   // świecenie: szerokie, przezroczyste pociągnięcia pod trasą (tanie, bez rozmywania)
            linia.setStrokeWidth(30); linia.setColor((akcent & 0xFFFFFF) | 0x1A000000); c.drawPath(droga, linia);
            linia.setStrokeWidth(20); linia.setColor((akcent & 0xFFFFFF) | 0x2E000000); c.drawPath(droga, linia);
        }
        if (ceramika) {   // miedziana wstęga: ciemniejsza obwódka z cieniem, miedź, jasny połysk na środku
            // cień bez rozmywania (setShadowLayer co klatkę zwalniał radio): dwa szersze, przezroczyste pociągnięcia przesunięte w dół
            c.save(); c.translate(0, 3);
            linia.setStrokeWidth(23); linia.setColor(ciemny ? 0x33000000 : 0x1A6E3E1A); c.drawPath(droga, linia);
            linia.setStrokeWidth(18); linia.setColor(ciemny ? 0x40000000 : 0x246E3E1A); c.drawPath(droga, linia);
            c.restore();
            linia.setStrokeWidth(15); linia.setColor(ciemny ? 0xFF7A4520 : 0xFF8A5228);
            c.drawPath(droga, linia);
            linia.setStrokeWidth(11); linia.setColor(akcent);
            c.drawPath(droga, linia);
            linia.setStrokeWidth(3); linia.setColor(0x40FFFFFF);
            c.drawPath(droga, linia);
            return;
        }
        linia.setStrokeWidth(13); linia.setColor(ciemny ? 0xE6000000 : 0xF2FFFFFF);
        c.drawPath(droga, linia);
        linia.setStrokeWidth(8); linia.setColor(akcent);
        c.drawPath(droga, linia);
    }

    /** „Ceramika”: auto jako biały (grafitowy nocą), wypukły krążek z cieniem i miedzianą strzałką. */
    private void krazek(Canvas c, float sx, float sy, float obr) {
        c.save();
        c.translate(sx, sy);
        strz.setStyle(Paint.Style.FILL);
        strz.setShader(null);
        int cien = ciemny ? 0x000000 : 0x3C2814;   // miękki cień z kilku kół (bez setShadowLayer)
        for (int i = 0; i < 4; i++) { strz.setColor(cien | ((ciemny ? 34 : 16) << 24)); c.drawCircle(0, 4, 38 - i * 2.5f, strz); }
        strz.setColor(ciemny ? 0xFF3A3532 : 0xFFFBF9F7);
        c.drawCircle(0, 0, 30, strz);
        strz.setStyle(Paint.Style.STROKE); strz.setStrokeWidth(2); strz.setColor(ciemny ? 0x80D18C55 : 0xFFFFFFFF);
        c.drawCircle(0, 0, 29, strz);
        c.rotate(obr);
        strz.setStyle(Paint.Style.FILL);
        strz.setShader(new android.graphics.LinearGradient(0, -18, 0, 16, ciemny ? 0xFFE3A46F : 0xFFC98B57, ciemny ? 0xFFB06A35 : 0xFF8F5326, android.graphics.Shader.TileMode.CLAMP));
        c.scale(1.15f, 1.15f);
        c.drawPath(strzalka, strz);
        strz.setShader(null);
        c.restore();
    }

    private Bitmap kafel(int x, int y) {
        int n = 1 << Z;
        if (y < 0 || y >= n) return null;
        x = ((x % n) + n) % n;
        final Context ctx = getContext().getApplicationContext();
        final boolean off = MapaOffline.jest(ctx);
        String k = (off ? "o" + paleta : (paleta == MapaOffline.GRANAT ? "c" : ciemny ? "c" : "j")) + "/" + x + "/" + y;
        Bitmap b = PAMIEC.get(k);
        if (b != null) return b;
        synchronized (W_TOKU) {
            if (W_TOKU.contains(k)) return null;
            Long b0 = BLAD.get(k);
            if (b0 != null && System.currentTimeMillis() - b0 < 30000) return null;
            W_TOKU.add(k);
        }
        final int fx = x, fy = y;
        POBIERANIE.execute(() -> {
            Bitmap wynik = null;
            File plik = new File(katalog, fx + "_" + fy + ".jpg");
            try {
                // najpierw mapa Polski w radiu (bez internetu); poza nią – kafle Esri z pamięci albo z sieci
                if (off) wynik = MapaOffline.kafel16(ctx, paleta, fx, fy);
                if (wynik == null && plik.exists()) wynik = BitmapFactory.decodeFile(plik.getPath());
                if (wynik == null) {
                    String styl = ciemny ? "World_Dark_Gray_Base" : "World_Light_Gray_Base";
                    byte[] d = Dane.pobierz("https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/" + styl + "/MapServer/tile/"
                            + Z + "/" + fy + "/" + fx, 10000);
                    wynik = BitmapFactory.decodeByteArray(d, 0, d.length);
                    if (wynik != null) try (FileOutputStream o = new FileOutputStream(plik)) { o.write(d); }
                }
            } catch (Throwable ignored) { }
            final Bitmap gotowy = wynik;
            synchronized (W_TOKU) { W_TOKU.remove(k); if (gotowy == null) BLAD.put(k, System.currentTimeMillis()); else BLAD.remove(k); }
            if (gotowy != null) { PAMIEC.put(k, gotowy); h.post(this::invalidate); }
        });
        return null;
    }
}
