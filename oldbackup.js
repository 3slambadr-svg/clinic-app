/* ==========================================================================
   تحويل نسخة التطبيق القديمة (ClinicBackup-*.txt — فورمات CLINICBACKUP1)
   لنفس صيغة الاستيراد بتاعة التطبيق. بيشتغل كله في المتصفح، مفيش أي حاجة
   بتطلع بره الجهاز.
   ========================================================================== */
(function () {
  'use strict';

  const DEFAULT_SERVICES = ['كشف', 'تنظيف جير (الجلسة)', 'حشو أطفال', 'خلع أطفال',
    'مادة حافظ أسنان', 'دعامة تفصيل', 'حافظ مسافة', 'إعادة معالجة'];

  function clean(s) { return String(s == null ? '' : s).replace(/\s+/g, ' ').trim(); }

  function phoneKey(p) {
    let d = String(p || '').replace(/\D/g, '');
    if (d.indexOf('00') === 0) d = d.slice(2);
    if (d.charAt(0) === '0') d = '20' + d.slice(1);
    return d;
  }

  function todayISO() {
    const d = new Date();
    return d.getFullYear() + '-' + String(d.getMonth() + 1).padStart(2, '0') + '-' + String(d.getDate()).padStart(2, '0');
  }

  function detect(text) { return /^\s*CLINICBACKUP1\s*\{/.test(String(text || '')); }

  function convert(text, fileName) {
    const raw = String(text || '');
    const i = raw.indexOf('{');
    if (i < 0) throw new Error('الملف مش نسخة قديمة صحيحة');
    let parsed;
    try { parsed = JSON.parse(raw.slice(i)); }
    catch (e) { throw new Error('مش قادر أقرا الملف'); }
    const old = parsed.data || parsed;
    const appts = old.appts || [];
    const services = old.services || [];
    const drugs = old.drugs || [];
    const expenses = old.expenses || [];
    const TODAY = todayISO();

    const patients = {};
    const order = [];
    function patientFor(a) {
      const name = clean(a.name) || 'بدون اسم';
      const ph = clean(a.phone);
      const key = phoneKey(ph) || ('name:' + name);
      if (!patients[key]) {
        patients[key] = {
          id: 'pat_' + (phoneKey(ph) || String(a.id || '').replace(/[^0-9a-zA-Z]+/g, '').slice(0, 12)),
          name: name, phone: ph, notes: clean(a.note),
          createdAt: (a.date || '') + 'T00:00:00.000Z'
        };
        order.push(key);
      } else {
        const p = patients[key];
        if (!p.phone && ph) p.phone = ph;
        if (name.length > p.name.length) p.name = name;
      }
      return patients[key];
    }

    const visits = [], payments = [], bookings = [], followups = [];
    let discounts = 0;

    appts.forEach(function (a) {
      const p = patientFor(a);
      const date = a.date || '';
      const items = a.items || [];
      const disc = Number(a.discount || 0);
      let total = 0;
      items.forEach(function (it, idx) {
        const price = Number(it.price || 0);
        total += price;
        visits.push({
          id: 'v_' + (it.id || (String(a.id || '') + idx)),
          patientId: p.id,
          date: it.date || date,
          serviceId: '',
          serviceName: clean(it.treat) || 'خدمة',
          price: price,
          notes: '',
          createdAt: (it.date || date) + 'T00:00:00.000Z'
        });
      });
      if (disc > 0) {
        visits.push({
          id: 'v_disc_' + a.id, patientId: p.id, date: date, serviceId: '',
          serviceName: 'خصم', price: -disc, notes: '',
          createdAt: date + 'T00:00:00.000Z'
        });
        discounts++;
      }
      (a.payments || []).forEach(function (pay, idx) {
        payments.push({
          id: 'pay_' + (pay.id || (String(a.id || '') + idx)),
          patientId: p.id,
          amount: Number(pay.amount || 0),
          date: pay.date || date,
          method: 'كاش', note: '',
          createdAt: (pay.date || date) + 'T00:00:00.000Z'
        });
      });
      if (date >= TODAY) {
        bookings.push({
          id: 'bk_' + a.id, patientId: p.id, patientName: p.name, phone: p.phone,
          serviceId: '', serviceName: items.length ? clean(items[0].treat) : '',
          price: Math.round((total - disc) * 100) / 100,
          date: date, time: clean(a.time) || '16:00', notes: clean(a.note),
          status: a.status === 'pending' ? 'booked' : 'done',
          createdAt: date + 'T00:00:00.000Z'
        });
      }
      const fd = clean(a.followDate);
      if (fd && a.followOn) {
        followups.push({
          id: 'fu_' + a.id, patientId: p.id, date: fd,
          note: 'متابعة من ' + (date || 'زيارة سابقة'),
          done: fd < TODAY
        });
      }
    });

    const seen = {};
    DEFAULT_SERVICES.forEach(function (s) { seen[s.toLowerCase()] = 1; });
    const svcOut = [];
    let skipped = 0;
    services.forEach(function (s) {
      const nm = clean(s.name);
      if (!nm || seen[nm.toLowerCase()]) { skipped++; return; }
      seen[nm.toLowerCase()] = 1;
      svcOut.push({ id: 'svc_' + s.id, name: nm, price: Number(s.price || 0), active: true, order: Number(s.order || 0) });
    });

    const drugOut = [], seenD = {};
    drugs.forEach(function (d) {
      const nm = clean(d.name);
      if (!nm || seenD[nm.toLowerCase()]) return;
      seenD[nm.toLowerCase()] = 1;
      drugOut.push({ id: 'dr_' + d.id, name: nm, dose: '' });
    });

    const expOut = expenses.map(function (e) {
      return {
        id: 'exp_' + e.id, date: e.date || '', category: clean(e.cat) || 'أخرى',
        amount: Number(e.amount || 0), note: clean(e.note),
        createdAt: (e.date || '') + 'T00:00:00.000Z'
      };
    });

    const now = new Date().toISOString();
    const out = {
      version: 1, createdAt: now, updatedAt: now,
      importedFrom: fileName || 'ClinicBackup',
      services: svcOut,
      patients: order.map(function (k) { return patients[k]; }),
      bookings: bookings, visits: visits, payments: payments,
      expenses: expOut, drugs: drugOut, prescriptions: [], followups: followups
    };

    const bal = {};
    visits.forEach(function (v) { bal[v.patientId] = (bal[v.patientId] || 0) + v.price; });
    payments.forEach(function (p) { bal[p.patientId] = (bal[p.patientId] || 0) - p.amount; });
    let outstanding = 0, debtors = 0;
    Object.keys(bal).forEach(function (k) {
      if (bal[k] > 0.5) { outstanding += bal[k]; debtors++; }
    });

    return {
      db: out,
      summary: {
        patients: out.patients.length, visits: visits.length, payments: payments.length,
        bookings: bookings.length, followups: followups.length, services: svcOut.length,
        drugs: drugOut.length, expenses: expOut.length,
        charges: visits.reduce(function (t, v) { return t + v.price; }, 0),
        paid: payments.reduce(function (t, p) { return t + p.amount; }, 0),
        outstanding: outstanding, debtors: debtors,
        discounts: discounts, skippedServices: skipped,
        source: fileName || 'ClinicBackup'
      }
    };
  }

  window.OldBackup = { detect: detect, convert: convert };
})();
