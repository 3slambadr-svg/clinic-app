package com.drbadr.clinic;

/* =====================================================================
 * SettingsPage.java — شاشة «الإعدادات» (#/settings) — نسخة مطابقة للصفحة
 * ---------------------------------------------------------------------
 * المصدر الوحيد للحقيقة: https://3slambadr-svg.github.io/clinic-app/app.js
 *   viewSettings()                  app.js:3010-3239
 *   أزرار المستخدمين والموافقة       app.js:4621-4660  (approveUser / delUser / rejectUser)
 *   إضافة مساعد                      app.js:5108-5121
 *   تعديل الصلاحيات (المودال)        app.js:3944-3953
 *   حفظ بيانات العيادة/كلمة السر      app.js:5810-5830
 *   حفظ درايف / السكربت              app.js:5832-5845
 *   الإعدادات الافتراضية              app.js:259
 *   PERMS / ASSISTANT_PERMS          app.js:232-245
 *   الإشعارات (كارت الصفحة)           app.js:4012-4032
 * و styles.css لنفس الملف (الألوان والمقاسات).
 *
 * مكان الإعدادات في السحابة: clinics/main2 → 'settings'
 *   { theme, driveClientId, driveSync, lastBackupAt, lastSyncAt, overdueDays, supplyTemplate }
 * الافتراضات (app.js:259): theme='light', driveClientId='', driveSync=false,
 *   lastBackupAt=null, lastSyncAt=null, overdueDays=7, supplyTemplate=''
 *
 * ملاحظة مهمة: الصفحة بتخزّن db.settings على الجهاز (localStorage)؛ التطبيق النيتف
 * بيخزّنها في مستند العيادة عشان تبقى معروفة لكل الأجهزة. القيم والافتراضات هي هي.
 *
 * كل النصوص هنا منقولة حرفيًا من app.js. أي نص مش موجود في الصفحة متعلّم
 * بتعليق «إضافة» عشان اللي بيدمج يعرف الفرق.
 *
 * الاستخدام:
 *   View v = SettingsPage.build(ctx, data, actions);          // الصفحة بتحطّ padding بنفسها
 *   View v = SettingsPage.build(ctx, data, actions, false);   // الـ shell بيحطّ padding
 *
 * الشاشة بتتبني من data.settings().theme، فلو المستخدم غيّر المظهر (أو أي إعداد)،
 * الـ shell لازم يعيد بناء الـ view — نفس اللي بيحصل في الصفحة (render() بعد الحفظ).
 * ===================================================================== */

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SettingsPage {

    public static final String TITLE = "الإعدادات";   // app.js:3016
    public static final String ROUTE = "#/settings";

    /* =================================================================
     * 1) الصلاحيات — ALL_PERMS / ASSISTANT_PERMS (app.js:232-245)
     * ================================================================= */

    /** ALL_PERMS: نفس الترتيب ونفس النصوص */
    public static final String[][] PERMS = {
            {"book", "الحجز وتعديل المواعيد"},
            {"checkin", "تسجيل الحضور والانتظار"},
            {"patients", "عرض المرضى وملفاتهم"},
            {"accounts", "الحسابات والمدفوعات والمديونيات"},
            {"reports", "التقارير والأرباح"},
            {"prices", "تعديل الخدمات والأسعار"},
            {"expenses", "المصروفات"},
            {"prescribe", "كتابة الروشتات"},
            {"delete", "حذف البيانات"},
            {"settings", "الإعدادات والمستخدمين"}
    };

    /** ASSISTANT_PERMS: المفاتيح اللي بتتحط true لما المدير يوافق على طلب انضمام */
    static final String[] ASSISTANT_TRUE = {"book", "checkin", "patients", "prescribe"};

    /**
     * حمولة الموافقة بالحرف زي approveUser في الصفحة (app.js:4621-4628):
     *   const perms = {}; ALL_PERMS.forEach(p => perms[p.key] = ASSISTANT_PERMS[p.key] || false);
     *   patchRec('users', u.id, { active: true, perms });
     * يعني active:true + العشرة مفاتيح كلهم، والستة دول false:
     *   accounts, reports, prices, expenses, delete, settings
     * واللي بيفضل true: book, checkin, patients, prescribe.
     * اكتب الحمولة دي زي ما هي على users/{id} (merge).
     */
    public static Map<String, Object> approvalPayload() {
        Map<String, Object> perms = new LinkedHashMap<String, Object>();
        for (int i = 0; i < PERMS.length; i++) perms.put(PERMS[i][0], Boolean.valueOf(inArray(ASSISTANT_TRUE, PERMS[i][0])));
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("active", Boolean.TRUE);
        body.put("perms", perms);
        return body;
    }

    /** صلاحيات المساعد الافتراضية لوحدها (لو محتاجها من غير حمولة) */
    public static Map<String, Boolean> assistantPerms() {
        Map<String, Boolean> m = new LinkedHashMap<String, Boolean>();
        for (int i = 0; i < PERMS.length; i++) m.put(PERMS[i][0], Boolean.valueOf(inArray(ASSISTANT_TRUE, PERMS[i][0])));
        return m;
    }

    static boolean inArray(String[] a, String v) {
        for (int i = 0; i < a.length; i++) if (a[i].equals(v)) return true;
        return false;
    }

    /* =================================================================
     * 2) الإعدادات — نفس المفاتيح ونفس الافتراضات (app.js:259)
     * ================================================================= */

    public static final class Settings {
        public final String theme;          // 'light' | 'dark' — افتراضي 'light'
        public final String driveClientId;  // افتراضي ''
        public final boolean driveSync;     // افتراضي false
        public final long lastBackupAt;     // millis، 0 = null
        public final long lastSyncAt;       // millis، 0 = null
        public final int overdueDays;       // افتراضي 7
        public final String supplyTemplate; // افتراضي ''

        public Settings(String theme, String driveClientId, boolean driveSync,
                        long lastBackupAt, long lastSyncAt, int overdueDays, String supplyTemplate) {
            this.theme = theme == null || theme.length() == 0 ? "light" : theme;
            this.driveClientId = driveClientId == null ? "" : driveClientId;
            this.driveSync = driveSync;
            this.lastBackupAt = lastBackupAt;
            this.lastSyncAt = lastSyncAt;
            this.overdueDays = overdueDays > 0 ? overdueDays : 7;
            this.supplyTemplate = supplyTemplate == null ? "" : supplyTemplate;
        }

        public boolean dark() { return "dark".equals(theme); }

        /** القيم الافتراضية بالحرف زي defaultDB().settings */
        public static Settings defaults() {
            return new Settings("light", "", false, 0L, 0L, 7, "");
        }
    }

    /* =================================================================
     * 3) الموديلات
     * ================================================================= */

    /** مستخدم في users/{id}: { name, email, role, perms, active, createdAt } */
    public static final class User {
        public final String id;
        public final String name;    // زي ما هو، ممكن يكون فاضي
        public final String email;   // lowercase في الصفحة
        public final String role;    // 'admin' | 'assistant'
        public final boolean active; // active === false = طلب انضمام (app.js:3015)
        public final Map<String, Boolean> perms;

        /** صفّي أنا؟ (بنقارن بـStore.me) */
        public boolean isMe() {
            Object mid = Store.me == null ? null : Store.me.get("id");
            return mid != null && String.valueOf(mid).equals(id);
        }

        public User(String id, String name, String email, String role, boolean active, Map<String, Boolean> perms) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.email = email == null ? "" : email;
            this.role = role == null ? "assistant" : role;
            this.active = active;
            this.perms = perms == null ? new LinkedHashMap<String, Boolean>() : perms;
        }

        public boolean admin() { return "admin".equals(role); }

        /** الصفحة: db.users.filter(x => x.active === false) — أي حساب مش مفعّل، حتى لو كان موقوف بعد ما كان شغال */
        public boolean pending() { return !active; }

        /** userLabel (app.js:174): الاسم، ولو فاضي أول جزء من الإيميل */
        public String label() {
            String n = name.trim();
            if (n.length() > 0) return n;
            String e = email.trim();
            if (e.length() == 0) return "بدون اسم";
            int at = e.indexOf('@');
            return at > 0 ? e.substring(0, at) : e;
        }

        public boolean perm(String key) { return Boolean.TRUE.equals(perms.get(key)); }
    }

    /** services/{id}: { name, price, active, order } */
    public static final class Service {
        public final String id;
        public final String name;
        public final double price;
        public final boolean active;
        public Service(String id, String name, double price, boolean active) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.price = price;
            this.active = active;
        }
    }

    /** drugs/{id}: { name, dose } */
    public static final class Medicine {
        public final String id;
        public final String name;
        public final String dose;
        public Medicine(String id, String name, String dose) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.dose = dose == null ? "" : dose;
        }
    }

    /** سطر في سجل الأخطاء (app.js: readErrLog) */
    public static final class AppError {
        public final long at;
        public final String kind;   // ERR kind
        public final String text;   // ar || msg
        public AppError(long at, String kind, String text) {
            this.at = at;
            this.kind = kind == null ? "" : kind;
            this.text = text == null ? "" : text;
        }
    }

    /** window.DriveSync.status() — كارت «Google Drive — نسخ احتياطية» (app.js:3013) */
    public static final class Drive {
        public final boolean configured;    // فيه driveClientId
        public final boolean connected;
        public final boolean needsReconnect;
        public final String label;          // 'متصل' / 'مش متظبط' / ...
        public final String message;
        public final long lastOkAt;         // آخر نسخة من التطبيق
        public final String lastOkName;
        public final long lastErrAt;
        public final String lastErrMsg;
        public final long restoredAt;       // PRE_RESTORE_KEY.at — بانر «رجوع للوضع قبل الاستعادة»

        public Drive(boolean configured, boolean connected, boolean needsReconnect, String label,
                     String message, long lastOkAt, String lastOkName, long lastErrAt, String lastErrMsg,
                     long restoredAt) {
            this.configured = configured;
            this.connected = connected;
            this.needsReconnect = needsReconnect;
            this.label = label == null ? "مش متظبط" : label;
            this.message = message == null ? "" : message;
            this.lastOkAt = lastOkAt;
            this.lastOkName = lastOkName == null ? "" : lastOkName;
            this.lastErrAt = lastErrAt;
            this.lastErrMsg = lastErrMsg == null ? "" : lastErrMsg;
            this.restoredAt = restoredAt;
        }
    }

    /** نسخة احتياطية سحابية (Cloud.listBackups) */
    public static final class Backup {
        public final String id;
        public final long createdAt;
        public final int records;
        public final long bytes;
        public final int parts;
        public Backup(String id, long createdAt, int records, long bytes, int parts) {
            this.id = id == null ? "" : id;
            this.createdAt = createdAt;
            this.records = records;
            this.bytes = bytes;
            this.parts = parts;
        }
    }

    /** Cloud.status() + بيانات المشروع */
    public static final class Cloud {
        public final boolean enabled;
        public final String projectId;    // FIREBASE_CONFIG.projectId
        public final String accountEmail; // Cloud.user.email
        public final boolean syncOn;      // المزامنة شغالة
        public final String syncLabel;    // Cloud.status().label: 'متزامن' / 'محلي' / ...
        public final long lastSyncAt;     // settings.lastSyncAt
        public final String error;        // Cloud.error
        public final boolean localMode;   // cloudConfigured && localMode()
        public Cloud(boolean enabled, String projectId, String accountEmail, boolean syncOn, String syncLabel,
                     long lastSyncAt, String error, boolean localMode) {
            this.enabled = enabled;
            this.projectId = projectId == null ? "" : projectId;
            this.accountEmail = accountEmail == null ? "" : accountEmail;
            this.syncOn = syncOn;
            this.syncLabel = syncLabel == null ? (syncOn ? "متزامن" : "محلي") : syncLabel;
            this.lastSyncAt = lastSyncAt;
            this.error = error == null ? "" : error;
            this.localMode = localMode;
        }
    }


    /* =================================================================
     * 4) الواجهات — البيانات والأفعال
     * ================================================================= */

    public interface Data {
        /** currentUser().role === 'admin' */
        boolean admin();
        /** can(perm) زي الصفحة: المدير كل حاجة، والمساعد من perms */
        boolean can(String perm);

        /** clinics/main2 → settings */
        Settings settings();

        String clinicName();
        String clinicPhone();
        String clinicAddress();
        String clinicHours();

        /** users — كل الحسابات، بنفس ترتيب الصفحة (مفيش فرز) */
        List<User> users();
        List<Service> services();
        List<Medicine> medicines();

        /** سجل الأخطاء (آخر 20 على الجهاز) */
        int errorCount();
        List<AppError> errors();
        int prunedErrors();

        Cloud cloud();
        int outboxCount();

        /** Cloud.listBackups() — آخر 15 نسخة */
        List<Backup> backups();
        Drive drive();

        String backupScriptUrl();
        String backupScriptSecret();
        long lastScriptBackupAt();
        String lastScriptBackupName();
        boolean lastScriptBackupUnconfirmed();

        boolean notifOn();
        long notifDigestAt();

        String motion();   // 'a' | 'b' | 'c' — data-motion (افتراضي 'c')
        String version();  // APP_VERSION
        /** presenceText لو موجودة، وإلا "" (نقطة الحضور في الصفحة) */
        String presence(String userId);

        /** نقطة الحضور خضرا ولا لأ — online و لسه بايت من أقل من دقيقتين ونص */
        boolean presenceLive(String userId);
    }

    public interface Actions {
        void saveClinic(String name, String phone, String address, String hours);
        void setTheme(boolean dark);
        /** لازم تتأكد الأول: كلمة السر الحالية غلط / الجديدة مش زي التأكيد / كلمة السر قصيرة */
        void changePassword(String current, String next);

        /** في الوضع السحابي الصفحة بتقول للمدير إن المساعد بيعمل حسابه بنفسه (app.js:5109-5119) */
        void addAssistant();
        /** اكتب approvalPayload() على users/{id} — active:true + العشرة مفاتيح.
         *  توست الصفحة: «اتوافق على » + name (app.js:4627)، وبعدها ترتيب المستخدمين بيتحدث. */
        void approveUser(User user);
        /** توست الصفحة: «الطلب اترفض» (app.js:4650) */
        void rejectUser(User user);
        /** توست الصفحة: «اتمسح — لو دخل تاني هيظهر في طلبات الانضمام» (app.js:4640) */
        void removeUser(User user);
        /** توست الصفحة: «الحساب اتفعّل» / «الحساب اتوقف» (app.js:5123) */
        void setUserActive(User user, boolean active);
        void savePermissions(User user, Map<String, Boolean> perms);

        void flushOutbox();
        void clearErrLog();

        void addService();
        void editService(Service service);
        void addMedicine();
        void editMedicine(Medicine medicine);
        void removeMedicine(Medicine medicine);

        void backupNow();
        void restoreBackup(Backup backup);
        void exportJson();
        void importJson();

        void saveDriveClientId(String clientId);
        void driveConnect();
        void driveBackupNow();
        void driveRestore();
        void driveUndoRestore();
        void saveBackupScript(String url, String secret);
        void scriptBackupNow();

        void resetAll();
        void setMotion(String motion);
        void notifyEnable();
        void notifyTest();
        void notifySync();
        void forceUpdate();
    }

    /** كل الدوال بقيم افتراضية — عشان الدمج يقدر يمشي حاجة حاجة */
    public static abstract class BaseData implements Data {
        public boolean admin() { return false; }
        public boolean can(String perm) { return admin(); }
        public Settings settings() { return Settings.defaults(); }
        public String clinicName() { return ""; }
        public String clinicPhone() { return ""; }
        public String clinicAddress() { return ""; }
        public String clinicHours() { return ""; }
        public List<User> users() { return new ArrayList<User>(); }
        public List<Service> services() { return new ArrayList<Service>(); }
        public List<Medicine> medicines() { return new ArrayList<Medicine>(); }
        public int errorCount() { return 0; }
        public List<AppError> errors() { return new ArrayList<AppError>(); }
        public int prunedErrors() { return 0; }
        public Cloud cloud() { return new Cloud(false, "", "", false, "محلي", 0L, "", false); }
        public int outboxCount() { return 0; }
        public List<Backup> backups() { return new ArrayList<Backup>(); }
        public Drive drive() { return new Drive(false, false, false, "مش متظبط", "", 0L, "", 0L, "", 0L); }
        public String backupScriptUrl() { return ""; }
        public String backupScriptSecret() { return ""; }
        public long lastScriptBackupAt() { return 0L; }
        public String lastScriptBackupName() { return ""; }
        public boolean lastScriptBackupUnconfirmed() { return false; }
        public boolean notifOn() { return false; }
        public long notifDigestAt() { return 0L; }
        public String motion() { return "c"; }
        public String version() { return ""; }
        public String presence(String userId) { return ""; }

        public boolean presenceLive(String userId) { return false; }
    }

    /** كل الأفعال فاضية — اللي بيدمج بيعمل override للي هو شايله */
    public static abstract class SimpleActions implements Actions {
        public void saveClinic(String name, String phone, String address, String hours) {}
        public void setTheme(boolean dark) {}
        public void changePassword(String current, String next) {}
        public void addAssistant() {}
        public void approveUser(User user) {}
        public void rejectUser(User user) {}
        public void removeUser(User user) {}
        public void setUserActive(User user, boolean active) {}
        public void savePermissions(User user, Map<String, Boolean> perms) {}
        public void flushOutbox() {}
        public void clearErrLog() {}
        public void addService() {}
        public void editService(Service service) {}
        public void addMedicine() {}
        public void editMedicine(Medicine medicine) {}
        public void removeMedicine(Medicine medicine) {}
        public void backupNow() {}
        public void restoreBackup(Backup backup) {}
        public void exportJson() {}
        public void importJson() {}
        public void saveDriveClientId(String clientId) {}
        public void driveConnect() {}
        public void driveBackupNow() {}
        public void driveRestore() {}
        public void driveUndoRestore() {}
        public void saveBackupScript(String url, String secret) {}
        public void scriptBackupNow() {}
        public void resetAll() {}
        public void setMotion(String motion) {}
        public void notifyEnable() {}
        public void notifyTest() {}
        public void notifySync() {}
        public void forceUpdate() {}
    }

    /* =================================================================
     * 5) الألوان والمقاسات — من styles.css بتاع الصفحة (فاتح وليلي)
     * ================================================================= */

    public static final class Pal {
        public int bg, surface, surface2, text, muted, line;
        public int primary, primary2, primaryWeak, onPrimary;
        public int accent, accentWeak, accentLine;
        public int danger, dangerWeak, warn, warnWeak, ok, okWeak;
        public int shadowColor;

        public static Pal light() {
            Pal p = new Pal();
            p.bg = Skin.BG; p.surface = Skin.SURFACE; p.surface2 = Skin.SURFACE2;
            p.text = Skin.TEXT; p.muted = Skin.MUTED; p.line = Skin.LINE;
            p.primary = Skin.PRIMARY; p.primary2 = Skin.PRIMARY_DARK; p.primaryWeak = Skin.PRIMARY_WEAK;
            p.onPrimary = Skin.SURFACE;
            p.accent = Skin.ACCENT; p.accentWeak = Skin.ACCENT_WEAK; p.accentLine = Skin.ACCENT_LINE;
            p.danger = Skin.DANGER; p.dangerWeak = Skin.DANGER_WEAK;
            p.warn = Skin.WARN; p.warnWeak = Skin.WARN_WEAK;
            p.ok = Skin.OK; p.okWeak = Skin.OK_WEAK;
            p.shadowColor = 0x0F0F1B24;
            return p;
        }

        public static Pal dark() {
            Pal p = new Pal();
            p.bg = 0xFF0B1117; p.surface = 0xFF131C24; p.surface2 = 0xFF1A2530;
            p.text = 0xFFE9EFF3; p.muted = 0xFF9AABB8; p.line = 0xFF25333F;
            p.primary = 0xFF2DD4BF; p.primary2 = 0xFF14B8A6; p.primaryWeak = 0xFF10312E;
            p.onPrimary = Skin.SURFACE;
            p.accent = 0xFFD9B25C; p.accentWeak = 0xFF2A2413; p.accentLine = 0xFF4D3F1D;
            p.danger = 0xFFF97066; p.dangerWeak = 0xFF331A18;
            p.warn = 0xFFF5B54A; p.warnWeak = 0xFF2F2513;
            p.ok = 0xFF4ADE80; p.okWeak = 0xFF12281A;
            p.shadowColor = 0x66000000;
            return p;
        }
    }

    static final float R_CARD = 16f, R_SM = 10f, R_BTN = 12f, R_INPUT = 11f, R_SEG = 9f, R_PILL = 999f;
    static final float FS_H1 = 20f, FS_H3 = 16.32f, FS_BODY = 15f, FS_BTN = 14.72f,
            FS_BTN_SM = 13.12f, FS_SEG = 13.6f, FS_TH = 12.48f, FS_CHIP = 11.52f, FS_HINT = 12f;
    static final float VIEW_PAD_H = 12f, VIEW_PAD_TOP = 14f, VIEW_PAD_BOTTOM = 104f;

    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    /* =================================================================
     * 6) الدخول
     * ================================================================= */

    public static View build(Context ctx, Data data, Actions actions) {
        return build(ctx, data, actions, true);
    }

    public static View build(Context ctx, Data data, Actions actions, boolean withPagePadding) {
        return new SettingsPage(ctx, data, actions, withPagePadding).root();
    }

    private final Context ctx;
    private final Data data;
    private final Actions actions;
    private final boolean withPagePadding;
    private final Pal p;
    private final Settings st;

    private SettingsPage(Context ctx, Data data, Actions actions, boolean withPagePadding) {
        this.ctx = ctx;
        this.data = data;
        this.actions = actions;
        this.withPagePadding = withPagePadding;
        this.st = data.settings() == null ? Settings.defaults() : data.settings();
        this.p = st.dark() ? Pal.dark() : Pal.light();
    }

    private View root() {
        ScrollView sv = new ScrollView(ctx);
        sv.setFillViewport(true);
        sv.setBackgroundColor(p.bg);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout content = new LinearLayout(ctx);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (withPagePadding) {
            content.setPadding(dp(VIEW_PAD_H), dp(VIEW_PAD_TOP), dp(VIEW_PAD_H), dp(VIEW_PAD_BOTTOM));
        }
        sv.addView(content, new ScrollView.LayoutParams(MATCH, WRAP));

        /* بوابة الصلاحية — نفس routeBlockedHTML (app.js:1450) */
        if (!data.can("settings")) {
            add(content, cardBlocked(), 0f);
            return sv;
        }

        /* ترتيب كروت الصفحة زي viewSettings() بالحرف */
        add(content, pageHead(), 0f);                                                      // 3016-3019
        if (data.admin()) add(content, cardClinic(), 12f);                                 // 3027-3040
        add(content, cardTheme(), 12f);                                                    // 3042-3049
        add(content, cardPassword(), 12f);                                                 // 3051-3062
        List<User> pending = pendingUsers();
        if (data.admin() && pending.size() > 0) add(content, cardJoinRequests(pending), 12f); // 3064-3075
        if (data.admin()) add(content, cardUsers(), 12f);                                  // 3077-3090
        if (data.admin() && data.outboxCount() > 0) add(content, cardOutbox(), 12f);       // 3092-3097
        if (data.admin() && Store.failedCount() > 0) add(content, cardFailed(), 12f);      // رفض دائم: ظاهر ومش بيترمي
        if (data.admin()) add(content, cardErrors(), 12f);                                 // 3099-3124
        if (data.admin() || data.can("prices")) add(content, cardServices(), 12f);          // 3126-3140
        add(content, cardMedicines(), 12f);                                                // 3142-3151
        if (data.admin()) add(content, cardBackup(), 12f);                                 // 3153-3164
        if (cloudOn() && data.admin()) add(content, cardAutoBackup(), 12f);                // 3166-3173
        if (cloudOn() && data.admin()) add(content, cardCloudSync(), 12f);                 // 3175-3185
        if (data.admin()) add(content, cardDrive(), 12f);                                  // 3187-3210
        if (data.admin()) add(content, cardDangerZone(), 12f);                             // 3212-3216
        add(content, cardBiometric(), 12f);
        add(content, cardMotion(), 12f);                                                   // 3218-3225
        add(content, cardNotifications(), 12f);                                            // 3227
        // «تحديث التطبيق» اتشال: د اسلام مش بيحدّث التطبيق بنفسه، إحنا اللي بنبعتله النسخة.
        add(content, footer(), 18f);                                                       // 3235
        return sv;
    }

    private Activity act() { return ctx instanceof Activity ? (Activity) ctx : null; }

    /** إعادة بناء الصفحة بعد ما يتغير خيار الجهاز */
    private void rebuild() {
        Activity a = act();
        if (a instanceof MainActivity) ((MainActivity) a).recreate();
    }

    private boolean cloudOn() { return data.cloud() != null && data.cloud().enabled; }

    private List<User> pendingUsers() {
        List<User> all = data.users();
        List<User> out = new ArrayList<User>();
        if (all == null) return out;
        for (int i = 0; i < all.size(); i++) if (all.get(i) != null && all.get(i).pending()) out.add(all.get(i));
        return out;
    }

    private View cardBlocked() {
        return card(vstack(6f,
                h2("الإعدادات مش متاحة لحسابك"),
                hint("الصفحة دي محتاجة صلاحية من المدير. لو شغلك محتاجها، قوله يفعّلها لك من «الإعدادات ← المستخدمين».")));
    }

    /* =================================================================
     * 7) الكروت
     * ================================================================= */

    /** رأس الصفحة: h1 «الإعدادات» + شيب السحابة (app.js:3016-3019) */
    private View pageHead() {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.addView(h1(TITLE), new LinearLayout.LayoutParams(0, WRAP, 1f));
        String label = cloudOn() ? "☁️ " + data.cloud().syncLabel : "📱 محلي";
        int bg = cloudOn() ? ("متزامن".equals(data.cloud().syncLabel) ? p.okWeak : p.warnWeak) : p.surface2;
        int fg = cloudOn() ? ("متزامن".equals(data.cloud().syncLabel) ? p.ok : p.warn) : p.muted;
        row.addView(pill(label, bg, fg), new LinearLayout.LayoutParams(WRAP, WRAP));
        return row;
    }

    /** «بيانات العيادة» — المدير بس (app.js:3027-3040). الصفحة مالهاش خانة لأيام التأخير. */
    private View cardClinic() {
        final EditText name = input(data.clinicName(), InputType.TYPE_CLASS_TEXT);
        final EditText phone = input(data.clinicPhone(), InputType.TYPE_CLASS_PHONE);
        final EditText addr = input(data.clinicAddress(), InputType.TYPE_CLASS_TEXT);
        final EditText hours = input(data.clinicHours(), InputType.TYPE_CLASS_TEXT);
        phone.setTextDirection(View.TEXT_DIRECTION_LTR);
        phone.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);

        View save = primary("حفظ بيانات العيادة");
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String n = str(name);
                if (n.length() == 0) { name.setError("اكتب اسم العيادة"); return; }
                actions.saveClinic(n, str(phone), str(addr), str(hours));
            }
        });

        return card(vstack(10f,
                h3("بيانات العيادة"),
                field("اسم العيادة", name),
                field("التليفون", phone),
                field("العنوان", addr),
                field("المواعيد", hours),
                hrow(8f, save)));
    }

    /** «المظهر» (app.js:3042-3049) */
    private View cardTheme() {
        final boolean dark = st.dark();
        View light = seg("☀️ فاتح", !dark);
        View night = seg("🌙 ليلي", dark);
        light.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (st.dark()) actions.setTheme(false); }
        });
        night.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { if (!st.dark()) actions.setTheme(true); }
        });
        return card(vstack(12f, h3("المظهر"), hrow(8f, light, night)));
    }

    /** «كلمة السر» (app.js:3051-3062 + الفاليديشن في 5817-5825) */
    private View cardPassword() {
        final EditText cur = input("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText next = input("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        final EditText confirm = input("", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);

        View go = primary("تغيير كلمة السر");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                String c = str(cur), n = str(next), k = str(confirm);
                if (n.length() < 4) { next.setError("كلمة السر قصيرة"); return; }
                if (!n.equals(k)) { confirm.setError("الجديدة مش زي التأكيد"); return; }
                actions.changePassword(c, n);
            }
        });

        return card(vstack(10f,
                h3("كلمة السر"),
                field("كلمة السر الحالية", cur),
                field("الجديدة", next),
                field("تأكيد الجديدة", confirm),
                hrow(8f, go)));
    }

    /** «طلبات انضمام (n)» — كل حساب active === false (app.js:3064-3075) */
    private View cardJoinRequests(List<User> pending) {
        List<View> kids = new ArrayList<View>();
        kids.add(h3("طلبات انضمام (" + pending.size() + ")"));
        for (int i = 0; i < pending.size(); i++) {
            kids.add(divider());
            kids.add(joinRow(pending.get(i)));
        }
        return card(vstack(10f, kids.toArray(new View[0])), p.warn);
    }

    private View joinRow(final User u) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.addView(avatar(u), avatarLp());
        row.addView(who(u), new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(pill("طلب انضمام", p.warnWeak, p.warn), new LinearLayout.LayoutParams(WRAP, WRAP));
        col.addView(row);

        View ok = soft("موافقة");
        ok.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.approveUser(u); }
        });
        View no = iconBtn("🗑", "رفض الطلب");
        no.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmReject(u); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(WRAP, WRAP);
        alp.topMargin = dp(6);
        alp.setMarginStart(dp(44));
        col.addView(hrow(6f, ok, no), alp);
        return col;
    }

    /** الاسم والإيميل تحت الأفاتار — بيتشارك بين صف الطلب وصف المستخدم */
    private LinearLayout who(User u) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView nm = body(u.label());
        nm.setTypeface(tf(700));
        nm.setMaxLines(1);
        nm.setEllipsize(TextUtils.TruncateAt.END);
        if (u.admin()) {
            box.addView(nm);
        } else {
            // نقطة الحضور جنب الاسم: خضرا لو فاتح دلوقتي، حمرا لو مش فاتح (.pres-dot في الصفحة)
            LinearLayout nameRow = new LinearLayout(ctx);
            nameRow.setOrientation(LinearLayout.HORIZONTAL);
            nameRow.setGravity(Gravity.CENTER_VERTICAL);
            nameRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            // الاسم بحجمه الطبيعي والنقطة جنبه على طول (زي .pres-dot في الصفحة)، والباقي فراغ
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(WRAP, WRAP);
            nameRow.addView(nm, nlp);
            boolean live = data.presenceLive(u.id);
            TextView dot = new TextView(ctx);
            dot.setBackground(dotBg(live));
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(9), dp(9));
            dlp.setMarginStart(dp(7));
            nameRow.addView(dot, dlp);
            nameRow.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            box.addView(nameRow);
        }
        TextView em = hint(u.email);
        em.setTextDirection(View.TEXT_DIRECTION_LTR);
        em.setMaxLines(1);
        em.setEllipsize(TextUtils.TruncateAt.END);
        box.addView(em);
        String pres = data.presence(u.id);
        if (pres != null && pres.length() > 0) {
            TextView pl = hint(pres);
            pl.setTextColor(data.presenceLive(u.id) ? p.ok : p.muted);
            pl.setTypeface(tf(700));
            box.addView(pl);
        }
        return box;
    }

    private void confirmReject(final User u) {
        new Sheet.Builder(ctx)
                .setMessage("ترفض طلب " + u.label() + "؟ مش هيشوف بيانات العيادة.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("رفض", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { actions.rejectUser(u); }
                })
                .show();
    }

    /** «المستخدمين والصلاحيات» (app.js:3077-3090) */
    private View cardUsers() {
        View add = soft("+ مساعد");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { addAssistant(); }
        });

        List<View> kids = new ArrayList<View>();
        kids.add(headerRow("المستخدمين والصلاحيات", add));

        List<User> users = data.users();
        if (users == null || users.isEmpty()) {
            kids.add(hint("مفيش مستخدمين لسه."));
        } else {
            for (int i = 0; i < users.size(); i++) {
                kids.add(divider());
                kids.add(userRow(users.get(i)));
            }
        }
        kids.add(hint("المساعد بيدخل بإيميله وكلمة السر اللي هتحددها. الصلاحيات بتتحكم في اللي بيشوفه ويعمله."));
        return card(vstack(10f, kids.toArray(new View[0])));
    }

    /** صف المستخدم زي الصفحة: أفاتار + اسم/إيميل + شيب الدور + شيب «موقوف» + الصلاحيات/تفعيل/مسح */
    private View userRow(final User u) {
        LinearLayout col = new LinearLayout(ctx);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.addView(avatar(u), avatarLp());
        row.addView(who(u), new LinearLayout.LayoutParams(0, WRAP, 1f));
        row.addView(pill(u.admin() ? "مدير" : "مساعد",
                u.admin() ? p.primaryWeak : p.surface2,
                u.admin() ? p.primary2 : p.text), new LinearLayout.LayoutParams(WRAP, WRAP));
        if (!u.admin() && !u.active) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.setMarginStart(dp(6));
            row.addView(pill("موقوف", p.dangerWeak, p.danger), lp);
        }
        col.addView(row);

        if (u.admin()) return col;

        View perms = ghost("الصلاحيات");
        perms.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { permsDialog(u); }
        });
        // مفيش «إيقاف» على حسابك أنت — كان ممكن يقفل عيادته بدوسة
        View tog = null;
        if (!u.isMe()) {
            tog = ghost(u.active ? "إيقاف" : "تفعيل");
            tog.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { actions.setUserActive(u, !u.active); }
            });
        }
        View del = iconBtn("🗑", "مسح المستخدم");
        del.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmRemoveUser(u); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(WRAP, WRAP);
        alp.topMargin = dp(6);
        alp.setMarginStart(dp(44));
        col.addView(hrow(6f, perms, tog, del), alp);
        return col;
    }

    private void confirmRemoveUser(final User u) {
        if (u.admin()) return;
        new Sheet.Builder(ctx)
                .setMessage("تمسح " + u.label() + " من العيادة؟ مش هيشوف بياناتها، ولو دخل تاني هيطلب انضمام من جديد.")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) { actions.removeUser(u); }
                })
                .show();
    }

    /** مودال الصلاحيات — نفس permsModal (app.js:3944-3953): عشرة تشيك بوكس + «حفظ الصلاحيات» */
    private void permsDialog(final User u) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(18), dp(4), dp(18), dp(8));

        final android.widget.CheckBox[] boxes = new android.widget.CheckBox[PERMS.length];
        for (int i = 0; i < PERMS.length; i++) {
            android.widget.CheckBox cb = new android.widget.CheckBox(ctx);
            cb.setText(PERMS[i][1]);
            cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f);
            cb.setTextColor(p.text);
            cb.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            cb.setChecked(u.perm(PERMS[i][0]));
            boxes[i] = cb;
            box.addView(cb);
        }
        ScrollView sc = new ScrollView(ctx);
        sc.addView(box);

        final Sheet d = new Sheet.Builder(ctx)
                .setTitle("صلاحيات " + u.label())
                .setView(sc)
                .setPositiveButton("حفظ الصلاحيات", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            public void onShow(DialogInterface dlg) {
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        Map<String, Boolean> perms = new LinkedHashMap<String, Boolean>();
                        for (int i = 0; i < PERMS.length; i++) perms.put(PERMS[i][0], Boolean.valueOf(boxes[i].isChecked()));
                        d.dismiss();
                        actions.savePermissions(u, perms);
                    }
                });
            }
        });
        d.show();
    }

    /** «+ مساعد» — في السحابة الصفحة بتشرح إن المساعد بيعمل حسابه بنفسه (app.js:5109-5119) */
    private void addAssistant() {
        if (!cloudOn()) { actions.addAssistant(); return; }
        new Sheet.Builder(ctx)
                .setTitle("إضافة مساعد")
                .setMessage("في الوضع السحابي، المساعد بيعمل حسابه بنفسه:\n\n"
                        + "1. ابعتهوله لينك التطبيق.\n"
                        + "2. يفتحه ويختار «مساعد جديد؟ اعمل حساب» ويكتب اسمه وإيميله وكلمة سر.\n"
                        + "3. هتلاقيه هنا تحت «طلبات انضمام» وتوافق عليه وتحدد صلاحياته.")
                .setPositiveButton("تمام", null)
                .show();
    }

    /** «تعديلات لسه ما وصلتش للسحابة» (app.js:3092-3097) */
    private View cardOutbox() {
        View flush = soft("جرّب الإرسال دلوقتي");
        flush.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.flushOutbox(); }
        });
        return card(vstack(6f,
                headerRow("تعديلات لسه ما وصلتش للسحابة (" + data.outboxCount() + ")", flush),
                hint("محفوظة على الجهاز ده ومش ضايعة. بتتبعت لوحدها أول ما النت يرجع — الزرار ده لو عايز تجرّب على طول.")));
    }

    /** اللي السحابة رفضته نهائيًا — ظاهر بالسبب، ويتعاد إرساله بزرار. */
    private View cardFailed() {
        List<View> kids = new ArrayList<View>();
        View retry = soft("جرّب تاني");
        retry.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                int n = Store.retryFailed();
                U.toast(ctx, n > 0 ? "رجّعت " + n + " للطابور" : "مفيش حاجة تتعاد");
                rebuild();
            }
        });
        kids.add(headerRow("مرفوضة من السحابة (" + Store.failedCount() + ")", retry));
        kids.add(hint("دي تعديلات السحابة رفضتها نهائيًا — محفوظة هنا ببياناتها وسبب الرفض، ومش هتتبعت لوحدها. راجعها وجرّب تاني."));
        org.json.JSONArray fails = Store.failed();
        int shown = Math.min(5, fails.length());
        for (int i = 0; i < shown; i++) {
            org.json.JSONObject o = fails.optJSONObject(i);
            if (o == null) continue;
            String coll = o.optString("coll");
            String id = o.optString("id");
            String reason = o.optString("reason");
            kids.add(hint(coll + " · " + id + "\n" + reason));
        }
        return card(vstack(6f, kids.toArray(new View[0])), p.warnWeak);
    }

    /** «سجل الأخطاء» (app.js:3099-3124) */
    private View cardErrors() {
        int total = data.errorCount();
        List<AppError> errs = data.errors();
        List<View> kids = new ArrayList<View>();

        if (total > 0) {
            View clear = ghost("مسح السجل");
            clear.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { actions.clearErrLog(); }
            });
            kids.add(headerRow("سجل الأخطاء (" + total + ")", clear));
        } else {
            kids.add(h3("سجل الأخطاء (0)"));
        }
        kids.add(hint("آخر ٢٠ حاجة فشلت أو اتقفلت على الجهاز ده — لو حصلت مشكلة، صوّر الشاشة دي."));

        if (errs != null && errs.size() > 0) {
            int shown = 0;
            for (int i = 0; i < errs.size() && shown < 20; i++) {
                kids.add(divider());
                kids.add(errorRow(errs.get(i)));
                shown++;
            }
        } else {
            kids.add(hint("مفيش أخطاء مسجلة — تمام."));
        }
        int pruned = data.prunedErrors();
        if (pruned > 0) {
            kids.add(hint(pruned + " أخطاء قديمة من نسخ قبل كده اتشالت — مش ليها لازمة دلوقتي."));
        }
        return card(vstack(10f, kids.toArray(new View[0])));
    }

    private View errorRow(AppError e) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (e.kind.length() > 0) {
            String kindAr = "cloud".equals(e.kind) ? "سحابة" : ("app".equals(e.kind) ? "تطبيق" : e.kind);
            row.addView(chip(kindAr), new LinearLayout.LayoutParams(WRAP, WRAP));
        }
        TextView what = body(e.text);
        what.setMaxLines(3);
        what.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0, WRAP, 1f);
        wlp.setMarginStart(dp(8));
        row.addView(what, wlp);
        TextView when = hint(dmy(e.at) + " " + hm(e.at));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(WRAP, WRAP);
        tlp.setMarginStart(dp(8));
        row.addView(when, tlp);
        return row;
    }

    /** «الخدمات والأسعار» (app.js:3126-3140) — بوابة isAdmin || can('prices') */
    private View cardServices() {
        View add = soft("+ خدمة");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.addService(); }
        });

        List<View> kids = new ArrayList<View>();
        kids.add(headerRow("الخدمات والأسعار", add));
        kids.add(tableHead("الخدمة", "السعر"));

        List<Service> list = data.services();
        if (list == null || list.isEmpty()) {
            kids.add(hint("مفيش خدمات لسه — دوس «+ خدمة»."));
        } else {
            for (int i = 0; i < list.size(); i++) {
                final Service s = list.get(i);
                View row = serviceRow(s);
                row.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { actions.editService(s); }
                });
                kids.add(row);
            }
        }
        kids.add(hint("تقدر تضيف خدمة بسعر مخصص وقت الحجز أو الزيارة من غير ما تحفظها هنا."));
        return card(vstack(10f, kids.toArray(new View[0])));
    }

    private View serviceRow(Service s) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setPadding(dp(8), dp(10), dp(8), dp(10));

        LinearLayout nameBox = new LinearLayout(ctx);
        nameBox.setOrientation(LinearLayout.HORIZONTAL);
        nameBox.setGravity(Gravity.CENTER_VERTICAL);
        nameBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView nm = body(s.name);
        nameBox.addView(nm, new LinearLayout.LayoutParams(WRAP, WRAP));
        if (!s.active) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.setMarginStart(dp(6));
            nameBox.addView(pill("متوقف", p.surface2, p.muted), lp);
        }
        row.addView(nameBox, new LinearLayout.LayoutParams(0, WRAP, 1f));

        TextView price = tv(moneyTxt(s.price), FS_BODY, 600, p.text);
        price.setGravity(Gravity.CENTER);
        row.addView(price, new LinearLayout.LayoutParams(dp(88), WRAP));
        return row;
    }

    /** «قائمة الأدوية» (app.js:3142-3151) */
    private View cardMedicines() {
        View add = soft("+ دواء");
        add.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.addMedicine(); }
        });

        List<View> kids = new ArrayList<View>();
        kids.add(headerRow("قائمة الأدوية", add));

        List<Medicine> meds = data.medicines();
        if (meds == null || meds.isEmpty()) {
            // قايمة فاضية مش معناها إن مفيش أدوية: لازم نقول بنحمّل، أو إن التحميل فشل
            if (!RxRepo.loaded()) {
                if (RxRepo.err != null && !RxRepo.err.isEmpty() && !RxRepo.loading) {
                    kids.add(hint("الأدوية ما اتحمّلتش من السحابة: " + RxRepo.err));
                } else {
                    kids.add(hint("بيتم تحميل الأدوية من السحابة…"));
                }
                View again = soft("جرّب تاني");
                again.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) {
                        RxRepo.load(true, new Runnable() {
                            @Override public void run() { Store.fire(); }
                        });
                    }
                });
                kids.add(again);
            } else {
                kids.add(hint("ضيف الأدوية والجرعات اللي بتستخدمها كتير عشان تختارها بسرعة في الروشتة."));
            }
        } else {
            Flow flow = new Flow(ctx, dp(6));
            for (int i = 0; i < meds.size(); i++) {
                final Medicine m = meds.get(i);
                View chip = pill(m.dose.length() > 0 ? m.name + " · " + m.dose : m.name, p.primaryWeak, p.primary2);
                chip.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { actions.editMedicine(m); }
                });
                flow.addView(chip, new ViewGroup.LayoutParams(WRAP, WRAP));
            }
            kids.add(flow);
            kids.add(hint("دوس على أي دوا تعدّل اسمه أو جرعته، ومن هناك تقدر تمسحه كمان."));
        }
        return card(vstack(10f, kids.toArray(new View[0])));
    }

    /** «النسخ الاحتياطي» — تنزيل/استيراد + lastBackupAt (app.js:3153-3164) */
    private View cardBackup() {
        View down = primary("تنزيل نسخة (JSON)");
        down.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.exportJson(); }
        });
        View imp = ghost("استيراد نسخة");
        imp.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.importJson(); }
        });
        return card(vstack(8f,
                h3("نسخة على الجهاز"),
                body("ملف JSON فيه كل بيانات العيادة، بينزل في مجلد التنزيلات على الموبايل. تقدر تحتفظ بيه بره التطبيق أو ترجّعه على أي جهاز تاني بالاستيراد."),
                wrow(8f, down, imp),
                hint("الاستيراد بيستبدل البيانات الحالية، وبيتأكد منك مرتين قبل ما يكتب.")));
    }

    /** «النسخ الاحتياطي التلقائي» (app.js:3166-3173) */
    private View cardAutoBackup() {
        View now = soft("نسخة دلوقتي");
        now.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.backupNow(); }
        });

        List<View> kids = new ArrayList<View>();
        kids.add(headerRow("النسخ الاحتياطي التلقائي", now));
        kids.add(body("نسخة كاملة لكل بيانات العيادة بتتعمل لوحدها أول ما تفتح التطبيق، ولو آخر نسخة عدّت 12 ساعة. آخر 15 نسخة بس بتتحفظ، والأقدم بيتشال لوحده. النسخ محفوظة في نفس قاعدة البيانات السحابية."));

        List<Backup> list = data.backups();
        if (list == null || list.isEmpty()) {
            kids.add(hint("مفيش نسخ لسه — دوس «نسخة دلوقتي» فوق، وهتلاقي نتيجتها على طول."));
        } else {
            for (int i = 0; i < list.size(); i++) {
                final Backup b = list.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

                LinearLayout who = new LinearLayout(ctx);
                who.setOrientation(LinearLayout.VERTICAL);
                who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                TextView when = body(stamp(b.createdAt));
                when.setTypeface(tf(700));
                who.addView(when);
                String sub = b.records + " سجل · " + Math.max(1, Math.round(b.bytes / 1024d)) + " كيلوبايت";
                if (b.parts > 1) sub = sub + " · " + b.parts + " أجزاء";
                who.addView(hint(sub));
                row.addView(who, new LinearLayout.LayoutParams(0, WRAP, 1f));

                // زرّ «استعادة» مش هينزل قبل ما الاسترجاع نفسه يشتغل فعلاً — زر ميت أسوأ من مفيش زر.
                row.addView(pill(b.records > 0 ? "جاهزة" : "فاضية",
                                b.records > 0 ? p.okWeak : p.dangerWeak,
                                b.records > 0 ? p.ok : p.danger),
                        new LinearLayout.LayoutParams(WRAP, WRAP));
                View restore = soft("استعادة");
                restore.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View v) { actions.restoreBackup(b); }
                });
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(WRAP, WRAP);
                rlp.setMarginStart(dp(8));
                row.addView(restore, rlp);
                kids.add(row);
                kids.add(divider());
            }
        }
        return card(vstack(10f, kids.toArray(new View[0])));
    }

    /** «المزامنة السحابية» (app.js:3175-3185) */
    private View cardCloudSync() {
        Cloud c = data.cloud();
        List<View> kids = new ArrayList<View>();
        kids.add(h3("المزامنة السحابية"));
        kids.add(body(c.syncOn
                ? "البيانات بتتحفظ في Firebase وبتظهر على كل الأجهزة لحظيًا."
                : "بيتم الاتصال بالسحابة…"));
        kids.add(hint("الحساب: " + c.accountEmail + " · المشروع: " + c.projectId));
        if (c.error.length() > 0) kids.add(danger("آخر خطأ: " + c.error));
        return card(vstack(8f, kids.toArray(new View[0])));
    }

    /* ------------------------------------------------------------------
     * درايف: حالة واحدة بس في الشاشة
     * إضافة: الأربع حالات دي مش في الصفحة — الشارة كانت بتوصف نسخ السكربت
     * والزراير كانت بتوصف الربط، فكان ممكن تشوف «مش متوصل» و«استرجع من درايف»
     * في نفس الشاشة. دلوقتي الشارة والزراير من نفس الحالة.
     * ------------------------------------------------------------------ */
    private static final int DRIVE_OFF = 0;       // مفيش OAuth Client ID
    private static final int DRIVE_IDLE = 1;      // متظبط ومش متوصل
    private static final int DRIVE_PENDING = 2;   // الربط مفتوح في المتصفح
    private static final int DRIVE_ON = 3;        // متوصل
    /** إضافة: الربط اللي قعد في المتصفح أكتر من كده بيتلغي لوحده */
    private static final long DRIVE_PENDING_MS = 5L * 60L * 1000L;

    /** وقت بداية الربط لو لسه جوه النافذة، وإلا 0 */
    private long drivePendingAt() {
        Activity a = act();
        if (a == null) return 0L;
        long at = DriveAuth.prefs(a).getLong("pendingAt", 0L);
        if (at <= 0L) return 0L;
        return System.currentTimeMillis() - at <= DRIVE_PENDING_MS ? at : 0L;
    }

    /** إضافة: علامة «الربط شغال في المتصفح» — بتتمسح أول ما يوصل أو يتلغى */
    private void setDrivePending(boolean on) {
        Activity a = act();
        if (a == null) return;
        android.content.SharedPreferences.Editor e = DriveAuth.prefs(a).edit();
        if (on) {
            e.putLong("pendingAt", System.currentTimeMillis());
        } else {
            if (DriveAuth.prefs(a).getLong("pendingAt", 0L) == 0L) return;
            e.remove("pendingAt");
        }
        e.apply();
    }

    /** الحالة الحقيقية الواحدة دلوقتي */
    private int driveState() {
        Activity a = act();
        if (!DriveAuth.configured()) return DRIVE_OFF;
        if (a != null && DriveAuth.connected(a)) return DRIVE_ON;
        return drivePendingAt() > 0L ? DRIVE_PENDING : DRIVE_IDLE;
    }

    /**
     * «Google Drive — نسخ احتياطية». الكارت بيوصف حالة واحدة بس: مش متظبط /
     * مش متوصل / بيتربط / متوصل، وكل حالة ليها زرايرها. زر الاسترجاع مش بيظهر
     * غير لما يكون فيه ربط فعلاً.
     */
    private View cardDrive() {
        List<View> kids = new ArrayList<View>();
        kids.add(h3("Google Drive — نسخ احتياطية"));

        int state = driveState();
        // إضافة: شارة الحالة (بدل شارة نسخ السكربت اللي كانت بتتناقض مع الزراير)
        String label;
        if (state == DRIVE_ON) label = "متوصل";
        else if (state == DRIVE_PENDING) label = "بيتربط…";
        else if (state == DRIVE_OFF) label = "مش متظبط";
        else label = "مش متوصل";
        kids.add(pill(label, state == DRIVE_ON ? p.okWeak : p.warnWeak,
                state == DRIVE_ON ? p.ok : p.warn));

        if (state == DRIVE_OFF) {
            kids.add(hint("النسخ على درايف من التطبيق لسه محتاج إعداد OAuth من المطوّر — لحد ما يتظبط، النسخ شغال في السحابة."));
        } else if (state == DRIVE_PENDING) {
            kids.add(hint("الربط مفتوح في المتصفح — كمّل الموافقة على حساب جوجل وهترجع هنا لوحدها."));
            View again = primary("افتح جوجل تاني");
            again.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Activity a = act();
                    if (a == null) return;
                    setDrivePending(true);
                    DriveAuth.start(a);
                }
            });
            View cancel = ghost("إلغاء الربط");
            cancel.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    setDrivePending(false);
                    U.toast(ctx, "الربط اتلغى");
                    rebuild();
                }
            });
            kids.add(wrow(8f, again, cancel));
        } else if (state == DRIVE_IDLE) {
            kids.add(hint("الربط مش شغال، فمفيش نسخ ولا استرجاع من درايف. اضغط «اربط درايف» ووافق على حساب جوجل مرة واحدة."));
            View link = primary("اربط درايف");
            link.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Activity a = act();
                    if (a == null) return;
                    setDrivePending(true);
                    DriveAuth.start(a);
                }
            });
            kids.add(hrow(8f, link));
            String lastErr = DriveNative.lastError(ctx);
            if (lastErr != null && !lastErr.isEmpty()) kids.add(danger("آخر محاولة: " + lastErr));
        } else {
            setDrivePending(false);   // متوصل فعلاً: مفيش ربط معلّق
            View now = primary("نسخة دلوقتي على درايف");
            now.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { backupNow(); }
            });
            View restore = ghost("استرجع من درايف");
            restore.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { pickDriveBackup(); }
            });
            long lastAt = DriveNative.lastAt(ctx);
            String lastErr = DriveNative.lastError(ctx);
            if (lastAt > 0) kids.add(hint("آخر نسخة من التطبيق: " + stamp(lastAt)));
            if (lastErr != null && !lastErr.isEmpty()) kids.add(hint("آخر محاولة فشلت: " + lastErr));
            View off = ghost("افصل درايف");
            off.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    DriveAuth.disconnect(ctx);
                    U.toast(ctx, "درايف اتفصل");
                    rebuild();
                }
            });
            kids.add(wrow(8f, now, restore, off));   // بيلف على سطرين لو الشاشة ضيقة
        }

        // نسخ السكربت (Apps Script) معلومة تانية خالص — سطر لوحده، مش شارة حالة ربط
        long scriptAt = data.lastScriptBackupAt();
        if (scriptAt > 0) {
            kids.add(hint("آخر نسخة وصلت من سكربت الصفحة: " + stamp(scriptAt)
                    + (data.lastScriptBackupUnconfirmed() ? " (مش مؤكدة)" : "")));
        }
        String scriptName = data.lastScriptBackupName();
        if (scriptName.length() > 0) {
            TextView n = hint(scriptName);
            n.setTextDirection(View.TEXT_DIRECTION_LTR);
            kids.add(n);
        }
        return card(vstack(8f, kids.toArray(new View[0])));
    }

    /** استرجاع من درايف: بنجيب القايمة، يختار نسخة، تأكيدين، وبعدها بنكتب فوق البيانات. */
    private void pickDriveBackup() {
        final Activity a = act();
        if (a == null) return;
        U.toast(a, "بيجيب نسخ درايف…");
        Fb.run(new Runnable() {
            @Override public void run() {
                List<DriveNative.Item> items = null;
                String error = null;
                try { items = DriveNative.list(a); } catch (Exception e) { error = Fb.errMsg(e); }
                final List<DriveNative.Item> fitems = items;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(a, "مش قادر أجيب النسخ: " + fe); return; }
                        if (fitems == null || fitems.isEmpty()) { U.toast(a, "مفيش نسخ على درايف"); return; }
                        String[] labels = new String[fitems.size()];
                        for (int i = 0; i < fitems.size(); i++) {
                            DriveNative.Item it = fitems.get(i);
                            String when = it.created.length() >= 10 ? it.created.substring(0, 10) : it.created;
                            String size = it.size >= 1024 ? (it.size / 1024) + " ك.ب" : it.size + " بايت";
                            labels[i] = it.name + " · " + when + " · " + size;
                        }
                        new Sheet.Builder(a).setTitle("اختار نسخة تسترجعها").setItems(labels,
                                new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface d, int which) {
                                        confirmRestore(a, fitems.get(which));
                                    }
                                }).setNegativeButton("إلغاء", null).show();
                    }
                });
            }
        });
    }

    private void confirmRestore(final Activity a, final DriveNative.Item item) {
        new Sheet.Builder(a)
                .setTitle("استرجاع")
                .setMessage("هترجع نسخة " + item.name + ".\n\nالبيانات الحالية هتتستبدل باللي في النسخة، وده مش ممكن التراجع عنه.")
                .setPositiveButton("كمّل", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        new Sheet.Builder(a)
                                .setTitle("تأكيد أخير")
                                .setMessage("متأكد؟ البيانات الحالية هتتستبدل.")
                                .setPositiveButton("أيوه، استرجع", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d2, int w2) { doRestore(a, item); }
                                })
                                .setNegativeButton("إلغاء", null).show();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    private void doRestore(final Activity a, final DriveNative.Item item) {
        U.toast(a, "بيسترجع…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int[] r = null;
                final String[] safetyBox = new String[]{null};
                try {
                    // نسخة أمان قبل أي استرجاع — بنحتفظ باسمها عشان نرجّعها لو الاسترجاع فشل
                    String safetyName = null;
                    try {
                        safetyName = DriveNative.backupNowName(a);
                    } catch (Exception e) {
                        // مفيش نسخة أمان = مفيش استرجاع
                        throw new Exception("مش قادر أعمل نسخة أمان قبل الاسترجاع: " + Fb.errMsg(e));
                    }
                    safetyBox[0] = safetyName;
                    String raw = DriveNative.download(a, item.id);
                    String json = raw;
                    // نسخ الصفحة مكتوبة gzip+base64 — لازم تتفك قبل JSON
                    if (!raw.trim().startsWith("{")) {
                        json = CloudBackup.decodePayload("gzip+b64", raw.trim());
                    }
                    r = CloudBackup.restoreFromJson(json);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                    // فشل في النص: بنرجّع نسخة الأمان تلقائيًا بدل ما نسيبه نص-متغيّر
                    try {
                        String safeId = null;
                        for (DriveNative.Item it : DriveNative.list(a)) {
                            if (safetyBox[0] != null && safetyBox[0].equals(it.name)) { safeId = it.id; break; }
                        }
                        if (safeId != null) {
                            String safeJson = DriveNative.download(a, safeId);
                            CloudBackup.restoreFromJson(safeJson);
                            error = error + " — رجّعت نسخة الأمان اللي قبل الاسترجاع";
                        } else {
                            error = error + " — ومقدرتش ألاقي نسخة الأمان، راجع النسخ";
                        }
                    } catch (Exception e2) {
                        error = error + " — ومحاولة الرجوع للنسخة فشلت كمان: " + Fb.errMsg(e2);
                    }
                }
                final String fe = error;
                final int[] fr = r;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(a, "الاسترجاع فشل: " + fe); return; }
                        U.toast(a, "اتسترجع — " + (fr == null ? 0 : fr[0]) + " سجل اتكتب");
                        Store.refresh(null);
                        rebuild();
                    }
                });
            }
        });
    }

    /** نسخة كاملة على درايف من التطبيق: لقطة → رفع → تقليم آخر ١٥. */
    private void backupNow() {
        final Activity a = act();
        if (a == null) return;
        U.toast(a, "بيعمل نسخة على درايف…");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                int removed = 0;
                try {
                    removed = DriveNative.backupNow(a);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                final int fr = removed;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(a, "النسخة فشلت: " + fe); return; }
                        U.toast(a, fr > 0 ? "اتعملت نسخة على درايف — واتمسح " + fr + " نسخة قديمة"
                                : "اتعملت نسخة على درايف");
                        rebuild();
                    }
                });
            }
        });
    }

    /** «منطقة خطر» (app.js:3212-3216) */
    private View cardDangerZone() {
        View reset = dangerBtn("مسح كل البيانات");
        reset.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { confirmReset(); }
        });
        return card(vstack(6f,
                h3("منطقة خطر"),
                body("مسح كل البيانات من الجهاز ده (المرضى، الحجوزات، الحسابات). مش هينفع ترجعها."),
                hrow(8f, reset)), p.danger);
    }

    private void confirmReset() {
        new Sheet.Builder(ctx)
                .setMessage("ده هيمسح كل بيانات العيادة من الجهاز. متأكد؟")
                .setNegativeButton("إلغاء", null)
                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        new Sheet.Builder(ctx)
                                .setMessage("آخر تأكيد: مسح نهائي؟")
                                .setNegativeButton("إلغاء", null)
                                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                                    public void onClick(DialogInterface d2, int w2) { actions.resetAll(); }
                                })
                                .show();
                    }
                })
                .show();
    }

    /** «شكل الحركة» (app.js:3218-3225) */
    private View cardMotion() {
        String cur = data.motion();
        if (cur == null || cur.length() == 0) cur = "c";
        String[][] opts = {{"a", "انزلاق من الجانب"}, {"b", "عمق ونعومة"}, {"c", "تتابع الكروت"}};
        List<View> btns = new ArrayList<View>();
        for (int i = 0; i < opts.length; i++) {
            final String key = opts[i][0];
            View b = seg(opts[i][1], cur.equals(key));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (!key.equals(data.motion())) actions.setMotion(key); }
            });
            btns.add(b);
        }
        return card(vstack(8f,
                h3("شكل الحركة"),
                body("جرّب التلاتة واختار اللي يعجبك."),
                wrow(8f, btns.toArray(new View[0]))));
    }

    /** «افتح بالبصمة» — خيار الجهاز نفسه، مش جزء من الصفحة. */
    private View cardBiometric() {
        List<View> kids = new ArrayList<View>();
        kids.add(h3("\uD83D\uDD12 افتح بالبصمة"));
        final boolean on = SecureStore.enabled(ctx);
        if (on) {
            kids.add(body("التطبيق بيفتح ببصمة وشك أو صباعك. لو حبيت ترجع لكلمة السر، اقفله من هنا."));
            View off = ghost("اقفل الفتح بالبصمة");
            off.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { if (act() == null) return; BioGate.disable(act()); rebuild(); }
            });
            kids.add(hrow(8f, off));
        } else if (!Bio.available(ctx)) {
            kids.add(body("الجهاز ده ما فيهوش بصمة متاحة، أو قافل البصمة من إعدادات الموبايل."));
        } else {
            kids.add(body("افتح التطبيق ببصمة وشك أو صباعك بدل ما تكتب اليوزر والباسورد كل مرة."));
            View onb = primary("فعّل الفتح بالبصمة");
            onb.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (act() == null) return;
                    BioGate.enable(act(), new Runnable() { public void run() { rebuild(); } });
                }
            });
            kids.add(hrow(8f, onb));
        }
        return card(vstack(8f, kids.toArray(new View[0])));
    }

    /** «الإشعارات» (notifCardHTML — app.js:4012-4032) */
    private View cardNotifications() {
        List<View> kids = new ArrayList<View>();
        kids.add(h3("🔔 الإشعارات"));
        if (data.notifOn()) {
            kids.add(body("الإشعارات شغالة على الجهاز ده. هتوصلك لوحدها: المتابعات المستحقة، ويوم المستلزمات (الأربع والسبت 9 بالليل)، وتذكير الديون (7 / 15 / 30 يوم وبعد كده كل 15)، وتقرير اليوم."));
            kids.add(hint(data.notifDigestAt() > 0 ? "آخر مزامنة: " + stamp(data.notifDigestAt()) : "لسه ما اتزامنتش"));
        } else {
            kids.add(body("دوسة واحدة بس على الزرار اللي تحت، وبعدها كل التنبيهات بتيجي لوحدها على شاشة الموبايل حتى لو التطبيق مقفول."));
            kids.add(hint("كل واحد بيفعّلها على جهازه هو — المدير والمساعدين كلهم."));
            View allow = primary("اسمح بالإشعارات");
            allow.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { actions.notifyEnable(); }
            });
            kids.add(hrow(8f, allow));
        }
        View test = ghost("جرّب إشعار");
        test.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.notifyTest(); }
        });
        List<View> row = new ArrayList<View>();
        row.add(test);
        if (data.notifOn()) {
            View sync = ghost("زامن دلوقتي");
            sync.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { actions.notifySync(); }
            });
            row.add(sync);
        }
        kids.add(wrow(8f, row.toArray(new View[0])));
        return card(vstack(8f, kids.toArray(new View[0])), p.accentLine);
    }

    /** «تحديث التطبيق» (app.js:3229-3233) */
    private View cardUpdate() {
        View go = ghost("تحديث النسخة (من غير مسح البيانات)");
        go.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { actions.forceUpdate(); }
        });
        return card(vstack(6f,
                h3("تحديث التطبيق"),
                body("لو التطبيق باين على نسخة قديمة، دوس هنا وهو ينزّل آخر نسخة ويفتح من جديد. الزرار ده بيمسح ملفات النسخة القديمة بس — بياناتك (المرضى والحسابات) مش هتتمسح."),
                hrow(8f, go)));
    }

    /** تذييل الصفحة: اسم العيادة · الإصدار (app.js:3235) */
    private View footer() {
        // «الإصدار» كانت بتطلع فاضية (version() مش متنفذة)، فبنكتب النسخة الحقيقية من البيلد
        String ver = data.version();
        if (ver == null || ver.trim().isEmpty()) {
            try {
                ver = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0).versionName;
            } catch (Exception e) {
                ver = "";
            }
        }
        TextView t = hint(data.clinicName() + " · الإصدار " + ver);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    /* =================================================================
     * 8) أدوات الواجهة — كل واحدة بتطابق قاعدة في styles.css
     * ================================================================= */

    private View card(View content) { return card(content, 0); }

    /** .card: surface + حدود line + نصف قطر 16 + padding 16 + ظل */
    private View card(View content, int borderColor) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ll.setPadding(dp(16), dp(16), dp(16), dp(16));
        ll.setBackground(round(p.surface, borderColor == 0 ? p.line : borderColor, R_CARD));
        ll.setElevation(dp(2));
        ll.addView(content, new LinearLayout.LayoutParams(MATCH, WRAP));
        return ll;
    }

    private TextView h1(String s) { return tv(s, FS_H1, 700, p.text); }
    private TextView h2(String s) { return tv(s, 18f, 700, p.text); }
    private TextView h3(String s) { return tv(s, FS_H3, 700, p.text); }
    private TextView label(String s) { return tv(s, FS_BODY, 400, p.text); }
    private TextView body(String s) { return tv(s, FS_BODY, 400, p.text); }
    private TextView hint(String s) { return tv(s, FS_HINT, 400, p.muted); }
    private TextView danger(String s) { return tv(s, FS_HINT, 400, p.danger); }

    private TextView th(String s) {
        TextView t = tv(s, FS_TH, 600, p.muted);
        t.setPadding(dp(8), dp(10), dp(8), dp(10));
        return t;
    }

    /** input: 15px، surface-2، حدود line، نصف قطر 11، padding 10×12 */
    private EditText input(String value, int inputType) {
        EditText e = new EditText(ctx);
        e.setText(value == null ? "" : value);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, FS_BODY);
        e.setTextColor(p.text);
        e.setHintTextColor(p.muted);
        e.setTypeface(tf(400));
        e.setInputType(inputType);
        e.setSingleLine(true);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setBackground(round(p.surface2, p.line, R_INPUT));
        e.setTextDirection(View.TEXT_DIRECTION_RTL);
        e.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return e;
    }

    /** .btn: 14.72px/600، أبيض على primary، padding 10×16، نصف قطر 12 */
    private View primary(String s) {
        TextView t = tv(s, FS_BTN, 600, p.onPrimary);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        t.setBackground(ripple(round(p.primary, 0, R_BTN)));
        t.setClickable(true);
        return t;
    }

    /** .btn danger */
    private View dangerBtn(String s) {
        TextView t = tv(s, FS_BTN_SM, 600, p.onPrimary);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        t.setBackground(ripple(round(p.danger, 0, R_SM)));
        t.setClickable(true);
        return t;
    }

    /** .btn soft: 13.12px/600، primary-2 على primary-weak */
    private View soft(String s) {
        TextView t = tv(s, FS_BTN_SM, 600, p.primary2);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        t.setBackground(ripple(round(p.primaryWeak, 0, R_SM)));
        t.setClickable(true);
        return t;
    }

    /** .btn ghost: نص عادي على surface بحدود */
    private View ghost(String s) {
        TextView t = tv(s, FS_BTN_SM, 600, p.text);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(11), dp(6), dp(11), dp(6));
        t.setBackground(ripple(round(p.surface, p.line, R_SM)));
        t.setClickable(true);
        return t;
    }

    /** .icon-btn: زرار أيقونة مربع — بنستخدم الرمز النصي بدل الـ SVG */
    private View iconBtn(String glyph, String desc) {
        TextView t = tv(glyph, 15f, 400, p.muted);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(9), dp(5), dp(9), dp(5));
        t.setBackground(ripple(round(0, 0, R_SM)));
        t.setContentDescription(desc);
        t.setClickable(true);
        return t;
    }

    /** .seg (المظهر / الحركة) */
    private View seg(String s, boolean selected) {
        TextView t = tv(s, FS_SEG, 600, selected ? p.text : p.muted);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), dp(7), dp(13), dp(7));
        t.setBackground(selected ? ripple(round(p.surface, p.line, R_SEG)) : ripple(round(0, 0, R_SEG)));
        t.setClickable(true);
        return t;
    }

    /** .pill */
    private View pill(String s, int bg, int fg) {
        TextView t = tv(s, FS_CHIP, 600, fg);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(3), dp(10), dp(3));
        t.setBackground(round(bg, 0, R_PILL));
        return t;
    }

    /** .chip — 11.52px على surface-2 */
    private View chip(String s) {
        TextView t = tv(s, FS_CHIP, 400, p.muted);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(10), dp(2), dp(10), dp(2));
        t.setBackground(round(p.surface2, 0, R_PILL));
        return t;
    }

    private View divider() {
        View v = new View(ctx);
        v.setBackgroundColor(p.line);
        v.setMinimumHeight(dp(1));
        return v;
    }

    /** رأس كارت: h3 على اليمين والأزرار على الشمال */
    private View headerRow(String title, View... startActions) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(Gravity.CENTER_VERTICAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ll.addView(h3(title), new LinearLayout.LayoutParams(0, WRAP, 1f));
        for (int i = 0; i < startActions.length; i++) {
            if (startActions[i] == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.setMarginStart(dp(8));
            ll.addView(startActions[i], lp);
        }
        return ll;
    }

    private View tableHead(String right, String left) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ll.addView(th(right), new LinearLayout.LayoutParams(0, WRAP, 1f));
        TextView l = th(left);
        l.setGravity(Gravity.CENTER);
        ll.addView(l, new LinearLayout.LayoutParams(dp(88), WRAP));
        return ll;
    }

    /** أفاتار الحساب: دايرة بلون primary-weak وأول حرف */
    private TextView avatar(User u) {
        String s = u.label();
        TextView av = new TextView(ctx);
        av.setText(s.length() > 0 ? s.substring(0, 1) : "؟");
        av.setTextSize(TypedValue.COMPLEX_UNIT_SP, FS_BODY);
        av.setTypeface(tf(700));
        av.setTextColor(p.primary2);
        av.setGravity(Gravity.CENTER);
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(p.primaryWeak);
        av.setBackground(oval);
        return av;
    }

    /** نقطة الحضور: 9dp دايرة، خضرا لو فاتح دلوقتي وحمرا لو مش فاتح (.pres-dot). */
    private GradientDrawable dotBg(boolean live) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(live ? p.ok : p.danger);
        return g;
    }

    private LinearLayout.LayoutParams avatarLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(34), dp(34));
        lp.setMarginEnd(dp(10));
        return lp;
    }

    private View field(String caption, EditText in) {
        return vstack(6f, label(caption), in);
    }

    private LinearLayout vstack(float gapDp, View... kids) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < kids.length; i++) {
            if (kids[i] == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
            if (ll.getChildCount() > 0) lp.topMargin = dp(gapDp);
            ll.addView(kids[i], lp);
        }
        return ll;
    }

    private LinearLayout hrow(float gapDp, View... kids) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.HORIZONTAL);
        ll.setGravity(Gravity.CENTER_VERTICAL);
        ll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < kids.length; i++) {
            if (kids[i] == null) continue;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            if (ll.getChildCount() > 0) lp.setMarginStart(dp(gapDp));
            ll.addView(kids[i], lp);
        }
        return ll;
    }

    /** .row.wrap — أزرار بتلفّ لسطر تاني لو مفيش مكان (زي .row wrap في الصفحة) */
    private View wrow(float gapDp, View... kids) {
        Flow flow = new Flow(ctx, dp(gapDp));
        for (int i = 0; i < kids.length; i++) {
            if (kids[i] == null) continue;
            flow.addView(kids[i], new ViewGroup.LayoutParams(WRAP, WRAP));
        }
        return flow;
    }

    private void add(LinearLayout parent, View v, float topGapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.topMargin = dp(topGapDp);
        parent.addView(v, lp);
    }

    private TextView tv(String s, float sp, int weight, int color) {
        TextView t = new TextView(ctx);
        t.setText(s == null ? "" : s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(tf(weight));
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return t;
    }

    private GradientDrawable round(int fill, int stroke, float radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        if (stroke != 0) d.setStroke(dp(1), stroke);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private Drawable ripple(Drawable fill) {
        if (Build.VERSION.SDK_INT >= 21) {
            TypedArray ta = ctx.obtainStyledAttributes(new int[]{android.R.attr.colorControlHighlight});
            ColorStateList c = ta.getColorStateList(0);
            ta.recycle();
            if (c != null) return new RippleDrawable(c, fill, null);
        }
        return fill;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    private static String str(EditText e) {
        return e.getText() == null ? "" : e.getText().toString().trim();
    }

    /** money() في الصفحة: أرقام en-US + «ج.م» */
    static String moneyTxt(double v) {
        double r = Math.round(v * 100d) / 100d;
        String n = Math.abs(r - Math.rint(r)) < 0.005
                ? String.format(Locale.US, "%,.0f", r)
                : String.format(Locale.US, "%,.2f", r);
        return n + " ج.م";
    }

    /** fmtStamp: 22/12 12:46 م */
    static String stamp(long ms) {
        if (ms <= 0) return "—";
        return new SimpleDateFormat("dd/MM ", Locale.US).format(new Date(ms)) + hm(ms);
    }

    /** dmy: 22/12/2026 */
    static String dmy(long ms) {
        if (ms <= 0) return "";
        return new SimpleDateFormat("dd/MM/yyyy", Locale.US).format(new Date(ms));
    }

    /** fmtHM: 12:46 م */
    static String hm(long ms) {
        if (ms <= 0) return "—";
        SimpleDateFormat f = new SimpleDateFormat("h:mm", Locale.US);
        String h = f.format(new Date(ms));
        int hh = Integer.parseInt(new SimpleDateFormat("H", Locale.US).format(new Date(ms)));
        return h + " " + (hh < 12 ? "ص" : "م");
    }

    /* =================================================================
     * 9) الخط — Cairo من assets، ولو مش موجود يرجع لخط النظام
     * ================================================================= */
    private static final Map<Integer, Typeface> FONTS = new HashMap<Integer, Typeface>();

    private Typeface tf(int weight) {
        synchronized (FONTS) {
            Typeface cached = FONTS.get(Integer.valueOf(weight));
            if (cached != null) return cached;
        }
        Typeface t = null;
        String file = weight >= 800 ? "Cairo-ExtraBold.ttf"
                : weight >= 700 ? "Cairo-Bold.ttf"
                : weight >= 600 ? "Cairo-SemiBold.ttf"
                : "Cairo-Regular.ttf";
        try { t = Typeface.createFromAsset(ctx.getAssets(), "fonts/" + file); } catch (Exception ignored) { t = null; }
        if (t == null) {
            try {
                t = Typeface.createFromAsset(ctx.getAssets(), "fonts/Cairo-Regular.ttf");
                if (weight >= 600) t = Typeface.create(t, Typeface.BOLD);
            } catch (Exception ignored) { t = null; }
        }
        if (t == null) t = Typeface.create("sans-serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        synchronized (FONTS) { FONTS.put(Integer.valueOf(weight), t); }
        return t;
    }

    /* =================================================================
     * 10) Flow — سطر شيب بيتكسّر لوحده (قائمة الأدوية)
     * ================================================================= */
    static final class Flow extends ViewGroup {
        private final int gap;

        Flow(Context c, int gapPx) {
            super(c);
            this.gap = gapPx;
            setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) width = 100000;
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                measureChild(ch, MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), hSpec);
                int cw = ch.getMeasuredWidth();
                int chh = ch.getMeasuredHeight();
                if (x > 0 && x + gap + cw > width) { x = 0; y += lineH + gap; lineH = 0; }
                x += (x == 0 ? 0 : gap) + cw;
                lineH = Math.max(lineH, chh);
            }
            setMeasuredDimension(resolveSize(width, wSpec), resolveSize(y + lineH, hSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int width = r - l;
            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                int cw = ch.getMeasuredWidth();
                int chh = ch.getMeasuredHeight();
                if (x > 0 && x + gap + cw > width) { x = 0; y += lineH + gap; lineH = 0; }
                x += (x == 0 ? 0 : gap) + cw;
                int left = rtl ? (width - x) : (x - cw);
                ch.layout(left, y, left + cw, y + chh);
                lineH = Math.max(lineH, chh);
            }
        }
    }
}
