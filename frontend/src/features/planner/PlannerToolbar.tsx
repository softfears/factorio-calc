import { ClipboardPaste, Gamepad2, Gauge, Maximize, PanelRight, Plus, Redo2, Trash2, Undo2, WandSparkles, Workflow, Wrench } from 'lucide-react';
import { Button, IconButton } from '../../components/Button';
import styles from './planner.module.css';

interface PlannerToolbarProps {
  isBusy: boolean;
  isEmpty: boolean;
  canUndo: boolean;
  canRedo: boolean;
  selectedCount: number;
  onGenerate: () => void;
  onImport: () => void;
  onExport: () => void;
  onArrange: () => void;
  onAdd: () => void;
  /** The drawing no longer does what it should, for example after a change by hand. */
  needsFitting: boolean;
  onOptimize: () => void;
  onComplete: () => void;
  onUndo: () => void;
  onRedo: () => void;
  onDelete: () => void;
  onShowAll: () => void;
  onTogglePanel: () => void;
}

export function PlannerToolbar(props: PlannerToolbarProps) {
  return (
    <div className={styles.toolbar} role="toolbar" aria-label="Narzędzia planera">
      <Button variant="primary" icon={Plus} title="Stawia kolejną fabrykę z wybranymi pakietami nauki albo pojedynczy element z katalogu" onClick={props.onAdd}>
        Dodaj
      </Button>
      <Button
        icon={WandSparkles}
        disabled={props.isBusy}
        title="Rysuje całą fabrykę od nowa: zwartą albo z main busem, z własną elektrownią lub bez"
        onClick={props.onGenerate}
      >
        Schemat fabryki
      </Button>
      <Button icon={ClipboardPaste} title="Dodaje blueprint skopiowany z Factorio (Ctrl+V)" onClick={props.onImport}>
        Wklej blueprint
      </Button>
      <Button
        icon={Gamepad2}
        disabled={props.isEmpty}
        title="Układa narysowaną fabrykę na siatce gry i daje blueprint do wklejenia w Factorio"
        onClick={props.onExport}
      >
        Przenieś do gry
      </Button>
      <span className={styles.divider} />
      {!props.isEmpty && props.needsFitting && (
        <Button
          variant="primary"
          icon={Gauge}
          disabled={props.isBusy}
          title="Po zmianach na schemacie czegoś brakuje. Dobiera na nowo maszyny, taśmy, surowce i prąd do celów i zablokowanych wartości"
          onClick={props.onOptimize}
        >
          Dopasuj ilości
        </Button>
      )}
      <Button
        variant="ghost"
        icon={Wrench}
        disabled={props.isEmpty || props.isBusy}
        title="Dobudowuje brakujące składniki zaznaczonych elementów, a bez zaznaczenia całej fabryki (A)"
        onClick={props.onComplete}
      >
        Uzupełnij składniki
      </Button>
      <Button variant="ghost" icon={Workflow} disabled={props.isEmpty} onClick={props.onArrange}>
        Ułóż
      </Button>
      <IconButton icon={Maximize} label="Pokaż całość" disabled={props.isEmpty} onClick={props.onShowAll} />
      <IconButton icon={Undo2} label="Cofnij (Ctrl+Z)" disabled={!props.canUndo} onClick={props.onUndo} />
      <IconButton icon={Redo2} label="Ponów (Ctrl+Y)" disabled={!props.canRedo} onClick={props.onRedo} />
      <IconButton icon={Trash2} label="Usuń zaznaczone (Delete)" disabled={props.selectedCount === 0} onClick={props.onDelete} />
      <IconButton className={styles.panelToggle} icon={PanelRight} label="Podsumowanie układu" onClick={props.onTogglePanel} />
    </div>
  );
}
