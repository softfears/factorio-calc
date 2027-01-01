import { useEffect } from 'react';
import { Button } from './components/Button';
import { ErrorBanner } from './features/calculation/Messages';
import styles from './features/shell/shell.module.css';
import { Shell } from './features/shell/Shell';
import { GameIndexContext, useDataset, useDatasets } from './hooks/useGameData';
import { useRoute, type Route } from './hooks/useRoute';
import { CalculatorPage } from './pages/CalculatorPage';
import { DashboardPage } from './pages/DashboardPage';
import { GuidePage } from './pages/GuidePage';
import { MachinesPage } from './pages/MachinesPage';
import { PlannerPage } from './pages/PlannerPage';
import { PowerPlantPage } from './pages/PowerPlantPage';
import { ResourcesPage } from './pages/ResourcesPage';
import { SettingsPage } from './pages/SettingsPage';
import { WorldPage } from './pages/WorldPage';
import { useStorageStatus } from './stores/projectStorage';
import { useProjectStore } from './stores/projectStore';
import { startingPlanet } from './utils/plan';

const PAGES: Record<Route, () => React.ReactNode> = {
  dashboard: DashboardPage,
  calculator: CalculatorPage,
  planner: PlannerPage,
  world: WorldPage,
  power: PowerPlantPage,
  resources: ResourcesPage,
  machines: MachinesPage,
  guide: GuidePage,
  settings: SettingsPage,
};

export function App() {
  const route = useRoute();
  const storageUnsafe = useStorageStatus((state) => state.unsafe);
  const plan = useProjectStore((state) => state.plan);
  const { datasetId } = plan;
  const startNew = useProjectStore((state) => state.startNew);
  const datasets = useDatasets();
  const dataset = useDataset(datasetId);
  const firstId = datasets.data?.[0]?.id;

  useEffect(() => {
    if (datasetId === '' && firstId) startNew(firstId);
  }, [datasetId, firstId, startNew]);

  /** The planets are known only once the data of the game is read. */
  const settle = useProjectStore((state) => state.settle);
  const planets = dataset.data?.dataset.planets;
  useEffect(() => {
    if (planets) settle(startingPlanet(planets));
  }, [planets, settle, plan]);

  const error = datasets.error ?? dataset.error;
  if (!dataset.data) {
    return (
      <div className={styles.loading}>
        {error ? (
          <>
            <ErrorBanner error={error} />
            <Button onClick={() => void (datasets.error ? datasets.refetch() : dataset.refetch())}>Spróbuj ponownie</Button>
            {dataset.error && firstId && <Button onClick={() => startNew(firstId)}>Zacznij nowy projekt</Button>}
          </>
        ) : (
          <p>Wczytuję dane gry…</p>
        )}
      </div>
    );
  }
  const Page = PAGES[route];
  return (
    <GameIndexContext value={dataset.data}>
      <Shell>
        {storageUnsafe && (
          <ErrorBanner error={new Error('Przeglądarka nie zapisała pełnej kopii projektu. Zapisz projekt na serwerze przed zamknięciem lub odświeżeniem karty.')} />
        )}
        <Page />
      </Shell>
    </GameIndexContext>
  );
}
