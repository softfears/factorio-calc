import { CircleAlert, CircleCheck, Info, X } from 'lucide-react';
import { useEffect, useRef } from 'react';
import { useToastStore } from '../stores/toastStore';
import { cx } from '../utils/classNames';
import { Button, IconButton } from './Button';
import styles from './Toasts.module.css';

const ICONS = { info: Info, success: CircleCheck, error: CircleAlert };

export function Toasts() {
  const { toasts, dismiss } = useToastStore();
  const stack = useRef<HTMLDivElement>(null);
  /** The latest popover is on top, so opening it again lifts messages above any dialog. */
  useEffect(() => {
    const element = stack.current;
    if (!element || toasts.length === 0) return;
    element.showPopover();
    return () => element.hidePopover();
  }, [toasts]);
  return (
    <div ref={stack} className={styles.stack} role="status" popover="manual">
      {toasts.map(({ id, tone, message, action }) => {
        const Icon = ICONS[tone];
        return (
          <div key={id} className={cx(styles.toast, tone !== 'info' && styles[tone])}>
            <Icon size={18} aria-hidden />
            <p>{message}</p>
            {action && (
              <Button
                variant="ghost"
                onClick={() => {
                  action.run();
                  dismiss(id);
                }}
              >
                {action.label}
              </Button>
            )}
            <IconButton icon={X} label="Zamknij powiadomienie" onClick={() => dismiss(id)} />
          </div>
        );
      })}
    </div>
  );
}
