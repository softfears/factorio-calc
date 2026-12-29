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

### Zapas na start

Nowa fabryka większość czasu zapełnia taśmy, więc próba zaczyna się z przedmiotami na nich. `GameSimulation.ladenBelts` czyta
z blueprintu, co dojedzie na którą stronę każdej taśmy. Taśma za przerwą zostaje pusta, dlatego przerwa wychodzi tak samo jak
bez zapasu. Taśmy z tym, co przychodzi z zewnątrz, są pełne. Reszta dostaje po jednym przedmiocie na kratkę i stronę, a maszyny
składniki na dwie porcje. Przy pełnych taśmach z półproduktami połowa maszyn dużej fabryki stoi, aż zapas zejdzie.

Zapas nie może udawać, że fabryka działa. Pomiar liczy się tylko wtedy, gdy każdego przedmiotu przybyło co najmniej 90% tego,
co ubyło (z dokładnością do dwóch porcji). Bez tego nie można też uznać, że fabryka stanęła na stałym poziomie.
Próg jest niższy niż 95%, bo maszyny na początku biorą więcej, niż zużywają. Niedobór mniejszy niż 10% może więc umknąć.

### Kiedy próba się kończy

- fabryka działa: każdy produkt ma co najmniej 95% planu w jednym pomiarze, czyli przez 5 minut gry, i nie bierze się to z zapasu,
- fabryka stanęła na niższym poziomie: przez 30 minut gry nic się nie zmienia. Dopóki jakiś produkt jeszcze nie wyszedł,
  liczy się też to, czy maszyny w środku robią coraz więcej,
- minęło 150 minut gry albo 20 minut prawdziwego czasu (`planner.trials` w `application.yml`).

Gdy fabryka jest poniżej planu, przez ostatnie 5 minut ogląda ją mod z oceny świata. Raport pokazuje tylko przyczyny, które
dotyczą nowej fabryki. Brak czegoś, co przychodzi z zewnątrz, jest opisany osobno, zależnie od wybranych dostaw.

### Ile to trwa

Gra liczy tak szybko, jak pozwala jeden rdzeń procesora, i nie wpływa to na wynik. Mod obsługuje końce taśm i rur tylko
wtedy, gdy zmieści się tam następny przedmiot, bo robienie tego w każdym kroku gry zajmowało w dużej fabryce ćwierć czasu.

Zmierzone na 4 rdzeniach w chmurze: 30 pakietów na minutę dwóch rodzajów około 15 sekund, 100 na minutę czterech
rodzajów około 30 sekund, 100 na minutę sześciu rodzajów (33 tysiące budynków) nieco ponad 3 minuty. Zepsuta fabryka potrzebuje
więcej, bo próba czeka, aż nic się już nie zmienia.

### Czego próba nie pokaże

- jak długo fabryka rozpędza się w grze gracza, bo tam zaczyna z pustymi taśmami (orientacyjne czasy są w „Co warto wiedzieć”),
- kopalni, pomp, elektrowni i innych budynków, które gracz stawia sam: surowce i prąd pojawiają się same,
- ataków, bo w pustym świecie nie ma wrogów,
- pozostałych kopii bardzo dużej fabryki: sprawdzana jest jedna, bo wszystkie są takie same.

Test `TrialTest.aBlueprintIsPlayedInTheRealGame` uruchamia się tylko z ustawionym `FACTORIO_EXECUTABLE`.
