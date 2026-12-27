import type { LucideIcon } from 'lucide-react';
import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import { cx } from '../../utils/classNames';
import styles from './tools.module.css';

export interface MenuAction {
  icon: LucideIcon;
  label: string;
  shortcut?: string;
  danger?: boolean;
  run: () => void;
}

interface ContextMenuProps {
  /** Where the pointer was, in the window. */
  x: number;
  y: number;
  actions: MenuAction[];
  onClose: () => void;
}

const MARGIN = 8;

export function ContextMenu({ x, y, actions, onClose }: ContextMenuProps) {
  const menu = useRef<HTMLDivElement>(null);
  const [place, setPlace] = useState({ x, y });

  useLayoutEffect(() => {
    const box = menu.current?.getBoundingClientRect();
    if (!box) return;
    setPlace({
      x: Math.max(MARGIN, Math.min(x, window.innerWidth - box.width - MARGIN)),
      y: Math.max(MARGIN, Math.min(y, window.innerHeight - box.height - MARGIN)),
    });
    menu.current?.querySelector('button')?.focus();
  }, [x, y]);

  useEffect(() => {
    const onPointerDown = (event: PointerEvent) => {
      if (!menu.current?.contains(event.target as Node)) onClose();
    };
    window.addEventListener('pointerdown', onPointerDown, true);
    window.addEventListener('blur', onClose);
    return () => {
      window.removeEventListener('pointerdown', onPointerDown, true);
      window.removeEventListener('blur', onClose);
    };
  }, [onClose]);

  const moveFocus = (step: number) => {
    const buttons = [...(menu.current?.querySelectorAll('button') ?? [])];
    const current = buttons.findIndex((button) => button === document.activeElement);
    buttons[(current + step + buttons.length) % buttons.length]?.focus();
  };

  return (
    <div
      ref={menu}
      role="menu"
      className={styles.menu}
      style={{ left: place.x, top: place.y }}
      onContextMenu={(event) => event.preventDefault()}
      onKeyDown={(event) => {
        event.stopPropagation();
        if (event.key === 'Escape' || event.key === 'Tab') onClose();
        else if (event.key === 'ArrowDown') moveFocus(1);
        else if (event.key === 'ArrowUp') moveFocus(-1);
        else return;
        event.preventDefault();
      }}
    >
      {actions.map(({ icon: Icon, label, shortcut, danger, run }) => (
        <button
          key={label}
          type="button"
          role="menuitem"
          className={cx(danger && styles.menuDanger)}
          onClick={() => {
            onClose();
            run();
          }}
        >
          <Icon size={16} aria-hidden />
          <span>{label}</span>
          {shortcut && <kbd>{shortcut}</kbd>}
        </button>
      ))}
    </div>
  );
}
