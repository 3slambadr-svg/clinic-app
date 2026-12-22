package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * نوافذ الفلوس في ملف المريض: زيارة/خدمة جديدة، خصم على الحساب، وتعديل/مسح حركة.
 * نفس منطق صفحة الويب: سعر الزيارة = مجموع الخدمات - الخصم، والخصم الزايد بيتحول خصم على الحساب.
 */
public class VisitDlg {

    static final String[] METHODS = {"كاش", "إنستاباي", "فودافون كاش", "تحويل بنكي"};

    // ------------------------------------------------------------ زيارة / خدمة

    public static void addVisit(final Activity a, final String pid, final Runnable after) {
        final ScrollView scroll = new ScrollView(a);
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), U.dp(a, 8));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(box);

        final String[] date = {U.todayISO()};
        final Button btnDate = new Button(a);
        btnDate.setBackgroundResource(R.drawable.bg_btn_ghost);
        btnDate.setTextColor(Skin.TEXT);
        btnDate.setAllCaps(false);
        btnDate.setText("التاريخ: " + U.dmy(date[0]));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = Dlg.ymd(date[0]);
                new DatePickerDialog(a, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date[0] = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText("التاريخ: " + U.dmy(date[0]));
                    }
                }, y[0], y[1], y[2]).show();
            }
        });
        box.addView(btnDate);

        box.addView(U.tv(a, "الخدمات", 13, Skin.TEXT, true));
        final LinearLayout lines = new LinearLayout(a);
        lines.setOrientation(LinearLayout.VERTICAL);
        box.addView(lines);

        Button addSvc = new Button(a);
        addSvc.setBackgroundResource(R.drawable.bg_btn_soft);
        addSvc.setTextColor(Skin.PRIMARY_DARK);
        addSvc.setAllCaps(false);
        addSvc.setText("+ ضيف خدمة");
        box.addView(addSvc);

        final TextView total = U.tv(a, "", 15, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = U.dp(a, 8);
        box.addView(total, tlp);

        // المساعد من غير «الحسابات» ميشوفش ولا يسجّل أي مبلغ هنا — نفس الويب بالحرف
        final boolean money = Store.can("accounts");

        final EditText etDisc = money ? Dlg.field(a, "خصم على الزيارة", "", box) : null;
        if (etDisc != null) etDisc.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText etPaid = money ? Dlg.field(a, "المدفوع مع الزيارة", "", box) : null;
        if (etPaid != null) etPaid.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);

        Spinner spTmp = null;
        if (money) {
            box.addView(U.tv(a, "طريقة الدفع", 12, Skin.MUTED, false));
            spTmp = new Spinner(a);
            ArrayAdapter<String> mAd = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, METHODS);
            mAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spTmp.setAdapter(mAd);
            spTmp.setPadding(U.dp(a, 10), U.dp(a, 8), U.dp(a, 10), U.dp(a, 8));
            spTmp.setBackgroundResource(R.drawable.bg_field);
            box.addView(spTmp);
        } else {
            TextView note = U.tv(a, "الحساب بيتسجل عند المدير", 13, Skin.MUTED, false);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = U.dp(a, 8);
            box.addView(note, nlp);
        }
        final Spinner sp = spTmp;

        final EditText etNotes = Dlg.field(a, "ملاحظات", "", box);

        final Runnable recalc = new Runnable() {
            @Override public void run() {
                if (!money) { total.setText(""); return; }
                double g = gross(lines);
                double d = Math.max(0, U.num(etDisc.getText().toString()));
                total.setText("الإجمالي " + U.money(g) + " · الصافي " + U.money(Math.max(0, g - d)));
            }
        };
        if (money) {
            etDisc.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a1, int b1, int c1) { }
                @Override public void onTextChanged(CharSequence s, int a1, int b1, int c1) { }
                @Override public void afterTextChanged(Editable s) { recalc.run(); }
            });
        }

        addSvc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                pickService(a, lines, money, recalc);
            }
        });

        recalc.run();

        final Sheet d = new Sheet.Builder(a)
                .setTitle("زيارة / خدمة")
                .setView(scroll)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();

        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getWindow().getDecorView().setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        List<Map<String, Object>> items = new ArrayList<>();
                        List<String> names = new ArrayList<>();
                        double g = 0;
                        String firstSid = "";
                        for (int i = 0; i < lines.getChildCount(); i++) {
                            View row = lines.getChildAt(i);
                            String nm = ((TextView) row.findViewById(R.id.tvName)).getText().toString().trim();
                            if (nm.isEmpty()) continue;
                            double pr = U.num(((EditText) row.findViewById(R.id.etPrice)).getText().toString());
                            String sid = row.getTag() == null ? "" : String.valueOf(row.getTag());
                            Map<String, Object> it = new LinkedHashMap<>();
                            it.put("serviceId", sid);
                            it.put("name", nm);
                            it.put("price", pr);
                            items.add(it);
                            names.add(nm);
                            g += pr;
                            if (firstSid.isEmpty() && !sid.isEmpty()) firstSid = sid;
                        }
                        if (items.isEmpty()) { U.toast(a, "ضيف خدمة الأول"); return; }

                        g = U.round2(g);
                        double disc = money ? Math.max(0, U.round2(U.num(etDisc.getText().toString()))) : 0;
                        double visitDisc = Math.min(disc, g);
                        double extraDisc = U.round2(disc - visitDisc);
                        double net = U.round2(Math.max(0, g - visitDisc));
                        double paid = money ? U.round2(U.num(etPaid.getText().toString())) : 0;
                        String notes = etNotes.getText().toString().trim();

                        StringBuilder sn = new StringBuilder();
                        for (String n : names) { if (sn.length() > 0) sn.append(" + "); sn.append(n); }

                        Map<String, Object> visit = new LinkedHashMap<>();
                        visit.put("patientId", pid);
                        visit.put("date", date[0]);
                        visit.put("items", items);
                        visit.put("discount", visitDisc);
                        visit.put("serviceId", firstSid);
                        visit.put("serviceName", sn.toString());
                        visit.put("price", net);
                        visit.put("notes", notes);
                        visit.put("createdAt", U.isoNow());

                        final String visitId = U.newId("v");
                        final double fPaid = paid;
                        final double fExtra = extraDisc;
                        final String fDate = date[0];
                        d.dismiss();
                        Store.create("visits", visitId, visit, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "الزيارة متسجلتش: " + error); return; }
                                if (fPaid > 0) {
                                    Map<String, Object> pay = new LinkedHashMap<>();
                                    pay.put("patientId", pid);
                                    pay.put("amount", fPaid);
                                    pay.put("date", fDate);
                                    pay.put("method", sp.getSelectedItem() == null ? "كاش" : sp.getSelectedItem().toString());
                                    pay.put("note", "مع الزيارة");
                                    pay.put("visitId", visitId);
                                    pay.put("by", Store.myName());
                                    pay.put("createdAt", U.isoNow());
                                    Store.create("payments", U.newId("pay"), pay, null);
                                }
                                if (fExtra > 0) {
                                    Map<String, Object> dis = new LinkedHashMap<>();
                                    dis.put("patientId", pid);
                                    dis.put("amount", fExtra);
                                    dis.put("date", fDate);
                                    dis.put("note", "خصم على الحساب مع زيارة " + U.dmy(fDate));
                                    dis.put("createdAt", U.isoNow());
                                    Store.create("discounts", U.newId("dsc"), dis, null);
                                }
                                U.toast(a, money ? "الزيارة اتسجلت" : "الزيارة اتسجلت — الحساب عند المدير");
                                if (after != null) after.run();
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    static double gross(LinearLayout lines) {
        double g = 0;
        for (int i = 0; i < lines.getChildCount(); i++) {
            g += U.num(((EditText) lines.getChildAt(i).findViewById(R.id.etPrice)).getText().toString());
        }
        return U.round2(g);
    }

    static void pickService(final Activity a, final LinearLayout lines, final boolean money, final Runnable recalc) {
        final List<Map<String, Object>> svcs = Store.servicesActive();
        List<String> labels = new ArrayList<>();
        for (Map<String, Object> s : svcs) labels.add(money ? U.s(s, "name") + " · " + U.num0(U.n(s, "price")) + " ج.م" : U.s(s, "name"));
        labels.add("خدمة مخصصة (اكتب الاسم والسعر)");
        new Sheet.Builder(a)
                .setTitle("اختار الخدمة")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dlg, int which) {
                        if (which >= svcs.size()) { custom(a, lines, money, recalc); return; }
                        Map<String, Object> s = svcs.get(which);
                        addLine(a, lines, U.s(s, "id"), U.s(s, "name"), U.n(s, "price"), money, recalc);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    static void custom(final Activity a, final LinearLayout lines, final boolean money, final Runnable recalc) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final EditText name = Dlg.field(a, "اسم الخدمة", "", box);
        final EditText price = Dlg.field(a, "السعر", "", box);
        price.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        if (!money) price.setVisibility(View.GONE);
        new Sheet.Builder(a).setTitle("خدمة مخصصة").setView(box)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String nm = name.getText().toString().trim();
                        if (!nm.isEmpty()) addLine(a, lines, "", nm, U.num(price.getText().toString()), money, recalc);
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    static void addLine(final Activity a, final LinearLayout lines, String sid, String name, double price, final boolean money, final Runnable recalc) {
        final View row = a.getLayoutInflater().inflate(R.layout.item_service_line, lines, false);
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        EditText et = row.findViewById(R.id.etPrice);
        et.setText(String.valueOf((long) Math.round(price)));
        // السعر مش بيتعرض للمساعد، لكن بيتسجل زي ما هو في الزيارة
        if (!money) et.setVisibility(View.INVISIBLE);
        row.setTag(sid == null ? "" : sid);
        et.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int b, int c, int d) { }
            @Override public void onTextChanged(CharSequence s, int b, int c, int d) { }
            @Override public void afterTextChanged(Editable s) { recalc.run(); }
        });
        row.findViewById(R.id.btnDel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                lines.removeView(row);
                recalc.run();
            }
        });
        lines.addView(row);
        recalc.run();
    }

    // ------------------------------------------------------------ خصم على الحساب

    public static void addDiscount(final Activity a, final String pid, final Runnable after) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final EditText amount = Dlg.field(a, "المبلغ", "", box);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText note = Dlg.field(a, "السبب (اختياري)", "", box);
        final String[] date = {U.todayISO()};
        final Button btnDate = new Button(a);
        btnDate.setBackgroundResource(R.drawable.bg_btn_ghost);
        btnDate.setTextColor(Skin.TEXT);
        btnDate.setAllCaps(false);
        btnDate.setText("التاريخ: " + U.dmy(date[0]));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = Dlg.ymd(date[0]);
                new DatePickerDialog(a, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date[0] = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText("التاريخ: " + U.dmy(date[0]));
                    }
                }, y[0], y[1], y[2]).show();
            }
        });
        box.addView(btnDate);

        new Sheet.Builder(a).setTitle("خصم على الحساب").setView(box)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        double v = U.round2(U.num(amount.getText().toString()));
                        if (v <= 0) { U.toast(a, "اكتب المبلغ"); return; }
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("patientId", pid);
                        rec.put("amount", v);
                        rec.put("date", date[0]);
                        rec.put("note", note.getText().toString().trim());
                        rec.put("createdAt", U.isoNow());
                        Store.create("discounts", U.newId("dsc"), rec, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                U.toast(a, ok ? "الخصم اتسجل" : "متحفظش: " + error);
                                if (ok && after != null) after.run();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null).show();
    }

    // ------------------------------------------------------------ تعديل / مسح حركة

    public static void editMovement(final Activity a, final String coll, final Map<String, Object> rec, final Runnable after) {
        final String id = U.s(rec, "id");
        boolean isVisit = "visits".equals(coll);
        String title = isVisit ? "زيارة: " + U.s(rec, "serviceName") : "دفعة: " + U.money(U.n(rec, "amount"));

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        final EditText amount = Dlg.field(a, isVisit ? "سعر الزيارة" : "المبلغ", String.valueOf((long) Math.round(U.n(rec, isVisit ? "price" : "amount"))), box);
        amount.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        final EditText note = Dlg.field(a, "ملاحظة", U.s(rec, isVisit ? "notes" : "note"), box);

        Sheet.Builder b = new Sheet.Builder(a).setTitle(title).setView(box)
                .setPositiveButton("حفظ", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Map<String, Object> patch = new LinkedHashMap<>();
                        patch.put(isVisit ? "price" : "amount", U.round2(U.num(amount.getText().toString())));
                        patch.put(isVisit ? "notes" : "note", note.getText().toString().trim());
                        Store.patch(coll, id, patch, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                U.toast(a, ok ? "اتعدل" : "متحفظش: " + error);
                                if (ok && after != null) after.run();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null);

        if (Store.can("delete")) {
            b = b.setNeutralButton("مسح", new DialogInterface.OnClickListener() {
                @Override public void onClick(DialogInterface d, int w) {
                    new Sheet.Builder(a).setTitle("مسح الحركة")
                            .setMessage("متأكد؟ المسح مش بيترجع.")
                            .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                                @Override public void onClick(DialogInterface dd, int ww) {
                                    // من Store عشان يتطابور أوفلاين بدل «متمسحش»
                                    Store.remove(coll, id, new Store.After() {
                                        @Override public void done(boolean ok, String error) {
                                            if (!ok) { U.toast(a, "متمسحش: " + error); return; }
                                            // زيارة ليها دفعات؟ بنسأل قبل ما نسيبها معلّقة
                                            List<Map<String, Object>> linked = new ArrayList<Map<String, Object>>();
                                            for (Map<String, Object> p0 : Store.paymentsOf(U.s(rec, "patientId"))) {
                                                if (id.equals(U.s(p0, "visitId"))) linked.add(p0);
                                            }
                                            if (!linked.isEmpty()) {
                                                new Sheet.Builder(a)
                                                        .setTitle("في " + linked.size() + " دفعة مربوطة بالزيارة")
                                                        .setMessage("عايز تمسح الدفعات المرتبطة كمان؟ لو سبتها هتفضل على حساب المريض.")
                                                        .setPositiveButton("امسحهم كمان", new DialogInterface.OnClickListener() {
                                                            @Override public void onClick(DialogInterface ddd, int www) {
                                                                for (Map<String, Object> p1 : linked) {
                                                                    Store.remove("payments", U.s(p1, "id"), null);
                                                                }
                                                                U.toast(a, "الزيارة والدفعات اتمسحوا");
                                                                if (after != null) after.run();
                                                            }
                                                        })
                                                        .setNegativeButton("سيبهم", new DialogInterface.OnClickListener() {
                                                            @Override public void onClick(DialogInterface ddd, int www) {
                                                                U.toast(a, "الزيارة اتمسحت والدفعات فضلت");
                                                                if (after != null) after.run();
                                                            }
                                                        })
                                                        .show();
                                            } else {
                                                U.toast(a, "اتمسح");
                                                if (after != null) after.run();
                                            }
                                        }
                                    });
                                }
                            })
                            .setNegativeButton("رجوع", null).show();
                }
            });
        }
        b.show();
    }
}
