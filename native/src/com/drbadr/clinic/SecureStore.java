package com.drbadr.clinic;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * مكان الجلسة المحمي: التوكن مشفّر بمفتاح جوه Android Keystore، والمفتاح نفسه
 * ما ينفعش يتفتح غير بعد بصمة/وش أو PIN الجهاز.
 *
 * <p>مفيش كلمة سر بتتخزن على الجهاز خالص — اللي بيتخزن توكن الجلسة، ومشفر،
 * ومربوط بالمفتاح اللي في الكيستور. لو البصمات اتغيرت على الجهاز، أندرويد بيبطّل
 * المفتاح، والجلسة بتتمسح وبنرجّعه لكلمة السر — ده الأمان اللي بنقوله للمستخدم.
 */
public final class SecureStore {

    private static final String STORE = "AndroidKeyStore";
    private static final String ALIAS = "clinic_session_key";
    private static final String PREFS = "clinic_secure";
    private static final String K_BLOB = "session";
    private static final String K_ENABLED = "bio_enabled";
    private static final String K_ASKED = "bio_asked";

    private SecureStore() {
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** المستخدم فعّل الفتح بالبصمة؟ */
    public static boolean enabled(Context c) {
        return c != null && prefs(c).getBoolean(K_ENABLED, false);
    }

    public static void setEnabled(Context c, boolean on) {
        if (c == null) return;
        prefs(c).edit().putBoolean(K_ENABLED, on).apply();
        if (!on) clear(c);
    }

    /** اتسأل مرة واحدة قبل كده؟ (عشان منزنقش عليه العرض كل مرة) */
    public static boolean asked(Context c) {
        return c != null && prefs(c).getBoolean(K_ASKED, false);
    }

    public static void setAsked(Context c) {
        if (c != null) prefs(c).edit().putBoolean(K_ASKED, true).apply();
    }

    public static boolean hasSession(Context c) {
        return c != null && prefs(c).getString(K_BLOB, "").length() > 0;
    }

    public static void clear(Context c) {
        if (c == null) return;
        prefs(c).edit().remove(K_BLOB).apply();
    }

    /** المفتاح بقى باطل (بصمات جديدة / تغيير قفل الشاشة) — بنمسحه عشان نعمل واحد جديد. */
    public static void resetKey() {
        try {
            KeyStore ks = KeyStore.getInstance(STORE);
            ks.load(null);
            if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS);
        } catch (Exception ignore) {
        }
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance(STORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        if (!create) return null;
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
                .build();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            // لازم بصمة قوية بس — نفس اللي المحفّز بيسمح بيه، وإلا المفتاح مش هيتفتح
            spec = new KeyGenParameterSpec.Builder(ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setUserAuthenticationRequired(true)
                    .setUserAuthenticationParameters(0,
                            KeyProperties.AUTH_BIOMETRIC_STRONG)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build();
        }
        kg.init(spec);
        return kg.generateKey();
    }

    /**
     * تشفير الجلسة بعد ما المستخدم اتأكد بنفسه (بصمة/PIN) — بنستخدم Cipher جاهز
     * من الـprompt، فالكتابة بتحصل في نفس اللحظة اللي اتفتح فيها المفتاح.
     */
    public static boolean saveWithCipher(Context c, Cipher cipher, String session) {
        try {
            byte[] iv = cipher.getIV();
            byte[] ct = cipher.doFinal(session.getBytes("UTF-8"));
            String blob = Base64.encodeToString(iv, Base64.NO_WRAP) + ":"
                    + Base64.encodeToString(ct, Base64.NO_WRAP);
            prefs(c).edit().putString(K_BLOB, blob).apply();
            return prefs(c).getString(K_BLOB, "").length() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** قراءة الجلسة بالـCipher اللي رجع من الـprompt. null معناها إن المفتاح اتبطّل. */
    public static String readWithCipher(Cipher cipher) {
        try {
            byte[] iv = cipher.getIV();
            byte[] ct = cipher.doFinal();
            return new String(ct, "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }

    public static byte[] blobIv(Context c) {
        try {
            String blob = prefs(c).getString(K_BLOB, "");
            int i = blob.indexOf(':');
            if (i <= 0) return null;
            return Base64.decode(blob.substring(0, i), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    static byte[] blobCt(Context c) {
        try {
            String blob = prefs(c).getString(K_BLOB, "");
            int i = blob.indexOf(':');
            if (i <= 0) return null;
            return Base64.decode(blob.substring(i + 1), Base64.NO_WRAP);
        } catch (Exception e) {
            return null;
        }
    }

    /** Cipher للفك، جاهز للـprompt. */
    public static Cipher decryptCipher(Context c) {
        try {
            byte[] iv = blobIv(c);
            if (iv == null) return null;
            SecretKey k = key(false);
            if (k == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, iv));
            return cipher;
        } catch (KeyPermanentlyInvalidatedException e) {
            clear(c);      // البصمات اتغيرت — الجلسة باطلة، والرجوع لكلمة السر
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /** Cipher للتشفير، جاهز للـprompt (وقت تفعيل الخيار). */
    public static Cipher encryptCipher() {
        try {
            SecretKey k;
            try {
                k = key(true);
            } catch (java.security.UnrecoverableKeyException e) {
                resetKey();          // المفتاح القديم باطل — نعمل واحد جديد
                k = key(true);
            }
            if (k == null) return null;
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, k);
            return cipher;
        } catch (Exception e) {
            return null;
        }
    }

    /** فك الجلسة من الـblob بعد ما الـprompt يفتح الـCipher. */
    public static String decrypt(Context c, Cipher cipher) {
        try {
            byte[] ct = blobCt(c);
            if (ct == null) return null;
            return new String(cipher.doFinal(ct), "UTF-8");
        } catch (Exception e) {
            return null;
        }
    }
}
