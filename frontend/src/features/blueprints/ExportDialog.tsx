import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, Copy, Download, LoaderCircle, Redo2, TriangleAlert, Undo2 } from 'lucide-react';
import { useMemo, useState } from 'react';
import { Button, IconButton } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Checkbox, Field, Segmented, Select } from '../../components/fields';
import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { useWorldReview } from '../../hooks/useWorlds';
import { blueprintApi } from '../../services/api';
import { cx } from '../../utils/classNames';
import { useProjectStore } from '../../stores/projectStore';
import type { BlueprintPort, Edge, ExportedBlueprint, ExportedFactory, FactoryPart, FactoryStyle, OmissionReason, PoleChoice } from '../../types/blueprint';
import type { FactoryLayout } from '../../types/layout';
import type { BusDirection, BusSide, ProductionPlan } from '../../types/plan';
import type { BaseReference } from '../../types/project';
import type { RepairChanges } from '../../types/repair';
import type { Place } from '../../types/world';
import type { PartStock } from '../../utils/buildingParts';
import { PARTS_LINE } from '../../utils/groups';
import { groupPorts } from '../../utils/blueprintPorts';
import { busDirectionOf, busSideOf, moveFurnaces, needsPacks, styleOf, turnBus } from '../../utils/bus';
import { defenceOf, defencesFor } from '../../utils/defences';
import { baseNodes } from '../../utils/extension';
import { flooringOf, flooringsFor } from '../../utils/floorings';
import { downloadBlob, safeFileName } from '../../utils/files';
import { formatInteger, formatRate, plural } from '../../utils/format';
import { removeElements } from '../../utils/layoutEdit';
import { isLab } from '../../utils/research';
import { hasRobots, robotsOf } from '../../utils/robots';
import { separateFactories, type SeparateFactory } from '../../utils/separateFactories';
import { CENTRE_SIDES, centreHint, centreSide, isCentre, runsBackwards } from '../../utils/smeltingGroup';
import { ErrorBanner } from '../calculation/Messages';
import { DefencePicker } from '../defence/DefencePicker';
import { DefenceSummary } from '../defence/DefenceSummary';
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
import { RobotSupplies } from '../robots/RobotSupplies';
import { BlueprintDrawing } from './BlueprintDrawing';
import { BlueprintTest } from './BlueprintTest';
import { BesideBase, PlacedGuide } from './BesideBase';
import { BookGuide } from './BookGuide';
import { CityGuide } from './CityGuide';
import { NeededParts } from './NeededParts';
import { hasReinforcement } from './repairTexts';
import { useLaboratoryPlace } from './useLaboratoryPlace';
import { useSite } from './useSite';
import styles from './blueprints.module.css';

const WIDTH = 1560;
/** From this width of the window the settings stand beside the preview, as in the style sheet. */
const TWO_COLUMNS = 1100;
/** Settings with the gap after them, and the frames of the dialog. */
const BESIDE_PREVIEW = 530;
/** Together with the bar under it, the preview fits in the dialog without scrolling. */
const previewSize = () => ({
  width: window.innerWidth >= TWO_COLUMNS ? Math.min(WIDTH, window.innerWidth - 24) - BESIDE_PREVIEW : 820,
  height: Math.min(2000, Math.max(320, window.innerHeight - 400)),
});
const NO_RECIPES = {};
const EVERYTHING = '';
/** The big pole is for long distances: its supply area hardly reaches beyond the pole itself. */
const DEFAULT_POLE = 'medium-electric-pole';
const POLES = [DEFAULT_POLE, 'small-electric-pole', 'substation'];
const NORMAL = 'normal';

const REASONS: Record<OmissionReason, string> = {
  NEEDS_PLACE: 'miejsce zależy od złoża, wody lub gleby',
  POWER_PLANT: 'elektrownię zbuduj osobno i podłącz ją do słupów',
  NEEDS_SORTING: 'produkty wychodzą wymieszane, więc trzeba je sortować',
  ROCKET: 'silos z otoczeniem ustaw ręcznie',
  TOO_MANY_ITEMS: 'za dużo różnych składników, żeby taśmy dosięgły maszyny',
};

const EDGES: Record<Edge, string> = { WEST: 'z lewej', EAST: 'z prawej', NORTH: 'u góry', SOUTH: 'u dołu' };
const isUsual = ({ edge }: Pick<BlueprintPort, 'edge'>, isInput: boolean) => edge === (isInput ? 'NORTH' : 'SOUTH');

function Ports({ title, ports, isInput }: { title: string; ports: BlueprintPort[]; isInput: boolean }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const groups = groupPorts(ports, isInput);
  if (groups.length === 0) return null;
  return (
    <section>
      <h3>{title}</h3>
      <ol className={styles.ports}>
        {groups.map(({ itemId, perSecond, count, edge }, at) => (
          <li key={at}>
            <ItemIcon id={itemId} size={24} />
            <span>
              {index.itemName(itemId)}
              {count > 1 && <small>{`${count} ${plural(count, 'taśma', 'taśmy', 'taśm')}`}</small>}
              {!isUsual({ edge }, isInput) && <small>{EDGES[edge]}</small>}
            </span>
            <span className={styles.rate}>{formatRate(perSecond, unitOf(itemId))}</span>
          </li>
        ))}
      </ol>
    </section>
  );
}

interface SummaryProps {
  factory: ExportedFactory;
  exported: ExportedBlueprint;
  style: FactoryStyle;
  /** Whether the parts of the book are marked on the drawing. */
  showsParts: boolean;
  labs: ReturnType<typeof useLaboratoryPlace>;
  /** Changes when the blueprint has been laid out again. */
  drawnAt: number;
  onMakeParts: (parts: PartStock) => void;
  onChangeFactory: (changes: RepairChanges, blueprint?: ExportedBlueprint) => void;
}

function Summary({ factory, exported, style, showsParts, labs, drawnAt, onMakeParts, onChangeFactory }: SummaryProps) {
  const index = useGameIndex();
  const { content, ports, omissions, warnings, flooring, laboratories, defence, robots, stocks } = exported;
  const collected = [...new Set(stocks.map(({ itemId }) => itemId))].map((itemId) => {
    const chests = stocks.filter((stock) => stock.itemId === itemId);
    return { itemId, count: chests.reduce((sum, { count }) => sum + count, 0), chests: chests.length };
  });
  const hasSidePorts = ports.some((port) => !isUsual(port, port.isInput));
  const floor = flooring && index.items.get(flooring.itemId);
  const [largest] = useState(previewSize);
  const [showsReach, setShowsReach] = useState(true);
  const [marked, setMarked] = useState<{ on: ExportedBlueprint; places: readonly Place[] }>();
  /** Those of another blueprint lie somewhere else. */
  const marks = marked?.on === exported ? marked.places : undefined;
  return (
    <div className={styles.preview}>
      <BlueprintDrawing
        key={style}
        content={content}
        recipes={NO_RECIPES}
        ports={ports}
        ground={floor?.icon}
        roboports={showsReach ? robots?.roboports : undefined}
        largest={largest}
        book={showsParts ? exported.book : undefined}
        laboratories={laboratories}
        marks={marks}
        laboratoriesKey={`${drawnAt} ${labs.steps}`}
        onMoveLaboratories={(x, y) => labs.move({ x, y })}
      />
      {robots && content.drawing.length > 0 && (
        <Checkbox checked={showsReach} onChange={setShowsReach}>
          Pokaż zasięg robotów
        </Checkbox>
      )}
      {laboratories && content.drawing.length > 0 && (
        <div className={styles.moves}>
          <IconButton icon={Undo2} label="Cofnij przesunięcie laboratoriów (Ctrl+Z)" disabled={!labs.canUndo} onClick={labs.undo} />
          <IconButton icon={Redo2} label="Ponów przesunięcie laboratoriów (Ctrl+Y)" disabled={!labs.canRedo} onClick={labs.redo} />
          <p className={styles.hint}>
            Zaznaczony blok laboratoriów możesz przeciągnąć w inne miejsce, a Ctrl+Z cofa przesunięcie. Taśmy ułożą się od nowa, a na fabryce blok nie stanie.
          </p>
        </div>
      )}
      <p className={styles.hint}>
        Zajmuje {formatInteger(content.width)} × {formatInteger(content.height)} pól. {hasSidePorts ? 'Taśmy i rury wchodzą i wychodzą tam, gdzie na podglądzie stoją ikony.' : STYLES[style].ports}
      </p>
      <BlueprintTest exported={exported} factory={factory} marks={marks} onMark={(places) => setMarked(places && { on: exported, places })} onChangeFactory={onChangeFactory} />
      {flooring && floor && (
        <p className={styles.group}>
          <ItemIcon id={flooring.itemId} size={28} />
          <span>
            {formatInteger(flooring.count)}× {floor.name}
            <small>
              podłoże pod całą fabryką
              {floor.stackSize ? `, ${formatInteger(Math.ceil(flooring.count / floor.stackSize))} ${plural(Math.ceil(flooring.count / floor.stackSize), 'stos', 'stosy', 'stosów')}` : ''}
            </small>
          </span>
        </p>
      )}
      {stocks.length > 0 && (
        <section>
          <h3>Odbierz ze skrzyń</h3>
          <ul className={styles.supplies}>
            {collected.map(({ itemId, count, chests }) => (
              <li key={itemId}>
                <ItemIcon id={itemId} size={24} />
                <span>
                  do {formatInteger(count)}× {index.itemName(itemId)}
                  {chests > 1 && ` w ${chests} skrzyniach`}
                </span>
              </li>
            ))}
          </ul>
          <p className={styles.hint}>
            Każda część ma swoje skrzynie na końcu taśmy. Mieści całe stosy, więc limit może być trochę większy niż wpisany. Gdy skrzynie się napełnią, produkcja tej części staje i rusza sama, kiedy coś z nich zabierzesz.
          </p>
        </section>
      )}
      <NeededParts exported={exported} onMakeParts={onMakeParts} />
      {defence && <DefenceSummary defence={defence} />}
      {warnings.map((warning) => (
        <p key={warning} className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          {warning}
        </p>
      ))}
      {robots && <RobotSupplies robots={robots} deliversAmmo={defence?.ammo.some(({ order }) => order > 0) ?? false} />}
      <div className={styles.columns}>
        <Ports title={hasSidePorts ? 'Doprowadź' : 'Doprowadź, od lewej'} ports={ports} isInput />
        <Ports title={hasSidePorts ? 'Odbierz' : 'Odbierz, od lewej'} ports={ports} isInput={false} />
      </div>
      {omissions.length > 0 && (
        <section>
          <h3>Postaw w grze ręcznie</h3>
          <ul className={styles.omissions}>
            {omissions.map(({ nodeId, machineId, recipeId, count, reason }) => (
              <li key={nodeId} className={styles.group}>
                <MachineIcon id={machineId} size={28} />
                <span>
                  {formatInteger(count)}× {index.machineName(machineId)}
                  <small>{REASONS[reason]}</small>
                </span>
                <span>{index.recipeName(recipeId)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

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

const PARTS: Record<FactoryPart, { label: string; hint: string; suffix: string }> = {
  ALL: { label: 'Cała fabryka', hint: 'Doprowadzasz rudę. Piece i reszta fabryki są w jednym blueprincie.', suffix: '' },
  WITHOUT_SMELTING: { label: 'Bez pieców', hint: 'Doprowadzasz gotowe płyty. Piece skopiujesz osobno, wybierając „Same piece”.', suffix: ' (bez pieców)' },
  SMELTING: { label: 'Same piece', hint: 'Doprowadzasz rudę, odbierasz płyty i prowadzisz je do blueprintu bez pieców.', suffix: ' (piece)' },
};
const PART_OPTIONS = (['ALL', 'WITHOUT_SMELTING', 'SMELTING'] as const).map((value) => ({ value, label: PARTS[value].label }));

/** The same parts when the furnaces stand together beside the factory. */
const CENTRE_HINTS: Record<FactoryPart, string> = {
  ALL: 'Doprowadzasz rudę. Centrum przepalania stoi obok, a jego płyty wchodzą do fabryki taśmami.',
  WITHOUT_SMELTING: 'Doprowadzasz gotowe płyty. Centrum przepalania skopiujesz osobno, wybierając „Same piece”.',
  SMELTING: 'Samo centrum przepalania. Postaw je obok blueprintu „Bez pieców”: jego taśmy z płytami kończą się dokładnie tam, gdzie fabryka ma wejścia.',
};

const BUS_HINTS: Record<BusDirection, Record<BusSide, string>> = {
  VERTICAL: { BOTH: 'na obie strony', LEFT: 'w lewo', RIGHT: 'w prawo' },
  HORIZONTAL: { BOTH: 'na obie strony', LEFT: 'w dół', RIGHT: 'w górę' },
};
const RUNS: Record<BusDirection, [forwards: string, backwards: string]> = {
  VERTICAL: ['Z góry na dół', 'Z dołu do góry'],
  HORIZONTAL: ['Od lewej do prawej', 'Od prawej do lewej'],
};
const busHint = (side: BusSide, direction: BusDirection, isBackwards: boolean) =>
  `${RUNS[direction][isBackwards ? 1 : 0]} biegną równoległe taśmy, w grupach z przerwami. Rozdzielacze i taśmy podziemne prowadzą z nich odnogi ${BUS_HINTS[direction][side]}, do bloków produkcji.`;

const STYLES: Record<FactoryStyle, { ports: string; wait: string }> = {
  COMPACT: {
    ports: 'Wejścia są u góry, wyjścia u dołu.',
    wait: 'Szukam ciasnego ułożenia maszyn, taśm i rur.',
  },
  MAIN_BUS: {
    ports: 'Wejścia są u góry, wyjścia u dołu. Main bus możesz w grze przedłużyć w dół i dostawić obok kolejne bloki.',
    wait: 'Układam main bus i bloki produkcji obok niego.',
  },
  CITY_BLOCKS: {
    ports: 'Wejścia są u góry, wyjścia u dołu. Kolejne bloki możesz w grze dostawić z każdej strony, łącząc tory na skrzyżowaniach.',
    wait: 'Układam bloki, tory i stacje.',
  },
};

const TRANSFERS = [
  { value: 'BOOK' as const, label: 'W częściach' },
  { value: 'WHOLE' as const, label: 'W całości' },
];

/** Everything that decides how a blueprint is laid out. */
const exportKey = (factory: ExportedFactory) => ['blueprint-export', factory];

/** Name of the surface in the game, for links on its chat. */
function useSurfaceName(base: BaseReference | undefined): string {
  const review = useWorldReview(base?.worldId);
  return review.data?.surfaces.find(({ index }) => index === base?.surface)?.name ?? 'nauvis';
}

interface ExportDialogProps {
  layout: FactoryLayout;
  isBusy: boolean;
  onChangeBelts: (beltId: string) => void;
  /** The plan with another scheme of the laboratories or other modules in their beacons. */
  onArrangeLaboratories: (plan: ProductionPlan) => void;
  onMakeParts: (parts: PartStock) => void;
  onClose: () => void;
}

/** Turns the drawn factory into a blueprint to paste into the game. */
export function ExportDialog({ layout: drawn, isBusy, onChangeBelts, onArrangeLaboratories, onMakeParts, onClose }: ExportDialogProps) {
  const factories = useMemo(() => separateFactories(drawn), [drawn]);
  const present = useMemo(() => baseNodes(drawn), [drawn]);
  const isPresent = ({ nodeIds }: SeparateFactory) => [...nodeIds].some((id) => present.has(id));
  /** What already stands in the game is not what the player came for. */
  const [factoryId, setFactoryId] = useState(() => (present.size > 0 ? factories.findLast((candidate) => !isPresent(candidate))?.id : undefined) ?? EVERYTHING);
  const factory = factories.length > 1 ? factories.find(({ id }) => id === factoryId) : undefined;
  const layout = useMemo(() => (factory ? removeElements(drawn, drawn.nodes.map(({ id }) => id).filter((id) => !factory.nodeIds.has(id)), []) : drawn), [drawn, factory]);
  const index = useGameIndex();
  const { plan: saved, name, updatePlan, settings } = useProjectStore();
  const plan = { ...saved, flooringId: flooringOf(saved, index)?.id, defence: defenceOf(saved, index), robots: robotsOf(saved, index) };
  const { busSide, busDirection } = plan.logistics;
  const [poles, setPoles] = useState<PoleChoice>({});
  const [part, setPart] = useState<FactoryPart>(plan.smelting === 'SEPARATE' ? 'WITHOUT_SMELTING' : 'ALL');
  /** Follows the drawing until the player chooses. */
  const [chosenStyle, setChosenStyle] = useState<FactoryStyle>();
  const lineNodes = useMemo(() => new Set(layout.groups?.filter(({ id }) => id.startsWith(PARTS_LINE)).flatMap(({ nodeIds }) => nodeIds)), [layout]);
  /** A line of building parts is always arranged in the same way. */
  const isLineAlone = lineNodes.size > 0 && layout.nodes.every(({ id }) => lineNodes.has(id));
  const style = isLineAlone ? 'COMPACT' : (chosenStyle ?? styleOf(layout, plan.logistics));
  const drawnDirection = style === 'MAIN_BUS' ? busDirectionOf(busDirection) : undefined;
  const isCity = style === 'CITY_BLOCKS';
  const furnaceSide = isCity ? undefined : centreSide(plan.smelting, drawnDirection);
  const partName = (factory?.name ?? name) + PARTS[part].suffix;
  const [copied, setCopied] = useState<'done' | 'failed'>();
  const exportedFactory: ExportedFactory = { plan, layout, name: partName, poles: isCity ? {} : poles, part, style };
  const queries = useQueryClient();
  const exporting = useQuery({
    queryKey: exportKey(exportedFactory),
    queryFn: ({ signal }) => blueprintApi.export(plan, layout, partName, { poles: exportedFactory.poles, part, style }, signal),
    retry: false,
    gcTime: 0,
    staleTime: Infinity,
    placeholderData: keepPreviousData,
  });
  const exported = exporting.data;
  const [isWhole, setIsWhole] = useState(false);
  /** The preview still shows the factory before the last change. */
  const isStale = exporting.isPlaceholderData;
  const { base } = settings;
  const surfaceName = useSurfaceName(base);
  const site = useSite({ base, exported: isStale ? undefined : exported, exportedAt: exporting.dataUpdatedAt, name: partName, flooringId: plan.flooringId });
  const placed = site.placement?.blueprint;
  const book = isWhole ? undefined : placed ? placed.book : exported?.book?.text;
  const text = book ?? placed?.text ?? exported?.text ?? '';
  const hasBook = placed ? placed.book !== undefined : exported?.book !== undefined;
  const hasLabs = layout.nodes.some(isLab) && part !== 'SMELTING';
  const hasPackBlock = plan.targets.some(({ itemId }) => needsPacks(itemId));
  const labs = useLaboratoryPlace(hasLabs, () => setCopied(undefined));
  const [drawnAt, setDrawnAt] = useState(0);
  if (exported && !isStale && drawnAt !== exporting.dataUpdatedAt) setDrawnAt(exporting.dataUpdatedAt);
  const changeFactory = ({ reinforcement, compactness, cityBlockSize }: RepairChanges, blueprint?: ExportedBlueprint) => {
    const changes = {
      reinforcement: hasReinforcement(reinforcement) ? reinforcement : undefined,
      logistics: { ...plan.logistics, ...(isCity ? { cityBlockSize } : { compactness: compactness ?? plan.logistics.compactness }) },
    };
    // The repair has already laid it out, which takes long for a large factory.
    if (blueprint) queries.setQueryData(exportKey({ ...exportedFactory, plan: { ...plan, ...changes } }), blueprint);
    updatePlan(changes);
    setCopied(undefined);
  };
  const copy = (text: string) =>
    navigator.clipboard.writeText(text).then(
      () => setCopied('done'),
      () => setCopied('failed'),
    );

  return (
    <Dialog
      title="Fabryka jako blueprint"
      onClose={onClose}
      width={WIDTH}
      isTall
      footer={
        exported &&
        !isStale &&
        !site.isWaiting && (
          <>
            <Button
              variant="ghost"
              icon={Download}
              className={styles.back}
              onClick={() => downloadBlob(new Blob([text], { type: 'text/plain' }), `${safeFileName(partName)}.txt`)}
            >
              Pobierz plik
            </Button>
            <Button variant="primary" icon={copied === 'done' ? Check : Copy} onClick={() => void copy(text)}>
              {copied === 'done' ? 'Skopiowano' : book ? 'Kopiuj książkę blueprintów' : 'Kopiuj blueprint'}
            </Button>
          </>
        )
      }
    >
      <div className={styles.workspace}>
        <div className={styles.settings}>
          {factories.length > 1 && (
            <section className={styles.factories}>
              <h3>Co przenieść</h3>
              <Select
                label="Co przenieść"
                value={factory?.id ?? EVERYTHING}
                options={[{ value: EVERYTHING, label: present.size > 0 ? 'Wszystko, razem z obecną bazą ułożoną od nowa' : 'Wszystko z planu' }, ...factories.map((one, position) => ({ value: one.id, label: `${position + 1}. ${one.name}${isPresent(one) ? ', ułożona od nowa' : ''}` }))]}
                onChange={(id) => {
                  setFactoryId(id);
                  setCopied(undefined);
                }}
              />
            </section>
          )}
          <section className={styles.style}>
            <h3>Jak ułożyć</h3>
            {!isLineAlone && (
              <StylePicker
                brief
                busSide={busSide}
                busDirection={busDirection}
                style={style}
                onChange={(chosen) => {
                  setChosenStyle(chosen);
                  setCopied(undefined);
                }}
              />
            )}
            <p className={styles.hint}>
              {isLineAlone
                ? 'Linia części to jeden blok. Każdy rodzaj części ma w nim swoją sekcję, a skrzynie stoją wzdłuż przejścia w środku.'
                : style === 'MAIN_BUS'
                  ? busHint(busSideOf(busSide), busDirectionOf(busDirection), runsBackwards(plan.smelting, busDirectionOf(busDirection)))
                  : isCity
                    ? 'Kwadratowe bloki, a między nimi tory. Surowce wchodzą taśmami i rurami do bloków u góry, pociągi rozwożą je dalej, a gotowe rzeczy wychodzą z bloków na dole.'
                    : 'Maszyny stoją jedna przy drugiej na jak najmniejszej powierzchni, połączone krótkimi taśmami.'}
            </p>
            {style === 'MAIN_BUS' && (
              <>
                <BusDirectionPicker
                  direction={busDirection}
                  smelting={plan.smelting}
                  onChange={(chosen) => {
                    const { logistics, laboratoryPlace, smelting } = turnBus(plan, chosen);
                    updatePlan({ logistics, laboratoryPlace, smelting });
                    setCopied(undefined);
                  }}
                />
                <BusSidePicker
                  side={busSide}
                  direction={busDirection}
                  onChange={(chosen) => {
                    updatePlan({ logistics: { ...plan.logistics, busSide: chosen } });
                    setCopied(undefined);
                  }}
                />
              </>
            )}
            {style === 'CITY_BLOCKS' ? (
              <CityBlockPicker
                size={plan.logistics.cityBlockSize}
                onChange={(cityBlockSize) => {
                  updatePlan({ logistics: { ...plan.logistics, cityBlockSize } });
                  setCopied(undefined);
                }}
              />
            ) : (
              <CompactnessSlider
                style={style}
                compactness={plan.logistics.compactness}
                onChange={(compactness) => {
                  updatePlan({ logistics: { ...plan.logistics, compactness } });
                  setCopied(undefined);
                }}
              />
            )}
            {style === 'MAIN_BUS' && hasPackBlock && (
              <PackBlockPicker
                style={plan.logistics.packBlockStyle}
                direction={busDirection}
                smelting={plan.smelting}
                onChange={(packBlockStyle) => {
                  updatePlan({ logistics: { ...plan.logistics, packBlockStyle } });
                  setCopied(undefined);
                }}
              />
            )}
            {part !== 'SMELTING' && <FactoryNotes type={factoryTypeOf(style, hasPackBlock ? { style: plan.logistics.packBlockStyle } : undefined)} />}
          </section>
          {hasRobots(plan, index) && (
            <section className={styles.style}>
              <h3>Sieć logistyczna</h3>
              <RobotPicker
                brief
                network={plan.robots}
                onChange={(robots) => {
                  updatePlan({ robots });
                  setCopied(undefined);
                }}
              />
            </section>
          )}
          <div className={styles.part}>
            <Segmented
              label="Co ma być w blueprincie"
              value={part}
              options={PART_OPTIONS}
              onChange={(chosen) => {
                setPart(chosen);
                setCopied(undefined);
              }}
            />
            <p className={styles.hint}>{isCentre(plan.smelting) && !isCity ? CENTRE_HINTS[part] : PARTS[part].hint}</p>
            {!isCity && plan.smelting !== 'SEPARATE' && part !== 'WITHOUT_SMELTING' && (
              <Field label="Gdzie mają stać piece">
                <Segmented
                  label="Gdzie mają stać piece"
                  value={furnaceSide ?? 'INCLUDED'}
                  options={[{ value: 'INCLUDED', label: 'W fabryce' }, ...CENTRE_SIDES]}
                  onChange={(chosen) => {
                    const { smelting, laboratoryPlace } = moveFurnaces(plan, chosen, drawnDirection);
                    updatePlan({ smelting, laboratoryPlace });
                    setCopied(undefined);
                  }}
                />
                {furnaceSide && <p className={styles.hint}>{centreHint(furnaceSide, drawnDirection)}</p>}
              </Field>
            )}
      </div>
          <DrawnBelts
            layout={layout}
            isBusy={isBusy}
            onChange={(beltId) => {
              onChangeBelts(beltId);
              setCopied(undefined);
            }}
          />
          {isCity ? (
            <p className={styles.hint}>Słupy dobiera program: średnie w blokach i duże wzdłuż torów.</p>
          ) : (
            <PoleFields
              poles={poles}
              onChange={(chosen) => {
                setPoles(chosen);
                setCopied(undefined);
              }}
            />
          )}
          {hasLabs && (
            <>
              <section className={styles.style}>
                <h3>Jak ułożyć laboratoria</h3>
                <LabSchemePicker
                  plan={plan}
                  onChange={(chosen) => {
                    onArrangeLaboratories(chosen);
                    setCopied(undefined);
                  }}
                />
              </section>
              {!isCity && (
                <section className={styles.style}>
                  <h3>Gdzie mają stać laboratoria</h3>
                  <LabPlacePicker place={plan.laboratoryPlace} onChange={labs.move} />
                </section>
              )}
            </>
          )}
          {lineNodes.size > 0 && !isLineAlone && part !== 'SMELTING' && (
            <section className={styles.style}>
              <h3>Po której stronie fabryki ma stać linia części</h3>
              <PartsLineSidePicker
                side={plan.partsLineSide}
                onChange={(partsLineSide) => {
                  updatePlan({ partsLineSide });
                  setCopied(undefined);
                }}
              />
            </section>
          )}
          {flooringsFor(plan, index).length > 0 && (
            <section className={styles.style}>
              <h3>Podłoże pod fabryką</h3>
              <FlooringPicker
                plan={plan}
                onChange={(flooringId) => {
                  updatePlan({ flooringId });
                  setCopied(undefined);
                }}
              />
            </section>
          )}
          {defencesFor(plan, index).length > 0 && (
            <section className={styles.style}>
              <h3>Obrona wokół fabryki</h3>
              <DefencePicker
                plan={plan}
                onChange={(defence) => {
                  updatePlan({ defence });
                  setCopied(undefined);
                }}
              />
            </section>
          )}
        </div>
        <div className={styles.result}>
          {exporting.isFetching && (
            <p className={styles.waiting} role="status">
              <LoaderCircle size={22} aria-hidden />
              <span>
                {STYLES[style].wait}
                <small>Duża fabryka może zająć nawet półtorej minuty, a z największą kompaktowością jeszcze dłużej.</small>
              </span>
            </p>
          )}
          {exporting.error && <ErrorBanner error={exporting.error} />}
          {exported && (
            <div className={cx(isStale && styles.stale)} inert={isStale}>
              <p className={styles.steps}>
                {!book && !placed && 'Skopiuj blueprint, a w Factorio kliknij ikonę importu tekstu (Import string) na pasku skrótów u dołu ekranu i wklej go. '}
                Układ na
                siatce dobiera program, więc wygląda inaczej niż schemat w planerze. Maszyny mają już ustawione receptury. {isCity
                  ? 'Jest ich o 15–50% więcej, niż wymaga plan, bo miasto musi najpierw zapełnić skrzynie na stacjach. '
                  : 'Tam, gdzie plan zajmuje je cały czas, jest ich o około 5% więcej, żeby fabryka szybciej się rozpędziła. '}
                Piece w grze nie mają
                takiego ustawienia: same zaczną wytapiać to, co przywiezie taśma.
              </p>
              {base && site.isPossible && <BesideBase base={base} site={site} surfaceName={surfaceName} />}
              {placed && !hasBook && <PlacedGuide parts={1} />}
              {hasBook && (
                <div className={styles.part}>
                  <Segmented
                    label="Jak przenieść do gry"
                    value={isWhole ? 'WHOLE' : 'BOOK'}
                    options={TRANSFERS}
                    onChange={(chosen) => {
                      setIsWhole(chosen === 'WHOLE');
                      setCopied(undefined);
                    }}
                  />
                  {isWhole ? (
                    <p className={styles.hint}>
                      Factorio stawia budynki tylko tam, gdzie teren jest odkryty i właśnie widoczny, na przykład przez radar. Tak duży blueprint może się więc nie wkleić.
                    </p>
                  ) : placed ? (
                    <PlacedGuide parts={placed.parts.length} />
                  ) : (
                    exported.book && <BookGuide book={exported.book} />
                  )}
                </div>
              )}
              {isCity && <CityGuide />}
              {exported.copies > 1 && (
                <p className={styles.steps}>
                  <strong>
                    {book ? `Wklej wszystkie części ${exported.copies} razy. Każdą kolejną fabrykę zacznij od części 1 na wolnym kwadracie obok poprzedniej.` : `Wklej ten blueprint ${exported.copies} razy, jeden obok drugiego.`}
                  </strong>{' '}
                  Cała fabryka nie zmieści się w jednym, więc podzieliłem ją na {exported.copies} {plural(exported.copies, 'taką samą część', 'takie same części', 'takich samych części')}. Liczby
                  niżej dotyczą jednej z nich.
                </p>
              )}
              {hasLabs && (
                <p className={styles.steps}>
                  {isCity ? 'Pakiety przyjeżdżają do laboratoriów pociągami. ' : ''}
                  {isCity ? 'Na miejscu jadą' : 'Pakiety jadą do laboratoriów'} wspólnymi taśmami, po dwa rodzaje na taśmie, każdy na swoim pasie. Blueprint nie
                  zapamiętuje badania, więc technologię wybierz w grze (klawisz T). Możesz ją zmieniać bez przebudowy.
                </p>
              )}
              {copied === 'failed' && <p role="alert">Przeglądarka nie pozwoliła na kopiowanie. Pobierz plik i skopiuj jego treść.</p>}
              <Summary factory={exportedFactory} onChangeFactory={changeFactory} exported={exported} style={style} showsParts={!isWhole && !placed} labs={labs} drawnAt={drawnAt} onMakeParts={onMakeParts} />
            </div>
          )}
        </div>
      </div>
    </Dialog>
  );
}
