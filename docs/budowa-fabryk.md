# Main bus i blueprinty

Zasady, według których planer rysuje main bus i odczytuje blueprinty. Rady dla gracza są w zakładce Poradnik
(`frontend/src/features/guide/guideContent.ts`), razem ze źródłami.

## Co trafia na magistralę

`MainBusRouter` przebudowuje policzony łańcuch. Reguły wynikają z praktyki opisanej na
[wiki](https://wiki.factorio.com/Tutorial:Main_bus):

| Reguła | Powód |
| --- | --- |
| Płyty z pieców i półprodukty dostarczane z zewnątrz zawsze zaczynają magistralę | to najczęściej używane przedmioty |
| Ruda i paliwo idą do pieców bezpośrednio | piece stoją przed magistralą |
| Inny przedmiot trafia na nią, gdy potrzebują go co najmniej dwa etapy | pojedyncze połączenie jest krótsze |
| Przedmiot, który zajmuje więcej taśm niż jego składniki, powstaje osobno przy każdym odbiorcy | na przykład kabel miedziany |
| Produkty rafinerii zostają przy rafinerii, a wyroby z nich (plastik, siarka) idą na magistralę | trzy oleje trzeba zużywać razem |
| Psujące się przedmioty nigdy nie trafiają na magistralę | na taśmie traciłyby świeżość |

Podział produkcji na kilku odbiorców zaokrągla liczbę maszyn osobno dla każdego, więc maszyn może być trochę więcej
niż w kalkulatorze.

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
- Połączenia wynikają z receptur: co jedna grupa wytwarza, a inna zużywa, zostaje połączone. Program nie śledzi
  narysowanych taśm. Używa ich najszybszego rodzaju i dobiera liczbę linii do maszyn.
- Czego blueprint nie wytwarza, dostaje dostawę z zewnątrz. Produkt końcowy dostaje cel równy największej możliwej
  produkcji. Jeśli na planie jest magistrala z tym przedmiotem, można się podłączyć do niej.
- Gra nie zapisuje receptur pieców i wierteł, dlatego wybiera je użytkownik.
- Blueprint bez maszyn, na przykład rozdzielacz taśm lub skrzyżowanie torów, ma podgląd, ale nie da się go dodać do
  planu.
- Podgląd zna rozmiary maszyn z danych gry i typowych budynków. Pozostałe elementy rysuje jako jedno pole.

## Eksport do gry

„Przenieś do gry” wysyła plan i schemat do `POST /api/v1/blueprints/export`. Pakiet `construction` układa fabrykę na
siatce, a `BlueprintWriter` zapisuje ją w formacie wersji 2.x albo 1.1, zależnie od zestawu danych.

### Układ

- Maszyny jednej receptury stoją w rzędzie. Rzędy idą z góry na dół, od surowców do produktów.
- Przy rzędzie biegną najwyżej cztery taśmy, po dwie z każdej strony. Do dalszej sięgają długie podajniki. Gdy brakuje
  miejsca lub podajniki nie nadążają, dwa składniki dzielą taśmę, każdy na swoim pasie.
- Przedmioty przechodzą między rzędami pionowymi taśmami po lewej, przez rozdzielacze i taśmy podziemne. Kiedy jedna
  taśma nie wystarcza, kolejna przejmuje nadmiar poprzedniej.
- Podajnik kładzie przedmioty tylko na dalszym pasie, więc rzędy oddają produkt na zmianę z góry i z dołu.
- Ciecze płyną rurami po prawej. Rury różnych cieczy nigdy się nie stykają.
- Średnie słupy zasilają maszyny i podajniki i tworzą jedną sieć. Prąd trzeba do niej doprowadzić.
- Wejścia są u góry, wyjścia u dołu. W wersji 2.x oznaczają je panele z ikoną.

### Czego nie ma w blueprincie

- Kopalni, pomp i upraw, bo ich miejsce zależy od mapy, oraz elektrowni.
- Recyklerów i silosów rakiet.
- Receptur z tak wieloma składnikami, że nie mieszczą się przy rzędzie (Spidertron).
- Beaconów. Okno ostrzega, które maszyny będą przez to wolniejsze.

Pominięte maszyny okno wymienia, a ich produkty stają się wejściami. Osobne ostrzeżenia dotyczą obiegów zamkniętych,
którym trzeba dać przedmioty na start (nadmiar wypływa z nich dopiero po zapełnieniu taśm), psujących się przedmiotów,
modułów jakości i podajników wolniejszych niż plan. Największy blueprint ma 20 000 budynków.

### Jak to jest sprawdzane

`GameSimulation` w testach czyta gotowy tekst i odtwarza zasady gry: pasy taśm, rozdzielacze, podajniki, rury i zasięg
słupów. Nie korzysta z kodu, który układał fabrykę. Testy sprawdzają, czy przykładowe fabryki osiągają cel, i czy
maszyny każdej receptury mieszczą się na siatce. Symulacja jest uproszczona i nie zastępuje próby w samej grze.
