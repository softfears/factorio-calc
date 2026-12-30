import { Bot, FlaskConical, Gauge, Shield } from 'lucide-react';
import { isModern, isOld, isSpaceAge, type Chapter } from '../guideTypes';

export const science: Chapter = {
  id: 'nauka',
  title: 'Nauka i laboratoria',
  icon: FlaskConical,
  summary: 'Badania idą tak szybko, jak najwolniejszy pakiet. Rób wszystkie w równym tempie.',
  parts: [
    {
      id: 'pakiety',
      title: 'Z czego są pakiety',
      blocks: [{ kind: 'game', table: 'packs' }, { kind: 'link', route: 'planner', text: 'Ułóż fabrykę wybranych pakietów' }],
    },
    {
      id: 'tempo',
      title: 'Jakie tempo wybrać',
      blocks: [
        {
          kind: 'list',
          items: [
            'SPM to liczba pakietów każdego rodzaju na minutę. Na pierwszą grę dobre jest 30–60.',
            'Na równą liczbę pakietów potrzeba maszyn w proporcji 5 : 6 : 5 : 12 : 7 : 7 (czerwona, zielona, wojskowa, niebieska, fioletowa, żółta).',
            'Lepiej mieć 45 SPM wszystkich kolorów niż 90 czerwonych i 10 niebieskich.',
          ],
        },
      ],
      sources: ['ratios'],
    },
    {
      id: 'laboratoria',
      title: 'Jak karmić laboratoria',
      blocks: [
        {
          kind: 'list',
          items: [
            'Prowadź pakiety po dwa rodzaje na taśmie, każdy na swoim pasie. Gdy na jednym pasie jedzie kilka rodzajów, wystarczy, że badanie nie zużywa jednego z nich, a pas stanie razem z resztą.',
            'Laboratoria mogą podawać sobie pakiety podajnikami, jedno drugiemu. W długim rzędzie ostatnie czekają najdłużej, więc trzymaj krótkie łańcuchy.',
            'Badania Lab research speed przyspieszają laboratoria. Każde zużywa wtedy więcej pakietów, więc wystarczy ich mniej.',
            'Moduły produktywności w laboratoriach dają badania z mniejszej liczby pakietów. To jedno z najlepszych miejsc na nie.',
          ],
        },
      ],
    },
  ],
};

export const modules: Chapter = {
  id: 'moduly',
  title: 'Moduły i beacony',
  icon: Gauge,
  summary: 'Ten sam budynek może robić więcej, szybciej albo taniej. Ważne, co włożysz i gdzie.',
  parts: [
    { id: 'lista', title: 'Co robią', blocks: [{ kind: 'game', table: 'modules' }] },
    {
      id: 'gdzie',
      title: 'Gdzie włożyć które',
      blocks: [
        {
          kind: 'terms',
          terms: [
            { term: 'Produktywność', text: 'Laboratoria, silos i drogie półprodukty, zwłaszcza procesory. Im dalej w łańcuchu, tym więcej surowców oszczędza. Działa tylko w półproduktach, więc nie włożysz jej tam, gdzie powstają taśmy albo maszyny.' },
            { term: 'Prędkość', text: 'Gdy brakuje miejsca, a prądu masz dużo. Najlepiej w beaconach obok maszyn z produktywnością, bo ta je spowalnia.' },
            { term: 'Oszczędność energii', text: 'Wiertnice i pumpjacki. Mniej prądu to też mniej zanieczyszczeń, a więc mniej ataków. Pobór może spaść najwyżej do 20%.' },
          ],
        },
        { kind: 'link', route: 'machines', text: 'Ustaw moduły dla swoich maszyn' },
      ],
    },
    {
      id: 'beacony',
      title: 'Beacony',
      isFor: isModern,
      blocks: [
        {
          kind: 'list',
          items: [
            'Beacon wysyła działanie swoich modułów do wszystkich maszyn w zasięgu. Produktywności w nim nie umieścisz.',
            'Pierwszy beacon daje najwięcej, każdy następny przy tej samej maszynie coraz mniej. Cztery beacony działają tylko dwa razy mocniej niż jeden.',
            'Ustaw je tak, żeby jeden sięgał jak największej liczby maszyn. Nie ma sensu obstawiać nimi jednej maszyny.',
            'Każdy bierze 480 kW bez przerwy, także gdy maszyny stoją.',
          ],
        },
      ],
      sources: ['beacon'],
    },
    {
      id: 'beacony-1',
      title: 'Beacony',
      isFor: isOld,
      blocks: [
        {
          kind: 'list',
          items: [
            'Beacon wysyła połowę działania swoich modułów do wszystkich maszyn w zasięgu. Produktywności w nim nie umieścisz.',
            'Każdy kolejny dodaje tyle samo, dlatego długie rzędy maszyn stawia się między rzędami beaconów.',
            'Każdy bierze 480 kW bez przerwy, także gdy maszyny stoją.',
          ],
        },
      ],
      sources: ['beacon'],
    },
    {
      id: 'jakosc',
      title: 'Jakość',
      isFor: isSpaceAge,
      blocks: [
        {
          kind: 'list',
          items: [
            'Moduł jakości daje szansę, że gotowy przedmiot będzie o poziom lepszy. Poziomy to Uncommon, Rare, Epic i Legendary.',
            'Najbardziej opłaca się w rzeczach, których masz mało, a używasz stale: modułach, panelach, akumulatorach i sprzęcie na platformę.',
            'Przedmioty różnej jakości nie mieszają się w jednej recepturze. Lepsze od razu odsyłaj filtrem do osobnej skrzyni, bo inaczej zatkają taśmę.',
            'Nieudane sztuki zamień w recyklerze z powrotem na części. Odzyskasz 25%, a z nich spróbujesz jeszcze raz.',
            'Moduły prędkości obniżają szansę na jakość. Nie łącz ich w jednej maszynie.',
          ],
        },
      ],
      sources: ['quality'],
    },
  ],
};

export const robots: Chapter = {
  id: 'roboty',
  title: 'Roboty i sieć logistyczna',
  icon: Bot,
  summary: 'Jedne roboty budują i naprawiają, drugie noszą przedmioty. Od nich zaczyna się szybka gra.',
  parts: [
    {
      id: 'siec',
      title: 'Jak działa sieć',
      blocks: [
        {
          kind: 'picture',
          picture: 'roboport',
          text: 'Roboty mieszkają w roboporcie i w nim się ładują. Wokół siebie ma dwa kwadraty: pomarańczowy 50×50 pól, w którym roboty noszą przedmioty, i zielony 110×110, w którym budują i naprawiają.',
        },
        {
          kind: 'terms',
          terms: [
            { term: 'Roboporty łączą się w jedną sieć', text: 'Wystarczy, że ich pomarańczowe kwadraty się stykają, czyli środki są najwyżej 50 pól od siebie. Wtedy wszystkie roboty i skrzynie są wspólne.' },
            { term: 'Roboty budowlane naprawiają same', text: 'Construction robot leci do uszkodzonego budynku z zestawem naprawczym (Repair pack). Zniszczony stawia od nowa, jeśli taki sam leży w skrzyni sieci. Tak samo buduje wklejony blueprint.' },
            { term: 'Roboty transportowe noszą przedmioty między skrzyniami', text: 'Najlepiej sprawdzają się przy rzeczach potrzebnych w małych ilościach. Rudę i płyty dalej wożą taśmy.' },
          ],
        },
      ],
      sources: ['roboport', 'construction'],
    },
    {
      id: 'skrzynie',
      title: 'Która skrzynia do czego',
      blocks: [
        {
          kind: 'table',
          head: ['Skrzynia', 'Kolor', 'Do czego'],
          rows: [
            ['Passive provider', 'czerwona', 'Daje, gdy ktoś poprosi. Na gotowe wyroby.'],
            ['Storage', 'żółta', 'Magazyn. Tu trafia to, co roboty rozbiorą, i stąd biorą części do odbudowy.'],
            ['Requester', 'niebieska', 'Zamawia. Ustawiasz, co i ile ma w niej leżeć.'],
            ['Buffer', 'zielona', 'Zamawia i daje dalej. Dobra jako skład przy odległym murze.'],
            ['Active provider', 'fioletowa', 'Wypycha wszystko do sieci. Rzadko potrzebna.'],
          ],
        },
        {
          kind: 'text',
          text: 'Requester, buffer i active provider pojawiają się dopiero po badaniu Logistic system. Skrzynia musi stać w pomarańczowym kwadracie, bo inaczej roboty jej nie widzą.',
        },
      ],
      sources: ['logistics'],
    },
    {
      id: 'rady',
      title: 'Praktyczne rady',
      blocks: [
        {
          kind: 'list',
          items: [
            'Na start wystarczy jeden roboport, 10–20 robotów budowlanych i żółta skrzynia z częściami.',
            'Gdy roboty czekają w kolejce do ładowania, dołóż roboport, a nie roboty.',
            'Nie łącz całej bazy i dalekich kopalni w jedną sieć. Roboty będą latać przez pół mapy.',
            'Podajnik do skrzyni z wyrobami może sprawdzać stan sieci i przestać, gdy przedmiotu jest dość.',
          ],
        },
      ],
      sources: ['logistics'],
    },
  ],
};

export const defence: Chapter = {
  id: 'obrona',
  title: 'Obrona',
  icon: Shield,
  summary: 'Wrogów ściąga zanieczyszczenie. Im szybciej rośnie fabryka, tym wcześniej potrzebuje muru.',
  parts: [
    {
      id: 'ataki',
      title: 'Skąd się biorą ataki',
      blocks: [
        {
          kind: 'list',
          items: [
            'Gniazda wysyłają ataki, gdy dotrze do nich czerwona chmura zanieczyszczeń. Zobaczysz ją na mapie po włączeniu odpowiedniej warstwy.',
            'Najtańsza obrona to zniszczenie gniazd, które leżą w chmurze. Reszta nie ma powodu atakować.',
            'Przeciwnicy z czasem są silniejsi. Najbardziej przyspiesza to zanieczyszczenie i niszczenie gniazd, a sam upływ czasu mniej.',
            'Pojawiają się stopniowo: średnie przy ewolucji 20%, duże przy 50%, największe przy 90%. Ewolucję pokaże polecenie /evolution.',
            'Drzewa pochłaniają zanieczyszczenie. Fabryka w lesie dłużej zostaje niezauważona.',
          ],
        },
      ],
      sources: ['enemies'],
    },
    {
      id: 'wiezyczki',
      title: 'Wieżyczki',
      blocks: [
        { kind: 'game', table: 'turrets' },
        {
          kind: 'terms',
          terms: [
            { term: 'Gun turret', text: 'Na początek. Amunicję podasz taśmą i podajnikami wzdłuż muru. Przeciw dużym wrogom daj przeciwpancerną, bo zwykła odbija się od pancerza.' },
            { term: 'Flamethrower turret', text: 'Najmocniejsza przeciw grupom i zużywa bardzo mało ropy. Nie strzela z bliska, więc postaw ją za innymi.' },
            { term: 'Laser turret', text: 'Potrzebuje tylko prądu, dlatego najłatwiej ją dostawić. W czasie ataku bierze go bardzo dużo.' },
            { term: 'Artillery turret', text: 'Sama niszczy gniazda z ogromnej odległości. Pierwsze strzały ściągną odwet, więc najpierw mur.' },
          ],
        },
      ],
    },
    {
      id: 'mur',
      title: 'Jak zbudować linię obrony',
      blocks: [
        {
          kind: 'steps',
          steps: [
            { term: 'Wybierz zwężenia', text: 'Woda i klify zatrzymują wrogów za darmo. Broń przejść między nimi, a nie całego koła.' },
            { term: 'Mur na zewnątrz', text: 'Postaw go kilka pól przed wieżyczkami. Wrogowie zatrzymają się na nim pod ogniem.' },
            { term: 'Wieżyczki parami', text: 'Jedna obok drugiej, żeby zasięgi się pokrywały. Pojedyncza ginie pierwsza.' },
            { term: 'Roboport z zestawami naprawczymi', text: 'Roboty same naprawią mur i wstawią zniszczone wieżyczki.' },
          ],
        },
        { kind: 'link', route: 'planner', text: 'Dodaj obronę przy przenoszeniu fabryki do gry' },
      ],
    },
  ],
};
