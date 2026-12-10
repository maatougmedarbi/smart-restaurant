// Builds Rapport-Smart-Restaurant.pdf from rapport.md (plain A4 layout, page numbers).
// Usage (from the repository root):  node docs/rapport/build-pdf.mjs
// Needs Node 18+ and Microsoft Edge or Google Chrome (used headless to print the PDF). No npm package.
import { readFileSync, writeFileSync, existsSync, mkdtempSync } from 'node:fs';
import { spawnSync } from 'node:child_process';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const source = readFileSync(join(here, 'rapport.md'), 'utf8').replace(/\r\n/g, '\n');
const output = join(here, 'Rapport-Smart-Restaurant.pdf');

// ------------------------------------------------------------------ inline Markdown
const escape = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
const frenchSpaces = (s) => s.replace(/ ([:;!?»])/g, '\u00a0$1').replace(/« /g, '«\u00a0');

function inline(text) {
  return text
    .split(/(`[^`]*`)/)
    .map((part, i) => {
      if (i % 2 === 1) return `<code>${escape(part.slice(1, -1))}</code>`;
      return frenchSpaces(escape(part))
        .replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>')
        .replace(/(^|[^*])\*([^*\s][^*]*?)\*/g, '$1<em>$2</em>');
    })
    .join('');
}

// ------------------------------------------------------------------ cover page
const [coverPart, bodyPart] = source.split(/\n---\n/);
const coverLines = coverPart.split('\n').map((l) => l.trim()).filter(Boolean);
const title = coverLines.find((l) => l.startsWith('# ')).slice(2);
const subtitle = coverLines.find((l) => l.startsWith('## ')).slice(3);
const fields = {};
const plain = [];
for (const line of coverLines.filter((l) => !l.startsWith('#'))) {
  const m = line.match(/^(.+?) : (.+)$/);
  if (m) fields[m[1]] = m[2];
  else plain.push(line);
}
const [kind, school, date] = plain;
const [kindLabel, module] = kind.split(' — ');
const [faculty, year] = school.split(' — ');
const authors = fields['Réalisé par'].split(' et ');

const cover = `
<section class="cover">
  <div class="cover-top">${escape(faculty)}<br>${escape(year)}</div>
  <div class="cover-mid">
    <div class="kind">${escape(kindLabel)}</div>
    <div class="module">${escape(module)}</div>
    <div class="rule"></div>
    <h1>${escape(title)}</h1>
    <div class="subtitle">${escape(subtitle)}</div>
    <div class="rule"></div>
  </div>
  <table class="people">
    <tr><td>Réalisé par</td><td>${authors.map(escape).join('<br>')}</td></tr>
    <tr><td>Enseignante</td><td>${escape(fields['Enseignante'])}</td></tr>
    <tr><td>Encadrant</td><td>${escape(fields['Encadrant'])}</td></tr>
  </table>
  <div class="cover-bottom">${escape(date)}<br><span>Dépôt Git : ${escape(fields['Dépôt Git'])}</span></div>
</section>`;

// ------------------------------------------------------------------ body (the Markdown subset used by the report)
const lines = bodyPart.split('\n');
const html = [];
const toc = [];
let paragraph = [];
const flush = () => {
  if (paragraph.length) html.push(`<p>${inline(paragraph.join(' '))}</p>`);
  paragraph = [];
};
const heading = (level, text) => {
  toc.push({ level, text });
  html.push(`<h${level}>${inline(text)}</h${level}>`);
};

for (let i = 0; i < lines.length; i++) {
  const line = lines[i];
  if (!line.trim()) { flush(); continue; }

  if (line.startsWith('### ')) { flush(); heading(3, line.slice(4)); continue; }
  if (line.startsWith('## ')) { flush(); heading(2, line.slice(3)); continue; }

  const image = line.match(/^!\[(.*)\]\((.+)\)$/);
  if (image) {
    flush();
    const svg = readFileSync(join(here, image[2]), 'utf8');
    html.push(`<figure>${svg}</figure>`);
    continue;
  }
  if (/^\*Figure .*\*$/.test(line)) { flush(); html.push(`<p class="caption">${inline(line.slice(1, -1))}</p>`); continue; }

  if (line.startsWith('|')) {
    flush();
    const rows = [];
    while (i < lines.length && lines[i].startsWith('|')) rows.push(lines[i++]);
    i--;
    const cells = (row) => row.slice(1, -1).split('|').map((c) => c.trim());
    const head = cells(rows[0]).map((c) => `<th>${inline(c)}</th>`).join('');
    const body = rows.slice(2).map((r) => `<tr>${cells(r).map((c) => `<td>${inline(c)}</td>`).join('')}</tr>`).join('');
    html.push(`<table><thead><tr>${head}</tr></thead><tbody>${body}</tbody></table>`);
    continue;
  }

  const listStart = line.match(/^(- |\d+\. )/);
  if (listStart) {
    flush();
    const ordered = listStart[1] !== '- ';
    const items = [];
    while (i < lines.length && lines[i].trim()) {
      const start = lines[i].match(/^(- |\d+\. )(.*)$/);
      if (start) items.push(start[2]);
      else items[items.length - 1] += ' ' + lines[i].trim();
      i++;
    }
    i--;
    const tag = ordered ? 'ol' : 'ul';
    html.push(`<${tag}>${items.map((it) => `<li>${inline(it)}</li>`).join('')}</${tag}>`);
    continue;
  }

  paragraph.push(line.trim());
}
flush();

// Keep together on one page (Chrome ignores break-after: avoid too often):
// a heading with the block that follows it, and a sentence ending with ":" with the table or list it introduces.
const blocks = [];
let group = [];
for (let i = 0; i < html.length; i++) {
  const block = html[i];
  group.push(block);
  const next = html[i + 1];
  const isHeading = /^<h[23]>/.test(block);
  const introduces = /^<p>.*:<\/p>$/.test(block) && next !== undefined && /^<(table|ul|ol)/.test(next);
  if ((isHeading || introduces) && next !== undefined) continue;
  blocks.push(group.length > 1 ? `<div class="keep">${group.join('')}</div>` : block);
  group = [];
}

const tocHtml = (pages) => `
<section class="toc">
  <h2 class="toc-title">Table des matières</h2>
  ${toc.map((t, n) => `<div class="toc-line toc-${t.level}"><span>${inline(t.text)}</span><span class="dots"></span><span>${pages?.[n] ?? ''}</span></div>`).join('\n  ')}
</section>`;

// ------------------------------------------------------------------ page layout
const css = `
@page {
  size: A4;
  margin: 19mm 21mm 18mm 21mm;
  @bottom-left { content: "Smart Restaurant · Rapport du mini-projet SOA"; font: 8.5pt Cambria, "Times New Roman", serif; color: #444; }
  @bottom-right { content: counter(page) " / " counter(pages); font: 8.5pt Cambria, "Times New Roman", serif; color: #444; }
}
@page :first { @bottom-left { content: none; } @bottom-right { content: none; } }
html { font-family: Cambria, "Times New Roman", serif; font-size: 11pt; color: #000; }
body { margin: 0; line-height: 1.32; text-align: justify; hyphens: auto; }
p { margin: 0 0 6.5pt; orphans: 3; widows: 3; }
h2 { font-size: 14pt; margin: 16pt 0 7pt; padding-bottom: 2.5pt; border-bottom: 0.75pt solid #000; text-align: left; }
h3 { font-size: 12pt; margin: 11pt 0 5pt; text-align: left; }
.keep { break-inside: avoid; }
.toc { break-after: page; }
.toc-title { margin-top: 0; }
.toc-line { display: flex; align-items: baseline; gap: 4pt; line-height: 1.75; }
.toc-2 { font-weight: bold; margin-top: 5pt; }
.toc-3 { padding-left: 16pt; }
.toc-line .dots { flex: 1; border-bottom: 0.8pt dotted #000; transform: translateY(-3pt); }
ul, ol { margin: 0 0 7pt; padding-left: 17pt; }
li { margin-bottom: 2.5pt; }
code { font-family: Consolas, "Courier New", monospace; font-size: 9.2pt; }
table { width: 100%; border-collapse: collapse; margin: 5pt 0 9pt; font-size: 9.4pt; line-height: 1.28; text-align: left; break-inside: avoid; }
th, td { border: 0.6pt solid #000; padding: 2.6pt 5pt; vertical-align: top; }
th { background: #e6e6e6; }
td code, th code { font-size: 8.6pt; }
figure { margin: 6pt 0 2pt; text-align: center; break-inside: avoid; }
figure svg { width: 94%; height: auto; }
.caption { text-align: center; font-style: italic; font-size: 9.8pt; margin-bottom: 9pt; }

.cover { height: 256mm; display: flex; flex-direction: column; justify-content: space-between; text-align: center; break-after: page; }
.cover-top { font-size: 12.5pt; line-height: 1.5; }
.cover .kind { font-size: 13pt; text-transform: uppercase; letter-spacing: 0.08em; }
.cover .module { font-size: 13pt; margin-top: 4pt; }
.cover .rule { border-top: 0.9pt solid #000; width: 70%; margin: 18pt auto; }
.cover h1 { font-size: 30pt; margin: 0; letter-spacing: 0.01em; }
.cover .subtitle { font-size: 14pt; margin-top: 8pt; font-style: italic; }
.cover .people { width: auto; margin: 0 auto; border: none; font-size: 12pt; line-height: 1.45; break-inside: auto; }
.cover .people td { border: none; padding: 5pt 10pt; text-align: left; }
.cover .people td:first-child { font-weight: bold; text-align: right; }
.cover-bottom { font-size: 12pt; line-height: 1.6; }
.cover-bottom span { font-size: 10.5pt; }
`;

const page = (pages) => `<!DOCTYPE html>
<html lang="fr"><head><meta charset="utf-8"><title>${escape(title)} — Rapport</title><style>${css}</style></head>
<body>${cover}
${tocHtml(pages)}
<main>${blocks.join('\n')}</main>
</body></html>`;

// ------------------------------------------------------------------ print with a headless browser
const work = mkdtempSync(join(tmpdir(), 'rapport-'));
const htmlFile = join(work, 'rapport.html');

const candidates = [
  process.env.BROWSER,
  'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Microsoft/Edge/Application/msedge.exe',
  'C:/Program Files/Google/Chrome/Application/chrome.exe',
  '/usr/bin/google-chrome',
  '/usr/bin/chromium',
  '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome',
].filter(Boolean);
const browser = candidates.find((p) => existsSync(p));
if (!browser) throw new Error('No Edge or Chrome found: set BROWSER to its path.');

function print(pages) {
  writeFileSync(htmlFile, page(pages), 'utf8');
  const run = spawnSync(browser, [
    '--headless=new',
    '--disable-gpu',
    '--no-pdf-header-footer',
    `--user-data-dir=${join(work, 'profile')}`,
    `--print-to-pdf=${output}`,
    pathToFileURL(htmlFile).href,
  ], { encoding: 'utf8', timeout: 120000 });
  if (run.status !== 0 || !existsSync(output)) {
    throw new Error(`printing failed (${run.status}): ${run.stderr}`);
  }
}

// Pass 1 prints without page numbers; pass 2 fills the table of contents with the pages where each heading landed
// (read back with pdftotext from poppler; without it the table of contents simply has no numbers).
print(null);
const text = spawnSync('pdftotext', ['-enc', 'UTF-8', '-layout', output, '-'], { encoding: 'utf8' });
if (text.status === 0) {
  const pdfPages = text.stdout.split('\f').map((p) => p.split('\n').map((l) => l.replace(/ /g, ' ').trim()));
  const plainText = (s) => s.replace(/`/g, '').replace(/\*\*/g, '');
  let from = 2; // after the cover and the table of contents
  const numbers = toc.map((t) => {
    const wanted = plainText(t.text);
    const found = pdfPages.findIndex((lines, n) => n >= from && lines.some((l) => l.startsWith(wanted)));
    if (found >= 0) from = found;
    return found >= 0 ? found + 1 : '';
  });
  print(numbers);
  console.log(`PDF written: ${output} (${pdfPages.filter((p) => p.join('').trim()).length} pages)`);
} else {
  console.log(`PDF written: ${output} (pdftotext not found: table of contents without page numbers)`);
}
console.log(`HTML kept for inspection: ${htmlFile}`);
