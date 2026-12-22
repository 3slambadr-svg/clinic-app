# تطبيق العيادة — أندرويد نيتف (المصدر)

تطبيق أندرويد أصلي (Java + واجهات أندرويد، من غير WebView) بيقرا ويكتب في **نفس** بيانات صفحة الويب:
Firebase project `clinic-app-8a117`، مسار `clinics/main2`، نفس مجموعات Firestore ونفس قواعد الأمان.

## البناء

```bash
./setup-toolchain.sh     # مرة واحدة: JDK 17 + Android SDK (build-tools 34 + platform 34) في /workspace
./build.sh               # يطلع build/clinic-<version>.apk موقّع
VERSION_NAME=1.0.1 VERSION_CODE=2 ./build.sh
```

المفتاح: `/workspace/apk-build/clinic-release.jks` + `/workspace/apk-build/keystore-password.txt` (سطرين: store ثم key).
**المفتاح مش في الريبو** ولازم يتحفظ: أي APK جديد لازم يتوقّع بنفس المفتاح عشان يتنصب فوق القديم.

## الطبقات والملفات (ملكية ثابتة)

| وحدة | ملفات | بتعمل إيه |
|---|---|---|
| الأساس | `src/com/drbadr/clinic/Fb.java` | Auth REST + Firestore REST: `signIn`, `restore`, `listAll(coll)`, `getDoc(path)`, `create/patch/delete`, ترميز القيم |
| الأساس | `src/com/drbadr/clinic/Store.java` | الذاكرة المحلية: `refresh()`, `get(coll)`, `patient(id)`, `visitsOf/paid/charges/balance`, `bookingsOn(date)`, `create/patch` (بتحدّث الذاكرة على طول) |
| الأساس | `src/com/drbadr/clinic/Session.java`, `U.java`, `MapAdapter.java` | الجلسة، تنسيق (فلوس/تواريخ 12 ساعة/RTL)، أدابتر عام |
| الأساس | `src/com/drbadr/clinic/MainActivity.java` + `res/layout/activity_main.xml` | الشل: توب بار + 4 تابات + التنقل |
| (أ) الدخول | `LoginActivity.java`, `res/layout/activity_login.xml` | دخول بالإيميل + التحقق إن الحساب عضو مفعّل + صلاحيات |
| (ب) المرضى | `MainActivity.PatientsTab`, `PatientActivity.java`, `res/layout/activity_patient.xml`, `item_patient.xml`, `item_row.xml` | قايمة المرضى + ملف المريض (زيارات/مدفوعات/دفعة جديدة) |
| (ج) الحجوزات | `MainActivity.BookingsTab`, `BookingFormActivity.java`, `res/layout/activity_booking_form.xml`, `item_booking.xml`, `item_service_line.xml` | حجوزات اليوم + حجز جديد + حضور/خلص/إلغاء |
| (د) المدفوعات | `MainActivity.PaymentsTab`, `res/layout/dialog_payment.xml` | تحصيل اليوم/الشهر + تسجيل دفعة |
| مشترك | `Dlg.java` | نوافذ: اختيار مريض، دفعة، إجراءات حجز، خلص ودفع، تعديل مريض |

## العقود بين الوحدات (متغيّرش)

```java
// القراءة
List<Map<String,Object>> Store.get(String coll)      // "patients","bookings","visits","payments","discounts","services","followups"
Map<String,Object> Store.patient(String id)
double Store.balance(String patientId)               // visits.price - payments.amount - discounts.amount
boolean Store.can(String perm)                       // "accounts","book","patients","delete",...
// الكتابة (بترجع النتيجة وتحدّث الذاكرة، من غير إعادة تحميل)
Store.create(coll, id, Map data, Store.After after)
Store.patch(coll, id, Map data, Store.After after)
void Store.refresh(Runnable done)
```

## شكل المستندات (زي الويب بالحرف)

- `patients`: `{name, phone, address, notes, createdAt}`
- `bookings`: `{patientId, patientName, phone, items:[{serviceId,name,price}], discount, serviceId, serviceName, price, date:"yyyy-MM-dd", time:"HH:mm", notes, status:"booked|arrived|done|cancelled", by, createdAt}`
- `visits`: `{patientId, date, items, discount, serviceId, serviceName, price, notes, bookingId, createdAt}`
- `payments`: `{patientId, amount, date, method, notes→note, visitId, by, createdAt}`
- `discounts`: `{patientId, amount, date, note, createdAt}`
- `services`: `{name, price, active, order}`
- `users/{uid}`: `{name, email, role:"admin|assistant", perms:{...}, active}`

## قواعد إلزامية

1. **الحدود المجانية**: مفيش سحب دوري (polling). تحميل مرة عند الفتح + تحديث يدوي/بعد 10 دقايق. أي حاجة تزوّد القراءات لازم تتحسب الأول.
2. **الفلوس للمدير بس**: أي رقم فلوس وراه `Store.can("accounts")`.
3. **عربي RTL + 12 ساعة** في كل شاشة.
4. **مفيش AndroidX**: واجهات أندرويد الأصلية بس (البناء من غير Gradle).
5. **صفحة الويب مش بتتلمس**: التطبيق بيقرا ويكتب في نفس المسار، وأي تغيير في الشكل يكون في التطبيق بس.

## النسخ الاحتياطية على درايف (قاعدة ثابتة)

فولدر «Clinic App Backups» في درايف بتاعه فيه نسخ التطبيق. **بنسيب أحدث 3 نسخ بس** — كل نسخة APK ومعاها zip للمصدر المطابق لها بالضبط (من نفس الكوميت في git) — وأي نسخة أقدم بتتحذف حذف نهائي.
- **ممنوع** نلمس نسخ تطبيق الويب (`clinic-backup-*.json`) — القاعدة دي على نسخ التطبيق بس.
- **ممنوع** نحذف النسخة اللي على موبايله دلوقتي، حتى لو مش من التلاتة الأحدث.
