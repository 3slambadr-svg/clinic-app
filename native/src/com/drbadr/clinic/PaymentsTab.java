package com.drbadr.clinic;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** تاب المدفوعات: تحصيل النهاردة والشهر + آخر الدفعات + تسجيل دفعة */
public class PaymentsTab extends Tab {

    View root;
    ListView lv;
    MapAdapter ad;
    TextView tvToday, tvMonth;
    final List<Map<String, Object>> shown = new ArrayList<>();

    public PaymentsTab(MainActivity host) {
        super(host);
    }

    @Override
    public View build() {
        FrameLayout frame = new FrameLayout(host);
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), 0);

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(U.dp(host, 14), U.dp(host, 12), U.dp(host, 14), U.dp(host, 12));

        LinearLayout c1 = new LinearLayout(host);
        c1.setOrientation(LinearLayout.VERTICAL);
        c1.addView(U.tv(host, "تحصيل النهاردة", 12, 0xFF5C6B77, false));
        tvToday = U.tv(host, "0", 17, 0xFF0F1B24, true);
        c1.addView(tvToday);

        LinearLayout c2 = new LinearLayout(host);
        c2.setOrientation(LinearLayout.VERTICAL);
        c2.addView(U.tv(host, "تحصيل الشهر", 12, 0xFF5C6B77, false));
        tvMonth = U.tv(host, "0", 17, 0xFF0F1B24, true);
        c2.addView(tvMonth);

        card.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        card.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        col.addView(card);

        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, U.dp(host, 10), 0, U.dp(host, 80));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(host, R.layout.item_patient, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(Store.patientName(U.s(item, "patientId"))));
                String note = U.s(item, "note");
                String sub = U.dmy(U.s(item, "date")) + " · " + U.s(item, "method");
                if (!note.isEmpty()) sub = sub + " · " + note;
                U.twoLine((TextView) row.findViewById(R.id.tvName), Store.patientName(U.s(item, "patientId")), sub);
                TextView amount = row.findViewById(R.id.tvAmount);
                amount.setVisibility(View.VISIBLE);
                amount.setTextSize(14);
                amount.setTextColor(0xFF15803D);
                amount.setText(U.money(U.n(item, "amount")));
            }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                PatientActivity.open(host, U.s(shown.get(pos), "patientId"));
            }
        });

        Button fab = new Button(host);
        fab.setText("+ دفعة");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(0xFFFFFFFF);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dlg.pickPatient(host, new Dlg.Picked() {
                    @Override public void onPick(String pid) {
                        Dlg.payment(host, pid, null);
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

    @Override
    public void update() {
        String today = U.todayISO();
        tvToday.setText(U.money(Store.paidOn(today)));
        tvMonth.setText(U.money(Store.paidInMonth(today.substring(0, 7))));
        shown.clear();
        shown.addAll(Store.paymentsSorted());
        ad.notifyDataSetChanged();
    }
}
