import type { Dispatch, SetStateAction } from 'react';
import type { FactoryStyle } from '../../types/blueprint';
import type { LogisticsSettings, ProductionPlan } from '../../types/plan';
import { turnBus } from '../../utils/bus';
import { CityBlockPicker } from './CityBlockPicker';
import { CompactnessSlider } from './CompactnessSlider';
import { PackBlockPicker } from './PackBlockPicker';
import { BusDirectionPicker } from './BusDirectionPicker';
import { BusSidePicker } from './BusSidePicker';
import styles from './planner.module.css';

interface LayoutOptionsProps {
  draft: ProductionPlan;
  style: FactoryStyle;
  /** Packs and laboratories are made in a block of their own on a main bus. */
  hasPackBlock: boolean;
  onChange: Dispatch<SetStateAction<ProductionPlan>>;
}

/** Details of the chosen way to arrange the factory. */
export function LayoutOptions({ draft, style, hasPackBlock, onChange }: LayoutOptionsProps) {
  const setLogistics = (change: Partial<LogisticsSettings>) => onChange((current) => ({ ...current, logistics: { ...current.logistics, ...change } }));
  return (
    <>
      <div className={styles.arrangementOptions}>
        {style === 'MAIN_BUS' && (
          <>
            <BusDirectionPicker direction={draft.logistics.busDirection} smelting={draft.smelting} onChange={(direction) => onChange((current) => turnBus(current, direction))} />
            <BusSidePicker side={draft.logistics.busSide} direction={draft.logistics.busDirection} onChange={(busSide) => setLogistics({ busSide })} />
          </>
        )}
        {style === 'CITY_BLOCKS' ? (
          <CityBlockPicker size={draft.logistics.cityBlockSize} onChange={(cityBlockSize) => setLogistics({ cityBlockSize })} />
        ) : (
          <CompactnessSlider style={style} compactness={draft.logistics.compactness} onChange={(compactness) => setLogistics({ compactness })} />
        )}
      </div>
      {style === 'MAIN_BUS' && hasPackBlock && (
        <PackBlockPicker
          style={draft.logistics.packBlockStyle}
          direction={draft.logistics.busDirection}
          smelting={draft.smelting}
          onChange={(packBlockStyle) => setLogistics({ packBlockStyle })}
        />
      )}
    </>
  );
}
