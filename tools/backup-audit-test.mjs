#!/usr/bin/env node
/**
 * اختبار فحص النسخ الاحتياطي على ملفات حقيقية، من غير Apps Script.
 *
 *   node tools/backup-audit-test.mjs <فولدر فيه نسخ حقيقية> [<فولدر تاني>]
 *
 * بيحمّل `telegram/backup-audit.gs` زي ما هو، ويحط مكان `DriveApp` و`Utilities`
 * و`UrlFetchApp` نسخ مزيفة، ويشغّل الفحص على ملفات حقيقية + حالات مصنوعة
 * (ملف مقطوع، JSON بايظ، مانيفست غلط، فولدرين شغالين، انخفاض في نص التاريخ).
 *
 * **مابيكتبش أي حاجة ومابيبعتش أي رسالة**: `UrlFetchApp` بيتسجل بس.
 */
import fs from 'fs';
import path from 'path';
import vm from 'vm';
import crypto from 'crypto';
import zlib from 'zlib';
import { createRequire } from 'module';

const require = createRequire(import.meta.url);
const gs = fs.readFileSync(new URL('../telegram/backup-audit.gs', import.meta.url).pathname, 'utf8');
const PROPS = { WK_URL: 'https://worker.example/alert', WK_KEY: 'k', TG_TOKEN: 't', TG_CHAT: 'c' };
const H = 3600e3;
let STORE = {};   // Script Properties المزيفة

function mkFile(name, ms, content, desc = '') {
  return {
    getName: () => name,
    getLastUpdated: () => new Date(ms),
    getDescription: () => desc,
    getBlob: () => ({ getDataAsString: () => content })
  };
}

function env(folderSpecs, weekly) {
  const sent = [];
  const folders = folderSpecs.map((spec) => {
    const objs = spec.map((f) => mkFile(f.name, f.ms, f.content, f.desc || ''));
    return {
      getName: () => 'Clinic App Backups',
      getFiles: () => { let i = 0; return { hasNext: () => i < objs.length, next: () => objs[i++] }; }
    };
  });
  const ctx = {
    require,
    console,
    Logger: { log: () => {} },
    Utilities: {
      DigestAlgorithm: { SHA_256: 'SHA_256' },
      Charset: { UTF_8: 'UTF_8' },
      computeDigest: (a, text) => Array.from(new Uint8Array(crypto.createHash('sha256').update(text, 'utf8').digest())),
      base64Decode: (t) => Array.from(Buffer.from(String(t), 'base64')),
      newBlob: (bytes) => ({ getDataAsString: () => zlib.gunzipSync(Buffer.from(bytes)).toString('utf8') }),
      ungzip: (blob) => blob,
      formatDate: () => (weekly ? '6' : '3')
    },
    PropertiesService: {
      getScriptProperties: () => ({
        getProperty: (k) => (k in STORE ? STORE[k] : (PROPS[k] || null)),
        setProperty: (k, v) => { STORE[k] = v; }
      })
    },
    DriveApp: {
      getFoldersByName: () => { let i = 0; return { hasNext: () => i < folders.length, next: () => folders[i++] }; },
      getFolderById: () => folders[0]
    },
    UrlFetchApp: { fetch: (url, o) => { sent.push(o && o.payload ? JSON.parse(o.payload).text : url); return { getResponseCode: () => 200 }; } }
  };
  ctx.globalThis = ctx;
  return { ctx, sent };
}

let fails = 0;
function run(name, folderSpecs, weekly = false) {
  const { ctx, sent } = env(folderSpecs, weekly);
  const box = vm.createContext(ctx);
  vm.runInContext(gs, box);
  const r = vm.runInContext('auditAll_()', box);
  vm.runInContext('baReport_(' + JSON.stringify(r) + ')', box);
  console.log('\n=== ' + name + ' ===');
  if (r.problems.length) r.problems.forEach((p) => console.log('  ✗ ' + p));
  if (r.notes.length) r.notes.forEach((n) => console.log('  · ' + n));
  console.log('  newest=' + r.newest + ' total=' + r.total + ' ageH=' + r.ageHours +
    ' files=' + r.files + ' compared=' + r.compared + ' folders=' + r.folders);
  console.log('  فولدرات: ' + JSON.stringify(r.folderInfo || []));
  console.log('  رسائل: ' + (sent.length ? sent.map((t) => t.split('\n')[0]).join(' | ') : 'مفيش'));
  return r;
}
function expect(name, cond, msg) { if (!cond) { console.log('  !! ' + name + ': ' + msg); fails++; } }

const dir = process.argv[2];
const dir2 = process.argv[3];
if (!dir) {
  console.error('usage: node tools/backup-audit-test.mjs <dir-with-real-backups> [<dir2>]');
  process.exit(2);
}

/** ملفات فولدر حقيقي، الأحدث الأول، وبوقت تعديل صناعي متسلسل كل ١٢ ساعة. */
function realFolder(d, offsetMs = 0) {
  const names = fs.readdirSync(d).filter((n) => /^clinic-backup-[\w.-]+\.json$/.test(n));
  const mtPath = path.join(d, '_mtimes.json');
  const mt = fs.existsSync(mtPath) ? JSON.parse(fs.readFileSync(mtPath, 'utf8')) : {};
  const items = names.map((n) => ({
    name: n,
    ms: mt[n] ? Date.parse(mt[n]) - offsetMs : 0,
    content: fs.readFileSync(path.join(d, n), 'utf8')
  }));
  if (!Object.keys(mt).length) items.forEach((f, i) => { f.ms = Date.now() - offsetMs - i * 12 * H; });
  return items.sort((a, b) => b.ms - a.ms);
}

const A = realFolder(dir);
console.log('ملفات حقيقية: ' + A.length + ' — ' + A.map((f) => f.name).join(', '));

// ١) الواقع: آخر ٨ نسخ حقيقية في فولدر واحد → ٧ مقارنات، والمفروض مفيش مشاكل
// **البيانات الحقيقية فيها انخفاض فعلي** (زيارة ناقصة في تاريخ ٣٠ ديسمبر)، فالتوقع
// مش «مفيش مشاكل» — التوقع إن أي مشكلة تكون انخفاض عدّ في التاريخ، مش عيب في الفحص.
const r1 = run('آخر ٨ نسخ حقيقية (٧ مقارنات)', [A], true);
expect('حقيقي', r1.compared >= 5, 'عدد المقارنات قليل: ' + r1.compared);
expect('حقيقي', r1.problems.every((p) => p.includes('قلّ') || p.includes('فاضية')), 'مشاكل غير متوقعة: ' + r1.problems.join(' / '));
expect('حقيقي', !r1.problems.some((p) => p.includes('أحدث نسخة')), 'أحدث نسخة حقيقية اتقرت غلط');

// ٢) فولدرين شغالين: التاني فيه نسخة حديثة → مشكلة
const B2 = A.slice(0, 1).map((f) => ({ ...f, name: f.name.replace('.json', '-b.json') }));
const r2 = run('فولدرين شغالين', [A, B2]);
expect('فولدرين', r2.problems.some((p) => p.includes('فولدر')), 'مامسكش إن فيه فولدرين شغالين');

// ٣) فولدر قديم (آخر نسخة من ٢٠ يوم) → ملاحظة مش مشكلة
const B3 = A.slice(0, 1).map((f) => ({ ...f, name: f.name.replace('.json', '-old.json'), ms: Date.now() - 20 * 24 * H }));
const r3 = run('فولدر قديم', [A, B3]);
expect('فولدر قديم', !r3.problems.some((p) => p.includes('فولدر')), 'اعتبر الفولدر القديم مشكلة');
expect('فولدر قديم', r3.notes.some((n) => n.includes('فولدر')), 'مفيش ملاحظة عن الفولدر القديم');

// ٤) انخفاض في وسط التاريخ (مش أحدث نسخة) → لازم يتلقط
const series = [];
for (let i = 0; i < 8; i++) {
  const patients = i === 4 ? 90 : 100;          // النسخة الخامسة من الآخر ناقصة ١٠
  series.push({
    name: 'clinic-backup-2026-12-0' + (8 - i) + '-1200.json',
    ms: Date.now() - i * 12 * H,
    content: JSON.stringify({ createdAt: '2026-12-01T00:00:00Z', patients: new Array(patients).fill(0).map((_, k) => ({ id: 'p' + k })), bookings: [{ id: 'b1' }] })
  });
}
const r4 = run('انخفاض في وسط التاريخ', [series]);
expect('وسط التاريخ', r4.problems.some((p) => p.includes('قلّ')), 'مامسكش الانخفاض اللي في نص التاريخ');

// ٥) ملف مقطوع + نسخة متأخرة
const r5 = run('ملف مقطوع + نسخة متأخرة', [A.map((f, i) => (i ? f : { ...f, ms: Date.now() - 40 * H })).concat([
  { name: 'clinic-backup-x.json.partial', ms: Date.now() - 30 * H, content: '{"patients":[' }
])]);
expect('مقطوع', r5.problems.some((p) => p.includes('مقطوع')), 'مامسكش الملف المقطوع');
expect('متأخرة', r5.problems.some((p) => p.includes('عمرها')), 'مامسكش التأخير');

// ٦) JSON بايظ
const r6 = run('JSON بايظ', [[{ name: 'clinic-backup-bad.json', ms: Date.now() - H, content: '{"patients":[{"id":"x"' }]]);
expect('بايظ', r6.problems.length > 0, 'مامسكش الملف البايظ');

// ٧) مانيفست غلط
const r7 = run('مانيفست غلط', [[{
  name: 'clinic-backup-m.json', ms: Date.now() - H,
  content: JSON.stringify({
    manifest: { source: 'page', complete: true, totalDocs: 999, bodySha256: 'deadbeef', collections: { patients: { count: 500 } } },
    data: { patients: [{ id: 'p1' }], bookings: [{ id: 'b1' }] },
    createdAt: new Date().toISOString()
  })
}]]);
['مش server', 'بصمة', 'عدد', 'إجمالي'].forEach((k) => expect('مانيفست', r7.problems.some((p) => p.includes(k)), 'مامسكش: ' + k));

// ٨) مانيفست سليم
const r8 = run('مانيفست سليم', [[{
  name: 'clinic-backup-ok.json', ms: Date.now() - H,
  content: JSON.stringify({
    manifest: { source: 'server', complete: true, totalDocs: 2, collections: { patients: { count: 1 }, bookings: { count: 1 } } },
    data: { patients: [{ id: 'p1' }], bookings: [{ id: 'b1' }] },
    createdAt: new Date().toISOString()
  })
}]]);
expect('سليم', r8.problems.length === 0, 'سليم وطلع مشاكل: ' + r8.problems.join(' / '));

// ٨ب) ملف فاضي قديم (مش أحدث ملف) → إنذار
const emptyOld = { name: 'clinic-backup-2026-12-01-0000.json', ms: Date.now() - 30 * 24 * H,
  content: JSON.stringify({ takenAt: '2026-12-01T00:00:00Z', patients: [], bookings: [], payments: [] }) };
const r8b = run('ملف فاضي قديم', [A.concat([emptyOld])]);
expect('فاضي قديم', r8b.problems.some((p) => p.includes('فاضية')), 'مامسكش الملف الفاضي القديم');

// ٨ج) الملف الفاضي الحقيقي (٣٢٤ بايت من فولدر ب) → إنذار، ومفيش فشل في القراية
const emptyPath = process.env.BA_EMPTY_FILE;
if (emptyPath && fs.existsSync(emptyPath)) {
  const r8c = run('الملف الفاضي الحقيقي', [[{
    name: 'clinic-backup-20261216T0110.json', ms: Date.now() - 17 * 24 * H,
    content: fs.readFileSync(emptyPath, 'utf8'), desc: 'نسخة احتياطية تلقائية — 0 سجل · enc=gzip+b64'
  }]]);
  expect('فاضي حقيقي', r8c.problems.some((p) => p.includes('فاضية')), 'مامسكش الملف الفاضي الحقيقي');
  expect('فاضي حقيقي', !r8c.problems.some((p) => p.includes('مابتتقراش')), 'مقدرش يقرا الملف الفاضي الحقيقي');
}

// ٨د) العلامة المائية: نفس الحادثة ماتتكررش، والحادثة الجديدة تتقال
{
  STORE = {};
  const B = A.concat([emptyOld]);
  const first = run('علامة مائية — أول مرة', [B]);
  const second = run('علامة مائية — تاني مرة (نفس البيانات)', [B]);
  expect('علامة', first.problems.length > 0, 'أول مرة مطلعتش مشاكل');
  expect('علامة', second.problems.length === first.problems.length, 'الحوادث اتغيّرت بين التشغيلين');
  const third = run('علامة مائية — حادثة جديدة', [B.concat([{ name: 'clinic-backup-2026-12-02-0000.json', ms: Date.now() - 31 * 24 * H,
    content: JSON.stringify({ takenAt: '2026-12-02T00:00:00Z', patients: [], bookings: [], payments: [] }) }])]);
  expect('علامة', third.problems.length > second.problems.length, 'الحادثة الجديدة مازادتش مشاكل');
}

// ٩) فولدر فاضي
const r9 = run('فولدر فاضي', [[]]);
expect('فاضي', r9.problems.length > 0, 'مامسكش الفولدر الفاضي');

// ١٠) لو فيه فولدر تاني حقيقي
if (dir2) {
  const C = realFolder(dir2, 60 * 24 * H);
  const r10 = run('فولدر تاني حقيقي (قديم)', [A, C]);
  expect('تاني', r10.folders === 2, 'ماشافش الفولدرين');
}

console.log('\n===== النتيجة: ' + (fails ? fails + ' فشل' : 'كله عدّى') + ' =====');
process.exit(fails ? 1 : 0);
