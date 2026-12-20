#!/usr/bin/env python3
"""
Serwer X5 – część X5 System na Twoim serwerze (tylko biblioteka standardowa Pythona, baza SQLite).

Radio (po sparowaniu kodem) wysyła tu:
  * punkty z jazdy (co kilkanaście sekund, z licznikiem km z GPS) → trasy, kilometrówka, „gdzie zaparkowałem” (Goniec),
  * raporty diagnostyki i pliki zwiadu (kopie do prywatnego repozytorium GitHub, gdy ustawione),
  * plan z Kalendarza (cel trasy w kilometrówce).
Strona kilometrówki: /p/<tajny-token>/ (link pokazuje `x5 link` i wysyła Goniec).

Uruchamiany jako usługa systemd `x5` (użytkownik x5). Konfiguracja: /etc/x5.env (X5_PORT, X5_DANE, X5_GONIEC, X5_GONIEC_KLUCZ, X5_GITHUB).
"""
import datetime as dt
import gzip
import hashlib
import hmac
import html
import json
import math
import os
import re
import secrets
import sqlite3
import subprocess
import sys
import threading
import time
import traceback
import urllib.error
import urllib.parse
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

WERSJA = "1.0"
DANE = os.environ.get("X5_DANE", "/var/lib/x5")
PORT = int(os.environ.get("X5_PORT", "18960"))
PREFIKS = "/x5-api"
GONIEC = os.environ.get("X5_GONIEC", "")          # np. http://127.0.0.1:18930
GONIEC_KLUCZ = os.environ.get("X5_GONIEC_KLUCZ", "")
GITHUB = os.environ.get("X5_GITHUB", "")          # np. git@github.com:lewym90/x5-raporty.git
ADRES_PUBLICZNY = os.environ.get("X5_ADRES", "https://188-68-247-201.sslip.io/x5-api")
STREFA = os.environ.get("X5_STREFA", "Europe/Warsaw")

POSTOJ_S = 180          # tyle stania (albo ciszy z radia) kończy trasę
MIN_KM = 0.2            # krótsze „trasy” to manewry na parkingu
PARKING_SWIEZY_S = 1800 # o starszych postojach nie powiadamiamy (radio było bez internetu)
MAX_RAPORT = 8 << 20
MAX_PLIK = 80 << 20

_blokada = threading.RLock()
_lokalny = threading.local()


def log(*a):
    print(time.strftime("%Y-%m-%d %H:%M:%S"), *a, flush=True)


# ============================================================== czas lokalny (bez zależności: zoneinfo jest w 3.9+)
try:
    from zoneinfo import ZoneInfo
    _TZ = ZoneInfo(STREFA)
except Exception:  # pragma: no cover
    _TZ = None


def lokalny(ms):
    d = dt.datetime.fromtimestamp(ms / 1000, dt.timezone.utc)
    return d.astimezone(_TZ) if _TZ else d.astimezone()


def poczatek_dnia(ms):
    d = lokalny(ms)
    return int(d.replace(hour=0, minute=0, second=0, microsecond=0).timestamp() * 1000)


# ============================================================== baza
def baza():
    b = getattr(_lokalny, "b", None)
    if b is None:
        os.makedirs(DANE, exist_ok=True)
        b = sqlite3.connect(os.path.join(DANE, "x5.db"), timeout=30, isolation_level=None, check_same_thread=False)
        b.row_factory = sqlite3.Row
        b.execute("PRAGMA journal_mode=WAL")
        b.executescript("""
        CREATE TABLE IF NOT EXISTS urzadzenia (hasz TEXT PRIMARY KEY, nazwa TEXT, utworzono INTEGER);
        CREATE TABLE IF NOT EXISTS punkty (t INTEGER PRIMARY KEY, lat REAL, lon REAL, v REAL, kurs REAL, km REAL, dok REAL);
        CREATE TABLE IF NOT EXISTS trasy (id INTEGER PRIMARY KEY AUTOINCREMENT, start_t INTEGER, koniec_t INTEGER,
            start_lat REAL, start_lon REAL, koniec_lat REAL, koniec_lon REAL, km REAL, skad TEXT, dokad TEXT, cel_auto TEXT);
        CREATE INDEX IF NOT EXISTS trasy_start ON trasy(start_t);
        CREATE TABLE IF NOT EXISTS edycje (start_min INTEGER PRIMARY KEY, cel TEXT, typ TEXT, kierowca TEXT, uwagi TEXT, czas INTEGER);
        CREATE TABLE IF NOT EXISTS ustawienia (k TEXT PRIMARY KEY, v TEXT);
        CREATE TABLE IF NOT EXISTS adresy (klucz TEXT PRIMARY KEY, adres TEXT);
        CREATE TABLE IF NOT EXISTS agenda (d TEXT PRIMARY KEY, json TEXT);
        CREATE TABLE IF NOT EXISTS zgloszenia (id TEXT PRIMARY KEY, lat REAL, lng REAL, dir INTEGER, lim INTEGER, t INTEGER, usuniete INTEGER DEFAULT 0);
        """)
        _lokalny.b = b
    return b


def ust(k, domyslne=""):
    r = baza().execute("SELECT v FROM ustawienia WHERE k=?", (k,)).fetchone()
    return r["v"] if r else domyslne


def ustaw(k, v):
    baza().execute("INSERT INTO ustawienia(k,v) VALUES(?,?) ON CONFLICT(k) DO UPDATE SET v=excluded.v", (k, str(v)))


def hasz(s):
    return hashlib.sha256(s.encode()).hexdigest()


def token_www():
    t = ust("www")
    if not t:
        t = secrets.token_urlsafe(18)
        ustaw("www", t)
    return t


def link_www():
    return ADRES_PUBLICZNY.rstrip("/") + "/p/" + token_www() + "/"


# ============================================================== parowanie radia
def nowy_kod():
    kod = "%06d" % secrets.randbelow(1000000)
    with open(os.path.join(DANE, "paruj.json"), "w") as f:
        json.dump({"kod": kod, "do": int(time.time()) + 1800}, f)
    os.chmod(os.path.join(DANE, "paruj.json"), 0o600)
    return kod


def paruj(kod, nazwa):
    p = os.path.join(DANE, "paruj.json")
    try:
        with open(p) as f:
            z = json.load(f)
    except Exception:
        return None
    if z.get("do", 0) < time.time() or not hmac.compare_digest(str(z.get("kod", "")), str(kod).strip()):
        return None
    os.remove(p)
    klucz = secrets.token_urlsafe(32)
    baza().execute("INSERT INTO urzadzenia(hasz,nazwa,utworzono) VALUES(?,?,?)", (hasz(klucz), str(nazwa)[:60], int(time.time())))
    return klucz


def zaufany(naglowek):
    if not naglowek or not naglowek.startswith("Bearer "):
        return False
    h = hasz(naglowek[7:].strip())
    return baza().execute("SELECT 1 FROM urzadzenia WHERE hasz=?", (h,)).fetchone() is not None


# ============================================================== Goniec (WhatsApp)
def goniec(tekst):
    if not GONIEC or not GONIEC_KLUCZ:
        return False
    try:
        r = urllib.request.Request(GONIEC.rstrip("/") + "/wyslij", data=json.dumps({"tekst": tekst[:3900]}).encode(),
                                   headers={"Authorization": "Bearer " + GONIEC_KLUCZ, "Content-Type": "application/json"})
        with urllib.request.urlopen(r, timeout=20) as o:
            return o.status < 300
    except Exception as e:
        log("Goniec:", e)
        return False


# ============================================================== adresy (OpenStreetMap Nominatim, z pamięcią)
_ostatni_nominatim = [0.0]


def adres(lat, lon):
    klucz = "%.4f,%.4f" % (lat, lon)
    r = baza().execute("SELECT adres FROM adresy WHERE klucz=?", (klucz,)).fetchone()
    if r:
        return r["adres"]
    a = ""
    try:
        with _blokada:
            czekaj = 1.1 - (time.time() - _ostatni_nominatim[0])
            if czekaj > 0:
                time.sleep(czekaj)
            _ostatni_nominatim[0] = time.time()
        u = "https://nominatim.openstreetmap.org/reverse?" + urllib.parse.urlencode(
            {"format": "jsonv2", "lat": "%.6f" % lat, "lon": "%.6f" % lon, "zoom": 18, "addressdetails": 1, "accept-language": "pl"})
        q = urllib.request.Request(u, headers={"User-Agent": "x5-system/1.0 (github.com/lewym90/x5-system)"})
        with urllib.request.urlopen(q, timeout=15) as o:
            j = json.load(o)
        a = opis_adresu(j.get("address", {}))
    except Exception as e:
        log("adres:", e)
        return "%.5f, %.5f" % (lat, lon)
    if a:
        baza().execute("INSERT OR REPLACE INTO adresy(klucz,adres) VALUES(?,?)", (klucz, a))
    return a or "%.5f, %.5f" % (lat, lon)


def opis_adresu(a):
    ulica = a.get("road") or a.get("pedestrian") or a.get("footway") or a.get("square") or ""
    if ulica and a.get("house_number"):
        ulica += " " + a["house_number"]
    miejsce = a.get("city") or a.get("town") or a.get("village") or a.get("municipality") or a.get("county") or ""
    czesci = [x for x in (ulica, miejsce) if x]
    if not czesci:
        czesci = [x for x in (a.get("suburb"), a.get("state")) if x]
    return ", ".join(czesci)


# ============================================================== punkty i trasy
def odl_km(a_lat, a_lon, b_lat, b_lon):
    r = 6371.0088
    p1, p2 = math.radians(a_lat), math.radians(b_lat)
    dp, dl = p2 - p1, math.radians(b_lon - a_lon)
    h = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.asin(min(1, math.sqrt(h)))


_brudne_od = [None]


def przyjmij_punkty(lista):
    """lista: [{t, lat, lon, v, kurs, km, dok}] – t w ms, v w km/h, km = licznik z GPS w radiu."""
    n, najstarszy = 0, None
    b = baza()
    b.execute("BEGIN")
    try:
        for p in lista[:5000]:
            try:
                t = int(p["t"]); lat = float(p["lat"]); lon = float(p["lon"])
            except Exception:
                continue
            if not (-90 <= lat <= 90 and -180 <= lon <= 180) or t < 1.5e12:
                continue
            c = b.execute("INSERT OR IGNORE INTO punkty(t,lat,lon,v,kurs,km,dok) VALUES(?,?,?,?,?,?,?)",
                          (t, lat, lon, float(p.get("v") or 0), float(p.get("kurs") or 0), float(p.get("km") or 0), float(p.get("dok") or 0)))
            if c.rowcount:
                n += 1
                najstarszy = t if najstarszy is None else min(najstarszy, t)
        b.execute("COMMIT")
    except Exception:
        b.execute("ROLLBACK")
        raise
    if najstarszy is not None:
        with _blokada:
            _brudne_od[0] = najstarszy if _brudne_od[0] is None else min(_brudne_od[0], najstarszy)
    return n


def podziel(punkty, teraz_ms):
    """Punkty (posortowane) → lista tras: dict(start, koniec, km). Trasa kończy się postojem ≥ POSTOJ_S albo ciszą radia ≥ POSTOJ_S.
    Ostatnia trasa jest zamknięta tylko wtedy, gdy od jej końca minęło POSTOJ_S (inaczej auto może jeszcze jechać)."""
    trasy = []
    i, n = 0, len(punkty)
    while i < n:
        # szukaj początku ruchu
        while i < n and punkty[i]["v"] < 3:
            i += 1
        if i >= n:
            break
        start = punkty[i - 1] if i > 0 and punkty[i]["t"] - punkty[i - 1]["t"] <= POSTOJ_S * 1000 else punkty[i]
        j = i
        koniec = None
        while j < n:
            p = punkty[j]
            if j + 1 < n and punkty[j + 1]["t"] - p["t"] > POSTOJ_S * 1000:   # cisza radia (wyłączone, bez internetu)
                koniec = j
                break
            if p["v"] < 3:   # stoi – jak długo?
                k = j
                while k + 1 < n and punkty[k + 1]["v"] < 3 and punkty[k + 1]["t"] - punkty[k]["t"] <= POSTOJ_S * 1000:
                    k += 1
                dlugo = punkty[k]["t"] - p["t"] >= POSTOJ_S * 1000
                po_nim_cisza = k + 1 >= n and teraz_ms - punkty[k]["t"] >= POSTOJ_S * 1000
                przerwa = k + 1 < n and punkty[k + 1]["t"] - punkty[k]["t"] > POSTOJ_S * 1000
                if dlugo or po_nim_cisza or przerwa:
                    koniec = j
                    break
                j = k + 1
                continue
            j += 1
        if koniec is None:
            if teraz_ms - punkty[n - 1]["t"] >= POSTOJ_S * 1000:
                koniec = n - 1
            else:
                break   # trasa trwa
        a, z = start, punkty[koniec]
        km = z["km"] - a["km"]
        if not (0 <= km < 2000):   # licznik w radiu się wyzerował – liczymy po prostej między punktami
            km = sum(odl_km(punkty[q]["lat"], punkty[q]["lon"], punkty[q + 1]["lat"], punkty[q + 1]["lon"]) for q in range(punkty.index(a), koniec))
        if km >= MIN_KM:
            trasy.append({"start": a, "koniec": z, "km": round(km, 2)})
        i = koniec + 1
    return trasy


def cel_z_agendy(koniec_t):
    """Wpis z Kalendarza, na który zdążaliśmy: zaczyna się od 45 min przed do 90 min po przyjeździe."""
    d = lokalny(koniec_t).strftime("%Y-%m-%d")
    r = baza().execute("SELECT json FROM agenda WHERE d=?", (d,)).fetchone()
    if not r:
        return ""
    najlepszy, roznica = "", None
    for it in json.loads(r["json"]):
        s = it.get("s") or ""
        if not re.match(r"^\d{1,2}:\d{2}$", s) or it.get("ad"):
            continue
        g, m = s.split(":")
        start = lokalny(koniec_t).replace(hour=int(g), minute=int(m), second=0, microsecond=0).timestamp() * 1000
        delta = (start - koniec_t) / 60000
        if -45 <= delta <= 90 and (roznica is None or abs(delta) < roznica):
            najlepszy, roznica = (it.get("t") or "").strip() + ((" – " + it["l"].strip()) if it.get("l") else ""), abs(delta)
    return najlepszy[:200]


def przelicz(od_ms=None, teraz_ms=None, adresy=True):
    """Przelicza trasy od początku dnia `od_ms` (minus dzień – trasy przez północ). Edycje użytkownika zostają (klucz: minuta startu)."""
    teraz_ms = teraz_ms or int(time.time() * 1000)
    b = baza()
    if od_ms is None:
        r = b.execute("SELECT MIN(t) m FROM punkty").fetchone()
        if not r or r["m"] is None:
            return 0
        od_ms = r["m"]
    od = poczatek_dnia(od_ms) - 86400000
    punkty = [dict(r) for r in b.execute("SELECT * FROM punkty WHERE t>=? ORDER BY t", (od,))]
    trasy = podziel(punkty, teraz_ms)
    stare = {r["start_t"]: dict(r) for r in b.execute("SELECT * FROM trasy WHERE start_t>=?", (od,))}
    b.execute("BEGIN")
    try:
        b.execute("DELETE FROM trasy WHERE start_t>=?", (od,))
        for tr in trasy:
            a, z = tr["start"], tr["koniec"]
            st = stare.get(a["t"]) or {}
            skad = st.get("skad") or (adres(a["lat"], a["lon"]) if adresy else "")
            dokad = st.get("dokad") if st.get("koniec_t") == z["t"] and st.get("dokad") else (adres(z["lat"], z["lon"]) if adresy else "")
            b.execute("INSERT INTO trasy(start_t,koniec_t,start_lat,start_lon,koniec_lat,koniec_lon,km,skad,dokad,cel_auto) VALUES(?,?,?,?,?,?,?,?,?,?)",
                      (a["t"], z["t"], a["lat"], a["lon"], z["lat"], z["lon"], tr["km"], skad, dokad, cel_z_agendy(z["t"])))
        b.execute("COMMIT")
    except Exception:
        b.execute("ROLLBACK")
        raise
    return len(trasy)


def edycja_dla(start_t):
    m = start_t // 60000
    return baza().execute("SELECT * FROM edycje WHERE start_min BETWEEN ? AND ? ORDER BY ABS(start_min-?) LIMIT 1", (m - 3, m + 3, m)).fetchone()


def trasy_miesiaca(rok, mies):
    od = int(dt.datetime(rok, mies, 1, tzinfo=_TZ).timestamp() * 1000) if _TZ else int(dt.datetime(rok, mies, 1).timestamp() * 1000)
    r2, m2 = (rok + 1, 1) if mies == 12 else (rok, mies + 1)
    do = int(dt.datetime(r2, m2, 1, tzinfo=_TZ).timestamp() * 1000) if _TZ else int(dt.datetime(r2, m2, 1).timestamp() * 1000)
    wynik = []
    kierowca = ust("kierowca")
    for r in baza().execute("SELECT * FROM trasy WHERE start_t>=? AND start_t<? ORDER BY start_t", (od, do)):
        t = dict(r)
        e = edycja_dla(t["start_t"])
        t["cel"] = (e["cel"] if e and e["cel"] is not None else t["cel_auto"]) or ""
        t["typ"] = (e["typ"] if e and e["typ"] else ("s" if t["cel_auto"] else "?"))
        t["kierowca"] = (e["kierowca"] if e and e["kierowca"] else kierowca)
        t["uwagi"] = e["uwagi"] if e and e["uwagi"] else ""
        t["data"] = lokalny(t["start_t"]).strftime("%Y-%m-%d")
        t["od"] = lokalny(t["start_t"]).strftime("%H:%M")
        t["do"] = lokalny(t["koniec_t"]).strftime("%H:%M")
        wynik.append(t)
    return wynik


def licznik_na(ms):
    """Stan licznika auta: wpisany stan + kilometry z tras od daty wpisu (do ms)."""
    try:
        baza_km = float(ust("licznik_km", "") or "nan")
        od = int(ust("licznik_t", "0") or 0)
    except Exception:
        return None
    if math.isnan(baza_km):
        return None
    r = baza().execute("SELECT COALESCE(SUM(km),0) s FROM trasy WHERE start_t>=? AND start_t<?", (od, ms)).fetchone()
    return round(baza_km + r["s"])


# ============================================================== parkowanie
def sprawdz_parking(teraz_ms=None):
    teraz_ms = teraz_ms or int(time.time() * 1000)
    b = baza()
    ost = b.execute("SELECT * FROM punkty ORDER BY t DESC LIMIT 1").fetchone()
    if not ost or teraz_ms - ost["t"] < POSTOJ_S * 1000 or teraz_ms - ost["t"] > PARKING_SWIEZY_S * 1000:
        return None
    if ost["v"] >= 3:   # radio ucichło w czasie jazdy – to zanik internetu, nie parkowanie
        return None
    tr = b.execute("SELECT * FROM trasy ORDER BY koniec_t DESC LIMIT 1").fetchone()
    # auto stoi tam, gdzie skończyła się ostatnia trasa (można było jeszcze posiedzieć w aucie z włączonym radiem)
    if not tr or odl_km(tr["koniec_lat"], tr["koniec_lon"], ost["lat"], ost["lon"]) > 0.15:
        return None
    if ust("parking_t") == str(tr["koniec_t"]):
        return None
    ustaw("parking_t", tr["koniec_t"])
    gdzie = tr["dokad"] or adres(tr["koniec_lat"], tr["koniec_lon"])
    minut = max(1, round((tr["koniec_t"] - tr["start_t"]) / 60000))
    tekst = ("🅿️ X5 zaparkowane o %s\n%s\nhttps://maps.apple.com/?ll=%.6f,%.6f&q=X5\nTrasa: %s km, %d min"
             % (lokalny(tr["koniec_t"]).strftime("%H:%M"), gdzie, tr["koniec_lat"], tr["koniec_lon"],
                ("%.1f" % tr["km"]).replace(".", ","), minut))
    goniec(tekst)
    return tekst


# ============================================================== kopia do GitHuba (raporty, zwiad)
def github_wyslij(opis):
    if not GITHUB:
        return
    repo = os.path.join(DANE, "repo")
    env = dict(os.environ, GIT_SSH_COMMAND="ssh -i %s -o IdentitiesOnly=yes -o StrictHostKeyChecking=accept-new -o UserKnownHostsFile=%s"
               % (os.path.join(DANE, "ssh", "x5_deploy"), os.path.join(DANE, "ssh", "known_hosts")))
    try:
        with _blokada:
            if not os.path.isdir(os.path.join(repo, ".git")):
                subprocess.run(["git", "clone", "--depth", "1", GITHUB, repo], env=env, check=False, capture_output=True, timeout=180)
                if not os.path.isdir(os.path.join(repo, ".git")):
                    os.makedirs(repo, exist_ok=True)
                    subprocess.run(["git", "init", "-b", "main"], cwd=repo, env=env, capture_output=True)
                    subprocess.run(["git", "remote", "add", "origin", GITHUB], cwd=repo, env=env, capture_output=True)
            for k, v in (("user.name", "Serwer X5"), ("user.email", "x5@serwer")):
                subprocess.run(["git", "config", k, v], cwd=repo, env=env, capture_output=True)
            subprocess.run(["git", "pull", "--ff-only", "origin", "main"], cwd=repo, env=env, capture_output=True, timeout=180)
            for co in ("raporty", "pliki"):
                zr, cel = os.path.join(DANE, co), os.path.join(repo, co)
                if os.path.isdir(zr):
                    subprocess.run(["cp", "-ru", zr + "/.", cel + "/"] if os.path.isdir(cel) else ["cp", "-r", zr, cel], capture_output=True)
            subprocess.run(["git", "add", "-A"], cwd=repo, env=env, capture_output=True)
            c = subprocess.run(["git", "commit", "-m", opis], cwd=repo, env=env, capture_output=True)
            if c.returncode == 0:
                p = subprocess.run(["git", "push", "origin", "HEAD:main"], cwd=repo, env=env, capture_output=True, timeout=600)
                log("GitHub:", "wysłane" if p.returncode == 0 else p.stderr.decode()[-300:])
    except Exception as e:
        log("GitHub:", e)


def w_tle(f, *a):
    threading.Thread(target=f, args=a, daemon=True).start()


# ============================================================== strona kilometrówki
STRONA = r"""<!doctype html><html lang="pl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>X5 – kilometrówka</title><style>
:root{--t:#26221f;--s:#6f6760;--l:rgba(60,45,35,.14);--m:#a96737;--b:#eeeae6;--k:#f8f6f3}
@media(prefers-color-scheme:dark){:root{--t:#f2ede7;--s:#aaa197;--l:rgba(255,240,225,.12);--m:#d18c55;--b:#221f1d;--k:#2e2a27}}
*{box-sizing:border-box}body{margin:0;font:16px/1.4 -apple-system,system-ui,sans-serif;background:var(--b);color:var(--t)}
header{padding:20px 16px 8px}h1{font-size:24px;margin:0}small,.s{color:var(--s)}
.pas{display:flex;gap:8px;align-items:center;padding:8px 16px;flex-wrap:wrap}
button,select,input{font:inherit;color:inherit}button{border:0;border-radius:12px;padding:10px 14px;background:var(--k);box-shadow:0 1px 3px rgba(0,0,0,.15)}
button.m{background:var(--m);color:#fff}.k{background:var(--k);margin:10px 16px;border-radius:16px;padding:14px;box-shadow:0 6px 18px -8px rgba(60,40,20,.35)}
.tr{display:grid;grid-template-columns:1fr auto;gap:4px 10px}.tr b{font-size:17px}.km{font-weight:700;text-align:right;white-space:nowrap}
input.cel{width:100%;border:1px solid var(--l);border-radius:10px;padding:9px;background:transparent;margin-top:6px}
.typ{display:flex;gap:6px;margin-top:8px}.typ button{flex:1;padding:8px}.typ button.on{background:var(--m);color:#fff}
.sum{display:flex;gap:18px;flex-wrap:wrap}.sum div b{display:block;font-size:22px}
.ust input{width:100%;border:1px solid var(--l);border-radius:10px;padding:9px;background:transparent;margin:4px 0 10px}
.zap{position:fixed;left:50%;bottom:18px;transform:translateX(-50%);background:var(--t);color:var(--b);padding:8px 16px;border-radius:20px;opacity:0;transition:.3s}
.zap.on{opacity:.92}
</style></head><body>
<header><h1>Kilometrówka X5</h1><small id="pod"></small></header>
<div class="pas"><button id="pop">‹</button><b id="mies" style="min-width:150px;text-align:center"></b><button id="nast">›</button>
<span style="flex:1"></span><button id="csv">CSV</button><button class="m" id="druk">Drukuj / PDF</button></div>
<div class="k sum" id="sum"></div>
<div id="lista"></div>
<div class="k ust"><b>Dane do ewidencji</b><br><small>Wpisz raz – trafią na wydruk.</small><br>
<label>Numer rejestracyjny<input id="u_rej"></label><label>Kierowca (imię i nazwisko)<input id="u_kier"></label>
<label>Stan licznika auta (km)<input id="u_lic" inputmode="numeric"></label><label>…w dniu<input id="u_licd" type="date"></label>
<button class="m" id="zapisz">Zapisz</button></div>
<div class="zap" id="zap">Zapisane</div>
<script>
const B=location.pathname.replace(/\/?$/,'/');let m=new Date();m.setDate(1);
const $=s=>document.querySelector(s),kmf=x=>(Math.round(x*10)/10).toLocaleString('pl-PL',{minimumFractionDigits:1});
const MIES=['styczeń','luty','marzec','kwiecień','maj','czerwiec','lipiec','sierpień','wrzesień','październik','listopad','grudzień'];
function ym(){return m.getFullYear()+'-'+String(m.getMonth()+1).padStart(2,'0')}
function zap(){const z=$('#zap');z.classList.add('on');setTimeout(()=>z.classList.remove('on'),1200)}
async function api(p,o){const r=await fetch(B+'api/'+p,o);return r.json()}
async function wczytaj(){
 $('#mies').textContent=MIES[m.getMonth()]+' '+m.getFullYear();
 const d=await api('trasy?m='+ym());const L=$('#lista');L.innerHTML='';
 let s=0,p=0,n=0;
 for(const t of d.trasy){ if(t.typ==='s')s+=t.km; else if(t.typ==='p')p+=t.km; else n+=t.km;
  const k=document.createElement('div');k.className='k';
  k.innerHTML=`<div class="tr"><b>${t.data.slice(8)}.${t.data.slice(5,7)} · ${t.od}–${t.do}</b><span class="km">${kmf(t.km)} km</span>
  <span class="s" style="grid-column:1/3">${esc(t.skad)} → ${esc(t.dokad)}</span></div>
  <input class="cel" placeholder="Cel wyjazdu" value="${esc(t.cel)}">
  <div class="typ"><button data-t="s">Służbowa</button><button data-t="p">Prywatna</button></div>`;
  const zapisz=async(o)=>{await api('trasa/'+t.start_t,{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify(o)});zap();wczytaj()};
  k.querySelector('.cel').addEventListener('change',e=>zapisz({cel:e.target.value}));
  k.querySelectorAll('.typ button').forEach(b=>{if(b.dataset.t===t.typ)b.classList.add('on');b.onclick=()=>zapisz({typ:b.dataset.t})});
  L.appendChild(k)}
 if(!d.trasy.length)L.innerHTML='<div class="k s">W tym miesiącu nie ma jeszcze tras.</div>';
 $('#sum').innerHTML=`<div><small>Służbowe</small><b>${kmf(s)} km</b></div><div><small>Prywatne</small><b>${kmf(p)} km</b></div>`+(n?`<div><small>Do oznaczenia</small><b>${kmf(n)} km</b></div>`:'')+(d.licznik_koniec?`<div><small>Licznik na koniec</small><b>${d.licznik_koniec.toLocaleString('pl-PL')} km</b></div>`:'');
 $('#pod').textContent=(d.ustawienia.rejestracja||'')+(d.ustawienia.kierowca?' · '+d.ustawienia.kierowca:'');
 $('#u_rej').value=d.ustawienia.rejestracja||'';$('#u_kier').value=d.ustawienia.kierowca||'';$('#u_lic').value=d.ustawienia.licznik_km||'';$('#u_licd').value=d.ustawienia.licznik_data||'';
}
function esc(s){return String(s||'').replace(/[&<>"]/g,c=>({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;'}[c]))}
$('#pop').onclick=()=>{m.setMonth(m.getMonth()-1);wczytaj()};$('#nast').onclick=()=>{m.setMonth(m.getMonth()+1);wczytaj()};
$('#csv').onclick=()=>location.href=B+'eksport.csv?m='+ym();$('#druk').onclick=()=>location.href=B+'druk?m='+ym();
$('#zapisz').onclick=async()=>{await api('ustawienia',{method:'POST',headers:{'content-type':'application/json'},body:JSON.stringify({rejestracja:$('#u_rej').value,kierowca:$('#u_kier').value,licznik_km:$('#u_lic').value,licznik_data:$('#u_licd').value})});zap();wczytaj()};
wczytaj();
</script></body></html>"""


def miesiac_z(q):
    try:
        r, m = (q.get("m", [""])[0] or "").split("-")
        return int(r), int(m)
    except Exception:
        d = lokalny(time.time() * 1000)
        return d.year, d.month


def ustawienia_www():
    return {"rejestracja": ust("rejestracja"), "kierowca": ust("kierowca"), "licznik_km": ust("licznik_km"), "licznik_data": ust("licznik_data")}


def druk(rok, mies):
    trasy = [t for t in trasy_miesiaca(rok, mies) if t["typ"] != "p"]
    od = int(dt.datetime(rok, mies, 1, tzinfo=_TZ).timestamp() * 1000)
    r2, m2 = (rok + 1, 1) if mies == 12 else (rok, mies + 1)
    do = int(dt.datetime(r2, m2, 1, tzinfo=_TZ).timestamp() * 1000)
    lp, wiersze, suma = 0, [], 0.0
    for t in trasy:
        lp += 1
        suma += t["km"]
        wiersze.append("<tr><td>%d</td><td>%s</td><td>%s</td><td>%s → %s</td><td class=r>%s</td><td>%s</td></tr>" % (
            lp, html.escape(t["data"]), html.escape(t["cel"] or ""), html.escape(t["skad"] or ""), html.escape(t["dokad"] or ""),
            ("%.1f" % t["km"]).replace(".", ","), html.escape(t["kierowca"] or "")))
    l1, l2 = licznik_na(od), licznik_na(do)
    return """<!doctype html><html lang="pl"><head><meta charset="utf-8"><title>Ewidencja przebiegu %02d.%d</title><style>
body{font:12px/1.35 -apple-system,Helvetica,Arial,sans-serif;margin:24px;color:#000}h1{font-size:18px;margin:0 0 6px}
table{width:100%%;border-collapse:collapse;margin-top:12px}td,th{border:1px solid #999;padding:5px 6px;vertical-align:top;text-align:left}
th{background:#eee}.r{text-align:right;white-space:nowrap}.p{margin-top:40px;display:flex;justify-content:space-between}
@media print{button{display:none}}</style></head><body>
<button onclick="print()" style="float:right;padding:8px 14px">Drukuj / zapisz PDF</button>
<h1>Ewidencja przebiegu pojazdu</h1>
<div>Numer rejestracyjny: <b>%s</b> · Okres: <b>%02d.%d</b> (%s – %s)</div>
<div>Stan licznika na początek okresu: <b>%s</b> · na koniec okresu: <b>%s</b></div>
<table><tr><th>Lp.</th><th>Data</th><th>Cel wyjazdu</th><th>Opis trasy (skąd – dokąd)</th><th>Km</th><th>Kierujący</th></tr>%s
<tr><th colspan=4 class=r>Razem w okresie</th><th class=r>%s</th><th></th></tr></table>
<div class=p><span>Przebieg liczony z GPS radia X5 System.</span><span>Podpis podatnika: ..............................</span></div>
</body></html>""" % (mies, rok, html.escape(ust("rejestracja") or "—"), mies, rok,
                    lokalny(od).strftime("%d.%m.%Y"), lokalny(do - 1).strftime("%d.%m.%Y"),
                    ("%d km" % l1) if l1 is not None else "—", ("%d km" % l2) if l2 is not None else "—",
                    "".join(wiersze), ("%.1f" % suma).replace(".", ","))


def csv_miesiaca(rok, mies):
    w = ["Lp.;Data;Od;Do;Skąd;Dokąd;Cel;Rodzaj;Km;Kierujący"]
    for i, t in enumerate(trasy_miesiaca(rok, mies), 1):
        pola = [str(i), t["data"], t["od"], t["do"], t["skad"] or "", t["dokad"] or "", t["cel"] or "",
                {"s": "służbowa", "p": "prywatna"}.get(t["typ"], ""), ("%.1f" % t["km"]).replace(".", ","), t["kierowca"] or ""]
        w.append(";".join('"%s"' % p.replace('"', "'") for p in pola))
    return "\ufeff" + "\r\n".join(w) + "\r\n"


# ============================================================== HTTP
class Obsluga(BaseHTTPRequestHandler):
    server_version = "x5/" + WERSJA
    protocol_version = "HTTP/1.1"

    def log_message(self, f, *a):
        pass

    def finish(self):   # każde zapytanie ma swój wątek – jego połączenie z bazą zamykamy razem z nim
        try:
            super().finish()
        finally:
            b = getattr(_lokalny, "b", None)
            if b is not None:
                b.close()
                _lokalny.b = None

    def _sciezka(self):
        u = urllib.parse.urlsplit(self.path)
        p = u.path
        if p.startswith(PREFIKS):
            p = p[len(PREFIKS):] or "/"
        return p, urllib.parse.parse_qs(u.query)

    def _wyslij(self, kod, cialo, typ="application/json; charset=utf-8", naglowki=None):
        if isinstance(cialo, (dict, list)):
            cialo = json.dumps(cialo, ensure_ascii=False)
        if isinstance(cialo, str):
            cialo = cialo.encode()
        self.send_response(kod)
        self.send_header("Content-Type", typ)
        self.send_header("Content-Length", str(len(cialo)))
        self.send_header("Cache-Control", "no-store")
        for k, v in (naglowki or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(cialo)

    def _cialo(self, maks):
        n = int(self.headers.get("Content-Length") or 0)
        if n > maks:
            raise ValueError("za duże")
        d = self.rfile.read(n) if n else b""
        if self.headers.get("Content-Encoding") == "gzip":
            d = gzip.decompress(d)
        return d

    def do_GET(self):
        try:
            self._get()
        except Exception:
            log(traceback.format_exc())
            self._wyslij(500, {"ok": False, "blad": "błąd serwera"})

    def do_POST(self):
        try:
            self._post()
        except ValueError as e:
            self._wyslij(413, {"ok": False, "blad": str(e)})
        except Exception:
            log(traceback.format_exc())
            self._wyslij(500, {"ok": False, "blad": "błąd serwera"})

    def _www(self, p):
        m = re.match(r"^/p/([A-Za-z0-9_-]+)(/.*)?$", p)
        if not m or not hmac.compare_digest(m.group(1), token_www()):
            return None
        return m.group(2) or "/"

    def _get(self):
        p, q = self._sciezka()
        if p in ("/", "/zdrowie"):
            return self._wyslij(200, {"ok": True, "wersja": WERSJA})
        if p == "/zgloszenia.json":   # publiczne – czyta nawigacja
            return self._wyslij(200, zgloszenia_json(), naglowki={"Access-Control-Allow-Origin": "*"})
        w = self._www(p)
        if w is not None:
            if w == "/":
                return self._wyslij(200, STRONA, "text/html; charset=utf-8")
            if w == "/api/trasy":
                rok, mies = miesiac_z(q)
                do = int(dt.datetime(rok + (mies == 12), mies % 12 + 1, 1, tzinfo=_TZ).timestamp() * 1000)
                return self._wyslij(200, {"trasy": trasy_miesiaca(rok, mies), "ustawienia": ustawienia_www(), "licznik_koniec": licznik_na(do)})
            if w == "/druk":
                return self._wyslij(200, druk(*miesiac_z(q)), "text/html; charset=utf-8")
            if w == "/eksport.csv":
                rok, mies = miesiac_z(q)
                return self._wyslij(200, csv_miesiaca(rok, mies), "text/csv; charset=utf-8",
                                    {"Content-Disposition": 'attachment; filename="kilometrowka-%d-%02d.csv"' % (rok, mies)})
            return self._wyslij(404, {"ok": False})
        if not zaufany(self.headers.get("Authorization")):
            return self._wyslij(401, {"ok": False, "blad": "radio niesparowane"})
        if p == "/stan":
            return self._wyslij(200, {"ok": True, "wersja": WERSJA, "goniec": bool(GONIEC and GONIEC_KLUCZ), "github": bool(GITHUB),
                                      "www": link_www(), "trasy": baza().execute("SELECT COUNT(*) n FROM trasy").fetchone()["n"]})
        return self._wyslij(404, {"ok": False})

    def _post(self):
        p, q = self._sciezka()
        if p == "/paruj":
            d = json.loads(self._cialo(4096) or b"{}")
            k = paruj(d.get("kod", ""), d.get("urzadzenie", "radio"))
            if not k:
                return self._wyslij(403, {"ok": False, "blad": "zły albo nieważny kod – wpisz na serwerze: sudo x5 paruj"})
            w_tle(goniec, "🚗 X5 System połączony z serwerem.\nKilometrówka: " + link_www())
            return self._wyslij(200, {"ok": True, "klucz": k, "www": link_www()})
        w = self._www(p)
        if w is not None:
            d = json.loads(self._cialo(65536) or b"{}")
            m = re.match(r"^/api/trasa/(\d+)$", w)
            if m:
                start_t = int(m.group(1))
                e = edycja_dla(start_t)
                klucz = e["start_min"] if e else start_t // 60000
                stare = dict(e) if e else {}
                nowe = {k: (str(d[k])[:300] if k in d else stare.get(k)) for k in ("cel", "typ", "kierowca", "uwagi")}
                if nowe["typ"] not in (None, "s", "p", "?"):
                    nowe["typ"] = None
                baza().execute("INSERT OR REPLACE INTO edycje(start_min,cel,typ,kierowca,uwagi,czas) VALUES(?,?,?,?,?,?)",
                               (klucz, nowe["cel"], nowe["typ"], nowe["kierowca"], nowe["uwagi"], int(time.time())))
                return self._wyslij(200, {"ok": True})
            if w == "/api/ustawienia":
                for k in ("rejestracja", "kierowca", "licznik_data"):
                    if k in d:
                        ustaw(k, str(d[k])[:80])
                if "licznik_km" in d:
                    ustaw("licznik_km", re.sub(r"[^0-9.]", "", str(d["licznik_km"]).replace(",", ".")))
                    data = ust("licznik_data")
                    try:
                        t = int(dt.datetime.strptime(data, "%Y-%m-%d").replace(tzinfo=_TZ).timestamp() * 1000) if data else int(time.time() * 1000)
                    except Exception:
                        t = int(time.time() * 1000)
                    ustaw("licznik_t", t)
                return self._wyslij(200, {"ok": True})
            return self._wyslij(404, {"ok": False})
        if not zaufany(self.headers.get("Authorization")):
            return self._wyslij(401, {"ok": False, "blad": "radio niesparowane"})
        if p == "/punkty":
            d = json.loads(self._cialo(4 << 20) or b"{}")
            n = przyjmij_punkty(d.get("punkty") or [])
            if isinstance(d.get("agenda"), list):
                for dz in d["agenda"][:40]:
                    if isinstance(dz, dict) and re.match(r"^\d{4}-\d{2}-\d{2}$", str(dz.get("d", ""))):
                        baza().execute("INSERT OR REPLACE INTO agenda(d,json) VALUES(?,?)", (dz["d"], json.dumps(dz.get("items") or [], ensure_ascii=False)))
            return self._wyslij(200, {"ok": True, "przyjete": n})
        if p == "/zgloszenia":
            d = json.loads(self._cialo(1 << 20) or b"{}")
            return self._wyslij(200, {"ok": True, "przyjete": przyjmij_zgloszenia(d.get("zgloszenia") or [])})
        if p == "/raport":
            tekst = self._cialo(MAX_RAPORT).decode("utf-8", "replace")
            kod = lokalny(time.time() * 1000).strftime("%Y%m%d-%H%M%S")
            os.makedirs(os.path.join(DANE, "raporty"), exist_ok=True)
            with open(os.path.join(DANE, "raporty", kod + ".txt"), "w", encoding="utf-8") as f:
                f.write(tekst)
            pierwsza = (tekst.strip().splitlines() or [""])[0][:120]
            w_tle(goniec, "📋 Raport z X5: %s\n%s" % (kod, pierwsza))
            w_tle(github_wyslij, "Raport " + kod)
            return self._wyslij(200, {"ok": True, "kod": kod, "github": bool(GITHUB)})
        if p == "/plik":
            nazwa = re.sub(r"[^A-Za-z0-9._-]", "_", (q.get("nazwa", ["plik"])[0]))[:120] or "plik"
            dane = self._cialo(MAX_PLIK)
            folder = os.path.join(DANE, "pliki", lokalny(time.time() * 1000).strftime("%Y%m%d"))
            os.makedirs(folder, exist_ok=True)
            with open(os.path.join(folder, nazwa), "wb") as f:
                f.write(dane)
            if q.get("koniec", ["0"])[0] == "1":
                w_tle(github_wyslij, "Zwiad radia " + os.path.basename(folder))
            return self._wyslij(200, {"ok": True, "rozmiar": len(dane)})
        return self._wyslij(404, {"ok": False})


# ============================================================== zgłoszenia fotoradarów z radia (od 1.10)
# Dane o fotoradarach radio bierze z nawigacji (GitHub); tu trafiają tylko zgłoszenia z radia („przytrzymaj palec na mapie”).
# Publiczny plik /zgloszenia.json czyta nawigacja – to tylko położenia fotoradarów, bez danych o jeździe.

def zgloszenia():
    return [dict(r) for r in baza().execute("SELECT id, lat, lng, dir, lim, t FROM zgloszenia WHERE usuniete=0 ORDER BY t")]


def przyjmij_zgloszenia(lista):
    n = 0
    for z in lista[:200]:
        try:
            zid = re.sub(r"[^A-Za-z0-9:._-]", "", str(z.get("id", "")))[:40]
            lat, lng = float(z["lat"]), float(z["lng"])
            if not zid or not (48.9 < lat < 55.0 and 14.0 < lng < 24.3):
                continue
            d = z.get("dir")
            lim = z.get("limit")
            baza().execute("INSERT OR IGNORE INTO zgloszenia(id,lat,lng,dir,lim,t,usuniete) VALUES(?,?,?,?,?,?,0)",
                           (zid, round(lat, 6), round(lng, 6), int(d) % 360 if isinstance(d, (int, float)) else None,
                            int(lim) if isinstance(lim, (int, float)) and 20 <= lim <= 140 else None, int(z.get("t") or time.time() * 1000)))
            n += 1
            w_tle(goniec, "📷 Zgłoszony fotoradar%s: https://maps.apple.com/?ll=%.6f,%.6f&q=Fotoradar" % (" (limit %d)" % lim if isinstance(lim, (int, float)) else "", lat, lng))
        except Exception:
            continue
    return n


def zgloszenia_json():
    return {"generated": dt.datetime.now(dt.timezone.utc).isoformat(), "source": "x5",
            "cameras": [{"id": z["id"], "type": "camera", "lat": z["lat"], "lng": z["lng"], "limit": z["lim"], "dir": z["dir"], "source": "x5"} for z in zgloszenia()],
            "sections": []}


def petla():
    while True:
        try:
            with _blokada:
                od, _brudne_od[0] = _brudne_od[0], None
            if od is not None:
                przelicz(od)
            else:
                ost = baza().execute("SELECT MAX(t) m FROM punkty").fetchone()["m"]
                # zamknij trwającą trasę, gdy radio ucichło (ostatni punkt sprzed POSTOJ_S)
                if ost and ust("przeliczone_do") != str(ost) and time.time() * 1000 - ost >= POSTOJ_S * 1000:
                    przelicz(ost)
                    ustaw("przeliczone_do", ost)
            sprawdz_parking()
        except Exception:
            log(traceback.format_exc())
        time.sleep(20)


def main():
    if len(sys.argv) > 1:   # polecenia dla `x5` (jako użytkownik x5)
        k = sys.argv[1]
        if k == "kod":
            print(nowy_kod())
        elif k == "link":
            print(link_www())
        elif k == "zgloszenia":
            for z in zgloszenia():
                print("%s  %.6f,%.6f  limit %s" % (lokalny(z["t"]).strftime("%Y-%m-%d %H:%M"), z["lat"], z["lng"], z["lim"] or "?"))
        elif k == "stan":
            b = baza()
            print(json.dumps({"radia": b.execute("SELECT COUNT(*) n FROM urzadzenia").fetchone()["n"],
                              "punkty": b.execute("SELECT COUNT(*) n FROM punkty").fetchone()["n"],
                              "trasy": b.execute("SELECT COUNT(*) n FROM trasy").fetchone()["n"],
                              "zgloszenia": b.execute("SELECT COUNT(*) n FROM zgloszenia WHERE usuniete=0").fetchone()["n"],
                              "goniec": bool(GONIEC and GONIEC_KLUCZ), "github": GITHUB or "brak", "kilometrowka": link_www()},
                             ensure_ascii=False, indent=1))
        return
    os.makedirs(DANE, exist_ok=True)
    token_www()
    threading.Thread(target=petla, daemon=True).start()
    s = ThreadingHTTPServer(("127.0.0.1", PORT), Obsluga)
    s.daemon_threads = True
    log("Serwer X5 %s na 127.0.0.1:%d, dane %s" % (WERSJA, PORT, DANE))
    s.serve_forever()


if __name__ == "__main__":
    main()
