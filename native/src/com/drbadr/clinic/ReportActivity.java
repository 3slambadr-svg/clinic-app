package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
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
        b.setIncludeFontPadding(false);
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

        LinearLayout work = card();
        work.addView(U.tv(this, "الشغل في الفترة", 15, 0xFF0F1B24, true));
        work.addView(line("الخدمات المسجلة", visitsCount + " زيارة", U.money(services)));
        work.addView(line("عدد الدفعات", pays.size() + "", U.money(collected)));

        // ---------------- المصروفات في الفترة (زي صفحة الويب: المصروفات الأول، المدفوعات بعدها)
        Collections.sort(exps, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        LinearLayout ec = card();
        LinearLayout eHead = new LinearLayout(this);
        eHead.setOrientation(LinearLayout.HORIZONTAL);
        eHead.setGravity(Gravity.CENTER_VERTICAL);
        eHead.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ec.addView(eHead);
        eHead.addView(U.tv(this, "المصروفات في الفترة (" + exps.size() + ")", 15, 0xFF0F1B24, true),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (Store.isAdmin()) {
            Button catsBtn = new Button(this);
            catsBtn.setText("الأنواع");
            catsBtn.setAllCaps(false);
            catsBtn.setTextSize(12);
            catsBtn.setBackgroundResource(R.drawable.bg_btn_ghost);
            catsBtn.setTextColor(0xFF0F1B24);
            smallBtn(catsBtn);
            catsBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    ExpenseCats.manageDialog(ReportActivity.this, new Runnable() {
                        @Override public void run() { render(); }
                    });
                }
            });
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(this, 40));
            glp.setMarginStart(U.dp(this, 6));
            eHead.addView(catsBtn, glp);
        }
        if (Store.can("expenses")) {
            Button addExp = new Button(this);
            addExp.setText("+ مصروف");
            addExp.setAllCaps(false);
            addExp.setTextSize(12);
            addExp.setBackgroundResource(R.drawable.bg_btn_soft);
            addExp.setTextColor(0xFF0F766E);
            smallBtn(addExp);
            addExp.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { expenseDialog(null); }
            });
            LinearLayout.LayoutParams aelp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(this, 40));
            aelp.setMarginStart(U.dp(this, 6));
            eHead.addView(addExp, aelp);
        }

        if (expenses == null) {
            ec.addView(U.tv(this, loading ? "بيحمّل المصروفات من السحابة…"
                    : expensesErr.isEmpty() ? "المصروفات مش محمّلة — دوس تحديث."
                    : "المصروفات مش جاية دلوقتي. جرّب «تحميل المصروفات» تحت، ولو فضلت مش جاية اكتبلي.",
                    13, 0xFF5C6B77, false));
            Button again = new Button(this);
            again.setText("تحميل المصروفات");
            again.setAllCaps(false);
            again.setBackgroundResource(R.drawable.bg_btn_soft);
            again.setTextColor(0xFF0F766E);
            again.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { loadExpenses(true); render(); }
            });
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.topMargin = U.dp(this, 8);
            ec.addView(again, alp);
        } else if (exps.isEmpty()) {
            ec.addView(U.tv(this, "مفيش مصروفات في الفترة دي.", 13, 0xFF5C6B77, false));
        } else {
            int n = Math.min(exps.size(), 60);
            for (int i = 0; i < n; i++) {
                final Map<String, Object> e = exps.get(i);
                String cat = U.s(e, "category");
                String sub = U.dmy(U.s(e, "date"));
                String nt = U.s(e, "note");
                if (!nt.isEmpty()) sub = sub + " · " + nt;
                View row = line(cat.isEmpty() ? "مصروف" : cat, sub, U.money(U.n(e, "amount")));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { expenseDialog(e); }
                });
                ec.addView(row);
            }
            if (exps.size() > n) ec.addView(U.tv(this, "وفيه " + (exps.size() - n) + " مصروف كمان", 12, 0xFF5C6B77, false));
        }

        // ---------------- الدفعات في الفترة — الأحدث الأول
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

        Button refresh = new Button(this);
        refresh.setText("تحديث من السحابة");
        refresh.setAllCaps(false);
        refresh.setBackgroundResource(R.drawable.bg_btn_soft);
        refresh.setTextColor(0xFF0F766E);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(ReportActivity.this, "بنجدد من السحابة…");
                Store.refresh(null);
                loadExpenses(true);
            }
        });
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(this, 4);
        body.addView(refresh, blp);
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

        final AlertDialog[] holder = new AlertDialog[1];

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 18), U.dp(this, 8), U.dp(this, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(U.tv(this, "النوع", 12, 0xFF5C6B77, false));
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
        btnDate.setTextColor(0xFF0F1B24);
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
            plusCat.setTextColor(0xFF0F766E);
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

        AlertDialog.Builder b = new AlertDialog.Builder(this)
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
        holder[0].getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                double amt = U.num(amount.getText().toString());
                if (amt <= 0) { U.toast(ReportActivity.this, "اكتب المبلغ"); return; }
                Object sel = sp.getSelectedItem();
                String cat = sel == null ? cats[0] : sel.toString();
                holder[0].dismiss();
                saveExpense(rec, cat, amt, date[0], note.getText().toString().trim());
            }
        });
    }

    void saveExpense(final Map<String, Object> rec, final String category, final double amount,
                     final String date, final String note) {
        final boolean isNew = rec == null;
        final String id = isNew ? U.newId("exp") : U.s(rec, "id");
        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("category", category);
        data.put("amount", U.round2(amount));
        data.put("date", date);
        data.put("note", note);
        if (isNew) data.put("createdAt", U.isoNow());
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    if (isNew) Fb.create("expenses", id, data);
                    else Fb.patch("expenses", id, data);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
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
        });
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
        new AlertDialog.Builder(this)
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
        TextView tvAmt = row.findViewById(R.id.tvAmount);
        tvAmt.setText(amount);
        tvAmt.setGravity(android.view.Gravity.END);
        tvAmt.setMinWidth(U.dp(this, 96));
        tvAmt.setIncludeFontPadding(false);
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
