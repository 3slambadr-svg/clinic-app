'use strict';
/* ============================================================================
   حالات الاختبار. كل حالة: هوية (as) + عملية (read / write+fields / del) +
   المتوقع (expect: allow أو deny).
   الحالات مكتوبة على الإصلاحات الأمنية المطلوبة في فرع security/rules:
     audit · حدود المبالغ · الخصم ≤ السعر · perms فاضية عند التسجيل ·
     إنشاء العيادة بإيميل الدكتور · سد ثغرة التسعير · والشغل العادي بيعدّي.
   ========================================================================== */

const { str, num, bool, map, list } = require('./values.js');

/* ------------------------------- identities ------------------------------ */
const identities = {
  admin: { uid: 'doc1', claims: { email: '3slambadr@gmail.com' } },
  asstFull: { uid: 'asstFull', claims: { email: 'asst.full@clinic.test' } },
  asstBook: { uid: 'asstBook', claims: { email: 'asst.book@clinic.test' } },
  asstOff: { uid: 'asstOff', claims: { email: 'asst.off@clinic.test' } },
  asstDental: { uid: 'asstDental', claims: { email: 'asst.dental@clinic.test' } },
  stranger: { uid: 'stranger1', claims: { email: 'someone@else.test' } },
  adminNoEmail: { uid: 'doc1', claims: {} },
};

const perms = (keys) => map(keys.reduce((o, k) => (o[k] = bool(true), o), {}));
const FULL_PERMS = ['book', 'checkin', 'patients', 'accounts', 'delete', 'prescribe', 'expenses', 'reports', 'prices', 'settings'];
const BOOK_PERMS = ['book', 'checkin', 'patients', 'prescribe'];

/* -------------------------------- fixtures ------------------------------- */
const seed = [
  { path: 'clinics/main2', fields: { name: str('عيادة'), subtitle: str('عيادة أسنان'), ownerUid: str('doc1') } },
  { path: 'clinics/main2/users/doc1', fields: { name: str('دكتور'), email: str('3slambadr@gmail.com'), role: str('admin'), active: bool(true), perms: map({}) } },
  { path: 'clinics/main2/users/asstFull', fields: { name: str('مساعد كامل'), email: str('asst.full@clinic.test'), role: str('assistant'), active: bool(true), perms: perms(FULL_PERMS) } },
  { path: 'clinics/main2/users/asstBook', fields: { name: str('مساعد حجز'), email: str('asst.book@clinic.test'), role: str('assistant'), active: bool(true), perms: perms(BOOK_PERMS) } },
  // مساعد عنده مفتاح الأسنان بس (بدون فلوس)
  { path: 'clinics/main2/users/asstDental', fields: { name: str('مساعد أسنان'), email: str('asst.dental@clinic.test'), role: str('assistant'), active: bool(true), perms: perms(BOOK_PERMS.concat(['dentalEdit'])) } },
  { path: 'clinics/main2/users/asstOff', fields: { name: str('مساعد موقوف'), email: str('asst.off@clinic.test'), role: str('assistant'), active: bool(false), perms: perms(BOOK_PERMS) } },

  { path: 'clinics/main2/services/s1', fields: { name: str('كشف'), price: num(100) } },
  { path: 'clinics/main2/services/s2', fields: { name: str('حشو'), price: num(300) } },

  { path: 'clinics/main2/patients/p1', fields: { name: str('مريض واحد'), phone: str('01000000000') } },
  // مستندات للمريض مخصصة لاختبارات الأسنان (كل اختبار على مستنده، زي باقي الملف)
  { path: 'clinics/main2/patients/pd-name', fields: { name: str('اسم قديم'), phone: str('01000000000') } },
  { path: 'clinics/main2/patients/pd-dental-no', fields: { name: str('مريض'), phone: str('01000000000') } },
  { path: 'clinics/main2/patients/pd-dental-yes', fields: { name: str('مريض'), phone: str('01000000000') } },
  { path: 'clinics/main2/patients/pd-mixed', fields: { name: str('مريض'), phone: str('01000000000') } },
  { path: 'clinics/main2/patients/pd-admin', fields: { name: str('مريض'), phone: str('01000000000') } },
  { path: 'clinics/main2/patients/pd-book', fields: { name: str('مريض'), phone: str('01000000000') } },
  { path: 'clinics/main2/bookings/bk1', fields: { patientId: str('p1'), serviceId: str('s1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01'), status: str('queued') } },
  { path: 'clinics/main2/visits/vs1', fields: { patientId: str('p1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01') } },
  { path: 'clinics/main2/payments/pay1', fields: { patientId: str('p1'), amount: num(100), date: str('2027-01-01'), method: str('cash') } },
  { path: 'clinics/main2/payments/paydel', fields: { patientId: str('p1'), amount: num(50), date: str('2027-01-01'), method: str('cash') } },
  { path: 'clinics/main2/expenses/ex1', fields: { amount: num(50), date: str('2027-01-01'), type: str('كهربا') } },
  { path: 'clinics/main2/discounts/ds1', fields: { patientId: str('p1'), amount: num(10), date: str('2027-01-01') } },
  { path: 'clinics/main2/prescriptions/rx1', fields: { patientId: str('p1'), drugs: list([]), date: str('2027-01-01') } },
  { path: 'clinics/main2/followups/fu1', fields: { patientId: str('p1'), date: str('2027-01-05') } },
  // مستند لكل اختبار تعديل، عشان اختبار فاشل ما يلوّثش مستند اختبار تاني
  { path: 'clinics/main2/bookings/bk-u1', fields: { patientId: str('p1'), serviceId: str('s1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01'), status: str('queued') } },
  { path: 'clinics/main2/bookings/bk-u2', fields: { patientId: str('p1'), serviceId: str('s1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01'), status: str('queued') } },
  { path: 'clinics/main2/bookings/bk-u3', fields: { patientId: str('p1'), serviceId: str('s1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01'), status: str('queued') } },
  { path: 'clinics/main2/visits/vs-u1', fields: { patientId: str('p1'), price: num(100), discount: num(0), items: list([]), date: str('2027-01-01') } },
  { path: 'clinics/main2/payments/pay-u1', fields: { patientId: str('p1'), amount: num(100), date: str('2027-01-01'), method: str('cash') } },
  { path: 'clinics/main2/expenses/ex-u1', fields: { amount: num(50), date: str('2027-01-01'), type: str('كهربا') } },
  { path: 'clinics/main2/discounts/ds-u1', fields: { patientId: str('p1'), amount: num(10), date: str('2027-01-01') } },
  { path: 'clinics/main2/audit/aud1', fields: { byUid: str('asstBook'), kind: str('login'), at: str('2027-01-01T05:00:00Z') } },

  // عيادتين إضافيتين عشان نختبر إنشاء مستند المدير الأول من غير ما نلمس main2
  { path: 'clinics/side1', fields: { name: str('عيادة ٢'), ownerUid: str('doc1') } },
  { path: 'clinics/side2', fields: { name: str('عيادة ٣'), ownerUid: str('doc1') } },
];

/* ------------------------------ doc builders ----------------------------- */
const auditLine = (uid, extra) => Object.assign({
  byUid: str(uid),
  kind: str('login'),
  at: str('2027-01-01T05:00:00Z'),
  byName: str('مساعد'),
}, extra || {});

const booking = (o) => Object.assign({ patientId: str('p1'), date: str('2027-01-01'), status: str('queued'), items: list([]), discount: num(0) }, o);
const payment = (o) => Object.assign({ patientId: str('p1'), date: str('2027-01-01'), method: str('cash') }, o);
const visit = (o) => Object.assign({ patientId: str('p1'), date: str('2027-01-01'), items: list([]), discount: num(0) }, o);
const expense = (o) => Object.assign({ date: str('2027-01-01'), type: str('مصاريف') }, o);
const discount = (o) => Object.assign({ patientId: str('p1'), date: str('2027-01-01') }, o);

/* --------------------------------- groups -------------------------------- */
const groups = [
  {
    name: '١. سجل التدقيق audit',
    tests: [
      { name: 'مساعد يكتب سطر تدقيق باسمه (byUid) — يتسمح', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/audit/a-asst', fields: auditLine('asstBook') },
      { name: 'مساعد يكتب سطر تدقيق باسم حد تاني — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/audit/a-forge', fields: auditLine('doc1') },
      { name: 'مساعد من غير سطر byUid خالص — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/audit/a-nouid', fields: { kind: str('login') } },
      { name: 'أدمن يكتب سطر تدقيق باسمه — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/audit/a-admin', fields: auditLine('doc1') },
      { name: 'مساعد يقرا سجل التدقيق — يترفض', as: 'asstBook', expect: 'deny', read: 'clinics/main2/audit/aud1' },
      { name: 'مساعد عنده كل الصلاحيات يقرا التدقيق — يترفض', as: 'asstFull', expect: 'deny', read: 'clinics/main2/audit/aud1' },
      { name: 'أدمن يقرا سجل التدقيق — يتسمح', as: 'admin', expect: 'allow', read: 'clinics/main2/audit/aud1' },
      { name: 'أدمن يعدّل سطر تدقيق — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/audit/aud1', fields: auditLine('asstBook', { kind: str('edited') }) },
      { name: 'أدمن يمسح سطر تدقيق — يترفض', as: 'admin', expect: 'deny', del: 'clinics/main2/audit/aud1' },
      { name: 'مساعد يمسح سطر تدقيق — يترفض', as: 'asstFull', expect: 'deny', del: 'clinics/main2/audit/a-asst' },
      { name: 'واحد من برا العيادة يكتب سطر تدقيق — يترفض', as: 'stranger', expect: 'deny', create: true, write: 'clinics/main2/audit/a-out', fields: auditLine('stranger1') },
    ]
  },
  {
    name: '٢. المبالغ: سالب / ضخم / مش رقم / خصم على بنود',
    tests: [
      { name: 'حجز بسعر سالب — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/bookings/bk-neg', fields: booking({ price: num(-1) }) },
      { name: 'حجز بسعر 100001 — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/bookings/bk-huge', fields: booking({ price: num(100001) }) },
      { name: 'حجز بسعر 100000 (الحد) — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-max', fields: booking({ price: num(100000) }) },
      { name: 'حجز بسعر نص (مش رقم) — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/bookings/bk-str', fields: booking({ price: str('500') }) },
      { name: 'حجز بخصم سالب — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/bookings/bk-negdisc', fields: booking({ price: num(100), discount: num(-1) }) },
      // في الحجز كمان price = الصافي بعد الخصم (app.js:6357-6365): بنود ١٠٠٠ وخصم ٦٠٠ = price ٤٠٠.
      { name: 'حجز بخصم ٦٠٠ على بنود ١٠٠٠ (price ٤٠٠) — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-disc600', fields: booking({ price: num(400), discount: num(600), items: list([{ mapValue: { fields: { name: str('حشو'), price: num(1000) } } }]) }) },
      { name: 'حجز بخصم = السعر (100/100) — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-eqdisc', fields: booking({ price: num(100), discount: num(100) }) },
      { name: 'زيارة بسعر سالب — تترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/visits/vs-neg', fields: visit({ price: num(-5) }) },
      // في الزيارة price = الصافي بعد الخصم و discount = الخصم من الإجمالي (app.js:6401-6408)،
      // فخصم أكبر من الصافي طبيعي لأي خصم فوق النص. اللي بيتحقق هو الحدود والحساب الصح.
      { name: 'زيارة بخصم ١٠٠ على إجمالي ٤٠٠ (price ٣٠٠ / discount ١٠٠) — تتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/visits/vs-net1', fields: visit({ price: num(300), discount: num(100) }) },
      { name: 'زيارة مجانية: price ٠ و discount ٤٠٠ (كل الإجمالي) — تتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/visits/vs-free1', fields: visit({ price: num(0), discount: num(400) }) },
      { name: 'زيارة بخصم سالب — تترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/visits/vs-negdisc', fields: visit({ price: num(100), discount: num(-1) }) },
      { name: 'دفعة بمبلغ سالب — تترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/payments/pay-neg', fields: payment({ amount: num(-50) }) },
      { name: 'دفعة بمبلغ مليار — تترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/payments/pay-huge', fields: payment({ amount: num(1000000000) }) },
      { name: 'دفعة بمبلغ 100000 (الحد) — تتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/payments/pay-max', fields: payment({ amount: num(100000) }) },
      { name: 'مصروف بمبلغ سالب — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/expenses/ex-neg', fields: expense({ amount: num(-1) }) },
      { name: 'مصروف بمبلغ 999999 — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/expenses/ex-huge', fields: expense({ amount: num(999999) }) },
      { name: 'خصم بمبلغ سالب — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/discounts/ds-neg', fields: discount({ amount: num(-10) }) },
      { name: 'خصم بمبلغ 200000 — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/main2/discounts/ds-huge', fields: discount({ amount: num(200000) }) },
      { name: 'تعديل حجز لسعر سالب — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/bookings/bk-u1', fields: booking({ serviceId: str('s1'), price: num(-1) }) },
      { name: 'تعديل دفعة لمبلغ ضخم — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/payments/pay-u1', fields: payment({ amount: num(5000000) }) },
      { name: 'تعديل مصروف لمبلغ سالب — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/expenses/ex-u1', fields: expense({ amount: num(-3) }) },
      { name: 'تعديل خصم لمبلغ سالب — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/discounts/ds-u1', fields: discount({ amount: num(-1) }) },
      { name: 'تعديل زيارة لسعر سالب — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/visits/vs-u1', fields: visit({ price: num(-1), discount: num(0) }) },
      { name: 'تعديل زيارة لخصم سالب — يترفض', as: 'admin', expect: 'deny', write: 'clinics/main2/visits/vs-u1', fields: visit({ price: num(100), discount: num(-1) }) },
    ]
  },
  {
    name: '٣. تسجيل مساعد جديد: perms فاضية',
    tests: [
      { name: 'مساعد جديد يسجّل نفسه بـ perms فاضية — يتسمح', as: { uid: 'new1', claims: { email: 'new1@clinic.test' } }, expect: 'allow', create: true, write: 'clinics/main2/users/new1', fields: { name: str('جديد'), email: str('new1@clinic.test'), role: str('assistant'), active: bool(false), perms: map({}) } },
      { name: 'تسجيل بـ perms فيها حسابات — يترفض', as: { uid: 'new2', claims: { email: 'new2@clinic.test' } }, expect: 'deny', create: true, write: 'clinics/main2/users/new2', fields: { name: str('جديد'), email: str('new2@clinic.test'), role: str('assistant'), active: bool(false), perms: perms(['accounts']) } },
      { name: 'تسجيل بـ perms فيها مسح — يترفض', as: { uid: 'new3', claims: { email: 'new3@clinic.test' } }, expect: 'deny', create: true, write: 'clinics/main2/users/new3', fields: { name: str('جديد'), email: str('new3@clinic.test'), role: str('assistant'), active: bool(false), perms: perms(['delete']) } },
      { name: 'تسجيل مساعد مفعّل من أول مرة — يترفض', as: { uid: 'new4', claims: { email: 'new4@clinic.test' } }, expect: 'deny', create: true, write: 'clinics/main2/users/new4', fields: { name: str('جديد'), email: str('new4@clinic.test'), role: str('assistant'), active: bool(true), perms: map({}) } },
      { name: 'واحد يسجّل نفسه أدمن — يترفض', as: { uid: 'new5', claims: { email: 'new5@clinic.test' } }, expect: 'deny', create: true, write: 'clinics/main2/users/new5', fields: { name: str('جديد'), email: str('new5@clinic.test'), role: str('admin'), active: bool(true), perms: map({}) } },
      { name: 'تسجيل بإيميل مش بتاع صاحب التوكن — يترفض', as: { uid: 'new6', claims: { email: 'new6@clinic.test' } }, expect: 'deny', create: true, write: 'clinics/main2/users/new6', fields: { name: str('جديد'), email: str('someone.else@clinic.test'), role: str('assistant'), active: bool(false), perms: map({}) } },
      { name: 'صاحب العيادة ينشئ مستند المدير الأول بـ perms فاضية — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/side1/users/doc1', fields: { name: str('دكتور'), email: str('3slambadr@gmail.com'), role: str('admin'), active: bool(true), perms: map({}) } },
      { name: 'مستند مدير أول بـ perms مليانة — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/side2/users/doc1', fields: { name: str('دكتور'), email: str('3slambadr@gmail.com'), role: str('admin'), active: bool(true), perms: perms(['accounts']) } },
    ]
  },
  {
    name: '٤. إنشاء عيادة جديدة',
    tests: [
      { name: 'الدكتور (3slambadr@gmail.com) ينشئ عيادة — يتسمح', as: 'admin', expect: 'allow', create: true, write: 'clinics/newclinic1', fields: { name: str('عيادة جديدة'), ownerUid: str('doc1') } },
      { name: 'مساعد بإيميل تاني ينشئ عيادة — يترفض', as: 'asstFull', expect: 'deny', create: true, write: 'clinics/newclinic2', fields: { name: str('عيادة'), ownerUid: str('asstFull') } },
      { name: 'واحد من برا ينشئ عيادة — يترفض', as: 'stranger', expect: 'deny', create: true, write: 'clinics/newclinic3', fields: { name: str('عيادة'), ownerUid: str('stranger1') } },
      { name: 'الدكتور ينشئ عيادة وهو مش المالك فيها — يترفض', as: 'admin', expect: 'deny', create: true, write: 'clinics/newclinic4', fields: { name: str('عيادة'), ownerUid: str('someoneelse') } },
      { name: 'توكن من غير إيميل ينشئ عيادة — يترفض', as: 'adminNoEmail', expect: 'deny', create: true, write: 'clinics/newclinic5', fields: { name: str('عيادة'), ownerUid: str('doc1') } },
    ]
  },
  {
    name: '٥. الشغل العادي بيعدّي',
    tests: [
      { name: 'أدمن يعمل حجز بسعر القايمة', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-ok1', fields: booking({ serviceId: str('s1'), price: num(100) }) },
      { name: 'مساعد بحسابات يسجّل دفعة', as: 'asstFull', expect: 'allow', create: true, write: 'clinics/main2/payments/pay-ok1', fields: payment({ amount: num(150) }) },
      { name: 'مساعد بحسابات يسجّل زيارة بخصم أقل من السعر', as: 'asstFull', expect: 'allow', create: true, write: 'clinics/main2/visits/vs-ok1', fields: visit({ price: num(300), discount: num(50) }) },
      { name: 'مساعد بمصروفات يسجّل مصروف', as: 'asstFull', expect: 'allow', create: true, write: 'clinics/main2/expenses/ex-ok1', fields: expense({ amount: num(75) }) },
      { name: 'مساعد بحسابات يعمل خصم على الملف', as: 'asstFull', expect: 'allow', create: true, write: 'clinics/main2/discounts/ds-ok1', fields: discount({ amount: num(20) }) },
      { name: 'مساعد بروشتة يكتب روشتة', as: 'asstFull', expect: 'allow', create: true, write: 'clinics/main2/prescriptions/rx-ok1', fields: { patientId: str('p1'), drugs: list([str('Augmentin')]), date: str('2027-01-01') } },
      { name: 'مساعد حجز يعمل ملف مريض جديد', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/patients/p-new1', fields: { name: str('مريض جديد'), phone: str('01111111111') } },
      { name: 'مساعد حجز يعمل حجز من غير سعر', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-zero1', fields: booking({ price: num(0) }) },
      { name: 'مساعد حجز يعمل حجز بسعر القايمة بالحرف', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-list1', fields: booking({ serviceId: str('s1'), price: num(100) }) },
      { name: 'مساعد حجز يعمل حجز بسعر خدمة تانية من القايمة', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/bookings/bk-list2', fields: booking({ serviceId: str('s2'), price: num(300) }) },
      { name: 'مساعد حجز يعدّل حالة حجز من غير ما يلمس الفلوس', as: 'asstBook', expect: 'allow', write: 'clinics/main2/bookings/bk-u2', fields: booking({ serviceId: str('s1'), price: num(100), status: str('done') }) },
      { name: 'أدمن يعدّل حجز ويسعّره', as: 'admin', expect: 'allow', write: 'clinics/main2/bookings/bk-ok1', fields: booking({ serviceId: str('s1'), price: num(120) }) },
      { name: 'أدمن يعمل متابعة', as: 'admin', expect: 'allow', create: true, write: 'clinics/main2/followups/fu-ok1', fields: { patientId: str('p1'), date: str('2027-02-01') } },
      { name: 'مساعد بحسابات يقرا المدفوعات', as: 'asstFull', expect: 'allow', read: 'clinics/main2/payments/pay1' },
      { name: 'أدمن يقرا سجل التدقيق (تأكيد تاني)', as: 'admin', expect: 'allow', read: 'clinics/main2/audit/a-admin' },
      { name: 'عضو يقرا مستند العيادة (الاسم والمواعيد)', as: 'asstBook', expect: 'allow', read: 'clinics/main2' },
      { name: 'مساعد بحسابات ومسح يمسح دفعة', as: 'asstFull', expect: 'allow', del: 'clinics/main2/payments/paydel' },
    ]
  },
  {
    name: '٦. الفلوس والصلاحيات: اللي المفروض يتمنع',
    tests: [
      { name: 'مساعد من غير حسابات يقرا دفعة — يترفض', as: 'asstBook', expect: 'deny', read: 'clinics/main2/payments/pay1' },
      { name: 'مساعد من غير حسابات يقرا زيارة — يترفض', as: 'asstBook', expect: 'deny', read: 'clinics/main2/visits/vs1' },
      { name: 'مساعد من غير حسابات يقرا خصم — يترفض', as: 'asstBook', expect: 'deny', read: 'clinics/main2/discounts/ds1' },
      { name: 'مساعد من غير حسابات يسجّل دفعة — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/payments/pay-no', fields: payment({ amount: num(100) }) },
      { name: 'مساعد من غير حسابات يعمل خصم — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/discounts/ds-no', fields: discount({ amount: num(30) }) },
      { name: 'مساعد من غير مصروفات يسجّل مصروف — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/expenses/ex-no', fields: expense({ amount: num(40) }) },
      { name: 'مساعد موقوف يقرا المرضى — يترفض', as: 'asstOff', expect: 'deny', read: 'clinics/main2/patients/p1' },
      { name: 'ثغرة التسعير: مساعد حجز يعمل حجز 3000 على خدمة سعرها 100 — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/bookings/bk-cheat', fields: booking({ serviceId: str('s1'), price: num(3000) }) },
      { name: 'مساعد حجز يرفع سعر حجز موجود — يترفض', as: 'asstBook', expect: 'deny', write: 'clinics/main2/bookings/bk-u3', fields: booking({ serviceId: str('s1'), price: num(500), status: str('queued') }) },
      { name: 'واحد من برا يقرا المرضى — يترفض', as: 'stranger', expect: 'deny', read: 'clinics/main2/patients/p1' },
    ]
  },
  {
    name: '٨. خريطة الأسنان وخطة العلاج (مفتاح dentalEdit)',
    tests: [
      { name: 'مساعد يعدّل اسم المريض — يتسمح', as: 'asstBook', expect: 'allow', write: 'clinics/main2/patients/pd-name', fields: { name: str('اسم جديد'), phone: str('01000000000') } },
      { name: 'مساعد من غير المفتاح يكتب dental — يترفض', as: 'asstBook', expect: 'deny', write: 'clinics/main2/patients/pd-dental-no', fields: { name: str('مريض'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('caries') }) }) } },
      { name: 'مساعد عنده dentalEdit يكتب dental — يتسمح', as: 'asstDental', expect: 'allow', write: 'clinics/main2/patients/pd-dental-yes', fields: { name: str('مريض'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('caries') }) }) } },
      { name: 'طلب فيه dental + الاسم مع بعض من غير المفتاح — يترفض كله', as: 'asstBook', expect: 'deny', write: 'clinics/main2/patients/pd-mixed', fields: { name: str('اسم متغيّر'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('filling') }) }) } },
      { name: 'أدمن يكتب dental من غير المفتاح — يتسمح (الأدمن دايمًا)', as: 'admin', expect: 'allow', write: 'clinics/main2/patients/pd-admin', fields: { name: str('مريض'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('crown') }) }) } },
      { name: 'مساعد عنده book بس يعدّل اسم المريض — يتسمح', as: 'asstBook', expect: 'allow', write: 'clinics/main2/patients/pd-book', fields: { name: str('اسم تاني'), phone: str('01000000000') } },
      { name: 'book permission creates ordinary patient', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/patients/p-create-basic', fields: { name: str('Demo patient'), phone: str('01000000000') } },
      { name: 'book permission cannot create patient with dental map', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/patients/p-create-dental-no', fields: { name: str('Demo patient'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('caries') }) }) } },
      { name: 'dentalEdit permission can create patient with dental map', as: 'asstDental', expect: 'allow', create: true, write: 'clinics/main2/patients/p-create-dental-yes', fields: { name: str('Demo patient'), phone: str('01000000000'), dental: map({ teeth: map({ '18': str('caries') }) }) } },
    ]
  },
  {
    name: '٧. أجهزة الإشعارات وقايمة المستخدمين',
    tests: [
      { name: 'عضو يسجّل جهازه هو (devices/{uid}_x) — يتسمح', as: 'asstBook', expect: 'allow', create: true, write: 'clinics/main2/devices/asstBook_abc123', fields: { token: str('fcm-token'), platform: str('android') } },
      { name: 'عضو يسجّل جهاز باسم عضو تاني — يترفض', as: 'asstBook', expect: 'deny', create: true, write: 'clinics/main2/devices/asstFull_abc123', fields: { token: str('fcm-token'), platform: str('android') } },
      { name: 'عضو يقرا مستنده هو في قايمة المستخدمين — يتسمح', as: 'asstBook', expect: 'allow', read: 'clinics/main2/users/asstBook' },
      { name: 'عضو يقرا مستند عضو تاني — يترفض', as: 'asstBook', expect: 'deny', read: 'clinics/main2/users/asstFull' },
      { name: 'أدمن يقرا مستندات المستخدمين — يتسمح', as: 'admin', expect: 'allow', read: 'clinics/main2/users/asstFull' },
    ]
  },
];

module.exports = { seed, identities, groups };
