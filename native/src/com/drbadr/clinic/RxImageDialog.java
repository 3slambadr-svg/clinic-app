/*
 * RxImageDialog.java — نافذة «الروشتة جاهزة» (#/prescription → rxImage) للأندرويد النيتف.
 *
 * المصدر الوحيد للحقيقة هو app.js في صفحة العيادة:
 *   rxImage        4974–4995  — العنوان، الصور، الأزرار التلاتة، سطري التوضيح
 *   rxCopyImage    4999–5022  — «انسخ الروشتة» والتوستات بتاعتها
 *   rxWaChat       5023–5037  — «افتح الشات»: حفظ في المعرض ثم شات واتساب بيزنس، ونص الرسالة
 *   rxDownload     4996–4998  — حفظ الملفات (مش مستخدم هنا، الـ Lead بيحفظ)
 *
 * ── الحدود ────────────────────────────────────────────────────────────────────────
 * النافذة دي بترسم بس. الصور بتيجي جاهزة من الـ Lead في Data.pages() (نفس اللي
 * RxCanvas.renderPages بيعمله في الصفحة)، والضغط على أي زرار بيروح لـ Actions:
 * الحفظ في المعرض، النسخ على الحافظة، وفتح شات واتساب — كلها عند الـ Lead.
 * النصوص والتوستات هنا كـ constants عشان الـ Lead يطبعها حرفيًا زي الصفحة.
 *
 * ── فروق مقصودة ──────────────────────────────────────────────────────────────────
 * 1) النافذة بتطلع من تحت (bottom sheet) زي .modal في styles.css، وبحد أقصى 90% من الشاشة.
 * 2) الأيقونات (واتساب/نسخ) مش مرسومة هنا؛ النص الظاهر زي الصفحة بالحرف، وأي مكان
 *    كان فيه أيقونة معاه تعليق [أيقونة] عشان الـ Lead يحط أيقونته.
 *
 * ── الاستخدام ────────────────────────────────────────────────────────────────────
 *     RxImageDialog.show(activity, data, actions, night);
 * ولو الـ Lead حب يقفلها من بره (بعد ما الشات يفتح مثلًا): RxImageDialog.dismiss();
 */
package com.drbadr.clinic;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public final class RxImageDialog {

    private RxImageDialog() {
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  STRINGS — منسوخة حرفيًا من app.js
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public static final String T_TITLE = "الروشتة جاهزة";

    public static final String B_CHAT = "افتح الشات";
    public static final String B_COPY = "انسخ الروشتة";
    public static final String B_CLOSE = "إغلاق";

    /** سطر التوضيح الأول — 4994: «افتح الشات:» بالعريض وبعده النص. */
    public static final String HINT_CHAT_LEAD = "افتح الشات:";
    public static final String HINT_CHAT =
            " بيحفظ الصورة على تليفونك ويفتح شات المريض على واتساب بيزنس — تدوس + وتختار الصورة من المعرض.";

    /** سطر التوضيح التاني — 4994. */
    public static final String HINT_COPY_LEAD = "انسخ الروشتة:";
    public static final String HINT_COPY =
            " بيحط الصورة نفسها في الحافظة، تفتح الشات وتعمل ضغطة طويلة و«لصق» — من غير ما تدور في المعرض.";

    /** «بيجهز صورة الروشتة…» — 4981. بتتطبع قبل ما النافذة تفتح، وبتظهر هنا لو الصور لسه مجاتش. */
    public static final String T_PREPARING = "بيجهز صورة الروشتة…";

    /* التوستات — 4976–5036. الـ Lead بيطبعها من هنا عشان تفضل حرفيًا زي الصفحة. */
    public static final String T_NO_RX = "الروشتة مش موجودة";
    public static final String T_NO_PATIENT = "المريض مش موجود";
    public static final String T_NO_IMAGE = "مش قادر أجهّز صورة الروشتة";
    public static final String T_PREPARE_FAILED = "فشل تجهيز الصورة: ";
    public static final String T_COPIED = "الروشتة اتنسخت — افتح الشات واضغط ضغطة طويلة و«لصق»";
    public static final String T_COPIED_FIRST = "اتنسخت أول صفحة — افتح الشات واضغط ضغطة طويلة و«لصق»";
    public static final String T_COPY_REFUSED =
            "المتصفح ده مش بيسمح بنسخ الصور — استخدم «افتح الشات» والصورة بتتحفظ في المعرض";
    public static final String T_SAVED_NO_PHONE = "المريض ملوش رقم واتساب — الصورة اتحفظت على جهازك";
    public static final String T_SAVED_OPEN_WA = "الصورة اتحفظت في المعرض — دوس + في واتساب وارفقها";

    /** نص رسالة الواتساب اللي بتفتح مع الشات — 5033: 'روشتة ' + clinic + ' — ' + patient. */
    public static String waText(String clinicName, String patientName) {
        return "روشتة " + (clinicName == null ? "" : clinicName) + " — "
                + (patientName == null ? "" : patientName);
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  DATA CONTRACT — الصور جاهزة من الـ Lead، ومفيش أي حاجة بتتحسب هنا.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public interface Data {
        /** صفحات الروشتة المرسومة (صفحة أو أكتر). فاضية = لسه بتتجهّز. */
        List<Bitmap> pages();

        /** اسم العيادة — لنص رسالة الواتساب (waText). */
        String clinicName();

        String patientName();

        /** أرقام بس، أو "" — الصفحة بتقول «المريض ملوش رقم واتساب». */
        String patientPhone();
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  ACTIONS — كل زرار. الـ Lead هو اللي بيعمل الشغل.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public interface Actions {
        /**
         * «افتح الشات» (rxWaChat): بيحفظ الصور في المعرض، ولو المريض ملوش رقم بيطبع
         * T_SAVED_NO_PHONE وبس، وإلا بيقفل النافذة ويطبع T_SAVED_OPEN_WA ويفتح شات
         * واتساب بيزنس بالنص waText(clinic, patient).
         */
        void onOpenChat();

        /**
         * «انسخ الروشتة» (rxCopyImage): بيحط الصورة في الحافظة ويطبع T_COPIED، ولو
         * المتصفح/الجهاز مش بيسمح يطبع T_COPY_REFUSED.
         */
        void onCopy();

        /** «إغلاق» أو رجوع — النافذة بتتقفل. */
        void onClose();
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  PALETTE — نفس ألوان styles.css
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public static final class Palette {
        public final int bg, surface, surface2, text, muted, line,
                primary, primary2, primaryWeak,
                danger, dangerWeak, warn, warnWeak, ok, okWeak, wa;

        private Palette(int bg, int surface, int surface2, int text, int muted, int line,
                        int primary, int primary2, int primaryWeak,
                        int danger, int dangerWeak, int warn, int warnWeak, int ok, int okWeak, int wa) {
            this.bg = bg;
            this.surface = surface;
            this.surface2 = surface2;
            this.text = text;
            this.muted = muted;
            this.line = line;
            this.primary = primary;
            this.primary2 = primary2;
            this.primaryWeak = primaryWeak;
            this.danger = danger;
            this.dangerWeak = dangerWeak;
            this.warn = warn;
            this.warnWeak = warnWeak;
            this.ok = ok;
            this.okWeak = okWeak;
            this.wa = wa;
        }

        public static Palette light() {
            return new Palette(Skin.BG, Skin.SURFACE, Skin.SURFACE2, Skin.TEXT, Skin.MUTED, Skin.LINE,
                    Skin.PRIMARY, Skin.PRIMARY_DARK, Skin.PRIMARY_WEAK,
                    Skin.DANGER, Skin.DANGER_WEAK, Skin.WARN, Skin.WARN_WEAK, Skin.OK, Skin.OK_WEAK, 0xFF25D366);
        }

        public static Palette dark() {
            return new Palette(0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
                    0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E,
                    0xFFF97066, 0xFF331A18, 0xFFF5B54A, 0xFF2F2513, 0xFF4ADE80, 0xFF12281A, 0xFF1FA855);
        }
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  ENTRY
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    private static Dialog open;

    public static void show(Activity a, Data data, Actions actions) {
        show(a, data, actions, false);
    }

    public static void show(Activity a, Data data, final Actions actions, boolean night) {
        if (a == null || a.isFinishing()) return;
        dismiss();

        final Palette p = night ? Palette.dark() : Palette.light();
        final Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout sheet = new LinearLayout(a);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setColor(p.surface);
        float r = dp(a, 20);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(bg);
        sheet.setPadding(dp(a, 16), dp(a, 14), dp(a, 16), dp(a, 16));

        /* العنوان */
        TextView title = text(a, T_TITLE, 16.5f, p.text, true);
        title.setPadding(0, 0, 0, dp(a, 10));
        sheet.addView(title);

        /* الصور — .rx-preview: وسط، بحد رفيع، وأقصى ارتفاع 60vh (423–424) */
        MaxHeightScrollView scroll = new MaxHeightScrollView(a);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout preview = new LinearLayout(a);
        preview.setOrientation(LinearLayout.VERTICAL);
        preview.setGravity(Gravity.CENTER_HORIZONTAL);
        preview.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        List<Bitmap> pages = data == null ? null : data.pages();
        if (pages == null || pages.isEmpty()) {
            TextView preparing = text(a, T_PREPARING, 12.75f, p.muted, false);
            preparing.setPadding(0, dp(a, 10), 0, dp(a, 10));
            preview.addView(preparing);
        } else {
            for (int i = 0; i < pages.size(); i++) {
                Bitmap bmp = pages.get(i);
                if (bmp == null) continue;
                ImageView iv = new ImageView(a);
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                GradientDrawable frame = new GradientDrawable();
                frame.setShape(GradientDrawable.RECTANGLE);
                frame.setColor(p.surface2);
                frame.setCornerRadius(dp(a, 12));
                frame.setStroke(Math.max(1, dp(a, 1)), p.line);
                iv.setBackground(frame);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.setMargins(0, 0, 0, dp(a, 8));
                iv.setLayoutParams(lp);
                preview.addView(iv);
            }
        }
        scroll.addView(preview);

        scroll.setMaxHeight((int) (a.getResources().getDisplayMetrics().heightPixels * 0.60f));
        scroll.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        sheet.addView(scroll);

        /* الأزرار — .modal-foot: التلاتة في سطر، كل واحد بياخد مساحة متساوية (207–209) */
        LinearLayout foot = new LinearLayout(a);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        foot.setPadding(0, dp(a, 14), 0, 0);

        /* [أيقونة] whatsapp — الصفحة بتحط أيقونة واتساب قبل «افتح الشات» */
        foot.addView(button(a, p, B_CHAT, true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onOpenChat();
            }
        }));
        /* [أيقونة] copy — الصفحة بتحط أيقونة نسخ قبل «انسخ الروشتة» */
        foot.addView(button(a, p, B_COPY, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onCopy();
            }
        }));
        foot.addView(button(a, p, B_CLOSE, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onClose();
                dismiss();
            }
        }));
        sheet.addView(foot);

        /* سطري التوضيح — الأول بمسافة 8 والثاني 4 (4994) */
        TextView hint1 = hint(a, p, HINT_CHAT_LEAD, HINT_CHAT);
        hint1.setPadding(0, dp(a, 8), 0, 0);
        sheet.addView(hint1);
        TextView hint2 = hint(a, p, HINT_COPY_LEAD, HINT_COPY);
        hint2.setPadding(0, dp(a, 4), 0, 0);
        sheet.addView(hint2);

        d.setContentView(sheet);
        d.setCanceledOnTouchOutside(true);
        d.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override
            public void onCancel(android.content.DialogInterface di) {
                actions.onClose();
            }
        });

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            w.setGravity(Gravity.BOTTOM);
        }
        d.show();
        if (w != null) {
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        open = d;
    }

    /** تقفل النافذة لو مفتوحة — للـ Lead بعد ما الشات يفتح أو الحفظ يخلص. */
    public static void dismiss() {
        if (open == null) return;
        try {
            open.dismiss();
        } catch (Exception ignored) {
        }
        open = null;
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  أدوات صغيرة
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    /** ScrollView بارتفاع المحتوى، وبحد أقصى — زي .rx-preview { max-height:60vh } في الصفحة. */
    private static final class MaxHeightScrollView extends ScrollView {
        private int maxHeight;

        MaxHeightScrollView(Activity a) {
            super(a);
        }

        void setMaxHeight(int px) {
            this.maxHeight = px;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            if (maxHeight > 0) {
                int h = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
                super.onMeasure(widthSpec, h);
            } else {
                super.onMeasure(widthSpec, heightSpec);
            }
        }
    }

    private static TextView text(Activity a, String s, float size, int color, boolean bold) {
        TextView t = new TextView(a);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        t.setTextColor(color);
        t.setTypeface(tf(a, bold));
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }

    /** سطر توضيح: «العنوان:» بالعريض وبعده النص العادي (.hint — 192). */
    private static TextView hint(Activity a, Palette p, String lead, String rest) {
        TextView t = text(a, "", 11.7f, p.muted, false);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(lead);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, lead.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(rest);
        t.setText(sb);
        t.setLineSpacing(dp(a, 2), 1f);
        return t;
    }

    /** .btn / .btn.ghost — نفس مقاسات الصفحة، وكل زرار بياخد وزن متساوي. */
    private static TextView button(Activity a, Palette p, String label, boolean primary, View.OnClickListener l) {
        TextView b = new TextView(a);
        b.setText(label);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
        b.setTypeface(tf(a, true));
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(a, 10), dp(a, 10), dp(a, 10), dp(a, 10));
        if (primary) {
            b.setTextColor(Skin.SURFACE);
            b.setBackground(roundRect(p.primary, 12, p.primary, a));
        } else {
            b.setTextColor(p.text);
            b.setBackground(roundRect(p.surface, 12, p.line, a));
        }
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.setMargins(0, 0, dp(a, 8), 0);
        b.setLayoutParams(lp);
        return b;
    }

    private static GradientDrawable roundRect(int fill, float radiusDp, int stroke, Activity a) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        if (radiusDp > 0) d.setCornerRadius(dp(a, radiusDp));
        if (stroke != 0) d.setStroke(Math.max(1, dp(a, 1)), stroke);
        return d;
    }

    private static Typeface tf(Activity a, boolean bold) {
        try {
            return Typeface.createFromAsset(a.getAssets(),
                    bold ? "fonts/Cairo-Bold.ttf" : "fonts/Cairo-Regular.ttf");
        } catch (Exception e) {
            return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
    }

    private static int dp(Activity a, float v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
