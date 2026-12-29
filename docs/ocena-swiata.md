# Ocena świata z gry

Zakładka „Moja baza” przyjmuje zapis gry i mówi, jak działa fabryka, co ją hamuje i co dobudować.
Blueprint bazy i dobudowywanie do niej opisuje [rozbudowa własnej bazy](rozbudowa-bazy.md).

## Jak świat jest odczytywany

1. Backend czyta z nagłówka zapisu wersję gry i listę modów.
2. Pobiera z factorio.com serwer w tej samej wersji (raz dla każdej wersji) albo używa gry z `FACTORIO_EXECUTABLE`.
   Na Windowsie i macOS, gdzie nie ma takiego serwera do pobrania, szuka zainstalowanej gry w typowych folderach.
3. Otwiera **kopię** zapisu z małym modem i przyspiesza 10 minut gry. Mod co 2 sekundy gry notuje stan każdej maszyny
   i brakujące składniki. Raz zapisuje też blueprint bazy i teren wokół niej.
4. Pomiar trafia do bazy, a wgrany plik jest usuwany. Ocena powstaje z pomiaru przy każdym otwarciu.

Ten sam mod można pobrać ze strony i uruchomić we własnej grze. To droga dla światów z modami, bo serwer ich nie ma
i otwiera taki świat bez ich budynków. Wynik, `world.json`, wgrywa się tak samo jak zapis.

## Ocena

| Część | Waga | Co znaczy 100 |
| --- | --- | --- |
| Dostawy | 35 | żadna maszyna nie czekała na składniki |
| Energia | 25 | żadnej nie brakowało prądu |
| Nauka | 20 | laboratoria pracowały cały czas albo zużyły wszystkie pakiety, które fabryka może zrobić |
| Złoża | 10 | rudy starczy na co najmniej 10 godzin |
| Porządek | 10 | każda maszyna ma recepturę, paliwo i rudę |

Wynik to średnia geometryczna z tymi wagami. Część, której nie da się ocenić (np. nauka bez laboratoriów), odpada
razem z wagą. Ocena nie przekracza dwukrotności energii: maszyny bez prądu niczego nie zużywają, więc dostawy
wyglądałyby na doskonałe. Maszyna z pełnym wyjściem nie obniża oceny, bo czeka tylko na odbiorcę.

## Przyczyny i poprawki

Program idzie od maszyny, która czeka, do źródła braku. Dlatego dziesięć stojących etapów daje jeden wpis.

| Co widać u źródła | Wniosek |
| --- | --- |
| nikt nie robi przedmiotu | zbudować produkcję albo dowozić |
| maszyny pracują bez przerwy | za mało maszyn; podana jest ich liczba razem z brakującymi wcześniejszymi etapami |
| maszyny mają pełne wyjście | przedmiot nie dojeżdża: taśma, podajnik, pociąg |
| pełne wyjście, a receptura ma kilka produktów | drugi produkt nie ma odbiorcy |
| maszyny bez prądu lub paliwa | najpierw energia |
| każdy czeka na każdego | pusta pętla, trzeba włożyć pierwszą partię |
| laboratoria czekają, a maszyny każdego pakietu dają mniej niż 90% tego, co one zużyłyby, i różnią się między sobą najwyżej o 25% | laboratoria są szybsze niż fabryka; to nie usterka, a ocena jej za to nie obniża |
| kraking czeka na olej, ale nikt nie czeka na jego produkt | nic, rafinerie stoją z braku odbiorców |

Gdy jeden pakiet jest wyraźnie słabszy od pozostałych, program radzi dobudować go tylko do poziomu najlepszego z nich.
Wolne miejsca na moduły liczą się tylko w recepturach, których wszystkie maszyny razem pracują przez co najmniej 80% czasu.
Beacony bez modułów są osobnym wpisem z mocą, którą pobierają.

Brakująca ilość jest ograniczona do tego, co naprawdę zużyją dalsze etapy, żeby nie doradzać pieców dla maszyn, które
i tak nie mają pracy. „Zaplanuj w planerze” zakłada projekt z brakującym przedmiotem jako celem, z badaniami i
taśmami gracza. „Otwórz fabrykę w planerze” przenosi wszystkie maszyny pogrupowane według receptur.

## Ograniczenia

- Ocena obejmuje 10 minut. Fabryka z rzadkimi dostawami pociągiem może w tym czasie wyglądać gorzej lub lepiej.
- Program nie śledzi, dokąd prowadzi taśma. Mówi, że przedmiot nie dociera, i pokazuje gdzie, ale nie wskazuje miejsca przerwy.
- W planerze połączenia wynikają z receptur, a nie z taśm w grze. Pomijane są receptury z modów.
- Obsługiwane są zapisy z wersji 1.1 i nowszych.
- Serwer Factorio działa tylko na procesorach x86-64. Na innych zostaje mod.
- Odczyt sprawdzono na Linuksie na zapisach z 1.1.110, 2.0.76, 2.1.23, 2.1.24 i 2.1.28. Droga przez grę zainstalowaną na Windowsie i
  obraz Dockera nie były uruchamiane.
