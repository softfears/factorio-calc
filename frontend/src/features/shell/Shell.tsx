import { BookOpen, Boxes, Calculator, Cog, Factory, FolderOpen, Globe, LayoutDashboard, Pencil, Save, Settings, Workflow, Zap } from 'lucide-react';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Button } from '../../components/Button';
import { ErrorBoundary } from '../../components/ErrorBoundary';
import { Toasts } from '../../components/Toasts';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectActions } from '../../hooks/useProjects';
import { routeHref, useRoute, type Route } from '../../hooks/useRoute';
import { useProjectStore } from '../../stores/projectStore';
import { PlanetSelect } from '../planets/PlanetTabs';
import { ProjectDetailsDialog } from '../projects/ProjectDetailsDialog';
import { ProjectsDialog } from '../projects/ProjectsDialog';
import styles from './shell.module.css';

const TABS: { route: Route; label: string; icon: typeof Factory }[] = [
  { route: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
  { route: 'calculator', label: 'Kalkulator produkcji', icon: Calculator },
  { route: 'planner', label: 'Planer fabryki', icon: Workflow },
  { route: 'world', label: 'Moja baza', icon: Globe },
  { route: 'power', label: 'Elektrownia', icon: Zap },
  { route: 'resources', label: 'Zasoby', icon: Boxes },
  { route: 'machines', label: 'Maszyny', icon: Cog },
  { route: 'guide', label: 'Poradnik', icon: BookOpen },
  { route: 'settings', label: 'Ustawienia', icon: Settings },
];

function Navigation() {
  const route = useRoute();
  const { dataset } = useGameIndex();
  return (
    <nav className={styles.nav} aria-label="Główne zakładki">
      <div className={styles.brand}>
        <Factory size={22} aria-hidden />
        <span>Factory Planner</span>
      </div>
      {TABS.map(({ route: target, label, icon: Icon }) => (
        <a
          key={target}
          className={styles.link}
          href={routeHref(target)}
          aria-current={target === route ? 'page' : undefined}
          aria-label={label}
          title={label}
        >
          <Icon size={18} aria-hidden />
          <span>{label}</span>
        </a>
      ))}
      <div className={styles.version}>{dataset.name}</div>
    </nav>
  );
}

function saveState(projectId: string | undefined, dirty: boolean): string {
  if (dirty) return 'Niezapisane zmiany';
  return projectId ? 'Zapisano' : 'Jeszcze niezapisany';
}

function TopBar() {
  const { name, dirty, projectId } = useProjectStore();
  const route = useRoute();
  const { save, isSaving } = useProjectActions();
  const [dialog, setDialog] = useState<'projects' | 'details'>();
  const latestSave = useRef(save);
  useEffect(() => {
    latestSave.current = save;
  });

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
        event.preventDefault();
        latestSave.current();
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  return (
    <header className={styles.top}>
      <button type="button" className={styles.project} title="Zmień nazwę i opis" onClick={() => setDialog('details')}>
        <span>{name}</span>
        <Pencil size={14} aria-hidden />
      </button>
      <span className={styles.state}>{saveState(projectId, dirty)}</span>
      {route !== 'planner' && <PlanetSelect />}
      <Button icon={FolderOpen} onClick={() => setDialog('projects')}>
        Projekty
      </Button>
      <Button
        variant="primary"
        icon={Save}
        title="Zapisz (Ctrl+S)"
        disabled={isSaving || (!dirty && projectId !== undefined)}
        onClick={save}
      >
        Zapisz
      </Button>
      {dialog === 'projects' && <ProjectsDialog onClose={() => setDialog(undefined)} />}
      {dialog === 'details' && <ProjectDetailsDialog onClose={() => setDialog(undefined)} />}
    </header>
  );
}

export function Shell({ children }: { children: ReactNode }) {
  const route = useRoute();
  return (
    <div className={styles.shell}>
      <Navigation />
      <TopBar />
      <main className={styles.content}>
        <ErrorBoundary key={route}>{children}</ErrorBoundary>
      </main>
      <Toasts />
    </div>
  );
}
