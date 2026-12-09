import type { SystemView } from '../api/system';

/**
 * Live architecture diagram: the real call paths of the system, coloured by protocol.
 * A link stops flowing when the service it reaches is down.
 */

interface Node {
  id: string;
  x: number;
  y: number;
  title: string;
  sub: string;
  color: string;
}

const W = 168;
const H = 70;

const NODES: Node[] = [
  { id: 'console', x: 16, y: 150, title: 'Console web', sub: 'React · navigateur', color: 'var(--cyan)' },
  { id: 'api-gateway', x: 226, y: 150, title: 'API Gateway', sub: 'nginx · :8080', color: 'var(--gray)' },
  { id: 'web-bff', x: 436, y: 30, title: 'web-bff', sub: 'BFF · Spring Boot', color: 'var(--teal)' },
  { id: 'order-service', x: 646, y: 30, title: 'order-service', sub: 'gRPC · PostgreSQL', color: 'var(--purple)' },
  { id: 'restaurant-service', x: 856, y: 150, title: 'restaurant-service', sub: 'REST · PostgreSQL', color: 'var(--blue)' },
  { id: 'payment-service', x: 856, y: 270, title: 'payment-service', sub: 'SOAP · PostgreSQL', color: 'var(--orange)' },
];

interface Link {
  from: string;
  to: string;
  label: string;
  color: string;
  path: string;
  lx: number;
  ly: number;
}

const LINKS: Link[] = [
  { from: 'console', to: 'api-gateway', label: 'HTTP', color: 'var(--cyan)', path: 'M184 185 L226 185', lx: 205, ly: 176 },
  { from: 'api-gateway', to: 'web-bff', label: 'JSON + SSE', color: 'var(--teal)', path: 'M310 150 C310 90 380 65 436 65', lx: 330, ly: 82 },
  { from: 'web-bff', to: 'order-service', label: 'gRPC', color: 'var(--purple)', path: 'M604 65 L646 65', lx: 625, ly: 56 },
  { from: 'order-service', to: 'restaurant-service', label: 'REST', color: 'var(--blue)', path: 'M790 100 C790 140 820 172 856 175', lx: 800, ly: 128 },
  { from: 'order-service', to: 'payment-service', label: 'SOAP', color: 'var(--orange)', path: 'M760 100 C760 220 800 300 856 302', lx: 752, ly: 232 },
  { from: 'api-gateway', to: 'restaurant-service', label: 'REST /api/v1', color: 'var(--blue)', path: 'M394 192 L856 192', lx: 470, ly: 184 },
  { from: 'api-gateway', to: 'payment-service', label: 'SOAP /ws', color: 'var(--orange)', path: 'M310 220 C310 290 600 310 856 310', lx: 470, ly: 300 },
];

export function ArchitectureDiagram({ system }: { system: SystemView | null }) {
  const status = (id: string) => {
    if (id === 'console') return 'UP';
    return system?.services.find((s) => s.name === id)?.status ?? 'UNKNOWN';
  };
  const dotColor = (s: string) => (s === 'UP' ? 'var(--green)' : s === 'UNKNOWN' ? 'var(--gray)' : 'var(--red)');

  return (
    <svg className="diagram" viewBox="0 0 1040 350" role="img" aria-label="Architecture du système">
      <defs>
        <filter id="glow" x="-50%" y="-50%" width="200%" height="200%">
          <feGaussianBlur stdDeviation="3" result="b" />
          <feMerge>
            <feMergeNode in="b" />
            <feMergeNode in="SourceGraphic" />
          </feMerge>
        </filter>
      </defs>

      {LINKS.map((l) => {
        const down = status(l.to) !== 'UP' || status(l.from) !== 'UP';
        return (
          <g key={`${l.from}-${l.to}`}>
            <path d={l.path} className={`link ${down ? 'down' : ''}`} stroke={l.color} />
            <text x={l.lx} y={l.ly} className="proto" fill={l.color} style={{ fill: l.color }}>
              {l.label}
            </text>
          </g>
        );
      })}

      {NODES.map((n) => {
        const s = status(n.id);
        return (
          <g key={n.id} className="node">
            <rect className="box" x={n.x} y={n.y} width={W} height={H} rx={18} />
            <rect x={n.x} y={n.y + 16} width={4} height={H - 32} rx={2} fill={n.color} />
            <text x={n.x + 18} y={n.y + 30} className="title">
              {n.title}
            </text>
            <text x={n.x + 18} y={n.y + 50} className="sub">
              {n.sub}
            </text>
            <circle cx={n.x + W - 18} cy={n.y + 18} r={5} fill={dotColor(s)} filter="url(#glow)" />
          </g>
        );
      })}
    </svg>
  );
}
