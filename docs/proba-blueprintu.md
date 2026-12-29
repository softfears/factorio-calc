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

1. stawia budynki i moduły, daje prąd bez ograniczeń, pierwszą porcję do receptur w obiegu zamkniętym oraz roboty,
   jeśli są skrzynie na zamówienia,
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

### Kiedy próba się kończy

- fabryka działa: każdy produkt ma co najmniej 95% planu w jednym pomiarze, czyli przez 5 minut gry,
- fabryka stanęła na niższym poziomie: przez 30 minut gry nic się nie zmienia. Dopóki jakiś produkt jeszcze nie wyszedł,
  liczy się też to, czy maszyny w środku robią coraz więcej,
- minęło 150 minut gry albo 20 minut prawdziwego czasu (`planner.trials` w `application.yml`).

Gdy fabryka jest poniżej planu, przez ostatnie 5 minut ogląda ją mod z oceny świata. Raport pokazuje tylko przyczyny, które
dotyczą nowej fabryki. Brak czegoś, co przychodzi z zewnątrz, jest opisany osobno, zależnie od wybranych dostaw.

### Ile to trwa

Gra liczy tak szybko, jak pozwala jeden rdzeń procesora, i nie wpływa to na wynik. Mod obsługuje końce taśm i rur tylko
wtedy, gdy zmieści się tam następny przedmiot, bo robienie tego w każdym kroku gry zajmowało w dużej fabryce ćwierć czasu.

Zmierzone na 4 rdzeniach w chmurze: 30 pakietów na minutę dwóch rodzajów około 45 sekund, 100 na minutę sześciu rodzajów
(33 tysiące budynków) około 4,5 minuty.

### Czego próba nie pokaże

- kopalni, pomp, elektrowni i innych budynków, które gracz stawia sam: surowce i prąd pojawiają się same,
- ataków, bo w pustym świecie nie ma wrogów,
- pozostałych kopii bardzo dużej fabryki: sprawdzana jest jedna, bo wszystkie są takie same.

Test `TrialTest.aBlueprintIsPlayedInTheRealGame` uruchamia się tylko z ustawionym `FACTORIO_EXECUTABLE`.
