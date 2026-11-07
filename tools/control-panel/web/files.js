'use strict';
/* The Files view: repo tree, tabs, search, and everything around the editor. */
const tabs = [];
let activeTab = null;
const treeOpen = new Set(['']);

const fsGet = async url => {
  const r = await fetch(url);
  const body = await r.json();
  if (!r.ok) throw new Error(body.error || 'Failed');
  return body;
};
const fsPost = async (what, params, body) => {
  const qs = new URLSearchParams(params).toString();
  const r = await fetch(`/api/fs/${what}?${qs}`, { method: 'POST', headers: { 'X-Panel': '1' }, body });
  const j = await r.json().catch(() => ({}));
  if (!r.ok) { const e = new Error(j.error || 'Failed'); e.code = r.status; throw e; }
  return j;
};
const fsErr = e => toast(e.message || 'That failed');

// ---- tree -----------------------------------------------------------------------------------------

const BADGES = { kt: 'KT', kts: 'KT', java: 'JV', toml: 'TM', json: 'JS', js: 'JS', md: 'MD', xml: 'XM', bat: 'BT', ps1: 'PS', py: 'PY', gradle: 'GR', properties: 'PR', png: 'IM', jpg: 'IM', jpeg: 'IM', gif: 'IM', html: 'HT', css: 'CS', sh: 'SH', yml: 'YM', yaml: 'YM', log: 'LG', dat: 'DT', rsanim: 'AN', rscm: 'RS', txt: 'TX' };

function badge(name) {
  const ext = name.includes('.') ? name.slice(name.lastIndexOf('.') + 1).toLowerCase() : '';
  return BADGES[ext] || '';
}

async function renderTree() {
  const root = $('tree');
  const frag = document.createDocumentFragment();
  await addDir('', 0, frag);
  root.textContent = '';
  root.append(frag);
  markActiveInTree();
}

async function addDir(path, depth, into) {
  let items;
  try { items = await fsGet(`/api/fs/list?path=${encodeURIComponent(path)}`); } catch (e) { return; }
  for (const it of items) {
    const row = document.createElement('button');
    row.className = 'node-row' + (it.dim ? ' is-dim' : '');
    row.dataset.path = it.path;
    row.style.paddingLeft = `${10 + depth * 14}px`;
    row.setAttribute('role', 'treeitem');
    row.title = it.path;
    const mark = document.createElement('i');
    mark.className = it.dir ? 'chev' + (treeOpen.has(it.path) ? ' is-open' : '') : 'bdg';
    if (!it.dir) mark.textContent = badge(it.name);
    const label = document.createElement('span');
    label.textContent = it.name;
    row.append(mark, label);
    row.onclick = () => {
      if (it.dir) {
        if (treeOpen.has(it.path)) treeOpen.delete(it.path); else treeOpen.add(it.path);
        saveSession();
        renderTree();
      } else {
        openFile(it.path);
      }
    };
    row.oncontextmenu = e => { e.preventDefault(); showMenu(e.clientX, e.clientY, it); };
    into.append(row);
    if (it.dir && treeOpen.has(it.path)) await addDir(it.path, depth + 1, into);
  }
}

function markActiveInTree() {
  document.querySelectorAll('.node-row').forEach(r => r.classList.toggle('is-on', !!activeTab && r.dataset.path === activeTab.path));
}

/** Opens the folders down to a file and scrolls it into view. */
async function revealInTree(path) {
  const parts = path.split('/');
  for (let i = 1; i < parts.length; i++) treeOpen.add(parts.slice(0, i).join('/'));
  await renderTree();
  const row = [...document.querySelectorAll('.node-row')].find(r => r.dataset.path === path);
  if (row) row.scrollIntoView({ block: 'center' });
}

// ---- right-click menu -------------------------------------------------------------------------------

function showMenu(x, y, it) {
  const m = $('menu');
  m.textContent = '';
  const parent = it.dir ? it.path : it.path.slice(0, Math.max(0, it.path.lastIndexOf('/')));
  const entries = [
    ...(it.dir ? [] : [['Open', () => openFile(it.path)]]),
    ['New file here', () => createAt(parent, false)],
    ['New folder here', () => createAt(parent, true)],
    null,
    ['Open outside the panel', () => fsPost('open', { path: it.path }).catch(fsErr)],
    ['Show in File Explorer', () => fsPost('reveal', { path: it.path }).catch(fsErr)],
    ['Copy path', () => copy(`${state.repoPath}\\${it.path.replace(/\//g, '\\')}`, 'Copied the path')],
    null,
    ['Rename', () => renamePath(it)],
    ['Move to Recycle Bin', () => deletePath(it), 'is-bad'],
  ];
  for (const e of entries) {
    if (!e) { m.append(document.createElement('hr')); continue; }
    const b = document.createElement('button');
    b.textContent = e[0];
    if (e[2]) b.className = e[2];
    b.onclick = () => { hideMenu(); e[1](); };
    m.append(b);
  }
  m.hidden = false;
  m.style.left = `${Math.min(x, innerWidth - 220)}px`;
  m.style.top = `${Math.min(y, innerHeight - m.offsetHeight - 8)}px`;
}
const hideMenu = () => { $('menu').hidden = true; };
document.addEventListener('click', hideMenu);

/** A small question box; resolves to the text, or null when cancelled. */
function askText(label, value = '') {
  return new Promise(res => {
    const box = $('askBox'), input = $('askInput');
    $('askLabel').textContent = label;
    input.value = value;
    const done = v => { box.onclose = null; if (box.open) box.close(); res(v); };
    $('askYes').onclick = () => done(input.value.trim());
    $('askNo').onclick = () => done(null);
    input.onkeydown = e => { if (e.key === 'Enter') { e.preventDefault(); done(input.value.trim()); } };
    box.onclose = () => done(null);
    box.showModal();
    input.select();
  });
}

async function createAt(parent, dir) {
  const name = await askText(dir ? 'New folder name' : 'New file name');
  if (!name) return;
  const path = parent ? `${parent}/${name}` : name;
  try {
    await fsPost('create', { path, dir: dir ? 1 : 0 });
    if (parent) treeOpen.add(parent);
    await renderTree();
    if (!dir) openFile(path);
  } catch (e) { fsErr(e); }
}

async function renamePath(it) {
  const cut = it.path.lastIndexOf('/');
  const name = await askText('Rename to', it.name);
  if (!name || name === it.name) return;
  const to = cut < 0 ? name : `${it.path.slice(0, cut)}/${name}`;
  try {
    await fsPost('rename', { path: it.path, to });
    for (const t of tabs) {
      if (t.path === it.path || t.path.startsWith(it.path + '/')) {
        t.path = to + t.path.slice(it.path.length);
      }
    }
    drawTabs();
    await renderTree();
  } catch (e) { fsErr(e); }
}

function deletePath(it) {
  $('confirmTitle').textContent = `Move ${it.name} to the Recycle Bin?`;
  const list = $('confirmList');
  list.textContent = '';
  const li = document.createElement('li');
  li.textContent = it.dir ? 'The whole folder goes with it. You can restore it from the Recycle Bin.' : 'You can restore it from the Recycle Bin.';
  list.append(li);
  $('confirmYes').textContent = 'Move it';
  $('confirmYes').onclick = async () => {
    $('confirm').close();
    try {
      await fsPost('delete', { path: it.path });
      for (const t of [...tabs]) if (t.path === it.path || t.path.startsWith(it.path + '/')) { t.discard = true; closeTab(t); }
      await renderTree();
      toast(`${it.name} is in the Recycle Bin`);
    } catch (e) { fsErr(e); }
  };
  $('confirm').showModal();
}

// ---- tabs --------------------------------------------------------------------------------------------

let restoring = false;

async function openFile(path, line, col) {
  if (!restoring) setView('files');
  let t = tabs.find(x => x.path === path);
  if (!t) {
    let f;
    try {
      f = await fsGet(`/api/fs/read?path=${encodeURIComponent(path)}`);
    } catch (e) { toast(`Couldn't open ${path}: ${e.message}`); return; }
    if (tabs.find(x => x.path === path)) return openFile(path, line, col);
    t = { path, kind: f.kind, mtime: f.mtime, size: f.size };
    t.pane = document.createElement('div');
    t.pane.className = 'ed-pane';
    t.pane.hidden = true;
    $('edHost').append(t.pane);
    if (f.kind === 'text') {
      t.ed = new Editor(t.pane, {
        path,
        text: f.text,
        readOnly: !f.writable,
        onChange: () => { drawTabs(); drawStatus(); saveDraft(t); },
        onCursor: () => { if (t === activeTab) drawStatus(); },
      });
      const draft = loadDraft(path);
      if (draft && draft.mtime === f.mtime && draft.text !== t.ed.text) {
        t.ed.ta.value = draft.text;
        t.ed.changed();
        toast(`Restored your unsaved changes to ${baseName(path)}`);
      }
    } else {
      fillOther(t, f);
    }
    tabs.push(t);
  }
  activate(t);
  if (line && t.ed) requestAnimationFrame(() => t.ed.goTo(line, col || 1));
  saveSession();
}

const baseName = p => p.slice(p.lastIndexOf('/') + 1);

function fillOther(t, f) {
  const size = f.size > 1048576 ? `${(f.size / 1048576).toFixed(1)} MB` : `${Math.ceil(f.size / 1024)} KB`;
  const box = document.createElement('div');
  box.className = 'ed-other';
  if (f.kind === 'image') {
    const img = document.createElement('img');
    img.src = `/api/fs/raw?path=${encodeURIComponent(t.path)}&t=${f.mtime}`;
    img.alt = baseName(t.path);
    const cap = document.createElement('div');
    img.onload = () => { cap.textContent = `${img.naturalWidth} x ${img.naturalHeight}, ${size}`; };
    box.append(img, cap);
  } else {
    const h = document.createElement('b');
    h.textContent = f.kind === 'large' ? 'This file is too big for the editor' : "This isn't a text file";
    const p = document.createElement('div');
    p.textContent = f.kind === 'large' ? `${size}. The editor handles up to 8 MB.` : `${size} of binary data, like a cache or model file.`;
    const b = document.createElement('button');
    b.className = 'or-btn';
    b.textContent = 'Open outside the panel';
    b.onclick = () => fsPost('open', { path: t.path }).catch(fsErr);
    box.append(h, p, b);
  }
  t.pane.append(box);
}

function activate(t) {
  activeTab = t;
  for (const x of tabs) x.pane.hidden = x !== t;
  $('edEmpty').hidden = !!t;
  $('edBanner').hidden = !(t && t.conflict);
  drawTabs();
  drawStatus();
  markActiveInTree();
  if (t && t.ed) t.ed.focus();
}

function drawTabs() {
  const bar = $('edTabs');
  bar.textContent = '';
  for (const t of tabs) {
    const dirty = t.ed && t.ed.dirty;
    const el = document.createElement('div');
    el.className = 'ed-tab' + (t === activeTab ? ' is-on' : '') + (dirty ? ' is-dirty' : '');
    el.setAttribute('role', 'tab');
    el.title = t.path;
    el.tabIndex = 0;
    const name = document.createElement('span');
    name.textContent = baseName(t.path);
    const x = document.createElement('button');
    x.className = 'ed-tab-x';
    x.title = 'Close (Alt W)';
    x.setAttribute('aria-label', `Close ${baseName(t.path)}`);
    x.onclick = e => { e.stopPropagation(); closeTab(t); };
    el.append(name, x);
    el.onclick = () => activate(t);
    el.onauxclick = e => { if (e.button === 1) closeTab(t); };
    el.oncontextmenu = e => { e.preventDefault(); showMenu(e.clientX, e.clientY, { path: t.path, name: baseName(t.path), dir: false }); };
    bar.append(el);
  }
}

function drawStatus() {
  const s = $('edStatus');
  s.textContent = '';
  const t = activeTab;
  if (!t) return;
  const add = (text, cls) => {
    const el = document.createElement('span');
    el.textContent = text;
    if (cls) el.className = cls;
    s.append(el);
  };
  add(t.path, 'ed-path');
  if (t.ed) {
    const c = t.ed.cursor();
    add(`Ln ${c.line}, Col ${c.col}${c.selected ? ` (${c.selected} selected)` : ''}`);
    add(`${t.ed.starts.length} lines`);
    add(t.ed.crlf ? 'CRLF' : 'LF');
    add(t.ed.noHighlight ? 'Plain (large file)' : LANG_NAMES[t.ed.lang]);
    if (t.ed.ta.readOnly) add('Read only', 'ed-warn');
    if (t.ed.dirty) add('Unsaved', 'ed-unsaved');
  }
}

function closeTab(t) {
  if (t.ed && t.ed.dirty && !t.discard) {
    $('confirmTitle').textContent = `${baseName(t.path)} has unsaved changes`;
    const list = $('confirmList');
    list.textContent = '';
    const li = document.createElement('li');
    li.textContent = 'Closing now throws those changes away.';
    list.append(li);
    $('confirmYes').textContent = 'Close without saving';
    $('confirmYes').onclick = () => { $('confirm').close(); t.discard = true; closeTab(t); };
    $('confirm').showModal();
    return;
  }
  clearDraft(t.path);
  const i = tabs.indexOf(t);
  tabs.splice(i, 1);
  t.pane.remove();
  if (activeTab === t) activate(tabs[Math.min(i, tabs.length - 1)] || null);
  else drawTabs();
  saveSession();
}

async function saveActive(force) {
  const t = activeTab;
  if (!t || !t.ed || t.ed.ta.readOnly) return;
  const text = t.ed.text;
  try {
    const params = { path: t.path };
    if (!force) params.mtime = t.mtime;
    const r = await fsPost('write', params, t.ed.diskText());
    t.mtime = r.mtime;
    t.conflict = false;
    $('edBanner').hidden = true;
    if (t.ed.text === text) { t.ed.markSaved(); clearDraft(t.path); }
    drawTabs();
    drawStatus();
    toast(`Saved ${baseName(t.path)}`);
  } catch (e) {
    if (e.code === 409) {
      t.conflict = true;
      if (t === activeTab) $('edBanner').hidden = false;
    } else fsErr(e);
  }
}

// someone else changing an open file: follow it if there's nothing to lose, otherwise ask
async function watchActive() {
  const t = activeTab;
  if (!t || !t.ed || view !== 'files' || t.conflict) return;
  try {
    const s = await fsGet(`/api/fs/stat?path=${encodeURIComponent(t.path)}`);
    if (s.mtime === t.mtime) return;
    if (t.ed.dirty) {
      t.conflict = true;
      if (t === activeTab) $('edBanner').hidden = false;
    } else {
      await reloadTab(t);
    }
  } catch (e) { /* it was deleted or renamed outside */ }
}

async function reloadTab(t) {
  const f = await fsGet(`/api/fs/read?path=${encodeURIComponent(t.path)}`);
  if (f.kind !== 'text') return;
  const scroll = t.ed.ta.scrollTop;
  t.ed.setText(f.text);
  t.ed.ta.scrollTop = scroll;
  t.mtime = f.mtime;
  t.conflict = false;
  clearDraft(t.path);
  if (t === activeTab) $('edBanner').hidden = true;
  drawTabs();
  drawStatus();
}

$('bannerReload').onclick = () => { if (activeTab) reloadTab(activeTab).catch(fsErr); };
$('bannerKeep').onclick = () => saveActive(true);
setInterval(watchActive, 4000);

// ---- remembering tabs and unsaved work -----------------------------------------------------------------

const store = {
  get(k) { try { return JSON.parse(localStorage.getItem(k)); } catch (e) { return null; } },
  set(k, v) { try { localStorage.setItem(k, JSON.stringify(v)); return true; } catch (e) { return false; } },
  del(k) { try { localStorage.removeItem(k); } catch (e) { /* no storage */ } },
};
function saveSession() {
  store.set('or.tabs', tabs.map(t => t.path));
  store.set('or.tree', [...treeOpen]);
}
let draftTimer;
function saveDraft(t) {
  clearTimeout(draftTimer);
  draftTimer = setTimeout(() => {
    if (t.ed.dirty && t.ed.text.length < 2_000_000) store.set('or.draft:' + t.path, { mtime: t.mtime, text: t.ed.text });
    else store.del('or.draft:' + t.path);
  }, 500);
}
const loadDraft = p => store.get('or.draft:' + p);
const clearDraft = p => { clearTimeout(draftTimer); store.del('or.draft:' + p); };

window.addEventListener('beforeunload', e => {
  if (tabs.some(t => t.ed && t.ed.dirty)) e.preventDefault();
});

// ---- search across files ---------------------------------------------------------------------------------

function showPane(which) {
  document.querySelectorAll('[data-pane]').forEach(b => b.classList.toggle('is-on', b.dataset.pane === which));
  $('tree').hidden = which !== 'tree';
  $('search').hidden = which !== 'search';
  $('treeActions').hidden = which !== 'tree';
}
document.querySelectorAll('[data-pane]').forEach(b => { b.onclick = () => showPane(b.dataset.pane); });

function showSearch() {
  showPane('search');
  const sel = activeTab && activeTab.ed ? activeTab.ed.ta.value.slice(activeTab.ed.ta.selectionStart, activeTab.ed.ta.selectionEnd) : '';
  if (sel && !sel.includes('\n')) $('grepInput').value = sel;
  $('grepInput').focus();
  $('grepInput').select();
}

let grepSeq = 0;
async function runGrep() {
  const q = $('grepInput').value;
  const seq = ++grepSeq;
  const list = $('grepList');
  if (!q) { list.textContent = ''; $('grepCount').textContent = ''; return; }
  $('grepCount').textContent = 'Searching...';
  let r;
  try {
    r = await fsGet(`/api/fs/grep?q=${encodeURIComponent(q)}&regex=${$('grepRegex').checked ? 1 : 0}&case=${$('grepCase').checked ? 1 : 0}`);
  } catch (e) {
    if (seq === grepSeq) $('grepCount').textContent = e.message;
    return;
  }
  if (seq !== grepSeq) return;
  $('grepCount').textContent = r.hits.length ? `${r.hits.length}${r.truncated ? '+' : ''} matches` : 'No matches';
  list.textContent = '';
  let last = null;
  for (const h of r.hits) {
    if (h.path !== last) {
      last = h.path;
      const head = document.createElement('div');
      head.className = 'grep-file';
      head.textContent = h.path;
      head.title = h.path;
      list.append(head);
    }
    const b = document.createElement('button');
    b.className = 'grep-hit';
    const n = document.createElement('i');
    n.textContent = h.line;
    const t = document.createElement('span');
    t.textContent = h.text;
    b.append(n, t);
    b.onclick = () => openFile(h.path, h.line);
    list.append(b);
  }
}
$('grepInput').addEventListener('keydown', e => { if (e.key === 'Enter') runGrep(); });
$('grepCase').onchange = runGrep;
$('grepRegex').onchange = runGrep;

// ---- buttons and keys -------------------------------------------------------------------------------------

$('newFile').onclick = () => createAt(activeTab ? activeTab.path.slice(0, Math.max(0, activeTab.path.lastIndexOf('/'))) : '', false);
$('newDir').onclick = () => createAt('', true);
$('refreshTree').onclick = () => renderTree();

document.addEventListener('keydown', e => {
  const k = e.key.toLowerCase();
  if ((e.ctrlKey || e.metaKey) && k === 's') {
    e.preventDefault();
    if (view === 'files') saveActive(false);
  }
  if (e.altKey && k === 'w' && view === 'files' && activeTab) {
    e.preventDefault();
    closeTab(activeTab);
  }
});

let filesReady = false;
function onFilesShown() {
  if (!filesReady) {
    filesReady = true;
    renderTree();
  }
  if (activeTab && activeTab.ed) activeTab.ed.focus();
}

(async function restore() {
  // show the right view straight away; the tabs fill in behind it
  const open = store.get('or.tree');
  if (Array.isArray(open)) open.forEach(p => treeOpen.add(p));
  let start = 'operate';
  try { start = localStorage.getItem('or.view') === 'files' ? 'files' : 'operate'; } catch (e) { /* no storage */ }
  setView(start);
  const saved = store.get('or.tabs');
  if (Array.isArray(saved)) {
    restoring = true;
    for (const p of saved.slice(0, 20)) await openFile(p);
    restoring = false;
  }
})();
