# Architektura

```
frontend (React)  ──REST/JSON──►  backend (Spring Boot)  ──JPA──►  PostgreSQL
                                        │
                                        └── zestawy danych gry (pliki JSON)
```

Wszystkie obliczenia wykonuje backend. Frontend wysyła plan, pokazuje wynik i pilnuje wygody edycji. Nie zawiera
żadnego wzoru z gry, poza przeliczaniem jednostek do wyświetlenia.

## Backend

Pakiety w `com.factorioplanner`:

| Pakiet | Odpowiedzialność |
| --- | --- |
| `item`, `recipe`, `machine` | pojęcia gry i ich odczyt przez API |
| `gamedata` | wczytanie, scalanie i kontrola zestawów danych |
| `production` | plan użytkownika, dobór maszyn i modułów, osiągi maszyny |
| `calculation` | łańcuch produkcji, programowanie liniowe, cykle, wynik |
| `power`, `planet` | źródła prądu z porą dnia i układem reaktorów oraz planety |
| `logistics` | przepustowość taśm, podajników i rurociągów |
| `factory` | narysowany układ: generowanie i analiza rzeczywistego przepływu |
| `construction` | układanie narysowanej fabryki na siatce gry: bloki maszyn, taśmy, rury, słupy |
| `simulation` | gotowy blueprint działający według zasad gry, bez gry: taśmy, podajniki, maszyny, rury, prąd, pociągi |
| `defence` | mury, miny i wieżyczki dookoła fabryki |
| `blueprint` | blueprinty z gry: odczyt i zapis tekstu, dopasowanie do danych gry, zamiana na fragment układu |
| `world` | fabryka z zapisu gry: odczyt przez Factorio, ocena, przyczyny problemów, zamiana na plan, blueprint bazy i miejsce na rozbudowę |
| `trial` | próba blueprintu w prawdziwej grze i naprawa fabryki po próbie |
| `project` | zapisane projekty; `persistence` to JPA, `api` to kontroler i DTO |
| `common`, `configuration` | obsługa błędów, narzędzia wspólne, konfiguracja Springa |

- Silnik (`production`, `calculation`, `power`, `planet`, `logistics`, `factory`, `construction`, `blueprint`) to zwykłe klasy Javy. Test `EngineIndependenceTest`
  pilnuje, żeby nie zależał od Springa ani JPA.
- Kontrolery tylko przekazują żądanie dalej. Encja `ProjectEntity` nie wychodzi poza `project.persistence`.
- Błędy mają jeden format, `application/problem+json`, z listą `violations` (ścieżka i komunikat). Obsługuje je
  wyłącznie `ApiExceptionHandler`.
- Długie prace (odczyt świata, próba, naprawa) czekają w `BackgroundQueue`, każda w swojej, po jednej naraz. Kolejka ma
  limit, a pełna odpowiada kodem 503 zamiast przyjmować bez końca. Usunięcie świata lub próby przerywa też pracę w toku.
- Uruchomiona gra dostaje z otoczenia tylko zmienne potrzebne do startu, więc nie zna na przykład hasła do bazy. Z jej
  wydruku zostaje ograniczona ilość tekstu.
- Największe klasy układania i symulacji są podzielone według tego, co wiedzą: `BlockRouter` ustala kolejność prac, a taśmy,
  rury i szwy prowadzą `BeltRouter`, `PipeRouter` i `SeamTransfer`. `GameSimulation` składa świat z części pakietu
  `simulation`, z których każda zna jedną rzecz z gry.

## Frontend

| Folder | Zawartość |
| --- | --- |
| `types`, `services` | kształt danych API i klient HTTP |
| `hooks` | zapytania TanStack Query: dane gry, obliczenia, analiza układu, projekty |
| `stores` | Zustand: otwarty projekt z historią cofania oraz powiadomienia |
| `utils` | czyste funkcje: formatowanie, indeks danych, edycja układu, auto-layout |
| `components` | elementy wspólne: przyciski, pola, okna, tabele, ikony |
| `features` | funkcje: przedmioty, receptury, wyposażenie, obliczenia, planer, planety, zasilanie, projekty, ustawienia, własna baza |
| `pages` | osiem zakładek |

Dane z serwera są w TanStack Query, a to, co edytuje użytkownik, w Zustand. Nowo otwarta strona
jest zawsze pusta: otwarty projekt siedzi w `sessionStorage`, więc przetrwa odświeżenie karty, ale nie jej zamknięcie.
Kopia niezapisanej pracy zostaje w `localStorage` jako szkic, do którego można wrócić z pustego ekranu albo z okna
„Projekty”. Pamiętane jest 10 najnowszych szkiców.

Duże okna trzymają stan w jednym miejscu, a resztę oddają: `ExportDialog` ma ustawienia, podsumowanie i teksty w osobnych
plikach, `BlueprintDrawing` maluje przez `blueprintPainter`, a `FactoryPlanner` zostawia rysowanie fabryki `useGeneration`
i działania na zaznaczeniu `useSelectionActions`. Pole `workspace` w stanie projektu zmienia się z każdym otwartym projektem.
Odpowiedź, która wraca po otwarciu innego, jest dzięki niemu odrzucana.

## Decyzje

| Decyzja | Powód |
| --- | --- |
| Osobny pakiet `gamedata` | Dane gry to osobna odpowiedzialność, a pakiety `item`, `recipe` i `machine` zostają małe. |
| Świat z gry odczytuje samo Factorio, nie własny parser | Format zapisu jest nieudokumentowany i zmienia się co wersję. Gra zna też to, czego w pliku nie ma: czy maszyna naprawdę pracuje. |
| Ze świata zapisany jest pomiar, a nie ocena | Poprawka reguł działa od razu na wcześniej wgranych światach. |
| Blueprint bazy pisze gra, a program go tylko przesuwa, łączy i tnie | Zostaje w nim wszystko, czego program nie zna: filtry, obwody, budynki z modów. |
| Dane gry w plikach, nie w bazie | Są wersjonowane razem z kodem i tylko do odczytu. Mod to jeden dodatkowy plik. |
| Plan i układ jako JSONB w tabeli projektu | Projekt zawsze czyta się i zapisuje w całości, więc rozbicie na tabele nic by nie dało. |
| Własny solver (sympleks dualny) | Zadania są małe, a dzięki dostępowi do tablicy sympleksu program potrafi wskazać sprzeczny cykl. |
| Wydobycie, pompowanie i spalanie to też receptury | Silnik nie ma wyjątków dla surowców. |
| Prąd i ciepło to przedmioty (1 sztuka = 1 MJ) | Elektrownia jest zwykłą częścią łańcucha i schematu, bez osobnego kalkulatora. |
| Otwarta fabryka w `plan` i `layout`, pozostałe planety w `otherFactories` | Kalkulator, zasoby i maszyny pokazują jedną fabrykę naraz, a starsze projekty działają bez przeróbek. |
| Program nie podpowiada produktów ani ilości | O zawartości fabryki decyduje użytkownik. Pola ilości i wybór pakietów są puste, a przycisk czeka na ich wypełnienie. |
| `version` przy zapisie projektu | Dwie karty przeglądarki nie nadpiszą sobie zmian po cichu (odpowiedź 409). |
| Adres w hashu zamiast biblioteki routera | Płaskie zakładki nie potrzebują routera. |
| Main bus jako osobny typ elementu `BUS` | Wszyscy odbiorcy dzielą jedną przepustowość, czego nie odda zbiór połączeń. |
| Blueprint zamieniany na maszyny i receptury, bez śledzenia taśm | Planer liczy przepływy, a nie położenie na siatce. |
| Fabryka do gry w rzędach o stałym schemacie, bez szukania najciaśniejszego układu | Poprawność wynika z zasad ułożenia, a wynik jest zawsze ten sam. Kosztem jest miejsce. |
| Dagre | Automatyczne ułożenie dużego grafu warstwami to osobny, trudny problem. |
| Titillium Web w paczce | Czytelny krój bez łączenia się z zewnętrznym serwerem fontów. |
| Interfejs po polsku, nazwy przedmiotów po angielsku | Nazwy są takie jak w danych gry i na wiki. |
| Brak kont i logowania | To narzędzie uruchamiane u siebie. Compose wystawia je domyślnie tylko na `127.0.0.1`. |
