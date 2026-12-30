import { GameIcon, ItemIcon } from '../../components/GameIcon';
import table from '../../components/table.module.css';
import { useGameIndex } from '../../hooks/useGameData';
import type { Effect, GameDataset, IconPosition, Ingredient } from '../../types/gameData';
import { formatNumber, formatPower, formatSignedPercent } from '../../utils/format';
import { SCIENCE_PACK_IDS } from '../../utils/sciencePacks';
import type { GameTable } from './guideTypes';
import styles from './guide.module.css';

const EFFECTS: Record<Effect, string> = { speed: 'prędkość', productivity: 'produktywność', consumption: 'pobór prądu', quality: 'szansa na jakość' };
const TICKS_PER_SECOND = 60;

interface Row {
  id: string;
  name: string;
  icon?: IconPosition;
  cells: React.ReactNode[];
}

function Named({ head, rows }: { head: string[]; rows: Row[] }) {
  return (
    <div className={styles.scroll}>
      <table className={table.table}>
        <thead>
          <tr>
            {head.map((title) => (
              <th key={title}>{title}</th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map(({ id, name, icon, cells }) => (
            <tr key={id}>
              <th scope="row">
                <span className={table.name}>
                  <GameIcon icon={icon} name={name} />
                  {name}
                </span>
              </th>
              {cells.map((cell, at) => (
                <td key={head[at + 1]}>{cell}</td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

/** Items with their amounts, e.g. what a recipe takes. */
export function Amounts({ entries }: { entries: Ingredient[] }) {
  const index = useGameIndex();
  return (
    <span className={styles.amounts}>
      {entries.map(({ item, amount }) => (
        <span key={item} title={index.itemName(item)}>
          <ItemIcon id={item} size={22} />
          {formatNumber(amount)} {index.itemName(item)}
        </span>
      ))}
    </span>
  );
}

/** A square of tiles, given by the distance from its middle to its edge. */
const square = (distance: number) => `${formatNumber(distance * 2)} × ${formatNumber(distance * 2)}`;

const tiles = (count: number | undefined) => (count === undefined ? '–' : formatNumber(count));

function Belts({ dataset: { belts } }: { dataset: GameDataset }) {
  return (
    <Named
      head={['Taśma', 'Na sekundę', 'Na minutę', 'Jeden pas na sekundę', 'Pól pod ziemią']}
      rows={belts.map(({ id, name, icon, itemsPerSecond, undergroundDistance }) => ({
        id,
        name,
        icon,
        cells: [
          formatNumber(itemsPerSecond),
          formatNumber(itemsPerSecond * 60),
          formatNumber(itemsPerSecond / 2),
          tiles(undergroundDistance === undefined ? undefined : undergroundDistance - 1),
        ],
      }))}
    />
  );
}

function Inserters({ dataset: { inserters, inserterCapacityLevels } }: { dataset: GameDataset }) {
  const [first] = inserterCapacityLevels;
  const last = inserterCapacityLevels.at(-1);
  return (
    <Named
      head={['Podajnik', 'Sztuk na sekundę na początku', 'Po wszystkich badaniach']}
      rows={inserters.map(({ id, name, icon, cycleTicks, bulk, stackSizeBonus = 0 }) => {
        const rate = (level: typeof first) => (level ? formatNumber((((bulk ? level.bulkHand : level.hand) + stackSizeBonus) * TICKS_PER_SECOND) / cycleTicks) : '–');
        return { id, name, icon, cells: [rate(first), rate(last)] };
      })}
    />
  );
}

function Packs() {
  const index = useGameIndex();
  const rows = SCIENCE_PACK_IDS.flatMap((id): Row[] => {
    const recipe = index.recipes.get(id) ?? index.recipesProducing(id).find(({ kind }) => kind === 'CRAFTING' || kind === 'ROCKET_LAUNCH');
    const amount = recipe?.products.find(({ item }) => item === id)?.amount;
    if (!recipe || !amount) return [];
    return [
      {
        id,
        name: index.itemName(id),
        icon: index.items.get(id)?.icon,
        cells: [<Amounts key="in" entries={recipe.ingredients} />, `${formatNumber(amount)} szt. w ${formatNumber(recipe.seconds)} s`],
      },
    ];
  });
  return <Named head={['Pakiet', 'Składniki', 'Jedna partia']} rows={rows} />;
}

function Poles({ dataset: { electricPoles } }: { dataset: GameDataset }) {
  return (
    <Named
      head={['Słup', 'Zasila pola', 'Zasięg przewodu']}
      rows={electricPoles.map(({ id, name, icon, supplyDistance, wireReach }) => ({
        id,
        name,
        icon,
        cells: [square(supplyDistance), tiles(wireReach)],
      }))}
    />
  );
}

function Modules({ dataset: { modules } }: { dataset: GameDataset }) {
  return (
    <Named
      head={['Moduł', 'Działanie']}
      rows={modules.map(({ id, name, icon, effects }) => ({
        id,
        name,
        icon,
        cells: [
          Object.entries(effects)
            .map(([effect, value]) => `${EFFECTS[effect as Effect]} ${formatSignedPercent(value)}`)
            .join(', '),
        ],
      }))}
    />
  );
}

function Turrets({ dataset: { defences } }: { dataset: GameDataset }) {
  const index = useGameIndex();
  return (
    <Named
      head={['Wieżyczka', 'Zasięg', 'Czego potrzebuje']}
      rows={defences
        .filter(({ kind }) => kind === 'TURRET')
        .map(({ id, name, icon, range, ammoId, fluidId, electric }) => ({
          id,
          name,
          icon,
          cells: [tiles(range), [ammoId && index.itemName(ammoId), fluidId && index.itemName(fluidId), electric && 'prąd'].filter(Boolean).join(', ')],
        }))}
    />
  );
}

function PowerSources({ dataset: { powerSources, accumulator } }: { dataset: GameDataset }) {
  return (
    <>
      <dl className={styles.terms}>
        {powerSources.map(({ id, name, description }) => (
          <div key={id}>
            <dt>{name}</dt>
            <dd>{description}</dd>
          </div>
        ))}
      </dl>
      {accumulator && (
        <p className={styles.after}>Jeden akumulator mieści {formatNumber(accumulator.capacityJoules / 1e6)} MJ i oddaje najwyżej {formatPower(accumulator.maximumWatts)}.</p>
      )}
    </>
  );
}

const TABLES: Record<GameTable, (props: { dataset: GameDataset }) => React.ReactNode> = {
  belts: Belts,
  inserters: Inserters,
  packs: Packs,
  poles: Poles,
  modules: Modules,
  turrets: Turrets,
  power: PowerSources,
};

export function GameDataTable({ table: name }: { table: GameTable }) {
  const { dataset } = useGameIndex();
  const Table = TABLES[name];
  return <Table dataset={dataset} />;
}
