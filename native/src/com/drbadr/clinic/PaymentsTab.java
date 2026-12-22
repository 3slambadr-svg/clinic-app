package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * تاب المدفوعات: قايمة الدفعات (الأحدث الأول، مجمّعة يوم بيوم) + تسجيل دفعة + مدخل التقرير.
 * كل مبلغ في الشاشة تحت Store.can("accounts") — المساعد ميشوفش أي رقم.
 */
public class PaymentsTab extends Tab {

    View root;
    ListView lv;
    TextView tvToday, tvMonth, tvCount;
    final List<Row> rows = new ArrayList<>();
    DayAdapter ad;

    static final String[] METHODS = {"كاش", "إنستاباي", "فودافون كاش", "تحويل بنكي"};

    public PaymentsTab(MainActivity host) {
        super(host);
    }

    // ------------------------------------------------------------ الشكل

    @Override
    public View build() {
        FrameLayout frame = new FrameLayout(host);
        frame.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        if (!Store.can("accounts")) {
            LinearLayout gate = new LinearLayout(host);
            gate.setOrientation(LinearLayout.VERTICAL);
            gate.setPadding(U.dp(host, 12), U.dp(host, 12), U.dp(host, 12), U.dp(host, 12));
            gate.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            LinearLayout card = new LinearLayout(host);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(U.dp(host, 16), U.dp(host, 16), U.dp(host, 16), U.dp(host, 16));
            card.addView(U.tv(host, "الفلوس دي صلاحية المدير", 16, 0xFF0F1B24, true));
            card.addView(U.tv(host, "المدفوعات والمبالغ مش بتظهر للمساعدين — نفس قاعدة صفحة الويب.", 13, 0xFF5C6B77, false));
            gate.addView(card);
            frame.addView(gate, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            root = frame;
            return root;
        }

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), 0);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(U.dp(host, 14), U.dp(host, 12), U.dp(host, 14), U.dp(host, 12));
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout c1 = new LinearLayout(host);
        c1.setOrientation(LinearLayout.VERTICAL);
        c1.addView(U.tv(host, "تحصيل النهاردة", 12, 0xFF5C6B77, false));
        tvToday = U.tv(host, "0 ج.م", 17, 0xFF15803D, true);
        tvToday.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        c1.addView(tvToday);

        LinearLayout c2 = new LinearLayout(host);
        c2.setOrientation(LinearLayout.VERTICAL);
        c2.addView(U.tv(host, "تحصيل الشهر", 12, 0xFF5C6B77, false));
        tvMonth = U.tv(host, "0 ج.م", 17, 0xFF0F1B24, true);
        tvMonth.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        c2.addView(tvMonth);

        row.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(row);

        LinearLayout bottom = new LinearLayout(host);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(host, 10);
        card.addView(bottom, blp);

        tvCount = U.tv(host, "", 12, 0xFF5C6B77, false);
        bottom.addView(tvCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        Button report = new Button(host);
        report.setText("التقرير");
        report.setAllCaps(false);
        report.setTextSize(13);
        report.setBackgroundResource(R.drawable.bg_btn_soft);
        report.setTextColor(0xFF0F766E);
        report.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    ReportActivity.open(host);
                } catch (Exception e) {
                    U.toast(host, "شاشة التقرير مش مضافة في المانيفست لسه");
                }
            }
        });
        bottom.addView(report, new LinearLayout.LayoutParams(U.dp(host, 104), U.dp(host, 40)));

        col.addView(card);

        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, U.dp(host, 10), 0, U.dp(host, 80));
        lv.setClipToPadding(false);
        lv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ad = new DayAdapter();
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                if (pos < 0 || pos >= rows.size()) return;
                Row r = rows.get(pos);
                if (r.pay != null) PatientActivity.open(host, U.s(r.pay, "patientId"));
            }
        });
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        Button fab = new Button(host);
        fab.setText("+ دفعة");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(0xFFFFFFFF);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!Store.can("accounts")) { U.toast(host, "الفلوس دي صلاحية المدير"); return; }
                Dlg.pickPatient(host, new Dlg.Picked() {
                    @Override public void onPick(String pid) {
                        payment(host, pid, null);
                    }
                });
            }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(host, 50));
        flp.gravity = Gravity.BOTTOM | Gravity.START;
        flp.setMargins(U.dp(host, 16), 0, U.dp(host, 16), U.dp(host, 16));

        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(fab, flp);
        root = frame;
        return root;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (tvToday == null || !Store.can("accounts")) return;
        String today = U.todayISO();
        tvToday.setText(U.money(Store.paidOn(today)));
        tvMonth.setText(U.money(Store.paidInMonth(today.substring(0, 7))));

        List<Map<String, Object>> all = Store.paymentsSorted();   // الأحدث الأول
        rows.clear();
        int i = 0;
        int total = all.size();
        while (i < total) {
            String day = U.s(all.get(i), "date");
            double dayTotal = 0;
            List<Map<String, Object>> inDay = new ArrayList<>();
            while (i < total && day.equals(U.s(all.get(i), "date"))) {
                Map<String, Object> p = all.get(i);
                dayTotal += U.n(p, "amount");
                inDay.add(p);
                i++;
            }
            Row head = new Row();
            head.header = true;
            head.label = U.dayLabel(day) + " · " + U.dmy(day);
            head.total = U.round2(dayTotal);
            head.count = inDay.size();
            rows.add(head);
            for (Map<String, Object> p : inDay) {
                Row r = new Row();
                r.pay = p;
                rows.add(r);
            }
        }
        if (rows.isEmpty()) {
            Row empty = new Row();
            empty.header = true;
            empty.label = "مفيش مدفوعات لسه";
            rows.add(empty);
        }
        tvCount.setText(total == 0 ? "مفيش دفعات مسجلة" : total + " دفعة مسجلة");
        if (ad != null) ad.notifyDataSetChanged();
    }

    // ------------------------------------------------------------ صفوف القايمة

    static class Row {
        boolean header;
        String label;
        double total;
        int count;
        Map<String, Object> pay;
    }

    class DayAdapter extends BaseAdapter {

        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int i) { return rows.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public int getViewTypeCount() { return 2; }

        @Override public int getItemViewType(int pos) { return rows.get(pos).header ? 0 : 1; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Row r = rows.get(pos);
            if (r.header) {
                LinearLayout box = new LinearLayout(host);
                box.setOrientation(LinearLayout.HORIZONTAL);
                box.setGravity(Gravity.CENTER_VERTICAL);
                box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                box.setPadding(U.dp(host, 4), U.dp(host, 8), U.dp(host, 4), U.dp(host, 4));

                LinearLayout texts = new LinearLayout(host);
                texts.setOrientation(LinearLayout.VERTICAL);
                texts.addView(U.tv(host, r.label, 13, 0xFF0F766E, true));
                if (r.count > 0) texts.addView(U.tv(host, r.count + " دفعة", 11, 0xFF5C6B77, false));
                box.addView(texts, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

                TextView amount = U.tv(host, U.money(r.total), 14, 0xFF0F1B24, true);
                amount.setGravity(android.view.Gravity.END);
                amount.setMinWidth(U.dp(host, 96));
                amount.setIncludeFontPadding(false);
                box.addView(amount);
                return box;
            }

            View row = convert;
            if (row == null) {
                row = host.getLayoutInflater().inflate(R.layout.item_row, parent, false);
                row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            }
            Map<String, Object> p = r.pay;
            String name = Store.patientName(U.s(p, "patientId"));
            if (name.isEmpty()) name = "مريض";
            String sub = U.s(p, "method");
            String note = U.s(p, "note");
            if (!note.isEmpty()) sub = sub.isEmpty() ? note : sub + " · " + note;
            if (!U.s(p, "visitId").isEmpty()) sub = sub + " · خدمة";
            String by = U.s(p, "by");
            if (!by.isEmpty()) sub = sub + " · " + by;

            ((TextView) row.findViewById(R.id.tvTitle)).setText(name);
            ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
            TextView amount = row.findViewById(R.id.tvAmount);
            amount.setTextColor(0xFF15803D);
            amount.setText(U.money(U.n(p, "amount")));
            return row;
        }
    }

    // ------------------------------------------------------------ نافذة الدفعة

    static int[] ymd(String iso) {
        try {
            return new int[]{Integer.parseInt(iso.substring(0, 4)),
                    Integer.parseInt(iso.substring(5, 7)) - 1,
                    Integer.parseInt(iso.substring(8, 10))};
        } catch (Exception e) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            return new int[]{c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)};
        }
    }

    /** المريض لسه في متابعة مفتوحة؟ (قاعدة الدكتور: اللي في متابعة مش مديون ودفعته على الحساب) */
    static boolean inFollowup(String pid) {
        for (Map<String, Object> f : Store.get("followups")) {
            if (!pid.equals(U.s(f, "patientId"))) continue;
            if (U.b(f, "done") || U.b(f, "cancelled")) continue;
            return true;
        }
        return false;
    }

    /** زيارات لسه عليها باقي — دي اللي الدفعة بتتربط بيها */
    static List<Map<String, Object>> unpaidVisits(String pid) {
        List<Map<String, Object>> out = new ArrayList<>();
        List<Map<String, Object>> pays = Store.paymentsOf(pid);
        for (Map<String, Object> v : Store.visitsOf(pid)) {
            double paid = 0;
            for (Map<String, Object> p : pays) {
                if (U.s(v, "id").equals(U.s(p, "visitId"))) paid += U.n(p, "amount");
            }
            double disc = Math.min(U.n(v, "discount"), U.n(v, "price"));
            double rem = U.round2(U.n(v, "price") - paid - disc);
            if (rem > 0.001) out.add(v);
        }
        return out;
    }

    /**
     * تسجيل دفعة: مبلغ + طريقة + تاريخ، وممكن تتربط بخدمة (زيارة لسه عليها باقي)
     * أو تتسجل على الحساب / متابعة من غير خدمة جديدة.
     */
    public static void payment(final Activity a, final String pid, final Runnable after) {
        if (!Store.can("accounts")) { U.toast(a, "الفلوس دي صلاحية المدير"); return; }
        final Map<String, Object> p = Store.patient(pid);
        if (p == null) return;

        final View v = a.getLayoutInflater().inflate(R.layout.dialog_payment, null);
        v.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        ((TextView) v.findViewById(R.id.tvPatient)).setText(U.s(p, "name"));

        final double bal = Store.balance(pid);
        final boolean fu = inFollowup(pid);
        final List<Map<String, Object>> visits = unpaidVisits(pid);
        TextView tvBal = v.findViewById(R.id.tvBalance);
        String balTxt = bal > 0.001 ? "عليه " + U.money(bal) : bal < -0.001 ? "ليه " + U.money(-bal) : "حسابه مسدد";
        if (fu) balTxt = balTxt + " · في متابعة";
        tvBal.setText(balTxt);

        final EditText etAmount = v.findViewById(R.id.etAmount);
        if (bal > 0.001) etAmount.setText(String.valueOf((long) Math.round(bal)));

        final Spinner spMethod = v.findViewById(R.id.spMethod);
        spMethod.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, METHODS));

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

        // خدمة / متابعة
        final View llType = v.findViewById(R.id.llType);
        final View llVisit = v.findViewById(R.id.llVisit);
        final TextView tvTypeHint = v.findViewById(R.id.tvTypeHint);
        final Button btnService = v.findViewById(R.id.btnTypeService);
        final Button btnFu = v.findViewById(R.id.btnTypeFollowup);
        final Spinner spVisit = v.findViewById(R.id.spVisit);

        final List<String> visitLabels = new ArrayList<>();
        for (Map<String, Object> vis : visits) {
            String svc = U.s(vis, "serviceName");
            if (svc.isEmpty()) svc = "خدمة";
            visitLabels.add(svc + " — " + U.dmy(U.s(vis, "date")));
        }
        if (visitLabels.isEmpty()) visitLabels.add("مفيش زيارة عليها باقي");
        spVisit.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, visitLabels));

        llType.setVisibility(View.VISIBLE);
        final boolean[] serviceMode = {!fu && !visits.isEmpty()};

        final Runnable paint = new Runnable() {
            @Override public void run() {
                boolean sm = serviceMode[0];
                llVisit.setVisibility(sm ? View.VISIBLE : View.GONE);
                btnService.setBackgroundResource(sm ? R.drawable.bg_btn_primary : R.drawable.bg_btn_ghost);
                btnService.setTextColor(sm ? 0xFFFFFFFF : 0xFF0F1B24);
                btnFu.setBackgroundResource(sm ? R.drawable.bg_btn_ghost : R.drawable.bg_btn_primary);
                btnFu.setTextColor(sm ? 0xFF0F1B24 : 0xFFFFFFFF);
                if (sm) tvTypeHint.setText("الدفعة بتتربط بالزيارة اللي لسه عليها فلوس.");
                else tvTypeHint.setText(fu
                        ? "المريض في متابعة — الدفعة بتتسجل على الحساب من غير خدمة جديدة."
                        : "الدفعة بتتسجل على الحساب من غير خدمة.");
            }
        };
        btnService.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { serviceMode[0] = true; paint.run(); }
        });
        btnFu.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { serviceMode[0] = false; paint.run(); }
        });
        paint.run();

        final EditText etNote = v.findViewById(R.id.etNote);
        if (fu) etNote.setText("متابعة");

        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("دفعة جديدة")
                .setView(v)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        double amt = U.round2(U.num(etAmount.getText().toString()));
                        if (amt <= 0) { U.toast(a, "اكتب المبلغ"); return; }
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("patientId", pid);
                        rec.put("amount", amt);
                        rec.put("date", date[0]);
                        rec.put("method", spMethod.getSelectedItem() == null ? "كاش" : spMethod.getSelectedItem().toString());
                        String note = etNote.getText().toString().trim();
                        if (serviceMode[0] && !visits.isEmpty()) {
                            int idx = spVisit.getSelectedItemPosition();
                            Map<String, Object> vis = visits.get(Math.max(0, Math.min(idx, visits.size() - 1)));
                            rec.put("visitId", U.s(vis, "id"));
                            if (note.isEmpty()) note = "مع الزيارة";
                        } else if (note.isEmpty() && fu) {
                            note = "متابعة";
                        }
                        rec.put("note", note);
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
}
