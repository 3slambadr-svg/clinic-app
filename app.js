/* ==========================================================================
   عيادة دكتور محمود سعيد بدر — تطبيق إدارة العيادة
   Vanilla JS · local-first · PWA
   ========================================================================== */
'use strict';

const DB_KEY = 'clinic_app_db_v1';
const SESSION_KEY = 'clinic_app_session_v1';
const APP_VERSION = '1.0.57 · 20270102D';
// علامة النسخة الشغالة جوه الصفحة نفسها: أي حد (أو أي فحص) يقدر يشوف النسخة اللي ماسكة فعلًا
// من غير ما يفتح شاشة الإعدادات — دي الإجابة الواحدة على «هو اتحدّث ولا لأ».
try {
  var __vm = document.createElement('meta');
  __vm.setAttribute('name', 'app-version');
  __vm.setAttribute('content', APP_VERSION);
  document.head.appendChild(__vm);
} catch (e) {}

/* ---------------------------- helpers ---------------------------- */
const $  = (s, r = document) => r.querySelector(s);
const $$ = (s, r = document) => Array.from(r.querySelectorAll(s));
// **معرّف من مولّد عشوائي آمن مش `Math.random`** (CodeQL ١/١ ٦:٠٩ ص): `Math.random`
// متوقَّع، ومعرّف الدفعة/الزيارة هو اللي بيمنع تكرار السجل. `crypto.randomUUID` لو
// موجود، وإلا `getRandomValues`، وإلا آخر حل `Math.random` (متصفح قديم جدًا).
const uid = (p = 'id') => {
  let tail = '';
  try {
    if (window.crypto && crypto.randomUUID) tail = crypto.randomUUID().replace(/-/g, '').slice(0, 12);
    else if (window.crypto && crypto.getRandomValues) {
      const a = new Uint8Array(6);
      crypto.getRandomValues(a);
      tail = Array.from(a, b => b.toString(16).padStart(2, '0')).join('');
    }
  } catch (e) { tail = ''; }
  if (!tail) tail = Math.random().toString(36).slice(2, 7);
  return p + '_' + Date.now().toString(36) + tail;
};
const esc = (s) => String(s == null ? '' : s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
// **الشاشة بتتبني من عناصر DOM، والقيم اللي جاية من المستخدم بتتحط كنص** (CodeQL ١/١):
// اسم المريض، الملاحظة، التليفون، العنوان، اسم الخدمة، الجرعة، الإيميل — كل دي بتتحط
// بـ`textContent` جوه عنصر، مش جوه نص HTML، فمستحيل تتحوّل لوسم أو كود حتى لو فيها < > " ' &
const txt = (v) => document.createTextNode(String(v == null ? '' : v));
function h(tag, attrs, kids) {
  const el = document.createElement(tag);
  if (attrs) Object.keys(attrs).forEach(function (k) {
    const v = attrs[k];
    if (v == null || v === false) return;
    if (k === 'text') el.textContent = String(v);
    else if (k === 'class') el.className = String(v);
    else el.setAttribute(k, String(v));
  });
  (kids || []).forEach(function (k) {
    if (k == null || k === false) return;
    el.appendChild(typeof k === 'string' || typeof k === 'number' ? txt(k) : k);
  });
  return el;
}
// حارس أخير عند نقطتين بس بيدخلهم HTML مبني من الكود نفسه (الشاشات والمودال):
// لو النص فيه سكربت أو onerror أو javascript: بيتشال، والنص العادي بيعدي زي ما هو
// بالحرف من غير أي تغيير (فحص سريع الأول، فمفيش أي كلفة في الحالة العادية).
const UNSAFE_MARKUP = /<\s*\/?\s*(script|iframe|object|embed|style|link|meta|base)\b|\son[a-z]+\s*=|javascript\s*:/i;
function safeMarkup(html) {
  const src = String(html == null ? '' : html);
  if (!UNSAFE_MARKUP.test(src)) return src;
  try {
    const doc = new DOMParser().parseFromString('<div id="__safe_root">' + src + '</div>', 'text/html');
    const root = doc.getElementById('__safe_root');
    if (!root) return '';
    Array.prototype.forEach.call(root.querySelectorAll('script,iframe,object,embed,style,link,meta,base'), function (n) {
      if (n.parentNode) n.parentNode.removeChild(n);
    });
    Array.prototype.forEach.call(root.querySelectorAll('*'), function (n) {
      Array.prototype.slice.call(n.attributes).forEach(function (a) {
        const name = String(a.name || '').toLowerCase();
        const val = String(a.value || '').replace(/[\u0000-\u001f]/g, '');
        if (name.indexOf('on') === 0) n.removeAttribute(a.name);
        else if (/^(href|src|action|formaction|xlink:href)$/.test(name) && /^\s*javascript\s*:/i.test(val)) n.removeAttribute(a.name);
      });
    });
    return root.innerHTML;
  } catch (e) { return ''; }
}
const clamp = (n, a, b) => Math.min(b, Math.max(a, n));
const num = (v) => { const n = Number(String(v == null ? '' : v).replace(/[^\d.-]/g, '')); return isFinite(n) ? n : 0; };

/**
 * **حدود الفلوس على القيمة اللي بتتكتب، مش على الـinput** (المراجع ١/١ ٥:٢٧ ص):
 * `min="0"` في HTML حماية متصفح بس — أي مسار تاني (استرجاع، استيراد، طابور قديم)
 * بيكتب اللي في الملف. الدفعات والمصروفات والخصومات لازم تكون رقم، مش سالبة، وأقل من
 * أو تساوي ١٠٠٬٠٠٠.
 */
const MONEY_MAX = 100000;
function moneyProblem(v, label) {
  const name = label || 'المبلغ';
  if (v === '' || v === null || v === undefined) return 'اكتب ' + name;
  const n = Number(v);
  if (!isFinite(n)) return name + ' لازم يكون رقم';
  if (n < 0) return name + ' ميكونش بالسالب';
  if (n > MONEY_MAX) return name + ' أكبر من ' + MONEY_MAX;
  return null;
}
const sum = (arr, f) => arr.reduce((t, x) => t + num(f(x)), 0);

function todayISO(d = new Date()) {
  const p = (n) => String(n).padStart(2, '0');
  return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate());
}
function addDays(iso, n) { const d = new Date(iso + 'T00:00:00'); d.setDate(d.getDate() + n); return todayISO(d); }
function daysBetween(a, b) { // whole days from a to b
  const d1 = new Date(a + 'T00:00:00'), d2 = new Date(b + 'T00:00:00');
  return Math.round((d2 - d1) / 86400000);
}
function fmtDate(iso, opts) {
  if (!iso) return '—';
  const d = new Date(String(iso).slice(0, 10) + 'T00:00:00');
  if (isNaN(d)) return '—';
  return d.toLocaleDateString('ar-EG-u-nu-latn', opts || { weekday: 'short', day: 'numeric', month: 'long' });
}
// الوقت بنظام 12 ساعة مع ص/م: 16:00 ← 4:00 م · 09:30 ← 9:30 ص
function h12(h) { const x = Number(h) % 24; return x % 12 === 0 ? 12 : x % 12; }
function fmtTime(t) {
  if (!t) return '—';
  // أرقام عربية-هندية («١٢:٣٠ م») كانت بتفشل في الـregex وبترجع «—»: بنطبّعها الأول.
  const s = String(t)
    .replace(/[\u0660-\u0669]/g, d => String.fromCharCode(d.charCodeAt(0) - 0x0660 + 48))
    .replace(/[\u06F0-\u06F9]/g, d => String.fromCharCode(d.charCodeAt(0) - 0x06F0 + 48))
    .trim();
  // نص 12 ساعة أصلاً («4:00 م») — ممنوع نعدّي عليه: الـregex اللي تحت بياخد 4 ويحسبها ص
  // فـ«4:00 م» كانت بتطلع «4:00 ص»، يعني بعد الضهر يبقى قبله.
  // القيمة أصلاً متعلمة ص/م: العلامة هي الحكم ومابنحسبهاش من الساعة تاني.
  // الساعة بس بتتظبط على 1..12 («0:30 ص» ← «12:30 ص»، «16:30 م» ← «4:30 م»).
  const done = s.match(/^(\d{1,2}):(\d{2})\s*(ص|م)$/);
  if (done) return h12(done[1]) + ':' + done[2] + '\u00A0' + done[3];
  const m = s.match(/^(\d{1,2}):(\d{2})/);
  if (m) return h12(m[1]) + ':' + m[2] + '\u00A0' + (Number(m[1]) < 12 ? 'ص' : 'م');
  // ISO أو تاريخ كامل جاي من مكان تاني
  const d = new Date(s);
  if (!isNaN(d)) return fmtHM(d);
  return '—';
}
// وقت من تاريخ/آخر تحديث — بنفس نظام 12 ساعة
function fmtHM(iso) {
  const d = iso instanceof Date ? iso : new Date(iso);
  if (isNaN(d)) return '—';
  const p = (n) => String(n).padStart(2, '0');
  const h = d.getHours();
  return h12(h) + ':' + p(d.getMinutes()) + '\u00A0' + (h < 12 ? 'ص' : 'م');
}
// خانة الوقت في الفورم بتيجي من نظام الموبايل (ساعات 24) — بنكتب جنبها القراءة بنظام 12 ساعة وبتتحدث وهي بيكتب
document.addEventListener('input', function (e) {
  const t = e.target;
  if (!t || !t.matches || !t.matches('[data-time12]')) return;
  const hint = t.parentElement && t.parentElement.querySelector('.time12-hint');
  if (hint) hint.textContent = fmtTime(t.value);
});
// تاريخ مكتوب بإيده: بنعلّمه على الخانة نفسها، وبنسنك التاريخ المخفي معاه
document.addEventListener('input', function (e) {
  const t = e.target;
  if (!t || !t.matches || !t.matches('input[data-act=dateText]')) return;
  t.dataset.manual = '1';
  const hid = t.form ? t.form.querySelector('input[name=date]') : null;
  const iso = parseDMY(t.value);
  if (hid && iso) hid.value = iso;
});

// تاريخ قصير بالأرقام: 16/12 (وبالسنة لو مش نفس السنة)
function fmtDM(iso) {
  const p = String(iso || '').slice(0, 10).split('-');
  if (p.length < 3) return '—';
  const sameYear = p[0] === String(new Date().getFullYear());
  return sameYear ? p[2] + '/' + p[1] : p[2] + '/' + p[1] + '/' + p[0];
}
// تاريخ بالأرقام: 16/12 06:33 ص
function fmtStamp(iso) {
  const d = new Date(iso);
  if (isNaN(d)) return '—';
  const p = (n) => String(n).padStart(2, '0');
  const h = d.getHours();
  // نفس شكل fmtTime بالحرف: ساعة من غير صفر، ومسافة غير قابلة للكسر قبل ص/م (SPEC 107)
  return p(d.getDate()) + '/' + p(d.getMonth() + 1) + ' ' + h12(h) + ':' + p(d.getMinutes()) + '\u00A0' + (h < 12 ? 'ص' : 'م');
}
// شهر بالشكل شهر/سنة (12/2026)
function myOf(iso) { const p = String(iso || '').split('-'); return p.length >= 2 ? p[1] + '/' + p[0] : ''; }
function parseMY(txt) {
  const m = String(txt || '').trim().match(/^(\d{1,2})\s*[\/\-.]\s*(\d{4})$/);
  if (!m) return null;
  const mo = Number(m[1]), y = Number(m[2]);
  if (mo < 1 || mo > 12 || y < 2000 || y > 2100) return null;
  return y + '-' + String(mo).padStart(2, '0');
}

// تاريخ بالشكل يوم/شهر/سنة زي ما بيقراه
function dmy(iso) {
  const p = String(iso || '').slice(0, 10).split('-');
  return p.length === 3 ? p[2] + '/' + p[1] + '/' + p[0] : '';
}
function parseDMY(txt) {
  const m = String(txt || '').trim().match(/^(\d{1,2})[\/\-.](\d{1,2})[\/\-.](\d{4})$/);
  if (!m) return null;
  const d = Number(m[1]), mo = Number(m[2]), y = Number(m[3]);
  if (d < 1 || d > 31 || mo < 1 || mo > 12 || y < 2000 || y > 2100) return null;
  const dt = new Date(y, mo - 1, d);
  if (dt.getDate() !== d || dt.getMonth() !== mo - 1) return null;
  return todayISO(dt);
}

// تاريخ بأي شكل بنكتبه (2026-12-31 · 31/12/2026) كـ ISO — عشان المقارنة تبقى بالقيمة مش بالحروف
function isoOf(v) {
  const s = String(v == null ? '' : v).trim();
  if (!s) return '';
  const iso = s.slice(0, 10);
  if (/^\d{4}-\d{2}-\d{2}$/.test(iso)) {
    const d = new Date(iso + 'T00:00:00');
    return isNaN(d.getTime()) ? '' : iso;
  }
  return parseDMY(s) || '';
}
// نص بسيط للمبلغ للتوست (التوست بيحط نص عادي، مش HTML)
function moneyTxt(n) { return plainMoney(n) + ' ج.م'; }
function money(n) {
  const v = Math.round(num(n) * 100) / 100;
  return '<span class="money" dir="ltr">' + v.toLocaleString('en-US') + '</span> <small class="muted">ج.م</small>';
}
// الفلوس بالكلام مش بإشارة سالب (قاعدة إسلام، ٢٨/١٢/٢٠٢٦): مفيش «−» ولا «+» قبل أي مبلغ.
// نفس كلام التطبيق: صافي الكاش «زيادة / عجز / متصفّي»، والربح «ربح / خسارة».
function moneyNet(v) {
  const n = Math.round(num(v) * 100) / 100;
  return n > 0 ? 'زيادة ' + money(n) : n < 0 ? 'عجز ' + money(-n) : 'متصفّي';
}
function profitText(v) {
  const n = Math.round(num(v) * 100) / 100;
  return n > 0 ? 'ربح ' + plainMoney(n) : n < 0 ? 'خسارة ' + plainMoney(-n) : '0';
}
function waNumber(phone) {
  let d = String(phone || '').replace(/\D/g, '');
  if (!d) return '';
  if (d.startsWith('00')) d = d.slice(2);
  if (d.startsWith('0')) d = '20' + d.slice(1);
  else if (d.length === 10 && d.startsWith('1')) d = '20' + d;
  return d;
}
const WA_PATH = 'M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51a12.8 12.8 0 0 0-.57-.01c-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625.712.227 1.36.195 1.872.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413Z';
function waIcon(size) {
  const s = size || 19;
  return '<svg class="ic-svg" width="' + s + '" height="' + s + '" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true"><path d="' + WA_PATH + '"/></svg>';
}
function waBtn(phone, text, title, pkg) {
  if (!waNumber(phone)) return '';
  return `<button type="button" class="wa-btn" title="${esc(title || 'تذكير واتساب')}" aria-label="${esc(title || 'تذكير واتساب')}" data-act="waOpen" data-phone="${esc(phone)}" data-text="${esc(text || '')}"${pkg ? ` data-pkg="${esc(pkg)}"` : ''}>${waIcon(19)}</button>`;
}
function bookingWaText(b) {
  const when = fmtDate(b.date, { weekday: 'long', day: 'numeric', month: 'long' });
  return 'أهلاً ' + (b.patientName || '') + '، تذكير بموعدك في ' + db.clinic.name + ' يوم ' + when +
    (b.time ? ' الساعة ' + fmtTime(b.time) : '') + '. لو محتاج تغيّر الموعد كلمنا. شكراً 🙏';
}
function followupWaText(f) {
  const nm = patientName(f.patientId);
  return 'أهلاً ' + nm + '، متابعة من ' + db.clinic.name + ' — ميعاد المتابعة ' + fmtDate(f.date) +
    '. لو حابب تحجز كلمنا. شكراً 🙏';
}
// كل أزرار واتساب في التطبيق بتمشي من هنا — عشان السلوك ميبقاش مختلف من شاشة لشاشة.
// القاعدة اللي الدكتور طلبها: كل حاجة تروح على واتساب بزنس (com.whatsapp.w4b) من غير ما يسأله يختار،
// ما عدا طلب المستلزمات بيروح على الواتساب العادي (com.whatsapp).
// لو التطبيق المطلوب مش متسطب، أندرويد بيروح لرابط wa.me اللي بيفتح المتاح (أو يسأله يختار) — مش بيفشل بصمت.
// wa.me العادي فاضل بس للنظام اللي مش أندرويد (آيفون/كمبيوتر) لأن الـ intent مش موجود هناك.
// واتساب من صفحة ويب: على أندرويد بنبعت intent:// بـ package=com.whatsapp.w4b
// (واتساب بزنس بالعافية)، وأي جهاز تاني بياخد wa.me — واللي بيرد على wa.me بيختاره
// النظام مش الصفحة. يعني «بزنس بس» مضمون على أندرويد بس، واللي عايزه مضمون في كل حال
// يبقى شغل التطبيق الأصلي. ده مش باج، ده حد الصفحة نفسها.
const WA_PKG = { business: 'com.whatsapp.w4b', regular: 'com.whatsapp' };
function waLink(phone, text, pkg) {
  const n = waNumber(phone);
  if (!n) return '';
  const web = 'https://wa.me/' + n + (text ? '?text=' + encodeURIComponent(text) : '');
  if (!/Android/i.test(navigator.userAgent || '')) return web;
  const q = '?phone=' + n + (text ? '&text=' + encodeURIComponent(text) : '');
  const pk = 'package=' + (pkg || WA_PKG.business) + ';';
  return 'intent://send' + q + '#Intent;scheme=whatsapp;' + pk + 'S.browser_fallback_url=' + encodeURIComponent(web) + ';end';
}
function openWa(phone, text, pkg) {
  const link = waLink(phone, text, pkg);
  if (!link) return false;
  if (/Android/i.test(navigator.userAgent || '')) window.location.href = link;
  else window.open(link, '_blank');
  return true;
}
function saveRxFiles(files) {
  (files || []).forEach(f => {
    const a = document.createElement('a');
    a.href = URL.createObjectURL(f); a.download = f.name;
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 6000);
  });
}
function toast(msg) {
  const el = $('#toast');
  el.textContent = msg; el.hidden = false;
  el.classList.remove('toast-out');
  // التوست اللي بييجي والتاني ظاهر لازم يبان إنه وصل: بنعيد الحركة من أولها
  try { el.style.animation = 'none'; void el.offsetWidth; el.style.animation = ''; } catch (e) {}
  clearTimeout(toast._t); clearTimeout(toast._h);
  toast._t = setTimeout(() => {
    try { el.classList.add('toast-out'); } catch (e) {}
    toast._h = setTimeout(() => { el.hidden = true; el.classList.remove('toast-out'); }, 160);
  }, 2600);
}
async function sha256(text) {
  const enc = new TextEncoder().encode(text);
  const buf = await crypto.subtle.digest('SHA-256', enc);
  return Array.from(new Uint8Array(buf)).map(b => b.toString(16).padStart(2, '0')).join('');
}
async function hashPass(pass, salt) { return sha256(salt + '::' + pass); }
// اسم المستخدم اللي يبان في القوايم: الاسم، ولو فاضي بناخد أول جزء من الإيميل
function userLabel(u) {
  const n = String((u && u.name) || '').trim();
  if (n) return n;
  const e = String((u && u.email) || '').trim();
  return e ? e.split('@')[0] : 'بدون اسم';
}
function initials(name) { return String(name || '؟').trim().charAt(0); }


/* ---------------------------- icons ---------------------------- */
const ICON_PATHS = {
  home: '<path d="M3 10.6 12 3l9 7.6V21H3z"/><path d="M9.5 21v-6h5v6"/>',
  calendar: '<rect x="3" y="5" width="18" height="16" rx="2.5"/><path d="M8 3v4M16 3v4M3 10h18"/>',
  tooth: '<path d="M12 3.2c-2 0-3.1.9-4.6.9-1 0-2.1 0-2.9 1.4-.9 1.6-.2 4.2.4 6.5.4 1.7.6 3 1.2 4.6.4 1.1.8 2 1.6 2 .9 0 1.1-1.2 1.5-2.6.3-1.2.6-2.4 1.6-2.4h2.4c1 0 1.3 1.2 1.6 2.4.4 1.4.6 2.6 1.5 2.6.8 0 1.2-.9 1.6-2 .6-1.6.8-2.9 1.2-4.6.6-2.3 1.3-4.9.4-6.5-.8-1.4-1.9-1.4-2.9-1.4-1.5 0-2.6-.9-4.6-.9z"/>',
  wallet: '<rect x="3" y="6" width="18" height="13" rx="2.5"/><path d="M3 10h18M16.5 14.5h1.5"/>',
  receipt: '<path d="M6 3h12v18l-3-2-3 2-3-2-3 2z"/><path d="M9.5 8h5M9.5 12h5"/>',
  pill: '<path d="M10.6 3.6a5 5 0 0 1 7 7l-7 7a5 5 0 0 1-7-7z"/><path d="M8.5 8.5l7 7"/>',
  chart: '<path d="M4 20V10M10 20V4M16 20v-7M2 20h20"/>',
  gear: '<circle cx="12" cy="12" r="3.2"/><path d="M12 2.8v2.4M12 18.8v2.4M4.6 7.4l2 1.2M17.4 15.4l2 1.2M4.6 16.6l2-1.2M17.4 8.6l2-1.2"/>',
  plus: '<path d="M12 5v14M5 12h14"/>',
  bell: '<path d="M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18c0-2-3-2-3-8.5"/><path d="M10.3 20.5a2 2 0 0 0 3.4 0"/>',
  moon: '<path d="M20.5 13.2A8.6 8.6 0 1 1 10.8 3.5a6.8 6.8 0 0 0 9.7 9.7z"/>',
  sun: '<circle cx="12" cy="12" r="4"/><path d="M12 2.5v2M12 19.5v2M4.2 4.2l1.4 1.4M18.4 18.4l1.4 1.4M2.5 12h2M19.5 12h2M4.2 19.8l1.4-1.4M18.4 5.6l1.4-1.4"/>',
  menu: '<path d="M4 7h16M4 12h16M4 17h16"/>',
  search: '<circle cx="11" cy="11" r="7"/><path d="M16.5 16.5 21 21"/>',
  chat: '<path d="M21 11.5a8.5 8.5 0 0 1-12.3 7.6L3.5 21l1.9-5.2A8.5 8.5 0 1 1 21 11.5z"/>',
  print: '<path d="M7 8V3h10v5"/><rect x="3" y="8" width="18" height="8" rx="2"/><path d="M7 14h10v7H7z"/>',
  check: '<path d="M20 6.5 9.5 17 4 11.5"/>',
  alert: '<path d="M12 3.5 21 20H3z"/><path d="M12 9.5v5M12 17.4v.1"/>',
  user: '<circle cx="12" cy="8" r="3.6"/><path d="M4.5 21c.7-3.6 3.7-5.5 7.5-5.5s6.8 1.9 7.5 5.5"/>',
  clock: '<circle cx="12" cy="12" r="9"/><path d="M12 7v5.4l3.4 2"/>',
  edit: '<path d="M4 20h4l10-10-4-4L4 16z"/><path d="M14.5 5.5l4 4"/>',
  copy: '<rect x="9" y="9" width="11" height="11" rx="2.5"/><path d="M15 9V6.5A2.5 2.5 0 0 0 12.5 4H6.5A2.5 2.5 0 0 0 4 6.5v6A2.5 2.5 0 0 0 6.5 15H9"/>',
  trash: '<path d="M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13"/>',
  money: '<circle cx="12" cy="12" r="9"/><path d="M12 7v10M9.5 9.5c0-1 1.1-1.7 2.5-1.7s2.5.7 2.5 1.7-1.1 1.6-2.5 1.6-2.5.7-2.5 1.7 1.1 1.7 2.5 1.7 2.5-.7 2.5-1.7"/>',
  card: '<rect x="2.5" y="5" width="19" height="14" rx="2.5"/><path d="M2.5 10h19"/>',
  phone: '<rect x="7" y="2.5" width="10" height="19" rx="2.5"/><path d="M10.5 18.5h3"/>',
  box: '<path d="M12 3 3 7.6v8.8L12 21l9-4.6V7.6z"/><path d="M3 7.6 12 12.2l9-4.6M12 12.2V21"/>',
  bank: '<path d="M3 9.5 12 4l9 5.5"/><path d="M5 9.5V19M9.5 9.5V19M14.5 9.5V19M19 9.5V19"/><path d="M3 19h18"/>'
};
function icon(name, size) {
  const s = size || 18;
  const p = ICON_PATHS[name] || ICON_PATHS.home;
  return '<svg class="ic-svg" width="' + s + '" height="' + s + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + p + '</svg>';
}

/* ---------------------------- data ---------------------------- */
const SEED_SERVICES = [
  { name: 'كشف', price: 50 },
  { name: 'تنظيف جير (الجلسة)', price: 250 },
  { name: 'حشو أطفال', price: 600 },
  { name: 'خلع أطفال', price: 100 },
  { name: 'مادة حافظ أسنان', price: 400 },
  { name: 'دعامة تفصيل', price: 800 },
  { name: 'حافظ مسافة', price: 800 },
  { name: 'إعادة معالجة', price: 1500 }
];

const ALL_PERMS = [
  { key: 'book', label: 'الحجز وتعديل المواعيد' },
  { key: 'checkin', label: 'تسجيل الحضور والانتظار' },
  { key: 'patients', label: 'عرض المرضى وملفاتهم' },
  { key: 'accounts', label: 'الحسابات والمدفوعات والمديونيات' },
  // مفتاح التطبيق: قراية الأسعار والأرصدة من غير تسجيل فلوس (الاسم زي SettingsStore.PERMS عندهم)
  { key: 'money_view', label: 'شوف الأسعار والأرصدة (من غير تسجيل فلوس)' },
  { key: 'reports', label: 'التقارير والأرباح' },
  { key: 'prices', label: 'تعديل الخدمات والأسعار' },
  { key: 'expenses', label: 'المصروفات' },
  { key: 'prescribe', label: 'كتابة الروشتات' },
  { key: 'delete', label: 'حذف البيانات' },
  { key: 'settings', label: 'الإعدادات والمستخدمين' },
  // مفتاح التطبيق: رمز التحميل اللي بيظهر للمريض
  { key: 'qr', label: 'إظهار رمز التحميل' }
];
const ADMIN_PERMS = ALL_PERMS.reduce((o, p) => (o[p.key] = true, o), {});
const ASSISTANT_PERMS = { book: true, checkin: true, patients: true, accounts: false, money_view: false, reports: false, prices: false, expenses: false, prescribe: true, delete: false, settings: false, qr: false };

function defaultDB() {
  return {
    version: 1,
    createdAt: new Date().toISOString(),
    updatedAt: new Date().toISOString(),
    clinic: {
      name: 'دكتور محمود سعيد بدر',
      subtitle: 'عيادة أسنان',
      address: 'ابودره شارع مدرسه الاعدادي بجوار صيدلية د/امل عصام',
      phone: '01500771404',
      hours: 'كل يوم من 3 العصر لـ 12 بالليل',
      // الترحيل من السيرفر (١/١): آخر قيمة شافها الجهاز من مستند العيادة. الافتراضي
      // مقفول، فأول تشغيل قبل ما تيجي السحابة بيسلك زي الأول بالحرف.
      rolloverOnServer: (function () { try { return localStorage.getItem('clinic_roll_srv') === '1'; } catch (e) { return false; } })()
    },
    settings: { theme: 'light', driveClientId: '', driveSync: false, lastBackupAt: null, lastSyncAt: null, overdueDays: 7, supplyTemplate: '' },
    users: [],
    services: SEED_SERVICES.map((s, i) => ({ id: uid('svc'), name: s.name, price: s.price, active: true, order: i })),
    patients: [], bookings: [], visits: [], payments: [], expenses: [],
    drugs: [], prescriptions: [], followups: [], discounts: [],
    // مستلزمات العيادة: الاستورات بتتبدأ بالاتنين اللي الدكتور طلبهم، والنواقص والدفعات فاضية
    stores: SEED_STORES.map(x => ({ id: uid('str'), name: x.name, phone: x.phone, opening: 0 })),
    supplies: [], storePays: []
  };
}

let db = null;
let me = null;

function loadDB() {
  try {
    const raw = secGetText(dbKey());
    if (!raw) return null;
    const parsed = JSON.parse(raw);
    const base = defaultDB();
    return Object.assign(base, parsed, {
      clinic: Object.assign(base.clinic, parsed.clinic || {}),
      settings: Object.assign(base.settings, parsed.settings || {})
    });
  } catch (e) { console.error('load failed', e); return null; }
}
const DB_KEY_CLOUD_CACHE = 'clinic_app_db_cloud_cache';
function dbKey() { return cloudEnabled() ? DB_KEY_CLOUD_CACHE : DB_KEY; }

/* ==================== مخزن مشفّر للأسرار المحلية ====================
   طابور الأوفلاين (`clinic_outbox_v1`) وسجل الأخطاء (`clinic_err_log`) كانوا
   بيتحفظوا نص صريح على الجهاز: أسماء مرضى، مبالغ، وأرقام تليفونات. دلوقتي
   بيتحفظوا مشفّرين AES-GCM، والمفتاح CryptoKey غير قابل للاستخراج
   (extractable=false) ومحفوظ في IndexedDB — بيتولّد مرة واحدة لكل جهاز
   ومابيخرجش من المتصفح، فحتى اللي يقرا ملفات المتصفح مايقدرش يفك التشفير.
   باقي الملف بيكتب ويقرا بشكل متزامن زي ما هو: المرآة في الذاكرة، والتشفير
   في الخلفية بترتيب مضمون. مفيش كتابة ساذجة للبيانات دي على الجهاز، والنسخة
   القديمة الساذجة بتتشال أول ما تتشفّر. */
const SEC_IDB = 'clinic_secure_store_v1';
const SEC_IDB_STORE = 'keys';
const SEC_IDB_KEY = 'local_v1';
const SEC_ENC_SUFFIX = '.enc';
const SEC_OUTBOX_KEY = 'clinic_outbox_v1';
const SEC_ERR_KEY = 'clinic_err_log';
let secCryptoKey = null;
// **حالة التشفير على الجهاز**: 'enc' = فيه مفتاح متخزّن في IndexedDB ومتحقق منه،
// 'plain' = التشفير مش مضمون على الجهاز ده (مفيش WebCrypto، أو IDB مش راضي يخزّن).
// القاعدة: ممنوع نكتب مشفّر بمفتاح في الذاكرة بس — أول إعادة تحميل المفتاح يضيع،
// والقاعدة تتقري فاضية والنسخة القديمة تتحفظ على جنب. (المراجع ١/١ ٩:٤٠ ص)
let secMode = 'enc';
let secModeWhy = '';
let secBannerShown = false;
let secWhy = 'لسه';            // سبب قصير للتشخيص، من غير أي بيانات
const secChain = {};           // ترتيب كتابات كل مفتاح
let secNoticeAt = 0;
let secPlainLogged = false;
function secNotice() {
  const now = Date.now();
  if (now - secNoticeAt < 60000) return;
  secNoticeAt = now;
  try { if (typeof toast === 'function') toast('مش قادر أحفظ على الجهاز — المساحة مليانة؟'); } catch (e) {}
}
// **التشفير مش شغال على الجهاز ده**: لازم تبان للمستخدم، مش تفضل ساكتة.
// شريط ثابت جوّا التطبيق (مش توست بيختفي) + سطر واحد في سجل الأخطاء للتشخيص.
function secPlainBanner() {
  if (secMode === 'enc') return;
  if (!secBannerShown) {
    secBannerShown = true;
    try { logErr('تخزين', 'التشفير مش شغال على الجهاز ده (' + (secModeWhy || '؟') + ') — البيانات محفوظة نص عادي'); } catch (e) {}
  }
  // النداء ممكن يحصل قبل ما التطبيق يفتح (#app لسه مش موجود): بنحاول تاني كل مرة،
  // والشريط نفسه بيتحط مرة واحدة بس.
  const app = document.getElementById('app');
  if (!app || document.getElementById('secplain')) return;
  const bar = document.createElement('div');
  bar.id = 'secplain';
  bar.className = 'secplain';
  bar.title = 'سبب: ' + (secModeWhy || '؟');
  bar.innerHTML = '<span>التشفير مش شغال على الجهاز ده — بيانات العيادة محفوظة نص عادي على الموبايل</span>';
  app.appendChild(bar);
}

function secB64(buf) {
  const b = new Uint8Array(buf); let s = '';
  for (let i = 0; i < b.length; i++) s += String.fromCharCode(b[i]);
  return btoa(s);
}
function secUnb64(str) {
  const bin = atob(str); const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}
function secIdbOpen() {
  return new Promise(function (res, rej) {
    if (!window.indexedDB) return rej(new Error('no-idb'));
    let rq, settled = false, timer = null;
    // **IDB ممكن يعلّق**: تاب تاني فاتح نسخة قديمة (blocked)، أو بروفايل مقفول، أو المتصفح
    // مستني إذن. قبل كده كان الوعد يفضل معلّق للأبد، و`init` مستنية `secBoot` — يعني
    // الصفحة تفضل فاضية. بعد 4 ثواني بنقول إنه مش متاح ونكمل بنص عادي معلوم.
    const finish = function (fn, v) { if (settled) return; settled = true; if (timer) clearTimeout(timer); fn(v); };
    timer = setTimeout(function () { finish(rej, new Error('idb-timeout')); }, 4000);
    try { rq = indexedDB.open(SEC_IDB, 1); } catch (e) { return finish(rej, e); }
    rq.onupgradeneeded = function () { try { rq.result.createObjectStore(SEC_IDB_STORE); } catch (e) {} };
    rq.onblocked = function () { finish(rej, new Error('idb-blocked')); };
    rq.onsuccess = function () { finish(res, rq.result); };
    rq.onerror = function () { finish(rej, rq.error || new Error('idb')); };
  });
}
function secIdbOp(mode, fn) {
  return secIdbOpen().then(function (d) {
    return new Promise(function (res, rej) {
      let rq, settled = false, timer = null;
      const finish = function (fn2, v) { if (settled) return; settled = true; if (timer) clearTimeout(timer); fn2(v); };
      // نفس الحكاية: طلب مخزن ممكن مايردش (معاملة اتقفلت، قرص مقفول) — مانعلّقش التطبيق
      timer = setTimeout(function () { finish(rej, new Error('idb-op-timeout')); }, 4000);
      try { rq = fn(d.transaction(SEC_IDB_STORE, mode).objectStore(SEC_IDB_STORE)); }
      catch (e) { return finish(rej, e); }
      rq.onsuccess = function () { finish(res, rq.result); };
      rq.onerror = function () { finish(rej, rq.error || new Error('idb-op')); };
    });
  });
}
// بيتأكد إن اللي اتخزن في المخزن هو نفس المفتاح اللي في الإيد: بيشفّر بالمفتاح اللي
// في الإيد ويفك بالمفتاح اللي رجع من المخزن. لو النص رجع زي ما هو، المفتاح عاش فعلًا.
async function secKeyRoundTrip(encKey, decKey) {
  if (!decKey || typeof decKey !== 'object') return false;
  try {
    const iv = crypto.getRandomValues(new Uint8Array(12));
    const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: iv }, encKey, new TextEncoder().encode('probe'));
    const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: iv }, decKey, ct);
    return new TextDecoder().decode(pt) === 'probe';
  } catch (e) { return false; }
}
// المفتاح: بيتولّد مرة واحدة لكل جهاز، ومابيتقراش كبايتات لا إحنا ولا أي حد.
// **مابيرجعش مفتاح غير لو اتخزن فعلًا واتقرا تاني بنجاح.**
async function secInitKey() {
  secCryptoKey = null;
  secMode = 'plain';
  secModeWhy = '';
  if (!(window.crypto && crypto.subtle && crypto.subtle.generateKey && crypto.subtle.decrypt)) {
    secModeWhy = 'no-webcrypto';
    return;
  }
  let stored = null;
  try { stored = await secIdbOp('readonly', function (s) { return s.get(SEC_IDB_KEY); }); }
  catch (e) { stored = null; secModeWhy = (e && e.message) || 'idb-read'; }
  if (stored && stored.type === 'secret' && stored.algorithm && stored.algorithm.name === 'AES-GCM') {
    secCryptoKey = stored; secMode = 'enc'; secModeWhy = '';
    return;
  }
  // مفيش مفتاح متخزّن: بنولّد واحد، بنخزنه، **وبنقراه تاني ونتأكد إنه هو** قبل ما نستخدمه
  let fresh = null;
  try { fresh = await crypto.subtle.generateKey({ name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']); }
  catch (e) { secModeWhy = 'keygen'; return; }
  let back = null;
  try {
    await secIdbOp('readwrite', function (s) { return s.put(fresh, SEC_IDB_KEY); });
    back = await secIdbOp('readonly', function (s) { return s.get(SEC_IDB_KEY); });
  } catch (e) { back = null; secModeWhy = (e && e.message) || 'idb-put'; }
  if (!(await secKeyRoundTrip(fresh, back))) {
    secCryptoKey = null;
    secMode = 'plain';
    secModeWhy = secModeWhy || 'key-not-stored';
    return;
  }
  secCryptoKey = back; secMode = 'enc'; secModeWhy = '';
}
async function secGetKey() {
  if (secCryptoKey && secMode === 'enc') return secCryptoKey;
  throw new Error('no-persisted-key');
}
async function secSeal(text) {
  const k = await secGetKey();
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv: iv }, k, new TextEncoder().encode(String(text)));
  return 'v1.' + secB64(iv) + '.' + secB64(ct);
}
async function secUnseal(blob) {
  const k = await secGetKey();
  const parts = String(blob || '').split('.');
  if (parts.length !== 3 || parts[0] !== 'v1') throw new Error('bad-blob');
  const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: secUnb64(parts[1]) }, k, secUnb64(parts[2]));
  return new TextDecoder().decode(pt);
}
// كتابة نص عادي معلومة: بتستخدم بس لما التشفير مش مضمون على الجهاز
function secWritePlain(name, text) {
  try {
    // **المشفّر القديم مايفضلش شاهد**: لو سايبناه، القراءة هتاخده هو الأول (لأنه بيفشل يفك)
    // والجديد يضيع. بنحفظه على جنب مرة واحدة وبعدين بنشيله.
    const old = localStorage.getItem(name + SEC_ENC_SUFFIX);
    if (old) {
      try { if (!localStorage.getItem(name + SEC_ENC_SUFFIX + '.unreadable')) localStorage.setItem(name + SEC_ENC_SUFFIX + '.unreadable', old); } catch (e) {}
      localStorage.removeItem(name + SEC_ENC_SUFFIX);
    }
    localStorage.setItem(name, text);
    secWhy = 'نص عادي';
  } catch (e) { secWhy = 'مساحة الجهاز'; secNotice(); }
}
// الكتابة بالترتيب لكل مفتاح: آخر كتابة هي اللي بتستقر، ومفيش كتابة ساذجة
function secWrite(name, text) {
  const prev = secChain[name] || Promise.resolve();
  secChain[name] = prev.then(function () {
    // **ممنوع تشفير من غير مفتاح متخزّن ومتحقق منه**: لو المفتاح في الذاكرة بس، أول إعادة
    // تحميل بيفقدها والقاعدة تفتح فاضية. بنكتب نص عادي معلوم (والشريط فوق بيقولها للمستخدم).
    if (secMode !== 'enc' || !secCryptoKey) { secWritePlain(name, text); return; }
    return secSeal(text).then(function (sealed) {
      try { localStorage.setItem(name + SEC_ENC_SUFFIX, sealed); } catch (e) { secWhy = 'مساحة الجهاز'; secNotice(); return; }
      try { localStorage.removeItem(name); } catch (e) {}
      secWhy = 'ok';
    });
  }).catch(function () { secWhy = 'فشل التشفير'; secNotice(); });
  return secChain[name];
}
function secRemove(name) {
  try { localStorage.removeItem(name + SEC_ENC_SUFFIX); } catch (e) {}
  try { localStorage.removeItem(name); } catch (e) {}
}
// القراءة: المشفّر الأول، وإلا النص القديم (وبيتشال بعد أول تشفير)
async function secRead(name) {
  let blob = null, old = null;
  try { blob = localStorage.getItem(name + SEC_ENC_SUFFIX); } catch (e) { blob = null; }
  if (blob) {
    if (secMode === 'enc' && secCryptoKey) {
      try { return { text: await secUnseal(blob), legacy: false }; }
      catch (e) { /* المفتاح مش بيفكها: بنكمل على النص العادي تحت */ }
    }
    // **مفيش مفتاح** أو المشفّر مش بيفك: بنحفظه على جنب وبنقرا النص العادي لو موجود،
    // بدل ما نرجّع فاضي ونكتب فوق اللي على الجهاز.
    try {
      if (!localStorage.getItem(name + SEC_ENC_SUFFIX + '.unreadable')) localStorage.setItem(name + SEC_ENC_SUFFIX + '.unreadable', blob);
      localStorage.removeItem(name + SEC_ENC_SUFFIX);
    } catch (e) {}
  }
  try { old = localStorage.getItem(name); } catch (e) { old = null; }
  return { text: old, legacy: !!old, broken: !!blob && !old };
}

/* --- تنقية سجل الأخطاء: مفيش أسماء مرضى ولا مبالغ ولا أرقام تليفونات --- */
let errNamesCache = { at: 0, re: null };
function errNamesRe() {
  const now = Date.now();
  if (errNamesCache.re && (now - errNamesCache.at) < 30000) return errNamesCache.re;
  const names = [];
  try { (db.patients || []).forEach(function (p) { if (p && p.name) names.push(String(p.name)); if (p && p.phone) names.push(String(p.phone)); }); } catch (e) {}
  try { (db.users || []).forEach(function (u) { if (u && u.name) names.push(String(u.name)); }); } catch (e) {}
  const uniq = Array.from(new Set(names.filter(function (n) { return n && String(n).trim().length >= 3; })))
    .sort(function (a, b) { return b.length - a.length; })
    .slice(0, 800)
    .map(function (n) { return String(n).trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&'); });
  errNamesCache = { at: now, re: uniq.length ? new RegExp('(' + uniq.join('|') + ')', 'g') : null };
  return errNamesCache.re;
}
function errRedact(s) {
  let t = String(s == null ? '' : s);
  if (!t) return '';
  t = t.replace(/[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}/g, '[إيميل]');
  t = t.replace(/(?:\+|00)\d[\d\s\-()]{7,}\d/g, '[رقم]');   // صيغة دولية
  t = t.replace(/\b0?1[0-9]{9}\b/g, '[رقم]');               // موبايل مصري
  t = t.replace(/\b\d{10,}\b/g, '[رقم]');                   // أي سلسلة أرقام طويلة
  t = t.replace(/(?:جنيه|ج\.م|EGP|LE|ريال)\s*\d[\d.,]*/gi, '[مبلغ]');
  t = t.replace(/\d[\d.,]*\s*(?:جنيه|ج\.م|EGP|LE|ريال)/gi, '[مبلغ]');
  t = t.replace(/\b\d{1,3}(?:[.,]\d{3})+(?:[.,]\d+)?\b/g, '[مبلغ]');
  const re = errNamesRe();
  if (re) t = t.replace(re, '[اسم]');
  return t;
}
function errEntryClean(e) {
  if (!e || typeof e !== 'object') return null;
  return {
    t: String(e.t || '').slice(0, 40),
    kind: errRedact(String(e.kind || '')).slice(0, 60),
    ar: errRedact(String(e.ar || '')).slice(0, 300),
    msg: errRedact(String(e.msg || '')).slice(0, 200)
  };
}


/* --- مخازن نصية مشفّرة بالمفتاح نفسه ---
   قاعدة العيادة، نسخة السحابة على الجهاز، الجلسة، نسخة «قبل الاستعادة»، سجل الإشعارات،
   ونسخ `precloud` القديمة: كلها بقت مشفّرة بنفس المفتاح، والقراءة والكتابة في باقي
   الملف فاضلة متزامنة على مرآة في الذاكرة. */
const SEC_PRE_RESTORE_KEY = 'clinic_pre_restore';
const SEC_NOTIF_LOG_KEY = 'clinic_notif_log_v1';
const SEC_PRECLOUD = 'clinic_app_db_precloud_';
const secKeys = {};   // name -> { ready, text, mode: 'enc' | 'plain' }

function secReg(name) {
  if (!secKeys[name]) secKeys[name] = { ready: false, text: null, mode: 'enc' };
  return secKeys[name];
}
function secGetText(name) {
  const st = secKeys[name];
  // مش بنقرا قبل ما نحمّل: قيمة فاضية بدل ما نكتب فوق بيانات لسه ماقريناهاش
  if (!st || !st.ready) return null;
  return st.text;
}
// بيرجع false لو المخزن لسه ماحمّلش — الكتابة بتترمي بدل ما تمحي اللي على الجهاز
function secSetText(name, text) {
  let st = secKeys[name];
  if (!st) { st = secReg(name); st.ready = true; }   // مفتاح جديد مالوش قديم نحميه
  if (!st.ready) return false;
  st.text = text;
  // نص عادي لو المخزن نفسه اتفك من التشفير، أو لو التشفير مش مضمون على الجهاز
  if (st.mode === 'plain' || secMode !== 'enc' || !secCryptoKey) { secWritePlain(name, text); return true; }
  secWrite(name, text);
  return true;
}
function secDropText(name) {
  const st = secReg(name);
  st.text = null;
  st.ready = true;
  secRemove(name);
}
// تحميل مفتاح: المشفّر الأول، وإلا النص القديم بيتشفّر ويتفك ويتقارن، وبعد ما يتأكد إنه
// رجع زي ما هو بالحرف بيتشال. أي خطوة تفشل ⇒ بنسيب النص القديم وبنشتغل بيه (مفيش بيانات بتضيع).
async function secLoadKey(name) {
  const st = secReg(name);
  let blob = null, plain = null;
  try { blob = localStorage.getItem(name + SEC_ENC_SUFFIX); } catch (e) { blob = null; }
  if (blob) {
    if (secMode === 'enc' && secCryptoKey) {
      try { st.text = await secUnseal(blob); st.ready = true; st.mode = 'enc'; return st; }
      catch (e) { /* المفتاح مش بيفكها: بنحتفظ بها ونكمل على النص العادي */ }
    }
    // **المفتاح مش موجود أو مش بيفكها** (اتغير أو المخزن مامسحش): بنحتفظ بالنسخة
    // جانبًا بدل ما نكتب فوقها، وبنشتغل على النص العادي لو موجود.
    try {
      if (!localStorage.getItem(name + SEC_ENC_SUFFIX + '.unreadable')) localStorage.setItem(name + SEC_ENC_SUFFIX + '.unreadable', blob);
      localStorage.removeItem(name + SEC_ENC_SUFFIX);
    } catch (e2) {}
  }
  try { plain = localStorage.getItem(name); } catch (e) { plain = null; }
  if (plain == null) { st.text = null; st.ready = true; st.mode = secMode === 'enc' ? 'enc' : 'plain'; return st; }
  try {
    if (secMode !== 'enc' || !secCryptoKey) throw new Error('no-key');
    const sealed = await secSeal(plain);
    const back = await secUnseal(sealed);
    if (back !== plain) throw new Error('mismatch');
    localStorage.setItem(name + SEC_ENC_SUFFIX, sealed);
    localStorage.removeItem(name);
    st.text = plain; st.ready = true; st.mode = 'enc';
  } catch (e) {
    // **الترحيل فشل: بنرجع للنص القديم** — الشغل بيكمل زي الأول بدل ما القاعدة تضيع
    st.text = plain; st.ready = true; st.mode = 'plain';
    secWhy = 'ترحيل';
    if (!secPlainLogged) {
      secPlainLogged = true;
      try { logErr('تخزين', 'ترحيل: ' + ((e && e.message) || '')); } catch (e2) {}
    }
    try { secPlainBanner(); } catch (e3) {}
  }
  return st;
}

/* --- مرايا متزامنة: القراءة والكتابة في باقي الملف زي ما هي --- */
let secOutboxText = null, secOutboxReady = false;
const secOutboxQueue = [];
let secErrText = null, secErrReady = false;
const secErrQueue = [];

// بيتنادى مرة عند فتح الصفحة، قبل أي حاجة محتاجة البيانات دي
async function secBoot() {
  // **المفتاح الأول، وقبل أي قراءة أو كتابة**: لو مش متخزّن ومتحقق منه، بنشتغل نص عادي
  // معلوم (والمستخدم يشوف شريط)، ومابنكتبش مشفّر بمفتاح في الذاكرة بس.
  try { await secInitKey(); secWhy = secMode === 'enc' ? 'ok' : ('نص عادي: ' + secModeWhy); }
  catch (e) { secMode = 'plain'; secModeWhy = (e && e.message) || 'key'; secCryptoKey = null; secWhy = 'نص عادي: ' + secModeWhy; }
  if (secMode !== 'enc') { try { secPlainBanner(); } catch (e) {} }
  // طابور الأوفلاين
  try {
    const o = await secRead(SEC_OUTBOX_KEY);
    let list = [];
    if (o && o.text) { try { const a = JSON.parse(o.text); if (Array.isArray(a)) list = a; } catch (e) { list = []; } }
    // أي كتابة حصلت قبل ما التحميل يخلص بتتدمج: الأحدث بيكسب، والباقي بيتحفظ
    while (secOutboxQueue.length) {
      const q = secOutboxQueue.shift() || [];
      const seen = {};
      q.forEach(function (x) { if (x) seen[String(x.coll) + '|' + String(x.id)] = 1; });
      const rest = list.filter(function (x) { return !(x && seen[String(x.coll) + '|' + String(x.id)]); });
      list = rest.concat(q);
    }
    secOutboxText = JSON.stringify(list.slice(-400));
    secOutboxReady = true;
    if (secCryptoKey) secWrite(SEC_OUTBOX_KEY, secOutboxText);
    try { dropLegacyUserWrites(); } catch (e) {}
  } catch (e) { secOutboxReady = true; if (secOutboxText == null) secOutboxText = '[]'; }
  // سجل الأخطاء
  try {
    const o = await secRead(SEC_ERR_KEY);
    let list = [];
    if (o && o.text) { try { const a = JSON.parse(o.text); if (Array.isArray(a)) list = a; } catch (e) { list = []; } }
    while (secErrQueue.length) { list = list.concat(secErrQueue.shift() || []); }
    list = list.map(errEntryClean).filter(Boolean)
      .sort(function (a, b) { return String(a.t).localeCompare(String(b.t)); })
      .slice(-20);
    secErrText = JSON.stringify(list);
    secErrReady = true;
    if (secCryptoKey) secWrite(SEC_ERR_KEY, secErrText);
    pruneErrLog();
  } catch (e) { secErrReady = true; if (secErrText == null) secErrText = '[]'; }
  // قاعدة العيادة، الجلسة، نسخة ما قبل الاستعادة، سجل الإشعارات، ونسخ precloud القديمة
  for (const n of [DB_KEY, DB_KEY_CLOUD_CACHE, SESSION_KEY, SEC_PRE_RESTORE_KEY, SEC_NOTIF_LOG_KEY]) {
    try { await secLoadKey(n); } catch (e) {}
  }
  try {
    const names = [];
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i);
      if (!k || k.indexOf(SEC_PRECLOUD) !== 0) continue;
      const base = (k.length > SEC_ENC_SUFFIX.length && k.slice(-SEC_ENC_SUFFIX.length) === SEC_ENC_SUFFIX)
        ? k.slice(0, -SEC_ENC_SUFFIX.length) : k;
      if (names.indexOf(base) < 0) names.push(base);
    }
    for (const n of names) { try { await secLoadKey(n); } catch (e) {} }
  } catch (e) {}
  try { refreshOutboxBar(); } catch (e) {}
  // فيه حاجة في الطابور من قبل ما الصفحة تفتح؟ بنحاول نبعتها لو فيه نت
  try { if (readOutbox().length && navigator.onLine) setTimeout(function () { flushOutbox(); }, 800); } catch (e) {}
}
const secReadyPromise = secBoot();
let saveTimer = null;
// سجل أخطاء صغير: آخر 20 حاجة فشلت أو اتقفلت، عشان لو حصلت مشكلة على جهاز حد نقدر نشوفها
const ERR_KEY = 'clinic_err_log';
// السطر اللي بيتقرأ في السجل بالعربي: بيقول حصل إيه ومعناه إيه، والتفاصيل التقنية بتتحفظ تحته بخط صغير.
// أي سطر أقدم من تاريخ النسخة دي بيتشال أول ما النسخة تفتح (الأخطاء القديمة اللي اتصلحت مش ليها لازمة).
const ERR_BUILD_AT = '2026-12-20T21:50:00+02:00';
const ERR_PRUNE_KEY = 'clinic_err_log_prune';
const ERR_PRUNED_KEY = 'clinic_err_log_pruned';
function errArabic(kind, msg) {
  const k = String(kind || '');
  const m = String(msg || '');
  if (/ServiceWorker|service worker|sw\.js/i.test(m)) {
    return { ar: 'التطبيق ماعرفش يحدّث نفسه من النت. البيانات والشغل زي ما هما — جرّب تقفل التطبيق وتفتحه تاني بعد شوية نت.', raw: m };
  }
  if (!m || /^Script error\.?$/i.test(m)) return null; // مفيش تفاصيل — مش بنسجل سطر مالوش معنى
  switch (k) {
    case 'ملف ماحمّلش':
      return { ar: 'ملف من التطبيق ماحمّلش من النت (' + (m.split('/').pop() || 'ملف') + '). لو التطبيق شغال عادي، مفيش حاجة تتعمل.', raw: m };
    case 'تحديث الخلفية':
      return { ar: 'التطبيق ماعرفش يحدّث نفسه من النت — هيحاول لوحده تاني.', raw: m };
    case 'خطأ':
      return { ar: 'حصل خطأ في التطبيق والشغل محفوظ. لو اتكرر، اقفل التطبيق وافتحه.', raw: m };
    case 'وعد فشل':
      return { ar: 'حاجة في التطبيق فشلت في نص الطلب والشغل محفوظ. لو اتكررت، اقفل التطبيق وافتحه.', raw: m };
    case 'السحابة رفضت':
      return { ar: 'السحابة رفضت تعديل واحد — التعديل محفوظ على الجهاز وهيتعاد لوحده.', raw: m };
    case 'رفض السحابة':
      return { ar: 'التعديل ماتزامنش مع السحابة — محفوظ على الجهاز وهيتعاد لوحده أول ما النت يرجع.', raw: m };
    case 'نسخة درايف':
      return { ar: 'النسخة الاحتياطية على درايف ماحصلتش. البيانات على الجهاز سليمة.', raw: m };
    case 'مريض مرفوض':
      return { ar: 'مريض ماتسجلش — مفيش اسم.', raw: m };
    case 'زيارة مرفوضة': {
      let why = 'البيانات ناقصة';
      if (/مفيش مريض/.test(m)) why = 'المريض مش موجود';
      else if (/مفيش خدمة/.test(m)) why = 'مفيش خدمة مختارة';
      else if (/مفيش تاريخ/.test(m)) why = 'التاريخ ناقص';
      return { ar: 'زيارة ماتسجلتش — ' + why + '.', raw: m };
    }
    case 'نشر الملخص':
      return { ar: 'ملخص اليوم ماتنشرش على السحابة (public/digest) — الأجهزة التانية مش هتشوفه.', raw: m };
    case 'إشعارات':
      return { ar: 'الإشعارات على الجهاز ده ماشتغلتش.', raw: m };
    case 'تخزين':
      return { ar: 'التشفير على الجهاز مش شغال (مساحة أو متصفح قديم) — الشغل محفوظ على الجهاز من غير تشفير.', raw: m };
    default:
      return { ar: 'حصلت مشكلة: ' + (k || 'حاجة') + '.', raw: m };
  }
}
function logErr(kind, msg) {
  try {
    const a = errArabic(kind, msg);
    if (!a) return;
    // السجل بيتحفظ مشفّر، وبيتنقّى قبل الحفظ: مفيش أسماء مرضى ولا مبالغ ولا أرقام تليفونات
    const arr = readErrLog();
    arr.push(errEntryClean({ t: new Date().toISOString(), kind: String(kind || ''), ar: String(a.ar), msg: String(a.raw || '') }));
    while (arr.length > 20) arr.shift();
    writeErrLog(arr);
  } catch (e) {}
}
function readErrLog() {
  if (!secErrReady) return [];
  try {
    const a = JSON.parse(secErrText || '[]');
    return Array.isArray(a) ? a.map(errEntryClean).filter(Boolean) : [];
  } catch (e) { return []; }
}
// بعد ما قاعدة العيادة تتحمّل، بنعيد تنقية السجل مرة كمان: الترحيل بيحصل قبل ما أسماء
// المرضى تكون معروفة، فالسطور القديمة كانت هتتشال منها الأرقام والمبالغ بس من غير الأسماء.
function resealErrLog() {
  try {
    errNamesCache = { at: 0, re: null };
    const arr = readErrLog();
    if (arr.length) writeErrLog(arr);
  } catch (e) {}
}
function writeErrLog(list) {
  const capped = (list || []).slice(-20);
  const text = JSON.stringify(capped);
  secErrText = text;
  if (secErrReady) secWrite(SEC_ERR_KEY, text);
  else secErrQueue.push(capped);
}
function errLogPruned() {
  try { return Number(localStorage.getItem(ERR_PRUNED_KEY)) || 0; } catch (e) { return 0; }
}
function pruneErrLog() {
  try {
    if (!secErrReady) return;   // بيتنادى تاني بعد ما السجل يتحمّل (secBoot)
    if (localStorage.getItem(ERR_PRUNE_KEY) === ERR_BUILD_AT) return;
    const arr = readErrLog();
    const cut = Date.parse(ERR_BUILD_AT) || 0;
    const keep = arr.filter(function (e) { return (Date.parse(String((e && e.t) || '')) || 0) >= cut; });
    const gone = arr.length - keep.length;
    writeErrLog(keep);
    localStorage.setItem(ERR_PRUNE_KEY, ERR_BUILD_AT);
    if (gone) localStorage.setItem(ERR_PRUNED_KEY, String(gone));
  } catch (e) {}
}
// ملف من التطبيق ماحمّلش (سكربت/ستايل/صورة): المتصفح مابيقولش اسمه في الحدث العادي،
// فبنمسكه في مرحلة الالتقاط ونكتب اسم الملف — بدل سطر فاضي.
let lastResFail = null;
window.addEventListener('error', function (e) {
  const tgt = e && e.target;
  if (tgt && tgt !== window && tgt.tagName) {
    const url = tgt.src || tgt.href || '';
    if (url) {
      lastResFail = { url: url, t: Date.now() };
      if (tgt.tagName === 'SCRIPT') logErr('ملف ماحمّلش', url);
      return;
    }
  }
  const m = (e && e.message) || '';
  // «Script error.» معناها خطأ جوه ملف من موقع تاني (مكتبة Firebase) والمتصفح بيخفي تفاصيله.
  // بنحاول نلزقه بالملف اللي فشل تحميله قريب، وإلا منسجلش سطر مفيهوش معلومة.
  if (!m || /^Script error\.?$/i.test(m)) {
    if (lastResFail && (Date.now() - lastResFail.t) < 120000) logErr('ملف ماحمّلش', lastResFail.url);
    return;
  }
  const where = (e && e.filename) ? ' — ' + String(e.filename).split('/').pop() + ':' + (e.lineno || 0) : '';
  logErr('خطأ', m + where);
}, true);
// فشل تحديث الخلفية (النت قطع وسحب نسخة جديدة) مش خطأ في البيانات — بنسجله مرة واحدة في اليوم بس،
// والتاريخ محفوظ عشان ميتكررش مع كل فتح للتطبيق.
let swLogDay = (function () { try { return localStorage.getItem('clinic_sw_log_day') || ''; } catch (e) { return ''; } })();
function logSwUpdate(msg) {
  if (swLogDay === todayISO()) return;
  swLogDay = todayISO();
  try { localStorage.setItem('clinic_sw_log_day', swLogDay); } catch (e) {}
  logErr('تحديث الخلفية', msg);
}
window.addEventListener('unhandledrejection', function (e) {
  const r = e && e.reason;
  const msg = (r && (r.message || String(r))) || '';
  if (/ServiceWorker|service worker|sw\.js/i.test(msg)) { logSwUpdate(msg); return; }
  logErr('وعد فشل', (r && (r.code || r.message)) || String(r || ''));
});
pruneErrLog();

/* ---------------- صندوق الصادر: تعديلات لسه ما وصلتش السحابة ---------------- */
// كل تعديل بيتحفظ على الجهاز فورًا، وبيتسجل هنا لحد ما السحابة تأكده. لو النت قطع وقت الحفظ،
// أو التطبيق اتفتح أصلًا من غير نت، التعديل بيفضل في الصندوق وبيتبعت لوحده أول ما الاتصال يرجع.
const OUTBOX_KEY = 'clinic_outbox_v1';
// الطابور فيه أسماء مرضى ومبالغ: بيتحفظ مشفّر (شوف مخزن الأسرار فوق)، والقراءة
// والكتابة هنا فاضلة متزامنة على المرآة اللي في الذاكرة.
function readOutbox() {
  if (!secOutboxReady) return [];
  try { const a = JSON.parse(secOutboxText || '[]'); return Array.isArray(a) ? a : []; } catch (e) { return []; }
}
function writeOutbox(list) {
  const capped = (list || []).slice(-400);
  const text = JSON.stringify(capped);
  secOutboxText = text;
  if (secOutboxReady) secWrite(SEC_OUTBOX_KEY, text);
  else secOutboxQueue.push(capped);
  refreshOutboxBar();
}
function clearOutboxStore() {
  secOutboxText = '[]';
  secOutboxQueue.length = 0;
  secRemove(SEC_OUTBOX_KEY);
}
function outboxPut(op, coll, id, data) {
  if (!coll || !id) return 0;
  const list = readOutbox();
  const same = list.find(x => x && x.coll === coll && x.id === id);
  // تعديلين على نفس السجل قبل ما يتبعتوا: بنضم الحقول في بعض. زمان كان التاني بيمسح
  // الأول، ولو الاتنين patch كان واحد منهم بيضيع.
  if (same && same.op === 'patch' && op === 'patch') {
    Object.assign(same.data, data || {});
    same.ts = Date.now() + Math.random();
    writeOutbox(list);
    return same.ts;
  }
  const next = list.filter(x => !(x && x.coll === coll && x.id === id));
  const tk = Date.now() + Math.random();
  next.push({ op: op, coll: coll, id: id, data: data || null, ts: tk });
  writeOutbox(next);
  return tk;
}
function outboxDrop(coll, id, tk) {
  const list = readOutbox();
  const next = list.filter(x => !(x && x.coll === coll && x.id === id && (tk === undefined || x.ts === tk)));
  if (next.length !== list.length) writeOutbox(next);
}
function outboxHas(coll, id) { return readOutbox().some(x => x && x.coll === coll && x.id === id); }
function outboxIsRemove(coll, id) { return readOutbox().some(x => x && x.coll === coll && x.id === id && x.op === 'remove'); }
function outboxCount() { return readOutbox().length; }
let outboxBusy = false;
let outboxLast = { sent: 0, failed: 0, reason: '', lastErr: '' };
// سبب قصير يبان في الشريط بدل ما نقول «مفيش نت» وهو عنده نت
function outboxReasonShort(info) {
  const e = String((info && info.lastErr) || '');
  if (!e) return '';
  if (/permission|insufficient|denied|rules/i.test(e)) return 'السحابة رفضت (صلاحيات)';
  if (/unavailable|network|offline|timeout|failed to get|failed to fetch|connection/i.test(e)) return 'مفيش نت';
  if (/unauthenticated|auth/i.test(e)) return 'الجلسة انتهت — سجّل دخول تاني';
  if (/INTERNAL ASSERTION|Unexpected state|assertion failed/i.test(e)) return 'السحابة اتعطلت لحظة الحفظ — بنعيد المحاولة لوحدنا';
  return e.length > 60 ? e.slice(0, 60) + '…' : e;
}
function outboxUpdate(coll, id, tk, patchObj) {
  const list = readOutbox();
  let hit = false;
  list.forEach(x => {
    if (x && x.coll === coll && x.id === id && (tk === undefined || x.ts === tk)) { Object.assign(x, patchObj); hit = true; }
  });
  if (hit) writeOutbox(list);
  return hit;
}
// بتحاول تبعّت كل اللي في الصندوق. بترجّع {sent, failed, reason, lastErr}
// reason: offline (مفيش نت فعلاً) / refused (فيه نت بس السحابة رفضت أو فشلت)
async function flushOutbox() {
  const res = { sent: 0, failed: 0, reason: '', lastErr: '' };
  if (!window.Cloud) { res.reason = 'offline'; outboxLast = res; refreshOutboxBar(); return res; }
  if (outboxBusy) return outboxLast;
  // لو التطبيق فاكر إنه أوفلاين، بنتأكد الأول: يمكن النت شغال والاشتراك ما ردّش
  if (!Cloud.online) {
    let ok = false;
    if (Cloud.probe) { try { ok = await Cloud.probe(); } catch (e) { ok = false; } }
    if (!ok) {
      res.reason = 'offline';
      res.lastErr = (window.Cloud && Cloud.error) || '';
      outboxLast = res; refreshOutboxBar(); return res;
    }
  }
  const list = readOutbox();
  if (!list.length) { outboxLast = res; refreshOutboxBar(); return res; }
  outboxBusy = true;
  try {
    for (const item of list) {
      let ok = false, err = '';
      try {
        const p = item.op === 'remove'
          ? (Cloud.removeAsync ? Cloud.removeAsync(item.coll, item.id) : Cloud.remove(item.coll, item.id))
          // **الـpatch بيفضل patch وهو في الصندوق كمان.** ده الفرق بين «عدّلت الميعاد»
          // و«كتبت السجل كله بالنسخة اللي على الجهاز ده»: التانية بترجّع تاريخ قديم
          // على سجل عمرها ما لمسته.
          : item.op === 'patch'
            ? Cloud.patch(item.coll, item.id, item.data || {})
            : Cloud.write(item.coll, item.id, item.data || {});
        // لو الوعد ما ردّش في ١٢ ثانية (نت بيفصل ونرجع)، مش بنعلّق الصندوق كله — بنتأكد بالقراءة
        const r = await Promise.race([
          Promise.resolve(p).then(function (v) { return { v: v }; }).catch(function (e) { return { e: e }; }),
          new Promise(function (res) { setTimeout(function () { res({ timeout: true }); }, 8000); })
        ]);
        if (r && r.v === true) ok = true;
        else if (r && r.e) err = (r.e && (r.e.message || r.e.code)) || String(r.e);
      } catch (e) { ok = false; err = (e && (e.message || e.code)) || String(e); }
      if (ok === true) { outboxDrop(item.coll, item.id, item.ts); res.sent++; continue; }
      // مش متأكدين إنها فشلت: بنسأل السحابة نفسها هل السجل وصل
      // لكن مجموعة الحساب ده مش بينزّلها أصلاً (زي المدفوعات للمساعد) مفيش طريقة نتأكد منها بالقراءة،
      // فبنعيد المحاولة بهدوء بدل ما نعلّق السجل بخطأ «السحابة رفضت (صلاحيات)» وهو مش رفض.
      const readable = !(Cloud.readable && !Cloud.readable(item.coll));
      // وجود المستند مش دليل إن التعديل وصل — القراءة بتنفع للحذف والإنشاء بس.
      // لو اعتبرنا الـpatch «وصل» لأن المستند موجود، الصندوق بيتفضّى والتعديل يضيع في السكوت.
      const verifiable = readable && item.op !== 'patch';
      let verified = false;
      if (verifiable && Cloud.readDoc) {
        try {
          const chk = await Cloud.readDoc(item.coll, item.id);
          if (chk && chk.ok) {
            if (item.op === 'remove') { if (!chk.doc) verified = true; }
            else if (chk.doc) verified = true;
          }
        } catch (e) { /* سيبها تتحاول تاني */ }
      }
      if (verified) { outboxDrop(item.coll, item.id, item.ts); res.sent++; continue; }
      if (!verifiable) {
        res.pending = (res.pending || 0) + 1;
        outboxUpdate(item.coll, item.id, item.ts, { tries: (Number(item.tries) || 0) + 1, lastErr: '', lastTry: Date.now() });
        continue;
      }
      if (!err) err = (window.Cloud && Cloud.error) || 'مفيش تأكيد من السحابة إنها وصلت';
      res.failed++;
      res.lastErr = err || res.lastErr;
      outboxUpdate(item.coll, item.id, item.ts, { tries: (Number(item.tries) || 0) + 1, lastErr: err, lastTry: Date.now() });
      // سجل الأخطاء: أول محاولة، أو لما الرسالة تتغير
      if (!Number(item.tries) || item.lastErr !== err) logErr('السحابة رفضت', item.coll + ' / ' + item.id + ' — ' + err);
    }
  } finally { outboxBusy = false; }
  res.reason = res.failed ? 'refused' : (res.sent ? 'sent' : '');
  outboxLast = res;
  if (res.sent) { try { render(); } catch (e) {} }
  refreshOutboxBar();
  return res;
}
function outboxToast(res) {
  if (!res) return;
  if (res.sent && !res.failed) return toast('اتبعت ' + res.sent + ' تعديل للسحابة');
  if (res.reason === 'offline') return toast('لسه مفيش نت — هيتبعت لوحده أول ما يرجع');
  if (res.failed) return toast('فيه نت بس السحابة رفضت: ' + outboxReasonShort(res) + ' — التفاصيل في الشريط');
}
// بعد أي كتابة: بنتأكد الأول من السحابة نفسها إن السجل وصل (بيشيل «الوهم» بسرعة)، وبعدها بنبعت اللي ناقص
function queueFlushSoon() {
  setTimeout(function () { verifyOutbox().then(function () { flushOutbox(); }).catch(function () {}); }, 1500);
}
let verifyTimer = null;
function scheduleVerify(ms) {
  clearTimeout(verifyTimer);
  verifyTimer = setTimeout(function () { verifyOutbox(); }, ms || 2500);
}
async function verifyOutbox() {
  if (!window.Cloud || !Cloud.readDoc) return 0;
  const list = readOutbox();
  let n = 0;
  for (const item of list) {
    // مجموعة مش بتتنزّل على الجهاز ده (زي المدفوعات للمساعد): مفيش قراءة نتأكد بيها، فمش بنحاول
    // الـpatch مايتأكدش بالقراءة: وجود المستند مش دليل إن التعديل وصل.
    if (item.op === 'patch') continue;
    if (Cloud.readable && !Cloud.readable(item.coll)) continue;
    try {
      const chk = await Cloud.readDoc(item.coll, item.id);
      if (!chk || !chk.ok) continue;
      const landed = item.op === 'remove' ? !chk.doc : !!chk.doc;
      if (landed) { outboxDrop(item.coll, item.id, item.ts); n++; }
    } catch (e) { /* نسيبها للمحاولة الجاية */ }
  }
  return n;
}
// شريط صغير بيقوله إن فيه تعديلات لسه ما وصلتش السحابة، وبيقول السبب الحقيقي
function refreshOutboxBar() {
  try {
    const n = outboxCount();
    let bar = document.getElementById('outboxBar');
    if (!n) { if (bar) bar.remove(); return; }
    if (!document.body) return;
    if (!bar) {
      bar = document.createElement('div');
      bar.id = 'outboxBar';
      bar.innerHTML = '<span></span><span class="outbox-btns"><button type="button" id="outboxRetry">جرّب دلوقتي</button><button type="button" id="outboxDetails">تفاصيل</button></span>';
      document.body.appendChild(bar);
      const b = document.getElementById('outboxRetry');
      if (b) b.onclick = function () {
        const err = String((outboxLast && outboxLast.lastErr) || '');
        if (/INTERNAL ASSERTION|Unexpected state|assertion failed/i.test(err)) { try { location.reload(); } catch (e) {} return; }
        flushOutbox().then(outboxToast);
      };
      const d = document.getElementById('outboxDetails');
      if (d) d.onclick = function () { outboxModal(); };
    }
    // الزرار اليدوي بيظهر بس لو المحاولات التلقائية خلصت — غير كده الشغل كله لوحده
    try {
      const list = readOutbox();
      const worst = list.reduce(function (m, x) { return Math.max(m, Number(x.tries) || 0); }, 0);
      const rb = document.getElementById('outboxRetry');
      if (rb) rb.style.display = worst >= 5 ? '' : 'none';
    } catch (e) {}
    const sp = bar.querySelector('span');
    const why = outboxLast && outboxLast.reason === 'offline' ? 'مفيش نت — هيتبعت لوحده' : outboxReasonShort(outboxLast);
    const base = n === 1 ? 'تعديل واحد لسه ما وصلش للسحابة' : n + ' تعديلات لسه ما وصلتش للسحابة';
    if (sp) sp.textContent = why ? base + ' — ' + why : base + ' — بنحاول نبعته';
  } catch (e) {}
}
// بيعيد المحاولة لوحده: الشريط ميفضلش واقف على شاشة الدكتور
try {
  window.addEventListener('online', function () { if (outboxCount()) flushOutbox(); });
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible' && outboxCount()) flushOutbox();
  });
} catch (e) {}

setInterval(function () {
  try {
    if (!db || !currentUser()) return;
    if (!outboxCount()) return;
    if (document.visibilityState !== 'visible') return;
    if (outboxBusy) return;
    if (!navigator.onLine) return;
    flushOutbox();
  } catch (e) {}
}, 25000);

// تفاصيل: إيه اللي مستني، وليه، ومحاولة تانية
function outboxModal() {
  const list = readOutbox();
  const collLabel = { supplies: 'مستلزمات', stores: 'استورات', storePays: 'دفعات استورات', expenses: 'مصروفات', patients: 'مرضى', visits: 'زيارات', payments: 'مدفوعات', bookings: 'حجوزات', followups: 'متابعات', discounts: 'خصومات', prescriptions: 'روشتات', drugs: 'أدوية', services: 'خدمات', users: 'مستخدمين' };
  const nameOf = function (x) {
    const rec = (db[x.coll] || []).find(r => r && r.id === x.id);
    if (!rec) return x.id;
    return rec.name || rec.patientName || rec.serviceName || rec.note || rec.id;
  };
  openModal('تعديلات لسه ما وصلتش السحابة (' + list.length + ')', `
    <p class="hint" style="margin-top:0">محفوظة على الموبايل ومش ضايعة. لو الاتصال شغال ولسه مش راضية تروح، السبب مكتوب تحت كل واحدة.</p>
    ${list.length ? `<div class="sup-list">${list.map(x => `<div class="sup-row">
      <div class="sup-id"><b>${esc(nameOf(x))}</b>
        <small>${esc(collLabel[x.coll] || x.coll)} · ${x.op === 'remove' ? 'حذف' : 'حفظ'}${Number(x.tries) ? ' · حاولنا ' + Number(x.tries) + ' مرة' : ''}</small>
        ${x.lastErr ? `<small style="color:var(--danger)">${esc(String(x.lastErr).slice(0, 160))}</small>` : ''}
      </div>
    </div>`).join('')}</div>` : `<p class="muted small">مفيش حاجة مستنية.</p>`}
    <div class="modal-foot">
      <button class="btn" type="button" data-act="outboxRetryNow">جرّب الإرسال دلوقتي</button>
      <button class="btn ghost" type="button" data-act="nav" data-route="settings">سجل الأخطاء</button>
      <button class="btn ghost" type="button" data-act="closeModal">قفل</button>
    </div>`);
}
window.ClinicOutbox = { has: outboxHas, isRemove: outboxIsRemove, count: outboxCount, flush: flushOutbox, refresh: refreshOutboxBar };

function saveDB(immediate) {
  db.updatedAt = new Date().toISOString();
  const write = () => {
    try {
      const text = JSON.stringify(db);
      // مش بنكتب قبل ما المخزن يتحمّل — الحفظ اللي قبل التحميل بيترمي بدل ما يمسح القاعدة
      if (!secSetText(dbKey(), text)) logErr('تخزين', 'حفظ قبل تحميل المخزن');
    } catch (e) { toast('مش قادر أحفظ على الجهاز — المساحة مليانة؟'); console.error(e); }
  };
  clearTimeout(saveTimer);
  if (immediate) write(); else saveTimer = setTimeout(write, 120);
  if (window.DriveSync && typeof window.DriveSync.onLocalChange === 'function') window.DriveSync.onLocalChange();
}


/* -------- كتابة موحّدة: بتحدّث المحلي + السحابة لو مفعّلة -------- */
/* ---------------- bookingBrief: نسخة الحجز من غير فلوس ----------------
   مستند لكل حجز في مجموعة bookingBrief، بيتكتب مع كل كتابة حجز (إنشاء/تعديل/حالة/مسح).
   مفيش فيه price ولا discount ولا serviceGross ولا أسعار البنود — عشان يفضل مقروء لأي حساب. */
function briefOfBooking(b) {
  b = b || {};
  const it = (Array.isArray(b.items) && b.items[0]) ? b.items[0] : null;
  const now = new Date().toISOString();
  return {
    patientId: b.patientId || '',
    patientName: b.patientName || (b.patientId ? patientName(b.patientId) : '') || '',
    date: b.date || '',
    time: b.time || '',
    at: b.at || b.createdAt || '',
    status: b.status || '',
    phone: b.phone || '',
    serviceId: b.serviceId || (it && it.serviceId) || '',
    serviceName: b.serviceName || (it && it.name) || '',
    fromFollowup: !!b.fromFollowup,
    followUp: b.followUp || '',
    notes: b.notes || '',
    createdAt: b.createdAt || now,
    updatedAt: now
  };
}
// الخدمات: من غير سعر
function briefOfService(x) {
  x = x || {};
  return { id: x.id || '', name: x.name || '', active: x.active !== false, order: Number(x.order) || 0 };
}
// الأدوية: كل الحقول ما عدا السعر
function briefOfDrug(x) {
  x = x || {};
  const o = {};
  Object.keys(x).forEach(function (k) { if (k !== 'price') o[k] = x[k]; });
  if (!('active' in o)) o.active = x.active !== false;
  return o;
}
// كل مجموعة ونسختها: coll الأصلي → { brief: اسم المجموعة، of: باني المستند }
const BRIEFS = {
  bookings: { brief: 'bookingBrief', of: briefOfBooking },
  services: { brief: 'serviceBrief', of: briefOfService },
  drugs: { brief: 'drugBrief', of: briefOfDrug }
};
function briefPut(coll, obj) {
  const spec = BRIEFS[coll];
  if (!spec || !obj || !obj.id) return;
  if (!(window.Cloud && Cloud.online)) return;
  try { Promise.resolve(Cloud.write(spec.brief, obj.id, spec.of(obj))).catch(function () {}); } catch (e) {}
}
function briefDel(coll, id) {
  const spec = BRIEFS[coll];
  if (!spec || !id) return;
  if (!(window.Cloud && Cloud.online)) return;
  try { Promise.resolve(Cloud.remove(spec.brief, id)).catch(function () {}); } catch (e) {}
}
// كتابة نسخة لكل حجز قديم مرة واحدة (بيد المدير). بترجّع عدد اللي اتكتب واللي فشل.
let briefBackfillRunning = false;
async function backfillBriefs() {
  if (briefBackfillRunning) return { ok: false, reason: 'running' };
  if (!(window.Cloud && Cloud.online)) return { ok: false, reason: 'offline' };
  briefBackfillRunning = true;
  const counts = {};   // coll → { total, written, failed }
  let allFailed = 0, allWritten = 0, allTotal = 0;
  try {
    for (const coll of Object.keys(BRIEFS)) {
      const spec = BRIEFS[coll];
      const list = (db[coll] || []).slice();
      let written = 0, failed = 0;
      for (const rec of list) {
        try {
          const r = await Cloud.write(spec.brief, rec.id, spec.of(rec));
          if (r === false) failed++; else written++;
        } catch (e) { failed++; }
      }
      counts[coll] = { brief: spec.brief, total: list.length, written: written, failed: failed };
      allTotal += list.length; allWritten += written; allFailed += failed;
    }
    // مايتعلّمش «خلص» إلا لو التلاتة اتكتبوا كلهم — أي فشل معناه نحاول تاني في الفتحة الجاية
    if (allFailed === 0 && allWritten === allTotal) {
      db.settings.briefBackfillAt = new Date().toISOString();
      db.settings.briefBackfillCount = allWritten;
      db.settings.briefBackfillCounts = counts;
      saveDB(true);
    }
  } finally { briefBackfillRunning = false; }
  logErr('backfill', Object.keys(counts).map(function (k) { return counts[k].brief + ': ' + counts[k].written + '/' + counts[k].total + ' (فشل ' + counts[k].failed + ')'; }).join(' · '));
  return { ok: true, counts: counts, total: allTotal, written: allWritten, failed: allFailed };
}
try { window.__briefBackfill = backfillBriefs; } catch (e) {}
function addRec(coll, obj) {
  obj.id = obj.id || uid(coll.slice(0, 3));
  db[coll].push(obj); saveDB();
  if (BRIEFS[coll]) briefPut(coll, obj);
  if (window.Cloud && Cloud.online) {
    const tk = outboxPut('write', coll, obj.id, obj);
    scheduleVerify();
    Promise.resolve(Cloud.write(coll, obj.id, obj)).then(ok => {
      if (ok === false) { logErr('رفض السحابة', coll + ' / ' + obj.id); toast('اتحفظ على الجهاز — لسه ما وصلش للسحابة، هيتبعت لوحده'); queueFlushSoon(); }
      else { outboxDrop(coll, obj.id, tk); instantPing(coll, obj.id); }
    }).catch(function () { logErr('رفض السحابة', coll + ' / ' + obj.id); });
  } else if (cloudEnabled()) {
    outboxPut('write', coll, obj.id, obj);
    toast('اتحفظ على الجهاز — هيتبعت للسحابة أول ما النت يرجع');
  }
  return obj;
}
function patchRec(coll, id, patchObj) {
  const it = db[coll].find(x => x.id === id);
  if (!it) {
    // السجل مش موجود في الذاكرة (اتمسح أو لسه ما وصلش) — بنقول للمستخدم بدل ما نعمل حاجة كأنها نجحت
    toast('مش لاقي السجل ده — حدّث الصفحة وجرّب تاني');
    return null;
  }
  Object.assign(it, patchObj);
  saveDB();
  if (BRIEFS[coll]) briefPut(coll, it);
  if (window.Cloud && Cloud.online) {
    // **اللي بيتسجل في الصندوق هو التعديل، مش السجل كله.** الكتابة الكاملة كانت بتخلي
    // الجهاز اللي نسخته قديمة يرجع حقول عمره ما لمسها (تاريخ متابعة، عدّاد ترحيل،
    // وقت النقل) — ده اللي رجّع متابعات لـ٢٨/١٢ بعد ما اتصلّحت ٢٩/١٢.
    const tk = outboxPut('patch', coll, id, Object.assign({}, patchObj));
    scheduleVerify();
    Promise.resolve(Cloud.patch(coll, id, patchObj)).then(ok => {
      if (ok === false) { logErr('رفض السحابة', coll + ' / ' + id); toast('اتحفظ على الجهاز — لسه ما وصلش للسحابة، هيتبعت لوحده'); queueFlushSoon(); }
      else { outboxDrop(coll, id, tk); instantPing(coll, id); }
    }).catch(function () { logErr('رفض السحابة', coll + ' / ' + id); });
  } else if (cloudEnabled()) {
    outboxPut('patch', coll, id, Object.assign({}, patchObj));
    toast('اتحفظ على الجهاز — هيتبعت للسحابة أول ما النت يرجع');
  }
  return it;
}
function delRec(coll, id) {
  db[coll] = db[coll].filter(x => x.id !== id);
  saveDB();
  if (BRIEFS[coll]) briefDel(coll, id);
  if (window.Cloud && Cloud.online) {
    const tk = outboxPut('remove', coll, id, null);
    scheduleVerify();
    Promise.resolve(Cloud.remove(coll, id)).then(function (ok) {
      if (ok === false) logErr('رفض السحابة', 'حذف ' + coll + ' / ' + id);
      else outboxDrop(coll, id, tk);
    }).catch(function () { logErr('رفض السحابة', 'حذف ' + coll + ' / ' + id); });
  } else if (cloudEnabled()) {
    outboxPut('remove', coll, id, null);
  }
}
function patchClinic(patchObj) {
  Object.assign(db.clinic, patchObj); saveDB();
  if (window.Cloud && Cloud.online) Cloud.writeClinic(patchObj);
}

/* ---------------------------- auth ---------------------------- */
function sessionGet() {
  try { const raw = secGetText(SESSION_KEY); return raw ? JSON.parse(raw) : null; } catch (e) { return null; }
}
function sessionSet(userId) {
  secSetText(SESSION_KEY, JSON.stringify({ userId, at: Date.now() }));
}
function sessionClear() { secDropText(SESSION_KEY); }

// سجل الأحداث من الصفحة — نفس مستند التطبيق بالحرف (kind/at/byUid/by/session/seq/
// screen/targetId/targetName/note)، عشان يقرا في نفس السجل على جهاز المدير وفي تنبيهات
// تلجرام. الصفحة ماكانتش بتكتب في السجل خالص قبل كده.
function auditWarn(kind, targetId, targetName, note, screen) {
  const u = currentUser();
  if (!u || !db) return;
  try {
    if (!db.audit) db.audit = [];
    addRec('audit', {
      id: uid('aud'), kind: kind, at: Date.now(),
      byUid: u.id, by: u.name || u.email || '',
      session: 'web', seq: Date.now() % 1000000, screen: screen || '',
      targetId: targetId || '', targetName: targetName || '', note: note || ''
    });
  } catch (e) { try { logErr('سجل الأحداث', kind); } catch (e2) {} }
}

function currentUser() {
  if (!me) return null;
  if (me.doc) {
    const fresh = db.users.find(u => u.id === me.userId);
    if (fresh) me.doc = Object.assign({}, me.doc, fresh);
    return me.doc.active === false ? null : me.doc;
  }
  return db.users.find(u => u.id === me.userId && u.active === true) || null;
}
function can(perm) {  const u = currentUser();
  if (!u) return false;
  if (u.role === 'admin') return true;
  return !!(u.perms && u.perms[perm]);
}

function applyTheme() {
  const t = (db && db.settings.theme) || 'light';
  document.documentElement.setAttribute('data-theme', t);
  const meta = document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', t === 'dark' ? '#0b1117' : '#0d9488');
}

function showLock() {
  $('#lock').hidden = false; $('#app').hidden = true;
  const body = $('#lock-body');
  // **الجهاز اللي عليه علامة «وضع محلي» مايتقفلش نهائي** (المراجع ١/١ ٥:٤٥ ص):
  // `cloudEnabled()` بترجع false، والدخول بالباسورد اتقفل، والمخرج الوحيد كان جوه
  // الإعدادات — يعني مستحيل. الزرار ده بيمسح العلامة ويعيد التحميل.
  if (localMode()) {
    body.innerHTML = localModeLockHTML();
    return;
  }
  if (!db || !db.users.length) {
    body.innerHTML = setupWizardHTML();
  } else {
    body.innerHTML = loginHTML();
  }
}

function localModeLockHTML() {
  return `
  <h2 style="font-size:1.05rem;margin-bottom:8px">الجهاز ده متسجل «وضع محلي»</h2>
  <p class="muted small" style="margin-bottom:14px">الدخول بقى بحساب العيادة، والوضع المحلي اتقفل.</p>
  <button class="btn block" type="button" data-act="leaveLocalMode">شغّل السحابة على الجهاز ده</button>`;
}

function setupWizardHTML() {
  return `
  <p class="muted small" style="margin-bottom:14px">أول مرة تفتح التطبيق. اعمل حساب المدير (الدكتور) بكلمة سر خاصة بالتطبيق.</p>
  <form data-form="setup">
    <label class="field"><span>اسم العيادة</span>
      <input name="clinicName" value="${esc(db ? db.clinic.name : 'دكتور محمود سعيد بدر')}" required></label>
    <label class="field"><span>اسمك</span>
      <input name="name" placeholder="د. محمود سعيد بدر" required></label>
    <label class="field"><span>بريد جوجل (الإيميل)</span>
      <input name="email" type="email" inputmode="email" placeholder="name@gmail.com" required></label>
    <div class="field-row">
      <label class="field"><span>كلمة السر</span>
        <input name="pass" type="password" minlength="4" required autocomplete="new-password"></label>
      <label class="field"><span>تأكيد كلمة السر</span>
        <input name="pass2" type="password" minlength="4" required autocomplete="new-password"></label>
    </div>
    <button class="btn block" type="submit">إنشاء الحساب وفتح التطبيق</button>
    <p class="hint" style="margin-top:10px">كلمة السر دي بتفتح التطبيق على الأجهزة. مفيش استرجاع تلقائي — سجّلها في مكان آمن.</p>
  </form>`;
}

function loginHTML() {
  return `
  <form data-form="login">
    <label class="field"><span>البريد الإلكتروني</span>
      <input name="email" type="email" inputmode="email" required autocomplete="username"></label>
    <label class="field"><span>كلمة السر</span>
      <input name="pass" type="password" required autocomplete="current-password"></label>
    <button class="btn block" type="submit">دخول</button>
  </form>
  <p class="hint" style="margin-top:12px">المساعدين بيدخلوا بنفس الطريقة بعد ما الأدمن يضيفهم من الإعدادات.</p>`;
}

/** شروط الباسورد الجديد — نفس الأربعة اللي في التطبيق (طلب الدكتور ١/١ ٥:٠٢ ص). */
/** نسخة من `db` بدون أي سر: هاشات المستخدمين والـsecrets. */
function stripSecrets(copy) {
  try {
    (copy.users || []).forEach(u => { delete u.salt; delete u.hash; });
    if (copy.settings) {
      delete copy.settings.backupSecret;
      delete copy.settings.driveToken;
      delete copy.settings.driveRefresh;
    }
  } catch (e) { /* نسخة مش متوقعة: بنصدّر زي ما هي */ }
  return copy;
}

function pwdProblem(old, fresh, confirm) {
  if (!fresh) return 'اكتب الباسورد الجديد';
  if (String(fresh).length < 8) return 'الباسورد الجديد لازم 8 حروف على الأقل';
  if (!/[A-Za-z\u0600-\u06FF]/.test(fresh) || !/[0-9]/.test(fresh)) return 'لازم حروف وأرقام مع بعض';
  if (old && fresh === old) return 'الجديد لازم يختلف عن القديم';
  if (confirm !== fresh) return 'التأكيد مش زي الباسورد';
  return null;
}

/**
 * شاشة «اعمل باسورد جديد» الإجبارية على الصفحة — مفيش زرار تخطّي ولا سكريم بيتقفل.
 * بتظهر لأي مستخدم لسه ماعملش باسورد جديد على المتصفح ده (العلامة محلية)، والباسورد
 * بيتغيّر على حساب Firebase نفسه.
 */
function showForcedPassword() {
  if ($('#pwdv2')) return;
  const u = currentUser();
  if (!u) return;
  const el = document.createElement('div');
  el.id = 'pwdv2';
  el.className = 'pwdv2';
  el.innerHTML = `
    <div class="pwdv2-card glass" role="dialog" aria-modal="true">
      <h2>اعمل باسورد جديد</h2>
      <p class="hint">لازم تغيّر باسوردك قبل ما تدخل. مفيش تخطّي.</p>
      <form data-form="pwdv2">
        <label class="field"><span>الباسورد القديم</span><input name="old" type="password" required autocomplete="current-password"></label>
        <label class="field"><span>الباسورد الجديد</span><input name="new1" type="password" required autocomplete="new-password"></label>
        <label class="field"><span>تأكيد الباسورد</span><input name="new2" type="password" required autocomplete="new-password"></label>
        <p class="hint">8 حروف على الأقل · حروف وأرقام · مختلف عن القديم</p>
        <p class="hint pwdv2-err" hidden></p>
        <button class="btn block" type="submit">احفظ الباسورد</button>
        <button class="btn ghost block" type="button" data-act="pwdReset" style="margin-top:8px">ابعتلي لينك تغيير الباسورد</button>
        <button class="btn ghost block" type="button" data-act="pwdLater" style="margin-top:8px">كمّل من غير ما تغيّر دلوقتي</button>
      </form>
    </div>`;
  document.body.appendChild(el);
  const first = el.querySelector('input');
  if (first) first.focus();
}

/** يشيل من طابور الإرسال أي كتابة على `users` (فيها `salt`/`hash` من النسخة القديمة). */
function dropLegacyUserWrites() {
  try {
    const q = readOutbox();
    if (!q.length) return;
    const kept = q.filter(it => (it.coll || it.collection) !== 'users');
    if (kept.length === q.length) return;
    writeOutbox(kept);
  } catch (e) { /* طابور تالف: مفيش حاجة تتشال */ }
}

/** علامة «التغيير لسه مطلوب» على الجهاز — الشريط اللي فوق بيقراها. */
function pwdPendingKey(uid) { return 'pwdv2_pending_' + uid; }
function markPwdPending() {
  const u = currentUser();
  if (u) { try { localStorage.setItem(pwdPendingKey(u.id), '1'); } catch (e) {} }
  showPwdPendingBar();
}
function clearPwdPending() {
  const u = currentUser();
  if (u) { try { localStorage.removeItem(pwdPendingKey(u.id)); } catch (e) {} }
  const bar = $('#pwdpending');
  if (bar) bar.remove();
}
function showPwdPendingBar() {
  const u = currentUser();
  if (!u) return;
  let pending = false;
  try { pending = localStorage.getItem(pwdPendingKey(u.id)) === '1'; } catch (e) { pending = false; }
  const old = $('#pwdpending');
  if (!pending) { if (old) old.remove(); return; }
  if (old) return;
  const bar = document.createElement('div');
  bar.id = 'pwdpending';
  bar.className = 'pwdpending';
  bar.innerHTML = '<span>الباسورد القديم لسه شغال — لازم تغيّره</span>' +
    '<button class="btn sm" type="button" data-act="pwdOpen">غيّره دلوقتي</button>';
  const app = $('#app');
  if (app) app.appendChild(bar);
}

function pwdGateNeeded() {
  const u = currentUser();
  if (!u) return false;
  if (!cloudEnabled()) return false;
  // **العلامة مع الحساب في السحابة** (`pwdv2` في مستند المستخدم، الدكتور ١/١ ٥:٣٧ ص):
  // كانت على الجهاز بس، فلو عمل الباسورد من التطبيق الويب كان لسه بيطلبه. الحقل واحد
  // في الاتنين. المستند مش مقروء (نت وقع)؟ مابنقفلش قدامه، وآخر قيمة على الجهاز احتياطي.
  const doc = me && me.doc;
  const localDone = (function () { try { return localStorage.getItem('pwdv2_' + u.id) === '1'; } catch (e) { return false; } })();
  if (!doc) return !localDone;
  if (doc.pwdv2 === true) return false;
  return !localDone;
}

async function handleSetup(form) {
  const f = new FormData(form);
  const name = String(f.get('name') || '').trim();
  const email = String(f.get('email') || '').trim().toLowerCase();
  const pass = String(f.get('pass') || '');
  if (String(f.get('pass2') || '') !== pass) return toast('كلمتين السر مش زي بعض');
  if (pass.length < 4) return toast('كلمة السر قصيرة');
  db.clinic.name = String(f.get('clinicName') || db.clinic.name).trim() || db.clinic.name;
  // **مفيش `salt`/`hash`** لما تكون السحابة شغالة: الحساب نفسه بيتعمل في Firebase،
  // ومستند المستخدم بياخد الاسم والدور بس.
  const rec = { id: uid('u'), name, email, role: 'admin', perms: Object.assign({}, ADMIN_PERMS), active: true, createdAt: new Date().toISOString() };
  if (cloudEnabled() && window.Cloud && Cloud.signUp) {
    try {
      await Cloud.signUp(email, pass);
      if (Cloud.createAdminDoc) await Cloud.createAdminDoc(name, email);
    } catch (e) {
      // الحساب موجود في Firebase خلاص: بندخل بيه بدل ما نعمل واحد تاني.
      try { await Cloud.signIn(email, pass); } catch (e2) { return toast(authErrorMsg(e2)); }
    }
  } else {
    // **مفيش هاش على الجهاز** (١/١ ٥:٢٧ ص): الهاش القديم كان بيتخزن في مستند
    // المستخدمين في السحابة، واللي يقرا المستند يجرّب يكسره. الدخول بحساب Firebase بس.
    return toast('أول إعداد للعيادة محتاج نت — افتح الصفحة والنت شغال');
  }
  db.users.push(rec);
  saveDB(true);
  sessionSet(db.users[0].id);
  await startApp();
}

async function handleLogin(form) {
  const f = new FormData(form);
  const email = String(f.get('email') || '').trim().toLowerCase();
  const pass = String(f.get('pass') || '');
  const user = db.users.find(u => (u.email || '').toLowerCase() === email && u.active === true);
  if (!user) return toast('الإيميل مش موجود');
  // **الدخول بحساب Firebase نفسه** (طلب الدكتور ١/١ ٥:٠٢ ص): مفيش هاش ولا `salt`
  // بيتقارنوا هنا. الهاش القديم كان بيتخزن في مستند المستخدمين في السحابة — اللي
  // يقدر يقرا المستند يقدر يجرّب يكسره من غير أي حد. دلوقتي فايربيز هي اللي بتتحقق.
  if (cloudEnabled() && window.Cloud && Cloud.signIn) {
    try { await Cloud.signIn(email, pass); }
    catch (e) {
      // **مستخدم قديم مالوش حساب Firebase.** اللي اتعمل من فورم «إضافة مساعد» القديم
      // عنده هاش بس (المراجع، ١/١ ٥:٠٤ ص). لو الهاش طابق، بنعمل له حساب Firebase
      // بالباسورد اللي هو عارفه — وبعدها شاشة الباسورد الجديد الإجبارية بتخليه يعمل
      // واحد جديد. من غير الخطوة دي كان هيتقفل برّه بعد ما نشيل الهاش.
      const hashOk = user.hash && user.salt
        ? (await hashPass(pass, user.salt)) === user.hash
        : false;
      if (!hashOk) return toast(authErrorMsg(e));
      try { await Cloud.signUp(email, pass); }
      catch (e2) {
        // الحساب موجود بالفعل ⇒ الباسورد هو اللي غلط، مش الحساب ناقص.
        return toast(authErrorMsg(e2));
      }
    }
    // الـoutbox القديم ممكن يكون فيه كتابة `users` كاملة بالهاش — تتشال عند أول دخول
    // بعد التحديث، وإلا الهاش يرجع للسحابة من جهاز قديم.
    dropLegacyUserWrites();
  } else {
    // **الدخول المحلي بالهاش اتقفل** (الدكتور، ١/١ ٥:٠٨ ص: «اقفلها طالما التطبيق شغال
    // افلاين وبيسجل تمام اقفلها»). مفيش مسار بيدخل بكلمة سر مخزّنة على الجهاز.
    return toast('الدخول محتاج نت — التطبيق بيسجل أوفلاين بعد الدخول بس');
  }
  sessionSet(user.id);
  await startApp();
}

async function startApp() {
  me = sessionGet();
  const user = currentUser();
  if (!user) { showLock(); return; }
  applyHash();
  $('#lock').hidden = true; $('#app').hidden = false;
  $('#brandName').textContent = db.clinic.name;
  $('#avatar').textContent = initials(user.name);
  if ($('#avatar').parentElement) $('#avatar').parentElement.title = user.role === 'admin' ? 'حسابي — الأدمن' : 'حسابي';
  rolloverTick({ render: false });
  render();
  refreshOutboxBar();
  flushOutbox();
  ensureSeedStores();
  if (pwdGateNeeded()) showForcedPassword();
  checkNotifications();
  checkSupplyReminder();
  if (cloudEnabled() && user.role === 'admin') {
    try {
      if (localStorage.getItem('clinic_cloud_ok') !== '1') {
        localStorage.setItem('clinic_cloud_ok', '1');
        if (Cloud.markClinicClaimed) Cloud.markClinicClaimed().catch(function () {});
      }
    } catch (e) {}
    migrateLocalToCloud(false);
  }
  if (user.role === 'admin') {
    if (window.DriveSync && window.DriveSync.configured) {
      // محاولة تجديد صامتة في كل فتحة، عشان الربط يرجع لوحده لو جوجل سمح
      window.DriveSync.ensureFresh();
      if (window.DriveSync.connected) setTimeout(function () { checkOldBackupBanner(); }, 1200);
    }
    autoBackupWhenReady();
  }
}

function dbRecordCount() {
  let n = 0;
  const colls = (window.BackupCore && window.BackupCore.BACKUP_COLLS) || ['patients', 'visits', 'payments', 'services', 'expenses'];
  colls.forEach(function (c) { n += (db[c] || []).length; });
  return n;
}

// نسخة على درايف من غير ربط جوجل: التطبيق بيبعت النسخة لسكربت Apps Script بيشتغل بحساب الدكتور،
// فمفيش توكن ولا شاشة ولا دوسة. السر بيروح في نفس الطلب، والسكربت بيرفض أي طلب غلط.
async function scriptBackupNow() {
  if (!scriptAllowed()) { logErr('نسخة درايف', 'مش الموقع الحقيقي — مفيش إرسال'); throw new Error('النسخ شغال من الموقع بس'); }
  const url = String(db.settings.backupUrl || SCRIPT_URL || '').trim();
  const secret = String(db.settings.backupSecret || await loadScriptSecret() || '').trim();
  if (!url || !secret) throw new Error('النسخ بدون ربط مش متظبط');
  if (!window.BackupCore) throw new Error('النسخ مش جاهز');
  const snap = window.BackupCore.snapshotFromDB(db);
  if (!snap.records) throw new Error('مفيش بيانات كفاية');
  const enc = await window.BackupCore.encodePayload(snap);
  const stamp = new Date().toISOString().replace(/[-:]/g, '').slice(0, 13);
  const name = 'clinic-backup-' + stamp + '.json';
  const body = JSON.stringify({ secret: secret, name: name, b64: enc.payload });
  let res = null, err = '';
  try {
    const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'text/plain;charset=utf-8' }, body: body, redirect: 'follow' });
    const txt = await r.text();
    try { res = JSON.parse(txt); } catch (e) { res = null; }
    if (!r.ok) err = 'HTTP ' + r.status;
  } catch (e) { err = (e && e.message) || String(e); }
  if (!res) {
    // لو الرد اتقفل (CORS) بنبعت تاني بالـ beacon — الطلب بيوصل برضه، بس مش بنشوف الرد
    let beaconed = false;
    try { if (navigator.sendBeacon) beaconed = navigator.sendBeacon(url, new Blob([body], { type: 'text/plain;charset=utf-8' })); } catch (e) {}
    if (!beaconed) {
      logErr('نسخة درايف', 'سكربت: ' + (err || 'مفيش رد'));
      backupFail(err || 'مفيش رد من السكربت');
      throw new Error(err || 'مفيش رد من السكربت');
    }
    db.settings.lastScriptBackupAt = new Date().toISOString();
    db.settings.lastScriptBackupName = name;
    db.settings.lastScriptBackupUnconfirmed = true; // بنحاول تاني بعد ساعة بدل 12
    saveDB(true);
    return { unconfirmed: true, name: name };
  }
  if (res.ok !== true) {
    logErr('نسخة درايف', 'سكربت: ' + (res.error || 'رفض'));
    const why = res.error === 'forbidden' ? 'السر غلط — راجع إعدادات السكربت' : (res.error || 'السكربت رفض النسخة');
    backupFail(why);
    throw new Error(why);
  }
  db.settings.lastScriptBackupAt = new Date().toISOString();
  db.settings.lastScriptBackupName = res.name || name;
  db.settings.lastScriptBackupUnconfirmed = false;
  saveDB(true);
  backupFine();
  return { ok: true, name: res.name || name, removed: Number(res.removed) || 0 };
}

// النسخة التلقائية: تستنى لحد ما البيانات تتحمّل، وما بتعملش نسخة فاضية
async function autoBackupWhenReady() {
  const started = Date.now();
  while (dbRecordCount() === 0 && Date.now() - started < 120000) {
    await new Promise(function (r) { setTimeout(r, 2000); });
  }
  if (dbRecordCount() === 0) return; // لسه مفيش داتا على الجهاز
  // لو السكربت متظبط: نسخة تلقائية من غير أي ربط ولا دوسة
  if (String(db.settings.backupUrl || SCRIPT_URL || '').trim() && String(db.settings.backupSecret || await loadScriptSecret() || '').trim()) {
    const last = db.settings.lastScriptBackupAt ? Date.parse(db.settings.lastScriptBackupAt) : 0;
    const wait = db.settings.lastScriptBackupUnconfirmed ? 60 * 60 * 1000 : 12 * 60 * 60 * 1000;
    if (last && (Date.now() - last) < wait) return;
    try {
      const r = await scriptBackupNow();
      toast(r && r.unconfirmed
        ? 'اتبعتت نسخة لدرايف بس مش متأكد إنها وصلت — راجع السكربت'
        : ('اتعملت نسخة احتياطية على درايف' + (r && r.name ? ': ' + r.name : '')));
      if (state.route === 'settings') render();
    } catch (e) {
      const msg = (e && e.message) || String(e);
      logErr('نسخة درايف', msg);
      driveWarnOnce('النسخ التلقائي على درايف وقف: ' + msg);
      if (state.route === 'settings') render();
    }
    return;
  }
  const DS = window.DriveSync;
  try {
    // درايف متظبط ومربوط: بنحاول نسخة. لو فشلت، بنقول السبب بدل ما نسكت.
    if (DS && DS.configured && DS.linked) {
      const r = await DS.maybeAuto(db, true);
      if (r && r.created) {
        backupFine();
        toast('اتعملت نسخة احتياطية على درايف' + ((r.created.file && r.created.file.name) ? ': ' + r.created.file.name : ''));
        if (state.route === 'settings') render();
        return;
      }
      if (r && r.error) {
        logErr('نسخة درايف', r.error);
        backupFail(r.error);
        driveWarnOnce(/AUTH|ربط|401/i.test(r.error)
          ? 'النسخ على درايف محتاج إعادة ربط — من الإعدادات'
          : 'النسخ على درايف وقف: ' + r.error);
        if (state.route === 'settings') render();
        return;
      }
      if (r && (r.skipped === 'drive-not-connected' || r.skipped === 'token-needed')) {
        // درايف مستني ربط؟ منسيبش الجلسة من غير أي نسخة — بنكمل لنسخة السحابة تحت
        driveWarnOnce('درايف مستني دوسة «إعادة ربط» — وفي الوقت ده بنعمل نسخة على السحابة');
        if (state.route === 'settings') render();
      } else if (r && r.skipped === 'recent') {
        return;
      }
    }
    if (cloudEnabled() && window.Cloud && Cloud.maybeAutoBackup) {
      const r = await Cloud.maybeAutoBackup(db, true);
      if (r && r.created) { toast('اتعملت نسخة احتياطية تلقائية'); if (state.route === 'settings') loadBackupList(); }
    }
  } catch (e) {
    const msg = (e && e.message) || String(e);
    logErr('نسخة درايف', msg);
    driveWarnOnce('النسخ على درايف فشل: ' + msg);
    if (state.route === 'settings') render();
  }
}
// تنبيه مرة واحدة في اليوم بدل ما يزعجه كل مرة يفتح
function driveWarnOnce(msg) {
  try {
    const k = 'clinic_drive_warn_' + todayISO();
    if (localStorage.getItem(k)) return;
    localStorage.setItem(k, '1');
    toast(msg);
  } catch (e) {}
}

async function logout() {
  closeModal();
  clearInterval(pendingTimer);
  if (!cloudEnabled()) { sessionClear(); me = null; $('#app').hidden = true; showLock(); return; }
  // **الطابور الأول، وبعدين الخروج** (المراجع ١/١ ٥:٢٧ ص): الخروج كان بيمسح
  // `clinic_outbox_v1` **قبل** `flushOutbox` ومن غير تحذير — دفعة أو زيارة في الطابور
  // كانت بتضيع في السكوت. دلوقتي بنحاول نرفعها، ولو فضل حاجة بنوقف ونسأله.
  let pending = 0;
  try { pending = readOutbox().length; } catch (e) { pending = 0; }
  if (pending) {
    try { await flushOutbox(); } catch (e) {}
    try { pending = readOutbox().length; } catch (e) { pending = 0; }
    if (pending && !window.confirm('فيه ' + pending + ' عملية لسه مااترفعتش للسحابة. لو خرجت دلوقتي هتضيع. أخرج؟')) return;
  }
  try { await Cloud.signOutUser(); } catch (e) {
    logErr('رفض السحابة', 'خروج: ' + ((e && e.message) || e));
    toast('الخروج مافيش فايدة منه دلوقتي — جرّب تاني');
    return;
  }
  // **مسح اللي على الجهاز بعد الخروج** (المراجع ١/١ ٥:٠٤ ص) + كاش Firestore نفسه
  // (`clearPersistence`) — من غيره بيانات العيادة تفضل مقروءة على الجهاز بعد الخروج.
  try { secDropText(DB_KEY_CLOUD_CACHE); } catch (e) {}
  try { clearOutboxStore(); } catch (e) {}
  try { if (Cloud.clearLocalPersistence) await Cloud.clearLocalPersistence(); } catch (e) {}
  sessionClear();
  me = null;
  // **الذاكرة تتفضّى كمان** (المراجع ١/١ ٥:٤٥ ص): كانت بتفضل شايلة بيانات العيادة بعد
  // الخروج لحد ما الصفحة تتعملها إعادة تحميل.
  db = defaultDB();
  showCloudAuth();
}


/* ---------------------------- cloud (Firebase) ---------------------------- */
let setupBusy = false;

function cloudEnabled() { return !!(window.Cloud && Cloud.enabled && !localMode()); }
function localMode() { try { return localStorage.getItem('clinic_local_mode') === '1'; } catch (e) { return false; } }
function setLocalMode(on) { try { if (on) localStorage.setItem('clinic_local_mode', '1'); else localStorage.removeItem('clinic_local_mode'); } catch (e) {} }

function cloudSetupHTML() {
  return `
  <p class="muted small" style="margin-bottom:14px">أول مرة تفتح التطبيق. اعمل حساب الدكتور (المدير) بكلمة سر. البيانات هتتحفظ في السحابة وتظهر على كل الأجهزة.</p>
  <form data-form="cloudSetup">
    <label class="field"><span>اسم العيادة</span>
      <input name="clinicName" value="${esc(db ? db.clinic.name : 'دكتور محمود سعيد بدر')}" required></label>
    <label class="field"><span>اسمك</span>
      <input name="name" placeholder="د. محمود سعيد بدر" required></label>
    <label class="field"><span>البريد الإلكتروني</span>
      <input name="email" type="email" inputmode="email" placeholder="name@gmail.com" required autocomplete="email"></label>
    <div class="field-row">
      <label class="field"><span>كلمة السر</span>
        <input name="pass" type="password" minlength="6" required autocomplete="new-password"></label>
      <label class="field"><span>تأكيد كلمة السر</span>
        <input name="pass2" type="password" minlength="6" required autocomplete="new-password"></label>
    </div>
    <button class="btn block" type="submit">إنشاء الحساب وفتح التطبيق</button>
    <p class="hint" style="margin-top:10px">بعد كده تقدر تدخل من أي جهاز بنفس الإيميل وكلمة السر.</p>
  </form>`;
}

function cloudNotReadyHTML(msg) {
  return `
  <div style="text-align:center">
    <div style="font-size:1.8rem;margin-bottom:6px">☁️</div>
    <h2 style="font-size:1.05rem">السحابة لسه مش جاهزة</h2>
    <p class="muted small">مش قادر أوصل للسحابة. غالبًا فيه خطوة لسه في إعدادات Firebase (زي إنشاء قاعدة البيانات أو قواعد الأمان). خلّصها وبعدين اضغط «جرّب تاني».</p>
    <div class="row" style="gap:8px;justify-content:center;flex-wrap:wrap;margin-top:10px">
      <button class="btn" data-act="cloudRetry">جرّب تاني</button>
    </div>
    <p class="hint" style="margin-top:10px">التطبيق بيشتغل بالسحابة بس، وبيحتاج نت في أول فتحة.</p>
  </div>`;
}

function cloudLoginHTML() {
  return `
  <form data-form="cloudLogin">
    <label class="field"><span>البريد الإلكتروني</span>
      <input name="email" type="email" inputmode="email" required autocomplete="username"></label>
    <label class="field"><span>كلمة السر</span>
      <input name="pass" type="password" required autocomplete="current-password"></label>
    <button class="btn block" type="submit">دخول</button>
  </form>
  <div class="row" style="margin-top:10px;gap:8px;flex-wrap:wrap">
    <button class="btn ghost sm" data-act="cloudSignupForm">مساعد جديد؟ اعمل حساب</button>
    <button class="btn ghost sm" data-act="cloudReset">نسيت كلمة السر</button>
  </div>
  <p class="hint" style="margin-top:12px">الدخول بحسابك. لو معاك مساعد جديد، يفتح نفس الرابط ويعمل حساب من «مساعد جديد؟ اعمل حساب».</p>`;
}

function cloudSignupHTML() {
  return `
  <p class="muted small" style="margin-bottom:12px">اعمل حسابك بنفس الإيميل اللي الدكتور يعرفه. بعد ما تعمله، الدكتور هيوافق عليك من الإعدادات.</p>
  <form data-form="cloudSignup">
    <label class="field"><span>اسمك</span><input name="name" required></label>
    <label class="field"><span>البريد الإلكتروني</span><input name="email" type="email" inputmode="email" required autocomplete="email"></label>
    <div class="field-row">
      <label class="field"><span>كلمة السر</span><input name="pass" type="password" minlength="6" required autocomplete="new-password"></label>
      <label class="field"><span>تأكيد كلمة السر</span><input name="pass2" type="password" minlength="6" required autocomplete="new-password"></label>
    </div>
    <button class="btn block" type="submit">إنشاء حساب مساعد</button>
    <button class="btn ghost block" type="button" data-act="cloudLoginForm" style="margin-top:8px">رجوع لتسجيل الدخول</button>
  </form>`;
}

function cloudPendingHTML(name) {
  return `
  <div style="text-align:center;padding:8px 0">
    <div style="font-size:2rem;margin-bottom:6px">⏳</div>
    <h2 style="font-size:1.05rem">حسابك مستني موافقة الدكتور</h2>
    <p class="muted small">أهلاً ${esc(name || '')}. الدكتور لازم يوافق على حسابك ويحدد صلاحياتك قبل ما تشوف بيانات العيادة. أول ما يوافق، الصفحة هتفتح لوحدها.</p>
    <button class="btn ghost sm" data-act="logout" style="margin-top:8px">خروج</button>
  </div>`;
}

/**
 * **إنشاء حساب مساعد من غير ما نغيّر جلسة الدكتور.** `createUserWithEmailAndPassword`
 * على التطبيق الأساسي كان هيخرّج الدكتور ويدخّل المساعد. بنعمل تطبيق Firebase تاني
 * بنفس الإعدادات، ننشئ الحساب فيه، وبعدين نحذفه — الحساب بيفضل في Firebase.
 */
async function createAssistantAccount(email, pass) {
  if (!window.firebase || !Cloud.config) throw new Error('السحابة مش جاهزة — جرّب تاني');
  const name = 'aux' + Date.now() + Math.floor(Math.random() * 1000);
  let aux = null;
  try {
    aux = firebase.initializeApp(Cloud.config, name);
    const cred = await aux.auth().createUserWithEmailAndPassword(email, pass);
    return (cred && cred.user && cred.user.uid) || '';
  } finally {
    try { if (aux) await aux.delete(); } catch (e) {}
  }
}

function authErrorMsg(e) {
  const c = (e && e.code) || '';
  // `invalid-credential` بقى بيطلع في الحالتين (باسورد غلط أو حساب مش موجود)، فالرسالة
  // لازم تقول للمساعد يعمل إيه — قبل كده كان بياخد «كلمة السر غلط» ومش عارف إنه مالوش حساب.
  if (c === 'auth/wrong-password' || c === 'auth/invalid-credential') return 'الباسورد غلط، أو الحساب لسه مش متعمل — لو أول مرة، اعمل «حساب جديد» بنفس الإيميل';
  if (c === 'auth/user-not-found') return 'الإيميل ده مش متعمل له حساب — اعمل «حساب جديد» بنفس الإيميل';
  if (c === 'auth/email-already-in-use') return 'الإيميل ده معمول له حساب بالفعل';
  if (c === 'auth/invalid-email') return 'الإيميل مش صحيح';
  if (c === 'auth/weak-password') return 'كلمة السر ضعيفة (6 حروف على الأقل)';
  if (c === 'auth/network-request-failed') return 'مفيش نت — جرب تاني';
  if (c === 'auth/too-many-requests') return 'محاولات كتير — استنى شوية';
  if (c === 'auth/unauthorized-domain') return 'الدومين مش مصرح بيه في Firebase (Authorized domains)';
  if (c === 'auth/configuration-not-found' || c === 'auth/operation-not-allowed') return 'تسجيل الدخول بالإيميل لسه مش مفعّل في Firebase — لازم يتفعّل Email/Password من Authentication أولاً';
  if (c === 'auth/internal-error') return 'مشكلة في إعدادات Firebase — راجع خطوات الإعداد';
  return (e && e.message) || 'حصل خطأ في تسجيل الدخول';
}

// العيادة اتعملت ولا لسه؟ true = متعملة (نخفي خيار «أول مرة»)، false = لسه، null = مش عارف
// بنقرا علامة عامة (clinics_public) — أي حد يقدر يقراها، فبتشتغل قبل تسجيل الدخول كمان.
// لو العلامة مش مقروءة (قواعد قديمة)، بنعتمد على إن الجهاز ده دخل قبل كده كمدير.
async function clinicClaimState() {
  try {
    if (window.Cloud && Cloud.clinicClaimed) {
      const c = await Cloud.clinicClaimed();
      if (c === true || c === false) return c;
    }
  } catch (e) { /* القواعد لسه قديمة */ }
  try { if (localStorage.getItem('clinic_cloud_ok') === '1') return true; } catch (e) {}
  return null;
}

async function loadLoginFirstRun() {
  const box = $('#loginFirstRun');
  if (!box) return;
  box.style.display = 'none';
  box.innerHTML = '';
  const claimed = await clinicClaimState();
  if (claimed === true) return;           // العيادة معمولة خلاص — مفيش خيار تسجيل
  box.innerHTML = `
    <button class="btn ghost block" type="button" data-act="cloudSetupForm">أول مرة؟ اعمل حساب العيادة</button>
    <p class="hint" style="margin-top:6px;text-align:center">لو دي أول مرة تفتح التطبيق على أي جهاز، اعمل حساب الدكتور من هنا.</p>`;
  box.style.display = '';
}

async function showCloudAuth() {
  $('#lock').hidden = false; $('#app').hidden = true;
  $('#lock-body').innerHTML = cloudLoginHTML();
}

function showPending(name) {
  $('#lock').hidden = false; $('#app').hidden = true;
  $('#lock-body').innerHTML = cloudPendingHTML(name);
}

// زرار الدكتور على شاشة الانتظار: لو العيادة لسه مش معمولة على السحابة، صاحبها هو اللي يعملها.
// المساعد الحقيقي لو داسه، القواعد بترفض الكتابة وهو بيفضل مستني — مفيش أي ضرر.
async function loadPendingFix() {
  const box = $('#pendingFix');
  if (!box || !(window.Cloud && Cloud.enabled) || !Cloud.user) return;
  box.innerHTML = '';
  const claimed = await clinicClaimState();
  if (claimed === true) return;   // العيادة معمولة بحساب الدكتور — ده مساعد فعلاً، يستنى الموافقة
  box.innerHTML = `<div class="cloud-fix" style="text-align:start">
    <p class="hint" style="margin:0 0 8px">لو انت الدكتور وصاحب العيادة، ومفيش عيادة متعملة على السحابة لسه، اعملها من هنا بحسابك انت.</p>
    <button class="btn sm" data-act="cloudRepair">أنا الدكتور — اعمل عيادتي على السحابة</button>
    <p class="hint" style="margin:8px 0 0">لو انت مساعد، استنى موافقة الدكتور — الزرار ده مش هيعمل حاجة لحسابك.</p>
  </div>`;
}

async function migrateClinicProfile(local) {
  const lc = (local && local.clinic) || {};
  const cur = db.clinic || {};
  const patch = {};
  ['name', 'subtitle', 'address', 'phone', 'hours'].forEach(function (k) {
    const lv = String(lc[k] || '').trim();
    const cv = String(cur[k] || '').trim();
    const generic = (k === 'name' && (cv === '' || cv === 'عيادة')) ||
                    (k === 'subtitle' && (cv === '' || cv === 'عيادة أسنان'));
    if (lv && (cv === '' || generic)) patch[k] = lv;
  });
  if (!Object.keys(patch).length) return 0;
  if (window.Cloud && Cloud.writeClinic) await Cloud.writeClinic(patch);
  Object.assign(db.clinic, patch);
  saveDB(true);
  return Object.keys(patch).length;
}

async function migrateLocalToCloud(force) {
  if (!cloudEnabled() || !Cloud.online) return;
  const u = currentUser();
  if (!u || u.role !== 'admin') return;
  // بيانات الجهاز ممكن تكون تحت أكتر من مفتاح: مفتاح الوضع المحلي، أو كاش الوضع السحابي
  // (الجهاز اللي اشتغل قبل كده على السحابة كان بيحفظ في كاش السحابة، ومفتاحه المحلي فاضي).
  // فبنجمع من كل المفاتيح اللي بتبدأ بـ clinic_app_db ونرفع كل اللي مش موجود في السحابة.
  const sources = [];
  try {
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i);
      if (!k || k.indexOf('clinic_app_db') !== 0) continue;
      try { const d = JSON.parse(localStorage.getItem(k)); if (d && typeof d === 'object') sources.push({ key: k, data: d }); } catch (e) {}
    }
  } catch (e) {}
  // الأكبر عدد سجلات الأول، عشان بيانات العيادة الحقيقية تسبق أي نسخة فاضية
  const recCount = (d) => (['patients', 'visits', 'payments', 'bookings'].reduce((t, c) => t + ((d[c] || []).length), 0));
  sources.sort((a, b) => recCount(b.data) - recCount(a.data));
  const local = sources.length ? sources[0].data : null;
  const merged = {};

  // بيانات العيادة نفسها بتتنقل كل مرة (بس الحقول الفاضية)، حتى لو السجلات اتنقلت قبل كده
  let clinicFields = 0;
  if (local) {
    try { clinicFields = await migrateClinicProfile(local); } catch (e) {}
    if (clinicFields) { toast('اتنقلت بيانات العيادة'); render(); }
  }

  if (!force && localStorage.getItem('clinic_migrated_v1') === '1') return;
  if (!local) { localStorage.setItem('clinic_migrated_v1', '1'); return; }
  const colls = ['services', 'drugs', 'patients', 'bookings', 'visits', 'payments', 'discounts', 'expenses', 'prescriptions', 'followups'];
  const missing = [];
  colls.forEach(function (c) {
    const have = {};
    (db[c] || []).forEach(function (x) { have[x.id] = true; });
    sources.forEach(function (src) {
      (src.data[c] || []).forEach(function (it) {
        if (!it || !it.id || have[it.id] || merged[c + ':' + it.id]) return;
        merged[c + ':' + it.id] = true;
        missing.push({ c: c, it: it });
      });
    });
  });
  if (!missing.length) {
    localStorage.setItem('clinic_migrated_v1', '1');
    if (force && !clinicFields) toast('مفيش بيانات قديمة زيادة — كله موجود في السحابة');
    return;
  }
  // نسخة أمان من اللي على الجهاز قبل أي رفع، عشان لو حصل أي حاجة تبقى موجودة
  try {
    const snap = {};
    sources.forEach(function (src) { snap[src.key] = localStorage.getItem(src.key); });
    if (Object.keys(snap).length) secSetText('clinic_app_db_precloud_' + todayISO(), JSON.stringify(snap));
  } catch (e) {}

  toast('بننقل ' + missing.length + ' سجل من بياناتك القديمة…');
  let ok = 0;
  for (const m of missing) {
    try { await Cloud.write(m.c, m.it.id, m.it); ok++; } catch (e) {}
  }
  localStorage.setItem('clinic_migrated_v1', '1');
  toast('اتنقل ' + ok + ' سجل من بياناتك القديمة للسحابة');
}

async function driveBackupsHTML(max) {
  const list = await window.DriveSync.listBrief(max || 3);
  if (!list.length) return '<span class="muted">مفيش نسخ على درايف لسه.</span>';
  return list.map(function (b) {
    const when = fmtStamp(b.createdAt);
    const empty = b.records === 0;
    const recs = (b.records === null || b.records === undefined) ? 'عدد السجلات مش معروف' : b.records + ' سجل';
    return '<div class="list-item" style="margin-top:6px"><div class="who" style="flex:1"><b>' + esc(when) + '</b><small>' +
      b.kb + ' كيلوبايت · ' + esc(recs) + '</small></div>' +
      (empty
        ? '<span class="pill danger">فاضية</span>'
        : (window.BackupCore && window.BackupCore.RESTORE_DISABLED
          ? '<span class="pill">الاسترجاع متوقف مؤقتًا</span>'
          : '<button class="btn ghost sm" data-act="driveRestore" data-id="' + esc(b.id) + '" data-records="' + esc(String(b.records)) + '">استعادة</button>')) +
      '</div>';
  }).join('');
}

async function loadBackupList() {
  const box = $('#backupList');
  if (!box) return;
  try {
    const list = await Cloud.listBackups();
    if (!list.length) { box.innerHTML = '<span class="muted">مفيش نسخ لسه — أول نسخة بتتعمل تلقائي أول ما تفتح التطبيق.</span>'; return; }
    box.innerHTML = list.map(function (b) {
      const when = fmtStamp(b.createdAt);
      return '<div class="list-item" style="margin-top:6px">' +
        '<div class="who" style="flex:1"><b>' + esc(when) + '</b><small>' +
        (b.records || 0) + ' سجل · ' + Math.max(1, Math.round((b.bytes || 0) / 1024)) + ' كيلوبايت' +
        (b.parts > 1 ? ' · ' + b.parts + ' أجزاء' : '') + '</small></div>' +
        (b.complete === false
          ? '<span class="pill danger">ناقصة — مش بتنفع للاسترجاع</span>'
          : ((b.records || 0) > 0
            ? (window.BackupCore && window.BackupCore.RESTORE_DISABLED
              ? '<span class="pill">الاسترجاع متوقف مؤقتًا</span>'
              : '<button class="btn ghost sm" data-act="restoreBackup" data-id="' + esc(b.id) + '">استعادة</button>')
            : '<span class="pill danger">فاضية</span>')) +
        '</div>';
    }).join('');
  } catch (e) {
    box.innerHTML = '<span class="muted">مش قادر أجيب قائمة النسخ دلوقتي.</span>';
  }
}

// فحص ربط العيادة بالسحابة: العيادة موجودة؟ والمستخدم مدير مفعّل؟
// لو لأ، بنعرض زرار الإصلاح اللي بينشئ clinics/main2 ومستند المدير
async function loadCloudFix() {
  const box = $('#cloudFix');
  if (!box || !(window.Cloud && Cloud.enabled)) return;
  const u = currentUser();
  if (!u) { box.innerHTML = ''; return; }
  let exists = false, err = '', mine = null;
  try { exists = await Cloud.clinicExists(); } catch (e) { err = String((e && (e.code || e.message)) || e); }
  try { mine = await Cloud.myDoc(); } catch (e) { err = err || String((e && (e.code || e.message)) || e); }
  const docOk = !!(mine && mine.active === true && mine.role === 'admin');
  if (exists && docOk) { box.innerHTML = '<p class="hint ok-text" style="margin:0">العيادة مربوطة بالسحابة وحسابك مدير فيها.</p>'; return; }
  const perm = /permission-denied|insufficient/i.test(err);
  box.innerHTML = `<div class="cloud-fix">
    <p class="hint" style="margin:0 0 8px">${exists
      ? 'العيادة موجودة على السحابة، بس حسابك مش مدير فيها لسه — يعني مش هتقدر تقرا أو تكتب حاجة.'
      : 'عيادتك لسه مش متعملة على السحابة. حسابك مسجل، بس ملف العيادة نفسه مش موجود.'}</p>
    <button class="btn sm" data-act="cloudRepair">أنشئ عيادتي على السحابة</button>
    ${perm ? '<p class="hint" style="margin:8px 0 0">آخر رد من السحابة كان رفض صلاحيات (permission-denied) — يعني قواعد Firestore لسه محتاجة تتنشر.</p>' : ''}
    <p class="hint" style="margin:8px 0 0">ده بيعمل عيادة باسم عيادتك على حسابك انت، وبعدها بينقل بيانات الجهاز القديمة لوحدها. مبيلمسش أي بيانات تانية.</p>
  </div>`;
}

async function showApp() {
  const u = currentUser();
  if (!u) return;
  $('#lock').hidden = true; $('#app').hidden = false;
  $('#brandName').textContent = db.clinic.name;
  $('#avatar').textContent = initials(u.name);
  render();
  // **شاشة «اعمل باسورد جديد» في المسار السحابي** (المراجع ١/١ ٥:٢٧ ص): النداء الوحيد
  // كان جوه `startApp`، والمسار السحابي (`cloudBoot → enterCloudApp → showApp`) مابيعديش
  // عليه — فالشاشة الإجبارية كانت كود ميت.
  if (pwdGateNeeded()) showForcedPassword();
  showPwdPendingBar();
  // **التشفير مش شغال على الجهاز ده؟** الشريط يبان جوّا التطبيق (مش ساكت)
  try { secPlainBanner(); } catch (e) {}
  // الـoutbox القديم ممكن يكون فيه كتابة `users` كاملة بالهاش؛ تتشال قبل أي flush.
  dropLegacyUserWrites();
  checkNotifications();
  checkSupplyReminder();
  // النسخة التلقائية على درايف كانت بتتنادى من startApp بس، والمسار السحابي
  // (cloudBoot → enterCloudApp → showApp) مابيعديش على startApp، فالنسخة كانت مابتشتغلش أبدًا.
  if (u && u.role === 'admin') autoBackupWhenReady();
  // نسخة الحجز من غير فلوس: محاولة واحدة كل فتحة، للمدير بس، ولو ما اتكتبتش كلها
  // مابيتعلّمش «خلص» فبيحاول تاني في الفتحة اللي بعدها.
  if (u && u.role === 'admin' && !db.settings.briefBackfillAt) {
    let tries = 0;
    const tick = function () {
      tries++;
      if (window.Cloud && Cloud.online) { backfillBriefs(); return; }
      if (tries < 6) setTimeout(tick, 10000);
    };
    setTimeout(tick, 8000);
  }
}

let pendingTimer = null;

async function enterCloudApp() {
  const user = Cloud.user;
  if (!user) { showCloudAuth(); return; }
  me = { userId: user.uid };
  let mine = null;
  try {
    mine = await Cloud.myDoc();
  } catch (e) {
    $('#lock').hidden = false; $('#app').hidden = true;
    $('#lock-body').innerHTML = cloudNotReadyHTML();
    return;
  }
  if (!mine) {
    // الحساب موجود في Firebase بس مش موجود في العيادة (الدكتور مسحه مثلًا) — بنعمل طلب انضمام جديد
    // عشان يرجع يظهر في «طلبات انضمام» عند الدكتور ويقدر يوافق عليه تاني.
    let made = false;
    try { await Cloud.createPendingAssistant(user.displayName || '', user.email || ''); made = true; } catch (e) {}
    try { mine = await Cloud.myDoc(); } catch (e) { mine = null; }
    if (made) setTimeout(function () { toast('طلبك راح للدكتور تاني للموافقة'); }, 300);
  }
  if (!mine || mine.active === false) {
    showPending(mine && mine.name);
    startPendingWatch();
    return;
  }
  clearInterval(pendingTimer);
  me.doc = mine;
  // **الطابور بيتنضّف على المسار الحقيقي** (المراجع ١/١ ٥:٢٧ ص): النداء كان جوه
  // `handleLogin` اللي مابيشتغلش أصلاً والسحابة شغالة، فالكتابة القديمة بالهاش كانت
  // ممكن ترجع للسحابة من `flushOutbox`.
  dropLegacyUserWrites();
  // admin: قايمة `users` بقت بتتنزّل للأدمن بس (قواعد ١/١). المساعد بيقرا مستنده هو.
  await Cloud.startSync(db, () => { if (!$('#app').hidden) { rolloverTick({ render: false }); render(); } }, { money: can('accounts'), admin: (currentUser() || {}).role === 'admin' });
  try { if (Cloud.startPresence) Cloud.startPresence({ name: (me.doc && me.doc.name) || (currentUser() && currentUser().name) || '' }); } catch (e) {}
  // **مسح الهاش القديم لمستند صاحب الدخول بس** (المراجع ١/١ ٥:٢٩ ص): كل واحد يتمسح
  // مستنده لحظة ما يدخل بنجاح — مش سكان عام للأدمن، عشان مساعد لسه مادخلش مايتقفلش
  // برّه العيادة. الأدمن بيتمسح مستنده في أول دخول له. اللي القواعد مابتسمحش له
  // (مساعد بيعدّل مستنده) بيفضل زي ما هو، وبيتسجل في سجل الأخطاء — مش بيوقف الدخول.
  if (me.doc && me.doc.id && Cloud.scrubLegacyHashes) {
    const k = 'clinic_scrub_' + me.doc.id;
    let done = false;
    try { done = localStorage.getItem(k) === '1'; } catch (e) { done = false; }
    if (!done) {
      Cloud.scrubLegacyHashes(me.doc.id).then(function (n) {
        if (n) { try { localStorage.setItem(k, '1'); } catch (e) {} logErr('مستخدمين', 'اتشال الهاش القديم من مستند ' + me.doc.id); }
      }).catch(function (e) { logErr('مستخدمين', 'مسح الهاش: ' + ((e && e.message) || e)); });
    }
  }
  await showApp();
}

function startPendingWatch() {
  clearInterval(pendingTimer);
  pendingTimer = setInterval(async () => {
    try {
      const d = await Cloud.myDoc();
      if (d && d.active === true) { clearInterval(pendingTimer); await enterCloudApp(); }
    } catch (e) { /* لسه مفيش نت */ }
  }, 12000);
}

async function cloudBoot() {
  Cloud.onAuth(async (user) => {
    if (setupBusy) return;
    if (!user) { me = null; showCloudAuth(); return; }
    try { await enterCloudApp(); }
    catch (e) { console.error(e); toast('مشكلة في الاتصال بالسحابة: ' + (e.message || e)); }
  });
}

/* ---------------------------- router / nav ---------------------------- */
const ROUTES = [
  { id: 'dashboard', label: 'الرئيسية', icon: 'home' },
  { id: 'bookings', label: 'الحجوزات', icon: 'calendar', perm: 'book' },
  { id: 'patients', label: 'المرضى', icon: 'tooth', perm: 'patients' },
  { id: 'accounts', label: 'الحسابات', icon: 'wallet', perm: 'accounts' },
  { id: 'expenses', label: 'المصروفات', icon: 'receipt', perm: 'expenses' },
  { id: 'supplies', label: 'مستلزمات العيادة', icon: 'box', perm: 'expenses' },
  { id: 'prescriptions', label: 'الروشتات', icon: 'pill', perm: 'prescribe' },
  { id: 'reports', label: 'التقارير', icon: 'chart', perm: 'reports' },
  { id: 'settings', label: 'الإعدادات', icon: 'gear', perm: 'settings' },
  { id: 'notifications', label: 'الإشعارات', icon: 'bell' }
];
const BOTTOM = ['dashboard', 'bookings', 'patients', 'reports'];
// الصفحة دي محتاجة إيه عشان تتفتح
const ROUTE_PERM = {
  bookings: 'book', patients: 'patients', patient: 'patients', accounts: 'accounts',
  expenses: 'expenses', supplies: 'expenses', prescriptions: 'prescribe', prescription: 'prescribe',
  reports: 'reports', settings: 'settings'
};
function routeBlockedHTML(route) {
  const r = ROUTES.find(x => x.id === route);
  const label = (r && r.label) || (route === 'patient' ? 'ملف المريض' : route === 'prescription' ? 'الروشتة' : 'الصفحة دي');
  return `<div class="card">
    <h2 style="margin:0 0 6px">${esc(label)} مش متاحة لحسابك</h2>
    <p class="muted small" style="margin:0">الصفحة دي محتاجة صلاحية من المدير. لو شغلك محتاجها، قوله يفعّلها لك من «الإعدادات ← المستخدمين».</p>
    <button class="btn sm" data-act="nav" data-route="dashboard" style="margin-top:10px">رجوع للرئيسية</button>
  </div>`;
}

const state = {
  route: 'dashboard', param: null,
  bookingDate: todayISO(), bookingFilter: null, bookingQuery: '', accFilter: null,
  reportPeriod: 'month', reportFrom: todayISO(), reportTo: todayISO(), repPayAll: false,
  // الشهر اللي رسمة الشهور بتنتهي عنده. null = الشهر الحالي، والتنقّل حر لورا لأي سنة.
  reportMonthEnd: null,
  expenseMonth: todayISO().slice(0, 7),
  patientTab: 'visits'
};

function hashFor(route, param) {
  const q = [];
  if (route === 'bookings' && state.bookingFilter) q.push('f=' + state.bookingFilter);
  if (route === 'accounts' && state.accFilter) q.push('f=' + state.accFilter);
  if (param) q.push('id=' + encodeURIComponent(param));
  return '#/' + route + (q.length ? '?' + q.join('&') : '');
}

function applyHash() {
  const raw = String(location.hash || '').replace(/^#\/?/, '');
  if (!raw) return false;
  const parts = raw.split('?');
  const route = parts[0];
  const p = new URLSearchParams(parts[1] || '');
  const known = ROUTES.some(r => r.id === route) || route === 'patient' || route === 'prescription' || route === 'wa-missing';
  if (!known) return false;
  state.bookingFilter = route === 'bookings' ? (p.get('f') || null) : null;
  state.accFilter = route === 'accounts' ? (p.get('f') || null) : null;
  state.route = route;
  state.param = p.get('id') || null;
  return true;
}

function nav(route, param) {
  state.route = route; state.param = param || null;
  const h = hashFor(route, param);
  if (location.hash !== h) { try { history.replaceState(null, '', h); } catch (e) { location.hash = h; } }
  closeDrawer();
  render();
  $('#view').scrollIntoView({ block: 'start' });
  window.scrollTo(0, 0);
}

let lastViewKey = '';
let viewAnimTimer = null;
let lastTabKey = '';
let tabAnimTimer = null;
let lastActiveRoute = '';
let iconSettleTimer = null;
function render() {
  const u = currentUser();
  if (!u) return showLock();
  $('#brandName').textContent = db.clinic.name;
  $('#avatar').textContent = initials(u.name);
  $('#userChip').innerHTML = `<span class="avatar">${esc(initials(u.name))}</span>
    <span><b>${esc(u.name)}</b><br><small>${u.role === 'admin' ? 'مدير' : 'مساعد'}</small></span>`;

  const navItems = ROUTES.filter(r => !r.perm || can(r.perm));
  $('#nav').innerHTML = navItems.map(r =>
    `<button class="nav-item ${state.route === r.id ? 'active' : ''}" data-act="nav" data-route="${esc(r.id)}">
      <span class="ic">${icon(r.icon, 19)}</span><span>${r.label}</span>
      ${r.id === 'accounts' ? overdueBadgeHTML() : ''}${r.id === 'supplies' ? supplyNavBadgeHTML() : ''}
    </button>`).join('');
  $('#bottomNav').innerHTML = BOTTOM.filter(id => navItems.some(r => r.id === id)).map(id => {
    const r = ROUTES.find(x => x.id === id);
    return `<button class="${state.route === id ? 'active' : ''}" data-act="nav" data-route="${esc(id)}">
      <span class="ic">${icon(r.icon, 19)}</span><span>${r.label}</span></button>`;
  }).join('') + `<button data-act="drawer"><span class="ic">${icon('menu', 20)}</span><span>المزيد</span></button>`;

  // أيقونة القسم اللي اتفتح للتو بتستقر مرة واحدة. الحركة مربوطة بتغيير القسم،
  // مش بكل رسم للصفحة — عشان متبقاش بتترعش كل ما رقم يتحدث وهو واقف في مكانه.
  try {
    if (state.route !== lastActiveRoute) {
      const openedNow = lastActiveRoute !== '';
      lastActiveRoute = state.route;
      if (openedNow) {
        const g = document.querySelector('#bottomNav button.active svg, #nav .nav-item.active svg');
        if (g) {
          g.classList.add('icon-settle');
          clearTimeout(iconSettleTimer);
          iconSettleTimer = setTimeout(function () { try { g.classList.remove('icon-settle'); } catch (e) {} }, 250);
        }
      }
    }
  } catch (e) {}

  const views = {
    dashboard: viewDashboard, bookings: viewBookings, patients: viewPatients,
    patient: viewPatient, accounts: viewAccounts, expenses: viewExpenses, supplies: viewSupplies,
    prescriptions: viewPrescriptions, prescription: viewPrescription,
    reports: viewReports, settings: viewSettings, notifications: viewNotifications, 'wa-missing': viewWaMissing
  };
  const fn = views[state.route] || viewDashboard;
  const cu = currentUser();
  const zeroPerms = !!(cu && cu.role !== 'admin' && !Object.keys(cu.perms || {}).some(k => cu.perms[k]));
  // الصلاحية بتتحقق وقت الرسم مش في القائمة بس: لو الصفحة محتاجة صلاحية مش معاه،
  // مش بتترسم سواء وصلها من القائمة أو من بلاطة في الرئيسية أو من لينك مباشر.
  const need = ROUTE_PERM[state.route];
  const blocked = !!(need && !can(need));
  try {
    $('#view').innerHTML = safeMarkup(zeroPerms ? noPermsHTML() : blocked ? routeBlockedHTML(state.route) : fn());
  } catch (e) {
    console.error(e);
    $('#view').innerHTML = `<div class="card"><h2>حصل خطأ في عرض الصفحة</h2><p class="muted small">${esc(e.message)}</p></div>`;
  }
  // كارت الإشعارات: بنملأ حالته الحقيقية بعد كل رسم
  try { if (document.getElementById('notifState')) fillNotifState(); } catch (e) {}
  // حركة دخول الصفحة: بتحصل لما القسم يتغيّر بس (مش مع كل تحديث صغير) عشان متبقاش مزعجة أو بطيئة
  try {
    const viewEl = $('#view');
    const key = state.route + '|' + (state.param || '');
    const viewChanged = key !== lastViewKey;
    if (viewEl && viewChanged) {
      lastViewKey = key;
      viewEl.classList.remove('view-enter');
      void viewEl.offsetWidth;
      viewEl.classList.add('view-enter');
      // الحركة للانتقال بين الشاشات بس: الكلاس بيتشال بعدها، فمفيش إعادة حركة ولا تفريغ
      // للصفحة لما البيانات تتحدث وهي مفتوحة (ده اللي كان بيعمل التكرار والوميض في ملف المريض)
      clearTimeout(viewAnimTimer);
      viewAnimTimer = setTimeout(function () {
        try { viewEl.classList.remove('view-enter'); } catch (e) {}
      }, 340);
    }
    // تبويب ملف المريض: نفس الشاشة والتبويب اتغيّر → المحتوى بيدخل بحركة قصيرة بدل ما ينط
    const tabKey = state.route + '|' + (state.patientTab || '');
    if (tabKey !== lastTabKey) {
      const hadTab = lastTabKey !== '';
      lastTabKey = tabKey;
      if (viewEl && !viewChanged && hadTab) {
        const seg = viewEl.querySelector('.seg');
        const card = seg && seg.closest ? seg.closest('.card') : null;
        if (card) {
          card.classList.add('tab-enter');
          clearTimeout(tabAnimTimer);
          tabAnimTimer = setTimeout(function () { try { card.classList.remove('tab-enter'); } catch (e) {} }, 260);
        }
      }
    }
  } catch (e) {}
  updateBell();
  if (state.route === 'settings') wirePresence();
  if (state.route === 'settings' && cloudEnabled() && can('settings')) loadBackupList();
  if (state.route === 'settings' && cloudEnabled()) loadCloudFix();
}

// حساب مفعّل بس من غير أي صلاحية: بنقولها صريحة بدل ما نعرض عيادة مش هيعرف يحفظ فيها
function noPermsHTML() {
  const u = currentUser() || {};
  return `<div class="card" style="border-color:var(--warn)">
    <h2 style="margin-top:0">الحساب ده من غير صلاحيات</h2>
    <p>إنت داخل بحساب <b dir="ltr">${esc(u.email || '')}</b>، والحساب مفعّل، بس المدير لسه ما فعّلش لك أي صلاحية —
      يعني مش هتقدر تشوف المرضى ولا تحجز ولا تسجل أي حاجة، وأي حفظ هيتقفل.</p>
    <p class="muted small">اطلب من الدكتور يفتح «الإعدادات → المستخدمين والصلاحيات» ويدوس «الصلاحيات» جنب اسمك ويعلّم اللي محتاجه
      (المرضى، الحجز، الحسابات…)، وبعدها اقفل التطبيق وافتحه تاني.</p>
    <button class="btn soft sm" data-act="reloadApp">حدّث الصفحة</button>
  </div>`;
}

function viewWaMissing() {
  return `<div class="card" style="border-color:var(--danger)">
    <h2 style="margin-top:0">واتساب بيزنس مش متسطب على التليفون</h2>
    <p>التطبيق بيبعت من رقم العيادة عن طريق «واتساب بيزنس» بس، ومش لاقيينه على الجهاز — <b>فمفيش أي رسالة اتبعتت</b>.</p>
    <p class="muted small">لو عايز تبعتها: نزّل واتساب بيزنس من جوجل بلاي، وسجّل عليه رقم العيادة، وارجع جرّب تاني من نفس الزرار.</p>
    <button class="btn" data-act="nav" data-route="dashboard">رجوع للرئيسية</button>
  </div>`;
}

function overdueBadgeHTML() {
  const list = overdueList();
  return list.length ? `<span class="badge">${list.length}</span>` : '';
}

function openDrawer() { $('#sidebar').classList.add('open'); $('#drawerScrim').hidden = false; }
function closeDrawer() { $('#sidebar').classList.remove('open'); $('#drawerScrim').hidden = true; }

/* ---------------------------- domain helpers ---------------------------- */
function serviceById(id) { return db.services.find(s => s.id === id); }
function patientById(id) { return db.patients.find(p => p.id === id); }
function patientName(id) { const p = patientById(id); return p ? p.name : 'مريض محذوف'; }
// ترتيب الخدمات زي ما الدكتور رتبه (ترتيب بس — الأسماء والأسعار زي ما هي)
const SERVICE_ORDER = [
  // «ليزر» جنب «حشو ليزر»: الدكتور سمّى الخدمة «ليزر»، والسجلات القديمة لسه «حشو ليزر» —
  // الاتنين بياخدوا نفس المكان التالت، فمهما كان الاسم في البيانات الخدمة مابتقعش آخر الليستة.
  'كشف', 'اشعه', 'حشو ليزر', 'ليزر', 'حشو نص عصب', 'حشو بالاتين', 'حشو عصب 1', 'حشو عصب 2', 'حشو عصب 3',
  'معالجه', 'حشو اطفال', 'خلع اطفال', 'خلع عادي', 'خلع جراحي', 'تركيب بورسلين', 'تركيب زركون 1',
  'تركيب زركون 2', 'لزق تركيبه', 'حافظ مسافه', 'دعامه تفصيل', 'فتح لاثه', 'تنظيف جير',
  'ماده حافظ اسنان', 'أخرى (اكتب)'
];
function svcKey(n) {
  return String(n || '')
    .replace(/[\u064B-\u0652\u0640]/g, '')
    .replace(/[أإآ]/g, 'ا')
    .replace(/ى/g, 'ي')
    .replace(/ة/g, 'ه')
    .replace(/[^\p{L}\p{N}]+/gu, '')
    .replace(/ه/g, '')
    .toLowerCase();
}
const SERVICE_ORDER_KEYS = SERVICE_ORDER.map(svcKey);
function svcRank(s, i) {
  const k = svcKey(s && s.name);
  let idx = SERVICE_ORDER_KEYS.indexOf(k);
  if (idx < 0) {
    idx = SERVICE_ORDER_KEYS.findIndex(o => o && (o.startsWith(k) || k.startsWith(o)));
  }
  if (idx >= 0) return idx;
  const o = Number(s && s.order);
  if (s && s.order !== undefined && s.order !== null && isFinite(o)) return 1000 + o;
  return 5000 + i;
}
function orderedServices() {
  return db.services.map((s, i) => ({ s: s, i: i }))
    .sort((a, b) => svcRank(a.s, a.i) - svcRank(b.s, b.i))
    .map(x => x.s);
}
function activeServices() { return orderedServices().filter(s => s.active !== false); }

function patientCharges(pid) { return sum(db.visits.filter(v => v.patientId === pid), v => v.price); }
// مستند تعارض: التطبيق بيكتبه لما جهازين يسجلوا مبالغ مختلفة لنفس الحجز (id فيه -conflict-، resolved=false).
// ده مش دفعة حقيقية: بيتجاهل في كل الحسابات والقوايم، ومابيتمسحش ومابيتعدلش.
function isConflictDoc(x) {
  if (!x) return false;
  if (String(x.id || '').indexOf('-conflict-') >= 0) return true;
  return Object.prototype.hasOwnProperty.call(x, 'resolved') && x.resolved === false;
}
// دفعة ملغاة: التطبيق بيكتب عليها voidedAt (ومين لغاها في voidedBy) لما يتراجع عن تسجيلها.
// زي مستند التعارض بالظبط: مش فلوس، وبتتجاهل في كل الأرقام والقوايم. المستند نفسه بيفضل
// في السحابة بمبلغه ومين ألغاه — الصفحة مابتمسحوش ومابتعدّلوش.
function isVoidedPayment(x) {
  if (!x) return false;
  var at = x.voidedAt;
  if (!at) return false;
  if (typeof at === 'object' && typeof at.toDate === 'function') return true; // Firestore Timestamp
  return String(at).trim() !== '';
}
// كل الدفعات المخزّنة (مش مستند تعارض) — للمسح والتعديل والربط، مش للفلوس
function storedPayments() { return (db.payments || []).filter(function (p) { return !isConflictDoc(p); }); }
// مستند ناقص مش دفعة: من غير تاريخ أو من غير مبلغ، مش فلوس.
// سجل واحد فاضي في `payments` (فيه `alerted` وبس) كان بيوقّع صفحة الحسابات كلها:
// `p.date.slice(0,7)` على undefined = TypeError، والشاشة كلها تبيض.
// الناقص بيتجاهل في الفلوس والأرقام، وبيفضل موجود في `storedPayments` للمسح/التعديل.
function isIncompletePayment(x) {
  if (!x) return true;
  var d = String(x.date || '').trim();
  var a = Number(x.amount);
  return d === '' || !isFinite(a);
}
// الدفعات اللي بتتحسب فلوس: مش تعارض، ومش ملغاة، ومش ناقصة، ومش مستنية تأكيد
function realPayments() { return storedPayments().filter(function (p) { return !isVoidedPayment(p) && !isIncompletePayment(p) && !isPendingPayment(p) && !isRejectedPayment(p); }); }

/* -------------------- «بانتظار تأكيد الدكتور» (قرار الدكتور ٢/١/٢٠٢٧) --------------------
   المساعد بيسجّل المبلغ: بيتحفظ فورًا، وبيبان «مدفوع — بانتظار التأكيد»، ومابيتحسبش في
   أي رصيد ولا في حساب أي مريض ولا في تقرير لحد ما الدكتور يأكّد. الدكتور بيسجّل زي
   الأول (مدخلاته بتتحسب على طول)، ويأكّد أو يرفض أو يعدّل. المساعد يعدّل مدخله هو بس،
   وطول ما هو بانتظار التأكيد. أول ما يتأكد يتقفل عليه.

   الحقل الغايب (`status` مش موجود) = مؤكَّد، عشان كل الدفعات القديمة تفضل محسوبة زي
   ما هي من غير أي ترحيل. `realPayments()` هي البوابة الوحيدة للفلوس في الصفحة كلها،
   فحجب المستند منها بيكفي إنه يختفي من الأرصدة والمديونيات والتقارير والمحصّل. */
const PAY_PENDING = 'pending', PAY_CONFIRMED = 'confirmed', PAY_REJECTED = 'rejected';
function payStatus(x) {
  if (!x) return PAY_CONFIRMED;
  const s = String(x.status || '').trim();
  return (s === PAY_PENDING || s === PAY_REJECTED) ? s : PAY_CONFIRMED;
}
function isPendingPayment(x) { return payStatus(x) === PAY_PENDING; }
function isRejectedPayment(x) { return payStatus(x) === PAY_REJECTED; }
// مين سجّل الدفعة: `byUid` على الجديد، والاسم على القديم
function payByMe(x) {
  const u = currentUser();
  if (!u || !x) return false;
  if (x.byUid) return x.byUid === u.id;
  return !!(u.name && String(x.by || '') === String(u.name));
}
// المساعد بيعدّل/يمسح مدخله هو بس وطول ما هو بانتظار التأكيد. المدير في أي وقت.
function payEditable(x) {
  const u = currentUser();
  if (!u || !x) return false;
  if (u.role === 'admin') return true;
  return isPendingPayment(x) && payByMe(x);
}
// الدفعات المستنية تأكيد الدكتور (مش ملغاة ومش ناقصة ومش تعارض)
function pendingPayments() {
  return storedPayments().filter(function (p) { return !isVoidedPayment(p) && !isIncompletePayment(p) && isPendingPayment(p); });
}
function pendingPaymentsOf(pid) { return pendingPayments().filter(p => p.patientId === pid); }
function patientPendingPaid(pid) { return Math.round(sum(pendingPaymentsOf(pid), p => Number(p.amount) || 0) * 100) / 100; }
// دفعة الزيارة المستنية تأكيد (لعرض «بانتظار التأكيد» في جدول الزيارات بدل «مدفعش»)
function pendingForVisit(vid) { return pendingPayments().filter(p => p.visitId === vid); }
function patientPaid(pid) { return sum(realPayments().filter(p => p.patientId === pid), p => p.amount); }
// الخصومات اللي على مستوى الملف كله (مش خصم الزيارة) — كل خصم سطر لوحده
function patientDiscounts(pid) {
  return (db.discounts || []).filter(d => d.patientId === pid)
    .sort((a, b) => (a.date === b.date ? String(a.createdAt || '').localeCompare(String(b.createdAt || '')) : a.date.localeCompare(b.date)));
}
function patientDiscountTotal(pid) {
  return Math.round(sum(patientDiscounts(pid), d => Number(d.amount) || 0) * 100) / 100;
}
function patientBalance(pid) { return Math.round((patientCharges(pid) - patientPaid(pid) - patientDiscountTotal(pid)) * 100) / 100; }
// هل المجموعة دي وصلت فعلًا من السحابة على الجهاز ده؟
// مجموعات الفلوس (والزيارات) مابنزّلش لغير «الحسابات»، فلازم نفرّق بين «مفيش» و«مابنزلش».
function collReady(coll) {
  if (!window.Cloud || !Cloud.enabled || !Cloud.online || !Cloud.loaded) return true;
  return Cloud.loaded(coll);
}
// الرصيد بيتحسب من الزيارات والدفعات والخصومات — لو أي واحدة منهم لسه مابنزلتش، منعرضش رقم بدل رقم غلط
function moneyReadReady() {
  return collReady('payments') && collReady('discounts') && collReady('visits');
}
// نص بديل بدل ما نقول «مفيش» لبيانات مابنزلش على الجهاز ده أصلاً
function notSyncedMsg(what) {
  return 'ال' + what + ' مش بتتنزّل على الجهاز ده — اسأل الدكتور.';
}
// قاعدة الدكتور: المريض اللي لسه في متابعة مش مديونية — بيتابع ولسه بيدفع.
// المديونية بتبقى عليه لما المتابعة تخلص (تتلغي أو تتعلم خلصت)، أو لو مالوش متابعة أصلاً.
function inFollowup(pid) {
  return (db.followups || []).some(f => f && f.patientId === pid && !f.done && !f.cancelled);
}
function debtOf(pid) {
  const b = patientBalance(pid);
  return (b > 0.001 && !inFollowup(pid)) ? b : 0;
}
// يوم قفل المتابعة: من اليوم ده بيبدأ عدّاد المديونية (مش من تاريخ الزيارة)
function followupClosedOn(pid) {
  let best = '';
  (db.followups || []).forEach(f => {
    if (!f || f.patientId !== pid || !(f.cancelled || f.done)) return;
    const ts = f.cancelledAt || f.doneAt || '';
    const d = ts ? todayISO(new Date(ts)) : '';
    if (d && d > best) best = d;
  });
  return best;
}
function visitPaid(vid) { return sum(realPayments().filter(p => p.visitId === vid), p => p.amount); }
// كشف حساب المريض: كل زيارة بتتضاف (+) وكل دفعة بتتخصم (−) والرصيد بعد كل حركة
// تصنيف طريقة الدفع: كاش / إنستاباي / محافظ / تحويل بنكي / أي طريقة تانية بالاسم
// عدد الدفعات بالعربي: دفعة واحدة / دفعتين / 5 دفعات
function payCount(n) {
  if (!n) return 'مفيش';
  if (n === 1) return 'دفعة واحدة';
  if (n === 2) return 'دفعتين';
  if (n <= 10) return n + ' دفعات';
  return n + ' دفعة';
}
function payMethodBucket(m) {
  const t = String(m == null ? '' : m).trim();
  if (!t) return 'cash';
  if (/فودافون|ڤودافون|محفظ|wallet|اتصالات|إتصالات|اورنج|أورنج|we\s*pay|وي\s*باي/i.test(t)) return 'wallet';
  if (/insta|إنستا|انستا|إنستاباي|انستاباي/i.test(t)) return 'insta';
  if (/بنك|bank|تحويل/i.test(t)) return 'bank';
  if (/كاش|cash/i.test(t)) return 'cash';
  return 'other:' + t;
}
function patientLedger(pid) {
  const rows = [];
  db.visits.filter(v => v.patientId === pid).forEach(v => rows.push({
    date: v.date, at: v.createdAt || '', kind: 'visit', label: recNames(v) || v.serviceName || 'خدمة',
    amount: Number(v.price) || 0, gross: recGross(v), discount: recDiscount(v)
  }));
  realPayments().filter(p => p.patientId === pid).forEach(p => rows.push({
    date: p.date, at: p.createdAt || '', kind: 'pay', label: 'دفع · ' + (p.method || 'كاش') + (p.note ? ' · ' + p.note : ''), amount: -(Number(p.amount) || 0)
  }));
  patientDiscounts(pid).forEach(x => rows.push({
    date: x.date, at: x.createdAt || '', kind: 'disc',
    label: !x.note ? 'خصم' : (/^خصم/.test(String(x.note).trim()) ? String(x.note).trim() : 'خصم · ' + x.note),
    amount: -(Number(x.amount) || 0)
  }));
  rows.sort((a, b) => (a.date === b.date ? String(a.at).localeCompare(String(b.at)) : a.date.localeCompare(b.date)));
  let run = 0;
  rows.forEach(r => { run = Math.round((run + r.amount) * 100) / 100; r.balance = run; });
  return rows;
}
function lastActivity(pid) {
  const dates = [];
  db.visits.filter(v => v.patientId === pid).forEach(v => dates.push(v.date));
  realPayments().filter(p => p.patientId === pid).forEach(p => dates.push(p.date));
  return dates.sort().pop() || null;
}
function overdueList() {
  const today = todayISO();
  const win = num(db.settings.overdueDays) || 7;
  const out = [];
  db.patients.forEach(p => {
    if (inFollowup(p.id)) return; // لسه بيتابع — مش مديونية لسه
    const bal = patientBalance(p.id);
    if (bal <= 0.001) return;
    const last = lastActivity(p.id);
    const closed = followupClosedOn(p.id);
    // العدّاد بيبدأ من يوم قفل المتابعة لو ده بعد آخر حركة
    const since = closed && (!last || closed > last) ? closed : last;
    const days = since ? daysBetween(since, today) : 0;
    if (days >= win) out.push({ patient: p, balance: bal, days, last, since, closed, nextReminder: addDays(since || today, win * (Math.floor(days / win) + 1)) });
  });
  return out.sort((a, b) => b.days - a.days);
}
function todayBookings() { return db.bookings.filter(b => b.date === todayISO() && b.status !== 'cancelled'); }
function patientBookings(pid) { return db.bookings.filter(b => b.patientId === pid).sort((a, b) => (b.date + (b.time || '')).localeCompare(a.date + (a.time || ''))); }
function patientVisits(pid) { return db.visits.filter(v => v.patientId === pid).sort((a, b) => b.date.localeCompare(a.date)); }
function patientPayments(pid) { return realPayments().filter(p => p.patientId === pid).sort((a, b) => b.date.localeCompare(a.date)); }
// كل مدفوعات الملف زي ما هي في القاعدة (مؤكدة ومستنية ومرفوضة) — للعرض والتعديل،
// مش للفلوس. الأرقام والرصيد بيتحسبوا من `realPayments()` بس.
function patientPaymentsAll(pid) {
  return storedPayments().filter(p => p.patientId === pid && !isVoidedPayment(p) && !isIncompletePayment(p))
    .sort((a, b) => b.date.localeCompare(a.date));
}

const STATUS = {
  booked: { label: 'محجوز', cls: 'info' },
  arrived: { label: 'وصل / مستني', cls: 'warn' },
  inchair: { label: 'في الكرسي', cls: 'warn' },
  done: { label: 'خلص', cls: 'ok' },
  cancelled: { label: 'ملغي', cls: 'danger' }
};

/* ---------------------------- FOLLOW-UPS ---------------------------- */
// المتابعة ميعاد واحد بيتحدد بإيده — الأرقام دي أزرار تحديد سريع للميعاد الجاي (بعد كام يوم).
const FU_EVERY_DEFAULT = 2;
const FU_EVERY_OPTS = [1, 2, 7, 15, 30];

function fuSoonKind(d) {
  const t = todayISO();
  return d === t ? 'today' : d === addDays(t, 1) ? 'tomorrow' : '';
}
function fuAfterLabel(n) {
  n = Math.max(1, Number(n) || FU_EVERY_DEFAULT);
  if (n === 1) return 'بعد يوم';
  if (n === 2) return 'بعد يومين';
  if (n === 7) return 'بعد أسبوع';
  if (n === 15) return 'بعد 15 يوم';
  if (n === 30) return 'بعد شهر';
  return 'بعد ' + n + ' أيام';
}
// سطر توضيحي في نافذة الميعاد: التاريخ اللي هيتحفظ — مفيش ميعاد لو الخانة فاضية
function updateFuHint(form) {
  if (!form) return;
  const hint = form.querySelector('#fuHint');
  if (!hint) return;
  const hid = form.querySelector('input[name=date]');
  const txt = form.querySelector('input[data-act=dateText]');
  const iso = (txt ? parseDMY(txt.value) : '') || (hid ? hid.value : '');
  hint.textContent = iso ? 'الميعاد الجاي ' + dmy(iso) : 'اكتب الميعاد بإيدك';
}

// كارت المتابعة: نفس الشكل في الرئيسية وفي ملف المريض وفي التنبيهات
// التلات أزرار (حضر / لم يحضر / إلغاء المتابعة) في الفراغ جنب الاسم تحت شارة النهارده/بكره،
// وفتح وواتساب تحت خالص.
function fuCard(f, opts) {
  const o = opts || {};
  const pid = f.patientId;
  const soon = fuSoonKind(f.date);
  const late = f.date < todayISO() ? daysBetween(f.date, todayISO()) : 0;
  const pat = patientById(pid) || {};
  const miss = Number(f.missedCount) || 0;
  const pbal = patientBalance(pid);
  const pchg = patientCharges(pid);
  // كارت المتابعة بيظهر في الرئيسية لكل الحسابات — فمينفعش يحمل أرقام فلوس لحساب المساعد
  const payState = !can('accounts') ? null
    : pbal > 0.001 ? { cls: 'due', txt: 'عليه ' + money(pbal) }
    : pbal < -0.001 ? { cls: 'credit', txt: 'له ' + money(Math.abs(pbal)) }
    : pchg > 0.001 ? { cls: 'ok', txt: 'مسدد' } : null;
  return `<div class="fu-item${soon ? ' fu-' + soon : ''}" style="margin-top:8px">
    ${soon ? `<span class="fu-badge">${soon === 'today' ? 'النهارده' : 'بكره'}</span>` : ''}
    <div class="fu-top">
      <div class="fu-id">
        <span class="avatar-lg">${esc(initials(patientName(pid)))}</span>
        <div class="who">
          <b>${esc(patientName(pid))}</b>
          <small class="fu-when">${fmtDM(f.date)}</small>
          ${late ? `<small class="fu-late">${lateText(late)}</small>` : ''}
          ${rolledNote(f) ? `<small class="fu-note fu-moved">${rolledNote(f)}</small>` : ''}
          ${(f.note || miss) ? `<small class="fu-note">${f.note ? esc(f.note) : ''}${f.note && miss ? ' · ' : ''}${miss ? 'غاب ' + miss + ' مرة' : ''}</small>` : ''}
          ${payState ? `<small class="fu-money ${payState.cls}">${payState.txt}</small>` : ''}
        </div>
      </div>
      <div class="fu-quick">
        <button class="btn soft sm" data-act="fuAttended" data-id="${esc(f.id)}">حضر</button>
        <button class="btn ghost sm" data-act="fuMissed" data-id="${esc(f.id)}">لم يحضر</button>
        ${fuUndoable(f) ? `<button class="btn soft sm fu-undo-btn" data-act="fuUndo" data-id="${esc(f.id)}">رجّعه النهاردة</button>` : ''}
        <button class="btn ghost sm fu-cancel-btn" data-act="fuCancel" data-id="${esc(f.id)}">إلغاء المتابعة</button>
      </div>
    </div>
    <div class="fu-actions">
      ${o.noWa ? '' : waBtn(pat.phone, followupWaText(f), 'تذكير واتساب بالمتابعة')}
      ${o.noOpen ? '' : `<button class="btn ghost sm" data-act="fuOpen" data-id="${esc(pid)}">فتح</button>`}
      <button type="button" class="fu-every" data-act="editFollowup" data-id="${esc(f.id)}" data-pid="${esc(pid)}">تعديل الميعاد</button>
    </div>
  </div>`;
}

// لو اتعلّم «لم يحضر» النهاردة واتنقل لبكره، ينفع نرجّعه النهاردة تاني
function fuUndoable(f) {
  return !!f && !f.done && !f.cancelled && f.lastAction === 'missed'
    && f.missedOn === todayISO() && f.date > todayISO();
}

/* ------------------ تحويل المواعيد اللي فات يومها لوحدها ------------------ */
// قاعدة الدكتور: أي موعد (حجز أو متابعة) عدّى يومه ومحدش علّمه حضر/لم يحضر، بيتحوّل لوحده لليوم الحالي،
// ولو قعد كذا يوم من غير لمسة بيتحوّل على طول لليوم الحالي (مش يوم بيوم).
// التحويل تاريخ بس: مفيش غياب، مفيش فلوس، مفيش زيارة أو خدمة بتتسجل. الغياب والفلوس بس لما يدوس «لم يحضر».
// بنسيب تاريخه الأصلي (origDate) وعدد مرات التحويل (rollCount) عشان يبان إن الموعد اتنقل ومضاعش.
function rolledNote(rec) {
  const n = Number(rec && rec.rollCount) || 0;
  if (!n) return '';
  const from = rec.origDate ? dmy(rec.origDate) : '';
  return 'متحوّل من ' + from + (n > 1 ? ' · اتأجل ' + n + ' مرات' : '');
}

// أرقام التقارير اللي بتتبعت في الإشعار (يوم / أسبوع / شهر / سنة)

function isToday(iso) {
  try { const d = new Date(iso); return !isNaN(d) && dmy(d.toISOString().slice(0, 10)) === dmy(todayISO()); } catch (e) { return false; }
}
function rollNotifText(n, rb, rf) {
  const parts = [];
  if (rb) parts.push(rb + ' حجز');
  if (rf) parts.push(rf + ' متابعة');
  return n + ' موعد فات يومه واتحوّل لليوم' + (parts.length ? ' (' + parts.join(' و') + ')' : '') + ' — علّمهم حضور أو لم يحضر';
}

function rolloverDue() {
  if (!db) return 0;
  // **الترحيل من السيرفر مفتوح** (١/١): السكريبت هو اللي بينقل المواعيد مرة في اليوم
  // بساعة السيرفر. المتصفح مايلمسش التاريخ خالص — ده اللي بيمنع جهاز ساعته غلط إنه
  // يعيد عيب ٢٩/١٢ (حجوزات بتقفز يومين). لو المفتاح مقفول، السلوك زي ما هو بالحرف.
  if (db.clinic && db.clinic.rolloverOnServer === true) return 0;
  // من غير صلاحية حجوزات منلمسش حاجة — عشان مفيش حفظ يترفض من السحابة على أجهزة المساعدين
  if (!currentUser() || !can('book')) return 0;
  const t = todayISO();
  let n = 0;
  const move = function (coll, rec) {
    const patch = {
      date: t,
      origDate: rec.origDate || rec.date,
      rollFrom: rec.date,
      rollCount: (Number(rec.rollCount) || 0) + 1,
      rolledAt: new Date().toISOString()
    };
    Object.assign(rec, patch);
    if (window.Cloud && Cloud.online) {
      const tk = outboxPut('write', coll, rec.id, Object.assign({}, rec));
      scheduleVerify();
      Promise.resolve(Cloud.patch(coll, rec.id, patch)).then(function (ok) {
        if (ok === false) logErr('رفض السحابة', coll + ' / ' + rec.id);
        else outboxDrop(coll, rec.id, tk);
      }).catch(function () {});
    } else if (cloudEnabled()) {
      outboxPut('write', coll, rec.id, Object.assign({}, rec));
    }
    n++;
  };
  (db.bookings || []).forEach(function (b) {
    if (!b || !b.id || b.status !== 'booked' || !b.date || b.date >= t) return;
    move('bookings', b);
  });
  // المتابعات ما بتترحّلش لوحدها أبدًا (قاعدة الدكتور، 28/12): الميعاد اللي فات بيفضل في يومه
  // وبيبان «متأخر» لحد ما يحدد ميعاد جديد أو يشيله. اللي بيتحوّل لوحده هو الحجوزات بس.
  if (n) {
    saveDB();
    // إشعار بيفضل في الشريط: عشان لو فتح التطبيق ومش باصص ميفوتوش إن مواعيده اتحولت
    try {
      const rb = (db.bookings || []).filter(function (b) { return b && Number(b.rollCount) > 0 && isToday(b.rolledAt); }).length;
      notifNow('مواعيد اتحولت لوحدها', rollNotifText(n, rb, 0), 'bookings');
    } catch (e) {}
  }
  return n;
}

let rollToastDay = '';
function rolloverTick(opts) {
  const n = rolloverDue();
  if (!n) return 0;
  if (rollToastDay !== todayISO()) {
    rollToastDay = todayISO();
    toast(n === 1 ? 'موعد قديم اتحوّل لليوم — علّمه حضر أو لم يحضر' : n + ' مواعيد قديمة اتحولت لليوم — علّمهم حضر أو لم يحضر');
  }
  if (!opts || opts.render !== false) render();
  return n;
}

// كم يوم متأخر، بالعربي الصح
function lateText(days) {
  const n = Number(days) || 0;
  if (n <= 0) return '';
  if (n === 1) return 'متأخر يوم';
  if (n === 2) return 'متأخر يومين';
  if (n <= 10) return 'متأخر ' + n + ' أيام';
  return 'متأخر ' + n + ' يوم';
}

// تجميع المتابعات يوم بيوم: النهارده الأول، وبعده المتأخر (الأحدث الأول)، وبعده الجاي بالترتيب
function fuDayGroups(list, today) {
  const map = new Map();
  (list || []).forEach(function (f) {
    if (!map.has(f.date)) map.set(f.date, []);
    map.get(f.date).push(f);
  });
  const dates = Array.from(map.keys());
  const todayG = dates.filter(function (d) { return d === today; });
  const past = dates.filter(function (d) { return d < today; }).sort(function (a, b) { return b.localeCompare(a); });
  const future = dates.filter(function (d) { return d > today; }).sort(function (a, b) { return a.localeCompare(b); });
  return todayG.concat(past, future).map(function (d) {
    let label = d === today ? 'النهارده' : d === addDays(today, 1) ? 'بكره' : fmtDM(d);
    if (d < today) label += ' · متأخرة';
    return { date: d, label: label, items: map.get(d) };
  });
}

/* ---------------------------- DASHBOARD ---------------------------- */
function viewDashboard() {
  const u = currentUser();
  const today = todayISO();
  const tBookings = todayBookings().sort((a, b) => (a.time || '').localeCompare(b.time || ''));
  const arrived = tBookings.filter(b => b.status === 'arrived' || b.status === 'inchair');
  const doneToday = tBookings.filter(b => b.status === 'done');
  const queue = tBookings.filter(b => b.status !== 'done'); // اللي خلص خرج من الطابور وبيقى في الحجوزات وسجل المريض
  const collected = sum(realPayments().filter(p => p.date === today), p => p.amount);
  const debts = db.patients.reduce((t, p) => t + debtOf(p.id), 0);
  const debtorCount = db.patients.filter(p => debtOf(p.id) > 0.001).length;
  const fuDebtors = db.patients.filter(p => patientBalance(p.id) > 0.001 && inFollowup(p.id)).length;
  const fuDebtTotal = db.patients.reduce((t, p) => t + (inFollowup(p.id) ? Math.max(0, patientBalance(p.id)) : 0), 0);
  const over = overdueList();
  const followups = db.followups.filter(f => !f.done && !f.cancelled && f.date <= addDays(today, 7)).sort((a, b) => a.date.localeCompare(b.date));
  const fuGroups = fuDayGroups(followups, today);

  const hour = new Date().getHours();
  const greet = hour < 12 ? 'صباح الخير' : hour < 17 ? 'نهارك سعيد' : 'مساء الخير';
  const nm = String(u.name || '').replace(/^(د\.?|دكتور|دكتورة)\s*/, '').trim();
  const first = nm.split(/\s+/)[0] || 'دكتور';

  return `
  ${oldBannerHTML()}
  ${supplyBannerHTML()}
  ${!notifOn() ? `<div class="card" style="margin-top:10px;border-color:var(--accent)">
    <h3 style="margin:0 0 4px">${icon('bell', 18)} فعّل الإشعارات على الجهاز ده</h3>
    <p class="small muted" style="margin:0 0 8px">دوسة واحدة، وبعدها توصلك لوحدها: مواعيد اتحولت، يوم المستلزمات، تذكير الديون، وتقارير اليوم والأسبوع والشهر والسنة.</p>
    <button class="btn" type="button" data-act="notifEnable">اسمح بالإشعارات</button>
  </div>` : ''}
  <div class="hero">
    <div>
      <h2>${greet} يا ${esc(first)}</h2>
      <p>${fmtDate(today, { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' })}</p>
    </div>
    <button class="btn hero-cta" data-act="newBooking"><span class="ic">${icon('calendar', 18)}</span>حجز جديد</button>
  </div>

  <div class="grid stats4" style="margin-top:14px">
    <button class="stat stat-link" data-act="statCard" data-target="bookings"><div class="lbl">حجوزات النهاردة</div><div class="val">${tBookings.length}</div><div class="hint">${doneToday.length} خلصوا</div><span class="chev">‹</span></button>
    <button class="stat stat-link ${arrived.length ? 'warn' : ''}" data-act="statCard" data-target="waiting"><div class="lbl">مستنيين الدكتور</div><div class="val">${arrived.length}</div><div class="hint">${tBookings.filter(b => b.status === 'arrived').length} في الانتظار · ${tBookings.filter(b => b.status === 'inchair').length} في الكرسي</div><span class="chev">‹</span></button>
    ${can('accounts') ? `<button class="stat stat-link ok" data-act="statCard" data-target="collected"><div class="lbl">محصّل النهاردة</div><div class="val">${money(collected)}</div><div class="hint">${realPayments().filter(p => p.date === today).length} دفعة</div><span class="chev">‹</span></button>
    <button class="stat stat-link ${debts > 0 ? 'danger' : ''}" data-act="statCard" data-target="debts"><div class="lbl">إجمالي المديونيات</div><div class="val">${money(debts)}</div><div class="hint">${debtorCount} مريض عليهم فلوس · منهم ${over.length} متأخر ${num(db.settings.overdueDays) || 7} يوم+${fuDebtors ? ` · ${fuDebtors} في المتابعة` : ''}</div><span class="chev">‹</span></button>` : ''}
  </div>

  ${can('accounts') ? `<button class="stat stat-link accent" style="margin-top:8px" data-act="nav" data-route="accounts">
    <div class="lbl">إجمالي مديونيات المتابعات</div>
    <div class="val">${money(fuDebtTotal)}</div>
    <div class="hint">${fuDebtors} ${fuDebtors === 1 ? 'مريض' : 'مرضى'} في المتابعة · بتتحسب في المديونيات أول ما تتشال متابعتهم</div>
    <span class="chev">‹</span></button>` : ''}

  <div class="card" style="margin-top:14px">
    <h3>اختصارات</h3>
    <div class="quick">
      <button data-act="newBooking"><span class="ic">${icon('calendar', 20)}</span>حجز جديد</button>
      <button data-act="newPrescription"><span class="ic">${icon('pill', 20)}</span>روشتة</button>
      ${can('expenses') ? `<button data-act="newExpense"><span class="ic">${icon('receipt', 20)}</span>مصروف</button>` : ''}
    </div>
    <p class="hint" style="margin:10px 0 0">المريض الجديد بيتضاف من «حجز جديد» (اكتب اسمه ورقمه في الخانات) أو من صفحة المرضى.</p>
  </div>

  <div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">طابور النهاردة${queue.length ? ' (' + queue.length + ')' : ''}</h3>
      <button class="btn ghost sm right" data-act="nav" data-route="bookings">كل الحجوزات</button></div>
    ${queue.length ? `<div class="queue" style="margin-top:10px">
      ${queue.map(b => queueItem(b)).join('')}
    </div>` : `<div class="empty"><span class="big">${icon('calendar', 34)}</span>${doneToday.length ? 'الطابور فاضي — كل اللي النهاردة خلصوا.' : 'مفيش حجوزات النهاردة لسه.'}<br>
      <button class="btn soft sm" data-act="newBooking" style="margin-top:10px">ضيف حجز</button></div>`}
    ${doneToday.length ? `<p class="hint" style="margin:10px 0 0">${doneToday.length} خلصوا النهاردة وخرجوا من الطابور — موجودين في «كل الحجوزات» وفي سجل المريض.</p>` : ''}
  </div>

  <div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">متابعات قريبة (${followups.length})</h3></div>
    ${followups.length ? fuGroups.map(g => `<div class="fu-sec">${esc(g.label)} (${g.items.length})</div>
      <div class="fu-strip">${g.items.map(fuCard).join('')}</div>`).join('') : `<p class="muted small" style="margin-top:8px">مفيش متابعات مسجلة.</p>`}
  </div>

  ${over.length && can('accounts') ? `<div class="card" style="margin-top:14px;border-color:var(--danger)">
    <div class="row wrap"><h3 style="margin:0">${icon('alert', 18)} مديونيات متأخرة (${over.length})</h3>
      <button class="btn ghost sm right" data-act="nav" data-route="accounts">عرض الكل</button></div>
    <div class="wrap" style="margin-top:10px;gap:8px">
      ${over.slice(0, 6).map(o => `<button class="pill danger" data-act="openPatient" data-id="${esc(o.patient.id)}" style="font-size:.8rem;padding:6px 10px">
        ${esc(o.patient.name)} · ${money(o.balance)} · متأخر ${o.days} يوم</button>`).join('')}
    </div>
  </div>` : ''}`;
}

function queueItem(b) {
  const st = STATUS[b.status] || STATUS.booked;
  return `<div class="q-item ${b.status === 'done' ? 'done' : ''}">
    <span class="t">${fmtTime(b.time)}</span>
    <div class="who">
      <b>${esc(b.patientName)}</b>
      <small class="muted">${esc(recNamesText(b) || b.serviceName || '')} ${can('accounts') ? `${b.price ? '· ' + money(b.price) : ''} ${recDiscount(b) > 0 ? '· خصم ' + money(recDiscount(b)) : ''}` : ''} ${b.notes ? '· ' + esc(b.notes) : ''}</small>
    </div>
    <span class="pill ${st.cls}">${st.label}</span>
    ${b.status === 'booked' ? `<button class="btn sm" data-act="checkin" data-id="${esc(b.id)}">وصل</button>` : ''}
    ${b.status === 'arrived' ? `<button class="btn sm" data-act="inchair" data-id="${esc(b.id)}">دخل</button>` : ''}
    ${b.status === 'inchair' ? `<button class="btn sm" data-act="checkoutBooking" data-id="${esc(b.id)}">خلص</button>` : ''}
    ${b.phone ? `<button type="button" class="icon-btn" title="واتساب" data-act="waOpen" data-phone="${esc(b.phone)}" data-text="${esc('أهلاً ' + b.patientName + '، عيادة ' + db.clinic.name + ' 👋')}">${icon('chat', 17)}</button>` : ''}
    ${can('delete') ? `<button type="button" class="icon-btn" title="حذف الحجز" data-act="delBooking" data-id="${esc(b.id)}">${icon('trash', 16)}</button>` : ''}
  </div>`;
}

/* ---------------------------- BOOKINGS ---------------------------- */
function viewBookings() {
  const bf = state.bookingFilter;
  const date = bf ? todayISO() : state.bookingDate;
  const q = String(state.bookingQuery || '').trim();
  // البحث بيدور في كل الأيام (مش اليوم المعروض بس) — عشان يلاقي الحجز مهما كان تاريخه
  let list = q ? db.bookings.slice() : db.bookings.filter(b => b.date === date);
  if (q) {
    list = list.filter(b => {
      const nm = String(b.patientName || patientName(b.patientId) || '');
      const ph = String((patientById(b.patientId) || {}).phone || '');
      return arNameHit(q, nm) || arPhoneHit(q, ph);
    });
  }
  if (bf === 'waiting') list = list.filter(b => b.status === 'arrived' || b.status === 'inchair');
  list = list.sort((a, b) => q
    ? (b.date || '').localeCompare(a.date || '') || (a.time || '').localeCompare(b.time || '')
    : (a.time || '').localeCompare(b.time || ''));
  const counts = { booked: 0, arrived: 0, inchair: 0, done: 0, cancelled: 0, noShow: 0 };
  list.forEach(b => {
    if (b.status === 'cancelled' && b.cancelKind === 'noshow') counts.noShow++;
    else counts[b.status] = (counts[b.status] || 0) + 1;
  });
  return `
  <div class="page-head">
    <h1>الحجوزات</h1>
    <div class="spacer"></div>
    <button class="btn" data-act="newBooking">+ حجز جديد</button>
  </div>

  ${bf ? `<div class="filter-bar">
    <span class="chip">${bf === 'waiting' ? 'مستنيين الدكتور النهاردة' : 'حجوزات النهاردة'}</span>
    <button class="btn ghost sm" data-act="clearFilter">عرض كل الأيام</button>
  </div>` : ''}

  <div class="card">
    <div class="row wrap" style="gap:8px">
      <button class="btn ghost sm" data-act="bookDay" data-delta="-1">‹ اليوم السابق</button>
      <input type="text" id="bookDate" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="16/12/2026" value="${esc(dmy(date))}" data-act="bookDate" style="padding:8px 10px;border-radius:10px;border:1px solid var(--line);background:var(--surface-2);color:var(--text)">
      <button class="btn ghost sm" data-act="bookDay" data-delta="1">اليوم التالي ›</button>
      <button class="btn soft sm" data-act="bookToday">النهاردة</button>
      <span class="right muted small">${fmtDate(date, { weekday: 'long', day: 'numeric', month: 'long' })}</span>
    </div>
    <label class="field" style="margin:10px 0 0"><span>بحث بالاسم أو رقم الموبايل</span>
      <input id="bookSearch" value="${esc(state.bookingQuery || '')}" placeholder="اسم المريض أو رقم الموبايل" data-act="bookSearch" autocomplete="off"></label>
    ${q ? `<div class="row wrap" style="gap:8px;margin-top:8px">
      <span class="chip">نتايج البحث في كل الأيام (${list.length})</span>
      <button class="btn ghost sm" data-act="bookSearchClear">مسح البحث</button></div>` : ''}
    <div class="row wrap" style="gap:6px;margin-top:10px">
      <span class="pill info">${counts.booked} محجوز</span>
      <span class="pill warn">${counts.arrived + counts.inchair} في الانتظار</span>
      <span class="pill ok">${counts.done} خلص</span>
      ${counts.noShow ? `<span class="pill danger">${counts.noShow} لم يحضر</span>` : ''}
      ${counts.cancelled ? `<span class="pill danger">${counts.cancelled} ملغي</span>` : ''}
    </div>
  </div>

  <div class="card">
    ${!list.length && q ? `<p class="muted small">مفيش حجز بالاسم أو الرقم ده.</p>` : ''}
    ${list.length ? `<div class="table-wrap"><table class="bookings-table">
      <thead><tr><th>الوقت</th><th>المريض</th><th class="col-svc">الخدمة</th><th class="col-price">السعر</th><th>الحالة</th><th></th></tr></thead>
      <tbody>${list.map(b => {
        const st = (b.status === 'cancelled' && b.cancelKind === 'noshow')
          ? { label: 'لم يحضر', cls: 'danger' } : (STATUS[b.status] || STATUS.booked);
        return `<tr>
          <td class="money" dir="ltr">${fmtTime(b.time)}</td>
          <td><div class="row" style="gap:6px;align-items:center;flex-wrap:nowrap"><div style="min-width:0"><b>${esc(b.patientName)}</b>${b.phone ? `<br><small class="muted" dir="ltr">${esc(b.phone)}</small>` : ''}${b.notes ? `<br><small class="muted">${esc(b.notes)}</small>` : ''}${rolledNote(b) ? `<br><small class="roll-note">${rolledNote(b)}</small>` : ''}</div>${waBtn(b.phone || (patientById(b.patientId) || {}).phone, bookingWaText(b), 'تذكير واتساب بالموعد')}</div></td>
          <td class="col-svc">${recItems(b).length ? recItemsHTML(b) : '—'}</td>
          <td class="col-price">${!can('accounts') ? '—' : `${b.price ? money(b.price) : '—'}${recDiscount(b) > 0 ? `<br><small class="muted">الخدمات ${money(recGross(b))}</small>` : ''}`}</td>
          <td><span class="pill ${st.cls}">${st.label}</span></td>
          <td class="actions">
            ${b.status === 'booked' ? `<button class="btn sm" data-act="checkin" data-id="${esc(b.id)}">وصل</button>` : ''}
            ${b.status === 'arrived' ? `<button class="btn sm" data-act="inchair" data-id="${esc(b.id)}">دخل</button>` : ''}
            ${b.status === 'inchair' ? `<button class="btn sm" data-act="checkoutBooking" data-id="${esc(b.id)}">خلص وحساب</button>` : ''}
            ${(b.status === 'booked' || b.status === 'arrived') ? `<button class="btn ghost sm" data-act="cancelBooking" data-id="${esc(b.id)}">إلغاء</button>` : ''}
            <button class="icon-btn" title="تعديل" data-act="editBooking" data-id="${esc(b.id)}">${icon('edit', 16)}</button>
            ${can('delete') ? `<span class="col-del"><button class="icon-btn" title="حذف" data-act="delBooking" data-id="${esc(b.id)}">${icon('trash', 16)}</button></span>` : ''}
          </td></tr>`;
      }).join('')}</tbody></table></div>` : `<div class="empty"><span class="big">${icon('calendar', 34)}</span>مفيش حجوزات في اليوم ده.</div>`}
  </div>`;
}

/* ---------------------------- PATIENTS ---------------------------- */
function patientQuery() { return state.patientQuery || ''; }
function filteredPatients() {
  const q = patientQuery().trim();
  let list = db.patients.slice();
  if (q) list = list.filter(p => arNameHit(q, p.name) || arPhoneHit(q, p.phone));
  return list.sort((a, b) => (a.name || '').localeCompare(b.name || '', 'ar'));
}

function viewPatients() {
  const list = filteredPatients();
  return `
  <div class="page-head">
    <h1>المرضى</h1><span class="pill info">${db.patients.length} مريض</span>
    <div class="spacer"></div>
    <button class="btn" data-act="newPatient">+ مريض جديد</button>
  </div>
  <div class="card">
    <label class="field" style="margin-bottom:10px"><span>بحث بالاسم أو الرقم</span>
      <input id="patientSearch" value="${esc(patientQuery())}" placeholder="اكتب اسم المريض أو رقم الموبايل" data-act="patientSearch" autocomplete="off"></label>
    ${list.length ? list.map(p => {
      const bal = patientBalance(p.id);
      const visits = patientVisits(p.id);
      // لو الدفعات نفسها ما نزلتش من السحابة، منكتبش رصيد — أحسن من إن مسدد يبان مديون
      // شيب الرصيد من حق «الحسابات» بس — من غيرها الخانة ماتتبنيش
      const chip = (!can('accounts') || !moneyReadReady()) ? '' : (bal > 0 ? `<span class="pill danger pat-chip">عليه ${money(bal)}</span>` : bal < 0 ? `<span class="pill ok pat-chip">له ${money(-bal)}</span>` : `<span class="pill pat-chip">مسدد</span>`);
      return `<div class="pat-row">
        <span class="avatar-lg pat-av">${esc(initials(p.name))}</span>
        <b class="pat-name">${esc(p.name)}</b>
        ${chip}
        <button class="btn ghost sm pat-open" data-act="openPatient" data-id="${esc(p.id)}">فتح</button>
        <small class="pat-meta">${p.phone ? `<span dir="ltr">${esc(p.phone)}</span> · ` : ''}${!collReady('visits') && !visits.length ? 'تاريخ الزيارات مش متاح على الجهاز ده' : visits.length + ' زيارة' + (visits[0] ? ' · آخر زيارة ' + dmy(visits[0].date) : '')}</small>
      </div>`;
    }).join('') : `<div class="empty"><span class="big">${icon('tooth', 34)}</span>مفيش مرضى ${patientQuery() ? 'بالاسم ده' : 'لسه'}.<br>
      <button class="btn soft sm" data-act="newPatient" style="margin-top:10px">ضيف مريض</button></div>`}
  </div>`;
}

const PATIENT_LINKS = ['bookings', 'visits', 'payments', 'discounts', 'prescriptions', 'followups'];

function patientFileCounts(pid) {
  const c = {};
  PATIENT_LINKS.forEach(k => { c[k] = db[k].filter(x => x.patientId === pid).length; });
  return c;
}

async function deletePatientFull(pid) {
  const p = patientById(pid);
  if (!p) return { ok: false, error: 'المريض مش موجود' };
  const ids = {};
  PATIENT_LINKS.forEach(k => { ids[k] = db[k].filter(x => x.patientId === pid).map(x => x.id); });
  const counts = patientFileCounts(pid);

  // 0) كل حذف بيتسجل في الأوت بوكس الأول: لو النت قطع أو السحابة رفضت في اللحظة دي،
  //    الحذف يفضل مستني ويتبعت لوحده — بدل ما الجهاز يقول «اتمسح» والسجلات ترجع مع المزامنة.
  const jobs = [];
  PATIENT_LINKS.forEach(k => ids[k].forEach(id => {
    jobs.push({ coll: k, id: id, tk: outboxPut('remove', k, id, null) });
  }));
  const pTk = outboxPut('remove', 'patients', pid, null);

  // 1) من الجهاز (والمخزن المحلي)
  PATIENT_LINKS.forEach(k => { db[k] = db[k].filter(x => x.patientId !== pid); });
  db.patients = db.patients.filter(x => x.id !== pid);
  saveDB(true);

  // 2) من السحابة — اللي ينجح بيتشال من الأوت بوكس، واللي يفشل بيفضل فيه للطبع
  let failed = 0, confirmed = 0;
  if (window.Cloud && Cloud.online && Cloud.removeAsync) {
    for (const j of jobs) {
      const ok = await Cloud.removeAsync(j.coll, j.id);
      if (ok) { outboxDrop(j.coll, j.id, j.tk); confirmed++; } else failed++;
    }
    const okP = await Cloud.removeAsync('patients', pid);
    if (okP) { outboxDrop('patients', pid, pTk); confirmed++; } else failed++;
  } else {
    failed = jobs.length + 1;   // مفيش سحابة دلوقتي — كله مستني في الأوت بوكس
  }
  return { ok: failed === 0, failed: failed, confirmed: confirmed, queued: outboxCount(),
           counts: counts, name: p.name };
}

// صلاحية الفلوس: أي حاجة مالية في التطبيق محتاجة «الحسابات»
function needAccounts() {
  if (can('accounts')) return true;
  toast('الفلوس مش متاحة لحسابك — دي صلاحية المدير');
  return false;
}

function viewPatient() {
  const p = patientById(state.param);
  if (!p) return `<div class="card empty">المريض مش موجود. <button class="btn soft sm" data-act="nav" data-route="patients">رجوع</button></div>`;
  const bal = patientBalance(p.id);
  const charges = patientCharges(p.id), paid = patientPaid(p.id);
  const discs = patientDiscounts(p.id), discTotal = patientDiscountTotal(p.id);
  const visits = patientVisits(p.id), pays = patientPayments(p.id), paysAll = patientPaymentsAll(p.id);
  const visitDiscs = visits.filter(v => recDiscount(v) > 0);
  const visitDiscTotal = Math.round(sum(visitDiscs, v => recDiscount(v)) * 100) / 100;
  const rxs = db.prescriptions.filter(r => r.patientId === p.id).sort((a, b) => b.date.localeCompare(a.date));
  const fus = db.followups.filter(f => f.patientId === p.id).sort((a, b) => b.date.localeCompare(a.date));
  const activeFus = fus.filter(f => !f.done && !f.cancelled).sort((a, b) => a.date.localeCompare(b.date));
  const tab = state.patientTab;
  const canMoney = can('accounts');   // المساعد من غير «الحسابات» ميشوفش ولا يلمس أي مبلغ

  // الزيارة الحالية = الأحدث. القديم المتسدد مابيظهرش، والباقي منه بيتحمل لوحده.
  const curVisit = visits.slice().sort(function (a, b) {
    const d = String(b.date || '').localeCompare(String(a.date || ''));
    return d !== 0 ? d : String(b.createdAt || '').localeCompare(String(a.createdAt || ''));
  })[0] || null;
  const curNet = curVisit ? Math.round((recGross(curVisit) - recDiscount(curVisit)) * 100) / 100 : 0;
  const curDisc = curVisit ? recDiscount(curVisit) : 0;
  const olderNet = Math.round((charges - curNet) * 100) / 100;
  // المدفوع بيتحسب على الأقدم الأول، والباقي منه هو «متأخر من قبل»
  const carried = Math.max(0, Math.min(bal, Math.round((olderNet - paid) * 100) / 100));

  return `
  <div class="page-head">
    <button class="btn ghost sm" data-act="nav" data-route="patients">‹ المرضى</button>
    <h1 style="margin:0">${esc(p.name)}</h1>
    <div class="spacer"></div>
    ${waBtn(p.phone, 'أهلاً ' + p.name + '، معاك عيادة ' + db.clinic.name, 'واتساب')}
    ${canMoney ? `<button class="btn ghost sm" data-act="editMoney" data-id="${esc(p.id)}">${(currentUser() || {}).role === 'admin' ? 'تعديل الفلوس' : 'أرقام الحساب'}</button>` : ''}
    <button class="btn ghost sm" data-act="editPatient" data-id="${esc(p.id)}">تعديل البيانات</button>
    ${can('delete') ? `<button class="btn danger sm" data-act="delPatient" data-id="${esc(p.id)}">مسح الملف بالكامل</button>` : ''}
  </div>

  ${canMoney ? `<div class="grid stats3">
    <div class="stat"><div class="lbl">خدمات الزيارة الحالية</div><div class="val">${money(curNet)}</div><div class="hint">${curVisit ? fmtDM(curVisit.date) : 'مفيش زيارة'}${curDisc > 0 ? ' · خصم ' + money(curDisc) : ''}</div></div>
    <div class="stat ${carried > 0.001 ? 'warn' : 'ok'}"><div class="lbl">متأخر من قبل</div><div class="val">${carried > 0.001 ? money(carried) : 'مفيش'}</div><div class="hint">${carried > 0.001 ? 'باقي من زيارات قديمة' : 'القديم كله متسدد'}</div></div>
    <div class="stat ${bal > 0 ? 'danger' : ''}"><div class="lbl">${bal >= 0 ? 'المتبقي عليه' : 'رصيد له'}</div><div class="val ${bal > 0.001 ? 'due-text' : ''}">${money(Math.abs(bal))}</div><div class="hint">${bal > 0 ? 'مطلوب تحصيله' : 'مسدد'}</div></div>
  </div>` : ''}

  <div class="card" style="margin-top:14px">
    ${visits.length === 0 ? `<button class="btn big-first" data-act="addVisit" data-id="${esc(p.id)}">+ زيارة / خدمة</button>
    <p class="hint" style="margin:6px 0 10px">أول حاجة تسجلها للمريض ده: الخدمة اللي اتعملت وسعرها. الدفع والخصم والمتابعة بعدها.</p>` : ''}
    <div class="row wrap" style="gap:8px">
      ${visits.length === 0 ? '' : `<button class="btn" data-act="addVisit" data-id="${esc(p.id)}">+ زيارة / خدمة</button>`}
      ${canMoney ? `<button class="btn soft" data-act="addPayment" data-id="${esc(p.id)}">+ دفعة</button>
      ${(currentUser() || {}).role === 'admin' ? `<button class="btn soft" data-act="addDiscount" data-id="${esc(p.id)}">+ خصم</button>` : ''}
      <button class="btn ghost" data-act="editMoney" data-id="${esc(p.id)}">${(currentUser() || {}).role === 'admin' ? 'تعديل الفلوس' : 'أرقام الحساب'}</button>` : ''}
      <button class="btn ghost" data-act="addFollowup" data-id="${esc(p.id)}">+ متابعة</button>
      <button class="btn ghost" data-act="newPrescriptionFor" data-id="${esc(p.id)}">+ روشتة</button>
    </div>
    ${p.address ? `<p class="small muted" style="margin-top:10px">📍 العنوان: ${esc(p.address)}</p>` : ''}
    ${p.notes ? `<p class="small muted" style="margin-top:${p.address ? '4px' : '10px'}">📝 ${esc(p.notes)}</p>` : ''}
  </div>

  ${(() => {
    if (!canMoney) return '';   // كشف الحساب فيه أرقام فلوس — للمدير بس
    const led = patientLedger(p.id);
    if (!led.length) return '';
    const shown = led.slice(-15);
    return `<div class="card" style="margin-top:14px">
      <div class="row" style="justify-content:space-between;align-items:center">
        <h3 style="margin:0">كشف الحساب</h3>
        <span class="pill ${bal > 0.001 ? 'danger' : 'ok'}">${bal > 0.001 ? 'عليه ' + money(bal) : bal < -0.001 ? 'له ' + money(Math.abs(bal)) : 'مسدد'}</span>
      </div>
      <p class="hint">كل زيارة بتتضاف على حساب المريض، وكل دفعة بتتخصم منه. عمود «الرصيد بعدها» بيوريك فاضل كام بعد كل سطر — ولما يوصل صفر معناها مسدد.</p>
      <div class="led">
        <div class="led-head"><span>التاريخ</span><span>البيان</span><span>المبلغ</span><span>الرصيد بعدها</span></div>
        ${shown.map(r => {
          const b = Math.round((r.balance || 0) * 100) / 100;
          const balCls = b > 0.001 ? 'due-text' : 'ok-text';
          const balTxt = b > 0.001 ? money(b) : b < -0.001 ? money(Math.abs(b)) + ' له' : 'مسدد';
          const amt = money(Math.abs(r.amount || 0));
          return `<div class="led-row ${r.kind}">
          <span class="led-date">${dmy(r.date)}</span>
          <span class="led-lbl">${esc(r.label)}${r.discount > 0 ? `<small class="led-sub">الخدمات ${money(r.gross)} − خصم ${money(r.discount)}</small>` : ''}</span>
          <span class="led-amt">${amt}</span>
          <span class="led-bal ${balCls}">${balTxt}</span>
        </div>`; }).join('')}
      </div>
    </div>`;
  })()}

  <div class="card">
    <div class="seg" style="margin-bottom:12px">
      ${[['visits', 'الزيارات (' + visits.length + ')'], ['payments', 'المدفوعات (' + paysAll.length + ')'], ['discounts', 'الخصومات (' + (discs.length + visitDiscs.length) + ')'], ['followups', 'المتابعات (' + fus.length + ')'], ['rx', 'الروشتات (' + rxs.length + ')']]
        .filter(([k]) => canMoney || (k !== 'payments' && k !== 'discounts'))
        .map(([k, l]) => `<button class="${tab === k ? 'on' : ''}" data-act="patientTab" data-tab="${esc(k)}">${l}</button>`).join('')}
    </div>

    ${tab === 'visits' ? (visits.length ? `<div class="table-wrap"><table class="visits-table">
      <thead><tr><th>التاريخ</th><th>الخدمة</th>${canMoney ? '<th>السعر</th><th>اتدفع</th><th>الباقي</th>' : ''}<th>ملاحظات</th><th></th></tr></thead>
      <tbody>${visits.map(v => { const vp = visitPaid(v.id); const rest = Math.round(((Number(v.price) || 0) - vp) * 100) / 100; const vpPending = pendingForVisit(v.id); return `<tr>
        <td class="led-date">${dmy(v.date)}</td><td>${recItems(v).length ? recItemsHTML(v, { noPrice: !canMoney }) : '—'}</td>${canMoney ? `<td class="money">${money(v.price)}${recDiscount(v) > 0 ? `<br><small class="muted">الخدمات ${money(recGross(v))}</small>` : ''}</td>
        <td class="money ok-text">${vp ? money(vp) : (vpPending.length ? '<span class="pill warn">بانتظار التأكيد</span>' : '—')}</td>
        <td class="money ${rest > 0.001 ? 'due-text' : (rest < -0.001 ? 'ok-text' : (Number(v.price) > 0 || recDiscount(v) > 0 ? 'ok-text' : 'muted'))}">${rest > 0.001 ? money(rest) : (rest < -0.001 ? 'زايد ' + money(Math.round(-rest * 100) / 100) : (Number(v.price) > 0 ? 'مسدد' : (recDiscount(v) > 0 ? 'بالخصم' : 'مدفعش')))}</td>` : ''}
        <td class="small muted">${esc(v.notes || '')}</td>
        <td class="actions">${can('delete') ? `<button class="icon-btn" data-act="delVisit" data-id="${esc(v.id)}">${icon('trash', 15)}</button>` : ''}</td></tr>`; }).join('')}
      </tbody></table></div>` : (!collReady('visits') ? `<p class="muted small">${notSyncedMsg('زيارات')} تاريخ المريض موجود عند الدكتور، والجهاز ده مش بينزّله.</p>` : `<p class="muted small">مفيش زيارات مسجلة.</p>`)) : ''}

    ${tab === 'payments' ? (paysAll.length ? `<div class="table-wrap"><table class="dtab pay-table">
      <thead><tr><th>التاريخ</th><th>المبلغ</th><th>الحالة</th><th></th></tr></thead>
      <tbody>${paysAll.map(x => `<tr>
        <td>${dmy(x.date)}</td><td>${money(x.amount)}<br><small class="muted">${esc(x.method || 'كاش')}</small></td>
        <td>${isPendingPayment(x) ? '<span class="pill warn">مدفوع — بانتظار التأكيد</span>' : isRejectedPayment(x) ? '<span class="pill danger">مرفوض</span>' : '<span class="pill ok">مؤكد</span>'}
          ${x.by ? `<br><small class="muted">سجّلها ${esc(x.by)}</small>` : ''}${x.note ? `<br><small class="muted">${esc(x.note)}</small>` : ''}</td>
        <td class="actions">
          ${payEditable(x) ? `<button class="btn ghost sm" data-act="payEdit" data-id="${esc(x.id)}">تعديل</button>` : ''}
          ${can('delete') ? `<button class="icon-btn" data-act="delPayment" data-id="${esc(x.id)}">${icon('trash', 15)}</button>` : ''}
        </td></tr>`).join('')}
      </tbody></table></div>
      ${pendingPaymentsOf(p.id).length ? `<p class="hint" style="margin-top:8px"><span class="pill warn">بانتظار التأكيد</span> ${pendingPaymentsOf(p.id).length} دفعة بإجمالي ${money(patientPendingPaid(p.id))} — متسجلة ومحفوظة، ومش محسوبة في الرصيد ولا في حساب المريض لحد ما الدكتور يأكدها.</p>` : ''}` : (!collReady('payments') ? `<p class="muted small">${notSyncedMsg('مدفوعات')}</p>` : `<p class="muted small">مفيش مدفوعات مسجلة.</p>`)) : ''}

    ${tab === 'discounts' ? ((visitDiscs.length || discs.length) ? `
      ${visitDiscs.length ? `<div class="table-wrap" style="margin-bottom:14px"><table>
        <thead><tr><th>التاريخ</th><th>خصم على زيارة</th><th>الخدمة</th></tr></thead>
        <tbody>${visitDiscs.map(v => `<tr>
          <td>${dmy(v.date)}</td><td class="money warn-text">${money(recDiscount(v))}</td>
          <td class="small muted">${esc(recNames(v) || v.serviceName || '')}${recGross(v) > recDiscount(v) ? ` <span class="muted">· من ${money(recGross(v))}</span>` : ''}</td>
        </tr>`).join('')}
        </tbody></table></div>
        <p class="hint" style="margin-top:-4px">خصومات الزيارات ${money(visitDiscTotal)} — بتتخصم من سعر الزيارة نفسها، وبتظهر في كشف الحساب تحت الزيارة.</p>` : ''}
      ${discs.length ? `<div class="table-wrap"><table>
      <thead><tr><th>التاريخ</th><th>الخصم</th><th>ملاحظات</th><th></th></tr></thead>
      <tbody>${discs.map(x => `<tr>
        <td>${dmy(x.date)}</td><td class="money warn-text">${money(x.amount)}</td>
        <td class="small muted">${esc(x.note || '')}</td>
        <td class="actions">
          <button class="btn ghost sm" data-act="editDiscount" data-id="${esc(x.id)}" data-pid="${esc(p.id)}">تعديل</button>
          ${can('delete') ? `<button class="icon-btn" data-act="delDiscount" data-id="${esc(x.id)}">${icon('trash', 15)}</button>` : ''}
        </td></tr>`).join('')}
      </tbody></table></div>
      <p class="hint">إجمالي خصومات الملف ${money(discTotal)} — بتتخصم من اللي عليه وبتظهر في كشف الحساب بسطر لوحدها.</p>` : ''}`
      : (!collReady('discounts') ? `<p class="muted small">${notSyncedMsg('خصومات')}</p>` : `<p class="muted small">مفيش خصومات على الملف ده.</p>`)) : ''}

    ${tab === 'followups' ? (fus.length ? fus.map(f => `<div class="list-item list-row">
        <div class="who"><b>${dmy(f.date)}</b><small>${esc(f.note || 'متابعة')} · ${f.done ? 'حضر وقفلت' : f.cancelled ? 'اتلغت' : (isoOf(f.date) && isoOf(f.date) < todayISO() ? 'متأخرة' : 'مستنية')}${Number(f.missedCount) ? ' · غاب ' + Number(f.missedCount) + ' مرة' : ''}</small></div>
        <div class="row-acts"><span class="pill ${f.done ? 'ok' : f.cancelled ? '' : 'warn'}">${f.done ? 'خلصت' : f.cancelled ? 'ملغية' : 'مستنية'}</span></div>
      </div>`).join('') : `<p class="muted small">مفيش متابعات.</p>`) : ''}

    ${tab === 'rx' ? (rxs.length ? rxs.map(r => `<div class="list-item list-row">
        <div class="who"><b>${dmy(r.date)}</b><small>${rxItems(r).map(i => esc(i.name)).join(' · ') || 'روشتة ناقصة — افتحها واحفظها'}</small></div>
        <div class="row-acts">
          <button class="btn ghost sm" data-act="printRx" data-id="${esc(r.id)}">طباعة</button>
          <button class="btn ghost sm" data-act="openPrescription" data-id="${esc(r.id)}">فتح</button>
        </div>
      </div>`).join('') : `<p class="muted small">مفيش روشتات.</p>`) : ''}
  </div>

  ${activeFus.length ? `<div class="card" style="margin-top:14px" id="fuBottom">
    <h3>متابعة قائمة</h3>
    <p class="hint" style="margin-top:-2px">«حضر» بيقفل المتابعة ويحوّله للطابور، وبعد ما تخلص حدد ميعاده الجاي من شاشة الدفع. «لم يحضر» بيسجل الغياب، والميعاد بيفضل متأخر لحد ما تحدد ميعاد جديد. مفيش ترحيل تلقائي.</p>
    ${activeFus.map(f => fuCard(f, { noOpen: true, noWa: true })).join('')}
  </div>` : ''}`;
}

/* ---------------------------- ACCOUNTS ---------------------------- */
// كارت «مدفوعات بانتظار تأكيدك» — قرار الدكتور ٢/١/٢٠٢٧: مدخلات المساعدين بتتحفظ وبتبان،
// ومابتدخلش أي رصيد لحد ما الدكتور يأكدها. الدكتور بيأكد أو يعدّل أو يرفض من هنا.
// المساعد بيشوف فيه مدخلاته هو اللي مستنية، ويعدّلها، ومش بيشوف مدخلات غيره.
function pendingReviewCard() {
  const u = currentUser() || {};
  const boss = u.role === 'admin';
  const all = pendingPayments().sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || '')));
  const list = boss ? all : all.filter(payByMe);
  if (!list.length) return '';
  const total = Math.round(sum(list, p => Number(p.amount) || 0) * 100) / 100;
  return `<div class="card" style="margin-top:14px;border-color:var(--warn)" id="pendingReview">
    <div class="row"><h3 style="margin:0">${boss ? 'مدفوعات بانتظار تأكيدك' : 'مدفوعاتك بانتظار تأكيد الدكتور'} (${list.length})</h3>
      <span class="pill warn right">${money(total)}</span></div>
    <p class="hint" style="margin-top:6px">${boss
      ? 'مسجّلة من المساعدين ومحفوظة زي ما هي، ومش محسوبة في أي رصيد ولا في حساب أي مريض لحد ما تأكدها. تقدر تعدّل المبلغ قبل ما تأكد، أو ترفض.'
      : 'متسجلة ومحفوظة، ومش محسوبة في الرصيد لحد ما الدكتور يأكدها. تقدر تعدّل مدخلك طول ما هو مستني.'}</p>
    ${list.map(p => `<div class="list-item list-row" data-pay="${esc(p.id)}">
      <div class="who"><b>${esc(patientName(p.patientId))}</b>
        <small>${moneyTxt(Number(p.amount) || 0)} · ${esc(p.method || 'كاش')} · ${dmy(p.date)}${p.by ? ' · سجّلها ' + esc(p.by) : ''}</small></div>
      <div class="row-acts">
        ${boss ? `<button class="btn sm" data-act="payConfirm" data-id="${esc(p.id)}">تأكيد</button>` : ''}
        <button class="btn ghost sm" data-act="payEdit" data-id="${esc(p.id)}">تعديل</button>
        ${boss ? `<button class="btn ghost sm" data-act="payReject" data-id="${esc(p.id)}">رفض</button>` : ''}
      </div>
    </div>`).join('')}
  </div>`;
}

function viewAccounts() {
  const af = state.accFilter;
  const rows = db.patients.map(p => ({ p, bal: patientBalance(p.id), last: lastActivity(p.id) }))
    .filter(r => Math.abs(r.bal) > 0.001)
    .sort((a, b) => b.bal - a.bal);
  const totalDebt = rows.filter(r => r.bal > 0 && !inFollowup(r.p.id)).reduce((t, r) => t + r.bal, 0);
  const fuDebtors = rows.filter(r => r.bal > 0 && inFollowup(r.p.id)).length;
  const over = overdueList();
  const today = todayISO();

  return `
  <div class="page-head"><h1>الحسابات والمديونيات</h1><div class="spacer"></div>
    <button class="btn" data-act="newPaymentQuick">+ تسجيل دفعة</button></div>

  ${pendingReviewCard()}

  ${af === 'payments' ? `<div class="filter-bar">
    <span class="chip">مدفوعات النهاردة</span>
    <button class="btn ghost sm" data-act="clearFilter">عرض الكل</button>
  </div>
  <div class="card">
    <h3 style="margin-top:0">مدفوعات النهاردة (${realPayments().filter(p => p.date === today).length})</h3>
    ${realPayments().filter(p => p.date === today).length ? realPayments().filter(p => p.date === today)
      .sort((a, b) => String(b.createdAt || '').localeCompare(String(a.createdAt || '')))
      .map(p => `<div class="list-item list-row">
        <div class="who"><b>${esc(patientName(p.patientId))}</b><small>${esc(p.method || 'كاش')}${p.note ? ' · ' + esc(p.note) : ''}</small></div>
        <div class="row-acts"><span class="pill ok">${money(p.amount)}</span>
          ${can('delete') ? `<button class="icon-btn" data-act="delPayment" data-id="${esc(p.id)}" aria-label="احذف الدفعة">${icon('trash', 15)}</button>` : ''}</div>
      </div>`).join('') : '<p class="muted small">مفيش مدفوعات النهاردة.</p>'}
    <p class="small" style="margin-top:10px">إجمالي النهاردة: <b>${money(sum(realPayments().filter(p => p.date === today), p => p.amount))}</b></p>
  </div>` : ''}

  <div class="grid stats3">
    <div class="stat danger"><div class="lbl">إجمالي المديونيات</div><div class="val">${money(totalDebt)}</div><div class="hint">${rows.filter(r => r.bal > 0 && !inFollowup(r.p.id)).length} مريض عليه فلوس${fuDebtors ? ` · ${fuDebtors} في المتابعة` : ''}</div></div>
    <div class="stat warn"><div class="lbl">متأخرين ${num(db.settings.overdueDays) || 7} يوم+</div><div class="val">${over.length}</div><div class="hint">محتاجين تنبيه</div></div>
    <div class="stat ok"><div class="lbl">محصّل الشهر ده</div><div class="val">${money(sum(realPayments().filter(p => String(p.date || '').slice(0, 7) === today.slice(0, 7)), p => p.amount))}</div><div class="hint">${realPayments().filter(p => String(p.date || '').slice(0, 7) === today.slice(0, 7)).length} دفعة</div></div>
  </div>

  ${over.length ? `<div class="card" style="margin-top:14px;border-color:var(--danger)">
    <h3>${icon('alert', 18)} تنبيه المتأخرين</h3>
    <p class="small muted">دي مديونيات عدّى عليها ${num(db.settings.overdueDays) || 7} يوم من غير سداد. التنبيه بيتكرر كل ${num(db.settings.overdueDays) || 7} يوم لحد السداد.</p>
    ${over.map(o => `<div class="list-item acc-item">
      <span class="avatar-lg">${esc(initials(o.patient.name))}</span>
      <div class="who"><b>${esc(o.patient.name)}</b><small><span class="due-text">عليه ${money(o.balance)}</span> · ${o.since && o.closed && o.since === o.closed ? 'قفل المتابعة ' + dmy(o.closed) : 'آخر حركة ' + (o.last ? dmy(o.last) : '—')} · متأخر ${o.days} يوم</small></div>
      <div class="acc-actions">
        ${waBtn(o.patient.phone, 'أهلاً ' + o.patient.name + '، تذكير من ' + db.clinic.name + ': فيه مبلغ ' + o.balance + ' ج.م متبقي. لو حابب تحجز أو تسدد كلمنا. شكراً 🙏', 'تذكير واتساب')}
        <button class="btn sm" data-act="addPayment" data-id="${esc(o.patient.id)}">سداد</button>
      </div>
    </div>`).join('')}
  </div>` : ''}

  <div class="card" style="margin-top:14px">
    <h3>كل الأرصدة</h3>
    ${rows.length ? `<div class="table-wrap"><table class="balances-table">
      <thead><tr><th>المريض</th><th>المطلوب</th><th>آخر حركة</th><th></th></tr></thead>
      <tbody>${rows.map(r => `<tr>
        <td><b>${esc(r.p.name)}</b>${r.p.phone ? `<br><small class="muted" dir="ltr">${esc(r.p.phone)}</small>` : ''}</td>
        <td>${r.bal > 0 ? `<span class="pill danger">${money(r.bal)}</span>${inFollowup(r.p.id) ? `<br><small class="muted">بيتابع — مش مديونية</small>` : ''}` : `<span class="pill ok">له ${money(-r.bal)}</span>`}</td>
        <td class="small muted">${r.last ? dmy(r.last) : '—'}</td>
        <td class="actions">
          ${waBtn(r.p.phone, 'أهلاً ' + r.p.name + '، تذكير من ' + db.clinic.name + ': فيه مبلغ ' + Math.round(r.bal) + ' ج.م متبقي. لو حابب تحجز أو تسدد كلمنا. شكراً 🙏', 'تذكير واتساب')}
          <button class="btn sm" data-act="addPayment" data-id="${esc(r.p.id)}">دفعة</button>
          <button class="btn ghost sm" data-act="openPatient" data-id="${esc(r.p.id)}">ملف</button>
        </td></tr>`).join('')}</tbody></table></div>`
      : `<div class="empty"><span class="big">${icon('check', 34)}</span>مفيش أرصدة مفتوحة. كل المرضى مسددين.</div>`}
  </div>`;
}

/* ---------------------------- EXPENSES ---------------------------- */
const EXPENSE_CATS = ['خامات ومستلزمات', 'رواتب', 'إيجار', 'كهربا ومياه', 'صيانة أجهزة', 'إنترنت وتليفون', 'مواصلات', 'أخرى'];
// الأنواع اللي هو بيضيفها بنفسه (محفوظة مع بيانات العيادة وبتتزامن)
function customExpenseCats() { return (db.clinic && Array.isArray(db.clinic.expenseCats)) ? db.clinic.expenseCats.filter(Boolean) : []; }
function expenseCats() {
  const custom = customExpenseCats().filter(function (c) { return EXPENSE_CATS.indexOf(c) < 0; });
  return EXPENSE_CATS.concat(custom);
}
function viewExpenses() {
  const m = state.expenseMonth;
  const list = db.expenses.filter(e => e.date.slice(0, 7) === m).sort((a, b) => b.date.localeCompare(a.date));
  const total = sum(list, e => e.amount);
  const byCat = {};
  list.forEach(e => { byCat[e.category || 'أخرى'] = (byCat[e.category || 'أخرى'] || 0) + num(e.amount); });
  const cats = Object.entries(byCat).sort((a, b) => b[1] - a[1]);
  return `
  <div class="page-head"><h1>المصروفات</h1><div class="spacer"></div>
    <button class="btn" data-act="newExpense">+ مصروف جديد</button></div>
  <div class="card">
    <div class="row wrap" style="gap:8px">
      <label class="field" style="margin:0"><span>الشهر</span>
        <input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="12/2026" value="${esc(myOf(m))}" data-act="expenseMonth" style="padding:8px 10px;border-radius:10px;border:1px solid var(--line);background:var(--surface-2);color:var(--text);width:110px"></label>
      ${can('accounts') ? `<div class="right stat" style="padding:8px 14px"><div class="lbl">إجمالي الشهر</div><div class="val" style="font-size:1.15rem">${money(total)}</div></div>` : ''}
    </div>
  </div>
  <div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">أنواع المصروفات</h3>
      <button class="btn soft sm right" data-act="newExpenseCat">${icon('plus', 15)} نوع</button></div>
    <div class="wrap" style="gap:6px;margin-top:10px">
      ${expenseCats().map(c => {
        const custom = EXPENSE_CATS.indexOf(c) < 0;
        return `<span class="pill ${custom ? 'info' : ''}" style="font:inherit">${esc(c)}${custom
          ? ` <button class="icon-btn" style="padding:0;vertical-align:middle" data-act="delExpenseCat" data-name="${esc(c)}" title="شيل النوع">×</button>` : ''}</span>`;
      }).join('')}
    </div>
    <p class="hint" style="margin-top:8px">دوس "+ نوع" تضيف نوع من عندك، ويفضل محفوظ. الأنواع اللي ضفتها بس هي اللي بتنشال.</p>
  </div>

  <div class="grid k2" style="margin-top:14px">
    ${!can('accounts') ? '' : `<div class="card">
      <h3>حسب النوع</h3>
      ${cats.length ? cats.map(([c, v]) => `<div class="row" style="margin-top:8px">
        <span class="small" style="flex:1">${esc(c)}</span>${can('accounts') ? `<span class="small money">${money(v)}</span>` : ''}</div>
        ${can('accounts') ? `<div style="height:6px;background:var(--surface-2);border-radius:99px;overflow:hidden;margin-top:4px">
          <div style="height:100%;width:${total ? Math.round(v / total * 100) : 0}%;background:var(--accent)"></div></div>` : ''}`).join('')
      : `<p class="muted small">مفيش مصروفات الشهر ده.</p>`}
    </div>`}
    <div class="card">
      <h3>آخر المصروفات</h3>
      ${list.length ? list.slice(0, 12).map(e => `<div class="list-item list-row">
        <div class="who"><b>${esc(e.category || 'أخرى')}</b><small>${dmy(e.date)}${e.note ? ' · ' + esc(e.note) : ''}</small></div>
        ${can('accounts') ? `<span class="money">${money(e.amount)}</span>` : ''}
        ${can('expenses') ? `<button class="icon-btn" data-act="editExpense" data-id="${esc(e.id)}" title="تعديل المصروف" aria-label="تعديل المصروف">${icon('edit', 15)}</button>` : ''}
        ${can('delete') ? `<button class="icon-btn" data-act="delExpense" data-id="${esc(e.id)}">${icon('trash', 15)}</button>` : ''}
      </div>`).join('') : `<p class="muted small">مفيش مصروفات مسجلة.</p>`}
    </div>
  </div>`;
}

/* ---------------------------- PRESCRIPTIONS ---------------------------- */
// روشتة من غير items (مستند قديم، استيراد ناقص، أو كتابة من نسخة قديمة من التطبيق)
// مايوقفش الشاشة كلها: بنقراها مصفوفة فاضية وبنوريها «ناقصة» في القايمة،
// عشان صف واحد بايظ مايخفّيش باقي الروشتات ويخلي الدكتور يفتكر إنها اتمسحت.
function rxItems(r) { return Array.isArray(r && r.items) ? r.items.filter(it => it && it.name) : []; }
function rxMissing(r) { return rxItems(r).length === 0; }

function viewPrescriptions() {
  const list = db.prescriptions.slice().sort((a, b) => b.date.localeCompare(a.date));
  return `
  <div class="page-head"><h1>الروشتات</h1><div class="spacer"></div>
    <button class="btn" data-act="newPrescription">+ روشتة جديدة</button></div>
  <div class="card">
    ${list.length ? list.map(r => `<div class="list-item list-row">
      <span class="avatar-lg">💊</span>
      <div class="who"><b title="${esc(r.patientName)}">${esc(r.patientName)}</b><small>${dmy(r.date)} · ${rxMissing(r) ? '<b class="due-text">ناقصة — افتحها وضيف الدواء واحفظها</b>' : rxItems(r).length + ' دواء' + (rxItems(r)[0] ? ' · ' + esc(rxItems(r)[0].name) : '')}</small></div>
      <div class="row-acts">
        <button class="btn ghost sm" data-act="openPrescription" data-id="${esc(r.id)}">فتح</button>
        <button class="btn ghost sm" data-act="printRx" data-id="${esc(r.id)}">طباعة</button>
        ${can('delete') ? `<button class="icon-btn" data-act="delPrescription" data-id="${esc(r.id)}">${icon('trash', 15)}</button>` : ''}
      </div>
    </div>`).join('') : `<div class="empty"><span class="big">${icon('pill', 34)}</span>مفيش روشتات لسه.</div>`}
  </div>`;
}

function viewPrescription() {
  const isNew = !state.param || state.param === 'new';
  const rx = isNew ? { id: null, patientId: state.patientId || '', patientName: '', date: todayISO(), items: [{ name: '', dose: '' }], notes: '' } : db.prescriptions.find(r => r.id === state.param);
  if (!rx) return `<div class="card empty">الروشتة مش موجودة.</div>`;
  const patients = db.patients.slice().sort((a, b) => (a.name || '').localeCompare(b.name || '', 'ar'));
  return `
  <div class="page-head">
    <button class="btn ghost sm" data-act="nav" data-route="prescriptions">‹ الروشتات</button>
    <h1 style="margin:0">${isNew ? 'روشتة جديدة' : 'روشتة ' + esc(rx.patientName)}</h1>
  </div>
  <form class="card" data-form="rx" data-id="${rx.id || ''}">
    <div class="field-row">
      <label class="field"><span>المريض</span>
        ${patientPickerHTML(rx.patientId || '', { placeholder: 'اكتب اسم المريض أو رقم تليفونه' })}</label>
      <label class="field"><span>التاريخ</span>
        <input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="16/12/2026" value="${esc(dmy(rx.date))}" data-act="dateText" required>
        <input type="hidden" name="date" value="${esc(rx.date)}"></label>
    </div>

    <div class="row" style="margin-bottom:6px"><b class="small">الأدوية</b>
      <button type="button" class="btn ghost sm right" data-act="rxAddItem">+ دواء</button></div>
    <div id="rxItems">
      ${(rxItems(rx).length ? rxItems(rx) : [{ name: '', dose: '' }]).map(it => rxItemRow(it)).join('')}
    </div>
    <label class="field" style="margin-top:12px"><span>ملاحظات / تعليمات</span>
      <textarea name="notes" placeholder="مثال: المضاد الحيوي بعد الأكل">${esc(rx.notes || '')}</textarea></label>

    <div class="row wrap" style="gap:8px;margin-top:6px">
      <button class="btn" type="submit">حفظ الروشتة</button>
      ${!isNew ? `<button class="btn ghost" type="button" data-act="printRx" data-id="${esc(rx.id)}">${icon('print', 16)} طباعة</button>
      <button class="btn" type="button" data-act="rxImage" data-id="${esc(rx.id)}">${waIcon(16)} روشتة على صورة واتساب</button>
      <button class="btn ghost" type="button" data-act="waRx" data-id="${esc(rx.id)}">نص واتساب</button>` : ''}
    </div>
    <p class="hint" style="margin-top:8px">«روشتة على صورة» بتطلع على ورقة العيادة الحقيقية مكتوب عليها اسم المريض والتاريخ والأدوية، وبتفتحلك شات المريض على واتساب — الصورة بتكون اتحفظت على تليفونك، تدوس + وترفقها.</p>
  </form>`;
}
function rxItemRow(it) {
  return `<div class="row rx-item" style="gap:8px;margin-bottom:8px">
    <div class="combo drug-combo" style="flex:1 1 100%;min-width:0">
      <input name="drug" class="drug-input" autocomplete="off" value="${esc(it.name || '')}" placeholder="اسم الدواء" style="width:100%;padding:10px;border-radius:10px;border:1px solid var(--line);background:var(--surface-2);color:var(--text)">
      <div class="combo-list" hidden></div>
    </div>
    <input name="dose" value="${esc(it.dose || '')}" placeholder="الجرعة (مثال: قرص كل 8 ساعات)" style="flex:3;padding:10px;border-radius:10px;border:1px solid var(--line);background:var(--surface-2);color:var(--text)">
    <button type="button" class="btn ghost sm rx-del" data-act="rxDelItem" title="مسح الدواء من الروشتة" aria-label="مسح الدواء من الروشتة">${icon('trash', 15)} مسح</button>
  </div>`;
}

function printRx(rxId) {
  const rx = db.prescriptions.find(r => r.id === rxId);
  if (!rx) return toast('الروشتة مش موجودة');
  // الحارس ده ليه معنى تاني بعد ما الطباعة بقت على ورقة العيادة: rx-canvas بيرسم ورقة
  // فاضية لو الروشتة ملهاش أدوية، فبنمنع طباعة ورقة فاضية بدل ما نمنع كسر جدول.
  if (rxMissing(rx)) return toast('الروشتة ناقصة — افتحها وضيف الدواء واحفظها');
  const p = patientById(rx.patientId) || { name: rx.patientName };
  // نفس الورقة اللي «روشتة على صورة واتساب» بيبعتها: ورقة العيادة الحقيقية من rx-canvas،
  // مقسومة على صفحات بنفس قاعدة التقسيم اللي في rx-canvas (7 أدوية في الصفحة) —
  // يعني نفس عدد صفحات التطبيق، ومفيش ورقتين مختلفين لنفس الروشتة.
  if (!window.RxCanvas || !RxCanvas.renderPages) { printRxTable(rx); return; }
  const area = $('#printArea');
  toast('بيجهّز الروشتة للطباعة…');
  RxCanvas.renderPages(rx, p).then(function (canvases) {
    // الصفحات بتتحط كعناصر <img> جوه DOM، مش كنص HTML
    const sheet = h('div', { class: 'rx-sheet' });
    (canvases || []).forEach(function (cv) {
      const img = document.createElement('img');
      img.alt = '';
      img.src = cv.toDataURL('image/jpeg', 0.93);
      sheet.appendChild(h('div', { class: 'rx-sheet-page' }, [img]));
    });
    area.textContent = '';
    area.appendChild(sheet);
    area.setAttribute('aria-hidden', 'false');
    // لحظة عشان الصور تتمسك قبل ما نطبع
    setTimeout(function () { try { window.print(); } catch (e) {} }, 120);
  }).catch(function (e) {
    logErr('طباعة', 'روشتة: ' + ((e && e.message) || e));
    toast('مش قادر أجهّز الروشتة للطباعة');
  });
}

// الاحتياطي: لو rx-canvas مش موجود (نسخة قديمة في الكاش) بنطبع الجدول القديم
function printRxTable(rx) {
  const c = db.clinic;
  const area = $('#printArea');
  area.innerHTML = `
  <div class="rx">
    <div class="rx-head">
      <div>
        <h2>${esc(c.name)}</h2>
        <div style="font-size:.8rem;color:#555">${esc(c.subtitle || 'عيادة أسنان')}</div>
      </div>
      <div class="cl">
        ${esc(c.address || '')}<br>
        ت: <span dir="ltr">${esc(c.phone || '')}</span><br>
        ${esc(c.hours || '')}
      </div>
    </div>
    <div class="rx-meta">
      <div><b>المريض:</b> ${esc(rx.patientName)}</div>
      <div><b>التاريخ:</b> <span dir="ltr">${rx.date.split('-').reverse().join('/')}</span></div>
    </div>
    <table>
      <thead><tr><th style="width:36px">#</th><th>الدواء</th><th>الجرعة</th></tr></thead>
      <tbody>${rxItems(rx).map((it, i) => `<tr><td>${i + 1}</td><td>${esc(it.name)}</td><td>${esc(it.dose || '')}</td></tr>`).join('')}</tbody>
    </table>
    ${rx.notes ? `<p style="margin-top:12px;font-size:.9rem"><b>ملاحظات:</b> ${esc(rx.notes)}</p>` : ''}
    <div class="rx-foot">
      <div>${esc(c.name)}</div>
      <div class="rx-sign">التوقيع</div>
    </div>
  </div>`;
  area.setAttribute('aria-hidden', 'false');
  setTimeout(() => { window.print(); }, 60);
}

function rxText(rx) {
  const c = db.clinic;
  return 'روشتة ' + c.name + '\n' +
    'المريض: ' + rx.patientName + '\n' +
    'التاريخ: ' + rx.date.split('-').reverse().join('/') + '\n' +
    '— — — — —\n' +
    rxItems(rx).map((it, i) => (i + 1) + '. ' + it.name + (it.dose ? ' — ' + it.dose : '')).join('\n') +
    (rx.notes ? '\n\nملاحظات: ' + rx.notes : '') +
    '\n\n' + (c.phone ? 'ت: ' + c.phone : '');
}

/* ---------------------------- REPORTS ---------------------------- */
function reportRange() {
  const today = todayISO();
  switch (state.reportPeriod) {
    case 'today': return { from: today, to: today, label: 'النهاردة' };
    case 'week': return { from: addDays(today, -6), to: today, label: 'آخر 7 أيام' };
    // **«شهر» بقى الشهر اللي الدكتور بيختاره** (طلبه ١/١ ١٢:٠٧ ص: «عاوز اقدر اغير
    // السنه من هنا من الشهر»). الشهر الحالي زي ما كان (من أوله للنهاردة)؛ وأي شهر
    // قبله بيتقفل على آخر يوم فيه، فالأرقام كلها بتمشي ورا الاختيار مش الرسمة بس.
    case 'month': {
      const key = clampMonthKey(state.reportMonthEnd);
      const nowKey = today.slice(0, 7);
      if (key === nowKey) return { from: today.slice(0, 8) + '01', to: today, label: monthKeyLabel(key) };
      const lastDay = new Date(Number(key.slice(0, 4)), Number(key.slice(5, 7)), 0).getDate();
      return { from: key + '-01', to: key + '-' + String(lastDay).padStart(2, '0'), label: monthKeyLabel(key) };
    }
    default: return { from: state.reportFrom, to: state.reportTo, label: 'فترة مخصصة' };
  }
}

// المرضى اللي دخلوا الكرسي وخلصوا جلستهم فعلًا في الفترة:
// زيارة مسجلة، أو متابعة اتعلّمت «حضر» في اليوم ده، أو حساب اتقفل بخصم في اليوم ده.
// الحجز لوحده أو ميعاد لسه مجاش مش بيتحسبوا.
function periodActivity(from, to) {
  const map = {};
  const bump = function (pid, kind, amt) {
    if (!pid) return;
    // صف مالوش مريض (اتمسح) مش بيدخل التقارير — الأرقام تتحسب من اللي موجود فعلًا
    if (!patientById(pid)) return;
    if (!map[pid]) map[pid] = { pid: pid, visits: 0, disc: 0, followups: 0, pays: 0, paid: 0 };
    const o = map[pid];
    if (kind === 'visit') o.visits++;
    else if (kind === 'discount') o.disc += Number(amt) || 0;
    else if (kind === 'followup') o.followups++;
  };
  db.visits.forEach(v => { if (v.date >= from && v.date <= to) bump(v.patientId, 'visit'); });
  (db.discounts || []).forEach(d => { if (d.date >= from && d.date <= to) bump(d.patientId, 'discount', d.amount); });
  db.followups.forEach(f => {
    const at = String(f.lastActionAt || '').slice(0, 10);
    if (f.lastAction === 'attended' && at && at >= from && at <= to) bump(f.patientId, 'followup');
  });
  // الدفعات مش بتضيف ناس للقايمة، بس بتقول كل واحد دفع كام
  const pays = {};
  realPayments().forEach(p => {
    if (p.date < from || p.date > to) return;
    if (!pays[p.patientId]) pays[p.patientId] = { n: 0, sum: 0 };
    pays[p.patientId].n++; pays[p.patientId].sum += Number(p.amount) || 0;
  });
  Object.keys(map).forEach(pid => {
    if (pays[pid]) { map[pid].pays = pays[pid].n; map[pid].paid = pays[pid].sum; }
  });
  return Object.keys(map).map(k => map[k]);
}
// سطر صغير يقول المريض عمل إيه في الفترة
function activityLabel(x) {
  const out = [];
  if (x.visits) out.push(x.visits === 1 ? 'زيارة' : x.visits + ' زيارات');
  if (!x.visits && x.followups) out.push('متابعة');
  if (x.disc) out.push('خصم ' + plainMoney(x.disc) + ' ج.م');
  if (x.pays) out.push('دفعة ' + plainMoney(x.paid) + ' ج.م');
  return out.slice(0, 2).join(' · ');
}

function viewReports() {
  // التقارير كلها مبالغ: من غير «الحسابات» الصفحة ماتتبنيش أصلاً (مش إخفاء بـCSS)
  if (!can('accounts')) return `<div class="card empty">التقارير فيها مبالغ — دي صلاحية «الحسابات». <button class="btn soft sm" data-act="nav" data-route="dashboard">رجوع</button></div>`;
  const { from, to, label } = reportRange();
  const inRange = (d) => d >= from && d <= to;
  const known = (pid) => !!patientById(pid);
  const visits = db.visits.filter(v => inRange(v.date) && known(v.patientId));
  const payments = realPayments().filter(p => inRange(p.date) && known(p.patientId));
  const expenses = db.expenses.filter(e => inRange(e.date));
  const servicesTotal = sum(visits, v => v.price);
  const collected = sum(payments, p => p.amount);
  const expTotal = sum(expenses, e => e.amount);
  const netCash = collected - expTotal;
  const payRows = payments.slice().sort((a, b) => b.date.localeCompare(a.date));
  const payShown = state.repPayAll ? payRows : payRows.slice(0, 8);

  const days = [];
  for (let d = from; d <= to; d = addDays(d, 1)) { days.push(d); if (days.length > 62) break; }
  // الشارت بيرسم أول ٦٣ يوم في الفترة بس، والإجماليات فوق بتغطي الفترة كلها —
  // لازم يتقال ده تحت الشارت، وإلا الرسم يبان كأنه الفترة كلها.
  const chartClipped = days.length === 63 && addDays(days[days.length - 1], 1) <= to;
  const revSeries = days.map(d => sum(payments.filter(p => p.date === d), p => p.amount));
  const expSeries = days.map(d => sum(expenses.filter(e => e.date === d), e => e.amount));

  // «مريض مختلف» بيعدّ من نفس مصدر «مرضى اليوم» بالظبط (زيارة أو خصم أو متابعة حضرها)،
  // عشان الرقم اللي في الكارت يطابق القايمة اللي تحته — قبل كده الكارت كان بيعدّ زيارات بس.
  const patientsIn = {};
  periodActivity(from, to).forEach(function (x) { patientsIn[x.pid] = 1; });

  // الشهر الحالي والتاريخ النهاردة (مش الفترة المختارة)
  const nowISO = todayISO();
  const monthStart = nowISO.slice(0, 8) + '01';
  const monthVisits = db.visits.filter(v => v.date >= monthStart && v.date <= nowISO);
  const monthPatientCount = periodActivity(monthStart, nowISO).length;
  const todayVisits = db.visits.filter(v => v.date === nowISO);
  // كل اللي كانوا في العيادة النهاردة — زيارة أو دفعة أو حجز وصل أو متابعة، كل واحد مرة واحدة
  const todayPatientsArr = periodActivity(nowISO, nowISO)
    .sort((x, y) => patientName(x.pid).localeCompare(patientName(y.pid), 'ar'));
  const todayPays = realPayments().filter(p => p.date === nowISO);
  const todayPayers = {};
  todayPays.forEach(p => {
    const k = p.patientId;
    if (!todayPayers[k]) todayPayers[k] = { pid: k, total: 0, count: 0 };
    todayPayers[k].total += Number(p.amount) || 0;
    todayPayers[k].count += 1;
  });
  const todayPayersArr = Object.keys(todayPayers).map(k => todayPayers[k]).sort((x, y) => y.total - x.total);
  const todayPaidTotal = todayPayersArr.reduce((t, x) => t + x.total, 0);
  const monthName = fmtDate(monthStart, { month: 'long' });
  // الشهر اللي الرسمة بتنتهي عنده، مقيّد بين أقدم شهر في الداتا والشهر الحالي
  const mEndKey = clampMonthKey(state.reportMonthEnd);
  const months = monthlySeries(10, mEndKey);
  const periodAct = periodActivity(from, to);
  const periodPatients = periodAct.length;
  const isCustom = state.reportPeriod === 'custom';
  // اختصارات الفترة: تختار اليوم أو الفترة بضغطة بدل ما تكتب التاريخ
  const tISO = todayISO();
  const quickOn = (k) => k === 'today' ? (from === tISO && to === tISO)
    : k === 'yesterday' ? (from === addDays(tISO, -1) && to === addDays(tISO, -1))
      : k === 'd7' ? (from === addDays(tISO, -6) && to === tISO)
        : (from === addDays(tISO, -29) && to === tISO);
  const dayCount = Math.max(1, Math.round((new Date(to + 'T00:00:00') - new Date(from + 'T00:00:00')) / 86400000) + 1);
  const visitsWord = (n) => n === 1 ? 'زيارة واحدة' : n === 2 ? 'زيارتين' : n <= 10 ? n + ' زيارات' : n + ' زيارة';
  const patientsWord = (n) => n === 1 ? 'مريض واحد' : n === 2 ? 'مريضين مختلفين' : n <= 10 ? n + ' مرضى مختلفين' : n + ' مريض مختلف';

  // مخصص: كل حاجة بالتفصيل — كل مريض باسمه، وكل دفعة، وكل مصروف
  const patientRows = periodAct.map(x => {
    const pid = x.pid;
    const pv = visits.filter(v => v.patientId === pid);
    const pp = payments.filter(p => p.patientId === pid);
    // v.price صافي أصلًا (الـcheckout بيحط السعر بعد الخصم)، فمفيش خصم زيارة يتخصم تاني.
    // اللي بيتخصم هنا خصومات الملف، وفي حدود الفترة بس.
    const pvDisc = sum(db.discounts.filter(d => d.patientId === pid && d.date >= from && d.date <= to),
      d => Number(d.amount) || 0);
    return {
      pid: pid, name: patientName(pid), visits: pv.length,
      services: sum(pv, v => v.price), paid: sum(pp, p => p.amount), disc: pvDisc,
      // الباقي = رصيد المريض الحالي على ملفه (نفس رقم صفحة الحسابات) —
      // مش حساب الفترة، لأن الخصومات القديمة متسجلة على زيارات برّه الفترة
      bal: Math.max(0, patientBalance(pid))
    };
  }).sort((a, b) => b.services - a.services || a.name.localeCompare(b.name, 'ar'));
  // إجمالي الباقي على كل مريض ظاهر في الجدول (رصيد الملف، مش حساب الفترة)
  const discTotal = sum(patientRows, r => r.disc);
  const balTotal = sum(patientRows, r => r.bal);
  // الفلوس اللي دخلت العيادة في الفترة، كل طريقة دفع لوحدها
  const pmMeta = { cash: { label: 'كاش', icon: 'money' }, insta: { label: 'إنستاباي', icon: 'card' }, wallet: { label: 'محافظ', icon: 'phone' }, bank: { label: 'تحويل بنكي', icon: 'bank' } };
  const pmTotals = {};
  payments.forEach(p => {
    const k = payMethodBucket(p.method);
    if (!pmTotals[k]) pmTotals[k] = { total: 0, count: 0 };
    pmTotals[k].total += Number(p.amount) || 0;
    pmTotals[k].count += 1;
  });
  const pmKeys = ['cash', 'insta', 'wallet'];
  Object.keys(pmTotals).forEach(k => { if (pmKeys.indexOf(k) < 0 && (k !== 'bank' || pmTotals.bank.count)) pmKeys.push(k); });
  const methodsCard = isCustom ? `<div class="card" style="margin-top:14px">
    <h3 style="margin:0">الفلوس اللي دخلت العيادة</h3>
    <p class="hint" style="margin:5px 0 0">كل طريقة دفع في سطر لوحدها. ده اللي اتحصّل فعلاً في الفترة — المديونيات اللي لسه ما اتدفعتش مش محسوبة هنا.</p>
    <div class="pm-list">
      ${pmKeys.map(k => {
        const t = pmTotals[k] || { total: 0, count: 0 };
        const meta = pmMeta[k] || { label: k.replace(/^other:/, ''), icon: 'wallet' };
        return `<div class="pm-row${t.total ? '' : ' zero'}">
          <span class="pm-ic">${icon(meta.icon, 18)}</span>
          <span class="pm-lbl">${esc(meta.label)}</span>
          <span class="pm-cnt">${payCount(t.count)}</span>
          <span class="pm-amt">${t.total ? money(t.total) : '0'}</span>
        </div>`;
      }).join('')}
      <div class="pm-row tot"><span class="pm-ic">${icon('receipt', 18)}</span><span class="pm-lbl">الإجمالي</span>
        <span class="pm-cnt">${payCount(payments.length)}</span><span class="pm-amt">${money(collected)}</span></div>
    </div>
  </div>` : '';

  const patientsCard = isCustom ? `<div class="card" style="margin-top:22px">
    <div class="row"><h3 style="margin:0">كل المرضى في الفترة (${patientRows.length})</h3>
      <span class="pill right">${money(servicesTotal)}</span></div>
    <p class="hint" style="margin:5px 0 0">كل مريض دخل في الفترة، الأعلى قيمة الأول. الأرقام بالجنيه، واضغط على أي سطر تفتح ملفه. عمود «الباقي» هو رصيد المريض الحالي على ملفه — نفس رقم صفحة الحسابات.</p>
    ${patientRows.length ? `<div class="table-wrap" style="margin-top:10px"><table class="dtab"><thead><tr>
        <th>المريض</th><th>زيارات</th><th>قيمة الخدمات</th><th>دفع</th><th>الباقي</th></tr></thead><tbody>
      ${patientRows.map(r => `<tr data-act="openPatient" data-id="${esc(r.pid)}" style="cursor:pointer">
        <td>${esc(r.name)}</td><td>${r.visits}</td><td>${plainMoney(r.services)}</td>
        <td>${plainMoney(r.paid)}</td><td class="${r.bal > 0.001 ? 'neg' : ''}">${plainMoney(r.bal)}</td></tr>`).join('')}
      <tr class="tot"><td>الإجمالي</td><td>${visits.length}</td><td>${plainMoney(servicesTotal)}</td><td>${plainMoney(collected)}</td><td class="${balTotal > 0.001 ? 'neg' : ''}">${plainMoney(balTotal)}</td></tr>
      </tbody></table></div>` : `<p class="muted small" style="margin-top:8px">مفيش مرضى في الفترة دي.</p>`}
  </div>` : '';

  const paymentsCustom = `<div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">كل المدفوعات (${payments.length})</h3>
      <span class="pill ok right">${money(collected)}</span></div>
    ${payments.length ? `<div class="table-wrap" style="margin-top:10px"><table class="dtab"><thead><tr>
        <th>المريض</th><th>المبلغ</th><th>التاريخ</th><th>ملاحظة</th></tr></thead><tbody>
      ${payRows.map(p => `<tr data-act="openPatient" data-id="${esc(p.patientId)}" style="cursor:pointer">
        <td>${esc(patientName(p.patientId))}</td><td>${plainMoney(p.amount)}</td>
        <td dir="ltr">${dmy(p.date)}</td><td class="muted small">${esc(p.note || p.method || '')}</td></tr>`).join('')}
      </tbody></table></div>` : `<p class="muted small">مفيش مدفوعات في الفترة دي.</p>`}
  </div>`;

  const expensesCustom = `<div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">كل المصروفات (${expenses.length})</h3>
      <span class="pill danger right">${money(expTotal)}</span></div>
    ${expenses.length ? `<div class="table-wrap" style="margin-top:10px"><table class="dtab"><thead><tr>
        <th>النوع</th><th>المبلغ</th><th>التاريخ</th><th>ملاحظة</th></tr></thead><tbody>
      ${expenses.slice().sort((a, b) => b.date.localeCompare(a.date)).map(e => `<tr>
        <td>${esc(e.category)}</td><td>${plainMoney(e.amount)}</td>
        <td dir="ltr">${dmy(e.date)}</td><td class="muted small">${esc(e.note || '')}</td></tr>`).join('')}
      </tbody></table></div>` : `<p class="muted small">مفيش مصروفات.</p>`}
  </div>`;

  // عدّاد المرضى: النهارده مفيش كارت (قايمة مرضى النهاردة بتغطيه)، الأسبوع عداد الأسبوع، الشهر عداد الشهر
  const cntN = state.reportPeriod === 'month' ? monthPatientCount : periodPatients;
  const cntVisits = state.reportPeriod === 'month' ? monthVisits.length : visits.length;
  const cntWhere = state.reportPeriod === 'month' ? `في ${esc(monthName)}`
    : state.reportPeriod === 'week' ? 'في آخر 7 أيام' : 'في الفترة المختارة';
  const counterCard = state.reportPeriod === 'today' ? '' : `<div class="card rep-month">
    <div class="rep-month-num">${cntN}</div>
    <div>
      <div class="rep-month-lbl">${patientsWord(cntN)} ${cntN === 1 ? 'دخل' : 'دخلوا'} العيادة ${cntWhere}</div>
      <div class="hint">${visitsWord(cntVisits)}${state.reportPeriod === 'month' ? ` من ${dmy(monthStart)} لحد النهاردة` : ''} · نفس المريض ممكن يتعدّ أكتر من مرة</div>
    </div>
  </div>`;

  const showTodayCards = state.reportPeriod === 'today';

  // ملخص الفترة: في مخصص بيطلع فوق على طول تحت التواريخ، وفي الباقي مكانه
  const summaryBlock = `<h3 style="margin:22px 0 0">ملخص الفترة</h3>
  <div class="grid stats4" style="margin-top:10px">
    <div class="stat"><div class="lbl">مريض مختلف</div><div class="val">${Object.keys(patientsIn).length}</div><div class="hint">${visitsWord(visits.length)}</div></div>
    <div class="stat"><div class="lbl">قيمة الخدمات</div><div class="val">${money(servicesTotal)}</div><div class="hint">إجمالي الأسعار</div></div>
    <div class="stat ok"><div class="lbl">المحصّل</div><div class="val">${money(collected)}</div><div class="hint">${payments.length} دفعة</div></div>
    <div class="stat"><div class="lbl">المصروفات</div><div class="val">${money(expTotal)}</div><div class="hint">${expenses.length} مصروف</div></div>
  </div>
  <div class="grid k2" style="margin-top:14px">
    <div class="stat ${netCash >= 0 ? 'ok' : 'danger'}"><div class="lbl">صافي الكاش</div><div class="val">${moneyNet(netCash)}</div><div class="hint">المحصّل − المصروفات</div></div>
  </div>`;

  return `
  <div class="page-head"><h1>التقارير</h1><div class="spacer"></div>
    <div class="seg">
      ${[['today', 'النهاردة'], ['week', 'أسبوع'], ['month', 'شهر'], ['custom', 'مخصص']].map(([k, l]) =>
        `<button class="${state.reportPeriod === k ? 'on' : ''}" data-act="reportPeriod" data-p="${esc(k)}">${l}</button>`).join('')}
    </div>
  </div>
  ${state.reportPeriod === 'month' ? `<div class="seg rep-month-row" style="margin-top:10px">
    <button data-act="reportMonth" data-d="-1">السابق</button>
    <select id="reportMonthSel" class="rep-month-sel" aria-label="الشهر والسنة">${monthOptions(mEndKey)}</select>
    <button data-act="reportMonth" data-d="1"${mEndKey < todayISO().slice(0, 7) ? '' : ' disabled'}>التالي</button>
  </div>` : ''}
  ${state.reportPeriod === 'custom' ? `<div class="card rep-custom" style="margin-bottom:12px">
    <div class="rep-presets">
      ${[['today', 'النهاردة'], ['yesterday', 'إمبارح'], ['d7', 'آخر 7 أيام'], ['d30', 'آخر 30 يوم']].map(([k, l]) =>
        `<button class="rep-preset ${quickOn(k) ? 'on' : ''}" data-act="repQuick" data-p="${esc(k)}">${l}</button>`).join('')}
    </div>
    <div class="rep-dates">
      <label class="field" style="margin:0"><span>من</span><input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="16/12/2026" value="${esc(dmy(state.reportFrom))}" data-act="reportFromTxt"></label>
      <label class="field" style="margin:0"><span>لـ</span><input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="16/12/2026" value="${esc(dmy(state.reportTo))}" data-act="reportToTxt"></label>
    </div>
    <div class="rep-chosen"><span class="rep-range"><span class="unit">من ${dmy(from)}</span><span class="unit">لـ ${dmy(to)}</span></span><span class="pill info">${dayCount === 1 ? 'يوم واحد' : dayCount === 2 ? 'يومين' : dayCount <= 10 ? dayCount + ' أيام' : dayCount + ' يوم'}</span></div>
    <p class="hint" style="margin:8px 0 0">التاريخ بالشكل: يوم/شهر/سنة — أو اختار من فوق على طول</p>
  </div>` : ''}
  ${state.reportPeriod === 'custom' ? '' : `<p class="rep-period"><span class="rep-period-lbl">${esc(label)}</span><span class="unit">من ${dmy(from)}</span><span class="unit">لـ ${dmy(to)}</span></p>`}

  ${isCustom ? summaryBlock : ''}
  ${isCustom ? `<div class="rep-pair">
    <div class="stat"><div class="lbl">${patientsWord(periodPatients)} ${periodPatients === 1 ? 'دخل' : 'دخلوا'} العيادة في الفترة</div><div class="val">${periodPatients}</div>
      <div class="hint">${visitsWord(visits.length)} · نفس المريض ممكن يتعدّ أكتر من مرة</div></div>
    <div class="stat"><div class="lbl">إجمالي المرضى المسجلين</div><div class="val">${db.patients.length}</div>
      <div class="hint">كل المرضى على النظام — مش مرتبط بالفترة</div></div>
  </div>` : counterCard}



  ${showTodayCards ? `<div class="card" style="margin-top:14px">
    <h3 style="margin:0">مرضى النهاردة (${todayPatientsArr.length})</h3>
    <p class="hint" style="margin:5px 0 0">اللي دخلوا الكرسي وخلصوا جلستهم النهاردة · ${todayVisits.length} زيارة</p>
    ${todayPatientsArr.length ? `<div class="rep-list">
      ${todayPatientsArr.map(x => `<button class="rep-row" data-act="openPatient" data-id="${esc(x.pid)}">
        <span class="rep-name">${esc(patientName(x.pid))}</span>
        <span class="rep-sub">${esc(activityLabel(x))}</span>
        <span class="rep-chev" dir="ltr">‹</span></button>`).join('')}
    </div>` : `<p class="muted small" style="margin-top:8px">محدش دخل النهاردة لسه.</p>`}
  </div>` : ''}

  ${showTodayCards ? `<div class="card" style="margin-top:14px">
    <div class="row"><h3 style="margin:0">اللي دفعوا النهاردة (${todayPayersArr.length})</h3>
      <span class="pill ok right">${money(todayPaidTotal)}</span></div>
    ${todayPayersArr.length ? `<div class="rep-list">
      ${todayPayersArr.map(x => `<button class="rep-row" data-act="openPatient" data-id="${esc(x.pid)}">
        <span class="rep-name">${esc(patientName(x.pid))}</span>
        ${x.count > 1 ? `<span class="rep-sub">${x.count} دفعات</span>` : ''}
        <span class="rep-amt">${money(x.total)}</span>
        <span class="rep-chev" dir="ltr">‹</span></button>`).join('')}
    </div>` : `<p class="muted small" style="margin-top:8px">مفيش مدفوعات النهاردة.</p>`}
  </div>` : ''}

  ${isCustom ? '' : summaryBlock}

  ${methodsCard}

  ${patientsCard}

  ${state.reportPeriod === 'today' ? '' : isCustom ? `<div class="card" style="margin-top:22px">
    <h3>حركة الفترة يوم بيوم</h3>
    <p class="hint" style="margin-top:-4px">تحصيل ومصروفات كل يوم من ${dmy(from)} لحد ${dmy(to)}.</p>
    ${barChart(days, revSeries, expSeries)}
    <div class="legend"><span><i style="background:var(--primary)"></i>تحصيل</span><span><i style="background:var(--accent)"></i>مصروفات</span></div>
    ${chartClipped ? `<p class="hint" style="margin-top:6px">الرسم بيوري أول ${days.length} يوم في الفترة بس — الأرقام فوق والفترة كاملة في الجداول.</p>` : ''}
  </div>` : state.reportPeriod === 'week' ? `<div class="card" style="margin-top:22px">
    <h3>حركة الأسبوع يوم بيوم</h3>
    <p class="hint" style="margin-top:-4px">تحصيل ومصروفات كل يوم من ${dmy(from)} لحد ${dmy(to)}.</p>
    ${barChart(days, revSeries, expSeries)}
    <div class="legend"><span><i style="background:var(--primary)"></i>تحصيل</span><span><i style="background:var(--accent)"></i>مصروفات</span></div>
  </div>` : `<div class="card" style="margin-top:22px">
    <h3>الإيرادات والمصروفات شهريًا</h3>
    <p class="hint" style="margin-top:-4px">آخر 10 شهور، آخرهم ${esc(monthLongLabel(mEndKey))}. الإيراد = اللي اتحصّل فعلاً، والمصروف = المصروفات المسجلة.</p>
    ${monthBars(months)}
    <div class="legend"><span><i style="background:var(--primary)"></i>إيراد</span><span><i style="background:var(--accent)"></i>مصروف</span></div>
    ${monthTable(months)}
  </div>`}

  ${state.reportPeriod === 'today' ? `<div class="card" style="margin-top:14px">
    <h3>الحركة اليومية</h3>
    ${barChart(days, revSeries, expSeries)}
    <div class="legend"><span><i style="background:var(--primary)"></i>تحصيل</span><span><i style="background:var(--accent)"></i>مصروفات</span></div>
  </div>` : ''}

  ${isCustom ? expensesCustom : `<div class="card" style="margin-top:14px">
    <h3>مصروفات الفترة</h3>
    ${expenses.length ? expenses.slice().sort((a, b) => b.date.localeCompare(a.date)).map(e => `<div class="row" style="margin-top:6px">
      <span class="small" style="flex:1">${esc(e.category)} <span class="muted" dir="ltr">· ${dmy(e.date)}</span></span><span class="money">${money(e.amount)}</span></div>`).join('')
      : `<p class="muted small">مفيش مصروفات.</p>`}
</div>`}

  ${isCustom ? paymentsCustom : `<div class="card" style="margin-top:14px">
    <h3>مدفوعات الفترة (${payments.length})</h3>
    ${payments.length ? `<div class="table-wrap"><table><thead><tr><th>المريض</th><th>المبلغ</th><th>التاريخ</th></tr></thead>
      <tbody>${payShown.map(p => `<tr>
        <td>${esc(patientName(p.patientId))}</td><td>${money(p.amount)}</td><td dir="ltr">${dmy(p.date)}</td></tr>`).join('')}
      </tbody></table></div>
      ${payRows.length > 8 ? `<button class="btn ghost sm" style="margin-top:12px;width:100%" data-act="repPayAll">${state.repPayAll ? 'اعرض أقل' : `شوف كل ${payRows.length} دفعة`}</button>` : ''}`
      : `<p class="muted small">مفيش مدفوعات في الفترة دي.</p>`}
  </div>`}
  </div>`;
}

// ---------- تقرير شهري: إيراد ومصروف لكل شهر ----------
function niceMax(v) {
  if (v <= 0) return 1;
  const exp = Math.floor(Math.log10(v));
  const base = Math.pow(10, exp);
  const f = v / base;
  const step = f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10;
  return step * base;
}
function shortMoney(v) {
  const n = Math.round(Number(v) || 0);
  if (Math.abs(n) >= 1000) {
    const k = n / 1000;
    return (Math.abs(k) >= 10 ? Math.round(k) : Math.round(k * 10) / 10) + 'k';
  }
  return String(n);
}
function plainMoney(v) { return (Math.round(Number(v) || 0)).toLocaleString('en-US'); }

// آخر 10 شهور، آخرهم الشهر الحالي. أي شهر مفيش فيه بيانات بيظهر أصفار.
function monthlySeries(count, endKey) {
  const today = todayISO();
  // endKey = 'YYYY-MM' للشهر اللي النافذة بتنتهي عنده؛ من غيره الشهر الحالي.
  const end = endKey || today.slice(0, 7);
  const y = Number(end.slice(0, 4)), m = Number(end.slice(5, 7));
  const out = [];
  for (let i = count - 1; i >= 0; i--) {
    const d = new Date(y, m - 1 - i, 1);
    const key = d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
    const inMonth = (s) => String(s || '').slice(0, 7) === key;
    const pays = realPayments().filter(p => inMonth(p.date));
    const exps = db.expenses.filter(e => inMonth(e.date));
    const vis = db.visits.filter(v => inMonth(v.date));
    const pats = {};
    vis.forEach(v => { pats[v.patientId] = 1; });
    const rev = pays.reduce((t, p) => t + (Number(p.amount) || 0), 0);
    const exp = exps.reduce((t, e) => t + (Number(e.amount) || 0), 0);
    out.push({
      key: key, num: d.getMonth() + 1, label: fmtDate(key + '-01', { month: 'long' }),
      rev: rev, exp: exp, profit: rev - exp, patients: Object.keys(pats).length,
      current: key === today.slice(0, 7)
    });
  }
  return out;
}

/** «2026-03» → «3/2026» — نفس شكل الجدول، من غير أي لغة جهاز. */
function monthKeyLabel(key) {
  return Number(key.slice(5, 7)) + '/' + key.slice(0, 4);
}

/** «2026-03» → «مارس 2026» — سطر الشرح تحت عنوان الكارت. */
function monthLongLabel(key) {
  return fmtDate(key + '-01', { month: 'long' }) + ' ' + key.slice(0, 4);
}

function addMonthsKey(key, n) {
  const y = Number(key.slice(0, 4)), m = Number(key.slice(5, 7));
  const d = new Date(y, m - 1 + n, 1);
  return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0');
}

/**
 * منتقي الشهر: «السابق» / الشهر / «التالي» + قائمة كل الشهور من أول حركة في الداتا
 * لحد الشهر الحالي. قبل كده كانت نافذة متحركة مالهاش تنقّل، فشهور ٢٠٢٦ كانت هتخرج
 * شهر بشهر ومفيش طريق يرجّع لها (طلب الدكتور ٣١/١٢ ١١:٣٦ م).
 */
/** أقدم شهر فيه حركة في الداتا — الحد اللي «السابق» بيقف عنده والقايمة بتبدأ منه. */
function oldestMonthKey() {
  const firstOf = (arr) => arr.map(x => String(x.date || '').slice(0, 7)).filter(Boolean).sort()[0];
  const firsts = [firstOf(realPayments()), firstOf(db.expenses), firstOf(db.visits)].filter(Boolean).sort();
  return firsts[0] || todayISO().slice(0, 7);
}
/**
 * مفتاح شهر مقيّد بين أقدم شهر في الداتا والشهر الحالي.
 * مقارنة نصية عن قصد: '2027-01' مفاتيح ISO مصفّرة، وMath.min/Math.max على نص زي ده بيرجّع NaN.
 */
function clampMonthKey(key) {
  const nowKey = todayISO().slice(0, 7);
  const v = String(key || nowKey);
  if (!/^\d{4}-\d{2}$/.test(v)) return nowKey;
  const oldest = oldestMonthKey();
  return v > nowKey ? nowKey : v < oldest ? oldest : v;
}
/** خيارات كل الشهور من أقدم شهر في الداتا للشهر الحالي — للقائمة تحت أزرار الفلاتر. */
function monthOptions(endKey) {
  const nowKey = todayISO().slice(0, 7);
  const oldest = oldestMonthKey();
  const floor = endKey < oldest ? endKey : oldest;
  const out = [];
  let k = nowKey;
  for (let i = 0; i < 240 && k >= floor; i++) { out.push(k); k = addMonthsKey(k, -1); }
  if (!out.includes(endKey)) out.push(endKey);
  return out.map(o => `<option value="${esc(o)}"${o === endKey ? ' selected' : ''}>${monthKeyLabel(o)}</option>`).join('');
}

function monthPicker(endKey) {
  const nowKey = todayISO().slice(0, 7);
  const oldest = oldestMonthKey();
  // «السابق» مسموح يعدّي أقدم شهر فيه بيانات، فالقايمة لازم تفضل فيها الشهر المختار
  // وإلا القايمة تقف على شهر تاني والرسمة تبقى على شهر مختلف عنها.
  const floor = endKey < oldest ? endKey : oldest;
  const opts = [];
  let k = nowKey;
  for (let i = 0; i < 240 && k >= floor; i++) { opts.push(k); k = addMonthsKey(k, -1); }
  if (!opts.includes(endKey)) opts.push(endKey);
  const canNext = endKey < nowKey;
  return `<div class="mchart-pick">
    <button class="btn ghost" data-act="reportMonth" data-d="-1">السابق</button>
    <select data-act="reportMonthSel" aria-label="الشهر">
      ${opts.map(o => `<option value="${esc(o)}"${o === endKey ? ' selected' : ''}>${monthKeyLabel(o)}</option>`).join('')}
    </select>
    <button class="btn ghost" data-act="reportMonth" data-d="1"${canNext ? '' : ' disabled'}>التالي</button>
  </div>`;
}

function monthBars(months) {
  const W = 340, H = 214, padL = 40, padR = 8, padT = 12, padB = 40;
  const plotH = H - padT - padB, plotW = W - padL - padR;
  // الربح داخل المقياس كمان، وإلا عموده يطلع بره الرسمة.
  const maxV = Math.max(1, ...months.map(m => Math.max(m.rev, m.exp, Math.max(0, m.profit))));
  const top = niceMax(maxV);
  const yOf = (v) => padT + plotH - (Math.max(0, v) / top) * plotH;
  const slot = plotW / months.length;
  const bw = Math.max(5, Math.min(12, slot * 0.32));
  const steps = [0, 0.25, 0.5, 0.75, 1];
  const grid = steps.map(s => {
    const v = top * s, y = yOf(v);
    return `<line x1="${esc(padL)}" y1="${esc(y)}" x2="${esc(W - padR)}" y2="${esc(y)}" stroke="currentColor" stroke-opacity="${s === 0 ? '.28' : '.1'}" stroke-width="1"/>
      <text x="${esc(padL - 6)}" y="${esc(y + 3.5)}" text-anchor="end" font-size="9.5" fill="currentColor" fill-opacity=".55">${shortMoney(v)}</text>`;
  }).join('');
  const bars = months.map((m, i) => {
    const cx = padL + slot * i + slot / 2;
    const xr = cx - bw * 1.5 - 2, xe = cx - bw / 2, xp = cx + bw / 2 + 2;
    const hR = Math.max(0, padT + plotH - yOf(m.rev));
    const hE = Math.max(0, padT + plotH - yOf(m.exp));
    const hp = Math.max(0, padT + plotH - yOf(Math.max(0, m.profit)));
    return `<rect x="${esc(xr)}" y="${esc(yOf(m.rev))}" width="${esc(bw)}" height="${esc(hR)}" rx="2.5" fill="var(--primary)"><title>${m.label}: إيراد ${plainMoney(m.rev)}</title></rect>
      <rect x="${esc(xe)}" y="${esc(yOf(m.exp))}" width="${esc(bw)}" height="${esc(hE)}" rx="2.5" fill="var(--accent)"><title>${m.label}: مصروف ${plainMoney(m.exp)}</title></rect>
      <rect x="${esc(xp)}" y="${esc(yOf(Math.max(0, m.profit)))}" width="${esc(bw)}" height="${esc(hp)}" rx="2.5" fill="var(--danger)"><title>${m.label}: ربح ${plainMoney(m.profit)}</title></rect>
      <text x="${esc(cx)}" y="${esc(H - padB + 16)}" text-anchor="middle" font-size="10" fill="currentColor" fill-opacity="${m.current ? '.95' : '.55'}" font-weight="${m.current ? '700' : '400'}">${m.num}</text>`;
  }).join('');
  return `<svg class="mchart" viewBox="0 0 ${W} ${H}" role="img" aria-label="الإيرادات والمصروفات شهريًا">
    ${grid}${bars}
  </svg>
  <div class="mchart-legend">
    <span><i style="background:var(--primary)"></i>إيراد</span>
    <span><i style="background:var(--accent)"></i>مصروف</span>
    <span><i style="background:var(--danger)"></i>ربح</span>
  </div>
  <div class="mchart-cap">الأرقام تحت الأعمدة = رقم الشهر</div>`;
}

function monthTable(months) {
  return `<div class="table-wrap" style="margin-top:6px"><table class="mtab">
    <thead><tr><th>الشهر</th><th>إيراد<div class="th-sub">ج.م</div></th><th>مصروف<div class="th-sub">ج.م</div></th><th>ربح<div class="th-sub">ج.م</div></th><th>مرضى</th></tr></thead>
    <tbody>${months.map(m => `<tr class="${m.current ? 'on' : ''}">
      <td class="mtab-m">${esc(m.label)}</td>
      <td class="num" dir="ltr">${plainMoney(m.rev)}</td>
      <td class="num" dir="ltr">${plainMoney(m.exp)}</td>
      <td class="num ${m.profit !== 0 ? 'neg' : 'zero'}" dir="auto">${profitText(m.profit)}</td>
      <td class="num" dir="ltr">${m.patients}</td>
    </tr>`).join('')}</tbody></table></div>`;
}

function barChart(days, rev, exp) {
  if (!days.length) return '<p class="muted small">مفيش بيانات.</p>';
  const w = Math.max(320, days.length * 34), h = 180, pad = 26;
  const max = Math.max(1, ...rev, ...exp);
  const bw = (w - pad * 2) / days.length;
  const y = (v) => h - pad - (v / max) * (h - pad * 2);
  const bars = days.map((d, i) => {
    const x = pad + i * bw;
    const rw = Math.max(2, bw * 0.36), ew = Math.max(2, bw * 0.36);
    return `<rect class="bar" x="${esc(x + bw * 0.12)}" y="${esc(y(rev[i]))}" width="${esc(rw)}" height="${esc(Math.max(0, h - pad - y(rev[i])))}" rx="2"><title>${d}: ${rev[i]}</title></rect>
      <rect class="bar exp" x="${esc(x + bw * 0.12 + rw + 1)}" y="${esc(y(exp[i]))}" width="${esc(ew)}" height="${esc(Math.max(0, h - pad - y(exp[i])))}" rx="2"><title>${d}: ${exp[i]}</title></rect>`;
  }).join('');
  const labels = days.map((d, i) => (days.length <= 14 || i % Math.ceil(days.length / 10) === 0)
    ? `<text x="${esc(pad + i * bw + bw / 2)}" y="${esc(h - 8)}" text-anchor="middle">${d.slice(8)}</text>` : '').join('');
  return `<svg class="chart" viewBox="0 0 ${w} ${h}" preserveAspectRatio="none" role="img" aria-label="رسم بياني للتحصيل والمصروفات">
    <line x1="${esc(pad)}" y1="${esc(h - pad)}" x2="${esc(w - pad)}" y2="${esc(h - pad)}" stroke="currentColor" stroke-opacity=".2"/>
    ${bars}${labels}</svg>`;
}

/* ---------------------------- SETTINGS ---------------------------- */
function notifCardHTML() {
  return `<div class="card" style="border-color:var(--accent)">
    <h3 style="margin-top:0">${icon('bell', 18)} الإشعارات</h3>
    ${notifOn() ? `<p class="small muted">الإشعارات شغالة على الجهاز ده. هتوصلك لوحدها: مواعيد اتحولت لوحدها، يوم المستلزمات (الأربع والسبت 9 بالليل)، تذكير الديون (7 / 15 / 30 يوم وبعد كده كل 15)، وتقارير اليوم والأسبوع والشهر والسنة.</p>
      <p class="hint" style="margin-top:6px">${db.settings.notifDigestAt ? 'آخر مزامنة: ' + esc(fmtStamp(db.settings.notifDigestAt)) : 'لسه ما اتزامنتش'}</p>
` : `<p class="small muted">دوسة واحدة بس على الزرار اللي تحت، وبعدها كل التنبيهات بتيجي لوحدها على شاشة الموبايل حتى لو التطبيق مقفول.</p>
      <p class="hint" style="margin:6px 0 10px">كل واحد بيفعّلها على جهازه هو — المدير والمساعدين كلهم.</p>
      <button class="btn" type="button" data-act="notifEnable">اسمح بالإشعارات</button>`}
    <div class="row wrap" style="gap:8px;margin-top:8px">
      <button class="btn ghost sm" type="button" data-act="notifTest">جرّب إشعار</button>
      ${notifOn() ? `<button class="btn ghost sm" type="button" data-act="notifSync">زامن دلوقتي</button>` : ''}
      <button class="btn ghost sm" type="button" data-act="notifRefresh">حدّث الحالة</button>
    </div>
    <div id="notifState" class="notif-state" style="margin-top:12px">
      <div class="hint">بيفحص حالة الإشعارات على الجهاز…</div>
    </div>
  </div>`;
}

// حالة الإشعارات على الجهاز ده بالعربي: الإذن، والاشتراك، وخدمة الخلفية، وآخر إشعار وصل المتصفح فعلًا.
// الغرض إنه يعرف في ثانية: المشكلة في الموبايل (إذن/قناة) ولا الإشعار أصلًا مابيوصلش.
async function readPushLog() {
  try {
    const c = await caches.open('clinic-push-log');
    const r = await c.match('/__last_push');
    return r ? await r.json() : null;
  } catch (e) { return null; }
}

async function notifStateData() {
  const out = { perm: 'unknown', sub: null, sw: false, last: null };
  try { out.perm = (typeof Notification !== 'undefined' && Notification.permission) || 'unknown'; } catch (e) {}
  try { out.sw = !!(navigator.serviceWorker && navigator.serviceWorker.controller); } catch (e) {}
  try {
    // ready ممكن تفضل معلّقة لو الـservice worker مش مسجل — بنستنى ثانيتين وبعدها بنقول «مش متسجل»
    const reg = await Promise.race([
      navigator.serviceWorker.ready,
      new Promise(function (r) { setTimeout(function () { r(null); }, 2500); })
    ]);
    if (reg && reg.pushManager) out.sub = await reg.pushManager.getSubscription();
  } catch (e) { out.sub = null; }
  try {
    const c = await caches.open('clinic-push-log');
    const r = await c.match('/__last_push');
    if (r) out.last = await r.json();
  } catch (e) {}
  return out;
}

function notifStateHTML(st) {
  const permTxt = st.perm === 'granted' ? '<b class="ok-text">مسموح ✅</b>'
    : st.perm === 'denied' ? '<b class="due-text">مقفول ⛔</b>'
      : '<b>لسه ما اتسألتش</b>';
  const host = st.sub && st.sub.endpoint ? (String(st.sub.endpoint).split('/')[2] || '') : '';
  const subTxt = st.sub ? `<b class="ok-text">متسجل ✅</b>${host ? ` <span class="muted small">(${esc(host)})</span>` : ''}`
    : '<b class="due-text">مش متسجل ⛔</b>';
  const lastTxt = st.last && st.last.at
    ? `<b>${esc(fmtStamp(st.last.at))}</b>${st.last.title ? ' · ' + esc(String(st.last.title).slice(0, 40)) : ''}`
    : '<span class="muted">ماوصلش أي إشعار للجهاز لسه</span>';
  const advice = st.perm === 'denied'
    ? '<p class="hint" style="margin:6px 0 0">الإذن مقفول من المتصفح. افتح إعدادات كروم ← إعدادات المواقع ← الإشعارات ← الموقع ده ← سماح.</p>'
    : (!st.sub && st.perm === 'granted'
      ? '<p class="hint" style="margin:6px 0 0">الإذن مفتوح بس الجهاز مش متسجل. دوس «جرّب إشعار»، ولو مفيش حاجة تظهر يبقى إشعارات كروم نفسها مقفولة من إعدادات الموبايل.</p>'
      : '');
  return `<div class="notif-row"><span>الإذن على الجهاز</span><span>${permTxt}</span></div>
    <div class="notif-row"><span>اشتراك الإشعارات</span><span>${subTxt}</span></div>
    <div class="notif-row"><span>خدمة الخلفية</span><span>${st.sw ? '<b class="ok-text">شغالة ✅</b>' : '<b class="due-text">مش شغالة ⛔</b>'}</span></div>
    <div class="notif-row"><span>آخر إشعار وصل المتصفح</span><span>${lastTxt}</span></div>
    ${advice}
    <p class="hint" style="margin:8px 0 0">«جرّب إشعار» بيطلع إشعار من التطبيق نفسه من غير إنترنت — لو ظهر يبقى الشاشة والإذن تمام، ولو مش ظهر يبقى المانع من الموبايل.</p>`;
}

async function fillNotifState() {
  const box = document.getElementById('notifState');
  if (!box) return;
  try {
    const st = await notifStateData();
    box.innerHTML = notifStateHTML(st);
  } catch (e) { box.innerHTML = '<div class="hint">مش قادر أقرا حالة الإشعارات</div>'; }
}

function viewNotifications() {
  return notifCardHTML();
}

function viewSettings() {
  const u = currentUser();
  const isAdmin = u.role === 'admin';
  const drive = (window.DriveSync && window.DriveSync.status) ? Object.assign({ label: 'مش متظبط', error: '' }, window.DriveSync.status(), { error: (window.DriveSync && window.DriveSync.lastError) || '' }) : { configured: false, connected: false, label: 'مش متاح', message: 'مش متاح', error: '' };
  const sync = (window.Cloud && Cloud.status) ? Cloud.status() : { mode: 'local', label: 'محلي' };
  const cloudConfigured = !!(window.Cloud && Cloud.enabled);
  const overridden = cloudConfigured && localMode();
  const pending = db.users.filter(x => x.active === false);
  return `
  <div class="page-head"><h1>الإعدادات</h1><div class="spacer"></div>
    <span class="pill ${cloudEnabled() ? (sync.label === 'متزامن' ? 'ok' : 'warn') : ''}">
      ${cloudEnabled() ? '☁️ ' + esc(sync.label) : '📱 محلي'}</span></div>

  ${overridden ? `<div class="card" style="border-color:var(--warn)">
    <h3>المزامنة السحابية متوقفة على الجهاز ده</h3>
    <p class="small">التطبيق شغال محلي والبيانات على الجهاز بس. لو السحابة جاهزة، فعّلها وهتتنقل بياناتك عليها.</p>
    <button class="btn sm" data-act="useCloud" style="margin-top:6px">فعّل المزامنة السحابية</button>
  </div>` : ''}

  ${isAdmin ? `<div class="card">
    <h3>بيانات العيادة</h3>
    <form data-form="clinic">
      <div class="field-row">
        <label class="field"><span>اسم العيادة</span><input name="name" value="${esc(db.clinic.name)}" required></label>
        <label class="field"><span>التليفون</span><input name="phone" value="${esc(db.clinic.phone)}" dir="ltr"></label>
      </div>
      <label class="field"><span>العنوان</span><input name="address" value="${esc(db.clinic.address)}"></label>
      <label class="field"><span>المواعيد</span><input name="hours" value="${esc(db.clinic.hours)}"></label>
      <button class="btn" type="submit">حفظ بيانات العيادة</button>
    </form>
  </div>` : ''}

  <div class="card">
    <h3>المظهر</h3>
    <div class="seg">
      <button class="${db.settings.theme !== 'dark' ? 'on' : ''}" data-act="setTheme" data-t="light">☀️ فاتح</button>
      <button class="${db.settings.theme === 'dark' ? 'on' : ''}" data-act="setTheme" data-t="dark">🌙 ليلي</button>
    </div>
  </div>

  <div class="card">
    <h3>كلمة السر</h3>
    <form data-form="password">
      <div class="field-row">
        <label class="field"><span>كلمة السر الحالية</span><input name="old" type="password" required autocomplete="current-password"></label>
        <label class="field"><span>الجديدة</span><input name="new1" type="password" minlength="4" required autocomplete="new-password"></label>
      </div>
      <label class="field"><span>تأكيد الجديدة</span><input name="new2" type="password" minlength="4" required autocomplete="new-password"></label>
      <button class="btn" type="submit">تغيير كلمة السر</button>
    </form>
  </div>

  ${isAdmin && pending.length ? `<div class="card" style="border-color:var(--warn)">
    <h3>طلبات انضمام (${pending.length})</h3>
    ${pending.map(x => `<div class="list-item user-row">
      <span class="avatar-lg">${esc(initials(userLabel(x)))}</span>
      <div class="who"><b title="${esc(userLabel(x))}">${esc(userLabel(x))}</b><small dir="ltr" title="${esc(x.email || '')}">${esc(x.email || '')}</small></div>
      <div class="user-acts">
        <span class="pill warn">طلب انضمام</span>
        <button class="btn sm" data-act="approveUser" data-id="${esc(x.id)}">موافقة</button>
        <button class="icon-btn" data-act="rejectUser" data-id="${esc(x.id)}" title="رفض الطلب">${icon('trash', 15)}</button>
      </div>
    </div>`).join('')}
  </div>` : ''}

  ${isAdmin ? `<div class="card">
    <div class="row"><h3 style="margin:0">المستخدمين والصلاحيات</h3>
      <button class="btn soft sm right" data-act="addUser">+ مساعد</button></div>
    ${db.users.map(x => `<div class="list-item user-row">
      <span class="avatar-lg">${esc(initials(userLabel(x)))}</span>
      <div class="who"><b title="${esc(userLabel(x))}">${esc(userLabel(x))}${x.role !== 'admin' ? `<span class="pres-dot" data-pres="${esc(x.id)}" title="بنشوفه…"></span>` : ''}</b><small dir="ltr" title="${esc(x.email || '')}">${esc(x.email || '')}</small>${x.role !== 'admin' ? `<small class="pres-lbl" data-pres-lbl="${esc(x.id)}">—</small>` : ''}</div>
      <div class="user-acts">
        <span class="pill ${x.role === 'admin' ? 'info' : ''}">${x.role === 'admin' ? 'مدير' : 'مساعد'}</span>
        ${x.active === false ? '<span class="pill danger">موقوف</span>' : ''}
        ${x.role !== 'admin' ? `<button class="btn ghost sm" data-act="editPerms" data-id="${esc(x.id)}">الصلاحيات</button>
          <button class="btn ghost sm" data-act="toggleUser" data-id="${esc(x.id)}">${x.active === false ? 'تفعيل' : 'إيقاف'}</button>
          <button class="icon-btn" data-act="delUser" data-id="${esc(x.id)}" title="مسح المستخدم">${icon('trash', 15)}</button>` : ''}
      </div>
    </div>`).join('')}
    <p class="hint" style="margin-top:8px">المساعد بيدخل بإيميله وكلمة السر اللي هتحددها. الصلاحيات بتتحكم في اللي بيشوفه ويعمله.</p>
  </div>` : ''}

  ${isAdmin && outboxCount() ? `<div class="card">
      <div class="row"><h3 style="margin:0">تعديلات لسه ما وصلتش للسحابة (${outboxCount()})</h3>
        <button class="btn soft sm right" data-act="flushOutbox">جرّب الإرسال دلوقتي</button></div>
      <p class="hint" style="margin:5px 0 0">محفوظة على الجهاز ده ومش ضايعة. بتتبعت لوحدها أول ما النت يرجع — الزرار ده لو عايز تجرّب على طول.</p>
    </div>` : ''}

  ${isAdmin ? (() => {
    const errs = readErrLog().slice().reverse();
    const pruned = errLogPruned();
    return `<div class="card">
      <div class="row"><h3 style="margin:0">سجل الأخطاء (${errs.length})</h3>
        ${errs.length ? `<span class="wrap right" style="gap:8px"><button class="btn ghost sm" data-act="copyErrLog">انسخ الأخطاء</button><button class="btn ghost sm" data-act="clearErrLog">مسح السجل</button></span>` : ''}</div>
      <p class="hint" style="margin:5px 0 0">آخر ٢٠ حاجة فشلت أو اتقفلت على الجهاز ده — لو حصلت مشكلة، صوّر الشاشة دي.</p>
      ${errs.length ? `<div class="errlog">${errs.map(e => {
        const ar = e.ar || ((errArabic(e.kind, e.msg) || {}).ar) || e.msg || '';
        const raw = String(e.msg || '');
        return `<div class="errlog-row">
          <span class="errlog-kind">${esc(e.kind || '')}</span>
          <span class="errlog-msg">${esc(ar)}${raw && raw !== ar ? `<span class="errlog-raw" dir="ltr">${esc(raw)}</span>` : ''}</span>
          <span class="errlog-t">${esc(dmy(String(e.t || '').slice(0,10)))} ${esc(fmtHM(e.t))}</span>
        </div>`;
      }).join('')}</div>` : `<p class="muted small" style="margin-top:8px">مفيش أخطاء مسجلة — تمام.</p>`}
      ${pruned ? `<p class="hint" style="margin:8px 0 0">${pruned} أخطاء قديمة من نسخ قبل كده اتشالت — مش ليها لازمة دلوقتي.</p>` : ''}
    </div>`;
  })() : ''}

  ${isAdmin || can('prices') ? `<div class="card">
    <div class="row"><h3 style="margin:0">الخدمات والأسعار</h3>
      ${isAdmin ? '<button class="btn soft sm right" data-act="addService">+ خدمة</button>' : ''}</div>
    <div class="table-wrap" style="margin-top:10px"><table>
      <thead><tr><th>الخدمة</th><th>السعر</th><th></th></tr></thead>
      <tbody>${orderedServices().map(s => `<tr>
        <td>${esc(s.name)}${s.active === false ? ' <span class="pill">متوقف</span>' : ''}</td>
        <td>${money(s.price)}</td>
        ${isAdmin ? `<td class="actions"><button class="icon-btn" data-act="editService" data-id="${esc(s.id)}">${icon('edit', 15)}</button>
          <button class="icon-btn" data-act="delService" data-id="${esc(s.id)}">${icon('trash', 15)}</button></td>` : ''}</tr>`).join('')}
      </tbody></table></div>
    <p class="hint">${isAdmin ? 'تقدر تضيف خدمة بسعر مخصص وقت الحجز أو الزيارة من غير ما تحفظها هنا.' : 'القايمة دي للعرض — تغيير الأسعار للمدير، وصلاحية «الأسعار» معناها إنك تشوفها.'}</p>
  </div>` : ''}

  <div class="card">
    <div class="row"><h3 style="margin:0">قائمة الأدوية</h3>
      <button class="btn soft sm right" data-act="addDrug">+ دواء</button></div>
    ${db.drugs.length ? `<div class="wrap" style="gap:6px;margin-top:10px">
      ${db.drugs.map(d => {
        const off = d.active === false;
        const pr = num(d.price);
        return `<button type="button" class="pill ${off ? '' : 'info'}" data-act="editDrug" data-id="${esc(d.id)}" style="cursor:pointer;font:inherit${off ? ';opacity:.65' : ''}">${esc(d.name)}${d.dose ? ' · ' + esc(d.dose) : ''}${pr > 0 ? ' · ' + moneyTxt(pr) : ''}${off ? ' · متوقف' : ''}</button>`;
      }).join('')}
    </div>
    <p class="hint" style="margin-top:8px">دوس على أي دوا تعدّل اسمه أو جرعته أو سعره، وتعلّمه «متوقف» لو وقف من عندك، ومن هناك تقدر تمسحه كمان.</p>` : `<p class="muted small" style="margin-top:8px">ضيف الأدوية والجرعات اللي بتستخدمها كتير عشان تختارها بسرعة في الروشتة.</p>`}
  </div>

  ${isAdmin ? `<div class="card">
    <h3>النسخ الاحتياطي</h3>
    <p class="small muted">البيانات محفوظة على الجهاز ده. نزّل نسخة كل فترة، وارفعها على Google Drive بنفسك لو عايز.</p>
    <div class="row wrap" style="gap:8px;margin-top:8px">
      <button class="btn" data-act="exportJSON">تنزيل نسخة (JSON)</button>
      <button class="btn ghost" data-act="importPick">استيراد نسخة</button>
      <input type="file" id="importFile" accept="application/json,.json" hidden data-act="importFile">
    </div>
    <p class="hint" style="margin-top:8px">آخر نسخة: ${db.settings.lastBackupAt ? dmy(db.settings.lastBackupAt.slice(0, 10)) + ' · ' + fmtHM(db.settings.lastBackupAt) : 'مفيش'}</p>
  </div>` : ''}

  ${cloudEnabled() && isAdmin ? `<div class="card">
    <div class="row"><h3 style="margin:0">النسخ الاحتياطي التلقائي</h3>
      <button class="btn soft sm right" data-act="backupNow">نسخة دلوقتي</button></div>
    <p class="small muted">نسخة كاملة لكل بيانات العيادة بتتعمل تلقائيًا كل 12 ساعة، وآخر 15 نسخة بس بتتحفظ والأقدم بيتحذف لوحده. النسخ محفوظة في نفس قاعدة البيانات السحابية، والمدير بس اللي يشوفها.</p>
    <div id="backupList" class="small" style="margin-top:10px"><span class="muted">بتحميل النسخ…</span></div>
  </div>` : ''}

  ${cloudEnabled() && isAdmin ? `<div class="card">
    <h3>المزامنة السحابية</h3>
    <p class="small">${sync.label === 'متزامن' ? 'البيانات بتتحفظ في Firebase وبتظهر على كل الأجهزة لحظيًا.' : 'بيتم الاتصال بالسحابة…'}</p>
    <p class="hint">الحساب: ${esc((Cloud.user && Cloud.user.email) || '')} · المشروع: ${esc((window.FIREBASE_CONFIG && FIREBASE_CONFIG.projectId) || '')}</p>
    ${Cloud.error ? `<p class="hint" style="color:var(--danger)">آخر خطأ: ${esc(Cloud.error)}</p>` : ''}
    <div id="cloudFix" class="small" style="margin-top:10px"><span class="muted">بيفحص ربط العيادة…</span></div>
    ${isAdmin ? `<button class="btn ghost sm" data-act="migrateLocal" style="margin-top:8px">نقل بيانات الجهاز القديمة للسحابة</button>` : ''}
  </div>` : ''}

  ${isAdmin ? `<div class="card">
    <h3>Google Drive — نسخ احتياطية</h3>
    <div class="row wrap" style="gap:8px">
      <span class="pill ${drive.connected ? 'ok' : drive.configured ? 'warn' : ''}">${esc(drive.label || 'مش متظبط')}</span>
      ${drive.lastOkAt ? `<span class="hint">آخر نسخة من التطبيق: ${esc(fmtStamp(drive.lastOkAt))}${drive.lastOkName ? ' — ' + esc(drive.lastOkName) : ''}</span>` : (drive.lastSyncAt ? `<span class="hint">آخر نسخة من التطبيق: ${esc(fmtStamp(drive.lastSyncAt))}</span>` : '')}
    </div>
    <p class="small muted" style="margin-top:8px">${esc(drive.message || '')}</p>
    ${db.settings.backupFailAt ? `<div class="alert danger" style="margin-top:8px"><b>النسخ مش بيتحفظ</b><br><span class="small">${esc(db.settings.backupFailMsg || 'السبب مش معروف')}</span><br><span class="hint">آخر محاولة فاشلة: ${esc(fmtStamp(db.settings.backupFailAt))}</span></div>` : ''}
    ${drive.lastErrAt ? `<p class="hint" style="color:var(--danger);margin-top:6px">آخر محاولة فشلت (${esc(fmtStamp(drive.lastErrAt))}): ${esc(drive.lastErrMsg || 'من غير رسالة')}</p>` : ''}
    <form data-form="drive" style="margin-top:8px">
      <label class="field"><span>OAuth Client ID</span>
        <input name="clientId" dir="ltr" value="${esc(db.settings.driveClientId || '')}" placeholder="xxxxx.apps.googleusercontent.com"></label>
      <div class="row wrap" style="gap:8px">
        <button class="btn" type="submit">حفظ</button>
        <button class="btn ${drive.needsReconnect ? '' : 'ghost'}" type="button" data-act="driveConnect">${drive.needsReconnect ? 'إعادة ربط' : drive.connected ? 'تجديد الربط' : 'ربط حساب جوجل'}</button>
        <button class="btn ghost" type="button" data-act="driveBackup" ${drive.configured ? '' : 'disabled'}>نسخة على درايف دلوقتي</button>
        <button class="btn ghost" type="button" data-act="driveFind" ${drive.configured ? '' : 'disabled'}>استعادة من درايف</button>
      </div>
    </form>
    ${drive.error && !drive.needsReconnect ? `<p class="hint" style="color:var(--danger);margin-top:6px">آخر خطأ: ${esc(drive.error)}</p>` : ''}
    ${(() => { try { const j = JSON.parse(secGetText(PRE_RESTORE_KEY) || 'null');
      return j && j.at ? `<div class="alert warn" style="margin-top:8px"><b>استعادة حصلت ${esc(fmtStamp(j.at))}</b><br>
        <span class="small">لو النتيجة مش عاجبتك، تقدر ترجع لبياناتك اللي كانت قبلها.</span><br>
        <button class="btn ghost sm" data-act="driveUndoRestore" style="margin-top:8px">رجوع للوضع قبل الاستعادة</button></div>` : ''; }
      catch (e) { return ''; } })()}
    <div id="driveListBox" class="small" style="margin-top:8px"></div>
    <p class="hint" style="margin-top:8px">لما درايف يكون متصل، النسخة التلقائية كل 12 ساعة بتتحفظ على درايفك (آخر 15 نسخة). ولو مش متصل، بتتحفظ في قاعدة البيانات السحابية زي دلوقتي.</p>
    <div class="divider" style="margin:14px 0"></div>
    <h3 style="margin:0 0 4px">نسخ بدون ربط (مفيش شاشة جوجل خالص)</h3>
    <p class="hint" style="margin:0 0 8px">لو ظبطت السكربت اللي في ملف Code.gs على حسابك، النسخة بتتحفظ على درايفك تلقائي كل 12 ساعة من غير أي دوسة ومن غير شاشة جوجل. حط رابط السكربت والسر هنا.</p>
    <form data-form="backupScript">
      <label class="field"><span>رابط السكربت (آخره /exec)</span>
        <input name="url" dir="ltr" placeholder="https://script.google.com/macros/s/.../exec" value="${esc(db.settings.backupUrl || '')}"></label>
      <label class="field"><span>السر</span>
        <input name="secret" dir="ltr" placeholder="السر اللي كتبته في السكربت" value="${esc(db.settings.backupSecret || '')}"></label>
      <div class="row wrap" style="gap:8px">
        <button class="btn" type="submit">حفظ</button>
        <button class="btn ghost" type="button" data-act="scriptBackup">جرّب نسخة دلوقتي</button>
      </div>
    </form>
    ${db.settings.lastScriptBackupAt ? `<p class="hint" style="margin-top:6px">${db.settings.lastScriptBackupUnconfirmed ? 'آخر محاولة (مش متأكد إنها وصلت): ' : 'آخر نسخة بالسكربت: '}${esc(fmtStamp(db.settings.lastScriptBackupAt))}</p>${db.settings.lastScriptBackupName ? `<p class="hint" dir="ltr" style="margin-top:2px;word-break:break-all;opacity:.8">${esc(db.settings.lastScriptBackupName)}</p>` : ''}` : `<p class="hint" style="margin-top:6px">لسه مفيش نسخة بالسكربت.</p>`}
  </div>` : ''}

  ${isAdmin ? `<div class="card" style="border-color:var(--danger)">
    <h3>منطقة خطر</h3>
    <p class="small muted">مسح كل البيانات من الجهاز ده (المرضى، الحجوزات، الحسابات). مش هينفع ترجعها.</p>
    <button class="btn danger sm" data-act="resetAll" style="margin-top:8px">مسح كل البيانات</button>
  </div>` : ''}

  <div class="card">
    <h3>شكل الحركة</h3>
    <p class="small muted">جرّب التلاتة واختار اللي يعجبك.</p>
    <div class="row wrap" style="gap:8px;margin-top:8px">
      ${[['a', 'انزلاق من الجانب'], ['b', 'عمق ونعومة'], ['c', 'تتابع الكروت']].map(x => `<button class="btn ${(document.documentElement.getAttribute('data-motion') || 'c') === x[0] ? '' : 'ghost'} sm" type="button" data-act="setMotion" data-m="${esc(x[0])}">${x[1]}</button>`).join('')}
    </div>
  </div>

  ${notifCardHTML()}

  <div class="card">
    <h3>تحديث التطبيق</h3>
    <p class="small muted">لو التطبيق باين على نسخة قديمة، دوس هنا وهو ينزّل آخر نسخة ويفتح من جديد. الزرار ده بيمسح ملفات النسخة القديمة بس — <b>بياناتك (المرضى والحسابات) مش هتتمسح</b>.</p>
    <button class="btn ghost sm" data-act="forceUpdate" style="margin-top:8px">تحديث النسخة (من غير مسح البيانات)</button>
  </div>

  <p class="hint" style="text-align:center;margin-top:18px">${esc(db.clinic.name)} · الإصدار ${APP_VERSION}</p>`;
}

/* ---------------------------- MODAL ---------------------------- */
let pendingOldBackup = null;
let pendingRx = null;
let oldBanner = null;          // { file, res } لما نلاقي نسخة قديمة جديدة في درايف
let oldBannerBusy = false;
const OLD_DISMISS_KEY = 'clinic_old_backup_dismissed';
const PRE_RESTORE_KEY = SEC_PRE_RESTORE_KEY;

function oldImportStamp() {
  return db && db.settings && db.settings.lastOldImportAt ? Date.parse(db.settings.lastOldImportAt) : 0;
}

async function checkOldBackupBanner() {
  if (oldBannerBusy || !window.DriveSync || !DriveSync.connected || !window.OldBackup) return;
  const u = currentUser();
  if (!u || u.role !== 'admin') return;
  oldBannerBusy = true;
  try {
    const files = await DriveSync.listOldBackups();
    if (!files.length) return;
    const newest = files[0];
    const stamp = Date.parse(newest.modifiedAt || '') || 0;
    if (stamp <= oldImportStamp()) return;
    let dismissed = '';
    try { dismissed = localStorage.getItem(OLD_DISMISS_KEY) || ''; } catch (e) {}
    if (dismissed === newest.id) return;
    const text = await DriveSync.readText(newest.id);
    if (!window.OldBackup.detect(text)) return;
    const res = OldBackup.convert(text, newest.name);
    const total = res.summary.patients + res.summary.visits + res.summary.payments;
    if (!total) return;
    oldBanner = { file: newest, res: res };
    render();
  } catch (e) {
    /* صامت: الشريط مش ضروري */
  } finally { oldBannerBusy = false; }
}

function oldBannerHTML() {
  if (!oldBanner) return '';
  const s = oldBanner.res.summary;
  return `<div class="card" style="border:2px solid var(--accent,#0f766e);background:var(--accent-soft,#ecfdf5)">
    <div class="row wrap" style="gap:10px;align-items:flex-start">
      <div style="flex:1;min-width:200px">
        <h3 style="margin:0 0 4px">لقينا بياناتك القديمة في درايف</h3>
        <p class="small" style="margin:0">${s.patients} مريض و${s.visits} زيارة و${s.payments} دفعة — من ملف <b dir="ltr">${esc(s.source)}</b></p>
      </div>
    </div>
    <div class="row wrap" style="gap:8px;margin-top:10px">
      <button class="btn" data-act="oldBannerImport">استورد دلوقتي</button>
      <button class="btn ghost" data-act="oldBannerDismiss">مش دلوقتي</button>
    </div>
  </div>`;
}

function showOldSummary(res) {
  pendingOldBackup = res;
  const s = res.summary;
  openModal('ملخص النسخة القديمة', `
    <p class="small muted" dir="ltr" style="text-align:left">${esc(s.source)}</p>
    <div class="row wrap" style="gap:8px;margin-top:10px">
      <span class="pill">${s.patients} مريض</span>
      <span class="pill">${s.visits} زيارة</span>
      <span class="pill">${s.payments} دفعة</span>
      <span class="pill">${s.followups} متابعة</span>
      <span class="pill">${s.services} خدمة</span>
      <span class="pill">${s.drugs} دواء</span>
      <span class="pill">${s.expenses} مصروف</span>
    </div>
    <p class="small" style="margin-top:12px">إجمالي الخدمات ${money(s.charges)} · المدفوع ${money(s.paid)} · المتبقي ${money(s.outstanding)} على ${s.debtors} مريض</p>
    <p class="hint">لو دوست استيراد: البيانات اللي على الجهاز هتتبدّل بالنسخة دي، واللي في السحابة مش هيتمسح. الأفضل تعمل «نسخة دلوقتي» الأول لو مش متأكد.</p>
    <div class="modal-foot">
      <button class="btn" data-act="oldImportConfirm">أيوه، استورد</button>
      <button class="btn ghost" data-act="closeModal">إلغاء</button>
    </div>`);
}

async function applyIncoming(incoming) {
  if (!incoming || !Array.isArray(incoming.patients)) throw new Error('الملف مش نسخة صحيحة');
  const records = (incoming.patients || []).length + (incoming.visits || []).length +
    (incoming.payments || []).length + (incoming.bookings || []).length;
  if (!records) throw new Error('الملف ده مفيهوش أي سجلات — مش هستورده');
  const base = defaultDB();
  const prevClinic = Object.assign({}, db.clinic);
  const prevSettings = Object.assign({}, db.settings);
  db = Object.assign(base, incoming, {
    clinic: incoming.clinic ? Object.assign(base.clinic, incoming.clinic) : prevClinic,
    settings: Object.assign(prevSettings, incoming.settings || {}),
    // مفيش مستخدمين في الملف؟ نسيب اللي على الجهاز — عشان المدير ميتقفلش بره التطبيق
    users: (incoming.users && incoming.users.length) ? incoming.users : db.users
  });
  if (incoming.importedFrom) db.settings.lastOldImportAt = new Date().toISOString();
  saveDB(true); applyTheme(); render(); toast('النسخة اتستوردت');
  if (window.Cloud && Cloud.online) {
    Cloud.pushAll(db, { skipClinic: !incoming.clinic })
      .then(function () { toast('اترفعت للسحابة'); })
      .catch(function () {});
  }
}

function openModal(title, bodyHTML, opts) {
  opts = opts || {};
  $('#modalTitle').textContent = title;
  $('#modalBody').innerHTML = safeMarkup(bodyHTML);
  clearTimeout(modalCloseTimer);
  $('#modal').hidden = false;
  try {
    const card = $('#modal .modal-card');
    if (card) { card.style.animation = 'none'; void card.offsetWidth; card.style.animation = ''; }
  } catch (e) {}
  document.body.style.overflow = 'hidden';
  const first = $('#modalBody input:not([type=hidden]), #modalBody select, #modalBody textarea');
  if (first && opts.focus !== false) setTimeout(() => first.focus(), 60);
}
let modalCloseTimer = null;
function closeModal() {
  const m = $('#modal');
  if (!m || m.hidden) return;
  clearTimeout(modalCloseTimer);
  const card = m.querySelector('.modal-card');
  const scrim = m.querySelector('.modal-scrim');
  try {
    if (card) card.classList.add('modal-out');
    if (scrim) scrim.classList.add('scrim-out');
  } catch (e) {}
  modalCloseTimer = setTimeout(function () {
    m.hidden = true;
    try { if (card) card.classList.remove('modal-out'); if (scrim) scrim.classList.remove('scrim-out'); } catch (e) {}
    $('#modalBody').innerHTML = '';
    document.body.style.overflow = '';
  }, 170);
}

// خانة تاريخ بتتكتب يوم/شهر/سنة، وبتحفظ التاريخ بصيغته الداخلية في حقل مخفي
function dateFieldHTML(name, iso, label, attrs) {
  return `<label class="field"><span>${label}</span>
    <input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="16/12/2026" value="${esc(dmy(iso))}" data-act="dateText" ${attrs || 'required'}>
    <input type="hidden" name="${esc(name)}" value="${esc(iso)}"></label>`;
}

// اختيار المريض بالبحث: بيكتب حرفين، النتايج تظهر تحت الخانة بالاسم والموبايل واللي عليه، ويدوس يختار
function patientPickerHTML(selectedId, opts) {
  const o = opts || {};
  const pid = selectedId || '';
  const nm = pid ? patientName(pid) : '';
  return `<div class="combo pat-pick" data-pat-pick>
    <div class="pat-pick-box">
      <input type="text" class="pat-pick-input" data-act="patPickSearch" autocomplete="off"
        placeholder="${esc(o.placeholder || 'اكتب اسم المريض أو رقم الموبايل')}" value="${esc(nm)}">
      <button type="button" class="pat-pick-clear" data-act="patPickClear" aria-label="مسح المريض" ${nm ? '' : 'hidden'}>✕</button>
    </div>
    <input type="hidden" name="patientId" value="${esc(pid)}">
    <div class="combo-list pat-pick-list" hidden></div>
  </div>`;
}
function patPickRender(box, q) {
  const list = box.querySelector('.pat-pick-list');
  if (!list) return;
  const query = String(q || '').trim().toLowerCase();
  if (!query) { list.hidden = true; list.textContent = ''; return; }
  const hits = db.patients.filter(p =>
    String(p.name || '').toLowerCase().includes(query) || String(p.phone || '').includes(query)
  ).slice(0, 8);
  if (!hits.length) {
    list.hidden = false;
    list.appendChild(h('div', { class: 'combo-empty', text: 'مفيش مريض بالاسم أو الرقم ده' }));
    return;
  }
  list.hidden = false;
  // الاسم والتليفون بيتحطوا كنص جوه العنصر مش جوه HTML
  const frag = document.createDocumentFragment();
  hits.forEach(function (p) {
    const bal = patientBalance(p.id);
    const meta = h('span', { class: 'pat-hit-meta' });
    if (p.phone) meta.appendChild(h('small', { dir: 'ltr', text: p.phone }));
    else meta.appendChild(h('small', { class: 'muted', text: 'من غير رقم' }));
    // رصيد المريض في قايمة الاختيار من حق «الحسابات» بس
    if (can('accounts')) {
      let cls = 'muted', head = 'مسدد', amt = 0;
      if (bal > 0.001) { cls = 'due-text'; head = 'عليه '; amt = bal; }
      else if (bal < -0.001) { cls = 'ok-text'; head = 'له '; amt = Math.abs(bal); }
      const small = h('small', { class: cls, text: head });
      // money بترجّع تنسيق المبلغ نفسه (رقم بس) — مفيش أي قيمة من المستخدم هنا
      if (amt) small.innerHTML = money(amt);
      meta.appendChild(small);
    }
    frag.appendChild(h('button', {
      type: 'button', class: 'combo-item pat-hit', 'data-act': 'patPickPick',
      'data-id': p.id, 'data-name': p.name
    }, [h('b', { text: p.name }), meta]));
  });
  list.appendChild(frag);
}
function patientOptions(selected) {
  const list = db.patients.slice().sort((a, b) => (a.name || '').localeCompare(b.name || '', 'ar'));
  return `<option value="">— اختر المريض —</option>` + list.map(p =>
    `<option value="${esc(p.id)}" ${selected === p.id ? 'selected' : ''}>${esc(p.name)}${p.phone ? ' — ' + esc(p.phone) : ''}</option>`).join('');
}
function serviceOptions(selected) {
  return activeServices().map(s => `<option value="${esc(s.id)}" data-price="${esc(s.price)}" ${selected === s.id ? 'selected' : ''}>${esc(s.name)} — ${s.price}</option>`).join('');
}

/* ---------- بنود الخدمة: أكتر من خدمة بسعر لكل واحدة، وخصم ---------- */
// الحجز/الزيارة القديمة فيها خدمة واحدة وسعر واحد. الجديدة فيها بنود (items) وخصم،
// و«السعر» فيها هو الصافي بعد الخصم — عشان كل الحسابات القديمة تفضل شغالة زي ما هي.
function recItems(x) {
  if (!x) return [];
  if (Array.isArray(x.items) && x.items.length) {
    return x.items.map(i => ({
      serviceId: (i && i.serviceId) || '',
      name: String((i && i.name) || '').trim() || 'خدمة',
      price: Number(i && i.price) || 0
    }));
  }
  const nm = String(x.serviceName || '').trim();
  const pr = Number(x.price) || 0;
  if (!nm && !pr) return [];
  return [{ serviceId: x.serviceId || '', name: nm || 'خدمة', price: pr }];
}
function recGross(x) { return Math.round(sum(recItems(x), i => i.price) * 100) / 100; }
function recDiscount(x) {
  const d = Number(x && x.discount) || 0;
  if (d > 0) return Math.round(d * 100) / 100;
  const g = recGross(x), n = Math.round((Number(x && x.price) || 0) * 100) / 100;
  return g - n > 0.001 ? Math.round((g - n) * 100) / 100 : 0;
}
function recNet(x) {
  const g = recGross(x);
  if (!g) return Math.round((Number(x && x.price) || 0) * 100) / 100;
  return Math.round(Math.max(0, g - recDiscount(x)) * 100) / 100;
}
function recNames(x) { return recItems(x).map(i => i.name).filter(Boolean).join(' + '); }
function recNamesText(x) { return recItems(x).map(i => i.name).filter(Boolean).join(' · '); }
// كل خدمة في سطر لوحدها بسعرها + سطر الخصم لو فيه
function recItemsHTML(x, opts) {
  const items = recItems(x);
  const disc = recDiscount(x);
  const noPrice = !!(opts && opts.noPrice);   // من غير أسعار — لغير المدير
  const out = items.map(i => `<span class="svc-it">${esc(i.name || 'خدمة')}${(!noPrice && i.price) ? ' ' + money(i.price) : ''}</span>`).join('');
  if (noPrice) return out;
  return out + (disc > 0 ? `<span class="svc-it svc-disc">خصم ${money(disc)}</span>` : '');
}

/* ---------- محرّر الخدمات (بيستخدم في الحجز والزيارة وخلص الحساب) ---------- */
function svcLineHTML(it, opts) {
  it = it || {};
  const cat = it.serviceId ? serviceById(it.serviceId) : null;
  const v = (it.price === '' || it.price == null) ? '' : it.price;
  const noPrice = !!(opts && opts.noPrice);   // السعر مخفي عن غير المدير (القيمة بتفضل موجودة للحساب)
  // **سعر الزيارة للدكتور بس** (قرار الدكتور ٢/١ ٦:٠٥ م): المساعد بيسجّل الخدمة بسعر
  // القايمة زي ما هو — السعر بيتشاف ومش بيتعدّل.
  const lockPrice = !!(opts && opts.lockPrice);
  return `<div class="svc-line" data-svc-line data-sid="${esc(it.serviceId || '')}" data-cat="${cat ? (Number(cat.price) || 0) : ''}">
    <input class="svc-name" name="svcName" value="${esc(it.name || '')}" placeholder="اسم الخدمة" autocomplete="off">
    ${noPrice ? `<input class="svc-price" name="svcPrice" type="hidden" value="${esc(v)}">`
      : `<input class="svc-price" name="svcPrice" type="number" step="1" min="0" inputmode="numeric" value="${esc(v)}" placeholder="0" aria-label="السعر"${lockPrice ? ' readonly title="سعر الخدمة من القايمة — تعديله للدكتور"' : ''}>`}
    <button class="icon-btn svc-del" type="button" data-act="svcDel" title="شيل الخدمة" aria-label="شيل الخدمة">×</button>
    <small class="svc-note" data-svc-note></small>
  </div>`;
}
function svcEditorHTML(items, discount, opts) {
  const list = (items && items.length) ? items : [];
  const noPrice = !!(opts && opts.noPrice);   // من غير أسعار ولا إجمالي — لغير المدير
  const lockPrice = !!(opts && opts.lockPrice);   // السعر بيتشاف ومش بيتعدّل (المساعد)
  return `<div class="svc-editor" data-svc-editor${lockPrice ? ' data-lock-price="1"' : ''}>
    <label class="field" style="margin-bottom:8px"><span>الخدمات</span>
      <select data-act="svcAdd" aria-label="ضيف خدمة">
        <option value="">— ضيف خدمة —</option>
        ${activeServices().map(s => `<option value="${esc(s.id)}" data-price="${esc(Number(s.price) || 0)}" data-name="${esc(s.name)}">${esc(s.name)}${noPrice ? '' : ' — ' + plainMoney(s.price) + ' ج.م'}</option>`).join('')}
        <option value="__custom" data-price="" data-name="">خدمة بسعر مخصص (اكتب الاسم)</option>
      </select></label>
    <div class="svc-lines" data-svc-lines>${list.map(x => svcLineHTML(x, opts)).join('')}</div>
    <div class="svc-tot"${noPrice ? ' hidden' : ''}>
      <div class="svc-row"><span>الخدمات</span><b data-svc-gross></b></div>
      ${lockPrice ? '' : `<label class="field svc-disc-field"><span>خصم (اختياري)</span>
        <input name="discount" type="number" step="1" min="0" inputmode="numeric" placeholder="0" value="${discount ? discount : ''}"></label>`}
      <div class="svc-row svc-net"><span>${lockPrice ? 'السعر الإجمالي' : 'السعر الإجمالي بعد الخصم'}</span><b data-svc-net></b></div>
      <p class="hint svc-break" data-svc-break></p>
      <input type="hidden" name="price" data-svc-net-input value="">
    </div>
  </div>`;
}
function svcAddLine(box, it) {
  if (!box) return;
  const lines = box.querySelector('[data-svc-lines]');
  if (!lines) return;
  // السعر مخفي لغير المدير كمان في السطور اللي بتتضاف بعد فتح الشاشة
  const ed = box.closest('.svc-editor');
  const hidePrice = !!(ed && ed.querySelector('.svc-tot[hidden]'));
  const lockPrice = !!(ed && ed.dataset.lockPrice === '1');
  lines.insertAdjacentHTML('beforeend', svcLineHTML(it, { noPrice: hidePrice, lockPrice: lockPrice }));
  const all = lines.querySelectorAll('[data-svc-line]');
  const row = all[all.length - 1];
  if (row) {
    const focusEl = (!it || !it.name) ? row.querySelector('.svc-name') : row.querySelector('.svc-price');
    if (focusEl) { try { focusEl.focus(); focusEl.select && focusEl.select(); } catch (e) {} }
  }
}
function svcRead(box) {
  if (!box) return { items: [], discount: 0, gross: 0, net: 0 };
  const items = Array.from(box.querySelectorAll('[data-svc-line]')).map(l => ({
    serviceId: l.dataset.sid || '',
    name: String((l.querySelector('.svc-name') || {}).value || '').trim(),
    price: num((l.querySelector('.svc-price') || {}).value)
  })).filter(i => i.name || i.price);
  const gross = Math.round(sum(items, i => i.price) * 100) / 100;
  const dInp = box.querySelector('[name=discount]');
  let disc = dInp ? num(dInp.value) : 0;
  if (disc < 0) disc = 0;
  // الخصم ممكن يبقى أكبر من سعر الزيارة (متابعة بسعر صفر مثلًا) — الجزء الزايد بيتخصم من حساب المريض
  const net = Math.round(Math.max(0, gross - disc) * 100) / 100;
  return { items: items, discount: Math.round(disc * 100) / 100, gross: gross, net: net };
}
function svcRecalc(box) {
  if (!box) return;
  let gross = 0;
  const lines = Array.from(box.querySelectorAll('[data-svc-line]'));
  lines.forEach(l => {
    const p = l.querySelector('.svc-price');
    const v = String(p ? p.value : '').trim();
    const pr = v === '' ? 0 : num(v);
    gross += pr;
    const note = l.querySelector('[data-svc-note]');
    if (!note) return;
    const cat = l.dataset.cat === '' ? null : Number(l.dataset.cat);
    note.textContent = (cat != null && cat > 0 && v !== '' && Math.abs(pr - cat) > 0.001)
      ? 'سعر الخدمة في القايمة ' + plainMoney(cat) + ' — السعر ده للمريض ده بس' : '';
  });
  gross = Math.round(gross * 100) / 100;
  const dInp = box.querySelector('[name=discount]');
  const dRaw = dInp ? String(dInp.value).trim() : '';
  let disc = dRaw === '' ? 0 : num(dRaw);
  if (disc < 0) disc = 0;
  const net = Math.round(Math.max(0, gross - disc) * 100) / 100;
  const gEl = box.querySelector('[data-svc-gross]');
  const nEl = box.querySelector('[data-svc-net]');
  if (gEl) gEl.innerHTML = money(gross);
  if (nEl) nEl.innerHTML = money(net);
  const hid = box.querySelector('[data-svc-net-input]');
  if (hid) hid.value = net || '';
  const br = box.querySelector('[data-svc-break]');
  if (br) {
    br.innerHTML = disc > 0
      ? (disc > gross
        ? 'الخصم ' + money(disc) + ' — ' + money(gross) + ' على الزيارة و' + money(Math.round((disc - gross) * 100) / 100) + ' هتتخصم من حساب المريض القديم.'
        : 'الخدمات ' + money(gross) + ' − خصم ' + money(disc) + ' = ' + money(net))
      : (gross ? 'الخدمات ' + money(gross)
        : (lines.length ? 'السطر متسجل من غير سعر — لو حصلت فلوس اكتبها في «دفع الآن».'
          : 'لسه مفيش خدمة — اختار من «ضيف خدمة».'));
  }
}
// بعد أي تعديل في المحرّر: نظّب ملخص «خلص الحساب» لو إحنا جواه
function svcTouch(box) {
  svcRecalc(box);
  const form = box && box.closest('form');
  if (form && form.dataset.form === 'checkout') refreshCheckoutSum(form);
}

/* ---------- booking ---------- */
function deleteVisitModal(id) {
  const v = db.visits.find(x => x.id === id);
  if (!v) return;
  const pays = storedPayments().filter(p => p.visitId === id);
  const paysTotal = Math.round(pays.reduce((t, p) => t + (Number(p.amount) || 0), 0) * 100) / 100;
  openModal('حذف الزيارة', `
    <p class="small" style="margin:0 0 6px"><b>${esc(patientName(v.patientId))}</b> — ${dmy(v.date)} · ${money(v.price)}</p>
    ${pays.length ? `<p class="hint" style="margin:0 0 10px">فيه ${pays.length} دفعة متسجلة على الزيارة دي بإجمالي ${money(paysTotal)}. لو مسحت الزيارة وسِبتهم، هيفضلوا في حساب المريض بس مش مربوطين بزيارة.</p>
    <div class="wrap" style="gap:8px">
      <button class="btn danger" type="button" data-act="delVisitConfirm" data-id="${esc(v.id)}" data-pays="1">امسح الزيارة والدفعات</button>
      <button class="btn" type="button" data-act="delVisitConfirm" data-id="${esc(v.id)}" data-pays="0">امسح الزيارة واسيب الدفعات</button>
      <button class="btn ghost" type="button" data-act="closeModal">رجوع</button>
    </div>`
    : `<p class="hint" style="margin:0 0 10px">مفيش دفعات مربوطة بالزيارة دي.</p>
    <div class="wrap" style="gap:8px">
      <button class="btn danger" type="button" data-act="delVisitConfirm" data-id="${esc(v.id)}" data-pays="0">امسح الزيارة</button>
      <button class="btn ghost" type="button" data-act="closeModal">رجوع</button>
    </div>`}`);
}

function deleteVisitNow(id, withPayments) {
  const pays = storedPayments().filter(p => p.visitId === id);
  if (withPayments) {
    pays.forEach(p => delRec('payments', p.id));
  } else {
    // مش بنسيب رقم زيارة ممسوحة معلّق في الدفعة
    pays.forEach(p => patchRec('payments', p.id, { visitId: '' }));
  }
  delRec('visits', id);
  closeModal(); render();
  toast(withPayments && pays.length ? 'الزيارة و' + pays.length + ' دفعة اتمسحوا' : 'الزيارة اتمسحت');
}

function cancelBookingModal(id) {
  const b = db.bookings.find(x => x.id === id);
  if (!b) return;
  openModal('إلغاء الحجز', `
    <p class="small" style="margin:0 0 6px"><b>${esc(b.patientName)}</b> — ${dmy(b.date)} · ${fmtTime(b.time)}</p>
    <p class="hint" style="margin:0 0 12px">الحجز هيفضل في سجل اليوم، بس هيخرج من طابور النهاردة ومن العدّادات.</p>
    <div class="wrap" style="gap:8px">
      <button class="btn ghost" type="button" data-act="cancelConfirm" data-id="${esc(b.id)}" data-kind="noshow">لم يحضر</button>
      <button class="btn danger" type="button" data-act="cancelConfirm" data-id="${esc(b.id)}" data-kind="cancelled">ملغي</button>
    </div>
    <p class="hint" style="margin:10px 0 0">«لم يحضر» = كان متوقع ومجاش. «ملغي» = اتلغى قبل الميعاد.</p>
    <div class="modal-foot"><button class="btn ghost" type="button" data-act="closeModal">رجوع</button></div>`);
}
// المتابعة اللي الحجز ده طلع منها — من fromFollowup على الحجز، أو bookingId على المتابعة
// الصفحة بتكتب fromFollowup = id المتابعة. التطبيق بيكتب true في نفس الحقل، وtrue معناها
// «جاي من متابعة» بس مش عارفين أنهي واحدة — فبنروح للربط العكسي (bookingId على المتابعة)،
// وبعدها لمطابقة واحدة مش لبس فيها: نفس المريض، ومتابعة اتعلّمت «حضر» في نفس دقايق إنشاء الحجز.
// لو فيه أكتر من واحدة، منخمّنش — بنرجّع null وبنسيب الشاشة تقول الحقيقة.
function bookingSourceFollowup(b) {
  if (!b) return null;
  const key = b.fromFollowup;
  if (typeof key === 'string' && key) {
    const f = db.followups.find(x => x.id === key);
    if (f) return f;
  }
  const byLink = db.followups.find(x => x.bookingId === b.id);
  if (byLink) return byLink;
  if (!key) return null;
  const madeAt = Date.parse(b.createdAt || '');
  if (isNaN(madeAt)) return null;
  const near = db.followups.filter(f => f && f.patientId === b.patientId
    && f.lastAction === 'attended' && f.lastActionAt
    && Math.abs(Date.parse(f.lastActionAt) - madeAt) <= 5 * 60 * 1000);
  return near.length === 1 ? near[0] : null;
}
// جاي من متابعة أصلًا؟ (حتى لو الربط ناقص) — للكلام اللي في شاشة الحذف بس
function bookingCameFromFollowup(b) {
  if (!b) return false;
  return !!b.fromFollowup || db.followups.some(x => x.bookingId === b.id);
}

function deleteBookingModal(id) {
  const b = db.bookings.find(x => x.id === id);
  if (!b) return;
  const visits = db.visits.filter(v => v.bookingId === id);
  const fus = db.followups.filter(f => f.bookingId === id);
  const src = bookingSourceFollowup(b);
  const pays = storedPayments().filter(p => visits.some(v => v.id === p.visitId));
  openModal('حذف الحجز', `
    <p class="small" style="margin:0 0 6px"><b>${esc(b.patientName)}</b> — ${dmy(b.date)} · ${fmtTime(b.time)}</p>
    ${src ? `<p class="hint" style="margin:0 0 8px">الصف ده جاي من متابعة${src.note ? ' (' + esc(src.note) + ')' : ''} — لو مسحته: الحجز يتمسح من الطابور والعدّادات، والمتابعة ترجع لقايمة المتابعات مستحقة زي ما كانت.</p>`
      : bookingCameFromFollowup(b) ? `<p class="hint" style="margin:0 0 8px">الصف ده جاي من متابعة، بس الربط بينهم ناقص (اتعمل من نسخة قديمة من التطبيق). لو مسحته: الحجز يتمسح من الطابور والعدّادات، والمتابعة مش هترجع لوحدها — ترجّعها من ملف المريض.</p>`
      : `<p class="hint" style="margin:0 0 8px">هيتمسح خالص: هيخرج من طابور النهاردة، ومن العدّادات، ومن التقارير.</p>`}
    ${!src && fus.length ? `<p class="hint" style="margin:0 0 8px">ومعاه ${fus.length === 1 ? 'متابعة واحدة' : fus.length + ' متابعات'} اتعملوا من الحجز ده.</p>` : ''}
    ${visits.length ? `<p class="hint" style="margin:0 0 8px">الزيارة اللي اتسجلت منه بتفضل في سجل المريض — هي حساب، مش ميعاد.${pays.length ? ` وفيه ${pays.length} دفعة متسجلة عليها، مش هتتمسح.` : ''}</p>` : ''}
    <p class="hint" style="margin:0 0 12px">المريض ودفعاته ما بيتلمسوش.</p>
    <div class="wrap" style="gap:8px">
      <button class="btn danger" type="button" data-act="delBookingConfirm" data-id="${esc(b.id)}">امسح الحجز</button>
      <button class="btn ghost" type="button" data-act="closeModal">رجوع</button>
    </div>`);
}

function deleteBookingNow(id) {
  const b = db.bookings.find(x => x.id === id);
  if (!b) { closeModal(); return; }
  const name = b.patientName;
  const src = bookingSourceFollowup(b);
  // صف جاي من متابعة: المتابعة ترجع مستحقة زي ما كانت — مش بتتمسح مع الحجز
  if (src) {
    patchRec('followups', src.id, {
      date: b.date || todayISO(), done: false, doneAt: '', cancelled: false, bookingId: '',
      lastAction: '', rolledNote: ''
    });
  } else {
    db.followups.filter(f => f.bookingId === id).forEach(f => delRec('followups', f.id));
  }
  // الزيارة بتفضل (حساب)، بس بيتشال منها رقم الحجز عشان مايفضلش صف بيشاور على ممسوح
  db.visits.filter(v => v.bookingId === id).forEach(v => patchRec('visits', v.id, { bookingId: '' }));
  delRec('bookings', id);
  closeModal(); render();
  toast(src ? 'الحجز اتحذف — والمتابعة رجعت للقايمة'
    : bookingCameFromFollowup(b) ? 'الحجز اتحذف — والمتابعة محتاجة ترجعها من ملف المريض'
    : 'الحجز اتحذف — ' + name);
}

function bookingModal(id) {
  const b = id ? db.bookings.find(x => x.id === id) : null;
  const date = b ? b.date : state.bookingDate;
  const items = b ? recItems(b) : [];
  const disc = b ? recDiscount(b) : 0;
  const pat = b ? patientById(b.patientId) : null;
  openModal(b ? 'تعديل الحجز' : 'حجز جديد', `
  <form data-form="booking" data-id="${b ? b.id : ''}">
    <label class="field"><span>مريض موجود</span>
      ${patientPickerHTML(b ? b.patientId : '')}</label>
    <div class="field-row">
      <label class="field"><span>أو اسم مريض جديد</span><input name="newName" placeholder="اسم المريض"></label>
      <label class="field"><span>رقم الواتساب</span><input name="newPhone" inputmode="tel" dir="ltr" value="${esc((pat && pat.phone) || '')}" placeholder="01xxxxxxxxx"></label>
    </div>
    <label class="field"><span>العنوان (اختياري)</span><input name="address" value="${esc((pat && pat.address) || '')}" placeholder="عنوان المريض"></label>
    ${svcEditorHTML(items, disc, { noPrice: !can('accounts') })}
    <div class="field-row">
      ${dateFieldHTML('date', date, 'التاريخ')}
      <label class="field"><span>الوقت</span><input name="time" type="time" value="${b ? b.time : '16:00'}" data-time12><small class="hint time12-hint">${fmtTime(b ? b.time : '16:00')}</small></label>
    </div>
    <label class="field"><span>ملاحظات</span><input name="notes" value="${b ? esc(b.notes || '') : ''}" placeholder="مثال: حشو ضرس، عنده حساسية…"></label>
    <div class="modal-foot"><button class="btn" type="submit">${b ? 'حفظ التعديل' : 'حفظ الحجز'}</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
  svcRecalc(document.querySelector('#modalBody [data-svc-editor]'));
}

/* ---------- patient ---------- */
function patientModal(id) {
  const p = id ? patientById(id) : null;
  openModal(p ? 'تعديل بيانات المريض' : 'مريض جديد', `
  <form data-form="patient" data-id="${p ? p.id : ''}">
    <label class="field"><span>الاسم</span><input name="name" value="${p ? esc(p.name) : ''}" required></label>
    <div class="field-row">
      <label class="field"><span>رقم الموبايل / واتساب</span><input name="phone" inputmode="tel" dir="ltr" value="${p ? esc(p.phone || '') : ''}" placeholder="01xxxxxxxxx"></label>
      <label class="field"><span>العنوان (اختياري)</span><input name="address" value="${p ? esc(p.address || '') : ''}" placeholder="عنوان المريض"></label>
    </div>
    <label class="field"><span>ملاحظات طبية</span><textarea name="notes" placeholder="حساسية، أمراض مزمنة، ملاحظات">${p ? esc(p.notes || '') : ''}</textarea></label>
    <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}

/* ---------- visit ---------- */
function visitModal(pid) {
  const bal = patientBalance(pid);
  const canMoney = can('accounts');
  const bossMoney = (currentUser() || {}).role === 'admin';
  openModal('زيارة / خدمة جديدة', `
  <form data-form="visit" data-id="${esc(pid)}">
    ${svcEditorHTML([], 0, { noPrice: !canMoney, lockPrice: canMoney && !bossMoney })}
    <div class="field-row">
      ${dateFieldHTML('date', todayISO(), 'التاريخ')}
      ${canMoney ? `<label class="field"><span>دفع الآن (اختياري)</span><input name="paid" type="number" step="1" min="0" placeholder="0"></label>
      <label class="field"><span>طريقة الدفع</span><select name="method"><option>كاش</option><option>إنستاباي</option><option>محفظة</option><option>فودافون كاش</option><option>اتصالات كاش</option><option>أورنج كاش</option><option>WE Pay</option><option>تحويل بنكي</option></select></label>` : ''}
    </div>
    <label class="field"><span>ملاحظات</span><input name="notes" placeholder="تفاصيل العلاج"></label>
    <p class="hint">${canMoney ? 'الرصيد الحالي على المريض: ' + (bal > 0 ? money(bal) : 'مسدد') : 'الحساب بيتسجل عند المدير.'}</p>
    ${canMoney && (currentUser() || {}).role !== 'admin' ? `<p class="hint">الدفعة اللي هتتسجل من هنا بتستنى تأكيد الدكتور قبل ما تدخل حساب المريض.</p>` : ''}
    <div class="modal-foot"><button class="btn" type="submit">حفظ الزيارة</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
  svcRecalc(document.querySelector('#modalBody [data-svc-editor]'));
}

/* ---------- payment ---------- */
function paymentModal(pid) {
  const bal = pid ? Math.max(0, patientBalance(pid)) : 0;
  const u = currentUser() || {};
  const assistant = u.role !== 'admin';
  openModal('تسجيل دفعة', `
  <form data-form="payment" data-id="${pid || ''}">
    <label class="field"><span>المريض</span>
      ${patientPickerHTML(pid || '')}</label>
    <div class="field-row">
      <label class="field"><span>المبلغ</span><input name="amount" type="number" step="1" min="1" value="${bal ? bal : ''}" required></label>
      ${dateFieldHTML('date', todayISO(), 'التاريخ')}
    </div>
    <div class="field-row">
      <label class="field"><span>طريقة الدفع</span>
        <select name="method"><option>كاش</option><option>إنستاباي</option><option>محفظة</option><option>فودافون كاش</option><option>اتصالات كاش</option><option>أورنج كاش</option><option>WE Pay</option><option>تحويل بنكي</option></select></label>
      <label class="field"><span>ملاحظات</span><input name="note" placeholder="اختياري"></label>
    </div>
    ${assistant ? `<p class="hint" style="margin-top:0">المبلغ بيتحفظ على طول، وبيبان «مدفوع — بانتظار التأكيد». مابيتحسبش في أي رصيد ولا في حساب المريض لحد ما الدكتور يأكّده.</p>` : ''}
    <div class="modal-foot"><button class="btn" type="submit">${assistant ? 'حفظ — بانتظار التأكيد' : 'حفظ الدفعة'}</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}

/* تعديل مبلغ دفعة — الدكتور في أي وقت (قبل التأكيد وبعده)، والمساعد على مدخله هو
   وطول ما هو بانتظار التأكيد. التعديل مابيغيّرش حالة الدفعة: المستنية تفضل مستنية. */
function payEditModal(id) {
  const x = db.payments.find(y => y.id === id);
  if (!x) return toast('مش لاقي الدفعة دي — حدّث الصفحة وجرّب تاني');
  if (!payEditable(x)) return toast('الدفعة دي مش بتاعتك أو اتأكدت خلاص — التعديل للدكتور');
  const methods = ['كاش', 'إنستاباي', 'محفظة', 'فودافون كاش', 'اتصالات كاش', 'أورنج كاش', 'WE Pay', 'تحويل بنكي'];
  const cur = String(x.method || 'كاش');
  openModal('تعديل دفعة — ' + patientName(x.patientId), `
  <form data-form="payEdit" data-id="${esc(x.id)}">
    <p class="hint" style="margin-top:0">${isPendingPayment(x)
      ? 'الدفعة لسه بانتظار تأكيد الدكتور — تعديلك بيتحفظ على طول، وحالتها تفضل «بانتظار التأكيد».'
      : 'الدفعة مؤكدة — تعديلك بيغيّر حساب المريض على طول.'}</p>
    <div class="field-row">
      <label class="field"><span>المبلغ</span><input name="amount" type="number" step="1" min="0" value="${esc(Number(x.amount) || 0)}" required></label>
      <label class="field"><span>طريقة الدفع</span><select name="method">${methods.map(m => `<option ${cur === m ? 'selected' : ''}>${m}</option>`).join('')}${methods.indexOf(cur) < 0 ? `<option selected>${esc(cur)}</option>` : ''}</select></label>
    </div>
    <div class="modal-foot"><button class="btn" type="submit">حفظ التعديل</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}

/* ---------- تعديل الفلوس: أسعار الزيارات وقيم المدفوعات ---------- */
// مبلغ السطر: input قابل للتعديل، أو نص ثابت (سعر الزيارة عند المساعد)
function moneyRowAmt(r) {
  const cell = r.querySelector('.mr-amt');
  if (!cell) return 0;
  if (cell.value !== undefined && cell.value !== null) return num(cell.value);
  return num(cell.dataset ? cell.dataset.val : 0);
}
// «فيه كذا مستني تأكيد — مش داخل في الحساب» تحت معاينة الأرقام
function pendingSumNote(form) {
  let n = 0, t = 0;
  Array.from(form.querySelectorAll('.money-row')).forEach(r => {
    if (r.dataset.kind !== 'pay') return;
    if (r.dataset.payStatus && r.dataset.payStatus !== 'pending') return;
    if (!r.dataset.payStatus) return;
    n++; t += moneyRowAmt(r);
  });
  if (!n) return '';
  return '<br><small class="muted">وفيه ' + n + ' دفعة بانتظار تأكيد بإجمالي ' + money(t) + ' — مش محسوبة فوق لحد ما تتأكد.</small>';
}
function moneyPreview(form) {
  if (!form) return;
  let chg = 0, paid = 0, disc = 0;
  Array.from(form.querySelectorAll('.money-row')).forEach(r => {
    const amt = moneyRowAmt(r);
    if (r.dataset.kind === 'visit') chg += amt;
    else if (r.dataset.kind === 'disc') disc += amt;
    // الدفعة اللي لسه بانتظار التأكيد (أو مرفوضة) مش فلوس لسه — ماتدخلش في المعاينة،
    // وإلا الشاشة تقول رقم غير الرصيد اللي فوقها.
    else if (!r.dataset.payStatus || r.dataset.payStatus === 'confirmed') paid += amt;
  });
  const bal = Math.round((chg - paid - disc) * 100) / 100;
  const el = form.querySelector('#moneySum');
  if (!el) return;
  el.innerHTML = 'الخدمات ' + money(chg) + ' − المدفوع ' + money(paid) +
    (disc > 0.001 ? ' − الخصم ' + money(disc) : '') + ' = ' +
    (bal > 0.001 ? '<b class="due-text">عليه ' + money(bal) + '</b>'
      : bal < -0.001 ? '<b class="ok-text">له ' + money(Math.abs(bal)) + '</b>'
        : '<b class="ok-text">مسدد</b>') + pendingSumNote(form);
}
function moneyModal(pid) {
  const p = patientById(pid);
  if (!p) return;
  const visits = patientVisits(pid);
  // الزيارة مالهاش زرار حذف في الشاشة دي — ليها واحد بس: جدول الزيارات في الملف،
  // والتأكيد بتاعه بيقول الدفعات هتعمل إيه. الشاشة دي للأرقام بس، والحفظ مابيمسحش أي زيارة.
  // **المدفوعات** (قرار الدكتور ٢/١): المدير بيشوف كل الدفعات ويعدّل أي واحدة في أي وقت.
  // المساعد بيشوف مدخلاته هو اللي لسه بانتظار التأكيد بس — مدخل غيره مش بيظهر أصلًا،
  // فمستحيل يتعدّل أو يتمسح من هنا بالغلط.
  const moneyBoss = (currentUser() || {}).role === 'admin';
  const pays = patientPaymentsAll(pid).filter(x => payEditable(x));
  const discs = patientDiscounts(pid);
  const bal = patientBalance(pid);
  const methods = ['كاش', 'إنستاباي', 'محفظة', 'فودافون كاش', 'اتصالات كاش', 'أورنج كاش', 'WE Pay', 'تحويل بنكي'];
  openModal((moneyBoss ? 'تعديل الفلوس — ' : 'أرقام الحساب — ') + p.name, `
  <form data-form="money" data-id="${esc(pid)}">
    <p class="hint" style="margin-top:0">${moneyBoss ? 'غيّر أي مبلغ من هنا — سعر الزيارة أو قيمة الدفعة — والرصيد بيتحسب من جديد لوحده.' : 'أرقام الحساب للعرض. سعر الزيارة والخصومات للدكتور، وانت بتعدّل دفعاتك اللي لسه بانتظار التأكيد.'}
      الرصيد دلوقتي: ${bal > 0.001 ? 'عليه ' + money(bal) : bal < -0.001 ? 'له ' + money(Math.abs(bal)) : 'مسدد'}.</p>
    <div class="money-sec">الزيارات (${visits.length})</div>
    ${visits.length ? visits.map(v => `<div class="money-row" data-kind="visit" data-id="${esc(v.id)}">
      <span class="mr-name">${esc(recNames(v) || v.serviceName || 'خدمة')}${recDiscount(v) > 0 ? `<span class="mr-sub">خصم ${money(recDiscount(v))}</span>` : ''}</span>
      <span class="mr-date">${dmy(v.date)}</span>
      ${moneyBoss ? `<input class="mr-amt" type="number" step="1" min="0" inputmode="numeric" value="${esc(Number(v.price) || 0)}" aria-label="سعر الزيارة">`
        : `<span class="mr-amt mr-amt-static" data-val="${esc(Number(v.price) || 0)}" aria-label="سعر الزيارة">${money(v.price)}</span>`}
      <span class="mr-spacer" aria-hidden="true"></span>
    </div>`).join('') : `<div class="empty-act">
      <p class="muted small">مفيش زيارات لسه على المريض ده.</p>
      <button class="btn" type="button" data-act="addVisit" data-id="${esc(pid)}">+ زيارة / خدمة</button>
    </div>`}
    <div class="money-sec">الخصومات (${discs.length})</div>
    ${discs.length ? discs.map(x => `<div class="money-row" data-kind="disc" data-id="${esc(x.id)}">
      <span class="mr-name">${esc(x.note || 'خصم')}</span>
      <span class="mr-date">${dmy(x.date)}</span>
      ${moneyBoss ? `<input class="mr-amt" type="number" step="1" min="0" inputmode="numeric" value="${esc(Number(x.amount) || 0)}" aria-label="قيمة الخصم">
      <button class="icon-btn mr-del" type="button" data-act="moneyDel" aria-label="امسح الخصم">${icon('trash', 15)}</button>`
        : `<span class="mr-amt mr-amt-static" data-val="${esc(Number(x.amount) || 0)}" aria-label="قيمة الخصم">${money(x.amount)}</span><span class="mr-spacer" aria-hidden="true"></span>`}
    </div>`).join('') : `<div class="empty-act">
      <p class="muted small">مفيش خصومات.</p>
      ${moneyBoss ? `<button class="btn soft" type="button" data-act="addDiscount" data-id="${esc(pid)}">+ خصم</button>` : ''}
    </div>`}
    <div class="money-sec">المدفوعات (${pays.length})${moneyBoss ? '' : ' — مدخلاتك اللي بانتظار التأكيد بس'}</div>
    ${pays.length ? pays.map(x => `<div class="money-row" data-kind="pay" data-pay-status="${payStatus(x)}" data-id="${esc(x.id)}">
      <select class="mr-method" aria-label="طريقة الدفع">${methods.map(m => `<option ${String(x.method || 'كاش') === m ? 'selected' : ''}>${m}</option>`).join('')}${methods.indexOf(String(x.method || 'كاش')) < 0 ? `<option selected>${esc(x.method || 'كاش')}</option>` : ''}</select>
      <span class="mr-date">${dmy(x.date)}${isPendingPayment(x) ? '<br><span class="pill warn">بانتظار التأكيد</span>' : isRejectedPayment(x) ? '<br><span class="pill danger">مرفوض</span>' : ''}</span>
      <input class="mr-amt" type="number" step="1" min="0" inputmode="numeric" value="${esc(Number(x.amount) || 0)}" aria-label="قيمة الدفعة">
      <button class="icon-btn mr-del" type="button" data-act="moneyDel" aria-label="امسح الدفعة">${icon('trash', 15)}</button>
    </div>`).join('') : `<div class="empty-act">
      <p class="muted small">${moneyBoss ? 'مفيش مدفوعات لسه.' : 'مفيش مدفوعات ليك مستنية التأكيد.'}</p>
      <button class="btn soft" type="button" data-act="addPayment" data-id="${esc(pid)}">+ دفعة</button>
    </div>`}
    <p class="hint" id="moneySum" style="margin-top:12px"></p>
    <p class="hint">${moneyBoss ? 'لو محتاج تغيّر الخدمة نفسها، امسح الزيارة من جدول الزيارات في الملف وضيفها من جديد — هنا بيتعدل المبلغ بس. علامة 🗑 على الدفعات والخصومات بتشيل السطر، والحفظ بيطبّق كل اللي في الشاشة.' : 'الحفظ بيطبّق تعديلك على دفعاتك اللي بانتظار التأكيد بس. سعر الزيارة والخصومات للدكتور.'}</p>
    <div class="modal-foot"><button class="btn" type="submit">حفظ التعديلات</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
  moneyPreview(document.querySelector('#modalBody form[data-form=money]'));
}

/* ---------- خصم على ملف المريض ---------- */
function discountModal(pid, id) {
  const p = patientById(pid);
  if (!p) return;
  const x = id ? (db.discounts || []).find(d => d.id === id) : null;
  const bal = patientBalance(pid);
  openModal(x ? 'تعديل الخصم — ' + p.name : 'خصم على ' + p.name, `
  <form data-form="discount" data-id="${esc(pid)}" data-edit="${x ? x.id : ''}">
    <p class="hint" style="margin-top:0">الخصم بيتخصم من اللي على المريض وبيظهر في كشف الحساب بسطر لوحده.
      ${bal > 0.001 ? 'اللي عليه دلوقتي: ' + money(bal) : bal < -0.001 ? 'ليه عنده: ' + money(Math.abs(bal)) : 'حسابه مسدد.'}</p>
    <div class="field-row">
      <label class="field"><span>مبلغ الخصم (ج.م)</span><input name="amount" type="number" step="1" min="1" inputmode="numeric" value="${x ? Number(x.amount) || 0 : ''}" placeholder="0" required></label>
      ${dateFieldHTML('date', x ? x.date : todayISO(), 'تاريخ الخصم')}
    </div>
    <label class="field"><span>السبب (اختياري)</span><input name="note" value="${x ? esc(x.note || '') : ''}" placeholder="مثال: خصم متابعة / سماح"></label>
    <div class="modal-foot"><button class="btn" type="submit">حفظ الخصم</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}

/* ---------- checkout a booking ---------- */
// ملخص الحساب: السعر ناقص اللي اتدفع = الباقي، وده اللي بيتسجل مديونية على المريض
function checkoutSumHTML(price, paid, settled, pbal, gross, disc) {
  const p = Math.round((Number(price) || 0) * 100) / 100;
  const q = Math.round((Number(paid) || 0) * 100) / 100;
  const left = Math.round((p - q) * 100) / 100;
  const bal = Math.round((Number(pbal) || 0) * 100) / 100;
  const g = Math.round((Number(gross) || 0) * 100) / 100;
  const dc = Math.round((Number(disc) || 0) * 100) / 100;
  const visitPart = Math.min(dc, g);
  const extraPart = Math.round((dc - visitPart) * 100) / 100;
  // خصم أكبر من سعر الزيارة: الجزء الزايد بيتسجل خصم على حساب المريض
  if (dc > 0 && extraPart > 0) {
    const rest = Math.round((bal - extraPart) * 100) / 100;
    return `<p class="hint ok-text" id="ckSum">الخصم <b>${money(dc)}</b>: ${money(visitPart)} على الزيارة و<b>${money(extraPart)}</b> على حساب المريض القديم — ${rest > 0.001 ? 'يفضل عليه <b>' + money(rest) + '</b>' : 'الحساب يبقى مسدد'}${q > 0.001 ? ' (بعد الدفعة ' + money(q) + ')' : ''}.</p>`;
  }
  // متابعة من غير سعر: الزيارة بتتسجل من غير فلوس، والدفعة بتتخصم من حساب المريض
  if (!p) {
    if (q > 0) {
      const after = Math.round((bal - q) * 100) / 100;
      return `<p class="hint" id="ckSum">الزيارة هتتسجل من غير سعر، و<b>${money(q)}</b> هتتخصم من حساب المريض${
        after > 0.001 ? ' — الباقي عليه <b>' + money(after) + '</b>' : bal > 0.001 ? ' — الحساب مسدد' : ''}.</p>`;
    }
    if (dc > 0 && g > 0) return `<p class="hint ok-text" id="ckSum">الخصم <b>${money(dc)}</b> غطّى الحساب كله — الزيارة هتتسجل <b>مسددة بالخصم</b>، مش مجانية.</p>`;
    return settled
      ? `<p class="hint ok-text" id="ckSum">الحساب مسدد — دوس «تم» وخلاص، مش محتاج تحط أي حاجة.</p>`
      : `<p class="hint" id="ckSum">من غير سعر — لو حصلت فلوس اكتبها في «دفع الآن» وهتتخصم من حسابه، ولو سبتها فاضية الزيارة هتتحسب مجانية.</p>`;
  }
  if (left <= 0) return `<p class="hint ok-text" id="ckSum">الحساب مسدد بالكامل${dc > 0 ? ` — بعد خصم <b>${money(dc)}</b>` : ''}.</p>`;
  return `<p class="hint" id="ckSum">الباقي <b>${money(left)}</b> هيتسجل مديونية على حساب المريض${dc > 0 ? ` (بعد خصم ${money(dc)} من ${money(g)})` : ''}.</p>`;
}
function svcGrossFromBox(form) {
  const ed = form && form.querySelector('[data-svc-editor]');
  if (!ed) return 0;
  let g = 0;
  Array.from(ed.querySelectorAll('.svc-price')).forEach(function (i) {
    const v = String(i.value || '').trim();
    if (v !== '') g += num(v);
  });
  return Math.round(g * 100) / 100;
}
function refreshCheckoutSum(form) {
  const box = form && form.querySelector('#ckSum');
  if (!box) return;
  const pr = form.querySelector('[name=price]');
  const pa = form.querySelector('[name=paid]');
  const dInp = form.querySelector('[data-svc-editor] [name=discount]');
  box.outerHTML = checkoutSumHTML(pr ? pr.value : 0, pa ? pa.value : 0, form.dataset.settled === '1', form.dataset.pbal,
    svcGrossFromBox(form), dInp ? num(dInp.value) : 0);
}
// الميعاد الجاي في شاشة الدفع: نفس خانة الميعاد اللي في نافذة المتابعة — بيتحدد بإيده
// فاضي = مفيش متابعة جديدة (ولو فيه متابعة قايمة، بتفضل زي ما هي إلا لو دوس «إلغاء المتابعة»)
function ckFollowupHTML(pid) {
  const open = (db.followups || []).find(f => f && f.patientId === pid && !f.done && !f.cancelled);
  const iso = open ? isoOf(open.date) : '';
  return `<div class="ck-fu" data-has-fu="${open ? '1' : '0'}" style="margin-top:12px;padding-top:10px;border-top:1px solid var(--line)">
    <b>الميعاد الجاي (متابعة)</b>
    <p class="hint" style="margin:4px 0 8px">${open
      ? 'عنده متابعة قايمة يوم ' + dmy(iso) + ' — غيّرها من هنا أو سيبها زي ما هي.'
      : 'لو عايز متابعة، حدد الميعاد. لو سيبته فاضي، مفيش متابعة.'}</p>
    <label class="field"><span>تاريخ الميعاد الجاي</span>
      <input type="text" inputmode="numeric" dir="ltr" autocomplete="off" placeholder="اختياري — يوم/شهر/سنة" value="${esc(dmy(iso))}" data-act="ckFuText" id="ckFuText">
      <input type="hidden" name="fuDate" value="${esc(iso)}"></label>
    <div class="fu-seg" id="ckFuSeg">
      ${FU_EVERY_OPTS.map(n => `<button type="button" data-act="ckFuEvery" data-days="${esc(n)}">${fuAfterLabel(n)}</button>`).join('')}
      <button type="button" data-act="ckFuClear">${open ? 'إلغاء المتابعة' : 'بدون متابعة'}</button>
    </div>
    <div class="hint" id="ckFuHint"></div>
  </div>`;
}
function updateCkFuHint(form) {
  const hint = form && form.querySelector('#ckFuHint');
  if (!hint) return;
  const hid = form.querySelector('input[name=fuDate]');
  const iso = hid ? hid.value : '';
  if (iso) { hint.textContent = 'الميعاد الجاي ' + dmy(iso); return; }
  hint.textContent = form.dataset.fuCancel === '1'
    ? 'المتابعة القايمة هتتلغي'
    : 'مفيش متابعة — الزيارة بتتسجل من غير ميعاد جديد';
}
function checkoutModal(bid) {
  const b = db.bookings.find(x => x.id === bid);
  if (!b) return;
  const fuSvc = (db.services || []).find(s => svcKey(s.name) === svcKey('متابعة'));
  const hadVisits = patientVisits(b.patientId).length > 0 || patientCharges(b.patientId) > 0.001;
  // الحجز اللي جاي من «حضر» في المتابعات = متابعة، وكذلك لو الخدمة نفسها «متابعة»،
  // وكذلك المريض اللي ليه زيارات قبل كده ومفيش خدمة متحددة في الحجز: ده بياخد متابعة مش كشف جديد.
  const fuByName = svcKey(b.serviceName || '') === svcKey('متابعة');
  const isFollowup = !!b.fromFollowup || fuByName || (!recItems(b).length && hadVisits);
  // الخدمات جاية من الحجز بسعرها؛ لو حجز قديم من غير سعر بنجيب سعر القايمة
  let items = recItems(b).map(i => {
    if (!i.price && i.serviceId) {
      const sc = serviceById(i.serviceId);
      if (sc && Number(sc.price) > 0) return Object.assign({}, i, { price: Number(sc.price) });
    }
    return i;
  });
  // سطر «متابعة» بيتحط لوحده — الدكتور مش مطالب يختار خدمة عشان يسجل متابعة
  if (!items.length && isFollowup) {
    items = [{ serviceId: fuSvc ? fuSvc.id : '', name: 'متابعة', price: fuSvc ? (Number(fuSvc.price) || 0) : 0 }];
  }
  const disc = recDiscount(b);
  const gross = Math.round(sum(items, i => i.price) * 100) / 100;
  const net = Math.round(Math.max(0, gross - disc) * 100) / 100;
  const pbal = patientBalance(b.patientId);
  const pchg = patientCharges(b.patientId);
  // «مسدد» معناها إن الحساب مغطّي: يا إما فيه خدمات سابقة اتسددت، يا إما فيه رصيد دائن
  // (دفع مقدم) بيكفي الزيارة دي — قبل كده الدفع المقدم مكانش بيتحسب فكان بيقترح دفعة تانية.
  const credit = Math.max(0, -pbal);
  const settled = (pbal <= 0.001 && pchg > 0.001) || (net > 0 && credit >= net - 0.001);
  const canMoney = can('accounts');   // مينفعش حد من غير صلاحية الحسابات يشوف أو يسجّل أي مبلغ هنا
  const pState = !canMoney ? `<b class="muted">الحساب بيتسجل عند المدير</b>`
    : pbal > 0.001 ? `<b class="due-text">عليه&nbsp;${money(pbal)}</b>`
    : pbal < -0.001 ? `<b class="ok-text">له&nbsp;${money(Math.abs(pbal))}</b>`
    : pchg > 0.001 ? `<b class="ok-text">مسدد</b>` : `<b class="muted">لسه محصلش عليه حساب</b>`;
  const kindNote = isFollowup
    ? (b.fromFollowup ? 'الحجز ده متابعة — مش محتاج تختار خدمة، اكتب اللي اتحصل في «دفع الآن».'
      : 'المريض ده عنده زيارات قبل كده — الزيارة هتتسجل متابعة، مش كشف جديد.')
    : 'مريض أول مرة — اختار الخدمة من «ضيف خدمة» والسعر بيتحسب لوحده.';
  openModal('خلص الحساب — ' + b.patientName, `
  <form data-form="checkout" data-id="${esc(b.id)}" data-settled="${settled ? '1' : '0'}" data-pbal="${esc(pbal)}">
    <p class="hint" style="margin-top:0">حساب المريض دلوقتي: ${pState}</p>
    <div class="ck-kind"><span class="pill ${isFollowup ? 'warn' : 'info'}">${isFollowup ? 'متابعة' : 'كشف جديد'}</span>
      <small class="muted">${kindNote}</small></div>
    ${svcEditorHTML(items, disc, { noPrice: !canMoney, lockPrice: canMoney && (currentUser() || {}).role !== 'admin' })}
    ${canMoney ? `<div class="field-row">
      <label class="field"><span>دفع الآن</span>
        <input name="paid" type="number" step="1" min="0" value="${settled ? '' : (net || '')}" placeholder="0" data-act="ckPaid"></label>
      <label class="field"><span>طريقة الدفع</span>
        <select name="method"><option>كاش</option><option>إنستاباي</option><option>محفظة</option><option>فودافون كاش</option><option>اتصالات كاش</option><option>أورنج كاش</option><option>WE Pay</option><option>تحويل بنكي</option></select></label>
    </div>
    <div class="row" style="gap:6px;margin:0 0 6px">
      <button type="button" class="btn ghost sm" data-act="ckPaidAll">دفع السعر كله</button>
      <button type="button" class="btn ghost sm" data-act="ckNoPay">مدفعش حاجة</button>
    </div>
    ${checkoutSumHTML(net, settled ? 0 : net, settled, pbal, gross, disc)}` : `<p class="hint">الزيارة هتتسجل، والدفع والحساب بيتسجلوا من عند المدير.</p>`}
    ${canMoney && (currentUser() || {}).role !== 'admin' ? `<p class="hint">الدفعة اللي هتتسجل من هنا بتستنى تأكيد الدكتور قبل ما تدخل حساب المريض.</p>` : ''}
    ${can('book') ? ckFollowupHTML(b.patientId) : ''}
    <div class="modal-foot"><button class="btn" type="submit">${settled && !net ? 'تم — سجّل الزيارة (مسدد)' : 'تم — سجّل الزيارة'}</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
  svcRecalc(document.querySelector('#modalBody [data-svc-editor]'));
  updateCkFuHint(document.querySelector('#modalBody form[data-form=checkout]'));
}

/* ---------- expense ---------- */
function expenseModal(editId) {
  const rec = editId ? (db.expenses || []).find(x => x.id === editId) : null;
  const dr = state.expenseDraft || {};
  const pick = state.expenseNewCat || dr.category || '';
  const cur = rec ? (rec.category || 'أخرى') : '';
  const base = expenseCats();
  const cats = cur && base.indexOf(cur) < 0 ? base.concat([cur]) : base;
  const amount = rec ? rec.amount : dr.amount;
  const date = rec ? rec.date : (dr.date || todayISO());
  const note = rec ? (rec.note || '') : (dr.note || '');
  openModal(rec ? 'تعديل المصروف' : 'مصروف جديد', `
  <form data-form="expense" data-id="${rec ? rec.id : ''}">
    <div class="field-row">
      <label class="field"><span>النوع</span>
        <div class="row" style="gap:6px">
          <select name="category" style="flex:1">${cats.map(c => `<option ${(pick === c || (!pick && cur === c)) ? 'selected' : ''}>${esc(c)}</option>`).join('')}</select>
          <button class="icon-btn" type="button" data-act="newExpenseCat" title="نوع مصروف جديد" aria-label="نوع مصروف جديد">${icon('plus', 18)}</button>
        </div></label>
      <label class="field"><span>المبلغ</span><input name="amount" type="number" step="1" min="1" required value="${esc(amount == null ? '' : amount)}"></label>
    </div>
    <div class="field-row">
      ${dateFieldHTML('date', date, 'التاريخ')}
      <label class="field"><span>ملاحظات</span><input name="note" placeholder="اختياري" value="${esc(note)}"></label>
    </div>
    <p class="hint">علامة + جنب النوع بتضيف نوع من عندك، ويفضل محفوظ بعد كده.</p>
    <div class="modal-foot"><button class="btn" type="submit">${rec ? 'حفظ التعديل' : 'حفظ'}</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
  state.expenseDraft = null;
  state.expenseNewCat = '';
}

// إضافة نوع مصروف من عند الدكتور
function expenseCatModal() {
  openModal('نوع مصروف جديد', `
  <form data-form="expenseCat">
    <label class="field"><span>اسم النوع</span><input name="name" required placeholder="مثال: أدوات تعقيم"></label>
    <p class="hint">النوع بيتحفظ مع بيانات العيادة، وبيفضل موجود في القايمة بعد كده.</p>
    <div class="modal-foot"><button class="btn" type="submit">إضافة النوع</button>
      <button class="btn ghost" type="button" data-act="closeExpenseCat">رجوع</button></div>
  </form>`);
}

/* ---------- follow-up ---------- */
function followupModal(pid, fuId) {
  const fu = fuId ? db.followups.find(f => f.id === fuId) : null;
  const everyOpts = FU_EVERY_OPTS.slice();
  openModal(fu ? 'تعديل الميعاد — ' + patientName(pid) : 'متابعة جديدة — ' + patientName(pid), `
  <form data-form="followup" data-id="${esc(fu ? fu.id : pid)}" data-mode="${fu ? 'edit' : 'new'}">
    ${dateFieldHTML('date', fu ? fu.date : addDays(todayISO(), FU_EVERY_DEFAULT), 'الميعاد الجاي (بتحدده بإيدك)')}
    <div class="field"><span>تحديد سريع للميعاد</span>
      <div class="fu-seg" id="fuEverySeg">
        ${everyOpts.map(n => `<button type="button" data-act="fuEvery" data-days="${esc(n)}">${fuAfterLabel(n)}</button>`).join('')}
      </div>
      <div class="hint" id="fuHint" style="margin-top:8px"></div></div>
    <label class="field"><span>ملاحظات</span><input name="note" value="${fu ? esc(fu.note || '') : ''}" placeholder="مثال: مراجعة حشو / فك خيوط"></label>
    <p class="hint">الميعاد ده هو الميعاد الجاي بس — مفيش تكرار تلقائي. المريض أول ما يحضر، المتابعة بتتقفل.</p>
    <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`, { focus: false });
  const fEl = document.querySelector('#modalBody form[data-form=followup]');
  updateFuHint(fEl);
}

/* ---------- users ---------- */
function userModal() {
  openModal('إضافة مساعد', `
  <form data-form="user">
    <label class="field"><span>الاسم</span><input name="name" required></label>
    <label class="field"><span>بريد جوجل</span><input name="email" type="email" dir="ltr" required></label>
    <label class="field"><span>كلمة السر</span><input name="pass" type="password" minlength="6" required autocomplete="new-password"></label>
    <b class="small">الصلاحيات</b>
    ${ALL_PERMS.map(p => `<label class="check"><input type="checkbox" name="perm_${p.key}" ${ASSISTANT_PERMS[p.key] ? 'checked' : ''}><span>${p.label}</span></label>`).join('')}
    <div class="modal-foot"><button class="btn" type="submit">إضافة المساعد</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function permsModal(uidv) {
  const u = db.users.find(x => x.id === uidv);
  if (!u) return;
  openModal('صلاحيات ' + userLabel(u), `
  <form data-form="perms" data-id="${esc(u.id)}">
    ${ALL_PERMS.map(p => `<label class="check"><input type="checkbox" name="perm_${p.key}" ${u.perms && u.perms[p.key] ? 'checked' : ''}><span>${p.label}</span></label>`).join('')}
    <div class="modal-foot"><button class="btn" type="submit">حفظ الصلاحيات</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function serviceModal(id) {
  const s = id ? serviceById(id) : null;
  openModal(s ? 'تعديل خدمة' : 'خدمة جديدة', `
  <form data-form="service" data-id="${s ? s.id : ''}">
    <label class="field"><span>اسم الخدمة</span><input name="name" value="${s ? esc(s.name) : ''}" required></label>
    <label class="field"><span>السعر (ج.م)</span><input name="price" type="number" step="1" min="0" value="${s ? s.price : ''}" required></label>
    <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function drugModal(id) {
  const d = id ? (db.drugs || []).find(x => x.id === id) : null;
  const price = d && d.price != null && d.price !== '' ? d.price : '';
  const on = d ? d.active !== false : true;
  openModal(d ? 'تعديل الدواء' : 'دواء جديد', `
  <form data-form="drug" data-id="${d ? d.id : ''}">
    <label class="field"><span>اسم الدواء</span><input name="name" required value="${d ? esc(d.name) : ''}" placeholder="مثال: Augmentin 1g"></label>
    <label class="field"><span>الجرعة المعتادة</span><input name="dose" value="${d ? esc(d.dose || '') : ''}" placeholder="مثال: قرص كل 12 ساعة لمدة 5 أيام"></label>
    <label class="field"><span>السعر (ج.م)</span><input name="price" type="number" step="1" min="0" inputmode="numeric" value="${esc(price)}" placeholder="اختياري"></label>
    <label class="check"><input type="checkbox" name="active" ${on ? 'checked' : ''}><span>مفعّل في قايمة الأدوية</span></label>
    <p class="hint">لو الدواء وقف من عندك، شيل علامة «مفعّل» — هيفضل محفوظ، وبيتعلم «متوقف» في القايمة.</p>
    <div class="modal-foot">
      ${d ? `<button class="btn danger" type="button" data-act="delDrug" data-id="${esc(d.id)}">مسح الدواء</button>` : ''}
      <button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}

/* ---------- notifications panel ---------- */
// نقاط الحضور: خضرا لو التطبيق مفتوح دلوقتي، حمرا لو مش مفتوح، وجنبها آخر ظهور
function presenceText(info) {
  if (!info || !info.at) return 'مش فاتح — لسه مفتحش التطبيق';
  const mins = Math.floor((Date.now() - info.at) / 60000);
  const d = new Date(info.at);
  const when = dmy(todayISO(d)) + ' · ' + fmtHM(d);
  if (info.online && mins <= 2) return 'فاتح دلوقتي';
  return 'مش فاتح · آخر ظهور ' + when;
}
let presenceMap = {};
function wirePresence() {
  const dots = Array.from(document.querySelectorAll('.pres-dot'));
  if (!dots.length) return;
  const paint = () => {
    dots.forEach(dot => {
      const id = dot.dataset.pres;
      const info = presenceMap[id];
      const live = !!(info && info.online && (Date.now() - info.at) <= 150000);
      dot.classList.toggle('on', live);
      dot.classList.toggle('off', !live);
      dot.title = presenceText(info);
      const row = dot.closest('.user-row');
      const lbl = row && row.querySelector('.pres-lbl');
      if (lbl) { lbl.textContent = presenceText(info); lbl.className = 'pres-lbl ' + (live ? 'on' : 'off'); }
    });
  };
  paint();
  if (window.Cloud && Cloud.enabled && Cloud.watchPresence && !wirePresence.bound) {
    wirePresence.bound = true;
    Cloud.watchPresence(map => { presenceMap = map; paint(); });
  }
  clearInterval(wirePresence.timer);
  wirePresence.timer = setInterval(paint, 20000);
}
// سجل الإشعارات: كل تنبيه اتقال على الجهاز ده بيتسجل هنا بحالة «مقروء»،
// والجرس بيعرض السجل ده — مش قايمة مديونيات. العدّاد بتاعه من السجل نفسه.
const NOTIF_LOG_KEY = SEC_NOTIF_LOG_KEY;
function notifLogRead() {
  try { const a = JSON.parse(secGetText(NOTIF_LOG_KEY) || '[]'); return Array.isArray(a) ? a : []; } catch (e) { return []; }
}
function notifLogWrite(list) {
  try { secSetText(NOTIF_LOG_KEY, JSON.stringify((list || []).slice(0, 100))); } catch (e) {}
}
function notifLogAdd(it) {
  if (!it || !it.title) return;
  const list = notifLogRead();
  const key = String(it.key || (Date.now() + '-' + Math.random()));
  if (list.some(x => x.id === key)) return;   // نفس التنبيه ما يتكررش
  list.unshift({ id: key, t: new Date().toISOString(), title: String(it.title), body: String(it.body || ''),
                 pid: String(it.id || ''), route: String(it.route || ''), read: false });
  notifLogWrite(list);
  try { updateBell(); } catch (e) {}
}
function notifLogUnread() { return notifLogRead().filter(x => !x.read).length; }
function notifLogMarkRead(id) {
  const list = notifLogRead();
  list.forEach(x => { if (!id || x.id === id) x.read = true; });
  notifLogWrite(list);
  try { updateBell(); } catch (e) {}
}

function bellModal() {
  const over = can('accounts') ? overdueList() : [];
  const today = todayISO();
  const fus = db.followups.filter(f => !f.done && !f.cancelled && f.date <= addDays(today, 3)).sort((a, b) => a.date.localeCompare(b.date));
  const perm = (typeof Notification !== 'undefined') ? Notification.permission : 'unsupported';
  const log = notifLogRead();
  const unread = log.filter(x => !x.read).length;
  openModal('التنبيهات', `
    <div class="row"><h3 style="margin-top:0">الإشعارات (${log.length})${unread ? ' · ' + unread + ' جديد' : ''}</h3>
      ${log.length ? `<button class="btn ghost sm right" data-act="notifReadAll">علّم الكل مقروء</button>` : ''}</div>
    ${log.length ? log.map(x => `<div class="list-item list-row"${x.read ? ' style="opacity:.62"' : ''}>
      <div class="who"><b>${esc(x.title)}</b><small>${esc(x.body || '')}</small>
        <small class="muted">${esc(dmy(String(x.t || '').slice(0, 10)))} ${esc(fmtHM(x.t))}${x.read ? ' · اتقرأ' : ''}</small></div>
      <div class="row-acts">${x.pid ? `<button class="btn sm" data-act="notifOpen" data-pid="${esc(x.pid)}" data-id="${esc(x.id)}">افتح</button>` : ''}</div>
    </div>`).join('') : `<p class="muted small">مفيش إشعارات لسه — أول ما يحصل حجز أو دفعة، هتلاقيها هنا.</p>`}
    <div class="divider"></div>
    ${can('accounts') ? `<h3>${icon('alert', 18)} مديونيات متأخرة (${over.length})</h3>
    ${over.length ? over.map(o => `<div class="list-item list-row">
      <div class="who"><b>${esc(o.patient.name)}</b><small><span class="due-text">عليه ${money(o.balance)}</span> · متأخر ${o.days} يوم${o.since && o.closed && o.since === o.closed ? ' · قفل المتابعة ' + dmy(o.closed) : ''}</small></div>
      <div class="row-acts"><button class="btn sm" data-act="addPayment" data-id="${esc(o.patient.id)}">سداد</button></div></div>`).join('')
    : `<p class="muted small">مفيش متأخرات.</p>`}
    <div class="divider"></div>` : ''}
    <h3${can('accounts') ? '' : ' style="margin-top:0"'}>متابعات قريبة (${fus.length})</h3>
    ${fus.length ? fus.map(fuCard).join('') : `<p class="muted small">مفيش متابعات.</p>`}
    <div class="divider"></div>
    <div class="row wrap">
      <button class="btn ghost sm" data-act="askNotif" ${perm === 'granted' ? 'disabled' : ''}>
        ${perm === 'granted' ? '✅ تنبيهات المتصفح مفعّلة' : perm === 'denied' ? 'التنبيهات مرفوضة من إعدادات المتصفح' : '🔔 فعّل تنبيهات المتصفح'}</button>
      <span class="hint">التنبيه بيظهر أول ما تفتح التطبيق لو فيه مديونية عدّت ${num(db.settings.overdueDays) || 7} يوم.</span>
    </div>`);
}

function checkNotifications() {
  if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
  const over = overdueList();
  if (!over.length) return;
  const key = 'clinic_notif_' + todayISO();
  if (localStorage.getItem(key)) return;
  localStorage.setItem(key, '1');
  // على كروم أندرويد new Notification بيرمي خطأ («Illegal constructor») ومبيظهرش حاجة،
  // فبنعرض من الـservice worker نفسه — ده المسار الوحيد اللي بيشتغل على الموبايل.
  showLocalNotif({
    key: 'overdue-' + todayISO(),
    title: 'مديونيات متأخرة — ' + db.clinic.name,
    body: over.length + ' مريض عليهم مديونية عدّت ' + (num(db.settings.overdueDays) || 7) + ' يوم. الإجمالي ' + Math.round(over.reduce((t, o) => t + o.balance, 0)) + ' ج.م',
    route: 'accounts'
  }).catch(function () {});
}
// شارة التطبيق على أيقونة الموبايل (Badging API) — بتشتغل على المتصفحات اللي بتدعمها،
// وبنسكت لو مش مدعومة بدل ما نرمي خطأ.
function setAppBadge(n) {
  try {
    if (n > 0) {
      if (navigator.setAppBadge) { const p = navigator.setAppBadge(n); if (p && p.catch) p.catch(function () {}); }
    } else if (navigator.clearAppBadge) {
      const p = navigator.clearAppBadge(); if (p && p.catch) p.catch(function () {});
    }
  } catch (e) {}
}
function updateBell() {
  const dot = $('#bellDot');
  const btn = dot ? dot.closest('button') : null;
  // الرقم من سجل الإشعارات نفسه — مش من المديونيات، عشان يطابق اللي الجرس بيعرضه
  const n = notifLogUnread();
  if (dot) {
    dot.hidden = n === 0;
    dot.classList.toggle('num', n > 0);
    dot.textContent = n ? (n > 99 ? '99+' : String(n)) : '';
    if (btn) btn.setAttribute('aria-label', n ? 'التنبيهات — ' + n + ' متأخر' : 'التنبيهات');
  }
  setAppBadge(n);
}

/* ------------------------- تطبيع البحث العربي ------------------------- */
// نفس تطبيع التطبيق (BookingsScreen.bnorm) بالحرف: أ/إ/آ = ا، ى/ئ = ي، ة = ه،
// التشكيل والتطويل بيتشالوا، الأرقام العربية بتتحول لاتينية، والمسافات بتتوحّد.
// من غيره «احمد» مابيلاقيش «أحمد» — وده نص المرضى.
function arNorm(text) {
  let out = '';
  let lastSpace = false;
  for (const raw of String(text == null ? '' : text)) {
    let c = raw;
    let o = c.charCodeAt(0);
    if ((o >= 0x064B && o <= 0x065F) || o === 0x0670 || o === 0x0640) continue;
    if (o === 0x200B || o === 0x200C || o === 0x200D || o === 0x200E || o === 0x200F || o === 0xFEFF) continue;
    if (o === 0x0621) continue;
    if (o === 0x0623 || o === 0x0625 || o === 0x0622 || o === 0x0671) c = 'ا';
    else if (o === 0x0649 || o === 0x0626 || o === 0x06CC) c = 'ي';
    else if (o === 0x0624) c = 'و';
    else if (o === 0x0629) c = 'ه';
    else if (o === 0x06A9) c = 'ك';
    o = c.charCodeAt(0);
    if (o >= 0x0660 && o <= 0x0669) c = String.fromCharCode(48 + o - 0x0660);
    else if (o >= 0x06F0 && o <= 0x06F9) c = String.fromCharCode(48 + o - 0x06F0);
    if (/\s/.test(c) || c === '\u00A0') {
      if (out && !lastSpace) { out += ' '; lastSpace = true; }
      continue;
    }
    out += c; lastSpace = false;
  }
  return out.trim().toLowerCase();
}
/** الحروف والأرقام بس: «عبد الرحمن» و«عبدالرحمن» يبقوا حاجة واحدة. */
function arKey(text) { return arNorm(text).replace(/[^\p{L}\p{N}]/gu, ''); }
function arDigits(text) {
  const s = String(text == null ? '' : text)
    .replace(/[\u0660-\u0669]/g, d => String.fromCharCode(d.charCodeAt(0) - 0x0660 + 48))
    .replace(/[\u06F0-\u06F9]/g, d => String.fromCharCode(d.charCodeAt(0) - 0x06F0 + 48));
  return (s.match(/\d/g) || []).join('');
}
/** الرقم المصري: من غير الصفر الأول ومن غير كود الدولة. */
function arPhoneKey(text) {
  let d = arDigits(text);
  if (d.slice(0, 2) === '00') d = d.slice(2);
  if (d.slice(0, 2) === '20' && d.length > 10) d = d.slice(2);
  let i = 0;
  while (i < d.length - 1 && d[i] === '0') i++;
  return d.slice(i);
}
/** «ال» في أول الكلمة مش بتفرق: «السيد» و«سيد» نفس الاسم. */
function arNoAl(t) { return t.length > 2 && t.slice(0, 2) === 'ال' ? t.slice(2) : t; }
function arNameHit(query, name) {
  const q = arNorm(query);
  if (!q) return false;
  const n = arNorm(name);
  if (!n) return false;
  if (n.includes(q) || n.includes(arNoAl(q))) return true;
  const qk = arKey(query);
  if (qk && arKey(name).includes(qk)) return true;
  const parts = q.split(' ').filter(Boolean);
  if (parts.length > 1 && parts.every(p => n.includes(p))) return true;
  return false;
}
function arPhoneHit(query, phone) {
  const qd = arDigits(query);
  if (qd.length < 3) return false;
  const qk = arPhoneKey(qd);
  const pk = arPhoneKey(phone);
  if (!qk || !pk) return false;
  return pk.includes(qk) || (pk.length >= 7 && qk.includes(pk));
}

/* ---------------------------- GLOBAL SEARCH ---------------------------- */
// البحث في الهيدر بيتظبط حسب القسم اللي إنت فيه:
// في المرضى أو ملف المريض بيرجّع مرضى بس (اسم أو موبايل) — مفيش أدوية ولا خدمات.
function runSearch(q) {
  q = String(q || '').trim();
  if (!q) return [];
  // البحث بيرجّع المرضى بس — الأدوية والخدمات والروشتات ليهم شاشاتهم
  const out = [];
  const byPid = {};
  db.patients.forEach(p => {
    if (arNameHit(q, p.name) || arPhoneHit(q, p.phone)) {
      const bal = patientBalance(p.id);
      const row = { tag: 'مريض', label: p.name, sub: (p.phone || '') + (bal > 0 ? ' · عليه ' + Math.round(bal) + ' ج.م' : ''), route: 'patient', id: p.id };
      out.push(row);
      byPid[p.id] = row;
    }
  });
  // آخر ميعاد للمريض بيتلم على سطره — تعرف إنه عنده حجز من غير ما تدور تاني
  const lastBooking = {};
  db.bookings.forEach(b => {
    if (!byPid[b.patientId]) return;
    const key = String(b.date || '') + ' ' + String(b.time || '');
    if (!lastBooking[b.patientId] || key > lastBooking[b.patientId].key) lastBooking[b.patientId] = { key: key, b: b };
  });
  Object.keys(lastBooking).forEach(pid => {
    const b = lastBooking[pid].b;
    byPid[pid].sub += ' · حجز ' + dmy(b.date) + ' ' + fmtTime(b.time);
  });
  return out.sort((a, b) => a.label.localeCompare(b.label, 'ar')).slice(0, 24);
}

function bindSearch() {
  const input = $('#globalSearch'), box = $('#searchResults');
  if (!input) return;
  let t = null;
  input.addEventListener('input', () => {
    clearTimeout(t);
    t = setTimeout(() => {
      const res = runSearch(input.value);
      if (!input.value.trim()) { box.hidden = true; box.innerHTML = ''; return; }
      box.hidden = false;
      box.innerHTML = res.length ? res.map((r, i) => `
        <div class="sr-item" role="button" tabindex="0" data-sr="${esc(i)}">
          <span class="sr-tag">${esc(r.tag)}</span>
          <span class="sr-main"><b>${esc(r.label)}</b><small>${esc(r.sub)}</small></span>
        </div>`).join('') : `<div class="sr-empty">مفيش نتائج لـ "${esc(input.value)}"</div>`;
      box.querySelectorAll('[data-sr]').forEach(el => {
        el.onclick = () => {
          const r = res[Number(el.dataset.sr)];
          box.hidden = true; input.value = '';
          if (r.route === 'patient') nav('patient', r.id);
          else if (r.route === 'bookings') { state.bookingDate = r.date || todayISO(); nav('bookings'); }
          else if (r.route === 'prescription') nav('prescription', r.id);
          else nav(r.route);
        };
      });
    }, 130);
  });
  document.addEventListener('click', (e) => {
    if (!e.target.closest('.search-wrap')) box.hidden = true;
    if (!e.target.closest('.drug-combo')) {
      document.querySelectorAll('.drug-combo .combo-list').forEach(el => { el.hidden = true; el.innerHTML = ''; });
    }
  });
}


/* ---------------------------- مستلزمات العيادة ---------------------------- */
// قسم النواقص: كل صنف ليه استور وحالة (مطلوب ← اتطلب ← وصل). الأصناف مش بتتشال لوحدها،
// الدكتور هو اللي بيأكد اللي وصل، واللي موصلش يتحوّل للاستور التاني.
// كل استور ليه حساب: كان عليا كام + دفعت كام ← يتبقى كام، وأي دفعة بتتحسب مصروف في «المصروفات» لوحدها.
// تنبيه كل أربع وسبت ٩ بالليل، والطلب بيتجهّز كرسالة واتساب من رقم الدكتور نفسه وهو اللي يدوس إرسال.
const SEED_STORES = [
  { name: 'ديب دينت', phone: '01005493199' },
  { name: 'السواحلي', phone: '01021322716' }
];
const SUPPLY_STATUS = {
  need: { label: 'مطلوب', cls: 'danger' },
  ordered: { label: 'اتطلب', cls: 'warn' },
  arrived: { label: 'وصل', cls: 'ok' }
};
const SUPPLY_EXPENSE_CAT = 'خامات ومستلزمات';
const SUPPLY_TEMPLATE_DEFAULT = 'مساء الخير، عايز أطلب:\n{items}\nشكرًا';

function stores() { return db.stores || []; }
function storeById(id) { return stores().find(s => s.id === id) || null; }
function supplies() { return db.supplies || []; }
function supplyById(id) { return supplies().find(s => s.id === id) || null; }
function supplyState(it) { const k = (it && it.status) || 'need'; return SUPPLY_STATUS[k] || SUPPLY_STATUS.need; }
function storePays(storeId) {
  return (db.storePays || []).filter(p => p.storeId === storeId)
    .sort((a, b) => String(b.date || '').localeCompare(String(a.date || '')) || String(b.createdAt || '').localeCompare(String(a.createdAt || '')));
}
function storePaid(storeId) { return Math.round(sum(storePays(storeId), p => num(p.amount)) * 100) / 100; }
function storeOpening(storeId) { const s = storeById(storeId); return Math.round((Number(s && s.opening) || 0) * 100) / 100; }
// **مصروفات الاستور** — مصفوفة `buys` جوّه مستند الاستور (طلب الدكتور ٣١/١٢ ٦:٥٠ و٦:٥٤).
// ليه مش مجموعة جديدة: قواعد فايربيز بتسمح بالكتابة في `stores` لمن عنده «المصروفات»،
// ومجموعة جديدة كانت هتحتاج تعديل في القواعد. ومفيش مصروف في «المصروفات» لكل مصروف
// استور — الدفعة هي الفلوس الخارجة، والمصروف ده اللي اتأخر على الدكتور. كده مفيش عدّ مرتين.
const dayOf = (x) => String(x || '').slice(0, 10);
function storeBuys(storeId) {
  const s = storeById(storeId);
  return Array.isArray(s && s.buys) ? s.buys.filter(b => num(b.amount) > 0) : [];
}
function storeToday(storeId) {
  const t = todayISO();
  return Math.round(sum(storeBuys(storeId).filter(b => dayOf(b.date) === t), b => num(b.amount)) * 100) / 100;
}
// **بحساب اليوم**: «كان عليا» بيتجدد كل يوم — الرصيد اللي فضل بعد آخر دفعة، مش رقم
// الافتتاح المدفون. «دفعت» مدفوع النهاردة بس، عشان مايتخصمش مرتين.
function storeCarried(storeId) {
  const t = todayISO();
  const beforeBuys = sum(storeBuys(storeId).filter(b => dayOf(b.date) < t), b => num(b.amount));
  const beforePays = sum(storePays(storeId).filter(p => dayOf(p.date) < t), p => num(p.amount));
  return Math.round((storeOpening(storeId) + beforeBuys - beforePays) * 100) / 100;
}
function storePaidToday(storeId) {
  const t = todayISO();
  return Math.round(sum(storePays(storeId).filter(p => dayOf(p.date) === t), p => num(p.amount)) * 100) / 100;
}
function storeTotal(storeId) { return Math.round((storeCarried(storeId) + storeToday(storeId)) * 100) / 100; }
// «يتبقى» = الإجمالي − مدفوع النهاردة. وبكرة «كان عليا» = «يتبقى» بتاع النهاردة.
function storeLeft(storeId) { return Math.round((storeTotal(storeId) - storePaidToday(storeId)) * 100) / 100; }
function supplyItems(storeId) { return supplies().filter(s => s.storeId === storeId); }
function supplyPending(storeId) { return supplies().filter(s => s.storeId === storeId && ((s.status || 'need') === 'need')); }
function supplyAllPending() { return supplies().filter(s => ((s.status || 'need') === 'need')); }
function supplyTemplate() {
  const t = String((db.settings && db.settings.supplyTemplate) || '').trim();
  return t || SUPPLY_TEMPLATE_DEFAULT;
}
function supplyMessage(storeId) {
  const items = supplyPending(storeId);
  const lines = items.map(s => '- ' + s.name + ' × ' + (Number(s.qty) || 1)).join('\n');
  const t = supplyTemplate();
  return (t.indexOf('{items}') >= 0 ? t.replace(/\{items\}/g, lines) : (t + '\n' + lines)).trim();
}
// التنبيه: كل أربع وسبت الساعة 9 بالليل
// الاستورات الأساسية بتتزرع مرة واحدة، وبتتكتب للسحابة زي أي سجل عادي
// (قبل كده كانت بتتحفظ على الجهاز بس، فأول ما نسخة السحابة تنزل كانت تتمسح)
function ensureSeedStores() {
  if (!db) return 0;
  if (!can('expenses')) return 0;   // الكتابة في stores محتاجة «المصروفات» — من غيرها منحاولش أصلًا
  if (db.settings && db.settings.storesCleared) return 0;
  if (!window.Cloud || !Cloud.online) return 0;
  let n = 0;
  SEED_STORES.forEach(x => {
    const digits = String(x.phone || '').replace(/\D/g, '');
    const exists = stores().some(s2 => String(s2.phone || '').replace(/\D/g, '') === digits || s2.name === x.name);
    if (exists) return;
    addRec('stores', { name: x.name, phone: x.phone, opening: 0, seeded: true, createdAt: new Date().toISOString() });
    n++;
  });
  return n;
}
function supplyDueNow() {
  const d = new Date();
  const day = d.getDay(); // 3 = الأربع، 6 = السبت
  return (day === 3 || day === 6) && d.getHours() >= 21;
}
function supplyNextText() {
  const d = new Date();
  for (let i = 0; i < 8; i++) {
    const x = new Date(d.getTime() + i * 86400000);
    const day = x.getDay();
    if ((day === 3 || day === 6) && (i > 0 || x.getHours() < 21)) {
      // تاريخ محلي مش UTC: toISOString بين 12 و2 بالليل بيرجّع يوم فات
      return (day === 3 ? 'الأربع' : 'السبت') + ' ' + dmy(todayISO(x)) + ' الساعة 9 بالليل';
    }
  }
  return 'الأربع والسبت الساعة 9 بالليل';
}
function supplyDueText() {
  const parts = stores().map(s => {
    const n = supplyPending(s.id).length;
    return n ? s.name + ' ' + n : '';
  }).filter(Boolean);
  return parts.length ? 'محتاج تطلب: ' + parts.join(' · ') : 'مفيش أصناف مطلوبة';
}
function supplyBannerHTML() {
  if (!supplyDueNow()) return '';
  const n = supplyAllPending().length;
  if (!n) return '';
  return `<div class="card supply-due" style="margin-bottom:14px">
    <div class="row"><h3 style="margin:0">${icon('bell', 18)} النهاردة يوم طلب المستلزمات</h3></div>
    <p class="small" style="margin:6px 0 10px">${esc(supplyDueText())}</p>
    <button class="btn" data-act="nav" data-route="supplies">افتح النواقص وابعت الطلب</button>
  </div>`;
}
function supplyNavBadgeHTML() {
  if (!supplyDueNow()) return '';
  const n = supplyAllPending().length;
  return n ? `<span class="badge">${n}</span>` : '';
}

function viewSupplies() {
  const sts = stores();
  const due = supplyDueNow();
  const pend = supplyAllPending().length;
  const arrived = supplies().filter(s => (s.status || 'need') === 'arrived');
  return `
  <div class="page-head"><h1>مستلزمات العيادة</h1><div class="spacer"></div>
    <button class="btn ghost sm" data-act="supplySettings" title="إعدادات القسم">${icon('gear', 17)}</button>
    <button class="btn" data-act="newSupply">+ نقص جديد</button></div>

  ${supplyBannerHTML()}

  <div class="card">
    <div class="sup-stats">
      <div class="stat"><div class="lbl">مطلوب طلبه</div><div class="val">${pend}</div><div class="hint">${stores().length} استور</div></div>
      <div class="stat"><div class="lbl">اتطلب</div><div class="val">${supplies().filter(s => (s.status || 'need') === 'ordered').length}</div><div class="hint">مستني يوصل</div></div>
      <div class="stat"><div class="lbl">وصل</div><div class="val">${arrived.length}</div><div class="hint">${arrived.length ? 'تقدر تشيلهم' : 'لسه'}</div></div>
    </div>
    <p class="hint" style="margin-top:8px">${icon('clock', 14)} التنبيه الجاي: ${esc(supplyNextText())}</p>
    <p class="hint" style="margin-top:4px">الرسالة بتفتح في واتساب على رقمك 01552278689 وانت اللي بتدوس إرسال — رقم العيادة مش مستخدم هنا.</p>
    <div class="row wrap" style="gap:8px;margin-top:10px">
      <button class="btn soft sm" data-act="newStore">${icon('plus', 15)} استور جديد</button>
    </div>
  </div>

  ${sts.map(s => {
    const items = supplyItems(s.id).filter(it => (it.status || 'need') !== 'arrived');
    const notArrived = supplyItems(s.id).filter(it => (it.status || 'need') !== 'arrived');
    const need = supplyPending(s.id);
    const paid = storePaid(s.id), left = storeLeft(s.id);
    const pays = storePays(s.id);
    return `<div class="card store-card">
      <div class="row">
        <h3 style="margin:0">${esc(s.name)}</h3>
        <span class="right row" style="gap:6px">
          <button class="icon-btn" data-act="editStore" data-id="${esc(s.id)}" title="تعديل الاستور">${icon('edit', 16)}</button>
          <button class="icon-btn" data-act="delStore" data-id="${esc(s.id)}" title="مسح الاستور">${icon('trash', 16)}</button>
        </span>
      </div>
      ${s.phone ? `<div class="small muted" dir="ltr" style="margin-top:2px">${esc(s.phone)}</div>` : ''}
      ${!can('accounts') ? '' : `<div class="store-money">
        <div><span>كان عليا</span><b>${plainMoney(storeCarried(s.id))} <small>ج.م</small></b></div>
        <div><span>مصروف اليوم</span><b>${plainMoney(storeToday(s.id))} <small>ج.م</small></b></div>
        <div><span>الإجمالي</span><b>${plainMoney(storeTotal(s.id))} <small>ج.م</small></b></div>
        <div><span>دفعت</span><b>${plainMoney(storePaidToday(s.id))} <small>ج.م</small></b></div>
        <div><span>يتبقى</span><b class="${left > 0.001 ? 'due' : ''}">${plainMoney(Math.abs(left))} <small>ج.م</small></b>${left < -0.001 ? '<small class="muted" style="display:block;font-size:.62rem">دفعت زيادة</small>' : ''}</div>
      </div>`}
      <div class="row wrap" style="gap:8px;margin-top:10px">
        ${need.length ? `<button class="btn sm" data-act="sendSupplyWa" data-id="${esc(s.id)}">${waIcon(16)} ابعت الطلب (${need.length})</button>
        <button class="btn soft sm" data-act="supplySent" data-id="${esc(s.id)}">تم الإرسال</button>` : `<span class="muted small">مفيش أصناف مطلوبة</span>`}
        <button class="btn ghost sm" data-act="newStoreBuy" data-id="${esc(s.id)}">+ مصروف</button>
        <button class="btn ghost sm" data-act="newStorePay" data-id="${esc(s.id)}">+ دفعة</button>
        <button class="btn ghost sm" data-act="storeLog" data-id="${esc(s.id)}">الدفعات (${pays.length})</button>
        ${notArrived.length ? `<button class="btn ghost sm" data-act="supplyAllArrived" data-id="${esc(s.id)}">الكل وصل</button>` : ''}
      </div>
      ${items.length ? `<div class="sup-list">${items.map(it => {
        const stt = supplyState(it);
        const isDone = (it.status || 'need') === 'arrived';
        return `<div class="sup-row">
          <div class="sup-id">
            <b>${esc(it.name)}</b>
            <small>× ${Number(it.qty) || 1}${it.note ? ' · ' + esc(it.note) : ''}${it.orderedAt ? ' · اتبعت ' + dmy(String(it.orderedAt).slice(0, 10)) : ''}</small>
          </div>
          <span class="pill ${stt.cls}">${stt.label}</span>
          <div class="sup-acts">
            ${!isDone ? `<button class="btn sm" data-act="supplyArrived" data-id="${esc(it.id)}">وصل</button>` : ''}
            ${(it.status || 'need') === 'need' ? `<button class="btn soft sm" data-act="supplyOrdered" data-id="${esc(it.id)}">اتطلب</button>` : ''}
            ${!isDone ? `<button class="btn ghost sm" data-act="supplyMove" data-id="${esc(it.id)}">حوّله للتاني</button>` : ''}
            <button class="icon-btn" data-act="editSupply" data-id="${esc(it.id)}" title="تعديل">${icon('edit', 15)}</button>
            <button class="icon-btn" data-act="delSupply" data-id="${esc(it.id)}" title="حذف">${icon('trash', 15)}</button>
          </div>
        </div>`;
      }).join('')}</div>` : `<p class="muted small" style="margin-top:10px">مفيش نواقص للاستور ده.</p>`}
    </div>`;
  }).join('')}

  ${arrived.length ? `<div class="card">
    <div class="row"><h3 style="margin:0">وصل خلاص (${arrived.length})</h3>
      <button class="btn ghost sm right" data-act="clearArrived">شيل اللي وصل</button></div>
    <div class="sup-list">${arrived.map(it => {
      const s = storeById(it.storeId);
      return `<div class="sup-row">
        <div class="sup-id"><b>${esc(it.name)}</b><small>× ${Number(it.qty) || 1}${s ? ' · ' + esc(s.name) : ''}</small></div>
        <span class="pill ok">وصل</span>
        <div class="sup-acts">
          <button class="btn ghost sm" data-act="supplyBack" data-id="${esc(it.id)}">رجّعه مطلوب</button>
          <button class="icon-btn" data-act="delSupply" data-id="${esc(it.id)}" title="حذف">${icon('trash', 15)}</button>
        </div>
      </div>`;
    }).join('')}</div>
  </div>` : ''}

  ${(() => {
    const orphans = supplies().filter(it => !storeById(it.storeId));
    if (!orphans.length) return '';
    return `<div class="card">
      <div class="row"><h3 style="margin:0">أصناف من غير استور (${orphans.length})</h3></div>
      <p class="hint" style="margin:4px 0 0">دي أصناف كان استورها اتشال — محفوظة زي ما هي، اختار لها استور عشان تدخل في رسالة الطلب.</p>
      <div class="sup-list">${orphans.map(it => `<div class="sup-row">
        <div class="sup-id"><b>${esc(it.name)}</b><small>× ${Number(it.qty) || 1}${it.note ? ' · ' + esc(it.note) : ''}</small></div>
        <span class="pill ${supplyState(it).cls}">${supplyState(it).label}</span>
        <div class="sup-acts">
          <button class="btn sm" data-act="supplyAssign" data-id="${esc(it.id)}">حدد استور</button>
          <button class="icon-btn" data-act="delSupply" data-id="${esc(it.id)}" title="حذف">${icon('trash', 15)}</button>
        </div>
      </div>`).join('')}</div>
    </div>`;
  })()}

  <div class="card">
    <div class="row"><h3 style="margin:0">الاستورات (${stores().length})</h3>
      <button class="btn soft sm right" data-act="newStore">+ استور جديد</button></div>
    <p class="hint" style="margin:6px 0 0">كل استور ليه رقم واتساب، وبتحدد لكل صنف هتجيبه منين.</p>
  </div>
  `;
}

/* ---------- مودالات القسم ---------- */
function supplyModal(id) {
  const it = id ? supplyById(id) : null;
  if (!stores().length) { toast('ضيف استور الأول'); return storeModal(null); }
  openModal(it ? 'تعديل الصنف' : 'نقص جديد', `
  <form data-form="supply">
    <input type="hidden" name="id" value="${esc(it ? it.id : '')}">
    <label class="field"><span>اسم الصنف</span><input name="name" required placeholder="مثال: قفازات مقاس M" value="${esc(it ? it.name : '')}"></label>
    <div class="field-row">
      <label class="field"><span>الكمية</span><input name="qty" type="number" min="1" step="1" inputmode="numeric" value="${esc(it ? (it.qty || 1) : 1)}"></label>
      <label class="field"><span>الاستور</span><select name="storeId">${stores().map(s => `<option value="${esc(s.id)}" ${it && it.storeId === s.id ? 'selected' : ''}>${esc(s.name)}</option>`).join('')}</select></label>
    </div>
    <label class="field"><span>ملاحظات</span><input name="note" placeholder="اختياري" value="${esc(it ? (it.note || '') : '')}"></label>
    <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function storeModal(id) {
  const s = id ? storeById(id) : null;
  openModal(s ? 'تعديل الاستور' : 'استور جديد', `
  <form data-form="store">
    <input type="hidden" name="id" value="${esc(s ? s.id : '')}">
    <label class="field"><span>اسم الاستور</span><input name="name" required placeholder="مثال: ديب دينت" value="${esc(s ? s.name : '')}"></label>
    <div class="field-row">
      <label class="field"><span>رقم الواتساب</span><input name="phone" dir="ltr" inputmode="tel" placeholder="01xxxxxxxxx" value="${esc(s ? (s.phone || '') : '')}"></label>
      <label class="field"><span>كان عليا كام</span><input name="opening" type="number" step="1" inputmode="numeric" placeholder="0" value="${esc(s ? (Number(s.opening) || 0) : '')}"></label>
    </div>
    <p class="hint">«كان عليا» هو رصيدك القديم عند الاستور. أي دفعة بتسجلها من القسم ده بتتحسب في المصروفات لوحدها.</p>
    <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function storePayModal(storeId) {
  const s = storeById(storeId);
  if (!s) return;
  openModal('دفعة لـ ' + s.name, `
  <form data-form="storePay">
    <input type="hidden" name="storeId" value="${esc(s.id)}">
    <div class="field-row">
      <label class="field"><span>المبلغ</span><input name="amount" type="number" step="1" min="1" required inputmode="numeric"></label>
      ${dateFieldHTML('date', todayISO(), 'التاريخ')}
    </div>
    <label class="field"><span>ملاحظات</span><input name="note" placeholder="اختياري"></label>
    <p class="hint">هتتسجل مصروف في «المصروفات» تحت «${SUPPLY_EXPENSE_CAT}» — مش محتاج تضيفها بإيدك.</p>
    <div class="modal-foot"><button class="btn" type="submit">حفظ الدفعة</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
function storeBuyModal(storeId) {
  const s = storeById(storeId);
  if (!s) return;
  openModal('مصروف على ' + s.name, `
  <form data-form="storeBuy">
    <input type="hidden" name="storeId" value="${esc(s.id)}">
    <div class="field-row">
      <label class="field"><span>المبلغ</span><input name="amount" type="number" step="1" min="1" required inputmode="numeric"></label>
      ${dateFieldHTML('date', todayISO(), 'التاريخ')}
    </div>
    <p class="hint">بيتجمّع على «مصروف اليوم» وعلى «الإجمالي»، و«يتبقى» بينزل بيه. مابيتسجلش مصروف في «المصروفات» — عشان مايتحسبش مرتين مع الدفعة.</p>
    <div class="modal-foot"><button class="btn" type="submit">حفظ المصروف</button>
      <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
  </form>`);
}
// مصروف استور: بيتضاف لمصفوفة buys على مستند الاستور. مفيش addRec('expenses') هنا عن قصد.
function addStoreBuy(storeId, amount, date) {
  const s = storeById(storeId);
  const val = Math.round((Number(amount) || 0) * 100) / 100;
  if (!s || val <= 0) return null;
  const buys = Array.isArray(s.buys) ? s.buys.slice() : [];
  const row = { id: 'buy-' + Date.now().toString(36) + Math.random().toString(36).slice(2, 6),
    amount: val, date: date || todayISO() };
  buys.push(row);
  patchRec('stores', storeId, { buys: buys });
  return row;
}
function storeLogModal(storeId) {
  const s = storeById(storeId);
  if (!s) return;
  const pays = storePays(storeId);
  openModal('دفعات ' + s.name, `
    ${!can('accounts') ? '' : `<div class="store-money" style="margin-bottom:10px">
      <div><span>كان عليا</span><b>${plainMoney(storeCarried(s.id))} <small>ج.م</small></b></div>
      <div><span>مصروف اليوم</span><b>${plainMoney(storeToday(s.id))} <small>ج.م</small></b></div>
      <div><span>الإجمالي</span><b>${plainMoney(storeTotal(s.id))} <small>ج.م</small></b></div>
      <div><span>دفعت</span><b>${plainMoney(storePaidToday(s.id))} <small>ج.م</small></b></div>
      <div><span>يتبقى</span><b class="${storeLeft(s.id) > 0.001 ? 'due' : ''}">${plainMoney(Math.abs(storeLeft(s.id)))} <small>ج.م</small></b>${storeLeft(s.id) < -0.001 ? '<small class="muted" style="display:block;font-size:.62rem">دفعت زيادة</small>' : ''}</div>
    </div>`}
    ${pays.length ? `<div class="sup-list">${pays.map(p => `<div class="sup-row">
      <div class="sup-id">${can('accounts') ? `<b>${money(p.amount)}</b>` : ''}<small>${dmy(p.date)}${p.note ? ' · ' + esc(p.note) : ''}</small></div>
      <div class="sup-acts"><button class="icon-btn" data-act="delStorePay" data-id="${esc(p.id)}" title="حذف الدفعة">${icon('trash', 15)}</button></div>
    </div>`).join('')}</div>` : `<p class="muted small">مفيش دفعات مسجلة.</p>`}
    <p class="hint">لو مسحت دفعة، المصروف اللي اتعمل معاها بيتمسح معاها — مش هيتحسب مرتين.</p>
    <div class="modal-foot"><button class="btn" type="button" data-act="newStorePay" data-id="${esc(s.id)}">+ دفعة جديدة</button>
      <button class="btn ghost" type="button" data-act="closeModal">قفل</button></div>`);
}
function supplySettingsModal() {
  openModal('إعدادات المستلزمات', `
    <form data-form="supplySettings">
      <label class="field"><span>نص رسالة الطلب</span>
        <textarea name="template" rows="6" style="width:100%;padding:10px;border-radius:10px;border:1px solid var(--line);background:var(--surface-2);color:var(--text);font:inherit">${esc(supplyTemplate())}</textarea></label>
      <p class="hint">اكتب {items} في المكان اللي عايز الأصناف تتحط فيه. الأصناف بتتكتب لوحدها سطر لكل واحد: «- الاسم × الكمية».</p>
      <div class="row wrap" style="gap:8px;margin:10px 0">
        <button class="btn soft sm" type="button" data-act="askNotif">${icon('bell', 15)} فعّل تنبيهات الموبايل</button>
        <button class="btn ghost sm" type="button" data-act="newStore">+ استور</button>
      </div>
      <div class="modal-foot"><button class="btn" type="submit">حفظ</button>
        <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
    </form>`);
}
// دفعة استور = مصروف مربوط بيها، عشان ميتحسبش مرتين
function addStorePay(storeId, amount, date, note) {
  const s = storeById(storeId);
  const val = Math.round((Number(amount) || 0) * 100) / 100;
  if (!s || val <= 0) return null;
  const sp = addRec('storePays', {
    storeId: storeId, amount: val, date: date || todayISO(), note: note || '',
    createdAt: new Date().toISOString()
  });
  const ex = addRec('expenses', {
    id: 'ex-' + sp.id,
    category: SUPPLY_EXPENSE_CAT, amount: val, date: date || todayISO(),
    note: 'دفعة لاستور ' + s.name + (note ? ' — ' + note : ''),
    supplyPayId: sp.id, createdAt: new Date().toISOString()
  });
  patchRec('storePays', sp.id, { expenseId: ex.id });
  return sp;
}
function supplySentFor(storeId) {
  const need = supplyPending(storeId);
  if (!need.length) return 0;
  const now = new Date().toISOString();
  need.forEach(it => patchRec('supplies', it.id, { status: 'ordered', orderedAt: now }));
  return need.length;
}
function supplyMoveToOther(id) {
  const it = supplyById(id);
  if (!it) return;
  const others = stores().filter(s => s.id !== it.storeId);
  if (!others.length) return toast('مفيش استور تاني — ضيف استور الأول');
  if (others.length === 1) {
    // المسار السريع (استور واحد بس) لازم يعمل نفس اللي المسار اللي فيه اختيار بيعمله:
    // يرجع «مطلوب» ويشيل تاريخ الطلب والوصول — غير كده الصنف يفضل «اتطلب» بتاريخ قديم.
    patchRec('supplies', id, { storeId: others[0].id, status: 'need', orderedAt: '', arrivedAt: '',
      movedFrom: it.storeId, movedAt: new Date().toISOString() });
    render(); toast('اتحوّل لـ ' + others[0].name + ' — رجع مطلوب');
    return;
  }
  openModal('تحويل الصنف', `<p class="small">تحوّل «${esc(it.name)}» لأنهي استور؟</p>
    <div class="sup-list" style="margin-top:10px">${others.map(s => `<button class="btn ghost" style="width:100%;margin-top:8px" data-act="supplyMoveTo" data-id="${esc(it.id)}" data-store="${esc(s.id)}">${esc(s.name)}</button>`).join('')}</div>
    <div class="modal-foot"><button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>`);
}
function checkSupplyReminder() {
  try {
    if (!supplyDueNow()) return;
    const n = supplyAllPending().length;
    if (!n) return;
    const key = 'clinic_supply_notif_' + todayISO();
    if (localStorage.getItem(key)) return;
    localStorage.setItem(key, '1');
    if (typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
    try {
      new Notification('مستلزمات العيادة — نواقص محتاجة طلب', { body: supplyDueText(), icon: 'icon-192.png' });
    } catch (e) {}
  } catch (e) {}
}

/* ---------------------------- ACTIONS ---------------------------- */
const ACTIONS = {
  nav: (el) => nav(el.dataset.route, el.dataset.id),
  drawer: () => openDrawer(),
  closeDrawer: () => closeDrawer(),
  closeModal: () => closeModal(),
  refresh: async () => {
    const btn = document.querySelector('[data-act=refresh]');
    if (btn) btn.classList.add('spinning');
    try {
      if (cloudEnabled() && window.Cloud && Cloud.refresh) {
        await Cloud.refresh();
        toast('اتحدث من السحابة');
      } else {
        const fresh = loadDB();
        if (fresh) { db = fresh; applyTheme(); }
        toast('اتحدث');
      }
      rolloverTick({ render: false });
      render();
    } catch (e) {
      toast('التحديث فشل: ' + (e.message || e));
    } finally {
      setTimeout(function () { if (btn) btn.classList.remove('spinning'); }, 400);
    }
  },
  theme: () => { db.settings.theme = db.settings.theme === 'dark' ? 'light' : 'dark'; applyTheme(); saveDB(); render(); },
  setTheme: (el) => { db.settings.theme = el.dataset.t; applyTheme(); saveDB(); render(); },
  menu: () => { const u = currentUser(); openModal('حسابي', `
    <div class="list-item"><span class="avatar-lg">${esc(initials(u.name))}</span>
      <div class="who" style="flex:1"><b>${esc(u.name)}</b><small dir="ltr">${esc(u.email)}</small></div>
      <span class="pill info">${u.role === 'admin' ? 'مدير' : 'مساعد'}</span></div>
    <div class="divider"></div>
    <div class="row wrap" style="gap:8px">
      <button class="btn ghost" data-act="theme">🌓 تبديل الوضع</button>
      ${can('settings') ? `<button class="btn ghost" data-act="nav" data-route="settings">⚙️ الإعدادات</button>` : ''}
      <button class="btn danger" data-act="logout">خروج</button>
    </div>`); },
  logout: () => { closeModal(); logout(); },
  cloudSignupForm: () => { $('#lock-body').innerHTML = cloudSignupHTML(); },
  cloudRetry: () => { showCloudAuth(); },
  cloudSetupForm: () => { $('#lock-body').innerHTML = cloudSetupHTML(); },
  useLocal: () => { setLocalMode(true); location.reload(); },
  useCloud: () => { setLocalMode(false); location.reload(); },
  migrateLocal: () => { migrateLocalToCloud(true); },
  // إصلاح الربط: عيادة على حساب المستخدم الحالي + مستند مدير مفعّل + مزامنة + رفع بيانات الجهاز
  cloudRepair: async () => {
    if (!(window.Cloud && Cloud.enabled)) return toast('مفيش إعدادات سحابة');
    // على شاشة الانتظار لسه مفيش مستخدم مفعّل، فبناخد الاسم والإيميل من حساب السحابة نفسه
    const u = currentUser() || (Cloud.user ? { name: Cloud.user.displayName || '', email: Cloud.user.email || '', role: 'admin' } : null);
    if (!u) return toast('ادخل بحسابك الأول');
    const btn = document.querySelector('[data-act=cloudRepair]');
    const reset = (txt) => { if (btn) { btn.disabled = false; btn.textContent = txt || 'أنشئ عيادتي على السحابة'; } };
    if (btn) { btn.disabled = true; btn.textContent = 'بيتظبط…'; }
    const errTxt = (e) => String((e && (e.code || e.message)) || e || '');
    try {
      let exists = null;
      try { exists = await Cloud.clinicExists(); } catch (e) { exists = null; }
      let madeClinic = false;
      if (exists !== true) {
        try { await Cloud.createClinic({ name: db.clinic.name }); madeClinic = true; }
        catch (e) { /* موجودة ومش بتاعتنا؟ مستند المدير هو اللي هيحكم */ }
      }
      try { await Cloud.createAdminDoc(u.name, u.email); }
      catch (e) {
        reset();
        return toast('مش عادتك — العيادة دي معمولة بحساب تاني');
      }
      let mine = null;
      try { mine = await Cloud.myDoc(); } catch (e) { mine = null; }
      if (!mine || mine.active !== true) {
        reset();
        return toast('السحابة رفضت العملية (صلاحيات) — قواعد Firestore محتاجة تتنشر الأول');
      }
      // نفس مسار الدخول العادي: مزامنة + شاشة التطبيق (بيشتغل من الإعدادات ومن شاشة الانتظار)
      await enterCloudApp();
      try { await migrateLocalToCloud(true); } catch (e) {}
      try { await Cloud.markClinicClaimed(); } catch (e) {}
      try { localStorage.setItem('clinic_cloud_ok', '1'); } catch (e) {}
      render();
      toast(madeClinic ? 'العيادة اتعملت على السحابة وبياناتك اترفعت' : 'اتظبطت وبياناتك اترفعت على السحابة');
    } catch (e) {
      reset();
      const t = errTxt(e);
      toast(/permission-denied|insufficient/i.test(t)
        ? 'السحابة رفضت العملية (صلاحيات) — قواعد Firestore محتاجة تتنشر الأول'
        : 'مش عارف أظبط العيادة: ' + t);
    }
  },
  pushLocal: async () => {
    if (!(window.Cloud && Cloud.enabled)) return toast('مفيش إعدادات سحابة');
    try {
      await Cloud.signIn((Cloud.user && Cloud.user.email) || '', '');
    } catch (e) { /* المستخدم هيدخل بنفسه */ }
    toast('ادخل بحسابك من شاشة الدخول وهيتم رفع البيانات');
    setLocalMode(false); location.reload();
  },
  cloudLoginForm: () => { showCloudAuth(); },
  cloudReset: () => openModal('استرجاع كلمة السر', `
    <form data-form="cloudReset">
      <p class="small muted">اكتب إيميلك وهنبعتلك لينك تغيّر منه كلمة السر.</p>
      <label class="field"><span>البريد الإلكتروني</span><input name="email" type="email" dir="ltr" required></label>
      <div class="modal-foot"><button class="btn" type="submit">ابعت اللينك</button>
        <button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>
    </form>`),
  // **لينك تغيير الباسورد** (المراجع ١/١ ٥:٤٥ ص): كان مفيش أي طريق تاني لو الباسورد
  // القديم مش معاه أو النت وقع.
  pwdReset: async () => {
    const u = currentUser();
    if (!u) return;
    try {
      await Cloud.resetPassword(u.email || '');
      toast('لو الإيميل مسجل، لينك تغيير الباسورد هيوصلك على البريد');
    } catch (e) { toast(authErrorMsg(e)); }
  },
  // **مفيش قفل نهائي**: التغيير يتأجل، والتطبيق يشتغل (قراية) بعلامة واضحة فوق.
  pwdLater: () => {
    const box = $('#pwdv2');
    if (box) box.remove();
    markPwdPending();
    toast('لازم تغيّر الباسورد — العلامة فوق لحد ما تعمله');
  },
  pwdOpen: () => { showForcedPassword(); },
  leaveLocalMode: () => {
    setLocalMode(false);
    try { localStorage.removeItem('clinic_local_mode'); } catch (e) {}
    location.reload();
  },
  approveUser: (el) => {
    const u = db.users.find(x => x.id === el.dataset.id);
    if (!u) return;
    // نفس القاعدة: المفاتيح المعروفة بتتحدد، وأي مفتاح تاني في المستند بيفضل زي ما هو
    const perms = Object.assign({}, u.perms || {});
    ALL_PERMS.forEach(p => perms[p.key] = ASSISTANT_PERMS[p.key] || false);
    patchRec('users', u.id, { active: true, perms });
    // المساعد مابيقدرش يعدّل مستنده (القواعد)، فالهاش القديم بيتمسح لحظة التفعيل من
    // حساب الأدمن — أول لحظة بتبقى فيها الكتابة على المستند مسموحة.
    if (window.Cloud && Cloud.scrubLegacyHashes) Cloud.scrubLegacyHashes(u.id).catch(function () {});
    closeModal(); render(); toast('اتوافق على ' + u.name);
  },
  // مسح مستخدم: بنمسح مستنده من العيادة (ومعاه أي أثر ليه في القوائم)، والحساب نفسه في Firebase
  // بيفضل — فلو حاول يعمل حساب تاني بنفس الإيميل، التطبيق بيوديه للدخول ويعمل طلب انضمام جديد.
  delUser: async (el) => {
    const u = db.users.find(x => x.id === el.dataset.id);
    if (!u) return;
    if (u.role === 'admin') return toast('مينفعش تمسح حساب المدير');
    if (!confirm('تمسح ' + (u.name || u.email) + ' من العيادة؟ مش هيشوف بياناتها، ولو دخل تاني هيطلب انضمام من جديد.')) return;
    // الحذف من السحابة الأول: لو فشل، بنقول له ونفضل محتفظين بالحساب — مش بنمسح من الجهاز
    // وندّعي إنه اتمسح، لأن السجل بيرجع مع أول مزامنة.
    let gone = true;
    try {
      if (window.Cloud && Cloud.removeAsync) gone = await Cloud.removeAsync('users', u.id);
      else if (window.Cloud && Cloud.online) Cloud.remove('users', u.id);
      else gone = false;
    } catch (e) { gone = false; }
    if (!gone) {
      logErr('رفض السحابة', 'حذف مستخدم ' + u.id);
      return toast('ماتمسحش من السحابة — جرّب تاني لما النت يرجع');
    }
    delRec('users', u.id);
    render(); toast('اتمسح — لو دخل تاني هيظهر في طلبات الانضمام');
  },
  rejectUser: async (el) => {
    const u = db.users.find(x => x.id === el.dataset.id);
    if (!u) return;
    if (!confirm('ترفض طلب ' + (u.name || u.email) + '؟ مش هيشوف بيانات العيادة.')) return;
    let gone = true;
    try {
      if (window.Cloud && Cloud.removeAsync) gone = await Cloud.removeAsync('users', u.id);
      else if (window.Cloud && Cloud.online) Cloud.remove('users', u.id);
      else gone = false;
    } catch (e) { gone = false; }
    if (!gone) {
      logErr('رفض السحابة', 'رفض مستخدم ' + u.id);
      return toast('الطلب ماترفضش من السحابة — جرّب تاني لما النت يرجع');
    }
    delRec('users', u.id);
    render(); toast('الطلب اترفض');
  },
  bell: () => bellModal(),
  notifReadAll: () => { notifLogMarkRead(); bellModal(); },
  notifOpen: (el) => { notifLogMarkRead(el.dataset.id); closeModal(); nav('patient', el.dataset.pid); },
  askNotif: async () => {
    if (typeof Notification === 'undefined') return toast('المتصفح ده مش بيدعم التنبيهات');
    const p = await Notification.requestPermission();
    toast(p === 'granted' ? 'التنبيهات اتفعّلت' : 'التنبيهات مرفوضة');
    bellModal();
  },

  newBooking: () => bookingModal(null),
  svcDel: (el) => {
    const box = el.closest('[data-svc-editor]');
    const line = el.closest('[data-svc-line]');
    if (!line) return;
    line.remove();
    svcTouch(box);
  },
  editBooking: (el) => bookingModal(el.dataset.id),
  cancelBooking: (el) => cancelBookingModal(el.dataset.id),
  cancelConfirm: (el) => {
    const id = el.dataset.id;
    const kind = el.dataset.kind === 'noshow' ? 'noshow' : 'cancelled';
    const b = db.bookings.find(x => x.id === id);
    if (!b) return closeModal();
    patchRec('bookings', id, {
      status: 'cancelled', cancelKind: kind,
      cancelledAt: new Date().toISOString(), cancelledBy: (currentUser() || {}).name || ''
    });
    closeModal(); render();
    toast(kind === 'noshow' ? 'اتسجل «لم يحضر» — الحجز فضل في السجل' : 'الحجز اتلغى — فضل في السجل');
  },
  statCard: (el) => {
    const t = el.dataset.target;
    if (t === 'collected' || t === 'debts') {
      if (!can('accounts')) return toast('الصفحة دي محتاجة صلاحية من المدير');
    }
    if (t === 'bookings') { state.bookingFilter = 'today'; state.accFilter = null; state.bookingDate = todayISO(); nav('bookings'); }
    else if (t === 'waiting') { state.bookingFilter = 'waiting'; state.accFilter = null; state.bookingDate = todayISO(); nav('bookings'); }
    else if (t === 'collected') { state.bookingFilter = null; state.accFilter = 'payments'; nav('accounts'); }
    else if (t === 'debts') { state.bookingFilter = null; state.accFilter = null; nav('accounts'); }
  },
  bookSearchClear: () => { state.bookingQuery = ''; render(); },
  clearFilter: () => {
    state.bookingFilter = null;
    state.accFilter = null;
    nav(state.route);
  },
  delPatient: (el) => {
    const id = el.dataset.id;
    const p = patientById(id);
    if (!p) return;
    const c = patientFileCounts(id);
    openModal('مسح ملف المريض بالكامل', `
      <p class="small">هتمسح <b>${esc(p.name)}</b> وكل حاجة متسجلة عليه:</p>
      <ul class="small" style="padding-inline-start:18px;line-height:1.9;margin:8px 0">
        <li>${c.visits} زيارة</li>
        <li>${c.payments} دفعة</li>
        <li>${c.bookings} حجز</li>
        <li>${c.prescriptions} روشتة</li>
        <li>${c.followups} متابعة</li>
        <li>${c.discounts} خصم</li>
        <li>والرصيد والمديونية بتاعته</li>
      </ul>
      <p class="small" style="color:var(--danger);font-weight:700">ده نهائي ومش بيترجع — مفيش استرجاع بعد كده.</p>
      <div class="modal-foot">
        <button class="btn danger" data-act="delPatientConfirm" data-id="${esc(id)}">أيوه، امسح الملف كله</button>
        <button class="btn ghost" data-act="closeModal">إلغاء</button>
      </div>`);
  },
  delPatientConfirm: async (el) => {
    const id = el.dataset.id;
    closeModal();
    toast('بيمسح الملف…');
    const r = await deletePatientFull(id);
    if (state.param === id) { state.param = null; state.route = 'patients'; }
    render();
    if (!r || r.error) { toast('الملف مش موجود دلوقتي — كأنه اتمسح قبل كده'); return; }
    if (!r.ok) toast('اتمسح من الجهاز — و' + (Number(r.failed) || 0) + ' حذف مستني يتبعت للسحابة لوحده');
    else toast('الملف اتمسح بالكامل — من الجهاز ومن السحابة');
  },
  delBooking: (el) => deleteBookingModal(el.dataset.id),
  delBookingConfirm: (el) => deleteBookingNow(el.dataset.id),
  checkin: (el) => { const b = db.bookings.find(x => x.id === el.dataset.id); if (!b) return; patchRec('bookings', b.id, { status: 'arrived', arrivedAt: new Date().toISOString() }); render(); toast('تم تسجيل حضور ' + b.patientName); },
  inchair: (el) => { const b = db.bookings.find(x => x.id === el.dataset.id); if (!b) return; patchRec('bookings', b.id, { status: 'inchair' }); render(); toast(b.patientName + ' دخل للكرسي'); },
  checkoutBooking: (el) => checkoutModal(el.dataset.id),
  bookDay: (el) => { state.bookingDate = addDays(state.bookingDate, Number(el.dataset.delta)); render(); },
  bookToday: () => { state.bookingDate = todayISO(); render(); },

  reloadApp: () => { location.reload(); },
  copyErrLog: () => {
    const errs = readErrLog().slice().reverse();
    if (!errs.length) return toast('مفيش أخطاء مسجلة');
    const txt = errs.map(function (e, i) {
      const ar = e.ar || ((errArabic(e.kind, e.msg) || {}).ar) || e.msg || '';
      return (i + 1) + ') ' + (e.kind || '') + ' — ' + ar + (e.msg && e.msg !== ar ? ' [' + e.msg + ']' : '') + ' · ' + String(e.t || '');
    }).join('\n');
    const done = function () { toast('الأخطاء اتنسخت — الصقها في الشات'); };
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) { navigator.clipboard.writeText(txt).then(done, function () { fallback(); }); }
      else fallback();
    } catch (e) { fallback(); }
    function fallback() {
      openModal('الأخطاء (' + errs.length + ')', '<pre dir="rtl" style="white-space:pre-wrap;font-size:.8rem;line-height:1.6">' + esc(txt) + '</pre><div class="modal-foot"><button class="btn ghost" type="button" data-act="closeModal">قفل</button></div>');
    }
  },
  clearErrLog: () => { try { secErrText = '[]'; secErrQueue.length = 0; secRemove(SEC_ERR_KEY); localStorage.removeItem('clinic_err_log_pruned'); } catch (e) {} render(); toast('السجل اتمسح'); },
  flushOutbox: () => { flushOutbox().then(function (r) { outboxToast(r); render(); refreshOutboxBar(); }); },
  outboxRetryNow: () => { flushOutbox().then(function (r) { outboxToast(r); closeModal(); render(); refreshOutboxBar(); }); },
  outboxDetails: () => outboxModal(),
  newPatient: () => patientModal(null),
  editPatient: (el) => patientModal(el.dataset.id),
  openPatient: (el) => { closeModal(); nav('patient', el.dataset.id); },
  fuOpen: (el) => { state.patientTab = 'followups'; closeModal(); nav('patient', el.dataset.id); },
  patientTab: (el) => { state.patientTab = el.dataset.tab; render(); },

  addVisit: (el) => visitModal(el.dataset.id),
  editMoney: (el) => { if (needAccounts()) moneyModal(el.dataset.id); },
  moneyDel: (el) => {
    if (!needAccounts()) return;
    const form = el.closest('form');
    const row = el.closest('.money-row');
    if (!row) return;
    row.remove();
    moneyPreview(form);
  },
  delVisit: (el) => deleteVisitModal(el.dataset.id),
  delVisitConfirm: (el) => deleteVisitNow(el.dataset.id, el.dataset.pays === '1'),
  addPayment: (el) => { if (needAccounts()) paymentModal(el.dataset.id); },
  addDiscount: (el) => { if (!needAccounts()) return; if (((currentUser() || {}).role) !== 'admin') return toast('الخصومات للدكتور بس'); discountModal(el.dataset.id); },
  editDiscount: (el) => { if (!needAccounts()) return; if (((currentUser() || {}).role) !== 'admin') return toast('الخصومات للدكتور بس'); discountModal(el.dataset.pid, el.dataset.id); },
  delDiscount: (el) => { if (!needAccounts()) return; if (((currentUser() || {}).role) !== 'admin') return toast('الخصومات للدكتور بس'); if (!confirm('تحذف الخصم ده؟')) return; delRec('discounts', el.dataset.id); render(); },
  newPaymentQuick: () => { if (needAccounts()) paymentModal(null); },
  delPayment: (el) => {
    if (!needAccounts()) return;
    // قرار الدكتور ٢/١: المساعد مايمسحش مدخل حد تاني، ولا مدخل اتأكد خلاص
    const x = db.payments.find(y => y.id === el.dataset.id);
    if (x && !payEditable(x)) return toast('الدفعة دي مش بتاعتك أو اتأكدت خلاص — المسح للدكتور');
    if (!confirm('تحذف الدفعة دي؟')) return;
    delRec('payments', el.dataset.id); render();
  },
  // ---------- «بانتظار تأكيد» (قرار الدكتور ٢/١) ----------
  payConfirm: (el) => {
    if (!needAccounts()) return;
    const u = currentUser() || {};
    if (u.role !== 'admin') return toast('تأكيد المدفوعات للدكتور بس');
    const x = db.payments.find(y => y.id === el.dataset.id);
    if (!x) return toast('مش لاقي الدفعة دي — حدّث الصفحة وجرّب تاني');
    if (!isPendingPayment(x)) return toast('الدفعة دي مش مستنية تأكيد');
    const amount = Number(x.amount) || 0;
    patchRec('payments', x.id, { status: PAY_CONFIRMED, confirmedAt: new Date().toISOString(), confirmedBy: u.name || '', confirmedByUid: u.id || '' });
    render();
    toast('اتأكدت — ' + moneyTxt(amount) + ' دخلت في حساب المريض');
  },
  payReject: (el) => {
    if (!needAccounts()) return;
    const u = currentUser() || {};
    if (u.role !== 'admin') return toast('رفض المدفوعات للدكتور بس');
    const x = db.payments.find(y => y.id === el.dataset.id);
    if (!x) return toast('مش لاقي الدفعة دي — حدّث الصفحة وجرّب تاني');
    if (!isPendingPayment(x)) return toast('الدفعة دي مش مستنية تأكيد');
    if (!confirm('ترفض الدفعة دي (' + moneyTxt(Number(x.amount) || 0) + ')؟ مش هتتحسب في أي رصيد، وهتفضل مسجّلة في الملف إنها مرفوضة.')) return;
    patchRec('payments', x.id, { status: PAY_REJECTED, rejectedAt: new Date().toISOString(), rejectedBy: u.name || '', rejectedByUid: u.id || '' });
    render();
    toast('اترفضت — مش داخلة في أي حساب');
  },
  payEdit: (el) => { if (needAccounts()) payEditModal(el.dataset.id); },
  addFollowup: (el) => followupModal(el.dataset.id),
  editFollowup: (el) => followupModal(el.dataset.pid, el.dataset.id),
  // تحديد سريع للميعاد: بيحط التاريخ = النهاردة + المدة، ومفيش مدة تكرار بتتحفظ
  fuEvery: (el) => {
    const form = el.closest('form');
    if (!form) return;
    const days = Math.max(1, Number(el.dataset.days) || FU_EVERY_DEFAULT);
    const iso = addDays(todayISO(), days);
    const dateHid = form.querySelector('input[name=date]');
    const dateTxt = form.querySelector('input[data-act=dateText]');
    if (dateHid) dateHid.value = iso;
    if (dateTxt) { dateTxt.value = dmy(iso); delete dateTxt.dataset.bad; }
    form.querySelectorAll('#fuEverySeg button').forEach(b => b.classList.toggle('on', b === el));
    updateFuHint(form);
  },
  // حضر: المتابعة بتتقفل والمريض يدخل الطابور — الميعاد الجاي بيتحدد بإيده من شاشة الدفع
  fuAttended: (el) => {
    const f = db.followups.find(x => x.id === el.dataset.id);
    if (!f || f.done || f.cancelled) return;
    const t = todayISO();
    const pat = patientById(f.patientId) || {};
    // زي الحجز العادي: المريض يدخل طابور «مستنيين الدكتور» على طول، ومن غير أي دفع
    const live = db.bookings.find(b => b.patientId === f.patientId && b.date === t
      && b.status !== 'done' && b.status !== 'cancelled');
    let bkId = live ? live.id : '';
    if (!live) {
      const now = new Date();
      const hhmm = String(now.getHours()).padStart(2, '0') + ':' + String(now.getMinutes()).padStart(2, '0');
      const fuSvc = (db.services || []).find(s => svcKey(s.name) === svcKey('متابعة'));
      const nb = addRec('bookings', {
        id: uid('bk'), patientId: f.patientId, patientName: patientName(f.patientId),
        phone: pat.phone || '', serviceId: fuSvc ? fuSvc.id : '', serviceName: 'متابعة',
        price: fuSvc ? (Number(fuSvc.price) || 0) : 0, date: t, time: hhmm,
        notes: f.note || '',
        status: 'arrived', arrivedAt: now.toISOString(),
        fromFollowup: f.id, createdAt: now.toISOString()
      });
      bkId = nb && nb.id ? nb.id : '';
    } else if (live.status === 'booked') {
      patchRec('bookings', live.id, { status: 'arrived', arrivedAt: new Date().toISOString() });
    }
    // الحضور بيقفل المتابعة: مفيش ميعاد جاي بيتحسب لوحده — الميعاد الجاي بيتحدد بإيده من شاشة الدفع
    patchRec('followups', f.id, {
      done: true, doneAt: new Date().toISOString(), bookingId: bkId,
      missedCount: 0, lastAction: 'attended', lastActionAt: new Date().toISOString()
    });
    render();
    toast((live ? 'المريض كان في الطابور خلاص — اتسجل حضوره' : 'دخل الطابور — مستني الدكتور') + ' · المتابعة اتقفلت، وميعاده الجاي تحدده من شاشة الدفع');
  },
  ckPaidAll: (el) => {
    if (!needAccounts()) return;
    const form = el.closest('form');
    const pr = form && form.querySelector('[name=price]');
    const pa = form && form.querySelector('[name=paid]');
    if (pr && pa) { pa.value = pr.value || ''; refreshCheckoutSum(form); }
  },
  ckNoPay: (el) => {
    const form = el.closest('form');
    const pa = form && form.querySelector('[name=paid]');
    if (pa) { pa.value = '0'; refreshCheckoutSum(form); }
  },
  // تحديد الميعاد الجاي بسرعة من شاشة الدفع (مفيش مدة تكرار — تاريخ بس)
  ckFuEvery: (el) => {
    const form = el.closest('form');
    if (!form) return;
    const days = Math.max(1, Number(el.dataset.days) || FU_EVERY_DEFAULT);
    const iso = addDays(todayISO(), days);
    const hid = form.querySelector('input[name=fuDate]');
    const txt = form.querySelector('#ckFuText');
    if (hid) hid.value = iso;
    if (txt) { txt.value = dmy(iso); delete txt.dataset.bad; }
    form.dataset.fuCancel = '';
    form.querySelectorAll('#ckFuSeg button').forEach(b => b.classList.toggle('on', b === el));
    updateCkFuHint(form);
  },
  // «بدون متابعة»: يفضّي الميعاد. لو فيه متابعة قايمة، بيتحول لإلغاء صريح
  ckFuClear: (el) => {
    const form = el.closest('form');
    if (!form) return;
    const box = form.querySelector('.ck-fu');
    const hasFu = !!(box && box.dataset.hasFu === '1');
    const hid = form.querySelector('input[name=fuDate]');
    const txt = form.querySelector('#ckFuText');
    if (hid) hid.value = '';
    if (txt) { txt.value = ''; delete txt.dataset.bad; }
    form.dataset.fuCancel = hasFu ? '1' : '';
    form.querySelectorAll('#ckFuSeg button').forEach(b => b.classList.remove('on'));
    updateCkFuHint(form);
  },
  // محضرش: الغياب بيتسجل والميعاد بيفضل في يومه — مفيش ترحيل تلقائي
  fuMissed: (el) => {
    const f = db.followups.find(x => x.id === el.dataset.id);
    if (!f || f.done || f.cancelled) return;
    const t = todayISO();
    // ميعاد لسه ما جاءش: مش بنسجل غياب قبل يومه
    const due = isoOf(f.date);
    if (due && due > t) return toast('الميعاد لسه ' + fmtDM(due) + ' — الغياب بيتسجل يوم الميعاد');
    patchRec('followups', f.id, {
      missedCount: (Number(f.missedCount) || 0) + 1,
      lastAction: 'missed', lastActionAt: new Date().toISOString(),
      missedOn: t
    });
    render();
    toast('اتسجل غياب — الميعاد فضل زي ما هو (' + fmtDM(due || t) + ')، وبيظهر متأخر لحد ما تحدد ميعاد جديد');
  },
  fuUndo: (el) => {
    const f = db.followups.find(x => x.id === el.dataset.id);
    if (!f) return;
    // «رجّعه النهاردة» معناها النهاردة: التاريخ القديم لو كان فايت كان بيخفي المريض في ميعاد الأسبوع اللي فات
    patchRec('followups', f.id, {
      date: todayISO(),
      missedCount: Math.max(0, (Number(f.missedCount) || 0) - 1),
      lastAction: 'restored', lastActionAt: new Date().toISOString(),
      prevDate: '', missedOn: ''
    });
    render(); toast('رجّعته النهاردة — ' + fmtDM(todayISO()));
  },
  fuCancel: (el) => {
    const f = db.followups.find(x => x.id === el.dataset.id);
    if (!f) return;
    if (!confirm('تلغي المتابعة دي؟ مش هتظهر تاني في متابعات قريبة.')) return;
    patchRec('followups', f.id, { cancelled: true, cancelledAt: new Date().toISOString() });
    render(); toast('المتابعة اتلغت');
  },

  newExpense: () => expenseModal(),
  editExpense: (el) => expenseModal(el.dataset.id),
  newSupply: () => supplyModal(null),
  editSupply: (el) => supplyModal(el.dataset.id),
  delSupply: (el) => { const it = supplyById(el.dataset.id); if (!it) return; if (!confirm('تشيل «' + it.name + '» من النواقص؟')) return; delRec('supplies', it.id); render(); toast('الصنف اتشال'); },
  supplyOrdered: (el) => { patchRec('supplies', el.dataset.id, { status: 'ordered', orderedAt: new Date().toISOString() }); render(); toast('اتسجل «اتطلب»'); },
  supplyArrived: (el) => { patchRec('supplies', el.dataset.id, { status: 'arrived', arrivedAt: new Date().toISOString() }); render(); toast('اتسجل إنه وصل'); },
  supplyBack: (el) => { patchRec('supplies', el.dataset.id, { status: 'need', arrivedAt: '', orderedAt: '' }); render(); toast('رجّعته مطلوب'); },
  supplyAllArrived: (el) => { const s2 = storeById(el.dataset.id); if (!s2) return; const list = supplyItems(s2.id).filter(it => (it.status || 'need') !== 'arrived'); if (!list.length) return; if (!confirm('تعلّم ' + list.length + ' صنف عند ' + s2.name + ' إنهم وصلوا؟')) return; const now = new Date().toISOString(); list.forEach(it => patchRec('supplies', it.id, { status: 'arrived', arrivedAt: now })); render(); toast(list.length + ' صنف اتسجلوا واصلين'); },
  supplyMove: (el) => supplyMoveToOther(el.dataset.id),
  supplyMoveTo: (el) => { const it = supplyById(el.dataset.id); const s2 = storeById(el.dataset.store); if (!it || !s2) return; patchRec('supplies', it.id, { storeId: s2.id, status: 'need', orderedAt: '', arrivedAt: '', movedFrom: it.storeId, movedAt: new Date().toISOString() }); closeModal(); render(); toast('اتحوّل لـ ' + s2.name + ' — رجع مطلوب'); },
  clearArrived: () => { const arr = supplies().filter(s2 => (s2.status || 'need') === 'arrived'); if (!arr.length) return; if (!confirm('تشيل ' + arr.length + ' صنف وصلوا من القايمة؟')) return; arr.forEach(s2 => delRec('supplies', s2.id)); render(); toast('اتشالوا'); },
  sendSupplyWa: (el) => { const s2 = storeById(el.dataset.id); if (!s2) return; if (!supplyPending(s2.id).length) return toast('مفيش أصناف مطلوبة'); if (!openWa(s2.phone, supplyMessage(s2.id), WA_PKG.regular)) return toast('مفيش رقم واتساب للاستور ده'); toast('لو الرسالة اتبعتت، دوس «تم الإرسال»'); },
  supplySent: (el) => { const s2 = storeById(el.dataset.id); if (!s2) return; const n = supplyPending(s2.id).length; if (!n) return; if (!confirm('تحوّل ' + n + ' صنف لـ «اتطلب»؟')) return; const k = supplySentFor(s2.id); render(); toast(k + ' صنف بقوا «اتطلب»'); },
  newStore: () => storeModal(null),
  editStore: (el) => storeModal(el.dataset.id),
  delStore: (el) => {
    const s2 = storeById(el.dataset.id);
    if (!s2) return;
    const its = supplyItems(s2.id);
    if (!confirm('تشيل استور «' + s2.name + '»؟' + (its.length ? ' الأصناف اللي عليه (' + its.length + ') هتتنقل للاستور التاني.' : ''))) return;
    const other = stores().find(x => x.id !== s2.id);
    its.forEach(it => patchRec('supplies', it.id, { storeId: other ? other.id : '', movedFrom: s2.id, movedAt: new Date().toISOString() }));
    delRec('stores', s2.id);
    db.settings.storesCleared = true; saveDB();
    render();
    toast(its.length ? (other ? 'الاستور اتشال وأصنافه اتنقلت لـ ' + other.name : 'الاستور اتشال والأصناف بقت من غير استور') : 'الاستور اتشال');
  },
  supplyAssign: (el) => {
    const it = supplyById(el.dataset.id);
    if (!it) return;
    if (!stores().length) return toast('ضيف استور الأول');
    openModal('حدد استور لـ ' + it.name, `
      <p class="small">الصنف «${esc(it.name)}» × ${Number(it.qty) || 1} هيتحسب على أنهي استور؟</p>
      <div class="sup-list" style="margin-top:10px">${stores().map(s2 => `<button class="btn ghost" style="width:100%" data-act="supplyMoveTo" data-id="${esc(it.id)}" data-store="${esc(s2.id)}">${esc(s2.name)}</button>`).join('')}</div>
      <div class="modal-foot"><button class="btn ghost" type="button" data-act="closeModal">إلغاء</button></div>`);
  },
  newStoreBuy: (el) => storeBuyModal(el.dataset.id),
  newStorePay: (el) => storePayModal(el.dataset.id),
  storeLog: (el) => storeLogModal(el.dataset.id),
  delStorePay: (el) => { const p2 = (db.storePays || []).find(x => x.id === el.dataset.id); if (!p2) return; if (!confirm('تحذف الدفعة دي والمصروف اللي اتعمل معاها؟')) return; if (p2.expenseId) delRec('expenses', p2.expenseId); delRec('storePays', p2.id); render(); toast('الدفعة والمصروف اتمسحوا'); storeLogModal(p2.storeId); },
  supplySettings: () => supplySettingsModal(),
  delExpense: (el) => { if (!confirm('تحذف المصروف ده؟')) return; delRec('expenses', el.dataset.id); render(); },

  newPrescription: () => { state.patientId = ''; nav('prescription', 'new'); },
  newPrescriptionFor: (el) => { state.patientId = el.dataset.id; nav('prescription', 'new'); },
  openPrescription: (el) => nav('prescription', el.dataset.id),
  delPrescription: (el) => { if (!confirm('تحذف الروشتة دي؟')) return; delRec('prescriptions', el.dataset.id); render(); },
  printRx: (el) => printRx(el.dataset.id),
  waOpen: (el) => {
    if (!openWa(el.dataset.phone || '', el.dataset.text || '', el.dataset.pkg || WA_PKG.business)) toast('مفيش رقم واتساب');
  },
  waRx: (el) => {
    const rx = db.prescriptions.find(r => r.id === el.dataset.id); if (!rx) return;
    if (rxMissing(rx)) return toast('الروشتة ناقصة — افتحها وضيف الدواء واحفظها');
    const p = patientById(rx.patientId);
    if (!p || !p.phone) return toast('مفيش رقم واتساب للمريض');
    openWa(p.phone, rxText(rx), WA_PKG.business);
  },
  patPickPick: (el) => {
    const wrap = el.closest('[data-pat-pick]');
    if (!wrap) return;
    const hid = wrap.querySelector('input[name=patientId]');
    const inp = wrap.querySelector('.pat-pick-input');
    const clear = wrap.querySelector('.pat-pick-clear');
    const list = wrap.querySelector('.pat-pick-list');
    if (hid) hid.value = el.dataset.id || '';
    if (inp) inp.value = el.dataset.name || '';
    if (clear) clear.hidden = false;
    if (list) { list.hidden = true; list.innerHTML = ''; }
    // بيانات المريض المحفوظة تظهر في الفورم بدل ما تتكتب تاني
    const form = wrap.closest('form');
    const pat = patientById(el.dataset.id);
    if (form && pat) {
      const ph = form.querySelector('input[name=newPhone]');
      const ad = form.querySelector('input[name=address]');
      if (ph) { ph.value = pat.phone || ''; ph.dataset.fromPatient = '1'; }
      if (ad) { ad.value = pat.address || ''; ad.dataset.fromPatient = '1'; }
    }
    if (inp) { try { inp.blur(); } catch (e) {} }
  },
  patPickClear: (el) => {
    const wrap = el.closest('[data-pat-pick]');
    if (!wrap) return;
    const hid = wrap.querySelector('input[name=patientId]');
    const inp = wrap.querySelector('.pat-pick-input');
    const list = wrap.querySelector('.pat-pick-list');
    if (hid) hid.value = '';
    const form2 = wrap.closest('form');
    if (form2) {
      ['newPhone', 'address'].forEach(function (nm) {
        const f = form2.querySelector('input[name=' + nm + ']');
        if (f && f.dataset.fromPatient) { f.value = ''; delete f.dataset.fromPatient; }
      });
    }
    if (inp) { inp.value = ''; try { inp.focus(); } catch (e) {} }
    if (el) el.hidden = true;
    if (list) { list.hidden = true; list.innerHTML = ''; }
  },
  rxPickPatient: (el) => {
    const id = el.dataset.id;
    const p = patientById(id);
    const inp = $('#rxPatientSearch'), hid = $('#rxPatientId'), box = $('#rxPatientList');
    if (inp && p) inp.value = p.name;
    if (hid) hid.value = id;
    if (box) { box.hidden = true; box.innerHTML = ''; }
  },
  rxImage: async (el) => {
    const rx = db.prescriptions.find(r => r.id === el.dataset.id);
    if (!rx) return toast('الروشتة مش موجودة');
    const p = patientById(rx.patientId);
    if (!p) return toast('المريض مش موجود');
    if (!window.RxCanvas) return toast('مش قادر أجهّز صورة الروشتة');
    try {
      toast('بيجهز صورة الروشتة…');
      const canvases = await RxCanvas.renderPages(rx, p);
      const files = await RxCanvas.toFiles(canvases, p);
      pendingRx = { files: files, patient: p, canvases: canvases };
      const imgs = canvases.map(c => `<img src="${c.toDataURL('image/jpeg', 0.9)}" alt="روشتة" style="width:100%;border-radius:12px;border:1px solid var(--line);display:block;margin-bottom:8px">`).join('');
      openModal('الروشتة جاهزة', `
        <div class="rx-preview">${imgs}</div>
        <div class="modal-foot rx-foot">
          <button class="btn" data-act="rxWaChat">${waIcon(16)} افتح الشات</button>
          <button class="btn ghost" data-act="rxCopyImage">${icon('copy', 16)} انسخ الروشتة</button>
          <button class="btn ghost" data-act="closeModal">إغلاق</button>
        </div>
        <p class="hint" style="margin-top:8px"><b>افتح الشات:</b> بيحفظ الصورة على تليفونك ويفتح شات المريض على واتساب بيزنس — تدوس <b>+</b> وتختار الصورة من المعرض.</p>
        <p class="hint" style="margin-top:4px"><b>انسخ الروشتة:</b> بيحط الصورة نفسها في الحافظة، تفتح الشات وتعمل ضغطة طويلة و«لصق» — من غير ما تدور في المعرض.</p>`);
    } catch (e) { toast('فشل تجهيز الصورة: ' + (e.message || e)); }
  },
  rxDownload: () => {
    if (!pendingRx) return;
    pendingRx.files.forEach(f => {
      const a = document.createElement('a');
      a.href = URL.createObjectURL(f); a.download = f.name; a.click();
      setTimeout(() => URL.revokeObjectURL(a.href), 4000);
    });
    toast('الصورة اتنزّلت');
  },
  rxCopyImage: async () => {
    if (!pendingRx) return;
    const canvases = pendingRx.canvases || [];
    if (!canvases.length) return toast('مفيش صورة للنسخ');
    const refused = 'المتصفح ده مش بيسمح بنسخ الصور — استخدم «افتح الشات» والصورة بتتحفظ في المعرض';
    if (!navigator.clipboard || !navigator.clipboard.write || typeof window.ClipboardItem === 'undefined') return toast(refused);
    const toPng = (c) => new Promise((res) => c.toBlob(res, 'image/png'));
    try {
      const blobs = await Promise.all(canvases.map(toPng));
      if (blobs.some(b => !b)) throw new Error('png');
      await navigator.clipboard.write(blobs.map(b => new ClipboardItem({ 'image/png': b })));
      toast('الروشتة اتنسخت — افتح الشات واضغط ضغطة طويلة و«لصق»');
    } catch (e) {
      try {
        const b = await toPng(canvases[0]);
        if (!b) throw new Error('png');
        await navigator.clipboard.write([new ClipboardItem({ 'image/png': b })]);
        toast('اتنسخت أول صفحة — افتح الشات واضغط ضغطة طويلة و«لصق»');
      } catch (e2) {
        console.warn('clipboard', e, e2);
        toast(refused);
      }
    }
  },
  rxWaChat: () => {
    if (!pendingRx) return;
    const p = pendingRx.patient;
    const text = 'روشتة ' + db.clinic.name + ' — ' + (p.name || '');
    saveRxFiles(pendingRx.files);
    if (!p.phone || !waNumber(p.phone)) {
      toast('المريض ملوش رقم واتساب — الصورة اتحفظت على جهازك');
      return;
    }
    closeModal();
    toast('الصورة اتحفظت في المعرض — دوس + في واتساب وارفقها');
    openWa(p.phone, text, WA_PKG.business);
  },
  rxPickDrug: (el) => {
    const wrap = el.closest('.drug-combo');
    if (!wrap) return;
    const nameInp = wrap.querySelector('.drug-input');
    const row = wrap.closest('.rx-item');
    const doseInp = row && row.querySelector('input[name=dose]');
    if (nameInp) nameInp.value = el.dataset.name || '';
    if (doseInp && !doseInp.value.trim() && el.dataset.dose) doseInp.value = el.dataset.dose;
    const box = wrap.querySelector('.combo-list');
    if (box) { box.hidden = true; box.innerHTML = ''; }
    if (doseInp && !doseInp.value.trim()) doseInp.focus();
  },
  rxAddDrug: (el) => {
    const wrap = el.closest('.drug-combo');
    const nm = String(el.dataset.name || '').trim();
    if (!nm) return;
    const exists = (db.drugs || []).some(d => String(d.name || '').trim().toLowerCase() === nm.toLowerCase());
    if (!exists) {
      db.drugs = db.drugs || [];
      db.drugs.push({ id: uid('dr'), name: nm, dose: '' });
      saveDB(true);
      if (window.Cloud && Cloud.online) Cloud.write('drugs', db.drugs[db.drugs.length - 1].id, db.drugs[db.drugs.length - 1]);
      toast('اتضاف لقائمة الأدوية');
    }
    if (wrap) {
      const nameInp = wrap.querySelector('.drug-input');
      if (nameInp) nameInp.value = nm;
      const box = wrap.querySelector('.combo-list');
      if (box) { box.hidden = true; box.innerHTML = ''; }
      const row = wrap.closest('.rx-item');
      const doseInp = row && row.querySelector('input[name=dose]');
      if (doseInp) doseInp.focus();
    }
  },
  rxAddItem: () => { $('#rxItems').insertAdjacentHTML('beforeend', rxItemRow({ name: '', dose: '' })); },
  rxDelItem: (el) => {
    const row = el.closest('.rx-item');
    if (!row) return;
    const box = $('#rxItems');
    if (box.children.length > 1) { row.remove(); return; }
    // آخر سطر: بنفضّيه بدل ما نشيله، عشان يفضل قدامه سطر يكتب فيه
    row.querySelectorAll('input').forEach(i => { i.value = ''; });
    const list = row.querySelector('.combo-list');
    if (list) { list.hidden = true; list.innerHTML = ''; }
    const first = row.querySelector('input');
    if (first) first.focus();
  },

  // الشهر اللي رسمة الشهور بتنتهي عنده: زرار سابق/تالي. «التالي» بيقف عند الشهر الحالي.
  reportMonth: (el) => {
    const nowKey = todayISO().slice(0, 7);
    const cur = state.reportMonthEnd || nowKey;
    const next = addMonthsKey(cur, Number(el.dataset.d) || 0);
    // ممنوع ننزل تحت أقدم شهر في الداتا: القايمة مابتعرضهوش، فكانت بتوري شهر
    // تاني والجدول كله أصفار — رقمين متضادين على نفس الشاشة.
    state.reportMonthEnd = clampMonthKey(next);
    render();
  },

  reportPeriod: (el) => {
    state.reportPeriod = el.dataset.p; state.repPayAll = false;
    // أول مرة يفتح مخصص يبدأ من أول الشهر لحد النهاردة، وهو يعدّل من بعد كده
    if (el.dataset.p === 'custom' && state.reportFrom === state.reportTo) state.reportFrom = todayISO().slice(0, 8) + '01';
    render();
  },
  repQuick: (el) => {
    const t = todayISO(); const k = el.dataset.p;
    if (k === 'today') { state.reportFrom = t; state.reportTo = t; }
    else if (k === 'yesterday') { const y = addDays(t, -1); state.reportFrom = y; state.reportTo = y; }
    else if (k === 'd7') { state.reportFrom = addDays(t, -6); state.reportTo = t; }
    else { state.reportFrom = addDays(t, -29); state.reportTo = t; }
    state.repPayAll = false;
    render();
  },
  repPayAll: () => { state.repPayAll = !state.repPayAll; render(); },

  addUser: () => {
    if (cloudEnabled()) {
      openModal('إضافة مساعد', `
        <p class="small">في الوضع السحابي، المساعد بيعمل حسابه بنفسه:</p>
        <ol class="small" style="padding-inline-start:18px;line-height:1.9">
          <li>ابعتهوله لينك التطبيق.</li>
          <li>يفتحه ويختار «مساعد جديد؟ اعمل حساب» ويكتب اسمه وإيميله وكلمة سر.</li>
          <li>هتلاقيه هنا تحت «طلبات انضمام» وتوافق عليه وتحدد صلاحياته.</li>
        </ol>
        <div class="modal-foot"><button class="btn ghost" type="button" data-act="closeModal">تمام</button></div>`);
      return;
    }
    userModal();
  },
  editPerms: (el) => permsModal(el.dataset.id),
  toggleUser: (el) => { const u = db.users.find(x => x.id === el.dataset.id); if (!u) return; patchRec('users', u.id, { active: u.active === false }); render(); toast(u.active ? 'الحساب اتفعّل' : 'الحساب اتوقف'); },
  addService: () => serviceModal(null),
  editService: (el) => serviceModal(el.dataset.id),
  delService: (el) => { if (!confirm('تحذف الخدمة دي من القائمة؟')) return; delRec('services', el.dataset.id); render(); },
  addDrug: () => drugModal(),
  editDrug: (el) => drugModal(el.dataset.id),
  delDrug: (el) => {
    if (!confirm('تحذف الدواء ده من القائمة؟')) return;
    delRec('drugs', el.dataset.id);
    closeModal(); render(); toast('الدواء اتشال من القائمة');
  },

  forceUpdate: async () => {
    if (!confirm('هنمسح ملفات النسخة القديمة من التطبيق ونفتحه من جديد. بياناتك (المرضى والحسابات) مش هتتمسح. نكمل؟')) return;
    toast('بيحدّث النسخة…');
    try {
      if (window.caches && caches.keys) {
        const keys = await caches.keys();
        await Promise.all(keys.map(k => caches.delete(k)));
      }
      if (navigator.serviceWorker && navigator.serviceWorker.getRegistrations) {
        const regs = await navigator.serviceWorker.getRegistrations();
        await Promise.all(regs.map(r => r.unregister()));
      }
    } catch (e) {}
    setTimeout(() => { try { location.reload(); } catch (e) {} }, 500);
  },

  backupNow: async () => {
    try {
      toast('بيعمل نسخة…');
      const r = await Cloud.backupNow(db);
      toast('اتعملت نسخة (' + r.meta.records + ' سجل)');
      if (r.removed && r.removed.length) toast('اتمسحت ' + r.removed.length + ' نسخة قديمة');
      loadBackupList();
    } catch (e) { toast('النسخة فشلت: ' + (e.message || e)); }
  },
  restoreBackup: (el) => {
    if (window.BackupCore && window.BackupCore.RESTORE_DISABLED) return toast(window.BackupCore.RESTORE_DISABLED_MSG);
    const id = el.dataset.id;
    openModal('استعادة نسخة احتياطية', `
      <p class="small">الاستعادة هترجّع بيانات العيادة زي ما كانت في النسخة دي بالظبط: أي سجل اتضاف بعدها هيتحذف، وأي تعديل أو حذف بعدها هيرجع.</p>
      <p class="small" style="color:var(--danger);font-weight:600">ده تغيير كبير ومش بيترجع بضغطة. متأكد؟</p>
      <div class="modal-foot"><button class="btn danger" data-act="restoreConfirm" data-id="${esc(id)}">أيوه، استرجع</button>
        <button class="btn ghost" data-act="closeModal">إلغاء</button></div>`);
  },
  restoreConfirm: async (el) => {
    const id = el.dataset.id;
    closeModal();
    try {
      toast('بيعمل نسخة أمان من الوضع الحالي…');
      await Cloud.backupNow(db);
      toast('بيسترجع…');
      const r = await Cloud.restoreBackup(id);
      toast('اترجعت: ' + r.set + ' سجل، واتمسح ' + r.deleted);
      render();
    } catch (e) { toast('الاستعادة فشلت: ' + (e.message || e)); }
  },
  exportJSON: () => {
    // **الملف المصدَّر مافيهوش أسرار** (جرد ١/١ ٥:٠٥ ص): قبل كده كان بيصدّر `db` كامل —
    // يعني `users[].salt/hash` و`settings.backupSecret` — والملف ده بيتشير على واتساب
    // أو يتحفظ في أي مكان. الاستيراد متعوّد على غيابهم (`importFile`).
    const data = JSON.stringify(stripSecrets(JSON.parse(JSON.stringify(db))), null, 2);
    const blob = new Blob([data], { type: 'application/json' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = 'clinic-backup-' + todayISO() + '.json';
    document.body.appendChild(a); a.click(); a.remove();
    setTimeout(() => URL.revokeObjectURL(a.href), 3000);
    db.settings.lastBackupAt = new Date().toISOString();
    saveDB(); render(); toast('النسخة اتنزلت');
  },
  importPick: () => $('#importFile').click(),
  driveConnect: async () => {
    if (!window.DriveSync) return;
    if (!db.settings.driveClientId) return toast('حط الـ OAuth Client ID الأول واضغط حفظ');
    if (!window.DriveSync.needsReconnect && window.DriveSync.connected) {
      const ok = await window.DriveSync.ensureFresh();
      if (ok) { toast('الربط شغال واتجدد لوحده'); render(); return; }
    }
    toast('بيفتح موافقة جوجل…');
    const r = await window.DriveSync.connect();
    if (r && r.ok) toast('اتربط بجوجل واتعملت أول نسخة');
    else toast('الربط فشل: ' + ((r && r.error) || 'حاول تاني'));
    render();
  },
  setMotion: (el) => {
    const m = el && el.getAttribute('data-m');
    if (!m) return;
    db.settings.motion = m; saveDB(true);
    applyMotion(); render(); nav(state.route, state.param);
  },
  notifEnable: async () => { await notifEnable(); },
  notifRefresh: async () => { await fillNotifState(); toast('اتحدثت الحالة'); },
  notifTest: async () => {
    const ok = await showLocalNotif({ key: 'test-' + Date.now(), title: 'إشعار تجريبي', body: 'لو شفت ده على شاشة الموبايل يبقى الإشعارات شغالة تمام', route: 'settings' });
    toast(ok ? 'اتبعت — اقفل التطبيق وشوفه على الشاشة' : 'مقدرتش أبعت الإشعار');
  },
  notifSync: async () => {
    const r = await notifSyncDigest();
    toast(r && r.ok ? 'اتزامن' : 'مش قادر أوصل للسكربت — اتأكد من رابط النسخ بدون ربط');
  },
  scriptBackup: async () => {
    toast('بيبعت النسخة…');
    try {
      const r = await scriptBackupNow();
      toast(r && r.unconfirmed ? 'اتبعتت (مش قادر أقرا رد السكربت — اتأكد من درايف)' : ('اتعملت نسخة على درايف: ' + ((r && r.name) || '')));
    } catch (e) {
      toast('فشلت: ' + ((e && e.message) || e));
    }
    render();
  },
  driveBackup: async () => {
    if (!window.DriveSync) return;
    toast('بيعمل نسخة على درايف…');
    try {
      const r = await window.DriveSync.backupNow({ interactive: true });
      if (r && r.skipped === 'busy') return toast('فيه نسخة شغالة دلوقتي — استنى ثانية');
      if (r && r.skipped === 'empty') return toast('مفيش بيانات كفاية عشان تتعمل نسخة');
      const nm = (r && r.file && r.file.name) || 'نسخة جديدة';
      const when = fmtStamp((r && r.file && r.file.createdTime) || new Date().toISOString());
      toast('اتعملت نسخة على درايف: ' + nm + ' — ' + when + (r && r.removed ? ' (واتمسحت ' + r.removed + ' قديمة)' : ''));
      render();
    } catch (e) {
      const msg = (e && e.message) || String(e);
      logErr('نسخة درايف', msg);
      toast('النسخة فشلت: ' + (msg === 'AUTH_NEEDED' ? 'محتاج إعادة ربط من فوق' : msg));
      render();
    }
  },
  driveList: async () => {
    const box = $('#driveListBox');
    if (!box) return;
    box.innerHTML = '<span class="muted">بتحميل…</span>';
    try { box.innerHTML = await driveBackupsHTML(3); }
    catch (e) { box.innerHTML = '<span class="muted">مش قادر أجيب النسخ: ' + esc(e.message || '') + '</span>'; }
  },
  driveFind: async () => {
    const box = $('#driveListBox');
    if (!box) return;
    if (!window.DriveSync || !DriveSync.configured) return toast('حط الـ OAuth Client ID الأول واضغط حفظ');
    // صلاحية جوجل بتخلص كل ساعة وتجديدها محتاج دوسة منه — بنطلبها هنا الأول قبل أي قراءة
    box.innerHTML = '<span class="muted">بفتح صلاحية جوجل…</span>';
    try { await DriveSync.ensureToken(true); }
    catch (e) {
      box.innerHTML = '<div class="alert warn" style="margin-top:6px"><b>محتاج موافقة من جوجل</b><br>' +
        '<span class="small">عشان أشوف النسخ اللي على درايف لازم توافق مرة واحدة. اضغط «ربط حساب جوجل» ووافق على قراءة ملفات التطبيق.</span><br>' +
        '<button class="btn soft sm" data-act="driveConnect" style="margin-top:8px">ربط حساب جوجل</button></div>';
      return;
    }
    box.innerHTML = '<span class="muted">بجيب النسخ من درايف…</span>';
    let own = [], ownErr = '', old = [];
    try { own = await DriveSync.listBrief(3); } catch (e) { ownErr = (e && e.message) || String(e); }
    try { old = await DriveSync.listOldBackups(); } catch (e) { old = []; }

    let html = '<div class="small" style="margin:6px 0 4px"><b>نسخ التطبيق على درايف</b> <span class="muted">(أحدث 3)</span></div>';
    if (ownErr) {
      html += '<p class="hint" style="margin:4px 0;color:var(--danger)">مش قادر أقرا النسخ من درايف: ' +
        esc(/AUTH/i.test(ownErr) ? 'الصلاحية خلصت' : ownErr) + '</p>' +
        '<button class="btn ghost sm" data-act="driveConnect" style="margin-top:6px">إعادة ربط</button>';
    } else if (!own.length) {
      html += '<p class="hint" style="margin:4px 0">مفيش نسخ على درايف لسه — أول نسخة بتتعمل لما تضغط «نسخة على درايف دلوقتي».</p>';
    } else {
      html += own.map(function (b) {
        const empty = b.records === 0;
        const recs = (b.records === null || b.records === undefined) ? 'عدد السجلات مش معروف' : b.records + ' سجل';
        return '<div class="list-item" style="margin-top:6px"><div class="who" style="flex:1"><b>' + esc(fmtStamp(b.createdAt)) + '</b><small>' +
          b.kb + ' كيلوبايت · ' + esc(recs) + '</small></div>' +
          (empty ? '<span class="pill danger">فاضية</span>'
            : (window.BackupCore && window.BackupCore.RESTORE_DISABLED
              ? '<span class="pill">الاسترجاع متوقف مؤقتًا</span>'
              : '<button class="btn soft sm" data-act="driveRestore" data-id="' + esc(b.id) + '" data-records="' + esc(String(b.records)) + '">استعادة</button>')) +
          '</div>';
      }).join('');
    }
    if (old.length) {
      html += '<div class="small" style="margin:14px 0 4px"><b>نسخ التطبيق القديم</b> <span class="muted">(ملفات ClinicBackup-*.txt)</span></div>';
      html += old.map(function (b) {
        return '<div class="list-item" style="margin-top:6px"><div class="who" style="flex:1"><b dir="ltr">' + esc(b.name) + '</b><small>' + esc(fmtStamp(b.modifiedAt)) + ' · ' + Math.max(1, Math.round((b.bytes || 0) / 1024)) + ' كيلوبايت' + (b.inRoot ? '' : ' · في مجلد') + '</small></div>' +
          '<button class="btn soft sm" data-act="oldImport" data-id="' + esc(b.id) + '" data-name="' + esc(b.name) + '">تحويل واستيراد</button></div>';
      }).join('');
    }
    box.innerHTML = html;
  },
  oldImport: async (el) => {
    const id = el.dataset.id, name = el.dataset.name || '';
    try {
      toast('بيقرا الملف من درايف…');
      const text = await DriveSync.readText(id);
      if (!window.OldBackup || !OldBackup.detect(text)) { toast('الملف ده مش نسخة من التطبيق القديم'); return; }
      if (/^\s*\{/.test(text) && /"patients"\s*:/.test(text.slice(0, 400))) { toast('ده ملف نسخة جديدة مش قديمة — استخدم «استعادة»'); return; }
      const res = OldBackup.convert(text, name);
      const total = res.summary.patients + res.summary.visits + res.summary.payments;
      if (!total) { toast('الملف ده مفيهوش أي سجلات — مش هستورده'); return; }
      showOldSummary(res);
    } catch (e) { toast('فشل: ' + (e.message || e)); }
  },
  oldBannerImport: () => {
    if (!oldBanner) return;
    showOldSummary(oldBanner.res);
  },
  oldBannerDismiss: () => {
    try { if (oldBanner) localStorage.setItem(OLD_DISMISS_KEY, oldBanner.file.id); } catch (e) {}
    oldBanner = null;
    render();
  },
  oldImportConfirm: async () => {
    const res = pendingOldBackup;
    closeModal();
    if (!res) return;
    try { await applyIncoming(res.db); oldBanner = null; render(); }
    catch (e) { toast('الاستيراد فشل: ' + (e.message || e)); }
  },
  driveRestore: async (el) => {
    if (window.BackupCore && window.BackupCore.RESTORE_DISABLED) return toast(window.BackupCore.RESTORE_DISABLED_MSG);
    const id = el.dataset.id;
    if (el.dataset.records === '0') return toast('النسخة دي فاضية — مفيش سجلات جواها، مش هينفع تسترجع منها');
    toast('بقرا محتوى النسخة…');
    let sum = null;
    try { await DriveSync.ensureToken(true); } catch (e) {}
    try { sum = await DriveSync.summaryOf(id); } catch (e) { sum = null; }
    const c = (sum && sum.counts) || {};
    const row = (k, l) => c[k] ? `<div class="row" style="margin-top:5px"><span class="small" style="flex:1">${l}</span><span class="small" style="font-weight:700">${c[k]}</span></div>` : '';
    const rows = row('patients', 'مرضى') + row('visits', 'زيارات') + row('payments', 'دفعات') +
      row('bookings', 'حجوزات') + row('expenses', 'مصروفات') + row('followups', 'متابعات');
    openModal('استعادة نسخة من درايف', `
      <p class="small">${sum ? 'النسخة دي فيها:' : 'مش قادر أقرا محتوى النسخة دلوقتي.'}</p>
      ${sum ? `<div class="card" style="margin:8px 0;padding:10px 12px">${rows || '<span class="muted small">مفيش سجلات جواها</span>'}
        <p class="hint" style="margin:8px 0 0">إجمالي ${sum.records} سجل</p></div>` : ''}
      <p class="small" style="color:var(--danger);font-weight:600">لو كمّلت، بيانات العيادة الحالية هتتبدّل بالنسخة دي. هعمل نسخة أمان من وضعك الحالي قبلها، وهيفضل في زرار «رجوع للوضع قبل الاستعادة» بعدها.</p>
      <div class="modal-foot"><button class="btn danger" data-act="driveRestoreConfirm" data-id="${esc(id)}">أيوه، استرجع النسخة دي</button>
        <button class="btn ghost" data-act="closeModal">إلغاء</button></div>`);
  },
  driveRestoreConfirm: async (el) => {
    const id = el.dataset.id;
    closeModal();
    try {
      toast('بحفظ وضعك الحالي الأول…');
      // نسخة أمان محلية: دي الطريق للرجوع حتى لو درايف فشل بعد كده
      try {
        const snap = window.BackupCore.snapshotFromDB(db);
        secSetText(PRE_RESTORE_KEY, JSON.stringify({ at: new Date().toISOString(), snap: snap }));
      } catch (e) {}
      try { await window.DriveSync.backupNow(); } catch (e) {}
      toast('بيسترجع…');
      const r = await window.DriveSync.restore(id);
      toast('اترجعت: ' + r.set + ' سجل، واتمسح ' + r.deleted + ' — وفي زرار «رجوع للوضع قبل الاستعادة» لو مش عاجبك');
      render();
    } catch (e) { toast('الاستعادة فشلت: ' + (e.message || e)); }
  },
  driveUndoRestore: async () => {
    let j = null;
    try { j = JSON.parse(secGetText(PRE_RESTORE_KEY) || 'null'); } catch (e) { j = null; }
    if (!j || !j.snap) return toast('مفيش وضع محفوظ للرجوع');
    if (!confirm('هرجّع بياناتك زي ما كانت قبل الاستعادة. نكمل؟')) return;
    try {
      const snap = j.snap;
      let r;
      if (window.Cloud && Cloud.online) r = await Cloud.applySnapshot(snap);
      else r = window.BackupCore.applyToLocalDB(snap);
      secDropText(PRE_RESTORE_KEY);
      toast('رجعت زي ما كانت: ' + r.set + ' سجل');
      render();
    } catch (e) { toast('الرجوع فشل: ' + (e.message || e)); }
  },
  newExpenseCat: () => {
    const form = document.querySelector('#modalBody form[data-form=expense]');
    if (form) {
      state.expenseDraft = {
        amount: (form.querySelector('[name=amount]') || {}).value || '',
        date: (form.querySelector('[name=date]') || {}).value || '',
        note: (form.querySelector('[name=note]') || {}).value || '',
        category: (form.querySelector('[name=category]') || {}).value || '',
        editId: form.dataset.id || ''
      };
    }
    expenseCatModal();
  },
  closeExpenseCat: () => {
    if (state.expenseDraft) { expenseModal(state.expenseDraft.editId || ''); return; }
    closeModal(); render();
  },
  delExpenseCat: (el) => {
    const name = el.dataset.name || '';
    if (!confirm('تشيل نوع "' + name + '" من القايمة؟ المصروفات المسجلة بيه مش هتتأثر.')) return;
    patchClinic({ expenseCats: customExpenseCats().filter(function (c) { return c !== name; }) });
    render(); toast('النوع اتشال من القايمة');
  },
  resetAll: () => {
    if (!confirm('ده هيمسح كل بيانات العيادة من الجهاز. متأكد؟')) return;
    if (!confirm('آخر تأكيد: مسح نهائي؟')) return;
    secDropText(DB_KEY);
    secDropText(DB_KEY_CLOUD_CACHE);
    localStorage.removeItem('clinic_migrated_v1');
    secDropText(SESSION_KEY);
    location.reload();
  }
};

/* ---------------------------- FORMS ---------------------------- */
function formData(form) {
  const f = new FormData(form), o = {};
  f.forEach((v, k) => { o[k] = typeof v === 'string' ? v.trim() : v; });
  return o;
}

const FORMS = {
  supply: (form) => {
    const d = formData(form);
    if (!String(d.name || '').trim()) return toast('اكتب اسم الصنف');
    const qty = Math.max(1, Number(d.qty) || 1);
    const id = d.id || '';
    if (id) {
      patchRec('supplies', id, { name: String(d.name).trim(), qty: qty, storeId: d.storeId, note: d.note || '' });
    } else {
      addRec('supplies', {
        name: String(d.name).trim(), qty: qty, storeId: d.storeId, note: d.note || '',
        status: 'need', createdAt: new Date().toISOString()
      });
    }
    closeModal(); render(); toast(id ? 'الصنف اتعدّل' : 'اتضاف للنواقص');
  },
  store: (form) => {
    const d = formData(form);
    if (!String(d.name || '').trim()) return toast('اكتب اسم الاستور');
    const id = d.id || '';
    const body = { name: String(d.name).trim(), phone: String(d.phone || '').replace(/\s/g, ''), opening: Math.round((Number(d.opening) || 0) * 100) / 100 };
    if (id) patchRec('stores', id, body); else addRec('stores', Object.assign({ createdAt: new Date().toISOString() }, body));
    closeModal(); render(); toast(id ? 'الاستور اتعدّل' : 'الاستور اتضاف');
  },
  storeBuy: (form) => {
    const d = formData(form);
    const badBuy = moneyProblem(d.amount, 'المبلغ');
    if (badBuy) return toast(badBuy);
    const val = Math.round((Number(d.amount) || 0) * 100) / 100;
    if (val <= 0) return toast('اكتب المبلغ');
    addStoreBuy(d.storeId, val, d.date || todayISO());
    closeModal(); render(); toast('المصروف اتسجل على حساب الاستور');
  },
  storePay: (form) => {
    const d = formData(form);
    const badPay2 = moneyProblem(d.amount, 'المبلغ');
    if (badPay2) return toast(badPay2);
    const val = Math.round((Number(d.amount) || 0) * 100) / 100;
    if (val <= 0) return toast('اكتب المبلغ');
    addStorePay(d.storeId, val, d.date || todayISO(), d.note || '');
    closeModal(); render(); toast('الدفعة اتسجلت ومصروفها كمان');
  },
  supplySettings: (form) => {
    const d = formData(form);
    db.settings.supplyTemplate = String(d.template || '').trim();
    saveDB(true);
    closeModal(); render(); toast('نص الرسالة اتحفظ');
  },
  cloudSetup: async (form) => {
    const d = formData(form);
    if (d.pass !== d.pass2) return toast('كلمتين السر مش زي بعض');
    if (String(d.pass).length < 6) return toast('كلمة السر 6 حروف على الأقل');
    setupBusy = true;
    try {
      await Cloud.signUp(d.email, d.pass);
      try {
        await Cloud.createClinic({ name: d.clinicName });
      } catch (eC) {
        setupBusy = false;
        await Cloud.signOutUser().catch(() => {});
        $('#lock-body').innerHTML = cloudLoginHTML();
        return toast('مش قادر أنشئ العيادة — يا إما عيادة معمولة بالفعل (سجّل دخول بحسابك)، يا إما قواعد Firestore لسه ما اتنشرتش صح');
      }
      try {
        await Cloud.createAdminDoc(d.name, d.email);
      } catch (eD) {
        setupBusy = false;
        await Cloud.signOutUser().catch(() => {});
        $('#lock-body').innerHTML = cloudLoginHTML();
        return toast('القواعد رفضت إنشاء حساب المدير — راجع خطوة Firestore Rules');
      }
      if (!db.services.length) db.services = SEED_SERVICES.map((x, i) => ({ id: uid('svc'), name: x.name, price: x.price, active: true, order: i }));
      const batchItems = db.services.map(x => ({ coll: 'services', item: x }));
      for (const b of batchItems) { try { await Cloud.write(b.coll, b.item.id, b.item); } catch (e) {} }
      await new Promise(r => setTimeout(r, 400));
    } catch (e) {
      setupBusy = false;
      return toast(authErrorMsg(e));
    }
    setupBusy = false;
    await enterCloudApp();
  },
  cloudLogin: async (form) => {
    const d = formData(form);
    try { await Cloud.signIn(d.email, d.pass); }
    catch (e) { toast(authErrorMsg(e)); }
  },
  cloudSignup: async (form) => {
    const d = formData(form);
    if (d.pass !== d.pass2) return toast('كلمتين السر مش زي بعض');
    setupBusy = true;
    try {
      await Cloud.signUp(d.email, d.pass);
      try {
        await Cloud.createPendingAssistant(d.name, d.email);
      } catch (eP) {
        // الحساب اتعمل بس الطلب ما اتكتبش: منسيبش حد داخل بجلسة ناقصة — بنخرج ونقول له يعيد
        setupBusy = false;
        await Cloud.signOutUser().catch(() => {});
        logErr('رفض السحابة', 'طلب مساعد: ' + ((eP && eP.message) || eP));
        $('#lock-body').innerHTML = cloudSignupHTML();
        return toast('الحساب اتعمل بس الطلب ما اتسجلش — جرّب تاني');
      }
    } catch (e) {
      setupBusy = false;
      // الإيميل معمول بيه حساب قبل كده (مثلًا الدكتور مسحه من العيادة): منعملش حساب جديد،
      // بنوديه لشاشة الدخول بنفس الإيميل وكلمة السر اللي كتبها، والدخول بيعمل طلب جديد.
      if (e && e.code === 'auth/email-already-in-use') {
        $('#lock-body').innerHTML = cloudLoginHTML();
        const em = $('#lock-body input[name=email]'); if (em) em.value = d.email || '';
        const pw = $('#lock-body input[name=pass]'); if (pw) pw.value = d.pass || '';
        return toast('الإيميل ده معمول بيه حساب قبل كده. دوس دخول بنفس كلمة السر');
      }
      return toast(authErrorMsg(e));
    }
    setupBusy = false;
    await enterCloudApp();
  },

  setup: async (form) => { await handleSetup(form); },
  login: async (form) => { await handleLogin(form); },

  booking: (form) => {
    const d = formData(form), id = form.dataset.id;
    let patientId = d.patientId;
    const typedName = String(d.newName || '').trim();
    // اسم جديد مكتوب في الخانة معناه مريض جديد — مش نحط الحجز على المريض اللي اتختار بالغلط
    if (typedName && patientId) patientId = '';
    if (!patientId) {
      if (!typedName) return toast('اختار مريض أو اكتب اسم مريض جديد');
      const p = addRec('patients', { id: uid('pat'), name: typedName, phone: d.newPhone || '', address: d.address || '', notes: '', createdAt: new Date().toISOString() });
      patientId = p.id;
    } else if (String(d.address || '').trim() && patientById(patientId)
      && String(patientById(patientId).address || '').trim() !== String(d.address).trim()) {
      patchRec('patients', patientId, { address: String(d.address).trim() });
    }
    const pat = patientById(patientId);
    const sv = svcRead(form.querySelector('[data-svc-editor]'));
    const rec = {
      patientId,
      patientName: pat ? pat.name : typedName,
      phone: (pat && pat.phone) || d.newPhone || '',
      items: sv.items, discount: sv.discount,
      serviceId: (sv.items[0] && sv.items[0].serviceId) || '',
      serviceName: sv.items.map(i => i.name).filter(Boolean).join(' + '),
      price: sv.net, date: d.date, time: d.time || '16:00', notes: d.notes || ''
    };
    if (id) {
      patchRec('bookings', id, rec);
    } else {
      addRec('bookings', Object.assign({ id: uid('bk'), status: 'booked', createdAt: new Date().toISOString(), by: (currentUser() || {}).name || '' }, rec));
    }
    closeModal(); render(); toast(id ? 'الحجز اتعدل' : 'الحجز اتسجل');
  },

  patient: (form) => {
    const d = formData(form), id = form.dataset.id;
    if (!String(d.name || '').trim()) { logErr('مريض مرفوض', 'مفيش اسم'); return toast('اكتب اسم المريض الأول'); }
    const rec = {
      name: String(d.name).trim(), phone: d.phone || '', address: d.address || '', notes: d.notes || ''
    };
    if (id) {
      patchRec('patients', id, rec);
      closeModal(); render(); toast('بيانات المريض اتحفظت');
      return;
    }
    // مريض جديد: بنروح على ملفه على طول عشان يضيف الخدمة والدفعة من غير ما يدور عليه
    const p = addRec('patients', Object.assign({ id: uid('pat'), createdAt: new Date().toISOString() }, rec));
    closeModal();
    nav('patient', p.id);
    toast('المريض اتسجل — ضيف الخدمة والدفعة من هنا');
  },

  visit: (form) => {
    const d = formData(form), pid = form.dataset.id;
    const sv = svcRead(form.querySelector('[data-svc-editor]'));
    if (!pid) { logErr('زيارة مرفوضة', 'مفيش مريض'); return toast('مش لاقي المريض — اقفل الصفحة وافتحها تاني'); }
    if (!sv.items.length && !sv.gross) { logErr('زيارة مرفوضة', 'مفيش خدمة'); return toast('اختار خدمة الأول من «ضيف خدمة» وبعدها احفظ'); }
    if (!d.date) { logErr('زيارة مرفوضة', 'مفيش تاريخ'); return toast('اكتب التاريخ بالشكل يوم/شهر/سنة'); }
    const visitDisc = Math.min(sv.discount, sv.gross);
    const extraDisc = Math.round((sv.discount - visitDisc) * 100) / 100;
    // **زيارة بسعر صفر من عضو مش عنده «الحسابات»** (المراجع ١/١ ٦:٠٧ ص): القواعد
    // `pricedFromList` بتقبلها بس لو `serviceId` فاضي و`items` فاضية (أو بند واحد سعره
    // صفر). قبل كده كان بيتبعت `serviceId` بتاع البند، والسحابة كانت بترفض الزيارة كلها.
    const zeroForList = !(sv.net > 0) && !can('accounts');
    const vRec = addRec('visits', {
      id: uid('v'), patientId: pid, date: d.date,
      items: zeroForList ? [] : sv.items, discount: zeroForList ? 0 : visitDisc,
      serviceId: zeroForList ? '' : ((sv.items[0] && sv.items[0].serviceId) || ''),
      serviceName: sv.items.map(i => i.name).filter(Boolean).join(' + ') || 'خدمة مخصصة',
      price: sv.net, notes: d.notes || '', createdAt: new Date().toISOString()
    });
    // قفل الفلوس: من غير صلاحية الحسابات مفيش أي دفعة ولا خصم — الزيارة بس
    const paid = can('accounts') ? num(d.paid) : 0;
    if (paid > 0) {
      const vu = currentUser() || {};
      const vrec = { id: uid('pay'), patientId: pid, amount: paid, date: d.date, method: d.method || 'كاش', note: 'مع الزيارة', visitId: vRec.id, by: vu.name || '', byUid: vu.id || '', createdAt: new Date().toISOString() };
      // دفعة المساعد مع الزيارة مستنية تأكيد الدكتور برضه
      if (vu.role !== 'admin') { vrec.status = PAY_PENDING; vrec.pendingAt = vrec.createdAt; }
      addRec('payments', vrec);
    }
    if (extraDisc > 0 && can('accounts')) addRec('discounts', { id: uid('dsc'), patientId: pid, amount: extraDisc, date: d.date, note: 'خصم على الحساب مع زيارة ' + dmy(d.date), createdAt: new Date().toISOString() });
    closeModal(); render(); toast(extraDisc > 0 ? 'الزيارة اتسجلت — وخصم ' + moneyTxt(extraDisc) + ' على الحساب' : 'الزيارة اتسجلت');
  },

  money: (form) => {
    const pid = form.dataset.id;
    const rows = Array.from(form.querySelectorAll('.money-row'));
    let changed = 0, blockedPay = 0, blockedMoney = 0;
    // سعر الزيارة والخصومات للدكتور بس (قرار الدكتور ٢/١ ٦:٠٥ م)
    const bossMoney = (currentUser() || {}).role === 'admin';
    rows.forEach(r => {
      const id = r.dataset.id;
      const amt = num((r.querySelector('.mr-amt') || {}).value);
      if (r.dataset.kind === 'visit') {
        if (!bossMoney) { blockedMoney++; return; }
        const v = db.visits.find(x => x.id === id);
        if (!v) return;
        const old = Number(v.price) || 0;
        if (Math.abs(amt - old) > 0.001) {
          const patchObj = { price: amt };
          const g = recGross(v);
          if (g > 0.001) {
            // بنحافظ على قيمة الخدمة زي ما هي، والفرق بيتحسب خصم — عشان الخصم ميتلغييش
            if (amt <= g + 0.001) {
              patchObj.discount = Math.round(Math.max(0, g - amt) * 100) / 100;
            } else if (Array.isArray(v.items) && v.items.length) {
              const items = v.items.map(i => Object.assign({}, i));
              items[0].price = Math.round(((Number(items[0].price) || 0) + (amt - g)) * 100) / 100;
              patchObj.items = items;
              patchObj.discount = 0;
            }
          } else if (Array.isArray(v.items) && v.items.length) {
            const items = v.items.map(i => Object.assign({}, i));
            items[0].price = Math.round(((Number(items[0].price) || 0) + (amt - old)) * 100) / 100;
            patchObj.items = items;
          }
          patchRec('visits', id, patchObj);
          changed++;
        }
      } else if (r.dataset.kind === 'disc') {
        if (!bossMoney) { blockedMoney++; return; }
        const x = (db.discounts || []).find(y => y.id === id);
        if (!x) return;
        if (Math.abs(amt - (Number(x.amount) || 0)) > 0.001) {
          patchRec('discounts', id, { amount: amt });
          changed++;
        }
      } else {
        const x = db.payments.find(y => y.id === id);
        if (!x) return;
        // حارس «بانتظار التأكيد»: المساعد مايعدّلش مدخل غيره ولا مدخل اتأكد خلاص
        if (!payEditable(x)) { blockedPay++; return; }
        const method = (r.querySelector('.mr-method') || {}).value || x.method || 'كاش';
        if (Math.abs(amt - (Number(x.amount) || 0)) > 0.001 || method !== x.method) {
          const eu = currentUser() || {};
          patchRec('payments', id, { amount: amt, method: method, editedAt: new Date().toISOString(), editedBy: eu.name || '' });
          changed++;
        }
      }
    });
    const keepP = rows.filter(r => r.dataset.kind === 'pay').map(r => r.dataset.id);
    const keepD = rows.filter(r => r.dataset.kind === 'disc').map(r => r.dataset.id);
    // الزيارة مابقتش بتتمسح من الشاشة دي خالص — كان ده بيسيب دفعة متعلقة بزيارة متمسوحة،
    // وكان بيمسح زيارة اتسجلت على تليفون تاني والت sheet مفتوح. حذف الزيارة له مسار واحد بس: جدول الزيارات.
    // **المسح بيتحسب على الدفعات اللي المساعد مسموح له بيها بس** (قرار الدكتور ٢/١):
    // الشاشة للمساعد بتعرض مدخلاته هو اللي بانتظار التأكيد بس، فلو حسبنا الحذف على كل
    // دفعات المريض، أي حفظ كان بيمسح كل مدفوعات حد تاني.
    const goneP = storedPayments().filter(x => x.patientId === pid && payEditable(x) && keepP.indexOf(x.id) < 0).map(x => x.id);
    const goneD = bossMoney ? (db.discounts || []).filter(x => x.patientId === pid && keepD.indexOf(x.id) < 0).map(x => x.id) : [];
    // المسح محتاج «الحسابات» + «المسح» زي ما القواعد بتطلب، وأزرار المسح في القوايم مخفية
    // من غير الصلاحية — فشيل السطر من الجدول هنا لازم يتبع نفس الشرط، ويقول السبب لو مش مسموح.
    const goneAll = goneP.length + goneD.length;
    const canDel = can('delete');
    if (canDel) {
      goneP.forEach(id => delRec('payments', id));
      goneD.forEach(id => delRec('discounts', id));
    }
    closeModal(); render();
    const removed = canDel ? goneAll : 0;
    const blockedNote = (!canDel && goneAll > 0)
      ? ' — ' + goneAll + ' سطر اتشال من الجدول وما اتمسحش (مش عندك صلاحية المسح)' : '';
    if (!changed && !removed) {
      return toast(blockedMoney && !blockedPay
        ? 'سعر الزيارة والخصومات للدكتور بس — انت بتعدّل دفعاتك اللي بانتظار التأكيد'
        : blockedPay
        ? 'في ' + blockedPay + ' دفعة مش بتاعتك أو اتأكدت خلاص — التعديل للدكتور'
        : blockedNote
        ? 'مش عندك صلاحية المسح — ' + goneAll + ' سطر اتشال من الجدول وما اتمسحش'
        : 'مفيش حاجة اتغيرت');
    }
    toast((changed ? 'اتعدل ' + changed + ' مبلغ' : '') + (changed && removed ? ' و' : '') + (removed ? 'اتمسح ' + removed + ' سطر' : '') + blockedNote + (blockedPay ? ' — و' + blockedPay + ' دفعة مش بتاعتك ما اتلمستش' : ''));
  },

  discount: (form) => {
    // الخصم بيلغي فلوس: قرار الدكتور ٢/١ ٦:٠٥ م إنه للدكتور بس
    if (((currentUser() || {}).role) !== 'admin') return toast('الخصومات للدكتور بس');
    const pid = form.dataset.id, editId = form.dataset.edit;
    const d = formData(form);
    const badDisc = moneyProblem(d.amount, 'مبلغ الخصم');
    if (badDisc) return toast(badDisc);
    const amount = Math.round(num(d.amount) * 100) / 100;
    if (!(amount > 0)) return toast('اكتب مبلغ الخصم');
    const txt = form.querySelector('input[data-act=dateText]');
    const typed = txt ? parseDMY(txt.value) : null;
    if (txt && (txt.dataset.bad || !typed)) return toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026');
    const dateISO = typed || d.date;
    const rec = { patientId: pid, amount: amount, date: dateISO, note: d.note || '' };
    if (editId) { patchRec('discounts', editId, rec); closeModal(); render(); return toast('الخصم اتعدل'); }
    addRec('discounts', Object.assign({ id: uid('dsc'), createdAt: new Date().toISOString() }, rec));
    closeModal(); render(); toast('الخصم اتسجل — ' + moneyTxt(amount) + ' اتخصمت من اللي عليه');
  },

  payment: (form) => {
    const d = formData(form);
    if (!d.patientId) return toast('اختار المريض');
    const badPay = moneyProblem(d.amount, 'الدفعة');
    if (badPay) return toast(badPay);
    // **معرّف ثابت للفتحة الواحدة** (المراجع ١/١ ٥:٠٥ ص): الضغطة المكررة كانت
    // بتعمل `uid('pay')` جديد كل مرة ⇒ دفعتين. دلوقتي الـnonce بيتولد مرة عند فتح
    // الفورم، والمعرّف منه — فالتاني بيكتب فوق الأول بدل ما يزوّد دفعة.
    if (!form.dataset.nonce) form.dataset.nonce = uid('n');
    const payId = 'pay_' + form.dataset.nonce;
    if (db.payments.some(x => x.id === payId)) return toast('الدفعة دي اتسجلت خلاص');
    const u = currentUser() || {};
    const isBoss = u.role === 'admin';
    const rec = { id: payId, patientId: d.patientId, amount: num(d.amount), date: d.date, method: d.method || 'كاش', note: d.note || '', by: u.name || '', byUid: u.id || '', createdAt: new Date().toISOString() };
    // مدخل المساعد بيتسجل «بانتظار التأكيد» ومابيدخلش الأرصدة لحد ما الدكتور يأكد. مدخل الدكتور زي ما هو.
    if (!isBoss) { rec.status = PAY_PENDING; rec.pendingAt = rec.createdAt; }
    addRec('payments', rec);
    closeModal(); render();
    toast(isBoss ? 'الدفعة اتسجلت' : 'الدفعة اتسجلت — بانتظار تأكيد الدكتور');
  },

  payEdit: (form) => {
    const x = db.payments.find(y => y.id === form.dataset.id);
    if (!x) return toast('مش لاقي الدفعة دي — حدّث الصفحة وجرّب تاني');
    if (!payEditable(x)) return toast('الدفعة دي مش بتاعتك أو اتأكدت خلاص — التعديل للدكتور');
    const d = formData(form);
    const bad = moneyProblem(d.amount, 'الدفعة');
    if (bad) return toast(bad);
    const u = currentUser() || {};
    patchRec('payments', x.id, {
      amount: Math.round(num(d.amount) * 100) / 100,
      method: d.method || x.method || 'كاش',
      editedAt: new Date().toISOString(), editedBy: u.name || ''
    });
    closeModal(); render(); toast('الدفعة اتعدلت');
  },

  checkout: (form) => {
    const d = formData(form), b = db.bookings.find(x => x.id === form.dataset.id);
    if (!b) return;
    // الميعاد الجاي: لازم يتقرأ ويتأكد قبل تسجيل أي حاجة
    const fuTxtEl = form.querySelector('#ckFuText');
    const fuText = fuTxtEl ? String(fuTxtEl.value || '').trim() : '';
    const fuTyped = fuText ? parseDMY(fuText) : null;
    if (fuText && !fuTyped) return toast('تاريخ الميعاد الجاي بالشكل ده: يوم/شهر/سنة مثال 16/12/2026');
    // الحجز بيتقفل مرة واحدة بس: دوسة مكررة أو جهاز تاني مايعملوش زيارة ودفعة تانيين
    if (b.status === 'done' || db.visits.some(v => v.bookingId === b.id)) return toast('الحجز ده اتخلص قبل كده — الزيارة متسجلة بالفعل');
    const sv = svcRead(form.querySelector('[data-svc-editor]'));
    const price = sv.net;
    const visitDisc = Math.min(sv.discount, sv.gross);
    const extraDisc = Math.round((sv.discount - visitDisc) * 100) / 100;
    // قفل الفلوس في «خلص» كمان: من غير صلاحية الحسابات المبلغ بيتجاهل تمامًا
    const paid = can('accounts') ? num(d.paid) : 0;
    const owed = patientBalance(b.patientId);
    // مفيش سعر (متابعة): أي دفعة مسموحة وبتتخصم من حساب المريض.
    // فيه سعر: الدفعة الزايدة مسموحة لو عليه فلوس قديمة، ومرفوضة لو مفيش عليه حاجة (غالبًا غلطة في الرقم).
    if (price > 0 && paid > price && owed <= 0.001) return toast('دفع الآن أكتر من السعر — راجع المبلغ');
    const serviceName = sv.items.map(i => i.name).filter(Boolean).join(' + ') || b.serviceName || 'متابعة';
    // **نفس الشرط في «خلص»**: متابعة بسعر صفر من غير «الحسابات» لازم تروح من غير
    // `serviceId` ومن غير بنود، وإلا القواعد ترفض الزيارة (١/١ ٦:٠٧ ص).
    const zeroForList = !(price > 0) && !can('accounts');
    const firstSvc = zeroForList ? '' : ((sv.items[0] && sv.items[0].serviceId) || b.serviceId || '');
    const wasSettled = patientBalance(b.patientId) <= 0.001 && patientCharges(b.patientId) > 0.001;
    const vRec = addRec('visits', { id: 'v' + b.id, patientId: b.patientId, date: b.date, items: zeroForList ? [] : sv.items, discount: zeroForList ? 0 : visitDisc, serviceId: firstSvc, serviceName: serviceName, price: price, notes: b.notes || '', bookingId: b.id, createdAt: new Date().toISOString() });
    // **دفعة «خلص» معرّفها من الزيارة، مش عشوائي** (المراجع ١/١): الفحص اللي فوق
    // بيتشوف حالة الحجز على **الجهاز ده**، فجهازين (الدكتور والمساعد، أو تليفون وتابلت)
    // بيفتحوا نفس الحجز بيعملوا الاتنين زيارة ودفعة. الزيارة معرّفها ثابت (`v` + معرّف
    // الحجز) فبتتكتب مرة واحدة، لكن الدفعة كانت `uid('pay')` جديد كل مرة ⇒ دفعتين على
    // زيارة واحدة: إجمالي اليوم يزيد ورصيد المريض يبقى بالسالب.
    // دلوقتي المعرّف `pay_` + معرّف الزيارة: تاني جهاز بيكتب فوق نفس المستند بدل ما
    // يزوّد دفعة. الدفعات اليدوية (شاشة الدفعة، وملف المريض) لسه معرّفها فريد — قرار
    // الدكتور ٢٩/١٢ إن كل دفعة سجل لوحدها — والحارس ده على مسار «خلص» بس، اللي بيحصل
    // مرة واحدة للحجز.
    const payId = 'pay_' + vRec.id;
    if (paid > 0) {
      const u = currentUser() || {};
      const isBoss = u.role === 'admin';
      const prior = db.payments.find(x => x.id === payId);
      const differs = prior && Math.abs(num(prior.amount) - paid) > 0.001;
      // **تحذير في السجل، مش منع** (قرار المراجع ١/١): جهازين خلصوا نفس الحجز بمبلغين
      // مختلفين — اللي بيكتب الأخير هو اللي يبقى. الحالة دي مقبولة، بس ماتعديش في صمت:
      // بتتكتب في سجل الأحداث اللي الدكتور بيقراه، فيها المبلغين ومين سجّل.
      if (differs) {
        auditWarn('payment_overwrite', b.id, b.patientName || '',
          'دفعة «خلص» لنفس الحجز كانت ' + moneyTxt(num(prior.amount)) + ' من ' + (prior.by || 'جهاز تاني') +
          '، واتكتبت ' + moneyTxt(paid) + ' — الأخير هو اللي اتحفظ', 'checkout');
      }
      // نفس المبلغ = الدفعة اتسجلت خلاص على الجهاز ده أو على جهاز تاني ⇒ مفيش كتابة.
      // مبلغ مختلف = **تعديل على نفس المستند** (`patchRec`، مش `addRec`): `addRec` بيضيف
      // سطر جديد في المرآة، فالدفعة كانت هتتعد مرتين على الشاشة (٢٠٠ + ٣٠٠) وهي مستند
      // واحد في السحابة.
      // **حارس «بانتظار التأكيد» (قرار الدكتور ٢/١)**: المساعد بيسجّل مستنية، ومابيلمسش
      // مدخل حد تاني ولا مدخل الدكتور اتأكد خلاص.
      const locked = prior && !payEditable(prior);
      if (locked) {
        toast('الدفعة اللي على الحجز ده مش بتاعتك أو اتأكدت خلاص — التعديل للدكتور');
      } else if (!prior) {
        const prec = { id: payId, patientId: b.patientId, amount: paid, date: b.date, method: d.method || 'كاش', note: 'حساب الحجز', visitId: vRec.id, by: u.name || '', byUid: u.id || '', createdAt: new Date().toISOString() };
        if (!isBoss) { prec.status = PAY_PENDING; prec.pendingAt = prec.createdAt; }
        addRec('payments', prec);
      } else if (differs) {
        patchRec('payments', payId, { amount: paid, method: d.method || 'كاش', by: u.name || '', byUid: u.id || '', editedAt: new Date().toISOString(), editedBy: u.name || '' });
      }
    }
    // الجزء اللي فوق سعر الزيارة بيتسجل خصم على حساب المريض، عشان ينزل من اللي عليه فعلًا
    // الخصم بيلغي فلوس، فمحتاج صلاحية «الحسابات» — نفس شرط مسار تسجيل الزيارة فوق.
    // من غير الصلاحية: الزيارة والدفعة بيتسجلوا، والخصم ما بيتسجلش، وبنقولها للمستخدم صريحة.
    const discBlocked = extraDisc > 0 && !can('accounts');
    if (extraDisc > 0 && can('accounts')) addRec('discounts', { id: 'd' + b.id, patientId: b.patientId, amount: extraDisc, date: b.date, note: 'خصم على الحساب مع زيارة ' + dmy(b.date), createdAt: new Date().toISOString() });
    // القواعد بتسمح لعضو من غير «الحسابات» يغيّر حالة الحجز بس، بشرط ما يلمسش الخدمة ولا الخصم ولا السعر.
    // فلو لمستهم، منبعتش تحديث الحجز خالص: السحابة كانت بترفضه في نص الليل والسجل يفضل «محجوز» عند المدير
    // والجهاز يفضل فاكره «خلص». الأفضل إن الاتنين يتفقوا على إن الحجز لسه محجوز، ونقولها للمستخدم بالاسم.
    const canonItems = (arr) => JSON.stringify((Array.isArray(arr) ? arr : []).map(i => {
      const o = {};
      Object.keys(i || {}).sort().forEach(k => { const v = i[k]; o[k] = typeof v === 'number' ? Math.round(v * 100) / 100 : v; });
      return o;
    }));
    const bookDiff = canonItems(sv.items) !== canonItems(b.items)
      || Math.abs(Number(visitDisc) - Number(b.discount || 0)) > 0.001
      || Math.abs(Number(price) - Number(b.price || 0)) > 0.001;
    const bookBlocked = !can('accounts') && bookDiff;
    if (!bookBlocked) patchRec('bookings', b.id, { status: 'done', doneAt: new Date().toISOString(), items: sv.items, discount: visitDisc, serviceId: firstSvc, serviceName: serviceName, price: price });
    // الميعاد الجاي: بيتحدد من الشاشة دي بإيده — فاضي = مفيش متابعة جديدة
    let fuMsg = '';
    if (can('book')) {
      const nowISO = new Date().toISOString();
      const openFu = (db.followups || []).find(f => f && f.patientId === b.patientId && !f.done && !f.cancelled);
      if (fuTyped) {
        if (openFu) patchRec('followups', openFu.id, { date: fuTyped, lastAction: 'moved', lastActionAt: nowISO, setFrom: 'checkout' });
        else addRec('followups', {
          id: uid('fu'), patientId: b.patientId, date: fuTyped, note: '',
          done: false, cancelled: false, setFrom: 'checkout', createdAt: nowISO
        });
        fuMsg = ' · الميعاد الجاي ' + dmy(fuTyped);
      } else if (form.dataset.fuCancel === '1' && openFu) {
        patchRec('followups', openFu.id, { cancelled: true, cancelledAt: nowISO, lastAction: 'cancelled' });
        fuMsg = ' · المتابعة اتلغت';
      }
    }
    const say = (m) => toast(fuMsg ? m + fuMsg : m);
    closeModal(); render();
    const left = Math.round((price - paid) * 100) / 100;
    const after = Math.round(patientBalance(b.patientId) * 100) / 100;
    // من غير صلاحية الحسابات: رسالة من غير أي مبلغ
    if (!can('accounts')) return say(bookBlocked
      ? (discBlocked
        ? 'الزيارة اتسجلت — مش عندك صلاحية الخصم فمفيش خصم اتسجل، والحجز نفسه ما اتقفلش: تعديل الخدمة أو الخصم أو السعر محتاج صلاحية الحسابات، والحجز لسه محجوز عند المدير'
        : 'الزيارة اتسجلت — بس الحجز نفسه ما اتقفلش: تعديل الخدمة أو الخصم أو السعر محتاج صلاحية الحسابات، والحجز لسه محجوز عند المدير')
      : (discBlocked
        ? 'الزيارة اتسجلت — مش عندك صلاحية الخصم، فمفيش خصم اتسجل على الحساب. الحساب عند المدير'
        : 'الزيارة اتسجلت — الحساب عند المدير'));
    say(!price
      ? (paid > 0
        ? 'الزيارة اتسجلت متابعة — اتحصل ' + moneyTxt(paid) + (after > 0.001 ? '، الباقي عليه ' + moneyTxt(after) : '، الحساب مسدد')
        : (sv.discount > 0
          ? 'الزيارة اتسجلت — الخصم ' + moneyTxt(sv.discount) + (extraDisc > 0 ? ' (' + moneyTxt(extraDisc) + ' منه على الحساب)' : '') + ' غطّى الحساب' + (after > 0.001 ? '، والباقي عليه ' + moneyTxt(after) : '، والحساب مسدد')
          : (after > 0.001
            ? 'الزيارة اتسجلت — من غير فلوس، والباقي عليه ' + moneyTxt(after)
            : (wasSettled ? 'الزيارة اتسجلت — الحساب مسدد' : 'الزيارة اتسجلت — مجانية من غير حساب'))))
      : left > 0 ? 'الزيارة اتسجلت — الباقي ' + moneyTxt(left) + ' مديونية على ' + b.patientName
      : (sv.discount > 0 ? 'الزيارة اتسجلت — الحساب مسدد بخصم ' + moneyTxt(sv.discount) : 'الزيارة اتسجلت — الحساب مسدد'));
  },

  expenseCat: (form) => {
    const d = formData(form);
    const name = String(d.name || '').trim();
    if (!name) return toast('اكتب اسم النوع');
    if (expenseCats().some(function (c) { return c.trim() === name; })) { toast('النوع ده موجود بالفعل'); return; }
    patchClinic({ expenseCats: customExpenseCats().concat([name]) });
    if (state.expenseDraft) { state.expenseNewCat = name; expenseModal(state.expenseDraft.editId || ''); }
    else { closeModal(); render(); }
    toast('النوع اتضاف: ' + name);
  },

  expense: (form) => {
    const d = formData(form);
    const badExp = moneyProblem(d.amount, 'المصروف');
    if (badExp) return toast(badExp);
    const id = form.dataset.id;
    const rec = { date: d.date, category: d.category, amount: num(d.amount), note: d.note || '' };
    if (id) {
      patchRec('expenses', id, rec);
      closeModal(); render(); toast('المصروف اتعدّل');
      return;
    }
    addRec('expenses', Object.assign({ id: uid('exp'), createdAt: new Date().toISOString() }, rec));
    closeModal(); render(); toast('المصروف اتسجل');
  },

  followup: (form) => {
    const d = formData(form), pid = form.dataset.id;
    // التاريخ اللي مكتوب بإيد المستخدم هو المصدر: لو مظبوط نستخدمه، ولو مش مظبوط منحفظش
    const txt = form.querySelector('input[data-act=dateText]');
    const typed = txt ? parseDMY(txt.value) : null;
    if (txt && (txt.dataset.bad || !typed)) return toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026');
    if (!d.date && !typed) return toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026');
    const dateISO = typed || d.date;
    const note = d.note || '';
    if (form.dataset.mode === 'edit') {
      patchRec('followups', pid, { date: dateISO, note: note });
      closeModal(); render(); toast('الميعاد اتعدل — ' + dmy(dateISO));
      return;
    }
    addRec('followups', {
      id: uid('fu'), patientId: pid, date: dateISO, note: note,
      done: false, cancelled: false, setFrom: 'manual', createdAt: new Date().toISOString()
    });
    closeModal(); render(); toast('المتابعة اتسجلت — ' + dmy(dateISO));
  },

  rx: (form) => {
    const d = formData(form);
    if (!d.patientId) return toast('اختار المريض');
    const items = $$('#rxItems .rx-item').map(row => ({
      name: row.querySelector('[name=drug]').value.trim(),
      dose: row.querySelector('[name=dose]').value.trim()
    })).filter(i => i.name);
    if (!items.length) return toast('ضيف دواء واحد على الأقل');
    const p = patientById(d.patientId);
    const rec = { patientId: d.patientId, patientName: p ? p.name : '', date: d.date, items, notes: d.notes || '' };
    const id = form.dataset.id;
    if (id) { patchRec('prescriptions', id, rec); }
    else { addRec('prescriptions', Object.assign({ id: uid('rx'), createdAt: new Date().toISOString() }, rec)); }
    toast('الروشتة اتحفظت');
    nav('prescriptions');
  },

  user: async (form) => {
    const d = formData(form);
    const email = String(d.email || '').trim().toLowerCase();
    if (db.users.some(u => (u.email || '').toLowerCase() === email)) return toast('الإيميل ده موجود بالفعل');
    const perms = {};
    ALL_PERMS.forEach(p => perms[p.key] = !!d['perm_' + p.key]);
    if (!cloudEnabled()) return toast('إضافة المساعدين محتاجة نت');
    // **الحساب نفسه بيتعمل في Firebase** (المراجع ١/١ ٥:٢٧ ص): الفورم كان بياخد
    // «كلمة سر مبدئية» ويرميها، فالمساعد ماكانش ليه حساب أصلاً والدخول كان بيفشل من
    // غير رسالة. دلوقتي بنعمل الحساب بالإيميل والباسورد اللي الدكتور كتبهم، من غير ما
    // نغيّر جلسته (تطبيق Firebase تاني مؤقت).
    const pass = String(d.pass || '');
    if (pass.length < 6) return toast('كلمة السر 6 حروف على الأقل');
    let newUid = '';
    try { newUid = await createAssistantAccount(email, pass); }
    catch (e) { return toast(authErrorMsg(e)); }
    // **مستند المساعد مايتكتبش من هنا:** القواعد بتسمح لصاحب الحساب بس ينشئ مستنده.
    // أول دخول له بيعمل مستند «غير مفعّل» ويظهر في «طلبات الانضمام» عند الدكتور.
    db.users.push({ id: newUid, name: d.name, email: email, role: 'assistant', perms: perms, active: false, pending: true, createdAt: new Date().toISOString() });
    saveDB(); closeModal(); render();
    toast('الحساب اتعمل — يدخل بنفس الإيميل والباسورد، وأول دخول هيظهرلك في «طلبات الانضمام»');
  },

  perms: (form) => {
    const d = formData(form), u = db.users.find(x => x.id === form.dataset.id);
    if (!u) return;
    // بنبدأ من اللي في المستند ونحدّث عليه مفاتيح الشاشة بس.
    // الكتابة من الصفر كانت بتمسح أي مفتاح يعرفه التطبيق ومش في القايمة هنا
    // (زي qr وmoney_view) — الدكتور يحفظ صلاحية، والمفتاح يختفي من المستند.
    const perms = Object.assign({}, u.perms || {});
    ALL_PERMS.forEach(p => perms[p.key] = !!d['perm_' + p.key]);
    patchRec('users', u.id, { perms });
    closeModal(); render(); toast('الصلاحيات اتحفظت');
  },

  service: (form) => {
    const d = formData(form), id = form.dataset.id;
    if (id) patchRec('services', id, { name: d.name, price: num(d.price) });
    else addRec('services', { id: uid('svc'), name: d.name, price: num(d.price), active: true });
    closeModal(); render(); toast('الخدمة اتحفظت');
  },

  drug: (form) => {
    const d = formData(form);
    const id = form.dataset.id;
    const rec = { name: d.name, dose: d.dose || '', price: Math.round(num(d.price) * 100) / 100, active: !!d.active };
    if (id) {
      patchRec('drugs', id, rec);
      closeModal(); render(); toast('الدواء اتعدّل');
      return;
    }
    addRec('drugs', Object.assign({ id: uid('dr') }, rec));
    closeModal(); render(); toast('الدواء اتضاف');
  },

  clinic: (form) => {
    const d = formData(form);
    patchClinic({ name: d.name, phone: d.phone, address: d.address, hours: d.hours });
    render(); toast('بيانات العيادة اتحفظت');
  },

  pwdv2: async (form) => {
    const d = formData(form);
    const errEl = form.querySelector('.pwdv2-err');
    const fail = (msg) => { if (errEl) { errEl.textContent = msg; errEl.hidden = false; } };
    const bad = pwdProblem(d.old, d.new1, d.new2);
    if (bad) return fail(bad);
    try {
      const cu = Cloud.user;
      if (!cu) return fail('مش مسجل دخول على السحابة');
      const cred = firebase.auth.EmailAuthProvider.credential(cu.email, d.old);
      await cu.reauthenticateWithCredential(cred);
      await cu.updatePassword(d.new1);
      const u = currentUser();
      if (u) localStorage.setItem('pwdv2_' + u.id, '1');
      // **العلامة في السحابة كمان** عشان التطبيق مايطلبهاش تاني (`pwdv2`).
      if (u) {
        if (me && me.doc) me.doc.pwdv2 = true;
        if (window.Cloud && Cloud.markPwdChanged) Cloud.markPwdChanged(u.id).catch(function () {});
      }
      clearPwdPending();
      const box = $('#pwdv2');
      if (box) box.remove();
      toast('الباسورد اتغير');
    } catch (e) {
      fail(authErrorMsg(e));
    }
  },

  password: async (form) => {
    const d = formData(form), u = currentUser();
    const bad = pwdProblem(d.old, d.new1, d.new2);
    if (bad) return toast(bad);
    if (cloudEnabled() && window.Cloud) {
      try {
        const cu = Cloud.user;
        if (!cu) return toast('مش مسجل دخول على السحابة');
        const cred = firebase.auth.EmailAuthProvider.credential(u.email, d.old);
        await cu.reauthenticateWithCredential(cred);
        await cu.updatePassword(d.new1);
      } catch (e) { return toast(authErrorMsg(e)); }
    } else {
      const old = await hashPass(d.old, u.salt);
      if (old !== u.hash) return toast('كلمة السر الحالية غلط');
      u.salt = uid('s'); u.hash = await hashPass(d.new1, u.salt);
      saveDB(true);
    }
    form.reset(); toast('كلمة السر اتغيرت');
  },

  cloudReset: async (form) => {
    const d = formData(form);
    try { await Cloud.resetPassword(d.email); closeModal(); toast('لو الإيميل مسجل، اللينك هيوصلك على البريد'); }
    catch (e) { toast(authErrorMsg(e)); }
  },

  drive: (form) => {
    const d = formData(form);
    db.settings.driveClientId = d.clientId;
    saveDB(); render(); toast('اتحفظ');
  },
  backupScript: (form) => {
    const d = formData(form);
    db.settings.backupUrl = String(d.url || '').trim();
    db.settings.backupSecret = String(d.secret || '').trim();
    saveDB(); render(); toast('اتحفظ — جرّب «نسخة دلوقتي»');
  }
};

/* ---------------------------- الإشعارات ---------------------------- */
// دوسة واحدة بس: إذن الإشعارات. بعدها كل حاجة (المستلزمات، الديون، فشل النسخ) بتيجي لوحدها.
// سكربت الدكتور (Apps Script) — النسخ بدون ربط ومزامنة الملخص. الرابط والسر جوّه التطبيق
// عشان هو ما يعملش أي إعداد. السر ده لازم يتحط في السكربت بـ setSecret.
// السكربت بتاع الدكتور بيتكلم بس من الموقع الحقيقي. أي بيئة تانية (لوكال، ملف، أوريجن غريب)
// مايحاولش يبعت خالص — عشان مفيش تست يقدر يكتب نسخة في درايفه.
const SCRIPT_ORIGIN = 'https://3slambadr-svg.github.io';
function scriptAllowed() {
  try { return location.origin === SCRIPT_ORIGIN; } catch (e) { return false; }
}
const SCRIPT_URL = 'https://script.google.com/macros/s/AKfycbwfIV09q1dJBERdfQtJbIbPiiqtqVY5Ji8UTLfZsFqDVPaVwMlQHVFgEx5QMn-VJ0ZMfQ/exec';
// السر مابقاش في الكود: بيتقرا من مستند العيادة في السحابة (clinics/main2/backups/_script)،
// والمستند ده المدير بس يقدر يقراه. لو القراءة فشلت بنقول بصوت عالي بدل ما النسخ يسكت.
let SCRIPT_SECRET = '';
let scriptSecretState = 'idle';
async function loadScriptSecret() {
  if (scriptSecretState === 'ok') return SCRIPT_SECRET;
  if (!window.Cloud || !Cloud.enabled || !Cloud.user) { scriptSecretState = 'failed'; return ''; }
  const r = await Cloud.readDoc('backups', '_script');
  if (r && r.ok && r.doc && String(r.doc.secret || '').trim()) {
    SCRIPT_SECRET = String(r.doc.secret).trim();
    scriptSecretState = 'ok';
    return SCRIPT_SECRET;
  }
  if (scriptSecretState !== 'failed') {
    scriptSecretState = 'failed';
    const why = (r && r.error) || 'مفيش سر في مستند السحابة';
    logErr('نسخة درايف', 'سر النسخ مش مقروء من السحابة: ' + why);
    driveWarnOnce('سر النسخ مش مقروء من السحابة — النسخ التلقائي مش هيشتغل');
  }
  return '';
}
const PUSH_PUBLIC_KEY = 'BEXMSArn82oKd3gzyipqhxFlhNmALsv4FUtXKC8sOanoGeWClAzsJdsOeEcJaqXGthmCzud41r8nERWUgq14cqQ'; // مفتاح VAPID العام (الخاص مش هنا خالص)

function notifSupported() { return typeof Notification !== 'undefined' && 'serviceWorker' in navigator; }
function notifOn() { try { return !!db.settings.notifOn && Notification.permission === 'granted'; } catch (e) { return false; } }

// علامات التنبيه للديون: 7 ثم 15 ثم 30 وبعد كده كل 15 يوم
function debtMark(days) {
  const d = Number(days) || 0;
  if (d < 7) return 0;
  if (d < 15) return 7;
  if (d < 30) return 15;
  return 30 + 15 * Math.floor((d - 30) / 15);
}

// كل الإشعارات اللي وقتها جه من غير ما تتكرر
function notifItems() {
  const out = [];
  const now = new Date();
  const dow = now.getDay(); // 3 = الأربع، 6 = السبت
  if (dow === 3 || dow === 6) {
    const nine = new Date(now.getFullYear(), now.getMonth(), now.getDate(), 21, 0, 0);
    if (now.getTime() >= nine.getTime()) {
      const need = (db.supplies || []).filter(s => s.status === 'need');
      const names = need.slice(0, 4).map(s => s.name).join('، ');
      out.push({
        key: 'sup-' + todayISO(),
        title: 'النهاردة يوم المستلزمات',
        body: need.length
          ? (need.length + ' صنف ناقص: ' + names + (need.length > 4 ? ' وكمان ' + (need.length - 4) + ' تاني' : ''))
          : 'افتح المستلزمات وحدد الناقص عشان يتبعت للاستور',
        route: 'supplies'
      });
    }
  }
  overdueList().forEach(o => {
    const mark = debtMark(o.days);
    if (!mark) return;
    out.push({
      key: 'debt-' + o.patient.id + '-' + mark + '-' + (o.last || ''),
      title: 'تذكير مديونية · ' + o.patient.name,
      // المبلغ من حق «الحسابات» بس: التنبيه بيوصل للمساعد، والمبلغ مايتبنيش أصلاً في النص
      body: can('accounts')
        ? 'عليه ' + plainMoney(o.balance) + ' ج.م · متأخر ' + o.days + ' يوم'
        : 'متأخر ' + o.days + ' يوم — محتاج متابعة حسابات',
      route: 'patient',
      id: o.patient.id
    });
  });
  return out;
}

async function showLocalNotif(it) {
  try { notifLogAdd(it); } catch (e) {}
  try {
    const reg = await swReady(3000);
    if (!reg) {
      // مفيش service worker جاهز: إشعار مباشر بدل ما نفضل مستنيين للأبد
      try { new Notification(it.title, { body: it.body || '', tag: it.key || 'clinic', dir: 'rtl', lang: 'ar' }); return true; } catch (e) { return false; }
    }
    await reg.showNotification(it.title, {
      body: it.body || '',
      tag: it.key || 'clinic',
      renotify: false,
      dir: 'rtl',
      lang: 'ar',
      icon: new URL('./notif-icon-192.png', self.registration ? self.registration.scope : location.href).href,
      badge: new URL('./badge-96.png', location.href).href,
      vibrate: [80, 40, 80],
      data: { route: it.route || 'dashboard', id: it.id || '' }
    });
    return true;
  } catch (e) { logErr('إشعارات', 'عرض: ' + ((e && e.message) || e)); return false; }
}

// اللي وقته فات وهو التطبيق مقفول بيطلع أول ما يتفتح — مفيش حاجة بتضيع
// بنستنى الـ service worker بس مش للأبد
function swReady(ms) {
  return new Promise(function (res) {
    let done = false;
    const t = setTimeout(function () { if (!done) { done = true; res(null); } }, ms || 3000);
    try {
      navigator.serviceWorker.ready.then(function (r) { if (!done) { done = true; clearTimeout(t); res(r); } })
        .catch(function () { if (!done) { done = true; clearTimeout(t); res(null); } });
    } catch (e) { if (!done) { done = true; clearTimeout(t); res(null); } }
  });
}

async function notifCatchUp() {
  if (!notifOn()) return 0;
  let n = 0;
  if (!db.settings.notifSent) db.settings.notifSent = {};
  const sent = db.settings.notifSent;
  for (const it of notifItems()) {
    if (sent[it.key]) continue;
    if (await showLocalNotif(it)) { sent[it.key] = new Date().toISOString(); n++; }
  }
  const keys = Object.keys(sent);
  if (keys.length > 200) {
    keys.sort((a, b) => String(sent[a]).localeCompare(String(sent[b]))).slice(0, keys.length - 200).forEach(k => delete sent[k]);
  }
  if (n) saveDB(true);
  return n;
}

/**
 * إشعار لحظي بعد ما الكتابة توصل السحابة.
 *
 * **GET على نفس السكريبت بالبارامترات، مش POST بجسم.** المسار اللي بيشغّل الإرسال
 * فعلاً هو اللي التطبيق بيستخدمه:
 *   ?k=<السر>&ev=booking&id=…&at=…&by=…&patient=…&service=…&amount=…&time=…
 *   ?k=<السر>&ev=payment&id=…&at=…&by=…&patient=…&amount=…&method=…
 * الـPOST اللي كان هنا (`notifPost` بجسم فيه `action:'ping'`) كان بيوصل للسكريبت
 * ومابيشغّلش الإرسال: قيس على الصفحة الحيّة — حجز 21:35:37 والإشعار خرج 21:36:48 من
 * تشغيل المؤقت، يعني الصفحة نفسها مابعتتش ping خالص.
 *
 * `at` = `createdAt` بتاع المستند بالحرف (ISO). أي بارامتر مش موجود بيتبعت فاضي —
 * مفيش قيمة بتتخترع. بيتنادى بعد نجاح الكتابة بس، ومابيعطّلش الحفظ: أي فشل بيتاكل.
 */
function instantPing(coll, id) {
  if (coll !== 'bookings' && coll !== 'payments') return;
  try {
    Promise.resolve(sendHookPing(coll, id)).catch(function () {});
  } catch (e) { /* الإشعار اللحظي مش جزء من الحفظ */ }
}

// الرابط بالبارامترات — دالة لوحدها عشان الاختبار يشوف الـURL اللي بيتكوّن بالحرف.
function hookPingUrl(coll, id, secret) {
  const rec = ((db[coll] || []).find(function (x) { return x.id === id; })) || {};
  const p = new URLSearchParams();
  p.set('k', String(secret || ''));
  p.set('ev', coll === 'bookings' ? 'booking' : 'payment');
  p.set('id', String(id || ''));
  p.set('at', String(rec.createdAt || ''));
  p.set('by', String(rec.by || ''));
  p.set('patient', String(rec.patientName || (rec.patientId ? patientName(rec.patientId) : '') || ''));
  if (coll === 'bookings') {
    p.set('service', String(rec.serviceName || ''));
    p.set('amount', rec.price === undefined || rec.price === null ? '' : String(rec.price));
    p.set('time', String(rec.time || ''));
  } else {
    p.set('amount', rec.amount === undefined || rec.amount === null ? '' : String(rec.amount));
    p.set('method', String(rec.method || ''));
    // **حالة الدفعة للـworker** (قرار الدكتور ٢/١): الإشعار لازم يقول «دفعة بانتظار تأكيدك»
    // للمستنية، مش «دفعة» بمبلغ من غير توضيح. نفس الحقل اللي في المستند بالحرف.
    p.set('st', payStatus(rec));
  }
  const base = String(db.settings.backupUrl || SCRIPT_URL || '').trim();
  return base + (base.indexOf('?') >= 0 ? '&' : '?') + p.toString();
}

async function sendHookPing(coll, id) {
  if (!scriptAllowed()) return null;
  const secret = String(db.settings.backupSecret || await loadScriptSecret() || '').trim();
  if (!secret) return null;
  const url = hookPingUrl(coll, id, secret);
  try {
    // `no-cors`: السكريبت مابيرجّعش هيدر CORS للقراءة، والطلب نفسه بيوصل.
    // `keepalive`: لو الصفحة اتقفلت بعد الحفظ الطلب يكمّل.
    await fetch(url, { method: 'GET', mode: 'no-cors', keepalive: true, cache: 'no-store' });
    return true;
  } catch (e) { return null; }
}

async function notifPost(payload) {
  if (!scriptAllowed()) return null;
  const url = String(db.settings.backupUrl || SCRIPT_URL || '').trim();
  const secret = String(db.settings.backupSecret || await loadScriptSecret() || '').trim();
  if (!url || !secret) return null;
  const body = JSON.stringify(Object.assign({ secret: secret }, payload));
  try {
    const r = await fetch(url, { method: 'POST', headers: { 'Content-Type': 'text/plain;charset=utf-8' }, body: body, redirect: 'follow' });
    return await r.json();
  } catch (e) {
    try { if (navigator.sendBeacon) navigator.sendBeacon(url, new Blob([body], { type: 'text/plain;charset=utf-8' })); } catch (err) {}
    return null;
  }
}


// تشفير الملخص: AES-256-GCM والمفتاح ملفوف بـ RSA-OAEP — اللي يقرا المستند ميشوفش غير شيفرة

// نشر الملخص المشفّر + الاشتراك في مستند واحد مقروء للعالم
// كل دفعة بتطلع للسحابة على طول عشان إشعار «دفعة جديدة» يوصل في نفس الدقيقة


// اشتراك الدفع (لما مفتاح فايربيز يبقى موجود) — من غير أي شاشة جوجل
async function notifSubscribe() {
  try {
    if (!PUSH_PUBLIC_KEY || !('PushManager' in window)) return null;
    const reg = await navigator.serviceWorker.ready;
    const pad = s => s + '='.repeat((4 - s.length % 4) % 4);
    const raw = atob(pad(PUSH_PUBLIC_KEY).replace(/-/g, '+').replace(/_/g, '/'));
    const appKey = Uint8Array.from(raw, c => c.charCodeAt(0));
    let sub = await reg.pushManager.getSubscription();
    // الاشتراك الموجود بنسيبه زي ما هو. قبل كده كنا بنلغيه ونعمل واحد جديد في كل مزامنة،
    // وده كان بيبدّل الرابط اللي السيرفر بيبعت عليه كل شوية — فالإشعارات تتبعت لرابط ميت ومتوصلش.
    // بنجدده بس لو مفيش اشتراك، أو لو المفتاح اللي اتسجل بيه اتغيّر.
    if (sub) {
      let same = true;
      try {
        const cur = sub.options && sub.options.applicationServerKey;
        if (cur) {
          const c = new Uint8Array(cur);
          same = c.length === appKey.length && c.every((b, i) => b === appKey[i]);
        }
      } catch (e) { same = true; }
      if (!same && db.settings.notifRenewAt !== 'skip') {
        try { await sub.unsubscribe(); } catch (e) {}
        sub = null;
      }
    }
    if (!sub) sub = await reg.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: appKey });
    await notifPost({ action: 'subscribe', sub: sub.toJSON() });
    db.settings.notifSubAt = new Date().toISOString();
    saveDB(true);
    return sub;
  } catch (e) {
    logErr('إشعارات', 'الاشتراك: ' + ((e && e.message) || e));
    return null;
  }
}

// ملخص بيروح للسكربت عشان يبعت في الميعاد بالظبط وكمان تلجرام
async function notifSyncDigest() {
  if (!db.settings.notifOn) return null;
  const supplies = (db.supplies || []).filter(s => s.status === 'need').map(s => ({ name: s.name, qty: Number(s.qty) || 0 }));
  const debts = overdueList().map(o => ({
    id: o.patient.id, name: o.patient.name, amount: o.balance,
    last: o.last || '', days: o.days, mark: debtMark(o.days)
  })).filter(d => d.mark > 0);
  const r = await notifPost({ action: 'digest', supplies: supplies, debts: debts, at: new Date().toISOString(), clinic: db.clinic.name });
  if (r && r.ok) { db.settings.notifDigestAt = new Date().toISOString(); saveDB(true); }
  return r;
}

async function notifEnable() {
  if (!notifSupported()) { toast('الموبايل ده مش بيدعم الإشعارات'); return false; }
  let perm = 'default';
  try { perm = Notification.permission === 'default' ? await Notification.requestPermission() : Notification.permission; } catch (e) { perm = 'denied'; }
  if (perm !== 'granted') { toast('من غير موافقتك على الإشعارات مش هقدر أبعتلك'); return false; }
  db.settings.notifOn = true;
  saveDB(true);
  await notifSubscribe();
  await notifSyncDigest();
  const n = await notifCatchUp();
  render();
  toast('تم — الإشعارات شغالة' + (n ? ' (' + n + ' جاهز)' : ''));
  return true;
}

function notifNow(title, body, route) {
  if (!notifOn()) return;
  showLocalNotif({ key: 'alert-' + Date.now(), title: title, body: body, route: route || 'settings' });
}

// حالة النسخ الاحتياطي: الفشل لازم يبان، والنجاح بس هو اللي بيشيله
function backupFail(msg) {
  db.settings.backupFailAt = new Date().toISOString();
  db.settings.backupFailMsg = String(msg || '').slice(0, 200);
  saveDB(true);
  notifNow('النسخ على درايف مش شغال', db.settings.backupFailMsg + ' — النسخ مش بيتحفظ دلوقتي');
  if (state.route === 'settings') render();
}
function backupFine() {
  if (!db.settings.backupFailAt && !db.settings.backupFailMsg) return;
  db.settings.backupFailAt = '';
  db.settings.backupFailMsg = '';
  saveDB(true);
}

// لو الإشعار فتح التطبيق: نروح على الشاشة الصح
function notifRouteFromUrl() {
  try {
    const q = new URLSearchParams(location.search);
    const go = q.get('go');
    if (!go) return;
    const id = q.get('id') || '';
    if (go === 'supplies') nav('supplies');
    else if (go === 'debts') nav('accounts');
    else if (go === 'settings') nav('settings');
    else if (go === 'patient' && id) {
      if (typeof openPatient === 'function') openPatient(id);
      else if (typeof openPatientFile === 'function') openPatientFile(id);
      else nav('accounts');
    }
    try { history.replaceState(null, '', location.pathname + location.hash); } catch (e) {}
  } catch (e) {}
}

function notifBoot() {
  notifRouteFromUrl();
  if (!notifOn()) return;
  setTimeout(function () { notifCatchUp(); }, 2500);
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible') { notifCatchUp(); notifSyncDigest(); }
  });
  setInterval(function () { if (document.visibilityState === 'visible') notifCatchUp(); }, 5 * 60 * 1000);
}

/* ---------------------------- EVENTS ---------------------------- */
function bindEvents() {
  document.addEventListener('click', (e) => {
    const el = e.target.closest('[data-act]');
    if (!el) return;
    const act = el.dataset.act;
    if (!ACTIONS[act]) return;
    if (el.tagName === 'INPUT' || el.tagName === 'SELECT' || el.tagName === 'TEXTAREA') return;
    if (el.tagName === 'A') return;
    e.preventDefault();
    ACTIONS[act](el, e);
  });

  document.addEventListener('submit', async (e) => {
    const form = e.target.closest('form[data-form]');
    if (!form) return;
    e.preventDefault();
    const fn = FORMS[form.dataset.form];
    if (!fn) return;
    // قفل الدوسة المكررة: الفلوس ما تتسجلش مرتين لو الزرار اتضغط مرتين ورا بعض
    if (form.dataset.busy) return;
    form.dataset.busy = '1';
    const btn = form.querySelector('button[type=submit]');
    if (btn) btn.disabled = true;
    try { await fn(form); } catch (err) { console.error(err); toast('حصل خطأ: ' + err.message); }
    finally { delete form.dataset.busy; if (btn) btn.disabled = false; }
  });

  document.addEventListener('change', async (e) => {
    const el = e.target.closest('[data-act]');
    if (!el) return;
    const act = el.dataset.act;
    if (act === 'bookDate') {
      const iso = parseDMY(el.value);
      if (!iso) { toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026'); el.value = dmy(state.bookingDate); return; }
      state.bookingDate = iso; render();
    }
    if (act === 'dateText') {
      const iso = parseDMY(el.value);
      const hid = el.parentElement.querySelector('input[type=hidden]');
      const fuForm = el.closest('form[data-form=followup]');
      if (!iso) {
        toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026');
        // في نافذة المتابعة بنسيب اللي كتبه زي ما هو عشان يصلحه، ومنحفظش غير لما يبقى مظبوط
        if (fuForm) el.dataset.bad = '1';
        else if (hid) el.value = dmy(hid.value);
        return;
      }
      delete el.dataset.bad;
      if (hid) hid.value = iso;
      el.value = dmy(iso);
      if (fuForm) updateFuHint(fuForm);
    }
    if (act === 'expenseMonth') {
      const iso = parseMY(el.value);
      if (!iso) { toast('الشهر بالشكل ده: شهر/سنة مثال 12/2026'); el.value = myOf(state.expenseMonth); return; }
      state.expenseMonth = iso; render();
    }
    if (act === 'reportFrom') { state.reportFrom = el.value; render(); }
    if (act === 'reportTo') { state.reportTo = el.value; render(); }
    if (act === 'reportFromTxt') {
      const iso = parseDMY(el.value);
      if (!iso) { toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026'); el.value = dmy(state.reportFrom); return; }
      state.reportFrom = iso;
      if (state.reportTo < iso) state.reportTo = iso;
      render();
    }
    if (act === 'reportToTxt') {
      const iso = parseDMY(el.value);
      if (!iso) { toast('التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026'); el.value = dmy(state.reportTo); return; }
      state.reportTo = iso;
      if (iso < state.reportFrom) state.reportFrom = iso;
      render();
    }
    if (act === 'importFile') {
      const file = el.files && el.files[0];
      if (!file) return;
      const text = await file.text();
      try {
        const incoming = JSON.parse(text);
        if (!incoming || !Array.isArray(incoming.patients)) throw new Error('الملف مش نسخة صحيحة');
        if (!confirm('استيراد النسخة دي؟ هتستبدل البيانات الحالية على الجهاز.')) return;
        await applyIncoming(incoming);
      } catch (err) { toast('الملف مش مقروء: ' + err.message); }
    }
  });

  document.addEventListener('change', (e) => {
    if (e.target.closest && e.target.closest('form[data-form=money]')) { moneyPreview(e.target.closest('form[data-form=money]')); return; }
    if (e.target.matches('#reportMonthSel')) {
      state.reportMonthEnd = e.target.value;
      render();
      return;
    }
    if (e.target.matches('[data-act="svcAdd"]')) {
      const sel = e.target;
      const box = sel.closest('[data-svc-editor]');
      const opt = sel.selectedOptions[0];
      if (!box || !opt) return;
      if (opt.value === '__custom') svcAddLine(box, { name: '', price: '' });
      else if (opt.value) svcAddLine(box, { serviceId: opt.value, name: opt.dataset.name || '', price: Number(opt.dataset.price) || 0 });
      sel.value = '';
      svcTouch(box);
      return;
    }
    if (e.target.matches('[data-act="svcPick"]')) {
      const opt = e.target.selectedOptions[0];
      const form = e.target.closest('form');
      const priceInput = form && form.querySelector('[name=price]');
      if (opt && priceInput && opt.dataset.price) priceInput.value = opt.dataset.price;
      if (form && form.dataset.form === 'checkout') refreshCheckoutSum(form);
    }
  });

  document.addEventListener('input', (e) => {
    // التاريخ في نافذة المتابعة: السطر التوضيحي يتحدث أول بأول وهو بيكتب
    const fuDate = e.target.closest && e.target.closest('form[data-form=followup] input[data-act=dateText]');
    if (fuDate) {
      const iso = parseDMY(fuDate.value);
      const hid = fuDate.parentElement.querySelector('input[type=hidden]');
      if (iso) { delete fuDate.dataset.bad; if (hid) hid.value = iso; }
      updateFuHint(fuDate.closest('form'));
      return;
    }
    const moneyForm = e.target.closest && e.target.closest('form[data-form=money]');
    if (moneyForm) { moneyPreview(moneyForm); return; }
    const svcBox = e.target.closest && e.target.closest('[data-svc-editor]');
    if (svcBox) { svcTouch(svcBox); return; }
    if (e.target.id === 'ckFuText') {
      const form = e.target.closest('form');
      const hid = form && form.querySelector('input[name=fuDate]');
      const iso = parseDMY(e.target.value);
      if (hid) hid.value = iso || '';
      if (iso) delete e.target.dataset.bad;
      if (form) form.dataset.fuCancel = '';
      updateCkFuHint(form);
    }
    if (e.target.closest && e.target.closest('form[data-form=checkout]')) {
      refreshCheckoutSum(e.target.closest('form[data-form=checkout]'));
      return;
    }
    if (e.target.matches && e.target.matches('[data-act=patPickSearch]')) {
      const wrap = e.target.closest('[data-pat-pick]');
      if (!wrap) return;
      const hid = wrap.querySelector('input[name=patientId]');
      const clear = wrap.querySelector('.pat-pick-clear');
      if (hid) hid.value = '';
      if (clear) clear.hidden = !String(e.target.value || '').trim();
      patPickRender(wrap, e.target.value);
      return;
    }
    if (e.target.classList && e.target.classList.contains('drug-input')) {
      const wrap = e.target.closest('.drug-combo');
      if (!wrap) return;
      const box = wrap.querySelector('.combo-list');
      const raw = String(e.target.value || '').trim();
      const q = raw.toLowerCase();
      const all = db.drugs || [];
      const hits = (q ? all.filter(d => String(d.name || '').toLowerCase().includes(q)) : all).slice(0, 8);
      let html = hits.map(d =>
        `<button type="button" class="combo-item drug-hit" data-act="rxPickDrug" data-name="${esc(d.name)}" data-dose="${esc(d.dose || '')}">
          <b>${esc(d.name)}</b>${d.dose ? `<small>${esc(d.dose)}</small>` : `<small class="muted">من غير جرعة محفوظة</small>`}${d.active === false ? '<small class="muted">متوقف</small>' : ''}
        </button>`).join('');
      if (raw && !all.some(d => String(d.name || '').trim().toLowerCase() === q)) {
        html += `<button type="button" class="combo-item add" data-act="rxAddDrug" data-name="${esc(raw)}"><b>+ إضافة «${esc(raw)}» لقائمة الأدوية</b><small>هتلاقيه بعد كده في الاقتراحات</small></button>`;
      }
      if (!html) { box.hidden = true; box.innerHTML = ''; return; }
      box.hidden = false; box.innerHTML = html;
      return;
    }
    if (e.target.id === 'bookSearch') {
      state.bookingQuery = e.target.value;
      render();
      const el = $('#bookSearch');
      if (el) { el.focus(); const v = el.value; el.value = ''; el.value = v; }
      return;
    }
    if (e.target.id === 'patientSearch') {
      state.patientQuery = e.target.value;
      render();
      const el = $('#patientSearch');
      if (el) { el.focus(); const v = el.value; el.value = ''; el.value = v; }
    }
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') { closeModal(); closeDrawer(); const b = $('#searchResults'); if (b) b.hidden = true; }
  });
}

/* ---------------------------- INIT ---------------------------- */
// نسخة السيرفر الحقيقية: لو الجهاز قاعد على نسخة قديمة (تحديث الـServiceWorker فشل مثلًا)
// بنقوله بشريط «فيه تحديث جديد» بدل ما يفضل ساكت على نسخة قديمة وهو مش حاسس.
function checkFreshVersion() {
  try {
    fetch('version.json?ts=' + Date.now(), { cache: 'no-store' }).then(function (r) {
      return r.ok ? r.json() : null;
    }).then(function (j) {
      if (!j || !j.v) return;
      if (String(APP_VERSION).indexOf(String(j.v)) !== -1) { clearUpdateBar(); return; } // مطابق — مفيش حاجة
      // السيرفر بيقدّم نسخة غير اللي شغالة: بناخدها بنفسنا مرة واحدة من غير ما نسأله.
      var KEY = 'clinic_auto_update_to', tried = '';
      try { tried = sessionStorage.getItem(KEY) || ''; } catch (e) {}
      if (tried === String(j.v)) {
        // جرّبنا التحديث التلقائي في الجلسة دي وفضلنا على القديمة → الشريط بس هنا
        try { window.showUpdateBar(j.v); } catch (e) {}
        return;
      }
      try { sessionStorage.setItem(KEY, String(j.v)); } catch (e) {}
      autoUpdateNow();
    }).catch(function () {});
  } catch (e) {}
}

/** يمسح الكاش وتسجيل الخلفية ويعيد التحميل مرة واحدة — عشان النسخة الجديدة تمسك لوحدها. */
function autoUpdateNow() {
  var done = function () { setTimeout(function () { try { location.reload(); } catch (e) {} }, 250); };
  try {
    var jobs = [];
    if ('serviceWorker' in navigator && navigator.serviceWorker.getRegistrations) {
      jobs.push(navigator.serviceWorker.getRegistrations().then(function (regs) {
        return Promise.all(regs.map(function (r) { return r.unregister(); }));
      }));
    }
    if (window.caches && caches.keys) {
      jobs.push(caches.keys().then(function (ks) {
        return Promise.all(ks.map(function (k) { return caches.delete(k); }));
      }));
    }
    Promise.all(jobs).then(done, done);
  } catch (e) { done(); }
}

function clearUpdateBar() {
  var b = document.getElementById('updateBar');
  if (b && b.parentNode) b.parentNode.removeChild(b);
}

// شكل الحركة: أ / ب / ج — بيتغير من الإعدادات أو من ?m=
function applyMotion() {
  try {
    let m = String(db.settings.motion || 'c');
    const q = new URLSearchParams(location.search).get('m');
    if (q && 'abc'.indexOf(q) >= 0) m = q;
    if ('abc'.indexOf(m) < 0) m = 'c';
    document.documentElement.setAttribute('data-motion', m);
    return m;
  } catch (e) { return 'c'; }
}

async function init() {
  // **قاعدة العيادة بقت مشفّرة**: لازم تتفك الأول قبل أي قراءة، وإلا كنا هنكتب فوقها بقاعدة فاضية
  try { await secReadyPromise; } catch (e) {}
  db = loadDB();
  if (!db) { db = defaultDB(); saveDB(true); }
  try { resealErrLog(); } catch (e) {}
  applyTheme();
  try { applyMotion(); } catch (e) {}
  me = sessionGet();
  bindEvents();
  bindSearch();
  if (cloudEnabled()) {
    cloudBoot();
  } else if (me && currentUser()) startApp(); else showLock();
  // منع الزوم بالغلط (بينش بالإصبعين أو دبل تاتش) — الصفحة تفضل على مقاس الشاشة
  ['gesturestart', 'gesturechange', 'gestureend'].forEach(function (ev) {
    document.addEventListener(ev, function (e) { e.preventDefault(); }, { passive: false });
  });
  document.addEventListener('dblclick', function (e) { e.preventDefault(); }, { passive: false });

  // ردّ الأيقونة بعد الدوسة: الأيقونة بترجع بطلعة فوق 1 وبعدين تستقر.
  // الحركة بتبدأ بعد ما الإصبع يتشال، فمفيش أي حاجة بتأخر الدوسة نفسها.
  (function () {
    let bounceTimer = null;
    document.addEventListener('pointerup', function (e) {
      try {
        if (window.matchMedia && window.matchMedia('(prefers-reduced-motion: reduce)').matches) return;
        const host = e.target && e.target.closest ? e.target.closest('button') : null;
        if (!host || host.disabled) return;
        const g = host.querySelector('svg');
        if (!g) return;
        g.classList.remove('glyph-bounce');
        void g.offsetWidth;
        g.classList.add('glyph-bounce');
        clearTimeout(bounceTimer);
        bounceTimer = setTimeout(function () { try { g.classList.remove('glyph-bounce'); } catch (err) {} }, 270);
      } catch (err) {}
    }, { passive: true });
  })();

  // منع سحب المتصفح للتحديث: التطبيق مش صفحة ويب. لو إحنا في أول الصفحة والسحب لتحت، بنمسك الحركة.
  // مش بنلمس السحب العادي ولا شيتات ولا القائمة الجانبية.
  (function () {
    let startY = 0, armed = false;
    const inOverlay = function () {
      const m = document.querySelector('#modal');
      const sb = document.querySelector('#sidebar');
      return (m && !m.hidden) || (sb && sb.classList.contains('open'));
    };
    document.addEventListener('touchstart', function (e) {
      if (!e.touches || e.touches.length !== 1) { armed = false; return; }
      armed = (window.scrollY <= 0) && !inOverlay();
      startY = e.touches[0].clientY;
    }, { passive: true });
    document.addEventListener('touchmove', function (e) {
      if (!armed || !e.touches || e.touches.length !== 1) return;
      if (inOverlay()) { armed = false; return; }
      const dy = e.touches[0].clientY - startY;
      if (dy > 0 && window.scrollY <= 0) e.preventDefault();
    }, { passive: false });
    document.addEventListener('touchend', function () { armed = false; }, { passive: true });
  })();

  window.ClinicApp = {
    getDB: () => db,
    save: () => saveDB(true),
    render: () => render(),
    replaceDB: (incoming) => {
      const base = defaultDB();
      db = Object.assign(base, incoming, {
        clinic: Object.assign(base.clinic, incoming.clinic || {}),
        settings: Object.assign(base.settings, incoming.settings || {})
      });
      saveDB(true); applyTheme(); render();
      if (window.toast) toast('اتحدثت من Drive');
    }
  };
  // الإشعارات: مسار الفتح + التعويض عن اللي فات
  try { setTimeout(notifBoot, 0); } catch (e) {}
  // شريط تحديث ظاهر: لو نسخة جديدة نزلت على الجهاز، بنقوله بدل ما يفضل على نسخة قديمة وهو مش حاسس
  window.clearUpdateBar = clearUpdateBar;
  window.showUpdateBar = function (served) {
    clearUpdateBar();
    const bar = document.createElement('div');
    bar.id = 'updateBar';
    bar.innerHTML = '<span>فيه تحديث جديد للتطبيق' + (served ? ' (' + esc(served) + ')' : '') + '</span><button type="button" id="updateNowBtn">حدّث دلوقتي</button>';
    document.body.appendChild(bar);
    const btn = document.getElementById('updateNowBtn');
    if (btn) btn.onclick = function () { try { autoUpdateNow(); } catch (e) { try { location.reload(); } catch (e2) {} } };
  };
  // التنبيه اللي بيتفتح والتطبيق شغال: الـservice worker بيبعت «clinic-go» — بنسمعه ونفتح المريض
  if ('serviceWorker' in navigator) {
    navigator.serviceWorker.addEventListener('message', function (ev) {
      const d = ev && ev.data ? ev.data : null;
      if (!d) return;
      if (d.type === 'clinic-go') {
        try {
          closeModal();
          if (d.route && d.route !== 'patient') nav(String(d.route));
          else if (d.id) nav('patient', String(d.id));
        } catch (e) {}
      }
    });
  }
  if ('serviceWorker' in navigator && location.protocol.indexOf('http') === 0) {
    // التحديث لازم يوصل: نسأل السيرفر عن نسخة جديدة كل ما التطبيق يتفتح، ونعيد التحميل مرة واحدة
    // لما النسخة الجديدة تمسك السيطرة — عشان ميبقاش قاعد على نسخة قديمة ويبلّغ عن حاجات متصلحة.
    const hadController = !!navigator.serviceWorker.controller;
    let reloaded = false;
    navigator.serviceWorker.addEventListener('controllerchange', () => {
      if (!hadController || reloaded) return;
      reloaded = true;
      toast('التطبيق اتحدّث — بيعيد التحميل');
      setTimeout(() => { try { location.reload(); } catch (e) {} }, 800);
    });
    navigator.serviceWorker.register('sw.js', { updateViaCache: 'none' }).then(reg => {
      // reg.update() بترجع Promise، والـtry/catch مش بيمسك فشلها. لو السحب فشل (النت قطع)
      // بنعيد المحاولة بنفسنا بدل ما نسيب الجهاز على نسخة قديمة.
      let swTries = 0, recovering = false;
      // لو النسخة الجديدة فضلت تفشل في التحميل (السيرفر كان بيحدّث الملفات وقت ما الجهاز بيحمّل،
      // أو ملف الخلفية نفسه باظ)، بنشيل التسجيل ونرجّعه من الأول. من غير كده التطبيق كان بيفضل
      // على نسخة قديمة لحد ما حد يمسح التطبيق وينزّله تاني.
      const recoverWorker = function (err) {
        if (recovering || reg.installing || reg.waiting) return;
        recovering = true;
        fetch('sw.js?cb=' + Date.now(), { cache: 'no-store' }).then(function (r) {
          if (!r || !r.ok) throw new Error('السيرفر مش بيرد');
          return r.text();
        }).then(function (txt) {
          if (!txt || txt.indexOf('CACHE') < 0) throw new Error('ملف الخلفية مش سليم');
          return reg.unregister();
        }).then(function () {
          return navigator.serviceWorker.register('sw.js', { updateViaCache: 'none' });
        }).then(function () {
          swTries = 0; recovering = false; // رجع تمام — مفيش حاجة تتسجل
        }).catch(function () {
          recovering = false;
          logSwUpdate((err && err.message) || 'فشل تحديث الخلفية');
        });
      };
      const check = function () {
        let pr = null;
        try { pr = reg.update(); } catch (e) { pr = null; }
        if (pr && pr.catch) pr.catch(function (err) {
          swTries++;
          if (swTries <= 3) { setTimeout(check, 15000 * swTries); return; }
          recoverWorker(err);
        });
      };
      reg.addEventListener('updatefound', function () {
        const nw = reg.installing;
        if (!nw) return;
        nw.addEventListener('statechange', function () {
          if (nw.state === 'installed' && navigator.serviceWorker.controller) {
            // بنخلّيها تاخد السيطرة على طول — الـcontrollerchange تحت بيعيد التحميل مرة واحدة
            try { nw.postMessage({ type: 'SKIP_WAITING' }); } catch (e) {}
          }
          // نسخة جديدة باظت وهي بتتحمل: بنحاول تاني بعد شوية بدل ما نستنى الفتحة الجاية
          if (nw.state === 'redundant') { swTries++; setTimeout(check, 20000); }
        });
      });
      check();
      setTimeout(check, 4000);
      setInterval(check, 30 * 60 * 1000);
      // التطبيق ممكن يفضل مفتوح في الخلفية ساعات، فبنسأل تاني كل ما يرجع للمقدمة
      document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible') check(); });
      window.addEventListener('focus', check);
      window.addEventListener('online', check);
    }).catch(() => {});
  }
  // فحص نسخة السيرفر مستقل عن الـServiceWorker: لو تسجيله فشل أو اتقفل، لسه بنعرف إن فيه تحديث
  setTimeout(checkFreshVersion, 2000);
  document.addEventListener('visibilitychange', function () { if (document.visibilityState === 'visible') checkFreshVersion(); });
  window.addEventListener('focus', function () { checkFreshVersion(); flushOutbox(); });
  window.addEventListener('online', function () { checkFreshVersion(); flushOutbox(); });
  // كل ما التطبيق يرجع للمقدمة أو كل نص دقيقة، بنحاول نبعّت اللي في الصندوق
  document.addEventListener('visibilitychange', function () { if (document.visibilityState === 'visible') flushOutbox(); });
  setInterval(function () { if (window.Cloud && Cloud.online) flushOutbox(); }, 30 * 1000);
  refreshOutboxBar();
  window.addEventListener('hashchange', () => {
    if (!currentUser()) return;
    if (applyHash()) render();
  });
  // المواعيد اللي فات يومها بتتحوّل لوحدها: بنشيك كل ما التطبيق يرجع للمقدمة وكل شوية وهو مفتوح
  // (عشان لو اليوم اتغيّر والتطبيق مفتوح على المكتب)
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'visible' && db && currentUser()) rolloverTick();
  });
  setInterval(function () {
    if (document.visibilityState === 'visible' && db && currentUser()) rolloverTick();
  }, 5 * 60 * 1000);
  // الكتابة المشفّرة غير متزامنة: بنفلّش أي تعديل معلّق أول ما الصفحة تتخفي أو تتقفل،
  // عشان آخر تعديل ما يضيعش في الـ120 مللي اللي بين الحفظ والكتابة.
  window.addEventListener('beforeunload', () => { if (db) { try { saveDB(true); } catch (e) {} } });
  window.addEventListener('pagehide', () => { if (db) { try { saveDB(true); } catch (e) {} } });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'hidden' && db) { try { saveDB(true); } catch (e) {} }
  });
}

if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', init);
else init();
