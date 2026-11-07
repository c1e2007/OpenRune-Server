'use strict';
/*
 * The panel's code editor. A real <textarea> does the typing, selection and undo, with its text made
 * transparent; a layer underneath draws only the lines on screen, highlighted. That keeps native
 * editing feel and stays fast on big files. Lines never wrap, and the font is monospace, so a position
 * on screen is just line * LINE_H and column * char width.
 */
const LINE_H = 20;
const HIGHLIGHT_LIMIT = 1_500_000;
const MAX_MATCHES = 20000;

const words = s => new Set(s.split(/\s+/));
const C_LIKE = { line: ['//'], block: ['/*', '*/'], str: '"\'', num: true, calls: true, types: true };
const LANGS = {
  kotlin: { ...C_LIKE, triple: '"""', meta: '@', kw: words('package import class interface object fun val var if else when for while do return break continue try catch finally throw this super null true false is as in by companion data sealed enum private public protected internal override open abstract final const lateinit suspend inline reified typealias constructor init get set where crossinline noinline operator infix tailrec external annotation value') },
  java: { ...C_LIKE, meta: '@', kw: words('package import class interface enum extends implements new if else switch case default for while do return break continue try catch finally throw throws this super null true false instanceof private public protected static final abstract synchronized volatile transient native void int long short byte char boolean float double var record sealed permits yield assert') },
  js: { ...C_LIKE, str: '"\'`', kw: words('const let var function return if else for while do switch case default break continue class extends new this super null undefined true false typeof instanceof in of try catch finally throw async await import export from yield delete void static get set') },
  css: { line: [], block: ['/*', '*/'], str: '"\'', num: true, kw: words('important') },
  json: { line: [], str: '"', num: true, keys: true, kw: words('true false null') },
  toml: { line: ['#'], str: '"\'', triple: '"""', num: true, section: true, assign: true, kw: words('true false') },
  props: { line: ['#', '!'], section: true, assign: true, plainValue: true },
  yaml: { line: ['#'], str: '"\'', num: true, assign: true, colon: true, kw: words('true false null yes no') },
  python: { line: ['#'], str: '"\'', triple: '"""', num: true, calls: true, types: true, meta: '@', kw: words('def class if elif else for while return import from as try except finally raise with lambda None True False and or not in is pass break continue global nonlocal yield async await') },
  shell: { line: ['#'], str: '"\'', num: true, vars: true, kw: words('if then else elif fi for while do done case esac function return in export local echo cd set exit') },
  bat: { line: ['rem ', 'REM ', '::'], str: '"', vars: true, kw: words('if else for in do goto call set setlocal endlocal echo exit start pause not exist defined errorlevel cd pushd popd') },
  ps1: { line: ['#'], block: ['<#', '#>'], str: '"\'', num: true, vars: true, kw: words('if else elseif foreach for while do switch function param return try catch finally throw break continue') },
  xml: { xml: true },
  md: { md: true },
  log: { log: true },
  plain: {},
};
const LANG_BY_EXT = {
  kt: 'kotlin', kts: 'kotlin', java: 'java', js: 'js', mjs: 'js', ts: 'js', css: 'css', json: 'json', toml: 'toml',
  properties: 'props', ini: 'props', cfg: 'props', conf: 'props', rscm: 'props', yml: 'yaml', yaml: 'yaml', py: 'python', sh: 'shell', bash: 'shell',
  bat: 'bat', cmd: 'bat', ps1: 'ps1', xml: 'xml', html: 'xml', htm: 'xml', svg: 'xml', md: 'md', log: 'log', gradle: 'java',
};
const LANG_NAMES = { kotlin: 'Kotlin', java: 'Java', js: 'JavaScript', css: 'CSS', json: 'JSON', toml: 'TOML', props: 'Properties', yaml: 'YAML', python: 'Python', shell: 'Shell', bat: 'Batch', ps1: 'PowerShell', xml: 'XML', md: 'Markdown', log: 'Log', plain: 'Plain text' };

function langFor(path) {
  const name = path.slice(path.lastIndexOf('/') + 1).toLowerCase();
  const ext = name.includes('.') ? name.slice(name.lastIndexOf('.') + 1) : '';
  return LANG_BY_EXT[ext] || 'plain';
}

const esc = s => s.replace(/[&<>]/g, c => (c === '&' ? '&amp;' : c === '<' ? '&lt;' : '&gt;'));
const span = (cls, s) => `<span class="t-${cls}">${esc(s)}</span>`;

/** One line to HTML. [state] carries an open block comment ('c') or triple string ('s') between lines. */
function highlight(line, lang, state) {
  const L = LANGS[lang] || LANGS.plain;
  if (L.xml) return highlightXml(line, state);
  if (L.md) return { html: highlightMd(line), state: null };
  if (L.log) return { html: span(/error|exception|failed/i.test(line) ? 'err' : /warn/i.test(line) ? 'num' : 'text', line), state: null };

  let i = 0, html = '';
  const n = line.length;
  if (state === 'c') {
    const e = line.indexOf(L.block[1]);
    if (e < 0) return { html: span('note', line), state };
    i = e + L.block[1].length;
    html += span('note', line.slice(0, i));
    state = null;
  } else if (state === 's') {
    const e = line.indexOf(L.triple);
    if (e < 0) return { html: span('str', line), state };
    i = e + L.triple.length;
    html += span('str', line.slice(0, i));
    state = null;
  }
  if (L.section && /^\s*\[/.test(line) && i === 0) return { html: span('type', line), state: null };

  let assignDone = false;
  if (L.assign && i === 0) {
    const m = (L.colon ? /^(\s*-?\s*[\w.\-"']+)(\s*:)/ : /^(\s*[\w.\-"]+)(\s*=)/).exec(line);
    const isNote = L.line.some(t => line.trimStart().startsWith(t));
    if (m && !isNote) {
      html += span('fn', m[1]) + esc(m[2]);
      i = m[0].length;
      assignDone = true;
      if (L.plainValue) return { html: html + span('str', line.slice(i)), state: null };
    }
  }
  if (L.plainValue && !assignDone && !L.line.some(t => line.trimStart().startsWith(t)) && i === 0) return { html: span('text', line), state: null };

  while (i < n) {
    const rest = line.slice(i);
    if (L.line && L.line.some(t => rest.startsWith(t))) { html += span('note', rest); return { html, state }; }
    if (L.block && rest.startsWith(L.block[0])) {
      const e = line.indexOf(L.block[1], i + L.block[0].length);
      if (e < 0) { html += span('note', rest); return { html, state: 'c' }; }
      html += span('note', line.slice(i, e + L.block[1].length));
      i = e + L.block[1].length;
      continue;
    }
    if (L.triple && rest.startsWith(L.triple)) {
      const e = line.indexOf(L.triple, i + L.triple.length);
      if (e < 0) { html += span('str', rest); return { html, state: 's' }; }
      html += span('str', line.slice(i, e + L.triple.length));
      i = e + L.triple.length;
      continue;
    }
    const c = line[i];
    if (L.str && L.str.includes(c)) {
      let e = i + 1;
      while (e < n && line[e] !== c) e += line[e] === '\\' ? 2 : 1;
      const text = line.slice(i, Math.min(n, e + 1));
      const isKey = L.keys && /^\s*:/.test(line.slice(e + 1));
      html += span(isKey ? 'fn' : 'str', text);
      i = Math.min(n, e + 1);
      continue;
    }
    if (L.meta && c === L.meta) {
      const m = /^@[\w.]+/.exec(rest);
      if (m) { html += span('meta', m[0]); i += m[0].length; continue; }
    }
    if (L.vars && (c === '$' || c === '%')) {
      const m = /^(\$\{?[\w:]+\}?|%~?\w+%?)/.exec(rest);
      if (m) { html += span('meta', m[0]); i += m[0].length; continue; }
    }
    if (L.num && /[0-9]/.test(c) && !/[\w]/.test(line[i - 1] || '')) {
      const m = /^(0x[\da-fA-F_]+|[\d_]+(\.[\d_]+)?([eE][+-]?\d+)?)[fFLdD]?/.exec(rest);
      html += span('num', m[0]);
      i += m[0].length;
      continue;
    }
    if (/[A-Za-z_]/.test(c)) {
      const w = /^[\w]+/.exec(rest)[0];
      const after = line[i + w.length];
      if (L.kw && L.kw.has(w)) html += span('kw', w);
      else if (L.types && /^[A-Z]/.test(w)) html += span('type', w);
      else if (L.calls && after === '(') html += span('fn', w);
      else html += esc(w);
      i += w.length;
      continue;
    }
    html += esc(c);
    i++;
  }
  return { html, state };
}

function highlightXml(line, state) {
  let html = '', i = 0;
  if (state === 'c') {
    const e = line.indexOf('-->');
    if (e < 0) return { html: span('note', line), state };
    html += span('note', line.slice(0, e + 3));
    i = e + 3;
    state = null;
  }
  const re = /<!--|<\/?[\w:.-]+|\/?>|[\w:.-]+(?==)|"[^"]*"|'[^']*'/g;
  re.lastIndex = i;
  for (let m; (m = re.exec(line)); ) {
    html += esc(line.slice(i, m.index));
    if (m[0] === '<!--') {
      const e = line.indexOf('-->', m.index);
      if (e < 0) return { html: html + span('note', line.slice(m.index)), state: 'c' };
      html += span('note', line.slice(m.index, e + 3));
      re.lastIndex = e + 3;
      i = e + 3;
      continue;
    }
    const cls = m[0][0] === '<' || m[0].endsWith('>') ? 'kw' : m[0][0] === '"' || m[0][0] === "'" ? 'str' : 'fn';
    html += span(cls, m[0]);
    i = m.index + m[0].length;
  }
  return { html: html + esc(line.slice(i)), state };
}

function highlightMd(line) {
  if (/^#{1,6}\s/.test(line)) return span('kw', line);
  if (/^\s*```/.test(line)) return span('note', line);
  if (/^\s*([-*+]|\d+\.)\s/.test(line)) {
    const m = /^\s*([-*+]|\d+\.)\s/.exec(line);
    return span('num', m[0]) + mdInline(line.slice(m[0].length));
  }
  return mdInline(line);
}
function mdInline(s) {
  return s.split(/(`[^`]+`|\*\*[^*]+\*\*)/).map(p => (p.startsWith('`') ? span('str', p) : p.startsWith('**') ? span('fn', p) : esc(p))).join('');
}

class Editor {
  constructor(host, opts) {
    this.opts = opts;
    this.lang = langFor(opts.path);
    this.root = document.createElement('div');
    this.root.className = 'ed';
    this.root.innerHTML = `
      <div class="ed-find" hidden>
        <div class="ed-find-row">
          <input class="ed-q" placeholder="Find" spellcheck="false">
          <button class="ed-toggle" data-opt="case" title="Match case">Aa</button>
          <button class="ed-toggle" data-opt="regex" title="Regex">.*</button>
          <span class="ed-count"></span>
          <button class="icon-btn ed-prev" title="Previous (Shift Enter)">&#8593;</button>
          <button class="icon-btn ed-next" title="Next (Enter)">&#8595;</button>
          <button class="icon-btn ed-close" title="Close (Esc)">&#10005;</button>
        </div>
        <div class="ed-find-row ed-rep">
          <input class="ed-r" placeholder="Replace" spellcheck="false">
          <button class="or-btn is-ghost ed-one">Replace</button>
          <button class="or-btn is-ghost ed-all">All</button>
        </div>
      </div>
      <div class="ed-gutter"><div class="ed-nums"></div></div>
      <div class="ed-body">
        <div class="ed-active"></div>
        <div class="ed-layer"></div>
        <div class="ed-marks"></div>
        <textarea class="ed-input" wrap="off" spellcheck="false" autocapitalize="off" autocomplete="off"></textarea>
      </div>`;
    host.append(this.root);
    const q = s => this.root.querySelector(s);
    this.ta = q('.ed-input');
    this.layer = q('.ed-layer');
    this.marks = q('.ed-marks');
    this.nums = q('.ed-nums');
    this.gutter = q('.ed-gutter');
    this.active = q('.ed-active');
    this.body = q('.ed-body');
    this.find = { box: q('.ed-find'), q: q('.ed-q'), r: q('.ed-r'), count: q('.ed-count'), case: false, regex: false, hits: [], at: -1 };

    this.crlf = opts.text.includes('\r\n');
    this.ta.value = opts.text.replace(/\r\n/g, '\n');
    this.ta.readOnly = !!opts.readOnly;
    this.saved = this.ta.value;
    this.noHighlight = this.ta.value.length > HIGHLIGHT_LIMIT;
    this.reindex();
    this.bind(q);
    this.charW = this.measure();
    new ResizeObserver(() => this.draw()).observe(this.body);
    this.draw();
  }

  measure() {
    const s = document.createElement('span');
    s.className = 'ed-probe';
    s.textContent = 'M'.repeat(100);
    this.body.append(s);
    const w = s.getBoundingClientRect().width / 100;
    s.remove();
    return w || 7.8;
  }

  // ---- text ---------------------------------------------------------------------------------

  get text() { return this.ta.value; }
  get dirty() { return this.ta.value !== this.saved; }
  /** What goes to disk: with the line endings the file came with. */
  diskText() { return this.crlf ? this.ta.value.replace(/\n/g, '\r\n') : this.ta.value; }
  markSaved() { this.saved = this.ta.value; }

  /** Replaces the whole text, as when reloading from disk. */
  setText(text) {
    this.crlf = text.includes('\r\n');
    this.ta.value = text.replace(/\r\n/g, '\n');
    this.saved = this.ta.value;
    this.changed();
  }

  reindex() {
    const t = this.ta.value;
    const starts = [0];
    for (let i = t.indexOf('\n'); i >= 0; i = t.indexOf('\n', i + 1)) starts.push(i + 1);
    this.starts = starts;
    this.states = this.noHighlight ? null : [null];
  }

  lineAt(offset) {
    let lo = 0, hi = this.starts.length - 1;
    while (lo < hi) {
      const mid = (lo + hi + 1) >> 1;
      if (this.starts[mid] <= offset) lo = mid; else hi = mid - 1;
    }
    return lo;
  }
  lineText(n) {
    const end = n + 1 < this.starts.length ? this.starts[n + 1] - 1 : this.ta.value.length;
    return this.ta.value.slice(this.starts[n], end);
  }
  lineState(n) {
    for (let i = this.states.length - 1; i < n; i++) this.states[i + 1] = highlight(this.lineText(i), this.lang, this.states[i]).state;
    return this.states[n];
  }

  changed() {
    this.reindex();
    if (!this.find.box.hidden) this.runFind(false);
    this.draw();
    this.opts.onChange();
  }

  // ---- drawing ----------------------------------------------------------------------------------

  draw() {
    if (this.pending) return;
    this.pending = requestAnimationFrame(() => { this.pending = 0; this.paint(); });
  }

  paint() {
    const top = this.ta.scrollTop, left = this.ta.scrollLeft;
    const h = this.body.clientHeight;
    const first = Math.max(0, Math.floor(top / LINE_H) - 4);
    const last = Math.min(this.starts.length - 1, Math.ceil((top + h) / LINE_H) + 4);
    let html = '', nums = '';
    const caret = this.lineAt(this.ta.selectionStart);
    let st = this.noHighlight || this.lang === 'plain' ? null : this.lineState(first);
    for (let i = first; i <= last; i++) {
      const line = this.lineText(i);
      if (this.noHighlight || this.lang === 'plain') {
        html += `<div>${esc(line) || ' '}</div>`;
      } else {
        const r = highlight(line.length > 4000 ? line.slice(0, 4000) : line, this.lang, st);
        st = r.state;
        html += `<div>${r.html || ' '}</div>`;
      }
      nums += `<div${i === caret ? ' class="on"' : ''}>${i + 1}</div>`;
    }
    const y = first * LINE_H - top;
    this.layer.innerHTML = html;
    this.layer.style.transform = `translate(${-left}px, ${y}px)`;
    this.nums.innerHTML = nums;
    this.nums.style.transform = `translateY(${y}px)`;
    this.gutter.style.width = `${String(this.starts.length).length * this.charW + 26}px`;
    this.active.style.transform = `translateY(${caret * LINE_H - top}px)`;
    this.paintMarks(first, last, top, left);
  }

  visualCol(line, col) {
    let v = 0;
    for (let i = 0; i < col; i++) v += line[i] === '\t' ? 4 - (v % 4) : 1;
    return v;
  }

  paintMarks(first, last, top, left) {
    const f = this.find;
    if (this.find.box.hidden || !f.hits.length) { this.marks.textContent = ''; return; }
    let html = '';
    const startOffset = this.starts[first];
    const endOffset = last + 1 < this.starts.length ? this.starts[last + 1] : this.ta.value.length;
    let lo = 0, hi = f.hits.length;
    while (lo < hi) { const m = (lo + hi) >> 1; if (f.hits[m][1] < startOffset) lo = m + 1; else hi = m; }
    for (let k = lo; k < f.hits.length && f.hits[k][0] < endOffset; k++) {
      const [a, b] = f.hits[k];
      const n = this.lineAt(a), line = this.lineText(n);
      const x = this.visualCol(line, a - this.starts[n]) * this.charW + 12 - left;
      const w = Math.max(2, (this.visualCol(line, Math.min(line.length, b - this.starts[n])) - this.visualCol(line, a - this.starts[n])) * this.charW);
      html += `<i class="${k === f.at ? 'on' : ''}" style="transform:translate(${x}px,${n * LINE_H - top}px);width:${w}px"></i>`;
    }
    this.marks.innerHTML = html;
  }

  // ---- moving ------------------------------------------------------------------------------------

  goTo(line, col = 1) {
    const n = Math.max(0, Math.min(this.starts.length - 1, line - 1));
    const at = this.starts[n] + Math.max(0, col - 1);
    this.ta.focus();
    this.ta.setSelectionRange(at, at);
    this.center(n);
    this.opts.onCursor();
    this.draw();
  }

  center(n) {
    this.ta.scrollTop = Math.max(0, n * LINE_H - this.body.clientHeight / 2 + LINE_H);
  }

  select(a, b) {
    this.ta.setSelectionRange(a, b);
    const n = this.lineAt(a);
    const top = n * LINE_H, st = this.ta.scrollTop, h = this.body.clientHeight;
    if (top < st + LINE_H || top > st + h - 3 * LINE_H) this.center(n);
    const line = this.lineText(n);
    const x = this.visualCol(line, a - this.starts[n]) * this.charW, sl = this.ta.scrollLeft, w = this.body.clientWidth;
    if (x < sl || x > sl + w - 60) this.ta.scrollLeft = Math.max(0, x - w / 2);
    this.draw();
  }

  cursor() {
    const at = this.ta.selectionStart, n = this.lineAt(at);
    return { line: n + 1, col: at - this.starts[n] + 1, selected: this.ta.selectionEnd - at };
  }

  focus() { this.ta.focus(); this.draw(); }

  // ---- typing help -------------------------------------------------------------------------------

  /** Goes through the browser so Ctrl+Z still works. */
  insert(text) {
    if (this.ta.readOnly) return;
    // it types into whatever has focus, which may be the find bar
    const back = document.activeElement !== this.ta ? document.activeElement : null;
    this.ta.focus();
    document.execCommand('insertText', false, text);
    if (back) back.focus();
  }

  selectedLines() {
    const a = this.ta.selectionStart;
    let b = this.ta.selectionEnd;
    if (b > a && this.ta.value[b - 1] === '\n') b--;
    const first = this.lineAt(a), last = this.lineAt(b);
    return { first, last, from: this.starts[first], to: last + 1 < this.starts.length ? this.starts[last + 1] - 1 : this.ta.value.length };
  }

  rewriteLines(fn) {
    const { from, to } = this.selectedLines();
    const old = this.ta.value.slice(from, to);
    const next = old.split('\n').map(fn).join('\n');
    this.ta.setSelectionRange(from, to);
    this.insert(next);
    this.ta.setSelectionRange(from, from + next.length);
  }

  indentUnit() {
    return /^\t/m.test(this.ta.value.slice(0, 20000)) ? '\t' : '    ';
  }

  keydown(e) {
    const mod = e.ctrlKey || e.metaKey;
    const key = e.key.toLowerCase();
    if (e.key === 'Tab') {
      e.preventDefault();
      const unit = this.indentUnit();
      const multi = this.ta.value.slice(this.ta.selectionStart, this.ta.selectionEnd).includes('\n');
      if (e.shiftKey) this.rewriteLines(l => (l.startsWith(unit) ? l.slice(unit.length) : l.replace(/^ {1,4}/, '')));
      else if (multi) this.rewriteLines(l => (l ? unit + l : l));
      else this.insert(unit);
    } else if (e.key === 'Enter' && !mod) {
      e.preventDefault();
      const n = this.lineAt(this.ta.selectionStart);
      const before = this.lineText(n).slice(0, this.ta.selectionStart - this.starts[n]);
      let indent = /^[ \t]*/.exec(before)[0];
      if (/[{([]\s*$/.test(before)) indent += this.indentUnit();
      this.insert('\n' + indent);
    } else if (e.key === 'Home' && !mod) {
      const n = this.lineAt(this.ta.selectionStart);
      const lead = /^[ \t]*/.exec(this.lineText(n))[0].length;
      const col = this.ta.selectionStart - this.starts[n];
      const to = this.starts[n] + (col === lead ? 0 : lead);
      e.preventDefault();
      if (e.shiftKey) this.ta.setSelectionRange(to, this.ta.selectionEnd);
      else this.ta.setSelectionRange(to, to);
    } else if (mod && key === '/') {
      e.preventDefault();
      this.toggleComment();
    } else if (mod && key === 'd') {
      e.preventDefault();
      const { to } = this.selectedLines();
      const { from } = this.selectedLines();
      const copy = this.ta.value.slice(from, to);
      this.ta.setSelectionRange(to, to);
      this.insert('\n' + copy);
    } else if (mod && key === 'f') {
      e.preventDefault();
      this.openFind();
    } else if (mod && key === 'h') {
      e.preventDefault();
      this.openFind();
      this.find.r.focus();
    } else if (mod && key === 'g') {
      e.preventDefault();
      askText('Go to line', String(this.cursor().line)).then(v => { if (v && /^\d+/.test(v)) this.goTo(parseInt(v, 10)); else this.focus(); });
    } else if (e.key === 'Escape' && !this.find.box.hidden) {
      this.closeFind();
    } else if (e.key === 'F3') {
      e.preventDefault();
      this.step(e.shiftKey ? -1 : 1);
    }
  }

  toggleComment() {
    const L = LANGS[this.lang];
    const tok = L.line && L.line[0];
    if (!tok) return;
    const { from, to } = this.selectedLines();
    const all = this.ta.value.slice(from, to).split('\n').filter(l => l.trim());
    const on = all.length && all.every(l => l.trimStart().startsWith(tok));
    this.rewriteLines(l => {
      if (!l.trim()) return l;
      if (on) return l.replace(tok + ' ', '') === l ? l.replace(tok, '') : l.replace(tok + ' ', '');
      const lead = /^[ \t]*/.exec(l)[0];
      return lead + tok + ' ' + l.slice(lead.length);
    });
  }

  // ---- find and replace ------------------------------------------------------------------------------

  openFind() {
    const f = this.find;
    f.box.hidden = false;
    const sel = this.ta.value.slice(this.ta.selectionStart, this.ta.selectionEnd);
    if (sel && !sel.includes('\n')) f.q.value = sel;
    f.q.focus();
    f.q.select();
    this.runFind(true);
  }

  closeFind() {
    this.find.box.hidden = true;
    this.draw();
    this.ta.focus();
  }

  pattern() {
    const f = this.find;
    if (!f.q.value) return null;
    try {
      return new RegExp(f.regex ? f.q.value : f.q.value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), f.case ? 'g' : 'gi');
    } catch (bad) {
      return undefined;
    }
  }

  runFind(moveToNearest) {
    const f = this.find;
    const re = this.pattern();
    f.hits = [];
    f.at = -1;
    if (re === undefined) { f.count.textContent = 'Bad pattern'; this.draw(); return; }
    if (re) {
      const t = this.ta.value;
      for (let m; f.hits.length < MAX_MATCHES && (m = re.exec(t)); ) {
        if (!m[0].length) { re.lastIndex++; continue; }
        f.hits.push([m.index, m.index + m[0].length]);
      }
      if (f.hits.length) {
        const from = this.ta.selectionStart;
        const near = f.hits.findIndex(h => h[0] >= from);
        f.at = near < 0 ? 0 : near;
        if (moveToNearest) this.reveal();
      }
    }
    this.showCount();
    this.draw();
  }

  showCount() {
    const f = this.find;
    f.count.textContent = !f.q.value ? '' : f.hits.length ? `${f.at + 1} of ${f.hits.length}${f.hits.length >= MAX_MATCHES ? '+' : ''}` : 'No results';
  }

  reveal() {
    const h = this.find.hits[this.find.at];
    if (h) this.select(h[0], h[1]);
  }

  step(dir) {
    const f = this.find;
    if (!f.hits.length) return;
    f.at = (f.at + dir + f.hits.length) % f.hits.length;
    this.reveal();
    this.showCount();
  }

  replaced(m) {
    const f = this.find;
    if (!f.regex) return f.r.value;
    return m.replace(this.pattern(), f.r.value);
  }

  replaceOne() {
    const f = this.find;
    const h = f.hits[f.at];
    if (!h || this.ta.readOnly) return;
    const text = this.replaced(this.ta.value.slice(h[0], h[1]));
    this.ta.setSelectionRange(h[0], h[1]);
    this.insert(text);
    // carry on from just after the replacement
    this.ta.setSelectionRange(h[0] + text.length, h[0] + text.length);
    this.runFind(true);
  }

  replaceAll() {
    const re = this.pattern();
    const f = this.find;
    if (!re || !f.hits.length || this.ta.readOnly) return;
    const count = f.hits.length;
    const next = f.regex ? this.ta.value.replace(re, f.r.value) : this.ta.value.replace(re, () => f.r.value);
    const scroll = this.ta.scrollTop;
    this.ta.setSelectionRange(0, this.ta.value.length);
    this.insert(next);
    this.ta.scrollTop = scroll;
    toast(`Replaced ${count}`);
  }

  // ---- wiring --------------------------------------------------------------------------------------

  bind(q) {
    const ta = this.ta, f = this.find;
    ta.addEventListener('scroll', () => this.draw());
    ta.addEventListener('input', () => this.changed());
    ta.addEventListener('keydown', e => this.keydown(e));
    for (const ev of ['keyup', 'click', 'select', 'focus']) {
      ta.addEventListener(ev, () => { this.draw(); this.opts.onCursor(); });
    }
    this.gutter.addEventListener('wheel', e => { ta.scrollTop += e.deltaY; e.preventDefault(); }, { passive: false });
    f.q.addEventListener('input', () => this.runFind(true));
    f.q.addEventListener('keydown', e => {
      if (e.key === 'Enter') { e.preventDefault(); this.step(e.shiftKey ? -1 : 1); }
      if (e.key === 'Escape') this.closeFind();
    });
    f.r.addEventListener('keydown', e => {
      if (e.key === 'Enter') { e.preventDefault(); this.replaceOne(); }
      if (e.key === 'Escape') this.closeFind();
    });
    q('.ed-prev').onclick = () => this.step(-1);
    q('.ed-next').onclick = () => this.step(1);
    q('.ed-close').onclick = () => this.closeFind();
    q('.ed-one').onclick = () => this.replaceOne();
    q('.ed-all').onclick = () => this.replaceAll();
    this.root.querySelectorAll('.ed-toggle').forEach(b => {
      b.onclick = () => {
        f[b.dataset.opt] = !f[b.dataset.opt];
        b.classList.toggle('is-on', f[b.dataset.opt]);
        this.runFind(true);
      };
    });
  }

  destroy() { this.root.remove(); }
}
