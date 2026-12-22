package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * شاشة الدخول: نفس حسابات Firebase بتاعة صفحة الويب.
 * 1) دخول بالإيميل وكلمة السر
 * 2) التأكد إن الحساب عضو مفعّل في العيادة (clinics/main2/users/{uid})
 * 3) لو الحساب مش موجود في العيادة: بيتبعت طلب انضمام للدكتور (زي صفحة الويب)
 * 4) لو لسه مش مفعّل: شاشة انتظار مع «تحقق تاني» (مفيش سحب تلقائي)
 * 5) استرجاع كلمة السر وإنشاء حساب مساعد من نفس الشاشة
 */
public class LoginActivity extends Activity {

    static final int MODE_LOGIN = 0, MODE_SIGNUP = 1;

    /** نتيجة فحص العضوية */
    static final int MEMBER_OK = 0, MEMBER_PENDING = 1, MEMBER_PENDING_NEW = 2;

    static final String IDP = "https://identitytoolkit.googleapis.com/v1/accounts:";

    EditText etEmail, etPass, etName, etPass2;
    Button btnLogin, btnForgot, btnSwitch, btnRecheck, btnPendingLogout;
    TextView tvErr, tvStatus, tvHint, tvPendingName, tvPendingMsg;
    LinearLayout panelAuth, panelPending, boxSignup, boxPass2;

    int mode = MODE_LOGIN;
    boolean busy = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_login);

        etEmail = findViewById(R.id.etEmail);
        etPass = findViewById(R.id.etPass);
        etName = findViewById(R.id.etName);
        etPass2 = findViewById(R.id.etPass2);
        btnLogin = findViewById(R.id.btnLogin);
        btnForgot = findViewById(R.id.btnForgot);
        btnSwitch = findViewById(R.id.btnSwitch);
        btnRecheck = findViewById(R.id.btnRecheck);
        btnPendingLogout = findViewById(R.id.btnPendingLogout);
        tvErr = findViewById(R.id.tvErr);
        tvStatus = findViewById(R.id.tvStatus);
        tvHint = findViewById(R.id.tvHint);
        tvPendingName = findViewById(R.id.tvPendingName);
        tvPendingMsg = findViewById(R.id.tvPendingMsg);
        panelAuth = findViewById(R.id.panelAuth);
        panelPending = findViewById(R.id.panelPending);
        boxSignup = findViewById(R.id.boxSignup);
        boxPass2 = findViewById(R.id.boxPass2);

        String savedMail = Session.email(this);
        if (savedMail != null && !savedMail.isEmpty()) etEmail.setText(savedMail);

        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (mode == MODE_SIGNUP) doSignup(); else doLogin();
            }
        });
        btnSwitch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(mode == MODE_SIGNUP ? MODE_LOGIN : MODE_SIGNUP); }
        });
        btnForgot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { askReset(); }
        });
        btnRecheck.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { recheck(); }
        });
        btnPendingLogout.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { signOutToForm(""); }
        });
        etPass.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    if (mode == MODE_SIGNUP) doSignup(); else doLogin();
                    return true;
                }
                return false;
            }
        });

        String refresh = Session.refresh(this);
        if (refresh != null && !refresh.isEmpty()) autoLogin();
    }

    // ------------------------------------------------------------- واجهة

    void setMode(int m) {
        mode = m;
        boolean signup = m == MODE_SIGNUP;
        boxSignup.setVisibility(signup ? View.VISIBLE : View.GONE);
        boxPass2.setVisibility(signup ? View.VISIBLE : View.GONE);
        btnLogin.setText(signup ? "إنشاء الحساب" : "دخول");
        btnSwitch.setText(signup ? "عندي حساب — دخول" : "مساعد جديد؟ اعمل حساب");
        tvHint.setText(signup
                ? "اعمل حسابك بنفس الإيميل اللي الدكتور يعرفه، وبعدها هو يوافق عليك من الإعدادات"
                : "نفس حساب العيادة بتاع صفحة الويب — نفس البيانات");
        tvErr.setVisibility(View.GONE);
        tvStatus.setVisibility(View.GONE);
    }

    void showAuth() {
        panelAuth.setVisibility(View.VISIBLE);
        panelPending.setVisibility(View.GONE);
    }

    void showPending(String name, String msg) {
        panelAuth.setVisibility(View.GONE);
        panelPending.setVisibility(View.VISIBLE);
        if (name != null && !name.trim().isEmpty()) {
            tvPendingName.setText(name.trim());
            tvPendingName.setVisibility(View.VISIBLE);
        } else {
            tvPendingName.setVisibility(View.GONE);
        }
        tvPendingMsg.setText(msg);
    }

    void setBusy(boolean on, String msg) {
        busy = on;
        btnLogin.setEnabled(!on);
        btnForgot.setEnabled(!on);
        btnSwitch.setEnabled(!on);
        btnRecheck.setEnabled(!on);
        if (on) btnLogin.setText(mode == MODE_SIGNUP ? "بنعمل الحساب…" : "بندخل…");
        else btnLogin.setText(mode == MODE_SIGNUP ? "إنشاء الحساب" : "دخول");
        if (msg != null && !msg.isEmpty()) {
            tvStatus.setVisibility(View.VISIBLE);
            tvStatus.setText(msg);
        } else {
            tvStatus.setVisibility(View.GONE);
        }
    }

    void showErr(String msg) {
        tvErr.setVisibility(View.VISIBLE);
        tvErr.setText(msg);
    }

    void hideKeyboard() {
        View v = getCurrentFocus();
        if (v != null) {
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (im != null) im.hideSoftInputFromWindow(v.getWindowToken(), 0);
        }
    }

    // ------------------------------------------------------------- دخول

    void autoLogin() {
        setBusy(true, "بندخل بالحساب المحفوظ…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int state = MEMBER_OK;
                boolean auth = false;
                try {
                    Session.restore(LoginActivity.this);
                    state = checkMember();
                } catch (Exception e) {
                    error = authErr(e);
                    // بنمسح الجلسة لو المشكلة في الحساب نفسه (توكن بايظ/حساب متوقف)، مش لو النت قطع
                    auth = e instanceof Fb.Err && ((Fb.Err) e).code >= 400 && ((Fb.Err) e).code < 500;
                    if (auth) Session.clear(LoginActivity.this);
                }
                final String fe = error;
                final int fs = state;
                final boolean fa = auth;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        setBusy(false, "");
                        if (fe != null) {
                            showAuth();
                            showErr(fa ? "سجّل دخول تاني — " + fe : fe);
                            return;
                        }
                        afterMember(fs);
                    }
                });
            }
        });
    }

    void doLogin() {
        if (busy) return;
        hideKeyboard();
        final String mail = etEmail.getText().toString().trim();
        final String pass = etPass.getText().toString();
        tvErr.setVisibility(View.GONE);
        if (mail.isEmpty() || pass.isEmpty()) { showErr("اكتب الإيميل وكلمة السر"); return; }
        setBusy(true, "بنسجل الدخول…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int state = MEMBER_OK;
                try {
                    Fb.signIn(mail, pass);
                    state = checkMember();
                } catch (Exception e) {
                    error = authErr(e);
                }
                final String fe = error;
                final int fs = state;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { setBusy(false, ""); showErr(fe); return; }
                        Session.save(LoginActivity.this);
                        setBusy(false, "");
                        afterMember(fs);
                    }
                });
            }
        });
    }

    void doSignup() {
        if (busy) return;
        hideKeyboard();
        final String name = etName.getText().toString().trim();
        final String mail = etEmail.getText().toString().trim();
        final String pass = etPass.getText().toString();
        final String pass2 = etPass2.getText().toString();
        tvErr.setVisibility(View.GONE);
        if (name.isEmpty()) { showErr("اكتب اسمك"); return; }
        if (mail.isEmpty() || pass.isEmpty()) { showErr("اكتب الإيميل وكلمة السر"); return; }
        if (pass.length() < 6) { showErr("كلمة السر 6 حروف على الأقل"); return; }
        if (!pass.equals(pass2)) { showErr("كلمة السر وتأكيدها مش زي بعض"); return; }
        setBusy(true, "بنعمل حسابك…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int state = MEMBER_OK;
                try {
                    signUp(mail, pass);
                    state = checkMember();
                } catch (Exception e) {
                    error = authErr(e);
                }
                final String fe = error;
                final int fs = state;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { setBusy(false, ""); showErr(fe); return; }
                        Session.save(LoginActivity.this);
                        setBusy(false, "");
                        afterMember(fs);
                    }
                });
            }
        });
    }

    /** إعادة الفحص بعد ما الدكتور يوافق — بدوسة المستخدم، مفيش سحب دوري */
    void recheck() {
        if (busy) return;
        setBusy(true, "بنشوف موافقة الدكتور…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int state = MEMBER_OK;
                try {
                    if (!Session.restore(LoginActivity.this)) throw new Exception("الجلسة انتهت");
                    state = checkMember();
                } catch (Exception e) {
                    error = authErr(e);
                }
                final String fe = error;
                final int fs = state;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        setBusy(false, "");
                        if (fe != null) { signOutToForm("محتاج تدخل تاني — " + fe); return; }
                        if (fs == MEMBER_PENDING || fs == MEMBER_PENDING_NEW) {
                            tvPendingMsg.setText("لسه مستني موافقة الدكتور. جرّب تاني بعد شوية.");
                            return;
                        }
                        go();
                    }
                });
            }
        });
    }

    void afterMember(int state) {
        if (state == MEMBER_PENDING || state == MEMBER_PENDING_NEW) {
            String name = U.s(Store.me, "name");
            if (name.isEmpty()) name = etName.getText().toString().trim();
            if (name.isEmpty()) name = Fb.email() == null ? "" : Fb.email();
            showPending(name, state == MEMBER_PENDING_NEW
                    ? "طلبك راح للدكتور للموافقة. أول ما يوافق، دوس «تحقق تاني» وهتدخل."
                    : "الدكتور لازم يوافق على حسابك ويحدد صلاحياتك قبل ما تشوف بيانات العيادة.");
            return;
        }
        go();
    }

    void signOutToForm(String note) {
        Session.clear(this);
        Fb.signOut();
        Store.me = new LinkedHashMap<>();
        showAuth();
        etPass.setText("");
        etPass2.setText("");
        tvErr.setVisibility(View.GONE);
        tvStatus.setVisibility(View.GONE);
        if (note != null && !note.isEmpty()) showErr(note);
    }

    void go() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }

    // ------------------------------------------------------- العضوية والصلاحيات

    /**
     * بيتأكد إن الحساب عضو في العيادة.
     * بيرجع MEMBER_OK (مفعّل) أو MEMBER_PENDING/PENDING_NEW، وبيرمي استثناء لأي مشكلة تانية.
     */
    int checkMember() throws Exception {
        String path = "clinics/" + Fb.CLINIC + "/users/" + Fb.uid();
        Map<String, Object> u = null;
        try {
            u = Fb.getDoc(path);
        } catch (Fb.Err e) {
            if (e.code != 404) throw e;   // 404 = مفيش مستند لسه
        }
        if (u == null) {
            // الحساب موجود في Firebase بس مش في العيادة — بنبعت طلب انضمام زي صفحة الويب
            Map<String, Object> doc = new LinkedHashMap<>();
            String name = etName.getText().toString().trim();
            if (name.isEmpty()) {
                String mail = Fb.email() == null ? "" : Fb.email();
                name = mail.contains("@") ? mail.substring(0, mail.indexOf('@')) : mail;
            }
            doc.put("name", name);
            doc.put("email", Fb.email() == null ? "" : Fb.email().toLowerCase(Locale.US));
            doc.put("role", "assistant");
            doc.put("perms", new LinkedHashMap<String, Object>());
            doc.put("active", false);
            doc.put("createdAt", U.isoNow());
            try {
                Fb.create("users", Fb.uid(), doc);
            } catch (Fb.Err e) {
                if (e.code != 409) throw e;   // 409 = اتعمل قبل كده
            }
            Store.me = doc;
            return MEMBER_PENDING_NEW;
        }
        if (!U.b(u, "active")) {
            Store.me = u;
            return MEMBER_PENDING;
        }
        // الدور والصلاحيات: admin بيشوف كل حاجة، assistant حسب perms
        Store.me = u;
        return MEMBER_OK;
    }

    // ------------------------------------------------------- استرجاع كلمة السر

    void askReset() {
        final EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        input.setHint("name@example.com");
        input.setText(etEmail.getText().toString().trim());
        input.setSingleLine(true);
        input.setTextDirection(View.TEXT_DIRECTION_LTR);
        input.setGravity(android.view.Gravity.START);
        int pad = U.dp(this, 16);
        input.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this, R.style.InputDialog)
                .setTitle("استرجاع كلمة السر")
                .setMessage("اكتب إيميلك وهنبعتلك لينك تغيّر منه كلمة السر.")
                .setView(input)
                .setPositiveButton("ابعت اللينك", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { sendReset(input.getText().toString().trim()); }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void sendReset(final String mail) {
        if (mail.isEmpty()) { showErr("اكتب إيميلك الأول"); return; }
        tvErr.setVisibility(View.GONE);
        setBusy(true, "بنبعت اللينك…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    JSONObject body = new JSONObject();
                    body.put("requestType", "PASSWORD_RESET");
                    body.put("email", mail);
                    post(IDP + "sendOobCode?key=" + Fb.API_KEY, body.toString());
                } catch (Exception e) {
                    error = authErr(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        setBusy(false, "");
                        if (fe != null) { showErr(fe); return; }
                        tvStatus.setVisibility(View.VISIBLE);
                        tvStatus.setText("لو الإيميل مسجل، اللينك هيوصلك على البريد.");
                    }
                });
            }
        });
    }

    // ------------------------------------------------------- نداءات Auth الإضافية

    /** إنشاء حساب Firebase جديد (نفس مشروع صفحة الويب) */
    static void signUp(String mail, String pass) throws Exception {
        JSONObject body = new JSONObject();
        body.put("email", mail);
        body.put("password", pass);
        body.put("returnSecureToken", true);
        Fb.applyAuth(post(IDP + "signUp?key=" + Fb.API_KEY, body.toString()));
    }

    /** POST بسيط على Firebase Auth — مستقل عن طبقة Firestore */
    static JSONObject post(String url, String body) throws Exception {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestMethod("POST");
            c.setConnectTimeout(20000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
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
            if (code >= 300) throw new Fb.Err(code, txt);
            return txt == null || txt.trim().isEmpty() ? new JSONObject() : new JSONObject(txt);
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

    /** رسائل الأخطاء بالعربي — بتغطي حالات Auth اللي مش في Fb.errMsg */
    static String authErr(Exception e) {
        if (e instanceof Fb.Err) {
            String b = ((Fb.Err) e).body == null ? "" : ((Fb.Err) e).body;
            if (b.contains("EMAIL_EXISTS")) return "الإيميل ده معمول له حساب بالفعل — سجّل دخول";
            if (b.contains("WEAK_PASSWORD")) return "كلمة السر ضعيفة (6 حروف على الأقل)";
            if (b.contains("INVALID_EMAIL")) return "الإيميل مش صحيح";
            if (b.contains("EMAIL_NOT_FOUND")) return "الإيميل ده مش مسجل";
            if (b.contains("MISSING_EMAIL")) return "اكتب إيميلك";
            if (b.contains("OPERATION_NOT_ALLOWED")) return "الدخول بالإيميل لسه مش مفعّل في Firebase";
            if (b.contains("PERMISSION_DENIED")) return "السحابة رفضت العملية (صلاحيات الحساب)";
        }
        return Fb.errMsg(e);
    }
}
