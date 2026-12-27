import { useState } from 'react';
import { ConfirmDialog } from '../../components/Dialog';
import { SettingRow, Select } from '../../components/fields';
import { Section } from '../../components/Section';
import { useDatasetChange, useDatasets, useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import { formatInteger } from '../../utils/format';

/** Game version and variant. Ids differ between versions, so a change keeps only the targets. */
export function DatasetSettings() {
  const { dataset } = useGameIndex();
  const datasets = useDatasets().data ?? [];
  const plan = useProjectStore((state) => state.plan);
  const layout = useProjectStore((state) => state.layout);
  const otherFactories = useProjectStore((state) => state.otherFactories);
  const { mutate: apply } = useDatasetChange();
  const [requested, setRequested] = useState<string>();
  const isUntouched = plan.targets.length === 0 && !layout && otherFactories.length === 0;

  return (
    <Section title="Gra">
      <SettingRow
        label="Wersja i wariant Factorio"
        hint={`${formatInteger(dataset.items.length)} przedmiotów, ${formatInteger(dataset.recipes.length)} receptur, ${formatInteger(dataset.machines.length)} maszyn`}
      >
        <Select
          label="Wersja i wariant Factorio"
          value={dataset.id}
          options={datasets.map(({ id, name, gameVersion }) => ({ value: id, label: `${name} (${gameVersion})` }))}
          onChange={(id) => (isUntouched ? apply(id) : setRequested(id))}
        />
      </SettingRow>
      <SettingRow label="Źródło danych" hint={dataset.source.notes}>
        <a href={dataset.source.url} target="_blank" rel="noreferrer">
          {dataset.source.name}
        </a>
      </SettingRow>
      {requested && (
        <ConfirmDialog
          title="Zmienić wersję gry?"
          confirmLabel="Zmień wersję"
          onConfirm={() => apply(requested)}
          onClose={() => setRequested(undefined)}
        >
          {otherFactories.length > 0 && 'Fabryki na pozostałych planetach przepadną. '}
          Zostaną cele produkcji dostępne w nowej wersji, ale wybrane receptury, moduły, ustawienia maszyn i narysowany układ przepadną, bo zależą
          od wersji gry.
        </ConfirmDialog>
      )}
    </Section>
  );
}
