import { Select, SettingRow } from '../../components/fields';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { LogisticsSettings as Settings } from '../../types/plan';
import { beltTiers } from '../../utils/belts';
import { formatNumber, formatRate } from '../../utils/format';

export function LogisticsSettings() {
  const { dataset } = useGameIndex();
  const logistics = useProjectStore((state) => state.plan.logistics);
  const unit = useProjectStore((state) => state.settings.rateUnit);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  const change = (part: Settings) => updatePlan({ logistics: { ...logistics, ...part } });
  const belts = beltTiers(dataset.belts);
  const inserters = dataset.inserters;
  const defaultInserter = inserters.find((inserter) => inserter.id === 'inserter') ?? inserters[0];

  return (
    <Section title="Logistyka">
      <SettingRow label="Taśmociąg" hint="Dla kalkulatora i nowych fabryk. Taśmy na gotowym schemacie zmienisz w podsumowaniu planera.">
        <Select
          label="Taśmociąg"
          value={logistics.beltId ?? belts[0]?.id ?? ''}
          options={belts.map(({ id, name, itemsPerSecond }) => ({
            value: id,
            label: `${name} (${formatRate(itemsPerSecond, unit)})`,
          }))}
          onChange={(beltId) => change({ beltId })}
        />
      </SettingRow>
      {dataset.maximumBeltStackSize > 1 && (
        <SettingRow label="Stosy na taśmie" hint="Podajniki stosujące układają przedmioty warstwami.">
          <Select
            label="Stosy na taśmie"
            value={String(logistics.beltStackSize ?? 1)}
            options={Array.from({ length: dataset.maximumBeltStackSize }, (_, i) => ({
              value: String(i + 1),
              label: i === 0 ? 'Bez stosów' : `Stosy po ${i + 1}`,
            }))}
            onChange={(size) => change({ beltStackSize: Number(size) })}
          />
        </SettingRow>
      )}
      <SettingRow label="Podajnik">
        <Select
          label="Podajnik"
          value={logistics.inserterId ?? defaultInserter?.id ?? ''}
          options={inserters.map(({ id, name }) => ({ value: id, label: name }))}
          onChange={(inserterId) => change({ inserterId })}
        />
      </SettingRow>
      <SettingRow label="Badanie pojemności podajników">
        <Select
          label="Badanie pojemności podajników"
          value={String(logistics.inserterCapacityLevel ?? 0)}
          options={dataset.inserterCapacityLevels.map(({ level, hand, bulkHand }) => ({
            value: String(level),
            label: `Poziom ${level} (${hand} / ${bulkHand} szt.)`,
          }))}
          onChange={(level) => change({ inserterCapacityLevel: Number(level) })}
        />
      </SettingRow>
      <SettingRow label="Rurociąg" hint={dataset.pipeline.description}>
        {formatNumber(dataset.pipeline.perSecond)}/s{' '}
        <a href={dataset.pipeline.source} target="_blank" rel="noreferrer">
          źródło
        </a>
      </SettingRow>
    </Section>
  );
}
