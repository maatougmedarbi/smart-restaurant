import { addLog, type Protocol } from '../lib/store';

/**
 * Every network call of the console goes through here: it measures the duration and writes the call into the
 * network journal (protocol, method, URL, status, bodies), so the demo always shows what really happened.
 */
export interface ApiResult<T = unknown> {
  status: number; // 0 = no answer (network error or client timeout)
  ok: boolean;
  ms: number;
  text: string;
  data: T | null;
  headers: Headers;
  networkError?: string;
}

export interface CallOptions {
  protocol: Protocol;
  label: string;
  method: string;
  url: string;
  json?: unknown;
  raw?: string;
  contentType?: string;
  silent?: boolean;
  timeoutMs?: number;
  note?: (result: ApiResult) => string | undefined;
}

export async function call<T = unknown>(o: CallOptions): Promise<ApiResult<T>> {
  const started = performance.now();
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), o.timeoutMs ?? 30000);
  const headers: Record<string, string> = { Accept: 'application/json, text/xml, */*' };
  let body: string | undefined;
  if (o.raw !== undefined) {
    body = o.raw;
    headers['Content-Type'] = o.contentType ?? 'text/plain';
  } else if (o.json !== undefined) {
    body = JSON.stringify(o.json);
    headers['Content-Type'] = 'application/json';
  }

  let result: ApiResult<T>;
  try {
    const response = await fetch(o.url, { method: o.method, headers, body, signal: controller.signal });
    const text = await response.text();
    let data: T | null = null;
    if (text && (response.headers.get('content-type') ?? '').includes('json')) {
      try {
        data = JSON.parse(text) as T;
      } catch {
        data = null;
      }
    }
    result = { status: response.status, ok: response.ok, ms: Math.round(performance.now() - started), text, data, headers: response.headers };
  } catch (e) {
    result = {
      status: 0,
      ok: false,
      ms: Math.round(performance.now() - started),
      text: '',
      data: null,
      headers: new Headers(),
      networkError: controller.signal.aborted ? 'pas de réponse (timeout côté navigateur)' : String(e),
    };
  } finally {
    clearTimeout(timer);
  }

  if (!o.silent) {
    addLog({
      protocol: o.protocol,
      label: o.label,
      method: o.method,
      url: o.url,
      status: result.status,
      ok: result.ok,
      ms: result.ms,
      note: o.note?.(result as ApiResult) ?? result.networkError,
      requestBody: body,
      responseBody: result.text,
    });
  }
  return result;
}
