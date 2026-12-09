import { call, type ApiResult } from './http';

/**
 * SOAP Payment Service (contracts/soap/payment.xsd). The console builds the real SOAP envelope, posts it to
 * /ws through the gateway and reads the answer (response or SOAP Fault) with the browser's XML parser.
 */

const SOAP_NS = 'http://schemas.xmlsoap.org/soap/envelope/';
export const PAYMENT_NS = 'http://smartrestaurant.com/payment';
export const SOAP_URL = '/ws';
export const WSDL_URL = '/ws/payment.wsdl';

export type SoapMethod = 'CARD' | 'CASH' | 'WALLET';

export interface ProcessPaymentInput {
  orderId: string | number;
  customerId: string;
  amount: string | number;
  currency: string;
  method: SoapMethod | string;
}

export type SoapOutcome =
  | { kind: 'response'; operation: string; fields: Record<string, string> }
  | { kind: 'fault'; faultCode: string; faultString: string }
  | { kind: 'error'; message: string };

export interface SoapResult {
  request: string;
  result: ApiResult;
  outcome: SoapOutcome;
}

const esc = (v: string | number) =>
  String(v).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');

function envelope(body: string) {
  return `<soapenv:Envelope xmlns:soapenv="${SOAP_NS}" xmlns:pay="${PAYMENT_NS}">
  <soapenv:Header/>
  <soapenv:Body>
${body}
  </soapenv:Body>
</soapenv:Envelope>`;
}

/** Build a ProcessPayment envelope. Fields left undefined are omitted (to show an XSD validation fault). */
export function processPaymentEnvelope(p: Partial<ProcessPaymentInput>) {
  const field = (name: keyof ProcessPaymentInput) =>
    p[name] === undefined ? '' : `      <pay:${name}>${esc(p[name] as string | number)}</pay:${name}>\n`;
  return envelope(
    `    <pay:ProcessPaymentRequest>\n${field('orderId')}${field('customerId')}${field('amount')}${field('currency')}${field('method')}    </pay:ProcessPaymentRequest>`,
  );
}

export function verifyPaymentEnvelope(transactionId: string) {
  return envelope(
    `    <pay:VerifyPaymentRequest>\n      <pay:transactionId>${esc(transactionId)}</pay:transactionId>\n    </pay:VerifyPaymentRequest>`,
  );
}

export function parseSoap(text: string): SoapOutcome {
  if (!text) return { kind: 'error', message: 'réponse vide' };
  const doc = new DOMParser().parseFromString(text, 'text/xml');
  if (doc.getElementsByTagName('parsererror').length > 0) return { kind: 'error', message: 'réponse non XML' };
  const fault = doc.getElementsByTagNameNS(SOAP_NS, 'Fault')[0];
  if (fault) {
    return {
      kind: 'fault',
      faultCode: fault.getElementsByTagName('faultcode')[0]?.textContent ?? '',
      faultString: fault.getElementsByTagName('faultstring')[0]?.textContent ?? '',
    };
  }
  const body = doc.getElementsByTagNameNS(SOAP_NS, 'Body')[0];
  const response = body ? Array.from(body.children)[0] : undefined;
  if (!response) return { kind: 'error', message: 'corps SOAP vide' };
  const fields: Record<string, string> = {};
  Array.from(response.children).forEach((child) => {
    fields[child.localName] = child.textContent ?? '';
  });
  return { kind: 'response', operation: response.localName, fields };
}

async function send(operation: string, request: string): Promise<SoapResult> {
  const result = await call({
    protocol: 'SOAP',
    label: `PaymentService/${operation}`,
    method: 'POST',
    url: SOAP_URL,
    raw: request,
    contentType: 'text/xml; charset=utf-8',
    note: (r) => {
      const outcome = parseSoap(r.text);
      if (outcome.kind === 'fault') return `SOAP Fault ${outcome.faultCode}: ${outcome.faultString}`;
      if (outcome.kind === 'response') return outcome.fields.status ? `status ${outcome.fields.status}` : outcome.operation;
      return r.networkError ?? outcome.message;
    },
  });
  return { request, result, outcome: parseSoap(result.text) };
}

export const soapApi = {
  processPayment: (input: Partial<ProcessPaymentInput>) => send('ProcessPayment', processPaymentEnvelope(input)),
  verifyPayment: (transactionId: string) => send('VerifyPayment', verifyPaymentEnvelope(transactionId)),
  sendRaw: (operation: string, request: string) => send(operation, request),
  wsdl: () => call({ protocol: 'SOAP', label: 'GET /ws/payment.wsdl', method: 'GET', url: WSDL_URL }),
};

/**
 * Order ids used by the console for direct payments. They are far above real order ids on purpose:
 * the Payment Service is idempotent by orderId, so a test payment must never share an id with a real order.
 */
let counter = 0;
export function consoleOrderId() {
  counter = (counter + 1) % 1000;
  return Date.now() * 1000 + counter; // ~1.7e15: unique, still a safe JS integer and a valid xs:long
}
