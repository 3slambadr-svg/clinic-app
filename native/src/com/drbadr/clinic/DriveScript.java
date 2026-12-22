package com.drbadr.clinic;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPOutputStream;

/**
 * نسخة على Google Drive من غير ربط جوجل — نفس سكربت Apps Script اللي الصفحة بتستخدمه
 * (app.js: scriptBackupNow). الطلب: POST JSON {secret, name, b64} على رابط /exec،
 * والسكربت بيرد {ok:true, name, removed} أو {ok:false, error:'forbidden'}.
 *
 * <p>النسخة بتتبني من السحابة نفسها (كل كولكشن في clinics/main2) لأن التطبيق مش بيحمّل
 * كل حاجة في الذاكرة زي الصفحة، وبتتضغط gzip وبتتحوّل base64 زي BackupCore.encodePayload.
 *
 * <p>كل اللي هنا بيشتغل على خيط ورا (Fb.run) — مفيش أي نداء من خيط الواجهة.
 */
final class DriveScript {

    /** نفس الرابط اللي في الصفحة — التطبيق مش محتاج إعداد من الدكتور. */
    static final String DEFAULT_URL =
            "https://script.google.com/macros/s/AKfycbwfIV09q1dJBERdfQtJbIbPiiqtqVY5Ji8UTLfZsFqDVPaVwMlQHVFgEx5QMn-VJ0ZMfQ/exec";

    /**
     * مفيش سر مكتوب جوه التطبيق: أي حد بيفك الـAPK كان يقدر يكتب أو يمسح في مجلد نسخه.
     * السر بييجي من إعدادات العيادة بس، ولو مش موجود المسار ده بيقول إنه محتاج إعداد.
     */
    static final String DEFAULT_SECRET = "";

    /** BackupCore.BACKUP_COLLS — نفس ترتيب الصفحة. */
    static final String[] COLLS = {
            "services", "drugs", "patients", "bookings", "visits", "payments", "expenses",
            "prescriptions", "followups", "discounts", "stores", "supplies", "storePays"
    };

    private DriveScript() {
    }

    static String url(String saved) {
        String s = saved == null ? "" : saved.trim();
        return s.isEmpty() ? DEFAULT_URL : s;
    }

    static String secret(String saved) {
        return saved == null ? "" : saved.trim();
    }

    /** نسخة واحدة على درايف. بيرجع اسم الملف اللي السكربت كتبه. */
    static String backupNow(String url, String secret) throws Exception {
        if (secret == null || secret.isEmpty()) throw new Exception("مسار السكربت محتاج سر في الإعدادات — أو استخدم «نسخة دلوقتي على درايف»");
        JSONObject snap = new JSONObject();
        int records = 0;
        for (String coll : COLLS) {
            List<Map<String, Object>> rows = Fb.listAll(coll);
            JSONArray arr = new JSONArray();
            for (Map<String, Object> row : rows) {
                if (row == null) continue;
                arr.put(new JSONObject(row));
                records++;
            }
            snap.put(coll, arr);
        }
        if (records == 0) throw new Exception("مفيش بيانات كفاية");
        snap.put("clinic", new JSONObject(Store.clinic == null ? new java.util.LinkedHashMap<String, Object>() : Store.clinic));
        snap.put("records", records);
        snap.put("takenAt", U.isoNow());

        String b64 = Base64.encodeToString(gzip(snap.toString().getBytes(StandardCharsets.UTF_8)),
                Base64.NO_WRAP);
        String stamp = U.isoNow().replace("-", "").replace(":", "");
        String name = "clinic-backup-" + stamp.substring(0, Math.min(13, stamp.length())) + ".json";

        JSONObject body = new JSONObject();
        body.put("secret", secret);
        body.put("name", name);
        body.put("b64", b64);

        String text = post(url, body.toString(), 4);
        JSONObject res;
        try {
            res = new JSONObject(text);
        } catch (Exception e) {
            throw new Exception("رد السكربت مش مفهوم");
        }
        if (!res.optBoolean("ok", false)) {
            String why = res.optString("error", "");
            if ("forbidden".equals(why)) throw new Exception("السر غلط — راجع إعدادات السكربت");
            throw new Exception(why.isEmpty() ? "السكربت رفض النسخة" : why);
        }
        return res.optString("name", name);
    }

    private static byte[] gzip(byte[] raw) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        GZIPOutputStream gz = new GZIPOutputStream(out);
        gz.write(raw);
        gz.finish();
        gz.close();
        return out.toByteArray();
    }

    /**
     * POST نص عادي. Apps Script بيرد 302 على googleusercontent، و HttpURLConnection بيحوّل
     * الـ POST لـ GET لو سابته يعمل redirect لوحده — فالتحويل بنعمله إحنا ونعيد نفس الجسم.
     */
    static String post(String urlStr, String body, int hops) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Content-Type", "text/plain;charset=utf-8");
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try {
            OutputStream os = c.getOutputStream();
            os.write(bytes);
            os.flush();
            os.close();
        } catch (Exception e) {
            c.disconnect();
            throw new Exception("مش قادر يبعت للسكربت: " + e.getMessage());
        }
        int code = c.getResponseCode();
        if (code == 301 || code == 302 || code == 303) {
            // Apps Script بيستقبل الـ POST وبعدين بيحوّل على script.googleusercontent.com/macros/echo
            // والرد بيتقرا هناك بـ GET — لو بعتنا POST تاني بياخد 405.
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc == null || hops <= 0) throw new Exception("تحويل مش مفهوم من السكربت");
            return get(loc, hops - 1);
        }
        if (code == 307 || code == 308) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc == null || hops <= 0) throw new Exception("تحويل مش مفهوم من السكربت");
            return post(loc, body, hops - 1);
        }
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = read(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code);
        return text;
    }

    /** قراءة رد السكربت بعد التحويل (GET على googleusercontent). */
    private static String get(String urlStr, int hops) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(urlStr).openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(20000);
        c.setReadTimeout(40000);
        c.setInstanceFollowRedirects(false);
        int code = c.getResponseCode();
        if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
            String loc = c.getHeaderField("Location");
            c.disconnect();
            if (loc == null || hops <= 0) throw new Exception("تحويل مش مفهوم من السكربت");
            return get(loc, hops - 1);
        }
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = read(in);
        c.disconnect();
        if (code >= 400) throw new Exception("HTTP " + code);
        return text;
    }

    private static String read(InputStream in) throws Exception {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
