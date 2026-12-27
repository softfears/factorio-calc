import { create } from 'zustand';
import { ApiError } from '../services/http';

export interface Toast {
  id: number;
  tone: 'info' | 'success' | 'error';
  message: string;
  action?: { label: string; run: () => void };
}

interface ToastState {
  toasts: Toast[];
  show: (toast: Omit<Toast, 'id'>) => void;
  dismiss: (id: number) => void;
}

const VISIBLE_MS = { info: 6000, success: 3500, error: 9000 };
let nextId = 1;

export const useToastStore = create<ToastState>()((set, get) => ({
  toasts: [],
  show: (toast) => {
    const id = nextId++;
    set((state) => ({ toasts: [...state.toasts.slice(-3), { ...toast, id }] }));
    setTimeout(() => get().dismiss(id), VISIBLE_MS[toast.tone]);
  },
  dismiss: (id) => set((state) => ({ toasts: state.toasts.filter((toast) => toast.id !== id) })),
}));

export function showError(error: unknown): void {
  const text = error instanceof Error ? error.message : 'Coś poszło nie tak.';
  const reason = error instanceof ApiError ? error.violations[0]?.message : undefined;
  const message = reason ? `${text} ${reason}` : text;
  useToastStore.getState().show({ tone: 'error', message });
}
