package pl.lewym90.x5zwiad;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.InputDevice;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * X5 Zwiad – aplikacja diagnostyczna. Sprawdza radio i zapisuje raport. Niczego nie zmienia w systemie.
 */
public class MainActivity extends Activity {

    private static final int TLO = 0xFF0E121A, PANEL = 0xFF161C28, AKCENT = 0xFFFF6A1F, SZARY = 0xFF8A94A6;

    private enum Tryb { RAPORT, PRZYCISKI, MUZYKA, WYSLIJ }
    private Tryb tryb = Tryb.RAPORT;

    private final Handler h = new Handler(Looper.getMainLooper());
    private TextView tekst, status, naglowek;
    private LinearLayout akcje;
    private ImageView qr;
    private ScrollView przewijanie;

    private volatile String raport = null, podsumowanie = "";
    private final StringBuilder logPrzyciski = new StringBuilder();
    private final StringBuilder logMuzyka = new StringBuilder();
    private String ostatniStanMuzyki = "";

    private MediaSession sesja;
    private AudioTrack cisza;
    private volatile boolean graCisza;
    private BroadcastReceiver odbiornik;
    private final Serwer serwer = new Serwer();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        zbudujWidok();
        podsumowanie = Raport.podsumowanie(this);
        pokazRaport();
        new Thread(() -> {
            String r;
            try { r = Raport.pelny(this, co -> h.post(() -> status.setText("Sprawdzam: " + co + "…"))); }
            catch (Throwable t) { r = "BŁĄD RAPORTU: " + android.util.Log.getStackTraceString(t); }
            raport = r;
            h.post(() -> { status.setText("Raport radia gotowy. Teraz test przycisków (2) i muzyki (3)."); if (tryb == Tryb.RAPORT) pokazRaport(); });
        }, "raport").start();
    }

    // ---------- wygląd ----------
    private int dp(float v) { return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics())); }

    private GradientDrawable tlo(int kolor, float r, int ramka) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(kolor); g.setCornerRadius(dp(r));
        if (ramka != 0) g.setStroke(dp(1), ramka);
        return g;
    }

    private Button przycisk(String t, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(t); b.setAllCaps(false); b.setTextColor(Color.WHITE); b.setTextSize(17);
        b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        b.setPadding(dp(16), 0, dp(12), 0);
        b.setBackground(tlo(PANEL, 12, 0x33FFFFFF));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(58));
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private void zbudujWidok() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.HORIZONTAL);
        root.setBackgroundColor(TLO);
        root.setPadding(dp(20), dp(16), dp(20), dp(16));

        LinearLayout lewa = new LinearLayout(this);
        lewa.setOrientation(LinearLayout.VERTICAL);
        root.addView(lewa, new LinearLayout.LayoutParams(dp(270), LinearLayout.LayoutParams.MATCH_PARENT));

        TextView tytul = new TextView(this);
        tytul.setText("X5 ZWIAD"); tytul.setTextColor(AKCENT); tytul.setTextSize(26); tytul.setTypeface(Typeface.DEFAULT_BOLD);
        lewa.addView(tytul);
        TextView pod = new TextView(this);
        pod.setText("Tylko sprawdza radio.\nNiczego nie zmienia."); pod.setTextColor(SZARY); pod.setTextSize(13);
        lewa.addView(pod);

        lewa.addView(przycisk("1   Raport radia", v -> { zatrzymajTesty(); tryb = Tryb.RAPORT; pokazRaport(); }));
        lewa.addView(przycisk("2   Przyciski kierownicy", v -> { zatrzymajTesty(); tryb = Tryb.PRZYCISKI; startPrzyciski(); }));
        lewa.addView(przycisk("3   Muzyka z telefonu", v -> { zatrzymajTesty(); tryb = Tryb.MUZYKA; startMuzyka(); }));
        lewa.addView(przycisk("4   Wyślij raport", v -> { zatrzymajTesty(); tryb = Tryb.WYSLIJ; pokazWysylke(); }));

        status = new TextView(this);
        status.setTextColor(SZARY); status.setTextSize(13);
        status.setPadding(0, dp(14), 0, 0);
        status.setText("Sprawdzam radio…");
        lewa.addView(status);

        LinearLayout prawa = new LinearLayout(this);
        prawa.setOrientation(LinearLayout.VERTICAL);
        prawa.setBackground(tlo(PANEL, 18, 0));
        prawa.setPadding(dp(20), dp(16), dp(20), dp(16));
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        pl.leftMargin = dp(20);
        root.addView(prawa, pl);

        naglowek = new TextView(this);
        naglowek.setTextColor(Color.WHITE); naglowek.setTextSize(20); naglowek.setTypeface(Typeface.DEFAULT_BOLD);
        prawa.addView(naglowek);

        akcje = new LinearLayout(this);
        akcje.setOrientation(LinearLayout.HORIZONTAL);
        prawa.addView(akcje);

        LinearLayout tresc = new LinearLayout(this);
        tresc.setOrientation(LinearLayout.HORIZONTAL);
        prawa.addView(tresc, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1));

        przewijanie = new ScrollView(this);
        tekst = new TextView(this);
        tekst.setTextColor(0xFFDDE3EC); tekst.setTextSize(14); tekst.setTypeface(Typeface.MONOSPACE);
        tekst.setTextIsSelectable(false);
        tekst.setPadding(0, dp(10), 0, 0);
        przewijanie.addView(tekst);
        tresc.addView(przewijanie, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1));

        qr = new ImageView(this);
        qr.setVisibility(View.GONE);
        LinearLayout.LayoutParams ql = new LinearLayout.LayoutParams(dp(260), dp(260));
        ql.gravity = Gravity.CENTER_VERTICAL; ql.leftMargin = dp(16);
        tresc.addView(qr, ql);

        setContentView(root);
    }

    private void ustawAkcje(Button... b) {
        akcje.removeAllViews();
        for (Button x : b) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(50));
            lp.rightMargin = dp(10); lp.topMargin = dp(10);
            x.setLayoutParams(lp);
            x.setGravity(Gravity.CENTER);
            x.setPadding(dp(18), 0, dp(18), 0);
            akcje.addView(x);
        }
    }

    // ---------- 1. raport ----------
    private void pokazRaport() {
        qr.setVisibility(View.GONE);
        ustawAkcje();
        naglowek.setText("Raport radia");
        String r = raport;
        tekst.setText(podsumowanie + "\n\n" + (r == null ? "Trwa sprawdzanie aplikacji radia (do minuty)…" :
                "Pełny raport: " + (r.length() / 1024) + " KB, " + Raport.AKCJE_PRODUCENTA.size() + " akcji producenta do nasłuchu.\n\n"
                        + "Teraz:\n  2 – test przycisków na kierownicy\n  3 – test muzyki z iPhone'a\n  4 – wysłanie raportu do Claude"));
    }

    // ---------- 2. przyciski ----------
    private void startPrzyciski() {
        qr.setVisibility(View.GONE);
        naglowek.setText("Przyciski kierownicy");
        ustawAkcje(przycisk("Wyczyść zapis", v -> { logPrzyciski.setLength(0); odswiezPrzyciski(); }));
        dopisz(logPrzyciski, "--- start testu ---");

        // 1) sesja multimediów: przyciski „dalej/wstecz/pauza” zwykle trafiają do aplikacji, która ostatnio grała
        sesja = new MediaSession(this, "X5 Zwiad");
        sesja.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        sesja.setCallback(new MediaSession.Callback() {
            @Override public boolean onMediaButtonEvent(Intent i) {
                KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                dopisz(logPrzyciski, "SESJA MULTIMEDIÓW: " + opisKlawisza(k));
                h.post(MainActivity.this::odswiezPrzyciski);
                return true;
            }
            @Override public void onPlay() { dopisz(logPrzyciski, "SESJA: play"); }
            @Override public void onPause() { dopisz(logPrzyciski, "SESJA: pauza"); }
            @Override public void onSkipToNext() { dopisz(logPrzyciski, "SESJA: następny"); }
            @Override public void onSkipToPrevious() { dopisz(logPrzyciski, "SESJA: poprzedni"); }
        });
        sesja.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_PLAYING, 0, 1f).build());
        sesja.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Test przycisków").build());
        sesja.setActive(true);
        startCiszy();

        // 2) komunikaty systemowe producenta (np. z modułu CAN) – nasłuchujemy akcji znalezionych w raporcie
        List<String> lista = new ArrayList<>(Raport.AKCJE_PRODUCENTA);
        lista.add(Intent.ACTION_MEDIA_BUTTON);
        lista.add("android.media.VOLUME_CHANGED_ACTION");
        lista.add("android.media.AUDIO_BECOMING_NOISY");
        IntentFilter f = new IntentFilter();
        for (String a : lista) f.addAction(a);
        odbiornik = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                StringBuilder s = new StringBuilder("KOMUNIKAT: ").append(i.getAction());
                Bundle e = i.getExtras();
                if (e != null) for (String k : e.keySet()) { Object v = e.get(k); s.append("  ").append(k).append('=').append(v instanceof KeyEvent ? opisKlawisza((KeyEvent) v) : String.valueOf(v)); }
                dopisz(logPrzyciski, s.toString());
                h.post(MainActivity.this::odswiezPrzyciski);
            }
        };
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(odbiornik, f, Context.RECEIVER_EXPORTED); else registerReceiver(odbiornik, f);
        dopisz(logPrzyciski, "nasłuch " + lista.size() + " komunikatów" + (raport == null ? " (raport jeszcze trwa – po jego końcu wejdź tu ponownie)" : ""));
        odswiezPrzyciski();
    }

    private void odswiezPrzyciski() {
        if (tryb != Tryb.PRZYCISKI) return;
        tekst.setText("Naciskaj po kolei KAŻDY przycisk na kierownicy (głośniej, ciszej, w górę, w dół, telefon, głos, R/T…).\n"
                + "Po każdym odczekaj 2 sekundy. Potem przytrzymaj każdy ok. 2 sekund.\n"
                + "Zapisuje się wszystko, co dociera do Androida. Gdy po naciśnięciu nic się nie pojawi – też ważna informacja.\n\n"
                + logPrzyciski);
        przewijanie.post(() -> przewijanie.fullScroll(View.FOCUS_DOWN));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (tryb == Tryb.PRZYCISKI) {
            dopisz(logPrzyciski, "KLAWISZ: " + opisKlawisza(e));
            odswiezPrzyciski();
            return true; // w czasie testu nic nie robią (np. nie zmieniają głośności)
        }
        return super.dispatchKeyEvent(e);
    }

    private static String opisKlawisza(KeyEvent k) {
        if (k == null) return "(brak)";
        InputDevice d = InputDevice.getDevice(k.getDeviceId());
        return (k.getAction() == KeyEvent.ACTION_DOWN ? "▼ " : k.getAction() == KeyEvent.ACTION_UP ? "▲ " : "• ")
                + KeyEvent.keyCodeToString(k.getKeyCode()) + " (kod " + k.getKeyCode() + ", scan " + k.getScanCode() + ")"
                + (k.getRepeatCount() > 0 ? " powt." + k.getRepeatCount() : "")
                + (k.isLongPress() ? " DŁUGIE" : "")
                + " źródło 0x" + Integer.toHexString(k.getSource()) + " urządzenie: " + (d != null ? d.getName() : k.getDeviceId());
    }

    private void startCiszy() {
        graCisza = true;
        new Thread(() -> {
            try {
                int rozm = AudioTrack.getMinBufferSize(44100, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                cisza = new AudioTrack(AudioManager.STREAM_MUSIC, 44100, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, rozm, AudioTrack.MODE_STREAM);
                cisza.play();
                short[] zera = new short[rozm / 2];
                while (graCisza) cisza.write(zera, 0, zera.length);
                cisza.stop(); cisza.release();
            } catch (Throwable t) { dopisz(logPrzyciski, "cisza: " + t); }
        }, "cisza").start();
    }

    // ---------- 3. muzyka ----------
    private boolean maDostep() {
        String s = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        return s != null && s.contains(getPackageName());
    }

    private final Runnable petlaMuzyki = new Runnable() {
        @Override public void run() {
            if (tryb != Tryb.MUZYKA) return;
            odswiezMuzyke();
            h.postDelayed(this, 2000);
        }
    };

    private void startMuzyka() {
        qr.setVisibility(View.GONE);
        naglowek.setText("Muzyka z telefonu");
        ustawAkcje(
                przycisk("Dostęp do powiadomień", v -> {
                    try { startActivity(new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")); }
                    catch (Throwable t) { dopisz(logMuzyka, "brak ekranu ustawień dostępu: " + t); }
                }),
                przycisk("⏯  Pauza / graj", v -> steruj(0)),
                przycisk("⏭  Następny", v -> steruj(1)),
                przycisk("⏮  Poprzedni", v -> steruj(2)));
        h.post(petlaMuzyki);
    }

    private MediaController pierwszy() {
        try {
            MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> l = m.getActiveSessions(new ComponentName(this, Sluchacz.class));
            for (MediaController c : l) if (!c.getPackageName().equals(getPackageName())) return c;
        } catch (Throwable ignored) { }
        return null;
    }

    private void steruj(int co) {
        MediaController c = pierwszy();
        if (c == null) { dopisz(logMuzyka, "STEROWANIE: brak aktywnej sesji muzyki"); odswiezMuzyke(); return; }
        PlaybackState st = c.getPlaybackState();
        if (co == 0) { if (st != null && st.getState() == PlaybackState.STATE_PLAYING) c.getTransportControls().pause(); else c.getTransportControls().play(); }
        else if (co == 1) c.getTransportControls().skipToNext();
        else c.getTransportControls().skipToPrevious();
        dopisz(logMuzyka, "STEROWANIE: wysłano " + new String[]{"pauza/graj", "następny", "poprzedni"}[co] + " do " + c.getPackageName());
        odswiezMuzyke();
    }

    private void odswiezMuzyke() {
        StringBuilder s = new StringBuilder();
        boolean dostep = maDostep();
        s.append("Włącz na iPhonie muzykę (np. YouTube) przez Bluetooth do radia.\n");
        if (!dostep) s.append("\n① Najpierw stuknij „Dostęp do powiadomień”, włącz tam „X5 Zwiad” i wróć tutaj.\n");
        s.append("② Sprawdź, czy poniżej pojawia się tytuł i wykonawca.\n③ Wypróbuj przyciski Pauza / Następny / Poprzedni.\n\n");
        AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        s.append("Dostęp: ").append(dostep ? "TAK" : "NIE").append("   coś gra: ").append(am.isMusicActive() ? "TAK" : "nie").append("\n\n");
        StringBuilder stan = new StringBuilder();
        if (dostep) {
            try {
                MediaSessionManager m = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
                List<MediaController> l = m.getActiveSessions(new ComponentName(this, Sluchacz.class));
                if (l.isEmpty()) stan.append("Brak aktywnych sesji muzyki.\n");
                for (MediaController c : l) {
                    MediaMetadata md = c.getMetadata();
                    PlaybackState st = c.getPlaybackState();
                    stan.append("SESJA ").append(c.getPackageName()).append('\n');
                    if (md != null) stan.append("  tytuł: ").append(md.getString(MediaMetadata.METADATA_KEY_TITLE))
                            .append("\n  wykonawca: ").append(md.getString(MediaMetadata.METADATA_KEY_ARTIST))
                            .append("\n  album: ").append(md.getString(MediaMetadata.METADATA_KEY_ALBUM))
                            .append("\n  czas: ").append(md.getLong(MediaMetadata.METADATA_KEY_DURATION) / 1000).append(" s")
                            .append("\n  okładka: ").append(md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || md.getBitmap(MediaMetadata.METADATA_KEY_ART) != null ? "jest" : "brak").append('\n');
                    else stan.append("  (bez opisu utworu)\n");
                    if (st != null) stan.append("  stan: ").append(st.getState()).append(", pozycja ").append(st.getPosition() / 1000)
                            .append(" s, akcje 0x").append(Long.toHexString(st.getActions())).append('\n');
                }
            } catch (Throwable t) { stan.append("Błąd odczytu sesji: ").append(t).append('\n'); }
            synchronized (Sluchacz.OSTATNIE) {
                if (!Sluchacz.OSTATNIE.isEmpty()) stan.append("\nOstatnie powiadomienia:\n");
                for (String w : Sluchacz.OSTATNIE) stan.append("  ").append(w).append('\n');
            }
        }
        if (!stan.toString().equals(ostatniStanMuzyki)) { ostatniStanMuzyki = stan.toString(); dopisz(logMuzyka, "STAN:\n" + stan); }
        s.append(stan);
        if (logMuzyka.length() > 0) s.append("\n--- zapis ---\n").append(ogon(logMuzyka.toString(), 3000));
        tekst.setText(s);
    }

    // ---------- 4. wysyłka ----------
    private String calyRaport() {
        return "X5 ZWIAD – raport z " + new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date()) + "\n\n"
                + "=== PODSUMOWANIE ===\n" + podsumowanie + "\n\n"
                + "=== TEST PRZYCISKÓW ===\n" + (logPrzyciski.length() == 0 ? "(nie wykonano)\n" : logPrzyciski) + "\n"
                + "=== TEST MUZYKI ===\n" + (logMuzyka.length() == 0 ? "(nie wykonano)\n" : logMuzyka) + "\n"
                + (raport == null ? "(pełny raport jeszcze się tworzy)\n" : raport);
    }

    private void pokazWysylke() {
        naglowek.setText("Wyślij raport");
        ustawAkcje(przycisk("Odśwież", v -> pokazWysylke()));
        String r = calyRaport();
        serwer.ustaw(r);
        serwer.start();
        String ip = Serwer.adres();
        if (ip == null) {
            qr.setVisibility(View.GONE);
            tekst.setText("Radio nie jest połączone z Wi-Fi.\n\n"
                    + "1. Na iPhonie: Ustawienia → Hotspot osobisty → włącz „Pozwalaj innym na łączenie”.\n"
                    + "2. Na radiu: Ustawienia → Wi-Fi → wybierz swojego iPhone'a i wpisz hasło hotspotu.\n"
                    + "3. Wróć tutaj i stuknij „Odśwież”.\n\nRaport nie wychodzi do internetu – iPhone pobierze go prosto z radia.");
            return;
        }
        String url = "http://" + ip + ":" + Serwer.PORT + "/";
        qr.setImageBitmap(kodQr(url, dp(260)));
        qr.setVisibility(View.VISIBLE);
        tekst.setText("Raport gotowy (" + (r.length() / 1024) + " KB).\n\n"
                + "1. iPhone musi mieć włączony hotspot, a radio być z nim połączone (już jest).\n"
                + "2. Zeskanuj kod aparatem iPhone'a albo wpisz w Safari:\n\n   " + url + "\n\n"
                + "3. Stuknij „Pobierz raport” i zapisz plik w aplikacji Pliki.\n"
                + "4. Wrzuć ten plik do czatu z Claude.\n\n"
                + "Raport idzie tylko z radia do Twojego iPhone'a – nie trafia nigdzie w internecie."
                + (raport == null ? "\n\nUWAGA: pełny raport jeszcze się tworzy – odczekaj chwilę i stuknij „Odśwież”." : ""));
    }

    private static Bitmap kodQr(String t, int rozm) {
        try {
            BitMatrix m = new QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, rozm, rozm);
            Bitmap b = Bitmap.createBitmap(rozm, rozm, Bitmap.Config.RGB_565);
            for (int x = 0; x < rozm; x++) for (int y = 0; y < rozm; y++) b.setPixel(x, y, m.get(x, y) ? Color.BLACK : Color.WHITE);
            return b;
        } catch (Throwable e) { return null; }
    }

    // ---------- pomocnicze ----------
    private static void dopisz(StringBuilder sb, String w) {
        synchronized (sb) { sb.append(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date())).append("  ").append(w).append('\n'); }
    }

    private static String ogon(String s, int n) { return s.length() <= n ? s : "…" + s.substring(s.length() - n); }

    private void zatrzymajTesty() {
        h.removeCallbacks(petlaMuzyki);
        graCisza = false;
        if (sesja != null) { sesja.setActive(false); sesja.release(); sesja = null; dopisz(logPrzyciski, "--- koniec testu ---"); }
        if (odbiornik != null) { try { unregisterReceiver(odbiornik); } catch (Throwable ignored) { } odbiornik = null; }
    }

    @Override protected void onDestroy() { zatrzymajTesty(); serwer.stop(); super.onDestroy(); }
}
