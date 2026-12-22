package com.drbadr.clinic;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.content.Intent;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;

/**
 * بوّابة الفتح: لو المستخدم فعّل البصمة، التطبيق ما بيفتحش غير بعد ما يتأكد بنفسه.
 *
 * <p>اللي بيتخزن في المكان المحمي هو توكن الجلسة بس (مش كلمة السر)، ومشفر بمفتاح
 * في الكيستور ما يتفتحش غير بعد بصمة/وش/PIN. لو المستخدم لغى أو المفتاح اتبطّل
 * (بصمات جديدة على الجهاز)، بنمسح المحمي وبنرجّعه لكلمة السر — مفيش قفل.
 */
public final class BioGate {

    /** التطبيق اتفتح في العملية دي بعد البصمة (أو بعد دخول بكلمة السر). */
    private static volatile boolean unlocked = false;

    static void markUnlocked() { unlocked = true; }

    /** البصمة مفعّلة وفيه جلسة محمية والتطبيق لسه ما اتفتحش في العملية دي. */
    static boolean needed(Activity a) {
        return !unlocked && SecureStore.enabled(a) && SecureStore.hasSession(a);
    }

    /** الرجوع من الخلفية/الريكانتس لازم يسأل تاني. */
    static void lock() { unlocked = false; }

    private BioGate() {
    }

    /** بعد أول دخول بكلمة السر: عرض مرة واحدة إنه يفعّل البصمة. */
    public static void offerAfterLogin(final Activity a) {
        if (a == null || Fb.uid() == null) return;
        if (SecureStore.enabled(a) || SecureStore.asked(a)) return;
        if (!Bio.available(a)) return;
        SecureStore.setAsked(a);
        new Sheet.Builder(a)
                .setTitle("تحب تفتح بالبصمة؟")
                .setMessage("بدل ما تكتب اليوزر والباسورد كل مرة، التطبيق يفتح ببصمة وشك أو صباعك. تقدر تقفلها في أي وقت من الإعدادات، وكلمة السر تفضل شغالة.")
                .setPositiveButton("فعّلها", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { enable(a, null); }
                })
                .setNegativeButton("مش دلوقتي", null)
                .show();
    }

    /** تفعيل الخيار: بصمة → تشفير الجلسة الحالية → تخزينها. */
    public static void enable(final Activity a, final Runnable done) {
        final Cipher cipher = SecureStore.encryptCipher();
        if (cipher == null) { U.toast(a, "مش قادر أجهّز الحماية على الجهاز ده"); return; }
        Bio.prompt(a, cipher, "تفعيل الفتح بالبصمة", "اتأكد بنفسك مرة واحدة عشان نأمّن الجلسة",
                new Bio.Cb() {
                    @Override public void ok(Cipher c) {
                        String refresh = Fb.refreshToken;
                        if (refresh == null || refresh.isEmpty()) refresh = Session.refresh(a);
                        if (refresh == null || refresh.isEmpty()) { U.toast(a, "مفيش جلسة أحفظها"); return; }
                        boolean written = SecureStore.saveWithCipher(a, c, refresh);
                        if (!written || !SecureStore.hasSession(a)) {
                            U.toast(a, "ماتفعّلش — الجلسة ماتخزنتش على الجهاز ده");
                            if (done != null) done.run();
                            return;
                        }
                        SecureStore.setEnabled(a, true);
                        unlocked = true;
                        // مش بنمسح التوكن السادة: لو المحفّز فشل أو اتلغى، مسار كلمة السر
                        // لازم يفضل شغال. الأمان هنا زيادة مش بديل.
                        U.toast(a, "اتفعّل — هتفتح التطبيق ببصمتك من المرة الجاية");
                        if (done != null) done.run();
                    }

                    @Override public void fail(String why) {
                        U.toast(a, "ماتفعّلش — " + why);
                        if (done != null) done.run();
                    }
                });
    }

    /** إيقاف الخيار: بنمسح المحمي وبنسيب كلمة السر هي الطريق. */
    public static void disable(Activity a) {
        SecureStore.setEnabled(a, false);
        U.toast(a, "اتقفل — هتدخل بكلمة السر");
    }

    /**
     * قبل ما التطبيق يفتح: لو البصمة مفعّلة وفيه جلسة محمية، بنطلبها.
     *
     * @param proceed بيتنفّذ لما يعدّي (نجح أو الخيار مش مفعّل)
     * @param toPassword بيتنفّذ لو لغى أو فشل — بيفتح شاشة الدخول
     */
    public static void gate(final Activity a, final Runnable proceed, final Runnable toPassword) {
        // الخدمة بترجّع الجلسة في الخلفية، فـFb.uid مش دليل إن حد عدّى البوّابة
        if (unlocked || !SecureStore.enabled(a) || !SecureStore.hasSession(a)) {
            proceed.run();
            return;
        }
        // مسار واحد بس بيتنفّذ، ومفيش حالة تقدر تسدّ الاتنين
        final boolean[] done = new boolean[]{false};
        final Handler ui = new Handler(Looper.getMainLooper());
        final Runnable escape = new Runnable() {
            @Override public void run() {
                if (done[0]) return;
                done[0] = true;
                // شبكة أمان: المحفّز ما ردّش. بنفتح كلمة السر بدل ما نقفل عليه التطبيق
                toPassword.run();
            }
        };
        // لو المحفّز علّق أو رمى، الشاشة بترجع لكلمة السر لوحدها
        ui.postDelayed(escape, 25000);

        final Cipher cipher;
        try {
            cipher = SecureStore.decryptCipher(a);
        } catch (Exception e) {
            if (!done[0]) { done[0] = true; ui.removeCallbacks(escape); toPassword.run(); }
            return;
        }
        if (cipher == null) {
            // المفتاح اتبطّل (بصمات جديدة أو تغيير قفل الشاشة). بدل ما نقفله بره،
            // بنمسح المفتاح القديم ونعيد التسجيل على طول لو الجلسة السادة موجودة.
            SecureStore.clear(a);
            SecureStore.resetKey();
            // مفيش تفعيل تلقائي على أي فشل — كلمة السر هي الطريق، والبصمة تتظبط من الإعدادات
            if (!done[0]) { done[0] = true; ui.removeCallbacks(escape); toPassword.run(); }
            return;
        }
        try {
            Bio.prompt(a, cipher, "افتح عيادتك", "بصمتك أو وشك",
                    new Bio.Cb() {
                        @Override public void ok(Cipher c) {
                            if (done[0]) return;
                            done[0] = true;
                            ui.removeCallbacks(escape);
                            String refresh = SecureStore.decrypt(a, c);
                            if (refresh == null || refresh.isEmpty()) {
                                SecureStore.clear(a);
                                toPassword.run();
                                return;
                            }
                            try {
                                Fb.restore(refresh);
                                Fb.refreshNow();
                                Session.save(a);
                                unlocked = true;
                                proceed.run();
                            } catch (Exception e) {
                                U.toast(a, "الجلسة انتهت — ادخل بكلمة السر");
                                toPassword.run();
                            }
                        }

                        @Override public void fail(String why) {
                            if (done[0]) return;
                            done[0] = true;
                            ui.removeCallbacks(escape);
                            toPassword.run();
                        }
                    });
        } catch (Exception e) {
            if (!done[0]) { done[0] = true; ui.removeCallbacks(escape); toPassword.run(); }
        }
    }
}
