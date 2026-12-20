"""Testy serwera X5: podział na trasy, kilometrówka, parkowanie, parowanie i HTTP. Uruchom: python3 -m unittest -v (w folderze serwer)."""
import json
import os
import tempfile
import threading
import time
import unittest
import urllib.request

os.environ["X5_DANE"] = tempfile.mkdtemp()
os.environ["X5_PORT"] = "0"
import x5serwer as X  # noqa: E402

X.adres = lambda lat, lon: "Adres %.3f,%.3f" % (lat, lon)
WYSLANE = []
X.goniec = lambda t: WYSLANE.append(t) or True
X.github_wyslij = lambda opis: None

T0 = 1766220000000  # 20.12.2025 ok. 9:40 czasu polskiego


def jazda(t0, lat0, lon0, minut, km_na_min=0.8, km0=0.0, krok_s=15):
    """Punkty jazdy na wschód: co krok_s sekund, prędkość km_na_min*60 km/h."""
    pkt, km = [], km0
    for i in range(int(minut * 60 / krok_s) + 1):
        pkt.append({"t": t0 + i * krok_s * 1000, "lat": lat0, "lon": lon0 + km / 70.0, "v": km_na_min * 60, "kurs": 90, "km": km})
        km += km_na_min * krok_s / 60
    return pkt


def postoj(t0, lat, lon, km, minut, krok_s=120):
    return [{"t": t0 + i * krok_s * 1000, "lat": lat, "lon": lon, "v": 0, "kurs": 0, "km": km} for i in range(int(minut * 60 / krok_s) + 1)]


class Testy(unittest.TestCase):
    def setUp(self):
        b = X.baza()
        for t in ("punkty", "trasy", "edycje", "agenda", "ustawienia"):
            b.execute("DELETE FROM " + t)
        WYSLANE.clear()

    def test_dwie_trasy_z_postojem(self):
        a = jazda(T0, 51.24, 22.55, 20)                       # 20 min ~16 km
        k = a[-1]
        p = postoj(k["t"] + 15000, k["lat"], k["lon"], k["km"], 30)
        b = jazda(p[-1]["t"] + 15000, k["lat"], k["lon"], 10, km0=k["km"])
        X.przyjmij_punkty(a + p + b)
        n = X.przelicz(teraz_ms=b[-1]["t"] + 10 * 60000, adresy=False)
        self.assertEqual(n, 2)
        tr = [dict(r) for r in X.baza().execute("SELECT * FROM trasy ORDER BY start_t")]
        self.assertAlmostEqual(tr[0]["km"], 16.0, delta=0.3)
        self.assertAlmostEqual(tr[1]["km"], 8.0, delta=0.3)

    def test_swiatla_nie_przerywaja(self):
        a = jazda(T0, 51.24, 22.55, 5)
        k = a[-1]
        st = postoj(k["t"] + 15000, k["lat"], k["lon"], k["km"], 1.5, krok_s=30)   # 90 s na światłach
        b = jazda(st[-1]["t"] + 15000, k["lat"], k["lon"], 5, km0=k["km"])
        X.przyjmij_punkty(a + st + b)
        self.assertEqual(X.przelicz(teraz_ms=b[-1]["t"] + 600000, adresy=False), 1)

    def test_trasa_w_toku_niezamknieta(self):
        a = jazda(T0, 51.24, 22.55, 5)
        X.przyjmij_punkty(a)
        self.assertEqual(X.przelicz(teraz_ms=a[-1]["t"] + 30000, adresy=False), 0)
        self.assertEqual(X.przelicz(teraz_ms=a[-1]["t"] + 200000, adresy=False), 1)

    def test_manewr_na_parkingu_pominiety(self):
        a = jazda(T0, 51.24, 22.55, 0.25, km_na_min=0.3)   # 75 m
        X.przyjmij_punkty(a)
        self.assertEqual(X.przelicz(teraz_ms=a[-1]["t"] + 600000, adresy=False), 0)

    def test_edycja_przezywa_przeliczenie_i_cel_z_kalendarza(self):
        a = jazda(T0, 51.24, 22.55, 20)
        k = a[-1]
        p = postoj(k["t"] + 15000, k["lat"], k["lon"], k["km"], 10)
        X.przyjmij_punkty(a + p)
        przyjazd = X.lokalny(k["t"])
        g = (przyjazd.hour * 60 + przyjazd.minute + 20)
        X.baza().execute("INSERT INTO agenda(d,json) VALUES(?,?)", (przyjazd.strftime("%Y-%m-%d"),
                         json.dumps([{"t": "Oglądanie mieszkania", "l": "Józefa 12", "s": "%d:%02d" % (g // 60, g % 60)}])))
        X.przelicz(teraz_ms=p[-1]["t"] + 600000, adresy=False)
        d = X.lokalny(T0)
        tr = X.trasy_miesiaca(d.year, d.month)
        self.assertEqual(tr[0]["cel"], "Oglądanie mieszkania – Józefa 12")
        self.assertEqual(tr[0]["typ"], "s")
        X.baza().execute("INSERT INTO edycje(start_min,cel,typ) VALUES(?,?,?)", (tr[0]["start_t"] // 60000, "Spotkanie z klientem", "s"))
        X.przyjmij_punkty(jazda(T0 - 3600000, 51.2, 22.5, 1))   # spóźnione punkty sprzed godziny → przeliczenie
        X.przelicz(T0 - 3600000, teraz_ms=p[-1]["t"] + 600000, adresy=False)
        tr = X.trasy_miesiaca(d.year, d.month)
        self.assertEqual([t["cel"] for t in tr][-1], "Spotkanie z klientem")

    def test_parkowanie_raz_i_nie_przy_zaniku_internetu(self):
        a = jazda(T0, 51.24, 22.55, 10)
        k = a[-1]
        stop = {"t": k["t"] + 15000, "lat": k["lat"], "lon": k["lon"], "v": 0, "kurs": 0, "km": k["km"]}
        X.przyjmij_punkty(a + [stop])
        teraz = stop["t"] + 4 * 60000
        X.przelicz(teraz_ms=teraz, adresy=False)
        self.assertIsNotNone(X.sprawdz_parking(teraz))
        self.assertIsNone(X.sprawdz_parking(teraz + 60000))   # drugi raz już nie
        self.assertIn("maps.apple.com", WYSLANE[-1])
        # jazda bez internetu: ostatni punkt w ruchu → bez powiadomienia
        b = jazda(teraz + 60000, k["lat"], k["lon"], 5, km0=k["km"])
        X.przyjmij_punkty(b)
        t2 = b[-1]["t"] + 5 * 60000
        X.przelicz(teraz_ms=t2, adresy=False)
        self.assertIsNone(X.sprawdz_parking(t2))

    def test_druk_i_csv(self):
        a = jazda(T0, 51.24, 22.55, 20)
        k = a[-1]
        X.przyjmij_punkty(a + postoj(k["t"] + 15000, k["lat"], k["lon"], k["km"], 10))
        X.przelicz(teraz_ms=T0 + 3600000, adresy=False)
        X.ustaw("rejestracja", "LU 12345")
        X.ustaw("licznik_km", "250000"); X.ustaw("licznik_t", T0 - 86400000)
        d = X.lokalny(T0)
        h = X.druk(d.year, d.month)
        self.assertIn("LU 12345", h)
        self.assertIn("Ewidencja przebiegu pojazdu", h)
        self.assertIn("250016 km", h)   # licznik na koniec okresu
        c = X.csv_miesiaca(d.year, d.month)
        self.assertIn("16,0", c)

    def test_zgloszenia_fotoradarow(self):
        X.baza().execute("DELETE FROM zgloszenia")
        n = X.przyjmij_zgloszenia([
            {"id": "x5:1", "lat": 51.24, "lng": 22.55, "dir": 95, "limit": 50, "t": T0},
            {"id": "x5:1", "lat": 51.24, "lng": 22.55, "t": T0},           # powtórka – bez dubla
            {"id": "x5:2", "lat": 40.0, "lng": 22.55, "t": T0},            # poza Polską
            {"id": "x5:3", "lat": 50.06, "lng": 19.94, "limit": 500, "t": T0 + 1}])
        self.assertEqual(n, 3)
        j = X.zgloszenia_json()
        self.assertEqual([c["id"] for c in j["cameras"]], ["x5:1", "x5:3"])
        self.assertEqual((j["cameras"][0]["limit"], j["cameras"][0]["dir"]), (50, 95))
        self.assertIsNone(j["cameras"][1]["limit"])
        self.assertTrue(any("Zgłoszony fotoradar (limit 50)" in w for w in WYSLANE))

    def test_http_parowanie_punkty_raport_strona(self):
        s = X.ThreadingHTTPServer(("127.0.0.1", 0), X.Obsluga)
        threading.Thread(target=s.serve_forever, daemon=True).start()
        u = "http://127.0.0.1:%d/x5-api" % s.server_address[1]

        def req(sc, dane=None, klucz=None, typ="application/json"):
            r = urllib.request.Request(u + sc, data=dane, headers={"Content-Type": typ})
            if klucz:
                r.add_header("Authorization", "Bearer " + klucz)
            try:
                with urllib.request.urlopen(r, timeout=10) as o:
                    return o.status, o.read()
            except urllib.error.HTTPError as e:
                return e.code, e.read()

        kod, _ = req("/punkty", b"{}")
        self.assertEqual(kod, 401)
        kod_par = X.nowy_kod()
        kod, odp = req("/paruj", json.dumps({"kod": "000000" if kod_par != "000000" else "111111"}).encode())
        self.assertEqual(kod, 403)
        kod, odp = req("/paruj", json.dumps({"kod": kod_par, "urzadzenie": "radio"}).encode())
        self.assertEqual(kod, 200)
        klucz = json.loads(odp)["klucz"]
        kod, odp = req("/punkty", json.dumps({"punkty": jazda(T0, 51.24, 22.55, 2), "agenda": [{"d": "2025-12-20", "items": [{"t": "A"}]}]}).encode(), klucz)
        self.assertEqual(json.loads(odp)["przyjete"], 9)
        kod, odp = req("/raport", "X5 SYSTEM 1.10 – RAPORT\nzawartość".encode(), klucz, "text/plain")
        self.assertEqual(kod, 200)
        self.assertTrue(os.path.exists(os.path.join(X.DANE, "raporty", json.loads(odp)["kod"] + ".txt")))
        kod, odp = req("/zgloszenia", json.dumps({"zgloszenia": [{"id": "x5:9", "lat": 51.2, "lng": 22.5, "t": T0}]}).encode(), klucz)
        self.assertEqual((kod, json.loads(odp)["przyjete"]), (200, 1))
        self.assertEqual(req("/zgloszenia", b"{}")[0], 401)   # bez klucza nie
        kod, odp = req("/zgloszenia.json")                    # czytać może każdy (nawigacja)
        self.assertEqual(kod, 200)
        self.assertIn("x5:9", [c["id"] for c in json.loads(odp)["cameras"]])
        kod, odp = req("/plik?nazwa=../../etc/passwd&koniec=1", b"abc", klucz, "application/octet-stream")
        self.assertEqual(kod, 200)
        self.assertFalse(os.path.exists("/etc/passwd_x5"))
        t = X.token_www()
        kod, odp = req("/p/" + t + "/")
        self.assertEqual(kod, 200)
        self.assertIn(b"Kilometr", odp)
        kod, _ = req("/p/zlytoken/")
        self.assertIn(kod, (401, 404))
        kod, odp = req("/p/" + t + "/api/trasy?m=2025-12")
        self.assertEqual(kod, 200)
        kod, odp = req("/p/" + t + "/api/ustawienia", json.dumps({"rejestracja": "LU 1", "licznik_km": "250 000"}).encode())
        self.assertEqual(X.ust("licznik_km"), "250000")
        s.shutdown()

if __name__ == "__main__":
    unittest.main()
