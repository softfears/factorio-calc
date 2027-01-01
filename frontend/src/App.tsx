import { lazy, Suspense, useEffect } from 'react';
import { Button } from './components/Button';
import { ErrorBanner } from './features/calculation/Messages';
import styles from './features/shell/shell.module.css';
import { Shell } from './features/shell/Shell';
import { GameIndexContext, useDataset, useDatasets } from './hooks/useGameData';
import { useRoute, type Route } from './hooks/useRoute';
import { DashboardPage } from './pages/DashboardPage';
import { useStorageStatus } from './stores/projectStorage';
import { useProjectStore } from './stores/projectStore';
import { startingPlanet } from './utils/plan';

const CalculatorPage = lazy(() => import('./pages/CalculatorPage').then((module) => ({ default: module.CalculatorPage })));
const GuidePage = lazy(() => import('./pages/GuidePage').then((module) => ({ default: module.GuidePage })));
const MachinesPage = lazy(() => import('./pages/MachinesPage').then((module) => ({ default: module.MachinesPage })));
const PlannerPage = lazy(() => import('./pages/PlannerPage').then((module) => ({ default: module.PlannerPage })));
const PowerPlantPage = lazy(() => import('./pages/PowerPlantPage').then((module) => ({ default: module.PowerPlantPage })));
const ResourcesPage = lazy(() => import('./pages/ResourcesPage').then((module) => ({ default: module.ResourcesPage })));
const SettingsPage = lazy(() => import('./pages/SettingsPage').then((module) => ({ default: module.SettingsPage })));
const WorldPage = lazy(() => import('./pages/WorldPage').then((module) => ({ default: module.WorldPage })));
const PAGES = {
  dashboard: DashboardPage,
  calculator: CalculatorPage,
  planner: PlannerPage,
  world: WorldPage,
  power: PowerPlantPage,
  resources: ResourcesPage,
  machines: MachinesPage,
  guide: GuidePage,
  settings: SettingsPage,
} satisfies Record<Route, React.ElementType>;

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
        <Suspense fallback={<div className={styles.loading} role="status">Wczytuję widok…</div>}>
          <Page />
        </Suspense>
      </Shell>
    </GameIndexContext>
  );
}
