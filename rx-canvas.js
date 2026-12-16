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

  // كل سطر دوا بيتقسم أجزاء، وكل جزء بيتكتب لوحده باتجاهه الصح:
  // الاسم الإنجليزي بيتكتب LTR جوّه نفسه، والعربي RTL، والأجزاء بتترسم من اليمين للشمال.
  // ترتيب السطر (من اليمين): الرقم، الاسم، الشرطة، الجرعة.
  const AR = /[\u0600-\u06FF\u0750-\u077F]/;
  function dirOf(t) { return AR.test(String(t || '')) ? 'rtl' : 'ltr'; }

  function buildRows(rx) {
    const rows = [];
    (rx.items || []).forEach(function (it, i) {
      if (!it || !it.name) return;
      // سطر الاسم: الرقم على اليمين وبعده اسم الدوا
      rows.push({
        segs: [{ t: (i + 1) + '.', dir: 'rtl', gap: 18 },
               { t: String(it.name), dir: dirOf(it.name), gap: 0 }],
        size: 44, gapAfter: it.dose ? 6 : 22
      });
      // سطر الجرعة تحت الاسم، برضه من اليمين
      if (it.dose) {
        rows.push({ segs: [{ t: String(it.dose), dir: dirOf(it.dose), gap: 0 }], size: 40, gapAfter: 22 });
      }
    });
    if (rx.notes) rows.push({ segs: [{ t: 'ملاحظات: ' + rx.notes, dir: 'rtl', gap: 0 }], size: 38, gapAfter: 0 });
    return rows;
  }

  function paginate(rows, maxH) {
    const pages = [];
    let cur = [], h = 0;
    rows.forEach(function (r) {
      const rh = r.size + 18 + (r.gapAfter || 0);
      if (h + rh > maxH && cur.length) { pages.push(cur); cur = []; h = 0; }
      cur.push(r); h += rh;
    });
    if (cur.length) pages.push(cur);
    return pages.length ? pages : [[]];
  }

  function segsWidth(g, segs) {
    let w = 0;
    for (let i = 0; i < segs.length; i++) {
      g.direction = segs[i].dir;
      w += g.measureText(segs[i].t).width + (segs[i].gap || 0);
    }
    return w;
  }

  function drawSegs(g, segs, rightX, y) {
    let x = rightX;
    for (let i = 0; i < segs.length; i++) {
      const s = segs[i];
      g.direction = s.dir;
      g.textAlign = 'right';
      g.fillText(s.t, x, y);
      x -= g.measureText(s.t).width + (s.gap || 0);
    }
  }

  async function renderPages(rx, patient) {
    const img = await loadImage();
    if (document.fonts && document.fonts.ready) { try { await document.fonts.ready; } catch (e) {} }
    const W = img.naturalWidth, H = img.naturalHeight;
    const startY = 712, maxBlockH = 960;
    const pageRows = paginate(buildRows(rx), maxBlockH);
    const pages = pageRows.length;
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
      g.direction = 'rtl';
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
      g.direction = 'ltr';
      g.font = '700 46px ' + FONT;
      g.fillText(fmtDate(rx.date), 868, 574);
      g.direction = 'rtl';

      // ---- الأدوية: كل دوا سطرين — الاسم فوق والجرعة تحته، الاتنين من اليمين ----
      const rows = pageRows[p] || [];
      if (rows.length) {
        const blockH = rows.reduce(function (t, r) { return t + r.size + 18 + (r.gapAfter || 0); }, 0);
        g.save();
        g.globalAlpha = 0.9;
        g.fillStyle = '#ffffff';
        g.fillRect(292, startY - 58, W - 292 - 92, blockH + 18);
        g.restore();
        g.fillStyle = INK;
        g.textAlign = 'right';
        const maxW = W - 292 - 92 - 30;
        let y = startY;
        rows.forEach(function (row) {
          let size = row.size;
          g.font = '700 ' + size + 'px ' + FONT;
          while (size > 22 && segsWidth(g, row.segs) > maxW) { size -= 2; g.font = '700 ' + size + 'px ' + FONT; }
          drawSegs(g, row.segs, 1310, y);
          y += row.size + 18 + (row.gapAfter || 0);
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
