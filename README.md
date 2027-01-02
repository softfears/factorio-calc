# Factorio Factory Planner

Aplikacja do projektowania fabryk w Factorio. Wybierasz produkt i wydajność, a program liczy cały łańcuch do surowców:
maszyny, energię, taśmociągi, rurociągi i podajniki. Gotowy łańcuch narysujesz na schemacie i sprawdzisz, czy
infrastruktura naprawdę go uniesie.

![Planer fabryki](docs/obrazy/planer.png)

## Uruchomienie w Dockerze

```bash
  docker compose up --build
```

Aplikacja działa pod adresem <http://localhost:3000>, a opis API pod <http://localhost:3000/swagger-ui.html>.
Porty i hasło bazy zmienisz w pliku `.env` (wzór: `.env.example`).

## Uruchomienie lokalne

Potrzebne są Java 21, Maven 3.9, Node.js 22.18 lub nowszy oraz PostgreSQL 16.

```bash
  docker compose up -d database          # albo własny PostgreSQL z bazą factory_planner

cd backend && mvn spring-boot:run      # http://localhost:8080
cd frontend && npm ci && npm run dev   # http://localhost:5173
```

W IntelliJ otwórz główny folder repozytorium, zaimportuj `backend/pom.xml` jako projekt Mavena i uruchom klasę
`FactoryPlannerApplication`. Skrypt `dev` uruchomisz z `frontend/package.json`.

| Zmienna backendu | Domyślnie | Znaczenie |
| --- | --- | --- |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | `localhost`, `5432`, `factory_planner` | baza danych |
| `DB_USER`, `DB_PASSWORD` | `planner`, `planner` | konto w bazie |
| `SERVER_ADDRESS` | `127.0.0.1` | adres API; Docker Compose ustawia `0.0.0.0` wewnątrz sieci kontenerów |
| `SERVER_PORT` | `8080` | port API |
| `DATASETS_DIR` | brak | folder z modami i własnymi zestawami danych |
| `FACTORIO_DIRECTORY` | `~/.factory-planner/factorio` | folder na serwery gry pobrane do odczytu światów |
| `FACTORIO_EXECUTABLE` | brak | własna gra zamiast pobranej, np. `C:\Program Files (x86)\Steam\steamapps\common\Factorio\bin\x64\factorio.exe` |
| `CORS_ALLOWED_ORIGINS` | brak | adresy frontendu, gdy nie działa przez proxy |

Frontend w trybie deweloperskim przekazuje `/api` pod adres z `BACKEND_URL` (domyślnie `http://localhost:8080`).

## Zakładki

Po otwarciu strona jest pusta: produkty, ilości i pakiety wybiera użytkownik. Zapisane projekty i niezapisana praca
z poprzedniego razu czekają pod przyciskiem „Projekty”.

1. **Dashboard**: fabryka czytana od lewej do prawej (jakie surowce dostarczyć, jakie maszyny postawić, co odebrać), problemy z podpowiedzią, jak je usunąć, i stan narysowanego schematu. Każdy wiersz prowadzi do szczegółów w odpowiedniej zakładce.
2. **Kalkulator produkcji**: cele, etapy produkcji, wybór receptur, maszyn, modułów i beaconów dla każdego etapu.
   W szczegółach etapu możesz porównać liczbę maszyn i pobór energii po zmianie beaconów.
   Przy dodatniej szansie poprawy jakości zobaczysz prognozę produktów na minutę dla wybranej jakości składników.
   Bilans materiałów nadal sumuje poziomy jakości. Lista planet pokazuje dostępność receptury, maszyny i typowe dostawy.
   W Space Age otwórz panel po lewej, aby przeliczyć rakiety na części lub sprawdzić odzysk z recyklingu.
   Cel rakietowy obejmuje produkcję części bez czasu załadunku i startu. Po wyborze produktu odzysku program
   przelicza zapotrzebowanie całej fabryki przed dodaniem celu. W Space Age generator podłącza recyklery i sortuje ich wyjścia.
   Jeśli nie ma trasy, blok pozostaje na osobnej stronie książki.
   Pod tabelą pojawia się propozycja szybszej logistyki, jeśli przeliczenie zmniejsza liczbę dodatkowych taśm
   lub etapów z nadmiarem podajników. Zmiana dotyczy kalkulatora i nowych fabryk.
3. **Planer fabryki**: osobna fabryka na każdej planecie (Nauvis, Vulcanus, Fulgora, Gleba, Aquilo i Roztrzaskana
   Planeta) z edytowalnym schematem. Można go wygenerować jako main bus albo zwartą fabrykę, z elektrownią
   wybranego rodzaju (para, słońce, reaktory nuklearne, pioruny, fuzja i inne), wkleić lub upuścić blueprint skopiowany z Factorio albo budować od zera: dwuklik otwiera katalog, a liczby na kafelkach można
   wpisywać i blokować. Przycisk „Dodaj” za każdym razem pyta, które pakiety nauki ma robić nowa fabryka i czy przepalanie rudy ma być jej częścią, czy osobnym blueprintem, i stawia ją pod
   poprzednimi. Nowa fabryka ma od razu dobrane ilości maszyn, taśm, surowców i prądu, a po ręcznych zmianach „Dopasuj ilości” dobiera je na nowo. „Uzupełnij składniki” dobudowuje
   produkcję aż do surowców. Przy pakietach nauki można od razu dodać laboratoria: pakiety jadą do nich po dwa rodzaje na taśmie, a blok ma jeden z sześciu schematów, także z beaconami. Są też grupy, kopiowanie między projektami i kosztorys z postępem budowy. Program liczy
   rzeczywisty przepływ przez narysowane maszyny i linie. Rodzaj taśm wybiera się przy dodawaniu fabryki i zmienia
   jednym kliknięciem w gotowej. „Przenieś do gry” układa gotową fabrykę na siatce Factorio
   jako zwartą fabrykę, main bus albo city blocks z pociągami i
   daje blueprint z maszynami, taśmami, podajnikami, rurami, wybranymi słupami i podłożem (cegły albo beton), po którym chodzi się szybciej.
   Na życzenie dokłada roboporty, z których roboty naprawiają i odbudowują całą fabrykę, a także
   skrzynie z jej produktami i warsztat, który robi z nich części zapasowe.
   Dookoła może postawić obronę: mur z bramami, miny i wybrane wieżyczki z amunicją, paliwem i prądem.
   Gniazda na moduły może wypełnić sama: najlepiej dla każdej maszyny, pod mniej maszyn, mniej prądu albo mniej surowców.
4. **Moja baza**: wgraj zapis gry, a program otworzy jego kopię w prawdziwym Factorio, przez 10 minut gry popatrzy na
   każdą maszynę i oceni fabrykę. Pokaże przyczyny przestojów od najważniejszej, co i ile dobudować, mapę ze stanem maszyn
   i przeniesie fabrykę albo jej rozbudowę do planera. Da też blueprint całej bazy i dobuduje do niej kolejne pakiety nauki
   albo większą produkcję: policzy, czego brakuje, znajdzie wolne miejsce obok i ustawi tam blueprint co do pola.
5. **Zasoby**: produkcja, zużycie i bilans każdego przedmiotu, z listą źródeł i odbiorców.
6. **Maszyny**: liczba, obciążenie i energia oraz domyślne moduły i beacony dla typu maszyny.
7. **Poradnik**: kompendium gracza z wyszukiwarką. Start, układy fabryk, taśmy, rozdzielacze, balansery, ropa, prąd, nauka,
   moduły, roboty, obrona i planety. Rysunki kopiuje się prosto do gry. Zasady: `docs/poradnik.md`.
8. **Ustawienia**: wersja gry, jednostki, domyślne maszyny, paliwo, logistyka, badania i receptury.

Projekty zapisują się w bazie razem ze schematem i ustawieniami. Można je duplikować, usuwać, eksportować do JSON i
importować.

## Dane gry

| Zestaw | Wersja | Źródło |
| --- | --- | --- |
| Factorio 2.1: Space Age (domyślny) | 2.1.28 | [wube/factorio-data](https://github.com/wube/factorio-data/tree/2.1.28) |
| Factorio 2.1 | 2.1.28 | [wube/factorio-data](https://github.com/wube/factorio-data/tree/2.1.28) |
| Factorio 1.1 | 1.1.110 | [wube/factorio-data](https://github.com/wube/factorio-data/tree/1.1.110) |

Liczby pochodzą z wykonania skryptów Lua samej gry, a nie z ręcznego przepisywania. Zestaw 1.1 zawiera między innymi
Rocket Control Unit, którego w wersjach 2.x już nie ma. Szczegóły i sposób dodawania modów opisuje
[docs/dane-gry.md](docs/dane-gry.md).

## Testy

```bash
  cd backend
mvn test                                  # testy jednostkowe
  DB_NAME=planner_test mvn verify           # także integracyjne, na osobnej bazie PostgreSQL

cd frontend
npm run typecheck && npm run lint && npm test
```

## Dokumentacja

- [Architektura i decyzje](docs/architektura.md)
- [Jak liczy silnik i czego nie uwzględnia](docs/silnik.md)
- [Main bus i blueprinty](docs/budowa-fabryk.md)
- [Wytyczne planowania fabryk](docs/wytyczne-fabryk.md)
- [Planety i zasilanie](docs/planety-i-zasilanie.md)
- [Ocena świata z gry](docs/ocena-swiata.md)
- [Próba blueprintu przed wklejeniem](docs/proba-blueprintu.md)
- [Projektowanie elektrowni](docs/elektrownia.md)
- [Rozbudowa własnej bazy](docs/rozbudowa-bazy.md)
- [Poradnik: rozdziały, rysunki i pomiary](docs/poradnik.md)
- [Dane gry i mody](docs/dane-gry.md)
- API: Swagger UI pod `/swagger-ui.html`, dokument OpenAPI pod `/v3/api-docs`

Projekt nie jest powiązany z Wube Software. Prawa do gry i ikon opisuje plik [NOTICE.md](NOTICE.md).
