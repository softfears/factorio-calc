import { Checkbox, NumberField, Select, SettingRow } from '../../components/fields';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { Machine } from '../../types/gameData';
import type { ModuleGoal } from '../../types/plan';
import { MODULE_GOALS } from '../../utils/moduleChoice';
import { localFuel, usualFuel, withEntry } from '../../utils/plan';

const CATEGORY_LABELS: Record<string, string> = {
  crafting: 'Wytwarzanie',
  'basic-crafting': 'Wytwarzanie podstawowe',
  'advanced-crafting': 'Wytwarzanie zaawansowane',
  'crafting-with-fluid': 'Wytwarzanie z cieczą',
  smelting: 'Wytapianie',
  'mining:basic-solid': 'Wydobycie rud',
  research: 'Laboratoria',
};

const NO_MODULES = 'none';

const FUEL_LABELS: Record<string, string> = {
  chemical: 'Paliwo chemiczne',
  nuclear: 'Paliwo jądrowe',
  nutrients: 'Składniki odżywcze',
  food: 'Pokarm',
  fusion: 'Paliwo fuzyjne',
};

/** Recipe categories in which the player can choose between several machines. */
function categoriesWithChoice(machines: Machine[]): [string, Machine[]][] {
  const byCategory = new Map<string, Machine[]>();
  for (const machine of machines) {
    for (const category of machine.categories) {
      byCategory.set(category, [...(byCategory.get(category) ?? []), machine]);
    }
  }
  return [...byCategory].filter(([, options]) => options.length > 1);
}

export function MachineSettings() {
  const index = useGameIndex();
  const { dataset } = index;
  const plan = useProjectStore((state) => state.plan);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const { defaults } = dataset;
  const fuels = [...new Set(dataset.machines.flatMap((machine) => machine.energy.fuelCategories ?? []))]
    .map((category) => ({
      category,
      items: dataset.items.filter((item) => item.fuel?.categories.includes(category)),
    }))
    .filter(({ items }) => items.length > 1);

  return (
    <Section title="Maszyny i paliwo">
      {categoriesWithChoice(dataset.machines).map(([category, options]) => (
        <SettingRow key={category} label={CATEGORY_LABELS[category] ?? category}>
          <Select
            label={CATEGORY_LABELS[category] ?? category}
            value={plan.machineChoices[category] ?? defaults.machines[category] ?? ''}
            options={options.map(({ id, name }) => ({ value: id, label: name }))}
            onChange={(id) =>
              updatePlan({
                machineChoices: withEntry(plan.machineChoices, category, id === defaults.machines[category] ? undefined : id),
              })
            }
          />
        </SettingRow>
      ))}
      <SettingRow label="Moduły dobierane przez program" hint="Dotyczy kalkulatora i nowych fabryk. Narysowane maszyny zachowują swoje moduły.">
        <Select
          label="Moduły dobierane przez program"
          value={plan.modules?.goal ?? NO_MODULES}
          options={[{ value: NO_MODULES, label: 'Bez modułów' }, ...MODULE_GOALS.map(({ id, name }) => ({ value: id, label: name }))]}
          onChange={(goal) => updatePlan({ modules: goal === NO_MODULES ? undefined : { tier: plan.modules?.tier ?? 1, goal: goal as ModuleGoal } })}
        />
      </SettingRow>
      {plan.modules && (
        <SettingRow label="Poziom modułów">
          <NumberField label="Poziom modułów" value={plan.modules.tier ?? 1} min={1} max={3} integer onChange={(tier) => plan.modules && updatePlan({ modules: { ...plan.modules, tier } })} />
        </SettingRow>
      )}
      <SettingRow label="Paliwo w łańcuchu produkcji" hint="Piece i kotły dostają paliwo wydobyte lub wytworzone w fabryce.">
        <Checkbox checked={plan.includeFuel} onChange={(includeFuel) => updatePlan({ includeFuel })}>
          Uwzględniaj paliwo
        </Checkbox>
      </SettingRow>
      {plan.includeFuel &&
        fuels.map(({ category, items }) => (
          <SettingRow key={category} label={FUEL_LABELS[category] ?? category}>
            <Select
              label={FUEL_LABELS[category] ?? category}
              value={usualFuel(plan, index, category) ?? ''}
              options={items.map(({ id, name }) => ({ value: id, label: name }))}
              onChange={(id) =>
                updatePlan({
                  fuelChoices: withEntry(plan.fuelChoices, category, id === localFuel(plan, index, category) ? undefined : id),
                })
              }
            />
          </SettingRow>
        ))}
      <SettingRow label="Wydajność złóż płynów" hint="Procent widoczny na szybie naftowym. Złoże ropy wyczerpuje się do 20%.">
        <NumberField
          label="Wydajność złóż płynów w procentach"
          value={plan.resourceYieldPercent}
          min={1}
          max={100000}
          onChange={(resourceYieldPercent) => updatePlan({ resourceYieldPercent })}
        />
      </SettingRow>
    </Section>
  );
}
