import { useState } from 'react';
import { CreditCard, ExternalLink, FileCode2, RefreshCw, ShieldCheck, Send } from 'lucide-react';
import { consoleOrderId, soapApi, WSDL_URL, type ProcessPaymentInput, type SoapResult } from '../api/soap';
import { Banner, Card, Code, Field, HttpCode, ProtocolTag, Spinner } from '../components/ui';
import { toast } from '../lib/store';

interface Preset {
  label: string;
  expect: string;
  apply: (p: ProcessPaymentInput) => Partial<ProcessPaymentInput>;
}

const PRESETS: Preset[] = [
  { label: 'Approuvé', expect: 'APPROVED', apply: () => ({ customerId: 'customer-1', amount: '31.50', currency: 'TND', method: 'CARD' }) },
  { label: '> 500 TND', expect: 'REJECTED (réponse normale)', apply: () => ({ customerId: 'customer-1', amount: '620.00', currency: 'TND', method: 'CARD' }) },
  { label: 'Client BLOCKED', expect: 'REJECTED', apply: () => ({ customerId: 'BLOCKED', amount: '20.00', currency: 'TND', method: 'CARD' }) },
  { label: 'Montant 0', expect: 'SOAP Fault INVALID_AMOUNT', apply: () => ({ customerId: 'customer-1', amount: '0', currency: 'TND', method: 'CARD' }) },
  { label: 'Devise « TN »', expect: 'SOAP Fault INVALID_REQUEST', apply: () => ({ customerId: 'customer-1', amount: '15.00', currency: 'TN', method: 'CARD' }) },
  { label: 'Méthode « BITCOIN »', expect: 'SOAP Fault (XSD)', apply: () => ({ customerId: 'customer-1', amount: '15.00', currency: 'TND', method: 'BITCOIN' }) },
];

export function Payments() {
  const [form, setForm] = useState<ProcessPaymentInput>({ orderId: consoleOrderId(), customerId: 'customer-1', amount: '31.50', currency: 'TND', method: 'CARD' });
  const [txId, setTxId] = useState('');
  const [last, setLast] = useState<SoapResult | null>(null);
  const [busy, setBusy] = useState<string | null>(null);

  const set = (patch: Partial<ProcessPaymentInput>) => setForm((f) => ({ ...f, ...patch }));

  const process = async () => {
    setBusy('process');
    const r = await soapApi.processPayment(form);
    setBusy(null);
    setLast(r);
    if (r.outcome.kind === 'response') {
      if (r.outcome.fields.status === 'APPROVED') setTxId(r.outcome.fields.transactionId);
      toast(r.outcome.fields.status === 'APPROVED' ? 'success' : 'info', `ProcessPayment → ${r.outcome.fields.status} · ${r.result.ms} ms`);
    } else if (r.outcome.kind === 'fault') {
      toast('error', `SOAP Fault · ${r.outcome.faultString}`);
    } else {
      toast('error', r.result.networkError ?? r.outcome.message);
    }
  };

  const verify = async () => {
    setBusy('verify');
    const r = await soapApi.verifyPayment(txId);
    setBusy(null);
    setLast(r);
    toast(r.outcome.kind === 'response' ? 'success' : 'error',
      r.outcome.kind === 'response' ? `VerifyPayment → ${r.outcome.fields.status}` : r.outcome.kind === 'fault' ? `SOAP Fault · ${r.outcome.faultString}` : r.outcome.message);
  };

  const outcome = last?.outcome;

  return (
    <div className="grid grid-5-7">
      <div className="stack">
        <Card title="ProcessPayment" subtitle="Envoi d'une enveloppe SOAP à /ws (via la gateway)" icon={<CreditCard size={18} />} actions={<ProtocolTag protocol="SOAP" />}>
          <div className="row" style={{ gap: 6, marginBottom: 16 }}>
            {PRESETS.map((p) => (
              <button key={p.label} className="chip" title={`Attendu : ${p.expect}`} onClick={() => set({ ...p.apply(form), orderId: consoleOrderId() })}>
                {p.label}
              </button>
            ))}
          </div>
          <div className="form-grid">
            <Field label="orderId (xs:long)" className="full" hint="ID réservé à la console, jamais celui d'une vraie commande (idempotence par orderId)">
              <div className="row" style={{ flexWrap: 'nowrap' }}>
                <input className="input mono" value={form.orderId} onChange={(e) => set({ orderId: e.target.value })} />
                <button className="btn btn-icon" onClick={() => set({ orderId: consoleOrderId() })} title="Nouvel orderId">
                  <RefreshCw size={15} />
                </button>
              </div>
            </Field>
            <Field label="customerId">
              <input className="input" value={form.customerId} onChange={(e) => set({ customerId: e.target.value })} />
            </Field>
            <Field label="amount (xs:decimal)">
              <input className="input" value={form.amount} onChange={(e) => set({ amount: e.target.value })} />
            </Field>
            <Field label="currency">
              <input className="input" value={form.currency} onChange={(e) => set({ currency: e.target.value })} />
            </Field>
            <Field label="method">
              <select className="select" value={form.method} onChange={(e) => set({ method: e.target.value })}>
                {['CARD', 'CASH', 'WALLET', 'BITCOIN'].map((m) => (
                  <option key={m} value={m}>
                    {m}
                  </option>
                ))}
              </select>
            </Field>
          </div>
          <div className="row" style={{ marginTop: 18 }}>
            <button className="btn btn-soap" onClick={process} disabled={busy !== null}>
              {busy === 'process' ? <Spinner /> : <Send size={15} />} Envoyer ProcessPayment
            </button>
            <span className="faint small">Renvoyer le même orderId montre l'idempotence (même transaction).</span>
          </div>
        </Card>

        <Card title="VerifyPayment" subtitle="Deuxième opération du WSDL" icon={<ShieldCheck size={18} />} actions={<ProtocolTag protocol="SOAP" />}>
          <Field label="transactionId" hint="Rempli automatiquement après un paiement approuvé">
            <input className="input mono" value={txId} placeholder="TX-…" onChange={(e) => setTxId(e.target.value)} />
          </Field>
          <div className="row" style={{ marginTop: 14 }}>
            <button className="btn btn-soap" onClick={verify} disabled={!txId || busy !== null}>
              {busy === 'verify' ? <Spinner /> : <ShieldCheck size={15} />} Vérifier
            </button>
            <button className="chip" onClick={() => setTxId('TX-inconnue')}>TX inconnue (Fault)</button>
          </div>
        </Card>

        <Card title="Contrat WSDL" subtitle="Généré par Spring WS à partir du XSD (contract-first)" icon={<FileCode2 size={18} />}>
          <a className="btn" href={WSDL_URL} target="_blank" rel="noreferrer">
            <ExternalLink size={15} /> Ouvrir {WSDL_URL}
          </a>
        </Card>
      </div>

      <div className="stack">
        <Card
          title="Résultat"
          subtitle={last ? `${last.result.ms} ms` : 'Envoyez une requête'}
          actions={last && <HttpCode status={last.result.status} />}
        >
          {!outcome && <div className="muted small">La réponse SOAP (ou le SOAP Fault) s'affiche ici, avec les enveloppes XML complètes.</div>}
          {outcome?.kind === 'response' && (
            <>
              <Banner
                kind={outcome.fields.status === 'APPROVED' ? 'success' : 'warning'}
                title={`${outcome.operation} · ${outcome.fields.status}`}
              >
                {outcome.fields.message ?? (outcome.fields.amount ? `${outcome.fields.amount} ${outcome.fields.currency}` : '')}
              </Banner>
              <div className="grid grid-2" style={{ gap: 12, marginTop: 14 }}>
                {Object.entries(outcome.fields).map(([k, v]) => (
                  <div key={k}>
                    <div className="faint small">{k}</div>
                    <div className="mono" style={{ wordBreak: 'break-all' }}>{v}</div>
                  </div>
                ))}
              </div>
            </>
          )}
          {outcome?.kind === 'fault' && (
            <Banner kind="error" title={`SOAP Fault · ${outcome.faultCode}`}>
              {outcome.faultString}
            </Banner>
          )}
          {outcome?.kind === 'error' && <Banner kind="error" title="Pas de réponse SOAP">{last?.result.networkError ?? outcome.message}</Banner>}
        </Card>
        {last && (
          <div className="grid grid-2">
            <Card>
              <Code label="Requête SOAP" text={last.request} lang="xml" />
            </Card>
            <Card>
              <Code label="Réponse SOAP" text={last.result.text} lang="xml" />
            </Card>
          </div>
        )}
      </div>
    </div>
  );
}
