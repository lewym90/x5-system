package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

import java.util.Random;

/** Małe rysowane widoki: kompas, pasek postępu utworu, żywe niebo. */
final class Widoki {

    static final class Kompas extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int akcent, tlo, txt, dim;
        private float kurs = 0;
        Kompas(Context c, int akcent, int tlo, int txt, int dim) { super(c); this.akcent = akcent; this.tlo = tlo; this.txt = txt; this.dim = dim; }
        void kurs(float k) { if (Math.abs(k - kurs) > 2) { kurs = k; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), r = w / 2f;
            p.setStyle(Paint.Style.FILL); p.setColor(tlo); c.drawCircle(r, r, r - 1, p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.6f); p.setColor((akcent & 0xFFFFFF) | 0xB3000000); c.drawCircle(r, r, r - 1.5f, p);
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER); p.setTypeface(Ui.J500);
            p.setTextSize(w * 0.17f); p.setColor(akcent); c.drawText("N", r, w * 0.27f, p);
            p.setTextSize(w * 0.16f); p.setColor(txt); c.drawText(kierunek(kurs), r, w * 0.9f, p);
            c.save(); c.rotate(kurs, r, r);
            Path ig = new Path();
            ig.moveTo(r, r - w * 0.3f); ig.lineTo(r + w * 0.07f, r); ig.lineTo(r - w * 0.07f, r); ig.close();
            p.setColor(akcent); c.drawPath(ig, p);
            Path dol = new Path();
            dol.moveTo(r, r + w * 0.22f); dol.lineTo(r + w * 0.06f, r); dol.lineTo(r - w * 0.06f, r); dol.close();
            p.setColor(dim); c.drawPath(dol, p);
            c.restore();
            p.setColor(txt); c.drawCircle(r, r, w * 0.04f, p);
        }
        static String kierunek(float k) {
            String[] n = { "N", "NE", "E", "SE", "S", "SW", "W", "NW" };
            return n[(int) Math.round(((k % 360) + 360) % 360 / 45.0) % 8];
        }
    }

    static final class Pasek extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int akcent, tor, galka;
        private float czesc = 0;
        Pasek(Context c, int akcent, int tor, int galka) { super(c); this.akcent = akcent; this.tor = tor; this.galka = galka; }
        void czesc(float f) { f = Math.max(0, Math.min(1, f)); if (Math.abs(f - czesc) > 0.001f) { czesc = f; invalidate(); } }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), y = h / 2f, gr = 4, k = 7;
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(gr);
            p.setColor(tor); c.drawLine(k, y, w - k, y, p);
            float x = k + (w - 2 * k) * czesc;
            p.setColor(akcent); c.drawLine(k, y, x, y, p);
            p.setColor(galka); c.drawCircle(x, y, k, p);
        }
    }

    /** Niebo rysowane w kodzie: noc (gwiazdy, księżyc, zmierzch przy horyzoncie) albo dzień (błękit, słońce, chmury). */
    static final class Niebo extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final boolean noc;
        private final float[] gw = new float[270];
        Niebo(Context c, boolean noc) {
            super(c); this.noc = noc;
            Random r = new Random(7);
            for (int i = 0; i < gw.length; i += 3) { gw[i] = r.nextFloat(); gw[i + 1] = r.nextFloat() * 0.6f; gw[i + 2] = 0.5f + r.nextFloat() * 0.9f; }
        }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (noc) {
                p.setShader(new LinearGradient(0, 0, 0, h, new int[] { 0xFF070A14, 0xFF0C1226, 0xFF2A2230, 0xFF5A3524, 0xFF07080A },
                        new float[] { 0f, 0.45f, 0.75f, 0.92f, 1f }, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p); p.setShader(null);
                for (int i = 0; i < gw.length; i += 3) { p.setColor(0x99FFFFFF); c.drawCircle(gw[i] * w, gw[i + 1] * h, gw[i + 2], p); }
                float mx = w * 0.88f, my = h * 0.26f, r = h * 0.085f;
                p.setColor(0xF2F3EBDD); c.drawCircle(mx, my, r, p);
                p.setColor(0xFF0A0F1F); c.drawCircle(mx + r * 0.45f, my - r * 0.25f, r * 0.85f, p);
            } else {
                p.setShader(new LinearGradient(0, 0, 0, h, new int[] { 0xFF7FB3E3, 0xFFAFD0EE, 0xFFE4EEF7, 0xFFECEEF1 },
                        new float[] { 0f, 0.55f, 0.88f, 1f }, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                p.setShader(new RadialGradient(w * 0.88f, h * 0.3f, h * 0.6f, 0xF2FFFAE1, 0x00FFF0C8, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p); p.setShader(null);
                p.setColor(0xB3FFFFFF);
                float[][] ch = { { 0.59f, 0.33f, 120, 26 }, { 0.65f, 0.28f, 70, 22 }, { 0.79f, 0.57f, 150, 24 }, { 0.33f, 0.19f, 110, 18 } };
                p.setMaskFilter(new android.graphics.BlurMaskFilter(14, android.graphics.BlurMaskFilter.Blur.NORMAL));
                for (float[] e : ch) c.drawOval(e[0] * w - e[2], e[1] * h - e[3], e[0] * w + e[2], e[1] * h + e[3], p);
                p.setMaskFilter(null);
            }
        }
    }

    private Widoki() {}
}
