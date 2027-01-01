// فحص ترحيل السيرفر (١/١) — بيشغّل `rolloverServer()` الحقيقي من السكريبت على
// فايرستور مزيّف بيفهم REST: runQuery، وPATCH بشرط updateTime، وPOST إنشاء.
//
// قبل ما يتفتح على الأجهزة لازم يثبت: (١) الترحيل بيحصل مرة واحدة في اليوم،
// (٢) بعد وقفة طويلة بيلحق في دورة واحدة، (٣) الكتابة قارن-ثم-اكتب (409 مابتكتبش
// فوق جهاز)، (٤) بيحط سطر في سجل الأحداث، (٥) الفشل مايقفلش اليوم.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const SRC = readFileSync(new URL('./telegram-alerts.gs', import.meta.url), 'utf8');
const BASE = 'https://firestore.googleapis.com/v1/projects/clinic-app-8a117/databases/(default)/documents';
const CLINIC = 'clinics/main2';

// ---------------------------------------------------------------- فايرستور مزيّف
class FakeFS {
  constructor() { this.docs = new Map(); this.seq = 0; this.audit = []; this.patches = []; this.now = '2027-01-01T00:05:00.000Z'; }
  put(path, fields) {
    this.seq++;
    this.docs.set(path, { fields: fields, updateTime: '2027-01-01T00:00:0' + (this.seq % 10) + '.000Z' });
    return path;
  }
  get(path) { return this.docs.get(path) || null; }
  doc(name, d) { return { name: BASE + '/' + name, fields: d.fields, updateTime: d.updateTime }; }

  fetch(url, opts) {
    const method = (opts && opts.method ? opts.method : 'get').toLowerCase();
    const body = opts && opts.payload ? JSON.parse(opts.payload) : null;
    const rel = url.replace(BASE + '/', '');

    if (method === 'get') {
      const [path, query] = rel.split('?');
      const params = new URLSearchParams(query || '');
      // قراية مجموعة (fsList_): كل مستندات المسار
      if (params.get('pageSize')) {
        const docs = [];
        for (const [k, d] of this.docs) {
          if (k.startsWith(path + '/') && k.slice(path.length + 1).indexOf('/') < 0) docs.push(this.doc(k, d));
        }
        // فايرستور بيرجّع 200 من غير `documents` لما المجموعة فاضية — مش 404
        return { code: 200, text: JSON.stringify(docs.length ? { documents: docs } : {}) };
      }
      const d = this.get(path);
      if (!d) return { code: 404, text: '{"error":{"status":"NOT_FOUND"}}' };
      return { code: 200, text: JSON.stringify(this.doc(path, d)) };
    }

    if (rel.endsWith(':runQuery')) {
      const q = body.structuredQuery;
      const coll = q.from[0].collectionId;
      const want = q.where.fieldFilter.value;
      const rows = [];
      for (const [path, d] of this.docs) {
        if (!path.startsWith(CLINIC + '/' + coll + '/')) continue;
        const f = d.fields[q.where.fieldFilter.field.fieldPath];
        if (!f || f.stringValue !== want.stringValue) continue;
        rows.push({ document: this.doc(path, d) });
      }
      return { code: 200, text: JSON.stringify(rows.slice(0, q.limit || 50)) };
    }

    if (method === 'patch') {
      const [path, query] = rel.split('?');
      const params = new URLSearchParams(query || '');
      const cur = this.get(path);
      if (!cur) return { code: 404, text: '{"error":{"status":"NOT_FOUND"}}' };
      const want = params.get('currentDocument.updateTime');
      if (want && want !== cur.updateTime) {
        this.patches.push({ path, code: 409 });
        return { code: 409, text: '{"error":{"status":"FAILED_PRECONDITION"}}' };
      }
      const mask = params.getAll('updateMask.fieldPaths');
      mask.forEach(k => { cur.fields[k] = body.fields[k]; });
      this.seq++;
      cur.updateTime = '2027-01-01T00:0' + (this.seq % 9) + ':30.000Z';
      this.patches.push({ path, code: 200, fields: mask });
      return { code: 200, text: JSON.stringify(this.doc(path, cur)) };
    }

    if (method === 'post') {
      const [coll, query] = rel.split('?');
      const params = new URLSearchParams(query || '');
      const id = params.get('documentId') || ('gen' + (++this.seq));
      const path = coll + '/' + id;
      this.docs.set(path, { fields: body.fields, updateTime: '2027-01-01T00:0' + (this.seq % 9) + ':45.000Z' });
      if (coll === CLINIC + '/audit') this.audit.push(body.fields);
      return { code: 200, text: JSON.stringify(this.doc(path, this.get(path))) };
    }
    return { code: 400, text: '{"error":"bad"}' };
  }
}

function load(fs, today = '2027-01-01') {
  const ctx = vm.createContext({
    console,
    Logger: { log: () => {} },
    PropertiesService: { getScriptProperties: () => ({ getProperty: () => '', setProperty: () => {}, deleteProperty: () => {} }) },
    ScriptApp: { getOAuthToken: () => 'tok', getProjectTriggers: () => [], newTrigger: () => ({ timeBased: () => ({ everyMinutes: () => ({ create: () => {} }) }) }) },
    Utilities: { formatDate: (d, tz) => (tz === 'UTC' ? new Date(d).toISOString().slice(0, 10) : today), getUuid: () => 'uuid' },
    UrlFetchApp: {
      fetch: (url, opts) => {
        const r = fs.fetch(url, opts);
        return { getResponseCode: () => r.code, getContentText: () => r.text };
      }
    },
    Date, Math, JSON, String, Number, Object, Array, RegExp, Error, isNaN, parseInt, parseFloat, encodeURIComponent
  });
  ctx.globalThis = ctx;
  vm.runInContext(SRC, ctx, { filename: 'telegram-alerts.gs' });
  return ctx;
}

let bad = 0;
const check = (ok, name, extra) => { if (!ok) bad++; console.log((ok ? 'PASS' : 'FAIL') + ' · ' + name + (extra ? ' · ' + extra : '')); };
const S = (v) => ({ stringValue: String(v) });
const I = (v) => ({ integerValue: String(v) });
const B = (v) => ({ booleanValue: v });

// ---------------------------------------------------------------- ١) السيرفر شغال
{
  const fs = new FakeFS();
  fs.put(CLINIC + '/bookings/b1', { status: S('booked'), date: S('2026-12-31'), price: { doubleValue: 300 }, rollCount: I(0), patientName: S('سارة') });
  fs.put(CLINIC + '/followups/f1', { date: S('2026-12-31'), done: B(false), cancelled: B(false), rollCount: I(0), patientName: S('سارة') });
  const ctx = load(fs);
  const r1 = vm.runInContext('rolloverServer()', ctx);
  check(r1.moved === 2 && r1.failed === 0, 'دورة واحدة نقلت الحجز والمتابعة', JSON.stringify(r1));
  check(fs.get(CLINIC + '/bookings/b1').fields.date.stringValue === '2027-01-01', 'الحجز بقى النهاردة (تاريخ السيرفر)', fs.get(CLINIC + '/bookings/b1').fields.date.stringValue);
  check(fs.get(CLINIC + '/followups/f1').fields.date.stringValue === '2027-01-01', 'المتابعة خطوة يوم واحد', fs.get(CLINIC + '/followups/f1').fields.date.stringValue);
  check(fs.get(CLINIC + '/bookings/b1').fields.rollCount.integerValue === '1', 'عدّاد النقل اتزوّد مرة', fs.get(CLINIC + '/bookings/b1').fields.rollCount.integerValue);
  check(fs.get(CLINIC + '/rollover/state') && fs.get(CLINIC + '/rollover/state').fields.date.stringValue === '2027-01-01', 'العلامة اتكتبت بتاريخ النهاردة');
  check(fs.audit.length === 1 && fs.audit[0].kind.stringValue === 'rollover_server', 'سطر في سجل الأحداث', fs.audit.map(a => a.kind.stringValue).join(','));
  // مرة تانية في نفس اليوم: مفيش شغل
  const r2 = vm.runInContext('rolloverServer()', ctx);
  check(r2.skipped === true && r2.moved === 0, 'الدورة التانية في نفس اليوم بتخرج من العلامة', JSON.stringify(r2));
}

// ---------------------------------------------------------------- ٢) السيرفر متأخر أسبوع
{
  const fs = new FakeFS();
  fs.put(CLINIC + '/bookings/b2', { status: S('booked'), date: S('2026-12-25'), price: { doubleValue: 300 }, rollCount: I(0) });
  fs.put(CLINIC + '/followups/f2', { date: S('2026-12-25'), done: B(false), cancelled: B(false), rollCount: I(0) });
  const ctx = load(fs);
  vm.runInContext('rolloverServer()', ctx);
  check(fs.get(CLINIC + '/bookings/b2').fields.date.stringValue === '2027-01-01', 'بعد وقفة أسبوع: الحجز اتلحق للنهاردة في دورة واحدة', fs.get(CLINIC + '/bookings/b2').fields.date.stringValue);
  check(fs.get(CLINIC + '/followups/f2').fields.date.stringValue === '2026-12-26', 'والمتابعة خطوة واحدة بس (قراره: يوم في اليوم)', fs.get(CLINIC + '/followups/f2').fields.date.stringValue);
}

// ---------------------------------------------------------------- ٣) جهاز كتب في نفس اللحظة
{
  const fs = new FakeFS();
  fs.put(CLINIC + '/bookings/b3', { status: S('booked'), date: S('2026-12-31'), price: { doubleValue: 300 }, rollCount: I(0) });
  const ctx = load(fs);
  // الجهاز يعدّل المستند بعد ما السكريبت قراه وقبل ما يكتب
  const original = fs.fetch;
  fs.fetch = function (url, opts) {
    const r = original.call(this, url, opts);
    if (url.indexOf(':runQuery') >= 0) {
      const d = this.get(CLINIC + '/bookings/b3');
      d.updateTime = '2027-01-01T00:00:59.000Z'; // جهاز كتب
    }
    return r;
  };
  const r = vm.runInContext('rolloverServer()', ctx);
  check(r.moved === 0 && r.failed === 0, 'الكتابة اترفضت (409) ومافيش كتابة فوق جهاز', JSON.stringify(r));
  check(fs.get(CLINIC + '/bookings/b3').fields.date.stringValue === '2026-12-31', 'تاريخ الحجز زي ما الجهاز سيبه', fs.get(CLINIC + '/bookings/b3').fields.date.stringValue);
  check(!fs.get(CLINIC + '/rollover/state'), 'والعلامة ماتكتبتش — الدورة الجاية تعيد');
}

// ---------------------------------------------------------------- ٤) حجز معلّم مايتنقلش
{
  const fs = new FakeFS();
  fs.put(CLINIC + '/bookings/b4', { status: S('done'), date: S('2026-12-31'), price: { doubleValue: 300 }, rollCount: I(0) });
  fs.put(CLINIC + '/followups/f4', { date: S('2026-12-31'), done: B(true), cancelled: B(false), rollCount: I(0) });
  const ctx = load(fs);
  const r = vm.runInContext('rolloverServer()', ctx);
  check(r.moved === 0, 'الحجز اللي خلص والمتابعة اللي تمت مابيتنقلوش', JSON.stringify(r));
  check(fs.get(CLINIC + '/bookings/b4').fields.date.stringValue === '2026-12-31', 'تاريخهم زي ما هو');
}

console.log(bad ? '\n' + bad + ' FAIL' : '\nكل الفحوصات PASS');
process.exit(bad ? 1 : 0);
