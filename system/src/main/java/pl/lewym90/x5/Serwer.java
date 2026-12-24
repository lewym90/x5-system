package pl.lewym90.x5;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;

/**
 * Malutki serwer tylko w sieci lokalnej (hotspot iPhone'a ↔ radio). iPhone otwiera adres radia w Safari:
 * może wkleić adres Kalendarza albo pobrać raport diagnostyki. Nic nie wychodzi do internetu.
 */
final class Serwer {
    // 8765 zajmował X5 Zwiad (pierwsza aplikacja testowa) – kod QR otwierał wtedy jego stronę
    static final int PORT = 8771;

    interface Kalendarz { void ustaw(String adres); }

    private ServerSocket gniazdo;
    volatile String raport = "";
    volatile String nagrania = "";                  // próbki głosu z testu – tylko za zgodą i tylko w pobieranym pliku
    volatile java.util.function.Supplier<String> kod; // kod obsługi dźwięku radia, pod własny Korektor (od 1.24)
    volatile Kalendarz kalendarz;
    /** null = działa; inaczej opis problemu (np. port zajęty) – pokazywany w Ustawieniach. */
    static volatile String blad = null;

    void start() {
        if (gniazdo != null) return;
        new Thread(() -> {
            try {
                ServerSocket g = new ServerSocket();
                gniazdo = g;
                g.setReuseAddress(true);
                g.bind(new java.net.InetSocketAddress(PORT));
                blad = null;
                while (!g.isClosed()) {
                    try (Socket s = g.accept()) { obsluz(s); } catch (Throwable ignored) { }
                }
            } catch (Throwable t) { blad = "port " + PORT + ": " + t.getClass().getSimpleName(); gniazdo = null; }
        }, "serwer").start();
    }

    void stop() { try { if (gniazdo != null) gniazdo.close(); } catch (Throwable ignored) { } gniazdo = null; }

    private static String linia(InputStream in) throws Exception {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) >= 0 && c != '\n') if (c != '\r') o.write(c);
        if (c < 0 && o.size() == 0) return null;
        return o.toString("UTF-8");
    }

    private void obsluz(Socket s) throws Exception {
        s.setSoTimeout(8000);
        InputStream in = s.getInputStream();
        String pierwsza = linia(in);
        if (pierwsza == null) return;
        int dlugosc = 0;
        String l;
        while ((l = linia(in)) != null && !l.isEmpty())
            if (l.toLowerCase(Locale.ROOT).startsWith("content-length:")) dlugosc = Integer.parseInt(l.substring(15).trim());
        String cialoZapytania = "";
        if (dlugosc > 0 && dlugosc < 20000) {
            byte[] b = new byte[dlugosc]; int n = 0;
            while (n < dlugosc) { int r = in.read(b, n, dlugosc - n); if (r < 0) break; n += r; }
            cialoZapytania = new String(b, 0, n, StandardCharsets.UTF_8);
        }
        String komunikat = "";
        if (pierwsza.startsWith("POST /kalendarz")) {
            String adres = "";
            for (String para : cialoZapytania.split("&")) if (para.startsWith("url=")) adres = URLDecoder.decode(para.substring(4), "UTF-8").trim();
            int i = adres.indexOf("http");
            if (i > 0) adres = adres.substring(i);
            adres = adres.replace("\"", "").replace(";", "").trim();
            if (adres.startsWith("http") && adres.contains("/widget/")) {
                Kalendarz k = kalendarz; if (k != null) k.ustaw(adres);
                komunikat = "<p style='color:#7fd8b4;font-size:20px'>✓ Zapisane. Radio pobierze plan za chwilę.</p>";
            } else komunikat = "<p style='color:#ff8a78;font-size:18px'>To nie wygląda na adres Kalendarza (powinien zawierać „/widget/”). Spróbuj jeszcze raz.</p>";
        }
        if (pierwsza.contains("/raport.txt")) {
            String k = ""; try { if (kod != null) k = kod.get(); } catch (Throwable ignored) { }
            wyslij(s.getOutputStream(), "text/plain; charset=utf-8\r\nContent-Disposition: attachment; filename=\"x5-diagnostyka.txt\"", (raport + nagrania + k).getBytes(StandardCharsets.UTF_8));
            return;
        }
        String r = raport;
        String html = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                + "<body style='font-family:-apple-system,sans-serif;background:#0b0b0d;color:#eee;padding:22px;line-height:1.4'>"
                + "<h2 style='color:#ff9a2e;margin-top:0'>X5 System " + BuildConfig.VERSION_NAME + "</h2>" + komunikat
                + (r.isEmpty() ? "" : "<h3>Raport z testu</h3><p><a href='/raport.txt' style='display:inline-block;background:#ff9a2e;color:#111;padding:16px 26px;border-radius:12px;text-decoration:none;font-size:20px'>Pobierz raport</a></p>"
                    + "<p style='color:#aaa'>1. Stuknij <b>Pobierz raport</b>, potem <b>Pobierz</b>.<br>2. W czacie z Claude stuknij <b>+</b> → <b>Pliki</b> → <b>Pobrane</b> → <b>x5-diagnostyka.txt</b> i wyślij.</p>")
                + "<h3>Kalendarz</h3><p style='color:#aaa'>Wklej adres kalendarza (ten, który dostałeś w czacie od Claude – zaczyna się od https:// i ma w środku /widget/).</p>"
                + "<form method=post action='/kalendarz'><textarea name=url rows=4 style='width:100%;font-size:16px;border-radius:10px;padding:10px' placeholder='https://…/widget/…'></textarea>"
                + "<p><button style='background:#ff9a2e;color:#111;border:0;padding:14px 22px;border-radius:12px;font-size:18px'>Zapisz w radiu</button></p></form>"
                + "</body>";
        wyslij(s.getOutputStream(), "text/html; charset=utf-8", html.getBytes(StandardCharsets.UTF_8));
    }

    private static void wyslij(OutputStream o, String typ, byte[] cialo) throws Exception {
        o.write(("HTTP/1.1 200 OK\r\nContent-Type: " + typ + "\r\nContent-Length: " + cialo.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        o.write(cialo);
        o.flush();
    }

    static String adres() {
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses()))
                    if (a instanceof Inet4Address && !a.isLoopbackAddress()) return a.getHostAddress();
            }
        } catch (Throwable ignored) { }
        return null;
    }
}
