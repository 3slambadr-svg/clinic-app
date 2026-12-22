package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Bitmap;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * تاب الروشتات: قايمة كل الروشتات (الأحدث الأول) + «+ روشتة»، ومع كل روشتة طباعة وحذف.
 * نفس بيانات صفحة الويب: clinics/main2/prescriptions — اللي بيتكتب هنا بيظهر هناك والعكس.
 *
 * مفيش سحب دوري: التحميل مرة لما التاب يتفتح (أو مع التحديث اليدوي من التوب بار)،
 * وبعد أي كتابة الكاش بيتحدّث على طول.
 */
public class RxTab extends Tab {

    private final Activity a;
    public View root;

    TextView tvCount, tvEmpty;
    Button fab;
    ListView lv;
    MapAdapter ad;
    final List<Map<String, Object>> shown = new ArrayList<>();
    long lastSyncSeen = -1;

    final Runnable afterLoad = new Runnable() {
        @Override public void run() { render(); }
    };

    public RxTab(MainActivity host) {
        super(host);
        a = host;
    }

    @Override
    public View build() {
        if (root != null) return root;

        FrameLayout frame = new FrameLayout(a);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), 0);

        tvCount = U.tv(a, "", 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.bottomMargin = U.dp(a, 8);
        col.addView(tvCount, clp);

        lv = new ListView(a);
        lv.setDivider(null);
        lv.setPadding(0, 0, 0, U.dp(a, 80));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(a, R.layout.item_rx, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                bindRow(row, item);
            }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < shown.size()) RxActivity.open(a, U.s(shown.get(pos), "id"));
            }
        });

        tvEmpty = U.tv(a, "", 13, 0xFF5C6B77, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(U.dp(a, 24), U.dp(a, 40), U.dp(a, 24), U.dp(a, 24));
        tvEmpty.setVisibility(View.GONE);

        fab = new Button(a);
        fab.setText("+ روشتة");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(0xFFFFFFFF);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { RxActivity.openNew(a); }
        });

        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(a, 50));
        flp.gravity = Gravity.BOTTOM | Gravity.START;
        flp.setMargins(U.dp(a, 16), 0, U.dp(a, 16), U.dp(a, 16));

        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyLp.topMargin = U.dp(a, 100);

        frame.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(tvEmpty, emptyLp);
        frame.addView(fab, flp);

        root = frame;
        return root;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (root == null) return;
        render();
        if (!Store.can("prescribe")) return;

        // لو التوب بار عمل تحديث كامل، الروشتات بتتجدد معاه — قراءة واحدة زيادة، مش سحب دوري
        long ls = Store.lastSync;
        if (ls != 0 && ls != lastSyncSeen) {
            lastSyncSeen = ls;
            RxRepo.load(true, afterLoad);
        } else if (!RxRepo.loaded()) {
            RxRepo.load(false, afterLoad);
        }
    }

    /** بيرسم من الكاش بس — من غير أي قراءة من السحابة */
    void render() {
        if (root == null) return;

        if (!Store.can("prescribe")) {
            shown.clear();
            ad.notifyDataSetChanged();
            tvCount.setText("");
            fab.setVisibility(View.GONE);
            tvEmpty.setVisibility(View.VISIBLE);
            tvEmpty.setText("كتابة الروشتات مش من صلاحيات الحساب ده.");
            return;
        }

        fab.setVisibility(View.VISIBLE);
        shown.clear();
        shown.addAll(RxRepo.all());
        ad.notifyDataSetChanged();

        int n = shown.size();
        String head = n == 0 ? "مفيش روشتات" : (n == 1 ? "روشتة واحدة" : n + " روشتة");
        tvCount.setText(head);

        if (n == 0) {
            tvEmpty.setVisibility(View.VISIBLE);
            if (!RxRepo.loaded()) {
                tvEmpty.setText(RxRepo.error().isEmpty()
                        ? "بيحمّل الروشتات من السحابة…"
                        : "مش قادر أوصل للسحابة: " + RxRepo.error());
            } else {
                tvEmpty.setText("مفيش روشتات لسه.\nدوس «+ روشتة» واكتب أول روشتة.");
            }
        } else {
            tvEmpty.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------ السطر

    void bindRow(View row, final Map<String, Object> rx) {
        String name = U.s(rx, "patientName");
        if (name.isEmpty()) name = Store.patientName(U.s(rx, "patientId"));
        if (name.isEmpty()) name = "مريض";

        ((TextView) row.findViewById(R.id.tvInitial)).setText(U.initial(name));
        ((TextView) row.findViewById(R.id.tvName)).setText(name);

        int items = RxPaper.itemsOf(rx).size();
        String first = "";
        for (Map<String, Object> it : RxPaper.itemsOf(rx)) {
            String nm = U.s(it, "name").trim();
            if (!nm.isEmpty()) { first = nm; break; }
        }
        StringBuilder sub = new StringBuilder();
        sub.append(U.dmy(U.s(rx, "date")));
        sub.append(" · ").append(items == 1 ? "دواء واحد" : items + " أدوية");
        if (!first.isEmpty()) sub.append(" · ").append(first);
        ((TextView) row.findViewById(R.id.tvSub)).setText(sub.toString());

        Button print = row.findViewById(R.id.btnPrint);
        print.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { printRx(rx); }
        });

        View del = row.findViewById(R.id.btnDel);
        del.setVisibility(Store.can("delete") ? View.VISIBLE : View.GONE);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(rx); }
        });
    }

    // ------------------------------------------------------------ الطباعة والحذف

    void printRx(final Map<String, Object> rx) {
        Map<String, Object> p = Store.patient(U.s(rx, "patientId"));
        if (p == null) {
            p = new LinkedHashMap<>();
            p.put("name", U.s(rx, "patientName"));
        }
        final Map<String, Object> patient = p;
        U.toast(a, "بيجهز الروشتة…");
        RxPaper.renderAsync(a, rx, patient, new RxPaper.Pages() {
            @Override public void done(List<Bitmap> pages, String error) {
                if (error != null) { U.toast(a, error); return; }
                RxPrint.print(a, "روشتة " + U.s(rx, "patientName"), pages);
            }
        });
    }

    void confirmDelete(final Map<String, Object> rx) {
        new AlertDialog.Builder(a)
                .setTitle("حذف الروشتة")
                .setMessage("تحذف روشتة " + U.s(rx, "patientName") + "؟")
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        RxRepo.remove(U.s(rx, "id"), new RxRepo.After() {
                            @Override public void done(boolean ok, String error) {
                                U.toast(a, ok ? "الروشتة اتمسحت" : "متحذفتش: " + error);
                                render();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
}
