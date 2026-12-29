// فحص وقت الصفحة (12 ساعة بص/م) — بيقرا الدوال الحقيقية من clinic-web/app.js نفسها
// (h12 / fmtTime / fmtHM) بالاسم مع مطابقة الأقواس، ويشغّلها. مفيش نسخة تانية من
// المنطق هنا: لو الصفحة اتعدلت، الفحص بيقيس الجديد.
import fs from 'node:fs';

// الاستعمال: node gate/check_page_12h.mjs [path/to/clinic-app/app.js]
const FILE = process.argv[2] || process.env.APP_JS || 'app.js';
const src = fs.readFileSync(FILE, 'utf8');

function grab(name) {
  const start = src.indexOf('function ' + name + '(');
  if (start < 0) throw new Error('مش لاقي الدالة ' + name + ' في app.js');
  let depth = 0, i = src.indexOf('{', start);
  for (let j = i; j < src.length; j++) {
    if (src[j] === '{') depth++;
    else if (src[j] === '}') { depth--; if (depth === 0) return src.slice(start, j + 1); }
  }
  throw new Error('قوسين ' + name + ' مش مقفولين');
}

const code = [grab('h12'), grab('fmtTime'), grab('fmtHM')].join('\n');
const factory = new Function(code + '\nreturn { h12, fmtTime, fmtHM };');
const { fmtTime, fmtHM } = factory();

const TWELVE = /^(1[0-2]|[1-9]):[0-5][0-9]\u00A0[صم]$/;
const want = (h, m) => {
  const h12 = h % 12 === 0 ? 12 : h % 12;
  return h12 + ':' + String(m).padStart(2, '0') + '\u00A0' + (h < 12 ? 'ص' : 'م');
};

let checks = 0, fails = 0;
const fail = (where, got, why) => { fails++; console.log(`FAIL\t${where}\t"${got}"\t${why}`); };
const expect = (where, got, w) => { checks++; if (got !== w) fail(where, got, 'المتوقع "' + w + '"'); };
const expectShape = (where, got) => { checks++; if (!TWELVE.test(got)) fail(where, got, 'مش ساعة 12 بص/م'); };

// ١) كل دقيقة في اليوم على النص الخام اللي الصفحة بتقراه من مستند الحجز.
for (let h = 0; h < 24; h++) for (let m = 0; m < 60; m++) {
  const raw = String(h).padStart(2, '0') + ':' + String(m).padStart(2, '0');
  const got = fmtTime(raw);
  expectShape('fmtTime(' + raw + ')', got);
  expect('fmtTime(' + raw + ')', got, want(h, m));
  checks++; if (h >= 13 && got.includes(h + ':')) fail('fmtTime(' + raw + ')', got, 'ساعة 24 ظاهرة');
}

// ٢) نص متعلم عليه ص/م أصلاً مايتقلبش (العطل اللي كان بيمسك 4:00 م ويطلعها ص).
for (const s of ['4:00 م', '12:30 ص', '11:59 م', '9:05 ص']) expect('fmtTime(' + s + ')', fmtTime(s), s.replace(/\s/, '\u00A0'));

// ٣) أرقام عربية-هندية من جهاز لغته عربي.
expect('fmtTime(١٦:٣٠)', fmtTime('١٦:٣٠'), '4:30\u00A0م');
expect('fmtTime(٠٠:٠٥)', fmtTime('٠٠:٠٥'), '12:05\u00A0ص');

// ٤) ISO كامل (fmtHM) — كل ساعة.
for (let h = 0; h < 24; h++) {
  const d = new Date(2026, 11, 29, h, 42, 0);
  const got = fmtHM(d);
  expectShape('fmtHM(' + h + ':42)', got);
  expect('fmtHM(' + h + ':42)', got, want(h, 42));
}
expect('fmtTime(2026-12-29T16:30:00)', fmtTime('2026-12-29T16:30:00'), '4:30\u00A0م');

console.log('----');
console.log('checks: ' + checks + '   fails: ' + fails);
process.exit(fails ? 1 : 0);
