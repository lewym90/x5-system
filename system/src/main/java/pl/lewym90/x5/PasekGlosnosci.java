package pl.lewym90.x5;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.media.AudioManager;
import android.os.Binder;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pasek głośności X5 (od 1.23 na stałe) kładziony dokładnie na fabrycznym okienku (systemui, 746×102 px w punkcie 267,100).
 * Okno usługi dostępności jest nad oknami systemu i czeka gotowe, więc pokazuje się od razu. X5 niczego nie odpytuje:
 * o zmianie mówi usługa dźwięku radia, a zapasowo komunikat Androida i samo pojawienie się fabrycznego okienka
 * (np. naciśnięcie przy najwyższej głośności, gdy nic się nie zmienia). Przycisków kierownicy nie dotyka.
 */
final class PasekGlosnosci {
    static final int X = 267, Y = 100, SZER = 746, WYS = 102, ZAPAS = 6;
    static final String P_WL = "pasek_x5";
    private static final Handler H = new Handler(Looper.getMainLooper());
    private static final ExecutorService ROB = Executors.newSingleThreadExecutor();

    private static Klawisze usluga;
    private static WindowManager wm;
    private static LinearLayout w;
    private static ImageView ikona; private static TextView nazwa, liczba; private static Kreska kreska;
    private static String wyglad = "";
    private static Nasluch nasluch;
    private static BroadcastReceiver odb;
    static int glosnosc = -1, max = 30;
    static boolean wyciszone = false;
    private static volatile long cichoDo = 0;
    static int pokazan = 0;                                   // raport i testy
    private static final Runnable CHOWAJ = () -> { if (w != null) w.setVisibility(View.INVISIBLE); };

    private PasekGlosnosci() { }

    static boolean wlaczony(Context c) { return Motyw.prefs(c).getBoolean(P_WL, true); }

    /** X5 sam zmienia głośność (szukanie stacji, test) – to nie kierowca, pasek się nie pokazuje. */
    static void cicho() { cichoDo = System.currentTimeMillis() + 1500; }

    // ================================================================== nasłuch
    private static final class Nasluch extends Binder {
        Nasluch() { attachInterface(null, Sterowanie.AUDIO_CB); }
        @Override protected boolean onTransact(int code, Parcel d, Parcel r, int flags) {
            if (code == INTERFACE_TRANSACTION) { if (r != null) r.writeString(Sterowanie.AUDIO_CB); return true; }
            try {
                d.enforceInterface(Sterowanie.AUDIO_CB);
                int v = d.readInt();
                if (code == 1) H.postAtFrontOfQueue(() -> zmiana(v)); else if (code == 2) H.postAtFrontOfQueue(() -> wyciszenie(v != 0));
            } catch (Throwable ignored) { }
            if ((flags & FLAG_ONEWAY) == 0 && r != null) r.writeNoException();
            return true;
        }
    }

    static void start(Klawisze k) {
        stop();
        if (!wlaczony(k)) return;
        usluga = k; wm = (WindowManager) k.getSystemService(Context.WINDOW_SERVICE);
        przygotuj();
        final Nasluch n = nasluch = new Nasluch();
        ROB.execute(() -> {
            Integer v = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba();
            int[] z = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolumeRange").zakres();
            Boolean c = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "isMuted").tak();
            String o = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "registerVolumeCallback", n).tekst;
            H.post(() -> { if (v != null) glosnosc = v; if (z != null) max = Math.max(1, z[1]); if (c != null) wyciszone = c; });
            Mozliwosci.zdarzenie(k, "PASEK GŁOŚNOŚCI: nasłuch " + o + ", głośność " + v + " z " + (z == null ? "?" : z[1]));
        });
        odb = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                int s = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1), v = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1), p = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1);
                if (v < 0) return;
                if (s == AudioManager.STREAM_MUSIC) zmiana(v);
                else if ((s == AudioManager.STREAM_VOICE_CALL || s == 6) && v != p) Rozmowa.glosnosc(c, s, v);
            }
        };
        try {
            IntentFilter f = new IntentFilter("android.media.VOLUME_CHANGED_ACTION");
            if (android.os.Build.VERSION.SDK_INT >= 33) k.registerReceiver(odb, f, Context.RECEIVER_EXPORTED); else k.registerReceiver(odb, f);
        } catch (Throwable ignored) { odb = null; }
    }

    static void stop() {
        H.removeCallbacks(CHOWAJ);
        if (w != null) try { wm.removeView(w); } catch (Throwable ignored) { }
        w = null; wyglad = "";
        if (odb != null && usluga != null) try { usluga.unregisterReceiver(odb); } catch (Throwable ignored) { }
        odb = null; usluga = null;
        final Nasluch n = nasluch; nasluch = null;
        if (n != null) ROB.execute(() -> Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "unregisterVolumeCallback", n));
    }

    // ================================================================== zmiany
    static void zmiana(int v) {
        if (v == glosnosc) return;
        glosnosc = v; if (v > max) max = v;
        Glowna g = Glowna.ja; if (g != null && g.szybkie != null && g.szybkie.otwarty()) { g.szybkie.glosnosc(v, max); return; }
        if (System.currentTimeMillis() < cichoDo) return;
        if (v > 0) wyciszone = false;
        muzyka();
    }

    static void wyciszenie(boolean c) {
        if (c == wyciszone) return;
        wyciszone = c;
        if (System.currentTimeMillis() >= cichoDo) muzyka();
    }

    private static void muzyka() { if (glosnosc >= 0) pokaz(wyciszone || glosnosc == 0 ? R.drawable.ic_glos_nie : R.drawable.ic_glos, wyciszone ? "Wyciszone" : "Głośność", glosnosc, max); }

    static void rozmowa(int v, int maks) { pokaz(R.drawable.ic_phone, "Głośność rozmowy", v, maks); }

    /** Coś z systemu pojawiło się na ekranie: jeżeli to fabryczne okienko głośności, a naszego nie ma – przykryj. */
    static void oknoSystemu() {
        if (w == null || w.getVisibility() == View.VISIBLE || usluga == null) return;
        try {
            for (AccessibilityWindowInfo o : usluga.getWindows()) {
                Rect r = new Rect(); o.getBoundsInScreen(r);
                if (Math.abs(r.left - X) < 30 && Math.abs(r.top - Y) < 30 && Math.abs(r.width() - SZER) < 60 && Math.abs(r.height() - WYS) < 40) { if (!Rozmowa.pasekGlosnosci(usluga)) muzyka(); return; }
            }
        } catch (Throwable ignored) { }
    }

    // ================================================================== okno
    /** Po zmianie wyglądu X5: okno od razu w nowych barwach (przy naciśnięciu nie ma na to czasu). */
    static void przygotuj() {
        if (usluga == null || wm == null) return;
        Motyw m = Motyw.teraz(usluga);
        String k = m.styl + m.ciemny + m.kolor;
        if (w != null && k.equals(wyglad)) return;
        LinearLayout stary = w;
        try {
            Ui.czcionkiStylu(usluga, m.styl);
            LinearLayout n = widok(usluga, m);
            n.setVisibility(View.INVISIBLE);
            WindowManager.LayoutParams lp = new WindowManager.LayoutParams(SZER + 2 * ZAPAS, WYS + 2 * ZAPAS, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.START; lp.x = X - ZAPAS; lp.y = Y - ZAPAS;
            wm.addView(n, lp);
            w = n; wyglad = k;
            if (stary != null) wm.removeView(stary);
        } catch (Throwable t) { Mozliwosci.zdarzenie(usluga, "PASEK GŁOŚNOŚCI: okno – " + t); }
    }

    /** Sam pasek (także do zrzutów). Tło pod kartą jest pełne – fabryczny nie prześwituje. */
    static LinearLayout widok(Context a, Motyw m) {
        LinearLayout l = Ui.poziom(a, 22);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setPadding(34, 0, 36, 0);
        l.setBackground(new LayerDrawable(new Drawable[] { Ui.pelne(0xFF000000 | m.bg, 20, 0, 0), Ui.gradient(m.karta1, m.karta2, 20, 0, 0), Ui.pelne(m.ciemny ? 0x14FFFFFF : 0, 20, m.akcentA(0x99), 2) }));
        ikona = Ui.ikona(a, R.drawable.ic_glos, m.akcent, 40); l.addView(ikona, Ui.lp(40, 40));
        nazwa = Ui.tekst(a, "", 25, m.txt, Ui.J500); l.addView(nazwa, Ui.lp(Ui.WRAP, Ui.WRAP));
        kreska = new Kreska(a, m); l.addView(kreska, Ui.lpW(0, 24, 1));
        liczba = Ui.tekst(a, "", 34, m.txt, Ui.J600); liczba.setGravity(Gravity.END); l.addView(liczba, Ui.lp(56, Ui.WRAP));
        return l;
    }

    static void ustaw(int ik, String n, int v, int maks) {
        ikona.setImageResource(ik); nazwa.setText(n); liczba.setText(String.valueOf(v)); kreska.ustaw(v / (float) Math.max(1, maks));
    }

    private static void pokaz(int ik, String n, int v, int maks) {
        if (w == null) return;
        ustaw(ik, n, v, maks);
        w.setVisibility(View.VISIBLE); pokazan++;
        H.removeCallbacks(CHOWAJ); H.postDelayed(CHOWAJ, 3500);   // odrobinę dłużej niż fabryczny
    }

    static boolean widzi() { return nasluch != null; }
    static boolean widac() { return w != null && w.getVisibility() == View.VISIBLE; }

    /** Pasek wypełnienia: gładki, bez przebudowy układu przy każdym naciśnięciu. */
    static final class Kreska extends View {
        private final Drawable tlo, pel; private float v;
        Kreska(Context c, Motyw m) {
            super(c); tlo = Ui.pelne(m.ciemny ? 0x2EFFFFFF : 0x1F000000, 8, 0, 0);
            pel = m.styl.equals(StartNowy.CERAMIKA) ? Ui.gradient(Ceramika.miedz1(m.ciemny), Ceramika.miedz2(m.ciemny), 8, 0, 0) : Ui.pelne(m.akcent, 8, 0, 0);
        }
        void ustaw(float x) { v = Math.max(0, Math.min(1, x)); invalidate(); }
        @Override protected void onDraw(android.graphics.Canvas c) {
            int g = getHeight() / 2 - 8, d = g + 16; tlo.setBounds(0, g, getWidth(), d); tlo.draw(c);
            if (v > 0) { pel.setBounds(0, g, Math.max(16, Math.round(getWidth() * v)), d); pel.draw(c); }
        }
    }

    static String raport(Context c) { return "\n=== PASEK GŁOŚNOŚCI X5 ===\n" + (wlaczony(c) ? w == null ? "okna brak (Ułatwienia dostępu wyłączone?)" : "działa, pokazany " + pokazan + " razy, głośność " + glosnosc + " z " + max : "wyłączony w Ustawieniach") + "\n"; }
}
