import { useMutation, useQuery } from '@tanstack/react-query';
import { TriangleAlert, Upload } from 'lucide-react';
import { useRef, useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { Checkbox, fieldStyles } from '../../components/fields';
import { MachineIcon, RecipeIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { blueprintApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import { showError, useToastStore } from '../../stores/toastStore';
import type { BlueprintContent, MachineGroup } from '../../types/blueprint';
import type { FactoryLayout } from '../../types/layout';
import { cx } from '../../utils/classNames';
import { formatInteger } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { RecipePicker } from '../recipes/RecipePicker';
import { BlueprintDrawing } from './BlueprintDrawing';
import styles from './blueprints.module.css';

const OTHERS_SHOWN = 6;

function MachineRow({ group, chosenId, onChoose }: { group: MachineGroup; chosenId?: string; onChoose: () => void }) {
  const index = useGameIndex();
  const recipeId = group.recipeId ?? chosenId;
  const beacons = group.setup.beacons?.reduce((sum, { count }) => sum + count, 0) ?? 0;
  const modules = group.setup.modules?.map(({ moduleId, count }) => `${count}× ${index.modules.get(moduleId)?.name ?? moduleId}`) ?? [];
  const equipment = [...modules, ...(beacons > 0 ? [`beacony w zasięgu: ${beacons}`] : [])].join(', ');
  return (
    <li className={styles.group}>
      <MachineIcon id={group.machineId} size={28} />
      <span>
        {formatInteger(group.count)}× {index.machineName(group.machineId)}
        {equipment && <small>{equipment}</small>}
      </span>
      {group.recipeId ? (
        <span className={styles.recipe}>
          <RecipeIcon id={group.recipeId} size={24} />
          {index.recipeName(group.recipeId)}
        </span>
      ) : (
        <Button variant={recipeId ? 'secondary' : 'primary'} onClick={onChoose}>
          {recipeId ? index.recipeName(recipeId) : 'Wybierz recepturę'}
        </Button>
      )}
    </li>
  );
}

function Preview({ content, recipes, onRecipe }: {
  content: BlueprintContent;
  recipes: Record<string, string>;
  onRecipe: (groupId: string, recipeId: string) => void;
}) {
  const index = useGameIndex();
  const [choosing, setChoosing] = useState<MachineGroup>();
  const isGuessed = content.machines.some((group) => group.suggestedRecipeId === recipes[group.id] && group.suggestedRecipeId);
  const isOpen = content.machines.some((group) => !group.recipeId && !recipes[group.id]);
  const possible = choosing
    ? index.dataset.recipes.filter((recipe) => index.machinesFor(recipe).some(({ id }) => id === choosing.machineId))
    : [];
  return (
    <div className={styles.preview}>
      <BlueprintDrawing content={content} recipes={recipes} />
      {content.machines.length > 0 ? (
        <ul>
          {content.machines.map((group) => (
            <MachineRow key={group.id} group={group} chosenId={recipes[group.id]} onChoose={() => setChoosing(group)} />
          ))}
        </ul>
      ) : (
        <p>
          W tym blueprincie nie ma maszyn, na przykład to sam rozdzielacz taśm lub tory. Planer liczy produkcję, więc nie ma czego dodać do
          planu.
        </p>
      )}
      {isGuessed && (
        <p className={styles.hint}>
          Gra nie zapisuje, co wytapiają piece. Program dobrał im receptury po tym, dokąd prowadzą ich taśmy. Kliknij recepturę, żeby ją
          zmienić.
        </p>
      )}
      {isOpen && (
        <p className={styles.hint}>
          Blueprint nie mówi, co robi część maszyn. Gra nigdy nie zapisuje tego dla pieców i wierteł. Wybierz im recepturę, bo maszyny bez
          niej zostaną pominięte.
        </p>
      )}
      {content.others.length > 0 && (
        <p className={styles.hint}>
          Poza tym:{' '}
          {content.others
            .slice(0, OTHERS_SHOWN)
            .map(({ name, count }) => `${index.items.get(name)?.name ?? name.replaceAll('-', ' ')} (${count})`)
            .join(', ')}
          {content.others.length > OTHERS_SHOWN && ' i inne'}.
        </p>
      )}
      {content.warnings.map((warning) => (
        <p key={warning} className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          {warning}
        </p>
      ))}
      {choosing && (
        <RecipePicker
          title={`Co wytwarza: ${index.machineName(choosing.machineId)}`}
          recipes={possible}
          selectedId={recipes[choosing.id]}
          onPick={(recipeId) => onRecipe(choosing.id, recipeId)}
          onClose={() => setChoosing(undefined)}
        />
      )}
    </div>
  );
}

interface BlueprintDialogProps {
  /** Text already pasted or dropped on the canvas; empty to ask for it. */
  initialText: string;
  layout: FactoryLayout;
  onPlace: (fragment: FactoryLayout, joinBus: boolean) => void;
  onClose: () => void;
}

/** Shows what a blueprint from the game contains and puts its machines on the plan. */
export function BlueprintDialog({ initialText, layout, onPlace, onClose }: BlueprintDialogProps) {
  const plan = useProjectStore((state) => state.plan);
  const [text, setText] = useState(initialText);
  const [selected, setSelected] = useState(0);
  const [recipes, setRecipes] = useState<Record<string, string>>({});
  const [joinBus, setJoinBus] = useState(true);
  const fileInput = useRef<HTMLInputElement>(null);
  const reading = useQuery({
    queryKey: ['blueprint', plan.datasetId, text],
    queryFn: () => blueprintApi.read(plan.datasetId, text),
    enabled: text.trim() !== '',
    retry: false,
    gcTime: 0,
  });
  const placing = useMutation({
    mutationFn: () => blueprintApi.place(plan, text, selected, recipes),
    onSuccess: ({ layout: fragment, warnings }) => {
      onPlace(fragment, joinBus);
      if (warnings.length > 0) useToastStore.getState().show({ tone: 'info', message: warnings.join(' ') });
      onClose();
    },
    onError: showError,
  });

  const change = (value: string) => {
    setText(value);
    setSelected(0);
    setRecipes({});
  };
  const blueprints = reading.data ?? [];
  const content = blueprints[selected];
  const chosen = {
    ...Object.fromEntries(content?.machines.flatMap(({ id, suggestedRecipeId }) => (suggestedRecipeId ? [[id, suggestedRecipeId]] : [])) ?? []),
    ...recipes,
  };
  const canPlace = content?.machines.some((group) => group.recipeId ?? chosen[group.id]) ?? false;
  const hasBus = layout.nodes.some((node) => node.type === 'BUS');

  return (
    <Dialog
      title="Blueprint z Factorio"
      onClose={onClose}
      width={blueprints.length > 1 ? 860 : 620}
      footer={
        <>
          {content && (
            <Button variant="ghost" className={styles.back} onClick={() => change('')}>
              Wklej inny
            </Button>
          )}
          <Button variant="primary" disabled={!canPlace || placing.isPending} onClick={() => placing.mutate()}>
            Dodaj do planu
          </Button>
        </>
      }
    >
      {!content && (
        <div className={styles.paste}>
          <p>W Factorio otwórz blueprint lub księgę, wybierz „Eksportuj do tekstu” i skopiuj całość. Potem wklej ją tutaj.</p>
          <textarea
            className={cx(fieldStyles.input, styles.text)}
            aria-label="Tekst blueprintu"
            placeholder="0eNq…"
            rows={5}
            autoFocus
            spellCheck={false}
            value={text}
            onChange={(event) => change(event.target.value)}
          />
          <input
            ref={fileInput}
            type="file"
            accept=".txt,.json,text/plain,application/json"
            hidden
            onChange={(event) => void event.target.files?.[0]?.text().then(change)}
          />
          <Button icon={Upload} onClick={() => fileInput.current?.click()}>
            Wczytaj z pliku
          </Button>
          {reading.isFetching && <p className={styles.hint}>Odczytuję blueprint…</p>}
          {reading.error && <ErrorBanner error={reading.error} />}
        </div>
      )}
      {content && (
        <div className={cx(blueprints.length > 1 && styles.withList)}>
          {blueprints.length > 1 && (
            <ul className={styles.list} aria-label="Blueprinty w księdze">
              {blueprints.map((blueprint) => (
                <li key={blueprint.index}>
                  <button
                    type="button"
                    aria-pressed={blueprint.index === selected}
                    onClick={() => {
                      setSelected(blueprint.index);
                      setRecipes({});
                    }}
                  >
                    {blueprint.label ?? `Blueprint ${blueprint.index + 1}`}
                    <small>{blueprint.book.join(' / ')}</small>
                  </button>
                </li>
              ))}
            </ul>
          )}
          <div>
            <h3 className={styles.name}>{content.label ?? 'Blueprint bez nazwy'}</h3>
            <Preview
              key={selected}
              content={content}
              recipes={chosen}
              onRecipe={(groupId, recipeId) => setRecipes((current) => ({ ...current, [groupId]: recipeId }))}
            />
            {hasBus && canPlace && (
              <Checkbox checked={joinBus} onChange={setJoinBus}>
                Podłącz do magistrali przedmioty, które już nią płyną
              </Checkbox>
            )}
          </div>
        </div>
      )}
    </Dialog>
  );
}
