import { useMutation } from '@tanstack/react-query';
import { Copy, Download, Hammer, LayoutGrid } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Field, Select } from '../../components/fields';
import { ItemIcon } from '../../components/GameIcon';
import { Section } from '../../components/Section';
import { useGameIndex } from '../../hooks/useGameData';
import { useBase } from '../../hooks/useWorlds';
import { worldApi } from '../../services/api';
import { showError, useToastStore } from '../../stores/toastStore';
import type { BaseBlueprint, SurfaceReview } from '../../types/world';
import { downloadBlob, safeFileName } from '../../utils/files';
import { formatInteger, formatNumber, plural } from '../../utils/format';
import { EXPORT, EXTENSION } from '../planner/dialogs';
import styles from './world.module.css';
import type { useOpenInPlanner } from './useOpenInPlanner';

const BARE = '';

interface BaseSectionProps {
  worldId: string;
  worldName: string;
  surface: SurfaceReview;
  planner: ReturnType<typeof useOpenInPlanner>;
}

/** From the base in the game to a larger one: its blueprint, and ways to go on from it in the planner. */
export function BaseSection({ worldId, worldName, surface, planner }: BaseSectionProps) {
  const index = useGameIndex();
  const base = useBase({ worldId, surface: surface.index }).data;
  const [flooringId, setFlooringId] = useState(BARE);
  const [written, setWritten] = useState<BaseBlueprint>();
  const writing = useMutation({
    mutationFn: () => worldApi.blueprint(worldId, surface.index, flooringId || undefined),
    onError: showError,
  });
  const take = async (onReady: (blueprint: BaseBlueprint) => Promise<void> | void) => {
    try {
      const blueprint = await writing.mutateAsync();
      setWritten(blueprint);
      await onReady(blueprint);
    } catch {
      // Shown by the mutation.
    }
  };
  const textOf = ({ book, text }: BaseBlueprint) => book ?? text;
  const copy = (blueprint: BaseBlueprint) =>
    navigator.clipboard.writeText(textOf(blueprint)).then(
      () => useToastStore.getState().show({ tone: 'success', message: 'Skopiowano. W grze kliknij „Zaimportuj kod” (Import string) i wklej.' }),
      () => showError(new Error('Przeglądarka nie pozwoliła skopiować tekstu. Pobierz plik i skopiuj jego treść.')),
    );
  const download = (blueprint: BaseBlueprint) => downloadBlob(new Blob([textOf(blueprint)], { type: 'text/plain' }), `${safeFileName(worldName)}.txt`);
  if (!base) return null;
  const made = base.packs.filter(({ perMinute }) => perMinute > 0);
  const { floorings } = index.dataset;
  return (
    <Section title="Rozbuduj tę bazę">
      <div className={styles.base}>
        <div className={styles.basePart}>
          {made.length > 0 ? (
            <>
              <p>Baza daje teraz na minutę:</p>
              <ul className={styles.basePacks}>
                {made.map(({ itemId, perMinute }) => (
                  <li key={itemId} title={index.itemName(itemId)}>
                    <ItemIcon id={itemId} size={32} />
                    <b>{formatNumber(Math.round(perMinute * 10) / 10)}</b>
                  </li>
                ))}
              </ul>
            </>
          ) : (
            <p>Baza nie robi jeszcze pakietów nauki.</p>
          )}
          <p className={styles.muted}>
            Dodaj kolejne pakiety albo zwiększ te, które masz. Program policzy, czego brakuje, i ułoży nową fabrykę jako main bus albo zwartą, z laboratoriami, podłożem,
            obroną i robotami, jeśli je wybierzesz. {base.hasTerrain && 'Znajdzie też wolne miejsce obok bazy.'}
          </p>
          <div className={styles.baseActions}>
            <Button variant="primary" icon={Hammer} disabled={planner.isLoading} onClick={() => planner.open({ surface, dialog: EXTENSION })}>
              Dodaj pakiety lub zwiększ produkcję
            </Button>
            <Button
              icon={LayoutGrid}
              disabled={planner.isLoading}
              title="Te same maszyny i receptury, na nowo ułożone jako main bus albo zwarta fabryka"
              onClick={() => planner.open({ surface, dialog: EXPORT })}
            >
              Ułóż tę samą bazę od nowa
            </Button>
          </div>
        </div>
        <div className={styles.basePart}>
          <h3>Blueprint całej bazy</h3>
          {base.hasBlueprint ? (
            <>
              <p className={styles.muted}>Wszystko tak, jak stoi w grze: maszyny z recepturami i modułami, taśmy, filtry, obwody, tory. Pojazdy, roboty i zawartość skrzyń zostają w grze.</p>
              {floorings.length > 0 && !surface.platform && (
                <Field label="Podłoże pod bazą">
                  <Select
                    label="Podłoże pod bazą"
                    value={flooringId}
                    options={[{ value: BARE, label: 'Bez dodatkowego podłoża' }, ...floorings.map(({ id, name }) => ({ value: id, label: name }))]}
                    onChange={setFlooringId}
                  />
                </Field>
              )}
              <div className={styles.baseActions}>
                <Button icon={Copy} disabled={writing.isPending} onClick={() => void take(copy)}>
                  Kopiuj blueprint bazy
                </Button>
                <Button icon={Download} disabled={writing.isPending} onClick={() => void take(download)}>
                  Pobierz plik
                </Button>
              </div>
              {written && (
                <p className={styles.muted} role="status">
                  {formatInteger(written.buildings)} {plural(written.buildings, 'budynek', 'budynki', 'budynków')}.
                  {written.parts.length > 1 &&
                    ` Baza jest duża, więc dostajesz książkę schematów z ${written.parts.length} częściami po ${written.size} × ${written.size} pól. Nazwa każdej mówi, gdzie ją wkleić.`}
                  {written.cutWires > 0 && ` Na stykach części trzeba połączyć na nowo przewody obwodów (${written.cutWires}).`}
                </p>
              )}
            </>
          ) : (
            <p className={styles.muted}>Ten świat był wgrany, zanim program umiał zapisać blueprint bazy. Wgraj go jeszcze raz.</p>
          )}
        </div>
      </div>
    </Section>
  );
}
