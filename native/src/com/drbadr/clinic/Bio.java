package com.drbadr.clinic;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;

import javax.crypto.Cipher;

/**
 * الفتح بالبصمة/الوش — بالـBiometricPrompt بتاع أندرويد نفسه، مش شاشة من عندنا.
 *
 * <p>ثلاث قواعد بنمشي عليها:
 * <ul>
 *   <li>البصمة أو الوش أو بصمة العين، ولو الجهاز بيسمح، PIN/نمط الجهاز كبديل.</li>
 *   <li>لو المستخدم لغى أو فشل، بيرجع لكلمة السر — مفيش قفل على عيادته.</li>
 *   <li>المفتاح في الكيستور مربوط بالمصادقة: من غير بصمة أو PIN مفيش فك للجلسة.</li>
 * </ul>
 */
public final class Bio {

    private Bio() {
    }

    public interface Cb {
        /** نجح — الـcipher جاهز (ممكن يكون null لو المصادقة من غير مفتاح). */
        void ok(Cipher cipher);

        /** لغى أو فشل أو مش متاح — الطريق لكلمة السر. */
        void fail(String why);
    }

    /** هل الجهاز يقدر أصلًا؟ (نسخة أندرويد + شاشة قفل + بصمة/وش) */
    public static boolean available(Context c) {
        if (c == null || Build.VERSION.SDK_INT < 28) return false;
        try {
            // الإذن نفسه: من غيره المحفّز بيرمي SecurityException على الجهاز،
            // فالشاشة كانت بتوعد بالبصمة وبعدين تفشل عند الضغط.
            if (c.checkSelfPermission("android.permission.USE_BIOMETRIC")
                    != PackageManager.PERMISSION_GRANTED) return false;
            KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
            if (km == null || !km.isDeviceSecure()) return false;   // من غير PIN مفيش أمان حقيقي
            PackageManager pm = c.getPackageManager();
            return pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
                    || pm.hasSystemFeature(PackageManager.FEATURE_FACE)
                    || pm.hasSystemFeature(PackageManager.FEATURE_IRIS);
        } catch (Exception e) {
            return false;
        }
    }

    /** نص الزر اللي بيرجّعه لكلمة السر — بيتغيّر حسب نسخة أندرويد. */
    private static final String FALLBACK = "استخدم كلمة السر";

    public static void prompt(final Activity a, final Cipher cipher, String title, String sub, final Cb cb) {
        if (a == null) { cb.fail("مفيش شاشة"); return; }
        if (!available(a)) { cb.fail("الجهاز مش بيدعم البصمة"); return; }
        try {
            BiometricPrompt.Builder b = new BiometricPrompt.Builder(a)
                    .setTitle(title == null ? "افتح عيادتك" : title)
                    .setSubtitle(sub == null ? "" : sub)
                    .setConfirmationRequired(false);
            if (Build.VERSION.SDK_INT >= 30) {
                if (cipher != null) {
                    // المفتاح مربوط بالبصمة: أندرويد بيرفض «PIN الجهاز» مع مفتاح مربوط،
                    // ولو حطيناها المحفّز بيرمي استثناء ويرمي المستخدم على كلمة السر على طول.
                    b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG);
                } else {
                    b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK
                            | android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL);
                }
            }
            b.setNegativeButton(FALLBACK, a.getMainExecutor(),
                    new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            cb.fail("اختار كلمة السر");
                        }
                    });
            final BiometricPrompt bp = b.build();
            BiometricPrompt.AuthenticationCallback back = new BiometricPrompt.AuthenticationCallback() {
                @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult r) {
                    Cipher out = cipher;
                    if (r != null && r.getCryptoObject() != null) out = r.getCryptoObject().getCipher();
                    cb.ok(out);
                }

                @Override public void onAuthenticationError(int code, CharSequence msg) {
                    // نص النظام إنجليزي وبيطلع على شاشته — بنترجمه لكلام مفهوم
                    if (msg != null) ErrLog.add("bio", "authError " + code + ": " + msg);
                    cb.fail(arabicFor(code));
                }

                @Override public void onAuthenticationFailed() {
                    // فشلت محاولة والبرومبت لسه مفتوح — بنسيبه يحاول تاني، مش بنقفل عليه
                }
            };
            if (cipher != null) {
                bp.authenticate(new BiometricPrompt.CryptoObject(cipher), new CancellationSignal(),
                        a.getMainExecutor(), back);
            } else {
                bp.authenticate(new CancellationSignal(), a.getMainExecutor(), back);
            }
        } catch (Exception e) {
            ErrLog.add("bio", "prompt: " + e);
            cb.fail("مش قادر يفتح بالبصمة على الجهاز ده — افتح بكلمة السر");
        }
    }

    /** كود خطأ المحفّز → كلام عربي مفهوم، ومن غير أي نص إنجليزي على الشاشة. */
    static String arabicFor(int code) {
        switch (code) {
            case 13: return "اختار كلمة السر";
            case 5:
            case 10: return "اتلغى — افتح بكلمة السر";
            case 7: return "محاولات كتير — استنى شوية أو افتح بكلمة السر";
            case 9: return "البصمة مقفولة — افتح بكلمة السر";
            case 11: return "مفيش بصمة متسجلة على الجهاز — افتح بكلمة السر";
            case 12: return "الجهاز مش فيه بصمة — افتح بكلمة السر";
            case 1: return "البصمة مش متاحة دلوقتي — جرّب تاني أو افتح بكلمة السر";
            case 3: return "خلص الوقت — جرّب تاني أو افتح بكلمة السر";
            case 2: return "مش قادر يقرا البصمة — جرّب تاني";
            default: return "مش قادر يفتح بالبصمة — افتح بكلمة السر";
        }
    }
}
