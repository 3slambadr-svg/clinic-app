package com.drbadr.clinic;

import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** تاب حسابي: بيانات الحساب + حالة المزامنة + الإصدار */
public class AccountTab extends Tab {

    View root;
    TextView tvName, tvMail, tvRole, tvSync, tvVersion;

    public AccountTab(MainActivity host) {
        super(host);
    }

    @Override
    public View build() {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 12), U.dp(host, 12), U.dp(host, 12));

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(U.dp(host, 16), U.dp(host, 16), U.dp(host, 16), U.dp(host, 16));

        tvName = U.tv(host, "", 18, Skin.TEXT, true);
        tvMail = U.tv(host, "", 13, Skin.MUTED, false);
        tvRole = U.tv(host, "", 13, Skin.PRIMARY_DARK, true);
        card.addView(tvName);
        card.addView(tvMail);
        card.addView(tvRole);
        col.addView(card);

        LinearLayout card2 = new LinearLayout(host);
        card2.setOrientation(LinearLayout.VERTICAL);
        card2.setBackgroundResource(R.drawable.bg_card);
        card2.setPadding(U.dp(host, 16), U.dp(host, 16), U.dp(host, 16), U.dp(host, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(host, 10);
        col.addView(card2, lp);

        tvSync = U.tv(host, "", 13, Skin.TEXT, false);
        card2.addView(tvSync);
        tvVersion = U.tv(host, "الإصدار " + MainActivity.VERSION, 12, Skin.MUTED, false);
        LinearLayout.LayoutParams lp2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp2.topMargin = U.dp(host, 6);
        card2.addView(tvVersion, lp2);

        Button refresh = new Button(host);
        refresh.setText("تحديث من السحابة");
        refresh.setBackgroundResource(R.drawable.bg_btn_soft);
        refresh.setTextColor(Skin.PRIMARY_DARK);
        refresh.setAllCaps(false);
        LinearLayout.LayoutParams lp3 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp3.topMargin = U.dp(host, 12);
        card2.addView(refresh, lp3);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { Store.refresh(null); }
        });

        root = col;
        return root;
    }

    @Override
    public void update() {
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
