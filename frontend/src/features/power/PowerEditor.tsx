import { Plug } from 'lucide-react';
import { Checkbox, Field, NumberField, Select } from '../../components/fields';
import { MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { PowerSource } from '../../types/gameData';
import type { PowerSettings, ProductionPlan } from '../../types/plan';
import { formatEnergy } from '../../utils/format';
import { localFuel, recipeWorks } from '../../utils/plan';
import styles from './power.module.css';

const FIRST_CHOICE: Omit<PowerSettings, 'sourceId'> = { coverFactory: true, extraMegawatts: 0, groupedReactors: true };

/** The machine that best tells this source from the others: its reactor, or what makes its heat or steam. */
export function SourceIcon({ source, size = 32 }: { source: PowerSource; size?: number }) {
  const index = useGameIndex();
  if (source.reactor) return <MachineIcon id={source.reactor} size={size} />;
  const { heat, steam, electricity } = source.recipes;
  const recipe = index.recipes.get(heat ?? steam ?? electricity ?? '');
  if (!recipe) return <Plug size={size} aria-hidden />;
  const machine = recipe.kind === 'CRAFTING' ? undefined : index.machinesFor(recipe)[0];
  return machine ? <MachineIcon id={machine.id} size={size} /> : <RecipeIcon id={recipe.id} size={size} />;
}

function FuelSelect({ plan, category, power, onChange }: {
  plan: ProductionPlan;
  category: string;
  power: PowerSettings;
  onChange: (power: PowerSettings) => void;
}) {
  const index = useGameIndex();
  const usual = localFuel(plan, index, category);
  const fuels = index.dataset.items
    .filter((item) => item.fuel?.categories.includes(category))
    .sort((a, b) => Number(b.id === usual) - Number(a.id === usual) || (a.fuel?.energyJoules ?? 0) - (b.fuel?.energyJoules ?? 0));
  return (
    <Field label="Paliwo elektrowni">
      <Select
        label="Paliwo elektrowni"
        value={power.fuelItemId ?? usual ?? ''}
        options={fuels.map(({ id, name, fuel }) => ({ value: id, label: `${name} (${formatEnergy(fuel?.energyJoules ?? 0)})` }))}
        onChange={(id) => onChange({ ...power, fuelItemId: id === usual ? undefined : id })}
      />
    </Field>
  );
}

interface PowerEditorProps {
  /** Tells where the factory stands and what it burns by default. */
  plan: ProductionPlan;
  power?: PowerSettings;
  /** The user has not chosen yet, so going without is not marked either. */
  isUndecided?: boolean;
  onChange: (power: PowerSettings | undefined) => void;
}

/** Where the electricity of a factory comes from, out of the sources that work on its planet. */
export function PowerEditor({ plan, power, isUndecided = false, onChange }: PowerEditorProps) {
  const index = useGameIndex();
  const planet = plan.planetId === undefined ? undefined : index.planets.get(plan.planetId);
  const sources = planet
    ? planet.powerSources.map((id) => index.powerSources.get(id)).filter((source) => source !== undefined)
    : index.dataset.powerSources;
  const chosen = power && index.powerSources.get(power.sourceId);
  const enrichment = index.recipes.get('kovarex-enrichment-process');
  const canEnrich = power?.sourceId === 'nuclear' && !index.dataset.gameVersion.startsWith('1.') && enrichment && recipeWorks(plan, index, enrichment);
  const megawattsLabel = power?.coverFactory ? 'Zapas ponad potrzeby fabryki (MW)' : 'Moc elektrowni (MW)';
  return (
    <div className={styles.editor}>
      <div className={styles.sources} role="group" aria-label="Źródło prądu">
        <button type="button" className={styles.source} aria-pressed={power === undefined && !isUndecided} onClick={() => onChange(undefined)}>
          <Plug size={32} aria-hidden />
          <span>
            <b>Bez własnej elektrowni</b>
            <span>Prąd przychodzi z zewnątrz. Zobaczysz tylko, ile go trzeba.</span>
          </span>
        </button>
        {sources.map((source) => (
          <button
            key={source.id}
            type="button"
            className={styles.source}
            aria-pressed={source.id === power?.sourceId}
            onClick={() => onChange({ ...FIRST_CHOICE, ...power, sourceId: source.id, fuelItemId: undefined, kovarexEnrichment: source.id === power?.sourceId ? power.kovarexEnrichment : false })}
          >
            <SourceIcon source={source} />
            <span>
              <b>{source.name}</b>
              <span>{source.description}</span>
            </span>
          </button>
        ))}
      </div>
      {power && chosen && (
        <div className={styles.options}>
          {chosen.fuelCategory && <FuelSelect {...{ plan, power, onChange }} category={chosen.fuelCategory} />}
          <Field label={megawattsLabel}>
            <NumberField
              label={megawattsLabel}
              value={power.extraMegawatts}
              max={1_000_000}
              onChange={(extraMegawatts) => onChange({ ...power, extraMegawatts })}
            />
          </Field>
          <Checkbox checked={power.coverFactory} onChange={(coverFactory) => onChange({ ...power, coverFactory })}>
            Dopasuj elektrownię do poboru fabryki
          </Checkbox>
          {canEnrich && (
            <>
              <Checkbox checked={power.kovarexEnrichment ?? false} onChange={(kovarexEnrichment) => onChange({ ...power, kovarexEnrichment })}>
                Wzbogacanie uranu (Kovarex) — odzysk U-238
              </Checkbox>
              {power.kovarexEnrichment && <p>Blueprint z elektrownią zawiera osobną linię przetwarzania rudy na początkowe 40 szt. U-235 dla każdej wirówki Kovarexa. Podłącz rudę i poczekaj na rozruch lub włóż U-235 ręcznie. U-238 wraca z bufora do wzbogacania.</p>}
            </>
          )}
          {chosen.reactor && (
            <Checkbox checked={power.groupedReactors} onChange={(groupedReactors) => onChange({ ...power, groupedReactors })}>
              Reaktory obok siebie, z premią za sąsiedztwo
            </Checkbox>
          )}
        </div>
      )}
    </div>
  );
}
