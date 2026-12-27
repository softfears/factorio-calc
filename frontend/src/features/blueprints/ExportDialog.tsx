import { useQuery } from '@tanstack/react-query';
import { Check, Copy, Download, TriangleAlert } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { Dialog } from '../../components/Dialog';
import { ItemIcon, MachineIcon } from '../../components/GameIcon';
import { useGameIndex } from '../../hooks/useGameData';
import { useUnitOf } from '../../hooks/useUnitOf';
import { blueprintApi } from '../../services/api';
import { useProjectStore } from '../../stores/projectStore';
import type { BlueprintPort, ExportedBlueprint, OmissionReason } from '../../types/blueprint';
import type { FactoryLayout } from '../../types/layout';
import { groupPorts } from '../../utils/blueprintPorts';
import { downloadBlob, safeFileName } from '../../utils/files';
import { formatInteger, formatRate, plural } from '../../utils/format';
import { ErrorBanner } from '../calculation/Messages';
import { BlueprintDrawing } from './BlueprintDrawing';
import styles from './blueprints.module.css';

const PREVIEW = { width: 820, height: 420 };
const NO_RECIPES = {};

const REASONS: Record<OmissionReason, string> = {
  NEEDS_PLACE: 'miejsce zależy od złoża, wody lub gleby',
  POWER_PLANT: 'elektrownię zbuduj osobno i podłącz ją do słupów',
  NEEDS_SORTING: 'produkty wychodzą wymieszane, więc trzeba je sortować',
  ROCKET: 'silos z otoczeniem ustaw ręcznie',
  TOO_MANY_ITEMS: 'za dużo różnych składników na jeden rząd maszyn',
};

function Ports({ title, ports, isInput }: { title: string; ports: BlueprintPort[]; isInput: boolean }) {
  const index = useGameIndex();
  const unitOf = useUnitOf();
  const groups = groupPorts(ports, isInput);
  if (groups.length === 0) return null;
  return (
    <section>
      <h3>{title}</h3>
      <ol className={styles.ports}>
        {groups.map(({ itemId, perSecond, count }, at) => (
          <li key={at}>
            <ItemIcon id={itemId} size={24} />
            <span>
              {index.itemName(itemId)}
              {count > 1 && <small>{`${count} ${plural(count, 'taśma', 'taśmy', 'taśm')}`}</small>}
            </span>
            <span className={styles.rate}>{formatRate(perSecond, unitOf(itemId))}</span>
          </li>
        ))}
      </ol>
    </section>
  );
}

function Summary({ exported }: { exported: ExportedBlueprint }) {
  const index = useGameIndex();
  const { content, ports, omissions, warnings } = exported;
  return (
    <div className={styles.preview}>
      <BlueprintDrawing content={content} recipes={NO_RECIPES} largest={PREVIEW} />
      <p className={styles.hint}>
        Zajmuje {formatInteger(content.width)} × {formatInteger(content.height)} pól. Wejścia są u góry, wyjścia u dołu.
      </p>
      {warnings.map((warning) => (
        <p key={warning} className={styles.warning}>
          <TriangleAlert size={16} aria-hidden />
          {warning}
        </p>
      ))}
      <div className={styles.columns}>
        <Ports title="Doprowadź, od lewej" ports={ports} isInput />
        <Ports title="Odbierz, od lewej" ports={ports} isInput={false} />
      </div>
      {omissions.length > 0 && (
        <section>
          <h3>Postaw w grze ręcznie</h3>
          <ul>
            {omissions.map(({ nodeId, machineId, recipeId, count, reason }) => (
              <li key={nodeId} className={styles.group}>
                <MachineIcon id={machineId} size={28} />
                <span>
                  {formatInteger(count)}× {index.machineName(machineId)}
                  <small>{REASONS[reason]}</small>
                </span>
                <span>{index.recipeName(recipeId)}</span>
              </li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

/** Turns the drawn factory into a blueprint to paste into the game. */
export function ExportDialog({ layout, onClose }: { layout: FactoryLayout; onClose: () => void }) {
  const { plan, name } = useProjectStore();
  const [copied, setCopied] = useState<'done' | 'failed'>();
  const exporting = useQuery({
    queryKey: ['blueprint-export', plan, layout, name],
    queryFn: ({ signal }) => blueprintApi.export(plan, layout, name, signal),
    retry: false,
    gcTime: 0,
    staleTime: Infinity,
  });
  const exported = exporting.data;
  const copy = (text: string) =>
    navigator.clipboard.writeText(text).then(
      () => setCopied('done'),
      () => setCopied('failed'),
    );

  return (
    <Dialog
      title="Fabryka jako blueprint"
      onClose={onClose}
      width={900}
      footer={
        exported && (
          <>
            <Button
              variant="ghost"
              icon={Download}
              className={styles.back}
              onClick={() => downloadBlob(new Blob([exported.text], { type: 'text/plain' }), `${safeFileName(name)}.txt`)}
            >
              Pobierz plik
            </Button>
            <Button variant="primary" icon={copied === 'done' ? Check : Copy} onClick={() => void copy(exported.text)}>
              {copied === 'done' ? 'Skopiowano' : 'Kopiuj blueprint'}
            </Button>
          </>
        )
      }
    >
      {exporting.isFetching && <p className={styles.hint}>Układam maszyny, taśmy i rury…</p>}
      {exporting.error && <ErrorBanner error={exporting.error} />}
      {exported && (
        <>
          <p className={styles.steps}>
            Skopiuj blueprint, a w Factorio kliknij ikonę importu tekstu (Import string) na pasku skrótów u dołu ekranu i wklej go. Układ na
            siatce dobiera program, więc wygląda inaczej niż schemat w planerze.
          </p>
          {copied === 'failed' && <p role="alert">Przeglądarka nie pozwoliła na kopiowanie. Pobierz plik i skopiuj jego treść.</p>}
          <Summary exported={exported} />
        </>
      )}
    </Dialog>
  );
}
