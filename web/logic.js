/* KontoRadar Web – Rechenlogik (gleiche Regeln wie die Android-App).
   Datumswerte sind Strings "JJJJ-MM-TT"; gerechnet wird in UTC, damit keine Zeitzonenfehler entstehen. */
(function (root) {
  'use strict';

  // ---------- Datum ----------
  const DAY = 86400000;
  const toDate = s => { const [y, m, d] = s.split('-').map(Number); return new Date(Date.UTC(y, m - 1, d)); };
  const iso = dt => dt.toISOString().slice(0, 10);
  const todayIso = () => { const n = new Date(); return iso(new Date(Date.UTC(n.getFullYear(), n.getMonth(), n.getDate()))); };
  const plusDays = (s, n) => iso(new Date(toDate(s).getTime() + n * DAY));
  const plusMonths = (s, n) => {
    const d = toDate(s);
    const y = d.getUTCFullYear(), m = d.getUTCMonth() + n, day = d.getUTCDate();
    const last = new Date(Date.UTC(y, m + 1, 0)).getUTCDate();
    return iso(new Date(Date.UTC(y, m, Math.min(day, last))));
  };
  const daysBetween = (a, b) => Math.round((toDate(b) - toDate(a)) / DAY);
  const fmtDate = s => { const [y, m, d] = s.split('-'); return `${d}.${m}.${y}`; };

  /** "05.11.2026", "5.11.26", "2026-11-05", "05/11/2026" → "2026-11-05" oder null */
  function parseDate(raw) {
    const s = String(raw || '').trim().replace(/^"|"$/g, '');
    let m = s.match(/^(\d{4})-(\d{1,2})-(\d{1,2})$/);
    let y, mo, d;
    if (m) { y = +m[1]; mo = +m[2]; d = +m[3]; }
    else {
      m = s.match(/^(\d{1,2})[./](\d{1,2})[./](\d{2,4})$/);
      if (!m) return null;
      d = +m[1]; mo = +m[2]; y = +m[3]; if (y < 100) y += 2000;
    }
    if (mo < 1 || mo > 12 || d < 1 || d > 31) return null;
    const dt = new Date(Date.UTC(y, mo - 1, d));
    return dt.getUTCDate() === d ? iso(dt) : null;
  }

  /** "-1.234,56 €", "12.99", "29,90-" → Zahl oder null */
  function parseAmount(raw) {
    let s = String(raw ?? '').trim().replace(/^"|"$/g, '').replace(/€|EUR/gi, '').replace(/[\s\u00A0]/g, '');
    if (!s) return null;
    let neg = false;
    if (s.endsWith('-')) { neg = true; s = s.slice(0, -1); }
    if (s.startsWith('+')) s = s.slice(1);
    const c = s.lastIndexOf(','), p = s.lastIndexOf('.');
    if (c >= 0 && p >= 0) s = c > p ? s.replace(/\./g, '').replace(',', '.') : s.replace(/,/g, '');
    else if (c >= 0) s = s.replace(',', '.');
    if (!/^-?\d+(\.\d+)?$/.test(s)) return null;
    const v = parseFloat(s);
    return neg ? -v : v;
  }

  const eurFmt = new Intl.NumberFormat('de-DE', { style: 'currency', currency: 'EUR' });
  const eur = v => eurFmt.format(v || 0);

  // ---------- Stammdaten ----------
  const CYCLES = {
    MONTHLY: { label: 'monatlich', short: 'Monat', months: 1 },
    QUARTERLY: { label: 'vierteljährlich', short: 'Quartal', months: 3 },
    HALF_YEARLY: { label: 'halbjährlich', short: 'Halbjahr', months: 6 },
    YEARLY: { label: 'jährlich', short: 'Jahr', months: 12 }
  };
  const UNITS = { DAYS: 'Tage', WEEKS: 'Wochen', MONTHS: 'Monate' };
  const STATUS = { ACTIVE: 'Aktiv', SENT: 'Kündigung verschickt', CONFIRMED: 'Gekündigt ✓', KEPT: 'Bewusst behalten' };
  const CATEGORIES = ['Verträge & Abos', 'Streaming & Medien', 'Musik', 'Cloud & Software', 'Mobilfunk & Internet',
    'Energie & Wohnen', 'Fitness & Gesundheit', 'Versicherungen', 'Presse & Wissen', 'Mobilität'];
  const DUPLICATE_PRONE = ['Streaming & Medien', 'Musik', 'Cloud & Software', 'Presse & Wissen', 'Fitness & Gesundheit'];

  function guessCategory(text) {
    const t = String(text).toLowerCase();
    const has = list => list.some(w => t.includes(w));
    if (has(['spotify', 'deezer', 'musik', 'music', 'tidal'])) return 'Musik';
    if (has(['netflix', 'disney', 'prime video', 'dazn', 'sky', 'stream', 'rtl+', 'joyn', 'wow', 'paramount'])) return 'Streaming & Medien';
    if (has(['icloud', 'google one', 'dropbox', 'cloud', 'microsoft', 'adobe', 'software', 'office'])) return 'Cloud & Software';
    if (has(['telekom', 'vodafone', 'o2', 'telefonica', '1&1', 'congstar', 'mobil', 'dsl', 'internet', 'glasfaser', 'handy'])) return 'Mobilfunk & Internet';
    if (has(['strom', 'gas', 'energie', 'stadtwerke', 'miete', 'wasser'])) return 'Energie & Wohnen';
    if (has(['fitness', 'gym', 'sport', 'studio', 'mcfit', 'urban sports'])) return 'Fitness & Gesundheit';
    if (has(['versicherung', 'allianz', 'huk', 'ergo', 'axa', 'debeka'])) return 'Versicherungen';
    if (has(['zeitung', 'zeitschrift', 'verlag', 'spiegel', 'zeit', 'magazin', 'audible', 'kindle'])) return 'Presse & Wissen';
    if (has(['bahn', 'deutschlandticket', 'carsharing', 'share now', 'tier', 'leasing'])) return 'Mobilität';
    return 'Verträge & Abos';
  }

  const uid = () => (crypto.randomUUID ? crypto.randomUUID() : 'id-' + Date.now().toString(36) + Math.random().toString(36).slice(2));

  function newContract(fields = {}) {
    return Object.assign({
      id: uid(), name: '', provider: '', recipientEmail: '', ccEmail: '', category: CATEGORIES[0],
      amount: 0, cycle: 'MONTHLY', previousAmount: null, startDate: null, minTermMonths: 0, renewalMonths: 1,
      noticeValue: 1, noticeUnit: 'MONTHS', cancelAnytime: false, contractNumber: '', rarelyUsed: false,
      sourceTag: 'Von Hand', status: 'ACTIVE', sentDate: null, confirmedDate: null, note: ''
    }, fields);
  }

  const months = c => CYCLES[c.cycle]?.months || 1;
  const monthly = c => (c.amount || 0) / months(c);
  const annual = c => monthly(c) * 12;
  const hasPriceIncrease = c => c.previousAmount != null && c.amount > c.previousAmount + 0.005;
  const priceIncreaseMonthly = c => hasPriceIncrease(c) ? (c.amount - c.previousAmount) / months(c) : 0;
  const isRunning = c => c.status === 'ACTIVE' || c.status === 'SENT';
  const hasTermData = c => c.cancelAnytime || !!c.startDate;
  const monthsText = m => m === 1 ? '1 Monat' : `${m} Monate`;

  // ---------- Fristen ----------
  function subtractNotice(d, c) {
    const v = Math.max(0, c.noticeValue | 0);
    return c.noticeUnit === 'DAYS' ? plusDays(d, -v) : c.noticeUnit === 'WEEKS' ? plusDays(d, -7 * v) : plusMonths(d, -v);
  }
  function addNotice(d, c) {
    const v = Math.max(0, c.noticeValue | 0);
    const r = c.noticeUnit === 'DAYS' ? plusDays(d, v) : c.noticeUnit === 'WEEKS' ? plusDays(d, 7 * v) : plusMonths(d, v);
    return r === d ? plusDays(d, 1) : r;
  }
  const lastNotice = (boundary, c) => plusDays(subtractNotice(boundary, c), -1);

  /** { lastNoticeDate, termEnd, daysLeft, renewalMonths, anytime } oder null, wenn Daten fehlen */
  function deadline(c, today = todayIso()) {
    if (c.cancelAnytime) {
      return { lastNoticeDate: today, termEnd: plusDays(addNotice(today, c), -1), daysLeft: 0, renewalMonths: 0, anytime: true };
    }
    if (!c.startDate) return null;
    const minTerm = Math.max(0, c.minTermMonths | 0), ren = Math.max(1, c.renewalMonths | 0);
    let k = 0, boundary = plusMonths(c.startDate, minTerm);
    while (lastNotice(boundary, c) < today && k < 1200) { k++; boundary = plusMonths(c.startDate, minTerm + k * ren); }
    const last = lastNotice(boundary, c);
    return { lastNoticeDate: last, termEnd: plusDays(boundary, -1), daysLeft: daysBetween(today, last), renewalMonths: ren, anytime: false };
  }

  function deadlineText(c, d) {
    if (c.status === 'CONFIRMED') return 'Gekündigt' + (c.confirmedDate ? ` am ${fmtDate(c.confirmedDate)}` : '');
    if (c.status === 'SENT') return 'Kündigung verschickt' + (c.sentDate ? ` am ${fmtDate(c.sentDate)}` : '');
    if (c.status === 'KEPT') return 'Bewusst behalten';
    if (!d) return 'Frist unbekannt – Laufzeit ergänzen';
    if (d.anytime) return 'Jederzeit kündbar' + (c.noticeValue > 0 ? ` (Frist ${c.noticeValue} ${UNITS[c.noticeUnit]})` : '');
    if (d.daysLeft === 0) return 'Heute letzter Kündigungstag!';
    if (d.daysLeft === 1) return 'Morgen letzter Kündigungstag';
    return `Kündigen bis ${fmtDate(d.lastNoticeDate)} (in ${d.daysLeft} Tagen)`;
  }

  /** 'crit' | 'warn' | 'ok' | 'muted' für die Farbe */
  function deadlineLevel(c, d) {
    if (c.status !== 'ACTIVE' || !d) return 'muted';
    if (d.anytime) return 'ok';
    if (d.daysLeft <= 14) return 'crit';
    if (d.daysLeft <= 45) return 'warn';
    return 'ok';
  }

  // ---------- Radar ----------
  const CONFIRMATION_WAIT_DAYS = 14;
  const RANK = { CRITICAL: 0, WARNING: 1, INFO: 2 };

  function alerts(contracts, today, leadDays) {
    const out = [];
    for (const c of contracts) {
      if (c.status === 'ACTIVE') {
        const reasons = []; let sev = null, title = null;
        const raise = s => { if (!sev || RANK[s] < RANK[sev]) sev = s; };
        const d = deadline(c, today);
        if (d && !d.anytime && d.daysLeft <= leadDays) {
          const when = d.daysLeft === 0 ? 'heute' : d.daysLeft === 1 ? 'morgen' : `in ${d.daysLeft} Tagen`;
          title = `Kündigungsfrist endet ${when}`;
          reasons.push(`Spätestens am ${fmtDate(d.lastNoticeDate)} kündigen, sonst verlängert sich der Vertrag um ${monthsText(d.renewalMonths)} (${eur(monthly(c) * d.renewalMonths)}).`);
          raise(d.daysLeft <= 14 ? 'CRITICAL' : 'WARNING');
        }
        if (hasPriceIncrease(c)) {
          reasons.push(`Preis gestiegen: ${eur(c.previousAmount)} → ${eur(c.amount)} pro ${CYCLES[c.cycle].short} (+${eur(priceIncreaseMonthly(c) * 12)} im Jahr).`);
          if (!title) title = `Preissprung +${eur(priceIncreaseMonthly(c))} im Monat`;
          raise('WARNING');
        }
        if (c.rarelyUsed) {
          reasons.push(`Von dir als kaum genutzt markiert – kostet ${eur(annual(c))} im Jahr.`);
          if (!title) title = 'Kaum genutzt';
          raise('INFO');
        }
        if (sev) out.push({ contract: c, severity: sev, title, reasons, deadline: d, awaiting: false });
      } else if (c.status === 'SENT' && c.sentDate) {
        const waited = daysBetween(c.sentDate, today);
        if (waited >= CONFIRMATION_WAIT_DAYS) {
          out.push({
            contract: c, severity: 'WARNING', title: `Seit ${waited} Tagen keine Bestätigung`, deadline: null, awaiting: true,
            reasons: [`Kündigung verschickt am ${fmtDate(c.sentDate)}. Ohne schriftliche Bestätigung lieber nachhaken – am besten per Einschreiben.`]
          });
        }
      }
    }
    return out.sort((a, b) => RANK[a.severity] - RANK[b.severity] || (a.deadline?.daysLeft ?? 1e9) - (b.deadline?.daysLeft ?? 1e9));
  }

  function hints(contracts) {
    const active = contracts.filter(c => c.status === 'ACTIVE');
    const out = [];
    const groups = {};
    active.filter(c => DUPLICATE_PRONE.includes(c.category)).forEach(c => (groups[c.category] ||= []).push(c));
    for (const [cat, list] of Object.entries(groups)) {
      if (list.length < 2) continue;
      const cheapest = Math.min(...list.map(monthly));
      out.push({
        id: 'dup-' + list.map(c => c.id).sort().join('-'), category: 'Doppelte Dienste', monthlyAmount: cheapest,
        title: `${list.length} Verträge in „${cat}“`, contractIds: list.map(c => c.id),
        description: `${list.map(c => c.name).join(', ')}. Brauchst du wirklich alle gleichzeitig? Schon einer weniger spart mindestens ${eur(cheapest * 12)} im Jahr.`
      });
    }
    active.filter(hasPriceIncrease).forEach(c => out.push({
      id: `price-${c.id}-${c.amount}`, category: 'Preiserhöhung', monthlyAmount: priceIncreaseMonthly(c), contractIds: [c.id],
      title: `${c.name} ist teurer geworden`,
      description: 'Bei Preiserhöhungen hast du oft ein Sonderkündigungsrecht. Prüf die Mitteilung des Anbieters oder frag nach dem alten Preis.'
    }));
    active.filter(c => c.rarelyUsed).forEach(c => out.push({
      id: `rare-${c.id}`, category: 'Kaum genutzt', monthlyAmount: monthly(c), contractIds: [c.id],
      title: `${c.name} wird kaum genutzt`,
      description: `Kündigen spart ${eur(annual(c))} im Jahr. Viele Dienste kannst du später wieder abschließen, wenn du sie brauchst.`
    }));
    const unknown = active.filter(c => !hasTermData(c));
    if (unknown.length) out.push({
      id: 'terms-' + unknown.map(c => c.id).sort().join('-'), category: 'Daten ergänzen', monthlyAmount: 0, contractIds: unknown.map(c => c.id),
      title: `${unknown.length} ${unknown.length === 1 ? 'Vertrag' : 'Verträge'} ohne Laufzeitdaten`,
      description: `${unknown.map(c => c.name).join(', ')}. Ohne Vertragsbeginn und Kündigungsfrist kann der Radar keine Frist berechnen.`
    });
    return out.sort((a, b) => b.monthlyAmount - a.monthlyAmount);
  }

  // ---------- Kündigungsschreiben ----------
  function cancelSubject(c) {
    return `Kündigung: ${c.name}` + (c.contractNumber ? ` – Nr. ${c.contractNumber}` : '');
  }
  function cancelBody(c, s, today = todayIso()) {
    const name = s.senderName || '[Dein Name]', addr = s.senderAddress || '[Deine Anschrift]';
    const d = deadline(c, today);
    const when = d ? `fristgerecht zum ${fmtDate(d.termEnd)}, hilfsweise zum nächstmöglichen Zeitpunkt` : 'fristgerecht zum nächstmöglichen Zeitpunkt';
    const lines = [name, addr];
    if (s.senderEmail) lines.push(s.senderEmail);
    lines.push('', c.provider || c.name, '', fmtDate(today), '', cancelSubject(c), '', 'Sehr geehrte Damen und Herren,', '',
      `hiermit kündige ich meinen Vertrag „${c.name}“ ${when}.`);
    if (c.contractNumber) lines.push('', `Vertrags-/Kundennummer: ${c.contractNumber}`);
    lines.push('', `Bitte bestätigen Sie mir den Eingang der Kündigung und das genaue Vertragsende schriftlich an ${s.senderEmail || 'die Absenderadresse dieser E-Mail'}.`,
      'Eine bereits erteilte Einzugsermächtigung (SEPA-Lastschriftmandat) widerrufe ich zum Vertragsende.',
      'Der Nutzung meiner Daten zu Werbezwecken widerspreche ich.', '', 'Mit freundlichen Grüßen', '', name);
    return lines.join('\n');
  }

  // ---------- Kontoauszug (CSV) ----------
  const DATE_KEYS = ['buchungstag', 'buchungsdatum', 'buchung', 'datum', 'date', 'valuta', 'wertstellung'];
  const AMOUNT_KEYS = ['betrag', 'amount', 'umsatz'], AMOUNT_EX = ['saldo', 'ursprung', 'fremdwährung', 'original'];
  const NAME_KEYS = ['zahlungsempfänger', 'empfänger', 'beguenstigter', 'begünstigter', 'auftraggeber', 'zahlungspflichtiger', 'name', 'payee', 'gegenpartei', 'partner'];
  const NAME_EX = ['iban', 'bic', 'kontonummer', 'bankleitzahl', 'blz', 'konto'];
  const PURPOSE_KEYS = ['verwendungszweck', 'buchungstext', 'purpose', 'beschreibung', 'reference'];

  function decodeBytes(buf) {
    let text = new TextDecoder('utf-8').decode(buf);
    if (text.includes('\uFFFD')) text = new TextDecoder('windows-1252').decode(buf);
    return text.replace(/^\uFEFF/, '');
  }

  function splitCsv(line, delim) {
    const out = []; let cur = '', q = false;
    for (let i = 0; i < line.length; i++) {
      const ch = line[i];
      if (ch === '"' && q && line[i + 1] === '"') { cur += '"'; i++; }
      else if (ch === '"') q = !q;
      else if (ch === delim && !q) { out.push(cur); cur = ''; }
      else cur += ch;
    }
    out.push(cur);
    return out;
  }
  function findCol(headers, keys, ex = []) {
    for (const k of keys) {
      const i = headers.findIndex(h => h.includes(k) && !ex.some(e => h.includes(e)));
      if (i >= 0) return i;
    }
    return -1;
  }

  function parseStatement(text) {
    const lines = text.split(/\r?\n/).filter(l => l.trim());
    if (!lines.length) throw new Error('Die Datei ist leer.');
    const sample = lines.slice(0, 30);
    const delim = [';', ',', '\t'].map(d => [d, sample.reduce((n, l) => n + l.split(d).length - 1, 0)]).sort((a, b) => b[1] - a[1])[0][0];
    const rows = lines.map(l => splitCsv(l, delim));
    let hi = -1, dc, ac, nc, pc;
    for (let i = 0; i < Math.min(rows.length, 41); i++) {
      const h = rows[i].map(x => x.trim().toLowerCase());
      const d = findCol(h, DATE_KEYS), a = findCol(h, AMOUNT_KEYS, AMOUNT_EX), n = findCol(h, NAME_KEYS, NAME_EX);
      if (d >= 0 && a >= 0 && n >= 0) { hi = i; dc = d; ac = a; nc = n; pc = findCol(h, PURPOSE_KEYS); break; }
    }
    if (hi < 0) throw new Error('Spalten für Datum, Betrag und Empfänger nicht gefunden. Exportiere den Kontoauszug als CSV aus dem Online-Banking.');
    const tx = [];
    for (const r of rows.slice(hi + 1)) {
      const date = parseDate(r[dc]); const amount = parseAmount(r[ac]);
      if (!date || amount == null) continue;
      const purpose = pc >= 0 ? (r[pc] || '').trim() : '';
      const name = (r[nc] || '').trim() || purpose.slice(0, 40);
      if (name) tx.push({ date, counterparty: name, amount, purpose });
    }
    if (!tx.length) throw new Error('Keine Buchungen in der Datei erkannt.');
    return tx;
  }

  const NOISE = new Set(['gmbh', 'ag', 'se', 'kg', 'co', 'ohg', 'ug', 'ev', 'ltd', 'limited', 'inc', 'llc', 'bv', 'sarl', 'sa', 'sca', 'et', 'cie',
    'europe', 'eu', 'deutschland', 'germany', 'de', 'com', 'www', 'sepa', 'lastschrift', 'online', 'sagt', 'danke',
    'payment', 'payments', 'services', 'service', 'zahlung', 'abbuchung', 'folgelastschrift', 'erstlastschrift']);
  const WALLETS = new Set(['paypal', 'klarna', 'amazon payments']);
  function groupKey(raw) {
    return String(raw).toLowerCase().replace('1&1', 'einsundeins').replace(/[^a-zäöüß ]/g, ' ')
      .split(' ').filter(t => t.length >= 2 && !NOISE.has(t)).slice(0, 2).join(' ');
  }

  function findRecurring(tx, existingNames = []) {
    const out = tx.filter(t => t.amount < 0);
    if (!out.length) return [];
    const end = tx.reduce((m, t) => t.date > m ? t.date : m, tx[0].date);
    const existing = existingNames.map(groupKey).filter(Boolean);
    const groups = {};
    for (const t of out) {
      let k = groupKey(t.counterparty);
      if (WALLETS.has(k) && t.purpose) k = k + ' ' + groupKey(t.purpose);
      if (k) (groups[k] ||= []).push(t);
    }
    const res = [];
    for (const [key, list] of Object.entries(groups)) {
      if (list.length < 2) continue;
      const s = list.slice().sort((a, b) => a.date < b.date ? -1 : 1);
      const gaps = []; for (let i = 1; i < s.length; i++) { const g = daysBetween(s[i - 1].date, s[i].date); if (g > 3) gaps.push(g); }
      if (!gaps.length) continue;
      const median = gaps.slice().sort((a, b) => a - b)[Math.floor(gaps.length / 2)];
      let cycle, lo, hiR;
      if (median >= 25 && median <= 35) [cycle, lo, hiR] = ['MONTHLY', 24, 37];
      else if (median >= 80 && median <= 100) [cycle, lo, hiR] = ['QUARTERLY', 78, 102];
      else if (median >= 170 && median <= 200) [cycle, lo, hiR] = ['HALF_YEARLY', 165, 205];
      else if (median >= 340 && median <= 390) [cycle, lo, hiR] = ['YEARLY', 335, 395];
      else continue;
      if (gaps.filter(g => g >= lo && g <= hiR).length / gaps.length < 0.6) continue;

      const amounts = s.map(t => -t.amount), last = amounts[amounts.length - 1];
      const freq = {}; amounts.forEach(a => { const c = Math.round(a * 100); freq[c] = (freq[c] || 0) + 1; });
      const top = Object.entries(freq).sort((a, b) => b[1] - a[1]).slice(0, 2).map(e => e[0] / 100);
      const topCount = amounts.filter(a => Math.abs(a - top[0]) < 0.005).length;
      const stable = amounts.filter(a => top.some(t => Math.abs(a - t) <= t * 0.05 + 0.01)).length;
      if (topCount < 2 && amounts.length > 2) continue;
      if (stable < amounts.length * 0.7) continue;

      const lastDate = s[s.length - 1].date;
      if (daysBetween(lastDate, end) > hiR * 1.5) continue;
      if (existing.some(e => e === key || key.startsWith(e) || e.startsWith(key))) continue;

      const prevRaw = amounts.slice(0, -1).reverse().find(a => Math.abs(a - last) > 0.005);
      const previous = prevRaw != null && last > prevRaw + 0.005 && last - prevRaw <= prevRaw * 0.6 ? prevRaw : null;
      const lt = s[s.length - 1];
      const name = (key.includes(' ') && WALLETS.has(groupKey(lt.counterparty)) ? (lt.purpose.slice(0, 40) || lt.counterparty) : lt.counterparty).trim().slice(0, 50);
      res.push({
        id: key, name, amount: last, previousAmount: previous, cycle, firstDate: s[0].date, lastDate, occurrences: s.length,
        category: guessCategory(name + ' ' + lt.purpose)
      });
    }
    return res.sort((a, b) => b.amount / CYCLES[b.cycle].months - a.amount / CYCLES[a.cycle].months);
  }

  // ---------- Vertrags-Scan (Text → Felder) ----------
  function parseContractText(raw) {
    const lines = raw.split(/\r?\n/).map(l => l.trim()).filter(Boolean);
    const emails = raw.match(/[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}/g) || [];
    const email = emails.sort((a, b) => /kuendigung|kündigung|service|kunden|info/i.test(b) - /kuendigung|kündigung|service|kunden|info/i.test(a))[0] || null;
    const priceRe = /(\d{1,5}(?:\.\d{3})*[,.]\d{2})\s*(?:€|EUR|Euro)/i;
    const ctxRe = /monatlich|mtl|pro monat|beitrag|abschlag|grundgebühr|grundpreis|preis|gebühr|jährlich|pro jahr/i;
    const priceLine = lines.find(l => ctxRe.test(l) && priceRe.test(l));
    const pm = (priceLine || raw).match(priceRe);
    const ctx = (priceLine || raw).toLowerCase();
    const cycle = /vierteljähr|quartal/.test(ctx) ? 'QUARTERLY' : /halbjähr/.test(ctx) ? 'HALF_YEARLY' : /jährlich|pro jahr|jahresbeitrag/.test(ctx) ? 'YEARLY' : 'MONTHLY';
    const notice = raw.match(/K[üu]ndigungsfrist[^\d\n]{0,40}(\d{1,3})\s*(Tagen|Tage|Tag|Wochen|Woche|Monaten|Monate|Monat)/i);
    const term = raw.match(/(?:Mindest(?:vertrags)?laufzeit|Vertragslaufzeit|Laufzeit|Erstlaufzeit)[^\d\n]{0,30}(\d{1,2})\s*Monat/i);
    const start = raw.match(/(?:Vertragsbeginn|Beginn|Startdatum|Mitglied seit|gültig ab|Laufzeitbeginn|ab dem)[^\d\n]{0,20}(\d{1,2}\.\d{1,2}\.\d{2,4})/i);
    const num = raw.match(/(?:Vertragsnummer|Vertrags-Nr\.?|Kundennummer|Kunden-Nr\.?|Mitgliedsnummer|Mitglieds-Nr\.?|Vertragskonto)[:\s#]*([A-Z0-9][A-Z0-9\-/]{3,24})/i);
    const provider = lines.find(l => /\b(GmbH|AG|SE|KG|KGaA|Ltd\.?|UG|Inc\.?)\b|e\.\s?V\./.test(l) && l.length <= 60)
      || lines.find(l => l.length >= 3 && l.length <= 45 && (l.match(/\d/g) || []).length < 4 && !l.includes('@')) || 'Neuer Vertrag';
    const unit = notice ? (/^woche/i.test(notice[2]) ? 'WEEKS' : /^monat/i.test(notice[2]) ? 'MONTHS' : 'DAYS') : null;
    return {
      provider, email, amount: pm ? parseAmount(pm[1]) : null, cycle,
      contractNumber: num ? num[1] : null, startDate: start ? parseDate(start[1]) : null,
      minTermMonths: term ? +term[1] : null, noticeValue: notice ? +notice[1] : null, noticeUnit: unit,
      category: guessCategory(raw)
    };
  }

  // ---------- Kalender (.ics) ----------
  function icsEscape(s) { return String(s).replace(/\\/g, '\\\\').replace(/;/g, '\\;').replace(/,/g, '\\,').replace(/\n/g, '\\n'); }
  function buildIcs(contracts, leadDays, today = todayIso()) {
    const stamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d+/, '');
    const ev = [];
    for (const c of contracts) {
      if (c.status !== 'ACTIVE') continue;
      const d = deadline(c, today);
      if (!d || d.anytime) continue;
      const day = d.lastNoticeDate.replace(/-/g, ''), next = plusDays(d.lastNoticeDate, 1).replace(/-/g, '');
      const desc = [`Letzter sicherer Tag, um ${c.name} zu kündigen.`, `Sonst verlängert sich der Vertrag um ${monthsText(d.renewalMonths)}.`,
        c.provider && `Anbieter: ${c.provider}`, c.contractNumber && `Vertragsnummer: ${c.contractNumber}`,
        c.recipientEmail && `Kündigung an: ${c.recipientEmail}`, `Kosten: ${eur(c.amount)} ${CYCLES[c.cycle].label}`].filter(Boolean).join('\n');
      const alarm = (trigger, text) => ['BEGIN:VALARM', 'ACTION:DISPLAY', `DESCRIPTION:${icsEscape(text)}`, `TRIGGER:${trigger}`, 'END:VALARM'];
      ev.push(['BEGIN:VEVENT', `UID:${c.id}-${day}@kontoradar`, `DTSTAMP:${stamp}`, `DTSTART;VALUE=DATE:${day}`, `DTEND;VALUE=DATE:${next}`,
        `SUMMARY:${icsEscape('Kündigen: ' + c.name)}`, `DESCRIPTION:${icsEscape(desc)}`, 'TRANSP:TRANSPARENT',
        ...alarm(`-P${Math.max(0, leadDays - 1)}DT15H`, `In ${leadDays} Tagen Kündigungsfrist: ${c.name}`),
        ...alarm('-P2DT15H', `In 3 Tagen Kündigungsfrist: ${c.name}`),
        ...alarm('-PT15H', `Morgen letzter Tag zum Kündigen: ${c.name}`),
        'END:VEVENT'].join('\r\n'));
    }
    return { count: ev.length, text: ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//KontoRadar//DE', 'CALSCALE:GREGORIAN', ...ev, 'END:VCALENDAR'].join('\r\n') + '\r\n' };
  }

  // ---------- Speichern & Sicherung (gleiches Format wie Android) ----------
  const DEFAULT_SETTINGS = { senderName: '', senderAddress: '', senderEmail: '', hourlyRateEuro: 20, reminderLeadDays: 14, remindersEnabled: true, askedNotificationPermission: false, lastBackupDate: null };

  function normalizeContract(o) {
    if (!o || typeof o.id !== 'string' || typeof o.name !== 'string') return null;
    const c = newContract();
    for (const k of Object.keys(c)) if (o[k] !== undefined) c[k] = o[k];
    c.id = o.id;
    if (!CYCLES[c.cycle]) c.cycle = 'MONTHLY';
    if (!UNITS[c.noticeUnit]) c.noticeUnit = 'MONTHS';
    if (!STATUS[c.status]) c.status = 'ACTIVE';
    c.amount = Number(c.amount) || 0;
    c.previousAmount = c.previousAmount == null || isNaN(c.previousAmount) ? null : Number(c.previousAmount);
    for (const k of ['startDate', 'sentDate', 'confirmedDate']) c[k] = c[k] ? parseDate(c[k]) : null;
    for (const k of ['minTermMonths', 'renewalMonths', 'noticeValue']) c[k] = Number(c[k]) | 0;
    return c;
  }
  function normalizeMail(o) {
    if (!o || typeof o.id !== 'string') return null;
    return {
      id: o.id, contractId: o.contractId ?? null, contractName: o.contractName || '', toAddress: o.toAddress || '', ccAddress: o.ccAddress || '',
      subject: o.subject || '', body: o.body || '', folder: o.folder === 'CONFIRMATIONS' ? 'CONFIRMATIONS' : 'SENT',
      date: parseDate(o.date) || todayIso(), deliveryMode: o.deliveryMode || ''
    };
  }
  function fromJson(o) {
    if (!o || !Array.isArray(o.contracts)) throw new Error('Das ist keine KontoRadar-Sicherung.');
    if (o.app && o.app !== 'KontoRadar') throw new Error('Das ist keine KontoRadar-Sicherung.');
    const s = Object.assign({}, DEFAULT_SETTINGS, o.settings || {});
    s.lastBackupDate = s.lastBackupDate ? parseDate(s.lastBackupDate) : null;
    return {
      contracts: o.contracts.map(normalizeContract).filter(Boolean),
      emails: (o.emails || []).map(normalizeMail).filter(Boolean),
      settings: s,
      dismissedHints: Array.isArray(o.dismissedHints) ? o.dismissedHints.filter(x => typeof x === 'string') : []
    };
  }
  function toJson(state, extra = {}) {
    return Object.assign({ version: 2 }, extra, {
      contracts: state.contracts, emails: state.emails, settings: state.settings, dismissedHints: state.dismissedHints
    });
  }

  // ---------- Beispieldaten ----------
  function samples(today = todayIso()) {
    const startFor = (days, term, nM = 0, nW = 0) => plusMonths(plusDays(plusMonths(plusDays(today, days + 1), nM), 7 * nW), -term);
    const T = 'Beispiel';
    return [
      newContract({ name: 'UrbanFit Studio', provider: 'UrbanFit Fitness GmbH', recipientEmail: 'kuendigung@urbanfit.example', category: 'Fitness & Gesundheit', amount: 44.90, startDate: startFor(18, 12, 1), minTermMonths: 12, renewalMonths: 12, noticeValue: 1, contractNumber: 'UF-2025-88412', sourceTag: T }),
      newContract({ name: 'CloudDrive Pro 2 TB', provider: 'CloudDrive Europe Ltd.', recipientEmail: 'support@clouddrive.example', category: 'Cloud & Software', amount: 14.99, previousAmount: 9.99, cancelAnytime: true, noticeValue: 0, noticeUnit: 'DAYS', contractNumber: 'CD-992014', sourceTag: T }),
      newContract({ name: 'StreamFlix Ultra', provider: 'StreamFlix Entertainment GmbH', recipientEmail: 'widerruf@streamflix.example', category: 'Streaming & Medien', amount: 19.99, previousAmount: 15.99, cancelAnytime: true, noticeValue: 0, noticeUnit: 'DAYS', rarelyUsed: true, sourceTag: T }),
      newContract({ name: 'KinoPlus', provider: 'KinoPlus Media AG', recipientEmail: 'service@kinoplus.example', category: 'Streaming & Medien', amount: 8.99, cancelAnytime: true, noticeValue: 1, sourceTag: T }),
      newContract({ name: 'Mobilfunk Tarif L', provider: 'ConnectMobile AG', recipientEmail: 'kuendigung@connectmobile.example', category: 'Mobilfunk & Internet', amount: 39.99, startDate: startFor(42, 24, 1), minTermMonths: 24, renewalMonths: 1, noticeValue: 1, contractNumber: 'CM-7731002', sourceTag: T }),
      newContract({ name: 'Tageszeitung Digital', provider: 'Medienhaus Südwest GmbH', recipientEmail: 'abo-service@medienhaus.example', category: 'Presse & Wissen', amount: 24.90, startDate: startFor(11, 12, 0, 6), minTermMonths: 12, renewalMonths: 12, noticeValue: 6, noticeUnit: 'WEEKS', rarelyUsed: true, contractNumber: 'MZ-30198', sourceTag: T })
    ];
  }

  const api = {
    todayIso, plusDays, plusMonths, daysBetween, fmtDate, parseDate, parseAmount, eur,
    CYCLES, UNITS, STATUS, CATEGORIES, guessCategory, newContract, uid,
    monthly, annual, hasPriceIncrease, priceIncreaseMonthly, isRunning, hasTermData, monthsText,
    deadline, deadlineText, deadlineLevel, alerts, hints, CONFIRMATION_WAIT_DAYS,
    cancelSubject, cancelBody, decodeBytes, parseStatement, findRecurring, parseContractText, buildIcs,
    DEFAULT_SETTINGS, fromJson, toJson, samples
  };
  if (typeof module !== 'undefined' && module.exports) module.exports = api;
  else root.KR = api;
})(typeof window !== 'undefined' ? window : globalThis);
