package com.drbadr.clinic;

import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * تاب المرضى: بحث بالاسم أو الموبايل + قايمة أفقية، الاسم كامل في سطر واحد،
 * وتحته الموبايل وعدد الزيارات وآخر زيارة، والرصيد على اليمين (للمدير بس).
 * مفيش سحب دوري: البيانات من ذاكرة Store اللي بتتحمل لما التطبيق يفتح أو بالتحديث اليدوي.
 */
public class PatientsTab extends Tab {

    View root;
    EditText search;
    ListView lv;
    MapAdapter ad;
    TextView tvCount;
    TextView tvEmpty;

    final List<Map<String, Object>> shown = new ArrayList<>();
    final Map<String, String> lastVisit = new HashMap<>();
    final Map<String, Integer> visitsCount = new HashMap<>();
    final Map<String, Double> balances = new HashMap<>();

    public PatientsTab(MainActivity host) {
        super(host);
    }

    @Override
    public View build() {
        if (root != null) return root;

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), 0);

        tvCount = U.tv(host, "", 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = U.dp(host, 8);
        col.addView(tvCount, clp);

        // مربع البحث: أيقونة + حقل + نص إرشادي كـTextView فوقه
        // (هينت الـEditText مش مضمون يظهر على كل الأجهزة، فالـplaceholder مضمون)
        FrameLayout searchBox = new FrameLayout(host);
        searchBox.setBackgroundResource(R.drawable.bg_search);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        col.addView(searchBox, slp);

        search = new EditText(host);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(null);
        search.setPadding(U.dp(host, 44), U.dp(host, 10), U.dp(host, 14), U.dp(host, 10));
        searchBox.addView(search, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView hint = U.tv(host, "ابحث بالاسم أو الموبايل", 15, 0xFF5C6B77, false);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.START;
        hlp.setMarginStart(U.dp(host, 44));
        searchBox.addView(hint, hlp);

        final ImageView mag = new ImageView(host);
        mag.setImageResource(R.drawable.ic_search);
        mag.setColorFilter(0xFF5C6B77);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(U.dp(host, 18), U.dp(host, 18));
        mlp.gravity = android.view.Gravity.CENTER_VERTICAL | android.view.Gravity.END;
        mlp.setMarginEnd(U.dp(host, 14));
        searchBox.addView(mag, mlp);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                hint.setVisibility(s.length() == 0 ? View.VISIBLE : View.GONE);
            }
        });

        FrameLayout box = new FrameLayout(host);
        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, U.dp(host, 10), 0, U.dp(host, 12));
        lv.setClipToPadding(false);
        box.addView(lv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        tvEmpty = U.tv(host, "", 14, 0xFF5C6B77, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(U.dp(host, 24), U.dp(host, 40), U.dp(host, 24), U.dp(host, 24));
        tvEmpty.setVisibility(View.GONE);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.TOP;
        box.addView(tvEmpty, elp);

        col.addView(box, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(host, R.layout.item_patient, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                String pid = U.s(item, "id");
                String name = U.s(item, "name");
                String phone = U.s(item, "phone");

                ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(name));

                // الاسم لوحده في سطر واحد — بيلف لسطر تاني بدل ما يتقص
                TextView tvName = row.findViewById(R.id.tvName);

                int vc = visitsCount.containsKey(pid) ? visitsCount.get(pid) : 0;
                String last = lastVisit.get(pid);
                StringBuilder sub = new StringBuilder();
                sub.append(phone.isEmpty() ? "مفيش موبايل" : phone);
                sub.append(" · ").append(vc == 0 ? "مفيش زيارات" : vc + " زيارة");
                if (last != null && !last.isEmpty() && !(vc == 1 && last.equals(U.todayISO()))) {
                    sub.append(" · آخر زيارة ").append(U.dmy(last));
                }
                // الاسم + التفاصيل في نفس الـTextView (سطرين) — أضمن في الرندر وبيوفر مساحة
                U.twoLine(tvName, name, sub.toString());

                TextView amount = row.findViewById(R.id.tvAmount);
                TextView badge = row.findViewById(R.id.tvBadge);
                if (!Store.can("accounts")) {
                    // المساعد ميشوفش ولا مبلغ — نفس قاعدة صفحة الويب
                    amount.setVisibility(View.GONE);
                    badge.setVisibility(View.GONE);
                } else {
                    amount.setVisibility(View.VISIBLE);
                    badge.setVisibility(View.VISIBLE);
                    double bal = balances.containsKey(pid) ? balances.get(pid) : 0;
                    if (bal > 0.001) {
                        amount.setText(U.money(bal));
                        amount.setTextColor(0xFFD92D20);
                        badge.setText("عليه");
                        badge.setTextColor(0xFFD92D20);
                    } else if (bal < -0.001) {
                        amount.setText(U.money(-bal));
                        amount.setTextColor(0xFF15803D);
                        badge.setText("ليه");
                        badge.setTextColor(0xFF15803D);
                    } else {
                        amount.setText("");
                        badge.setText("مسدد");
                        badge.setTextColor(0xFF5C6B77);
                    }
                }
            }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos < 0 || pos >= shown.size()) return;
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
        if (root == null) return;

        lastVisit.clear();
        visitsCount.clear();
        balances.clear();

        final boolean money = Store.can("accounts");

        Map<String, Double> ch = new HashMap<>(), pd = new HashMap<>(), dc = new HashMap<>();
        for (Map<String, Object> v : Store.get("visits")) {
            String pid = U.s(v, "patientId");
            String d = U.s(v, "date");
            String cur = lastVisit.get(pid);
            if (cur == null || d.compareTo(cur) > 0) lastVisit.put(pid, d);
            Integer n = visitsCount.get(pid);
            visitsCount.put(pid, n == null ? 1 : n + 1);
            ch.put(pid, (ch.containsKey(pid) ? ch.get(pid) : 0) + U.n(v, "price"));
        }
        if (money) {
            for (Map<String, Object> p : Store.get("payments")) {
                String pid = U.s(p, "patientId");
                pd.put(pid, (pd.containsKey(pid) ? pd.get(pid) : 0) + U.n(p, "amount"));
            }
            for (Map<String, Object> d : Store.get("discounts")) {
                String pid = U.s(d, "patientId");
                dc.put(pid, (dc.containsKey(pid) ? dc.get(pid) : 0) + U.n(d, "amount"));
            }
            for (Map<String, Object> p : Store.get("patients")) {
                String pid = U.s(p, "id");
                double c1 = ch.containsKey(pid) ? ch.get(pid) : 0;
                double p1 = pd.containsKey(pid) ? pd.get(pid) : 0;
                double d1 = dc.containsKey(pid) ? dc.get(pid) : 0;
                balances.put(pid, U.round2(c1 - p1 - d1));
            }
        }

        String q = search.getText().toString().trim();
        String qn = digits(q).toLowerCase(Locale.US);
        shown.clear();
        for (Map<String, Object> p : Store.patientsSorted()) {
            if (qn.isEmpty()) { shown.add(p); continue; }
            String nm = U.s(p, "name").toLowerCase(Locale.US);
            String ph = digits(U.s(p, "phone"));
            if (nm.contains(qn) || ph.contains(qn)) shown.add(p);
        }
        ad.notifyDataSetChanged();

        int total = Store.get("patients").size();
        StringBuilder head = new StringBuilder();
        head.append(total == 0 ? "مفيش مرضى" : (total == 1 ? "مريض واحد" : total + " مريض"));
        if (money) {
            double due = 0;
            for (Double b : balances.values()) if (b != null && b > 0.001) due += b;
            if (due > 0.001) head.append(" · عليهم ").append(U.money(U.round2(due)));
        }
        if (!qn.isEmpty()) head.append(" · ظاهر ").append(shown.size());
        tvCount.setText(head.toString());

        if (shown.isEmpty()) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (total == 0) {
                if (Store.lastSync == 0 && Store.ok) tvEmpty.setText("بيتم التحميل من السحابة…");
                else tvEmpty.setText("مفيش مرضى لسه.\nالمريض بيتضاف أول ما تعمل حجز جديد.");
            } else {
                tvEmpty.setText("مفيش مريض بالاسم أو الرقم ده.");
            }
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    /** أرقام عربية (٠١٢) أو فارسية (۰۱۲) تتحوّل لأرقام عادية عشان البحث بالموبايل يشتغل بأي طريقة كتابة */
    static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            b.append(c);
        }
        return b.toString();
    }
}
