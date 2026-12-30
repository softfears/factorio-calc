# Silnik obliczeniowy

## Plan produkcji

1. **Łańcuch.** Od celów w dół do surowców. Dla każdego przedmiotu obowiązuje jedna receptura: wynikająca ze źródła
   prądu, wybrana przez użytkownika, właściwa dla planety albo domyślna z zestawu danych. Przedmiot bez receptury albo oznaczony jako dostawa z zewnątrz kończy
   gałąź.
2. **Przeróbka produktów ubocznych.** Jeśli łańcuch tworzy na przykład ciężki olej, dochodzą dozwolone receptury
   krakingu.
3. **Tempo receptur.** Dla każdego przedmiotu: produkcja + dostawa − zużycie ≥ cel. Cały układ rozwiązuje
   programowanie liniowe, więc wspólne półprodukty, produkty uboczne i pętle takie jak Kovarex wychodzą dokładnie.
   Spośród równoważnych rozwiązań wygrywa to, które oszczędza surowce, a potem czas maszyn.
4. **Maszyny.** Liczba teoretyczna to tempo receptury podzielone przez tempo jednej maszyny. Liczba do postawienia to
   zaokrąglenie w górę każdego etapu osobno.
   Cel z polem `nonstop` jest wcześniej podniesiony do tego, co zrobią całe maszyny pracujące bez przerwy (`NonstopTargets`,
   opis w [Linia części obok fabryki](budowa-fabryk.md#linia-części-obok-fabryki)).
5. **Logistyka i wąskie gardła.** Taśmy, rurociągi i podajniki dla obliczonych strumieni.

### Solver

`DualSimplexSolver` to sympleks dualny na skróconej tablicy: kolumny zmiennych bazowych nie są przechowywane, bo i tak byłyby
jednostkowe. Cel jest zawsze nieujemny, więc zadanie nie może być nieograniczone, a punkt startowy jest gotowy. Wynikiem jest
rozwiązanie albo wiersz, który dowodzi sprzeczności; z niego bierze się komunikat o cyklu bez wyjścia. Na końcu
każdy warunek jest sprawdzany z dokładnością do `1e-7` jego własnych składników, a gdy mała ilość zginęła obok ogromnej, solver
liczy dalej z drobniejszą tolerancją. Dzięki temu 0,1 sztuki na minutę nie ginie obok miliarda. Minimalna różnica
kosztów (`1e-9`) rozstrzyga remisy i nie zmienia wyniku. Po przekroczeniu limitu kroków solver zgłasza błąd zamiast się zapętlić.

Wyniki sprawdza niezależny program HiGHS. Zadania i odpowiedzi leżą w `linear-programs.json` przy testach, a skrypt
`tools/solver-reference/reference.py` liczy je od nowa.

### Osiągi maszyny

- szybkość = szybkość maszyny × jakość × (1 + suma premii), nie mniej niż 20% wartości podstawowej
- zużycie energii = moc maszyny × (1 + suma premii), nie mniej niż 20%, plus pobór stały
- produktywność = premia maszyny + moduły + badania, w wersji 2.x najwyżej +300%; nie powiela katalizatorów, czyli
  części składnika, która wraca z receptury
- beacony w 2.x słabną z liczbą beaconów w zasięgu według profilu z danych gry
- jakość modułu wzmacnia tylko jego korzystne działanie, a wynik jest zaokrąglany w dół do pełnego procenta (przy
  modułach jakości do 0,1%), tak jak w grze: Productivity module daje kolejno 4, 5, 6, 7 i 10%

Średnia moc odpowiada wyliczonemu obciążeniu. Moc szczytowa zakłada, że pracują wszystkie postawione maszyny.

### Moduły w piecach i liczba koparek

Piec i jego moduły wybiera się raz, dla wszystkich pieców. Z danych gry 2.1.28:

| | Stone furnace | Steel furnace | Electric furnace |
| --- | --- | --- | --- |
| Szybkość | 1 | 2 | 2 |
| Gniazda na moduły | 0 | 0 | 2 przy każdej jakości |
| Energia | 90 kW z paliwa | 90 kW z paliwa | 180 kW prądu i 6 kW stale |

- Jakość pieca mnoży szybkość: Uncommon ×1,3, Rare ×1,6, Epic ×1,9, Legendary ×2,5. Liczba gniazd i pobór prądu się nie
  zmieniają.
- Produktywność działa na każdym etapie osobno, więc przy stali oszczędza rudę dwa razy: na płytach i na samej stali.
- Moduły w piecach zmieniają zapotrzebowanie na rudę, a z niego wynika liczba koparek. Zliczane są koparki dla całej
  fabryki, także do węgla i kamienia. Electric mining drill ma 3 gniazda, Big mining drill 4.
- Jakość koparki nie przyspiesza wydobycia, tylko wolniej wyczerpuje złoże. Program nie liczy, na jak długo wystarczy złoże.
- Wybór dla wszystkich pieców usuwa wyposażenie ustawione w kalkulatorze osobno dla receptur wytapiania. Piece, które
  już stoją na schemacie, zachowują swoje przy dodawaniu kolejnej fabryki.

### Moduły dobierane przez program

`modules` w planie mówi, po co mają być moduły, i jakie gracz już ma (poziom 1–3). `ModulePlanner` wypełnia nimi gniazda przed
obliczeniami, dla każdej receptury osobno. Moduły ustawione przez gracza dla rodzaju maszyny albo receptury zostają, także
wybór „bez modułów”.

Poziom dotyczy wszystkich modułów planu, także ustawionych wcześniej dla laboratoriów, ich beaconów, pieców, koparek i
pojedynczych receptur. Lepsze zamieniają się na najlepsze tego samego rodzaju w tym poziomie (`withinModuleLevel` w
przeglądarce), a okna wyboru nie pokazują lepszych. Bez celu modułów poziomu nie ma i nic się nie zmienia. Maszyny, które
już stoją na schemacie, zachowują swoje moduły.

| Cel | Co dostają maszyny |
| --- | --- |
| `AUTO` | produktywność w celach fabryki i w pakietach dla jej laboratoriów, bo oszczędność działa tam na cały łańcuch; wydajność w koparkach i szybach; reszta jak `FEWER_MACHINES` |
| `FEWER_MACHINES` | mieszanka prędkości i wydajności: najpierw najmniej maszyn, potem najmniej prądu, potem najmniej modułów |
| `LESS_POWER` | tylko wydajność i nie więcej, niż potrzeba do najniższego zużycia w grze (20%) |
| `FEWER_RESOURCES` | produktywność wszędzie, gdzie gra na nią pozwala; reszta jak `FEWER_MACHINES` |

- Produktywność zmienia zapotrzebowanie na wszystko wcześniej, więc jest ustalana pierwsza, a liczba maszyn dopiero po niej.
- Produktywność spowalnia. Gdyby maszyna miała spaść poniżej 40% szybkości, część gniazd dostaje moduły prędkości.
- Jedna maszyna, która i tak ma zapas czasu, dostaje wydajność, bo prędkość niczego by tam nie skróciła.
- Schemat zapisuje moduły w swoich elementach. Kolejna fabryka z innym wyborem nie zmienia więc tych, które już stoją.
- Program nie dobiera jakości modułów, beaconów (poza schematami laboratoriów) ani szybszych maszyn i nie liczy, kiedy koszt
  modułów się zwróci.

### Laboratoria

Jednostka badań technologii to przedmiot typu `RESEARCH`, a laboratorium robi ją z pakietów nauki. Cel `research:<technologia>`
60/min daje więc liczbę laboratoriów i całą produkcję pakietów. Zmierzono na serwerze Factorio 2.1.28:

- szybkość = szybkość laboratorium × jakość × (1 + badania szybkości) × (1 + moduły), czyli badania mnożą się z modułami
- produktywność = moduły + Research productivity, bez mnożenia jednej przez drugą; mniej pakietów na jednostkę
- Biolab zużywa połowę pakietów (`ingredientShare` 0,5), laboratorium nie przyjmuje modułów jakości i nie ma stałego poboru prądu

Laboratoria nie potrzebują technologii. Cel `laboratories:<cykl w s>:<pakiety>`, na przykład `laboratories:60:automation+logistic`,
to laboratoria, które zużywają podane pakiety po równo (`LaboratoryWork`). Jego jednostka to po jednej zużytej sztuce każdego pakietu,
więc 100/min zawsze daje 100 pakietów na minutę, także z Biolabem i produktywnością. Takich receptur jest za dużo na listę w
zestawie danych, dlatego powstają na żądanie, tak samo w przeglądarce. Cele `research:<technologia>` z kalkulatora i starszych
projektów działają jak dotąd.

Schemat laboratoriów z beaconami (`laboratoryScheme`) sam wyznacza, ile beaconów sięga do jednego i ile laboratoriów obsługuje jeden beacon.
`SetupResolver` zastępuje tym liczby z wyposażenia, a moduły i jakość beaconów zostawia. Układy opisuje [budowa-fabryk.md](budowa-fabryk.md).

Badania szybkości ustawia się w planie jako poziom `lab-research-speed`. Pakiety, których nie da się zrobić na planecie, są
dostawą z zewnątrz, tak jak inne przedmioty.

### Zależności cykliczne

Składowe silnie spójne grafu receptur wskazują pętle. Pętla, która wytwarza więcej, niż zużywa, jest liczona normalnie,
a program przypomina o zapasie na start. Pętla, która sama się nie utrzyma, jest przerywana dostawą jednego przedmiotu
z zewnątrz i opisana w komunikacie.

## Analiza narysowanej fabryki

Planer nie powtarza wyniku kalkulatora. Dla narysowanych maszyn i linii szuka stanu ustalonego: najpierw największego
wspólnego udziału wszystkich celów, potem jak najwięcej każdego z osobna. Ograniczeniami są liczba maszyn,
przepustowość każdej linii i magistrali oraz limity dostaw. Tak jak w grze produkt
uboczny bez odbioru zatrzymuje maszynę. Wyjątkiem jest koniec schematu, czyli maszyny, od których nie prowadzi żadne
połączenie: przyjmujemy, że ich produkty ktoś odbiera na bieżąco. Pracują tym, co zostawią im cele.

### Optymalizacja i uzupełnianie

Podstawą jest bilans. Dobiera liczbę maszyn i linii tak, aby dostarczyć cele i zablokowane wartości. Blokada trzyma liczbę maszyn
albo dokładny strumień, a dostawcy liczą się od strumienia, nie od zaokrąglonej liczby maszyn. Gdy blokady się
wykluczają, program pokazuje, która wartość nie pasuje do reszty. Niepodłączone wejście lub wyjście nie jest ograniczeniem.

**Uzupełnij składniki** dobudowuje wszystko, czego brakuje na niepodłączonych wejściach, aż do surowców. Receptury,
maszyny i moduły bierze z planu i ustawień. Program nie porównuje przy tym alternatywnych receptur pod kątem
surowców, liczby budynków ani energii. Najpierw korzysta z produkcji, która już jest na schemacie, a wariant „osobnym łańcuchem” buduje
wszystko od nowa.

**Dopasowanie ilości** działa samo przy tworzeniu fabryki i linii części, więc nowa fabryka od razu ma dobre liczby. Przycisk
„Dopasuj ilości” pojawia się na pasku dopiero, gdy schemat nie osiąga celów, na przykład po ręcznej zmianie albo wklejeniu
blueprintu. W podsumowaniu jest też wtedy, gdy brakuje tylko zapasu, a w menu pustego miejsca zawsze. Sam bilans wystarcza
do celów, ale zostawia maszyny bez zapasu, bo zaokrągla każdy etap osobno: 4 maszyny zamiast 3,1 zużywają więcej, niż
przewidziano dla ich dostawców. Program po kolei:

1. dobudowuje brakujące składniki, jak „Uzupełnij składniki”,
2. dopasowuje liczby do celów i blokad według bilansu,
3. dokłada maszyny, taśmy i rury, aż wszystkie postawione maszyny mogą pracować naraz bez przerwy.

Wyjątkiem w kroku 3 są maszyny, których cele potrzebują przez mniej niż jedną czwartą czasu. Dostają składniki na cztery
razy więcej, niż wymagają cele. Przy zapasie dwa razy małe fabryki sześciu pakietów ruszały w grze nawet dwa razy wolniej.
Jedna maszyna montażowa robi paliwo dla dziesiątek reaktorów, więc karmiona bez przerwy zajęłaby ponad sto wirówek, a
wystarcza jedna lub kilka. Tak samo liczy lista braków w podsumowaniu, gdy cele są osiągnięte. Zablokowane elementy, linia
części pracująca bez przerwy i fabryki bez celów liczą się nadal po pełnej pracy.

Produkt uboczny, którego nikt nie odbiera, zatrzymuje maszynę. Dlatego krok 3 dokłada też kraking, aby przy pełnej pracy
końcowych maszyn nic nie zostawało. Samych końcowych produktów nie powiększa po to, by zużyć nadmiar.

Bilans z kroku 2 liczy się w trzech etapach: najpierw cele i blokady, potem wielkość produktów bez celu, a na końcu
najkrótsza droga. Późniejszy etap nie może pogorszyć wcześniejszego. Gdy wszystko było jedną sumą, w bardzo dużej fabryce
bez celów taniej wychodziło zmniejszyć produkcję prawie do zera.

W kroku 3 nic się nie zmniejsza, a przyrost jest możliwie mały względem tego, co już stoi. Elektrownia rośnie razem z
fabryką. Zablokowane elementy i limity dostaw zostają, a program mówi, czego przez nie nadal zabraknie. Fabryka robi tyle
samo co wcześniej, jeśli ma podany cel. Zapas maszyn kosztuje miejsce i moc szczytową.

Krok 2 może zabrać maszyny, bo dopasowuje liczby także w dół, na przykład po zmniejszeniu celu. Wyjątkiem są maszyny
zablokowane i te oznaczone jako zbudowane: stoją już w grze, więc ich zabranie byłoby tylko dodatkową pracą.
Gdy przez blokady lub limity dostaw nie da się osiągnąć wszystkich celów, krok 2 nie zmniejsza niczego. Bilans wybiera wtedy
niektóre cele, a pozostałe traciłyby to, co miały.

Po każdej zmianie program pokazuje okno „Co zmieniła optymalizacja”: ile celów fabryka osiągała wcześniej i ile teraz, liczbę
maszyn, linii i szczytowy pobór mocy przed i po, osobno etapy powiększone i pomniejszone oraz wszystkie sprzeczności. Sama
suma ukrywała zabrane maszyny, gdy w innym miejscu przybyło ich więcej. „Cofnij zmiany” przywraca poprzedni schemat.

**Zmniejsz do minimum** w podsumowaniu wykonuje sam bilans, dla tych, którzy wolą mniej maszyn. Cele są wtedy nadal
osiągnięte, dlatego podsumowanie pisze o braku zapasu, a nie o niedoborze. „Za mało przy pełnej pracy” zostaje dla fabryk,
które celów nie osiągają albo ich nie mają. Dostawa narysowana na schemacie liczy się w tej liście tak samo jak produkcja.

Połączenie jest dozwolone tylko wtedy, gdy jego początek wytwarza dany przedmiot, a koniec go zużywa. Sprawdza to
interfejs przy rysowaniu i backend przy analizie.

## Założenia i ograniczenia

- Podajniki: przenoszenie ze skrzyni do skrzyni, bez wpływu jakości. Czas obrotu to wartości z wiki.
  Prąd podajników wchodzi do sumy: przeniesienie jednej porcji kosztuje moc ruchu × czas obrotu, a do tego każdy
  podajnik stale pobiera moc spoczynkową. W szczycie liczy się ruch potrzebny, gdy pracują wszystkie maszyny.
  Ramię liczone jest jako ruszające się przez cały obrót, więc wynik jest lekko zawyżony. Paliwo podajników
  opalanych nie jest liczone, a podajników przy skrzyniach i między taśmami program nie zna.
- Rurociąg: w 2.x 1200/s, czyli jedna pompa na ciąg. W 1.1 przyjęto 1000/s jako wartość planistyczną, bo rzeczywista
  zależy od długości rur.
- Moduły jakości: program pokazuje szansę na lepszy produkt, ale nie liczy całej kaskady jakości.
- Wieża rolnicza: 48 poletek, bez czasu pracy dźwigu.
- Aquilo: bez ciepła potrzebnego do ogrzania budynków.
- Start rakiety: stałe 40,6 s na animację.
- Para o różnych temperaturach jest jednym przedmiotem. Schemat, który podłącza turbinę do chłodniejszej pary z boilera,
  dostaje ostrzeżenie.
- Transport między planetami nie jest liczony, a dostawa z innej planety to dostawa z zewnątrz. Tylko fabryka „Bez
  planety” ze starszego projektu miesza receptury z różnych planet.

Zasady wyboru receptur na planetach i obliczania elektrowni opisuje [planety-i-zasilanie.md](planety-i-zasilanie.md).
