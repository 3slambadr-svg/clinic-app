/**
 * تنبيهات العيادة: FCM HTTP v1 من الـWorker + سقّاطة `notified==false`.
 *
 * **ليه:** التنبيه اللحظي كان معتمد على مستمعين جوه التطبيق عايشين بفضل خدمة
 * دائمة في الخلفية، وكل إعادة اشتراك في ١١ استعلام = قراية كاملة لكل نافذة
 * (٣٠٩ مستند على تليفون الدكتور). عدّاد فايربيج: ٣,٥٠٠ قراية في الساعة بين ١٢
 * و٤ بالليل ومفيش كتابة واحدة — يعني قراية من غير استخدام. الـpush بيشيل
 * المستمعين من الخلفية خالص.
 *
 * **الأسرار:** `FCM_SA` (JSON الـservice account) و`CLINIC_KEY` — الاتنين
 * `wrangler secret put`، وممنوع أي واحد منهم في الكود أو المستودع.
 *
 * **الحقل الصح في v1 هو `token` مش `fid`**، وكل جهاز رسالة لوحده (v1 مفيش
 * multicast).
 */

const PROJECT = 'clinic-app-8a117';
const CLINIC = 'clinics/main2';
const SCOPE = 'https://www.googleapis.com/auth/firebase.messaging https://www.googleapis.com/auth/datastore';

/** كاش access token: ٥٥ دقيقة (التوكن بيعيش ساعة). */
let cache = { token: '', at: 0 };

const b64url = (bytes) => btoa(String.fromCharCode(...new Uint8Array(bytes)))
  .replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');

const b64urlStr = (str) => b64url(new TextEncoder().encode(str));

async function accessToken(env) {
  const now = Date.now();
  if (cache.token && now - cache.at < 55 * 60 * 1000) return cache.token;

  const sa = JSON.parse(env.FCM_SA);
  const iat = Math.floor(now / 1000);
  const header = b64urlStr(JSON.stringify({ alg: 'RS256', typ: 'JWT' }));
  const claim = b64urlStr(JSON.stringify({
    iss: sa.client_email,
    scope: SCOPE,
    aud: 'https://oauth2.googleapis.com/token',
    iat: iat,
    exp: iat + 3600
  }));
  const unsigned = header + '.' + claim;

  const key = await crypto.subtle.importKey(
    'pkcs8',
    pemToBytes(sa.private_key),
    { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' },
    false,
    ['sign']
  );
  const sig = await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(unsigned));
  const jwt = unsigned + '.' + b64url(sig);

  const res = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Ajwt-bearer&assertion=' + jwt
  });
  if (!res.ok) throw new Error('token ' + res.status);
  const j = await res.json();
  cache = { token: j.access_token, at: now };
  return cache.token;
}

function pemToBytes(pem) {
  const body = pem.replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
  const raw = atob(body);
  const out = new Uint8Array(raw.length);
  for (let i = 0; i < raw.length; i++) out[i] = raw.charCodeAt(i);
  return out.buffer;
}

/**
 * كل الأجهزة المسجّلة، مفلترة.
 * `active` إجباري، و`accounts` لو التنبيه فيه فلوس.
 */
async function devices(env, opts) {
  const token = await accessToken(env);
  const res = await fetch(
    `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents/${CLINIC}/devices?pageSize=300`,
    { headers: { Authorization: 'Bearer ' + token } }
  );
  if (!res.ok) throw new Error('devices ' + res.status);
  const j = await res.json();
  return (j.documents || []).map((d) => {
    const f = d.fields || {};
    return {
      path: d.name,
      token: f.token?.stringValue || '',
      role: f.role?.stringValue || '',
      active: f.active?.booleanValue === true,
      accounts: f.accounts?.booleanValue === true
    };
  }).filter((d) => d.token && d.active && (!opts?.money || d.role === 'admin' || d.accounts));
}

/** رسالة واحدة لجهاز واحد. `null` = تمام، `'gone'` = التوكن ميت. */
async function sendOne(env, dev, msg) {
  const token = await accessToken(env);
  const body = {
    message: {
      token: dev.token,                        // v1: `token` مش `fid`
      notification: { title: msg.title, body: msg.body },
      data: msg.data || {},
      android: {
        priority: 'HIGH',
        notification: {
          channel_id: 'events_v3',
          tag: msg.tag || undefined,
          click_action: 'com.drbadr.myclinic.PUSH_OPEN'
        }
      }
    }
  };
  const res = await fetch(
    `https://fcm.googleapis.com/v1/projects/${PROJECT}/messages:send`,
    {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify(body)
    }
  );
  if (res.ok) return null;
  const text = await res.text();
  if (res.status === 404 && /UNREGISTERED|NOT_FOUND/.test(text)) return 'gone';
  throw new Error('fcm ' + res.status + ' ' + text.slice(0, 120));
}

/** حذف التوكن الميت من مستند الجهاز. */
async function dropToken(env, path) {
  const token = await accessToken(env);
  await fetch(`https://firestore.googleapis.com/v1/${path}`, {
    method: 'DELETE',
    headers: { Authorization: 'Bearer ' + token }
  });
}

/** يبعت للي يستاهلوا، وينضّف التوكنات الميتة. بيرجّع عدّاد. */
export async function push(env, msg) {
  const list = await devices(env, { money: msg.money });
  let sent = 0, dropped = 0;
  for (const dev of list) {
    try {
      const r = await sendOne(env, dev, msg);
      if (r === 'gone') { await dropToken(env, dev.path); dropped++; } else sent++;
    } catch (e) { /* جهاز واحد فشل مايوقفش الباقي */ }
  }
  return { sent, dropped, devices: list.length };
}

/**
 * سقّاطة الـcron: كل ١٥ دقيقة تسأل «إيه اللي لسه `notified==false`؟».
 *
 * الاستعلام الفاضي = قراية واحدة. ده بديل دورة السكريبت كل دقيقة (١١,٥٢٠
 * قراية في اليوم).
 */
export async function sweep(env) {
  const token = await accessToken(env);
  const res = await fetch(
    `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents:runQuery`,
    {
      method: 'POST',
      headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
      body: JSON.stringify({
        structuredQuery: {
          from: [{ collectionId: 'outbox' }],
          where: { fieldFilter: { field: { fieldPath: 'notified' }, op: 'EQUAL', value: { booleanValue: false } } },
          limit: 20
        }
      })
    }
  );
  if (!res.ok) throw new Error('sweep ' + res.status);
  const rows = (await res.json()).filter((r) => r.document);
  let sent = 0;
  for (const row of rows) {
    const f = row.document.fields || {};
    try {
      const out = await push(env, {
        title: f.title?.stringValue || 'العيادة',
        body: f.body?.stringValue || '',
        data: { id: f.id?.stringValue || '', kind: f.kind?.stringValue || '' },
        tag: f.id?.stringValue || '',
        money: f.money?.booleanValue === true
      });
      if (out.sent || !out.devices) {
        await fetch(`https://firestore.googleapis.com/v1/${row.document.name}?updateMask.fieldPaths=notified`, {
          method: 'PATCH',
          headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
          body: JSON.stringify({ fields: { notified: { booleanValue: true } } })
        });
        sent++;
      }
    } catch (e) { /* الدورة الجاية تحاول تاني */ }
  }
  return { swept: sent, pending: rows.length };
}

/**
 * مسار `/alert` اللي التطبيق والصفحة بينادوه بعد كل كتابة.
 *
 * الخطوات: نقرا المستند (قراية واحدة) → نبعت تلجرام → نعلّم `notified:true`
 * بشرط `updateTime` اللي قريناه. لو حد كتب أحدث بينهم، الـPATCH بياخد 409،
 * والمستند بيفضل `false` — الدورة الجاية في السكريبت تبعت التعديل الأحدث.
 * مفيش تعليم من غير إرسال، ومفيش إرسال من غير تعليم (وإلا التنبيه يتكرر).
 */
export async function handleAlert(env, body, telegram) {
  const mark = body && body.mark;
  const text = body && body.text;
  if (!text) return { ok: false, error: 'empty' };

  let doc = null;
  if (mark && mark.coll && mark.id) {
    const token = await accessToken(env);
    const res = await fetch(
      `https://firestore.googleapis.com/v1/projects/${PROJECT}/databases/(default)/documents/${CLINIC}/${mark.coll}/${mark.id}`,
      { headers: { Authorization: 'Bearer ' + token } }
    );
    if (res.ok) doc = await res.json();   // فيه updateTime
  }

  await telegram(text);   // بيرمي لو تلجرام رفض

  if (doc) {
    const token = await accessToken(env);
    await fetch(
      `https://firestore.googleapis.com/v1/${doc.name}?updateMask.fieldPaths=notified&currentDocument.updateTime=` +
        encodeURIComponent(doc.updateTime),
      {
        method: 'PATCH',
        headers: { Authorization: 'Bearer ' + token, 'Content-Type': 'application/json' },
        body: JSON.stringify({ fields: { notified: { booleanValue: true } } })
      }
    );
  }
  return { ok: true };
}
