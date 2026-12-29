import type { UseQueryResult } from '@tanstack/react-query';
import { Check, Copy, Download, LoaderCircle, TriangleAlert } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Segmented } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { BlueprintPort, Edge } from '../../types/blueprint';
import type { DesignedPlant } from '../../types/powerPlant';
import { cx } from '../../utils/classNames';
import { downloadBlob, safeFileName } from '../../utils/files';
import { formatInteger, formatPower, formatRate, plural } from '../../utils/format';
import { BlueprintDrawing } from '../blueprints/BlueprintDrawing';
import { BookGuide } from '../blueprints/BookGuide';
import blueprints from '../blueprints/blueprints.module.css';
import { NeededParts } from '../blueprints/NeededParts';
import { ErrorBanner } from '../calculation/Messages';
import styles from './powerPlant.module.css';

const NO_RECIPES = {};
const EDGES: Record<Edge, string> = { WEST: 'z lewej', EAST: 'z prawej', NORTH: 'od góry', SOUTH: 'od dołu' };
const WATER = 'water';
/** From this width of the window the choices stand beside the preview, as in the style sheet. */
const TWO_COLUMNS = 1200;
/** Navigation, choices and margins. */
const BESIDE = 860;
const ALONE = 300;
const previewSize = () => ({
  width: Math.max(320, window.innerWidth - (window.innerWidth >= TWO_COLUMNS ? BESIDE : ALONE)),
  height: Math.min(1100, Math.max(320, window.innerHeight - 330)),
});

/** What the player has to know about this kind of power plant. */
const NOTES: Record<string, string[]> = {
  nuclear: ['Ogniwa paliwowe włóż do skrzyń przy reaktorach. Zużyte ogniwa wrócą do drugich skrzyń, więc zabieraj je co jakiś czas.', 'Reaktory nagrzewają się kilka minut, zanim popłynie prąd.'],
  'heating-tower': ['Wieże nagrzewają się kilka minut, zanim popłynie prąd.'],
  solar: ['Akumulatory są już policzone tak, żeby prądu starczyło na całą noc.'],
  fusion: ['Rury napełnij raz zimnym fluoroketonem. Potem krąży w kółko, a schładzają go cryogenic planty.', 'Ogniwa fuzyjne włóż do skrzyń przy reaktorach.'],
  'lightning-collector': ['Prąd pochodzi z nocnych burz, a na dzień starcza to, co zebrały akumulatory. Pełną moc osiągnie po pierwszej burzy.', 'Kolektory chronią przed piorunami tylko tę elektrownię.'],
  'lightning-rod': ['Prąd pochodzi z nocnych burz, a na dzień starcza to, co zebrały akumulatory. Pełną moc osiągnie po pierwszej burzy.', 'Piorunochrony chronią przed piorunami tylko tę elektrownię.'],
};

function Supplies({ plant, ports }: { plant: DesignedPlant; ports: BlueprintPort[] }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  if (plant.supplies.length === 0) return <p className={blueprints.hint}>Niczego nie trzeba dowozić.</p>;
  const pump = index.recipes.get('pump:water')?.products[0]?.amount;
  return (
    <ul className={styles.supplies}>
      {plant.supplies.map(({ itemId, perSecond }) => {
        const own = ports.filter((port) => port.itemId === itemId);
        const pumps = itemId === WATER && pump ? Math.ceil(perSecond / pump - 1e-6) : 0;
        const where = [...new Set(own.map(({ edge }) => EDGES[edge]))].join(' i ');
        return (
          <li key={itemId}>
            <ItemIcon id={itemId} size={28} />
            <span>
              {index.itemName(itemId)}
              <small>
                {own.length === 0 ? 'do skrzyń przy reaktorach' : `${index.isFluid(itemId) ? 'rurą' : 'taśmą'} ${where}`}
                {own.length > 1 && `, ${own.length} ${plural(own.length, 'miejsce', 'miejsca', 'miejsc')}`}
                {pumps > 0 && `, ${formatInteger(pumps)}× ${index.machineName('offshore-pump')}`}
              </small>
            </span>
            <b>{perSecond > 0 ? formatRate(perSecond, unitOf(itemId)) : 'raz, do pełna'}</b>
          </li>
        );
      })}
    </ul>
  );
}

const TRANSFERS = [
  { value: 'BOOK' as const, label: 'W częściach' },
  { value: 'WHOLE' as const, label: 'W całości' },
];

function Finished({ sourceId, plant }: { sourceId: string; plant: DesignedPlant }) {
  const index = useGameIndex();
  const { blueprint, watts, ownWatts, startsAlone } = plant;
  const { content, copies, warnings } = blueprint;
  const [largest] = useState(previewSize);
  const [isWhole, setIsWhole] = useState(false);
  const [copied, setCopied] = useState<'done' | 'failed'>();
  const book = isWhole ? undefined : blueprint.book;
  const text = book?.text ?? blueprint.text;
  const name = index.powerSources.get(sourceId)?.name ?? 'Elektrownia';
  const machines = content.machines.map(({ machineId, count }) => `${formatInteger(count * copies)}× ${index.machineName(machineId)}`).join(', ');
  const copy = () =>
    navigator.clipboard.writeText(text).then(
      () => setCopied('done'),
      () => setCopied('failed'),
    );
  return (
    <>
      <header className={styles.head}>
        <div>
          <h2>
            {name}: {formatPower(watts)}
          </h2>
          <p>
            {machines}. {formatInteger(content.width)} × {formatInteger(content.height)} pól.
            {ownWatts > 0 && ` Sama zużywa ${formatPower(ownWatts)}, co jest już odliczone.`}
          </p>
        </div>
        <Button variant="ghost" icon={Download} onClick={() => downloadBlob(new Blob([text], { type: 'text/plain' }), `${safeFileName(name)}.txt`)}>
          Pobierz plik
        </Button>
        <Button variant="primary" icon={copied === 'done' ? Check : Copy} onClick={() => void copy()}>
          {copied === 'done' ? 'Skopiowano' : book ? 'Kopiuj książkę blueprintów' : 'Kopiuj blueprint'}
        </Button>
      </header>
      {copied === 'failed' && <p role="alert">Przeglądarka nie pozwoliła na kopiowanie. Pobierz plik i skopiuj jego treść.</p>}
      {copies > 1 && (
        <p className={styles.missing}>
          <b>Wklej ten blueprint {copies} razy, jeden obok drugiego.</b> Cała elektrownia nie zmieści się w jednym, więc jest podzielona na równe części.
        </p>
      )}
      {!startsAlone && (
        <p className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          Nie rozbieraj jeszcze starych elektrowni. Ta potrzebuje trochę prądu, żeby ruszyć, więc najpierw podłącz ją do działającej sieci.
        </p>
      )}
      {warnings.map((warning) => (
        <p key={warning} className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          {warning}
        </p>
      ))}
      <BlueprintDrawing key={blueprint.text} content={content} recipes={NO_RECIPES} ports={blueprint.ports} largest={largest} book={book} />
      <div className={styles.halves}>
        <section>
          <h3>Doprowadź</h3>
          <Supplies plant={plant} ports={blueprint.ports} />
        </section>
        <section>
          <h3>Jak ją postawić</h3>
          {!book && (
            <ol className={styles.steps}>
              <li>Skopiuj blueprint.</li>
              <li>W Factorio kliknij na pasku skrótów u dołu ekranu „Zaimportuj kod” (Import string), wklej i zatwierdź.</li>
              <li>Postaw go na wolnym miejscu{plant.supplies.some(({ itemId }) => itemId === WATER) && ', blisko wody'}.</li>
              <li>Połącz któryś słup elektrowni ze słupem fabryki.</li>
            </ol>
          )}
          {(NOTES[sourceId] ?? []).map((note) => (
            <p key={note} className={blueprints.hint}>
              {note}
            </p>
          ))}
        </section>
      </div>
      {blueprint.book && (
        <>
          <Segmented
            label="Jak przenieść do gry"
            value={isWhole ? 'WHOLE' : 'BOOK'}
            options={TRANSFERS}
            onChange={(chosen) => {
              setIsWhole(chosen === 'WHOLE');
              setCopied(undefined);
            }}
          />
          {book && <BookGuide book={book} what="elektrownia" />}
        </>
      )}
      <NeededParts exported={blueprint} />
    </>
  );
}

/** The finished power plant, or what stands in its way. */
export function PlantResult({ sourceId, design }: { sourceId: string; design: UseQueryResult<DesignedPlant> }) {
  const { data, error, isFetching, isPlaceholderData } = design;
  return (
    <>
      {isFetching && (
        <p className={blueprints.waiting} role="status">
          <LoaderCircle size={22} aria-hidden />
          Układam elektrownię…
        </p>
      )}
      {error && <ErrorBanner error={error} />}
      {data && !error && (
        <div className={cx(styles.finished, isPlaceholderData && styles.stale)} inert={isPlaceholderData}>
          <Finished key={data.blueprint.text} sourceId={sourceId} plant={data} />
        </div>
      )}
    </>
  );
}
