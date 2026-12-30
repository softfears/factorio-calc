import { Flag } from 'lucide-react';
import { isModern, isSpaceAge, isVanilla, type Chapter } from '../guideTypes';
import { PRODUCTION_LAYOUTS } from '../layouts/productionLayouts';

export const start: Chapter = {
  id: 'start',
  title: 'Jak zacząć',
  icon: Flag,
  summary: 'Od lądowania do pierwszej fabryki, która działa sama. Idź po kolei, bo każdy krok przygotowuje następny.',
  parts: [
    {
      id: 'mapa',
      title: 'Zanim klikniesz „Graj”',
      blocks: [
        {
          kind: 'list',
          items: [
            'Na pierwszą grę wybierz zwykły świat albo ustawienie „Rich resources”. Bogatsze złoża dają czas na naukę.',
            'Obok miejsca startu potrzebujesz czterech złóż: żelaza, miedzi, węgla i kamienia. Do tego wody, bo bez niej nie ruszą silniki parowe. Jeśli czegoś brakuje, wygeneruj mapę od nowa.',
            'Wrogów możesz osłabić albo wyłączyć w ustawieniach mapy. Potem zrobisz to już tylko poleceniem w konsoli.',
          ],
        },
      ],
      sources: ['quickStart'],
    },
    {
      id: 'pierwsza-godzina',
      title: 'Pierwsza godzina krok po kroku',
      blocks: [
        {
          kind: 'steps',
          steps: [
            {
              term: 'Postaw wiertnicę przy piecu',
              text: 'Burner mining drill na żelazie ustaw tak, żeby strzałka wskazywała piec. Do obu wrzuć węgiel lub drewno. Tak samo zrób z miedzią. Żelaza trzeba na początku mniej więcej dwa razy więcej niż miedzi.',
            },
            {
              term: 'Zrób węgiel, który sam się kopie',
              text: 'Dwie wiertnice na węglu ustawione naprzeciw siebie dokładają sobie nawzajem paliwo. Zabieraj z nich nadmiar. Trzecia niech kopie kamień do skrzyni, bo piece będą go potrzebować.',
            },
            {
              term: 'Postaw pierwszy prąd',
              text: 'Offshore pump przy wodzie, za nią 1 boiler i 2 silniki parowe. To 1,8 MW, czyli tyle, ile bierze 20 elektrycznych wiertnic. Do boilera doprowadź węgiel taśmą, żeby prąd nie zgasł, gdy odejdziesz.',
            },
            {
              term: 'Zbuduj laboratorium i zbadaj Automation',
              text: 'Pierwsze 10 czerwonych pakietów zrób ręcznie. Automation daje maszynę montażową, a z nią koniec ręcznego składania.',
            },
            {
              term: 'Przejdź na elektryczne wiertnice i taśmy',
              text: 'Elektryczna wiertnica kopie dwa razy szybciej niż ta na węgiel i nie trzeba jej dokładać paliwa. Ustaw wiertnice po obu stronach taśmy, wtedy ruda zapełni oba pasy.',
            },
            {
              term: 'Zbuduj linię pieców',
              text: 'Osobną na żelazo i osobną na miedź. Zacznij od kilku pieców, ale zostaw miejsce na pełną linię z rysunku niżej.',
            },
            {
              term: 'Zautomatyzuj czerwoną naukę',
              text: 'Jedna maszyna robi koła zębate, reszta składa pakiety, a podajniki wkładają je do laboratoriów. Od tej chwili badania idą same.',
            },
            {
              term: 'Postaw kilka wieżyczek',
              text: 'Gun turret z amunicją od strony gniazd wystarcza na długo. Zrób to, zanim chmura zanieczyszczeń dojdzie do gniazd. Zobaczysz ją na mapie.',
            },
          ],
        },
      ],
      sources: ['quickStart'],
    },
    {
      id: 'badania-startowe',
      title: 'Pierwsze badania w wersji 2',
      isFor: isModern,
      blocks: [
        {
          kind: 'text',
          text: 'Od wersji 2.0 pierwsze technologie odblokowują się od samego działania, bez laboratorium. Zrób 50 żelaznych płyt, a dostaniesz silniki parowe. 10 miedzianych płyt odblokuje układy i laboratorium. Gdy zrobisz laboratorium, pojawi się czerwony pakiet.',
        },
      ],
    },
    {
      id: 'linia-piecow',
      title: 'Piece na pełną taśmę',
      blocks: [
        {
          kind: 'layout',
          layout: PRODUCTION_LAYOUTS.furnaceLine,
          text: '48 kamiennych pieców zamienia rudę na pełną żółtą taśmę płyt, 15 na sekundę. Na obu zewnętrznych taśmach jeden pas wozi rudę, a drugi węgiel. Płyty zjeżdżają środkiem.',
          notes: [
            'Możesz postawić tylko lewy kawałek i dokładać kolejne piece w prawo.',
            'Stal robi się w takich samych piecach, tylko zamiast rudy jadą żelazne płyty. Na jedną płytę stali idzie 5 żelaznych.',
          ],
        },
      ],
    },
    {
      id: 'czerwona-nauka',
      title: 'Czerwona nauka',
      blocks: [
        {
          kind: 'layout',
          layout: PRODUCTION_LAYOUTS.redScience,
          text: 'Cały blok robi 60 czerwonych pakietów na minutę. Z lewej wchodzą żelazo i miedź. Pierwsza maszyna robi koła zębate, a dziesięć następnych składa z nich pakiety.',
          notes: ['Na środku są dwie taśmy: górna wozi miedź i koła, dolna zabiera gotowe pakiety. Obie linie maszyn biorą z tych samych taśm.'],
        },
      ],
    },
    {
      id: 'kolejnosc-badan',
      title: 'Co badać najpierw',
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Logistics', text: 'Rozdzielacze i podziemne taśmy. Bez nich taśmy nie mogą się skrzyżować.' },
            { term: 'Electric mining drill, Fast inserter', text: 'W wersji 2 to osobne badania. Warto zrobić je od razu.' },
            { term: 'Gun turret, Stone wall', text: 'Najtańsza obrona. Koniecznie przed pierwszym atakiem.' },
            { term: 'Logistic science pack', text: 'Zielona nauka, czyli taśmy i podajniki złożone w pakiet. Otwiera większość gry.' },
            { term: 'Steel processing', text: 'Stal jest potrzebna do wielu następnych rzeczy, a jej produkcja jest wolna. Zacznij wcześnie.' },
            { term: 'Automation 2', text: 'Maszyna montażowa 2 pracuje półtora raza szybciej i przyjmuje płyny.' },
            { term: 'Oil processing', text: 'Droga do plastiku, siarki i niebieskiej nauki.' },
            { term: 'Railway', text: 'Gdy złoża przy bazie się kończą, dalekie najłatwiej podłączyć pociągiem.' },
            { term: 'Construction robotics', text: 'Roboty same stawiają wklejone blueprinty. Po tym badaniu budowanie przyspiesza najbardziej.' },
          ],
        },
      ],
    },
    {
      id: 'etapy-vanilla',
      title: 'Etapy gry',
      isFor: isVanilla,
      blocks: [
        {
          kind: 'table',
          head: ['Etap', 'Co zbudować', 'Kiedy iść dalej'],
          rows: [
            ['Czerwona nauka', 'Prąd z węgla, piece, pierwsze laboratoria', 'Pakiety powstają bez Twojej pomocy'],
            ['Zielona nauka', 'Stal, main bus, magazyn części do budowy', 'Masz pełną taśmę żelaza i pełną miedzi'],
            ['Ropa i niebieska nauka', 'Rafinerie, plastik, siarka, układy zaawansowane', 'Plastik i układy nie stają'],
            ['Roboty', 'Roboporty, skrzynie z częściami, blueprinty', 'Roboty same stawiają i naprawiają'],
            ['Fioletowa i żółta nauka', 'Piece elektryczne, tory, moduły, procesory', 'Wszystkie pakiety idą w równym tempie'],
            ['Rakieta', 'Silos i 100 części rakiety', 'Wystrzelona rakieta kończy grę'],
          ],
        },
      ],
    },
    {
      id: 'etapy-kosmos',
      title: 'Etapy gry w Space Age',
      isFor: isSpaceAge,
      blocks: [
        {
          kind: 'table',
          head: ['Etap', 'Co zbudować', 'Kiedy iść dalej'],
          rows: [
            ['Czerwona nauka', 'Prąd z węgla, piece, pierwsze laboratoria', 'Pakiety powstają bez Twojej pomocy'],
            ['Zielona nauka', 'Stal, main bus, magazyn części do budowy', 'Masz pełną taśmę żelaza i pełną miedzi'],
            ['Ropa i niebieska nauka', 'Rafinerie, plastik, siarka, układy zaawansowane', 'Plastik i układy nie stają'],
            ['Roboty', 'Roboporty, skrzynie z częściami, blueprinty', 'Roboty same stawiają i naprawiają'],
            ['Rakieta', 'Silos i 50 części na każdy lot', 'Wystarczą czerwony, zielony i niebieski pakiet'],
            ['Platforma i pierwsze planety', 'Vulcanus, Fulgora i Gleba, w dowolnej kolejności', 'Z każdej wozisz jej pakiet nauki'],
            ['Aquilo i dalej', 'Ogrzewanie, fuzja, ostatnie pakiety', 'Lecisz na skraj układu'],
          ],
        },
        { kind: 'link', route: 'guide', id: 'planety', text: 'Co czeka na planetach' },
      ],
    },
    {
      id: 'skroty',
      title: 'Klawisze, które oszczędzają godziny',
      blocks: [
        {
          kind: 'table',
          head: ['Klawisz', 'Co robi'],
          rows: [
            ['Alt', 'Pokazuje, co robi każda maszyna i co jedzie rurami. Zostaw włączone na stałe.'],
            ['Q nad budynkiem', 'Bierze do ręki taki sam.'],
            ['R, Shift + R', 'Obraca w prawo i w lewo.'],
            ['Shift + prawy, potem Shift + lewy', 'Kopiuje recepturę i ustawienia z jednego budynku na drugi.'],
            ['Ctrl + lewy na budynku', 'Przerzuca cały stos do środka albo zabiera gotowe rzeczy.'],
            ['Ctrl + C, Ctrl + V', 'Kopiuje i wkleja kawałek fabryki. Działa przed robotami, ale budynki z duchów stawiasz wtedy sam.'],
            ['Ctrl + Z', 'Cofa budowę.'],
            ['P', 'Statystyki produkcji. Najszybszy sposób, żeby zobaczyć, czego brakuje.'],
            ['F', 'Zbiera rzeczy z ziemi i z taśm.'],
          ],
        },
      ],
      sources: ['keys'],
    },
    {
      id: 'bledy',
      title: 'Błędy, które popełnia prawie każdy',
      blocks: [
        {
          kind: 'list',
          items: [
            'Budowanie wszystkiego obok siebie. Zostawiaj dużo miejsca, bo każda linia będzie potem dwa razy dłuższa.',
            'Składanie taśm, podajników i maszyn w ręku. Postaw kilka maszyn, które robią je do skrzyń. W skrzyni ogranicz liczbę pól czerwonym krzyżykiem.',
            'Za mało prądu. Gdy silniki pracują na pełnej mocy, zwalnia wszystko naraz, także wiertnice węgla dla kotłów. Dokładaj prąd z zapasem.',
            'Rozbudowa końca zamiast początku. Jeśli brakuje układów, najpierw sprawdź, czy starcza płyt i rudy.',
            'Czekanie z obroną. Gniazda atakują dopiero wtedy, gdy dotrze do nich zanieczyszczenie, ale potem atakują regularnie.',
          ],
        },
        { kind: 'link', route: 'planner', id: 'schemat', text: 'Narysuj fabrykę dla swoich celów' },
      ],
    },
  ],
};
