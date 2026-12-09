import { addLog } from '../lib/store';
import { call, type ApiResult } from './http';

/**
 * Orders = gRPC service. The browser cannot speak gRPC, so it calls the web-bff (HTTP/JSON), which makes the
 * real gRPC call to order-service with a client deadline. The journal shows the gRPC method and status code.
 */

export type OrderStatus =
  | 'PENDING'
  | 'CONFIRMED'
  | 'PREPARING'
  | 'OUT_FOR_DELIVERY'
  | 'DELIVERED'
  | 'PAYMENT_FAILED'
  | 'CANCELLED';

export type PaymentMethod = 'CARD' | 'CASH' | 'WALLET';

export interface OrderItem {
  dishId: number;
  name: string;
  quantity: number;
  unitPrice: string;
}

export interface Order {
  orderId: number;
  customerId: string;
  restaurantId: number;
  items: OrderItem[];
  totalAmount: string;
  currency: string;
  status: OrderStatus;
  transactionId: string | null;
  statusMessage: string | null;
  createdAt: string | null;
  deliveryAddress: string;
}

export interface StatusEvent {
  orderId: number;
  status: OrderStatus;
  message: string;
  changedAt: string | null;
}

/** Error JSON of the BFF: grpcStatus keeps the original gRPC code. */
export interface BffError {
  status: number;
  error: string;
  message: string;
  grpcStatus: string | null;
}

export interface CreateOrderInput {
  customerId: string;
  restaurantId: number;
  items: { dishId: number; quantity: number }[];
  paymentMethod: PaymentMethod;
  deliveryAddress: string;
}

export const STATUS_META: Record<OrderStatus, { label: string; color: string }> = {
  PENDING: { label: 'En attente', color: 'var(--yellow)' },
  CONFIRMED: { label: 'Confirmée', color: 'var(--blue)' },
  PREPARING: { label: 'En préparation', color: 'var(--indigo)' },
  OUT_FOR_DELIVERY: { label: 'En livraison', color: 'var(--teal)' },
  DELIVERED: { label: 'Livrée', color: 'var(--green)' },
  PAYMENT_FAILED: { label: 'Paiement refusé', color: 'var(--red)' },
  CANCELLED: { label: 'Annulée', color: 'var(--gray)' },
};

/** Same rules as OrderStatus.canTransitionTo in order-service (only used to suggest the next buttons). */
export const NEXT_STATUS: Record<OrderStatus, OrderStatus[]> = {
  PENDING: ['CONFIRMED', 'PAYMENT_FAILED', 'CANCELLED'],
  CONFIRMED: ['PREPARING', 'CANCELLED'],
  PREPARING: ['OUT_FOR_DELIVERY'],
  OUT_FOR_DELIVERY: ['DELIVERED'],
  DELIVERED: [],
  PAYMENT_FAILED: [],
  CANCELLED: [],
};

export const isFinal = (s: OrderStatus) => NEXT_STATUS[s].length === 0;

const BASE = '/bff/v1/orders';

function grpcNote(rpc: string, deadlineMs?: number) {
  return (r: ApiResult) => {
    const deadline = deadlineMs ? ` · deadline ${deadlineMs} ms` : '';
    if (r.ok) return `gRPC OK${deadline}`;
    const err = r.data as BffError | null;
    return err?.grpcStatus ? `gRPC ${err.grpcStatus}${deadline}` : err?.message ?? r.networkError ?? `${rpc} a échoué`;
  };
}

const query = (deadlineMs?: number) => (deadlineMs ? `?deadlineMs=${deadlineMs}` : '');

export const ordersApi = {
  create: (input: CreateOrderInput | Record<string, unknown>, deadlineMs?: number) =>
    call<Order>({
      protocol: 'gRPC',
      label: 'OrderService/CreateOrder',
      method: 'POST',
      url: `${BASE}${query(deadlineMs)}`,
      json: input,
      timeoutMs: 70000,
      note: grpcNote('CreateOrder', deadlineMs),
    }),
  get: (orderId: number | string, deadlineMs?: number) =>
    call<Order>({
      protocol: 'gRPC',
      label: 'OrderService/GetOrder',
      method: 'GET',
      url: `${BASE}/${orderId}${query(deadlineMs)}`,
      note: grpcNote('GetOrder', deadlineMs),
    }),
  changeStatus: (orderId: number, status: OrderStatus | string) =>
    call<Order>({
      protocol: 'gRPC',
      label: 'OrderService/UpdateOrderStatus',
      method: 'PATCH',
      url: `${BASE}/${orderId}/status`,
      json: { status },
      note: grpcNote('UpdateOrderStatus'),
    }),
  /** Raw call used by the tests to check the BFF validation (deadline out of bounds, ...). */
  raw: (method: string, path: string, json?: unknown) =>
    call<BffError>({ protocol: 'BFF', label: `${method} ${BASE}${path}`, method, url: `${BASE}${path}`, json }),
};

export interface WatchHandlers {
  onOpen?: () => void;
  onStatus: (e: StatusEvent) => void;
  onEnd: () => void;
  onError: (grpcStatus: string, message: string) => void;
}

/** WatchOrder (gRPC server streaming), relayed by the BFF as Server-Sent Events. Returns a function that closes it. */
export function watchOrder(orderId: number, h: WatchHandlers): () => void {
  const url = `${BASE}/${orderId}/events`;
  const started = performance.now();
  const source = new EventSource(url);
  let finished = false;
  const finish = () => {
    finished = true;
    source.close();
  };

  source.onopen = () => {
    addLog({ protocol: 'gRPC', label: 'OrderService/WatchOrder (stream)', method: 'SSE', url, status: 200, ok: true,
      ms: Math.round(performance.now() - started), note: 'flux ouvert (server streaming)' });
    h.onOpen?.();
  };
  source.addEventListener('status', (e) => h.onStatus(JSON.parse((e as MessageEvent).data) as StatusEvent));
  source.addEventListener('end', () => {
    finish();
    addLog({ protocol: 'gRPC', label: 'OrderService/WatchOrder (stream)', method: 'SSE', url, status: 200, ok: true,
      ms: Math.round(performance.now() - started), note: 'flux terminé par le serveur (statut final)' });
    h.onEnd();
  });
  // "error" is both our SSE event (with data) and the browser's connection error event (without data)
  source.addEventListener('error', (e) => {
    if (finished) return;
    const data = (e as MessageEvent).data as string | undefined;
    finish();
    const parsed = data ? (JSON.parse(data) as { grpcStatus: string; message: string }) : null;
    const grpcStatus = parsed?.grpcStatus ?? 'UNAVAILABLE';
    const message = parsed?.message ?? 'flux interrompu (BFF ou order-service injoignable)';
    addLog({ protocol: 'gRPC', label: 'OrderService/WatchOrder (stream)', method: 'SSE', url, status: parsed ? 200 : 0,
      ok: false, ms: Math.round(performance.now() - started), note: `gRPC ${grpcStatus}` });
    h.onError(grpcStatus, message);
  });
  return finish;
}
