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
