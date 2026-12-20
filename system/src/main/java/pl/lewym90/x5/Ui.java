package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Pomocnicze klocki wyglądu. Ekran projektujemy w pikselach 1280×720 (radio ma 160 dpi = 1 px na dp). */
final class Ui {
    static Typeface J300, J400, J500, J600, ZEGAR;

    private static Typeface JOST300, JOST400, JOST500, JOST600;

    static void czcionki(Context c) {
        if (JOST400 != null) return;
        J300 = JOST300 = Typeface.createFromAsset(c.getAssets(), "fonty/jost300.ttf");
        J400 = JOST400 = Typeface.createFromAsset(c.getAssets(), "fonty/jost400.ttf");
        J500 = JOST500 = Typeface.createFromAsset(c.getAssets(), "fonty/jost500.ttf");
        J600 = JOST600 = Typeface.createFromAsset(c.getAssets(), "fonty/jost600.ttf");
        ZEGAR = Typeface.createFromAsset(c.getAssets(), "fonty/cormorant500.ttf");
    }

    /** Czcionki całej aplikacji wg wyglądu: „Zegary X5” – Barlow Semi Condensed, „Szyba” – Encode Sans Expanded, „Ceramika” – Inter, reszta – Jost. */
    static void czcionkiStylu(Context c, String styl) {
        czcionki(c);
        switch (styl) {
            case StartNowy.ZEGARY: J300 = font(c, "barlow300"); J400 = font(c, "barlow400"); J500 = font(c, "barlow500"); J600 = font(c, "barlow600"); break;
            case StartNowy.SZYBA: J300 = font(c, "enc200"); J400 = font(c, "enc400"); J500 = font(c, "enc600"); J600 = font(c, "enc600"); break;
            case StartNowy.CERAMIKA: J300 = font(c, "inter500"); J400 = font(c, "inter400"); J500 = font(c, "inter600"); J600 = font(c, "inter700"); break;
            default: J300 = JOST300; J400 = JOST400; J500 = JOST500; J600 = JOST600;
        }
    }

    /** Czcionki nowych wyglądów Startu (Barlow Semi Condensed – „Zegary X5”, Encode Sans Expanded – „Szyba”), wczytywane przy pierwszym użyciu. */
    private static final java.util.Map<String, Typeface> FONTY = new java.util.HashMap<>();
    static Typeface font(Context c, String nazwa) {
        Typeface t = FONTY.get(nazwa);
        if (t == null) {
            try { t = Typeface.createFromAsset(c.getAssets(), "fonty/" + nazwa + ".ttf"); } catch (Throwable e) { t = J400; }
            FONTY.put(nazwa, t);
        }
        return t;
    }

    static TextView tekst(Context c, String t, float px, int kolor, Typeface f) {
        TextView v = new TextView(c);
        v.setText(t);
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, px);
        v.setTextColor(kolor);
        v.setTypeface(f);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    static TextView etykieta(Context c, String t, int kolor) {
        TextView v = tekst(c, t, 14, kolor, J400);
        v.setLetterSpacing(0.21f);
        return v;
    }

    static GradientDrawable gradient(int gora, int dol, float r, int ramka, float gr) {
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { gora, dol });
        g.setCornerRadius(r);
        if (ramka != 0) g.setStroke(Math.max(1, Math.round(gr)), ramka);
        return g;
    }

    static GradientDrawable pelne(int kolor, float r, int ramka, float gr) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(kolor);
        g.setCornerRadius(r);
        if (ramka != 0) g.setStroke(Math.max(1, Math.round(gr)), ramka);
        return g;
    }

    /** Karta (duży panel) w wyglądzie z Ustawień → Wygląd. */
    static Drawable karta(Motyw m) {
        switch (m.styl) {
            case StartNowy.MAPA: return gradient(m.karta1, m.karta2, 26, m.ramka, 1);
            case StartNowy.ZEGARY: {   // chromowana ramka jak wokół mapy na Starcie
                GradientDrawable ch = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { 0xFFE9ECEF, 0xFF6B7077, 0xFF2A2D31, 0xFF8D9298, 0xFFF4F6F8 });
                ch.setCornerRadius(24);
                GradientDrawable in = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] { m.karta1, m.karta2 });
                in.setCornerRadius(21);
                LayerDrawable l = new LayerDrawable(new Drawable[] { ch, in });
                l.setLayerInset(1, 3, 3, 3, 3);
                return l;
            }
            case StartNowy.NASTROJ: return gradient(m.karta1, m.karta2, 30, m.ramka, 1);
            case StartNowy.SZYBA: return gradient(m.karta1, m.karta2, 24, m.ramka, 1);
            case StartNowy.CERAMIKA: return Ceramika.karta(m.ciemny);
            default: return gradient(m.karta1, m.karta2, 18, m.ciemny ? m.akcentA(0x42) : 0x14000000, 1);
        }
    }

    /** Zwykły przycisk / kafelek. */
    static Drawable kafel(Motyw m) {
        switch (m.styl) {
            case StartNowy.ZEGARY: {
                GradientDrawable kg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, m.ciemny ? new int[] { 0xFF2B2D31, 0xFF17181B, 0xFF101113 } : new int[] { 0xFFFFFFFF, 0xFFE9EBEE, 0xFFD7DADF });
                kg.setCornerRadius(14);
                kg.setStroke(1, m.ramka);
                return kg;
            }
            case StartNowy.MAPA: return pelne(m.kafel1, 18, m.ramka, 1);
            case StartNowy.NASTROJ: return pelne(m.kafel1, 26, m.ramka, 1);
            case StartNowy.SZYBA: return pelne(m.kafel1, 18, m.ramka, 1);
            case StartNowy.CERAMIKA: return Ceramika.kafel(m.ciemny);
            default: return gradient(m.kafel1, m.kafel2, 16, m.ramka, 1);
        }
    }

    /** Przycisk główny (tekst na nim: m.naAkc). */
    static Drawable kafelAkcent(Motyw m) {
        switch (m.styl) {
            case StartNowy.MAPA: {
                GradientDrawable gd = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] { m.akcentTint1, m.akcentTint2 });
                gd.setCornerRadius(18);
                return gd;
            }
            case StartNowy.ZEGARY: {   // klawisz z pomarańczową kreską podświetlenia u góry
                LayerDrawable l = new LayerDrawable(new Drawable[] { kafel(m), pelne(m.akcent, 1, 0, 0) });
                l.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
                l.setLayerHeight(1, 3);
                l.setLayerInsetLeft(1, 22); l.setLayerInsetRight(1, 22); l.setLayerInsetTop(1, 9);
                return l;
            }
            case StartNowy.NASTROJ: return pelne(m.txt, 26, 0, 0);
            case StartNowy.SZYBA: return pelne(m.txt, 18, 0, 0);
            case StartNowy.CERAMIKA: return Ceramika.akcent(m.ciemny);
            default: return gradient(m.akcentTint1, m.akcentTint2, 16, m.akcentA(0xA6), 1);
        }
    }

    /**
     * Tekst w całości zamiast „…”: dobiera wielkość liter od maks w dół do min, aż zmieści się w podanej szerokości
     * i liczbie linii. Dopiero gdy nawet przy min się nie mieści, ucina końcówkę.
     */
    static void dopasuj(TextView v, CharSequence t, int szer, float maks, float min, int linie) {
        if (t == null) t = "";
        // to samo co ostatnio (GPS i nawigacja odświeżają co sekundę) – bez mierzenia i bez przeliczania układu
        String klucz = t + "|" + szer + "|" + maks + "|" + min + "|" + linie;
        if (klucz.equals(v.getTag(R.id.dopasuj)) && TextUtils.equals(v.getText(), t)) return;
        v.setTag(R.id.dopasuj, klucz);
        v.setSingleLine(false);
        v.setMaxLines(linie);
        v.setEllipsize(TextUtils.TruncateAt.END);
        android.text.TextPaint p = new android.text.TextPaint(v.getPaint());
        float s = maks;
        if (szer > 0 && t.length() > 0) {
            for (; s > min; s -= 1f) {
                p.setTextSize(s);
                android.text.StaticLayout l = android.text.StaticLayout.Builder.obtain(t, 0, t.length(), p, szer).setIncludePad(false).build();
                if (l.getLineCount() <= linie) break;
            }
        }
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(min, s));
        v.setText(t);
    }

    /**
     * Napis w jednej linii, który sam zmniejsza litery, gdy się nie mieści (zamiast „…”), aż do min px.
     * Działa, gdy szerokość widoku nie zależy od napisu (MATCH, waga albo stała) – Android 8+, radio ma 11.
     */
    static TextView auto(TextView v, float min) {
        v.setSingleLine(false);
        v.setMaxLines(1);
        v.setEllipsize(TextUtils.TruncateAt.END);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            int maks = Math.round(v.getTextSize());
            v.setAutoSizeTextTypeUniformWithConfiguration(Math.min(Math.round(min), maks), maks, 1, TypedValue.COMPLEX_UNIT_PX);
        }
        return v;
    }

    /** Czy widok (np. kolumna kart) zmieści się w podanej wysokości przy danej szerokości. */
    static boolean miesci(android.view.View v, int szer, int wys) {
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(szer, android.view.View.MeasureSpec.EXACTLY), android.view.View.MeasureSpec.makeMeasureSpec(0, android.view.View.MeasureSpec.UNSPECIFIED));
        return v.getMeasuredHeight() <= wys;
    }

    static ImageView ikona(Context c, int res, int kolor, int rozm) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        if (kolor != 0) v.setColorFilter(kolor);
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setLayoutParams(new LinearLayout.LayoutParams(rozm, rozm));
        return v;
    }

    static void zaokraglij(View v, float r) {
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), r); }
        });
        v.setClipToOutline(true);
    }

    /** Dodaje widok w podanym miejscu (x, y, szer., wys.). */
    static <T extends View> T w(FrameLayout rodzic, T v, int x, int y, int sz, int wy) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(sz, wy);
        lp.leftMargin = x; lp.topMargin = y; lp.gravity = Gravity.TOP | Gravity.START;
        rodzic.addView(v, lp);
        return v;
    }

    static LinearLayout poziom(Context c, int gap) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        if (gap > 0) l.setDividerDrawable(odstep(gap, 1));
        if (gap > 0) l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        return l;
    }

    static LinearLayout pion(Context c, int gap) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        if (gap > 0) l.setDividerDrawable(odstep(1, gap));
        if (gap > 0) l.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
        return l;
    }

    static Drawable odstep(int w, int h) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(Color.TRANSPARENT);
        g.setSize(w, h);
        return g;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    static LinearLayout.LayoutParams lpW(int w, int h, float waga) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.weight = waga; return p; }
    static LinearLayout.LayoutParams lpM(int w, int h, int l, int t, int r, int b) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h); p.setMargins(l, t, r, b); return p; }

    static View kreska(Context c, int kolor) { View v = new View(c); v.setBackgroundColor(kolor); return v; }

    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT, MATCH = ViewGroup.LayoutParams.MATCH_PARENT;

    private Ui() {}
}
