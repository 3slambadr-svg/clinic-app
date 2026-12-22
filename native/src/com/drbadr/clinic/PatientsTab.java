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
import java.util.LinkedHashMap;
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
    TextView tvCountPill;
    LinearLayout countPillBox;
    TextView tvEmpty;
    TextView retry;
    TextView addPatientBtn;
    LinearLayout emptyBox;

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
        col.setBackgroundColor(Skin.BG);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setFocusableInTouchMode(true);
        int pad = U.dp(host, Skin.PAGE_PAD);

        // ---------- عنوان الصفحة: «المرضى» + شارة العدد + «+ مريض جديد» (نفس ترتيب الويب)
        LinearLayout head = Skin.row(host);
        head.setPadding(pad, U.dp(host, 14), pad, 0);
        head.addView(Skin.pageTitle(host, "المرضى"));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(U.dp(host, 8));
        countPillBox = new LinearLayout(host);
        countPillBox.setOrientation(LinearLayout.HORIZONTAL);
        head.addView(countPillBox, tlp);
        head.addView(Skin.spacer(host));
        TextView newBtn = Skin.button(host, "+ مريض جديد", Skin.BTN_PRIMARY);
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { newPatientDialog(); }
        });
        head.addView(newBtn);
        col.addView(head);

        // ---------- الكارت: البحث + القايمة
        LinearLayout card = Skin.card(host);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        clp.setMargins(pad, U.dp(host, 14), pad, U.dp(host, 14));
        col.addView(card, clp);

        LinearLayout searchWrap = new LinearLayout(host);
        searchWrap.setOrientation(LinearLayout.VERTICAL);
        searchWrap.addView(Skin.fieldLabel(host, "بحث بالاسم أو الرقم"));
        search = Skin.input(host, "اكتب اسم المريض أو رقم الموبايل");
        searchWrap.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, U.dp(host, 44)));
        card.addView(searchWrap);

        tvCount = U.tv(host, "", 12, Skin.MUTED, false);
        LinearLayout.LayoutParams cntLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cntLp.topMargin = U.dp(host, 8);
        card.addView(tvCount, cntLp);

        FrameLayout box = new FrameLayout(host);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        boxLp.topMargin = U.dp(host, 8);
        card.addView(box, boxLp);

        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(0, 0, 0, 0);
        lv.setClipToPadding(false);
        lv.setVerticalScrollBarEnabled(false);
        lv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        lv.setSelector(new android.graphics.drawable.ColorDrawable(0));
        box.addView(lv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // الحالة الفاضية زي الصفحة: كلام + زرار «ضيف مريض»
        emptyBox = new LinearLayout(host);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER_HORIZONTAL);
        emptyBox.setPadding(U.dp(host, 24), U.dp(host, 40), U.dp(host, 24), U.dp(host, 24));
        emptyBox.setVisibility(View.GONE);
        // سنّة كبيرة فوق الكلام — نفس .empty .big في الصفحة
        ExpensesTab.SvgIcon tooth = new ExpensesTab.SvgIcon(host,
                "<path d=\"M12 3.2c-2 0-3.1.9-4.6.9-1 0-2.1 0-2.9 1.4-.9 1.6-.2 4.2.4 6.5.4 1.7.6 3 1.2 4.6.4 1.1.8 2 1.6 2 .9 0 1.1-1.2 1.5-2.6.3-1.2.6-2.4 1.6-2.4h2.4c1 0 1.3 1.2 1.6 2.4.4 1.4.6 2.6 1.5 2.6.8 0 1.2-.9 1.6-2 .6-1.6.8-2.9 1.2-4.6.6-2.3 1.3-4.9.4-6.5-.8-1.4-1.9-1.4-2.9-1.4-1.5 0-2.6-.9-4.6-.9z\"/>",
                Skin.MUTED);
        LinearLayout.LayoutParams toothLp = new LinearLayout.LayoutParams(U.dp(host, 34), U.dp(host, 34));
        toothLp.gravity = Gravity.CENTER_HORIZONTAL;
        emptyBox.addView(tooth, toothLp);

        tvEmpty = U.tv(host, "", 14, Skin.MUTED, false);
        tvEmpty.setGravity(Gravity.CENTER);
        emptyBox.addView(tvEmpty);
        TextView addBtn = Skin.button(host, "ضيف مريض", Skin.BTN_SOFT);
        addBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { newPatientDialog(); }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = U.dp(host, 10);
        emptyBox.addView(addBtn, alp);
        addPatientBtn = addBtn;

        // «جرّب تاني»: يظهر بس لما التحميل يفشل — مش بديل عن الأصفار بس، ده الطريق للخروج منها
        retry = Skin.button(host, "جرّب تاني", Skin.BTN_PRIMARY);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                tvEmpty.setText("بيتم التحميل من السحابة…");
                retry.setVisibility(View.GONE);
                Store.refresh(new Runnable() {
                    @Override public void run() { update(); }
                });
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(host, 10);
        rlp.gravity = Gravity.CENTER_HORIZONTAL;
        emptyBox.addView(retry, rlp);
        FrameLayout.LayoutParams elp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.gravity = Gravity.TOP;
        box.addView(emptyBox, elp);

        ad = new MapAdapter(host, R.layout.item_patient, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                String pid = U.s(item, "id");
                String name = U.s(item, "name");
                String phone = U.s(item, "phone");

                ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(name));
                ((TextView) row.findViewById(R.id.tvName)).setText(name);

                int vc = visitsCount.containsKey(pid) ? visitsCount.get(pid) : 0;
                String last = lastVisit.get(pid);
                // نص الصفحة بالحرف: «الموبايل · N زيارة · آخر زيارة 22/12/2026» والرقم LTR
                StringBuilder meta = new StringBuilder();
                if (!phone.isEmpty()) {
                    meta.append('\u2066').append(phone).append('\u2069').append(" · ");
                }
                meta.append(vc).append(" زيارة");
                if (last != null && !last.isEmpty()) {
                    meta.append(" · آخر زيارة ").append(U.dmy(last));
                }
                ((TextView) row.findViewById(R.id.tvMeta)).setText(meta.toString());

                TextView badge = row.findViewById(R.id.tvBadge);
                TextView open = row.findViewById(R.id.tvOpen);
                open.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { PatientActivity.open(host, pid); }
                });

                if (!Store.can("accounts")) {
                    // المساعد ميشوفش ولا مبلغ — نفس قاعدة صفحة الويب
                    badge.setVisibility(View.GONE);
                } else {
                    badge.setVisibility(View.VISIBLE);
                    double bal = balances.containsKey(pid) ? balances.get(pid) : 0;
                    if (bal > 0.001) {
                        badge.setText("عليه " + U.money(bal));
                        badge.setTextColor(Skin.DANGER);
                        badge.setBackground(Skin.pillBg(host, Skin.DANGER_WEAK));
                    } else if (bal < -0.001) {
                        badge.setText("له " + U.money(-bal));
                        badge.setTextColor(Skin.OK);
                        badge.setBackground(Skin.pillBg(host, Skin.OK_WEAK));
                    } else {
                        badge.setText("مسدد");
                        badge.setTextColor(Skin.MUTED);
                        badge.setBackground(Skin.pillBg(host, Skin.SURFACE2));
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

    /** نافذة «مريض جديد» — نفس اللي في الويب: الاسم والموبايل وملاحظات */
    void newPatientDialog() {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(host, 18), U.dp(host, 8), U.dp(host, 18), 0);

        final EditText name = Dlg.field(host, "الاسم", "", box);
        final EditText phone = Dlg.field(host, "الموبايل", "", box);
        phone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        final EditText notes = Dlg.field(host, "ملاحظات (اختياري)", "", box);

        new Sheet.Builder(host)
                .setTitle("مريض جديد")
                .setView(box)
                .setPositiveButton("حفظ", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        String nm = name.getText().toString().trim();
                        if (nm.isEmpty()) { U.toast(host, "اكتب اسم المريض"); return; }
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("name", nm);
                        p.put("phone", phone.getText().toString().trim());
                        p.put("notes", notes.getText().toString().trim());
                        p.put("createdAt", U.isoNow());
                        final String id = U.newId("p");
                        Store.create("patients", id, p, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(host, "المريض ماتحفظش: " + error); return; }
                                U.toast(host, "المريض اتضاف");
                                update();
                                PatientActivity.open(host, id);
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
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
            if (Search.matches(q, U.s(p, "name"), U.s(p, "phone"))) shown.add(p);
        }
        ad.notifyDataSetChanged();

        int total = Store.get("patients").size();
        // التحميل فشل؟ الأرقام اللي جاية من السحابة مش عندنا — بنقولها بالعربي، مش أصفار
        final boolean failed = !Store.ok;
        // ولا مريض وصل ولا مرة في التشغيل ده: لسه بنحمّل، مش «٠ مريض»
        final boolean nothingYet = total == 0 && Store.lastSync == 0;
        if (countPillBox != null) {
            countPillBox.removeAllViews();
            if (!failed && !nothingYet) countPillBox.addView(Skin.pill(host, total + " مريض", Skin.PILL_INFO));
        }
        StringBuilder head = new StringBuilder();
        if (failed) {
            if (total > 0) head.append("المرضى ما اتحمّلوش من السحابة — اللي تحت من آخر تحديث · جرّب «تحديث» من فوق");
        } else {
            if (money) {
                double due = 0;
                for (Double b : balances.values()) if (b != null && b > 0.001) due += b;
                if (due > 0.001) head.append("عليهم ").append(U.money(U.round2(due)));
            }
            if (!qn.isEmpty()) {
                if (head.length() > 0) head.append(" · ");
                head.append("ظاهر ").append(shown.size());
            }
        }
        tvCount.setText(head.toString());
        tvCount.setVisibility(head.length() == 0 ? View.GONE : View.VISIBLE);

        if (failed && total == 0) {
            // فشل التحميل: كلام واضح وزرار «جرّب تاني» — مش «مفيش مرضى» ولا أصفار
            emptyBox.setVisibility(View.VISIBLE);
            tvEmpty.setText("المرضى ما اتحمّلوش من السحابة.\nاتأكد من النت وجرّب تاني.");
            retry.setVisibility(View.VISIBLE);
            addPatientBtn.setVisibility(View.GONE);
        } else if (shown.isEmpty()) {
            emptyBox.setVisibility(View.VISIBLE);
            retry.setVisibility(View.GONE);
            addPatientBtn.setVisibility(View.VISIBLE);
            if (total == 0) {
                if (Store.lastSync == 0) tvEmpty.setText("بيتم التحميل من السحابة…");
                else tvEmpty.setText("مفيش مرضى لسه.");
            } else {
                tvEmpty.setText("مفيش مرضى بالاسم ده.");
            }
        } else {
            emptyBox.setVisibility(View.GONE);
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
