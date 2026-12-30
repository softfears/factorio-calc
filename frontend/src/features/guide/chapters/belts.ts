import { GitFork, MoveRight, Scale } from 'lucide-react';
import type { Chapter } from '../guideTypes';
import { BELT_LAYOUTS } from '../layouts/beltLayouts';

export const belts: Chapter = {
  id: 'tasmy',
  title: 'Taśmy i podajniki',
  icon: MoveRight,
  summary: 'Każda taśma ma dwa pasy. Kto to rozumie, połowę kłopotów z brakującym materiałem ma za sobą.',
  parts: [
    {
      id: 'przepustowosc',
      title: 'Ile przewozi taśma',
      blocks: [
        { kind: 'game', table: 'belts' },
        {
          kind: 'list',
          items: [
            'Jeden pas to połowa taśmy. Jeśli ruda leży tylko z jednej strony, płynie jej o połowę mniej, choć taśma wygląda na zajętą.',
            'Rozdzielacz i podziemna taśma muszą być co najmniej tak szybkie jak taśma. Jeden żółty kawałek na czerwonej linii zwalnia całą.',
            'Taśma, która stoi pełna, to dobry znak: materiału jest dość. Zły znak to przerwy na taśmie i maszyny czekające na końcu.',
          ],
        },
      ],
      sources: ['belts'],
    },
    {
      id: 'dwa-przedmioty',
      title: 'Dwa przedmioty na jednej taśmie',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.twoItems,
          text: 'Taśma, która dochodzi z boku, zapełnia tylko bliższy pas. Dwie taśmy z dwóch stron dają więc dwa przedmioty, każdy na swoim pasie.',
          notes: ['Podajnik kładzie rzeczy na dalszy pas, ale bierze z obu.', 'Tak podaje się rudę z węglem do pieców albo miedź z kołami do czerwonej nauki.'],
        },
      ],
      sources: ['belts'],
    },
    {
      id: 'pod-ziemia',
      title: 'Krzyżowanie taśm',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.crossing,
          text: 'Podziemna taśma omija wszystko, co leży nad nią. Żółta zmieści między wejściem a wyjściem 4 pola, a szybsze jeszcze więcej (tabela wyżej).',
          notes: ['Taśmy podziemne różnych kolorów nie łączą się ze sobą, więc mogą biec w jednej linii.'],
        },
      ],
      sources: ['belts'],
    },
    {
      id: 'jeden-pas',
      title: 'Odcięcie jednego pasa',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.oneLane,
          text: 'Taśma wjeżdża z boku w wejście podziemnej. Połowę tego pola zasłania tunel, dlatego przechodzi tylko jeden pas. Na rysunku jedzie dalej miedź, a żelazo staje.',
          notes: ['Przydaje się, gdy chcesz oddzielić dwa przedmioty z mieszanej taśmy albo wziąć tylko pół taśmy.'],
        },
      ],
      sources: ['belts'],
    },
    {
      id: 'wyrownanie-pasow',
      title: 'Wyrównanie pasów',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.laneBalancer,
          text: 'Rozdzielacz dzieli taśmę na pół, a obie połowy wracają na nią z dwóch stron. Nawet jeśli wjeżdża jeden pas, wyjeżdżają dwa równe.',
          notes: ['Postaw to za kopalnią, w której wiertnice stoją tylko po jednej stronie taśmy. Więcej rudy nie przybędzie, ale piece po obu stronach dostaną tyle samo.'],
        },
      ],
      sources: ['balancers'],
    },
    {
      id: 'podajniki',
      title: 'Podajniki',
      blocks: [
        { kind: 'game', table: 'inserters' },
        {
          kind: 'list',
          items: [
            'Liczby dotyczą przekładania ze skrzyni do skrzyni. Podajnik, który bierze z taśmy, osiąga około 70% tego, bo musi łapać rzeczy w ruchu.',
            'Podajnik nie przepełni maszyny. Wkłada składniki na najbliższe partie i czeka.',
            'Badania Inserter capacity bonus zwiększają liczbę rzeczy w chwytaku i są tańsze niż przebudowa fabryki.',
            'Burner inserter działa bez prądu i sam bierze sobie paliwo. Przy kotłach ruszy nawet po całkowitym zaniku prądu.',
          ],
        },
      ],
    },
  ],
};

export const splitters: Chapter = {
  id: 'rozdzielacze',
  title: 'Rozdzielacze',
  icon: GitFork,
  summary: 'Rozdzielacz łączy, dzieli po równo, pilnuje pierwszeństwa i sortuje. Priorytety i filtr ustawisz, gdy go klikniesz.',
  parts: [
    {
      id: 'podstawy',
      title: 'Jak dzieli',
      blocks: [
        {
          kind: 'list',
          items: [
            'Ma dwa wejścia i dwa wyjścia. Dzieli po równo, a gdy jedno wyjście stoi, wszystko idzie drugim.',
            'Rzeczy zostają na swoim pasie. Rozdzielacz nie przerzuci ich z lewego na prawy.',
            'Trzy odbiorniki za sobą na zwykłych rozdzielaczach dostaną 1/2, 1/4 i 1/8 taśmy. Dopóki pierwszy się nie zapełni, ostatni czeka.',
          ],
        },
      ],
      sources: ['belts'],
    },
    {
      id: 'priorytet-wyjscia',
      title: 'Priorytet wyjścia: najpierw ważniejszy odbiorca',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.overflow,
          text: 'Wszystko jedzie górną taśmą. Dopiero gdy ta stanie pełna, reszta idzie dolną.',
          notes: ['Tak oddasz nadmiar płyt do magazynu albo do stali, nie zabierając ich głównej linii.'],
        },
      ],
    },
    {
      id: 'priorytet-wejscia',
      title: 'Priorytet wejścia: najpierw jedno źródło',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.inputFirst,
          text: 'Górna taśma ma pierwszeństwo, a dolna dokłada tylko tyle, ile brakuje.',
          notes: ['Tak zużyjesz najpierw to, co wraca z recyklingu albo z własnej produkcji, a dopiero potem dostawy.'],
        },
      ],
    },
    {
      id: 'filtr',
      title: 'Filtr: sortowanie mieszanej taśmy',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.sorting,
          text: 'Wybrany przedmiot zjeżdża na jedną stronę, cała reszta jedzie drugą.',
          notes: ['Kilka takich rozdzielaczy za sobą rozdzieli dowolną mieszankę. Na końcu zostaw skrzynię na to, czego nikt nie wybrał, bo inaczej taśma stanie.'],
        },
      ],
      sources: ['belts'],
    },
  ],
};

export const balancers: Chapter = {
  id: 'balansery',
  title: 'Balansery',
  icon: Scale,
  summary: 'Balanser miesza kilka taśm tego samego przedmiotu, żeby każda niosła tyle samo. Każdy z tej strony skopiujesz do gry.',
  parts: [
    {
      id: 'kiedy',
      title: 'Kiedy go potrzebujesz',
      blocks: [
        {
          kind: 'list',
          items: [
            'Na początku main busa, gdy kopalnie zasilają taśmy nierówno.',
            'Przy rozładunku pociągu, żeby wszystkie wagony opróżniały się w tym samym tempie.',
            'Przed kilkoma liniami pieców, żeby żadna nie stała pusta, gdy inna jest pełna.',
          ],
        },
        {
          kind: 'text',
          text: 'Balanser nie dodaje materiału. Jeśli łącznie jest go za mało, wszyscy dostaną po równo za mało. Nie stawiaj go też przed odejściem z main busa, bo tam blok potrzebuje jednej pełnej taśmy.',
        },
      ],
      sources: ['balancers', 'bus'],
    },
    {
      id: 'dwie',
      title: '2 na 2',
      blocks: [{ kind: 'layout', layout: BELT_LAYOUTS.balancer2, text: 'Zwykły rozdzielacz jest gotowym balanserem dla dwóch taśm. Działa też jako 1 na 2 i 2 na 1.' }],
    },
    {
      id: 'trzy',
      title: '3 na 3',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.balancer3,
          text: 'Balanser dla czterech taśm, w którym czwarte wyjście wraca na czwarte wejście. Dzięki temu trzy pozostałe wyjścia są dokładnie równe.',
          notes: ['Podłącz tylko jedno wejście, a dostaniesz podział jednej taśmy na trzy równe części.'],
        },
      ],
    },
    {
      id: 'cztery',
      title: '4 na 4',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.balancer4,
          text: 'Najczęściej używany, bo main bus układa się po cztery taśmy. Sześć rozdzielaczy daje równy podział i pełny przepływ: dwa pełne wejścia zapełnią dowolne dwa wyjścia.',
          notes: ['Prostsze balansery bez dwóch ostatnich rozdzielaczy też dzielą równo, ale gubią przepływ, gdy część wyjść stoi.'],
        },
      ],
      sources: ['balancers'],
    },
    {
      id: 'osiem',
      title: '8 na 8',
      blocks: [
        {
          kind: 'layout',
          layout: BELT_LAYOUTS.balancer8,
          text: 'Dwa balansery po cztery, a za nimi skrzyżowanie, które łączy każdą taśmę z lewej z jedną z prawej.',
          notes: [
            'Dzieli równo z każdego wejścia na wszystkie osiem wyjść.',
            'Gdy zasilasz tylko lewe cztery wejścia i odbierasz tylko z lewych czterech wyjść, przejdzie połowa. Przy ośmiu pracujących taśmach tego nie zobaczysz.',
          ],
        },
      ],
    },
    {
      id: 'inne',
      title: 'Inne liczby taśm i szybsze kolory',
      blocks: [
        {
          kind: 'list',
          items: [
            'Potrzebujesz mniej wejść niż wyjść, na przykład 2 na 4? Weź balanser 4 na 4 i zostaw dwa wejścia puste.',
            'Potrzebujesz mniej wyjść? Zostaw zbędne bez dalszej taśmy. Gdy się zapełnią, reszta podzieli się między pozostałe, choć nie zawsze idealnie równo.',
            'Wklejony balanser jest żółty. Do szybszych taśm podmień go w grze planem ulepszeń (Upgrade planner). Szybsza taśma podziemna sięga dalej, więc układ się nie zmieni.',
          ],
        },
      ],
    },
  ],
};
