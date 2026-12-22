package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.MotionEvent;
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
public class MainActivity extends BaseActivity {

    public static final String VERSION = "1.2.3 · 2026-12-22";

    // مسارات الصفحة العشرة
    static final int T_HOME = 0, T_BOOKINGS = 1, T_PATIENTS = 2, T_ACCOUNTS = 3, T_EXPENSES = 4,
            T_SUPPLIES = 5, T_RX = 6, T_REPORTS = 7, T_SETTINGS = 8, T_NOTIF = 9;

    static final int NAV_COUNT = 5;
    static final int[] NAV_TARGETS = {T_HOME, T_BOOKINGS, T_PATIENTS, T_REPORTS, -1};

    int tab = T_HOME;

    FrameLayout content;
    TextView tvDrawerName;
    TopBar topBar;
    EditText etSearch;
    TextView tvPending;
    LinearLayout searchResults;
    final android.os.Handler searchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    Runnable searchPending;
    View drawer, scrim, drawerPanel;
    LinearLayout drawerNav;

    final LinearLayout[] navs = new LinearLayout[NAV_COUNT];
    final ImageView[] icons = new ImageView[NAV_COUNT];
    final TextView[] labels = new TextView[NAV_COUNT];

    DashboardTab dashboardTab;
    BookingsRoute bookingsTab;
    PatientsTab patientsTab;
    AccountsRoute moneyTab;
    Tab expensesTab;
    SuppliesTab suppliesTab;
    RxListTab rxTab;
    SettingsRoute settingsTab;
    FollowupsTab followupsTab;
    NotifRoute notifTab;

    final Runnable onData = new Runnable() {
        @Override public void run() {
            String nm = U.s(Store.clinic, "name");
            if (topBar != null) topBar.refresh();
            if (tvDrawerName != null) {
                String me = Store.myName();
                tvDrawerName.setText(me.isEmpty() ? nm : me + " · " + (Store.isAdmin() ? "مدير" : "مساعد"));
            }
            updatePending();
            updateCurrent();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        super.onCreate(b);
        ErrLog.init(getApplicationContext());
        TopBarStoreData.init(getApplicationContext());
        Skin.statusBar(this);
        if (Session.refresh(this) != null && !Session.refresh(this).isEmpty()) EventWatch.start(this);
        setContentView(R.layout.activity_main);
        content = findViewById(R.id.content);
        topBar = new TopBar(this);
        topBar.applyTypefaces(U.cairo(this, false), U.cairo(this, true));
        topBar.setListener(new TopBar.Listener() {
            @Override public void onMenuClick() { openDrawer(); }
            @Override public void onBellClick() { select(T_NOTIF); }
            @Override public void onRefreshClick() { Store.refresh(null); U.toast(MainActivity.this, "بيحدّث…"); }
            @Override public void onThemeClick() {
                // الوضع الليلي بقى في التطبيق كله: بنحفظ التفضيل ونعيد بناء الشاشة
                Skin.save(MainActivity.this, !Skin.dark);
                recreate();
            }
            @Override public void onAvatarClick() { accountSheet(); }
        });
        ((android.view.ViewGroup) findViewById(R.id.topBarHost)).addView(topBar,
                new android.widget.FrameLayout.LayoutParams(
                        android.view.ViewGroup.LayoutParams.MATCH_PARENT,
                        android.view.ViewGroup.LayoutParams.WRAP_CONTENT));
        topBar.setThemeVisible(true); // الوضع الليلي شغال
        topBar.bind(new TopBarStoreData());
        etSearch = topBar.getSearchField();
        tvPending = findViewById(R.id.tvPending);
        searchResults = findViewById(R.id.searchResults);
        // الشريطين فوق وتحت بيقروا البالِت وقت الفتح، فبيلبسوا الوضع الليلي زي باقي الشاشة
        findViewById(R.id.navBar).setBackground(Skin.bar(this, true));
        findViewById(android.R.id.content).getRootView().setBackgroundColor(Skin.BG);
        findViewById(R.id.topBarHost).setBackground(Skin.bar(this, false));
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

        scrim.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { closeDrawer(); }
        });
        findViewById(R.id.btnDrawerLogout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        });

        // البحث في التوب بار: بيودّي لتاب المرضى بالكلمة المكتوبة (زي بحث الصفحة)
        // بحث وانت بتكتب: النتايج تظهر تحت الشريط فوراً، والدوس على اسم بيفتح الملف
        etSearch.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                if (searchPending != null) searchHandler.removeCallbacks(searchPending);
                final String q = s == null ? "" : s.toString().trim();
                searchPending = new Runnable() {
                    @Override public void run() { fillSearchResults(q); }
                };
                searchHandler.postDelayed(searchPending, 220);
            }
        });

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

        Store.attach(this); // صندوق الصادر محتاج سياق التطبيق

        dashboardTab = new DashboardTab(this);
        bookingsTab = new BookingsRoute(this);
        patientsTab = new PatientsTab(this);
        moneyTab = new AccountsRoute(this);
        expensesTab = new ExpensesRoute(this);
        suppliesTab = new SuppliesTab(this);
        rxTab = new RxListTab(this);
        settingsTab = new SettingsRoute(this);
        notifTab = new NotifRoute(this);
        NotifRoute.install(this);
        int wanted = getIntent() != null ? getIntent().getIntExtra("tab", Integer.MIN_VALUE) : Integer.MIN_VALUE;
        if (wanted != Integer.MIN_VALUE) { getIntent().removeExtra("tab"); }
        followupsTab = new FollowupsTab(this);

        buildDrawer();

        // لو أندرويد قتل العملية ورجع فتح الشل من غير جلسة في الذاكرة: نرجّع الجلسة من المحفوظ.
        // ولو المستخدم فعّل البصمة، الرجوع ده بيعدّي على البصمة الأول.
        // البوّابة بتشتغل كمان لو الجلسة موجودة في الذاكرة بس البصمة لسه ما اتعدّتش
        // (الرجوع من الريكانتس أو من إشعار)، مش بس لما Fb.uid فاضي.
        if (Fb.uid() == null || BioGate.needed(this)) {
            if (Session.refresh(this).isEmpty() && !SecureStore.hasSession(this)) {
                goLogin();
                return;
            }
            BioGate.gate(this, new Runnable() {
                @Override public void run() { restoreSessionAndContinue(); }
            }, new Runnable() {
                @Override public void run() { goLogin(); }
            });
            Store.addListener(onData);
            return;
        }
        Store.addListener(onData);
        // ملاحظة: النسخة التلقائية بتتنادى بعد Store.refresh (تحت) عشان لقطة العيادة تكون مليانة
        // الترحيل بيتنادى جوه autoBackupOnce بعد ما البيانات تحمل (تحت)
        select(wanted != Integer.MIN_VALUE ? wanted : T_HOME);
        if (wanted == -1 && getIntent() != null && getIntent().getBooleanExtra("drawer", false)) {
            openDrawer();
        }
        Store.refresh(new Runnable() {
            @Override public void run() {
                applyStartRoute();
                autoBackupOnce();
            }
        });
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, android.content.Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        SettingsStoreData.handleImportResult(this, requestCode, resultCode, data);
    }

    /** نسخة احتياطية تلقائية أول ما يفتح التطبيق لو آخر نسخة عدّت 12 ساعة — المدير بس. */
    static volatile boolean autoBackupTried = false;

    void autoBackupOnce() {
        if (autoBackupTried || !Store.isAdmin()) return;
        autoBackupTried = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                try { CloudBackup.fixLegacyTimes(); } catch (Exception ignore) { }
                try { CloudBackup.maybeAuto(Fb.email() == null ? "" : Fb.email()); }
                catch (Exception ignore) { }
                // درايف من التطبيق: بعد ما البيانات تحمل (autoBackupOnce بتتنادى بعد التحميل)
                try { DriveNative.maybeAuto(MainActivity.this); } catch (Exception ignore) { }
                // ترحيل الربط: بيربط بس، ومحتاج البيانات محمّلة
                if (Store.isAdmin()) { try { BookingOps.linkFollowups(); } catch (Exception ignore) { } }
            }
        });
    }

    /**
     * الضغط على إشعار بيفتح التطبيق ومعاه «route» (وأحياناً «id»). بنمرّره على Routes،
     * فلو الصلاحية اتسحبت أو الحساب اتغير، المسار المقفول بيرجع للرئيسية بدل شاشة فاضية.
     * (الشاشات بتاعتنا بتحط route بأسماء Routes.Id.)
     */
    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        // إذن الإشعارات: لو وافق، بنفعّل التنبيهات على طول بدل ما يقف على «مش متسجل»
        if (requestCode == NotifRoute.REQ) {
            boolean granted = grantResults.length > 0
                    && grantResults[0] == android.content.pm.PackageManager.PERMISSION_GRANTED;
            if (granted && notifTab != null) notifTab.enable();
        }
    }

    @Override
    protected void onNewIntent(android.content.Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        applyStartRoute();
    }

    private void applyStartRoute() {
        android.content.Intent it = getIntent();
        if (it == null) return;
        String route = it.getStringExtra("route");
        if (route == null || route.isEmpty()) return;
        it.removeExtra("route");
        android.os.Bundle extras = new android.os.Bundle();
        String id = it.getStringExtra("id");
        if (id == null || id.isEmpty()) id = it.getStringExtra(Routes.EXTRA_PATIENT_ID);
        if (id != null && !id.isEmpty()) {
            if (Routes.Id.PATIENT.equals(route)) extras.putString(Routes.EXTRA_PATIENT_ID, id);
            else extras.putString("id", id);
        }
        goRoute(route, extras);
    }

    // ------------------------------------------------------------ الدروج

    /**
     * الدروج من Routes.drawerRoutes() — قائمة واحدة للترتيب والصلاحيات، مش تلات نسخ.
     */
    void buildDrawer() {
        drawerNav.removeAllViews();
        for (Routes.Route r : Routes.drawerRoutes()) {
            addDrawerItem(r.title, tabForRoute(r.id), iconForRoute(r.id), true);
        }
    }

    /** صف نتيجة بحث: اسم + سطر صغير تحته. */
    LinearLayout searchRow(String title, String sub, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(U.dp(this, 14), U.dp(this, 9), U.dp(this, 14), U.dp(this, 9));
        row.setBackgroundColor(Skin.SURFACE);
        row.addView(Skin.text(this, title, 14.5f, Skin.TEXT, true));
        TextView t = Skin.text(this, sub, 12f, Skin.MUTED, false);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        row.addView(t);
        row.setOnClickListener(click);
        return row;
    }

    void closeSearch() {
        if (searchResults != null) searchResults.setVisibility(View.GONE);
        etSearch.setText("");
        etSearch.clearFocus();
    }

    /** نتايج البحث اللي بتظهر تحت الشريط وانت بتكتب. */
    void fillSearchResults(String q) {
        if (searchResults == null) return;
        searchResults.removeAllViews();
        if (q == null || q.trim().isEmpty()) {
            searchResults.setVisibility(View.GONE);
            return;
        }
        // المرضى صلاحية: من غيرها البحث ما بيعرضش أسماء وأرقام المرضى
        if (!Store.can("patients")) { searchResults.setVisibility(View.GONE); return; }
        int shown = 0;
        for (final Map<String, Object> p : Store.patientsSorted()) {
            if (shown >= 8) break;
            if (!Search.matches(q, U.s(p, "name"), U.s(p, "phone"))) continue;
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setPadding(U.dp(this, 14), U.dp(this, 9), U.dp(this, 14), U.dp(this, 9));
            row.setBackgroundColor(Skin.SURFACE);
            TextView nm = Skin.text(this, U.s(p, "name"), 14.5f, Skin.TEXT, true);
            row.addView(nm);
            String ph = U.s(p, "phone");
            if (!ph.isEmpty()) {
                TextView t = Skin.text(this, ph, 12f, Skin.MUTED, false);
                t.setTextDirection(View.TEXT_DIRECTION_LTR);
                t.setGravity(Gravity.RIGHT); // في صف RTL: الرقم يلزق في ناحية الاسم
                row.addView(t);
            }
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    searchResults.setVisibility(View.GONE);
                    etSearch.setText("");
                    etSearch.clearFocus();
                    PatientActivity.open(MainActivity.this, U.s(p, "id"));
                }
            });
            searchResults.addView(row, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            shown++;
        }
        // البحث في الشريط بيدور على المرضى بس. الأدوية ليها بحثها جوه شاشة الروشتة،
        // والحجز/الدين مكانهم شاشاتهم — قاعدة إسلام من ١٦/١٢.

        if (shown == 0) {
            TextView none = Skin.text(this, "مفيش حاجة بالاسم أو الرقم ده", 13f, Skin.MUTED, false);
            none.setPadding(U.dp(this, 14), U.dp(this, 10), U.dp(this, 14), U.dp(this, 10));
            searchResults.addView(none);
        }
        searchResults.setVisibility(View.VISIBLE);
    }

    /** «N تعديل مستني النت» — بيبان في الشل طول ما في صندوق صادر مش فاضي */
    void updatePending() {
        if (tvPending == null) return;
        int n = Store.outboxCount();
        if (n <= 0) {
            tvPending.setVisibility(View.GONE);
        } else {
            tvPending.setText(n == 1 ? "تعديل واحد مستني النت — هيتنط لوحده"
                    : n + " تعديلات مستنية النت — هتتنط لوحدها");
            tvPending.setVisibility(View.VISIBLE);
        }
    }

    /** route id → التاب اللي بيعرضه في الشل */
    int tabForRoute(String id) {
        if (Routes.Id.DASHBOARD.equals(id)) return T_HOME;
        if (Routes.Id.BOOKINGS.equals(id)) return T_BOOKINGS;
        if (Routes.Id.PATIENTS.equals(id)) return T_PATIENTS;
        if (Routes.Id.ACCOUNTS.equals(id)) return T_ACCOUNTS;
        if (Routes.Id.EXPENSES.equals(id)) return T_EXPENSES;
        if (Routes.Id.SUPPLIES.equals(id)) return T_SUPPLIES;
        if (Routes.Id.PRESCRIPTIONS.equals(id)) return T_RX;
        if (Routes.Id.REPORTS.equals(id)) return T_REPORTS;
        if (Routes.Id.SETTINGS.equals(id)) return T_SETTINGS;
        if (Routes.Id.NOTIFICATIONS.equals(id)) return T_NOTIF;
        return T_HOME;
    }

    int iconForRoute(String id) {
        if (Routes.Id.DASHBOARD.equals(id)) return R.drawable.ic_home;
        if (Routes.Id.BOOKINGS.equals(id)) return R.drawable.ic_bookings;
        if (Routes.Id.PATIENTS.equals(id)) return R.drawable.ic_patients;
        if (Routes.Id.ACCOUNTS.equals(id)) return R.drawable.ic_wallet;
        if (Routes.Id.EXPENSES.equals(id)) return R.drawable.ic_receipt;
        if (Routes.Id.SUPPLIES.equals(id)) return R.drawable.ic_box;
        if (Routes.Id.PRESCRIPTIONS.equals(id)) return R.drawable.ic_pill;
        if (Routes.Id.REPORTS.equals(id)) return R.drawable.ic_chart;
        if (Routes.Id.SETTINGS.equals(id)) return R.drawable.ic_settings;
        if (Routes.Id.NOTIFICATIONS.equals(id)) return R.drawable.ic_bell;
        return R.drawable.ic_home;
    }

    /**
     * كل فتحة في التطبيق تمر من هنا: الصلاحية من Routes.resolve، والتاب أو الـ Activity حسب نوع المسار.
     * مسار مقفول أو مش معروف (زي إشعار قديم بعد تغيير حساب) بيرجع للرئيسية بدل شاشة فاضية.
     */
    void goRoute(String id, android.os.Bundle extras) {
        Routes.RouteResolution res = Routes.resolve(this, id, extras);
        if (res == null) {
            select(T_HOME);
            return;
        }
        if (res.needsActivity()) {
            startActivity(res.intent);
            return;
        }
        select(tabForRoute(id));
    }

    void addDrawerItem(String label, final int target, int icon, boolean visible) {
        if (!visible) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(U.dp(this, 14), U.dp(this, 13), U.dp(this, 14), U.dp(this, 13));
        row.setBackground(Skin.box(0x00000000, 12, this, 0));
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        ImageView ic = new ImageView(this);
        ic.setImageResource(icon);
        ic.setColorFilter(target == tab ? Skin.PRIMARY_DARK : Skin.TEXT);
        row.addView(ic, new LinearLayout.LayoutParams(U.dp(this, 23), U.dp(this, 23)));

        TextView tv = Skin.text(this, label, 16.5f, target == tab ? Skin.PRIMARY_DARK : Skin.TEXT, target == tab);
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
        rowLp.bottomMargin = U.dp(this, 4);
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

    /* ---------------------------------------------------------------- الإيماءات */

    /** التابات اللي السحب بينها شغال — التقارير شاشة لوحدها زي الصفحة، مش تاب. */
    private static final int[] SWIPE_TABS = {T_HOME, T_BOOKINGS, T_PATIENTS};

    private float downX, downY;
    private boolean swiping;
    private int swipeTarget = -1;

    /**
     * سحب بالإصبع بين التابات. المحتوى بيمشي مع الصباع، وأيقونة التاب الجاي بتتوضّح
     * كل ما السحب يقرّب. مفيش أي إعادة بناء أثناء السحب — التبديل بيحصل عند الرفع بس،
     * والتاب الجديد بيدخل بحركة 150ms. عشان كده مش بيبطّأ حاجة.
     */
    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) {
            return super.dispatchTouchEvent(ev);
        }
        switch (ev.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = ev.getX();
                downY = ev.getY();
                swiping = false;
                swipeTarget = -1;
                break;
            case MotionEvent.ACTION_MOVE: {
                if (!swiping) {
                    float dx = ev.getX() - downX;
                    float dy = ev.getY() - downY;
                    if (Math.abs(dx) > U.dp(this, 14) && Math.abs(dx) > Math.abs(dy) * 1.6f
                            && swipeIndex() >= 0) {
                        swiping = true;
                        MotionEvent cancel = MotionEvent.obtain(ev);
                        cancel.setAction(MotionEvent.ACTION_CANCEL);
                        super.dispatchTouchEvent(cancel);
                        cancel.recycle();
                    }
                }
                if (swiping) {
                    float dx = ev.getX() - downX;
                    content.setTranslationX(dx * 0.85f);
                    float p = Math.min(1f, Math.abs(dx) / Math.max(1f, content.getWidth() * 0.35f));
                    swipeTarget = dx < 0 ? swipeIndex() + 1 : swipeIndex() - 1;
                    tintNav(swipeTarget, p);
                    return true;
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                if (swiping) {
                    float dx = ev.getX() - downX;
                    swiping = false;
                    tintNav(-1, 0f);
                    settleSwipe(dx);
                    return true;
                }
                break;
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private int navIndexOf(int t) {
        for (int i = 0; i < NAV_TARGETS.length; i++) if (NAV_TARGETS[i] == t) return i;
        return -1;
    }

    private int swipeIndex() {
        for (int i = 0; i < SWIPE_TABS.length; i++) {
            if (SWIPE_TABS[i] == tab) return i;
        }
        return -1;
    }

    private void settleSwipe(float dx) {
        int idx = swipeIndex();
        int w = Math.max(1, content.getWidth());
        boolean far = Math.abs(dx) > w * 0.22f;
        int next = idx < 0 ? -1 : (dx < 0 ? idx + 1 : idx - 1);
        if (far && next >= 0 && next < SWIPE_TABS.length) {
            int target = SWIPE_TABS[next];
            content.animate().translationX(0f).setDuration(120).start();
            select(target);
            return;
        }
        content.animate().translationX(0f).setDuration(150).start();
    }

    /**
     * حركة دخول الشاشة زي الصفحة بالحرف: .view-enter
     * 340ms · cubic-bezier(.22,1,.36,1) · translateY(24px) + scale(.985)
     */
    private void enter(View v, int dirX) {
        v.setAlpha(0f);
        v.setTranslationY(U.dp(this, 24));
        v.setScaleX(0.985f);
        v.setScaleY(0.985f);
        v.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(340)
                .setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start();
    }

    /** iconPop على أيقونة التاب النشِطة: .34s · .82 → 1.14 → 1 */
    private void iconPop(final View icon) {
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(0.82f, 1.14f, 1f);
        a.setDuration(340);
        a.addUpdateListener(new android.animation.ValueAnimator.AnimatorUpdateListener() {
            @Override public void onAnimationUpdate(android.animation.ValueAnimator an) {
                float f = (Float) an.getAnimatedValue();
                icon.setScaleX(f);
                icon.setScaleY(f);
            }
        });
        a.start();
    }

    /** أيقونات التاب: التاب الجاي بيتلوّن تدريجيًا مع السحب. */
    private void tintNav(int target, float p) {
        for (int i = 0; i < NAV_COUNT; i++) {
            int t = NAV_TARGETS[i];
            boolean on = t == tab;
            if (t == target && p > 0f) {
                int c = blend(Skin.MUTED, Skin.PRIMARY_DARK, p);
                icons[i].setColorFilter(c);
                labels[i].setTextColor(c);
            } else if (on) {
                icons[i].setColorFilter(Skin.PRIMARY_DARK);
                labels[i].setTextColor(Skin.PRIMARY_DARK);
            } else {
                icons[i].setColorFilter(Skin.MUTED);
                labels[i].setTextColor(Skin.MUTED);
            }
        }
    }

    private static int blend(int from, int to, float p) {
        float q = Math.max(0f, Math.min(1f, p));
        int a = (int) (android.graphics.Color.alpha(from) + (android.graphics.Color.alpha(to) - android.graphics.Color.alpha(from)) * q);
        int r = (int) (android.graphics.Color.red(from) + (android.graphics.Color.red(to) - android.graphics.Color.red(from)) * q);
        int g = (int) (android.graphics.Color.green(from) + (android.graphics.Color.green(to) - android.graphics.Color.green(from)) * q);
        int b = (int) (android.graphics.Color.blue(from) + (android.graphics.Color.blue(to) - android.graphics.Color.blue(from)) * q);
        return android.graphics.Color.argb(a, r, g, b);
    }

    /** تاب → معرّف المسار، عشان بوّابة الصلاحيات تبقى واحدة للكل. */
    static String routeIdOf(int t) {
        switch (t) {
            case T_HOME: return Routes.Id.DASHBOARD;
            case T_BOOKINGS: return Routes.Id.BOOKINGS;
            case T_PATIENTS: return Routes.Id.PATIENTS;
            case T_ACCOUNTS: return Routes.Id.ACCOUNTS;
            case T_EXPENSES: return Routes.Id.EXPENSES;
            case T_SUPPLIES: return Routes.Id.SUPPLIES;
            case T_RX: return Routes.Id.PRESCRIPTIONS;
            case T_REPORTS: return Routes.Id.REPORTS;
            case T_SETTINGS: return Routes.Id.SETTINGS;
            case T_NOTIF: return Routes.Id.NOTIFICATIONS;
            default: return null;
        }
    }

    public void select(int t) {
        // كل تاب بيمر على نفس بوّابة الصلاحيات اللي في Routes (كانت في القوايم بس)
        Routes.Route route = Routes.get(routeIdOf(t));
        if (route != null && !Routes.canOpen(route)) {
            U.toast(this, "الصفحة دي مش ضمن صلاحياتك");
            return;
        }
        // التقارير شاشة كاملة (نفس شاشة الويب) — بتتفتح كشاشة لوحدها
        if (t == T_REPORTS) {
            if (!Store.can("accounts") && !Store.can("reports")) { U.toast(this, "التقارير دي صلاحية المدير"); return; }
            startActivity(new Intent(this, ReportActivity.class));
            return;
        }
        tab = t;
        content.removeAllViews();
        Tab view = tabAt(t);
        if (view == null) return;
        View built = view.build();
        content.addView(built, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        enter(built, 0);
        paintNav();
        int idx = navIndexOf(t);
        if (idx >= 0 && icons != null && icons.length > idx) iconPop(icons[idx]);
        updateCurrent();
    }

    /** تبديل محتوى التاب من غير ما نعيد بناء الشل */
    void showTabContent(View v) {
        content.removeAllViews();
        content.addView(v, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        // كروس فيد قصير تحت حركة أيقونة التاب، عشان الاتنين يبانوا حركة واحدة
        if (Motion.enabled(this)) {
            v.setAlpha(0f);
            v.setTranslationY(U.dp(this, 6));
            v.animate().alpha(1f).translationY(0f)
                    .setDuration(220)
                    .setInterpolator(Motion.easeOut())
                    .start();
        }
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


    void updateCurrent() {
        Tab t = tabAt(tab);
        if (t != null) t.update();
    }

    /** استرجاع الجلسة من المحفوظ بعد ما البوّابة تعدّي، وبعدها الشاشة تكمل عادي. */
    void restoreSessionAndContinue() {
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
                        // الجلسة رجعت — نعيد بناء الشاشة، وهتفتح من غير ما تسأل تاني
                        recreate();
                    }
                });
            }
        });
    }

    void goLogin() {
        LoginActivity.DATA = new LoginStoreData();
        LoginActivity.ACTIONS = (LoginStoreData) LoginActivity.DATA;
        startActivity(new Intent(MainActivity.this, LoginActivity.class));
        finish();
    }

    /** «حسابي»: الاسم والدور والحساب، ومنه خروج — هو المكان اللي بيقول إنه المدير. */
    void accountSheet() {
        String name = U.s(Store.me, "name");
        if (name.isEmpty()) name = "حسابي";
        String role = "admin".equals(U.s(Store.me, "role")) ? "مدير" : "مساعد";
        String email = U.s(Store.me, "email");
        String line = name + "\n" + role + (email.isEmpty() ? "" : " · " + email);
        new android.app.AlertDialog.Builder(this)
                .setTitle("حسابي")
                .setMessage(line)
                .setPositiveButton("خروج", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) { logout(); }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    void logout() {
        Session.clear(this);
        Fb.signOut();
        goLogin();
    }

    @Override protected void onResume() {
        super.onResume();
        Presence.start();          // نقطة الحضور: نبضة كل دقيقة والتطبيق في المقدمة
        // الإذن اتسمح؟ يتسجل مرة واحدة للأبد، فكارت «فعّل الإشعارات» مايرجعش تاني
        if (NotificationsTab.Alerts.granted(this)) NotificationsTab.Alerts.markEverGranted(this);
        updateCurrent();
        // مفيش سحب دوري — عشان حدود فايربيز المجانية
        if (Store.lastSync == 0 || System.currentTimeMillis() - Store.lastSync > 10 * 60 * 1000L) {
            Store.refresh(null);
        }
    }

    @Override protected void onPause() {
        Presence.stop();           // آخر ظهور: نبضة online:false وبنوقف العدّاد
        super.onPause();
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        // قفل الشاشة لما التطبيق يتقفل فعلاً — الرجوع من الريكانتس بيسأل البصمة تاني
        if (isFinishing()) BioGate.lock();
        super.onDestroy();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) BioGate.lock();
    }

    @Override public void onBackPressed() {
        if (topBar != null && topBar.closeSearch()) { return; }
        if (drawer != null && drawer.getVisibility() == View.VISIBLE) { closeDrawer(); return; }
        if (tab != T_HOME) { select(T_HOME); return; }
        super.onBackPressed();
    }
}
