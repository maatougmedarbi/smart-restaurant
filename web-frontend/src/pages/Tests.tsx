import { useEffect, useRef, useState } from 'react';
import { Circle, CircleCheck, CircleX, FlaskConical, Play, RotateCcw } from 'lucide-react';
import { SCENARIOS, type Ctx, type Outcome } from '../lib/scenarios';
import { Card, ProtocolTag, Ring, Segmented, Spinner } from '../components/ui';
import { session, type Protocol } from '../lib/store';

type Filter = 'ALL' | Protocol;

interface RowState {
  state: 'idle' | 'running' | 'pass' | 'fail';
  outcome?: Outcome;
  ms?: number;
}

const GROUPS: { protocol: Protocol; title: string; subtitle: string }[] = [
  { protocol: 'BFF', title: 'Système et BFF', subtitle: 'gateway, santé agrégée, validation du BFF' },
  { protocol: 'REST', title: 'REST · restaurant-service', subtitle: 'URI, verbes, codes HTTP, validation, cycle CRUD complet' },
  { protocol: 'gRPC', title: 'gRPC · order-service', subtitle: 'unaire, streaming, codes de statut, appels REST et SOAP internes' },
  { protocol: 'SOAP', title: 'SOAP · payment-service', subtitle: 'WSDL, 2 opérations, idempotence, SOAP Faults' },
];

/** One-click test runner: every main scenario of the three protocols, against the running system. */
export function Tests({ autoRun, onAutoRunDone }: { autoRun: boolean; onAutoRunDone: () => void }) {
  const [rows, setRows] = useState<Record<string, RowState>>({});
  const [filter, setFilter] = useState<Filter>('ALL');
  const [running, setRunning] = useState(false);
  const [duration, setDuration] = useState<number | null>(null);
  const runningRef = useRef(false);

  const selected = SCENARIOS.filter((s) => filter === 'ALL' || s.protocol === filter);
  const done = selected.filter((s) => rows[s.id]?.state === 'pass' || rows[s.id]?.state === 'fail');
  const passed = selected.filter((s) => rows[s.id]?.state === 'pass').length;
  const failed = selected.filter((s) => rows[s.id]?.state === 'fail').length;

  const run = async () => {
    if (runningRef.current) return;
    runningRef.current = true;
    setRunning(true);
    const toRun = SCENARIOS.filter((s) => filter === 'ALL' || s.protocol === filter);
    setRows((prev) => ({ ...prev, ...Object.fromEntries(toRun.map((s) => [s.id, { state: 'idle' as const }])) }));
    const ctx: Ctx = {};
    const started = performance.now();
    let pass = 0;
    for (const scenario of toRun) {
      setRows((prev) => ({ ...prev, [scenario.id]: { state: 'running' } }));
      const t0 = performance.now();
      let outcome: Outcome;
      try {
        outcome = await scenario.run(ctx);
      } catch (e) {
        outcome = { pass: false, actual: `exception : ${(e as Error).message}` };
      }
      if (outcome.pass) pass++;
      setRows((prev) => ({ ...prev, [scenario.id]: { state: outcome.pass ? 'pass' : 'fail', outcome, ms: Math.round(performance.now() - t0) } }));
    }
    setDuration(Math.round(performance.now() - started));
    session.set((s) => ({ ...s, lastTestRun: { passed: pass, total: toRun.length } }));
    runningRef.current = false;
    setRunning(false);
  };

  useEffect(() => {
    if (autoRun) {
      onAutoRunDone();
      run();
    }
  }, [autoRun]);

  const color = failed > 0 ? 'var(--red)' : done.length === selected.length && done.length > 0 ? 'var(--green)' : 'var(--blue)';

  return (
    <div className="stack">
      <Card>
        <div className="row" style={{ gap: 24, flexWrap: 'wrap' }}>
          <Ring value={passed} total={selected.length} color={color}>
            <div>
              <strong>{passed}/{selected.length}</strong>
              <small>réussis</small>
            </div>
          </Ring>
          <div className="grow stack" style={{ gap: 12 }}>
            <div>
              <h2 style={{ margin: 0, fontSize: 22, letterSpacing: '-0.02em' }}>Tests de bout en bout</h2>
              <div className="muted">
                {SCENARIOS.length} scénarios exécutés depuis le navigateur sur le vrai système (via la gateway). Ils ne créent que leurs propres données.
              </div>
            </div>
            <div className="progress">
              <div style={{ width: `${selected.length ? (done.length / selected.length) * 100 : 0}%` }} />
            </div>
            <div className="row-between">
              <Segmented<Filter>
                value={filter}
                onChange={(f) => !running && setFilter(f)}
                options={[
                  { value: 'ALL', label: 'Tous' },
                  { value: 'REST', label: 'REST' },
                  { value: 'gRPC', label: 'gRPC' },
                  { value: 'SOAP', label: 'SOAP' },
                  { value: 'BFF', label: 'Système' },
                ]}
              />
              <div className="row">
                {duration !== null && !running && (
                  <span className="muted small tabular">
                    {failed === 0 ? 'Tout est vert' : `${failed} échec(s)`} · {(duration / 1000).toFixed(1)} s
                  </span>
                )}
                <button className="btn" disabled={running} onClick={() => { setRows({}); setDuration(null); }}>
                  <RotateCcw size={15} /> Réinitialiser
                </button>
                <button className="btn btn-primary btn-lg" disabled={running} onClick={run}>
                  {running ? <Spinner /> : <Play size={16} />} {running ? 'Exécution…' : 'Lancer les tests'}
                </button>
              </div>
            </div>
          </div>
        </div>
      </Card>

      {GROUPS.filter((g) => filter === 'ALL' || g.protocol === filter).map((g) => {
        const list = SCENARIOS.filter((s) => s.protocol === g.protocol);
        const groupPassed = list.filter((s) => rows[s.id]?.state === 'pass').length;
        return (
          <Card
            key={g.protocol}
            title={g.title}
            subtitle={g.subtitle}
            icon={<FlaskConical size={18} />}
            actions={
              <>
                <span className="muted small tabular">{groupPassed}/{list.length}</span>
                <ProtocolTag protocol={g.protocol} />
              </>
            }
          >
            <div className="list">
              {list.map((s) => {
                const row = rows[s.id] ?? { state: 'idle' };
                return (
                  <div key={s.id} className="test-row">
                    <div style={{ paddingTop: 1 }}>
                      {row.state === 'idle' && <Circle size={20} color="var(--text-3)" />}
                      {row.state === 'running' && <Spinner size={20} />}
                      {row.state === 'pass' && <CircleCheck size={20} color="var(--green)" />}
                      {row.state === 'fail' && <CircleX size={20} color="var(--red)" />}
                    </div>
                    <div style={{ minWidth: 0 }}>
                      <div className="name">{s.name}</div>
                      <div className="expect">Attendu : {s.expect}</div>
                      {row.outcome && <div className={`actual ${row.state}`}>Obtenu : {row.outcome.actual}</div>}
                    </div>
                    <span className="faint small tabular">{row.ms !== undefined ? `${row.ms} ms` : ''}</span>
                  </div>
                );
              })}
            </div>
          </Card>
        );
      })}
    </div>
  );
}
