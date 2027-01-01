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
  Po jej zapełnieniu odbieraj nadwyżkę, inaczej przerób może się zatrzymać.
- Wzbogacanie Kovarexa jest domyślną częścią obiegu atomowego. Pierwsza wirówka zbiera 40 szt. U-235
  ze zwykłego przetwarzania rudy. Gdy układ zawiera kilka wirówek wzbogacania, generator stara się
  użyć jednego banku rozruchowego: nadwyżka zasila kolejną wirówkę i jednocześnie produkcję ogniw.
  Po zapełnieniu gałęzi rozruchowej cała dalsza nadwyżka może trafić do produkcji paliwa.
  Jeśli taśmy kaskady nie mieszczą się bez kolizji, zostają niezależne banki rozruchowe. Każda wirówka
  chroni własny katalizator obwodem. Późniejsze wirówki startują etapami; można przyspieszyć rozruch,
  wkładając do nich po 40 szt. U-235. Przetwarzanie rudy zatrzymuje się po uzbieraniu katalizatora.
- Jeśli zużyte ogniwa są celem produkcyjnym lub są importowane, automatyczny przerób nie jest wymuszany.
  Starszy zapisany schemat może nadal nie mieć wirówek — wygeneruj go od nowa; w eksporcie bez przerobu
  zużyte ogniwa trafiają do skrzyń, które trzeba opróżniać.
- Blok atomowy jest budowany obok fabryki, niezależnie od jej stylu (zwarty, main bus, city blocks).
  Ruda uranu trafia do miejscowych wirówek, ogniwa do miejscowych reaktorów, a zużyte ogniwa wracają
  do przerobu bez taśm przez część produkcyjną. Dostawcy pracujący wyłącznie na obieg uranu,
  np. produkcja kwasu do wydobycia, także należą do bloku. Gdy plan zawiera zwykły wytop żelaza z rudy,
  blok otrzymuje własne piece na potrzeby paliwa i osobne wejścia surowców; przy importowanych płytach
  pozostaje lokalne wejście płyt. Wspólne składniki mogą mieć osobne wejścia, jeśli nie można ich bezpiecznie połączyć.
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
- Kalkulator dolicza zapas produkcji ogniw do pełnego spalania modułów reaktorów, a nie tylko
  średniego zużycia wynikającego z zapotrzebowania na energię. Zapas jest dodatkowym strumieniem
  na schemacie; w zintegrowanym eksporcie prowadzi do reaktorów. Gdy plan zawiera własny cel produkcji
  ogniw lub korzysta ze starszego, ręcznie ułożonego schematu, trzeba sprawdzić podaną wydajność.
- Na planetach ze słońcem i przy średnich słupach dołączane są panele oraz akumulatory wspomagające
  rozruch. W Factorio 2.x wielkość pola jest dobierana do rzeczywistego poboru lokalnej produkcji
  paliwa z zapasem. Automatyczny wyłącznik odłącza główną fabrykę przy 85% naładowania akumulatorów
  i dołącza ją przy 95%; nie mostkuj obu sieci słupami. W 1.1 bez chronionego połączenia pozostaje
  dodatkowy zapas. Panele nie zastępują pełnej elektrowni. Rozruch od rudy może trwać długo ze względu
  na losową produkcję U-235; bez słońca może być potrzebne zewnętrzne zasilanie.
- Pompy przybrzeżne nadal zależą od mapy. Rury prowadzone na zewnątrz bloków mają dodatkowy odstęp,
  aby nie połączyć wody z otwartym wylotem pary turbiny.
- Zasilanie i rozmieszczenie sprawdza się w grze: uproszczona symulacja połączeń w aplikacji nie
  odwzorowuje jeszcze cyklu cieplnego i elektrycznego. Fuzję projektuje się nadal osobno.

Wyłączenie tej opcji pozostawia dotychczasowy eksport samej fabryki.

## Próby rozruchu i obciążenia w grze

W GitHub Actions można ręcznie uruchomić workflow „Checks” z opcją `nuclear_endurance`. Pięć niezależnych
zadań sprawdza 1, 2, 4, 8 i 12 reaktorów w Factorio 2.1.28. Próbna fabryka otrzymuje tylko surowce
i płyny na swoich portach; nie dostaje katalizatora, gotowych ogniw ani sztucznego źródła prądu.
Po rozgrzaniu reaktorów dołączany jest odbiornik o mocy odpowiednio 20, 100, 300, 800 lub 1000 MW.
Warunek zaliczenia obejmuje wzbogacanie, recykling i 20 minut nieprzerwanej pracy pod tym obciążeniem.
To test zadanej mocy, nie maksymalnej teoretycznej mocy wszystkich reaktorów; przed nim mogą upłynąć
godziny czasu gry. Zwykła próba produkcji nadal korzysta z zewnętrznego prądu i nie sprawdza samodzielności energetycznej.

## Ograniczenia

- Na Aquilo i platformach strona podaje tylko liczby. Na Aquilo każdy budynek trzeba ogrzewać, a na platformie kształt
  zależy od platformy.
- Pompy, kopalnie i dowóz paliwa buduje gracz. Strona podaje ich ilość na minutę i liczbę pomp.
- Pobór z ostatniej godziny nie przewidzi większego ataku niż te, które już były.
- Electric energy interface (darmowy prąd z edytora) nie liczy się jako elektrownia, a strona mówi, że go widzi.
- Obecne elektrownie liczą się pełną mocą, nawet gdy stoją bez paliwa. Strona ostrzega, gdy na to wygląda.
