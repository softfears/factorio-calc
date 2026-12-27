import { Segmented, SettingRow } from '../components/fields';
import { Section } from '../components/Section';
import { DatasetSettings } from '../features/settings/DatasetSettings';
import { LogisticsSettings } from '../features/settings/LogisticsSettings';
import { MachineSettings } from '../features/settings/MachineSettings';
import { RecipeSettings } from '../features/settings/RecipeSettings';
import { ResearchSettings } from '../features/settings/ResearchSettings';
import styles from '../features/settings/settings.module.css';
import { useProjectStore } from '../stores/projectStore';
import type { RateUnit } from '../types/plan';
import page from './page.module.css';

const UNITS: { value: RateUnit; label: string }[] = [
  { value: 'PER_MINUTE', label: 'Na minutę' },
  { value: 'PER_SECOND', label: 'Na sekundę' },
];

/** All settings belong to the open project and are saved with it. */
export function SettingsPage() {
  const rateUnit = useProjectStore((state) => state.settings.rateUnit);
  const setRateUnit = useProjectStore((state) => state.setRateUnit);
  return (
    <div className={page.page}>
      <div className={styles.settings}>
        <p className={page.lead}>Ustawienia należą do otwartego projektu i zapisują się razem z nim.</p>
        <DatasetSettings />
        <Section title="Jednostki">
          <SettingRow label="Wydajność i przepływy">
            <Segmented label="Jednostka wydajności" value={rateUnit} options={UNITS} onChange={setRateUnit} />
          </SettingRow>
        </Section>
        <MachineSettings />
        <LogisticsSettings />
        <ResearchSettings />
        <RecipeSettings />
      </div>
    </div>
  );
}
