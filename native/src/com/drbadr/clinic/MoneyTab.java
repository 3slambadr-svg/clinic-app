package com.drbadr.clinic;

import android.app.Activity;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * تاب الفلوس: المدفوعات والمديونيات تحت تاب واحد بمفتاحين — الشريط السفلي مبياخدش أكتر من خمسة.
 * الشاشتين نفسهم من PaymentsTab و DebtsTab من غير أي تغيير في منطقهم.
 */
public class MoneyTab extends Tab {

    static final int PAY = 0, DEBT = 1;

    private final Activity a;
    View root;
    FrameLayout body;
    Button segPay, segDebt;
    final Tab pay, debt;
    int mode = PAY;

    public MoneyTab(MainActivity host) {
        super(host);
        a = host;
        pay = new PaymentsTab(host);
        debt = new DebtsTab(host);
    }

    @Override public View build() {
        if (root != null) return root;

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout seg = new LinearLayout(a);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 4));

        segPay = segBtn("المدفوعات");
        segDebt = segBtn("المديونيات");
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(a, 42), 1);
        lp.setMarginEnd(U.dp(a, 6));
        seg.addView(segPay, lp);
        seg.addView(segDebt, new LinearLayout.LayoutParams(0, U.dp(a, 42), 1));
        segPay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(PAY); }
        });
        segDebt.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(DEBT); }
        });
        col.addView(seg);

        body = new FrameLayout(a);
        col.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        root = col;
        paintSeg();
        show();
        return root;
    }

    Button segBtn(String txt) {
        Button b = new Button(a);
        b.setText(txt);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundResource(R.drawable.bg_btn_soft);
        b.setTextColor(Skin.PRIMARY_DARK);
        return b;
    }

    void paintSeg() {
        boolean p = mode == PAY;
        segPay.setBackgroundResource(p ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
        segPay.setTextColor(p ? Skin.SURFACE : Skin.PRIMARY_DARK);
        segDebt.setBackgroundResource(p ? R.drawable.bg_btn_soft : R.drawable.bg_btn_primary);
        segDebt.setTextColor(p ? Skin.PRIMARY_DARK : Skin.SURFACE);
    }

    void setMode(int m) {
        mode = m;
        if (body == null) return;
        paintSeg();
        show();
    }

    void show() {
        body.removeAllViews();
        Tab t = mode == PAY ? pay : debt;
        body.addView(t.build(), new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        t.update();
    }

    @Override public void update() {
        if (root == null) return;
        (mode == PAY ? pay : debt).update();
    }
}
