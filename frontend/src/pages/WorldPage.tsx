import { WorldReport } from '../features/world/WorldReport';
import { WorldUpload } from '../features/world/WorldUpload';
import { useSelection } from '../hooks/useRoute';
import page from './page.module.css';

/** Uploading a world of the game and the review of its factories. */
export function WorldPage() {
  const [worldId] = useSelection('world');
  return (
    <div className={page.page}>
      {worldId === undefined ? (
        <WorldUpload title="Oceń swoją fabrykę" route="world">
          Wgraj zapis gry. Aplikacja otworzy jego kopię w prawdziwym Factorio, przez 10 minut gry popatrzy, co robi każda maszyna, i powie, co
          hamuje fabrykę i co dobudować.
        </WorldUpload>
      ) : (
        <WorldReport key={worldId} worldId={worldId} />
      )}
    </div>
  );
}
