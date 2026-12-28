import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';

/** Buildings such as inserters have only the icon of their item. */
export function BuildingIcon({ id, size }: { id: string; size: number }) {
  return useGameIndex().machines.has(id) ? <MachineIcon id={id} size={size} /> : <ItemIcon id={id} size={size} />;
}
