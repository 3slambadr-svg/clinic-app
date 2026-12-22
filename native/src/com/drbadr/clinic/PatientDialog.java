// ═══════════════════════════════════════════════════════════════════════════
//  PatientDialog - نافذة «مريض جديد / تعديل بيانات المريض»
//
//  منقولة من patientModal() في app.js بتاع الصفحة، بنفس الحقول والترتيب
//  والنصوص والتحقق ونفس اللي بيتكتب في الـ store.
//
//  بتتستخدم من زرار «+ مريض جديد» في المرضى، ومن «ضيف مريض»، ومن «تعديل البيانات»
//  في ملف المريض:
//      PatientDialog.show(activity, null, listener);   // مريض جديد
//      PatientDialog.show(activity, patientId, listener); // تعديل
//
//  مش بتلمس PatientActivity.java. بتستخدم نفس ألوانه (PatientActivity.Palette)
//  ونفس ثلاثية الخطوط (fontProvider ← assets ← خط النظام).
// ═══════════════════════════════════════════════════════════════════════════

package com.drbadr.clinic;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Map;

public class PatientDialog {

    /** اللي بيتنده بعد الحفظ. isNew = true يعني مريض جديد (الصفحة بتروح على ملفه). */
    public interface Listener {
        void onSaved(String patientId, boolean isNew);
    }

    /** نفس أسماء ملفات الخط في assets. */
    public static String[] FONT_FILES = {
            "fonts/Cairo-Regular.ttf", "fonts/Cairo-SemiBold.ttf",
            "fonts/Cairo-Bold.ttf", "fonts/Cairo-ExtraBold.ttf"
    };

    private final Activity host;
    private final String patientId;          // null = مريض جديد
    private final Listener listener;
    private final PatientActivity.Palette p;
    private final Dialog dialog;

    private EditText nameField;
    private EditText phoneField;
    private EditText addressField;
    private EditText notesField;
    private boolean saving;

    private PatientDialog(Activity host, String patientId, Listener listener) {
        this.host = host;
        this.patientId = TextUtils.isEmpty(patientId) ? null : patientId;
        this.listener = listener;
        this.p = PatientActivity.darkTheme
                ? PatientActivity.Palette.dark()
                : PatientActivity.Palette.light();
        this.dialog = new Dialog(host);
    }

    public static void show(Activity host, String patientId, Listener listener) {
        if (host == null || host.isFinishing()) return;
        new PatientDialog(host, patientId, listener).build().dialog.show();
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الشكل
    // ═══════════════════════════════════════════════════════════════════════

    private PatientDialog build() {
        boolean isNew = patientId == null;
        Map<String, Object> doc = isNew ? null : Store.patient(patientId);

        // غلاف المودال: الخلفية شفافة عشان الكارت هو اللي يبان، والسكريم من الويندو
        LinearLayout outer = new LinearLayout(host);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        outer.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        outer.setPadding(0, dp(24), 0, 0);
        outer.setBackgroundColor(Color.TRANSPARENT);

        LinearLayout card = new LinearLayout(host);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));      // .modal-card{padding:18px}
        card.setBackground(cardBackground());
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                cardWidth(), ViewGroup.LayoutParams.WRAP_CONTENT);
        outer.addView(card, cardLp);

        // ── الهيد: العنوان + ✕ ────────────────────────────────────────────
        LinearLayout head = new LinearLayout(host);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams headLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(12);                          // .modal-head{margin-bottom:12px}
        card.addView(head, headLp);

        TextView title = text(isNew ? "مريض جديد" : "تعديل بيانات المريض", 16.8f, p.text, 700);
        title.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(title);

        TextView close = text("✕", 17.6f, p.text, 400);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(6), dp(6), dp(6), dp(6));
        close.setContentDescription("إغلاق");
        GradientDrawable closeBg = new GradientDrawable();
        closeBg.setColor(Color.TRANSPARENT);
        closeBg.setCornerRadius(dp(10));
        close.setBackground(closeBg);
        close.setClickable(true);
        close.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        head.addView(close);

        // ── الحقول (جوه ScrollView لو الشاشة قصيرة) ──────────────────────
        ScrollView scroller = new ScrollView(host);
        scroller.setFillViewport(false);
        LinearLayout body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        scroller.addView(body, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(scroller, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // 1) الاسم (مطلوب)
        nameField = addField(body, "الاسم", false, InputType.TYPE_CLASS_TEXT, null);
        if (!isNew) nameField.setText(s(doc, "name"));

        // 2) رقم الموبايل / واتساب - والعنوان تحته (الصفحة بتجمعهم في صف،
        //    و.field-row بيرجع عمود واحد على الموبايل ≤900px)
        phoneField = addField(body, "رقم الموبايل / واتساب", false,
                InputType.TYPE_CLASS_PHONE, "01xxxxxxxxx");
        phoneField.setTextDirection(View.TEXT_DIRECTION_LTR);
        phoneField.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        if (!isNew) phoneField.setText(s(doc, "phone"));

        addressField = addField(body, "العنوان (اختياري)", false,
                InputType.TYPE_CLASS_TEXT, "عنوان المريض");
        if (!isNew) addressField.setText(s(doc, "address"));

        // 3) ملاحظات طبية (textarea)
        notesField = addField(body, "ملاحظات طبية", true,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE,
                "حساسية، أمراض مزمنة، ملاحظات");
        if (!isNew) notesField.setText(s(doc, "notes"));

        // ── الفوتر: حفظ + إلغاء (الاتنين بعرض متساوي زي .modal-foot .btn{flex:1}) ──
        LinearLayout foot = new LinearLayout(host);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams footLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(16);                              // .modal-foot{margin-top:16px}
        card.addView(foot, footLp);

        TextView save = button("حفظ", true);
        save.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        save.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                submit();
            }
        });
        foot.addView(save);

        LinearLayout.LayoutParams cancelLp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cancelLp.setMarginStart(dp(8));                         // .modal-foot{gap:8px}
        TextView cancel = button("إلغاء", false);
        cancel.setLayoutParams(cancelLp);
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        foot.addView(cancel);

        // ── الويندو ──────────────────────────────────────────────────────
        dialog.setContentView(outer);
        dialog.setCanceledOnTouchOutside(true);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawableResource(android.R.color.transparent);
            w.setDimAmount(0.5f);                               // .modal-scrim rgba(6,12,18,.5)
            w.setGravity(Gravity.BOTTOM);
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return this;
    }

    /** عرض الكارت: عرض الشاشة على الموبايل، وبحد أقصى 560dp زي .modal-card. */
    private int cardWidth() {
        int screen = host.getResources().getDisplayMetrics().widthPixels;
        return Math.min(screen, dp(560));
    }

    private GradientDrawable cardBackground() {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.surface);
        // 20px من فوق بس على الموبايل، و20px من كل ناحية من 640px وطالع
        float top = dp(20), bottom = dp(20);
        boolean wide = host.getResources().getDisplayMetrics().widthPixels
                / host.getResources().getDisplayMetrics().density >= 640f;
        bg.setCornerRadii(new float[]{top, top, top, top, wide ? bottom : 0f, wide ? bottom : 0f,
                wide ? bottom : 0f, wide ? bottom : 0f});
        bg.setStroke(Math.max(1, dp(1)), p.line);
        return bg;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الحفظ - نفس patient: في app.js
    // ═══════════════════════════════════════════════════════════════════════

    private void submit() {
        if (saving) return;
        String name = value(nameField);
        if (name.length() == 0) {
            // الصفحة: toast('اكتب اسم المريض الأول')
            U.toast(host, "اكتب اسم المريض الأول");
            nameField.requestFocus();
            return;
        }

        Map<String, Object> rec = new HashMap<String, Object>();
        rec.put("name", name);
        rec.put("phone", value(phoneField));
        rec.put("address", value(addressField));
        rec.put("notes", raw(notesField));

        saving = true;
        if (patientId != null) {
            // تعديل: patch على نفس المستند
            final String id = patientId;
            Store.patch("patients", id, rec, new Store.After() {
                public void done(boolean ok, String error) {
                    saving = false;
                    if (!ok) {
                        U.toast(host, error == null || error.length() == 0
                                ? "مقدرناش نحفظ — جرّب تاني" : error);
                        return;
                    }
                    dialog.dismiss();
                    U.toast(host, "بيانات المريض اتحفظت");
                    if (listener != null) listener.onSaved(id, false);
                }
            });
        } else {
            // مريض جديد: id جديد + createdAt، وبعدها الصفحة بتروح على ملفه
            final String id = U.newId("pat");
            rec.put("createdAt", U.isoNow());
            Store.create("patients", id, rec, new Store.After() {
                public void done(boolean ok, String error) {
                    saving = false;
                    if (!ok) {
                        U.toast(host, error == null || error.length() == 0
                                ? "مقدرناش نسجل المريض — جرّب تاني" : error);
                        return;
                    }
                    dialog.dismiss();
                    U.toast(host, "المريض اتسجل — ضيف الخدمة والدفعة من هنا");
                    if (listener != null) listener.onSaved(id, true);
                }
            });
        }
    }

    private static String value(EditText f) {
        return f == null || f.getText() == null ? "" : f.getText().toString().trim();
    }

    /** زي value بس من غير trim - الملاحظات بتتخزن زي ما اتكتبت. */
    private static String raw(EditText f) {
        return f == null || f.getText() == null ? "" : f.getText().toString();
    }

    private static String s(Map<String, Object> m, String key) {
        if (m == null) return "";
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  عناصر الحقول
    // ═══════════════════════════════════════════════════════════════════════

    /**
     * .field: ليبل .82rem/600 مطفّي فوق، وبعده الكونترول.
     * الكونترول: بادينج 10×12، بوردر 1 line، راديوس 11، خلفية surface-2،
     * ولما ياخد فوكس: بوردر primary وخلفية surface.
     */
    private EditText addField(LinearLayout parent, String label, boolean multiline,
                              int inputType, String placeholder) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.bottomMargin = dp(12);                            // .field{margin-bottom:12px}
        parent.addView(box, boxLp);

        TextView lbl = text(label, 13.12f, p.muted, 600);       // .82rem
        lbl.setPadding(0, 0, 0, dp(5));                         // margin-bottom:5px
        box.addView(lbl);

        EditText input = new EditText(host);
        input.setTextDirection(View.TEXT_DIRECTION_RTL);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);     // حجم النص الأساسي
        input.setTextColor(p.text);
        input.setTypeface(typeface(400));
        input.setInputType(inputType);
        input.setPadding(dp(12), dp(10), dp(12), dp(10));
        input.setBackground(fieldBackground());
        if (placeholder != null) input.setHint(placeholder);
        if (multiline) {
            input.setMinimumHeight(dp(74));                         // .field textarea{min-height:74px}
            input.setGravity(Gravity.TOP | Gravity.START);
        } else {
            input.setMaxLines(1);
        }
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return input;
    }

    /** خلفية الحقل بحالتين: عادي (surface-2) وفوكس (surface + بوردر primary). */
    private StateListDrawable fieldBackground() {
        GradientDrawable normal = new GradientDrawable();
        normal.setColor(p.surface2);
        normal.setCornerRadius(dp(11));
        normal.setStroke(Math.max(1, dp(1)), p.line);

        GradientDrawable focused = new GradientDrawable();
        focused.setColor(p.surface);
        focused.setCornerRadius(dp(11));
        focused.setStroke(Math.max(1, dp(1)), p.primary);

        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[]{}, normal);
        return states;
    }

    /** أزرار الفوتر: الأساسي teal أبيض، والتاني ghost بخلفية سطح وبوردر line. */
    private TextView button(String label, boolean primary) {
        TextView b = text(label, 14.72f, primary ? Color.WHITE : p.text, 600);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(16), dp(10), dp(16), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(primary ? p.primary : p.surface);
        bg.setCornerRadius(dp(12));
        bg.setStroke(Math.max(1, dp(1)), primary ? p.primary : p.line);
        b.setBackground(bg);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView tv = new TextView(host);
        tv.setText(s == null ? "" : s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(typeface(weight));
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                host.getResources().getDisplayMetrics()));
    }

    /** نفس ثلاثية الشاشة: U.cairo لو موصولة، وإلا assets، وإلا خط النظام. */
    private Typeface typeface(int weight) {
        boolean bold = weight >= 700;
        if (PatientActivity.fontProvider != null) {
            try {
                Typeface t = PatientActivity.fontProvider.get(host, bold);
                if (t != null) return t;
            } catch (Exception ignored) {
                // نكمّل على الـ assets
            }
        }
        int idx = weight >= 800 ? 3 : weight >= 700 ? 2 : weight >= 600 ? 1 : 0;
        try {
            return Typeface.createFromAsset(host.getAssets(), FONT_FILES[idx]);
        } catch (Exception ignored) {
            return Typeface.create("sans-serif", bold ? Typeface.BOLD : Typeface.NORMAL);
        }
    }
}
