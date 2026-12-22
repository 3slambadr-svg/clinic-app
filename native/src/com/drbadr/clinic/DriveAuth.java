package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * دخول جوجل للتطبيق من غير أي مكتبة خارجية: OAuth 2.0 + PKCE من المتصفح (Custom Tab)،
 * والرجوع على scheme التطبيق نفسه. التوكن بيتخزن مشفّر في نفس مكان الجلسة.
 *
 * مفيش Google Play Services ولا Credential Manager — التطبيق framework خام،
 * والطريقة دي هي نفس اللي AppAuth بيستخدمها.
 */
final class DriveAuth {

    /**
     * الـClient ID والـredirect من مكان واحد: drive-client-id.txt → build.sh بيولّد
     * DriveConfig.java والمانيفست مع بعض، فمستحيل الاتنين يختلفوا.
     */
    static final String CLIENT_ID = DriveConfig.CLIENT_ID;
    static final String REDIRECT = DriveConfig.REDIRECT;
    // drive.file لوحده بيشوف ملفات الـclient ده بس — فنسخ الصفحة كانت غير مرئية.
    // readonly كمان عشان التطبيق يشوف مجلد النسخ وملفات الصفحة.
    static final String SCOPE = "https://www.googleapis.com/auth/drive.file"
            + " https://www.googleapis.com/auth/drive.readonly";

    private static final String AUTH_URL = "https://accounts.google.com/o/oauth2/v2/auth";
    private static final String TOKEN_URL = "https://oauth2.googleapis.com/token";
    private static final String PREFS = "clinic_drive";

    private DriveAuth() { }

    static boolean configured() { return CLIENT_ID != null && !CLIENT_ID.isEmpty(); }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean connected(Context c) {
        String r = refreshToken(c);
        return r != null && !r.isEmpty();
    }

    /** توكن درايف من الخزنة المشفّرة، مع ترقية أي نص عادي قديم. */
    static String refreshToken(Context c) {
        String v = TokenVault.get(c, "drive_refresh");
        if (v != null && !v.isEmpty()) return v;
        String legacy = prefs(c).getString("refresh", "");
        if (legacy != null && !legacy.isEmpty()) {
            if (TokenVault.put(c, "drive_refresh", legacy)) prefs(c).edit().remove("refresh").apply();
            return legacy;
        }
        return "";
    }

    static String accessToken(Context c) {
        String v = TokenVault.get(c, "drive_access");
        return v == null ? "" : v;
    }
    static long expiresAt(Context c) { return prefs(c).getLong("expires", 0L); }

    /** بداية الدخول: بنجهّز verifier ونفتح المتصفح. */
    static void start(Activity a) {
        if (!configured()) { U.toast(a, "درايف لسه محتاج إعداد من المطوّر"); return; }
        try {
            String verifier = random();
            prefs(a).edit().putString("verifier", verifier)
                    .putString("state", random()).apply();
            String url = AUTH_URL
                    + "?client_id=" + enc(CLIENT_ID)
                    + "&redirect_uri=" + enc(REDIRECT)
                    + "&response_type=code"
                    + "&scope=" + enc(SCOPE)
                    + "&code_challenge=" + enc(challenge(verifier))
                    + "&code_challenge_method=S256"
                    + "&access_type=offline"
                    + "&prompt=consent"
                    + "&state=" + enc(prefs(a).getString("state", ""));
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            a.startActivity(i);
        } catch (Exception e) {
            U.toast(a, "مش قادر أفتح المتصفح: " + Fb.errMsg(e));
        }
    }

    /** الرجوع من المتصفح: بنبدّل الـcode بتوكن. */
    static void finish(final Activity a, Intent data, final Runnable ok) {
        if (data == null || data.getData() == null) return;
        Uri u = data.getData();
        String code = u.getQueryParameter("code");
        String err = u.getQueryParameter("error");
        if (err != null) { U.toast(a, "الدخول اتلغى"); return; }
        if (code == null || code.isEmpty()) return;
        final String verifier = prefs(a).getString("verifier", "");
        final String body;
        try {
            body = "client_id=" + enc(CLIENT_ID)
                    + "&redirect_uri=" + enc(REDIRECT)
                    + "&grant_type=authorization_code"
                    + "&code=" + enc(code)
                    + "&code_verifier=" + enc(verifier);
        } catch (Exception e) {
            U.toast(a, "الدخول فشل: " + Fb.errMsg(e));
            return;
        }
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    JSONObject t = post(TOKEN_URL, body);
                    save(a, t);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(a, "الدخول فشل: " + fe); return; }
                        U.toast(a, "درايف اتصل");
                        if (ok != null) ok.run();
                    }
                });
            }
        });
    }

    static void save(Context c, JSONObject t) throws Exception {
        String access = t.optString("access_token", "");
        String refresh = t.optString("refresh_token", "");
        long exp = System.currentTimeMillis() + (t.optLong("expires_in", 3600) - 60) * 1000L;
        // توكن الوصول عمره ساعة، بس هو كمان سر: بيتخزن مشفّر مش نص عادي
        TokenVault.put(c, "drive_access", access);
        prefs(c).edit().putLong("expires", exp).remove("access").apply();
        if (!refresh.isEmpty()) TokenVault.put(c, "drive_refresh", refresh);
    }

    /** توكن صالح، ويتجدد لوحده لو انتهى. */
    static String token(Context c) throws Exception {
        String access = accessToken(c);
        if (!access.isEmpty() && System.currentTimeMillis() < expiresAt(c)) return access;
        String refresh = refreshToken(c);
        if (refresh == null || refresh.isEmpty()) throw new Exception("درايف مش مربوط");
        String body = "client_id=" + enc(CLIENT_ID)
                + "&grant_type=refresh_token&refresh_token=" + enc(refresh);
        JSONObject t;
        try {
            t = post(TOKEN_URL, body);
        } catch (Exception e) {
            String m = String.valueOf(e.getMessage());
            if (m.contains("invalid_grant") || m.contains("400")) {
                // التوكن اتلغى من عند جوجل — نفصل ونطلب ربط تاني بدل ما نفضل نفشل بصمت
                disconnect(c);
                DriveNative.noteError(c, "الربط انتهى — أعد ربط درايف");
                throw new Exception("الربط انتهى — أعد ربط درايف من الإعدادات");
            }
            throw e;
        }
        save(c, t);
        return accessToken(c);
    }

    static void disconnect(Context c) {
        TokenVault.remove(c, "drive_refresh");
        TokenVault.remove(c, "drive_access");
        prefs(c).edit().clear().apply();
    }

    // ---------------------------------------------------------------- أدوات

    static JSONObject post(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
        OutputStream os = c.getOutputStream();
        os.write(body.getBytes("UTF-8"));
        os.close();
        int code = c.getResponseCode();
        InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
        String text = read(in);
        if (code >= 400) throw new Exception("جوجل ردّت " + code + ": " + text);
        return new JSONObject(text);
    }

    static String read(InputStream in) throws Exception {
        if (in == null) return "";
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        StringBuilder b = new StringBuilder();
        String line;
        while ((line = r.readLine()) != null) b.append(line);
        r.close();
        return b.toString();
    }

    static String enc(String s) throws Exception { return URLEncoder.encode(s == null ? "" : s, "UTF-8"); }

    static String random() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return android.util.Base64.encodeToString(b, android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING);
    }

    static String challenge(String verifier) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(verifier.getBytes("US-ASCII"));
        return android.util.Base64.encodeToString(d, android.util.Base64.NO_WRAP | android.util.Base64.URL_SAFE | android.util.Base64.NO_PADDING);
    }
}
