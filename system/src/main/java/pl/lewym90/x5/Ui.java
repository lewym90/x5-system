package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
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

    static void czcionki(Context c) {
        if (J400 != null) return;
        J300 = Typeface.createFromAsset(c.getAssets(), "fonty/jost300.ttf");
        J400 = Typeface.createFromAsset(c.getAssets(), "fonty/jost400.ttf");
        J500 = Typeface.createFromAsset(c.getAssets(), "fonty/jost500.ttf");
        J600 = Typeface.createFromAsset(c.getAssets(), "fonty/jost600.ttf");
        ZEGAR = Typeface.createFromAsset(c.getAssets(), "fonty/cormorant500.ttf");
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

    static Drawable karta(Motyw m) { return gradient(m.karta1, m.karta2, 18, m.ciemny ? m.akcentA(0x42) : 0x14000000, 1); }
    static Drawable kafel(Motyw m) { return gradient(m.kafel1, m.kafel2, 16, m.ramka, 1); }
    static Drawable kafelAkcent(Motyw m) { return gradient(m.akcentTint1, m.akcentTint2, 16, m.akcentA(0xA6), 1); }

    /**
     * Tekst w całości zamiast „…”: dobiera wielkość liter od maks w dół do min, aż zmieści się w podanej szerokości
     * i liczbie linii. Dopiero gdy nawet przy min się nie mieści, ucina końcówkę.
     */
    static void dopasuj(TextView v, CharSequence t, int szer, float maks, float min, int linie) {
        if (t == null) t = "";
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
