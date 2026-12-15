/* KontoRadar Web – Oberfläche */
{
'use strict';
const KEY = 'kontoradar-v2';
const $ = s => document.querySelector(s);
const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const today = () => KR.todayIso();

// ---------- Daten ----------
function emptyState() {
  return { contracts: [], emails: [], settings: Object.assign({}, KR.DEFAULT_SETTINGS), dismissedHints: [] };
}
function load() {
  try {
    const raw = localStorage.getItem(KEY);
    return raw ? KR.fromJson(JSON.parse(raw)) : emptyState();
  } catch (e) {
    try { localStorage.setItem(KEY + '-defekt-' + Date.now(), localStorage.getItem(KEY)); } catch (_) {}
    return emptyState();
  }
}
let S = load();
let storageOk = true;
function save() {
  try { localStorage.setItem(KEY, JSON.stringify(KR.toJson(S))); storageOk = true; }
  catch (e) { storageOk = false; toast('Speichern nicht möglich. Bitte eine Sicherung anlegen.'); }
}
try { navigator.storage?.persist?.(); } catch (_) {}

// Zustand der Oberfläche (wird nicht gespeichert)
const U = { tab: 'radar', sub: 'list', filter: 'RUNNING', cat: 'ALL', q: '', composer: null, pendingSend: null, folder: 'SENT', restore: null, candidates: null, txCount: 0 };
let lastDeleted = null;

const byId = id => S.contracts.find(c => c.id === id);
const dl = c => KR.deadline(c, today());

// ---------- Kleinteile ----------
let toastTimer;
function toast(text, undo) {
  $('#toastText').textContent = text;
  const b = $('#toastBtn');
  b.hidden = !undo;
  b.onclick = () => { undo?.(); $('#toast').style.display = 'none'; };
  $('#toast').style.display = 'flex';
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { $('#toast').style.display = 'none'; }, undo ? 6000 : 3500);
}

function openSheet(title, html, onMount) {
  $('#sheetContent').innerHTML = `<div class="sheet-head"><h2>${esc(title)}</h2><button class="btn ghost" data-act="closeSheet">Schließen</button></div><div class="sheet-body">${html}</div>`;
  const d = $('#sheet');
  if (!d.open) d.showModal();
  onMount?.();
}
function closeSheet() { const d = $('#sheet'); if (d.open) d.close(); }
$('#sheet').addEventListener('click', e => { if (e.target.id === 'sheet') closeSheet(); });

/** Datei speichern: Teilen-Menü (iPhone: „In Dateien sichern“), sonst Download. */
async function saveFile(name, mime, text) {
  const blob = new Blob([text], { type: mime });
  try {
    const dlCap = await window.claude?.use?.('downloads');
    if (dlCap) { await dlCap.save({ filename: name, data: text }); return true; }
  } catch (e) { if (e?.code === 'declined') return false; }
  try {
    const file = new File([blob], name, { type: mime });
    if (navigator.canShare?.({ files: [file] })) { await navigator.share({ files: [file] }); return true; }
  } catch (e) { if (e?.name === 'AbortError') return false; }
  try {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob); a.download = name;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 4000);
    return true;
  } catch (e) { toast('Datei konnte nicht gespeichert werden.'); return false; }
}

function pickFile(accept, cb) {
  const i = document.createElement('input');
  i.type = 'file'; i.accept = accept;
  i.onchange = () => i.files[0] && cb(i.files[0]);
  i.click();
}

const isStandalone = () => window.matchMedia?.('(display-mode: standalone)').matches || navigator.standalone === true;
const lvBg = lv => lv === 'crit' ? 'bg-crit' : lv === 'warn' ? 'bg-warn' : 'bg-ok';
const cycleShort = c => KR.CYCLES[c.cycle].short;
const hours = annual => { const r = S.settings.hourlyRateEuro || 0; return r > 1 ? `${(annual / r).toLocaleString('de-DE', { maximumFractionDigits: 1, minimumFractionDigits: 1 })} Arbeitsstunden` : '–'; };

function calendarHash() {
  return S.contracts.filter(c => c.status === 'ACTIVE').map(c => { const d = dl(c); return d && !d.anytime ? c.id + d.lastNoticeDate : ''; }).filter(Boolean).sort().join('|');
}

// ---------- Ansichten ----------
function viewRadar() {
  if (!S.contracts.length) {
    return `<section class="card soft stack">
      <h2>Willkommen beim KontoRadar</h2>
      <p>Finde alle Abos und Verträge, verpasse keine Kündigungsfrist mehr und sieh, was dich das im Jahr kostet. Alles bleibt auf deinem Gerät.</p>
      <button class="btn full" data-act="openImport">Kontoauszug oder Vertrag einlesen</button>
      <button class="btn out full" data-act="newContract">Vertrag von Hand eintragen</button>
      <button class="btn ghost full" data-act="loadSamples">Erst mal mit Beispielen ausprobieren</button>
      <button class="btn ghost full" data-act="loadBackup">Sicherung laden (auch von der Android-App)</button>
    </section>${installHint()}`;
  }
  const running = S.contracts.filter(KR.isRunning);
  const m = running.reduce((a, c) => a + KR.monthly(c), 0);
  const hints = visibleHints();
  const potential = hints.filter(h => h.category !== 'Daten ergänzen').reduce((a, h) => a + h.monthlyAmount, 0);
  const saved = S.contracts.filter(c => c.status === 'CONFIRMED').reduce((a, c) => a + KR.annual(c), 0);
  const upcoming = S.contracts.filter(c => c.status === 'ACTIVE').map(c => [c, dl(c)]).filter(([, d]) => d && !d.anytime)
    .sort((a, b) => a[1].daysLeft - b[1].daysLeft).slice(0, 4);
  const alerts = KR.alerts(S.contracts, today(), S.settings.reminderLeadDays);
  const missing = S.contracts.filter(c => c.status === 'ACTIVE' && !KR.hasTermData(c)).length;
  const own = S.contracts.filter(c => c.sourceTag !== 'Beispiel').length;
  const lb = S.settings.lastBackupDate;
  const backupOverdue = own >= 3 && (!lb || KR.daysBetween(lb, today()) > 30);
  const calOutdated = upcoming.length && S.settings.calendarHash !== calendarHash();

  return `
  ${!S.contracts.length ? installHint() : ''}
  <section class="card soft">
    <div class="mute small" style="font-weight:700">Laufende Fixkosten</div>
    <div class="big">${KR.eur(m)}<span class="small mute" style="font-weight:600"> / Monat</span></div>
    <div class="small" style="margin-top:4px">${KR.eur(m * 12)} im Jahr · das sind ${hours(m * 12)}</div>
    <div class="bar" style="margin-top:12px;background:#0000"></div>
    <div class="row between small" style="font-weight:700"><span>Prüfpotenzial</span><span class="lv-crit">bis ${KR.eur(potential * 12)} / Jahr</span></div>
    ${saved > 0 ? `<div class="row between small" style="font-weight:700;margin-top:4px"><span>Schon gespart</span><span class="lv-ok">${KR.eur(saved)} / Jahr</span></div>` : ''}
  </section>
  <div class="btns" style="margin:0 0 4px">
    <button class="btn out" data-act="openImport">Scan / Import</button>
    <button class="btn out" data-act="newContract">+ Vertrag</button>
  </div>
  ${calOutdated && S.settings.remindersEnabled ? (S.settings.calendarHash ? `<section class="card warn"><div class="row"><div class="grow"><h3>Erinnerungen aktualisieren</h3><p class="small" style="margin:4px 0 0">Deine Fristen haben sich geändert. Trag sie neu in den iPhone-Kalender ein, damit du rechtzeitig erinnert wirst.</p></div></div><button class="btn full" style="margin-top:10px" data-act="exportCalendar">In Kalender übernehmen</button></section>` : `<section class="card warn"><h3>Erinnerungen einrichten</h3><p class="small" style="margin:6px 0 0">So erinnert dich dein iPhone rechtzeitig an jede Kündigungsfrist:</p><ol class="small" style="margin:6px 0 0;padding-left:18px"><li>Tippe unten auf „In Kalender übernehmen“.</li><li>Bestätige im Dialog von Safari mit „Hinzufügen“ bzw. öffne die Datei mit der Kalender-App.</li><li>Jede Frist bekommt drei Erinnerungen: zum gewählten Vorlauf, 3 Tage vorher und am Vortag um 9 Uhr.</li></ol><button class="btn full" style="margin-top:10px" data-act="exportCalendar">In Kalender übernehmen</button></section>`) : ''}
  ${upcoming.length ? `<div class="sec">Nächste Fristen</div><section class="card" style="padding:6px 16px">${upcoming.map(([c, d]) => {
    const lv = KR.deadlineLevel(c, d), w = Math.max(4, 100 - Math.min(d.daysLeft, 90) / 90 * 100);
    return `<div class="list-item" style="display:block" data-act="detail" data-id="${esc(c.id)}">
      <div class="row between"><strong>${esc(c.name)}</strong><strong class="lv-${lv}">${d.daysLeft <= 1 ? esc(KR.deadlineText(c, d)) : d.daysLeft + ' Tage'}</strong></div>
      <div class="bar"><i class="${lvBg(lv)}" style="width:${w}%"></i></div>
      <div class="small mute">Bis ${KR.fmtDate(d.lastNoticeDate)} kündigen · sonst ${KR.monthsText(d.renewalMonths)} länger</div></div>`;
  }).join('')}</section>` : ''}
  <div class="sec">Radar-Hinweise (${alerts.length})</div>
  ${alerts.length ? alerts.map(alertCard).join('') : `<section class="card"><strong class="lv-ok">Alles im grünen Bereich.</strong><p class="small mute" style="margin:4px 0 0">Keine Frist in den nächsten ${S.settings.reminderLeadDays} Tagen, keine Preissprünge.</p></section>`}
  ${missing ? `<section class="card" data-act="tab" data-id="contracts" style="cursor:pointer"><strong>Laufzeit fehlt bei ${missing} ${missing === 1 ? 'Vertrag' : 'Verträgen'}</strong><p class="small mute" style="margin:4px 0 0">Ergänze Vertragsbeginn und Kündigungsfrist, damit der Radar rechtzeitig warnt.</p></section>` : ''}
  ${backupOverdue ? `<section class="card" data-act="tab" data-id="settings" style="cursor:pointer"><strong>${lb ? 'Letzte Sicherung ist über 30 Tage alt' : 'Noch keine Sicherung'}</strong><p class="small mute" style="margin:4px 0 0">Tippe hier, um deine Verträge als Datei zu sichern.</p></section>` : ''}
  ${S.contracts.length ? installHint() : ''}`;
}

function alertCard(a) {
  const c = a.contract, cls = a.severity === 'CRITICAL' ? 'crit' : a.severity === 'WARNING' ? 'warn' : '';
  return `<section class="card ${cls}">
    <div class="row between"><h3 class="grow">${esc(c.name)}</h3><button class="pill" style="border:0" data-act="detail" data-id="${esc(c.id)}">${KR.eur(c.amount)}/${cycleShort(c)}</button></div>
    <p style="margin:6px 0 4px;font-weight:700">${esc(a.title)}</p>
    ${a.reasons.map(r => `<p class="small" style="margin:4px 0">• ${esc(r)}</p>`).join('')}
    <div class="btns">${a.awaiting
      ? `<button class="btn" data-act="confirmed" data-id="${esc(c.id)}">Bestätigt</button><button class="btn out" data-act="cancelContract" data-id="${esc(c.id)}">Nachhaken</button>`
      : `<button class="btn" data-act="cancelContract" data-id="${esc(c.id)}">Kündigen</button><button class="btn out" data-act="keep" data-id="${esc(c.id)}">Behalten</button>`}</div>
  </section>`;
}

function installHint() {
  if (isStandalone()) return '';
  const ios = /iPhone|iPad|iPod/.test(navigator.userAgent);
  return `<section class="card"><strong>Als App installieren</strong><p class="small mute" style="margin:4px 0 0">${ios
    ? 'In Safari unten auf das Teilen-Symbol tippen und „Zum Home-Bildschirm“ wählen. Dann startet KontoRadar wie eine App und deine Daten bleiben sicher gespeichert.'
    : 'Im Browser-Menü „Zum Startbildschirm hinzufügen“ oder „App installieren“ wählen.'}</p></section>`;
}

function visibleHints() { return KR.hints(S.contracts).filter(h => !S.dismissedHints.includes(h.id)); }

function viewContracts() {
  const hints = visibleHints();
  const seg = `<div class="seg"><button data-act="sub" data-id="list" aria-pressed="${U.sub === 'list'}">Verträge (${S.contracts.filter(KR.isRunning).length})</button><button data-act="sub" data-id="hints" aria-pressed="${U.sub === 'hints'}">Spar-Hinweise (${hints.length})</button><button data-act="sub" data-id="month" aria-pressed="${U.sub === 'month'}">Monate</button></div>`;
  if (U.sub === 'month') return seg + monthView();
  if (U.sub === 'hints') {
    const pot = hints.filter(h => h.category !== 'Daten ergänzen').reduce((a, h) => a + h.monthlyAmount, 0);
    return seg + (hints.length ? `<p style="font-weight:700;margin:0 2px 10px">Bis zu ${KR.eur(pot * 12)} im Jahr – das sind ${hours(pot * 12)}.</p>` + hints.map(h => `
      <section class="card"><div class="small lv-ok" style="font-weight:700">${esc(h.category)}</div>
        <div class="row between" style="margin-top:2px"><h3 class="grow">${esc(h.title)}</h3>${h.monthlyAmount > 0 ? `<strong class="lv-crit">−${KR.eur(h.monthlyAmount * 12)}/J</strong>` : ''}</div>
        <p class="small" style="margin:6px 0">${esc(h.description)}</p>
        <div class="row" style="justify-content:flex-end">
          ${h.contractIds.length === 1 ? `<button class="btn ghost" data-act="detail" data-id="${esc(h.contractIds[0])}">Ansehen</button>` : h.category === 'Daten ergänzen' ? `<button class="btn ghost" data-act="edit" data-id="${esc(h.contractIds[0])}">Ergänzen</button>` : ''}
          <button class="btn ghost" data-act="dismissHint" data-id="${esc(h.id)}">Passt so</button></div></section>`).join('')
      : `<section class="card">Keine offenen Spar-Hinweise. Gut aufgestellt!</section>`);
  }
  const q = U.q.trim().toLowerCase();
  const shown = S.contracts
    .filter(c => U.filter === 'ALL' || (U.filter === 'RUNNING' ? KR.isRunning(c) : !KR.isRunning(c)))
    .filter(c => U.cat === 'ALL' || c.category === U.cat)
    .filter(c => !q || [c.name, c.provider, c.category, c.contractNumber].some(v => String(v).toLowerCase().includes(q)))
    .sort((a, b) => { const da = dl(a), db = dl(b); return ((da && !da.anytime) ? da.daysLeft : 1e9) - ((db && !db.anytime) ? db.daysLeft : 1e9) || KR.monthly(b) - KR.monthly(a); });
  return seg + `
    <input type="search" id="q" placeholder="Suchen …" value="${esc(U.q)}" aria-label="Verträge durchsuchen">
    <div class="chips" style="margin:10px 0">${[['RUNNING', 'Laufend'], ['DONE', 'Erledigt'], ['ALL', 'Alle']].map(([k, l]) => `<button class="chip" data-act="filter" data-id="${k}" aria-pressed="${U.filter === k}">${l}</button>`).join('')}</div>
    <label class="f" style="margin:0 0 10px">Kategorie<select id="cat" aria-label="Kategorie filtern"><option value="ALL">Alle Kategorien</option>${KR.CATEGORIES.map(k => `<option value="${esc(k)}" ${U.cat === k ? 'selected' : ''}>${esc(k)}</option>`).join('')}</select></label>
    ${shown.length ? `<section class="card" style="padding:4px 16px">${shown.map(c => {
      const d = dl(c), lv = KR.deadlineLevel(c, d);
      return `<div class="list-item" data-act="detail" data-id="${esc(c.id)}">
        <div class="grow"><div style="font-weight:700">${esc(c.name)}</div>
          <div class="small lv-${lv}" style="font-weight:600">${esc(KR.deadlineText(c, d))}</div>
          <div class="small mute">${esc(c.category)} · ${KR.eur(KR.annual(c))} im Jahr${c.sourceTag === 'Beispiel' ? ' · Beispiel' : ''}</div></div>
        <div style="text-align:right"><div style="font-weight:800">${KR.eur(c.amount)}</div><div class="small mute">pro ${cycleShort(c)}</div>${KR.hasPriceIncrease(c) ? '<div class="small lv-crit" style="font-weight:800">teurer</div>' : ''}</div></div>`;
    }).join('')}</section>` : `<section class="card">${S.contracts.length ? 'Keine Verträge in dieser Ansicht.' : 'Noch keine Verträge. Tippe unten rechts auf „+ Vertrag“.'}</section>`}
    <button class="fab" data-act="newContract">+ Vertrag</button>`;
}

function viewCancel() {
  const c = U.composer;
  let html = '';
  if (c && U.pendingSend) {
    html += `<section class="card warn"><h3>Hast du die Kündigung für ${esc(c.contractName)} abgeschickt?</h3>
      <p class="small" style="margin:6px 0">Dann trage ich sie als verschickt ein und erinnere dich, falls keine Bestätigung kommt.</p>
      <div class="btns"><button class="btn" data-act="sent" data-id="yes">Ja, verschickt</button><button class="btn out" data-act="sent" data-id="no">Noch nicht</button></div></section>`;
  }
  if (!c) {
    html += `<section class="card"><h3>Kündigung schreiben</h3><p class="small" style="margin:6px 0 0">Tippe im Radar oder bei einem Vertrag auf „Kündigen“. Das Schreiben wird mit deinen Daten, der Vertragsnummer und dem richtigen Termin vorbereitet.</p>
      ${!S.settings.senderName ? `<p class="small lv-crit" style="margin:8px 0 0">Trag vorher in den Einstellungen deinen Namen und deine Anschrift ein.</p><button class="btn ghost" data-act="tab" data-id="settings">Zu den Einstellungen</button>` : ''}</section>`;
  } else {
    html += `<section class="card">
      <div class="row between"><h3 class="grow">Kündigung: ${esc(c.contractName)}</h3><button class="btn ghost" data-act="discard">Verwerfen</button></div>
      ${!S.settings.senderName || !S.settings.senderAddress ? `<p class="small lv-crit" style="margin:6px 0 0">Name oder Anschrift fehlt – im Text stehen Platzhalter. <a href="#" data-act="tab" data-id="settings" style="color:inherit">Absender eintragen</a></p>` : ''}
      <label class="f">An (E-Mail des Anbieters)<input type="email" data-bind="to" value="${esc(c.to)}" autocomplete="off"></label>
      <label class="f">CC (optional)<input type="email" data-bind="cc" value="${esc(c.cc)}" autocomplete="off"></label>
      <label class="f">Betreff<input type="text" data-bind="subject" value="${esc(c.subject)}"></label>
      <label class="f">Kündigungstext<textarea data-bind="body">${esc(c.body)}</textarea></label>
      <button class="btn full" style="margin-top:12px" data-act="mail">In Mail-App öffnen und senden</button>
      <div class="btns"><button class="btn out" data-act="shareText">Teilen</button><button class="btn out" data-act="copyText">Kopieren</button></div>
      <p class="small mute" style="margin:10px 0 0">Sicherster Weg bei wichtigen Verträgen: E-Mail mit Eingangsbestätigung oder Einschreiben. Viele Anbieter haben auch einen Kündigungsbutton auf ihrer Website – dafür „Kopieren“.</p>
    </section>`;
  }
  const mails = S.emails.filter(m => m.folder === U.folder);
  html += `<div class="chips" style="margin:6px 0 10px">${[['SENT', 'Verschickt'], ['CONFIRMATIONS', 'Bestätigt']].map(([k, l]) =>
    `<button class="chip" data-act="folder" data-id="${k}" aria-pressed="${U.folder === k}">${l} (${S.emails.filter(m => m.folder === k).length})</button>`).join('')}</div>`;
  html += mails.length ? mails.map(m => {
    const k = byId(m.contractId);
    const awaiting = m.folder === 'SENT' && k?.status === 'SENT';
    return `<section class="card"><div class="row between"><strong class="grow">${esc(m.subject)}</strong><span class="small mute">${KR.fmtDate(m.date)}</span></div>
      <div class="small mute" style="margin:4px 0">${m.toAddress ? 'An: ' + esc(m.toAddress) + ' · ' : ''}${esc(m.deliveryMode)}</div>
      <details><summary class="small" style="cursor:pointer;color:var(--pri);font-weight:700;min-height:32px">Ganzer Text</summary><pre class="small" style="white-space:pre-wrap;font:inherit">${esc(m.body)}</pre></details>
      ${awaiting ? `<button class="btn out full" style="margin-top:8px" data-act="confirmed" data-id="${esc(k.id)}">Bestätigung erhalten</button>` : ''}</section>`;
  }).join('') : `<section class="card small">Noch nichts unter „${U.folder === 'SENT' ? 'Verschickt' : 'Bestätigt'}“.</section>`;
  return html;
}

const MONTHS = ['Januar', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];

function monthView() {
  const rows = S.contracts.filter(c => c.status === 'ACTIVE').map(c => [c, dl(c)])
    .filter(([, d]) => d && !d.anytime && d.daysLeft >= 0 && d.daysLeft <= 365)
    .sort((a, b) => a[1].daysLeft - b[1].daysLeft);
  if (!rows.length) return `<section class="card">In den nächsten 12 Monaten läuft keine Kündigungsfrist ab.</section>`;
  const groups = new Map();
  rows.forEach(([c, d]) => {
    const [y, m] = d.lastNoticeDate.split('-');
    const key = `${y}-${m}`;
    if (!groups.has(key)) groups.set(key, { label: `${MONTHS[+m - 1]} ${y}`, items: [] });
    groups.get(key).items.push([c, d]);
  });
  return [...groups.values()].map(g => `
    <div class="sec">${g.label}</div>
    <section class="card" style="padding:4px 16px">${g.items.map(([c, d]) => `
      <div class="list-item" data-act="detail" data-id="${esc(c.id)}">
        <div class="grow"><div style="font-weight:700">${esc(c.name)}</div>
          <div class="small mute">Kündigen bis ${KR.fmtDate(d.lastNoticeDate)}</div></div>
        <div style="text-align:right;font-weight:800">${KR.eur(c.amount)}</div></div>`).join('')}</section>`).join('');
}

const csvCell = v => `"${String(v ?? '').replace(/"/g, '""')}"`;
const csvNum = n => (Math.round(n * 100) / 100).toFixed(2).replace('.', ',');

async function exportCsv() {
  const head = ['Name', 'Anbieter', 'Kategorie', 'Betrag', 'Zyklus', 'Monatlich', 'Jährlich', 'Status', 'Nächste Kündigungsfrist'];
  const lines = S.contracts.map(c => {
    const d = dl(c);
    const next = d ? (d.anytime ? 'jederzeit' : KR.fmtDate(d.lastNoticeDate)) : '';
    return [c.name, c.provider, c.category, csvNum(c.amount), cycleShort(c), csvNum(KR.monthly(c)), csvNum(KR.annual(c)), c.status, next].map(csvCell).join(';');
  });
  const text = '\uFEFF' + [head.map(csvCell).join(';'), ...lines].join('\r\n');
  const ok = await saveFile('KontoRadar-Vertraege.csv', 'text/csv', text);
  if (ok) toast(`CSV gespeichert: ${S.contracts.length} Verträge.`);
}

function viewSettings() {
  const s = S.settings, lb = s.lastBackupDate, days = lb ? KR.daysBetween(lb, today()) : null;
  return `
  <section class="card"><h3>Absender für Kündigungen</h3>
    <label class="f">Vor- und Nachname<input type="text" data-set="senderName" value="${esc(s.senderName)}" autocomplete="name"></label>
    <label class="f">Anschrift (Straße, PLZ Ort)<input type="text" data-set="senderAddress" value="${esc(s.senderAddress)}" autocomplete="street-address"></label>
    <label class="f">Deine E-Mail (für die Bestätigung)<input type="email" data-set="senderEmail" value="${esc(s.senderEmail)}" autocomplete="email"></label>
  </section>
  <section class="card"><h3>Erinnerungen</h3>
    <p class="small" style="margin:6px 0">Auf dem iPhone erinnert dich dein Kalender: Jede Frist wird ein Termin mit drei Weckern – zum gewählten Vorlauf, 3 Tage vorher und am Vortag um 9 Uhr.</p>
    <label class="f">Erste Erinnerung<select data-set="reminderLeadDays">${[7, 14, 30, 45].map(d => `<option value="${d}" ${s.reminderLeadDays === d ? 'selected' : ''}>${d} Tage vor der Frist</option>`).join('')}</select></label>
    <button class="btn full" style="margin-top:12px" data-act="exportCalendar">Fristen in Kalender übernehmen</button>
    <p class="small mute" style="margin:8px 0 0">Datei öffnen → „Alle hinzufügen“. Wenn du später Verträge änderst, erinnert dich der Radar daran, die Termine zu erneuern.</p>
  </section>
  <section class="card"><h3>Sicherung</h3>
    <p class="small ${!lb || days > 30 ? 'lv-crit' : ''}" style="margin:6px 0;font-weight:600">${!lb ? 'Noch keine Sicherung. Speichere eine, damit deine Verträge einen Gerätewechsel überstehen.' : days === 0 ? 'Letzte Sicherung: heute' : `Letzte Sicherung: ${KR.fmtDate(lb)} (vor ${days} Tagen)`}</p>
    <button class="btn full" data-act="saveBackup" ${S.contracts.length ? '' : 'disabled'}>Sicherung speichern</button>
    <button class="btn out full" style="margin-top:8px" data-act="loadBackup">Sicherung laden</button>
    <button class="btn ghost full" style="margin-top:8px" data-act="exportCsv" ${S.contracts.length ? '' : 'disabled'}>Vertragsliste als CSV (Excel) exportieren</button>
    <p class="small mute" style="margin:8px 0 0">Am besten in iCloud Drive speichern („In Dateien sichern“). Die Datei passt auch zur Android-App von KontoRadar.</p>
    <p class="small mute" style="margin:8px 0 0"><strong>Achtung:</strong> Wenn du in Safari „Websitedaten löschen“ oder den Verlauf für diese Seite löschst, sind auch deine Verträge in dieser App weg. Regelmäßige Sicherungen schützen davor.</p>
  </section>
  <section class="card"><h3>Datenschutz</h3>
    <p class="small" style="margin:6px 0">Alle Verträge, Fristen und Einstellungen bleiben auf diesem Gerät. KontoRadar schickt keine Daten an einen Server und benötigt kein Konto.</p>
  </section>
  <section class="card"><h3>Arbeitszeit-Rechner</h3>
    <div class="row between" style="margin-top:6px"><span>Dein Netto-Stundenlohn</span><strong id="rateOut" class="lv-ok">${Math.round(s.hourlyRateEuro)} €</strong></div>
    <input type="range" min="10" max="80" step="1" value="${Math.round(s.hourlyRateEuro)}" data-set="hourlyRateEuro" aria-label="Stundenlohn" style="width:100%;accent-color:var(--pri);height:44px">
  </section>
  <section class="card"><h3>Daten</h3>
    <p class="small" style="margin:6px 0">Deine Verträge werden nur auf diesem Gerät gespeichert. Kontoauszüge werden im Browser ausgewertet und nicht aufbewahrt.${storageOk ? '' : ' <strong class="lv-crit">Achtung: Speichern ist gerade nicht möglich.</strong>'}</p>
    ${S.contracts.some(c => c.sourceTag === 'Beispiel') ? `<button class="btn out full" data-act="removeSamples">Beispielverträge entfernen</button>` : `<button class="btn out full" data-act="loadSamples">Beispielverträge laden</button>`}
    <button class="btn danger full" style="margin-top:8px" data-act="clearAll">Alle Daten löschen</button>
  </section>
  <p class="small mute" style="margin:4px 2px">KontoRadar Web 1.0 · Keine Rechtsberatung. Fristen im Zweifel im Vertrag prüfen.</p>`;
}

const VIEWS = { radar: viewRadar, contracts: viewContracts, cancel: viewCancel, settings: viewSettings };

function render() {
  const y = U.keepScroll ? window.scrollY : 0;
  $('#view').innerHTML = VIEWS[U.tab]();
  document.querySelectorAll('nav.tabs button').forEach(b => {
    if (b.dataset.tab === U.tab) b.setAttribute('aria-current', 'page'); else b.removeAttribute('aria-current');
    b.querySelector('.dot')?.remove();
  });
  if (KR.alerts(S.contracts, today(), S.settings.reminderLeadDays).some(a => a.severity === 'CRITICAL')) {
    const dot = document.createElement('span'); dot.className = 'dot';
    document.querySelector('nav.tabs [data-tab=radar]').appendChild(dot);
  }
  window.scrollTo(0, U.keepScroll ? y : 0);
  U.keepScroll = false;
  try { navigator.setAppBadge?.(KR.alerts(S.contracts, today(), S.settings.reminderLeadDays).filter(a => a.severity === 'CRITICAL').length || 0); } catch (_) {}
}
function rerender() { U.keepScroll = true; render(); }
function go(tab) { U.tab = tab; render(); }

// ---------- Vertrag: Details & Editor ----------
function showDetail(id) {
  const c = byId(id); if (!c) return;
  const d = dl(c), lv = KR.deadlineLevel(c, d);
  const row = (k, v) => v ? `<dt>${k}</dt><dd>${esc(v)}</dd>` : '';
  openSheet(c.name, `
    <p class="lv-${lv}" style="font-weight:700;margin:10px 0 2px">${esc(KR.deadlineText(c, d))}</p>
    ${d && !d.anytime && c.status === 'ACTIVE' ? `<p class="small mute" style="margin:0">Vertragsende bei Kündigung: ${KR.fmtDate(d.termEnd)}</p>` : ''}
    <dl class="kv">
      ${row('Kosten', `${KR.eur(c.amount)} ${KR.CYCLES[c.cycle].label} (${KR.eur(KR.annual(c))} im Jahr)`)}
      ${c.previousAmount != null ? row('Vorher', KR.eur(c.previousAmount)) : ''}
      ${row('Arbeitszeit', hours(KR.annual(c)) + ' im Jahr')}
      ${row('Anbieter', c.provider)}${row('Kündigung an', c.recipientEmail)}${row('Vertragsnr.', c.contractNumber)}
      ${c.startDate ? row('Beginn', KR.fmtDate(c.startDate)) : ''}
      ${!c.cancelAnytime && c.startDate ? row('Laufzeit', `${c.minTermMonths} Monate, dann je ${c.renewalMonths} · Frist ${c.noticeValue} ${KR.UNITS[c.noticeUnit]}`) : ''}
      ${row('Kategorie', c.category)}${row('Status', KR.STATUS[c.status])}${row('Quelle', c.sourceTag)}${row('Notiz', c.note)}
    </dl>
    <div class="stack">
    ${c.status === 'ACTIVE' ? `<button class="btn full" data-act="cancelContract" data-id="${esc(c.id)}">Kündigung schreiben</button>
      ${d && !d.anytime ? `<button class="btn out full" data-act="calendarOne" data-id="${esc(c.id)}">Frist in Kalender eintragen</button>` : ''}
      <button class="btn out full" data-act="keep" data-id="${esc(c.id)}">Bewusst behalten</button>`
    : c.status === 'SENT' ? `<button class="btn full" data-act="confirmed" data-id="${esc(c.id)}">Bestätigung erhalten</button>
      <button class="btn out full" data-act="cancelContract" data-id="${esc(c.id)}">Erneut senden / nachhaken</button>`
    : `<button class="btn out full" data-act="reactivate" data-id="${esc(c.id)}">Wieder als aktiv führen</button>`}
    </div>
    <div class="row between" style="margin-top:12px"><button class="btn ghost" data-act="edit" data-id="${esc(c.id)}">Bearbeiten</button><button class="btn ghost lv-crit" data-act="delete" data-id="${esc(c.id)}" style="color:var(--crit)">Löschen</button></div>`);
}

function showEditor(c, isNew) {
  const num = v => v == null || v === 0 ? '' : Number(v).toFixed(2).replace('.', ',');
  openSheet(isNew ? 'Neuer Vertrag' : 'Vertrag bearbeiten', `
  <form id="ed" novalidate>
    ${isNew && c.sourceTag !== 'Von Hand' ? `<p class="small lv-ok" style="font-weight:600;margin:10px 0 0">Aus ${esc(c.sourceTag)} übernommen. Bitte prüfen – nicht erkannte Felder sind leer.</p>` : ''}
    <div class="sec" style="margin-top:12px">Allgemein</div>
    <label class="f">Name *<input type="text" name="name" value="${esc(c.name)}" required></label><div class="err" id="eName" hidden>Bitte einen Namen eingeben</div>
    <label class="f">Anbieter (Firma)<input type="text" name="provider" value="${esc(c.provider)}"></label>
    <label class="f">Kategorie<select name="category">${KR.CATEGORIES.map(k => `<option ${k === c.category ? 'selected' : ''}>${esc(k)}</option>`).join('')}</select></label>
    <div class="sec">Kosten</div>
    <div class="two"><label class="f">Betrag € *<input type="text" inputmode="decimal" name="amount" value="${num(c.amount)}"></label>
      <label class="f">Zahlweise<select name="cycle">${Object.entries(KR.CYCLES).map(([k, v]) => `<option value="${k}" ${k === c.cycle ? 'selected' : ''}>${v.label}</option>`).join('')}</select></label></div>
    <div class="err" id="eAmount" hidden>Bitte einen Betrag eingeben, z. B. 12,99</div>
    <label class="f">Früherer Betrag € (falls teurer geworden)<input type="text" inputmode="decimal" name="previousAmount" value="${num(c.previousAmount)}"></label>
    <label class="check"><input type="checkbox" name="rarelyUsed" ${c.rarelyUsed ? 'checked' : ''}> Nutze ich kaum</label>
    <div class="sec">Laufzeit & Kündigungsfrist</div>
    <label class="check"><input type="checkbox" name="cancelAnytime" ${c.cancelAnytime ? 'checked' : ''}> Jederzeit kündbar (keine Mindestlaufzeit mehr)</label>
    <div id="termFields">
      <label class="f">Vertragsbeginn (TT.MM.JJJJ)<input type="text" inputmode="numeric" name="startDate" value="${c.startDate ? KR.fmtDate(c.startDate) : ''}" placeholder="z. B. 01.03.2025"></label><div class="err" id="eStart" hidden>Datum z. B. als 01.03.2025 eingeben</div>
      <div class="two"><label class="f">Mindestlaufzeit (Monate)<input type="number" inputmode="numeric" min="0" name="minTermMonths" value="${c.minTermMonths}"></label>
        <label class="f">Verlängert um (Monate)<input type="number" inputmode="numeric" min="1" name="renewalMonths" value="${c.renewalMonths}"></label></div>
    </div>
    <div class="two"><label class="f">Kündigungsfrist<input type="number" inputmode="numeric" min="0" name="noticeValue" value="${c.noticeValue}"></label>
      <label class="f">Einheit<select name="noticeUnit">${Object.entries(KR.UNITS).map(([k, v]) => `<option value="${k}" ${k === c.noticeUnit ? 'selected' : ''}>${v}</option>`).join('')}</select></label></div>
    <p class="small mute" style="margin:8px 0">Seit März 2022 sind neue Verträge nach der Mindestlaufzeit meist monatlich kündbar (Verlängerung 1 Monat, Frist 1 Monat). Im Zweifel in den Unterlagen nachsehen.</p>
    <div class="card soft" style="margin:8px 0 0"><strong id="preview"></strong></div>
    <div class="sec">Kündigung</div>
    <label class="f">E-Mail für Kündigungen<input type="email" name="recipientEmail" value="${esc(c.recipientEmail)}" autocomplete="off"></label>
    <label class="f">CC (optional)<input type="email" name="ccEmail" value="${esc(c.ccEmail)}" autocomplete="off"></label>
    <label class="f">Vertrags-/Kundennummer<input type="text" name="contractNumber" value="${esc(c.contractNumber)}"></label>
    <label class="f">Notiz<textarea name="note" style="min-height:80px">${esc(c.note)}</textarea></label>
    <button class="btn full" type="submit" style="margin-top:16px">Speichern</button>
  </form>`, () => {
    const f = $('#ed');
    const read = () => {
      const v = n => f.elements[n].value.trim(), int = (n, lo, hi, def) => { const x = parseInt(v(n), 10); return isNaN(x) ? def : Math.min(hi, Math.max(lo, x)); };
      const amount = KR.parseAmount(v('amount')), prev = KR.parseAmount(v('previousAmount'));
      return {
        draft: Object.assign({}, c, {
          name: v('name'), provider: v('provider'), category: v('category'), amount: amount ?? 0, cycle: v('cycle'),
          previousAmount: prev != null && prev > 0 ? prev : null, rarelyUsed: f.elements.rarelyUsed.checked,
          cancelAnytime: f.elements.cancelAnytime.checked, startDate: KR.parseDate(v('startDate')),
          minTermMonths: int('minTermMonths', 0, 120, 0), renewalMonths: int('renewalMonths', 1, 60, 1),
          noticeValue: int('noticeValue', 0, 365, 0), noticeUnit: v('noticeUnit'),
          recipientEmail: v('recipientEmail'), ccEmail: v('ccEmail'), contractNumber: v('contractNumber'), note: v('note')
        }),
        errName: !v('name'), errAmount: amount == null || amount < 0, errStart: !!v('startDate') && !KR.parseDate(v('startDate'))
      };
    };
    const update = () => {
      const r = read();
      $('#termFields').hidden = r.draft.cancelAnytime;
      $('#preview').textContent = KR.deadlineText(r.draft, KR.deadline(r.draft, today()));
      $('#eStart').hidden = !r.errStart;
    };
    f.addEventListener('input', update); f.addEventListener('change', update); update();
    f.addEventListener('submit', e => {
      e.preventDefault();
      const r = read();
      $('#eName').hidden = !r.errName; $('#eAmount').hidden = !r.errAmount;
      if (r.errName || r.errAmount || r.errStart) { f.querySelector('.err:not([hidden])')?.scrollIntoView({ block: 'center', behavior: 'smooth' }); return; }
      const i = S.contracts.findIndex(x => x.id === c.id);
      if (i >= 0) S.contracts[i] = r.draft; else S.contracts.unshift(r.draft);
      save(); closeSheet(); render();
      toast(`„${r.draft.name}“ ${i >= 0 ? 'gespeichert' : 'hinzugefügt'}.`);
    });
  });
}

// ---------- Import ----------
function showImport() {
  openSheet('Verträge finden', `
    <div class="stack" style="margin-top:12px">
      <button class="btn full" data-act="pickCsv">Kontoauszug (CSV) durchsuchen</button>
      <details class="small"><summary style="color:var(--pri);font-weight:700;min-height:36px;cursor:pointer">Wie bekomme ich die CSV-Datei?</summary>
        <p style="margin:4px 0 8px">Im Online-Banking unter Umsätze den Zeitraum auf mindestens 3, besser 12 Monate stellen und „Export als CSV“ wählen. Funktioniert mit Sparkasse, Volksbank, DKB, ING, comdirect, N26 und den meisten anderen Banken. Die Datei wird nur hier im Browser ausgewertet.</p></details>
      <div class="sec">Vertrag aus Foto oder PDF</div>
      <p class="small" style="margin:0">Auf dem iPhone: Foto oder PDF des Vertrags öffnen, Text lange drücken und „Alles auswählen“ → „Kopieren“. Dann hier einfügen – KontoRadar liest Anbieter, Betrag, Laufzeit und Frist heraus.</p>
      <textarea id="ocrText" placeholder="Vertragstext hier einfügen …" style="min-height:120px"></textarea>
      <button class="btn out full" data-act="parseText">Text auswerten</button>
      <div class="sec">Weitere Wege</div>
      <button class="btn out full" data-act="newContract">Von Hand eintragen</button>
      <button class="btn ghost full" data-act="loadBackup">Sicherung laden</button>
    </div>`);
}

function importCsv(file) {
  file.arrayBuffer().then(buf => {
    const tx = KR.parseStatement(KR.decodeBytes(new Uint8Array(buf)));
    const existing = S.contracts.flatMap(c => [c.name, c.provider]).filter(Boolean);
    const cands = KR.findRecurring(tx, existing);
    if (!cands.length) { closeSheet(); toast(`${tx.length} Buchungen gelesen, aber keine neuen regelmäßigen Abbuchungen gefunden. Tipp: mindestens 3 Monate exportieren.`); return; }
    U.candidates = cands; U.txCount = tx.length;
    showCandidates();
  }).catch(e => { closeSheet(); toast(e?.message || 'Datei nicht lesbar. Bitte eine CSV-Datei aus dem Online-Banking wählen.'); });
}

function showCandidates() {
  const cands = U.candidates;
  openSheet(`${cands.length} regelmäßige Abbuchungen`, `
    <p class="small" style="margin:10px 0">Aus ${U.txCount} Buchungen. Wähle, was ein Abo oder Vertrag ist.</p>
    <form id="cf"><section class="card" style="padding:4px 14px">${cands.map(c => `
      <label class="list-item" style="cursor:pointer"><input type="checkbox" name="c" value="${esc(c.id)}" checked style="width:22px;height:22px;accent-color:var(--pri);flex:none">
        <div class="grow"><div style="font-weight:700">${esc(c.name)}</div>
          <div class="small mute">${KR.eur(c.amount)} ${KR.CYCLES[c.cycle].label} · ${c.occurrences}× seit ${KR.fmtDate(c.firstDate)}</div>
          ${c.previousAmount != null ? `<div class="small lv-crit" style="font-weight:700">Preis gestiegen: vorher ${KR.eur(c.previousAmount)}</div>` : ''}</div></label>`).join('')}
    </section><p class="small" style="font-weight:700" id="cfSum"></p><button class="btn full" type="submit" id="cfBtn">Übernehmen</button></form>`, () => {
    const f = $('#cf');
    const upd = () => {
      const ids = [...f.querySelectorAll('input:checked')].map(i => i.value);
      const sum = cands.filter(c => ids.includes(c.id)).reduce((a, c) => a + c.amount / KR.CYCLES[c.cycle].months, 0);
      $('#cfSum').textContent = `Ausgewählt: ${ids.length} · ${KR.eur(sum)} im Monat`;
      $('#cfBtn').textContent = `${ids.length} übernehmen`; $('#cfBtn').disabled = !ids.length;
    };
    f.addEventListener('change', upd); upd();
    f.addEventListener('submit', e => {
      e.preventDefault();
      const ids = [...f.querySelectorAll('input:checked')].map(i => i.value);
      const add = cands.filter(c => ids.includes(c.id)).map(c => KR.newContract({ name: c.name, provider: c.name, category: c.category, amount: c.amount, cycle: c.cycle, previousAmount: c.previousAmount, sourceTag: 'Kontoauszug' }));
      S.contracts = add.concat(S.contracts); U.candidates = null; save(); closeSheet(); go('contracts');
      toast(`${add.length} übernommen. Ergänze Vertragsbeginn und Kündigungsfrist, damit der Radar erinnern kann.`);
    });
  });
}

// ---------- Sicherung ----------
async function saveBackup() {
  const t = today();
  const data = KR.toJson(Object.assign({}, S, { settings: Object.assign({}, S.settings, { lastBackupDate: t }) }), { app: 'KontoRadar', exportedAt: t });
  const ok = await saveFile(`KontoRadar-Sicherung-${t}.json`, 'application/json', JSON.stringify(data, null, 2));
  if (ok) { S.settings.lastBackupDate = t; save(); rerender(); toast(`Sicherung gespeichert: ${S.contracts.length} Verträge.`); }
}
function loadBackup() {
  pickFile('.json,application/json,text/plain', file => file.text().then(text => {
    const snap = KR.fromJson(JSON.parse(text.replace(/^﻿/, '')));
    if (!snap.contracts.length && !snap.emails.length) { toast('Die Sicherung enthält keine Verträge.'); return; }
    U.restore = snap;
    const has = S.contracts.length;
    openSheet('Sicherung laden?', `<p style="margin:12px 0">Die Datei enthält ${snap.contracts.length} Verträge${snap.settings.lastBackupDate ? ` (gesichert am ${KR.fmtDate(snap.settings.lastBackupDate)})` : ''}.</p>
      <p class="small">${has ? `Hier sind schon ${has} Verträge. „Ersetzen“ übernimmt den Stand der Sicherung, „Ergänzen“ fügt nur hinzu, was fehlt.` : 'Sie werden auf diesem Gerät wiederhergestellt.'}</p>
      <div class="stack" style="margin-top:12px"><button class="btn full" data-act="restore" data-id="replace">${has ? 'Ersetzen' : 'Wiederherstellen'}</button>
      ${has ? '<button class="btn out full" data-act="restore" data-id="merge">Ergänzen</button>' : ''}</div>`);
  }).catch(e => toast(e?.message?.includes('KontoRadar') ? e.message : 'Datei ist keine gültige KontoRadar-Sicherung.')));
}
function applyRestore(mode) {
  const snap = U.restore; if (!snap) return;
  if (mode === 'replace') {
    S = { contracts: snap.contracts, emails: snap.emails, settings: Object.assign({}, KR.DEFAULT_SETTINGS, snap.settings, { calendarHash: '' }), dismissedHints: snap.dismissedHints };
    toast(`Wiederhergestellt: ${snap.contracts.length} Verträge.`);
  } else {
    const kc = new Set(S.contracts.map(c => c.id)), km = new Set(S.emails.map(m => m.id));
    const nc = snap.contracts.filter(c => !kc.has(c.id));
    S.contracts = S.contracts.concat(nc);
    S.emails = S.emails.concat(snap.emails.filter(m => !km.has(m.id))).sort((a, b) => a.date < b.date ? 1 : -1);
    for (const k of ['senderName', 'senderAddress', 'senderEmail']) S.settings[k] ||= snap.settings[k] || '';
    S.dismissedHints = [...new Set(S.dismissedHints.concat(snap.dismissedHints))];
    toast(`${nc.length} Verträge ergänzt, ${snap.contracts.length - nc.length} waren schon da.`);
  }
  U.restore = null; save(); closeSheet(); go('radar');
}

// ---------- Kalender ----------
async function exportCalendar(list) {
  const r = KR.buildIcs(list || S.contracts, S.settings.reminderLeadDays, today());
  if (!r.count) { toast('Keine Verträge mit fester Frist. Jederzeit kündbare Abos brauchen keine Erinnerung.'); return; }
  const ok = await saveFile(list ? `Frist-${list[0].name.replace(/[^\wäöüÄÖÜß -]/g, '')}.ics` : 'KontoRadar-Fristen.ics', 'text/calendar', r.text);
  if (ok && !list) { S.settings.calendarHash = calendarHash(); save(); rerender(); }
  if (ok) toast(`${r.count} ${r.count === 1 ? 'Termin' : 'Termine'} erstellt. Datei öffnen und „Alle hinzufügen“ wählen.`);
}

// ---------- Kündigen ----------
function prepareCancel(c) {
  U.composer = { contractId: c.id, contractName: c.name, to: c.recipientEmail, cc: c.ccEmail, subject: KR.cancelSubject(c), body: KR.cancelBody(c, S.settings, today()) };
  U.pendingSend = null; closeSheet(); go('cancel');
}
function markSent() {
  const c = U.composer, t = today();
  S.emails.unshift({ id: KR.uid(), contractId: c.contractId, contractName: c.contractName, toAddress: c.to.trim(), ccAddress: c.cc.trim(), subject: c.subject.trim(), body: c.body.trim(), folder: 'SENT', date: t, deliveryMode: U.pendingSend || 'Von Hand' });
  const k = byId(c.contractId);
  if (k && k.status !== 'CONFIRMED') { k.status = 'SENT'; k.sentDate = t; }
  U.composer = null; U.pendingSend = null; U.folder = 'SENT'; save(); render();
  toast('Eingetragen. Der Radar meldet sich, falls in 14 Tagen keine Bestätigung da ist.');
}
function markConfirmed(id) {
  const c = byId(id); if (!c) return;
  const t = today();
  c.status = 'CONFIRMED'; c.confirmedDate = t;
  S.emails.unshift({ id: KR.uid(), contractId: c.id, contractName: c.name, toAddress: c.recipientEmail, ccAddress: '', subject: `Kündigung bestätigt: ${c.name}`, body: `Bestätigung erhalten und eingetragen am ${KR.fmtDate(t)}. Spart ab Vertragsende ${KR.eur(KR.annual(c))} im Jahr.`, folder: 'CONFIRMATIONS', date: t, deliveryMode: 'Bestätigung' });
  U.folder = 'CONFIRMATIONS'; save(); closeSheet(); render();
  toast(`Geschafft: ${c.name} ist gekündigt. +${KR.eur(KR.annual(c))} im Jahr.`);
}

// ---------- Aktionen ----------
const A = {
  tab: id => { closeSheet(); go(id); },
  closeSheet,
  sub: id => { U.sub = id; render(); },
  filter: id => { U.filter = id; rerender(); },
  folder: id => { U.folder = id; rerender(); },
  openImport: () => showImport(),
  pickCsv: () => pickFile('.csv,text/csv,text/plain,application/vnd.ms-excel', importCsv),
  parseText: () => {
    const t = $('#ocrText').value.trim();
    if (!t) { toast('Bitte zuerst Vertragstext einfügen.'); return; }
    const p = KR.parseContractText(t);
    const found = [p.email, p.amount, p.contractNumber, p.startDate, p.minTermMonths, p.noticeValue].filter(x => x != null).length;
    showEditor(KR.newContract({ name: p.provider, provider: p.provider, recipientEmail: p.email || '', category: p.category, amount: p.amount ?? 0, cycle: p.cycle, startDate: p.startDate, minTermMonths: p.minTermMonths ?? 0, noticeValue: p.noticeValue ?? 1, noticeUnit: p.noticeUnit || 'MONTHS', contractNumber: p.contractNumber || '', sourceTag: 'Vertragstext' }), true);
    toast(found >= 3 ? 'Vertrag gelesen – bitte kurz prüfen.' : 'Nur wenig erkannt – bitte die fehlenden Angaben ergänzen.');
  },
  newContract: () => showEditor(KR.newContract(), true),
  detail: id => showDetail(id),
  edit: id => { const c = byId(id); if (c) showEditor(c, false); },
  delete: id => {
    const i = S.contracts.findIndex(c => c.id === id); if (i < 0) return;
    const [c] = S.contracts.splice(i, 1); lastDeleted = [i, c]; save(); closeSheet(); rerender();
    toast(`„${c.name}“ gelöscht.`, () => { if (lastDeleted) { S.contracts.splice(lastDeleted[0], 0, lastDeleted[1]); lastDeleted = null; save(); rerender(); } });
  },
  keep: id => { const c = byId(id); if (!c) return; c.status = 'KEPT'; c.rarelyUsed = false; save(); closeSheet(); rerender(); toast('Als bewusst behalten markiert.'); },
  reactivate: id => { const c = byId(id); if (!c) return; Object.assign(c, { status: 'ACTIVE', sentDate: null, confirmedDate: null }); save(); closeSheet(); rerender(); toast('Vertrag wieder als aktiv geführt.'); },
  confirmed: id => markConfirmed(id),
  cancelContract: id => { const c = byId(id); if (c) prepareCancel(c); },
  calendarOne: id => { const c = byId(id); if (c) exportCalendar([c]); },
  exportCalendar: () => exportCalendar(),
  dismissHint: id => { S.dismissedHints.push(id); save(); rerender(); toast('Hinweis ausgeblendet.'); },
  discard: () => { U.composer = null; U.pendingSend = null; render(); },
  mail: () => {
    const c = U.composer;
    if (!c.to.trim()) { toast('Bitte die E-Mail-Adresse des Anbieters eintragen.'); return; }
    const q = [c.cc.trim() && 'cc=' + encodeURIComponent(c.cc.trim()), 'subject=' + encodeURIComponent(c.subject.trim()), 'body=' + encodeURIComponent(c.body.trim())].filter(Boolean).join('&');
    U.pendingSend = 'Mail-App'; rerender();
    window.location.href = `mailto:${encodeURIComponent(c.to.trim()).replace(/%40/g, '@').replace(/%2C/gi, ',')}?${q}`;
  },
  shareText: async () => {
    const c = U.composer;
    if (!navigator.share) { A.copyText(); return; }
    try { await navigator.share({ title: c.subject, text: c.body }); U.pendingSend = 'Geteilt (Brief, Messenger o. Ä.)'; rerender(); }
    catch (e) { if (e?.name !== 'AbortError') A.copyText(); }
  },
  copyText: async () => {
    try { await navigator.clipboard.writeText(U.composer.body); U.pendingSend = 'Kopiert (Website, Brief o. Ä.)'; rerender(); toast('Text kopiert.'); }
    catch (e) { const t = document.querySelector('[data-bind=body]'); t?.select(); toast('Text markiert – jetzt kopieren.'); }
  },
  sent: id => { if (id === 'yes') markSent(); else { U.pendingSend = null; rerender(); } },
  saveBackup, loadBackup, exportCsv,
  restore: id => applyRestore(id),
  loadSamples: () => { S.contracts = S.contracts.concat(KR.samples(today())); save(); go('radar'); toast('Beispielverträge geladen. In den Einstellungen kannst du sie wieder entfernen.'); },
  removeSamples: () => { S.contracts = S.contracts.filter(c => c.sourceTag !== 'Beispiel'); save(); rerender(); toast('Beispielverträge entfernt.'); },
  clearAll: () => openSheet('Alle Daten löschen?', `<p style="margin:12px 0">Alle Verträge, Kündigungen und Einstellungen werden von diesem Gerät gelöscht. Das lässt sich nicht rückgängig machen.</p><button class="btn danger full" data-act="clearAllYes">Ja, alles löschen</button>`),
  clearAllYes: () => { S = emptyState(); U.composer = null; save(); closeSheet(); go('radar'); toast('Alle Daten gelöscht.'); }
};

document.addEventListener('click', e => {
  const t = e.target.closest('[data-tab]');
  if (t) { closeSheet(); go(t.dataset.tab); return; }
  const b = e.target.closest('[data-act]');
  if (!b || b.disabled) return;
  if (b.tagName === 'A') e.preventDefault();
  const fn = A[b.dataset.act];
  if (fn) fn(b.dataset.id, b);
});

document.addEventListener('input', e => {
  const el = e.target;
  if (el.id === 'q') { U.q = el.value; const pos = el.selectionStart; rerender(); const n = $('#q'); n.focus(); n.setSelectionRange(pos, pos); return; }
  if (el.dataset.bind && U.composer) { U.composer[el.dataset.bind] = el.value; return; }
  if (el.dataset.set) {
    const k = el.dataset.set;
    S.settings[k] = k === 'hourlyRateEuro' || k === 'reminderLeadDays' ? Number(el.value) : el.value;
    if (k === 'hourlyRateEuro') $('#rateOut').textContent = `${el.value} €`;
    save();
  }
});
document.addEventListener('change', e => { if (e.target.dataset.set === 'reminderLeadDays') rerender(); if (e.target.id === 'cat') { U.cat = e.target.value; rerender(); } });

// Datum aktualisieren, wenn die App wieder geöffnet wird
document.addEventListener('visibilitychange', () => { if (!document.hidden && !$('#sheet').open && !U.composer) rerender(); });

if ('serviceWorker' in navigator && location.protocol === 'https:' && !window.claude) {
  navigator.serviceWorker.register('sw.js').catch(() => {});
}

render();
}
