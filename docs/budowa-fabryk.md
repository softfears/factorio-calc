# Main bus i blueprinty

Zasady, według których planer rysuje main bus i odczytuje blueprinty. Rady dla gracza są w zakładce Poradnik
(`frontend/src/features/guide`, opis w `docs/poradnik.md`), razem ze źródłami.

## Co trafia na magistralę

`MainBusRouter` przebudowuje policzony łańcuch. Reguły wynikają z praktyki opisanej na
[wiki](https://wiki.factorio.com/Tutorial:Main_bus):

| Reguła | Powód |
| --- | --- |
| Płyty z pieców i półprodukty dostarczane z zewnątrz zawsze zaczynają magistralę | to najczęściej używane przedmioty |
| Ruda i paliwo idą do pieców bezpośrednio, tak samo płyty żelaza na stal | całe przepalanie stoi przed magistralą |
| Inny przedmiot trafia na nią, gdy potrzebują go co najmniej dwa etapy | pojedyncze połączenie jest krótsze |
| Przedmiot, który zajmuje więcej taśm niż jego składniki, powstaje osobno przy każdym odbiorcy | na przykład kabel miedziany |
| Produkty rafinerii zostają przy rafinerii, a wyroby z nich (plastik, siarka) idą na magistralę | trzy oleje trzeba zużywać razem |
| Psujące się przedmioty nigdy nie trafiają na magistralę | na taśmie traciłyby świeżość |

Podział produkcji na kilku odbiorców zaokrągla liczbę maszyn osobno dla każdego, więc maszyn może być trochę więcej
niż w kalkulatorze.

## Przepalanie obok albo osobno

Okno wyboru fabryki pyta, co zrobić z przepalaniem. Wybór jest w planie (`smelting`) i nie zmienia żadnej liczby:

- **Centrum obok fabryki** (domyślnie dla starszych projektów): gracz doprowadza rudę, a wszystkie piece stoją razem po wybranej stronie fabryki:
  z lewej, z prawej, nad nią albo pod nią. Ich zasady opisuje następny rozdział.
- **Osobno**: schemat nie pokazuje pieców ani kopalń, które pracują tylko dla nich. Płyty wchodzą do fabryki gotowe, a
  podsumowanie i kosztorys liczą je jako dostawę. W projekcie piece zostają jako grupa „Przepalanie” połączona z resztą,
  więc „Dopasuj ilości” nadal je dobiera, a moc całej fabryki je obejmuje. Znikają z projektu dopiero wtedy, gdy ze schematu
  usunięto wszystko, co zasilały. Ramkę na schemacie przywraca `SHOW_SEPARATE_SMELTING` w `utils/smeltingGroup.ts`. Okno eksportu podaje wtedy dwa blueprinty: „Bez pieców”,
  do którego doprowadza się płyty, i „Same piece”. Przełącznik działa też dla fabryk narysowanych ręcznie.
  Okno wyboru fabryki pokazuje wtedy same koparki. Rodzaj pieców zmienia się w Ustawieniach, a ich moduły w zakładce
  Maszyny.

Przy pełnym eksporcie main busa lub zwartej fabryki backend (opcja API `optimizeLayout`) automatycznie porównuje gotowe układy
z centrum przepalania po różnych stronach fabryki, zachowując kierunek przepływu. Dawny wariant `INCLUDED` pozostaje zgodny ze starymi zapisami i wewnętrznymi blokami części oraz nie bierze udziału w optymalizacji zwykłej fabryki. City blocks zachowują własne bloki pieców. Przy domyślnej kompaktowości `TIGHT`
dodatkowo próbuje `TIGHTEST` dla zwycięskiego ustawienia, jeżeli fabryka mieści się w jednej kopii
i nie przekracza 12 tys. budynków. Wybiera najmniejszą powierzchnię (łącznie ze
wszystkimi kopiami) spośród sprawdzonych wariantów, które nie tracą produkcji i nie dodają ostrzeżeń.
Preferowane położenie wygrywa przy równej powierzchni. Eksport nie zmienia zapisanego planu.
Próba i naprawa korzystają z efektywnych ustawień zwróconych w `layoutSearch`, aby nie przestawiać fabryki ponownie.
Poszukiwanie obejmuje skończoną liczbę wariantów, nie wszystkie możliwe geometrie.
Przy osobnym eksporcie pieców i fabryki ich położenie pozostaje stałe, aby oba blueprinty do siebie pasowały.

Co jest przepalaniem, rozstrzyga `SmeltingPart`: receptury pieców i odlewni, które z rudy, lawy albo samych płyt robią
płyty, cegły, stal lub płynny metal. Odlewanie kół zębatych czy rur należy już do fabryki. Dlatego na Vulcanusie fabryka
bez pieców dostaje oprócz płyt także płynny metal. Lit i holm też zostają w fabryce, bo powstają z półproduktów. Rudę z hodowli bakterii
lub kruszenia asteroid nadal wytwarza fabryka, a blueprint pieców ją przyjmuje.

### Centrum przepalania

Działa dla main busa i dla zwartej fabryki (`SmeltingCentre`, `SmeltingLine`). Fabryka powstaje bez pieców, a centrum
dostawia się do gotowej, więc jej układ się nie zmienia.

- Każda taśma z płytami, której oczekuje fabryka, ma własne piece. Niczego nie trzeba dzielić ani wyrównywać.
- Piece stoją w liniach po obu stronach jednej taśmy. Rudę doprowadza się od zewnętrznej strony, a paliwo jedzie drugą
  stroną tej samej taśmy. W linii stali najpierw stoją piece żelaza, a ich płyty jadą prosto do pieców stali.
- Przy piecach z boku gotowe płyty jadą w górę między centrum a fabryką, nad jej górną krawędzią i w dół do wejść. Najniższa linia zasila
  najbliższą taśmę, więc taśmy nigdy się nie krzyżują. Pozostałe wejścia, na przykład ropa i węgiel, sięgają nowej
  krawędzi, a płyty przechodzą pod nimi pod ziemią.
- Linia ma tyle pieców, żeby starczyło im rudy z jednej strony taśmy (`ItemNet.ORE_SHARE`). Koparki stojące po jednej stronie
  zapełniają tylko połowę taśmy, a w dłuższej linii ostatnie piece nigdy by nie ruszyły. Tak samo dzieli piece zwarta fabryka
  (`StreamDivider`, `BeltLinePlanner`). Wejść na rudę jest przez to więcej, ale każde potrzebuje mniej rudy.
- W zwartej fabryce ta sama zasada dotyczy wszystkiego, co przychodzi prosto z koparek, także węgla i kamienia. Wcześniej jedna taśma
  z węglem dla granatów, plastiku i pieców miała nieść 16,4/s, a jedna strona czerwonej taśmy niesie 15/s. Wojskowych pakietów
  powstawało wtedy 78% planu.
- Pojedynczy rząd pieców kładzie płyty tylko na jedną stronę taśmy. Gdy kilka takich linii ma razem dać więcej, niż mieści jedna
  strona, co druga linia przekłada swoje płyty na drugą (`SmeltingCentre.changeSides`). Wcześniej z centrum wychodziło 15 cegieł
  na sekundę zamiast 17,4 i brakowało murów do wojskowych pakietów.
- Długie linie dzielą się na krótsze, połączone rozdzielaczami. Linie jednej taśmy z płytami tworzą sekcję.
- Sekcje nie muszą stać w jednym słupku: kilka sekcji może stać jedna za drugą (`SmeltingStack`). Ruda dla sekcji bliższych fabryce
  przechodzi wtedy między liniami tych za nimi, a ich płyty jadą nad bliższymi. Bez tego centrum dużej fabryki było kilka razy
  wyższe od niej samej. Podział na piętra i szerokość są takie, przy których cały prostokąt z fabryką jest najmniejszy.
- Rura, która mija piece, razem z rurą fabryki może przekroczyć 320 kratek, a wtedy przestaje działać. W długim centrum na osi fabryki
  dzieli ją pompa (`SmeltingFront.LONGEST_PIPE`).
- Stronę podaje plan (`CENTRE_WEST`, `CENTRE_EAST`, `CENTRE_NORTH`, `CENTRE_SOUTH`) i liczy się ona na mapie, w gotowej fabryce.
  Starsze projekty mają `CENTRE_LEFT` i `CENTRE_RIGHT`, liczone wzdłuż main busa: przy poziomym busie lewa strona jest pod nim.
  Program nadal je czyta, a po zmianie strony zapisuje nowe.
- Gdy piece stoją z boku fabryki (z lewej lub prawej przy pionowym busie i zwartej fabryce, nad lub pod przy poziomym busie),
  płyty objeżdżają ją i wchodzą od początku, jak opisano wyżej.
- Gdy piece stoją na osi fabryki (z lewej lub prawej przy poziomym busie, nad lub pod przy pionowym i zwartej), linie pieców stoją
  równolegle do busa, jedna obok drugiej, zaraz przed jego początkiem (`SmeltingFront`). Ruda wchodzi z zewnątrz, płyty wychodzą
  prosto na wejścia fabryki. Pozostałe surowce przechodzą między liniami. Wszystko zachowuje kolejność wejść, więc nic się nie
  krzyżuje. Gdy na tym brzegu kończą się taśmy laboratoriów, płyty mijają je o rząd dalej. Inaczej pakiety zjeżdżałyby na płyty.
- Fabryka zawsze zaczyna się przy piecach. Main bus z piecami z prawej biegnie więc od prawej do lewej, a z piecami na dole od dołu
  do góry (`Orientation`). Strona bloków produkcji i miejsce laboratoriów nadal liczą się na mapie. Okno przenosi laboratoria
  na nowy koniec busa, jeśli stały na poprzednim.
- Laboratoria nad fabryką zajęłyby drogę płytom, dlatego stają nad fabryką i centrum razem.
- „Same piece” to centrum z taśmami, które do niego należą. Kończą się tam, gdzie blueprint „Bez pieców” ma wejścia.
- Odlewnie potrzebują rur z płynnym metalem i nie stoją w liniach. Wtedy centrum stoi obok fabryki, ale gracz łączy je
  sam, o czym mówi ostrzeżenie. Tak samo jest, gdy taśm nie da się poprowadzić, na przykład do laboratoriów
  przesuniętych ręcznie nad fabrykę.

## Rodzaj taśm

Rodzaj wybiera się w oknach „Dodaj” i „Schemat fabryki”, a w gotowej fabryce w podsumowaniu planera albo w „Przenieś do
gry”. Blueprint dostaje podziemne taśmy i rozdzielacze tego samego rodzaju. Pojedynczą linię zmienia się po kliknięciu.

- Nowa fabryka nie zmienia taśm tych, które już stoją na schemacie.
- Zmiana w gotowej fabryce (`BeltChanger`) zostawia maszyny, a taśmy równoległe liczy od nowa: tyle, ile trzeba przy pełnej
  pracy maszyn, ale nie więcej, niż przenosiły dotąd. Rury zostają. Ten sam rodzaj zapisuje się w planie, więc dotyczy też
  kalkulatora i kolejnych elementów. „Cofnij” przywraca schemat, ale nie ustawienie w planie.
- Jeśli na połączonych liniach są różne taśmy, w blueprincie wszystkie dostają najszybszą z nich.

## Magistrala w obliczeniach

Linia magistrali to element typu `BUS`: jeden przedmiot, rodzaj taśmy i liczba równoległych linii. Wszystko, co do niej
wpływa, musi z niej wypłynąć, a suma nie przekracza przepustowości wszystkich taśm. Przepustowość jest wspólna dla
całej długości. Gdy przedmiot dochodzi w połowie magistrali, program może więc wskazać ją jako pełną trochę za
wcześnie, nigdy za późno.

Układ na ekranie liczy `utils/busLayout.ts`: grupy po cztery taśmy, najwyżej dwa przedmioty w grupie, a każdy blok
stoi za blokami, które robią jego składniki.

## Import blueprintów

Pakiet `blueprint` czyta [tekst eksportowany z gry](https://wiki.factorio.com/Blueprint_string_format) z wersji 1.x i
2.x: pojedyncze blueprinty, księgi i czysty JSON.

- Maszyny o tej samej recepturze i wyposażeniu tworzą jeden element. Moduły i jakość pochodzą z blueprintu, a beacony
  w zasięgu wynikają z położenia na siatce.
- Połączenia wynikają z receptur: co jedna grupa wytwarza, a inna zużywa, zostaje połączone. Śledzenie
  taśm służy tylko do rozpoznania receptur pieców. Używa ich najszybszego rodzaju i dobiera liczbę linii do maszyn.
- Czego blueprint nie wytwarza, dostaje dostawę z zewnątrz. Produkt końcowy dostaje cel równy największej możliwej
  produkcji. Jeśli na planie jest magistrala z tym przedmiotem, można się podłączyć do niej.
- Gra nie zapisuje receptur pieców i wierteł. Dla pieców `FurnaceRecipes` idzie za taśmą od pieca do maszyn, które z niej
  biorą, i proponuje recepturę, jeśli pasuje tylko jedna. Resztę wybiera użytkownik.
- Blueprint bez maszyn, na przykład rozdzielacz taśm lub skrzyżowanie torów, ma podgląd, ale nie da się go dodać do
  planu.
- Podgląd zna rozmiary maszyn z danych gry i typowych budynków. Pozostałe elementy rysuje jako jedno pole.

## Eksport do gry

### W całości albo w częściach

Factorio wczytuje blueprint dowolnej wielkości (sprawdzone na 58 000 budynków), ale stawia budynki tylko tam, gdzie teren
jest odkryty i właśnie widoczny. Radar oświetla około 224 × 224 pola, więc większej fabryki zwykle nie da się wkleić naraz.
Dlatego fabrykę, która nie mieści się w kwadracie 192 × 192, okno eksportu daje domyślnie jako książkę schematów (`BlueprintCut`,
`BlueprintWriter.writeBook`). Można też wziąć ją w całości.

- Każda część to kwadrat 192 × 192 z włączonym przyciąganiem do siatki mapy (`snap-to-grid`, `absolute-snapping`). Części
  wklejone na sąsiednie pola siatki pasują do siebie co do kafelka.
- Części mają numery w kolejności czytania. Nazwa w grze mówi, gdzie część należy, na przykład „2 z 8: wklej na prawo od
  części 1”, a opis ma mapkę wszystkich numerów. Okno eksportu pokazuje tę samą mapkę, granice części na podglądzie i
  instrukcję krok po kroku (`BookGuide`).
- Przewody między słupami z różnych części nie są zapisane. Słupy łączą się same, gdy powstają.
- Położenie całej fabryki można wybrać tylko co 192 pola. Dokładniej przesuwa ją ustawienie siatki w każdej części.

W Factorio 2.1.28 wklejono tak na odkrytym terenie dwie fabryki: 20 258 budynków w 2 częściach i 57 683 w 9 częściach. Powstały
wszystkie budynki, jedna sieć elektryczna i żadna taśma podziemna nie została bez pary. W 1.1.110 tego nie sprawdzano.

„Przenieś do gry” wysyła plan i schemat do `POST /api/v1/blueprints/export`. Pakiet `construction` układa fabrykę na
siatce, a `BlueprintWriter` zapisuje ją w formacie wersji 2.x albo 1.1, zależnie od zestawu danych.

### Trzy układy

W oknach „Dodaj”, „Schemat fabryki” i „Przenieś do gry” wybiera się jeden z trzech układów (`FactoryStyle`):

- **Main bus**: równoległe taśmy z materiałami i obszary obok, z których każdy bierze z nich to, czego potrzebuje. Łatwo
  go rozbudować, ale zajmuje dużo miejsca.
- **Zwarta fabryka**: maszyny jak najbliżej siebie, bez wspólnych taśm.
- **City blocks**: kwadratowe bloki rozdzielone torami, między którymi wszystko wożą pociągi. Tylko dla gry 2.x, bo 1.1 ma inne tory.

Bez wskazania układu eksport idzie za rysunkiem: plan z elementem `BUS` daje main bus, każdy inny zwartą fabrykę.

### Zwarta fabryka

Zasady układania i ich źródła są w [wytycznych planowania fabryk](wytyczne-fabryk.md). Kolejne kroki programu:

1. `StreamDivider` dzieli maszyny tak, żeby każda część pracowała dla odbiorców, którym wystarczy jedna taśma. Zamiast
   dziewięciu powiązanych taśm żelaza powstaje dziewięć osobnych. Każda część potrzebuje całych maszyn, więc w blueprincie
   bywa ich o kilka więcej niż w planie.
2. `RowDesigner` i `DirectDesigner` szukają przekroju bloku: które przedmioty jadą którą taśmą, ile trzeba podajników i
   czy maszyny mogą podawać sobie przedmiot bez taśmy. `BlockDivider` dzieli maszyny na bloki tak, żeby taśmy
   wyżywiły każdy z nich, a `Block` ustawia w nich słupy.
3. `BeltLinePlanner` rozdziela przedmioty na taśmy. Kiedy jedna nie wystarcza, kolejna przejmuje nadmiar.
4. `BlockPlacer` ustawia bloki wieloma sposobami (symulowane wyżarzanie), od najciaśniejszych odstępów.
5. `BlockRouter` łączy bloki taśmami i rurami, od najmniejszego ustawienia. W całej fabryce bez sieci robotów sprawdza również następną propozycję z tej samej partii i porównuje rzeczywistą powierzchnię po ułożeniu połączeń. Trasa może wypchnąć kolidujący
   odcinek innej, a miejsca, o które trasy się biją, drożeją. Wygrywa pierwsze ustawienie, w którym udało się połączyć
   wszystko.
6. Na dwóch ciaśniejszych stopniach suwaka `Squeezer` ściska połączoną fabrykę (niżej).
7. Jeśli nie uda się żadne ustawienie, maszyny stają w luźnych rzędach (`RowPlanner`, `BeltChannel`), w których miejsce na taśmę
   jest zawsze. Ten układ działa tylko ze średnimi słupami.

`CompactBuilder` dobiera odstępy i liczbę prób do liczby bloków. Fabryka z bardzo wieloma maszynami powstaje jako kilka
równych modułów obok siebie, bo czas szukania rośnie dużo szybciej niż fabryka. Sześć pakietów Nauvis po 60/min (1648
maszyn, około 22 000 budynków) układa się w kilkanaście sekund na czterech rdzeniach, a nginx czeka na odpowiedź do 5 minut.

Ten sam plan daje zawsze ten sam blueprint. Wejścia są u góry, wyjścia u dołu. W wersji 2.x oznaczają je panele z ikoną.
Przed każdą taśmą i rurą stoi osobny panel (`Signs`) z ikoną, kierunkiem i ilością na minutę. Między panelem a taśmą zostaje wolne
pole, więc gracz może przeciągnąć taśmę pod panelem taśmą podziemną. Panele sąsiednich taśm stoją w różnej odległości, żeby napisy się nie
zasłaniały. Factorio 1.1 nie ma paneli.
Rodzaj i jakość słupów wybiera się w oknie eksportu.

#### Ściskanie

Bloki muszą na początku stać dość daleko od siebie, bo inaczej nie da się poprowadzić wszystkich taśm. Kiedy trasy są już
gotowe, większość tego miejsca okazuje się zbędna. `SeamFinder` szuka szwu: łamanej linii pól od krawędzi do krawędzi, która
omija bloki i przecina jak najmniej taśm. `Squeezer` wycina ten szew, a wszystko za nim przesuwa się o jedno pole. Taśmy
przecięte w poprzek tylko się skracają, a pozostałe `BlockRouter` prowadzi od nowa. Jeśli się nie da, szew zostaje i
próbowany jest inny. Koniec następuje po kilkunastu nieudanych próbach z rzędu. Program ściska kilka albo kilkanaście
ustawień i bierze to, które po ściśnięciu jest najmniejsze.

Po ściśnięciu nie ma już wolnych kwadratów 4 × 4, więc przy robotach, które noszą przedmioty, `RoboportRooms` wcześniej
odkłada miejsca na roboporty. Jeśli w ściśniętej fabryce warsztat miałby mniej rodzajów przedmiotów, zostaje ułożenie
bez ściskania.

Suwak „Kompaktowość” (`logistics.compactness`) jest wspólny z main busem. Domyślny jest „Ciasny”. Sześć pakietów Nauvis
po 60/min na żółtych taśmach:

| Stopień | Co robi | Szerokość × długość w polach | Czas układania na czterech rdzeniach |
|---|---|---|---|
| Luźny | odstępy większe o 3 pola | 293 × 185 | 10 s |
| Zwykły | pierwsze ułożenie, które da się połączyć | 246 × 178 | 12 s |
| Ciasny | ściska | 208 × 176 | 30 s |
| Najciaśniejszy | ściska, z większą liczbą prób | 210 × 172 | 75 s |

Ściśnięte fabryki sprawdzono w Factorio 2.1.28 na stopniu „Ciasny”: sześć pakietów po 60/min dało po 4 godzinach gry 100% planu, a
siedem mniejszych fabryk po 2 godzinach od 98 do 100%.

### Main bus

`BusBuilder` układa fabrykę w takiej kolejności:

1. `BusModulePlanner` dzieli maszyny na obszary: jeden na wyrób, a receptury w obiegu zamkniętym razem. Piece stoją
   pierwsze, dalej każdy obszar po tych, z których bierze. Wnętrze obszaru układa `CompactBuilder`. Obszar, którego nie da
   się podłączyć, dzieli się na mniejsze.
2. `BusSchedule` wybiera kolejność i stronę obszarów, a `BusDesigner` buduje kilka takich układów naraz i zostawia ten, który
   zajmuje najmniej miejsca.
3. `BusColumns` przydziela kolumny. Taśmy biegną w grupach z dwoma wolnymi polami między nimi, bo tyle potrzebuje
   rozdzielacz i taśma podziemna. Grupa ma najwyżej tyle taśm, ile przechodzi pod ziemią (cztery na żółtych, sześć na
   szybszych). Taśma kończy się za ostatnim odbiorcą, a jej kolumnę może zająć inna. Płyny mają osobne grupy.
4. Odgałęzienie to rozdzielacz na taśmie najbliższej obszarowi. Sąsiednie taśmy schodzą pod ziemię. Za odgałęzieniem
   rozdzielacze z priorytetem dosuwają materiał z dalszych taśm.
5. Wyrób obszaru wraca na main bus i rozdziela się na swoje taśmy w balanserach (niżej).
6. Maszyny wszystkich pakietów naukowych stoją w jednym bloku na samym dole, tuż pod końcem busa (`PackBlock`, niżej).
   Składniki pakietów zawsze idą busem.
7. Rury dostają pompy co 200 pól, bo w 2.x rurociąg może mieć najwyżej 320. Rura do bloku nie skręca tuż pod rurą, którą
   blok wyżej oddaje płyn w tej samej kolumnie, bo w grze stykające się rury się łączą.

Materiał płynie z góry na dół. Obszary stoją po stronie wybranej w oknie (`logistics.busSide`): po lewej, po prawej albo
po obu, co jest ustawieniem domyślnym. Przy obu stronach `BusSchedule` stawia każdy następny obszar tam, gdzie może stać
najwyżej, ale zawsze pod obszarami, z których bierze. Odgałęzienie wychodzi z taśmy najbliższej danej stronie, a gdy
następne idzie w drugą stronę, rozdzielacze dosuwają materiał z powrotem. Rysunek w planerze stosuje ten sam wybór: main
bus biegnie na nim w prawo, więc to, co w grze stoi po prawej, jest na nim powyżej.

#### Kierunek

Bus biegnie w grze z góry na dół albo od lewej do prawej (`logistics.busDirection`). `FactoryBuilder` układa go zawsze pionowo,
a gotową fabrykę obraca o ćwierć obrotu w lewo (`ConstructedFactory.turned`), razem z laboratoriami, obroną i roboportami. Oba
kierunki dają więc tę samą fabrykę. Obszary z lewej strony pionowego busa stoją pod poziomym, a te z prawej nad nim.
Miejsce laboratoriów gracz wybiera na gotowej mapie, więc `Laboratories.place` przelicza je na układ sprzed obrotu. Gdy laboratoria
stoją na końcu busa, zmiana kierunku zostawia je na końcu. Rysunek w planerze zawsze biegnie w prawo.

#### Blok pakietów naukowych

Bus traktuje składniki pakietów jak wyroby, które wychodzą na jego końcu. Blok pakietów zaczyna się dokładnie w tych kolumnach,
więc taśmy wchodzą do niego bez objazdów, a pakiety o wspólnym składniku biorą go z jednej taśmy. Układ bloku wybiera gracz
(`logistics.packBlockStyle`), a propozycje pochodzą z tego, co budują gracze:

| Styl | Układ |
|---|---|
| Ciasna układanka (`PUZZLE`, domyślny) | pakiety dopasowane jeden do drugiego tak, żeby całość była jak najmniejsza |
| Jeden pod drugim (`STACK`) | pakiety jeden pod drugim, w kolejności z gry |
| Równe kolumny (`GRID`) | równe kolumny, po dwa lub trzy pakiety obok siebie |
| Jeden rząd (`LINE`) | wszystkie pakiety obok siebie w jednym rzędzie |
| Minifabryki przy szynie (`FACTORIES`) | nie ma bloku, obok busa stoją zwarte fabryki pakietów |

Wzorem były zestawy z forum gry: [wspólne taśmy składników](https://forums.factorio.com/viewtopic.php?p=52412),
[wejścia z jednej strony, wyjścia z drugiej](https://forums.factorio.com/viewtopic.php?p=477932) i
[wszystkie pakiety w jednym bloku](https://forums.factorio.com/viewtopic.php?p=84266). Każdy styl bloku zaczyna od najmniejszych odstępów i
powiększa je dopiero wtedy, gdy nie da się poprowadzić taśm. Sześć pakietów po 60/min zajmuje w układance około 60 × 35 pól. Gdy
stały w osobnych obszarach po bokach busa, było to około 185 × 50.

#### Minifabryki przy szynie

W tym stylu main bus jest tylko szyną ze wspólnymi materiałami, a po wybranej stronie stoją zwarte fabryki (`MiniFactories`).
Podział planu ma cztery zasady:

- Maszyny, których wyrób bierze tylko jedna fabryka, stoją w tej fabryce (do około 80 maszyn).
- Części z jednego materiału (koła zębate, rury, druty) powstają osobno w każdej fabryce, która ich potrzebuje. Nie jadą busem.
- To, czego potrzebuje kilka fabryk (płyty, układy, plastik, silniki), ma własną fabrykę i jedzie busem.
- Pakiety z tymi samymi częściami dzielą fabrykę, jeśli ma ona najwyżej 48 maszyn. Dlatego czerwony i zielony pakiet stoją zwykle razem.

Fabryka, dla której jedna taśma któregoś materiału to za mało, dzieli się na równe części. Każdą układa ten sam `CompactBuilder`,
co zwartą fabrykę, z tym samym stopniem kompaktowości. Gotowe pakiety wracają na bus i wychodzą na jego końcu.

#### Kompaktowość

Suwak „Kompaktowość” (`logistics.compactness`) ma cztery stopnie. Domyślny jest „Ciasny”. Gracze zagęszczają bus
tak samo: mniej, ale pełniejszych taśm, grupy szerokie na zasięg taśmy podziemnej i produkcja po obu stronach
([Tutorial: Main bus](https://wiki.factorio.com/Tutorial:Main_bus),
[wątek 1](https://forums.factorio.com/viewtopic.php?p=305527), [wątek 2](https://forums.factorio.com/viewtopic.php?p=351599)).

| Stopień | Co zmienia |
|---|---|
| Luźny | każdy wyrób obszaru ma na busie własną taśmę, a między obszarami zostaje 8 wolnych rzędów |
| Zwykły | obszary o tym samym wyrobie dzielą taśmy, grupy są pełne |
| Ciasny | małe obszary stoją też jeden za drugim, a na koniec znikają puste rzędy |
| Najciaśniejszy | znikają też puste kolumny, a planer wybiera najmniejszy z kilku razy większej liczby układów |

Sześć pakietów Nauvis po 60/min na szybkich taśmach, po obu stronach, bez laboratoriów:

| Stopień | Szerokość × długość w polach | Powierzchnia |
|---|---|---|
| Luźny | 169 × 1002 | 100% |
| Zwykły | 159 × 852 | 80% |
| Ciasny | 159 × 676 | 63% |
| Najciaśniejszy | 149 × 628 | 55% |

Układanie trwa od 10 sekund do minuty. Zwarta fabryka dalej jest dużo mniejsza.

Puste miejsce usuwa `FactoryPress`, gdy fabryka jest już gotowa. Szuka szwów: linii od brzegu do brzegu, które biegną przez wolne
pola i proste taśmy i mogą skręcać. Wszystko za szwem przesuwa się o jedno pole. Szew nie może zerwać żadnego połączenia ani
stworzyć nowego: taśmy, rury, podajniki, taśmy podziemne i zasięg słupów muszą zostać takie same. Laboratoria przesuwają się jako
całość, a miejsca na roboporty zostają wolne. Gdyby po ściśnięciu nie dało się doprowadzić prądu, zostaje układ sprzed niego.

#### Skąd bierze się równy podział

- **Priorytet.** Odgałęzienie zwykle go nie ma. Z priorytetem pierwsze obszary zapełniałyby najpierw wszystkie swoje maszyny i
  taśmy, a ostatnie nie dostawały nic przez ponad godzinę gry: tak brakowało układów zaawansowanych w pakietach
  chemicznych. Bez niego odgałęzienie dostaje od razu pół taśmy, a więcej, gdy inni mają dość. Priorytet zostaje tylko tam,
  gdzie obszar stale potrzebuje ponad pół taśmy.
- **Ćwierć taśmy dla małego odbiorcy.** Gdy przedmiot ma na busie jedną taśmę, a obszar potrzebuje od 10% wszystkiego do 30% tego,
  co jest na taśmie, połowa to dla niego za dużo, a dla reszty za mało. Odgałęzienie ma wtedy trzy rozdzielacze: drugi dzieli
  odgałęzioną połowę jeszcze raz, a trzeci oddaje jedną z części na bus (`BusBuilder.tapQuarter`). Gdy jedna strona ma dość, druga dostaje
  więcej, jak zwykle. Przy połowie maszyny do jednostek silnikowych elektrycznych zapełniały najpierw swoją długą taśmę
  (ok. 370 silników), a niebieskie pakiety stały przez 40 minut na trzech czwartych planu. W Factorio 2.1.28 sześć pakietów po 30/min
  z laboratoriami robi przez 90 minut o 30% więcej badań, a przy 100/min laboratoria mają pełne tempo po 40 zamiast po 60 minutach.
- **Kolejność, w której nikt nie głoduje.** O tym, ile dostanie obszar, decyduje też kolejność odgałęzień, a tę bus wybiera spośród wielu układów.
  Program liczy więc dla każdego układu, ile z planu dostaje najgorzej zaopatrzony obszar, dopóki wszyscy zapełniają swoje maszyny i taśmy
  (`BranchShares`). Liczą się tylko przedmioty, które nie powstają wprost z płyt, np. czerwone płytki i plastik. Spośród układów większych od
  najmniejszego najwyżej o 10% wygrywa ten, w którym tym obszarom brakuje najmniej, a przy remisie najmniejszy (`BusDesigner.bus`).
  W fabryce sześciu pakietów po 75/min piece elektryczne miały przez godzinę 80% planu, a moduły 148%. Teraz oba mają 117%, a laboratoria po
  godzinie robią o jedną trzecią więcej badań na minutę.
- **Długa taśma na końcu nie zapełnia się pierwsza.** Taśma mieści osiem przedmiotów na pole, więc żółta taśma do pakietów na końcu busa zbiera
  ponad dwa tysiące czerwonych płytek. Z pierwszeństwem zabierała w fabryce sześciu pakietów po 10/min wszystkie płytki przez ponad godzinę:
  moduły, piece elektryczne i jednostki przetwarzające nie dostały żadnej, a laboratoria stały przez całe 80 minut próby. Tak samo siarka
  nie docierała do kwasu siarkowego. Teraz osobna taśma dostaje ćwierć albo pół strumienia, zależnie od potrzeb końca busa
  (`BusBuilder.keepQuarter`), a pierwszeństwo tylko wtedy, gdy potrzebuje on ponad połowy, albo gdy przedmiot powstaje wprost z płyt. W Factorio 2.1.28
  ta sama fabryka ma pełne tempo badań po 50 minutach. Przy 60/min laboratoria robią przez 90 minut o 10% więcej badań, a przy 150/min tyle samo co wcześniej.
- **Koniec busa.** Gdy przedmiot ma na busie już tylko jedną taśmę, pierwszeństwo ma to, co jest za odgałęzieniem, o ile potrzebuje
  nie więcej niż sam obszar. Bez tego po kilku odgałęzieniach do pakietów na końcu dochodziła resztka i czekały, aż inni
  zapełnią swoje taśmy.
- **Własna taśma dla drobnych odbiorców na końcu.** Czerwone pakiety biorą niecałe 4% miedzi, ale stały za kablami, które przy
  najciaśniejszym busie mają pierwszeństwo. Gdy w fabryce gracza (100 SPM) zabrakło 30% rudy miedzi, ich maszyny nie dostawały nic i
  stawały wszystkie laboratoria. Przedmiot, którego koniec busa potrzebuje najwyżej 10%, dostaje więc osobną taśmę, napełnianą
  przed wszystkimi (`BusBuilder.keepBelt`). Pierwszeństwo ma też każde odgałęzienie, które bierze najwyżej 10% przedmiotu.
  W Factorio 2.1.28 przy tym samym braku miedzi każdy pakiet osiąga potem 80–84% planu, a przy pełnych taśmach 100%.
- **Czerwone płytki dla fioletowych pakietów.** Fioletowy pakiet potrzebuje naraz pieca elektrycznego i modułu produktywności, a na oba idzie
  tyle samo czerwonych płytek. Obszar modułów stał na busie ostatni i pierwszeństwo miały przed nim niebieskie pakiety na końcu. Gdy płytek brakowało
  (np. 30% mniej rudy miedzi), modułów nie było wcale, a piece powstawały ponad plan i zapychały taśmy. Dlatego przedmiot, który bierze kilka
  obszarów i koniec busa, a nie powstaje wprost z płyt, dostaje dla końca busa osobną taśmę (`BusBuilder.keepBelt`). Resztą obszary dzielą się
  po równo. W Factorio 2.1.28 (cztery pakiety po 60/min, 30% mniej miedzi) fioletowe ruszają w 30. zamiast w 50. minucie, a laboratoria robią przez
  110 minut o 9% więcej badań. Gdy brakuje 30% wszystkiego, badań jest o 17% więcej, a gdy tylko żelaza, o 12% mniej. Przy pełnych taśmach wynik się nie zmienia. Przy sześciu pakietach z płytek korzystają jeszcze jednostki
  przetwarzające, więc podział nie jest równy: piece dostają dwa razy tyle co moduły.
  Podobna taśma z węglem i żelazem obok hut się nie sprawdziła: fioletowe ruszały wcześniej, ale badań było w sumie mniej.
- **Taśmy zapełnione z jednej strony.** Koparki stojące po jednej stronie taśmy zapełniają tylko jej połowę. Bus liczył kiedyś na pełne taśmy z rudą,
  węglem i kamieniem. W Factorio 2.1.28 (sześć pakietów po 60/min, piece przy busie, ruda na jednej stronie) wszystkie pakiety spadały po godzinie
  do kilku procent planu na około pół godziny, a przy czterech pakietach po 100/min po 50 minutach. W fabryce na 150/min z centrum przepalania brakowało węgla i badań było 63%.
  Teraz wszystko, co przychodzi prosto z koparek, liczy się na jedną stronę taśmy (`BusBuilder.suppliedLanes`, `BusModulePlanner.partsFor`), tak samo jak w
  zwartej fabryce. Te same trzy fabryki osiągają po kolei co najmniej 83%, 88% i 95% badań po 30–40 minutach, a potem 99–100%. Main bus z piecami
  zajmuje za to o 18–20% więcej miejsca.
- **Zapas czerwonych pakietów.** Pakiet robiony prosto z płyt ma w main busie 25% maszyn więcej, niż wynika z planu, żeby po przestoju szybko
  nadrobił. Inne wyroby końcowe zapasu nie mają, bo zabierałyby składniki pozostałym. Zwarta fabryka nie dostaje dodatkowych pieców, więc tam
  czerwone pakiety z zapasem zabierały żelazo zielonym (97% planu) i zapasu nie ma.
- **Obie strony taśmy.** Maszyny często opróżniają tylko jedną stronę. Dlatego obszar, który bierze od 0,35 do 0,75 taśmy,
  ma dwa odgałęzienia, które spotykają się czołowo, a mniejszy bierze z boku. Oba sposoby opróżniają obie strony busa
  jednakowo. Wyrób, z którego ktoś jeszcze bierze, obszar oddaje na obie strony.
- **Wspólna taśma.** Kilka wyrobów razem zapełnia taśmę do 85%, bo ostatni znajduje na niej tylko luki. Przy planowanych
  100% trzecia część hut w środku busa stała, a na dole brakowało żelaza.
- **Przejścia między grupami.** Rozdzielacz, przez który materiał wchodzi do następnej grupy, ma priorytet wejścia dla
  taśmy, na którą wchodzi. Dosypuje więc tylko w luki. Bez tego obca taśma zabierała jej pół przepustowości, zator
  sięgał aż do hut i blokował 9–16% pieców, choć na dole brakowało żelaza.
- **Huty i ruda.** Piece i taśmy z rudą są policzone na wszystkie postawione maszyny, razem z zapasem. Dopóki taśmy się
  zapełniają, każda maszyna pracuje bez przerwy i bierze więcej, niż wynika z planu.

#### Krakowanie bierze olej ostatnie

We wspólnej rurze każda maszyna dostaje swoją część, więc krakowanie zabierało ciężki olej smarowi. Dopóki rafinerie pracują pełną parą, starcza dla wszystkich.
Gdy taśmy się zapełnią, rafinerie zwalniają i ciężkiego oleju jest mniej. Brakowało wtedy smaru, potem ramek robotów i żółtych pakietów. Laboratoria brały mniej
wszystkich pakietów, więc rafinerie zwalniały jeszcze bardziej. W fabryce gracza (sześć pakietów po 150/min) badania spadały tak w Factorio 2.1.28 ze 100% w 70. minucie do
77% w 130. minucie.

Pompa trzyma rurę za sobą pełną bez względu na to, ile zostało przed nią. Dlatego maszyny, które dzielą olej z krakowaniem, dostają go przez pompę i mają pierwszeństwo.
Nie trzeba do tego kabli ani warunków. Ta sama fabryka z jedną pompą trzyma 100% przez 150 minut.

- W zwartej fabryce i we wnętrzu obszaru busa pompa ze słupem jest osobnym blokiem między dwiema rurami (`BlockDivider.crackLast`, `Block.pump`).
- Na rurze, która biegnie main busem, `CrackingLast` wstawia pompę w gotową fabrykę. Wybiera miejsce, za którym są tylko maszyny z pierwszeństwem.
  Jeśli go nie ma, fabryka zostaje bez pompy i mówi o tym ostrzeżenie.

#### Za długie rury

Od wersji 2.0 w rurach połączonych bez pompy nic nie płynie, gdy zajmują więcej niż 320 kratek w poziomie albo w pionie. Sprawdzone w Factorio
2.1.28: 320 kratek w rzędzie działa, 321 już nie. Main bus i centrum przepalania mają własne pompy, ale o długości rury decyduje dopiero cała
fabryka: droga od krawędzi, piece obok i obrona. W fabryce gracza woda szła z lewej krawędzi przez piece i cały bus do rafinerii i zajmowała 343 kratki.

- `LongPipes` mierzy wszystkie rury gotowej fabryki, już razem z obroną, a przed roboportami. Rurę ponad limit dzieli pompą (`PipeNetwork` zna miejsca na nią).
- Pompa staje tylko tam, gdzie za nią potrzeba więcej, niż tam powstaje. Kierunek wynika więc z bilansu maszyn, wejść i wyjść, a nie z rysunku.
- Pierwszeństwo mają miejsca, przez które płynie do 1200/s, bo tyle przepuszcza jedna pompa, a wśród nich to, po którym zostają najkrótsze rury.
- Najpierw program szuka miejsca przy istniejących słupach. Jeśli go nie ma, prowadzi do pompy własne słupy.
- Gdy na pompę nie ma miejsca, eksport mówi o tym w ostrzeżeniu, a sprawdzenie połączeń pokazuje tę rurę na podglądzie.
- W 1.1 limitu nie ma, więc rury zostają bez zmian.

#### Balansery

Balanser rozdziela materiał równo na taśmy jednego przedmiotu, żeby żadna nie szła pusta, gdy inna stoi pełna. Składa
się z samych rozdzielaczy i stoi:

- na początku main busa, na taśmach z zewnątrz, bo gracz rzadko zasila wszystkie tak samo,
- pod ostatnim obszarem, który daje dany przedmiot, zanim ktoś z niego weźmie,
- przed wyjściami na dole.

| Taśmy | Budowa | Podział |
|---|---|---|
| 2 | jeden rozdzielacz | dokładny |
| 4 | 6 rozdzielaczy w 8 rzędach (sieć Beneša) | dokładny, a z każdych dwóch wejść pełne dwa wyjścia |
| 3 | 6 rzędów rozdzielaczy na zmianę z lewej i z prawej | różnica maleje poniżej 1/50 |
| 8, 16, 32… | wielostopniowa sieć Beneša łącząca również taśmy rozdzielone odstępami | dokładny w modelu rozdzielaczy |
| pozostałe szerokości | sieć z dodatkowymi wymianami najbardziej nierównych strumieni | docelowo do 2% od idealnego udziału w modelu |

W dodatkowych etapach generator porównuje udział każdego wejścia w strumieniach. Gdy wszystkie
pozostałe pary mają identyczne udziały, pomija zbędne rozdzielacze. Podstawowa sieć pozostaje
w całości, żeby zachować drogi dla materiału przy zablokowanych wyjściach.

Sieć obejmuje wszystkie taśmy danego materiału, nie tylko sąsiednie grupy. Jeśli od ostatniego pełnego balansowania nie było odgałęzienia, dołączenia ani zebrania strumienia, można wykorzystać istniejący balanser; dla szerokości innych niż potęgi dwójki tylko przy zapasie przepustowości. Testy obejmują nierówno zasilane i zablokowane wyjścia w rzeczywistym Factorio.

Przy maksymalnie 16 taśmach generator próbuje zamieniać miejscami kolumny sieci, żeby skrócić
poprzeczne odcinki. Kolejność rozdzielaczy na każdej taśmie pozostaje taka sama. Niezależne
połączenia mogą zaczynać się wcześniej, gdy obie taśmy i miejsce na skrzyżowanie są już wolne.

W układzie standardowym i ciasnym magistrala zwęża się po ostatnim dopływie materiału, jeśli
dalej są tylko odgałęzienia. Dla dwóch pozostałych odgałęzień wystarczą najwyżej dwie taśmy.
Jeżeli dwa odgałęzienia zasilają przeciwne strony tej samej taśmy, generator może uzupełnić
skrajną taśmę raz po obu odgałęzieniach. Tryb luźny zachowuje dodatkowe miejsce.

Między taśmami przed odgałęzieniem zostają rozdzielacze z priorytetem. Balanser dałby tam każdej taśmie po równo, a obszar
potrzebuje pełnej. Tak samo radzą [Tutorial: Main bus](https://wiki.factorio.com/Tutorial:Main_bus) i
[Balancer mechanics](https://wiki.factorio.com/Balancer_mechanics) na wiki gry.

Balanser nie doda materiału, którego nie ma, więc obszary też dzielą się tak, żeby każdemu starczyło trzy czwarte taśmy.
Tyle przechodzi tam, gdzie dwie taśmy wchodzą w trzecią z boków.
Maszyny, które podają sobie przedmioty (kable i układy), dzielą się razem.

### City blocks

Gracze dzielą taką bazę na kwadraty o boku będącym wielokrotnością chunka (32 pola). Każdy kwadrat robi jedną rzecz i ma własne
stacje, a dookoła biegnie dwutorowa ulica. Gdy czegoś brakuje, wkleja się obok drugi taki sam blok. `CityBuilder` robi to samo:

1. `CityWork` dzieli maszyny na części, każda na jeden wyrób. Kable miedziane i inne rzeczy, których nie opłaca się wozić, powstają w
   bloku, który ich używa. Małe części trafiają do wspólnego bloku, a za duże dzielą się na kilka jednakowych bloków.
2. Wnętrze bloku układa `CompactBuilder`, tak jak zwartą fabrykę.
3. `CityYard` stawia stacje jedna pod drugą, co 8 pól. Przywożenie jest u góry bloku, wywożenie u dołu.
4. `CityMap` ustawia bloki tak, żeby pociągi jeździły jak najkrócej. W górnym rzędzie są bloki, do których gracz doprowadza
   surowce, a w dolnym te, z których odbiera produkty.
5. `RailNet` kładzie ulice, skrzyżowania i sygnały, a `CityPower` duże słupy.

Bok bloku to 96, 128 albo 160 pól (`logistics.cityBlockSize`), licząc od środka ulicy do środka następnej. Bez wyboru program buduje
miasto w każdym rozmiarze i bierze to, które zajmuje najmniej miejsca. Miasto może mieć 120 000 budynków, a inne fabryki 60 000.

#### Pociągi

- Każdy pociąg ma lokomotywę i dwa wagony i wozi jeden przedmiot. Na każdą stację załadunku przypadają dwa: jeden się ładuje, drugi
  wiezie towar albo czeka za nim.
- Stacje tego samego przedmiotu mają tę samą nazwę, dlatego dostawiony blok działa bez zmian w rozkładach.
- Stacja rozładunku liczy, ile pełnych ładunków zmieści się w jej skrzyniach, i na tyle pociągów ustawia limit. Im ma mniej, tym
  wyższy ma priorytet, więc towar jedzie najpierw tam, gdzie go brakuje. Robią to trzy kombinatory arytmetyczne.
- Spośród pustych stacji pierwszeństwo ma najmniejszy odbiorca: priorytet pustej stacji to od 100 u największego do 200 u
  najmniejszego. Przy równych priorytetach pociąg jedzie do najbliższej, a w mieście z czterema pakietami jedyny blok z podajnikami przez
  to przez 40 minut nie dostał ani jednego układu. Jeden ładunek starcza mu na długo, więc pozostali prawie na tym nie tracą.
- Stacja zamawia następny ładunek, gdy zapasu zostało na 4 minuty, a największe wcześniej, gdy mieści się drugi cały ładunek. Gdy każda
  trzymała dwa ładunki, mali odbiorcy gromadzili towar na godziny.
- Ruch jest prawostronny. Tor stacji odchodzi od ulicy w prawo i w prawo do niej wraca, więc żaden pociąg nie przecina drogi jadącym z przeciwka.
- Przed skrzyżowaniem stoi sygnał łańcuchowy, a za nim jest miejsce na cały pociąg. Pociąg nie wjedzie na skrzyżowanie, którego nie może opuścić.
- Między torami stacji stoją sygnały, więc pociąg wyjeżdżający z jednej nie wstrzymuje pozostałych.
- Stacje dla surowców są zwrócone wyjazdem do środka miasta. W pierwszej wersji pociągi wyjeżdżały na ulicę na skraju i przy sześciu
  pakietach stało tam w korku średnio 25 ze 157.
- Tankują tylko puste pociągi, na stacjach „Tankowanie”. Załadowany mógłby zastać wszystkie cele pełne i zablokować dystrybutor
  reszcie. Z tego powodu stanęło całe miasto w jednej z pierwszych prób.

Bloki laboratoriów dostają pakiety pociągami. Miejsce laboratoriów, centrum przepalania i kierunek busa nie mają tu znaczenia, więc okno ich nie pokazuje.

Miasto ma więcej maszyn na półprodukty, niż wymaga plan: tyle, ile naraz zużyją wszyscy odbiorcy pracujący pełną parą, czyli od 15%
do 50% więcej. Pakiety do laboratoriów mają 30% zapasu, a inne fabryki 5%. Skrzynie i pociągi mieszczą dużo więcej niż taśmy i to wszystko
trzeba najpierw wyprodukować. Dopóki szybkie maszyny zapełniają swoje skrzynie, najwolniejszy pakiet dostaje za mało. Równy zapas 30%
na wszystkim nie pomagał, bo odbiorcy przyspieszali razem z dostawcami. Te maszyny mieszczą się prawie zawsze w tych samych blokach. Taśmy w bloku są
liczone na 15% większy strumień, a podajniki między skrzyniami a taśmą na 30%, bo inaczej to one ograniczały zapasowe maszyny: jedyny blok
z układami elektronicznymi robił równo 30 na sekundę, czyli tyle, ile plan, i żółte pakiety spadały na godzinę do 50%.

Miasto na małe ilości rusza najdłużej, bo jego skrzynie i taśmy są tak samo długie. Sześć pakietów po 30/min dochodziło w symulacji do celu
ponad 2 godziny, a miasto z samych części do budowania zapełniło ostatnią skrzynię (rozdzielacze, 2/min) po 140 minutach.

Części książki schematów nie rozcinają pociągów ani przewodów kombinatorów: całość trafia do ostatniej z części, na których leży.

### Fabryka części do budowania

W „Dodaj” cel „Części do budowania” robi to, z czego buduje się resztę: taśmy, przejścia podziemne, splittery, rury, podajniki, maszyny montażowe, piece i słupy. Gracz zaznacza poziomy, wpisuje, ile sztuk ma czekać w skrzyni i w ile minut skrzynie mają się napełnić. Niczego nie zaznaczamy ani nie podpowiadamy za niego.

- Cel z polem `stock` kończy się podajnikiem i żelazną skrzynią z ograniczeniem slotów (`bar`), a nie taśmą. Pełna skrzynia zatrzymuje produkcję. Limit jest zaokrąglony do pełnych stosów, najwyżej 32 sloty.
- Gracz mówi, jakie ma maszyny montażowe i najlepsze podajniki (`logistics.bestInserterId`). Lepszych eksport nie użyje. Gdzie podajnik nie nadąża, stawiamy więcej maszyn. Podajniki dobieramy do planowanego obciążenia z zapasem 25%, a nie do pełnej szybkości maszyny, bo inaczej wolna fabryka dostawała szybkie podajniki bez potrzeby.
- Petroleum gas i lubricant wchodzą rurą z zewnątrz (`importedItems`). Rafineria robi kilka cieczy naraz i staje, gdy choć jedna nie ma gdzie płynąć. W próbie w grze zapełniona skrzynia niebieskich taśm zatrzymała odbiór lubricantu, przez to petroleum i bulk insertery.
- Do części lepsza jest zwarta fabryka. Main bus dla tych samych części zużył 1432 zamiast 384 taśm, 4181 zamiast 1069 i 9663 zamiast 3038.

Sprawdzone w Factorio 2.1.28 na skrzyniach planowanych na 10 minut: przy żółtych i czerwonych częściach wszystkie były pełne po 30 minutach i zatrzymały się na limicie. Fabryka wszystkich 18 części, z niebieskimi włącznie, miała pełne skrzynie po 50 minutach.

#### Linia części obok fabryki

Przy każdej innej fabryce okno „Dodaj” pyta, czy postawić obok linię części. To osobna produkcja, z której gracz bierze podajniki, maszyny, rury i taśmy ze skrzyń. Na schemacie jest grupą o id `group/parts-line-…` i po tym poznaje ją eksport (`PartsLine`).

- **Nie dzieli z fabryką niczego poza prądem.** Ma własne wejścia rudy i własne piece, także gdy fabryka dostaje gotowe płyty. Pełne skrzynie nie zatrzymają więc fabryki, a opróżnianie ich jej nie spowalnia.
  - Płyty i półprodukty, które fabryka ma dostawać z zewnątrz (`importedItems`), linia i tak robi sama (`ownImports`). Z zewnątrz bierze tylko płyny i to, czego na tej planecie nie da się zrobić.
  - „Uzupełnij składniki” i „Dopasuj ilości” nigdy nie łączą linii z fabryką (`LayoutCompleter`). Brakujące piece dostawia się w tym bloku, w którym ich brakuje.
  - „Schemat fabryki” rysuje linię od nowa jako linię (`drawnLineOf`). Jej części nie trafiają na main bus razem z celami z kalkulatora.
  - „Części do budowania” dodane obok innej fabryki też są takim blokiem, w grupie `group/parts-line-stock-…`. Od linii różni je to, że maszyny mają tylko zapełnić skrzynie na czas, więc mogą czekać na składniki. Sama fabryka części w zwartym układzie również zawsze ma piece u siebie.
- **Maszyny części pracują bez przerwy**, dopóki w skrzyni jest miejsce. Cel z polem `nonstop` podnosi ilość do tego, co robią całe maszyny (`NonstopTargets`), a cały łańcuch przed nimi jest liczony na tę ilość.
- **Gracz podaje tempo** każdej części, na minutę albo na sekundę, i widzi obok, ile naprawdę wyjdzie, bo stają całe maszyny. Limit w skrzyni jest osobny, a bez niego zapełnia się cała skrzynia.
- **Podajniki bywają wolniejsze od maszyny.** Części powstają w pół sekundy z wielu składników. `DesignedPace` mówi, ile czasu maszyna przepracuje z podajnikami gracza. Gdy wolniejsza maszyna zrobi co najmniej 80% tego samego, stawiamy ją zamiast szybszej. Pozostałe przypadki, np. maszyny montażowe i rury podziemne, okno wymienia z procentem.
- Plan zakłada podajniki 1,4 raza szybsze niż w najgorszym razie. Tyle nabierały w grze, a zaplanowane na mniej zabierały składniki maszynom stojącym dalej.
- **Każdy rodzaj części ma swoją sekcję**, a wszystkie sekcje tworzą jeden blok: taśmy, przejścia podziemne, splittery, rury, podajniki czerwone z żółtymi, niebieskie, najmocniejsze, maszyny, piece i słupy. Klient liczy i rysuje każdą sekcję osobno (`partsLinePlans`), z własnymi piecami i półproduktami, i wkłada je do jednej grupy. Eksport poznaje sekcje po tym, że nic ich nie łączy (`PartsLine.sections`).
- **Blok jest niski** (`SectionPacker`). Sekcje stoją w dwóch rzędach, tyłem do siebie, ze skrzyniami po obu stronach przejścia szerokiego na co najmniej 4 pola. Ruda wchodzi z zewnątrz do obu rzędów. Z podziałów na rzędy wygrywa ten, który zajmuje najmniej miejsca i nie jest wyższy niż szerszy. Przy poziomej fabryce wejścia pozostają z lewej; algorytm porównuje także kolejność rzędów według liczby portów i ich gęstości, uwzględniając długość dojść w ocenie. Wcześniej linia ponad 7500 pól maszyn stawała się rzędem identycznych kopii. Teraz dzieli się tak najwyżej pojedyncza sekcja, a jej części układa się jak zwykłe sekcje. To samo spotyka linie narysowane przed podziałem na sekcje.
- **Wspólne wejścia** (`InputTrunks`): w każdym rzędzie najwyżej dwie taśmy albo rury rozwożą po sekcjach to, co łączy najwięcej wejść. Więcej takich taśm oszczędzało niewiele wejść, a blok rósł o 4 pola na każdą.
- **Strona jest do wyboru** (`partsLineSide`): z lewej, z prawej, u góry albo u dołu, zawsze na mapie, także gdy fabryka jest obrócona. Blok stoi 10 pól od fabryki, żeby było widać, że to dwa osobne bloki, w środku jej obrony, i sam się nie obraca. Taśmy, które wychodziłyby z jednego na drugie, `SideExits` wyprowadza między nimi na boki.
- Sama linia („Co przenieść”) układa się tak samo, niezależnie od wybranego układu fabryki.
- Gdy fabryka jest podzielona na kilka kopii, linii w nich nie ma, a ostrzeżenie odsyła do „Co przenieść”, żeby wkleić ją raz.
- Gdy jeden podajnik nie nadąża z odbiorem części, przy końcu taśmy stoi kilka skrzyń (`StockChests`).

Sprawdzone w Factorio 2.1.28 obok fabryki czerwonych i zielonych pakietów po 60 na minutę, z opróżnianymi skrzyniami: po 40 minutach rozruchu do ośmiu skrzyń trafiało od 91% do 108% planowanej liczby części, a fabryka robiła 100–102% pakietów. Ta sama linia zaplanowana na wolniejsze podajniki dawała żółtych taśm o 23% mniej od planu i ani jednej rury.

Blok z siedmiu sekcji z dwunastoma rodzajami części nad zwartą fabryką, w tej samej wersji i po 40 minutach rozruchu: do skrzyń trafiało od 97% do 107% planu, a pakietów było 100–102%. Mniejszy blok pod main busem i z prawej strony zwartej fabryki dawał 100%. Osiemnaście rodzajów części, wszystkie tiery do niebieskiego: 292 × 175 pól zamiast 322 × 142, a przy większym tempie 318 × 177 zamiast 370 × 133. Sekcje nie dzielą półproduktów, więc blok zajmuje do 15% więcej ziemi, ale jest krótszy.

### Co trzeba mieć, żeby zbudować fabrykę

Okno „Przenieś do gry” liczy wszystkie części blueprintu razem z modułami i podłożem, dla każdej wklejonej kopii. Gracz wpisuje, ile czego ma, i widzi braki. Puste pole znaczy zero. Stan posiadania leży w przeglądarce, osobno od projektu, bo nie zmienia żadnej fabryki. Modułów w beaconach lista nie liczy i o tym mówi.

„Zaplanuj fabrykę brakujących części” otwiera „Dodaj” z zaznaczonymi brakami, najwyżej po jednej skrzyni każdej części. Czas i resztę wybiera gracz. Gdy na planie stoi kilka niezależnych fabryk, w oknie eksportu wybiera się, którą przenieść, żeby fabrykę części wkleić jako pierwszą.

### Laboratoria

Gdy na schemacie są laboratoria, `LaboratoryField` stawia je obok gotowej fabryki, w obu układach tak samo:

- **Dwa rodzaje pakietów na jednej taśmie**, każdy na swoim pasie, od najniższego tieru. Sześć pakietów to trzy taśmy. Trzy
  rodzaje na taśmie wymagałyby mieszania ich na jednym pasie, a wtedy pakiet, którego bieżące badanie nie używa, zatrzymuje pozostałe.
  W Factorio 2.1.28 z czerwonymi i zielonymi na jednym pasie badania stawały na stałe, gdy zielone ruszyły 5 minut później albo
  było ich o 5% mniej: czerwone zapełniały pas. Na osobnych pasach obie próby dały 100%.
- W obu układach każda wspólna taśma biegnie tuż pod maszynami i zbiera swoje pakiety ze wszystkich modułów fabryki, a taśmy do
  niższych wspólnych taśm przechodzą pod spodem (`PackChannel`). Sześć pakietów to więc trzy długie taśmy, a nie po jednej z
  każdego wyjścia. Laboratoria stoją tam, gdzie wspólne taśmy skręcają.
- Taśma pozostaje prosta, a pakiety wjeżdżają na nią z boku, więc trafiają tylko na bliższy pas. Na dalszy pas prowadzi
  przejazd pod taśmą i zakręt po drugiej stronie.
- W większości schematów laboratoria stoją między wiązkami po najwyżej dwie taśmy. Bliższą obsługuje zwykły podajnik, dalszą
  długi. Bez trzeciej taśmy wystarcza jedna wiązka na dwie kolumny.
- Do laboratoriów trafia każdy pakiet, który wychodzi z fabryki, także niepotrzebny w badanej technologii. Dzięki temu w grze
  można zmienić badanie bez przebudowy. Pakiety, których fabryka nie robi, mają wejścia z boku, tuż pod maszynami.
- Inne wyroby, na przykład nadmiar z rafinerii, wychodzą wtedy z boku zamiast u dołu.

Ograniczenia:

- Najwyżej osiem rodzajów pakietów. Przy większej liczbie laboratoria trafiają na listę maszyn do postawienia ręcznie.
- Jeden pas przewozi około 425 sztuk pakietu na minutę na żółtej taśmie i 855 na czerwonej. Szybsza fabryka dzieli się na
  kilka równych (niżej).
- Technologię wybiera się w grze, bo blueprint jej nie zapisuje.
- W main busie z sześcioma pakietami, z których badanie nie używa wojskowego, pakiet użytkowy dochodził w grze do 89% celu,
  bo na końcu magistrali brakowało miedzi. Gdy badanie używa wszystkich sześciu, cel jest osiągnięty.
- Kilka badań na schemacie daje jedno wspólne pole laboratoriów, a gra bada jedną technologię naraz.

#### Schematy laboratoriów

Gracz wybiera schemat przy tworzeniu fabryki albo w oknie eksportu (`laboratoryScheme` w planie). Wzorem były bazy graczy:
[testy łańcuchów](https://forums.factorio.com/viewtopic.php?p=265346), [laboratoria bez robotów](https://forums.factorio.com/viewtopic.php?p=589402)
i [siedem pakietów na taśmach](https://forums.factorio.com/viewtopic.php?p=429638).

| Schemat | Jak działa | Beacony na laboratorium |
|---|---|---|
| Każde przy taśmie (`DIRECT`, domyślny) | każde bierze wszystkie pakiety prosto z taśm | – |
| Pary między taśmami (`PAIRS`) | dwa obok siebie podają sobie to, co wzięły ze swojej strony | – |
| Łańcuchy po cztery (`CHAINS`) | to samo przez cztery laboratoria | – |
| Wspólne beacony (`SHARED_BEACONS`) | pary, rząd beaconów co dwa rzędy laboratoriów | 4 |
| Rzędy beaconów (`BEACON_ROWS`) | pary, rząd beaconów nad i pod każdym rzędem | 8 |
| Pierścienie beaconów (`BEACON_RING`) | pojedyncze laboratorium z taśmą z każdej strony, sąsiedzi dzielą beacony | 12 |

Wymiary samego bloku przy cyklu 60 s, bez premii i ze średnimi słupami. W każdym beaconie są dwa Speed module 3:

| Schemat | 60 SPM, 6 pakietów | 300 SPM, 2 pakiety | 300 SPM, 6 pakietów |
|---|---|---|---|
| Każde przy taśmie | 60 lab., 35×45 | 300 lab., 64×69 | 300 lab., 81×84 |
| Pary | 60 lab., 34×39 | 300 lab., 61×69 | 300 lab., 66×84 |
| Łańcuchy | 60 lab., 40×33 | 300 lab., 67×60 | 300 lab., 58×84 |
| Wspólne beacony | 15 lab. i 30 beaconów, 31×34 | 75 i 100, 55×61 | 75 i 100, 55×67 |
| Rzędy beaconów | 12 lab. i 40 beaconów, 31×36 | 58 i 150, 55×70 | 58 i 150, 55×76 |
| Pierścienie | 10 lab. i 72 beacony, 50×41 | 49 i 288, 73×81 | 49 i 288, 80×81 |

- Najmniej miejsca zajmują wspólne beacony. Pierścienie dają najszybsze laboratoria, ale biorą najwięcej miejsca i prądu.
- Każdy układ sprawdza wszystkie wysokości i bierze najbliższą kwadratu, która nie wystaje poza szerokość fabryki (`LaboratoryRows`, `LaboratoryRing`).
- Przy trzech i czterech taśmach każdy koniec łańcucha dostaje inne pakiety. Podajniki między laboratoriami mają wtedy filtry,
  a niepełny łańcuch jest uzupełniany, bo inaczej części laboratoriów brakowałoby pakietów. Bez filtrów dwa przeciwne podajniki
  przenosiłyby w kółko ten sam pakiet.
- Dłuższych łańcuchów nie ma: według testów graczy przy 10 laboratoriach tracą około 5%, a przy 20 już 14%.
- Liczba beaconów wynika ze schematu (`BeaconPattern`), a gracz wybiera tylko moduły w nich. Kalkulator i blueprint biorą ją z
  tego samego miejsca. Zmiana schematu albo modułów w oknie eksportu dopasowuje na schemacie liczbę laboratoriów i nic więcej.
- W Factorio 1.1 długi podajnik nie ma filtra, więc rzędy beaconów mają przerwy i do laboratorium sięga ich 3 albo 6.
- Biolab ma 5×5 pól, więc sięga do niego 5, 10 albo 16 beaconów.
- W pierścieniach taśma idzie wężykiem przez wszystkie laboratoria i chowa się pod beaconami. Przy czterech taśmach
  podstacja nie ma tam miejsca, więc jedna z taśm chowa się jeszcze raz obok laboratorium, a podajnik bierze pakiety z końca
  taśmy podziemnej (`LaboratoryRing`, `room`). Blok ma przez to te same wymiary.
- Każdy schemat działa z małymi i średnimi słupami oraz z podstacjami. Gdy prosta droga między słupami jest zabudowana,
  `PowerGrid` szuka najkrótszej drogi dookoła. Dużego słupa nie ma na liście, bo w grze zasila tylko pole wokół siebie.
- Laboratoria w schemacie z beaconami muszą być jednego rodzaju i mieć te same beacony.
- Układu z robotami i skrzyniami nie ma, bo program łączy wszystko taśmami.

### Zapas maszyn

Blueprint ma o 5% maszyn więcej, niż wymaga plan (`RowTask.SPARE`), chyba że zaokrąglenie w górę już dało taki zapas. Dotyczy to też
części, na które `StreamDivider` dzieli duże strumienie. Gotowe produkty i pakiety zapasu nie mają, bo ich nadmiar
zabierałby składniki pozostałym. Bez zapasu maszyny zajęte przez cały czas nie nadążały z zapełnianiem taśm i
magazynów innych maszyn. Zwarta fabryka z sześcioma pakietami przez kilka godzin gry robiła wtedy 90% planu, a przy 10 SPM nie doszła do
celu nawet po ośmiu godzinach. Kalkulator i schemat podają dalej liczbę maszyn bez zapasu.

Maszyny, które biorą ten sam płyn co kraking (np. smar z ciężkiego oleju), są planowane na najwyżej 60% czasu (`PlanReader.addMachinesBesideCracking`).
Kraking zabiera płyn od razu, więc reszta dostaje tylko część. Bez tego brakowało smaru na silniki elektryczne, żółtych
pakietów było 72% planu, a rafinerie stawały, bo nikt nie brał gazu.

W main busie maszyny półproduktów i piece nadążają za wszystkimi postawionymi odbiorcami, a nie tylko za planem (`RushSupply`). Dopóki
długie taśmy się zapełniają, co trwa godzinami, każda maszyna pracuje bez przerwy. Maszyny są w całości, więc razem biorą więcej, niż wynika z planu.
Przy 200 SPM maszyny jednostek przetwarzających (processing unit) i pieców elektrycznych brały o 11-12% więcej czerwonych płytek, a na końcu szyny
brakowało ich na moduły produktywności: fioletowych pakietów powstawało 92% planu. Maszyn jest najwyżej o 15% więcej, niż wymaga plan, bo
w małej fabryce jedna maszyna zajęta przez dziesiątą część czasu żądałaby dziesięć razy za dużo. Rafinerie i kraking też rosną, inaczej
brakuje gazu na plastik, a przez to znowu czerwonych płytek. Liczba maszyn jest zaokrąglana w górę: z trzema zamiast czterech
maszyn kół zębatych silniki, a za nimi niebieskie pakiety, stały jedną trzecią czasu. Liczy się to osobno dla każdego z równych blueprintów, bo podział planu jeszcze
raz zaokrągla maszyny w górę. Piece mają swój zapas wcześniej, dla całego planu i bez tego ograniczenia (`PlanReader.addFurnaces`), bo płyty idą do wszystkiego.

Rafinerii i krakingu może być o jedną więcej, niż wynika z tych 15%. W małej fabryce jest ich po jednej lub dwie, a jedna maszyna do siarki
z modułami bierze przez godzinę cztery razy więcej gazu, niż wymaga plan, i plastiku powstawało 68% planu. Z dodatkową rafinerią fabryka
sześciu pakietów po 20/min zaczyna badania w 20. minucie, a przed zmianami w 80.

Duża zwarta fabryka składa się z kilku równych części i w każdej maszyny zaokrąglają się w górę. Gdy odbiorcy biorą przez to o ponad 5% więcej, niż
robią producenci, producentów jest więcej także tu (`RushSupply.inParts`). Dotyczy to tylko półproduktów z co najmniej 10 maszyn, bo piece, olej i pojedyncze
maszyny (np. koła zębate) w pomiarach nadążały, a zwarta fabryka ma nie rosnąć. Bez tego przy 200 SPM z modułami wydajności energetycznej ostatnie maszyny
czerwonych płytek stały bez zielonych, a fioletowych pakietów było 88% planu.

Maszyna z modułami szybkości potrzebuje czasem więcej, niż zdążą podać podajniki, które się obok niej mieszczą, albo robi więcej,
niż zabierze jeden pas taśmy. Wtedy `PlanReader.addMachines` rozkłada tę samą pracę na więcej maszyn, najwyżej cztery razy więcej. Przepisy, które biorą setki sztuk naraz (np. reaktor jądrowy), zostają przy liczbie z planu,
a eksport ostrzega, że będą wolniejsze. Gdy jedna maszyna bierze więcej niż jeden pas
taśmy, `BeltLinePlanner` daje jej całą taśmę.

Zwarta fabryka zostawia ten sam zapas na taśmach: użytkownicy jednej taśmy biorą najwyżej 95% / 1,05 jej przepustowości
(`StreamDivider.capacity`, `BeltLinePlanner.assignUsers`). Zapas maszyn nic nie daje, gdy taśma z surowcem jest zaplanowana na styk.
Przy 200 SPM trzy maszyny plastiku na końcu taśmy stały przez to bez węgla, a czerwonych płytek (advanced circuit) powstawało
82-95% planu. Z zapasem na taśmach powstaje 105-107%, a fabryka zajmuje tyle samo miejsca. Dotyczy to też taśm z zewnątrz, choć te są pełne: ich użytkownicy biorą więcej,
niż wynika z planu, dopóki wszystkie taśmy się nie zapełnią.

Centrum pieców też liczy płyty dla wszystkich postawionych odbiorców (`SmeltingCentre.headroom`), a taśma z płytami do fabryki dostaje tyle
pieców, żeby była pełna, nie tylko w 95%. Zaplanowany zapas na taśmie zostaje wtedy naprawdę do użycia. Bez tego maszyny na
końcu taśmy (rury, silniki) czekały na żelazo, a niebieskich pakietów było 68% planu.

### Gdzie stoją laboratoria

Gracz wybiera stronę (z lewej, z prawej, u góry, u dołu) przy tworzeniu fabryki albo w oknie eksportu. Na podglądzie eksportu może
też przeciągnąć cały blok laboratoriów z podajnikami i taśmami. Wybór zapisuje się w planie (`laboratoryPlace`): strona albo
odległość w polach od lewego górnego rogu fabryki. Bez wyboru laboratoria stoją u dołu.
W oknie eksportu Ctrl+Z i Ctrl+Y (albo przyciski pod podglądem) cofają i ponawiają zmiany miejsca od otwarcia okna.

- Blok powstaje osobno i jest potem stawiany w całości, w razie potrzeby odbity w poziomie lub w pionie, żeby taśmy wchodziły
  do niego z bliższej strony.
- `PackRoute` prowadzi wspólne taśmy jedną wiązką dookoła fabryki. Kolejność taśm w wiązce się nie zmienia, więc nigdy się nie krzyżują.
- Laboratoria z lewej to lustrzane odbicie układu z prawej: pakiety zbierają się wtedy po drugiej stronie.
- Gdy laboratoria stoją u góry, wejścia fabryki biegną prosto w górę obok nich, a laboratoria stoją przy prawej krawędzi. Jeśli
  się obok nie mieszczą albo byłoby to dłuższe, wejścia skręcają i zaczynają się przy lewej krawędzi.
- Blok nie stanie na fabryce. Upuszczony na niej trafia obok, na najbliższą stronę, z przejściem na taśmy i słupy. Najdalej stoi
  200 pól od fabryki.
- Przy bardzo dużej fabryce podgląd nie jest rysowany, więc zostaje wybór strony.

### Science per minute i bardzo duże fabryki

SPM to liczba sztuk każdego pakietu na minutę, które fabryka robi, a laboratoria zużywają. Technologii się nie wybiera: liczba
laboratoriów wynika z SPM i długości cyklu badania (niżej). Premie laboratoriów nie zmieniają liczby pakietów. Dają za to więcej
badań (w społeczności: eSPM) i okno podaje, ile. Za megabazę uchodzi zwykle
1000 pakietów na minutę ([słownik na wiki](https://wiki.factorio.com/Glossary)).

Fabryka, która nie zmieści się w 60 000 budynków albo której pakiety nie zmieszczą się na jednym pasie, powstaje jako kilka
równych fabryk (`BuildTask`). Odpowiedź podaje w `copies`, ile razy wkleić ten sam blueprint, a wejścia i liczby dotyczą jednej z nich.
Sześć pakietów przy 1000 SPM i czerwonych taśmach to 6 zwartych blueprintów albo 13 z main busem, po około 52 000 budynków.

#### Ile laboratoriów na ile pakietów

`laboratoria = SPM / 60 × cykl w sekundach / szybkość laboratorium` ([wiki](https://wiki.factorio.com/Lab)). Cykl zależy od technologii i ma
od 5 do 60 s (jedna w Space Age 120 s). Domyślnie liczymy 30 s (`usualCycle`), na życzenie gracza: tyle ma większość technologii, przy
każdym zestawie pakietów. Wcześniej domyślny był najdłuższy cykl, więc zwykle połowa laboratoriów stała. Gracz może wybrać dłuższy.
Przy technologii dłuższej niż wybrany cykl część pakietów poczeka na taśmach. Dotyczy to najbardziej sześciu pakietów, bo 60 s ma tam co
piąta technologia, w tym badania bez końca.

*Lab research speed* skraca cykl: `30 s / (1 + premia)`, a premia modułów szybkości mnoży się osobno. Liczby z
[wiki](https://wiki.factorio.com/Lab_research_speed_(research)) i danych gry, bez modułów:

| Poziom | premia łącznie | cykl 30 s trwa | laboratoria na 100 SPM |
|---|---|---|---|
| żaden | 0% | 30 s | 50 |
| 1 | 20% | 25 s | 42 |
| 2 | 50% | 20 s | 34 |
| 3 | 90% | 15,8 s | 27 |
| 4 | 140% | 12,5 s | 21 |
| 5 | 190% | 10,3 s | 18 |
| 6 | 250% | 8,6 s | 15 |

Druga przyczyna nadmiaru to premia *Lab research speed*. Okno pyta o zbadany poziom i nie zgaduje go, a przy każdym poziomie i
cyklu podaje liczbę laboratoriów. Dla 100 SPM z czterech pakietów: 100 przy 60 s bez premii, 50 przy 30 s, 21 przy 30 s i poziomie 4.

| SPM | cykl 60 s | cykl 30 s | 60 s z Lab research speed 6 (+250%) |
|---|---|---|---|
| 10 | 10 | 5 | 3 |
| 60 | 60 | 30 | 18 |
| 100 | 100 | 50 | 29 |
| 300 | 300 | 150 | 86 |
| 1000 | 1000 | 500 | 286 |

### Podłoże

Pod fabryką można położyć cegły, beton albo ulepszony beton (betony także w pasy), po których postać chodzi szybciej o
30, 40 albo 50%. Lista i prędkości pochodzą z danych gry. Wybór jest w oknie dodawania fabryki i w oknie eksportu,
zapisuje się w planie (`flooringId`), a na początku nic nie jest wybrane. Na platformie kosmicznej wyboru nie ma, bo
nikt po niej nie chodzi.

`BlueprintExporter` pokrywa cały prostokąt między skrajnymi budynkami, więc blueprint nie zajmuje więcej miejsca, a
przejścia między blokami też są utwardzone. Okno eksportu podaje, ile sztuk potrzeba: jedną na pole. Nie ma ich w
kosztorysie planera, bo powierzchnia jest znana dopiero po ułożeniu fabryki.

Na serwerze Factorio 2.1.28 (Space Age) i 1.1.110 wklejono małą fabrykę na każdym z pięciu podłoży, a w 2.1.28 także
main bus sześciu pakietów z 236 913 polami ulepszonego betonu. Gra przyjęła każde pole i każdy budynek.

### Sieć logistyczna

Roboport ma dwa kwadraty zasięgu: w większym (110 × 110 pól) roboty budowlane naprawiają, odbudowują i stawiają
blueprinty, a w mniejszym (50 × 50) roboty logistyczne noszą przedmioty między skrzyniami. Roboporty, których mniejsze
kwadraty się stykają, tworzą jedną sieć i dzielą się robotami oraz zawartością skrzyń. Gdy technologia robotów
budowlanych jest zbadana, zniszczony budynek zostawia ducha, a robot przynosi nowy ze skrzyni sieci. Uszkodzony naprawia
zestawem naprawczym, też z tej skrzyni.

Wybór jest pod stroną main busa w oknie dodawania fabryki i w oknie eksportu, zapisuje się w planie (`robots`), a na
początku nic nie jest zaznaczone. Na platformie kosmicznej go nie ma, bo roboporty tam nie działają.

| Wybór | Co obejmuje całą fabrykę |
| --- | --- |
| Bez robotów (`NONE`) | nic |
| Naprawa i budowa (`REPAIR`) | zasięg budowy |
| Naprawa, budowa i transport (`TRANSPORT`) | zasięg budowy i, na ile starcza wolnych miejsc, zasięg transportu |
| Skrzynie i warsztat (`WORKSHOP`) | jak `TRANSPORT`, a do tego skrzynie z produktami fabryki i warsztat części zapasowych |

`RoboportPlacer` działa na gotowym układzie, więc maszyny i taśmy nie zmieniają miejsc:

1. Szuka wolnych kwadratów 4 × 4 w fabryce i tuż przy jej brzegu.
2. Kładzie na fabrykę równą kratę i przy każdym jej punkcie bierze najbliższe wolne miejsce.
3. Dokłada roboporty tam, gdzie czegoś brakuje, i łączy je w jedną sieć. Sąsiednie zasięgi nachodzą na siebie co
   najmniej o 2 pola, żeby sieć nie zależała od styku na jedno pole.
4. Usuwa te, bez których zasięg się nie zmienia. Zostają co najmniej dwa, bo jedynego nie miałby kto odbudować.

Gdy fabryka ma obronę, roboporty stoją wewnątrz pierścienia, przejścia od bram zostają wolne, a zasięg budowy obejmuje także
mur, miny i wieżyczki. Przy transporcie `RoboportPlacer` dokłada roboporty, aż dosięgną każdej skrzyni z zamówieniem. Gdy
któraś zostanie poza zasięgiem, okno eksportu to powie.

`RobotStation` podłącza roboporty do słupów i stawia co najmniej cztery skrzynie magazynowe (storage chest) tam, gdzie sięgają dwa
roboporty. Gdy jeden zginie, drugi nadal wydaje części. Okno eksportu wymienia, co włożyć: po 10 robotów
każdego rodzaju na roboport, zestawy naprawcze, około 2% budynków każdego rodzaju i pierwszą amunicję. W Factorio 2.x roboporty z
blueprintu zamawiają swoją część robotów, więc wszystkie można włożyć do jednego. W 1.1 trzeba je rozłożyć.

**Skrzynie i warsztat.** Roboty biorą przedmioty ze skrzyń provider i storage, zanoszą je do requesterów, a rzeczy rozebrane i
zabrane graczowi odkładają do storage. Przy `WORKSHOP` dochodzą dwie rzeczy:

- `ItemOffers` stawia skrzynie passive provider przy maszynach i przy taśmach wejściowych. Podajnik bierze produkt prosto z maszyny, a
  skrzynia ma odblokowane jedno pole, więc po zapełnieniu jednego stosu fabryka pracuje, jakby jej nie było. Jeden wolny piec to za mało na
  cały warsztat, więc tego samego przedmiotu szuka się przy kilku maszynach (najwyżej 4), aż razem dają 1 sztukę na sekundę.
  Skrzynia staje tylko na wolnym polu z prądem albo z miejscem na słup. W zwartej fabryce przy części maszyn takiego nie ma.
- `Workshop` stawia obok fabryki po jednej maszynie na każdą część, którą da się zrobić z tych przedmiotów, i na brakujące
  półprodukty. Każda ma requester ze składnikami na 2 sztuki (najmniej 10) i provider na wynik. Podajnik wyniku pracuje, gdy sieć
  ma mniej niż ustalony zapas (warunek logistyczny), więc nic nie powstaje bez końca. Zapas jest taki sam jak lista części do
  włożenia, razem z amunicją.

Warsztat nie robi robotów, części wymagających cieczy, przedmiotów, które się psują, ani budynków wyższej jakości. Okno eksportu wymienia, co gracz
dokłada sam. Pierwszy zapas i tak warto włożyć ręcznie, bo warsztat robi go około godziny.

Ograniczenia:

- Bez warsztatu fabryka nie dorabia części zapasowych, a robotów nie robi nigdy. Gdy magazyn się opróżni, duchy czekają.
- W zwartej fabryce brakuje wolnych miejsc, więc transport obejmuje w niej 84–88% powierzchni, a przy main busie 98–99%.
  Zasięg budowy był pełny w każdej sprawdzonej fabryce.
- Prądu roboportów (50 kW każdy, do 5 MW podczas ładowania) nie ma w bilansie planera, bo ich liczba jest znana dopiero
  po ułożeniu. Podaje go okno eksportu.
### Obrona

Dookoła fabryki można postawić mur, miny i wszystkie wieżyczki, które są w danych gry. Wybór jest w oknie dodawania
fabryki i w oknie eksportu, zapisuje się w planie (`defence`: `buildingIds`, `strength`, `margin`), a na początku nic nie
jest wybrane. Jest tylko na planetach z wrogami: Nauvis, Gleba i Vulcanus. Na Vulcanusie okno uprzedza, że demolishera
mur nie zatrzyma.

`DefenceRing` obrysowuje gotową fabrykę razem z laboratoriami, więc nie zależy od układu w środku. Każdy bok to te same
rzędy, licząc od zewnątrz: miny, mur na dwa pola, wieżyczki, podajniki i słupy, taśma z amunicją, rura z paliwem i wolne
pola do fabryki (domyślnie 6, od 3 do 100).

- **Gęstość** to liczba wieżyczek danego rodzaju, które sięgają w to samo miejsce: rzadko 2, średnio 3, gęsto 5.
  Odstęp wynika z zasięgu, więc działek jest więcej niż artylerii. Miny stoją co 4, 3 albo 2 pola.
- **Amunicja.** Magazynki i rakiety jadą taśmą dookoła, po jednym rodzaju na pas, ze skrzyń oznaczonych tabliczką. Jest to
  najwolniejsza taśma, bo i tak stoi pełna. Pociski artylerii i railguna mają skrzynię przy każdej wieżyczce, bo
  zapełnienie nimi taśmy kosztowałoby więcej niż sama obrona. Można włożyć lepszą amunicję tego samego rodzaju.
- **Amunicja z robotów.** Przy sieci logistycznej z transportem albo warsztatem nie ma taśmy z amunicją. Każda wieżyczka ma skrzynię
  zamawiającą (requester chest), która prosi roboty o swój rodzaj: od 5 do 20 sztuk. Gracz wkłada całą amunicję
  do skrzyń „Magazyn części”. Skrzynia wymaga technologii Logistic system.
- **Miotacze ognia** dostają ropę rurą, z pompą co 200 pól.
- **Prąd.** Obrona ma własne słupy połączone z siecią fabryki. Okno podaje pobór w spoczynku. Moc w planie go nie obejmuje,
  bo obrona powstaje dopiero przy układaniu na siatce.
- **Wyjścia.** Każdy bok ma bramę szeroką na 4 pola. Taśmy i rury fabryki przechodzą prosto pod obroną.
- **Railgun** strzela przez wszystko i niszczy własny mur, dlatego stoi w murze, a przed nim nie ma min.
- Podłoże leży tylko pod fabryką. Każda z kilku części bardzo dużej fabryki ma własny pierścień.

Obrona nie chroni kopalni, pomp ani elektrowni, bo nie ma ich w blueprincie. Budynki obrony liczą się do limitu 60 000.

W Factorio 2.1.28 wklejono małą fabrykę z każdym rodzajem broni osobno i ze wszystkimi naraz, a po rozruchu wypuszczono na
nią 80 dużych i średnich biterów i spitterów (na same działka małe bitery). Każda wieżyczka dostała amunicję, paliwo albo
prąd, a postać wyszła każdą bramą. Wszystko naraz, działka, lasery, rakiety i Tesla zabiły wszystkich. **Same miotacze
ognia** przepuściły 7–10 wrogów, a **same railguny** przegrały, więc okno radzi dołożyć do nich inną broń. Main bus sześciu
pakietów po 60/min z pełną obroną (49 849 budynków) wkleił się cały i odparł atak bez straty w murze. W 1.1.110 mała
fabryka z działkami, laserami, miotaczami i pełną obroną działa tak samo. Artyleria dostaje pociski, ale nie sprawdzono, jak
strzela. Nie sprawdzono też wrogów z Gleby i Vulcanusa ani ataków behemotów. Zużycie ropy przez miotacz (3/s) policzono z
danych gry, a nie zmierzono.

### Czy fabryka zadziała

Okno „Przenieś do gry” sprawdza blueprint na dwa sposoby. Oba opisuje [próba blueprintu](proba-blueprintu.md): połączenia
przy każdym ułożeniu i, po kliknięciu, próba w prawdziwym Factorio. Fabrykę poniżej planu potrafi też sama naprawić.

### Co może zostać pominięte w blueprincie

- Kopalni, pomp wydobywczych i upraw, bo ich miejsce zależy od mapy. Elektrownię można dołączyć, wybierając zasilanie przy eksporcie.
- Recyklerów, których nie udało się podłączyć. Sprawdź [osobne bloki Space Age](#osobne-bloki-produkcyjne-space-age), w tym szablony silosów.
- Receptur z tak wieloma składnikami, że taśmy nie dosięgną maszyny (Spidertron).
- Beaconów, na które nie wystarczyło miejsca lub zasilania. Okno ostrzega, które będą przez to wolniejsze.

Pominięte maszyny okno wymienia, a ich produkty stają się wejściami. Osobne ostrzeżenia dotyczą obiegów zamkniętych,
którym trzeba dać przedmioty na start (nadmiar wypływa z nich dopiero po zapełnieniu taśm), psujących się przedmiotów,
modułów jakości i podajników wolniejszych niż plan. Największy blueprint ma 60 000 budynków, a miasto 120 000.

### Wyjaśnienia dla gracza

„Dodaj”, „Schemat fabryki” i „Przenieś do gry” pokazują pod wyborem układu, kiedy dany typ fabryki się sprawdza, jaką ma wadę i ile trwa
rozruch. Te same teksty są w Poradniku. Leżą w `frontend/src/features/planner/startUp.ts`, a podane w nich czasy pochodzą z prób
opisanych niżej. Po nowej próbie rozruchu popraw oba miejsca.

### Jak to jest sprawdzane

Aby porównać produkcję czerwonych i zielonych pakietów w symulatorze, uruchom w katalogu repozytorium
`FACTORIO_LAYOUT_AUDIT=true mvn -f backend/pom.xml -Dtest=ScienceLayoutAuditTest test` (Bash).
Test obejmuje układ zwarty i magistralę przy 30, 60, 120, 240 i 500 SPM. Każdy wariant ma centrum
pieców od góry albo dostaje gotowe płyty. W drugim przypadku rozmiar nie obejmuje pieców.
Wiersze `AUDIT` podają wymiary jednej kopii bez tablic, liczbę elementów taśm i rozdzielaczy
oraz łączną produkcję wszystkich kopii. Po 10 minutach rozruchu test mierzy kolejne 2 minuty,
przy odbiorze do 102% celu. Wymaga co najmniej 95% celu dla każdego pakietu. To próba
z nieograniczonym zasilaniem wejść. Działanie w grze sprawdza osobny test `ScienceThroughputTest`.


`GameSimulation` czyta gotowy tekst i odtwarza zasady gry: pasy taśm, rozdzielacze, podajniki, rury i zasięg
słupów. Nie korzysta z kodu, który układał fabrykę. Testy sprawdzają, czy przykładowe fabryki osiągają cel, i czy
maszyny każdej receptury mieszczą się na siatce.

Każda fabryka odtwarzana w testach przechodzi też `brokenConnections()`: test śledzi każdy przedmiot od wejść przez taśmy,
rozdzielacze, podajniki i rury, i zgłasza maszynę, do której nie dociera któryś składnik, oraz przedmiot, który blokuje inne na
taśmie, bo nikt go dalej nie bierze. To sprawdzenie trwa ułamek sekundy, więc nadaje się do przeglądu setek losowych fabryk.
Przypadki, które taki przegląd kiedyś znalazł, są w `ConnectionsTest`.

Maszyna trzyma składniki na `ceil(1,166 s / czas cyklu) + 1` cykli, a podajnik zawsze zabiera pełną rękę, także ponad ten limit.
Oba zachowania zmierzono w Factorio 2.1.28 i tak samo działa symulacja.

Gotowe blueprinty wklejono też na serwerze Factorio: po jednym dla każdej receptury w 2.1.28 (ze Space Age i bez) i w
1.1.110 oraz siedem większych fabryk w 2.1.28. Gra przyjęła wszystkie budynki i receptury. Większe fabryki pracowały od
20 minut do 3 godzin czasu gry i osiągnęły od 97% celu wzwyż. Liczby są w [wytycznych](wytyczne-fabryk.md). Ta próba nie
jest częścią testów w repozytorium, bo wymaga gry.

Main bus sprawdzono tak samo w 2.1.28: układy elektroniczne, trzy pierwsze pakiety, procesory i sześć pakietów Nauvis
po 60/min osiągnęły cel. Po dodaniu balanserów i wyboru strony powtórzono próbę na szybkich taśmach: sześć pakietów
po obu stronach dało 100–105% celu, a po prawej 99–105% (10 minut pomiaru po 2,5 godziny czasu gry).

Obecny układ (blok pakietów pod busem, usuwanie pustych miejsc) sprawdzono w 2.1.28 z laboratoriami, na sześciu pakietach po
60/min i szybkich taśmach: „Najciaśniejszy” z układanką i „Ciasny” z równymi kolumnami. Oba wkleiły się całe, miały prąd wszędzie i od 110.
minuty robiły 99–105% celu. Poziomy main bus („Ciasny”, układanka) trzymał 100% od 80. minuty. Na żółtych taśmach
„Najciaśniejszy” z układanką doszedł do 100% w 70. minucie. „Ciasny” na żółtych taśmach stał najpierw na około 57% i dopiero po
około 150 minutach osiągnął stałe 100%, bo układy zaawansowane długo wypełniają zapasy maszyn i taśm.

Poprzedni układ (pakiety po bokach busa) sprawdzono z laboratoriami przy ustawieniu „Ciasny”.
Sześć pakietów po 60/min na żółtych taśmach osiągnęło pełne tempo badań w 90. minucie i trzymało je dalej. Połowa fabryki na
100 SPM na szybkich taśmach doszła do niego około 70. minuty, a układy zaawansowane i pakiety chemiczne pracowały wtedy bez
przestojów. Poprzednia wersja na żółtych taśmach dochodziła do 93% w 100. minucie, a potem spadała nawet do 9%.

Styl „Minifabryki przy szynie” sprawdzono tak samo („Ciasny”, sześć pakietów po 60/min, szybkie taśmy, z laboratoriami): 100% tempa
badań od 50. minuty i równo przez co najmniej 80 minut.

City blocks sprawdzono w 2.1.28 z jeżdżącymi pociągami:

| Miasto | Bok bloku | Wynik względem planu |
|---|---|---|
| Sześć pakietów po 60/min z laboratoriami, szybkie taśmy | 128 | 95% w 60. minucie, 100% od 70. |
| Sześć pakietów po 60/min, Space Age, gotowe płyty, roboty, niebieskie taśmy | 160 | każdy pakiet 99–109% od 100. minuty |
| Trzy pakiety po 60/min z laboratoriami | 96 | 98% w 40. minucie, 100% od 50. |

Te próby są sprzed ostatnich zmian w zapasach i priorytetach:

| Miasto | Bok bloku | Wynik względem planu |
|---|---|---|
| Koła zębate | 96 | 102% |
| Trzy pakiety po 60/min z laboratoriami, Space Age, niebieskie taśmy i moduły | 96 | 99,8% w 90. minucie |
| Trzy pakiety po 100/min z laboratoriami, Space Age | 160 | 99,5% w 80. minucie |
| Czerwone, zielone i wojskowe po 45/min, żółte taśmy i moduły | 128 | cały plan w 90. minucie |
| Dwa pakiety po 60/min z laboratoriami, wklejone w sześciu częściach | 128 | 99% w 50. minucie |

Miasta z losowymi ustawieniami: 245 bez błędu połączeń, a z 14 rozegranych w symulacji każde robiło cały plan, najwolniejsze po 2,5 godziny.
Symulacja nie zna korków i czasu przejazdu. W grze nie sprawdzono miasta z obroną, z podłożem ani na planetach innych niż Nauvis.

W grze nie sprawdzono main busa z Kovarexem, taśmami turbo, bez przepalania ani w 1.1.

Z laboratoriami i blokami po obu stronach te same sześć pakietów dało 100% tempa badań od 70. minuty do końca próby (3
godziny 10 minut). Przed dodaniem zapasu maszyn tempo spadało w trzeciej godzinie na pół godziny do 92%, bo ostatni blok
czekał na stal, dopóki wcześniejsze nie zebrały swoich zapasów. Próby bez laboratoriów opisane wyżej są sprzed dodania zapasu.

Laboratoria sprawdzono w 2.1.28 bez premii z badań: dwa i trzy pakiety w obu układach, fabryka z pakietami, których badanie
nie używa, moduły w laboratoriach i sześć pakietów po 60/min przy main busie. Poza przypadkiem z wojskowym badania szły w tempie
co najmniej 98% planu, od około 40 minut gry dla dwóch pakietów do 100 minut dla sześciu. W grze nie sprawdzono biolabu ani wersji 1.1.
Zwarta fabryka z sześcioma pakietami osiąga cel po około 80 minutach gry przy 60 SPM i po 35–80 przy 10 SPM (po 140, zanim tworzenie fabryki samo dobierało ilości). Jedna z części fabryki
na 1000 SPM dała 98% (zwarta) i 100% (main bus). Trzy pakiety w obu układach i same laboratoria sprawdzono z laboratoriami po
każdej z czterech stron, a zwartą fabrykę także z blokiem przesuniętym nad lewy górny róg: wszędzie 100% planu.
Laboratoria policzone dla cyklu 60 s sprawdzono z technologiami o takim cyklu: dwa pakiety po 60/min w obu układach i cztery po
30/min w zwartej fabryce dały 100%. Przy czterech pakietach ostatnie laboratorium ruszyło dopiero po prawie 4 godzinach gry, gdy taśmy się
zapełniły. Wcześniej tempo wynosiło 97%.
Wszystkie sześć schematów sprawdzono w 2.1.28 z pakietami podawanymi z zewnątrz: dwa po 90/min, sześć po 60/min i siedem po
60/min przy cyklu 30 s. Po 25 minutach gry każdy dawał co najmniej 100% planu, a z beaconami do 107%, bo liczba laboratoriów jest
zaokrąglana w górę. Schematy z beaconami w 1.1 i z Biolabem sprawdzono tylko w symulacji.

Sieć logistyczną sprawdzono w 2.1.28 na dwóch pakietach w obu układach, main busie trzech pakietów i zwartej fabryce
sześciu pakietów, a w 1.1.110 na main busie dwóch pakietów. Wszystkie budynki stały, roboporty miały prąd i tworzyły jedną sieć, a poza
zasięgiem budowy nie było niczego. Po zniszczeniu 15 budynków z jednym roboportem i uszkodzeniu kolejnych 15 roboty naprawiły i
odbudowały wszystko w 2 minuty gry (w 1.1 w 4).

Z obroną ze wszystkich rodzajów broni i transportem sprawdzono zwartą fabrykę dwóch pakietów (2.1.28 i 1.1.110) i main bus trzech
pakietów z odstępem 3 pól (2.1.28). Roboty uzbroiły w 2 minuty każdą wieżyczkę (29 i 97) i odbudowały zniszczone mury, miny,
wieżyczkę i roboport. Atak 80 wrogów na małą
fabrykę z amunicją wyłącznie od robotów odparły pełna obrona, same działka i same rakiety. Magazyn ma dwa razy więcej amunicji,
niż zamawiają skrzynie, bo pierwszą porcję wieżyczki zabierają do środka.

Skrzynie i warsztat sprawdzono na dwóch pakietach: w zwartej fabryce i na main busie z odstępem obrony 3 pola (2.1.28) oraz w zwartej fabryce z obroną
(1.1.110). Zniszczone i uszkodzone budynki wróciły w 1–2 minuty, tylko na main busie ostatni czekał około 7 minut, aż warsztat zrobi jego część. W zwartej fabryce bez obrony wszystkie 10 rodzajów części
osiągnęło pełny zapas przed 50. minutą i na nim stanęło. Z obroną po 25 minutach pełne były wszystkie poza amunicją (651 z 1000) w 1.1, a na main busie
poza amunicją (1020 z 1760) i rurami (18 z 20).

## Jak generator porównuje warianty

Przed wytyczeniem taśm generator usuwa powtórzone harmonogramy main busa.
Kolejność obszarów i strona magistrali pozostają częścią porównania.
Po wytyczeniu tras porównuje niedobory i wymiary gotowych wariantów.
Przy remisie preferuje mniej rozdzielaczy i par taśm podziemnych. W wariancie
zwartym uwzględnia również miejsce na skrzynie robotów i liczbę strumieni
z niedoborem. Wybiera spośród znalezionych układów, bez gwarancji globalnego minimum.

Jeżeli kilka sąsiednich receptur może przekazywać przedmioty bez taśm,
generator porównuje pary o najwyższym przepływie z doborem zaczynającym
od końców łańcucha. Zmienia dobór, gdy pozwala to połączyć więcej par.
Przykładowo w łańcuchu A → B → C → D może połączyć A z B i C z D.
Nadal sprawdza miejsce w rzędzie i przepustowość podajników.

City Blocks porównuje prostokąty o różnej liczbie kolumn, z miejscem na stacje
wjazdowe i wyjazdowe. Poszerza siatkę tylko wtedy, gdy zmniejszy liczbę pustych
bloków i szerokość nie przekroczy dwukrotnej wysokości. Przy zamianie dwóch
bloków przelicza zmianę drogi pociągów i zachowuje najlepszy znaleziony układ.

Przed zapisaniem blueprintu lub jego księgi eksporter sprawdza liczbę kopii,
indeksy końców przewodów, współrzędne portów, ich przepływy i zgodność medium
z taśmą lub rurą. Port rozruchowy może mieć zerowe stałe zapotrzebowanie.
Kontrola struktury nie mierzy produkcji. Do tego służy [próba w grze](proba-blueprintu.md).

## Recykling w fabryce Space Age

W układzie zwartym i na magistrali recyklery wyrzucają produkty na wspólną taśmę. Rozdzielacze
kierują materiały najpierw do wejść fabryki. Gdy odbiorca się zatrzyma, nadwyżka może wyjść na zewnątrz.
Każdy zwykły produkt ma osobne wyjście z pierwszeństwem dla taśmy. Kiedy taśma się zapełni,
podajnik odkłada nadwyżkę do lokalnej skrzyni pasywnego dostawcy. Możesz więc uruchomić
recykling bez podłączania wszystkich wyjść. Po wznowieniu odbioru drugi podajnik oddaje zapasy
na tę samą taśmę za rozdzielaczem. Nie potrzebujesz robotów. Opróżnianie wymaga wolnego miejsca
na taśmie. Uzysk ze złomu jest losowy. Gdy zabraknie miejsca
zarówno na taśmie, jak i w skrzyni, jeden produkt może zatrzymać cały recykling.
Jeżeli odzysk nie wystarcza do pokrycia zużycia, pozostaje wejście uzupełniające.
Duże plany mogą wymagać kilku kopii, ponieważ recyklery wyrzucają produkty na jedną stronę taśmy.

Wyższe poziomy jakości trafiają do oddzielnych skrzyń pasywnych dostawców przy recyklerach i na
końcach taśm produktów, jeśli jest miejsce na sortownik i słupy. Opróżniaj skrzynie samodzielnie lub
zapewnij sieć logistyczną z odbiorcami. Wewnętrzne linie półproduktów mogą nadal mieszać jakości.
Symulator śledzi zwykłe przedmioty i średnie uzyski. Losowe awanse jakości sprawdzaj w grze.

## Osobne bloki produkcyjne Space Age

W szczegółach etapu kalkulatora otwórz „Osobny blueprint etapu”. Te same szablony są w oknie eksportu
pod „Osobne bloki Space Age” dla receptur z bieżącego planu. Każdy blok ma jedną maszynę.
Po wklejeniu podłącz zasilanie i zapewnij odbiór ze wszystkich używanych wyjść.

- **Recykler.** Wsad wchodzi z lewej. Recykler sam dobiera recepturę i wyrzuca produkty na taśmę.
  Rozdzielacze kierują każdy produkt na północ. Gdy plan przewiduje jakość, rozdzielają też poziomy jakości.
  Końcowy odcinek na wschód przyjmuje przedmioty spoza zestawu filtrów. Zapełnienie jednej gałęzi może zatrzymać cały blok.
  Przy eksporcie fabryki aplikacja dołącza osobną stronę dla każdej pominiętej grupy recyklerów.
  Liczba w nazwie strony mówi, ile razy wkleić blok. Połącz go z wejściami fabryki ręcznie.
  Podgląd, bilans budynków i test połączeń fabryki nie obejmują dodatkowych stron.
- **Automat montażowy.** Dla receptur bez płynów z beaconami lub premią jakości blok pobiera składniki zwykłej jakości
  ze skrzyni zamawiającej. Kolejność wyjść jest widoczna przed kopiowaniem. Ten wariant zastępuje odpowiednią część
  produkcji, jeśli chcesz oddzielić poziomy jakości. Przydaje się także wtedy, gdy główny układ nie mieści sortownika.
- **Silos.** Trzy skrzynie zamawiają części składowe. Potrzebujesz zasilania, działającej sieci logistycznej,
  robotów i zapasu materiałów. Silos przyjmuje zamówienia z orbity. Zamów ładunek na platformie nad właściwą planetą.
  Automatyczne zamówienia są też w silosach głównego blueprintu Space Age.
- **Beacony.** Generator fabryki szuka zasilanych miejsc, z których beacon nie wpływa na niezgodne maszyny.
  Gdy pełne pokrycie jest niemożliwe, sprawdź ostrzeżenia eksportu. Osobny blok mieści osiem beaconów
  przy recyklerze lub automacie i dwanaście przy silosie. Przy powtarzaniu bloków pilnuj zasięgu sąsiednich beaconów.
