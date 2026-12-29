import { Copy, LocateFixed } from 'lucide-react';
import { useMemo } from 'react';
import { Button } from '../../components/Button';
import { Checkbox, Segmented } from '../../components/fields';
import { useWorldMap } from '../../hooks/useWorlds';
import { showError, useToastStore } from '../../stores/toastStore';
import type { BaseReference } from '../../types/project';
import { formatInteger, plural } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { WorldMapView } from '../world/WorldMapView';
import { gameLink } from '../world/worldMapView';
import styles from './blueprints.module.css';
import type { Site } from './useSite';

const PLACES = [
  { value: 'BESIDE' as const, label: 'Obok mojej bazy' },
  { value: 'ANYWHERE' as const, label: 'Sam wybiorę w grze' },
];

interface BesideBaseProps {
  base: BaseReference;
  site: Site;
  surfaceName: string;
}

/** Shows where the new factory will stand in the player's world. */
export function BesideBase({ base, site, surfaceName }: BesideBaseProps) {
  const { isBeside, placement, chosen, isWaiting } = site;
  const map = useWorldMap(base.worldId);
  const area = useMemo(() => placement && { x: placement.x, y: placement.y, width: placement.width, height: placement.height }, [placement]);
  const middle = area && { x: area.x + area.width / 2, y: area.y + area.height / 2 };
  const copyPlace = async () => {
    if (!middle) return;
    try {
      await navigator.clipboard.writeText(gameLink(middle, surfaceName));
      useToastStore.getState().show({ tone: 'success', message: 'Skopiowano. Wklej to na czacie w grze i kliknij, aby zobaczyć to miejsce.' });
    } catch {
      showError(new Error('Przeglądarka nie pozwoliła skopiować tekstu.'));
    }
  };
  return (
    <section className={styles.site}>
      <h3>Gdzie postawić nową fabrykę</h3>
      <Segmented label="Gdzie postawić nową fabrykę" value={isBeside ? 'BESIDE' : 'ANYWHERE'} options={PLACES} onChange={(value) => site.setIsBeside(value === 'BESIDE')} />
      {!isBeside && <p className={styles.hint}>Wkleisz ją w dowolnym miejscu mapy, tak jak każdy inny blueprint.</p>}
      {isBeside && (
        <>
          {site.error && (
            <>
              <ErrorBanner error={site.error} />
              {chosen && <Button onClick={() => site.setChosen(undefined)}>Znajdź miejsce samodzielnie</Button>}
            </>
          )}
          {area && (
            <p className={styles.hint}>
              Zaznaczony prostokąt to wolne miejsce na nową fabrykę, bez wody, klifów, złóż i budynków. Kliknij na mapie, żeby postawić ją gdzie indziej.
            </p>
          )}
          {map.data && !site.error && (
            <div className={styles.siteMap}>
              <WorldMapView map={map.data} surface={base.surface} area={area} isAreaBad={placement && !placement.isFree} onPick={(at) => area && site.setChosen({ x: at.x - area.width / 2, y: at.y - area.height / 2 })} />
            </div>
          )}
          {placement && !placement.isFree && (
            <p className={styles.warning} role="alert">
              Tu coś stoi na drodze: woda, klif, złoże, budynek albo wrogowie. Część fabryki się nie wklei. Wybierz inne miejsce.
            </p>
          )}
          {placement?.isFree && !placement.isExplored && (
            <p className={styles.warning}>Część tego terenu nie jest jeszcze odkryta. Zanim wkleisz blueprint, podejdź tam albo postaw radar.</p>
          )}
          {placement && (
            <div className={styles.siteTools}>
              {chosen && (
                <Button icon={LocateFixed} onClick={() => site.setChosen(undefined)}>
                  Wróć do najbliższego wolnego miejsca
                </Button>
              )}
              <Button icon={Copy} onClick={() => void copyPlace()}>
                Kopiuj miejsce na czat gry
              </Button>
            </div>
          )}
          <Checkbox checked={site.withBase} onChange={site.setWithBase}>
            Dołącz obecną bazę do blueprintu
          </Checkbox>
          <p className={styles.hint}>
            {site.withBase
              ? `Baza i nowa fabryka będą w jednym blueprincie${placement && !isWaiting ? `: ${formatInteger(placement.blueprint.buildings)} ${plural(placement.blueprint.buildings, 'budynek', 'budynki', 'budynków')}` : ''}. Przydaje się w nowym świecie na tej samej mapie.`
              : 'W swoim świecie bazę już masz, więc wystarczy sama nowa fabryka.'}
          </p>
        </>
      )}
    </section>
  );
}

/** How to paste a blueprint that knows its place. */
export function PlacedGuide({ parts }: { parts: number }) {
  return (
    <ol className={styles.placedGuide}>
      <li>Wejdź do gry w tym samym świecie. Pokaż na mapie miejsce z prostokąta: przycisk „Kopiuj miejsce na czat gry” daje link, który tam prowadzi.</li>
      <li>
        Kliknij na pasku skrótów „Zaimportuj kod” (Import string), wklej i zatwierdź.
        {parts > 1 && ` Dostaniesz książkę schematów, w której jest ${parts} ${plural(parts, 'część', 'części', 'części')}.`}
      </li>
      <li>
        Kliknij gdziekolwiek w okolicy tego miejsca. Fabryka <strong>sama wskoczy</strong> dokładnie tam, gdzie pokazuje mapa. Na drzewa i skały wklejaj z wciśniętym <kbd>Shift</kbd>.
      </li>
      {parts > 1 && (
        <li>
          Przytrzymaj <kbd>Shift</kbd> i przekręć kółko myszy, żeby wziąć następną część, i znów kliknij. Każda trafi na swoje miejsce. Jeśli któraś się nie wkleja, teren jest zasłonięty: podejdź bliżej albo postaw radar.
        </li>
      )}
      <li>Doprowadź do wejść taśmy z listy „Doprowadź”, na przykład z obecnej bazy, i podłącz prąd.</li>
    </ol>
  );
}
