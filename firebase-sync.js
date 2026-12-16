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
  const CLINIC_ID = 'main';
  const COLLS = ['services', 'drugs', 'patients', 'bookings', 'visits', 'payments', 'expenses', 'prescriptions', 'followups', 'users'];

  let app = null, auth = null, store = null, booted = false;
  let online = false, unsubs = [], authUser = null, lastError = '';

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

  async function createPendingAssistant(name, email) {
    await userDoc(authUser.uid).set({
      name: name || '', email: (email || '').toLowerCase(), role: 'assistant',
      perms: {}, active: false, createdAt: firebase.firestore.FieldValue.serverTimestamp()
    });
  }

  async function myDoc() {
    if (!authUser) return null;
    const snap = await userDoc(authUser.uid).get();
    return snap.exists ? Object.assign({ id: snap.id }, snap.data()) : null;
  }

  /* ---------------- realtime sync ---------------- */
  function startSync(db, render) {
    return new Promise(function (resolve) {
      unsubs.forEach(function (f) { try { f(); } catch (e) {} });
      unsubs = [];
      let first = 0;
      const total = COLLS.length + 1;
      const done = function () { first++; if (first >= total) { online = true; resolve(true); } };

      unsubs.push(clinicDoc().onSnapshot(function (snap) {
        if (snap.exists) {
          const d = snap.data();
          db.clinic = {
            name: d.name || db.clinic.name,
            subtitle: d.subtitle || db.clinic.subtitle,
            address: d.address || '',
            phone: d.phone || '',
            hours: d.hours || ''
          };
        }
        done(); render();
      }, function (err) { lastError = err.message; done(); }));

      COLLS.forEach(function (c) {
        unsubs.push(clinicDoc().collection(c).onSnapshot(function (snap) {
          db[c] = snap.docs.map(function (d) {
            const v = d.data();
            v.id = d.id;
            return v;
          });
          done(); render();
        }, function (err) { lastError = err.message; done(); }));
      });
    });
  }

  /* ---------------- writes ---------------- */
  function clean(obj) {
    const o = Object.assign({}, obj);
    delete o.id;
    Object.keys(o).forEach(function (k) { if (o[k] === undefined) delete o[k]; });
    return o;
  }
  function write(coll, id, data) {
    if (!online) return;
    clinicDoc().collection(coll).doc(id).set(clean(data), { merge: true })
      .catch(function (e) { lastError = e.message; });
  }
  function patch(coll, id, data) {
    if (!online) return;
    clinicDoc().collection(coll).doc(id).set(clean(data), { merge: true })
      .catch(function (e) { lastError = e.message; });
  }
  function remove(coll, id) {
    if (!online) return;
    clinicDoc().collection(coll).doc(id).delete()
      .catch(function (e) { lastError = e.message; });
  }
  function writeClinic(patchObj) {
    if (!online) return;
    clinicDoc().set(patchObj, { merge: true }).catch(function (e) { lastError = e.message; });
  }

  /* ---------------- نقل البيانات المحلية للسحابة ---------------- */
  async function pushAll(db) {
    const batch = store.batch();
    COLLS.forEach(function (c) {
      (db[c] || []).forEach(function (item) {
        if (!item.id) return;
        batch.set(clinicDoc().collection(c).doc(item.id), clean(item), { merge: true });
      });
    });
    batch.set(clinicDoc(), {
      name: db.clinic.name, subtitle: db.clinic.subtitle, address: db.clinic.address,
      phone: db.clinic.phone, hours: db.clinic.hours
    }, { merge: true });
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

  window.Cloud = {
    enabled: ENABLED,
    get online() { return online; },
    get user() { return authUser; },
    get error() { return lastError; },
    CLINIC_ID: CLINIC_ID,
    boot: boot, onAuth: onAuth, signIn: signIn, signUp: signUp,
    signOutUser: signOutUser, resetPassword: resetPassword,
    clinicExists: clinicExists, createClinic: createClinic,
    createAdminDoc: createAdminDoc, createPendingAssistant: createPendingAssistant,
    myDoc: myDoc, startSync: startSync,
    write: write, patch: patch, remove: remove, writeClinic: writeClinic,
    pushAll: pushAll, cloudIsEmpty: cloudIsEmpty,
    status: function () {
      if (!ENABLED) return { mode: 'local', label: 'محلي' };
      if (!authUser) return { mode: 'cloud', label: 'غير مسجل' };
      if (!online) return { mode: 'cloud', label: 'بيتصل…' };
      return { mode: 'cloud', label: 'متزامن' };
    }
  };
})();
