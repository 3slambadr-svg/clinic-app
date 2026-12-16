/* Service worker: تشغيل أوفلاين + تحديث سريع */
const CACHE = 'clinic-app-v32';
const ASSETS = ['./', './index.html', './styles.css', './app.js', './drive.js', './oldbackup.js', './rx-canvas.js', './rx-letterhead.jpg', './backup.js', './firebase-config.js', './firebase-sync.js', './manifest.webmanifest', './icon.svg', './icon-192.png', './icon-512.png'];

self.addEventListener('install', (e) => {
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(ASSETS)).then(() => self.skipWaiting()).catch(() => self.skipWaiting()));
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then(keys => Promise.all(keys.filter(k => k !== CACHE).map(k => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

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

  const isCode = req.mode === 'navigate' || /\.(html|js|css|json|webmanifest)$/.test(url.pathname);

  if (isCode) {
    // الشبكة الأول (عشان التحديثات توصل فورًا)، والكاش لو مفيش نت
    // no-store: نتخطى كاش المتصفح نفسه كمان، مش بس كاش الـ service worker
    e.respondWith(
      fetch(req, { cache: 'no-store' }).then(res => {
        if (res && res.ok) caches.open(CACHE).then(c => c.put(req, res.clone()));
        return res;
      }).catch(() => caches.match(req).then(hit => hit || caches.match('./index.html')))
    );
    return;
  }

  // صور وأيقونات: الكاش الأول
  e.respondWith(
    caches.match(req).then(hit => hit || fetch(req).then(res => {
      if (res && res.ok) caches.open(CACHE).then(c => c.put(req, res.clone()));
      return res;
    }))
  );
});
