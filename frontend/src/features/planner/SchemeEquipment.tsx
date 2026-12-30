import type { Dispatch, SetStateAction } from 'react';
import { useGameIndex } from '../../hooks/useGameData';
import type { FactoryStyle } from '../../types/blueprint';
import type { LogisticsSettings, ProductionPlan } from '../../types/plan';
import type { GameIndex } from '../../utils/gameIndex';
import { defenceOf, defencesFor } from '../../utils/defences';
import { flooringOf, flooringsFor } from '../../utils/floorings';
import { busDirectionOf, moveFurnaces } from '../../utils/bus';
import { DefencePicker } from '../defence/DefencePicker';
import { ModulePicker } from '../equipment/ModulePicker';
import { FlooringPicker } from '../flooring/FlooringPicker';
import { BeltPicker } from '../logistics/BeltPicker';
import { SmeltingEquipment } from '../smelting/SmeltingEquipment';
import { AssemblerPicker } from './AssemblerPicker';
import { InserterPicker } from './InserterPicker';
import { SmeltingPicker } from './SmeltingPicker';
import styles from './planner.module.css';

/** Settings that are complete even when left alone, so the player is asked to look at each of them once. */
export type Decision = 'modules' | 'flooring' | 'defence' | 'power';

/** What the project already has counts as chosen. */
export const decisionsOf = (plan: ProductionPlan, index: GameIndex): ReadonlySet<Decision> =>
  new Set([
    ...(plan.modules ? (['modules'] as const) : []),
    ...(flooringOf(plan, index) ? (['flooring'] as const) : []),
    ...(defenceOf(plan, index) ? (['defence'] as const) : []),
    ...(plan.power ? (['power'] as const) : []),
  ]);

interface SchemeEquipmentProps {
  draft: ProductionPlan;
  /** The same settings together with the goals of the factory. */
  chosen: ProductionPlan;
  decided: ReadonlySet<Decision>;
  style?: FactoryStyle;
  /** Without one only a power plant is drawn. */
  hasFactory: boolean;
  isPartsBlock: boolean;
  onChange: Dispatch<SetStateAction<ProductionPlan>>;
  onDecide: (decision: Decision, change: Partial<ProductionPlan>) => void;
}

/** Machines, inserters, belts, furnaces, modules, flooring and defence of a new factory. */
export function SchemeEquipment({ draft, chosen, decided, style, hasFactory, isPartsBlock, onChange, onDecide }: SchemeEquipmentProps) {
  const index = useGameIndex();
  const setLogistics = (change: Partial<LogisticsSettings>) => onChange((current) => ({ ...current, logistics: { ...current.logistics, ...change } }));
  const busDirection = style === 'MAIN_BUS' ? busDirectionOf(draft.logistics.busDirection) : undefined;
  const hasFloorings = flooringsFor(draft, index).length > 0;
  const canDefend = defencesFor(draft, index).length > 0;
  return (
    <>
        {hasFactory && (
          <div className={styles.schemeRow}>
            <div>
              <h3 id="scheme-assemblers" className={styles.dialogPart}>Maszyny montażowe</h3>
              <AssemblerPicker plan={draft} onChange={onChange} />
            </div>
            <div>
              <h3 id="scheme-inserters" className={styles.dialogPart}>Najlepsze podajniki, jakie masz</h3>
              <InserterPicker
                inserterId={draft.logistics.bestInserterId}
                onChange={(bestInserterId) => setLogistics({ bestInserterId })}
              />
            </div>
          </div>
        )}
        <h3 id="scheme-belts" className={styles.dialogPart}>Jakie taśmy</h3>
        <BeltPicker
          beltId={draft.logistics.beltId}
          onChange={(beltId) => setLogistics({ beltId })}
        />
        {hasFactory && (
          <>
            <h3 id="scheme-smelting" className={styles.dialogPart}>Przepalanie rudy</h3>
            {isPartsBlock ? (
              <p className={styles.note}>Piece staną w fabryce części, więc doprowadzasz do niej rudę.</p>
            ) : (
              <SmeltingPicker
                smelting={draft.smelting}
                direction={busDirection}
                isCity={style === 'CITY_BLOCKS'}
                onChange={(smelting) => onChange((current) => moveFurnaces(current, smelting, busDirection))}
              />
            )}
            <SmeltingEquipment plan={chosen} onChange={onChange} />
            <h3 id="scheme-modules" className={styles.dialogPart}>Moduły w maszynach</h3>
            <ModulePicker plan={chosen} isUndecided={!decided.has('modules')} onChange={(modules) => onDecide('modules', { modules })} />
            <div className={styles.wideParts}>
              {hasFloorings && (
                <>
                  <h3 id="scheme-flooring" className={styles.dialogPart}>Podłoże pod fabryką</h3>
                  <FlooringPicker plan={draft} isUndecided={!decided.has('flooring')} onChange={(flooringId) => onDecide('flooring', { flooringId })} />
                  <p className={styles.note}>Trafi do blueprintu pod całą fabrykę. Liczbę sztuk pokaże okno eksportu.</p>
                </>
              )}
              {canDefend && (
                <>
                  <h3 id="scheme-defence" className={styles.dialogPart}>Obrona wokół fabryki</h3>
                  <DefencePicker plan={draft} isUndecided={!decided.has('defence')} onChange={(defence) => onDecide('defence', { defence })} />
                  <p className={styles.note}>Trafi do blueprintu dookoła całej fabryki. Możesz zaznaczyć kilka rodzajów. Taśmy i rury fabryki przejdą pod spodem.</p>
                </>
              )}
            </div>
          </>
        )}
    </>
  );
}
