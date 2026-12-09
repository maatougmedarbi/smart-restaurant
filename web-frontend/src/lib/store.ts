import { useSyncExternalStore } from 'react';

/** Tiny observable store (no library needed): the network journal and the toasts use it. */
export function createStore<T>(initial: T) {
  let state = initial;
  const listeners = new Set<() => void>();
  return {
    get: () => state,
    set(next: T | ((prev: T) => T)) {
      state = typeof next === 'function' ? (next as (prev: T) => T)(state) : next;
      listeners.forEach((l) => l());
    },
    subscribe(listener: () => void) {
      listeners.add(listener);
      return () => listeners.delete(listener);
    },
  };
}

export function useStore<T>(store: ReturnType<typeof createStore<T>>): T {
  return useSyncExternalStore(store.subscribe, store.get, store.get);
}

// ---------------------------------------------------------------- network journal

export type Protocol = 'REST' | 'gRPC' | 'SOAP' | 'BFF';

export interface LogEntry {
  id: number;
  at: Date;
  protocol: Protocol;
  label: string;
  method: string;
  url: string;
  status: number;
  ok: boolean;
  ms: number;
  note?: string;
  requestBody?: string;
  responseBody?: string;
}

export const journal = createStore<LogEntry[]>([]);
let nextId = 1;

export function addLog(entry: Omit<LogEntry, 'id' | 'at'>) {
  journal.set((prev) => [{ ...entry, id: nextId++, at: new Date() }, ...prev].slice(0, 300));
}

// ---------------------------------------------------------------- toasts

export type ToastKind = 'success' | 'error' | 'info';

export interface Toast {
  id: number;
  kind: ToastKind;
  text: string;
}

export const toasts = createStore<Toast[]>([]);
let nextToast = 1;

export function toast(kind: ToastKind, text: string) {
  const id = nextToast++;
  toasts.set((prev) => [...prev, { id, kind, text }].slice(-4));
  setTimeout(() => toasts.set((prev) => prev.filter((t) => t.id !== id)), kind === 'error' ? 5200 : 3200);
}

// ---------------------------------------------------------------- session stats (dashboard)

export const session = createStore({ ordersCreated: 0, lastTestRun: null as null | { passed: number; total: number } });
