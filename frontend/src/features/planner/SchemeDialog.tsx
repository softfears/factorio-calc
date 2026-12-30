import { useMemo, useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Field, NumberField, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { routeHref } from '../../hooks/useRoute';
import { useBase } from '../../hooks/useWorlds';
import { useProjectStore } from '../../stores/projectStore';
import type { FactoryStyle } from '../../types/blueprint';
import type { LayoutArrangement } from '../../types/layout';
import type { DefenceSettings, ModuleStrategy, PowerSettings, ProductionPlan } from '../../types/plan';
import { drawnLineOf, ownImports, partGroupsFor, partsLinePlans, stockTargets, withPipedFluids, type PartRates, type PartStock } from '../../utils/buildingParts';
import { defenceOf, defencesFor } from '../../utils/defences';
import { flooringOf, flooringsFor } from '../../utils/floorings';
import { withinModuleLevel } from '../../utils/moduleChoice';
import { extensionOf, laboratoriesSoFar, packsSoFar } from '../../utils/extension';
import { hasGoals } from '../../utils/plan';
import { researchCycles, usualCycle, withLaboratories } from '../../utils/research';
import { hasRobots } from '../../utils/robots';
import { busDirectionOf, moveFurnaces, needsPacks, turnBus } from '../../utils/bus';
import { sciencePacksFor } from '../../utils/sciencePacks';
import { DefencePicker } from '../defence/DefencePicker';
import { ModulePicker } from '../equipment/ModulePicker';
import { FlooringPicker } from '../flooring/FlooringPicker';
import { BeltPicker } from '../logistics/BeltPicker';
import { PowerEditor } from '../power/PowerEditor';
import { LabPicker } from '../research/LabPicker';
import { RobotPicker } from '../robots/RobotPicker';
import { SmeltingEquipment } from '../smelting/SmeltingEquipment';
import { AssemblerPicker } from './AssemblerPicker';
import { InserterPicker } from './InserterPicker';
import { PartPicker } from './PartPicker';
import { PartsLinePicker } from './PartsLinePicker';
import { PartsLineSidePicker } from './PartsLineSidePicker';
import { CityBlockPicker } from './CityBlockPicker';
import { CompactnessSlider } from './CompactnessSlider';
import { PackBlockPicker } from './PackBlockPicker';
import { BusDirectionPicker } from './BusDirectionPicker';
import { BusSidePicker } from './BusSidePicker';
import { FactoryNotes } from './FactoryNotes';
import { factoryTypeOf } from './startUp';
import { ConfirmChoices } from './ConfirmChoices';
import { BasePanel, ExtensionSummary, SparePicker, type BaseUse } from './BasePanel';
import { missingChoices } from './missingChoices';
import { PackPicker } from './PackPicker';
import { SpmPicker } from './SpmPicker';
import { SmeltingPicker } from './SmeltingPicker';
import styles from './planner.module.css';
import { starterGoals, toTargets } from './starterGoals';
import { StylePicker } from './StylePicker';

/** Goals that are not a list of typical products. */
const PACKS = 'packs';
const PARTS = 'parts';
const CALCULATOR = 'calculator';
const ONLY_POWER = 'power';

export interface SchemeChoice {
  /** Settings of the project with the goals of this factory. */
  plan: ProductionPlan;
  arrangement: LayoutArrangement;
  name: string;
  /** Sections of a separate line of building parts beside it, each with its own settings. */
  line?: ProductionPlan[];
  /** A factory of building parts that stands as a block of its own, with its own furnaces, whatever the other factories have. */
  isPartsBlock?: boolean;
  /** The factory takes the place of the player's base, so the base leaves the drawing. */
  replacesBase?: boolean;
}

interface SchemeDialogProps {
  /** `add` puts the factory next to what is drawn, `replace` draws everything anew. */
  mode: 'add' | 'replace';
  isEmpty: boolean;
  tabs?: ReactNode;
  /** Opens with a factory of these parts, as asked for in another window. */
  wantedParts?: PartStock;
  onChoose: (choice: SchemeChoice) => void;
  onClose: () => void;
}

/** Chooses what a factory makes and how to draw it. */
export function SchemeDialog({ mode, isEmpty, tabs, wantedParts, onChoose, onClose }: SchemeDialogProps) {
  const index = useGameIndex();
  const plan = useProjectStore((state) => state.plan);
  /** Settings changed here reach the project only with the factory. */
  const [settings, setDraft] = useState(plan);
  /** Derived, so that better modules chosen earlier come back when the player only tries a lower level. */
  const draft = useMemo(() => withinModuleLevel(settings, index), [settings, index]);
  const [chosenArrangement, setArrangement] = useState<LayoutArrangement>();
  const packs = sciencePacksFor(plan, index);
  const goals = starterGoals(plan.planetId).filter(({ items }) => items.every((id) => index.items.has(id)));
  const [chosenPacks, setChosenPacks] = useState<ReadonlySet<string>>(new Set());
  const drawnLayout = useProjectStore((state) => state.layout);
  const baseReference = useProjectStore((state) => state.settings.base);
  const base = useBase(baseReference).data;
  const [baseUse, setBaseUse] = useState<BaseUse>('EXTEND');
  const extended = baseUse === 'EXTEND' ? base : undefined;
  const [fromBase, setFromBase] = useState<ReadonlySet<string>>(new Set());
  const { power } = draft;
  const setPower = (next: PowerSettings | undefined) => setDraft((current) => ({ ...current, power: next }));
  const hasTargets = plan.targets.length > 0;
  const [goalId, setGoalId] = useState(wantedParts ? PARTS : mode === 'replace' && hasTargets ? CALCULATOR : PACKS);
  const [perMinute, setPerMinute] = useState<number>();
  const rateUnit = useProjectStore((state) => state.settings.rateUnit);
  const [drawnLine] = useState(() => (wantedParts ? undefined : drawnLineOf(drawnLayout, plan.targets, rateUnit)));
  /** Drawing everything anew keeps the line. Another factory does not need one more. */
  const redrawnLine = mode === 'replace' ? drawnLine : undefined;
  const [parts, setParts] = useState<PartStock>(wantedParts ?? redrawnLine?.parts ?? new Map());
  const [fillingMinutes, setFillingMinutes] = useState<number>();
  const [hasLabs, setHasLabs] = useState<boolean>();
  const [hasLine, setHasLine] = useState<boolean | undefined>(redrawnLine && true);
  const [partRates, setPartRates] = useState<PartRates>(redrawnLine?.rates ?? { unit: rateUnit, amounts: new Map() });
  /** Settings of the project that are already there count as chosen. */
  const [isFlooringDecided, setIsFlooringDecided] = useState(flooringOf(plan, index) !== undefined);
  const [isDefenceDecided, setIsDefenceDecided] = useState(defenceOf(plan, index) !== undefined);
  const [isModulesDecided, setIsModulesDecided] = useState(plan.modules !== undefined);
  const [isPowerDecided, setIsPowerDecided] = useState(plan.power !== undefined);
  /** Nothing means the usual one for the chosen packs. */
  const [chosenCycle, setChosenCycle] = useState<number>();

  const partGroups = partGroupsFor(plan, index);
  const options = [
    { value: PACKS, label: 'Pakiety nauki' },
    ...(partGroups.length > 0 ? [{ value: PARTS, label: 'Części do budowania: taśmy, podajniki, maszyny' }] : []),
    ...goals.map(({ id, name }) => ({ value: id, label: name })),
    ...(hasTargets ? [{ value: CALCULATOR, label: 'Cele z kalkulatora' }] : []),
    ...(power ? [{ value: ONLY_POWER, label: 'Sama elektrownia' }] : []),
  ];
  const goal = goals.find(({ id }) => id === goalId);
  const wanted = packs.filter(({ itemId }) => chosenPacks.has(itemId));
  const items = goalId === PACKS ? wanted.map(({ itemId }) => itemId) : (goal?.items ?? []);
  const cycles = researchCycles(index, chosenPacks);
  const cycle = (cycles.find(({ seconds }) => seconds === chosenCycle) ?? { seconds: usualCycle(cycles) }).seconds;
  const wantsLabs = goalId === PACKS && hasLabs === true;
  const have = extended && packsSoFar(extended, plan.targets, drawnLayout);
  const laboratories = extended && laboratoriesSoFar(extended, plan.targets);
  const extension = have && goalId === PACKS && perMinute !== undefined ? extensionOf(items, have, perMinute, wantsLabs ? cycle : undefined, laboratories) : undefined;
  const products = perMinute === undefined ? [] : extension ? extension.targets : wantsLabs ? withLaboratories(items, cycle, perMinute) : toTargets(items, perMinute);
  const targets = goalId === CALCULATOR ? (drawnLine && hasLine !== false ? drawnLine.others : plan.targets) : goalId === PARTS ? stockTargets(parts, fillingMinutes) : products;
  const packNames = `Pakiety: ${wanted.map((pack) => pack.name.toLowerCase()).join(', ')}${wantsLabs ? ' + laboratoria' : ''}`;
  const name = goalId === PACKS ? packNames : goalId === PARTS ? 'Części do budowania' : options.find(({ value }) => value === goalId)?.label;
  const imports = extension?.imports ?? [];
  /** Beside another factory, parts are always made in a compact block, so nobody has to say how to arrange it. */
  const isPartsBeside = goalId === PARTS && mode === 'add' && !isEmpty && (base === undefined || baseUse !== 'REBUILD');
  const arrangement = isPartsBeside ? 'CHAIN' : chosenArrangement;
  const isPartsBlock = goalId === PARTS && arrangement === 'CHAIN';
  const ownMade: ProductionPlan = withPipedFluids({ ...draft, targets, importedItems: [...new Set([...(isPartsBlock ? ownImports(draft, index) : draft.importedItems), ...imports])] });
  const chosen: ProductionPlan = extended && fromBase.size > 0 ? { ...ownMade, importedItems: [...new Set([...ownMade.importedItems, ...fromBase])] } : ownMade;
  const canHaveLine = partGroups.length > 0 && goalId !== PARTS && goalId !== ONLY_POWER;
  const linePlans = partsLinePlans(draft, parts, partRates, index);
  const floorings = flooringsFor(draft, index);
  const canDefend = defencesFor(draft, index).length > 0;
  const missing = missingChoices({
    goal: goalId === PACKS ? 'PACKS' : goalId === PARTS ? 'PARTS' : goalId === CALCULATOR ? 'CALCULATOR' : goalId === ONLY_POWER ? 'POWER' : 'PRODUCTS',
    hasPacks: wanted.length > 0,
    hasEnough: extension !== undefined && extension.targets.length === 0,
    perMinute,
    hasParts: parts.size > 0,
    hasStocks: ![...parts.values()].includes(undefined),
    hasFillingTime: fillingMinutes !== undefined,
    hasPartRates: [...parts.keys()].every((itemId) => partRates.amounts.get(itemId) !== undefined),
    hasPowerPlantSize: hasGoals(chosen),
    arrangement,
    canUseRobots: hasRobots(draft, index),
    hasRobotChoice: draft.robots !== undefined,
    hasLabs,
    hasLabSpeed: !index.dataset.labResearch || draft.researchLevels[index.dataset.labResearch.id] !== undefined,
    canHavePartsLine: canHaveLine,
    hasPartsLine: hasLine,
    isPartsBeside,
    hasPartsLineSide: draft.partsLineSide !== undefined,
    hasAssembler: draft.machineChoices.crafting !== undefined,
    hasInserter: draft.logistics.bestInserterId !== undefined,
    hasBelt: draft.logistics.beltId !== undefined,
    hasSmelting: isPartsBlock || draft.smelting !== undefined,
    isModulesDecided,
    lacksModuleTier: draft.modules !== undefined && draft.modules.tier === undefined,
    canPave: floorings.length > 0,
    isFlooringDecided,
    canDefend,
    isDefenceDecided,
    isPowerDecided,
  });
  const busDirection = arrangement === 'MAIN_BUS' ? busDirectionOf(draft.logistics.busDirection) : undefined;
  const style: FactoryStyle | undefined = arrangement && (arrangement === 'MAIN_BUS' ? 'MAIN_BUS' : draft.logistics.cityBlocks && !isPartsBeside ? 'CITY_BLOCKS' : 'COMPACT');
  const chooseStyle = (next: FactoryStyle) => {
    setArrangement(next === 'MAIN_BUS' ? 'MAIN_BUS' : 'CHAIN');
    setDraft((current) => ({ ...current, logistics: { ...current.logistics, cityBlocks: next === 'CITY_BLOCKS' || undefined } }));
  };
  const hasPackBlock = goalId === PACKS || targets.some(({ itemId }) => needsPacks(itemId));
  const replacesTargets = mode === 'replace' && hasTargets && goalId !== CALCULATOR;

  const choosePower = (next: PowerSettings | undefined) => {
    setPower(next);
    setIsPowerDecided(true);
    if (!next && goalId === ONLY_POWER) setGoalId(PACKS);
  };
  const chooseModules = (modules: ModuleStrategy | undefined) => {
    setDraft((current) => ({ ...current, modules }));
    setIsModulesDecided(true);
  };
  const chooseFlooring = (flooringId: string | undefined) => {
    setDraft((current) => ({ ...current, flooringId }));
    setIsFlooringDecided(true);
  };
  const chooseDefence = (defence: DefenceSettings | undefined) => {
    setDraft((current) => ({ ...current, defence }));
    setIsDefenceDecided(true);
  };
  const draw = () => {
    if (!arrangement) return;
    onChoose({ plan: chosen, arrangement, name: name ?? '', line: canHaveLine && hasLine ? linePlans : undefined, isPartsBlock, replacesBase: base !== undefined && baseUse === 'REBUILD' });
    onClose();
  };

  return (
    <Dialog
      title={mode === 'add' ? 'Co dodać do fabryki?' : 'Schemat fabryki'}
      onClose={onClose}
      width={1560}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Anuluj
          </Button>
          <ConfirmChoices label={mode === 'add' ? 'Dodaj fabrykę' : 'Narysuj'} missing={missing} onConfirm={draw} />
        </>
      }
    >
      {tabs}
      {base && mode === 'add' && <BasePanel use={baseUse} onChange={setBaseUse} />}
      {!baseReference && mode === 'add' && isEmpty && (
        <p className={styles.startNote}>
          Masz już bazę w grze? <a href={routeHref('world')}>Wgraj swój świat</a>, a program policzy, co ona robi, i dobuduje tylko to, czego brakuje.
        </p>
      )}
      <div className={styles.schemeRow}>
        <div>
          <div id="scheme-goal" className={styles.goal}>
            <Field label="Co ma powstawać">
              <Select label="Co ma powstawać" value={goalId} options={options} onChange={setGoalId} />
            </Field>
            {goal && (
              <Field label="Ile każdego produktu na minutę">
                <NumberField label="Ile każdego produktu na minutę" value={perMinute} min={1} max={100_000} placeholder="Wpisz ilość" onChange={setPerMinute} onClear={() => setPerMinute(undefined)} />
              </Field>
            )}
            {goalId === PACKS ? (
              <>
                <PackPicker packs={packs} chosen={chosenPacks} onChange={setChosenPacks} have={(extended && have) ?? (base && packsSoFar(base, [], undefined))} />
                <SpmPicker spm={perMinute} onChange={setPerMinute} plan={chosen} isTotal={extended !== undefined} />
                {extended && extension && <ExtensionSummary extension={extension} base={extended} canUse={laboratories ?? 0} spm={perMinute} hasPacks={wanted.length > 0} hasLabs={hasLabs} />}
              </>
            ) : goalId === PARTS ? (
              <PartPicker groups={partGroups} parts={parts} onChange={setParts} minutes={fillingMinutes} onChangeMinutes={setFillingMinutes} plans={targets.length > 0 ? [chosen] : []} />
            ) : (
              <div className={styles.goalItems}>
                {(goal?.items ?? targets.map(({ itemId }) => itemId)).map((itemId) => (
                  <ItemIcon key={itemId} id={itemId} size={28} />
                ))}
              </div>
            )}
          </div>
        </div>
        <div>
          <h3 id="scheme-style" className={styles.dialogPart}>Jak ułożyć</h3>
          {isPartsBeside ? (
            <p className={styles.note}>Fabryka części stanie obok jako osobny blok z własnymi piecami. Nie weźmie płyt ani niczego innego z fabryki, która już tu jest.</p>
          ) : (
            <StylePicker
              busSide={draft.logistics.busSide}
              busDirection={draft.logistics.busDirection}
              style={style}
              onChange={chooseStyle}
            />
          )}
          {goalId === PARTS && !isPartsBeside && <p className={styles.note}>Do fabryki części lepsza jest zwarta fabryka. Main bus dla tych samych części zużył w próbach 3–4 razy więcej taśm.</p>}
        </div>
      </div>
      {arrangement && (
        <div className={styles.arrangementOptions}>
          {arrangement === 'MAIN_BUS' && (
            <>
              <BusDirectionPicker direction={draft.logistics.busDirection} smelting={draft.smelting} onChange={(direction) => setDraft((current) => turnBus(current, direction))} />
              <BusSidePicker
                side={draft.logistics.busSide}
                direction={draft.logistics.busDirection}
                onChange={(busSide) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, busSide } }))}
              />
            </>
          )}
          {style === 'CITY_BLOCKS' ? (
            <CityBlockPicker
              size={draft.logistics.cityBlockSize}
              onChange={(cityBlockSize) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, cityBlockSize } }))}
            />
          ) : (
            style && (
              <CompactnessSlider
                style={style}
                compactness={draft.logistics.compactness}
                onChange={(compactness) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, compactness } }))}
              />
            )
          )}
        </div>
      )}
      {arrangement === 'MAIN_BUS' && hasPackBlock && (
        <PackBlockPicker
          style={draft.logistics.packBlockStyle}
          direction={draft.logistics.busDirection}
          smelting={draft.smelting}
          onChange={(packBlockStyle) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, packBlockStyle } }))}
        />
      )}
      {style && (
        <FactoryNotes type={factoryTypeOf(style, hasPackBlock ? { style: draft.logistics.packBlockStyle } : undefined)} />
      )}
      {goalId !== ONLY_POWER && hasRobots(draft, index) && (
        <>
          <h3 id="scheme-robots" className={styles.dialogPart}>Sieć logistyczna</h3>
          <RobotPicker network={draft.robots} onChange={(robots) => setDraft((current) => ({ ...current, robots }))} />
        </>
      )}
      {goalId === PACKS && wanted.length > 0 && (
        <>
          <h3 id="scheme-labs" className={styles.dialogPart}>Laboratoria</h3>
          <LabPicker
            isOn={hasLabs}
            onToggle={setHasLabs}
            cycles={cycles}
            cycle={cycle}
            onChooseCycle={setChosenCycle}
            plan={chosen}
            onChange={setDraft}
            perMinute={perMinute}
          />
        </>
      )}
      {extended && goalId !== ONLY_POWER && <SparePicker base={extended} plan={ownMade} chosen={fromBase} onChange={setFromBase} />}
      {canHaveLine && (
        <PartsLinePicker isOn={hasLine} onToggle={setHasLine} groups={partGroups} parts={parts} onChange={setParts} rates={partRates} onChangeRates={setPartRates} plans={linePlans} side={draft.partsLineSide} onChangeSide={(partsLineSide) => setDraft((current) => ({ ...current, partsLineSide }))} />
      )}
      {isPartsBeside && (
        <>
          <h3 id="scheme-parts-line" className={styles.dialogPart}>Po której stronie fabryki ma stać</h3>
          <PartsLineSidePicker side={draft.partsLineSide} onChange={(partsLineSide) => setDraft((current) => ({ ...current, partsLineSide }))} />
        </>
      )}
      {goalId !== ONLY_POWER && (
        <div className={styles.schemeRow}>
          <div>
            <h3 id="scheme-assemblers" className={styles.dialogPart}>Maszyny montażowe</h3>
            <AssemblerPicker plan={draft} onChange={setDraft} />
          </div>
          <div>
            <h3 id="scheme-inserters" className={styles.dialogPart}>Najlepsze podajniki, jakie masz</h3>
            <InserterPicker
              inserterId={draft.logistics.bestInserterId}
              onChange={(bestInserterId) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, bestInserterId } }))}
            />
          </div>
        </div>
      )}
      <h3 id="scheme-belts" className={styles.dialogPart}>Jakie taśmy</h3>
      <BeltPicker
        beltId={draft.logistics.beltId}
        onChange={(beltId) => setDraft((current) => ({ ...current, logistics: { ...current.logistics, beltId } }))}
      />
      {goalId !== ONLY_POWER && (
        <>
          <h3 id="scheme-smelting" className={styles.dialogPart}>Przepalanie rudy</h3>
          {isPartsBlock ? (
            <p className={styles.note}>Piece staną w fabryce części, więc doprowadzasz do niej rudę.</p>
          ) : (
            <SmeltingPicker
              smelting={draft.smelting}
              direction={busDirection}
              isCity={style === 'CITY_BLOCKS'}
              onChange={(smelting) => setDraft((current) => moveFurnaces(current, smelting, busDirection))}
            />
          )}
          <SmeltingEquipment plan={chosen} onChange={setDraft} />
          <h3 id="scheme-modules" className={styles.dialogPart}>Moduły w maszynach</h3>
          <ModulePicker plan={chosen} isUndecided={!isModulesDecided} onChange={chooseModules} />
          <div className={styles.wideParts}>
            {floorings.length > 0 && (
              <>
                <h3 id="scheme-flooring" className={styles.dialogPart}>Podłoże pod fabryką</h3>
                <FlooringPicker plan={draft} isUndecided={!isFlooringDecided} onChange={chooseFlooring} />
                <p className={styles.note}>Trafi do blueprintu pod całą fabrykę. Liczbę sztuk pokaże okno eksportu.</p>
              </>
            )}
            {canDefend && (
              <>
                <h3 id="scheme-defence" className={styles.dialogPart}>Obrona wokół fabryki</h3>
                <DefencePicker plan={draft} isUndecided={!isDefenceDecided} onChange={chooseDefence} />
                <p className={styles.note}>Trafi do blueprintu dookoła całej fabryki. Możesz zaznaczyć kilka rodzajów. Taśmy i rury fabryki przejdą pod spodem.</p>
              </>
            )}
          </div>
        </>
      )}
      <h3 id="scheme-power" className={styles.dialogPart}>Skąd prąd</h3>
      <PowerEditor plan={plan} power={power} isUndecided={!isPowerDecided} onChange={choosePower} />
      {mode === 'add' && !isEmpty && (
        <p className={styles.note}>
          {base && !extended ? 'Nowa fabryka zastąpi na rysunku obecną bazę. Bazę przywrócisz przyciskiem Cofnij.' : 'Nowa fabryka stanie pod obecną, jako osobna grupa. To, co już narysowane, zostaje bez zmian.'}
        </p>
      )}
      {mode === 'replace' && !isEmpty && (
        <p className={styles.note}>
          Nowy schemat zastąpi cały obecny rysunek. Poprzedni przywrócisz przyciskiem Cofnij. Aby postawić kolejną fabrykę obok, użyj przycisku Dodaj.
        </p>
      )}
      {replacesTargets && <p className={styles.note}>Wybrane produkty zastąpią też cele w kalkulatorze.</p>}
    </Dialog>
  );
}
