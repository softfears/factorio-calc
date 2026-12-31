import { Redo2, TriangleAlert, Undo2 } from 'lucide-react';
import { useState } from 'react';
import { IconButton } from '../../components/Button';
import { Checkbox } from '../../components/fields';
import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { BlueprintPort, Edge, ExportedBlueprint, ExportedFactory, FactoryStyle, OmissionReason } from '../../types/blueprint';
import type { RepairChanges } from '../../types/repair';
import type { Place } from '../../types/world';
import type { PartStock } from '../../utils/buildingParts';
import { groupPorts } from '../../utils/blueprintPorts';
import { formatInteger, formatRate, plural } from '../../utils/format';
import { DefenceSummary } from '../defence/DefenceSummary';
import { RobotSupplies } from '../robots/RobotSupplies';
import { BlueprintDrawing } from './BlueprintDrawing';
import { BlueprintTest } from './BlueprintTest';
import { NeededParts } from './NeededParts';
import { useLaboratoryPlace } from './useLaboratoryPlace';
import { STYLES } from './exportTexts';
import styles from './blueprints.module.css';

/** Width of the whole dialog. */
export const DIALOG_WIDTH = 1560;
/** From this width of the window the settings stand beside the preview, as in the style sheet. */
const TWO_COLUMNS = 1100;
/** Settings with the gap after them, and the frames of the dialog. */
const BESIDE_PREVIEW = 530;
/** Together with the bar under it, the preview fits in the dialog without scrolling. */
const previewSize = () => ({
  width: window.innerWidth >= TWO_COLUMNS ? Math.min(DIALOG_WIDTH, window.innerWidth - 24) - BESIDE_PREVIEW : 820,
  height: Math.min(2000, Math.max(320, window.innerHeight - 400)),
});
const NO_RECIPES = {};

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

interface ExportSummaryProps {
  includesPlant: boolean;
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

/** The laid out factory: how it looks, how it did in the game, and what it needs. */
export function ExportSummary({ includesPlant, factory, exported, style, showsParts, labs, drawnAt, onMakeParts, onChangeFactory }: ExportSummaryProps) {
  const index = useGameIndex();
  const { content, ports, warnings, flooring, laboratories, defence, robots, stocks } = exported;
  const omissions = exported.omissions.filter(({ reason }) => !includesPlant || reason !== 'POWER_PLANT');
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
