package com.drbadr.clinic;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * النافذة السفلية بتاعة الصفحة بالحرف (.modal / .modal-card):
 * بعرض الشاشة، نصف قطر 20 من فوق، حدود بلون الخط، عنوان + ✕، وحشو 18.
 * دخول: slideUp — translateY(46px) + scale(.97) + شفافية .35، 340ms cubic-bezier(.22,1,.36,1).
 * وخروج: sheetOut — 200ms نازل 34px.
 *
 * بيستخدم زي AlertDialog.Builder بالظبط، والناتج DialogInterface فكل الليسنرات القديمة تشتغل.
 */
public final class Sheet implements DialogInterface {

    public static final int BUTTON_POSITIVE = -1, BUTTON_NEGATIVE = -2, BUTTON_NEUTRAL = -3;
    private final java.util.HashMap<Integer, TextView> buttons = new java.util.HashMap<>();

    private final Dialog dialog;
    private final Activity activity;
    private final LinearLayout card;
    private final LinearLayout head;
    private final LinearLayout body;
    private final LinearLayout foot;
    private final TextView titleView;
    private final ScrollView scroll;

    private Sheet(Activity a, boolean cancelable) {
        this.activity = a;
        dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dialog.setCancelable(cancelable);
        dialog.setCanceledOnTouchOutside(cancelable);

        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0x80060C12); // .modal-scrim: rgba(6,12,18,.5)
        root.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (cancelable) dismiss(); }
        });

        card = new LinearLayout(a);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(Skin.SURFACE);
        bg.setStroke(Math.max(1, Skin.dp(a, 1)), Skin.LINE);
        float r = Skin.dp(a, 20);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        card.setBackground(bg);
        int p = Skin.dp(a, 18);
        card.setPadding(p, p, p, p);
        card.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { /* ميقفلش لو دُست جوه */ }
        });

        head = new LinearLayout(a);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        titleView = Skin.text(a, "", 16.8f, Skin.TEXT, 800);
        head.addView(titleView, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView close = Skin.text(a, "\u00D7", 20, Skin.MUTED, 400);
        close.setPadding(Skin.dp(a, 8), 0, Skin.dp(a, 8), 0);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { dismiss(); }
        });
        head.addView(close);
        head.setVisibility(View.GONE);
        card.addView(head);

        scroll = new ScrollView(a);
        scroll.setFillViewport(true);
        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroll.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        foot.setVisibility(View.GONE);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = Skin.dp(a, 16);
        card.addView(foot, flp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.gravity = Gravity.BOTTOM;
        root.addView(card, clp);

        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0f); // السكرم بيتعمل بالخلفية نفسها
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        }
    }

    public Sheet show() {
        dialog.show();
        // slideUp: 46dp تحت + scale .97 → مكانه
        card.setTranslationY(Skin.dp(activity, 46));
        card.setScaleX(0.97f);
        card.setScaleY(0.97f);
        card.setAlpha(0.35f);
        card.animate().translationY(0f).scaleX(1f).scaleY(1f).alpha(1f)
                .setDuration(340)
                .setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .start();
        return this;
    }

    public boolean isShowing() { return dialog.isShowing(); }

    @Override public void dismiss() {
        if (!dialog.isShowing()) return;
        card.animate().translationY(Skin.dp(activity, 34)).alpha(0.25f)
                .setDuration(200)
                .setInterpolator(new android.view.animation.PathInterpolator(0.4f, 0f, 0.7f, 1f))
                .withEndAction(new Runnable() {
                    @Override public void run() { dialog.dismiss(); }
                }).start();
    }

    @Override public void cancel() { dismiss(); }

    public View findViewById(int id) { return dialog.findViewById(id); }

    /** زي AlertDialog.getButton — عشان الشاشات اللي بتتحقق قبل ما تقفل النافذة. */
    public TextView getButton(int which) {
        TextView t = buttons.get(which);
        return t != null ? t : new TextView(activity);
    }

    public Window getWindow() { return dialog.getWindow(); }

    public void setOnShowListener(DialogInterface.OnShowListener l) { dialog.setOnShowListener(l); }

    public void setOnCancelListener(DialogInterface.OnCancelListener l) { dialog.setOnCancelListener(l); }

    public Sheet setTitle(String t) {
        if (t == null || t.isEmpty()) return this;
        titleView.setText(t);
        head.setVisibility(View.VISIBLE);
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) scroll.getLayoutParams();
        lp.topMargin = Skin.dp(activity, 12);
        scroll.setLayoutParams(lp);
        return this;
    }

    public Sheet setView(View v) {
        body.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return this;
    }

    /** زرار في الفوتر — كل زرار بياخد نفس المساحة زي .modal-foot .btn{flex:1} */
    public Sheet addButton(String label, int style, int which, final DialogInterface.OnClickListener click) {
        TextView b = Skin.button(activity, label, style);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                dismiss();
                if (click != null) click.onClick(Sheet.this, 0);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        lp.setMarginStart(Skin.dp(activity, 4));
        lp.setMarginEnd(Skin.dp(activity, 4));
        buttons.put(which, b);
        foot.addView(b, lp);
        foot.setVisibility(View.VISIBLE);
        return this;
    }

    // ---------------------------------------------------------------- Builder

    public static final class Builder {
        private final Activity activity;
        private final Sheet sheet;
        private View pendingView;
        private String pendingTitle;
        private String pendingMessage;

        public Builder(Context c) { this((Activity) c); }

        public Builder(Activity a) {
            this.activity = a;
            this.sheet = new Sheet(a, true);
        }

        public Builder setTitle(CharSequence t) { pendingTitle = t == null ? null : t.toString(); return this; }

        public Builder setMessage(CharSequence m) { pendingMessage = m == null ? null : m.toString(); return this; }

        public Builder setView(View v) { pendingView = v; return this; }

        public Builder setCancelable(boolean b) { sheet.dialog.setCancelable(b); return this; }

        /** قايمة اختيارات زي .list-item: كل بند سطر، بينهم خط، والدوسة بتقفل وتنفّذ. */
        public Builder setItems(final String[] items, final DialogInterface.OnClickListener click) {
            final LinearLayout list = new LinearLayout(activity);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            for (int i = 0; i < items.length; i++) {
                final int idx = i;
                TextView row = Skin.text(activity, items[i], 14.5f, Skin.TEXT, 400);
                int ph = Skin.dp(activity, 13), pv = Skin.dp(activity, 14);
                row.setPadding(ph, pv, ph, pv);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        sheet.dismiss();
                        if (click != null) click.onClick(sheet, idx);
                    }
                });
                if (i > 0) {
                    View line = new View(activity);
                    line.setBackgroundColor(Skin.LINE);
                    list.addView(line, new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, Skin.dp(activity, 1))));
                }
                list.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            sheet.setView(list);
            return this;
        }

        public Builder setPositiveButton(CharSequence label, final DialogInterface.OnClickListener click) {
            // زي الصفحة: الزرار اللي بيمسح أو يلغي بيلبس الأحمر (.btn.danger)
            boolean destructive = label != null && (
                    label.toString().contains("حذف") || label.toString().contains("مسح")
                            || label.toString().contains("إلغاء") || label.toString().contains("الغاء"));
            return button(label, destructive ? Skin.BTN_DANGER : Skin.BTN_PRIMARY, BUTTON_POSITIVE, click);
        }

        public Builder setNegativeButton(CharSequence label, final DialogInterface.OnClickListener click) {
            return button(label, Skin.BTN_GHOST, BUTTON_NEGATIVE, click);
        }

        public Builder setNeutralButton(CharSequence label, final DialogInterface.OnClickListener click) {
            return button(label, Skin.BTN_SOFT, BUTTON_NEUTRAL, click);
        }

        private Builder button(CharSequence label, int style, int which, final DialogInterface.OnClickListener click) {
            if (label == null) return this;
            sheet.addButton(label.toString(), style, which, click);
            return this;
        }

        // نسخ بمعرّف نص من الموارد — بعض الشاشات بتمرّر android.R.string.ok
        public Builder setPositiveButton(int resId, DialogInterface.OnClickListener click) {
            return setPositiveButton(activity.getString(resId), click);
        }

        public Builder setNegativeButton(int resId, DialogInterface.OnClickListener click) {
            return setNegativeButton(activity.getString(resId), click);
        }

        public Builder setNeutralButton(int resId, DialogInterface.OnClickListener click) {
            return setNeutralButton(activity.getString(resId), click);
        }

        public Sheet create() { fill(); return sheet; }

        public Sheet show() { fill(); return sheet.show(); }

        private void fill() {
            if (pendingTitle != null) sheet.setTitle(pendingTitle);
            if (pendingMessage != null) {
                TextView m = Skin.text(activity, pendingMessage, 14, Skin.MUTED, 400);
                m.setLineSpacing((float) Skin.dp(activity, 2), 1f);
                sheet.setView(m);
            }
            if (pendingView != null) sheet.setView(pendingView);
        }
    }
}
