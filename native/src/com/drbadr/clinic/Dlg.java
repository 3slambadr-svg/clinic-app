package com.drbadr.clinic;

import android.app.Activity;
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
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** النوافذ المشتركة: اختيار مريض، دفعة، إجراءات الحجز، تعديل بيانات مريض */
public class Dlg {

    public interface Picked { void onPick(String patientId); }

    // نفس قايمة الصفحة: محفظة عامة + المحافظ بالاسم، لأن التقارير بتجمّعهم في «محافظ»
    static final String[] METHODS = {"كاش", "إنستاباي", "محفظة", "فودافون كاش", "اتصالات كاش",
            "أورنج كاش", "WE Pay", "تحويل بنكي"};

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

    static Sheet.Builder builder(Activity a, String title) {
        Sheet.Builder b = new Sheet.Builder(a);
        b.setTitle(title);
        return b;
    }

    // ------------------------------------------------------------- فورم عام

    public interface FormCb { void onOk(String[] values); }

    /** فورم بسيط: عنوان + حقول نصية + «حفظ»/«إلغاء»، واختياري زرار خطر (مسح). */
    public static void form(final Activity a, String title, String[] labels, String[] hints,
                            final String[] values, String positive, String danger,
                            final FormCb ok, final Runnable onDanger) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = U.dp(a, 20);
        box.setPadding(pad, pad, pad, 0);
        final EditText[] inputs = new EditText[labels.length];
        for (int i = 0; i < labels.length; i++) {
            TextView lb = new TextView(a);
            lb.setText(labels[i]);
            lb.setTextColor(Skin.TEXT);
            lb.setTextSize(13);
            lb.setIncludeFontPadding(true);
            box.addView(lb);
            EditText et = new EditText(a);
            et.setText(values != null && values.length > i && values[i] != null ? values[i] : "");
            et.setHint(hints != null && hints.length > i && hints[i] != null ? hints[i] : "");
            et.setTextColor(Skin.TEXT);
            et.setTextSize(16);
            et.setIncludeFontPadding(true);
            et.setMaxLines(1);
            et.setInputType(labels.length > 1 && i == 1 && labels[0].indexOf("السعر") >= 0
                    ? android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
                    : android.text.InputType.TYPE_CLASS_TEXT);
            inputs[i] = et;
            box.addView(et, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        final Sheet.Builder sb = builder(a, title)
                .setView(box)
                .setPositiveButton(positive, null)
                .setNegativeButton("إلغاء", null);
        if (danger != null) sb.setNeutralButton(danger, null);
        final Sheet sheet = sb.create();
        sheet.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                sheet.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String[] out = new String[inputs.length];
                        for (int i = 0; i < inputs.length; i++) out[i] = inputs[i].getText().toString().trim();
                        if (out[0].length() == 0) { U.toast(a, "اكتب الاسم"); return; }
                        sheet.dismiss();
                        ok.onOk(out);
                    }
                });
                if (onDanger != null) {
                    sheet.getButton(Sheet.BUTTON_NEUTRAL).setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) { sheet.dismiss(); onDanger.run(); }
                    });
                }
            }
        });
        sheet.show();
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
                    if (q.isEmpty() || Search.matches(q, U.s(p, "name"), U.s(p, "phone"))) shown.add(p);
                }
                ad.notifyDataSetChanged();
            }
        });

        final Sheet d = builder(a, "اختار المريض").setView(box).setNegativeButton("إلغاء", null).create();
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
        final Sheet d = builder(a, "دفعة جديدة")
                .setView(v)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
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

        new Sheet.Builder(a)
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
    /**
     * «خلص الحساب» — بنفس ترتيب صفحة الويب بالحرف (app.js:3916 checkoutModal):
     * حساب المريض → نوع الزيارة (كشف/متابعة) → الخدمات (ضيف/امسح) → الخصم →
     * «دفع الآن» وطريقة الدفع → الملخص → «تم — سجّل الزيارة».
     * المبلغ مش بيتطلب قبل ما الخدمة تتحدد.
     */
    static void checkout(final Activity a, final Map<String, Object> b, final Runnable after) {
        final String pid = U.s(b, "patientId");
        final boolean money = Store.can("accounts");
        final double pbal = Store.balance(pid);
        final double pchg = Store.charges(pid);

        // الحجز اللي جاي من «حضر» في المتابعات = متابعة، وكذلك لو الخدمة اسمها «متابعة»،
        // وكذلك المريض اللي ليه زيارات قبل كده ومفيش خدمة متحددة في الحجز (نفس شرط الصفحة)
        final boolean fuByName = "متابعة".equals(U.s(b, "serviceName").trim());
        final boolean hadVisits = !Store.visitsOf(pid).isEmpty() || pchg > 0.001;
        final boolean isFollowup = Boolean.TRUE.equals(b.get("fromFollowup")) || fuByName
                || (itemsOf(b).isEmpty() && hadVisits);

        final ScrollView scroll = new ScrollView(a);
        final LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), U.dp(a, 8));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(box);

        // حساب المريض دلوقتي
        String pState = !money ? "الحساب بيتسجل عند المدير"
                : pbal > 0.001 ? "عليه " + U.money(pbal)
                : pbal < -0.001 ? "له " + U.money(Math.abs(pbal))
                : pchg > 0.001 ? "مسدد" : "لسه محصلش عليه حساب";
        box.addView(U.tv(a, "حساب المريض دلوقتي: " + pState, 13, Skin.MUTED, false));

        // نوع الزيارة
        LinearLayout kindRow = new LinearLayout(a);
        kindRow.setOrientation(LinearLayout.HORIZONTAL);
        kindRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams krp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        krp.topMargin = U.dp(a, 8);
        TextView kindPill = Skin.pill(a, isFollowup ? "متابعة" : "كشف جديد",
                isFollowup ? Skin.PILL_WARN : Skin.PILL_INFO);
        kindRow.addView(kindPill);
        String kindNote = isFollowup
                ? (Boolean.TRUE.equals(b.get("fromFollowup")) ? "الحجز ده متابعة — مش محتاج تختار خدمة."
                : "المريض ده عنده زيارات قبل كده — الزيارة هتتسجل متابعة، مش كشف جديد.")
                : "مريض أول مرة — اختار الخدمة من «ضيف خدمة» والسعر بيتحسب لوحده.";
        LinearLayout.LayoutParams knp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        knp.setMarginStart(U.dp(a, 8));
        kindRow.addView(U.tv(a, kindNote, 12, Skin.MUTED, false), knp);
        box.addView(kindRow, krp);

        // الخدمات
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

        final EditText etDisc = money ? Dlg.field(a, "خصم على الزيارة", "", box) : null;
        if (etDisc != null) etDisc.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);

        final EditText etPaid = money ? Dlg.field(a, "دفع الآن", "", box) : null;
        if (etPaid != null) etPaid.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);

        Spinner spTmp = null;
        if (money) {
            box.addView(U.tv(a, "طريقة الدفع", 12, Skin.MUTED, false));
            spTmp = new Spinner(a);
            ArrayAdapter<String> mAd = new ArrayAdapter<>(a, android.R.layout.simple_spinner_item, VisitDlg.METHODS);
            mAd.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
            spTmp.setAdapter(mAd);
            spTmp.setPadding(U.dp(a, 10), U.dp(a, 8), U.dp(a, 10), U.dp(a, 8));
            spTmp.setBackgroundResource(R.drawable.bg_field);
            box.addView(spTmp);
        } else {
            box.addView(U.tv(a, "الزيارة هتتسجل، والدفع والحساب بيتسجلوا من عند المدير.", 13, Skin.MUTED, false));
        }
        final Spinner sp = spTmp;

        // الملخص تحت طريقة الدفع — زي ما التعليق فوق بيقول
        final TextView total = U.tv(a, "", 15, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = U.dp(a, 8);
        box.addView(total, tlp);

        // زراير سريعة زي الصفحة
        LinearLayout quick = new LinearLayout(a);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.addView(quick);

        final Runnable recalc = new Runnable() {
            @Override public void run() {
                double g = VisitDlg.gross(lines);
                double d = money ? Math.max(0, U.num(etDisc.getText().toString())) : 0;
                double net = U.round2(Math.max(0, g - d));
                total.setText(money
                        ? "الإجمالي " + U.money(U.round2(g)) + " · الخصم " + U.money(U.round2(d)) + " · الصافي " + U.money(net)
                        : "الخدمات: " + U.money(U.round2(g)));
            }
        };
        if (money) {
            etDisc.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a1, int b1, int c1) { }
                @Override public void onTextChanged(CharSequence s, int a1, int b1, int c1) { }
                @Override public void afterTextChanged(Editable s) { recalc.run(); }
            });
            Button all = new Button(a);
            all.setBackgroundResource(R.drawable.bg_btn_ghost);
            all.setTextColor(Skin.TEXT);
            all.setAllCaps(false);
            all.setText("دفع السعر كله");
            all.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    double g = VisitDlg.gross(lines);
                    double d = Math.max(0, U.num(etDisc.getText().toString()));
                    etPaid.setText(String.valueOf((long) Math.round(Math.max(0, U.round2(g - d)))));
                }
            });
            Button none = new Button(a);
            none.setBackgroundResource(R.drawable.bg_btn_ghost);
            none.setTextColor(Skin.TEXT);
            none.setAllCaps(false);
            none.setText("مدفعتش حاجة");
            none.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { etPaid.setText(""); }
            });
            quick.addView(all);
            quick.addView(none);
        }

        addSvc.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { VisitDlg.pickService(a, lines, money, recalc); }
        });

        // بنحط خدمات الحجز جاهزة (وبنضيف سطر «متابعة» لو متابعة من غير خدمات)
        List<Map<String, Object>> pre = itemsOf(b);
        if (pre.isEmpty() && isFollowup) {
            double fuPrice = 0;
            for (Map<String, Object> sv : Store.servicesActive()) {
                if ("متابعة".equals(U.s(sv, "name").trim())) { fuPrice = U.n(sv, "price"); break; }
            }
            VisitDlg.addLine(a, lines, "", "متابعة", fuPrice, money, recalc);
        } else {
            for (Map<String, Object> it : pre) {
                double pr = U.n(it, "price");
                if (pr <= 0 && !U.s(it, "serviceId").isEmpty()) {
                    for (Map<String, Object> sv : Store.servicesActive()) {
                        if (U.s(sv, "id").equals(U.s(it, "serviceId"))) { pr = U.n(sv, "price"); break; }
                    }
                }
                VisitDlg.addLine(a, lines, U.s(it, "serviceId"), U.s(it, "name"), pr, money, recalc);
            }
        }
        // خصم الحجز بيتحط جاهز
        if (money && etDisc != null && U.n(b, "discount") > 0) {
            etDisc.setText(String.valueOf((long) Math.round(U.n(b, "discount"))));
        }
        recalc.run();

        final Sheet d = new Sheet.Builder(a)
                .setTitle("خلص الحساب — " + U.s(b, "patientName"))
                .setView(scroll)
                .setPositiveButton("تم — سجّل الزيارة", null)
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
                        // الصفحة بتسمح بزيارة من غير خدمة (صفر) — مش بنمنع غير لو فيه سعر ومفيش خدمة
                        boolean anyPrice = false;
                        for (int i = 0; i < lines.getChildCount(); i++) {
                            if (U.num(((EditText) lines.getChildAt(i).findViewById(R.id.etPrice)).getText().toString()) > 0) anyPrice = true;
                        }
                        if (items.isEmpty() && anyPrice) { U.toast(a, "ضيف الخدمة الأول"); return; }

                        g = U.round2(g);
                        double disc = money ? Math.max(0, U.round2(U.num(etDisc.getText().toString()))) : 0;
                        double visitDisc = Math.min(disc, g);
                        double extraDisc = U.round2(disc - visitDisc);
                        final double net = U.round2(Math.max(0, g - visitDisc));
                        double paidTry = money ? U.round2(U.num(etPaid.getText().toString())) : 0;
                        // زي الصفحة: مفيش دفع أكبر من الصافي لو المريض مش عليه فلوس قبل كده
                        if (paidTry > net && pbal <= 0.001) {
                            U.toast(a, "الدفع أكبر من الصافي " + U.money(net) + " — ظبط المبلغ");
                            return;
                        }
                        final double paid = paidTry;
                        StringBuilder sn = new StringBuilder();
                        for (String n : names) { if (sn.length() > 0) sn.append(" + "); sn.append(n); }

                        final Map<String, Object> visit = new LinkedHashMap<>();
                        visit.put("patientId", pid);
                        visit.put("date", U.s(b, "date"));
                        visit.put("items", items);
                        visit.put("discount", visitDisc);
                        visit.put("serviceId", firstSid);
                        visit.put("serviceName", sn.toString());
                        visit.put("price", net);
                        visit.put("notes", U.s(b, "notes"));
                        visit.put("bookingId", U.s(b, "id"));
                        visit.put("createdAt", U.isoNow());

                        // معرّف الزيارة مشتق من الحجز: تاني جهاز بيحاول يقفل نفس الحجز
                        // السحابة بترفض الـcreate (ALREADY_EXISTS) — حارس سيرفر-سايد حقيقي
                        final String visitId = "vb" + U.s(b, "id");
                        final double fExtra = extraDisc;
                        final String fMethod = sp == null || sp.getSelectedItem() == null ? "كاش" : sp.getSelectedItem().toString();

                        // إعادة قراءة الحجز من السيرفر. الشبكة ممنوعة على خيط الواجهة،
                        // فبنقرا في خيط منفصل وبنستنى نتيجته (بحد أقصى ٣ ثواني) قبل أي كتابة.
                        java.util.concurrent.FutureTask<Boolean> probe =
                                new java.util.concurrent.FutureTask<Boolean>(new java.util.concurrent.Callable<Boolean>() {
                                    @Override public Boolean call() {
                                        try {
                                            Map<String, Object> server = Fb.getDoc(
                                                    "clinics/" + Fb.CLINIC + "/bookings/" + U.s(b, "id"));
                                            String ss = server == null ? "" : U.s(server, "status");
                                            return "done".equals(ss) || "cancelled".equals(ss);
                                        } catch (Exception e) {
                                            return Boolean.FALSE;   // مقدرناش نقرا: الحارس المحلي بيكمّل
                                        }
                                    }
                                });
                        new Thread(probe, "checkout-probe").start();
                        U.toast(a, "بنتأكد من الحجز…");
                        boolean blockedNow = false;
                        boolean probeFailed = false;
                        try {
                            blockedNow = Boolean.TRUE.equals(probe.get(1500, java.util.concurrent.TimeUnit.MILLISECONDS));
                        } catch (java.util.concurrent.TimeoutException te) {
                            probeFailed = true;      // النت بطيء: منستناش أكتر
                        } catch (Exception ignore) {
                            probeFailed = true;
                        }
                        if (blockedNow) {
                            U.toast(a, "الحجز اتقفل من مكان تاني — مش هيتحسب تاني");
                            return;
                        }
                        if (probeFailed) {
                            // مش عارفين حالة الحجز على السيرفر: الزيارة آمنة (معرّفها مشتق)،
                            // لكن الفلوس لأ — تتسجل من ملف المريض بعد ما يتأكد
                            U.toast(a, "النت بطيء — هنسجل الزيارة بس، والدفعة من ملف المريض");
                            d.dismiss();   // الشيت كان بيفضل مفتوح والحجز في الطابور ما بيتقفلش
                            final Map<String, Object> visitOnly = new LinkedHashMap<>(visit);
                            Store.create("visits", visitId, visitOnly, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    U.toast(a, ok ? "الزيارة اتسجلت — سجّل الدفعة من ملف المريض"
                                            : "الزيارة ماتسجلتش: " + error);
                                    if (ok) {
                                        Map<String, Object> bp = new LinkedHashMap<>();
                                        bp.put("status", "done");
                                        bp.put("doneAt", U.isoNow());
                                        Store.patch("bookings", U.s(b, "id"), bp, null);
                                    }
                                    if (after != null) after.run();
                                }
                            });
                            return;
                        }
                        // حارس ضد الحساب المزدوج: الحجز لازم يكون لسه مفتوح، ومفيش زيارة مسجلة منه.
                        // (الدكتور على التطبيق والمساعد على الصفحة ممكن يقفلوا نفس الحجز في نفس اللحظة)
                        Map<String, Object> fresh = null;
                        for (Map<String, Object> x : Store.get("bookings")) {
                            if (U.s(b, "id").equals(U.s(x, "id"))) { fresh = x; break; }
                        }
                        String freshStatus = fresh == null ? "" : U.s(fresh, "status");
                        if ("done".equals(freshStatus) || "cancelled".equals(freshStatus)) {
                            U.toast(a, "الحجز ده اتقفل خلاص — مش هيتحسب تاني");
                            return;
                        }
                        for (Map<String, Object> v0 : Store.get("visits")) {
                            if (U.s(b, "id").equals(U.s(v0, "bookingId"))) {
                                U.toast(a, "الزيارة اتسجلت خلاص للحجز ده — مش هتتكرر");
                                return;
                            }
                        }

                        d.dismiss();
                        Store.create("visits", visitId, visit, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "الزيارة متسجلتش: " + error); return; }
                                final Runnable finishUp = new Runnable() {
                                    @Override public void run() {
                                        Map<String, Object> bp = new LinkedHashMap<>();
                                        bp.put("status", "done");
                                        bp.put("doneAt", U.isoNow());   // DebtsTab والحسابات بيقروا doneAt
                                        Store.patch("bookings", U.s(b, "id"), bp, new Store.After() {
                                            @Override public void done(boolean okB, String errB) {
                                                if (!okB) U.toast(a, "الحجز ما اتقفلش في الطابور: " + errB);
                                            }
                                        });
                                        if (fExtra > 0) {
                                            Map<String, Object> dis = new LinkedHashMap<>();
                                            dis.put("patientId", pid);
                                            dis.put("amount", fExtra);
                                            dis.put("date", U.s(b, "date"));
                                            dis.put("note", "خصم على الحساب مع زيارة " + U.dmy(U.s(b, "date")));
                                            dis.put("createdAt", U.isoNow());
                                            Store.create("discounts", U.newId("dsc"), dis, null);
                                        }
                                        // مفيش «الفلوس اتسجلت» قبل ما الدفعة تتكتب فعلًا
                                        // الدفعة اللي في الطابور مش فلوس مسجلة على السحابة — نقولها صح
                                        if (paid > 0) {
                                            U.toast(a, Store.outboxCount() > 0
                                                    ? "اتسجل على الجهاز — مستني يبعت للسحابة"
                                                    : "الحجز خلص والفلوس اتسجلت");
                                        } else {
                                            U.toast(a, "الحجز خلص — اتسجل زيارة بالصافي");
                                        }
                                        if (after != null) after.run();
                                    }
                                };
                                if (paid > 0) {
                                    Map<String, Object> pay = new LinkedHashMap<>();
                                    pay.put("patientId", pid);
                                    pay.put("amount", paid);
                                    pay.put("date", U.s(b, "date"));
                                    pay.put("method", fMethod);
                                    pay.put("note", "حساب الحجز");
                                    pay.put("visitId", visitId);
                                    pay.put("by", Store.myName());
                                    pay.put("createdAt", U.isoNow());
                                    // معرّف الدفعة مشتق من الحجز: جهاز تاني ما يقدرش يسجل نفس الدفعة مرتين
                                    Store.create("payments", "pb" + U.s(b, "id"), pay, new Store.After() {
                                        @Override public void done(boolean ok2, String err2) {
                                            if (!ok2) {
                                                U.toast(a, "الزيارة اتسجلت بس الدفعة ما اتسجلتش: " + err2);
                                                if (after != null) after.run();
                                                return;
                                            }
                                            finishUp.run();
                                        }
                                    });
                                } else {
                                    finishUp.run();
                                }
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    /** خدمات الحجز من الموديل (items) زي ما الصفحة بتقراها. */
    static List<Map<String, Object>> itemsOf(Map<String, Object> b) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object raw = b == null ? null : b.get("items");
        if (!(raw instanceof List)) return out;
        for (Object o : (List<?>) raw) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
            if (!U.s(m, "name").isEmpty() || U.n(m, "price") > 0) out.add(m);
        }
        return out;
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

        final Sheet d = builder(a, "تعديل البيانات").setView(box)
                .setPositiveButton("حفظ", null).setNegativeButton("إلغاء", null).create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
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
        TextView t = U.tv(a, label, 12, Skin.MUTED, false);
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
