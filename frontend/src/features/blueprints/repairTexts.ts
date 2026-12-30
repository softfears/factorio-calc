import type { Reinforcement } from '../../types/plan';
import type { RepairAttempt, RepairChanges, RepairOutcome, RepairStatus } from '../../types/repair';
import { COMPACTNESS_NAMES, compactnessOf } from '../../utils/bus';
import { formatPercent } from '../../utils/format';

/** A factory below its plan never shows 100%. */
const reachedText = (reached: number) => formatPercent(Math.min(0.99, reached));

export const hasReinforcement = (reinforcement: Reinforcement | undefined): reinforcement is Reinforcement =>
  reinforcement !== undefined && Object.keys(reinforcement.machines).length + Object.keys(reinforcement.belts).length > 0;

/** From the largest share. */
export const sharesOf = (shares: Record<string, number>) => Object.entries(shares).sort(([, a], [, b]) => b - a);

export function stageText({ stage, trial, attempts }: RepairStatus): string {
  const isFirst = attempts.length === 0;
  switch (stage) {
    case 'WAITING':
      return 'Czeka, aż skończy się poprzednia próba';
    case 'DOWNLOADING_GAME':
      return 'Pobieram Factorio. Dzieje się to raz dla każdej wersji gry.';
    case 'ARRANGING':
      return isFirst ? 'Sprawdzam obecną fabrykę' : 'Buduję poprawioną fabrykę';
    case 'PLAYING':
      if (trial?.stage === 'STARTING') return 'Fabryka działa. Sprawdzam ją jeszcze od pustych taśm';
      return isFirst ? 'Szukam błędów w obecnej fabryce' : 'Sprawdzam poprawioną fabrykę w grze';
    case 'DONE':
      return 'Odbieram naprawioną fabrykę';
    case 'FAILED':
      return 'Naprawa się nie udała';
  }
}

export function attemptText({ result, reached }: RepairAttempt): string {
  switch (result) {
    case 'WORKS':
      return 'trzyma cały plan';
    case 'BELOW_PLAN':
      return `${reachedText(reached)} planu`;
    case 'BROKEN_CONNECTIONS':
      return 'nie wszystkie maszyny są połączone';
    case 'IMPOSSIBLE':
      return 'nie dało się jej ułożyć';
  }
}

/** What the repair has changed in the arrangement, if anything. */
export function arrangementText(before: RepairChanges, after: RepairChanges): string | undefined {
  if (after.cityBlockSize !== undefined && after.cityBlockSize !== before.cityBlockSize) return `Bloki mają teraz ${after.cityBlockSize} × ${after.cityBlockSize} pól.`;
  if (after.compactness && after.compactness !== compactnessOf(before.compactness)) {
    return `Kompaktowość: ${COMPACTNESS_NAMES[after.compactness]} zamiast ${COMPACTNESS_NAMES[compactnessOf(before.compactness)]}.`;
  }
  return undefined;
}

/** The end of a repair in one or two sentences. */
export function outcomeText({ works, isBetter, before, after }: RepairOutcome): string {
  if (works && !isBetter) return 'Ta fabryka działa, więc nic się w niej nie zmieniło.';
  if (works) return 'Naprawione. Poprawiona fabryka trzyma cały plan, a blueprint w tym oknie jest już nowy.';
  if (isBetter) {
    return `Jest lepiej, ale jeszcze nie idealnie: było ${reachedText(before)} planu, a jest ${reachedText(after)}. Blueprint w tym oknie jest już poprawiony.`;
  }
  return 'Dokładanie maszyn i taśm ani inne ułożenie nie pomogły, więc blueprint został bez zmian. Wybierz szybsze taśmy albo inny rodzaj fabryki.';
}
