# Jasne wersje teł górnego pasa (motyw jasny): obiekt wycięty z ciemnego zdjęcia i położony na jasnym tle.
import cv2, numpy as np, sys
D = '/home/claude/x5-design/assets/'
BG = np.array([0xF1, 0xEE, 0xEC], np.float32)  # #ECEEF1 w BGR
W, H = 1280, 210
KOLORY = ['miedz', 'bursztyn', 'blekit', 'srebro', 'szmaragd', 'fiolet']
TINT = {'miedz': 0xF7E9DD, 'bursztyn': 0xFFEDD6, 'blekit': 0xE1F1FD, 'srebro': 0xE6E8EB, 'szmaragd': 0xDDF5EC, 'fiolet': 0xECE6FD}

def tlo(kol):
    t = TINT[kol]; tint = np.array([t & 255, (t >> 8) & 255, t >> 16], np.float32)
    x = np.linspace(0, 1, W, dtype=np.float32)[None, :, None]
    y = np.linspace(0, 1, H, dtype=np.float32)[:, None, None]
    # delikatna poświata w kolorze akcentu po prawej, reszta jak tło ekranu
    d = np.sqrt(((x - 0.9) / 0.32) ** 2 + ((y - 0.45) / 1.3) ** 2)
    a = np.clip(1 - d, 0, 1) ** 1.6 * 0.85
    img = BG * (1 - a) + tint * a
    return img

def wklej(baza, obraz, alfa):
    a = alfa[..., None].astype(np.float32)
    return baza * (1 - a) + obraz.astype(np.float32) * a

def cien(alfa, dx, dy, blur, sila):
    s = cv2.GaussianBlur(alfa.astype(np.float32), (0, 0), blur)
    M = np.float32([[1, 0, dx], [0, 1, dy]])
    return cv2.warpAffine(s, M, (W, H)) * sila

def bmw(kol):
    a = cv2.imread(D + f'pas-bmw-{kol}.jpg')
    m = np.zeros((H, W), np.uint8)
    cv2.ellipse(m, ((1166, 100.5), (2 * 82.5, 2 * 73.5), -12), 255, -1, cv2.LINE_AA)
    al = cv2.GaussianBlur(m, (0, 0), 0.8).astype(np.float32) / 255
    img = tlo(kol)
    sh = cien(al, 0, 7, 9, 0.30)
    img = img * (1 - sh[..., None]) + np.array([40, 38, 36], np.float32) * sh[..., None]
    sh2 = cien(al, 0, 2, 2.2, 0.35)
    img = img * (1 - sh2[..., None]) + np.array([30, 28, 26], np.float32) * sh2[..., None]
    return wklej(img, a, al)

def x5(kol):
    a = cv2.imread(D + f'pas-x5-{kol}.jpg')
    g = cv2.GaussianBlur(cv2.cvtColor(a, cv2.COLOR_BGR2GRAY), (0, 0), 1.2).astype(np.float32)
    m = (g > 4.5).astype(np.uint8) * 255
    m[:, :905] = 0
    m = cv2.morphologyEx(m, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9)))
    n, lab, st, _ = cv2.connectedComponentsWithStats(m)
    k = 1 + int(np.argmax(st[1:, cv2.CC_STAT_AREA]))
    m = np.where(lab == k, 255, 0).astype(np.uint8)
    # wypełnij dziury (szyby, cienie w nadkolach)
    cnt, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
    m2 = np.zeros_like(m); cv2.drawContours(m2, cnt, -1, 255, -1)
    m2 = cv2.erode(m2, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (7, 7)))
    m2 = cv2.morphologyEx(m2, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9)))
    al = cv2.GaussianBlur(m2, (0, 0), 1.0).astype(np.float32) / 255
    img = tlo(kol)
    # cień pod autem
    ys, xs = np.nonzero(m2); yb = ys.max(); x0, x1 = xs.min(), xs.max()
    cm = np.zeros((H, W), np.float32)
    cv2.ellipse(cm, (int((x0 + x1) // 2), int(yb - 2)), (int((x1 - x0) * 0.51), 8), 0, 0, 360, 1.0, -1)
    cm = cv2.GaussianBlur(cm, (0, 0), 6) * 0.55
    img = img * (1 - cm[..., None]) + np.array([30, 30, 30], np.float32) * cm[..., None]
    # auto lekko rozjaśnione, żeby nie było czarną plamą
    aa = a.astype(np.float32)
    aa = np.clip(aa * 1.25 + 14, 0, 255)
    return wklej(img, aa, al)

def droga(kol):
    a = cv2.imread(D + f'pas-droga-{kol}.jpg')
    hsv = cv2.cvtColor(a, cv2.COLOR_BGR2HSV).astype(np.float32)
    v = hsv[..., 2]; s = hsv[..., 1]
    al = np.clip((v - 30) / 170, 0, 1) ** 0.9
    al[:, :600] *= np.clip((np.arange(600) - 380) / 220, 0, 1)[None, :]
    al *= np.clip((np.arange(H) - 22) / 14, 0, 1)[:, None]   # bez linii świateł miasta na horyzoncie
    # smugi: kolor zostaje, jasność obniżona tak, by było je widać na jasnym tle
    hsv2 = hsv.copy()
    hsv2[..., 2] = np.where(s > 60, np.clip(v * 0.82, 0, 255), 95)
    hsv2[..., 1] = np.clip(s * 1.1, 0, 255)
    kolor = cv2.cvtColor(hsv2.astype(np.uint8), cv2.COLOR_HSV2BGR)
    img = tlo(kol)
    return wklej(img, kolor, al * 0.92)

if __name__ == '__main__':
    out = sys.argv[1] if len(sys.argv) > 1 else D
    kol = sys.argv[2:] or KOLORY
    for k in kol:
        for nazwa, f in (('bmw', bmw), ('x5', x5), ('droga', droga)):
            cv2.imwrite(out + f'pas-{nazwa}-{k}-jasny.jpg', np.clip(f(k), 0, 255).astype(np.uint8), [cv2.IMWRITE_JPEG_QUALITY, 90])
