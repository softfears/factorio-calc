# Rozbudowa własnej bazy

W zakładce „Moja baza” z wgranego świata można wziąć blueprint całej bazy, dobudować do niej kolejne pakiety nauki,
powiększyć produkcję albo ułożyć tę samą fabrykę od nowa. Jak świat jest odczytywany, opisuje
[ocena świata](ocena-swiata.md).

## Droga gracza

1. Wgrywa zapis. Strona świata pokazuje, ile pakietów na minutę baza daje teraz.
2. „Dodaj pakiety lub zwiększ produkcję” otwiera planer z narysowaną bazą i oknem „Dodaj”. Są w nim te same wybory co
   zawsze: układ, laboratoria, podłoże, obrona, roboty, moduły, linia części.
3. „Przenieś do gry” znajduje wolne miejsce obok bazy i daje blueprint, który sam tam trafia.

„Ułóż tę samą bazę od nowa” przenosi maszyny bazy prosto do okna eksportu, gdzie wybiera się main bus albo zwartą fabrykę.

## Ile dobudować

SPM w oknie to suma: obecna baza razem z nową fabryką.

| Wybór | Co powstaje |
| --- | --- |
| Zostaw bazę i dobuduj | tylko różnica między podaną liczbą a tym, co baza daje |
| Zbuduj wszystko od nowa | cała fabryka na podaną liczbę; baza znika z rysunku, w grze zostaje |

- Baza „daje” tyle, ile jej maszyny robią, gdy pracują lub mają pełne wyjście. Maszyna, która czeka na składniki, się nie liczy.
- Nowe laboratoria zużywają tyle, ile przybywa każdego pakietu. Pakiety, których baza ma dość, gracz doprowadza taśmą.
  Nadwyżka ponad to wychodzi z fabryki dla laboratoriów w bazie.
- Gdy baza nie ma laboratoriów, brakujący pakiet powstaje w całości w nowej fabryce, żeby nowe laboratoria dostały pełną ilość.
- Gdy pakietów jest dość, a brakuje tylko laboratoriów, powstają same laboratoria.
- „Co wziąć z bazy” pokazuje półprodukty z maszyn stojących z pełnym wyjściem. Zaznaczone nie powstają w nowej fabryce,
  tylko stają się jej wejściem.
- Badania, taśmy, podajniki i maszyna montażowa są ustawione według tego, co gracz ma odblokowane.

## Miejsce i blueprint

- Mod zapisuje teren wokół bazy w kwadratach 8 × 8 pól. Wolny jest kwadrat bez wody, klifów, złóż, budynków i wrogów.
  Drzewa i skały nie przeszkadzają, bo gra usuwa je przy wklejaniu z Shift.
- Program bierze wolny prostokąt najbliżej laboratoriów, z zapasem 10 pól na taśmy. Teren nieodkryty wybiera dopiero, gdy
  odkryty jest dużo dalej. Gracz może kliknąć na mapie inne miejsce.
- Blueprint ma siatkę bezwzględną 20 000 × 20 000, więc trafia w wybrane miejsce, gdy gracz kliknie gdziekolwiek w promieniu
  10 000 pól od niego.
- Duży blueprint jest książką kwadratów 192 × 192, bo gra stawia duchy budynków tylko na widocznym terenie.
- Blueprint bazy pisze sama gra, a program zmienia tylko numery i położenie. Dlatego zostają w nim filtry, obwody, nazwy stacji i
  budynki z modów.
- Podłoże pod bazą omija trzy pola wokół pomp przybrzeżnych. Gra odrzuca cały blueprint, który brukuje brzeg pod taką pompą.

## Ograniczenia

- Taśmy z bazy do nowej fabryki i prąd podłącza gracz.
- W blueprincie bazy nie ma pojazdów, robotów ani zawartości skrzyń. Koparki na wyczerpanych złożach gra pominie.
- Przewody obwodów między kwadratami książki trzeba połączyć ręcznie. Program podaje ich liczbę.
- Obrona z okna „Dodaj” otacza nową fabrykę, nie starą bazę.
- „Ułóż od nowa” korzysta z receptur i liczby maszyn, a nie z obecnego przebiegu taśm. Receptury z modów są pomijane.
- Światy wgrane przed tą funkcją trzeba wgrać jeszcze raz.
- Fabryka podzielona na kilka takich samych części nie dostaje miejsca na mapie, bo każdą wkleja się osobno.

Sprawdzone w prawdziwym Factorio 1.1.110, 2.0.72, 2.0.76 i 2.1.23: baza i nowa fabryka stają dokładnie w zapisanych miejscach.
