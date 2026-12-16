/* ==========================================================================
   الروشتة على ورقة العيادة الحقيقية
   - بترسم ورقة الدكتور (rx-letterhead.jpg) على canvas
   - وبتحط فوقها: اسم المريض، السن، التاريخ، الأدوية، الملاحظات
   - وبترجّع صور جاهزة للإرسال على واتساب أو التنزيل
   كل حاجة بتحصل على الجهاز، مفيش أي حاجة بتطلع على سيرفر.
   ========================================================================== */
(function () {
  'use strict';

  const SRC = 'rx-letterhead.jpg';
  const FONT = '"Cairo", Tahoma, Arial, sans-serif';
  const INK = '#16232b';
  const PER_PAGE = 11;          // عدد سطور الأدوية في الصفحة
  let imgPromise = null;

  function loadImage() {
    if (!imgPromise) {
      imgPromise = new Promise(function (res, rej) {
        const i = new Image();
        i.onload = function () { res(i); };
        i.onerror = function () { rej(new Error('مش قادر أحمّل ورقة الروشتة')); };
        i.src = SRC;
      });
    }
    return imgPromise;
  }

  function fmtDate(iso) {
    const p = String(iso || '').split('-');
    if (p.length < 3) return String(iso || '');
    return p[2] + ' / ' + p[1] + ' / ' + p[0];
  }

  function buildLines(rx) {
    const out = [];
    (rx.items || []).forEach(function (it, i) {
      if (it && it.name) out.push((i + 1) + '. ' + it.name + (it.dose ? ' — ' + it.dose : ''));
    });
    if (rx.notes) out.push('ملاحظات: ' + rx.notes);
    return out;
  }

  async function renderPages(rx, patient) {
    const img = await loadImage();
    if (document.fonts && document.fonts.ready) { try { await document.fonts.ready; } catch (e) {} }
    const W = img.naturalWidth, H = img.naturalHeight;
    const lines = buildLines(rx);
    const pages = Math.max(1, Math.ceil(lines.length / PER_PAGE));
    const canvases = [];

    for (let p = 0; p < pages; p++) {
      const cv = document.createElement('canvas');
      cv.width = W; cv.height = H;
      const g = cv.getContext('2d');
      g.drawImage(img, 0, 0, W, H);
      g.direction = 'rtl';
      g.textBaseline = 'alphabetic';

      // ---- الاسم ----
      g.fillStyle = INK;
      g.textAlign = 'right';
      g.font = '700 46px ' + FONT;
      g.fillText(String(patient.name || ''), 1120, 468);

      // ---- السن ----
      if (patient.age) {
        g.font = '700 40px ' + FONT;
        g.fillText(String(patient.age), 436, 468);
      }

      // ---- التاريخ: نغطي الفراغات المطبوعة ونكتب التاريخ كامل ----
      g.fillStyle = '#ffffff';
      g.fillRect(596, 498, 546, 98);
      g.fillStyle = INK;
      g.textAlign = 'center';
      g.font = '700 46px ' + FONT;
      g.fillText(fmtDate(rx.date), 868, 574);

      // ---- الأدوية ----
      const chunk = lines.slice(p * PER_PAGE, (p + 1) * PER_PAGE);
      const startY = 712, lh = 76;
      if (chunk.length) {
        g.save();
        g.globalAlpha = 0.9;
        g.fillStyle = '#ffffff';
        g.fillRect(292, startY - 58, W - 292 - 92, chunk.length * lh + 24);
        g.restore();
        g.fillStyle = INK;
        g.textAlign = 'right';
        chunk.forEach(function (t, i) {
          let size = 42;
          g.font = '700 ' + size + 'px ' + FONT;
          while (size > 26 && g.measureText(t).width > (W - 292 - 92 - 30)) { size -= 2; g.font = '700 ' + size + 'px ' + FONT; }
          g.fillText(t, 1310, startY + i * lh);
        });
      }

      if (pages > 1) {
        g.fillStyle = '#7a7a7a';
        g.textAlign = 'left';
        g.font = '28px ' + FONT;
        g.fillText('صفحة ' + (p + 1) + ' من ' + pages, 90, H - 196);
      }

      canvases.push(cv);
    }
    return canvases;
  }

  async function toFiles(canvases, patient) {
    const safe = String((patient && patient.name) || 'مريض').replace(/[\\/:*?"<>|]+/g, '');
    const files = [];
    for (let i = 0; i < canvases.length; i++) {
      const blob = await new Promise(function (r) { canvases[i].toBlob(r, 'image/jpeg', 0.93); });
      const nm = 'روشتة-' + safe + (canvases.length > 1 ? '-' + (i + 1) : '') + '.jpg';
      files.push(new File([blob], nm, { type: 'image/jpeg' }));
    }
    return files;
  }

  window.RxCanvas = { renderPages: renderPages, toFiles: toFiles };
})();
