// فحص «الترحيل من السيرفر» في الويب (١/١): المتصفح مابيرحّلش لما المفتاح مفتوح.
//
// المشكلة اللي الفحص ده بيحرسها: `rolloverDue()` في app.js كانت بتحسب «النهاردة» من
// ساعة الجهاز وبتحوّل الحجوزات لوحدها. مع تفعيل `settings.rolloverOnServer`، السكريبت
// هو اللي بينقل مرة في اليوم بساعة السيرفر — فلو المتصفح لسه بيرحّل، جهاز ساعته غلط
// بيرجّع عيب ٢٩/١٢ بالحرف.
//
// الفحص بيشتغل على الكود الحقيقي (مش نسخة): بيستخرج الدوال من الملفات ويشغّلها.
//   node tools/test-web-rollover-flag.mjs            # على الملفات اللي في الريبو
//   WEBROOT=/tmp/orig node tools/test-web-rollover-flag.mjs   # على نسخة قبل الإصلاح
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ROOT = process.env.WEBROOT || process.cwd();
const APP = readFileSync(join(ROOT, 'app.js'), 'utf8');
const SYNC = readFileSync(join(ROOT, 'firebase-sync.js'), 'utf8');

let pass = 0;
const fails = [];
function check(name, cond, extra) {
  if (cond) { pass++; console.log('PASS · ' + name); }
  else { fails.push(name + (extra ? ' — ' + extra : '')); console.log('FAIL · ' + name + (extra ? ' — ' + extra : '')); }
}

// ------------------------------------------------------------------ استخراج دالة
function grab(src, name, optional) {
  const at = src.indexOf('function ' + name + '(');
  if (at < 0) { if (optional) return null; throw new Error('مش لاقي الدالة: ' + name); }
  let i = src.indexOf('{', at), depth = 0;
  for (let j = i; j < src.length; j++) {
    if (src[j] === '{') depth++;
    else if (src[j] === '}') { depth--; if (depth === 0) return src.slice(at, j + 1); }
  }
  throw new Error('قوس مش مقفول: ' + name);
}

// --------------------------------------------------- ١) قراية المفتاح من المستند
const flagSrc = grab(SYNC, 'clinicFlagFrom', true);
check('في دالة clinicFlagFrom في firebase-sync.js', !!flagSrc);
const clinicFlagFrom = flagSrc
  ? new Function(flagSrc + '\nreturn clinicFlagFrom;')()
  : function () { return false; };

check('settings.rolloverOnServer=true → مفتوح',
  clinicFlagFrom({ settings: { rolloverOnServer: true } }) === true);
check('مستند فاضي → مقفول', clinicFlagFrom({}) === false);
check('مفيش مستند → مقفول', clinicFlagFrom(null) === false);
check('النص "true" مايتعدّاش بوليان',
  clinicFlagFrom({ settings: { rolloverOnServer: 'true' } }) === false);
check('على المستوى الأول (نفس سماح التطبيق) → مفتوح',
  clinicFlagFrom({ rolloverOnServer: true }) === true);
check('settings مش كائن → مقفول', clinicFlagFrom({ settings: 'x' }) === false);

// ------------------------------------------------------------- ٢) rolloverDue
function makeSandbox(flag) {
  const today = '2027-01-01';
  const db = {
    clinic: { name: 'عيادة', rolloverOnServer: flag },
    bookings: [{ id: 'b1', patientId: 'p1', date: '2026-12-31', status: 'booked', time: '17:00' }],
    followups: [{ id: 'f1', patientId: 'p1', date: '2026-12-31', done: false, cancelled: false }]
  };
  const calls = { patch: 0, outbox: 0, saved: 0, notif: 0 };
  const env = {
    db: db,
    currentUser: () => ({ id: 'u1', role: 'admin' }),
    can: () => true,
    todayISO: () => today,
    saveDB: () => { calls.saved++; },
    outboxPut: () => { calls.outbox++; return 'tk'; },
    scheduleVerify: () => {},
    outboxDrop: () => {},
    window: {},
    Cloud: { online: false },
    cloudEnabled: () => false,
    logErr: () => {},
    notifNow: () => { calls.notif++; },
    rollNotifText: () => '',
    isToday: () => true
  };
  const fn = new Function(...Object.keys(env), grab(APP, 'rolloverDue') + '\nreturn rolloverDue;')(...Object.values(env));
  return { fn, db, calls, today };
}

{
  const s = makeSandbox(true);
  const n = s.fn();
  check('المفتاح مفتوح: مافيش أي ترحيل (n=0)', n === 0, 'n=' + n);
  check('المفتاح مفتوح: تاريخ الحجز ماتغيّرش', s.db.bookings[0].date === '2026-12-31', s.db.bookings[0].date);
  check('المفتاح مفتوح: مفيش عدّاد ترحيل', !s.db.bookings[0].rollCount);
  check('المفتاح مفتوح: مفيش كتابة للسحابة', s.calls.patch === 0 && s.calls.outbox === 0);
  check('المفتاح مفتوح: مفيش إشعار «مواعيد اتحولت»', s.calls.notif === 0);
  check('المفتاح مفتوح: مفيش حفظ', s.calls.saved === 0);
  check('المفتاح مفتوح: المتابعة ماتلمستش', s.db.followups[0].date === '2026-12-31');
}

{
  // نفس المدخل بالحرف، والمفتاح مقفول: لازم يترحّل — يثبت إن صفر اللي فوق
  // جاي من المفتاح مش من مسار ميّت.
  const s = makeSandbox(false);
  const n = s.fn();
  check('المفتاح مقفول: الترحيل زي الأول (n=1)', n === 1, 'n=' + n);
  check('المفتاح مقفول: الحجز اتحوّل للنهاردة', s.db.bookings[0].date === s.today, s.db.bookings[0].date);
  check('المفتاح مقفول: rollCount = 1', Number(s.db.bookings[0].rollCount) === 1);
  check('المفتاح مقفول: origDate اتحفظ', s.db.bookings[0].origDate === '2026-12-31');
  check('المفتاح مقفول: المتابعة ماترحّلتش (قاعدة الدكتور)', s.db.followups[0].date === '2026-12-31');
}

// ------------------------------------------------------------------ ٣) التوصيل
check('startSync بيقرا المفتاح من المستند',
  /const onServer = clinicFlagFrom\(d\);/.test(SYNC) &&
  /db\.clinic\.rolloverOnServer = onServer;/.test(SYNC));
check('startSync بيحفظ المفتاح على الجهاز',
  /localStorage\.setItem\(ROLL_SRV_KEY/.test(SYNC));
check('startSync لسه بياخد الحقول الستة القديمة',
  ['name', 'subtitle', 'address', 'phone', 'hours', 'expenseCats']
    .every((k) => new RegExp('db\\.clinic = \\{[\\s\\S]{0,400}' + k + ':').test(SYNC)));
check('app.js بيقرا آخر قيمة محفوظة قبل السحابة',
  /rolloverOnServer: \(function \(\) \{ try \{ return localStorage\.getItem\('clinic_roll_srv'\)/.test(APP));
check('شرط المفتاح قبل أي حساب لتاريخ النهاردة',
  (() => {
    const body = grab(APP, 'rolloverDue');
    const g = body.indexOf('db.clinic.rolloverOnServer');
    const t = body.indexOf('const t = todayISO()');
    return g > 0 && t > 0 && g < t;
  })());

// ------------------------------------- ٤) مفيش مكان تاني بيرحّل في الويب
check('مفيش دالة تانية بتكتب rollCount',
  (APP.match(/rollCount:/g) || []).length === 1,
  'مرات=' + (APP.match(/rollCount:/g) || []).length);
check('مفيش دالة تانية بتحوّل تاريخ حجز للنهاردة',
  (APP.match(/rollFrom:/g) || []).length === 1,
  'مرات=' + (APP.match(/rollFrom:/g) || []).length);
check('rolloverDue هي المصدر الوحيد لـ rolloverTick',
  /function rolloverTick\(opts\) \{\s*const n = rolloverDue\(\);/.test(APP));

console.log('\n' + (fails.length ? 'فشل ' + fails.length + ' من ' + (pass + fails.length) : 'كل الفحوصات PASS (' + pass + ')'));
if (fails.length) { fails.forEach((f) => console.log('  × ' + f)); process.exit(1); }
