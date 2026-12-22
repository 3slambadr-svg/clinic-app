package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * تقرير بسيط لفترة: المحصل، المصروفات، الصافي، والمتأخرات على المرضى.
 * كل رقم فلوس تحت Store.can("accounts") — المساعد ميشوفش أي مبلغ في الشاشة دي.
 * مفيش سحب دوري: البيانات من الذاكرة اللي اتقرت عند فتح التطبيق + المصروفات مرة عند الفتح.
 */
public class ReportActivity extends Activity {

    public static void open(Context c) {
        c.startActivity(new Intent(c, ReportActivity.class));
    }

    // المصروفات مش من مجموعات Store المحمّلة، فبنجيبها مرة عند الفتح ونحتفظ بيها (مفيش polling)
    static volatile List<Map<String, Object>> expenses = null;
    static volatile long expensesAt = 0;
    static volatile boolean loading = false;
    static volatile String expensesErr = "";

    static final int P_TODAY = 0, P_YESTERDAY = 1, P_WEEK = 2, P_MONTH = 3, P_CUSTOM = 4;

    int period = P_TODAY;
    String from = U.todayISO();
    String to = U.todayISO();

    LinearLayout body;
    TextView tvRange;

    final Runnable onData = new Runnable() {
        @Override public void run() { render(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(0xFFF4F6F8);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(0xFF0F766E);
        bar.setPadding(U.dp(this, 6), 0, U.dp(this, 12), 0);

        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_back);
        back.setColorFilter(0xFFFFFFFF);
        back.setPadding(U.dp(this, 9), U.dp(this, 9), U.dp(this, 9), U.dp(this, 9));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        bar.addView(back, new LinearLayout.LayoutParams(U.dp(this, 40), U.dp(this, 40)));

        TextView title = U.tv(this, "التقرير", 16, 0xFFFFFFFF, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        tlp.setMarginStart(U.dp(this, 6));
        bar.addView(title, tlp);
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

        Store.addListener(onData);
        if (Store.lastSync == 0) Store.refresh(null);
        if (Store.can("accounts")) loadExpenses();
        render();
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    // ------------------------------------------------------------ المصروفات

    void loadExpenses() {
        if (loading) return;
        boolean fresh = expenses != null && System.currentTimeMillis() - expensesAt < 10 * 60 * 1000L;
        if (fresh) return;
        loading = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                List<Map<String, Object>> got = null;
                String error = "";
                try {
                    got = Fb.listAll("expenses");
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

    void setPeriod(int p) {
        period = p;
        String today = U.todayISO();
        if (p == P_TODAY) { from = today; to = today; }
        else if (p == P_YESTERDAY) { from = U.addDays(today, -1); to = from; }
        else if (p == P_WEEK) { from = U.addDays(today, -6); to = today; }
        else if (p == P_MONTH) { from = today.substring(0, 8) + "01"; to = today; }
        render();
    }

    String periodLabel() {
        if (period == P_TODAY) return "النهاردة · " + U.dmy(from);
        if (period == P_YESTERDAY) return "امبارح · " + U.dmy(from);
        if (period == P_WEEK) return "آخر 7 أيام · " + U.dmy(from) + " ← " + U.dmy(to);
        if (period == P_MONTH) return "الشهر · " + U.dmy(from) + " ← " + U.dmy(to);
        return U.dmy(from) + " ← " + U.dmy(to);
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
        body.addView(c, lp);
        return c;
    }

    void render() {
        if (body == null) return;
        body.removeAllViews();

        if (!Store.can("accounts")) {
            LinearLayout c = card();
            c.addView(U.tv(this, "التقرير للمدير بس", 16, 0xFF0F1B24, true));
            c.addView(U.tv(this, "المساعدين مش بيشوفوا أي مبالغ — نفس قاعدة صفحة الويب.", 13, 0xFF5C6B77, false));
            return;
        }

        // اختيار الفترة
        LinearLayout chips = new LinearLayout(this);
        chips.setOrientation(LinearLayout.HORIZONTAL);
        chips.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = U.dp(this, 8);
        body.addView(chips, clp);
        String[] names = {"النهاردة", "امبارح", "7 أيام", "الشهر", "مخصص"};
        for (int i = 0; i < names.length; i++) {
            final int p = i;
            Button btn = new Button(this);
            btn.setText(names[i]);
            btn.setAllCaps(false);
            btn.setTextSize(13);
            boolean on = period == i;
            btn.setBackgroundResource(on ? R.drawable.bg_btn_primary : R.drawable.bg_btn_ghost);
            btn.setTextColor(on ? 0xFFFFFFFF : 0xFF0F1B24);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(this, 40), 1);
            if (i > 0) lp.setMarginStart(U.dp(this, 6));
            chips.addView(btn, lp);
            btn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (p == P_CUSTOM) { pickCustom(); return; }
                    setPeriod(p);
                }
            });
        }

        tvRange = U.tv(this, periodLabel(), 13, 0xFF5C6B77, true);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.bottomMargin = U.dp(this, 8);
        body.addView(tvRange, rlp);

        // الحسابات
        List<Map<String, Object>> pays = new ArrayList<>();
        List<Map<String, Object>> exps = new ArrayList<>();
        double collected = 0, expTotal = 0, services = 0;
        int visitsCount = 0;
        for (Map<String, Object> p : Store.get("payments")) {
            if (!inRange(U.s(p, "date"))) continue;
            pays.add(p);
            collected += U.n(p, "amount");
        }
        for (Map<String, Object> v : Store.get("visits")) {
            if (!inRange(U.s(v, "date"))) continue;
            services += U.n(v, "price");
            visitsCount++;
        }
        List<Map<String, Object>> expList = expenses;
        if (expList != null) {
            for (Map<String, Object> e : expList) {
                if (!inRange(U.s(e, "date"))) continue;
                exps.add(e);
                expTotal += U.n(e, "amount");
            }
        }
        collected = U.round2(collected);
        expTotal = U.round2(expTotal);
        services = U.round2(services);
        double net = U.round2(collected - expTotal);

        // المتأخرات: رصيد موجب على مريض مش في متابعة (قاعدة الدكتور: اللي في متابعة مش مديون)
        double outstanding = 0;
        int debtors = 0;
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = U.s(p, "id");
            if (inFollowup(pid)) continue;
            double bal = Store.balance(pid);
            if (bal > 0.001) { outstanding += bal; debtors++; }
        }
        outstanding = U.round2(outstanding);

        LinearLayout sum = card();
        LinearLayout row1 = new LinearLayout(this);
        row1.setOrientation(LinearLayout.HORIZONTAL);
        row1.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sum.addView(row1);
        row1.addView(stat("المحصل", U.money(collected), 0xFF15803D, pays.size() + " دفعة"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row1.addView(stat("المصروفات", U.money(expTotal), 0xFFD92D20, exps.size() + " مصروف"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout row2 = new LinearLayout(this);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams l2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        l2.topMargin = U.dp(this, 12);
        sum.addView(row2, l2);
        row2.addView(stat("الصافي", U.money(net), net >= 0 ? 0xFF0F1B24 : 0xFFD92D20, "المحصل − المصروفات"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row2.addView(stat("المتأخرات", U.money(outstanding), outstanding > 0.001 ? 0xFFD92D20 : 0xFF15803D, debtors == 0 ? "مفيش متأخرات" : "على " + debtors + " مريض"), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        if (expenses == null) {
            LinearLayout c = card();
            c.addView(U.tv(this, "المصروفات", 14, 0xFF0F1B24, true));
            c.addView(U.tv(this, loading ? "بيحمّل المصروفات من السحابة…"
                    : expensesErr.isEmpty() ? "المصروفات مش محمّلة — دوس تحديث." : "المصروفات مجتش: " + expensesErr,
                    13, 0xFF5C6B77, false));
            Button again = new Button(this);
            again.setText("تحميل المصروفات");
            again.setAllCaps(false);
            again.setBackgroundResource(R.drawable.bg_btn_soft);
            again.setTextColor(0xFF0F766E);
            again.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { loadExpenses(); render(); }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = U.dp(this, 8);
            c.addView(again, alp);
        }

        LinearLayout work = card();
        work.addView(U.tv(this, "الشغل في الفترة", 15, 0xFF0F1B24, true));
        work.addView(line("الخدمات المسجلة", visitsCount + " زيارة", U.money(services)));
        work.addView(line("عدد الدفعات", pays.size() + "", U.money(collected)));

        // الدفعات في الفترة — الأحدث الأول
        Collections.sort(pays, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        LinearLayout pc = card();
        pc.addView(U.tv(this, "الدفعات في الفترة (" + pays.size() + ")", 15, 0xFF0F1B24, true));
        if (pays.isEmpty()) {
            pc.addView(U.tv(this, "مفيش دفعات في الفترة دي.", 13, 0xFF5C6B77, false));
        } else {
            int n = Math.min(pays.size(), 60);
            for (int i = 0; i < n; i++) {
                Map<String, Object> p = pays.get(i);
                String sub = U.dmy(U.s(p, "date")) + " · " + U.s(p, "method");
                String note = U.s(p, "note");
                if (!note.isEmpty()) sub = sub + " · " + note;
                pc.addView(line(Store.patientName(U.s(p, "patientId")), sub, U.money(U.n(p, "amount"))));
            }
            if (pays.size() > n) pc.addView(U.tv(this, "وفيه " + (pays.size() - n) + " دفعة كمان", 12, 0xFF5C6B77, false));
        }

        // المصروفات في الفترة
        Collections.sort(exps, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        LinearLayout ec = card();
        ec.addView(U.tv(this, "المصروفات في الفترة (" + exps.size() + ")", 15, 0xFF0F1B24, true));
        if (exps.isEmpty()) {
            ec.addView(U.tv(this, expenses == null ? "المصروفات لسه متحملتش." : "مفيش مصروفات في الفترة دي.", 13, 0xFF5C6B77, false));
        } else {
            int n = Math.min(exps.size(), 60);
            for (int i = 0; i < n; i++) {
                Map<String, Object> e = exps.get(i);
                String cat = U.s(e, "category");
                String sub = U.dmy(U.s(e, "date"));
                String note = U.s(e, "note");
                if (!note.isEmpty()) sub = sub + " · " + note;
                ec.addView(line(cat.isEmpty() ? "مصروف" : cat, sub, U.money(U.n(e, "amount"))));
            }
            if (exps.size() > n) ec.addView(U.tv(this, "وفيه " + (exps.size() - n) + " مصروف كمان", 12, 0xFF5C6B77, false));
        }

        Button refresh = new Button(this);
        refresh.setText("تحديث من السحابة");
        refresh.setAllCaps(false);
        refresh.setBackgroundResource(R.drawable.bg_btn_soft);
        refresh.setTextColor(0xFF0F766E);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(ReportActivity.this, "بنجدد من السحابة…");
                Store.refresh(null);
                loadExpenses();
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(this, 4);
        body.addView(refresh, blp);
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
        c.addView(U.tv(this, label, 12, 0xFF5C6B77, false));
        TextView v = U.tv(this, value, 17, color, true);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        c.addView(v);
        if (hint != null && !hint.isEmpty()) c.addView(U.tv(this, hint, 11, 0xFF5C6B77, false));
        return c;
    }

    View line(String title, String sub, String amount) {
        View row = getLayoutInflater().inflate(R.layout.item_row, null);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        ((TextView) row.findViewById(R.id.tvAmount)).setText(amount);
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
}
