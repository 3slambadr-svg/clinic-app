package com.drbadr.clinic;

import android.content.Intent;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.json.JSONObject;

/**
 * LoginStoreData — the app layer behind {@link LoginActivity}: the page's cloud login, the
 * assistant sign-up, the password reset, and the 12-second approval watch.
 *
 * <p>Ported from the page's own flow, not invented:
 * <pre>
 *   cloudLogin         app.js:5486-5491   Cloud.signIn(email, pass)
 *   enterCloudApp      app.js:1266-1298   read users/{uid} · no doc → create the join request ·
 *                                         active === false → the pending screen + the watch ·
 *                                         otherwise open the app
 *   cloudSignup        app.js:5493-5512   Cloud.signUp(email, pass) then createPendingAssistant
 *   createPendingAssistant  firebase-sync.js:106-111
 *                                         users/{uid} = {name, email(lowercase), role:'assistant',
 *                                         perms:{}, active:false, createdAt:<server time>}
 *   startPendingWatch  app.js:1305-1313    every 12000 ms re-read the doc; active !== false → open
 *   cloudReset         app.js:5514-5518   Cloud.resetPassword(email) → «لو الإيميل مسجل، اللينك هيوصلك»
 * </pre>
 *
 * <p>Every read and write goes to the same tree the page uses — {@code clinics/main2/users/{uid}} —
 * so an assistant created here appears in the doctor's «طلبات انضمام» card, and approving it there
 * (SettingsStoreData.approveUser) is what releases the watch below.
 *
 * <p><b>Two calls Fb does not have, composed from Fb's own transport rather than duplicated:</b>
 * <ol>
 *   <li>{@code Fb.signUp} — Firebase Auth's {@code accounts:signUp}. Built here as
 *       {@code Fb.req("POST", Fb.IDP + "signUp?key=" + Fb.API_KEY, …)} + {@code Fb.applyAuth(…)}:
 *       the same two package calls the previous native login screen made inline.</li>
 *   <li>{@code Fb.resetPassword} — {@code accounts:sendOobCode} with
 *       {@code requestType: PASSWORD_RESET}, same composition.</li>
 * </ol>
 * Both belong in Fb (six lines each); they are here because they are not there. See the report.
 *
 * <p><b>createdAt is a client ISO stamp, and that is a deliberate, reported difference:</b> the page
 * writes {@code FieldValue.serverTimestamp()}. A Firestore REST document create cannot carry a server
 * timestamp — it needs {@code documents:commit} with an {@code updateTransforms} entry — and
 * {@code Fb.create} posts to the documents endpoint. Writing the field with the device clock (what
 * the previous native screen did, {@code U.isoNow()}) keeps the document valid for the rules and the
 * key correct; the exact Fb method to add for a true server timestamp is in the report.
 *
 * <p>Usage: set the statics before showing the screen —
 * {@code LoginActivity.DATA = new LoginStoreData(ctx); LoginActivity.ACTIONS = (LoginActivity.LoginActions) LoginActivity.DATA;}
 * and call {@link #stopPendingWatch()} from the screen's {@code onDestroy()}.
 */
public final class LoginStoreData implements LoginActivity.LoginData, LoginActivity.LoginActions {

    /** app.js:1312 — the page's own watch interval. */
    private static final long PENDING_POLL_MS = 12000L;

    /** app.js:1043 — the pending screen's heading; the login screen has no pending body of its own. */
    private static final String T_PENDING_HEAD = "حسابك مستني موافقة الدكتور";

    /** firebase-sync.js userDoc(): clinicDoc().collection('users').doc(uid) under clinics/main2. */
    private static final String USERS = "clinics/" + Fb.CLINIC + "/users/";

    private final Map<String, Object> localSettings;

    private LoginActivity pendingScreen;
    private Runnable pendingTick;
    private boolean watching;

    public LoginStoreData() {
        this(null);
    }

    /** localSettings = the shell's settings map (only "theme" is read here), or null. */
    public LoginStoreData(Map<String, Object> localSettings) {
        this.localSettings = localSettings;
    }

    /* =====================================================================================
       LoginActivity.LoginData
       ===================================================================================== */

    /**
     * null on purpose: the page hardcodes «عيادة دكتور محمود سعيد بدر» in the lock card
     * (index.html), so the screen's own DEFAULT_CLINIC is what the page shows. Return
     * {@code Store.clinic.get("name")} here if the app should show a renamed clinic instead.
     */
    @Override
    public String clinicName() {
        return null;
    }

    /** db.settings.theme == "dark"; light when nothing is saved, like defaultDB().settings. */
    @Override
    public boolean darkTheme() {
        Object v = localSettings == null ? null : localSettings.get("theme");
        return v != null && "dark".equals(String.valueOf(v).trim());
    }

    /* =====================================================================================
       LoginActivity.LoginActions
       ===================================================================================== */

    /** app.js:5486-5491 → enterCloudApp. */
    @Override
    public void onSignIn(final LoginActivity screen, final String email, final String password) {
        if (screen == null) {
            return;
        }
        stopPendingWatch();
        Fb.run(new Runnable() {
            @Override
            public void run() {
                String code = "";
                String error = null;
                try {
                    Fb.signIn(email, password);
                } catch (Exception e) {
                    code = authCode(e);
                    error = errorText(e);
                }
                final String fc = code;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fe != null) {
                            screen.showError(LoginActivity.authError(fc, fe));
                            return;
                        }
                        Session.save(screen);   // the refresh token, the way the old screen kept it
                        enter(screen);
                    }
                });
            }
        });
    }

    /** app.js:5514-5518 → Cloud.resetPassword, then the page's «اللينك هيوصلك». */
    @Override
    public void onForgotPassword(final LoginActivity screen, final String email) {
        if (screen == null) {
            return;
        }
        Fb.run(new Runnable() {
            @Override
            public void run() {
                String code = "";
                String error = null;
                try {
                    JSONObject body = new JSONObject();
                    body.put("requestType", "PASSWORD_RESET");
                    body.put("email", email == null ? "" : email);
                    Fb.req("POST", Fb.IDP + "sendOobCode?key=" + Fb.API_KEY, body.toString(), false, false);
                } catch (Exception e) {
                    code = authCode(e);
                    error = errorText(e);
                }
                final String fc = code;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fe != null) {
                            screen.showError(LoginActivity.authError(fc, fe));
                            return;
                        }
                        screen.showResetSent();
                    }
                });
            }
        });
    }

    /**
     * «مساعد جديد؟ اعمل حساب» is a different screen on the page too (the screen's own note: it is
     * routed out through here). No signup screen exists in this project yet, so this does nothing
     * rather than invent one; the signup screen should call {@link #signUpAssistant} from its own
     * submit button. Named in the report.
     */
    @Override
    public void onNewAssistant(LoginActivity screen) {
        // «مساعد جديد؟ اعمل حساب» — بيفتح شاشة تسجيل المساعد الحقيقية
        if (screen != null) SignupWiring.open(screen);
    }

    /* =====================================================================================
       The assistant sign-up the signup screen calls (app.js:5493-5512)
       ===================================================================================== */

    /**
     * Creates the Firebase Auth user, then the pending membership doc, then starts the watch.
     * The page then calls enterCloudApp, which shows the pending screen because active is false.
     */
    public void signUpAssistant(final LoginActivity screen, final String name,
                                final String email, final String password) {
        Fb.run(new Runnable() {
            @Override
            public void run() {
                String code = "";
                String error = null;
                try {
                    JSONObject body = new JSONObject();
                    body.put("email", email == null ? "" : email);
                    body.put("password", password == null ? "" : password);
                    body.put("returnSecureToken", true);
                    JSONObject r = Fb.req("POST", Fb.IDP + "signUp?key=" + Fb.API_KEY, body.toString(), false, false);
                    Fb.applyAuth(r);
                } catch (Exception e) {
                    code = authCode(e);
                    error = errorText(e);
                }
                final String fc = code;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fe != null) {
                            if (screen != null) {
                                screen.showError(LoginActivity.authError(fc, fe));
                            }
                            return;
                        }
                        if (screen != null) {
                            Session.save(screen);
                        }
                        createPendingAssistant(screen, name, email);
                    }
                });
            }
        });
    }

    /**
     * firebase-sync.js:106-111 — the exact pending payload the rules accept for a self-created
     * membership doc: role assistant, active false, email equal to the auth email (lowercase),
     * perms empty. An existing doc is not an error (the page re-sends the request after the doctor
     * deletes the account), so a 409 is treated as success.
     */
    public void createPendingAssistant(final LoginActivity screen, String name, String email) {
        final String uid = Fb.uid();
        if (uid == null || uid.isEmpty()) {
            if (screen != null) {
                screen.showError(LoginActivity.authError("auth/network-request-failed", ""));
            }
            return;
        }
        String mail = email == null || email.isEmpty() ? (Fb.email() == null ? "" : Fb.email()) : email;
        String who = name == null ? "" : name.trim();
        if (who.isEmpty()) {
            String local = mail.contains("@") ? mail.substring(0, mail.indexOf('@')) : mail;
            who = local;
        }
        final Map<String, Object> doc = new LinkedHashMap<String, Object>();
        doc.put("name", who);
        doc.put("email", mail.toLowerCase(Locale.ROOT));
        doc.put("role", "assistant");
        doc.put("perms", new LinkedHashMap<String, Object>());
        doc.put("active", Boolean.FALSE);
        doc.put("createdAt", U.isoNow());   // the page's serverTimestamp(); see the class note

        Fb.run(new Runnable() {
            @Override
            public void run() {
                String error = null;
                try {
                    Fb.create("users", uid, doc);
                } catch (Exception e) {
                    if (!(e instanceof Fb.Err) || ((Fb.Err) e).code != 409) {
                        error = errorText(e);      // 409 = the doc is already there, which is fine
                    }
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        Store.me = doc;
                        if (fe != null) {
                            if (screen != null) {
                                screen.showError(fe);
                            }
                            return;
                        }
                        if (screen != null) {
                            screen.setBusy(false);
                            screen.showToast(T_PENDING_HEAD);
                        }
                        startPendingWatch(screen);
                    }
                });
            }
        });
    }

    /* =====================================================================================
       enterCloudApp + the 12-second approval watch
       ===================================================================================== */

    /** app.js:1266-1298 — membership decides which of the three states the app is in. */
    private void enter(final LoginActivity screen) {
        final String uid = Fb.uid();
        if (uid == null || uid.isEmpty()) {
            screen.showError(LoginActivity.authError("auth/network-request-failed", ""));
            return;
        }
        Fb.run(new Runnable() {
            @Override
            public void run() {
                Map<String, Object> mine = null;
                String error = null;
                try {
                    mine = Fb.getDoc(USERS + uid);
                } catch (Exception e) {
                    if (e instanceof Fb.Err && ((Fb.Err) e).code == 404) {
                        mine = null;                       // no membership doc yet — not an error
                    } else {
                        error = errorText(e);
                    }
                }
                final Map<String, Object> fm = mine;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fe != null) {
                            screen.showError(fe);
                            return;
                        }
                        if (fm == null) {
                            // The account exists in Firebase but not in the clinic (the doctor removed
                            // it): ask to join again, exactly as the page does.
                            createPendingAssistant(screen, "", "");
                            return;
                        }
                        Store.me = fm;
                        if (active(fm)) {
                            open(screen);
                            return;
                        }
                        screen.setBusy(false);
                        screen.showToast(T_PENDING_HEAD);
                        startPendingWatch(screen);
                    }
                });
            }
        });
    }

    /** Starts (or keeps) the page's 12-second approval watch for the signed-in account. */
    public void startPendingWatch(LoginActivity screen) {
        if (screen != null) {
            pendingScreen = screen;
        }
        if (watching) {
            return;
        }
        final LoginActivity target = pendingScreen;
        if (target == null) {
            return;
        }
        watching = true;
        pendingTick = new Runnable() {
            @Override
            public void run() {
                if (!watching) {
                    return;
                }
                final String uid = Fb.uid();
                if (uid == null || uid.isEmpty()) {
                    stopPendingWatch();
                    return;
                }
                Fb.run(new Runnable() {
                    @Override
                    public void run() {
                        Map<String, Object> mine = null;
                        try {
                            mine = Fb.getDoc(USERS + uid);
                        } catch (Exception e) {
                            mine = null;                    // still no connection: try again next tick
                        }
                        final Map<String, Object> fm = mine;
                        Fb.MAIN.post(new Runnable() {
                            @Override
                            public void run() {
                                if (!watching) {
                                    return;
                                }
                                if (fm != null && active(fm)) {
                                    watching = false;
                                    Store.me = fm;
                                    open(target);
                                    return;
                                }
                                schedule();
                            }
                        });
                    }
                });
            }
        };
        schedule();
    }

    /** Stops the watch. Call it from the screen's onDestroy(), and it also runs after a sign-in. */
    public void stopPendingWatch() {
        watching = false;
        if (pendingTick != null) {
            Fb.MAIN.removeCallbacks(pendingTick);
        }
        pendingTick = null;
    }

    private void schedule() {
        if (watching && pendingTick != null) {
            Fb.MAIN.postDelayed(pendingTick, PENDING_POLL_MS);
        }
    }

    /** app.js:1290-1296 — the session is already saved; hand the user to the app. */
    private void open(LoginActivity screen) {
        stopPendingWatch();
        Session.save(screen);
        // الدخول بكلمة السر معناه إن الجلسة دي مفتوحة ومأكدة — البوّابة ما تسألش بصمة،
        // وما ترجعش لجلسة قديمة محفوظة (اللي ممكن تكون لحساب تاني على نفس الموبايل).
        BioGate.markUnlocked();
        // أول دخول بكلمة السر: بنعرض عليه البصمة مرة واحدة بعد ما التطبيق يفتح
        BioGate.offerAfterLogin(screen);
        screen.startActivity(new Intent(screen, MainActivity.class));
        screen.finish();
    }

    /* =====================================================================================
       The page's `active !== false` and its auth error codes
       ===================================================================================== */

    /** app.js:1289 — a missing field counts as active; only an explicit false is pending. */
    private static boolean active(Map<String, Object> doc) {
        Object v = doc.get("active");
        if (v == null) {
            return true;
        }
        if (v instanceof Boolean) {
            return ((Boolean) v).booleanValue();
        }
        return !"false".equals(String.valueOf(v).trim());
    }

    /**
     * Firebase REST error body → the code strings {@link LoginActivity#authError} understands.
     * The REST layer returns the same names the web SDK prefixes with "auth/".
     */
    private static String authCode(Exception e) {
        if (!(e instanceof Fb.Err)) {
            return "";
        }
        String body = ((Fb.Err) e).body == null ? "" : ((Fb.Err) e).body;
        if (body.contains("EMAIL_NOT_FOUND")) {
            return "auth/user-not-found";
        }
        if (body.contains("INVALID_PASSWORD")) {
            return "auth/wrong-password";
        }
        if (body.contains("INVALID_LOGIN_CREDENTIALS")) {
            return "auth/invalid-credential";
        }
        if (body.contains("EMAIL_EXISTS")) {
            return "auth/email-already-in-use";
        }
        if (body.contains("WEAK_PASSWORD")) {
            return "auth/weak-password";
        }
        if (body.contains("INVALID_EMAIL") || body.contains("MISSING_EMAIL")) {
            return "auth/invalid-email";
        }
        if (body.contains("TOO_MANY_ATTEMPTS")) {
            return "auth/too-many-requests";
        }
        if (body.contains("OPERATION_NOT_ALLOWED")) {
            return "auth/operation-not-allowed";
        }
        return "";
    }

    /** The Arabic text to fall back on when there is no auth code: Fb's own wording. */
    private static String errorText(Exception e) {
        return Fb.errMsg(e);
    }
}
