import { useQuery } from '@tanstack/react-query';
import { Button } from '../../components/Button';
import type { ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import { busDirectionOf, moveFurnaces } from '../../utils/bus';
import { centreSide } from '../../utils/smeltingGroup';
import { buildFactory, preservesProduction } from './buildFactory';
import styles from './blueprints.module.css';

const area = ({ content, copies }: ExportedBlueprint) => content.width * content.height * copies;

/** Compare actual exports, including approach belts and any repeated factory modules. */
export async function compareSmelting(factory: ExportedFactory, original: ExportedBlueprint, signal: AbortSignal) {
  const { plan, style } = factory;
  const direction = style === 'MAIN_BUS' ? busDirectionOf(plan.logistics.busDirection) : undefined;
  const current = centreSide(plan.smelting, direction) ?? 'INCLUDED';
  // Test one placement across the bus and one along it. Keep the chosen side when it already represents that axis.
  const positions = ['INCLUDED', current === 'CENTRE_EAST' ? current : 'CENTRE_WEST', current === 'CENTRE_SOUTH' ? current : 'CENTRE_NORTH'] as const;
  let best: { factory: ExportedFactory; blueprint: ExportedBlueprint } | undefined;
  let skipped = 0;
  for (const smelting of positions) {
    if (current === smelting) continue;
    const candidate = { ...factory, plan: moveFurnaces(plan, smelting, direction) };
    try {
      signal.throwIfAborted();
      const blueprint = await buildFactory(candidate, signal);
      if (!preservesProduction(original, blueprint) || blueprint.warnings.length > original.warnings.length) {
        skipped++;
      } else if (area(blueprint) < area(best?.blueprint ?? original)) {
        best = { factory: candidate, blueprint };
      }
    } catch {
      signal.throwIfAborted();
      skipped++;
    }
  }
  return { best, skipped };
}

interface Props {
  factory: ExportedFactory;
  original: ExportedBlueprint;
  onChoose: (factory: ExportedFactory, blueprint: ExportedBlueprint) => void;
}

export function SmeltingComparison({ factory, original, onChoose }: Props) {
  const comparison = useQuery({
    queryKey: ['compare-smelting', factory, original.text],
    queryFn: ({ signal }) => compareSmelting(factory, original, signal),
    enabled: false,
    gcTime: 0,
    retry: false,
  });
  const result = comparison.data;
  const best = result?.best;
  if (comparison.isFetching) return <p role="status">Porównuję dwa inne ustawienia pieców…</p>;
  if (!result) return <Button variant="ghost" onClick={() => void comparison.refetch()}>Szukaj mniejszego układu pieców</Button>;
  return (
    <div className={styles.hint}>
      {best ? (
        <Button variant="ghost" onClick={() => onChoose(best.factory, best.blueprint)}>
          Zastosuj mniejszy układ ({area(original) - area(best.blueprint)} pól mniej)
        </Button>
      ) : 'Nie znaleziono mniejszego sprawdzonego układu.'}
      {result.skipped > 0 && <p>Pominięte warianty bez potwierdzenia poprawności lub z dodatkowymi ostrzeżeniami: {result.skipped}.</p>}
    </div>
  );
}
