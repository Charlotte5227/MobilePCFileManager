const $ = (id) => document.getElementById(id);
const config = JSON.parse(localStorage.getItem('mpfm-config') || '{}');
let currentPath = null;
let entries = [];
const selected = new Set();
let toastTimer;

function showSettings(show = true) { $('settings').classList.toggle('hidden', !show); }
function notify(message) {
  const el = $('toast'); el.textContent = message; el.classList.add('show');
  clearTimeout(toastTimer); toastTimer = setTimeout(() => el.classList.remove('show'), 2600);
}
function trimUrl(value) { return (value || '').trim().replace(/\/$/, ''); }
function readConfig() {
  return { local: trimUrl($('localUrl').value), tail: trimUrl($('tailUrl').value), token: $('token').value.trim(), mode: $('connectionMode').value };
}
function fillConfig() {
  $('localUrl').value = config.local || '';
  $('tailUrl').value = config.tail || '';
  $('token').value = config.token || '';
  $('connectionMode').value = config.mode || 'auto';
}
fillConfig(); showSettings(!config.local && !config.tail);

function urls() {
  const c = readConfig();
  if (c.mode === 'local') return [c.local].filter(Boolean);
  if (c.mode === 'tail') return [c.tail].filter(Boolean);
  return [c.local, c.tail].filter(Boolean);
}
async function api(path, options = {}) {
  const c = readConfig();
  let lastError;
  for (const base of urls()) {
    try {
      const controller = new AbortController();
      const timer = setTimeout(() => controller.abort(), 3500);
      const response = await fetch(`${base}${path}`, { ...options, signal: controller.signal, headers: { Authorization: `Bearer ${c.token}`, ...(options.headers || {}) } });
      clearTimeout(timer);
      if (response.status === 401) throw new Error('アクセストークンを確認してください');
      if (response.status === 403) throw new Error('接続が許可されていません。PCのファイアウォール設定を確認してください');
      if (!response.ok) {
        const data = await response.json().catch(() => ({}));
        throw new Error(data.error || data.detail || `HTTP ${response.status}`);
      }
      $('connectionDot').classList.add('online'); $('connectionStatus').textContent = base === c.local ? 'Wi-Fiで接続中' : 'Tailscaleで接続中';
      return response;
    } catch (err) {
      lastError = err;
      if (err.message?.includes('アクセストークン') || err.message?.includes('許可されていません')) break;
    }
  }
  $('connectionDot').classList.remove('online'); $('connectionStatus').textContent = 'PCに接続できません';
  throw lastError || new Error('接続先を入力してください');
}
async function load(path = currentPath) {
  try {
    const q = path ? `?path=${encodeURIComponent(path)}` : '';
    const response = await api(`/api/list${q}`);
    const data = await response.json(); currentPath = data.path; entries = data.items || [];
    selected.clear(); render(); renderBreadcrumbs();
  } catch (err) { $('items').innerHTML = `<div class="empty">${escapeHtml(err.message)}</div>`; }
}
function render() {
  const container = $('items'); container.replaceChildren();
  if (!entries.length) { container.innerHTML = '<div class="empty">このフォルダーは空です</div>'; updateSelection(); return; }
  const template = $('itemTemplate');
  for (const item of entries) {
    const node = template.content.firstElementChild.cloneNode(true);
    const folder = item.kind === 'Folder' || item.kind === 'Fixed' || item.kind === 'Removable' || item.kind === 'Network';
    node.querySelector('.item-icon').textContent = folder ? '📁' : iconFor(item.name);
    if (!folder) node.querySelector('.item-icon').classList.add('file');
    node.querySelector('.item-name').textContent = item.name;
    node.querySelector('.item-meta').textContent = folder ? (item.detail || 'フォルダー') : `${formatSize(item.length)} · ${item.detail || extension(item.name)}`;
    const checkbox = node.querySelector('.select'); checkbox.checked = selected.has(item.path);
    checkbox.addEventListener('change', () => { checkbox.checked ? selected.add(item.path) : selected.delete(item.path); updateSelection(); });
    node.querySelector('.item-main').addEventListener('click', () => folder ? load(item.path) : openOnPhone(item));
    node.querySelector('.more').addEventListener('click', () => itemMenu(item, folder));
    container.append(node);
  }
  updateSelection();
}
function renderBreadcrumbs() {
  const el = $('breadcrumbs'); el.replaceChildren();
  const add = (name, path) => { const b = document.createElement('button'); b.className = 'crumb'; b.textContent = name; b.addEventListener('click', () => load(path)); el.append(b); };
  add('PC', null);
  if (!currentPath) return;
  const drive = currentPath.slice(0, 3); add(drive, drive);
  const rest = currentPath.slice(3).split(/[\\/]/).filter(Boolean);
  let cursor = drive;
  for (let i = 0; i < rest.length; i++) { cursor += rest[i] + '\\'; add(rest[i], cursor); }
}
function updateSelection() {
  $('selectionBar').classList.toggle('hidden', selected.size === 0);
  $('selectionCount').textContent = `${selected.size}件選択中`;
  $('moveHere').disabled = selected.size === 0 || !currentPath;
}
async function openOnPhone(item) {
  const blocked = new Set(['.exe','.msi','.msp','.appx','.msix','.bat','.cmd','.com','.scr','.ps1','.psm1','.psd1','.ps1xml','.vbs','.vbe','.hta','.reg','.lnk','.url','.jar','.sh','.dll','.sys','.iso','.rom','.nes','.gba','.gbc','.nds','.xci','.nsp','.pak','.unity3d']);
  if (blocked.has(extension(item.name).toLowerCase())) { notify('この形式はスマホでは開けません。︙から「PCで開く」を選んでください'); return; }
  try {
    const response = await api(`/api/file?path=${encodeURIComponent(item.path)}`);
    const blob = await response.blob(); const url = URL.createObjectURL(blob);
    const link = document.createElement('a'); link.href = url;
    const ext = extension(item.name).toLowerCase();
    if (ext === '.apk' || response.headers.get('Content-Disposition')?.includes('attachment')) { link.download = item.name; link.click(); notify('ダウンロードしました。通知から開いてください'); }
    else { link.target = '_blank'; link.rel = 'noopener'; link.click(); }
    setTimeout(() => URL.revokeObjectURL(url), 60_000);
  } catch (err) { notify(err.message); }
}
async function itemMenu(item, folder) {
  const action = prompt(`${item.name}\n操作: pc (PCで開く) / rename (名前変更) / move (移動)\nキャンセルで閉じる`);
  if (!action) return;
  if (action.toLowerCase() === 'pc') {
    if (!confirm(`PCで開きますか？\n${item.name}\n\n実行ファイルはPC上で起動します。`)) return;
    try { await api('/api/open-on-pc', json({ path: item.path })); notify('PCで開きました'); } catch (err) { notify(err.message); }
  } else if (action.toLowerCase() === 'rename') {
    const newName = prompt('新しい名前', item.name); if (!newName || newName === item.name) return;
    try { await api('/api/rename', json({ path: item.path, newName })); notify('名前を変更しました'); await load(); } catch (err) { notify(err.message); }
  } else if (action.toLowerCase() === 'move') {
    const destinationFolder = prompt('移動先フォルダーのパスを入力してください'); if (!destinationFolder) return;
    try { await api('/api/move', json({ path: item.path, destinationFolder })); notify('移動しました'); await load(); } catch (err) { notify(err.message); }
  }
}
function json(value) { return { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(value) }; }
function formatSize(value) {
  if (value == null) return '';
  const units = ['B','KB','MB','GB','TB']; let size = value, i = 0;
  while (size >= 1024 && i < units.length - 1) { size /= 1024; i++; }
  return `${size.toFixed(i ? 1 : 0)} ${units[i]}`;
}
function extension(name) { const i = name.lastIndexOf('.'); return i < 0 ? '' : name.slice(i); }
function iconFor(name) { const ext = extension(name).toLowerCase(); return ({'.pdf':'📕','.txt':'📝','.jpg':'🖼️','.jpeg':'🖼️','.png':'🖼️','.mp3':'🎵','.mp4':'🎬','.apk':'📦','.zip':'🗜️'})[ext] || '📄'; }
function escapeHtml(value) { return String(value).replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c])); }

$('settingsButton').addEventListener('click', () => showSettings($('settings').classList.contains('hidden')));
$('saveSettings').addEventListener('click', () => {
  const c = readConfig();
  if ((!c.local && !c.tail) || !c.token) { notify('アドレスとトークンを入力してください'); return; }
  localStorage.setItem('mpfm-config', JSON.stringify(c)); Object.assign(config, c); showSettings(false); load(null);
});
$('refreshButton').addEventListener('click', () => load());
$('newFolder').addEventListener('click', async () => {
  if (!currentPath) { notify('先にドライブを選んでください'); return; }
  const name = prompt('新しいフォルダー名'); if (!name) return;
  try { await api('/api/mkdir', json({ parent: currentPath, name })); notify('フォルダーを作成しました'); await load(); } catch (err) { notify(err.message); }
});
$('moveHere').addEventListener('click', async () => {
  const paths = [...selected];
  if (!confirm(`${paths.length}件を現在のフォルダーへ移動しますか？\n${currentPath}`)) return;
  for (const path of paths) {
    try { await api('/api/move', json({ path, destinationFolder: currentPath })); }
    catch (err) { notify(`${path.split(/[\\/]/).pop()}: ${err.message}`); }
  }
  await load();
});
$('clearSelection').addEventListener('click', () => { selected.clear(); render(); });
$('shutdownPc').addEventListener('click', async () => {
  if (!confirm('このPCをシャットダウンします。未保存の作業を保存してから続けてください。')) return;
  if (prompt('確認のため SHUTDOWN と入力してください') !== 'SHUTDOWN') { notify('キャンセルしました'); return; }
  try { await api('/api/power/shutdown', { method: 'POST' }); notify('PCをシャットダウンします'); }
  catch (err) { notify(err.message); }
});
if (config.local || config.tail) load(null);
