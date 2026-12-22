package io.github.muntashirakon.adb;

import org.conscrypt.Conscrypt;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;

import javax.net.ssl.KeyManager;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLServerSocket;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509ExtendedKeyManager;
import javax.net.ssl.X509TrustManager;

/** Do testów: strona radia (adbd z Androida 11) – parowanie kodem i jedno połączenie TLS z poleceniem powłoki. */
public final class UdawaneRadio {
    public volatile String blad, gosc, polecenie;
    public volatile boolean sparowane;
    public final java.net.ServerSocket s;
    private final SSLContext ctx;

    public UdawaneRadio(PrivateKey k, X509Certificate c) throws Exception {
        s = new java.net.ServerSocket(0);
        ctx = SSLContext.getInstance("TLSv1.3", new org.conscrypt.OpenSSLProvider());
        ctx.init(new KeyManager[] { new X509ExtendedKeyManager() {
            @Override public String[] getClientAliases(String t, Principal[] i) { return null; }
            @Override public String chooseClientAlias(String[] t, Principal[] i, Socket so) { return "k"; }
            @Override public String[] getServerAliases(String t, Principal[] i) { return new String[] { "k" }; }
            @Override public String chooseServerAlias(String t, Principal[] i, Socket so) { return "RSA".equals(t) ? "k" : null; }
            @Override public String chooseEngineServerAlias(String t, Principal[] i, javax.net.ssl.SSLEngine e) { return "RSA".equals(t) ? "k" : null; }
            @Override public X509Certificate[] getCertificateChain(String a) { return new X509Certificate[] { c }; }
            @Override public PrivateKey getPrivateKey(String a) { return k; }
        } }, new TrustManager[] { new X509TrustManager() {
            @Override public void checkClientTrusted(X509Certificate[] x, String a) { }
            @Override public void checkServerTrusted(X509Certificate[] x, String a) { }
            @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        } }, null);
    }

    private SSLSocket tls(Socket z) throws Exception {
        SSLSocket t = (SSLSocket) ctx.getSocketFactory().createSocket(z, null, z.getPort(), true);
        t.setUseClientMode(false); t.setNeedClientAuth(true);
        t.startHandshake();
        return t;
    }

    public Thread paruj(String kod) {
        Thread w = new Thread(() -> {
            try (Socket z = s.accept()) {
                SSLSocket t = tls(z);
                byte[] em = Conscrypt.exportKeyingMaterial(t, "adb-label\u0000", null, 64), h = kod.getBytes(StandardCharsets.UTF_8), p = new byte[h.length + 64];
                System.arraycopy(h, 0, p, 0, h.length); System.arraycopy(em, 0, p, h.length, 64);
                PairingAuthCtx a = PairingAuthCtx.createBob(p);
                DataInputStream in = new DataInputStream(t.getInputStream()); DataOutputStream out = new DataOutputStream(t.getOutputStream());
                out.writeByte(1); out.writeByte(0); out.writeInt(a.getMsg().length); out.write(a.getMsg()); out.flush();
                in.readByte(); in.readByte(); byte[] m = new byte[in.readInt()]; in.readFully(m);
                a.initCipher(m);
                in.readByte(); in.readByte(); byte[] e = new byte[in.readInt()]; in.readFully(e);
                byte[] d = a.decrypt(e);
                if (d == null) { blad = "zły kod"; return; }
                gosc = new String(d, 1, 760, StandardCharsets.US_ASCII).replaceAll("\u0000.*", "");
                byte[] ja = new byte[8192]; ja[0] = 1; System.arraycopy("adb-udawane".getBytes(), 0, ja, 1, 11);
                byte[] o = a.encrypt(ja);
                out.writeByte(1); out.writeByte(1); out.writeInt(o.length); out.write(o); out.flush();
                sparowane = true;
                Thread.sleep(300);
            } catch (Throwable x) { blad = String.valueOf(x); }
        });
        w.start();
        return w;
    }

    private static void pisz(java.io.OutputStream o, String cmd, int a0, int a1, byte[] d) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        int c = ByteBuffer.wrap(cmd.getBytes()).order(ByteOrder.LITTLE_ENDIAN).getInt(), s = 0;
        for (byte x : d) s += x & 255;
        b.putInt(c).putInt(a0).putInt(a1).putInt(d.length).putInt(s).putInt(~c).put(d);
        o.write(b.array()); o.flush();
    }

    private static Object[] czytaj(java.io.InputStream i) throws Exception {
        DataInputStream d = new DataInputStream(i);
        byte[] h = new byte[24]; d.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        String c = new String(h, 0, 4); b.getInt();
        int a0 = b.getInt(), a1 = b.getInt(); byte[] t = new byte[b.getInt()];
        d.readFully(t);
        return new Object[] { c, a0, a1, t };
    }

    /** Połączenie jak w Androidzie 11: CNXN → STLS → TLS → CNXN → OPEN shell → odpowiedź. */
    public Thread polaczenie(String odpowiedz, Runnable poPoleceniu) {
        Thread w = new Thread(() -> {
            try (Socket z = s.accept()) {
                Object[] p = czytaj(z.getInputStream());
                if (!"CNXN".equals(p[0])) { blad = "zamiast CNXN: " + p[0]; return; }
                pisz(z.getOutputStream(), "STLS", 0x01000000, 0, new byte[0]);
                p = czytaj(z.getInputStream());
                if (!"STLS".equals(p[0])) { blad = "zamiast STLS: " + p[0]; return; }
                SSLSocket t = tls(z);
                pisz(t.getOutputStream(), "CNXN", 0x01000001, 256 * 1024, "device::ro.product.name=PX30;features=shell_v2,cmd".getBytes());
                while (true) {
                    p = czytaj(t.getInputStream());
                    if ("OPEN".equals(p[0])) {
                        int zd = (Integer) p[1];
                        polecenie = new String((byte[]) p[3]).replace("\u0000", "");
                        poPoleceniu.run();
                        pisz(t.getOutputStream(), "OKAY", 7, zd, new byte[0]);
                        pisz(t.getOutputStream(), "WRTE", 7, zd, odpowiedz.getBytes());
                        try { czytaj(t.getInputStream()); } catch (java.io.EOFException e) { return; }   // X5 ma już wynik i się rozłączył
                        pisz(t.getOutputStream(), "CLSE", 7, zd, new byte[0]);
                        Thread.sleep(300);
                        return;
                    }
                }
            } catch (Throwable x) { blad = String.valueOf(x); }
        });
        w.start();
        return w;
    }
}
