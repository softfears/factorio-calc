import { useState, type ReactNode } from 'react';
import { Field, NumberField, Segmented } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useDesignedPlant } from '../../hooks/usePowerPlants';
import type { PlaceNeed, PlantChoices } from '../../types/powerPlant';
import { formatEnergy, formatPower } from '../../utils/format';
import { missingPlantChoices, orderedMegawatts, type PlantAnswers, type PlantGoal } from '../../utils/powerPlant';
import { BeltPicker } from '../logistics/BeltPicker';
import { SourceIcon } from '../power/PowerEditor';
import power from '../power/power.module.css';
import { PlantResult } from './PlantResult';
import styles from './powerPlant.module.css';

const RESERVES = [
  { value: '0', label: 'Bez zapasu' },
  { value: '0.25', label: '+25%' },
  { value: '0.5', label: '+50%' },
  { value: '1', label: '+100%' },
];
const LARGEST_MEGAWATTS = 100_000;

interface CardProps {
  isChosen: boolean;
  isDisabled?: boolean;
  icon?: ReactNode;
  title: string;
  note?: ReactNode;
  children?: ReactNode;
  onChoose: () => void;
}

function Card({ isChosen, isDisabled, icon, title, note, children, onChoose }: CardProps) {
  return (
    <button type="button" className={icon ? power.source : styles.card} aria-pressed={isChosen} disabled={isDisabled} onClick={onChoose}>
      {icon}
      <span>
        <b>{title}</b>
        {note && <em className={styles.note}>{note}</em>}
        <span>{children}</span>
      </span>
    </button>
  );
}

interface PlantDesignerProps {
  choices: PlantChoices;
  /** Without it the player types the power. */
  need?: PlaceNeed;
}

/** Choices on the left, the finished power plant beside them. */
export function PlantDesigner({ choices, need }: PlantDesignerProps) {
  const index = useGameIndex();
  const { dataset } = index;
  const [answers, setAnswers] = useState<PlantAnswers>(need ? {} : { goal: 'OWN' });
  const change = (part: Partial<PlantAnswers>) => setAnswers((current) => ({ ...current, ...part }));

  const source = choices.sources.find(({ sourceId }) => sourceId === answers.sourceId);
  const category = source && index.powerSources.get(source.sourceId)?.fuelCategory;
  const usual = category && (index.planets.get(choices.planetId ?? '')?.fuels[category] ?? dataset.defaults.fuels[category]);
  const fuels = category
    ? dataset.items
        .filter((item) => item.fuel?.categories.includes(category))
        .sort((a, b) => Number(b.id === usual) - Number(a.id === usual) || (a.fuel?.energyJoules ?? 0) - (b.fuel?.energyJoules ?? 0))
    : [];
  // A single fuel, such as the uranium fuel cell, is no choice.
  const hasFuels = fuels.length > 1;
  const poles = (source?.poles ?? []).flatMap((id) => dataset.electricPoles.filter((pole) => pole.id === id));

  const megawatts = orderedMegawatts(answers, need);
  const missing = missingPlantChoices(answers, source, hasFuels);
  const hasEnough = answers.goal === 'ADD' && answers.reserve !== undefined && megawatts === undefined;
  const order =
    missing.length === 0 && source && megawatts !== undefined
      ? {
          datasetId: dataset.id,
          planetId: choices.planetId,
          sourceId: source.sourceId,
          fuelItemId: hasFuels ? answers.fuelItemId : undefined,
          megawatts,
          beltId: source.usesBelt ? answers.beltId : undefined,
          poles: { poleId: answers.poleId },
        }
      : undefined;
  const design = useDesignedPlant(order);

  const goal = (value: PlantGoal) => ({ isChosen: answers.goal === value, onChoose: () => change({ goal: value }) });
  return (
    <div className={styles.designer}>
      <div className={styles.choices}>
        <Section title="Ile prądu ma dać elektrownia?">
          {need && (
            <div className={styles.cards} role="group" aria-label="Ile prądu">
              <Card title="Dołóż do tego, co mam" note={need.missingWatts > 0 ? `brakuje ${formatPower(need.missingWatts)}` : 'teraz wystarcza'} {...goal('ADD')}>
                Obecne elektrownie zostają, a nowa da resztę.
              </Card>
              <Card title="Zastąp wszystko" note={`${formatPower(need.fullWatts)} dla całej fabryki`} {...goal('REPLACE')}>
                Nowa wystarczy sama, więc stare możesz rozebrać.
              </Card>
              <Card title="Wpiszę sam" {...goal('OWN')}>
                Podasz moc w megawatach.
              </Card>
            </div>
          )}
          {answers.goal === 'OWN' && (
            <Field label="Moc elektrowni (MW)">
              <NumberField
                label="Moc elektrowni (MW)"
                value={answers.megawatts}
                max={LARGEST_MEGAWATTS}
                onChange={(value) => change({ megawatts: value })}
                onClear={() => change({ megawatts: undefined })}
              />
            </Field>
          )}
          {(answers.goal === 'ADD' || answers.goal === 'REPLACE') && (
            <Field label="Zapas na rozbudowę fabryki">
              <Segmented
                label="Zapas na rozbudowę fabryki"
                value={answers.reserve === undefined ? '' : String(answers.reserve)}
                options={RESERVES}
                onChange={(value) => change({ reserve: Number(value) })}
              />
            </Field>
          )}
          {need && answers.goal !== 'OWN' && megawatts !== undefined && (
            <p className={styles.sum}>
              Elektrownia da co najmniej <b>{formatPower(megawatts * 1e6)}</b>.
            </p>
          )}
        </Section>
        <Section title="Jaka elektrownia?">
          <div className={styles.cards} role="group" aria-label="Rodzaj elektrowni">
            {choices.sources.flatMap(({ sourceId }) => {
              const found = index.powerSources.get(sourceId);
              if (!found) return [];
              return (
                <Card
                  key={sourceId}
                  icon={<SourceIcon source={found} />}
                  title={found.name}
                  note={need?.locked.includes(sourceId) ? 'jeszcze niezbadana w tym świecie' : undefined}
                  isChosen={sourceId === answers.sourceId}
                  onChoose={() => change({ sourceId, fuelItemId: undefined, poleId: undefined })}
                >
                  {found.description}
                </Card>
              );
            })}
          </div>
        </Section>
        {hasFuels && (
          <Section title="Czym palić?">
            <div className={styles.small} role="group" aria-label="Paliwo">
              {fuels.map(({ id, name, fuel }) => (
                <Card key={id} icon={<ItemIcon id={id} size={28} />} title={name} isChosen={id === answers.fuelItemId} onChoose={() => change({ fuelItemId: id })}>
                  {formatEnergy(fuel?.energyJoules ?? 0)}
                </Card>
              ))}
            </div>
          </Section>
        )}
        {source?.usesBelt && (
          <Section title="Jaka taśma przywiezie paliwo?">
            <BeltPicker beltId={answers.beltId} onChange={(beltId) => change({ beltId })} />
          </Section>
        )}
        {source && (
          <Section title="Jakie słupy?">
            <div className={styles.small} role="group" aria-label="Słupy">
              {poles.map(({ id, name }) => (
                <Card key={id} icon={<ItemIcon id={id} size={28} />} title={name} isChosen={id === answers.poleId} onChoose={() => change({ poleId: id })} />
              ))}
            </div>
          </Section>
        )}
      </div>
      <div className={styles.result}>
        {missing.length > 0 && (
          <div className={styles.missing} role="status">
            <b>Żeby zobaczyć gotową elektrownię, wybierz jeszcze:</b>
            <ul>
              {missing.map((label) => (
                <li key={label}>{label}</li>
              ))}
            </ul>
          </div>
        )}
        {missing.length === 0 && hasEnough && <p className={styles.missing}>Obecne elektrownie wystarczą nawet z tym zapasem. Wybierz większy zapas albo „Zastąp wszystko”.</p>}
        {source && order && <PlantResult sourceId={source.sourceId} design={design} />}
      </div>
    </div>
  );
}
