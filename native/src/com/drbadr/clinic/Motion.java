package com.drbadr.clinic;

import android.content.Context;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.TextView;

/**
 * حركة التطبيق — نفس لغة صفحة الويب: ١٥٠–٣٤٠ مللي، منحنى cubic-bezier(.22,1,.36,1)
 * للدخول و(.4,0,.7,1) للخروج. ولو صاحب الجهاز قافل الأنيميشن من إعدادات أندرويد،
 * مفيش حركة خالص: العنصر بيظهر على طول.
 */
public final class Motion {

    public static final int IN_MS = 340;
    public static final int OUT_MS = 180;
    public static final int STAGGER_MS = 50;
    private static final int MAX_STAGGERED = 8;

    private Motion() { }

    /** هل الحركة مسموحة على الجهاز ده؟ */
    public static boolean enabled(Context c) {
        if (c == null) return false;
        try {
            float scale = Settings.Global.getFloat(c.getContentResolver(),
                    Settings.Global.ANIMATOR_DURATION_SCALE, 1f);
            return scale > 0.01f;
        } catch (Exception e) {
            return true;
        }
    }

    public static PathInterpolator easeOut() { return new PathInterpolator(0.22f, 1f, 0.36f, 1f); }
    public static PathInterpolator easeIn() { return new PathInterpolator(0.4f, 0f, 0.7f, 1f); }

    /** دخول: شفافية + طلوع ٨dp، بتأخير بسيط لكل عنصر ورا التاني. */
    public static void enter(View v, int index) {
        if (v == null) return;
        if (!enabled(v.getContext())) { v.setAlpha(1f); v.setTranslationY(0f); return; }
        int delay = Math.min(index, MAX_STAGGERED) * STAGGER_MS;
        v.setAlpha(0f);
        v.setTranslationY(U.dp(v.getContext(), 8));
        v.animate().alpha(1f).translationY(0f)
                .setStartDelay(delay)
                .setDuration(IN_MS)
                .setInterpolator(easeOut())
                .start();
    }

    /** نفس الدخول لكن بكل الأبناء اللي في الـViewGroup، واحد ورا التاني. */
    public static void stagger(ViewGroup group) {
        if (group == null) return;
        for (int i = 0; i < group.getChildCount(); i++) enter(group.getChildAt(i), i);
    }

    /** ضغطة: الزرار بينزل لـ٠٫٩٤ ويرجع — من غير ما يأخر الضغطة نفسها. */
    public static void press(final View v) {
        if (v == null) return;
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, android.view.MotionEvent e) {
                if (!enabled(view.getContext())) return false;
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        view.animate().scaleX(0.94f).scaleY(0.94f)
                                .setDuration(90).setInterpolator(easeOut()).start();
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f)
                                .setDuration(180).setInterpolator(easeOut()).start();
                        break;
                }
                return false;   // اللمسة بتكمل عادي للزرار
            }
        });
    }

    /** نبضة صغيرة — لشارة الجرس لما الرقم يتغير. */
    public static void pop(View v) {
        if (v == null || !enabled(v.getContext())) return;
        v.setScaleX(0.6f);
        v.setScaleY(0.6f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(IN_MS).setInterpolator(easeOut()).start();
    }

    /** عدّاد رقمي: الرقم بيطلع من صفر للقيمة في ~٤٥٠ مللي. */
    public static void countUp(final TextView tv, final double value, final Money fmt) {
        if (tv == null) return;
        if (!enabled(tv.getContext())) { tv.setText(fmt.text(value)); return; }
        final long start = System.currentTimeMillis();
        final int steps = 18;
        final android.os.Handler h = new android.os.Handler(android.os.Looper.getMainLooper());
        h.post(new Runnable() {
            int i = 0;
            @Override public void run() {
                i++;
                double t = Math.min(1d, i / (double) steps);
                double eased = 1 - Math.pow(1 - t, 3);
                tv.setText(fmt.text(value * eased));
                if (i < steps && System.currentTimeMillis() - start < 600) h.postDelayed(this, 25);
                else tv.setText(fmt.text(value));
            }
        });
    }

    public interface Money { String text(double v); }
}
