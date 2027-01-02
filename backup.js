/* ==========================================================================
   النسخ الاحتياطي التلقائي (Firestore)
   - snapshot كامل لكل مجموعات العيادة
   - ضغط gzip + base64، وتقسيمه أجزاء لو كبر (حد المستند 1MB)
   - آخر 15 نسخة بس، والأقدم بيتحذف
   - الاستعادة بترجّع البيانات زي ما كانت بالظبط (بتحذف اللي اتضاف بعد النسخة)
   المنطق هنا مستقل عن Firebase عشان يتختبر لوحده (بيتعامل مع adapter fs).
   ========================================================================== */
(function (root) {
  'use strict';

  const BACKUP_COLLS = ['services', 'drugs', 'patients', 'bookings', 'visits', 'payments', 'expenses', 'prescriptions', 'followups', 'discounts', 'stores', 'supplies', 'storePays'];
  const MAX_BACKUPS = 15;
  const CHUNK_CHARS = 600000;     // أقل من حد 1MB للمستند بهامش
  const AUTO_EVERY_MS = 12 * 60 * 60 * 1000;

  /* ---------- ضغط ---------- */
  function bytesToBase64(bytes) {
    let s = '';
    const step = 0x8000;
    for (let i = 0; i < bytes.length; i += step) {
      s += String.fromCharCode.apply(null, bytes.subarray(i, i + step));
    }
    return root.btoa ? root.btoa(s) : Buffer.from(bytes).toString('base64');
  }
  function base64ToBytes(b64) {
    if (root.atob) {
      const bin = root.atob(b64);
      const out = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
      return out;
    }
    return new Uint8Array(Buffer.from(b64, 'base64'));
  }

  async function encodePayload(obj) {
    const json = JSON.stringify(obj);
    if (typeof root.CompressionStream === 'function') {
      try {
        const cs = new root.CompressionStream('gzip');
        const stream = new root.Blob([json]).stream().pipeThrough(cs);
        const buf = await new root.Response(stream).arrayBuffer();
        return { encoding: 'gzip+b64', payload: bytesToBase64(new Uint8Array(buf)) };
      } catch (e) { /* fallback */ }
    }
    return { encoding: 'json', payload: json };
  }

  async function decodePayload(encoding, payload) {
    if (encoding === 'gzip+b64') {
      const bytes = base64ToBytes(payload);
      const ds = new root.DecompressionStream('gzip');
      const stream = new root.Blob([bytes]).stream().pipeThrough(ds);
      const text = await new root.Response(stream).text();
      return JSON.parse(text);
    }
    return JSON.parse(payload);
  }

  function chunkString(s, size) {
    const out = [];
    for (let i = 0; i < s.length; i += size) out.push(s.slice(i, i + size));
    return out.length ? out : [''];
  }

  /* ---------- التخطيط للاستعادة ---------- */
  /** تاريخ السجل من أي حقل وقت معروف، أو null لو مالوش وقت. */
  function stampOf(item) {
    const v = item && (item.createdAt || item.at || item.date || item.takenAt || item.updatedAt);
    const t = v ? Date.parse(String(v)) : NaN;
    return isNaN(t) ? null : t;
  }

  /**
   * **مفيش حذف لسجل أحدث من النسخة** (المراجع ١/١ ٥:٠٥ ص): قبل كده كل سجل مش موجود
   * في النسخة كان بيتحذف — يعني استرجاع نسخة قديمة بيمسح كل حاجة اتعملت بعدها (مرضى
   * جدد، دفعات الشهر كله). دلوقتي بيتحذف بس اللي تاريخه **قبل** وقت النسخة؛ واللي
   * مالوش تاريخ مابيتحذفش خالص (الحذف مش مكان الشك).
   */
  /**
   * خطة الاسترجاع: **دمج، مش استبدال** (قرار الدكتور ١/١).
   *
   * - `toSet` = السجلات الناقصة بس (الـid مش موجود عندنا). الموجود **مابيتكتبش
   *   فوقه** — النسخة القديمة مابتمسحش تعديل أحدث على الجهاز.
   * - `toDelete` **فاضية دايمًا**. الاسترجاع مابيمسحش ولا بيخفي سجل موجود.
   * - `review` = السجلات اللي على الجهاز ومش في النسخة. دي بتتعرض للدكتور
   *   للمراجعة، مش بتتنفذ.
   *
   * قبل كده كانت بتحسب `toDelete` (كل سجل مش في النسخة وأقدم من وقتها) وتنفّذها —
   * يعني استرجاع نسخة ناقصة كان بيمسح نص العيادة، ونسخة غلط واحدة كانت كفاية.
   */
  function planRestore(backup, current, backupAt) {
    const toSet = [], review = [];
    BACKUP_COLLS.forEach(function (c) {
      const b = backup[c] || [];
      const cur = current[c] || [];
      const curIds = {};
      cur.forEach(function (item) { curIds[item.id] = true; });
      const bIds = {};
      b.forEach(function (item) {
        if (!item || !item.id) return;
        bIds[item.id] = true;
        // السجل الممسوح ناعمًا في النسخة مابيترجعش: الحذف قرار اتخد بعد كده.
        if (item.deleted === true) return;
        if (curIds[item.id]) return;                 // موجود عندنا: مابنكتبش فوقه
        toSet.push({ coll: c, id: item.id, data: item });
      });
      cur.forEach(function (item) {
        if (!item || !item.id || bIds[item.id]) return;
        if (item.deleted === true) return;           // ممسوح عندنا: مش موضوع مراجعة
        review.push({ coll: c, id: item.id });       // على الجهاز ومش في النسخة
      });
    });
    return { toSet: toSet, toDelete: [], review: review, keptNewer: [] };
  }

  /** أسبوع ISO كسلسلة (`2027-W01`) — مفتاح التجميع الأسبوعي. */
  function isoWeek(iso) {
    try {
      const d = new Date(String(iso));
      if (isNaN(d.getTime())) return String(iso).slice(0, 7);
      const t = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth(), d.getUTCDate()));
      const day = t.getUTCDay() || 7;
      t.setUTCDate(t.getUTCDate() + 4 - day);
      const y = t.getUTCFullYear();
      const w = Math.ceil(((t - Date.UTC(y, 0, 1)) / 86400000 + 1) / 7);
      return y + '-W' + String(w).padStart(2, '0');
    } catch (e) { return String(iso).slice(0, 7); }
  }

  /**
   * **سياسة متدرّجة، مش «آخر ١٥»** (قرار الدكتور ١/١): ١٤ يومي + ٨ أسبوعي +
   * ١٢ شهري، وأقدم نسخة (خط أساس) وأي نسخة اسمها فيه `-keep` مابيتحذفوش.
   *
   * **لازم تفضل مطابقة لسياسة التطبيق** (`Drive.prune`): الاتنين بينضفوا نفس
   * الفولدر، وسياسة مختلفة في واحد منهم بتمسح نسخ التاني.
   */
  function toRotate(list) {
    const sorted = (list || []).slice().sort(function (a, b) { return String(b.createdAt).localeCompare(String(a.createdAt)); });
    if (sorted.length <= MAX_BACKUPS) return [];
    const keep = {};
    function tier(keyFn, n) {
      const keys = [];
      sorted.forEach(function (b) { const k = keyFn(b); if (keys.indexOf(k) < 0) keys.push(k); });
      const allowed = keys.slice(0, n);
      sorted.forEach(function (b) { if (allowed.indexOf(keyFn(b)) >= 0) keep[b.id] = true; });
    }
    tier(function (b) { return String(b.createdAt).slice(0, 10); }, 14);
    tier(function (b) { return isoWeek(b.createdAt); }, 8);
    tier(function (b) { return String(b.createdAt).slice(0, 7); }, 12);
    keep[sorted[sorted.length - 1].id] = true;                       // خط الأساس
    sorted.forEach(function (b) { if (String(b.name || '').indexOf('-keep') >= 0) keep[b.id] = true; });
    return sorted.filter(function (b) { return !keep[b.id]; }).map(function (b) { return b.id; });
  }

  /* ---------- نسخة جديدة ---------- */
  async function runBackup(fs, opts) {
    opts = opts || {};
    const snapshot = {};
    const counts = {};
    let total = 0;
    for (const c of BACKUP_COLLS) {
      const docs = await fs.listDocs(c);
      snapshot[c] = docs;
      counts[c] = docs.length;
      total += docs.length;
    }
    if (opts.clinic) snapshot.clinic = opts.clinic;
    // مفيش أي سجل؟ مش بنكتب نسخة فاضية خالص
    if (!total) return { skipped: 'empty' };
    const enc = await encodePayload(snapshot);
    const parts = chunkString(enc.payload, CHUNK_CHARS);
    const createdAt = new Date().toISOString();
    const id = 'bk_' + createdAt.replace(/[-:.TZ]/g, '').slice(0, 14) + '_' + Math.random().toString(36).slice(2, 7);
    const meta = {
      id: id,
      createdAt: createdAt,
      encoding: enc.encoding,
      parts: parts.length,
      bytes: enc.payload.length,
      records: total,
      counts: counts,
      by: opts.by || '',
      app: opts.app || ''
    };
    // المستند بيتكتب الأول بحالة «ناقصة»: لو أي جزء فشل، النسخة تفضل متعلّمة ناقصة
    // وما تتعرضش للاسترجاع، وما نمسحش نسخة قديمة سليمة عشانها.
    meta.complete = false;
    await fs.setBackup(meta);
    try {
      for (let i = 0; i < parts.length; i++) await fs.setPart(id, i, { data: parts[i] });
    } catch (e) {
      try { await fs.setBackup(Object.assign({}, meta, { complete: false, failedAt: new Date().toISOString(), error: String((e && e.message) || e) })); } catch (e2) {}
      return { failed: true, error: String((e && e.message) || e), meta: meta };
    }
    // اتأكدنا إن الأجزاء كلها اتكتبت — بعد كده بس نعلّمها كاملة ونسمح بالدوران
    meta.complete = true;
    meta.completedAt = new Date().toISOString();
    await fs.setBackup(meta);
    const list = await fs.listBackups();
    const old = toRotate(list.filter(function (b) { return b && b.complete !== false; }));
    for (const oid of old) await fs.deleteBackup(oid);
    return { meta: meta, removed: old };
  }

  /* ---------- استعادة ---------- */
  async function restore(fs, backupId, opts) {
    opts = opts || {};
    const meta = await fs.getBackup(backupId);
    if (!meta) throw new Error('النسخة مش موجودة');
    if (meta.complete === false) throw new Error('النسخة دي ما كملتش — ناقصة ومش بتنفع للاسترجاع');
    let payload = '';
    for (let i = 0; i < meta.parts; i++) {
      const p = await fs.getPart(backupId, i);
      if (!p || typeof p.data !== 'string') throw new Error('جزء ناقص من النسخة رقم ' + i);
      payload += p.data;
    }
    const data = await decodePayload(meta.encoding, payload);
    const current = {};
    for (const c of BACKUP_COLLS) current[c] = await fs.listDocs(c);
    const plan = planRestore(data, current, meta.takenAt || meta.createdAt);

    // **نسخة أمان قبل كل استرجاع** (المراجع ١/١ ٥:٢٧ ص): قبل كده كانت بتتعمل بس لو
    // الخطة فيها حذف. الاسترجاع اللي كله كتابة (merge) بيكتب فوق الحالة الحالية برضه،
    // ولو النسخة نفسها غلط مفيش طريق رجوع. دلوقتي: أي استرجاع = نسخة أمان الأول.
    let safety = null;
    try {
      const before = await runBackup(fs, { by: (opts.by || '') + ' · قبل استرجاع', app: opts.app || 'clinic-app', clinic: data.clinic || null });
      safety = (before && before.meta && before.meta.id) || null;
    } catch (e) {
      throw new Error('مش قادر أعمل نسخة أمان قبل الاسترجاع — مفيش استرجاع من غيرها: ' + (e.message || e));
    }

    await fs.applyRestore(plan, data.clinic || null);
    return {
      set: plan.toSet.length,
      deleted: 0,
      review: plan.review.length,
      safety: safety,
      clinic: data.clinic || null
    };
  }

  /* ---------- تلقائي كل 12 ساعة ---------- */
  async function maybeAuto(fs, opts) {
    opts = opts || {};
    if (!opts.isAdmin) return { skipped: 'not-admin' };
    const list = await fs.listBackups();
    // أي نسخة قديمة عدد سجلاتها صفر ما تتحسبش «أحدث نسخة» وما توقفش الـ12 ساعة
    // النسخة الناقصة ما تتحسبش «أحدث نسخة»: لازم تحاول تاني بدل ما توقف النسخ ١٢ ساعة
    const usable = (list || []).filter(function (b) {
      return Number(b && b.records) > 0 && b.complete !== false;
    });
    const newest = usable.length ? usable[0].createdAt : null;
    const lastMs = newest ? Date.parse(newest) : 0;
    if (lastMs && (Date.now() - lastMs) < AUTO_EVERY_MS) return { skipped: 'recent', newest: newest };
    const res = await runBackup(fs, opts);
    return { created: res.meta, removed: res.removed };
  }


  /* ---------- من وإلى قاعدة البيانات المحلية ---------- */
  function snapshotFromDB(db) {
    const snap = {};
    let total = 0;
    BACKUP_COLLS.forEach(function (c) {
      snap[c] = (db[c] || []).map(function (x) { return Object.assign({}, x); });
      total += snap[c].length;
    });
    snap.clinic = Object.assign({}, db.clinic || {});
    snap.records = total;
    snap.takenAt = new Date().toISOString();
    return snap;
  }

  function applyToLocalDB(data) {
    const app = root.ClinicApp;
    if (!app || !app.getDB) throw new Error('التطبيق مش جاهز');
    const db = app.getDB();
    // نفس الحارس على المسار المحلي: مفيش حذف لسجل أحدث من النسخة.
    const plan = planRestore(data, db, data.takenAt);
    // مفيش حذف: `toDelete` فاضية دايمًا، واللي على الجهاز ومش في النسخة بيروح
    // للمراجعة (شوف `planRestore`).
    plan.toSet.forEach(function (o) {
      if (!db[o.coll]) db[o.coll] = [];
      const arr = db[o.coll];
      const i = arr.findIndex(function (x) { return x.id === o.id; });
      if (i >= 0) arr[i] = Object.assign({}, o.data); else arr.push(Object.assign({}, o.data));
    });
    if (data.clinic) db.clinic = Object.assign({}, data.clinic);
    app.save();
    if (app.render) app.render();
    return { set: plan.toSet.length, deleted: 0, review: plan.review.length };
  }

  root.BackupCore = {
    BACKUP_COLLS: BACKUP_COLLS,
    MAX_BACKUPS: MAX_BACKUPS,
    AUTO_EVERY_MS: AUTO_EVERY_MS,
    encodePayload: encodePayload,
    decodePayload: decodePayload,
    chunkString: chunkString,
    planRestore: planRestore,
    toRotate: toRotate,
    runBackup: runBackup,
    restore: restore,
    maybeAuto: maybeAuto,
    snapshotFromDB: snapshotFromDB,
    applyToLocalDB: applyToLocalDB
  };
})(typeof window !== 'undefined' ? window : globalThis);
