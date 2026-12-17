package pl.lewym90.x5;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.LooperMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
@Config(sdk = 30, qualifiers = "w1280dp-h720dp-land-mdpi")
public class EkranyTest {

    static void zapisz(Activity a, String nazwa) throws Exception {
        View v = a.getWindow().getDecorView();
        v.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        v.layout(0, 0, 1280, 720);
        Bitmap b = Bitmap.createBitmap(1280, 720, Bitmap.Config.ARGB_8888);
        v.draw(new Canvas(b));
        new File("build/ekrany").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/ekrany/" + nazwa + ".png")) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    static void wywolaj(Object o, String metoda, Object... arg) throws Exception {
        for (Method m : o.getClass().getDeclaredMethods()) if (m.getName().equals(metoda) && m.getParameterCount() == arg.length) { m.setAccessible(true); m.invoke(o, arg); return; }
        throw new NoSuchMethodException(metoda);
    }
    static void ustaw(Object o, String pole, Object w) throws Exception { Field f = o.getClass().getDeclaredField(pole); f.setAccessible(true); f.set(o, w); }

    @Test public void wszystkieEkrany() throws Exception {
        ActivityController<Glowna> c = Robolectric.buildActivity(Glowna.class).setup();
        Glowna a = c.get();
        ShadowLooper.idleMainLooper();
        // dane przykładowe zamiast internetu
        Dane.Pogoda p = new Dane.Pogoda();
        p.temp = 1; p.odcz = -3; p.kod = 2; p.status = "UWAGA ŚLISKO"; p.poziom = 2; p.linia2 = "Noc −6° · skrobanie +10 min"; p.linia3 = "Jutro −4° / 2°";
        p.wschod = System.currentTimeMillis() - 3600_000L * 30; p.zachod = System.currentTimeMillis() - 3600_000L * 25; // noc
        ustaw(a, "pogoda", p);
        java.util.List<Dane.Wpis> w = new java.util.ArrayList<>();
        String dzis = new java.text.SimpleDateFormat("yyyy-MM-dd").format(new java.util.Date());
        Dane.Wpis x = new Dane.Wpis(); x.data = dzis; x.start = "23:59"; x.koniec = "23:59"; x.tytul = "Spotkanie u notariusza"; x.miejsce = "Krakowskie Przedmieście 12";
        x.startMs = System.currentTimeMillis() + 80 * 60_000L; x.koniecMs = x.startMs + 3600_000L; w.add(x);
        Dane.Wpis y = new Dane.Wpis(); y.data = "2099-01-01"; y.start = "09:00"; y.tytul = "Bank – podpisanie umowy"; y.startMs = 4070908800000L; y.koniecMs = y.startMs + 3600_000L; w.add(y);
        ustaw(a, "wpisy", w);
        a.getSharedPreferences("x5", 0).edit().putString("kalendarz", "https://example.org/widget/abc").commit();
        String[][] sceny = { { "start", "" }, { "muzyka", "" }, { "aplikacje", "" }, { "ustawienia", "wyglad" }, { "ustawienia", "kalendarz" }, { "ustawienia", "kierownica" }, { "ustawienia", "system" }, { "ustawienia", "diagnostyka" } };
        for (String[] s : sceny) {
            if (!s[1].isEmpty()) ustaw(a, "sekcja", s[1]);
            wywolaj(a, "pokaz", s[0]);
            ShadowLooper.idleMainLooper();
            zapisz(a, s[0] + (s[1].isEmpty() ? "" : "-" + s[1]));
        }
        // motyw jasny + niebo, kolor błękit
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "jasny").putString("tlo", "niebo").putInt("kolor", 2).commit();
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-jasny-niebo");
        a.getSharedPreferences("x5", 0).edit().putString("tlo", "bmw").commit();
        wywolaj(a, "pokaz", "start"); ShadowLooper.idleMainLooper(); zapisz(a, "start-jasny-bmw");
        a.getSharedPreferences("x5", 0).edit().putString("tryb", "ciemny").putString("tlo", "x5").putInt("kolor", 4).commit();
        wywolaj(a, "pokaz", "ustawienia"); ShadowLooper.idleMainLooper(); zapisz(a, "ustawienia-szmaragd");
        // diagnostyka: testy statyczne i nasłuch nie mogą się wysypać
        DiagDodatki.pominDab = true;
        final StringBuilder wynik = new StringBuilder();
        Thread t = new Thread(() -> {
            try {
                wynik.append(DiagDodatki.statyczne(a.getApplicationContext(), q -> { }));
                wynik.append(Diagnostyka.testy(a.getApplicationContext(), q -> { }));
            } catch (Throwable e) { wynik.append("WYJATEK ").append(android.util.Log.getStackTraceString(e)); }
        });
        t.start();
        while (t.isAlive()) { ShadowLooper.idleMainLooper(); Thread.sleep(50); }
        new File("build/ekrany").mkdirs();
        try (FileOutputStream o = new FileOutputStream("build/ekrany/raport.txt")) { o.write(wynik.toString().getBytes("UTF-8")); }
        if (wynik.indexOf("WYJATEK") >= 0) throw new AssertionError(wynik.toString());
        ustaw(a, "raportDiag", wynik.toString());
        ustaw(a, "sekcja", "diagnostyka");
        wywolaj(a, "pokaz", "ustawienia");
        wywolaj(a, "startNasluchu");
        ShadowLooper.idleMainLooper();
        wywolaj(a, "zbuduj");
        ShadowLooper.idleMainLooper();
        zapisz(a, "diagnostyka-nasluch");
        wywolaj(a, "zakonczNasluch");
        ShadowLooper.idleMainLooper();
        c.pause().stop().destroy();
    }
}
