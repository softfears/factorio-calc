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
        <WorldUpload title="Wgraj swoją bazę, oceń ją i rozbuduj" route="world">
          Aplikacja otworzy kopię zapisu w prawdziwym Factorio i przez 10 minut gry popatrzy, co robi każda maszyna. Potem powie, co hamuje
          fabrykę, da Ci blueprint całej bazy i pomoże ją rozbudować: o kolejne pakiety nauki albo o większą produkcję.
        </WorldUpload>
      ) : (
        <WorldReport key={worldId} worldId={worldId} />
      )}
    </div>
  );
}
