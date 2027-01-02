// فحص «بانتظار تأكيد» في صفحة الويب (قرار الدكتور ٢/١/٢٠٢٧).
//
// القاعدة اللي الفحص بيحرسها:
//   ١. المساعد بيسجّل → المبلغ بيتحفظ فورًا، بيبان مستني، ومابيتحسبش في أي رصيد
//      ولا في حساب أي مريض ولا تقرير لحد ما الدكتور يأكد.
//   ٢. تأكيد الدكتور → المبلغ يدخل في نفس اللحظة. الرفض → مايدخلش أبدًا.
//   ٣. الدكتور بيعدّل أي مبلغ قبل التأكيد وبعده.
//   ٤. المساعد بيعدّل مدخله هو بس، وطول ما هو بانتظار التأكيد.
//   ٥. مفيش مساعد يعدّل مدخل مساعد تاني.
//   ٦. مدخل الدكتور بيتحسب على طول من غير انتظار.
//
// نفس أسلوب tools/test-checkout-pay.mjs: بيحمّل app.js الحقيقي في sandbox وينادي
// الدوال الحقيقية (FORMS / ACTIONS) — مفيش نسخة تانية من المنطق هنا.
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
    readyState: 'loading',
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
  vm.runInContext('render=function(){};toast=function(t){__toast=t;};closeModal=function(){};saveDB=function(){};' +
    'notifNow=function(){};scheduleVerify=function(){};briefPut=function(){};outboxPut=function(){return 0;};' +
    'logErr=function(){};nav=function(){};refreshOutboxBar=function(){};', ctx);
  return ctx;
}

const DOCTOR = { id: 'u-doc', role: 'admin', active: true, name: 'د/ محمود', perms: {} };
const ASHRAF = { id: 'u-a1', role: 'assistant', active: true, name: 'أشرف', perms: { accounts: true, delete: true } };
const MONA = { id: 'u-a2', role: 'assistant', active: true, name: 'منى', perms: { accounts: true, delete: true } };

// حالة الجهاز: مريض، زيارة بـ٥٠٠، ودفعات حسب الطلب. `as` = مين فاتح الجهاز.
function seed(ctx, as, opts) {
  const o = opts || {};
  const db = {
    patients: [{ id: 'p1', name: 'مريض اختبار', phone: '0100' }],
    users: [DOCTOR, ASHRAF, MONA],
    bookings: o.bookings || [], visits: o.visits || [], payments: o.payments || [], discounts: [], followups: [],
    services: [{ id: 's1', name: 'حشو', price: 500 }],
    settings: {}, expenses: [], prescriptions: [], drugs: [], stores: [], supplies: [], storePays: [], audit: []
  };
  ctx.__seed = db;
  ctx.__me = as.id;
  vm.runInContext('db = __seed; me = { userId: __me };', ctx);
  return db;
}

const call = (ctx, expr) => vm.runInContext(expr, ctx);
const num = (ctx, expr) => Number(vm.runInContext(expr, ctx));
const str = (ctx, expr) => String(vm.runInContext(expr, ctx));

function payForm(amount, pid) {
  return {
    dataset: { id: pid || 'p1' },
    __fields: { patientId: pid || 'p1', amount: String(amount), date: '2027-01-02', method: 'كاش', note: '' },
    querySelector: () => null, querySelectorAll: () => []
  };
}
function editForm(id, amount) {
  return { dataset: { id }, __fields: { amount: String(amount), method: 'كاش' }, querySelector: () => null, querySelectorAll: () => [] };
}
// فورم «تعديل الفلوس»: السطور اللي في الشاشة بس (زي ما المستخدم شافها)
function moneyForm(pid, rows) {
  const els = rows.map(r => ({
    dataset: { kind: r.kind || 'pay', id: r.id },
    querySelector: sel => (sel === '.mr-amt' ? { value: String(r.amount) } : sel === '.mr-method' ? { value: r.method || 'كاش' } : null)
  }));
  return { dataset: { id: pid }, querySelectorAll: sel => (sel === '.money-row' ? els : []), querySelector: () => null };
}

let bad = 0;
const check = (ok, name, extra) => { if (!ok) bad++; console.log((ok ? 'PASS' : 'FAIL') + ' · ' + name + (extra ? ' · ' + extra : '')); };

// ---------------------------------------------------------------- ١) المساعد يسجّل
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, { visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }] });
  call(ctx, 'FORMS').payment(payForm(200));
  const p = db.payments[0] || {};
  check(db.payments.length === 1, 'دفعة المساعد اتحفظت فورًا', 'دفعات=' + db.payments.length);
  check(p.status === 'pending', 'وحالتها «بانتظار التأكيد»', String(p.status));
  check(p.byUid === ASHRAF.id, 'ومكتوب مين سجّلها (byUid)', String(p.byUid));
  check(num(ctx, 'patientPaid("p1")') === 0, 'ومش داخلة في المدفوع للمريض', '=' + num(ctx, 'patientPaid("p1")'));
  check(num(ctx, 'patientBalance("p1")') === 500, 'والرصيد لسه ٥٠٠ زي ما هو', '=' + num(ctx, 'patientBalance("p1")'));
  check(num(ctx, 'sum(realPayments(), p => p.amount)') === 0, 'ومش داخلة في المحصّل ولا التقارير', '=' + num(ctx, 'sum(realPayments(), p => p.amount)'));
  check(num(ctx, 'pendingPayments().length') === 1, 'وبتظهر في قايمة اللي مستني التأكيد', '=' + num(ctx, 'pendingPayments().length'));
  check(num(ctx, 'patientPendingPaid("p1")') === 200, 'وإجمالي المستني للمريض ٢٠٠', '=' + num(ctx, 'patientPendingPaid("p1")'));
  check(str(ctx, '__toast').includes('بانتظار'), 'والتوست بيقول إنها مستنية تأكيد', str(ctx, '__toast'));
}

// ---------------------------------------------------------------- ٦) الدكتور يسجّل
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, { visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }] });
  call(ctx, 'FORMS').payment(payForm(200));
  const p = db.payments[0] || {};
  check(p.status === undefined || p.status === 'confirmed', 'مدخل الدكتور من غير حالة انتظار', String(p.status));
  check(num(ctx, 'patientPaid("p1")') === 200, 'ودخل في المدفوع على طول', '=' + num(ctx, 'patientPaid("p1")'));
  check(num(ctx, 'patientBalance("p1")') === 300, 'والرصيد بقى ٣٠٠', '=' + num(ctx, 'patientBalance("p1")'));
}

// ---------------------------------------------------------------- ٢) التأكيد والرفض
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }],
    payments: [{ id: 'pay_a', patientId: 'p1', amount: 200, date: '2027-01-02', method: 'كاش', by: 'أشرف', byUid: ASHRAF.id, status: 'pending', createdAt: '2027-01-02T10:00:00Z' }]
  });
  call(ctx, 'ACTIONS').payConfirm({ dataset: { id: 'pay_a' } });
  const p = db.payments[0];
  check(p.status === 'confirmed', 'التأكيد بيحوّل الحالة لـ«مؤكد»', String(p.status));
  check(p.confirmedBy === DOCTOR.name && !!p.confirmedAt, 'ومكتوب مين أكدها وامتى', String(p.confirmedBy));
  check(num(ctx, 'patientPaid("p1")') === 200, 'والمبلغ دخل في نفس اللحظة', '=' + num(ctx, 'patientPaid("p1")'));
  check(num(ctx, 'patientBalance("p1")') === 300, 'والرصيد بقى ٣٠٠', '=' + num(ctx, 'patientBalance("p1")'));
}
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }],
    payments: [{ id: 'pay_b', patientId: 'p1', amount: 200, date: '2027-01-02', method: 'كاش', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'ACTIONS').payReject({ dataset: { id: 'pay_b' } });
  const p = db.payments[0];
  check(p.status === 'rejected', 'الرفض بيحوّل الحالة لـ«مرفوض»', String(p.status));
  check(num(ctx, 'patientPaid("p1")') === 0, 'والمبلغ ما دخلش أي حساب', '=' + num(ctx, 'patientPaid("p1")'));
  check(num(ctx, 'patientBalance("p1")') === 500, 'والرصيد فضل ٥٠٠', '=' + num(ctx, 'patientBalance("p1")'));
  check(db.payments.length === 1, 'والسجل فضل موجود (مش اتمسح)', 'دفعات=' + db.payments.length);
}
// مساعد مايأكدش ولا يرفض
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, {
    payments: [{ id: 'pay_c', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'ACTIONS').payConfirm({ dataset: { id: 'pay_c' } });
  check(db.payments[0].status === 'pending', 'المساعد مايقدرش يأكد دفعة', String(db.payments[0].status));
  call(ctx, 'ACTIONS').payReject({ dataset: { id: 'pay_c' } });
  check(db.payments[0].status === 'pending', 'ولا يرفضها', String(db.payments[0].status));
}

// ---------------------------------------------------------------- ٤) المساعد يعدّل مدخله
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }],
    payments: [{ id: 'pay_d', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'FORMS').payEdit(editForm('pay_d', 250));
  check(db.payments[0].amount === 250, 'المساعد عدّل مبلغ مدخله المستني', '=' + db.payments[0].amount);
  check(db.payments[0].status === 'pending', 'والحالة فضلت «بانتظار التأكيد»', String(db.payments[0].status));
  check(num(ctx, 'patientPaid("p1")') === 0, 'ولسه مش داخلة في الحساب', '=' + num(ctx, 'patientPaid("p1")'));
}
// بعد التأكيد: المساعد مايقدرش يعدّل
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, {
    payments: [{ id: 'pay_e', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'confirmed' }]
  });
  call(ctx, 'FORMS').payEdit(editForm('pay_e', 900));
  check(db.payments[0].amount === 200, 'بعد التأكيد المساعد مايقدرش يعدّل', '=' + db.payments[0].amount);
  check(str(ctx, '__toast').includes('التعديل للدكتور'), 'وبيقوله التعديل للدكتور', str(ctx, '__toast'));
}

// ---------------------------------------------------------------- ٥) مفيش مساعد يعدّل مدخل تاني
{
  const ctx = ctxFor();
  const db = seed(ctx, MONA, {
    payments: [{ id: 'pay_f', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'FORMS').payEdit(editForm('pay_f', 900));
  check(db.payments[0].amount === 200, 'منى مايقدرش تعدّل مدخل أشرف', '=' + db.payments[0].amount);
  check(call(ctx, 'payEditable(db.payments[0])') === false, 'والمدخل مش قابل للتعديل عندها', String(call(ctx, 'payEditable(db.payments[0])')));
  check(call(ctx, 'payEditable(db.payments[0])') === false, 'والمدخل مش قابل للتعديل عندها', '');
}
// وفورم «تعديل الفلوس» بتاعها مايمسحش مدخلات غيره
{
  const ctx = ctxFor();
  const db = seed(ctx, MONA, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }],
    payments: [
      { id: 'pay_other', patientId: 'p1', amount: 300, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' },
      { id: 'pay_other2', patientId: 'p1', amount: 100, date: '2027-01-01', by: 'أشرف', byUid: ASHRAF.id, status: 'confirmed' },
      { id: 'pay_mine', patientId: 'p1', amount: 50, date: '2027-01-02', by: 'منى', byUid: MONA.id, status: 'pending' }
    ]
  });
  // منى فتحت «تعديل الفلوس»: الشاشة بتعرض مدخلها هو بس، وبتعدّله
  call(ctx, 'FORMS').money(moneyForm('p1', [{ id: 'pay_mine', amount: 75 }]));
  check(db.payments.length === 3, 'حفظ منى ما مسحش دفعات أشرف', 'دفعات=' + db.payments.length);
  check(db.payments.find(x => x.id === 'pay_other').amount === 300, 'ودفعة أشرف المستنية زي ما هي', '=' + db.payments.find(x => x.id === 'pay_other').amount);
  check(db.payments.find(x => x.id === 'pay_other2').amount === 100, 'والمؤكدة كمان زي ما هي', '=' + db.payments.find(x => x.id === 'pay_other2').amount);
  check(db.payments.find(x => x.id === 'pay_mine').amount === 75, 'ومدخلها هو اللي اتعدل', '=' + db.payments.find(x => x.id === 'pay_mine').amount);
}
// ولما تحاول تعدّل سطر مش بتاعها (سطر مش في شاشتها) مايتعدلش
{
  const ctx = ctxFor();
  const db = seed(ctx, MONA, {
    payments: [{ id: 'pay_g', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'FORMS').money(moneyForm('p1', [{ id: 'pay_g', amount: 900 }]));
  check(db.payments[0].amount === 200, 'محاولة تعديل مدخل حد تاني من «تعديل الفلوس» اترفضت', '=' + db.payments[0].amount);
}

// ---------------------------------------------------------------- ٣) الدكتور يعدّل قبل وبعد
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }],
    payments: [{ id: 'pay_h', patientId: 'p1', amount: 200, date: '2027-01-02', by: 'أشرف', byUid: ASHRAF.id, status: 'pending' }]
  });
  call(ctx, 'FORMS').payEdit(editForm('pay_h', 180));
  check(db.payments[0].amount === 180, 'الدكتور عدّل المبلغ قبل التأكيد', '=' + db.payments[0].amount);
  check(num(ctx, 'patientPaid("p1")') === 0, 'ولسه مش محسوب قبل التأكيد', '=' + num(ctx, 'patientPaid("p1")'));
  call(ctx, 'ACTIONS').payConfirm({ dataset: { id: 'pay_h' } });
  check(num(ctx, 'patientPaid("p1")') === 180, 'وبعد التأكيد دخل بالمبلغ المعدّل', '=' + num(ctx, 'patientPaid("p1")'));
  call(ctx, 'FORMS').payEdit(editForm('pay_h', 200));
  check(db.payments[0].amount === 200, 'والدكتور عدّله تاني بعد التأكيد', '=' + db.payments[0].amount);
  check(num(ctx, 'patientPaid("p1")') === 200, 'والحساب اتحدّث على طول', '=' + num(ctx, 'patientPaid("p1")'));
}

// ---------------------------------------------------------------- ١٢) «خلص» من المساعد
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, {
    bookings: [{ id: 'b1', patientId: 'p1', patientName: 'مريض اختبار', date: '2027-01-02', status: 'booked', serviceName: 'حشو', serviceId: 's1', price: 500, items: [], notes: '' }]
  });
  const line = { dataset: { sid: 's1' }, querySelector: sel => (sel === '.svc-name' ? { value: 'حشو' } : sel === '.svc-price' ? { value: '500' } : { value: '' }) };
  const box = { querySelectorAll: sel => (sel === '[data-svc-line]' ? [line] : []), querySelector: () => null };
  const form = {
    dataset: { id: 'b1' },
    __fields: { paid: '200', method: 'كاش', date: '2027-01-02' },
    querySelector: sel => (sel === '[data-svc-editor]' ? box : sel === '#ckFuText' ? { value: '' } : null),
    querySelectorAll: () => []
  };
  call(ctx, 'FORMS').checkout(form);
  const p = db.payments[0] || {};
  check(p.status === 'pending', 'دفعة «خلص» من المساعد بقت مستنية تأكيد', String(p.status));
  check(num(ctx, 'patientPaid("p1")') === 0, 'ومش داخلة في الحساب', '=' + num(ctx, 'patientPaid("p1")'));
  check(num(ctx, 'visitPaid("vb1")') === 0, 'والزيارة لسه مش مدفوعة في الأرقام', '=' + num(ctx, 'visitPaid("vb1")'));
  check(num(ctx, 'pendingForVisit("vb1").length') === 1, 'وفي جدول الزيارات بتتحسب «بانتظار التأكيد»', '=' + num(ctx, 'pendingForVisit("vb1").length'));
}
// الدكتور «خلص»: زي ما هو
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, {
    bookings: [{ id: 'b1', patientId: 'p1', patientName: 'مريض اختبار', date: '2027-01-02', status: 'booked', serviceName: 'حشو', serviceId: 's1', price: 500, items: [], notes: '' }]
  });
  const line = { dataset: { sid: 's1' }, querySelector: sel => (sel === '.svc-name' ? { value: 'حشو' } : sel === '.svc-price' ? { value: '500' } : { value: '' }) };
  const box = { querySelectorAll: sel => (sel === '[data-svc-line]' ? [line] : []), querySelector: () => null };
  call(ctx, 'FORMS').checkout({
    dataset: { id: 'b1' },
    __fields: { paid: '200', method: 'كاش', date: '2027-01-02' },
    querySelector: sel => (sel === '[data-svc-editor]' ? box : sel === '#ckFuText' ? { value: '' } : null),
    querySelectorAll: () => []
  });
  check((db.payments[0] || {}).status === undefined, 'دفعة «خلص» من الدكتور من غير انتظار', String((db.payments[0] || {}).status));
  check(num(ctx, 'patientPaid("p1")') === 200, 'ودخلت الحساب على طول', '=' + num(ctx, 'patientPaid("p1")'));
}

// ---------------------------------------------------------------- القديم مايتغيّرش
{
  const ctx = ctxFor();
  seed(ctx, DOCTOR, {
    visits: [{ id: 'v1', patientId: 'p1', date: '2026-12-20', price: 500, items: [] }],
    payments: [{ id: 'pay_old', patientId: 'p1', amount: 200, date: '2026-12-20', method: 'كاش', by: 'أشرف' }]
  });
  check(num(ctx, 'patientPaid("p1")') === 200, 'الدفعة القديمة اللي مالهاش حالة لسه محسوبة', '=' + num(ctx, 'patientPaid("p1")'));
  check(call(ctx, 'payStatus(db.payments[0])') === 'confirmed', 'وبتتقرا «مؤكدة»', String(call(ctx, 'payStatus(db.payments[0])')));
  check(call(ctx, 'payEditable(db.payments[0])') === true, 'والدكتور بيقدر يعدّلها', '');
}

// ---------------------------------------------------------------- شاشة المساعد فيها تنبيه
{
  const ctx = ctxFor();
  seed(ctx, ASHRAF, { visits: [] });
  const html = str(ctx, 'paymentModal') === '' ? '' : '';
  // paymentModal بيفتح مودال (openModal بيلمس DOM)، فبنتأكد من النص من المصدر مباشرة
  const source = src;
  check(source.includes('المبلغ بيتحفظ على طول، وبيبان «مدفوع — بانتظار التأكيد»'), 'شاشة الدفعة بتقول للمساعد إنها بانتظار التأكيد');
  check(source.includes('حفظ — بانتظار التأكيد'), 'وزرار الحفظ بيقولها بالاسم');
}

// ---------------------------------------------------------------- ٧) سعر الزيارة والخصم للدكتور بس
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, { visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }] });
  call(ctx, 'FORMS').money(moneyForm('p1', [{ id: 'v1', amount: 300, kind: 'visit' }]));
  check(db.visits[0].price === 500, 'المساعد مايقدرش يعدّل سعر الزيارة', '=' + db.visits[0].price);
  check(num(ctx, 'patientBalance("p1")') === 500, 'والرصيد ما اتغيّرش', '=' + num(ctx, 'patientBalance("p1")'));
  check(str(ctx, '__toast').includes('للدكتور'), 'وبيقوله إن ده للدكتور', str(ctx, '__toast'));
}
{
  const ctx = ctxFor();
  const db = seed(ctx, ASHRAF, { visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }] });
  const discForm = { dataset: { id: 'p1' }, __fields: { amount: '200', date: '2027-01-02', note: 'خصم' }, querySelector: () => null, querySelectorAll: () => [] };
  call(ctx, 'FORMS').discount(discForm);
  check((db.discounts || []).length === 0, 'المساعد مايقدرش يحط خصم', 'خصومات=' + (db.discounts || []).length);
  check(num(ctx, 'patientBalance("p1")') === 500, 'والرصيد ما اتغيّرش بالخصم', '=' + num(ctx, 'patientBalance("p1")'));
  check(str(ctx, '__toast').includes('للدكتور'), 'وبيقوله إن الخصم للدكتور', str(ctx, '__toast'));
  call(ctx, 'ACTIONS').delDiscount({ dataset: { id: 'd1' } });
  check((db.discounts || []).length === 0, 'ومايمسحش خصم موجود كمان', '');
}
// الدكتور لسه بيعمل الاتنين عادي
{
  const ctx = ctxFor();
  const db = seed(ctx, DOCTOR, { visits: [{ id: 'v1', patientId: 'p1', date: '2027-01-02', price: 500, items: [] }] });
  call(ctx, 'FORMS').money(moneyForm('p1', [{ id: 'v1', amount: 300, kind: 'visit' }]));
  check(db.visits[0].price === 300, 'الدكتور بيعدّل سعر الزيارة', '=' + db.visits[0].price);
  call(ctx, 'FORMS').discount({ dataset: { id: 'p1' }, __fields: { amount: '100', date: '2027-01-02', note: 'خصم' }, querySelector: () => null, querySelectorAll: () => [] });
  check((db.discounts || []).length === 1, 'والدكتور بيحط خصم', 'خصومات=' + (db.discounts || []).length);
  check(num(ctx, 'patientBalance("p1")') === 200, 'والرصيد اتحسب بالاتنين (٣٠٠ − خصم ١٠٠)', '=' + num(ctx, 'patientBalance("p1")'));
}
// وسعر الخدمة في شاشة الزيارة مقفول للمساعد ومفتوح للدكتور
{
  const src2 = src;
  check(src2.includes("lockPrice: canMoney && !bossMoney"), 'شاشة الزيارة بتقفل السعر على المساعد');
  check(src2.includes("readonly title=\"سعر الخدمة من القايمة"), 'وحقل السعر بيبقى مقروء بس');
  check(src2.includes("lockPrice ? '' : `<label class=\"field svc-disc-field\">"), 'وحقل الخصم بيتشال من شاشة الزيارة للمساعد');
}

console.log(bad ? '\n' + bad + ' FAIL' : '\nكل الفحوصات PASS');
process.exit(bad ? 1 : 0);
