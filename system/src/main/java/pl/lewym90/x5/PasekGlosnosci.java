package pl.lewym90.x5;

import android.content.Context;
import android.graphics.PixelFormat;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Pasek głośności X5 kładziony dokładnie na fabrycznym okienku (systemui, 746×102 px w punkcie 267,100 – raport 22.12).
 * Okno usługi dostępności jest nad oknami systemu, zwykła nakładka była pod nimi. Okno czeka gotowe i przezroczyste,
 * więc przy naciśnięciu pokazuje się od razu, bez tworzenia.
 */
final class PasekGlosnosci {
    static final int X = 267, Y = 100, SZER = 746, WYS = 102;
    private final Context a;
    private final WindowManager wm;
    private final int max;
    private LinearLayout w;
    private TextView t;
    private View pelny, pusty;
    private final Runnable chowaj = () -> { if (w != null) w.setVisibility(View.INVISIBLE); };

    PasekGlosnosci(Glowna g, int max, boolean duzy) {
        this.max = Math.max(1, max);
        a = Klawisze.ja;
        wm = a == null ? null : (WindowManager) a.getSystemService(Context.WINDOW_SERVICE);
        final Motyw m = g.m;
        if (wm != null) Sterowanie.H.post(() -> {
            try {
                w = widok(a, m, duzy);
                w.setVisibility(View.INVISIBLE);
                int zap = duzy ? 40 : 6;   // zapas na cień i zaokrąglenia fabrycznego
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(SZER + 2 * zap, WYS + 2 * zap, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START; lp.x = X - zap; lp.y = Y - zap;
                wm.addView(w, lp);
            } catch (Throwable e) { w = null; Sterowanie.log("  pasek X5: " + e); }
        });
    }

    LinearLayout widok(Context a, Motyw m, boolean duzy) {
        LinearLayout w = Ui.poziom(a, 22);
        w.setGravity(Gravity.CENTER_VERTICAL);
        w.setPadding(36, 0, 36, 0);
        w.setBackground(Ui.pelne(m.ciemny ? 0xFF22201E : 0xFFFFFFFF, duzy ? 0 : 22, 0, 0));   // pełny kolor – nic nie prześwituje
        w.addView(Ui.tekst(a, "Głośność", 25, m.txt, Ui.J500), Ui.lp(Ui.WRAP, Ui.WRAP));
        LinearLayout b = Ui.poziom(a, 0);
        b.setBackground(Ui.pelne(0x40808080, 8, 0, 0));
        pelny = new View(a); pelny.setBackground(Ui.pelne(m.akcent, 8, 0, 0));
        pusty = new View(a);
        b.addView(pelny, Ui.lpW(0, 16, 1)); b.addView(pusty, Ui.lpW(0, 16, 1));
        w.addView(b, Ui.lpW(0, 16, 1));
        t = Ui.tekst(a, "", 34, m.txt, Ui.J600); t.setGravity(Gravity.END);
        w.addView(t, Ui.lp(60, Ui.WRAP));
        return w;
    }

    void ustaw(int v) {
        t.setText(String.valueOf(v));
        ((LinearLayout.LayoutParams) pelny.getLayoutParams()).weight = Math.max(0.001f, v);
        ((LinearLayout.LayoutParams) pusty.getLayoutParams()).weight = Math.max(0.001f, max - v);
        pelny.requestLayout();
    }

    void pokaz(int v) {
        Sterowanie.H.postAtFrontOfQueue(() -> {
            if (w == null) return;
            ustaw(v);
            w.setVisibility(View.VISIBLE);
            Sterowanie.H.removeCallbacks(chowaj); Sterowanie.H.postDelayed(chowaj, 3500);   // dłużej niż fabryczny
        });
    }

    void usun() { Sterowanie.H.post(() -> { Sterowanie.H.removeCallbacks(chowaj); if (w != null) try { wm.removeView(w); } catch (Throwable ignored) { } w = null; }); }
}
