// فحص حدود الفلوس قبل الاسترجاع — بيحمّل firebase-sync.js زي المتصفح (window بس)
import { readFileSync } from 'node:fs';
import vm from 'node:vm';

const src = readFileSync(new URL('../firebase-sync.js', import.meta.url), 'utf8');
const win = { FIREBASE_CONFIG: { apiKey: 'x', projectId: 'y', appId: 'z' } };
const ctx = { window: win, document: { querySelector: () => null, head: { appendChild() {} }, createElement: () => ({}) }, console, setTimeout, clearTimeout, setInterval, clearInterval };
ctx.globalThis = ctx;
vm.createContext(ctx);
vm.runInContext(src, ctx);
const C = win.Cloud;
if (!C || typeof C.boundsProblems !== 'function') { console.error('FAIL: Cloud.boundsProblems مش موجود'); process.exit(1); }

const cases = [
  { name: 'دفعة سليمة', docs: [{ coll: 'payments', id: 'p1', data: { amount: 500 } }], want: 0 },
  { name: 'دفعة بالسالب', docs: [{ coll: 'payments', id: 'p2', data: { amount: -5 } }], want: 1 },
  { name: 'دفعة نص مش رقم', docs: [{ coll: 'payments', id: 'p3', data: { amount: 'abc' } }], want: 1 },
  { name: 'دفعة أكبر من ١٠٠٬٠٠٠', docs: [{ coll: 'payments', id: 'p4', data: { amount: 100001 } }], want: 1 },
  { name: 'دفعة ١٠٠٬٠٠٠ بالظبط', docs: [{ coll: 'payments', id: 'p5', data: { amount: 100000 } }], want: 0 },
  { name: 'زيارة مجانية price=0 discount=400', docs: [{ coll: 'visits', id: 'v1', data: { price: 0, discount: 400 } }], want: 0 },
  { name: 'زيارة بسعر سالب', docs: [{ coll: 'visits', id: 'v2', data: { price: -50, discount: 0 } }], want: 1 },
  { name: 'خصم سالب', docs: [{ coll: 'discounts', id: 'd1', data: { amount: -1 } }], want: 1 },
  { name: 'مصروف سليم', docs: [{ coll: 'expenses', id: 'e1', data: { amount: 1200 } }], want: 0 },
  { name: 'مجموعة مش فلوس', docs: [{ coll: 'patients', id: 'x1', data: { name: 'محمد', phone: '0100' } }], want: 0 },
  { name: 'مستند من غير الحقل', docs: [{ coll: 'payments', id: 'p6', data: { note: 'قديم' } }], want: 0 }
];

let bad = 0;
for (const c of cases) {
  const got = C.boundsProblems(c.docs);
  const ok = got.length === c.want;
  if (!ok) bad++;
  console.log((ok ? 'PASS' : 'FAIL') + ' · ' + c.name + ' · متوقع ' + c.want + ' وطلع ' + got.length + (got[0] ? ' (' + got[0].why + ')' : ''));
}
// الرسالة اللي بتوصل للمستخدم لازم تسمّي المجموعة والعدد
const many = C.boundsProblems([
  { coll: 'payments', id: 'a', data: { amount: -1 } },
  { coll: 'payments', id: 'b', data: { amount: -2 } },
  { coll: 'expenses', id: 'c', data: { amount: 999999 } }
]);
console.log('المجموع: ' + many.length + ' · المجموعات: ' + [...new Set(many.map(x => x.coll))].join(','));
console.log(bad ? 'RESULT: FAIL ' + bad : 'RESULT: PASS ' + cases.length + '/' + cases.length);
process.exit(bad ? 1 : 0);
