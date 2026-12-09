import { useEffect, useState, type ReactNode } from 'react';
import { Activity, CreditCard, FlaskConical, LayoutDashboard, Moon, ShoppingBag, Sun, UtensilsCrossed } from 'lucide-react';
import { useSystem } from './api/system';
import { Journal } from './components/Journal';
import { Toasts } from './components/Toasts';
import { healthColor, Pill } from './components/ui';
import { journal, useStore } from './lib/store';
import { Overview } from './pages/Overview';
import { Restaurants } from './pages/Restaurants';
import { Orders } from './pages/Orders';
import { Payments } from './pages/Payments';
import { Tests } from './pages/Tests';

type Page = 'overview' | 'restaurants' | 'orders' | 'payments' | 'tests';

const PAGES: { id: Page; label: string; sub: string; icon: ReactNode; color: string; title: string; description: string }[] = [
  { id: 'overview', label: 'Tableau de bord', sub: 'Santé · résilience', icon: <LayoutDashboard size={17} />, color: 'linear-gradient(135deg,#5e5ce6,#0a84ff)',
    title: 'Tableau de bord', description: 'Architecture, santé des services et circuit breakers, mis à jour toutes les 3 secondes.' },
  { id: 'restaurants', label: 'Restaurants', sub: 'REST · /api/v1', icon: <UtensilsCrossed size={17} />, color: 'linear-gradient(135deg,#0a84ff,#64d2ff)',
    title: 'Restaurants et plats', description: 'Le service REST : CRUD complet, filtres, validation et codes HTTP.' },
  { id: 'orders', label: 'Commandes', sub: 'gRPC · streaming', icon: <ShoppingBag size={17} />, color: 'linear-gradient(135deg,#bf5af2,#5e5ce6)',
    title: 'Commandes', description: 'Le service gRPC : CreateOrder, GetOrder, UpdateOrderStatus et le flux WatchOrder en direct.' },
  { id: 'payments', label: 'Paiements', sub: 'SOAP · WSDL', icon: <CreditCard size={17} />, color: 'linear-gradient(135deg,#ff9f0a,#ff375f)',
    title: 'Paiements', description: 'Le service SOAP : enveloppes XML réelles, deux opérations et les SOAP Faults.' },
  { id: 'tests', label: 'Tests', sub: 'Tout en un clic', icon: <FlaskConical size={17} />, color: 'linear-gradient(135deg,#30d158,#40c8e0)',
    title: 'Tests', description: 'Tous les scénarios principaux des trois protocoles, exécutés sur le système réel.' },
];

const pageFromHash = (): Page => {
  const id = window.location.hash.replace('#/', '') as Page;
  return PAGES.some((p) => p.id === id) ? id : 'overview';
};

export default function App() {
  const [page, setPage] = useState<Page>(pageFromHash);
  const [journalOpen, setJournalOpen] = useState(false);
  const [autoRun, setAutoRun] = useState(false);
  const [theme, setTheme] = useState<'dark' | 'light'>(() => (localStorage.getItem('theme') as 'dark' | 'light') ?? 'dark');
  const { view, reachable } = useSystem(3000);
  const calls = useStore(journal);
  const [seen, setSeen] = useState(0);

  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    localStorage.setItem('theme', theme);
  }, [theme]);

  useEffect(() => {
    const onHash = () => setPage(pageFromHash());
    window.addEventListener('hashchange', onHash);
    return () => window.removeEventListener('hashchange', onHash);
  }, []);

  useEffect(() => {
    if (journalOpen) setSeen(calls.length);
  }, [journalOpen, calls.length]);

  const go = (id: string) => {
    window.location.hash = `/${id}`;
    if (id === 'tests' && page === 'overview') setAutoRun(true);
  };

  const meta = PAGES.find((p) => p.id === page)!;
  const unseen = Math.max(0, calls.length - seen);
  const overall = reachable ? view?.overall : 'DOWN';

  return (
    <>
      <div className="aurora" aria-hidden="true">
        <span />
        <span />
        <span />
        <span />
      </div>

      <div className="app">
        <nav className="glass sidebar">
          <div className="brand">
            <img src="/icon.svg" alt="" />
            <div>
              <strong>Smart Restaurant</strong>
              <small>Console SOA · REST · gRPC · SOAP</small>
            </div>
          </div>
          <div className="nav">
            {PAGES.map((p) => (
              <button key={p.id} className={p.id === page ? 'active' : ''} onClick={() => go(p.id)}>
                <span className="icon" style={{ background: p.color }}>{p.icon}</span>
                <span className="label">
                  <span>{p.label}</span>
                  <small>{p.sub}</small>
                </span>
              </button>
            ))}
          </div>
          <div className="sidebar-footer">
            <Pill color={healthColor(overall)} live={overall === 'UP'}>
              {overall === 'UP' ? 'Système opérationnel' : overall === 'DEGRADED' ? 'Système dégradé' : overall === 'DOWN' ? 'BFF injoignable' : 'Connexion…'}
            </Pill>
            <button className="btn btn-sm" onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}>
              {theme === 'dark' ? <Sun size={14} /> : <Moon size={14} />} Thème {theme === 'dark' ? 'clair' : 'sombre'}
            </button>
            <div className="credits">
              Mini-projet SOA 2026 · FSM
              <br />
              Maatoug Mohamed Larbi · Sajed Dhiab
            </div>
          </div>
        </nav>

        <main className="main">
          <header className="page-header">
            <div>
              <h1>{meta.title}</h1>
              <p>{meta.description}</p>
            </div>
            <div className="header-actions">
              <button className="btn glass" onClick={() => setJournalOpen(!journalOpen)}>
                <Activity size={16} /> Journal réseau
                {unseen > 0 && !journalOpen && <span className="badge-count">{unseen > 99 ? '99+' : unseen}</span>}
              </button>
            </div>
          </header>

          {page === 'overview' && <Overview system={view} reachable={reachable} go={go} />}
          {page === 'restaurants' && <Restaurants />}
          {page === 'orders' && <Orders />}
          {page === 'payments' && <Payments />}
          {page === 'tests' && <Tests autoRun={autoRun} onAutoRunDone={() => setAutoRun(false)} />}
        </main>
      </div>

      {journalOpen && <Journal onClose={() => setJournalOpen(false)} />}
      <Toasts />
    </>
  );
}
