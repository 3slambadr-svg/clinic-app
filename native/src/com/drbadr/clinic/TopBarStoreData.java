package com.drbadr.clinic;

/*
 * TopBarStoreData.java — الجسر بين Store والشريط العلوي.
 *
 * Implements ClinicShellData (TopBar-45fbf31e). الشريط نفسه متلمسش.
 *
 * Wiring — سطر واحد في الشل، بدل ما الشل يبني الأرقام بنفسه:
 *     topBar = new TopBar(ctx, new TopBarStoreData());
 *
 * ---------------------------------------------------------------------------------------
 * من فين كل رقم (app.js v20261222FA — مش تخمين):
 *   userName()     = اللي داخل دلوقتي (Store.myName) — الشريط بيعرض اسم الشخص مش اسم
 *                    العيادة (ده قرار إسلام، مكتوب في هيدر TopBar نفسه).
 *   userInitial()  = أول حرف من الاسم (الأفاتار).
 *   userRole()     = «مدير» / «مساعد» — نفس الكلمتين اللي الشل بيستخدمهم في الدروج.
 *   can(perm)      = Store.can(perm) — نفس ALL_PERMS بتاعة الصفحة.
 *   overdueCount() = عدد صفوف قايمة الإشعارات بالحرف: EventWatch.count (أحداث لسه ما اتقريتش)
 *                    + overdueList().length للمدير بس — نفس اللي NotificationsTab.listCard بيعرضه
 *   suppliesBadge()= supplyDueNow() ? supplyAllPending().length : 0    app.js:4230 / 4202
 *                    supplyDueNow = (الأربع أو السبت) && الساعة ≥ 21.
 *
 * observe / removeObserver → Store.addListener/removeListener، فالجرس والأرقام بيتحدّثوا
 * لوحدهم لما البيانات تتغيّر (الشريط بينده refresh من الـcallback).
 *
 * مشكلة معروفة (مش مخفية): Store.COLS مابيحمّلش stores/supplies/storePays، فعدد
 * المستلزمات المعلّقة هيفضل 0 لحد ما الليد يضيفهم لـ collsToLoad(). الأدابتر مش
 * بيخترع Collection؛ بيقرا نفس الاسم اللي الصفحة بتكتب بيه (app.js: stores/supplies).
 */
public final class TopBarStoreData implements ClinicShellData {

    private static final String C_SUPPLIES = "supplies";

    private final Runnable onChange = new Runnable() {
        @Override
        public void run() {
            // الشريط بيعمل refresh من observe؛ مفيش حاجة نعملها هنا.
        }
    };

    private static android.content.Context appCtx;

    /** الشل بيمرّر الـContext مرة واحدة عشان العدّاد يقدر يقرا أحداث الحجز/الدفع. */
    public static void init(android.content.Context c) {
        if (c != null) appCtx = c.getApplicationContext();
    }

    public TopBarStoreData() {
    }

    /* ================================================================ الهوية */

    @Override
    public String userName() {
        return Store.myName();
    }

    @Override
    public String userInitial() {
        String n = Store.myName();
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (!Character.isWhitespace(c)) {
                return String.valueOf(c);
            }
        }
        return "؟";
    }

    @Override
    public String userRole() {
        return Store.isAdmin() ? "مدير" : "مساعد";
    }

    @Override
    public boolean can(String perm) {
        return Store.can(perm);
    }

    /* ================================================================ العدّادات */

    @Override
    public int overdueCount() {
        // رقم الجرس = عدد صفوف قايمة الإشعارات بالحرف (NotificationsTab.listCard):
        // أحداث لسه ما اتقريتش + متأخرات الديون. المتأخرات للمدير بس — زي القايمة بالظبط.
        // قبل كده الجرس كان بيعد الأحداث بس والقايمة بتعرض الاتنين، فكان الرقم بيخالف اللي بيفتحه.
        int n = EventWatch.count(appCtx);
        if (Store.can("accounts")) n += NotifRoute.overdueList().size();
        return n;
    }

    @Override
    public int suppliesBadge() {
        if (!Store.can("expenses")) {
            return 0;
        }
        if (!supplyDueNow()) {
            return 0;
        }
        return pendingSupplies();
    }

    /* ================================================================ المراقبة */

    @Override
    public void observe(Runnable onCountsChange) {
        if (onCountsChange != null) {
            Store.addListener(onCountsChange);
        }
    }

    @Override
    public void removeObserver(Runnable onCountsChange) {
        if (onCountsChange != null) {
            Store.removeListener(onCountsChange);
        }
    }

    /* ================================================================ أدوات */

    /** (الأربع أو السبت) والساعة ≥ 21 — app.js:4230. */
    private static boolean supplyDueNow() {
        java.util.Calendar c = java.util.Calendar.getInstance();
        int day = c.get(java.util.Calendar.DAY_OF_WEEK);   // الأربع = 4، السبت = 7 في Calendar
        boolean wed = day == java.util.Calendar.WEDNESDAY;
        boolean sat = day == java.util.Calendar.SATURDAY;
        return (wed || sat) && c.get(java.util.Calendar.HOUR_OF_DAY) >= 21;
    }

    /** supplyAllPending: كل اللي حالته need (أو مفيش حالة) — app.js:4202. */
    private static int pendingSupplies() {
        int n = 0;
        for (java.util.Map<String, Object> s : Store.get(C_SUPPLIES)) {
            if (s == null) {
                continue;
            }
            String st = ClinicRules.str(s, "status");
            if (st.length() == 0 || "need".equals(st)) {
                n++;
            }
        }
        return n;
    }
}
