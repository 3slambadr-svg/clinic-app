package com.drbadr.clinic;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** تاب المرضى: بحث + قايمة بالاسم والموبايل وآخر زيارة والرصيد (الرصيد للمدير بس) */
public class PatientsTab extends Tab {

    View root;
    EditText search;
    ListView lv;
    MapAdapter ad;
    final List<Map<String, Object>> shown = new ArrayList<>();
    final Map<String, String> lastVisit = new HashMap<>();
    final Map<String, Double> balances = new HashMap<>();

    public PatientsTab(MainActivity host) {
        super(host);
    }

    @Override
    public View build() {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), 0);

        search = new EditText(host);
        search.setHint("ابحث بالاسم أو الموبايل");
        search.setSingleLine(true);
        search.setBackgroundResource(R.drawable.bg_search);
        search.setPadding(U.dp(host, 14), U.dp(host, 10), U.dp(host, 14), U.dp(host, 10));
        col.addView(search);

        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, U.dp(host, 10), 0, U.dp(host, 10));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(host, R.layout.item_patient, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                String pid = U.s(item, "id");
                ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(U.s(item, "name")));
                String phone = U.s(item, "phone");
                String lv1 = lastVisit.get(pid);
                String sub = phone.isEmpty() ? "مفيش رقم" : phone;
                if (lv1 != null && !lv1.isEmpty()) sub = sub + " · آخر زيارة " + U.dmy(lv1);
                U.twoLine((TextView) row.findViewById(R.id.tvName), U.s(item, "name"), sub);

                TextView amount = row.findViewById(R.id.tvAmount);
                if (!Store.can("accounts")) {
                    amount.setVisibility(View.GONE);
                } else {
                    amount.setVisibility(View.VISIBLE);
                    amount.setTextSize(14);
                    double bal = balances.containsKey(pid) ? balances.get(pid) : 0;
                    if (bal > 0.001) {
                        amount.setText(U.money(bal));
                        amount.setTextColor(0xFFD92D20);
                    } else if (bal < -0.001) {
                        amount.setText(U.money(-bal));
                        amount.setTextColor(0xFF15803D);
                    } else {
                        amount.setText("مسدد");
                        amount.setTextColor(0xFF15803D);
                        amount.setTextSize(12);
                    }
                }
            }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                PatientActivity.open(host, U.s(shown.get(pos), "id"));
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { update(); }
        });

        root = col;
        return root;
    }

    @Override
    public void update() {
        lastVisit.clear();
        balances.clear();
        Map<String, Double> ch = new HashMap<>(), pd = new HashMap<>(), dc = new HashMap<>();
        for (Map<String, Object> v : Store.get("visits")) {
            String pid = U.s(v, "patientId");
            String d = U.s(v, "date");
            String cur = lastVisit.get(pid);
            if (cur == null || d.compareTo(cur) > 0) lastVisit.put(pid, d);
            ch.put(pid, (ch.containsKey(pid) ? ch.get(pid) : 0) + U.n(v, "price"));
        }
        for (Map<String, Object> v : Store.get("payments")) {
            String pid = U.s(v, "patientId");
            pd.put(pid, (pd.containsKey(pid) ? pd.get(pid) : 0) + U.n(v, "amount"));
        }
        for (Map<String, Object> v : Store.get("discounts")) {
            String pid = U.s(v, "patientId");
            dc.put(pid, (dc.containsKey(pid) ? dc.get(pid) : 0) + U.n(v, "amount"));
        }
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = U.s(p, "id");
            double c1 = ch.containsKey(pid) ? ch.get(pid) : 0;
            double p1 = pd.containsKey(pid) ? pd.get(pid) : 0;
            double d1 = dc.containsKey(pid) ? dc.get(pid) : 0;
            balances.put(pid, U.round2(c1 - p1 - d1));
        }

        String q = search.getText().toString().trim();
        shown.clear();
        for (Map<String, Object> p : Store.patientsSorted()) {
            if (q.isEmpty() || U.s(p, "name").contains(q) || U.s(p, "phone").contains(q)) shown.add(p);
        }
        ad.notifyDataSetChanged();
    }
}
