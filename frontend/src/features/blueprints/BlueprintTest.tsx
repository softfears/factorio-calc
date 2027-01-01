import { CircleCheck, FlaskConical, MapPin, Square, TriangleAlert } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Field, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { Meter } from '../../components/Meter';
import { useGameIndex } from '../../hooks/useGameData';
import { isOver, useTrial } from '../../hooks/useTrial';
import { useRepair } from '../../hooks/useRepair';
import { useUnitOf } from '../../hooks/useUnitOf';
import type { ConnectionCheck, ExportedBlueprint, ExportedFactory } from '../../types/blueprint';
import type { RepairChanges } from '../../types/repair';
import type { Supply, TrialProduct, TrialReport, TrialStatus } from '../../types/trial';
import type { Finding, Place } from '../../types/world';
import { useRepairStore } from '../../stores/repairStore';
import { formatInteger, formatRate, plural } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { buildingName } from '../world/findingTexts';
import { FindingList } from '../world/FindingList';
import { Repaired, RepairErrors, RepairOffer, RepairProgress } from './RepairPanel';
import { faultText, shareOf, shortInputsText, shownShare, STAGES, SUPPLIES, verdictOf } from './trialTexts';
import styles from './blueprints.module.css';

const SHOWN_FAULTS = 5;

interface MarkProps {
  /** Places on the preview that are pointed at. */
  marks?: readonly Place[];
  onMark: (places: readonly Place[] | undefined) => void;
}

function Warning({ children }: { children: React.ReactNode }) {
  return (
    <p className={styles.warning}>
      <TriangleAlert size={16} aria-hidden />
      <span>{children}</span>
    </p>
  );
}

function Connections({ check, onMark }: MarkProps & { check: ConnectionCheck }) {
  const index = useGameIndex();
  const { state, machines, faults, faultCount, emptyBeacons, diagnostic } = check;
  const shown = faults.slice(0, SHOWN_FAULTS);
  return (
    <>
      {state === 'FINE' && machines > 0 && (
        <p className={styles.passed}>
          <CircleCheck size={18} aria-hidden />
          Połączenia są w porządku: do {machines === 1 ? 'jedynej maszyny' : `każdej z ${formatInteger(machines)} maszyn`} dociera wszystko, czego potrzebuje.
        </p>
      )}
      {state === 'UNKNOWN' && <Warning>{diagnostic ?? 'Nie udało się sprawdzić połączeń w tym blueprincie.'} Wypróbuj go w grze, zanim zaczniesz budować.</Warning>}
      {state === 'FAULTY' && (
        <>
          <Warning>
            Miejsca, które nie będą działać: {formatInteger(faultCount)}. Kliknij „Napraw fabrykę” albo zmień ułożenie lub kompaktowość po lewej, a blueprint ułoży się inaczej.
          </Warning>
          {diagnostic && <Warning>Weryfikator wykrył błąd układu: {diagnostic}</Warning>}
          <ul className={styles.faults}>
            {shown.map((fault, at) => (
              <li key={at}>
                {faultText(fault, index)}
                <Button variant="ghost" icon={MapPin} onClick={() => onMark([{ x: fault.x + 0.5, y: fault.y + 0.5 }])}>
                  Pokaż na podglądzie
                </Button>
              </li>
            ))}
            {faultCount > shown.length && !diagnostic && <li>i jeszcze {formatInteger(faultCount - shown.length)}</li>}
          </ul>
        </>
      )}
      {emptyBeacons > 0 && (
        <Warning>
          Beacony bez modułów: {formatInteger(emptyBeacons)}. Same biorą prąd i niczego nie przyspieszają. Wybierz dla nich moduły albo włóż je w grze.
        </Warning>
      )}
    </>
  );
}

function Products({ products }: { products: TrialProduct[] }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  return (
    <ul className={styles.trialProducts}>
      {products.map((product) => {
        const { itemId, kind, planned, measured } = product;
        return (
          <li key={`${kind}/${itemId}`}>
            <ItemIcon id={itemId} size={24} />
            <span>
              {index.itemName(itemId)}
              {kind === 'RESEARCHED' && <small>zużyte w laboratoriach</small>}
            </span>
            <Meter share={shareOf(product)} label={index.itemName(itemId)} />
            <span className={styles.rate}>
              {formatRate(measured, unitOf(itemId))} z {formatRate(planned, unitOf(itemId))} ({shownShare(product)})
            </span>
          </li>
        );
      })}
    </ul>
  );
}

function Report({ status, report, supply, marks, onMark }: MarkProps & { status: TrialStatus; report: TrialReport; supply: Supply }) {
  const index = useGameIndex();
  const [shown, setShown] = useState<Finding>();
  const { works, notBuilt, lostPorts, shortInputs, findings, gameVersion } = report;
  const missing = Object.entries(notBuilt);
  const verdict = verdictOf(status, report, supply, index);
  return (
    <>
      {works ? (
        <p className={styles.passed}>
          <CircleCheck size={18} aria-hidden />
          {verdict}
        </p>
      ) : (
        <Warning>{verdict}</Warning>
      )}
      {/* They still come from the stock of the first game. */}
      {!report.lacking && <Products products={status.products} />}
      {missing.length > 0 && <Warning>Gra nie postawiła: {missing.map(([name, count]) => `${formatInteger(count)}× ${buildingName(index, name)}`).join(', ')}.</Warning>}
      {lostPorts > 0 && <Warning>Do {formatInteger(lostPorts)} {plural(lostPorts, 'wejścia lub wyjścia', 'wejść lub wyjść', 'wejść lub wyjść')} nie dało się nic podłączyć, więc wynik może być zaniżony.</Warning>}
      {shortInputs.length > 0 && <Warning>{shortInputsText(shortInputs, supply, index)}</Warning>}
      {findings.length > 0 && (
        <FindingList
          findings={findings}
          map="podglądzie"
          shown={shown && marks === shown.places ? shown : undefined}
          onShow={(finding) => {
            setShown(finding);
            onMark(finding?.places);
          }}
        />
      )}
      {!works && !report.lacking && shortInputs.length === 0 && findings.length === 0 && <p className={styles.hint}>Nie widać jednej przyczyny. Wypróbuj fabrykę z innymi dostawami, żeby zobaczyć, czego jej brakuje.</p>}
      <p className={styles.hint}>Wynik z Factorio {gameVersion}. Prąd był bez ograniczeń, a produkty były odbierane na bieżąco.</p>
    </>
  );
}

interface BlueprintTestProps extends MarkProps {
  exported: ExportedBlueprint;
  factory: ExportedFactory;
  /** Puts a repaired factory in the place of this one, or without a blueprint the one from before the repair. */
  onChangeFactory: (changes: RepairChanges, blueprint?: ExportedBlueprint) => void;
}

/** Whether the blueprint is going to work: connections checked every time, a trial in the real game on request, and a repair when either fails. */
export function BlueprintTest({ exported, factory, marks, onMark, onChangeFactory }: BlueprintTestProps) {
  const { plan } = factory;
  const { trial, status, start, stop } = useTrial();
  const repairing = useRepair(factory, onChangeFactory);
  const { repair } = repairing;
  const isRepairing = repair !== undefined && !repair.finished && !repairing.status.error && repairing.status.data?.stage !== 'FAILED';
  const [supply, setSupply] = useState<Supply>(trial?.supply ?? 'FULL');
  const current = trial ? status.data : undefined;
  const isOther = trial !== undefined && trial.text !== exported.text;
  // The report comes before the second game has ended.
  const isRunning = trial !== undefined && !status.error && !(current && (isOver(current) || current.report));
  /** Trains leave with full loads only, so a city takes long to start, and it has no quick trial with items on the belts. */
  const isCity = exported.content.others.some(({ name }) => name === 'locomotive');
  const isStarting = current?.stage === 'STARTING' && !isOther;
  /** With less than it needs, no factory makes the whole plan. */
  const isRepairable = exported.check.state === 'FAULTY' || (!isOther && current?.report?.works === false && trial?.supply !== 'REDUCED');
  const undoRepair = () => {
    onChangeFactory(repair?.finished ? repair.before : { reinforcement: { machines: {}, belts: {} }, compactness: plan.logistics.compactness, cityBlockSize: plan.logistics.cityBlockSize });
    useRepairStore.getState().remember(undefined);
  };
  const repairStart = () => repairing.start.mutate(trial && !isOther ? trial.supply : supply === 'REDUCED' ? 'FULL' : supply);
  if (exported.content.machines.length === 0) return null;
  return (
    <section className={styles.test}>
      <h3>Czy ta fabryka zadziała</h3>
      <Connections check={exported.check} marks={marks} onMark={onMark} />
      <RepairErrors repairing={repairing} />
      {!isRepairing && <Repaired repairing={repairing} isCurrent={!isOther} reinforcement={plan.reinforcement} onUndo={undoRepair} />}
      {isRepairing ? (
        <RepairProgress repairing={repairing} />
      ) : isRunning ? (
        <div className={styles.trialRun} role="status">
          <div className={styles.trialHead}>
            <strong>{STAGES[current?.stage ?? 'WAITING']}</strong>
            <Button icon={Square} disabled={stop.isPending} onClick={() => stop.mutate()}>
              Przerwij próbę
            </Button>
          </div>
          {isOther && <p className={styles.hint}>Ta próba dotyczy poprzedniego blueprintu.</p>}
          {current?.stage === 'PLAYING' && (
            <>
              <Meter share={current.minutes / current.totalMinutes} label="Czas próby" />
              <p className={styles.hint}>
                Minęło {formatInteger(current.minutes)} min gry. {isCity ? 'Miasto z pociągami rozpędza się ponad godzinę gry. Próba skończy się, gdy dojdzie do planu,' : 'Fabryka zaczęła z małym zapasem na taśmach. Próba skończy się, gdy będzie wiadomo, czy trzyma plan bez niego,'} najpóźniej po {formatInteger(current.totalMinutes)} min.
              </p>
              <Products products={current.products} />
            </>
          )}
        </div>
      ) : (
        <>
          {trial && status.error && <ErrorBanner error={status.error} />}
          {!isOther && trial && current?.stage === 'FAILED' && <Warning>{current.problem ?? STAGES.FAILED}</Warning>}
          {!isOther && trial && current?.report && <Report status={current} report={current.report} supply={trial.supply} marks={marks} onMark={onMark} />}
          {isRepairable && <RepairOffer isPending={repairing.start.isPending} onStart={repairStart} />}
          {isStarting && (
            <div className={styles.trialRun} role="status">
              <div className={styles.trialHead}>
                <strong>{STAGES.STARTING}</strong>
                <Button icon={Square} disabled={stop.isPending} onClick={() => stop.mutate()}>
                  Przerwij
                </Button>
              </div>
              <p className={styles.hint}>Fabryka zaczyna teraz tak jak u Ciebie, bez zapasu. Pokażę, {current.report?.works ? 'po jakim czasie dochodzi do planu' : 'ile dokładnie robi'}. Minęło {formatInteger(current.minutes)} min gry. Możesz na to nie czekać.</p>
            </div>
          )}
          <div className={styles.trialStart}>
            <Field label="Surowce w próbie">
              <Select label="Surowce w próbie" value={supply} options={SUPPLIES} onChange={(chosen) => setSupply(chosen as Supply)} />
            </Field>
            <Button icon={FlaskConical} disabled={start.isPending} onClick={() => start.mutate({ plan, exported, supply })}>
              {!isOther && current?.report ? 'Wypróbuj jeszcze raz' : 'Wypróbuj w grze'}
            </Button>
          </div>
          <p className={styles.hint}>
            Program postawi {exported.copies > 1 ? 'jedną z tych fabryk' : 'tę fabrykę'} w prawdziwym Factorio w tle i puści ją w przyspieszeniu. {isCity ? 'Miasto z pociągami rozpędza się ponad godzinę gry, więc werdykt jest po kilku minutach, a dla dużego miasta nawet po dwudziestu.' : 'Werdykt jest po kilkunastu sekundach, a dla bardzo dużej fabryki po minucie lub dwóch.'} Możesz w tym czasie zamknąć to okno.
          </p>
        </>
      )}
      {(start.error ?? stop.error) && <ErrorBanner error={(start.error ?? stop.error) as Error} />}
    </section>
  );
}
