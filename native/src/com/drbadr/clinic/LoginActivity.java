package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.util.Map;

public class LoginActivity extends Activity {

    EditText etEmail, etPass;
    Button btnLogin;
    TextView tvErr, tvStatus;
    boolean busy = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_login);
        etEmail = findViewById(R.id.etEmail);
        etPass = findViewById(R.id.etPass);
        btnLogin = findViewById(R.id.btnLogin);
        tvErr = findViewById(R.id.tvErr);
        tvStatus = findViewById(R.id.tvStatus);

        String savedMail = Session.email(this);
        if (savedMail != null && !savedMail.isEmpty()) etEmail.setText(savedMail);

        btnLogin.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { doLogin(); }
        });

        String refresh = Session.refresh(this);
        if (refresh != null && !refresh.isEmpty()) autoLogin();
    }

    void setBusy(boolean on, String msg) {
        busy = on;
        btnLogin.setEnabled(!on);
        btnLogin.setText(on ? "بندخل…" : "دخول");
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

    void autoLogin() {
        setBusy(true, "بندخل بالحساب المحفوظ…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    Session.restore(LoginActivity.this);
                    error = checkMember();
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                    Session.clear(LoginActivity.this);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) { go(); return; }
                        setBusy(false, "");
                    }
                });
            }
        });
    }

    void doLogin() {
        if (busy) return;
        final String mail = etEmail.getText().toString().trim();
        final String pass = etPass.getText().toString();
        if (mail.isEmpty() || pass.isEmpty()) { showErr("اكتب الإيميل وكلمة السر"); return; }
        tvErr.setVisibility(View.GONE);
        setBusy(true, "بنسجل الدخول…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    Fb.signIn(mail, pass);
                    error = checkMember();
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) { Session.save(LoginActivity.this); go(); return; }
                        setBusy(false, "");
                        showErr(fe);
                    }
                });
            }
        });
    }

    /** يتأكد إن الحساب عضو مفعّل في العيادة — نفس شرط تطبيق الويب */
    String checkMember() throws Exception {
        Map<String, Object> u = Fb.getDoc("clinics/" + Fb.CLINIC + "/users/" + Fb.uid());
        if (u == null) return "الحساب ده مش متسجل في العيادة — اطلب من الدكتور يضيفك";
        Object active = u.get("active");
        if (Boolean.FALSE.equals(active) || "false".equals(String.valueOf(active)))
            return "حسابك لسه مش مفعّل — اطلب من الدكتور يفعّله";
        Store.me = u;
        return null;
    }

    void go() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
