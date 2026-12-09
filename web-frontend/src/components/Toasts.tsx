import { CircleAlert, CircleCheck, Info } from 'lucide-react';
import { toasts, useStore } from '../lib/store';

/** iOS-like notification capsules at the top of the screen. */
export function Toasts() {
  const items = useStore(toasts);
  return (
    <div className="toasts" aria-live="polite">
      {items.map((t) => (
        <div key={t.id} className="glass glass-strong toast">
          {t.kind === 'success' && <CircleCheck size={18} color="var(--green)" />}
          {t.kind === 'error' && <CircleAlert size={18} color="var(--red)" />}
          {t.kind === 'info' && <Info size={18} color="var(--blue)" />}
          <span>{t.text}</span>
        </div>
      ))}
    </div>
  );
}
