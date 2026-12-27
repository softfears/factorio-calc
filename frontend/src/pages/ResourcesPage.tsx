import { X } from 'lucide-react';
import { useState } from 'react';
import { IconButton } from '../components/Button';
import { SearchField, Segmented } from '../components/fields';
import { ItemIcon, RecipeIcon } from '../components/GameIcon';
import { EmptyState } from '../components/Section';
import table from '../components/table.module.css';
import { AddTargetButton } from '../features/calculation/TargetsEditor';
import calculation from '../features/calculation/calculation.module.css';
import { ErrorBanner } from '../features/calculation/Messages';
import { ItemSupply } from '../features/recipes/ItemSupply';
import { useCalculation } from '../hooks/useCalculation';
import { useGameIndex } from '../hooks/useGameData';
import { useUnitOf } from '../hooks/useUnitOf';
import { useSelection } from '../hooks/useRoute';
import type { CalculationResult, Flow, ItemBalance } from '../types/calculation';
import { cx } from '../utils/classNames';
import { formatInteger, formatNumber, formatRate } from '../utils/format';
import page from './page.module.css';

type Filter = 'all' | 'raw' | 'intermediate' | 'target' | 'fluid';

const FILTERS: { value: Filter; label: string }[] = [
  { value: 'all', label: 'Wszystkie' },
  { value: 'raw', label: 'Surowce' },
  { value: 'intermediate', label: 'Półprodukty' },
  { value: 'target', label: 'Produkty' },
  { value: 'fluid', label: 'Ciecze' },
];

const FLOW_ENDS: Record<Flow['role'], string> = {
  INGREDIENT: '',
  FUEL: 'paliwo',
  TARGET: 'Cel produkcji',
  SURPLUS: 'Nadwyżka bez odbiorcy',
};

function FlowList({ title, flows, end }: { title: string; flows: Flow[]; end: 'sourceRecipeId' | 'targetRecipeId' }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  if (flows.length === 0) return null;
  return (
    <div className={page.part}>
      <h3 className={calculation.partTitle}>{title}</h3>
      {flows.map((flow) => {
        const recipeId = flow[end];
        const outside = end === 'sourceRecipeId' ? 'Dostawa z zewnątrz' : FLOW_ENDS[flow.role];
        return (
          <div key={`${recipeId ?? ''}-${flow.role}`} className={calculation.amount}>
            {recipeId && <RecipeIcon id={recipeId} size={20} />}
            <span>
              {recipeId ? index.recipeName(recipeId) : outside}
              {recipeId && flow.role === 'FUEL' && end === 'targetRecipeId' && <span className={table.sub}> (paliwo)</span>}
            </span>
            <span>{formatRate(flow.perSecond, unitOf(flow.itemId))}</span>
          </div>
        );
      })}
    </div>
  );
}

/** One line for each end of the flow, largest first. */
function mergeFlows(flows: Flow[], keyOf: (flow: Flow) => string): Flow[] {
  const merged = new Map<string, Flow>();
  for (const flow of flows) {
    const known = merged.get(keyOf(flow));
    merged.set(keyOf(flow), { ...flow, perSecond: flow.perSecond + (known?.perSecond ?? 0) });
  }
  return [...merged.values()].sort((a, b) => b.perSecond - a.perSecond);
}

function ItemInspector({ item, result, onClose }: { item: ItemBalance; result: CalculationResult; onClose: () => void }) {
  const index = useGameIndex();
  const flows = result.flows.filter((flow) => flow.itemId === item.itemId);
  const { transport } = item;
  return (
    <div className={calculation.inspector}>
      <header className={calculation.head}>
        <ItemIcon id={item.itemId} size={40} />
        <h2 className={calculation.headName}>{index.itemName(item.itemId)}</h2>
        <IconButton icon={X} label="Zamknij szczegóły" onClick={onClose} />
      </header>
      <FlowList title="Skąd" flows={mergeFlows(flows, (flow) => flow.sourceRecipeId ?? '')} end="sourceRecipeId" />
      <FlowList title="Dokąd" flows={mergeFlows(flows, (flow) => `${flow.targetRecipeId ?? ''}/${flow.role}`)} end="targetRecipeId" />
      {transport.kind !== 'WIRE' && (
        <div className={page.part}>
          <h3 className={calculation.partTitle}>Transport</h3>
          <p>
            {formatInteger(transport.built)} ×{' '}
            {transport.beltId ? index.belts.get(transport.beltId)?.name : 'rurociąg'}
            <span className={table.sub}> (teoretycznie {formatNumber(transport.required)})</span>
          </p>
        </div>
      )}
      {index.recipesProducing(item.itemId).length > 0 && (
        <div>
          <h3 className={calculation.partTitle}>Źródło w planie</h3>
          <ItemSupply itemId={item.itemId} />
        </div>
      )}
    </div>
  );
}

export function ResourcesPage() {
  const index = useGameIndex();
  const { result, error, isUpdating, isPlanned } = useCalculation();
  const unitOf = useUnitOf();
  const [filter, setFilter] = useState<Filter>('all');
  const [search, setSearch] = useState('');
  const [selectedId, setSelectedId] = useSelection('resources');

  const matches: Record<Filter, (item: ItemBalance) => boolean> = {
    all: () => true,
    raw: (item) => item.raw,
    intermediate: (item) => !item.raw && item.demanded === 0,
    target: (item) => item.demanded > 0,
    fluid: (item) => index.isFluid(item.itemId),
  };
  const phrase = search.trim().toLowerCase();
  const items =
    result?.items.filter(
      (item) => matches[filter](item) && index.itemName(item.itemId).toLowerCase().includes(phrase),
    ) ?? [];
  const selected = result?.items.find((item) => item.itemId === selectedId);
  const rate = (value: number, { itemId }: ItemBalance) => (value > 0 ? formatRate(value, unitOf(itemId)) : '');

  return (
    <div className={cx(page.panes, selected ? page.inspectorOnly : page.single)}>
      <div className={page.main}>
        {!isPlanned && (
          <EmptyState title="Brak zasobów do pokazania" action={<AddTargetButton variant="primary" />}>
            Lista powstaje z łańcucha produkcji. Dodaj produkt, aby zobaczyć wszystkie surowce i półprodukty.
          </EmptyState>
        )}
        {error && <ErrorBanner error={error} />}
        {result && (
          <>
            <div className={page.toolbar}>
              <SearchField className={page.grow} value={search} onChange={setSearch} placeholder="Szukaj zasobu" />
              <Segmented label="Rodzaj zasobów" value={filter} options={FILTERS} onChange={setFilter} />
            </div>
            <div className={cx(table.scroll, isUpdating && page.updating)}>
              <table className={table.table}>
                <thead>
                  <tr>
                    <th>Zasób</th>
                    <th className={table.number}>Produkcja</th>
                    <th className={table.number}>Z zewnątrz</th>
                    <th className={table.number}>Zużycie</th>
                    <th className={table.number}>Cel</th>
                    <th className={table.number}>Bilans</th>
                    <th className={table.number}>Taśmy lub rury</th>
                  </tr>
                </thead>
                <tbody>
                  {items.map((item) => (
                    <tr
                      key={item.itemId}
                      className={cx(table.clickable, item.itemId === selectedId && table.selected)}
                      onClick={() => setSelectedId(item.itemId)}
                    >
                      <td>
                        <button type="button" className={table.name} aria-pressed={item.itemId === selectedId}>
                          <ItemIcon id={item.itemId} size={28} />
                          {index.itemName(item.itemId)}
                        </button>
                      </td>
                      <td className={table.number}>{rate(item.produced, item)}</td>
                      <td className={table.number}>{rate(item.imported, item)}</td>
                      <td className={table.number}>{rate(item.consumed, item)}</td>
                      <td className={cx(table.number, table.strong)}>{rate(item.demanded, item)}</td>
                      <td className={table.number}>
                        {item.surplus > 0 ? `+${formatRate(item.surplus, unitOf(item.itemId))}` : <span className={table.muted}>0</span>}
                      </td>
                      <td className={table.number}>{item.transport.kind === 'WIRE' ? '' : formatNumber(item.transport.required)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {items.length === 0 && <p className={page.lead}>Nic nie pasuje do wybranych filtrów.</p>}
            </div>
          </>
        )}
      </div>
      {selected && result && (
        <aside className={page.inspector}>
          <ItemInspector item={selected} result={result} onClose={() => setSelectedId(undefined)} />
        </aside>
      )}
    </div>
  );
}
