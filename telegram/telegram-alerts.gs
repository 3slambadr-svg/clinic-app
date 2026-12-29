/**
 * تنبيهات العيادة على تلجرام — Google Apps Script
 * =================================================
 * بيقرا الجديد من Firestore (نفس مشروع الصفحة والتطبيق) وبيبعت رسالة تلجرام
 * لكل حدث، وبيبعت التذكيرات المجدولة (مستلزمات · مديونيات · تقارير) في ميعادها.
 *
 * مجاني بالكامل، من غير كارت ومن غير سيرفر.
 *
 * التوكن مابيتحطش هنا ولا في أي ريبو — بيتحط في Script Properties باسم TG_TOKEN.
 *
 * التشغيل:
 *   1) Project Settings → Script Properties → Add: TG_TOKEN = توكن البوت
 *   2) Run → setup   (بيبعت رسالة تأكيد واحدة ويركّب المؤقت)
 *   3) Run → dryRun  (يطبع في السجل اللي هيتبعت، من غير ما يبعت)
 */

// ======================= الإعدادات =======================
const PROJECT_ID = 'clinic-app-8a117';        // مشروع فايربيز بتاع العيادة
const CLINIC = 'clinics/main2';               // نفس المسار اللي الصفحة والتطبيق بيتقابلوا فيه
const TZ = 'Africa/Cairo';

// كل كام دقيقة يبص على الجديد. Apps Script مابيقبلش غير 1 أو 5 أو 10 أو 15 أو 30.
// 5 دقايق = أمان (14 دقيقة تشغيل في اليوم من أصل 90).
// 1 دقيقة = أسرع، بس بتاكل حوالي 75 دقيقة من الـ90، فأي زيادة في الشغل بتوقف المؤقت.
const EVERY_MIN = 5;

const MAX_PER_RUN = 10;        // أقصى عدد رسائل في الدورة الواحدة (الباقي في اللي بعدها)
const LOOKBACK_SEC = 120;      // هامش أمان على العلامة، والتكرار بيتفلتر بالمعرّف
const SEEN_MAX = 180;          // آخر كام حدث محفوظ لمنع التكرار
const HEARTBEAT_HOUR = 9;      // نبض يومي الساعة 9 الصبح يقول إن السكريبت عايش (0 = مقفول)
const MAX_SCAN = 12000;        // أقصى عدد مستندات في المسح الكامل (حماية لحصة فايربيز)
const SCREEN_ENABLED = true;   // «المساعد في التطبيق»: خليها false لو بقت كتير وبتزعج

const P = PropertiesService.getScriptProperties();
let DRY = false;               // dryRun بيخليها true: يطبع من غير ما يبعت

// ======================= أدوات صغيرة =======================
function pGet_(k) { return P.getProperty(k); }
function pSet_(k, v) { P.setProperty(k, String(v)); }
function pDel_(k) { P.deleteProperty(k); }

function esc_(s) {
  return String(s == null ? '' : s)
    .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

function money_(n) {
  const v = Number(n) || 0;
  const rounded = Math.round(v * 100) / 100;
  const txt = (rounded % 1 === 0) ? String(rounded) : rounded.toFixed(2);
  return '<b>' + txt.replace(/\B(?=(\d{3})+(?!\d))/g, ',') + '</b> ج.م';
}

/** عربي مظبوط للعدد: 1 · 2 · 3-10 · أكتر. */
function count_(n, one, two, few, many) {
  if (n === 1) return one;
  if (n === 2) return two;
  if (n <= 10) return n + ' ' + few;
  return n + ' ' + many;
}

/** «16:30» → «4:30 م» — كل التطبيق 12 ساعة، والرسالة زي التطبيق. */
function time12_(hhmm) {
  const m = String(hhmm || '').match(/^(\d{1,2}):(\d{2})/);
  if (!m) return '';
  let h = Number(m[1]);
  const mi = m[2];
  const pm = h >= 12;
  h = h % 12; if (h === 0) h = 12;
  return h + ':' + mi + ' ' + (pm ? 'م' : 'ص');
}

/** «2026-12-28» → «28/12» (الشهور أرقام، زي ما الدكتور بيحب). */
function dayNum_(ymd) {
  const m = String(ymd || '').match(/^(\d{4})-(\d{2})-(\d{2})/);
  if (!m) return '';
  return m[3] + '/' + m[2];
}

function isoToDay_(iso) {
  try { return Utilities.formatDate(new Date(iso), TZ, 'yyyy-MM-dd'); } catch (e) { return ''; }
}

function isoToTime_(iso) {
  try { return Utilities.formatDate(new Date(iso), TZ, 'HH:mm'); } catch (e) { return ''; }
}

function shiftIso_(iso, seconds) {
  try { return new Date(new Date(iso).getTime() + seconds * 1000).toISOString(); }
  catch (e) { return new Date().toISOString(); }
}

function todayKey_() { return Utilities.formatDate(new Date(), TZ, 'yyyy-MM-dd'); }

function addDays_(ymd, n) {
  const d = new Date(ymd + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + n);
  return Utilities.formatDate(d, 'UTC', 'yyyy-MM-dd');
}

// ======================= تلجرام =======================
function tg_(html) {
  html = noEmail_(html);
  if (DRY) { Logger.log('[DRY] ' + html.replace(/<[^>]+>/g, '')); return true; }
  const token = pGet_('TG_TOKEN');
  const chat = pGet_('TG_CHAT');
  if (!token) throw new Error('مفيش توكن: حط TG_TOKEN في Script Properties');
  if (!chat) throw new Error('مفيش chat: شغّل setup الأول');
  const res = UrlFetchApp.fetch('https://api.telegram.org/bot' + token + '/sendMessage', {
    method: 'post',
    contentType: 'application/json',
    muteHttpExceptions: true,
    payload: JSON.stringify({
      chat_id: chat,
      text: html,
      parse_mode: 'HTML',
      disable_web_page_preview: true
    })
  });
  const code = res.getResponseCode();
  if (code >= 300) throw new Error('تلجرام رفض (' + code + '): ' + res.getContentText().slice(0, 200));
  return true;
}

// ======================= فايرستور (REST) =======================
function fsFetch_(url, body) {
  const res = UrlFetchApp.fetch(url, {
    method: body ? 'post' : 'get',
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    payload: body ? JSON.stringify(body) : undefined
  });
  const code = res.getResponseCode();
  if (code >= 300) {
    throw new Error('فايرستور (' + code + '): ' + res.getContentText().slice(0, 300));
  }
  return JSON.parse(res.getContentText());
}

function fsBase_() {
  return 'https://firestore.googleapis.com/v1/projects/' + PROJECT_ID +
    '/databases/(default)/documents';
}

/** استعلام: مجموعة واحدة، شرط واحد على حقل واحد، مرتب عليه. بيرجّع [{id, f}]. */
function fsQuery_(coll, field, op, value, limit) {
  const body = {
    structuredQuery: {
      from: [{ collectionId: coll }],
      where: { fieldFilter: { field: { fieldPath: field }, op: op, value: value } },
      orderBy: [{ field: { fieldPath: field }, direction: 'ASCENDING' }],
      limit: limit || 50
    }
  };
  const rows = fsFetch_(fsBase_() + ':runQuery', body) || [];
  const out = [];
  for (let i = 0; i < rows.length; i++) {
    const d = rows[i].document;
    if (!d) continue;
    out.push({ id: String(d.name).split('/').pop(), f: d.fields || {} });
  }
  return out;
}

/** قراية مجموعة كاملة بالصفحات — للمسح الكامل (المديونيات والتقارير). */
function fsList_(coll, cap) {
  const max = cap || MAX_SCAN;
  const out = [];
  let token = '';
  while (out.length < max) {
    const url = fsBase_() + '/' + CLINIC + '/' + coll + '?pageSize=300' +
      (token ? '&pageToken=' + encodeURIComponent(token) : '');
    const page = fsFetch_(url);
    const docs = page.documents || [];
    for (let i = 0; i < docs.length; i++) {
      out.push({ id: String(docs[i].name).split('/').pop(), f: docs[i].fields || {} });
    }
    token = page.nextPageToken || '';
    if (!token || !docs.length) break;
  }
  return out;
}

/** قيمة حقل من مستند REST، مهما كان نوعه. */
function fv_(f, key) {
  const v = f ? f[key] : null;
  if (!v) return '';
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.doubleValue !== undefined) return Number(v.doubleValue);
  if (v.booleanValue !== undefined) return v.booleanValue;
  if (v.timestampValue !== undefined) return v.timestampValue;
  return '';
}

// ======================= منع التكرار =======================
function seenList_() {
  try { return JSON.parse(pGet_('seen') || '[]'); } catch (e) { return []; }
}
function seenHas_(k) { return seenList_().indexOf(k) >= 0; }
function seenAdd_(k) {
  const list = seenList_();
  list.push(k);
  while (list.length > SEEN_MAX) list.shift();
  pSet_('seen', JSON.stringify(list));
}

// ======================= أسماء (كاش ساعة) =======================
function cachedMap_(key, builder) {
  const raw = pGet_(key);
  if (raw) {
    try {
      const o = JSON.parse(raw);
      if (o && o.ts && (Date.now() - o.ts) < 3600 * 1000) return o.map || {};
    } catch (e) { /* الكاش بايظ، نبنيه من جديد */ }
  }
  const map = builder();
  pSet_(key, JSON.stringify({ ts: Date.now(), map: map }));
  return map;
}

/**
 * أسماء اللي بيسجلوا: uid → الاسم، وإيميل → الاسم.
 * الاسم من name، وبعده displayName، وبعده الدور (مدير / مساعد)، وبعده «مستخدم».
 * الإيميل مابيتعرضش في أي رسالة خالص.
 */
function users_() {
  return cachedMap_('usersCache2', function () {
    const byUid = {};
    const byEmail = {};
    try {
      fsList_('users', 500).forEach(function (d) {
        const f = d.f || {};
        const email = String(fv_(f, 'email') || '').trim().toLowerCase();
        const label = roleLabel_(fv_(f, 'role'), fv_(f, 'name'), fv_(f, 'displayName'));
        byUid[d.id] = label;
        if (email) byEmail[email] = label;
      });
    } catch (e) { /* مالوش لازمة يوقف الرسالة */ }
    return { byUid: byUid, byEmail: byEmail };
  });
}

function roleLabel_(role, name, displayName) {
  const nm = String(name || displayName || '').trim();
  if (nm && nm.indexOf('@') < 0) return nm;
  const r = String(role || '').trim().toLowerCase();
  if (r === 'admin') return 'مدير';
  if (r === 'assistant') return 'مساعد';
  if (r === 'accounts' || r === 'accountant') return 'محاسب';
  return 'مستخدم';
}

/** uid → الاسم. لو مش معروف بيرجع fallback، ولو مفيش fallback سايب فاضي. */
function who_(uid, fallback) {
  const m = users_();
  if (uid && m.byUid && m.byUid[uid]) return m.byUid[uid];
  return String(fallback || '').trim();
}

/**
 * اللي سجّل الحركة: بالاسم الكامل دايماً.
 * بيجيب من updatedBy، وبعده by / recordedBy، ولو الحقل فيه إيميل بيدوّر عليه في users.
 * الإيميل مابيطلعش في الرسالة أبداً — مكانه «مستخدم».
 */
function byLabel_(f) {
  f = f || {};
  const m = users_();
  const uid = fv_(f, 'updatedBy') || fv_(f, 'byUid') || '';
  const raw = String(fv_(f, 'by') || fv_(f, 'recordedBy') || '').trim();
  const rawName = (raw && raw.indexOf('@') < 0) ? raw : '';
  const byUid = (uid && m.byUid && m.byUid[uid]) || '';
  if (byUid && byUid !== 'مستخدم') return byUid;
  if (rawName) return rawName;
  if (raw) return (m.byEmail && m.byEmail[raw.toLowerCase()]) || 'مستخدم';
  if (byUid) return byUid;
  return '';
}

/** شبكة أمان أخيرة: مفيش إيميل في أي رسالة. اللي يتلاقى بيتحوّل لاسمه، ولو مش معروف «مستخدم». */
function noEmail_(html) {
  return String(html == null ? '' : html).replace(/[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}/g, function (addr) {
    const m = users_();
    const hit = m.byEmail && m.byEmail[String(addr).toLowerCase()];
    return hit || 'مستخدم';
  });
}

function patientName_(id) {
  if (!id) return '';
  const map = cachedMap_('patCache', function () { return {}; });
  if (map[id]) return map[id];
  try {
    const d = fsFetch_(fsBase_() + '/' + CLINIC + '/patients/' + id);
    const n = String(fv_(d.fields || {}, 'name') || '');
    if (n) {
      map[id] = n;
      pSet_('patCache', JSON.stringify({ ts: Date.now(), map: map }));
    }
    return n;
  } catch (e) { return ''; }
}

// ======================= بناء نص الرسالة =======================
/**
 * شكل الرسالة: العنوان بولد في سطر، التفاصيل في سطر تحته، واللي سجّل في سطر لوحده.
 * مسافات مريحة، والمبالغ بولد، عشان تبان في تلجرام من غير زحمة.
 */
function line_(title, parts, footer) {
  const clean = parts.filter(function (p) { return p !== '' && p != null; });
  let out = '<b>' + title + '</b>';
  if (clean.length) out += '\n' + clean.join(' · ');
  const foot = footer == null ? '' : String(footer).trim();
  if (foot) out += '\n' + foot;
  return out;
}

/** نفس الشكل بس كل تفصيلة في سطر لوحدها — للتقارير اللي فيها أرقام كتير. */
function block_(title, rows) {
  const clean = rows.filter(function (p) { return p !== '' && p != null; });
  return '<b>' + title + '</b>' + (clean.length ? '\n' + clean.join('\n') : '');
}

function buildBooking_(d) {
  const f = d.f;
  const name = String(fv_(f, 'patientName') || patientName_(fv_(f, 'patientId')) || 'حجز من غير اسم');
  const price = fv_(f, 'price');
  const gross = fv_(f, 'serviceGross');
  const disc = fv_(f, 'discount');
  const by = byLabel_(f);
  const parts = [esc_(name)];
  if (fv_(f, 'serviceName')) parts.push(esc_(fv_(f, 'serviceName')));
  const amount = Number(price) || Number(gross) || 0;
  if (amount) parts.push(money_(amount));
  if (Number(disc) > 0) parts.push('خصم ' + money_(disc));
  if (fv_(f, 'time')) parts.push(time12_(fv_(f, 'time')));
  if (fv_(f, 'date')) parts.push(dayNum_(fv_(f, 'date')));
  return line_('حجز جديد', parts, by ? 'سجّله ' + esc_(by) : '');
}

function buildPayment_(d) {
  const f = d.f;
  const name = patientName_(fv_(f, 'patientId')) || 'دفعة على حساب';
  const by = byLabel_(f);
  const parts = [esc_(name)];
  if (fv_(f, 'amount') !== '') parts.push(money_(fv_(f, 'amount')));
  if (fv_(f, 'method')) parts.push(esc_(fv_(f, 'method')));
  const day = fv_(f, 'date') || isoToDay_(fv_(f, 'createdAt'));
  if (day) parts.push(dayNum_(day));
  return line_('دفعة جديدة', parts, by ? 'سجّلها ' + esc_(by) : '');
}

function buildPatient_(d) {
  const f = d.f;
  const name = String(fv_(f, 'name') || 'من غير اسم');
  const by = byLabel_(f);
  const c = String(fv_(f, 'createdAt') || '');
  const u = String(fv_(f, 'updatedAt') || '');
  let fresh = false;
  if (c && u) {
    try { fresh = Math.abs(new Date(u).getTime() - new Date(c).getTime()) < 5000; } catch (e) { fresh = false; }
  } else if (c && !u) { fresh = true; }
  const parts = [esc_(name)];
  return line_(fresh ? 'ملف مريض جديد' : 'تعديل في ملف مريض', parts, by ? (fresh ? 'سجّله ' : 'عدّله ') + esc_(by) : '');
}

function buildDiscount_(d) {
  const f = d.f;
  const name = patientName_(fv_(f, 'patientId')) || 'على حساب';
  const by = byLabel_(f);
  const parts = [esc_(name)];
  if (fv_(f, 'amount') !== '') parts.push(money_(fv_(f, 'amount')));
  if (fv_(f, 'date')) parts.push(dayNum_(fv_(f, 'date')));
  return line_('خصم', parts, by ? 'سجّله ' + esc_(by) : '');
}

function buildAudit_(d) {
  const f = d.f;
  const kind = String(fv_(f, 'kind') || '');
  const by = byLabel_(f);
  const target = String(fv_(f, 'targetName') || '');
  const note = String(fv_(f, 'note') || '');
  if (kind === 'patient_delete') {
    return line_('ملف مريض اتمسح', [esc_(target || 'من غير اسم')], by ? 'مسحه ' + esc_(by) : '');
  }
  if (kind === 'booking_delete') {
    return line_('حجز اتمسح', [esc_(target || 'من غير اسم')], by ? 'مسحه ' + esc_(by) : '');
  }
  if (kind === 'payment_delete') {
    return line_('دفعة اتمسحت', [esc_(target || 'من غير اسم'), esc_(note)], by ? 'مسحها ' + esc_(by) : '');
  }
  if (kind === 'screen') {
    if (!SCREEN_ENABLED) return '';
    const screen = String(fv_(f, 'screen') || '');
    if (!screen) return '';
    return line_('المساعد في التطبيق', [esc_(screen)], by ? 'من ' + esc_(by) : '');
  }
  return '';
}

// ======================= الدورة على الجديد =======================
/**
 * كل مصدر: مجموعة + الحقل اللي بنسأل بيه «إيه الجديد» + العلامة.
 * الحقل زي ما الصفحة والتطبيق بيكتبوه بالحرف.
 */
function streams_() {
  return [
    { kind: 'booking', coll: 'bookings', field: 'createdAt', numeric: false },
    { kind: 'payment', coll: 'payments', field: 'createdAt', numeric: false },
    { kind: 'patient', coll: 'patients', field: 'updatedAt', numeric: false },
    { kind: 'discount', coll: 'discounts', field: 'createdAt', numeric: false },
    { kind: 'audit', coll: 'audit', field: 'at', numeric: true },
    { kind: 'rollb', coll: 'bookings', field: 'rolledAt', numeric: false },
    { kind: 'rollf', coll: 'followups', field: 'rolledAt', numeric: false }
  ];
}

function build_(kind, d) {
  if (kind === 'booking') return buildBooking_(d);
  if (kind === 'payment') return buildPayment_(d);
  if (kind === 'patient') return buildPatient_(d);
  if (kind === 'discount') return buildDiscount_(d);
  if (kind === 'audit') return buildAudit_(d);
  return '';
}

function pollStream_(s, found) {
  const markKey = 'mark:' + s.kind;
  const mark = pGet_(markKey);
  // أول مرة: العلامة = دلوقتي. مفيش طبع لكل القديم.
  if (!mark) {
    pSet_(markKey, s.numeric ? String(Date.now()) : new Date().toISOString());
    return;
  }
  const since = s.numeric
    ? String(Number(mark) - LOOKBACK_SEC * 1000)
    : shiftIso_(mark, -LOOKBACK_SEC);
  const value = s.numeric ? { integerValue: since } : { stringValue: since };
  const docs = fsQuery_(s.coll, s.field, 'GREATER_THAN', value, 50);
  let max = mark;
  docs.forEach(function (d) {
    const raw = fv_(d.f, s.field);
    if (raw === '' || raw == null) return;
    const v = String(raw);
    if (s.numeric ? Number(v) > Number(max) : v > max) max = v;
    const key = s.kind + ':' + d.id + ':' + v;
    if (seenHas_(key)) return;
    seenAdd_(key);
    if (s.kind === 'rollb' || s.kind === 'rollf') {
      if (Number(fv_(d.f, 'rollCount') || 0) <= 0) return;
      found.rolls.push(s.kind === 'rollb' ? 'booking' : 'followup');
      return;
    }
    const msg = build_(s.kind, d);
    if (msg) found.messages.push(msg);
  });
  if (String(max) !== String(mark)) pSet_(markKey, String(max));
}

function pollEvents_() {
  const found = { messages: [], rolls: [] };
  streams_().forEach(function (s) { pollStream_(s, found); });
  if (found.rolls.length) {
    const b = found.rolls.filter(function (x) { return x === 'booking'; }).length;
    const f = found.rolls.filter(function (x) { return x === 'followup'; }).length;
    const parts = [];
    if (b) parts.push(b === 1 ? 'حجز واحد' : b + ' حجوزات');
    if (f) parts.push(f === 1 ? 'متابعة واحدة' : f + ' متابعات');
    found.messages.push(line_('مواعيد اتحوّلت للنهاردة', parts.concat(['من غير غياب ومن غير فلوس'])));
  }
  const send = found.messages.slice(0, MAX_PER_RUN);
  send.forEach(function (m) { tg_(m); });
  if (found.messages.length > send.length) {
    tg_('وفيه ' + (found.messages.length - send.length) + ' حدث كمان — هما هيوصلوا في الدورة الجاية.');
  }
  return send.length;
}

// ======================= التذكيرات المجدولة =======================
/** مرة واحدة بس في اليوم لكل نوع: العلامة في Script Properties. */
function onceToday_(key) {
  const k = 'once:' + key + ':' + todayKey_();
  if (pGet_(k)) return false;
  pSet_(k, '1');
  return true;
}

function markOf_(days) {
  // نفس قاعدة التطبيق: 7 ثم 15 ثم 30، وبعد كده كل 15 يوم.
  const d = days < 0 ? 0 : days;
  if (d < 7) return 0;
  if (d < 15) return 7;
  if (d < 30) return 15;
  return 30 + 15 * Math.floor((d - 30) / 15);
}

function sumByDate_(docs, from, to) {
  let total = 0;
  docs.forEach(function (d) {
    const day = String(fv_(d.f, 'date') || isoToDay_(fv_(d.f, 'createdAt')));
    if (day && day >= from && day <= to) total += Number(fv_(d.f, 'amount') || 0);
  });
  return total;
}

function followupsToday_() {
  const today = todayKey_();
  if (!onceToday_('fu')) return;
  try {
    const docs = fsQuery_('followups', 'date', 'EQUAL', { stringValue: today }, 100);
    const due = docs.filter(function (d) {
      return !fv_(d.f, 'done') && !fv_(d.f, 'cancelled');
    });
    if (!due.length) return;
    const names = due.slice(0, 4).map(function (d) {
      return esc_(String(fv_(d.f, 'patientName') || patientName_(fv_(d.f, 'patientId')) || 'من غير اسم'));
    });
    const more = due.length > names.length ? ' وكمان ' + (due.length - names.length) : '';
    tg_(line_('متابعات مستحقة النهاردة', [count_(due.length, 'متابعة واحدة', 'متابعتين', 'متابعات', 'متابعة'), names.join('، ') + more]));
  } catch (e) { noteError_('متابعات النهاردة', e); }
}

function supplies_() {
  if (!onceToday_('sup')) return;
  try {
    const docs = fsList_('supplies', 2000);
    const need = docs.filter(function (d) {
      const status = String(fv_(d.f, 'status') || 'need');
      if (status === 'ordered') return false;
      if (status === 'need') return true;
      const qty = Number(fv_(d.f, 'qty') || 0);
      const min = Number(fv_(d.f, 'minQty') || 0);
      return min > 0 && qty <= min;
    });
    const names = need.slice(0, 4).map(function (d) { return esc_(String(fv_(d.f, 'name') || '')); });
    const body = need.length
      ? count_(need.length, 'صنف واحد ناقص', 'صنفين ناقصين', 'أصناف ناقصة', 'صنف ناقص') + ': ' + names.join('، ') +
        (need.length > names.length ? ' وكمان ' + (need.length - names.length) : '')
      : 'مفيش نواقص مسجلة';
    tg_(line_('النهاردة يوم المستلزمات', [body]));
  } catch (e) { noteError_('المستلزمات', e); }
}

function dailyReport_() {
  const today = todayKey_();
  if (!onceToday_('day')) return;
  try {
    const pays = fsQuery_('payments', 'date', 'EQUAL', { stringValue: today }, 300);
    let collected = 0;
    pays.forEach(function (d) { collected += Number(fv_(d.f, 'amount') || 0); });
    const books = fsQuery_('bookings', 'date', 'EQUAL', { stringValue: today }, 300);
    let waiting = 0;
    books.forEach(function (d) {
      const st = String(fv_(d.f, 'status') || '');
      if (st === 'arrived' || st === 'inchair') waiting++;
    });
    tg_(block_('تقرير اليوم', [
      'محصّل ' + money_(collected),
      count_(books.length, 'حجز واحد', 'حجزين', 'حجوزات', 'حجز'),
      'مستنيين الدكتور ' + waiting
    ]));
  } catch (e) { noteError_('تقرير اليوم', e); }
}

function periodReport_(label, from, to) {
  if (!onceToday_('per-' + label)) return;
  try {
    const pays = fsQuery_('payments', 'date', 'GREATER_THAN_OR_EQUAL', { stringValue: from }, 1000);
    const exp = fsQuery_('expenses', 'date', 'GREATER_THAN_OR_EQUAL', { stringValue: from }, 1000);
    const collected = sumByDate_(pays, from, to);
    const spent = sumByDate_(exp, from, to);
    tg_(block_(label, [
      'من ' + dayNum_(from) + ' لـ ' + dayNum_(to),
      'محصّل ' + money_(collected),
      'مصروفات ' + money_(spent),
      'الصافي ' + money_(collected - spent)
    ]));
  } catch (e) { noteError_(label, e); }
}

function debts_() {
  if (!onceToday_('debt')) return;
  try {
    const visits = fsList_('visits', MAX_SCAN);
    const pays = fsList_('payments', MAX_SCAN);
    const discs = fsList_('discounts', MAX_SCAN);
    if (visits.length + pays.length + discs.length >= MAX_SCAN) {
      tg_('تذكير المديونيات: الحساب أكبر من حد المسح الآمن، افتح التطبيق تشوفه.');
      return;
    }
    const owed = {};
    const last = {};
    function bump(id, delta, day) {
      if (!id) return;
      owed[id] = (owed[id] || 0) + delta;
      if (day && (!last[id] || day > last[id])) last[id] = day;
    }
    visits.forEach(function (d) { bump(fv_(d.f, 'patientId'), Number(fv_(d.f, 'price') || 0), String(fv_(d.f, 'date') || '')); });
    pays.forEach(function (d) { bump(fv_(d.f, 'patientId'), -Number(fv_(d.f, 'amount') || 0), String(fv_(d.f, 'date') || '')); });
    discs.forEach(function (d) { bump(fv_(d.f, 'patientId'), -Number(fv_(d.f, 'amount') || 0), String(fv_(d.f, 'date') || '')); });

    const today = new Date(todayKey_() + 'T00:00:00Z');
    const due = [];
    Object.keys(owed).forEach(function (id) {
      const bal = owed[id];
      if (bal <= 0.5) return;
      const since = last[id] ? new Date(last[id] + 'T00:00:00Z') : today;
      const days = Math.max(0, Math.round((today - since) / 86400000));
      const mark = markOf_(days);
      if (!mark) return;
      due.push({ id: id, owed: bal, days: days, mark: mark, since: last[id] || '' });
    });
    if (!due.length) { pDel_('debtSig'); return; }
    const sig = due.map(function (x) { return x.id + ':' + x.mark + ':' + x.since; }).sort().join('|');
    if (pGet_('debtSig') === sig) return;   // نفس المجموعة بنفس التأخير = مفيش تكرار
    const shown = due.slice(0, 10).map(function (x) {
      return esc_(patientName_(x.id) || 'من غير اسم') + ' · ' + money_(x.owed) + ' · متأخر ' + x.days + ' يوم';
    });
    const more = due.length > shown.length ? '\nوكمان ' + (due.length - shown.length) + ' مريض' : '';
    tg_('<b>تذكير مديونية</b>\n' + count_(due.length, 'مريض واحد متأخر', 'مريضين متأخرين', 'مرضى متأخرين', 'مريض متأخر') + '\n' + shown.join('\n') + more);
    pSet_('debtSig', sig);
  } catch (e) { noteError_('المديونيات', e); }
}

function backupWatch_() {
  if (!onceToday_('bk')) return;
  try {
    const rows = fsFetch_(fsBase_() + ':runQuery', {
      structuredQuery: {
        from: [{ collectionId: 'backups' }],
        orderBy: [{ field: { fieldPath: 'createdAt' }, direction: 'DESCENDING' }],
        limit: 1
      }
    }) || [];
    const doc = rows[0] && rows[0].document;
    if (!doc) { tg_('مفيش أي نسخة احتياطية على درايف لحد دلوقتي.'); return; }
    const created = String(fv_(doc.fields || {}, 'createdAt') || '');
    const hours = created ? Math.round((Date.now() - new Date(created).getTime()) / 3600000) : 999;
    if (hours >= 14) {
      tg_(line_('نسخة درايف متأخرة', ['آخر نسخة من ' + hours + ' ساعة', 'افتح التطبيق واتأكد إن النسخ شغال']));
    }
  } catch (e) { noteError_('نسخة درايف', e); }
}

function prune_() {
  // علامات «مرة واحدة في اليوم» بتتراكم — بنمسح اللي عدّى عليه 40 يوم.
  const cutoff = addDays_(todayKey_(), -40);
  const keys = P.getKeys();
  for (let i = 0; i < keys.length; i++) {
    const k = keys[i];
    if (k.indexOf('once:') !== 0) continue;
    const day = k.split(':').pop();
    if (day && day < cutoff) pDel_(k);
  }
}

function heartbeat_() {
  prune_();
  if (HEARTBEAT_HOUR <= 0) return;
  if (!onceToday_('hb')) return;
  const last = pGet_('lastOk') || '—';
  tg_(line_('السكريبت شغال', ['آخر دورة ناجحة: ' + esc_(last)]));
}

function runScheduled_() {
  const now = new Date();
  const hour = Number(Utilities.formatDate(now, TZ, 'H'));
  const dow = Utilities.formatDate(now, TZ, 'u');   // 6 = السبت
  const dom = Utilities.formatDate(now, TZ, 'd');
  const month = Utilities.formatDate(now, TZ, 'MM');

  if (hour === 12) followupsToday_();
  if (hour === 21) {
    const today = todayKey_();
    if (dow === '3' || dow === '6') supplies_();      // الأربع والسبت
    debts_();
    dailyReport_();
    if (dow === '6') periodReport_('تقرير الأسبوع', addDays_(today, -6), today);
    if (dom === '1') {
      periodReport_('تقرير الشهر', today.slice(0, 7) + '-01', today);
      if (month === '01') periodReport_('تقرير السنة', today.slice(0, 4) + '-01-01', today);
    }
    backupWatch_();
  }
  if (hour === HEARTBEAT_HOUR) heartbeat_();
}

// ======================= الأعطال =======================
function noteError_(what, e) {
  const msg = String((e && e.message) || e).slice(0, 300);
  Logger.log('خطأ في ' + what + ': ' + msg);
  const count = Number(pGet_('failCount') || 0) + 1;
  pSet_('failCount', String(count));
  pSet_('lastError', what + ': ' + msg);
  const lastAlert = Number(pGet_('lastAlertAt') || 0);
  if (count >= 3 && Date.now() - lastAlert > 6 * 3600 * 1000) {
    pSet_('lastAlertAt', String(Date.now()));
    try {
      tg_(line_('مشكلة في السكريبت', [esc_(what), 'القراءة من السحابة فشلت ' + count + ' مرة']));
    } catch (e2) { Logger.log('حتى تلجرام مش راضي يبعت: ' + e2); }
  }
}

// ======================= الدورة =======================
function tick() {
  try {
    pollEvents_();
    runScheduled_();
    pSet_('lastOk', Utilities.formatDate(new Date(), TZ, 'dd/MM HH:mm'));
    pSet_('failCount', '0');
  } catch (e) {
    noteError_('الدورة', e);
  }
}

// ======================= التركيب =======================
function setup() {
  const token = pGet_('TG_TOKEN');
  if (!token) throw new Error('حط التوكن الأول: Project Settings → Script Properties → TG_TOKEN');

  if (!pGet_('TG_CHAT')) {
    const res = UrlFetchApp.fetch('https://api.telegram.org/bot' + token + '/getUpdates', { muteHttpExceptions: true });
    const j = JSON.parse(res.getContentText());
    if (!j.ok) throw new Error('التوكن غلط: ' + (j.description || ''));
    const list = j.result || [];
    let chat = '';
    for (let i = list.length - 1; i >= 0; i--) {
      const m = list[i].message || list[i].edited_message;
      if (m && m.chat && m.chat.id) { chat = String(m.chat.id); break; }
    }
    if (!chat) throw new Error('افتح البوت في تلجرام وابعتله Start، وبعدين شغّل setup تاني');
    pSet_('TG_CHAT', chat);
  }

  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === 'tick') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('tick').timeBased().everyMinutes(EVERY_MIN).create();

  tg_('<b>✅ تنبيهات العيادة اتظبطت</b>\nهبعتلك من دلوقتي كل حجز ودفعة وخصم ومسح وتعديل ملف، والمستلزمات والمديونيات والتقارير في ميعادها.');
  Logger.log('تم. المؤقت كل ' + EVERY_MIN + ' دقيقة.');
}

/** تشغيل تجريبي: يطبع في السجل اللي هيتبعت، من غير أي رسالة تلجرام. */
function dryRun() {
  DRY = true;
  Logger.log('--- هيرسل من دلوقتي ---');
  try { pollEvents_(); } catch (e) { Logger.log('خطأ: ' + e.message); }
  Logger.log('--- آخر علامة محفوظة ---');
  streams_().forEach(function (s) { Logger.log(s.kind + ' = ' + (pGet_('mark:' + s.kind) || 'لسه مفيش')); });
  Logger.log('--- آخر دورة ناجحة: ' + (pGet_('lastOk') || '—'));
}

/** رسالة تجريبية واحدة، تتشغل بإيدك. */
function testMessage() {
  tg_('<b>رسالة تجريبية</b> — لو شفتها يبقى التوكن والصلاحيات تمام.');
}
