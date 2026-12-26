#!/usr/bin/env node
/*
 * فحص الساعة 12 ساعة في الصفحة.
 *
 * بياخد الدوال الحقيقية من app.js بالاسم (h12, fmtTime, fmtHM, fmtStamp) ويشغّلها،
 * وبعدين يحكم على مخرجاتها. الحكم نفسه بيتجرّب على منسّق مكسور (24 ساعة) لازم يفشل —
 * الفحص اللي مابيفشلش مش فحص.
 *
 *   node tools/time12_check.js          # اقرا النتيجة
 *   node tools/time12_check.js --strict # اقف أحمر لو فيه مشكلة
 */
'use strict';
const fs = require('fs');
const path = require('path');

const SRC = path.join(__dirname, '..', 'app.js');
const NB = '\u00A0';

function extract(source, name) {
  const start = source.indexOf('function ' + name + '(');
  if (start < 0) throw new Error('function ' + name + ' not found in app.js');
  let i = source.indexOf('{', start), depth = 0;
  for (let j = i; j < source.length; j++) {
    if (source[j] === '{') depth++;
    else if (source[j] === '}') { depth--; if (depth === 0) return source.slice(start, j + 1); }
  }
  throw new Error('unbalanced braces in ' + name);
}

function load(source) {
  const src = ['h12', 'fmtTime', 'fmtHM', 'fmtStamp'].map(n => extract(source, n)).join('\n');
  return new Function(src + '\nreturn { h12: h12, fmtTime: fmtTime, fmtHM: fmtHM, fmtStamp: fmtStamp };')();
}

// ---- الحكم: أي وقت معروض لازم يكون ساعة 1..12 وبعده ص/م بمسافة غير قابلة للكسر ----
function assert12(where, shown) {
  const m = /^(\d{1,2}):(\d{2})\u00A0(ص|م)$/.exec(shown);
  if (!m) throw new Error(where + ': «' + shown + '» مش 12 ساعة بصيغة ص/م');
  const h = Number(m[1]);
  if (h < 1 || h > 12) throw new Error(where + ': الساعة ' + h + ' بره 1..12 في «' + shown + '»');
  if (/^(0\d|1[3-9]|2[0-3]):/.test(shown)) throw new Error(where + ': 24 ساعة في «' + shown + '»');
}

function run(api, strict) {
  const bad = [];
  const check = (where, fn, want) => {
    let got;
    try { got = fn(); } catch (e) { bad.push(where + ': ' + e.message); return; }
    if (want !== undefined) {
      if (got !== want) bad.push(where + ': «' + got + '» ≠ «' + want + '»');
      return;
    }
    try { assert12(where, got); } catch (e) { bad.push(e.message); }
  };

  check('fmtTime 16:00', () => api.fmtTime('16:00'), '4:00' + NB + 'م');
  check('fmtTime 00:05', () => api.fmtTime('00:05'), '12:05' + NB + 'ص');
  check('fmtTime 12:00', () => api.fmtTime('12:00'), '12:00' + NB + 'م');
  check('fmtTime 09:30', () => api.fmtTime('09:30'), '9:30' + NB + 'ص');
  check('fmtTime 23:59', () => api.fmtTime('23:59'), '11:59' + NB + 'م');
  check('fmtTime نص 12 ساعة أصلاً', () => api.fmtTime('4:00 م'), '4:00' + NB + 'م');
  // القيمة اللي أصلاً معاها ص/م: العلامة هي الحكم. «12:30 ص» ممنوع تبقى «12:30 م»،
  // والساعة بره 1..12 بتتظبط والعلامة بتفضل.
  check('fmtTime 12:30 ص', () => api.fmtTime('12:30 ص'), '12:30' + NB + 'ص');
  check('fmtTime 12:30 م', () => api.fmtTime('12:30 م'), '12:30' + NB + 'م');
  check('fmtTime 0:30 ص', () => api.fmtTime('0:30 ص'), '12:30' + NB + 'ص');
  check('fmtTime 16:30 م', () => api.fmtTime('16:30 م'), '4:30' + NB + 'م');
  check('fmtTime 4:00 ص', () => api.fmtTime('4:00 ص'), '4:00' + NB + 'ص');
  check('fmtTime فاضي', () => api.fmtTime(''), '—');
  check('fmtTime مفيش', () => api.fmtTime(null), '—');
  check('fmtTime كلام', () => api.fmtTime('كلام'), '—');

  const at = new Date(2026, 11, 26, 16, 5, 0);
  check('fmtHM ISO 16:05', () => api.fmtHM(at.toISOString()), '4:05' + NB + 'م');
  check('fmtStamp 16:05', () => api.fmtStamp(at.toISOString()), '26/12 4:05' + NB + 'م');
  check('fmtStamp نص الليل', () => api.fmtStamp(new Date(2026, 11, 26, 0, 5).toISOString()), '26/12 12:05' + NB + 'ص');

  // كل ساعة في اليوم
  for (let h = 0; h < 24; h++) {
    const hh = (h < 10 ? '0' : '') + h + ':07';
    check('fmtTime ' + hh, () => api.fmtTime(hh));
  }
  return bad;
}

// ---- الفحص بيثبت نفسه: منسّق مكسور لازم يفشل ----
function selftest() {
  const broken = {
    h12: h => h,
    fmtTime: t => String(t).slice(0, 5),                       // اللي كان بيعمل slice
    fmtHM: iso => String(new Date(iso).getHours()).padStart(2, '0') + ':00',
    fmtStamp: iso => String(new Date(iso).getHours()) + ':00'
  };
  const caught = run(broken).length;
  if (caught === 0) {
    console.log('SELFTEST FAILED: الحكم بيعدّي منسّق 24 ساعة — يبقى مش حكم');
    return 2;
  }
  console.log('selftest ok: منسّق 24 ساعة اتكشف في ' + caught + ' حالة');
  return 0;
}

// ---- ومفيش مكان تاني في الصفحة بيعمل وقت بنفسه ----
function sourceScan() {
  const s = fs.readFileSync(SRC, 'utf8');
  const bad = [];
  [['toLocaleTimeString', 'toLocaleTimeString بيطبع وقت بلغة الجهاز'],
   ['.slice(11, 16)', 'slice(11,16) بيقص وقت ISO'],
   ['%H:%M', 'صيغة 24 ساعة']
  ].forEach(([needle, why]) => { if (s.includes(needle)) bad.push(why + ': ' + needle); });
  return bad;
}

const strict = process.argv.includes('--strict');
const rc = selftest();
if (rc) process.exit(rc);
const api = load(fs.readFileSync(SRC, 'utf8'));
const bad = run(api).concat(sourceScan());
if (!bad.length) { console.log('كل وقت في الصفحة 12 ساعة، وكل الساعات الـ24 عدّت'); process.exit(0); }
console.log(bad.length + ' مشكلة:');
bad.forEach(b => console.log('  ' + b));
process.exit(strict ? 1 : 0);
