package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ملف المريض: البيانات، الحساب (للمدير بس)، الزيارات، المدفوعات، دفعة جديدة، وتعديل البيانات.
 * كل الأرقام المالية ورا Store.can("accounts") — المساعد ميشوفش أي مبلغ.
 */
public class PatientActivity extends Activity {

    public static void open(Context c, String pid) {
        Intent i = new Intent(c, PatientActivity.class);
        i.putExtra("pid", pid);
        c.startActivity(i);
    }

    static final int TAB_VISITS = 0, TAB_PAYMENTS = 1;

    String pid;
    LinearLayout body;
    TextView tvTitle;
    Button btnVisits, btnPayments;
    int tab = TAB_VISITS;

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
        btnVisits = findViewById(R.id.btnTabVisits);
        btnPayments = findViewById(R.id.btnTabPayments);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        findViewById(R.id.btnEdit).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { edit(); }
        });
        btnVisits.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tab = TAB_VISITS; render(); }
        });
        btnPayments.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { tab = TAB_PAYMENTS; render(); }
        });

        Store.addListener(onData);
        render();
        if (Store.lastSync == 0) Store.refresh(null);
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    void edit() {
        Map<String, Object> p = Store.patient(pid);
        if (p != null) Dlg.editPatient(this, p, null);
    }

    // ------------------------------------------------------------ الرسم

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
        if (body == null) return;
        final boolean money = Store.can("accounts");
        if (!money) tab = TAB_VISITS;

        Map<String, Object> p = Store.patient(pid);
        body.removeAllViews();

        if (p == null) {
            tvTitle.setText("ملف المريض");
            btnVisits.setVisibility(View.GONE);
            btnPayments.setVisibility(View.GONE);
            LinearLayout c = card();
            String msg;
            if (!Store.ok && !Store.err.isEmpty()) msg = "مش قادر أوصل للسحابة: " + Store.err;
            else if (Store.lastSync == 0) msg = "بيحمّل بيانات المرضى…";
            else msg = "المريض مش موجود — يمكن اتمسح من جهاز تاني.";
            c.addView(U.tv(this, msg, 15, 0xFF5C6B77, false));
            Button back = new Button(this);
            back.setText("رجوع للمرضى");
            back.setBackgroundResource(R.drawable.bg_btn_soft);
            back.setTextColor(0xFF0F766E);
            back.setAllCaps(false);
            back.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { finish(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(this, 12);
            c.addView(back, lp);
            return;
        }

        final String name = U.s(p, "name");
        tvTitle.setText(name);
        btnVisits.setVisibility(View.VISIBLE);
        btnPayments.setVisibility(money ? View.VISIBLE : View.GONE);

        // ---------------------------------------------- بيانات المريض
        LinearLayout head = card();
        head.addView(U.tv(this, name, 20, 0xFF0F1B24, true));

        String phone = U.s(p, "phone");
        if (!phone.isEmpty()) {
            final String tel = phone;
            TextView ph = U.tv(this, "📞 " + phone, 14, 0xFF0F766E, false);
            ph.setPadding(0, U.dp(this, 6), 0, 0);
            ph.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try { startActivity(new Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + tel))); } catch (Exception ignored) { }
                }
            });
            head.addView(ph);
        }
        String address = U.s(p, "address");
        if (!address.isEmpty()) {
            TextView t = U.tv(this, "📍 " + address, 13, 0xFF5C6B77, false);
            t.setPadding(0, U.dp(this, 4), 0, 0);
            head.addView(t);
        }
        String notes = U.s(p, "notes");
        if (!notes.isEmpty()) {
            TextView t = U.tv(this, "📝 " + notes, 13, 0xFF5C6B77, false);
            t.setPadding(0, U.dp(this, 4), 0, 0);
            head.addView(t);
        }

        List<Map<String, Object>> visits = Store.visitsOf(pid);
        List<Map<String, Object>> pays = money ? Store.paymentsOf(pid) : new ArrayList<Map<String, Object>>();

        // ---------------------------------------------- الحساب (مدير بس)
        if (money) {
            double charges = Store.charges(pid);
            double paid = Store.paid(pid);
            double discTotal = Store.discountTotal(pid);
            double bal = U.round2(charges - paid - discTotal);

            // الزيارة الحالية = الأحدث، والباقي من القديم هو «متأخر من قبل» — نفس حساب صفحة الويب
            Map<String, Object> cur = visits.isEmpty() ? null : visits.get(0);
            double curNet = cur == null ? 0 : net(cur);
            double olderNet = U.round2(charges - curNet);
            double carried = Math.max(0, Math.min(bal, U.round2(olderNet - paid)));

            LinearLayout stats = card();
            LinearLayout r1 = new LinearLayout(this);
            r1.setOrientation(LinearLayout.HORIZONTAL);
            stats.addView(r1);
            r1.addView(stat("الخدمات", U.money(charges), 0xFF0F1B24), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r1.addView(stat("المدفوع", U.money(paid), 0xFF15803D), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            LinearLayout r2 = new LinearLayout(this);
            r2.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp2.topMargin = U.dp(this, 10);
            stats.addView(r2, lp2);
            r2.addView(stat("الخصومات", U.money(discTotal), 0xFF5C6B77), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            r2.addView(stat(bal >= -0.001 ? "المتبقي عليه" : "رصيد له",
                            U.money(Math.abs(bal)), bal > 0.001 ? 0xFFD92D20 : 0xFF15803D),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            if (carried > 0.001) {
                TextView t = U.tv(this, "منه " + U.money(carried) + " متأخر من زيارات قديمة", 12, 0xFFB45309, false);
                t.setPadding(0, U.dp(this, 10), 0, 0);
                stats.addView(t);
            }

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
                @Override public void onClick(View v) { PaymentsTab.payment(PatientActivity.this, pid, null); }
            });

            Button addVisit = new Button(this);
            addVisit.setText("+ زيارة");
            addVisit.setBackgroundResource(R.drawable.bg_btn_soft);
            addVisit.setTextColor(0xFF0F766E);
            addVisit.setAllCaps(false);
            LinearLayout.LayoutParams lpv = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lpv.setMarginStart(U.dp(this, 8));
            acts.addView(addVisit, lpv);
            addVisit.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { VisitDlg.addVisit(PatientActivity.this, pid, null); }
            });

            Button editBtn = new Button(this);
            editBtn.setText("تعديل البيانات");
            editBtn.setBackgroundResource(R.drawable.bg_btn_soft);
            editBtn.setTextColor(0xFF0F766E);
            editBtn.setAllCaps(false);
            LinearLayout.LayoutParams lpe = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
            lpe.setMarginStart(U.dp(this, 8));
            acts.addView(editBtn, lpe);
            editBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { edit(); }
            });
            Button addDisc = new Button(this);
            addDisc.setText("+ خصم على الحساب");
            addDisc.setBackgroundResource(R.drawable.bg_btn_ghost);
            addDisc.setTextColor(0xFF0F1B24);
            addDisc.setAllCaps(false);
            LinearLayout.LayoutParams lpd = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lpd.topMargin = U.dp(this, 8);
            stats.addView(addDisc, lpd);
            addDisc.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { VisitDlg.addDiscount(PatientActivity.this, pid, null); }
            });
        } else {
            LinearLayout acts = card();
            Button editBtn = new Button(this);
            editBtn.setText("تعديل البيانات");
            editBtn.setBackgroundResource(R.drawable.bg_btn_soft);
            editBtn.setTextColor(0xFF0F766E);
            editBtn.setAllCaps(false);
            acts.addView(editBtn, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            editBtn.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { edit(); }
            });
        }

        // ---------------------------------------------- التابات
        btnVisits.setText("الزيارات (" + visits.size() + ")");
        btnPayments.setText("المدفوعات (" + pays.size() + ")");
        seg(btnVisits, tab == TAB_VISITS);
        seg(btnPayments, tab == TAB_PAYMENTS);

        LinearLayout listCard = card();
        if (tab == TAB_VISITS) {
            if (visits.isEmpty()) {
                listCard.addView(U.tv(this, "مفيش زيارات لسه — أول حجز يخلص هيتسجل هنا.", 13, 0xFF5C6B77, false));
            } else {
                for (int i = 0; i < visits.size(); i++) {
                    Map<String, Object> v = visits.get(i);
                    String sub = U.dmy(U.s(v, "date"));
                    String vn = U.s(v, "notes");
                    if (!vn.isEmpty()) sub = sub + " · " + vn;
                    String amount = "";
                    String status = "";
                    if (money) {
                        amount = U.money(U.n(v, "price"));
                        double vp = visitPaid(v);
                        double rest = U.round2(U.n(v, "price") - vp);
                        if (rest > 0.001) {
                            status = "الباقي " + U.money(rest);
                        } else if (U.n(v, "price") > 0.001) {
                            status = "مسدد";
                        } else if (disc(v) > 0.001) {
                            status = "بالخصم";
                        } else {
                            status = "مدفعش";
                        }
                        if (disc(v) > 0.001) {
                            sub = sub + " · الخصم " + U.money(disc(v)) + " من " + U.money(gross(v));
                        }
                    }
                    int color = status.startsWith("الباقي") ? 0xFFD92D20 : status.equals("مسدد") ? 0xFF15803D : 0xFF5C6B77;
                    final Map<String, Object> fv = v;
                    View vr = row(listCard, names(v), sub, amount, status, color);
                    if (money) {
                        vr.setOnClickListener(new View.OnClickListener() {
                            @Override public void onClick(View x) {
                                VisitDlg.editMovement(PatientActivity.this, "visits", fv, null);
                            }
                        });
                    }
                    listCard.addView(vr);
                    if (i < visits.size() - 1) listCard.addView(divider());
                }
            }
        } else {
            if (pays.isEmpty()) {
                listCard.addView(U.tv(this, "مفيش مدفوعات لسه.", 13, 0xFF5C6B77, false));
            } else {
                for (int i = 0; i < pays.size(); i++) {
                    Map<String, Object> pay = pays.get(i);
                    String method = U.s(pay, "method");
                    if (method.isEmpty()) method = "كاش";
                    String sub = U.dmy(U.s(pay, "date")) + " · " + method;
                    String note = U.s(pay, "note");
                    if (!note.isEmpty()) sub = sub + " · " + note;
                    String by = U.s(pay, "by");
                    if (!by.isEmpty()) sub = sub + " · سجلها " + by;
                    final Map<String, Object> fp = pay;
                    View pr = row(listCard, "دفعة", sub, U.money(U.n(pay, "amount")), "", 0xFF5C6B77);
                    pr.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View x) {
                            VisitDlg.editMovement(PatientActivity.this, "payments", fp, null);
                        }
                    });
                    listCard.addView(pr);
                    if (i < pays.size() - 1) listCard.addView(divider());
                }
            }
        }
    }

    void seg(Button b, boolean on) {
        b.setBackgroundResource(on ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
        b.setTextColor(on ? 0xFFFFFFFF : 0xFF0F766E);
    }

    LinearLayout stat(String label, String value, int color) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(U.tv(this, label, 12, 0xFF5C6B77, false));
        TextView v = U.tv(this, value, 16, color, true);
        v.setGravity(Gravity.START);
        c.addView(v);
        return c;
    }

    View row(LinearLayout parent, String title, String sub, String amount, String status, int statusColor) {
        // لازم البارنت عشان السطر ياخد عرض الكارت كامل والمبلغ يروح على الطرف
        View row = getLayoutInflater().inflate(R.layout.item_row, parent, false);
        ((TextView) row.findViewById(R.id.tvTitle)).setText(title);
        TextView s = row.findViewById(R.id.tvSub);
        if (sub == null || sub.isEmpty()) s.setVisibility(View.GONE);
        else s.setText(sub);

        TextView a = row.findViewById(R.id.tvAmount);
        if (amount == null || amount.isEmpty()) a.setVisibility(View.GONE);
        else a.setText(amount);

        TextView st = row.findViewById(R.id.tvStatus);
        if (status == null || status.isEmpty()) st.setVisibility(View.GONE);
        else {
            st.setText(status);
            st.setTextColor(statusColor);
        }
        return row;
    }

    View divider() {
        View v = new View(this);
        v.setBackgroundColor(0xFFDDE5EA);
        v.setLayoutParams(new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, U.dp(this, 0.5f))));
        return v;
    }

    // ------------------------------------------------------------ حساب الزيارة

    /** دفعات مربوطة بالزيارة نفسها (visitId) — نفس منطق صفحة الويب */
    double visitPaid(Map<String, Object> visit) {
        String vid = U.s(visit, "id");
        if (vid.isEmpty()) return 0;
        double s = 0;
        for (Map<String, Object> p : Store.get("payments")) {
            if (vid.equals(U.s(p, "visitId"))) s += U.n(p, "amount");
        }
        return U.round2(s);
    }

    static List<Map<String, Object>> itemsOf(Map<String, Object> rec) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (rec == null) return out;
        Object o = rec.get("items");
        if (o instanceof List) {
            for (Object x : (List<?>) o) {
                if (x instanceof Map) {
                    @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) x;
                    out.add(m);
                }
            }
        }
        return out;
    }

    static double gross(Map<String, Object> rec) {
        List<Map<String, Object>> items = itemsOf(rec);
        if (items.isEmpty()) return U.round2(U.n(rec, "price"));
        double s = 0;
        for (Map<String, Object> i : items) s += U.n(i, "price");
        return U.round2(s);
    }

    static double disc(Map<String, Object> rec) {
        double d = U.n(rec, "discount");
        if (d > 0.001) return U.round2(d);
        double g = gross(rec), n = U.round2(U.n(rec, "price"));
        return g - n > 0.001 ? U.round2(g - n) : 0;
    }

    static double net(Map<String, Object> rec) {
        double g = gross(rec);
        if (g <= 0.001) return U.round2(U.n(rec, "price"));
        return U.round2(Math.max(0, g - disc(rec)));
    }

    /** أسماء الخدمات في الزيارة: «حشو + خلع» — ولو مفيش بنرجع اسم الخدمة القديم */
    static String names(Map<String, Object> rec) {
        List<Map<String, Object>> items = itemsOf(rec);
        StringBuilder b = new StringBuilder();
        for (Map<String, Object> i : items) {
            String n = U.s(i, "name").trim();
            if (n.isEmpty()) continue;
            if (b.length() > 0) b.append(" + ");
            b.append(n);
        }
        if (b.length() > 0) return b.toString();
        String svc = U.s(rec, "serviceName").trim();
        return svc.isEmpty() ? "خدمة" : svc;
    }
}
