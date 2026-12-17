# Generuje zasoby aplikacji X5 System: ikony (vector drawable), czcionki (statyczne wycinki), tła, ikonę aplikacji.
# Uruchomienie: python3 narzedzia/zasoby.py <katalog_grafik>
import os, re, sys, math
from fontTools.ttLib import TTFont
from fontTools.varLib import instancer
from fontTools import subset
import cv2, numpy as np

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, 'system/src/main/res')
AST = os.path.join(ROOT, 'system/src/main/assets')
GRAF = sys.argv[1] if len(sys.argv) > 1 else '/home/claude/x5-design/assets'
FONTY = sys.argv[2] if len(sys.argv) > 2 else '/tmp/fonts'
os.makedirs(os.path.join(RES, 'drawable'), exist_ok=True)
os.makedirs(os.path.join(AST, 'fonty'), exist_ok=True)
os.makedirs(os.path.join(AST, 'tla'), exist_ok=True)

# ---------------- ikony (obrys 24×24, kolor nadawany w kodzie) ----------------
I = {
 'home': '<path d="M3 11l9-7 9 7M5 10v10h14V10"/>',
 'nav': '<path d="M21 3L3 10l7 3 3 7z"/>',
 'music': '<path d="M9 18V5l11-2v13"/><circle cx="6" cy="18" r="3"/><circle cx="17" cy="16" r="3"/>',
 'phone': '<path d="M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"/>',
 'eq': '<path d="M6 4v7M6 15v5M12 4v1M12 9v11M18 4v9M18 17v3"/><circle cx="6" cy="13" r="2"/><circle cx="12" cy="7" r="2"/><circle cx="18" cy="15" r="2"/>',
 'car': '<path d="M3 16v-3l2-5h14l2 5v3z"/><path d="M3 13h18"/><circle cx="7" cy="16.5" r="1.6"/><circle cx="17" cy="16.5" r="1.6"/>',
 'apps': '<rect x="4" y="4" width="6" height="6" rx="1"/><rect x="14" y="4" width="6" height="6" rx="1"/><rect x="4" y="14" width="6" height="6" rx="1"/><rect x="14" y="14" width="6" height="6" rx="1"/>',
 'carplay': '<rect x="3" y="3" width="18" height="18" rx="5"/><path d="M10 8.5l5 3.5-5 3.5z"/>',
 'radio': '<rect x="3" y="8" width="18" height="12" rx="2"/><path d="M7 8l10-4"/><circle cx="15.5" cy="14" r="2.5"/><path d="M6 12h4M6 15.5h4"/>',
 'bt': '<path d="M7 7l10 10-5 5V2l5 5L7 17"/>',
 'wifi': '<path d="M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0"/><path d="M12 19.5h.01"/>',
 'turn': '<path d="M7 20v-8a3 3 0 0 1 3-3h9"/><path d="M15 5l4 4-4 4"/>',
 'warn': '<path d="M12 3l10 18H2z"/><path d="M12 10v5M12 18h.01"/>',
 'snow': '<path d="M12 2v20M3.3 7l17.4 10M3.3 17L20.7 7"/><path d="M9.5 3.5L12 6l2.5-2.5M9.5 20.5L12 18l2.5 2.5"/>',
 'pin': '<path d="M12 21s-7-6.5-7-12a7 7 0 0 1 14 0c0 5.5-7 12-7 12z"/><circle cx="12" cy="9" r="2.5"/>',
 'maps': '<path d="M9 4L3 6v14l6-2 6 2 6-2V4l-6 2z"/><path d="M9 4v14M15 6v14"/>',
 'offline': '<path d="M12 21s-7-6.5-7-12a7 7 0 0 1 14 0c0 5.5-7 12-7 12z"/><path d="M9.5 9h5"/>',
 'spot': '<circle cx="12" cy="12" r="9"/><path d="M7.5 9.5c3-1 6.5-.7 9 .8M8 12.6c2.4-.7 5.2-.4 7.2.8M8.6 15.4c1.8-.4 3.8-.2 5.3.6"/>',
 'yt': '<rect x="2.5" y="5.5" width="19" height="13" rx="4"/><path d="M10 9l5 3-5 3z"/>',
 'dsp': '<path d="M3 12h3l2-6 4 12 3-9 2 3h4"/>',
 'web': '<circle cx="12" cy="12" r="9"/><path d="M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18"/>',
 'cam': '<rect x="3" y="7" width="13" height="10" rx="2"/><path d="M16 10l5-3v10l-5-3"/>',
 'store': '<path d="M5 8h14l-1 12H6z"/><path d="M9 8a3 3 0 0 1 6 0"/>',
 'gear': '<circle cx="12" cy="12" r="3"/><path d="M12 2v3M12 19v3M2 12h3M19 12h3M4.9 4.9l2.1 2.1M17 17l2.1 2.1M4.9 19.1L7 17M17 7l2.1-2.1"/>',
 'sliders': '<path d="M4 7h10M18 7h2M4 17h4M12 17h8"/><circle cx="16" cy="7" r="2"/><circle cx="10" cy="17" r="2"/>',
 'back': '<path d="M9 14L4 9l5-5"/><path d="M4 9h11a5 5 0 0 1 0 10h-3"/>',
 'palette': '<path d="M12 3a9 9 0 0 0 0 18c1.5 0 2-1 2-2s-1-1.5-1-2.5S14 15 15 15h2a4 4 0 0 0 4-4c0-4.4-4-8-9-8z"/><circle cx="7.5" cy="11" r="1.2"/><circle cx="10" cy="7" r="1.2"/><circle cx="15" cy="7.5" r="1.2"/>',
 'wheel': '<circle cx="12" cy="12" r="9"/><circle cx="12" cy="12" r="2.5"/><path d="M3.5 10.5l6.2 1M14.3 11.5l6.2-1M12 14.5V21"/>',
 'info': '<circle cx="12" cy="12" r="9"/><path d="M12 11v6M12 7.5h.01"/>',
 'calendar': '<rect x="3" y="5" width="18" height="16" rx="2"/><path d="M3 10h18M8 3v4M16 3v4"/>',
 'pulse': '<path d="M3 12h4l2-5 4 10 2-5h6"/>',
 'check': '<path d="M5 12.5l4.5 4.5L19 7.5"/>',
 'x': '<path d="M6 6l12 12M18 6L6 18"/>',
 'plus': '<path d="M12 5v14M5 12h14"/>',
 'qr': '<rect x="3" y="3" width="7" height="7" rx="1"/><rect x="14" y="3" width="7" height="7" rx="1"/><rect x="3" y="14" width="7" height="7" rx="1"/><path d="M14 14h3v3h-3zM18 18h3v3h-3zM14 20h2M20 14v2"/>',
}
PELNE = {
 'prev': '<path d="M6 5h2v14H6zM20 5v14L9 12z"/>',
 'pause': '<path d="M7 4h3v16H7zM14 4h3v16h-3z"/>',
 'play': '<path d="M7 4.5v15l13-7.5z"/>',
 'next': '<path d="M16 5h2v14h-2zM4 5v14l11-7z"/>',
}

def circle(cx, cy, r):
    return f'M{cx-r},{cy}a{r},{r} 0 1,0 {2*r},0a{r},{r} 0 1,0 {-2*r},0z'
def rect(x, y, w, h, rx=0):
    if not rx: return f'M{x},{y}h{w}v{h}h{-w}z'
    return (f'M{x+rx},{y}h{w-2*rx}a{rx},{rx} 0 0 1 {rx},{rx}v{h-2*rx}a{rx},{rx} 0 0 1 {-rx},{rx}'
            f'h{-(w-2*rx)}a{rx},{rx} 0 0 1 {-rx},{-rx}v{-(h-2*rx)}a{rx},{rx} 0 0 1 {rx},{-rx}z')
def attrs(el):
    return dict(re.findall(r'([\w-]+)="([^"]*)"', el))
def sciezki(svg):
    out = []
    for el in re.findall(r'<(path|circle|rect)\b([^>]*)/>', svg):
        a = attrs(el[1]); t = el[0]
        if t == 'path': d = a['d']
        elif t == 'circle': d = circle(float(a['cx']), float(a['cy']), float(a['r']))
        else: d = rect(float(a['x']), float(a['y']), float(a['width']), float(a['height']), float(a.get('rx', 0)))
        out.append(d)
    return out

def vector(nazwa, paths, wypelnij=False, sw=1.6):
    body = ''
    for d in paths:
        if wypelnij:
            body += f'  <path android:fillColor="#FFFFFFFF" android:pathData="{d}"/>\n'
        else:
            body += (f'  <path android:fillColor="#00000000" android:strokeColor="#FFFFFFFF" android:strokeWidth="{sw}" '
                     f'android:strokeLineCap="round" android:strokeLineJoin="round" android:pathData="{d}"/>\n')
    xml = ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" '
           'android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n' + body + '</vector>\n')
    open(os.path.join(RES, 'drawable', f'ic_{nazwa}.xml'), 'w').write(xml)

for n, s in I.items(): vector(n, sciezki(s))
for n, s in PELNE.items(): vector(n, sciezki(s), wypelnij=True)

# ikony pogody (kolorowe, bez barwienia w kodzie): viewport 58×48
def pog(nazwa, body):
    xml = ('<?xml version="1.0" encoding="utf-8"?>\n<vector xmlns:android="http://schemas.android.com/apk/res/android" '
           'android:width="58dp" android:height="48dp" android:viewportWidth="58" android:viewportHeight="48">\n' + body + '</vector>\n')
    open(os.path.join(RES, 'drawable', f'pg_{nazwa}.xml'), 'w').write(xml)
SUN = f'<path android:fillColor="#FFF2A45A" android:pathData="{circle(38,16,11)}"/>\n'
SUNBIG = f'<path android:fillColor="#FFF2A45A" android:pathData="{circle(29,24,12)}"/>\n' + ''.join(
    f'<path android:strokeColor="#FFF2A45A" android:strokeWidth="2.4" android:strokeLineCap="round" android:pathData="M{29+17*math.cos(a):.1f},{24+17*math.sin(a):.1f}L{29+21*math.cos(a):.1f},{24+21*math.sin(a):.1f}"/>\n'
    for a in [i*math.pi/4 for i in range(8)])
CLOUD = '<path android:fillColor="#FFC9CDD3" android:pathData="M14 44h30a10 10 0 0 0 0-20 14 14 0 0 0-27 3A9 9 0 0 0 14 44z"/>\n'
CLOUD_UP = '<path android:fillColor="#FFC9CDD3" android:pathData="M14 34h30a10 10 0 0 0 0-20 14 14 0 0 0-27 3A9 9 0 0 0 14 34z"/>\n'
DROPS = ''.join(f'<path android:strokeColor="#FF7FB3E3" android:strokeWidth="2.6" android:strokeLineCap="round" android:pathData="M{x},38l-3,8"/>\n' for x in (20, 30, 40))
FLAKES = ''.join(f'<path android:fillColor="#FFEAF2FA" android:pathData="{circle(x,42,2.4)}"/>\n' for x in (18, 29, 40))
FOG = ''.join(f'<path android:strokeColor="#FFC9CDD3" android:strokeWidth="3" android:strokeLineCap="round" android:pathData="M{a},{y}h{b}"/>\n' for a, y, b in ((8, 16, 40), (12, 26, 38), (6, 36, 42)))
BOLT = '<path android:fillColor="#FFF2C14E" android:pathData="M30 34l-6 10h5l-3 8 9-12h-5l3-6z"/>\n'
MOON = '<path android:fillColor="#FFE8DFC8" android:pathData="M47 1a9 9 0 1 0 9 12a7 7 0 0 1 -9 -12z"/>\n'
pog('slonce', SUNBIG); pog('ksiezyc', '<path android:fillColor="#FFE8DFC8" android:pathData="M30 6a17 17 0 1 0 16 25a14 14 0 0 1 -16 -25z"/>\n')
pog('chmura_slonce', SUN + CLOUD); pog('chmura_ksiezyc', MOON + CLOUD); pog('chmura', CLOUD)
pog('deszcz', CLOUD_UP + DROPS); pog('snieg', CLOUD_UP + FLAKES); pog('mgla', FOG); pog('burza', CLOUD_UP + BOLT)

# ---------------- czcionki ----------------
def instancja(src, wght, dst, tekst=None):
    f = TTFont(src)
    st = instancer.instantiateVariableFont(f, {'wght': wght})
    if tekst:
        opt = subset.Options(); opt.layout_features = ['*']; opt.name_IDs = ['*']
        s = subset.Subsetter(opt); s.populate(text=tekst); s.subset(st)
    st.save(dst)
J = os.path.join(FONTY, 'Jost[wght].ttf'); C = os.path.join(FONTY, 'CormorantGaramond[wght].ttf')
for w in (300, 400, 500, 600):
    instancja(J, w, os.path.join(AST, 'fonty', f'jost{w}.ttf'))
instancja(C, 500, os.path.join(AST, 'fonty', 'cormorant500.ttf'), tekst='0123456789:,.–-− °ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz')

# ---------------- tła i grafiki ----------------
import shutil
for f in os.listdir(GRAF):
    if f.startswith('pas-') or f == 'winyl.jpg':
        shutil.copy(os.path.join(GRAF, f), os.path.join(AST, 'tla', f))

# ikona aplikacji: zaokrąglony kwadrat na przezroczystym tle
ik = cv2.imread(os.path.join(GRAF, 'ikona-1254.png'))
n = ik.shape[0]; m = int(n * 0.03)
ik = ik[m:n - m, m:n - m]
for size, folder in ((48, 'mipmap-mdpi'), (72, 'mipmap-hdpi'), (96, 'mipmap-xhdpi'), (144, 'mipmap-xxhdpi'), (192, 'mipmap-xxxhdpi')):
    im = cv2.resize(ik, (size, size), interpolation=cv2.INTER_AREA)
    mask = np.zeros((size * 4, size * 4), np.uint8)
    r = int(size * 4 * 0.22)
    cv2.rectangle(mask, (r, 0), (size * 4 - r, size * 4), 255, -1); cv2.rectangle(mask, (0, r), (size * 4, size * 4 - r), 255, -1)
    for cx, cy in ((r, r), (size * 4 - r, r), (r, size * 4 - r), (size * 4 - r, size * 4 - r)): cv2.circle(mask, (cx, cy), r, 255, -1, cv2.LINE_AA)
    mask = cv2.resize(mask, (size, size), interpolation=cv2.INTER_AREA)
    out = np.dstack([im, mask])
    os.makedirs(os.path.join(RES, folder), exist_ok=True)
    cv2.imwrite(os.path.join(RES, folder, 'ikona.png'), out)
print('zasoby gotowe')
