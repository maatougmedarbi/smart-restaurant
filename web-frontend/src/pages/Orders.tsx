import { useEffect, useMemo, useState, type CSSProperties } from 'react';
import { Ban, CircleX, Radio, RefreshCw, Search, Send, ShoppingBag, Timer } from 'lucide-react';
import { restApi, type Dish, type Restaurant } from '../api/rest';
import {
  isFinal, NEXT_STATUS, ordersApi, STATUS_META, watchOrder,
  type BffError, type Order, type OrderStatus, type PaymentMethod, type StatusEvent,
} from '../api/orders';
import { Banner, Card, Empty, Field, Pill, ProtocolTag, Segmented, Spinner, Stepper } from '../components/ui';
import { money, time } from '../lib/format';
import { session, toast } from '../lib/store';

type StreamState = 'idle' | 'connecting' | 'live' | 'ended' | 'error';

interface ErrorView {
  http: number;
  grpc: string | null;
  message: string;
  ms: number;
}

export function Orders() {
  // ---- composer ----
  const [restaurants, setRestaurants] = useState<Restaurant[]>([]);
  const [restaurantId, setRestaurantId] = useState<number>(1);
  const [dishes, setDishes] = useState<Dish[]>([]);
  const [cart, setCart] = useState<Record<number, number>>({});
  const [customerId, setCustomerId] = useState('C-100');
  const [method, setMethod] = useState<PaymentMethod>('CARD');
  const [address, setAddress] = useState('12 Rue de Carthage, Tunis');
  const [deadline, setDeadline] = useState(15000);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<ErrorView | null>(null);
  const [lastMs, setLastMs] = useState<number | null>(null);

  // ---- active order ----
  const [order, setOrder] = useState<Order | null>(null);
  const [events, setEvents] = useState<StatusEvent[]>([]);
  const [stream, setStream] = useState<StreamState>('idle');
  const [streamError, setStreamError] = useState<string | null>(null);
  const [mine, setMine] = useState<Order[]>([]);
  const [lookup, setLookup] = useState('');
  const [busy, setBusy] = useState<string | null>(null);

  useEffect(() => {
    restApi.listRestaurants(undefined, true).then((r) => r.ok && r.data && setRestaurants(r.data));
  }, []);

  useEffect(() => {
    setCart({});
    restApi.listDishes(restaurantId, false, true).then((r) => setDishes(r.ok && r.data ? r.data : []));
  }, [restaurantId]);

  // WatchOrder stream of the active order (gRPC server streaming relayed as SSE by the BFF)
  const activeId = order?.orderId;
  useEffect(() => {
    if (activeId == null) return;
    setEvents([]);
    setStreamError(null);
    setStream('connecting');
    return watchOrder(activeId, {
      onOpen: () => setStream('live'),
      onStatus: (e) => {
        setEvents((prev) => [...prev, e]);
        setOrder((o) => (o && o.orderId === e.orderId ? { ...o, status: e.status, statusMessage: e.message } : o));
        setMine((list) => list.map((o) => (o.orderId === e.orderId ? { ...o, status: e.status } : o)));
      },
      onEnd: () => setStream('ended'),
      onError: (grpcStatus, message) => {
        setStream('error');
        setStreamError(`${grpcStatus} · ${message}`);
      },
    });
  }, [activeId]);

  const items = useMemo(() => Object.entries(cart).filter(([, q]) => q > 0).map(([id, q]) => ({ dishId: Number(id), quantity: q })), [cart]);
  const total = items.reduce((sum, i) => sum + (dishes.find((d) => d.id === i.dishId)?.price ?? 0) * i.quantity, 0);

  const showError = (r: { status: number; ms: number; data: unknown; networkError?: string }) => {
    const err = r.data as BffError | null;
    setError({ http: r.status, grpc: err?.grpcStatus ?? null, message: err?.message ?? r.networkError ?? 'erreur', ms: r.ms });
    toast('error', `${err?.grpcStatus ?? `HTTP ${r.status}`} · ${err?.message ?? r.networkError ?? ''}`);
  };

  const create = async () => {
    setSending(true);
    setError(null);
    const r = await ordersApi.create({ customerId, restaurantId, items, paymentMethod: method, deliveryAddress: address }, deadline);
    setSending(false);
    setLastMs(r.ms);
    if (r.ok && r.data) {
      const created = r.data;
      setOrder(created);
      setMine((list) => [created, ...list.filter((o) => o.orderId !== created.orderId)].slice(0, 12));
      session.set((s) => ({ ...s, ordersCreated: s.ordersCreated + 1 }));
      toast(created.status === 'CONFIRMED' ? 'success' : 'info', `Commande #${created.orderId} · ${STATUS_META[created.status].label} · ${r.ms} ms`);
    } else {
      showError(r);
    }
  };

  const open = async (id: number | string) => {
    setBusy('lookup');
    const r = await ordersApi.get(id);
    setBusy(null);
    if (r.ok && r.data) {
      setOrder(r.data);
      setMine((list) => [r.data!, ...list.filter((o) => o.orderId !== r.data!.orderId)].slice(0, 12));
    } else {
      showError(r);
    }
  };

  const change = async (status: OrderStatus) => {
    if (!order) return;
    setBusy(status);
    const r = await ordersApi.changeStatus(order.orderId, status);
    setBusy(null);
    if (r.ok && r.data) {
      setOrder(r.data);
      toast('success', `UpdateOrderStatus → ${STATUS_META[status].label} · ${r.ms} ms`);
    } else {
      showError(r);
    }
  };

  // to show FAILED_PRECONDITION: a transition the server refuses
  const forbidden: OrderStatus | null = order ? (order.status === 'DELIVERED' ? 'PREPARING' : order.status === 'CONFIRMED' ? 'DELIVERED' : 'PENDING') : null;

  return (
    <div className="grid grid-5-7">
      <div className="stack">
        <Card title="Nouvelle commande" subtitle="CreateOrder (gRPC) via le web-bff" icon={<ShoppingBag size={18} />} actions={<ProtocolTag protocol="gRPC" />}>
          <div className="stack" style={{ gap: 16 }}>
            <Field label="Restaurant">
              <select className="select" value={restaurantId} onChange={(e) => setRestaurantId(Number(e.target.value))}>
                {restaurants.map((r) => (
                  <option key={r.id} value={r.id}>
                    {r.name} (#{r.id})
                  </option>
                ))}
              </select>
            </Field>

            <div>
              <div className="field" style={{ marginBottom: 6 }}>
                <label>Plats (catalogue REST)</label>
              </div>
              <div className="list">
                {dishes.length === 0 && <div className="muted small" style={{ padding: 8 }}>Aucun plat.</div>}
                {dishes.map((d) => (
                  <div key={d.id} className={`dish-row ${d.available ? '' : 'off'}`} style={{ gridTemplateColumns: 'minmax(0,1fr) auto auto' }}>
                    <div style={{ minWidth: 0 }}>
                      <span className="title" style={{ fontWeight: 600 }}>{d.name}</span>{' '}
                      <span className="faint small">#{d.id}</span>
                      {!d.available && <div className="small c-warn">indisponible (→ FAILED_PRECONDITION)</div>}
                    </div>
                    <span className="price small">{money(d.price)}</span>
                    <Stepper value={cart[d.id] ?? 0} onChange={(q) => setCart({ ...cart, [d.id]: q })} />
                  </div>
                ))}
              </div>
            </div>

            <div className="form-grid">
              <Field label="Client (customer_id)" hint={<>« BLOCKED » → paiement refusé</>}>
                <input className="input" value={customerId} onChange={(e) => setCustomerId(e.target.value)} />
              </Field>
              <Field label="Paiement">
                <Segmented<PaymentMethod>
                  value={method}
                  onChange={setMethod}
                  options={[
                    { value: 'CARD', label: 'Carte' },
                    { value: 'CASH', label: 'Espèces' },
                    { value: 'WALLET', label: 'Wallet' },
                  ]}
                />
              </Field>
              <div className="row full" style={{ gap: 6 }}>
                {['C-100', 'C-200', 'BLOCKED'].map((c) => (
                  <button key={c} className={`chip ${customerId === c ? 'on' : ''}`} onClick={() => setCustomerId(c)}>
                    {c}
                  </button>
                ))}
              </div>
              <Field label="Adresse de livraison" className="full">
                <input className="input" value={address} onChange={(e) => setAddress(e.target.value)} />
              </Field>
              <Field
                label={`Deadline gRPC côté client : ${(deadline / 1000).toLocaleString('fr-FR')} s`}
                className="full"
                hint="Paiement lent (PAYMENT_SIMULATED_DELAY_MS=5000) + deadline 3 s → DEADLINE_EXCEEDED, la commande reste PENDING"
              >
                <input className="range" type="range" min={500} max={20000} step={500} value={deadline} onChange={(e) => setDeadline(Number(e.target.value))} />
              </Field>
            </div>

            <div className="divider" style={{ margin: 0 }} />
            <div className="row-between">
              <div>
                <div className="muted small">Total estimé</div>
                <div className="price" style={{ fontSize: 22 }}>{money(total)}</div>
                {total > 500 && <div className="small c-warn">au-dessus de 500 TND : le paiement SOAP sera refusé</div>}
              </div>
              <button className="btn btn-grpc btn-lg" onClick={create} disabled={sending}>
                {sending ? <Spinner /> : <Send size={16} />} Commander
              </button>
            </div>
            {lastMs !== null && !error && <div className="faint small">Dernière réponse en {lastMs} ms</div>}
            {error && (
              <Banner kind="error" title={`${error.grpc ?? 'Erreur'} → HTTP ${error.http || '—'}`}>
                {error.message} · {error.ms} ms
              </Banner>
            )}
          </div>
        </Card>

        <Card title="Ouvrir une commande" subtitle="GetOrder par identifiant" icon={<Search size={18} />}>
          <div className="row" style={{ flexWrap: 'nowrap' }}>
            <input className="input" placeholder="ID de commande, ex. 1" value={lookup} onChange={(e) => setLookup(e.target.value)}
              onKeyDown={(e) => e.key === 'Enter' && lookup && open(lookup)} />
            <button className="btn btn-grpc" disabled={!lookup || busy === 'lookup'} onClick={() => open(lookup)}>
              {busy === 'lookup' ? <Spinner /> : <Search size={15} />} GetOrder
            </button>
          </div>
          {mine.length > 0 && (
            <div className="row" style={{ marginTop: 14, gap: 6 }}>
              {mine.map((o) => (
                <button key={o.orderId} className={`chip ${order?.orderId === o.orderId ? 'on' : ''}`} onClick={() => setOrder(o)}>
                  <span className="dot" style={{ width: 7, height: 7, borderRadius: 4, background: STATUS_META[o.status].color }} />#{o.orderId}
                </button>
              ))}
            </div>
          )}
        </Card>
      </div>

      <div className="stack">
        {!order ? (
          <Card>
            <Empty icon={<ShoppingBag size={34} />}>
              Passez une commande ou ouvrez-en une : son statut s'affichera ici, mis à jour en direct par le flux WatchOrder.
            </Empty>
          </Card>
        ) : (
          <>
            <Card
              title={`Commande #${order.orderId}`}
              subtitle={`${order.customerId} · restaurant #${order.restaurantId} · ${order.createdAt ? new Date(order.createdAt).toLocaleString('fr-FR') : ''}`}
              actions={
                <>
                  <button className="btn btn-ghost btn-icon btn-sm" onClick={() => open(order.orderId)} aria-label="Rafraîchir (GetOrder)">
                    <RefreshCw size={15} />
                  </button>
                  <Pill color={STATUS_META[order.status].color} large live={!isFinal(order.status)}>
                    {STATUS_META[order.status].label}
                  </Pill>
                </>
              }
            >
              <div className="list">
                {order.items.map((i) => (
                  <div key={i.dishId} className="row-between" style={{ padding: '6px 4px' }}>
                    <span>
                      <strong>{i.quantity}×</strong> {i.name} <span className="faint small">#{i.dishId}</span>
                    </span>
                    <span className="price">{money(Number(i.unitPrice) * i.quantity, order.currency)}</span>
                  </div>
                ))}
              </div>
              <div className="divider" />
              <div className="row-between">
                <span className="muted">Total</span>
                <span className="price" style={{ fontSize: 20 }}>{money(order.totalAmount, order.currency)}</span>
              </div>
              <div className="grid grid-2" style={{ gap: 12, marginTop: 14 }}>
                <div>
                  <div className="faint small">Transaction (SOAP)</div>
                  <div className="mono">{order.transactionId ?? '—'}</div>
                </div>
                <div>
                  <div className="faint small">Message</div>
                  <div className="small">{order.statusMessage ?? '—'}</div>
                </div>
              </div>

              <div className="divider" />
              <div className="muted small" style={{ marginBottom: 8 }}>UpdateOrderStatus</div>
              <div className="row">
                {NEXT_STATUS[order.status].map((s) => (
                  <button key={s} className={`btn btn-sm ${s === 'CANCELLED' ? 'btn-danger' : 'btn-grpc'}`} disabled={busy !== null} onClick={() => change(s)}>
                    {busy === s ? <Spinner size={14} /> : s === 'CANCELLED' ? <Ban size={14} /> : null}
                    {STATUS_META[s].label}
                  </button>
                ))}
                {isFinal(order.status) && <span className="faint small">Statut final : plus aucune transition.</span>}
                {forbidden && (
                  <button className="btn btn-sm" disabled={busy !== null} onClick={() => change(forbidden)} title="Montre FAILED_PRECONDITION">
                    <CircleX size={14} /> Transition interdite → {STATUS_META[forbidden].label}
                  </button>
                )}
              </div>
            </Card>

            <Card
              title="Flux WatchOrder"
              subtitle="Server streaming gRPC, relayé au navigateur en Server-Sent Events par le web-bff"
              icon={<Radio size={18} />}
              actions={
                stream === 'live' ? (
                  <Pill color="var(--green)" live>connecté</Pill>
                ) : stream === 'connecting' ? (
                  <span className="row small muted"><Spinner size={14} /> connexion…</span>
                ) : stream === 'ended' ? (
                  <Pill color="var(--gray)">terminé (statut final)</Pill>
                ) : stream === 'error' ? (
                  <Pill color="var(--red)">erreur</Pill>
                ) : null
              }
            >
              {streamError && <Banner kind="error" title="Flux interrompu">{streamError}</Banner>}
              <div className="timeline" style={{ marginTop: streamError ? 14 : 0 }}>
                {events.length === 0 && <div className="muted small">En attente du premier statut…</div>}
                {events.map((e, i) => (
                  <div key={i} className="event" style={{ '--c': STATUS_META[e.status].color } as CSSProperties}>
                    <div className="row-between">
                      <strong>{STATUS_META[e.status].label}</strong>
                      <span className="faint small tabular">{time(e.changedAt)}</span>
                    </div>
                    <div className="small muted">
                      {e.status} · {e.message}
                    </div>
                  </div>
                ))}
              </div>
              {!isFinal(order.status) && (
                <div className="faint small row" style={{ marginTop: 14, gap: 6 }}>
                  <Timer size={13} /> Une commande PENDING est repayée automatiquement toutes les 15 s quand le paiement revient.
                </div>
              )}
            </Card>
          </>
        )}
      </div>
    </div>
  );
}
