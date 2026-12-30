# Wytyczne planowania fabryk

Zasady, według których program układa fabrykę na siatce gry. Nadają się też do budowania ręcznie. Spisane po przejrzeniu
tego, jak budują gracze, i po próbach w Factorio 2.1.28. Cel: jak najmniej pól przy pełnej produkcji z planu.

## 1. Najpierw liczby

- Policz maszyny i przepływy, dopiero potem rysuj. Przepustowość taśmy: żółta 15/s, czerwona 30/s, niebieska 45/s,
  zielona 60/s. Połowa taśmy to jeden pas.
- Zapełniaj taśmę najwyżej w 95%. Podajniki i rozdzielacze zostawiają przerwy.
- Podajnik biorący z taśmy osiąga około 70% prędkości, którą ma między skrzyniami. Taką liczbą trzeba go planować.
- Szybsza maszyna z modułami prędkości zajmuje mniej miejsca niż kilka wolnych.

## 2. Bloki zamiast jednej długiej linii

- Blok to jedna albo dwie linie maszyn z tą samą recepturą. Kolejne maszyny stoją bez przerw.
- **Dwie linie, wspólne taśmy w środku.** Podajniki obu linii korzystają z tych samych taśm. Odpada druga para taśm,
  a produkt trafia na oba pasy.
- **Dwa składniki na jednej taśmie**, każdy na swoim pasie. Doprowadza się je z dwóch stron do pierwszego kafelka.
- Do drugiej taśmy od maszyny sięga długi podajnik. Więcej niż dwie taśmy po jednej stronie nie mają sensu.
- Długość linii wyznacza taśma: kończ blok tam, gdzie kończy się jej przepustowość.

## 3. Podawanie z maszyny do maszyny

- Jeśli przedmiot ma jednego odbiorcę, postaw maszyny naprzeciw siebie i połącz je podajnikiem. Taśma jest wtedy
  zbędna.
- Wzór: 3 maszyny kabli na 2 maszyny zielonych układów. Kable zajmują na taśmie więcej miejsca niż miedź, z której
  powstają, więc nie opłaca się ich wozić.
- To samo opłaca się przy stali: piece żelaza stoją naprzeciw pieców stali.
- Rozdziel maszyny tak, żeby w każdej linii proporcja była podobna do tej z planu.

## 4. Miejsce między blokami

- Bloki, które coś sobie przekazują, stawiaj obok siebie. Droga taśmy liczy się tak samo jak powierzchnia.
- Zostaw od 2 do 4 wolnych kolumn i od 1 do 3 wierszy na taśmy. Przy ponad 70 blokach potrzeba około 7 kolumn i
  6 wierszy, bo ciaśniejszych nie da się połączyć.
- Odstępy są potrzebne tylko na czas prowadzenia taśm. Kiedy wszystko jest połączone, zsuwaj fabrykę po jednym rzędzie i
  jednej kolumnie. Zwykle znika tak od 10 do 20% powierzchni.
- Skrzyżowania prowadź pod ziemią. Zakręty i rozdzielacze stawiaj poza blokiem.
- Rury prowadź pod ziemią, a rur z różnymi cieczami nigdy nie kładź obok siebie.
- Jeśli jedna taśma nie wystarcza, następna przejmuje nadmiar poprzedniej przez rozdzielacz z priorytetem.
- Fabryka powinna być zbliżona do kwadratu. Wejścia trzymaj po jednej stronie, a wyjścia po przeciwnej.

## 5. Bardzo duże fabryki

- Nie rób jednej sieci z wielu równoległych taśm tego samego przedmiotu. Daj każdej grupie odbiorców własne piece i własną
  taśmę. Taśmy, które nic sobie nie przekazują, dużo łatwiej poprowadzić.
- Zaokrąglaj liczbę maszyn w górę osobno dla każdej taśmy. Jeden brakujący piec zabiera żelazo ostatniej maszynie na taśmie,
  a z nią całemu pakietowi.
- Od około 100 bloków buduj kilka mniejszych, takich samych fabryk obok siebie.

## 6. Prąd

- Słup stoi w wolnym polu w rzędzie podajników. Osobna kolumna na słupy jest potrzebna dopiero, gdy brakuje tam miejsca.
- Każda maszyna elektryczna i każdy podajnik musi dotykać obszaru zasilania, a wszystkie słupy muszą tworzyć jedną sieć.
- Do gotowej fabryki wystarczy doprowadzić jeden przewód z elektrowni.

| Słup | Rozmiar | Obszar zasilania | Przewód | Kiedy |
|---|---|---|---|---|
| mały (Small electric pole) | 1×1 | 5×5 | 7,5 | początek gry |
| średni (Medium electric pole) | 1×1 | 7×7 | 9 | domyślny wybór |
| stacja (Substation) | 2×2 | 18×18 | 18 | duże bloki, mniej słupów |
| duży (Big electric pole) | 2×2 | 4×4 | 32 (1.1: 30) | tylko dalekie linie |

Każdy poziom jakości wydłuża przewód o 2 pola i przesuwa każdą krawędź obszaru o 1 pole. Uncommon, Rare i Epic to
poziomy 1–3, a Legendary to 5, więc średni słup Legendary zasila 17×17. Wartości odczytano z gry w wersji 2.1.28.

## 7. Receptury

- Maszyny montażowe, zakłady chemiczne i podobne dostają recepturę razem z blueprintem.
- Piec nie ma w grze takiego ustawienia. Wytapia to, co włoży mu podajnik, dlatego na jego taśmę może trafiać tylko
  jedna ruda (obok niej paliwo na drugim pasie).

## 8. Czego się spodziewać

Pola całego prostokąta fabryki ze średnimi słupami, z hutą w środku. „Luźno” to rzędy z pierwszej wersji eksportu.

| Fabryka | Luźno | Zwarcie | Ile razy mniej | Produkcja w grze / cel na sekundę |
|---|---|---|---|---|
| Czerwona i zielona nauka, 60/min każda | 5412 | 1395 | 3,9 | tylko w symulacji |
| Czerwona, zielona i niebieska nauka, 30/min każda | 19 425 | 3192 | 6,1 | 0,50, 0,50 i 0,49 / 0,50 |
| Zielone układy 2/s | 1976 | 621 | 3,2 | 2,00 / 2 |
| Zielone układy 20/s | 22 016 | 4624 | 4,8 | 20,0 / 20 |
| Procesory (Processing unit), 20/min | 18 368 | 2816 | 6,5 | 0,33 / 0,33 |
| Kovarex | 5439 | 896 | 6,1 | 0,083 / 0,083 |

Dziesięć razy mniej da się osiągnąć dopiero mocniejszym sprzętem: modułami, beaconami, szybszymi maszynami i taśmami.
Przy tych samych maszynach same maszyny zajmują już dużą część pola.

## 9. City blocks

Bok bloku to wielokrotność chunka, a wszystkie pociągi mają tę samą długość. Sygnał łańcuchowy stoi przed skrzyżowaniem, zwykły za nim, a za
skrzyżowaniem musi zmieścić się cały pociąg. Szczegóły są w [opisie budowy fabryk](budowa-fabryk.md#city-blocks).

## Źródła

- [City blocks: rozmiar i sygnały](https://factorio-wiki.pages.dev/en/logistics/city-block-layout) i
  [Forum Factorio: rozmiar bloku](https://forums.factorio.com/viewtopic.php?p=581810).
- [FactorioAccess, Chapter 12: Factory building guidance](https://github-wiki-see.page/m/Factorio-Access/FactorioAccess/wiki/Chapter-12-%E2%80%90-Factory-building-guidance):
  podwójne linie ze wspólnymi taśmami, dwa przedmioty na taśmie, długie podajniki, podawanie bezpośrednie, słupy między
  maszynami.
- [Forum Factorio: zwarta fabryka 200 nauki na minutę](https://forums.factorio.com/viewtopic.php?p=467421): gęste bloki
  i krótkie połączenia.
- [Forum Factorio: małe fabryki](https://forums.factorio.com/viewtopic.php?p=583458): szybkie maszyny zamiast wielu.
- [Forum Factorio: baza na 10 SPM na polu 58 × 42](https://forums.factorio.com/viewtopic.php?p=615272): tylko 119 pustych
  pól, podawanie z maszyny do maszyny i przeplatane taśmy.
- Zasięgi słupów, porty cieczy i prędkość podajników: próby na serwerze Factorio 2.1.28.
