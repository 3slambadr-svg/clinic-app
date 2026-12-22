package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ربط شاشة تسجيل المساعد بالمخزن: إنشاء الحساب في Firebase Auth، وبعدها مستند
 * users/{uid} بحالة active:false — يعني «طلب انضمام» بيظهر للدكتور في الإعدادات،
 * والموافقة هي اللي بتفتح الحساب. نفس مسار الصفحة (app.js:5493-5512 + firebase-sync.js:106-111).
 */
final class SignupWiring implements AssistantSignupActivity.Host {

    /** نفس فترة الصفحة: قراءة واحدة كل 12 ثانية على مستند واحد (مش refresh كامل). */
    static final long WATCH_MS = 12000L;

    private static SignupWiring instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable watch;
    private String watchingUid;

    private SignupWiring() {
    }

    static SignupWiring get() {
        if (instance == null) instance = new SignupWiring();
        return instance;
    }

    /** تفتح شاشة تسجيل المساعد بالربط بتاعها. */
    static void open(Activity from) {
        AssistantSignupActivity.HOST = get();
        AssistantSignupActivity.CLINIC_NAME = U.s(Store.clinic, "name");
        from.startActivity(new Intent(from, AssistantSignupActivity.class));
    }

    @Override
    public void signUp(final AssistantSignupActivity screen, final String name,
                       final String email, final String password) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                String uid = null;
                try {
                    JSONObject body = new JSONObject();
                    body.put("email", email == null ? "" : email);
                    body.put("password", password == null ? "" : password);
                    body.put("returnSecureToken", true);
                    JSONObject r = Fb.req("POST", Fb.IDP + "signUp?key=" + Fb.API_KEY,
                            body.toString(), false, false);
                    Fb.applyAuth(r);
                    uid = Fb.uid();
                    if (uid == null || uid.isEmpty()) throw new Exception("مفيش معرّف حساب");
                    Map<String, Object> doc = new LinkedHashMap<>();
                    doc.put("name", name == null ? "" : name.trim());
                    doc.put("email", email == null ? "" : email.trim().toLowerCase());
                    doc.put("role", "assistant");
                    doc.put("perms", new LinkedHashMap<String, Object>());
                    doc.put("active", Boolean.FALSE);
                    doc.put("createdAt", U.isoNow());
                    Fb.create("users", uid, doc);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                final String fuid = uid;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (screen != null) screen.setBusy(false);
                        if (fe != null) {
                            if (screen != null) screen.showToast(fe);
                            return;
                        }
                        Session.save(screen);
                        if (screen != null) screen.showAccountCreated(name);
                        startWatch(screen, fuid);
                    }
                });
            }
        });
    }

    /** «رجوع لتسجيل الدخول» — نقفل الشاشة وبنرجع للدخول. */
    @Override
    public void openLogin(AssistantSignupActivity screen, String email, String password) {
        stopWatch();
        if (screen != null) screen.finish();
    }

    /** «خروج» من شاشة الانتظار. */
    @Override
    public void logout(final AssistantSignupActivity screen) {
        stopWatch();
        if (screen == null) return;
        Session.clear(screen);
        Fb.signOut();
        screen.finish();
    }

    /* ── الانتظار لحد ما الدكتور يوافق ─────────────────────────────────────────────────────── */

    private void startWatch(final Activity screen, String uid) {
        stopWatch();
        if (uid == null || uid.isEmpty()) return;
        watchingUid = uid;
        watch = new Runnable() {
            @Override public void run() {
                final Activity host = screen;
                Fb.run(new Runnable() {
                    @Override public void run() {
                        Boolean active = null;
                        try {
                            Map<String, Object> u = Fb.getDoc(
                                    "clinics/" + Fb.CLINIC + "/users/" + watchingUid);
                            if (u != null) active = Boolean.TRUE.equals(u.get("active"));
                        } catch (Exception ignored) {
                        }
                        final Boolean fa = active;
                        main.post(new Runnable() {
                            @Override public void run() {
                                if (fa != null && fa.booleanValue()) {
                                    stopWatch();
                                    if (host != null) {
                                        host.startActivity(new Intent(host, MainActivity.class));
                                        host.finish();
                                    }
                                    return;
                                }
                                if (watch != null) main.postDelayed(watch, WATCH_MS);
                            }
                        });
                    }
                });
            }
        };
        main.postDelayed(watch, WATCH_MS);
    }

    void stopWatch() {
        if (watch != null) {
            main.removeCallbacks(watch);
            watch = null;
        }
        watchingUid = null;
    }
}
