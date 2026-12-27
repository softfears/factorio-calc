import { NumberField, SettingRow } from '../../components/fields';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { ProductivityResearch } from '../../types/gameData';
import { formatPercent } from '../../utils/format';
import { withEntry } from '../../utils/plan';

function bonusPerLevel(research: ProductivityResearch): number {
  return research.miningPerLevel ?? Math.max(0, ...Object.values(research.recipes ?? {}));
}

export function ResearchSettings() {
  const { dataset } = useGameIndex();
  const researchLevels = useProjectStore((state) => state.plan.researchLevels);
  const updatePlan = useProjectStore((state) => state.updatePlan);
  return (
    <Section title="Badania produktywności">
      {dataset.productivityResearch.map((research) => (
        <SettingRow key={research.id} label={research.name} hint={`+${formatPercent(bonusPerLevel(research))} na poziom`}>
          <NumberField
            label={`Poziom: ${research.name}`}
            value={researchLevels[research.id] ?? 0}
            max={1000}
            integer
            onChange={(level) => updatePlan({ researchLevels: withEntry(researchLevels, research.id, level || undefined) })}
          />
        </SettingRow>
      ))}
    </Section>
  );
}
