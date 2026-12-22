package com.drbadr.clinic;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** الإشعارات (#/notifications) — نفس كارت صفحة الويب: الإذن، واللي بيوصلك، وآخر الإشعارات. */
public class NotificationsTab extends Tab {

    private final MainActivity host;
    View root;
    LinearLayout col;

    public NotificationsTab(MainActivity h) {
        super(h);
        host = h;
    }

    @Override public View build() {
        if (root != null) return root;
        ScrollView sc = new ScrollView(host);
        sc.setFillViewport(true);
        col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Skin.BG);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = U.dp(host, 12);
        col.setPadding(pad, U.dp(host, 12), pad, U.dp(host, 24));
        sc.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root = sc;
        return root;
    }

    @Override public void update() {
        if (col == null) return;
        col.removeAllViews();

        LinearLayout head = Skin.row(host);
        head.addView(Skin.pageTitle(host, "الإشعارات"));
        col.addView(head);

        LinearLayout card = Skin.card(host);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = U.dp(host, 12);
        col.addView(card, clp);

        card.addView(Skin.text(host, "إشعارات الجهاز ده", 16, Skin.TEXT, true));
        TextView p = Skin.text(host, "الإشعارات بتوصلك لوحدها: مواعيد اتحولت لوحدها، يوم المستلزمات (الأربع والسبت 9 بالليل)، تذكير الديون، وتقارير اليوم والأسبوع والشهر والسنة.",
                12.5f, Skin.MUTED, false);
        p.setPadding(0, U.dp(host, 6), 0, 0);
        card.addView(p);

        TextView state = Skin.text(host, notifState(), 12.5f, Skin.TEXT, true);
        state.setPadding(0, U.dp(host, 8), 0, 0);
        card.addView(state);

        TextView allow = Skin.button(host, "اسمح بالإشعارات", Skin.BTN_PRIMARY);
        allow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (android.os.Build.VERSION.SDK_INT >= 33) {
                    host.requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 41);
                } else {
                    U.toast(host, "الإشعارات مفتوحة من إعدادات الجهاز");
                }
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = U.dp(host, 10);
        alp.gravity = Gravity.START;
        card.addView(allow, alp);

        LinearLayout list = Skin.card(host);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = U.dp(host, 12);
        col.addView(list, llp);
        list.addView(Skin.text(host, "آخر الإشعارات", 16, Skin.TEXT, true));
        TextView empty = Skin.text(host, "مفيش إشعارات لسه. اللي هيوصل هيتسجل هنا.", 12.5f, Skin.MUTED, false);
        empty.setPadding(0, U.dp(host, 8), 0, 0);
        list.addView(empty);
    }

    String notifState() {
        try {
            android.app.NotificationManager nm = (android.app.NotificationManager)
                    host.getSystemService(android.content.Context.NOTIFICATION_SERVICE);
            boolean on = nm != null && nm.areNotificationsEnabled();
            return on ? "الإشعارات مسموحة على الجهاز ده ✅" : "الإشعارات مقفولة على الجهاز ده ⛔";
        } catch (Throwable t) {
            return "";
        }
    }
}
