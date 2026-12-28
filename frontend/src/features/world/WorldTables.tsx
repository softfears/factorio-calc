import { useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { SearchField, Segmented } from '../../components/fields';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import table from '../../components/table.module.css';
import { useGameIndex } from '../../hooks/useGameData';
import type { ItemFlow, OreField, ProductionGroup, SurfaceReview, WorldPower } from '../../types/world';
import { cx } from '../../utils/classNames';
import { formatDuration, formatEnergy, formatInteger, formatNumber, formatPercent, formatPower } from '../../utils/format';
import { BuildingIcon } from './BuildingIcon';
import { buildingName } from './findingTexts';
import styles from './world.module.css';
import { STATE_ORDER, STATES } from './worldMapView';

type Tab = 'groups' | 'items' | 'ores' | 'power';

const TABS: { value: Tab; label: string }[] = [
  { value: 'groups', label: 'Produkcja' },
  { value: 'items', label: 'Przedmioty' },
  { value: 'ores', label: 'Złoża' },
  { value: 'power', label: 'Prąd' },
];
const FIRST_ROWS = 15;

interface Column<T> {
  name: string;
  /** Explains the column when pointed at. */
  hint?: string;
  isNumber?: boolean;
  value: (row: T) => ReactNode;
}

function Table<T>({ rows, columns, keyOf }: { rows: T[]; columns: Column<T>[]; keyOf: (row: T, position: number) => string }) {
  const [all, setAll] = useState(false);
  const shown = all ? rows : rows.slice(0, FIRST_ROWS);
  return (
    <div className={table.scroll}>
      <table className={table.table}>
        <thead>
          <tr>
            {columns.map(({ name, hint, isNumber }) => (
              <th key={name} title={hint} className={cx(isNumber && table.number)}>
                {name}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {shown.map((row, position) => (
            <tr key={keyOf(row, position)}>
              {columns.map(({ name, isNumber, value }) => (
                <td key={name} className={cx(isNumber && table.number)}>
                  {value(row)}
                </td>
              ))}
            </tr>
          ))}
        </tbody>
      </table>
      {rows.length === 0 && <p className={styles.muted}>Nie ma tu nic do pokazania.</p>}
      {rows.length > FIRST_ROWS && (
        <Button variant="ghost" onClick={() => setAll(!all)}>
          {all ? 'Pokaż mniej' : `Pokaż wszystkie (${rows.length})`}
        </Button>
      )}
    </div>
  );
}

/** How a group of machines spends its time, in the colours of the map. */
function TimeBar({ group }: { group: ProductionGroup }) {
  const parts = STATE_ORDER.filter((state) => group[state] >= 0.005);
  const text = parts.map((state) => `${STATES[state].label.toLowerCase()} ${formatPercent(group[state])}`).join(', ');
  return (
    <span className={styles.timeBar} role="img" aria-label={text} title={text}>
      {parts.map((state) => (
        <span key={state} style={{ flexGrow: group[state], background: STATES[state].color }} />
      ))}
    </span>
  );
}

const rate = (value: number) => (value > 0 ? `${formatNumber(value)}/min` : <span className={styles.muted}>0</span>);

function Groups({ groups }: { groups: ProductionGroup[] }) {
  const index = useGameIndex();
  return (
    <Table
      rows={groups}
      keyOf={({ recipeId }, position) => recipeId ?? `none-${position}`}
      columns={[
        {
          name: 'Co robi',
          value: ({ recipeId, machines }) => (
            <span className={table.name}>
              {recipeId ? <RecipeIcon id={recipeId} size={28} /> : machines[0] && <BuildingIcon id={machines[0].id} size={28} />}
              {recipeId ? index.recipeName(recipeId) : 'Bez receptury'}
            </span>
          ),
        },
        { name: 'Maszyny', value: ({ machines }) => machines.map(({ id, count }) => `${formatInteger(count)} × ${buildingName(index, id)}`).join(', ') },
        { name: 'Czas maszyn', value: (group) => <TimeBar group={group} /> },
        { name: 'Praca', isNumber: true, value: ({ working }) => formatPercent(working) },
        {
          name: 'Na co czeka',
          value: ({ missing }) =>
            missing.slice(0, 2).map(({ itemId, share }) => (
              <span key={itemId} className={styles.waiting}>
                <ItemIcon id={itemId} size={20} /> {index.itemName(itemId)} ({formatPercent(share)})
              </span>
            )),
        },
      ]}
    />
  );
}

function Items({ items }: { items: ItemFlow[] }) {
  const index = useGameIndex();
  const [search, setSearch] = useState('');
  const phrase = search.trim().toLowerCase();
  return (
    <>
      <SearchField className={styles.search} value={search} onChange={setSearch} placeholder="Szukaj przedmiotu" />
      <Table
        rows={items.filter(({ itemId }) => index.itemName(itemId).toLowerCase().includes(phrase))}
        keyOf={({ itemId }) => itemId}
        columns={[
          {
            name: 'Przedmiot',
            value: ({ itemId }) => (
              <span className={table.name}>
                <ItemIcon id={itemId} size={28} />
                {index.itemName(itemId)}
              </span>
            ),
          },
          { name: 'Powstaje', isNumber: true, hint: 'W obserwowanym czasie', value: ({ made }) => rate(made) },
          { name: 'Zużywane', isNumber: true, hint: 'W obserwowanym czasie', value: ({ used }) => rate(used) },
          { name: 'Możliwa produkcja', isNumber: true, hint: 'Gdyby wszystkie maszyny pracowały bez przerwy', value: ({ capacity }) => rate(capacity) },
          { name: 'Możliwe zużycie', isNumber: true, hint: 'Gdyby wszyscy odbiorcy pracowali bez przerwy', value: ({ demand }) => rate(demand) },
          { name: 'Ostatnia godzina', isNumber: true, hint: 'Średnia produkcja z godziny gry przed zapisem', value: ({ hourMade }) => rate(hourMade) },
        ]}
      />
    </>
  );
}

function Ores({ ores }: { ores: OreField[] }) {
  const index = useGameIndex();
  return (
    <Table
      rows={ores}
      keyOf={({ recipeId, place }) => `${recipeId}/${place.x}/${place.y}`}
      columns={[
        {
          name: 'Złoże',
          value: ({ recipeId, place }) => (
            <span className={table.name}>
              <RecipeIcon id={recipeId} size={28} />
              <span>
                {index.itemName(index.recipes.get(recipeId)?.products[0]?.item ?? recipeId)}
                <span className={table.sub}>
                  {' '}
                  x {formatInteger(place.x)}, y {formatInteger(place.y)}
                </span>
              </span>
            </span>
          ),
        },
        { name: 'Wiertnice', isNumber: true, value: ({ drills }) => formatInteger(drills) },
        {
          name: 'Zostało',
          isNumber: true,
          value: ({ left, yieldPercent }) => (yieldPercent === undefined ? formatInteger(left) : `wydajność ${formatInteger(yieldPercent)}%`),
        },
        { name: 'Wydobycie', isNumber: true, value: ({ minedPerMinute }) => rate(minedPerMinute) },
        {
          name: 'Starczy na',
          isNumber: true,
          hint: 'Przy obecnym wydobyciu',
          value: ({ hoursLeft, yieldPercent }) =>
            hoursLeft === undefined ? (
              <span className={styles.muted}>{yieldPercent === undefined ? 'nikt nie kopie' : 'bez końca'}</span>
            ) : hoursLeft >= 100 ? (
              'ponad 100 h'
            ) : (
              formatDuration(hoursLeft * 3600)
            ),
        },
      ]}
    />
  );
}

function PowerPart({ power }: { power: WorldPower }) {
  const index = useGameIndex();
  const { usedWatts, capacityWatts, satisfaction, sources, accumulatorJoules, chargeJoules } = power;
  return (
    <div className={styles.power}>
      <p>
        Fabryka bierze średnio <strong>{formatPower(usedWatts)}</strong>, a elektrownie mogą dać <strong>{formatPower(capacityWatts)}</strong>.
        {satisfaction < 1 && ` Gdy prądu brakuje, maszyny dostają ${formatPercent(satisfaction)} tego, czego potrzebują.`}
      </p>
      {capacityWatts > 0 && <Meter share={usedWatts / capacityWatts} label="Obciążenie elektrowni" />}
      <ul className={styles.chips}>
        {sources.map(({ id, count }) => (
          <li key={id}>
            <BuildingIcon id={id} size={24} /> {formatInteger(count)} × {buildingName(index, id)}
          </li>
        ))}
      </ul>
      {accumulatorJoules > 0 && (
        <p>
          Akumulatory: {formatEnergy(chargeJoules)} z {formatEnergy(accumulatorJoules)}.
        </p>
      )}
    </div>
  );
}

/** Everything that was measured, for those who want to check the findings. */
export function WorldTables({ surface }: { surface: SurfaceReview }) {
  const [tab, setTab] = useState<Tab>('groups');
  return (
    <div className={styles.tables}>
      <Segmented label="Dane fabryki" value={tab} options={TABS} onChange={setTab} />
      {tab === 'groups' && <Groups groups={surface.groups} />}
      {tab === 'items' && <Items items={surface.items} />}
      {tab === 'ores' && <Ores ores={surface.ores} />}
      {tab === 'power' && <PowerPart power={surface.power} />}
    </div>
  );
}
