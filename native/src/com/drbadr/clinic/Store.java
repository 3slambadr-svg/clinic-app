package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** الذاكرة المحلية: نفس مجموعات تطبيق الويب تحت clinics/main2 */
public class Store {

    public static final String[] COLLS = {
            "patients", "bookings", "visits", "payments", "discounts", "services", "followups",
            "prescriptions", "drugs", "supplies", "stores", "storePays", "expenses"
    };

    static final Map<String, List<Map<String, Object>>> D = new HashMap<>();
    public static Map<String, Object> clinic = new LinkedHashMap<>();
    public static Map<String, Object> me = new LinkedHashMap<>();

    public static volatile boolean ok = true;
    public static volatile boolean busy = false;
    public static volatile String err = "";
    public static volatile long lastSync = 0;

    static final List<Runnable> listeners = new ArrayList<>();

    /** المجموعات اللي اتحملت فعلاً من السحابة — عشان ensure() ميعملش قراءة كل مرة */
    static final java.util.Set<String> LOADED =
            java.util.Collections.synchronizedSet(new java.util.HashSet<String>());

    /* ── صندوق الصادر ─────────────────────────────────────────────────────────────────────
     * نفس فكرة ClinicOutbox في الصفحة: أي كتابة السحابة رفضتها (نت مقطوع أو تعذر مؤقت)
     * بتتحفظ على الجهاز وبتتطبق في الذاكرة على طول، وبتتبعت لوحدها أول ما الشبكة ترجع.
     * من غير كده، تعديل في العيادة والنت ضعيف بيتبخر من غير ما حد يحس.
     */
    private static android.content.Context appCtx;
    static final String OB_PREFS = "clinic_outbox";
    static final String OB_KEY = "queue";

    /** لازم تتنادى مرة واحدة من الشل عند الفتح. */
    public static void attach(android.content.Context ctx) {
        if (ctx != null && appCtx == null) appCtx = ctx.getApplicationContext();
    }

    static synchronized org.json.JSONArray outbox() {
        if (appCtx == null) return new org.json.JSONArray();
        try {
            String raw = appCtx.getSharedPreferences(OB_PREFS, 0).getString(OB_KEY, "");
            if (raw == null || raw.isEmpty()) return new org.json.JSONArray();
            return new org.json.JSONArray(raw);
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    static synchronized void outboxSave(org.json.JSONArray arr) {
        if (appCtx == null) return;
        appCtx.getSharedPreferences(OB_PREFS, 0).edit().putString(OB_KEY, arr.toString()).apply();
    }

    static final String FAILED_KEY = "failed";

    /** اللي السحابة رفضته نهائيًا: محفوظ بالسبب، ومش بيتمسح لوحده أبدًا. */
    static synchronized org.json.JSONArray failed() {
        if (appCtx == null) return new org.json.JSONArray();
        try {
            String raw = appCtx.getSharedPreferences(OB_PREFS, 0).getString(FAILED_KEY, "");
            if (raw == null || raw.isEmpty()) return new org.json.JSONArray();
            return new org.json.JSONArray(raw);
        } catch (Exception e) {
            return new org.json.JSONArray();
        }
    }

    static synchronized void failedSave(org.json.JSONArray arr) {
        if (appCtx == null) return;
        appCtx.getSharedPreferences(OB_PREFS, 0).edit().putString(FAILED_KEY, arr.toString()).apply();
    }

    public static int failedCount() { return failed().length(); }

    /** بيفضل في القايمة بالسبب — بياناته ما بتترميش. */
    static void failedAdd(org.json.JSONObject item, String reason) {
        org.json.JSONArray arr = failed();
        try {
            item.put("reason", reason == null ? "" : reason);
            item.put("failedAt", System.currentTimeMillis());
            arr.put(item);
        } catch (Exception ignore) { }
        failedSave(arr);
    }

    /** «جرّب تاني»: اللي فشل بيرجع الطابور من جديد. */
    public static int retryFailed() {
        org.json.JSONArray fails = failed();
        if (fails.length() == 0) return 0;
        org.json.JSONArray q = outbox();
        for (int i = 0; i < fails.length(); i++) {
            try {
                org.json.JSONObject o = fails.optJSONObject(i);
                if (o == null) continue;
                org.json.JSONObject copy = new org.json.JSONObject(o.toString());
                copy.remove("reason");
                copy.remove("failedAt");
                q.put(copy);
            } catch (Exception ignore) { }
        }
        outboxSave(q);
        failedSave(new org.json.JSONArray());
        fire();
        return fails.length();
    }

    /** عدد الكتابات المستنية النت — الشل بيعرضه في التوب بار. */
    public static int outboxCount() {
        return outbox().length();
    }

    static void outboxAdd(String op, String coll, String id, Map<String, Object> data) {
        outboxAdd(op, coll, id, data, null);
    }

    /**
     * نسخة الطابور مع شرط النسخة: التعديل اللي اتعمل أوفلاين بيتسجل مع الـupdateTime
     * اللي كان معاه، فلما يطلع للسحابة بيقدر يعرف إن الصفحة عدّلت السجل في الوقت ده.
     */
    static void outboxAdd(String op, String coll, String id, Map<String, Object> data, String updateTime) {
        if (appCtx == null) return;
        try {
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("op", op);
            o.put("coll", coll);
            o.put("id", id);
            if (updateTime != null && !updateTime.isEmpty()) o.put("ut", updateTime);
            if (data != null) o.put("data", new org.json.JSONObject(data));
            org.json.JSONArray arr = outbox();
            arr.put(o);
            outboxSave(arr);
        } catch (Exception ignored) { }
    }

    /** بتحاول تبعت كل اللي في الصندوق بالترتيب، وبتقف عند أول واحد بيفشل. */
    public static void flushOutbox(final Runnable after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                org.json.JSONArray arr = outbox();
                int sent = 0;
                int merged = 0;
                for (int i = 0; i < arr.length(); i++) {
                    org.json.JSONObject o = arr.optJSONObject(i);
                    if (o == null) { arr = removeAt(arr, i); i--; continue; }
                    try {
                        String op = o.optString("op");
                        String coll = o.optString("coll");
                        String id = o.optString("id");
                        org.json.JSONObject d = o.optJSONObject("data");
                        Map<String, Object> data = d == null ? null : toMapJson(d);
                        if ("create".equals(op)) Fb.create(coll, id, data);
                        else if ("patch".equals(op)) {
                            String ut = o.optString("ut", "");
                            if (ut.isEmpty()) {
                                Fb.patch(coll, id, data);
                            } else {
                                try {
                                    Fb.patch(coll, id, data, ut);
                                } catch (Exception conflict) {
                                    // الصفحة (أو جهاز تاني) عدّلت السجل بعد ما التعديل ده اتعمل:
                                    // بنقرا النسخة الجديدة وبنعيد تطبيق حقولنا عليها — دمج مش كتابة فوق حد
                                    if (!String.valueOf(conflict.getMessage()).contains("FAILED_PRECONDITION")) throw conflict;
                                    Map<String, Object> fresh = Fb.getDoc(
                                            "clinics/" + Fb.CLINIC + "/" + coll + "/" + id);
                                    if (fresh == null) {
                                        // السجل اتشال من الطرف التاني — منكتبش سجل شبح
                                        failedAdd(o, "السجل اتشال من جهاز تاني قبل ما التعديل يطلع");
                                        arr = removeAt(arr, i);
                                        i--;
                                        continue;
                                    }
                                    Fb.patch(coll, id, data, U.s(fresh, "_updateTime"));
                                    merged++;
                                }
                            }
                        }
                        else if ("delete".equals(op)) Fb.delete(coll, id);
                        else if ("clinic".equals(op)) Fb.patchDoc("clinics/" + Fb.CLINIC, data);
                        arr = removeAt(arr, i);
                        i--;
                        sent++;
                    } catch (Exception e) {
                        String m = Fb.errMsg(e);
                        // إعادة create لسجل إحنا كتبناه قبل كذا (رد الشبكة ضاع): السجل موجود فعلًا،
                        // مش فشل ومش تكرار — بنشيله من الطابور بهدوء.
                        if ("create".equals(o.optString("op")) && createAlreadyLanded(m)) {
                            arr = removeAt(arr, i);
                            i--;
                            sent++;
                            continue;
                        }
                        if (permanentFailure(e, m)) {
                            // مرفوض نهائي: بيتنقل لقايمة فشل ظاهرة بالسبب — ما بيترميش
                            org.json.JSONObject item = arr.optJSONObject(i);
                            if (item != null) failedAdd(item, m);
                            arr = removeAt(arr, i);
                            i--;
                            continue;
                        }
                        break; // لسه مفيش نت — نسيب الباقي زي ما هو
                    }
                }
                final int fSent = sent;
                final int fMerged = merged;
                outboxSave(arr);
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fMerged > 0) {
                            // الصدق: التعديل طلع، بس اتدمج مع تعديل تاني — بنقولها مش بنسكت
                            ErrLog.add("outbox", "اتدمج " + fMerged + " تعديل مع تغيير من الصفحة");
                            if (appCtx != null) {
                                android.widget.Toast.makeText(appCtx,
                                        "تعديلاتك طلعت — واتدمجت مع تعديلات اتعملت من الصفحة في نفس الوقت",
                                        android.widget.Toast.LENGTH_LONG).show();
                            }
                        }
                        if (fSent > 0) fire();
                        if (after != null) after.run();
                    }
                });
            }
        });
    }

    /**
     * الفشل الدائم بيتعرف من كود الخطأ الأصلي، مش من النص العربي.
     * PERMISSION_DENIED وNOT_FOUND وINVALID_ARGUMENT وFAILED_PRECONDITION مش هتنجح بالتكرار.
     */
    /** «موجود بالفعل» على إعادة create = الطلب ده وصل قبل كذا. */
    static boolean createAlreadyLanded(String error) {
        if (error == null) return false;
        return error.contains("ALREADY_EXISTS") || error.contains("409");
    }

    static boolean permanentFailure(Exception e, String arabic) {
        String raw = String.valueOf(e == null ? "" : e.getMessage());
        String all = raw + " " + (arabic == null ? "" : arabic);
        String[] marks = {"PERMISSION_DENIED", "NOT_FOUND", "INVALID_ARGUMENT", "FAILED_PRECONDITION",
                "ALREADY_EXISTS", "UNAUTHENTICATED", "400", "401", "403", "404", "409", "412"};
        for (String k : marks) if (all.contains(k)) return true;
        return false;
    }

    static org.json.JSONArray removeAt(org.json.JSONArray arr, int idx) {
        org.json.JSONArray out = new org.json.JSONArray();
        for (int i = 0; i < arr.length(); i++) if (i != idx) out.put(arr.opt(i));
        return out;
    }

    @SuppressWarnings("unchecked")
    /**
     * من JSON لكائنات جافا — بعمق. قبل كده الـnested كان بيتسلم كـJSONObject/JSONArray
     * وFb.enc مالهاش فرع ليهم فبيكتبهم نص، فزيارة اتسجلت أوفلاين توصل الصفحة و«items» نص.
     */
    static Map<String, Object> toMapJson(org.json.JSONObject o) {
        Map<String, Object> m = new LinkedHashMap<>();
        java.util.Iterator<String> it = o.keys();
        while (it.hasNext()) {
            String k = it.next();
            m.put(k, plain(o.opt(k)));
        }
        return m;
    }

    static Object plain(Object v) {
        if (v instanceof org.json.JSONObject) return toMapJson((org.json.JSONObject) v);
        if (v instanceof org.json.JSONArray) {
            org.json.JSONArray a = (org.json.JSONArray) v;
            List<Object> out = new ArrayList<>();
            for (int i = 0; i < a.length(); i++) out.add(plain(a.opt(i)));
            return out;
        }
        return v;
    }

    /* ── المستخدمين (شاشة الإعدادات: طلبات الانضمام والصلاحيات) ──────────────────────────── */

    static volatile long usersAt = 0;

    /** قايمة المستخدمين — للمدير بس. كاش 10 دقايق عشان شاشة الإعدادات متنزّلش كل مرة. */
    public static void loadUsers(final After after) {
        boolean fresh = System.currentTimeMillis() - usersAt < 10L * 60L * 1000L
                && !get("users").isEmpty();
        if (fresh) {
            if (after != null) after.done(true, "");
            return;
        }
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    List<Map<String, Object>> l = Fb.listAll("users");
                    synchronized (D) { D.put("users", l); LOADED.add("users"); }
                    usersAt = System.currentTimeMillis();
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        fire();
                        // قراءة مش كتابة: النتيجة الحقيقية، ومفيش «مستني يبعت للسحابة» هنا
                        if (after != null) after.done(fe == null, fe == null ? "" : fe);
                    }
                });
            }
        });
    }

    public static List<Map<String, Object>> users() {
        return get("users");
    }

    /** تعديل مستند العيادة (الاسم، الموبايل، المواعيد، إعدادات التنبيه). */
    public static void patchClinic(final Map<String, Object> data, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    Fb.patchDoc("clinics/" + Fb.CLINIC, data);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) {
                            clinic.putAll(data);
                            fire();
                            if (after != null) after.done(true, "");
                        } else {
                            clinic.putAll(data);
                            outboxAdd("clinic", "", "", data);
                            pendingToast();
                            fire();
                            if (after != null) after.done(true, QUEUED_NOTE);
                        }
                    }
                });
            }
        });
    }

    /** كلام الصفحة نفسه لما الكتابة تتحفظ على الجهاز ومتوصلش للسحابة. */
    static void pendingToast() {
        if (appCtx == null) return;
        Fb.MAIN.post(new Runnable() {
            @Override public void run() {
                android.widget.Toast.makeText(appCtx,
                        "اتحفظ على الجهاز — لسه ما وصلش للسحابة، هيتبعت لوحده",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
    }

    public static void addListener(Runnable r) {
        synchronized (listeners) { if (!listeners.contains(r)) listeners.add(r); }
    }

    public static void removeListener(Runnable r) {
        synchronized (listeners) { listeners.remove(r); }
    }

    static void fire() {
        List<Runnable> copy;
        synchronized (listeners) { copy = new ArrayList<>(listeners); }
        for (Runnable r : copy) {
            try { r.run(); } catch (Exception ignored) { }
        }
    }

    public static List<Map<String, Object>> get(String coll) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            return l == null ? new ArrayList<Map<String, Object>>() : new ArrayList<>(l);
        }
    }

    // ------------------------------------------------------------ تحميل

    public interface After { void done(boolean success, String error); }

    static String[] collsToLoad() {
        List<String> l = new ArrayList<>();
        l.add("patients");
        l.add("bookings");
        l.add("services");
        l.add("followups");
        // المصروفات كانت مش بتتحمل خالص: شاشة المصروفات كانت بتقرا Store.get("expenses")
        // ومالقيتش حاجة، فطلعت «مفيش مصروفات» و«إجمالي الشهر 0» والبيانات موجودة على السحابة.
        if (can("expenses")) l.add("expenses");
        // collections الفلوس بتتحمل للمدير بس — توفير في القراءات وحدود فايربيز المجانية
        if (can("accounts") || can("reports")) {
            l.add("visits");
            l.add("payments");
            l.add("discounts");
        }
        // الروشتات: بقت تتحمل من الأول عشان حذف المريض ما يسيبش روشتات معلّقة
        l.add("prescriptions");
        return l.toArray(new String[0]);
    }

    /**
     * تحميل مجموعة عند الحاجة — للشاشات اللي مجموعاتها مش في collsToLoad (الروشتات، الأدوية،
     * المستلزمات، الاستورات). بتتحمل مرة واحدة وبعدها تفضل في الذاكرة، وبعدها بنبعت للمستمعين.
     */
    public static void ensure(final String coll, final After after) {
        if (coll == null || coll.isEmpty()) {
            if (after != null) after.done(true, "");
            return;
        }
        boolean have;
        synchronized (D) { have = LOADED.contains(coll) || D.containsKey(coll); }
        if (have) {
            if (after != null) after.done(true, "");
            return;
        }
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    List<Map<String, Object>> l = Fb.listAll(coll);
                    synchronized (D) {
                        D.put(coll, l);
                        LOADED.add(coll);
                    }
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        fire();
                        if (after != null) after.done(true, "");
                    }
                });
            }
        });
    }

    public static void refresh(final Runnable after) {
        if (busy) { if (after != null) after.run(); return; }
        busy = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    for (String c : collsToLoad()) {
                        List<Map<String, Object>> l = Fb.listAll(c);
                        synchronized (D) { D.put(c, l); LOADED.add(c); }
                    }
                    Map<String, Object> cl = Fb.getDoc("clinics/" + Fb.CLINIC);
                    if (cl != null) clinic = cl;
                    if (Fb.uid() != null) {
                        Map<String, Object> u = Fb.getDoc("clinics/" + Fb.CLINIC + "/users/" + Fb.uid());
                        if (u != null) me = u;
                    }
                    ok = true;
                    err = "";
                } catch (Exception e) {
                    ok = false;
                    error = Fb.errMsg(e);
                    err = error;
                }
                busy = false;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) lastSync = System.currentTimeMillis();
                        fire();
                        if (after != null) after.run();
                        if (fe == null && outboxCount() > 0) flushOutbox(null);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ كتابة

    /** بعد أي كتابة ناجحة: بنحدّث الذاكرة على طول من غير إعادة تحميل كاملة (توفير قراءات) */
    static void applyLocal(String coll, String id, Map<String, Object> data, boolean replace) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            if (l == null) { l = new ArrayList<>(); D.put(coll, l); }
            for (int i = 0; i < l.size(); i++) {
                if (id.equals(U.s(l.get(i), "id"))) {
                    if (replace) l.set(i, data);
                    else l.get(i).putAll(data);
                    return;
                }
            }
            // تعديل على سجل مش موجود في الذاكرة: مبنضيفوش. السجل اتشال من جهاز تاني —
            // لو ضفناه هنا هيبقى سجل شبح من غير id، والصفحة بترفض وتقول «حدّث وجرّب تاني».
            if (replace) l.add(data);
        }
    }

    public static void create(final String coll, final String id, final Map<String, Object> data, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try { Fb.create(coll, id, data); } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        Map<String, Object> local = new LinkedHashMap<>(data);
                        local.put("id", id);
                        applyLocal(coll, id, local, true);
                        boolean exists = fe != null && (fe.contains("ALREADY_EXISTS") || fe.contains("409"));
                        if (fe == null) {
                            lastSync = System.currentTimeMillis();
                        } else if (!exists) {
                            // اتسجل على الجهاز وهيتنط لوحده — النداء بيقول الحقيقة
                            outboxAdd("create", coll, id, local);
                            pendingToast();
                        }
                        fire();
                        // ok = اتحفظ بشكل دائم (سحابة أو طابور)، والرسالة تقول الحقيقة.
                        // لكن موجود بالفعل (ALREADY_EXISTS) = فشل حقيقي: الطرف التاني سبقنا.
                        if (after != null) {
                            if (exists) after.done(false, "مسجل بالفعل — حد تاني سبق");
                            else after.done(true, fe == null ? "" : QUEUED_NOTE);
                        }
                    }
                });
            }
        });
    }

    /** رسالة موحّدة لما الكتابة توصل الطابور بدل السحابة. */
    static final String QUEUED_NOTE = "اتحفظ على الجهاز — مستني يتبعت للسحابة";

    public static void patch(final String coll, final String id, final Map<String, Object> data, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                Exception caught = null;
                // شرط النسخة: لو السجل في الذاكرة معاه _updateTime بنبعته، فالتعديل على
                // نسخة قديمة يترفض بدل ما يكتب فوق تعديل حد تاني
                String expect = null;
                synchronized (D) {
                    List<Map<String, Object>> rows = D.get(coll);
                    if (rows != null) {
                        for (Map<String, Object> r : rows) {
                            if (id.equals(U.s(r, "id"))) { expect = U.s(r, "_updateTime"); break; }
                        }
                    }
                }
                final String expectUt = expect;
                try {
                    Fb.patch(coll, id, data, expectUt);
                } catch (Exception e) {
                    if (String.valueOf(e.getMessage()).contains("FAILED_PRECONDITION")) {
                        // حد تاني عدّل السجل بعد قراءتنا: بنقرا النسخة الجديدة وبنعيد
                        // تطبيق حقولنا عليها مرة واحدة — دمج مش كتابة فوق حد
                        try {
                            Map<String, Object> fresh = Fb.getDoc("clinics/" + Fb.CLINIC + "/" + coll + "/" + id);
                            String freshUt = fresh == null ? null : U.s(fresh, "_updateTime");
                            Fb.patch(coll, id, data, freshUt == null ? null : freshUt);
                        } catch (Exception e2) {
                            error = Fb.errMsg(e2);
                            caught = e2;
                        }
                    } else {
                        error = Fb.errMsg(e);
                        caught = e;
                    }
                }
                final String fe = error;
                final Exception fEx = caught;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        // ١) تعارض النسخة: بنفحص الاستثناء الأصلي (FAILED_PRECONDITION في جسم الرد)
                        boolean conflict = fEx != null && String.valueOf(fEx.getMessage()).contains("FAILED_PRECONDITION");
                        if (conflict) {
                            // منكتبش فوق تعديل حد تاني، ومنغيّرش الشاشة بردو
                            refresh(null);
                            if (after != null) after.done(false, "حد تاني عدّل السجل ده — حمّله تاني");
                            return;
                        }
                        // ٢) بعد كده بنطبّق محليًا (الكتابة اتقبلت أو رايحة الطابور)
                        applyLocal(coll, id, data, false);
                        if (fe == null) {
                            // النسخة القديمة بقت قديمة — منخليهاش تمنع التعديل اللي بعده
                            synchronized (D) {
                                List<Map<String, Object>> rows = D.get(coll);
                                if (rows != null) {
                                    for (Map<String, Object> r : rows) {
                                        if (id.equals(U.s(r, "id"))) { r.remove("_updateTime"); break; }
                                    }
                                }
                            }
                        }
                        boolean permPatch = fe != null && permanentFailure(fEx, fe);
                        if (fe != null && !permPatch) {
                            outboxAdd("patch", coll, id, data, expectUt);
                            pendingToast();
                        }
                        fire();
                        // رفض نهائي = فشل حقيقي. مؤقت = محفوظ على الجهاز في الطابور.
                        if (after != null) {
                            if (permPatch) after.done(false, fe);
                            else after.done(true, fe == null ? "" : QUEUED_NOTE);
                        }
                    }
                });
            }
        });
    }

    public static void remove(final String coll, final String id, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                Exception caught = null;
                try { Fb.delete(coll, id); } catch (Exception e) { error = Fb.errMsg(e); caught = e; }
                final String fe = error;
                final Exception fEx = caught;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        synchronized (D) {
                            List<Map<String, Object>> l = D.get(coll);
                            if (l != null) {
                                for (int i = 0; i < l.size(); i++) {
                                    if (id.equals(U.s(l.get(i), "id"))) { l.remove(i); break; }
                                }
                            }
                        }
                        boolean permDel = fe != null && permanentFailure(fEx, fe);
                        if (fe != null && !permDel) {
                            outboxAdd("delete", coll, id, null);
                            pendingToast();
                        }
                        fire();
                        // رفض نهائي = فشل حقيقي. مؤقت = الحذف اتحفظ في الطابور.
                        if (after != null) {
                            if (permDel) after.done(false, fe);
                            else after.done(true, fe == null ? "" : QUEUED_NOTE);
                        }
                    }
                });
            }
        });
    }

    /**
     * حذف المريض بيمسح كل حاجة متعلقة بيه: الزيارات، الدفعات، الخصومات،
     * المتابعات، والروشتات. من غير كده بتفضل صفوف معلّقة في التقارير
     * وفي الحسابات، والصف اللي مالوش مريض أسوأ من العدد الغلط.
     */
    public static void removePatientDeep(final String pid, final After after) {
        // «الحجوزات» كانت ناقصة من هنا والتأكيد بيقول إنها بتتمسح — فكان بيسيب حجوزات.
        // وكل صف بيتشال من الجهاز فورًا، ولو السحابة رفضت بيتحط في الـoutbox ويتبعت لوحده —
        // نفس عقد Store.remove بالظبط، والرسالة بتقول كام واحد مستني (زي الصفحة).
        final String[] related = {"visits", "payments", "discounts", "followups", "prescriptions", "bookings"};
        Fb.run(new Runnable() {
            @Override public void run() {
                final Map<String, List<String>> gone = new LinkedHashMap<>();
                final List<String> queued = new ArrayList<>();
                for (String coll : related) {
                    List<Map<String, Object>> rows = D.get(coll);
                    if (rows == null) continue;
                    List<String> ids = new ArrayList<>();
                    for (Map<String, Object> r : rows) {
                        if (pid.equals(U.s(r, "patientId"))) ids.add(U.s(r, "id"));
                    }
                    List<String> okIds = new ArrayList<>();
                    for (String id : ids) {
                        if (id.isEmpty()) continue;
                        try {
                            Fb.delete(coll, id);
                        } catch (Exception e) {
                            queued.add(labelOf(coll));
                        }
                        okIds.add(id);   // اتشال من الجهاز على أي حال
                    }
                    gone.put(coll, okIds);
                }
                boolean patientQueued = false;
                try {
                    Fb.delete("patients", pid);
                } catch (Exception e) {
                    patientQueued = true;
                }
                final boolean fPatientQueued = patientQueued;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        synchronized (D) {
                            for (String coll : related) {
                                List<String> okIds = gone.get(coll);
                                List<Map<String, Object>> rows = D.get(coll);
                                if (okIds == null || rows == null) continue;
                                for (int i = rows.size() - 1; i >= 0; i--) {
                                    if (okIds.contains(U.s(rows.get(i), "id"))) {
                                        if (queued.contains(labelOf(coll))) outboxAdd("delete", coll, U.s(rows.get(i), "id"), null);
                                        rows.remove(i);
                                    }
                                }
                            }
                            List<Map<String, Object>> pats = D.get("patients");
                            if (pats != null) {
                                for (int i = pats.size() - 1; i >= 0; i--) {
                                    if (pid.equals(U.s(pats.get(i), "id"))) {
                                        if (fPatientQueued) outboxAdd("delete", "patients", pid, null);
                                        pats.remove(i);
                                    }
                                }
                            }
                        }
                        fire();
                        int waiting = queued.size() + (fPatientQueued ? 1 : 0);
                        if (after != null) after.done(true, waiting == 0 ? ""
                                : waiting + " حذف مستني يتبعت للسحابة لوحده");
                    }
                });
            }
        });
    }

    static String labelOf(String coll) {
        if ("visits".equals(coll)) return "زيارة";
        if ("payments".equals(coll)) return "دفعة";
        if ("discounts".equals(coll)) return "خصم";
        if ("followups".equals(coll)) return "متابعة";
        if ("prescriptions".equals(coll)) return "روشتة";
        if ("bookings".equals(coll)) return "حجز";
        return coll;
    }

    static String joinFirst(List<String> items, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < items.size() && i < n; i++) {
            if (b.length() > 0) b.append("، ");
            b.append(items.get(i));
        }
        if (items.size() > n) b.append(" وكمان ").append(items.size() - n);
        return b.toString();
    }

    // ------------------------------------------------------------ صلاحيات

    public static boolean isAdmin() {
        return "admin".equals(U.s(me, "role"));
    }

    public static boolean can(String perm) {
        if (isAdmin()) return true;   // المدير ما بيتقفلش بالعلم — ده كان بيقفل عيادته
        // الحساب الموقوف ما لوش صلاحيات، حتى لو الجلسة لسه مفتوحة على جهازه
        Object active = me.get("active");
        boolean isActive = active == null || Boolean.TRUE.equals(active) || "true".equals(String.valueOf(active));
        if (!isActive) return false;
        Object p = me.get("perms");
        if (p instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) p;
            return Boolean.TRUE.equals(m.get(perm)) || "true".equals(String.valueOf(m.get(perm)));
        }
        return false;
    }

    public static String myName() {
        String n = U.s(me, "name");
        if (!n.isEmpty()) return n;
        String e = U.s(me, "email");
        return e.isEmpty() ? "حساب" : e;
    }

    // ------------------------------------------------------------ مرضى

    public static Map<String, Object> patient(String id) {
        for (Map<String, Object> p : get("patients")) {
            if (id.equals(U.s(p, "id"))) return p;
        }
        return null;
    }

    public static String patientName(String id) {
        Map<String, Object> p = patient(id);
        return p == null ? "" : U.s(p, "name");
    }

    public static List<Map<String, Object>> patientsSorted() {
        List<Map<String, Object>> l = get("patients");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return l;
    }

    public static List<Map<String, Object>> of(String coll, String pid) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : get(coll)) {
            if (pid.equals(U.s(r, "patientId"))) out.add(r);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        return out;
    }

    public static List<Map<String, Object>> visitsOf(String pid) { return of("visits", pid); }
    public static List<Map<String, Object>> paymentsOf(String pid) { return of("payments", pid); }
    public static List<Map<String, Object>> discountsOf(String pid) { return of("discounts", pid); }

    /**
     * قيمة الزيارات. القاعدة في التطبيق والصفحة واحدة: <b>price سعره صافي</b> —
     * «خلص» بياخد سعر الحجز بعد الخصم ويحطه في الزيارة، وخانة discount على الزيارة للعرض بس.
     * فالرصيد = صافي الزيارات − المدفوع − خصومات الملف (المجموعة discounts).
     */
    public static double charges(String pid) {
        double s = 0;
        for (Map<String, Object> v : of("visits", pid)) s += U.n(v, "price");
        return U.round2(s);
    }

    public static double paid(String pid) {
        double s = 0;
        for (Map<String, Object> p : of("payments", pid)) s += U.n(p, "amount");
        return U.round2(s);
    }

    public static double discountTotal(String pid) {
        double s = 0;
        for (Map<String, Object> d : of("discounts", pid)) s += U.n(d, "amount");
        return U.round2(s);
    }

    public static double balance(String pid) {
        return U.round2(charges(pid) - paid(pid) - discountTotal(pid));
    }

    // ------------------------------------------------------------ حجوزات

    public static List<Map<String, Object>> bookingsOn(String date) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> b : get("bookings")) {
            if (date.equals(U.s(b, "date"))) out.add(b);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "time").compareTo(U.s(b, "time"));
            }
        });
        return out;
    }

    public static String statusLabel(String st) {
        if ("arrived".equals(st)) return "وصل / مستني";
        if ("inchair".equals(st)) return "في الكرسي";
        if ("done".equals(st)) return "خلص";
        if ("cancelled".equals(st)) return "ملغي";
        return "محجوز";
    }

    public static int statusColor(String st) {
        if ("arrived".equals(st) || "inchair".equals(st)) return Skin.WARN;
        if ("done".equals(st)) return Skin.OK;
        if ("cancelled".equals(st)) return Skin.DANGER;
        return 0xFF2563A8;
    }

    // ------------------------------------------------------------ خدمات

    public static List<Map<String, Object>> servicesActive() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Map<String, Object> s : get("services")) {
            Object act = s.get("active");
            if (Boolean.FALSE.equals(act)) continue;
            l.add(s);
        }
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                double oa = U.n(a, "order"), ob = U.n(b, "order");
                if (oa != ob) return oa < ob ? -1 : 1;
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return l;
    }

    public static List<Map<String, Object>> paymentsSorted() {
        List<Map<String, Object>> l = get("payments");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        return l;
    }

    public static double paidOn(String date) {
        double s = 0;
        for (Map<String, Object> p : get("payments")) {
            if (date.equals(U.s(p, "date"))) s += U.n(p, "amount");
        }
        return U.round2(s);
    }

    public static double paidInMonth(String yyyymm) {
        double s = 0;
        for (Map<String, Object> p : get("payments")) {
            if (U.s(p, "date").startsWith(yyyymm)) s += U.n(p, "amount");
        }
        return U.round2(s);
    }
}
