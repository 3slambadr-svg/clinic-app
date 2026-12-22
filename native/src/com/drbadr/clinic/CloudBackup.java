package com.drbadr.clinic;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * نسخة احتياطية في نفس قاعدة البيانات السحابية — نفس صيغة الصفحة بالحرف
 * (backup.js: runBackup / restore): مستند في backups/{id} فيه البيانات الوصفية،
 * والأجزاء في backups/{id}/parts/{i} كل جزء نص واحد.
 */
final class CloudBackup {

    /** نفس ترتيب الصفحة (BackupCore.BACKUP_COLLS) */
    static final String[] COLLS = {
            "services", "drugs", "patients", "bookings", "visits", "payments", "expenses",
            "prescriptions", "followups", "discounts", "stores", "supplies", "storePays"
    };

    static final int CHUNK = 600000;
    static final int KEEP = 15;

    private CloudBackup() { }

    static String gzipB64(String json) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        GZIPOutputStream gz = new GZIPOutputStream(bos);
        gz.write(json.getBytes(StandardCharsets.UTF_8));
        gz.close();
        return Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP);
    }

    /** نسخ الصفحة مكتوبة gzip+base64 — بنفكها هنا عشان الاسترجاع يقراها. */
    static String decodePayload(String codec, String payload) throws Exception {
        if (payload == null) throw new Exception("نسخة فاضية");
        if (!"gzip+b64".equals(codec)) return payload;
        byte[] bytes = Base64.decode(payload, Base64.DEFAULT);
        java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(
                new java.io.ByteArrayInputStream(bytes));
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = gz.read(buf)) > 0) bos.write(buf, 0, n);
        gz.close();
        return new String(bos.toByteArray(), StandardCharsets.UTF_8);
    }

    /** لقطة كاملة من كل المجموعات — نفس شكل نسخة الصفحة، من غير ضغط. */
    static String snapshotJson() throws Exception {
        JSONObject snap = new JSONObject();
        int total = 0;
        for (String coll : COLLS) {
            List<Map<String, Object>> rows = Fb.listAll(coll);
            JSONArray arr = new JSONArray();
            for (Map<String, Object> r : rows) {
                if (r == null) continue;
                arr.put(new JSONObject(r));
            }
            snap.put(coll, arr);
            total += arr.length();
        }
        if (total == 0) throw new Exception("مفيش بيانات كفاية");
        Map<String, Object> clinic = Store.clinic == null ? new LinkedHashMap<String, Object>() : Store.clinic;
        snap.put("clinic", new JSONObject(clinic));
        snap.put("records", total);
        snap.put("takenAt", U.isoNow());
        return snap.toString();
    }

    /** ينزّل ملف JSON بكل البيانات في مجلد التنزيلات، ويرجّع اسم الملف. */
    static String exportFile(android.content.Context ctx) throws Exception {
        String json = snapshotJson();
        String name = "clinic-backup-" + U.isoNow().replace("-", "").replace(":", "").replace("T", "-") + ".json";
        if (name.length() > 40) name = name.substring(0, 40) + ".json";
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            android.content.ContentValues cv = new android.content.ContentValues();
            cv.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, name);
            cv.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/json");
            cv.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,
                    android.os.Environment.DIRECTORY_DOWNLOADS);
            android.net.Uri uri = ctx.getContentResolver()
                    .insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
            if (uri == null) throw new Exception("مش قادر أكتب في التنزيلات");
            java.io.OutputStream os = ctx.getContentResolver().openOutputStream(uri);
            if (os == null) throw new Exception("مش قادر أكتب الملف");
            os.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            os.close();
        } else {
            java.io.File dir = ctx.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS);
            if (dir == null) dir = ctx.getFilesDir();
            java.io.File f = new java.io.File(dir, name);
            java.io.FileOutputStream fo = new java.io.FileOutputStream(f);
            fo.write(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            fo.close();
        }
        return name;
    }

    static String create(String by) throws Exception {
        JSONObject snap = new JSONObject(snapshotJson());
        Map<String, Object> counts = new LinkedHashMap<>();
        int total = 0;
        for (String coll : COLLS) {
            JSONArray arr = snap.optJSONArray(coll);
            counts.put(coll, arr == null ? 0 : arr.length());
            total += arr == null ? 0 : arr.length();
        }

        String payload = gzipB64(snap.toString());
        String createdAt = U.isoNow();
        String stamp = createdAt.replace("-", "").replace(":", "");
        if (stamp.length() > 14) stamp = stamp.substring(0, 14);
        String id = "bk_" + stamp + "_" + Long.toString(System.currentTimeMillis() % 100000, 36);
        int parts = Math.max(1, (payload.length() + CHUNK - 1) / CHUNK);

        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("id", id);
        meta.put("createdAt", createdAt);
        meta.put("encoding", "gzip+b64");
        meta.put("parts", parts);
        meta.put("bytes", payload.length());
        meta.put("records", total);
        meta.put("counts", counts);
        meta.put("by", by == null ? "" : by);
        meta.put("app", "clinic-android");
        // المستند بيتكتب الأول «ناقصة»: لو أي جزء فشل، النسخة تفضل متعلّمة ناقصة وما تتعرضش
        // للاسترجاع، وما نمسحش نسخة سليمة عشانها.
        meta.put("complete", false);
        Fb.create("backups", id, meta);

        try {
            for (int i = 0; i < parts; i++) {
                int from = i * CHUNK;
                int to = Math.min(payload.length(), from + CHUNK);
                Map<String, Object> part = new LinkedHashMap<>();
                part.put("data", payload.substring(from, to));
                Fb.createDoc("clinics/" + Fb.CLINIC + "/backups/" + id + "/parts", part);
            }
        } catch (Exception e) {
            Map<String, Object> failed = new LinkedHashMap<>();
            failed.put("complete", false);
            failed.put("failedAt", U.isoNow());
            failed.put("error", Fb.errMsg(e));
            Fb.patch("backups", id, failed);
            throw e;
        }
        Map<String, Object> done = new LinkedHashMap<>();
        done.put("complete", true);
        done.put("completedAt", U.isoNow());
        Fb.patch("backups", id, done);

        try { rotate(); } catch (Exception ignore) { }
        return id;
    }

    /**
     * النسخ اللي اتكتبت قبل تصحيح الوقت: createdAt كان وقت الجهاز ومكتوب وراه Z.
     * بنطرح فرق التوقيت مرة واحدة ونعلّم عليها tzFixed عشان ما تتكررش.
     */
    static void fixLegacyTimes() {
        try {
            int offsetMin = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000;
            if (offsetMin == 0) return;
            List<Map<String, Object>> all = Fb.listAll("backups");
            for (Map<String, Object> b : all) {
                if (!"clinic-android".equals(U.s(b, "app"))) continue;
                if (U.s(b, "tzFixed").length() > 0) continue;
                String created = U.s(b, "createdAt");
                long ms = U.isoMillis(created);
                if (ms <= 0) continue;
                java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
                f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                Map<String, Object> patch = new LinkedHashMap<String, Object>();
                patch.put("createdAt", f.format(new java.util.Date(ms - offsetMin * 60000L)));
                patch.put("tzFixed", "1");
                Fb.patch("backups", U.s(b, "id"), patch);
            }
        } catch (Exception ignore) { }
    }

    /** نسخة تلقائية أول ما يفتح التطبيق: لو آخر نسخة أقدم من 12 ساعة. المدير بس. */
    static String maybeAuto(String by) throws Exception {
        List<Map<String, Object>> all = Fb.listAll("backups");
        String newest = "";
        for (Map<String, Object> b : all) {
            String at = U.s(b, "createdAt");
            if (at.compareTo(newest) > 0 && U.n(b, "records") > 0) newest = at;
        }
        if (!newest.isEmpty()) {
            long at = isoMillis(newest);
            if (at > 0 && System.currentTimeMillis() - at < 12L * 60L * 60L * 1000L) return null;
        }
        return create(by);
    }

    static long isoMillis(String iso) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            if (iso.length() >= 19) return f.parse(iso.substring(0, 19)).getTime();
        } catch (Exception ignore) { }
        return 0;
    }

    static void rotate() throws Exception {
        List<Map<String, Object>> all = Fb.listAll("backups");
        Collections.sort(all, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        // الدوران بيتجاهل النسخ الناقصة: مش بنمسح نسخة سليمة عشان نسخة ما كملتش
        List<Map<String, Object>> good = new java.util.ArrayList<>();
        for (Map<String, Object> b : all) if (!Boolean.FALSE.equals(b.get("complete"))) good.add(b);
        for (int i = KEEP; i < good.size(); i++) deleteBackup(U.s(good.get(i), "id"));
    }

    static void deleteBackup(String id) throws Exception {
        if (id == null || id.isEmpty()) return;
        String base = "clinics/" + Fb.CLINIC + "/backups/" + id;
        try {
            List<Map<String, Object>> parts = Fb.listDocsAt(base + "/parts");
            for (Map<String, Object> p : parts) Fb.deleteDoc(base + "/parts/" + U.s(p, "id"));
        } catch (Exception ignore) { }
        Fb.delete("backups", id);
    }

    static String read(String id) throws Exception {
        Map<String, Object> meta = Fb.getDoc("clinics/" + Fb.CLINIC + "/backups/" + id);
        if (meta == null || U.s(meta, "id").isEmpty()) throw new Exception("النسخة مش موجودة");
        int parts = (int) Math.round(U.n(meta, "parts"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts; i++) {
            Map<String, Object> p = Fb.getDoc("clinics/" + Fb.CLINIC + "/backups/" + id + "/parts/" + i);
            String data = p == null ? "" : U.s(p, "data");
            if (data.isEmpty()) throw new Exception("جزء ناقص من النسخة رقم " + i);
            sb.append(data);
        }
        String enc = U.s(meta, "encoding");
        if ("gzip+b64".equals(enc)) {
            byte[] bytes = Base64.decode(sb.toString(), Base64.DEFAULT);
            java.util.zip.GZIPInputStream gz = new java.util.zip.GZIPInputStream(
                    new java.io.ByteArrayInputStream(bytes));
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = gz.read(buf)) > 0) bos.write(buf, 0, n);
            gz.close();
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
        return sb.toString();
    }

    /** استرجاع: بيكتب نسخة فوق البيانات الحالية، وبيمسح أي مستند مش موجود فيها. */
    static int[] restore(String id) throws Exception {
        // النسخة الناقصة ما بتترجعش: بتفشل في النص وبتسيب الداتا مخلوطة
        Map<String, Object> meta = Fb.getDoc("clinics/" + Fb.CLINIC + "/backups/" + id);
        if (meta != null && Boolean.FALSE.equals(meta.get("complete"))) {
            throw new Exception("النسخة دي ما كملتش — ناقصة ومش بتنفع للاسترجاع");
        }
        return restoreFromJson(read(id));
    }

    /**
     * يقرا أي شكل نسخة اتشاف، وكل شكل ليه مساره الصريح:
     *   1) نسخة التطبيق / نسخة الصفحة على درايف: {collections..., clinic, records?, takenAt?}
     *   2) تصدير الصفحة «تنزيل نسخة (JSON)»: JSON.stringify(db) — نفس المجموعات + settings/users
     *      ونسخة، ومفيش records.
     *   3) ملف الصفحة على درايف: gzip+base64 (مش JSON خام).
     *   4) نسخة الصفحة القديمة (ClinicBackup-*.txt): «CLINICBACKUP1 {app,data:{appts,services,drugs,expenses}}»
     *      — بتتحوّل بمجموعاتها القديمة عن طريق OldBackup (نفس oldbackup.js في الصفحة).
     * بيرجع كائن فيه الكولكشنات + clinic (لو موجود) + records (عدد السجلات اللي هتتكتب فعلاً).
     * لو الشكل مش معروف بيرمي استثناء قبل أي كتابة.
     */
    static JSONObject normalize(String raw) throws Exception {
        String text = raw == null ? "" : raw.trim();
        if (text.startsWith("\uFEFF")) text = text.substring(1).trim();
        if (text.startsWith(OldBackup.PREFIX)) text = text.substring(OldBackup.PREFIX.length()).trim();
        if (text.isEmpty()) throw new Exception("الملف فاضي");
        JSONObject obj = null;
        if (text.startsWith("{")) {
            try {
                obj = new JSONObject(text);
            } catch (Exception e) {
                throw new Exception("الملف مش JSON سليم");
            }
        } else {
            // gzip + base64 (شكل نسخ الصفحة على درايف)
            try {
                byte[] gz = android.util.Base64.decode(text.replaceAll("\\s", ""), android.util.Base64.DEFAULT);
                java.util.zip.GZIPInputStream in = new java.util.zip.GZIPInputStream(
                        new java.io.ByteArrayInputStream(gz));
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
                in.close();
                obj = new JSONObject(new String(bos.toByteArray(), "UTF-8"));
            } catch (Exception e) {
                throw new Exception("الملف مش JSON ولا نسخة مضغوطة");
            }
        }
        // شكل الصفحة القديمة: {app:"clinic-backup", data:{appts,...}} — بيتحوّل لمجموعات التطبيق
        JSONObject oldData = obj.optJSONObject("data");
        if ("clinic-backup".equals(obj.optString("app", ""))
                || (oldData != null && oldData.optJSONArray("appts") != null)) {
            obj = OldBackup.convert(obj);
        } else {
            // لفّات شائعة: data / snapshot / records (لو كان كائن)
            for (String wrap : new String[]{"data", "snapshot", "backup"}) {
                JSONObject inner = obj.optJSONObject(wrap);
                if (inner != null && !hasCollections(obj)) obj = inner;
            }
            JSONObject recObj = obj.optJSONObject("records");
            if (recObj != null && hasCollections(recObj)) obj = recObj;
        }
        // مفيش ولا مجموعة معروفة؟ الملف مش نسخة — بنقول كده بدل ما نكتب صفر سجلات
        if (!hasCollections(obj)) throw new Exception("الملف مش نسخة من التطبيق ولا من الصفحة");
        // العدد بيتحسب من اللي هنكتبه فعلاً، مش من رقم مكتوب في الملف
        int total = 0;
        for (String c : COLLS) {
            JSONArray arr = obj.optJSONArray(c);
            if (arr != null) total += arr.length();
        }
        obj.put("records", total);
        return obj;
    }

    /** فيه أي كولكشن معروف على المستوى الأول؟ */
    private static boolean hasCollections(JSONObject o) {
        for (String c : COLLS) if (o.optJSONArray(c) != null) return true;
        return false;
    }

    /**
     * نفس الاسترجاع لكن من نص JSON مباشرة (ملف مستورد).
     * القراءة والتحقق بيخلصوا قبل أول كتابة: ملف مش مفهوم = مفيش أي تغيير.
     * ولو الكتابة نفسها فشلت في النص، كل اللي اتغيّر بيترجع زي ما كان (rollback).
     */
    static int[] restoreFromJson(String json) throws Exception {
        JSONObject data = normalize(json);
        // خطة كاملة: المجموعات اللي في الملف + تحقق من كل سطر
        List<String> colls = new ArrayList<>();
        Map<String, List<Map<String, Object>>> plan = new LinkedHashMap<>();
        for (String coll : COLLS) {
            JSONArray arr = data.optJSONArray(coll);
            if (arr == null) continue;
            List<Map<String, Object>> rows = new ArrayList<>();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) throw new Exception("سطر مش مفهوم في «" + coll + "»");
                Map<String, Object> row = new LinkedHashMap<>();
                java.util.Iterator<String> it = o.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    row.put(k, o.get(k));
                }
                if (U.s(row, "id").isEmpty()) throw new Exception("سطر من غير معرّف في «" + coll + "» — الملف ناقص");
                rows.add(row);
            }
            colls.add(coll);
            plan.put(coll, rows);
        }
        if (colls.isEmpty()) throw new Exception("الملف مفيهوش أي مجموعة بيانات معروفة");

        // الوضع الحالي بيتقرا قبل أي كتابة — عشان الرجوع يبقى ممكن
        Map<String, List<Map<String, Object>>> before = new LinkedHashMap<>();
        for (String coll : colls) before.put(coll, Fb.listAll(coll));
        Map<String, Object> prevClinic = null;
        try { prevClinic = Fb.getDoc("clinics/" + Fb.CLINIC); } catch (Exception ignore) { }

        int written = 0, deleted = 0;
        try {
            // الترتيب: كل الجديد الأول، والحذف في الآخر — فلو فشل حاجة، القديم لسه موجود
            List<String[]> toDelete = new ArrayList<>();
            for (String coll : colls) {
                List<String> keep = new ArrayList<>();
                for (Map<String, Object> row : plan.get(coll)) {
                    String id = U.s(row, "id");
                    keep.add(id);
                    Map<String, Object> fields = new LinkedHashMap<>(row);
                    fields.remove("id");
                    Fb.patch(coll, id, fields);
                    written++;
                }
                for (Map<String, Object> cur : before.get(coll)) {
                    String cid = U.s(cur, "id");
                    if (cid.isEmpty() || keep.contains(cid)) continue;
                    toDelete.add(new String[]{coll, cid});
                }
            }
            // الحذف بعد نجاح كل الكتابات
            for (String[] pair : toDelete) {
                Fb.delete(pair[0], pair[1]);
                deleted++;
            }
        JSONObject cl = data.optJSONObject("clinic");
        if (cl != null) {
            Map<String, Object> cm = new LinkedHashMap<>();
            java.util.Iterator<String> cit = cl.keys();
            while (cit.hasNext()) {
                String k = cit.next();
                if ("id".equals(k)) continue;
                cm.put(k, cl.get(k));
            }
            if (!cm.isEmpty()) Fb.patchDoc("clinics/" + Fb.CLINIC, cm);
        }
        return new int[]{written, deleted};
        } catch (Exception e) {
            // فشل في النص: بنرجّع كل حاجة زي ما كانت بدل ما نسيب الداتا نص-متغيّرة
            String back = rollback(before, prevClinic);
            String why = e.getMessage() == null ? "الاستيراد فشل" : e.getMessage();
            throw new Exception(why + back);
        }
    }

    /**
     * رجوع بعد فشل في نص الاستيراد: كل مستند كان موجود بيرجع ببياناته القديمة،
     * وأي مستند اتكتب جديد بيتشال. بيرجع نص يتضاف لرسالة الخطأ.
     */
    private static String rollback(Map<String, List<Map<String, Object>>> before, Map<String, Object> prevClinic) {
        int bad = 0;
        for (String coll : before.keySet()) {
            List<Map<String, Object>> keep = before.get(coll);
            List<String> ids = new ArrayList<>();
            for (Map<String, Object> row : keep) ids.add(U.s(row, "id"));
            for (Map<String, Object> row : keep) {
                String id = U.s(row, "id");
                if (id.isEmpty()) continue;
                Map<String, Object> fields = new LinkedHashMap<>(row);
                fields.remove("id");
                if (fields.isEmpty()) continue;
                // مسح + كتابة: كده أي حقل زاد في المحاولة الفاشلة يختفي كمان
                try {
                    Fb.delete(coll, id);
                    Fb.patch(coll, id, fields);
                } catch (Exception e) {
                    bad++;
                }
            }
            try {
                for (Map<String, Object> cur : Fb.listAll(coll)) {
                    String cid = U.s(cur, "id");
                    if (!cid.isEmpty() && !ids.contains(cid)) Fb.delete(coll, cid);
                }
            } catch (Exception e) {
                bad++;
            }
        }
        if (prevClinic != null && !prevClinic.isEmpty()) {
            try {
                Map<String, Object> back = new LinkedHashMap<>(prevClinic);
                back.remove("id");
                if (!back.isEmpty()) Fb.patchDoc("clinics/" + Fb.CLINIC, back);
            } catch (Exception e) {
                bad++;
            }
        }
        // الرجوع نفسه ممكن يفشل لو الشبكة واقعة — بنقول كده بصراحة بدل ما نوهم حد
        if (bad > 0) return " — ومحاولة الرجوع فشلت في " + bad + " حاجة، راجع البيانات";
        return " — والبيانات رجعت زي ما كانت";
    }
}
