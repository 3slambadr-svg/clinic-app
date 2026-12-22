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
        int paysToday = 0;
        for (Map<String, Object> pm : Store.get("payments")) {
            if (today.equals(U.s(pm, "date"))) paysToday++;
        }

        // المتابعات المفتوحة — الصفحة بتستثني done وcancelled، وبتعد المريض مرة واحدة
        java.util.Set<String> inFollowup = new java.util.HashSet<>();
        for (Map<String, Object> f : Store.get("followups")) {
            if (U.b(f, "done") || U.b(f, "cancelled")) continue;
            String pid = U.s(f, "patientId");
            if (!pid.isEmpty()) inFollowup.add(pid);
        }

        // الحسابات: المديونيات والمتأخرين (للمدير بس زي الويب) — debtOf بيستثني اللي في متابعة
        double debts = 0; int debtors = 0;
        Map<String, Double> bal = new LinkedHashMap<>();
        if (Store.can("accounts")) {
            for (Map<String, Object> p : Store.get("patients")) {
                String pid = U.s(p, "id");
                double b = Store.balance(pid);
                bal.put(pid, b);
                if (b > 0.001 && !inFollowup.contains(pid)) { debts += b; debtors++; }
            }
        }

        // المتابعات
        List<Map<String, Object>> fuToday = new ArrayList<>(), fuTomorrow = new ArrayList<>();
        String tomorrow = U.addDays(today, 1);
        double fuDebts = 0;
        java.util.Set<String> fuCounted = new java.util.HashSet<>();
        for (Map<String, Object> f : Store.get("followups")) {
            if (U.b(f, "done") || U.b(f, "cancelled")) continue;
            String d = U.s(f, "date");
            String fpid = U.s(f, "patientId");
            if (d.isEmpty()) continue;
            if (d.compareTo(today) < 0 || d.equals(today)) fuToday.add(f);
            else if (d.equals(tomorrow)) fuTomorrow.add(f);
            // المريض بيتحسب مرة واحدة مهما كان له كام صف متابعة
            if (fpid.isEmpty() || !fuCounted.add(fpid)) continue;
            Double b = bal.get(fpid);
            if (b != null && b > 0.001) fuDebts += b;
        }
        int fuCount = fuCounted.size();

        // 1) كارت تفعيل الإشعارات
        // بانر «فعّل الإشعارات» بيختفي نهائي بعد أول دوسة عليه (د اسلام: «المفروض تختفي»)
        // كارت «فعّل الإشعارات» بيظهر بس لو الإذن ناقص فعلًا، ومش بيرجع بعد أول مرة يتسمح فيها
        boolean notifOk = NotificationsTab.Alerts.granted(host)
                || NotificationsTab.Alerts.everGranted(host);
        if (!notifOk) col.addView(notifCard());

        // 1ب) بانر يوم المستلزمات — فوق الهيرو زي الصفحة (الأربع والسبت بعد 9 بالليل)
        if (SuppliesPage.supplyDueNow() && !Sup.allPending().isEmpty()) {
            col.addView(supplyBanner(), cardLp(10));
        }

        // 2) البانر
        View heroView = hero();
        Motion.press(heroView);
        col.addView(heroView, cardLp(10));

        // 3) أربع بلكاتات (2×2 على الموبايل)
        LinearLayout row1 = Skin.row(host);
        LinearLayout row2 = Skin.row(host);
        int arrivedN = 0, chairN = 0;
        for (Map<String, Object> b : todayBookings) {
            String st = U.s(b, "status");
            if ("arrived".equals(st)) arrivedN++;
            else if ("inchair".equals(st)) chairN++;
        }
        row1.addView(statTile("حجوزات النهاردة", String.valueOf(todayBookings.size()), done + " خلصوا",
                Skin.SURFACE, Skin.LINE, new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_BOOKINGS); }
                }, -1), halfLp(0, 4));
        row1.addView(statTile("مستنيين الدكتور", String.valueOf(arrivedN),
                arrivedN + " في الانتظار · " + chairN + " في الكرسي",
                arrivedN > 0 ? Skin.WARN_WEAK : Skin.SURFACE,
                arrivedN > 0 ? Skin.WARN : Skin.LINE, new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_BOOKINGS); }
                }, -1), halfLp(4, 0));
        row2.addView(statTile("محصّل النهاردة", Store.can("accounts") ? U.money(collected) : "—",
                Store.can("accounts") ? paysToday + " دفعة" : "", Skin.OK_WEAK, Skin.OK,
                new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_ACCOUNTS); }
                }, Store.can("accounts") ? collected : -1), halfLp(0, 4));
        row2.addView(statTile("إجمالي المديونيات", Store.can("accounts") ? U.money(debts) : "—",
                Store.can("accounts") ? debtors + " مريض عليهم فلوس" : "",
                debts > 0.001 ? Skin.DANGER_WEAK : Skin.SURFACE,
                debts > 0.001 ? Skin.DANGER : Skin.LINE, new View.OnClickListener() {
                    @Override public void onClick(View v) { host.select(MainActivity.T_ACCOUNTS); }
                }, Store.can("accounts") ? debts : -1), halfLp(4, 0));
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
            Motion.press(gold);
            col.addView(gold, cardLp(8));
        }

        // 5) اختصارات
        View shortcuts = shortcutsCard();
        Motion.press(shortcuts);
        col.addView(shortcuts, cardLp(8));

        // 6-8) الكروت التلاتة اللي تحت (طابور النهاردة، متابعات قريبة، مديونيات متأخرة)
        // بالشكل اللي الأولاد بنوه من صفحة الويب نفسها
        cardsBox = HomeCards.build(host, HomeData.data(), HomeData.listener(host));
        LinearLayout.LayoutParams cardsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardsLp.topMargin = U.dp(host, 8);
        col.addView(cardsBox, cardsLp);
        Motion.stagger(col);
    }

    // ------------------------------------------------------------ الأجزاء

    LinearLayout cardsBox;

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
        // أي دوسة على الكارت نفسه: يتقفل للأبد وبعدها يروح لشاشة الإشعارات
        c.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dismissNotifBanner();
                host.select(MainActivity.T_NOTIF);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(host, 10);
        blp.gravity = Gravity.START;
        c.addView(b, blp);
        return c;
    }

    /** البانر اتقفل؟ بنحفظها على الجهاز عشان مايرجعش مع كل فتحة. */
    void dismissNotifBanner() {
        NotificationsTab.Alerts.markEverGranted(host);
        host.select(MainActivity.T_HOME);
    }

    /** «النهاردة يوم طلب المستلزمات» — نفس كارت supplyBannerHTML. */
    View supplyBanner() {
        LinearLayout c = Skin.card(host);
        c.setBackground(Skin.box(Skin.PRIMARY_WEAK, Skin.R, host, Skin.PRIMARY));
        LinearLayout head = Skin.row(host);
        ImageView ic = new ImageView(host);
        ic.setImageResource(R.drawable.ic_bell);
        ic.setColorFilter(Skin.TEXT);
        head.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 18), U.dp(host, 18)));
        TextView t = Skin.text(host, "النهاردة يوم طلب المستلزمات", 16, Skin.TEXT, 800);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(U.dp(host, 6));
        head.addView(t, tlp);
        c.addView(head);

        // نفس نص الصفحة: «محتاج تطلب: ديب دينت 4 · السواحلي 1» — اسم الاستور وعدد النواقص
        java.util.LinkedHashMap<String, Integer> byStore = new java.util.LinkedHashMap<>();
        for (Map<String, Object> it : Sup.allPending()) {
            String sid = U.s(it, "storeId");
            Integer n = byStore.get(sid);
            byStore.put(sid, n == null ? 1 : n + 1);
        }
        StringBuilder due = new StringBuilder("محتاج تطلب: ");
        boolean firstStore = true;
        for (Map.Entry<String, Integer> e : byStore.entrySet()) {
            String nm2 = "";
            for (Map<String, Object> st : Store.get("stores")) {
                if (U.s(st, "id").equals(e.getKey())) { nm2 = U.s(st, "name"); break; }
            }
            if (nm2.isEmpty()) nm2 = "استور";
            if (!firstStore) due.append(" · ");
            due.append(nm2).append(' ').append(e.getValue());
            firstStore = false;
        }
        TextView p = Skin.text(host, due.toString(), 12, Skin.MUTED, 400);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = U.dp(host, 6);
        c.addView(p, plp);

        TextView b = Skin.button(host, "افتح النواقص وابعت الطلب", Skin.BTN_PRIMARY);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.select(MainActivity.T_SUPPLIES); }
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
                new int[]{Skin.PRIMARY_DARK, 0xFF0B6B63});
        g.setCornerRadius(U.dp(host, 20));
        h.setBackground(g);

        LinearLayout texts = new LinearLayout(host);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        String nm = Store.myName().replaceFirst("^(د\\.?|دكتور|دكتورة)\\s*", "").trim();
        String first = nm.isEmpty() ? "دكتور" : nm.split("\\s+")[0];
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        String greet = hour < 12 ? "صباح الخير" : hour < 17 ? "نهارك سعيد" : "مساء الخير";
        texts.addView(Skin.text(host, greet + " يا " + first, 19, Skin.ON_PRIMARY, 800));
        TextView d = Skin.text(host, longDate(U.todayISO()), 12.5f, 0xFFD7F4F0, 400);
        d.setPadding(0, U.dp(host, 2), 0, 0);
        texts.addView(d);

        // زر «حجز جديد»: آيقونة تقويم + ظل، وتحت الكلام بعرض كامل على الموبايل (زي @media 420px)
        LinearLayout cta = new LinearLayout(host);
        cta.setOrientation(LinearLayout.HORIZONTAL);
        cta.setGravity(Gravity.CENTER);
        cta.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        cta.setBackground(Skin.box(Skin.ON_PRIMARY, 14, host, 0));
        cta.setElevation(U.dp(host, 2));
        int ch = U.dp(host, 11), cv = U.dp(host, 18);
        cta.setPadding(cv, ch, cv, ch);
        ImageView cal = new ImageView(host);
        cal.setImageResource(R.drawable.ic_bookings);
        cal.setColorFilter(Skin.PRIMARY_DARK);
        cta.addView(cal, new LinearLayout.LayoutParams(U.dp(host, 18), U.dp(host, 18)));
        TextView ctaLabel = Skin.text(host, "حجز جديد", 14, Skin.PRIMARY_DARK, 800);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginStart(U.dp(host, 7));
        cta.addView(ctaLabel, clp);
        cta.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { newBooking(); }
        });

        boolean narrow = host.getResources().getConfiguration().screenWidthDp <= 420;
        if (narrow) {
            h.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            h.addView(texts, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            wlp.topMargin = U.dp(host, 4);
            h.addView(cta, wlp);
        } else {
            h.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.setMarginStart(U.dp(host, 16));
            h.addView(cta, nlp);
        }
        return h;
    }

    void newBooking() {
        if (!Store.can("book")) { U.toast(host, "مش ضمن صلاحياتك — الحجز صلاحية المدير"); return; }
        Intent i = new Intent(host, BookingFormActivity.class);
        i.putExtra("date", U.todayISO());
        host.startActivity(i);
    }

    View statTile(String label, String value, String hint, int bg, View.OnClickListener click) {
        return statTile(label, value, hint, bg, Skin.LINE, click, -1);
    }

    /** بلكة إحصائية زي .stat في الصفحة: شيفرون ‹ فوق، ولون حسب الحالة. */
    View statTile(String label, String value, String hint, int bg, int stroke, View.OnClickListener click, double moneyValue) {
        FrameLayout wrap = new FrameLayout(host);
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout t = new LinearLayout(host);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setBackground(Skin.box(bg, Skin.R, host, stroke));
        int h = U.dp(host, 9), v = U.dp(host, 10);
        t.setPadding(h, v, h, v);
        t.addView(Skin.text(host, label, 10.5f, Skin.MUTED, 400));
        final TextView val = Skin.text(host, value, 16, Skin.TEXT, 800);
        if (moneyValue >= 0) {
            val.setText(U.moneySpan(host, moneyValue, 16, Skin.TEXT, Skin.MUTED));
            Motion.countUp(val, moneyValue, new Motion.Money() {
                @Override public String text(double v) {
                    return String.valueOf(U.moneySpan(host, v, 16, Skin.TEXT, Skin.MUTED));
                }
            });
        }
        val.setPadding(0, U.dp(host, 2), 0, 0);
        t.addView(val);
        if (hint != null && !hint.isEmpty()) t.addView(Skin.text(host, hint, 10, Skin.MUTED, 400));
        t.setOnClickListener(click);
        wrap.addView(t, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView chev = Skin.text(host, "\u2039", 15, Skin.MUTED, 400);
        FrameLayout.LayoutParams chp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        chp.gravity = Gravity.TOP | Gravity.END;
        chp.topMargin = U.dp(host, 4);
        chp.setMarginEnd(U.dp(host, 8));
        wrap.addView(chev, chp);
        wrap.setOnClickListener(click);
        Motion.press(wrap);
        return wrap;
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

    /**
     * كارت المتابعة زي الصفحة بالحرف: هوية المريض على اليمين، وأزرار سريعة في عمود
     * ضيق على الشمال، وسطر إجراءات تحتهم. الترتيب ده بيمنع الطول الفاضي اللي كان
     * بيخلي الكارت ياخد نص الشاشة لثلاث سطور.
     */
    View followStrip(final Map<String, Object> f, boolean isToday) {
        final String pid = U.s(f, "patientId");
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(Skin.box(isToday ? Skin.FU_TODAY_WEAK : Skin.FU_TOMORROW_WEAK, 14, host, isToday ? Skin.FU_TODAY_LINE : Skin.FU_TOMORROW_LINE));
        int pad = U.dp(host, 12);
        card.setPadding(pad, pad, pad, pad);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = U.dp(host, 8);
        card.setLayoutParams(clp);

        // السطر العلوي: الهوية + عمود الأزرار السريعة
        LinearLayout top = new LinearLayout(host);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        top.setGravity(Gravity.TOP);

        LinearLayout idCol = new LinearLayout(host);
        idCol.setOrientation(LinearLayout.VERTICAL);
        idCol.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout nameRow = new LinearLayout(host);
        nameRow.setOrientation(LinearLayout.HORIZONTAL);
        nameRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        nameRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView av = Skin.text(host, U.initial(Store.patientName(pid)), 13, Skin.PRIMARY_DARK, true);
        av.setGravity(Gravity.CENTER);
        av.setBackground(Skin.box(Skin.SURFACE, 999, host, 0));
        nameRow.addView(av, new LinearLayout.LayoutParams(U.dp(host, 30), U.dp(host, 30)));
        TextView nm = Skin.text(host, Store.patientName(pid), 14.5f, Skin.TEXT, true);
        nm.setMaxLines(2);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        nlp.setMarginStart(U.dp(host, 8));
        nameRow.addView(nm, nlp);
        idCol.addView(nameRow);

        // سطر التاريخ + الشيب + المبلغ
        LinearLayout meta = new LinearLayout(host);
        meta.setOrientation(LinearLayout.HORIZONTAL);
        meta.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = U.dp(host, 4);
        TextView date = Skin.text(host, U.dmy(U.s(f, "date")), 12.5f, Skin.TEXT, true);
        meta.addView(date);
        TextView badge = Skin.pill(host, isToday ? "النهارده" : "بكره", Skin.PILL_PLAIN);
        badge.setTextColor(isToday ? Skin.ACCENT : 0xFF2563A8);
        badge.setBackground(Skin.pillBg(host, isToday ? Skin.FU_TODAY_WEAK : Skin.FU_TOMORROW_WEAK));
        LinearLayout.LayoutParams blp0 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp0.setMarginStart(U.dp(host, 6));
        meta.addView(badge, blp0);
        if (Store.can("accounts")) {
            double b = Store.balance(pid);
            if (b > 0.001) {
                TextView bal = Skin.pill(host, "عليه " + U.money(b), Skin.PILL_DANGER);
                LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                blp.setMarginStart(U.dp(host, 6));
                meta.addView(bal, blp);
            }
        }
        idCol.addView(meta, mlp);

        String note = U.s(f, "note");
        int missed = (int) U.n(f, "missedCount");
        if (note.length() > 0 || missed > 0) {
            String line = note;
            if (missed > 0) line = line.length() > 0 ? line + " · غاب " + missed + " مرة" : "غاب " + missed + " مرة";
            TextView nt = Skin.text(host, line, 11.5f, Skin.MUTED, false);
            nt.setMaxLines(1);
            LinearLayout.LayoutParams ntl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            ntl.topMargin = U.dp(host, 2);
            idCol.addView(nt, ntl);
        }

        top.addView(idCol, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        // عمود الأزرار السريعة — ٩٤dp زي .fu-quick في الصفحة
        LinearLayout quick = new LinearLayout(host);
        quick.setOrientation(LinearLayout.VERTICAL);
        quick.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(U.dp(host, 94), ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.setMarginStart(U.dp(host, 10));

        TextView came = Skin.smallButton(host, "حضر", Skin.BTN_SOFT);
        came.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.actions(f); }
        });
        quick.addView(came, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView missedBtn = Skin.smallButton(host, "لم يحضر", Skin.BTN_GHOST);
        missedBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.actions(f); }
        });
        LinearLayout.LayoutParams m2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        m2.topMargin = U.dp(host, 5);
        quick.addView(missedBtn, m2);

        TextView cancelFu = Skin.smallButton(host, "إلغاء المتابعة", Skin.BTN_GHOST);
        cancelFu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.cancel(f); }
        });
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2.topMargin = U.dp(host, 5);
        quick.addView(cancelFu, c2);

        top.addView(quick, qlp);
        card.addView(top);

        // سطر الإجراءات تحت: كل يومين · تعديل | فتح | واتساب
        LinearLayout bottom = new LinearLayout(host);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp2.topMargin = U.dp(host, 10);

        final int every = FollowupsTab.everyOf(f);
        TextView chip = Skin.pill(host, FollowupsTab.everyLabel(every) + " · تعديل", Skin.PILL_PLAIN);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { host.followupsTab.followupDialog(pid, f); }
        });
        bottom.addView(chip);
        bottom.addView(Skin.spacer(host));

        String phone = U.s(Store.patient(pid), "phone");
        if (!phone.isEmpty()) {
            ImageView wa = new ImageView(host);
            wa.setImageResource(R.drawable.ic_chat);
            wa.setColorFilter(Skin.SURFACE);
            wa.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            wa.setBackground(Skin.box(0xFF25D366, 999, host, 0));
            wa.setContentDescription("تذكير واتساب");
            int s34 = U.dp(host, 34);
            wa.setPadding(U.dp(host, 8), U.dp(host, 8), U.dp(host, 8), U.dp(host, 8));
            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(s34, s34);
            wlp.setMarginStart(U.dp(host, 6));
            wa.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { host.followupsTab.remind(f); }
            });
            bottom.addView(wa, wlp);
        }

        TextView open = Skin.smallButton(host, "فتح", Skin.BTN_GHOST);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { PatientActivity.open(host, pid); }
        });
        LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        olp.setMarginStart(U.dp(host, 6));
        bottom.addView(open, olp);

        card.addView(bottom, blp2);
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
            // إسلام بيقرا التاريخ أرقام — «الثلاثاء، 22/12/2026» مش أسماء شهور
            return AR_DAYS[dow] + "، " + U.dmy(iso);
        } catch (Exception e) {
            return U.dmy(iso);
        }
    }
}
