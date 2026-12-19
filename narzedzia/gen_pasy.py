# Tła górnego pasa Startu (1280x210) z obrazów wygenerowanych przez właściciela (narzedzia/zrodla, 3:1).
# Każde w 6 kolorach akcentu: bursztynowe światło z obrazu przemalowane na kolor motywu (BMW: niebieskie pola znaczka zostają).
# Uruchom: python3 narzedzia/gen_pasy.py system/src/main/assets/tla/
import cv2, numpy as np, os, sys

Z = os.path.join(os.path.dirname(os.path.abspath(__file__)), 'zrodla') + '/'
W, H = 1280, 210
KOLORY = ['miedz', 'bursztyn', 'blekit', 'srebro', 'szmaragd', 'fiolet']
# akcent ciemnego motywu (to samo światło w obu motywach): odcień OpenCV 0..180, mnożnik nasycenia, mnożnik jasności
AKCENT = {'miedz': (12, 0.72, 0.97), 'bursztyn': (None, 1, 1), 'blekit': (101, 0.95, 1.0),
          'srebro': (0, 0.06, 1.04), 'szmaragd': (80, 0.95, 0.96), 'fiolet': (127, 0.72, 1.02)}
TLO_JASNE = np.array([0xF1, 0xEE, 0xEC], np.float32)   # #ECEEF1 (BGR)
TLO_CIEMNE = np.array([0x0A, 0x08, 0x07], np.float32)  # #07080A


def rozjasnij(a, zrodlo_tla, cel=TLO_JASNE):
    """Tło studia na jasność tła ekranu; ciemne auto/maska zostają bez zmian."""
    a = a.astype(np.float32)
    s = np.maximum(zrodlo_tla, 1)
    w = np.clip((a / s - 0.35) / 0.65, 0, 1)
    w = w * w * (3 - 2 * w)
    out = a * (1 + (cel / s - 1) * w)
    return np.clip(out, 0, 255)


def plotno(a, skala, ox, oy, tlo):
    """Obraz w skali, przesunięty o (ox, oy), na płótnie 1280x210 wypełnionym kolorem tła; lewa krawędź zmiękczona."""
    b = cv2.resize(a, None, fx=skala, fy=skala, interpolation=cv2.INTER_AREA).astype(np.float32)
    c = np.empty((H, W, 3), np.float32); c[:] = tlo
    m = np.zeros((H, W), np.float32)
    x0, y0 = max(0, ox), max(0, oy)
    x1, y1 = min(W, ox + b.shape[1]), min(H, oy + b.shape[0])
    c[y0:y1, x0:x1] = b[y0 - oy:y1 - oy, x0 - ox:x1 - ox]
    m[y0:y1, x0:x1] = 1
    if ox > 0:   # 60 px przejścia z tła w obraz
        r = np.clip((np.arange(W) - ox) / 60.0, 0, 1)[None, :]
        m = m * r
    return c * m[..., None] + tlo * (1 - m[..., None])


def przemaluj(img, kol, maska_y=None):
    h, s, v = AKCENT[kol]
    if h is None:
        return img
    hsv = cv2.cvtColor(np.clip(img, 0, 255).astype(np.uint8), cv2.COLOR_BGR2HSV).astype(np.float32)
    H_, S_, V_ = hsv[..., 0], hsv[..., 1], hsv[..., 2]
    # bursztyn / pomarańcz: odcień 6..32, wyraźne nasycenie
    d = np.minimum(np.abs(H_ - 18), 180 - np.abs(H_ - 18))
    w = np.clip((15 - d) / 6, 0, 1) * np.clip((S_ - 45) / 50, 0, 1) * np.clip((V_ - 35) / 40, 0, 1)
    if maska_y is not None:
        w = w * maska_y[:, None]
    nowy = hsv.copy()
    nowy[..., 0] = h
    nowy[..., 1] = np.clip(S_ * s, 0, 255)
    nowy[..., 2] = np.clip(V_ * v, 0, 255)
    rgb = cv2.cvtColor(nowy.astype(np.uint8), cv2.COLOR_HSV2BGR).astype(np.float32)
    return img * (1 - w[..., None]) + rgb * w[..., None]


def tlo_zrodla(a):
    return np.median(a[60:660, 20:200].reshape(-1, 3), axis=0).astype(np.float32)


def x5():
    a = cv2.imread(Z + 'pas-x5-jasny.jpg')
    a = rozjasnij(a, tlo_zrodla(a))
    # auto: x 1046–2144, y 176–603 (z cieniem) → wysokość ~172 px, prawa krawędź przy 1262
    sk = 172 / 427
    return plotno(a, sk, W - int(a.shape[1] * sk), int(round(8 - 176 * sk)), TLO_JASNE), None


def droga():
    a = cv2.imread(Z + 'pas-droga-jasny.jpg')
    a = rozjasnij(a, tlo_zrodla(a))
    sk = W / a.shape[1]
    oy = -175
    img = plotno(a, sk, 0, oy, TLO_JASNE)
    # przemalowujemy tylko smugi na drodze (pod horyzontem), wschód słońca zostaje naturalny
    y = np.arange(H)
    pod = np.clip((y - (372 * sk + oy)) / 10, 0, 1)
    return img, pod


def bmw(jasny):
    a = cv2.imread(Z + ('pas-bmw-jasny.jpg' if jasny else 'pas-bmw-ciemny.jpg'))
    tlo = TLO_JASNE if jasny else TLO_CIEMNE
    if jasny:
        a = rozjasnij(a, tlo_zrodla(a))
    # znaczek: środek ~(1695, 315), wysokość pierścienia ~305 px → ~158 px, środek w (1150, 96)
    sk = 158 / 305
    img = plotno(a, sk, int(round(1160 - 1695 * sk)), int(round(96 - 315 * sk)), tlo)
    # lewa krawędź maski łagodnie znika w tle przed x≈930, żeby tekst pogody na Starcie stał na czystym tle
    r = np.clip((np.arange(W) - 700) / 230.0, 0, 1)
    r = (r * r * (3 - 2 * r))[None, :, None]
    return img * r + tlo * (1 - r), None


if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else 'system/src/main/assets/tla/'
    zadania = {'x5-jasny': x5, 'droga-jasny': droga, 'bmw-jasny': lambda: bmw(True), 'bmw': lambda: bmw(False)}
    for nazwa, f in zadania.items():
        img, maska = f()
        typ, *jas = nazwa.split('-')
        for k in KOLORY:
            plik = f'pas-{typ}-{k}' + ('-jasny' if jas else '') + '.jpg'
            cv2.imwrite(os.path.join(out, plik), np.clip(przemaluj(img, k, maska), 0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 90])
            print(plik)
