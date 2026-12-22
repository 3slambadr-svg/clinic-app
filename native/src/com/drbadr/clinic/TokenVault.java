package com.drbadr.clinic;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * خزنة الأسرار: توكن التجديد وتوكن درايف بيتخزنوا مشفّرين بمفتاح جوه Android Keystore،
 * فمفيش توكن مقروء على الجهاز حتى لو حد شاف ملفات التطبيق.
 *
 * <p>المفتاح هنا <b>مش</b> مربوط ببصمة: الفتح بالبصمة اختياري، والتطبيق لازم يقدر
 * يجدّد الجلسة من غير ما يسأل حد. اللي بيمنع القراءة إن المفتاح نفسه ما يخرجش من
 * الكيستور، مش إن المستخدم موجود.
 *
 * <p>لو الكيستور اتلخبط أو المفتاح اتشال، القراءة بترجع null — واللي بيستدعيها
 * بيرجّع المستخدم لكلمة السر. مفيش استثناء بيطلع من هنا، ومفيش قفل.
 */
final class TokenVault {

    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "clinic_token_key";
    private static final String PREFS = "clinic_secure";
    private static final String PREFIX = "enc_";

    private TokenVault() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static SecretKey key(boolean create) {
        try {
            KeyStore ks = KeyStore.getInstance(STORE);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
            if (!create) return null;
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(false)
                    .build();
            kg.init(spec);
            return kg.generateKey();
        } catch (Exception e) {
            ErrLog.add("vault", "key: " + e);
            return null;
        }
    }

    private static void resetKey() {
        try {
            KeyStore ks = KeyStore.getInstance(STORE);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Exception ignore) {
        }
    }

    /** يشفر ويحفظ. false معناها إن الكتابة ما حصلتش (مش بنكتب نص عادي بدالها). */
    static boolean put(Context c, String name, String plain) {
        if (c == null) return false;
        if (plain == null || plain.isEmpty()) { remove(c, name); return true; }
        try {
            SecretKey k = key(true);
            if (k == null) return false;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, k);
            byte[] ct = cipher.doFinal(plain.getBytes("UTF-8"));
            String blob = Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(ct, Base64.NO_WRAP);
            prefs(c).edit().putString(PREFIX + name, blob).apply();
            return true;
        } catch (Exception e) {
            ErrLog.add("vault", "put " + name + ": " + e);
            return false;
        }
    }

    /** يقرأ ويفك. null معناها مفيش حاجة محفوظة أو المفتاح باظ — الطريق لكلمة السر. */
    static String get(Context c, String name) {
        if (c == null) return null;
        try {
            String blob = prefs(c).getString(PREFIX + name, "");
            if (blob == null || blob.isEmpty()) return null;
            int i = blob.indexOf(':');
            if (i <= 0) { remove(c, name); return null; }
            byte[] iv = Base64.decode(blob.substring(0, i), Base64.NO_WRAP);
            byte[] ct = Base64.decode(blob.substring(i + 1), Base64.NO_WRAP);
            SecretKey k = key(false);
            if (k == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), "UTF-8");
        } catch (Exception e) {
            // المفتاح اتغيّر أو الملف اتلخبط: بنمسح البلوب ونرجّع null بدل ما نفضل نفشل
            ErrLog.add("vault", "get " + name + ": " + e);
            remove(c, name);
            return null;
        }
    }

    static void remove(Context c, String name) {
        if (c == null) return;
        prefs(c).edit().remove(PREFIX + name).apply();
    }

    static void reset() {
        resetKey();
    }
}
