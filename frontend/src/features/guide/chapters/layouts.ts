import { Boxes, LayoutGrid, Rows4, TrainFront } from 'lucide-react';
import { FACTORY_NOTES, START_TIPS } from '../../planner/startUp';
import type { Chapter } from '../guideTypes';
import { BELT_LAYOUTS } from '../layouts/beltLayouts';
import { PRODUCTION_LAYOUTS } from '../layouts/productionLayouts';

export const styles: Chapter = {
  id: 'uklady',
  title: 'Który układ fabryki wybrać',
  icon: LayoutGrid,
  summary: 'Nie ma jednego najlepszego układu. Dla większości graczy najlepiej działa main bus aż do rakiety, a potem bloki połączone pociągami.',
  parts: [
    {
      id: 'porownanie',
      title: 'Porównanie',
      blocks: [
        {
          kind: 'table',
          head: ['Układ', 'Kiedy', 'Zalety', 'Wady'],
          rows: [
            ['Spaghetti', 'Pierwsze godziny, do zielonej nauki', 'Stoi od razu i nie wymaga planu.', 'Szybko się plącze i nie widać, gdzie brakuje towaru.'],
            ['Main bus', 'Od zielonej nauki do rakiety', 'Wszystkie wspólne przedmioty płyną obok siebie, a nowy blok dostawiasz z boku.', 'Zajmuje dużo miejsca i taśm. Przy bardzo dużej produkcji robi się za szeroki.'],
            ['Zwarta fabryka', 'Gdy wiesz, co i ile chcesz robić', 'Zajmuje kilka razy mniej miejsca, a całą powielisz jednym blueprintem.', 'Trudno coś w niej zmienić albo dostawić.'],
            ['Bloki modułowe', 'Od niebieskiej nauki', 'Sprawdzony blok, na przykład układów, powielasz blueprintem.', 'Trzeba z góry ustalić wejścia, wyjścia i rozmiar bloku.'],
            ['City blocks z pociągami', 'Po rakiecie, duża skala', 'Rośnie przez dokładanie kolejnych pól siatki torów.', 'Wymaga dworców, sygnałów i jednej długości pociągu w całej sieci.'],
          ],
        },
      ],
      sources: ['patterns', 'blocks', 'bus'],
    },
    {
      id: 'zasady',
      title: 'Zasady na każdą fabrykę',
      blocks: [
        {
          kind: 'list',
          items: [
            'Policz wąskie gardło, zanim coś dobudujesz. Pełna taśma nie poda więcej, choćby stało przy niej dwa razy więcej maszyn.',
            'Zanim powielisz blok, uruchom jeden i sprawdź, czy pracuje bez przestojów. Błąd w blueprincie powieli się razem z nim.',
            'Zmień styl fabryki dopiero wtedy, gdy ten sam kłopot wraca w kilku miejscach. Jedno wąskie gardło to nie powód do przebudowy.',
            'Przechodź na bloki stopniowo. Stara fabryka niech pracuje, dopóki nowa nie działa stabilnie.',
          ],
        },
        { kind: 'link', route: 'calculator', text: 'Policz maszyny w kalkulatorze' },
      ],
      sources: ['patterns'],
    },
    {
      id: 'rozruch',
      title: 'Ile trwa rozruch',
      blocks: [
        {
          kind: 'text',
          text: 'Świeżo wklejona fabryka nie pracuje od razu na 100%. Najpierw muszą się zapełnić taśmy i zapasy w maszynach. Czasy pochodzą z prób w Factorio 2.1.28, w których wszystkie wejścia od początku dostawały pełną ilość surowców. Fabryki z dwoma pakietami rozpędzały się w około 40 minut.',
        },
        { kind: 'terms', terms: Object.values(FACTORY_NOTES).map(({ name, start, reason }) => ({ term: name, text: `${start} ${reason}` })) },
        { kind: 'list', items: [...START_TIPS] },
      ],
    },
  ],
};

export const mainBus: Chapter = {
  id: 'main-bus',
  title: 'Main bus',
  icon: Rows4,
  summary: 'Długie, równoległe taśmy ze wspólnymi materiałami. Bloki stoją obok i biorą z nich to, czego potrzebują.',
  parts: [
    {
      id: 'krok-po-kroku',
      title: 'Budowa krok po kroku',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Zacznij od pieców', text: 'Main bus zaczyna się płytami żelaza i miedzi. Ruda i węgiel idą prosto do pieców, a nie na main bus.' },
            {
              term: 'Układaj taśmy po cztery, z przerwą na dwa pola',
              text: 'Zwykła podziemna taśma przechodzi pod czterema innymi, więc z grupy czterech da się wszystko wyprowadzić na bok. W jednej grupie prowadź najwyżej dwa przedmioty.',
            },
            {
              term: 'Dobierz liczbę linii',
              text: 'Gracze najczęściej zaczynają od 4 linii żelaza i 4 miedzi, a potem dokładają 1–2 linie stali i zielone układy. Dokładną liczbę dla swoich celów policzysz w planerze.',
            },
            {
              term: 'Prowadź tylko to, czego potrzebuje kilka bloków',
              text: 'Dobrze sprawdzają się koła zębate, układy, stal, plastik, siarka, baterie, cegły i kamień. Z cieczy woda, kwas siarkowy i smar.',
            },
            { term: 'Kabel miedziany rób na miejscu', text: 'Z jednej płyty powstają dwa kable, więc kabel zająłby na main busie dwa razy więcej taśm niż miedź.' },
            {
              term: 'Zostaw miejsce',
              text: 'Między blokami trzymaj od 3 do 10 wolnych pól. Na początku buduj po jednej stronie main busa, żeby druga została na dodatkowe linie.',
            },
          ],
        },
        { kind: 'link', route: 'planner', id: 'schemat', text: 'Narysuj main bus dla swojej fabryki' },
      ],
      sources: ['bus', 'lanes'],
    },
    {
      id: 'odejscie',
      title: 'Jak zabrać materiał z main busa',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.busBranch,
          text: 'Pierwszy rozdzielacz oddaje całą skrajną taśmę żelaza na bok, a podziemna taśma przechodzi pod miedzią. Trzy następne dosuwają żelazo z lewej, więc przy kolejnym odejściu skrajna taśma znowu jest pełna.',
          notes: [
            'Wszystkie rozdzielacze mają ustawiony priorytet wyjścia w stronę odejścia. Zrobisz to, klikając rozdzielacz.',
            'Jedno odejście bierze najwyżej jedną taśmę. Gdy blok potrzebuje więcej, zrób dwa.',
            'Balanser po każdym odejściu nie jest potrzebny. Dzieli po równo, a blok chce pełnej taśmy.',
          ],
        },
      ],
      sources: ['bus'],
    },
    {
      id: 'kolejnosc',
      title: 'Co postawić przy main busie i w jakiej kolejności',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Koła zębate i zielone układy', text: 'Na samym początku. Gotowe wracają na main bus, bo używa ich prawie wszystko.' },
            { term: 'Czerwona i zielona nauka', text: 'Wystarczą im żelazo, miedź, koła i układy.' },
            { term: 'Magazyn części', text: 'Maszyny, które robią taśmy, podajniki, słupy i kolejne maszyny do skrzyń.' },
            { term: 'Plastik i układy zaawansowane', text: 'Rafinerie stoją z boku, a na main bus trafia dopiero plastik.' },
            { term: 'Niebieska nauka, potem fioletowa i żółta', text: 'Na końcu, bo potrzebują tego, co powstaje po drodze.' },
          ],
        },
        {
          kind: 'text',
          text: 'Blok na początku main busa zabiera pierwszy. Jeśli ostatniemu czegoś brakuje, nie pomoże zmiana kolejności, tylko więcej materiału na wejściu.',
        },
      ],
    },
    {
      id: 'dosypanie',
      title: 'Dosypywanie materiału w połowie',
      blocks: [
        {
          kind: 'text',
          text: 'Gdy taśmy pustoszeją, nie musisz poszerzać całego main busa. Doprowadź nową linię płyt w połowie długości i wpuść ją rozdzielaczem na najbardziej pustą taśmę. Potem wyrównaj grupę balanserem.',
        },
        { kind: 'link', route: 'guide', id: 'balansery', text: 'Balansery do skopiowania' },
      ],
    },
  ],
};

export const compact: Chapter = {
  id: 'zwarta-fabryka',
  title: 'Zwarta fabryka',
  icon: Boxes,
  summary: 'Ta sama produkcja na kilka razy mniejszym polu. Kilka chwytów wystarczy, żeby ułożyć ją ręcznie.',
  parts: [
    {
      id: 'zasady',
      title: 'Sześć chwytów',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Najpierw liczby', text: 'Policz maszyny i przepływy, a dopiero potem rysuj. Zwartej fabryki prawie nie da się poprawić po fakcie.' },
            { term: 'Dwie linie, wspólne taśmy w środku', text: 'Podajniki obu linii biorą z tych samych taśm. Odpada druga para taśm, a produkt trafia na oba pasy.' },
            { term: 'Dwa składniki na jednej taśmie', text: 'Każdy na swoim pasie. Wystarczy wprowadzić je na taśmę z dwóch stron.' },
            { term: 'Długi podajnik do drugiej taśmy', text: 'Long-handed inserter sięga nad pierwszą taśmą. Więcej niż dwie taśmy po jednej stronie maszyny nie mają sensu.' },
            { term: 'Z maszyny do maszyny', text: 'Gdy przedmiot ma jednego odbiorcę, postaw maszyny naprzeciw siebie i połącz je podajnikiem. Taśma znika.' },
            { term: 'Słup między podajnikami', text: 'Maszyna ma 3 pola szerokości, a podajniki zajmują dwa. W trzecim mieści się słup.' },
          ],
        },
      ],
      sources: ['compact', 'small'],
    },
    {
      id: 'uklady-zielone',
      title: 'Podawanie z maszyny do maszyny',
      blocks: [
        {
          kind: 'layout',
          layout: PRODUCTION_LAYOUTS.circuits,
          text: 'Trzy maszyny kabli karmią dwie maszyny zielonych układów bez ani jednej taśmy pomiędzy. Blok robi 2 układy na sekundę, czyli 120 na minutę.',
          notes: [
            'Proporcja 3 : 2 pasuje przy każdym poziomie maszyn, jeśli wszystkie są takie same.',
            'Podajniki muszą być szybkie (Fast inserter), bo zwykłe nie nadążą z kablami.',
          ],
        },
      ],
    },
    {
      id: 'dwie-linie',
      title: 'Dwie linie ze wspólnymi taśmami',
      blocks: [
        {
          kind: 'layout',
          layout: PRODUCTION_LAYOUTS.redScience,
          text: 'Górna i dolna linia biorą z tej samej taśmy i oddają na tę samą. Dalszą taśmę obsługują długie podajniki.',
        },
      ],
    },
    {
      id: 'odstepy',
      title: 'Ile miejsca zostawić',
      blocks: [
        {
          kind: 'list',
          items: [
            'Między blokami wystarczą 2–4 wolne kolumny i 1–3 wiersze na taśmy.',
            'Skrzyżowania prowadź pod ziemią, a rozdzielacze i zakręty stawiaj poza blokiem.',
            'Rur z różnymi cieczami nie kładź obok siebie, bo się połączą. Prowadź je pod ziemią.',
            'Bloki, które coś sobie podają, stawiaj obok siebie. Najlepsza jest fabryka zbliżona do kwadratu.',
            'Zapełniaj taśmę najwyżej w 95%. Podajniki i rozdzielacze zostawiają na niej przerwy.',
          ],
        },
        { kind: 'link', route: 'planner', text: 'Ułóż zwartą fabrykę w planerze' },
      ],
    },
  ],
};

export const trains: Chapter = {
  id: 'pociagi',
  title: 'Pociągi i city blocks',
  icon: TrainFront,
  summary: 'Pociąg wozi rudę z daleka, a w dużej bazie zastępuje taśmy między blokami. Najwięcej kłopotów robią sygnały.',
  parts: [
    {
      id: 'pierwszy-pociag',
      title: 'Pierwszy pociąg',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Połóż tor i dwa przystanki', text: 'Train stop stawia się po prawej stronie toru, patrząc w kierunku jazdy.' },
            { term: 'Ustal jedną długość pociągu', text: 'Na przykład lokomotywa i 2 wagony, albo 2 i 4. Trzymaj się jej wszędzie, bo od niej zależą stacje i skrzyżowania.' },
            { term: 'Ładuj przez skrzynie', text: 'Do wagonu mieści się po 6 podajników z każdej strony. Gdy ładują ze skrzyń, pociąg nie czeka na taśmę.' },
            { term: 'Ustaw rozkład', text: 'Na załadunku warunek „pełny ładunek”, na rozładunku „pusty”.' },
            { term: 'Dowieź paliwo', text: 'Podajnik przy lokomotywie dokłada węgiel. Bez tego pociąg kiedyś stanie w polu.' },
          ],
        },
      ],
    },
    {
      id: 'sygnaly',
      title: 'Sygnały bez tajemnic',
      blocks: [
        {
          kind: 'text',
          text: 'Sygnały dzielą tor na odcinki i pilnują, żeby na każdym był tylko jeden pociąg. Stoją po prawej stronie toru, patrząc w kierunku jazdy.',
        },
        {
          kind: 'terms',
          terms: [
            { term: 'Zwykły sygnał (Rail signal)', text: 'Przepuszcza, gdy następny odcinek jest wolny.' },
            { term: 'Sygnał łańcuchowy (Rail chain signal)', text: 'Przepuszcza dopiero wtedy, gdy pociąg ma też wolny zjazd. Dzięki temu nikt nie staje na środku skrzyżowania.' },
          ],
        },
        {
          kind: 'picture',
          picture: 'crossing',
          text: 'Na każdym wjeździe na skrzyżowanie stoi sygnał łańcuchowy, na każdym zjeździe zwykły. Za zjazdem musi się zmieścić cały pociąg, bo inaczej jego koniec zablokuje skrzyżowanie.',
        },
        {
          kind: 'list',
          items: [
            'Długą prostą podziel zwykłymi sygnałami, wtedy kilka pociągów pojedzie jeden za drugim.',
            'Buduj dwa tory, po jednym w każdą stronę. Jeden tor w obie strony ciągle się blokuje.',
            'Gdy pociągi stoją w kółko i każdy czeka na następny, zwykle brakuje sygnału łańcuchowego albo miejsca za skrzyżowaniem.',
            'Na przystankach ustaw limit pociągów. Więcej niż jest miejsca nie przyjedzie i nie zablokuje głównej linii.',
          ],
        },
      ],
      sources: ['signals'],
    },
    {
      id: 'city-blocks',
      title: 'City blocks',
      blocks: [
        {
          kind: 'text',
          text: 'Baza podzielona na równe kwadraty, a dookoła każdego biegną tory. Jeden kwadrat robi jedną rzecz i ma własne stacje. Gdy czegoś brakuje, wklejasz obok drugi taki sam.',
        },
        {
          kind: 'list',
          items: [
            'Trzymaj jeden rozmiar pola, najczęściej 96×96 lub 100×100, i jedną długość pociągu.',
            'Przystanki z tym samym przedmiotem nazwij tak samo. Pociągi same znajdą nowy blok, bez zmian w rozkładach.',
            'Dużo skrzyń na stacji to długi rozruch, bo każda musi się najpierw zapełnić.',
            'Zostaw w siatce wolne pola na prąd, roboporty i skrzyżowania.',
          ],
        },
        { kind: 'link', route: 'planner', text: 'Zbuduj city blocks w planerze' },
      ],
      sources: ['blocks', 'grid'],
    },
  ],
};
