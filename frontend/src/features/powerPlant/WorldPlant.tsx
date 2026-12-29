import { ArrowLeft, TriangleAlert } from 'lucide-react';
import { useState } from 'react';
import { Segmented } from '../../components/fields';
import { GameIndexContext, useDataset, useGameIndex } from '../../hooks/useGameData';
import { usePlantChoices, usePowerNeed } from '../../hooks/usePowerPlants';
import { routeHref } from '../../hooks/useRoute';
import { useWorlds } from '../../hooks/useWorlds';
import type { PlaceNeed, PowerNeed } from '../../types/powerPlant';
import { choicesFor } from '../../utils/powerPlant';
import { ErrorBanner } from '../calculation/Messages';
import world from '../world/world.module.css';
import { NeedSummary } from './NeedSummary';
import { PlantDesigner } from './PlantDesigner';
import styles from './powerPlant.module.css';

function Plant({ worldId, need }: { worldId: string; need: PowerNeed }) {
  const { planets, dataset } = useGameIndex();
  const name = useWorlds().data?.find(({ id }) => id === worldId)?.name ?? 'Świat';
  const choices = usePlantChoices(dataset.id);
  const places = need.places.filter(({ fullWatts, capacityWatts }) => fullWatts > 0 || capacityWatts > 0);
  const [index, setIndex] = useState<number>();
  const place = places.find((candidate) => candidate.index === index) ?? places[0];
  const chosen = place && choices.data && choicesFor(choices.data, place.planetId);
  const placeName = (of: PlaceNeed) => (of.platform ? of.name : (planets.get(of.planetId ?? '')?.name ?? of.name));
  return (
    <>
      <header className={world.reportHead}>
        <a href={routeHref('power')}>
          <ArrowLeft size={16} aria-hidden /> Wszystkie światy
        </a>
        <h1>{name}: ile trzeba prądu</h1>
        {places.length > 1 && place && (
          <Segmented
            label="Miejsce"
            value={String(place.index)}
            options={places.map((of) => ({ value: String(of.index), label: placeName(of) }))}
            onChange={(value) => setIndex(Number(value))}
          />
        )}
      </header>
      {need.isEstimated && (
        <p className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          Ten świat wgrano, zanim aplikacja umiała policzyć prąd wszystkich budynków, więc liczby są przybliżone. Wgraj zapis jeszcze raz, żeby dostać dokładne.
        </p>
      )}
      {!place && <p>W tym świecie nic jeszcze nie używa prądu.</p>}
      {place && <NeedSummary need={place} />}
      {choices.error && <ErrorBanner error={choices.error} />}
      {place && choices.data && (chosen?.canBuild ? (
        <PlantDesigner key={place.index} choices={chosen} need={place} />
      ) : (
        <p>
          {place.platform
            ? 'Na platformie kosmicznej program nie ułoży elektrowni, bo jej kształt zależy od platformy. Liczby wyżej powiedzą Ci, ile mocy dodać.'
            : `Dla miejsca ${placeName(place)} program nie ułoży elektrowni do wklejenia${place.planetId === 'aquilo' ? ', bo każdy budynek trzeba tam ogrzewać' : ''}. Liczby wyżej powiedzą Ci, ile mocy dodać.`}
        </p>
      ))}
    </>
  );
}

/** The need of one uploaded world and a power plant for it. It uses the data of the world's game. */
export function WorldPlant({ worldId }: { worldId: string }) {
  const need = usePowerNeed(worldId);
  const dataset = useDataset(need.data?.datasetId ?? '');
  const error = need.error ?? dataset.error;
  if (error) {
    return (
      <>
        <a href={routeHref('power')}>Wszystkie światy</a>
        <ErrorBanner error={error} />
      </>
    );
  }
  if (!need.data || !dataset.data) return <p>Liczę, ile prądu potrzebuje fabryka…</p>;
  return (
    <GameIndexContext value={dataset.data}>
      <Plant worldId={worldId} need={need.data} />
    </GameIndexContext>
  );
}
