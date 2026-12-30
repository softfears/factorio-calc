# Planety i zasilanie

## Fabryka na planecie

Projekt ma po jednej fabryce na planetę, każda z własnymi celami, elektrownią i schematem. Przełączają je zakładki
nad planerem, a na pozostałych stronach lista w górnym pasku. Nowa fabryka przejmuje z otwartej wybór maszyn, moduły,
badania i logistykę, a cele i receptury zaczyna od zera. Vanilla ma tylko Nauvis, więc nie pokazuje zakładek.

Dla każdego przedmiotu receptura wynika kolejno z:

1. wybranego źródła prądu (na przykład para z wymiennika ciepła),
2. ręcznego wyboru użytkownika: dostawy albo receptury,
3. planety: jej własnej receptury, na przykład metali z lawy na Vulcanusie,
4. receptury domyślnej, jeśli działa w tym miejscu.

Przedmiot, który na planecie dałoby się zrobić wyłącznie z dostaw, przyjeżdża gotowy. Nie dotyczy to celów: te zawsze
powstają na miejscu. Lista takich przedmiotów jest liczona przy generowaniu danych z tego, co planeta naprawdę daje.
Receptura lub maszyna, która nie działa na danej planecie, jest dozwolona po ręcznym wyborze, ale dostaje ostrzeżenie.

To, co leży na planecie (`resources`), też przychodzi z zewnątrz. Drewno na Nauvis pochodzi więc ze ściętych drzew, a nie z
farmy, która wymaga wieży rolniczej z Gleby. Farmę można wybrać ręcznie jako recepturę drewna.

Gdy recepturę wykona kilka maszyn, program sam nie bierze takiej, której nie da się zbudować na tej planecie. Na Nauvis nasiona
drzew robi więc maszyna montażowa, a nie biochamber. Maszyna wybrana w Ustawieniach albo przy elemencie ma pierwszeństwo. Element
narysowany wcześniej z modułami, które mieszczą się tylko w maszynie z innej planety, tę maszynę zachowuje.

### Wybór pakietów nauki

„Dodaj” i „Schemat fabryki” pokazują wszystkie pakiety, które da się zrobić na danej planecie, od najniższego tieru do
najwyższego. Można wybrać jeden albo dowolny zestaw. Lista wynika z danych gry: receptura musi działać na planecie, a
pakiet nie może być na liście przedmiotów, które przyjeżdżają gotowe. Dlatego Nauvis w Space Age ma sześć pakietów, bez
kosmicznego, który powstaje tylko na platformie.

- „Dodaj” stawia kolejną fabrykę pod obecnymi, jako osobną grupę z własnym main busem. Cele w kalkulatorze rosną do sumy
  tego, co mają dostarczać wszystkie narysowane fabryki. Usunięcie fabryki ani Cofnij ich nie zmniejsza.
- „Schemat fabryki” rysuje wszystko od nowa i zastępuje cele.
- Kilka elektrowni na jednym schemacie dzieli się poborem proporcjonalnie do mocy, dla której je narysowano. Fabryka
  dodana bez elektrowni korzysta z istniejącej, którą powiększy „Dopasuj ilości”.

### Brakujące wybory

W obu oknach nic nie jest zaznaczone z góry, także układ, laboratoria, taśmy, przepalanie, podłoże, obrona i prąd. „Bez podłoża” albo
„Bez laboratoriów” to też wybór, który trzeba kliknąć. Dopóki czegoś brakuje, główny przycisk jest przygaszony: po najechaniu
wypisuje niezaznaczone rzeczy (`missingChoices`), a kliknięty przewija okno do pierwszej z nich. Liczą się tylko pytania
widoczne w oknie. Zaznaczone zostają ustawienia zapisane już w projekcie, na przykład taśmy poprzedniej fabryki. Strona main busa oraz miejsce
i długość cyklu laboratoriów mają wartość domyślną, więc nie trafiają na listę. Poziom Lab research speed trzeba podać, gdy fabryka ma laboratoria.

### Roztrzaskana Planeta

Na Shattered Planet w grze nie da się lądować ani budować. Zakładka opisuje więc platformę kosmiczną w drodze do niej:
surowcami są odłamki asteroid, prawie nie ma słońca, a maszyny na paliwo nie działają. Polska nazwa to nasze
tłumaczenie.

## Elektrownia

Prąd i ciepło są zwykłymi przedmiotami. Jedna sztuka to 1 MJ, więc przepływ na sekundę czyta się jako moc w MW. Dzięki
temu elektrownia trafia do łańcucha, na schemat i do kosztorysu razem z paliwem, wodą i wydobyciem.

| Źródło | Gdzie do wyboru |
| --- | --- |
| Para z kotłów | Nauvis, Fulgora, Gleba, Aquilo |
| Panele słoneczne | wszędzie |
| Reaktory nuklearne | Nauvis, Fulgora, Gleba, Aquilo, platforma |
| Wieże grzewcze | Nauvis, Fulgora, Gleba, Aquilo |
| Para z kwasu siarkowego | Vulcanus |
| Kolektory piorunów, piorunochrony | Fulgora |
| Reaktory fuzyjne | wszędzie |

Na Vulcanusie nie ma kotłów ani reaktorów nuklearnych, bo woda powstaje tam z pary i elektrownia zasilałaby się własnym
produktem.

### Moc

- Elektrownia pokrywa **szczytowy** pobór całej fabryki, także własnych pomp, wiertnic i zakładów. Program powtarza
  obliczenia, aż rozbudowa elektrowni przestaje zmieniać pobór.
- Do tego dochodzi zapas podany w MW. Bez dopasowania do fabryki ta liczba jest całą mocą, co pozwala narysować samą
  elektrownię.
- Gdy źródło zużywa więcej prądu, niż wytwarza, program mówi, że elektrownia się nie utrzyma.
- „Dopasuj ilości” na schemacie dopasowuje elektrownię do narysowanych maszyn.

### Pora dnia

- Panel słoneczny daje średnio 70% mocy znamionowej razy nasłonecznienie planety. Do pracy w nocy program dolicza
  akumulatory: 16,8% dobowej energii szczytowej, zgodnie z
  [proporcjami z wiki](https://wiki.factorio.com/Power_production/Optimal_ratios).
- [Kolektory piorunów](https://wiki.factorio.com/Lightning_collector): średnia liczba uderzeń w zasięgu z danych gry, przy
  ustawieniu w siatce, pomniejszona o 25% na energię, która ucieka z bufora. Bufor wiki opisuje na dwa sposoby, więc to
  ostrożna wartość planistyczna.
- Platforma w drodze do Shattered Planet nie ma dnia ani nocy, więc nie potrzebuje akumulatorów.

### Reaktory

Reaktory nuklearne i fuzyjne stoją domyślnie w dwóch rzędach i korzystają z premii za
[sąsiedztwo](https://wiki.factorio.com/Nuclear_reactor). Premię można wyłączyć.

## Czego program nie liczy

- Rur cieplnych i ich spadku temperatury oraz zapasu ciepła w reaktorach.
- Ogrzewania budynków na Aquilo.
- Obrony, na przykład wieżyczek na platformie.
