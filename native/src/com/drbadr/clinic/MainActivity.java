package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * الشل: توب بار + 4 تابات + التنقل. ملكيته للّيد (مفيش حد تاني بيلمسه).
 * الشاشات نفسها في ملفات منفصلة: PatientsTab / BookingsTab / PaymentsTab / AccountTab.
 */
public class MainActivity extends Activity {

    public static final String VERSION = "1.0.0-stage1 · 2026-12-22";

    static final int T_BOOKINGS = 0, T_PATIENTS = 1, T_PAYMENTS = 2, T_ACCOUNT = 3;

    int tab = T_BOOKINGS;
    FrameLayout content;
    TextView tvClinic;
    final LinearLayout[] navs = new LinearLayout[4];
    final ImageView[] icons = new ImageView[4];
    final TextView[] labels = new TextView[4];

    Tab bookingsTab, patientsTab, paymentsTab, accountTab;

    final Runnable onData = new Runnable() {
        @Override public void run() {
            tvClinic.setText(U.s(Store.clinic, "name").isEmpty() ? getString(R.string.app_name) : U.s(Store.clinic, "name"));
            navs[T_PAYMENTS].setVisibility(Store.can("accounts") ? View.VISIBLE : View.GONE);
            updateCurrent();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        content = findViewById(R.id.content);
        tvClinic = findViewById(R.id.tvClinic);

        navs[0] = findViewById(R.id.navBookings);
        navs[1] = findViewById(R.id.navPatients);
        navs[2] = findViewById(R.id.navPayments);
        navs[3] = findViewById(R.id.navAccount);
        icons[0] = findViewById(R.id.icNavBookings);
        icons[1] = findViewById(R.id.icNavPatients);
        icons[2] = findViewById(R.id.icNavPayments);
        icons[3] = findViewById(R.id.icNavAccount);
        labels[0] = findViewById(R.id.txNavBookings);
        labels[1] = findViewById(R.id.txNavPatients);
        labels[2] = findViewById(R.id.txNavPayments);
        labels[3] = findViewById(R.id.txNavAccount);

        for (int i = 0; i < 4; i++) {
            final int t = i;
            navs[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (t == T_PAYMENTS && !Store.can("accounts")) {
                        U.toast(MainActivity.this, "الفلوس دي صلاحية المدير");
                        return;
                    }
                    select(t);
                }
            });
        }

        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(MainActivity.this, "بنجدد من السحابة…");
                Store.refresh(null);
            }
        });
        findViewById(R.id.btnLogout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        });

        bookingsTab = new BookingsTab(this);
        patientsTab = new PatientsTab(this);
        paymentsTab = new PaymentsTab(this);
        accountTab = new AccountTab(this);
        bookingsTab.build();
        patientsTab.build();
        paymentsTab.build();
        accountTab.build();

        if (!Store.can("accounts")) navs[T_PAYMENTS].setVisibility(View.GONE);

        // لو أندرويد قتل العملية ورجع فتح الشل من غير جلسة في الذاكرة: نرجّع الجلسة من المحفوظ،
        // ولو مفيش جلسة صالحة نروح لشاشة الدخول بدل ما المدير يقعد من غير تاب الفلوس.
        if (Fb.uid() == null) {
            if (Session.refresh(this).isEmpty()) {
                goLogin();
                return;
            }
            Fb.run(new Runnable() {
                @Override public void run() {
                    boolean restored;
                    try {
                        Session.restore(MainActivity.this);
                        restored = Fb.uid() != null;
                    } catch (Exception e) {
                        restored = false;
                    }
                    final boolean okRestore = restored;
                    Fb.MAIN.post(new Runnable() {
                        @Override public void run() {
                            if (!okRestore) { goLogin(); return; }
                            Store.refresh(null);
                        }
                    });
                }
            });
        }

        Store.addListener(onData);
        select(T_BOOKINGS);
        Store.refresh(null);
    }

    @Override protected void onResume() {
        super.onResume();
        updateCurrent();
        // مفيش سحب دوري — عشان حدود فايربيز المجانية. تحديث لما بقالنا فترة مسكرين أو بزرار التحديث.
        if (Store.lastSync == 0 || System.currentTimeMillis() - Store.lastSync > 10 * 60 * 1000L) {
            Store.refresh(null);
        }
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    public void select(int t) {
        tab = t;
        content.removeAllViews();
        Tab view = t == T_BOOKINGS ? bookingsTab : t == T_PATIENTS ? patientsTab : t == T_PAYMENTS ? paymentsTab : accountTab;
        content.addView(view.build(), new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        paintNav();
        updateCurrent();
    }

    void paintNav() {
        for (int i = 0; i < 4; i++) {
            boolean on = i == tab;
            int color = on ? 0xFF0F766E : 0xFF5C6B77;
            icons[i].setColorFilter(color);
            labels[i].setTextColor(color);
            labels[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    void updateCurrent() {
        Tab t = tab == T_BOOKINGS ? bookingsTab : tab == T_PATIENTS ? patientsTab : tab == T_PAYMENTS ? paymentsTab : accountTab;
        if (t != null) t.update();
    }

    void goLogin() {
        startActivity(new Intent(MainActivity.this, LoginActivity.class));
        finish();
    }

    void logout() {
        new AlertDialog.Builder(this)
                .setTitle("خروج")
                .setMessage("تقفل التطبيق وتخرج من الحساب؟")
                .setPositiveButton("خروج", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Session.clear(MainActivity.this);
                        Fb.signOut();
                        startActivity(new Intent(MainActivity.this, LoginActivity.class));
                        finish();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
}
