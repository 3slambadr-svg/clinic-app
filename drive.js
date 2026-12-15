/* ==========================================================================
   Google Drive sync (اختياري)
   بيشتغل بس لما تحط OAuth Client ID في الإعدادات.
   التخزين: ملف واحد clinic-data.json جوه appDataFolder (مساحة خاصة بالتطبيق
   مش بتظهر في Drive العادي، ومش بتاخد من مساحة المستخدم الظاهرة).
   ========================================================================== */
(function () {
  'use strict';
  const SCOPE = 'https://www.googleapis.com/auth/drive.appdata';
  const FILE_NAME = 'clinic-data.json';
  let token = null, tokenExp = 0, tokenClient = null, gisLoading = null;
  let pushTimer = null, busy = false, lastError = '';

  const api = () => (window.ClinicApp && window.ClinicApp.getDB) ? window.ClinicApp.getDB() : null;
  const cfg = () => { const d = api(); return d ? d.settings : {}; };

  function loadGIS() {
    if (window.google && google.accounts && google.accounts.oauth2) return Promise.resolve();
    if (gisLoading) return gisLoading;
    gisLoading = new Promise((res, rej) => {
      const s = document.createElement('script');
      s.src = 'https://accounts.google.com/gsi/client';
      s.async = true; s.defer = true;
      s.onload = res; s.onerror = () => rej(new Error('مش قادر أحمّل Google Identity'));
      document.head.appendChild(s);
    });
    return gisLoading;
  }

  function getToken(interactive) {
    return new Promise(async (resolve, reject) => {
      const clientId = cfg().driveClientId;
      if (!clientId) return reject(new Error('مفيش OAuth Client ID في الإعدادات'));
      if (token && Date.now() < tokenExp - 60000) return resolve(token);
      try { await loadGIS(); } catch (e) { return reject(e); }
      if (!tokenClient) {
        tokenClient = google.accounts.oauth2.initTokenClient({
          client_id: clientId,
          scope: SCOPE,
          callback: () => {}
        });
      }
      tokenClient.callback = (resp) => {
        if (resp && resp.access_token) {
          token = resp.access_token;
          tokenExp = Date.now() + (Number(resp.expires_in || 3500) * 1000);
          resolve(token);
        } else {
          reject(new Error('ربط حساب جوجل لم يكتمل'));
        }
      };
      try { tokenClient.requestAccessToken({ prompt: interactive ? 'consent' : '' }); }
      catch (e) { reject(e); }
    });
  }

  async function findFile(t) {
    const q = encodeURIComponent("name='" + FILE_NAME + "' and trashed=false");
    const r = await fetch('https://www.googleapis.com/drive/v3/files?spaces=appDataFolder&fields=files(id,modifiedTime,size)&q=' + q, {
      headers: { Authorization: 'Bearer ' + t }
    });
    if (!r.ok) throw new Error('Drive list ' + r.status);
    const j = await r.json();
    return (j.files && j.files[0]) || null;
  }

  async function download(t, id) {
    const r = await fetch('https://www.googleapis.com/drive/v3/files/' + id + '?alt=media', { headers: { Authorization: 'Bearer ' + t } });
    if (!r.ok) throw new Error('Drive download ' + r.status);
    return await r.json();
  }

  async function createFile(t, data) {
    const boundary = '-------clinic' + Date.now();
    const meta = JSON.stringify({ name: FILE_NAME, parents: ['appDataFolder'], mimeType: 'application/json' });
    const body =
      '--' + boundary + '\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n' + meta + '\r\n' +
      '--' + boundary + '\r\nContent-Type: application/json\r\n\r\n' + JSON.stringify(data) + '\r\n' +
      '--' + boundary + '--';
    const r = await fetch('https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id', {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + t, 'Content-Type': 'multipart/related; boundary=' + boundary },
      body
    });
    if (!r.ok) throw new Error('Drive create ' + r.status);
    return await r.json();
  }

  async function updateFile(t, id, data) {
    const r = await fetch('https://www.googleapis.com/upload/drive/v3/files/' + id + '?uploadType=media', {
      method: 'PATCH',
      headers: { Authorization: 'Bearer ' + t, 'Content-Type': 'application/json' },
      body: JSON.stringify(data)
    });
    if (!r.ok) throw new Error('Drive update ' + r.status);
    return await r.json();
  }

  function stamp(d) { return new Date((d && d.updatedAt) || 0).getTime(); }

  const DriveSync = {
    status() {
      const c = cfg();
      if (!c.driveClientId) {
        return { configured: false, connected: false, message: 'المزامنة مش مفعّلة: محتاج OAuth Client ID من Google Cloud Console (خطوات في README). لحد ما تجهزه، استخدم النسخ الاحتياطي (تنزيل/استيراد).' };
      }
      if (!token) {
        return { configured: true, connected: false, message: 'الـ Client ID متسجل. اضغط "ربط الحساب" ووافق على الوصول لمساحة التطبيق على Drive.' };
      }
      const s = c.lastSyncAt ? new Date(c.lastSyncAt).toLocaleString('ar-EG-u-nu-latn') : 'لسه';
      return { configured: true, connected: true, message: 'متصل بـ Google Drive. آخر مزامنة: ' + s + (lastError ? ' · آخر خطأ: ' + lastError : '') };
    },

    async connect() {
      try {
        await getToken(true);
        await DriveSync.syncNow();
      } catch (e) {
        lastError = e.message;
        if (window.toast) window.toast('ربط جوجل فشل: ' + e.message);
      }
    },

    async syncNow() {
      if (busy) return;
      const d = api();
      if (!d) return;
      busy = true;
      try {
        const t = await getToken(false);
        const remote = await findFile(t);
        if (!remote) {
          await createFile(t, d);
        } else {
          const remoteData = await download(t, remote.id);
          if (stamp(remoteData) > stamp(d)) {
            // الداتا على Drive أحدث: نستوردها
            if (window.confirm && window.confirm('فيه بيانات أحدث على Drive. تحمّلها على الجهاز ده؟ (هتستبدل اللي هنا)')) {
              window.ClinicApp.replaceDB(remoteData);
            } else {
              await updateFile(t, remote.id, d);
            }
          } else {
            await updateFile(t, remote.id, d);
          }
        }
        d.settings.lastSyncAt = new Date().toISOString();
        if (window.ClinicApp) window.ClinicApp.save();
        lastError = '';
      } catch (e) {
        lastError = e.message;
      } finally { busy = false; }
    },

    onLocalChange() {
      if (!token) return;
      clearTimeout(pushTimer);
      pushTimer = setTimeout(() => { DriveSync.syncNow(); }, 5000);
    }
  };

  window.DriveSync = DriveSync;
})();
