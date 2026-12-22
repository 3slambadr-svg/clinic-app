package com.drbadr.clinic;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * شاشة المصروفات بالشكل الجديد (نفس ترتيب صفحة الويب) موصولة بالمخزن.
 */
public class ExpensesRoute extends Tab {

    private final Activity a;
    private ExpensesTab ui;
    private View root;
    private Dialog sheet;
    private String month = U.todayISO().substring(0, 7);

    public ExpensesRoute(MainActivity host) {
        super(host);
        a = host;
    }

    @Override
    public View build() {
        if (root != null) return root;

        ui = new ExpensesTab(a, new ExpensesTab.Data() {
            @Override public boolean can(String perm) { return Store.can(perm); }
            @Override public String expenseMonth() { return month; }
            @Override public void setExpenseMonth(String m) { month = m; }

            @Override public List<ExpensesTab.Expense> expenses() {
                List<ExpensesTab.Expense> out = new ArrayList<>();
                for (Map<String, Object> m : Store.get("expenses")) {
                    ExpensesTab.Expense e = new ExpensesTab.Expense(
                            U.s(m, "date"), U.s(m, "category"), U.n(m, "amount"), U.s(m, "note"));
                    e.id = U.s(m, "id");
                    out.add(e);
                }
                return out;
            }

            @Override public List<String> expenseCategories() { return ExpenseCats.all(); }

            @Override public void addExpense(ExpensesTab.Expense e) {
                final String id = U.newId("ex");
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("date", e.date);
                m.put("category", e.category);
                m.put("amount", e.amount);
                m.put("note", e.note == null ? "" : e.note);
                m.put("createdAt", U.isoNow());
                Store.create("expenses", id, m, new Store.After() {
                    @Override public void done(boolean ok, String error) {
                        if (!ok) { U.toast(a, "المصروف متسجلش: " + error); return; }
                        U.toast(a, "المصروف اتسجل");
                        if (ui != null) ui.refresh();
                    }
                });
            }

            @Override public void deleteExpense(String id) {
                Store.remove("expenses", id, new Store.After() {
                    @Override public void done(boolean ok, String error) {
                        if (!ok) { U.toast(a, "ماتمسحش: " + error); return; }
                        if (ui != null) ui.refresh();
                    }
                });
            }

            @Override public void addExpenseCategory(String name) {
                ExpenseCats.add(a, name, new ExpenseCats.Added() {
                    @Override public void done(String saved) { if (ui != null) ui.refresh(); }
                });
            }

            @Override public void removeExpenseCategory(String name) {
                ExpenseCats.remove(a, name, new Runnable() {
                    @Override public void run() { if (ui != null) ui.refresh(); }
                });
            }
        }, new ExpensesTab.Host() {
            @Override public void toast(String text) { U.toast(a, text); }

            @Override public void confirm(String message, final Runnable onYes) {
                new Sheet.Builder(a)
                        .setMessage(message)
                        .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) { onYes.run(); }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }

            @Override public void showSheet(String title, View body) { openSheet(title, body); }

            @Override public void closeSheet() {
                if (sheet != null && sheet.isShowing()) sheet.dismiss();
                sheet = null;
            }
        });

        root = ui.build();
        return root;
    }

    private void dismissSheet() {
        if (sheet != null && sheet.isShowing()) sheet.dismiss();
        sheet = null;
    }

    /** نفس شكل نافذة الصفحة: عنوان + ✕ فوق، والجسم جوّه سكرول */
    private void openSheet(String title, View body) {
        dismissSheet();
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setBackground(Skin.box(Skin.SURFACE, 16, a, Skin.LINE));
        int pad = U.dp(a, 18);
        col.setPadding(pad, pad, pad, pad);

        LinearLayout head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = Skin.text(a, title, 16, Skin.TEXT, true);
        head.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView x = Skin.text(a, "✕", 18, Skin.MUTED, false);
        x.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismissSheet(); }
        });
        head.addView(x);
        col.addView(head);

        ScrollView sc = new ScrollView(a);
        sc.addView(body);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        slp.topMargin = U.dp(a, 10);
        col.addView(sc, slp);

        d.setContentView(col);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        sheet = d;
        d.show();
    }

    @Override
    public void update() {
        if (ui == null) build();
        ui.refresh();
    }
}
