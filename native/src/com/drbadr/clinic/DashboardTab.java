package com.drbadr.clinic;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * الرئيسية (#/dashboard) — نفس ترتيب صفحة الويب من فوق لتحت:
 * كارت الإشعارات، البانر، أربع بلكاتات، بلكة المتابعات الذهبية، اختصارات،
 * طابور النهاردة، متابعات قريبة (النهارده / بكره)، ومديونيات متأخرة.
 */
public class DashboardTab extends Tab {

    private final MainActivity host;
    View root;
    LinearLayout col;

    public DashboardTab(MainActivity h) {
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
        col.setFocusableInTouchMode(true);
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

        String today = U.todayISO();
        List<Map<String, Object>> todayBookings = Store.bookingsOn(today);
        int waiting = 0, done = 0;
        for (Map<String, Object> b : todayBookings) {
            String st = U.s(b, "status");
            if ("arrived".equals(st) || "inchair".equals(st)) waiting++;
            if ("done".equals(st)) done++;
        }
        double collected = Store.paidOn(today);

        // الحسابات: المديونيات والمتأخرين (للمدير بس زي الويب)
        double debts = 0; int debtors = 0;
        Map<String, Double> bal = new LinkedHashMap<>();
        if (Store.can("accounts")) {
            for (Map<String, Object> p : Store.get("patients")) {
                String pid = U.s(p, "id");
                double b = Store.balance(pid);
                bal.put(pid, b);
                if (b > 0.001) { debts += b; debtors++; }
            }
        }

        // المتابعات
        List<Map<String, Object>> fuToday = new ArrayList<>(), fuTomorrow = new ArrayList<>();
        String tomorrow = U.addDays(today, 1);
        double fuDebts = 0; int fuCount = 0;
        for (Map<String, Object> f : Store.get("followups")) {
            String d = U.s(f, "date");
            if (d.isEmpty()) continue;
            fuCount++;
            if (d.compareTo(today) < 0 || d.equals(today)) fuToday.add(f);
            else if (d.equals(tomorrow)) fuTomorrow.add(f);
            Double b = bal.get(U.s(f, "patientId"));
            if (b != null && b > 0.001) fuDebts += b;
        }

        // 1) كارت تفعيل الإشعارات
        col.addView(notifCard());

        // 2) البانر
        col.addView(hero(), cardLp(10));

        // 3) أربع بلكاتات (2×2 على الموبايل)
        LinearLayout row1 = Skin.row(host);
        LinearLayout row2 = Skin.row(host);
        row1.addView(statTile("حجوزات النهاردة", String.valueOf(todayBookings.size()), done + " خلصوا", Skin.SURFACE, new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_BOOKINGS); }
        }), halfLp(0, 4));
        row1.addView(statTile("مستنيين الدكتور", String.valueOf(waiting), waiting + " في الانتظار", Skin.SURFACE, new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_BOOKINGS); }
        }), halfLp(4, 0));
        row2.addView(statTile("محصّل النهاردة", Store.can("accounts") ? U.money(collected) : "—",
                Store.can("accounts") ? Store.paymentsOf(today).size() + " دفعة" : "", Skin.OK_WEAK, new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_ACCOUNTS); }
                }), halfLp(0, 4));
        row2.addView(statTile("إجمالي المديونيات", Store.can("accounts") ? U.money(debts) : "—",
                Store.can("accounts") ? debtors + " مريض عليهم فلوس" : "", Skin.DANGER_WEAK, new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_ACCOUNTS); }
                }), halfLp(4, 0));
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(host, 8);
        col.addView(row1, rlp);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = U.dp(host, 8);
        col.addView(row2, r2lp);

        // 4) بلكة المتابعات الذهبية
        if (Store.can("accounts") && fuDebts > 0.001) {
            LinearLayout gold = Skin.card(host);
            gold.setBackground(Skin.box(Skin.ACCENT_WEAK, Skin.R, host, Skin.ACCENT_LINE));
            gold.addView(Skin.text(host, "إجمالي مديونيات المتابعات", 13, Skin.TEXT, true));
            TextView v = Skin.text(host, U.money(fuDebts), 20, Skin.TEXT, true);
            v.setPadding(0, U.dp(host, 4), 0, 0);
            gold.addView(v);
            gold.addView(Skin.text(host, fuCount + " مرضى في المتابعة · بتتحسب في المديونيات أول ما تتشال متابعتهم",
                    11.5f, Skin.MUTED, false));
            gold.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { host.select(MainActivity.T_ACCOUNTS); }
            });
            col.addView(gold, cardLp(8));
        }

        // 5) اختصارات
        col.addView(shortcutsCard(), cardLp(8));

        // 6) طابور النهاردة
        col.addView(queueCard(todayBookings), cardLp(8));

        // 7) متابعات قريبة
        if (!fuToday.isEmpty() || !fuTomorrow.isEmpty()) {
            col.addView(followupsCard(fuToday, fuTomorrow), cardLp(8));
        }

        // 8) مديونيات متأخرة
        if (Store.can("accounts") && debtors > 0) {
            col.addView(overdueCard(bal), cardLp(8));
        }
    }

    // ------------------------------------------------------------ الأجزاء

    LinearLayout.LayoutParams cardLp(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(host, topDp);
        return lp;
    }

    LinearLayout.LayoutParams halfLp(int startDp, int endDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMarginStart(U.dp(host, startDp));
        lp.setMarginEnd(U.dp(host, endDp));
        return lp;
    }

    View notifCard() {
        LinearLayout c = Skin.card(host);
        c.setBackground(Skin.box(Skin.SURFACE, Skin.R, host, Skin.ACCENT));
        LinearLayout head = Skin.row(host);
        ImageView ic = new ImageView(host);
        ic.setImageResource(R.drawable.ic_bell);
        ic.setColorFilter(Skin.TEXT);
        head.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 18), U.dp(host, 18)));
        TextView t = Skin.text(host, "فعّل الإشعارات على الجهاز ده", 16, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(U.dp(host, 6));
        head.addView(t, tlp);
        c.addView(head);

        TextView p = Skin.text(host, "دوسة واحدة، وبعدها توصلك لوحدها: مواعيد اتحولت لوحدها، يوم المستلزمات، تذكير الديون، وتقارير اليوم والأسبوع والشهر والسنة.",
                12, Skin.MUTED, false);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = U.dp(host, 6);
        c.addView(p, plp);

        TextView b = Skin.button(host, "اسمح بالإشعارات", Skin.BTN_PRIMARY);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_NOTIF); }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(host, 10);
        blp.gravity = Gravity.START;
        c.addView(b, blp);
        return c;
    }

    View hero() {
        LinearLayout h = new LinearLayout(host);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = U.dp(host, 18);
        h.setPadding(pad, pad, pad, pad);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF0F766E, 0xFF0B6B63});
        g.setCornerRadius(U.dp(host, 20));
        h.setBackground(g);

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        String nm = Store.myName();
        String first = "";
        if (!nm.isEmpty()) {
            String[] parts = nm.trim().split("\\s+");
            first = parts.length > 1 ? parts[1] : parts[0];
        }
        texts.addView(Skin.text(host, first.isEmpty() ? "نهارك سعيد" : "نهارك سعيد يا " + first, 19, 0xFFFFFFFF, true));
        TextView d = Skin.text(host, longDate(U.todayISO()), 12.5f, 0xFFD7F4F0, false);
        d.setPadding(0, U.dp(host, 2), 0, 0);
        texts.addView(d);

        h.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView cta = Skin.text(host, "حجز جديد", 14, Skin.PRIMARY_DARK, true);
        cta.setBackground(Skin.box(0xFFFFFFFF, 14, host, 0));
        cta.setPadding(U.dp(host, 18), U.dp(host, 11), U.dp(host, 18), U.dp(host, 11));
        cta.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { newBooking(); }
        });
        h.addView(cta);
        return h;
    }

    void newBooking() {
        Intent i = new Intent(host, BookingFormActivity.class);
        i.putExtra("date", U.todayISO());
        host.startActivity(i);
    }

    View statTile(String label, String value, String hint, int bg, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(host);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setBackground(Skin.box(bg, Skin.R, host, Skin.LINE));
        int h = U.dp(host, 9), v = U.dp(host, 10);
        t.setPadding(h, v, h, v);
        t.addView(Skin.text(host, label, 10.5f, Skin.MUTED, false));
        TextView val = Skin.text(host, value, 16, Skin.TEXT, true);
        val.setPadding(0, U.dp(host, 2), 0, 0);
        t.addView(val);
        if (hint != null && !hint.isEmpty()) t.addView(Skin.text(host, hint, 10, Skin.MUTED, false));
        t.setOnClickListener(click);
        return t;
    }

    View shortcutsCard() {
        LinearLayout c = Skin.card(host);
        c.addView(Skin.text(host, "اختصارات", 16, Skin.TEXT, true));

        LinearLayout row = Skin.row(host);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(host, 10);

        row.addView(quickTile("حجز جديد", R.drawable.ic_bookings, new View.OnClickListener() {
            @Override public void onClick(View v) { newBooking(); }
        }), halfLp(0, 4));
        row.addView(quickTile("روشتة", R.drawable.ic_pill, new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_RX); }
        }), halfLp(4, 4));
        row.addView(quickTile("مصروف", R.drawable.ic_receipt, new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_EXPENSES); }
        }), halfLp(4, 0));
        c.addView(row, rlp);

        TextView hint = Skin.text(host, "المريض الجديد بيتضاف من «حجز جديد» (اكتب اسمه ورقمه في الخانات) أو من صفحة المرضى.",
                11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(host, 8);
        c.addView(hint, hlp);
        return c;
    }

    View quickTile(String label, int icon, View.OnClickListener click) {
        LinearLayout t = new LinearLayout(host);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setBackground(Skin.box(Skin.SURFACE, 14, host, Skin.LINE));
        int pad = U.dp(host, 12);
        t.setPadding(pad, pad, pad, pad);
        ImageView ic = new ImageView(host);
        ic.setImageResource(icon);
        ic.setColorFilter(Skin.PRIMARY_DARK);
        t.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 20), U.dp(host, 20)));
        TextView tv = Skin.text(host, label, 13, Skin.TEXT, true);
        tv.setPadding(0, U.dp(host, 4), 0, 0);
        t.addView(tv);
        t.setOnClickListener(click);
        return t;
    }

    View queueCard(List<Map<String, Object>> todayBookings) {
        LinearLayout c = Skin.card(host);
        LinearLayout head = Skin.row(host);
        head.addView(Skin.text(host, "طابور النهاردة", 16, Skin.TEXT, true));
        head.addView(Skin.spacer(host));
        TextView all = Skin.smallButton(host, "كل الحجوزات", Skin.BTN_GHOST);
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_BOOKINGS); }
        });
        head.addView(all);
        c.addView(head);

        if (todayBookings.isEmpty()) {
            LinearLayout empty = new LinearLayout(host);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, U.dp(host, 18), 0, U.dp(host, 6));
            ImageView ic = new ImageView(host);
            ic.setImageResource(R.drawable.ic_bookings);
            ic.setAlpha(0.5f);
            empty.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 34), U.dp(host, 34)));
            TextView t = Skin.text(host, "مفيش حجوزات النهاردة لسه.", 13, Skin.MUTED, false);
            t.setPadding(0, U.dp(host, 8), 0, U.dp(host, 8));
            empty.addView(t);
            TextView add = Skin.smallButton(host, "ضيف حجز", Skin.BTN_SOFT);
            add.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { newBooking(); }
            });
            empty.addView(add);
            c.addView(empty);
        } else {
            for (int i = 0; i < todayBookings.size(); i++) {
                final Map<String, Object> b = todayBookings.get(i);
                LinearLayout r = Skin.row(host);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.topMargin = U.dp(host, i == 0 ? 8 : 6);
                TextView time = Skin.text(host, U.time12(U.s(b, "time")), 13, Skin.PRIMARY_DARK, true);
                r.addView(time, new LinearLayout.LayoutParams(U.dp(host, 62), ViewGroup.LayoutParams.WRAP_CONTENT));
                TextView nm = Skin.text(host, U.s(b, "patientName"), 14, Skin.TEXT, true);
                r.addView(nm, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                r.addView(Skin.pill(host, Store.statusLabel(U.s(b, "status")), statusStyle(U.s(b, "status"))));
                r.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { PatientActivity.open(host, U.s(b, "patientId")); }
                });
                c.addView(r, lp);
            }
        }
        return c;
    }

    int statusStyle(String st) {
        if ("arrived".equals(st) || "inchair".equals(st)) return Skin.PILL_WARN;
        if ("done".equals(st)) return Skin.PILL_OK;
        if ("cancelled".equals(st)) return Skin.PILL_DANGER;
        return Skin.PILL_INFO;
    }

    View followupsCard(List<Map<String, Object>> today, List<Map<String, Object>> tomorrow) {
        LinearLayout c = Skin.card(host);
        c.addView(Skin.text(host, "متابعات قريبة (" + (today.size() + tomorrow.size()) + ")", 16, Skin.TEXT, true));

        if (!today.isEmpty()) c.addView(dayGroup("النهارده (" + today.size() + ")", today, true));
        if (!tomorrow.isEmpty()) c.addView(dayGroup("بكره (" + tomorrow.size() + ")", tomorrow, false));
        return c;
    }

    View dayGroup(String label, List<Map<String, Object>> list, boolean isToday) {
        LinearLayout g = new LinearLayout(host);
        g.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        glp.topMargin = U.dp(host, 10);
        g.setLayoutParams(glp);

        TextView lab = Skin.text(host, label, 11.5f, Skin.MUTED, true);
        lab.setPadding(0, 0, 0, U.dp(host, 6));
        g.addView(lab);

        for (Map<String, Object> f : list) {
            g.addView(followStrip(f, isToday));
        }
        return g;
    }

    View followStrip(final Map<String, Object> f, boolean isToday) {
        final String pid = U.s(f, "patientId");
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Skin.box(isToday ? 0xFFFBF1DC : 0xFFE9F1FB, 14, host, isToday ? 0xFFE3C793 : 0xFFAEC8E6));
        int pad = U.dp(host, 10);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = U.dp(host, 6);
        card.setLayoutParams(clp);

        LinearLayout top = Skin.row(host);
        TextView badge = Skin.pill(host, isToday ? "النهارده" : "بكره", Skin.PILL_PLAIN);
        badge.setTextColor(isToday ? 0xFFA16207 : 0xFF2563A8);
        badge.setBackground(Skin.pillBg(host, isToday ? 0xFFFBF1DC : 0xFFE9F1FB));
        top.addView(badge);
        top.addView(Skin.spacer(host));
        TextView date = Skin.text(host, U.dmy(U.s(f, "date")), 12, Skin.TEXT, true);
        top.addView(date);
        card.addView(top);

        LinearLayout mid = Skin.row(host);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = U.dp(host, 6);
        TextView av = Skin.text(host, U.initial(Store.patientName(pid)), 13, Skin.PRIMARY_DARK, true);
        av.setGravity(Gravity.CENTER);
        av.setBackground(Skin.box(Skin.SURFACE, 999, host, 0));
        mid.addView(av, new LinearLayout.LayoutParams(U.dp(host, 30), U.dp(host, 30)));
        TextView nm = Skin.text(host, Store.patientName(pid), 14, Skin.TEXT, true);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        nlp.setMarginStart(U.dp(host, 8));
        mid.addView(nm, nlp);

        TextView open = Skin.smallButton(host, "فتح", Skin.BTN_GHOST);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PatientActivity.open(host, pid); }
        });
        mid.addView(open);
        card.addView(mid, mlp);

        LinearLayout acts = Skin.row(host);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = U.dp(host, 6);
        TextView came = Skin.smallButton(host, "حضر", Skin.BTN_SOFT);
        came.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.actions(f); }
        });
        TextView missed = Skin.smallButton(host, "لم يحضر", Skin.BTN_GHOST);
        missed.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.actions(f); }
        });
        acts.addView(came);
        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.setMarginStart(U.dp(host, 6));
        acts.addView(missed, gap);
        card.addView(acts, alp);

        if (Store.can("accounts")) {
            double b = Store.balance(pid);
            if (b > 0.001) {
                TextView bal = Skin.pill(host, "عليه " + U.money(b), Skin.PILL_DANGER);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.topMargin = U.dp(host, 6);
                card.addView(bal, blp);
            }
        }
        return card;
    }

    View overdueCard(Map<String, Double> bal) {
        LinearLayout c = Skin.card(host);
        c.setBackground(Skin.box(Skin.SURFACE, Skin.R, host, Skin.DANGER));

        LinearLayout head = Skin.row(host);
        ImageView ic = new ImageView(host);
        ic.setImageResource(R.drawable.ic_alert);
        ic.setColorFilter(Skin.DANGER);
        head.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 18), U.dp(host, 18)));
        TextView t = Skin.text(host, "مديونيات متأخرة", 16, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(U.dp(host, 6));
        head.addView(t, tlp);
        head.addView(Skin.spacer(host));
        TextView all = Skin.smallButton(host, "عرض الكل", Skin.BTN_GHOST);
        all.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_ACCOUNTS); }
        });
        head.addView(all);
        c.addView(head);

        int shown = 0;
        for (Map.Entry<String, Double> e : bal.entrySet()) {
            if (shown >= 6) break;
            if (e.getValue() == null || e.getValue() <= 0.001) continue;
            final String pid = e.getKey();
            TextView p = Skin.pill(host, Store.patientName(pid) + " · " + U.money(e.getValue()), Skin.PILL_DANGER);
            p.setTextSize(12.5f);
            p.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(host, pid); }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = U.dp(host, 6);
            c.addView(p, plp);
            shown++;
        }
        return c;
    }

    // ------------------------------------------------------------ التواريخ

    static final String[] AR_DAYS = {"الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
    static final String[] AR_MONTHS = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
            "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};

    /** «الثلاثاء، 22 ديسمبر 2026» زي البانر في الويب */
    static String longDate(String iso) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            java.util.Date d = f.parse(iso);
            java.util.Calendar c = java.util.Calendar.getInstance();
            c.setTime(d);
            int dow = c.get(java.util.Calendar.DAY_OF_WEEK) - 1;
            int mon = c.get(java.util.Calendar.MONTH);
            return AR_DAYS[dow] + "، " + c.get(java.util.Calendar.DAY_OF_MONTH) + " " + AR_MONTHS[mon]
                    + " " + c.get(java.util.Calendar.YEAR);
        } catch (Exception e) {
            return U.dmy(iso);
        }
    }
}
