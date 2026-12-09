import { restApi, type Dish, type Restaurant, type RestError } from '../api/rest';
import { ordersApi, watchOrder, type BffError, type Order, type OrderStatus } from '../api/orders';
import { consoleOrderId, soapApi, type SoapOutcome } from '../api/soap';
import { systemApi } from '../api/system';
import type { ApiResult } from '../api/http';
import type { Protocol } from './store';

/**
 * End-to-end scenarios run from the browser against the real system (through the gateway).
 * They only create their own data (a temporary restaurant, new orders, payments with console order ids).
 */

export interface Outcome {
  pass: boolean;
  actual: string;
}

export interface Scenario {
  id: string;
  protocol: Protocol;
  name: string;
  expect: string;
  run: (ctx: Ctx) => Promise<Outcome>;
}

/** Data shared between the scenarios of one run (ids created by earlier steps). */
export interface Ctx {
  restaurantId?: number;
  dishId?: number;
  orderId?: number;
  txId?: string;
  paymentOrderId?: number;
}

const ok = (actual: string): Outcome => ({ pass: true, actual });
const ko = (actual: string): Outcome => ({ pass: false, actual });
const check = (condition: boolean, actual: string) => (condition ? ok(actual) : ko(actual));

const restErr = (r: ApiResult) => (r.data as RestError | null)?.message ?? r.networkError ?? r.text.slice(0, 80);
const bffErr = (r: ApiResult) => (r.data as BffError | null) ?? null;
const describe = (r: ApiResult) => `HTTP ${r.status || '—'} · ${r.ms} ms`;

function grpcCase(expectedHttp: number, expectedGrpc: string) {
  return (r: ApiResult) => {
    const err = bffErr(r);
    return check(r.status === expectedHttp && err?.grpcStatus === expectedGrpc,
      `${describe(r)} · ${err?.grpcStatus ?? '—'} · ${err?.message ?? ''}`);
  };
}

const order = (customerId: string, items: { dishId: number; quantity: number }[], restaurantId = 1) => ({
  customerId, restaurantId, items, paymentMethod: 'CARD', deliveryAddress: '12 Rue de Carthage, Tunis',
});

function soapCase(outcome: SoapOutcome, r: ApiResult, pass: boolean): Outcome {
  if (outcome.kind === 'fault') return check(pass, `HTTP ${r.status} · Fault ${outcome.faultCode} · ${outcome.faultString}`);
  if (outcome.kind === 'response') return check(pass, `HTTP ${r.status} · ${outcome.operation} · ${outcome.fields.status ?? ''} ${outcome.fields.transactionId ?? ''}`);
  return ko(r.networkError ?? outcome.message);
}

/** Opens WatchOrder, drives the order to DELIVERED and collects the streamed statuses. */
function streamLifecycle(orderId: number): Promise<OrderStatus[]> {
  return new Promise((resolve, reject) => {
    const seen: OrderStatus[] = [];
    let started = false;
    const timeout = setTimeout(() => {
      close();
      reject(new Error(`flux incomplet : ${seen.join(' → ') || 'aucun événement'}`));
    }, 15000);
    const close = watchOrder(orderId, {
      onStatus: async (e) => {
        seen.push(e.status);
        if (!started && e.status === 'CONFIRMED') {
          started = true;
          for (const next of ['PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED'] as OrderStatus[]) {
            await ordersApi.changeStatus(orderId, next);
          }
        }
      },
      onEnd: () => {
        clearTimeout(timeout);
        resolve(seen);
      },
      onError: (grpc, message) => {
        clearTimeout(timeout);
        reject(new Error(`${grpc} · ${message}`));
      },
    });
  });
}

export const SCENARIOS: Scenario[] = [
  // ------------------------------------------------------------------ system
  {
    id: 'gateway', protocol: 'BFF', name: 'API Gateway joignable', expect: 'GET /healthz → 200',
    run: async () => {
      const r = await systemApi.gateway();
      return check(r.status === 200, describe(r));
    },
  },
  {
    id: 'system', protocol: 'BFF', name: 'Santé de tous les services (agrégée par le BFF)', expect: 'GET /bff/v1/system → tous UP',
    run: async () => {
      const r = await systemApi.get(false);
      const down = r.data?.services.filter((s) => s.status !== 'UP').map((s) => s.name) ?? [];
      return check(r.ok && down.length === 0, r.ok ? (down.length ? `DOWN : ${down.join(', ')}` : `${r.data!.services.length} services UP · ${r.ms} ms`) : describe(r));
    },
  },
  {
    id: 'breakers', protocol: 'BFF', name: 'Circuit breakers exposés', expect: 'restaurant et payment présents',
    run: async () => {
      const r = await systemApi.get(false);
      const names = r.data?.circuitBreakers.map((c) => `${c.name}=${c.state}`) ?? [];
      return check(names.length === 2, names.join(' · ') || describe(r));
    },
  },

  // ------------------------------------------------------------------ REST
  {
    id: 'rest-list', protocol: 'REST', name: 'Lister les restaurants', expect: 'GET /restaurants → 200, liste non vide',
    run: async () => {
      const r = await restApi.listRestaurants();
      return check(r.status === 200 && (r.data?.length ?? 0) > 0, `${describe(r)} · ${r.data?.length ?? 0} restaurants`);
    },
  },
  {
    id: 'rest-filter', protocol: 'REST', name: 'Filtre par cuisine (query param)', expect: '?cuisineType=Italian → seulement Italian',
    run: async () => {
      const r = await restApi.listRestaurants('Italian');
      const all = r.data ?? [];
      return check(r.status === 200 && all.length > 0 && all.every((x) => x.cuisineType?.toLowerCase() === 'italian'),
        `${describe(r)} · ${all.map((x) => x.name).join(', ')}`);
    },
  },
  {
    id: 'rest-404', protocol: 'REST', name: 'Restaurant inconnu', expect: 'GET /restaurants/999999 → 404 + JSON d\'erreur',
    run: async () => {
      const r = await restApi.getRestaurant(999999);
      return check(r.status === 404 && !!(r.data as RestError | null)?.message, `${describe(r)} · ${restErr(r)}`);
    },
  },
  {
    id: 'rest-400-id', protocol: 'REST', name: 'Identifiant non numérique', expect: 'GET /dishes/abc → 400',
    run: async () => {
      const r = await restApi.getDish('abc');
      return check(r.status === 400, `${describe(r)} · ${restErr(r)}`);
    },
  },
  {
    id: 'rest-validation', protocol: 'REST', name: 'Validation des entrées (@Valid)', expect: 'POST restaurant invalide → 400 + erreurs par champ',
    run: async () => {
      const r = await restApi.createRestaurant({ name: 'x' });
      const fields = (r.data as RestError | null)?.fieldErrors?.map((f) => f.field) ?? [];
      return check(r.status === 400 && fields.includes('name') && fields.includes('address'), `${describe(r)} · champs : ${fields.join(', ')}`);
    },
  },
  {
    id: 'rest-create', protocol: 'REST', name: 'Créer un restaurant', expect: 'POST → 201 + en-tête Location',
    run: async (ctx) => {
      const r = await restApi.createRestaurant({ name: 'Test Console', address: '1 Rue du Test, Monastir', cuisineType: 'Test', phone: '+21600000000', active: true });
      ctx.restaurantId = (r.data as Restaurant | null)?.id;
      const location = r.headers.get('Location') ?? '';
      return check(r.status === 201 && !!ctx.restaurantId && location.includes('/api/v1/restaurants/'), `${describe(r)} · id ${ctx.restaurantId} · Location ${location}`);
    },
  },
  {
    id: 'rest-update', protocol: 'REST', name: 'Modifier le restaurant', expect: 'PUT → 200, nom changé',
    run: async (ctx) => {
      if (!ctx.restaurantId) return ko('pas de restaurant créé');
      const r = await restApi.updateRestaurant(ctx.restaurantId, { name: 'Test Console (modifié)', address: '1 Rue du Test, Monastir', active: true });
      return check(r.status === 200 && (r.data as Restaurant | null)?.name === 'Test Console (modifié)', describe(r));
    },
  },
  {
    id: 'rest-dish-create', protocol: 'REST', name: 'Ajouter un plat', expect: 'POST /restaurants/{id}/dishes → 201',
    run: async (ctx) => {
      if (!ctx.restaurantId) return ko('pas de restaurant créé');
      const r = await restApi.createDish(ctx.restaurantId, { name: 'Plat test', description: 'créé par la console', price: 9.5, category: 'MAIN', available: true });
      ctx.dishId = (r.data as Dish | null)?.id;
      return check(r.status === 201 && !!ctx.dishId, `${describe(r)} · plat ${ctx.dishId}`);
    },
  },
  {
    id: 'rest-dish-invalid', protocol: 'REST', name: 'Plat invalide', expect: 'prix 0 → 400 · catégorie PIZZA → 400',
    run: async (ctx) => {
      if (!ctx.restaurantId) return ko('pas de restaurant créé');
      const a = await restApi.createDish(ctx.restaurantId, { name: 'x', price: 0, category: 'MAIN' });
      const b = await restApi.createDish(ctx.restaurantId, { name: 'x', price: 5, category: 'PIZZA' });
      return check(a.status === 400 && b.status === 400, `prix 0 → ${a.status} · PIZZA → ${b.status}`);
    },
  },
  {
    id: 'rest-patch', protocol: 'REST', name: 'Changer la disponibilité (PATCH)', expect: 'PATCH → 200, exclu de ?available=true',
    run: async (ctx) => {
      if (!ctx.dishId || !ctx.restaurantId) return ko('pas de plat créé');
      const r = await restApi.setAvailability(ctx.dishId, false);
      const available = await restApi.listDishes(ctx.restaurantId, true);
      const excluded = !(available.data ?? []).some((d) => d.id === ctx.dishId);
      return check(r.status === 200 && (r.data as Dish | null)?.available === false && excluded, `${describe(r)} · filtré : ${excluded}`);
    },
  },
  {
    id: 'rest-delete', protocol: 'REST', name: 'Supprimer plat et restaurant', expect: 'DELETE → 204, puis GET → 404',
    run: async (ctx) => {
      if (!ctx.dishId || !ctx.restaurantId) return ko('rien à supprimer');
      const d = await restApi.deleteDish(ctx.dishId);
      const r = await restApi.deleteRestaurant(ctx.restaurantId);
      const gone = await restApi.getRestaurant(ctx.restaurantId);
      return check(d.status === 204 && r.status === 204 && gone.status === 404, `plat ${d.status} · restaurant ${r.status} · GET ${gone.status}`);
    },
  },

  // ------------------------------------------------------------------ gRPC (through the BFF)
  {
    id: 'grpc-create', protocol: 'gRPC', name: 'CreateOrder (REST + SOAP en interne)', expect: 'CONFIRMED + transaction TX-…, total 25.00',
    run: async (ctx) => {
      const r = await ordersApi.create(order('C-100', [{ dishId: 1, quantity: 2 }]));
      const o = r.data as Order | null;
      ctx.orderId = o?.orderId;
      return check(r.status === 201 && o?.status === 'CONFIRMED' && !!o.transactionId?.startsWith('TX-') && o.totalAmount === '25.00',
        `${describe(r)} · #${o?.orderId} ${o?.status} ${o?.totalAmount} ${o?.transactionId ?? ''}`);
    },
  },
  {
    id: 'grpc-get', protocol: 'gRPC', name: 'GetOrder', expect: 'même commande, CONFIRMED',
    run: async (ctx) => {
      if (!ctx.orderId) return ko('pas de commande créée');
      const r = await ordersApi.get(ctx.orderId);
      return check(r.status === 200 && r.data?.orderId === ctx.orderId && r.data.status === 'CONFIRMED', `${describe(r)} · ${r.data?.status}`);
    },
  },
  {
    id: 'grpc-stream', protocol: 'gRPC', name: 'WatchOrder (server streaming)', expect: 'CONFIRMED → PREPARING → OUT_FOR_DELIVERY → DELIVERED, puis fin',
    run: async (ctx) => {
      if (!ctx.orderId) return ko('pas de commande créée');
      try {
        const seen = await streamLifecycle(ctx.orderId);
        const expected = ['CONFIRMED', 'PREPARING', 'OUT_FOR_DELIVERY', 'DELIVERED'];
        return check(JSON.stringify(seen) === JSON.stringify(expected), seen.join(' → '));
      } catch (e) {
        return ko((e as Error).message);
      }
    },
  },
  {
    id: 'grpc-transition', protocol: 'gRPC', name: 'Transition interdite', expect: 'DELIVERED → PREPARING : FAILED_PRECONDITION (409)',
    run: async (ctx) => {
      if (!ctx.orderId) return ko('pas de commande créée');
      return grpcCase(409, 'FAILED_PRECONDITION')(await ordersApi.changeStatus(ctx.orderId, 'PREPARING'));
    },
  },
  {
    id: 'grpc-cancel', protocol: 'gRPC', name: 'Annuler une commande confirmée', expect: 'CONFIRMED → CANCELLED autorisé',
    run: async () => {
      const created = await ordersApi.create(order('C-100', [{ dishId: 3, quantity: 1 }]));
      if (!created.data) return ko(describe(created));
      const r = await ordersApi.changeStatus(created.data.orderId, 'CANCELLED');
      return check(r.status === 200 && r.data?.status === 'CANCELLED', `${describe(r)} · #${created.data.orderId} ${r.data?.status}`);
    },
  },
  {
    id: 'grpc-unavailable-dish', protocol: 'gRPC', name: 'Plat indisponible (dish 4)', expect: 'FAILED_PRECONDITION (409)',
    run: async () => grpcCase(409, 'FAILED_PRECONDITION')(await ordersApi.create(order('C-100', [{ dishId: 4, quantity: 1 }]))),
  },
  {
    id: 'grpc-unknown-dish', protocol: 'gRPC', name: 'Plat inconnu (dish 999)', expect: 'NOT_FOUND (404)',
    run: async () => grpcCase(404, 'NOT_FOUND')(await ordersApi.create(order('C-100', [{ dishId: 999, quantity: 1 }]))),
  },
  {
    id: 'grpc-other-restaurant', protocol: 'gRPC', name: "Plat d'un autre restaurant (dish 5)", expect: 'INVALID_ARGUMENT (400)',
    run: async () => grpcCase(400, 'INVALID_ARGUMENT')(await ordersApi.create(order('C-100', [{ dishId: 5, quantity: 1 }]))),
  },
  {
    id: 'grpc-quantity', protocol: 'gRPC', name: 'Quantité 0', expect: 'INVALID_ARGUMENT (400)',
    run: async () => grpcCase(400, 'INVALID_ARGUMENT')(await ordersApi.create(order('C-100', [{ dishId: 1, quantity: 0 }]))),
  },
  {
    id: 'grpc-empty', protocol: 'gRPC', name: 'Commande vide', expect: 'INVALID_ARGUMENT (400)',
    run: async () => grpcCase(400, 'INVALID_ARGUMENT')(await ordersApi.create(order('C-100', []))),
  },
  {
    id: 'grpc-unknown-order', protocol: 'gRPC', name: 'Commande inconnue', expect: 'GetOrder 999999 → NOT_FOUND (404)',
    run: async () => grpcCase(404, 'NOT_FOUND')(await ordersApi.get(999999)),
  },
  {
    id: 'grpc-amount', protocol: 'gRPC', name: 'Montant > 500 TND (50 × dish 1)', expect: 'réponse normale PAYMENT_FAILED (pas une erreur)',
    run: async () => {
      const r = await ordersApi.create(order('C-100', [{ dishId: 1, quantity: 50 }]));
      return check(r.status === 201 && r.data?.status === 'PAYMENT_FAILED', `${describe(r)} · ${r.data?.status} · ${r.data?.statusMessage ?? ''}`);
    },
  },
  {
    id: 'grpc-blocked', protocol: 'gRPC', name: 'Client BLOCKED', expect: 'PAYMENT_FAILED',
    run: async () => {
      const r = await ordersApi.create(order('BLOCKED', [{ dishId: 1, quantity: 1 }]));
      return check(r.status === 201 && r.data?.status === 'PAYMENT_FAILED', `${describe(r)} · ${r.data?.status} · ${r.data?.statusMessage ?? ''}`);
    },
  },
  {
    id: 'bff-deadline', protocol: 'BFF', name: 'Deadline hors bornes refusée par le BFF', expect: '?deadlineMs=5 → 400 sans appel gRPC',
    run: async () => {
      const r = await ordersApi.raw('POST', '?deadlineMs=5', order('C-100', [{ dishId: 1, quantity: 1 }]));
      return check(r.status === 400 && !bffErr(r)?.grpcStatus, `${describe(r)} · ${bffErr(r)?.message ?? ''}`);
    },
  },

  // ------------------------------------------------------------------ SOAP
  {
    id: 'soap-wsdl', protocol: 'SOAP', name: 'WSDL publié', expect: 'GET /ws/payment.wsdl → 200, contient ProcessPayment',
    run: async () => {
      const r = await soapApi.wsdl();
      return check(r.status === 200 && r.text.includes('ProcessPayment') && r.text.includes('VerifyPayment'), `${describe(r)} · ${r.text.length} octets`);
    },
  },
  {
    id: 'soap-approved', protocol: 'SOAP', name: 'ProcessPayment approuvé', expect: 'APPROVED + transactionId',
    run: async (ctx) => {
      ctx.paymentOrderId = consoleOrderId();
      const s = await soapApi.processPayment({ orderId: ctx.paymentOrderId, customerId: 'customer-1', amount: '31.50', currency: 'TND', method: 'CARD' });
      const pass = s.outcome.kind === 'response' && s.outcome.fields.status === 'APPROVED';
      if (s.outcome.kind === 'response') ctx.txId = s.outcome.fields.transactionId;
      return soapCase(s.outcome, s.result, pass);
    },
  },
  {
    id: 'soap-idempotent', protocol: 'SOAP', name: 'Idempotence par orderId', expect: 'même orderId renvoyé → même transactionId',
    run: async (ctx) => {
      if (!ctx.paymentOrderId) return ko('pas de paiement');
      const s = await soapApi.processPayment({ orderId: ctx.paymentOrderId, customerId: 'customer-1', amount: '31.50', currency: 'TND', method: 'CARD' });
      const same = s.outcome.kind === 'response' && s.outcome.fields.transactionId === ctx.txId;
      return check(same, s.outcome.kind === 'response' ? `${s.outcome.fields.transactionId} ${same ? '= identique' : '≠ ' + ctx.txId}` : soapCase(s.outcome, s.result, false).actual);
    },
  },
  {
    id: 'soap-verify', protocol: 'SOAP', name: 'VerifyPayment', expect: 'APPROVED, montant 31.50',
    run: async (ctx) => {
      if (!ctx.txId) return ko('pas de transaction');
      const s = await soapApi.verifyPayment(ctx.txId);
      const pass = s.outcome.kind === 'response' && s.outcome.fields.status === 'APPROVED' && Number(s.outcome.fields.amount) === 31.5;
      return soapCase(s.outcome, s.result, pass);
    },
  },
  {
    id: 'soap-rejected', protocol: 'SOAP', name: 'Montant 600 TND', expect: 'REJECTED (réponse normale, pas de Fault)',
    run: async () => {
      const s = await soapApi.processPayment({ orderId: consoleOrderId(), customerId: 'customer-1', amount: '600.00', currency: 'TND', method: 'CARD' });
      return soapCase(s.outcome, s.result, s.outcome.kind === 'response' && s.outcome.fields.status === 'REJECTED');
    },
  },
  {
    id: 'soap-blocked', protocol: 'SOAP', name: 'Client BLOCKED', expect: 'REJECTED',
    run: async () => {
      const s = await soapApi.processPayment({ orderId: consoleOrderId(), customerId: 'BLOCKED', amount: '20.00', currency: 'TND', method: 'CARD' });
      return soapCase(s.outcome, s.result, s.outcome.kind === 'response' && s.outcome.fields.status === 'REJECTED');
    },
  },
  {
    id: 'soap-fault-amount', protocol: 'SOAP', name: 'Montant 0', expect: 'SOAP Fault INVALID_AMOUNT',
    run: async () => {
      const s = await soapApi.processPayment({ orderId: consoleOrderId(), customerId: 'customer-1', amount: '0', currency: 'TND', method: 'CARD' });
      return soapCase(s.outcome, s.result, s.outcome.kind === 'fault' && s.outcome.faultString.startsWith('INVALID_AMOUNT'));
    },
  },
  {
    id: 'soap-fault-currency', protocol: 'SOAP', name: 'Devise « TN »', expect: 'SOAP Fault INVALID_REQUEST',
    run: async () => {
      const s = await soapApi.processPayment({ orderId: consoleOrderId(), customerId: 'customer-1', amount: '15.00', currency: 'TN', method: 'CARD' });
      return soapCase(s.outcome, s.result, s.outcome.kind === 'fault' && s.outcome.faultString.startsWith('INVALID_REQUEST'));
    },
  },
  {
    id: 'soap-fault-xsd', protocol: 'SOAP', name: 'Requête non conforme au XSD', expect: 'élément method absent → SOAP Fault',
    run: async () => {
      const s = await soapApi.processPayment({ orderId: consoleOrderId(), customerId: 'customer-1', amount: '15.00', currency: 'TND' });
      return soapCase(s.outcome, s.result, s.outcome.kind === 'fault');
    },
  },
  {
    id: 'soap-fault-tx', protocol: 'SOAP', name: 'Transaction inconnue', expect: 'SOAP Fault TRANSACTION_NOT_FOUND',
    run: async () => {
      const s = await soapApi.verifyPayment('TX-inconnue');
      return soapCase(s.outcome, s.result, s.outcome.kind === 'fault' && s.outcome.faultString.startsWith('TRANSACTION_NOT_FOUND'));
    },
  },
];
