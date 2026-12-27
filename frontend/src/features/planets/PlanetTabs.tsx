import { Globe } from 'lucide-react';
import { Select } from '../../components/fields';
import { GameIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useProjectStore } from '../../stores/projectStore';
import type { Planet } from '../../types/gameData';
import styles from './planets.module.css';

const NO_PLANET = { name: 'Bez planety', description: 'Fabryka sprzed podziału na planety. Miesza receptury ze wszystkich planet.' };

/** Places to choose from; empty in a game with a single planet. */
function usePlaces(): (Pick<Planet, 'name' | 'description'> & Partial<Planet>)[] {
  const { planets } = useGameIndex().dataset;
  const hasUnplaced = useProjectStore(
    ({ plan, otherFactories }) => plan.planetId === undefined || otherFactories.some((other) => other.plan.planetId === undefined),
  );
  if (planets.length < 2) return [];
  return hasUnplaced ? [NO_PLANET, ...planets] : planets;
}

/** One factory of the project on every planet. */
export function PlanetTabs() {
  const places = usePlaces();
  const { plan, layout, otherFactories, openPlanet } = useProjectStore();
  if (places.length === 0) return null;
  const drawn = new Set(
    [{ plan, layout }, ...otherFactories].filter((factory) => factory.layout?.nodes.length).map((factory) => factory.plan.planetId),
  );
  return (
    <nav className={styles.tabs} aria-label="Planety">
      {places.map(({ id, name, icon, description }) => (
        <button
          key={name}
          type="button"
          className={styles.tab}
          aria-current={id === plan.planetId ? 'page' : undefined}
          title={drawn.has(id) ? `${description} Fabryka jest już narysowana.` : description}
          onClick={() => openPlanet(id)}
        >
          {id === undefined ? <Globe size={20} aria-hidden /> : <GameIcon icon={icon} name={name} size={24} />}
          {name}
          {drawn.has(id) && <span className={styles.drawn} aria-label="narysowana" />}
        </button>
      ))}
    </nav>
  );
}

/** The same choice for pages that show one factory at a time. */
export function PlanetSelect() {
  const places = usePlaces();
  const planetId = useProjectStore((state) => state.plan.planetId);
  const openPlanet = useProjectStore((state) => state.openPlanet);
  if (places.length === 0) return null;
  return (
    <div className={styles.select}>
      <Select
        label="Planeta"
        value={planetId ?? ''}
        options={places.map(({ id = '', name }) => ({ value: id, label: name }))}
        onChange={(id) => openPlanet(id === '' ? undefined : id)}
      />
    </div>
  );
}
