import { CircleAlert, CircleCheck, Copy, Info, MapPin, TriangleAlert, Workflow } from 'lucide-react';
import { Button } from '../../components/Button';
import { ItemIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { showError, useToastStore } from '../../stores/toastStore';
import type { Finding, Place } from '../../types/world';
import { cx } from '../../utils/classNames';
import { formatInteger, formatNumber } from '../../utils/format';
import dashboard from '../dashboard/dashboard.module.css';
import { BuildingIcon } from './BuildingIcon';
import { adviceFor, buildingName } from './findingTexts';
import { isExtension } from './useOpenInPlanner';
import styles from './world.module.css';
import { gameLink } from './worldMapView';

const ICONS = { CRITICAL: CircleAlert, WARNING: TriangleAlert, INFO: Info };
const SHOWN_AFFECTED = 8;

async function copyLink(place: Place, surfaceName: string) {
  try {
    await navigator.clipboard.writeText(gameLink(place, surfaceName));
    useToastStore.getState().show({ tone: 'success', message: 'Skopiowano. Wklej to na czacie w grze i kliknij, aby zobaczyć to miejsce.' });
  } catch {
    showError(new Error('Przeglądarka nie pozwoliła skopiować tekstu.'));
  }
}

/** Machines to build in order, and what they can take from the present factory. */
function Steps({ finding }: { finding: Finding }) {
  const index = useGameIndex();
  const { steps, spare, upgrade } = finding;
  return (
    <>
      {steps.length > 0 && (
        <ol className={styles.steps}>
          {steps.map(({ recipeId, machineId, count, perMinute }) => (
            <li key={`${recipeId ?? ''}/${machineId}`}>
              <BuildingIcon id={machineId} size={24} />
              <span>
                <strong>{formatInteger(count)}</strong> × {buildingName(index, machineId)}
              </span>
              {recipeId && (
                <span className={styles.recipe}>
                  <RecipeIcon id={recipeId} size={20} /> {index.recipeName(recipeId)}, {formatNumber(perMinute)}/min
                </span>
              )}
            </li>
          ))}
        </ol>
      )}
      {spare.length > 0 && (
        <p>Składniki, na które fabryka ma już dość maszyn: {spare.map((id) => index.itemName(id)).join(', ')}. Wystarczy je dociągnąć.</p>
      )}
      {upgrade && (
        <p>
          Zamiast dostawiać, możesz wymienić {formatInteger(upgrade.count)} z obecnych maszyn na {buildingName(index, upgrade.machineId)}. Nie
          potrzeba wtedy nowego miejsca.
        </p>
      )}
    </>
  );
}

function Affected({ finding }: { finding: Finding }) {
  const index = useGameIndex();
  const { affected, stopsScience, lost = 0 } = finding;
  if (affected.length === 0) return null;
  const shown = affected.slice(0, SHOWN_AFFECTED);
  return (
    <div>
      <div className={styles.muted}>
        {finding.kind === 'EMPTY_MODULE_SLOTS' ? 'Gdzie' : 'Wstrzymane przez to'}
        {lost >= 1 && ` (strata pracy ${formatInteger(lost)} ${Math.round(lost) === 1 ? 'maszyny' : 'maszyn'}${stopsScience ? ', cierpi też nauka' : ''})`}
      </div>
      <ul className={styles.chips}>
        {shown.map((id) => (
          <li key={id}>
            <RecipeIcon id={id} size={20} /> {index.recipeName(id)}
          </li>
        ))}
        {affected.length > shown.length && <li>i {affected.length - shown.length} innych</li>}
      </ul>
    </div>
  );
}

interface FindingListProps {
  findings: Finding[];
  /** Name of the surface in the game, for links on its chat; missing when the factory stands in no world of the player. */
  surfaceName?: string;
  /** The picture on which places are shown. */
  map?: string;
  /** The finding pointed at on the map. */
  shown?: Finding;
  onShow: (finding: Finding | undefined) => void;
  onPlan?: (finding: Finding) => void;
}

/** Problems from the most serious, each with its cause and what to do. */
export function FindingList({ findings, surfaceName, map = 'mapie', shown, onShow, onPlan }: FindingListProps) {
  const index = useGameIndex();
  if (findings.length === 0) {
    return (
      <p className={dashboard.fine}>
        <CircleCheck size={18} aria-hidden />
        Nic nie wymaga poprawy.
      </p>
    );
  }
  return (
    <ul className={dashboard.issues}>
      {findings.map((finding, position) => {
        const { kind, severity, items, buildingId, places } = finding;
        const { title, why, fix } = adviceFor(finding, index);
        const Icon = ICONS[severity];
        const [place] = places;
        const isShown = finding === shown;
        return (
          <li key={`${kind}/${items.join()}/${buildingId ?? ''}/${finding.status ?? ''}/${place?.x ?? ''}/${place?.y ?? ''}`}>
            <details className={cx(dashboard.issue, dashboard[severity.toLowerCase()])} open={position === 0}>
              <summary>
                <Icon size={18} aria-hidden />
                {items[0] ? <ItemIcon id={items[0]} size={22} /> : buildingId && <BuildingIcon id={buildingId} size={22} />}
                <span>{title}</span>
              </summary>
              <div className={dashboard.issueBody}>
                <p>{why}</p>
                <Affected finding={finding} />
                <p className={styles.fix}>{fix}</p>
                <Steps finding={finding} />
                <div className={styles.buttons}>
                  {onPlan && isExtension(finding) && index.items.has(items[0] ?? '') && (
                    <Button icon={Workflow} onClick={() => onPlan(finding)}>
                      Zaplanuj w planerze
                    </Button>
                  )}
                  {place && (
                    <>
                      <Button icon={MapPin} aria-pressed={isShown} onClick={() => onShow(isShown ? undefined : finding)}>
                        {`${isShown ? 'Ukryj' : 'Pokaż'} na ${map}`}
                      </Button>
                      {surfaceName !== undefined && (
                        <Button variant="ghost" icon={Copy} onClick={() => void copyLink(place, surfaceName)}>
                          Kopiuj miejsce do gry
                        </Button>
                      )}
                    </>
                  )}
                </div>
              </div>
            </details>
          </li>
        );
      })}
    </ul>
  );
}
