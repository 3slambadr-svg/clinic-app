package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Ui — الشكل المشترك لشاشات الدخول (نفس شكل .lock / .lock-card / .lock-brand / .lock-foot
 * في styles.css). الكلاس ده هو اللي كان ناقص عشان شاشة تسجيل المساعد تترجم وتشتغل.
 *
 * كل الألوان بتيجي من الـ Palette اللي الشاشة بتمررها، فالشاشة بتشتغل فاتح وليلي.
 */
final class Ui {

    private final Context ctx;

    Ui(Context ctx) {
        this.ctx = ctx;
    }

    int dp(int v) {
        return dp(ctx, v);
    }

    /** .lock-card — سطح أبيض، radius 22، حد hairline، padding 26/22. */
    LinearLayout card(Object palette) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setBackground(box(color(palette, "surface", Skin.SURFACE),
                color(palette, "line", Skin.LINE), 22, ctx));
        card.setPadding(dp(26), dp(26), dp(26), dp(22));
        card.setElevation(dp(2));
        return card;
    }

    /** .lock-brand — اللوجو 56×56 + h1 + سطر «إدارة العيادة». */
    View brand(Object palette, String clinicName) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        ImageView logo = new ImageView(ctx);
        try {
            logo.setImageResource(R.drawable.logo_tile);
        } catch (Throwable ignored) {
        }
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(56), dp(56));
        llp.bottomMargin = dp(10);
        box.addView(logo, llp);

        TextView h1 = new TextView(ctx);
        h1.setText(clinicName == null || clinicName.isEmpty()
                ? "عيادة دكتور محمود سعيد بدر" : clinicName);
        h1.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f);
        h1.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        h1.setTextColor(color(palette, "text", Skin.TEXT));
        h1.setGravity(Gravity.CENTER);
        h1.setTextDirection(View.TEXT_DIRECTION_RTL);
        h1.setLineSpacing(0f, 1.35f);
        box.addView(h1);

        TextView sub = new TextView(ctx);
        sub.setText("إدارة العيادة");
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
        sub.setTextColor(color(palette, "muted", Skin.MUTED));
        sub.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(2);
        slp.bottomMargin = dp(18);
        box.addView(sub, slp);
        return box;
    }

    /** .lock-foot — سطر صغير باهت تحت الكارت. */
    View foot(Object palette, int cardW) {
        TextView t = new TextView(ctx);
        t.setText("بياناتك محفوظة على جهازك. اعمل نسخة احتياطية من الإعدادات كل فترة.");
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        t.setTextColor(color(palette, "muted", Skin.MUTED));
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setLineSpacing(0f, 1.5f);
        return t;
    }

    LinearLayout.LayoutParams footParams(int cardW) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(14);
        lp.leftMargin = dp(8);
        lp.rightMargin = dp(8);
        return lp;
    }

    /* ── الخلفيات ─────────────────────────────────────────────────────────────────────────── */

    /** .lock — خلفية الصفحة مع هالة خفيفة بلون البراند. */
    static Drawable backdrop(Context ctx, int bg, int glow) {
        return new Backdrop(bg, glow);
    }

    /** مستطيل مدوّر بحد. */
    static Drawable box(int fill, int stroke, float radiusDp, Context ctx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (stroke != Color.TRANSPARENT) d.setStroke(Math.max(1, dp(ctx, 1)), stroke);
        return d;
    }

    /** زرار: نفس اللون، ونسخة أغمق شوية وقت الضغط. */
    static Drawable buttonBox(int fill, int pressed, int stroke, float radiusDp, Context ctx) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_pressed}, box(pressed, stroke, radiusDp, ctx));
        s.addState(new int[]{}, box(fill, stroke, radiusDp, ctx));
        return s;
    }

    /** خانة إدخال: نفس الشكل، وحد بلون البراند وقت التركيز. */
    static Drawable inputBox(int fill, int line, int focusFill, int focusLine, float radiusDp, Context ctx) {
        StateListDrawable s = new StateListDrawable();
        s.addState(new int[]{android.R.attr.state_focused}, box(focusFill, focusLine, radiusDp, ctx));
        s.addState(new int[]{}, box(fill, line, radiusDp, ctx));
        return s;
    }

    static int dp(Context ctx, float v) {
        return (int) (v * ctx.getResources().getDisplayMetrics().density + 0.5f);
    }

    /** color-mix(in srgb, c factor, black) — نفس اللي CSS بيعمله لتغميق لون الزرار. */
    static int shade(int color, float factor) {
        int r = (int) (Color.red(color) * factor);
        int g = (int) (Color.green(color) * factor);
        int b = (int) (Color.blue(color) * factor);
        return Color.argb(Color.alpha(color), Math.min(255, r), Math.min(255, g), Math.min(255, b));
    }

    /* ── أدوات داخلية ─────────────────────────────────────────────────────────────────────── */

    /** بيقرا اللون من الـ Palette بالاسم لو الحقل موجود، وإلا بيرجع الافتراضي. */
    private static int color(Object palette, String field, int fallback) {
        if (palette == null) return fallback;
        try {
            java.lang.reflect.Field f = palette.getClass().getDeclaredField(field);
            f.setAccessible(true);
            Object v = f.get(palette);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {
        }
        return fallback;
    }

    /** خلفية الصفحة + هالة radial بلون البراند في النص فوق. */
    private static final class Backdrop extends Drawable {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int bg;
        private final int glow;
        private Shader shader;

        Backdrop(int bg, int glow) {
            this.bg = bg;
            this.glow = glow;
        }

        @Override public void draw(Canvas canvas) {
            canvas.drawColor(bg);
            int w = getBounds().width();
            int h = getBounds().height();
            if (w <= 0 || h <= 0) return;
            if (shader == null) {
                int c = Color.argb(90, Color.red(glow), Color.green(glow), Color.blue(glow));
                shader = new RadialGradient(w * 0.8f, -h * 0.1f, Math.max(w, h) * 0.75f,
                        c, Color.TRANSPARENT, Shader.TileMode.CLAMP);
            }
            paint.setShader(shader);
            canvas.drawRect(0, 0, w, h, paint);
        }

        @Override public void setAlpha(int alpha) { }

        @Override public void setColorFilter(android.graphics.ColorFilter cf) { }

        @Override public int getOpacity() { return android.graphics.PixelFormat.OPAQUE; }
    }
}
