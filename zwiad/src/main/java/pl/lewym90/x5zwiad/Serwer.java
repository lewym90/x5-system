package pl.lewym90.x5zwiad;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/**
 * Malutki serwer tylko w sieci lokalnej (hotspot iPhone'a ↔ radio). Raport nie wychodzi do internetu:
 * iPhone otwiera adres radia w Safari i zapisuje plik, który potem wrzucasz do czatu.
 */
final class Serwer {
    static final int PORT = 8765;
    private ServerSocket gniazdo;
    private volatile String tresc = "";

    void ustaw(String t) { tresc = t; }

    void start() {
        if (gniazdo != null) return;
        new Thread(() -> {
            try {
                gniazdo = new ServerSocket(PORT);
                while (!gniazdo.isClosed()) {
                    try (Socket s = gniazdo.accept()) {
                        s.setSoTimeout(5000);
                        BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        String pierwsza = r.readLine();
                        String l;
                        while ((l = r.readLine()) != null && !l.isEmpty()) { /* nagłówki */ }
                        boolean plik = pierwsza != null && pierwsza.contains("/raport.txt");
                        byte[] cialo;
                        String typ;
                        if (plik) {
                            cialo = tresc.getBytes(StandardCharsets.UTF_8);
                            typ = "text/plain; charset=utf-8\r\nContent-Disposition: attachment; filename=\"x5-zwiad-raport.txt\"";
                        } else {
                            cialo = ("<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
                                    + "<body style='font-family:-apple-system,sans-serif;background:#0e121a;color:#fff;padding:24px'>"
                                    + "<h2 style='color:#ff6a1f'>X5 Zwiad – raport</h2>"
                                    + "<p>Stuknij przycisk, zapisz plik w aplikacji Pliki i wrzuć go do czatu z Claude.</p>"
                                    + "<p><a href='/raport.txt' style='display:inline-block;background:#ff6a1f;color:#fff;padding:16px 24px;border-radius:12px;text-decoration:none;font-size:20px'>Pobierz raport</a></p>"
                                    + "<p style='color:#8a94a6'>Rozmiar: " + (tresc.length() / 1024) + " KB</p></body>").getBytes(StandardCharsets.UTF_8);
                            typ = "text/html; charset=utf-8";
                        }
                        OutputStream o = s.getOutputStream();
                        o.write(("HTTP/1.1 200 OK\r\nContent-Type: " + typ + "\r\nContent-Length: " + cialo.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                        o.write(cialo);
                        o.flush();
                    } catch (Throwable ignored) { /* kolejne połączenie */ }
                }
            } catch (Throwable ignored) { /* port zajęty albo zamknięty */ }
        }, "serwer-raportu").start();
    }

    void stop() {
        try { if (gniazdo != null) gniazdo.close(); } catch (Throwable ignored) { }
        gniazdo = null;
    }

    /** Adres radia w sieci lokalnej (Wi-Fi / hotspot), albo null. */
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
