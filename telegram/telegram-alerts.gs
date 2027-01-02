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

// كل دقيقة: أسرع رد (التأخير لحد دقيقة). المسار الفوري بقى عن طريق الويب (doGet)، والمؤقت شبكة أمان.
// حصة التشغيل 90 دقيقة في اليوم، وقياس الدورة الحقيقي في سجل التنفيذ.
// التنبيه الفوري بيجي من الويب (doGet) لحظة الحدث، والمؤقت بيمسك التذكيرات وأي حدث فات.
const EVERY_MIN = 15;   // ١/١: التنبيه بقى من الـPOST والـcron، والدورة كل دقيقة
                        // كانت ٨ قراءات × ١٤٤٠ = ١١,٥٢٠ في اليوم.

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
    try { const _j = JSON.parse(res.getContentText()); Logger.log('[TG] ok id=' + ((_j.result && _j.result.message_id) || '?') + ' chat=' + chat + ' | ' + String(html).replace(/<[^>]+>/g, '').slice(0, 90)); } catch (_e) { Logger.log('[TG] ok but no id in response'); }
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
    parent: 'projects/' + PROJECT_ID + '/databases/(default)/documents/' + CLINIC,
    structuredQuery: {
      from: [{ collectionId: coll }],
      where: { fieldFilter: { field: { fieldPath: field }, op: op, value: value } },
      orderBy: [{ field: { fieldPath: field }, direction: 'ASCENDING' }],
      limit: limit || 50
    }
  };
  const rows = fsFetch_(fsBase_() + '/' + CLINIC + ':runQuery', body) || [];
  const out = [];
  for (let i = 0; i < rows.length; i++) {
    const d = rows[i].document;
    if (!d) continue;
    // `u` = وقت آخر تعديل على المستند في السيرفر. محتاج في كتابة الترحيل عشان
    // `currentDocument.updateTime` = قارن-ثم-اكتب حقيقي (١/١).
    out.push({ id: String(d.name).split('/').pop(), f: d.fields || {}, u: d.updateTime || '' });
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

/**
 * مفتاح تكرار **مختصر**. الخزن في Script Properties محدود بـ٩ كيلو للقيمة،
 * والمفاتيح الطويلة (نوع + معرّف + تاريخ) كانت بتاكل الحد ده في أقل من ١٨٠ حدث.
 * بناخد بصمة ١٢ حرف — التصادم مستحيل عمليًا على أعداد العيادة.
 */
function seenKey_(key) {
  try {
    const d = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, key);
    return Utilities.base64EncodeWebSafe(d).slice(0, 12);
  } catch (e) { return String(key).slice(0, 24); }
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
function noEmail_(html) {
  return String(html == null ? '' : html).replace(/[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}/g, function (addr) {
    const m = users_();
    const hit = m.byEmail && m.byEmail[String(addr).toLowerCase()];
    return hit || 'مستخدم';
  });
}

function who_(uid, fallback) {
  const m = users_();
  if (uid && m.byUid && m.byUid[uid]) return m.byUid[uid];
  return String(fallback || '').trim();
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
function line_(title, parts, footer) {
  const clean = parts.filter(function (p) { return p !== '' && p != null; });
  let out = '<b>' + title + '</b>';
  if (clean.length) out += '\n' + clean.join(' · ');
  const foot = footer == null ? '' : String(footer).trim();
  if (foot) out += '\n' + foot;
  return out;
}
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
  if (kind === 'app_error') {
    return line_('خطأ في التطبيق', [target ? esc_(target) : ''], by ? esc_(by) : '');
  }
  if (kind === 'upload_pending') {
    return line_('بيانات لسه ماطلعتش للسحابة', [esc_(note || '')]);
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

/**
 * **مسح المتأخر (١/١):** المؤشر كان بيمشي على `createdAt` **بتاع الجهاز اللي سجّل**،
 * فأي حدث اتسجل أوفلاين واترفع متأخر بعد ما حدث أحدث منه اتعالج كان **مايوصلش
 * خالص** — المؤشر عدّاه وهو لسه في الطابور.
 *
 * الحل: بعد المسح العادي، استعلام تاني لنفس المجموعة بيسأل عن اللي **أقدم من
 * العلامة** وفي آخر `LATE_WINDOW_MS`. عادةً فاضي (قراية واحدة)، ولما يوصل حدث
 * متأخر بيتلقط مرة واحدة بس لأن مفتاح التكرار ثابت (`kind:id:value`).
 */
const LATE_WINDOW_MS = 3 * 3600 * 1000;

function pollLate_(s, found, mark) {
  if (!mark) return;
  const now = Date.now();
  const fromValue = s.numeric
    ? { integerValue: String(now - LATE_WINDOW_MS) }
    : { stringValue: new Date(now - LATE_WINDOW_MS).toISOString() };
  const toValue = s.numeric ? { integerValue: String(Number(mark)) } : { stringValue: String(mark) };
  let docs = [];
  try {
    docs = fsQueryRange_(s.coll, s.field, fromValue, toValue, 50);
  } catch (e) { noteError_('متأخر ' + s.kind, e); return; }
  docs.forEach(function (d) {
    const raw = fv_(d.f, s.field);
    if (raw === '' || raw == null) return;
    const v = String(raw);
    const key = seenKey_(s.kind + ':' + d.id + ':' + v);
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
}

/** استعلام مدى على نفس الحقل (أكبر من وأصغر من) — للـ«متأخر» بس. */
function fsQueryRange_(coll, field, fromValue, toValue, limit) {
  const body = {
    parent: 'projects/' + PROJECT_ID + '/databases/(default)/documents/' + CLINIC,
    structuredQuery: {
      from: [{ collectionId: coll }],
      where: {
        compositeFilter: {
          op: 'AND',
          filters: [
            { fieldFilter: { field: { fieldPath: field }, op: 'GREATER_THAN', value: fromValue } },
            { fieldFilter: { field: { fieldPath: field }, op: 'LESS_THAN', value: toValue } }
          ]
        }
      },
      orderBy: [{ field: { fieldPath: field }, direction: 'ASCENDING' }],
      limit: limit || 50
    }
  };
  const rows = fsFetch_(fsBase_() + '/' + CLINIC + ':runQuery', body) || [];
  const out = [];
  for (let i = 0; i < rows.length; i++) {
    const d = rows[i].document;
    if (!d) continue;
    out.push({ id: String(d.name).split('/').pop(), f: d.fields || {}, u: d.updateTime || '' });
  }
  return out;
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
    const key = seenKey_(s.kind + ':' + d.id + ':' + v);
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
  // وبعد المؤشر: اللي وصل متأخر (رفع أوفلاين) وعدّاه المؤشر.
  pollLate_(s, found, mark);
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
    // «محصّل النهاردة» = الفلوس اللي دخلت النهاردة فعلاً (وقت التسجيل بتوقيت القاهرة)،
    // مش الفلوس اللي تاريخ زيارتها النهاردة: الدفعة اللي بتتسجل بعد نص الليل عن شغل اليوم اللي فات
    // تاريخها بيبقى اليوم اللي فات، وكانت بتضيع من التقرير.
    const startIso = shiftIso_(today + 'T00:00:00.000Z', -6 * 3600);
    const pays = fsQuery_('payments', 'createdAt', 'GREATER_THAN_OR_EQUAL', { stringValue: startIso }, 500);
    let collected = 0;
    pays.forEach(function (d) {
      const iso = String(fv_(d.f, 'createdAt') || '');
      let day = '';
      if (iso) { try { day = Utilities.formatDate(new Date(iso), TZ, 'yyyy-MM-dd'); } catch (e) { day = ''; } }
      if (!day) day = String(fv_(d.f, 'date') || '');
      if (day === today) collected += Number(fv_(d.f, 'amount') || 0);
    });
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
    tg_('<b>تذكير مديونية</b> — ' + count_(due.length, 'مريض واحد متأخر', 'مريضين متأخرين', 'مرضى متأخرين', 'مريض متأخر') + '\n' + shown.join('\n') + more);
    pSet_('debtSig', sig);
  } catch (e) { noteError_('المديونيات', e); }
}

function backupWatch_() {
  if (!onceToday_('bk')) return;
  try {
    const rows = fsFetch_(fsBase_() + '/' + CLINIC + ':runQuery', {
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

/**
 * **سطر حالة التنبيهات** — مرة واحدة في اليوم مع أول دورة بعد ٢:٤٥ م.
 *
 * الفكرة (قرار الدكتور ١/١): «مفيش رسالة» نفسها لازم تبقى معناها حاجة. لو السطر
 * ده ماجاش، يبقى السكريبت نفسه ميت — مش إن مفيش أحداث. وبيعرض لكل جهاز مسجّل
 * آخر ظهور، فالتوكن الميت بيبان قبل ما الدكتور يكتشف إن التنبيهات واقفة.
 *
 * **ممنوع أي اسم مريض أو مبلغ هنا** — ده سطر تشخيص: عدد أجهزة + تواريخ.
 */
function statusLine_() {
  if (!onceToday_('status')) return;
  let devices = [];
  try { devices = fsList_('devices', 100); } catch (e) { noteError_('سطر الحالة', e); }
  const now = Date.now();
  const parts = [];
  let stale = 0;
  devices.forEach(function (d) {
    const seen = String(fv_(d.f, 'lastSeen') || '');
    const at = seen ? Date.parse(seen) : NaN;
    const days = isFinite(at) ? Math.floor((now - at) / 86400000) : -1;
    if (days >= 3 || days < 0) stale++;
  });
  parts.push(count_(devices.length, 'جهاز واحد', 'جهازين', 'أجهزة', 'جهاز') + ' مسجّل');
  if (stale) parts.push(stale + ' منهم مابيتكلمش من ٣ أيام — التوكن غالبًا ميت');
  try { tg_(line_('التنبيهات شغالة', parts, 'السطر ده بييجي مرة كل يوم — لو ماجاش يبقى السكريبت واقف')); }
  catch (e) { noteError_('سطر الحالة', e); }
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
      // التقرير الشهري عن الشهر اللي خلص، والسنوي عن السنة اللي خلصت.
      // قبل كده كانوا من أول الشهر/السنة لليوم نفسه، فيوم 1/1 كان «تقرير السنة» بيطلع عن يوم واحد.
      const prevMonthEnd = addDays_(today.slice(0, 7) + '-01', -1);
      periodReport_('تقرير الشهر', prevMonthEnd.slice(0, 8) + '01', prevMonthEnd);
      if (month === '01') {
        const prevYear = String(Number(today.slice(0, 4)) - 1);
        periodReport_('تقرير السنة', prevYear + '-01-01', prevYear + '-12-31');
      }
    }
    backupWatch_();
  }
  if (hour === HEARTBEAT_HOUR) heartbeat_();
  // سطر الحالة: أول دورة بعد ٢:٤٥ م (بداية نافذة الشغل).
  if (hour === 14 && Number(Utilities.formatDate(now, TZ, 'm')) >= 45) statusLine_();
}

// ======================= ترحيل لمرة واحدة (١/١) =======================
/**
 * **يشتغل مرة واحدة، وبإيد الدكتور.** بيملّي `updatedAt` على كل مستند قديم.
 *
 * المزامنة التفاضلية في التطبيق بتبحث `updatedAt > lastSync`، والمستند اللي
 * مالوش الحقل ده مستحيل يظهر في أي نتيجة — يعني ٦٤١ مستند كانوا هيختفوا من
 * التليفون بعد التحديث.
 *
 * **التكلفة مرة واحدة:** ~٦٤١ قراية (لازم نعرف المعرّفات) + لحد ٦٤١ كتابة.
 * مابيتشغّلش تلقائيًا ومفيش له تريجر.
 */
function backfillUpdatedAt() {
  const at = new Date().toISOString();
  const report = {};
  BK_COLLS.forEach(function (c) {
    let n = 0, skipped = 0;
    try {
      fsList_(c, MAX_SCAN).forEach(function (d) {
        if (fv_(d.f, 'updatedAt')) { skipped++; return; }
        try {
          fsWrite_(CLINIC + '/' + c + '/' + d.id, { updatedAt: { stringValue: at } }, 'PATCH');
          n++;
        } catch (e) { noteError_('ترحيل ' + c + '/' + d.id, e); }
      });
    } catch (e) { noteError_('ترحيل ' + c, e); }
    report[c] = n + ' (متخطى ' + skipped + ')';
  });
  Logger.log('backfill updatedAt: ' + JSON.stringify(report));
  return report;
}

/**
 * تبديل التريجر لوحده — من غير ما نلمس التوكن ولا الويب هوك (اللي بيعملهم `setup`).
 * **بيشغّلها الدكتور بإيده من المحرر.** بتمسح تريجر `tick` القديم وتعمل واحد كل ١٥
 * دقيقة. لو فيه أكتر من تريجر قديم، كلهم بيتمسحوا.
 */
function installTrigger15() {
  const before = ScriptApp.getProjectTriggers().map(function (t) {
    return t.getHandlerFunction() + '@' + (t.getTriggerSource() === ScriptApp.TriggerSource.CLOCK ? 'clock' : 'other');
  });
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === 'tick') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('tick').timeBased().everyMinutes(EVERY_MIN).create();
  Logger.log('تريجرات قبل: ' + JSON.stringify(before) + ' — بعد: tick كل ' + EVERY_MIN + ' دقيقة');
  return { before: before, everyMinutes: EVERY_MIN };
}

// ======================= شبكة أمان الدفع (١/١) =======================
/**
 * الـworker بيبعت التنبيه في نفس لحظة الكتابة (٠٫٣ ثانية). الدورة دي بتلقط اللي
 * الـworker مابعتهوش: نت مقطوع على التليفون، نداء فشل، أو كتابة من الويب لسه
 * مالهاش نداء.
 *
 * **الاستعلام:** `notified == false`. المستند اللي مالوش الحقل ده **مابيرجعش**
 * (فايرستور مابيطابقش «مش موجود» مع `false`) — وده المطلوب: المستندات القديمة
 * مابتتفلّقش تلجرام مرة واحدة عند أول تشغيل.
 *
 * **الثمن:** ٥ استعلامات كل دورة، الفاضي منها = قراية واحدة. مع دورة كل ١٥ دقيقة:
 * ٥ × ٩٦ = ٤٨٠ قراءة/يوم، ودورة الـpoll ٧ استعلامات × ٩٦ = ٦٧٢.
 */
const SWEEP_COLLS = ['bookings', 'payments', 'patients', 'discounts', 'followups'];

/**
 * سماح للكتابة الطازة. الـworker بياخد أقل من ثانية، والطابور الأوفلاين ممكن
 * ياخد دقايق. ٣ دقايق: أقل من دورة (١٥) فمفيش تأخير حقيقي، وأكتر من كفاية
 * للـworker — يعني مفيش تنبيه مكرر من نداء لسه في الطريق.
 */
const SWEEP_GRACE_MS = 3 * 60 * 1000;

function sweepUnnotified_() {
  let sent = 0;
  SWEEP_COLLS.forEach(function (coll) {
    let docs = [];
    try { docs = unnotifiedDocs_(coll); } catch (e) { noteError_('سقّاطة ' + coll, e); return; }
    docs.forEach(function (doc) {
      const id = String(doc.name).split('/').pop();
      const at = Date.parse(doc.updateTime);
      if (isFinite(at) && Date.now() - at < SWEEP_GRACE_MS) return;   // الـworker لسه في الطريق
      const key = seenKey_('sweep:' + coll + ':' + id + ':' + doc.updateTime);
      // **تلجرام نجح والتعليم فشل:** المستند بيرجع `false` تاني. المفتاح ده بيمنع
      // إعادة الإرسال، وبنحاول نعلّم بس. مفتاحه فيه `updateTime` فلو المستند
      // اتعدّل، دي رسالة جديدة ومفتاح جديد.
      if (seenHas_(key)) { try { markNotified_(doc); } catch (e) {} return; }
      const d = { id: id, f: doc.fields || {} };
      const msg = buildFor_(coll, d);
      if (!msg) { try { markNotified_(doc); } catch (e) {} return; }   // مش حدث يستاهل تنبيه
      try { tg_(msg); } catch (e) { noteError_('سقّاطة ' + coll + '/' + id, e); return; }  // يفضل false للدورة الجاية
      seenAdd_(key);
      try { markNotified_(doc); } catch (e) { noteError_('تعليم ' + coll + '/' + id, e); }
      sent++;
    });
  });
  return sent;
}

/** المستندات اللي عليها `notified == false` صراحةً، الأقدم الأول. */
function unnotifiedDocs_(coll) {
  const rows = fsFetch_(fsBase_() + ':runQuery', {
    structuredQuery: {
      from: [{ collectionId: coll }],
      where: {
        fieldFilter: {
          field: { fieldPath: 'notified' },
          op: 'EQUAL',
          value: { booleanValue: false }
        }
      },
      limit: 50
    }
  });
  return (rows || [])
    .filter(function (r) { return r.document; })
    .map(function (r) { return r.document; })
    .sort(function (a, b) { return String(a.updateTime).localeCompare(String(b.updateTime)); });
}

/**
 * التعليم بشرط `updateTime` — قارن-ثم-اكتب.
 *
 * ليه: بين ما قرينا المستند وبين ما نعلّم، ممكن يكون اتعدّل (دفعة اتصلحت، مريض
 * اتغيّر). تعليم أعمى معناه إن التعديل الجديد بيتعلّم «اتبعت» وهو مابعتش — إشعار
 * ضايع في صمت. 409 = حد كتب قبلك، فنسيبها للدورة الجاية.
 */
function markNotified_(doc) {
  const url = 'https://firestore.googleapis.com/v1/' + doc.name +
    '?updateMask.fieldPaths=notified' +
    '&currentDocument.updateTime=' + encodeURIComponent(doc.updateTime);
  const res = UrlFetchApp.fetch(url, {
    method: 'patch',
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    payload: JSON.stringify({ fields: { notified: { booleanValue: true } } })
  });
  const code = res.getResponseCode();
  if (code === 409) return false;
  if (code >= 300) throw new Error('تعليم (' + code + '): ' + res.getContentText().slice(0, 150));
  return true;
}

/**
 * رسالة المستند حسب المجموعة.
 *
 * **الحجز المترحّل مش حجز جديد:** `rollCount > 0` معناه الحجز اتنقل، والرسالة
 * لازم تقول كده — علم واحد (`notified`) بيمثّل الحدثين، والفرق في الحقل.
 */
function buildFor_(coll, d) {
  if (coll === 'bookings') {
    return Number(fv_(d.f, 'rollCount') || 0) > 0 ? buildRolledBooking_(d) : buildBooking_(d);
  }
  if (coll === 'payments') return buildPayment_(d);
  if (coll === 'patients') return buildPatient_(d);
  if (coll === 'discounts') return buildDiscount_(d);
  if (coll === 'followups') return buildRolledFollowUp_(d);
  return '';
}

function buildRolledBooking_(d) {
  const name = String(fv_(d.f, 'patientName') || patientName_(fv_(d.f, 'patientId')) || 'حجز من غير اسم');
  const parts = [esc_(name)];
  if (fv_(d.f, 'time')) parts.push(time12_(fv_(d.f, 'time')));
  if (fv_(d.f, 'date')) parts.push(dayNum_(fv_(d.f, 'date')));
  return line_('حجز اتحوّل للنهاردة', parts, 'من غير غياب ومن غير فلوس');
}

function buildRolledFollowUp_(d) {
  const name = String(fv_(d.f, 'patientName') || patientName_(fv_(d.f, 'patientId')) || 'متابعة من غير اسم');
  const parts = [esc_(name)];
  if (fv_(d.f, 'date')) parts.push(dayNum_(fv_(d.f, 'date')));
  return line_('متابعة اتحوّلت للنهاردة', parts, 'من غير غياب ومن غير فلوس');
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
/**
 * **نافذة الشغل: ٢:٤٥ م → ١٢:١٥ ص.** برّاها الدورة مابتقراش أي حاجة.
 *
 * السبب: حصة Apps Script المجانية ٩٠ دقيقة تشغيل في اليوم على حساب المستخدم،
 * ومتشاركة مع تلجرام والنسخ. تشغيل كل دقيقة = ٣٫٧٥ ثانية لكل تشغيل — أي استعلام
 * بطيء أو إعادة محاولة بتاكل الحصة وتوقف التنبيهات ليل نهار.
 */
const ACTIVE_FROM_MIN = 14 * 60 + 45;   // ٢:٤٥ م
const ACTIVE_TO_MIN = 15;               // ١٢:١٥ ص
/** ساعات بتشتغل مهما كان: النبض (٩)، متابعات الظهر (١٢)، تقارير الليل (٢١). */
const ALWAYS_HOURS = [9, 12, 21];

function inActiveWindow_(now) {
  const h = Number(Utilities.formatDate(now, TZ, 'H'));
  const m = Number(Utilities.formatDate(now, TZ, 'm'));
  const mins = h * 60 + m;
  return mins >= ACTIVE_FROM_MIN || mins <= ACTIVE_TO_MIN;
}

function tick() {
  // قفل: دورة متداخلة (تريجر + POST من الويب في نفس اللحظة) بتقرا نفس الأحداث
  // وتبعت نفس الرسالة مرتين. اللي مش لاقي القفل بيسيب الدورة — اللي بعدها
  // بتلقط كل حاجة لأن العلامات مابتتقدمش غير لما الشغل يخلص.
  const lock = LockService.getScriptLock();
  if (!lock.tryLock(1000)) return;
  try {
    // النسخ كل ١٢ ساعة مابيتعلقش بنافذة الشغل: لو حبسناه، نسخة الليل تتأجل للصبح.
    try { backupTick_(); } catch (e) { noteError_('النسخة', e); }

    const nowHour = Number(Utilities.formatDate(new Date(), TZ, 'H'));
    if (!inActiveWindow_(new Date()) && ALWAYS_HOURS.indexOf(nowHour) < 0) {
      // بره النافذة: مفيش استعلام واحد. العلامة بتتكتب عشان «السكريبت عايش» تفضل صح.
      pSet_('lastOk', Utilities.formatDate(new Date(), TZ, 'dd/MM HH:mm'));
      pSet_('failCount', '0');
      return;
    }

    pollEvents_();
    // شبكة الأمان: اللي الـworker مابعتهوش (نت مقطوع، نداء فشل، ويب مابعتش).
    try { sweepUnnotified_(); } catch (e) { noteError_('السقّاطة', e); }
    runScheduled_();
    // الترحيل من السيرفر (١/١): بينادي كل دورة، والعلامة (`rollover/state`) بتخليه
    // مرة واحدة في اليوم. الفشل هنا مايقفش الدورة: التنبيهات والنسخ أهم من الترحيل،
    // والترحيل هيعيد في الدورة الجاية لأن العلامة ماتكتبتش.
    try { rolloverServer(); } catch (e) { noteError_('الترحيل', e); }
    pSet_('lastOk', Utilities.formatDate(new Date(), TZ, 'dd/MM HH:mm'));
    pSet_('failCount', '0');
  } catch (e) {
    noteError_('الدورة', e);
  } finally {
    lock.releaseLock();
  }
}

// ======================= الويب: تنبيه فوري =======================
// التطبيق بينادي على رابط النشر بمفتاح سري، والسكريبت بيشغّل دورة واحدة على طول.
// المفتاح في Script Properties باسم WEB_SECRET، ومابيتكتبش في الكود ولا في أي رسالة.
function webSecret_() {
  let s = pGet_('WEB_SECRET');
  if (!s) { s = Utilities.getUuid() + Utilities.getUuid(); pSet_('WEB_SECRET', s); }
  return s;
}

function doGet(e) {
  const secret = pGet_('WEB_SECRET');
  const given = (e && e.parameter && e.parameter.k) || '';
  if (!secret || given !== secret) return ContentService.createTextOutput('no');
  try { tick(); } catch (err) { noteError_('الويب', err); }
  return ContentService.createTextOutput('ok');
}

function doPost(e) {
  let body = {};
  try { body = JSON.parse((e && e.postData && e.postData.contents) || "{}"); } catch (err) { body = {}; }
  if (body && body.b64 && body.name) {
    const secret = pGet_("WEB_SECRET");
    if (!secret || String(body.secret || "") !== secret) return ContentService.createTextOutput("no");
    const name = String(body.name);
    if (!/^clinic-backup-[0-9A-Za-z]+\.json$/.test(name)) return ContentService.createTextOutput("bad name");
    try {
      const r = driveSave_(name, String(body.b64), Number(body.records || 0));
      Logger.log("[POST] saved to drive: " + JSON.stringify(r));
      return ContentService.createTextOutput(JSON.stringify({ ok: true, id: r.id, name: r.name, bytes: r.bytes }));
    } catch (err) {
      Logger.log("[POST] drive failed: " + err.message);
      return ContentService.createTextOutput(JSON.stringify({ ok: false, error: String(err.message || err) }));
    }
  }
  return doGet(e);
}

/** اختبار المسار الفوري: بينادي على الرابط بالمفتاح الصح ويطبع ردّه بس (من غير المفتاح). */
function selfTest() {
  const url = pGet_('WEB_URL');
  if (!url) throw new Error('حط WEB_URL في Script Properties بعد النشر');
  const r = UrlFetchApp.fetch(url + '?k=' + encodeURIComponent(webSecret_()), { muteHttpExceptions: true });
  Logger.log('رد الويب: ' + r.getResponseCode() + ' — ' + r.getContentText().slice(0, 120));
}

/** اختبار مؤقت: يحط حجز تجريبي في clinics/main2/bookings. */
function testBooking() {
  const now = new Date().toISOString();
  const body = { fields: {
    patientName: { stringValue: 'اختبار التنبيه' },
    serviceName: { stringValue: 'كشف' },
    price: { integerValue: '150' },
    date: { stringValue: '2026-12-29' },
    time: { stringValue: '10:30' },
    by: { stringValue: 'اختبار' },
    createdAt: { stringValue: now }
  } };
  const r = fsFetch_(fsBase_() + '/' + CLINIC + '/bookings', body);
  Logger.log('اتعمل: ' + r.name + ' — createdAt ' + now);
}

/** اختبار مؤقت: يمسح حجوزات الاختبار. */
function testCleanup() {
  const docs = fsQuery_('bookings', 'patientName', 'EQUAL', { stringValue: 'اختبار التنبيه' }, 20);
  docs.forEach(function (d) {
    const res = UrlFetchApp.fetch(fsBase_() + '/' + CLINIC + '/bookings/' + d.id, {
      method: 'delete', muteHttpExceptions: true,
      headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() }
    });
    Logger.log('مسح ' + d.id + ' → ' + res.getResponseCode());
  });
  Logger.log('عدد اللي اتمسح: ' + docs.length);
}

// ======================= الترحيل من السيرفر (١/١) =======================
/**
 * ترحيل الحجوزات والمتابعات **مرة واحدة في اليوم بتاريخ السيرفر**، بدل ما كل تليفون
 * يحسب «النهاردة» من ساعته.
 *
 * ليه: الترحيل على العميل معناه إن التاريخ بيتحسب من ساعة الجهاز، وجهاز ساعته مقدّمة
 * أو مرآته قديمة بيكتب تاريخ غلط — ده اللي عمل «حجوزات بتقفز» (٢٩/١٢) واللي لسه
 * مقاس في الهارنس (`ROLL-LIMIT`). السيرفر عنده ساعة واحدة، ومفيش جهاز بيغلبها.
 *
 * الشكل:
 *  - الحجز «محجوز» وتاريخه فات → بيتنقل لـ`today` بتاع السيرفر (نفس قاعدة الصفحة).
 *  - المتابعة → خطوة **يوم واحد** ومرة واحدة في اليوم (`rolledAt`)، نفس قراره ٢٩/١٢.
 *  - كل كتابة **قارن-ثم-اكتب**: `currentDocument.updateTime` من القراية. لو جهاز كتب
 *    في نفس اللحظة، فايرستور بيرفض (409) والتالي بياخد دوره في الدورة الجاية.
 *  - مستند العلامة `rollover/state` فيه تاريخ آخر ترحيل: الشغل مرة واحدة في اليوم،
 *    ولو حصلت الدورة مرتين في نفس اليوم التانية بتلاقي العلامة وتخرج.
 *  - سطر في سجل الأحداث كل مرة (`rollover_server`)، وفيه عدد اللي اتحوّل واللي فشل —
 *    عشان «اشتغل ولا لأ» تبقى إجابة مقروءة مش تخمين.
 *
 * **التشغيل:** بينادى من `tick()` كل دورة، والعلامة بتمنع التكرار. يعني مفيش تريجر
 * جديد، ولو السكريبت وقف (تريجر اتفصل، حصة خلصت) أول دورة ترجع بتلحق اللي فات.
 *
 * **قبل ما يتفتح على الأجهزة:** لازم `settings.rolloverOnServer = true` في مستند
 * العيادة، وإلا كل جهاز هيفضل يرحّل بنفسه (والسيرفر بيرحّل كمان = كتابتين).
 */
const ROLL_MARKER = 'rollover/state';
const ROLL_MAX_BOOKINGS = 500;

/** قراية مستند واحد، و`null` لو مش موجود (404 مش خطأ هنا). */
function fsGetOrNull_(path) {
  const res = UrlFetchApp.fetch(fsBase_() + '/' + path, {
    method: 'get',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() }
  });
  const code = res.getResponseCode();
  if (code === 404) return null;
  if (code >= 300) throw new Error('فايرستور (' + code + '): ' + res.getContentText().slice(0, 200));
  return JSON.parse(res.getContentText());
}

/** حقول النقلة زي ما التطبيق والصفحة بيكتبوها بالحرف. */
function rollFields_(date, origDate, rollFrom, rollCount, at) {
  return {
    date: { stringValue: String(date) },
    origDate: { stringValue: String(origDate || date) },
    rollFrom: { stringValue: String(rollFrom) },
    rollCount: { integerValue: String(rollCount) },
    rolledAt: { stringValue: at },
    updatedBy: { stringValue: 'server' },
    updatedAt: { stringValue: at },
    // الترحيل حدث لازم يتنبّه: الحجز/المتابعة اللي اتنقلت للنهاردة الختم ده هو
    // اللي بيخلي السقّاطة تلقطها لو الـPOST مابعتهاش.
    notified: { booleanValue: false }
  };
}

/**
 * تعديل جزئي بشرط `updateTime` = قارن-ثم-اكتب.
 * بيرجّع كود الرد: 200 = اتكتب، 409 = حد كتب قبلك (تخطّي)، غيره = فشل.
 */
function rollPatch_(coll, id, fields, updateTime) {
  const mask = Object.keys(fields).map(function (k) {
    return 'updateMask.fieldPaths=' + encodeURIComponent(k);
  }).join('&');
  const url = fsBase_() + '/' + CLINIC + '/' + coll + '/' + id + '?' + mask +
    (updateTime ? '&currentDocument.updateTime=' + encodeURIComponent(updateTime) : '');
  const res = UrlFetchApp.fetch(url, {
    method: 'patch',
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    payload: JSON.stringify({ fields: fields })
  });
  return res.getResponseCode();
}

/** سطر في سجل الأحداث — بنفس شكل مستند التطبيق، عشان يقرا في نفس السجل. */
function auditServer_(kind, note, targetId, targetName) {
  try {
    const now = Date.now();
    const fields = {
      kind: { stringValue: kind },
      at: { integerValue: String(now) },
      byUid: { stringValue: 'server' },
      by: { stringValue: 'السيرفر' },
      session: { stringValue: 'server' },
      seq: { integerValue: String(now % 1000000) },
      screen: { stringValue: 'rollover' },
      targetId: { stringValue: targetId || '' },
      targetName: { stringValue: targetName || '' },
      note: { stringValue: note || '' }
    };
    UrlFetchApp.fetch(fsBase_() + '/' + CLINIC + '/audit', {
      method: 'post',
      contentType: 'application/json',
      muteHttpExceptions: true,
      headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
      payload: JSON.stringify({ fields: fields })
    });
  } catch (e) { Logger.log('سجل الترحيل: ' + e.message); }
}

/** كتابة علامة اليوم — بس لما كل حاجة تنجح، وإلا الدورة الجاية تعيد. */
function rollMark_(today, at, moved) {
  const fields = {
    date: { stringValue: today },
    at: { stringValue: at },
    moved: { integerValue: String(moved) }
  };
  const res = UrlFetchApp.fetch(fsBase_() + '/' + CLINIC + '/rollover?documentId=state', {
    method: 'post',
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    payload: JSON.stringify({ fields: fields })
  });
  return res.getResponseCode();
}

/**
 * الدورة نفسها. بترجّع `{date, skipped, moved, failed}` — وبتتنده من `tick()`.
 * `DRY` (تشغيل تجريبي) بيطبع اللي هيتعمل من غير أي كتابة.
 */
function rolloverServer() {
  const today = todayKey_();
  const at = new Date().toISOString();
  const marker = fsGetOrNull_(CLINIC + '/' + ROLL_MARKER);
  if (marker && fv_(marker.fields, 'date') === today) {
    return { date: today, skipped: true, moved: 0, failed: 0 };
  }

  let moved = 0;
  let raced = 0;
  const failed = [];

  // الحجوزات: «محجوز» وتاريخه فات → للنهاردة بتاع السيرفر.
  let bookings = [];
  try {
    bookings = fsQuery_('bookings', 'status', 'EQUAL', { stringValue: 'booked' }, ROLL_MAX_BOOKINGS);
  } catch (e) { failed.push('bookings: ' + e.message); }
  bookings.forEach(function (d) {
    const date = fv_(d.f, 'date');
    if (!date || String(date) >= today) return;
    const count = Number(fv_(d.f, 'rollCount')) || 0;
    const fields = rollFields_(today, fv_(d.f, 'origDate') || date, date, count + 1, at);
    try {
      const code = rollPatch_('bookings', d.id, fields, d.u);
      if (code === 200) moved++;
      else if (code === 409) raced++;
      else failed.push('bookings/' + d.id + ': ' + code);
    } catch (e) { failed.push('bookings/' + d.id + ': ' + e.message); }
  });

  // المتابعات: خطوة يوم واحد، مرة واحدة في اليوم.
  let followUps = [];
  try { followUps = fsList_('followups', 2000); } catch (e) { failed.push('followups: ' + e.message); }
  followUps.forEach(function (d) {
    const due = fv_(d.f, 'date');
    if (!due || String(due) >= today) return;
    if (fv_(d.f, 'done') === true || fv_(d.f, 'cancelled') === true) return;
    const rolledAt = String(fv_(d.f, 'rolledAt') || '');
    if (rolledAt.slice(0, 10) === today) return;   // اتنقلت النهاردة خلاص
    const count = Number(fv_(d.f, 'rollCount')) || 0;
    const next = addDays_(String(due), 1);
    const fields = rollFields_(next, fv_(d.f, 'origDate') || due, due, count + 1, at);
    try {
      const code = rollPatch_('followups', d.id, fields, d.u);
      if (code === 200) moved++;
      else if (code === 409) raced++;
      else failed.push('followups/' + d.id + ': ' + code);
    } catch (e) { failed.push('followups/' + d.id + ': ' + e.message); }
  });

  const note = moved + ' اتحوّل' + (raced ? ' · ' + raced + ' سبقنا عليه جهاز' : '') +
    (failed.length ? ' · فشل ' + failed.length + ': ' + failed.slice(0, 3).join(' | ') : '');
  if (DRY) {
    Logger.log('--- ترحيل (تجريبي) ' + today + ': ' + note);
    return { date: today, skipped: false, moved: moved, failed: failed.length };
  }
  auditServer_(failed.length ? 'rollover_server_partial' : 'rollover_server', note);
  // العلامة بتتكتب بس لو مفيش فشل **ومفيش سباق**: 409 معناه جهاز كتب في نفس اللحظة،
  // والحجز ممكن يكون لسه محتاج نقلة — الدورة الجاية بعد دقيقة بتحاول تاني.
  if (!failed.length && !raced) rollMark_(today, at, moved);
  Logger.log('ترحيل السيرفر ' + today + ': ' + note);
  return { date: today, skipped: false, moved: moved, failed: failed.length };
}

// ======================= التركيب =======================
function setup() {
  const token = pGet_('TG_TOKEN');
  if (!token) throw new Error('حط التوكن الأول: Project Settings → Script Properties → TG_TOKEN');
  webSecret_();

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

// ======================= تشخيص واختبار (مؤقت) =======================
/** عدّ مستندات مجموعة في الجذر مقابل مسار العيادة، من غير أي كتابة. */
function rootPeek_(coll) {
  const rows = fsFetch_(fsBase_() + ':runQuery', { structuredQuery: { from: [{ collectionId: coll }], limit: 3 } }) || [];
  return rows.filter(function (r) { return r.document; }).length;
}

function probe_() {
  const colls = ['bookings', 'payments', 'patients', 'discounts', 'audit', 'followups', 'visits', 'supplies', 'expenses', 'backups', 'users'];
  Logger.log('CLINIC = ' + CLINIC);
  colls.forEach(function (c) {
    let sub = -1, root = -1;
    try { sub = fsList_(c, 3).length; } catch (e) { sub = 'ERR ' + String(e.message).slice(0, 50); }
    try { root = rootPeek_(c); } catch (e) { root = 'ERR ' + String(e.message).slice(0, 50); }
    Logger.log('probe ' + c + ': sub=' + sub + ' root=' + root);
  });
}

function fxDoc_(coll, fields) {
  const res = fsFetch_(fsBase_() + '/' + CLINIC + '/' + coll, { fields: fields });
  return String(res.name || '').split('/').pop();
}

function fxDel_(coll, id) {
  const res = UrlFetchApp.fetch(fsBase_() + '/' + CLINIC + '/' + coll + '/' + id, {
    method: 'delete',
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    muteHttpExceptions: true
  });
  return res.getResponseCode();
}

function proveEvents() {
  const iso = new Date().toISOString();
  const day = todayKey_();
  const oldIso = shiftIso_(iso, -86400 * 20);
  const oldDay = addDays_(day, -20);
  const tag = 'تجربة — امسحني';
  const ids = {};
  try {
    ids.patient = fxDoc_('patients', {
      name: { stringValue: tag + ' (مريض)' },
      createdAt: { stringValue: oldIso },
      updatedAt: { stringValue: iso }
    });
    ids.booking = fxDoc_('bookings', {
      patientName: { stringValue: tag + ' (حجز)' },
      price: { integerValue: '0' },
      date: { stringValue: day },
      status: { stringValue: 'new' },
      time: { stringValue: '12:30' },
      createdAt: { stringValue: iso }
    });
    ids.payment = fxDoc_('payments', {
      patientId: { stringValue: ids.patient },
      amount: { integerValue: '0' },
      method: { stringValue: 'تجربة' },
      date: { stringValue: day },
      createdAt: { stringValue: iso }
    });
    ids.discount = fxDoc_('discounts', {
      patientId: { stringValue: ids.patient },
      amount: { integerValue: '0' },
      date: { stringValue: day },
      createdAt: { stringValue: iso }
    });
    ids.visit = fxDoc_('visits', {
      patientId: { stringValue: ids.patient },
      price: { integerValue: '100' },
      date: { stringValue: oldDay },
      createdAt: { stringValue: oldIso }
    });
    ids.followup = fxDoc_('followups', {
      patientName: { stringValue: tag + ' (متابعة)' },
      date: { stringValue: day },
      done: { booleanValue: false },
      cancelled: { booleanValue: false },
      createdAt: { stringValue: iso }
    });
    ids.rolled = fxDoc_('bookings', {
      patientName: { stringValue: tag + ' (تحويل)' },
      date: { stringValue: day },
      status: { stringValue: 'new' },
      createdAt: { stringValue: oldIso },
      rolledAt: { stringValue: iso },
      rollCount: { integerValue: '1' }
    });
    const base = Date.now();
    ids.aPatient = fxDoc_('audit', { kind: { stringValue: 'patient_delete' }, by: { stringValue: 'تجربة' }, targetName: { stringValue: tag + ' (مسح ملف)' }, at: { integerValue: String(base + 1) } });
    ids.aBooking = fxDoc_('audit', { kind: { stringValue: 'booking_delete' }, by: { stringValue: 'تجربة' }, targetName: { stringValue: tag + ' (مسح حجز)' }, at: { integerValue: String(base + 2) } });
    ids.aPayment = fxDoc_('audit', { kind: { stringValue: 'payment_delete' }, by: { stringValue: 'تجربة' }, targetName: { stringValue: tag + ' (مسح دفعة)' }, note: { stringValue: '0' }, at: { integerValue: String(base + 3) } });
    ids.aScreen = fxDoc_('audit', { kind: { stringValue: 'screen' }, by: { stringValue: 'تجربة' }, screen: { stringValue: 'فتح شاشة التقارير' }, at: { integerValue: String(base + 4) } });
    pSet_('proveIds', JSON.stringify(ids));
    Logger.log('fixtures: ' + JSON.stringify(ids));
  } catch (e) {
    Logger.log('FAIL creating fixtures: ' + e.message + ' | ids=' + JSON.stringify(ids));
    return;
  }
  const n = pollEvents_();
  Logger.log('pollEvents returned ' + n);
}

function proveScheduled() {
  const day = todayKey_();
  const fns = [
    ['followupsToday_', function () { followupsToday_(); }],
    ['supplies_', function () { supplies_(); }],
    ['dailyReport_', function () { dailyReport_(); }],
    ['debts_', function () { debts_(); }],
    ['week', function () { periodReport_('تقرير الأسبوع', addDays_(day, -6), day); }],
    ['month', function () { periodReport_('تقرير الشهر', day.slice(0, 7) + '-01', day); }],
    ['year', function () { periodReport_('تقرير السنة', day.slice(0, 4) + '-01-01', day); }],
    ['backupWatch_', function () { backupWatch_(); }],
    ['heartbeat_', function () { heartbeat_(); }]
  ];
  fns.forEach(function (f) {
    try { f[1](); Logger.log('scheduled ok: ' + f[0]); }
    catch (e) { Logger.log('scheduled FAIL: ' + f[0] + ' — ' + e.message); }
  });
}

function proveCleanup() {
  let ids = {};
  try { ids = JSON.parse(pGet_('proveIds') || '{}'); } catch (e) { ids = {}; }
  const colls = { patient: 'patients', booking: 'bookings', payment: 'payments', discount: 'discounts', visit: 'visits', followup: 'followups', rolled: 'bookings', aPatient: 'audit', aBooking: 'audit', aPayment: 'audit', aScreen: 'audit' };
  Object.keys(ids).forEach(function (k) {
    const c = colls[k];
    if (!c) return;
    try { Logger.log('del ' + k + ' ' + c + '/' + ids[k] + ' code=' + fxDel_(c, ids[k])); }
    catch (e) { Logger.log('del FAIL ' + k + ': ' + e.message); }
  });
  pDel_('proveIds');
  const day = todayKey_();
  ['fu', 'sup', 'day', 'debt', 'bk', 'hb'].forEach(function (k) { pDel_('once:' + k + ':' + day); });
  ['تقرير الأسبوع', 'تقرير الشهر', 'تقرير السنة'].forEach(function (k) { pDel_('once:per-' + k + ':' + day); });
  pDel_('debtSig');
  Logger.log('cleanup done');
}

function proveOne() {
  const iso = new Date().toISOString();
  const day = todayKey_();
  const id = fxDoc_('bookings', {
    patientName: { stringValue: 'تجربة — امسحني (حجز)' },
    price: { integerValue: '250' },
    date: { stringValue: day },
    status: { stringValue: 'new' },
    time: { stringValue: '12:30' },
    createdAt: { stringValue: iso }
  });
  Logger.log('created bookings/' + id + ' at ' + iso);
  let n = -1;
  try { n = pollEvents_(); } catch (e) { Logger.log('poll FAILED: ' + e.message); }
  Logger.log('pollEvents returned ' + n);
  try { Logger.log('delete code=' + fxDel_('bookings', id)); } catch (e2) { Logger.log('delete FAILED: ' + e2.message); }
}

// ======================= نسخة احتياطية تلقائية (نفس صيغة الصفحة بالحرف) =======================
// نفس مجموعات الصفحة، نفس الشكل {coll:[{id,...}]}، نفس الترميز gzip+b64،
// نفس مستندات backups/parts ونفس الدوران (آخر 15). الاستعادة من الصفحة والتطبيق بتقراها زي ما هي.
const BK_COLLS = ['services', 'drugs', 'patients', 'bookings', 'visits', 'payments', 'expenses', 'prescriptions', 'followups', 'discounts', 'stores', 'supplies', 'storePays'];
const BK_MAX = 15;
const BK_CHUNK = 600000;
const BK_EVERY_H = 12;

/** قيمة حقل فايرستور بكل أنواعها — عشان النسخة تطلع كاملة زي الصفحة. */
function fsVal_(v) {
  if (!v) return null;
  if (v.stringValue !== undefined) return v.stringValue;
  if (v.integerValue !== undefined) return Number(v.integerValue);
  if (v.doubleValue !== undefined) return v.doubleValue;
  if (v.booleanValue !== undefined) return v.booleanValue;
  if (v.timestampValue !== undefined) return v.timestampValue;
  if (v.nullValue !== undefined) return null;
  if (v.arrayValue !== undefined) return (v.arrayValue.values || []).map(fsVal_);
  if (v.mapValue !== undefined) {
    const o = {};
    const f = v.mapValue.fields || {};
    Object.keys(f).forEach(function (k) { o[k] = fsVal_(f[k]); });
    return o;
  }
  return null;
}

function fsWrite_(path, fields, method) {
  let url = fsBase_() + '/' + CLINIC + '/' + path;
  if (method === 'PATCH') {
    const mask = Object.keys(fields).map(function (k) { return 'updateMask.fieldPaths=' + encodeURIComponent(k); }).join('&');
    url += '?' + mask;
  }
  const res = UrlFetchApp.fetch(url, {
    method: method,
    contentType: 'application/json',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() },
    payload: JSON.stringify({ fields: fields })
  });
  if (res.getResponseCode() >= 300) throw new Error('فايرستور ' + method + ' (' + res.getResponseCode() + '): ' + res.getContentText().slice(0, 200));
  return JSON.parse(res.getContentText());
}

function fsDel_(path) {
  const res = UrlFetchApp.fetch(fsBase_() + '/' + CLINIC + '/' + path, {
    method: 'delete',
    muteHttpExceptions: true,
    headers: { Authorization: 'Bearer ' + ScriptApp.getOAuthToken() }
  });
  return res.getResponseCode();
}

function backupNow_() {
  const snap = {};
  const counts = {};
  let total = 0;
  BK_COLLS.forEach(function (c) {
    const docs = fsList_(c, MAX_SCAN);
    snap[c] = docs.map(function (d) {
      const o = { id: d.id };
      const f = d.f || {};
      Object.keys(f).forEach(function (k) { o[k] = fsVal_(f[k]); });
      return o;
    });
    counts[c] = snap[c].length;
    total += snap[c].length;
  });
  if (!total) return null;
  const createdAt = new Date().toISOString();
  const json = JSON.stringify(snap);
  const gz = Utilities.gzip(Utilities.newBlob(json, 'application/json', 'backup.json'));
  const payload = Utilities.base64Encode(gz.getBytes());
  const chunks = [];
  for (let i = 0; i < payload.length; i += BK_CHUNK) chunks.push(payload.slice(i, i + BK_CHUNK));
  const id = 'bk_' + createdAt.replace(/[-:.TZ]/g, '').slice(0, 14) + '_' + Math.random().toString(36).slice(2, 7);
  const countFields = {};
  Object.keys(counts).forEach(function (k) { countFields[k] = { integerValue: String(counts[k]) }; });
  fsWrite_('backups/' + id, {
    id: { stringValue: id },
    createdAt: { stringValue: createdAt },
    encoding: { stringValue: 'gzip+b64' },
    parts: { integerValue: String(chunks.length) },
    bytes: { integerValue: String(payload.length) },
    records: { integerValue: String(total) },
    counts: { mapValue: { fields: countFields } },
    complete: { booleanValue: false },
    by: { stringValue: 'السكريبت' },
    app: { stringValue: 'apps-script' }
  }, 'PATCH');
  for (let i = 0; i < chunks.length; i++) {
    fsWrite_('backups/' + id + '/parts/' + i, { data: { stringValue: chunks[i] } }, 'PATCH');
  }
  fsWrite_('backups/' + id, { complete: { booleanValue: true }, completedAt: { stringValue: new Date().toISOString() } }, 'PATCH');
  const list = fsList_('backups', 200).filter(function (d) {
    return fv_(d.f, 'complete') !== false && Number(fv_(d.f, 'records') || 0) > 0;
  });
  list.sort(function (a, b) { return String(fv_(b.f, 'createdAt') || '').localeCompare(String(fv_(a.f, 'createdAt') || '')); });
  const old = list.slice(BK_MAX);
  let removed = 0;
  old.forEach(function (d) { try { if (fsDel_('backups/' + d.id) < 300) removed++; } catch (e) {} });
  return { id: id, createdAt: createdAt, records: total, parts: chunks.length, bytes: payload.length, removed: removed };
}

/** بيقرا النسخة من فايرستور ويفكها زي ما الصفحة بتعمل بالظبط — إثبات إنها تترجع. */
function backupVerify(id) {
  const doc = fsFetch_(fsBase_() + '/' + CLINIC + '/backups/' + id);
  const f = doc.fields || {};
  const parts = Number(fv_(f, 'parts') || 0);
  let payload = '';
  for (let i = 0; i < parts; i++) {
    const p = fsFetch_(fsBase_() + '/' + CLINIC + '/backups/' + id + '/parts/' + i);
    payload += String(fv_(p.fields || {}, 'data') || '');
  }
  const txt = Utilities.ungzip(Utilities.newBlob(Utilities.base64Decode(payload))).getDataAsString();
  const obj = JSON.parse(txt);
  const per = BK_COLLS.map(function (c) { return c + '=' + ((obj[c] || []).length); }).join(' ');
  const noId = BK_COLLS.reduce(function (n, c) { return n + (obj[c] || []).filter(function (r) { return !r || !r.id; }).length; }, 0);
  Logger.log('verify ' + id + ': parts=' + parts + ' chars=' + payload.length + ' encoding=' + fv_(f, 'encoding') + ' records=' + fv_(f, 'records') + ' noId=' + noId);
  Logger.log('counts: ' + per);
  return { id: id, records: fv_(f, 'records'), noId: noId };
}

function backupTick_() {
  const last = pGet_('lastBackupAt') || '';
  const ms = last ? Date.parse(last) : 0;
  if (Date.now() - ms < BK_EVERY_H * 3600 * 1000) return;
  try {
    const r = backupNow_();
    if (r) { pSet_('lastBackupAt', r.createdAt); Logger.log('backup ok ' + JSON.stringify(r)); }
  } catch (e) { noteError_('النسخة الاحتياطية', e); }
}

function setWebUrl() {
  pSet_('WEB_URL', 'https://script.google.com/macros/s/AKfycbz7qS2JFG4CWuw30ZTZKH57u5wz31bGeH-F3nLhEOCgI6ts2D9TnkuOX4Myo6U4AYIz3g/exec');
  Logger.log('WEB_URL set');
}

function backupRun() {
  const r = backupNow_();
  Logger.log('created ' + JSON.stringify(r));
  if (!r) return;
  pSet_('lastBackupAt', r.createdAt);
  backupVerify(r.id);
}

/** بينشر رابط الويب ومفتاحه في المستند اللي التطبيق بيقرا منه السر (backups/_script). */
function publishHook() {
  const url = pGet_('WEB_URL') || '';
  const key = webSecret_();
  fsWrite_('backups/_script', {
    secret: { stringValue: key },
    url: { stringValue: url },
    updatedAt: { stringValue: new Date().toISOString() }
  }, 'PATCH');
  Logger.log('hook published: backups/_script (url chars=' + url.length + ', secret chars=' + key.length + ')');
}

function hookSetup() {
  pSet_('WEB_URL', 'https://script.google.com/macros/s/AKfycbz7qS2JFG4CWuw30ZTZKH57u5wz31bGeH-F3nLhEOCgI6ts2D9TnkuOX4Myo6U4AYIz3g/exec');
  publishHook();
  const r = UrlFetchApp.fetch(pGet_('WEB_URL') + '?k=' + encodeURIComponent(webSecret_()), { muteHttpExceptions: true });
  Logger.log('selfTest: HTTP ' + r.getResponseCode() + ' body=' + String(r.getContentText()).slice(0, 40));
  const bad = UrlFetchApp.fetch(pGet_('WEB_URL') + '?k=wrong', { muteHttpExceptions: true });
  Logger.log('wrongKey: HTTP ' + bad.getResponseCode() + ' body=' + String(bad.getContentText()).slice(0, 40));
}

function dryDaily() {
  DRY = true;
  try { dailyReport_(); } finally { DRY = false; pDel_('once:day:' + todayKey_()); }
}

/** إثبات إن دفعة اتسجلت النهاردة عن يوم فات بقت بتتحسب في تقرير اليوم — من غير ما تبعت حاجة. */
function proveDaily() {
  const iso = new Date().toISOString();
  const y = addDays_(todayKey_(), -1);
  const id = fxDoc_('payments', {
    patientId: { stringValue: 'prove' },
    amount: { integerValue: '150' },
    method: { stringValue: 'كاش' },
    date: { stringValue: y },
    createdAt: { stringValue: iso }
  });
  Logger.log('fixture payment ' + id + ' createdAt=' + iso + ' date=' + y);
  DRY = true;
  try { dailyReport_(); } finally { DRY = false; pDel_('once:day:' + todayKey_()); }
  Logger.log('delete code=' + fxDel_('payments', id));
}

// ======================= درايف: نفس مجلد الصفحة ونفس اسم الملف =======================
const BK_FOLDER = "Clinic App Backups";

function driveFolder_() {
  const it = DriveApp.getFoldersByName(BK_FOLDER);
  let best = null, bestScore = -1;
  while (it.hasNext()) {
    const f = it.next();
    let score = 0;
    try { const fs = f.getFiles(); while (fs.hasNext()) { if (fs.next().getName().indexOf("clinic-backup-") === 0) { score += 10; break; } } } catch (e) {}
    if (score > bestScore) { best = f; bestScore = score; }
  }
  if (best) return best;
  return DriveApp.createFolder(BK_FOLDER);
}

function driveSave_(name, b64, records) {
  const folder = driveFolder_();
  const blob = Utilities.newBlob(b64, "application/json", name);
  const file = folder.createFile(blob);
  file.setDescription("نسخة احتياطية تلقائية — " + records + " سجل · enc=gzip+b64");
  const list = [];
  const it = folder.getFiles();
  while (it.hasNext()) { const f = it.next(); if (f.getName().indexOf("clinic-backup-") === 0) list.push(f); }
  list.sort(function (a, b) { return b.getName().localeCompare(a.getName()); });
  let removed = 0;
  for (let i = 15; i < list.length; i++) { try { list[i].setTrashed(true); removed++; } catch (e) {} }
  return { id: file.getId(), name: name, bytes: blob.getBytes().length, records: records, removed: removed, folder: folder.getName() };
}

function driveProve() {
  const list = fsList_("backups", 200).filter(function (d) { return fv_(d.f, "complete") !== false && Number(fv_(d.f, "records") || 0) > 0; });
  list.sort(function (a, b) { return String(fv_(b.f, "createdAt") || "").localeCompare(String(fv_(a.f, "createdAt") || "")); });
  if (!list.length) { Logger.log("مفيش نسخة في فايرستور"); return; }
  const meta = list[0].f;
  const parts = Number(fv_(meta, "parts") || 0);
  let payload = "";
  for (let i = 0; i < parts; i++) {
    const p = fsFetch_(fsBase_() + "/" + CLINIC + "/backups/" + list[0].id + "/parts/" + i);
    payload += String(fv_(p.fields || {}, "data") || "");
  }
  const stamp = new Date().toISOString().replace(/[-:]/g, "").slice(0, 13);
  const name = "clinic-backup-" + stamp + ".json";
  const body = JSON.stringify({ secret: webSecret_(), name: name, b64: payload, records: Number(fv_(meta, "records") || 0) });
  const res = UrlFetchApp.fetch(pGet_("WEB_URL"), { method: "post", contentType: "text/plain;charset=utf-8", payload: body, muteHttpExceptions: true });
  Logger.log("[POST] HTTP " + res.getResponseCode() + " body=" + String(res.getContentText()).slice(0, 200));
  let saved = null;
  try { saved = JSON.parse(res.getContentText()); } catch (e) {}
  if (!saved || !saved.ok) return;
  const back = DriveApp.getFileById(saved.id).getBlob().getDataAsString();
  Logger.log("read-back: name=" + saved.name + " bytes=" + saved.bytes + " payloadChars=" + payload.length + " backChars=" + back.length + " identical=" + (back === payload));
  const txt = Utilities.ungzip(Utilities.newBlob(Utilities.base64Decode(back))).getDataAsString();
  const obj = JSON.parse(txt);
  let n = 0; BK_COLLS.forEach(function (c) { n += (obj[c] || []).length; });
  Logger.log("read-back decode: records=" + n + " patients=" + ((obj.patients || []).length));
}
function drivePing() {
  const f = driveFolder_();
  Logger.log('folder=' + f.getName() + ' id=' + f.getId());
}

function driveProve2() {
  const list = fsList_('backups', 200).filter(function (d) { return fv_(d.f, 'complete') !== false && Number(fv_(d.f, 'records') || 0) > 0; });
  list.sort(function (a, b) { return String(fv_(b.f, 'createdAt') || '').localeCompare(String(fv_(a.f, 'createdAt') || '')); });
  if (!list.length) { Logger.log('no backup'); return; }
  const meta = list[0].f;
  const parts = Number(fv_(meta, 'parts') || 0);
  let payload = '';
  for (let i = 0; i < parts; i++) {
    const p = fsFetch_(fsBase_() + '/' + CLINIC + '/backups/' + list[0].id + '/parts/' + i);
    payload += String(fv_(p.fields || {}, 'data') || '');
  }
  const stamp = new Date().toISOString().replace(/[-:]/g, '').slice(0, 13);
  const name = 'clinic-backup-' + stamp + '.json';
  const r = driveSave_(name, payload, Number(fv_(meta, 'records') || 0));
  Logger.log('saved: ' + JSON.stringify(r));
  const back = DriveApp.getFileById(r.id).getBlob().getDataAsString();
  Logger.log('read-back identical=' + (back === payload) + ' bytes=' + back.length);
  const obj = JSON.parse(Utilities.ungzip(Utilities.newBlob(Utilities.base64Decode(back))).getDataAsString());
  let n = 0; BK_COLLS.forEach(function (c) { n += (obj[c] || []).length; });
  Logger.log('decoded records=' + n + ' patients=' + ((obj.patients || []).length) + ' bookings=' + ((obj.bookings || []).length));
}

function fixHook() {
  pSet_('WEB_URL', 'https://script.google.com/macros/s/AKfycbxbGrau_L-odO2qJmuTLV-PR8OhgBmmzfouRrvvtQmC6C5ooizrvJhEpNM-_Q0Zetdy_g/exec');
  publishHook();
  const r = UrlFetchApp.fetch(pGet_('WEB_URL'), { method: 'post', contentType: 'text/plain;charset=utf-8', payload: JSON.stringify({ secret: 'wrong', name: 'x.json', b64: 'x' }), muteHttpExceptions: true });
  Logger.log('post guard: HTTP ' + r.getResponseCode() + ' body=' + String(r.getContentText()).slice(0, 40));
  Logger.log('web_url=' + pGet_('WEB_URL'));
}

function fixHook2() {
  pSet_('WEB_URL', 'https://script.google.com/macros/s/AKfycbxbGrau_L-odO2qJmuTLV-PR8OhgBmmzfouRrvvtQmC6C5ooizrvJhEpNM-_Q0Zetdy_g/exec');
  publishHook();
  try { DriveApp.getFileById('1MZXnpYUgwD0uGYf7f4BytVk-s0rg9_nv').setTrashed(true); Logger.log('dup trashed'); } catch (e) { Logger.log('dup: ' + e.message); }
  const bad = UrlFetchApp.fetch(pGet_('WEB_URL'), { method: 'post', contentType: 'text/plain;charset=utf-8', payload: JSON.stringify({ secret: 'wrong', name: 'x.json', b64: 'x' }), muteHttpExceptions: true });
  Logger.log('wrong secret: HTTP ' + bad.getResponseCode() + ' body=' + String(bad.getContentText()).slice(0, 30));
  const good = UrlFetchApp.fetch(pGet_('WEB_URL'), { method: 'post', contentType: 'text/plain;charset=utf-8', payload: JSON.stringify({ secret: webSecret_(), name: 'clinic-backup-' + new Date().toISOString().replace(/[-:]/g, '').slice(0, 13) + '.json', b64: 'AAAA', records: 0 }), muteHttpExceptions: true });
  Logger.log('right secret: HTTP ' + good.getResponseCode() + ' body=' + String(good.getContentText()).slice(0, 120));
}

function dropJunk() {
  try { DriveApp.getFileById('1WOwmDOw2-WkYbI8u09gpha4QhOmRvXzK').setTrashed(true); Logger.log('junk trashed'); } catch (e) { Logger.log('junk: ' + e.message); }
  const f = driveFolder_();
  const it = f.getFiles();
  const names = [];
  while (it.hasNext()) { const x = it.next(); if (x.getName().indexOf('clinic-backup-') === 0) names.push(x.getName()); }
  names.sort();
  Logger.log('files in folder: ' + names.length + ' | newest=' + names[names.length - 1] + ' | oldest=' + names[0]);
}

function restoreTwo() {
  const mine = { '1MZXnpYUgwD0uGYf7f4BytVk-s0rg9_nv': 1, '1WOwmDOw2-WkYbI8u09gpha4QhOmRvXzK': 1 };
  const list = [];
  const it = DriveApp.getTrashedFiles();
  while (it.hasNext()) {
    const f = it.next();
    const n = f.getName();
    if (n.indexOf('clinic-backup-') !== 0) continue;
    if (mine[f.getId()]) continue;
    list.push({ id: f.getId(), name: n, f: f });
  }
  list.sort(function (a, b) { return a.name.localeCompare(b.name); });
  Logger.log('candidates in trash: ' + list.length);
  list.slice(0, 2).forEach(function (x) { try { x.f.setTrashed(false); Logger.log('restored ' + x.name); } catch (e) { Logger.log('restore failed ' + x.name + ': ' + e.message); } });
  const it2 = driveFolder_().getFiles();
  const names = [];
  while (it2.hasNext()) { const x = it2.next(); if (x.getName().indexOf('clinic-backup-') === 0) names.push(x.getName()); }
  names.sort();
  Logger.log('active: ' + names.length + ' | oldest=' + names[0] + ' | newest=' + names[names.length - 1]);
}
