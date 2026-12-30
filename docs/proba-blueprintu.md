# Próba blueprintu przed wklejeniem

Okno „Przenieś do gry” ma część „Czy ta fabryka zadziała”. Są w niej dwa sprawdzenia.

## Połączenia, za każdym razem

Po każdym ułożeniu `ConnectionCheck` czyta gotowy tekst blueprintu przez `GameSimulation` i sprawdza, czy do każdej maszyny
dochodzi wszystko, czego potrzebuje, i czy na wspólnej taśmie nie jedzie coś, czego nikt dalej nie bierze. Niczego nie
odgrywa w czasie, więc trwa ułamek sekundy, a nie mówi nic o tempie. Liczy też beacony bez modułów.

Błąd sprawdzenia nigdy nie zatrzymuje eksportu. Gracz dostaje wtedy blueprint z uwagą, że nie dało się go sprawdzić.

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

### Czego próba nie pokaże

- kopalni, pomp, elektrowni i innych budynków, które gracz stawia sam: surowce i prąd pojawiają się same,
- ataków, bo w pustym świecie nie ma wrogów,
- pozostałych kopii bardzo dużej fabryki: sprawdzana jest jedna, bo wszystkie są takie same.

Test `TrialTest.aBlueprintIsPlayedInTheRealGame` uruchamia się tylko z ustawionym `FACTORIO_EXECUTABLE`.
