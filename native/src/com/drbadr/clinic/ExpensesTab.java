package com.drbadr.clinic;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * المصروفات (#/expenses) — نفس ترتيب صفحة الويب: عنوان الصفحة + «+ مصروف جديد»،
 * فلتر الشهر، وإجمالي الشهر، وبعدها قايمة المصروفات بالأنواع.
 * نفس مجموعة expenses ونفس مستند العيادة للأنواع (ExpenseCats).
 */
public class ExpensesTab extends Tab {

    private final MainActivity host;
    View root;
    LinearLayout col;

    static List<Map<String, Object>> rows = null;
    static long at = 0;
    static boolean loading = false;
    static String err = "";
    String month = U.todayISO().substring(0, 7);

    public ExpensesTab(MainActivity h) {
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

        int pad = U.dp(host, 12);

        // عنوان الصفحة + «+ مصروف جديد»
        LinearLayout head = Skin.row(host);
        head.addView(Skin.pageTitle(host, "المصروفات"));
        head.addView(Skin.spacer(host));
        if (Store.can("expenses")) {
            TextView add = Skin.button(host, "+ مصروف جديد", Skin.BTN_PRIMARY);
            add.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { newExpense(); }
            });
            head.addView(add);
        }
        col.addView(head);

        // فلتر الشهر + الإجمالي
        LinearLayout card = Skin.card(host);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.topMargin = U.dp(host, 12);
        col.addView(card, clp);

        LinearLayout row = Skin.row(host);
        TextView prev = Skin.smallButton(host, "‹ الشهر اللي فات", Skin.BTN_GHOST);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { month = prevMonth(month); update(); }
        });
        TextView lbl = Skin.smallButton(host, monthLabel(month), Skin.BTN_GHOST);
        TextView next = Skin.smallButton(host, "الشهر اللي جاي ›", Skin.BTN_GHOST);
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { month = nextMonth(month); update(); }
        });
        row.addView(prev);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        mlp.setMargins(U.dp(host, 6), 0, U.dp(host, 6), 0);
        row.addView(lbl, mlp);
        row.addView(next);
        card.addView(row);

        List<Map<String, Object>> list = rows;
        if (list == null) {
            card.addView(Skin.text(host, loading ? "بيحمّل المصروفات من السحابة…" : "المصروفات مش محمّلة — دوس تحديث فوق.",
                    12.5f, Skin.MUTED, false));
            if (!loading && (rows == null || System.currentTimeMillis() - at > 60000)) load();
            return;
        }

        double total = 0;
        int count = 0;
        for (Map<String, Object> e : list) {
            if (U.s(e, "date").startsWith(month)) { total += U.n(e, "amount"); count++; }
        }
        LinearLayout sum = Skin.row(host);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = U.dp(host, 10);
        sum.addView(Skin.text(host, "إجمالي الشهر", 13, Skin.MUTED, true));
        sum.addView(Skin.spacer(host));
        sum.addView(Skin.text(host, U.money(total), 16, Skin.DANGER, true));
        card.addView(sum, slp);
        card.addView(Skin.text(host, count + " مصروف", 11.5f, Skin.MUTED, false));

        // القايمة
        List<Map<String, Object>> shown = new ArrayList<>();
        for (Map<String, Object> e : list) if (U.s(e, "date").startsWith(month)) shown.add(e);
        Collections.sort(shown, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(b, "date").compareTo(U.s(a, "date"));
            }
        });

        LinearLayout listCard = Skin.card(host);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = U.dp(host, 12);
        col.addView(listCard, llp);

        if (shown.isEmpty()) {
            listCard.addView(Skin.text(host, "مفيش مصروفات في الشهر ده.", 13, Skin.MUTED, false));
            return;
        }
        for (int i = 0; i < shown.size(); i++) {
            final Map<String, Object> e = shown.get(i);
            LinearLayout r = Skin.row(host);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.topMargin = U.dp(host, i == 0 ? 0 : 10);

            LinearLayout texts = new LinearLayout(host);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.addView(Skin.text(host, U.s(e, "category").isEmpty() ? "أخرى" : U.s(e, "category"), 14, Skin.TEXT, true));
            String note = U.s(e, "note");
            texts.addView(Skin.text(host, U.dmy(U.s(e, "date")) + (note.isEmpty() ? "" : " · " + note), 11.5f, Skin.MUTED, false));
            r.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r.addView(Skin.text(host, U.money(U.n(e, "amount")), 14, Skin.DANGER, true));
            listCard.addView(r, rlp);
        }
    }

    /** نافذة «مصروف جديد»: النوع من ExpenseCats، والمبلغ والتاريخ وملاحظات */
    void newExpense() {
        final List<String> cats = ExpenseCats.all();
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(host, 18), U.dp(host, 8), U.dp(host, 18), 0);

        final android.widget.Spinner sp = new android.widget.Spinner(host);
        sp.setAdapter(new android.widget.ArrayAdapter<>(host,
                android.R.layout.simple_spinner_dropdown_item, cats));
        box.addView(Skin.fieldLabel(host, "النوع"));
        box.addView(sp);

        final android.widget.EditText amount = Dlg.field(host, "المبلغ", "", box);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final android.widget.EditText note = Dlg.field(host, "ملاحظات", "", box);

        new android.app.AlertDialog.Builder(host)
                .setTitle("مصروف جديد")
                .setView(box)
                .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        double amt = U.num(amount.getText().toString());
                        if (amt <= 0) { U.toast(host, "اكتب المبلغ"); return; }
                        Object sel = sp.getSelectedItem();
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("category", sel == null ? "أخرى" : sel.toString());
                        rec.put("amount", U.round2(amt));
                        rec.put("date", U.todayISO());
                        rec.put("note", note.getText().toString().trim());
                        rec.put("by", Store.myName());
                        rec.put("createdAt", U.isoNow());
                        final String id = U.newId("exp");
                        Store.create("expenses", id, rec, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(host, "المصروف متحفظش: " + error); return; }
                                U.toast(host, "المصروف اتسجل");
                                rows = null;
                                update();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void load() {
        loading = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                List<Map<String, Object>> got = null;
                String e = null;
                try {
                    got = Fb.listAll("expenses");
                } catch (Exception ex) {
                    e = Fb.errMsg(ex);
                }
                final List<Map<String, Object>> fg = got;
                final String fe = e;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        loading = false;
                        at = System.currentTimeMillis();
                        if (fg != null) { rows = fg; err = ""; } else err = fe;
                        update();
                    }
                });
            }
        });
    }

    static String monthLabel(String ym) {
        if (ym == null || ym.length() < 7) return "";
        String[] m = {"يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"};
        try {
            int i = Integer.parseInt(ym.substring(5, 7)) - 1;
            return m[i] + " " + ym.substring(0, 4);
        } catch (Exception e) { return ym; }
    }

    static String prevMonth(String ym) {
        try {
            int y = Integer.parseInt(ym.substring(0, 4)), m = Integer.parseInt(ym.substring(5, 7));
            m--;
            if (m == 0) { m = 12; y--; }
            return y + "-" + (m < 10 ? "0" + m : String.valueOf(m));
        } catch (Exception e) { return ym; }
    }

    static String nextMonth(String ym) {
        try {
            int y = Integer.parseInt(ym.substring(0, 4)), m = Integer.parseInt(ym.substring(5, 7));
            m++;
            if (m == 13) { m = 1; y++; }
            return y + "-" + (m < 10 ? "0" + m : String.valueOf(m));
        } catch (Exception e) { return ym; }
    }
}
