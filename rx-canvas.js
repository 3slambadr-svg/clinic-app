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

  // سطر واحد لكل دوا، زي الروشتة الورقية بتاعته:
  // الرقم + الاسم الإنجليزي (عريض ومائل) من الشمال، والجرعة العربية من اليمين على نفس السطر،
  // وخط رفيع تحت السطر من أول الاسم لآخر الجرعة.
  const AR = /[\u0600-\u06FF\u0750-\u077F]/;
  const ROWX = { left: 330, right: 1240 };
  const NAME_SIZE = 44, DOSE_SIZE = 34, ROW_H = 138, DOSE_LINE_H = 44;

  function drugRows(rx) {
    const rows = [];
    (rx.items || []).forEach(function (it, i) {
      if (!it || !it.name) return;
      rows.push({ kind: 'drug', num: i + 1, name: String(it.name), dose: String(it.dose || '') });
    });
    return rows;
  }

  function measure(g, t, font, dir) {
    g.font = font; g.direction = dir || 'rtl';
    return g.measureText(t).width;
  }

  function wrapText(g, text, maxW, font) {
    g.font = font; g.direction = 'rtl';
    const words = String(text || '').split(/\s+/).filter(Boolean);
    const lines = [];
    let cur = '';
    for (let i = 0; i < words.length; i++) {
      const t = cur ? cur + ' ' + words[i] : words[i];
      if (cur && g.measureText(t).width > maxW) { lines.push(cur); cur = words[i]; }
      else cur = t;
    }
    if (cur) lines.push(cur);
    return lines.length ? lines : [''];
  }

  // بتحسب شكل كل سطر (مقاس الخط، لفّ الجرعة لو طويلة، ارتفاع السطر) قبل التقسيم لصفحات
  function layoutRows(g, rx) {
    const rows = [];
    const availAll = ROWX.right - ROWX.left;
    drugRows(rx).forEach(function (r) {
      const nm = r.num + '. ' + r.name;
      let size = NAME_SIZE;
      while (size > 26 && measure(g, nm, 'italic 700 ' + size + 'px ' + FONT, 'ltr') > availAll * 0.60) size -= 2;
      const nameFont = 'italic 700 ' + size + 'px ' + FONT;
      const nameW = measure(g, nm, nameFont, 'ltr');
      const doseFont = '400 ' + DOSE_SIZE + 'px ' + FONT;
      const doseMax = Math.max(240, ROWX.right - ROWX.left - nameW - 60);
      const doseLines = r.dose ? wrapText(g, r.dose, doseMax, doseFont) : [];
      rows.push({
        kind: 'drug', name: nm, nameFont: nameFont, nameW: nameW,
        doseFont: doseFont, doseLines: doseLines,
        h: ROW_H + Math.max(0, doseLines.length - 1) * DOSE_LINE_H
      });
    });
    return rows;
  }

  function paginate(rows, maxH) {
    const pages = [];
    let cur = [], h = 0;
    rows.forEach(function (r) {
      if (h + r.h > maxH && cur.length) { pages.push(cur); cur = []; h = 0; }
      cur.push(r); h += r.h;
    });
    if (cur.length) pages.push(cur);
    return pages.length ? pages : [[]];
  }

  async function renderPages(rx, patient) {
    const img = await loadImage();
    if (document.fonts && document.fonts.ready) { try { await document.fonts.ready; } catch (e) {} }
    const W = img.naturalWidth, H = img.naturalHeight;
    const startY = 712, maxBlockH = 1010;
    const mctx = document.createElement('canvas').getContext('2d');
    const pageRows = paginate(layoutRows(mctx, rx), maxBlockH);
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

      // ---- الأدوية: سطر واحد لكل دوا، الاسم من الشمال والجرعة من اليمين وخط تحتهم ----
      const rows = pageRows[p] || [];
      if (rows.length) {
        const blockH = rows.reduce(function (t, r) { return t + r.h; }, 0);
        g.save();
        g.globalAlpha = 0.92;
        g.fillStyle = '#ffffff';
        g.fillRect(ROWX.left - 14, startY - 62, ROWX.right - ROWX.left + 28, blockH + 6);
        g.restore();

        let y = startY;
        rows.forEach(function (row) {
          if (row.kind === 'notes') {
            g.fillStyle = INK;
            g.font = row.font;
            g.direction = 'rtl';
            g.textAlign = 'right';
            row.lines.forEach(function (ln, i) { g.fillText(ln, ROWX.right, y + i * DOSE_LINE_H); });
            y += row.h;
            return;
          }
          // الاسم الإنجليزي: من الشمال، اتجاهه LTR لوحده
          g.fillStyle = INK;
          g.font = row.nameFont;
          g.direction = 'ltr';
          g.textAlign = 'left';
          g.fillText(row.name, ROWX.left, y);
          // الجرعة العربية: من اليمين، اتجاهها RTL لوحدها
          if (row.doseLines.length) {
            g.font = row.doseFont;
            g.direction = 'rtl';
            g.textAlign = 'right';
            row.doseLines.forEach(function (ln, i) {
              g.fillText(ln, ROWX.right, y + 34 + i * DOSE_LINE_H);
            });
          }
          // الخط الرفيع تحت السطر
          const n = Math.max(1, row.doseLines.length);
          const ry = y + 34 + (n - 1) * DOSE_LINE_H + 30;
          g.save();
          g.strokeStyle = 'rgba(150,126,74,0.55)';
          g.lineWidth = 1.6;
          g.beginPath();
          g.moveTo(ROWX.left, ry);
          g.lineTo(ROWX.right, ry);
          g.stroke();
          g.restore();
          y += row.h;
        });
      }

      // ---- الملاحظات: سطر في آخر صفحة تحت الأدوية ----
      if (rx.notes && p === pages - 1) {
        const nFont = '400 ' + DOSE_SIZE + 'px ' + FONT;
        const nLines = wrapText(g, 'ملاحظات: ' + rx.notes, ROWX.right - ROWX.left, nFont);
        g.fillStyle = INK;
        g.font = nFont;
        g.direction = 'rtl';
        g.textAlign = 'right';
        const base = 1730;
        nLines.forEach(function (ln, i) {
          g.fillText(ln, ROWX.right, base - (nLines.length - 1 - i) * DOSE_LINE_H);
        });
      }

      if (pages > 1) {
        g.fillStyle = '#7a7a7a';
        g.textAlign = 'left';
        g.font = '28px ' + FONT;
        g.fillText('صفحة ' + (p + 1) + ' من ' + pages, 90, 1752);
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
