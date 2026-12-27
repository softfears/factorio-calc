import { ArrowDownToLine, ClipboardPaste, Cog, Maximize, PanelRight, Redo2, Rows3, Trash2, Truck, Undo2, Workflow, WandSparkles } from 'lucide-react';
import { Button, IconButton } from '../../components/Button';
import type { AddRequest } from './AddElement';
import styles from './planner.module.css';

interface PlannerToolbarProps {
  isGenerating: boolean;
  isEmpty: boolean;
  canUndo: boolean;
  canRedo: boolean;
  selectedCount: number;
  onGenerate: () => void;
  onImport: () => void;
  onArrange: () => void;
  onAdd: (kind: AddRequest['kind']) => void;
  onUndo: () => void;
  onRedo: () => void;
  onDelete: () => void;
  onShowAll: () => void;
  onTogglePanel: () => void;
}

export function PlannerToolbar(props: PlannerToolbarProps) {
  return (
    <div className={styles.toolbar} role="toolbar" aria-label="Narzędzia planera">
      <Button
        icon={WandSparkles}
        disabled={props.isGenerating}
        title="Rysuje całą fabrykę: main bus albo łańcuch bezpośredni"
        onClick={props.onGenerate}
      >
        Schemat fabryki
      </Button>
      <Button icon={ClipboardPaste} title="Dodaje blueprint skopiowany z Factorio (Ctrl+V)" onClick={props.onImport}>
        Blueprint
      </Button>
      <span className={styles.divider} />
      <Button variant="ghost" icon={Cog} onClick={() => props.onAdd('MACHINES')}>
        Maszyny
      </Button>
      <Button variant="ghost" icon={Truck} onClick={() => props.onAdd('SOURCE')}>
        Dostawa
      </Button>
      <Button variant="ghost" icon={ArrowDownToLine} onClick={() => props.onAdd('SINK')}>
        Odbiór
      </Button>
      <Button variant="ghost" icon={Rows3} title="Linia main busa dla jednego przedmiotu" onClick={() => props.onAdd('BUS')}>
        Magistrala
      </Button>
      <span className={styles.divider} />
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
