# Projektowanie elektrowni

Zakładka „Elektrownia” mówi, ile prądu potrzebuje fabryka z wgranego zapisu gry, i układa elektrownię tej wielkości
do wklejenia w grze. Bez zapisu można wpisać moc ręcznie.

## Ile prądu potrzebuje fabryka

Zapis czyta ten sam mod co przy ocenie świata ([ocena-swiata.md](ocena-swiata.md)).

- **Potrzebuje**: suma mocy wszystkich podłączonych budynków z ich modułami i beaconami, gdy pracują naraz.
- Wieżyczki laserowe, roboporty i podajniki biorą prąd zrywami. Dla nich liczy się najwyższy pobór z ostatniej godziny
  przed zapisem, bo suma ich mocy byłaby kilka razy za duża. Zmierzone w grze: 240 podajników przy maszynach pracujących
  bez przerwy brało 20% swojej mocy, więc to jest najmniejsza przyjmowana wartość. Gdy w sieci brakuje prądu, pobór
  podajników jest powiększany o tyle, o ile były spowolnione.
- **Masz w elektrowniach**: średnia moc przez całą dobę. Panel daje średnio 70% swojej mocy (na Nauvis).
- Światy wgrane przed tą funkcją nie mają spisu budynków. Dla nich liczone są maszyny z danych gry, a reszta z poboru
  podczas obserwacji, i strona o tym mówi.

„Dołóż do tego, co mam” to cała potrzeba z zapasem minus moc obecnych elektrowni. „Zastąp wszystko” to cała potrzeba z zapasem.

## Układy

| Źródło | Układ |
| --- | --- |
| Para z kotłów | taśma z paliwem w środku, po obu stronach boilery i po 2 silniki; woda z lewej |
| Reaktory nuklearne | 1, 2 lub 4 reaktory, wymienniki na podwójnej linii rur cieplnych, po 2 turbiny; ogniwa ze skrzyń |
| Wieże grzewcze | jak wyżej, z 2-8 wieżami i taśmą z paliwem |
| Para z kwasu | Vulcanus: chemical plant i turbiny; kwas rurą, kalcyt taśmą |
| Panele | rzędy paneli i akumulatorów w proporcji dla długości dnia i nasłonecznienia planety |
| Pioruny | siatka kolektorów lub piorunochronów, między nimi akumulatory |
| Fuzja | 2 reaktory, 8 generatorów i 2 cryogenic planty chłodzące fluoroketon |

Większa elektrownia to kilka takich samych bloków. Powyżej 15 000 budynków blueprint wkleja się kilka razy.

- Paliwo podają podajniki na paliwo, jeśli nadążą, więc elektrownia rusza też w sieci bez prądu. Gdy nie nadążą albo
  źródło potrzebuje prądu na start, strona każe podłączyć ją do działającej sieci.
- Moc jest podana po odjęciu własnego zużycia.
- Kolektory piorunów stoją gęściej, niż wynika z ich zasięgu przyciągania. Przy rzadszych pioruny niszczyły budynki
  pomiędzy nimi. Pojedynczy kolektor czekał czasem na piorun dłużej, niż starczało akumulatorów, dlatego najmniejsza
  elektrownia ma 2 kolektory albo 9 piorunochronów, a na słabsze burze jest 35% zapasu. Panele mają 3% zapasu na świt.

Każdy układ wklejono do prawdziwego Factorio 2.1.28, a parę z kotłów, panele i reaktory także do 1.1.110. Pod
obciążeniem 99,7% obiecanej mocy zasilanie było pełne przez cały pomiar.

## Elektrownia wraz z fabryką

W eksporcie całej fabryki z planu zaznacz „Połącz elektrownię z fabryką”. Nie jest to osobna strona
książki: elektrownia, produkcja, przewody i drogi transportu tworzą jeden układ na siatce. Jeśli trzeba
podzielić duży blueprint na kwadraty, pozostają one częściami tego samego układu.

- Reaktory otrzymują ogniwa z produkcji taśmami, nie wymagają ręcznego napełniania skrzyń. Każdy podajnik
  paliwa ma własną końcówkę taśmy, a para reaktorów w rzędzie otrzymuje osobne gałęzie rozdzielacza.
  Dzięki temu nawet pierwsza, niewielka partia ogniw nie przejedzie poza zasięg podajników. W nowym
  planie z elektrownią nuklearną kalkulator sam dodaje przerób zużytych ogniw. Liczba wirówek wystarcza
  również przy ciągłym spalaniu paliwa we wszystkich fizycznie zbudowanych reaktorach.
- Zużyte ogniwa wracają taśmami od reaktorów do wirówek. Odzyskany U-238 ma pierwszeństwo na
  połączeniach taśm do produkcji ogniw. Niezamówiona w celach produkcyjnych nadwyżka trafia do opisanej
  skrzyni w bloku atomowym, w pierwszej kolejności przy reaktorach — nie na zewnętrzne wyjście fabryki.
  Generator planuje połączone podajnikami skrzynie na 20 godzin nadwyżek. Dla U-238 próbuje zmieścić
  od 3 do 16 skrzyń. Jeśli trafi na przeszkodę, sprawdza inne trasy w promieniu 12 pól od pierwszej
  skrzyni. Po sprawdzeniu maksymalnie 512 kolejnych położeń zachowuje najdłuższy znaleziony układ.
  Ostrzeżenie podaje rzeczywistą pojemność. Gdy zapas wystarczy na krócej niż 20 godzin, podaje też
  szacowany czas zapełnienia pustych skrzyń przy stałym dopływie nadwyżki. Bez stałej nadwyżki
  nie da się przewidzieć tego czasu. Sprawdzaj stan skrzyń po rozruchu, bo losowe nadwyżki mogą
  zapełnić magazyn i zatrzymać przerób.
- Wzbogacanie Kovarexa jest domyślną częścią obiegu atomowego. Pierwsza wirówka zbiera 40 szt. U-235
  ze zwykłego przetwarzania rudy. Gdy układ zawiera kilka wirówek wzbogacania, generator stara się
  użyć jednego banku rozruchowego: nadwyżka zasila kolejną wirówkę i jednocześnie produkcję ogniw.
  Po zapełnieniu gałęzi rozruchowej cała dalsza nadwyżka może trafić do produkcji paliwa.
  Jeśli taśmy kaskady nie mieszczą się bez kolizji, zostają niezależne banki rozruchowe. Każda wirówka
  chroni własny katalizator obwodem. Późniejsze wirówki startują etapami; można przyspieszyć rozruch,
  wkładając do nich po 40 szt. U-235. Podawanie rudy do wirówek rozruchowych zatrzymuje się,
  gdy układ wykryje co najmniej 40 szt. U-235 i 5 szt. U-238 potrzebnych do pierwszego wzbogacania.
  Samo ręczne włożenie U-235 nie wyłącza już dostawy rudy. Po rozruchu chwilowy spadek zapasu
  U-238 nie włącza ponownie dodatkowych wirówek, dopóki w obiegu pozostaje U-235.
- Przy każdej wirówce Kovarexa dwie stalowe skrzynie w obiegu U-238 oddzielają zwrot od dostawy.
  Podajnik uzupełnia zapas z taśmy po jednej sztuce, gdy obie skrzynie mają łącznie mniej niż
  5 szt. U-238. Zwrot z wirówki ma własny podajnik i nie czeka na wolne miejsce na taśmie.
- Przy co najmniej dwóch reaktorach w Factorio 2.x z zasilaniem rozruchowym generator próbuje
  podłączyć taśmę ogniw do sygnału S z układu Kovarexa. Dzięki temu pojedyncza losowa sztuka U-235
  nie uruchomi całej elektrowni, zanim będzie gotowa do ciągłego wzbogacania. Początkowo nieruchoma
  taśma jest wtedy prawidłowym zachowaniem. Po uzbieraniu obu izotopów taśma ruszy automatycznie.
  Sterowanie dotyczy jednej wspólnej linii rozruchowej i jednego wyjścia ogniw. Nie obejmuje produkcji
  ogniw na zamówienie. Jeżeli zabraknie połączenia przez słupy, generator zostawi taśmę otwartą
  i wyświetli ostrzeżenie.
- Jeśli zużyte ogniwa są celem produkcyjnym lub są importowane, automatyczny przerób nie jest wymuszany.
  Starszy zapisany schemat może nadal nie mieć wirówek — wygeneruj go od nowa; w eksporcie bez przerobu
  zużyte ogniwa trafiają do skrzyń, które trzeba opróżniać.
- Blok atomowy jest budowany obok fabryki, niezależnie od jej stylu (zwarty, main bus, city blocks).
  Ruda uranu trafia do miejscowych wirówek, ogniwa do miejscowych reaktorów, a zużyte ogniwa wracają
  do przerobu bez taśm przez część produkcyjną. Dostawcy pracujący wyłącznie na obieg uranu,
  np. produkcja kwasu do wydobycia, także należą do bloku. Gdy plan zawiera zwykły wytop żelaza z rudy,
  blok otrzymuje własne piece na potrzeby paliwa i osobne wejścia surowców; przy importowanych płytach
  pozostaje lokalne wejście płyt. Niezależnie od orientacji busa wspólne składniki mają osobne lokalne
  wejścia: żadne połączenie materiałowe nie przebiega przez szczelinę między fabryką a atomem.
  W poziomej fabryce wspólna produkcja siarki potrzebnej wyłącznie do lokalnego kwasu jest rozdzielana: mała
  wytwórnia przy bloku atomowym pobiera wodę i gaz naftowy, bez dodatkowego wyjścia siarki na końcu main busa.
  Wyjście kwasu do zewnętrznej kopalni uranu pozostaje przy bloku; jeśli ruda jest importowana, nie wymaga kwasu.
  Siarka będąca osobnym celem produkcji zachowuje swoje wyjście.
- Wspólny wlot węgla zasila kotły i produkcję, gdy taśma mieści oba strumienie. Woda jest dzielona
  w obrębie bloku elektrowni, jeżeli można zrobić wspólne wejście bez mieszania płynów i bez przekroczenia
  wydajności pompy. W przeciwnym razie pozostają wyraźnie oznaczone oddzielne wejścia.
- W Factorio 2.x każdy dołączony reaktor ma własny obwód: odczyt temperatury i paliwa, kombinator
  oraz podajnik z ograniczeniem stosu do jednego ogniwa. Podajnik włączy się, kiedy temperatura
  jest niższa niż 800°C i reaktor nie zgłasza paliwa. W 1.1 ten odczyt nie jest dostępny.
- Eksport podaje moc brutto modułów ograniczoną liczbą zbudowanych wymienników (bez paneli) i moc
  po odjęciu podajników reaktorów; produkcja paliwa i pozostałe maszyny pobierają dodatkową energię.
  Kalkulator dolicza zapas produkcji ogniw do pełnego spalania modułów reaktorów, a nie tylko
  średniego zużycia wynikającego z zapotrzebowania na energię. Zapas jest dodatkowym strumieniem
  na schemacie; w zintegrowanym eksporcie prowadzi do reaktorów. Gdy plan zawiera własny cel produkcji
  ogniw lub korzysta ze starszego, ręcznie ułożonego schematu, trzeba sprawdzić podaną wydajność.
- Na planetach ze słońcem i przy średnich słupach dołączane są panele oraz akumulatory wspomagające
  rozruch. W Factorio 2.x wielkość pola jest dobierana do rzeczywistego poboru lokalnej produkcji
  paliwa z zapasem. W 2.x budżet rozruchowy uwzględnia szczytowe zużycie postawionych urządzeń i
  elektronikę, ale tylko pobór postojowy wirówek przerobu zużytych ogniw, ponieważ przerób zaczyna się
  dopiero po wytworzeniu prądu przez reaktory. Zapas wynosi 15% plus 250 kW (minimum 2 MW).
  Starsza wersja bez chronionego obwodu zachowuje większy zapas. Automatyczny wyłącznik odłącza główną fabrykę przy 85% naładowania akumulatorów
  i dołącza ją przy 95%; nie mostkuj obu sieci słupami. W 1.1 bez chronionego połączenia pozostaje
  dodatkowy zapas. Panele nie zastępują pełnej elektrowni. Rozruch od rudy może trwać długo ze względu
  na losową produkcję U-235; bez słońca może być potrzebne zewnętrzne zasilanie.
- Pompy przybrzeżne nadal zależą od mapy. Rury prowadzone na zewnątrz bloków mają dodatkowy odstęp,
  aby nie połączyć wody z otwartym wylotem pary turbiny.
- Zasilanie i rozmieszczenie sprawdza się w grze: uproszczona symulacja połączeń w aplikacji nie
  odwzorowuje jeszcze cyklu cieplnego i elektrycznego. Fuzję projektuje się nadal osobno.

Wyłączenie tej opcji pozostawia dotychczasowy eksport samej fabryki.

## Próby rozruchu i obciążenia w grze

W GitHub Actions można ręcznie uruchomić workflow „Checks” z opcją `nuclear_endurance` oraz wybrać
`nuclear_endurance_hours`: 10 lub 20 godzin ciągłej pracy w grze. Pięć niezależnych zadań sprawdza
1, 2, 4, 8 i 12 reaktorów w Factorio 2.1.28. Próbna fabryka otrzymuje tylko surowce i płyny na swoich
portach; nie dostaje katalizatora, gotowych ogniw ani sztucznego źródła prądu. Po rozgrzaniu reaktorów
i doprowadzeniu pary do wszystkich turbin dołączany jest odbiornik o mocy odpowiednio 20, 100, 300, 800 lub 1000 MW. Po pięciu minutach stabilnej
pracy następuje podniesienie obciążenia do 99% zbudowanej mocy cieplno-elektrycznej (ograniczonej
wymiennikami), pomniejszonej o konserwatywny szczytowy pobór urządzeń. Już zadane obciążenie nigdy
nie jest obniżane. Po minucie na ustabilizowanie każdego poziomu obciążenia test co sekundę
sprawdza dostępną energię odbiornika i temperatury reaktorów. Spadek poniżej 95% wymaganej energii
lub 500°C w którymkolwiek reaktorze oznacza niezaliczenie próby, nawet jeśli później układ wróci
do normy. W trakcie pomiaru musi również postępować produkcja paliwa i recykling.
Limit rozruchu wynosi dodatkowe 6 godzin gry.

Raport podaje czas w sekundach od początku próby do pojawienia się pierwszej pary
(`firstSteamSeconds`), podłączenia odbiornika (`firstLoadSeconds`) i przejścia na obciążenie
szczytowe (`peakSeconds`). Pole `firstFailure` pojawia się przy pierwszym nieudanym pomiarze.

Temperatura może rosnąć dzięki sąsiednim reaktorom. Dlatego test dodatkowo sprawdza co sekundę
energię pozostałą w ogniwie każdego reaktora. Wzrost oznacza rozpoczęcie spalania nowego ogniwa.
Każdy reaktor musi rozpocząć spalanie co najmniej dwóch ogniw podczas końcowego okresu ciągłej
pracy pod obciążeniem. Pole `minRefuels` podaje najmniejszą z tych liczb. Odczyty sprzed podniesienia
obciążenia i sprzed ostatniej przerwy nie wliczają się do wyniku.

Przy każdym PR testy eksportu osobno sprawdzają układy z 1, 2, 4, 8 i 12 reaktorami. Weryfikują,
czy każdy reaktor ma własny kombinator i podajnik skierowany do tego samego reaktora, a także
progi temperatury i paliwa, sygnał sterujący i limit jednego ogniwa na ruch podajnika.

To test zbudowanej mocy po odjęciu konserwatywnego budżetu wewnętrznego, a nie gwarancja najwyższego
możliwego obciążenia w każdej konfiguracji. Lokalne krótsze próby z flagą `FACTORIO_NUCLEAR_PRESEED=true`
mogą włożyć początkowy katalizator tylko do Kovarexa, aby sprawdzić pracę pod obciążeniem bez czekania
na losowy rozruch. Nie zastępują naturalnego testu wytrzymałościowego. Zwykła próba produkcji korzysta
ponadto z zewnętrznego prądu i nie sprawdza samodzielności energetycznej.

## Ograniczenia

- Na Aquilo i platformach strona podaje tylko liczby. Na Aquilo każdy budynek trzeba ogrzewać, a na platformie kształt
  zależy od platformy.
- Pompy, kopalnie i dowóz paliwa buduje gracz. Strona podaje ich ilość na minutę i liczbę pomp.
- Pobór z ostatniej godziny nie przewidzi większego ataku niż te, które już były.
- Electric energy interface (darmowy prąd z edytora) nie liczy się jako elektrownia, a strona mówi, że go widzi.
- Obecne elektrownie liczą się pełną mocą, nawet gdy stoją bez paliwa. Strona ostrzega, gdy na to wygląda.
