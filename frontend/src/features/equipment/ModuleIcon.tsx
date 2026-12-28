import { GameIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';

export function ModuleIcon({ id, size }: { id: string; size: number }) {
  const module = useGameIndex().modules.get(id);
  return <GameIcon icon={module?.icon} name={module?.name ?? id} size={size} />;
}
