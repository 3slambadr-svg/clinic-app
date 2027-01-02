#!/usr/bin/env node
/**
 * اختبار فحص النسخ الاحتياطي على ملفات حقيقية، من غير Apps Script.
 *
 *   node tools/backup-audit-test.mjs /path/clinic-backup-NEW.json [/path/clinic-backup-OLD.json]
 *
 * بيحمّل `telegram/backup-audit.gs` زي ما هو، ويحط مكان `DriveApp` و`Utilities`
 * و`UrlFetchApp` نسخ مزيفة، ويشغّل الفحص على الملفات الحقيقية + حالات مصنوعة
 * (ملف مقطوع، JSON بايظ، مانيفست غلط، فولدر فاضي).
 *
 * **مابيكتبش أي حاجة ومابيبعتش أي رسالة**: `UrlFetchApp` بيتسجل بس.
 */
import fs from 'fs';
import vm from 'vm';
import crypto from 'crypto';
import { createRequire } from 'module';

const require = createRequire(import.meta.url);
const GS = new URL('../telegram/backup-audit.gs', import.meta.url).pathname;
const gs = fs.readFileSync(GS, 'utf8');
const PROPS = { WK_URL: 'https://worker.example/alert', WK_KEY: 'k', TG_TOKEN: 't', TG_CHAT: 'c' };

function env(files, weekly) {
  const sent = [];
  const objs = files.map((f) => ({
    getName: () => f.name,
    getLastUpdated: () => new Date(f.ms),
    getBlob: () => ({ getDataAsString: () => f.content })
  }));
  const folder = { getFiles: () => { let i = 0; return { hasNext: () => i < objs.length, next: () => objs[i++] }; } };
  const ctx = {
    require,
    console,
    Logger: { log: () => {} },
    Utilities: {
      DigestAlgorithm: { SHA_256: 'SHA_256' },
      Charset: { UTF_8: 'UTF_8' },
      computeDigest: (a, text) => Array.from(new Uint8Array(crypto.createHash('sha256').update(text, 'utf8').digest())),
      formatDate: () => (weekly ? '6' : '3')
    },
    PropertiesService: { getScriptProperties: () => ({ getProperty: (k) => PROPS[k] || null }) },
    DriveApp: {
      getFoldersByName: () => { let done = false; return { hasNext: () => !done, next: () => { done = true; return folder; } }; },
      getFolderById: () => folder
    },
    UrlFetchApp: { fetch: (url, o) => { sent.push(o && o.payload ? JSON.parse(o.payload).text : url); return { getResponseCode: () => 200 }; } }
  };
  ctx.globalThis = ctx;
  return { ctx, sent };
}

function run(name, files, weekly = false) {
  const { ctx, sent } = env(files, weekly);
  const box = vm.createContext(ctx);
  vm.runInContext(gs, box);
  const r = vm.runInContext('auditAll_()', box);
  vm.runInContext('baReport_(' + JSON.stringify(r) + ')', box);
  const ok = r.problems.length ? 'FAIL' : 'PASS';
  console.log('\n=== ' + name + ' → ' + ok + ' ===');
  if (r.problems.length) r.problems.forEach((p) => console.log('  ✗ ' + p));
  if (r.notes.length) r.notes.forEach((n) => console.log('  · ' + n));
  console.log('  newest=' + r.newest + ' total=' + r.total + ' ageH=' + r.ageHours + ' files=' + r.files);
  console.log('  رسائل: ' + (sent.length ? sent.map((t) => t.split('\n')[0]).join(' | ') : 'مفيش'));
  return r;
}

const [newestPath, olderPath] = process.argv.slice(2);
if (!newestPath) {
  console.error('usage: node tools/backup-audit-test.mjs <newest.json> [older.json]');
  process.exit(2);
}
const newest = fs.readFileSync(newestPath, 'utf8');
const older = olderPath ? fs.readFileSync(olderPath, 'utf8') : null;
const now = Date.now();
let fails = 0;
const t = (r) => { if (r.problems.length) fails++; };

// ١) الواقع: أحدث نسخة حقيقية، شكل قديم (مفيش مانيفست) + رسالة «كله تمام» الأسبوعية
t(run('أحدث نسخة حقيقية (شكل قديم) + أسبوعي', [{ name: 'clinic-backup-new.json', ms: now - 3600e3, content: newest }], true));

// ٢) نفس النسخة مع سابقة حقيقية: المقارنة تشتغل ومفيش نقص
if (older) {
  const r2 = run('أحدث + سابقة حقيقية (مقارنة)', [
    { name: 'clinic-backup-new.json', ms: now - 3600e3, content: newest },
    { name: 'clinic-backup-old.json', ms: now - 48 * 3600e3, content: older }
  ]);
  if (r2.problems.length) fails++;   // التوقع: مفيش مشاكل

  // ٣) العدّاد قلّ: القديمة بقت «أحدث» — لازم يمسكها
  const r3 = run('العدّاد قلّ (حارس)', [
    { name: 'clinic-backup-old.json', ms: now - 3600e3, content: older },
    { name: 'clinic-backup-new.json', ms: now - 48 * 3600e3, content: newest }
  ]);
  if (!r3.problems.some((p) => p.includes('قلّ'))) { console.log('  !! الحارس مامسكش النقص'); fails++; }
}

// ٤) ملف مقطوع + نسخة متأخرة
{
  const r = run('ملف مقطوع + نسخة متأخرة', [
    { name: 'clinic-backup-40h.json', ms: now - 40 * 3600e3, content: newest },
    { name: 'clinic-backup-x.json.partial', ms: now - 30 * 3600e3, content: '{"patients":[' }
  ]);
  if (!r.problems.some((p) => p.includes('مقطوع'))) { console.log('  !! مامسكش الملف المقطوع'); fails++; }
  if (!r.problems.some((p) => p.includes('عمرها'))) { console.log('  !! مامسكش التأخير'); fails++; }
}

// ٥) JSON بايظ
{
  const r = run('JSON بايظ', [{ name: 'clinic-backup-bad.json', ms: now - 3600e3, content: '{"patients":[{"id":"x"' }]);
  if (!r.problems.length) { console.log('  !! مامسكش الملف البايظ'); fails++; }
}

// ٦) مانيفست غلط (source مش server + عدد غلط + بصمة غلط)
{
  const r = run('مانيفست غلط', [{
    name: 'clinic-backup-m.json', ms: now - 3600e3,
    content: JSON.stringify({
      manifest: { source: 'page', complete: true, totalDocs: 999, bodySha256: 'deadbeef', collections: { patients: { count: 500 } } },
      data: { patients: [{ id: 'p1' }], bookings: [{ id: 'b1' }] },
      createdAt: new Date().toISOString()
    })
  }]);
  ['مش server', 'بصمة', 'عدد', 'إجمالي'].forEach((k) => {
    if (!r.problems.some((p) => p.includes(k))) { console.log('  !! مامسكش: ' + k); fails++; }
  });
}

// ٧) مانيفست سليم
{
  const r = run('مانيفست سليم', [{
    name: 'clinic-backup-ok.json', ms: now - 3600e3,
    content: JSON.stringify({
      manifest: { source: 'server', complete: true, totalDocs: 2, collections: { patients: { count: 1 }, bookings: { count: 1 } } },
      data: { patients: [{ id: 'p1' }], bookings: [{ id: 'b1' }] },
      createdAt: new Date().toISOString()
    })
  }]);
  if (r.problems.length) { console.log('  !! سليم وطلع مشاكل'); fails++; }
}

// ٨) فولدر فاضي
{
  const r = run('فولدر فاضي', []);
  if (!r.problems.length) { console.log('  !! مامسكش الفولدر الفاضي'); fails++; }
}

console.log('\n===== النتيجة: ' + (fails ? fails + ' فشل' : 'كله عدّى') + ' =====');
process.exit(fails ? 1 : 0);
