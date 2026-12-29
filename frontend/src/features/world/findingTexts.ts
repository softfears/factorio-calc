import type { Finding, FindingKind } from '../../types/world';
import type { GameIndex } from '../../utils/gameIndex';
import { formatDuration, formatInteger, formatNumber, formatPower, plural } from '../../utils/format';

/** What is wrong, where it comes from and what to do about it, in plain words. */
export interface Advice {
  title: string;
  why: string;
  fix: string;
}

/** The game's own statuses of buildings outside of production. */
const FAULTS: Record<string, { title: string; why: string; fix: string }> = {
  no_power: { title: 'Bez prądu', why: 'Są w sieci, w której nie ma prądu.', fix: 'Połącz tę sieć z elektrownią.' },
  not_plugged_in_electric_network: {
    title: 'Poza zasięgiem słupów',
    why: 'Żaden słup elektryczny nie sięga do tych budynków.',
    fix: 'Postaw przy nich słup.',
  },
  no_fuel: { title: 'Bez paliwa', why: 'Budynki na paliwo stoją puste.', fix: 'Doprowadź do nich paliwo.' },
  no_ammo: { title: 'Bez amunicji', why: 'Te wieżyczki nie obronią fabryki.', fix: 'Uzupełnij amunicję albo doprowadź ją taśmą.' },
  frozen: { title: 'Zamarznięte', why: 'Budynki nie mają ciepła, więc nie działają.', fix: 'Poprowadź obok nich rury cieplne.' },
};

/** Buildings such as inserters are known only as items. */
export const buildingName = (index: GameIndex, id: string) => index.machines.get(id)?.name ?? index.itemName(id);

const listed = (names: string[], limit = 3) =>
  names.length <= limit ? names.join(', ') : `${names.slice(0, limit).join(', ')} i ${names.length - limit} ${plural(names.length - limit, 'inny', 'inne', 'innych')}`;

const machines = (count: number) => `${formatInteger(count)} ${plural(count, 'maszyna', 'maszyny', 'maszyn')}`;
const stand = (count: number) => `${machines(count)} ${plural(count, 'stoi', 'stoją', 'stoi')}`;

export function adviceFor(finding: Finding, index: GameIndex): Advice {
  const { count = 0, perMinute = 0, watts = 0, capacityWatts = 0 } = finding;
  const items = listed(finding.items.map((id) => index.itemName(id)));
  const rate = `${formatNumber(perMinute)}/min`;

  const texts: Record<FindingKind, () => Advice> = {
    NOT_PRODUCED: () => ({
      title: `Nikt tu nie produkuje: ${items}`,
      why: `Maszyny na to czekają, a żadna w tym miejscu tego nie robi. ${stand(count)}.`,
      fix: 'Zbuduj produkcję tego przedmiotu, dowoź go regularnie albo wyłącz maszyny, których na razie nie potrzebujesz.',
    }),
    TOO_FEW_MACHINES: () => ({
      title: `Za mało maszyn: ${items}`,
      why: `Maszyny, które to robią (${formatInteger(count)}), pracują prawie bez przerwy, a i tak brakuje ${rate}.`,
      fix: finding.steps.length > 0 ? 'Dostaw maszyny w tej kolejności:' : 'Dostaw maszyny, które robią ten przedmiot.',
    }),
    NOT_DELIVERED: () => ({
      title: `Nie dociera na miejsce: ${items}`,
      why: `Przedmiot powstaje i zalega tam, gdzie go zrobiono, a odbiorcy czekają. ${stand(count)}.`,
      fix: 'Nie dostawiaj maszyn. Sprawdź drogę do odbiorców: taśmę, podajniki, pociąg, roboty albo rurę. Często blokuje ją inny przedmiot na tej samej taśmie.',
    }),
    BY_PRODUCT_BLOCKED: () => ({
      title: `Produkcja stoi przez produkt uboczny: ${items}`,
      why: 'Maszyny robią kilka produktów naraz. Jeden z nich nie ma odbiorcy, zapełnił wyjście i zatrzymał też ten potrzebny.',
      fix: 'Odbieraj wszystkie produkty: zużyj nadmiar w innej recepturze albo odłóż go do skrzyń lub zbiorników.',
    }),
    LOOP_EMPTY: () => ({
      title: `Pętla nie ruszyła: ${items}`,
      why: 'Te przedmioty powstają z siebie nawzajem i w obiegu nie ma już żadnego na start.',
      fix: 'Włóż pierwszą partię ręcznie. Potem pilnuj, żeby część produkcji zawsze wracała na początek.',
    }),
    LOW_POWER: () => ({
      title: 'Za mało prądu',
      why: `Fabryka potrzebuje ${formatPower(watts)}, a elektrownie dają najwyżej ${formatPower(capacityWatts)}. Maszyny zwalniają (${formatInteger(count)}).`,
      fix: finding.steps.length > 0 ? 'Zacznij od tego, bo słaby prąd spowalnia wszystko inne. Dostaw:' : 'Zacznij od tego. Rozbuduj elektrownię.',
    }),
    GENERATORS_STARVED: () => ({
      title: 'Elektrownia jest, ale nie daje prądu',
      why:
        capacityWatts > 0
          ? `Elektrownie mogłyby dać ${formatPower(capacityWatts)}, fabryka potrzebuje ${formatPower(watts)}, a prądu i tak brakuje.`
          : `Maszyny są połączone z elektrownią, która stoi. ${stand(count)}.`,
      fix: 'Nie dostawiaj generatorów. Sprawdź, czy mają parę, paliwo i wodę, a przy panelach, czy starcza akumulatorów na noc.',
    }),
    POWER_NEAR_LIMIT: () => ({
      title: 'Prąd na granicy',
      why: `Fabryka bierze ${formatPower(watts)} z ${formatPower(capacityWatts)}. Każda większa rozbudowa ją spowolni.`,
      fix: finding.steps.length > 0 ? 'Zanim coś dobudujesz, dostaw dla zapasu:' : 'Zanim coś dobudujesz, powiększ elektrownię.',
    }),
    NO_POWER: () => ({
      title: `Bez podłączenia do elektrowni: ${machines(count)}`,
      why: 'Nie sięga do nich żaden słup albo ich sieć nie łączy się z żadną elektrownią.',
      fix: 'Połącz je słupami z główną siecią. Jeśli to stara część fabryki, możesz ją rozebrać.',
    }),
    NO_FUEL: () => ({
      title: `Bez paliwa: ${machines(count)}`,
      why: 'Piece i maszyny na paliwo stoją, bo nikt go nie dowozi.',
      fix: 'Doprowadź paliwo taśmą albo wymień je na maszyny na prąd.',
    }),
    NO_RECIPE: () => ({
      title: `Bez receptury: ${machines(count)}`,
      why: 'Maszyny stoją gotowe, ale nie wiedzą, co robić.',
      fix: 'Ustaw im recepturę albo je zabierz.',
    }),
    NO_RESEARCH: () => ({
      title: 'Laboratoria nic nie badają',
      why: `Nie wybrano badania. ${stand(count)}.`,
      fix: 'Ustaw badanie, a najlepiej całą kolejkę.',
    }),
    LABS_TOO_FAST: () => ({
      title: 'Laboratoria są szybsze niż fabryka',
      why: `Fabryka robi najwyżej ${rate} każdego pakietu i laboratoria to zużywają. Masz ich ${formatInteger(count)}, a wystarczy ${formatInteger(count - (finding.lost ?? 0))}.`,
      fix: 'Niczego nie musisz naprawiać. Jeśli chcesz szybszych badań, powiększ produkcję wszystkich pakietów naraz, bo jeden sam nic nie da. Jeśli nie, zbędne laboratoria możesz zabrać.',
    }),
    ORE_DEPLETED: () => ({
      title: `Wiertnice na pustym złożu: ${formatInteger(count)}`,
      why: 'Pod nimi nie ma już nic do wydobycia.',
      fix: 'Zabierz je i postaw na nowym złożu.',
    }),
    ORE_RUNNING_OUT: () => ({
      title: `Kończy się złoże: ${items}`,
      why: `Przy obecnym wydobyciu (${rate}) starczy na ${formatDuration((finding.hoursLeft ?? 0) * 3600)} gry.`,
      fix: 'Podłącz nowe złoże, zanim to się skończy.',
    }),
    TRAINS_LOST: () => ({
      title: `Pociągi bez drogi do stacji: ${formatInteger(count)}`,
      why: 'Mają rozkład, ale nie mogą dojechać do następnej stacji.',
      fix: 'Sprawdź, czy tor jest ciągły, czy sygnały pozwalają jechać w tę stronę i czy stacja nadal istnieje.',
    }),
    BUILDING_FAULT: () => {
      const { title, why, fix } = FAULTS[finding.status ?? ''] ?? { title: 'Nie działa', why: 'Gra zgłasza usterkę tych budynków.', fix: 'Sprawdź je na miejscu.' };
      return { title: `${title}: ${buildingName(index, finding.buildingId ?? '')} (${formatInteger(count)})`, why, fix };
    },
    EMPTY_MODULE_SLOTS: () => ({
      title: `Wolne miejsca na moduły: ${formatInteger(count)}`,
      why: 'Policzone tylko w maszynach, które pracują prawie bez przerwy, bo tam moduł daje najwięcej.',
      fix: 'Włóż moduły prędkości tam, gdzie brakuje produkcji, a produktywności tam, gdzie chcesz oszczędzać surowce.',
    }),
    EMPTY_BEACONS: () => ({
      title: `Beacony bez modułów: ${formatInteger(count)}`,
      why: `Niczego nie przyspieszają, a pobierają prąd${watts > 0 ? `: ${formatPower(watts)}` : ''}.`,
      fix: 'Włóż do nich moduły prędkości albo je zabierz.',
    }),
    GHOSTS: () => ({
      title: `Nieskończona budowa: ${formatInteger(count)}`,
      why: 'To plany budynków, których nikt jeszcze nie postawił.',
      fix: 'Sprawdź, czy roboty tam sięgają i czy w magazynie są potrzebne budynki.',
    }),
  };
  return texts[finding.kind]();
}
