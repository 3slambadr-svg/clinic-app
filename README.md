# عيادة دكتور محمود سعيد بدر — تطبيق إدارة العيادة

تطبيق ويب (PWA) لإدارة عيادة أسنان، عربي بالكامل (RTL)، شغّال على الموبايل والكمبيوتر، وبيشتغل أوفلاين بعد أول فتح.

**من غير أي سيرفر**: البيانات بتتحفظ على الجهاز نفسه (localStorage)، ومفيش أي بيانات بتطلع منه غير لما تطلب إنت (نسخة احتياطية أو مزامنة Drive).

---

## الأقسام

| القسم | بيعمل إيه |
| --- | --- |
| الرئيسية | حجوزات النهاردة، مين مستني ومين في الكرسي، تحصيل النهاردة، إجمالي المديونيات، تنبيه المتأخرين، متابعات قريبة |
| الحجوزات | إضافة/تعديل/إلغاء مواعيد، تسجيل الحضور (وصل → دخل → خلص وحساب)، فلترة بالتاريخ |
| المرضى | ملف كل مريض: الزيارات، المدفوعات، المتابعات، الروشتات، والرصيد |
| الحسابات | أرصدة كل المرضى، المديونيات، تنبيه كل 7 أيام للمتأخرين، تذكير واتساب بضغطة |
| المصروفات | تسجيل مصروفات شهرية حسب النوع + إجمالي الشهر |
| الروشتات | بناء روشتة من قائمة أدوية أو كتابة حرة، طباعة بتنسيق العيادة، وإرسال واتساب |
| التقارير | يوم/أسبوع/شهر/فترة مخصصة: عدد الحالات، أسماء اللي دخلوا، اللي دفعوا، قيمة الخدمات، المصروفات، صافي الربح (بالخدمات وبالكاش)، ورسم بياني |
| الإعدادات | بيانات العيادة، كلمة السر، المساعدين وصلاحياتهم، الخدمات والأسعار، الأدوية، النسخ الاحتياطي، ربط Google Drive، الوضع الليلي |

## الصلاحيات (RBAC)

الأدمن بيضيف المساعدين بإيميلهم وكلمة سر، ويحدد لكل واحد: الحجز، تسجيل الحضور، عرض المرضى، الحسابات، التقارير، تعديل الأسعار، المصروفات، الروشتات، الحذف، الإعدادات. أي صلاحية مش مفعّلة، القسم بتاعها بيختفي من القائمة والزرار بيتشال.

## التقنية

- HTML + CSS + JavaScript عادي (من غير أي framework ولا build step) — الملفات هي اللي بتشتغل زي ما هي.
- `app.js`: الحالة، التخزين، الواجهات، الراوتر، الصلاحيات.
- `drive.js`: مزامنة Google Drive (اختياري، محتاج OAuth Client ID).
- `sw.js` + `manifest.webmanifest`: تشغيل أوفلاين وتثبيت التطبيق على الشاشة الرئيسية.

## هيكل البيانات (Data Schema)

كلها في كائن واحد `clinic_app_db_v1`:

```js
{
  version, createdAt, updatedAt,
  clinic:   { name, subtitle, address, phone, hours },
  settings: { theme, driveClientId, driveSync, lastBackupAt, lastSyncAt, overdueDays },
  users:    [{ id, name, email, role: 'admin'|'assistant', perms{}, salt, hash, active }],
  services: [{ id, name, price, active }],
  patients: [{ id, name, phone, notes, createdAt }],
  bookings: [{ id, patientId, patientName, phone, serviceId, serviceName, price, date, time, notes, status }],
  visits:   [{ id, patientId, date, serviceId, serviceName, price, notes, bookingId }],
  payments: [{ id, patientId, amount, date, method, note }],
  expenses: [{ id, date, category, amount, note }],
  drugs:    [{ id, name, dose }],
  prescriptions: [{ id, patientId, patientName, date, items:[{name,dose}], notes }],
  followups:     [{ id, patientId, date, note, done, cancelled, missedCount, setFrom }]
}
```

**حساب الرصيد**: مجموع أسعار الزيارات − مجموع المدفوعات. المديونية بتتحسب لكل مريض تلقائيًا.
**المتابعة**: الميعاد الجاي بيتحدد بإيده من شاشة الدفع (أو من ملف المريض)، ومفيش مدة تكرار ومفيش ترحيل تلقائي.
المريض أول ما يحضر، المتابعة بتتقفل وتخرج من القايمة والزيارة بتفضل في ملفه. «لم يحضر» بيسجل الغياب بس،
والميعاد بيفضل في يومه وبيبان «متأخر» لحد ما يحدد ميعاد جديد أو يشيله. مفيش متابعة من غير ميعاد محدد.

**تنبيه المتأخرين**: لو الرصيد أكبر من صفر وعدّت 7 أيام (قابلة للتغيير) من آخر حركة (زيارة أو دفعة)، المريض يظهر في التنبيه، والتنبيه بيتكرر كل 7 أيام لحد السداد.

## التشغيل

```bash
python3 -m http.server 8080     # أو أي سيرفر ستاتيك
# افتح http://localhost:8080
```

أول مرة: بتعمل حساب المدير (اسم + إيميل + كلمة سر). بعد كده بتدخل بالإيميل وكلمة السر.

### النشر على GitHub Pages

1. ارفع الملفات على ريبو.
2. Settings → Pages → Source: `Deploy from a branch` → Branch: `main` / root.
3. اللينك هيبقى `https://<user>.github.io/<repo>/`.

## المزامنة مع Google Drive (اختياري)

البيانات بتتزامن عبر ملف واحد `clinic-data.json` في `appDataFolder` (مساحة خاصة بالتطبيق على Drive، مش بتظهر في الملفات العادية).

عشان تفعّلها لازم OAuth Client ID من مشروعك على Google Cloud:

1. [console.cloud.google.com](https://console.cloud.google.com) → مشروع جديد.
2. APIs & Services → Library → فعّل **Google Drive API**.
3. OAuth consent screen → External → ضيف نفسك كـ Test user.
4. Credentials → Create credentials → OAuth client ID → **Web application**.
5. في **Authorized JavaScript origins** ضيف اللينك اللي التطبيق شغال عليه (مثال: `https://3slambadr-svg.github.io`).
6. انسخ الـ Client ID وحطه في الإعدادات → Google Drive → حفظ → ربط الحساب.

**حدود لازم تعرفها**: المزامنة هنا مش لحظية بمعنى WebSocket. الملف بيتحدّث تلقائيًا بعد أي تعديل (بفرق ~5 ثواني) وبيتقرأ لما تفتح التطبيق أو تدوس "مزامنة دلوقتي". لو جهازين عدّلوا في نفس اللحظة، اللي `updatedAt` بتاعه أحدث هو اللي بيكسب، والتاني بيتسأل قبل ما يستبدل. للتعدد الحقيقي في نفس اللحظة محتاج سيرفر.


## المزامنة السحابية (Firebase) — اختيارية

التطبيق بيشتغل في وضعين:

1. **محلي (افتراضي)**: البيانات على الجهاز في `localStorage`. مفيش إعداد مطلوب.
2. **سحابي**: البيانات في Firestore وبتظهر لحظيًا على كل الأجهزة، والدخول بـ Firebase Auth.

التبديل بيحصل بملف `firebase-config.js`: طول ما `window.FIREBASE_CONFIG = null` التطبيق محلي. أول ما تحط فيه إعدادات مشروعك، التطبيق بيشتغل سحابي تلقائيًا.

### خطوات التفعيل

1. Firebase Console → Add project (اسمه مثلًا `clinic-app`).
2. Build → **Authentication** → Get started → Sign-in method → **Email/Password** → Enable.
3. Authentication → Settings → **Authorized domains** → أضف الدومين اللي التطبيق شغال عليه، مثال: `3slambadr-svg.github.io`.
4. Build → **Firestore Database** → Create database → **Production mode** → Location: `europe-west`.
5. Firestore → **Rules** → الصق محتوى [`firestore.rules`](firestore.rules) → Publish.
6. Project settings → Your apps → Web app `</>` → Register → انسخ `firebaseConfig` وحطه في `firebase-config.js`.

### نموذج البيانات في Firestore

```
clinics/main                      { name, subtitle, address, phone, hours, ownerUid }
clinics/main/users/{uid}          { name, email, role: admin|assistant, perms{}, active }
clinics/main/services/{id}
clinics/main/drugs/{id}
clinics/main/patients/{id}
clinics/main/bookings/{id}
clinics/main/visits/{id}
clinics/main/payments/{id}
clinics/main/expenses/{id}
clinics/main/prescriptions/{id}
clinics/main/followups/{id}
```

معرّفات المستندات هي نفس `id` المستخدم في التطبيق، فالبيانات المحلية تتنقل للسحابة من غير ما تتغير.

### الحسابات والصلاحيات في الوضع السحابي

- **الدكتور (الأدمن)**: أول واحد يفتح التطبيق بيعمل حساب (إيميل + كلمة سر) وبينشئ العيادة.
- **المساعد**: بينزّل التطبيق، يختار «مساعد جديد؟ اعمل حساب»، وبعدها مستنده بيتعمل بحالة غير مفعّلة. الدكتور بيوافق عليه من الإعدادات ويحدد صلاحياته.
- **كلمة السر**: بتتغير أو بتترجع من لينك «نسيت كلمة السر» (بيوصل على البريد).
- القواعد في `firestore.rules` هي اللي بتنفّذ الصلاحيات على السيرفر، مش الواجهة بس.

### حدود الخطة المجانية

Firestore Spark: 50 ألف قراءة و20 ألف كتابة و1 جيجا تخزين في اليوم/الشهر — كافية لعيادة صغيرة. لو كبرت، الخطة المدفوعة.

### ملاحظات

- الوضع السحابي بيشتغل أوفلاين كمان (Firestore offline persistence)، والتعديلات بتتزامن لما النت يرجع.
- لو حصل تعارض، آخر كتابة بتكسب (last write wins) على مستوى الحقل.
- ملف Google Drive (`drive.js`) باقي موجود كخيار قديم، لكن الطريق الموصى به للمزامنة هو Firebase.

## النسخ الاحتياطي

الإعدادات → النسخ الاحتياطي → **تنزيل نسخة (JSON)**. ارفع الملف على Drive بنفسك لو عايز. عشان ترجع البيانات: **استيراد نسخة**.

## الخصوصية

مفيش تتبع، مفيش سيرفر، مفيش بيانات بتطلع من الجهاز غير لما تطلب. النسخ الاحتياطي والروشتات بتتولد محليًا.
