package pl.lewym90.x5;

import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;

/** Strony przesuwane palcem (od 1.18, Aplikacje): idą za palcem, na końcu lekko sprężynują, puszczone dojeżdżają do najbliższej. */
final class Strony extends FrameLayout {
    interface Zmiana { void strona(int nr); }

    private final int szer, ile, prog;
    private final Zmiana zmiana;
    private int nr;
    private float x0, y0, od, poz;
    private boolean ciagnie;
    private VelocityTracker v;
    private ValueAnimator anim;

    Strony(Glowna g, int szer, int ile, int nr, Zmiana z) {
        super(g);
        this.szer = szer; this.ile = ile; this.nr = nr; zmiana = z;
        prog = ViewConfiguration.get(g).getScaledTouchSlop() + 6;
        for (int i = 0; i < ile; i++) { FrameLayout f = new FrameLayout(g); f.setClipChildren(false); addView(f, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)); }
        ustaw(-nr * szer);
    }

    FrameLayout strona(int i) { return (FrameLayout) getChildAt(i); }

    private void ustaw(float p) {
        poz = p;
        for (int i = 0; i < ile; i++) {
            float x = p + i * szer;
            View s = getChildAt(i);
            s.setTranslationX(x);
            s.setVisibility(Math.abs(x) >= szer - 0.5f ? INVISIBLE : VISIBLE);
        }
    }

    void idz(int i, long ms) {
        i = Math.max(0, Math.min(ile - 1, i));
        if (i != nr) { nr = i; zmiana.strona(i); }
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(poz, -i * szer);
        anim.setDuration(ms);
        anim.setInterpolator(new DecelerateInterpolator(1.8f));
        anim.addUpdateListener(a -> ustaw((Float) a.getAnimatedValue()));
        anim.start();
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                boolean wRuchu = anim != null && anim.isRunning();
                if (wRuchu) anim.cancel();   // złapanie strony w locie
                zacznij(e); ciagnie = wRuchu;
                return wRuchu;
            case MotionEvent.ACTION_MOVE:
                sledz(e);
                float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                if (!ciagnie && Math.abs(dx) > prog && Math.abs(dx) > Math.abs(dy) * 1.2f) { ciagnie = true; x0 = e.getRawX(); od = poz; }
                return ciagnie;
            default: koniecSledzenia(); return false;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: if (v == null) zacznij(e); return true;
            case MotionEvent.ACTION_MOVE: {
                sledz(e);
                float d = (e.getRawX() - x0) / skala();
                if (!ciagnie) { if (Math.abs(d) < prog) return true; ciagnie = true; x0 = e.getRawX(); od = poz; d = 0; }
                float p = od + d, mn = -(ile - 1) * szer;
                if (p > 0) p *= 0.3f; else if (p < mn) p = mn + (p - mn) * 0.3f;
                ustaw(p);
                return true;
            }
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: {
                float pr = 0;
                if (v != null) { v.addMovement(e); v.computeCurrentVelocity(1000); pr = v.getXVelocity(); }
                int cel = Math.round(-poz / szer);
                if (Math.abs(pr) > 500) cel = pr < 0 ? (int) Math.floor(-poz / szer) + 1 : (int) Math.ceil(-poz / szer) - 1;
                cel = Math.max(0, Math.min(ile - 1, cel));
                idz(cel, Math.abs(pr) > 1800 ? 190 : 280);
                ciagnie = false; koniecSledzenia();
                return true;
            }
            default: return true;
        }
    }

    /** Ekran X5 bywa powiększony do rozmiaru wyświetlacza – palec liczy się w jego pikselach. */
    private float skala() { View e = (View) getParent(); return e == null || e.getScaleX() == 0 ? 1 : e.getScaleX(); }
    private void zacznij(MotionEvent e) { koniecSledzenia(); v = VelocityTracker.obtain(); v.addMovement(e); x0 = e.getRawX(); y0 = e.getRawY(); od = poz; ciagnie = false; }
    private void sledz(MotionEvent e) { if (v != null) v.addMovement(e); }
    private void koniecSledzenia() { if (v != null) { v.recycle(); v = null; } }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (anim != null) anim.cancel(); koniecSledzenia(); }
}
