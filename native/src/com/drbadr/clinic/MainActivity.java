package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class MainActivity extends Activity {

    public static final String VERSION = "1.0.0-stage1 · 2026-12-22";

    static final int T_BOOKINGS = 0, T_PATIENTS = 1, T_PAYMENTS = 2, T_ACCOUNT = 3;

    int tab = T_BOOKINGS;
    FrameLayout content;
    TextView tvClinic;
    final LinearLayout[] navs = new LinearLayout[4];
    final ImageView[] icons = new ImageView[4];
    final TextView[] labels = new TextView[4];

    String day = U.todayISO();

    final Handler h = new Handler(Looper.getMainLooper());
    Runnable tick;

    PatientsTab pt;
    BookingsTab bt;
    PaymentsTab payTab;
    AccountTab acct;

    final Runnable onData = new Runnable() {
        @Override public void run() {
            tvClinic.setText(U.s(Store.clinic, "name").isEmpty() ? getString(R.string.app_name) : U.s(Store.clinic, "name"));
            navs[T_PAYMENTS].setVisibility(Store.can("accounts") ? View.VISIBLE : View.GONE);
            updateCurrent();
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_main);
        content = findViewById(R.id.content);
        tvClinic = findViewById(R.id.tvClinic);

        navs[0] = findViewById(R.id.navBookings);
        navs[1] = findViewById(R.id.navPatients);
        navs[2] = findViewById(R.id.navPayments);
        navs[3] = findViewById(R.id.navAccount);
        icons[0] = findViewById(R.id.icNavBookings);
        icons[1] = findViewById(R.id.icNavPatients);
        icons[2] = findViewById(R.id.icNavPayments);
        icons[3] = findViewById(R.id.icNavAccount);
        labels[0] = findViewById(R.id.txNavBookings);
        labels[1] = findViewById(R.id.txNavPatients);
        labels[2] = findViewById(R.id.txNavPayments);
        labels[3] = findViewById(R.id.txNavAccount);

        for (int i = 0; i < 4; i++) {
            final int t = i;
            navs[i].setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (t == T_PAYMENTS && !Store.can("accounts")) {
                        U.toast(MainActivity.this, "الفلوس دي صلاحية المدير");
                        return;
                    }
                    select(t);
                }
            });
        }

        findViewById(R.id.btnRefresh).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(MainActivity.this, "بنجدد من السحابة…");
                Store.refresh(null);
            }
        });
        findViewById(R.id.btnLogout).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { logout(); }
        });

        pt = new PatientsTab();
        bt = new BookingsTab();
        payTab = new PaymentsTab();
        acct = new AccountTab();

        if (!Store.can("accounts")) navs[T_PAYMENTS].setVisibility(View.GONE);

        Store.addListener(onData);
        select(T_BOOKINGS);
        Store.refresh(null);
    }

    @Override protected void onResume() {
        super.onResume();
        updateCurrent();
        // مفيش سحب دوري — عشان حدود فايربيز المجانية. تحديث لما بقالنا فترة مسكرين أو بزرار التحديث.
        if (Store.lastSync == 0 || System.currentTimeMillis() - Store.lastSync > 10 * 60 * 1000L) {
            Store.refresh(null);
        }
    }

    @Override protected void onDestroy() {
        Store.removeListener(onData);
        super.onDestroy();
    }

    void select(int t) {
        tab = t;
        content.removeAllViews();
        View v;
        if (t == T_BOOKINGS) v = bt.root;
        else if (t == T_PATIENTS) v = pt.root;
        else if (t == T_PAYMENTS) v = payTab.root;
        else v = acct.root;
        content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        paintNav();
        updateCurrent();
    }

    void paintNav() {
        for (int i = 0; i < 4; i++) {
            boolean on = i == tab;
            int color = on ? 0xFF0F766E : 0xFF5C6B77;
            icons[i].setColorFilter(color);
            labels[i].setTextColor(color);
            labels[i].setTypeface(Typeface.DEFAULT, on ? Typeface.BOLD : Typeface.NORMAL);
        }
    }

    void updateCurrent() {
        if (tab == T_BOOKINGS) bt.update();
        else if (tab == T_PATIENTS) pt.update();
        else if (tab == T_PAYMENTS) payTab.update();
        else acct.update();
    }

    void logout() {
        new AlertDialog.Builder(this)
                .setTitle("خروج")
                .setMessage("تقفل التطبيق وتخرج من الحساب؟")
                .setPositiveButton("خروج", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Session.clear(MainActivity.this);
                        Fb.signOut();
                        startActivity(new Intent(MainActivity.this, LoginActivity.class));
                        finish();
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // =========================================================== المرضى

    class PatientsTab {
        View root;
        EditText search;
        ListView lv;
        MapAdapter ad;
        final List<Map<String, Object>> shown = new ArrayList<>();
        final Map<String, String> lastVisit = new HashMap<>();
        final Map<String, Double> balances = new HashMap<>();

        PatientsTab() {
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 12), 0);

            search = new EditText(MainActivity.this);
            search.setHint("ابحث بالاسم أو الموبايل");
            search.setSingleLine(true);
            search.setBackgroundResource(R.drawable.bg_search);
            search.setPadding(U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 10));
            col.addView(search);

            lv = new ListView(MainActivity.this);
            lv.setDivider(null);
            lv.setPadding(0, U.dp(MainActivity.this, 10), 0, U.dp(MainActivity.this, 10));
            lv.setClipToPadding(false);
            col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            ad = new MapAdapter(MainActivity.this, R.layout.item_patient, shown, new MapAdapter.Binder() {
                @Override public void bind(View row, Map<String, Object> item) {
                    String pid = U.s(item, "id");
                    ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(U.s(item, "name")));
                    ((TextView) row.findViewById(R.id.tvName)).setText(U.s(item, "name"));
                    String phone = U.s(item, "phone");
                    String lv1 = lastVisit.get(pid);
                    String sub = phone.isEmpty() ? "مفيش رقم" : phone;
                    if (lv1 != null && !lv1.isEmpty()) sub = sub + " · آخر زيارة " + U.dmy(lv1);
                    ((TextView) row.findViewById(R.id.tvSub)).setText(sub);

                    TextView amount = row.findViewById(R.id.tvAmount);
                    TextView badge = row.findViewById(R.id.tvBadge);
                    if (!Store.can("accounts")) {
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
                        } else if (bal < -0.001) {
                            amount.setText(U.money(-bal));
                            amount.setTextColor(0xFF15803D);
                            badge.setText("ليه");
                        } else {
                            amount.setText("");
                            badge.setText("مسدد");
                        }
                    }
                }
            });
            lv.setAdapter(ad);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                    PatientActivity.open(MainActivity.this, U.s(shown.get(pos), "id"));
                }
            });
            search.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
                @Override public void afterTextChanged(Editable s) { update(); }
            });

            root = col;
        }

        void update() {
            lastVisit.clear();
            balances.clear();
            for (Map<String, Object> v : Store.get("visits")) {
                String pid = U.s(v, "patientId");
                String d = U.s(v, "date");
                String cur = lastVisit.get(pid);
                if (cur == null || d.compareTo(cur) > 0) lastVisit.put(pid, d);
            }
            Map<String, Double> ch = new HashMap<>(), pd = new HashMap<>(), dc = new HashMap<>();
            for (Map<String, Object> v : Store.get("visits")) {
                String pid = U.s(v, "patientId");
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

    // =========================================================== الحجوزات

    class BookingsTab {
        View root;
        TextView tvDay;
        ListView lv;
        MapAdapter ad;
        final List<Map<String, Object>> shown = new ArrayList<>();

        BookingsTab() {
            FrameLayout frame = new FrameLayout(MainActivity.this);

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);

            LinearLayout bar = new LinearLayout(MainActivity.this);
            bar.setOrientation(LinearLayout.HORIZONTAL);
            bar.setGravity(Gravity.CENTER_VERTICAL);
            bar.setPadding(U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 8), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 4));

            Button prev = navBtn("‹");
            prev.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { day = U.addDays(day, -1); update(); }
            });
            Button next = navBtn("›");
            next.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { day = U.addDays(day, 1); update(); }
            });
            tvDay = U.tv(MainActivity.this, "", 16, 0xFF0F1B24, true);
            tvDay.setGravity(Gravity.CENTER);
            tvDay.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { day = U.todayISO(); update(); }
            });

            bar.addView(prev, new LinearLayout.LayoutParams(U.dp(MainActivity.this, 44), U.dp(MainActivity.this, 44)));
            bar.addView(tvDay, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            bar.addView(next, new LinearLayout.LayoutParams(U.dp(MainActivity.this, 44), U.dp(MainActivity.this, 44)));
            col.addView(bar);

            lv = new ListView(MainActivity.this);
            lv.setDivider(null);
            lv.setPadding(U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 4), U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 80));
            lv.setClipToPadding(false);
            col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            ad = new MapAdapter(MainActivity.this, R.layout.item_booking, shown, new MapAdapter.Binder() {
                @Override public void bind(View row, Map<String, Object> item) {
                    ((TextView) row.findViewById(R.id.tvTime)).setText(U.time12(U.s(item, "time")));
                    TextView st = row.findViewById(R.id.tvStatus);
                    st.setText(Store.statusLabel(U.s(item, "status")));
                    st.setTextColor(Store.statusColor(U.s(item, "status")));
                    ((TextView) row.findViewById(R.id.tvName)).setText(U.s(item, "patientName"));
                    String svc = U.s(item, "serviceName");
                    String notes = U.s(item, "notes");
                    ((TextView) row.findViewById(R.id.tvService)).setText(svc.isEmpty() ? notes : svc);
                    TextView price = row.findViewById(R.id.tvPrice);
                    if (Store.can("accounts")) {
                        price.setVisibility(View.VISIBLE);
                        price.setText(U.money(U.n(item, "price")));
                    } else {
                        price.setVisibility(View.GONE);
                    }
                }
            });
            lv.setAdapter(ad);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                    Dlg.bookingActions(MainActivity.this, shown.get(pos), null);
                }
            });

            Button fab = new Button(MainActivity.this);
            fab.setText("+ حجز");
            fab.setBackgroundResource(R.drawable.bg_btn_primary);
            fab.setTextColor(0xFFFFFFFF);
            fab.setTypeface(Typeface.DEFAULT_BOLD);
            fab.setAllCaps(false);
            fab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    startActivity(new Intent(MainActivity.this, BookingFormActivity.class));
                }
            });
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(MainActivity.this, 50));
            flp.gravity = Gravity.BOTTOM | Gravity.START;
            flp.setMargins(U.dp(MainActivity.this, 16), 0, U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16));

            frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            frame.addView(fab, flp);
            root = frame;
        }

        Button navBtn(String txt) {
            Button b = new Button(MainActivity.this);
            b.setText(txt);
            b.setTextSize(20);
            b.setBackgroundResource(R.drawable.bg_btn_ghost);
            b.setTextColor(0xFF0F1B24);
            b.setAllCaps(false);
            return b;
        }

        void update() {
            tvDay.setText(U.dayLabel(day) + " · " + U.dmy(day));
            shown.clear();
            shown.addAll(Store.bookingsOn(day));
            ad.notifyDataSetChanged();
        }
    }

    // =========================================================== المدفوعات

    class PaymentsTab {
        View root;
        ListView lv;
        MapAdapter ad;
        TextView tvToday, tvMonth;
        final List<Map<String, Object>> shown = new ArrayList<>();

        PaymentsTab() {
            FrameLayout frame = new FrameLayout(MainActivity.this);
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 10), U.dp(MainActivity.this, 12), 0);

            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.HORIZONTAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 14), U.dp(MainActivity.this, 12));

            LinearLayout c1 = new LinearLayout(MainActivity.this);
            c1.setOrientation(LinearLayout.VERTICAL);
            c1.addView(U.tv(MainActivity.this, "تحصيل النهاردة", 12, 0xFF5C6B77, false));
            tvToday = U.tv(MainActivity.this, "0", 17, 0xFF0F1B24, true);
            c1.addView(tvToday);

            LinearLayout c2 = new LinearLayout(MainActivity.this);
            c2.setOrientation(LinearLayout.VERTICAL);
            c2.addView(U.tv(MainActivity.this, "تحصيل الشهر", 12, 0xFF5C6B77, false));
            tvMonth = U.tv(MainActivity.this, "0", 17, 0xFF0F1B24, true);
            c2.addView(tvMonth);

            card.addView(c1, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            card.addView(c2, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            col.addView(card);

            lv = new ListView(MainActivity.this);
            lv.setDivider(null);
            lv.setPadding(0, U.dp(MainActivity.this, 10), 0, U.dp(MainActivity.this, 80));
            lv.setClipToPadding(false);
            col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

            ad = new MapAdapter(MainActivity.this, R.layout.item_patient, shown, new MapAdapter.Binder() {
                @Override public void bind(View row, Map<String, Object> item) {
                    ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(Store.patientName(U.s(item, "patientId"))));
                    ((TextView) row.findViewById(R.id.tvName)).setText(Store.patientName(U.s(item, "patientId")));
                    String note = U.s(item, "note");
                    String sub = U.dmy(U.s(item, "date")) + " · " + U.s(item, "method");
                    if (!note.isEmpty()) sub = sub + " · " + note;
                    ((TextView) row.findViewById(R.id.tvSub)).setText(sub);
                    TextView amount = row.findViewById(R.id.tvAmount);
                    amount.setVisibility(View.VISIBLE);
                    amount.setTextColor(0xFF15803D);
                    amount.setText(U.money(U.n(item, "amount")));
                    ((TextView) row.findViewById(R.id.tvBadge)).setText("");
                }
            });
            lv.setAdapter(ad);
            lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
                @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                    PatientActivity.open(MainActivity.this, U.s(shown.get(pos), "patientId"));
                }
            });

            Button fab = new Button(MainActivity.this);
            fab.setText("+ دفعة");
            fab.setBackgroundResource(R.drawable.bg_btn_primary);
            fab.setTextColor(0xFFFFFFFF);
            fab.setTypeface(Typeface.DEFAULT_BOLD);
            fab.setAllCaps(false);
            fab.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    Dlg.pickPatient(MainActivity.this, new Dlg.Picked() {
                        @Override public void onPick(String pid) {
                            Dlg.payment(MainActivity.this, pid, null);
                        }
                    });
                }
            });
            FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(MainActivity.this, 50));
            flp.gravity = Gravity.BOTTOM | Gravity.START;
            flp.setMargins(U.dp(MainActivity.this, 16), 0, U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16));

            frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            frame.addView(fab, flp);
            root = frame;
        }

        void update() {
            String today = U.todayISO();
            tvToday.setText(U.money(Store.paidOn(today)));
            tvMonth.setText(U.money(Store.paidInMonth(today.substring(0, 7))));
            shown.clear();
            shown.addAll(Store.paymentsSorted());
            ad.notifyDataSetChanged();
        }
    }

    // =========================================================== حسابي

    class AccountTab {
        View root;
        TextView tvName, tvMail, tvRole, tvSync, tvVersion;

        AccountTab() {
            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 12), U.dp(MainActivity.this, 12));

            LinearLayout card = new LinearLayout(MainActivity.this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackgroundResource(R.drawable.bg_card);
            card.setPadding(U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16));

            tvName = U.tv(MainActivity.this, "", 18, 0xFF0F1B24, true);
            tvMail = U.tv(MainActivity.this, "", 13, 0xFF5C6B77, false);
            tvRole = U.tv(MainActivity.this, "", 13, 0xFF0F766E, true);
            card.addView(tvName);
            card.addView(tvMail);
            card.addView(tvRole);
            col.addView(card);

            LinearLayout card2 = new LinearLayout(MainActivity.this);
            card2.setOrientation(LinearLayout.VERTICAL);
            card2.setBackgroundResource(R.drawable.bg_card);
            card2.setPadding(U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16), U.dp(MainActivity.this, 16));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = U.dp(MainActivity.this, 10);
            col.addView(card2, lp);

            tvSync = U.tv(MainActivity.this, "", 13, 0xFF0F1B24, false);
            card2.addView(tvSync);
            tvVersion = U.tv(MainActivity.this, "الإصدار " + VERSION, 12, 0xFF5C6B77, false);
            LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp2.topMargin = U.dp(MainActivity.this, 6);
            card2.addView(tvVersion, lp2);

            Button refresh = new Button(MainActivity.this);
            refresh.setText("تحديث من السحابة");
            refresh.setBackgroundResource(R.drawable.bg_btn_soft);
            refresh.setTextColor(0xFF0F766E);
            refresh.setAllCaps(false);
            LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp3.topMargin = U.dp(MainActivity.this, 12);
            card2.addView(refresh, lp3);
            refresh.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Store.refresh(null); }
            });

            root = col;
        }

        void update() {
            tvName.setText(Store.myName());
            tvMail.setText(Fb.email() == null ? "" : Fb.email());
            tvRole.setText(Store.isAdmin() ? "مدير — بيشوف الفلوس والحسابات" : "مساعد");
            String sync;
            if (!Store.ok) sync = "مشكلة في الاتصال: " + Store.err;
            else if (Store.lastSync == 0) sync = "بيتصل بالسحابة…";
            else sync = "متزامن مع السحابة · آخر تحديث " + android.text.format.DateFormat.format("h:mm a", Store.lastSync);
            tvSync.setText(sync);
        }
    }
}
