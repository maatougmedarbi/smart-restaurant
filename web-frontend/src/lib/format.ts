/** Formatting and light syntax highlighting (JSON / XML) for the code panels. */

export function money(value: number | string | undefined | null, currency = 'TND') {
  const n = typeof value === 'string' ? Number(value) : value ?? 0;
  return `${n.toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 })} ${currency}`;
}

export function time(d: Date | string | undefined | null) {
  if (!d) return '';
  const date = typeof d === 'string' ? new Date(d) : d;
  return date.toLocaleTimeString('fr-FR', { hour: '2-digit', minute: '2-digit', second: '2-digit' });
}

export function prettyJson(text: string | undefined | null): string {
  if (!text) return '';
  try {
    return JSON.stringify(JSON.parse(text), null, 2);
  } catch {
    return text;
  }
}

/** Indents an XML string (the SOAP envelopes come back on one line). */
export function prettyXml(xml: string | undefined | null): string {
  if (!xml) return '';
  const tokens = xml.replace(/>\s*</g, '><').replace(/</g, '\n<').split('\n').filter(Boolean);
  let depth = 0;
  const lines: string[] = [];
  for (const raw of tokens) {
    const token = raw.trim();
    if (token.startsWith('</')) depth = Math.max(depth - 1, 0);
    lines.push('  '.repeat(depth) + token);
    const opening = token.startsWith('<') && !token.startsWith('</') && !token.startsWith('<?') && !token.startsWith('<!');
    const selfClosing = token.endsWith('/>');
    const closesOnSameLine = /<\/[^>]+>$/.test(token) && !token.startsWith('</');
    if (opening && !selfClosing && !closesOnSameLine) depth++;
  }
  return lines.join('\n');
}

const escapeHtml = (s: string) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

export function highlightJson(text: string): string {
  return escapeHtml(text).replace(
    /("(?:\\.|[^"\\])*")(\s*:)?|\b(true|false|null)\b|(-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?)/g,
    (_m, str: string | undefined, colon: string | undefined, bool: string | undefined, num: string | undefined) => {
      if (str) return colon ? `<span class="k">${str}</span>${colon}` : `<span class="s">${str}</span>`;
      if (bool) return `<span class="b">${bool}</span>`;
      if (num) return `<span class="n">${num}</span>`;
      return _m;
    },
  );
}

export function highlightXml(text: string): string {
  return escapeHtml(text).replace(
    /(&lt;\/?)([\w:.-]+)((?:\s+[\w:.-]+="[^"]*")*)(\s*\/?&gt;)/g,
    (_m, open: string, name: string, attrs: string, close: string) => {
      const a = attrs.replace(/([\w:.-]+)(=)("[^"]*")/g, '<span class="a">$1</span>$2<span class="s">$3</span>');
      return `<span class="p">${open}</span><span class="t">${name}</span>${a}<span class="p">${close}</span>`;
    },
  );
}

export function httpClass(status: number) {
  if (status >= 200 && status < 300) return 'c-ok';
  if (status >= 400 && status < 500) return 'c-warn';
  return 'c-err';
}

export const sleep = (ms: number) => new Promise((resolve) => setTimeout(resolve, ms));
