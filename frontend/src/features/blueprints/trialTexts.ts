import type { ConnectionFault } from '../../types/blueprint';
import type { Supply, TrialProduct, TrialReport, TrialStage, TrialStatus } from '../../types/trial';
import type { GameIndex } from '../../utils/gameIndex';
import { formatInteger, formatPercent, plural } from '../../utils/format';

export const SUPPLIES: { value: Supply; label: string }[] = [
  { value: 'FULL', label: 'Pełne taśmy na wejściach' },
  { value: 'PLANNED', label: 'Dokładnie tyle, ile na tabliczkach' },
  { value: 'REDUCED', label: 'O 30% mniej niż na tabliczkach' },
  { value: 'ONE_LANE', label: 'Taśmy pełne tylko z jednej strony' },
];

export const STAGES: Record<TrialStage, string> = {
  WAITING: 'Czeka, aż skończy się poprzednia próba',
  DOWNLOADING_GAME: 'Pobieram Factorio. Dzieje się to raz dla każdej wersji gry.',
  BUILDING: 'Stawiam fabrykę w grze',
  PLAYING: 'Fabryka pracuje w przyspieszeniu',
  STARTING: 'Sprawdzam jeszcze od pustych taśm',
  DONE: 'Gotowe',
  FAILED: 'Próba się nie udała',
};

export const shareOf = ({ planned, measured }: TrialProduct) => (planned > 0 ? measured / planned : 0);

/** Shares over 100% come from single items at the ends of a measurement, or from machines that are faster than needed. */
export const shownShare = (product: TrialProduct) => formatPercent(Math.min(1, shareOf(product)));

const listed = (names: string[]) => (names.length < 2 ? names.join() : `${names.slice(0, -1).join(', ')} i ${names.at(-1)}`);

const GIVEN: Record<Supply, string> = {
  FULL: 'Przy pełnych taśmach na wejściach',
  PLANNED: 'Przy dostawach takich jak na tabliczkach',
  REDUCED: 'Przy dostawach o 30% mniejszych',
  ONE_LANE: 'Przy taśmach pełnych tylko z jednej strony',
};

/** The outcome in one or two sentences. */
export function verdictOf({ products, minutes }: Pick<TrialStatus, 'products' | 'minutes'>, { works, lacking, startMinutes, isComplete }: Pick<TrialReport, 'works' | 'lacking' | 'startMinutes' | 'isComplete'>, supply: Supply, index: GameIndex): string {
  if (works) {
    return `Działa. ${GIVEN[supply]} fabryka trzyma cały plan.${startMinutes ? ` Od pustych taśm rozpędza się około ${formatInteger(startMinutes)} ${plural(startMinutes, 'minutę', 'minuty', 'minut')} gry.` : ''}`;
  }
  const worst = products.reduce((a, b) => (shareOf(b) < shareOf(a) ? b : a));
  const result = shareOf(worst) === 0 ? `nie robi wcale: ${index.itemName(worst.itemId)}` : `robi ${shownShare(worst)} planu: ${index.itemName(worst.itemId)}`;
  if (lacking) return `${GIVEN[supply]} fabryka nie utrzyma planu. Powstaje za mało: ${index.itemName(lacking)}.`;
  const end = isComplete ? '' : ` Skończył się czas próby po ${formatInteger(minutes)} min gry, więc fabryka mogła się jeszcze nie rozpędzić.`;
  return `${GIVEN[supply]} fabryka ${result}.${end}`;
}

/** Why machines waited for something that comes from outside. */
export function shortInputsText(items: string[], supply: Supply, index: GameIndex): string {
  const names = listed(items.map((id) => index.itemName(id)));
  const reason: Record<Supply, string> = {
    FULL: 'Wejścia były pełne, więc surowiec nie dociera do tych maszyn: przepustowość taśmy lub rury jest za mała albo droga jest przerwana.',
    PLANNED: 'Tyle, ile jest na tabliczkach, nie wystarcza. Doprowadź więcej.',
    REDUCED: 'To skutek mniejszej dostawy, a nie błąd w fabryce.',
    ONE_LANE: 'Napełnij obie strony taśm, na przykład stawiając wiertnice po obu stronach taśmy.',
  };
  // Pipes have no lanes.
  const isOnBelts = items.some((id) => index.items.get(id)?.type === 'ITEM');
  return `Maszyny czekają na: ${names}. ${reason[supply === 'ONE_LANE' && !isOnBelts ? 'FULL' : supply]}`;
}

/** What is wrong with a connection, in words of the player. */
export function faultText({ kind, recipeId, machineId, items }: ConnectionFault, index: GameIndex): string {
  const what = recipeId ? index.recipeName(recipeId) : machineId ? index.machineName(machineId) : 'Maszyna';
  const names = items.map((id) => index.itemName(id));
  switch (kind) {
    case 'LACKS_INGREDIENTS':
      return `${what}: nie dociera ${listed(names)}`;
    case 'GETS_NOTHING':
      return `${what}: nic tu nie dociera`;
    case 'GETS_A_MIXTURE':
      return `${what}: trafiają tu składniki kilku różnych receptur`;
    case 'WRONG_CARGO':
      return `Stacja: pociągi nie przywiozą tu ${names[0] ?? 'towaru'} albo przywiozą coś innego`;
    case 'PIPE_TOO_LONG':
      return `Rura${names[0] ? ` (${names[0]})` : ''}: ma ponad 320 kratek bez pompy, więc w grze nic nią nie płynie. Wstaw w nią pompę`;
    case 'BLOCKS_THE_BELT':
      return `Taśma: ${names[0]} nie ma dalej odbiorcy i zatrzyma ${listed(names.slice(1))}`;
  }
}
