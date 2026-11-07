'use strict';
const $ = id => document.getElementById(id);
const post = (url) => fetch(url, { method: 'POST', headers: { 'X-Panel': '1' } });

let actions = [];
let state = {};
let job = null;
let stream = 'build';
let errorsOnly = false;
let filter = '';
let follow = true;
const lines = { build: [], server: [] };
const MAX_LINES = 8000;
let renderedCount = 0;
let queue = [];

const TOOLS = [
  { id: 'rsprox', title: 'RSProx', why: 'Connect a game client.', on: () => state.rsprox, stop: false },
  { id: 'editor', title: 'NPC Editor', why: 'Build NPCs and preview animations.', on: () => state.editor, stop: true },
  { id: 'studio', title: 'Map Studio', why: 'Paint and clear land on the map.', on: () => state.studio, stop: true },
];

const fmt = ms => {
  const s = Math.max(0, Math.round(ms / 1000));
  return s >= 60 ? `${Math.floor(s / 60)}m ${String(s % 60).padStart(2, '0')}s` : `${s}s`;
};
const clock = ms => {
  const s = Math.max(0, Math.floor(ms / 1000));
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
};
const busy = () => job && job.state === 'running';

// ---- side panel -----------------------------------------------------------------------------

function renderActions() {
  const groups = $('groups');
  groups.textContent = '';
  const names = [...new Set(actions.map(a => a.group))].filter(g => g !== 'Server' && g !== 'Fixes');
  for (const name of names) groups.append(group(name, actions.filter(a => a.group === name).map(actionEl)));
  groups.append(group('Tools', TOOLS.map(toolEl)));
  groups.append(group('Fixes', actions.filter(a => a.group === 'Fixes').map(actionEl)));

  const btns = $('serverBtns');
  btns.textContent = '';
  for (const id of ['start', 'restart', 'stop']) {
    const a = actions.find(x => x.id === id);
    const b = document.createElement('button');
    b.className = 'or-btn' + (id === 'stop' ? ' is-danger' : '');
    b.textContent = a.title;
    b.dataset.action = id;
    b.onclick = () => ask(a);
    btns.append(b);
  }
  syncDisabled();
}

function group(title, children) {
  const g = document.createElement('section');
  g.className = 'group';
  const h = document.createElement('span');
  h.className = 'or-eyebrow';
  h.textContent = title;
  g.append(h, ...children);
  return g;
}

function actionEl(a) {
  const b = document.createElement('button');
  b.dataset.action = a.id;
  b.onclick = () => ask(a);
  const est = a.est > 0 ? `~${fmt(a.est)}` : '';
  if (a.primary) {
    b.className = 'hero';
    b.innerHTML = '<b><i></i><small></small></b><span></span>';
    b.querySelector('i').textContent = a.title;
    b.querySelector('i').style.fontStyle = 'normal';
    b.querySelector('small').textContent = est;
    b.querySelector('span').textContent = a.desc;
  } else {
    b.className = 'row';
    b.innerHTML = '<b></b><span class="est"></span><span class="why"></span>';
    b.querySelector('b').textContent = a.title;
    b.querySelector('.est').textContent = est;
    b.querySelector('.why').textContent = a.desc;
  }
  return b;
}

function toolEl(t) {
  const wrap = document.createElement('button');
  wrap.className = 'row is-tool';
  wrap.dataset.tool = t.id;
  wrap.innerHTML = '<i class="or-dot"></i><b></b><span class="est"></span><span class="why"></span>';
  wrap.querySelector('b').textContent = t.title;
  wrap.querySelector('.why').textContent = t.why;
  wrap.onclick = () => openTool(t);
  if (t.stop) {
    const stop = document.createElement('span');
    stop.className = 'tool-stop';
    stop.textContent = 'Stop';
    stop.hidden = true;
    stop.setAttribute('role', 'button');
    stop.onclick = e => {
      e.stopPropagation();
      post(`/api/tool/stop?id=${t.id}`).then(poll);
    };
    wrap.querySelector('.est').replaceWith(stop);
  }
  return wrap;
}

async function openTool(t) {
  const r = await post(`/api/tool/open?id=${t.id}`);
  if (!r.ok) {
    const e = await r.json().catch(() => ({}));
    toast(e.error || `Couldn't open ${t.title}`);
  } else {
    toast(t.on() ? `Opening ${t.title}` : `Starting ${t.title}`);
  }
}

function syncDisabled() {
  document.querySelectorAll('[data-action]').forEach(b => {
    const id = b.dataset.action;
    let off = busy();
    if (id === 'start') off = off || state.game;
    if (id === 'stop' || id === 'restart') off = off || !state.game;
    if (id === 'mapedit') off = off || !state.exportReady;
    b.disabled = !!off;
    if (id === 'mapedit') b.title = state.exportReady ? '' : 'No export yet. In game, press Export in Tile Painter.';
  });
}

// ---- confirm before anything that interrupts someone ------------------------------------------

function ask(a) {
  const notes = [];
  if (a.stopsServer && state.game) {
    notes.push(state.players > 0
      ? `Stops the game server. ${state.players} ${state.players === 1 ? 'client is' : 'clients are'} connected and will be dropped.`
      : 'Stops the game server until it finishes.');
  }
  if (a.stopsTools && state.editor) notes.push('Closes the NPC Editor. Save your work there first.');
  if (a.stopsTools && state.studio) notes.push('Closes Map Studio.');
  if (a.id === 'mapedit') notes.push('Writes your latest Tile Painter export into the map. The squares are backed up first.');
  if (a.id === 'clientcache') notes.push('The client downloads its cache again on the next launch.');
  if (!notes.length) return run(a);
  $('confirmTitle').textContent = a.title;
  const list = $('confirmList');
  list.textContent = '';
  for (const n of notes) {
    const li = document.createElement('li');
    li.textContent = n;
    list.append(li);
  }
  $('confirmYes').textContent = 'Run it';
  $('confirmYes').onclick = () => { $('confirm').close(); run(a); };
  $('confirm').showModal();
}

async function run(a) {
  stream = 'build';
  syncTabs();
  rebuildLog();
  follow = true;
  const r = await post(`/api/run?id=${a.id}`);
  if (!r.ok) {
    const e = await r.json().catch(() => ({}));
    toast(e.error || 'Could not start that.');
  }
}

// ---- job and rail ------------------------------------------------------------------------------

function renderJob() {
  const eyebrow = $('jobEyebrow');
  eyebrow.className = 'or-eyebrow';
  $('cancel').hidden = !busy();
  if (!job) {
    eyebrow.textContent = 'Ready';
    $('jobTitle').textContent = 'Nothing running';
    $('rail').textContent = '';
    $('jobClock').textContent = '';
    $('fail').hidden = true;
    return;
  }
  const labels = { running: 'Running', done: 'Finished', failed: 'Failed', cancelled: 'Cancelled' };
  eyebrow.textContent = labels[job.state];
  eyebrow.classList.add('is-' + job.state);
  $('jobTitle').textContent = job.title;
  $('fail').hidden = job.state !== 'failed';
  if (job.state === 'failed') $('failText').textContent = firstError() || job.error;

  const rail = $('rail');
  if (rail.childElementCount !== job.steps.length || rail.dataset.job !== job.title + job.started) {
    rail.textContent = '';
    rail.dataset.job = job.title + job.started;
    for (const s of job.steps) {
      const n = document.createElement('div');
      n.className = 'node';
      n.innerHTML = '<i></i><span></span><small></small>';
      n.querySelector('span').textContent = s.name;
      n.title = s.name;
      rail.append(n);
    }
  }
  job.steps.forEach((s, i) => {
    const n = rail.children[i];
    n.className = 'node is-' + s.state;
    n.querySelector('small').textContent = s.took ? fmt(s.took) : (s.state === 'pending' && s.typical ? `~${fmt(s.typical)}` : '');
  });
  tick();
  syncDisabled();
}

function tick() {
  renderJobChip();
  if (!job) return;
  const end = job.ended || (Date.now() - clockSkew);
  $('jobClock').textContent = clock(end - job.started);
  const running = job.steps.findIndex(s => s.state === 'running');
  if (running >= 0) {
    const s = job.steps[running];
    const n = $('rail').children[running];
    const el = Date.now() - clockSkew - s.started;
    if (n) {
      n.querySelector('small').textContent = fmt(el);
      n.style.setProperty('--p', (s.typical ? Math.min(96, el / s.typical * 100) : 40) + '%');
    }
  }
}
let clockSkew = 0;

// while in the Files view, a build is still visible up top
function renderJobChip() {
  const chip = $('jobChip');
  const show = job && view === 'files' && (busy() || job.state === 'failed');
  chip.hidden = !show;
  if (!show) return;
  const running = job.steps.find(s => s.state === 'running');
  chip.querySelector('.or-dot').className = 'or-dot ' + (busy() ? 'is-busy' : 'is-bad');
  $('jobChipText').textContent = busy() ? (running ? running.name : job.title) : `${job.title} failed`;
}

let view = 'operate';
function setView(v) {
  view = v;
  document.querySelectorAll('.view').forEach(b => b.classList.toggle('is-on', b.dataset.view === v));
  $('viewOperate').hidden = v !== 'operate';
  $('viewFiles').hidden = v !== 'files';
  renderJobChip();
  if (v === 'operate' && follow) toBottom();
  if (v === 'files') onFilesShown();
  try { localStorage.setItem('or.view', v); } catch (e) { /* no storage */ }
}
document.querySelectorAll('.view').forEach(b => { b.onclick = () => setView(b.dataset.view); });
$('jobChip').onclick = () => setView('operate');

function firstError() {
  const e = lines.build.slice(-3000).find(l => l.l === 'error' && l.t.trim().startsWith('e: '));
  return e ? e.t.trim() : '';
}

// ---- console -------------------------------------------------------------------------------------

function matches(l) {
  if (errorsOnly && l.l !== 'error') return false;
  if (filter && !l.t.toLowerCase().includes(filter)) return false;
  return true;
}

// compiler lines name a file and line: "e: file:///C:/repo/Foo.kt:12:5 message"
const SOURCE_REF = /(?:file:\/\/\/)?([A-Za-z]:[\\/][^\s:]+\.[A-Za-z0-9]+):(\d+)(?::(\d+))?/;

function lineEl(l) {
  const d = document.createElement('div');
  d.className = l.l;
  const m = l.l === 'error' || l.l === 'warn' ? SOURCE_REF.exec(l.t) : null;
  const rel = m ? repoRelative(m[1]) : null;
  if (rel === null) {
    d.textContent = l.t || ' ';
    return d;
  }
  d.append(l.t.slice(0, m.index));
  const a = document.createElement('a');
  a.className = 'src';
  a.href = '#';
  a.textContent = m[0];
  a.title = 'Open in the editor';
  a.onclick = e => {
    e.preventDefault();
    openFile(rel, Number(m[2]), Number(m[3] || 1));
  };
  d.append(a, l.t.slice(m.index + m[0].length));
  return d;
}

function repoRelative(abs) {
  if (!state.repoPath) return null;
  const a = abs.replace(/\\/g, '/'), root = state.repoPath.replace(/\\/g, '/') + '/';
  return a.toLowerCase().startsWith(root.toLowerCase()) ? a.slice(root.length) : null;
}

function rebuildLog() {
  const box = $('log');
  box.textContent = '';
  const shown = lines[stream].filter(matches);
  if (!shown.length) {
    const d = document.createElement('div');
    d.className = 'empty';
    d.textContent = errorsOnly || filter ? 'No lines match.'
      : stream === 'build' ? 'Build output shows up here. Pick an action on the left to start.'
      : 'Server output shows up here once the server is running.';
    box.append(d);
  }
  const frag = document.createDocumentFragment();
  shown.slice(-3000).forEach(l => frag.append(lineEl(l)));
  box.append(frag);
  if (follow) toBottom();
  countErrors();
}

function countErrors() {
  const n = lines[stream].filter(l => l.l === 'error').length;
  const c = $('errCount');
  c.textContent = n;
  c.classList.toggle('has', n > 0);
}

function flush() {
  if (!queue.length) return;
  const box = $('log');
  const batch = queue;
  queue = [];
  let touched = false;
  for (const l of batch) {
    const arr = lines[l.s === 'server' ? 'server' : 'build'];
    arr.push(l);
    if (arr.length > MAX_LINES) arr.splice(0, arr.length - MAX_LINES);
  }
  const visible = batch.filter(l => (l.s === 'server' ? 'server' : 'build') === stream && matches(l));
  if (visible.length) {
    const empty = box.querySelector('.empty');
    if (empty) empty.remove();
    const frag = document.createDocumentFragment();
    visible.forEach(l => frag.append(lineEl(l)));
    box.append(frag);
    while (box.childElementCount > 3500) box.firstChild.remove();
    touched = true;
  }
  if (touched && follow) toBottom();
  countErrors();
}

function syncTabs() {
  document.querySelectorAll('.tab[data-stream]').forEach(t => t.classList.toggle('is-on', t.dataset.stream === stream));
}

document.querySelectorAll('.tab[data-stream]').forEach(t => {
  t.onclick = () => {
    stream = t.dataset.stream;
    follow = true;
    $('jump').hidden = true;
    syncTabs();
    rebuildLog();
  };
});
let autoScroll = false;
function toBottom() {
  const b = $('log');
  autoScroll = true;
  b.scrollTop = b.scrollHeight;
}
$('log').addEventListener('scroll', () => {
  const b = $('log');
  // only the person scrolling can turn following off
  if (autoScroll) { autoScroll = false; return; }
  follow = b.scrollHeight - b.scrollTop - b.clientHeight < 40;
  $('jump').hidden = follow;
});
$('jump').onclick = () => { follow = true; toBottom(); $('jump').hidden = true; };
$('find').oninput = e => { filter = e.target.value.toLowerCase(); rebuildLog(); };
$('errorsOnly').onclick = e => { errorsOnly = !errorsOnly; e.currentTarget.classList.toggle('is-on', errorsOnly); rebuildLog(); };
$('clear').onclick = () => { lines[stream].length = 0; rebuildLog(); };
$('copy').onclick = () => copy(lines[stream].filter(matches).map(l => l.t).join('\n'), 'Copied the log');
$('copyError').onclick = () => copy(lines.build.slice(-3000).filter(l => l.l === 'error').map(l => l.t).join('\n') || (job && job.error) || '', 'Copied the errors');
$('cancel').onclick = () => post('/api/cancel');
$('confirmNo').onclick = () => $('confirm').close();

function copy(text, done) {
  navigator.clipboard.writeText(text).then(() => toast(done), () => toast('Copy failed'));
}

let toastTimer;
function toast(text) {
  const t = $('toast');
  t.textContent = text;
  t.hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.hidden = true; }, 2600);
}

// ---- state ---------------------------------------------------------------------------------------

function renderState() {
  const up = state.game;
  const startingNow = busy() && job.steps.some(s => s.state === 'running' && (s.name === 'Start server' || s.name === 'Stop server'));
  $('orb').className = 'orb ' + (startingNow ? 'is-busy' : up ? 'is-on' : '');
  $('serverState').textContent = startingNow ? (job.steps.some(s => s.state === 'running' && s.name === 'Stop server') ? 'Stopping' : 'Starting') : up ? 'Online' : 'Offline';
  $('serverSub').textContent = up
    ? `Port 43594, ${state.players} ${state.players === 1 ? 'client' : 'clients'} connected`
    : 'Port 43594';

  const where = $('where');
  where.textContent = '';
  const repo = document.createElement('em');
  repo.textContent = state.repo;
  where.append(repo, ` / ${state.branch}`);

  const svc = $('services');
  svc.textContent = '';
  for (const [name, on] of [['Game', up], ['Bridge', state.bridge], ['Client', state.rsprox], ['NPC Editor', state.editor], ['Map Studio', state.studio]]) {
    const s = document.createElement('div');
    s.className = 'svc' + (on ? ' is-on' : '');
    s.title = `${name}: ${on ? 'running' : 'off'}`;
    const d = document.createElement('i');
    d.className = 'or-dot' + (on ? ' is-on' : '');
    const label = document.createElement('span');
    label.textContent = name;
    s.append(d, label);
    svc.append(s);
  }

  const used = state.ramTotal - state.ramFree;
  const fill = $('ramFill');
  fill.style.width = (used / state.ramTotal * 100) + '%';
  fill.classList.toggle('is-tight', state.ramFree < 1.2e9);
  $('ramText').textContent = `${(state.ramFree / 1073741824).toFixed(1)} GB free`;

  for (const t of TOOLS) {
    const el = document.querySelector(`[data-tool="${t.id}"]`);
    if (!el) continue;
    el.querySelector('.or-dot').classList.toggle('is-on', !!t.on());
    const stop = el.querySelector('.tool-stop');
    if (stop) stop.hidden = !t.on();
  }
  syncDisabled();
}

async function poll() {
  try {
    state = await (await fetch('/api/state')).json();
    if (state.job) clockSkew = Date.now() - state.job.now;
    renderState();
  } catch (e) { /* the backend restarting */ }
}

async function loadActions() {
  actions = await (await fetch('/api/actions')).json();
  renderActions();
}

// ---- command palette -------------------------------------------------------------------------------

let palItems = [];
let palIndex = 0;

let palMode = 'actions';
let palSeq = 0;

function openPalette(mode = 'actions') {
  palMode = mode;
  palItems = [];
  palIndex = 0;
  $('paletteInput').value = '';
  $('paletteInput').placeholder = mode === 'files' ? 'Type a file name' : 'Type an action or tool';
  if (!$('palette').open) $('palette').showModal();
  renderPalette();
}

function drawPalette() {
  const list = $('paletteList');
  list.textContent = '';
  palItems.forEach((it, i) => {
    const b = document.createElement('button');
    b.className = 'pal' + (i === palIndex ? ' is-on' : '');
    b.innerHTML = '<span></span><small></small>';
    b.querySelector('span').textContent = it.title;
    b.querySelector('small').textContent = it.hint;
    b.onclick = () => { $('palette').close(); it.go(); };
    list.append(b);
  });
  const on = list.querySelector('.is-on');
  if (on) on.scrollIntoView({ block: 'nearest' });
}

async function renderPalette() {
  const q = $('paletteInput').value.trim().toLowerCase();
  if (palMode === 'files') {
    const seq = ++palSeq;
    const paths = await (await fetch(`/api/fs/find?q=${encodeURIComponent(q)}`)).json();
    if (seq !== palSeq) return;
    palItems = paths.map(p => {
      const cut = p.lastIndexOf('/');
      return { title: p.slice(cut + 1), hint: cut < 0 ? '' : p.slice(Math.max(0, cut - 56), cut), go: () => openFile(p) };
    });
  } else {
    const all = [
      ...actions.map(a => ({ title: a.title, hint: a.group, go: () => { setView('operate'); ask(a); }, off: () => busy() })),
      ...TOOLS.map(t => ({ title: `Open ${t.title}`, hint: 'Tools', go: () => openTool(t), off: () => false })),
    ];
    palItems = all.filter(i => !i.off() && (i.title + ' ' + i.hint).toLowerCase().includes(q));
  }
  palIndex = Math.min(palIndex, Math.max(0, palItems.length - 1));
  drawPalette();
}

$('openCmd').onclick = () => openPalette();
$('paletteInput').oninput = () => { palIndex = 0; renderPalette(); };
$('paletteInput').onkeydown = e => {
  if (e.key === 'ArrowDown') { palIndex = Math.min(palItems.length - 1, palIndex + 1); drawPalette(); e.preventDefault(); }
  if (e.key === 'ArrowUp') { palIndex = Math.max(0, palIndex - 1); drawPalette(); e.preventDefault(); }
  if (e.key === 'Enter' && palItems[palIndex]) { const it = palItems[palIndex]; $('palette').close(); it.go(); }
};
$('palette').addEventListener('click', e => { if (e.target === $('palette')) $('palette').close(); });
document.addEventListener('keydown', e => {
  const k = e.key.toLowerCase();
  if ((e.ctrlKey || e.metaKey) && k === 'k') { e.preventDefault(); openPalette(); }
  if ((e.ctrlKey || e.metaKey) && !e.shiftKey && k === 'p') { e.preventDefault(); setView('files'); openPalette('files'); }
  if ((e.ctrlKey || e.metaKey) && e.shiftKey && k === 'f') { e.preventDefault(); setView('files'); showSearch(); }
});

// ---- live connection --------------------------------------------------------------------------------

function connect() {
  const es = new EventSource('/api/events');
  es.addEventListener('log', e => queue.push(JSON.parse(e.data)));
  es.addEventListener('job', e => {
    const wasBusy = busy();
    job = JSON.parse(e.data);
    if (job) clockSkew = Date.now() - job.now;
    flush();
    renderJob();
    renderJobChip();
    poll();
    if (wasBusy && !busy()) loadActions();
  });
}

setInterval(flush, 120);
setInterval(tick, 500);
setInterval(poll, 3000);
loadActions().then(poll);
connect();
rebuildLog();
