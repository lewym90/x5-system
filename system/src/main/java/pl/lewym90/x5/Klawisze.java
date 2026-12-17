package pl.lewym90.x5;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Usługa dostępności: widzi przyciski kierownicy i to, która aplikacja jest na ekranie – także gdy X5 System
 * jest w tle (np. w CarPlay). W wersji 1.1 tylko zapisuje to do diagnostyki i niczego nie przechwytuje.
 */
public class Klawisze extends AccessibilityService {
    interface Odbiorca { void zapisz(String s); }
    static volatile Odbiorca odbiorca;
    static volatile String naEkranie = "";
    static volatile boolean dziala = false;

    @Override protected void onServiceConnected() { dziala = true; }
    @Override public boolean onUnbind(android.content.Intent i) { dziala = false; return super.onUnbind(i); }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        Odbiorca o = odbiorca;
        if (o != null) o.zapisz((e.getAction() == KeyEvent.ACTION_DOWN ? "▼ " : "▲ ") + "KLAWISZ (w tle, ekran: " + naEkranie + ") "
                + KeyEvent.keyCodeToString(e.getKeyCode()) + " (kod " + e.getKeyCode() + ")");
        return false;   // nie zabieramy klawisza – działa jak dotąd
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String p = e.getPackageName().toString();
        if (p.equals(naEkranie)) return;
        naEkranie = p;
        Odbiorca o = odbiorca;
        if (o != null) o.zapisz("NA EKRANIE: " + p + (e.getClassName() != null ? " / " + e.getClassName() : ""));
    }

    @Override public void onInterrupt() { }
}
