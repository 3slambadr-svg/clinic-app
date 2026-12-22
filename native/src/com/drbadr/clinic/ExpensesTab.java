/*
 * ExpensesTab.java — «المصروفات» (#/expenses) as a native Android screen.
 *
 * Copy of the live page: https://3slambadr-svg.github.io/clinic-app/  (read 22/12/2026)
 * Every colour, size, radius, spacing and icon path below is taken from the page's own
 * styles.css / app.js, not from a screenshot. Element order is the page's DOM order:
 *
 *   page-head : h1 «المصروفات» .......... «+ مصروف جديد»
 *   card 1    : «الشهر» field + «إجمالي الشهر» stat
 *   card 2    : «أنواع المصروفات» + «+ نوع» + the type pills (custom ones get «×»)
 *   grid k2   : «حسب النوع» (one row + a 6px gold bar per type, biggest first)
 *               «آخر المصروفات» (up to 12 rows: type / date · note / amount / delete)
 *               On a phone the page stacks these two cards 28px apart — 14px of grid gap
 *               plus 14px from the page's `.card + .card` — and that is reproduced here.
 *   sheet     : «مصروف جديد» → النوع (+) | المبلغ | التاريخ | ملاحظات | hint | حفظ · إلغاء
 *   sheet     : «نوع مصروف جديد» (from either «+» entry point)
 *
 * TWO PLACES NATIVE IS NOT BYTE-IDENTICAL — both deliberate, both a one-line swap:
 *   - the «النوع» select: the page gets its caret from the browser. The Spinner here
 *     wears the page's own field box (surface-2, r11, 1px #dde5ea) and draws no caret.
 *   - the card shadow: CSS `0 1px 2px rgba(15,27,36,.06), 0 8px 24px rgba(15,27,36,.06)`
 *     is Android elevation 2dp.
 *
 * WHAT TO SWAP FOR THE PROJECT'S SKIN
 *   Every visual helper lives in the nested class `Skin`. Replace these calls with the
 *   project's Skin calls and keep the numbers:
 *     Skin.text(ctx, pal, s, sizeSp, color, weight)   → TextView
 *     Skin.h3(ctx, pal, s)                            → card heading
 *     Skin.card(ctx, pal)                             → white card (r16, 1px line, pad 16)
 *     Skin.stat(ctx, pal, label, value, valSp, pv, ph)→ stat tile
 *     Skin.btn(ctx, pal, label, style)                → button (PRIMARY / SOFT_SM / GHOST)
 *     Skin.pill(ctx, pal, label, info)                → pill / chip
 *     Skin.fieldLabel(ctx, pal, s)                    → .field > span
 *     Skin.input(ctx, pal, radiusDp, padV, padH)      → EditText styled like the page
 *     Skin.hint(ctx, pal, s)                          → .hint
 *     Skin.money(pal, v)                              → «19,300 ج.م» (number bold, unit small)
 *     Skin.icon(ctx, pal, svgFragment, sizeDp, color) → line icon drawn from the page's SVG
 *     Skin.rounded(ctx, color, radiusDp)              → GradientDrawable
 *   The screen is admin-only on the page (`can('expenses')`, and assistants have
 *   expenses:false), so register the route only when isAllowed(data) is true.
 *
 * The screen is RTL, Arabic, and reads nothing but the Data interface below.
 */

package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.Spanned;
import android.text.method.DigitsKeyListener;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ExpensesTab {

    /* =====================================================================
     * 1) THE DATA THIS SCREEN READS  — implement against Firestore.
     *    Nothing else is needed; there is no placeholder data anywhere.
     * ===================================================================== */

    public interface Data {

        /** The page's can(perm). «expenses» gates the screen, «delete» the row trash icon. */
        boolean can(String perm);

        /** Month filter, ISO «yyyy-MM» (page: state.expenseMonth = today.slice(0,7)). */
        String expenseMonth();

        void setExpenseMonth(String monthIso);

        /** All expenses; this screen filters by month exactly like the page does. */
        List<Expense> expenses();

        /** Page's expenseCats(): the 8 built-ins in order, then the doctor's own types. */
        List<String> expenseCategories();

        /** Save a new expense. The implementation assigns `id`. */
        void addExpense(Expense e);

        void deleteExpense(String id);

        void addExpenseCategory(String name);

        void removeExpenseCategory(String name);
    }

    /** One row of the `expenses` collection, same field names as the page. */
    public static final class Expense {
        public String id;
        public String date;       // yyyy-MM-dd
        public String category;   // falls back to «أخرى» when empty, like the page
        public double amount;
        public String note;

        public Expense() {
        }

        public Expense(String date, String category, double amount, String note) {
            this.date = date;
            this.category = category;
            this.amount = amount;
            this.note = note;
        }
    }

    /** What the shell provides: its toast, its confirm dialog, its bottom-sheet modal. */
    public interface Host {

        void toast(String text);

        void confirm(String message, Runnable onYes);

        /** The shell's modal: title row with ✕, card padding 18dp. `body` is the form only. */
        void showSheet(String title, View body);

        void closeSheet();
    }

    /* =====================================================================
     * 2) THE PAGE'S OWN WORDS (copied from app.js, same spellings)
     * ===================================================================== */

    /** page: EXPENSE_CATS */
    public static final String[] BASE_CATEGORIES = {
            "خامات ومستلزمات", "رواتب", "إيجار", "كهربا ومياه",
            "صيانة أجهزة", "إنترنت وتليفون", "مواصلات", "أخرى"
    };

    static final String TXT_TITLE = "المصروفات";
    static final String TXT_NEW = "+ مصروف جديد";
    static final String TXT_MONTH = "الشهر";
    static final String TXT_MONTH_TOTAL = "إجمالي الشهر";
    static final String TXT_CATS = "أنواع المصروفات";
    static final String TXT_ADD_TYPE = "نوع";
    static final String TXT_CATS_HINT = "دوس \"+ نوع\" تضيف نوع من عندك، ويفضل محفوظ. الأنواع اللي ضفتها بس هي اللي بتنشال.";
    static final String TXT_BY_CAT = "حسب النوع";
    static final String TXT_RECENT = "آخر المصروفات";
    static final String TXT_EMPTY_MONTH = "مفيش مصروفات الشهر ده.";
    static final String TXT_EMPTY_ALL = "مفيش مصروفات مسجلة.";
    static final String TXT_OTHER_CAT = "أخرى";
    static final String TXT_CUR = "ج.م";
    static final String TXT_DOT = " · ";

    static final String TXT_BAD_MONTH = "الشهر بالشكل ده: شهر/سنة مثال 12/2026";
    static final String TXT_BAD_DATE = "التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026";
    static final String TXT_DEL_EXPENSE = "تحذف المصروف ده؟";
    static final String TXT_SAVED = "المصروف اتسجل";
    static final String TXT_CAT_ADDED = "النوع اتضاف: ";
    static final String TXT_CAT_REMOVED = "النوع اتشال من القايمة";

    static final String SHEET_EXPENSE = "مصروف جديد";
    static final String SHEET_CAT = "نوع مصروف جديد";
    static final String F_CAT = "النوع";
    static final String F_AMOUNT = "المبلغ";
    static final String F_DATE = "التاريخ";
    static final String F_NOTE = "ملاحظات";
    static final String F_CAT_NAME = "اسم النوع";
    static final String PH_MONTH = "12/2026";
    static final String PH_DATE = "16/12/2026";
    static final String PH_NOTE = "اختياري";
    static final String PH_CAT_NAME = "مثال: أدوات تعقيم";
    static final String HINT_EXPENSE = "علامة + جنب النوع بتضيف نوع من عندك، ويفضل محفوظ بعد كده.";
    static final String HINT_CAT = "النوع بيتحفظ مع بيانات العيادة، وبيفضل موجود في القايمة بعد كده.";
    static final String BTN_SAVE = "حفظ";
    static final String BTN_CANCEL = "إلغاء";
    static final String BTN_ADD_CAT = "إضافة النوع";
    static final String BTN_BACK = "رجوع";

    /** Confirm text for removing a custom type (page: delExpenseCat). */
    static String txtRemoveCat(String name) {
        return "تشيل نوع \"" + name + "\" من القايمة؟ المصروفات المسجلة بيه مش هتأثر.";
    }

    /* =====================================================================
     * 3) ICONS — the page's exact SVG fragments (ICON_PATHS in app.js),
     *    viewBox 0 0 24 24, fill none, stroke currentColor, width 1.7,
     *    round cap + join. Skin.icon() draws them.
     * ===================================================================== */

    static final String IC_PLUS = "<path d=\"M12 5v14M5 12h14\"/>";
    static final String IC_TRASH = "<path d=\"M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13\"/>";
    static final String IC_RECEIPT = "<path d=\"M6 3h12v18l-3-2-3 2-3-2-3 2z\"/><path d=\"M9.5 8h5M9.5 12h5\"/>";

    /* =====================================================================
     * 4) TYPE SCALE (rem × 16px → sp) — phone values, ≤560px where they differ
     * ===================================================================== */

    static final float TS_H1 = 17.6f;        // .page-head h1 1.1rem
    static final float TS_H3 = 16.32f;       // h3 1.02rem
    static final float TS_BODY = 15f;        // body 15px
    static final float TS_SMALL = 13.12f;    // .82rem
    static final float TS_HINT = 12.48f;     // .78rem
    static final float TS_LBL = 12.8f;       // .stat .lbl .8rem
    static final float TS_BTN = 14.72f;      // .btn .92rem
    static final float TS_BTN_SM = 13.12f;   // .btn.sm .82rem
    static final float TS_STAT_VAL = 20f;    // .stat .val 1.25rem (≤560px)
    static final float TS_MONTH_VAL = 18.4f; // month stat, inline 1.15rem
    static final float TS_WHO_B = 15.2f;     // .list-row .who b .95rem
    static final float TS_SM_TAG = 12.5f;    // <small> inside .who (UA 83.33% of 15px)

    /* =====================================================================
     * 5) PALETTE — the page's CSS variables, light and dark, verbatim.
     *    The shell decides which one is active; nothing here is invented.
     * ===================================================================== */

    public static final class Palette {
        public int bg, surface, surface2, text, muted, line;
        public int primary, primary2, primaryWeak;
        public int accent, accentWeak, accentLine;
        public int danger, dangerWeak, ok, okWeak, warn, warnWeak;

        static int c(String hex) {
            return Color.parseColor(hex);
        }

        public static Palette light() {
            Palette p = new Palette();
            p.bg = c("#f4f6f8");
            p.surface = c("#ffffff");
            p.surface2 = c("#eef2f5");
            p.text = c("#0f1b24");
            p.muted = c("#5c6b77");
            p.line = c("#dde5ea");
            p.primary = c("#0d9488");
            p.primary2 = c("#0f766e");
            p.primaryWeak = c("#e2f5f2");
            p.accent = c("#c19a3e");
            p.accentWeak = c("#fbf4e3");
            p.accentLine = c("#e7d7ac");
            p.danger = c("#d92d20");
            p.dangerWeak = c("#fdecea");
            p.ok = c("#15803d");
            p.okWeak = c("#e8f6ee");
            p.warn = c("#b45309");
            p.warnWeak = c("#fef3c7");
            return p;
        }

        /** [data-theme="dark"] in the page's stylesheet. */
        public static Palette dark() {
            Palette p = new Palette();
            p.bg = c("#0b1117");
            p.surface = c("#131c24");
            p.surface2 = c("#1a2530");
            p.text = c("#e9eff3");
            p.muted = c("#9aabb8");
            p.line = c("#25333f");
            p.primary = c("#2dd4bf");
            p.primary2 = c("#14b8a6");
            p.primaryWeak = c("#10312e");
            p.accent = c("#d9b25c");
            p.accentWeak = c("#2a2413");
            p.accentLine = c("#4d3f1d");
            p.danger = c("#f97066");
            p.dangerWeak = c("#331a18");
            p.ok = c("#4ade80");
            p.okWeak = c("#12281a");
            p.warn = c("#f5b54a");
            p.warnWeak = c("#2f2513");
            return p;
        }
    }

    /* =====================================================================
     * 6) SKIN — the only place with visual numbers. Swap for the project's.
     * ===================================================================== */

    static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    public static final class Skin {

        static final int CARD_R = 16;   // --r
        static final int SM_R = 10;     // --r-sm
        static final int BTN_R = 12;
        static final int INPUT_R = 11;
        static final int PILL_R = 999;

        public static final int PRIMARY = 1;
        public static final int SOFT_SM = 2;
        public static final int GHOST = 3;
        public static final int GHOST_SM = 4;

        /** CSS line-height 1.6 ≈ Android multiplier 1.33 (its multiplier sits on a ~1.2em line). */
        static final float LINE_16 = 1.33f;

        public static int dp(Context c, float v) {
            return Math.round(v * c.getResources().getDisplayMetrics().density);
        }

        static Typeface weight(int w) {
            if (w <= 400) {
                return Typeface.create(Typeface.DEFAULT, Typeface.NORMAL);
            }
            if (w >= 700) {
                return Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
            }
            if (Build.VERSION.SDK_INT >= 28) {
                return Typeface.create(Typeface.DEFAULT, 600, false);
            }
            return Typeface.create(Typeface.DEFAULT, Typeface.BOLD);
        }

        public static TextView text(Context c, Palette p, CharSequence s, float sizeSp, int color, int w) {
            TextView t = new TextView(c);
            t.setText(s);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
            t.setTextColor(color);
            t.setTypeface(weight(w));
            t.setIncludeFontPadding(true);
            t.setLineSpacing(0f, LINE_16);
            return t;
        }

        /** Card heading. The page's h3 is 1.02rem/700 with margin 0 0 .4em. */
        public static TextView h3(Context c, Palette p, String s) {
            TextView t = text(c, p, s, TS_H3, p.text, 700);
            return t;
        }

        public static GradientDrawable rounded(Context c, int color, int radiusDp) {
            return rounded(c, color, radiusDp, 0, 0);
        }

        public static GradientDrawable rounded(Context c, int color, int radiusDp, int strokeDp, int strokeColor) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setColor(color);
            d.setCornerRadius(dp(c, radiusDp));
            if (strokeDp > 0) {
                d.setStroke(dp(c, strokeDp), strokeColor);
            }
            return d;
        }

        /** .card — white, 1px line, r16, padding 16. Shadow is Android elevation (see comment). */
        public static LinearLayout card(Context c, Palette p) {
            LinearLayout l = new LinearLayout(c);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setBackground(rounded(c, p.surface, CARD_R, 1, p.line));
            int pad = dp(c, 16);
            l.setPadding(pad, pad, pad, pad);
            l.setElevation(dp(c, 2));
            return l;
        }

        public static LinearLayout stat(Context c, Palette p, String label, CharSequence value,
                                        float valSp, int padV, int padH) {
            LinearLayout l = new LinearLayout(c);
            l.setOrientation(LinearLayout.VERTICAL);
            l.setBackground(rounded(c, p.surface, CARD_R, 1, p.line));
            l.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
            l.setElevation(dp(c, 2));
            TextView lbl = text(c, p, label, TS_LBL, p.muted, 400);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
            lp.bottomMargin = dp(c, 4);
            l.addView(lbl, lp);
            l.addView(text(c, p, value, valSp, p.text, 800), new LinearLayout.LayoutParams(WRAP, WRAP));
            return l;
        }

        public static TextView btn(Context c, Palette p, String label, int style) {
            TextView t = new TextView(c);
            t.setText(label);
            t.setGravity(Gravity.CENTER);
            t.setIncludeFontPadding(true);
            t.setClickable(true);
            t.setFocusable(true);
            int padH;
            int padV;
            int radius;
            if (style == SOFT_SM || style == GHOST_SM) {
                padH = 11;
                padV = 6;
                radius = SM_R;
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, TS_BTN_SM);
            } else {
                padH = 16;
                padV = 10;
                radius = BTN_R;
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, TS_BTN);
            }
            t.setTypeface(weight(600));
            t.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
            switch (style) {
                case SOFT_SM:
                    t.setTextColor(p.primary2);
                    t.setBackground(rounded(c, p.primaryWeak, radius));
                    break;
                case GHOST:
                case GHOST_SM:
                    t.setTextColor(p.text);
                    t.setBackground(rounded(c, p.surface, radius, 1, p.line));
                    break;
                default:
                    t.setTextColor(Color.WHITE);
                    t.setBackground(rounded(c, p.primary, radius));
                    break;
            }
            return t;
        }

        /** .pill — r999, padding 3px 9px, 15px text (the page sets font:inherit on them). */
        public static TextView pill(Context c, Palette p, String label, boolean info) {
            TextView t = text(c, p, label, TS_BODY, info ? p.primary2 : p.muted, 400);
            t.setPadding(dp(c, 9), dp(c, 3), dp(c, 9), dp(c, 3));
            t.setBackground(rounded(c, info ? p.primaryWeak : p.surface2, PILL_R));
            t.setGravity(Gravity.CENTER);
            return t;
        }

        /** .field > span — .82rem/600 muted, 5px under it. */
        public static TextView fieldLabel(Context c, Palette p, String s) {
            return text(c, p, s, TS_SMALL, p.muted, 600);
        }

        /** .field input — padding 10px 12px, r11, 1px line, bg surface-2. */
        public static EditText input(Context c, Palette p, int radiusDp, int padV, int padH) {
            EditText e = new EditText(c);
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, TS_BODY);
            e.setTextColor(p.text);
            e.setHintTextColor(p.muted);
            e.setBackground(rounded(c, p.surface2, radiusDp, 1, p.line));
            e.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
            e.setIncludeFontPadding(true);
            e.setMaxLines(1);
            e.setImeOptions(EditorInfo.IME_ACTION_DONE);
            return e;
        }

        public static TextView hint(Context c, Palette p, String s) {
            return text(c, p, s, TS_HINT, p.muted, 400);
        }

        /** money() from the page: grouped number (LTR) + «ج.م» at .72em in muted. */
        public static CharSequence money(Palette p, double v) {
            double r = Math.round(v * 100d) / 100d;
            DecimalFormat f = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));
            String n = f.format(r);
            SpannableStringBuilder sb = new SpannableStringBuilder();
            int s0 = sb.length();
            sb.append('\u2066').append(n).append('\u2069');
            sb.setSpan(new StyleSpan(Typeface.BOLD), s0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(' ');
            int s1 = sb.length();
            sb.append(TXT_CUR);
            sb.setSpan(new RelativeSizeSpan(0.72f), s1, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(p.muted), s1, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            return sb;
        }

        /** A line icon from the page's own SVG fragment, 24-unit viewBox, stroke 1.7. */
        public static View icon(Context c, Palette p, String svgFragment, float sizeDp, int color) {
            SvgIcon v = new SvgIcon(c, svgFragment, color);
            int s = dp(c, sizeDp);
            v.setLayoutParams(new LinearLayout.LayoutParams(s, s));
            return v;
        }
    }

    /* =====================================================================
     * 7) ICON RENDERING — draws the page's SVG fragments exactly.
     *    viewBox 0 0 24 24 · fill none · stroke currentColor · width 1.7 ·
     *    linecap round · linejoin round  (same as the page's icon()).
     * ===================================================================== */

    static final class SvgIcon extends View {

        private final Path path;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        SvgIcon(Context c, String svgFragment, int color) {
            super(c);
            // المسار بيتحلّل مرة واحدة لكل شكل — مش مرة لكل أيقونة في كل صف
            path = Svg.cached(svgFragment);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.7f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            paint.setAntiAlias(true);
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            int h = MeasureSpec.getSize(hSpec);
            boolean wFree = MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED;
            boolean hFree = MeasureSpec.getMode(hSpec) == MeasureSpec.UNSPECIFIED;
            if (wFree && !hFree) {
                w = h;
            } else if (hFree && !wFree) {
                h = w;
            }
            int s = Math.min(w, h);
            setMeasuredDimension(s, s);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float s = Math.min(getWidth(), getHeight()) / 24f;
            canvas.save();
            canvas.scale(s, s);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }

    static final class Svg {

        private static final Pattern X = Pattern.compile("(?:^|\\s)x=\"([^\"]*)\"");
        private static final Pattern Y = Pattern.compile("(?:^|\\s)y=\"([^\"]*)\"");
        private static final Pattern W = Pattern.compile("(?:^|\\s)width=\"([^\"]*)\"");
        private static final Pattern H = Pattern.compile("(?:^|\\s)height=\"([^\"]*)\"");
        private static final Pattern RX = Pattern.compile("(?:^|\\s)rx=\"([^\"]*)\"");
        private static final Pattern RY = Pattern.compile("(?:^|\\s)ry=\"([^\"]*)\"");
        private static final Pattern CX = Pattern.compile("(?:^|\\s)cx=\"([^\"]*)\"");
        private static final Pattern CY = Pattern.compile("(?:^|\\s)cy=\"([^\"]*)\"");
        private static final Pattern R = Pattern.compile("(?:^|\\s)r=\"([^\"]*)\"");
        private static final Pattern D = Pattern.compile("(?:^|\\s)d=\"([^\"]*)\"");

        private static final java.util.Map<String, Path> PATHS = new java.util.HashMap<>();

        /** مسار متحلّل ومحفوظ — الأيقونات بتتكرر في كل صف، وتحليلها كل مرة كان بياكل الوقت. */
        static Path cached(String frag) {
            synchronized (PATHS) {
                Path p = PATHS.get(frag);
                if (p != null) return p;
                p = new Path();
                parse(frag, p);
                PATHS.put(frag, p);
                return p;
            }
        }

        static void parse(String frag, Path out) {
            int i = 0;
            while (i < frag.length()) {
                int a = frag.indexOf('<', i);
                if (a < 0) {
                    break;
                }
                int b = frag.indexOf('>', a);
                if (b < 0) {
                    break;
                }
                String tag = frag.substring(a + 1, b).trim();
                i = b + 1;
                if (tag.startsWith("path")) {
                    String d = get(D, tag);
                    if (d != null) {
                        addPathData(out, d);
                    }
                } else if (tag.startsWith("rect")) {
                    float x = f(get(X, tag));
                    float y = f(get(Y, tag));
                    float w = f(get(W, tag));
                    float h = f(get(H, tag));
                    float rx = f(get(RX, tag));
                    float ry = get(RY, tag) != null ? f(get(RY, tag)) : rx;
                    if (rx > 0f || ry > 0f) {
                        out.addRoundRect(new RectF(x, y, x + w, y + h), rx, ry, Path.Direction.CW);
                    } else {
                        out.addRect(x, y, x + w, y + h, Path.Direction.CW);
                    }
                } else if (tag.startsWith("circle")) {
                    out.addCircle(f(get(CX, tag)), f(get(CY, tag)), f(get(R, tag)), Path.Direction.CW);
                }
            }
        }

        static String get(Pattern p, String tag) {
            Matcher m = p.matcher(tag);
            return m.find() ? m.group(1) : null;
        }

        static float f(String s) {
            if (s == null || s.trim().isEmpty()) {
                return 0f;
            }
            try {
                return Float.parseFloat(s.trim());
            } catch (NumberFormatException e) {
                return 0f;
            }
        }

        static final class Scan {
            final String s;
            int pos;

            Scan(String s) {
                this.s = s;
            }

            void skipSep() {
                while (pos < s.length()) {
                    char c = s.charAt(pos);
                    if (c == ',' || c == ' ' || c == '\n' || c == '\r' || c == '\t') {
                        pos++;
                    } else {
                        break;
                    }
                }
            }

            boolean eof() {
                return pos >= s.length();
            }

            char peek() {
                return s.charAt(pos);
            }

            float num() {
                skipSep();
                int start = pos;
                if (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) {
                    pos++;
                }
                while (pos < s.length()
                        && (Character.isDigit(s.charAt(pos)) || s.charAt(pos) == '.')) {
                    pos++;
                }
                if (pos < s.length() && (s.charAt(pos) == 'e' || s.charAt(pos) == 'E')) {
                    int save = pos;
                    pos++;
                    if (pos < s.length() && (s.charAt(pos) == '-' || s.charAt(pos) == '+')) {
                        pos++;
                    }
                    int digits = pos;
                    while (pos < s.length() && Character.isDigit(s.charAt(pos))) {
                        pos++;
                    }
                    if (digits == pos) {
                        pos = save;
                    }
                }
                if (start == pos) {
                    pos++;
                    return 0f;
                }
                try {
                    return Float.parseFloat(s.substring(start, pos));
                } catch (NumberFormatException e) {
                    return 0f;
                }
            }

            boolean flag() {
                skipSep();
                if (pos < s.length() && (s.charAt(pos) == '0' || s.charAt(pos) == '1')) {
                    boolean v = s.charAt(pos) == '1';
                    pos++;
                    return v;
                }
                return num() != 0f;
            }
        }

        static void addPathData(Path p, String d) {
            Scan sc = new Scan(d);
            char cmd = 0;
            char last = 0;
            float cx = 0f;
            float cy = 0f;
            float sx = 0f;
            float sy = 0f;
            float px = 0f;
            float py = 0f;
            float qx = 0f;
            float qy = 0f;
            while (true) {
                sc.skipSep();
                if (sc.eof()) {
                    break;
                }
                char ch = sc.peek();
                if (Character.isLetter(ch)) {
                    cmd = ch;
                    sc.pos++;
                }
                boolean rel = Character.isLowerCase(cmd);
                switch (Character.toUpperCase(cmd)) {
                    case 'M': {
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        p.moveTo(x, y);
                        cx = sx = x;
                        cy = sy = y;
                        cmd = rel ? 'l' : 'L';
                        last = 'M';
                        break;
                    }
                    case 'L': {
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        p.lineTo(x, y);
                        cx = x;
                        cy = y;
                        last = 'L';
                        break;
                    }
                    case 'H': {
                        float x = sc.num();
                        if (rel) {
                            x += cx;
                        }
                        p.lineTo(x, cy);
                        cx = x;
                        last = 'H';
                        break;
                    }
                    case 'V': {
                        float y = sc.num();
                        if (rel) {
                            y += cy;
                        }
                        p.lineTo(cx, y);
                        cy = y;
                        last = 'V';
                        break;
                    }
                    case 'C': {
                        float x1 = sc.num();
                        float y1 = sc.num();
                        float x2 = sc.num();
                        float y2 = sc.num();
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x1 += cx;
                            y1 += cy;
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        px = x2;
                        py = y2;
                        cx = x;
                        cy = y;
                        last = 'C';
                        break;
                    }
                    case 'S': {
                        float x2 = sc.num();
                        float y2 = sc.num();
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        float x1 = cx;
                        float y1 = cy;
                        if (last == 'C' || last == 'S') {
                            x1 = 2f * cx - px;
                            y1 = 2f * cy - py;
                        }
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        px = x2;
                        py = y2;
                        cx = x;
                        cy = y;
                        last = 'S';
                        break;
                    }
                    case 'Q': {
                        float x1 = sc.num();
                        float y1 = sc.num();
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x1 += cx;
                            y1 += cy;
                            x += cx;
                            y += cy;
                        }
                        p.quadTo(x1, y1, x, y);
                        qx = x1;
                        qy = y1;
                        cx = x;
                        cy = y;
                        last = 'Q';
                        break;
                    }
                    case 'T': {
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        float x1 = cx;
                        float y1 = cy;
                        if (last == 'Q' || last == 'T') {
                            x1 = 2f * cx - qx;
                            y1 = 2f * cy - qy;
                        }
                        p.quadTo(x1, y1, x, y);
                        qx = x1;
                        qy = y1;
                        cx = x;
                        cy = y;
                        last = 'T';
                        break;
                    }
                    case 'A': {
                        float rx = sc.num();
                        float ry = sc.num();
                        float rot = sc.num();
                        boolean large = sc.flag();
                        boolean sweep = sc.flag();
                        float x = sc.num();
                        float y = sc.num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        arcTo(p, cx, cy, rx, ry, rot, large, sweep, x, y);
                        cx = x;
                        cy = y;
                        last = 'A';
                        break;
                    }
                    case 'Z': {
                        p.close();
                        cx = sx;
                        cy = sy;
                        last = 'Z';
                        break;
                    }
                    default:
                        return;
                }
            }
        }

        static void arcTo(Path p, float x0, float y0, float rx, float ry, float rotDeg,
                          boolean large, boolean sweep, float x, float y) {
            if (rx == 0f || ry == 0f) {
                p.lineTo(x, y);
                return;
            }
            rx = Math.abs(rx);
            ry = Math.abs(ry);
            double phi = Math.toRadians(rotDeg);
            double cosPhi = Math.cos(phi);
            double sinPhi = Math.sin(phi);
            double dx2 = (x0 - x) / 2.0;
            double dy2 = (y0 - y) / 2.0;
            double x1p = cosPhi * dx2 + sinPhi * dy2;
            double y1p = -sinPhi * dx2 + cosPhi * dy2;
            double lambda = (x1p * x1p) / (rx * (double) rx) + (y1p * y1p) / (ry * (double) ry);
            if (lambda > 1) {
                double k = Math.sqrt(lambda);
                rx = (float) (rx * k);
                ry = (float) (ry * k);
            }
            double rx2 = rx * (double) rx;
            double ry2 = ry * (double) ry;
            double n = rx2 * ry2 - rx2 * y1p * y1p - ry2 * x1p * x1p;
            double den = rx2 * y1p * y1p + ry2 * x1p * x1p;
            double co = den == 0 ? 0 : Math.sqrt(Math.max(0, n / den));
            if (large == sweep) {
                co = -co;
            }
            double cxp = co * (rx * y1p / ry);
            double cyp = co * (-ry * x1p / rx);
            double cx = cosPhi * cxp - sinPhi * cyp + (x0 + x) / 2.0;
            double cy = sinPhi * cxp + cosPhi * cyp + (y0 + y) / 2.0;
            double ux = (x1p - cxp) / rx;
            double uy = (y1p - cyp) / ry;
            double vx = (-x1p - cxp) / rx;
            double vy = (-y1p - cyp) / ry;
            double a1 = Math.atan2(uy, ux);
            double da = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
            if (!sweep && da > 0) {
                da -= 2 * Math.PI;
            }
            if (sweep && da < 0) {
                da += 2 * Math.PI;
            }
            int segs = (int) Math.ceil(Math.abs(da) / (Math.PI / 2));
            if (segs < 1) {
                segs = 1;
            }
            double step = da / segs;
            double t = 4.0 / 3.0 * Math.tan(step / 4.0);
            double ang = a1;
            double sx = x0;
            double sy = y0;
            for (int i = 0; i < segs; i++) {
                double a2 = ang + step;
                double c1 = Math.cos(ang);
                double s1 = Math.sin(ang);
                double c2 = Math.cos(a2);
                double s2 = Math.sin(a2);
                double ex = cx + rx * c2 * cosPhi - ry * s2 * sinPhi;
                double ey = cy + rx * c2 * sinPhi + ry * s2 * cosPhi;
                double k1x = sx + t * (-rx * s1 * cosPhi - ry * c1 * sinPhi);
                double k1y = sy + t * (-rx * s1 * sinPhi + ry * c1 * cosPhi);
                double k2x = ex - t * (-rx * s2 * cosPhi - ry * c2 * sinPhi);
                double k2y = ey - t * (-rx * s2 * sinPhi + ry * c2 * cosPhi);
                p.cubicTo((float) k1x, (float) k1y, (float) k2x, (float) k2y, (float) ex, (float) ey);
                sx = ex;
                sy = ey;
                ang = a2;
            }
        }
    }

    /** A wrapping row, the native stand-in for the page's `.wrap` flex line. */
    static final class FlowRow extends ViewGroup {

        private final int gap;
        private final List<int[]> at = new ArrayList<int[]>();

        FlowRow(Context c, int gapPx) {
            super(c);
            this.gap = gapPx;
        }

        @Override
        protected ViewGroup.LayoutParams generateDefaultLayoutParams() {
            return new ViewGroup.LayoutParams(WRAP, WRAP);
        }

        @Override
        protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) {
            return p;
        }

        @Override
        protected boolean checkLayoutParams(ViewGroup.LayoutParams p) {
            return p != null;
        }

        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int width = MeasureSpec.getSize(wSpec);
            int avail = width - getPaddingLeft() - getPaddingRight();
            at.clear();
            int x = 0;
            int y = 0;
            int rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) {
                    at.add(new int[]{0, y});
                    continue;
                }
                ch.measure(MeasureSpec.makeMeasureSpec(avail, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = ch.getMeasuredWidth();
                int chh = ch.getMeasuredHeight();
                if (x > 0 && x + cw > avail) {
                    x = 0;
                    y += rowH + gap;
                    rowH = 0;
                }
                at.add(new int[]{x, y});
                x += cw + gap;
                if (chh > rowH) {
                    rowH = chh;
                }
            }
            int total = y + rowH + getPaddingTop() + getPaddingBottom();
            int h = MeasureSpec.getMode(hSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(hSpec) : total;
            setMeasuredDimension(width, h);
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            int w = getWidth();
            for (int i = 0; i < getChildCount() && i < at.size(); i++) {
                View ch = getChildAt(i);
                if (ch.getVisibility() == GONE) {
                    continue;
                }
                int[] pos = at.get(i);
                int cw = ch.getMeasuredWidth();
                int left = rtl ? (w - getPaddingRight() - pos[0] - cw) : (getPaddingLeft() + pos[0]);
                int top = getPaddingTop() + pos[1];
                ch.layout(left, top, left + cw, top + ch.getMeasuredHeight());
            }
        }
    }

    /* =====================================================================
     * 8) THE SCREEN — page order, top to bottom, nothing added.
     * ===================================================================== */

    private final Context ctx;
    private final Data data;
    private final Host host;
    private final Palette pal;

    private ScrollView root;
    private LinearLayout column;
    private boolean applyViewPadding = true;

    public ExpensesTab(Context ctx, Data data, Host host, Palette palette) {
        this.ctx = ctx;
        this.data = data;
        this.host = host;
        this.pal = palette == null ? Palette.light() : palette;
    }

    public ExpensesTab(Context ctx, Data data, Host host) {
        this(ctx, data, host, com.drbadr.clinic.Skin.dark ? Palette.dark() : Palette.light());
    }

    /** Admin-only on the page: nav perm «expenses», assistants have expenses:false. */
    public static boolean isAllowed(Data d) {
        return d != null && d.can("expenses");
    }

    int dp(float v) {
        return Skin.dp(ctx, v);
    }

    /** Call when the shell already applies the page's .view padding (14 / 12 / 104). */
    public ExpensesTab withoutViewPadding() {
        applyViewPadding = false;
        return this;
    }

    /**
     * Builds the screen. Route to it only when isAllowed(data); if it is called anyway it
     * returns an empty view instead of showing anything the user may not see.
     */
    public View build() {
        if (!isAllowed(data)) {
            return new FrameLayout(ctx);
        }
        root = new ScrollView(ctx);
        root.setFillViewport(true);
        root.setBackgroundColor(pal.bg);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column = new LinearLayout(ctx);
        column.setOrientation(LinearLayout.VERTICAL);
        if (applyViewPadding) {
            // .view on a phone: padding 14px 12px 104px (the bottom clears the app's bottom bar)
            column.setPadding(dp(12), dp(14), dp(12), dp(104));
        }
        root.addView(column, new ScrollView.LayoutParams(MATCH, WRAP));
        render();
        return root;
    }

    /** Re-render in place, the way the page calls render() after every change. */
    public void refresh() {
        if (column != null) {
            render();
        }
    }

    private void render() {
        // the page re-renders the whole view and the browser keeps the scroll position;
        // a native rebuild starts at the top, so put it back
        final int keepY = root == null ? 0 : root.getScrollY();
        column.removeAllViews();
        addPageHead();
        addMonthCard();
        addTypesCard();
        addByTypeCard();
        addRecentCard();
        if (keepY > 0 && root != null) {
            root.post(new Runnable() {
                @Override
                public void run() {
                    root.scrollTo(0, keepY);
                }
            });
        }
    }

    /* ---------------------------------------------------------------- head */

    private void addPageHead() {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Skin.text(ctx, pal, TXT_TITLE, TS_H1, pal.text, 700),
                new LinearLayout.LayoutParams(WRAP, WRAP));

        View spacer = new View(ctx);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView add = Skin.btn(ctx, pal, TXT_NEW, Skin.PRIMARY);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openExpenseSheet(new Draft());
            }
        });
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(WRAP, WRAP);
        al.setMarginStart(dp(12));   // .page-head gap 12
        head.addView(add, al);

        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(MATCH, WRAP);
        hl.bottomMargin = dp(16);    // .page-head margin-bottom 16
        column.addView(head, hl);
    }

    /* --------------------------------------------------- month + total card */

    private void addMonthCard() {
        LinearLayout card = Skin.card(ctx, pal);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout field = new LinearLayout(ctx);
        field.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = Skin.fieldLabel(ctx, pal, TXT_MONTH);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(WRAP, WRAP);
        ll.bottomMargin = dp(5);
        field.addView(lbl, ll);

        final EditText month = Skin.input(ctx, pal, Skin.SM_R, 8, 10);
        month.setHint(PH_MONTH);
        month.setText(myOf(data.expenseMonth()));
        month.setTextDirection(View.TEXT_DIRECTION_LTR);
        month.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);   // dir=ltr field
        month.setKeyListener(DigitsKeyListener.getInstance("0123456789/-."));
        field.addView(month, new LinearLayout.LayoutParams(dp(110), WRAP));

        final Runnable commit = new Runnable() {
            @Override
            public void run() {
                String iso = parseMY(month.getText().toString());
                if (iso == null) {
                    host.toast(TXT_BAD_MONTH);
                    month.setText(myOf(data.expenseMonth()));
                    return;
                }
                if (iso.equals(data.expenseMonth())) {
                    month.setText(myOf(iso));
                    return;                  // nothing changed: no rebuild, no jump to top
                }
                data.setExpenseMonth(iso);
                column.post(new Runnable() {
                    @Override
                    public void run() {
                        render();
                    }
                });
            }
        };
        month.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) {
                    commit.run();
                }
            }
        });
        month.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                commit.run();
                return true;
            }
        });
        row.addView(field, new LinearLayout.LayoutParams(WRAP, WRAP));

        View spacer = new View(ctx);
        row.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));   // .right: margin-inline-start auto

        row.addView(Skin.stat(ctx, pal, TXT_MONTH_TOTAL, Skin.money(pal, monthTotal()),
                TS_MONTH_VAL, 8, 14), new LinearLayout.LayoutParams(WRAP, WRAP));

        card.addView(row, new LinearLayout.LayoutParams(MATCH, WRAP));
        column.addView(card, new LinearLayout.LayoutParams(MATCH, WRAP));
    }

    /* ------------------------------------------------------- types card */

    private void addTypesCard() {
        LinearLayout card = Skin.card(ctx, pal);
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.addView(Skin.h3(ctx, pal, TXT_CATS), new LinearLayout.LayoutParams(WRAP, WRAP));

        View spacer = new View(ctx);
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        // .btn.soft.sm with the plus icon: padding 6px 11px, r10, icon 15, 2px gap
        LinearLayout addType = new LinearLayout(ctx);
        addType.setOrientation(LinearLayout.HORIZONTAL);
        addType.setGravity(Gravity.CENTER_VERTICAL);
        addType.setClickable(true);
        addType.setBackground(Skin.rounded(ctx, pal.primaryWeak, Skin.SM_R));
        addType.setPadding(dp(11), dp(6), dp(11), dp(6));
        addType.addView(Skin.icon(ctx, pal, IC_PLUS, 15, pal.primary2));
        TextView addLabel = Skin.text(ctx, pal, TXT_ADD_TYPE, TS_BTN_SM, pal.primary2, 600);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(WRAP, WRAP);
        al.setMarginStart(dp(2));
        addType.addView(addLabel, al);
        addType.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openCategorySheet(null);
            }
        });
        head.addView(addType, new LinearLayout.LayoutParams(WRAP, WRAP));
        card.addView(head, new LinearLayout.LayoutParams(MATCH, WRAP));

        FlowRow pills = new FlowRow(ctx, dp(6));
        for (final String name : categories()) {
            final boolean custom = !isBaseCategory(name);
            LinearLayout chip = new LinearLayout(ctx);
            chip.setOrientation(LinearLayout.HORIZONTAL);
            chip.setGravity(Gravity.CENTER_VERTICAL);
            chip.setBackground(Skin.rounded(ctx, custom ? pal.primaryWeak : pal.surface2, Skin.PILL_R));
            chip.setPadding(dp(9), dp(3), dp(9), dp(3));
            chip.addView(Skin.text(ctx, pal, name, TS_BODY, custom ? pal.primary2 : pal.muted, 400));
            if (custom) {
                TextView x = Skin.text(ctx, pal, "×", 17.6f, pal.text, 400);
                x.setClickable(true);
                x.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        host.confirm(txtRemoveCat(name), new Runnable() {
                            @Override
                            public void run() {
                                data.removeExpenseCategory(name);
                                host.toast(TXT_CAT_REMOVED);
                                render();
                            }
                        });
                    }
                });
                LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(WRAP, WRAP);
                xl.setMarginStart(dp(5));   // .pill gap 5
                chip.addView(x, xl);
            }
            pills.addView(chip);
        }
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(MATCH, WRAP);
        pl.topMargin = dp(10);   // .wrap margin-top 10
        card.addView(pills, pl);

        TextView hint = Skin.hint(ctx, pal, TXT_CATS_HINT);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(MATCH, WRAP);
        hl.topMargin = dp(8);
        card.addView(hint, hl);

        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH, WRAP);
        cl.topMargin = dp(14);   // .card + .card
        column.addView(card, cl);
    }

    /* --------------------------------------------------------- حسب النوع */

    private void addByTypeCard() {
        LinearLayout card = Skin.card(ctx, pal);
        card.addView(Skin.h3(ctx, pal, TXT_BY_CAT), h3Lp());

        List<Expense> list = monthList();
        double total = 0;
        Map<String, Double> byCat = new LinkedHashMap<String, Double>();
        for (Expense e : list) {
            String key = categoryOf(e);
            Double had = byCat.get(key);
            byCat.put(key, (had == null ? 0d : had) + e.amount);
            total += e.amount;
        }
        List<Map.Entry<String, Double>> cats = new ArrayList<Map.Entry<String, Double>>(byCat.entrySet());
        Collections.sort(cats, new Comparator<Map.Entry<String, Double>>() {
            @Override
            public int compare(Map.Entry<String, Double> a, Map.Entry<String, Double> b) {
                return Double.compare(b.getValue(), a.getValue());   // biggest first
            }
        });

        if (cats.isEmpty()) {
            card.addView(Skin.text(ctx, pal, TXT_EMPTY_MONTH, TS_SMALL, pal.muted, 400),
                    new LinearLayout.LayoutParams(MATCH, WRAP));
        } else {
            for (Map.Entry<String, Double> en : cats) {
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.addView(Skin.text(ctx, pal, en.getKey(), TS_SMALL, pal.text, 400),
                        new LinearLayout.LayoutParams(0, WRAP, 1f));
                TextView amount = Skin.text(ctx, pal, Skin.money(pal, en.getValue()), TS_SMALL, pal.text, 400);
                LinearLayout.LayoutParams aml = new LinearLayout.LayoutParams(WRAP, WRAP);
                aml.setMarginStart(dp(10));
                row.addView(amount, aml);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(MATCH, WRAP);
                rl.topMargin = dp(8);
                card.addView(row, rl);

                int pct = total > 0 ? (int) Math.round(en.getValue() / total * 100d) : 0;
                LinearLayout track = new LinearLayout(ctx);
                track.setOrientation(LinearLayout.HORIZONTAL);
                track.setBackground(Skin.rounded(ctx, pal.surface2, 99));
                View fill = new View(ctx);
                fill.setBackground(Skin.rounded(ctx, pal.accent, 99));
                track.addView(fill, new LinearLayout.LayoutParams(0, MATCH, pct / 100f));
                View rest = new View(ctx);
                track.addView(rest, new LinearLayout.LayoutParams(0, MATCH, (100 - pct) / 100f));
                LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(MATCH, dp(6));
                tl.topMargin = dp(4);
                card.addView(track, tl);
            }
        }

        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH, WRAP);
        cl.topMargin = dp(14);   // .grid margin-top 14
        column.addView(card, cl);
    }

    /* ----------------------------------------------------- آخر المصروفات */

    private void addRecentCard() {
        LinearLayout card = Skin.card(ctx, pal);
        card.addView(Skin.h3(ctx, pal, TXT_RECENT), h3Lp());

        List<Expense> list = monthList();
        if (list.isEmpty()) {
            card.addView(Skin.text(ctx, pal, TXT_EMPTY_ALL, TS_SMALL, pal.muted, 400),
                    new LinearLayout.LayoutParams(MATCH, WRAP));
        } else {
            int n = Math.min(12, list.size());   // page: list.slice(0, 12)
            for (int i = 0; i < n; i++) {
                final Expense e = list.get(i);
                LinearLayout item = new LinearLayout(ctx);
                item.setOrientation(LinearLayout.HORIZONTAL);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setBackground(Skin.rounded(ctx, pal.surface, 14, 1, pal.line));
                item.setPadding(dp(12), dp(12), dp(12), dp(12));   // .list-item padding 12

                LinearLayout who = new LinearLayout(ctx);
                who.setOrientation(LinearLayout.VERTICAL);
                TextView title = Skin.text(ctx, pal, categoryOf(e), TS_WHO_B, pal.text, 700);
                title.setMaxLines(1);
                title.setEllipsize(TextUtils.TruncateAt.END);
                who.addView(title, new LinearLayout.LayoutParams(MATCH, WRAP));

                StringBuilder sub = new StringBuilder(dmy(e.date));
                if (e.note != null && !e.note.trim().isEmpty()) {
                    sub.append(TXT_DOT).append(e.note);
                }
                TextView small = Skin.text(ctx, pal, sub.toString(), TS_SM_TAG, pal.muted, 400);
                small.setMaxLines(1);
                small.setEllipsize(TextUtils.TruncateAt.END);
                who.addView(small, new LinearLayout.LayoutParams(MATCH, WRAP));
                item.addView(who, new LinearLayout.LayoutParams(0, WRAP, 1f));

                TextView amount = Skin.text(ctx, pal, Skin.money(pal, e.amount), TS_BODY, pal.text, 700);
                LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(WRAP, WRAP);
                ml.setMarginStart(dp(12));   // .list-item gap 12
                item.addView(amount, ml);

                if (data.can("delete")) {
                    FrameLayout del = new FrameLayout(ctx);
                    del.setBackground(Skin.rounded(ctx, Color.TRANSPARENT, Skin.SM_R));
                    del.setPadding(dp(5), dp(5), dp(5), dp(5));
                    del.addView(Skin.icon(ctx, pal, IC_TRASH, 15, pal.text),
                            new FrameLayout.LayoutParams(dp(15), dp(15)));
                    del.setClickable(true);
                    del.setOnClickListener(new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            host.confirm(TXT_DEL_EXPENSE, new Runnable() {
                                @Override
                                public void run() {
                                    data.deleteExpense(e.id);
                                    render();
                                }
                            });
                        }
                    });
                    LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(WRAP, WRAP);
                    dl.setMarginStart(dp(12));
                    item.addView(del, dl);
                }

                LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(MATCH, WRAP);
                if (i > 0) {
                    il.topMargin = dp(8);   // .list-item + .list-item
                }
                card.addView(item, il);
            }
        }

        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(MATCH, WRAP);
        // the page stacks the two .grid.k2 cards on a phone: 14px grid gap + 14px .card + .card
        cl.topMargin = dp(28);
        column.addView(card, cl);
    }

    /* =====================================================================
     * 9) «مصروف جديد» and «نوع مصروف جديد» — the page's two sheets
     * ===================================================================== */

    /** What the expense form keeps while the «+ نوع» sheet is open (page: state.expenseDraft). */
    static final class Draft {
        String amount = "";
        String date = todayIso();
        String note = "";
        String category;
    }

    private void openExpenseSheet(final Draft draft) {
        final List<String> cats = categories();

        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        /* --- .field-row 1: النوع (+ plus) | المبلغ --- */
        LinearLayout catField = new LinearLayout(ctx);
        catField.setOrientation(LinearLayout.VERTICAL);
        TextView catLbl = Skin.fieldLabel(ctx, pal, F_CAT);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(WRAP, WRAP);
        cl.bottomMargin = dp(5);
        catField.addView(catLbl, cl);

        LinearLayout catRow = new LinearLayout(ctx);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catRow.setGravity(Gravity.CENTER_VERTICAL);

        final Spinner sp = new Spinner(ctx);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, cats) {
            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getView(position, convertView, parent);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, TS_BODY);
                t.setTextColor(pal.text);
                t.setTypeface(Skin.weight(400));
                return t;
            }

            @Override
            public View getDropDownView(int position, View convertView, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(position, convertView, parent);
                t.setTextSize(TypedValue.COMPLEX_UNIT_SP, TS_BODY);
                t.setTextColor(pal.text);
                return t;
            }
        };
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        sp.setBackground(Skin.rounded(ctx, pal.surface2, Skin.INPUT_R, 1, pal.line));
        sp.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (draft.category != null) {
            int idx = cats.indexOf(draft.category);
            if (idx >= 0) {
                sp.setSelection(idx);
            }
        }
        catRow.addView(sp, new LinearLayout.LayoutParams(0, WRAP, 1f));

        // .icon-btn: the plus sits immediately on the start side of the select
        FrameLayout plusBtn = new FrameLayout(ctx);
        plusBtn.setBackground(Skin.rounded(ctx, Color.TRANSPARENT, Skin.SM_R));
        plusBtn.setPadding(dp(6), dp(6), dp(6), dp(6));
        plusBtn.addView(Skin.icon(ctx, pal, IC_PLUS, 18, pal.text),
                new FrameLayout.LayoutParams(dp(18), dp(18)));
        plusBtn.setClickable(true);
        LinearLayout.LayoutParams pl = new LinearLayout.LayoutParams(WRAP, WRAP);
        pl.setMarginStart(dp(6));   // .row gap 6 inside the field
        catRow.addView(plusBtn, pl);

        catField.addView(catRow, new LinearLayout.LayoutParams(MATCH, WRAP));
        body.addView(catField, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout amtField = new LinearLayout(ctx);
        amtField.setOrientation(LinearLayout.VERTICAL);
        TextView amtLbl = Skin.fieldLabel(ctx, pal, F_AMOUNT);
        amtField.addView(amtLbl, fieldLp());
        final EditText amount = Skin.input(ctx, pal, Skin.INPUT_R, 10, 12);
        amount.setInputType(InputType.TYPE_CLASS_NUMBER);
        amount.setText(draft.amount);
        amtField.addView(amount, new LinearLayout.LayoutParams(MATCH, WRAP));
        body.addView(amtField, new LinearLayout.LayoutParams(MATCH, WRAP));

        /* --- .field-row 2: التاريخ | ملاحظات --- */
        final String[] isoDate = new String[]{draft.date};
        LinearLayout dateField = new LinearLayout(ctx);
        dateField.setOrientation(LinearLayout.VERTICAL);
        TextView dateLbl = Skin.fieldLabel(ctx, pal, F_DATE);
        dateField.addView(dateLbl, fieldLp());
        final EditText dateText = Skin.input(ctx, pal, Skin.INPUT_R, 10, 12);
        dateText.setHint(PH_DATE);
        dateText.setText(dmy(isoDate[0]));
        dateText.setTextDirection(View.TEXT_DIRECTION_LTR);
        dateText.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);
        dateText.setKeyListener(DigitsKeyListener.getInstance("0123456789/-."));
        dateField.addView(dateText, new LinearLayout.LayoutParams(MATCH, WRAP));
        body.addView(dateField, new LinearLayout.LayoutParams(MATCH, WRAP));

        final Runnable commitDate = new Runnable() {
            @Override
            public void run() {
                String parsed = parseDMY(dateText.getText().toString());
                if (parsed == null) {
                    host.toast(TXT_BAD_DATE);          // page: toast, then put the old date back
                    dateText.setText(dmy(isoDate[0]));
                    return;
                }
                isoDate[0] = parsed;
                dateText.setText(dmy(parsed));
            }
        };
        dateText.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                if (!hasFocus) {
                    commitDate.run();
                }
            }
        });

        LinearLayout noteField = new LinearLayout(ctx);
        noteField.setOrientation(LinearLayout.VERTICAL);
        TextView noteLbl = Skin.fieldLabel(ctx, pal, F_NOTE);
        noteField.addView(noteLbl, fieldLp());
        final EditText note = Skin.input(ctx, pal, Skin.INPUT_R, 10, 12);
        note.setHint(PH_NOTE);
        note.setText(draft.note);
        noteField.addView(note, new LinearLayout.LayoutParams(MATCH, WRAP));
        body.addView(noteField, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView hint = Skin.hint(ctx, pal, HINT_EXPENSE);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(MATCH, WRAP);
        hl.topMargin = dp(2);
        body.addView(hint, hl);

        /* --- .modal-foot: حفظ · إلغاء --- */
        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        TextView save = Skin.btn(ctx, pal, BTN_SAVE, Skin.PRIMARY);
        TextView cancel = Skin.btn(ctx, pal, BTN_CANCEL, Skin.GHOST);
        foot.addView(save, new LinearLayout.LayoutParams(0, WRAP, 1f));
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(0, WRAP, 1f);
        c2.setMarginStart(dp(8));   // .modal-foot gap 8
        foot.addView(cancel, c2);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(MATCH, WRAP);
        fl.topMargin = dp(16);      // .modal-foot margin-top 16
        body.addView(foot, fl);

        plusBtn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Draft keep = new Draft();
                keep.amount = amount.getText().toString();
                keep.date = isoDate[0];
                keep.note = note.getText().toString();
                openCategorySheet(keep);        // page keeps the draft and comes back to it
            }
        });

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String typed = parseDMY(dateText.getText().toString());
                if (typed != null) {
                    isoDate[0] = typed;
                }
                double amt = parseAmount(amount.getText().toString());
                if (amt < 1) {
                    amount.requestFocus();      // page: the amount input is required, min 1
                    return;
                }
                Object sel = sp.getSelectedItem();
                String cat = sel == null ? TXT_OTHER_CAT : sel.toString();
                data.addExpense(new Expense(isoDate[0], cat, amt, note.getText().toString().trim()));
                host.closeSheet();
                host.toast(TXT_SAVED);
                render();
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                host.closeSheet();
            }
        });

        host.showSheet(SHEET_EXPENSE, body);
    }

    /** «نوع مصروف جديد». returnTo != null → go back to the expense form with the new type picked. */
    private void openCategorySheet(final Draft returnTo) {
        LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);

        LinearLayout field = new LinearLayout(ctx);
        field.setOrientation(LinearLayout.VERTICAL);
        TextView lbl = Skin.fieldLabel(ctx, pal, F_CAT_NAME);
        field.addView(lbl, fieldLp());
        final EditText name = Skin.input(ctx, pal, Skin.INPUT_R, 10, 12);
        name.setHint(PH_CAT_NAME);
        name.setInputType(InputType.TYPE_CLASS_TEXT);
        field.addView(name, new LinearLayout.LayoutParams(MATCH, WRAP));
        body.addView(field, new LinearLayout.LayoutParams(MATCH, WRAP));

        TextView hint = Skin.hint(ctx, pal, HINT_CAT);
        body.addView(hint, new LinearLayout.LayoutParams(MATCH, WRAP));

        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        TextView add = Skin.btn(ctx, pal, BTN_ADD_CAT, Skin.PRIMARY);
        TextView back = Skin.btn(ctx, pal, BTN_BACK, Skin.GHOST);
        foot.addView(add, new LinearLayout.LayoutParams(0, WRAP, 1f));
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(0, WRAP, 1f);
        bl.setMarginStart(dp(8));
        foot.addView(back, bl);
        LinearLayout.LayoutParams fl = new LinearLayout.LayoutParams(MATCH, WRAP);
        fl.topMargin = dp(16);
        body.addView(foot, fl);

        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String n = name.getText().toString().trim();
                if (n.isEmpty()) {
                    name.requestFocus();        // page: the type name is required
                    return;
                }
                data.addExpenseCategory(n);
                host.toast(TXT_CAT_ADDED + n);
                if (returnTo != null) {
                    returnTo.category = n;
                    openExpenseSheet(returnTo);
                } else {
                    host.closeSheet();
                    render();
                }
            }
        });
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (returnTo != null) {
                    openExpenseSheet(returnTo);
                } else {
                    host.closeSheet();
                    render();
                }
            }
        });

        host.showSheet(SHEET_CAT, body);
    }

    /* =====================================================================
     * 10) SMALL HELPERS — month filtering, ordering, dates, money
     * ===================================================================== */

    private LinearLayout.LayoutParams fieldLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP, WRAP);
        lp.bottomMargin = dp(5);   // .field > span margin-bottom 5px
        return lp;
    }

    private LinearLayout.LayoutParams h3Lp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH, WRAP);
        lp.bottomMargin = dp(6);   // h3 margin 0 0 .4em
        return lp;
    }

    /** Expenses of the selected month, newest first (page: filter by yyyy-MM, sort date desc). */
    private List<Expense> monthList() {
        String m = data.expenseMonth();
        List<Expense> out = new ArrayList<Expense>();
        List<Expense> all = data.expenses();
        if (all != null) {
            for (Expense e : all) {
                if (e == null || e.date == null || e.date.length() < 7) {
                    continue;
                }
                if (e.date.substring(0, 7).equals(m)) {
                    out.add(e);
                }
            }
        }
        Collections.sort(out, new Comparator<Expense>() {
            @Override
            public int compare(Expense a, Expense b) {
                return str(b.date).compareTo(str(a.date));
            }
        });
        return out;
    }

    private double monthTotal() {
        double t = 0;
        for (Expense e : monthList()) {
            t += e.amount;
        }
        return t;
    }

    /** Built-ins in the page's order, then the doctor's own types (duplicates dropped). */
    private List<String> categories() {
        List<String> out = new ArrayList<String>();
        for (String s : BASE_CATEGORIES) {
            out.add(s);
        }
        List<String> custom = data.expenseCategories();
        if (custom != null) {
            for (String s : custom) {
                if (s == null || s.trim().isEmpty() || out.contains(s)) {
                    continue;
                }
                out.add(s);
            }
        }
        return out;
    }

    private static boolean isBaseCategory(String name) {
        for (String s : BASE_CATEGORIES) {
            if (s.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static String categoryOf(Expense e) {
        return (e.category == null || e.category.trim().isEmpty()) ? TXT_OTHER_CAT : e.category;
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }

    /** «2026-12» → «12/2026» (page: myOf). */
    static String myOf(String iso) {
        if (iso == null) {
            return "";
        }
        String[] p = iso.split("-");
        return p.length >= 2 ? p[1] + "/" + p[0] : "";
    }

    /** «2026-12-22» → «22/12/2026» (page: dmy). */
    static String dmy(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        String[] p = iso.substring(0, 10).split("-");
        return p.length == 3 ? p[2] + "/" + p[1] + "/" + p[0] : "";
    }

    private static final Pattern MY = Pattern.compile("^(\\d{1,2})\\s*[/\\-.]\\s*(\\d{4})$");
    private static final Pattern DMY = Pattern.compile("^(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})$");

    /** «12/2026» → «2026-12», or null (page: parseMY). */
    static String parseMY(String txt) {
        if (txt == null) {
            return null;
        }
        Matcher m = MY.matcher(txt.trim());
        if (!m.matches()) {
            return null;
        }
        int mo = Integer.parseInt(m.group(1));
        int y = Integer.parseInt(m.group(2));
        if (mo < 1 || mo > 12 || y < 2000 || y > 2100) {
            return null;
        }
        return y + "-" + pad2(mo);
    }

    /** «22/12/2026» → «2026-12-22», or null (page: parseDMY, real calendar date). */
    static String parseDMY(String txt) {
        if (txt == null) {
            return null;
        }
        Matcher m = DMY.matcher(txt.trim());
        if (!m.matches()) {
            return null;
        }
        int d = Integer.parseInt(m.group(1));
        int mo = Integer.parseInt(m.group(2));
        int y = Integer.parseInt(m.group(3));
        if (d < 1 || d > 31 || mo < 1 || mo > 12 || y < 2000 || y > 2100) {
            return null;
        }
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, mo - 1, d);
        if (c.get(Calendar.DAY_OF_MONTH) != d || c.get(Calendar.MONTH) != mo - 1) {
            return null;
        }
        return y + "-" + pad2(mo) + "-" + pad2(d);
    }

    static String pad2(int v) {
        return v < 10 ? "0" + v : String.valueOf(v);
    }

    static String todayIso() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static double parseAmount(String s) {
        if (s == null || s.trim().isEmpty()) {
            return 0d;
        }
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return 0d;
        }
    }
}
