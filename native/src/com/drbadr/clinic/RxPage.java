/*
 * RxPage.java — «الروشتة» (#/prescription) كشاشة أندرويد نيتف، بنفس شكل صفحة الويب.
 *
 * المصدر الوحيد للحقيقة هو app.js في صفحة العيادة (https://3slambadr-svg.github.io/clinic-app/).
 * كل نص هنا منسوخ حرفيًا من الملف ده، وكل سلوك مأخوذ من الدالة المكتوبة جنبه:
 *
 *   viewPrescription()         2415–2448  — العنوان، كارت النموذج، الأزرار السفلية، سطر التوضيح
 *   rxItemRow()                2450–2458  — سطر الدواء: كومبو الاسم + الجرعة + «مسح»
 *   patientPickerHTML()        3377–3390  — خانة المريض: بحث + ✕ + قائمة النتايج
 *   patPickRender()            3392–3420  — نتيجة المريض: الاسم، الرقم، «عليه/له/مسدد»
 *   rxPickPatient()            4966–4973  — اختيار المريض
 *   rxPickDrug()               5043–5054  — الكومبو بيملأ الجرعة **لو فاضية بس**، وبعدها يروح للجرعة
 *   rxAddDrug()                5055–5077  — «+ إضافة «X» لقائمة الأدوية» ثم يروح للجرعة
 *   rxAddItem()                5078       — «+ دواء»
 *   rxDelItem()                5079–5090  — **آخر سطر بيتفضّى مش بيتشال**
 *   اقتراحات الدواء            input handler 6331–6345
 *   تاريخ dd/MM/yyyy           dateText handler 6230–6241 + parseDMY 89–97
 *   حفظ النموذج rx             5747–5769  — «اختار المريض» / «ضيف دواء واحد على الأقل» / «الروشتة اتحفظت»
 *
 * ── الحدود ────────────────────────────────────────────────────────────────────────
 * الشاشة دي بترسم وبتتصرف بس. مفيش أي كتابة هنا: كل حاجة الدكتور بيدوس عليها بتطلع
 * للـ Actions، والـ Lead هو اللي بيعمل الحفظ/الطباعة/الواتساب/إضافة الدواء للقائمة.
 * البيانات بتوصل من Data، ومفيش ولا سطر بيانات جوه الملف ده.
 *
 * ── فروق مقصودة عن الصفحة (اتنين بس، والباقي زي ما هو) ──────────────────────────
 * 1) قائمة الاقتراحات (الأدوية والمريض) بتفتح **تحت الخانة** وبتزق اللي بعدها، مش
 *    طبقة عايمة فوق الصفحة. على الموبايل الطبقة العايمة بتتغطى بالكيبورد، والزق ده
 *    أوضح وأأمن، ونفس العناصر ونفس الترتيب.
 * 2) الأيقونات الصغيرة (سلة المهملات، الطباعة، واتساب) مش مرسومة هنا. النص الظاهر
 *    في الصفحة موجود زي ما هو («مسح» / «طباعة» / «روشتة على صورة واتساب»)، وأي
 *    مكان كان فيه أيقونة معاه تعليق [أيقونة] عشان الـ Lead يحط أيقونته هناك.
 *
 * ── طريقة الاستخدام ─────────────────────────────────────────────────────────────
 *     View v = RxPage.create(ctx, data, actions, night);
 * والـ Data والـ Actions تحت في أول الملف. لو الـ rxId فاضي تبقى روشتة جديدة، ولو
 * مش فاضي تبقى تعديل روشتة موجودة (وساعتها بس بيظهر «طباعة» و«روشتة على صورة» و«نص واتساب»).
 */
package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public final class RxPage {

    private RxPage() {
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  STRINGS — منسوخة حرفيًا من app.js. لو اتغيّرت هناك، تتغيّر هنا وبس.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public static final String T_NEW = "روشتة جديدة";
    public static final String T_BACK = "‹ الروشتات";
    public static final String T_BACK_TO = "روشتة ";

    public static final String L_PATIENT = "المريض";
    public static final String L_DATE = "التاريخ";
    public static final String L_DRUGS = "الأدوية";
    public static final String L_NOTES = "ملاحظات / تعليمات";

    public static final String H_PATIENT = "اكتب اسم المريض أو رقم تليفونه";
    public static final String H_DATE = "16/12/2026";
    public static final String H_DRUG = "اسم الدواء";
    public static final String H_DOSE = "الجرعة (مثال: قرص كل 8 ساعات)";
    public static final String H_NOTES = "مثال: المضاد الحيوي بعد الأكل";

    public static final String B_ADD_DRUG = "+ دواء";
    public static final String B_DEL_ROW = "مسح";
    public static final String B_SAVE = "حفظ الروشتة";
    public static final String B_PRINT = "طباعة";
    public static final String B_IMAGE = "روشتة على صورة واتساب";
    public static final String B_WA_TEXT = "نص واتساب";

    public static final String CD_DEL_ROW = "مسح الدواء من الروشتة";

    /** سطر التوضيح اللي تحت الأزرار — 2447. */
    public static final String HINT_IMAGE =
            "«روشتة على صورة» بتطلع على ورقة العيادة الحقيقية مكتوب عليها اسم المريض والتاريخ والأدوية، "
                    + "وبتفتحلك شات المريض على واتساب — الصورة بتكون اتحفظت على تليفونك، تدوس + وترفقها.";

    /* المريض في قائمة النتايج — 3395–3406 */
    public static final String T_NO_PHONE = "من غير رقم";
    public static final String T_SETTLED = "مسدد";
    public static final String T_DUE = "عليه ";
    public static final String T_CREDIT = "له ";
    public static final String T_NO_PATIENT_HITS = "مفيش مريض بالاسم أو الرقم ده";

    /* الدواء في قائمة الاقتراحات — 6339–6343 */
    public static final String T_NO_SAVED_DOSE = "من غير جرعة محفوظة";
    public static final String T_ADD_TO_LIST = "+ إضافة «";
    public static final String T_ADD_TO_LIST_END = "» لقائمة الأدوية";
    public static final String T_ADD_TO_LIST_SUB = "هتلاقيه بعد كده في الاقتراحات";

    /* التوستات — 5750–5768 و 5077 */
    public static final String T_PICK_PATIENT = "اختار المريض";
    public static final String T_NEED_DRUG = "ضيف دواء واحد على الأقل";
    public static final String T_BAD_DATE = "التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026";
    public static final String T_SAVED = "الروشتة اتحفظت";
    public static final String T_ADDED_TO_LIST = "اتضاف لقائمة الأدوية";

    /** قد إيه اقتراح بيظهر في القائمة — الصفحة بتقصّ على 8 (3410 و 6336). */
    private static final int SUGGESTIONS_MAX = 8;

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  DATA CONTRACT — كل اللي الشاشة بتقراه. مفيش بيانات جوه الملف ده.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    /** مريض في قائمة الاختيار. */
    public interface Patient {
        String id();

        String name();

        /** أرقام بس، أو "" — الصفحة بتكتب «من غير رقم». */
        String phone();

        /** رصيد المريض: موجب = عليه، سالب = له، صفر = مسدد (patientBalance في الصفحة). */
        double balance();
    }

    /** دوا محفوظ في قائمة الأدوية. */
    public interface Drug {
        String name();

        /** الجرعة المحفوظة، أو "" — الصفحة بتكتب «من غير جرعة محفوظة». */
        String dose();
    }

    /** سطر دوا في روشتة موجودة. */
    public interface Item {
        String name();

        String dose();
    }

    public interface Data {
        /** معرّف الروشتة، أو "" / null لروشتة جديدة. */
        String rxId();

        /** المريض المختار مقدمًا (لو الشاشة اتفتحت من ملف مريض)، أو "". */
        String patientId();

        /** اسم المريض صاحب الروشتة — بيتكتب في العنوان وقت التعديل. */
        String patientName();

        /** تاريخ الروشتة ISO yyyy-MM-dd، أو "" → النهاردة. */
        String dateIso();

        /** سطور الدوا. فاضية/null → سطر واحد فاضي زي الصفحة (2418). */
        List<Item> items();

        String notes();

        /** كل المرضى — الشاشة هي اللي بتفلتر بالبحث، زي الصفحة. */
        List<Patient> patients();

        /** قائمة الأدوية المحفوظة. فاضية/null = مفيش اقتراحات. */
        List<Drug> drugs();
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  ACTIONS — كل دوسة. الـ Lead هو اللي بيحدد كل واحدة بتعمل إيه.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public interface Actions {
        /** «‹ الروشتات» — رجوع لقائمة الروشتات. */
        void onBack();

        /**
         * «حفظ الروشتة». الشاشة بتتأكد الأول من المريض والدوا والتاريخ، وبعد كده بتبعت
         * الـ Draft. الحفظ نفسه (إضافة أو تعديل) عند الـ Lead، وبعدها Toast «الروشتة اتحفظت»
         * والرجوع لقائمة الروشتات — نفس ترتيب الصفحة (5763–5768).
         */
        void onSave(Draft draft);

        /** «طباعة» — بيظهر وقت التعديل بس. */
        void onPrint(String rxId);

        /** «روشتة على صورة واتساب» — بيظهر وقت التعديل بس (rxImage في الصفحة). */
        void onWhatsAppImage(String rxId);

        /** «نص واتساب» — بيظهر وقت التعديل بس (waRx في الصفحة). */
        void onWhatsAppText(String rxId);

        /**
         * «+ إضافة «X» لقائمة الأدوية». الـ Lead بيضيف الاسم لقائمة الأدوية لو مش موجود
         * (وبيقارن بالحروف الصغيرة من غير مسافات زيادة، زي 5058)، وبيطبع T_ADDED_TO_LIST
         * لو الاسم جديد بس. الشاشة بعدها بتحط الاسم في الخانة وبتروح للجرعة.
         */
        void onAddDrug(String name);
    }

    /** اللي بيتسلّم لـ onSave — نفس الحقول اللي الصفحة بتحفظها (5760). */
    public static final class Draft {
        public final String rxId;
        public final String patientId;
        public final String patientName;
        /** ISO yyyy-MM-dd بعد التحقق من الخانة. */
        public final String dateIso;
        public final String notes;
        /** السطور اللي فيها اسم دوا بس — زي filter(i => i.name). */
        public final List<Item> items;

        Draft(String rxId, String patientId, String patientName, String dateIso, String notes, List<Item> items) {
            this.rxId = rxId == null ? "" : rxId;
            this.patientId = patientId;
            this.patientName = patientName;
            this.dateIso = dateIso;
            this.notes = notes == null ? "" : notes;
            this.items = items;
        }

        public boolean isNew() {
            return rxId.isEmpty();
        }
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  PALETTE — نفس ألوان styles.css، بالفاتح والغامق.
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

    public static View create(Context ctx, Data data, Actions actions) {
        return create(ctx, data, actions, false);
    }

    /**
     * بترجع LinearLayout بارتفاع المحتوى (زي باقي شاشات الصفحة). الـ host هو اللي
     * بيحطها في ScrollView بيملا الشاشة (U.scroll).
     */
    public static View create(Context ctx, Data data, Actions actions, boolean night) {
        return new Screen(ctx, data, actions, night).root();
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  SCREEN
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    private static final class Row {
        String name = "";
        String dose = "";
        LinearLayout holder;
        EditText nameInput;
        EditText doseInput;
        LinearLayout sugBox;
    }

    private static final class Screen {

        private final Context ctx;
        private final Data data;
        private final Actions actions;
        private final Palette p;
        private final boolean isNew;

        private LinearLayout root;
        private LinearLayout rowsBox;

        private EditText patientInput;
        private TextView patientClear;
        private LinearLayout patientSugBox;
        private String patientId;
        private String patientName;
        /** بيمنع الـ watcher من تفريغ المريض وقت ما إحنا اللي بنكتب الاسم في الخانة. */
        private boolean suppressPatientClear;

        private EditText dateInput;
        private String dateIso;

        private EditText notesInput;

        private final List<Row> rows = new ArrayList<Row>();

        Screen(Context ctx, Data data, Actions actions, boolean night) {
            this.ctx = ctx;
            this.data = data;
            this.actions = actions;
            this.p = night ? Palette.dark() : Palette.light();
            this.isNew = data.rxId() == null || data.rxId().trim().isEmpty();
            this.patientId = data.patientId() == null ? "" : data.patientId().trim();
            this.patientName = data.patientName() == null ? "" : data.patientName();
            String d = data.dateIso() == null ? "" : data.dateIso().trim();
            this.dateIso = d.isEmpty() ? todayISO() : d;
            if (!patientId.isEmpty() && patientName.trim().isEmpty()) {
                List<Patient> all = data.patients();
                if (all != null) {
                    for (Patient pt : all) {
                        if (pt != null && patientId.equals(pt.id())) {
                            this.patientName = pt.name() == null ? "" : pt.name();
                            break;
                        }
                    }
                }
            }
        }

        /* ─────────────────────────────  الهيكل  ───────────────────────────── */

        View root() {
            root = new LinearLayout(ctx);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            root.setBackgroundColor(p.bg);
            root.setPadding(dp(14), dp(14), dp(14), dp(18));
            root.setLayoutParams(new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            root.addView(header());
            root.addView(card());
            return root;
        }

        /** .page-head — زرار رجوع + العنوان (2419–2423). */
        private View header() {
            LinearLayout head = new LinearLayout(ctx);
            head.setOrientation(LinearLayout.HORIZONTAL);
            head.setGravity(Gravity.CENTER_VERTICAL);
            head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            head.setPadding(0, 0, 0, dp(14));

            TextView back = smallButton(T_BACK, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions.onBack();
                }
            });
            head.addView(back);

            String title = isNew ? T_NEW : T_BACK_TO + patientName;
            TextView h1 = text(title, 18.75f, p.text, true);
            h1.setPadding(dp(12), 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(12), 0, 0, 0);
            h1.setLayoutParams(lp);
            head.addView(h1);

            View spacer = new View(ctx);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
            head.addView(spacer);
            return head;
        }

        /** .card — كارت النموذج (2424). */
        private View card() {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.setBackground(roundRect(p.surface, 16, p.line));
            box.setPadding(dp(16), dp(16), dp(16), dp(16));
            box.setElevation(dp(1.5f));

            /* صف المريض + التاريخ (.field-row: عمودين) */
            LinearLayout fieldRow = new LinearLayout(ctx);
            fieldRow.setOrientation(LinearLayout.HORIZONTAL);
            fieldRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            fieldRow.setBaselineAligned(false);

            LinearLayout patientField = field(L_PATIENT);
            patientField.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            patientField.addView(patientPicker());
            patientSugBox = suggestionBox();
            patientField.addView(patientSugBox);
            fieldRow.addView(patientField);

            LinearLayout dateField = field(L_DATE);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(128),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMargins(dp(10), 0, 0, 0);
            dateField.setLayoutParams(dlp);
            dateField.addView(datePicker());
            fieldRow.addView(dateField);

            box.addView(fieldRow);

            /* «الأدوية» + «+ دواء» (2431–2432) */
            LinearLayout drugsHead = new LinearLayout(ctx);
            drugsHead.setOrientation(LinearLayout.HORIZONTAL);
            drugsHead.setGravity(Gravity.CENTER_VERTICAL);
            drugsHead.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            drugsHead.setPadding(0, dp(6), 0, dp(6));

            TextView drugsLabel = text(L_DRUGS, 12.3f, p.text, true);
            drugsHead.addView(drugsLabel);

            View gap = new View(ctx);
            gap.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
            drugsHead.addView(gap);

            drugsHead.addView(smallButton(B_ADD_DRUG, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    addRow("", "");
                }
            }));
            box.addView(drugsHead);

            /* سطور الدوا (#rxItems) */
            rowsBox = new LinearLayout(ctx);
            rowsBox.setOrientation(LinearLayout.VERTICAL);
            rowsBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.addView(rowsBox);

            /* الملاحظات (2437–2438) */
            LinearLayout notesField = field(L_NOTES);
            notesField.setPadding(0, dp(12), 0, 0);
            notesInput = input(H_NOTES);
            notesInput.setSingleLine(false);
            notesInput.setMinLines(2);
            notesInput.setGravity(Gravity.TOP | Gravity.START);
            notesInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            notesInput.setText(data.notes() == null ? "" : data.notes());
            notesInput.setMinHeight(dp(74));
            notesField.addView(notesInput);
            box.addView(notesField);

            /* الأزرار (2440–2446) — الصفحة سطر بيلفّ؛ هنا سطر للحفظ وسطر لأزرار الروشتة المحفوظة */
            LinearLayout saveRow = new LinearLayout(ctx);
            saveRow.setOrientation(LinearLayout.HORIZONTAL);
            saveRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            saveRow.setPadding(0, dp(10), 0, 0);
            TextView saveBtn = button(B_SAVE, true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    save();
                }
            });
            saveBtn.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            saveRow.addView(saveBtn);
            box.addView(saveRow);

            if (!isNew) {
                LinearLayout extra = new LinearLayout(ctx);
                extra.setOrientation(LinearLayout.HORIZONTAL);
                extra.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
                extra.setPadding(0, dp(8), 0, 0);

                /* [أيقونة] print — الصفحة بتحط أيقونة طباعة قبل «طباعة» */
                extra.addView(button(B_PRINT, false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.onPrint(data.rxId());
                    }
                }));
                /* [أيقونة] whatsapp — الصفحة بتحط أيقونة واتساب قبل «روشتة على صورة واتساب» */
                extra.addView(button(B_IMAGE, true, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.onWhatsAppImage(data.rxId());
                    }
                }));
                extra.addView(button(B_WA_TEXT, false, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.onWhatsAppText(data.rxId());
                    }
                }));
                box.addView(extra);
            }

            TextView hint = text(HINT_IMAGE, 11.7f, p.muted, false);
            hint.setPadding(0, dp(8), 0, 0);
            hint.setLineSpacing(dp(2), 1f);
            box.addView(hint);

            /* السطور */
            List<Item> items = data.items();
            if (items == null || items.isEmpty()) {
                addRow("", "");
            } else {
                for (Item it : items) {
                    addRow(it == null ? "" : it.name(), it == null ? "" : it.dose());
                }
            }
            return box;
        }

        /* ─────────────────────────────  المريض  ───────────────────────────── */

        /** .pat-pick — خانة بحث + ✕ + قائمة (3377–3390). */
        private View patientPicker() {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.HORIZONTAL);
            box.setGravity(Gravity.CENTER_VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

            patientInput = input(H_PATIENT);
            patientInput.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            patientInput.setText(patientId.isEmpty() ? "" : patientName);
            patientInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    /* أي كتابة بتفضّي المريض المختار وتظهر الـ ✕ (6312–6316) */
                    if (suppressPatientClear) return;
                    patientId = "";
                    patientClear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                    patientSuggestions(s.toString());
                }
            });
            box.addView(patientInput);

            patientClear = new TextView(ctx);
            patientClear.setText("✕");
            patientClear.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            patientClear.setTextColor(p.muted);
            patientClear.setGravity(Gravity.CENTER);
            patientClear.setTypeface(tf(false));
            patientClear.setPadding(dp(8), dp(4), dp(8), dp(4));
            patientClear.setContentDescription("مسح المريض");
            patientClear.setVisibility(patientId.isEmpty() ? View.GONE : View.VISIBLE);
            patientClear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    patientId = "";
                    patientName = "";
                    suppressPatientClear = true;
                    patientInput.setText("");
                    suppressPatientClear = false;
                    patientClear.setVisibility(View.GONE);
                    hide(patientSugBox);
                    patientInput.requestFocus();
                }
            });
            box.addView(patientClear);
            return box;
        }

        private void patientSuggestions(String raw) {
            if (patientSugBox == null) return;
            String q = raw == null ? "" : raw.trim().toLowerCase(Locale.US);
            if (q.isEmpty()) {
                hide(patientSugBox);
                return;
            }
            List<Patient> all = data.patients();
            List<Patient> hits = new ArrayList<Patient>();
            if (all != null) {
                for (Patient pt : all) {
                    if (pt == null) continue;
                    String nm = pt.name() == null ? "" : pt.name().toLowerCase(Locale.US);
                    String ph = pt.phone() == null ? "" : pt.phone();
                    if (nm.contains(q) || ph.contains(q)) hits.add(pt);
                    if (hits.size() >= SUGGESTIONS_MAX) break;
                }
            }
            patientSugBox.removeAllViews();
            if (hits.isEmpty()) {
                TextView empty = text(T_NO_PATIENT_HITS, 12.75f, p.muted, false);
                empty.setPadding(dp(12), dp(10), dp(12), dp(10));
                patientSugBox.addView(empty);
                show(patientSugBox);
                return;
            }
            for (int i = 0; i < hits.size(); i++) {
                patientSugBox.addView(patientHit(hits.get(i), i > 0));
            }
            show(patientSugBox);
        }

        /** سطر نتيجة مريض: الاسم، وبعده الرقم والرصيد (3395–3406). */
        private View patientHit(final Patient pt, boolean withRule) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setBackground(itemBg());
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            TextView name = text(pt.name() == null ? "" : pt.name(), 14.25f, p.text, true);
            row.addView(name);

            LinearLayout meta = new LinearLayout(ctx);
            meta.setOrientation(LinearLayout.HORIZONTAL);
            meta.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            meta.setPadding(0, dp(3), 0, 0);

            String phone = pt.phone() == null ? "" : pt.phone().trim();
            TextView ph = text(phone.isEmpty() ? T_NO_PHONE : phone, 11.7f,
                    phone.isEmpty() ? p.muted : p.muted, false);
            if (!phone.isEmpty()) ph.setTextDirection(View.TEXT_DIRECTION_LTR);
            meta.addView(ph);

            TextView bal;
            double b = pt.balance();
            if (b > 0.001) {
                bal = text(T_DUE + money(b), 11.7f, p.danger, false);
            } else if (b < -0.001) {
                bal = text(T_CREDIT + money(Math.abs(b)), 11.7f, p.ok, false);
            } else {
                bal = text(T_SETTLED, 11.7f, p.muted, false);
            }
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.setMargins(dp(8), 0, 0, 0);
            bal.setLayoutParams(blp);
            meta.addView(bal);
            row.addView(meta);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    patientId = pt.id() == null ? "" : pt.id();
                    patientName = pt.name() == null ? "" : pt.name();
                    suppressPatientClear = true;
                    patientInput.setText(patientName);
                    suppressPatientClear = false;
                    patientClear.setVisibility(View.VISIBLE);
                    hide(patientSugBox);
                }
            });
            if (withRule) {
                LinearLayout wrap = new LinearLayout(ctx);
                wrap.setOrientation(LinearLayout.VERTICAL);
                View rule = new View(ctx);
                rule.setBackgroundColor(p.line);
                rule.setLayoutParams(new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
                wrap.addView(rule);
                wrap.addView(row);
                return wrap;
            }
            return row;
        }

        /* ─────────────────────────────  التاريخ  ───────────────────────────── */

        /** dd/MM/yyyy في خانة LTR، والقيمة الحقيقية محفوظة ISO (2428–2430). */
        private View datePicker() {
            dateInput = input(H_DATE);
            dateInput.setTextDirection(View.TEXT_DIRECTION_LTR);
            dateInput.setGravity(Gravity.CENTER_VERTICAL | Gravity.LEFT);
            dateInput.setInputType(InputType.TYPE_CLASS_PHONE);
            dateInput.setText(dmy(dateIso));
            dateInput.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    inputFocus(dateInput, has);
                    if (!has) commitDate();
                }
            });
            return dateInput;
        }

        /** نفس معالج dateText (6230–6241): لو مش مظبوط توست ويرجع للتاريخ المحفوظ. */
        private boolean commitDate() {
            String typed = dateInput.getText() == null ? "" : dateInput.getText().toString().trim();
            String iso = parseDmy(typed);
            if (iso == null) {
                toast(T_BAD_DATE);
                dateInput.setText(dmy(dateIso));
                return false;
            }
            dateIso = iso;
            dateInput.setText(dmy(iso));
            return true;
        }

        /* ─────────────────────────────  سطر الدوا  ───────────────────────────── */

        private void addRow(String name, String dose) {
            final Row r = new Row();
            r.name = name == null ? "" : name;
            r.dose = dose == null ? "" : dose;

            LinearLayout holder = new LinearLayout(ctx);
            holder.setOrientation(LinearLayout.VERTICAL);
            holder.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            holder.setPadding(0, 0, 0, dp(8));

            /* السطر الأول: كومبو اسم الدوا بعرض كامل (2452) */
            r.nameInput = input(H_DRUG);
            r.nameInput.setText(r.name);
            r.nameInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    r.name = s.toString();
                    drugSuggestions(r, s.toString());
                }
            });
            holder.addView(r.nameInput);

            r.sugBox = suggestionBox();
            holder.addView(r.sugBox);

            /* السطر التاني: الجرعة + «مسح» (2453–2457) */
            LinearLayout line2 = new LinearLayout(ctx);
            line2.setOrientation(LinearLayout.HORIZONTAL);
            line2.setGravity(Gravity.CENTER_VERTICAL);
            line2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            line2.setPadding(0, dp(8), 0, 0);

            r.doseInput = input(H_DOSE);
            r.doseInput.setText(r.dose);
            r.doseInput.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            r.doseInput.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void onTextChanged(CharSequence s, int a, int b, int c) {
                }

                @Override
                public void afterTextChanged(Editable s) {
                    r.dose = s.toString();
                }
            });
            line2.addView(r.doseInput);

            /* [أيقونة] trash — الصفحة بتحط سلة مهملات قبل «مسح» */
            TextView del = smallButton(B_DEL_ROW, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    deleteRow(r);
                }
            });
            del.setContentDescription(CD_DEL_ROW);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.setMargins(dp(8), 0, 0, 0);
            del.setLayoutParams(dlp);
            line2.addView(del);

            holder.addView(line2);

            r.holder = holder;
            rows.add(r);
            rowsBox.addView(holder);
        }

        /**
         * «مسح» (5079–5090): لو فيه أكتر من سطر، السطر بيتشال. لو ده آخر سطر، بيتفضّى
         * وبيفضل مكانه عشان يبقى قدامه سطر يكتب فيه — مش بيتشال.
         */
        private void deleteRow(Row r) {
            if (rows.size() > 1) {
                rows.remove(r);
                rowsBox.removeView(r.holder);
                return;
            }
            r.name = "";
            r.dose = "";
            r.nameInput.setText("");
            r.doseInput.setText("");
            hide(r.sugBox);
            r.nameInput.requestFocus();
        }

        private void drugSuggestions(final Row r, String raw) {
            if (r.sugBox == null) return;
            String trimmed = raw == null ? "" : raw.trim();
            String q = trimmed.toLowerCase(Locale.US);
            List<Drug> all = data.drugs();
            if (all == null) all = Collections.emptyList();

            List<Drug> hits = new ArrayList<Drug>();
            for (Drug d : all) {
                if (d == null) continue;
                String nm = d.name() == null ? "" : d.name().toLowerCase(Locale.US);
                if (q.isEmpty() || nm.contains(q)) hits.add(d);
                if (hits.size() >= SUGGESTIONS_MAX) break;
            }

            boolean exact = false;
            for (Drug d : all) {
                if (d == null) continue;
                String nm = d.name() == null ? "" : d.name().trim().toLowerCase(Locale.US);
                if (nm.equals(q)) {
                    exact = true;
                    break;
                }
            }

            r.sugBox.removeAllViews();
            int n = 0;
            for (int i = 0; i < hits.size(); i++) {
                r.sugBox.addView(drugHit(r, hits.get(i), n++ > 0));
            }
            if (!trimmed.isEmpty() && !exact) {
                r.sugBox.addView(addToListRow(r, trimmed, n > 0));
                n++;
            }
            if (n == 0) {
                hide(r.sugBox);
            } else {
                show(r.sugBox);
            }
        }

        /** اقتراح دوا: الاسم + الجرعة أو «من غير جرعة محفوظة» (6339–6341). */
        private View drugHit(final Row r, final Drug d, boolean withRule) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setBackground(itemBg());
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            row.addView(text(d.name() == null ? "" : d.name(), 14.25f, p.text, true));
            String dose = d.dose() == null ? "" : d.dose().trim();
            TextView sub = text(dose.isEmpty() ? T_NO_SAVED_DOSE : dose, 11.7f, p.muted, false);
            sub.setPadding(0, dp(3), 0, 0);
            row.addView(sub);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    pickDrug(r, d);
                }
            });
            return withRule ? withRule(row) : row;
        }

        /**
         * rxPickDrug (5043–5054): الاسم بيتحط دايمًا، والجرعة بتتحط **لو الخانة فاضية بس**
         * ومفيش جرعة محفوظة للدوا. وبعدها لو الجرعة لسه فاضية، الفوكس بيروحلها.
         */
        private void pickDrug(Row r, Drug d) {
            String name = d.name() == null ? "" : d.name();
            r.nameInput.setText(name);
            r.name = name;
            String savedDose = d.dose() == null ? "" : d.dose();
            String current = r.doseInput.getText() == null ? "" : r.doseInput.getText().toString();
            if (current.trim().isEmpty() && !savedDose.isEmpty()) {
                r.doseInput.setText(savedDose);
                r.dose = savedDose;
            }
            hide(r.sugBox);
            if (r.doseInput.getText() == null || r.doseInput.getText().toString().trim().isEmpty()) {
                r.doseInput.requestFocus();
            }
        }

        /** «+ إضافة «X» لقائمة الأدوية» (6343). */
        private View addToListRow(final Row r, final String name, boolean withRule) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            row.setBackground(itemBg());
            row.setPadding(dp(12), dp(10), dp(12), dp(10));

            TextView main = text(T_ADD_TO_LIST + name + T_ADD_TO_LIST_END, 14.25f, p.primary2, true);
            row.addView(main);
            TextView sub = text(T_ADD_TO_LIST_SUB, 11.7f, p.muted, false);
            sub.setPadding(0, dp(3), 0, 0);
            row.addView(sub);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    /* rxAddDrug (5055–5077): الاسم بيتحط في الخانة، والقائمة بتتخفي، والفوكس للجرعة */
                    String nm = name.trim();
                    r.nameInput.setText(nm);
                    r.name = nm;
                    hide(r.sugBox);
                    r.doseInput.requestFocus();
                    actions.onAddDrug(nm);
                }
            });
            return withRule ? withRule(row) : row;
        }

        /* ─────────────────────────────  الحفظ  ───────────────────────────── */

        /** rx handler (5747–5769). */
        private void save() {
            if (patientId == null || patientId.trim().isEmpty()) {
                toast(T_PICK_PATIENT);
                return;
            }
            if (!commitDate()) return;

            List<Item> items = new ArrayList<Item>();
            for (Row r : rows) {
                String nm = r.nameInput.getText() == null ? "" : r.nameInput.getText().toString().trim();
                String ds = r.doseInput.getText() == null ? "" : r.doseInput.getText().toString().trim();
                if (nm.isEmpty()) continue;
                items.add(new SavedItem(nm, ds));
            }
            if (items.isEmpty()) {
                toast(T_NEED_DRUG);
                return;
            }
            String notes = notesInput.getText() == null ? "" : notesInput.getText().toString().trim();
            actions.onSave(new Draft(data.rxId(), patientId, patientName, dateIso, notes, items));
        }

        /* ─────────────────────────────  أدوات صغيرة  ───────────────────────────── */

        private LinearLayout field(String label) {
            LinearLayout f = new LinearLayout(ctx);
            f.setOrientation(LinearLayout.VERTICAL);
            f.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            TextView l = text(label, 12.3f, p.muted, true);
            l.setPadding(0, 0, 0, dp(5));
            f.addView(l);
            return f;
        }

        private EditText input(String hint) {
            final EditText e = new EditText(ctx);
            e.setHint(hint);
            e.setHintTextColor(p.muted);
            e.setTextColor(p.text);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
            e.setTypeface(tf(false));
            e.setSingleLine(true);
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setPadding(dp(12), dp(10), dp(12), dp(10));
            e.setBackground(roundRect(p.surface2, 11, p.line));
            e.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean has) {
                    inputFocus(e, has);
                }
            });
            return e;
        }

        private void inputFocus(EditText e, boolean has) {
            if (e == null) return;
            e.setBackground(has ? roundRect(p.surface, 11, p.primary) : roundRect(p.surface2, 11, p.line));
        }

        private LinearLayout suggestionBox() {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            box.setBackground(roundRect(p.surface, 12, p.line));
            box.setElevation(dp(2));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, dp(4), 0, 0);
            box.setLayoutParams(lp);
            box.setVisibility(View.GONE);
            return box;
        }

        private void show(View v) {
            if (v != null) v.setVisibility(View.VISIBLE);
        }

        private void hide(View v) {
            if (v == null) return;
            v.setVisibility(View.GONE);
            if (v instanceof LinearLayout) ((LinearLayout) v).removeAllViews();
        }

        private View withRule(View content) {
            LinearLayout wrap = new LinearLayout(ctx);
            wrap.setOrientation(LinearLayout.VERTICAL);
            wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            View rule = new View(ctx);
            rule.setBackgroundColor(p.line);
            rule.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
            wrap.addView(rule);
            wrap.addView(content);
            return wrap;
        }

        private android.graphics.drawable.Drawable itemBg() {
            return roundRectDrawable(p.surface, 0, 0);
        }

        private TextView text(String s, float size, int color, boolean bold) {
            TextView t = new TextView(ctx);
            t.setText(s);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
            t.setTextColor(color);
            t.setTypeface(tf(bold));
            t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            return t;
        }

        /** .btn — الأساسي أخضر، والـ ghost أبيض بحدود (103–114). */
        private TextView button(String label, boolean primary, View.OnClickListener l) {
            TextView b = new TextView(ctx);
            b.setText(label);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.8f);
            b.setTypeface(tf(true));
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(16), dp(10), dp(16), dp(10));
            if (primary) {
                b.setTextColor(Skin.SURFACE);
                b.setBackground(roundRect(p.primary, 12, p.primary));
            } else {
                b.setTextColor(p.text);
                b.setBackground(roundRect(p.surface, 12, p.line));
            }
            b.setOnClickListener(l);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(0, 0, dp(8), 0);
            b.setLayoutParams(lp);
            return b;
        }

        /** .btn.sm — للأزرار الصغيرة («‹ الروشتات»، «+ دواء»، «مسح»). */
        private TextView smallButton(String label, boolean primary, View.OnClickListener l) {
            TextView b = new TextView(ctx);
            b.setText(label);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.3f);
            b.setTypeface(tf(true));
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(11), dp(6), dp(11), dp(6));
            if (primary) {
                b.setTextColor(Skin.SURFACE);
                b.setBackground(roundRect(p.primary, 10, p.primary));
            } else {
                b.setTextColor(p.text);
                b.setBackground(roundRect(p.surface, 10, p.line));
            }
            b.setOnClickListener(l);
            return b;
        }

        private GradientDrawable roundRect(int fill, float radiusDp, int stroke) {
            return roundRectDrawable(fill, radiusDp, stroke);
        }

        private GradientDrawable roundRectDrawable(int fill, float radiusDp, int stroke) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setColor(fill);
            if (radiusDp > 0) d.setCornerRadius(dp(radiusDp));
            if (stroke != 0) d.setStroke(Math.max(1, dp(1)), stroke);
            return d;
        }

        private Typeface tf(boolean bold) {
            try {
                String name = bold ? "fonts/Cairo-Bold.ttf" : "fonts/Cairo-Regular.ttf";
                return Typeface.createFromAsset(ctx.getAssets(), name);
            } catch (Exception e) {
                return bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
            }
        }

        private int dp(float v) {
            return Math.round(v * ctx.getResources().getDisplayMetrics().density);
        }

        private void toast(String msg) {
            if (ctx == null) return;
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show();
        }
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  حاجات صغيرة على مستوى الكلاس
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    /** السطر اللي بيتسلّم للحفظ — Item بسيط. */
    private static final class SavedItem implements Item {
        private final String name;
        private final String dose;

        SavedItem(String name, String dose) {
            this.name = name;
            this.dose = dose;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String dose() {
            return dose;
        }
    }

    /** 1500.0 → "1,500 ج.م" — نفس تنسيق الصفحة (money() في app.js). */
    public static String money(double v) {
        double r = Math.round(v * 100.0) / 100.0;
        String n;
        if (Math.abs(r - Math.rint(r)) < 0.001) {
            n = String.format(Locale.US, "%,d", (long) Math.rint(r));
        } else {
            n = String.format(Locale.US, "%,.2f", r);
        }
        return n + " ج.م";
    }

    /** dd/MM/yyyy من ISO — الصفحة بتكتب التاريخ رقمي (dmy في app.js). */
    public static String dmy(String iso) {
        String t = iso == null ? "" : iso;
        if (t.length() < 10) return t;
        return t.substring(8, 10) + "/" + t.substring(5, 7) + "/" + t.substring(0, 4);
    }

    public static String todayISO() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    /** parseDMY (89–97): يوم/شهر/سنة بفواصل / - . → ISO، أو null. */
    public static String parseDmy(String txt) {
        if (txt == null) return null;
        String t = txt.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d{1,2})[\\/\\-.](\\d{1,2})[\\/\\-.](\\d{4})$")
                .matcher(t);
        if (!m.matches()) return null;
        int d, mo, y;
        try {
            d = Integer.parseInt(m.group(1));
            mo = Integer.parseInt(m.group(2));
            y = Integer.parseInt(m.group(3));
        } catch (Exception e) {
            return null;
        }
        if (d < 1 || d > 31 || mo < 1 || mo > 12 || y < 2000 || y > 2100) return null;
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setLenient(false);
        c.set(y, mo - 1, d, 12, 0, 0);
        c.set(java.util.Calendar.MILLISECOND, 0);
        try {
            c.getTime();
        } catch (Exception e) {
            return null;
        }
        return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d);
    }
}
