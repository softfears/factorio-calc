# Dane gry

## Skąd pochodzą liczby

Folder `backend/src/main/resources/datasets/<id>/` zawiera `dataset.json` i arkusz ikon `icons.webp`. Pliki tworzy
`tools/dataset-generator`, który wykonuje etap `data` gry, czyli oryginalne skrypty Lua z repozytorium
[wube/factorio-data](https://github.com/wube/factorio-data) razem z modami `space-age`, `quality` i `recycler`. Dzięki
temu receptury recyklingu i wszystkie poprawki modów są takie jak w grze.

Każdy zestaw podaje wersję, mody i adres źródła. Widać je w Ustawieniach i w `GET /api/v1/datasets`.

Ręcznie dobrano tylko wartości, których nie ma w prototypach, i zapisano je w `tools/dataset-generator/definitions`:
domyślną recepturę, gdy jest kilka możliwych, domyślne maszyny i paliwa, przepustowość rurociągu oraz listę źródeł
prądu i planet z ich polskimi opisami. Co da się wydobyć i zbudować na planecie, wynika już z prototypów.

Technologie badane pakietami to przedmioty i receptury `research:<technologia>`. Tych, które odblokowuje się działaniem w
grze, nie ma. Nazwy pochodzą z plików językowych gry, a ikona to ikona tego, co technologia odblokowuje lub ulepsza, bo
arkusz nie ma obrazków technologii. `labResearch` podaje łączną premię szybkości laboratoriów po każdym poziomie.

Lista `defences` to mur, miny i wieżyczki z ich rozmiarem, zasięgiem, najtańszą pasującą amunicją, paliwem i prądem.
`enemies` planety mówi, czy są na niej gniazda (`NESTS`), czy terytoria demolisherów (`TERRITORIES`). Obie rzeczy wynikają z
prototypów.

### Nowa wersja gry

```bash
cd tools/dataset-generator
pip install -r requirements.txt
git clone --depth 1 --branch 2.1.28 https://github.com/wube/factorio-data prototypy/2.1.28
git clone --depth 1 https://github.com/factoriolab/factoriolab factoriolab
python3 generate.py --prototypes prototypy --labels factoriolab --output ../../backend/src/main/resources/datasets
```

Repozytorium `factorio-data` nie ma wszystkich nazw technologii. Przed generowaniem skopiuj do niego foldery `locale/en` z
folderu `data` serwera Factorio tej samej wersji, inaczej te nazwy zmienią się na zastępcze.

Aby dodać wersję, skopiuj plik w `definitions` i zmień `id`, `name` oraz `tag`.

## Mody i własne receptury

Mod to folder z plikiem `dataset.json` w katalogu wskazanym przez `DATASETS_DIR`. W Dockerze jest to folder `datasets`
w głównym katalogu repozytorium. Po dodaniu pliku uruchom backend ponownie, a zestaw pojawi się w Ustawieniach.

```bash
cp -r docs/przyklady/przykladowy-mod datasets/
```

- `extends` wskazuje zestaw, na którym mod bazuje. Bez niego plik musi być kompletny.
- Listy są scalane po `id`: nowe elementy dochodzą, istniejące są zastępowane w całości.
- `remove` usuwa elementy według sekcji, na przykład `{"recipes": ["coal-liquefaction"]}`.
- W `defaults.recipes` wartość `null` oznacza surowiec, którego fabryka nie wytwarza.
- Opcjonalny `icons.webp` to arkusz ikon 64 px w siatce co 66 px. Bez niego mod używa ikon bazy, a element bez ikony
  dostaje pierwszą literę nazwy.

Przy starcie program sprawdza każdy zestaw. Receptura bez produktów, bez czasu, z nieznanym przedmiotem albo taka,
której nie obsłuży żadna maszyna, zatrzymuje uruchomienie z opisem błędu.

### Receptura

| Pole | Znaczenie |
| --- | --- |
| `kind` | `CRAFTING`, `RECYCLING`, `MINING`, `PUMPING`, `BOILING`, `BURNING`, `HEATING`, `GENERATING`, `SOLAR`, `LIGHTNING`, `GROWING`, `SPOILING`, `ROCKET_LAUNCH`, `RESEARCH` |
| `categories` | kategorie; recepturę wykona maszyna, która obsługuje choć jedną z nich |
| `seconds` | czas bazowy przy szybkości 1 |
| `ingredients` | `item`, `amount`, opcjonalnie `minimumTemperature` |
| `products` | `item`, `amount`, opcjonalnie `probability` i `catalyst` (ilość niepowielana przez produktywność) |
| `allowedEffects` | dozwolone moduły: `speed`, `productivity`, `consumption`, `quality` |
| `maximumProductivity` | najwyższa premia produktywności |
| `surfaces` | miejsca, w których receptura działa; bez pola działa wszędzie |
| `neighbourBonusFrom` | maszyna, której sąsiedztwo zwiększa produkcję, na przykład reaktor |
| `research` | tylko przy `RESEARCH`: `units` (jednostki do zbadania, przy technologii bez końca do pierwszego poziomu z wpisu), `endless` i `unlocks` (pakiety nauki, które odblokowuje) |
| `machineless` | proces bez maszyny, na przykład psucie się |

Eksport do gry potrzebuje jeszcze kilku pól: przyłączy rur maszyny (`fluidInputs`, `fluidOutputs`), `fluidPort` przy
cieczach w recepturze, `undergroundId`, `splitterId` i `undergroundDistance` taśmy, `reach` podajnika oraz sekcji
`electricPoles`. Podłoża do wyboru to sekcja `floorings`: `id` przedmiotu, `tile` (nazwa pola w grze) i `walkingSpeed`
(mnożnik szybkości chodu). Sekcja `roboport` opisuje roboport: `size`, `logisticDistance` i `constructionDistance`
(zasięg od środka w polach), `idleWatts`, `maximumWatts`, `robotCapacity` i `storeId` (skrzynia na części). Bez niej nie
ma wyboru sieci logistycznej. Maszyna moda bez przyłączy nie trafi do blueprintu z recepturą, która używa cieczy.
