package com.drbadr.clinic;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * درايف من التطبيق مباشرة: نفس مجلد الصفحة، نفس معدل ١٢ ساعة، وآخر ١٥ نسخة.
 * كل النداءات REST عادي بالتوكن اللي DriveAuth بيجيبه.
 */
final class DriveNative {

    /** «Clinic App Backups» — نفس مجلد الصفحة. */
    static final String FOLDER = "1q0d4sZB4s7MVe1U5j85VnovBo0Nkj2VV";
    static final int KEEP = 15;
    static final String MIME = "application/json";
    /** بادئة التطبيق — نسخ الصفحة اسمها clinic-backup-* ومش بنعدّها ولا بتمسحها. */
    static final String PREFIX = "clinic-android-backup-";

    private DriveNative() { }

    static final class Item {
        String id, name, created;
        long size;
    }

    static final long EVERY_MS = 12L * 60L * 60L * 1000L;   // كل ١٢ ساعة زي الصفحة

    /** نسخة دلوقتي: لقطة كاملة → رفع → تقليم الأقدم. */
    /** نفس النسخة بس بترجّع اسم الملف (للأمان قبل الاسترجاع). */
    static String backupNowName(Context c) throws Exception {
        String json = CloudBackup.snapshotJson();
        String name = PREFIX + stamp() + ".json";
        upload(c, name, json.getBytes("UTF-8"));
        DriveAuth.prefs(c).edit().putLong("lastAt", System.currentTimeMillis()).apply();
        prune(c);
        return name;
    }

    static int backupNow(Context c) throws Exception {
        String json = CloudBackup.snapshotJson();
        String name = PREFIX + stamp() + ".json";
        upload(c, name, json.getBytes("UTF-8"));
        DriveAuth.prefs(c).edit().putLong("lastAt", System.currentTimeMillis()).apply();
        return prune(c);
    }

    /** النسخة التلقائية: لو مربوط وعدّت ١٢ ساعة، بنعملها في الخلفية من غير ما نزعّج حد. */
    static void noteError(Context c, String error) {
        DriveAuth.prefs(c).edit().putString("lastError", error == null ? "" : error).apply();
    }

    static String lastError(Context c) { return DriveAuth.prefs(c).getString("lastError", ""); }
    static long lastAt(Context c) { return DriveAuth.prefs(c).getLong("lastAt", 0L); }

    static void maybeAuto(final Context c) {
        if (!DriveAuth.configured() || !DriveAuth.connected(c)) return;
        long last = DriveAuth.prefs(c).getLong("lastAt", 0L);
        if (System.currentTimeMillis() - last < EVERY_MS) return;
        Fb.run(new Runnable() {
            @Override public void run() {
                try { backupNow(c); noteError(c, ""); } catch (Exception e) { noteError(c, Fb.errMsg(e)); }
            }
        });
    }

    static void upload(Context c, String name, byte[] bytes) throws Exception {
        String token = DriveAuth.token(c);
        JSONObject meta = new JSONObject();
        meta.put("name", name);
        meta.put("parents", new JSONArray(Collections.singletonList(FOLDER)));
        String boundary = "clinic" + System.currentTimeMillis();
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(("--" + boundary + "\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n"
                + meta.toString() + "\r\n--" + boundary + "\r\nContent-Type: " + MIME
                + "\r\n\r\n").getBytes("UTF-8"));
        body.write(bytes);
        body.write(("\r\n--" + boundary + "--").getBytes("UTF-8"));

        HttpURLConnection con = (HttpURLConnection) new URL(
                "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id,name,size").openConnection();
        con.setRequestMethod("POST");
        con.setDoOutput(true);
        con.setRequestProperty("Authorization", "Bearer " + token);
        con.setRequestProperty("Content-Type", "multipart/related; boundary=" + boundary);
        OutputStream os = con.getOutputStream();
        os.write(body.toByteArray());
        os.close();
        int code = con.getResponseCode();
        String text = DriveAuth.read(code >= 400 ? con.getErrorStream() : con.getInputStream());
        if (code >= 400) throw new Exception("الرفع فشل " + code + ": " + text);
    }

    /** آخر ١٥ نسخة في المجلد، الأحدث الأول. */
    static List<Item> list(Context c) throws Exception {
        String token = DriveAuth.token(c);
        String q = URLEncoder.encode("'" + FOLDER + "' in parents and trashed = false", "UTF-8");
        String url = "https://www.googleapis.com/drive/v3/files?q=" + q
                + "&orderBy=createdTime desc&pageSize=100&fields=files(id,name,size,createdTime)";
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setRequestProperty("Authorization", "Bearer " + token);
        int code = con.getResponseCode();
        String text = DriveAuth.read(code >= 400 ? con.getErrorStream() : con.getInputStream());
        if (code >= 400) throw new Exception("القايمة فشلت " + code + ": " + text);
        List<Item> out = new ArrayList<Item>();
        JSONArray files = new JSONObject(text).optJSONArray("files");
        if (files == null) return out;
        for (int i = 0; i < files.length(); i++) {
            JSONObject f = files.getJSONObject(i);
            Item it = new Item();
            it.id = f.optString("id");
            it.name = f.optString("name");
            it.created = f.optString("createdTime");
            it.size = f.optLong("size");
            out.add(it);
        }
        return out;
    }

    /** بيسيب آخر ١٥ نسخة ويمسح الأقدم — نفس KEEP في CloudBackup والصفحة. */
    static int prune(Context c) throws Exception {
        List<Item> all = list(c);
        int removed = 0;
        int backups = 0;
        for (int i = 0; i < all.size(); i++) {
            Item it = all.get(i);
            // بنمسح نسخنا بس — مش نسخ الصفحة ولا أي ملف تاني في المجلد
            boolean ours = it.name != null && it.name.startsWith(PREFIX) && it.name.endsWith(".json");
            if (!ours) continue;
            backups++;
            if (backups <= KEEP) continue;
            String token = DriveAuth.token(c);
            HttpURLConnection con = (HttpURLConnection) new URL(
                    "https://www.googleapis.com/drive/v3/files/" + it.id).openConnection();
            con.setRequestMethod("DELETE");
            con.setRequestProperty("Authorization", "Bearer " + token);
            if (con.getResponseCode() < 400) removed++;
        }
        return removed;
    }

    static String download(Context c, String fileId) throws Exception {
        String token = DriveAuth.token(c);
        HttpURLConnection con = (HttpURLConnection) new URL(
                "https://www.googleapis.com/drive/v3/files/" + fileId + "?alt=media").openConnection();
        con.setRequestProperty("Authorization", "Bearer " + token);
        int code = con.getResponseCode();
        if (code >= 400) throw new Exception("التنزيل فشل " + code);
        InputStream in = con.getInputStream();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        in.close();
        return new String(bos.toByteArray(), "UTF-8");
    }

    static String stamp() {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyyMMdd'T'HHmmss", java.util.Locale.US);
        return f.format(new java.util.Date());
    }
}
