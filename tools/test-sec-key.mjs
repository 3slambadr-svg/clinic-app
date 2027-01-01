// اختبار مفتاح التشفير: بنشغّل app.js في بيئة متصفح وهمية (localStorage + IndexedDB
// + WebCrypto الحقيقي من Node) وبنعيد السيناريوهات اللي بتضيّع البيانات.
//
// الفكرة: المفتاح لازم يكون **متخزّن ومتحقق منه** قبل أي كتابة مشفّرة. لو التخزين فشل،
// الكتابة تبقى نص عادي معلوم، ولسه تتقري بعد إعادة التحميل. الاختبار بيحاكي إعادة
// التحميل بعمل بيئة تانية بنفس مخزن localStorage ونفس مخزن المفاتيح.
//
// التشغيل: node tools/test-sec-key.mjs
import fs from 'node:fs';
import vm from 'node:vm';
import { webcrypto } from 'node:crypto';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const here = path.dirname(fileURLToPath(import.meta.url));
// APP_JS=/path/to/app.js بيخلّي نفس الاختبار يشتغل على نسخة تانية (مثلاً قبل الإصلاح)
const SRC = fs.readFileSync(process.env.APP_JS || path.join(here, '..', 'app.js'), 'utf8');

const TAIL = `
;globalThis.__T = (function () {
  const o = {
    ready: secReadyPromise,
    secSetText: secSetText, secGetText: secGetText, secLoadKey: secLoadKey,
    secWrite: secWrite, secRead: secRead,
    DB_KEY: DB_KEY, SEC_ENC_SUFFIX: SEC_ENC_SUFFIX
  };
  // على نسخة قديمة مفيش secInitKey/secMode/secModeWhy — الاختبار لازم يشتغل عليها برضه
  try { o.secInitKey = secInitKey; } catch (e) {}
  Object.defineProperty(o, 'mode', { get: function () { try { return secMode; } catch (e) { return 'unknown'; } } });
  Object.defineProperty(o, 'why', { get: function () { try { return secModeWhy; } catch (e) { return ''; } } });
  Object.defineProperty(o, 'chain', { get: function () { return secChain; } });
  return o;
})();
`;

function makeIdb(mode, store, log) {
  const api = {
    open(name, version) {
      const rq = { result: null, error: null };
      const later = (fn) => setTimeout(fn, 0);
      if (mode === 'open-throws') throw new Error('idb blocked by policy');
      if (mode === 'open-hangs') return rq;              // لا onsuccess ولا onerror ولا onblocked
      if (mode === 'blocked') { later(() => rq.onblocked && rq.onblocked()); return rq; }
      const db = {
        transaction() {
          return { objectStore() { return objStore(); } };
        },
      };
      function objStore() {
        return {
          get(k) {
            const r = { result: undefined, error: null };
            later(() => { r.result = store.get(k); r.onsuccess && r.onsuccess(); });
            return r;
          },
          put(v, k) {
            const r = { result: undefined, error: null };
            if (mode === 'put-fails') { later(() => { r.error = new Error('QuotaExceededError'); r.onerror && r.onerror(); }); return r; }
            if (mode === 'put-drops') { later(() => { r.onsuccess && r.onsuccess(); }); return r; } // بيقول نجح ومابيخزّنش
            later(() => { store.set(k, v); r.onsuccess && r.onsuccess(); });
            return r;
          },
        };
      }
      later(() => { rq.result = db; rq.onsuccess && rq.onsuccess(); });
      return rq;
    },
  };
  return api;
}

function makeEnv({ idb = 'ok', ls = new Map(), store = new Map(), cryptoImpl = webcrypto, log = [] } = {}) {
  const el = () => ({
    style: {}, dataset: {}, classList: { add() {}, remove() {}, contains() { return false; } },
    setAttribute() {}, appendChild() {}, remove() {}, addEventListener() {},
    querySelector() { return null; }, querySelectorAll() { return []; },
    set innerHTML(v) {}, get innerHTML() { return ''; }, textContent: '',
  });
  const document = {
    readyState: 'loading',           // يمنع init من الاشتغال: الاختبار بيمسك الدوال لوحده
    addEventListener() {}, removeEventListener() {},
    querySelector() { return null; }, querySelectorAll() { return []; },
    getElementById() { return null; }, createElement() { return el(); },
    createTextNode(t) { return { textContent: t }; },
    body: el(), head: el(), documentElement: el(),
  };
  const localStorage = {
    getItem(k) { return ls.has(k) ? ls.get(k) : null; },
    setItem(k, v) { ls.set(k, String(v)); },
    removeItem(k) { ls.delete(k); },
    key(i) { return Array.from(ls.keys())[i] ?? null; },
    get length() { return ls.size; },
  };
  const ctx = {
    console, setTimeout, clearTimeout, setInterval, clearInterval,
    TextEncoder, TextDecoder, btoa, atob,
    crypto: cryptoImpl,
    localStorage, indexedDB: makeIdb(idb, store, log),
    document, navigator: { userAgent: 'node-test', serviceWorker: undefined },
    location: { href: 'https://example.test/', search: '', hash: '', pathname: '/' },
    confirm: () => true, alert: () => {},
    DOMParser: class { parseFromString() { return { getElementById: () => null }; } },
    URL: { createObjectURL: () => 'blob:x', revokeObjectURL() {} },
    Blob: class {}, FormData: class { get() { return null; } forEach() {} },
    matchMedia: () => ({ matches: false }),
    fetch: () => Promise.reject(new Error('no-net')),
    Notification: undefined,
  };
  ctx.window = ctx;
  ctx.addEventListener = () => {};
  ctx.removeEventListener = () => {};
  ctx.globalThis = ctx;
  ctx.self = ctx;
  vm.createContext(ctx);
  vm.runInContext(SRC + TAIL, ctx, { filename: 'app.js' });
  return { ctx, ls, store };
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function settle(t) {
  for (let i = 0; i < 40; i++) {
    const ch = Object.values(t.chain || {});
    await Promise.allSettled(ch);
    await sleep(10);
    if (Object.values(t.chain || {}).every((p) => p === undefined)) break;
  }
  await sleep(30);
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log((cond ? 'PASS  ' : 'FAIL  ') + name + (cond ? '' : '  ← ' + (detail || '')));
}

const DBK = 'clinic_app_db_v1';
const PAYLOAD = JSON.stringify({ patients: [{ id: 'p1', name: 'أحمد محمود', phone: '01000000000' }], visits: [] });

// ---------- 1) الحالة العادية: مفتاح بيتخزن، الكتابة مشفّرة، وبعد إعادة التحميل بتتقري ----------
{
  const env = makeEnv({ idb: 'ok' });
  const t = env.ctx.__T;
  await t.ready;
  check('1a الوضع الافتراضي = تشفير', t.mode === 'enc', 'mode=' + t.mode + ' why=' + t.why);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  const enc = env.ls.get(DBK + '.enc');
  check('1b اتكتب مشفّر', !!enc && enc.startsWith('v1.'), String(enc).slice(0, 20));
  check('1c مفيش نص عادي', !env.ls.has(DBK), 'plain present');

  const env2 = makeEnv({ idb: 'ok', ls: env.ls, store: env.store });
  const t2 = env2.ctx.__T;
  await t2.ready;
  check('1d بعد إعادة التحميل: نفس الوضع', t2.mode === 'enc', 'mode=' + t2.mode);
  check('1e البيانات اتقرت زي ما هي', t2.secGetText(DBK) === PAYLOAD, String(t2.secGetText(DBK)).slice(0, 40));
}

// ---------- 2) IDB بيرفض الكتابة (put) ----------
{
  const env = makeEnv({ idb: 'put-fails' });
  const t = env.ctx.__T;
  await t.ready;
  check('2a الوضع = نص عادي لما الكتابة تفشل', t.mode === 'plain', 'mode=' + t.mode + ' why=' + t.why);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  check('2b مفيش مشفّر اتكتب', !env.ls.has(DBK + '.enc'), 'enc present');
  check('2c اتكتب نص عادي', env.ls.get(DBK) === PAYLOAD, String(env.ls.get(DBK)).slice(0, 30));

  const env2 = makeEnv({ idb: 'put-fails', ls: env.ls, store: env.store });
  const t2 = env2.ctx.__T;
  await t2.ready;
  check('2d بعد إعادة التحميل البيانات موجودة', t2.secGetText(DBK) === PAYLOAD, String(t2.secGetText(DBK)).slice(0, 40));
}

// ---------- 3) IDB بيرمي عند الفتح ----------
{
  const env = makeEnv({ idb: 'open-throws' });
  const t = env.ctx.__T;
  await t.ready;
  check('3a الوضع = نص عادي لما IDB يرمي', t.mode === 'plain', 'mode=' + t.mode);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  const env2 = makeEnv({ idb: 'open-throws', ls: env.ls, store: env.store });
  const t2 = env2.ctx.__T;
  await t2.ready;
  check('3b بعد إعادة التحميل البيانات موجودة', t2.secGetText(DBK) === PAYLOAD, String(t2.secGetText(DBK)).slice(0, 40));
}

// ---------- 4) IDB معلّق (مابيردش خالص) ----------
{
  const t0 = Date.now();
  const env = makeEnv({ idb: 'open-hangs' });
  const t = env.ctx.__T;
  const timeout = new Promise((r) => setTimeout(() => r('timeout'), 12000));
  const r = await Promise.race([t.ready.then(() => 'ok'), timeout]);
  const took = Date.now() - t0;
  check('4a الفتح مابيتعلّقش (بينتهي في أقل من 10 ثواني)', r === 'ok' && took < 10000, r + ' after ' + took + 'ms');
  check('4b الوضع = نص عادي', t.mode === 'plain', 'mode=' + t.mode + ' why=' + t.why);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  check('4c اتكتب نص عادي', env.ls.get(DBK) === PAYLOAD, String(env.ls.get(DBK)).slice(0, 30));
}

// ---------- 5) IDB blocked ----------
{
  const env = makeEnv({ idb: 'blocked' });
  const t = env.ctx.__T;
  await Promise.race([t.ready, sleep(8000)]);
  check('5a blocked = نص عادي', t.mode === 'plain', 'mode=' + t.mode + ' why=' + t.why);
}

// ---------- 6) مفيش WebCrypto ----------
{
  const env = makeEnv({ idb: 'ok', cryptoImpl: { getRandomValues: (a) => a } });
  const t = env.ctx.__T;
  await t.ready;
  check('6a مفيش WebCrypto = نص عادي', t.mode === 'plain', 'mode=' + t.mode + ' why=' + t.why);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  check('6b اتكتب نص عادي', env.ls.get(DBK) === PAYLOAD, String(env.ls.get(DBK)).slice(0, 30));
}

// ---------- 7) put بيقول نجح ومابيخزّنش (مفتاح مش مضمون) ----------
{
  const env = makeEnv({ idb: 'put-drops' });
  const t = env.ctx.__T;
  await t.ready;
  check('7a مفتاح مش متخزّن فعلًا = نص عادي', t.mode === 'plain', 'mode=' + t.mode + ' why=' + t.why);
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  check('7b مفيش مشفّر اتكتب', !env.ls.has(DBK + '.enc'), 'enc present');
  const env2 = makeEnv({ idb: 'put-drops', ls: env.ls, store: env.store });
  const t2 = env2.ctx.__T;
  await t2.ready;
  check('7c بعد إعادة التحميل البيانات موجودة', t2.secGetText(DBK) === PAYLOAD, String(t2.secGetText(DBK)).slice(0, 40));
}

// ---------- 8) مشفّر قديم مفتاحه ضاع + كتابة جديدة: الجديد مابيتغطاش ----------
{
  const env = makeEnv({ idb: 'ok' });
  const t = env.ctx.__T;
  await t.ready;
  t.secSetText(DBK, PAYLOAD);
  await settle(t);
  const oldBlob = env.ls.get(DBK + '.enc');
  check('8a في مشفّر قديم', !!oldBlob);

  // "إعادة تحميل" بمفتاح جديد (IDB اتفضّى) — المشفّر القديم بقى مش بيتفك
  const env2 = makeEnv({ idb: 'ok', ls: env.ls, store: new Map() });
  const t2 = env2.ctx.__T;
  await t2.ready;
  const fresh = JSON.stringify({ patients: [{ id: 'p2', name: 'مريض جديد' }] });
  t2.secSetText(DBK, fresh);
  await settle(t2);
  check('8b القديم اتحفظ على جنب', !!env2.ls.get(DBK + '.enc.unreadable'), 'no .unreadable');
  check('8c الجديد هو اللي بيتقري في نفس الجلسة', t2.secGetText(DBK) === fresh);

  const env3 = makeEnv({ idb: 'ok', ls: env2.ls, store: env2.store });
  const t3 = env3.ctx.__T;
  await t3.ready;
  check('8d بعد إعادة التحميل الجديد هو اللي ظاهر', t3.secGetText(DBK) === fresh, String(t3.secGetText(DBK)).slice(0, 50));
}

// ---------- 9) نص عادي قديم بيترحّل لتشفير ويتشال ----------
{
  const ls = new Map([[DBK, PAYLOAD]]);
  const env = makeEnv({ idb: 'ok', ls });
  const t = env.ctx.__T;
  await t.ready;
  check('9a النص القديم اتقرا', t.secGetText(DBK) === PAYLOAD);
  check('9b اتحوّل لمشفّر', !!env.ls.get(DBK + '.enc') && !env.ls.has(DBK), 'enc=' + !!env.ls.get(DBK + '.enc') + ' plain=' + env.ls.has(DBK));
  const env2 = makeEnv({ idb: 'ok', ls: env.ls, store: env.store });
  const t2 = env2.ctx.__T;
  await t2.ready;
  check('9c بعد إعادة التحميل زي ما هو', t2.secGetText(DBK) === PAYLOAD);
}

const bad = results.filter((r) => !r.ok);
console.log('\n' + (results.length - bad.length) + '/' + results.length + ' نجح');
process.exit(bad.length ? 1 : 0);
