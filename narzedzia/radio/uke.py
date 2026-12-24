#!/usr/bin/env python3
"""Nadajniki FM w całej Polsce z wykazu pozwoleń radiowych UKE → pobierz/nadajniki.json (X5 pobiera go sam) i, z parametrem --wbuduj, assets.
Źródło: Urząd Komunikacji Elektronicznej, bip.uke.gov.pl → Wykaz pozwoleń radiowych → Stacje radiofoniczne (plik pozwolenie_ukf_r_…csv).
Bez żadnych kluczy i kont. Gdy UKE zmieni układ pliku albo wykaz jest podejrzanie krótki, skrypt kończy się błędem i zostaje poprzednia wersja."""
import csv, datetime, io, json, math, os, re, statistics, sys, unicodedata, urllib.request
TU = os.path.dirname(os.path.abspath(__file__)); GL = os.path.join(TU, '..', '..')
STRONA = 'https://bip.uke.gov.pl/pozwolenia-radiowe/wykaz-pozwolen-radiowych-tresci/stacje-radiofoniczne,4.html'

def pobierz(u):
    with urllib.request.urlopen(urllib.request.Request(u, headers={'User-Agent': 'X5-System (github.com/lewym90/x5-system)'}), timeout=90) as r: return r.read()

def klucz(s): return re.sub('[^a-z0-9]', '', unicodedata.normalize('NFD', s.lower().replace('ł', 'l')).encode('ascii', 'ignore').decode())

# program z pozwolenia → stacja z katalogu X5 (stacje.py)
WZORY = [('^rmf fm', 'rmf'), ('^radio zet$', 'zet'), ('^rmf maxx', 'maxx'), ('^rmf classic', 'classic'), ('^eska rock|^muzo\\.fm', 'eskarock'), ('^eska ?2|^supernova', 'eska2'), ('^(radio )?eska\\b', 'eska'),
    ('^program 1|^pr i$', 'jedynka'), ('^program 2|^pr ii$', 'dwojka'), ('^program 3|^pr iii$', 'trojka'), ('^program 4', 'pr24'), ('^radio plus', 'plus'), ('złote przeboje', 'zlote'), ('^tok fm', 'tok'), ('^radio maryja', 'maryja'),
    ('vox fm', 'vox'), ('^akademickie radio centrum', 'centrum'), ('^radio wnet', 'wnet'), ('^radio 92,9$', 'radio929'), ('^katolickie radio podlasie', 'krp'), ('^radio dla ciebie', 'rdc'), ('^chilli zet', 'chilli'), ('^antyradio', 'antyradio'),
    ('^meloradio|^radio zet gold', 'melo'), ('^famka', 'famka'), ('^radio pogoda', 'pogoda'), ('^rock radio', 'rock'), ('^radio wawa$|^wawa', '+Radio WAWA'), ('^super ?fm', '+Super FM'), ('^radio fara', '+Radio FARA'), ('^radio profeto', '+Radio Profeto'),
    ('^katolicka rozgłośnia diecezji pelp', '+Radio Głos'), ('^krdp', '+KRDP FM'), ('^via ', '+Radio VIA'), ('^radio elka', '+Radio Elka'), ('kiss fm', '+Radio Kiss'), ('^radio victoria', '+Radio Victoria'), ('radio rpl', '+Radio Płock FM'), ('^radio gra', '+Radio GRA'),
    ('^radio rekord', '+Radio Rekord'), ('radio "żak"', '+Radio Żak'), ('^ain karim', '+Ain Karim'), ('^emaus|^radio emaus', '+Radio Emaus'), ('^norda fm', '+Norda FM'), ('^radio rodzina', '+Radio Rodzina'), ('^radio katolickie zbrosza', '+Zbrosza Duża'), ('^radio wielkopolska', '+Radio Wielkopolska'),
    ('^rdn', '+RDN'), ('^z wami', '+z Wami FM'), ('^bon ton', '+Bon Ton'), ('^radio orthodoxia', '+Radio Orthodoxia'), ('^radio ccm', '+Radio CCM'), ('^radio fama|^fama', '+Radio FaMa'), ('^radio warta', '+Warta FM')]
# rozgłośnie regionalne: w pozwoleniu jest tylko „Radio Regionalne”, nazwa siedzi w nadawcy
REG = [('białymst', 'Radio Białystok'), ('gdańsk', 'Radio Gdańsk'), ('katowic', 'Radio Katowice'), ('kielc', 'Radio Kielce'), ('koszalin', 'Radio Koszalin'), ('krakow', 'krakow'), ('lublin', 'lublin'), ('łodzi', 'Radio Łódź'), ('olsztyn', 'Radio Olsztyn'),
    ('opol', 'Radio Opole'), ('poznań|poznaniu', 'Radio Poznań'), ('rzesz', 'Radio Rzeszów'), ('szczecin', 'Radio Szczecin'), ('warszaw|dla ciebie', 'rdc'), ('wrocław', 'Radio Wrocław'), ('zielon|zachód', 'Radio Zachód'), ('bydgoszcz|pomorza', 'Radio PiK')]

def nazwa(p):
    n = re.sub(r'\s+', ' ', p).strip().strip('.')
    n = re.sub(r'\s*\b(\d{2,3},\d)( i \d{2,3},\d)?\s*(FM|MHz)?\b.*$', '', n) or n
    n = re.sub(r'\s*-\s*(Rozgłośnia|Beskidzkie).*$', '', n)
    if n.isupper() and len(n) > 5: n = ' '.join(w if len(w) <= 3 and w != 'I' else w.capitalize() for w in n.split())
    return n.replace('RADIO', 'Radio').strip()

def kafel(n):
    w = n.split()
    if len(w) == 1: return n
    if len(w) == 2: return w[0] + '|' + w[1]
    if w[0].lower() == 'radio': return 'Radio|' + ' '.join(w[1:3])
    return ' '.join(w[:2]) + '|' + ' '.join(w[2:3])

def stacja(p, nadawca, katalog, nowe):
    m = p.lower().strip()
    if re.match('^(radio regionalne|program regionalny)$', m): cel = next((c for w, c in REG if re.search(w, nadawca.lower())), None); cel = cel if cel is None or cel in katalog else '+' + cel
    elif m == 'radio lokalne': cel = 'freee' if 'lublin' in nadawca.lower() else '+Radio Gorzów'
    elif not m: return None
    else: cel = next((c for w, c in WZORY if re.search(w, m)), None) or '+' + nazwa(p)
    if cel is None: return None
    if cel[0] != '+': return cel
    n = cel[1:]
    if n.lower() in ('fama', 'płońsk', 'kujawy', 'alex'): n = 'Radio ' + n.capitalize()
    for i, a in katalog.items():
        if klucz(a) == klucz(n): return i
    i = 'pl-' + klucz(n)
    if i not in nowe:
        k = klucz(n); b = klucz(re.sub('(?i)^(katolickie |akademickie |studenckie )?radio | fm$', '', n))
        rds = {k, 'r' + b, 'radio' + b} | ({b} if len(b) >= 4 else set())
        nowe[i] = {'id': i, 'n': n, 'k': kafel(n), 'rds': sorted(rds), 'szukaj': [n]}
    return i

def stopnie(s):
    m = re.match(r"\s*(\d+)\s*[NESW]\s*(\d+)\s*'\s*(\d+)", s); return int(m[1]) + int(m[2]) / 60 + int(m[3]) / 3600
def licz(s): s = (s or '').replace(',', '.').strip(); return float(s) if re.match(r'^-?[\d.]+$', s) else 0.0
def odl(a, b): return math.hypot((a['lat'] - b['lat']) * 111.2, (a['lon'] - b['lon']) * 111.2 * math.cos(math.radians(a['lat'])))

def zrob(tekst, data, dzis):
    kat = {s['id']: s['n'] for s in json.load(open(os.path.join(GL, 'system/src/main/assets/radio/stacje.json'), encoding='utf-8'))['stacje']}
    nowe = {}; l = []; zle = 0
    for x in csv.DictReader(io.StringIO(tekst), delimiter=';'):
        try:
            if x['Status'].strip() == 'Uchylenie' or x['Ważny do'] < dzis: continue
            i = stacja(x['Program'], x['Nadawca'], kat, nowe)
            if i is None: continue
            f = round(licz(x['F [MHz]']) * 100); erp = licz(x['ERP[kW]'])
            assert 8750 <= f <= 10800 and erp > 0
            t = [licz(x[f'{k}°']) for k in range(0, 360, 10)]
            l.append(dict(f=f, id=i, lat=stopnie(x['Sz. geogr.']), lon=stopnie(x['Dł. geogr.']), erp=erp, ht=licz(x['H ter.']), ha=licz(x['H ant.']) or 30, m=re.sub(r'\s+', ' ', x['Nazwa stacji']).strip(), tl=t if max(t) >= 2 else None, d=x['Data pozwolenia/decyzji'], p=x['Program'].strip()))
        except (AssertionError, TypeError, ValueError, KeyError): zle += 1
    # stare i nowe pozwolenie na ten sam nadajnik: zostaje nowsze
    l.sort(key=lambda a: a['d'], reverse=True); w = []
    for a in l:
        if not any(b['f'] == a['f'] and b['id'] == a['id'] and odl(a, b) < 2 for b in w): w.append(a)
    # wysokość nad okolicą: teren pod masztem minus typowy teren w promieniu 40 km (z innych nadajników) – góra daje zasięg
    for a in w:
        ok = sorted(b['ht'] for b in w if odl(a, b) < 40 and b['ht'] > 0); baza = statistics.median(ok[:max(1, len(ok) // 2 + 1)]) if ok else a['ht']
        a['h'] = round(min(1500, a['ha'] + max(0, a['ht'] - baza)))
    w.sort(key=lambda a: (a['f'], a['id'], a['lat']))
    if len(w) < 1000 or zle > 60 or len({a['id'] for a in w}) < 80: sys.exit(f'Podejrzany wykaz: {len(w)} nadajników, {zle} nieczytelnych – zostaje poprzedni')
    fm = [[a['f'], a['id'], round(a['lat'], 3), round(a['lon'], 3), round(10 * math.log10(a['erp']), 1), a['h'], a['m'].split(' ul.')[0], ''.join('0123456789abcdefghijklmnopqrstuvwxyz'[min(35, round(v))] for v in a['tl']) if a['tl'] else ''] for a in w]
    print(f'{data}: {len(fm)} nadajników, {len({a["id"] for a in w})} stacji ({len(nowe)} spoza katalogu), nieczytelnych {zle}')
    return {'data': data, 'zrodlo': 'UKE, wykaz pozwoleń radiowych', 'stacje': [nowe[k] for k in sorted(nowe)], 'fm': fm}

if __name__ == '__main__':
    if '--plik' in sys.argv: p = sys.argv[sys.argv.index('--plik') + 1]; b = open(p, 'rb').read(); data = '2026-12-13'
    else:
        m = re.search(r'href="([^"]*ukf_r_(\d{4}-\d\d-\d\d)\.csv)"', pobierz(STRONA).decode('utf-8', 'replace'), re.I)
        if not m: sys.exit('Na stronie UKE nie ma pliku ukf_r – zmienił się układ')
        b = pobierz('https://bip.uke.gov.pl' + m[1]); data = m[2]
    o = zrob(b.decode('utf-8-sig'), data, datetime.date.today().isoformat())
    j = json.dumps(o, ensure_ascii=False, separators=(',', ':')).replace('],[', '],\n[').replace('},{"id"', '},\n{"id"')
    cele = [os.path.join(GL, 'pobierz/nadajniki.json')] + ([os.path.join(GL, 'system/src/main/assets/radio/nadajniki.json')] if '--wbuduj' in sys.argv else [])
    for c in cele: open(c, 'w', encoding='utf-8').write(j)
