import { Field, Segmented, Select } from '../../components/fields';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { FactoryPart, FactoryStyle, PoleChoice } from '../../types/blueprint';
import type { FactoryLayout } from '../../types/layout';
import type { LaboratoryPlace, ProductionPlan } from '../../types/plan';
import { busDirectionOf, moveFurnaces, needsPacks, turnBus } from '../../utils/bus';
import { defencesFor } from '../../utils/defences';
import { flooringsFor } from '../../utils/floorings';
import { hasRobots } from '../../utils/robots';
import { CENTRE_SIDES, centreHint, centreSide, defaultCentre, isCentre } from '../../utils/smeltingGroup';
import { DefencePicker } from '../defence/DefencePicker';
import { FlooringPicker } from '../flooring/FlooringPicker';
import { DrawnBelts } from '../logistics/DrawnBelts';
import { CityBlockPicker } from '../planner/CityBlockPicker';
import { CompactnessSlider } from '../planner/CompactnessSlider';
import { FactoryNotes } from '../planner/FactoryNotes';
import { factoryTypeOf } from '../planner/startUp';
import { PackBlockPicker } from '../planner/PackBlockPicker';
import { BusDirectionPicker } from '../planner/BusDirectionPicker';
import { BusSidePicker } from '../planner/BusSidePicker';
import { PartsLineSidePicker } from '../planner/PartsLineSidePicker';
import { StylePicker } from '../planner/StylePicker';
import { LabPlacePicker } from '../research/LabPlacePicker';
import { LabSchemePicker } from '../research/LabSchemePicker';
import { RobotPicker } from '../robots/RobotPicker';
import { CENTRE_HINTS, layoutHint, LINE_HINT, PART_OPTIONS, PARTS } from './exportTexts';
import styles from './blueprints.module.css';

/** The big pole is for long distances: its supply area hardly reaches beyond the pole itself. */
const DEFAULT_POLE = 'medium-electric-pole';
const POLES = [DEFAULT_POLE, 'small-electric-pole', 'substation'];
const NORMAL = 'normal';

function PoleFields({ poles, onChange }: { poles: PoleChoice; onChange: (poles: PoleChoice) => void }) {
  const { electricPoles, qualities } = useGameIndex().dataset;
  const options = POLES.flatMap((id) => electricPoles.filter((pole) => pole.id === id)).map(({ id, name }) => ({ value: id, label: name }));
  return (
    <div className={styles.poles}>
      <Field label="Słupy">
        <Select label="Słupy" value={poles.poleId ?? DEFAULT_POLE} options={options} onChange={(poleId) => onChange({ ...poles, poleId })} />
      </Field>
      {qualities.length > 1 && (
        <Field label="Jakość słupów">
          <Select
            label="Jakość słupów"
            value={poles.qualityId ?? NORMAL}
            options={qualities.map(({ id, name }) => ({ value: id, label: name }))}
            onChange={(qualityId) => onChange({ ...poles, qualityId })}
          />
        </Field>
      )}
    </div>
  );
}

/** What the dialog decides on its own, apart from the plan of the project. */
export interface ExportChoices {
  style: FactoryStyle;
  part: FactoryPart;
  poles: PoleChoice;
}

interface ExportSettingsProps extends ExportChoices {
  plan: ProductionPlan;
  layout: FactoryLayout;
  /** A separate line of building parts stands beside the factory, or alone. */
  hasLine: boolean;
  isLineAlone: boolean;
  optimizeSmelting: boolean;
  hasLabs: boolean;
  isBusy: boolean;
  onChange: (choices: Partial<ExportChoices>) => void;
  onChangeBelts: (beltId: string) => void;
  onArrangeLaboratories: (plan: ProductionPlan) => void;
  onMoveLaboratories: (place: LaboratoryPlace) => void;
}

/** Everything that decides how the factory is laid out in the game. */
export function ExportSettings({ plan, layout, style, part, poles, hasLine, isLineAlone, optimizeSmelting, hasLabs, isBusy, onChange, onChangeBelts, onArrangeLaboratories, onMoveLaboratories }: ExportSettingsProps) {
  const index = useGameIndex();
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const { busSide, busDirection } = plan.logistics;
  const drawnDirection = style === 'MAIN_BUS' ? busDirectionOf(busDirection) : undefined;
  const isCity = style === 'CITY_BLOCKS';
  const furnaceSide = isCity ? undefined : centreSide(plan.smelting, drawnDirection);
  const hasPackBlock = plan.targets.some(({ itemId }) => needsPacks(itemId));
  return (
    <>
      <section className={styles.style}>
        <h3>Jak ułożyć</h3>
        {!isLineAlone && (
          <StylePicker
            brief
            busSide={busSide}
            busDirection={busDirection}
            style={style}
            onChange={(chosen) => onChange({ style: chosen })}
          />
        )}
        <p className={styles.hint}>
          {isLineAlone ? LINE_HINT : layoutHint(style, plan)}
        </p>
        {style === 'MAIN_BUS' && (
          <>
            <BusDirectionPicker
              direction={busDirection}
              smelting={plan.smelting}
              onChange={(chosen) => {
                const { logistics, laboratoryPlace, smelting } = turnBus(plan, chosen);
                updatePlan({ logistics, laboratoryPlace, smelting });
              }}
            />
            <BusSidePicker
              side={busSide}
              direction={busDirection}
              onChange={(chosen) => updatePlan({ logistics: { ...plan.logistics, busSide: chosen } })}
            />
          </>
        )}
        {style === 'CITY_BLOCKS' ? (
          <CityBlockPicker
            size={plan.logistics.cityBlockSize}
            onChange={(cityBlockSize) => updatePlan({ logistics: { ...plan.logistics, cityBlockSize } })}
          />
        ) : (
          <CompactnessSlider
            style={style}
            compactness={plan.logistics.compactness}
            onChange={(compactness) => updatePlan({ logistics: { ...plan.logistics, compactness } })}
          />
        )}
        {style === 'MAIN_BUS' && hasPackBlock && (
          <PackBlockPicker
            style={plan.logistics.packBlockStyle}
            direction={busDirection}
            smelting={plan.smelting}
            onChange={(packBlockStyle) => updatePlan({ logistics: { ...plan.logistics, packBlockStyle } })}
          />
        )}
        {part !== 'SMELTING' && <FactoryNotes type={factoryTypeOf(style, hasPackBlock ? { style: plan.logistics.packBlockStyle } : undefined)} />}
      </section>
      {hasRobots(plan, index) && (
        <section className={styles.style}>
          <h3>Sieć logistyczna</h3>
          <RobotPicker brief network={plan.robots} onChange={(robots) => updatePlan({ robots })} />
        </section>
      )}
      <div className={styles.part}>
        <Segmented
          label="Co ma być w blueprincie"
          value={part}
          options={PART_OPTIONS}
          onChange={(chosen) => onChange({ part: chosen })}
        />
        <p className={styles.hint}>{isCentre(plan.smelting) && !isCity && !optimizeSmelting ? CENTRE_HINTS[part] : PARTS[part].hint}</p>
        {!isCity && !isLineAlone && plan.smelting !== 'SEPARATE' && part !== 'WITHOUT_SMELTING' && (
          <Field label={optimizeSmelting ? 'Preferowane rozmieszczenie pieców' : 'Gdzie mają stać piece'}>
            <Segmented
              label={optimizeSmelting ? 'Preferowane rozmieszczenie pieców' : 'Gdzie mają stać piece'}
              value={furnaceSide ?? defaultCentre(drawnDirection)}
              options={CENTRE_SIDES}
              onChange={(chosen) => {
                const { smelting, laboratoryPlace } = moveFurnaces(plan, chosen, drawnDirection);
                updatePlan({ smelting, laboratoryPlace });
              }}
            />
            {optimizeSmelting
              ? <p className={styles.hint}>Program wybiera najmniejszy sprawdzony układ automatycznie, nie odwracając kierunku fabryki. Przy równym rozmiarze zachowuje tę opcję.</p>
              : furnaceSide && <p className={styles.hint}>{centreHint(furnaceSide, drawnDirection)}</p>}
          </Field>
        )}
      </div>
      <DrawnBelts layout={layout} isBusy={isBusy} onChange={onChangeBelts} />
      {isCity ? (
        <p className={styles.hint}>Słupy dobiera program: średnie w blokach i duże wzdłuż torów.</p>
      ) : (
        <PoleFields poles={poles} onChange={(chosen) => onChange({ poles: chosen })} />
      )}
      {hasLabs && (
        <>
          <section className={styles.style}>
            <h3>Jak ułożyć laboratoria</h3>
            <LabSchemePicker plan={plan} onChange={onArrangeLaboratories} />
          </section>
          {!isCity && (
            <section className={styles.style}>
              <h3>Gdzie mają stać laboratoria</h3>
              <LabPlacePicker place={plan.laboratoryPlace} onChange={onMoveLaboratories} />
            </section>
          )}
        </>
      )}
      {hasLine && !isLineAlone && part !== 'SMELTING' && (
        <section className={styles.style}>
          <h3>Po której stronie fabryki ma stać linia części</h3>
          <PartsLineSidePicker
            side={plan.partsLineSide}
            onChange={(partsLineSide) => updatePlan({ partsLineSide })}
          />
        </section>
      )}
      {flooringsFor(plan, index).length > 0 && (
        <section className={styles.style}>
          <h3>Podłoże pod fabryką</h3>
          <FlooringPicker plan={plan} onChange={(flooringId) => updatePlan({ flooringId })} />
        </section>
      )}
      {defencesFor(plan, index).length > 0 && (
        <section className={styles.style}>
          <h3>Obrona wokół fabryki</h3>
          <DefencePicker plan={plan} onChange={(defence) => updatePlan({ defence })} />
        </section>
      )}
    </>
  );
}
