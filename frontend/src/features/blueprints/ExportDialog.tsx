import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, Copy, Download, LoaderCircle } from 'lucide-react';
import { useMemo, useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Checkbox, Segmented, Select } from '../../components/fields';
import { useGameIndex } from '../../hooks/useGameData';
import { useWorldReview } from '../../hooks/useWorlds';
import { cx } from '../../utils/classNames';
import { useProjectStore } from '../../stores/projectStore';
import type { ExportedBlueprint, ExportedFactory, FactoryPart, FactoryStyle, PoleChoice } from '../../types/blueprint';
import type { FactoryLayout } from '../../types/layout';
import type { ProductionPlan } from '../../types/plan';
import type { BaseReference } from '../../types/project';
import type { RepairChanges } from '../../types/repair';
import type { PartStock } from '../../utils/buildingParts';
import { PARTS_LINE } from '../../utils/groups';
import { styleOf } from '../../utils/bus';
import { defenceOf } from '../../utils/defences';
import { baseNodes } from '../../utils/extension';
import { flooringOf } from '../../utils/floorings';
import { downloadBlob, safeFileName } from '../../utils/files';
import { formatPower, plural } from '../../utils/format';
import { removeElements } from '../../utils/layoutEdit';
import { isLab } from '../../utils/research';
import { robotsOf } from '../../utils/robots';
import { separateFactories, type SeparateFactory } from '../../utils/separateFactories';
import { ErrorBanner } from '../calculation/Messages';
import { BesideBase, PlacedGuide } from './BesideBase';
import { BookGuide } from './BookGuide';
import { CityGuide } from './CityGuide';
import { hasReinforcement } from './repairTexts';
import { useLaboratoryPlace } from './useLaboratoryPlace';
import { PlantResult } from '../powerPlant/PlantResult';
import { buildFactory } from './buildFactory';
import { SmeltingComparison } from './SmeltingComparison';
import { useFactoryPower } from './useFactoryPower';
import { useSite } from './useSite';
import { ExportSettings } from './ExportSettings';
import { DIALOG_WIDTH, ExportSummary } from './ExportSummary';
import { PARTS, STYLES } from './exportTexts';
import styles from './blueprints.module.css';

const EVERYTHING = '';
const TRANSFERS = [
  { value: 'BOOK' as const, label: 'W częściach' },
  { value: 'WHOLE' as const, label: 'W całości' },
];

/** Everything that decides how a blueprint is laid out. */
const exportKey = (factory: ExportedFactory) => ['blueprint-export', factory];

/** Name of the surface in the game, for links on its chat. */
function useSurfaceName(base: BaseReference | undefined): string {
  const review = useWorldReview(base?.worldId);
  return review.data?.surfaces.find(({ index }) => index === base?.surface)?.name ?? 'nauvis';
}

interface ExportDialogProps {
  layout: FactoryLayout;
  isBusy: boolean;
  onChangeBelts: (beltId: string) => void;
  /** The plan with another scheme of the laboratories or other modules in their beacons. */
  onArrangeLaboratories: (plan: ProductionPlan) => void;
  onMakeParts: (parts: PartStock) => void;
  onClose: () => void;
}

/** Turns the drawn factory into a blueprint to paste into the game. */
export function ExportDialog({ layout: drawn, isBusy, onChangeBelts, onArrangeLaboratories, onMakeParts, onClose }: ExportDialogProps) {
  const factories = useMemo(() => separateFactories(drawn), [drawn]);
  const present = useMemo(() => baseNodes(drawn), [drawn]);
  const isPresent = ({ nodeIds }: SeparateFactory) => [...nodeIds].some((id) => present.has(id));
  /** What already stands in the game is not what the player came for. */
  const [factoryId, setFactoryId] = useState(() => (present.size > 0 ? factories.findLast((candidate) => !isPresent(candidate))?.id : undefined) ?? EVERYTHING);
  const factory = factories.length > 1 ? factories.find(({ id }) => id === factoryId) : undefined;
  const layout = useMemo(() => (factory ? removeElements(drawn, drawn.nodes.map(({ id }) => id).filter((id) => !factory.nodeIds.has(id)), []) : drawn), [drawn, factory]);
  const index = useGameIndex();
  const { plan: saved, name, updatePlan, settings } = useProjectStore();
  const plan = useMemo(() => ({ ...saved, flooringId: flooringOf(saved, index)?.id, defence: defenceOf(saved, index), robots: robotsOf(saved, index) }), [saved, index]);
  const [poles, setPoles] = useState<PoleChoice>({});
  const [part, setPart] = useState<FactoryPart>(plan.smelting === 'SEPARATE' ? 'WITHOUT_SMELTING' : 'ALL');
  /** Follows the drawing until the player chooses. */
  const [chosenStyle, setChosenStyle] = useState<FactoryStyle>();
  const lineNodes = useMemo(() => new Set(layout.groups?.filter(({ id }) => id.startsWith(PARTS_LINE)).flatMap(({ nodeIds }) => nodeIds)), [layout]);
  /** A line of building parts is always arranged in the same way. */
  const isLineAlone = lineNodes.size > 0 && layout.nodes.every(({ id }) => lineNodes.has(id));
  const style = isLineAlone ? 'COMPACT' : (chosenStyle ?? styleOf(layout, plan.logistics));
  const isCity = style === 'CITY_BLOCKS';
  const partName = (factory?.name ?? name) + PARTS[part].suffix;
  /** The last attempt to copy. Any other text has not been copied yet. */
  const [attempt, setAttempt] = useState<{ text: string; hasFailed: boolean }>();
  const exportedFactory: ExportedFactory = { plan, layout, name: partName, poles: isCity ? {} : poles, part, style };
  const queries = useQueryClient();
  const [includePlant, setIncludePlant] = useState(true);
  const canInclude = !factory && part !== 'SMELTING' && !!plan.power && (plan.power.coverFactory || plan.power.extraMegawatts > 0);
  const plantOnly = canInclude && !layout.nodes.some((node) => {
    const kind = node.recipeId && index.recipes.get(node.recipeId)?.kind;
    return kind === 'CRAFTING' || kind === 'RESEARCH';
  });
  const withPlant = canInclude && (plantOnly || includePlant);
  const exporting = useQuery({
    enabled: !plantOnly,
    queryKey: exportKey(exportedFactory),
    queryFn: ({ signal }) => buildFactory(exportedFactory, signal),
    retry: false,
    gcTime: 0,
    staleTime: Infinity,
    placeholderData: keepPreviousData,
  });
  const exported = plantOnly ? undefined : exporting.data;
  const [isWhole, setIsWhole] = useState(false);
  /** The preview still shows the factory before the last change. */
  const isStale = exporting.isPlaceholderData;
  const { base } = settings;
  const surfaceName = useSurfaceName(base);
  const site = useSite({ base, exported: isStale ? undefined : exported, exportedAt: exporting.dataUpdatedAt, name: partName, flooringId: plan.flooringId });
  const placed = site.placement?.blueprint;
  const book = isWhole ? undefined : placed ? placed.book : exported?.book?.text;
  const factoryText = book ?? placed?.text ?? exported?.text;
  const power = useFactoryPower(plan, partName, withPlant && !isStale && !site.isWaiting ? factoryText : undefined, !isWhole, withPlant);
  const text = withPlant ? power.bundle.data : factoryText;
  const plantError = power.error ?? power.design.error ?? power.bundle.error;
  const [accepted, setAccepted] = useState<string>();
  const broken = exported?.check.state === 'FAULTY';
  const hasBook = placed ? placed.book !== undefined : exported?.book !== undefined;
  const hasLabs = layout.nodes.some(isLab) && part !== 'SMELTING';
  const labs = useLaboratoryPlace(hasLabs);
  const [drawnAt, setDrawnAt] = useState(0);
  if (exported && !isStale && drawnAt !== exporting.dataUpdatedAt) setDrawnAt(exporting.dataUpdatedAt);
  const changeFactory = ({ reinforcement, compactness, cityBlockSize }: RepairChanges, blueprint?: ExportedBlueprint) => {
    const changes = {
      reinforcement: hasReinforcement(reinforcement) ? reinforcement : undefined,
      logistics: { ...plan.logistics, ...(isCity ? { cityBlockSize } : { compactness: compactness ?? plan.logistics.compactness }) },
    };
    // The repair has already laid it out, which takes long for a large factory.
    if (blueprint) queries.setQueryData(exportKey({ ...exportedFactory, plan: { ...plan, ...changes } }), blueprint);
    updatePlan(changes);
  };
  const copied = attempt && attempt.text === text ? (attempt.hasFailed ? 'failed' : 'done') : undefined;
  const copy = () =>
    text && navigator.clipboard.writeText(text).then(
      () => setAttempt({ text, hasFailed: false }),
      () => setAttempt({ text, hasFailed: true }),
    );

  return (
    <Dialog
      title="Fabryka jako blueprint"
      onClose={onClose}
      width={DIALOG_WIDTH}
      isTall
      footer={
        exported && text && (!broken || accepted === text) &&
        !isStale &&
        !site.isWaiting && (
          <>
            <Button
              variant="ghost"
              icon={Download}
              className={styles.back}
              onClick={() => downloadBlob(new Blob([text], { type: 'text/plain' }), `${safeFileName(withPlant ? partName + ' + elektrownia' : partName)}.txt`)}
            >
              Pobierz plik
            </Button>
            <Button variant="primary" icon={copied === 'done' ? Check : Copy} onClick={() => void copy()}>
              {copied === 'done' ? 'Skopiowano' : withPlant ? 'Kopiuj fabrykę i elektrownię' : book ? 'Kopiuj książkę blueprintów' : 'Kopiuj blueprint'}
            </Button>
          </>
        )
      }
    >
      <div className={styles.workspace}>
        <div className={styles.settings}>
          {factories.length > 1 && (
            <section className={styles.factories}>
              <h3>Co przenieść</h3>
              <Select
                label="Co przenieść"
                value={factory?.id ?? EVERYTHING}
                options={[{ value: EVERYTHING, label: present.size > 0 ? 'Wszystko, razem z obecną bazą ułożoną od nowa' : 'Wszystko z planu' }, ...factories.map((one, position) => ({ value: one.id, label: `${position + 1}. ${one.name}${isPresent(one) ? ', ułożona od nowa' : ''}` }))]}
                onChange={(id) => setFactoryId(id)}
              />
            </section>
          )}
          {canInclude && !plantOnly && (
            <Checkbox checked={includePlant} onChange={setIncludePlant}>Dołącz elektrownię do książki</Checkbox>
          )}
          {exported && !isStale && !isCity && part === 'ALL' && plan.smelting !== 'SEPARATE' &&
            layout.nodes.some((node) => node.recipeId && index.recipes.get(node.recipeId)?.categories.includes('smelting')) && (
              <SmeltingComparison factory={exportedFactory} original={exported} onChoose={(choice, blueprint) => {
                queries.setQueryData(exportKey(choice), blueprint);
                updatePlan({ smelting: choice.plan.smelting, laboratoryPlace: choice.plan.laboratoryPlace });
              }} />
            )}
          {!plantOnly && <ExportSettings
            plan={plan}
            layout={layout}
            style={style}
            part={part}
            poles={poles}
            hasLine={lineNodes.size > 0}
            isLineAlone={isLineAlone}
            hasLabs={hasLabs}
            isBusy={isBusy}
            onChange={(choices) => {
              if (choices.style) setChosenStyle(choices.style);
              if (choices.part) setPart(choices.part);
              if (choices.poles) setPoles(choices.poles);
            }}
            onChangeBelts={onChangeBelts}
            onArrangeLaboratories={onArrangeLaboratories}
            onMoveLaboratories={labs.move}
          />}
        </div>
        <div className={styles.result}>
          {withPlant && (
            <>
              {plantError ? <ErrorBanner error={plantError} /> : power.calculating || power.design.isFetching || power.bundle.isFetching ? (
                <p role="status">Przygotowuję elektrownię…</p>
              ) : !power.order ? (
                <p role="alert">Brak zapotrzebowania na prąd. Ustaw dodatkową moc lub wyłącz dołączanie elektrowni.</p>
              ) : null}
              {power.plant && power.order && (
                <details open={plantOnly || !!exporting.error}>
                  <summary>Elektrownia {formatPower(power.design.data?.watts ?? 0)} · podgląd, zasilanie i osobny blueprint</summary>
                  <PlantResult sourceId={power.order.sourceId} design={power.design} />
                </details>
              )}
              {power.bundle.data && <p className={styles.steps}>
                W Factorio wybierz „Zaimportuj kod” (Import string). W książce otwórz najpierw fabrykę, potem elektrownię.
                Postaw elektrownię na wolnym terenie i połącz słupy obu sieci. Sprawdź w podglądzie elektrowni, czego potrzebuje do rozruchu.
                {power.order?.sourceId === 'nuclear' && ' Doprowadź wodę do wejść rur i przenieś ogniwa uranowe do skrzyń przy reaktorach.'}
                {power.plant && power.plant.copies > 1 && <strong> Liczba kopii elektrowni do postawienia: {power.plant.copies}.</strong>}
              </p>}
            </>
          )}
          {exporting.isFetching && (
            <p className={styles.waiting} role="status">
              <LoaderCircle size={22} aria-hidden />
              <span>
                {STYLES[style].wait}
                <small>Duża fabryka może zająć nawet półtorej minuty, a z największą kompaktowością jeszcze dłużej.</small>
              </span>
            </p>
          )}
          {exporting.error && <ErrorBanner error={exporting.error} />}
          {exported && (
            <div className={cx(isStale && styles.stale)} inert={isStale}>
              {broken && text && (
                <div role="alert">
                  <p>Wykryte błędy połączeń ({exported.check.faultCount}). Sprawdź zaznaczone miejsca lub użyj opcji „Napraw fabrykę”.</p>
                  <Checkbox checked={accepted === text} onChange={(checked) => setAccepted(checked ? text : undefined)}>
                    Chcę wyeksportować ten układ mimo błędów
                  </Checkbox>
                </div>
              )}
              <p className={styles.steps}>
                {!withPlant && !book && !placed && 'Skopiuj blueprint, a w Factorio kliknij ikonę importu tekstu (Import string) na pasku skrótów u dołu ekranu i wklej go. '}
                Układ na
                siatce dobiera program, więc wygląda inaczej niż schemat w planerze. Maszyny mają już ustawione receptury. {isCity
                  ? 'Jest ich o 15–50% więcej, niż wymaga plan, bo miasto musi najpierw zapełnić skrzynie na stacjach. '
                  : 'Tam, gdzie plan zajmuje je cały czas, jest ich o około 5% więcej, żeby fabryka szybciej się rozpędziła. '}
                Dla czerwonych pakietów dodaję 50% montowni, dla zielonych 25%, zaokrąglając w górę. Piece w grze nie mają
                takiego ustawienia: same zaczną wytapiać to, co przywiezie taśma.
              </p>
              {base && site.isPossible && <BesideBase base={base} site={site} surfaceName={surfaceName} />}
              {placed && !hasBook && <PlacedGuide parts={1} />}
              {hasBook && (
                <div className={styles.part}>
                  <Segmented
                    label="Jak przenieść do gry"
                    value={isWhole ? 'WHOLE' : 'BOOK'}
                    options={TRANSFERS}
                    onChange={(chosen) => setIsWhole(chosen === 'WHOLE')}
                  />
                  {isWhole ? (
                    <p className={styles.hint}>
                      Factorio stawia budynki tylko tam, gdzie teren jest odkryty i właśnie widoczny, na przykład przez radar. Tak duży blueprint może się więc nie wkleić.
                    </p>
                  ) : placed ? (
                    <PlacedGuide parts={placed.parts.length} />
                  ) : (
                    exported.book && <BookGuide book={exported.book} nested={withPlant} />
                  )}
                </div>
              )}
              {isCity && <CityGuide />}
              {exported.copies > 1 && (
                <p className={styles.steps}>
                  <strong>
                    {book ? `Wklej wszystkie części ${exported.copies} razy. Każdą kolejną fabrykę zacznij od części 1 na wolnym kwadracie obok poprzedniej.` : `Wklej ten blueprint ${exported.copies} razy, jeden obok drugiego.`}
                  </strong>{' '}
                  Cała fabryka nie zmieści się w jednym, więc podzieliłem ją na {exported.copies} {plural(exported.copies, 'taką samą część', 'takie same części', 'takich samych części')}. Liczby
                  niżej dotyczą jednej z nich.
                </p>
              )}
              {hasLabs && (
                <p className={styles.steps}>
                  {isCity ? 'Pakiety przyjeżdżają do laboratoriów pociągami. ' : ''}
                  {isCity ? 'Na miejscu jadą' : 'Pakiety jadą do laboratoriów'} wspólnymi taśmami, po dwa rodzaje na taśmie, każdy na swoim pasie. Blueprint nie
                  zapamiętuje badania, więc technologię wybierz w grze (klawisz T). Możesz ją zmieniać bez przebudowy.
                </p>
              )}
              {copied === 'failed' && <p role="alert">Przeglądarka nie pozwoliła na kopiowanie. Pobierz plik i skopiuj jego treść.</p>}
              <ExportSummary includesPlant={!!power.bundle.data} factory={exportedFactory} onChangeFactory={changeFactory} exported={exported} style={style} showsParts={!isWhole && !placed} labs={labs} drawnAt={drawnAt} onMakeParts={onMakeParts} />
            </div>
          )}
        </div>
      </div>
    </Dialog>
  );
}
