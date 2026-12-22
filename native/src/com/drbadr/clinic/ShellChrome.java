package com.drbadr.clinic;

import android.app.Activity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

/**
 * يلفّ محتوى الشاشة في شل الصفحة: المحتوى فوق، وشريط التاب تحت —
 * فملف المريض والروشتة والحجز والتقارير يبقوا جوّه الشل زي #view في الصفحة،
 * مش شاشة لوحدها بشريط تيل ما لوش وجود في الصفحة.
 */
public final class ShellChrome {

    private ShellChrome() { }

    public static void wrap(Activity a, int activeTab) {
        FrameLayout host = a.findViewById(android.R.id.content);
        if (host == null || host.getChildCount() == 0) return;
        View content = host.getChildAt(0);
        host.removeAllViews();

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setBackgroundColor(Skin.BG);

        col.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        View nav = a.getLayoutInflater().inflate(R.layout.part_bottom_nav, col, false);
        col.addView(nav, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Skin.dp(a, 50)));

        host.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        ShellNav.attach(a, activeTab);
    }
}
