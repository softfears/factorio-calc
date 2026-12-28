/** Knowledge gathered from the Factorio wiki, the developers' blog and players. Every part names its sources. */

export interface Source {
  name: string;
  url: string;
}

export const SOURCES = {
  bus: { name: 'Wiki: Main bus', url: 'https://wiki.factorio.com/Tutorial:Main_bus' },
  lanes: { name: 'Forum: ile linii na main busie', url: 'https://forums.factorio.com/viewtopic.php?p=396238' },
  patterns: { name: 'Porównanie układów fabryk', url: 'https://factorio-wiki.pages.dev/en/guide/factory-design-patterns' },
  blocks: { name: 'City blocks: rozmiar i sygnały', url: 'https://factorio-wiki.pages.dev/en/logistics/city-block-layout' },
  grid: { name: 'Forum: rozmiar bloku', url: 'https://forums.factorio.com/viewtopic.php?p=581810' },
  quickStart: { name: 'Wiki: Quick start guide', url: 'https://wiki.factorio.com/Quick_Start_Guide' },
  power: { name: 'Wiki: proporcje elektrowni', url: 'https://wiki.factorio.com/Power_production/Optimal_ratios' },
  beacon: { name: 'Wiki: Beacon', url: 'https://wiki.factorio.com/index.php?title=Beacon' },
  ratios: { name: 'Zestawienie proporcji dla 2.0', url: 'https://factoriocalculator-blog.pages.dev/factorio-ratios/' },
  fulgora: { name: 'Wiki: Fulgora', url: 'https://wiki.factorio.com/Fulgora' },
  scrap: { name: 'Wiki: recykling złomu', url: 'https://wiki.factorio.com/Tutorial:Scrap_recycling_strategies/de' },
  vulcanus: { name: 'Wiki: Vulcanus', url: 'https://wiki.factorio.com/index.php?title=Vulcanus' },
  gleba: { name: 'Wiki: Gleba', url: 'https://wiki.factorio.com/Gleba' },
  aquilo: { name: 'Blog Wube: Aquilo', url: 'https://factorio.com/blog/post/fff-432' },
  roboport: { name: 'Wiki: Roboport', url: 'https://wiki.factorio.com/Roboport' },
  logistics: { name: 'Wiki: Logistic network', url: 'https://wiki.factorio.com/Logistic_network' },
  construction: { name: 'Wiki: Construction robot', url: 'https://wiki.factorio.com/Construction_robot' },
} satisfies Record<string, Source>;

export type SourceId = keyof typeof SOURCES;

export const LAYOUTS = [
  {
    name: 'Spaghetti',
    when: 'Pierwsze godziny, do zielonej nauki',
    gain: 'Stoi od razu i nie wymaga planu.',
    cost: 'Szybko się plącze i nie widać, gdzie brakuje towaru.',
  },
  {
    name: 'Main bus',
    when: 'Od zielonej nauki do rakiety',
    gain: 'Wszystkie wspólne przedmioty płyną obok siebie, a nowy blok dostawiasz z boku.',
    cost: 'Zajmuje dużo miejsca i taśm. Przy bardzo dużej produkcji robi się za szeroki.',
  },
  {
    name: 'Bloki modułowe',
    when: 'Od niebieskiej nauki',
    gain: 'Sprawdzony blok, na przykład układów, powielasz blueprintem.',
    cost: 'Trzeba z góry ustalić wejścia, wyjścia i rozmiar bloku.',
  },
  {
    name: 'City blocks z pociągami',
    when: 'Po rakiecie, duża skala',
    gain: 'Rośnie przez dokładanie kolejnych pól siatki torów.',
    cost: 'Wymaga dworców, sygnałów i jednej długości pociągu w całej sieci.',
  },
] as const;

export const BUS_STEPS = [
  {
    title: 'Zacznij od pieców',
    text: 'Main bus to długie, równoległe taśmy, z których bloki obok biorą to, czego potrzebują. Zaczyna się płytami żelaza i miedzi. Ruda i węgiel idą prosto do pieców, a nie na main bus.',
  },
  {
    title: 'Układaj taśmy po cztery, z przerwą na dwa pola',
    text: 'Zwykła podziemna taśma przechodzi pod czterema innymi, więc z grupy czterech da się wszystko wyprowadzić na bok. W jednej grupie prowadź najwyżej dwa przedmioty.',
  },
  {
    title: 'Dobierz liczbę linii',
    text: 'Gracze najczęściej zaczynają od 4 linii żelaza i 4 miedzi, a potem dokładają 1–2 linie stali i zielone układy. Dokładną liczbę dla swoich celów policzysz w planerze.',
  },
  {
    title: 'Prowadź tylko to, czego potrzebuje kilka bloków',
    text: 'Dobrze sprawdzają się koła zębate, układy, stal, plastik, siarka, baterie, cegły i kamień. Z cieczy woda, kwas siarkowy i smar.',
  },
  {
    title: 'Kabel miedziany rób na miejscu',
    text: 'Z jednej płyty powstają dwa kable, więc kabel zająłby na main busie dwa razy więcej taśm niż miedź.',
  },
  {
    title: 'Odprowadzaj towar rozdzielaczem z priorytetem',
    text: 'Bierz ze skrajnej linii, a resztę dosuwaj do brzegu rozdzielaczami z priorytetem. Balanser po każdym odejściu zwykle nie jest potrzebny.',
  },
  {
    title: 'Zostaw miejsce',
    text: 'Między blokami trzymaj od 3 do 10 wolnych pól. Na początku buduj po jednej stronie main busa, żeby druga została na dodatkowe linie.',
  },
] as const;

export const ROBOTS = [
  {
    title: 'Roboport to stacja robotów',
    text: 'Roboty w nim mieszkają i się ładują. Wokół siebie ma dwa kwadraty: pomarańczowy 50×50 pól, w którym roboty noszą przedmioty, i zielony 110×110, w którym naprawiają i budują.',
  },
  {
    title: 'Roboporty łączą się w jedną sieć',
    text: 'Wystarczy, że ich pomarańczowe kwadraty się stykają, czyli środki są najwyżej 50 pól od siebie. Wtedy wszystkie roboty i skrzynie są wspólne.',
  },
  {
    title: 'Roboty budowlane naprawiają same',
    text: 'Construction robot leci do uszkodzonego budynku z zestawem naprawczym (repair pack). Zniszczony stawia od nowa, jeśli taki sam leży w skrzyni sieci. Tak samo buduje wklejony blueprint.',
  },
  {
    title: 'Roboty transportowe noszą przedmioty między skrzyniami',
    text: 'Logistic robot bierze ze skrzyń provider i storage, a zanosi do requester i buffer oraz do postaci gracza. Najlepiej sprawdza się przy rzeczach potrzebnych w małych ilościach. Rudę i płyty dalej wożą taśmy.',
  },
  {
    title: 'Skrzynia storage jest magazynem',
    text: 'Tu trafia to, co roboty rozbiorą, i stąd biorą części do odbudowy. Skrzynia musi stać w pomarańczowym kwadracie, inaczej roboty jej nie widzą.',
  },
  {
    title: 'Provider daje, requester zamawia',
    text: 'Z passive provider roboty biorą, gdy ktoś czegoś potrzebuje. W requesterze ustawiasz, co i ile ma w nim leżeć, a roboty to przynoszą. Podajnik może sprawdzać stan sieci i przestać, gdy przedmiotu jest dość.',
  },
] as const;

export const PRACTICES = [
  'Policz wąskie gardło, zanim coś dobudujesz. Pełna taśma nie poda więcej, choćby stało przy niej dwa razy więcej maszyn.',
  'Zanim powielisz blok, uruchom jeden i sprawdź, czy pracuje bez przestojów. Błąd w blueprincie powieli się razem z nim.',
  'Zmień styl fabryki dopiero wtedy, gdy ten sam kłopot wraca w kilku miejscach. Jedno wąskie gardło to nie powód do przebudowy.',
  'Przechodź na bloki stopniowo. Stara fabryka niech pracuje, dopóki nowa nie działa stabilnie.',
  'Obudowuj maszyny beaconami, a nie beacony maszynami. Każdy następny beacon przy tej samej maszynie daje mniej.',
  'Pakiety nauki prowadź do laboratoriów po dwa rodzaje na taśmie, każdy na swoim pasie. Gdy na jednym pasie jedzie kilka rodzajów, wystarczy, że badanie nie zużywa jednego z nich, a pas stanie razem z resztą.',
  'W siatce city blocks trzymaj jeden rozmiar pola, najczęściej 96×96 lub 100×100, i jedną długość pociągu.',
] as const;

export interface Ratio {
  name: string;
  value: string;
  note?: string;
}

/** Ratios of machines of the same tier, without modules. */
export function ratiosFor(gameVersion: string): Ratio[] {
  const isOld = gameVersion.startsWith('1.');
  return [
    { name: 'Kabel miedziany : zielone układy', value: '3 : 2' },
    { name: 'Piece żelaza : piece stali', value: '1 : 1' },
    { name: 'Kamienne piece na pełną żółtą taśmę płyt', value: '48', note: 'Stalowych lub elektrycznych wystarczą 24.' },
    { name: 'Rafinerie : kraking ciężkiego : kraking lekkiego oleju', value: '20 : 5 : 17', note: 'Zaawansowana przeróbka, wszystko na gaz.' },
    {
      name: 'Nauka: czerwona, zielona, wojskowa, niebieska, fioletowa, żółta',
      value: '5 : 6 : 5 : 12 : 7 : 7',
      note: 'Tyle maszyn na równą liczbę każdego pakietu.',
    },
    { name: 'Pompa : kotły : silniki parowe', value: isOld ? '1 : 20 : 40' : '1 : 200 : 400' },
    { name: 'Panele słoneczne : akumulatory', value: '25 : 21', note: 'Na Nauvis.' },
  ];
}

export const PLANETS: { name: string; text: string; sources: SourceId[] }[] = [
  {
    name: 'Vulcanus',
    text: 'Zamiast rudy masz lawę. Stopiony metal prowadź rurami, a płyty odlewaj przy odbiorcach. Nie buduj na terytorium demolishera, dopóki go nie pokonasz.',
    sources: ['vulcanus'],
  },
  {
    name: 'Fulgora',
    text: 'Fabryka działa na odwrót: ze złomu wychodzi 12 rodzajów rzeczy naraz. Jeden zapchany przedmiot zatrzymuje całość, więc każdą nadwyżkę zużyj albo zniszcz w recyklerze. Wyspy łącz pociągami, a noc przygotuj na akumulatory.',
    sources: ['fulgora', 'scrap'],
  },
  {
    name: 'Gleba',
    text: 'Prawie wszystko się psuje, więc liczy się przepływ, a nie zapas. Nie zostawiaj żywych produktów na main busie ani w skrzyniach.',
    sources: ['gleba'],
  },
  {
    name: 'Aquilo',
    text: 'Budynki zamarzają, jeśli nie dotykają rozgrzanej rury cieplnej. Zaplanuj rury cieplne najpierw, bo nie da się ich poprowadzić pod ziemią, a taśmy ułóż wokół nich.',
    sources: ['aquilo'],
  },
];
