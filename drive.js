/* ==========================================================================
   Google Drive — نسخ احتياطية على حساب المستخدم
   - صلاحية ضيقة: drive.file (التطبيق يشوف بس الملفات اللي هو عملها)
   - مجلد خاص بالتطبيق فيه ملف نسخة لكل مرة
   - آخر 15 نسخة، والأقدم بيتحذف
   - لو Drive مش متظبط أو مش متصل، التطبيق بيرجع للنسخ على Firestore
   ========================================================================== */
(function () {
  'use strict';

  const SCOPE = 'https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/drive.readonly';
  const SCOPE_VERSION = 'v2';
  const SCOPE_KEY = 'clinic_drive_scope';
  const FOLDER_NAME = 'Clinic App Backups';
  const MAX = 15;
  const EVERY_MS = 12 * 60 * 60 * 1000;

  const LINK_KEY = 'clinic_drive_linked';
  const LAST_KEY = 'clinic_drive_last';   // آخر نتيجة (نجحت ولا فشلت) — عشان تبان بعد ما يقفل التطبيق
  let token = null, tokenExp = 0, tokenClient = null, tokenClientCid = '', gisLoading = null;
  let busy = false, lastError = '', lastSyncAt = null;
  let lastOkAt = null, lastOkName = '', lastErrAt = null, lastErrMsg = '', authFailed = false;
  function loadLast() {
    try {
      const j = JSON.parse(localStorage.getItem(LAST_KEY) || '{}') || {};
      lastOkAt = j.okAt || null; lastOkName = j.okName || '';
      lastErrAt = j.errAt || null; lastErrMsg = j.errMsg || '';
      authFailed = !!j.auth;
    } catch (e) {}
  }
  function saveLast() {
    try { localStorage.setItem(LAST_KEY, JSON.stringify({ okAt: lastOkAt, okName: lastOkName, errAt: lastErrAt, errMsg: lastErrMsg, auth: authFailed })); } catch (e) {}
  }
  function noteOk(name) { lastOkAt = new Date().toISOString(); lastOkName = name || ''; lastErrAt = null; lastErrMsg = ''; authFailed = false; saveLast(); }
  function noteErr(msg, isAuth) {
    lastErrAt = new Date().toISOString(); lastErrMsg = String(msg || '');
    if (isAuth) authFailed = true;
    saveLast();
  }
  loadLast();
  let scopeStale = (function () {
    try {
      return localStorage.getItem(LINK_KEY) === '1' && localStorage.getItem(SCOPE_KEY) !== SCOPE_VERSION;
    } catch (e) { return false; }
  })();
  let linked = (function () {
    try { return localStorage.getItem(LINK_KEY) === '1' && localStorage.getItem(SCOPE_KEY) === SCOPE_VERSION; }
    catch (e) { return false; }
  })();
  let needsReconnect = false;

  function setLinked(v) {
    linked = !!v;
    try {
      if (v) { localStorage.setItem(LINK_KEY, '1'); localStorage.setItem(SCOPE_KEY, SCOPE_VERSION); }
      else { localStorage.removeItem(LINK_KEY); localStorage.removeItem(SCOPE_KEY); }
    } catch (e) {}
  }

  const api = () => (window.ClinicApp && window.ClinicApp.getDB) ? window.ClinicApp.getDB() : null;
  const settings = () => { const d = api(); return (d && d.settings) || {}; };

  function loadGIS() {
    if (window.google && google.accounts && google.accounts.oauth2) return Promise.resolve();
    if (gisLoading) return gisLoading;
    gisLoading = new Promise(function (res, rej) {
      const s = document.createElement('script');
      s.src = 'https://accounts.google.com/gsi/client';
      s.async = true; s.defer = true;
      s.onload = res;
      s.onerror = function () { rej(new Error('مش قادر أحمّل خدمة تسجيل جوجل')); };
      document.head.appendChild(s);
    });
    return gisLoading;
  }

  function requestToken(interactive) {
    return new Promise(function (resolve, reject) {
      const clientId = settings().driveClientId;
      if (!clientId) return reject(new Error('NO_CLIENT_ID'));
      loadGIS().then(function () {
        if (!tokenClient || tokenClientCid !== clientId) {
          tokenClient = google.accounts.oauth2.initTokenClient({ client_id: clientId, scope: SCOPE, callback: function () {} });
          tokenClientCid = clientId;
        }
        let settled = false;
        const timer = setTimeout(function () {
          if (settled) return; settled = true; reject(new Error('TIMEOUT'));
        }, interactive ? 180000 : 15000);
        tokenClient.callback = function (resp) {
          if (settled) return; settled = true; clearTimeout(timer);
          if (resp && resp.access_token) {
            token = resp.access_token;
            tokenExp = Date.now() + (Number(resp.expires_in || 3500) * 1000);
            lastError = ''; needsReconnect = false; scopeStale = false; authFailed = false; saveLast(); setLinked(true);
            resolve(token);
          } else {
            const err = (resp && (resp.error || resp.error_description)) || 'لم يتم الربط';
            lastError = err;
            reject(new Error(err));
          }
        };
        tokenClient.error_callback = function (err) {
          if (settled) return; settled = true; clearTimeout(timer);
          lastError = (err && err.type) || 'خطأ في الربط';
          reject(new Error(lastError));
        };
        try { tokenClient.requestAccessToken({ prompt: interactive ? 'consent' : 'none' }); }
        catch (e) { if (!settled) { settled = true; clearTimeout(timer); reject(e); } }
      }).catch(reject);
    });
  }

  // توكن واحد بس بيتطلب في نفس الوقت، ومفيش أي محاولة صامتة بتروح لجوجل:
  // جوجل على موبايله بتفتح شاشة «One moment please» — يعني مش صامتة أصلًا، ومش مسموح تظهر من غير ما يدوس.
  // فالقاعدة: توكن موجود وساري؟ بنستخدمه. مش موجود؟ بنقول «محتاج إعادة ربط» وبنستنى دوسة منه.
  let pendingToken = null;
  async function getToken(interactive) {
    const clientId = settings().driveClientId;
    if (!clientId) throw new Error('NO_CLIENT_ID');
    if (token && Date.now() < tokenExp - 60000) return token;
    if (!interactive) {
      needsReconnect = true;
      throw new Error('AUTH_NEEDED');
    }
    if (pendingToken) return pendingToken;
    pendingToken = requestToken(true).then(function (t) {
      pendingToken = null;
      return t;
    }).catch(function (e) {
      pendingToken = null;
      needsReconnect = true;
      lastError = (e && e.message) || 'محتاج إعادة ربط بحساب جوجل';
      noteErr(lastError, true);
      throw new Error('AUTH_NEEDED');
    });
    return pendingToken;
  }

  async function rawFetch(url, opts) {
    opts = opts || {};
    opts.headers = Object.assign({}, opts.headers || {}, { Authorization: 'Bearer ' + token });
    const isWrite = (opts.method || 'GET') !== 'GET';
    let attempt = 0;
    for (;;) {
      let r = null, netErr = null;
      try { r = await fetch(url, opts); } catch (e) { netErr = e; }
      if (netErr) {
        // الكتابة مش بنعيدها على خطأ شبكة (ممكن تكون وصلت فعلًا) — القراءة بنعيدها
        if (!isWrite && attempt < 2) { await wait(700 * Math.pow(2, attempt)); attempt++; continue; }
        throw netErr;
      }
      if (r.status === 401) { const e = new Error('AUTH_401'); e.status = 401; throw e; }
      if (!r.ok) {
        let msg = 'Drive ' + r.status;
        try { const j = await r.json(); if (j.error && j.error.message) msg = j.error.message; } catch (e) {}
        const retryable = r.status === 429 || r.status >= 500 || (r.status === 403 && /rate|quota|limit|try again|backend/i.test(msg));
        if (retryable && attempt < 2) { await wait(700 * Math.pow(2, attempt)); attempt++; continue; }
        const e = new Error(msg); e.status = r.status; throw e;
      }
      if (opts.method === 'DELETE') return true;
      return await r.json();
    }
  }

  // أي عملية: لو التوكن وقع، بيجدده صامت ويعيد المحاولة مرة واحدة
  async function jfetch(url, opts) {
    try {
      return await rawFetch(url, opts);
    } catch (e) {
      if (e && e.status === 401) {
        token = null; tokenExp = 0;
        try { await getToken(false); } catch (e2) { throw new Error('محتاج إعادة ربط بحساب جوجل'); }
        return await rawFetch(url, opts);
      }
      throw e;
    }
  }

  const FOLDER_KEY = 'clinic_drive_folder';
  function folderCache() { try { return localStorage.getItem(FOLDER_KEY) || ''; } catch (e) { return ''; } }
  function setFolderCache(id) { try { if (id) localStorage.setItem(FOLDER_KEY, id); else localStorage.removeItem(FOLDER_KEY); } catch (e) {} }
  // بنحفظ رقم المجلد عندنا عشان نوفر نداء في كل نسخة (وكل نداء أقل = فرصة فشل أقل)
  async function ensureFolder(force) {
    const cached = folderCache();
    if (cached && !force) return cached;
    const q = encodeURIComponent("name='" + FOLDER_NAME + "' and mimeType='application/vnd.google-apps.folder' and trashed=false");
    const res = await jfetch('https://www.googleapis.com/drive/v3/files?spaces=drive&q=' + q + '&fields=files(id,name)');
    if (res.files && res.files.length) { setFolderCache(res.files[0].id); return res.files[0].id; }
    const created = await jfetch('https://www.googleapis.com/drive/v3/files?fields=id', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name: FOLDER_NAME, mimeType: 'application/vnd.google-apps.folder' })
    });
    setFolderCache(created.id);
    return created.id;
  }

  async function listBackups() {
    await getToken(false);
    const folderId = await ensureFolder();
    const q = encodeURIComponent("'" + folderId + "' in parents and trashed=false");
    const res = await jfetch('https://www.googleapis.com/drive/v3/files?q=' + q + '&orderBy=createdTime desc&fields=files(id,name,createdTime,size,description)&pageSize=100');
    return (res.files || []).map(function (f) {
      return { id: f.id, name: f.name, createdAt: f.createdTime, bytes: Number(f.size || 0), description: f.description || '' };
    });
  }

  async function upload(snapshot, meta) {
    await getToken(false);
    let folderId = await ensureFolder();
    const enc = await window.BackupCore.encodePayload(snapshot);
    const stamp = new Date().toISOString().replace(/[-:]/g, '').slice(0, 13);
    const name = 'clinic-backup-' + stamp + '.json';
    const boundary = '-------clinic' + Date.now();
    const metadata = {
      name: name,
      parents: [folderId],
      mimeType: 'application/json',
      description: 'نسخة احتياطية تلقائية — ' + (meta && meta.records ? meta.records + ' سجل' : '')
        + ' · enc=' + enc.encoding
    };
    const body =
      '--' + boundary + '\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n' + JSON.stringify(metadata) + '\r\n' +
      '--' + boundary + '\r\nContent-Type: application/json\r\n\r\n' + enc.payload + '\r\n' +
      '--' + boundary + '--';
    const send = () => jfetch('https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,createdTime', {
      method: 'POST',
      headers: { 'Content-Type': 'multipart/related; boundary=' + boundary },
      body: body
    });
    let res;
    try { res = await send(); }
    catch (e) {
      // المجلد المحفوظ ممكن يكون اتمسح من درايف — بنجيب/نعمل واحد تاني ونحاول مرة كمان
      if (e && e.status === 404) { setFolderCache(''); folderId = await ensureFolder(true); res = await send(); }
      else throw e;
    }
    // الدوران: آخر 15 بس — لو فشل، النسخة نفسها تفضل ناجحة
    let removed = 0;
    try {
      const list = await listBackups();
      const extra = list.slice(MAX);
      for (const f of extra) { try { await jfetch('https://www.googleapis.com/drive/v3/files/' + f.id, { method: 'DELETE' }); removed++; } catch (e) {} }
    } catch (e) { /* التنظيف مش جزء من نجاح النسخة */ }
    lastSyncAt = new Date().toISOString();
    noteOk(res && res.name);
    return { file: res, removed: removed, encoding: enc.encoding, bytes: enc.payload.length };
  }

  async function download(fileId) {
    await getToken(false);
    let r = await fetch('https://www.googleapis.com/drive/v3/files/' + fileId + '?alt=media', {
      headers: { Authorization: 'Bearer ' + token }
    });
    if (r.status === 401) {
      token = null; tokenExp = 0;
      await getToken(false);
      r = await fetch('https://www.googleapis.com/drive/v3/files/' + fileId + '?alt=media', {
        headers: { Authorization: 'Bearer ' + token }
      });
    }
    if (!r.ok) throw new Error('مش قادر أنزّل النسخة (' + r.status + ')');
    const text = await r.text();
    // الترميز اللي الملف اتعمل بيه مكتوب في وصفه. الوصف القديم مكنش فيه، فبنجرّب الاتنين
    // بدل ما نفترض gzip على طول (المتصفح اللي مفيهوش CompressionStream بيكتب JSON خام).
    const desc = String(await fileDescription(fileId) || '');
    const m = desc.match(/enc=([a-z+0-9]+)/i);
    const tries = m ? [m[1].toLowerCase()] : ['gzip+b64', 'json'];
    let lastErr = null;
    for (const encName of tries) {
      try { return await window.BackupCore.decodePayload(encName, text); }
      catch (e) { lastErr = e; }
    }
    throw lastErr || new Error('النسخة مش مقروءة');
  }

  // وصف الملف (فيه عدد السجلات ونوع الترميز)
  async function fileDescription(fileId) {
    try {
      await getToken(false);
      const r = await fetch('https://www.googleapis.com/drive/v3/files/' + fileId +
        '?fields=description&supportsAllDrives=true', { headers: { Authorization: 'Bearer ' + token } });
      if (!r.ok) return '';
      const j = await r.json();
      return j && j.description ? String(j.description) : '';
    } catch (e) { return ''; }
  }

  // عدد السجلات مكتوب في وصف الملف وقت الرفع
  function recsFromDesc(desc) {
    const m = String(desc || '').match(/(\d+)\s*سجل/);
    return m ? Number(m[1]) : null;
  }

  // محتوى النسخة بالتفصيل: عدد كل نوع سجل — عشان يتعرض قبل الاستعادة
  async function summaryOf(fileId) {
    const data = await download(fileId);
    const counts = {};
    let total = 0;
    (window.BackupCore.BACKUP_COLLS || []).forEach(function (c) {
      const n = ((data && data[c]) || []).length;
      counts[c] = n; total += n;
    });
    return { records: total, counts: counts };
  }

  // عدد السجلات اللي جوه نسخة على درايف (بيقرا الملف ويفك ضغطه)
  async function countRecords(fileId) {
    const data = await download(fileId);
    let n = 0;
    (window.BackupCore.BACKUP_COLLS || []).forEach(function (c) { n += ((data && data[c]) || []).length; });
    return n;
  }

  // ملفات النسخ القديمة: اسم ClinicBackup-*.txt بس (مش نسخ التطبيق الجديد)
  const OLD_RE = /^ClinicBackup-.*\.txt$/i;
  const NEW_RE = /^clinic-backup-/i;
  async function findOldBackups() {
    await getToken(false);
    const q = encodeURIComponent("trashed=false and mimeType != 'application/vnd.google-apps.folder'");
    const res = await jfetch('https://www.googleapis.com/drive/v3/files?q=' + q +
      '&orderBy=modifiedTime desc&fields=files(id,name,parents,modifiedTime,size,mimeType)&pageSize=200');
    const list = (res.files || []).filter(function (f) {
      const nm = String(f.name || '');
      return OLD_RE.test(nm) && !NEW_RE.test(nm);
    }).map(function (f) {
      return {
        id: f.id, name: f.name, modifiedAt: f.modifiedTime, bytes: Number(f.size || 0),
        inRoot: (f.parents || []).indexOf('root') >= 0
      };
    });
    // اللي في جذر درايف الأول
    list.sort(function (a, b) { return (b.inRoot ? 1 : 0) - (a.inRoot ? 1 : 0); });
    return list;
  }

  // قراءة نص أي ملف من درايف (بتجديد صامت لو التوكن وقع)
  async function readFileText(fileId) {
    await getToken(false);
    const go = function () {
      return fetch('https://www.googleapis.com/drive/v3/files/' + fileId + '?alt=media', {
        headers: { Authorization: 'Bearer ' + token }
      });
    };
    let r = await go();
    if (r.status === 401) { token = null; tokenExp = 0; await getToken(false); r = await go(); }
    if (!r.ok) throw new Error('مش قادر أقرا الملف (' + r.status + ')');
    return await r.text();
  }

  const DriveSync = {
    get configured() { return !!settings().driveClientId; },
    get linked() { return !!linked; },
    // «متصل» = ربط مرة واحدة، والتوكن بيتجدد لوحده قبل أي عملية
    get connected() { return this.configured && linked && !needsReconnect; },
    get needsReconnect() { return needsReconnect; },
    get hasLiveToken() { return !!token && Date.now() < tokenExp; },

    // تجديد استباقي قبل أي عملية
    // مفيش أي محاولة شبكة هنا: بنقول بس هل فيه توكن ساري دلوقتي
    async ensureFresh() {
      if (!this.configured || !linked) return false;
      return !!(token && Date.now() < tokenExp - 5 * 60 * 1000);
    },

    status() {
      if (!this.configured) {
        return { configured: false, connected: false, needsReconnect: false, label: 'مش متظبط', message: 'محتاج OAuth Client ID من Google Cloud بتاعك. لحد ما تحطه، النسخ الاحتياطي بيتحفظ في قاعدة البيانات السحابية.', lastOkAt: lastOkAt, lastOkName: lastOkName, lastErrAt: lastErrAt, lastErrMsg: lastErrMsg };
      }
      if (scopeStale) {
        return { configured: true, connected: false, needsReconnect: false, label: 'محتاج تجديد الربط', message: 'التطبيق بقى يقدر يشوف ملفات النسخ القديمة اللي في درايف، وده محتاج موافقة جديدة مرة واحدة. اضغط «ربط حساب جوجل» ووافق على القراءة من درايف.' };
      }
      if (needsReconnect) {
        return { configured: true, connected: false, needsReconnect: true, label: 'محتاج إعادة ربط',
          message: 'صلاحية جوجل خلصت (بتخلص كل ساعة). اضغط «إعادة ربط» مرة واحدة وهيعمل نسخة على طول — التطبيق مش بيفتح أي شاشة جوجل لوحده خلاص.',
          lastOkAt: lastOkAt, lastOkName: lastOkName, lastErrAt: lastErrAt, lastErrMsg: lastErrMsg };
      }
      if (!linked) {
        return { configured: true, connected: false, needsReconnect: false, label: 'مش متصل', message: 'الـ Client ID متسجل. اضغط «ربط حساب جوجل» ووافق على الوصول لملفات التطبيق بس — الموافقة مرة واحدة بس.' };
      }
      if (authFailed) {
        return { configured: true, connected: false, needsReconnect: true, label: 'محتاج إعادة ربط',
          message: 'صلاحية جوجل خلصت. اضغط «إعادة ربط» مرة واحدة وهيعمل نسخة على طول.',
          lastOkAt: lastOkAt, lastOkName: lastOkName, lastErrAt: lastErrAt, lastErrMsg: lastErrMsg };
      }
      return { configured: true, connected: true, needsReconnect: false, label: 'متصل',
        message: 'متصل بحساب جوجل والربط بيتجدد لوحده. النسخ بتتحفظ في مجلد "' + FOLDER_NAME + '" على درايفك (آخر ' + MAX + ' نسخة).',
        lastOkAt: lastOkAt, lastOkName: lastOkName, lastErrAt: lastErrAt, lastErrMsg: lastErrMsg };
    },

    async connect() {
      try {
        await getToken(true);   // موافقة واحدة بدوسة منه
        await this.backupNow();
        return { ok: true };
      } catch (e) {
        lastError = e.message;
        return { ok: false, error: e.message };
      }
    },

    async disconnect() {
      token = null; tokenExp = 0; needsReconnect = false; setLinked(false); setFolderCache('');
      return { ok: true };
    },

    async backupNow(opts) {
      const db = api();
      if (!db) throw new Error('التطبيق لسه بيحمّل');
      if (busy) return { skipped: 'busy' };
      busy = true;
      try {
        // لو الطلب جاي من زرار (لفتة من المستخدم) والتوكن مش موجود، بنجرّب نجيب موافقة بدل ما نفشل
        if (opts && opts.interactive) {
          try { await getToken(false); } catch (e) { await getToken(true); }
        }
        const snap = window.BackupCore.snapshotFromDB(db);
        if (!snap.records) return { skipped: 'empty' };
        const r = await upload(snap, { records: snap.records });
        return r;
      } catch (e) {
        lastError = e.message || String(e);
        noteErr(lastError, /AUTH|ربط|401/i.test(lastError));
        throw e;
      } finally { busy = false; }
    },

    async listBackups() { return await listBackups(); },
    // الصلاحية بتخلص كل ساعة، وتجديدها لازم دوسة منه — الزرار هو اللي بينده هنا
    async ensureToken(interactive) {
      try { await getToken(false); return true; }
      catch (e) { if (!interactive) throw e; await getToken(true); return true; }
    },
    async summaryOf(fileId) { return await summaryOf(fileId); },
    async recordsOf(fileId) { return await countRecords(fileId); },
    // أحدث نسخ بس، وكل واحدة بحجمها وعدد سجلاتها
    async listBrief(max) {
      const list = await listBackups();
      const top = list.slice(0, max || 3);
      const out = [];
      for (const b of top) {
        let recs = null;
        try { recs = await countRecords(b.id); } catch (e) { recs = null; }
        out.push({ id: b.id, name: b.name, createdAt: b.createdAt, bytes: b.bytes,
          kb: Math.max(1, Math.round((b.bytes || 0) / 1024)), records: recs });
      }
      return out;
    },
    async listOldBackups() { return await findOldBackups(); },
    async readText(fileId) { return await readFileText(fileId); },

    async restore(fileId) {
      if (window.BackupCore && window.BackupCore.RESTORE_DISABLED) throw new Error(window.BackupCore.RESTORE_DISABLED_MSG);
      const data = await download(fileId);
      if (!window.Cloud || !Cloud.online) {
        // استرجاع على الجهاز بس والسحابة مش متصلة: السحابة هتكتب فوقه مع أول مزامنة،
        // فالاسترجاع يضيع من غير ما حد يعرف. بنرفض ونقول السبب بدل ما نوهمه إنه رجع.
        throw new Error('الاسترجاع محتاج النت — السحابة لازم تكون متصلة عشان اللي هترجعه ما يتمسحش مع أول مزامنة');
      }
      return await Cloud.applySnapshot(data);
    },

    async maybeAuto(db, isAdmin) {
      if (!isAdmin) return { skipped: 'not-admin' };
      if (!linked) return { skipped: 'drive-not-connected', needsReconnect: false };
      // مفيش توكن ساري؟ مش بنفتح أي شاشة جوجل لوحدنا — بنقول له يربط بدوسة
      if (!(token && Date.now() < tokenExp - 60000)) {
        needsReconnect = true;
        return { skipped: 'token-needed', needsReconnect: true };
      }
      try {
        let list;
        try { list = await listBackups(); }
        catch (e) { await wait(1200); list = await listBackups(); }
        // بنتجاهل أي نسخة فاضية أو عدد سجلاتها مش معروف
        const usable = list.filter(function (b) { const r = recsFromDesc(b.description); return r !== null && r > 0; });
        const newest = usable.length ? Date.parse(usable[0].createdAt) : 0;
        if (newest && (Date.now() - newest) < EVERY_MS) { lastSyncAt = new Date(newest).toISOString(); return { skipped: 'recent', newest: lastSyncAt }; }
        const r = await this.backupNow();
        return { created: r };
      } catch (e) {
        lastError = e.message || String(e);
        noteErr(lastError, /AUTH|ربط|401/i.test(lastError));
        return { error: lastError };
      }
    },
    get lastOkAt() { return lastOkAt; },
    get lastOkName() { return lastOkName; },
    get lastErrMsg() { return lastErrMsg; },
    get lastErrAt() { return lastErrAt; },

    get lastError() { return lastError; },
    get lastSyncAt() { return lastSyncAt || lastOkAt; }
  };


  window.DriveSync = DriveSync;
})();
