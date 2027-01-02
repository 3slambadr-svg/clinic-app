/**
 * فحص النسخ الاحتياطي اليومي — سكربت مراقبة بس.
 *
 * بيقرا فولدر النسخ على درايف **ومابيقراش فايربيج ولا بيكتب في أي حاجة**:
 * ولا مستند، ولا ملف، ولا حقل. الشغل كله: قراية + رسالة.
 *
 * ليه موجود: النسخة اللي بتفشل بصمت أسوأ من مفيش نسخة. الدكتور بيفتكر إن عنده
 * نسخة، ولما يحتاجها بيلاقي آخر نسخة من أسبوع أو ملف نصّه مقطوع.
 *
 * **الرسالة بتوصل للتطبيق (push عن طريق الـworker) وتلجرام.** لو الاتنين مش
 * متظبطين، السطر بيتكتب في اللوج بس — والسكربت نفسه بيفضل شغال.
 */

// ======================= الإعداد =======================
/** اسم الفولدر لو `BACKUP_FOLDER_ID` مش متظبط في Script Properties. */
const BA_FOLDER_NAME = 'Clinic App Backups';
/** أقدم من كده = نسخة متأخرة. */
const BA_STALE_HOURS = 36;
/** الملفات اللي بتتحسب نسخ نهائية. */
const BA_FILE_RE = /^clinic-backup-[\w.-]+\.json$/;
/** فحص «كله تمام» الأسبوعي: يوم السبت (6 في `u`). */
const BA_WEEKLY_DOW = '6';

// ======================= الدخول =======================
function auditBackups() {
  const out = auditAll_();
  baReport_(out);
  return out;
}

/**
 * الفحص كله، من غير أي إرسال — عشان يبقى قابل للاختبار على ملفات حقيقية
 * (شوف `tools/backup-audit-test.mjs`).
 */
function auditAll_() {
  const folders = baFolders_();
  const problems = [];
  const notes = [];

  if (folders.length === 0) {
    problems.push('مفيش فولدر نسخ باسم «' + BA_FOLDER_NAME + '» — ولا نسخة واحدة بتتعمل');
    return { problems: problems, notes: notes, weekly: baWeekly_(), newest: null, files: 0, folders: 0 };
  }
  if (folders.length > 1) {
    // فولدرين بنفس الاسم = النسخ اتقسمت على اتنين، وكل واحد شايف نص التاريخ.
    notes.push('فيه ' + folders.length + ' فولدر بنفس الاسم — النسخ ممكن تكون مقسومة');
  }

  let files = [];
  folders.forEach(function (f) {
    baList_(f).forEach(function (x) { files.push(x); });
  });
  files.sort(function (a, b) { return b.modifiedMs - a.modifiedMs; });

  const finals = files.filter(function (f) { return BA_FILE_RE.test(f.name) && !/\.partial$/i.test(f.name); });
  const partials = files.filter(function (f) { return /\.partial$/i.test(f.name) || /\.partial$/i.test(f.name.replace(BA_FILE_RE, '')); });

  if (partials.length) {
    problems.push('فيه ' + partials.length + ' ملف مقطوع متروك (' + partials[0].name + ' من ' + baAge_(partials[0].modifiedMs) + ')');
  }
  if (!finals.length) {
    problems.push('مفيش أي ملف نسخة نهائي في الفولدر');
    return { problems: problems, notes: notes, weekly: baWeekly_(), newest: null, files: files.length, folders: folders.length };
  }

  const newest = finals[0];
  const ageH = (Date.now() - newest.modifiedMs) / 3600000;
  if (ageH > BA_STALE_HOURS) {
    problems.push('أحدث نسخة اسمها ' + newest.name + ' وعمرها ' + Math.floor(ageH) + ' ساعة (الحد ' + BA_STALE_HOURS + ')');
  }

  const cur = baParse_(newest);
  if (!cur.ok) {
    problems.push('أحدث نسخة مابتتقراش: ' + cur.error);
    return { problems: problems, notes: notes, weekly: baWeekly_(), newest: newest.name, files: files.length, folders: folders.length };
  }
  if (!cur.manifest) {
    // **نسخة قديمة الشكل** — مفيش مانيفست. مش فشل: بنفحص اللي ينفع من المحتوى
    // ونقول صراحة إنها قديمة، عشان الدكتور مايفتكرش إن الفحص عدّى بالكامل.
    notes.push('أحدث نسخة بشكل قديم (مفيش مانيفست) — اتفحص المحتوى بس');
  } else {
    if (String(cur.manifest.source || '') !== 'server') {
      problems.push('مصدر النسخة «' + (cur.manifest.source || 'مش مكتوب') + '» مش server');
    }
    if (cur.manifest.complete === false) problems.push('المانيفست بيقول إن النسخة مش كاملة');
    if (cur.manifest.bodySha256 && cur.sha256 && String(cur.manifest.bodySha256) !== String(cur.sha256)) {
      problems.push('بصمة المحتوى مش مطابقة (المانيفست ' + String(cur.manifest.bodySha256).slice(0, 12) + ' · الملف ' + String(cur.sha256).slice(0, 12) + ')');
    }
    const mCols = (cur.manifest.collections || {});
    Object.keys(mCols).forEach(function (c) {
      const want = Number(mCols[c] && mCols[c].count);
      const have = cur.counts[c];
      if (isFinite(want) && have !== undefined && want !== have) {
        problems.push('عدد «' + c + '» في المانيفست ' + want + ' وفي المحتوى ' + have);
      }
    });
    const mTotal = Number(cur.manifest.totalDocs);
    if (isFinite(mTotal) && mTotal !== cur.total) {
      problems.push('إجمالي المستندات في المانيفست ' + mTotal + ' وفي المحتوى ' + cur.total);
    }
  }

  // مقارنة بالنسخة اللي قبلها: العدد مايقلّش في أي مجموعة.
  const prev = finals.slice(1).map(baParse_).filter(function (p) { return p.ok; })[0];
  if (prev) {
    Object.keys(cur.counts).forEach(function (c) {
      const was = prev.counts[c];
      if (was === undefined) return;
      if (cur.counts[c] < was) {
        problems.push('عدد «' + c + '» قلّ: ' + was + ' → ' + cur.counts[c] + ' (النسخة ' + newest.name + ')');
      }
    });
    if (cur.total < prev.total) problems.push('إجمالي المستندات قلّ: ' + prev.total + ' → ' + cur.total);
  } else {
    notes.push('مفيش نسخة سابقة صالحة للمقارنة');
  }

  return {
    problems: problems,
    notes: notes,
    weekly: baWeekly_(),
    newest: newest.name,
    ageHours: Math.round(ageH),
    total: cur.total,
    files: files.length,
    folders: folders.length
  };
}

// ======================= قراية الملف =======================
/** يقرا ملف نسخة ويرجّع العدادات والبصمة والمانيفست (لو موجود). */
function baParse_(entry) {
  const out = { ok: false, counts: {}, total: 0, manifest: null, sha256: '', error: '' };
  // `baList_` بيرجّع { name, modifiedMs, file } — والملف نفسه هو اللي بيتقرا.
  const file = (entry && entry.file) ? entry.file : entry;
  let text = '';
  try { text = baText_(file); } catch (e) { out.error = 'قراية الملف فشلت: ' + e.message; return out; }
  try { out.sha256 = baSha_(text); } catch (e) { out.sha256 = ''; }

  let data = null;
  try { data = JSON.parse(text); } catch (e) {
    out.error = 'مش JSON صالح';
    return out;
  }
  if (!data || typeof data !== 'object') { out.error = 'المحتوى مش كائن'; return out; }

  // الشكل الجديد: { manifest, data }. القديم: المجموعات على المستوى الأول.
  const body = (data.data && typeof data.data === 'object') ? data.data : data;
  out.manifest = (data.manifest && typeof data.manifest === 'object') ? data.manifest : null;
  Object.keys(body).forEach(function (k) {
    if (Array.isArray(body[k])) {
      out.counts[k] = body[k].length;
      out.total += body[k].length;
    }
  });
  if (!Object.keys(out.counts).length) { out.error = 'مفيش أي مجموعة في الملف'; return out; }
  if (!data.createdAt && !(out.manifest && out.manifest.createdAt)) out.error = 'مفيش createdAt';
  out.ok = !out.error;
  return out;
}

function baText_(file) {
  const blob = file.getBlob();
  return blob.getDataAsString('UTF-8');
}

function baSha_(text) {
  const bytes = Utilities.computeDigest(Utilities.DigestAlgorithm.SHA_256, text, Utilities.Charset.UTF_8);
  return bytes.map(function (b) { return ('0' + (b & 0xFF).toString(16)).slice(-2); }).join('');
}

function baAge_(ms) {
  const h = Math.round((Date.now() - ms) / 3600000);
  return h < 24 ? h + ' ساعة' : Math.round(h / 24) + ' يوم';
}

// ======================= درايف =======================
function baFolders_() {
  const id = baProp_('BACKUP_FOLDER_ID');
  if (id) {
    try { return [DriveApp.getFolderById(id)]; } catch (e) { return []; }
  }
  const out = [];
  const it = DriveApp.getFoldersByName(BA_FOLDER_NAME);
  while (it.hasNext()) out.push(it.next());
  return out;
}

/** كل ملف في الفولدر (اسم + وقت التعديل) — من غير قراية محتوى. */
function baList_(folder) {
  const out = [];
  const it = folder.getFiles();
  while (it.hasNext()) {
    const f = it.next();
    out.push({ name: f.getName(), modifiedMs: f.getLastUpdated().getTime(), file: f });
  }
  return out;
}

// ======================= الرسالة =======================
function baReport_(r) {
  const weekly = r.weekly;
  if (!r.problems.length) {
    // **«كله تمام» أسبوعيًا بس.** رسالة نجاح كل يوم بتخلّي الدكتور يتعوّد عليها،
    // والرسالة اللي مش بتتقري هي نفسها مشكلة. السبت كفاية.
    if (weekly) {
      baSend_('✅ النسخ الاحتياطي سليم',
        ['أحدث نسخة: ' + (r.newest || '—'),
         (r.total ? r.total + ' مستند' : ''),
         (r.folders > 1 ? 'فيه ' + r.folders + ' فولدر بنفس الاسم' : '')]
          .filter(Boolean).join(' · '));
    } else {
      Logger.log('الفحص تمام: ' + JSON.stringify({ newest: r.newest, total: r.total }));
    }
    return;
  }
  const lines = r.problems.slice(0, 5);
  if (r.problems.length > 5) lines.push('وكمان ' + (r.problems.length - 5) + ' ملاحظة');
  baSend_('⚠️ مشكلة في النسخ الاحتياطي', lines.join('\n'));
  Logger.log('مشاكل: ' + JSON.stringify(r.problems));
}

function baSend_(title, body) {
  const text = title + '\n' + body;
  // ١) التطبيق: نفس مسار الـworker اللي بيستخدمه التنبيه العادي. الإعداد في
  // Script Properties — **مفيش قراية من فايربيج** في السكربت ده.
  const wkUrl = baProp_('WK_URL');
  const wkKey = baProp_('WK_KEY');
  if (wkUrl) {
    try {
      UrlFetchApp.fetch(wkUrl, {
        method: 'post',
        contentType: 'application/json',
        muteHttpExceptions: true,
        headers: { 'x-clinic-key': wkKey },
        payload: JSON.stringify({ text: text })
      });
    } catch (e) { Logger.log('push فشل: ' + e.message); }
  }
  // ٢) تلجرام
  try { baTg_(text); } catch (e) { Logger.log('تلجرام فشل: ' + e.message); }
}

function baTg_(text) {
  const token = baProp_('TG_TOKEN') || baProp_('BA_TG_TOKEN');
  const chat = baProp_('TG_CHAT') || baProp_('BA_TG_CHAT');
  if (!token || !chat) return;
  const res = UrlFetchApp.fetch('https://api.telegram.org/bot' + token + '/sendMessage', {
    method: 'post',
    contentType: 'application/json',
    muteHttpExceptions: true,
    payload: JSON.stringify({ chat_id: chat, text: text, disable_web_page_preview: true })
  });
  if (res.getResponseCode() >= 300) throw new Error('تلجرام ' + res.getResponseCode());
}

function baProp_(k) {
  try { return PropertiesService.getScriptProperties().getProperty(k) || ''; } catch (e) { return ''; }
}

function baWeekly_() {
  try {
    return Utilities.formatDate(new Date(), 'Africa/Cairo', 'u') === BA_WEEKLY_DOW;
  } catch (e) { return false; }
}

// ======================= التركيب (بإيد الدكتور) =======================
/**
 * **مابيتشغّلش لوحده.** بينضاف تريجر يومي الساعة ١:٣٠ بعد الظهر (قبل نافذة الشغل)،
 * وبيمسح أي تريجر قديم لنفس الدالة.
 */
function installAuditTrigger() {
  ScriptApp.getProjectTriggers().forEach(function (t) {
    if (t.getHandlerFunction() === 'auditBackups') ScriptApp.deleteTrigger(t);
  });
  ScriptApp.newTrigger('auditBackups').timeBased().atHour(13).nearMinute(30).everyDays(1).create();
  Logger.log('تريجر الفحص اليومي اتعمل: ١:٣٠ م');
}
