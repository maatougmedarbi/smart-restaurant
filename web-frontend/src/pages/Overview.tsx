import type { CSSProperties } from 'react';
import { CircuitBoard, Copy, FlaskConical, Gauge, ShoppingBag, Zap } from 'lucide-react';
import type { SystemView } from '../api/system';
import { ArchitectureDiagram } from '../components/ArchitectureDiagram';
import { Card, healthColor, Pill, ProtocolTag, Spinner } from '../components/ui';
import { journal, session, toast, useStore, type Protocol } from '../lib/store';

const ROLE_PROTOCOL: Record<string, Protocol | null> = { REST: 'REST', gRPC: 'gRPC', SOAP: 'SOAP', BFF: 'BFF' };

const DEMO_COMMANDS = [
  { cmd: 'docker compose stop payment-service', what: 'Paiement en panne : commande gardée PENDING, circuit payment OPEN' },
  { cmd: 'docker compose start payment-service', what: 'Retour du paiement : la commande passe CONFIRMED toute seule (~30 s)' },
  { cmd: 'docker compose stop restaurant-service', what: 'Catalogue en panne : CreateOrder répond UNAVAILABLE, circuit restaurant OPEN' },
  { cmd: 'docker compose start restaurant-service', what: 'Retour du catalogue : le circuit se referme' },
];

export function Overview({ system, reachable, go }: { system: SystemView | null; reachable: boolean; go: (page: string) => void }) {
  const calls = useStore(journal);
  const stats = useStore(session);
  const errors = calls.filter((c) => !c.ok).length;

  return (
    <div className="stack">
      <Card
        title="Architecture en direct"
        subtitle="Chaque lien est un vrai appel du système. Un lien s'arrête quand le service qu'il atteint est en panne."
        icon={<CircuitBoard size={18} />}
        actions={
          system ? (
            <Pill color={healthColor(system.overall)} live large>
              {system.overall === 'UP' ? 'Tous les services sont opérationnels' : 'Système dégradé'}
            </Pill>
          ) : reachable ? (
            <span className="row muted"><Spinner /> Vérification…</span>
          ) : (
            <Pill color="var(--red)" large>web-bff injoignable</Pill>
          )
        }
      >
        <ArchitectureDiagram system={system} />
        <div className="row" style={{ marginTop: 8, gap: 16 }}>
          <span className="row small muted"><ProtocolTag protocol="REST" /> client web et appel interne</span>
          <span className="row small muted"><ProtocolTag protocol="gRPC" /> commandes, streaming</span>
          <span className="row small muted"><ProtocolTag protocol="SOAP" /> partenaire de paiement</span>
          <span className="row small muted"><ProtocolTag protocol="BFF" /> traduction HTTP/JSON → gRPC</span>
        </div>
      </Card>

      <div className="grid grid-3">
        {(system?.services ?? []).map((s) => {
          const protocol = ROLE_PROTOCOL[s.role] ?? null;
          return (
            <div key={s.name} className="glass stat" style={{ '--c': healthColor(s.status) } as CSSProperties}>
              <div className="row-between">
                <span className="label">{s.name}</span>
                {protocol ? <ProtocolTag protocol={protocol} /> : <span className="tag">{s.role}</span>}
              </div>
              <div className="row-between" style={{ marginTop: 10 }}>
                <Pill color={healthColor(s.status)} live={s.status === 'UP'}>
                  {s.status}
                </Pill>
                <span className="faint small tabular">{s.status === 'UP' ? `${s.latencyMs} ms` : s.detail}</span>
              </div>
            </div>
          );
        })}
        {!system && [0, 1, 2].map((i) => <div key={i} className="glass stat" style={{ height: 92, opacity: 0.6 }} />)}
      </div>

      <div className="grid grid-2">
        <Card title="Circuit breakers" subtitle="Resilience4j dans order-service (fenêtre de 4 appels, seuil 50 %)" icon={<Gauge size={18} />}>
          {(system?.circuitBreakers ?? []).length === 0 && <div className="muted small">Indisponible (order-service injoignable).</div>}
          <div className="stack" style={{ gap: 14 }}>
            {(system?.circuitBreakers ?? []).map((cb) => {
              const rate = Math.max(0, parseFloat(cb.failureRate));
              const threshold = parseFloat(cb.failureRateThreshold) || 50;
              return (
                <div key={cb.name}>
                  <div className="row-between">
                    <div className="row">
                      <strong>{cb.name}</strong>
                      <ProtocolTag protocol={cb.name === 'payment' ? 'SOAP' : 'REST'} />
                    </div>
                    <Pill color={healthColor(cb.state)} live={cb.state !== 'CLOSED'}>
                      {cb.state}
                    </Pill>
                  </div>
                  <div className="progress" style={{ marginTop: 10, position: 'relative' }}>
                    <div style={{ width: `${Math.min(rate, 100)}%`, background: rate >= threshold ? 'var(--red)' : undefined }} />
                  </div>
                  <div className="row-between small faint" style={{ marginTop: 6 }}>
                    <span>échecs {parseFloat(cb.failureRate) < 0 ? '—' : cb.failureRate} (seuil {cb.failureRateThreshold})</span>
                    <span className="tabular">
                      {cb.bufferedCalls} appels · {cb.failedCalls} échecs · {cb.notPermittedCalls} refusés
                    </span>
                  </div>
                </div>
              );
            })}
          </div>
        </Card>

        <Card title="Démo de résilience" subtitle="À taper dans un terminal pendant que ce tableau de bord est ouvert" icon={<Zap size={18} />}>
          <div className="stack" style={{ gap: 10 }}>
            {DEMO_COMMANDS.map((d) => (
              <div key={d.cmd} className="row" style={{ alignItems: 'flex-start', flexWrap: 'nowrap' }}>
                <button
                  className="kbd"
                  title="Copier"
                  onClick={() => navigator.clipboard?.writeText(d.cmd).then(() => toast('info', 'Commande copiée'))}
                >
                  <Copy size={11} style={{ marginRight: 6, verticalAlign: -1 }} />
                  {d.cmd}
                </button>
                <span className="small muted">{d.what}</span>
              </div>
            ))}
          </div>
        </Card>
      </div>

      <div className="grid grid-3">
        <div className="glass stat">
          <div className="label">Appels réseau (session)</div>
          <div className="value">{calls.length}</div>
          <div className="small faint">{errors} réponses d'erreur (attendues ou non)</div>
        </div>
        <div className="glass stat">
          <div className="label">Commandes créées (session)</div>
          <div className="value">{stats.ordersCreated}</div>
          <button className="btn btn-grpc btn-sm" style={{ marginTop: 6 }} onClick={() => go('orders')}>
            <ShoppingBag size={14} /> Nouvelle commande
          </button>
        </div>
        <div className="glass stat">
          <div className="label">Derniers tests</div>
          <div className="value">{stats.lastTestRun ? `${stats.lastTestRun.passed}/${stats.lastTestRun.total}` : '—'}</div>
          <button className="btn btn-primary btn-sm" style={{ marginTop: 6 }} onClick={() => go('tests')}>
            <FlaskConical size={14} /> Lancer les tests
          </button>
        </div>
      </div>
    </div>
  );
}
