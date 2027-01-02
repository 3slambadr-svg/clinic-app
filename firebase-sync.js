/* ==========================================================================
   Firebase: مزامنة لحظية بين الأجهزة + دخول بالإيميل وكلمة السر
   بيشتغل بس لما window.FIREBASE_CONFIG يكون متظبط. لو مش متظبط، التطبيق
   بيفضل شغال محلي زي ما هو (localStorage) من غير أي فرق.
   ========================================================================== */
(function () {
  'use strict';
  const CFG = window.FIREBASE_CONFIG;
  const ENABLED = !!(CFG && CFG.apiKey && CFG.projectId && CFG.appId);
  const SDK = 'https://www.gstatic.com/firebasejs/10.12.5/';
  // شجرة العيادة الجديدة. 'main' كانت شجرة نسخة قديمة فيها بيانات مش بتاعتنا،
  // فسبناها زي ما هي ومنكتبش فيها حاجة — كل شغلنا بقى تحت clinics/main2.
  const CLINIC_ID = 'main2';
  const COLLS = ['services', 'drugs', 'patients', 'bookings', 'visits', 'payments', 'expenses', 'prescriptions', 'followups', 'discounts', 'users', 'stores', 'supplies', 'storePays'];
  // المجموعات اللي فيها فلوس. عضو من غير صلاحية «الحسابات» ما بيطلبهاش من السحابة خالص —
  // مش بس مش بيعرضها: مابتنزلش على جهازه أصلاً. القواعد بترفضها له، فطلبها بيولّد خطأ من غير فايدة.
  const MONEY_COLLS = ['payments', 'expenses', 'discounts', 'visits'];
  // المجموعات اللي ليها نسخة بلا فلوس. اللي مالوش «الحسابات» بيقرا النسخة دي بدل
  // الأصل — نفس أسماء التطبيق بالحرف (BOOKING_BRIEF / SERVICE_BRIEF / DRUG_BRIEF).
  // الحاجة دي مش تجميل: مستند الحجز فيه `price` و`items[].price`، ومستند الخدمة
  // والدوا فيهم `price`، وفايرستور مابيقدرش يخفي حقل من مستند — فالحل مستند تاني.
  const BRIEF_OF = { bookings: 'bookingBrief', services: 'serviceBrief', drugs: 'drugBrief' };
  // آخر قيمة شافها الجهاز لمفتاح الترحيل من السيرفر (١/١) — عشان الفتحة اللي قبل
  // ما تيجي السحابة ماترحّلش بساعة الجهاز.
  const ROLL_SRV_KEY = 'clinic_roll_srv';
  let activeColls = COLLS.slice();
  // هل الحساب ده بيشوف فلوس؟ بيتحدد في `startSync` وبيتقرا في `refresh` كمان —
  // عشان التحديث اليدوي مايسحبش المجموعة الأصلية بدل النسخة بلا فلوس.
  let moneyAllowed = true;

  let app = null, auth = null, store = null, booted = false;
  let online = false, unsubs = [], authUser = null, lastError = '';
  // عدّاد القراءات للأدمن بس (المراجع ١/١ ٦:٠٥ ص): الكتابة على مستند العيادة مرفوضة
  // للمساعد، وكل محاولة كانت بتطلع permission-denied كل دقيقة.
  let isAdminFlag = false;
  // أي مجموعة وصلت من السحابة مرة واحدة على الأقل — عشان الشاشة تعرف الفرق بين
  // «مفيش دفعات» و«الدفعات لسه ما نزلتش»
  const loadedColls = {};
  // المجموعات اللي وصل أول snapshot بتاعها في الجلسة دي (لعدّاد القراءات)
  const readSeen = {};

  function loadScript(src) {
    return new Promise((resolve, reject) => {
      if (document.querySelector('script[src="' + src + '"]')) return resolve();
      const s = document.createElement('script');
      s.src = src; s.async = true;
      s.onload = resolve;
      s.onerror = () => reject(new Error('مش قادر أحمّل Firebase من النت'));
      document.head.appendChild(s);
    });
  }

  async function boot() {
    if (!ENABLED) return false;
    if (booted) return true;
    await loadScript(SDK + 'firebase-app-compat.js');
    await loadScript(SDK + 'firebase-auth-compat.js');
    await loadScript(SDK + 'firebase-firestore-compat.js');
    app = firebase.initializeApp(CFG);
    auth = firebase.auth();
    auth.setPersistence(firebase.auth.Auth.Persistence.LOCAL).catch(() => {});
    store = firebase.firestore();
    try { await store.enablePersistence({ synchronizeTabs: true }); } catch (e) { /* multi-tab أو متصفح قديم */ }
    booted = true;
    return true;
  }

  const clinicDoc = () => store.collection('clinics').doc(CLINIC_ID);
  const userDoc = (uid) => clinicDoc().collection('users').doc(uid);

  /* ---------------- auth ---------------- */
  function onAuth(cb) {
    if (!ENABLED) return;
    boot().then(() => {
      auth.onAuthStateChanged((u) => {
        authUser = u;
        if (cb) cb(u);
      });
    }).catch((e) => { lastError = e.message; if (cb) cb(null, e); });
  }

  async function signIn(email, pass) {
    await boot();
    return auth.signInWithEmailAndPassword(email, pass);
  }

  async function signUp(email, pass) {
    await boot();
    return auth.createUserWithEmailAndPassword(email, pass);
  }

  // **مسح كاش Firestore نفسه** (المراجع ١/١ ٥:٢٧ ص): `signOut` لوحده بيسيب
  // `enablePersistence` شغال، فبيانات العيادة تفضل على الجهاز بعد الخروج.
  async function clearLocalPersistence() {
    // مفيش `terminate`: الـstore بيفضل شغال للدخول اللي بعده في نفس الصفحة.
    // `clearPersistence` لازم يتنادى بعد ما الاشتراكات تتشال (بيحصل في signOutUser).
    try { if (store) await store.clearPersistence(); } catch (e) { lastError = e.message; }
  }

  /**
   * **شيل الهاش القديم من مستندات المستخدمين** (المراجع ١/١ ٥:٢٧ ص): `salt`/`hash`
   * كانوا بيتخزنوا في السحابة، واللي يقرا المستند يقدر يجرّب يكسره. الحساب بقى في
   * Firebase Auth، والحقلين مالهم لزوم. `deleteField` بيمسحهم نهائيًا.
   */
  async function scrubLegacyHashes(uid) {
    await boot();
    if (!authUser) return 0;
    // **مستند واحد بس** (المراجع ١/١ ٥:٢٩ ص): المسح بقى لحظة دخول صاحب المستند نفسه
    // (أو لحظة تفعيل الأدمن له)، مش سكان عام — عشان محدش يتقفل برّه العيادة وهي شغالة.
    const snap = uid
      ? { docs: [await clinicDoc().collection('users').doc(uid).get()] }
      : await clinicDoc().collection('users').get();
    let n = 0;
    for (const d of snap.docs) {
      if (!d || !d.exists) continue;
      const v = d.data() || {};
      if (!('salt' in v) && !('hash' in v)) continue;
      try {
        await d.ref.update({ salt: firebase.firestore.FieldValue.delete(), hash: firebase.firestore.FieldValue.delete() });
        n++;
      } catch (e) { lastError = e.message; }
    }
    return n;
  }

  async function signOutUser() {
    if (!auth) return;
    unsubs.forEach((f) => { try { f(); } catch (e) {} });
    unsubs = []; online = false;
    await auth.signOut();
  }

  async function resetPassword(email) {
    await boot();
    return auth.sendPasswordResetEmail(email);
  }

  /* ---------------- clinic + membership ---------------- */
  /* ---------------- الترحيل من السيرفر (١/١) ---------------- */
  /**
   * `settings.rolloverOnServer` من مستند العيادة — نفس قراية التطبيق بالحرف:
   * جوه `settings` الأول، ولو مش موجودة على المستوى الأول. أي حاجة غير `true`
   * بوليان = مقفول (النص `'true'` مايتعدّاش).
   *
   * ليه دالة لوحدها: عشان تتقاس بتست من غير فايربيز، وعشان القراية تبقى في مكان واحد.
   */
  function clinicFlagFrom(d) {
    if (!d || typeof d !== 'object') return false;
    const s = (d.settings && typeof d.settings === 'object') ? d.settings : {};
    return s.rolloverOnServer === true || d.rolloverOnServer === true;
  }

  async function clinicExists() {
    const snap = await clinicDoc().get();
    return snap.exists;
  }

  async function createClinic(info) {
    await clinicDoc().set(Object.assign({
      name: (info && info.name) || 'عيادة',
      subtitle: 'عيادة أسنان',
      address: '',
      phone: '',
      hours: '',
      ownerUid: authUser.uid,
      createdAt: firebase.firestore.FieldValue.serverTimestamp()
    }, (info && info.fields) || {}));
  }

  async function createAdminDoc(name, email) {
    await userDoc(authUser.uid).set({
      name: name || '', email: (email || '').toLowerCase(), role: 'admin',
      perms: {}, active: true, createdAt: firebase.firestore.FieldValue.serverTimestamp()
    });
  }

  /**
   * **علامة «عمل باسورد جديد» مع الحساب** (`pwdv2: true` في مستند المستخدم، الدكتور
   * ١/١ ٥:٣٧ ص). نفس الحقل اللي التطبيق بيقراه وبيكتبه، فالحالتين مايطلبوش الباسورد
   * تاني بعد ما يتغيّر من أي مكان. القواعد بتسمح للأدمن أو صاحب العيادة بس — المساعد
   * لو رُفضت كتابته، العلامة بتفضل على جهازه والويب بيقرا اللي في المستند.
   */
  async function markPwdChanged(uid) {
    await boot();
    const id = uid || (authUser && authUser.uid);
    if (!id) return false;
    await userDoc(id).update({ pwdv2: true });
    return true;
  }

  async function createPendingAssistant(name, email) {
    await userDoc(authUser.uid).set({
      name: name || '', email: (email || '').toLowerCase(), role: 'assistant',
      perms: {}, active: false, createdAt: firebase.firestore.FieldValue.serverTimestamp()
    });
  }

  /* ---- علامة عامة: العيادة اتعملت ولا لسه (مقروءة لأي حد، وبيكتبها المدير بس) ---- */
  const claimDoc = () => store.collection('clinics_public').doc(CLINIC_ID);
  async function clinicClaimed() {
    await boot();
    const snap = await claimDoc().get();
    return !!snap.exists;
  }
  async function markClinicClaimed() {
    await boot();
    await claimDoc().set({ claimed: true, at: firebase.firestore.FieldValue.serverTimestamp() }, { merge: true });
  }

  async function myDoc() {
    if (!authUser) return null;
    const snap = await userDoc(authUser.uid).get();
    return snap.exists ? Object.assign({ id: snap.id }, snap.data()) : null;
  }

  /* ---------------- realtime sync ---------------- */
  // فحص حقيقي للاتصال بالسحابة: بنقرا مستند صغير من السيرفر.
  // لو رجع permission-denied يبقى الاتصال شغال بس القواعد رافضة — مش «مفيش نت».
  async function probe() {
    if (!booted) { try { await boot(); } catch (e) { lastError = (e && e.message) || String(e); return false; } }
    try {
      try { await store.enableNetwork(); } catch (e) { fail(e, 'enableNetwork'); }
      await clinicDoc().get({ source: 'server' });
      online = true;
      return true;
    } catch (e) {
      lastError = (e && (e.code || e.message)) || String(e);
      return false;
    }
  }

  /**
   * مصدر القراية لمجموعة: النسخة بلا فلوس لو الحساب مالوش «الحسابات».
   *
   * الكتابة مابتتأثرش — بتروح للمجموعة الأصلية زي ما هي (‏`write`/`patch`
   * بياخدوا الاسم من التطبيق، والنسخ بتتكتب لوحدها مع كل كتابة من `briefPut`).
   * الدالة خالصة عشان تتقاس بتست من غير فايربيز.
   */
  function readSourceFor(coll, money) {
    return (!money && BRIEF_OF[coll]) ? BRIEF_OF[coll] : coll;
  }

  let syncArgs = null;
  let visWired = false;
  function stopSync() {
    unsubs.forEach(function (f) { try { f(); } catch (e) {} });
    unsubs = [];
  }
  /**
   * **الاشتراك للتاب الظاهر بس.** تبويب مخفي بيقفل الاشتراكات، وأول ما يرجع
   * بيفتحها. كل فتحة = قراية لكل مستند في النتيجة (٦٤١ على المجموعات الكاملة).
   */
  function wireVisibility() {
    if (visWired) return;
    visWired = true;
    document.addEventListener('visibilitychange', function () {
      if (!syncArgs) return;
      if (document.visibilityState === 'hidden') stopSync();
      else startSync(syncArgs.db, syncArgs.render, syncArgs.opts);
    });
  }
  function startSync(db, render, opts) {
    syncArgs = { db: db, render: render, opts: opts };
    wireVisibility();
    // opts.money = هل الحساب عنده صلاحية «الحسابات»؟ لو لأ، مجموعات الفلوس ما تتطلبش.
    const money = !(opts && opts.money === false);
    activeColls = money ? COLLS.slice() : COLLS.filter(function (c) { return MONEY_COLLS.indexOf(c) < 0; });
    moneyAllowed = money;
    // **`users` للأدمن بس** (وكيل القواعد ١/١ ٥:١٨ ص): قواعد `users` بقت للأدمن وصاحب
    // المستند، والمساعد كان بيعمل onSnapshot على المجموعة كلها فياخد permission-denied
    // و`db.users` تفضل فاضية عنده. الدخول نفسه مش بيتأثر — المستند بيتقرا لوحده.
    const admin = !!(opts && opts.admin === true);
    isAdminFlag = admin;
    if (!admin) activeColls = activeColls.filter(function (c) { return c !== 'users'; });
    return new Promise(function (resolve) {
      unsubs.forEach(function (f) { try { f(); } catch (e) {} });
      unsubs = [];
      let first = 0;
      const total = activeColls.length + 1;
      const done = function () { first++; if (first >= total) { online = true; resolve(true); } };

      // لو واحد من الاشتراكات ما ردّش خالص، منقعدش نقول «مفيش نت» للأبد:
      // بعد ١٠ ثواني بنفتح الكتابة ونخلي المحاولة هي اللي تحكم.
      setTimeout(function () {
        if (online) return;
        online = true;
        try { resolve(true); } catch (e) {}
      }, 10000);

      unsubs.push(clinicDoc().onSnapshot(function (snap) {
        if (snap.exists) {
          const d = snap.data();
          // إعداد الـworker (تنبيه فوري بعد كل كتابة). الحقول بيكتبها وكيل البوت،
          // والقواعد بتسمح بقراءة مستند العيادة لأي حساب مسجّل — زي اسم العيادة.
          // مابنحطهم في `db.clinic`: الحقول دي بتترجع للسحابة في `pushAll`،
          // والمفتاح ممنوع يخرج من مكانه.
          if (d.wkUrl) workerCfg = { url: String(d.wkUrl), key: String(d.wkKey || '') };
          db.clinic = {
            name: d.name || db.clinic.name,
            subtitle: d.subtitle || db.clinic.subtitle,
            address: d.address || '',
            phone: d.phone || '',
            hours: d.hours || '',
            expenseCats: Array.isArray(d.expenseCats) ? d.expenseCats : (db.clinic.expenseCats || [])
          };
          // عدد أيام التأخير بقى في مستند العيادة عشان التطبيق يشوفه — لو مش موجود بنسيب قيمة المتصفح زي ما هي
          const od = Number(d.overdueDays);
          if (od > 0) db.settings.overdueDays = od;
          // **الترحيل من السيرفر** (١/١): لو المفتاح مفتوح، المتصفح مابيرحّلش خالص —
          // السكريبت هو اللي بينقل مرة في اليوم بساعة السيرفر. وبنحفظه على الجهاز
          // عشان أول فتحة قبل ما تيجي الـsnapshot مايرحّلش بساعة الجهاز الغلط.
          const onServer = clinicFlagFrom(d);
          db.clinic.rolloverOnServer = onServer;
          try { localStorage.setItem(ROLL_SRV_KEY, onServer ? '1' : '0'); } catch (e) {}
        }
        done(); render();
      }, function (err) { lastError = err.message; done(); }));

      activeColls.forEach(function (c) {
        // **القراية من النسخة بلا فلوس** لو الحساب مالوش «الحسابات» (١/١).
        // كان بيقرا `bookings` كامل — وفيه `price` و`items[].price` — فينزل الأسعار
        // على جهاز المساعد وهو مش شايفها. دلوقتي بينزل نفس أسماء الحقول اللي
        // الشاشات بتقراها، من غير الأسعار. والكتابة لسه على المجموعة الأصلية.
        const src = readSourceFor(c, money);
        unsubs.push(clinicDoc().collection(src).onSnapshot(function (snap) {
          loadedColls[c] = true;
          const cloud = snap.docs.map(function (d) {
            const v = d.data();
            v.id = d.id;
            return v;
          }).filter(function (v) {
            // المستند الممسوح ناعمًا مابيتعرضش.
            return v.deleted !== true;
          });
          // **عدّاد القراءات**: أول snapshot = كل مستندات المجموعة، وبعده = اللي اتغيّر بس.
          try {
            const first = !readSeen[c];
            readSeen[c] = true;
            noteReads(c, first ? snap.docs.length : snap.docChanges().length, first);
          } catch (e) {}
          // بنحط السحابة، وبعدها بنرجّع أي سجل محلي لسه بيتكتب (مش موجود في الـ snapshot)
          const byId = {};
          // الحذف اللي لسه ما وصلش السحابة: منرجّعش السجل من السحابة كأنه موجود
          const OB = window.ClinicOutbox;
          cloud.forEach(function (d) {
            if (OB && OB.isRemove(c, d.id)) return;
            byId[d.id] = d;
          });
          // وبعدين بنرجّع أي سجل محلي لسه بيتكتب أو لسه في صندوق الصادر
          (db[c] || []).forEach(function (d) {
            if (!d || !d.id || byId[d.id]) return;
            if (pendHas(c, d.id) || (OB && OB.has(c, d.id))) byId[d.id] = d;
          });
          db[c] = Object.keys(byId).map(function (k) { return byId[k]; });
          done(); render();
        }, function (err) { lastError = err.message; done(); }));
      });
    });
  }

  // قراءة مستند من السيرفر (مش من الكاش): بنستخدمها نتأكد إن كتابة وصلت فعلًا
  async function readDoc(coll, id) {
    if (!booted) { try { await boot(); } catch (e) { return { ok: false, error: (e && e.message) || String(e) }; } }
    try {
      const snap = await clinicDoc().collection(coll).doc(id).get({ source: 'server' });
      return { ok: true, doc: snap.exists ? Object.assign({ id: snap.id }, snap.data()) : null };
    } catch (e) {
      lastError = (e && (e.code || e.message)) || String(e);
      return { ok: false, error: lastError };
    }
  }

  /* ---------------- writes ---------------- */
  // كل كتابة محلية لسه ما اتأكدتش من السحابة بنحتفظ بها هنا، عشان أي snapshot جاي
  // ما يمسحهاش من الذاكرة قبل ما تتسجل. ولو السحابة رفضت، بنبلّغ المستخدم.
  const pending = {};
  let onWriteError = null;
  function pendKey(coll, id) { return coll + ':' + id; }
  function pendAdd(coll, id) { pending[pendKey(coll, id)] = Date.now(); }
  function pendDone(coll, id) { delete pending[pendKey(coll, id)]; }
  function pendHas(coll, id) { return !!pending[pendKey(coll, id)]; }
  // طابور إعادة محاولة: أي كتابة السحابة رفضتها بتفضل في الطابور وبتتحاول تاني لوحدها
  const retryQ = [];
  let retryTimer = null;
  // سقف المحاولات، وأخطاء معناها «مش هتنجح مهما حاولت» — الاتنين بيمنعوا طابور
  // بيعيد للأبد على كتابة مرفوضة، وهي حاجة بتاكل حصة فايربيز ومحدش بيلاحظها.
  const RETRY_MAX = 8;
  const TERMINAL_CODES = ['permission-denied', 'invalid-argument', 'failed-precondition', 'not-found'];
  const droppedWrites = [];
  function noteDropped(item, e, why) {
    droppedWrites.push({
      coll: item.coll, id: item.id, tries: item.tries || 0,
      code: (e && e.code) || '', why: why, at: new Date().toISOString()
    });
    while (droppedWrites.length > 20) droppedWrites.shift();
  }
  function scheduleRetry() {
    if (retryTimer) return;
    retryTimer = setTimeout(function () {
      retryTimer = null;
      if (!online || !retryQ.length) return;
      const item = retryQ[0];
      clinicDoc().collection(item.coll).doc(item.id).set(clean(item.data), { merge: true })
        .then(function () { retryQ.shift(); pendDone(item.coll, item.id); if (retryQ.length) scheduleRetry(); })
        .catch(function (e) {
          item.tries = (item.tries || 0) + 1;
          const code = (e && e.code) || '';
          const name = item.coll + '/' + item.id;
          if (TERMINAL_CODES.indexOf(code) >= 0 || item.tries >= RETRY_MAX) {
            retryQ.shift();
            noteDropped(item, e, TERMINAL_CODES.indexOf(code) >= 0 ? 'terminal' : 'cap');
            lastError = 'اتسابت كتابة بعد ' + item.tries + ' محاولة (' + (code || 'خطأ') + ') — ' + name;
            if (typeof onWriteError === 'function') { try { onWriteError(lastError); } catch (err) {} }
          } else {
            lastError = 'إعادة محاولة ' + item.tries + '/' + RETRY_MAX + ' — ' + name;
          }
          scheduleRetry();
        });
    }, 15000);
  }
  function fail(e, coll, id, data) {
    lastError = (e && (e.code || e.message)) || String(e);
    if (coll) lastError += ' — ' + coll + (id ? '/' + id : '');
    if (coll && id) {
      retryQ.push({ coll: coll, id: id, data: data });
      scheduleRetry();
    }
    if (typeof onWriteError === 'function') {
      try { onWriteError(lastError); } catch (err) {}
    }
  }
  function setWriteErrorHandler(fn) { onWriteError = fn; }
  /** المجموعات اللي تنبيهها بيمشي على مسار الدفع (worker + سقّاطة). */
  const ALERT_COLLS = ['bookings', 'payments', 'patients', 'discounts', 'followups'];

  /** إعداد الـworker — بيتقرا من مستند العيادة، ومابيتحفظش في أي مكان. */
  let workerCfg = null;

  /**
   * **تنبيه فوري بعد الكتابة** — نفس مسار التطبيق: POST `{text, mark}` بهيدر
   * `x-clinic-key`، والـworker يبعت تلجرام وبعدها **هو** اللي بيعلّم `notified:true`.
   *
   * ليه ده شرط قبل ما الدورة تبقى كل ١٥ دقيقة: من غيره أي كتابة من الصفحة
   * بتستنى الدورة (لحد ١٥ دقيقة). الفشل هنا مالوش أي أثر على الحفظ — السقّاطة
   * في السكريبت بتلقط المستند لأنه لسه `notified:false`.
   */
  function postAlert(coll, id, data) {
    try {
      if (!workerCfg || !workerCfg.url) return;
      if (ALERT_COLLS.indexOf(coll) < 0) return;
      const text = alertText_(coll, data);
      if (!text) return;
      fetch(workerCfg.url, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'x-clinic-key': workerCfg.key },
        body: JSON.stringify({ text: text, mark: { coll: coll, id: id } })
      }).catch(function () {});
    } catch (e) {}
  }

  /** نص التنبيه — بلا اسم مريض ولا مبلغ في الإشعار نفسه؛ تلجرام جروب خاص بالدكتور. */
  function alertText_(coll, data) {
    const d = data || {};
    const esc = function (v) { return String(v == null ? '' : v); };
    if (coll === 'bookings') {
      return 'حجز جديد — ' + esc(d.patientName) + (d.serviceName ? ' — ' + esc(d.serviceName) : '') +
        (d.date ? ' — ' + esc(d.date) : '') + (d.time ? ' ' + esc(d.time) : '');
    }
    if (coll === 'payments') {
      return 'دفعة — ' + esc(d.amount) + (d.method ? ' — ' + esc(d.method) : '') + (d.date ? ' — ' + esc(d.date) : '');
    }
    if (coll === 'patients') return 'ملف مريض اتعدّل — ' + esc(d.name);
    if (coll === 'discounts') return 'خصم — ' + esc(d.amount);
    if (coll === 'followups') return 'متابعة — ' + esc(d.patientName) + (d.date ? ' — ' + esc(d.date) : '');
    return '';
  }
  function clean(obj) {
    const o = Object.assign({}, obj);
    delete o.id;
    Object.keys(o).forEach(function (k) { if (o[k] === undefined) delete o[k]; });
    return o;
  }
  /**
   * ختم التعديل. **كل كتابة من الصفحة بتحط `updatedAt`** — التطبيق بيعتمد عليه
   * في المزامنة التفاضلية (`whereGreaterThan("updatedAt", lastSync)`)، ومستند
   * اتكتب من غير الختم ده مش هيوصل للتليفون أبدًا.
   */
  function stamped(data, coll) {
    const o = Object.assign({}, data);
    o.updatedAt = new Date().toISOString();
    // **`notified:false` على الأحداث اللي بتنبّه.** الـworker بيبعت ويعلّم `true`.
    // لو النداء فشل (نت مقطوع، الـworker واقع)، السقّاطة في السكريبت بتلقط
    // المستند لأنه لسه `false`. المستند اللي مالوش الحقل ده مابيرجعش في استعلام
    // السقّاطة — وده المقصود: السجلات القديمة مابتفلّقش تلجرام عند أول تشغيل.
    if (ALERT_COLLS.indexOf(coll) >= 0) o.notified = false;
    return o;
  }
  function write(coll, id, data) {
    if (!online) return Promise.resolve(false);
    pendAdd(coll, id);
    return clinicDoc().collection(coll).doc(id).set(clean(stamped(data, coll)), { merge: true })
      .then(function () { pendDone(coll, id); postAlert(coll, id, data); return true; })
      .catch(function (e) { fail(e, coll, id, data); return false; });
  }
  function patch(coll, id, data) {
    if (!online) return Promise.resolve(false);
    pendAdd(coll, id);
    return clinicDoc().collection(coll).doc(id).set(clean(stamped(data, coll)), { merge: true })
      .then(function () { pendDone(coll, id); postAlert(coll, id, data); return true; })
      .catch(function (e) { fail(e, coll, id, data); return false; });
  }
  /**
   * **حذف ناعم.** المستند مابيتشالش، بيتعلّم `deleted:true` + `updatedAt`.
   *
   * المزامنة التفاضلية بتبعت اللي اتغيّر بس؛ المستند الممسوح نهائيًا مابيبعتش
   * أي حاجة، فالصف بيفضل على التليفون للأبد. الختم هو اللي بيوصّل خبر المسح.
   */
  function tombstone(coll, id) {
    return clinicDoc().collection(coll).doc(id)
      .set({ deleted: true, updatedAt: new Date().toISOString() }, { merge: true });
  }
  function remove(coll, id) {
    if (!online) return Promise.resolve(false);
    return tombstone(coll, id)
      .then(function () { return true; })
      .catch(function (e) { fail(e); return false; });
  }
  // نسخة بترجّع نتيجة، عشان نتأكد إن الحذف وصل للسحابة فعلًا
  function removeAsync(coll, id) {
    if (!online) return Promise.resolve(false);
    return tombstone(coll, id)
      .then(function () { return true; })
      .catch(function (e) { lastError = e.message; return false; });
  }
  /**
   * **عدّاد القراءات** (المراجع ١/١ ٦:٠٠ ص): كل مستند بيوصل من فايربيج بيتحسب هنا —
   * وده بالظبط اللي فايربيج بتحاسبه (قراءة لكل مستند، مش لكل طلب). الأرقام بتتجمّع في
   * الذاكرة وبتتكتب كل دقيقة في مستند العيادة (`reads_<التاريخ>`)، فيبقى عندنا رقم من
   * الجهاز نفسه بدل التخمين. الكتابة على مستند العيادة = صلاحية الأدمن، ومفيش مجموعة
   * جديدة (القواعد مابتسمحش بمجموعة جديدة من غير نشر).
   */
  const readStats = { day: '', byColl: {}, opens: 0, syncs: 0, flushes: 0 };
  function todayKey() {
    const d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }
  function noteReads(coll, n, firstSnapshot) {
    if (!n) return;
    const day = todayKey();
    if (readStats.day !== day) { readStats.day = day; readStats.byColl = {}; readStats.opens = 0; readStats.syncs = 0; readStats.flushes = 0; }
    readStats.byColl[coll] = (readStats.byColl[coll] || 0) + n;
    if (firstSnapshot) readStats.syncs++;
  }
  function flushReadStats() {
    // **للأدمن بس.** المساعد مايابعتش أي حاجة — مش كتابة مرفوضة كل شوية.
    if (!online || !authUser || !isAdminFlag) return;
    const day = todayKey();
    if (readStats.day !== day) { readStats.day = day; readStats.byColl = {}; readStats.opens = 0; readStats.syncs = 0; readStats.flushes = 0; }
    const total = Object.keys(readStats.byColl).reduce(function (t, k) { return t + readStats.byColl[k]; }, 0);
    if (!total && !readStats.opens) return;
    const body = { ['reads_' + day]: firebase.firestore.FieldValue.increment(total) };
    // التفصيل لكل مجموعة، عشان نعرف مين اللي بياكل القراءات
    Object.keys(readStats.byColl).forEach(function (c) {
      body['reads_' + day + '_' + c] = firebase.firestore.FieldValue.increment(readStats.byColl[c]);
    });
    body['syncs_' + day] = firebase.firestore.FieldValue.increment(readStats.syncs);
    body['opens_' + day] = firebase.firestore.FieldValue.increment(readStats.opens);
    readStats.byColl = {}; readStats.syncs = 0; readStats.opens = 0; readStats.flushes++;
    // **فشل العدّاد مايتكتبش في «آخر خطأ»** اللي الدكتور بيشوفه: ده تشخيص داخلي،
    // ولو فشل مايغطّيش على خطأ حقيقي.
    clinicDoc().set(body, { merge: true }).catch(function () {});
  }

  function writeClinic(patchObj) {
    if (!online) return;
    clinicDoc().set(patchObj, { merge: true }).catch(function (e) { lastError = e.message; });
  }

  /* ---------------- نقل البيانات المحلية للسحابة ---------------- */
  async function pushAll(db, opts) {
    const batch = store.batch();
    COLLS.forEach(function (c) {
      (db[c] || []).forEach(function (item) {
        if (!item.id) return;
        if (item.deleted === true) return;   // الممسوح ناعمًا مايترجعش للسحابة
        batch.set(clinicDoc().collection(c).doc(item.id), clean(item), { merge: true });
      });
    });
    if (!(opts && opts.skipClinic)) {
      batch.set(clinicDoc(), {
        name: db.clinic.name, subtitle: db.clinic.subtitle, address: db.clinic.address,
        phone: db.clinic.phone, hours: db.clinic.hours,
        expenseCats: db.clinic.expenseCats || []
      }, { merge: true });
    }
    await batch.commit();
  }

  async function cloudIsEmpty() {
    const names = ['patients', 'bookings', 'visits', 'payments', 'expenses'];
    for (let i = 0; i < names.length; i++) {
      const s = await clinicDoc().collection(names[i]).limit(1).get();
      if (!s.empty) return false;
    }
    return true;
  }


  /* ---------------- حضور المساعدين ---------------- */
  // مستند صغير لكل حساب: {online, at} — بيتكتب مرة في الدقيقة والتطبيق مفتوح بس،
  // ولما التاب يتقفل أو يخفى بيتكتب offline على طول.
  let presenceTimer = null, presenceUnsub = null, presenceStarted = false, readStatsTimer = null;
  function presenceDoc(uid) { return clinicDoc().collection('presence').doc(uid); }
  /** النسخة الشغالة من العلامة اللي app.js بيحطها — نص فاضي لو مش موجودة. */
  function appVersionTag() {
    try {
      const m = document.querySelector('meta[name="app-version"]');
      return m ? String(m.getAttribute('content') || '') : '';
    } catch (e) { return ''; }
  }

  function presenceBeat(profile, visible) {
    if (!ENABLED || !authUser) return;
    try {
      presenceDoc(authUser.uid).set({
        uid: authUser.uid,
        name: (profile && profile.name) || '',
        email: authUser.email || '',
        online: !!visible,
        // **النسخة الشغالة على الجهاز ده** (١/١): العلامة اللي app.js بيحطها في
        // `<meta name="app-version">`. بيها نعرف بالرقم مين لسه على نسخة قديمة،
        // بدل ما نخمّن من وقت النشر. مابتأثرش على أي حاجة تانية.
        ver: appVersionTag(),
        at: firebase.firestore.FieldValue.serverTimestamp()
      }, { merge: true }).catch(function (e) { lastError = e.message; });
    } catch (e) { lastError = e.message; }
  }
  function startPresence(profile) {
    if (!ENABLED || presenceStarted) return;
    boot().then(function () {
      if (!authUser) return;
      presenceStarted = true;
      presenceBeat(profile, document.visibilityState === 'visible');
      // فتحة جديدة + بدء كتابة العدّاد كل دقيقة (واحدة في اليوم لكل جهاز).
      readStats.opens++;
      clearInterval(readStatsTimer);
      // **كل ١٠ دقايق، مش كل دقيقة**: كل كتابة بتنبّه اشتراك مستند العيادة عند كل جهاز
      // = قراءة إضافية لكل جهاز. بنقيس الحصة ومش عايزين ناكلها.
      readStatsTimer = setInterval(flushReadStats, 600000);
      window.addEventListener('pagehide', function () { flushReadStats(); });
      document.addEventListener('visibilitychange', function () {
        if (document.visibilityState === 'hidden') flushReadStats();
      });
      clearInterval(presenceTimer);
      // **نبضة الحضور كل ٥ دقايق بدل ٦٠ ثانية** (المراجع ١/١ ٥:٢٨ ص). كل نبضة =
      // كتابة عند الكاتب + قراءة عند كل جهاز مفتوح عنده اشتراك على `presence`.
      // النقطة الخضرا/الحمرا لسه لحظية: `visibilitychange` و`pagehide` بيبعتوا على طول،
      // فاللي بيتأخر هو «الجهاز لسه فاتح» وقت السكون — لحد ٥ دقايق.
      presenceTimer = setInterval(function () {
        if (document.visibilityState === 'visible') presenceBeat(profile, true);
      }, 300000);
      document.addEventListener('visibilitychange', function () {
        presenceBeat(profile, document.visibilityState === 'visible');
      });
      window.addEventListener('pagehide', function () { presenceBeat(profile, false); });
    }).catch(function (e) { lastError = e.message; });
  }
  function watchPresence(cb) {
    if (!ENABLED) return;
    boot().then(function () {
      if (presenceUnsub) { try { presenceUnsub(); } catch (e) {} }
      presenceUnsub = clinicDoc().collection('presence').onSnapshot(function (snap) {
        const map = {};
        snap.docs.forEach(function (d) {
          const v = d.data() || {};
          const at = v.at && typeof v.at.toMillis === 'function' ? v.at.toMillis()
            : (v.at ? new Date(v.at).getTime() : 0);
          map[d.id] = { uid: d.id, name: v.name || '', email: v.email || '', online: v.online !== false, at: at };
        });
        cb(map);
      }, function (err) { lastError = err.message; });
    }).catch(function (e) { lastError = e.message; });
  }

  /* ---------------- النسخ الاحتياطي ---------------- */
/**
 * **حدود القواعد على أرقام الفلوس.** نفس الأرقام اللي في `firestore.rules` (المراجع
 * ١/١ ٥:٢٧ ص): مفيش سعر سالب، ومفيش خصم سالب، ومفيش مبلغ أكبر من ١٠٠٬٠٠٠.
 * لو القواعد اتغيّرت، الجدول ده يتغيّر معاها — الفحص هنا بيمنع الاسترجاع من إنه
 * يقف في النص: بنرفض قبل ما نكتب أي حرف.
 */
const MONEY_BOUNDS = {
  payments: [['amount', 0, 100000]],
  expenses: [['amount', 0, 100000]],
  discounts: [['amount', 0, 100000]],
  storePays: [['amount', 0, 100000]],
  visits: [['price', 0, null], ['discount', 0, null]]
};

function boundsProblems(docs) {
  const out = [];
  (docs || []).forEach(function (o) {
    const rules = MONEY_BOUNDS[o.coll];
    if (!rules) return;
    const v = o.data || {};
    for (let i = 0; i < rules.length; i++) {
      const f = rules[i][0], lo = rules[i][1], hi = rules[i][2];
      if (!(f in v)) continue;
      const raw = v[f];
      const n = Number(raw);
      let why = '';
      if (raw === null || raw === undefined || raw === '' || !isFinite(n)) why = f + ' مش رقم';
      else if (n < lo) why = f + ' بالسالب (' + n + ')';
      else if (hi !== null && n > hi) why = f + ' أكبر من ' + hi + ' (' + n + ')';
      if (why) { out.push({ coll: o.coll, id: o.id, why: why }); break; }
    }
  });
  return out;
}


  const backupFs = {
    async listDocs(coll) {
      // **قراية من السيرفر مش من الكاش** قبل أي استرجاع (المراجع ١/١ ٥:٠٥ ص): كاش
      // Firestore ممكن يكون ورا، والتخطيط بيبني عليه قرار **حذف** — قرار حذف على
      // بيانات قديمة بيمسح سجلات موجودة في السحابة.
      let snap;
      try { snap = await clinicDoc().collection(coll).get({ source: 'server' }); }
      catch (e) { snap = await clinicDoc().collection(coll).get(); }
      return snap.docs.map(function (d) { return Object.assign({ id: d.id }, d.data()); });
    },
    async setBackup(meta) {
      await clinicDoc().collection('backups').doc(meta.id).set(clean(meta));
    },
    async getBackup(id) {
      const snap = await clinicDoc().collection('backups').doc(id).get();
      return snap.exists ? Object.assign({ id: snap.id }, snap.data()) : null;
    },
    async listBackups() {
      const snap = await clinicDoc().collection('backups').orderBy('createdAt', 'desc').limit(40).get();
      return snap.docs.map(function (d) { return Object.assign({ id: d.id }, d.data()); });
    },
    async setPart(id, i, obj) {
      await clinicDoc().collection('backups').doc(id).collection('parts').doc(String(i)).set(obj);
    },
    async getPart(id, i) {
      const snap = await clinicDoc().collection('backups').doc(id).collection('parts').doc(String(i)).get();
      return snap.exists ? snap.data() : null;
    },
    async deleteBackup(id) {
      const ref = clinicDoc().collection('backups').doc(id);
      const parts = await ref.collection('parts').get();
      for (const d of parts.docs) { await d.ref.delete(); }
      await ref.delete();
    },
    async applyRestore(plan, clinicData) {
      // **(١) فحص قبل أي كتابة** (المراجع ١/١ ٥:٢٧ ص): مستند واحد مرفوض في batch
      // بيرفض الـ٤٠٠ عملية كلها، والاسترجاع كان بيوقف في النص من غير رسالة مفهومة.
      const bad = boundsProblems(plan.toSet);
      if (bad.length) {
        const counts = {};
        bad.forEach(function (b) { counts[b.coll] = (counts[b.coll] || 0) + 1; });
        const parts = Object.keys(counts).map(function (c) { return c + ': ' + counts[c]; });
        const e = new Error('النسخة دي فيها ' + bad.length + ' مستند بره حدود القواعد (' + parts.join('، ') +
          ') — أولها ' + bad[0].coll + '/' + bad[0].id + ': ' + bad[0].why + '. مفيش استرجاع، ومفيش أي حرف اتكتب.');
        e.code = 'restore/bounds';
        fail(e, bad[0].coll, bad[0].id);
        throw e;
      }

      const ops = [];
      plan.toDelete.forEach(function (o) {
        ops.push({ type: 'del', coll: o.coll, id: o.id, ref: clinicDoc().collection(o.coll).doc(o.id) });
      });
      plan.toSet.forEach(function (o) {
        ops.push({ type: 'set', coll: o.coll, id: o.id, ref: clinicDoc().collection(o.coll).doc(o.id), data: clean(o.data) });
      });
      if (clinicData) ops.push({ type: 'set', coll: 'clinic', id: CLINIC_ID, ref: clinicDoc(), data: clinicData });

      // **(٢) التقطيع لكل مجموعة** (المراجع ١/١ ٥:٢٧ ص): batch فيه أكتر من مجموعة
      // مايقولكش أنهي مجموعة رُفضت. كل مجموعة لوحدها = رسالة تقول المجموعة بالاسم.
      const groups = [];
      const idx = {};
      ops.forEach(function (o) {
        if (idx[o.coll] === undefined) { idx[o.coll] = groups.length; groups.push({ coll: o.coll, list: [] }); }
        groups[idx[o.coll]].list.push(o);
      });
      const CH = 400;
      let written = 0;
      const total = ops.length;
      for (let g = 0; g < groups.length; g++) {
        const grp = groups[g];
        for (let i = 0; i < grp.list.length; i += CH) {
          const batch = store.batch();
          grp.list.slice(i, i + CH).forEach(function (o) {
            // **merge مش set** (المراجع): `set` بيمسح أي حقل مش موجود في النسخة
            // (زي `perms` جديد أو `pwdV2`)، فالاسترجاع كان بيرجّع المستندات لشكل قديم.
            if (o.type === 'del') batch.delete(o.ref);
            else batch.set(o.ref, o.data, { merge: true });
          });
          try {
            await batch.commit();
            written += Math.min(CH, grp.list.length - i);
          } catch (e) {
            // **(٣) فشل الـbatch بيتقال بالأرقام** بدل ما الاسترجاع يوقف في السكوت.
            const left = total - written;
            const msg = 'اتوقف عند المجموعة ' + grp.coll + ' — ' + written + ' مستند اتكتب و' + left +
              ' لأ. السبب: ' + ((e && (e.code || e.message)) || e);
            fail(e, grp.coll, (grp.list[i] && grp.list[i].id) || '');
            const err = new Error(msg);
            err.code = 'restore/partial';
            err.written = written;
            err.left = left;
            throw err;
          }
        }
      }
      return { written: written };
    }
  };

  async function backupNow(db) {
    if (!online) throw new Error('مفيش اتصال بالسحابة');
    if (!window.BackupCore) throw new Error('موديول النسخ الاحتياطي مش محمّل');
    return await window.BackupCore.runBackup(backupFs, {
      by: (authUser && authUser.email) || '',
      app: 'clinic-app',
      clinic: db.clinic
    });
  }

  async function listBackups() {
    if (!online) return [];
    return await backupFs.listBackups();
  }

  let restoring = null;
  async function restoreBackup(id) {
    if (!online) throw new Error('مفيش اتصال بالسحابة');
    // **قفل**: استرجاعين مع بعض بيبنوا خطتين على نفس الحالة، والتاني بيمسح اللي
    // الأول كتبه (المراجع ١/١ ٥:٠٥ ص).
    if (restoring) throw new Error('فيه استرجاع شغال دلوقتي — استنى لما يخلص');
    restoring = id;
    try {
      return await window.BackupCore.restore(backupFs, id, { by: (authUser && authUser.email) || '' });
    } finally {
      restoring = null;
    }
  }

  async function maybeAutoBackup(db, isAdmin) {
    if (!online || !window.BackupCore) return null;
    try {
      const r = await window.BackupCore.maybeAuto(backupFs, {
        isAdmin: !!isAdmin,
        by: (authUser && authUser.email) || '',
        app: 'clinic-app',
        clinic: db.clinic
      });
      return r;
    } catch (e) { lastError = e.message; return null; }
  }


  async function applySnapshot(data) {
    if (!online) throw new Error('مفيش اتصال بالسحابة');
    if (!window.BackupCore) throw new Error('موديول النسخ الاحتياطي مش محمّل');
    const current = {};
    const colls = window.BackupCore.BACKUP_COLLS;
    for (let i = 0; i < colls.length; i++) current[colls[i]] = await backupFs.listDocs(colls[i]);
    const plan = window.BackupCore.planRestore(data, current);
    await backupFs.applyRestore(plan, data.clinic || null);
    return { set: plan.toSet.length, deleted: plan.toDelete.length };
  }


  async function refresh() {
    if (!booted) return false;
    try { await store.enableNetwork(); } catch (e) { fail(e, 'enableNetwork'); }
    // قراءة مجموعة فشلت كانت بتتبلع، والشاشة تفضل فاضية كأن مفيش داتا.
    // دلوقتي كل مجموعة بتفشل بتتسمى في آخر خطأ.
    for (let i = 0; i < activeColls.length; i++) {
      // **نفس مصدر القراية بتاع الاشتراك** — من غير كده «تحديث» بيسحب
      // bookings/services/drugs كاملة لجهاز مالوش فلوس.
      const src = readSourceFor(activeColls[i], moneyAllowed);
      try { await clinicDoc().collection(src).get({ source: 'server' }); }
      catch (e) { fail(e, src); }
    }
    try { await clinicDoc().get({ source: 'server' }); } catch (e) { fail(e, 'clinics/' + CLINIC_ID); }
    return true;
  }

  // مستند عام مشفّر (محتواه مش مقروء): للتنبيهات بس
  async function setPublicDoc(id, data) {
    if (!ENABLED || !store) throw new Error('مفيش سحابة');
    return store.collection('public').doc(id).set(data);
  }

  window.Cloud = {
    enabled: ENABLED,
    get online() { return online; },
    loaded: function (coll) { return !!loadedColls[coll]; },
    // هل المجموعة دي بتتنزّل على الحساب ده أصلاً؟ (مجموعات الفلوس مش بتتنزّل لغير «الحسابات»)
    readable: function (coll) { return activeColls.indexOf(coll) >= 0; },
    get user() { return authUser; },
    get error() { return lastError; },
    CLINIC_ID: CLINIC_ID,
    boot: boot, onAuth: onAuth, signIn: signIn, signUp: signUp,
    signOutUser: signOutUser, resetPassword: resetPassword,
    clinicExists: clinicExists, createClinic: createClinic,
    clinicClaimed: clinicClaimed, markClinicClaimed: markClinicClaimed,
    createAdminDoc: createAdminDoc, createPendingAssistant: createPendingAssistant, markPwdChanged: markPwdChanged,
    // إعدادات Firebase للتطبيق الثانوي اللي بيعمل حساب المساعد من غير ما يخرّج الدكتور
    config: CFG,
    clearLocalPersistence: clearLocalPersistence,
    scrubLegacyHashes: scrubLegacyHashes,
    myDoc: myDoc, startSync: startSync, probe: probe,
    write: write, patch: patch, remove: remove, removeAsync: removeAsync, writeClinic: writeClinic, readDoc: readDoc,
    setPublicDoc: setPublicDoc,
    setWriteErrorHandler: setWriteErrorHandler,
    dropped: function () { return droppedWrites.slice(); },
    startPresence: startPresence, watchPresence: watchPresence,
    pushAll: pushAll, cloudIsEmpty: cloudIsEmpty,
    refresh: refresh, backupNow: backupNow, listBackups: listBackups, restoreBackup: restoreBackup,
    maybeAutoBackup: maybeAutoBackup, applySnapshot: applySnapshot, boundsProblems: boundsProblems,
    status: function () {
      if (!ENABLED) return { mode: 'local', label: 'محلي' };
      if (!authUser) return { mode: 'cloud', label: 'غير مسجل' };
      if (!online) return { mode: 'cloud', label: 'بيتصل…' };
      return { mode: 'cloud', label: 'متزامن' };
    }
  };
})();
