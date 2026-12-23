package pl.lewym90.x5;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Ta sama stacja przez internet (od 1.22) i „Teraz gra” z jej strumienia. Włącza ją tylko kierowca. Własna sesja muzyki sprawia, że
 * karty Muzyki na Starcie, pauza i strzałki działają tak samo jak przy iPhonie. Fokus dźwięku: radio FM samo milknie, a gdy zagra iPhone
 * albo zadzwoni telefon, strumień się zatrzymuje. Gdy internet zniknie na dłużej, a stacja jest na FM – wraca na FM.
 */
final class RadioInternet {
    static final int NIC = 0, LACZY = 1, GRA = 2, PAUZA = 3, BLAD = 4;
    static final String P_TYTULY = "radio_tytuly", P_PODPOWIEDZ = "radio_podpowiedz";
    private static final Handler H = new Handler(Looper.getMainLooper());
    static volatile int stan = NIC;
    static volatile Stacje.Stacja stacja;
    static volatile String komunikat = "";
    static volatile String tytul = "", wykonawca = "";       // „Teraz gra” stacji tytulId
    private static volatile String tytulId = "";
    private static MediaPlayer mp;
    private static MediaSession sesja;
    private static AudioFocusRequest fokus;
    private static Context app;
    private static int nr = 0;
    private static Runnable straznik;
    private static final List<String> HIST = new ArrayList<>();

    private RadioInternet() { }

    private static void log(String s) { synchronized (HIST) { HIST.add(Diagnostyka.czas().substring(0, 8) + "  " + s); if (HIST.size() > 60) HIST.remove(0); } }
    static String raport() { StringBuilder s = new StringBuilder("  INTERNET: stan " + stan + (stacja == null ? "" : " " + stacja.nazwa) + "\n"); synchronized (HIST) { for (String h : HIST) s.append("    ").append(h).append('\n'); } return s.toString(); }

    /** Czy to teraz źródło muzyki (gra, łączy się albo stoi na pauzie). */
    static boolean aktywne() { return stan == LACZY || stan == GRA || stan == PAUZA; }

    // ================================================================== granie
    static void graj(Context c, Stacje.Stacja s) {
        app = c.getApplicationContext();
        final int n = ++nr;
        zwolnij(); stacja = s; stan = LACZY; komunikat = "";
        IphonePierwszy.wybrano(app, app.getPackageName(), "X5: radio przez internet");
        if (!wezFokus()) { stan = BLAD; komunikat = "Teraz nie można – trwa rozmowa"; zmienione(); return; }
        sesja(); zmienione();
        new Thread(() -> { List<String> u = Stacje.strumienie(app, s, false); H.post(() -> { if (n == nr) proba(n, s, u, 0, false); }); }, "x5-strumien").start();
        pilnuj(n, 45_000);
    }

    /** Kolejne adresy; gdy żaden nie gra – raz pytamy katalog o nowe. */
    private static void proba(int n, Stacje.Stacja s, List<String> u, int i, boolean odNowa) {
        if (n != nr) return;
        if (i >= u.size()) {
            if (!odNowa && StatusIkony.internet(app) != 0) { new Thread(() -> { List<String> x = Stacje.strumienie(app, s, true); x.removeAll(u); H.post(() -> { if (n == nr) proba(n, s, x, 0, true); }); }, "x5-strumien").start(); return; }
            niepowodzenie(n); return;
        }
        final String adres = u.get(i);
        puscMp();
        final MediaPlayer p = new MediaPlayer(); mp = p;
        final Runnable dalej = () -> { if (n == nr && mp == p) { log(s.nazwa + ": nie gra " + host(adres)); proba(n, s, u, i + 1, odNowa); } };
        try {
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            try { p.setWakeMode(app, PowerManager.PARTIAL_WAKE_LOCK); } catch (SecurityException ignored) { }   // radio i tak nie usypia przy odpalonym aucie
            p.setDataSource(app, Uri.parse(adres));
            p.setOnPreparedListener(x -> {
                if (n != nr || mp != p) return;
                H.removeCallbacks(dalej);
                p.start(); stan = GRA; komunikat = "";
                Motyw.prefs(app).edit().putString("radio_dobry_" + s.id, adres).apply();
                log(s.nazwa + ": gra " + host(adres));
                stanSesji(); zmienione(); pilnuj(n, 0);
            });
            p.setOnErrorListener((x, a, b) -> { H.removeCallbacks(dalej); if (stan == GRA) zerwane(n, s); else dalej.run(); return true; });
            p.setOnCompletionListener(x -> { if (stan == GRA) zerwane(n, s); });
            p.setOnInfoListener((x, co, ile) -> {
                if (co == MediaPlayer.MEDIA_INFO_BUFFERING_START) { komunikat = "Wczytuję…"; pilnuj(n, 15_000); zmienione(); }
                else if (co == MediaPlayer.MEDIA_INFO_BUFFERING_END) { komunikat = ""; pilnuj(n, 0); zmienione(); }
                return false;
            });
            p.prepareAsync();
            H.postDelayed(dalej, 9000);
        } catch (Exception e) { H.post(dalej); }
    }

    private static String host(String u) { try { return new URL(u).getHost(); } catch (Exception e) { return "?"; } }

    /** Strumień się urwał (tunel, brak zasięgu): próbujemy od nowa, a strażnik po 15 s wraca na FM. */
    private static void zerwane(int n, Stacje.Stacja s) {
        if (n != nr) return;
        log(s.nazwa + ": przerwane"); stan = LACZY; komunikat = "Łączę ponownie…"; stanSesji(); zmienione(); pilnuj(n, 15_000);
        H.postDelayed(() -> { if (n == nr && stan == LACZY) new Thread(() -> { List<String> u = Stacje.strumienie(app, s, false); H.post(() -> proba(n, s, u, 0, true)); }, "x5-strumien").start(); }, 1500);
    }

    private static void pilnuj(int n, long ms) {
        if (straznik != null) H.removeCallbacks(straznik);
        straznik = null;
        if (ms > 0) { straznik = () -> { if (n == nr) niepowodzenie(n); }; H.postDelayed(straznik, ms); }
    }

    private static void niepowodzenie(int n) {
        if (n != nr) return;
        Stacje.Stacja s = stacja; int f = s == null ? 0 : s.f;
        log("nie udało się" + (f > 0 ? ", wracam na FM" : ""));
        boolean siec = StatusIkony.internet(app) == 2;
        zatrzymaj();
        komunikat = siec ? "Ta stacja teraz nie nadaje przez internet" : "Brak internetu"; stan = BLAD;
        if (f > 0) { komunikat += ", wróciłem na FM"; Powrot p = powrot; if (p != null) p.naFm(f); }
        zmienione();
        final int m = nr; H.postDelayed(() -> { if (m == nr && stan == BLAD) { stan = NIC; komunikat = ""; zmienione(); } }, 12_000);
    }
    interface Powrot { void naFm(int f); }
    static volatile Powrot powrot;

    static void przelacz() { if (stan == GRA || stan == LACZY) pauza(); else if (stacja != null) graj(app, stacja); }

    /** Na żywo nie ma czego wstrzymywać: pauza puszcza łącze, „graj” łączy się od nowa. */
    static void pauza() { if (!aktywne()) return; nr++; pilnuj(nr, 0); puscMp(); oddajFokus(); stan = PAUZA; komunikat = ""; stanSesji(); zmienione(); }

    static void zatrzymaj() { nr++; pilnuj(nr, 0); zwolnij(); stan = NIC; komunikat = ""; stacja = null; if (sesja != null) { sesja.setActive(false); sesja.release(); sesja = null; } zmienione(); }

    private static void zwolnij() { puscMp(); oddajFokus(); }
    private static void puscMp() { MediaPlayer p = mp; mp = null; if (p != null) { try { p.setOnErrorListener(null); p.setOnCompletionListener(null); p.reset(); } catch (Throwable ignored) { } p.release(); } }

    private static boolean wezFokus() {
        AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        fokus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setOnAudioFocusChangeListener(z -> {
                    if (z == AudioManager.AUDIOFOCUS_LOSS) { log("ktoś inny gra – kończę"); zatrzymaj(); }
                    else if (z == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) glosnosc(0f);          // rozmowa, komunikat z pauzą
                    else if (z == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) glosnosc(.25f);
                    else if (z == AudioManager.AUDIOFOCUS_GAIN) glosnosc(1f);
                }, H).build();
        return am.requestAudioFocus(fokus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
    }
    private static void oddajFokus() { AudioFocusRequest r = fokus; fokus = null; if (r != null) ((AudioManager) app.getSystemService(Context.AUDIO_SERVICE)).abandonAudioFocusRequest(r); }
    private static void glosnosc(float g) { MediaPlayer p = mp; if (p != null) try { p.setVolume(g, g); } catch (IllegalStateException ignored) { } }

    // ================================================================== sesja muzyki
    interface Skok { void skok(int o); }
    static volatile Skok skok;
    private static void sesja() {
        if (sesja == null) {
            sesja = new MediaSession(app, "X5 radio");
            sesja.setCallback(new MediaSession.Callback() {
                @Override public void onPlay() { if (stacja != null && stan != GRA && stan != LACZY) graj(app, stacja); }
                @Override public void onPause() { pauza(); }
                @Override public void onStop() { zatrzymaj(); }
                @Override public void onSkipToNext() { Skok s = skok; if (s != null) s.skok(1); }
                @Override public void onSkipToPrevious() { Skok s = skok; if (s != null) s.skok(-1); }
            }, H);
            sesja.setActive(true);
        }
        stanSesji();
    }
    private static void stanSesji() {
        if (sesja == null || stacja == null) return;
        boolean t = !tytul.isEmpty() && tytulId.equals(stacja.id);
        MediaMetadata.Builder m = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t ? tytul : stacja.nazwa)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t ? (wykonawca.isEmpty() ? stacja.nazwa : wykonawca) : "przez internet").putString(MediaMetadata.METADATA_KEY_ALBUM, stacja.nazwa);
        Bitmap b = Stacje.logo(app, stacja); if (b != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, b);
        sesja.setMetadata(m.build());
        sesja.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_STOP | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(stan == GRA ? PlaybackState.STATE_PLAYING : stan == LACZY ? PlaybackState.STATE_BUFFERING : PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1).build());
    }
    private static void zmienione() { RadioFm.Zmiana z = RadioFm.zmiana; if (z != null) z.radio(); }

    // ================================================================== „Teraz gra” (ICY)
    private static volatile boolean pyta = false; private static volatile long pytano = 0;
    private static final java.util.Map<String, Integer> BEZ = new java.util.HashMap<>();   // stacje, które nie podają tytułów

    static boolean maTytul(Stacje.Stacja s) { return s != null && !tytul.isEmpty() && tytulId.equals(s.id); }

    /** Co ok. 20 s, gdy widać radio: krótko łączy się ze strumieniem i czyta sam opis utworu (ok. 5 MB na godzinę). */
    static void tytuly(Context c, Stacje.Stacja s) {
        if (s == null || !s.internet() || !Motyw.prefs(c).getBoolean(P_TYTULY, true)) { if (!tytul.isEmpty()) ustawTytul("", "", ""); return; }
        if (!tytulId.equals(s.id) && !tytul.isEmpty()) ustawTytul("", "", "");
        long t = System.currentTimeMillis(); Integer b = BEZ.get(s.id);
        if (pyta || StatusIkony.internet(c) != 2 || t - pytano < (tytulId.equals(s.id) || b == null ? 20_000 : b >= 3 ? 600_000 : 20_000) && s.id.equals(pytanoO)) return;
        pyta = true; pytano = t; pytanoO = s.id; final Context a = c.getApplicationContext();
        new Thread(() -> {
            String[] w = null; boolean polaczono = false;
            try {
                int i = 0;
                for (String u : Stacje.strumienie(a, s, false)) {
                    if (i++ >= 3) break;
                    try { String x = icy(u); polaczono = true; w = x == null ? null : rozbierz(x, s); if (w != null) break; } catch (Exception ignored) { }
                }
            } finally { pyta = false; }
            final String[] g = w; final boolean pol = polaczono;
            H.post(() -> { if (!s.id.equals(pytanoO)) return; if (g != null) { BEZ.remove(s.id); ustawTytul(s.id, g[0], g[1]); } else { if (pol) { Integer x = BEZ.get(s.id); BEZ.put(s.id, x == null ? 1 : x + 1); } if (pol || System.currentTimeMillis() - tytulOd > 90_000) ustawTytul("", "", ""); } });   // chwilowy brak zasięgu nie kasuje tytułu
        }, "x5-tytul").start();
    }
    private static volatile String pytanoO = ""; private static long tytulOd = 0;

    static void ustawTytul(String id, String t, String w) {
        if (!t.isEmpty()) tytulOd = System.currentTimeMillis();
        if (id.equals(tytulId) && t.equals(tytul) && w.equals(wykonawca)) return;
        tytulId = id; tytul = t; wykonawca = w; stanSesji(); zmienione();
    }

    /** Jeden opis ze strumienia ICY; null, gdy stacja opisów nie wysyła. */
    static String icy(String adres) throws Exception {
        HttpURLConnection k = (HttpURLConnection) new URL(adres).openConnection();
        k.setConnectTimeout(6000); k.setReadTimeout(6000);
        k.setRequestProperty("Icy-MetaData", "1"); k.setRequestProperty("User-Agent", "X5System/1.0 (radio samochodowe)");
        try (InputStream in = k.getInputStream()) {
            int co = k.getHeaderFieldInt("icy-metaint", 0);
            if (co <= 0 || co > 200_000) return null;
            for (int raz = 0; raz < 2; raz++) {                 // pierwszy blok bywa pusty
                czytaj(in, new byte[co]);
                int n = in.read() * 16; if (n < 0) return null;
                if (n == 0) continue;
                byte[] b = new byte[n]; czytaj(in, b); return tekst(b);
            }
            return null;
        } finally { k.disconnect(); }
    }
    private static void czytaj(InputStream in, byte[] b) throws Exception { for (int i = 0, n; i < b.length; i += n) if ((n = in.read(b, i, b.length - i)) < 0) throw new java.io.EOFException(); }

    /** Stacje nadają opisy w UTF-8 albo po staremu w Windows-1250. */
    static String tekst(byte[] b) {
        try { return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b)).toString(); }
        catch (CharacterCodingException e) { try { return new String(b, Charset.forName("windows-1250")); } catch (Exception x) { return new String(b, StandardCharsets.ISO_8859_1); } }
    }

    private static final Pattern TYTUL = Pattern.compile("StreamTitle='(.*?)';(?:\\s*Stream|\\s*$|\\x00)", Pattern.DOTALL);

    /** „StreamTitle='Wykonawca - Tytuł';” → {tytuł, wykonawca}; null, gdy to nazwa stacji, reklama albo pusty opis. */
    static String[] rozbierz(String icy, Stacje.Stacja s) {
        Matcher m = TYTUL.matcher(icy);
        if (!m.find()) return null;
        String x = m.group(1).replaceAll("\\s+", " ").trim();
        String kn = Stacje.klucz(s.nazwa); int d = x.indexOf(": ");
        if (d > 0 && Stacje.klucz(x.substring(0, d)).startsWith(kn)) x = x.substring(d + 2).trim();      // „ESKA Warszawa: Wykonawca - Tytuł”
        int i = x.indexOf(" - "); if (i < 0) i = x.indexOf(" / ");                                        // Rock Radio: „WYKONAWCA / TYTUŁ”
        if (i <= 0 || i >= x.length() - 3) return null;
        String w = x.substring(0, i).trim(), t = x.substring(i + 3).trim();
        String kw = Stacje.klucz(w), kt = Stacje.klucz(t);
        if (kw.equals(kt) && (Stacje.poRds(w) != null || kw.contains("radio"))) return null;
        if (kw.length() < 2 || kt.length() < 2 || kw.equals(kn) || kt.equals(kn) || kw.startsWith("radio") && kn.contains(kw.replace("radio", "")) && kw.length() > 5 || x.toLowerCase(java.util.Locale.ROOT).matches(".*(reklama|advert|www\\.|http).*")) return null;
        return new String[] { ladnie(t), ladnie(w) };
    }

    /** WIELKIE LITERY → Jak Zwykle (krótkie skróty zostają: ABBA, U2). */
    static String ladnie(String t) {
        if (t.length() < 5 || !t.equals(t.toUpperCase()) || t.equals(t.toLowerCase())) return t;
        StringBuilder o = new StringBuilder(); boolean pocz = true;
        for (char z : t.toCharArray()) { o.append(pocz ? Character.toUpperCase(z) : Character.toLowerCase(z)); pocz = !(Character.isLetterOrDigit(z) || z == '\'' || z == '’'); }
        return o.toString();
    }
}
