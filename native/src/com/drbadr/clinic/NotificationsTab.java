/*
 * NotificationsTab.java — شاشة «الإشعارات» (#/notifications) للتطبيق النيتف.
 *
 * المصدر الوحيد للحقيقة: صفحته الحقيقية https://3slambadr-svg.github.io/clinic-app/
 * (app.js?v=20261222FA → viewNotifications() ترجع notifCardHTML()، وstyles.css?v=20261222FA
 * للـ CSS). كل نص هنا منقول حرف بحرف من نفس الملفات، وكل مقاس/لون من نفس الـ stylesheet.
 *
 * الصفحة دي عندها كارت واحد بس — مفيش h1 ولا page-head ومفيش قائمة إشعارات ولا حالة
 * «مقروء/غير مقروء» ولا «علّم الكل مقروء» في أي مكان في التطبيق بتاعه (اتأكدت من app.js كله).
 * فالشاشة دي هي نفس الكارت بالظبط، مفيش حاجة مخترعة.
 *
 * اللي محتاج تغيير عند الدمج: سطر الـ package بس. مفيش أي اعتماد على AppCompat/AndroidX.
 * كل مساعد ستايل هنا (font / text / primaryBtn / ghostSmBtn / card / …) اسمه واضح عشان
 * يتبدّل بنداء Skin.* لو حابب — القيم اللي جوّاه هي قيم الصفحة نفسها.
 *
 * الإشعارات الحقيقية (يوم المستلزمات، تذكير الديون، تقرير اليوم) في آخر الملف في class Alerts.
 * عشان تشتغل على الجهاز: ضيف في AndroidManifest.xml جوّه <application>:
 *   <receiver android:name=".NotificationsTab$Alerts$Receiver" android:exported="false">
 *     <intent-filter><action android:name="clinic.alerts.TICK"/></intent-filter>
 *   </receiver>
 * وضيف صلاحية <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>،
 * وفي Application.onCreate():  NotificationsTab.Alerts.factory = …; NotificationsTab.Alerts.setSmallIcon(R.drawable.ic_stat_tooth);
 */
package com.drbadr.clinic;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class NotificationsTab {

    private NotificationsTab() {}

    /* =====================================================================================
     *  1) العقد: البيانات اللي الشاشة بتقراها + الأحداث اللي بترجع للشاشة اللي شايلتها
     * ===================================================================================== */

    public static final int PERM_NOT_ASKED = 0;
    public static final int PERM_GRANTED = 1;
    public static final int PERM_DENIED = 2;

    /** كل اللي الكارت بيقراه. الصفحة بتقرا نفس الحاجات من db.settings و Notification.permission. */
    public interface Data {
        /** db.settings.notifOn */
        boolean notificationsOn();

        /** إذن الإشعارات على الجهاز: PERM_NOT_ASKED / PERM_GRANTED / PERM_DENIED */
        int permissionState();

        /** «اشتراك الإشعارات» — عندنا: التنبيهات متسجلة على الجهاز (قناة + جدولة). */
        boolean alertsRegistered();

        /** «خدمة الخلفية» — المنبّه اليومي متظبط. */
        boolean backgroundServiceOn();

        /** وقت آخر إشعار وصل الجهاز فعلاً (ملي ثانية)، 0 = مفيش. */
        long lastNotificationAt();

        /** عنوان آخر إشعار وصله، "" لو مفيش. */
        String lastNotificationTitle();

        /** db.settings.notifDigestAt — آخر مزامنة، 0 = «لسه ما اتزامنتش». */
        long lastSyncAt();

        /** db.settings.overdueDays (الافتراضي 7). */
        int overdueDays();

        /** can('accounts') — على الصفحة زرار الجرس والديون للمدير بس. */
        boolean canSeeAccounts();

        /** db.clinic.name */
        String clinicName();

        /** overdueList(): المرضى اللي عليهم فلوس وعدّوا المهلة. */
        List<Overdue> overdue();

        /** (db.supplies || []).filter(s => s.status === 'need') */
        List<Supply> suppliesToOrder();

        /** أرقام النهاردة لتقرير اليوم. */
        Today today();

        /** الوضع الليلي (data-theme="dark"). */
        boolean dark();

        void setNotificationsOn(boolean on);

        void setLastSyncAt(long atMs);
    }

    /** الأحداث اللي الشاشة بتبعتّها بره. */
    public interface Host {
        /** «اسمح بالإشعارات» — اطلب POST_NOTIFICATIONS، وبعد الموافقة: setNotificationsOn(true) + Alerts.register. */
        void requestNotificationPermission();

        /** «جرّب إشعار» */
        void testNotification();

        /** «زامن دلوقتي» — رفع الملخص للسحابة (notifSyncDigest في الصفحة). */
        void syncNow();

        /** «حدّث الحالة» — أعد قراءة الحالة وارسم تاني. */
        void refreshState();

        /** توست بنفس كلام الصفحة. */
        void toast(String msg);
    }

    public static final class Overdue {
        public final String patientId, name, lastActivityISO;
        public final double balance;
        public final int days;

        public Overdue(String patientId, String name, double balance, int days, String lastActivityISO) {
            this.patientId = patientId;
            this.name = name;
            this.balance = balance;
            this.days = days;
            this.lastActivityISO = lastActivityISO == null ? "" : lastActivityISO;
        }
    }

    public static final class Supply {
        public final String name;
        public final int qty;

        public Supply(String name, int qty) {
            this.name = name;
            this.qty = qty;
        }
    }

    public static final class Today {
        public final double collected;
        public final int payments, bookings, waiting;

        public Today(double collected, int payments, int bookings, int waiting) {
            this.collected = collected;
            this.payments = payments;
            this.bookings = bookings;
            this.waiting = waiting;
        }
    }

    /* =====================================================================================
     *  2) التوكنز — نفس أرقام styles.css بالظبط (light و dark)
     * ===================================================================================== */

    public static final class Pal {
        public final int bg, surface, surface2, text, muted, line, primary, primary2, primaryWeak,
                accent, accentLine, danger, ok;

        Pal(int bg, int surface, int surface2, int text, int muted, int line, int primary, int primary2,
            int primaryWeak, int accent, int accentLine, int danger, int ok) {
            this.bg = bg; this.surface = surface; this.surface2 = surface2; this.text = text;
            this.muted = muted; this.line = line; this.primary = primary; this.primary2 = primary2;
            this.primaryWeak = primaryWeak; this.accent = accent; this.accentLine = accentLine;
            this.danger = danger; this.ok = ok;
        }
    }

    public static final Pal LIGHT = new Pal(
            Skin.BG, Skin.SURFACE, Skin.SURFACE2, Skin.TEXT, Skin.MUTED, Skin.LINE,
            Skin.PRIMARY, Skin.PRIMARY_DARK, Skin.PRIMARY_WEAK, Skin.ACCENT, Skin.ACCENT_LINE, Skin.DANGER, Skin.OK);

    public static final Pal DARK = new Pal(
            0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
            0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E, 0xFFD9B25C, 0xFF4D3F1D, 0xFFF97066, 0xFF4ADE80);

    // المقاسات بنسبة لـ rem = 16px في الصفحة
    static final float SP_H3 = 16.32f;   // h3 1.02rem
    static final float SP_BODY = 15f;    // body
    static final float SP_SMALL = 13.12f;// .small .82rem
    static final float SP_BTN = 14.72f;  // .btn .92rem
    static final float SP_SM = 13.12f;   // .btn.sm .82rem
    static final float SP_HINT = 12.48f; // .hint .78rem
    static final float SP_ROW = 12.8f;   // .notif-row .8rem
    static final float LINE_H = 1.6f;    // body line-height

    /* =====================================================================================
     *  3) النصوص — منقولة حرف بحرف من notifCardHTML() و notifStateHTML() في app.js
     *     (التلات حالات اللي اتغيّر فيها لفظ «المتصفح/كروم» هي اللي مكتوب جنبها [نيتف]).
     * ===================================================================================== */

    static final String T_TITLE = "الإشعارات";
    static final String T_STATUS_LINK = "حالة الإشعارات والإعدادات ‹";
    static final String T_STATUS_LINK_OPEN = "إخفاء حالة الإشعارات ‹";
    static final String T_LIST_EMPTY = "مفيش إشعارات دلوقتي — كل حاجة ماشية تمام.";
    static final String T_LIST_OPEN = "افتح";
    // العنوان لازم يقول الحقيقة: الإذن ممنوح، لكن الاشتراك في الإشعارات والخدمة اللي بتشتغل
    // والتطبيق مقفول لسه مش في البيلد ده. قبل كده كان بيقول «شغالة» وفيه صفّين أحمر تحته.
    // التطبيق فعلاً بيظبط منبّه يومي (AlarmManager + Receiver في المانيفست)، فالجملة اللي
    // كانت بتقول «مش في البيلد» كانت غلط وأنا اللي كتبتها. رجعنا لكلام الصفحة.
    // [22/12/2026] النص القديم كان بيوعد بحاجتين مفيش لهم كود: «مواعيد اتحولت لوحدها» (مفيش أي
    // حاجة بتأجّل متابعة فايتة لبكره لوحدها — التأجيل يدوي: «لم يحضر» أو «تعديل الميعاد» في
    // FollowupsTab) و«تقارير الأسبوع والشهر والسنة» (المنبّه اليومي بيبعت «تقرير اليوم» بس —
    // Alerts.Receiver → dailySummary). اللي تحت بقى وصف للحاجات اللي بتوصل فعلاً.
    static final String T_ON_PARA = "الإشعارات شغالة على الجهاز ده. هتوصلك لوحدها: حجز جديد ودفعة جديدة، يوم المستلزمات (الأربع والسبت 9 بالليل)، تذكير الديون (7 / 15 / 30 يوم وبعد كده كل 15)، وتقرير اليوم.";
    static final String T_OFF_PARA = "دوسة واحدة بس على الزرار اللي تحت، وبعدها كل التنبيهات بتيجي لوحدها على شاشة الموبايل حتى لو التطبيق مقفول.";
    static final String T_OFF_HINT = "كل واحد بيفعّلها على جهازه هو — المدير والمساعدين كلهم.";
    static final String T_SYNC_NEVER = "لسه ما اتزامنتش";
    static final String T_SYNC_PREFIX = "آخر مزامنة: ";
    static final String T_BTN_ALLOW = "اسمح بالإشعارات";
    static final String T_BTN_TEST = "جرّب إشعار";
    static final String T_BTN_SYNC = "زامن دلوقتي";
    static final String T_BTN_REFRESH = "حدّث الحالة";
    static final String T_LBL_PERM = "الإذن على الجهاز";
    static final String T_LBL_SUB = "اشتراك الإشعارات";
    static final String T_LBL_BG = "خدمة الخلفية";
    // [نيتف] الصفحة بتقول «آخر إشعار وصل المتصفح» — عندنا الجهاز نفسه، فالكلمة اتغيّرت وبس
    static final String T_LBL_LAST_NATIVE = "آخر إشعار وصل الجهاز";
    static final String T_VAL_GRANTED = "مسموح ✅";
    static final String T_VAL_DENIED = "مقفول ⛔";
    static final String T_VAL_NOT_ASKED = "لسه ما اتسألتش";
    static final String T_VAL_SUB_YES = "متسجل ✅";
    static final String T_VAL_SUB_NO = "مش متسجل ⛔";
    static final String T_VAL_BG_YES = "شغالة ✅";
    static final String T_VAL_BG_NO = "مش شغالة ⛔";
    static final String T_LAST_NONE = "ماوصلش أي إشعار للجهاز لسه";
    static final String T_ADVICE_DENIED = "الإذن مقفول من إعدادات الموبايل. افتح إعدادات الموبايل ← التطبيقات ← التطبيق ده ← الإشعارات ← سماح."; // [نيتف]
    static final String T_ADVICE_NO_SUB = "الإذن مفتوح بس الجهاز مش متسجل. دوس «جرّب إشعار»، ولو مفيش حاجة تظهر يبقى إشعارات الموبايل نفسها مقفولة من إعدادات الجهاز."; // [نيتف]
    static final String T_LAST_HINT = "«جرّب إشعار» بيطلع إشعار من التطبيق نفسه من غير إنترنت — لو ظهر يبقى الشاشة والإذن تمام، ولو مش ظهر يبقى المانع من الموبايل.";
    static final String T_TOAST_REFRESHED = "اتحدثت الحالة";

    /* =====================================================================================
     *  4) الشاشة
     * ===================================================================================== */

    /** الشاشة كاملة: ScrollView على لون الصفحة، جواه كارت واحد بس (زي #/notifications بالظبط). */
    public static View render(Context ctx, Data d, Host host) {
        Pal p = d.dark() ? DARK : LIGHT;
        ScrollView sv = new ScrollView(ctx);
        sv.setFillViewport(true);
        sv.setBackgroundColor(p.bg);
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        // .view على الموبايل: padding 14px 12px calc(104px + safe-area)
        root.setPadding(dp(ctx, 12), dp(ctx, 14), dp(ctx, 12), dp(ctx, 104));
        root.addView(listCard(ctx, d, host, p), margins(ctx, 0, 0, 0, 10));

        // كارت الحالة والإعدادات — مطوي تحت زرار، ومش بياخد مكان الإشعارات نفسها
        final LinearLayout statusWrap = new LinearLayout(ctx);
        statusWrap.setOrientation(LinearLayout.VERTICAL);
        statusWrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final View statusCard = card(ctx, d, host, p);
        statusCard.setVisibility(View.GONE);

        final TextView toggle = text(ctx, T_STATUS_LINK, SP_SMALL, p.muted, 700);
        toggle.setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12));
        toggle.setBackground(roundRectPx(p.surface, p.line, dp(ctx, 14), Math.max(1, dp(ctx, 1))));
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                boolean show = statusCard.getVisibility() != View.VISIBLE;
                statusCard.setVisibility(show ? View.VISIBLE : View.GONE);
                toggle.setText(show ? T_STATUS_LINK_OPEN : T_STATUS_LINK);
            }
        });
        statusWrap.addView(toggle);
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = dp(ctx, 8);
        statusWrap.addView(statusCard, scLp);
        root.addView(statusWrap);

        sv.addView(root);
        return sv;
    }

    /**
     * قايمة الإشعارات: الصفوف اللي لسه محتاجة انتباه، والدوس على الصف بيفتح المريض بتاعه.
     * عدد الصفوف = رقم الجرس بالحرف: أحداث لسه ما اتقريتش + متأخرات الديون (للمدير بس).
     * الحدث اللي اتقرا بيخرج من القايمة زي ما رقم الجرس بيقل — عشان الاتنين يقولوا نفس الحاجة.
     */
    public static View listCard(Context ctx, final Data d, final Host host, Pal p) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 10));
        card.setBackground(roundRectPx(p.surface, p.line, dp(ctx, 16), Math.max(1, dp(ctx, 1))));

        List<Overdue> late = d.canSeeAccounts() ? d.overdue() : null;
        if (late == null) late = new ArrayList<Overdue>();
        List<EventWatch.Event> events = new ArrayList<EventWatch.Event>();
        for (EventWatch.Event e : EventWatch.recent(ctx)) if (!e.read) events.add(e);
        int total = late.size() + events.size();

        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String headTxt = T_TITLE + (total > 0 ? " (" + total + ")" : "");
        TextView title = text(ctx, headTxt, SP_H3, p.text, 700);
        head.addView(title, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        if (!events.isEmpty()) {
            TextView all = text(ctx, "علّم الكل مقروء", SP_HINT, p.accent, 700);
            all.setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4));
            all.setBackground(roundRectPx(p.surface, p.line, dp(ctx, 10), Math.max(1, dp(ctx, 1))));
            all.setClickable(true);
            all.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    EventWatch.markAllRead(ctx);
                    if (ctx instanceof android.app.Activity) ((android.app.Activity) ctx).recreate();
                }
            });
            head.addView(all);
        }
        card.addView(head, margins(ctx, 0, 0, 0, 6));

        if (total == 0) {
            TextView empty = text(ctx, T_LIST_EMPTY, SP_SMALL, p.muted, 400);
            empty.setLineSpacing(0, LINE_H);
            card.addView(empty, margins(ctx, 0, 4, 0, 6));
            return card;
        }

        int idx = 0;
        for (final EventWatch.Event ev : events) {
            if (idx > 0) addDivider(ctx, card, p);
            idx++;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));
            row.setClickable(true);
            row.setFocusable(true);

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            if (ev.read) row.setAlpha(0.62f);
            col.addView(text(ctx, ev.title, SP_ROW, p.text, 700));
            col.addView(text(ctx, ev.body, SP_HINT, p.muted, 400));
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            java.text.SimpleDateFormat hf = new java.text.SimpleDateFormat("dd/MM · h:mm a", java.util.Locale.US);
            String whenTxt = hf.format(new java.util.Date(ev.at)).replace("AM", "ص").replace("PM", "م");
            TextView when = text(ctx, whenTxt, SP_HINT, p.muted, 400);
            row.addView(when);

            if (!ev.patientId.isEmpty()) {
                View.OnClickListener click = new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        EventWatch.markRead(ctx, ev.at);
                        PatientActivity.open(ctx, ev.patientId);
                    }
                };
                row.setOnClickListener(click);
            }
            card.addView(row);
        }

        for (int i = 0; i < late.size(); i++) {
            final Overdue o = late.get(i);
            if (idx > 0) addDivider(ctx, card, p);
            idx++;

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(ctx, 10), 0, dp(ctx, 10));
            row.setClickable(true);
            row.setFocusable(true);

            LinearLayout col = new LinearLayout(ctx);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

            TextView name = text(ctx, o.name, SP_ROW, p.text, 700);
            col.addView(name);

            String sub = U.money(o.balance) + " · متأخر " + o.days + " يوم";
            if (o.lastActivityISO != null && o.lastActivityISO.length() >= 10) {
                sub = sub + " · آخر حركة " + U.dmy(o.lastActivityISO);
            }
            TextView subTv = text(ctx, sub, SP_HINT, p.muted, 400);
            col.addView(subTv);
            row.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

            TextView open = text(ctx, T_LIST_OPEN, SP_HINT, p.primary, 700);
            open.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
            open.setBackground(roundRectPx(p.primaryWeak, p.primaryWeak, dp(ctx, 10), 0));
            row.addView(open);

            View.OnClickListener click = new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(ctx, o.patientId); }
            };
            row.setOnClickListener(click);
            open.setOnClickListener(click);
            card.addView(row);
        }
        return card;
    }

    /** الكارت لوحده — لو الشاشة اللي شايلاها عايزة تحطه جوّه layout بتاعها. */
    public static View card(Context ctx, final Data d, final Host host, final Pal p) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        // .card{background:var(--surface); border:1px solid var(--line); border-radius:16px; padding:16px}
        // + style="border-color:var(--accent)"
        card.setBackground(roundRectPx(p.surface, p.accent, dp(ctx, 16), Math.max(1, dp(ctx, 1))));
        card.setElevation(dp(ctx, 2));

        // ${icon('bell', 18)} — الصفحة: .ic-svg{display:block} فالأيقونة سطر لوحدها فوق العنوان
        View bell = iconView(ctx, p.text, 18, SVG_BELL, SVG_BELL_CLAPPER);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18));
        blp.gravity = Gravity.START;
        card.addView(bell, blp);

        // <h3 style="margin-top:0">الإشعارات</h3>
        TextView title = text(ctx, T_TITLE, SP_H3, p.text, 700);
        card.addView(title, margins(ctx, 0, 0, 0, 6));

        boolean on = d.notificationsOn();
        if (on) {
            TextView para = text(ctx, T_ON_PARA, SP_SMALL, p.muted, 400);
            para.setLineSpacing(0, LINE_H);
            card.addView(para, margins(ctx, 0, 0, 0, 0));

            long syncAt = d.lastSyncAt();
            TextView sync = text(ctx, syncAt > 0 ? T_SYNC_PREFIX + fmtStamp(syncAt) : T_SYNC_NEVER,
                    SP_HINT, p.muted, 400);
            card.addView(sync, margins(ctx, 0, 6, 0, 0));
        } else {
            TextView para = text(ctx, T_OFF_PARA, SP_SMALL, p.muted, 400);
            para.setLineSpacing(0, LINE_H);
            card.addView(para, margins(ctx, 0, 0, 0, 0));

            TextView hint = text(ctx, T_OFF_HINT, SP_HINT, p.muted, 400);
            hint.setLineSpacing(0, LINE_H);
            card.addView(hint, margins(ctx, 0, 6, 0, 10));

            TextView allow = primaryBtn(ctx, p, T_BTN_ALLOW);
            allow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { host.requestNotificationPermission(); }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            alp.gravity = Gravity.START;
            card.addView(allow, alp);
        }

        // <div class="row wrap" style="gap:8px;margin-top:8px"> جرّب إشعار / [زامن دلوقتي] / حدّث الحالة
        WrapRow row = new WrapRow(ctx, dp(ctx, 8));
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView test = ghostSmBtn(ctx, p, T_BTN_TEST);
        test.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.testNotification(); }
        });
        row.addView(test);
        if (on) {
            TextView syncNow = ghostSmBtn(ctx, p, T_BTN_SYNC);
            syncNow.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { host.syncNow(); }
            });
            row.addView(syncNow);
        }
        TextView refresh = ghostSmBtn(ctx, p, T_BTN_REFRESH);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.refreshState(); host.toast(T_TOAST_REFRESHED); }
        });
        row.addView(refresh);
        card.addView(row, margins(ctx, 0, 8, 0, 0));

        // <div id="notifState" class="notif-state" style="margin-top:12px">
        card.addView(stateBox(ctx, d, p), margins(ctx, 0, 12, 0, 0));
        return card;
    }

    /** .notif-state: خلفية --surface-2، إطار 1px --line، radius 12، padding 10px 12px. */
    static View stateBox(Context ctx, Data d, Pal p) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        box.setBackground(roundRectPx(p.surface2, p.line, dp(ctx, 12), Math.max(1, dp(ctx, 1))));

        int perm = d.permissionState();
        if (perm == PERM_GRANTED) addRow(ctx, box, p, T_LBL_PERM, T_VAL_GRANTED, p.ok, true);
        else if (perm == PERM_DENIED) addRow(ctx, box, p, T_LBL_PERM, T_VAL_DENIED, p.danger, true);
        else addRow(ctx, box, p, T_LBL_PERM, T_VAL_NOT_ASKED, p.text, true);

        addDivider(ctx, box, p);
        boolean sub = d.alertsRegistered();
        addRow(ctx, box, p, T_LBL_SUB, sub ? T_VAL_SUB_YES : T_VAL_SUB_NO, sub ? p.ok : p.danger, true);

        addDivider(ctx, box, p);
        boolean bg = d.backgroundServiceOn();
        addRow(ctx, box, p, T_LBL_BG, bg ? T_VAL_BG_YES : T_VAL_BG_NO, bg ? p.ok : p.danger, true);

        addDivider(ctx, box, p);
        long lastAt = d.lastNotificationAt();
        String lastTitle = d.lastNotificationTitle() == null ? "" : d.lastNotificationTitle();
        if (lastAt > 0) {
            String when = fmtStamp(lastAt);
            String tail = lastTitle.length() > 40 ? lastTitle.substring(0, 40) : lastTitle;
            SpannableString sp = new SpannableString(tail.length() > 0 ? when + " · " + tail : when);
            sp.setSpan(new StyleSpan(Typeface.BOLD), 0, when.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            addRowSpanned(ctx, box, p, T_LBL_LAST_NATIVE, sp, p.text, false);
        } else {
            addRow(ctx, box, p, T_LBL_LAST_NATIVE, T_LAST_NONE, p.muted, false);
        }

        if (perm == PERM_DENIED) {
            TextView advice = text(ctx, T_ADVICE_DENIED, SP_HINT, p.muted, 400);
            advice.setLineSpacing(0, LINE_H);
            box.addView(advice, margins(ctx, 0, 6, 0, 0));
        } else if (perm == PERM_GRANTED && !sub) {
            TextView advice = text(ctx, T_ADVICE_NO_SUB, SP_HINT, p.muted, 400);
            advice.setLineSpacing(0, LINE_H);
            box.addView(advice, margins(ctx, 0, 6, 0, 0));
        }

        // توفير البطارية: لو التطبيق مش مستثنى، الخدمة ممكن تتقتل وهي شغالة
        if (!batteryExempt(ctx)) {
            TextView batt = ghostSmBtn(ctx, p, "شيل التطبيق من توفير البطارية");
            batt.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { askBatteryExemption(ctx); }
            });
            box.addView(batt, margins(ctx, 0, 8, 0, 0));
            TextView battHint = text(ctx, "من غير الاستثناء ده، الموبايل ممكن يقفل مراقبة الحجوزات والدفعات وهو في جيبك.",
                    SP_HINT, p.muted, 400);
            battHint.setLineSpacing(0, LINE_H);
            box.addView(battHint, margins(ctx, 0, 4, 0, 0));
        }

        TextView lastHint = text(ctx, T_LAST_HINT, SP_HINT, p.muted, 400);
        lastHint.setLineSpacing(0, LINE_H);
        box.addView(lastHint, margins(ctx, 0, 8, 0, 0));
        return box;
    }

    /** التطبيق مستثنى من توفير البطارية؟ */
    static boolean batteryExempt(Context ctx) {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
            return pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName());
        } catch (Exception e) {
            return true;
        }
    }

    /** نطلب الاستثناء بنافذة النظام نفسها — دوسة واحدة من غير ما يدور في الإعدادات. */
    static void askBatteryExemption(Context ctx) {
        try {
            android.content.Intent i = new android.content.Intent(
                    android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(android.net.Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
        } catch (Exception e) {
            try {
                android.content.Intent i2 = new android.content.Intent(
                        android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
                i2.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i2);
            } catch (Exception ignore) {
                U.toast(ctx, "افتح إعدادات الموبايل → البطارية → استثناء التطبيق");
            }
        }
    }

    /** .notif-row: label على --muted على اليمين، القيمة على الشمال، padding 6px 0. */
    static void addRow(Context ctx, LinearLayout box, Pal p, String label, String value,
                       int valueColor, boolean bold) {
        addRowSpanned(ctx, box, p, label, new SpannableString(value), valueColor, bold);
    }

    static void addRowSpanned(Context ctx, LinearLayout box, Pal p, String label, CharSequence value,
                              int valueColor, boolean bold) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));

        TextView l = text(ctx, label, SP_ROW, p.muted, 400);
        l.setLineSpacing(0, LINE_H);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        llp.setMarginEnd(dp(ctx, 10));
        row.addView(l, llp);

        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, SP_ROW);
        v.setTextColor(valueColor);
        v.setTypeface(font(ctx, bold ? 700 : 400));
        v.setLineSpacing(0, LINE_H);
        v.setGravity(Gravity.END);
        row.addView(v, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        box.addView(row);
    }

    /** الخط المتقطّع بين السطور: .notif-row{border-bottom:1px dashed var(--line)}. */
    static void addDivider(Context ctx, LinearLayout box, Pal p) {
        DashDivider dv = new DashDivider(ctx, p.line);
        box.addView(dv, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Math.max(1, dp(ctx, 1))));
    }

    /* =====================================================================================
     *  5) مساعدات الستايل — كل واحدة قيمتها من styles.css (تبدّلها بنداء Skin.* لو حابب)
     * ===================================================================================== */

    public static int dp(Context ctx, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    static LinearLayout.LayoutParams margins(Context ctx, int l, int t, int r, int b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(ctx, l), dp(ctx, t), dp(ctx, r), dp(ctx, b));
        return lp;
    }

    static TextView text(Context ctx, String s, float sp, int color, int weight) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(font(ctx, weight));
        tv.setLineSpacing(0, LINE_H);
        tv.setIncludeFontPadding(true);
        tv.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        tv.setGravity(Gravity.RIGHT);
        return tv;
    }

    /** Cairo لو موجود في assets/fonts، وإلا خط النظام (زي ما الصفحة بتعمل fallback). */
    static Typeface font(Context ctx, int weight) {
        String f = weight >= 800 ? "fonts/Cairo-ExtraBold.ttf"
                : weight >= 700 ? "fonts/Cairo-Bold.ttf"
                : weight >= 600 ? "fonts/Cairo-SemiBold.ttf"
                : "fonts/Cairo-Regular.ttf";
        try {
            return Typeface.createFromAsset(ctx.getAssets(), f);
        } catch (Exception e) {
            return Typeface.create(Typeface.SANS_SERIF, weight >= 600 ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    static GradientDrawable roundRectPx(int fill, int stroke, float radiusPx, int strokePx) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(radiusPx);
        if (strokePx > 0) g.setStroke(strokePx, stroke);
        return g;
    }

    /** .btn{background:var(--primary); color:#fff; border-radius:12px; padding:10px 16px; font-size:.92rem} */
    static TextView primaryBtn(Context ctx, Pal p, String label) {
        TextView b = new TextView(ctx);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, SP_BTN);
        b.setTextColor(Color.WHITE);
        b.setTypeface(font(ctx, 600));
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(true);
        b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
        b.setBackground(roundRectPx(p.primary, 0, dp(ctx, 12), 0));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .btn.ghost.sm{background:var(--surface); color:var(--text); border:1px solid var(--line);
     *  border-radius:10px; padding:6px 11px; font-size:.82rem; font-weight:600} */
    static TextView ghostSmBtn(Context ctx, Pal p, String label) {
        TextView b = new TextView(ctx);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, SP_SM);
        b.setTextColor(p.text);
        b.setTypeface(font(ctx, 600));
        b.setGravity(Gravity.CENTER);
        b.setIncludeFontPadding(true);
        b.setPadding(dp(ctx, 11), dp(ctx, 6), dp(ctx, 11), dp(ctx, 6));
        b.setBackground(roundRectPx(p.surface, p.line, dp(ctx, 10), Math.max(1, dp(ctx, 1))));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .hint: 12.48sp على --muted. */
    public static TextView hint(Context ctx, Pal p, String s) {
        TextView tv = text(ctx, s, SP_HINT, p.muted, 400);
        tv.setLineSpacing(0, LINE_H);
        return tv;
    }

    /** .row.wrap — سطور بتتلف بدل ما تطلع بره الكارت (زي flex-wrap في الصفحة). */
    static final class WrapRow extends ViewGroup {
        private final int gap;

        WrapRow(Context ctx, int gapPx) {
            super(ctx);
            this.gap = gapPx;
        }

        @Override protected LayoutParams generateDefaultLayoutParams() {
            return new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        }

        @Override protected boolean checkLayoutParams(LayoutParams p) {
            return p != null;
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int padL = getPaddingLeft(), padR = getPaddingRight();
            int avail = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED
                    ? Integer.MAX_VALUE : MeasureSpec.getSize(wSpec) - padL - padR;
            int lineW = 0, lineH = 0, totalH = 0, widest = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                measureChild(ch, wSpec, hSpec);
                int cw = ch.getMeasuredWidth(), chh = ch.getMeasuredHeight();
                if (lineW > 0 && lineW + gap + cw > avail) {
                    totalH += lineH + gap;
                    widest = Math.max(widest, lineW);
                    lineW = cw;
                    lineH = chh;
                } else {
                    lineW = lineW == 0 ? cw : lineW + gap + cw;
                    lineH = Math.max(lineH, chh);
                }
            }
            widest = Math.max(widest, lineW);
            int h = totalH + lineH + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(widest + padL + padR, wSpec), resolveSize(h, hSpec));
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int width = r - l;
            int cur = width - getPaddingRight(); // RTL: أول عنصر على اليمين
            int y = getPaddingTop(), lineH = 0;
            boolean empty = true;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) continue;
                int cw = ch.getMeasuredWidth(), chh = ch.getMeasuredHeight();
                if (!empty && cur - cw < getPaddingLeft()) {
                    y += lineH + gap;
                    cur = width - getPaddingRight();
                    lineH = 0;
                }
                int left = cur - cw;
                ch.layout(left, y, left + cw, y + chh);
                cur = left - gap;
                lineH = Math.max(lineH, chh);
                empty = false;
            }
        }
    }

    /** خط متقطّع 1px بلون --line. */
    static final class DashDivider extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DashDivider(Context ctx, int color) {
            super(ctx);
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(Math.max(1, dp(ctx, 1)));
            paint.setPathEffect(new DashPathEffect(new float[]{dp(ctx, 3), dp(ctx, 3)}, 0));
        }

        @Override protected void onDraw(Canvas c) {
            float y = getHeight() / 2f;
            c.drawLine(0, y, getWidth(), y, paint);
        }
    }

    /* =====================================================================================
     *  6) الأيقونات — نفس مسارات الـ SVG بالظبط (viewBox 24، stroke 1.7، cap/join round)
     * ===================================================================================== */

    public static final String SVG_BELL = "M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18c0-2-3-2-3-8.5";
    public static final String SVG_BELL_CLAPPER = "M10.3 20.5a2 2 0 0 0 3.4 0";
    public static final String SVG_ALERT = "M12 3.5 21 20H3z";
    public static final String SVG_ALERT_STEM = "M12 9.5v5M12 17.4v.1";

    static View iconView(Context ctx, int color, int sizeDp, String... paths) {
        View v = new View(ctx);
        v.setBackground(new SvgDrawable(paths, color, dp(ctx, sizeDp), 1.7f));
        return v;
    }

    static Drawable bellDrawable(Context ctx, int color, int sizeDp) {
        return new SvgDrawable(new String[]{SVG_BELL, SVG_BELL_CLAPPER}, color, dp(ctx, sizeDp), 1.7f);
    }

    /** يرسم مسار SVG داخل مربع 24×24 ويكبّره لحجم العرض. */
    static final class SvgDrawable extends Drawable {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final float sizePx, strokeUnits;

        SvgDrawable(String[] d, int color, int sizePx, float strokeUnits) {
            this.sizePx = sizePx;
            this.strokeUnits = strokeUnits;
            for (String s : d) SvgPath.build(s, new AndroidSink(path));
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(color);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override public void draw(Canvas c) {
            RectF b = new RectF(getBounds());
            float s = Math.min(b.width(), b.height()) / 24f;
            paint.setStrokeWidth(strokeUnits * s);
            int save = c.save();
            c.translate(b.left, b.top);
            c.scale(s, s);
            c.drawPath(path, paint);
            c.restoreToCount(save);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }

        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }

        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** مستقبل المسار على android.graphics.Path (زوايا القوس زي SVG: موجبة = مع عقارب الساعة). */
    static final class AndroidSink implements SvgPath.Sink {
        private final Path p;

        AndroidSink(Path p) { this.p = p; }

        @Override public void moveTo(float x, float y) { p.moveTo(x, y); }

        @Override public void lineTo(float x, float y) { p.lineTo(x, y); }

        @Override public void cubicTo(float a, float b, float c, float d, float e, float f) {
            p.cubicTo(a, b, c, d, e, f);
        }

        @Override public void quadTo(float a, float b, float c, float d) { p.quadTo(a, b, c, d); }

        @Override public void arcTo(float cx, float cy, float rx, float ry, float startDeg, float sweepDeg) {
            p.arcTo(new RectF(cx - rx, cy - ry, cx + rx, cy + ry), startDeg, sweepDeg, false);
        }

        @Override public void close() { p.close(); }
    }

    /** قارئ مسار SVG صغير: M m L l H h V v C c S s Q q T t A a Z z. */
    static final class SvgPath {

        interface Sink {
            void moveTo(float x, float y);
            void lineTo(float x, float y);
            void cubicTo(float x1, float y1, float x2, float y2, float x3, float y3);
            void quadTo(float x1, float y1, float x2, float y2);
            void arcTo(float cx, float cy, float rx, float ry, float startDeg, float sweepDeg);
            void close();
        }

        static void build(String d, Sink s) {
            int i = 0, n = d.length();
            char cmd = 0;
            float cx = 0, cy = 0, sx = 0, sy = 0;
            float lastCtrlX = 0, lastCtrlY = 0;
            while (i < n) {
                char c = d.charAt(i);
                if (c == ' ' || c == ',' || c == '\n' || c == '\t' || c == '\r') { i++; continue; }
                if (Character.isLetter(c)) { cmd = c; i++; }
                boolean rel = Character.isLowerCase(cmd);
                char u = Character.toUpperCase(cmd);
                if (u == 'Z') { s.close(); cx = sx; cy = sy; cmd = 0; continue; }
                int need;
                switch (u) {
                    case 'M': case 'L': case 'T': need = 2; break;
                    case 'H': case 'V': need = 1; break;
                    case 'C': need = 6; break;
                    case 'S': case 'Q': need = 4; break;
                    case 'A': need = 7; break;
                    default: return;
                }
                float[] v = new float[need];
                for (int k = 0; k < need; k++) { int[] pos = new int[1]; v[k] = num(d, i, pos); i = pos[0]; }
                switch (u) {
                    case 'M': {
                        float x = rel ? cx + v[0] : v[0], y = rel ? cy + v[1] : v[1];
                        s.moveTo(x, y); cx = sx = x; cy = sy = y;
                        cmd = rel ? 'l' : 'L';
                        break;
                    }
                    case 'L': {
                        float x = rel ? cx + v[0] : v[0], y = rel ? cy + v[1] : v[1];
                        s.lineTo(x, y); cx = x; cy = y;
                        break;
                    }
                    case 'H': { float x = rel ? cx + v[0] : v[0]; s.lineTo(x, cy); cx = x; break; }
                    case 'V': { float y = rel ? cy + v[0] : v[0]; s.lineTo(cx, y); cy = y; break; }
                    case 'C': {
                        float x1 = rel ? cx + v[0] : v[0], y1 = rel ? cy + v[1] : v[1];
                        float x2 = rel ? cx + v[2] : v[2], y2 = rel ? cy + v[3] : v[3];
                        float x3 = rel ? cx + v[4] : v[4], y3 = rel ? cy + v[5] : v[5];
                        s.cubicTo(x1, y1, x2, y2, x3, y3);
                        lastCtrlX = x2; lastCtrlY = y2; cx = x3; cy = y3;
                        break;
                    }
                    case 'S': {
                        float x1 = 2 * cx - lastCtrlX, y1 = 2 * cy - lastCtrlY;
                        float x2 = rel ? cx + v[0] : v[0], y2 = rel ? cy + v[1] : v[1];
                        float x3 = rel ? cx + v[2] : v[2], y3 = rel ? cy + v[3] : v[3];
                        s.cubicTo(x1, y1, x2, y2, x3, y3);
                        lastCtrlX = x2; lastCtrlY = y2; cx = x3; cy = y3;
                        break;
                    }
                    case 'Q': {
                        float x1 = rel ? cx + v[0] : v[0], y1 = rel ? cy + v[1] : v[1];
                        float x2 = rel ? cx + v[2] : v[2], y2 = rel ? cy + v[3] : v[3];
                        s.quadTo(x1, y1, x2, y2);
                        lastCtrlX = x1; lastCtrlY = y1; cx = x2; cy = y2;
                        break;
                    }
                    case 'T': {
                        float x1 = 2 * cx - lastCtrlX, y1 = 2 * cy - lastCtrlY;
                        float x2 = rel ? cx + v[0] : v[0], y2 = rel ? cy + v[1] : v[1];
                        s.quadTo(x1, y1, x2, y2);
                        lastCtrlX = x1; lastCtrlY = y1; cx = x2; cy = y2;
                        break;
                    }
                    case 'A': {
                        float rx = v[0], ry = v[1], rot = v[2];
                        boolean large = v[3] != 0, sweep = v[4] != 0;
                        float x = rel ? cx + v[5] : v[5], y = rel ? cy + v[6] : v[6];
                        arc(s, cx, cy, rx, ry, rot, large, sweep, x, y);
                        cx = x; cy = y;
                        break;
                    }
                }
            }
        }

        static float num(String d, int i, int[] out) {
            int n = d.length();
            while (i < n && (d.charAt(i) == ' ' || d.charAt(i) == ',')) i++;
            int st = i;
            if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
            while (i < n && Character.isDigit(d.charAt(i))) i++;
            if (i < n && d.charAt(i) == '.') { i++; while (i < n && Character.isDigit(d.charAt(i))) i++; }
            if (i < n && (d.charAt(i) == 'e' || d.charAt(i) == 'E')) {
                i++;
                if (i < n && (d.charAt(i) == '-' || d.charAt(i) == '+')) i++;
                while (i < n && Character.isDigit(d.charAt(i))) i++;
            }
            out[0] = i;
            try {
                return Float.parseFloat(d.substring(st, i));
            } catch (NumberFormatException e) {
                return 0f;
            }
        }

        /** تحويل قوس SVG (نقطتين + نصف قطر) لمركز وزوايا، زي مواصفة SVG. */
        static void arc(Sink s, float x0, float y0, float rx, float ry, float phiDeg,
                        boolean large, boolean sweep, float x, float y) {
            rx = Math.abs(rx); ry = Math.abs(ry);
            if (rx == 0 || ry == 0 || (x0 == x && y0 == y)) { s.lineTo(x, y); return; }
            double phi = Math.toRadians(phiDeg);
            double cos = Math.cos(phi), sin = Math.sin(phi);
            double dx2 = (x0 - x) / 2.0, dy2 = (y0 - y) / 2.0;
            double x1p = cos * dx2 + sin * dy2;
            double y1p = -sin * dx2 + cos * dy2;
            double lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
            if (lambda > 1) { double k = Math.sqrt(lambda); rx *= k; ry *= k; }
            double sign = (large != sweep) ? 1 : -1;
            double numer = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
            double denom = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
            double co = denom == 0 ? 0 : sign * Math.sqrt(Math.max(0, numer / denom));
            double cxp = co * (rx * y1p / ry);
            double cyp = co * (-ry * x1p / rx);
            double ccx = cos * cxp - sin * cyp + (x0 + x) / 2.0;
            double ccy = sin * cxp + cos * cyp + (y0 + y) / 2.0;
            double t1 = angle(1, 0, (x1p - cxp) / rx, (y1p - cyp) / ry);
            double t2 = angle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry);
            if (!sweep && t2 > 0) t2 -= 2 * Math.PI;
            if (sweep && t2 < 0) t2 += 2 * Math.PI;
            if (phiDeg == 0) {
                s.arcTo((float) ccx, (float) ccy, (float) rx, (float) ry,
                        (float) Math.toDegrees(t1), (float) Math.toDegrees(t2));
            } else {
                int steps = Math.max(8, (int) (Math.abs(Math.toDegrees(t2)) / 2));
                for (int k = 0; k <= steps; k++) {
                    double t = t1 + t2 * k / steps;
                    double px = cos * rx * Math.cos(t) - sin * ry * Math.sin(t) + ccx;
                    double py = sin * rx * Math.cos(t) + cos * ry * Math.sin(t) + ccy;
                    s.lineTo((float) px, (float) py);
                }
            }
        }

        static double angle(double ux, double uy, double vx, double vy) {
            double d = (ux * vx + uy * vy) / (Math.sqrt(ux * ux + uy * uy) * Math.sqrt(vx * vx + vy * vy));
            d = Math.max(-1, Math.min(1, d));
            double a = Math.acos(d);
            return (ux * vy - uy * vx < 0) ? -a : a;
        }
    }

    /* =====================================================================================
     *  7) الإشعارات الحقيقية — نفس اللي الصفحة بتعمله في notifItems() و checkNotifications()
     *     و notifCatchUp() و debtMark(). عشان زرار الجرس في الشريط يبقى رقمه حقيقي.
     * ===================================================================================== */

    static final class Alert {
        final String key, title, body, route, patientId;
        final boolean alertIcon;
        final long at;

        Alert(String key, String title, String body, String route, String patientId, boolean alertIcon, long at) {
            this.key = key;
            this.title = title;
            this.body = body;
            this.route = route;
            this.patientId = patientId == null ? "" : patientId;
            this.alertIcon = alertIcon;
            this.at = at;
        }
    }

    /** مكان تسجيل اللي اتبعت (الصفحة: db.settings.notifSent). */
    public interface SentLog {
        boolean wasSent(String key);

        void markSent(String key, long atMs);

        void prune(int keep);
    }

    /** الافتراضي: SharedPreferences — بدّلها بمخزن settings بتاع التطبيق لو عايز. */
    public static final class SharedPrefsLog implements SentLog {
        private final SharedPreferences sp;

        public SharedPrefsLog(Context ctx) {
            sp = ctx.getApplicationContext().getSharedPreferences("clinic_notif_sent", Context.MODE_PRIVATE);
        }

        @Override public boolean wasSent(String key) { return sp.contains(key); }

        @Override public void markSent(String key, long atMs) { sp.edit().putLong(key, atMs).apply(); }

        @Override public void prune(int keep) {
            Map<String, ?> all = sp.getAll();
            if (all.size() <= keep) return;
            List<Map.Entry<String, ?>> list = new ArrayList<Map.Entry<String, ?>>(all.entrySet());
            java.util.Collections.sort(list, new java.util.Comparator<Map.Entry<String, ?>>() {
                @Override public int compare(Map.Entry<String, ?> a, Map.Entry<String, ?> b) {
                    long x = a.getValue() instanceof Long ? (Long) a.getValue() : 0L;
                    long y = b.getValue() instanceof Long ? (Long) b.getValue() : 0L;
                    return x < y ? -1 : (x > y ? 1 : 0);
                }
            });
            SharedPreferences.Editor ed = sp.edit();
            for (int i = 0; i < list.size() - keep; i++) ed.remove(list.get(i).getKey());
            ed.apply();
        }
    }

    public static final class Alerts {

        public static final String CHANNEL_ID = "clinic-alerts";
        public static final String CHANNEL_NAME = "تنبيهات العيادة";
        public static final String ACTION_TICK = "clinic.alerts.TICK";
        static final String PREFS = "clinic_notif_state";

        /** لازم التطبيق يظبطها في Application.onCreate() عشان الـReceiver يلاقي البيانات. */
        public static volatile Factory factory;
        private static int smallIcon = android.R.drawable.ic_dialog_info;
        private static int tickHour = 21; // «9 بالليل» — الوقت الوحيد اللي الصفحة بتسميه

        public interface Factory {
            Data data();

            SentLog log();
        }

        private Alerts() {}

        public static void setSmallIcon(int res) { smallIcon = res; }

        /** أيقونة كبيرة ملوّنة جوه الإشعار نفسه (السنّة الذهبي على أسود). */
        public static int largeIcon = 0;

        public static void ensureChannel(Context ctx) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription(CHANNEL_NAME);
            ch.enableVibration(true);
            nm.createNotificationChannel(ch);
        }

        /** علامات التنبيه للديون: 7 ثم 15 ثم 30 وبعد كده كل 15 يوم. */
        public static int debtMark(int days) {
            int d = Math.max(0, days);
            if (d < 7) return 0;
            if (d < 15) return 7;
            if (d < 30) return 15;
            return 30 + 15 * ((d - 30) / 15);
        }

        /** كل الإشعارات اللي وقتها جه من غير ما تتكرر (نفس notifItems). */
        public static List<Alert> dueItems(Data d, long nowMs) {
            List<Alert> out = new ArrayList<Alert>();
            Calendar now = Calendar.getInstance();
            now.setTimeInMillis(nowMs);
            int dow = now.get(Calendar.DAY_OF_WEEK);
            boolean suppliesDay = dow == Calendar.WEDNESDAY || dow == Calendar.SATURDAY;
            if (suppliesDay) {
                Calendar nine = Calendar.getInstance();
                nine.setTimeInMillis(nowMs);
                nine.set(Calendar.HOUR_OF_DAY, 21);
                nine.set(Calendar.MINUTE, 0);
                nine.set(Calendar.SECOND, 0);
                nine.set(Calendar.MILLISECOND, 0);
                if (nowMs >= nine.getTimeInMillis()) {
                    List<Supply> need = d.suppliesToOrder();
                    StringBuilder names = new StringBuilder();
                    int shown = Math.min(4, need.size());
                    for (int i = 0; i < shown; i++) {
                        if (i > 0) names.append("، ");
                        names.append(need.get(i).name);
                    }
                    String body = need.size() > 0
                            ? need.size() + " صنف ناقص: " + names
                              + (need.size() > 4 ? " وكمان " + (need.size() - 4) + " تاني" : "")
                            : "افتح المستلزمات وحدد الناقص عشان يتبعت للاستور";
                    out.add(new Alert("sup-" + todayISO(nowMs), "النهاردة يوم المستلزمات", body,
                            "supplies", "", true, nowMs));
                }
            }
            if (d.canSeeAccounts()) {
                for (Overdue o : d.overdue()) {
                    int mark = debtMark(o.days);
                    if (mark == 0) continue;
                    out.add(new Alert("debt-" + o.patientId + "-" + mark + "-" + o.lastActivityISO,
                            "تذكير مديونية · " + o.name,
                            "عليه " + plainMoney(o.balance) + " ج.م · متأخر " + o.days + " يوم",
                            "patient", o.patientId, true, nowMs));
                }
            }
            return out;
        }

        /** اللي الصفحة بتعمله أول ما التطبيق يتفتح (checkNotifications). */
        public static Alert overdueToday(Data d, long nowMs) {
            if (!d.canSeeAccounts()) return null;
            List<Overdue> over = d.overdue();
            if (over.isEmpty()) return null;
            double total = 0;
            for (Overdue o : over) total += o.balance;
            int win = d.overdueDays() > 0 ? d.overdueDays() : 7;
            return new Alert("overdue-" + todayISO(nowMs), "مديونيات متأخرة — " + d.clinicName(),
                    over.size() + " مريض عليهم مديونية عدّت " + win + " يوم. الإجمالي "
                            + Math.round(total) + " ج.م",
                    "accounts", "", true, nowMs);
        }

        /** تقرير اليوم — الصفحة بتجيبه من السكربت؛ هنا بنحسبه من أرقام النهاردة. */
        public static Alert dailySummary(Data d, long nowMs) {
            Today t = d.today();
            if (t == null) return null;
            return new Alert("day-" + todayISO(nowMs), "تقرير اليوم",
                    "محصّل النهاردة " + plainMoney(t.collected) + " ج.م · حجوزات النهاردة "
                            + t.bookings + " · مستنيين الدكتور " + t.waiting,
                    "dashboard", "", false, nowMs);
        }

        static int smallIconFor() { return smallIcon; }

        /** إشعار حدث جديد (حجز / دفعة) — بيطلع لحظة الحدث نفسه. */
        public static void postEvent(Context ctx, String title, String body, String patientId) {
            post(ctx, new Alert("ev-" + System.currentTimeMillis(), title, body,
                    "patient", patientId == null ? "" : patientId, true, System.currentTimeMillis()));
        }

        public static Alert test() {
            long now = System.currentTimeMillis();
            return new Alert("test-" + now, "إشعار تجريبي",
                    "لو شفت ده على شاشة الموبايل يبقى الإشعارات شغالة تمام", "settings", "", true, now);
        }

        public static boolean post(Context ctx, Alert a) {
            if (a == null) return false;
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null || !nm.areNotificationsEnabled()) return false;
            ensureChannel(ctx);
            try {
                Notification.Builder b = new Notification.Builder(ctx, CHANNEL_ID)
                        .setSmallIcon(smallIcon)
                        .setContentTitle(a.title)
                        .setContentText(a.body)
                        .setStyle(new Notification.BigTextStyle().bigText(a.body))
                        .setAutoCancel(true)
                        .setOnlyAlertOnce(true)
                        .setWhen(a.at)
                        .setShowWhen(true);
                if (largeIcon != 0) {
                    try {
                        b.setLargeIcon(android.graphics.BitmapFactory.decodeResource(ctx.getResources(), largeIcon));
                    } catch (Exception ignore) { }
                }
                // مقصود: intent صريح للشل عشان الإضافات توصل، وSINGLE_TOP عشان onNewIntent
                Intent open = new Intent(ctx, MainActivity.class);
                open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                        | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                if (open != null) {
                    open.putExtra("route", a.route);
                    if (a.patientId.length() > 0) open.putExtra("id", a.patientId);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                    if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
                    b.setContentIntent(PendingIntent.getActivity(ctx, idFor(a.key), open, flags));
                }
                nm.notify(idFor(a.key), b.build());
            } catch (Exception e) {
                return false;
            }
            prefs(ctx).edit().putLong("last_at", a.at).putString("last_title", a.title).apply();
            return true;
        }

        /** اللي وقته فات واتفتح التطبيق: بيتبعت مرة واحدة وبعدها بيتسجل. */
        public static int catchUp(Context ctx, Data d, SentLog log) {
            if (d == null || !d.notificationsOn()) return 0;
            int n = 0;
            long now = System.currentTimeMillis();
            List<Alert> items = dueItems(d, now);
            for (Alert a : items) {
                if (log.wasSent(a.key)) continue;
                if (post(ctx, a)) {
                    log.markSent(a.key, now);
                    n++;
                }
            }
            log.prune(200);
            return n;
        }

        /** الموافقة خلصت: شغّل التنبيهات + المنبّه اليومي + ابعت اللي فات. */
        public static int enable(Context ctx, Data d, SentLog log) {
            d.setNotificationsOn(true);
            ensureChannel(ctx);
            schedule(ctx);
            return catchUp(ctx, d, log);
        }

        public static void schedule(Context ctx) {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = tickIntent(ctx);
            Calendar next = Calendar.getInstance();
            next.set(Calendar.HOUR_OF_DAY, tickHour);
            next.set(Calendar.MINUTE, 0);
            next.set(Calendar.SECOND, 0);
            next.set(Calendar.MILLISECOND, 0);
            if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_YEAR, 1);
            am.setInexactRepeating(AlarmManager.RTC_WAKEUP, next.getTimeInMillis(),
                    AlarmManager.INTERVAL_DAY, pi);
            prefs(ctx).edit().putBoolean("scheduled", true).apply();
        }

        public static void cancel(Context ctx) {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am != null) am.cancel(tickIntent(ctx));
            prefs(ctx).edit().putBoolean("scheduled", false).apply();
        }

        /**
         * هل إشعارات التطبيق شغالة فعلًا على الجهاز دلوقتي؟
         * بيتقرأ من حالة النظام الحقيقية كل مرة — مش من علامة محفوظة.
         */
        public static boolean granted(Context ctx) {
            if (ctx == null) return false;
            try {
                if (Build.VERSION.SDK_INT >= 33
                        && ctx.checkSelfPermission("android.permission.POST_NOTIFICATIONS")
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    return false;
                }
                NotificationManager nm =
                        (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                return nm != null && nm.areNotificationsEnabled();
            } catch (Throwable t) {
                return false;
            }
        }

        /** اتسمح مرة على الجهاز ده؟ — بعد كده الكارت مايرجعش تاني. */
        public static boolean everGranted(Context ctx) {
            return ctx != null && ctx.getSharedPreferences("clinic", Context.MODE_PRIVATE)
                    .getBoolean("notifEverGranted", false);
        }

        public static void markEverGranted(Context ctx) {
            if (ctx == null) return;
            ctx.getSharedPreferences("clinic", Context.MODE_PRIVATE)
                    .edit().putBoolean("notifEverGranted", true).apply();
        }

        /** «خدمة الخلفية» في الكارت: المنبّه اليومي متظبط ولا لأ (علامة محفوظة + فحص حقيقي). */
        public static boolean isScheduled(Context ctx) {
            if (prefs(ctx).getBoolean("scheduled", false)) return true;
            try {
                Intent i = new Intent(ctx, Receiver.class).setAction(ACTION_TICK);
                int flags = PendingIntent.FLAG_NO_CREATE;
                if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
                return PendingIntent.getBroadcast(ctx, 0, i, flags) != null;
            } catch (Throwable t) {
                return false;
            }
        }

        static PendingIntent tickIntent(Context ctx) {
            Intent i = new Intent(ctx, Receiver.class).setAction(ACTION_TICK);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            return PendingIntent.getBroadcast(ctx, 0, i, flags);
        }

        static int idFor(String key) { return Math.abs(key.hashCode() % 100000); }

        static SharedPreferences prefs(Context ctx) {
            return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        }

        /** عنوان آخر إشعار وصله الجهاز — Data.lastNotificationTitle() بيرجّعه. */
        public static String lastPostedTitle(Context ctx) {
            return prefs(ctx).getString("last_title", "");
        }

        /** وقت آخر إشعار وصله الجهاز — Data.lastNotificationAt() بيرجّعه. */
        public static long lastPostedAt(Context ctx) {
            return prefs(ctx).getLong("last_at", 0L);
        }

        /** بيتنده من المنبّه اليومي. */
        public static final class Receiver extends BroadcastReceiver {
            @Override public void onReceive(Context context, Intent intent) {
                Factory f = factory;
                if (f == null) return;
                Data d = f.data();
                if (d == null || !d.notificationsOn()) return;
                SentLog log = f.log();
                ensureChannel(context);
                catchUp(context, d, log);
                Alert day = dailySummary(d, System.currentTimeMillis());
                if (day != null && !log.wasSent(day.key) && post(context, day)) {
                    log.markSent(day.key, day.at);
                }
            }
        }
    }

    /* =====================================================================================
     *  8) تنسيق زي الصفحة: 22/12 9:05 م · 25,750 · 22/12/2026
     * ===================================================================================== */

    static String fmtStamp(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        String d = String.format(Locale.US, "%02d/%02d", c.get(Calendar.DAY_OF_MONTH), c.get(Calendar.MONTH) + 1);
        int h = c.get(Calendar.HOUR_OF_DAY);
        int h12 = h % 12 == 0 ? 12 : h % 12;
        String t = String.format(Locale.US, "%d:%02d", h12, c.get(Calendar.MINUTE));
        return d + " " + t + " " + (h < 12 ? "ص" : "م");
    }

    static String todayISO(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return String.format(Locale.US, "%04d-%02d-%02d", c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** plainMoney: رقم صحيح بفواصل إنجليزي (25,750). */
    static String plainMoney(double v) {
        long n = Math.round(v);
        return String.format(Locale.US, "%,d", n);
    }

}
