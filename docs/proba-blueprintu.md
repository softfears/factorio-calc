# Próba blueprintu przed wklejeniem

Okno „Przenieś do gry” ma część „Czy ta fabryka zadziała”. Są w niej dwa sprawdzenia i naprawa.

## Połączenia, za każdym razem

Po każdym ułożeniu `ConnectionCheck` czyta gotowy tekst blueprintu przez `GameSimulation` i sprawdza, czy do każdej maszyny
dochodzi wszystko, czego potrzebuje, i czy na wspólnej taśmie nie jedzie coś, czego nikt dalej nie bierze. Niczego nie
odgrywa w czasie, więc trwa ułamek sekundy, a nie mówi nic o tempie. Liczy też beacony bez modułów.

Błąd sprawdzenia nigdy nie zatrzymuje eksportu. Gracz dostaje wtedy blueprint z uwagą, że nie dało się go sprawdzić.

## Rozruch w symulatorze Java

Testy wydajności uruchamiają przepływ przedmiotów w czasie. Każde pole tunelu taśmy
podziemnej mieści po cztery przedmioty na każdej stronie i opóźnia transport tak samo jak
pole prostej taśmy tego samego poziomu. Podajniki i taśmy na powierzchni nie mają dostępu
do przedmiotów w tunelu. Kontrola połączeń nadal widzi tylko oba końce.

Skrzynia żelazna ma domyślnie 32 miejsca, a pasywny dostawca 48. Symulator uwzględnia
ograniczenie miejsc w blueprincie i wielkość stosu danego przedmiotu. Przykładowo dwa
miejsca mieszczą 100 sztuk rudy żelaza. Częściowe stosy różnych przedmiotów zajmują osobne
miejsca. Tryb stałego opróżniania skrzyń pomija limit pojemności.

Porównując rozruch z grą, ustaw te same badania podajników, dostawy, odbiór i przedział
pomiaru. Użyj świata bez ataków. Średnia po rozruchu może być zgodna z planem, nawet gdy
symulator i gra różnią się w pierwszych minutach.

## Próba w grze, na przycisk

`POST /api/v1/trials` buduje blueprint w pustym świecie prawdziwego Factorio i puszcza go tak szybko, jak pozwala komputer.
Gra jest ta sama co przy [ocenie świata](ocena-swiata.md): pobrany serwer albo zainstalowana gra. Próby idą po jednej,
a wyniki są w pamięci do zamknięcia programu (najwyżej 20).

Mod z `blueprint-trial/`:

1. stawia budynki i moduły, daje prąd bez ograniczeń, zapas na start oraz roboty, jeśli są skrzynie na zamówienia,
2. ustawia poziomy badań z planu, a laboratoriom daje badanie bez końca z pakietami i cyklem z planu,
3. doprowadza surowce do wejść i odbiera produkty,
4. co 5 minut gry zapisuje, ile wyszło.

| Surowce w próbie | Co dostają wejścia |
| --- | --- |
| Pełne taśmy | tyle, ile wezmą |
| Tyle, ile na tabliczkach | plan z tabliczki |
| O 30% mniej | 70% planu |
| Pełne z jednej strony | jeden pas taśmy, jak przy wiertnicach po jednej stronie |

Produkty są odbierane w tempie 102% planu. Bez ograniczenia szybkie produkty zabierałyby składniki wolnym.

### Dwie gry

Nowa fabryka większość czasu zapełnia taśmy. Dlatego są dwie gry, jedna po drugiej:

1. **z zapasem**: szybko mówi, czy fabryka działa, i gracz od razu widzi werdykt,
2. **od pustych taśm**, tak jak u gracza: podaje, ile trwa rozruch albo ile dokładnie robi zepsuta fabryka. Trwa dłużej, liczy
   się w tle, gdy werdykt już widać, i to ona ma ostatnie słowo. Gdy skończy się jej czas, zostaje werdykt pierwszej gry.

Zapas ustala `GameSimulation.ladenBelts`, które czyta z blueprintu, co dojedzie na którą stronę każdej taśmy. Taśma za przerwą
zostaje pusta. Taśmy z tym, co przychodzi z zewnątrz, są pełne po obu stronach (chyba że gracz wybrał jedną). Reszta dostaje tyle,
ile fabryka zużywa przez 400 sekund, ale taśmy są pełne co najmniej w połowie. Przy mniejszym zapasie duża fabryka traci
równowagę, bo rozdzielacze najpierw zapełniają długie odnogi, a przy większym maszyny czekają, aż zejdzie. Gdy blueprintu nie da się odczytać, jest tylko gra od pustych taśm.

### Kiedy gra się kończy

Z zapasem, najwcześniej po 10 minutach gry:

- **działa**: każdy produkt ma co najmniej 95% planu przez 5 minut gry, a każdy półprodukt powstaje w tempie co najmniej 95% planu.
  Maszynom, które czekały na miejsce, dolicza się ten czas, bo mogły robić więcej. Bez sprawdzania półproduktów fabryka jadąca na
  zapasie wyglądałaby na dobrą,
- **nie działa**: któregoś przedmiotu powstaje za mało w dwóch pomiarach z rzędu, nie przybywa go coraz więcej, a jego maszyny nie
  czekają na miejsce. Albo gotowe produkty stoją i nie docierają tam, gdzie są potrzebne.

Zanim próba uzna, że czegoś powstaje za mało, sprawdza, na co czekają maszyny. Jeżeli to, na co czekają, powstaje szybciej, niż
jest zużywane, to dopiero zapełnia taśmę po drodze i dojedzie. Taka fabryka gra dalej, w grze z zapasem najdłużej do 60 minuty.
Przykład: magistrala na sześć pakietów, w której siarka jechała do kwasu przez 20 minut, a potem fabryka trzymała cały plan.

Od pustych taśm, a także z zapasem, gdy nie ma dowodu:

- **działa**: każdy produkt ma co najmniej 95% planu przez 5 minut gry,
- **stanęła na niższym poziomie**: przez 30 minut gry nic się nie zmienia. Dopóki jakiś produkt jeszcze nie wyszedł, liczy się też to,
  czy maszyny w środku robią coraz więcej. Fabryka nie stanęła też, dopóki to, czego brakuje, jeszcze jedzie (jak wyżej),
- minęło 150 minut gry albo 20 minut prawdziwego czasu (`planner.trials` w `application.yml`).

Fabrykę poniżej planu przez ostatnie 5 minut ogląda mod z oceny świata. Raport pokazuje tylko przyczyny, które dotyczą nowej
fabryki. Brak czegoś, co przychodzi z zewnątrz, jest opisany osobno, zależnie od wybranych dostaw.

### Miasto z pociągami

City blocks próbuje się tylko od pustych taśm, bo zapas musiałby leżeć także w skrzyniach i wagonach. Mod stawia najpierw tory, potem resztę,
na końcu pociągi, i daje lokomotywom węgiel. Za ustaloną uznaje produkcję, która nie zmienia się przez dwie godziny gry, a nie przez 30 minut,
bo pociąg rusza dopiero z pełnym ładunkiem. Sprawdzenie połączeń przy każdym układaniu traktuje wszystkie stacje przedmiotu jak
jedną wspólną skrzynię, więc korków nie zobaczy. Widać je tylko w próbie.

### Ile to trwa

Gra liczy tak szybko, jak pozwala jeden rdzeń procesora, i nie wpływa to na wynik. Mod obsługuje końce taśm i rur tylko wtedy, gdy
zmieści się tam następny przedmiot. Zajmuje to około 6% czasu, więc skrzynie i rury bez dna z gry niewiele by przyspieszyły.

Werdykt, zmierzony na 4 rdzeniach w chmurze: 30 pakietów na minutę dwóch rodzajów 14 sekund, 100 na minutę czterech rodzajów
24 sekundy, 100 na minutę sześciu rodzajów (33 tysiące budynków) 58 sekund, a na magistrali 81 sekund. Zepsuta fabryka z czterema pakietami około 22 sekund.

## Naprawa, na przycisk

Gdy próba pokaże, że fabryka jest poniżej planu, pod wynikiem jest przycisk „Napraw fabrykę”. `POST /api/v1/repairs` powtarza:

1. `RepairAdvice` zamienia raport z próby na **wzmocnienie** (`Reinforcement`): o ile więcej maszyn dostaje receptura i o ile więcej
   taśm przedmiot. Tam, gdzie zaczyna się brak, przybywa tyle, ile brakowało (od 8% do 40% naraz), a składnikom i piecom przed nią
   odpowiednio mniej. Czego nie dowożą taśmy, dostaje ich więcej.
2. Fabryka układa się od nowa i przechodzi sprawdzenie połączeń. Blueprint z błędem w połączeniach nie idzie do gry.
3. Gra sprawdza ją tak jak zwykła próba. Zepsuta fabryka kończy się po grze z zapasem, a dobrą potwierdza jeszcze gra od pustych
   taśm.

Gdy dwa takie kroki z rzędu nic nie poprawią albo nie ma czego dołożyć, przychodzi kolej na inne ułożenie: inną kompaktowość, a w
mieście inny rozmiar bloku. Blueprintów jest najwyżej 9 (`planner.trials.repair-attempts`). Naprawy i próby stoją w jednej kolejce.

Wygrywa blueprint, który działa, a jeśli żaden nie działa, ten najbliższy planu. Od razu zastępuje stary w oknie, a „Cofnij
naprawę” przywraca poprzedni. Wzmocnienie jest częścią projektu (`ProductionPlan.reinforcement`), więc naprawiona fabryka zostaje
naprawiona po zapisaniu i ponownym otwarciu. Plan i schemat się nie zmieniają: dodatkowe maszyny i taśmy są tylko w blueprincie,
tak jak zapas, który ma każda fabryka.

Naprawa nie zmienia rodzaju maszyn ani taśm, modułów, rodzaju fabryki i celów. Nie ma jej przy surowcach o 30% mniejszych od
planu, bo brakującej rudy nie zastąpią żadne maszyny. Linia części, która pracuje bez przerwy, też zostaje bez zmian.

## Czego próba nie pokaże

- kopalni, pomp, elektrowni i innych budynków, które gracz stawia sam: surowce i prąd pojawiają się same,
- ataków, bo w pustym świecie nie ma wrogów,
- pozostałych kopii bardzo dużej fabryki: sprawdzana jest jedna, bo wszystkie są takie same.

Test `TrialTest.aBlueprintIsPlayedInTheRealGame` uruchamia się tylko z ustawionym `FACTORIO_EXECUTABLE`.

### Izolacja procesu gry

Każda sesja ma oddzielne katalogi domu, ustawień, pamięci podręcznej i plików tymczasowych.
Proces nie dziedziczy zmiennych aplikacji z hasłami ani ścieżek do sesji XDG; podczas zamykania
program próbuje zakończyć także procesy potomne i nie czeka bez końca na ich wyjście. To nie jest
sandbox systemowy: gra nadal działa z prawami użytkownika aplikacji. Niezaufane zapisy należy
otwierać w odizolowanym środowisku z ograniczonym dostępem do plików i sieci.

## Regresja wydajności fabryk naukowych

Test `ScienceThroughputTest` używa rzeczywistego serwera headless Factorio,
a nie uproszczonej symulacji transportu. Każdy scenariusz buduje blueprint
z docelową produkcją **wszystkich sześciu podstawowych pakietów naukowych**
w Factorio 2.1 (bez Space Age i pakietu kosmicznego).

| SPM każdego pakietu | Układ | Taśma | Piece | Moduły |
| ---: | --- | --- | --- | --- |
| 30 | Kompaktowy, centrum pieców od zachodu | Żółta | Kamienne | Brak |
| 60 | Poziomy main bus, centrum pieców od zachodu | Czerwona | Stalowe | Brak |
| 120 | Pionowy main bus | Czerwona | Osobny blueprint | Brak |
| 300 | Poziomy main bus, centrum pieców od zachodu | Niebieska | Elektryczne | Szybkość, poziom 1 |
| 600 | Pionowy main bus | Niebieska | Osobny blueprint | Produktywność, poziom 2 |
| 1000 | Poziomy main bus | Niebieska | Osobny blueprint | Automatyczne, poziom 3 |

Dla 30, 60 i 300 SPM próba obejmuje centralne przepalanie rudy; dla pozostałych
scenariuszy płyty i cegły przychodzą z zewnątrz, a osobne piece nie są
mierzone przez tę próbę. Zewnętrzne źródła dostarczają tylko zadeklarowane
surowce, wodę i (gdy piece są osobno) gotowe płyty/cegły. Przetwarzanie ropy,
siarki i kwasu nie jest zastępowane dostawami półproduktów. Energia jest
zapewniona przez środowisko testowe, a nie mierzona w tej próbie.

Test startuje bez zapasów na taśmach. Warunki zaliczenia:

- gra zbudowała wszystkie obiekty i znalazła wszystkie porty;
- żadna maszyna produkcyjna nie została pominięta; wyjątkiem są kopalnie
  i inne źródła zależne od terenu;
- suma wyjściowych przepustowości wszystkich wymaganych kopii blueprintu
  odpowiada zamówieniu dla każdego pakietu;
- przez trzy kolejne okna po 5 minut gry każdy pakiet osiąga przynajmniej
  95% zamówionego SPM, mierzonego na wyjściu, bez korzystania z napełnionych
  wcześniej taśm. Limit to 120 minut czasu gry i 50 minut czasu rzeczywistego
  po przygotowaniu świata. Gdy potrzeba kilku identycznych blueprintów,
  mierzymy jeden egzemplarz, a jego wynik mnożymy przez wymaganą liczbę kopii
  (przy niezależnych pełnych dostawach). Nie jest to pomiar wspólnej logistyki
  pomiędzy kopiami.

Uruchomienie lokalne:

```bash
FACTORIO_EXECUTABLE=/ścieżka/do/factorio \
FACTORIO_SCIENCE_THROUGHPUT=true FACTORIO_SCIENCE_SPM=120 \
mvn -f backend/pom.xml test -Dtest=ScienceThroughputTest
```

Bez `FACTORIO_SCIENCE_SPM` wykonywane są wszystkie sześć przypadków.
W GitHub Actions wybierz **Science throughput → Run workflow**.
Każdy próg działa w osobnym zadaniu i publikuje raport Surefire z pomiarami.
Zadania uruchamiają się też automatycznie w PR zmieniającym definicję macierzy
lub jej stanowisko pomiarowe oraz wybrane klasy generatora i kontroli eksportu.
Niezależna kalibracja przejazdu przez taśmy 15, 30 i 45 szt./s sprawdza,
czy stanowisko nie jest wąskim gardłem. Dla nieograniczonych dostaw na
taśmę z ułamkowym odstępem między przedmiotami (np. niebieską) stanowisko
używa testowego loadera o prędkości taśmy, gdy mieści się przy porcie.
Dostawy ograniczone, jednostronne i pozostałe porty korzystają z licznika Lua.
Błąd lub przekroczenie limitu
oznacza niezaliczony przypadek, a nie potwierdzenie wydajności.
