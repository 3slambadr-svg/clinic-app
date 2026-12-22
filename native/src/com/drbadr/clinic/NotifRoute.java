package com.drbadr.clinic;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * تاب الإشعارات: شاشة الصفحة نفسها + ربطها بإشعارات الجهاز والمنبّه اليومي.
 */
public class NotifRoute extends Tab {

    static final String PREFS = "clinic_notif";
    static final String K_ON = "notif_on";
    static final int REQ = 7711;

    private final Activity a;
    private View root;

    public NotifRoute(MainActivity host) {
        super(host);
        a = host;
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean(K_ON, false);
    }

    static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** بيتنادى من onCreate عشان المنبّه اليومي يلاقي البيانات */
    public static void install(final MainActivity host) {
        // أيقونة شريط الإشعارات = أيقونة التطبيق نفسها (سنّة بيضا)، مش الجرس.
        // أندرويد بياخد الشفافية بس، فالصورة الملوّنة بتطلع سنّة بيضا زي المطلوب.
        NotificationsTab.Alerts.setSmallIcon(R.drawable.ic_stat_tooth);
        NotificationsTab.Alerts.largeIcon = R.drawable.logo_tile;
        NotificationsTab.Alerts.factory = new NotificationsTab.Alerts.Factory() {
            @Override public NotificationsTab.Data data() { return dataOf(host); }
            @Override public NotificationsTab.SentLog log() { return new NotificationsTab.SharedPrefsLog(host); }
        };
        NotificationsTab.Alerts.ensureChannel(host);
        if (on(host)) NotificationsTab.Alerts.schedule(host);
    }

    static int overdueDays() {
        Object s = Store.clinic.get("settings");
        if (s instanceof Map) {
            double d = U.n((Map<String, Object>) s, "overdueDays");
            if (d > 0) return (int) d;
        }
        return 7;
    }

    static boolean inFollowup(String pid) {
        for (Map<String, Object> f : Store.get("followups")) {
            if (pid.equals(U.s(f, "patientId")) && !U.b(f, "done") && !U.b(f, "cancelled")) return true;
        }
        return false;
    }

    static List<NotificationsTab.Overdue> overdueList() {
        List<NotificationsTab.Overdue> out = new ArrayList<>();
        int win = overdueDays();
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = U.s(p, "id");
            double b = Store.balance(pid);
            if (b <= 0.001 || inFollowup(pid)) continue;
            int days = HomeData.lastActivityDaysAgo(pid);
            if (days < win) continue;
            out.add(new NotificationsTab.Overdue(pid, U.s(p, "name"), b, days, lastActivity(pid)));
        }
        return out;
    }

    static String lastActivity(String pid) {
        String last = "";
        for (Map<String, Object> v : Store.visitsOf(pid)) {
            String d = U.s(v, "date");
            if (d.compareTo(last) > 0) last = d;
        }
        for (Map<String, Object> p : Store.paymentsOf(pid)) {
            String d = U.s(p, "date");
            if (d.compareTo(last) > 0) last = d;
        }
        return last;
    }

    static NotificationsTab.Data dataOf(final MainActivity host) {
        return new NotificationsTab.Data() {
            @Override public boolean notificationsOn() { return on(host); }

            @Override public int permissionState() {
                boolean granted = true;
                if (Build.VERSION.SDK_INT >= 33) {
                    granted = host.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            == PackageManager.PERMISSION_GRANTED;
                }
                if (granted) {
                    android.app.NotificationManager nm =
                            (android.app.NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null && !nm.areNotificationsEnabled()) return NotificationsTab.PERM_DENIED;
                    return NotificationsTab.PERM_GRANTED;
                }
                return prefs(host).getBoolean("asked", false)
                        ? NotificationsTab.PERM_DENIED : NotificationsTab.PERM_NOT_ASKED;
            }

            @Override public boolean alertsRegistered() { return NotificationsTab.Alerts.isScheduled(host); }
            @Override public boolean backgroundServiceOn() { return NotificationsTab.Alerts.isScheduled(host); }
            @Override public long lastNotificationAt() { return NotificationsTab.Alerts.lastPostedAt(host); }
            @Override public String lastNotificationTitle() { return NotificationsTab.Alerts.lastPostedTitle(host); }
            @Override public long lastSyncAt() { return Store.lastSync; }
            @Override public int overdueDays() { return NotifRoute.overdueDays(); }
            @Override public boolean canSeeAccounts() { return Store.can("accounts"); }
            @Override public String clinicName() { return U.s(Store.clinic, "name"); }
            @Override public List<NotificationsTab.Overdue> overdue() { return overdueList(); }

            @Override public List<NotificationsTab.Supply> suppliesToOrder() {
                List<NotificationsTab.Supply> out = new ArrayList<>();
                for (Map<String, Object> s : Store.get("supplies")) {
                    if ("need".equals(U.s(s, "status"))) {
                        out.add(new NotificationsTab.Supply(U.s(s, "name"), (int) U.n(s, "qty")));
                    }
                }
                return out;
            }

            @Override public NotificationsTab.Today today() {
                String today = U.todayISO();
                int waiting = 0, bookings = 0;
                for (Map<String, Object> b : Store.bookingsOn(today)) {
                    bookings++;
                    String st = U.s(b, "status");
                    if ("arrived".equals(st) || "inchair".equals(st)) waiting++;
                }
                int pays = 0;
                for (Map<String, Object> pm : Store.get("payments")) {
                    if (today.equals(U.s(pm, "date"))) pays++;
                }
                return new NotificationsTab.Today(Store.paidOn(today), pays, bookings, waiting);
            }

            @Override public boolean dark() { return Skin.dark; }

            @Override public void setNotificationsOn(boolean on) {
                prefs(host).edit().putBoolean(K_ON, on).apply();
            }

            @Override public void setLastSyncAt(long atMs) {
                // المزامنة بقت من التوب بار؛ الرقم اللي بنقراه هو Store.lastSync
            }
        };
    }

    /** الهوست بيتعمل مرة واحدة — كل الأزرار بتقراه، حتى بعد إعادة الرسم. */
    private NotificationsTab.Host uiHost() {
        return new NotificationsTab.Host() {
            @Override public void requestNotificationPermission() {
                if (Build.VERSION.SDK_INT >= 33) {
                    prefs(a).edit().putBoolean("asked", true).apply();
                    a.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ);
                } else {
                    enable();
                }
            }

            @Override public void testNotification() {
                NotificationsTab.Alerts.post(a, NotificationsTab.Alerts.test());
                U.toast(a, "اتبعت إشعار تجربة");
            }

            @Override public void syncNow() {
                Store.refresh(new Runnable() {
                    @Override public void run() { update(); }
                });
                U.toast(a, "بيزامن…");
            }

            @Override public void refreshState() { update(); }

            @Override public void toast(String msg) { U.toast(a, msg); }
        };
    }

    @Override
    public View build() {
        if (root != null) return root;
        root = NotificationsTab.render(a, dataOf(host), uiHost());
        return root;
    }

    /** بعد ما المستخدم يوافق على إذن الإشعارات */
    public void enable() {
        prefs(a).edit().putBoolean("asked", true).apply();
        NotificationsTab.Alerts.enable(a, dataOf(host), new NotificationsTab.SharedPrefsLog(a));
        U.toast(a, "الإشعارات اتفعّلت");
        update();
    }

    @Override
    public void update() {
        if (root == null) { build(); return; }
        View fresh = NotificationsTab.render(a, dataOf(host), uiHost());
        root = fresh;
        host.showTabContent(fresh);
    }
}
