import { useState } from 'react';
import { Activity, Trash2, X } from 'lucide-react';
import { journal, useStore, type Protocol } from '../lib/store';
import { time } from '../lib/format';
import { Code, Empty, HttpCode, ProtocolTag, Segmented } from './ui';

type Filter = 'ALL' | Protocol;

/** Network journal: every call made by the console, newest first, with request and response bodies. */
export function Journal({ onClose }: { onClose: () => void }) {
  const entries = useStore(journal);
  const [filter, setFilter] = useState<Filter>('ALL');
  const [open, setOpen] = useState<number | null>(null);
  const shown = entries.filter((e) => filter === 'ALL' || e.protocol === filter);

  const lang = (text: string | undefined) => (text?.trim().startsWith('<') ? 'xml' : text?.trim().startsWith('{') || text?.trim().startsWith('[') ? 'json' : 'text');

  return (
    <aside className="glass glass-strong drawer" aria-label="Journal réseau">
      <div className="drawer-head">
        <div className="row-between">
          <div className="row">
            <Activity size={18} />
            <strong style={{ fontSize: 17 }}>Journal réseau</strong>
            <span className="faint small">{entries.length} appels</span>
          </div>
          <div className="row">
            <button className="btn btn-ghost btn-sm" onClick={() => journal.set([])}>
              <Trash2 size={14} /> Vider
            </button>
            <button className="btn btn-ghost btn-icon btn-sm" onClick={onClose} aria-label="Fermer">
              <X size={16} />
            </button>
          </div>
        </div>
        <div style={{ marginTop: 12 }}>
          <Segmented<Filter>
            value={filter}
            onChange={setFilter}
            options={[
              { value: 'ALL', label: 'Tout' },
              { value: 'REST', label: 'REST' },
              { value: 'gRPC', label: 'gRPC' },
              { value: 'SOAP', label: 'SOAP' },
              { value: 'BFF', label: 'BFF' },
            ]}
          />
        </div>
      </div>
      <div className="drawer-body">
        {shown.length === 0 && <Empty icon={<Activity size={28} />}>Aucun appel pour l'instant. Utilisez la console : chaque requête apparaît ici.</Empty>}
        {shown.map((e) => (
          <div key={e.id} className={`log-entry ${open === e.id ? 'open' : ''}`} onClick={() => setOpen(open === e.id ? null : e.id)}>
            <div className="log-line">
              <ProtocolTag protocol={e.protocol} />
              <span className="label" title={e.url}>
                {e.label}
              </span>
              <HttpCode status={e.status} />
              <span className="faint small tabular">{e.ms} ms</span>
            </div>
            <div className="row-between small" style={{ marginTop: 4 }}>
              <span className={e.ok ? 'muted' : 'c-err'}>{e.note ?? `${e.method} ${e.url}`}</span>
              <span className="faint">{time(e.at)}</span>
            </div>
            {open === e.id && (
              <div className="stack" style={{ gap: 12, marginTop: 12 }} onClick={(ev) => ev.stopPropagation()}>
                <div className="mono faint">
                  {e.method} {e.url}
                </div>
                {e.requestBody && <Code label="Requête" text={e.requestBody} lang={lang(e.requestBody)} />}
                <Code label="Réponse" text={e.responseBody ?? ''} lang={lang(e.responseBody)} />
              </div>
            )}
          </div>
        ))}
      </div>
    </aside>
  );
}
