package pl.lewym90.x5;

import android.Manifest;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telecom.TelecomManager;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.Collator;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Własny ekran Telefon (od 1.8): ostatnie połączenia, kontakty z iPhone'a (z częstymi na górze), klawiatura.
 * Dane z książki i historii, które radio pobiera z iPhone'a przez Bluetooth (PBAP); dzwonienie przez system połączeń
 * Androida (Telecom → HFP iPhone'a). Ekran rozmowy zostaje ten z radia. Po stuknięciu kontaktu X5 odlicza 2 s
 * („Dzwonię do…”, Anuluj) – w jeździe łatwo trafić nie w ten wiersz.
 */
final class Telefon {
    static final Locale PL = new Locale("pl", "PL");

    static final class Numer { String numer, typ; Numer(String n, String t) { numer = n; typ = t; } }
    static final class Kontakt { String nazwa = ""; boolean ulubiony; final List<Numer> numery = new ArrayList<>(); String litera = ""; }
    static final class Polaczenie { String nazwa = "", numer = "", typNumeru = ""; int typ; long czas; }

    // dane trzymamy między wejściami na ekran (radio ma ~1000 kontaktów – nie czytamy ich przy każdym stuknięciu)
    static volatile List<Kontakt> kontakty;
    static volatile List<Polaczenie> ostatnie;
    static volatile long wczytano;
    private static volatile boolean wczytuje;

    final Glowna g;
    final Motyw m;
    private ListView lista;
    private TextView numer;
    private final StringBuilder wpisany = new StringBuilder();
    private String szukane = "";
    private FrameLayout nakladka;
    private Runnable dzwonPo;

    Telefon(Glowna g) { this.g = g; this.m = g.m; }

    static boolean zgoda(Glowna g) {
        return g.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
                && g.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED;
    }

    static void poprosZgody(Glowna g) {
        g.requestPermissions(new String[] { Manifest.permission.READ_CONTACTS, Manifest.permission.READ_CALL_LOG,
                Manifest.permission.READ_PHONE_STATE, Manifest.permission.CALL_PHONE }, 4);
    }

    /** Czy iPhone jest połączony do rozmów (konto HFP w systemie połączeń). null = nie wiadomo (brak zgody). */
    Boolean polaczony() {
        try {
            if (g.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return null;
            TelecomManager tm = (TelecomManager) g.getSystemService(android.content.Context.TELECOM_SERVICE);
            return tm != null && !tm.getCallCapablePhoneAccounts().isEmpty();
        } catch (Throwable t) { return null; }
    }

    // ================================================================== dane
    void wczytajJesliTrzeba() {
        if (!zgoda(g) || wczytuje) return;
        if (kontakty != null && System.currentTimeMillis() - wczytano < 60_000L) return;
        wczytuje = true;
        new Thread(() -> {
            List<Kontakt> k = null; List<Polaczenie> o = null;
            try { k = czytajKontakty(g.getContentResolver()); } catch (Throwable t) { g.dopiszDiag("TELEFON: kontakty – " + t); }
            try { o = czytajHistorie(g.getContentResolver()); } catch (Throwable t) { g.dopiszDiag("TELEFON: historia – " + t); }
            final List<Kontakt> fk = k; final List<Polaczenie> fo = o;
            g.h.post(() -> {
                if (fk != null) kontakty = fk;
                if (fo != null) ostatnie = fo;
                wczytano = System.currentTimeMillis(); wczytuje = false;
                if (g.biezacy.equals("telefon")) g.zbuduj();
            });
        }, "telefon").start();
    }

    static List<Kontakt> czytajKontakty(ContentResolver cr) {
        Map<Long, Kontakt> w = new LinkedHashMap<>();
        String[] kol = { ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL, ContactsContract.CommonDataKinds.Phone.STARRED };
        try (Cursor c = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, kol, null, null, null)) {
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                String nr = c.getString(2);
                if (nr == null || nr.trim().isEmpty()) continue;
                Kontakt k = w.get(id);
                if (k == null) { k = new Kontakt(); k.nazwa = c.getString(1) == null ? nr : c.getString(1).trim(); w.put(id, k); }
                k.ulubiony |= c.getInt(5) == 1;
                String typ = typNumeru(c.getInt(3), c.getString(4));
                boolean jest = false;
                for (Numer n : k.numery) if (bezZnakow(n.numer).equals(bezZnakow(nr))) jest = true;
                if (!jest) k.numery.add(new Numer(nr.trim(), typ));
            }
        }
        List<Kontakt> l = new ArrayList<>(w.values());
        Collator col = Collator.getInstance(PL);
        Collections.sort(l, (a, b) -> col.compare(a.nazwa, b.nazwa));
        for (Kontakt k : l) k.litera = litera(k.nazwa);
        return l;
    }

    static List<Polaczenie> czytajHistorie(ContentResolver cr) {
        List<Polaczenie> l = new ArrayList<>();
        String[] kol = { CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.CACHED_NUMBER_TYPE, CallLog.Calls.CACHED_NUMBER_LABEL };
        try (Cursor c = cr.query(CallLog.Calls.CONTENT_URI, kol, null, null, CallLog.Calls.DATE + " DESC")) {
            while (c != null && c.moveToNext() && l.size() < 60) {
                Polaczenie p = new Polaczenie();
                p.numer = c.getString(0) == null ? "" : c.getString(0);
                p.nazwa = c.getString(1) == null ? "" : c.getString(1);
                p.typ = c.getInt(2); p.czas = c.getLong(3);
                p.typNumeru = c.isNull(4) ? "" : typNumeru(c.getInt(4), c.getString(5));
                l.add(p);
            }
        }
        return l;
    }

    static String typNumeru(int t, String etykieta) {
        switch (t) {
            case ContactsContract.CommonDataKinds.Phone.TYPE_MOBILE: return "komórka";
            case ContactsContract.CommonDataKinds.Phone.TYPE_HOME: return "dom";
            case ContactsContract.CommonDataKinds.Phone.TYPE_WORK: case ContactsContract.CommonDataKinds.Phone.TYPE_WORK_MOBILE: return "praca";
            case ContactsContract.CommonDataKinds.Phone.TYPE_MAIN: return "główny";
            default: return etykieta == null || etykieta.isEmpty() ? "telefon" : etykieta;
        }
    }

    /** „+48600100200” → „600 100 200”; zagraniczne i krótkie bez zmian. */
    static String ladny(String n) {
        String b = bezZnakow(n);
        if (b.matches("\\d{9}")) return b.substring(0, 3) + " " + b.substring(3, 6) + " " + b.substring(6);
        return n == null ? "" : n.trim();
    }

    static String bezZnakow(String n) { return n == null ? "" : n.replaceAll("[^0-9+]", "").replaceFirst("^\\+48", "").replaceFirst("^0048", ""); }

    static String litera(String nazwa) {
        for (int i = 0; i < nazwa.length(); i++) {
            char ch = nazwa.charAt(i);
            if (Character.isLetter(ch)) return String.valueOf(Character.toUpperCase(ch));
            if (Character.isDigit(ch)) return "#";
        }
        return "#";
    }

    /** Najczęstsze w historii (i oznaczone gwiazdką w iPhonie) – na górze listy kontaktów. */
    static List<Kontakt> czeste(List<Kontakt> kon, List<Polaczenie> his, int ile) {
        List<Kontakt> w = new ArrayList<>();
        if (kon == null) return w;
        Map<String, Kontakt> poNumerze = new HashMap<>();
        for (Kontakt k : kon) for (Numer n : k.numery) poNumerze.put(bezZnakow(n.numer), k);
        Map<Kontakt, Integer> licz = new LinkedHashMap<>();
        if (his != null) for (Polaczenie p : his) { Kontakt k = poNumerze.get(bezZnakow(p.numer)); if (k != null && p.typ != CallLog.Calls.MISSED_TYPE) licz.put(k, (licz.containsKey(k) ? licz.get(k) : 0) + 1); }
        List<Map.Entry<Kontakt, Integer>> e = new ArrayList<>(licz.entrySet());
        Collections.sort(e, (a, b) -> b.getValue() - a.getValue());
        for (Map.Entry<Kontakt, Integer> x : e) if (w.size() < ile) w.add(x.getKey());
        for (Kontakt k : kon) if (k.ulubiony && !w.contains(k) && w.size() < ile) w.add(k);
        return w;
    }

    // ================================================================== ekran
    /** Buduje treść ekranu w obszarze (x, y, szer., wys.) – nagłówek i dok robi Glowna. */
    void buduj(FrameLayout e, int x, int y, int w, int h) {
        wczytajJesliTrzeba();
        int gap = 16, wHist = 380, wKlaw = 356, wKon = w - wHist - wKlaw - 2 * gap;
        Ui.w(e, kolumnaHistoria(wHist, h), x, y, wHist, h);
        Ui.w(e, kolumnaKontakty(wKon, h), x + wHist + gap, y, wKon, h);
        Ui.w(e, kolumnaKlawiatura(wKlaw, h), x + wHist + gap + wKon + gap, y, wKlaw, h);
    }

    private FrameLayout karta() {
        FrameLayout k = new FrameLayout(g);
        k.setBackground(Ui.karta(m));
        return k;
    }

    private TextView tytul(String t) { return Ui.tekst(g, t, 22, m.txt, Ui.J500); }

    private View kolumnaHistoria(int w, int h) {
        FrameLayout k = karta();
        LinearLayout p = Ui.pion(g, 0);
        p.setPadding(22, 18, 14, 10);
        LinearLayout gl = Ui.poziom(g, 10);
        gl.setGravity(Gravity.CENTER_VERTICAL);
        gl.addView(tytul("Ostatnie"), Ui.lpW(0, Ui.WRAP, 1));
        TextView apl = Ui.tekst(g, "Telefon radia", 16, m.sub, Ui.J400);
        apl.setPadding(14, 0, 14, 0); apl.setGravity(Gravity.CENTER_VERTICAL);
        apl.setBackground(Ui.kafel(m));
        apl.setOnClickListener(v -> { if (!g.uruchomCicho("com.imotor.contacts") && !g.uruchomCicho("com.imotor.dialer")) g.toast("Brak aplikacji telefonu radia"); });
        gl.addView(apl, Ui.lpM(Ui.WRAP, 40, 0, 0, 8, 0));
        p.addView(gl, Ui.lp(Ui.MATCH, 44));
        if (!zgoda(g)) { p.addView(brakZgody(), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        List<Polaczenie> o = ostatnie;
        if (o == null) { p.addView(komunikat("Wczytuję historię z iPhone'a…", null), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        if (o.isEmpty()) { p.addView(komunikat("Brak połączeń", "Historia pojawi się, gdy radio pobierze ją z iPhone'a."), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        ScrollView sv = new ScrollView(g);
        sv.setVerticalScrollBarEnabled(false); sv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        sv.setVerticalFadingEdgeEnabled(true); sv.setFadingEdgeLength(30);
        LinearLayout l = Ui.pion(g, 0);
        Map<String, String> nazwy = nazwyPoNumerze();
        for (int i = 0; i < o.size(); i++) {
            Polaczenie c = o.get(i);
            if (i > 0) l.addView(Ui.kreska(g, m.ramka), Ui.lpM(Ui.MATCH, 1, 56, 0, 8, 0));
            l.addView(wierszHistorii(c, nazwy), Ui.lp(Ui.MATCH, 72));
        }
        sv.addView(l);
        p.addView(sv, Ui.lpM(Ui.MATCH, 0, 0, 6, 0, 0));
        ((LinearLayout.LayoutParams) sv.getLayoutParams()).weight = 1;
        k.addView(p);
        return k;
    }

    private Map<String, String> nazwyPoNumerze() {
        Map<String, String> w = new HashMap<>();
        List<Kontakt> kon = kontakty;
        if (kon != null) for (Kontakt k : kon) for (Numer n : k.numery) w.put(bezZnakow(n.numer), k.nazwa);
        return w;
    }

    private View wierszHistorii(Polaczenie c, Map<String, String> nazwy) {
        LinearLayout r = Ui.poziom(g, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        boolean nieodebrane = c.typ == CallLog.Calls.MISSED_TYPE || c.typ == CallLog.Calls.REJECTED_TYPE;
        int czerw = m.ciemny ? 0xFFFF7A6E : 0xFFD0342C;
        int ik = c.typ == CallLog.Calls.OUTGOING_TYPE ? R.drawable.ic_call_out : nieodebrane ? R.drawable.ic_call_missed : R.drawable.ic_call_in;
        FrameLayout kolko = new FrameLayout(g);
        kolko.setBackground(StartNowy.owal(nieodebrane ? (czerw & 0xFFFFFF) | 0x1F000000 : m.kafel1, nieodebrane ? 0 : m.ramka, 1));
        kolko.addView(Ui.ikona(g, ik, nieodebrane ? czerw : m.sub, 22), new FrameLayout.LayoutParams(22, 22, Gravity.CENTER));
        r.addView(kolko, Ui.lp(42, 42));
        String naz = !c.nazwa.isEmpty() ? c.nazwa : nazwy.containsKey(bezZnakow(c.numer)) ? nazwy.get(bezZnakow(c.numer)) : c.numer.isEmpty() ? "Numer ukryty" : c.numer;
        LinearLayout t = Ui.pion(g, 3);
        t.addView(Ui.tekst(g, naz, 21, nieodebrane ? czerw : m.txt, Ui.J500));
        String opis = kiedy(c.czas) + (c.typNumeru.isEmpty() ? "" : ", " + c.typNumeru);
        t.addView(Ui.tekst(g, opis, 16, m.dim, Ui.J400));
        r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
        final String nazwa = naz;
        if (!c.numer.isEmpty()) r.setOnClickListener(v -> dzwon(nazwa, c.numer, c.typNumeru));
        return r;
    }

    static String kiedy(long t) {
        Calendar k = Calendar.getInstance(), d = Calendar.getInstance();
        d.setTimeInMillis(t);
        String godz = new SimpleDateFormat("H:mm", PL).format(new Date(t));
        if (k.get(Calendar.YEAR) == d.get(Calendar.YEAR) && k.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)) return "dziś " + godz;
        k.add(Calendar.DAY_OF_YEAR, -1);
        if (k.get(Calendar.YEAR) == d.get(Calendar.YEAR) && k.get(Calendar.DAY_OF_YEAR) == d.get(Calendar.DAY_OF_YEAR)) return "wczoraj " + godz;
        if (System.currentTimeMillis() - t < 6 * DateUtils.DAY_IN_MILLIS) return new SimpleDateFormat("EEEE H:mm", PL).format(new Date(t));
        return new SimpleDateFormat("d MMMM", PL).format(new Date(t));
    }

    // ------------------------------------------------------------------ kontakty
    private View kolumnaKontakty(int w, int h) {
        FrameLayout k = karta();
        LinearLayout p = Ui.pion(g, 0);
        p.setPadding(22, 18, 10, 10);
        p.addView(tytul("Kontakty"), Ui.lp(Ui.MATCH, 44));
        if (!zgoda(g)) { p.addView(brakZgody(), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        // szukanie
        LinearLayout sz = Ui.poziom(g, 12);
        sz.setGravity(Gravity.CENTER_VERTICAL);
        sz.setPadding(18, 0, 18, 0);
        sz.setBackground(Ui.kafel(m));
        sz.addView(Ui.ikona(g, R.drawable.ic_search, m.sub, 24));
        EditText et = new EditText(g);
        et.setBackground(null);
        et.setHint("Szukaj kontaktu");
        et.setHintTextColor(m.dim); et.setTextColor(m.txt);
        et.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 20);
        et.setTypeface(Ui.J400);
        et.setSingleLine(true);
        et.setPadding(0, 0, 0, 0);
        et.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        et.setText(szukane);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { szukane = s.toString(); odswiezListe(); }
        });
        sz.addView(et, Ui.lpW(0, Ui.MATCH, 1));
        p.addView(sz, Ui.lpM(Ui.MATCH, 54, 0, 6, 12, 8));
        List<Kontakt> kon = kontakty;
        if (kon == null) { p.addView(komunikat("Wczytuję kontakty z iPhone'a…", null), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        if (kon.isEmpty()) { p.addView(komunikat("Brak kontaktów", "Radio pobiera książkę z iPhone'a po połączeniu Bluetooth – na iPhonie zezwól na udostępnianie kontaktów."), Ui.lpW(Ui.MATCH, 0, 1)); k.addView(p); return k; }
        LinearLayout r = Ui.poziom(g, 0);
        lista = new ListView(g);
        lista.setDivider(null);
        lista.setSelector(new android.graphics.drawable.ColorDrawable(0));
        lista.setVerticalScrollBarEnabled(false);
        lista.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lista.setVerticalFadingEdgeEnabled(true); lista.setFadingEdgeLength(30);
        lista.setAdapter(new Adapter());
        r.addView(lista, Ui.lpW(0, Ui.MATCH, 1));
        r.addView(litery(kon), Ui.lp(30, Ui.MATCH));
        p.addView(r, Ui.lpW(Ui.MATCH, 0, 1));
        k.addView(p);
        return k;
    }

    /** Wiersze listy: [nagłówek] albo kontakt. Częste na górze, potem alfabet (albo wyniki szukania). */
    private final List<Object> wiersze = new ArrayList<>();

    private void przygotujWiersze() {
        wiersze.clear();
        List<Kontakt> kon = kontakty;
        if (kon == null) return;
        String q = szukane.trim().toLowerCase(PL);
        if (!q.isEmpty()) {
            String cyfry = q.replaceAll("[^0-9]", "");
            for (Kontakt k : kon) {
                boolean ok = k.nazwa.toLowerCase(PL).contains(q) || bezOgonkow(k.nazwa.toLowerCase(PL)).contains(bezOgonkow(q));
                if (!ok && cyfry.length() >= 3) for (Numer n : k.numery) if (bezZnakow(n.numer).contains(cyfry)) ok = true;
                if (ok) wiersze.add(k);
            }
            if (wiersze.isEmpty()) wiersze.add("Nic nie znaleziono");
            return;
        }
        List<Kontakt> cz = czeste(kon, ostatnie, 5);
        if (!cz.isEmpty()) { wiersze.add("Częste"); wiersze.addAll(cz); }
        String lit = null;
        for (Kontakt k : kon) {
            if (!k.litera.equals(lit)) { lit = k.litera; wiersze.add(lit); }
            wiersze.add(k);
        }
    }

    static String bezOgonkow(String s) {
        return java.text.Normalizer.normalize(s.replace('ł', 'l').replace('Ł', 'L'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    private void odswiezListe() {
        if (lista == null) return;
        przygotujWiersze();
        ((BaseAdapter) lista.getAdapter()).notifyDataSetChanged();
        lista.setSelection(0);
    }

    private final class Adapter extends BaseAdapter {
        Adapter() { przygotujWiersze(); }
        @Override public int getCount() { return wiersze.size(); }
        @Override public Object getItem(int i) { return wiersze.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return wiersze.get(i) instanceof String ? 0 : 1; }
        @Override public boolean isEnabled(int i) { return wiersze.get(i) instanceof Kontakt; }

        @Override public View getView(int i, View v, ViewGroup rodzic) {
            Object o = wiersze.get(i);
            if (o instanceof String) {
                TextView t = v instanceof TextView ? (TextView) v : Ui.tekst(g, "", 18, m.akcent, Ui.J500);
                t.setText((String) o);
                t.setPadding(4, 16, 0, 6);
                return t;
            }
            Kontakt k = (Kontakt) o;
            LinearLayout r = v instanceof LinearLayout ? (LinearLayout) v : wierszKontaktu();
            TextView in = (TextView) ((FrameLayout) r.getChildAt(0)).getChildAt(0);
            in.setText(inicjaly(k.nazwa));
            ((TextView) r.getChildAt(1)).setText(k.nazwa);
            TextView n = (TextView) r.getChildAt(2);
            n.setText(k.numery.size() > 1 ? k.numery.size() + " numery" : k.numery.get(0).typ);
            r.setOnClickListener(x -> wybierz(k));
            return r;
        }
    }

    private LinearLayout wierszKontaktu() {
        LinearLayout r = Ui.poziom(g, 14);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(0, 0, 12, 0);
        r.setLayoutParams(new ListView.LayoutParams(ListView.LayoutParams.MATCH_PARENT, ListView.LayoutParams.WRAP_CONTENT));
        r.setMinimumHeight(64);
        r.setPadding(0, 6, 12, 6);
        FrameLayout av = new FrameLayout(g);
        av.setBackground(StartNowy.owal((m.akcent & 0xFFFFFF) | (m.ciemny ? 0x2E000000 : 0x24000000), 0, 0));
        TextView in = Ui.tekst(g, "", 18, m.akcent, Ui.J500);
        in.setGravity(Gravity.CENTER);
        av.addView(in, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        r.addView(av, new LinearLayout.LayoutParams(46, 46));
        TextView nz = Ui.tekst(g, "", 21, m.txt, Ui.J400);
        nz.setSingleLine(false); nz.setMaxLines(2);   // długie nazwy w dwóch liniach zamiast „…”
        r.addView(nz, Ui.lpW(0, Ui.WRAP, 1));
        r.addView(Ui.tekst(g, "", 16, m.dim, Ui.J400));
        return r;
    }

    static String inicjaly(String n) {
        String[] c = n.trim().split("\\s+");
        StringBuilder s = new StringBuilder();
        for (String x : c) if (!x.isEmpty() && Character.isLetterOrDigit(x.charAt(0)) && s.length() < 2) s.append(Character.toUpperCase(x.charAt(0)));
        return s.length() == 0 ? "#" : s.toString();
    }

    /** Pionowy alfabet obok listy: dotknięcie (i przesuwanie palcem) skacze do litery. */
    private View litery(List<Kontakt> kon) {
        List<String> l = new ArrayList<>();
        for (Kontakt k : kon) if (!l.contains(k.litera)) l.add(k.litera);
        LinearLayout p = Ui.pion(g, 0);
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        for (String s : l) {
            TextView t = Ui.tekst(g, s, l.size() > 24 ? 13 : 15, m.sub, Ui.J500);
            t.setGravity(Gravity.CENTER);
            p.addView(t, Ui.lpW(Ui.MATCH, 0, 1));
        }
        p.setOnTouchListener((v, ev) -> {
            if (ev.getActionMasked() == MotionEvent.ACTION_DOWN || ev.getActionMasked() == MotionEvent.ACTION_MOVE) {
                int i = (int) Math.max(0, Math.min(l.size() - 1, ev.getY() / Math.max(1, v.getHeight()) * l.size()));
                skocz(l.get(i));
            }
            return true;
        });
        return p;
    }

    /** Litery są w liście tylko w części alfabetycznej („Częste” to osobny nagłówek). */
    private void skocz(String lit) {
        if (lista == null) return;
        for (int i = 0; i < wiersze.size(); i++) if (lit.equals(wiersze.get(i))) { lista.setSelection(i); return; }
    }

    private void wybierz(Kontakt k) {
        if (k.numery.size() == 1) { dzwon(k.nazwa, k.numery.get(0).numer, k.numery.get(0).typ); return; }
        // kilka numerów: wybór dużymi przyciskami
        List<View> b = new ArrayList<>();
        for (Numer n : k.numery) {
            LinearLayout r = Ui.poziom(g, 14);
            r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(22, 0, 22, 0);
            r.setBackground(Ui.kafel(m));
            r.addView(Ui.ikona(g, R.drawable.ic_phone, m.akcent, 26));
            LinearLayout t = Ui.pion(g, 2);
            t.addView(Ui.tekst(g, n.typ, 20, m.txt, Ui.J500));
            t.addView(Ui.tekst(g, n.numer, 17, m.sub, Ui.J400));
            r.addView(t, Ui.lpW(0, Ui.WRAP, 1));
            r.setOnClickListener(v -> { zamknijNakladke(); polacz(k.nazwa, n.numer); });
            b.add(r);
        }
        nakladka(k.nazwa, "Który numer?", b, null);
    }

    // ------------------------------------------------------------------ klawiatura
    private View kolumnaKlawiatura(int w, int h) {
        FrameLayout k = karta();
        LinearLayout p = Ui.pion(g, 0);
        p.setPadding(20, 16, 20, 18);
        Boolean pol = polaczony();
        LinearLayout st = Ui.poziom(g, 8);
        st.setGravity(Gravity.CENTER_VERTICAL);
        View kr = new View(g);
        kr.setBackground(StartNowy.owal(pol == null ? m.dim : pol ? 0xFF34C759 : (m.ciemny ? 0xFFFF7A6E : 0xFFD0342C), 0, 0));
        st.addView(kr, Ui.lp(10, 10));
        st.addView(Ui.tekst(g, pol == null ? "stan telefonu nieznany" : pol ? "iPhone połączony" : "iPhone nie jest połączony", 16, m.sub, Ui.J400));
        p.addView(st, Ui.lp(Ui.MATCH, 26));
        LinearLayout wys = Ui.poziom(g, 6);
        wys.setGravity(Gravity.CENTER_VERTICAL);
        numer = Ui.tekst(g, "", 36, m.txt, Ui.J400);
        numer.setFontFeatureSettings("lnum");
        numer.setGravity(Gravity.CENTER);
        wys.addView(numer, Ui.lpW(0, Ui.WRAP, 1));
        ImageView cof = Ui.ikona(g, R.drawable.ic_backspace, m.sub, 30);
        cof.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        cof.setOnClickListener(v -> { if (wpisany.length() > 0) { wpisany.setLength(wpisany.length() - 1); pokazNumer(); } });
        cof.setOnLongClickListener(v -> { wpisany.setLength(0); pokazNumer(); return true; });
        wys.addView(cof, Ui.lp(52, 52));
        p.addView(wys, Ui.lp(Ui.MATCH, 56));
        String[][] kl = { { "1", "" }, { "2", "ABC" }, { "3", "DEF" }, { "4", "GHI" }, { "5", "JKL" }, { "6", "MNO" }, { "7", "PQRS" }, { "8", "TUV" }, { "9", "WXYZ" }, { "*", "" }, { "0", "+" }, { "#", "" } };
        for (int r = 0; r < 4; r++) {
            LinearLayout rz = Ui.poziom(g, 10);
            for (int c = 0; c < 3; c++) {
                String[] x = kl[r * 3 + c];
                LinearLayout b = Ui.pion(g, 0);
                b.setGravity(Gravity.CENTER);
                b.setBackground(Ui.kafel(m));
                TextView cy = Ui.tekst(g, x[0], 30, m.txt, Ui.J400);
                cy.setGravity(Gravity.CENTER);
                b.addView(cy);
                if (!x[1].isEmpty()) { TextView li = Ui.tekst(g, x[1], 11, m.dim, Ui.J500); li.setLetterSpacing(0.15f); li.setGravity(Gravity.CENTER); b.addView(li); }
                b.setOnClickListener(v -> { if (wpisany.length() < 20) { wpisany.append(x[0]); pokazNumer(); } });
                if (x[0].equals("0")) b.setOnLongClickListener(v -> { if (wpisany.length() < 20) { wpisany.append('+'); pokazNumer(); } return true; });
                StartNowy.nacisk(b);
                rz.addView(b, Ui.lpW(0, Ui.MATCH, 1));
            }
            p.addView(rz, Ui.lpM(Ui.MATCH, 0, 0, r == 0 ? 6 : 10, 0, 0));
            ((LinearLayout.LayoutParams) rz.getLayoutParams()).weight = 1;
        }
        LinearLayout dz = Ui.poziom(g, 12);
        dz.setGravity(Gravity.CENTER);
        dz.setBackground(Ui.kafelAkcent(m));
        dz.addView(Ui.ikona(g, R.drawable.ic_phone, m.naAkc, 26));
        dz.addView(Ui.tekst(g, "Zadzwoń", 22, m.naAkc, Ui.J500));
        dz.setOnClickListener(v -> { if (wpisany.length() > 0) polacz(wpisany.toString(), wpisany.toString()); else g.toast("Wpisz numer"); });
        StartNowy.nacisk(dz);
        p.addView(dz, Ui.lpM(Ui.MATCH, 64, 0, 14, 0, 0));
        k.addView(p);
        pokazNumer();
        return k;
    }

    private void pokazNumer() {
        if (numer == null) return;
        String s = wpisany.toString();
        Ui.dopasuj(numer, s.isEmpty() ? " " : s, 260, 36, 22, 1);
        numer.setTextColor(m.txt);
    }

    // ------------------------------------------------------------------ dzwonienie
    /** Stuknięty wiersz: 2 s na zmianę zdania („Dzwonię do…”, Anuluj), potem połączenie. */
    void dzwon(String nazwa, String nr, String typ) {
        View anuluj = przyciskNakladki("Anuluj", R.drawable.ic_x, false);
        View teraz = przyciskNakladki("Dzwoń teraz", R.drawable.ic_phone, true);
        List<View> b = new ArrayList<>();
        b.add(anuluj); b.add(teraz);
        Runnable po = () -> { zamknijNakladke(); polacz(nazwa, nr); };
        anuluj.setOnClickListener(v -> zamknijNakladke());
        teraz.setOnClickListener(v -> { Runnable r = dzwonPo; if (r != null) r.run(); });
        nakladka("Dzwonię do: " + nazwa, (typ == null || typ.isEmpty() ? "" : typ + ", ") + nr, b, po);
    }

    private View przyciskNakladki(String t, int ik, boolean glowny) {
        LinearLayout b = Ui.poziom(g, 12);
        b.setGravity(Gravity.CENTER);
        b.setBackground(glowny ? Ui.kafelAkcent(m) : Ui.kafel(m));
        int kol = glowny ? m.naAkc : m.txt;
        b.addView(Ui.ikona(g, ik, kol, 26));
        b.addView(Ui.tekst(g, t, 22, kol, Ui.J500));
        StartNowy.nacisk(b);
        return b;
    }

    /** Okno nad ekranem (wybór numeru, „Dzwonię do…”); po = co zrobić po 2 s (null = czekaj na wybór). */
    private void nakladka(String tyt, String opis, List<View> przyciski, Runnable po) {
        zamknijNakladke();
        // dopiero PO zamknięciu poprzedniego okna (do 1.11.2 zerowało to „Dzwoń teraz” i odliczanie – nic nie dzwoniło)
        dzwonPo = po;
        FrameLayout e = g.ekran;
        nakladka = new FrameLayout(g);
        nakladka.setTranslationZ(300);
        View zas = new View(g);
        zas.setBackgroundColor(m.ciemny ? 0xB3000000 : 0x80D9DDE3);
        zas.setOnClickListener(v -> zamknijNakladke());
        nakladka.addView(zas, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
        LinearLayout k = Ui.pion(g, 0);
        k.setPadding(36, 30, 36, 30);
        k.setBackground(Ui.karta(m));
        k.setClickable(true);
        if (!m.ciemny) k.setElevation(16);
        TextView t = Ui.tekst(g, tyt, 30, m.txt, Ui.J500);
        k.addView(t);
        if (opis != null && !opis.isEmpty()) k.addView(Ui.tekst(g, opis, 21, m.sub, Ui.J400), Ui.lpM(Ui.WRAP, Ui.WRAP, 0, 8, 0, 0));
        View pasek = null;
        if (po != null) {   // odliczanie: pasek się wypełnia w 2 s
            FrameLayout pt = new FrameLayout(g);
            pt.setBackground(Ui.pelne(m.ramka, 3, 0, 0));
            pasek = new View(g);
            pasek.setBackground(Ui.pelne(m.akcent, 3, 0, 0));
            pasek.setPivotX(0); pasek.setScaleX(0f);
            pt.addView(pasek, new FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH));
            k.addView(pt, Ui.lpM(Ui.MATCH, 6, 0, 22, 0, 0));
        }
        LinearLayout rz = Ui.poziom(g, 14);
        boolean poziomo = po != null;
        LinearLayout kont = poziomo ? rz : Ui.pion(g, 12);
        for (View b : przyciski) kont.addView(b, poziomo ? Ui.lpW(0, 70, 1) : Ui.lp(Ui.MATCH, 76));
        k.addView(kont, Ui.lpM(Ui.MATCH, Ui.WRAP, 0, 24, 0, 0));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(640, Ui.WRAP, Gravity.CENTER);
        nakladka.addView(k, lp);
        Ui.w(e, nakladka, 0, 0, Styl.W, Styl.H);
        if (g.m.styl.equals(StartNowy.CERAMIKA)) Ceramika.bezPrzycinania(nakladka);
        if (po != null) {
            final View pk = pasek;
            pk.animate().scaleX(1f).setDuration(2000).setInterpolator(new android.view.animation.LinearInterpolator()).start();
            final FrameLayout ta = nakladka;
            g.h.postDelayed(() -> { if (nakladka == ta && dzwonPo == po) po.run(); }, 2000);
        }
    }

    void zamknijNakladke() {
        dzwonPo = null;
        if (nakladka != null) { ViewGroup p = (ViewGroup) nakladka.getParent(); if (p != null) p.removeView(nakladka); nakladka = null; }
    }

    boolean otwartaNakladka() { return nakladka != null; }

    /** Połączenie przez system Androida (konto HFP iPhone'a). Bez zgody na dzwonienie – pytamy i wracamy tu. */
    void polacz(String nazwa, String nr) {
        if (g.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            g.requestPermissions(new String[] { Manifest.permission.CALL_PHONE }, 5);
            g.toast("Zezwól X5 System na dzwonienie i stuknij jeszcze raz");
            return;
        }
        polaczZ(g, nr);
    }

    // ------------------------------------------------------------------ dzwonienie przez iPhone'a (od 1.12: sprawdzamy, czy poszło)
    static final List<String> DZIENNIK = new ArrayList<>();

    static void dziennik(Glowna g, String s) {
        String l = new SimpleDateFormat("d.MM HH:mm:ss", Locale.ROOT).format(new Date()) + "  " + s;
        synchronized (DZIENNIK) { DZIENNIK.add(l); if (DZIENNIK.size() > 30) DZIENNIK.remove(0); }
        g.dopiszDiag("TELEFON: " + s);
    }

    static String koncowka(String nr) { return nr.length() > 3 ? "…" + nr.substring(nr.length() - 3) : nr; }

    /** Systemem połączeń Androida (konto HFP iPhone'a); po 5 s sprawdzamy, czy trwa połączenie – jak nie, wprost przez Bluetooth (HFP). */
    static void polaczZ(Glowna g, String nr) {
        dziennik(g, "dzwonię (" + koncowka(nr) + ") przez system połączeń");
        try { g.startActivity(new Intent(Intent.ACTION_CALL, Uri.fromParts("tel", nr, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
        catch (Throwable t) { dziennik(g, "system połączeń odmówił – " + t.getClass().getSimpleName() + ": " + t.getMessage()); }
        g.h.postDelayed(() -> {
            Boolean rozmowa = wRozmowie(g);
            if (Boolean.TRUE.equals(rozmowa)) { dziennik(g, "połączenie trwa – system połączeń zadziałał"); return; }
            if (rozmowa == null) { dziennik(g, "nie wiem, czy dzwoni – brak zgody na stan telefonu"); return; }
            dziennik(g, "po 5 s nie dzwoni – próbuję wprost przez Bluetooth (HFP)");
            Hfp.dzwon(g, nr, w -> g.h.post(() -> {
                dziennik(g, "Bluetooth (HFP): " + w);
                if (!w.startsWith("OK")) g.toast("Radio nie zadzwoniło – zadzwoń z iPhone'a albo przez „Telefon radia”");
            }));
        }, 5000);
    }

    /** null = nie wiadomo (brak zgody). */
    static Boolean wRozmowie(Glowna g) {
        try {
            TelecomManager tm = (TelecomManager) g.getSystemService(android.content.Context.TELECOM_SERVICE);
            return tm != null && tm.isInCall();
        } catch (SecurityException e) { return null; } catch (Throwable t) { return false; }
    }

    static String raport() {
        StringBuilder s = new StringBuilder("\n=== DZWONIENIE (od 1.12) ===\n");
        synchronized (DZIENNIK) { if (DZIENNIK.isEmpty()) s.append("od startu X5 nie dzwoniłeś\n"); for (String l : DZIENNIK) s.append("  ").append(l).append('\n'); }
        return s.toString();
    }

    // ------------------------------------------------------------------ stany
    private View brakZgody() {
        LinearLayout p = Ui.pion(g, 12);
        p.setGravity(Gravity.CENTER);
        TextView t = Ui.tekst(g, "Zezwól na kontakty i historię", 22, m.txt, Ui.J500);
        t.setGravity(Gravity.CENTER); t.setSingleLine(false); t.setMaxLines(2);
        p.addView(t, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView o = Ui.tekst(g, "X5 System czyta je tylko w radiu – nic nie wysyła.", 17, m.sub, Ui.J400);
        o.setGravity(Gravity.CENTER); o.setSingleLine(false); o.setMaxLines(3);
        p.addView(o, Ui.lp(Ui.MATCH, Ui.WRAP));
        TextView b = Ui.tekst(g, "Zezwól", 20, m.naAkc, Ui.J500);
        b.setGravity(Gravity.CENTER); b.setPadding(30, 0, 30, 0);
        b.setBackground(Ui.kafelAkcent(m));
        b.setOnClickListener(v -> poprosZgody(g));
        p.addView(b, Ui.lpM(Ui.WRAP, 58, 0, 8, 0, 0));
        return p;
    }

    private View komunikat(String t, String o) {
        LinearLayout p = Ui.pion(g, 8);
        p.setGravity(Gravity.CENTER);
        p.setPadding(10, 0, 18, 0);
        TextView a = Ui.tekst(g, t, 20, m.txt, Ui.J500);
        a.setGravity(Gravity.CENTER); a.setSingleLine(false); a.setMaxLines(2);
        p.addView(a, Ui.lp(Ui.MATCH, Ui.WRAP));
        if (o != null) { TextView b = Ui.tekst(g, o, 16, m.sub, Ui.J400); b.setGravity(Gravity.CENTER); b.setSingleLine(false); b.setMaxLines(4); p.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP)); }
        return p;
    }
}
