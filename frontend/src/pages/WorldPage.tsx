import { WorldReport } from '../features/world/WorldReport';
import { WorldUpload } from '../features/world/WorldUpload';
import { useSelection } from '../hooks/useRoute';
import page from './page.module.css';

/** Uploading a world of the game and the review of its factories. */
export function WorldPage() {
  const [worldId] = useSelection('world');
  return <div className={page.page}>{worldId === undefined ? <WorldUpload /> : <WorldReport key={worldId} worldId={worldId} />}</div>;
}
