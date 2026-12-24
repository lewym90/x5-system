package pl.lewym90.x5;

import android.content.SharedPreferences;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Co X5 robi po każdym poleceniu głosem (od 1.25). Z rozpoznanego polecenia powstaje Czyn: co pokazać i co wykonać,
 * odpowiedź do przeczytania albo lista do wyboru. Samego ekranu pilnuje Asystent.
 */
final class Rozkazy {
    static final class Czyn {
        int ikona = R.drawable.ic_mik; String tytul = "", opis = "", przycisk = "Zrób to"; Runnable co;
        boolean odpowiedz;                                      // gotowa odpowiedź: nic nie odlicza, przycisk tylko prowadzi dalej
        final List<Wybor> wybor = new ArrayList<>();
        boolean niepewny; boolean przezNawigacje; String zapytaj, trasa;   // pytanie do nawigacji, jej zdanie jest odpowiedzią
    }
    static final class Wybor { String tytul, opis = ""; int ikona; Runnable co; Wybor(String t, String o, int i, Runnable r) { tytul = t; opis = o; ikona = i; co = r; } }

    private final Glowna g;
    Rozkazy(Glowna g) { this.g = g; }

    private static Czyn czyn(int ik, String t, String o, String p, Runnable r) { Czyn c = new Czyn(); c.ikona = ik; c.tytul = t; c.opis = o; c.przycisk = p; c.co = r; return c; }
    static Czyn odp(int ik, String t, String o) { Czyn c = new Czyn(); c.ikona = ik; c.tytul = t; c.opis = o; c.odpowiedz = true; return c; }
    private static Czyn odp(int ik, String t, String o, String p, Runnable r) { Czyn c = odp(ik, t, o); c.przycisk = p; c.co = r; return c; }

    // ================================================================== głośność (główna radia)
    private void glosnosc(int o) {
        final android.content.Context c = g.getApplicationContext();
        Asystent.ROB.execute(() -> {
            Integer v = Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "getMasterVolume").liczba(); if (v == null) return;
            int n = o == Integer.MIN_VALUE ? 0 : o == Integer.MAX_VALUE ? Math.max(v, Motyw.prefs(c).getInt("asystent_glos", 8)) : Math.max(1, Math.min(PasekGlosnosci.max, v + o));
            if (o == Integer.MIN_VALUE && v > 0) Motyw.prefs(c).edit().putInt("asystent_glos", v).apply();
            Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", n);
        });
    }

    private void glosnoscNa(int n) { Asystent.ROB.execute(() -> Sterowanie.wolaj(Sterowanie.U_AUDIO, Sterowanie.AUDIO, "setMasterVolume", Math.max(0, Math.min(PasekGlosnosci.max, n)))); }

    // ================================================================== polecenia bez nazw
    /** Czyn dla polecenia z listy; tekst = co usłyszało radio. Może czytać bazę miejsc – nie na wątku ekranu. */
    Czyn dla(String id, String tekst) {
        if (id == null) return null;
        if (id.startsWith("punkty.")) return punkty(id.substring(7), tekst);
        if (id.equals("radio.fm")) return fm(Polecenia.czestotliwosc(tekst) / 10);
        if (id.startsWith("radio.")) return radio(id.substring(6));
        SharedPreferences p = Motyw.prefs(g);
        switch (id) {
            case "muzyka.nastepna": return czyn(R.drawable.ic_next, "Następna piosenka", "", "Następna", () -> g.odt.nastepny());
            case "muzyka.poprzednia": return czyn(R.drawable.ic_prev, "Poprzednia piosenka", "", "Poprzednia", () -> g.odt.poprzedni());
            case "muzyka.pauza": return czyn(R.drawable.ic_pause, "Zatrzymaj muzykę", "", "Zatrzymaj", () -> { if (RadioInternet.aktywne()) RadioInternet.pauza(); else g.odt.pauza(); });
            case "muzyka.graj": return czyn(R.drawable.ic_play, "Włącz muzykę", "", "Graj", () -> g.odt.graj());
            case "muzyka.co": {
                Glowna.Muz m = g.muzyka();
                if (!m.jest) return odp(R.drawable.ic_music, "Teraz nic nie gra", "");
                Stacje.Stacja s = m.radio ? RadioEkran.teraz() : null;
                if (s != null) return RadioInternet.maTytul(s) ? odp(R.drawable.ic_music, RadioInternet.tytul, RadioInternet.wykonawca + (RadioInternet.wykonawca.isEmpty() ? "" : ", ") + s.nazwa) : odp(R.drawable.ic_radio, s.nazwa, "Stacja nie podaje tytułu");
                return odp(R.drawable.ic_music, m.tytul.isEmpty() ? m.zrodlo : m.tytul, m.wyk);
            }
            case "glos.wiecej": return czyn(R.drawable.ic_glos, "Głośniej", "", "Głośniej", () -> glosnosc(4));
            case "glos.mniej": return czyn(R.drawable.ic_glos, "Ciszej", "", "Ciszej", () -> glosnosc(-4));
            case "glos.cisza": return czyn(R.drawable.ic_glos_nie, "Wycisz", "Wróci po „włącz dźwięk” albo pokrętłem", "Wycisz", () -> glosnosc(Integer.MIN_VALUE));
            case "glos.ustaw": {
                String q = Polecenia.prosto(tekst); int mx = PasekGlosnosci.max, n = q.matches(".*\\b(maks|max|pelny|caly|cala pare|najglosniej).*") ? mx : q.contains("polow") ? mx / 2 : q.contains("zero") ? 0 : Nazwy.liczbaZ(tekst);
                if (n > mx) n = mx; if (n <= 0 && !q.contains("zero")) return odp(R.drawable.ic_glos, "Na ile ustawić głośność?", "Powiedz na przykład „głośność dwanaście”. Najwięcej jest " + mx);
                final int fn = n; return czyn(R.drawable.ic_glos, "Głośność " + n, "Z " + mx, "Ustaw", () -> glosnoscNa(fn));
            }
            case "glos.wlacz": return czyn(R.drawable.ic_glos, "Włącz dźwięk", "", "Włącz", () -> glosnosc(Integer.MAX_VALUE));
            case "dzwiek.bas+": case "dzwiek.bas-": case "dzwiek.sopran+": case "dzwiek.sopran-":
                return czyn(R.drawable.ic_eq, "Zmień brzmienie", "Radio pozwala to zmienić tylko w swoim Korektorze", "Otwórz Korektor", g::korektor);
            case "dzwiek.korektor": return czyn(R.drawable.ic_eq, "Otwórz Korektor", "", "Otwórz", g::korektor);
            case "tel.zadzwon": return Telefon.zgoda(g) ? odp(R.drawable.ic_phone, "Do kogo zadzwonić?", "Powiedz na przykład „zadzwoń do Anny”", "Kontakty", () -> g.pokaz("telefon"))
                    : odp(R.drawable.ic_phone, "Nie widzę kontaktów", "Zezwól X5 na kontakty i dzwonienie", "Zezwól", () -> Telefon.poprosZgody(g));
            case "tel.oddzwon": {
                List<Telefon.Polaczenie> l = Telefon.ostatnie; if (l == null && Telefon.zgoda(g)) try { l = Telefon.czytajHistorie(g.getContentResolver()); } catch (Throwable ignored) { }
                if (l == null || l.isEmpty()) return odp(R.drawable.ic_phone, "Nie widzę ostatnich połączeń", "", "Telefon", () -> g.pokaz("telefon"));
                Telefon.Polaczenie x = l.get(0); String n = x.nazwa.isEmpty() ? Telefon.ladny(x.numer) : x.nazwa;
                return czyn(R.drawable.ic_phone, "Oddzwoń: " + n, Telefon.kiedy(x.czas), "Zadzwoń", () -> g.zadzwon(x.numer, n));
            }
            case "tel.odbierz": case "tel.odrzuc": case "tel.rozlacz": return odp(R.drawable.ic_phone, "Teraz nikt nie dzwoni", "");
            case "kalendarz.dzis": return czyn(R.drawable.ic_calendar, "Pokaż Kalendarz", "", "Pokaż", () -> { if (!(g.biezacy.equals("start") && g.karta != null)) g.pokazKalendarz(); });
            case "kalendarz.nastepne": case "nawi.spotkanie": {
                List<Dane.Wpis> l = g.nadchodzace(); boolean jedz = id.startsWith("nawi");
                if (l == null) return odp(R.drawable.ic_calendar, "Kalendarz jeszcze się nie wczytał", "");
                Dane.Wpis w = null; for (Dane.Wpis x : l) if (!x.calyDzien && (!jedz || !x.miejsce.isEmpty())) { w = x; break; }
                if (w == null) return odp(R.drawable.ic_calendar, jedz ? "Nie ma spotkania z adresem" : "Nie masz nic w planie", "");
                final Dane.Wpis x = w; String o = g.kiedy(x) + (x.miejsce.isEmpty() ? "" : ", " + x.miejsce);
                if (jedz) return cel(x.miejsce, "Prowadź: " + x.tytul, o);
                return x.miejsce.isEmpty() ? odp(R.drawable.ic_calendar, x.tytul, o) : odp(R.drawable.ic_calendar, x.tytul, o, "Prowadź", () -> jedz(x.miejsce));
            }
            case "nawi.dom": return czyn(R.drawable.ic_home, "Prowadź do domu", "", "Prowadź", g::doDomu);
            case "nawi.praca": return nawi(R.drawable.ic_nav, "Prowadź do pracy", "Adres z „Moje adresy” w nawigacji", "Prowadź", "jedź do pracy", true);
            case "nawi.do": return odp(R.drawable.ic_nav, "Dokąd jedziemy?", "Powiedz ulicę, miasto albo sklep, na przykład „jedź na Lipową 12”", "Wpisz adres", () -> { g.otworzNawigacje(); if (g.nawiWlasna()) g.nawi.szukaj(""); });
            case "nawi.koniec": return !g.nawi.prowadzi && g.nawiWlasna() ? odp(R.drawable.ic_nav, "Teraz nie prowadzę", "") : nawi(R.drawable.ic_x, "Zakończ prowadzenie", "", "Zakończ", "zakończ trasę", false);
            case "nawi.ile": return !g.nawi.prowadzi ? odp(R.drawable.ic_nav, "Teraz nie prowadzę", "") : odp(R.drawable.ic_flag, "Na miejscu o " + g.nawi.eta, "Zostało " + (g.nawi.czas.isEmpty() ? "" : g.nawi.czas + ", ") + g.nawi.zostalo);
            case "nawi.korki": return !g.nawi.prowadzi ? odp(R.drawable.ic_nav, "Najpierw ustaw cel", "") : nawi(R.drawable.ic_turn, "Omiń korki", "Poszukam szybszej drogi", "Szukaj", "omiń korki", false);
            case "nawi.platne": return nawi(R.drawable.ic_turn, "Omijaj płatne drogi", "", "Omijaj", "omiń płatne drogi", false);
            case "nawi.autostrady": return nawi(R.drawable.ic_turn, "Omijaj autostrady", "", "Omijaj", "bez autostrad", false);
            case "nawi.cicho": return nawi(R.drawable.ic_glos_nie, "Wycisz głos nawigacji", "", "Wycisz", "wycisz nawigację", false);
            case "nawi.mow": return nawi(R.drawable.ic_glos, "Włącz głos nawigacji", "", "Włącz", "włącz głos nawigacji", false);
            case "nawi.powtorz": {
                if (!g.nawi.prowadzi || g.nawi.tekst.isEmpty()) return odp(R.drawable.ic_nav, "Teraz nie prowadzę", "");
                String t = g.nawi.tekst; if (!Mowa.TEST) g.nawi.powiedz((g.nawi.dyst.isEmpty() ? "" : "Za " + g.nawi.dyst + " ") + t);
                return odp(R.drawable.ic_turn, t, g.nawi.dyst.isEmpty() ? "" : "Za " + g.nawi.dyst);
            }
            case "nawi.trasa": return !g.nawi.prowadzi ? odp(R.drawable.ic_nav, "Teraz nie prowadzę", "") : nawi(R.drawable.ic_maps, "Pokaż całą trasę", "Sama wróci do jazdy po kilku sekundach", "Pokaż", "pokaż całą trasę", true);
            case "nawi.zapamietaj": return !g.nawi.prowadzi ? odp(R.drawable.ic_nav, "Najpierw ustaw trasę", "Albo powiedz „zawsze jedź do Krakowa przez Rzeszów”") : nawi(R.drawable.ic_serce, "Zapamiętaj tę trasę", "Następnym razem poprowadzę tak samo", "Zapamiętaj", "zapamiętaj tę trasę", false);
            case "nawi.mapa": return czyn(R.drawable.ic_maps, "Pokaż mapę", "", "Pokaż", g::otworzNawigacje);
            case "droga.radar": return czyn(R.drawable.ic_warn, "Zgłoś fotoradar", "W tym miejscu", "Zgłoś", () -> Fotoradary.zglos(g, g.nawi.prowadzi ? g.limitNawi() : 0));
            case "droga.limit": { int l = g.nawi.prowadzi ? g.limitNawi() : 0; return l > 0 ? odp(R.drawable.ic_info, "Ograniczenie do " + l, "") : odp(R.drawable.ic_info, "Nie znam tu ograniczenia", g.nawi.prowadzi ? "" : "Pokazuję je w czasie prowadzenia"); }
            case "droga.predkosc": { float v = g.predkoscTeraz(); return v < 0 ? odp(R.drawable.ic_predkosc, "Czekam na GPS", "") : odp(R.drawable.ic_predkosc, Math.round(v) + " km/h", g.nawi.prowadzi && g.limitNawi() > 0 ? "Ograniczenie do " + g.limitNawi() : ""); }
            case "droga.gdzie": {
                if (Double.isNaN(g.lat)) return odp(R.drawable.ic_pin, "Czekam na GPS", "");
                String[] t = Adresy.tu(g, g.lat, g.lon); return t[0].isEmpty() && t[1].isEmpty() ? odp(R.drawable.ic_pin, "Nie wiem, jak nazywa się to miejsce", "", "Mapa", g::otworzNawigacje) : odp(R.drawable.ic_pin, t[0].isEmpty() ? t[1] : t[0], t[0].isEmpty() ? "" : t[1], "Mapa", g::otworzNawigacje);
            }
            case "droga.gdzieradar": {
                if (Double.isNaN(g.lat)) return odp(R.drawable.ic_warn, "Czekam na GPS", "");
                Zagrozenia.Punkt n = null; double nd = 1e9;
                for (Zagrozenia.Punkt x : Zagrozenia.wPoblizu(g.lat, g.lon, 25_000)) { if (x.typ == Zagrozenia.CZERWONE) continue; double d = Zagrozenia.odl(g.lat, g.lon, x.lat, x.lon); if (d < nd) { nd = d; n = x; } }
                return n == null ? odp(R.drawable.ic_warn, "W promieniu 25 km nie znam fotoradaru", "") : odp(R.drawable.ic_warn, "Najbliższy fotoradar: " + Punkty.metry(nd), "W linii prostej" + (n.limit > 0 ? ", ograniczenie do " + n.limit : ""));
            }
            case "jazda.start": return Kilometrowka.trwa(g) ? odp(R.drawable.ic_teczka, "Jazda służbowa już trwa", "")
                    : czyn(R.drawable.ic_teczka, "Zacznij jazdę służbową", "", "Zacznij", () -> { Kilometrowka.zacznij(g); Jazda.start(g); g.toast("Jazda służbowa – zapisuję trasę"); if (g.status != null) g.status.odswiez(); });
            case "jazda.koniec": return !Kilometrowka.trwa(g) ? odp(R.drawable.ic_teczka, "Jazda służbowa nie trwa", "") : czyn(R.drawable.ic_teczka, "Zakończ jazdę służbową", String.format(Glowna.PL, "%.1f km do tej pory", Kilometrowka.kmTeraz(g)), "Zakończ", () -> Okna.koniecJazdy(g));
            case "auto.parking": return odp(R.drawable.ic_car, "Miejsce parkowania wysyłam na WhatsAppa", "Gdy zgasisz auto. Włącza się w Ustawieniach, Kilometrówka", "Pokaż", () -> { g.sekcja = "kilometrowka"; g.pokaz("ustawienia"); });
            case "auto.tankowanie": {
                String[] lc = litryCena(tekst); return czyn(R.drawable.ic_paliwo, lc[0].isEmpty() ? "Zapisz tankowanie" : "Zapisz tankowanie: " + lc[0] + " l", "Resztę uzupełnisz na ekranie", "Zapisz", () -> g.tankuje(lc[0]));
            }
            case "auto.zasieg": { double z = Komputer.zasieg(g); return z < 0 ? odp(R.drawable.ic_paliwo, "Jeszcze nie wiem", "Policzę po dwóch tankowaniach do pełna", "Paliwo", () -> { KomputerEkran.karta = 1; g.pokaz("komputer"); }) : odp(R.drawable.ic_paliwo, "Przejedziesz ok. " + Math.round(z) + " km", String.format(Glowna.PL, "W baku ok. %.0f l", Komputer.wBaku(Komputer.tankowania(g), Komputer.przebieg(g)))); }
            case "auto.spalanie": { double s = Komputer.spalanie(Komputer.tankowania(g)); return s <= 0 ? odp(R.drawable.ic_paliwo, "Jeszcze nie wiem", "Policzę po dwóch tankowaniach do pełna") : odp(R.drawable.ic_paliwo, "Średnio " + Komputer.ulamek(s, 1) + " l na 100 km", "Z ostatnich tankowań"); }
            case "auto.przebieg": {
                String q = Polecenia.prosto(tekst); double km; String ile, co;
                if (q.contains("miesi") || q.contains("rok")) { boolean r = q.contains("rok"); km = Komputer.statystyki(g, r ? 1 : 0, System.currentTimeMillis()).suma; ile = Komputer.liczba(km) + " km"; co = r ? "W tym roku" : "W tym miesiącu"; }
                else if (q.matches(".*\\b(dzis|dzisiaj).*") || q.matches(".*(przejechal|zrobil|nakrecil).*")) { km = Komputer.etap(g, 1).km; ile = Komputer.ulamek(km, 1) + " km"; co = "Dzisiaj"; }
                else { km = Komputer.przebieg(g); if (km <= 0) return odp(R.drawable.ic_car, "Nie znam przebiegu", "Wpisz stan licznika w Komputerze", "Komputer", () -> g.pokaz("komputer")); ile = Komputer.liczba(km) + " km"; co = "Stan licznika"; }
                return odp(R.drawable.ic_car, ile, co, "Komputer", () -> { KomputerEkran.karta = 3; g.pokaz("komputer"); });
            }
            case "auto.wydatki": {
                String q = Polecenia.prosto(tekst); boolean r = q.contains("rok"), wsz = q.matches(".*(auto|samoch).*"); Komputer.Stat t = Komputer.statystyki(g, r ? 1 : 0, System.currentTimeMillis()); double zl = wsz ? t.wydatki() : t.paliwo;
                return odp(R.drawable.ic_paliwo, Komputer.zl(zl) + " zł", (wsz ? "Wszystko na samochód " : "Paliwo ") + (r ? "w tym roku" : "w tym miesiącu"), "Komputer", () -> { KomputerEkran.karta = 3; g.pokaz("komputer"); });
            }
            case "auto.serwis": return czyn(R.drawable.ic_klucz, "Pokaż terminy serwisu", "", "Pokaż", () -> { KomputerEkran.karta = 2; g.pokaz("komputer"); });
            case "pogoda": {
                Dane.Pogoda q = g.pogoda; Runnable r = () -> g.pokaz("pogoda"); long t = System.currentTimeMillis();
                if (q == null) return odp(R.drawable.ic_slonce, "Pogoda jeszcze się nie wczytała", "", "Pogoda", r);
                Dane.Dzien dt = dzienTygodnia(q, Polecenia.prosto(tekst)); if (dt != null) return odp(Prognoza.ikona(dt.kod, false, dt.max, !g.m.ciemny), wielka(new SimpleDateFormat("EEEE", Glowna.PL).format(new Date(dt.t))) + ", od " + Prognoza.st(dt.min) + " do " + Prognoza.st(dt.max), Prognoza.opis(dt.kod, false, dt.max) + (dt.szansa >= 0 ? ", szansa opadów " + dt.szansa + "%" : ""), "Pokaż", r);
                boolean jutro = Polecenia.prosto(tekst).contains("jutr");
                if (jutro && q.dni.size() > 1) { Dane.Dzien d = q.dni.get(1); return odp(Prognoza.ikona(d.kod, false, d.max, !g.m.ciemny), "Jutro od " + Prognoza.st(d.min) + " do " + Prognoza.st(d.max), Prognoza.opis(d.kod, false, d.max), "Pokaż", r); }
                return odp(Prognoza.ikona(q.kod, q.noc(t), q.temp, !g.m.ciemny), Prognoza.st(q.temp) + ", " + male(Prognoza.opis(q.kod, q.noc(t), q.temp)), Prognoza.zdanie(q, t), "Pokaż", r);
            }
            case "pogoda.slonce": {
                Dane.Pogoda q = g.pogoda; if (q == null || q.wschod <= 0) return odp(R.drawable.ic_slonce, "Pogoda jeszcze się nie wczytała", ""); SimpleDateFormat h = new SimpleDateFormat("H:mm", Glowna.PL); String t = Polecenia.prosto(tekst); boolean ws = t.matches(".*(wsch|wzejdz|jasno|swit).*"), jutro = t.contains("jutr") || ws && System.currentTimeMillis() > q.wschod;
                Dane.Dzien d = jutro && q.dni.size() > 1 && q.dni.get(1).wschod > 0 ? q.dni.get(1) : null; long a = d == null ? q.wschod : d.wschod, b = d == null ? q.zachod : d.zachod;
                return odp(ws ? R.drawable.ic_slonce : R.drawable.ic_ksiezyc, (ws ? "Wschód słońca o " : "Zachód słońca o ") + h.format(new Date(ws ? a : b)), (d != null ? "Jutro, " : "") + (ws ? "zachód o " + h.format(new Date(b)) : "wschód o " + h.format(new Date(a))));
            }
            case "godzina": { Date d = new Date(); return odp(R.drawable.ic_clock, new SimpleDateFormat("H:mm", Glowna.PL).format(d), wielka(new SimpleDateFormat("EEEE, d MMMM", Glowna.PL).format(d))); }
            case "ekran.jasniej": case "ekran.ciemniej": { boolean j = id.endsWith("jasniej"); return czyn(j ? R.drawable.ic_slonce : R.drawable.ic_ksiezyc, j ? "Jaśniejszy ekran" : "Ciemniejszy ekran", "", j ? "Jaśniej" : "Ciemniej", () -> SzybkieUstawienia.zmienJasnosc(g, j ? .2f : -.2f)); }
            case "ekran.ustaw": {
                String q = Polecenia.prosto(tekst); int n = q.matches(".*(maks|max|najjasn|pelna).*") ? 100 : q.matches(".*(minim|najciemn).*") ? 5 : q.contains("polow") ? 50 : Math.min(100, Nazwy.liczbaZ(tekst)); if (n < 5) return odp(R.drawable.ic_slonce, "Na ile ustawić jasność?", "Powiedz na przykład „jasność pięćdziesiąt procent”");
                final float v = n / 100f; return czyn(R.drawable.ic_slonce, "Jasność " + n + "%", "", "Ustaw", () -> SzybkieUstawienia.zmienJasnosc(g, v - SzybkieUstawienia.teraz(g)));
            }
            case "ekran.zgas": return czyn(R.drawable.ic_ekran, "Wygaś ekran", "Dotknij, żeby wrócić", "Wygaś", () -> { if (g.szybkie == null) g.szybkie = new SzybkieUstawienia(g); g.szybkie.wygas(); });
            case "ekran.noc": case "ekran.dzien": { String t = id.endsWith("noc") ? "ciemny" : "jasny"; return czyn(id.endsWith("noc") ? R.drawable.ic_ksiezyc : R.drawable.ic_slonce, wielka(t) + " wygląd", "", "Włącz", () -> { p.edit().putString("tryb", t).apply(); g.zbuduj(); }); }
            case "ekran.wyglad": return czyn(R.drawable.ic_palette, "Zmień wygląd", "", "Pokaż wyglądy", () -> { g.sekcja = "wyglad"; g.pokaz("ustawienia"); });
            case "otworz.start": return czyn(R.drawable.ic_home, "Wróć na Start", "", "Wróć", () -> g.pokaz("start"));
            case "otworz.telefon": return czyn(R.drawable.ic_phone, "Otwórz Telefon", "", "Otwórz", () -> g.pokaz("telefon"));
            case "otworz.ustawienia": return czyn(R.drawable.ic_gear, "Otwórz Ustawienia", "", "Otwórz", () -> g.pokaz("ustawienia"));
            case "otworz.aplikacje": return czyn(R.drawable.ic_apps, "Otwórz Aplikacje", "", "Otwórz", () -> g.pokaz("aplikacje"));
            case "otworz.komputer": return czyn(R.drawable.ic_predkosc, "Otwórz Komputer", "", "Otwórz", () -> g.pokaz("komputer"));
            case "otworz.spotify": return czyn(R.drawable.ic_spot, "Otwórz Spotify", "", "Otwórz", () -> g.uruchom(Odtwarzacz.P_SPOTIFY, "Spotify"));
            case "otworz.youtube": return czyn(R.drawable.ic_yt, "Otwórz YouTube", "", "Otwórz", () -> g.uruchom(Odtwarzacz.P_YT, "YouTube"));
            case "otworz.carplay": return czyn(R.drawable.ic_carplay, "Otwórz CarPlay", "", "Otwórz", g::carPlay);
            case "asystent.pomoc": return pomoc();
            default: return null;
        }
    }

    Czyn pomoc() {
        Czyn c = new Czyn(); c.niepewny = true; c.tytul = "Mów zwyczajnie, na przykład"; c.opis = "Nawigacja, radio, telefon, pogoda, Kalendarz, paliwo i ekran";
        c.wybor.add(new Wybor("Jedź na Lipową 12", "", R.drawable.ic_nav, null)); c.wybor.add(new Wybor("Włącz RMF FM", "", R.drawable.ic_radio, null));
        return c;
    }

    /** Krótka nazwa polecenia na przycisk „o co chodziło?”. */
    static int ikona(String id) {
        String k = id.split("\\.")[0];
        switch (k) { case "muzyka": return R.drawable.ic_music; case "glos": return R.drawable.ic_glos; case "radio": return R.drawable.ic_radio; case "dzwiek": return R.drawable.ic_eq; case "tel": return R.drawable.ic_phone; case "kalendarz": return R.drawable.ic_calendar;
            case "nawi": return R.drawable.ic_nav; case "droga": return R.drawable.ic_warn; case "jazda": return R.drawable.ic_teczka; case "auto": return R.drawable.ic_car; case "punkty": return R.drawable.ic_pin; case "pogoda": return R.drawable.ic_slonce; case "godzina": return R.drawable.ic_clock; case "ekran": return R.drawable.ic_ekran; default: return R.drawable.ic_apps; }
    }

    // ================================================================== radio
    /** „Włącz sto jeden i pięć”: stacja spod tej częstotliwości albo sama częstotliwość. */
    private Czyn fm(int f) {
        if (f < 8750 || f > 10800) return odp(R.drawable.ic_radio, "Nie znam tej częstotliwości", "Powiedz na przykład „dziewięćdziesiąt trzy i trzy”");
        Stacje.wczytaj(g); Stacje.Stacja s = Stacje.stacja(g, f, null); boolean zna = !s.id.startsWith("#");
        return czyn(R.drawable.ic_radio, zna ? "Włącz " + s.nazwa : "Ustaw " + Stacje.mhz(f) + " MHz", zna ? Stacje.mhz(f) + " MHz" : "", "Włącz", () -> { if (zna) RadioEkran.wybierz(g, s); else RadioEkran.naFm(g, f); });
    }

    private static final String[] DNI = { "niedziel", "poniedzial", "wtorek", "srod", "czwart", "piat", "sobot" };
    private static Dane.Dzien dzienTygodnia(Dane.Pogoda q, String t) {
        int cel = t.contains("pojutrze") ? -2 : t.contains("weekend") ? 6 : -1; for (int i = 0; i < 7; i++) if (t.contains(DNI[i])) cel = i; if (cel == -1) return null;
        if (cel == -2) return q.dni.size() > 2 ? q.dni.get(2) : null;
        for (Dane.Dzien d : q.dni) { Calendar k = Calendar.getInstance(); k.setTimeInMillis(d.t); if (k.get(Calendar.DAY_OF_WEEK) - 1 == cel) return d; } return null;
    }

    private Czyn radio(String s) {
        switch (s) {
            case "wylacz": return czyn(R.drawable.ic_pause, "Wyłącz radio", "", "Wyłącz", () -> { if (RadioInternet.aktywne()) RadioInternet.pauza(); else g.odt.pauza(); });
            case "wlacz": return czyn(R.drawable.ic_radio, "Włącz radio", "", "Włącz", g::otworzRadio);
            case "nastepna": case "poprzednia": { int o = s.startsWith("n") ? 1 : -1; return czyn(R.drawable.ic_radio, o > 0 ? "Następna stacja" : "Poprzednia stacja", "Z ulubionych", "Zmień", () -> { if (!RadioEkran.skok(g, o)) g.pokaz("radio"); }); }
            case "ulubiona": {
                Stacje.Stacja t = RadioEkran.teraz(); if (t == null) return odp(R.drawable.ic_serce, "Radio teraz nie gra", "");
                if (Stacje.ulubiona(g, t.id)) return odp(R.drawable.ic_serce_pelne, t.nazwa + " już jest w ulubionych", "");
                return czyn(R.drawable.ic_serce, "Dodaj " + t.nazwa + " do ulubionych", "", "Dodaj", () -> g.toast(Stacje.dodaj(g, t, -1) ? t.nazwa + " w ulubionych" : "Ulubione są pełne, usuń którąś stację"));
            }
            default:
                Stacje.wczytaj(g); Stacje.Stacja k = Stacje.katalog(s); if (k == null) return null;
                int f = Stacje.czestotliwosc(g, s); Stacje.Stacja n = Stacje.kopia(k, f, 0);
                if (f == 0 && StatusIkony.internet(g) == 0) return odp(R.drawable.ic_radio, k.nazwa + " tu nie nadaje", "Bez internetu nie da się jej włączyć");
                return czyn(R.drawable.ic_radio, "Włącz " + k.nazwa, f > 0 ? Stacje.mhz(f) + " MHz" : "Tu nie nadaje na FM, zagra przez internet", "Włącz", () -> RadioEkran.wybierz(g, n));
        }
    }

    // ================================================================== nawigacja
    private Czyn nawi(int ik, String t, String o, String p, String zdanie, boolean pokaz) {
        if (!g.nawiWlasna()) return czyn(ik, "Otwórz nawigację", "Tę rzecz ustawisz w wybranej aplikacji", "Otwórz", g::otworzNawigacje);
        Czyn c = czyn(ik, t, o, p, null); c.przezNawigacje = true; c.zapytaj = zdanie; c.co = pokaz ? g::otworzNawigacje : null; return c;
    }

    private void jedz(String dokad) { g.otworzNawigacje(); if (g.nawiWlasna()) g.nawi.polecenie("jedź do " + dokad, w -> { if (w != null && !w.isEmpty()) Asystent.odpowiedz(g, w); }); }

    private Czyn cel(String dokad, String tytul, String opis) {
        if (g.nawiWlasna()) return nawi(R.drawable.ic_nav, tytul, opis, "Prowadź", "jedź do " + dokad, true);
        return czyn(R.drawable.ic_nav, tytul, opis, "Otwórz nawigację", g::otworzNawigacje);
    }

    /** Najbliższe miejsca. „Najbliższa stacja” i nazwa sklepu = od razu najbliższe, sama kategoria = trzy do wyboru. */
    private Czyn punkty(String kat, String tekst) {
        Slowa.Wynik s = Slowa.rozumiej(tekst); Slowa.wczytaj(g, false); if (s == null) s = Slowa.rozumiej(tekst);
        Slowa.Kat k = Slowa.kategoria(g, kat); String nazwa = k == null ? "miejsce" : k.jeden, marka = "";
        Punkty.Filtr f = new Punkty.Filtr();
        if (s != null && "punkty".equals(s.typ)) { if (kat.equals(s.id)) { marka = s.marka; f.marka = marka; } f.calodobowe = s.calodobowe; f.lpg = s.lpg; f.darmowy = s.darmowy; }
        final String fk = kat; Runnable lista = () -> { Motyw.prefs(g).edit().putString("pkt_kat", fk).apply(); g.pokaz("poblize"); };
        if (Double.isNaN(g.lat)) return odp(R.drawable.ic_pin, "Czekam na GPS", "Bez pozycji nie znajdę miejsc w okolicy");
        Punkty.Zbior z = Punkty.zbior(g, kat);
        if (z == null) return odp(R.drawable.ic_pin, "Miejsca nie są jeszcze w radiu", "Pobierz je raz, potem działają bez internetu", "Pobierz", lista);
        List<Punkty.Punkt> l = Punkty.najblizsze(z, g.lat, g.lon, 40_000, 40, f);
        if (l.isEmpty()) return odp(R.drawable.ic_pin, "W promieniu 40 km nic takiego nie ma", marka.isEmpty() ? nazwa : marka);
        boolean naj = Polecenia.prosto(tekst).contains("najbliz"), postoj = g.nawi.prowadzi && g.nawiWlasna();
        if (naj || !marka.isEmpty() || l.size() == 1) {
            Punkty.Punkt p = l.get(0); int ile = 0; for (Punkty.Punkt x : l) if (x.m <= 15_000) ile++;
            String n = nazwaP(p, nazwa), do_ = marka.isEmpty() ? n : marka;
            return czyn(R.drawable.ic_nav, "Prowadź: " + do_, (p.adres.isEmpty() ? "" : p.adres + ", ") + Punkty.metry(p.m) + " stąd" + (ile > 1 ? ". Najbliższe z " + ile : ""), postoj ? "Zajedź" : "Prowadź", () -> g.prowadzDoPunktu(p.lat, p.lon, n, p.adres.isEmpty() ? fk : p.adres));
        }
        Czyn c = new Czyn(); c.ikona = R.drawable.ic_pin; c.tytul = k == null ? "Którędy?" : k.tytul; c.opis = "Stuknij albo powiedz „pierwsza”, „druga”, „trzecia”.";
        for (int i = 0; i < Math.min(3, l.size()); i++) { Punkty.Punkt p = l.get(i); String n = nazwaP(p, nazwa); c.wybor.add(new Wybor(n, Punkty.metry(p.m) + (p.adres.isEmpty() ? "" : ", " + p.adres.split(",")[0]), 0, () -> g.prowadzDoPunktu(p.lat, p.lon, n, p.adres.isEmpty() ? fk : p.adres))); }
        return c;
    }
    private static String nazwaP(Punkty.Punkt p, String jeden) { return p.nazwa.isEmpty() ? wielka(jeden) : p.nazwa; }

    // ================================================================== nazwy (drugie słuchanie)
    Czyn osoba(Nazwy.Razem r) {
        List<Telefon.Kontakt> os = Adresy.osoby;
        if (r.l.isEmpty()) return null;
        if (r.pewne) return dzwon(os.get(r.l.get(0).nr));
        Czyn c = new Czyn(); c.ikona = R.drawable.ic_phone; c.tytul = "Do kogo zadzwonić?"; c.opis = "Stuknij albo powiedz „pierwsza”, „druga”, „trzecia”.";
        for (Nazwy.Trafienie t : r.l) { if (c.wybor.size() == 3) break; Telefon.Kontakt k = os.get(t.nr); Czyn d = dzwon(k); c.wybor.add(new Wybor(k.nazwa, d.opis, 0, d.co)); }
        return c;
    }
    private Czyn dzwon(Telefon.Kontakt k) {
        Telefon.Numer n = k.numery.get(0); for (Telefon.Numer x : k.numery) if (x.typ.toLowerCase(Locale.ROOT).startsWith("kom")) { n = x; break; }
        final String nr = n.numer; return czyn(R.drawable.ic_phone, "Zadzwoń: " + k.nazwa, Telefon.ladny(nr) + (n.typ.isEmpty() ? "" : ", " + n.typ), "Zadzwoń", () -> g.zadzwon(nr, k.nazwa));
    }

    /** „Jedź na Lipową 12” / „do Krakowa” / „do biedronki”. pierwszy = co wyszło z samych poleceń, na wypadek gdyby nazwy nic nie dały. */
    Czyn miejsce(Nazwy.Razem r, Polecenia.Wynik pierwszy, boolean pewnyPierwszy) {
        List<String> n = Adresy.nazwy; List<Integer> ro = Adresy.rodzaje;
        boolean cel = pierwszy.id != null && !pierwszy.id.equals("nawi.do") && (pierwszy.id.startsWith("nawi.") || pierwszy.id.startsWith("punkty."));
        if (r.l.isEmpty()) return pewnyPierwszy && cel ? dla(pierwszy.id, pierwszy.tekst) : null;
        // „do żabki” słyszane jako „Żarki”: sklep usłyszany w poleceniach i małe, dalekie miasto to dwie możliwości, nie jedna
        if (r.pewne && pewnyPierwszy && pierwszy.id != null && pierwszy.id.startsWith("punkty.") && ro.get(r.l.get(0).nr) == Nazwy.MIASTA) {
            Czyn p = dla(pierwszy.id, pierwszy.tekst), m = doMiejsca(n.get(r.l.get(0).nr), Nazwy.MIASTA, 0); if (p == null) return m; if (m == null) return p;
            Czyn c = new Czyn(); c.ikona = R.drawable.ic_nav; c.tytul = "Dokąd prowadzić?"; c.opis = "Stuknij albo powiedz „pierwsza” lub „druga”.";
            c.wybor.add(new Wybor(p.tytul.replaceFirst("^Prowadź:? ", ""), p.wybor.isEmpty() ? p.opis : "Pokażę najbliższe", 0, () -> { if (p.wybor.isEmpty() && !p.odpowiedz) Asystent.wykonaj(g, p); else Asystent.pokazCzyn(g, p); })); c.wybor.add(new Wybor(n.get(r.l.get(0).nr), "Miasto", 0, () -> Asystent.wykonaj(g, m))); return c;
        }
        if (r.pewne) return doMiejsca(n.get(r.l.get(0).nr), ro.get(r.l.get(0).nr), r.numer);
        Czyn c = new Czyn(); c.ikona = R.drawable.ic_nav; c.tytul = "Dokąd prowadzić?"; c.opis = "Stuknij albo powiedz „pierwsza”, „druga”, „trzecia”.";
        java.util.Set<String> byly = new java.util.HashSet<>();
        for (Nazwy.Trafienie t : r.l) {
            if (c.wybor.size() == 3) break;
            Czyn d = doMiejsca(n.get(t.nr), ro.get(t.nr), r.numer); if (d == null || !byly.add(d.tytul)) continue;
            if (d.wybor.isEmpty()) c.wybor.add(new Wybor(d.tytul.replaceFirst("^Prowadź:? ", ""), ro.get(t.nr) == Nazwy.MIASTA ? "Miasto" : ro.get(t.nr) == Nazwy.ULICE ? "Ulica w okolicy" : d.opis, 0, () -> Asystent.wykonaj(g, d)));
            else c.wybor.add(new Wybor(d.tytul, "Pokażę najbliższe", 0, () -> Asystent.pokazCzyn(g, d)));
        }
        return c.wybor.isEmpty() ? null : c;
    }
    private Czyn doMiejsca(String nazwa, int rodzaj, int numer) {
        if (rodzaj == Nazwy.GOTOWE) try { Polecenia.Wynik w = Sluch.polecenia(g).rozumiej("jedź do " + nazwa); return dla(w.id, "jedź do " + nazwa); } catch (Throwable t) { return null; }
        String d = nazwa + (rodzaj == Nazwy.ULICE && numer > 0 ? " " + numer : "");
        return cel(d, "Prowadź: " + d, rodzaj == Nazwy.ULICE ? numer > 0 ? "Najbliższa ulica o tej nazwie" : "Bez numeru domu" : "");
    }

    /** „Do Krakowa przez Rzeszów”, „trasą S19”, „omiń Radom”, „zawsze jeźdź przez Rzeszów”. */
    Czyn trasa(Trasa.Wybrana t) {
        List<String> n = Adresy.nazwy; List<double[]> gd = Adresy.gdzie; List<Integer> ro = Adresy.rodzaje; Trasa z = t.z;
        if (!g.nawiWlasna()) return czyn(R.drawable.ic_nav, "Otwórz nawigację", "Taką trasę ułoży tylko Moja nawigacja", "Otwórz", g::otworzNawigacje);
        if (t.cel >= 0 && ro.get(t.cel) == Nazwy.GOTOWE) return null;
        try {
            org.json.JSONObject j = new org.json.JSONObject(), om = new org.json.JSONObject(); List<String> pn = new ArrayList<>(), on = new ArrayList<>(); org.json.JSONArray pj = new org.json.JSONArray(), oj = new org.json.JSONArray();
            for (int i : t.przez) { pn.add(n.get(i)); pj.put(new org.json.JSONObject().put("nazwa", n.get(i)).put("lat", gd.get(i)[0]).put("lng", gd.get(i)[1])); }
            for (int i : t.omin) { on.add(n.get(i)); oj.put(new org.json.JSONObject().put("nazwa", n.get(i)).put("lat", gd.get(i)[0]).put("lng", gd.get(i)[1])); }
            String cel = t.cel < 0 ? z.dom ? "do domu" : z.praca ? "do pracy" : "" : n.get(t.cel) + (t.celTekst.isEmpty() ? "" : " " + t.celTekst);
            if (t.cel >= 0) { double[] q = gd.get(t.cel); j.put("cel", q == null ? cel : new org.json.JSONObject().put("main", n.get(t.cel)).put("sub", "").put("lat", q[0]).put("lng", q[1])); }
            om.put("miasta", oj).put("drogi", new org.json.JSONArray(z.ominDrogi)); if (z.platne) om.put("platne", true); if (z.autostrady) om.put("autostrady", true);
            j.put("przez", pj).put("drogi", new org.json.JSONArray(z.drogi)).put("omin", om).put("dom", z.dom).put("praca", z.praca).put("zapamietaj", z.zapamietaj).put("zapomnij", z.zapomnij).put("jedz", z.jedz); if (!z.pref.isEmpty()) j.put("pref", z.pref);
            List<String> oms = new ArrayList<>(on); oms.addAll(z.ominDrogi); if (z.platne) oms.add("płatne drogi"); if (z.autostrady) oms.add("autostrady");
            String jak = Trasa.opis(pn, z.drogi, oms); if (jak.isEmpty()) jak = z.pref.equals("fast") ? "najszybszą trasą" : z.pref.equals("short") ? "najkrótszą trasą" : z.ulubiona ? "tak jak zwykle" : "";
            boolean bezCelu = cel.isEmpty();
            if (bezCelu && !g.nawi.prowadzi && !z.zapomnij) return odp(R.drawable.ic_nav, "Dokąd jedziemy?", "Powiedz na przykład „do Krakowa przez Rzeszów”");
            String tyt = z.zapomnij ? "Zapomnij trasę" + (bezCelu ? "" : ": " + cel) : z.zapamietaj ? "Zapamiętaj trasę" + (bezCelu ? "" : ": " + cel) : bezCelu ? wielka(jak) : z.dom || z.praca ? "Prowadź " + cel : "Prowadź: " + cel;
            Czyn c = czyn(z.zapamietaj ? R.drawable.ic_serce : R.drawable.ic_nav, tyt, bezCelu && !z.zapamietaj ? "" : wielka(jak), z.zapomnij ? "Zapomnij" : z.zapamietaj ? "Zapamiętaj" : bezCelu ? "Zmień trasę" : "Prowadź", z.zapamietaj || z.zapomnij ? null : g::otworzNawigacje);
            c.przezNawigacje = true; c.trasa = j.toString(); c.zapytaj = (z.zapamietaj ? "zawsze " : "") + (bezCelu ? "jedź" : z.dom || z.praca ? "jedź " + cel : "jedź do " + cel) + (jak.isEmpty() ? "" : " " + jak); return c;
        } catch (Exception e) { return null; }
    }

    // ================================================================== drobiazgi
    /** „zatankowałem pięćdziesiąt dwa litry” → „52”. */
    static String[] litryCena(String t) { int n = Nazwy.liczbaZ(t); return new String[] { n > 0 && n <= 120 ? String.valueOf(n) : "" }; }
    static String wielka(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
    static String male(String s) { return s.isEmpty() ? s : Character.toLowerCase(s.charAt(0)) + s.substring(1); }
}
