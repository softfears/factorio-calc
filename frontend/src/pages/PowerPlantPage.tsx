import { PenLine } from 'lucide-react';
import { Button } from '../components/Button';
import { ManualPlant } from '../features/powerPlant/ManualPlant';
import { WorldPlant } from '../features/powerPlant/WorldPlant';
import { WorldUpload } from '../features/world/WorldUpload';
import { useSelection } from '../hooks/useRoute';
import page from './page.module.css';

/** Stands in the address in place of a world when the player types the power. */
const BY_HAND = 'bez-swiata';

/** How much electricity a world needs, and a power plant of that size to paste into the game. */
export function PowerPlantPage() {
  const [selected, select] = useSelection('power');
  return (
    <div className={page.page}>
      {selected === undefined && (
        <WorldUpload
          title="Zaprojektuj elektrownię"
          route="power"
          otherWay={
            <div>
              <Button icon={PenLine} onClick={() => select(BY_HAND)}>
                Nie mam zapisu, sam wpiszę moc
              </Button>
            </div>
          }
        >
          Wgraj zapis gry. Aplikacja otworzy jego kopię w prawdziwym Factorio i policzy, ile prądu potrzebuje Twoja fabryka. Potem wybierzesz
          rodzaj elektrowni i dostaniesz gotowy blueprint do wklejenia w grze.
        </WorldUpload>
      )}
      {selected === BY_HAND && <ManualPlant />}
      {selected !== undefined && selected !== BY_HAND && <WorldPlant key={selected} worldId={selected} />}
    </div>
  );
}
