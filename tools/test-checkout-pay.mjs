// فحص «دفعة مكرّرة على صفحة الويب» (المراجعة الأمنية ١/١، البند ب).
//
// بيحمّل app.js الحقيقي في sandbox (نفس أسلوب tools/test-bounds.mjs)، وبينادي
// FORMS.checkout مرتين بجهازين مختلفين — كل واحد بمرآة فاضية زي أول فتحة — وبعدين
// بيقارن معرّفات الدفعات اللي اتكتبت. قبل الإصلاح: معرّفين مختلفين ⇒ دفعتين على
// زيارة واحدة (فلوس متضاعفة). بعده: معرّف واحد ⇒ مستند واحد في السحابة.
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const src = readFileSync(new URL('../app.js', import.meta.url), 'utf8');

function ctxFor() {
  const noop = () => {};
  const el = () => ({
    dataset: {}, style: {}, classList: { add: noop, remove: noop, toggle: noop, contains: () => false },
    setAttribute: noop, getAttribute: () => null, appendChild: noop, addEventListener: noop,
    querySelector: () => null, querySelectorAll: () => [], remove: noop, focus: noop, insertAdjacentHTML: noop,
    textContent: '', innerHTML: '', value: ''
  });
  const store = new Map();
  const document = {
    readyState: 'loading', // init() مايشتغلش: بنستدعي الدوال بنفسنا
    addEventListener: noop, removeEventListener: noop,
    createElement: el, createTextNode: () => ({ textContent: '' }),
    querySelector: () => null, querySelectorAll: () => [],
    getElementById: () => null,
    head: { appendChild: noop }, body: el(), documentElement: el()
  };
  const localStorage = {
    getItem: k => (store.has(k) ? store.get(k) : null),
    setItem: (k, v) => store.set(k, String(v)),
    removeItem: k => store.delete(k), clear: () => store.clear(), key: () => null, get length() { return store.size; }
  };
  class FormDataStub {
    constructor(form) { this.e = (form && form.__fields) || {}; }
    forEach(cb) { Object.keys(this.e).forEach(k => cb(this.e[k], k)); }
    get(k) { return this.e[k]; }
  }
  const win = {
    addEventListener: noop, removeEventListener: noop, matchMedia: () => ({ matches: false, addEventListener: noop }),
    localStorage, document, navigator: { onLine: false, userAgent: 'test', serviceWorker: { register: () => Promise.resolve() }, clipboard: null },
    location: { href: 'https://example.test/', hash: '', reload: noop },
    setTimeout, clearTimeout, setInterval: () => 0, clearInterval: noop, requestAnimationFrame: noop,
    fetch: () => Promise.reject(new Error('no net')), FormData: FormDataStub, console
  };
  win.window = win;
  const ctx = vm.createContext({
    window: win, document, localStorage, navigator: win.navigator, location: win.location,
    console, setTimeout, clearTimeout, setInterval: win.setInterval, clearInterval: noop,
    FormData: FormDataStub, Promise, Date, Math, JSON, Number, String, Object, Array, RegExp, Error,
    alert: noop, confirm: () => true, prompt: () => null, matchMedia: win.matchMedia
  });
  ctx.globalThis = ctx;
  vm.runInContext(src, ctx, { filename: 'app.js' });
  // الشاشة واللمس مابنختبرهمش هنا: بنسيب الحالة والكتابة زي ما هما.
  vm.runInContext('render=function(){};toast=function(){};closeModal=function(){};saveDB=function(){};' +
    'notifNow=function(){};scheduleVerify=function(){};briefPut=function(){};outboxPut=function(){return 0;};' +
    'logErr=function(){};nav=function(){};refreshOutboxBar=function(){};', ctx);
  return ctx;
}

// حالة جهاز واحد قبل «خلص»: حجز مفتوح، خدمة بـ٢٠٠، ومفيش زيارة ولا دفعة.
function seed(ctx, bookingId, patientId) {
  const db = {
    patients: [{ id: patientId, name: 'مريض اختبار', phone: '0100' }],
    users: [{ id: 'u1', role: 'admin', active: true, name: 'الدكتور', perms: {} }],
    bookings: [{ id: bookingId, patientId, patientName: 'مريض اختبار', date: '2027-01-01', status: 'booked', serviceName: 'حشو', serviceId: 's1', price: 200, items: [], notes: '' }],
    visits: [], payments: [], discounts: [], followups: [], services: [{ id: 's1', name: 'حشو', price: 200 }],
    settings: {}, expenses: [], prescriptions: [], drugs: [], stores: [], supplies: [], storePays: [], audit: []
  };
  // `db` و`me` معرّفين جوه app.js بـlet، فالتعيين لازم يكون من جوه نفس الـcontext.
  ctx.__seed = db;
  vm.runInContext('db = __seed; me = { userId: "u1" };', ctx);
  return db;
}

function formFor(bookingId, paid) {
  const line = {
    dataset: { sid: 's1' },
    querySelector: sel => (sel === '.svc-name' ? { value: 'حشو' } : sel === '.svc-price' ? { value: '200' } : { value: '' })
  };
  const box = { querySelectorAll: sel => (sel === '[data-svc-line]' ? [line] : []), querySelector: () => null };
  return {
    dataset: { id: bookingId },
    __fields: { paid: String(paid), method: 'كاش', date: '2027-01-01' },
    querySelector: sel => (sel === '[data-svc-editor]' ? box : sel === '#ckFuText' ? { value: '' } : null),
    querySelectorAll: () => []
  };
}

function checkoutOnce(bookingId, patientId, paid) {
  const ctx = ctxFor();
  const db = seed(ctx, bookingId, patientId);
  vm.runInContext('FORMS', ctx).checkout(formFor(bookingId, paid));
  return { payments: db.payments.slice(), visits: db.visits.slice(), audit: (db.audit || []).slice(), db };
}

let bad = 0;
const check = (ok, name, extra) => { if (!ok) bad++; console.log((ok ? 'PASS' : 'FAIL') + ' · ' + name + (extra ? ' · ' + extra : '')); };

// جهازين، نفس الحجز، نفس المبلغ.
const A = checkoutOnce('b1', 'p1', 200);
const B = checkoutOnce('b1', 'p1', 200);
check(A.payments.length === 1 && B.payments.length === 1, 'كل جهاز بيسجّل دفعة واحدة', 'A=' + A.payments.length + ' B=' + B.payments.length);
check(A.payments[0] && A.payments[0].id === B.payments[0].id,
  'الجهازين بيكتبوا نفس مستند الدفعة (مش دفعتين)',
  'A=' + (A.payments[0] || {}).id + ' B=' + (B.payments[0] || {}).id);
check(A.payments[0] && A.payments[0].id === 'pay_vb1', 'المعرّف من الزيارة، مش عشوائي', String((A.payments[0] || {}).id));
check(A.payments[0] && A.payments[0].visitId === 'vb1', 'الدفعة متعلّقة بزيارة الحجز', String((A.payments[0] || {}).visitId));
check(A.visits.length === 1 && A.visits[0].id === 'vb1', 'زيارة واحدة بمعرّف الحجز', String((A.visits[0] || {}).id));

// نفس الجهاز بيدوس تاني (الشاشة لسه مفتوحة): مفيش دفعة تانية.
const ctx2 = ctxFor();
const db2 = seed(ctx2, 'b2', 'p1');
const FORMS = vm.runInContext('FORMS', ctx2);
FORMS.checkout(formFor('b2', 200));
FORMS.checkout(formFor('b2', 200));
check(db2.payments.length === 1, 'دوسة مكررة على نفس الجهاز = دفعة واحدة', 'دفعات=' + db2.payments.length);

// دفعة يدوية (شاشة الدفعة) لسه معرّفها فريد — قرار الدكتور ٢٩/١٢ إن كل دفعة سجل لوحدها.
function manualPayment(ctx, amount) {
  const form = { dataset: { id: 'p1' }, __fields: { patientId: 'p1', amount: String(amount), date: '2027-01-01', method: 'كاش' }, querySelector: () => null, querySelectorAll: () => [] };
  vm.runInContext('FORMS', ctx).payment(form);
}
const ctx3 = ctxFor();
const db3 = seed(ctx3, 'b3', 'p1');
manualPayment(ctx3, 100);
manualPayment(ctx3, 100);
check(db3.payments.length === 2, 'دفعتين يدويين على نفس المريض = سجلين (مش مستند واحد)', 'دفعات=' + db3.payments.length);
check(db3.payments.every(p => !String(p.id).startsWith('pay_v')), 'المعرّف اليدوي مش معرّف زيارة', db3.payments.map(p => p.id).join(','));

// جهازين بمبلغين مختلفين: الأخير بيكتب (قرار المراجع)، بس الحالة بتتسجل في سجل الأحداث.
const ctx4 = ctxFor();
const db4 = seed(ctx4, 'b4', 'p1');
// الجهاز ده شاف دفعة ٢٠٠ اللي الجهاز التاني سجلها على نفس الحجز
db4.payments.push({ id: 'pay_vb4', patientId: 'p1', amount: 150, date: '2027-01-01', method: 'كاش', by: 'د/ إسلام', visitId: 'vb4' });
vm.runInContext('FORMS', ctx4).checkout(formFor('b4', 200));
check(db4.payments.length === 1 && db4.payments[0].amount === 200,
  'مبلغين مختلفين لنفس الحجز: مستند واحد بالمبلغ الأخير', 'دفعات=' + db4.payments.length + ' مبلغ=' + (db4.payments[0] || {}).amount);
const warn = (db4.audit || []).filter(a => a.kind === 'payment_overwrite');
check(warn.length === 1, 'والحالة دي متسجلة في سجل الأحداث', 'سطور=' + warn.length);
check(warn[0] && warn[0].note.includes('150') && warn[0].note.includes('200'),
  'والسطر فيه المبلغين', warn[0] ? warn[0].note : '—');
check(warn[0] && warn[0].byUid === 'u1', 'ومين كتبه (byUid زي التطبيق)', warn[0] ? String(warn[0].byUid) : '—');

// نفس المبلغ من جهازين: مفيش كتابة تانية ومفيش تحذير
const ctx5 = ctxFor();
const db5 = seed(ctx5, 'b5', 'p1');
db5.payments.push({ id: 'pay_vb5', patientId: 'p1', amount: 200, date: '2027-01-01', method: 'كاش', by: 'د/ إسلام', visitId: 'vb5' });
vm.runInContext('FORMS', ctx5).checkout(formFor('b5', 200));
check(db5.payments.length === 1 && (db5.audit || []).length === 0,
  'نفس المبلغ: مفيش كتابة تانية ومفيش تحذير', 'دفعات=' + db5.payments.length + ' سجل=' + (db5.audit || []).length);

console.log(bad ? '\n' + bad + ' FAIL' : '\nكل الفحوصات PASS');
process.exit(bad ? 1 : 0);
