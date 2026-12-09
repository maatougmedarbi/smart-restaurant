import { useEffect, useState } from 'react';
import { call } from './http';

/** Health of every service and circuit breaker states, aggregated by the web-bff in one call. */

export interface ServiceHealth {
  name: string;
  role: string;
  status: string;
  latencyMs: number;
  detail: string;
}

export interface CircuitBreaker {
  name: string;
  state: 'CLOSED' | 'OPEN' | 'HALF_OPEN' | string;
  failureRate: string;
  failureRateThreshold: string;
  bufferedCalls: number;
  failedCalls: number;
  notPermittedCalls: number;
}

export interface SystemView {
  checkedAt: string;
  overall: 'UP' | 'DEGRADED';
  services: ServiceHealth[];
  circuitBreakers: CircuitBreaker[];
}

export const systemApi = {
  get: (silent = true) =>
    call<SystemView>({ protocol: 'BFF', label: 'GET /bff/v1/system', method: 'GET', url: '/bff/v1/system', silent, timeoutMs: 8000 }),
  gateway: () => call({ protocol: 'BFF', label: 'GET /healthz (gateway)', method: 'GET', url: '/healthz' }),
};

/** Polls the system view. `null` while loading; `reachable=false` if the BFF itself does not answer. */
export function useSystem(intervalMs = 3000) {
  const [view, setView] = useState<SystemView | null>(null);
  const [reachable, setReachable] = useState(true);
  useEffect(() => {
    let alive = true;
    let timer: ReturnType<typeof setTimeout>;
    const tick = async () => {
      const r = await systemApi.get();
      if (!alive) return;
      if (r.ok && r.data) {
        setView(r.data);
        setReachable(true);
      } else {
        setReachable(false);
      }
      timer = setTimeout(tick, intervalMs);
    };
    tick();
    return () => {
      alive = false;
      clearTimeout(timer);
    };
  }, [intervalMs]);
  return { view, reachable };
}
