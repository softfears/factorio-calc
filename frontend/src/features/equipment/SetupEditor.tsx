import { Plus, RotateCcw, Trash2 } from 'lucide-react';
import { Button, IconButton } from '../../components/Button';
import { Field, NumberField, Select } from '../../components/fields';
import { MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import type { Machine, Recipe } from '../../types/gameData';
import type { BeaconSelection, MachineSetup } from '../../types/plan';
import { modulesForBeacon, modulesForMachine } from '../../utils/equipment';
import { compactSetup } from '../../utils/plan';
import styles from './equipment.module.css';
import { ModuleSlots } from './ModuleSlots';

const DEFAULT_BEACON_COUNT = 8;

interface SetupEditorProps {
  machine: Machine;
  /** Limits modules to those the recipe accepts and offers its other machines. */
  recipe?: Recipe;
  /** What is set in this place; missing parts are inherited. */
  own: MachineSetup;
  /** What applies after filling in the inherited parts. */
  effective: MachineSetup;
  /** When something else decides about them. */
  hidesBeacons?: boolean;
  /** The best modules that the player has; any when missing. */
  moduleLevel?: number;
  onChange: (setup: MachineSetup | undefined) => void;
}

export function SetupEditor({ machine, recipe, own, effective, hidesBeacons = false, moduleLevel, onChange }: SetupEditorProps) {
  const index = useGameIndex();
  const { dataset } = index;
  const change = (part: MachineSetup) => onChange(compactSetup({ ...own, ...part }));
  const slots = machine.moduleSlots ?? 0;
  const beacons = effective.beacons ?? [];
  const beaconModel = dataset.beacons[0];
  const beaconsApply = !hidesBeacons && machine.acceptsBeacons && beaconModel && (!recipe || (recipe.allowedEffects ?? []).length > 0);
  const changeBeacon = (position: number, beacon: BeaconSelection | undefined) =>
    change({ beacons: beacons.flatMap((entry, i) => (i !== position ? [entry] : beacon ? [beacon] : [])) });

  return (
    <div className={styles.editor}>
      {recipe && (
        <div className={styles.group}>
          <div className={styles.groupHead}>
            <span className={styles.groupTitle}>Maszyna</span>
            <span className={styles.note}>{machine.name}</span>
          </div>
          <div className={styles.machines}>
            {index.machinesFor(recipe).map((option) => (
              <button
                key={option.id}
                type="button"
                className={styles.choice}
                aria-pressed={option.id === machine.id}
                aria-label={option.name}
                onClick={() => onChange(compactSetup({ machineId: option.id, qualityId: own.qualityId }))}
              >
                <MachineIcon id={option.id} size={32} />
              </button>
            ))}
          </div>
        </div>
      )}

      {dataset.qualities.length > 1 && (
        <Field label="Jakość maszyny">
          <Select
            label="Jakość maszyny"
            value={effective.qualityId ?? 'normal'}
            options={dataset.qualities.map(({ id, name }) => ({ value: id, label: name }))}
            onChange={(qualityId) => change({ qualityId })}
          />
        </Field>
      )}

      {slots > 0 && (
        <div className={styles.group}>
          <div className={styles.groupHead}>
            <span className={styles.groupTitle}>Moduły</span>
            {recipe && !own.modules && <span className={styles.note}>z ustawień maszyny</span>}
          </div>
          <ModuleSlots
            slots={slots}
            allowed={modulesForMachine(dataset.modules, machine, recipe)}
            value={effective.modules ?? []}
            level={moduleLevel}
            onChange={(modules) => change({ modules })}
          />
        </div>
      )}

      {beaconsApply && (
        <div className={styles.group}>
          <div className={styles.groupHead}>
            <span className={styles.groupTitle}>Beacony</span>
            {recipe && !own.beacons && beacons.length > 0 && <span className={styles.note}>z ustawień maszyny</span>}
          </div>
          {beacons.map((beacon, position) => {
            const model = index.beacons.get(beacon.beaconId) ?? beaconModel;
            return (
              <div key={position} className={styles.beacon}>
                <div className={styles.groupHead}>
                  <span>{model.name}</span>
                  <IconButton icon={Trash2} label="Usuń beacony" onClick={() => changeBeacon(position, undefined)} />
                </div>
                <div className={styles.numbers}>
                  <Field label="W zasięgu maszyny">
                    <NumberField
                      label="Beacony w zasięgu jednej maszyny"
                      value={beacon.count}
                      min={1}
                      max={100}
                      integer
                      onChange={(count) => changeBeacon(position, { ...beacon, count })}
                    />
                  </Field>
                  <Field label="Maszyn na beacon">
                    <NumberField
                      label="Ile maszyn obsługuje jeden beacon"
                      value={beacon.sharedBy ?? 1}
                      min={1}
                      max={100}
                      integer
                      onChange={(sharedBy) => changeBeacon(position, { ...beacon, sharedBy })}
                    />
                  </Field>
                </div>
                <ModuleSlots
                  slots={model.moduleSlots}
                  allowed={modulesForBeacon(dataset.modules, model)}
                  value={beacon.modules}
                  level={moduleLevel}
                  onChange={(modules) => changeBeacon(position, { ...beacon, modules })}
                />
              </div>
            );
          })}
          <Button
            icon={Plus}
            onClick={() =>
              change({
                beacons: [...beacons, { beaconId: beaconModel.id, count: DEFAULT_BEACON_COUNT, sharedBy: 1, modules: [] }],
              })
            }
          >
            Dodaj beacony
          </Button>
        </div>
      )}

      {slots === 0 && !beaconsApply && <p className={styles.note}>Ta maszyna nie ma gniazd na moduły.</p>}

      {compactSetup(own) && (
        <Button variant="ghost" icon={RotateCcw} onClick={() => onChange(undefined)}>
          Przywróć domyślne
        </Button>
      )}
    </div>
  );
}
