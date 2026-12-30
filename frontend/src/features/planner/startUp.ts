import type { FactoryStyle } from '../../types/blueprint';
import type { PackBlockStyle } from '../../types/plan';
import { packBlockStyleOf } from '../../utils/bus';

export type FactoryType = FactoryStyle | 'FACTORIES';

export interface FactoryNote {
  name: string;
  /** What it is good for. */
  when: string;
  drawback: string;
  /** Until it works at full rate. Times were measured in Factorio 2.1.28: docs/budowa-fabryk.md, "Jak to jest sprawdzane". */
  start: string;
  /** Why it takes that long. */
  reason: string;
}

export const FACTORY_NOTES: Record<FactoryType, FactoryNote> = {
  COMPACT: {
    name: 'Zwarta fabryka',
    when: 'Gdy wiesz, co i ile chcesz robić, a miejsca jest mało. Większą produkcję najłatwiej uzyskasz, wklejając obok drugą taką fabrykę.',
    drawback: 'Maszyny stoją ciasno, więc trudno coś potem dostawić albo zmienić.',
    start: 'Sześć pakietów po 60 na minutę doszło w próbach do pełnego tempa po około 80 minutach gry.',
    reason:
      'Taśmy są krótkie, ale każda maszyna najpierw zbiera zapas składników. Najdłużej trwa to przy układach zaawansowanych. Mała fabryka też potrzebuje czasu: przy 10 pakietach na minutę miała 90% po pół godzinie, a pełne tempo po 35–80 minutach.',
  },
  MAIN_BUS: {
    name: 'Main bus',
    when: 'Gdy chcesz rozbudowywać fabrykę. Wspólne materiały płyną obok siebie, więc widać, czego brakuje, i jest skąd wziąć składniki na kolejny blok.',
    drawback: 'Zajmuje najwięcej miejsca i potrzebuje najwięcej taśm.',
    start: 'Sześć pakietów po 60 na minutę doszło w próbach do pełnego tempa po 70–110 minutach gry, a w jednej próbie na żółtych taśmach dopiero po 150.',
    reason:
      'Produkcja rusza na 100% dopiero wtedy, gdy długie taśmy się zapełnią. Na jednym polu taśmy mieści się 8 sztuk, więc jedna taśma długa na 600 pól zabiera 4800 płyt. Najpierw zapasy zbierają bloki na początku busa, a pakiety na jego końcu czekają najdłużej.',
  },
  CITY_BLOCKS: {
    name: 'City blocks',
    when: 'Gdy masz dużo wolnego miejsca, odkryte pociągi i chcesz fabrykę bez końca powiększać. Brakuje czegoś? Dostawiasz kolejny taki sam blok, a pociągi same zaczną do niego jeździć.',
    drawback: 'Zajmuje zdecydowanie najwięcej miejsca i potrzebuje mnóstwa torów, lokomotyw i skrzyń. Na małą produkcję się nie opłaca.',
    start: 'W próbach trzy pakiety po 60 na minutę doszły do pełnego tempa po około 40 minutach gry, a sześć po około 70. Mała produkcja rusza jeszcze wolniej, bo stacje są tak samo duże.',
    reason: 'Każda stacja najpierw zapełnia swoje skrzynie, a pociąg rusza dopiero z pełnym ładunkiem. Paczki powstają więc na końcu, gdy wszystkie wcześniejsze bloki mają już zapas.',
  },
  FACTORIES: {
    name: 'Main bus z minifabrykami',
    when: 'Gdy robisz kilka pakietów naukowych i chcesz, żeby powstawały w osobnych, małych fabrykach. Od razu widać, który pakiet ma kłopot.',
    drawback: 'Każda minifabryka robi części tylko dla siebie, więc nadwyżka z jednej nie pomoże drugiej.',
    start: 'Sześć pakietów po 60 na minutę doszło w próbie do pełnego tempa po około 50 minutach gry, najszybciej ze wszystkich typów.',
    reason: 'Szyną jadą tylko wspólne materiały, a resztę części minifabryki robią na miejscu. Mimo to szyna i zapasy w maszynach muszą się najpierw zapełnić.',
  },
};

export const START_TIPS = [
  'Podłącz od razu wszystkie wejścia i podaj na nie tyle, ile pokazuje program. Jedno puste wejście potrafi zatrzymać całą fabrykę.',
  'Gdy ostatnie piece w linii stoją bez rudy, jest jej na taśmie za mało. Koparki ustawione po jednej stronie taśmy zapełniają tylko jej połowę, więc postaw je po obu stronach albo doprowadź drugą taśmę.',
  'To normalne, że na początku część maszyn nie pracuje. Dopóki taśmy zapełniają się coraz dalej, wystarczy czekać.',
  'Żeby skrócić czekanie, wrzuć na taśmy gotowe płyty lub układy, jeśli masz je w skrzyniach.',
  'Jeśli po tym czasie coś dalej stoi, sprawdź po kolei prąd, puste wejścia i rury z płynami.',
] as const;

/** `packBlock` is missing when the factory makes no science packs, because only they have mini factories. */
export function factoryTypeOf(style: FactoryStyle, packBlock: { style: PackBlockStyle | undefined } | undefined): FactoryType {
  return style === 'MAIN_BUS' && packBlock && packBlockStyleOf(packBlock.style) === 'FACTORIES' ? 'FACTORIES' : style;
}
