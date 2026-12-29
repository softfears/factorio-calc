import { ArrowLeft, Workflow, Zap } from 'lucide-react';
import { useRef, useState } from 'react';
import { Button } from '../../components/Button';
import { Segmented } from '../../components/fields';
import { Section } from '../../components/Section';
import { GameIndexContext, useDataset, useGameIndex } from '../../hooks/useGameData';
import { routeHref } from '../../hooks/useRoute';
import { useWorldMap, useWorldReview, useWorlds } from '../../hooks/useWorlds';
import type { Finding, SurfaceReview, WorldReview } from '../../types/world';
import { formatInteger, formatNumber, formatPercent, plural } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { BaseSection } from './BaseSection';
import { ExportModHelp } from './ExportModHelp';
import { FindingList } from './FindingList';
import { ScoreSummary } from './ScoreSummary';
import { useOpenInPlanner } from './useOpenInPlanner';
import styles from './world.module.css';
import { WorldMapView } from './WorldMapView';
import { WorldTables } from './WorldTables';

function MissingMods({ mods }: { mods: string[] }) {
  return (
    <details className={styles.notice}>
      <summary>
        Ocena jest niepełna: w świecie są mody, których tu nie ma ({formatInteger(mods.length)})
      </summary>
      <p>Budynków z tych modów nie widać: {mods.join(', ')}. Aby je policzyć, odczytaj świat we własnej grze:</p>
      <ExportModHelp />
    </details>
  );
}

function SurfacePart({ worldId, worldName, surface }: { worldId: string; worldName: string; surface: SurfaceReview }) {
  const map = useWorldMap(worldId);
  const [shown, setShown] = useState<Finding>();
  const mapPart = useRef<HTMLDivElement>(null);
  const planner = useOpenInPlanner(worldId, worldName);
  const { dataset } = useGameIndex();
  const isKnown = surface.planetId !== undefined || dataset.planets.length < 2;
  return (
    <>
      {isKnown && surface.machines > 0 && <BaseSection worldId={worldId} worldName={worldName} surface={surface} planner={planner} />}
      <ScoreSummary score={surface.score} marks={surface.marks} />
      <div className={styles.columns}>
        <Section title="Co poprawić, od najważniejszego">
          <FindingList
            findings={surface.findings}
            surfaceName={surface.name}
            shown={shown}
            onShow={(finding) => {
              setShown(finding);
              // On a narrow screen the map is below the list.
              if (finding) mapPart.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' });
            }}
            onPlan={(finding) => planner.open({ surface, extension: finding })}
          />
        </Section>
        <Section title="Mapa" className={styles.mapSection}>
          {map.error && <ErrorBanner error={map.error} />}
          <div ref={mapPart}>
            {map.data ? <WorldMapView map={map.data} surface={surface.index} places={shown?.places} /> : !map.error && <p>Wczytuję mapę…</p>}
          </div>
        </Section>
      </div>
      <Section
        title="Co zmierzono"
        actions={
          isKnown &&
          surface.machines > 0 && (
            <Button
              className={styles.sectionButton}
              icon={Workflow}
              disabled={planner.isLoading}
              title="Tworzy nowy projekt ze wszystkimi maszynami z tego miejsca"
              onClick={() => planner.open({ surface })}
            >
              Otwórz fabrykę w planerze
            </Button>
          )
        }
      >
        <WorldTables surface={surface} />
      </Section>
      {planner.dialog}
    </>
  );
}

function Report({ worldId, worldName, review }: { worldId: string; worldName: string; review: WorldReview }) {
  const index = useGameIndex();
  const surfaces = review.surfaces.filter(({ machines }) => machines > 0);
  const [chosen, setChosen] = useState<number>();
  const surface = surfaces.find((candidate) => candidate.index === chosen) ?? surfaces[0];
  const { currentResearch, researchProgress } = review;
  const placeName = ({ planetId, platform, name }: SurfaceReview) => (platform ? name : (index.planets.get(planetId ?? '')?.name ?? name));
  const facts = [
    `Factorio ${review.gameVersion}`,
    `${formatNumber(Math.round(review.playedHours * 10) / 10)} h gry`,
    surface && `${formatInteger(surface.machines)} ${plural(surface.machines, 'maszyna', 'maszyny', 'maszyn')}`,
    surface && surface.researchPerMinute > 0 && `${formatNumber(surface.researchPerMinute)} jednostek badań na minutę`,
    currentResearch && `${index.recipeName(`research:${currentResearch}`).replace(/^research:|^Badanie: /, 'badanie: ')} (${formatPercent(Math.floor(researchProgress * 100) / 100)})`,
  ].filter(Boolean);

  return (
    <>
      <header className={styles.reportHead}>
        <a href={routeHref('world')}>
          <ArrowLeft size={16} aria-hidden /> Wszystkie światy
        </a>
        <h1>{worldName}</h1>
        <p className={styles.muted}>{facts.join(', ')}</p>
        <a href={routeHref('power', worldId)}>
          <Zap size={16} aria-hidden /> Zobacz, ile prądu potrzebuje, i zaprojektuj elektrownię
        </a>
        {surfaces.length > 1 && surface && (
          <Segmented
            label="Miejsce"
            value={String(surface.index)}
            options={surfaces.map((place) => ({ value: String(place.index), label: `${placeName(place)}${place.score === undefined ? '' : ` (${place.score})`}` }))}
            onChange={(value) => setChosen(Number(value))}
          />
        )}
      </header>
      {review.missingMods.length > 0 && <MissingMods mods={review.missingMods} />}
      {surface ? (
        <SurfacePart key={surface.index} worldId={worldId} worldName={worldName} surface={surface} />
      ) : (
        <p>W tym świecie nie ma jeszcze maszyn, które można ocenić.</p>
      )}
    </>
  );
}

/** The review of one world. It uses the data of the world's game, which may differ from the open project. */
export function WorldReport({ worldId }: { worldId: string }) {
  const name = useWorlds().data?.find(({ id }) => id === worldId)?.name ?? 'Świat';
  const review = useWorldReview(worldId);
  const dataset = useDataset(review.data?.datasetId ?? '');
  const error = review.error ?? dataset.error;
  if (error) {
    return (
      <>
        <a href={routeHref('world')}>Wszystkie światy</a>
        <ErrorBanner error={error} />
      </>
    );
  }
  if (!review.data || !dataset.data) return <p>Oceniam fabrykę…</p>;
  return (
    <GameIndexContext value={dataset.data}>
      <Report worldId={worldId} worldName={name} review={review.data} />
    </GameIndexContext>
  );
}
