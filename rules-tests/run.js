#!/usr/bin/env node
'use strict';
/* ============================================================================
   اختبارات قواعد أمان Firestore — على محاكي محلي (emulator) بس.
   مفيش أي اتصال بالسحابة الحقيقية، ومفيش أي نشر للقواعد.

   التشغيل:
     node rules-tests/run.js                      # يختبر ../firestore.rules
     RULES_FILE=/path/to/firestore.rules node rules-tests/run.js

   المطلوب: java (11 أو أحدث). أول تشغيل بينزّل جرة المحاكي (~63 ميجا) في
   ~/.cache/firestore-emulator.jar، أو حدّد مسارها بـ FIRESTORE_EMULATOR_JAR.

   ليه REST مش @firebase/rules-unit-testing: صفر اعتماديات (مفيش npm install)،
   والمحاكي بيرجّع رقم السطر اللي رفض الكتابة، وده اللي بنطبعه في الفشل.
   نفس المحاكي الرسمي (cloud-firestore-emulator) هو اللي بيقيّم القواعد.
   ========================================================================== */

const { spawn } = require('child_process');
const crypto = require('crypto');
const fs = require('fs');
const https = require('https');
const net = require('net');
const os = require('os');
const path = require('path');

const PROJECT = 'clinic-rules-test';
const RULES_FILE = process.env.RULES_FILE || path.join(__dirname, '..', 'firestore.rules');
const JAR = process.env.FIRESTORE_EMULATOR_JAR || path.join(os.homedir(), '.cache', 'firestore-emulator.jar');
const JAR_URL = process.env.FIRESTORE_EMULATOR_URL ||
  'https://storage.googleapis.com/firebase-preview-drop/emulator/cloud-firestore-emulator-v1.19.8.jar';

const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url');

/* ------------------------------ auth tokens ------------------------------ */
// The emulator doesn't verify JWT signatures: it reads the claims from the payload.
function tokenFor(who) {
  if (!who) return null;
  if (typeof who === 'string') throw new Error('unknown identity ' + who);
  const now = Math.floor(Date.now() / 1000);
  const payload = Object.assign({
    sub: who.uid, user_id: who.uid, aud: PROJECT,
    iss: 'https://securetoken.google.com/' + PROJECT,
    iat: now, exp: now + 3600, auth_time: now,
    firebase: { sign_in_provider: 'password' }
  }, who.claims || {});
  return b64({ alg: 'none', typ: 'JWT' }) + '.' + b64(payload) + '.';
}

/* -------------------------------- http ---------------------------------- */
function makeClient(port) {
  const base = `http://127.0.0.1:${port}/v1/projects/${PROJECT}/databases/(default)/documents/`;
  return async function request(method, docPath, opts = {}) {
    const url = new URL(base + docPath);
    if (opts.create) url.searchParams.set('currentDocument.exists', 'false');
    const headers = { 'Content-Type': 'application/json' };
    if (opts.token) headers.Authorization = 'Bearer ' + opts.token;
    const res = await fetch(url, {
      method, headers,
      body: opts.fields ? JSON.stringify({ fields: opts.fields }) : undefined
    });
    const text = await res.text();
    let detail = '';
    try { detail = JSON.parse(text).error.message || ''; } catch (e) { detail = ''; }
    return { status: res.status, detail: detail.replace(/\s+/g, ' ').trim() };
  };
}

/* ------------------------------ emulator -------------------------------- */
function freePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.unref();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const p = srv.address().port;
      srv.close(() => resolve(p));
    });
  });
}

function download(url, dest, redirects = 0) {
  return new Promise((resolve, reject) => {
    if (redirects > 5) return reject(new Error('too many redirects'));
    https.get(url, (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location) {
        res.resume();
        return download(res.headers.location, dest, redirects + 1).then(resolve, reject);
      }
      if (res.statusCode !== 200) { res.resume(); return reject(new Error('HTTP ' + res.statusCode)); }
      fs.mkdirSync(path.dirname(dest), { recursive: true });
      const tmp = dest + '.part';
      const out = fs.createWriteStream(tmp);
      res.pipe(out);
      out.on('finish', () => out.close(() => { fs.renameSync(tmp, dest); resolve(); }));
      out.on('error', reject);
    }).on('error', reject);
  });
}

async function ensureJar() {
  if (fs.existsSync(JAR) && fs.statSync(JAR).size > 1000000) return;
  console.log('بننزّل جرة المحاكي مرة واحدة: ' + JAR_URL);
  await download(JAR_URL, JAR);
  console.log('خلص التنزيل: ' + JAR);
}

async function waitUp(port, ms) {
  const deadline = Date.now() + ms;
  while (Date.now() < deadline) {
    try {
      const r = await fetch(`http://127.0.0.1:${port}/`);
      await r.text();
      return true;
    } catch (e) { /* not yet */ }
    await new Promise((r) => setTimeout(r, 250));
  }
  return false;
}

async function startEmulator() {
  await ensureJar();
  const port = await freePort();
  const log = [];
  const proc = spawn('java', ['-jar', JAR, '--rules=' + RULES_FILE, '--port=' + port], { stdio: ['ignore', 'pipe', 'pipe'] });
  proc.stdout.on('data', (d) => log.push(String(d)));
  proc.stderr.on('data', (d) => log.push(String(d)));
  proc.on('exit', (code) => { if (code !== 0 && code !== null) log.push('emulator exited ' + code); });
  const up = await waitUp(port, 45000);
  if (!up) {
    proc.kill('SIGKILL');
    throw new Error('المحاكي ماقلعش. آخر اللوج:\n' + log.join('').slice(-2000));
  }
  return { proc, port, log };
}

/* -------------------------------- runner -------------------------------- */
async function main() {
  if (!fs.existsSync(RULES_FILE)) throw new Error('مفيش ملف قواعد: ' + RULES_FILE);
  const rulesText = fs.readFileSync(RULES_FILE, 'utf8');
  const sha = crypto.createHash('sha256').update(rulesText).digest('hex');
  const lines = rulesText.split('\n').length;

  const { seed, identities, groups } = require('./cases.js');
  const emu = await startEmulator();
  const req = makeClient(emu.port);
  const OWNER = 'owner'; // the emulator's admin bypass — used only to seed fixtures

  const started = new Date();
  const results = [];
  try {
    // 1) seed fixtures
    for (const doc of seed) {
      const r = await req('PATCH', doc.path, { fields: doc.fields, token: OWNER, create: true });
      if (r.status !== 200) throw new Error('seed failed: ' + doc.path + ' → ' + r.status + ' ' + r.detail);
    }

    // 2) run every case
    for (const group of groups) {
      for (const t of group.tests) {
        const who = typeof t.as === 'string' ? identities[t.as] : t.as;
        const token = tokenFor(who);
        let r;
        if (t.read) r = await req('GET', t.read, { token });
        else if (t.del) r = await req('DELETE', t.del, { token });
        else r = await req('PATCH', t.write, { fields: t.fields || {}, token, create: !!t.create });

        let outcome;
        if (r.status === 200) outcome = 'allow';
        else if (r.status === 403) outcome = 'deny';
        else outcome = 'error:' + r.status;

        const ok = outcome === t.expect;
        results.push({
          group: group.name, name: t.name, expect: t.expect, got: outcome, ok,
          detail: ok ? '' : (r.detail || ('HTTP ' + r.status)),
          ruleLine: t.ruleLine || ''
        });
      }
    }
  } finally {
    emu.proc.kill('SIGKILL');
  }

  /* ------------------------------ report ------------------------------- */
  const W = { allow: 'يتسمح', deny: 'يترفض' };
  console.log('');
  console.log('══════ اختبارات قواعد Firestore (محاكي محلي) ══════');
  console.log(`الملف: ${path.relative(process.cwd(), RULES_FILE)} · ${lines} سطر · sha256 ${sha.slice(0, 12)}…`);
  console.log(`الوقت: ${started.toISOString()}`);
  console.log('');
  let g = '';
  let n = 0;
  for (const r of results) {
    if (r.group !== g) { g = r.group; console.log('\n[' + g + ']'); }
    n++;
    console.log(`  ${r.ok ? '✓' : '✗'} ${String(n).padStart(2)}. ${r.name}`);
    if (!r.ok) {
      console.log(`        المتوقع: ${W[r.expect]} — اللي حصل: ${r.got}`);
      if (r.detail) console.log(`        المحاكي: ${r.detail.slice(0, 300)}`);
    }
  }
  const passed = results.filter((r) => r.ok).length;
  const failed = results.length - passed;
  console.log('\n────────────── الإجمالي ──────────────');
  console.log(`${results.length} اختبار · نجح ${passed} · فشل ${failed}`);
  if (failed) {
    console.log('\nالفاشل:');
    results.filter((r) => !r.ok).forEach((r, i) => console.log(`  ${i + 1}. [${r.group}] ${r.name} — المتوقع ${W[r.expect]}، حصل ${r.got}`));
  }

  const out = {
    rules_file: RULES_FILE, rules_sha256: sha, rules_lines: lines,
    started_at: started.toISOString(), total: results.length, passed, failed, results
  };
  fs.writeFileSync(path.join(__dirname, 'last-run.json'), JSON.stringify(out, null, 2));
  console.log('\nالنتيجة الكاملة: rules-tests/last-run.json');
  process.exit(failed ? 1 : 0);
}

main().catch((e) => { console.error('فشل التشغيل: ' + (e && e.message || e)); process.exit(2); });
