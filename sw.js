/* Service worker: تشغيل أوفلاين + تحديث سريع */
const CACHE = 'clinic-app-v183';
const CORE = ['./', './index.html', './styles.css', './app.js'];
const ASSETS = ['./', './index.html', './styles.css', './app.js', './drive.js', './oldbackup.js', './rx-canvas.js', './rx-letterhead.jpg', './backup.js', './firebase-config.js', './firebase-sync.js', './manifest.webmanifest', './icon.svg', './icon-192.png', './icon-512.png', './notif-icon-192.png', './notif-icon-512.png', './badge-96.png', './icon-maskable-512.png', './apple-touch-icon.png', './logo-tile.png'];

self.addEventListener('install', (e) => {
  e.waitUntil(
    caches.open(CACHE).then(async (c) => {
      // كل ملف لوحده: لو ملف واحد فشل مش بنخسر الكاش كله
      await Promise.all(ASSETS.map((u) => c.add(new Request(u, { cache: 'reload' })).catch(() => {})));
      // الملفات الأساسية لازم تكون موجودة، بنحاول تاني لو ناقصة
      for (const u of CORE) {
        const hit = await c.match(u);
        if (!hit) { try { await c.add(new Request(u, { cache: 'reload' })); } catch (err) {} }
      }
    }).then(() => self.skipWaiting()).catch(() => self.skipWaiting())
  );
});

self.addEventListener('message', (e) => {
  if (e.data && e.data.type === 'SKIP_WAITING') self.skipWaiting();
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then(keys => Promise.all(keys.filter(k => k !== CACHE && k !== 'clinic-push-log').map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

// بندور على الملف في الكاش بالرابط زي ما هو، وبعدين من غير ?v=...، وبعدين بالمسار
async function fromCache(req) {
  const url = new URL(req.url);
  const tries = [req, url.origin + url.pathname, url.pathname];
  for (const t of tries) {
    try { const hit = await caches.match(t); if (hit) return hit; } catch (err) {}
  }
  return null;
}

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);

  // سكربتات Firebase: كاش أول مرة وبعدها من الكاش
  if (url.origin === 'https://www.gstatic.com' && url.pathname.indexOf('/firebasejs/') === 0) {
    e.respondWith(caches.match(req).then(hit => hit || fetch(req).then(res => {
      if (res && res.ok) caches.open(CACHE).then(c => c.put(req, res.clone()));
      return res;
    })));
    return;
  }
  if (url.origin !== location.origin) return; // الخطوط و Google APIs تروح للشبكة

  // ملف النسخة لازم ييجي من الشبكة على طول — لو اتكاش هيكذب علينا ويقول إننا محدثين
  if (url.pathname.endsWith('version.json')) return;
  const isNav = req.mode === 'navigate';
  const isCode = /\.(html|js|css|json|webmanifest)$/.test(url.pathname);

  // فتح التطبيق: الشبكة الأول، ولو مفيش نت بنرجّع الصفحة المحفوظة
  if (isNav) {
    e.respondWith((async () => {
      try {
        const res = await fetch(req, { cache: 'no-store' });
        if (res && res.ok) {
          const forReq = res.clone();
          const forShell = res.clone();
          caches.open(CACHE).then(function (c) {
            c.put(req, forReq);
            c.put('./index.html', forShell);
          }).catch(function () {});
        }
        return res;
      } catch (err) {
        const hit = (await fromCache(req)) || (await caches.match('./index.html')) || (await caches.match('./'));
        if (hit) return hit;
        return new Response('<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><title>مفيش نت</title><body style="font-family:system-ui;background:#0b1117;color:#e9eff3;display:flex;align-items:center;justify-content:center;height:100vh;margin:0;text-align:center"><div><div style="font-size:2rem">📶</div><p>التطبيق محتاج يتفتح مرة واحدة على النت الأول.</p></div></body></html>', { headers: { 'Content-Type': 'text/html; charset=utf-8' } });
      }
    })());
    return;
  }

  // السكربتات والتنسيقات: الشبكة الأول، ولو مفيش نت من الكاش (بنفس الاسم من غير ?v=)
  if (isCode) {
    e.respondWith((async () => {
      try {
        const res = await fetch(req, { cache: 'no-store' });
        if (res && res.ok) {
          const copy = res.clone();
          caches.open(CACHE).then(c => c.put(req, copy));
        }
        return res;
      } catch (err) {
        const hit = await fromCache(req);
        if (hit) return hit;
        return new Response('', { status: 504, statusText: 'offline' });
      }
    })());
    return;
  }

  // صور وأيقونات: الكاش الأول
  e.respondWith(caches.match(req).then(hit => hit || fetch(req).then(res => {
    if (res && res.ok) caches.open(CACHE).then(c => c.put(req, res.clone()));
    return res;
  })));
});

/* ---------------- الإشعارات ---------------- */
// بنسجل كل إشعار بيوصل للـservice worker، حتى لو عرضه فشل — عشان التطبيق يقدر يقول
// «وصل المتصفح الساعة كذا» بدل ما نقعد نخمن المشكلة في الموبايل ولا في الإرسال.
function notePush(info) {
  try {
    return caches.open('clinic-push-log')
      .then(c => c.put('/__last_push', new Response(JSON.stringify(info), { headers: { 'Content-Type': 'application/json' } })))
      .catch(() => {});
  } catch (e) { return Promise.resolve(); }
}

self.addEventListener('push', (e) => {
  let d = {};
  let raw = '';
  try { raw = e.data ? e.data.text() : ''; } catch (err) { raw = ''; }
  try { d = raw ? JSON.parse(raw) : {}; } catch (err) { d = { title: 'تنبيه من العيادة', body: raw }; }
  if (!d || typeof d !== 'object') d = {};
  const title = d.title || 'تنبيه من العيادة';
  const base = self.registration.scope;
  const opts = {
    body: d.body || '',
    tag: d.tag || 'clinic',
    dir: 'rtl', lang: 'ar',
    icon: base + 'notif-icon-192.png',
    badge: base + 'badge-96.png',
    image: d.image || undefined,
    vibrate: [80, 40, 80],
    data: { route: (d.data && d.data.route) || d.route || 'dashboard', id: (d.data && d.data.id) || d.id || '' }
  };
  const at = new Date().toISOString();
  e.waitUntil((async () => {
    await notePush({ at: at, title: title });
    try {
      await self.registration.showNotification(title, opts);
    } catch (err) {
      // عرض فشل (إذن اتسحب مثلًا) — بنحاول تاني بأبسط شكل ممكن
      try { await self.registration.showNotification('تنبيه من العيادة', { body: opts.body, tag: 'clinic', dir: 'rtl', lang: 'ar' }); } catch (e2) {}
    }
    try {
      const all = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
      all.forEach(c => { try { c.postMessage({ type: 'clinic-push', at: at, title: title }); } catch (e3) {} });
    } catch (e4) {}
  })());
});

self.addEventListener('notificationclick', (e) => {
  e.notification.close();
  const d = e.notification.data || {};
  let url = './?go=' + encodeURIComponent(d.route || 'dashboard');
  if (d.id) url += '&id=' + encodeURIComponent(d.id);
  e.waitUntil((async () => {
    const all = await self.clients.matchAll({ type: 'window', includeUncontrolled: true });
    for (const c of all) { try { if ('focus' in c) { await c.focus(); try { c.postMessage({ type: 'clinic-go', route: d.route || 'dashboard', id: d.id || '' }); } catch (err) {} return; } } catch (err) {} }
    if (self.clients.openWindow) return self.clients.openWindow(url);
  })());
});
