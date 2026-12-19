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
 * Lekka mapa z kafelków Esri (szara mapa „Canvas”, dane m.in. OpenStreetMap), północ u góry, strzałka w kolorze motywu.
 * Kafelki trzymane w pamięci i na dysku, więc po pierwszej jeździe okolica działa bez internetu.
 * (Do wersji 1.1 były kafelki CARTO – od grudnia 2026 wymagają klucza i pokazywały „API KEY REQUIRED”.)
 */
final class MapaView extends View {
    /** Podpis źródła mapy do rogu kafelka. */
    static String zrodlo(Context c) { return MapaOffline.jest(c) ? "© OpenMapTiles © OpenStreetMap" : "Esri, HERE, Garmin, © OpenStreetMap"; }

    private static final int Z = 16, T = 256;
    private static final LruCache<String, Bitmap> PAMIEC = new LruCache<>(48);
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
    private final Paint linia = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path droga = new Path();

    /** Trasa z mojej nawigacji (pary lon, lat) – przeliczona raz na piksele świata przy powiększeniu Z. null = brak. */
    private static volatile double[] trasaXY;
    static void trasa(double[] lonLat) {
        if (lonLat == null || lonLat.length < 4) { trasaXY = null; return; }
        double[] xy = new double[lonLat.length - (lonLat.length & 1)];
        for (int i = 0; i + 1 < lonLat.length; i += 2) { xy[i] = tx(lonLat[i], Z) * T; xy[i + 1] = ty(lonLat[i + 1], Z) * T; }
        trasaXY = xy;
    }
    static boolean maTrase() { return trasaXY != null; }

    MapaView(Context c, boolean ciemny, int akcent) {
        super(c);
        this.ciemny = ciemny; this.akcent = akcent;
        katalog = new File(c.getCacheDir(), ciemny ? "mapa2-c" : "mapa2-j");
        katalog.mkdirs();
        usunStare(c);
        tlo.setColor(ciemny ? 0xFF101112 : 0xFFEAEBEC);
        // szara mapa Esri jest jasnoszara (tło ~#474747) – przyciemniamy ją do czerni ekranu; jasną lekko schładzamy
        float[] mx = ciemny
                ? new float[] { 1.6f, 0, 0, 0, -97, 0, 1.6f, 0, 0, -96, 0, 0, 1.6f, 0, -94, 0, 0, 0, 1, 0 }
                : new float[] { 0.985f, 0, 0, 0, -1, 0, 0.985f, 0, 0, 0, 0, 0, 0.985f, 0, 3, 0, 0, 0, 1, 0 };
        p.setColorFilter(new android.graphics.ColorMatrixColorFilter(mx));
        strz.setColor(akcent);
        strzalka.moveTo(0, -16); strzalka.lineTo(12, 13); strzalka.lineTo(0, 6); strzalka.lineTo(-12, 13); strzalka.close();
    }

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
        this.lat = la; this.lon = lo;
        if (!Float.isNaN(kurs)) this.kurs = kurs;
        if (pierwsza || isShown()) invalidate();
    }

    private static double tx(double lon, int z) { return (lon + 180) / 360 * (1 << z); }
    private static double ty(double lat, int z) {
        double r = Math.toRadians(lat);
        return (1 - Math.log(Math.tan(r) + 1 / Math.cos(r)) / Math.PI) / 2 * (1 << z);
    }

    @Override protected void onDraw(Canvas c) {
        int w = getWidth(), hh = getHeight();
        c.drawRect(0, 0, w, hh, tlo);
        if (Double.isNaN(lat)) return;
        double fx = tx(lon, Z), fy = ty(lat, Z);
        float sx = w / 2f, sy = hh * 0.58f;                 // pozycja auta na ekranie
        int x0 = (int) Math.floor(fx - sx / T) - 0, x1 = (int) Math.floor(fx + (w - sx) / T);
        int y0 = (int) Math.floor(fy - sy / T), y1 = (int) Math.floor(fy + (hh - sy) / T);
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++) {
            Bitmap b = kafel(x, y);
            if (b == null) continue;
            float px = (float) (sx + (x - fx) * T), py = (float) (sy + (y - fy) * T);
            // kafle z mapy w radiu są RGB_565 i mają już kolory motywu; kafle Esri przyciemniamy filtrem
            c.drawBitmap(b, null, new android.graphics.RectF(px, py, px + T, py + T), b.getConfig() == Bitmap.Config.RGB_565 ? pOff : p);
        }
        rysujTrase(c, fx * T - sx, fy * T - sy, w, hh);
        c.save();
        c.translate(sx, sy);
        c.rotate(kurs);
        strz.setColor(ciemny ? Color.BLACK : Color.WHITE);
        strz.setStyle(Paint.Style.STROKE); strz.setStrokeWidth(6); strz.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(strzalka, strz);
        strz.setStyle(Paint.Style.FILL); strz.setColor(akcent);
        c.drawPath(strzalka, strz);
        c.restore();
    }

    private void rysujTrase(Canvas c, double ox, double oy, int w, int hh) {
        double[] t = trasaXY;
        if (t == null) return;
        droga.rewind();
        float px = 0, py = 0;
        boolean pin = false, pen = false;
        for (int i = 0; i + 1 < t.length; i += 2) {
            float x = (float) (t[i] - ox), y = (float) (t[i + 1] - oy);
            boolean in = x > -300 && x < w + 300 && y > -300 && y < hh + 300;
            if (in || pin) {
                if (!pen) { if (i > 0) droga.moveTo(px, py); else droga.moveTo(x, y); pen = true; }
                droga.lineTo(x, y);
            } else pen = false;
            px = x; py = y; pin = in;
        }
        linia.setStyle(Paint.Style.STROKE); linia.setStrokeCap(Paint.Cap.ROUND); linia.setStrokeJoin(Paint.Join.ROUND);
        linia.setStrokeWidth(13); linia.setColor(ciemny ? 0xE6000000 : 0xF2FFFFFF);
        c.drawPath(droga, linia);
        linia.setStrokeWidth(8); linia.setColor(akcent);
        c.drawPath(droga, linia);
    }

    private Bitmap kafel(int x, int y) {
        int n = 1 << Z;
        if (y < 0 || y >= n) return null;
        x = ((x % n) + n) % n;
        final Context ctx = getContext().getApplicationContext();
        final boolean off = MapaOffline.jest(ctx);
        String k = (off ? "o" : "") + (ciemny ? "c" : "j") + "/" + x + "/" + y;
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
                if (off) wynik = MapaOffline.kafel16(ctx, ciemny, fx, fy);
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
