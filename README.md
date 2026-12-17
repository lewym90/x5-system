# X5 System

## ⬇️ [POBIERZ X5 SYSTEM (stuknij tutaj)](https://github.com/lewym90/x5-system/raw/main/pobierz/x5-system.apk)

Własny system na ekran radia z Androidem w BMW X5 (E53): Start z zegarem, pogodą i stanem drogi, planem z Kalendarza, mapą i muzyką z iPhone'a; Aplikacje; Ustawienia (motyw jasny/ciemny/automatyczny, 6 kolorów, tło górnego pasa); przyciski kierownicy; wbudowana diagnostyka (Zwiad 2).

Działa jak zwykła aplikacja (nie zastępuje ekranu fabrycznego). Radio, telefon, korektor i informacje o aucie otwierają aplikacje producenta.

**Wersja 1.2:** mapa na kafelkach Esri (CARTO wymaga już klucza), stuknięcie mapy i przycisk głosowy otwierają CarPlay, Radio FM / DAB+ widać na karcie muzyki, źródła muzyki zawsze na ekranie Muzyka, jasny górny pas w jasnym motywie, „Żywe niebo” według prawdziwego wschodu i zachodu słońca, przyciski kierownicy przejmowane przed radiem, prowadzony „Test w aucie” krok po kroku, strona w radiu na porcie 8771.

**Wersja 1.3:** stuknięcie mapy na Starcie i przycisk głosowy otwierają nawigację (OsmAnd, HERE WeGo albo Mapy Google – do wyboru w Ustawieniach → Nawigacja); gdy prowadzi, w kafelku mapy widać strzałkę, odległość do manewru, ulicę i czas dojazdu. Przycisk „Do domu” na dole. CarPlay i Mapy Google przeniesione do Aplikacji. Nad aplikacjami otwartymi z X5 System (nawigacja, radio…) jest okrągły przycisk „X5” – stuknięcie wraca na Start, można go przeciągnąć. Test w aucie bez kroków CarPlay i telefonu, z krokiem Nawigacja.

**Wersja 1.3.1:** czytelniejsze instrukcje w teście w aucie – ponumerowane kroki, wyróżnione przyciski do stuknięcia, odliczanie przy czekaniu, prostsze pytania.

---

## X5 Zwiad (poprzednia aplikacja diagnostyczna – można ją odinstalować)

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
