package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Map;

/**
 * الشل زي صفحة الويب على الموبايل:
 * توب بار (اسم العيادة + بحث + جرس + تحديث + أفاتار) + شريط سفلي بخمسة
 * (الرئيسية · الحجوزات · المرضى · التقارير · المزيد) + دروج بالعشرة تابات.
 * ملكية الشل هنا؛ الشاشات نفسها في ملفاتها.
 */
public class MainActivity extends Activity {

    public static final String VERSION = "1.0.0-stage6 · 2026-12-22";

    // مسارات الصفحة العشرة
    static final int T_HOME = 0, T_BOOKINGS = 1, T_PATIENTS = 2, T_ACCOUNTS = 3, T_EXPENSES = 4,
            T_SUPPLIES = 5, T_RX = 6, T_REPORTS = 7, T_SETTINGS = 8, T_NOTIF = 9;

    static final int NAV_COUNT = 5;
    static final int[] NAV_TARGETS = {T_HOME, T_BOOKINGS, T_PATIENTS, T_REPORTS, -1};

    int tab = T_HOME;

    FrameLayout content;
    TextView tvClinic, tvDrawerName, tvBellBadge;
    EditText etSearch;
    View drawer, scrim, drawerPanel;
    LinearLayout drawerNav;

    final LinearLayout[] navs = new LinearLayout[NAV_COUNT];
    final ImageView[] icons = new ImageView[NAV_COUNT];
    final TextView[] labels = new TextView[NAV_COUNT];

    DashboardTab dashboardTab;
    BookingsTab bookingsTab;
    PatientsTab patientsTab;
    MoneyTab moneyTab;
    ExpensesTab expensesTab;
    SuppliesTab suppliesTab;
    RxTab rxTab;
    SettingsTab settingsTab;
    FollowupsTab followupsTab;
    NotificationsTab notifTab;

    final Runnable onData = new Runnable() {
        @Override public void run() {
            String nm = U.s(Store.clinic, "name");
            tvClinic.setText(nm.isEmpty() ? getString(R.string.app_name) : nm);
            if (tvDrawerName != null) {
                String me = Store.myName();
                tvDrawerName.setText(me.isEmpty() ? nm : me + " · " + (Store.isAdmin() ? "مدير" : "مساعد"));
            }
            paintBell();
            updateCurrent();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        content = findViewById(R.id.content);
        tvClinic = findViewById(R.id.tvClinic);
        tvBellBadge = findViewById(R.id.tvBellBadge);
        etSearch = findViewById(R.id.etSearch);
        drawer = findViewById(R.id.drawer);
        scrim = findViewById(R.id.scrim);
        drawerPanel = findViewById(R.id.drawerPanel);
        drawerNav = findViewById(R.id.drawerNav);
        tvDrawerName = findViewById(R.id.tvDrawerName);

        navs[0] = findViewById(R.id.navHome);
        navs[1] = findViewById(R.id.navBookings);
        navs[2] = findViewById(R.id.navPatients);
        navs[3] = findViewById(R.id.navReports);
        navs[4] = findViewById(R.id.navMore);
        icons[0] = findViewById(R.id.icNavHome);
        icons[1] = findViewById(R.id.icNavBookings);
        icons[2] = findViewById(R.id.icNavPatients);
        icons[3] = findViewById(R.id.icNavReports);
        icons[4] = findViewById(R.id.icNavMore);
        labels[0] = findViewById(R.id.txNavHome);
        labels[1] = findViewById(R.id.txNavBookings);
        labels[2] = findViewById(R.id.txNavPatients);
        labels[3] = findViewById(R.id.txNavReports);
        labels[4] = findViewById(R.id.txNavMore);

        for (int i = 0; i < NAV_COUNT; i++) {
            final int t = NAV_TARGETS[i];
            navs[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (t < 0) { openDrawer(); return; }
                    if (t == T_ACCOUNTS && !Store.can("accounts")) {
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
        findViewById(R.id.btnBell).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { select(T_NOTIF); }
        });
        findViewById(R.id.btnAvatar).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openDrawer(); }
        });
        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeDrawer(); }
        });
        findViewById(R.id.btnDrawerLogout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        });

        // البحث في التوب بار: بيودّي لتاب المرضى بالكلمة المكتوبة (زي بحث الصفحة)
        etSearch.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent ev) {
                String q = etSearch.getText().toString().trim();
                if (q.isEmpty()) return false;
                select(T_PATIENTS);
                if (patientsTab.search != null) patientsTab.search.setText(q);
                etSearch.clearFocus();
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (imm != null) imm.hideSoftInputFromWindow(etSearch.getWindowToken(), 0);
                return true;
            }
        });

        dashboardTab = new DashboardTab(this);
        bookingsTab = new BookingsTab(this);
        patientsTab = new PatientsTab(this);
        moneyTab = new MoneyTab(this);
        expensesTab = new ExpensesTab(this);
        suppliesTab = new SuppliesTab(this);
        rxTab = new RxTab(this);
        settingsTab = new SettingsTab(this);
        notifTab = new NotificationsTab(this);
        followupsTab = new FollowupsTab(this);

        buildDrawer();

        // لو أندرويد قتل العملية ورجع فتح الشل من غير جلسة في الذاكرة: نرجّع الجلسة من المحفوظ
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
        select(T_HOME);
        Store.refresh(null);
    }

    // ------------------------------------------------------------ الدروج

    void buildDrawer() {
        drawerNav.removeAllViews();
        addDrawerItem("الرئيسية", T_HOME, R.drawable.ic_home, true);
        addDrawerItem("الحجوزات", T_BOOKINGS, R.drawable.ic_bookings, true);
        addDrawerItem("المرضى", T_PATIENTS, R.drawable.ic_patients, true);
        addDrawerItem("الحسابات", T_ACCOUNTS, R.drawable.ic_wallet, Store.can("accounts"));
        addDrawerItem("المصروفات", T_EXPENSES, R.drawable.ic_receipt, Store.can("expenses"));
        addDrawerItem("مستلزمات العيادة", T_SUPPLIES, R.drawable.ic_box, Store.can("expenses"));
        addDrawerItem("الروشتات", T_RX, R.drawable.ic_pill, Store.can("prescribe"));
        addDrawerItem("التقارير", T_REPORTS, R.drawable.ic_chart, Store.can("accounts"));
        addDrawerItem("الإعدادات", T_SETTINGS, R.drawable.ic_settings, true);
        addDrawerItem("الإشعارات", T_NOTIF, R.drawable.ic_bell, true);
    }

    void addDrawerItem(String label, final int target, int icon, boolean visible) {
        if (!visible) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(U.dp(this, 12), U.dp(this, 10), U.dp(this, 12), U.dp(this, 10));
        row.setBackground(Skin.box(0x00000000, 12, this, 0));
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(target == tab ? Skin.PRIMARY_DARK : Skin.TEXT);
        row.addView(ic, new LinearLayout.LayoutParams(U.dp(this, 19), U.dp(this, 19)));

        TextView tv = Skin.text(this, label, 14, target == tab ? Skin.PRIMARY_DARK : Skin.TEXT, target == tab);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(U.dp(this, 10));
        row.addView(tv, lp);

        if (target == tab) row.setBackground(Skin.box(Skin.PRIMARY_WEAK, 12, this, 0));

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                closeDrawer();
                select(target);
            }
        });
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = U.dp(this, 2);
        drawerNav.addView(row, rowLp);
    }

    void openDrawer() {
        buildDrawer();
        drawer.setVisibility(View.VISIBLE);
    }

    void closeDrawer() {
        drawer.setVisibility(View.GONE);
    }

    // ------------------------------------------------------------ الشاشات

    public void select(int t) {
        // التقارير شاشة كاملة (نفس شاشة الويب) — بتتفتح كشاشة لوحدها
        if (t == T_REPORTS) {
            if (!Store.can("accounts")) { U.toast(this, "التقارير دي صلاحية المدير"); return; }
            startActivity(new Intent(this, ReportActivity.class));
            return;
        }
        tab = t;
        content.removeAllViews();
        Tab view = tabAt(t);
        if (view == null) return;
        content.addView(view.build(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        paintNav();
        updateCurrent();
    }

    Tab tabAt(int t) {
        switch (t) {
            case T_HOME: return dashboardTab;
            case T_PATIENTS: return patientsTab;
            case T_ACCOUNTS: return moneyTab;
            case T_EXPENSES: return expensesTab;
            case T_SUPPLIES: return suppliesTab;
            case T_RX: return rxTab;
            case T_SETTINGS: return settingsTab;
            case T_NOTIF: return notifTab;
            default: return bookingsTab;
        }
    }

    void paintNav() {
        for (int i = 0; i < NAV_COUNT; i++) {
            boolean on = NAV_TARGETS[i] == tab;
            if (NAV_TARGETS[i] < 0) {
                // «المزيد» بينوّر لو الشاشة مش من الأربعة اللي تحت
                on = tab != T_HOME && tab != T_BOOKINGS && tab != T_PATIENTS && tab != T_REPORTS;
            }
            int color = on ? Skin.PRIMARY_DARK : Skin.MUTED;
            icons[i].setColorFilter(color);
            labels[i].setTextColor(color);
            labels[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    void paintBell() {
        if (tvBellBadge == null) return;
        int n = 0;
        if (Store.can("accounts")) {
            for (Map<String, Object> p : Store.get("patients")) {
                if (Store.balance(U.s(p, "id")) > 0.001) n++;
            }
        }
        if (n <= 0) { tvBellBadge.setVisibility(View.GONE); return; }
        tvBellBadge.setText(String.valueOf(n));
        tvBellBadge.setVisibility(View.VISIBLE);
    }

    void updateCurrent() {
        Tab t = tabAt(tab);
        if (t != null) t.update();
    }

    void goLogin() {
        startActivity(new Intent(MainActivity.this, LoginActivity.class));
        finish();
    }

    void logout() {
        Session.clear(this);
        Fb.signOut();
        goLogin();
    }

    @Override protected void onResume() {
        super.onResume();
        updateCurrent();
        // مفيش سحب دوري — عشان حدود فايربيز المجانية
        if (Store.lastSync == 0 || System.currentTimeMillis() - Store.lastSync > 10 * 60 * 1000L) {
            Store.refresh(null);
        }
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) { closeDrawer(); return; }
        if (tab != T_HOME) { select(T_HOME); return; }
        super.onBackPressed();
    }
}
