package com.drbadr.clinic;

import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * طبقة الاتصال بـ Firebase: تسجيل الدخول (Auth REST) وقراءة/كتابة Firestore (REST).
 * نفس المشروع ونفس المسار اللي بيستخدمهم تطبيق الويب: clinics/main2
 */
public class Fb {

    public static final String API_KEY = "AIzaSyCGOTUiSLOrlvbSSBGJEfDWepJxMOJsfSw";
    public static final String PROJECT = "clinic-app-8a117";
    public static final String CLINIC = "main2";
    static final String DOCS = "https://firestore.googleapis.com/v1/projects/" + PROJECT
            + "/databases/(default)/documents";
    static final String IDP = "https://identitytoolkit.googleapis.com/v1/accounts:";
    static final String TOKEN_URL = "https://securetoken.googleapis.com/v1/token?key=" + API_KEY;

    public static final ExecutorService EX = Executors.newFixedThreadPool(4);
    public static final Handler MAIN = new Handler(Looper.getMainLooper());

    static String idToken = null;
    static String refreshToken = null;
    static String uid = null;
    static String email = null;
    static long expiresAt = 0;

    public interface Cb { void ok(); void err(String msg); }
    public interface Done<T> { void done(T value, String error); }

    public static class Err extends Exception {
        public final int code;
        public final String body;
        Err(int code, String body) { super(code + " " + body); this.code = code; this.body = body; }
    }

    // ---------------------------------------------------------------- auth

    public static String uid() { return uid; }
    public static String email() { return email; }

    public static void applyAuth(JSONObject r) {
        String t = r.optString("idToken", r.optString("id_token", ""));
        if (!t.isEmpty()) idToken = t;
        String rt = r.optString("refreshToken", r.optString("refresh_token", ""));
        if (!rt.isEmpty()) refreshToken = rt;
        String u = r.optString("localId", r.optString("user_id", ""));
        if (!u.isEmpty()) uid = u;
        String e = r.optString("email", "");
        if (!e.isEmpty()) email = e;
        int exp = 3600;
        try { exp = Integer.parseInt(r.optString("expiresIn", r.optString("expires_in", "3600"))); } catch (Exception ignored) { }
        expiresAt = System.currentTimeMillis() + exp * 1000L;
    }

    public static void signIn(String mail, String pass) throws Exception {
        JSONObject b = new JSONObject();
        b.put("email", mail);
        b.put("password", pass);
        b.put("returnSecureToken", true);
        JSONObject r = req("POST", IDP + "signInWithPassword?key=" + API_KEY, b.toString(), false, false);
        applyAuth(r);
    }

    public static void restore(String refresh) throws Exception {
        refreshToken = refresh;
        refreshNow();
    }

    public static synchronized void refreshNow() throws Exception {
        if (refreshToken == null || refreshToken.isEmpty()) throw new Exception("مفيش جلسة محفوظة");
        String body = "grant_type=refresh_token&refresh_token=" + URLEncoder.encode(refreshToken, "UTF-8");
        JSONObject r = req("POST", TOKEN_URL, body, false, false);
        applyAuth(r);
    }

    static synchronized String token() throws Exception {
        if (idToken == null || System.currentTimeMillis() > expiresAt - 120000L) refreshNow();
        return idToken;
    }

    public static void signOut() {
        idToken = null; refreshToken = null; uid = null; email = null; expiresAt = 0;
    }

    // ---------------------------------------------------------------- http

    static JSONObject req(String method, String url, String body, boolean auth, boolean retry) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            if (body != null) c.setRequestProperty("Content-Type",
                    body.startsWith("grant_type=") ? "application/x-www-form-urlencoded" : "application/json; charset=utf-8");
            if (auth) c.setRequestProperty("Authorization", "Bearer " + token());
            if (body != null) {
                c.setDoOutput(true);
                byte[] bytes = body.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(bytes.length);
                OutputStream os = c.getOutputStream();
                os.write(bytes);
                os.flush();
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            String txt = readAll(is);
            if (code == 401 && auth && retry) {
                refreshNow();
                return req(method, url, body, true, false);
            }
            if (code >= 300) throw new Err(code, txt);
            return txt == null || txt.trim().isEmpty() ? new JSONObject() : new JSONObject(txt);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /** نفس req بس بيرجّع مصفوفة (runQuery بيرجّع array). */
    static JSONArray reqArray(String method, String url, String body, boolean auth, boolean retry) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod(method);
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            if (auth) c.setRequestProperty("Authorization", "Bearer " + token());
            c.setDoOutput(true);
            byte[] bytes = body.getBytes("UTF-8");
            c.setFixedLengthStreamingMode(bytes.length);
            OutputStream os = c.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
            int code = c.getResponseCode();
            InputStream is = (code >= 200 && code < 300) ? c.getInputStream() : c.getErrorStream();
            String txt = readAll(is);
            if (code == 401 && auth && retry) {
                refreshNow();
                return reqArray(method, url, body, true, false);
            }
            if (code >= 300) throw new Err(code, txt);
            return txt == null || txt.trim().isEmpty() ? new JSONArray() : new JSONArray(txt);
        } finally {
            if (c != null) c.disconnect();
        }
    }

    static String readAll(InputStream is) throws Exception {
        if (is == null) return "";
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) > 0) bos.write(buf, 0, n);
        is.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    // ---------------------------------------------------------------- values

    static Object dec(JSONObject v) {
        if (v == null) return null;
        if (v.has("stringValue")) return v.optString("stringValue", "");
        if (v.has("integerValue")) {
            try { return (double) Long.parseLong(v.optString("integerValue", "0")); } catch (Exception e) { return 0d; }
        }
        if (v.has("doubleValue")) return v.optDouble("doubleValue", 0);
        if (v.has("booleanValue")) return v.optBoolean("booleanValue", false);
        if (v.has("timestampValue")) return v.optString("timestampValue", "");
        if (v.has("nullValue")) return null;
        if (v.has("mapValue")) {
            Map<String, Object> m = new LinkedHashMap<>();
            JSONObject f = v.optJSONObject("mapValue") == null ? null : v.optJSONObject("mapValue").optJSONObject("fields");
            if (f != null) {
                Iterator<String> it = f.keys();
                while (it.hasNext()) { String k = it.next(); m.put(k, dec(f.optJSONObject(k))); }
            }
            return m;
        }
        if (v.has("arrayValue")) {
            List<Object> out = new ArrayList<>();
            JSONObject a = v.optJSONObject("arrayValue");
            JSONArray vals = a == null ? null : a.optJSONArray("values");
            if (vals != null) for (int i = 0; i < vals.length(); i++) out.add(dec(vals.optJSONObject(i)));
            return out;
        }
        if (v.has("referenceValue")) return v.optString("referenceValue", "");
        return null;
    }

    static JSONObject enc(Object val) {
        JSONObject o = new JSONObject();
        try {
            if (val == null) { o.put("nullValue", JSONObject.NULL); return o; }
            if (val instanceof String) { o.put("stringValue", val); return o; }
            if (val instanceof Boolean) { o.put("booleanValue", val); return o; }
            if (val instanceof Integer || val instanceof Long) { o.put("integerValue", String.valueOf(val)); return o; }
            if (val instanceof Double || val instanceof Float) {
                double d = ((Number) val).doubleValue();
                if (!Double.isInfinite(d) && !Double.isNaN(d) && d == Math.rint(d) && Math.abs(d) < 9.0e15) {
                    // Math.round بدل الكاست الضمني: نفس الناتج للأرقام الصحيحة اللي اتأكدنا منها
                    // فوق، ومن غير تحويل ضيّق (CodeQL ١/١ ٦:١٥ ص).
                    o.put("integerValue", String.valueOf(Math.round(d)));
                } else {
                    o.put("doubleValue", d);
                }
                return o;
            }
            if (val instanceof Map) {
                JSONObject fields = new JSONObject();
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) val;
                for (Map.Entry<String, Object> e : m.entrySet()) {
                    if (e.getValue() == null) continue;
                    fields.put(e.getKey(), enc(e.getValue()));
                }
                JSONObject mv = new JSONObject();
                mv.put("fields", fields);
                o.put("mapValue", mv);
                return o;
            }
            if (val instanceof List) {
                JSONArray arr = new JSONArray();
                for (Object x : (List<?>) val) arr.put(enc(x));
                JSONObject av = new JSONObject();
                av.put("values", arr);
                o.put("arrayValue", av);
                return o;
            }
            o.put("stringValue", String.valueOf(val));
        } catch (Exception ignored) { }
        return o;
    }

    static JSONObject fields(Map<String, Object> data) throws Exception {
        JSONObject f = new JSONObject();
        for (Map.Entry<String, Object> e : data.entrySet()) {
            if (e.getValue() == null) continue;
            f.put(e.getKey(), enc(e.getValue()));
        }
        return f;
    }

    static Map<String, Object> toMap(JSONObject doc) {
        Map<String, Object> m = new LinkedHashMap<>();
        String name = doc.optString("name", "");
        int i = name.lastIndexOf('/');
        m.put("id", i >= 0 ? name.substring(i + 1) : name);
        // نسخة المستند على السيرفر — بنستخدمها كشرط عند التعديل
        String ut = doc.optString("updateTime", "");
        if (!ut.isEmpty()) m.put("_updateTime", ut);
        JSONObject f = doc.optJSONObject("fields");
        if (f != null) {
            Iterator<String> it = f.keys();
            while (it.hasNext()) {
                String k = it.next();
                m.put(k, dec(f.optJSONObject(k)));
            }
        }
        return m;
    }

    // ---------------------------------------------------------------- firestore

    public static List<Map<String, Object>> listAll(String coll) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        String pageToken = null;
        int guard = 0;
        do {
            String url = DOCS + "/clinics/" + CLINIC + "/" + coll + "?pageSize=300";
            if (pageToken != null) url += "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8");
            JSONObject r = req("GET", url, null, true, true);
            JSONArray docs = r.optJSONArray("documents");
            if (docs != null) for (int i = 0; i < docs.length(); i++) out.add(toMap(docs.getJSONObject(i)));
            pageToken = r.optString("nextPageToken", "");
            if (pageToken == null || pageToken.isEmpty()) pageToken = null;
            guard++;
        } while (pageToken != null && guard < 20);
        // لسه فيه صفحات؟ يبقى فيه بيانات أكتر من اللي قريناه — نرمي بدل ما نحسب على جزء
        if (pageToken != null) {
            throw new Exception("«" + coll + "» أكتر من ٦٠٠٠ مستند — القراءة اتوقفت والأرقام مش هتتحسب على جزء");
        }
        return out;
    }

    /**
     * المستندات الأحدث من وقت معيّن بس — بدل ما نقرا المجموعة كلها كل شوية.
     * createdAt عندنا نص ISO، ومقارنته النصية = مقارنة زمنية.
     */
    public static List<Map<String, Object>> querySince(String coll, String sinceIso, int limit) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        if (sinceIso == null || sinceIso.isEmpty()) return out;
        JSONObject field = new JSONObject().put("fieldPath", "createdAt");
        JSONObject value = new JSONObject().put("stringValue", sinceIso);
        JSONObject filter = new JSONObject().put("fieldFilter",
                new JSONObject().put("field", field).put("op", "GREATER_THAN").put("value", value));
        JSONObject query = new JSONObject()
                .put("from", new JSONArray().put(new JSONObject().put("collectionId", coll)))
                .put("where", filter)
                .put("limit", limit <= 0 ? 100 : limit);
        JSONObject body = new JSONObject().put("structuredQuery", query);
        JSONArray rows = reqArray("POST", DOCS + "/clinics/" + CLINIC + ":runQuery", body.toString(), true, true);
        for (int i = 0; i < rows.length(); i++) {
            JSONObject r = rows.optJSONObject(i);
            if (r == null) continue;
            JSONObject doc = r.optJSONObject("document");
            if (doc != null) out.add(toMap(doc));
        }
        return out;
    }

    /** أحدث N مستند (بدون فلتر) — للي بيكتب createdAt كطابع زمني مش نص. */
    public static List<Map<String, Object>> listRecent(String coll, int limit) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        // orderBy مطلوب — من غيره فايرستور بيرجّع أول مستندات بترتيب المعرّف مش الأحدث
        String url = DOCS + "/clinics/" + CLINIC + "/" + coll + "?pageSize=" + (limit <= 0 ? 20 : limit)
                + "&orderBy=" + URLEncoder.encode("createdAt desc", "UTF-8");
        JSONObject r = req("GET", url, null, true, true);
        JSONArray docs = r.optJSONArray("documents");
        if (docs != null) for (int i = 0; i < docs.length(); i++) out.add(toMap(docs.getJSONObject(i)));
        return out;
    }

    public static Map<String, Object> getDoc(String path) throws Exception {
        JSONObject r = req("GET", DOCS + "/" + path, null, true, true);
        if (r == null || r.optString("name", "").isEmpty()) return null;
        return toMap(r);
    }

    public static Map<String, Object> create(String coll, String id, Map<String, Object> data) throws Exception {
        String url = DOCS + "/clinics/" + CLINIC + "/" + coll + "?documentId=" + URLEncoder.encode(id, "UTF-8");
        JSONObject body = new JSONObject();
        body.put("fields", fields(data));
        JSONObject r = req("POST", url, body.toString(), true, true);
        return toMap(r);
    }

    public static void patch(String coll, String id, Map<String, Object> data) throws Exception {
        patch(coll, id, data, null);
    }

    /**
     * تعديل مع شرط: لو المستند اتغيّر بعد النسخة اللي معانا (updateTime)، السحابة بترفض
     * بـFAILED_PRECONDITION بدل ما نكتب فوق تعديل حد تاني بصمت.
     */
    public static void patch(String coll, String id, Map<String, Object> data, String expectUpdateTime) throws Exception {
        StringBuilder url = new StringBuilder(DOCS + "/clinics/" + CLINIC + "/" + coll + "/" + id);
        boolean first = true;
        for (String k : data.keySet()) {
            url.append(first ? "?" : "&").append("updateMask.fieldPaths=").append(URLEncoder.encode(k, "UTF-8"));
            first = false;
        }
        if (expectUpdateTime != null && !expectUpdateTime.isEmpty()) {
            url.append(first ? "?" : "&").append("currentDocument.updateTime=")
                    .append(URLEncoder.encode(expectUpdateTime, "UTF-8"));
        }
        JSONObject body = new JSONObject();
        body.put("fields", fields(data));
        req("PATCH", url.toString(), body.toString(), true, true);
    }

    /** تعديل على مستند العيادة نفسه (clinics/main2) — الاسم والمواعيد وإعدادات التنبيه. */
    public static void patchDoc(String path, Map<String, Object> data) throws Exception {
        StringBuilder url = new StringBuilder(DOCS + "/" + path);
        boolean first = true;
        for (String k : data.keySet()) {
            url.append(first ? "?" : "&").append("updateMask.fieldPaths=").append(URLEncoder.encode(k, "UTF-8"));
            first = false;
        }
        JSONObject body = new JSONObject();
        body.put("fields", fields(data));
        req("PATCH", url.toString(), body.toString(), true, true);
    }

    /** كتابة مستند في مسار كامل (مستند جوه مستند، زي backups/{id}/parts) */
    public static void createDoc(String path, Map<String, Object> data) throws Exception {
        JSONObject body = new JSONObject();
        body.put("fields", fields(data));
        req("POST", DOCS + "/" + path, body.toString(), true, true);
    }

    /** قراءة كل مستندات مسار كامل */
    public static List<Map<String, Object>> listDocsAt(String path) throws Exception {
        List<Map<String, Object>> out = new ArrayList<>();
        String pageToken = null;
        int guard = 0;
        do {
            String url = DOCS + "/" + path + "?pageSize=300";
            if (pageToken != null) url += "&pageToken=" + URLEncoder.encode(pageToken, "UTF-8");
            JSONObject r = req("GET", url, null, true, true);
            JSONArray docs = r.optJSONArray("documents");
            if (docs != null) for (int i = 0; i < docs.length(); i++) out.add(toMap(docs.getJSONObject(i)));
            pageToken = r.optString("nextPageToken", "");
            if (pageToken == null || pageToken.isEmpty()) pageToken = null;
            guard++;
        } while (pageToken != null && guard < 20);
        return out;
    }

    public static void deleteDoc(String path) throws Exception {
        req("DELETE", DOCS + "/" + path, null, true, true);
    }

    public static void delete(String coll, String id) throws Exception {
        req("DELETE", DOCS + "/clinics/" + CLINIC + "/" + coll + "/" + id, null, true, true);
    }

    public static void run(Runnable r) { EX.execute(r); }

    /** تغيير كلمة السر — Firebase Auth accounts:update بالتوكن الحالي. */
    public static void changePassword(String next) throws Exception {
        if (idToken == null || idToken.isEmpty()) throw new Exception("الجلسة مش موجودة — ادخل تاني");
        org.json.JSONObject b = new org.json.JSONObject();
        b.put("idToken", idToken);
        b.put("password", next);
        b.put("returnSecureToken", true);
        JSONObject r = req("POST", IDP + "accounts:update?key=" + API_KEY, b.toString(), true, true);
        String t = r.optString("idToken", "");
        if (!t.isEmpty()) idToken = t;
    }

    public static String errMsg(Exception e) {
        String logged = errText(e);
        ErrLog.add(e instanceof Err ? "cloud" : "app", logged);
        return logged;
    }

    private static String errText(Exception e) {
        if (e instanceof Err) {
            Err fe = (Err) e;
            String b = fe.body == null ? "" : fe.body;
            if (b.contains("PERMISSION_DENIED") || b.contains("Missing or insufficient permissions"))
                return "السحابة رفضت العملية (صلاحيات الحساب)";
            if (b.contains("UNAUTHENTICATED") || fe.code == 401) return "الجلسة انتهت — سجّل دخول تاني";
            if (b.contains("INVALID_LOGIN_CREDENTIALS") || b.contains("EMAIL_NOT_FOUND") || b.contains("INVALID_PASSWORD"))
                return "الإيميل أو كلمة السر غلط";
            if (b.contains("TOO_MANY_ATTEMPTS")) return "محاولات كتير — استنى دقيقة وجرب تاني";
            if (b.contains("USER_DISABLED")) return "الحساب متوقف";
            return "خطأ من السحابة (" + fe.code + ")";
        }
        String m = e.getMessage() == null ? "" : e.getMessage();
        if (m.contains("Unable to resolve host") || m.contains("Failed to connect") || m.contains("timeout"))
            return "مفيش نت — جرّب تاني";
        return "حصل خطأ: " + m;
    }
}
