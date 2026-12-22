package com.drbadr.clinic;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.graphics.Typeface;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * تاب المديونيات / الحسابات · الشاشة اللي المدير بيشتغل منها على الفلوس.
 *
 * بيعرض لكل مريض عليه فلوس: الرصيد، وتقسيمه بين «الباقي من الزيارة الحالية» و«الباقي من زيارات قديمة»،
 * وقاعدة الدكتور: المريض اللي لسه في متابعة مفتوحة مش مديونية · بيتحسب في خانة المتابعة لوحده،
 * ومش بيتحسب في إجمالي المديونيات ولا في المتأخرين.
 *
 * الأرقام كلها بنفس حساب صفحة الويب بالحرف:
 *   charges  = مجموع visits.price
 *   paid     = مجموع payments.amount
 *   discounts= مجموع discounts.amount
 *   balance  = charges - paid - discounts
 *   curNet   = (سعر الزيارة الأخيرة قبل الخصم - خصم الزيارة)
 *   olderNet = charges - curNet
 *   carried  = max(0, min(balance, olderNet - paid))     ← القديم بيتسدد الأول
 *   cur      = balance - carried                          ← الباقي من الزيارة الحالية
 *   متأخر    = عدّى عليه win يوم من آخر حركة (أو من يوم قفل المتابعة لو ده بعد آخر حركة)
 *
 * كل مبلغ في الشاشة تحت Store.can("accounts") · المساعد ميشوفش أي رقم.
 * مفيش سحب دوري: البيانات من ذاكرة Store اللي بتتحمل عند فتح التطبيق + زرار التحديث.
 */
public class DebtsTab extends Tab {

    // ألوان التطبيق (نفس قيم res/values/colors.xml)
    static final int C_TEXT = Skin.TEXT;
    static final int C_MUTED = Skin.MUTED;
    static final int C_DANGER = Skin.DANGER;
    static final int C_OK = Skin.OK;
    static final int C_WARN = Skin.WARN;
    static final int C_PRIMARY = Skin.PRIMARY_DARK;
    static final int C_LINE = Skin.LINE;

    static final int F_ALL = 0, F_OVERDUE = 1, F_FU = 2, F_CREDIT = 3;
    static final String[] FILTER_NAMES = {"الكل", "متأخرين", "متابعة", "لهم رصيد"};

    View root;
    TextView tvTotal, tvTotalHint, tvCur, tvOld, tvMonth, tvMonthHint;
    TextView tvOverdueLbl, tvOverdue, tvOverdueHint, tvFuLbl, tvFu, tvFuHint;
    TextView tvEmpty;
    final TextView[] chips = new TextView[4];
    ListView lv;
    DebtAdapter ad;

    int filter = F_ALL;
    int win = 7;

    final List<Item> rows = new ArrayList<>();

    public DebtsTab(MainActivity host) {
        super(host);
    }

    // ------------------------------------------------------------ زرار التاب في شريط التنقل

    /** زرار التاب: الأيقونة والنص، عشان الشل يلوّنهم لما التاب يتفتح */
    public static class Nav {
        public final LinearLayout cell;
        public final android.widget.ImageView icon;
        public final TextView label;

        Nav(LinearLayout cell, android.widget.ImageView icon, TextView label) {
            this.cell = cell;
            this.icon = icon;
            this.label = label;
        }
    }

    /**
     * الشل (MainActivity) بينده الدالة دي عشان يضيف زرار «المديونيات» في navBar
     * (المكان في activity_main.xml جاهز لأي تاب جديد) · من غير ما الشكل يتعدل.
     */
    public static Nav navItem(MainActivity host) {
        LinearLayout cell = new LinearLayout(host);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(Gravity.CENTER);
        android.util.TypedValue tvAttr = new android.util.TypedValue();
        if (host.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tvAttr, true) && tvAttr.resourceId != 0) {
            cell.setBackgroundResource(tvAttr.resourceId);
        }

        android.widget.ImageView ic = new android.widget.ImageView(host);
        ic.setImageResource(R.drawable.ic_debts);
        ic.setColorFilter(C_MUTED);
        ic.setContentDescription("المديونيات");
        cell.addView(ic, new LinearLayout.LayoutParams(U.dp(host, 22), U.dp(host, 22)));

        TextView lb = U.tv(host, "المديونيات", 11, C_MUTED, false);
        cell.addView(lb);

        return new Nav(cell, ic, lb);
    }

    // ------------------------------------------------------------ مريض في القايمة

    static class Item {
        String pid, name, last;
        double bal, cur, carried;
        boolean fu, overdue;
        int days;
    }

    // ------------------------------------------------------------ الشكل

    @Override
    public View build() {
        if (root != null) return root;

        FrameLayout frame = new FrameLayout(host);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        // الفلوس دي صلاحية المدير · نفس قاعدة صفحة الويب
        if (!Store.can("accounts")) {
            LinearLayout gate = new LinearLayout(host);
            gate.setOrientation(LinearLayout.VERTICAL);
            gate.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            gate.setPadding(U.dp(host, 12), U.dp(host, 12), U.dp(host, 12), U.dp(host, 12));
            LinearLayout gcard = new LinearLayout(host);
            gcard.setOrientation(LinearLayout.VERTICAL);
            gcard.setBackgroundResource(R.drawable.bg_card);
            gcard.setPadding(U.dp(host, 16), U.dp(host, 16), U.dp(host, 16), U.dp(host, 16));
            gcard.addView(U.tv(host, "الفلوس دي صلاحية المدير", 16, C_TEXT, true));
            gcard.addView(U.tv(host, "المديونيات والأرصدة مش بتظهر للمساعدين · نفس قاعدة صفحة الويب.", 13, C_MUTED, false));
            gate.addView(gcard);
            frame.addView(gate, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root = frame;
            return root;
        }

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), 0);

        // ------------------------------------------------ بطاقة الإجماليات
        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(U.dp(host, 14), U.dp(host, 12), U.dp(host, 14), U.dp(host, 12));
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout top = new LinearLayout(host);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout big = new LinearLayout(host);
        big.setOrientation(LinearLayout.VERTICAL);
        big.addView(U.tv(host, "إجمالي المديونيات", 12, C_MUTED, false));
        tvTotal = U.tv(host, "0 ج.م", 21, C_DANGER, true);
        tvTotal.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        big.addView(tvTotal);
        tvTotalHint = U.tv(host, "", 11, C_MUTED, false);
        big.addView(tvTotalHint);
        top.addView(big, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Button pay = new Button(host);
        pay.setText("+ تسجيل دفعة");
        pay.setAllCaps(false);
        pay.setTextSize(13);
        pay.setBackgroundResource(R.drawable.bg_btn_soft);
        pay.setTextColor(C_PRIMARY);
        pay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!Store.can("accounts")) { U.toast(host, "الفلوس دي صلاحية المدير"); return; }
                Dlg.pickPatient(host, new Dlg.Picked() {
                    @Override public void onPick(String pid) {
                        PaymentsTab.payment(host, pid, null);
                    }
                });
            }
        });
        top.addView(pay, new LinearLayout.LayoutParams(U.dp(host, 118), U.dp(host, 42)));
        card.addView(top);

        // الباقي من الزيارة الحالية / الباقي من زيارات قديمة / محصّل الشهر
        LinearLayout mid = new LinearLayout(host);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams midLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        midLp.topMargin = U.dp(host, 10);
        card.addView(mid, midLp);

        LinearLayout cCur = mini("من الزيارة الحالية");
        tvCur = (TextView) cCur.getChildAt(1);
        mid.addView(cCur, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout cOld = mini("من زيارات قديمة");
        tvOld = (TextView) cOld.getChildAt(1);
        mid.addView(cOld, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout cMonth = mini("محصّل الشهر");
        tvMonth = (TextView) cMonth.getChildAt(1);
        tvMonthHint = (TextView) cMonth.getChildAt(2);
        mid.addView(cMonth, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        card.addView(divider());

        // متأخرين / في المتابعة
        LinearLayout low = new LinearLayout(host);
        low.setOrientation(LinearLayout.HORIZONTAL);
        low.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lowLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lowLp.topMargin = U.dp(host, 8);
        card.addView(low, lowLp);

        LinearLayout cOver = new LinearLayout(host);
        cOver.setOrientation(LinearLayout.VERTICAL);
        tvOverdueLbl = U.tv(host, "متأخرين 7 يوم+", 12, C_MUTED, false);
        cOver.addView(tvOverdueLbl);
        tvOverdue = U.tv(host, "0", 16, C_WARN, true);
        tvOverdue.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        cOver.addView(tvOverdue);
        tvOverdueHint = U.tv(host, "محتاجين تنبيه", 11, C_MUTED, false);
        cOver.addView(tvOverdueHint);
        low.addView(cOver, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        LinearLayout cFu = new LinearLayout(host);
        cFu.setOrientation(LinearLayout.VERTICAL);
        tvFuLbl = U.tv(host, "في المتابعة", 12, C_MUTED, false);
        cFu.addView(tvFuLbl);
        tvFu = U.tv(host, "0", 16, C_PRIMARY, true);
        tvFu.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        cFu.addView(tvFu);
        tvFuHint = U.tv(host, "مش مديونية لسه", 11, C_MUTED, false);
        cFu.addView(tvFuHint);
        low.addView(cFu, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        col.addView(card);

        // ------------------------------------------------ شرائح الفلتر
        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams barLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        barLp.topMargin = U.dp(host, 10);
        col.addView(bar, barLp);

        for (int i = 0; i < 4; i++) {
            final int f = i;
            TextView b = new TextView(host);
            b.setText(FILTER_NAMES[i]);
            b.setTextSize(12);
            b.setGravity(android.view.Gravity.CENTER);
            b.setMaxLines(1);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setBackgroundResource(R.drawable.bg_btn_soft);
            b.setTextColor(C_PRIMARY);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    filter = f;
                    update();
                }
            });
            chips[i] = b;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(host, 36), 1);
            lp.setMarginStart(i == 0 ? 0 : U.dp(host, 6));
            bar.addView(b, lp);
        }

        // ------------------------------------------------ القايمة
        FrameLayout box = new FrameLayout(host);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, U.dp(host, 10), 0, U.dp(host, 12));
        lv.setClipToPadding(false);
        lv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ad = new DebtAdapter();
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                if (pos < 0 || pos >= rows.size()) return;
                PatientActivity.open(host, rows.get(pos).pid);
            }
        });
        box.addView(lv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tvEmpty = U.tv(host, "", 14, C_MUTED, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(U.dp(host, 24), U.dp(host, 36), U.dp(host, 24), U.dp(host, 24));
        tvEmpty.setVisibility(View.GONE);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.TOP;
        box.addView(tvEmpty, elp);

        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        boxLp.topMargin = U.dp(host, 4);
        col.addView(box, boxLp);

        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        root = frame;
        return root;
    }

    /** عمود صغير: عنوان + رقم + سطر توضيحي */
    LinearLayout mini(String label) {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(U.tv(host, label, 11, C_MUTED, false));
        TextView v = U.tv(host, "0 ج.م", 15, C_TEXT, true);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        c.addView(v);
        TextView h = U.tv(host, "", 10, C_MUTED, false);
        c.addView(h);
        return c;
    }

    View divider() {
        View v = new View(host);
        v.setBackgroundColor(C_LINE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, U.dp(host, 0.5f)));
        lp.topMargin = U.dp(host, 10);
        v.setLayoutParams(lp);
        return v;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (root == null || lv == null) return;
        if (!Store.can("accounts")) return;

        win = overdueDays();
        final String today = U.todayISO();
        Calc k = compute(win, today);

        // ------------------------------------------------ الإجماليات
        tvTotal.setText(U.money(k.totalDebt));
        StringBuilder th = new StringBuilder();
        th.append(k.debtors == 0 ? "مفيش حد عليه فلوس" : k.debtors == 1 ? "مريض واحد عليه فلوس" : k.debtors + " مريض عليهم فلوس");
        if (k.fuDebtors > 0) th.append(" · ").append(k.fuDebtors).append(" في المتابعة (مش محسوبين)");
        tvTotalHint.setText(th.toString());

        tvCur.setText(U.money(k.curTotal));
        tvOld.setText(U.money(k.carriedTotal));
        String ym = today.length() >= 7 ? today.substring(0, 7) : today;
        tvMonth.setText(U.money(Store.paidInMonth(ym)));
        tvMonthHint.setText(paymentsInMonth(ym) + " دفعة");

        tvOverdueLbl.setText("متأخرين " + win + " يوم+");
        tvOverdue.setText(String.valueOf(k.overdueCount));
        tvOverdueHint.setText(k.overdueCount == 0 ? "مفيش متأخرين" : U.money(k.overdueSum) + " محتاجة تنبيه");

        tvFu.setText(String.valueOf(k.fuDebtors));
        tvFuHint.setText(k.fuDebtors == 0 ? "مفيش حد في متابعة" : U.money(k.fuTotal) + " بعد المتابعة");

        // ------------------------------------------------ الشرائح
        paintChip(0, F_ALL, k.items.size());
        paintChip(1, F_OVERDUE, k.overdueCount);
        paintChip(2, F_FU, k.fuDebtors);
        paintChip(3, F_CREDIT, k.creditCount);

        // ------------------------------------------------ القايمة
        List<Item> shown = new ArrayList<>();
        for (Item it : k.items) {
            if (filter == F_OVERDUE && !it.overdue) continue;
            if (filter == F_FU && !(it.fu && it.bal > 0.001)) continue;
            if (filter == F_CREDIT && it.bal > -0.001) continue;
            shown.add(it);
        }
        if (filter == F_OVERDUE) {
            Collections.sort(shown, new Comparator<Item>() {
                @Override public int compare(Item a, Item b) { return b.days - a.days; }
            });
        } else if (filter == F_CREDIT) {
            Collections.sort(shown, new Comparator<Item>() {
                @Override public int compare(Item a, Item b) { return Double.compare(a.bal, b.bal); }
            });
        } else {
            // نفس ترتيب صفحة الويب: الأكبر مديونية الأول
            Collections.sort(shown, new Comparator<Item>() {
                @Override public int compare(Item a, Item b) { return Double.compare(b.bal, a.bal); }
            });
        }
        rows.clear();
        rows.addAll(shown);
        ad.notifyDataSetChanged();

        // ------------------------------------------------ الحالة الفاضية
        if (rows.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (!Store.ok && !Store.err.isEmpty()) tvEmpty.setText("مش قادر أوصل للسحابة: " + Store.err);
            else if (Store.lastSync == 0) tvEmpty.setText("بيتم التحميل من السحابة…");
            else if (Store.get("patients").isEmpty()) tvEmpty.setText("مفيش مرضى لسه.\nالمريض بيتضاف أول ما تعمل حجز جديد.");
            else if (filter == F_OVERDUE) tvEmpty.setText("مفيش حد متأخر " + win + " يوم · كله بيتابع في ميعاده.");
            else if (filter == F_FU) tvEmpty.setText("مفيش حد عليه فلوس في متابعة.");
            else if (filter == F_CREDIT) tvEmpty.setText("مفيش حد ليه رصيد عند العيادة.");
            else tvEmpty.setText("مفيش أرصدة مفتوحة. كل المرضى مسددين.");
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------ الحساب (من غير واجهة · يتختبر لوحده)

    static class Calc {
        final List<Item> items = new ArrayList<>();
        double totalDebt, curTotal, carriedTotal, fuTotal, overdueSum;
        int debtors, fuDebtors, overdueCount, creditCount;
    }

    /**
     * كل أرقام الشاشة من ذاكرة Store. دالة صافية: مفيش فيها أي حاجة من الواجهة،
     * عشان تتقارن بأرقام صفحة الويب على نفس البيانات.
     */
    static Calc compute(int win, String today) {
        Calc k = new Calc();

        Map<String, Double> ch = new HashMap<>(), pd = new HashMap<>(), dc = new HashMap<>();
        Map<String, String> lastAct = new HashMap<>();
        Map<String, Map<String, Object>> curVisit = new HashMap<>();

        for (Map<String, Object> v : Store.get("visits")) {
            String pid = U.s(v, "patientId");
            ch.put(pid, (ch.containsKey(pid) ? ch.get(pid) : 0) + U.n(v, "price"));
            String d = U.s(v, "date");
            String cur = lastAct.get(pid);
            if (cur == null || d.compareTo(cur) > 0) lastAct.put(pid, d);
            // الزيارة الحالية = الأحدث (تاريخ، وبعدين وقت التسجيل) · زي صفحة الويب
            Map<String, Object> best = curVisit.get(pid);
            if (best == null || newer(v, best)) curVisit.put(pid, v);
        }
        for (Map<String, Object> p : Store.get("payments")) {
            String pid = U.s(p, "patientId");
            pd.put(pid, (pd.containsKey(pid) ? pd.get(pid) : 0) + U.n(p, "amount"));
            String d = U.s(p, "date");
            String cur = lastAct.get(pid);
            if (cur == null || d.compareTo(cur) > 0) lastAct.put(pid, d);
        }
        for (Map<String, Object> d : Store.get("discounts")) {
            String pid = U.s(d, "patientId");
            dc.put(pid, (dc.containsKey(pid) ? dc.get(pid) : 0) + U.n(d, "amount"));
        }

        for (Map<String, Object> p : Store.get("patients")) {
            String pid = U.s(p, "id");
            double c1 = ch.containsKey(pid) ? ch.get(pid) : 0;
            double p1 = pd.containsKey(pid) ? pd.get(pid) : 0;
            double d1 = dc.containsKey(pid) ? dc.get(pid) : 0;
            double bal = U.round2(c1 - p1 - d1);
            if (Math.abs(bal) <= 0.001) continue;   // زي صفحة الويب: الأرصدة المقفولة مش في القايمة

            Item it = new Item();
            it.pid = pid;
            it.name = U.s(p, "name");
            it.bal = bal;
            it.last = lastAct.get(pid);
            it.fu = PaymentsTab.inFollowup(pid);

            // تقسيم الرصيد: القديم بيتسدد الأول، والباقي من الزيارة الحالية
            Map<String, Object> cv = curVisit.get(pid);
            double curNet = cv == null ? 0 : U.round2(U.n(cv, "price")); // السعر في الزيارة صافي بعد الخصم
            double olderNet = U.round2(c1 - curNet);
            it.carried = Math.max(0, Math.min(bal, U.round2(olderNet - p1)));
            it.cur = U.round2(bal - it.carried);

            if (bal > 0.001) {
                if (it.fu) {
                    k.fuDebtors++;
                    k.fuTotal += bal;
                } else {
                    k.debtors++;
                    k.totalDebt += bal;
                    k.curTotal += it.cur;
                    k.carriedTotal += it.carried;
                    // المتأخر: عدّى عليه win يوم من آخر حركة (أو من يوم قفل المتابعة لو ده بعدها)
                    String closed = followupClosedOn(pid);
                    String since = closed != null && !closed.isEmpty() && (it.last == null || closed.compareTo(it.last) > 0)
                            ? closed : it.last;
                    it.days = since == null || since.isEmpty() ? 0 : daysBetween(since, today);
                    if (it.days >= win) {
                        it.overdue = true;
                        k.overdueCount++;
                        k.overdueSum += bal;
                    }
                }
            } else {
                k.creditCount++;
            }
            k.items.add(it);
        }

        k.totalDebt = U.round2(k.totalDebt);
        k.curTotal = U.round2(k.curTotal);
        k.carriedTotal = U.round2(k.carriedTotal);
        k.fuTotal = U.round2(k.fuTotal);
        k.overdueSum = U.round2(k.overdueSum);
        return k;
    }

    void paintChip(int idx, int f, int count) {
        TextView b = chips[idx];
        if (b == null) return;
        boolean on = filter == f;
        b.setText(count > 0 ? FILTER_NAMES[idx] + " " + count : FILTER_NAMES[idx]);
        b.setBackgroundResource(on ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
        b.setTextColor(on ? Skin.SURFACE : C_PRIMARY);
    }

    // ------------------------------------------------------------ الأدابتر

    class DebtAdapter extends BaseAdapter {

        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            View row = convert;
            if (row == null) {
                row = host.getLayoutInflater().inflate(R.layout.item_row, parent, false);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            }
            Item it = rows.get(pos);

            TextView tvTitle = row.findViewById(R.id.tvTitle);
            TextView tvSub = row.findViewById(R.id.tvSub);
            TextView tvAmount = row.findViewById(R.id.tvAmount);
            TextView tvStatus = row.findViewById(R.id.tvStatus);

            tvTitle.setText(it.name == null || it.name.isEmpty() ? "مريض" : it.name);

            StringBuilder sub = new StringBuilder();
            if (it.bal > 0.001) {
                if (it.cur > 0.001) sub.append("من الزيارة ").append(U.money(it.cur));
                if (it.carried > 0.001) {
                    if (sub.length() > 0) sub.append(" · ");
                    sub.append("قديم ").append(U.money(it.carried));
                }
                if (sub.length() == 0) sub.append("مطلوب ").append(U.money(it.bal));
            } else {
                sub.append("رصيد له");
            }
            if (it.last != null && !it.last.isEmpty()) sub.append(" · آخر حركة ").append(U.dmy(it.last));
            if (it.fu) sub.append(" · مش مديونية (متابعة مفتوحة)");
            tvSub.setText(sub.toString());

            if (it.bal > 0.001) {
                tvAmount.setText(U.money(it.bal));
                tvAmount.setTextColor(C_DANGER);
            } else {
                tvAmount.setText(U.money(-it.bal));
                tvAmount.setTextColor(C_OK);
            }

            String st;
            int stColor = C_MUTED;
            if (it.bal < -0.001) {
                st = "ليه";
                stColor = C_OK;
            } else if (it.fu) {
                st = "بيتابع";
                stColor = C_PRIMARY;
            } else if (it.overdue) {
                st = "متأخر " + it.days + " يوم";
                stColor = C_WARN;
            } else {
                st = "";
            }
            if (st.isEmpty()) tvStatus.setVisibility(View.GONE);
            else {
                tvStatus.setVisibility(View.VISIBLE);
                tvStatus.setText(st);
                tvStatus.setTextColor(stColor);
            }
            return row;
        }
    }

    // ------------------------------------------------------------ الحسابات

    /** عدد الأيام المسموح بيها قبل ما المريض يتعتبر متأخر (نفس إعداد صفحة الويب، والافتراضي 7) */
    int overdueDays() {
        double v = U.n(Store.clinic, "overdueDays");
        if (v <= 0) {
            Object s = Store.clinic == null ? null : Store.clinic.get("settings");
            if (s instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) s;
                v = U.n(m, "overdueDays");
            }
        }
        if (v <= 0) v = 7;
        return (int) Math.round(v);
    }

    /** يوم قفل المتابعة (آخر متابعة اتلغت أو خلصت) · من اليوم ده بيبدأ عدّاد المديونية */
    static String followupClosedOn(String pid) {
        String best = "";
        for (Map<String, Object> f : Store.get("followups")) {
            if (!pid.equals(U.s(f, "patientId"))) continue;
            if (!U.b(f, "done") && !U.b(f, "cancelled")) continue;
            String ts = U.s(f, "cancelledAt");
            if (ts.isEmpty()) ts = U.s(f, "doneAt");
            String d = ts.isEmpty() ? "" : localDate(ts);
            if (!d.isEmpty() && d.compareTo(best) > 0) best = d;
        }
        return best;
    }

    /** وقت زيارة أحدث من وقت زيارة تانية (تاريخ، وبعدين وقت التسجيل) */
    static boolean newer(Map<String, Object> a, Map<String, Object> b) {
        int d = U.s(a, "date").compareTo(U.s(b, "date"));
        if (d != 0) return d > 0;
        return U.s(a, "createdAt").compareTo(U.s(b, "createdAt")) > 0;
    }

    static int daysBetween(String from, String to) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date a = f.parse(from), b = f.parse(to);
            return (int) Math.round((b.getTime() - a.getTime()) / 86400000.0);
        } catch (Exception e) {
            return 0;
        }
    }

    /** تاريخ محلي (yyyy-MM-dd) من وقت ISO · نفس اليوم اللي صفحة الويب بتحسب بيه */
    static String localDate(String iso) {
        String t = iso == null ? "" : iso.trim();
        if (t.length() < 10) return "";
        String[] pats = {"yyyy-MM-dd'T'HH:mm:ss.SSSXXX", "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS", "yyyy-MM-dd'T'HH:mm:ss"};
        for (String pat : pats) {
            try {
                SimpleDateFormat in = new SimpleDateFormat(pat, Locale.US);
                Date d = in.parse(t);
                return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(d);
            } catch (Exception ignored) { }
        }
        return t.substring(0, 10);
    }

    static int paymentsInMonth(String yyyymm) {
        int n = 0;
        for (Map<String, Object> p : Store.get("payments")) {
            if (U.s(p, "date").startsWith(yyyymm)) n++;
        }
        return n;
    }
}
