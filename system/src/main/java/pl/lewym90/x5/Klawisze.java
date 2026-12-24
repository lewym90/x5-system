package pl.lewym90.x5;

import android.accessibilityservice.AccessibilityService;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Usługa dostępności: widzi przyciski kierownicy i to, która aplikacja jest na ekranie.
 * Od wersji 1.2: gdy na ekranie jest X5 System, przejmuje przyciski kierownicy (▲ ▼ głosowy), zanim zobaczy je radio –
 * żeby np. ▼ nie przełączało radia na jego własną Muzykę. W innych aplikacjach (CarPlay itd.) niczego nie zabiera.
 */
public class Klawisze extends AccessibilityService {
    interface Odbiorca { void zapisz(String s); }
    /** Zwraca true, gdy klawisz obsłużony i ma nie trafić dalej. */
    interface Przechwyt { boolean klawisz(KeyEvent e, boolean zUslugi); }

    static volatile Odbiorca odbiorca;
    static volatile Przechwyt przechwyt;      // ustawia Glowna, gdy jest na ekranie
    static volatile String naEkranie = "";
    static volatile long naEkranieOd = 0;
    static volatile boolean dziala = false;
    static volatile String tekstOkna = "";   // co okno rozmowy radia mówi o sobie (test „Sterowanie radiem”)
    /** Działająca usługa – od 1.12.1 przez nią X5 otwiera ekran ostatnich aplikacji radia (przycisk przy zegarze). */
    static volatile Klawisze ja;

    @Override protected void onServiceConnected() {
        dziala = true; ja = this;
        try { Rozmowa.start(this); } catch (Throwable ignored) { }
        try { PasekGlosnosci.start(this); } catch (Throwable ignored) { }
    }
    @Override public boolean onUnbind(android.content.Intent i) { PasekGlosnosci.stop(); Rozmowa.bezUslugi(); dziala = false; ja = null; return super.onUnbind(i); }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        Odbiorca o = odbiorca;
        if (o != null) o.zapisz((e.getAction() == KeyEvent.ACTION_DOWN ? "▼ " : "▲ ") + "KLAWISZ (usługa, ekran: " + naEkranie + ") "
                + KeyEvent.keyCodeToString(e.getKeyCode()) + " (kod " + e.getKeyCode() + ")");
        try { Rozmowa.przyciskRadia(e); } catch (Throwable ignored) { }
        Przechwyt p = przechwyt;
        if (p == null) return false;
        try { return p.klawisz(e, true); } catch (Throwable t) { return false; }
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e.getEventType() != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || e.getPackageName() == null) return;
        String p = e.getPackageName().toString();
        // klawiatura i okienka systemu nie są „aplikacją na ekranie”
        if (p.equals("com.android.systemui")) try { PasekGlosnosci.oknoSystemu(); } catch (Throwable ignored) { }
        if (p.equals("com.android.systemui") || p.contains("inputmethod")) return;
        if (p.equals(KameraCofania.PAKIET)) try { KameraCofania.zablokuj(this, "okno kamery na ekranie"); } catch (Throwable ignored) { }
        if (p.equals("com.imotor.dialer") && e.getText() != null) tekstOkna = e.getText().toString();
        if (p.equals("com.imotor.soundequalizer") && KodDzwieku.okno.isEmpty()) new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> { try { if ("com.imotor.soundequalizer".equals(naEkranie)) KodDzwieku.zapamietaj(getRootInActiveWindow()); } catch (Throwable ignored) { } }, 1500);
        if (p.equals(naEkranie)) return;
        naEkranie = p;
        try { Rozmowa.okno(p); } catch (Throwable ignored) { }
        naEkranieOd = System.currentTimeMillis();
        Odbiorca o = odbiorca;
        if (o != null) o.zapisz("NA EKRANIE: " + p + (e.getClassName() != null ? " / " + e.getClassName() : ""));
        try { Mozliwosci.okno(this, p, e.getClassName() == null ? null : e.getClassName().toString()); } catch (Throwable ignored) { }
        try { EkranGlowny.okno(this, p); } catch (Throwable ignored) { }
        try { OtwarteAplikacje.okno(this, p); } catch (Throwable ignored) { }
        // kierowca otworzył aplikację z dźwiękiem – to jego wybór źródła („iPhone wygrywa” chwilę odpuszcza)
        if (p.equals(Odtwarzacz.P_FM) || p.equals("com.imotor.music") || p.equals("com.imotor.aux") || p.equals("com.imotor.avin")
                || p.equals(Odtwarzacz.P_SPOTIFY) || p.equals(Odtwarzacz.P_YT)) IphonePierwszy.wybrano(this, p, "okno na ekranie");
    }

    @Override public void onInterrupt() { }
}
