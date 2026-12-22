package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;
import java.util.Map;

public class PatientActivity extends Activity {

    public static void open(Context c, String pid) {
        Intent i = new Intent(c, PatientActivity.class);
        i.putExtra("pid", pid);
        c.startActivity(i);
    }

    String pid;
    LinearLayout body;
    TextView tvTitle;

    final Runnable onData = new Runnable() {
        @Override public void run() { render(); }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_patient);
        pid = getIntent().getStringExtra("pid");
        body = findViewById(R.id.body);
        tvTitle = findViewById(R.id.tvTitle);
        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnEdit).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Map<String, Object> p = Store.patient(pid);
                if (p != null) Dlg.editPatient(PatientActivity.this, p, null);
            }
        });
        Store.addListener(onData);
        render();
        if (Store.lastSync == 0) Store.refresh(null);
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setPadding(U.dp(this, 14), U.dp(this, 14), U.dp(this, 14), U.dp(this, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = U.dp(this, 10);
        body.addView(c, lp);
        return c;
    }

    void render() {
        Map<String, Object> p = Store.patient(pid);
        body.removeAllViews();
        if (p == null) {
            tvTitle.setText("ملف المريض");
            body.addView(U.tv(this, "المريض مش موجود — يمكن اتمسح من جهاز تاني.", 15, 0xFF5C6B77, false));
            return;
        }
        String name = U.s(p, "name");
        tvTitle.setText(name);

        // بيانات المريض
        LinearLayout head = card();
        head.addView(U.tv(this, name, 20, 0xFF0F1B24, true));
        String phone = U.s(p, "phone");
        if (!phone.isEmpty()) {
            final TextView ph = U.tv(this, "📞 " + phone, 14, 0xFF0F766E, false);
            ph.setPadding(0, U.dp(this, 4), 0, U.dp(this, 4));
            ph.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone))); } catch (Exception ignored) { }
                }
            });
            head.addView(ph);
        }
        String address = U.s(p, "address");
        if (!address.isEmpty()) head.addView(U.tv(this, "📍 " + address, 13, 0xFF5C6B77, false));
        String notes = U.s(p, "notes");
        if (!notes.isEmpty()) head.addView(U.tv(this, "📝 " + notes, 13, 0xFF5C6B77, false));

        // الفلوس للمدير بس — نفس قاعدة صفحة الويب
        final boolean money = Store.can("accounts");
        if (money) {
            double ch = Store.charges(pid), pd = Store.paid(pid), dc = Store.discountTotal(pid);
            double bal = U.round2(ch - pd - dc);
            LinearLayout stats = card();
            LinearLayout row1 = new LinearLayout(this);
            row1.setOrientation(LinearLayout.HORIZONTAL);
            stats.addView(row1);
            row1.addView(stat("الخدمات", U.money(ch), 0xFF0F1B24), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row1.addView(stat("المدفوع", U.money(pd), 0xFF15803D), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            LinearLayout row2 = new LinearLayout(this);
            row2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(this, 10);
            stats.addView(row2, lp);
            row2.addView(stat("الخصومات", U.money(dc), 0xFF5C6B77), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            row2.addView(stat(bal >= 0 ? "المتبقي عليه" : "رصيد له",
                    U.money(Math.abs(bal)), bal > 0.001 ? 0xFFD92D20 : 0xFF15803D),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            LinearLayout acts = new LinearLayout(this);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lpa = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpa.topMargin = U.dp(this, 12);
            stats.addView(acts, lpa);

            Button pay = new Button(this);
            pay.setText("+ دفعة");
            pay.setBackgroundResource(R.drawable.bg_btn_primary);
            pay.setTextColor(0xFFFFFFFF);
            pay.setAllCaps(false);
            acts.addView(pay, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            pay.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Dlg.payment(PatientActivity.this, pid, null); }
            });

            Button edit = new Button(this);
            edit.setText("تعديل البيانات");
            edit.setBackgroundResource(R.drawable.bg_btn_soft);
            edit.setTextColor(0xFF0F766E);
            edit.setAllCaps(false);
            LinearLayout.LayoutParams lpe = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lpe.setMarginStart(U.dp(this, 8));
            acts.addView(edit, lpe);
            edit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Map<String, Object> pp = Store.patient(pid);
                    if (pp != null) Dlg.editPatient(PatientActivity.this, pp, null);
                }
            });
        } else {
            LinearLayout acts = card();
            Button edit = new Button(this);
            edit.setText("تعديل البيانات");
            edit.setBackgroundResource(R.drawable.bg_btn_soft);
            edit.setTextColor(0xFF0F766E);
            edit.setAllCaps(false);
            acts.addView(edit);
            edit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Map<String, Object> pp = Store.patient(pid);
                    if (pp != null) Dlg.editPatient(PatientActivity.this, pp, null);
                }
            });
        }

        // الزيارات
        List<Map<String, Object>> visits = Store.visitsOf(pid);
        LinearLayout vCard = card();
        vCard.addView(U.tv(this, "الزيارات (" + visits.size() + ")", 15, 0xFF0F1B24, true));
        if (visits.isEmpty()) {
            vCard.addView(U.tv(this, "مفيش زيارات لسه — أول حجز يخلص هيتسجل هنا.", 13, 0xFF5C6B77, false));
        } else {
            for (Map<String, Object> v : visits) {
                vCard.addView(rowLine(U.s(v, "serviceName"), U.dmy(U.s(v, "date")) +
                        (U.s(v, "notes").isEmpty() ? "" : " · " + U.s(v, "notes")),
                        money ? U.money(U.n(v, "price")) : ""));
            }
        }

        // المدفوعات
        if (money) {
            List<Map<String, Object>> pays = Store.paymentsOf(pid);
            LinearLayout pCard = card();
            pCard.addView(U.tv(this, "المدفوعات (" + pays.size() + ")", 15, 0xFF0F1B24, true));
            if (pays.isEmpty()) {
                pCard.addView(U.tv(this, "مفيش مدفوعات.", 13, 0xFF5C6B77, false));
            } else {
                for (Map<String, Object> pay : pays) {
                    String sub = U.dmy(U.s(pay, "date")) + " · " + U.s(pay, "method");
                    String note = U.s(pay, "note");
                    if (!note.isEmpty()) sub = sub + " · " + note;
                    pCard.addView(rowLine("دفعة", sub, U.money(U.n(pay, "amount"))));
                }
            }
        }
    }

    LinearLayout stat(String label, String value, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(U.tv(this, label, 12, 0xFF5C6B77, false));
        c.addView(U.tv(this, value, 16, color, true));
        return c;
    }

    View rowLine(String title, String sub, String amount) {
        View row = getLayoutInflater().inflate(R.layout.item_row, null);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
        TextView a = row.findViewById(R.id.tvAmount);
        if (amount == null || amount.isEmpty()) a.setVisibility(View.GONE);
        else a.setText(amount);
        return row;
    }
}
