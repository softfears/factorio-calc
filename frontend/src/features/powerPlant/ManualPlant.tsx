import { ArrowLeft } from 'lucide-react';
import { useState } from 'react';
import { Segmented } from '../../components/fields';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { usePlantChoices } from '../../hooks/usePowerPlants';
import { routeHref } from '../../hooks/useRoute';
import { choicesFor } from '../../utils/powerPlant';
import { ErrorBanner } from '../calculation/Messages';
import world from '../world/world.module.css';
import { PlantDesigner } from './PlantDesigner';

/** A power plant of a typed size, in the game version of the open project. */
export function ManualPlant() {
  const { dataset, planets } = useGameIndex();
  const [planetId, setPlanetId] = useState<string>();
  const choices = usePlantChoices(dataset.id);
  const places = choices.data?.filter(({ canBuild }) => canBuild) ?? [];
  const chosen = choicesFor(places, planetId);
  return (
    <>
      <header className={world.reportHead}>
        <a href={routeHref('power')}>
          <ArrowLeft size={16} aria-hidden /> Wybierz zapis gry
        </a>
        <h1>Elektrownia o wpisanej mocy</h1>
        <p className={world.muted}>{dataset.name}. Inną wersję gry wybierzesz w ustawieniach.</p>
      </header>
      {choices.error && <ErrorBanner error={choices.error} />}
      {places.length > 1 && (
        <Section title="Na jakiej planecie ma stać?">
          <Segmented
            label="Planeta"
            value={planetId ?? ''}
            options={places.map(({ planetId: id = '' }) => ({ value: id, label: planets.get(id)?.name ?? id }))}
            onChange={setPlanetId}
          />
        </Section>
      )}
      {chosen && <PlantDesigner key={chosen.planetId} choices={chosen} />}
    </>
  );
}
