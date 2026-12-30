# Poradnik

Zakładka „Poradnik” to kompendium gracza. Treść leży w `frontend/src/features/guide`, bez udziału serwera.

## Rozdziały

- `chapters/*.ts` zawiera rozdziały pogrupowane tematami, a `chapters/index.ts` ustala ich kolejność.
- Rozdział składa się z części, a część z bloków opisanych w `guideTypes.ts`: tekstu, kroków, listy, tabeli, rysunku układu itd.
- Pole `isFor` ukrywa rozdział albo część w wersjach gry, których nie dotyczy. Planety są tylko w Space Age, a rury mają
  osobny opis dla wersji 1.1, w której działały inaczej.
- Tabele taśm, podajników, pakietów, słupów, modułów i wieżyczek oraz receptury czytają dane wybranej wersji gry, więc
  zgadzają się z kalkulatorem. Liczb z danych gry nie wpisuje się do tekstu, jeśli może je pokazać tabela.
- Adres `#/guide/<rozdział>.<część>` prowadzi do konkretnej części. Zmiana `id` psuje takie linki.
- Źródła są w `sources.ts`. Czasy rozruchu fabryk pochodzą z `features/planner/startUp.ts`.

## Układy do skopiowania

Układ w `layouts/*.ts` jest zapisany raz. Powstaje z niego i rysunek, i kod blueprintu, więc gracz wkleja dokładnie to, co
widzi. Taśmy to wiersze znaków: `^ > v <` to taśma, mała litera kierunku (`n e s w`) to zejście pod ziemię, a wielka to
wyjście. `guideBlueprint.ts` zapisuje kod w formacie wersji 2.x albo 1.1.

`layouts.test.ts` sprawdza, czy budynki nie nachodzą na siebie, podziemne taśmy mają parę, a maszyny i podajniki prąd.
To nie wystarcza, żeby wiedzieć, czy układ działa. Nowy układ trzeba wkleić w grze i zmierzyć.

## Pomiary

Wszystkie układy wklejono w Factorio 2.1.28 i 1.1.110. Każdy budynek stanął i miał prąd. Przepływ zmierzono na żółtych
taśmach (15 na sekundę) w wersji 2.1.28, a trzy bloki produkcyjne zmierzono jak w tabeli:

| Układ | Wynik |
| --- | --- |
| Balanser 3 na 3 i 4 na 4 | równy podział; w 4 na 4 dwa pełne wejścia zapełniają badane pary wyjść |
| Balanser 8 na 8 | równy podział; cztery lewe wejścia na cztery lewe wyjścia przepuszczają połowę |
| Wyrównanie pasów | z jednego pasa 3,75 i 3,75 na sekundę, z pełnej taśmy 15 na sekundę |
| Odejście z main busa | pełna taśma przy pełnym busie; gdy skrajna taśma jest pusta, pierwsze odejście nic nie dostaje |
| Linia 48 pieców | 15 płyt na sekundę (1.1: 14,97) |
| Zielone układy | 2 na sekundę, tak samo w 1.1 |
| Czerwona nauka | 60 na minutę |

Szukanie krótszego skrzyżowania dla balansera 8 na 8 (6 i 7 rzędów) nic nie dało, dlatego ma ono 8 rzędów.
