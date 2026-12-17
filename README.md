# X5 System

## ⬇️ [POBIERZ X5 SYSTEM (stuknij tutaj)](https://github.com/lewym90/x5-system/raw/main/pobierz/x5-system.apk)

Własny system na ekran radia z Androidem w BMW X5 (E53): Start z zegarem, pogodą i stanem drogi, planem z Kalendarza, mapą i muzyką z iPhone'a; Aplikacje; Ustawienia (motyw jasny/ciemny/automatyczny, 6 kolorów, tło górnego pasa); przyciski kierownicy; wbudowana diagnostyka (Zwiad 2).

Wersja 1.0 działa jak zwykła aplikacja (nie zastępuje ekranu fabrycznego). Radio, telefon, korektor i informacje o aucie otwierają aplikacje producenta.

---

## X5 Zwiad (poprzednia aplikacja diagnostyczna)

[Pobierz X5 Zwiad](https://github.com/lewym90/x5-system/raw/main/pobierz/x5-zwiad.apk)


Sprawdza radio i przygotowuje raport. **Niczego nie zmienia w systemie**, nie ustawia się jako ekran główny, można ją potem usunąć.

**Pobranie na radiu:** w przeglądarce radia wpisz

`github.com/lewym90/x5-system/raw/main/pobierz/x5-zwiad.apk`

Co sprawdza:
1. **Raport radia** – prawdziwa wersja Androida, pamięć, procesor, ekran, dźwięk, aplikacje producenta i ich komunikaty.
2. **Przyciski kierownicy** – co dociera do Androida po naciśnięciu każdego przycisku.
3. **Muzyka z telefonu** – czy da się odczytać tytuł/wykonawcę z muzyki z iPhone'a przez Bluetooth i sterować nią.
4. **Wyślij raport** – raport idzie tylko z radia do iPhone'a w sieci lokalnej (hotspot), nie do internetu.

Budowanie: `gradle :zwiad:assembleRelease` (klucz podpisu poza repozytorium).
