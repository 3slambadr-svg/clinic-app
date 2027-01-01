// ═══════════════════════════════════════════════════════════════════════════
//  ملف مريض - #/patient
//  شاشة أندرويد نيتف مطابقة لصفحة العيادة (https://3slambadr-svg.github.io/clinic-app/)
//
//  المصدر: styles.css + app.js بتاع الصفحة نفسها (النسخة اللي شغالة 22/12/2026)،
//  مش تخمين من صورة. كل لون ومقاس ونص هنا مأخوذ من هناك حرفيًا.
//
//  الباكدج: com.drbadr.clinic · Activity عادية (مش AppCompatActivity) · minSdk 26 / targetSdk 34
//  الملف مش بيستخدم AndroidX ولا Compose ولا أي مكتبة: Activity عادية + Views مبرمجة.
//  خط Cairo: assets/fonts/Cairo-Regular|SemiBold|Bold|ExtraBold.ttf.
//  ولو الشل فيه U.cairo(ctx, bold) الليد يوصّلها بسطر واحد قبل فتح الشاشة:
//      PatientActivity.fontProvider = new PatientActivity.FontProvider() {
//          public Typeface get(Context c, boolean bold) { return U.cairo(c, bold); }
//      };
//  (ساعتها بيسيب تحميل الـ assets ويروح على U مباشرة، والنظام لو الاتنين مش موجودين).
//
//  ── الشكل العام للشاشة (من فوق لتحت، زي الصفحة بالحرف) ──────────────────
//  1) صف الهيد: «‹ المرضى» + اسم المريض + زرار واتساب + «تعديل الفلوس» +
//     «تعديل البيانات» + «مسح الملف بالكامل» (الترتيب ده هو ترتيب الـ DOM في الصفحة).
//  2) ٣ مربعات فلوس: «خدمات الزيارة الحالية» / «متأخر من قبل» / «المتبقي عليه»
//     (على الموبايل الصفحة بتعرضهم 2 في السطر - فالتالت بينزل لوحده تحت).
//  3) كارت الأزرار: «+ زيارة / خدمة» / «+ دفعة» / «+ خصم» / «تعديل الفلوس» /
//     «+ متابعة» / «+ روشتة» + سطر العنوان 📍 وسطر الملاحظات 📝 لما يكونوا موجودين.
//  4) كارت «كشف الحساب»: عنوان + بادج «عليه X ج.م» + شرح + آخر ١٥ سطر (التاريخ/البيان/المبلغ/الرصيد بعدها).
//  5) كارت التابات: الزيارات / المدفوعات / الخصومات / المتابعات / الروشتات + جدول كل تاب.
//
//  ── الحاجات اللي الشاشة دي مش بتعملها (بره الباكدج، الليد يوصّلها) ───────
//  • كارت «متابعة قائمة» اللي بييجي بعد التابات في الصفحة - بيستخدم نفس كارت المتابعة
//    بتاع الرئيسية (fuCard). الشاشة دي بتسيب مكانه للليد.
//  • التوب بار والسايد دراور والبوتوم بار: دول شل التطبيق، مش الشاشة.
//
//  ── الدوال اللي الليد يستبدلها بـ Skin ────────────────────────────────────
//  كل الدوال دي في آخر الملف، وكلها مقصورة على اللون/الخط/الشكل:
//    Palette.light()/dark()  ← ألوان الهوية (Skin.colors)
//    pageTitle(s)            ← عنوان الصفحة 17.6/20sp (Skin.pageTitle)
//    typeface(weight)        ← خط Cairo (Skin.typeface أو U.cairo عبر fontProvider)
//    dp(v)                   ← تحويل المقاسات (Skin.dp)
//    card()                  ← شكل الكارت (Skin.card)
//    button(label, style)    ← شكل الأزرار الخمسة (Skin.button)
//    pill(text, tone)        ← البادجات (Skin.pill)
//    money(v) / num(v)       ← تنسيق الفلوس (Skin.money)
//    dmy(iso) / fmtDM(iso)   ← التواريخ أرقام (Skin.dates)
//    whatsAppButton()        ← زرار الواتساب الأخضر (Skin.whatsApp)
//    trashIcon()             ← أيقونة الحذف (Skin.icon)
// ═══════════════════════════════════════════════════════════════════════════

package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

public class PatientActivity extends BaseActivity {

    // ═══════════════════════════════════════════════════════════════════════
    //  عقد البيانات - الشاشة بتقرا من هنا بس. مفيش ولا سطر بيانات جوه الشاشة.
    // ═══════════════════════════════════════════════════════════════════════

    /** اللي الشاشة محتاجاه عن مريض واحد. الليد يعملها كلاس بيقرا من مخزن التطبيق. */
    public interface PatientData {

        // ── هوية المريض ──────────────────────────────────────────────────
        String id();

        String name();

        /** رقم الموبايل. سيبها "" لو مفيش - ساعتها زرار الواتساب بيختفي (زي الصفحة). */
        String phone();

        /** العنوان. "" = مفيش سطر عنوان. */
        String address();

        /** ملاحظات الملف. "" = مفيش سطر ملاحظات. */
        String notes();

        // ── الصلاحيات (الصفحة بتخفي كل حاجة فلوس عن غير المدير) ───────────
        /** بيظهر مربعات الفلوس وأزرار الدفع/الخصم/تعديل الفلوس وتابات المدفوعات والخصومات. */
        boolean canSeeMoney();

        /** بيظهر «مسح الملف بالكامل» وأيقونات الحذف في الجداول. */
        boolean canDelete();

        // ── مربعات الفلوس التلاتة ────────────────────────────────────────
        /** «خدمات الزيارة الحالية» = صافي آخر زيارة (إجمالي خدماتها − خصمها). */
        double currentVisitNet();

        /** تاريخ آخر زيارة بصيغة ISO (yyyy-MM-dd) أو "" لو مفيش زيارات. */
        String currentVisitDate();

        /** خصم آخر زيارة (0 لو مفيش). */
        double currentVisitDiscount();

        /** هل فيه زيارات مسجلة؟ (لو لأ، الصفحة بتطلع زرار «+ زيارة / خدمة» عريض فوق). */
        boolean hasVisits();

        /** «متأخر من قبل» = اللي باقي من زيارات قديمة قبل آخر زيارة. */
        double carried();

        /** رصيد الملف كله. موجب = عليه، سالب = ليه، صفر = مسدد. */
        double balance();

        // ── كشف الحساب (آخر ١٥ سطر بتتعرض) ───────────────────────────────
        /** من الأقدم للأحدث؛ الشاشة بتاخد آخر ١٥. */
        List<LedgerLine> ledger();

        // ── التابات الخمسة ───────────────────────────────────────────────
        List<VisitRow> visits();

        List<PaymentRow> payments();

        /** خصومات متعلقة بزيارة معينة (بتظهر في تاب الخصومات في جدول لوحده). */
        List<VisitDiscountRow> visitDiscounts();

        /** خصومات على الملف نفسه (مش على زيارة). */
        List<DiscountRow> discounts();

        double visitDiscountTotal();

        double discountTotal();

        List<FollowUpRow> followUps();

        List<RxRow> prescriptions();
    }

    /** سطر في كشف الحساب. */
    public static final class LedgerLine {
        public static final int KIND_VISIT = 0;
        public static final int KIND_PAY = 1;
        public static final int KIND_DISC = 2;

        public final String date;      // ISO
        public final String label;     // البيان
        public final String sub;       // سطر صغير تحت البيان (خصم على زيارة) أو null
        public final int kind;         // KIND_VISIT / KIND_PAY / KIND_DISC
        public final double amount;
        public final double balance;   // الرصيد بعد السطر

        public LedgerLine(String date, String label, String sub, int kind, double amount, double balance) {
            this.date = date;
            this.label = label;
            this.sub = sub;
            this.kind = kind;
            this.amount = amount;
            this.balance = balance;
        }
    }

    /** صف في تاب الزيارات. */
    public static final class VisitRow {
        public final String id;
        public final String date;        // ISO
        public final String services;    // أسماء الخدمات مفصولة بـ « · » أو ""
        public final double price;       // السعر المعروض (بعد الخصم)
        public final double paid;        // اتدفع
        public final double gross;       // إجمالي الخدمات قبل الخصم
        public final double discount;    // خصم الزيارة
        public final String notes;

        public VisitRow(String id, String date, String services, double price, double paid,
                        double gross, double discount, String notes) {
            this.id = id;
            this.date = date;
            this.services = services;
            this.price = price;
            this.paid = paid;
            this.gross = gross;
            this.discount = discount;
            this.notes = notes;
        }
    }

    /** صف في تاب المدفوعات. */
    public static final class PaymentRow {
        public final String id;
        public final String date;
        public final double amount;
        public final String method;   // «كاش» الافتراضي
        public final String note;

        public PaymentRow(String id, String date, double amount, String method, String note) {
            this.id = id;
            this.date = date;
            this.amount = amount;
            this.method = method;
            this.note = note;
        }
    }

    /** خصم على زيارة (تاب الخصومات، الجدول الأول). */
    public static final class VisitDiscountRow {
        public final String date;
        public final double discount;
        public final String services;
        public final double gross;

        public VisitDiscountRow(String date, double discount, String services, double gross) {
            this.date = date;
            this.discount = discount;
            this.services = services;
            this.gross = gross;
        }
    }

    /** خصم على الملف نفسه (تاب الخصومات، الجدول التاني). */
    public static final class DiscountRow {
        public final String id;
        public final String date;
        public final double amount;
        public final String note;

        public DiscountRow(String id, String date, double amount, String note) {
            this.id = id;
            this.date = date;
            this.amount = amount;
            this.note = note;
        }
    }

    /** صف في تاب المتابعات. */
    public static final class FollowUpRow {
        public static final int STATE_WAITING = 0;
        public static final int STATE_DONE = 1;
        public static final int STATE_CANCELLED = 2;

        public final String date;
        public final String note;        // «متابعة» لو فاضي
        public final String everyLabel;  // «كل يومين» … من إعدادات التكرار
        public final int missedCount;
        public final int state;

        public FollowUpRow(String date, String note, String everyLabel, int missedCount, int state) {
            this.date = date;
            this.note = note;
            this.everyLabel = everyLabel;
            this.missedCount = missedCount;
            this.state = state;
        }
    }

    /** صف في تاب الروشتات. */
    public static final class RxRow {
        public final String id;
        public final String date;
        public final String items;   // أسماء الأدوية مفصولة بـ « · »

        public RxRow(String id, String date, String items) {
            this.id = id;
            this.date = date;
            this.items = items;
        }
    }

    /** مصدر البيانات: الليد بيوصّله مرة واحدة عند بداية التطبيق. */
    public interface DataSource {
        PatientData load(String patientId);
    }

    /** كل الأفعال اللي الشاشة بتطلبها من التطبيق. */
    public interface Listener {
        void backToPatients();

        void addVisit(String patientId);

        void addPayment(String patientId);

        void addDiscount(String patientId);

        void editMoney(String patientId);

        void addFollowUp(String patientId);

        void newPrescription(String patientId);

        void editPatient(String patientId);

        void deletePatient(String patientId);

        void openWhatsApp(String patientId, String phone);

        void editDiscount(String discountId, String patientId);

        void deleteVisit(String visitId);

        void deletePayment(String paymentId);

        void deleteDiscount(String discountId);

        void printPrescription(String rxId);

        void openPrescription(String rxId);
    }

    /** لو الليد مش عايز يعمل كل الدوال: يورّث من دي ويكتب اللي محتاجه بس. */
    public static class ListenerAdapter implements Listener {
        public void backToPatients() { }

        public void addVisit(String patientId) { }

        public void addPayment(String patientId) { }

        public void addDiscount(String patientId) { }

        public void editMoney(String patientId) { }

        public void addFollowUp(String patientId) { }

        public void newPrescription(String patientId) { }

        public void editPatient(String patientId) { }

        public void deletePatient(String patientId) { }

        public void openWhatsApp(String patientId, String phone) { }

        public void editDiscount(String discountId, String patientId) { }

        public void deleteVisit(String visitId) { }

        public void deletePayment(String paymentId) { }

        public void deleteDiscount(String discountId) { }

        public void printPrescription(String rxId) { }

        public void openPrescription(String rxId) { }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الوصل بالتطبيق
    // ═══════════════════════════════════════════════════════════════════════

    public static final String EXTRA_PATIENT_ID = "patientId";

    /** الليد يظبطها مرة واحدة عند بداية التطبيق. */
    public static DataSource dataSource;

    /** الليد يظبطها مرة واحدة عند بداية التطبيق. */
    public static Listener listener;

    /** الشل يظبطها من ثيم التطبيق (زر الوضع الليلي). */
    public static boolean darkTheme = false;   // بتتظبط من Skin.dark في onCreate

    /** فتح ملف المريض — مختصر عشان باقي الشاشات تنادي مكان واحد */
    public static void open(Context context, String patientId) {
        context.startActivity(intent(context, patientId));
    }

    public static Intent intent(Context context, String patientId) {
        Intent i = new Intent(context, PatientActivity.class);
        i.putExtra(EXTRA_PATIENT_ID, patientId);
        return i;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الألوان - نفس قيم styles.css بالحرف (فاتح + ليلي)
    // ═══════════════════════════════════════════════════════════════════════

    public static final class Palette {
        public final int bg, surface, surface2, text, muted, line;
        public final int primary, primary2, primaryWeak;
        public final int accent, accentWeak, accentLine;
        public final int danger, dangerWeak, warn, warnWeak, ok, okWeak;

        private Palette(int bg, int surface, int surface2, int text, int muted, int line,
                        int primary, int primary2, int primaryWeak,
                        int accent, int accentWeak, int accentLine,
                        int danger, int dangerWeak, int warn, int warnWeak, int ok, int okWeak) {
            this.bg = bg;
            this.surface = surface;
            this.surface2 = surface2;
            this.text = text;
            this.muted = muted;
            this.line = line;
            this.primary = primary;
            this.primary2 = primary2;
            this.primaryWeak = primaryWeak;
            this.accent = accent;
            this.accentWeak = accentWeak;
            this.accentLine = accentLine;
            this.danger = danger;
            this.dangerWeak = dangerWeak;
            this.warn = warn;
            this.warnWeak = warnWeak;
            this.ok = ok;
            this.okWeak = okWeak;
        }

        public static Palette light() {
            return new Palette(
                    Skin.BG, Skin.SURFACE, Skin.SURFACE2, Skin.TEXT, Skin.MUTED, Skin.LINE,
                    Skin.PRIMARY, Skin.PRIMARY_DARK, Skin.PRIMARY_WEAK,
                    Skin.ACCENT, Skin.ACCENT_WEAK, Skin.ACCENT_LINE,
                    Skin.DANGER, Skin.DANGER_WEAK, Skin.WARN, Skin.WARN_WEAK, Skin.OK, Skin.OK_WEAK);
        }

        public static Palette dark() {
            return new Palette(
                    0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
                    0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E,
                    0xFFD9B25C, 0xFF2A2413, 0xFF4D3F1D,
                    0xFFF97066, 0xFF331A18, 0xFFF5B54A, 0xFF2F2513, 0xFF4ADE80, 0xFF12281A);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  حالة الشاشة
    // ═══════════════════════════════════════════════════════════════════════

    private Palette p;
    private String patientId;
    private PatientData data;
    private String tab = "visits";     // الزيارات افتراضيًا، زي الصفحة
    private LinearLayout root;
    private ScrollView scroller;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        Skin.statusBar(this);
        darkTheme = Skin.dark;
        super.onCreate(savedInstanceState);
        patientId = getIntent() != null ? getIntent().getStringExtra(EXTRA_PATIENT_ID) : null;
        // ملف المريض صلاحية — كارت المتابعة في الرئيسية بيفتحه مباشرة، فلازم البوّابة هنا كمان
        // ممنوع البوّابة تشتغل والمخزن فاضي (بعد ما أندرويد يقتل العملية ويرجّع الشاشة)
        if (!Store.me.isEmpty() && !Store.can("patients")) {
            U.toast(this, "ملف المريض مش ضمن صلاحياتك");
            finish();
            return;
        }
        p = darkTheme ? Palette.dark() : Palette.light();
        PatientWiring.bind(this);
        loadData();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // الفلوس بتتغير من شاشات تانية - نقرا تاني ونرسم
        loadData();
        render();
    }

    private void loadData() {
        if (dataSource != null && patientId != null) {
            data = dataSource.load(patientId);
        }
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الرسم
    // ═══════════════════════════════════════════════════════════════════════

    private void render() {
        if (data == null) {
            // مفيش مريض: شاشة فاضية بدل كراش
            LinearLayout empty = new LinearLayout(this);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setBackgroundColor(p.bg);
            TextView t = text("مفيش بيانات للمريض ده.", 15f, p.muted, 400);
            t.setPadding(dp(20), dp(40), dp(20), 0);
            empty.addView(t);
            setContentView(empty);
            return;
        }

        scroller = new ScrollView(this);
        scroller.setBackgroundColor(p.bg);
        scroller.setFillViewport(true);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        // .view{padding:14px 12px calc(104px + safe-area)} - 104 تحت عشان البوتوم بار
        root.setPadding(dp(12), dp(14), dp(12), dp(104));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(p.bg);
        scroller.addView(root, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        addPageHead(root);
        addMoneyStrips(root);
        addActionsCard(root);
        addLedgerCard(root);
        addTabsCard(root);

        setContentView(scroller);
        ShellChrome.wrap(this, MainActivity.T_PATIENTS);
    }

    // ── 1) الهيد ─────────────────────────────────────────────────────────
    private void addPageHead(LinearLayout parent) {
        // .page-head{display:flex; gap:12px; flex-wrap:wrap; margin-bottom:16px}
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        head.setPadding(0, 0, 0, dp(16));
        head.setLayoutParams(matchWidth());

        // سطر 1: «‹ المرضى» + الاسم + زرار الواتساب (الاسم بياخد الباقي، والواتساب على الطرف)
        LinearLayout top = hRow(12);

        TextView back = button("‹ المرضى", Btn.SM_GHOST);
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.backToPatients();
            }
        });
        top.addView(back);
        head.addView(top, matchWidth());

        // الاسم في سطر لوحده تحت الشيب، بعرض الشاشة كله — كان جنب «‹ المرضى»
        // فكان بيتزنق ويتقطع من فوق (د اسلام: «جنب إسلام المريض عايزة تتظبط»).
        TextView name = pageTitle(data.name() == null ? "" : data.name());
        // هامش داخلي فوق وتحت: صندوق النص كان أقصر من الحرف العربي فبيقص أعلاه
        name.setPadding(0, dp(10), 0, dp(8));
        // ارتفاع أدنى أكبر من ارتفاع السطر: صندوق النص كان بيساوي ارتفاع الحرف بالظبط،
        // فأي خط عربي أطول شوية بيقص أعلى الحروف. الهامش ده بيدي مساحة مضمونة.
        name.setMinHeight(Math.round(name.getLineHeight() * 1.35f));
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setMaxLines(2);
        name.setIncludeFontPadding(true);
        name.setLineSpacing(0f, 1.15f);
        name.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams nlp = matchWidth();
        nlp.topMargin = dp(10);
        head.addView(name, nlp);

        // سطر 2: تعديل الفلوس / تعديل البيانات / مسح الملف بالكامل - بنفس ترتيب الصفحة
        WrapRow acts = new WrapRow(this, 8);
        acts.setPadding(0, dp(12), 0, 0);

        // واتساب مع باقي الأزرار بنفس مقاسها، مش دايرة كبيرة لوحدها في الهيدر
        if (!TextUtils.isEmpty(data.phone())) {
            View wa = whatsAppButton(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.openWhatsApp(data.id(), data.phone());
                }
            });
            wa.setLayoutParams(new LinearLayout.LayoutParams(dpInt(38), dpInt(38)));
            acts.addView(wa);
        }

        if (data.canSeeMoney()) {
            TextView em = button("تعديل الفلوس", Btn.SM_GHOST);
            em.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.editMoney(data.id());
                }
            });
            acts.addView(em);
        }

        TextView ed = button("تعديل البيانات", Btn.SM_GHOST);
        ed.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.editPatient(data.id());
            }
        });
        acts.addView(ed);

        if (data.canDelete()) {
            TextView del = button("مسح الملف بالكامل", Btn.SM_DANGER);
            del.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.deletePatient(data.id());
                }
            });
            acts.addView(del);
        }
        head.addView(acts, matchWidth());

        parent.addView(head);
    }

    // ── 2) مربعات الفلوس التلاتة ─────────────────────────────────────────
    private void addMoneyStrips(LinearLayout parent) {
        if (!data.canSeeMoney()) return;

        // .grid.stats3 على الموبايل = عمودين، gap 8px
        LinearLayout row1 = hRow(8);
        row1.addView(statTile(
                "خدمات الزيارة الحالية",
                money(data.currentVisitNet()),
                visitHint(),
                Tone.PLAIN, data.currentVisitNet() > 0.001), weightFill());

        double carried = data.carried();
        boolean hasCarried = carried > 0.001;
        row1.addView(statTile(
                "متأخر من قبل",
                hasCarried ? money(carried) : plain("مفيش"),
                plain(hasCarried ? "باقي من زيارات قديمة" : "القديم كله متسدد"),
                hasCarried ? Tone.WARN : Tone.OK, false), weightFill());
        parent.addView(row1, matchWidth());

        LinearLayout row2 = hRow(8);
        row2.setPadding(0, dp(8), 0, 0);

        double bal = data.balance();
        String balLabel = bal >= 0 ? "المتبقي عليه" : "رصيد له";
        boolean due = bal > 0.001;
        // «المتبقي عليه» بعرض السطر كله: أهم رقم في الشاشة، ومينفعش يبقى نص خانة ويسيب فراغ
        row2.addView(statTile(
                balLabel,
                money(Math.abs(bal)),
                plain(due ? "مطلوب تحصيله" : "مسدد"),
                due ? Tone.DANGER : Tone.PLAIN, due),
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        parent.addView(row2, matchWidth());
    }

    /** تحت «خدمات الزيارة الحالية»: تاريخ آخر زيارة (07/12) + الخصم لو فيه. */
    private CharSequence visitHint() {
        String d = fmtDM(data.currentVisitDate());
        if (TextUtils.isEmpty(d)) d = "مفيش زيارة";
        if (data.currentVisitDiscount() > 0.001) {
            SpannableString s = new SpannableString(d + " · خصم " + num(data.currentVisitDiscount()) + " ج.م");
            return s;
        }
        return plain(d);
    }

    private LinearLayout statTile(String label, CharSequence value, CharSequence hint, int tone, boolean redValue) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        // .grid.stats3 .stat{padding:10px 9px}
        box.setPadding(dp(9), dp(10), dp(9), dp(10));
        box.setBackground(tileBackground(tone));
        elevate(box, 1f);              // نفس --shadow بتاع الكروت

        TextView l = text(label, 10.56f, p.muted, 400);      // .66rem
        l.setLineSpacing(0, 1.25f);
        box.addView(l);

        TextView v = textSpan(value, 16.32f, redValue ? p.danger : p.text, 800);  // 1.02rem
        v.setPadding(0, dp(3), 0, 0);
        v.setLineSpacing(0, 1.1f);
        box.addView(v);

        TextView h = textSpan(hint, 9.92f, p.muted, 400);     // .62rem
        h.setPadding(0, dp(1), 0, 0);
        h.setLineSpacing(0, 1.2f);
        box.addView(h);

        return box;
    }

    /** خلفية المربع حسب الحالة - نفس .stat.warn/.ok/.danger (بـ color-mix زي الـ CSS). */
    private GradientDrawable tileBackground(int tone) {
        int fill = p.surface;
        int stroke = p.line;
        if (tone == Tone.OK) {
            fill = p.okWeak;
            stroke = mix(p.ok, 0.30f, p.line);
        } else if (tone == Tone.WARN) {
            fill = p.warnWeak;
            stroke = mix(p.warn, 0.40f, p.line);
        } else if (tone == Tone.DANGER) {
            fill = p.dangerWeak;
            stroke = mix(p.danger, 0.35f, p.line);
        }
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(16));   // --r
        d.setStroke(Math.max(1, (int) dp(1)), stroke);
        return d;
    }
    // ── 3) كارت الأزرار ──────────────────────────────────────────────────
    private void addActionsCard(LinearLayout parent) {
        LinearLayout card = card();

        // لو مفيش ولا زيارة: زرار عريض أول حاجة + سطر شرح (زي الصفحة بالحرف)
        if (!data.hasVisits()) {
            TextView big = button("+ زيارة / خدمة", Btn.BIG_FIRST);
            big.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            big.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.addVisit(data.id());
                }
            });
            card.addView(big);

            TextView firstHint = text(
                    "أول حاجة تسجلها للمريض ده: الخدمة اللي اتعملت وسعرها. الدفع والخصم والمتابعة بعدها.",
                    12f, p.muted, 400);
            firstHint.setPadding(0, dp(6), 0, dp(10));
            firstHint.setLineSpacing(0, 1.3f);
            card.addView(firstHint);
        }

        // .row.wrap{gap:8px}
        WrapRow row = new WrapRow(this, 8);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (data.hasVisits()) {
            TextView addVisit = button("+ زيارة / خدمة", Btn.PRIMARY);
            addVisit.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.addVisit(data.id());
                }
            });
            row.addView(addVisit);
        }

        if (data.canSeeMoney()) {
            TextView pay = button("+ دفعة", Btn.SOFT);
            pay.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.addPayment(data.id());
                }
            });
            row.addView(pay);

            TextView disc = button("+ خصم", Btn.SOFT);
            disc.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.addDiscount(data.id());
                }
            });
            row.addView(disc);

            TextView editMoneyBtn = button("تعديل الفلوس", Btn.GHOST);
            editMoneyBtn.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.editMoney(data.id());
                }
            });
            row.addView(editMoneyBtn);
        }

        TextView fu = button("+ متابعة", Btn.GHOST);
        fu.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.addFollowUp(data.id());
            }
        });
        row.addView(fu);

        TextView rx = button("+ روشتة", Btn.GHOST);
        rx.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (listener != null) listener.newPrescription(data.id());
            }
        });
        row.addView(rx);

        card.addView(row);

        // 📍 العنوان و 📝 الملاحظات - بيظهروا بس لو موجودين
        if (!TextUtils.isEmpty(data.address())) {
            TextView addr = text("📍 العنوان: " + data.address(), 12.5f, p.muted, 400);
            addr.setPadding(0, dp(10), 0, 0);
            addr.setLineSpacing(0, 1.35f);
            card.addView(addr);
        }
        if (!TextUtils.isEmpty(data.notes())) {
            TextView notes = text("📝 " + data.notes(), 12.5f, p.muted, 400);
            notes.setPadding(0, TextUtils.isEmpty(data.address()) ? dp(10) : dp(4), 0, 0);
            notes.setLineSpacing(0, 1.35f);
            card.addView(notes);
        }

        parent.addView(card);
    }

    // ── 4) كشف الحساب ───────────────────────────────────────────────────
    private void addLedgerCard(LinearLayout parent) {
        if (!data.canSeeMoney()) return;              // كشف الحساب فيه فلوس، للمدير بس
        List<LedgerLine> all = data.ledger();
        if (all == null || all.isEmpty()) return;

        LinearLayout card = card();

        // h3 على اليمين + بادج الرصيد على الشمال
        LinearLayout headRow = hRow(8);
        TextView h3 = text("كشف الحساب", 16.32f, p.text, 700);
        h3.setLayoutParams(weight1());
        headRow.addView(h3);

        double bal = data.balance();
        if (bal > 0.001) {
            headRow.addView(pill(money(bal), Tone.DANGER, "عليه "));
        } else if (bal < -0.001) {
            headRow.addView(pill(money(Math.abs(bal)), Tone.OK, "له "));
        } else {
            headRow.addView(pill(plain("مسدد"), Tone.OK, null));
        }
        card.addView(headRow, matchWidth());

        TextView hint = text(
                "كل زيارة بتتضاف على حساب المريض، وكل دفعة بتتخصم منه. عمود «الرصيد بعدها» "
                        + "بيوريك فاضل كام بعد كل سطر — ولما يوصل صفر معناها مسدد.",
                12f, p.muted, 400);
        hint.setPadding(0, dp(4), 0, 0);
        hint.setLineSpacing(0, 1.4f);
        card.addView(hint);

        // .led-head - 4 أعمدة: 64 / الباقي / تلقائي / 60 (قاعدة الموبايل ≤400px)
        LinearLayout head = hRow(8);
        head.setPadding(dp(10), 0, dp(10), dp(2));   // .led-head{padding:0 10px 2px}
        TextView hDate = text("التاريخ", 10.88f, p.muted, 700);
        hDate.setMinWidth(dp(64));
        head.addView(hDate);

        TextView hLabel = text("البيان", 10.88f, p.muted, 700);
        hLabel.setLayoutParams(weight1());
        head.addView(hLabel);

        TextView hAmount = text("المبلغ", 10.88f, p.muted, 700);
        hAmount.setGravity(Gravity.END);
        head.addView(hAmount);

        TextView hBalance = text("الرصيد بعدها", 10.88f, p.muted, 700);
        hBalance.setGravity(Gravity.END);
        hBalance.setMinWidth(dp(60));
        head.addView(hBalance);
        // صف العناوين بتاع الجدول اتشال: السطور بقت كروت مرصوصة (بيان فوق، تاريخ/مبلغ/رصيد تحت)،
        // فالعناوين الأربعة كانت بتقف لوحدها فوق كروت مش أعمدة وبتلخبط.
        // آخر ١٥ سطر
        int from = Math.max(0, all.size() - 15);
        for (int i = from; i < all.size(); i++) {
            card.addView(ledgerRow(all.get(i)));
        }

        parent.addView(card);
    }

    /**
     * سطر كشف الحساب على الموبايل: سطرين مش أربع أعمدة.
     * فوق: البيان (بيعمل سطرين لو طويل)، وتحت: التاريخ + المبلغ + الرصيد بعدها.
     * الأربع أعمدة في كارت ضيق كانت بتزنق النص وتقصه.
     */
    private View ledgerRow(LedgerLine line) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(10), dp(9), dp(10), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.surface2);
        bg.setCornerRadius(dp(11));
        bg.setStroke(Math.max(1, (int) dp(1)), p.line);
        box.setBackground(bg);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        boxLp.topMargin = dp(6);
        box.setLayoutParams(boxLp);

        // السطر الأول: البيان
        TextView label = text(line.label == null ? "" : line.label, 13.12f, p.text, 600);
        label.setLineSpacing(0, 1.3f);
        box.addView(label, matchWidth());
        if (line.sub != null && !line.sub.isEmpty()) {
            TextView sub = text(line.sub, 11f, p.muted, 400);
            sub.setPadding(0, dp(1), 0, 0);
            box.addView(sub, matchWidth());
        }

        // السطر التاني: التاريخ + المبلغ + الرصيد
        LinearLayout line2 = hRow(8);
        line2.setPadding(0, dp(4), 0, 0);

        TextView date = text(dmy(line.date), 11.84f, p.muted, 400);
        date.setMaxLines(1);
        line2.addView(date);

        View gap = new View(this);
        line2.addView(gap, new LinearLayout.LayoutParams(0, 1, 1f));

        CharSequence amount;
        int amountColor = p.text;
        if (line.kind == LedgerLine.KIND_PAY) {
            amount = money(Math.abs(line.amount));
            amountColor = p.ok;
        } else if (line.kind == LedgerLine.KIND_DISC) {
            amount = concat("\u2212", money(Math.abs(line.amount)));
        } else {
            amount = money(line.amount);
            amountColor = p.accent;
        }
        TextView amt = textSpan(amount, 13.12f, amountColor, 700);
        amt.setMaxLines(1);
        line2.addView(amt);

        double b = line.balance;
        CharSequence balText;
        int balColor;
        if (b > 0.001) {
            balText = money(b);
            balColor = p.danger;
        } else if (b < -0.001) {
            balText = concat(money(Math.abs(b)), plain(" له"));
            balColor = p.ok;
        } else {
            balText = plain("مسدد");
            balColor = p.ok;
        }
        TextView bal = textSpan(balText, 13.12f, balColor, 800);
        bal.setMaxLines(1);
        bal.setGravity(Gravity.END);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMarginStart(dp(8));
        line2.addView(bal, blp);

        box.addView(line2, matchWidth());
        return box;
    }

    // ── 5) التابات ──────────────────────────────────────────────────────
    private void addTabsCard(LinearLayout parent) {
        LinearLayout card = card();

        // .seg - خلفية surface-2، بوردر، راديوس 12، بادينج 3
        WrapRow seg = new WrapRow(this, 2);
        GradientDrawable segBg = new GradientDrawable();
        segBg.setColor(p.surface2);
        segBg.setCornerRadius(dp(12));
        segBg.setStroke(Math.max(1, (int) dp(1)), p.line);
        seg.setBackground(segBg);
        seg.setPadding(dp(3), dp(3), dp(3), dp(3));
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        segLp.bottomMargin = dp(12);
        seg.setLayoutParams(segLp);

        addTab(seg, "visits", "الزيارات (" + size(data.visits()) + ")");
        if (data.canSeeMoney()) {
            addTab(seg, "payments", "المدفوعات (" + size(data.payments()) + ")");
            addTab(seg, "discounts", "الخصومات ("
                    + (size(data.discounts()) + size(data.visitDiscounts())) + ")");
        }
        addTab(seg, "followups", "المتابعات (" + size(data.followUps()) + ")");
        addTab(seg, "rx", "الروشتات (" + size(data.prescriptions()) + ")");
        card.addView(seg);

        if ("visits".equals(tab)) {
            addVisitsTab(card);
        } else if ("payments".equals(tab)) {
            addPaymentsTab(card);
        } else if ("discounts".equals(tab)) {
            addDiscountsTab(card);
        } else if ("followups".equals(tab)) {
            addFollowUpsTab(card);
        } else if ("rx".equals(tab)) {
            addRxTab(card);
        }

        parent.addView(card);
    }

    private void addTab(WrapRow seg, final String key, String label) {
        boolean on = key.equals(tab);
        TextView b = text(label, 13.6f, on ? p.text : p.muted, 600);
        b.setPadding(dp(13), dp(7), dp(13), dp(7));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(9));
        if (on) {
            bg.setColor(p.surface);
            elevate(b, 1f);                   // .seg button.on{box-shadow:0 1px 2px rgba(0,0,0,.08)}
        } else {
            bg.setColor(Color.TRANSPARENT);
        }
        b.setBackground(bg);
        b.setClickable(true);
        b.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tab = key;
                render();
            }
        });
        seg.addView(b);
    }

    private static int size(List<?> list) {
        return list == null ? 0 : list.size();
    }
    // ── تاب الزيارات ────────────────────────────────────────────────────
    private void addVisitsTab(LinearLayout card) {
        List<VisitRow> visits = data.visits();
        if (visits == null || visits.isEmpty()) {
            card.addView(emptyLine("مفيش زيارات مسجلة."));
            return;
        }

        String[] heads = data.canSeeMoney()
                ? new String[]{"التاريخ", "الخدمة", "السعر", "اتدفع", "الباقي", "ملاحظات", ""}
                : new String[]{"التاريخ", "الخدمة", "ملاحظات", ""};
        int[] widths = data.canSeeMoney()
                ? new int[]{78, 150, 80, 70, 70, 72, 44}
                : new int[]{78, 190, 150, 44};

        List<Cell[]> rows = new ArrayList<Cell[]>();
        for (VisitRow v : visits) {
            final VisitRow vr = v;
            double rest = round2(v.price - v.paid);
            String services = TextUtils.isEmpty(v.services) ? "\u2014" : v.services;
            List<Cell> line = new ArrayList<Cell>();
            line.add(cell(dmy(v.date), p.muted, 400, 12.48f, Gravity.START));
            line.add(cell(services, p.text, 400, 14.4f, Gravity.START));

            if (data.canSeeMoney()) {
                // السعر (+ سطر صغير بإجمالي الخدمات لو فيه خصم)
                CharSequence price = v.discount > 0
                        ? withSub(money(v.price), "الخدمات " + num(v.gross), p.muted, 0.8f)
                        : money(v.price);
                line.add(cell(price, p.text, 700, 14.4f, Gravity.START));
                line.add(cell(v.paid > 0.001 ? money(v.paid) : plain("\u2014"),
                        v.paid > 0.001 ? p.ok : p.muted, 700, 14.4f, Gravity.START));

                CharSequence restText;
                int restColor;
                if (rest > 0.001) {
                    restText = money(rest);
                    restColor = p.danger;
                } else if (v.price > 0) {
                    restText = plain("مسدد");
                    restColor = p.ok;
                } else if (v.discount > 0) {
                    restText = plain("بالخصم");
                    restColor = p.muted;
                } else {
                    restText = plain("مدفعش");
                    restColor = p.muted;
                }
                line.add(cell(restText, restColor, 700, 14.4f, Gravity.START));
            }

            line.add(cell(TextUtils.isEmpty(v.notes) ? "" : v.notes, p.muted, 400, 12.5f, Gravity.START));
            line.add(actionsCell(data.canDelete(), "امسح الزيارة", new View.OnClickListener() {
                public void onClick(View view) {
                    if (listener != null) listener.deleteVisit(vr.id);
                }
            }));
            rows.add(line.toArray(new Cell[0]));
        }

        card.addView(tableBlock(heads, widths, rows));
    }

    // ── تاب المدفوعات ───────────────────────────────────────────────────
    private void addPaymentsTab(LinearLayout card) {
        List<PaymentRow> pays = data.payments();
        if (pays == null || pays.isEmpty()) {
            card.addView(emptyLine("مفيش مدفوعات مسجلة."));
            return;
        }
        String[] heads = {"التاريخ", "المبلغ", "الطريقة", "ملاحظات", ""};
        int[] widths = {90, 100, 90, 180, 44};

        List<Cell[]> rows = new ArrayList<Cell[]>();
        for (PaymentRow x : pays) {
            final PaymentRow pr = x;
            List<Cell> line = new ArrayList<Cell>();
            line.add(cell(dmy(x.date), p.text, 400, 14.4f, Gravity.START));
            line.add(cell(money(x.amount), p.text, 700, 14.4f, Gravity.START));
            line.add(cell(TextUtils.isEmpty(x.method) ? "كاش" : x.method, p.text, 400, 14.4f, Gravity.START));
            line.add(cell(TextUtils.isEmpty(x.note) ? "" : x.note, p.muted, 400, 12.5f, Gravity.START));
            line.add(actionsCell(data.canDelete(), "احذف الدفعة", new View.OnClickListener() {
                public void onClick(View view) {
                    if (listener != null) listener.deletePayment(pr.id);
                }
            }));
            rows.add(line.toArray(new Cell[0]));
        }
        card.addView(tableBlock(heads, widths, rows));
    }

    // ── تاب الخصومات (جدولين + سطر شرح تحت كل واحد) ────────────────────
    private void addDiscountsTab(LinearLayout card) {
        List<VisitDiscountRow> vds = data.visitDiscounts();
        List<DiscountRow> ds = data.discounts();
        if (size(vds) == 0 && size(ds) == 0) {
            card.addView(emptyLine("مفيش خصومات على الملف ده."));
            return;
        }

        if (size(vds) > 0) {
            String[] heads = {"التاريخ", "خصم على زيارة", "الخدمة"};
            int[] widths = {90, 120, 240};
            List<Cell[]> rows = new ArrayList<Cell[]>();
            for (VisitDiscountRow v : vds) {
                List<Cell> line = new ArrayList<Cell>();
                line.add(cell(dmy(v.date), p.text, 400, 14.4f, Gravity.START));
                line.add(cell(money(v.discount), p.warn, 700, 14.4f, Gravity.START));
                String svc = TextUtils.isEmpty(v.services) ? "" : v.services;
                if (v.gross > v.discount) svc = svc + " · من " + num(v.gross);
                line.add(cell(svc, p.muted, 400, 12.5f, Gravity.START));
                rows.add(line.toArray(new Cell[0]));
            }
            View table = tableBlock(heads, widths, rows);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(14);
            table.setLayoutParams(lp);
            card.addView(table);

            card.addView(hintLine(concat(plain("خصومات الزيارات "),
                    money(data.visitDiscountTotal()), plain(" — بتتخصم من سعر الزيارة نفسها، "
                            + "وبتظهر في كشف الحساب تحت الزيارة."))));
        }

        if (size(ds) > 0) {
            String[] heads = {"التاريخ", "الخصم", "ملاحظات", ""};
            int[] widths = {90, 110, 200, 120};
            List<Cell[]> rows = new ArrayList<Cell[]>();
            for (final DiscountRow x : ds) {
                List<Cell> line = new ArrayList<Cell>();
                line.add(cell(dmy(x.date), p.text, 400, 14.4f, Gravity.START));
                line.add(cell(money(x.amount), p.warn, 700, 14.4f, Gravity.START));
                line.add(cell(TextUtils.isEmpty(x.note) ? "" : x.note, p.muted, 400, 12.5f, Gravity.START));

                // خلية الأوامر: «تعديل» + أيقونة حذف
                LinearLayout acts = hRow(4);
                acts.setGravity(Gravity.END);
                TextView edit = button("تعديل", Btn.SM_GHOST);
                edit.setOnClickListener(new View.OnClickListener() {
                    public void onClick(View view) {
                        if (listener != null) listener.editDiscount(x.id, data.id());
                    }
                });
                acts.addView(edit);
                if (data.canDelete()) {
                    acts.addView(trashIcon("احذف الخصم", new View.OnClickListener() {
                        public void onClick(View view) {
                            if (listener != null) listener.deleteDiscount(x.id);
                        }
                    }));
                }
                Cell actsCell = new Cell(plain(""), p.text, 400, 14.4f, Gravity.END);
                actsCell.view = acts;
                line.add(actsCell);
                rows.add(line.toArray(new Cell[0]));
            }
            card.addView(tableBlock(heads, widths, rows));

            card.addView(hintLine(concat(plain("إجمالي خصومات الملف "),
                    money(data.discountTotal()), plain(" — بتتخصم من اللي عليه وبتظهر في كشف الحساب بسطر لوحدها."))));
        }
    }

    // ── تاب المتابعات ───────────────────────────────────────────────────
    private void addFollowUpsTab(LinearLayout card) {
        List<FollowUpRow> fus = data.followUps();
        if (fus == null || fus.isEmpty()) {
            card.addView(emptyLine("مفيش متابعات."));
            return;
        }
        for (FollowUpRow f : fus) {
            LinearLayout item = listItem();

            LinearLayout who = new LinearLayout(this);
            who.setOrientation(LinearLayout.VERTICAL);
            who.setLayoutParams(weight1());

            TextView date = text(dmy(f.date), 15.2f, p.text, 700);   // .who b
            who.addView(date);

            StringBuilder sub = new StringBuilder();
            sub.append(TextUtils.isEmpty(f.note) ? "متابعة" : f.note);
            if (!TextUtils.isEmpty(f.everyLabel)) sub.append(" · ").append(f.everyLabel);
            if (f.missedCount > 0) sub.append(" · غاب ").append(f.missedCount).append(" مرة");
            TextView small = text(sub.toString(), 12.5f, p.muted, 400);
            small.setLineSpacing(0, 1.35f);
            who.addView(small);
            item.addView(who);

            String stateText;
            int tone;
            if (f.state == FollowUpRow.STATE_DONE) {
                stateText = "خلصت";
                tone = Tone.OK;
            } else if (f.state == FollowUpRow.STATE_CANCELLED) {
                stateText = "ملغية";
                tone = Tone.PLAIN;
            } else {
                stateText = "مستنية";
                tone = Tone.WARN;
            }
            item.addView(pill(plain(stateText), tone, null));
            card.addView(item);
        }
    }

    // ── تاب الروشتات ────────────────────────────────────────────────────
    private void addRxTab(LinearLayout card) {
        List<RxRow> rxs = data.prescriptions();
        if (rxs == null || rxs.isEmpty()) {
            card.addView(emptyLine("مفيش روشتات."));
            return;
        }
        for (final RxRow r : rxs) {
            LinearLayout item = listItem();

            LinearLayout who = new LinearLayout(this);
            who.setOrientation(LinearLayout.VERTICAL);
            who.setLayoutParams(weight1());
            who.addView(text(dmy(r.date), 15.2f, p.text, 700));
            TextView items = text(r.items == null ? "" : r.items, 12.5f, p.muted, 400);
            items.setLineSpacing(0, 1.35f);
            who.addView(items);
            item.addView(who);

            LinearLayout acts = hRow(8);
            TextView print = button("طباعة", Btn.SM_GHOST);
            print.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.printPrescription(r.id);
                }
            });
            acts.addView(print);
            TextView open = button("فتح", Btn.SM_GHOST);
            open.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    if (listener != null) listener.openPrescription(r.id);
                }
            });
            acts.addView(open);
            item.addView(acts);

            card.addView(item);
        }
    }

    // ═══════════════════════════════════════════════════════════════════
    //  الجداول
    // ═══════════════════════════════════════════════════════════════════

    /** خلية جدول: نص + لون + وزن خط + مقاس + محاذاة (أو View جاهز بدل النص). */
    private static final class Cell {
        final CharSequence text;
        final int color;
        final int weight;
        final float sp;
        final int gravity;
        View view;

        Cell(CharSequence text, int color, int weight, float sp, int gravity) {
            this.text = text;
            this.color = color;
            this.weight = weight;
            this.sp = sp;
            this.gravity = gravity;
        }
    }

    private Cell cell(CharSequence text, int color, int weight, float sp, int gravity) {
        return new Cell(text, color, weight, sp, gravity);
    }

    private Cell actionsCell(boolean canDelete, String label, final View.OnClickListener onDelete) {
        LinearLayout acts = hRow(0);
        acts.setGravity(Gravity.END);
        if (canDelete) acts.addView(trashIcon(label, onDelete));
        Cell cell = new Cell(plain(""), p.text, 400, 14.4f, Gravity.END);
        cell.view = acts;
        return cell;
    }

    /** جدول بـ horizontal scroll - نفس .table-wrap في الصفحة. */
    private View tableBlock(String[] heads, int[] widths, List<Cell[]> rows) {
        HorizontalScrollView hs = new HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // الأعمدة بتتقاس على المحتوى (زي table في الصفحة)، والأرقام دي مجرد حد أدنى
        final int[] cols = autoWidths(heads, rows, widths);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(tableRow(heads, cols, null));
        for (Cell[] r : rows) col.addView(tableRow(null, cols, r));
        hs.addView(col);

        // RTL: نتأكد إن الجدول بيفتح على أول عمود (اليمين) مش على الآخر
        hs.post(new Runnable() {
            public void run() {
                hs.fullScroll(View.FOCUS_RIGHT);
            }
        });
        return hs;
    }

    /**
     * عرض كل عمود = أكبر نص فيه (رأس الجدول أو أي خلية) + البادينج،
     * وبحد أدنى اللي بيتطلب من الشاشة. الأعمدة بتتوزّع على عرض الكارت،
     * وأي عمود طويل بيتحدد بسقف وبيلف النص جواه بدل ما يتقص.
     */
    private int[] autoWidths(String[] heads, List<Cell[]> rows, int[] minDp) {
        int n = minDp.length;
        int[] w = new int[n];
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int pad = dpInt(16);                       // th,td{padding:10px 8px} = 8 + 8

        for (int i = 0; i < n; i++) {
            float best = 0;
            if (heads != null && i < heads.length && heads[i] != null) {
                best = measureText(heads[i], 12.48f, 600, paint);
            }
            for (Cell[] r : rows) {
                if (r == null || i >= r.length || r[i] == null || r[i].view != null) continue;
                String txt = r[i].text == null ? "" : r[i].text.toString();
                int from = 0;
                while (from <= txt.length()) {
                    int nl = txt.indexOf('\n', from);
                    String part = nl < 0 ? txt.substring(from) : txt.substring(from, nl);
                    best = Math.max(best, measureText(part, r[i].sp, r[i].weight, paint));
                    if (nl < 0) break;
                    from = nl + 1;
                }
            }
            w[i] = Math.max(dpInt(minDp[i]), Math.round(best) + pad);
        }

        int avail = Math.max(dpInt(120),
                getResources().getDisplayMetrics().widthPixels - dpInt(24) - dpInt(32));
        int total = 0;
        for (int v : w) total += v;

        if (total < avail) {
            // نمدّ أوسع عمود نصي (مش عمود الأوامر) عشان الجدول ياخد عرض الكارت
            int widest = 0;
            for (int i = 1; i < n - 1; i++) {
                if (w[i] > w[widest]) widest = i;
            }
            w[widest] += avail - total;
        } else {
            int cap = Math.round(avail * 0.55f);
            for (int i = 0; i < n; i++) {
                if (w[i] > cap) w[i] = cap;
            }
        }
        return w;
    }

    /** عرض نص واحد بالخط والمقاس اللي هيتعرض بيهم فعلًا (بما فيهم تكبير الخط). */
    private float measureText(String s, float sp, int weight, Paint paint) {
        paint.setTypeface(typeface(weight));
        paint.setTextSize(sp * getResources().getDisplayMetrics().scaledDensity);
        return paint.measureText(s == null ? "" : s);
    }

    private View tableRow(String[] heads, int[] widths, Cell[] cells) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);

        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        for (int i = 0; i < widths.length; i++) {
            View child;
            if (heads != null) {
                // th{color:muted; font-size:.78rem; font-weight:600; padding:10px 8px}
                TextView th = text(heads[i], 12.48f, p.muted, 600);
                th.setPadding(dp(8), dp(10), dp(8), dp(10));
                th.setMaxLines(1);
                th.setEllipsize(TextUtils.TruncateAt.END);
                child = th;
            } else {
                Cell cell = cells[i];
                if (cell.view != null) {
                    // th,td{padding:10px 8px} - البادينج على الغلاف مش على الزرار
                    android.widget.FrameLayout holder = new android.widget.FrameLayout(this);
                    holder.setPadding(dp(8), dp(10), dp(8), dp(10));
                    holder.addView(cell.view, new android.widget.FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            Gravity.CENTER_VERTICAL | Gravity.END));
                    child = holder;
                } else {
                    TextView td = textSpan(cell.text, cell.sp, cell.color, cell.weight);
                    td.setPadding(dp(8), dp(10), dp(8), dp(10));
                    td.setGravity(cell.gravity);
                    // خلية التاريخ ممنوع تلف: «22/12/2026» كانت بتطلع «22/12/» والسنة تنزل سطر تاني
                    String raw = cell.text == null ? "" : cell.text.toString();
                    if (raw.matches("\\d{1,2}/\\d{1,2}/\\d{4}")) {
                        td.setMaxLines(1);
                        td.setHorizontallyScrolling(true);
                    }
                    child = td;
                }
            }
            // أوزان بدل عروض ثابتة: الجداول كانت بتجمع 500dp على شاشة 360 فبتزق الكارت
            // كله برّه الشاشة وتقص العنوان والأعمدة. الوزن بيحافظ على النِسَب ومبيعديش الشاشة.
            // عمود التاريخ بياخد وزن أكبر شوية عشان «22/12/2026» تفضل سطر واحد
            float w = widths[i] > 0 ? widths[i] : 1f;
            if (i == 0) w *= 1.35f;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
            row.addView(child, lp);
        }
        block.addView(row);

        // خط فاصل تحت الصف (border-bottom:1px solid line)
        View divider = new View(this);
        divider.setBackgroundColor(p.line);
        block.addView(divider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, (int) dp(1))));
        return block;
    }
    // ═══════════════════════════════════════════════════════════════════
    //  الشكل - الدوال دي هي اللي تتبدل بـ Skin
    // ═══════════════════════════════════════════════════════════════════

    private static final class Btn {
        static final int PRIMARY = 0;
        static final int SOFT = 1;
        static final int GHOST = 2;
        static final int DANGER = 3;
        static final int SM_GHOST = 4;
        static final int SM_DANGER = 5;
        static final int BIG_FIRST = 6;
    }

    private static final class Tone {
        static final int PLAIN = 0;
        static final int OK = 1;
        static final int WARN = 2;
        static final int DANGER = 3;
        static final int INFO = 4;
    }

    /** أسماء ملفات خط Cairo في assets. الليد يغيّرها لو الملفات باسم تاني. */
    public static String[] FONT_FILES = {
            "fonts/Cairo-Regular.ttf", "fonts/Cairo-SemiBold.ttf",
            "fonts/Cairo-Bold.ttf", "fonts/Cairo-ExtraBold.ttf"
    };

    private static final Typeface[] TYPEFACES = new Typeface[4];

    /** لو الشل عنده U.cairo(ctx, bold) الليد يوصّلها هنا، وهياخد الأولوية على الـ assets. */
    public interface FontProvider {
        Typeface get(Context context, boolean bold);
    }

    public static FontProvider fontProvider;

    /** خط Cairo بالوزن المطلوب (400/600/700/800)، ولو مش موجود يرجع لخط النظام. */
    private Typeface typeface(int weight) {
        int idx = weight >= 800 ? 3 : weight >= 700 ? 2 : weight >= 600 ? 1 : 0;
        if (TYPEFACES[idx] != null) return TYPEFACES[idx];
        Typeface tf = null;
        if (fontProvider != null) {
            try {
                tf = fontProvider.get(this, idx >= 2);
            } catch (Exception ignored) {
                tf = null;
            }
        }
        if (tf == null) {
            try {
                tf = Typeface.createFromAsset(getAssets(), FONT_FILES[idx]);
            } catch (Exception ignored) {
                // الخط مش مرفوع في المشروع - خط النظام هو الأقرب
            }
        }
        if (tf == null) {
            tf = Typeface.create("sans-serif", idx >= 2 ? Typeface.BOLD : Typeface.NORMAL);
        }
        TYPEFACES[idx] = tf;
        return tf;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private int dpInt(float v) {
        return dp(v);
    }

    /** setElevation موجود من أندرويد 5 - بنلفّه عشان ميكسرش الأقدم. */
    private void elevate(View view, float dpValue) {
        if (android.os.Build.VERSION.SDK_INT >= 21) {
            view.setElevation(dp(dpValue));
        }
    }

    /** نفس color-mix(in srgb, a ratio%, b) - بتتخدم في بوردر مربعات الحالة. */
    private static int mix(int a, float ratio, int b) {
        int ar = Color.red(a), ag = Color.green(a), ab = Color.blue(a);
        int br = Color.red(b), bg2 = Color.green(b), bb = Color.blue(b);
        int r = Math.round(ar * ratio + br * (1f - ratio));
        int g = Math.round(ag * ratio + bg2 * (1f - ratio));
        int bl = Math.round(ab * ratio + bb * (1f - ratio));
        return Color.rgb(r, g, bl);
    }

    /**
     * عنوان الصفحة (.page-head h1): 17.6sp تحت 560dp و 20sp فوقها.
     * الليد يستبدلها بـ Skin.pageTitle.
     */
    private TextView pageTitle(String s) {
        float widthDp = getResources().getDisplayMetrics().widthPixels
                / getResources().getDisplayMetrics().density;
        float sp = widthDp < 560f ? 17.6f : 20f;
        return text(s, sp, p.text, 700);
    }

    private TextView text(String s, float sp, int color, int weight) {
        TextView tv = new TextView(this);
        tv.setText(s == null ? "" : s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        tv.setTypeface(typeface(weight));
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        // includeFontPadding=false كان بيقص أعلى وأسفل الحروف العربية (الاسم و«كشف الحساب»
        // والشرح تحته) — أندرويد بيحسب ارتفاع السطر أصغر من الحرف، فالحرف بيتقطع.
        tv.setIncludeFontPadding(true);
        // زيادة بسيطة في ارتفاع السطر: خط Cairo بيرسم الكاف والياء فوق/تحت مقاس الخط،
        // فكان أعلى «كشف الحساب» بيتقص على الجهاز حتى بعد includeFontPadding.
        tv.setLineSpacing(dp(1.5f), 1f);
        return tv;
    }

    private TextView textSpan(CharSequence s, float sp, int color, int weight) {
        TextView tv = text(null, sp, color, weight);
        tv.setText(s == null ? "" : s);
        return tv;
    }

    private static CharSequence plain(String s) {
        return s == null ? "" : s;
    }

    /** لصق أكتر من نص/رقم في سطر واحد مع الحفاظ على التنسيقات. */
    private static CharSequence concat(CharSequence... parts) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        for (CharSequence part : parts) {
            if (part != null) sb.append(part);
        }
        return sb;
    }

    /** نص بسطر صغير تحته (زي «الخدمات 800» تحت السعر). */
    private static CharSequence withSub(CharSequence main, String sub, int subColor, float ratio) {
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        sb.append(main).append("\n");
        int start = sb.length();
        sb.append(sub);
        sb.setSpan(new RelativeSizeSpan(ratio), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(subColor), start, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** فلوس: رقم لاتيني بفواصل + «ج.م» صغيرة مطفية - نفس money() في الصفحة. */
    private CharSequence money(double v) {
        String n = num(v);
        SpannableString s = new SpannableString(n + " ج.م");
        s.setSpan(new RelativeSizeSpan(0.72f), n.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(p.muted), n.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** نفس toLocaleString('en-US') بعد تقريب لرقمين عشريين. */
    private static String num(double value) {
        double r = Math.round(value * 100.0) / 100.0;
        boolean neg = r < 0;
        r = Math.abs(r);
        long whole = (long) Math.floor(r);
        int frac = (int) Math.round((r - whole) * 100.0);
        if (frac == 100) {
            whole++;
            frac = 0;
        }
        StringBuilder sb = new StringBuilder(group(whole));
        if (frac != 0) {
            sb.append('.');
            if (frac < 10) sb.append('0');
            else if (frac % 10 == 0) sb.append(frac / 10);
            else sb.append(frac);
        }
        return neg ? "-" + sb : sb.toString();
    }

    private static String group(long v) {
        String s = String.valueOf(v);
        StringBuilder out = new StringBuilder();
        int count = 0;
        for (int i = s.length() - 1; i >= 0; i--) {
            out.append(s.charAt(i));
            count++;
            if (count % 3 == 0 && i > 0) out.append(',');
        }
        return out.reverse().toString();
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    /** dmy(iso) - يوم/شهر/سنة زي ما الصفحة بتكتبه. */
    private static String dmy(String iso) {
        if (iso == null || iso.length() < 10) return "";
        String[] s = iso.substring(0, 10).split("-");
        if (s.length != 3) return "";
        return s[2] + "/" + s[1] + "/" + s[0];
    }

    /** fmtDM(iso) - 07/12 لو نفس السنة، وإلا 07/12/2026. */
    private static String fmtDM(String iso) {
        if (iso == null || iso.length() < 10) return "";
        String[] s = iso.substring(0, 10).split("-");
        if (s.length != 3) return "";
        String year = String.valueOf(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR));
        return s[0].equals(year) ? s[2] + "/" + s[1] : s[2] + "/" + s[1] + "/" + s[0];
    }

    private LinearLayout hRow(int gapDp) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (gapDp > 0) {
            // الفراغ بين العناصر: divider شفاف بعرض الـ gap (زي gap في flex)
            row.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE);
            row.setDividerDrawable(new GapDrawable(dpInt(gapDp)));
        }
        return row;
    }

    private static LinearLayout.LayoutParams weight1() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
    }

    /** زي weight1 بس بيمدّد الطول - عشان مربعات الفلوس تطلع كلها بنفس الطول (زي الـ grid). */
    private static LinearLayout.LayoutParams matchWidth() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private static LinearLayout.LayoutParams weightFill() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
    }

    /** كارت: أبيض + بوردر + راديوس 16 + بادينج 16 + مسافة 14 فوقه (.card + .card). */
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dpInt(16), dpInt(16), dpInt(16), dpInt(16));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.surface);
        bg.setCornerRadius(dp(16));
        bg.setStroke(Math.max(1, dpInt(1)), p.line);
        c.setBackground(bg);
        elevate(c, 1f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpInt(14);
        c.setLayoutParams(lp);
        return c;
    }

    private TextView button(String label, int style) {
        float sp;
        int padH, padV, radius, bgColor, fgColor, border;
        int weight;
        if (style == Btn.SM_GHOST || style == Btn.SM_DANGER) {
            sp = 13.12f;
            weight = 600;
            padH = 11;
            padV = 6;
            radius = 10;
            bgColor = style == Btn.SM_DANGER ? p.danger : p.surface;
            fgColor = style == Btn.SM_DANGER ? Color.WHITE : p.text;
            border = style == Btn.SM_DANGER ? p.danger : p.line;
        } else if (style == Btn.BIG_FIRST) {
            sp = 16.8f;
            weight = 800;
            padH = 16;
            padV = 16;
            radius = 14;
            bgColor = p.primary;
            fgColor = Color.WHITE;
            border = p.primary;
        } else {
            sp = 14.72f;
            weight = 600;
            padH = 16;
            padV = 10;
            radius = 12;
            if (style == Btn.PRIMARY) {
                bgColor = p.primary;
                fgColor = Color.WHITE;
                border = p.primary;
            } else if (style == Btn.SOFT) {
                bgColor = p.primaryWeak;
                fgColor = p.primary2;
                border = p.primaryWeak;
            } else if (style == Btn.DANGER) {
                bgColor = p.danger;
                fgColor = Color.WHITE;
                border = p.danger;
            } else {
                bgColor = p.surface;
                fgColor = p.text;
                border = p.line;
            }
        }
        TextView b = text(label, sp, fgColor, weight);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dpInt(padH), dpInt(padV), dpInt(padH), dpInt(padV));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(radius));
        bg.setStroke(Math.max(1, dpInt(1)), border);
        b.setBackground(bg);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** بادج: .pill - 11.84px، بادينج 3×9، راديوس 999. */
    private TextView pill(CharSequence content, int tone, String prefix) {
        int bgColor, fgColor;
        if (tone == Tone.OK) {
            bgColor = p.okWeak;
            fgColor = p.ok;
        } else if (tone == Tone.WARN) {
            bgColor = p.warnWeak;
            fgColor = p.warn;
        } else if (tone == Tone.DANGER) {
            bgColor = p.dangerWeak;
            fgColor = p.danger;
        } else if (tone == Tone.INFO) {
            bgColor = p.primaryWeak;
            fgColor = p.primary2;
        } else {
            bgColor = p.surface2;
            fgColor = p.muted;
        }
        CharSequence full = prefix == null ? content : concat(plain(prefix), content);
        TextView v = textSpan(full, 11.84f, fgColor, 600);
        v.setPadding(dpInt(9), dpInt(3), dpInt(9), dpInt(3));
        v.setGravity(Gravity.CENTER);
        v.setMaxLines(1);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(999));
        v.setBackground(bg);
        return v;
    }

    private TextView emptyLine(String s) {
        TextView v = text(s, 12.5f, p.muted, 400);
        v.setPadding(0, dpInt(6), 0, dpInt(2));
        return v;
    }

    private TextView hintLine(CharSequence s) {
        TextView v = textSpan(s, 12f, p.muted, 400);
        v.setPadding(0, dpInt(8), 0, 0);
        v.setLineSpacing(0, 1.4f);
        return v;
    }

    /** صف ليستة (.list-item): بوردر + راديوس 14 + بادينج 12. */
    private LinearLayout listItem() {
        LinearLayout item = hRow(12);
        item.setPadding(dpInt(12), dpInt(12), dpInt(12), dpInt(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(p.surface);
        bg.setCornerRadius(dp(14));
        bg.setStroke(Math.max(1, dpInt(1)), p.line);
        item.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dpInt(8);
        item.setLayoutParams(lp);
        return item;
    }

    /**
     * زرار الواتساب: الدايرة الخضرا 38px زي الصفحة بالحرف،
     * بس ملفوفة في مساحة لمس 48px شفافة (قاعدة الأوديت) عشان الشكل ما يتغيّرش.
     */
    private View whatsAppButton(View.OnClickListener click) {
        android.widget.FrameLayout touch = new android.widget.FrameLayout(this);
        touch.setLayoutParams(new LinearLayout.LayoutParams(dpInt(48), dpInt(48)));
        touch.setContentDescription("واتساب");

        android.widget.FrameLayout circle = new android.widget.FrameLayout(this);
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.OVAL);
        bg.setColor(0xFF25D366);
        circle.setBackground(bg);

        // علامة واتساب الحقيقية (الفقاعة والسماعة) — الشكل اللي بيعرفه من بره
        android.widget.ImageView icon = new android.widget.ImageView(this);
        icon.setImageResource(R.drawable.ic_whatsapp);
        icon.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
        circle.addView(icon, new android.widget.FrameLayout.LayoutParams(
                dpInt(21), dpInt(21), Gravity.CENTER));

        touch.addView(circle, new android.widget.FrameLayout.LayoutParams(
                dpInt(38), dpInt(38), Gravity.CENTER));
        touch.setOnClickListener(click);
        touch.setClickable(true);
        return touch;
    }

    /** أيقونة الحذف - نفس path الصفحة، ومعاها وصف لـ TalkBack. */
    private View trashIcon(String label, View.OnClickListener click) {
        Path path = new Path();
        path.moveTo(4f, 7f);
        path.lineTo(20f, 7f);
        path.moveTo(9.5f, 7f);
        path.lineTo(9.5f, 4.5f);
        path.lineTo(14.5f, 4.5f);
        path.lineTo(14.5f, 7f);
        path.moveTo(6.5f, 7f);
        path.lineTo(7.5f, 20f);
        path.lineTo(16.5f, 20f);
        path.lineTo(17.5f, 7f);
        PathIcon icon = new PathIcon(this, path, p.text, 1.7f, false);
        android.widget.FrameLayout box = new android.widget.FrameLayout(this);
        box.setPadding(dpInt(6), dpInt(6), dpInt(6), dpInt(6));   // .icon-btn{padding:6px}
        box.addView(icon, new android.widget.FrameLayout.LayoutParams(
                dpInt(15), dpInt(15), Gravity.CENTER));           // icon('trash', 15)
        box.setOnClickListener(click);
        box.setClickable(true);
        box.setContentDescription(label);
        return box;
    }

    /**
     * فقاعة الشات (أيقونة الواتساب في الصفحة):
     * M21 11.5 a8.5 8.5 0 0 1 -12.3 7.6 L3.5 21 l1.9 -5.2 A8.5 8.5 0 1 1 21 11.5 z
     */
    private Path chatBubblePath() {
        Path path = new Path();
        path.moveTo(21f, 11.5f);
        arcTo(path, 21f, 11.5f, 8.7f, 19.1f, 8.5f, false, true);
        path.lineTo(3.5f, 21f);
        path.lineTo(5.4f, 15.8f);
        arcTo(path, 5.4f, 15.8f, 21f, 11.5f, 8.5f, true, true);
        path.close();
        return path;
    }

    /** قوس دايري من نقطة لنقطة - نفس معادلة SVG (endpoint → center). */
    private static void arcTo(Path path, float x1, float y1, float x2, float y2,
                              float r, boolean largeArc, boolean sweep) {
        float rx = r, ry = r;
        float x1p = (x1 - x2) / 2f;
        float y1p = (y1 - y2) / 2f;
        float lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
        if (lambda > 1f) {
            // كاست صريح: `rx *= double` كان بيعمل تحويل ضيّق مستخبي (CodeQL ١/١ ٦:١٥ ص).
            rx = (float) (rx * Math.sqrt(lambda));
            ry = (float) (ry * Math.sqrt(lambda));
        }
        float num = rx * rx * ry * ry - rx * rx * y1p * y1p - ry * ry * x1p * x1p;
        float den = rx * rx * y1p * y1p + ry * ry * x1p * x1p;
        float coef = (float) Math.sqrt(Math.max(0f, num / den));
        if (largeArc == sweep) coef = -coef;
        float cxp = coef * (rx * y1p / ry);
        float cyp = coef * (-ry * x1p / rx);
        float cx = cxp + (x1 + x2) / 2f;
        float cy = cyp + (y1 + y2) / 2f;
        double theta1 = Math.atan2((y1p - cyp) / ry, (x1p - cxp) / rx);
        double theta2 = Math.atan2((-y1p - cyp) / ry, (-x1p - cxp) / rx);
        double delta = theta2 - theta1;
        if (sweep && delta < 0) delta += Math.PI * 2;
        if (!sweep && delta > 0) delta -= Math.PI * 2;
        RectF oval = new RectF(cx - rx, cy - ry, cx + rx, cy + ry);
        path.arcTo(oval, (float) Math.toDegrees(theta1), (float) Math.toDegrees(delta), false);
    }
//__END__

    // ═══════════════════════════════════════════════════════════════════
    //  عناصر مساعدة (Views صغيرة)
    // ═══════════════════════════════════════════════════════════════════

    /** divider شفاف بعرض معين - بيتخدم كـ gap بين عناصر صف. */
    private static final class GapDrawable extends android.graphics.drawable.Drawable {
        private final int size;

        GapDrawable(int size) {
            this.size = size;
        }

        @Override
        public void draw(Canvas canvas) {
        }

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return android.graphics.PixelFormat.TRANSPARENT;
        }

        @Override
        public int getIntrinsicWidth() {
            return size;
        }
    }

    /** صف بيلف على السطر اللي بعده لما يخلص مكان - نفس .row.wrap و .page-head و .seg. */
    private static final class WrapRow extends ViewGroup {
        private final int gap;

        WrapRow(Context context, int gapDp) {
            super(context);
            this.gap = Math.round(gapDp * context.getResources().getDisplayMetrics().density);
            setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getSize(widthSpec);
            int avail = Math.max(0, width - getPaddingLeft() - getPaddingRight());

            int x = 0, y = 0, lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                child.measure(MeasureSpec.makeMeasureSpec(avail, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + gap + cw > avail) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                x += (x > 0 ? gap : 0) + cw;
                if (ch > lineH) lineH = ch;
            }
            int height = y + lineH + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(width, resolveSize(height, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int avail = Math.max(0, getWidth() - getPaddingLeft() - getPaddingRight());
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;

            int x = 0, y = getPaddingTop(), lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + gap + cw > avail) {
                    x = 0;
                    y += lineH + gap;
                    lineH = 0;
                }
                int start = x + (x > 0 ? gap : 0);
                int left = rtl
                        ? getWidth() - getPaddingRight() - start - cw
                        : getPaddingLeft() + start;
                child.layout(left, y, left + cw, y + ch);
                x = start + cw;
                if (ch > lineH) lineH = ch;
            }
        }
    }

    /** أيقونة مرسومة من path في مساحة 24×24 (نفس أيقونات الصفحة). */
    private static final class PathIcon extends View {
        private final Path path;
        private final Paint paint;

        PathIcon(Context context, Path path, int color, float strokeWidth, boolean fill) {
            super(context);
            this.path = path;
            this.paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            this.paint.setColor(color);
            this.paint.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
            this.paint.setStrokeWidth(strokeWidth);
            this.paint.setStrokeCap(Paint.Cap.ROUND);
            this.paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth() - getPaddingLeft() - getPaddingRight();
            int h = getHeight() - getPaddingTop() - getPaddingBottom();
            if (w <= 0 || h <= 0) return;
            float scale = Math.min(w, h) / 24f;
            canvas.save();
            canvas.translate(getPaddingLeft(), getPaddingTop());
            canvas.scale(scale, scale);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }
}
