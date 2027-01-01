// فحص «النسخ بلا فلوس» في الويب (١/١): الحساب اللي مالوش «الحسابات» ماينزّلش أسعار.
//
// المشكلة: الويب كان بيقرا `bookings` و`services` و`drugs` كامل لكل الحسابات. مستند
// الحجز فيه `price` و`items[].price`، ومستند الخدمة والدوا فيهم `price` — وفايرستور
// مابيقدرش يخفي حقل، فالمساعد كان بينزّل الأسعار في الذاكرة وهو مش شايفها.
// الحل زي التطبيق بالحرف: `bookingBrief` / `serviceBrief` / `drugBrief`.
//
// الفحص بيشتغل على الكود الحقيقي (مش نسخة):
//   node tools/test-web-brief-reads.mjs              # على الملفات اللي في الريبو
//   WEBROOT=/tmp/orig2 node tools/test-web-brief-reads.mjs   # على نسخة قبل الإصلاح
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

// ------------------------------------------------- ١) اختيار مصدر القراية
const srcFn = grab(SYNC, 'readSourceFor', true);
check('في دالة readSourceFor في firebase-sync.js', !!srcFn);
const briefMapSrc = (SYNC.match(/BRIEF_OF = (\{[^}]*\})/) || [])[1] || '{}';
const readSourceFor = srcFn
  ? new Function('BRIEF_OF', srcFn + '\nreturn readSourceFor;')(new Function('return ' + briefMapSrc)())
  : function (c) { return c; };

check('صاحب «الحسابات» بيقرا الحجوزات كاملة', readSourceFor('bookings', true) === 'bookings');
check('من غير «الحسابات» بيقرا bookingBrief', readSourceFor('bookings', false) === 'bookingBrief');
check('من غير «الحسابات» بيقرا serviceBrief', readSourceFor('services', false) === 'serviceBrief');
check('من غير «الحسابات» بيقرا drugBrief', readSourceFor('drugs', false) === 'drugBrief');
check('باقي المجموعات زي ما هي (المرضى)', readSourceFor('patients', false) === 'patients');
check('باقي المجموعات زي ما هي (الحجوزات مش موجودة؟ لأ، دي موجودة)', readSourceFor('visits', false) === 'visits');

// ------------------------------------------------- ٢) التوصيل في startSync
check('startSync بيستعمل readSourceFor',
  /const src = readSourceFor\(c, money\);/.test(SYNC));
check('الاشتراك على المصدر المختار مش على الاسم الأصلي',
  /clinicDoc\(\)\.collection\(src\)\.onSnapshot/.test(SYNC) &&
  !/clinicDoc\(\)\.collection\(c\)\.onSnapshot/.test(SYNC));
check('مجموعات الفلوس لسه بتتشال من غير «الحسابات»',
  /activeColls = money \? COLLS\.slice\(\) : COLLS\.filter/.test(SYNC) &&
  /MONEY_COLLS = \['payments', 'expenses', 'discounts', 'visits'\]/.test(SYNC));
check('الكتابة لسه على المجموعة الأصلية (write/patch مالمسهمش)',
  (() => {
    const w = SYNC.indexOf('function write(coll, id, data)');
    const p2 = SYNC.indexOf('function patch(coll, id, data)');
    const wBody = w < 0 ? '' : SYNC.slice(w, w + 700);
    const pBody = p2 < 0 ? '' : SYNC.slice(p2, p2 + 700);
    return wBody.includes('clinicDoc().collection(coll)') && pBody.includes('clinicDoc().collection(coll)')
      && !/BRIEF_OF/.test(wBody) && !/BRIEF_OF/.test(pBody);
  })());

check('التحديث اليدوي (refresh) بيقرا من نفس المصدر',
  /const src = readSourceFor\(activeColls\[i\], moneyAllowed\);/.test(SYNC) &&
  /clinicDoc\(\)\.collection\(src\)\.get\(\{ source: 'server' \}\)/.test(SYNC));
check('moneyAllowed بيتحدد من صلاحية الحساب في startSync',
  /moneyAllowed = money;/.test(SYNC));

// ------------------------------------- ٣) أسماء النسخ في الاتنين زي بعض
const briefOf = (SYNC.match(/BRIEF_OF = \{([^}]*)\}/) || [])[1] || '';
const pairs = [...briefOf.matchAll(/(\w+):\s*'(\w+)'/g)].map((m) => m[1] + '>' + m[2]);
const appBriefs = (APP.match(/const BRIEFS = \{([\s\S]*?)\};/) || [])[1] || '';
check('نفس الخريطة في app.js وfirebase-sync.js',
  pairs.length === 3 &&
  pairs.every((p) => {
    const [k, v] = p.split('>');
    return new RegExp(k + ':\\s*\\{[^}]*brief:\\s*' + "'" + v + "'").test(appBriefs);
  }), pairs.join(','));

// --------------------------------- ٤) شكل النسخة: فيها اللي الشاشة بتقراه، ومفيش فلوس
const patientNameStub = function () { return 'مريض'; };
const briefOfBooking = new Function('patientName', grab(APP, 'briefOfBooking') + '\nreturn briefOfBooking;')(patientNameStub);
const briefOfService = new Function(grab(APP, 'briefOfService') + '\nreturn briefOfService;')();
const briefOfDrug = new Function(grab(APP, 'briefOfDrug') + '\nreturn briefOfDrug;')();

const b = briefOfBooking({
  id: 'bk1', patientId: 'p1', patientName: 'أحمد', date: '2027-01-01', time: '17:30', status: 'booked',
  price: 300, discount: 50, items: [{ serviceId: 's1', name: 'كشف', price: 300 }], serviceId: 's1', serviceName: 'كشف', notes: 'ملاحظة'
});
check('نسخة الحجز: التاريخ والوقت والحالة', b.date === '2027-01-01' && b.time === '17:30' && b.status === 'booked');
check('نسخة الحجز: اسم المريض والخدمة', b.patientName === 'أحمد' && b.serviceName === 'كشف');
check('نسخة الحجز: مفيش سعر', !('price' in b) && !('discount' in b));
check('نسخة الحجز: مفيش بنود فيها أسعار', !('items' in b) && !JSON.stringify(b).includes('300'));
const s = briefOfService({ id: 's1', name: 'كشف', price: 300, active: true, order: 1 });
check('نسخة الخدمة: الاسم موجود والسعر لأ', s.name === 'كشف' && !('price' in s));
const d = briefOfDrug({ id: 'd1', name: 'بنادول', dose: '500', price: 40 });
check('نسخة الدوا: الاسم والجرعة موجودين والسعر لأ', d.name === 'بنادول' && d.dose === '500' && !('price' in d));

// ----------------------------- ٥) الشاشات اللي بتعرض فلوس من الحجز مقفولة بالصلاحية
const appLines = APP.split('\n');
const priceLines = appLines.filter((l) => /b\.price|recGross\(b\)|recDiscount\(b\)/.test(l) && /money\(/.test(l));
check('كل سطر بيعرض سعر حجز مربوط بـcan(\'accounts\')',
  priceLines.length > 0 && priceLines.every((l) => l.includes("can('accounts')")),
  priceLines.length + ' سطر');
check('شاشة الخدمات والأسعار لصاحب «الأسعار» أو الأدمن بس',
  /\$\{isAdmin \|\| can\('prices'\) \? `<div class="card">\s*\n\s*<div class="row"><h3 style="margin:0">الخدمات والأسعار/.test(APP));
check('قايمة الأدوية مابتطبعش سعر لو مش موجود (بتختفي بدل ما تطبع صفر)',
  /const pr = num\(d\.price\);/.test(APP) && /pr > 0 \? ' · ' \+ moneyTxt\(pr\) : ''/.test(APP));


// ------------------------- ٦) الطابور بيشتغل على النسخة بلا فلوس (من غير ما يقع)
{
  const recItems = new Function(grab(APP, 'recItems') + '\nreturn recItems;')();
  const recNamesText = new Function('recItems', grab(APP, 'recNamesText') + '\nreturn recNamesText;')(recItems);
  const db = { bookings: [b] };
  const todayBookings = new Function('db', 'todayISO', grab(APP, 'todayBookings') + '\nreturn todayBookings;')(db, () => '2027-01-01');
  check('الطابور بيلاقي حجز النهاردة من النسخة', todayBookings().length === 1);
  check('بنود الحجز بتتبني من serviceName من غير سعر',
    Array.isArray(recItems(b)) && recItems(b).length === 1 &&
    recItems(b)[0].name === 'كشف' && recItems(b)[0].price === 0);
  check('اسم الخدمة لسه بيظهر (fallback على serviceName)', (recNamesText(b) || b.serviceName) === 'كشف');
  const cancelled = { id: 'x', date: '2027-01-01', status: 'cancelled' };
  db.bookings.push(cancelled);
  check('الملغي لسه مستثنى من الطابور', todayBookings().length === 1);
}

console.log('\n' + (fails.length ? 'فشل ' + fails.length + ' من ' + (pass + fails.length) : 'كل الفحوصات PASS (' + pass + ')'));
if (fails.length) { fails.forEach((f) => console.log('  × ' + f)); process.exit(1); }
