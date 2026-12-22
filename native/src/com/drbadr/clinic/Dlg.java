package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** النوافذ المشتركة: اختيار مريض، دفعة، إجراءات الحجز، تعديل بيانات مريض */
public class Dlg {

    public interface Picked { void onPick(String patientId); }

    static final String[] METHODS = {"كاش", "إنستاباي", "فودافون كاش", "تحويل بنكي"};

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

    static void rtl(View v) { v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL); }

    static AlertDialog.Builder builder(Activity a, String title) {
        AlertDialog.Builder b = new AlertDialog.Builder(a);
        b.setTitle(title);
        return b;
    }

    // ------------------------------------------------------------- اختيار مريض

    public static void pickPatient(final Activity a, final Picked cb) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 12), U.dp(a, 8), U.dp(a, 12), 0);
        rtl(box);

        final EditText search = new EditText(a);
        search.setHint("ابحث بالاسم أو الموبايل");
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.bg_field);
        search.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        box.addView(search);

        final ListView lv = new ListView(a);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(a, 340));
        lp.topMargin = U.dp(a, 8);
        box.addView(lv, lp);

        final List<Map<String, Object>> all = Store.patientsSorted();
        final List<Map<String, Object>> shown = new ArrayList<>();
        final MapAdapter ad = new MapAdapter(a, R.layout.item_patient, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(U.s(item, "name")));
                ((TextView) row.findViewById(R.id.tvName)).setText(U.s(item, "name"));
                String phone = U.s(item, "phone");
                ((TextView) row.findViewById(R.id.tvSub)).setText(phone.isEmpty() ? U.s(item, "address") : phone);
                row.findViewById(R.id.tvAmount).setVisibility(View.GONE);
                ((TextView) row.findViewById(R.id.tvBadge)).setVisibility(View.GONE);
            }
        });
        lv.setAdapter(ad);
        shown.addAll(all);
        ad.notifyDataSetChanged();

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void onTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString().trim();
                shown.clear();
                for (Map<String, Object> p : all) {
                    if (q.isEmpty() || U.s(p, "name").contains(q) || U.s(p, "phone").contains(q)) shown.add(p);
                }
                ad.notifyDataSetChanged();
            }
        });

        final AlertDialog d = builder(a, "اختار المريض").setView(box).setNegativeButton("إلغاء", null).create();
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                d.dismiss();
                if (cb != null) cb.onPick(U.s(shown.get(pos), "id"));
            }
        });
        d.show();
    }

    // ------------------------------------------------------------- دفعة

    public static void payment(final Activity a, final String pid, final Runnable after) {
        final Map<String, Object> p = Store.patient(pid);
        if (p == null) return;
        final View v = a.getLayoutInflater().inflate(R.layout.dialog_payment, null);
        rtl(v);
        ((TextView) v.findViewById(R.id.tvPatient)).setText(U.s(p, "name"));
        final double bal = Store.balance(pid);
        TextView tvBal = v.findViewById(R.id.tvBalance);
        tvBal.setText(bal > 0.001 ? "عليه " + U.money(bal) : "حسابه مسدد");

        final EditText etAmount = v.findViewById(R.id.etAmount);
        if (bal > 0.001) etAmount.setText(String.valueOf((long) Math.round(bal)));

        final Spinner sp = v.findViewById(R.id.spMethod);
        ArrayAdapter<String> mAd = new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, METHODS);
        sp.setAdapter(mAd);

        final String[] date = {U.todayISO()};
        final Button btnDate = v.findViewById(R.id.btnDate);
        btnDate.setText(U.dmy(date[0]));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                int[] y = ymd(date[0]);
                new DatePickerDialog(a, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date[0] = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText(U.dmy(date[0]));
                    }
                }, y[0], y[1], y[2]).show();
            }
        });

        final EditText etNote = v.findViewById(R.id.etNote);
        final AlertDialog d = builder(a, "دفعة جديدة")
                .setView(v)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        double amt = U.num(etAmount.getText().toString());
                        if (amt <= 0) { U.toast(a, "اكتب المبلغ"); return; }
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("patientId", pid);
                        rec.put("amount", U.round2(amt));
                        rec.put("date", date[0]);
                        rec.put("method", sp.getSelectedItem() == null ? "كاش" : sp.getSelectedItem().toString());
                        rec.put("note", etNote.getText().toString().trim());
                        rec.put("by", Store.myName());
                        rec.put("createdAt", U.isoNow());
                        d.dismiss();
                        Store.create("payments", U.newId("pay"), rec, new Store.After() {
                            @Override public void done(boolean success, String error) {
                                if (!success) { U.toast(a, "الدفعة متحفظتش: " + error); return; }
                                U.toast(a, "الدفعة اتسجلت");
                                if (after != null) after.run();
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    // ------------------------------------------------------------- إجراءات الحجز

    public static void bookingActions(final Activity a, final Map<String, Object> b, final Runnable after) {
        final String id = U.s(b, "id");
        final String st = U.s(b, "status");
        List<String> opts = new ArrayList<>();
        if ("booked".equals(st)) opts.add("تسجيل حضور");
        if (!"done".equals(st) && !"cancelled".equals(st)) opts.add("خلص ودفع");
        opts.add("فتح ملف المريض");
        if (!"cancelled".equals(st) && !"done".equals(st)) opts.add("إلغاء الحجز");

        new AlertDialog.Builder(a)
                .setTitle(U.s(b, "patientName"))
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String choice = opts.get(which);
                        if (choice.equals("تسجيل حضور")) {
                            Map<String, Object> patch = new LinkedHashMap<>();
                            patch.put("status", "arrived");
                            patch.put("arrivedAt", U.isoNow());
                            Store.patch("bookings", id, patch, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    if (!ok) U.toast(a, error);
                                    if (after != null) after.run();
                                }
                            });
                        } else if (choice.equals("خلص ودفع")) {
                            checkout(a, b, after);
                        } else if (choice.equals("فتح ملف المريض")) {
                            PatientActivity.open(a, U.s(b, "patientId"));
                        } else if (choice.equals("إلغاء الحجز")) {
                            Map<String, Object> patch = new LinkedHashMap<>();
                            patch.put("status", "cancelled");
                            Store.patch("bookings", id, patch, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    if (!ok) U.toast(a, error);
                                    if (after != null) after.run();
                                }
                            });
                        }
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    /** خلص الحجز: بيعمل زيارة بالمبلغ، ودفعة لو دفع، ويقفل الحجز — نفس منطق تطبيق الويب */
    static void checkout(final Activity a, final Map<String, Object> b, final Runnable after) {
        final String pid = U.s(b, "patientId");
        final double price = U.n(b, "price");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 10), U.dp(a, 18), 0);
        rtl(box);

        TextView t1 = U.tv(a, "قيمة الخدمة: " + U.money(price), 14, 0xFF0F1B24, true);
        box.addView(t1);

        box.addView(U.tv(a, "المبلغ المدفوع", 12, 0xFF5C6B77, false));
        final EditText etPaid = new EditText(a);
        etPaid.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etPaid.setText(String.valueOf((long) Math.round(price)));
        etPaid.setBackgroundResource(R.drawable.bg_field);
        etPaid.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        box.addView(etPaid);

        box.addView(U.tv(a, "طريقة الدفع", 12, 0xFF5C6B77, false));
        final Spinner sp = new Spinner(a);
        sp.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, METHODS));
        box.addView(sp);

        final AlertDialog d = builder(a, "خلص الحجز").setView(box)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        final double paid = U.round2(U.num(etPaid.getText().toString()));
                        d.dismiss();
                        final Map<String, Object> visit = new LinkedHashMap<>();
                        final String visitId = U.newId("v");
                        visit.put("id", visitId);
                        visit.put("patientId", pid);
                        visit.put("date", U.s(b, "date"));
                        visit.put("items", b.get("items"));
                        visit.put("discount", Math.min(U.n(b, "discount"), price));
                        visit.put("serviceId", U.s(b, "serviceId"));
                        visit.put("serviceName", U.s(b, "serviceName"));
                        visit.put("price", price);
                        visit.put("notes", U.s(b, "notes"));
                        visit.put("bookingId", U.s(b, "id"));
                        visit.put("createdAt", U.isoNow());
                        visit.remove("id");
                        Store.create("visits", visitId, visit, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "الزيارة متسجلتش: " + error); return; }
                                final Map<String, Object> bp = new LinkedHashMap<>();
                                bp.put("status", "done");
                                Store.patch("bookings", U.s(b, "id"), bp, null);
                                if (paid > 0) {
                                    Map<String, Object> pay = new LinkedHashMap<>();
                                    pay.put("patientId", pid);
                                    pay.put("amount", paid);
                                    pay.put("date", U.s(b, "date"));
                                    pay.put("method", sp.getSelectedItem() == null ? "كاش" : sp.getSelectedItem().toString());
                                    pay.put("note", "حساب الحجز");
                                    pay.put("visitId", visitId);
                                    pay.put("by", Store.myName());
                                    pay.put("createdAt", U.isoNow());
                                    Store.create("payments", U.newId("pay"), pay, new Store.After() {
                                        @Override public void done(boolean ok2, String error2) {
                                            U.toast(a, ok2 ? "الحجز خلص والفلوس اتسجلت" : "الزيارة اتسجلت بس الدفعة فشلت: " + error2);
                                            if (after != null) after.run();
                                        }
                                    });
                                } else {
                                    U.toast(a, "الحجز خلص — اتسجل زيارة بالمبلغ");
                                    if (after != null) after.run();
                                }
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    // ------------------------------------------------------------- تعديل مريض

    public static void editPatient(final Activity a, final Map<String, Object> p, final Runnable after) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);
        rtl(box);

        final EditText name = field(a, "الاسم", U.s(p, "name"), box);
        final EditText phone = field(a, "الموبايل", U.s(p, "phone"), box);
        final EditText address = field(a, "العنوان", U.s(p, "address"), box);
        final EditText notes = field(a, "ملاحظات", U.s(p, "notes"), box);

        final AlertDialog d = builder(a, "تعديل البيانات").setView(box)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        String nm = name.getText().toString().trim();
                        if (nm.isEmpty()) { U.toast(a, "اكتب اسم المريض"); return; }
                        Map<String, Object> patch = new LinkedHashMap<>();
                        patch.put("name", nm);
                        patch.put("phone", phone.getText().toString().trim());
                        patch.put("address", address.getText().toString().trim());
                        patch.put("notes", notes.getText().toString().trim());
                        d.dismiss();
                        Store.patch("patients", U.s(p, "id"), patch, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "متحفظش: " + error); return; }
                                U.toast(a, "البيانات اتحفظت");
                                if (after != null) after.run();
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    static EditText field(Activity a, String label, String value, LinearLayout box) {
        TextView t = U.tv(a, label, 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(a, 8);
        box.addView(t, lp);
        EditText e = new EditText(a);
        e.setText(value == null ? "" : value);
        e.setBackgroundResource(R.drawable.bg_field);
        e.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        box.addView(e);
        return e;
    }
}
