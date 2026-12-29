import { useState } from 'react';
import { Button } from '../../components/Button';
import { Select } from '../../components/fields';
import { GameIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { GameModule } from '../../types/gameData';
import type { ModuleSelection } from '../../types/plan';
import { formatSignedPercent } from '../../utils/format';
import { EFFECT_LABELS } from '../../utils/labels';
import { fromSlots, toSlots } from '../../utils/equipment';
import styles from './equipment.module.css';

const NORMAL = 'normal';

function describe(module: GameModule): string {
  const effects = Object.entries(module.effects).map(
    ([effect, value]) => `${EFFECT_LABELS[effect as keyof typeof EFFECT_LABELS]} ${formatSignedPercent(value)}`,
  );
  return `${module.name}: ${effects.join(', ')}`;
}

interface ModuleSlotsProps {
  slots: number;
  allowed: GameModule[];
  value: ModuleSelection[];
  /** The best modules that the player has; any when missing. */
  level?: number;
  onChange: (value: ModuleSelection[]) => void;
}

/** Slots of a machine or beacon. A click on a module fills the next free slot, a click on a slot empties it. */
export function ModuleSlots({ slots, allowed, value, level = Infinity, onChange }: ModuleSlotsProps) {
  const { modules, qualities, dataset } = useGameIndex();
  const [qualityId, setQualityId] = useState(NORMAL);
  const filled = toSlots(value);
  const last = filled.at(-1);
  const hasRoom = filled.length < slots;
  const owned = allowed.filter(({ tier }) => tier <= level);

  return (
    <div className={styles.group}>
      <div className={styles.slots}>
        {Array.from({ length: Math.max(slots, filled.length) }, (_, position) => {
          const entry = filled[position];
          const module = entry && modules.get(entry.moduleId);
          const quality = entry?.qualityId ? qualities.get(entry.qualityId) : undefined;
          return (
            <button
              key={position}
              type="button"
              className={styles.slot}
              disabled={!entry}
              aria-label={entry ? `Wyjmij ${module?.name ?? entry.moduleId}` : 'Wolne gniazdo'}
              title={entry ? `Wyjmij ${module?.name ?? entry.moduleId}${quality ? ` (${quality.name})` : ''}` : 'Wolne gniazdo'}
              onClick={() => onChange(fromSlots(filled.filter((_slot, index) => index !== position)))}
            >
              {entry && <GameIcon icon={module?.icon} name={module?.name ?? entry.moduleId} size={28} />}
              {quality && quality.level > 0 && <span className={styles.quality} style={{ background: quality.color }} />}
            </button>
          );
        })}
      </div>
      {allowed.length === 0 ? (
        <p className={styles.note}>Ta receptura nie przyjmuje żadnych modułów.</p>
      ) : (
        <>
          <div className={styles.palette}>
            {owned.map((module) => (
              <button
                key={module.id}
                type="button"
                className={styles.module}
                disabled={!hasRoom}
                title={describe(module)}
                aria-label={`Włóż ${module.name}`}
                onClick={() =>
                  onChange(
                    fromSlots([...filled, { moduleId: module.id, qualityId: qualityId === NORMAL ? undefined : qualityId }]),
                  )
                }
              >
                <GameIcon icon={module.icon} name={module.name} />
              </button>
            ))}
          </div>
          {owned.length < allowed.length && (
            <p className={styles.note}>Tylko moduły do poziomu {level}, bo taki poziom jest wybrany w „Moduły w maszynach” albo w Ustawieniach.</p>
          )}
          {last && hasRoom && (
            <Button
              onClick={() => onChange(fromSlots([...filled, ...Array.from({ length: slots - filled.length }, () => last)]))}
            >
              Wypełnij pozostałe gniazda
            </Button>
          )}
          {dataset.qualities.length > 1 && (
            <Select
              label="Jakość wkładanych modułów"
              value={qualityId}
              options={dataset.qualities.map(({ id, name }) => ({ value: id, label: `Jakość modułów: ${name}` }))}
              onChange={setQualityId}
            />
          )}
        </>
      )}
    </div>
  );
}
