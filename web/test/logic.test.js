// Ausführen mit: node web/test/logic.test.js
const KR = require('../logic.js');
const assert = require('assert');
let n = 0;
const t = (name, fn) => { fn(); n++; console.log('OK  ', name); };
const today = '2026-12-15';
const gym = KR.newContract({ name: 'Gym', amount: 30, startDate: '2026-01-01', minTermMonths: 12, renewalMonths: 12, noticeValue: 1 });

t('verpasste Frist rollt in nächste Laufzeit', () => {
  const d = KR.deadline(gym, today);
  assert.equal(d.lastNoticeDate, '2027-11-30'); assert.equal(d.termEnd, '2027-12-31');
});
t('monatliche Verlängerung', () => assert.equal(KR.deadline({ ...gym, renewalMonths: 1 }, today).lastNoticeDate, '2026-12-31'));
t('Wochenfrist', () => assert.equal(KR.deadline({ ...gym, startDate: '2025-03-01', minTermMonths: 24, noticeValue: 6, noticeUnit: 'WEEKS' }, today).lastNoticeDate, '2027-01-17'));
t('Monatsende bleibt stabil', () => assert.equal(KR.plusMonths('2026-01-31', 1), '2026-02-28'));
t('ohne Startdatum unbekannt', () => assert.equal(KR.deadline({ ...gym, startDate: null }, today), null));
t('Beträge', () => {
  assert.equal(KR.parseAmount('-1.234,56 €'), -1234.56); assert.equal(KR.parseAmount('29,90-'), -29.9); assert.equal(KR.parseAmount('12.99'), 12.99);
  assert.equal(KR.parseAmount('abc'), null);
});
t('Datumsformate', () => {
  assert.equal(KR.parseDate('05.11.26'), '2026-11-05'); assert.equal(KR.parseDate('2026-11-05'), '2026-11-05'); assert.equal(KR.parseDate('31.02.2026'), null);
});
t('Beispiel-Fristen wie in der Android-App', () => {
  const s = KR.samples(today);
  const days = Object.fromEntries(s.map(c => [c.name, KR.deadline(c, today)?.daysLeft]));
  assert.equal(days['UrbanFit Studio'], 18); assert.equal(days['Mobilfunk Tarif L'], 42); assert.equal(days['Tageszeitung Digital'], 11);
  const a = KR.alerts(s, today, 14);
  assert.deepEqual(a.map(x => x.contract.name), ['Tageszeitung Digital', 'CloudDrive Pro 2 TB', 'StreamFlix Ultra']);
  assert.equal(KR.hints(s).length, 5);
});
t('CSV: Abos ja, Einkäufe nein, Preissprung erkannt', () => {
  let csv = 'Buchungstag;Beguenstigter/Zahlungspflichtiger;Verwendungszweck;Betrag\n';
  for (let m = 1; m <= 6; m++) {
    const mm = String(m).padStart(2, '0');
    csv += `03.${mm}.26;McFit GmbH;Beitrag;-24,90\n15.${mm}.26;Spotify AB;Premium;${m < 4 ? '-10,99' : '-11,99'}\n${String(7 + m).padStart(2, '0')}.${mm}.26;REWE Markt;Einkauf;-${30 + m * 7},10\n28.${mm}.26;Arbeitgeber;Gehalt;2.100,00\n`;
  }
  const rec = KR.findRecurring(KR.parseStatement(csv), []);
  assert.deepEqual(rec.map(r => r.name).sort(), ['McFit GmbH', 'Spotify AB']);
  assert.equal(rec.find(r => r.name === 'Spotify AB').previousAmount, 10.99);
  assert.equal(KR.findRecurring(KR.parseStatement(csv), ['McFit Studio']).length, 1);
});
t('CSV: DKB mit Vorspann und Komma', () => {
  const dkb = '"Girokonto","DE12"\n"Kontostand vom 01.07.2026:","1.000,00 €"\n\n"Buchungsdatum","Wertstellung","Status","Zahlungspflichtige*r","Zahlungsempfänger*in","Verwendungszweck","Umsatztyp","IBAN","Betrag (€)"\n' +
    [1, 2, 3, 4].map(i => `"0${i}.0${i}.26","x","Gebucht","Ich","Netflix International B.V.","Netflix","Ausgang","NL1","-13,99"`).join('\n');
  const r = KR.findRecurring(KR.parseStatement(dkb), []);
  assert.equal(r.length, 1); assert.equal(r[0].cycle, 'MONTHLY');
});
t('Windows-1252-Datei wird gelesen', () => {
  const bytes = Buffer.from('Buchungstag;Empf\xe4nger;Betrag\n01.01.26;M\xfcller;-5,00\n', 'latin1');
  assert.equal(KR.parseStatement(KR.decodeBytes(bytes))[0].counterparty, 'Müller');
});
t('Scan liest Vertrag, erfindet nichts', () => {
  const d = KR.parseContractText('FitPlus Sportstudios GmbH\nMitgliedsnummer: FP-2025-7781\nVertragsbeginn: 01.04.2025\nMindestlaufzeit 12 Monate\nKündigungsfrist: 3 Monate zum Laufzeitende\nMonatlicher Beitrag 39,90 EUR\nkuendigung@fitplus-example.de');
  assert.equal(d.amount, 39.9); assert.equal(d.noticeValue, 3); assert.equal(d.noticeUnit, 'MONTHS'); assert.equal(d.minTermMonths, 12);
  assert.equal(d.startDate, '2025-04-01'); assert.equal(d.contractNumber, 'FP-2025-7781'); assert.equal(d.email, 'kuendigung@fitplus-example.de');
  assert.ok(d.provider.startsWith('FitPlus'));
  const e = KR.parseContractText('Lorem ipsum'); assert.equal(e.amount, null); assert.equal(e.email, null);
});
t('Sicherung aus der Android-App wird gelesen', () => {
  const android = { version: 2, app: 'KontoRadar', exportedAt: '2026-12-15',
    contracts: [{ id: 'a1', name: 'Gym', provider: 'X', amount: 30, cycle: 'MONTHLY', startDate: '2026-01-01', minTermMonths: 12, renewalMonths: 12, noticeValue: 1, noticeUnit: 'MONTHS', cancelAnytime: false, contractNumber: '', rarelyUsed: false, sourceTag: 'Von Hand', status: 'SENT', sentDate: '2026-12-01', note: '' },
      { id: 'bad' }],
    emails: [{ id: 'm1', contractId: 'a1', contractName: 'Gym', toAddress: 'a@b.de', ccAddress: '', subject: 'S', body: 'B', folder: 'SENT', date: '2026-12-01', deliveryMode: 'Mail-App' }],
    settings: { senderName: 'P', senderAddress: 'A', senderEmail: '', hourlyRateEuro: 25, reminderLeadDays: 30, remindersEnabled: true, askedNotificationPermission: true, lastBackupDate: '2026-12-15' },
    dismissedHints: ['x'] };
  const s = KR.fromJson(JSON.parse(JSON.stringify(android)));
  assert.equal(s.contracts.length, 1); assert.equal(s.contracts[0].status, 'SENT'); assert.equal(s.contracts[0].previousAmount, null);
  assert.equal(s.settings.reminderLeadDays, 30); assert.equal(s.emails[0].folder, 'SENT');
  const back = KR.fromJson(JSON.parse(JSON.stringify(KR.toJson(s, { app: 'KontoRadar' }))));
  assert.deepEqual(back.contracts, s.contracts);
  assert.throws(() => KR.fromJson({ foo: 1 }));
});
t('Kalenderdatei', () => {
  const r = KR.buildIcs(KR.samples(today), 14, today);
  assert.equal(r.count, 3); assert.ok(r.text.includes('TRIGGER:-P13DT15H')); assert.ok(r.text.startsWith('BEGIN:VCALENDAR'));
});
t('Kündigungstext', () => {
  const b = KR.cancelBody(KR.samples(today)[0], { senderName: 'Peter Muster', senderAddress: 'Weg 1' }, today);
  assert.ok(b.includes('fristgerecht zum 02.02.2027')); assert.ok(b.startsWith('Peter Muster'));
});
console.log(`\n${n} Tests bestanden`);
