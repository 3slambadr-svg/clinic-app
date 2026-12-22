package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * أنواع المصروفات: الثابتة زي تطبيق الويب + اللي الدكتور بيضيفها بنفسه.
 * المضافة بتتحفظ في مستند العيادة (clinics/main2 → expenseCats) — نفس المكان اللي الويب بيقرا منه،
 * فاللي يتضاف من الموبايل يظهر في الويب والعكس.
 * الكتابة في مستند العيادة محتاجة صلاحية المدير (نفس قاعدة فايربيز)، فالأزرار بتظهر للمدير بس.
 */
public class ExpenseCats {

    /** نفس EXPENSE_CATS في app.js — متتغيرش من غير الويب */
    public static final String[] FIXED = {"خامات ومستلزمات", "رواتب", "إيجار", "كهربا ومياه",
            "صيانة أجهزة", "إنترنت وتليفون", "مواصلات", "أخرى"};

    public interface Added { void done(String name); }
    public interface Saved { void done(boolean ok, String error); }

    // ------------------------------------------------------------ القراءة

    /** اللي اتضاف من عند الدكتور — زي customExpenseCats في الويب */
    public static List<String> custom() {
        List<String> out = new ArrayList<>();
        Object cs = Store.clinic == null ? null : Store.clinic.get("expenseCats");
        if (cs instanceof List) {
            for (Object o : (List<?>) cs) {
                String c = o == null ? "" : String.valueOf(o).trim();
                if (!c.isEmpty() && !out.contains(c)) out.add(c);
            }
        }
        return out;
    }

    /** كل الأنواع: الثابتة الأول وبعدها المضافة — نفس expenseCats في الويب */
    public static List<String> all() {
        List<String> out = new ArrayList<>();
        for (String c : FIXED) out.add(c);
        for (String c : custom()) if (!out.contains(c)) out.add(c);
        return out;
    }

    public static boolean isFixed(String name) {
        for (String c : FIXED) if (c.equals(name)) return true;
        return false;
    }

    public static boolean exists(String name) {
        String n = name == null ? "" : name.trim();
        for (String c : all()) if (c.trim().equals(n)) return true;
        return false;
    }

    // ------------------------------------------------------------ الكتابة

    /**
     * حفظ قايمة الأنواع في مستند العيادة — PATCH على الحقل expenseCats بس (updateMask)
     * عشان باقي بيانات العيادة (الاسم/العنوان/المواعيد) متتلمسش.
     */
    static void save(final List<String> cats, final Saved cb) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("expenseCats", new ArrayList<Object>(cats));
                    String url = Fb.DOCS + "/clinics/" + Fb.CLINIC + "?updateMask.fieldPaths=expenseCats";
                    JSONObject body = new JSONObject();
                    body.put("fields", Fb.fields(data));
                    Fb.req("PATCH", url, body.toString(), true, true);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) {
                            // من غير إعادة قراءة من السحابة: بنحدّث الذاكرة على طول
                            Store.clinic.put("expenseCats", new ArrayList<Object>(cats));
                            Store.fire();
                        }
                        if (cb != null) cb.done(fe == null, fe);
                    }
                });
            }
        });
    }

    /** إضافة نوع جديد (المدير بس). الاسم المكرر مبيتحفظش — زي الويب */
    public static void add(final Activity a, final String rawName, final Added after) {
        final String name = rawName == null ? "" : rawName.trim();
        if (name.isEmpty()) { U.toast(a, "اكتب اسم النوع"); return; }
        if (!Store.isAdmin()) { U.toast(a, "الأنواع بتتعدل من حساب المدير بس"); return; }
        if (exists(name)) { U.toast(a, "النوع ده موجود بالفعل"); return; }
        List<String> next = custom();
        next.add(name);
        save(next, new Saved() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(a, "النوع متحفظش: " + error); return; }
                U.toast(a, "النوع اتضاف: " + name);
                if (after != null) after.done(name);
            }
        });
    }

    /** شيل نوع من القايمة (المصروفات المسجلة بيه مش بتتأثر) */
    public static void remove(final Activity a, final String name, final Runnable after) {
        if (!Store.isAdmin()) { U.toast(a, "الأنواع بتتعدل من حساب المدير بس"); return; }
        List<String> next = new ArrayList<>();
        for (String c : custom()) if (!c.equals(name)) next.add(c);
        save(next, new Saved() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(a, "النوع ماتشالش: " + error); return; }
                U.toast(a, "النوع اتشال من القايمة");
                if (after != null) after.run();
            }
        });
    }

    // ------------------------------------------------------------ النوافذ

    /** نافذة «نوع مصروف جديد» — نفس اللي في الويب. بعد الحفظ بترجع اسم النوع */
    public static void newDialog(final Activity a, final Added after) {
        if (!Store.isAdmin()) { U.toast(a, "الأنواع بتتعدل من حساب المدير بس"); return; }
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);

        final EditText name = Dlg.field(a, "اسم النوع", "", box);
        name.setHint("مثال: أدوات تعقيم");
        name.setSingleLine(true);

        TextView hint = U.tv(a, "النوع بيتحفظ مع بيانات العيادة، وبيفضل موجود في القايمة بعد كده.",
                12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(a, 8);
        box.addView(hint, hlp);

        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("نوع مصروف جديد")
                .setView(box)
                .setPositiveButton("إضافة النوع", null)
                .setNegativeButton("رجوع", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int w) {
                        // رجوع من غير إضافة: بنرجّع صاحب النافذة عشان يفتح نافذة المصروف تاني بنفس اللي اتكتب
                        if (after != null) after.done(null);
                    }
                })
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String n = name.getText().toString().trim();
                        if (n.isEmpty()) { U.toast(a, "اكتب اسم النوع"); return; }
                        if (exists(n)) { U.toast(a, "النوع ده موجود بالفعل"); return; }
                        d.dismiss();
                        add(a, n, after);
                    }
                });
            }
        });
        d.show();
    }

    /** شاشة الأنواع: كل الأنواع، والمضافة بس هي اللي بتتشال. من هنا كمان تضيف نوع جديد */
    public static void manageDialog(final Activity a, final Runnable after) {
        final AlertDialog[] holder = new AlertDialog[1];
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(a, 18), U.dp(a, 14), U.dp(a, 18), U.dp(a, 6));

        box.addView(U.tv(a, "الأنواع الثابتة", 13, 0xFF0F1B24, true));
        StringBuilder fixed = new StringBuilder();
        for (String c : FIXED) {
            if (fixed.length() > 0) fixed.append(" · ");
            fixed.append(c);
        }
        box.addView(U.tv(a, fixed.toString(), 12, 0xFF5C6B77, false));

        LinearLayout.LayoutParams gap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        gap.topMargin = U.dp(a, 14);
        box.addView(U.tv(a, "الأنواع اللي ضفتها", 13, 0xFF0F1B24, true), gap);

        final List<String> mine = new ArrayList<>();
        for (String c : custom()) if (!isFixed(c)) mine.add(c);
        if (mine.isEmpty()) {
            box.addView(U.tv(a, "مفيش أنواع مضافة — الثابتة بس.", 12, 0xFF5C6B77, false));
        } else {
            for (final String c : mine) {
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = U.dp(a, 4);
                box.addView(row, rlp);
                row.addView(U.tv(a, c, 14, 0xFF0F1B24, false),
                        new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                Button del = new Button(a);
                del.setText("×");
                del.setAllCaps(false);
                del.setTextSize(16);
                del.setBackgroundResource(R.drawable.bg_btn_ghost);
                del.setTextColor(0xFFD92D20);
                del.setContentDescription("شيل النوع");
                del.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        new AlertDialog.Builder(a)
                                .setTitle("شيل النوع")
                                .setMessage("تشيل نوع \"" + c + "\" من القايمة؟ المصروفات المسجلة بيه مش هتتأثر.")
                                .setPositiveButton("شيل", new DialogInterface.OnClickListener() {
                                    @Override public void onClick(DialogInterface x, int w) {
                                        if (holder[0] != null) holder[0].dismiss();
                                        remove(a, c, after);
                                    }
                                })
                                .setNegativeButton("رجوع", null)
                                .show();
                    }
                });
                row.addView(del, new LinearLayout.LayoutParams(U.dp(a, 44), U.dp(a, 38)));
            }
        }

        Button add = new Button(a);
        add.setText("+ نوع جديد");
        add.setAllCaps(false);
        add.setTextSize(13);
        add.setBackgroundResource(R.drawable.bg_btn_soft);
        add.setTextColor(0xFF0F766E);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                U.dp(a, 42));
        alp.topMargin = U.dp(a, 12);
        box.addView(add, alp);
        add.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
                newDialog(a, new Added() {
                    @Override public void done(String name) {
                        if (after != null) after.run();
                    }
                });
            }
        });

        android.widget.ScrollView sc = new android.widget.ScrollView(a);
        sc.addView(box);
        AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("أنواع المصروفات")
                .setView(sc)
                .setNegativeButton("إغلاق", null)
                .create();
        holder[0] = d;
        d.show();
    }
}
