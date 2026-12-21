# X5 System

## ⬇️ [POBIERZ X5 SYSTEM 1.11.2 (stuknij tutaj)](https://github.com/lewym90/x5-system/raw/main/pobierz/x5-system.apk)

**Aktualna wersja: 1.11.2** (21.12.2026). Numer wersji widać w X5 System: Ustawienia → System. Od 1.10 kolejne wersje instalują się jednym stuknięciem w pigułkę „Nowa wersja” na ekranie.

**Mapa Polski bez internetu:** [wydanie „mapa-polska”](https://github.com/lewym90/x5-system/releases/tag/mapa-polska) – pobierasz ją w X5 System: Ustawienia → Mapa → Mapa Polski w radiu → Pobierz (ok. 0,9 GB, najlepiej przez Wi-Fi). GitHub odświeża ją co miesiąc.

Własny system na ekran radia z Androidem w BMW X5 (E53): Start z zegarem, pogodą i stanem drogi, planem z Kalendarza, mapą i muzyką z iPhone'a; Aplikacje; Ustawienia (motyw jasny/ciemny/automatyczny, 6 kolorów, tło górnego pasa); przyciski kierownicy; wbudowana diagnostyka (Zwiad 2).

Działa jak zwykła aplikacja (nie zastępuje ekranu fabrycznego). Radio, telefon, korektor i informacje o aucie otwierają aplikacje producenta.

**Wersja 1.2:** mapa na kafelkach Esri (CARTO wymaga już klucza), stuknięcie mapy i przycisk głosowy otwierają CarPlay, Radio FM / DAB+ widać na karcie muzyki, źródła muzyki zawsze na ekranie Muzyka, jasny górny pas w jasnym motywie, „Żywe niebo” według prawdziwego wschodu i zachodu słońca, przyciski kierownicy przejmowane przed radiem, prowadzony „Test w aucie” krok po kroku, strona w radiu na porcie 8771.

**Wersja 1.3:** stuknięcie mapy na Starcie i przycisk głosowy otwierają nawigację (OsmAnd, HERE WeGo albo Mapy Google – do wyboru w Ustawieniach → Nawigacja); gdy prowadzi, w kafelku mapy widać strzałkę, odległość do manewru, ulicę i czas dojazdu. Przycisk „Do domu” na dole. CarPlay i Mapy Google przeniesione do Aplikacji. Nad aplikacjami otwartymi z X5 System (nawigacja, radio…) jest okrągły przycisk „X5” – stuknięcie wraca na Start, można go przeciągnąć. Test w aucie bez kroków CarPlay i telefonu, z krokiem Nawigacja.

**Wersja 1.3.1:** czytelniejsze instrukcje w teście w aucie – ponumerowane kroki, wyróżnione przyciski do stuknięcia, odliczanie przy czekaniu, prostsze pytania.

**Wersja 1.4:** Twoja nawigacja (lewym90.github.io/nawigacja) wbudowana w X5 System – stuknięcie mapy na Starcie ją otwiera, okrągłe „X5” w prawym górnym rogu wraca na Start, a nawigacja dalej prowadzi i mówi pod spodem. Na kafelku mapy strzałka, odległość, opis manewru, przyjazd i linia trasy. „Do domu” prowadzi Twoją nawigacją. Nowe „Żywe niebo”: wyraźne, w kolorze motywu, słońce i księżyc według pory dnia, chmury, deszcz i śnieg według pogody. Ustawienia → Diagnostyka → „Sprawdź nawigację”.

**Wersja 1.4.1:** nowe tła górnego pasa (X5 z boku, droga o świcie, znak BMW na masce) w jasnym motywie i nowy znak BMW w ciemnym, w 6 kolorach.

**Wersja 1.4.2:** dopracowany wygląd: ekran Muzyka na cały ekran (duża okładka, tytuł i wykonawca w całości, duże przyciski poprzedni/następny), karta muzyki na Starcie z pełnym tytułem, Ustawienia → Wygląd na całą szerokość.

**Wersja 1.4.3:** mapa Polski bez internetu na kafelku mapy na Starcie – pozycja i okolica widać bez zasięgu (ulice z nazwami, budynki, lasy, woda, tory). Poza Polską mapa dalej z internetu.

**Wersja 1.5:** głos nawigacji już nie wyłącza radia ani muzyki z iPhone'a – na czas komunikatu muzyka się ścisza, a jeśli mimo to stanie, X5 System sam włącza ją z powrotem (Ustawienia → Nawigacja → „Głos nawigacji a muzyka”: ściszaj / zatrzymaj i wznów / mów na muzykę, przycisk „Posłuchaj”). Nawigacja płynniejsza: na radiu jakość „Radio” (ok. 5 razy więcej klatek w pomiarze). Mapa na Starcie obraca się w kierunku jazdy – droga przed autem zawsze u góry, płynny obrót i przesuw, nazwy ulic zawsze czytelne; kompas usunięty. Ustawienia przewijają się palcem.

**Wersja 1.11.2:** bez podłączonej kamery cofania radio po wrzuceniu wstecznego zasłaniało cały ekran napisem o braku urządzenia i nie dało się z niego wyjść do zmiany biegu. X5 zamyka teraz ten pusty ekran: zatrzymuje usługę kamery radia (com.imotor.backcar.RVCService) zaraz po sygnale wstecznego, gdy jej okno pokaże się na ekranie, po starcie radia i po starcie X5. Blokada jest domyślnie włączona; wyłączysz ją w Ustawieniach → Samochód → „Kamera cofania” (np. gdy podłączysz kamerę – radio uruchomi swoją usługę najpóźniej przy następnym odpaleniu). Raport diagnostyki ma sekcję „KAMERA COFANIA – BLOKADA”.

**Wersja 1.11.1:** „Sprawdź możliwości radia” – osobny test krok po kroku (Ustawienia → Do zrobienia albo Diagnostyka), około 10 minut w aucie. Sprawdza, co radio potrafi, zanim X5 zacznie się sam pokazywać po odpaleniu: (1) bez dotykania – czy da się zmienić ekran główny, zgodę na pokazywanie się z tła, czy radio usypia, internet, internet przez Bluetooth (PAN), czy moduł auta (CAN) odpowiada, jasność, zegar a GPS, kamera cofania; (2) zgaś i odpal z X5 na ekranie – czy radio się wyłącza, czy zasypia, jakie sygnały wysyła przy starcie i po ilu sekundach są Bluetooth, GPS, Wi-Fi i internet; (3) czy X5 umie sam wrócić na ekran z tła; (4) zgaś i odpal z ekranem radia – X5 po starcie radia sam próbuje się pokazać (6 prób w ciągu 40 s); (5) wsteczny bieg i (6) światła, drzwi, kierunkowskaz – co radio wtedy zauważa (komunikaty, ustawienia, właściwości systemu, okna). Nagrywa usługa w tle, także w czasie snu radia; po zaśnięciu albo restarcie radia test wraca w to samo miejsce. Na końcu kod do raportu dla Claude (z podsumowaniem na górze). Niczego w radiu nie zmienia. Usługa w tle słucha też sygnałów budzenia radia (pod przyszłe „X5 po odpaleniu”), a zwykły raport diagnostyki ma sekcję „Możliwości radia”.

**Wersja 1.11:** dwie ikonki przy zegarze na każdym ekranie i w każdym wyglądzie: **Wi-Fi** (czy radio ma internet; stuknięcie otwiera okienko Wi-Fi Androida – łączenie z hotspotem iPhone'a; przekreślone = brak internetu) i **teczka** – jazda służbowa. Stukasz teczkę, gdy jedziesz służbowo: świeci się w kolorze akcentu, a radio zapisuje trasę i kilometry z GPS – **bez internetu**. Koniec: drugie stuknięcie („Zakończ jazdę”) albo zgaszenie auta (koniec w miejscu, gdzie auto ostatni raz jechało). Radio o nic samo nie pyta. Zapisują się tylko jazdy służbowe. Cel i adres docelowy radio bierze z Kalendarza (wpis, na który jechałeś), „Dom” z Ustawień, nazwę ulicy z mapy Polski w radiu; plan Kalendarza jest teraz zapisany w radiu i działa bez internetu. Ustawienia → Kilometrówka: miesiąc z podsumowaniem, lista jazd (stuknięcie = cel wyjazdu), numer rejestracyjny, kierowca, stan licznika i „Na telefon” – kody QR do **Dziennika Auta** (lewym90.github.io/dziennik_auta → Kilometrówka → Skanuj z radia): kilka kodów zmienia się samo, Dziennik je zbiera, dopisuje miejscowość i numer domu z OpenStreetMap i robi ewidencję przebiegu do PDF i CSV. Serwer X5 nie jest już do kilometrówki potrzebny (bez niego radio nie zbiera punktów – wcześniej plik rósł bez końca). Raport diagnostyki ma sekcję „Wi-Fi i internet” z tym, po ilu sekundach od włączenia radia pojawił się internet.

**Wersja 1.10.1:** uporządkowane Ustawienia. Po lewej 10 dużych kafelków tematów, na pierwszym „Do zrobienia” – lista tylko tego, co jeszcze trzeba ustawić, po kolei, każde z jednym przyciskiem (zgody, mapa Polski, fotoradary i głos, Kalendarz, SMS-y, dom…); gotowe punkty same znikają, a liczba na kafelku mówi, ile zostało (zielony ✓ = wszystko gotowe). Tematy: Wygląd; Mapa (mapa Polski w radiu, wybór nawigacji, dom, głos nawigacji a muzyka); Fotoradary (ostrzeżenia, dane, lektor, „Posłuchaj”, jak zgłosić); Kalendarz; Telefon (kontakty i dzwonienie, SMS-y, czytanie na głos); Samochód (przyciski kierownicy, przejściówka OBD, ekrany auta); Kilometrówka (Serwer X5); System (aktualizacja, zgody, źródła muzyki, ustawienia radia); Diagnostyka. Każdy wiersz ma ten sam układ: co to jest, stan (zielony – gotowe, bursztynowy – do zrobienia, szary – informacja) i jeden przycisk; przycisk rzeczy do zrobienia jest wyróżniony. Długie sekcje przewijają się palcem.

**Wersja 1.10:** fotoradary, odcinkowe pomiary i kamery na czerwonym – także bez prowadzenia i bez internetu. Dane te same co w nawigacji (oficjalne GITD/CANARD z najnowszego wykazu, OpenStreetMap, własne poprawki i fotoradary zgłoszone z radia); pobierają się razem z mapą bez internetu i odświeżają co dobę, gdy radio ma internet. Radio patrzy na drogę przed autem z mapy w radiu (bez mapy – na kierunek jazdy), więc nie ostrzega o fotoradarach na bocznych i równoległych ulicach. Gong i lektor (Marek albo Zofia, jak w nawigacji – nagrania pobierane raz, potem działają bez internetu): „Uwaga, fotoradar. Ograniczenie do siedemdziesięciu”, a gdy jedziesz za szybko – „Zwolnij!”. Odcinkowy pomiar: ile zostało, Twoja średnia i do ilu zwolnić, gdy średnia za wysoka; na końcu wynik. Kamera na czerwonym – sama pigułka, bez dźwięku. Znaki fotoradarów, kamer i odcinkowych na mapie Startu. Przytrzymanie palca na mapie zgłasza fotoradar w miejscu auta (stuknięcie pigułki cofa). Muzyka i radio na czas komunikatu tylko się ściszają. Ustawienia → Fotoradary (od 1.10.1): stan bazy, „Pobierz najnowsze”, włącz/wyłącz, lektor. Do tego: aktualizacja jednym stuknięciem; Serwer X5 na Twoim serwerze (kilometrówka z wydrukiem dla księgowej, „gdzie zaparkowałem” na WhatsAppie, raporty z testu i zwiad radia prosto na serwer); SMS-y z iPhone'a na ekranie i czytane na głos; „Zadzwoń” przy wpisie Kalendarza z numerem klienta; tytuły z YouTube bez „(Official Video)” i z wykonawcą zamiast nazwy kanału; test Bluetooth pod przejściówkę OBD (Test w aucie → Telefon i Ustawienia → System).

**Wersja 1.9.1:** wszystkie ekrany sprawdzone na skrajnych danych (bardzo długie tytuły i wykonawcy, długie wpisy Kalendarza i adresy, 142 km/h z ograniczeniem 120, 6 pasów, ostrzeżenie pogodowe, pusto zaraz po uruchomieniu) w 6 wyglądach, jasnych i ciemnych. Napisy, które się nie mieszczą, zmniejszają litery zamiast „…” (przyjazd, kilometry, czas jazdy, linia innej nawigacji, pogoda). Tytuły na Starcie bez dopisków typu „– Remastered 2011” i „(Radio Edit)” (pełny tytuł na ekranie Muzyka), czas jazdy „13 h 47 min” zamiast „13 godz. 47 min”, długie nagrania jako „1:06:39”. Poprawki: „Prowadź” w karcie Kalendarza już się nie ucina przy długim wpisie; w Mapie w tle zegar z Kalendarzem nie wchodzą na prędkość; w Obecnym pogoda nie wchodzi na znak BMW, a karta Kalendarza nie wychodzi za dół; w Ceramice temperatura u góry zawsze w całości, bez podwójnego „Dokąd jedziemy?”; Radio FM bez podwójnej nazwy; przed pobraniem pogody nie ma zastępczej ikony; w Teście w aucie przycisk „Dalej” czytelny w Nastroju, Szybie i Mapie w tle, a w pytaniu o wygląd jest Ceramika. Lżej dla radia: trasa i auto w Ceramice bez rozmywanych cieni w każdej klatce, strzałki manewrów i dopasowane napisy liczone raz, okładka szukana raz na utwór.

**Wersja 1.9:** szósty wygląd do wyboru w Ustawieniach → Wygląd: „Ceramika” – matowa ceramika (jasna albo grafitowa) z jednym miedzianym akcentem; karty i przyciski unoszą się nad tłem na miękkich cieniach. Start: po lewej manewr (miedziana strzałka, odległość, ulica, pasy ruchu, przyjazd, czas i kilometry), a bez prowadzenia najbliższy wpis z Kalendarza z „Prowadź” i ulubione cele z odległością; w środku mapa w zagłębieniu z bryłami budynków, drzewami w parkach i miedzianą trasą; po prawej prędkość z ograniczeniem (bez ograniczenia – pogoda) i muzyka z falą postępu. Dok to jedna listwa z miedzianym „Do domu”. Muzyka, Telefon, Aplikacje, Ustawienia, karta Kalendarza i okna Telefonu też w tym wyglądzie, jasne i ciemne. Czcionka Inter.

**Wersja 1.8.1:** nowy Test w aucie (Ustawienia → Diagnostyka → „Rozpocznij test”) – jeden przejazd, około 10 minut: zgody (z dzwonieniem), sprawdzanie radia, Kalendarz (podłączenie kodem QR, ekran sam pokazuje, gdy plan przyjdzie), źródła muzyki bez aplikacji producenta (przy każdym „Włącz” i „Słychać / Cisza”, X5 pokazuje, który sposób zadziałał), Telefon (ile kontaktów i połączeń widzi, próbne połączenie), moja nawigacja (z pytaniem o pasy ruchu) i trzy pytania o wygląd. Przyciski kierownicy sprawdzasz osobno w Ustawieniach → Kierownica.

**Wersja 1.8:** cała aplikacja idzie za wyglądem wybranym w Ustawieniach → Wygląd: Muzyka, Telefon, Aplikacje, Ustawienia i okna mają tło, karty, przyciski, czcionki i dok tego wyglądu (Mapa w tle – mapa za szkłem; Zegary X5 – chrom, klawisze z pomarańczowym podświetleniem, okładka w tarczy; Nastrój – barwy okładki w tle; Szyba – droga za szybą), jasne i ciemne. Nowy ekran Telefon (kafelek „Telefon” w doku): ostatnie połączenia, kontakty z iPhone'a z częstymi na górze, szukanie i alfabet, klawiatura; po stuknięciu kontaktu 2 s na „Anuluj”, potem dzwoni przez iPhone'a. Pasy ruchu przy manewrze na Starcie we wszystkich wyglądach (z mojej nawigacji 0.39.0). Źródła muzyki (iPhone, Radio FM, DAB+, Spotify) włączają się bez otwierania aplikacji producenta – X5 próbuje po kolei: odtwarzacz, usługę muzyczną, przycisk „graj”, a dopiero na końcu otwiera aplikację producenta na chwilę (można wyłączyć w Ustawieniach → System); to, co zadziałało, zapamiętuje i zapisuje w raporcie. Ustawienia → Samochód pokazuje tylko ekrany auta, które są w radiu.

**Wersja 1.7:** w doku zamiast „Samochód” jest „Kalendarz” (we wszystkich wyglądach i na pozostałych ekranach). Otwiera kartę z planem: po lewej najbliższy wpis (duża godzina, ile zostało, miejsce i „Prowadź”), po prawej kolejne wpisy dzień po dniu, przy każdym z adresem strzałka do nawigacji. Karta ma wygląd dopasowany do wybranego Startu (Obecny, Mapa w tle, Zegary X5 z tarczą czasu, Nastrój, Szyba), jasny i ciemny. Zamykasz ją ✕, stuknięciem obok, drugim stuknięciem w „Kalendarz” albo Wstecz; sama znika, gdy nawigacja zaczyna prowadzić. Stuknięcie wpisu z Kalendarza na Starcie też ją otwiera. „Samochód” (informacje o aucie producenta radia) jest teraz w Ustawieniach → Samochód.

**Wersja 1.6.1:** nowe wyglądy Startu (Mapa w tle, Zegary X5, Nastrój, Szyba) mają też wersję jasną i słuchają ustawienia Motyw (jasny, ciemny, automatyczny), tak jak obecny Start. Podglądy w Ustawieniach → Wygląd pokazują wersję dla bieżącego motywu.

**Wersja 1.6:** pięć wyglądów Startu do wyboru w Ustawieniach → Wygląd: Obecny, Mapa w tle (cały ekran to mapa w kierunku jazdy, panele nad nią), Zegary X5 (chromowany prędkościomierz i tarcza muzyki z okładką, mapa w ramce, klawisze z pomarańczowym podświetleniem), Nastrój (tło w kolorach okładki tego, co gra) i Szyba (droga w perspektywie ze świecącą linią skrętu, jak wyświetlacz na szybie). Każdy sam przechodzi na widok z manewrem, gdy nawigacja prowadzi, i wraca po prowadzeniu. Bez prowadzenia: najbliższy wpis z Kalendarza z „Prowadź”, „Dokąd jedziemy?” i ostatnie cele, prędkość z ograniczeniem. Poprawka: zegar na Starcie nie ucina się przy szerokich godzinach (np. 22:44).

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

## Serwer X5 (od 1.10, na własnym serwerze)

Kilometrówka, „gdzie zaparkowałem”, raporty z radia i zgłoszone fotoradary. Python 3 bez dodatkowych bibliotek, SQLite, za Caddy pod `/x5-api` (obok Gońca i innych aplikacji – niczego im nie zmienia). Fotoradary NIE wymagają serwera.

1. `sudo git clone https://github.com/lewym90/x5-system /opt/x5/zrodlo`
2. `sudo bash /opt/x5/zrodlo/serwer/install.sh` – na końcu pokazuje 6 cyfr do radia.
3. Radio: Ustawienia → Kilometrówka → Serwer X5 (opcjonalnie) → Wpisz kod.

Polecenia: `sudo x5 stan`, `sudo x5 paruj`, `sudo x5 link`, `sudo x5 zgloszenia`, `sudo x5 goniec`, `sudo x5 github`, `sudo x5 dziennik`, `sudo x5 aktualizuj`. Testy: `cd serwer && python3 -m unittest`.
