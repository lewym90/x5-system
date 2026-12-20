package pl.lewym90.x5;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.LruCache;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Mapa Polski bez internetu dla kafelka mapy na Starcie.
 * Plik polska.mbtiles (kafle wektorowe OpenMapTiles, poziom 14, bez napisów) leży w pamięci radia;
 * X5 sam rysuje z niego szarą mapę w stylu dotychczasowej (woda, lasy, parki, zabudowa, budynki, drogi, tory).
 * Jeden kafel 14 = 4×4 kafle 16, które pokazuje MapaView – rysujemy go raz do obrazka 1024×1024 i kroimy.
 */
final class MapaOffline {
    static final String ADRES_PLIKU = "https://github.com/lewym90/x5-system/releases/download/mapa-polska/polska.mbtiles";
    static final String ADRES_OPISU = "https://github.com/lewym90/x5-system/releases/download/mapa-polska/mapa.json";

    private static SQLiteDatabase db;
    private static String otwarta;
    private static long sprawdzono = 0;
    private static final LruCache<String, Bitmap> KAFLE16 = new LruCache<>(96);   // 96 × 256 KB = 24 MB
    /** Kafle narysowane z mapy w radiu (MapaView rysuje je bez filtra przyciemniającego, który dostają kafle Esri). */
    private static final java.util.Set<Bitmap> NASZE = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>()));
    static boolean nasz(Bitmap b) { return NASZE.contains(b); }

    private MapaOffline() {}

    static File katalog(Context c) {
        Context a = c.getApplicationContext() != null ? c.getApplicationContext() : c;
        File d = a.getExternalFilesDir("mapy");
        if (d == null) d = new File(c.getFilesDir(), "mapy");
        d.mkdirs();
        return d;
    }

    static File plik(Context c) { return new File(katalog(c), "polska.mbtiles"); }

    /** Czy mapa jest w radiu i da się ją otworzyć. Sprawdzane najczęściej co 5 s (plik może się właśnie pobierać). */
    static synchronized boolean jest(Context c) {
        File f = plik(c);
        if (db != null && f.getPath().equals(otwarta) && f.exists()) return true;
        long t = System.currentTimeMillis();
        if (db == null && t - sprawdzono < 5000) return false;
        sprawdzono = t;
        zamknij();
        if (!f.exists() || f.length() < 1024) return false;
        try {
            db = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            otwarta = f.getPath();
            return true;
        } catch (Throwable e) { db = null; return false; }
    }

    /** Plik mapy właśnie się pojawił albo zniknął – sprawdź od razu, bez czekania 5 s. */
    static synchronized void odswiez() { zamknij(); sprawdzono = 0; }

    static synchronized void zamknij() {
        if (db != null) try { db.close(); } catch (Throwable ignored) { }
        db = null; otwarta = null;
        KAFLE16.evictAll();
    }

    /** Liczba kafli i opis z pliku – do Ustawień. */
    static synchronized String opis(Context c) {
        if (!jest(c)) return "";
        try (Cursor k = db.rawQuery("select value from metadata where name='x5_wersja' or name='description' limit 1", null)) {
            return k.moveToFirst() ? k.getString(0) : "";
        } catch (Throwable e) { return ""; }
    }

    private static synchronized byte[] surowy14(int x, int y) {
        if (db == null) return null;
        int tms = (1 << 14) - 1 - y;
        try (Cursor k = db.rawQuery("select tile_data from tiles where zoom_level=14 and tile_column=? and tile_row=?",
                new String[] { String.valueOf(x), String.valueOf(tms) })) {
            return k.moveToFirst() ? k.getBlob(0) : null;
        } catch (Throwable e) { return null; }
    }

    /** Surowy kafel 14 (wektorowy) – do dróg przed autem (fotoradary); null = brak mapy albo kafla. */
    static byte[] kafel14(Context c, int x, int y) { if (!jest(c)) return null; return surowy14(x, y); }

    /** Kafel 256×256 poziomu 16 (jak w MapaView). null = poza mapą (np. za granicą) – wtedy MapaView bierze mapę z internetu.
     *  Jeden kafel 14 rysuje się raz i od razu tnie na 16 kafli 16 – mapa obrócona w kierunku jazdy potrzebuje ich więcej naraz. */
    static Bitmap kafel16(Context c, int paleta, int x16, int y16) {
        if (!jest(c)) return null;
        String k16 = paleta + ":" + x16 + "/" + y16;
        Bitmap b = KAFLE16.get(k16);
        if (b != null) return b;
        int x14 = x16 >> 2, y14 = y16 >> 2;
        synchronized (MapaOffline.class) {
            b = KAFLE16.get(k16);
            if (b != null) return b;
            byte[] d = surowy14(x14, y14);
            if (d == null) return null;
            Bitmap duzy;
            try {
                List<Mvt.Cecha> cechy = Mvt.czytaj(d);
                duzy = rysujBezNapisow(cechy, paleta);
                if (NAPISY.get(x14 + "/" + y14) == null) NAPISY.put(x14 + "/" + y14, napisy(cechy));
            } catch (Throwable e) { return null; }
            for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) {
                Bitmap t = Bitmap.createBitmap(duzy, i * 256, j * 256, 256, 256);
                NASZE.add(t);
                KAFLE16.put(paleta + ":" + ((x14 << 2) + i) + "/" + ((y14 << 2) + j), t);
            }
            duzy.recycle();
            return KAFLE16.get(k16);
        }
    }

    // ================================================================== rysowanie (styl jak szara mapa Esri „Canvas”)
    private static final int ROZM = 1024;

    static final int JASNA = 0, CIEMNA = 1, GRANAT = 2, CERAMIKA = 3, CERAMIKA_NOC = 4;
    static int paleta(boolean ciemny) { return ciemny ? CIEMNA : JASNA; }

    private static final class Styl {
        int tlo, las, trawa, mokradlo, piasek, zabudowa, przemysl, cmentarz, woda, budynek, budynekObrys,
                obrys, drobna, srednia, glowna, autostrada, obrysGlowna, sciezka, tory, napis, poswiata;
        /** „Ceramika”: budynki jak bryły (cień, ściana, dach) i drzewa w parkach i lasach. */
        boolean bryly; int sciana, cien; int[] drzewa;
        /** p: 0 = jasna, 1 = ciemna (szara jak Esri), 2 = granatowa (Start „Mapa w tle” i „Nastrój”), 3 = ciemna brązowa (zapas). */
        Styl(int p) {
            if (p == CERAMIKA || p == CERAMIKA_NOC) {
                boolean n = p == CERAMIKA_NOC;
                bryly = true;
                tlo = n ? 0xFF2B2825 : 0xFFEBE8E4; las = n ? 0xFF2C3428 : 0xFFDCE6D3; trawa = n ? 0xFF2F3529 : 0xFFE0E8D8; mokradlo = n ? 0xFF2D3330 : 0xFFDDE6DE;
                piasek = n ? 0xFF302C27 : 0xFFEDE6DA; zabudowa = n ? 0xFF2D2A27 : 0xFFE9E5E1; przemysl = n ? 0xFF2F2B28 : 0xFFE6E2DE; cmentarz = n ? 0xFF2D3329 : 0xFFDDE5D5;
                woda = n ? 0xFF27313A : 0xFFD3DFE7;
                budynek = n ? 0xFF48433E : 0xFFF7F4F0; budynekObrys = n ? 0x1FFFF0E1 : 0xFFFFFFFF; sciana = n ? 0xFF201D1B : 0xFFD2CBC3; cien = n ? 0x8C000000 : 0x546E5A46;
                obrys = n ? 0xFF221F1D : 0xFFD9D4CE; drobna = n ? 0xFF45403B : 0xFFFFFFFF; srednia = n ? 0xFF4B4540 : 0xFFFFFFFF; glowna = n ? 0xFF544E48 : 0xFFFFFFFF;
                autostrada = n ? 0xFF5D5751 : 0xFFFFFFFF; obrysGlowna = n ? 0xFF1C1917 : 0xFFCEC6BE;
                sciezka = n ? 0xFF3A3632 : 0xFFD6D0C9; tory = n ? 0xFF403B37 : 0xFFC9C2BB; napis = n ? 0xFFB8AFA5 : 0xFF6A625B; poswiata = n ? 0xFF2B2825 : 0xFFF8F6F3;
                drzewa = n ? new int[] { 0xFF3D5734, 0xFF31472A, 0xFF587A4C } : new int[] { 0xFF93C080, 0xFF72A561, 0xFFB8D8A6 };
            } else if (p == GRANAT) {
                tlo = 0xFF0C111E; las = 0xFF0D1820; trawa = 0xFF0E1A22; mokradlo = 0xFF0D1922; piasek = 0xFF13161C;
                zabudowa = 0xFF101726; przemysl = 0xFF121828; cmentarz = 0xFF0F1A20; woda = 0xFF0A1A33;
                budynek = 0xFF1A2337; budynekObrys = 0xFF222C43;
                obrys = 0xFF070A12; drobna = 0xFF2F3B56; srednia = 0xFF384660; glowna = 0xFF43536F; autostrada = 0xFF506283; obrysGlowna = 0xFF05070D;
                sciezka = 0xFF27314B; tory = 0xFF2C3651; napis = 0xFF8E9BB5; poswiata = 0xFF0C111E;
            } else if (p == CIEMNA) {
                tlo = 0xFF16171A; las = 0xFF181E1B; trawa = 0xFF181E1A; mokradlo = 0xFF171D1D; piasek = 0xFF1C1C1A;
                zabudowa = 0xFF1A1B1E; przemysl = 0xFF1C1C20; cmentarz = 0xFF191D1A; woda = 0xFF0E1C27;
                budynek = 0xFF222428; budynekObrys = 0xFF2A2B30;
                obrys = 0xFF0D0E10; drobna = 0xFF33353B; srednia = 0xFF3A3C43; glowna = 0xFF41444B; autostrada = 0xFF4C4F57; obrysGlowna = 0xFF0B0C0E;
                sciezka = 0xFF2E3035; tory = 0xFF33353A; napis = 0xFF9DA1A9; poswiata = 0xFF16171A;
            } else {
                tlo = 0xFFEEF0F2; las = 0xFFDEE7DC; trawa = 0xFFE1EADD; mokradlo = 0xFFDDE6E3; piasek = 0xFFEAE6DC;
                zabudowa = 0xFFE8E9EC; przemysl = 0xFFE5E4E8; cmentarz = 0xFFDFE6DC; woda = 0xFFC3D4E4;
                budynek = 0xFFDDDEE2; budynekObrys = 0xFFD1D3D8;
                obrys = 0xFFCDD1D7; drobna = 0xFFFFFFFF; srednia = 0xFFFFFFFF; glowna = 0xFFFFFFFF; autostrada = 0xFFFFFFFF; obrysGlowna = 0xFFBFC4CC;
                sciezka = 0xFFC9CDD3; tory = 0xFFBFC3C9; napis = 0xFF737882; poswiata = 0xFFF6F7F8;
            }
        }
    }

    /** Ranga drogi: wyższa rysowana później (na wierzchu). */
    private static int ranga(String k) {
        switch (k) {
            case "motorway": return 9;
            case "trunk": return 8;
            case "primary": return 7;
            case "secondary": return 6;
            case "tertiary": return 5;
            case "minor": case "busway": return 4;
            case "service": case "raceway": return 3;
            case "track": return 2;
            case "path": return 1;
            default: return 0;
        }
    }

    private static float szerokosc(String k) {
        switch (k) {
            case "motorway": return 11f;
            case "trunk": return 10f;
            case "primary": return 9f;
            case "secondary": return 8f;
            case "tertiary": return 7f;
            case "minor": case "busway": return 5f;
            case "service": case "raceway": return 3f;
            case "track": return 1.8f;
            case "path": return 1.4f;
            default: return 2f;
        }
    }

    /** Kafel z napisami w środku (podgląd w testach). Mapa na Starcie rysuje napisy osobno – zawsze w poziomie, gdy mapa się obraca. */
    static Bitmap rysuj(List<Mvt.Cecha> cechy, boolean ciemny) { return rysuj(cechy, paleta(ciemny)); }

    static Bitmap rysuj(List<Mvt.Cecha> cechy, int paleta) {
        Bitmap b = rysujBezNapisow(cechy, paleta);
        Canvas c = new Canvas(b);
        rysujNapisy(c, napisy(cechy), 0, 0, paleta, 0);
        return b;
    }

    static Bitmap rysujBezNapisow(List<Mvt.Cecha> cechy, int paleta) {
        Styl s = new Styl(paleta);
        Bitmap b = Bitmap.createBitmap(ROZM, ROZM, Bitmap.Config.ARGB_8888);   // RGB_565 barwiło jasne szarości na różowo
        Canvas c = new Canvas(b);
        c.drawColor(s.tlo);
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        f.setStyle(Paint.Style.FILL);
        Paint l = new Paint(Paint.ANTI_ALIAS_FLAG);
        l.setStyle(Paint.Style.STROKE); l.setStrokeCap(Paint.Cap.ROUND); l.setStrokeJoin(Paint.Join.ROUND);

        // 1. tereny: lasy, łąki, zabudowa, parki
        for (Mvt.Cecha x : cechy) {
            if (x.typ != 3) continue;
            int kol = 0;
            switch (x.warstwa) {
                case "landcover":
                    switch (x.klasa) {
                        case "wood": kol = s.las; break;
                        case "grass": kol = s.trawa; break;
                        case "wetland": kol = s.mokradlo; break;
                        case "sand": kol = s.piasek; break;
                    }
                    break;
                case "landuse":
                    switch (x.klasa) {
                        case "residential": case "suburb": case "quarter": case "neighbourhood": kol = s.zabudowa; break;
                        case "industrial": case "commercial": case "retail": case "railway": case "garages": kol = s.przemysl; break;
                        case "cemetery": kol = s.cmentarz; break;
                        case "pitch": case "playground": case "stadium": kol = s.trawa; break;
                    }
                    break;
                case "park":
                    if (x.klasa.equals("park")) kol = s.trawa;
                    break;
            }
            if (kol == 0) continue;
            f.setColor(kol);
            c.drawPath(x.sciezka(ROZM), f);
        }
        // 2. woda
        f.setColor(s.woda);
        for (Mvt.Cecha x : cechy) if (x.typ == 3 && x.warstwa.equals("water") && !x.klasa.equals("swimming_pool")) c.drawPath(x.sciezka(ROZM), f);
        l.setColor(s.woda);
        for (Mvt.Cecha x : cechy) {
            if (x.typ != 2 || !x.warstwa.equals("waterway") || x.brunnel.equals("tunnel")) continue;
            l.setStrokeWidth(x.klasa.equals("river") ? 4f : x.klasa.equals("canal") ? 3f : x.klasa.equals("stream") ? 1.6f : 1.1f);
            c.drawPath(x.sciezka(ROZM), l);
        }
        // 3. budynki (w „Ceramice” później – jako bryły nad drogami)
        Paint bo = new Paint(Paint.ANTI_ALIAS_FLAG);
        bo.setStyle(Paint.Style.STROKE); bo.setStrokeWidth(0.8f); bo.setColor(s.budynekObrys);
        f.setColor(s.budynek);
        if (!s.bryly) for (Mvt.Cecha x : cechy) {
            if (x.typ != 3 || !x.warstwa.equals("building")) continue;
            Path p = x.sciezka(ROZM);
            c.drawPath(p, f);
            c.drawPath(p, bo);
        }
        // 4. drogi: najpierw ścieżki i tory, potem obrysy jezdni, potem jezdnie od najmniejszych
        List<Mvt.Cecha> drogi = new ArrayList<>();
        for (Mvt.Cecha x : cechy) if (x.typ == 2 && x.warstwa.equals("transportation")) drogi.add(x);
        java.util.Collections.sort(drogi, (a, z) -> {
            int t = Integer.compare(a.brunnel.equals("tunnel") ? 0 : a.brunnel.equals("bridge") ? 2 : 1, z.brunnel.equals("tunnel") ? 0 : z.brunnel.equals("bridge") ? 2 : 1);
            return t != 0 ? t : Integer.compare(ranga(a.klasa), ranga(z.klasa));
        });
        Paint kres = new Paint(l);
        kres.setStrokeCap(Paint.Cap.BUTT);
        for (Mvt.Cecha x : drogi) {
            String k = x.klasa;
            if (k.equals("path") || k.equals("track")) {
                kres.setColor(s.sciezka); kres.setStrokeWidth(szerokosc(k));
                kres.setPathEffect(new DashPathEffect(new float[] { 5, 4 }, 0));
                c.drawPath(x.sciezka(ROZM), kres);
            } else if (k.equals("rail") || k.equals("transit")) {
                kres.setColor(s.tory); kres.setStrokeWidth(k.equals("rail") ? 2.2f : 1.4f);
                kres.setPathEffect(new DashPathEffect(new float[] { 10, 6 }, 0));
                c.drawPath(x.sciezka(ROZM), kres);
            }
        }
        kres.setPathEffect(null);
        for (int przebieg = 0; przebieg < 2; przebieg++) {
            for (Mvt.Cecha x : drogi) {
                int r = ranga(x.klasa);
                if (r < 3) continue;
                float w = szerokosc(x.klasa);
                boolean tunel = x.brunnel.equals("tunnel");
                if (przebieg == 0) {
                    l.setColor(r >= 7 ? s.obrysGlowna : s.obrys);
                    l.setStrokeWidth(w + (r >= 7 ? 3f : 2.2f));
                } else {
                    l.setColor(r >= 8 ? s.autostrada : r >= 5 ? s.glowna : r >= 4 ? s.srednia : s.drobna);
                    l.setStrokeWidth(w);
                }
                l.setAlpha(tunel ? 110 : 255);
                c.drawPath(x.sciezka(ROZM), l);
            }
        }
        if (s.bryly) bryly(c, cechy, s);
        return b;
    }

    /**
     * „Ceramika”: drzewa w parkach i lasach (kępki kulek z cieniem) i budynki jak bryły – rozmyty cień,
     * ściana (budynek przesunięty w górę o kilka pikseli) i jasny dach z białą krawędzią. Liczone raz na kafel.
     */
    private static void bryly(Canvas c, List<Mvt.Cecha> cechy, Styl s) {
        Paint f = new Paint(Paint.ANTI_ALIAS_FLAG);
        // drzewa
        java.util.Random los = new java.util.Random(cechy.size() * 7919L);
        android.graphics.Region obszar = new android.graphics.Region(0, 0, ROZM, ROZM);
        List<float[]> dz = new ArrayList<>();
        for (Mvt.Cecha x : cechy) {
            if (x.typ != 3 || dz.size() > 1400) continue;
            boolean las = x.warstwa.equals("landcover") && x.klasa.equals("wood");
            boolean park = x.warstwa.equals("park") || (x.warstwa.equals("landcover") && x.klasa.equals("grass")) || (x.warstwa.equals("landuse") && x.klasa.equals("cemetery"));
            if (!las && !park) continue;
            Path p = x.sciezka(ROZM);
            android.graphics.RectF gr = new android.graphics.RectF();
            p.computeBounds(gr, true);
            float pole = gr.width() * gr.height();
            if (pole < 600) continue;
            android.graphics.Region r = new android.graphics.Region();
            r.setPath(p, obszar);
            int n = (int) Math.min(220, pole / (las ? 150 : 650));
            for (int i = 0, proby = 0; i < n && proby < n * 3; proby++) {
                float tx = gr.left + los.nextFloat() * gr.width(), ty = gr.top + los.nextFloat() * gr.height();
                if (tx < 8 || ty < 10 || tx > ROZM - 8 || ty > ROZM - 6) continue;   // brzeg kafla – kępka by się ucięła
                if (!r.contains((int) tx, (int) ty)) continue;
                dz.add(new float[] { tx, ty, 3.2f + los.nextFloat() * 2.2f });
                i++;
            }
        }
        java.util.Collections.sort(dz, (a, z) -> Float.compare(a[1], z[1]));
        f.setColor(s.cien);
        for (float[] d : dz) c.drawOval(d[0] + 2 - d[2], d[1] + 3 - d[2] * 0.7f, d[0] + 2 + d[2], d[1] + 3 + d[2] * 0.7f, f);
        float[][] kul = { { -0.5f, 0.1f, 0.75f }, { 0.5f, 0.15f, 0.75f }, { 0f, -0.45f, 0.75f }, { -0.1f, -0.15f, 0.42f } };
        int[] kk = { 0, 1, 0, 2 };
        for (float[] d : dz) for (int i = 0; i < 4; i++) {
            f.setColor(s.drzewa[kk[i]]);
            c.drawCircle(d[0] + kul[i][0] * d[2], d[1] + kul[i][1] * d[2] - d[2] * 0.6f, d[2] * kul[i][2], f);
        }
        // budynki
        Path all = new Path();
        all.setFillType(Path.FillType.WINDING);
        for (Mvt.Cecha x : cechy) if (x.typ == 3 && x.warstwa.equals("building")) all.addPath(x.sciezka(ROZM));
        if (all.isEmpty()) return;
        f.setColor(s.cien);
        f.setMaskFilter(new android.graphics.BlurMaskFilter(2.4f, android.graphics.BlurMaskFilter.Blur.NORMAL));
        c.save(); c.translate(3.5f, 4.5f); c.drawPath(all, f); c.restore();
        f.setMaskFilter(null);
        f.setColor(s.sciana);
        for (int t = 1; t <= 4; t++) { c.save(); c.translate(0, -t * 0.8f); c.drawPath(all, f); c.restore(); }
        c.save(); c.translate(0, -3.6f);
        f.setColor(s.budynek);
        c.drawPath(all, f);
        Paint bo = new Paint(Paint.ANTI_ALIAS_FLAG);
        bo.setStyle(Paint.Style.STROKE); bo.setStrokeWidth(0.9f); bo.setColor(s.budynekObrys);
        c.drawPath(all, bo);
        c.restore();
    }

    // ================================================================== nazwy ulic
    /** Nazwa ulicy położona wzdłuż drogi: punkty w pikselach kafla 14 (1024×1024 = cztery kafle 16 po 256). */
    static final class Napis {
        final String txt; final float rozm; final float[] xs, ys;
        Path wprzod, wstecz;
        Napis(String txt, float rozm, float[] xs, float[] ys) { this.txt = txt; this.rozm = rozm; this.xs = xs; this.ys = ys; }
        Path sciezka(boolean odwrocona) {
            Path p = odwrocona ? wstecz : wprzod;
            if (p != null) return p;
            p = new Path();
            int k = xs.length - 1;
            for (int i = 0; i <= k; i++) { int j = odwrocona ? k - i : i; if (i == 0) p.moveTo(xs[j], ys[j]); else p.lineTo(xs[j], ys[j]); }
            if (odwrocona) wstecz = p; else wprzod = p;
            return p;
        }
    }

    private static final LruCache<String, List<Napis>> NAPISY = new LruCache<>(32);

    /** Nazwy ulic kafla 14 (x, y), jeśli już policzone; null = jeszcze nie (policz je przez napisy14(...) w tle). */
    static List<Napis> napisyGotowe(int x14, int y14) { return NAPISY.get(x14 + "/" + y14); }

    /** Liczy nazwy ulic kafla 14 (wolne – tylko poza wątkiem ekranu). Pusta lista = brak napisów albo poza mapą. */
    static List<Napis> napisy14(Context c, int x14, int y14) {
        String k = x14 + "/" + y14;
        List<Napis> l = NAPISY.get(k);
        if (l != null) return l;
        if (!jest(c)) return null;
        byte[] d = surowy14(x14, y14);
        try { l = d == null ? new ArrayList<>() : napisy(Mvt.czytaj(d)); } catch (Throwable e) { l = new ArrayList<>(); }
        NAPISY.put(k, l);
        return l;
    }

    private static final Paint[] PN = new Paint[10];   // pary [napis, obwódka] dla każdej palety

    /**
     * Rysuje nazwy ulic kafla, którego lewy górny róg leży w (ox, oy). obrot = o ile stopni obrócono płótno (canvas.rotate):
     * napis, który po obrocie czytałby się do góry nogami, idzie w drugą stronę linii – zawsze od lewej do prawej.
     */
    static void rysujNapisy(Canvas c, List<Napis> l, float ox, float oy, int paleta, float obrot) {
        if (l == null || l.isEmpty()) return;
        int i0 = paleta * 2;
        if (PN[i0] == null) {
            Styl s = new Styl(paleta);
            Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
            t.setTypeface(Ui.J500 != null ? Ui.J500 : android.graphics.Typeface.DEFAULT); t.setColor(s.napis); t.setLetterSpacing(0.06f);
            Paint o = new Paint(t);
            o.setStyle(Paint.Style.STROKE); o.setStrokeWidth(3.2f); o.setStrokeJoin(Paint.Join.ROUND); o.setColor(s.poswiata);
            PN[i0] = t; PN[i0 + 1] = o;
        }
        Paint t = PN[i0], o = PN[i0 + 1];
        double a = Math.toRadians(obrot), cs = Math.cos(a), sn = Math.sin(a);
        c.save();
        c.translate(ox, oy);
        for (Napis n : l) {
            int k = n.xs.length - 1;
            double dx = n.xs[k] - n.xs[0], dy = n.ys[k] - n.ys[0];
            boolean odwroc = dx * cs - dy * sn < 0;
            Path p = n.sciezka(odwroc);
            t.setTextSize(n.rozm); o.setTextSize(n.rozm);
            c.drawTextOnPath(n.txt, p, 0, n.rozm * 0.36f, o);
            c.drawTextOnPath(n.txt, p, 0, n.rozm * 0.36f, t);
        }
        c.restore();
    }

    /** Nazwy ulic wzdłuż dróg (jak na mapie Esri): wielkie litery, z obwódką, bez nachodzenia na siebie i bez ucinania na brzegu. */
    static List<Napis> napisy(List<Mvt.Cecha> cechy) {
        List<Napis> wynik = new ArrayList<>();
        List<Mvt.Cecha> n = new ArrayList<>();
        for (Mvt.Cecha x : cechy) if (x.typ == 2 && x.warstwa.equals("transportation_name") && !(x.nazwa.isEmpty() && x.ref.isEmpty())) n.add(x);
        if (n.isEmpty()) return wynik;
        java.util.Collections.sort(n, (a, z) -> Integer.compare(ranga(z.klasa), ranga(a.klasa)));
        android.graphics.Typeface tf = Ui.J500 != null ? Ui.J500 : android.graphics.Typeface.DEFAULT;
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        t.setTypeface(tf);
        Paint o = new Paint(t);
        List<android.graphics.RectF> zajete = new ArrayList<>();
        java.util.Locale pl = new java.util.Locale("pl", "PL");
        float[] poz = new float[2];
        for (Mvt.Cecha x : n) {
            int r = ranga(x.klasa);
            if (r < 3) continue;
            String txt = (x.nazwa.isEmpty() ? x.ref : x.nazwa).toUpperCase(pl);
            float rozm = r >= 7 ? 13f : r >= 5 ? 12f : 11f;
            t.setTextSize(rozm); o.setTextSize(rozm);
            t.setLetterSpacing(0.06f); o.setLetterSpacing(0.06f);
            float tw = t.measureText(txt);
            // najdłuższy kawałek linii
            android.graphics.PathMeasure pm = new android.graphics.PathMeasure(x.sciezka(ROZM), false);
            Path naj = null; float dl = 0;
            do {
                float d = pm.getLength();
                if (d > dl) { dl = d; naj = new Path(); pm.getSegment(0, d, naj, true); }
            } while (pm.nextContour());
            if (naj == null || dl < tw + 36) continue;
            android.graphics.PathMeasure m2 = new android.graphics.PathMeasure(naj, false);
            float od = (dl - tw) / 2;
            int k = Math.max(2, (int) (tw / 8));
            float[] xs = new float[k + 1], ys = new float[k + 1];
            for (int i = 0; i <= k; i++) { m2.getPosTan(od + tw * i / k, poz, null); xs[i] = poz[0]; ys[i] = poz[1]; }
            // za kręta droga – napis byłby połamany
            boolean krety = false;
            for (int i = 2; i <= k && !krety; i++) {
                double a1 = Math.atan2(ys[i - 1] - ys[i - 2], xs[i - 1] - xs[i - 2]), a2 = Math.atan2(ys[i] - ys[i - 1], xs[i] - xs[i - 1]);
                double d = Math.abs(a2 - a1); if (d > Math.PI) d = 2 * Math.PI - d;
                if (d > Math.toRadians(28)) krety = true;
            }
            if (krety) continue;
            android.graphics.RectF ram = new android.graphics.RectF(xs[0], ys[0], xs[0], ys[0]);
            for (int i = 0; i <= k; i++) ram.union(xs[i], ys[i]);
            ram.inset(-rozm, -rozm);
            if (ram.left < 4 || ram.top < 4 || ram.right > ROZM - 4 || ram.bottom > ROZM - 4) continue;   // brzeg kafla – napis by się uciął
            boolean koliduje = false;
            for (android.graphics.RectF z : zajete) if (android.graphics.RectF.intersects(z, ram)) { koliduje = true; break; }
            if (koliduje) continue;
            zajete.add(ram);
            wynik.add(new Napis(txt, rozm, xs, ys));
        }
        return wynik;
    }

    // ================================================================== kafle wektorowe (Mapbox Vector Tile, protobuf)
    static final class Mvt {
        static final class Cecha {
            String warstwa, klasa = "", brunnel = "", nazwa = "", ref = "";
            int typ, extent = 4096;
            int[] geom;
            Path sciezka(int rozm) {
                Path p = new Path();
                p.setFillType(Path.FillType.EVEN_ODD);
                float s = rozm / (float) extent;
                int x = 0, y = 0, i = 0;
                while (i < geom.length) {
                    int cmd = geom[i] & 7, n = geom[i] >>> 3;
                    i++;
                    if (cmd == 1 || cmd == 2) {
                        for (int k = 0; k < n && i + 1 < geom.length; k++) {
                            x += zz(geom[i++]); y += zz(geom[i++]);
                            if (cmd == 1) p.moveTo(x * s, y * s); else p.lineTo(x * s, y * s);
                        }
                    } else if (cmd == 7) p.close();
                    else break;
                }
                return p;
            }
        }

        private static int zz(int n) { return (n >>> 1) ^ -(n & 1); }

        static List<Cecha> czytaj(byte[] d) throws Exception {
            if (d.length > 2 && (d[0] & 0xFF) == 0x1F && (d[1] & 0xFF) == 0x8B) {
                try (GZIPInputStream g = new GZIPInputStream(new ByteArrayInputStream(d))) {
                    ByteArrayOutputStream o = new ByteArrayOutputStream(d.length * 4);
                    byte[] buf = new byte[16384];
                    for (int n; (n = g.read(buf)) > 0; ) o.write(buf, 0, n);
                    d = o.toByteArray();
                }
            }
            List<Cecha> wynik = new ArrayList<>();
            Pb t = new Pb(d, 0, d.length);
            while (t.dalej()) {
                int pole = t.klucz();
                if (pole == 3 && t.typ == 2) { int[] z = t.zakres(); warstwa(d, z[0], z[1], wynik); }
                else t.pomin();
            }
            return wynik;
        }

        private static final java.util.Set<String> POTRZEBNE = new java.util.HashSet<>(java.util.Arrays.asList(
                "landcover", "landuse", "park", "water", "waterway", "building", "transportation", "transportation_name"));

        private static void warstwa(byte[] d, int od, int dokad, List<Cecha> wynik) {
            String nazwa = null;
            int extent = 4096;
            List<int[]> cechy = new ArrayList<>();       // [początek, koniec] w buforze
            List<String> klucze = new ArrayList<>();
            List<String> wartosci = new ArrayList<>();
            Pb w = new Pb(d, od, dokad);
            while (w.dalej()) {
                int pole = w.klucz();
                if (pole == 1 && w.typ == 2) nazwa = w.napis();
                else if (pole == 2 && w.typ == 2) cechy.add(w.zakres());
                else if (pole == 3 && w.typ == 2) klucze.add(w.napis());
                else if (pole == 4 && w.typ == 2) { int[] z = w.zakres(); wartosci.add(wartosc(d, z[0], z[1])); }
                else if (pole == 5 && w.typ == 0) extent = (int) w.varint();
                else w.pomin();
            }
            if (nazwa == null || !POTRZEBNE.contains(nazwa)) return;
            int kKlasa = klucze.indexOf("class"), kBrunnel = klucze.indexOf("brunnel"), kNazwa = klucze.indexOf("name"), kRef = klucze.indexOf("ref");
            for (int[] z : cechy) {
                Cecha c = new Cecha();
                c.warstwa = nazwa; c.extent = extent;
                Pb f = new Pb(d, z[0], z[1]);
                while (f.dalej()) {
                    int pole = f.klucz();
                    if (pole == 2 && f.typ == 2) {
                        int[] tg = f.spakowane();
                        for (int i = 0; i + 1 < tg.length; i += 2) {
                            if (tg[i] == kKlasa && tg[i + 1] < wartosci.size()) c.klasa = wartosci.get(tg[i + 1]);
                            else if (tg[i] == kBrunnel && tg[i + 1] < wartosci.size()) c.brunnel = wartosci.get(tg[i + 1]);
                            else if (tg[i] == kNazwa && tg[i + 1] < wartosci.size()) c.nazwa = wartosci.get(tg[i + 1]);
                            else if (tg[i] == kRef && tg[i + 1] < wartosci.size()) c.ref = wartosci.get(tg[i + 1]);
                        }
                    } else if (pole == 3 && f.typ == 0) c.typ = (int) f.varint();
                    else if (pole == 4 && f.typ == 2) c.geom = f.spakowane();
                    else f.pomin();
                }
                if (c.geom != null && c.typ >= 1) wynik.add(c);
            }
        }

        private static String wartosc(byte[] d, int od, int dokad) {
            Pb v = new Pb(d, od, dokad);
            while (v.dalej()) {
                int pole = v.klucz();
                if (pole == 1 && v.typ == 2) return v.napis();
                v.pomin();
            }
            return "";
        }
    }

    /** Minimalny czytnik protobuf (varint, długość, 32/64 bity). */
    static final class Pb {
        final byte[] b; int p; final int koniec; int typ;
        Pb(byte[] b, int od, int dokad) { this.b = b; this.p = od; this.koniec = dokad; }
        boolean dalej() { return p < koniec; }
        int klucz() { long k = varint(); typ = (int) (k & 7); return (int) (k >>> 3); }
        long varint() {
            long w = 0; int s = 0;
            while (p < koniec) { int x = b[p++] & 0xFF; w |= (long) (x & 0x7F) << s; if ((x & 0x80) == 0) break; s += 7; }
            return w;
        }
        int[] zakres() { int n = (int) varint(); int[] z = { p, Math.min(koniec, p + n) }; p += n; return z; }
        String napis() { int[] z = zakres(); return new String(b, z[0], z[1] - z[0], java.nio.charset.StandardCharsets.UTF_8); }
        int[] spakowane() {
            int[] z = zakres();
            Pb q = new Pb(b, z[0], z[1]);
            int[] w = new int[Math.max(4, (z[1] - z[0]))];
            int n = 0;
            while (q.dalej()) { if (n == w.length) w = java.util.Arrays.copyOf(w, n * 2); w[n++] = (int) q.varint(); }
            return java.util.Arrays.copyOf(w, n);
        }
        void pomin() {
            switch (typ) {
                case 0: varint(); break;
                case 1: p += 8; break;
                case 2: { int n = (int) varint(); p += n; break; }
                case 5: p += 4; break;
                default: p = koniec;
            }
        }
    }
}
