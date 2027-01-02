// اختبار الـping اللحظي في الصفحة: لازم يطلع **GET** على السكريبت بالبارامترات،
// مش POST بجسم. الاختبار بيقرا الدوال من app.js نفسه (مش نسخة) وبيشغّلها بستَب للـfetch،
// فلو حد رجّع الـPOST تاني أو شال بارامتر، السطر الأحمر بيبان هنا.
//
//   node tools/test-hook-ping.mjs
//
// ملاحظة: ده «كود، مش جهاز» — مفيش حجز تجريبي على بيانات الدكتور.
import { readFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const here = dirname(fileURLToPath(import.meta.url));
const src = readFileSync(resolve(here, '..', 'app.js'), 'utf8');

function fnSource(name) {
  let start = src.indexOf('function ' + name + '(');
  if (start < 0) throw new Error('مش لاقي الدالة ' + name + ' في app.js');
  // الدالة اللي قبلها `async ` لازم تفضل `async `، وإلا الـawait جواها مايتقريش
  if (src.slice(start - 6, start) === 'async ') start -= 6;
  let i = src.indexOf('{', start);
  let depth = 0;
  for (let j = i; j < src.length; j++) {
    const c = src[j];
    if (c === '{') depth++;
    else if (c === '}') { depth--; if (depth === 0) return src.slice(start, j + 1); }
  }
  throw new Error('قوسين مفتوحين في ' + name);
}

// `payStatus` كمان: الـping بيقول حالة الدفعة للـworker (قرار الدكتور ٢/١)
const code = ["const PAY_PENDING='pending', PAY_CONFIRMED='confirmed', PAY_REJECTED='rejected';", fnSource('payStatus'), fnSource('instantPing'), fnSource('hookPingUrl'), fnSource('sendHookPing')].join('\n');

const SCRIPT_URL = 'https://script.google.com/macros/s/AAAA/exec';
const SEC = 's3cr3t';
const calls = [];
const fetchStub = async (url, opts) => { calls.push({ url, opts }); return { ok: true }; };

const db = {
  settings: {},
  bookings: [{
    id: 'bk1', patientId: 'p1', patientName: 'منى سعيد', serviceName: 'كشف + أشعة',
    price: 250, time: '17:30', by: 'أ. محمد', status: 'booked',
    createdAt: '2027-01-01T19:35:37.123Z'
  }],
  payments: [{
    id: 'pay1', patientId: 'p1', amount: 400, method: 'كاش', by: 'أ. محمد',
    createdAt: '2027-01-01T21:38:00.000Z'
  }, {
    // بدون createdAt: لازم `at` يطلع فاضي، مش قيمة مخترعة
    id: 'pay2', patientId: 'p1', amount: 100
  }]
};

const patientName = (id) => (id === 'p1' ? 'منى سعيد' : 'مريض محذوف');
const scriptAllowed = () => true;
const loadScriptSecret = async () => SEC;

const build = new Function(
  'db', 'SCRIPT_URL', 'scriptAllowed', 'loadScriptSecret', 'patientName', 'fetch',
  code + '\nreturn { instantPing, hookPingUrl, sendHookPing };'
);
const api = build(db, SCRIPT_URL, scriptAllowed, loadScriptSecret, patientName, fetchStub);

let failed = 0;
function check(name, cond, extra) {
  if (cond) { console.log('PASS ' + name); return; }
  failed++;
  console.log('FAIL ' + name + (extra ? ' — ' + extra : ''));
}
function paramsOf(u) { return new URL(u).searchParams; }

// (١) الحجز: GET + كل البارامترات اللي في عقد التطبيق
const bkUrl = api.hookPingUrl('bookings', 'bk1', SEC);
const bk = paramsOf(bkUrl);
check('الحجز: الرابط على السكريبت', bkUrl.startsWith(SCRIPT_URL + '?'));
check('الحجز: ev=booking', bk.get('ev') === 'booking', bk.get('ev'));
check('الحجز: k = السر', bk.get('k') === SEC);
check('الحجز: id', bk.get('id') === 'bk1');
check('الحجز: at = createdAt بالحرف', bk.get('at') === '2027-01-01T19:35:37.123Z', bk.get('at'));
check('الحجز: by', bk.get('by') === 'أ. محمد', bk.get('by'));
check('الحجز: patient', bk.get('patient') === 'منى سعيد', bk.get('patient'));
check('الحجز: service', bk.get('service') === 'كشف + أشعة', bk.get('service'));
check('الحجز: amount', bk.get('amount') === '250', bk.get('amount'));
check('الحجز: time', bk.get('time') === '17:30', bk.get('time'));

// (٢) الدفعة: GET + method بدل service/time
const pyUrl = api.hookPingUrl('payments', 'pay1', SEC);
const py = paramsOf(pyUrl);
check('الدفعة: ev=payment', py.get('ev') === 'payment', py.get('ev'));
check('الدفعة: amount', py.get('amount') === '400', py.get('amount'));
check('الدفعة: method', py.get('method') === 'كاش', py.get('method'));
check('الدفعة: patient من patientId', py.get('patient') === 'منى سعيد', py.get('patient'));
check('الدفعة: at = createdAt بالحرف', py.get('at') === '2027-01-01T21:38:00.000Z', py.get('at'));

// (٣) اللي مش موجود بيتبعت فاضي
const py2 = paramsOf(api.hookPingUrl('payments', 'pay2', SEC));
check('الدفعة من غير createdAt: at فاضي', py2.get('at') === '', JSON.stringify(py2.get('at')));
check('الدفعة من غير method: method فاضي', py2.get('method') === '');

// (٤) اللي بيتنادى فعلاً من مسار الحفظ: طلب واحد، GET، من غير جسم
calls.length = 0;
await api.sendHookPing('bookings', 'bk1');
check('النداء: طلب واحد', calls.length === 1, String(calls.length));
check('النداء: method=GET', calls[0] && calls[0].opts && calls[0].opts.method === 'GET', calls[0] && JSON.stringify(calls[0].opts));
check('النداء: مفيش body', calls[0] && !calls[0].opts.body);
check('النداء: نفس الـURL بتاع الحجز', calls[0] && calls[0].url === bkUrl);

// (٥) instantPing بيستخدم نفس المسار (مش notifPost) وبيسكت لو حاجة فشلت
calls.length = 0;
api.instantPing('bookings', 'bk1');
await new Promise((r) => setTimeout(r, 10));
check('instantPing: طلب واحد GET', calls.length === 1 && calls[0].opts.method === 'GET', String(calls.length));
calls.length = 0;
api.instantPing('patients', 'x');
await new Promise((r) => setTimeout(r, 10));
check('instantPing: مابيبعتش على مجموعة تانية', calls.length === 0);

// (٦) السر مش موجود: مفيش طلب خالص
calls.length = 0;
const noSecret = new Function('db', 'SCRIPT_URL', 'scriptAllowed', 'loadScriptSecret', 'patientName', 'fetch',
  code + '\nreturn { sendHookPing };')(db, SCRIPT_URL, scriptAllowed, async () => '', patientName, fetchStub);
await noSecret.sendHookPing('bookings', 'bk1');
check('من غير سر: مفيش طلب', calls.length === 0, String(calls.length));

console.log(failed ? 'FAILED ' + failed : 'OK — كل الفحوص عدّت');
process.exit(failed ? 1 : 0);
