// فحص «النسخة على الجهاز» في presence (١/١): عشان «الباتش وصل» تبقى رقم مش تخمين.
//
// presence/{uid} كان بيحمل uid/name/email/online/at — مفيش أي حاجة تقول الجهاز شغال
// على أنهي نسخة. الفحص ده بيتأكد إن النسخة بقت مكتوبة، ومصدرها العلامة اللي app.js
// بيحطها (`<meta name="app-version">`)، وإنها مابتكسرش حاجة لو العلامة مش موجودة.
//
//   node tools/test-presence-ver.mjs
import { readFileSync } from 'node:fs';
import { join } from 'node:path';

const ROOT = process.env.WEBROOT || process.cwd();
const SYNC = readFileSync(join(ROOT, 'firebase-sync.js'), 'utf8');
const APP = readFileSync(join(ROOT, 'app.js'), 'utf8');

let pass = 0;
const fails = [];
function check(name, cond, extra) {
  if (cond) { pass++; console.log('PASS · ' + name); }
  else { fails.push(name + (extra ? ' — ' + extra : '')); console.log('FAIL · ' + name + (extra ? ' — ' + extra : '')); }
}
function grab(src, name) {
  let at = src.indexOf('function ' + name + '(');
  if (at < 0) throw new Error('مش لاقي الدالة: ' + name);
  let i = src.indexOf('{', at), depth = 0;
  for (let j = i; j < src.length; j++) {
    if (src[j] === '{') depth++;
    else if (src[j] === '}') { depth--; if (depth === 0) return src.slice(at, j + 1); }
  }
  throw new Error('قوس مش مقفول: ' + name);
}

// العلامة اللي app.js بيحطها — نفس الاسم بالحرف
const metaName = (APP.match(/setAttribute\('name',\s*'([^']+)'\)/) || [])[1] || '';
check('app.js بيحط علامة نسخة في الصفحة', metaName === 'app-version', metaName);
check('firebase-sync بيقرا نفس الاسم', new RegExp('meta\\[name="' + metaName + '"\\]').test(SYNC));

// الدالة نفسها
const src = grab(SYNC, 'appVersionTag');
function runWith(meta) {
  const document = { querySelector: () => meta };
  return new Function('document', src + '\nreturn appVersionTag;')(document)();
}
check('بتقرا النسخة من العلامة', runWith({ getAttribute: () => '1.0.52 · 20270101N' }) === '1.0.52 · 20270101N');
check('علامة مش موجودة → نص فاضي', runWith(null) === '');
check('علامة من غير content → نص فاضي', runWith({ getAttribute: () => null }) === '');

// presence بيكتبها
const beat = grab(SYNC, 'presenceBeat');
check('presence بيكتب النسخة مع كل نبضة', /ver:\s*appVersionTag\(\)/.test(beat));
check('الحقول القديمة زي ما هي',
  ['uid:', 'name:', 'email:', 'online:', 'at:'].every((k) => beat.includes(k)));

console.log('\n' + (fails.length ? 'فشل ' + fails.length + ' من ' + (pass + fails.length) : 'كل الفحوصات PASS (' + pass + ')'));
if (fails.length) process.exit(1);
