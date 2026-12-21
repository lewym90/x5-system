package pl.lewym90.x5;

import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.media.browse.MediaBrowser;
import android.media.session.MediaController;
import android.os.SystemClock;
import android.view.KeyEvent;

import java.util.List;

/**
 * Przełączanie źródła muzyki bez otwierania aplikacji producenta (od 1.8).
 * Po kolei, aż zacznie grać (sprawdzane po każdym kroku):
 *   1. odtwarzacz tej aplikacji, który już jest w systemie → „graj”,
 *   2. usługa muzyczna aplikacji (MediaBrowserService, tak jak łączy się Android Auto) → „graj”,
 *   3. przycisk „graj” wysłany wprost do aplikacji (jak z kierownicy),
 *   4. dawny sposób: aplikacja producenta na 3 s i powrót do X5 (można wyłączyć w Ustawieniach → System).
 * To, co zadziałało, jest zapamiętane (prefs zr_<pakiet>) – następnym razem od tego zaczynamy. Wszystko trafia do raportu.
 * Gdy nowe źródło gra, poprzednie (np. iPhone) dostaje pauzę – telefon nie gra na darmo pod radiem FM.
 */
final class Zrodla {
    /** [nazwa, pakiet odtwarzacza, aplikacja do otwarcia (sposób 4)]. */
    static final String[][] LISTA = {
            { "iPhone", Odtwarzacz.P_BT, Odtwarzacz.P_BT_APL },
            { "Radio FM", Odtwarzacz.P_FM, Odtwarzacz.P_FM },
            { "Spotify", Odtwarzacz.P_SPOTIFY, Odtwarzacz.P_SPOTIFY },
            { "YouTube", Odtwarzacz.P_YT, Odtwarzacz.P_YT },
    };
    static final String[] SPOSOBY = { "", "odtwarzacz", "usługa muzyczna", "przycisk graj", "aplikacja producenta" };

    private final Glowna g;
    private MediaBrowser przegladarka;
    private String wlaczane = "";
    /** Ostatni wynik dla pakietu (do testu w aucie i raportu): „włączam…”, „gra – …”, „nie udało się – …”. */
    private final java.util.Map<String, String> wyniki = new java.util.HashMap<>();

    String wynik(String pkg) { String w = wyniki.get(pkg); return w == null ? "" : w; }

    /** Podpis stanu – test w aucie odświeża ekran, gdy się zmieni. */
    String stan() { return wlaczane + wyniki.toString(); }
    private int proba = 0;

    Zrodla(Glowna g) { this.g = g; }

    /** Pakiet, który właśnie włączamy (chip „włączam…”), albo "". */
    String wlaczane() { return wlaczane; }

    /** Czy aplikacja źródła jest w radiu. */
    boolean jest(String[] z) { return g.zainstalowana(z[2]) || g.zainstalowana(z[1]); }

    void wlacz(String[] z) {
        if (z[1].equals(Odtwarzacz.P_YT)) {   // YouTube to filmy – i tak trzeba coś wybrać na ekranie
            if (!g.uruchomCicho(z[2])) g.toast("Brak aplikacji: " + z[0]);
            return;
        }
        IphonePierwszy.wybrano(g, z[1], "X5: źródło " + z[0]);
        final int nr = ++proba;
        wlaczane = z[1];
        wyniki.put(z[1], "włączam…");
        g.odswiezMuzykeTeraz();
        int start = Math.max(1, Math.min(3, Motyw.prefs(g).getInt("zr_" + z[1], 1)));
        g.dopiszDiag("ŹRÓDŁO: włączam " + z[0] + " (zaczynam od sposobu " + start + ": " + SPOSOBY[start] + ")");
        krok(z, nr, start, start);
    }

    /** Sposób k; po nim czekamy, czy gra. Kolejność: od zapamiętanego, potem pozostałe 1–3, na końcu 4. */
    private void krok(String[] z, int nr, int k, int pierwszy) {
        if (nr != proba) return;   // w międzyczasie wybrano inne źródło
        boolean zrobione;
        switch (k) {
            case 1: zrobione = przezOdtwarzacz(z[1]); break;
            case 2: zrobione = przezUsluge(z[1]); break;
            case 3: zrobione = przezPrzycisk(z[1]); break;
            default: zrobione = false;
        }
        long czekaj = !zrobione ? 0 : k == 2 ? 3500 : 2500;
        final long t0 = SystemClock.elapsedRealtime();
        g.h.postDelayed(new Runnable() {
            @Override public void run() {
                if (nr != proba) return;
                if (g.odt.graPakiet(z[1])) { gotowe(z, k); return; }
                if (zrobione && SystemClock.elapsedRealtime() - t0 < czekaj) { g.h.postDelayed(this, 300); return; }
                if (zrobione) g.dopiszDiag("ŹRÓDŁO: " + z[0] + " – sposób " + k + " (" + SPOSOBY[k] + ") nie zadziałał");
                int nast = nastepny(k, pierwszy);
                if (nast <= 3) { krok(z, nr, nast, pierwszy); return; }
                // 4. dawny sposób
                if (!Motyw.prefs(g).getBoolean("zr_aplikacja", true)) { koniec("żaden sposób nie zadziałał (otwieranie aplikacji producenta wyłączone)"); g.toast("Nie udało się włączyć: " + z[0]); return; }
                g.dopiszDiag("ŹRÓDŁO: " + z[0] + " – otwieram aplikację producenta (sposób 4)");
                if (!g.uruchomCicho(z[2])) { koniec("brak aplikacji"); g.toast("Brak aplikacji: " + z[0]); return; }
                g.h.postDelayed(() -> { g.wrocZAplikacji(z[2]); if (g.odt.graPakiet(z[1])) gotowe(z, 4); else koniec("nie gra nawet po otwarciu aplikacji producenta"); }, 3000);
            }
        }, zrobione ? 600 : 0);
    }

    /** Kolejność prób: zapamiętany sposób, potem pozostałe z 1–3, na końcu 4 (aplikacja producenta). */
    private static int nastepny(int k, int pierwszy) {
        int[] kol = new int[3]; kol[0] = pierwszy; int n = 1;
        for (int i = 1; i <= 3; i++) if (i != pierwszy) kol[n++] = i;
        for (int i = 0; i < n - 1; i++) if (kol[i] == k) return kol[i + 1];
        return 4;
    }

    private void gotowe(String[] z, int k) {
        g.dopiszDiag("ŹRÓDŁO: " + z[0] + " gra – zadziałał sposób " + k + " (" + SPOSOBY[k] + ")");
        if (k <= 3) Motyw.prefs(g).edit().putInt("zr_" + z[1], k).apply();
        wyniki.put(z[1], "gra – " + (k == 4 ? "przez aplikację producenta (zapas)" : "bez aplikacji producenta, sposób " + k + " (" + SPOSOBY[k] + ")"));
        g.odt.pauzaPozaPakietem(z[1]);
        rozlacz(8000);
        koniec(null);
    }

    private void koniec(String blad) {
        if (blad != null) { g.dopiszDiag("ŹRÓDŁO: " + blad); if (!wlaczane.isEmpty()) wyniki.put(wlaczane, "nie udało się – " + blad); }
        wlaczane = "";
        g.odswiezMuzykeTeraz();
    }

    // ---------------------------------------------------------------- sposoby
    private boolean przezOdtwarzacz(String pkg) {
        MediaController m = g.odt.kontrolerDla(pkg);
        if (m == null) return false;
        try { m.getTransportControls().play(); return true; } catch (Throwable t) { return false; }
    }

    private boolean przezUsluge(String pkg) {
        ComponentName cn = usluga(g.getPackageManager(), pkg);
        if (cn == null) return false;
        rozlacz(0);
        try {
            final MediaBrowser[] b = new MediaBrowser[1];
            b[0] = new MediaBrowser(g, cn, new MediaBrowser.ConnectionCallback() {
                @Override public void onConnected() {
                    try { new MediaController(g, b[0].getSessionToken()).getTransportControls().play(); }
                    catch (Throwable t) { g.dopiszDiag("ŹRÓDŁO: usługa " + pkg + " – błąd: " + t.getClass().getSimpleName()); }
                }
                @Override public void onConnectionFailed() { g.dopiszDiag("ŹRÓDŁO: usługa " + pkg + " odmówiła połączenia"); }
            }, null);
            przegladarka = b[0];
            b[0].connect();
            return true;
        } catch (Throwable t) { return false; }
    }

    private boolean przezPrzycisk(String pkg) {
        List<ResolveInfo> r;
        try { r = g.getPackageManager().queryBroadcastReceivers(new Intent(Intent.ACTION_MEDIA_BUTTON).setPackage(pkg), 0); } catch (Throwable t) { r = null; }
        if (r == null || r.isEmpty()) return false;
        boolean wyslane = false;
        for (ResolveInfo ri : r) {
            ComponentName cn = new ComponentName(ri.activityInfo.packageName, ri.activityInfo.name);
            for (int a : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) {
                long t = SystemClock.uptimeMillis();
                Intent i = new Intent(Intent.ACTION_MEDIA_BUTTON).setComponent(cn)
                        .putExtra(Intent.EXTRA_KEY_EVENT, new KeyEvent(t, t, a, KeyEvent.KEYCODE_MEDIA_PLAY, 0));
                try { g.sendBroadcast(i); wyslane = true; } catch (Throwable ignored) { }
            }
        }
        return wyslane;
    }

    private void rozlacz(long po) {
        final MediaBrowser b = przegladarka;
        if (b == null) return;
        Runnable r = () -> { try { b.disconnect(); } catch (Throwable ignored) { } if (przegladarka == b) przegladarka = null; };
        if (po <= 0) r.run(); else g.h.postDelayed(r, po);
    }

    static ComponentName usluga(PackageManager pm, String pkg) {
        try {
            List<ResolveInfo> r = pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService").setPackage(pkg), 0);
            if (r != null && !r.isEmpty()) return new ComponentName(r.get(0).serviceInfo.packageName, r.get(0).serviceInfo.name);
        } catch (Throwable ignored) { }
        return null;
    }

    /** Do raportu: co już wiadomo o każdym źródle. */
    static String opis(Glowna g) {
        SharedPreferences p = Motyw.prefs(g);
        StringBuilder s = new StringBuilder();
        for (String[] z : LISTA) {
            int k = p.getInt("zr_" + z[1], 0);
            s.append("  ").append(z[0]).append(": ").append(k == 0 ? "jeszcze nie włączane z X5" : "działa sposób " + k + " (" + SPOSOBY[k] + ")")
                    .append(", usługa muzyczna: ").append(usluga(g.getPackageManager(), z[1]) != null ? "jest" : "brak").append('\n');
        }
        return s.toString();
    }
}
