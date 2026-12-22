package com.drbadr.clinic;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * نسخة الصفحة القديمة (ClinicBackup-*.txt) → مجموعات التطبيق.
 *
 * نفس تحويل oldbackup.js في الصفحة بالحرف، عشان اللي بيتسترجع يطلع بنفس
 * الأسماء ونفس الأرقام اللي الصفحة كانت هتطلعها.
 *
 * الشكل الحقيقي (من ملفات درايف بتاعته):
 * <pre>
 * CLINICBACKUP1 {"app":"clinic-backup","v":1,"at":"2026-12-18T15:26:28.776Z",
 *   "counts":{"appts":55,"expenses":5,"services":22,"drugs":18},
 *   "data":{"appts":[...],"expenses":[...],"services":[...],"drugs":[...]}}
 * appts[i]: {id,name,phone,addr,date,time,note,status,discount,dunSeen,
 *            items:[{id,price,treat,date}],payments:[{id,amount,date}],
 *            followOn,followDate,followGap,followLog:[...]}
 * services[i]: {id,name,price,order}   drugs[i]: {id,name,cat,order}
 * expenses[i]: {id,date,cat,amount,note}
 * </pre>
 * مفيهاش مستند عيادة (اسم/مواعيد)، فمفيش clinic في الخرج.
 */
final class OldBackup {

    /** DEFAULT_SERVICES في oldbackup.js — الخدمات دي مش بتتكرر عند الاستيراد */
    private static final String[] DEFAULT_SERVICES = {"كشف", "تنظيف جير (الجلسة)", "حشو أطفال", "خلع أطفال",
            "مادة حافظ أسنان", "دعامة تفصيل", "حافظ مسافة", "إعادة معالجة"};

    private OldBackup() { }

    /** البادئة اللي الصفحة القديمة بتحطها قبل الـJSON */
    static final String PREFIX = "CLINICBACKUP1";

    static boolean detect(String text) {
        String t = text == null ? "" : text.trim();
        return t.startsWith(PREFIX) || t.contains("\"clinic-backup\"");
    }

    /**
     * بيحوّل كائن النسخة القديمة لمجموعات التطبيق.
     * بيرمي استثناء لو مفيش أي بيانات معروفة جواه — عشان الاستيراد يقول للمستخدم
     * إن الملف مش مفهوم بدل ما يكتب نص بيانات.
     */
    static JSONObject convert(JSONObject root) throws Exception {
        JSONObject old = root.optJSONObject("data");
        if (old == null) old = root;
        JSONArray appts = arr(old, "appts");
        JSONArray services = arr(old, "services");
        JSONArray drugs = arr(old, "drugs");
        JSONArray expenses = arr(old, "expenses");
        if (appts.length() == 0 && services.length() == 0 && drugs.length() == 0 && expenses.length() == 0) {
            throw new Exception("النسخة القديمة دي مفيهاش بيانات");
        }
        String today = U.todayISO();

        Map<String, JSONObject> patients = new LinkedHashMap<String, JSONObject>();
        List<String> order = new ArrayList<String>();
        JSONArray visits = new JSONArray();
        JSONArray payments = new JSONArray();
        JSONArray bookings = new JSONArray();
        JSONArray followups = new JSONArray();

        for (int i = 0; i < appts.length(); i++) {
            JSONObject a = appts.optJSONObject(i);
            if (a == null) continue;
            String date = a.optString("date", "");
            String name = clean(a.optString("name", ""));
            if (name.isEmpty()) name = "بدون اسم";
            String phone = clean(a.optString("phone", ""));

            // نفس مفتاح المريض في الصفحة: الرقم، ولو مفيش يبقى الاسم
            String key = phoneKey(phone);
            if (key.isEmpty()) key = "name:" + name;
            JSONObject p = patients.get(key);
            if (p == null) {
                String pid = phoneKey(phone);
                if (pid.isEmpty()) pid = a.optString("id", "").replaceAll("[^0-9a-zA-Z]+", "");
                if (pid.length() > 12) pid = pid.substring(0, 12);
                p = new JSONObject();
                p.put("id", "pat_" + pid);
                p.put("name", name);
                p.put("phone", phone);
                p.put("notes", clean(a.optString("note", "")));
                p.put("createdAt", isoDay(date));
                patients.put(key, p);
                order.add(key);
            } else {
                if (p.optString("phone", "").isEmpty() && !phone.isEmpty()) p.put("phone", phone);
                if (name.length() > p.optString("name", "").length()) p.put("name", name);
            }
            String patientId = p.optString("id", "");

            // كل سطر خدمة في الزيارة = زيارة مستقلة (زي الصفحة بالحرف)
            JSONArray items = a.optJSONArray("items");
            double total = 0;
            int count = items == null ? 0 : items.length();
            for (int k = 0; k < count; k++) {
                JSONObject it = items.optJSONObject(k);
                if (it == null) continue;
                double price = it.optDouble("price", 0);
                total += price;
                String itDate = it.optString("date", "");
                if (itDate.isEmpty()) itDate = date;
                String itId = it.optString("id", "");
                if (itId.isEmpty()) itId = a.optString("id", "") + k;
                String treat = clean(it.optString("treat", ""));
                JSONObject v = new JSONObject();
                v.put("id", "v_" + itId);
                v.put("patientId", patientId);
                v.put("date", itDate);
                v.put("serviceId", "");
                v.put("serviceName", treat.isEmpty() ? "خدمة" : treat);
                v.put("price", price);
                v.put("notes", "");
                v.put("createdAt", isoDay(itDate));
                visits.put(v);
            }
            double disc = a.optDouble("discount", 0);
            if (disc > 0) {
                JSONObject v = new JSONObject();
                v.put("id", "v_disc_" + a.optString("id", ""));
                v.put("patientId", patientId);
                v.put("date", date);
                v.put("serviceId", "");
                v.put("serviceName", "خصم");
                v.put("price", -disc);
                v.put("notes", "");
                v.put("createdAt", isoDay(date));
                visits.put(v);
            }

            JSONArray pays = a.optJSONArray("payments");
            int payCount = pays == null ? 0 : pays.length();
            for (int k = 0; k < payCount; k++) {
                JSONObject pay = pays.optJSONObject(k);
                if (pay == null) continue;
                String payId = pay.optString("id", "");
                if (payId.isEmpty()) payId = a.optString("id", "") + k;
                String payDate = pay.optString("date", "");
                if (payDate.isEmpty()) payDate = date;
                JSONObject pm = new JSONObject();
                pm.put("id", "pay_" + payId);
                pm.put("patientId", patientId);
                pm.put("amount", pay.optDouble("amount", 0));
                pm.put("date", payDate);
                pm.put("method", "كاش");
                pm.put("note", "");
                pm.put("createdAt", isoDay(payDate));
                payments.put(pm);
            }

            // الحجز بس للي تاريخه النهاردة أو بعده — اللي فات بقى زيارة
            if (date.compareTo(today) >= 0) {
                String firstTreat = count > 0 && items.optJSONObject(0) != null
                        ? clean(items.optJSONObject(0).optString("treat", "")) : "";
                String time = clean(a.optString("time", ""));
                JSONObject b = new JSONObject();
                b.put("id", "bk_" + a.optString("id", ""));
                b.put("patientId", patientId);
                b.put("patientName", name);
                b.put("phone", phone);
                b.put("serviceId", "");
                b.put("serviceName", firstTreat);
                b.put("price", U.round2(total - disc));
                b.put("date", date);
                b.put("time", time.isEmpty() ? "16:00" : time);
                b.put("notes", clean(a.optString("note", "")));
                b.put("status", "pending".equals(a.optString("status", "")) ? "booked" : "done");
                b.put("createdAt", isoDay(date));
                bookings.put(b);
            }

            String fd = clean(a.optString("followDate", ""));
            if (!fd.isEmpty() && a.optBoolean("followOn", false)) {
                JSONObject f = new JSONObject();
                f.put("id", "fu_" + a.optString("id", ""));
                f.put("patientId", patientId);
                f.put("date", fd);
                f.put("note", "متابعة من " + (date.isEmpty() ? "زيارة سابقة" : date));
                f.put("done", fd.compareTo(today) < 0);
                followups.put(f);
            }
        }

        // الخدمات: الافتراضية مش بتتكرر، والتكرار بالاسم مش بيتكرر
        List<String> seenSvc = new ArrayList<String>();
        for (int i = 0; i < DEFAULT_SERVICES.length; i++) seenSvc.add(lower(DEFAULT_SERVICES[i]));
        JSONArray svcOut = new JSONArray();
        for (int i = 0; i < services.length(); i++) {
            JSONObject s = services.optJSONObject(i);
            if (s == null) continue;
            String nm = clean(s.optString("name", ""));
            if (nm.isEmpty() || seenSvc.contains(lower(nm))) continue;
            seenSvc.add(lower(nm));
            JSONObject o = new JSONObject();
            o.put("id", "svc_" + s.optString("id", ""));
            o.put("name", nm);
            o.put("price", s.optDouble("price", 0));
            o.put("active", true);
            o.put("order", s.optInt("order", 0));
            svcOut.put(o);
        }

        // الأدوية بالاسم بس، من غير جرعة (القديمة مكانتش بتخزن جرعة)
        List<String> seenDrug = new ArrayList<String>();
        JSONArray drugOut = new JSONArray();
        for (int i = 0; i < drugs.length(); i++) {
            JSONObject d = drugs.optJSONObject(i);
            if (d == null) continue;
            String nm = clean(d.optString("name", ""));
            if (nm.isEmpty() || seenDrug.contains(lower(nm))) continue;
            seenDrug.add(lower(nm));
            JSONObject o = new JSONObject();
            o.put("id", "dr_" + d.optString("id", ""));
            o.put("name", nm);
            o.put("dose", "");
            drugOut.put(o);
        }

        JSONArray expOut = new JSONArray();
        for (int i = 0; i < expenses.length(); i++) {
            JSONObject e = expenses.optJSONObject(i);
            if (e == null) continue;
            String cat = clean(e.optString("cat", ""));
            String ed = e.optString("date", "");
            JSONObject o = new JSONObject();
            o.put("id", "exp_" + e.optString("id", ""));
            o.put("date", ed);
            o.put("category", cat.isEmpty() ? "أخرى" : cat);
            o.put("amount", e.optDouble("amount", 0));
            o.put("note", clean(e.optString("note", "")));
            o.put("createdAt", isoDay(ed));
            expOut.put(o);
        }

        JSONArray patOut = new JSONArray();
        for (int i = 0; i < order.size(); i++) patOut.put(patients.get(order.get(i)));

        JSONObject out = new JSONObject();
        out.put("patients", patOut);
        out.put("visits", visits);
        out.put("payments", payments);
        out.put("bookings", bookings);
        out.put("followups", followups);
        out.put("services", svcOut);
        out.put("drugs", drugOut);
        out.put("expenses", expOut);
        // نفس اللي الصفحة بتحطه في db.settings.lastOldImportAt — علامة إن ده تحويل قديم
        out.put("importedFrom", "ClinicBackup");
        return out;
    }

    private static JSONArray arr(JSONObject o, String key) {
        JSONArray a = o.optJSONArray(key);
        return a == null ? new JSONArray() : a;
    }

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("\\s+", " ").trim();
    }

    /** نفس phoneKey في الصفحة: 01xxxxxxxxx → 201xxxxxxxxx */
    private static String phoneKey(String p) {
        String d = (p == null ? "" : p).replaceAll("\\D", "");
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("0")) d = "20" + d.substring(1);
        return d;
    }

    private static String isoDay(String date) {
        return (date == null ? "" : date) + "T00:00:00.000Z";
    }

    private static String lower(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }
}
