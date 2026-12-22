package com.drbadr.clinic;

import android.content.Intent;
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

/** تاب الحجوزات: يوم بيوم + حجز جديد + إجراءات الحجز */
public class BookingsTab extends Tab {

    View root;
    TextView tvDay;
    ListView lv;
    MapAdapter ad;
    final List<Map<String, Object>> shown = new ArrayList<>();
    String day = U.todayISO();

    public BookingsTab(MainActivity host) {
        super(host);
    }

    @Override
    public View build() {
        FrameLayout frame = new FrameLayout(host);

        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(host);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(U.dp(host, 10), U.dp(host, 8), U.dp(host, 10), U.dp(host, 4));

        Button prev = navBtn("›");
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, -1); update(); }
        });
        Button next = navBtn("‹");
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, 1); update(); }
        });
        tvDay = U.tv(host, "", 16, 0xFF0F1B24, true);
        tvDay.setGravity(Gravity.CENTER);
        tvDay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.todayISO(); update(); }
        });

        bar.addView(prev, new LinearLayout.LayoutParams(U.dp(host, 44), U.dp(host, 44)));
        bar.addView(tvDay, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        bar.addView(next, new LinearLayout.LayoutParams(U.dp(host, 44), U.dp(host, 44)));
        col.addView(bar);

        lv = new ListView(host);
        lv.setDivider(null);
        lv.setPadding(U.dp(host, 12), U.dp(host, 4), U.dp(host, 12), U.dp(host, 80));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(host, R.layout.item_booking, shown, new MapAdapter.Binder() {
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
                Dlg.bookingActions(host, shown.get(pos), null);
            }
        });

        Button fab = new Button(host);
        fab.setText("+ حجز");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(0xFFFFFFFF);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                host.startActivity(new Intent(host, BookingFormActivity.class));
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

    Button navBtn(String txt) {
        Button b = new Button(host);
        b.setText(txt);
        b.setTextSize(20);
        b.setBackgroundResource(R.drawable.bg_btn_ghost);
        b.setTextColor(0xFF0F1B24);
        b.setAllCaps(false);
        return b;
    }

    @Override
    public void update() {
        tvDay.setText(U.dayLabel(day) + " · " + U.dmy(day));
        shown.clear();
        shown.addAll(Store.bookingsOn(day));
        ad.notifyDataSetChanged();
    }
}
