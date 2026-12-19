# Opis mapy offline dla X5 System (mapa.json): rozmiar, suma kontrolna, data, liczba kafli, obszar.
import hashlib, json, os, sqlite3, sys, datetime
p = sys.argv[1]
h = hashlib.sha256()
with open(p, 'rb') as f:
    for b in iter(lambda: f.read(1 << 20), b''):
        h.update(b)
db = sqlite3.connect(p)
meta = dict(db.execute('select name, value from metadata').fetchall())
n = db.execute('select count(*) from tiles').fetchone()[0]
print(json.dumps({
    'wersja': datetime.date.today().isoformat(),
    'plik': 'polska.mbtiles',
    'rozmiar': os.path.getsize(p),
    'sha256': h.hexdigest(),
    'kafle': n,
    'zoom': [int(meta.get('minzoom', 14)), int(meta.get('maxzoom', 14))],
    'obszar': meta.get('bounds', ''),
    'zrodlo': '© OpenMapTiles © OpenStreetMap contributors (ODbL)',
}, ensure_ascii=False, indent=1))
