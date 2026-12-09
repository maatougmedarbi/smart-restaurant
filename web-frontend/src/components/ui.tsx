import { useEffect, type CSSProperties, type ReactNode } from 'react';
import { CircleAlert, CircleCheck, Info, LoaderCircle, Minus, Plus, X } from 'lucide-react';
import type { Protocol } from '../lib/store';
import { highlightJson, highlightXml, prettyJson, prettyXml } from '../lib/format';

/** Small reusable building blocks of the glass design system. */

export function Card({ title, subtitle, icon, actions, children, className = '', style }: {
  title?: ReactNode;
  subtitle?: ReactNode;
  icon?: ReactNode;
  actions?: ReactNode;
  children?: ReactNode;
  className?: string;
  style?: CSSProperties;
}) {
  return (
    <section className={`glass card ${className}`} style={style}>
      {(title || actions) && (
        <div className="card-title">
          <div>
            {title && (
              <h2>
                {icon}
                {title}
              </h2>
            )}
            {subtitle && <p>{subtitle}</p>}
          </div>
          {actions && <div className="row">{actions}</div>}
        </div>
      )}
      {children}
    </section>
  );
}

const TAG_CLASS: Record<Protocol, string> = { REST: 'tag-rest', gRPC: 'tag-grpc', SOAP: 'tag-soap', BFF: 'tag-bff' };

export function ProtocolTag({ protocol }: { protocol: Protocol }) {
  return <span className={`tag ${TAG_CLASS[protocol]}`}>{protocol}</span>;
}

export function Pill({ color, children, large = false, live = false }: {
  color: string;
  children: ReactNode;
  large?: boolean;
  live?: boolean;
}) {
  return (
    <span className={`pill ${large ? 'pill-lg' : ''}`} style={{ '--c': color } as CSSProperties}>
      {live ? <span className="dot-live" /> : <span className="dot" />}
      {children}
    </span>
  );
}

export function healthColor(status: string | undefined) {
  if (status === 'UP' || status === 'CLOSED') return 'var(--green)';
  if (status === 'HALF_OPEN' || status === 'DEGRADED' || status === 'UNKNOWN') return 'var(--yellow)';
  return 'var(--red)';
}

export function Segmented<T extends string>({ value, options, onChange }: {
  value: T;
  options: { value: T; label: ReactNode }[];
  onChange: (v: T) => void;
}) {
  return (
    <div className="segmented" role="tablist">
      {options.map((o) => (
        <button key={o.value} type="button" className={o.value === value ? 'on' : ''} onClick={() => onChange(o.value)}>
          {o.label}
        </button>
      ))}
    </div>
  );
}

export function Switch({ on, onChange, disabled, label }: {
  on: boolean;
  onChange: (v: boolean) => void;
  disabled?: boolean;
  label?: string;
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={on}
      aria-label={label}
      className={`switch ${on ? 'on' : ''}`}
      disabled={disabled}
      onClick={() => onChange(!on)}
    />
  );
}

export function Stepper({ value, onChange, min = 0, max = 99 }: {
  value: number;
  onChange: (v: number) => void;
  min?: number;
  max?: number;
}) {
  return (
    <div className="stepper">
      <button type="button" aria-label="moins" disabled={value <= min} onClick={() => onChange(value - 1)}>
        <Minus size={14} />
      </button>
      <span>{value}</span>
      <button type="button" aria-label="plus" disabled={value >= max} onClick={() => onChange(value + 1)}>
        <Plus size={14} />
      </button>
    </div>
  );
}

export function Field({ label, hint, error, children, className = '' }: {
  label: string;
  hint?: ReactNode;
  error?: string;
  children: ReactNode;
  className?: string;
}) {
  return (
    <div className={`field ${className}`}>
      <label>{label}</label>
      {children}
      {error ? <span className="error-text">{error}</span> : hint ? <span className="hint">{hint}</span> : null}
    </div>
  );
}

export function Spinner({ size = 16 }: { size?: number }) {
  return <LoaderCircle size={size} className="spin" />;
}

export function Empty({ icon, children }: { icon?: ReactNode; children: ReactNode }) {
  return (
    <div className="empty">
      {icon}
      <div>{children}</div>
    </div>
  );
}

export function Banner({ kind, title, children }: { kind: 'success' | 'error' | 'warning' | 'info'; title: ReactNode; children?: ReactNode }) {
  const color = { success: 'var(--green)', error: 'var(--red)', warning: 'var(--orange)', info: 'var(--blue)' }[kind];
  const Icon = kind === 'success' ? CircleCheck : kind === 'info' ? Info : CircleAlert;
  return (
    <div className="banner" style={{ '--c': color } as CSSProperties}>
      <Icon size={20} />
      <div className="grow">
        <strong>{title}</strong>
        {children && <div className="muted">{children}</div>}
      </div>
    </div>
  );
}

export function Code({ text, lang, label, actions }: { text: string; lang: 'json' | 'xml' | 'text'; label?: ReactNode; actions?: ReactNode }) {
  const pretty = lang === 'json' ? prettyJson(text) : lang === 'xml' ? prettyXml(text) : text;
  const html = lang === 'json' ? highlightJson(pretty) : lang === 'xml' ? highlightXml(pretty) : null;
  return (
    <div>
      {label && (
        <div className="code-label">
          <span>{label}</span>
          {actions}
        </div>
      )}
      {html !== null ? (
        <pre className="code" dangerouslySetInnerHTML={{ __html: html || '<span class="p">(vide)</span>' }} />
      ) : (
        <pre className="code">{pretty || '(vide)'}</pre>
      )}
    </div>
  );
}

export function Sheet({ title, subtitle, onClose, children, actions }: {
  title: ReactNode;
  subtitle?: ReactNode;
  onClose: () => void;
  children: ReactNode;
  actions: ReactNode;
}) {
  useEffect(() => {
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && onClose();
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [onClose]);
  return (
    <div className="backdrop" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="glass glass-strong sheet" role="dialog" aria-modal="true">
        <div className="row-between" style={{ alignItems: 'flex-start' }}>
          <div>
            <h3>{title}</h3>
            {subtitle && <div className="muted small">{subtitle}</div>}
          </div>
          <button className="btn btn-ghost btn-icon btn-sm" onClick={onClose} aria-label="Fermer">
            <X size={16} />
          </button>
        </div>
        <div style={{ marginTop: 18 }}>{children}</div>
        <div className="actions">{actions}</div>
      </div>
    </div>
  );
}

export function Ring({ value, total, color = 'var(--green)', children }: { value: number; total: number; color?: string; children?: ReactNode }) {
  const r = 52;
  const c = 2 * Math.PI * r;
  const ratio = total === 0 ? 0 : value / total;
  return (
    <div className="ring-wrap">
      <svg width="120" height="120" viewBox="0 0 120 120">
        <circle cx="60" cy="60" r={r} fill="none" stroke="var(--fill-2)" strokeWidth="10" />
        <circle
          cx="60"
          cy="60"
          r={r}
          fill="none"
          stroke={color}
          strokeWidth="10"
          strokeLinecap="round"
          strokeDasharray={`${c * ratio} ${c}`}
          transform="rotate(-90 60 60)"
          style={{ transition: 'stroke-dasharray 0.6s cubic-bezier(0.32,0.72,0,1)', filter: `drop-shadow(0 0 6px ${color})` }}
        />
      </svg>
      <div className="ring-label">{children}</div>
    </div>
  );
}

export function HttpCode({ status }: { status: number }) {
  const cls = status === 0 ? 'c-err' : status < 300 ? 'c-ok' : status < 500 ? 'c-warn' : 'c-err';
  return <span className={`http-code ${cls}`}>{status === 0 ? '—' : status}</span>;
}
