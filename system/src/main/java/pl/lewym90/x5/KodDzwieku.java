package pl.lewym90.x5;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.ProviderInfo;
import android.graphics.Rect;
import android.util.Base64;
import android.view.accessibility.AccessibilityNodeInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Od 1.24, pod własny Korektor: radio odrzuca zmianę tonów z X5 („Package android does not belong to…”), więc do pobieranego raportu trafia fragment
 * oprogramowania radia, który obsługuje dźwięk (sam odczyt plików, nic nie uruchamia ani nie zmienia) i układ okna fabrycznego korektora. Nic osobistego.
 */
final class KodDzwieku {
    private KodDzwieku() { }
    private static final int LIMIT = 9_000_000;
    static volatile String okno = "";

    /** Do raportu.txt: „KOD <nazwa> <gzip base64>” – woła wątek serwera, więc ekranu nie zatrzymuje. */
    static String raport(Context c) {
        StringBuilder s = new StringBuilder();
        if (!okno.isEmpty()) s.append("\n=== OKNO KOREKTORA RADIA ===\n").append(okno);
        s.append("\n=== KOD DŹWIĘKU RADIA (gzip, base64) ===\n");
        List<File> f = new ArrayList<>();
        for (String n : new String[] { "com.imotor.services.jar", "com.imotor.common.jar", "com.imotor.framework.jar" }) f.add(new File("/system/framework", n));
        try { ApplicationInfo a = c.getPackageManager().getApplicationInfo("com.imotor.soundequalizer", 0); f.add(0, new File(a.sourceDir)); } catch (Throwable t) { s.append("korektor: ").append(t.getClass().getSimpleName()).append('\n'); }
        try { ProviderInfo p = c.getPackageManager().resolveContentProvider("isettings", 0); if (p != null) { s.append("isettings: ").append(p.packageName).append(" / ").append(p.name).append(", zapis: ").append(p.writePermission).append('\n'); f.add(1, new File(p.applicationInfo.sourceDir)); } else s.append("isettings: brak\n"); } catch (Throwable t) { s.append("isettings: ").append(t.getClass().getSimpleName()).append('\n'); }
        for (File x : f) try { dodaj(x, s); } catch (Throwable t) { s.append(x.getName()).append(": ").append(t.getClass().getSimpleName()).append('\n'); }
        return s.toString();
    }

    static void dodaj(File f, StringBuilder s) throws Exception {
        if (!f.canRead()) { s.append(f.getName()).append(": nie do odczytu\n"); return; }
        int ile = 0;
        try (ZipFile z = new ZipFile(f)) {
            for (java.util.Enumeration<? extends ZipEntry> e = z.entries(); e.hasMoreElements(); ) {
                ZipEntry w = e.nextElement(); if (!w.getName().matches("classes\\d*\\.dex")) continue;
                try (InputStream in = z.getInputStream(w)) { ile += kawalek(f.getName() + "/" + w.getName(), Badanie.wszystko(in, (int) Math.max(0, w.getSize())), s); }
            }
        }
        if (ile == 0) for (File o : Badanie.oat(f.getPath())) try (FileInputStream in = new FileInputStream(o)) { ile += kawalek(f.getName() + "/" + o.getName(), Badanie.wszystko(in, (int) o.length()), s); }
        if (ile == 0) s.append(f.getName()).append(": bez kodu dźwięku\n");
    }

    /** Tylko pliki, w których jest obsługa korektora. */
    private static int kawalek(String nazwa, byte[] d, StringBuilder s) throws Exception {
        if (!ma(d, "clw_eq") && !ma(d, "setBass") && !ma(d, "isettings")) return 0;
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        try (GZIPOutputStream g = new GZIPOutputStream(o)) { g.write(d); }
        if (s.length() + o.size() * 4L / 3 > LIMIT) { s.append(nazwa).append(": za duży (").append(o.size() / 1024).append(" kB)\n"); return 1; }
        s.append("KOD ").append(nazwa).append(' ').append(Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)).append('\n');
        return 1;
    }

    private static boolean ma(byte[] d, String t) {
        byte[] w = t.getBytes(StandardCharsets.US_ASCII);
        petla: for (int i = 0; i + w.length <= d.length; i++) { for (int j = 0; j < w.length; j++) if (d[i + j] != w[j]) continue petla; return true; }
        return false;
    }

    /** Układ okna fabrycznego korektora (gdy kierowca go otworzy) – na wypadek, gdyby własny ekran musiał nim sterować. */
    static void zapamietaj(AccessibilityNodeInfo n) {
        if (n == null) return;
        StringBuilder s = new StringBuilder(); drzewo(n, 0, s, new int[] { 0 });
        if (s.length() > okno.length()) okno = s.toString();
    }
    private static void drzewo(AccessibilityNodeInfo n, int gl, StringBuilder s, int[] ile) {
        if (n == null || gl > 20 || ile[0]++ > 300) return;
        Rect r = new Rect(); n.getBoundsInScreen(r);
        for (int i = 0; i < gl; i++) s.append(' ');
        s.append(n.getClassName()).append(' ').append(n.getViewIdResourceName()).append(" „").append(n.getText()).append("” ").append(n.getContentDescription()).append(' ').append(r.toShortString()).append(n.isClickable() ? " klik" : "").append(n.isScrollable() ? " przewija" : "").append(n.isChecked() ? " zaznaczone" : "").append(n.isSelected() ? " wybrane" : "");
        if (n.getRangeInfo() != null) s.append(" zakres ").append(n.getRangeInfo().getMin()).append('…').append(n.getRangeInfo().getMax()).append(" = ").append(n.getRangeInfo().getCurrent());
        s.append(" akcje ").append(n.getActionList().size()).append('\n');
        for (int i = 0; i < n.getChildCount(); i++) drzewo(n.getChild(i), gl + 1, s, ile);
    }
}
