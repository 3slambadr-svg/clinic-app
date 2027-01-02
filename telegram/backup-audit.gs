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
/** كام نسخة نقراها في التاريخ = `BA_HISTORY - 1` مقارنة. ٨ نسخ = ٧ مقارنات. */
const BA_HISTORY = 8;
/** فولدر فيه نسخة **اتعملت** خلال المدة دي = بيتكتب فيه دلوقتي. */
const BA_ACTIVE_DAYS = 2;
/** سقف الملفات اللي بتتقرا في الفحص الواحد (الحماية من فولدر اتخم بشوية ملفات). */
const BA_SCAN_MAX = 40;
/** العلامة المائية: آخر ٦٠ حادثة اتقالت، عشان الحادثة الواحدة ماتتكررش كل يوم. */
const BA_SEEN_KEY = 'BA_SEEN_V1';
const BA_SEEN_MAX = 60;
/** الخمسة اللي الحذف فيها soft delete — عددها مايقلّش أبداً. */
const BA_SOFT = ['bookings', 'payments', 'patients', 'discounts', 'followups'];

// ======================= الدخول =======================
function auditBackups() {
  const out = auditAll_();
  baReport_(out);
  return out;
}

/**
 * فحص تجريبي: بيطبع النتيجة في سجل التنفيذ **من غير ما يبعت أي رسالة**.
 * ده اللي بيتشغّل من المحرّر أول مرة للتأكد إنه شايف الفولدر الحقيقي.
 */
function auditDryRun() {
  const r = auditAll_();
  Logger.log(JSON.stringify({
    newest: r.newest, total: r.total, ageHours: r.ageHours, files: r.files,
    compared: r.compared, folders: r.folders, folderInfo: r.folderInfo,
    problems: r.problems, notes: r.notes, zeroFiles: r.zeroFiles, unreadable: r.unreadable
  }, null, 2));
  return r.problems.length ? 'فيه مشاكل: ' + r.problems.length : 'تمام';
}

/**
 * الفحص كله، من غير أي إرسال — عشان يبقى قابل للاختبار على ملفات حقيقية
 * (شوف `tools/backup-audit-test.mjs`).
 */
function auditAll_() {
  const folders = baFolders_();
  const events = [];   // { key, text } — الـkey للعلامة المائية، فاضي = بيتقال كل مرة
  const notes = [];
  const problems = events;  // توافق: أي حاجة بتضيف مشكلة بتضيف حدث

  if (folders.length === 0) {
    events.push({ key: '', text: 'مفيش فولدر نسخ باسم «' + BA_FOLDER_NAME + '» — ولا نسخة واحدة بتتعمل' });
    return { problems: events.map(function (e) { return e.text; }), events: events, notes: notes, weekly: baWeekly_(), newest: null, files: 0, folders: 0, folderInfo: [] };
  }

  // كل فولدر وملفاته (اسم + وقت التعديل بس — المحتوى بيتقرا لتحت)
  const per = folders.map(function (f) {
    const list = baList_(f);
    const finals = list.filter(baIsFinal_).sort(function (a, b) { return b.modifiedMs - a.modifiedMs; });
    return {
      name: baFolderName_(f),
      finals: finals,
      partials: list.filter(function (x) { return /\.partial$/i.test(x.name); }),
      newest: finals.length ? finals[0] : null
    };
  });

  // **فولدرين بيتكتب فيهم = أخطر حالة**: الاسترجاع من واحد مش شايف نص النسخ.
  const activeCut = Date.now() - BA_ACTIVE_DAYS * 86400000;
  // **وقت الإنشاء مش التعديل:** ملف قديم اتلمس (وصف/نقل) بيبان «حديث» بالتعديل
  // وهو مش نسخة جديدة. اللي بيثبت إن الفولدر شغّال هو ملف اتعمل فيه من قريب.
  const active = per.filter(function (p) { return p.newest && (p.newest.createdMs || p.newest.modifiedMs) >= activeCut; });
  if (per.length > 1) {
    if (active.length > 1) {
      events.push({ key: '', text: 'النسخ بتتكتب في ' + active.length + ' فولدر بنفس الاسم: ' +
        active.map(function (p) { return p.name.slice(0, 8) + ' (أحدث ' + p.newest.name + ')'; }).join(' · ') +
        ' — الاسترجاع من واحد مش هيشوف نسخ التاني' });
    } else {
      const dead = per.filter(function (p) { return p.newest && (p.newest.createdMs || p.newest.modifiedMs) < activeCut; });
      notes.push('فيه ' + per.length + ' فولدر بنفس الاسم؛ الشغّال: ' + (active[0] ? active[0].name.slice(0, 8) : 'مفيش') +
        (dead.length ? ' · فولدر قديم فيه ' + dead[0].finals.length + ' نسخة، أقدمها ' + dead[0].newest.name : ''));
    }
  }

  // تاريخ واحد مدمج من كل الفولدرات، الأحدث الأول
  let finals = [];
  per.forEach(function (p) { p.finals.forEach(function (f) { finals.push(f); }); });
  finals.sort(function (a, b) { return b.modifiedMs - a.modifiedMs; });

  const partials = [];
  per.forEach(function (p) { p.partials.forEach(function (x) { partials.push(x); }); });

  if (partials.length) {
    events.push({ key: 'partial|' + partials[0].name, text: 'فيه ' + partials.length + ' ملف مقطوع متروك (' + partials[0].name + ' من ' + baAge_(partials[0].modifiedMs) + ')' });
  }
  if (!finals.length) {
    events.push({ key: '', text: 'مفيش أي ملف نسخة نهائي في الفولدر' });
    return { problems: events.map(function (e) { return e.text; }), events: events, notes: notes, weekly: baWeekly_(), newest: null, files: 0, folders: folders.length, folderInfo: baFolderInfo_(per) };
  }

  const newest = finals[0];
  const ageH = (Date.now() - newest.modifiedMs) / 3600000;
  if (ageH > BA_STALE_HOURS) {
    // التأخير **حالة شغّالة** مش حادثة قديمة: بيتقال كل يوم لحد ما يتصلح.
    events.push({ key: '', text: 'أحدث نسخة اسمها ' + newest.name + ' وعمرها ' + Math.floor(ageH) + ' ساعة (الحد ' + BA_STALE_HOURS + ')' });
  }

  // كل النسخ النهائية بتتقرا (بسقف) — عشان **الملف الفاضي** يتلقط في أي مكان،
  // مش بس لو كان أحدث ملف. المقارنة نفسها بتتعمل على الأحدث بس (`BA_HISTORY`).
  const parsed = [];
  finals.slice(0, BA_SCAN_MAX).forEach(function (f) {
    const p = baParse_(f);
    p.entry = f;
    parsed.push(p);
  });

  // **نسخة بصفر سجلات = فخ استرجاع**، مش ملاحظة: اللي بيرجّعها بيمسح العيادة.
  parsed.forEach(function (p) {
    if (p.ok && p.total === 0) {
      // **كل ملف فاضي جديد = إنذار جديد.** العلامة بتخص الزوج، مش نوع المشكلة.
      events.push({ key: 'empty|' + p.entry.name, text: 'نسخة فاضية (صفر سجلات): ' + p.entry.name + ' من ' + baAge_(p.entry.modifiedMs) + ' — فخ للاسترجاع' });
    }
  });

  const cur = parsed[0];
  if (!cur.ok) {
    events.push({ key: 'unread|' + newest.name, text: 'أحدث نسخة مابتتقراش: ' + cur.error });
    return { problems: events.map(function (e) { return e.text; }), events: events, notes: notes, weekly: baWeekly_(), newest: newest.name, files: finals.length, folders: folders.length, folderInfo: baFolderInfo_(per) };
  }
  if (!cur.manifest) {
    // **نسخة قديمة الشكل** — مفيش مانيفست. مش فشل: بنفحص اللي ينفع من المحتوى
    // ونقول صراحة إنها قديمة، عشان الدكتور مايفتكرش إن الفحص عدّى بالكامل.
    notes.push('أحدث نسخة بشكل قديم (مفيش مانيفست) — اتفحص المحتوى بس');
  } else {
    baManifestProblems_(cur, problems);
  }
  baDescProblems_(cur, problems);

  // المانيفست والوصف لكل نسخة مقروءة، مش الأحدث بس.
  parsed.forEach(function (p) {
    if (!p.ok || p === cur) return;
    if (p.manifest) baManifestProblems_(p, problems);
    baDescProblems_(p, problems);
  });

  let compared = 0;
  for (let i = 1; i < parsed.length && i < BA_HISTORY; i++) {
    const prev = parsed[i];
    if (!prev.ok) {
      notes.push('نسخة في التاريخ مابتتقراش: ' + prev.entry.name + ' (' + prev.error + ')');
      continue;
    }
    const newer = parsed[i - 1];
    // **مقارنة التفاح بالتفاح.** نسخة الصفحة ونسخة التطبيق مفاتيحهم مختلفة
    // (واحد فيهم بيحفظ مجموعات التاني لأ)، فمقارنة الاتنين بتطلع فروق وهمية.
    const kNew = Object.keys(newer.counts).sort().join(',');
    const kOld = Object.keys(prev.counts).sort().join(',');
    const missing = Object.keys(prev.counts).filter(function (c) { return newer.counts[c] === undefined; });
    if (missing.length) {
      events.push({ key: 'missing|' + prev.entry.name + '|' + newer.entry.name, text: 'النسخة ناقصة مجموعات (' + missing.join(', ') + '): ' + newer.entry.name + ' ← ' + prev.entry.name });
    }
    if (kNew !== kOld) {
      notes.push('اتخطت مقارنة ' + prev.entry.name + ' ← ' + newer.entry.name + ': شكل البيانات مختلف (مفاتيح مختلفة)');
      continue;
    }
    compared++;
    Object.keys(newer.counts).forEach(function (c) {
      const was = prev.counts[c];
      if (was === undefined) return;
      const now = newer.counts[c];
      if (now < was) {
        events.push({ key: 'drop|' + prev.entry.name + '|' + newer.entry.name + '|' + c, text: 'عدد «' + c + '» قلّ: ' + was + ' → ' + now + ' (' + prev.entry.name + ' ← ' + newer.entry.name + ')' +
          (BA_SOFT.indexOf(c) < 0 ? ' — ملاحظة: مش من الخمسة المحمية، ممكن يكون حذف مقصود' : '') });
      }
    });
    if (newer.total < prev.total) {
      events.push({ key: 'total|' + prev.entry.name + '|' + newer.entry.name, text: 'إجمالي المستندات قلّ: ' + prev.total + ' → ' + newer.total + ' (' + prev.entry.name + ' ← ' + newer.entry.name + ')' });
    }
  }
  if (!compared) notes.push('مفيش نسخة سابقة صالحة للمقارنة');

  const problemsText = events.map(function (e) { return e.text; });
  return {
    problems: problemsText,
    events: events,
    notes: notes,
    zeroFiles: parsed.filter(function (p) { return p.ok && p.total === 0; }).map(function (p) { return p.entry.name; }),
    unreadable: parsed.filter(function (p) { return !p.ok; }).map(function (p) { return p.entry.name + ': ' + p.error; }),
    weekly: baWeekly_(),
    newest: newest.name,
    ageHours: Math.round(ageH),
    total: cur.total,
    files: finals.length,
    compared: compared,
    folders: folders.length,
    folderInfo: baFolderInfo_(per)
  };
}

/** فحص مانيفست نسخة واحدة مقابل محتواها. */
function baManifestProblems_(p, problems) {
  const m = p.manifest;
  const nm = p.entry ? p.entry.name : '';
  if (String(m.source || '') !== 'server') {
    problems.push({ key: 'man|' + nm + '|source', text: 'مصدر النسخة «' + (m.source || 'مش مكتوب') + '» مش server (' + nm + ')' });
  }
  if (m.complete === false) problems.push({ key: 'man|' + nm + '|complete', text: 'المانيفست بيقول إن النسخة مش كاملة (' + nm + ')' });
  if (m.bodySha256 && p.sha256 && String(m.bodySha256) !== String(p.sha256)) {
    problems.push({ key: 'man|' + nm + '|sha', text: 'بصمة المحتوى مش مطابقة (المانيفست ' + String(m.bodySha256).slice(0, 12) + ' · الملف ' + String(p.sha256).slice(0, 12) + ')' });
  }
  const mCols = (m.collections || {});
  Object.keys(mCols).forEach(function (c) {
    const want = Number(mCols[c] && mCols[c].count);
    const have = p.counts[c];
    if (isFinite(want) && have !== undefined && want !== have) {
      problems.push({ key: 'man|' + nm + '|' + c, text: 'عدد «' + c + '» في المانيفست ' + want + ' وفي المحتوى ' + have + ' (' + nm + ')' });
    }
  });
  const mTotal = Number(m.totalDocs);
  if (isFinite(mTotal) && mTotal !== p.total) {
    problems.push({ key: 'man|' + nm + '|total', text: 'إجمالي المستندات في المانيفست ' + mTotal + ' وفي المحتوى ' + p.total + ' (' + nm + ')' });
  }
}

/** فحص وصف الملف (اللي التطبيق بيكتبه): البصمة، وعدد المرآة، وعدد السيرفر. */
function baDescProblems_(p, problems) {
  if (p.descSha && p.sha256 && p.descSha.length <= 16 && p.sha256.slice(0, p.descSha.length) !== p.descSha) {
    problems.push({ key: 'desc|' + p.entry.name + '|sha', text: 'بصمة الملف مش مطابقة للوصف (الوصف ' + p.descSha + ' · الملف ' + p.sha256.slice(0, p.descSha.length) + ') — النسخة اتغيّرت بعد الرفع؟' });
  }
  [['per', p.descPer, 'المرآة'], ['srv', p.descSrv, 'السيرفر']].forEach(function (t) {
    const map = t[1];
    if (!map) return;
    Object.keys(map).forEach(function (c) {
      if (p.counts[c] === undefined) return;
      if (map[c] !== p.counts[c]) {
        problems.push({ key: 'desc|' + p.entry.name + '|' + c, text: 'عدد «' + c + '» في وصف الملف (' + t[2] + ') ' + map[c] + ' وفي المحتوى ' + p.counts[c] + ' (' + p.entry.name + ')' });
      }
    });
  });
}

function baIsFinal_(x) {
  return BA_FILE_RE.test(x.name) && !/\.partial$/i.test(x.name);
}

function baFolderName_(f) {
  try { return f.getName(); } catch (e) { return 'فولدر'; }
}

function baFolderInfo_(per) {
  return per.map(function (p) {
    return { name: p.name, files: p.finals.length, newest: p.newest ? p.newest.name : null,
             ageHours: p.newest ? Math.round((Date.now() - p.newest.modifiedMs) / 3600000) : null };
  });
}

// ======================= قراية الملف =======================
/** يقرا ملف نسخة ويرجّع العدادات والبصمة والمانيفست (لو موجود). */
function baParse_(entry) {
  const out = { ok: false, counts: {}, total: 0, manifest: null, sha256: '', desc: '', descSha: '', descPer: null, descSrv: null, error: '' };
  // `baList_` بيرجّع { name, modifiedMs, file } — والملف نفسه هو اللي بيتقرا.
  const file = (entry && entry.file) ? entry.file : entry;
  try { out.desc = String(file.getDescription() || ''); } catch (e) { out.desc = ''; }
  let text = '';
  try { text = baText_(file); } catch (e) { out.error = 'قراية الملف فشلت: ' + e.message; return out; }
  try { out.sha256 = baSha_(text); } catch (e) { out.sha256 = ''; }

  // **الملف ممكن يكون مضغوط:** الصفحة والسكربت بيرفعوا `gzip+b64`، والتطبيق `json`.
  // النوع مكتوب في وصف الملف (`enc=`)، ولو مش مكتوب بنجرّب الاتنين بدل ما نفترض.
  const encM = out.desc.match(/enc=([a-z+0-9]+)/i);
  const enc = encM ? encM[1].toLowerCase() : '';
  const decoders = enc === 'gzip+b64' ? [baGunzip_] : (enc === 'json' ? [function (t) { return t; }] : [function (t) { return t; }, baGunzip_]);
  let data = null, lastErr = '';
  for (let i = 0; i < decoders.length; i++) {
    try { data = JSON.parse(decoders[i](text)); lastErr = ''; break; }
    catch (e) { lastErr = e.message; }
  }
  if (!data) { out.error = 'مش JSON صالح' + (enc ? ' (enc=' + enc + ')' : '') + (lastErr ? ' — ' + lastErr : ''); return out; }
  if (typeof data !== 'object') { out.error = 'المحتوى مش كائن'; return out; }

  // العدادات من الوصف (التطبيق بيكتبها): `per=` من المرآة و`srv=` من السيرفر.
  out.descSha = (out.desc.match(/sha256=([0-9a-f]{8,64})/i) || [])[1] || '';
  out.descPer = baCountsFromDesc_(out.desc, 'per');
  out.descSrv = baCountsFromDesc_(out.desc, 'srv');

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
  if (!data.createdAt && !data.takenAt && !(out.manifest && out.manifest.createdAt)) out.error = 'مفيش createdAt';
  out.stamp = String(data.createdAt || data.takenAt || (out.manifest && out.manifest.createdAt) || '');
  out.ok = !out.error;
  return out;
}

/** فك ضغط `gzip+b64` (نفس اللي الصفحة والسكربت بيكتبوه). */
function baGunzip_(text) {
  const bytes = Utilities.base64Decode(String(text).replace(/\s+/g, ''));
  // نوع المحتوى مكتوب صراحة: `ungzip` بيرفض blob من غير نوع في بعض الحالات.
  return Utilities.ungzip(Utilities.newBlob(bytes, 'application/x-gzip', 'backup.gz')).getDataAsString();
}

/** `per=patients:101,bookings:91` → { patients: 101, ... } */
function baCountsFromDesc_(desc, key) {
  const m = String(desc || '').match(new RegExp(key + '=([a-zA-Z0-9_:,-]+)'));
  if (!m) return null;
  const out = {};
  m[1].split(',').forEach(function (pair) {
    const kv = pair.split(':');
    if (kv.length === 2 && isFinite(Number(kv[1]))) out[kv[0]] = Number(kv[1]);
  });
  return Object.keys(out).length ? out : null;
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
    let createdMs = 0;
    try { createdMs = f.getDateCreated().getTime(); } catch (e) { createdMs = 0; }
    out.push({ name: f.getName(), modifiedMs: f.getLastUpdated().getTime(), createdMs: createdMs, file: f });
  }
  return out;
}

// ======================= الرسالة =======================
function baReport_(r) {
  const events = r.events || (r.problems || []).map(function (t) { return { key: '', text: t }; });
  const fresh = baFreshEvents_(events);
  if (!fresh.length) {
    // كل اللي اتلقى حادثة قديمة اتقالت خلاص — مفيش رسالة. ومفيش «كله تمام» أسبوعي
    // وفيه مشاكل قايمة، لأن دي تبقى رسالة كدّابة.
    if (!events.length && r.weekly) {
      baSend_('✅ النسخ الاحتياطي سليم',
        ['أحدث نسخة: ' + (r.newest || '—'),
         (r.total ? r.total + ' مستند' : ''),
         (r.files ? 'اتقارنت ' + (r.compared || 0) + ' نسخة ورا بعض' : ''),
         (r.folders > 1 ? 'فيه ' + r.folders + ' فولدر بنفس الاسم' : '')]
          .filter(Boolean).join(' · '));
      return;
    }
    Logger.log('مفيش جديد: ' + events.length + ' حادثة معروفة، ولا واحدة جديدة');
    return;
  }
  const lines = fresh.slice(0, 5).map(function (e) { return e.text; });
  if (fresh.length > 5) lines.push('وكمان ' + (fresh.length - 5) + ' ملاحظة');
  baSend_('⚠️ مشكلة في النسخ الاحتياطي', lines.join('\n'));
  Logger.log('مشاكل جديدة: ' + JSON.stringify(fresh.map(function (e) { return e.text; })));
}

/** الحوادث اللي لسه ماتقالتش — وبيحفظها بعد كده عشان ماتتكررش. */
function baFreshEvents_(events) {
  const seen = baSeen_();
  const fresh = events.filter(function (e) { return !e.key || !seen.has(e.key); });
  const newKeys = fresh.map(function (e) { return e.key; }).filter(Boolean);
  if (newKeys.length) baMarkSeen_(seen, newKeys);
  return fresh;
}

function baSeen_() {
  try {
    const raw = baProp_(BA_SEEN_KEY);
    const arr = raw ? JSON.parse(raw) : [];
    return new Set(Array.isArray(arr) ? arr : []);
  } catch (e) { return new Set(); }
}

function baMarkSeen_(seen, keys) {
  keys.forEach(function (k) { seen.add(k); });
  let arr = Array.from(seen);
  // سقف: الأقدم بيتشال. الحوادث القديمة اللي خرجت من التاريخ مش مهمة بعد كده.
  if (arr.length > BA_SEEN_MAX) arr = arr.slice(arr.length - BA_SEEN_MAX);
  try { PropertiesService.getScriptProperties().setProperty(BA_SEEN_KEY, JSON.stringify(arr)); } catch (e) {}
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
