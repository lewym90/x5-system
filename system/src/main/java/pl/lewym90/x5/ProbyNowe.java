package pl.lewym90.x5;

import android.Manifest;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static pl.lewym90.x5.Sterowanie.AUDIO;
import static pl.lewym90.x5.Sterowanie.H;
import static pl.lewym90.x5.Sterowanie.U_AUDIO;
import static pl.lewym90.x5.Sterowanie.audio;
import static pl.lewym90.x5.Sterowanie.log;
import static pl.lewym90.x5.Sterowanie.usl;
import static pl.lewym90.x5.Sterowanie.wolaj;
import static pl.lewym90.x5.Sterowanie.zapamietaj;

/**
 * Próby z 1.14.2 pod uzgodnione 22.12 własne aplikacje: Korektor (subwoofer, niskie tony, dokładny korektor), Szybkie ustawienia,
 * pasek głośności, Wiadomości. Zasada ta sama: zmiana na chwilę i powrót, powrót zapisany na wypadek awarii.
 */
final class ProbyNowe {
    private ProbyNowe() { }

    // ================================================================== DŹWIĘK
    static void dzwiek(Context c, List<Sterowanie.Proba> l) {
        final int[] v = new int[4];

        Sterowanie.Proba s = new Sterowanie.Proba("Subwoofer – poziom", "X5 wyciszy sam subwoofer na 4 s, potem na 4 s lekko go podbije i wróci. Słuchaj basu z bagażnika.", 1)
                .pyt("Subwoofer – poziom", "Co robił subwoofer?", "Ucichł, potem mocniej", "Tylko ucichł", "Tylko mocniej", "Nic");
        s.zrob = () -> {
            Integer s0 = audio("getSubwooferLevel").liczba();
            if (s0 == null) throw new Sterowanie.Pomin("radio nie podaje poziomu subwoofera");
            v[0] = s0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setSubwooferLevel", s0));
            s.zmiana = true;
            s.postep = "Subwoofer CICHO";
            audio("setSubwooferLevel", 0);
            Integer a = audio("getSubwooferLevel").liczba();
            Thread.sleep(4000);
            s.postep = "Subwoofer MOCNIEJ";
            int m = s0;
            for (int i = 1; i <= 3; i++) { audio("setSubwooferLevel", s0 + i); Integer q = audio("getSubwooferLevel").liczba(); if (q == null || q != s0 + i) break; m = q; }
            Thread.sleep(4000);
            return "poziom " + s0 + " → " + a + " → " + m + (a != null && a == s0 && m == s0 ? " – NIE UDAŁO SIĘ" : "") + ", włączony: " + audio("isSubwooferEnabled") + ", fabryczny " + audio("getDefaultSubwooferLevel");
        };
        s.cofnij = () -> { audio("setSubwooferLevel", v[0]); return "poziom z powrotem → " + audio("getSubwooferLevel"); };
        l.add(s);

        Sterowanie.Proba f = new Sterowanie.Proba("Subwoofer – granica basu", "X5 zmieni na 5 s, do jakiej wysokości gra subwoofer, potem w drugą stronę na 5 s i wróci.", 1)
                .pyt("Subwoofer – granica", "Słychać było zmianę basu?", "Tak", "Nie", "Nie wiem");
        f.zrob = () -> {
            Integer f0 = audio("getSubwooferLPFValue").liczba();
            if (f0 == null) throw new Sterowanie.Pomin("radio nie podaje granicy");
            v[1] = f0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setSubwooferLPFValue", f0));
            f.zmiana = true;
            StringBuilder w = new StringBuilder("było " + f0 + " (fabryczne " + audio("getDefaultSubwooferLPFValue") + ")");
            int[][] kier = f0 <= 10 ? new int[][] { { f0 - 1, f0 - 2, 0 }, { f0 + 1, f0 + 2, f0 + 3 } } : new int[][] { { 60, 50, 80 }, { 160, 120, 150 } };
            boolean cos = false;
            for (int[] k : kier) {
                Integer jest = f0;
                for (int x : k) {
                    if (x < 0 || x == f0) continue;
                    audio("setSubwooferLPFValue", x);
                    jest = audio("getSubwooferLPFValue").liczba();
                    if (jest != null && jest == x) { cos = true; break; }
                }
                f.postep = "Granica: " + jest;
                w.append(" → ").append(jest);
                Thread.sleep(5000);
            }
            return w + (cos ? "" : " – NIE UDAŁO SIĘ");
        };
        f.cofnij = () -> { audio("setSubwooferLPFValue", v[1]); return "granica z powrotem → " + audio("getSubwooferLPFValue"); };
        l.add(f);

        Sterowanie.Proba r = new Sterowanie.Proba("Gdzie jest podpięty subwoofer", "X5 da cały dźwięk na przód (6 s), potem cały na tył (6 s) i wróci. Słuchaj TYLKO subwoofera.", 1)
                .pyt("Subwoofer – podpięcie", "Kiedy subwoofer cichł?", "Na przodzie", "Na tyle", "Nigdy", "Nie wiem");
        r.zrob = () -> {
            int[] p = audio("getBalancePos").tablica(), w = audio("getBalanceRectWidthHeight").tablica();
            if (p == null || p.length < 2) throw new Sterowanie.Pomin("korektor nie podaje balansu");
            v[2] = p[0]; v[3] = p[1];
            int wys = w != null && w.length >= 2 ? w[1] : 24;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBalance", p[0], p[1]));
            r.zmiana = true;
            r.postep = "Cały dźwięk na PRZÓD";
            audio("setBalance", p[0], 0);
            String a = audio("getBalancePos").tekst;
            Thread.sleep(6000);
            r.postep = "Cały dźwięk na TYŁ";
            audio("setBalance", p[0], wys);
            String b = audio("getBalancePos").tekst;
            Thread.sleep(6000);
            return "było " + Arrays.toString(p) + " w polu " + Arrays.toString(w) + "; przód " + a + ", tył " + b;
        };
        r.cofnij = () -> { audio("setBalance", v[2], v[3]); return "z powrotem → " + audio("getBalancePos"); };
        l.add(r);

        Sterowanie.Proba t = new Sterowanie.Proba("Niskie tony", "X5 zatrzyma muzykę i zagra 9 tonów, od bardzo niskiego do wyższego. Ustaw zwykłą głośność. Patrz na liczbę, gdy subwoofer zagra mocno.", 1)
                .pyt("Niskie tony – od", "Od którego tonu bas był mocny?", "25–30", "35–40", "50–60", "80 i wyżej", "Nie było")
                .pyt2("Niskie tony – drżenie", "Coś drżało albo trzeszczało?", "Nic", "Przy niskich", "Przy wyższych");
        t.zrob = () -> {
            Glowna g = c instanceof Glowna ? (Glowna) c : null;
            boolean grala = g != null && g.odt.jest() && g.odt.gra();
            if (grala) { H.post(() -> g.odt.pauza()); Thread.sleep(1500); }
            StringBuilder w = new StringBuilder("zagrane:");
            try {
                for (int hz : new int[] { 25, 30, 35, 40, 50, 60, 80, 100, 120 }) { t.postep = "Ton " + hz + " Hz"; ton(hz, 2000); w.append(' ').append(hz); Thread.sleep(500); }
            } finally { if (grala) H.post(() -> g.odt.graj()); }
            return w + " Hz";
        };
        l.add(t);

        Sterowanie.Proba ab = new Sterowanie.Proba("Które brzmienie lepsze?", "Włącz muzykę z mocnym basem. X5 zagra na zmianę „1” i „2”, po 7 s, dwa razy. Jedno z nich to Twoje ustawienie – nie mówię które.", 1)
                .pyt("Brzmienie – które lepsze", "Które brzmiało lepiej?", "1", "2", "Bez różnicy");
        ab.zrob = () -> {
            Integer b0 = audio("getBass").liczba(), s0 = audio("getSubwooferLevel").liczba();
            if (b0 == null) throw new Sterowanie.Pomin("korektor nie podaje basu");
            int[] z = audio("getBassRange").zakres();
            v[0] = s0 == null ? -1 : s0; v[1] = b0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBass", b0));
            if (s0 != null) zapamietaj(c, usl(U_AUDIO, AUDIO, "setSubwooferLevel", s0));
            ab.zmiana = true;
            int b1 = Math.max(z == null ? b0 - 4 : z[0], b0 - 4);
            for (int i = 0; i < 4; i++) {
                boolean moje = i % 2 == 0;   // „1” = propozycja X5: mniej basu w głośnikach, więcej w subwooferze
                ab.postep = "Gra  " + (moje ? "1" : "2");
                audio("setBass", moje ? b1 : b0);
                if (s0 != null) audio("setSubwooferLevel", moje ? s0 + 2 : s0);
                Thread.sleep(7000);
            }
            log("  1 = propozycja X5 (bas " + b1 + ", subwoofer +2), 2 = ustawienie właściciela (bas " + b0 + ", subwoofer " + s0 + ")");
            return "Zagrane. Co było czym, jest w raporcie.";
        };
        ab.cofnij = () -> { audio("setBass", v[1]); if (v[0] >= 0) audio("setSubwooferLevel", v[0]); return "Twoje ustawienie wróciło: bas " + audio("getBass"); };
        l.add(ab);

        final android.media.audiofx.AudioEffect[] ef = new android.media.audiofx.AudioEffect[1];
        Sterowanie.Proba d = new Sterowanie.Proba("Dokładny korektor X5", "X5 włączy na 8 s własny korektor z 10 suwakami i ochroną przed trzeszczeniem: mocniejszy dół, mniej dudnienia, jaśniejsza góra. Potem go wyłączy.", 8)
                .pyt("Dokładny korektor", "Słychać było zmianę?", "Tak, czysto", "Tak, ale trzeszczy", "Nie", "Nie wiem");
        d.zrob = () -> {
            if (android.os.Build.VERSION.SDK_INT < 28) throw new Sterowanie.Pomin("za stary Android");
            ef[0] = dokladny();
            d.zmiana = true;
            return "10 pasm + ogranicznik, włączony: " + ef[0].getEnabled();
        };
        d.cofnij = () -> { try { ef[0].setEnabled(false); ef[0].release(); } catch (Throwable ignored) { } return "korektor X5 wyłączony"; };
        l.add(d);

        Sterowanie.Proba p = new Sterowanie.Proba("Suwak na żywo", "X5 płynnie zjedzie basem w dół i wróci – tak, jakbyś przesuwał suwak palcem.", 1)
                .pyt("Suwak na żywo", "Jak zmieniał się dźwięk?", "Płynnie", "Trzaski albo przerwy", "Nic się nie zmieniło");
        p.zrob = () -> {
            Integer b0 = audio("getBass").liczba();
            if (b0 == null) throw new Sterowanie.Pomin("korektor nie podaje basu");
            int[] z = audio("getBassRange").zakres();
            int min = Math.max(z == null ? b0 - 8 : z[0], b0 - 8);
            v[1] = b0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setBass", b0));
            p.zmiana = true;
            long naj = 0, suma = 0; int n = 0;
            for (int k = 0; k < 2; k++) {
                for (int b = b0; b >= min; b--) { long x = SystemClock.elapsedRealtime(); wolaj(U_AUDIO, AUDIO, "setBass", b); x = SystemClock.elapsedRealtime() - x; naj = Math.max(naj, x); suma += x; n++; Thread.sleep(120); }
                for (int b = min; b <= b0; b++) { long x = SystemClock.elapsedRealtime(); wolaj(U_AUDIO, AUDIO, "setBass", b); x = SystemClock.elapsedRealtime() - x; naj = Math.max(naj, x); suma += x; n++; Thread.sleep(120); }
            }
            return n + " zmian (" + b0 + " ↔ " + min + "), radio odpowiada średnio w " + suma / Math.max(1, n) + " ms, najdłużej " + naj + " ms";
        };
        p.cofnij = () -> { audio("setBass", v[1]); return "bas z powrotem → " + audio("getBass"); };
        l.add(p);

        if (c instanceof Glowna) {
            final Glowna g = (Glowna) c;
            Sterowanie.Proba m = new Sterowanie.Proba("Głos a muzyka", "Zostaw muzykę włączoną. X5 powie jedno zdanie, a muzyka ma na ten czas przycichnąć.", 0)
                    .pyt("Głos a muzyka", "Co zrobiła muzyka?", "Przycichła i wróciła", "Zatrzymała się", "Grała tak samo", "Nie było głosu");
            m.zrob = () -> {
                String przed = audio("getTopAudioFocusPkg").tekst;
                H.post(() -> g.nawi.powiedz("Za dwieście metrów skręć w prawo, w ulicę Nadbystrzycką"));
                Thread.sleep(3500);
                String w = audio("getTopAudioFocusPkg").tekst;
                Thread.sleep(5000);
                return "dźwięk miał: " + przed + " → " + w + " → " + audio("getTopAudioFocusPkg") + "; gra dalej: " + (g.odt.jest() && g.odt.gra() ? "tak" : "NIE");
            };
            l.add(m);
        }

        final long[] sen = new long[1];
        Sterowanie.Proba q = new Sterowanie.Proba("Czy ustawienia przetrwają zgaszenie auta", "X5 zmieni soprany o 2. Stuknij „Zrób”, zgaś auto i odczekaj, aż ekran zgaśnie i minie minuta. Odpal – X5 sam sprawdzi i wróci do Twoich.", 1);
        q.mozeStop = true;
        q.zrob = () -> {
            Integer t0 = audio("getTreble").liczba();
            if (t0 == null) throw new Sterowanie.Pomin("korektor nie podaje sopranów");
            int[] z = audio("getTrebleRange").zakres();
            int cel = z == null || t0 + 2 <= z[1] ? t0 + 2 : t0 - 2;
            v[0] = t0;
            zapamietaj(c, usl(U_AUDIO, AUDIO, "setTreble", t0));
            q.zmiana = true;
            audio("setTreble", cel);
            String przed = stanDzwieku();
            long r0 = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis(), od = SystemClock.elapsedRealtime();
            sen[0] = 0;
            while (!q.stop && SystemClock.elapsedRealtime() - od < 8 * 60_000L) {
                sen[0] = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis() - r0;
                q.postep = sen[0] > 5000 ? "Radio spało – sprawdzam…" : "Zgaś auto. Czekam, aż radio zaśnie.";
                if (sen[0] > 5000) { Thread.sleep(8000); break; }
                Thread.sleep(1000);
            }
            String po = stanDzwieku();
            log("  przed: " + przed + "\n  po:    " + po);
            if (sen[0] <= 5000) return "radio nie zasnęło – NIE UDAŁO SIĘ sprawdzić";
            return "radio spało " + sen[0] / 1000 + " s; ustawienia " + (przed.equals(po) ? "ZOSTAŁY ✓" : "ZMIENIŁY SIĘ (szczegóły w raporcie)");
        };
        q.cofnij = () -> { audio("setTreble", v[0]); return "soprany z powrotem → " + audio("getTreble"); };
        l.add(q);
    }

    private static String stanDzwieku() {
        StringBuilder s = new StringBuilder();
        for (String x : new String[] { "getBass", "getMiddle", "getTreble", "getBalancePos", "isLoudnessOn", "getLoudness", "getSubwooferLevel", "getSubwooferLPFValue", "getCurrentEqStyle", "getNaviAudioRate" })
            s.append(x.replaceFirst("^get", "")).append('=').append(wolaj(U_AUDIO, AUDIO, x).tekst).append("; ");
        return s.toString();
    }

    /** Czysty ton z łagodnym początkiem i końcem, na 1/3 pełnej skali – nie szkodzi głośnikom przy zwykłej głośności. */
    static short[] probkiTonu(int hz, int ms, int fs) {
        int n = fs * ms / 1000, r = fs / 8;
        short[] p = new short[n];
        for (int i = 0; i < n; i++) {
            double o = Math.min(1, Math.min(i, n - 1 - i) / (double) r);
            p[i] = (short) (Math.sin(2 * Math.PI * hz * i / fs) * 0.33 * 32767 * o * o * (3 - 2 * o));
        }
        return p;
    }

    private static void ton(int hz, int ms) throws InterruptedException {
        int fs = 44100;
        short[] p = probkiTonu(hz, ms, fs);
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, fs, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, p.length * 2, AudioTrack.MODE_STATIC);
        try { t.write(p, 0, p.length); t.play(); Thread.sleep(ms + 100); } finally { t.release(); }
    }

    @android.annotation.TargetApi(28)
    private static android.media.audiofx.AudioEffect dokladny() {
        float[] hz = { 45, 80, 125, 250, 500, 1000, 2000, 4000, 8000, 20000 }, db = { 5, 4, -1, -3, -1, 0, 1, 2, 3, 3 };
        android.media.audiofx.DynamicsProcessing.Config.Builder b = new android.media.audiofx.DynamicsProcessing.Config.Builder(
                android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, 2, true, hz.length, false, 0, false, 0, true);
        android.media.audiofx.DynamicsProcessing.Eq eq = new android.media.audiofx.DynamicsProcessing.Eq(true, true, hz.length);
        for (int i = 0; i < hz.length; i++) eq.setBand(i, new android.media.audiofx.DynamicsProcessing.EqBand(true, hz[i], db[i]));
        b.setPreEqAllChannelsTo(eq);
        b.setLimiterAllChannelsTo(new android.media.audiofx.DynamicsProcessing.Limiter(true, true, 0, 1, 60, 10, -2, 0));
        b.setInputGainAllChannelsTo(-3);
        android.media.audiofx.DynamicsProcessing d = new android.media.audiofx.DynamicsProcessing(1000, 0, b.build());
        d.setEnabled(true);
        return d;
    }

    // ================================================================== EKRAN, GŁOŚNOŚĆ, WIADOMOŚCI, ŁĄCZNOŚĆ
    static volatile boolean przejmijGlosnosc = false;   // tylko w próbie „Własny pasek – przyciski na radiu”
    static volatile String gdzieFabryczne = null;

    static void ekran(Glowna g, List<Sterowanie.Proba> l) {
        final View[] czarny = new View[1];
        Sterowanie.Proba w = new Sterowanie.Proba("Wygaszenie ekranu", "X5 zrobi ekran całkiem czarny na 4 s i wróci.", 4).pyt("Ekran – wygaszenie", "Jaki był ekran?", "Całkiem czarny", "Czarny, ale lekko świecił", "Nic się nie stało");
        w.zrob = () -> {
            w.zmiana = true;
            H.post(() -> {
                czarny[0] = new View(g); czarny[0].setBackgroundColor(0xFF000000); czarny[0].setTranslationZ(900);
                g.addContentView(czarny[0], new FrameLayout.LayoutParams(-1, -1));
                jasnosc(g, 0f);
            });
            return "czarne tło i jasność okna 0";
        };
        w.cofnij = () -> { H.post(() -> { if (czarny[0] != null && czarny[0].getParent() != null) ((android.view.ViewGroup) czarny[0].getParent()).removeView(czarny[0]); jasnosc(g, -1f); }); return "ekran z powrotem"; };
        l.add(w);

        final int[] v = new int[2];
        Sterowanie.Proba n = new Sterowanie.Proba("Głośność nawigacji osobno", "Zostaw muzykę włączoną. X5 powie to samo zdanie dwa razy: raz cicho, raz głośno. Potem wróci.", 1)
                .pyt("Głośność nawigacji osobno", "Drugie zdanie było głośniejsze?", "Tak", "Nie", "Nie było głosu");
        n.zrob = () -> {
            AudioManager am = (AudioManager) g.getSystemService(Context.AUDIO_SERVICE);
            StringBuilder o = new StringBuilder("strumienie:");
            for (int i : new int[] { 0, 3, 5, 6, 11 }) try { o.append(' ').append(i).append('=').append(am.getStreamVolume(i)).append('/').append(am.getStreamMaxVolume(i)); } catch (Throwable ignored) { }
            log("  " + o);
            Integer r0 = audio("getNaviAudioRate").liczba();
            if (r0 == null) throw new Sterowanie.Pomin("radio nie podaje głośności nawigacji");
            v[0] = r0;
            zapamietaj(g, usl(U_AUDIO, AUDIO, "setNaviAudioRate", r0));
            n.zmiana = true;
            int gora = r0 <= 10 ? 10 : 100, dol = r0 <= 10 ? 2 : 20;
            StringBuilder s = new StringBuilder("było " + r0);
            for (int x : new int[] { dol, gora }) {
                audio("setNaviAudioRate", x);
                s.append(" → ").append(audio("getNaviAudioRate"));
                n.postep = x == dol ? "Pierwsze zdanie" : "Drugie zdanie";
                H.post(() -> g.nawi.powiedz("Za sto metrów skręć w lewo"));
                Thread.sleep(6000);
            }
            return s.toString();
        };
        n.cofnij = () -> { audio("setNaviAudioRate", v[0]); return "z powrotem → " + audio("getNaviAudioRate"); };
        l.add(n);

        final Sterowanie.Proba p1 = pasek(g, "Własny pasek – przyciski na radiu", "Stuknij „Zrób” i przez 15 s naciskaj głośniej i ciszej NA RADIU. X5 sam zmieni głośność i pokaże u góry swój pasek.", "Pasek – radio", true, null);
        p1.pyt2("Pasek – działa", "Głośność się zmieniała?", "Tak", "Nie");
        l.add(p1);
        final Sterowanie.Proba p2 = pasek(g, "Własny pasek – kierownica", "Stuknij „Zrób” i przez 15 s naciskaj głośniej i ciszej NA KIEROWNICY. X5 tylko patrzy na głośność i pokazuje u góry swój pasek.", "Pasek – kierownica", false, null);
        p2.pyt2("Pasek – miejsce", "Gdzie było okienko fabryczne?", "U góry", "Na środku", "U dołu", "Z boku", "Nie było");
        l.add(p2);
        Sterowanie.Proba p3 = pasek(g, "Zakrycie fabrycznego okienka", "Jeszcze raz: przez 15 s naciskaj głośniej i ciszej na kierownicy. X5 położy swój duży pasek dokładnie na fabrycznym.", "Pasek – zakrycie", false, () -> gdzieFabryczne)
                .zapas("widać było fabryczne okienko", o -> {
                    String a = String.valueOf(o.get("Pasek – radio")), b = String.valueOf(o.get("Pasek – kierownica"));
                    gdzieFabryczne = o.get("Pasek – miejsce");
                    return a.matches("Oba|Tylko fabryczne") || b.matches("Oba|Tylko fabryczne");
                });
        p3.pytanie = "Czy X5 zakrył fabryczne?"; p3.opcje = new String[] { "Tak, całe", "Częściowo", "Nie, jest na wierzchu", "Nie" };
        l.add(p3);

        l.add(wiadomosci(g));

        Sterowanie.Proba wf = new Sterowanie.Proba("Przełącznik Wi-Fi", "X5 wyłączy Wi-Fi na 5 s i włączy z powrotem.", 5);
        wf.zrob = () -> {
            WifiManager wm = (WifiManager) g.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (!wm.isWifiEnabled()) throw new Sterowanie.Pomin("Wi-Fi jest wyłączone");
            zapamietaj(g, new JSONObject().put("wf", true));
            wf.zmiana = true;
            boolean ok = wm.setWifiEnabled(false);
            Thread.sleep(2500);
            return "Android " + (ok ? "przyjął" : "odmówił") + ", Wi-Fi teraz: " + (wm.isWifiEnabled() ? "włączone – NIE UDAŁO SIĘ (zostaje okienko systemu)" : "wyłączone ✓");
        };
        wf.cofnij = () -> { WifiManager wm = (WifiManager) g.getApplicationContext().getSystemService(Context.WIFI_SERVICE); if (!wm.isWifiEnabled()) wm.setWifiEnabled(true); Thread.sleep(3000); return "Wi-Fi z powrotem: " + (wm.isWifiEnabled() ? "włączone" : "WYŁĄCZONE"); };
        l.add(wf);

        Sterowanie.Proba bt = new Sterowanie.Proba("Przełącznik Bluetooth", "X5 wyłączy Bluetooth na 5 s i włączy. Muzyka na chwilę zniknie, iPhone sam połączy się z powrotem (do 30 s).", 5)
                .pyt("Bluetooth – powrót", "iPhone połączył się sam?", "Tak", "Nie");
        bt.zrob = () -> {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null || !a.isEnabled()) throw new Sterowanie.Pomin("Bluetooth jest wyłączony");
            zapamietaj(g, new JSONObject().put("bt", true));
            bt.zmiana = true;
            boolean ok = a.disable();
            Thread.sleep(3000);
            return "Android " + (ok ? "przyjął" : "odmówił") + ", Bluetooth teraz: " + (a.isEnabled() ? "włączony – NIE UDAŁO SIĘ" : "wyłączony ✓");
        };
        bt.cofnij = () -> {
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (!a.isEnabled()) a.enable();
            for (int i = 0; i < 30; i++) { Thread.sleep(1000); if (a.isEnabled() && polaczony(a, 16)) return "iPhone połączony po " + (i + 1) + " s"; }
            return "Bluetooth " + (a.isEnabled() ? "włączony" : "WYŁĄCZONY") + ", iPhone jeszcze się nie połączył";
        };
        l.add(bt);
    }

    static boolean polaczony(BluetoothAdapter a, int profil) {
        try { return a.getProfileConnectionState(profil) == BluetoothProfile.STATE_CONNECTED; } catch (Throwable t) { return false; }
    }

    private static void jasnosc(Glowna g, float j) { WindowManager.LayoutParams a = g.getWindow().getAttributes(); a.screenBrightness = j; g.getWindow().setAttributes(a); }

    // ------------------------------------------------------------------ pasek głośności
    interface Miejsce { String gdzie(); }

    private static Sterowanie.Proba pasek(Glowna g, String tytul, String opis, String klucz, boolean przejmij, Miejsce zakryj) {
        final int[] bylo = new int[1];
        Sterowanie.Proba p = new Sterowanie.Proba(tytul, opis, 0).pyt(klucz, "Co było widać?", "Tylko pasek X5", "Oba", "Tylko fabryczne", "Nic");
        p.zrob = () -> {
            if (!Settings.canDrawOverlays(g)) throw new Sterowanie.Pomin("X5 nie ma zgody na wyświetlanie nad innymi");
            Integer g0 = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
            if (g0 == null) throw new Sterowanie.Pomin("radio nie podaje głośności");
            int[] z = wolaj(U_AUDIO, AUDIO, "getMasterVolumeRange").zakres();
            int max = z == null ? 40 : z[1], zmian = 0, ost = g0;
            bylo[0] = g0;
            zapamietaj(g, usl(U_AUDIO, AUDIO, "setMasterVolume", g0));
            p.zmiana = true;
            java.util.Set<String> okna = new java.util.LinkedHashSet<>();
            String przed = okna(null);
            Pasek pas = new Pasek(g, max, zakryj == null ? null : String.valueOf(zakryj.gdzie()));
            przejmijGlosnosc = przejmij;
            try {
                long k = System.currentTimeMillis() + 15_000;
                while (System.currentTimeMillis() < k) {
                    Thread.sleep(120);
                    p.postep = "Naciskaj – jeszcze " + (k - System.currentTimeMillis()) / 1000 + " s, głośność " + ost;
                    Integer x = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
                    if (x == null || x == ost) continue;
                    ost = x; zmian++;
                    pas.pokaz(x);
                    okna(okna);
                }
            } finally { przejmijGlosnosc = false; pas.schowaj(); }
            log("  okna przed: " + przed + "\n  okna przy zmianie głośności: " + okna);
            return "zmian głośności: " + zmian + (zmian == 0 ? " – NIE UDAŁO SIĘ (nic nie przyszło)" : "") + ", głośność " + g0 + " → " + ost + " z " + max;
        };
        p.cofnij = () -> { audio("setMasterVolume", bylo[0]); return "głośność z powrotem → " + audio("getMasterVolume"); };
        return p;
    }

    /** Naciśnięty przycisk głośności na radiu w czasie próby – głośność zmienia X5. */
    static void glosnosc(int o) {
        new Thread(() -> {
            Integer x = wolaj(U_AUDIO, AUDIO, "getMasterVolume").liczba();
            if (x == null) return;
            int[] z = wolaj(U_AUDIO, AUDIO, "getMasterVolumeRange").zakres();
            audio("setMasterVolume", Math.max(0, Math.min(z == null ? 40 : z[1], x + o)));
        }, "pasek-glosnosc").start();
    }

    /** Okna na ekranie (warstwa, aplikacja, położenie) – żeby wiedzieć, gdzie radio rysuje swój pasek. */
    static String okna(java.util.Set<String> zbior) {
        Klawisze k = Klawisze.ja;
        if (k == null) return "usługa X5 w Ułatwieniach dostępu wyłączona";
        StringBuilder s = new StringBuilder();
        try {
            for (AccessibilityWindowInfo w : k.getWindows()) {
                Rect r = new Rect(); w.getBoundsInScreen(r);
                AccessibilityNodeInfo n = w.getRoot();
                String o = "[" + w.getLayer() + " typ " + w.getType() + " " + (n == null ? "?" : n.getPackageName()) + " " + r.toShortString() + "]";
                s.append(o).append(' ');
                if (zbior != null && zbior.size() < 40) zbior.add(o);
            }
        } catch (Throwable t) { return t.getClass().getSimpleName(); }
        return s.toString();
    }

    private static final class Pasek {
        final Context a; final Glowna g; final int max; final String zakryj;
        LinearLayout w; TextView t; View wyp, pusty;
        final Runnable chowaj = this::zdejmij;
        Pasek(Glowna g, int max, String zakryj) { this.g = g; a = g.getApplicationContext(); this.max = Math.max(1, max); this.zakryj = zakryj; }

        void pokaz(int v) {
            H.post(() -> {
                try {
                    if (w == null) {
                        w = Ui.poziom(a, 20);
                        w.setGravity(Gravity.CENTER_VERTICAL);
                        w.setPadding(34, 0, 34, 0);
                        w.setBackground(Ui.pelne(g.m.ciemny ? 0xFF22201E : 0xFFFFFFFF, 30, 0x30808080, 2));
                        w.addView(Ui.tekst(a, "Głośność", 24, g.m.txt, Ui.J500), Ui.lp(Ui.WRAP, Ui.WRAP));
                        LinearLayout b = Ui.poziom(a, 0);
                        b.setBackground(Ui.pelne(0x40808080, 8, 0, 0));
                        wyp = new View(a); wyp.setBackground(Ui.pelne(g.m.akcent, 8, 0, 0));
                        pusty = new View(a);
                        b.addView(wyp, Ui.lpW(0, 16, 1)); b.addView(pusty, Ui.lpW(0, 16, 1));
                        w.addView(b, Ui.lpW(0, 16, 1));
                        t = Ui.tekst(a, "", 32, g.m.txt, Ui.J600);
                        t.setGravity(Gravity.END);
                        w.addView(t, Ui.lp(64, Ui.WRAP));
                        boolean duzy = zakryj != null;
                        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(duzy ? 1240 : 700, duzy ? ("Na środku".equals(zakryj) ? 420 : 240) : 96, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
                        lp.gravity = Gravity.CENTER_HORIZONTAL | ("Na środku".equals(zakryj) ? Gravity.CENTER_VERTICAL : "U dołu".equals(zakryj) ? Gravity.BOTTOM : Gravity.TOP);
                        lp.y = duzy ? 0 : 16;
                        ((WindowManager) a.getSystemService(Context.WINDOW_SERVICE)).addView(w, lp);
                    }
                    t.setText(String.valueOf(v));
                    ((LinearLayout.LayoutParams) wyp.getLayoutParams()).weight = Math.max(0.001f, v);
                    ((LinearLayout.LayoutParams) pusty.getLayoutParams()).weight = Math.max(0.001f, max - v);
                    wyp.requestLayout();
                    H.removeCallbacks(chowaj); H.postDelayed(chowaj, 2500);
                } catch (Throwable e) { log("  pasek X5: " + e); }
            });
        }
        void schowaj() { H.postDelayed(chowaj, 600); }
        private void zdejmij() { if (w == null) return; try { ((WindowManager) a.getSystemService(Context.WINDOW_SERVICE)).removeView(w); } catch (Throwable ignored) { } w = null; }
    }

    // ------------------------------------------------------------------ wiadomości z iPhone'a
    private static Sterowanie.Proba wiadomosci(Glowna g) {
        Sterowanie.Proba p = new Sterowanie.Proba("Wiadomości z iPhone'a", "Na iPhonie: Ustawienia → Bluetooth → ⓘ przy radiu → włącz „Pokaż powiadomienia”. Stuknij „Sprawdź” i poproś kogoś o SMS-a. X5 czeka 2 minuty.", 0)
                .pyt("Wiadomości – iPhone", "Był tam przełącznik „Pokaż powiadomienia”?", "Tak, włączony", "Nie ma go", "Nie sprawdzałem");
        p.mozeStop = true;
        p.zrob = () -> {
            String[] zg = { Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS };
            if (g.checkSelfPermission(zg[0]) != PackageManager.PERMISSION_GRANTED || g.checkSelfPermission(zg[1]) != PackageManager.PERMISSION_GRANTED) {
                p.postep = "Android pyta o SMS-y – wybierz „Zezwól”";
                H.post(() -> g.requestPermissions(zg, 13));
                for (int i = 0; i < 30 && g.checkSelfPermission(zg[1]) != PackageManager.PERMISSION_GRANTED; i++) Thread.sleep(500);
            }
            final Object[] mapa = new Object[1];
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a == null) throw new Sterowanie.Pomin("brak Bluetooth");
            log("  radio obsługuje SMS-y po Bluetooth: " + DiagDodatki.mapKlient(g));
            boolean jest = a.getProfileProxy(g.getApplicationContext(), new BluetoothProfile.ServiceListener() {
                @Override public void onServiceConnected(int x, BluetoothProfile b) { mapa[0] = b; }
                @Override public void onServiceDisconnected(int x) { }
            }, 18);
            for (int i = 0; i < 20 && jest && mapa[0] == null; i++) Thread.sleep(200);
            StringBuilder s = new StringBuilder();
            if (mapa[0] == null) s.append("radio nie udostępnia SMS-ów po Bluetooth; ");
            else if (((BluetoothProfile) mapa[0]).getConnectedDevices().isEmpty()) {
                s.append("SMS-y nie były połączone; ");
                for (BluetoothDevice d : a.getBondedDevices()) {   // druga droga: X5 prosi o połączenie samych wiadomości
                    String w;
                    try { w = String.valueOf(mapa[0].getClass().getMethod("connect", BluetoothDevice.class).invoke(mapa[0], d)); } catch (Throwable t) { Throwable q = t.getCause() != null ? t.getCause() : t; w = q.getClass().getSimpleName(); }
                    s.append("proszę o połączenie: ").append(w).append("; ");
                    Thread.sleep(2500);
                }
            }
            final int[] ile = new int[1];
            BroadcastReceiver o = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { ile[0]++; log("  SMS przyszedł: pola " + (i.getExtras() == null ? "brak" : i.getExtras().keySet())); } };
            IntentFilter f = new IntentFilter(Jazda.SMS_AKCJA);
            if (android.os.Build.VERSION.SDK_INT >= 33) g.registerReceiver(o, f, Context.RECEIVER_EXPORTED); else g.registerReceiver(o, f);
            try {
                long k = System.currentTimeMillis() + 120_000;
                while (!p.stop && ile[0] == 0 && System.currentTimeMillis() < k) {
                    boolean pol = mapa[0] != null && !((BluetoothProfile) mapa[0]).getConnectedDevices().isEmpty();
                    p.postep = (pol ? "Połączone. " : "Jeszcze niepołączone. ") + "Czekam na SMS-a: " + (k - System.currentTimeMillis()) / 1000 + " s";
                    Thread.sleep(500);
                }
                if (ile[0] == 0 && mapa[0] != null) for (BluetoothDevice d : ((BluetoothProfile) mapa[0]).getConnectedDevices())
                    try { log("  nieprzeczytane – prośba: " + mapa[0].getClass().getMethod("getUnreadMessages", BluetoothDevice.class).invoke(mapa[0], d)); Thread.sleep(6000); } catch (Throwable t) { log("  nieprzeczytane: " + t.getClass().getSimpleName()); }
                boolean pol = mapa[0] != null && !((BluetoothProfile) mapa[0]).getConnectedDevices().isEmpty();
                s.append("połączone: ").append(pol ? "tak" : "nie").append("; ").append(ile[0] == 0 ? "SMS nie przyszedł – NIE UDAŁO SIĘ" : "SMS PRZYSZEDŁ ✓");
            } finally {
                try { g.unregisterReceiver(o); } catch (Throwable ignored) { }
                if (mapa[0] != null) try { a.closeProfileProxy(18, (BluetoothProfile) mapa[0]); } catch (Throwable ignored) { }
            }
            try (Cursor k = g.getContentResolver().query(Uri.parse("content://sms"), new String[] { "_id" }, null, null, null)) { s.append("; w pamięci radia: ").append(k == null ? "brak" : k.getCount()); }
            catch (Throwable t) { s.append("; pamięć radia: ").append(t.getClass().getSimpleName()); }
            return s.toString();
        };
        return p;
    }

    // ================================================================== ROZMOWA
    private static BluetoothDevice telefon(Object h) throws Exception {
        List<?> u = (List<?>) h.getClass().getMethod("getConnectedDevices").invoke(h);
        return u == null || u.isEmpty() ? null : (BluetoothDevice) u.get(0);
    }

    private static String powod(Throwable t) { Throwable q = t.getCause() != null ? t.getCause() : t; return q.getClass().getSimpleName() + (q.getMessage() == null ? "" : ": " + q.getMessage()); }

    /** Rozmowa na iPhone'a na 8 s i z powrotem do auta; zapas: przycisk w fabrycznym oknie rozmowy. */
    static String naTelefon() {
        Object h = Sterowanie.hfp();
        String w;
        try {
            BluetoothDevice d = h == null ? null : telefon(h);
            if (d == null) w = "radio nie udostępnia profilu telefonu";
            else {
                String a = stanDzwieku(h, d);
                Object o = h.getClass().getMethod("disconnectAudio", BluetoothDevice.class).invoke(h, d);
                Thread.sleep(8000);
                String b = stanDzwieku(h, d);
                Object p = h.getClass().getMethod("connectAudio", BluetoothDevice.class).invoke(h, d);
                Thread.sleep(2500);
                return "na telefon: " + o + " (dźwięk " + a + " → " + b + "), z powrotem: " + p + " (" + stanDzwieku(h, d) + ")";
            }
        } catch (Throwable t) { w = powod(t); }
        String k = stuknij("(?i).*(transfer|switch|privat|handset|to_?phone|phone_?mode|audio_?(out|chan|route)|przelacz|przełącz|na telefon).*");
        if (k != null) { try { Thread.sleep(8000); } catch (InterruptedException ignored) { } return w + "; przycisk fabryczny „" + k + "” stuknięty, po 8 s jeszcze raz: " + stuknij("(?i).*(transfer|switch|privat|handset|to_?phone|phone_?mode|audio_?(out|chan|route)|przelacz|przełącz|na telefon).*"); }
        return w + "; przycisku w oknie fabrycznym nie znalazłem";
    }

    private static String stanDzwieku(Object h, BluetoothDevice d) {
        try { Object x = h.getClass().getMethod("getAudioState", BluetoothDevice.class).invoke(h, d); return "2".equals(String.valueOf(x)) ? "w aucie" : "0".equals(String.valueOf(x)) ? "w telefonie" : String.valueOf(x); } catch (Throwable t) { return "?"; }
    }

    /** Klawisze 1, 2, 3 w czasie rozmowy (infolinie). */
    static String klawisze() {
        Object h = Sterowanie.hfp();
        try {
            BluetoothDevice d = h == null ? null : telefon(h);
            if (d == null) return "radio nie udostępnia profilu telefonu";
            StringBuilder s = new StringBuilder();
            for (char x : new char[] { '1', '2', '3' }) { s.append(x).append(": ").append(h.getClass().getMethod("sendDTMF", BluetoothDevice.class, byte.class).invoke(h, d, (byte) x)).append(' '); Thread.sleep(700); }
            return s.toString().trim();
        } catch (Throwable t) { return powod(t); }
    }

    /** Co jest w fabrycznym oknie rozmowy (nazwy przycisków, bez numerów) – zapasowa droga dla każdej funkcji. */
    static void opiszOkno() {
        Klawisze k = Klawisze.ja;
        if (k == null) { log("  okno rozmowy: usługa X5 w Ułatwieniach dostępu wyłączona"); return; }
        try {
            for (AccessibilityWindowInfo w : k.getWindows()) {
                AccessibilityNodeInfo n = w.getRoot();
                if (n == null || k.getPackageName().contentEquals(String.valueOf(n.getPackageName()))) continue;
                Rect r = new Rect(); w.getBoundsInScreen(r);
                log("  OKNO " + n.getPackageName() + " warstwa " + w.getLayer() + " " + r.toShortString());
                int[] ile = { 0 };
                spisz(n, ile);
            }
        } catch (Throwable t) { log("  okno rozmowy: " + t); }
    }

    private static void spisz(AccessibilityNodeInfo n, int[] ile) {
        if (n == null || ile[0] > 80) return;
        if (n.isClickable()) {
            ile[0]++;
            Rect r = new Rect(); n.getBoundsInScreen(r);
            log("    przycisk " + nazwa(n) + " " + r.toShortString() + (n.isEnabled() ? "" : " (nieaktywny)"));
        }
        for (int i = 0; i < n.getChildCount(); i++) spisz(n.getChild(i), ile);
    }

    private static String nazwa(AccessibilityNodeInfo n) {
        String id = n.getViewIdResourceName();
        return (id == null ? "?" : id.substring(id.indexOf('/') + 1)) + (n.getContentDescription() == null ? "" : " „" + Sterowanie.bez(n.getContentDescription().toString()) + "”") + (n.getText() == null ? "" : " tekst „" + Sterowanie.bez(n.getText().toString()) + "”");
    }

    /** Stuka przycisk w oknie rozmowy radia (tylko com.imotor.dialer), którego nazwa pasuje do wzorca. */
    private static String stuknij(String wzor) {
        Klawisze k = Klawisze.ja;
        if (k == null) return null;
        try {
            for (AccessibilityWindowInfo w : k.getWindows()) {
                AccessibilityNodeInfo n = w.getRoot();
                if (n == null || !"com.imotor.dialer".contentEquals(String.valueOf(n.getPackageName()))) continue;
                String x = szukaj(n, wzor);
                if (x != null) return x;
            }
        } catch (Throwable t) { log("  przycisk w oknie rozmowy: " + t); }
        return null;
    }

    private static String szukaj(AccessibilityNodeInfo n, String wzor) {
        if (n == null) return null;
        if (n.isClickable() && n.isEnabled() && nazwa(n).matches(wzor)) return n.performAction(AccessibilityNodeInfo.ACTION_CLICK) ? nazwa(n) : null;
        for (int i = 0; i < n.getChildCount(); i++) { String x = szukaj(n.getChild(i), wzor); if (x != null) return x; }
        return null;
    }

    /** Ile kontaktów ma zdjęcie (sama liczba). */
    static String zdjecia(Context c) {
        if (c.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return "brak zgody na kontakty";
        try (Cursor k = c.getContentResolver().query(android.provider.ContactsContract.Contacts.CONTENT_URI, new String[] { android.provider.ContactsContract.Contacts.PHOTO_URI }, null, null, null)) {
            int n = 0, z = 0;
            while (k != null && k.moveToNext()) { n++; if (k.getString(0) != null) z++; }
            return "kontaktów " + n + ", ze zdjęciem " + z;
        } catch (Throwable t) { return t.getClass().getSimpleName(); }
    }

    // ================================================================== polecenia asystenta (test)
    static final String[] POLECENIA = { "jedź do domu", "następna stacja", "włącz radio zet", "głośniej", "więcej basu", "następna piosenka", "zgłoś fotoradar",
            "co mam dziś w kalendarzu", "jaka będzie pogoda", "zacznij jazdę służbową", "ciemniej", "przeczytaj wiadomość" };
    private static final String[] INNE = { "jedź na następne spotkanie", "najbliższa stacja paliw", "zakończ trasę", "ile jeszcze zostało", "włącz radio", "włącz rmf", "włącz radio eska", "poprzednia stacja",
            "poprzednia piosenka", "pauza", "graj", "ciszej", "mniej basu", "subwoofer mocniej", "moje brzmienie", "co to gra", "zadzwoń ponownie", "odbierz", "odrzuć", "kiedy następne spotkanie",
            "jakie jest ograniczenie", "zakończ jazdę służbową", "gdzie stoi auto", "która godzina", "jaśniej", "tryb nocny", "zmień wygląd", "otwórz kalendarz", "dodaj do ulubionych" };

    static String[] gramatyka() {
        List<String> l = new ArrayList<>(Arrays.asList(POLECENIA));
        l.addAll(Arrays.asList(INNE));
        l.add(Mowa.HASLO); l.add("hej"); l.add("bmw"); l.add("[unk]");
        return l.toArray(new String[0]);
    }

    /** „hej bmw” także, gdy między słowami coś się wcisnęło. */
    static boolean haslo(String t) { return t.matches(".*\\bhej( \\S+)? bmw\\b.*"); }

    static boolean trafione(String polecenie, String t) { return (" " + t.toLowerCase(Locale.ROOT) + " ").contains(" " + polecenie + " "); }
}
