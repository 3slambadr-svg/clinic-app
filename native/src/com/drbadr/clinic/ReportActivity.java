package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * تقرير بسيط لفترة: المحصل، المصروفات، الصافي، والمتأخرات على المرضى.
 * كل رقم فلوس تحت Store.can("accounts") — المساعد ميشوفش أي مبلغ في الشاشة دي.
 * مفيش سحب دوري: البيانات من الذاكرة اللي اتقرت عند فتح التطبيق + المصروفات مرة عند الفتح.
 */
public class ReportActivity extends BaseActivity {

    public static void open(Context c) {
        c.startActivity(new Intent(c, ReportActivity.class));
    }

    // المصروفات مش من مجموعات Store المحمّلة، فبنجيبها مرة عند الفتح ونحتفظ بيها (مفيش polling)
    static volatile List<Map<String, Object>> expenses = null;
    static volatile long expensesAt = 0;
    static volatile boolean loading = false;
    static volatile String expensesErr = "";

    LinearLayout body;


    final Runnable onData = new Runnable() {
        @Override public void run() { render(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        Skin.statusBar(this);
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Skin.BG);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Skin.SURFACE); // زي الصفحة: توب بار أبيض مش تيل
        bar.setPadding(U.dp(this, 6), 0, U.dp(this, 12), 0);

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(Skin.TEXT);
        back.setPadding(U.dp(this, 9), U.dp(this, 9), U.dp(this, 9), U.dp(this, 9));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));

        TextView title = U.tv(this, "التقارير", 16, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(U.dp(this, 6));
        bar.addView(title, tlp);

        // تحديث من السحابة: أيقونة في البار زي الصفحة، مش زرار تحت
        ImageView refreshBtn = new ImageView(this);
        refreshBtn.setImageResource(R.drawable.ic_refresh);
        refreshBtn.setColorFilter(Skin.TEXT);
        refreshBtn.setPadding(U.dp(this, 9), U.dp(this, 9), U.dp(this, 9), U.dp(this, 9));
        refreshBtn.setContentDescription("تحديث من السحابة");
        refreshBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(ReportActivity.this, "بنجدد من السحابة…");
                Store.refresh(null);
                loadExpenses(true);
            }
        });
        bar.addView(refreshBtn, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));
        root.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 56)));

        ScrollView sc = new ScrollView(this);
        sc.setFillViewport(true);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(U.dp(this, 12), U.dp(this, 10), U.dp(this, 12), U.dp(this, 16));
        sc.addView(body, new ScrollView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        ShellChrome.wrap(this, MainActivity.T_REPORTS);

        Store.addListener(onData);
        if (Store.lastSync == 0) Store.refresh(null);
        if (Store.can("accounts")) loadExpenses(false);
        render();
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    /** زرار صغير جوه هيدر كارت: من غير الحد الأدنى الافتراضي للزرار عشان النص ميتقصش */
    void smallBtn(Button b) {
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(U.dp(this, 12), 0, U.dp(this, 12), 0);
        b.setIncludeFontPadding(true);
    }

    // ------------------------------------------------------------ المصروفات

    void loadExpenses(boolean force) {
        if (loading) return;
        boolean fresh = expenses != null && System.currentTimeMillis() - expensesAt < 10 * 60 * 1000L;
        if (fresh && !force) return;
        loading = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                List<Map<String, Object>> got = null;
                String error = "";
                try {
                    // نفس نسخة المخزن اللي تاب المصروفات بيستخدمها — مش نسخة تانية متأخرة ١٠ دقايق
                    List<Map<String, Object>> fromStore = Store.get("expenses");
                    if (fromStore != null && !fromStore.isEmpty()) {
                        got = new ArrayList<Map<String, Object>>(fromStore);
                    } else {
                        got = Fb.listAll("expenses");
                    }
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final List<Map<String, Object>> fg = got;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        if (fg != null) { expenses = fg; expensesAt = System.currentTimeMillis(); expensesErr = ""; }
                        else expensesErr = fe;
                        render();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ الفترة

    // ------------------------------------------------------------ الفترة

    static final int P_TODAY = 0, P_WEEK = 1, P_MONTH = 2, P_CUSTOM = 3;

    int period = P_TODAY;
    String from = U.todayISO();
    String to = U.todayISO();
    boolean payAll = false;      // «شوف كل الدفعات» زي الصفحة

    List<Map<String, Object>> rVisits = new ArrayList<>();
    List<Map<String, Object>> rPays = new ArrayList<>();
    List<Map<String, Object>> rExps = new ArrayList<>();
    double rServices = 0, rCollected = 0, rExpTotal = 0, rNet = 0;

    void setPeriod(int p) {
        period = p;
        payAll = false;
        if (p != P_CUSTOM) applyRange();
        render();
    }

    /** نفس reportRange في الصفحة: النهاردة / آخر 7 أيام / الشهر ده / فترة مخصصة */
    void applyRange() {
        String today = U.todayISO();
        if (period == P_TODAY) { from = today; to = today; }
        else if (period == P_WEEK) { from = U.addDays(today, -6); to = today; }
        else if (period == P_MONTH) { from = today.substring(0, 8) + "01"; to = today; }
    }

    /** اختصارات جوه الفترة المخصصة، زي .rep-preset في الصفحة */
    void quickRange(String k) {
        String today = U.todayISO();
        if ("today".equals(k)) { from = today; to = today; }
        else if ("yesterday".equals(k)) { from = U.addDays(today, -1); to = from; }
        else if ("d7".equals(k)) { from = U.addDays(today, -6); to = today; }
        else { from = U.addDays(today, -29); to = today; }
        period = P_CUSTOM;
        payAll = false;
        render();
    }

    boolean quickOn(String k) {
        String t = U.todayISO();
        if ("today".equals(k)) return from.equals(t) && to.equals(t);
        if ("yesterday".equals(k)) return from.equals(U.addDays(t, -1)) && to.equals(from);
        if ("d7".equals(k)) return from.equals(U.addDays(t, -6)) && to.equals(t);
        return from.equals(U.addDays(t, -29)) && to.equals(t);
    }

    String periodLabel() {
        if (period == P_TODAY) return "النهاردة";
        if (period == P_WEEK) return "آخر 7 أيام";
        if (period == P_MONTH) return "الشهر ده";
        return "فترة مخصصة";
    }

    static int daysBetween(String a, String b) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            long d1 = f.parse(a).getTime(), d2 = f.parse(b).getTime();
            return (int) Math.round((d2 - d1) / 86400000.0);
        } catch (Exception e) { return 0; }
    }

    int dayCount() { return Math.max(1, daysBetween(from, to) + 1); }

    static String dayWord(int n) {
        if (n == 1) return "يوم واحد";
        if (n == 2) return "يومين";
        if (n <= 10) return n + " أيام";
        return n + " يوم";
    }

    static String visitsWord(int n) {
        if (n == 1) return "زيارة واحدة";
        if (n == 2) return "زيارتين";
        if (n <= 10) return n + " زيارات";
        return n + " زيارة";
    }

    static String patientsWord(int n) {
        if (n == 1) return "مريض واحد";
        if (n == 2) return "مريضين مختلفين";
        if (n <= 10) return n + " مرضى مختلفين";
        return n + " مريض مختلف";
    }

    static String monthName(String yyyymm) {
        try { return DashboardTab.AR_MONTHS[Integer.parseInt(yyyymm.substring(5, 7)) - 1]; }
        catch (Exception e) { return yyyymm; }
    }

    boolean inRange(String date) {
        if (date == null) return false;
        return date.compareTo(from) >= 0 && date.compareTo(to) <= 0;
    }

    // ------------------------------------------------------------ الرسم

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 14), U.dp(this, 12));
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = U.dp(this, 10);
        c.setLayoutParams(lp);
        return c;
    }

    /** كارت مش مربوط بـ body (بيتحط جوه كارت تاني أو جوه الصفحة) */
    LinearLayout plainCard() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setPadding(U.dp(this, 14), U.dp(this, 12), U.dp(this, 14), U.dp(this, 12));
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return c;
    }

    void render() {
        if (body == null) return;
        body.removeAllViews();

        if (!Store.can("accounts") && !Store.can("reports")) {
            LinearLayout c = card();
            c.addView(U.tv(this, "التقرير للمدير بس", 16, Skin.TEXT, true));
            c.addView(U.tv(this, "المساعدين مش بيشوفوا أي مبالغ — نفس قاعدة صفحة الويب.", 13, Skin.MUTED, false));
            return;
        }

        if (period != P_CUSTOM) applyRange();

        rVisits.clear(); rPays.clear(); rExps.clear();
        double services = 0, collected = 0, expTotal = 0;
        for (Map<String, Object> v : Store.get("visits")) {
            if (!inRange(U.s(v, "date"))) continue;
            if (!alive(U.s(v, "patientId"))) continue;   // زيارة لمريض اتمسح: مش بتتحسب ولا بتترسم
            rVisits.add(v);
            services += U.n(v, "price");
        }
        for (Map<String, Object> p : Store.get("payments")) {
            if (!inRange(U.s(p, "date"))) continue;
            if (!alive(U.s(p, "patientId"))) continue;
            rPays.add(p);
            collected += U.n(p, "amount");
        }
        if (expenses != null) {
            for (Map<String, Object> e : expenses) {
                if (!inRange(U.s(e, "date"))) continue;
                rExps.add(e);
                expTotal += U.n(e, "amount");
            }
        }
        rServices = U.round2(services);
        rCollected = U.round2(collected);
        rExpTotal = U.round2(expTotal);
        rNet = U.round2(rCollected - rExpTotal);
        boolean isCustom = period == P_CUSTOM;

        body.addView(seg());

        if (isCustom) body.addView(customCard());
        else body.addView(periodLine());

        if (isCustom) {
            body.addView(summaryBlock());
            body.addView(pairStats());
        } else {
            if (period != P_TODAY) body.addView(counterCard());
            if (period == P_TODAY) {
                body.addView(todayPatientsCard());
                body.addView(todayPayersCard());
            }
            body.addView(summaryBlock());
        }

        if (isCustom) {
            body.addView(methodsCard());
            body.addView(patientsTableCard());
        }

        body.addView(chartCard());
        body.addView(expensesCard());
        body.addView(paymentsCard());
    }

    /** الـseg في راس الصفحة: النهاردة / أسبوع / شهر / مخصص */
    View seg() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(Skin.box(Skin.SURFACE2, 12, this, Skin.LINE));
        box.setPadding(U.dp(this, 3), U.dp(this, 3), U.dp(this, 3), U.dp(this, 3));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = U.dp(this, 12);
        box.setLayoutParams(blp);
        String[] names = {"النهاردة", "أسبوع", "شهر", "مخصص"};
        for (int i = 0; i < names.length; i++) {
            final int p = i;
            TextView b = U.tv(this, names[i], 13.5f, period == i ? Skin.TEXT : Skin.MUTED, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, U.dp(this, 8), 0, U.dp(this, 8));
            b.setIncludeFontPadding(true);
            if (period == i) b.setBackground(Skin.box(Skin.SURFACE, 9, this, Skin.LINE));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setPeriod(p); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            if (i > 0) lp.setMarginStart(U.dp(this, 2));
            box.addView(b, lp);
        }
        return box;
    }

    /** «آخر 7 أيام · من … · لـ …» تحت الـseg زي .rep-period */
    View periodLine() {
        String lbl = periodLabel();
        android.text.SpannableString s = new android.text.SpannableString(
                lbl + "   ·   من " + U.dmy(from) + "   ·   لـ " + U.dmy(to));
        s.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, lbl.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = U.tv(this, "", 12.5f, Skin.MUTED, false);
        t.setText(s);
        t.setIncludeFontPadding(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = U.dp(this, 12);
        t.setLayoutParams(lp);
        return t;
    }

    /** كارت الفترة المخصصة: الاختصارات + التاريخين + المدة، زي .rep-custom */
    View customCard() {
        LinearLayout c = card();

        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout pr = new LinearLayout(this);
        pr.setOrientation(LinearLayout.HORIZONTAL);
        pr.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        String[][] ps = {{"today", "النهاردة"}, {"yesterday", "إمبارح"}, {"d7", "آخر 7 أيام"}, {"d30", "آخر 30 يوم"}};
        for (String[] q : ps) {
            final String k = q[0];
            boolean on = quickOn(k);
            Button b = new Button(this);
            b.setText(q[1]);
            b.setAllCaps(false);
            b.setTextSize(12.5f);
            b.setTextColor(on ? Skin.SURFACE : Skin.TEXT);
            b.setBackground(Skin.box(on ? Skin.PRIMARY : Skin.SURFACE2, 10, this, on ? Skin.PRIMARY : Skin.LINE));
            smallBtn(b);
            b.setPadding(U.dp(this, 12), U.dp(this, 7), U.dp(this, 12), U.dp(this, 7));
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { quickRange(k); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (pr.getChildCount() > 0) lp.setMarginStart(U.dp(this, 8));
            pr.addView(b, lp);
        }
        hs.addView(pr, new android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = U.dp(this, 12);
        c.addView(hs, hlp);

        LinearLayout dr = new LinearLayout(this);
        dr.setOrientation(LinearLayout.HORIZONTAL);
        dr.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.addView(dr, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams f1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        dr.addView(dateField("من", from, true), f1);
        LinearLayout.LayoutParams f2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        f2.setMarginStart(U.dp(this, 10));
        dr.addView(dateField("لـ", to, false), f2);

        LinearLayout ch = new LinearLayout(this);
        ch.setOrientation(LinearLayout.HORIZONTAL);
        ch.setGravity(Gravity.CENTER_VERTICAL);
        ch.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = U.dp(this, 12);
        c.addView(ch, clp);
        ch.addView(U.tv(this, "من " + U.dmy(from), 12.5f, Skin.TEXT, true),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView t2 = U.tv(this, "لـ " + U.dmy(to), 12.5f, Skin.TEXT, true);
        LinearLayout.LayoutParams t2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        t2lp.setMarginStart(U.dp(this, 10));
        ch.addView(t2, t2lp);
        TextView pill = pill(dayWord(dayCount()), Skin.PRIMARY_WEAK, Skin.PRIMARY_DARK);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMarginStart(U.dp(this, 10));
        ch.addView(pill, plp);

        TextView hint = U.tv(this, "التاريخ بالشكل: يوم/شهر/سنة، أو اختار من فوق على طول", 11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams h2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        h2.topMargin = U.dp(this, 8);
        c.addView(hint, h2);
        return c;
    }

    /** خانة تاريخ: عنوان صغير + زرار يفتح منتقي التاريخ */
    View dateField(String label, String iso, final boolean isFrom) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.addView(U.tv(this, label, 11.5f, Skin.MUTED, false));
        Button b = new Button(this);
        b.setText(U.dmy(iso));
        b.setAllCaps(false);
        b.setTextSize(13);
        b.setTextColor(Skin.TEXT);
        b.setBackground(Skin.box(Skin.SURFACE2, 11, this, Skin.LINE));
        smallBtn(b);
        b.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        b.setGravity(Gravity.CENTER);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickDate(isFrom); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 42));
        lp.topMargin = U.dp(this, 5);
        col.addView(b, lp);
        return col;
    }

    void pickDate(final boolean isFrom) {
        String cur = isFrom ? from : to;
        int[] y = ymd(cur);
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                String d = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                if (isFrom) {
                    from = d;
                    if (to.compareTo(from) < 0) to = from;
                } else {
                    to = d;
                    if (from.compareTo(to) > 0) from = to;
                }
                period = P_CUSTOM;
                payAll = false;
                render();
            }
        }, y[0], y[1], y[2]).show();
    }

    TextView pill(String text, int bg, int fg) {
        TextView t = U.tv(this, text, 11.5f, fg, true);
        t.setBackground(Skin.pillBg(this, bg));
        t.setPadding(U.dp(this, 10), U.dp(this, 4), U.dp(this, 10), U.dp(this, 4));
        t.setIncludeFontPadding(true);
        return t;
    }

    // ------------------------------------------------------------ حساب الفترة

    /** صف واحد من نشاط مريض في الفترة، زي periodActivity في الصفحة */
    static class Act {
        String pid;
        int visits, followups, pays;
        double disc, paid, services, vdisc;
    }

    LinkedHashMap<String, Act> activity(String f, String t) {
        LinkedHashMap<String, Act> m = new LinkedHashMap<>();
        for (Map<String, Object> v : Store.get("visits")) {
            String d = U.s(v, "date");
            if (d.compareTo(f) < 0 || d.compareTo(t) > 0) continue;
            if (!alive(U.s(v, "patientId"))) continue;
            Act a = act(m, U.s(v, "patientId"));
            if (a != null) { a.visits++; a.services += U.n(v, "price"); a.vdisc += U.n(v, "discount"); }
        }
        for (Map<String, Object> dd : Store.get("discounts")) {
            String d = U.s(dd, "date");
            if (d.compareTo(f) < 0 || d.compareTo(t) > 0) continue;
            if (!alive(U.s(dd, "patientId"))) continue;
            Act a = act(m, U.s(dd, "patientId"));
            if (a != null) a.disc += U.n(dd, "amount");
        }
        for (Map<String, Object> fu : Store.get("followups")) {
            if (!"attended".equals(U.s(fu, "lastAction"))) continue;
            String at = U.s(fu, "lastActionAt");
            if (at.length() > 10) at = at.substring(0, 10);
            if (at.isEmpty() || at.compareTo(f) < 0 || at.compareTo(t) > 0) continue;
            if (!alive(U.s(fu, "patientId"))) continue;
            Act a = act(m, U.s(fu, "patientId"));
            if (a != null) a.followups++;
        }
        // الدفعات مش بتضيف ناس للقايمة، بس بتقول كل واحد دفع كام
        for (Map<String, Object> p : Store.get("payments")) {
            String d = U.s(p, "date");
            if (d.compareTo(f) < 0 || d.compareTo(t) > 0) continue;
            Act a = m.get(U.s(p, "patientId"));
            if (a == null) continue;
            a.pays++;
            a.paid += U.n(p, "amount");
        }
        return m;
    }

    /** المريض لسه موجود؟ الصفوف اللي مالهاش مريض مش بتترسم ولا بتتحسب. */
    static boolean alive(String pid) {
        if (pid == null || pid.isEmpty()) return false;
        return Store.patient(pid) != null;
    }

    static Act act(LinkedHashMap<String, Act> m, String pid) {
        if (pid == null || pid.isEmpty()) return null;
        if (!alive(pid)) return null;
        Act a = m.get(pid);
        if (a == null) { a = new Act(); a.pid = pid; m.put(pid, a); }
        return a;
    }

    /** سطر صغير يقول المريض عمل إيه في الفترة، زي activityLabel */
    String activityLabel(Act x) {
        List<String> out = new ArrayList<>();
        if (x.visits > 0) out.add(x.visits == 1 ? "زيارة" : x.visits + " زيارات");
        if (x.visits == 0 && x.followups > 0) out.add("متابعة");
        if (x.disc > 0) out.add("خصم " + U.num0(x.disc) + " ج.م");
        if (x.pays > 0) out.add("دفعة " + U.num0(x.paid) + " ج.م");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < out.size() && i < 2; i++) {
            if (i > 0) sb.append(" · ");
            sb.append(out.get(i));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------ الكروت

    /** «ملخص الفترة» — أربع خلايا 2×2 وبعدها صافي الكاش، زي .stats4 في الصفحة */
    View summaryBlock() {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = U.dp(this, 14);
        wlp.bottomMargin = U.dp(this, 4);
        wrap.setLayoutParams(wlp);

        TextView h = U.tv(this, "ملخص الفترة", 15, Skin.TEXT, true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.bottomMargin = U.dp(this, 10);
        wrap.addView(h, hlp);

        LinearLayout r1 = new LinearLayout(this);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        wrap.addView(r1);
        r1.addView(statBox("مريض مختلف", String.valueOf(activity(from, to).size()), Skin.TEXT,
                visitsWord(rVisits.size())), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        s2.setMarginStart(U.dp(this, 10));
        r1.addView(statBox("قيمة الخدمات", U.money(rServices), Skin.TEXT, "إجمالي الأسعار"), s2);

        LinearLayout r2 = new LinearLayout(this);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = U.dp(this, 10);
        wrap.addView(r2, r2lp);
        r2.addView(statBox("المحصّل", U.money(rCollected), Skin.OK, payCount(rPays.size())),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout.LayoutParams s4 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        s4.setMarginStart(U.dp(this, 10));
        r2.addView(statBox("المصروفات", U.money(rExpTotal), Skin.DANGER, rExps.size() + " مصروف"), s4);

        LinearLayout r3 = new LinearLayout(this);
        r3.setOrientation(LinearLayout.HORIZONTAL);
        r3.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams r3lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r3lp.topMargin = U.dp(this, 10);
        wrap.addView(r3, r3lp);
        r3.addView(statBox("صافي الكاش", U.money(rNet), rNet >= 0 ? Skin.OK : Skin.DANGER, "المحصّل − المصروفات"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r3.addView(new View(this), new LinearLayout.LayoutParams(0, U.dp(this, 1), 1));
        return wrap;
    }

    /** خلية إحصائية زي .stat في الصفحة: عنوان صغير، رقم كبير، وسطر باهت تحته */
    View statBox(String lbl, String val, int color, String hint) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.setBackground(Skin.box(Skin.SURFACE, 12, this, Skin.LINE));
        c.setPadding(U.dp(this, 12), U.dp(this, 11), U.dp(this, 12), U.dp(this, 11));
        TextView l = U.tv(this, lbl, 11.5f, Skin.MUTED, false);
        l.setIncludeFontPadding(true);
        c.addView(l);
        TextView v = U.tv(this, val, 16, color, true);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        v.setIncludeFontPadding(true);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = U.dp(this, 3);
        c.addView(v, vlp);
        if (hint != null && !hint.isEmpty()) {
            TextView h = U.tv(this, hint, 10.5f, Skin.MUTED, false);
            h.setIncludeFontPadding(true);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = U.dp(this, 3);
            c.addView(h, hlp);
        }
        return c;
    }

    /** كارت عدّاد المرضى (.rep-month): رقم كبير + جملة + سطر باهت */
    View counterCard() {
        String today = U.todayISO();
        String monthStart = today.substring(0, 8) + "01";
        int cntN, cntVisits;
        String where, hint;
        if (period == P_MONTH) {
            cntN = activity(monthStart, today).size();
            int cv = 0;
            for (Map<String, Object> v : Store.get("visits")) {
                String d = U.s(v, "date");
                if (d.compareTo(monthStart) >= 0 && d.compareTo(today) <= 0) cv++;
            }
            cntVisits = cv;
            where = "في " + monthName(today.substring(0, 7));
            hint = visitsWord(cntVisits) + " من " + U.dmy(monthStart) + " لحد النهاردة";
        } else {
            cntN = activity(from, to).size();
            cntVisits = rVisits.size();
            where = "في آخر 7 أيام";
            hint = visitsWord(cntVisits);
        }
        hint = hint + " · نفس المريض ممكن يتعدّ أكتر من مرة";

        LinearLayout c = card();
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.addView(row);
        TextView num = U.tv(this, String.valueOf(cntN), 34, Skin.PRIMARY, true);
        num.setGravity(Gravity.CENTER);
        num.setMinWidth(U.dp(this, 64));
        num.setIncludeFontPadding(true);
        row.addView(num, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        clp.setMarginStart(U.dp(this, 16));
        row.addView(col, clp);
        TextView lbl = U.tv(this, patientsWord(cntN) + (cntN == 1 ? " دخل" : " دخلوا") + " العيادة " + where, 13.5f, Skin.TEXT, true);
        lbl.setIncludeFontPadding(true);
        col.addView(lbl);
        TextView h = U.tv(this, hint, 11.5f, Skin.MUTED, false);
        h.setIncludeFontPadding(true);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 4);
        col.addView(h, hlp);
        return c;
    }

    /** خليتين في الفترة المخصصة: مرضى الفترة + إجمالي المرضى المسجلين */
    View pairStats() {
        int n = activity(from, to).size();
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(this, 12);
        rlp.bottomMargin = U.dp(this, 4);
        r.setLayoutParams(rlp);
        r.addView(statBox(patientsWord(n) + (n == 1 ? " دخل" : " دخلوا") + " العيادة في الفترة",
                String.valueOf(n), Skin.TEXT, visitsWord(rVisits.size()) + " · نفس المريض ممكن يتعدّ أكتر من مرة"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1);
        s2.setMarginStart(U.dp(this, 10));
        r.addView(statBox("إجمالي المرضى المسجلين", String.valueOf(Store.get("patients").size()),
                Skin.TEXT, "كل المرضى على النظام، مش مرتبط بالفترة"), s2);
        return r;
    }

    /** سطر في قايمة .rep-list: اسم + تفاصيل + سهم */
    View repRow(String name, String sub, String amount, View.OnClickListener click) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setBackground(Skin.box(Skin.SURFACE2, 12, this, Skin.LINE));
        r.setPadding(U.dp(this, 12), U.dp(this, 11), U.dp(this, 12), U.dp(this, 11));
        TextView n = U.tv(this, name, 13.5f, Skin.TEXT, true);
        n.setMaxLines(1);
        n.setEllipsize(android.text.TextUtils.TruncateAt.END);
        n.setIncludeFontPadding(true);
        r.addView(n, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (sub != null && !sub.isEmpty()) {
            TextView s = U.tv(this, sub, 11, Skin.MUTED, false);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setIncludeFontPadding(true);
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.setMarginStart(U.dp(this, 8));
            r.addView(s, slp);
        }
        if (amount != null && !amount.isEmpty()) {
            TextView a = U.tv(this, amount, 13, Skin.OK, true);
            a.setIncludeFontPadding(true);
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.setMarginStart(U.dp(this, 8));
            r.addView(a, alp);
        }
        TextView chev = U.tv(this, "‹", 15, Skin.MUTED, false);
        chev.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginStart(U.dp(this, 6));
        r.addView(chev, clp);
        if (click != null) r.setOnClickListener(click);
        return r;
    }

    /** مرضى النهاردة — اللي دخلوا الكرسي وخلصوا جلستهم النهاردة */
    View todayPatientsCard() {
        final String today = U.todayISO();
        LinkedHashMap<String, Act> m = activity(today, today);
        List<Act> arr = new ArrayList<>(m.values());
        Collections.sort(arr, new Comparator<Act>() {
            @Override public int compare(Act a, Act b) {
                return Store.patientName(a.pid).compareTo(Store.patientName(b.pid));
            }
        });
        LinearLayout c = card();
        c.addView(U.tv(this, "مرضى النهاردة (" + arr.size() + ")", 15, Skin.TEXT, true));
        TextView h = U.tv(this, "اللي دخلوا الكرسي وخلصوا جلستهم النهاردة · " + rVisits.size() + " زيارة", 11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 5);
        c.addView(h, hlp);
        if (arr.isEmpty()) {
            TextView e = U.tv(this, "محدش دخل النهاردة لسه.", 12.5f, Skin.MUTED, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = U.dp(this, 8);
            c.addView(e, elp);
            return c;
        }
        for (Act a : arr) {
            final String pid = a.pid;
            View row = repRow(Store.patientName(pid), activityLabel(a), null, new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(ReportActivity.this, pid); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(this, 8);
            c.addView(row, lp);
        }
        return c;
    }

    /** اللي دفعوا النهاردة — كل مريض بمجموع اللي دفعه */
    View todayPayersCard() {
        final String today = U.todayISO();
        LinkedHashMap<String, double[]> by = new LinkedHashMap<>();
        double total = 0;
        for (Map<String, Object> p : Store.get("payments")) {
            if (!today.equals(U.s(p, "date"))) continue;
            String pid = U.s(p, "patientId");
            double[] t = by.get(pid);
            if (t == null) { t = new double[]{0, 0}; by.put(pid, t); }
            t[0] += U.n(p, "amount");
            t[1] += 1;
            total += U.n(p, "amount");
        }
        final List<String> pids = new ArrayList<>(by.keySet());
        Collections.sort(pids, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                int c = Double.compare(by.get(b)[0], by.get(a)[0]);
                return c != 0 ? c : Store.patientName(a).compareTo(Store.patientName(b));
            }
        });

        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.addView(head);
        head.addView(U.tv(this, "اللي دفعوا النهاردة (" + pids.size() + ")", 15, Skin.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView pill = pill(U.money(U.round2(total)), Skin.OK_WEAK, Skin.OK);
        head.addView(pill, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (pids.isEmpty()) {
            TextView e = U.tv(this, "مفيش مدفوعات النهاردة.", 12.5f, Skin.MUTED, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = U.dp(this, 8);
            c.addView(e, elp);
            return c;
        }
        for (String pid : pids) {
            double[] t = by.get(pid);
            final String id = pid;
            String sub = t[1] > 1 ? payCount((int) t[1]) : null;
            View row = repRow(Store.patientName(pid), sub, U.money(t[0]), new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(ReportActivity.this, id); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(this, 8);
            c.addView(row, lp);
        }
        return c;
    }

    /** صف طريقة دفع: اسم + عدد + مبلغ، زي .pm-row */
    LinearLayout payRow(String label, int count, double amount, boolean total) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setPadding(U.dp(this, 12), U.dp(this, 10), U.dp(this, 12), U.dp(this, 10));
        r.setBackground(Skin.box(total ? Skin.PRIMARY_WEAK : Skin.SURFACE2, 12, this, total ? Skin.PRIMARY : Skin.LINE));
        r.addView(U.tv(this, label, 13.5f, Skin.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (count > 0) {
            TextView c = U.tv(this, payCount(count), 11, Skin.MUTED, false);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(U.dp(this, 8));
            r.addView(c, clp);
        }
        TextView amt = U.tv(this, "", 13.5f, Skin.TEXT, true);
        amt.setText(U.moneySpan(this, amount, 13.5f, Skin.TEXT, Skin.MUTED));
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMarginStart(U.dp(this, 10));
        r.addView(amt, alp);
        return r;
    }

    /** «الفلوس اللي دخلت العيادة» — كل طريقة دفع في سطر، زي الصفحة */
    View methodsCard() {
        LinkedHashMap<String, double[]> byMethod = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> counts = new LinkedHashMap<>();
        for (Map<String, Object> p : rPays) {
            String k = payBucket(U.s(p, "method"));
            double[] t = byMethod.get(k);
            if (t == null) { t = new double[]{0}; byMethod.put(k, t); }
            t[0] += U.n(p, "amount");
            Integer c = counts.get(k);
            counts.put(k, c == null ? 1 : c + 1);
        }
        List<String> keys = new ArrayList<>();
        keys.add("cash");
        keys.add("insta");
        keys.add("wallet");
        for (String k : byMethod.keySet()) {
            if (keys.contains(k)) continue;
            if ("bank".equals(k) && counts.containsKey(k)) { keys.add("bank"); continue; }
            if (!"bank".equals(k)) keys.add(k);
        }
        LinearLayout c = card();
        c.addView(U.tv(this, "الفلوس اللي دخلت العيادة", 15, Skin.TEXT, true));
        TextView hint = U.tv(this, "كل طريقة دفع في سطر لوحدها. ده اللي اتحصّل فعلاً في الفترة، والمديونيات اللي لسه ما اتدفعتش مش محسوبة هنا.", 11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 5);
        c.addView(hint, hlp);
        for (String k : keys) {
            String label;
            if ("cash".equals(k)) label = "كاش";
            else if ("insta".equals(k)) label = "إنستاباي";
            else if ("wallet".equals(k)) label = "محافظ";
            else if ("bank".equals(k)) label = "تحويل بنكي";
            else label = k.startsWith("other:") ? k.substring(6) : k;
            double[] t = byMethod.get(k);
            Integer cc = counts.get(k);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(this, 7);
            c.addView(payRow(label, cc == null ? 0 : cc, t == null ? 0 : t[0], false), lp);
        }
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = U.dp(this, 7);
        c.addView(payRow("الإجمالي", rPays.size(), rCollected, true), tlp);
        return c;
    }

    /** صف جدول بأوزان، عشان ما يفيضش على شاشة ضيقة */
    LinearLayout tRow(float[] w, String[] cells, int[] colors, boolean bold, int bg) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(U.dp(this, 8), U.dp(this, 9), U.dp(this, 8), U.dp(this, 9));
        if (bg != 0) r.setBackground(Skin.box(bg, 8, this, 0));
        for (int i = 0; i < cells.length; i++) {
            TextView t = U.tv(this, cells[i] == null ? "" : cells[i], 12, colors[i], bold);
            t.setIncludeFontPadding(true);
            if (i > 0) {
                t.setGravity(Gravity.CENTER);
                t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                t.setTextDirection(View.TEXT_DIRECTION_LTR);
            }
            t.setMaxLines(2);
            r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w[i]));
        }
        return r;
    }

    View divider() {
        View v = new View(this);
        v.setBackgroundColor(Skin.LINE);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, U.dp(this, 1))));
        return v;
    }

    /** «كل المرضى في الفترة» — الاسم، الزيارات، قيمة الخدمات، دفع، الباقي */
    View patientsTableCard() {
        LinkedHashMap<String, Act> m = activity(from, to);
        List<Act> rows = new ArrayList<>(m.values());
        Collections.sort(rows, new Comparator<Act>() {
            @Override public int compare(Act a, Act b) {
                int c = Double.compare(b.services, a.services);
                return c != 0 ? c : Store.patientName(a.pid).compareTo(Store.patientName(b.pid));
            }
        });
        LinearLayout c = card();
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.addView(head);
        head.addView(U.tv(this, "كل المرضى في الفترة (" + rows.size() + ")", 15, Skin.TEXT, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        head.addView(pill(U.money(rServices), Skin.PRIMARY_WEAK, Skin.PRIMARY_DARK),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView hint = U.tv(this, "كل مريض دخل في الفترة، الأعلى قيمة الأول. الأرقام بالجنيه، واضغط على أي سطر تفتح ملفه.", 11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 5);
        hlp.bottomMargin = U.dp(this, 8);
        c.addView(hint, hlp);
        if (rows.isEmpty()) {
            c.addView(U.tv(this, "مفيش مرضى في الفترة دي.", 12.5f, Skin.MUTED, false));
            return c;
        }
        float[] w = {2.5f, 0.9f, 1.3f, 1.2f, 1.2f};
        c.addView(tRow(w, new String[]{"المريض", "زيارات", "قيمة الخدمات", "دفع", "الباقي"},
                new int[]{Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED}, true, Skin.SURFACE2));
        for (Act a : rows) {
            final String pid = a.pid;
            // الباقي = الخدمات − المدفوع − الخصومات، نفس حساب رصيد المريض
            // services = صافي أسعار الزيارات، فمفيش خصم زيارة يتخصم تاني — بس خصومات الملف
            double rest = U.round2(a.services - a.paid - a.disc);
            LinearLayout row = tRow(w,
                    new String[]{Store.patientName(pid), String.valueOf(a.visits), U.num0(a.services), U.num0(a.paid), U.num0(rest)},
                    new int[]{Skin.TEXT, Skin.TEXT, Skin.TEXT, Skin.TEXT, rest > 0 ? Skin.DANGER : Skin.TEXT}, false, 0);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(ReportActivity.this, pid); }
            });
            c.addView(row);
            c.addView(divider());
        }
        double discAll = 0;
        for (Act a : rows) discAll += a.disc;
        double restAll = U.round2(Math.max(0, rServices - rCollected - discAll));
        c.addView(tRow(w, new String[]{"الإجمالي", String.valueOf(rVisits.size()), U.num0(rServices), U.num0(rCollected), U.num0(restAll)},
                new int[]{Skin.TEXT, Skin.TEXT, Skin.TEXT, Skin.TEXT, restAll > 0 ? Skin.DANGER : Skin.TEXT}, true, Skin.PRIMARY_WEAK));
        return c;
    }

    // ------------------------------------------------------------ الرسوم البيانية

    float availDp() {
        float density = getResources().getDisplayMetrics().density;
        return getResources().getDisplayMetrics().widthPixels / density - 52f;
    }

    /** مفتاح الرسم: مربع صغير بلون + كلمة، زي .legend */
    View legend(String a, String b) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, 8);
        r.setLayoutParams(lp);
        r.addView(legendItem(Skin.PRIMARY, a));
        LinearLayout.LayoutParams s2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        s2.setMarginStart(U.dp(this, 16));
        r.addView(legendItem(Skin.ACCENT, b), s2);
        return r;
    }

    View legendItem(int color, String label) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        View sq = new View(this);
        sq.setBackground(Skin.box(color, 3, this, 0));
        r.addView(sq, new LinearLayout.LayoutParams(U.dp(this, 11), U.dp(this, 11)));
        TextView t = U.tv(this, label, 11.5f, Skin.MUTED, false);
        t.setIncludeFontPadding(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(U.dp(this, 6));
        r.addView(t, lp);
        return r;
    }

    List<String> dayList() {
        List<String> out = new ArrayList<>();
        String d = from;
        for (int i = 0; i < 62 && d.compareTo(to) <= 0; i++) {
            out.add(d);
            d = U.addDays(d, 1);
        }
        return out;
    }

    List<Double> seriesFor(List<String> days, List<Map<String, Object>> rows) {
        List<Double> out = new ArrayList<>();
        for (String d : days) {
            double sum = 0;
            for (Map<String, Object> r : rows) if (d.equals(U.s(r, "date"))) sum += U.n(r, "amount");
            out.add(sum);
        }
        return out;
    }

    /** أعمدة يوم بيوم: تحصيل ومصروفات، زي barChart في الصفحة */
    View dayChart(final List<String> days, final List<Double> rev, final List<Double> exp) {
        if (days.isEmpty()) return U.tv(this, "مفيش بيانات.", 12.5f, Skin.MUTED, false);
        final float H = 180f, pad = 26f;
        final float d = getResources().getDisplayMetrics().density;
        View v = new View(this) {
            @Override protected void onMeasure(int wSpec, int hSpec) {
                setMeasuredDimension(android.view.View.MeasureSpec.getSize(wSpec), Math.round(H * d));
            }
            @Override protected void onDraw(android.graphics.Canvas cv) {
                float W = getWidth() / d;
                float s = d;
                cv.save();
                cv.scale(s, s);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                float max = 1f;
                for (int i = 0; i < days.size(); i++) max = Math.max(max, (float) Math.max(rev.get(i), exp.get(i)));
                p.setColor(Skin.LINE);
                p.setStrokeWidth(1f);
                cv.drawLine(pad, H - pad, W - pad, H - pad, p);
                float bw = (W - pad * 2) / days.size();
                android.graphics.Paint tp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                tp.setColor(Skin.MUTED);
                tp.setTextSize(10f);
                tp.setTextAlign(android.graphics.Paint.Align.CENTER);
                tp.setTypeface(android.graphics.Typeface.DEFAULT);
                int step = days.size() <= 14 ? 1 : (int) Math.ceil(days.size() / 10.0);
                for (int i = 0; i < days.size(); i++) {
                    float x = pad + i * bw;
                    float rw = Math.max(2f, bw * 0.36f);
                    float yR = H - pad - (float) (rev.get(i) / max) * (H - pad * 2);
                    float yE = H - pad - (float) (exp.get(i) / max) * (H - pad * 2);
                    p.setColor(Skin.PRIMARY);
                    cv.drawRoundRect(x + bw * 0.12f, yR, x + bw * 0.12f + rw, H - pad, 2f, 2f, p);
                    p.setColor(Skin.ACCENT);
                    cv.drawRoundRect(x + bw * 0.12f + rw + 1f, yE, x + bw * 0.12f + rw * 2f + 1f, H - pad, 2f, 2f, p);
                    if (days.size() <= 14 || i % step == 0) {
                        String lbl = days.get(i).length() >= 10 ? days.get(i).substring(8) : days.get(i);
                        cv.drawText(lbl, pad + i * bw + bw / 2f, H - 8f, tp);
                    }
                }
                cv.restore();
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 180)));
        return v;
    }

    /** آخر 10 شهور: إيراد ومصروف لكل شهر */
    static class Month {
        String key, label;
        int num, patients;
        double rev, exp, profit;
        boolean current;
    }

    List<Month> monthlySeries(int count) {
        String today = U.todayISO();
        int y = Integer.parseInt(today.substring(0, 4));
        int mo = Integer.parseInt(today.substring(5, 7));
        List<Month> out = new ArrayList<>();
        for (int i = count - 1; i >= 0; i--) {
            int yy = y, mm = mo - i;
            while (mm <= 0) { mm += 12; yy--; }
            Month m = new Month();
            m.key = yy + "-" + U.two(mm);
            m.num = mm;
            m.label = DashboardTab.AR_MONTHS[mm - 1];
            m.current = m.key.equals(today.substring(0, 7));
            out.add(m);
        }
        java.util.HashSet<String> pats;
        for (Map<String, Object> p : Store.get("payments")) {
            String k = U.s(p, "date");
            if (k.length() < 7) continue;
            for (Month m : out) if (m.key.equals(k.substring(0, 7))) m.rev += U.n(p, "amount");
        }
        if (expenses != null) {
            for (Map<String, Object> e : expenses) {
                String k = U.s(e, "date");
                if (k.length() < 7) continue;
                for (Month m : out) if (m.key.equals(k.substring(0, 7))) m.exp += U.n(e, "amount");
            }
        }
        for (Month m : out) {
            pats = new java.util.HashSet<>();
            for (Map<String, Object> v : Store.get("visits")) {
                String k = U.s(v, "date");
                if (k.length() < 7 || !m.key.equals(k.substring(0, 7))) continue;
                String pid = U.s(v, "patientId");
                if (!pid.isEmpty()) pats.add(pid);
            }
            m.patients = pats.size();
            m.profit = U.round2(m.rev - m.exp);
        }
        return out;
    }

    static String shortMoney(double v) {
        long n = Math.round(v);
        if (Math.abs(n) >= 1000) {
            double k = n / 1000.0;
            String s = Math.abs(k) >= 10 ? String.valueOf(Math.round(k)) : String.valueOf(Math.round(k * 10) / 10.0);
            if (s.endsWith(".0")) s = s.substring(0, s.length() - 2);
            return s + "k";
        }
        return String.valueOf(n);
    }

    static double niceMax(double v) {
        if (v <= 0) return 1;
        double exp = Math.floor(Math.log10(v));
        double base = Math.pow(10, exp);
        double f = v / base;
        double step = f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10;
        return step * base;
    }

    /** رسم الشهور، زي monthBars: شبكة أفقية بأرقام مختصرة وأعمدة لكل شهر */
    View monthChart(final List<Month> months) {
        final float W = 340f, H = 214f, padL = 40f, padR = 8f, padT = 12f, padB = 40f;
        final float d = getResources().getDisplayMetrics().density;
        View v = new View(this) {
            @Override protected void onMeasure(int wSpec, int hSpec) {
                int w = android.view.View.MeasureSpec.getSize(wSpec);
                setMeasuredDimension(w, Math.round(H * (w / W)) + Math.round(6 * d));
            }
            @Override protected void onDraw(android.graphics.Canvas cv) {
                float s = getWidth() / W;
                cv.save();
                cv.scale(s, s);
                float plotH = H - padT - padB, plotW = W - padL - padR;
                double maxV = 1;
                for (Month m : months) maxV = Math.max(maxV, Math.max(m.rev, m.exp));
                double top = niceMax(maxV);
                android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                android.graphics.Paint tp = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                tp.setTextSize(9.5f);
                tp.setTypeface(android.graphics.Typeface.DEFAULT);
                tp.setColor(Skin.MUTED);
                tp.setTextAlign(android.graphics.Paint.Align.RIGHT);
                for (int i = 0; i <= 4; i++) {
                    float frac = i / 4f;
                    float yv = padT + plotH - frac * plotH;
                    p.setColor(Skin.LINE);
                    p.setAlpha(i == 0 ? 200 : 90);
                    p.setStrokeWidth(1f);
                    cv.drawLine(padL, yv, W - padR, yv, p);
                    cv.drawText(shortMoney(top * frac), padL - 6f, yv + 3.5f, tp);
                }
                p.setAlpha(255);
                float slot = plotW / months.size();
                float bw = Math.max(5f, Math.min(12f, slot * 0.32f));
                android.graphics.Paint tp2 = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
                tp2.setTextSize(10f);
                tp2.setTextAlign(android.graphics.Paint.Align.CENTER);
                tp2.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
                for (int i = 0; i < months.size(); i++) {
                    Month m = months.get(i);
                    float cx = padL + slot * i + slot / 2f;
                    float xr = cx - bw - 1.5f, xe = cx + 1.5f;
                    float yR = padT + plotH - (float) (Math.max(0, m.rev) / top) * plotH;
                    float yE = padT + plotH - (float) (Math.max(0, m.exp) / top) * plotH;
                    p.setColor(Skin.PRIMARY);
                    cv.drawRoundRect(xr, yR, xr + bw, padT + plotH, 2.5f, 2.5f, p);
                    p.setColor(Skin.ACCENT);
                    cv.drawRoundRect(xe, yE, xe + bw, padT + plotH, 2.5f, 2.5f, p);
                    tp2.setColor(m.current ? Skin.TEXT : Skin.MUTED);
                    cv.drawText(String.valueOf(m.num), cx, H - padB + 16f, tp2);
                }
                cv.restore();
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 200)));
        return v;
    }

    /** جدول الشهور: الشهر / إيراد / مصروف / ربح / مرضى */
    View monthTable(List<Month> months) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, 10);
        c.setLayoutParams(lp);
        float[] w = {1.5f, 1.1f, 1.1f, 1.1f, 0.8f};
        c.addView(tRow(w, new String[]{"الشهر", "إيراد", "مصروف", "ربح", "مرضى"},
                new int[]{Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED}, true, Skin.SURFACE2));
        for (Month m : months) {
            int pc = m.profit > 0 ? Skin.OK : m.profit < 0 ? Skin.DANGER : Skin.MUTED;
            LinearLayout row = tRow(w,
                    new String[]{m.label, U.num0(m.rev), U.num0(m.exp), U.num0(m.profit), String.valueOf(m.patients)},
                    new int[]{Skin.TEXT, Skin.TEXT, Skin.TEXT, pc, Skin.TEXT}, m.current, m.current ? Skin.PRIMARY_WEAK : 0);
            c.addView(row);
            c.addView(divider());
        }
        return c;
    }

    /** كارت الرسم حسب الفترة، زي ما الصفحة بتغيّر عنوانه ورسمه */
    View chartCard() {
        LinearLayout c = card();
        if (period == P_TODAY) {
            c.addView(U.tv(this, "الحركة اليومية", 15, Skin.TEXT, true));
            List<String> days = new ArrayList<>();
            days.add(from);
            List<Double> rev = new ArrayList<>();
            rev.add(rCollected);
            List<Double> exp = new ArrayList<>();
            exp.add(rExpTotal);
            c.addView(dayChart(days, rev, exp));
            c.addView(legend("تحصيل", "مصروفات"));
            return c;
        }
        if (period == P_MONTH) {
            c.addView(U.tv(this, "الإيرادات والمصروفات شهريًا", 15, Skin.TEXT, true));
            List<Month> months = monthlySeries(10);
            String last = months.isEmpty() ? "" : months.get(months.size() - 1).label;
            TextView hint = U.tv(this, "آخر 10 شهور، آخرهم " + last + ". الإيراد = اللي اتحصّل فعلاً، والمصروف = المصروفات المسجلة.", 11.5f, Skin.MUTED, false);
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = U.dp(this, 5);
            c.addView(hint, hlp);
            c.addView(monthChart(months));
            TextView cap = U.tv(this, "الأرقام تحت الأعمدة = رقم الشهر", 10.5f, Skin.MUTED, false);
            cap.setGravity(Gravity.CENTER);
            LinearLayout.LayoutParams capLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            capLp.topMargin = U.dp(this, 6);
            c.addView(cap, capLp);
            c.addView(legend("إيراد", "مصروف"));
            c.addView(monthTable(months));
            return c;
        }
        String title = period == P_WEEK ? "حركة الأسبوع يوم بيوم" : "حركة الفترة يوم بيوم";
        c.addView(U.tv(this, title, 15, Skin.TEXT, true));
        TextView hint = U.tv(this, "تحصيل ومصروفات كل يوم من " + U.dmy(from) + " لحد " + U.dmy(to) + ".", 11.5f, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 5);
        c.addView(hint, hlp);
        List<String> days = dayList();
        c.addView(dayChart(days, seriesFor(days, rPays), seriesFor(days, rExps)));
        c.addView(legend("تحصيل", "مصروفات"));
        return c;
    }

    /** سطر بسيط: كلام على الشمال ومبلغ على اليمين */
    View simpleRow(String main, String sub, String amount) {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        r.setPadding(0, U.dp(this, 6), 0, U.dp(this, 6));
        TextView t = U.tv(this, "", 12.5f, Skin.TEXT, false);
        android.text.SpannableString s = new android.text.SpannableString(main + (sub.isEmpty() ? "" : "  ·  " + sub));
        if (!sub.isEmpty()) {
            s.setSpan(new android.text.style.ForegroundColorSpan(Skin.MUTED), main.length(), s.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        t.setText(s);
        t.setIncludeFontPadding(true);
        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView a = U.tv(this, amount, 12.5f, Skin.TEXT, true);
        a.setIncludeFontPadding(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMarginStart(U.dp(this, 8));
        r.addView(a, alp);
        return r;
    }

    /** المصروفات: في المخصص جدول كامل، وفي الباقي قايمة مختصرة، زي الصفحة */
    View expensesCard() {
        LinearLayout c = card();
        if (period == P_CUSTOM) {
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            c.addView(head);
            head.addView(U.tv(this, "كل المصروفات (" + rExps.size() + ")", 15, Skin.TEXT, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            head.addView(pill(U.money(rExpTotal), Skin.DANGER_WEAK, Skin.DANGER),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (expenses == null) {
                c.addView(loadExpensesHint());
                return c;
            }
            if (rExps.isEmpty()) {
                TextView e = U.tv(this, "مفيش مصروفات.", 12.5f, Skin.MUTED, false);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                elp.topMargin = U.dp(this, 8);
                c.addView(e, elp);
                return c;
            }
            List<Map<String, Object>> sorted = new ArrayList<>(rExps);
            Collections.sort(sorted, new Comparator<Map<String, Object>>() {
                @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                    int d = U.s(b, "date").compareTo(U.s(a, "date"));
                    return d != 0 ? d : U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
                }
            });
            float[] w = {1.4f, 1.1f, 1.2f, 1.6f};
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = U.dp(this, 8);
            c.addView(tRow(w, new String[]{"النوع", "المبلغ", "التاريخ", "ملاحظة"},
                    new int[]{Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED}, true, Skin.SURFACE2), hlp);
            for (Map<String, Object> e : sorted) {
                final Map<String, Object> rec = e;
                LinearLayout row = tRow(w,
                        new String[]{U.s(e, "category"), U.num0(U.n(e, "amount")), U.dmy(U.s(e, "date")), U.s(e, "note")},
                        new int[]{Skin.TEXT, Skin.TEXT, Skin.MUTED, Skin.MUTED}, false, 0);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { expenseDialog(rec); }
                });
                c.addView(row);
                c.addView(divider());
            }
            return c;
        }
        c.addView(U.tv(this, "مصروفات الفترة", 15, Skin.TEXT, true));
        if (expenses == null) {
            c.addView(loadExpensesHint());
            return c;
        }
        if (rExps.isEmpty()) {
            TextView e = U.tv(this, "مفيش مصروفات.", 12.5f, Skin.MUTED, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = U.dp(this, 8);
            c.addView(e, elp);
            return c;
        }
        List<Map<String, Object>> sorted = new ArrayList<>(rExps);
        Collections.sort(sorted, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(b, "date").compareTo(U.s(a, "date"));
            }
        });
        for (Map<String, Object> e : sorted) {
            final Map<String, Object> rec = e;
            String cat = U.s(e, "category");
            View row = simpleRow(cat.isEmpty() ? "مصروف" : cat, U.dmy(U.s(e, "date")), U.money(U.n(e, "amount")));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { expenseDialog(rec); }
            });
            c.addView(row);
        }
        return c;
    }

    /** «المصروفات مش محمّلة» + زرار تحميل، بدل ما الشاشة تبان أصفار */
    View loadExpensesHint() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(this, 8);
        col.setLayoutParams(lp);
        TextView t = U.tv(this, loading ? "بيحمّل المصروفات من السحابة…"
                : expensesErr.isEmpty() ? "المصروفات مش محمّلة — دوس تحديث."
                : "المصروفات مش جاية دلوقتي. جرّب «تحميل المصروفات» تحت، ولو فضلت مش جاية اكتبلي.",
                12.5f, Skin.MUTED, false);
        col.addView(t);
        Button again = new Button(this);
        again.setText("تحميل المصروفات");
        again.setAllCaps(false);
        again.setBackgroundResource(R.drawable.bg_btn_soft);
        again.setTextColor(Skin.PRIMARY_DARK);
        again.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { loadExpenses(true); render(); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = U.dp(this, 8);
        col.addView(again, alp);
        return col;
    }

    /** المدفوعات: في المخصص جدول كامل، وفي الباقي أول 8 و«شوف كل الدفعات» */
    View paymentsCard() {
        LinearLayout c = card();
        List<Map<String, Object>> sorted = new ArrayList<>(rPays);
        Collections.sort(sorted, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                return d != 0 ? d : U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        if (period == P_CUSTOM) {
            LinearLayout head = new LinearLayout(this);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            c.addView(head);
            head.addView(U.tv(this, "كل المدفوعات (" + sorted.size() + ")", 15, Skin.TEXT, true),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            head.addView(pill(U.money(rCollected), Skin.OK_WEAK, Skin.OK),
                    new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (sorted.isEmpty()) {
                TextView e = U.tv(this, "مفيش مدفوعات في الفترة دي.", 12.5f, Skin.MUTED, false);
                LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                elp.topMargin = U.dp(this, 8);
                c.addView(e, elp);
                return c;
            }
            float[] w = {1.6f, 1.1f, 1.2f, 1.5f};
            LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hlp.topMargin = U.dp(this, 8);
            c.addView(tRow(w, new String[]{"المريض", "المبلغ", "التاريخ", "ملاحظة"},
                    new int[]{Skin.MUTED, Skin.MUTED, Skin.MUTED, Skin.MUTED}, true, Skin.SURFACE2), hlp);
            for (Map<String, Object> p : sorted) {
                final String pid = U.s(p, "patientId");
                String note = U.s(p, "note");
                if (note.isEmpty()) note = U.s(p, "method");
                LinearLayout row = tRow(w,
                        new String[]{Store.patientName(pid), U.num0(U.n(p, "amount")), U.dmy(U.s(p, "date")), note},
                        new int[]{Skin.TEXT, Skin.TEXT, Skin.MUTED, Skin.MUTED}, false, 0);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { PatientActivity.open(ReportActivity.this, pid); }
                });
                c.addView(row);
                c.addView(divider());
            }
            return c;
        }

        c.addView(U.tv(this, "مدفوعات الفترة (" + sorted.size() + ")", 15, Skin.TEXT, true));
        if (sorted.isEmpty()) {
            TextView e = U.tv(this, "مفيش مدفوعات في الفترة دي.", 12.5f, Skin.MUTED, false);
            LinearLayout.LayoutParams elp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            elp.topMargin = U.dp(this, 8);
            c.addView(e, elp);
            return c;
        }
        float[] w = {2f, 1.2f, 1.2f};
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(this, 8);
        c.addView(tRow(w, new String[]{"المريض", "المبلغ", "التاريخ"},
                new int[]{Skin.MUTED, Skin.MUTED, Skin.MUTED}, true, Skin.SURFACE2), hlp);
        int shown = payAll ? sorted.size() : Math.min(8, sorted.size());
        for (int i = 0; i < shown; i++) {
            Map<String, Object> p = sorted.get(i);
            final String pid = U.s(p, "patientId");
            LinearLayout row = tRow(w,
                    new String[]{Store.patientName(pid), U.money(U.n(p, "amount")), U.dmy(U.s(p, "date"))},
                    new int[]{Skin.TEXT, Skin.TEXT, Skin.MUTED}, false, 0);
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { PatientActivity.open(ReportActivity.this, pid); }
            });
            c.addView(row);
            c.addView(divider());
        }
        if (sorted.size() > 8) {
            Button all = new Button(this);
            all.setText(payAll ? "اعرض أقل" : "شوف كل " + payCount(sorted.size()) + " دفعة");
            all.setAllCaps(false);
            all.setTextSize(12.5f);
            all.setTextColor(Skin.TEXT);
            all.setBackground(Skin.box(0, 12, this, Skin.LINE));
            all.setMinHeight(0);
            all.setMinimumHeight(0);
            all.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { payAll = !payAll; render(); }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(this, 44));
            alp.topMargin = U.dp(this, 12);
            c.addView(all, alp);
        }
        return c;
    }

    /** نفس payMethodBucket في الصفحة: محافظ / إنستاباي / بنك / كاش / غير كده باسمها. */
    static String payBucket(String m) {
        String t = m == null ? "" : m.trim();
        if (t.isEmpty()) return "cash";
        if (t.matches(".*(فودافون|ڤودافون|محفظ|wallet|اتصالات|إتصالات|اورنج|أورنج|we\\s*pay|وي\\s*باي).*")) return "wallet";
        if (t.matches(".*(insta|إنستا|انستا|إنستاباي|انستاباي).*")) return "insta";
        if (t.matches(".*(بنك|bank|تحويل).*")) return "bank";
        if (t.matches(".*(كاش|cash).*")) return "cash";
        return "other:" + t;
    }

    // ------------------------------------------------------------ المصروفات: إضافة / تعديل / مسح

    /** أنواع المصروفات زي صفحة الويب — القايمة نفسها في ExpenseCats (الثابتة + اللي اتضاف) */
    String[] expenseCats() {
        return ExpenseCats.all().toArray(new String[0]);
    }

    // اللي بيتكتب في نافذة المصروف — بنحتفظ بيه لو راح يضيف نوع جديد ويرجع
    String draftAmount = "", draftNote = "", draftDate = "", draftCat = "";

    /** نافذة مصروف: جديد لو rec فاضي، تعديل لو فيه */
    void expenseDialog(final Map<String, Object> rec) {
        if (!Store.can("accounts")) return;
        // الكتابة في مجموعة expenses في فايربيز محتاجة صلاحية «المصروفات» (مش «الحسابات»)
        if (!Store.can("expenses")) { U.toast(this, "مش مسموح تسجّل مصروف بالحساب ده"); return; }
        final boolean isNew = rec == null;
        final String[] cats = expenseCats();
        final String cat0 = isNew ? (draftCat.isEmpty() ? cats[0] : draftCat) : U.s(rec, "category");
        final String[] date = {isNew ? (draftDate.isEmpty() ? U.todayISO() : draftDate) : U.s(rec, "date")};
        if (date[0].length() < 10) date[0] = U.todayISO();

        final Sheet[] holder = new Sheet[1];

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 18), U.dp(this, 8), U.dp(this, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(U.tv(this, "النوع", 12, Skin.MUTED, false));
        final LinearLayout catRow = new LinearLayout(this);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setGravity(Gravity.CENTER_VERTICAL);
        catRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final Spinner sp = new Spinner(this);
        sp.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, cats));
        int idx = 0;
        for (int i = 0; i < cats.length; i++) if (cats[i].equals(cat0)) idx = i;
        sp.setSelection(idx);
        catRow.addView(sp, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        box.addView(catRow);

        final EditText amount = Dlg.field(this, "المبلغ",
                isNew ? (draftAmount.isEmpty() ? "" : draftAmount)
                        : String.valueOf((long) Math.round(U.n(rec, "amount"))), box);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);

        final Button btnDate = new Button(this);
        btnDate.setBackgroundResource(R.drawable.bg_btn_ghost);
        btnDate.setTextColor(Skin.TEXT);
        btnDate.setAllCaps(false);
        btnDate.setText("التاريخ: " + U.dmy(date[0]));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = ymd(date[0]);
                new DatePickerDialog(ReportActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date[0] = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText("التاريخ: " + U.dmy(date[0]));
                    }
                }, y[0], y[1], y[2]).show();
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = U.dp(this, 10);
        box.addView(btnDate, dlp);

        final EditText note = Dlg.field(this, "ملاحظات",
                isNew ? draftNote : U.s(rec, "note"), box);

        // «+» جنب النوع = نوع مصروف جديد، زي صفحة الويب. المدير بس: النوع بيتحفظ في مستند العيادة
        if (Store.isAdmin()) {
            Button plusCat = new Button(this);
            plusCat.setText("+");
            plusCat.setAllCaps(false);
            plusCat.setTextSize(18);
            plusCat.setBackgroundResource(R.drawable.bg_btn_soft);
            plusCat.setTextColor(Skin.PRIMARY_DARK);
            plusCat.setContentDescription("نوع مصروف جديد");
            plusCat.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    // نفتكر اللي اتكتب، ونرجع للنافذة تاني بعد ما النوع يتحفظ
                    draftAmount = amount.getText().toString();
                    draftNote = note.getText().toString();
                    draftDate = date[0];
                    draftCat = "";
                    if (holder[0] != null) holder[0].dismiss();
                    ExpenseCats.newDialog(ReportActivity.this, new ExpenseCats.Added() {
                        @Override public void done(String name) {
                            if (name != null) draftCat = name;   // null = رجع من غير إضافة
                            expenseDialog(rec);
                        }
                    });
                }
            });
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(U.dp(this, 46), U.dp(this, 46));
            plp.setMarginStart(U.dp(this, 6));
            catRow.addView(plusCat, plp);
        }

        // المعرّف بيتولد مرة واحدة وقت فتح النافذة: لو حفظ فشل وكرر، مش بيتعمل مصروف تاني
        final String draftId = isNew ? U.newId("exp") : U.s(rec, "id");
        Sheet.Builder b = new Sheet.Builder(this)
                .setTitle(isNew ? "مصروف جديد" : "تعديل المصروف")
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null);

        if (!isNew && Store.can("delete")) {
            b = b.setNeutralButton("مسح", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) { confirmDeleteExpense(rec); }
            });
        }
        holder[0] = b.show();
        // لو المبلغ ناقص، النافذة تفضل مفتوحة واللي اتكتب ميتضيعش
        holder[0].getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double amt = U.num(amount.getText().toString());
                if (amt <= 0) { U.toast(ReportActivity.this, "اكتب المبلغ"); return; }
                Object sel = sp.getSelectedItem();
                String cat = sel == null ? cats[0] : sel.toString();
                holder[0].dismiss();
                saveExpense(rec, draftId, cat, amt, date[0], note.getText().toString().trim());
            }
        });
    }

    void saveExpense(final Map<String, Object> rec, final String id, final String category, final double amount,
                     final String date, final String note) {
        final boolean isNew = rec == null;
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("category", category);
        data.put("amount", U.round2(amount));
        data.put("date", date);
        data.put("note", note);
        if (isNew) data.put("createdAt", U.isoNow());
        Store.After afterSave = new Store.After() {
            @Override public void done(boolean ok, String error) {
                final String fe = ok ? null : error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(ReportActivity.this, "المصروف متحفظش: " + fe); return; }
                        boolean wasNull = expenses == null;
                        if (isNew) {
                            Map<String, Object> local = new LinkedHashMap<>(data);
                            local.put("id", id);
                            if (expenses == null) expenses = new ArrayList<>();
                            expenses.add(local);
                            // نضّف المسودة عشان نافذة «مصروف جديد» تفتح فاضية بعد كده
                            draftAmount = ""; draftNote = ""; draftDate = ""; draftCat = "";
                        } else {
                            applyExpense(id, data);
                        }
                        expensesAt = System.currentTimeMillis();
                        U.toast(ReportActivity.this, isNew ? "المصروف اتسجل" : "المصروف اتعدل");
                        render();
                        // أول مصروف قبل ما القايمة تتحمل: نجيب الباقي مرة واحدة (مفيش سحب دوري)
                        if (isNew && wasNull) loadExpenses(true);
                    }
                });
            }
        };
        // من Store: يتطابور أوفلاين، وما بيرميش اللي اتكتب، والمعرّف ثابت فمفيش تكرار
        if (isNew) Store.create("expenses", id, data, afterSave);
        else Store.patch("expenses", id, data, afterSave);
    }

    /** تحديث المصروف في الذاكرة على طول — من غير إعادة تحميل من السحابة */
    void applyExpense(String id, Map<String, Object> data) {
        List<Map<String, Object>> l = expenses;
        if (l == null) return;
        for (Map<String, Object> e : l) {
            if (id.equals(U.s(e, "id"))) { e.putAll(data); return; }
        }
    }

    void confirmDeleteExpense(final Map<String, Object> rec) {
        String msg = "متأكد؟ المسح مش بيترجع.";
        if (!U.s(rec, "supplyPayId").isEmpty()) {
            msg = "المصروف ده مربوط بدفعة استور. مسحه مش بيشيل الدفعة من حساب الاستور.\nمتأكد؟";
        }
        new Sheet.Builder(this)
                .setTitle("مسح المصروف")
                .setMessage(msg)
                .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { deleteExpense(rec); }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    void deleteExpense(final Map<String, Object> rec) {
        final String id = U.s(rec, "id");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try { Fb.delete("expenses", id); } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(ReportActivity.this, "متمسحش: " + fe); return; }
                        List<Map<String, Object>> l = expenses;
                        if (l != null) {
                            for (int i = 0; i < l.size(); i++) {
                                if (id.equals(U.s(l.get(i), "id"))) { l.remove(i); break; }
                            }
                        }
                        expensesAt = System.currentTimeMillis();
                        U.toast(ReportActivity.this, "المصروف اتمسح");
                        render();
                    }
                });
            }
        });
    }

    boolean inFollowup(String pid) {
        for (Map<String, Object> f : Store.get("followups")) {
            if (!pid.equals(U.s(f, "patientId"))) continue;
            if (U.b(f, "done") || U.b(f, "cancelled")) continue;
            return true;
        }
        return false;
    }

    LinearLayout stat(String label, String value, int color, String hint) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(U.tv(this, label, 12, Skin.MUTED, false));
        TextView v = U.tv(this, value, 17, color, true);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        c.addView(v);
        if (hint != null && !hint.isEmpty()) c.addView(U.tv(this, hint, 11, Skin.MUTED, false));
        return c;
    }

    View line(String title, String sub, String amount) {
        View row = getLayoutInflater().inflate(R.layout.item_row, null);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        TextView tvAmt = row.findViewById(R.id.tvAmount);
        tvAmt.setText(amount);
        tvAmt.setGravity(android.view.Gravity.END);
        tvAmt.setMinWidth(U.dp(this, 96));
        tvAmt.setIncludeFontPadding(true);
        return row;
    }

    void pickCustom() {
        final String[] a = {from};
        int[] ymd = ymd(a[0]);
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(android.widget.DatePicker dp, int y, int m, int d) {
                final String f = y + "-" + U.two(m + 1) + "-" + U.two(d);
                int[] ymd2 = ymd(to);
                new DatePickerDialog(ReportActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp2, int y2, int m2, int d2) {
                        String t = y2 + "-" + U.two(m2 + 1) + "-" + U.two(d2);
                        period = P_CUSTOM;
                        from = f.compareTo(t) <= 0 ? f : t;
                        to = f.compareTo(t) <= 0 ? t : f;
                        render();
                    }
                }, ymd2[0], ymd2[1], ymd2[2]).show();
            }
        }, ymd[0], ymd[1], ymd[2]).show();
    }

    static int[] ymd(String iso) {
        try {
            return new int[]{Integer.parseInt(iso.substring(0, 4)),
                    Integer.parseInt(iso.substring(5, 7)) - 1,
                    Integer.parseInt(iso.substring(8, 10))};
        } catch (Exception e) {
            Calendar c = Calendar.getInstance();
            return new int[]{c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)};
        }
    }

    /** جمع «دفعة» زي صفحة الويب بالظبط: مفيش / دفعة واحدة / دفعتين / N دفعات */
    static String payCount(int n) {
        if (n <= 0) return "مفيش";
        if (n == 1) return "دفعة واحدة";
        if (n == 2) return "دفعتين";
        if (n <= 10) return n + " دفعات";
        return n + " دفعة";
    }
}
