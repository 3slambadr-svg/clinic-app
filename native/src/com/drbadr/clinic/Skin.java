package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * طبقة الشكل الواحدة — نفس قيم صفحة الويب بالحرف (styles.css).
 * أي لون أو نصف قطر أو مسافة بتتغير من هنا وبتظهر في كل الشاشات.
 */
public class Skin {

    // ---------- الألوان (من :root في styles.css) ----------
    public static int BG = 0xFFF4F6F8;
    public static int SURFACE = 0xFFFFFFFF;
    public static int SURFACE2 = 0xFFEEF2F5;
    public static int TEXT = 0xFF0F1B24;
    public static int MUTED = 0xFF5C6B77;
    public static int LINE = 0xFFDDE5EA;
    public static int PRIMARY = 0xFF0D9488;
    public static int PRIMARY_DARK = 0xFF0F766E;
    public static int PRIMARY_WEAK = 0xFFE2F5F2;
    public static int ACCENT = 0xFFC19A3E;
    public static int ACCENT_WEAK = 0xFFFBF4E3;
    public static int ACCENT_LINE = 0xFFE7D7AC;
    public static int DANGER = 0xFFD92D20;
    public static int DANGER_WEAK = 0xFFFDECEA;
    public static int WARN = 0xFFB45309;
    public static int WARN_WEAK = 0xFFFEF3C7;
    public static int OK = 0xFF15803D;
    public static int OK_WEAK = 0xFFE8F6EE;

    /** تدرّجات كروت المتابعة (النهارده / بكره) — ليها قيم ليلية، زي [data-theme="dark"] في الصفحة. */
    public static int FU_TODAY_WEAK = 0xFFFBF1DC;
    public static int FU_TODAY_LINE = 0xFFE3C793;
    public static int FU_TOMORROW_WEAK = 0xFFE9F1FB;
    public static int FU_TOMORROW_LINE = 0xFFAEC8E6;

    /** أبيض على التيال — ثابت في الوضعين، مش بيتقلب مع البالِت. */
    public static final int ON_PRIMARY = 0xFFFFFFFF;

    /** الوضع الليلي — نفس ألوان [data-theme="dark"] في صفحة الويب بالحرف. */
    public static boolean dark = false;

    private static final int[] LIGHT = {
            0xFFF4F6F8, 0xFFFFFFFF, 0xFFEEF2F5, 0xFF0F1B24, 0xFF5C6B77, 0xFFDDE5EA,
            0xFF0D9488, 0xFF0F766E, 0xFFE2F5F2, 0xFFC19A3E, 0xFFFBF4E3, 0xFFE7D7AC,
            0xFFD92D20, 0xFFFDECEA, 0xFFB45309, 0xFFFEF3C7, 0xFF15803D, 0xFFE8F6EE
    };
    private static final int[] NIGHT = {
            0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
            0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E, 0xFFD9B25C, 0xFF2A2413, 0xFF4D3F1D,
            0xFFF97066, 0xFF331A18, 0xFFF5B54A, 0xFF2F2513, 0xFF4ADE80, 0xFF12281A
    };

    /**
     * بيقلب البالِت كله. كل الشاشات بتقرأ الألوان من الحقول دي وقت الرسم،
     * فأي إعادة رسم بعد النداء ده بتطلع بالوضع الجديد — مفيش حاجة متسابة على اللون القديم.
     */
    public static void applyTheme(boolean night) {
        dark = night;
        int[] c = night ? NIGHT : LIGHT;
        BG = c[0]; SURFACE = c[1]; SURFACE2 = c[2]; TEXT = c[3]; MUTED = c[4]; LINE = c[5];
        PRIMARY = c[6]; PRIMARY_DARK = c[7]; PRIMARY_WEAK = c[8];
        ACCENT = c[9]; ACCENT_WEAK = c[10]; ACCENT_LINE = c[11];
        DANGER = c[12]; DANGER_WEAK = c[13]; WARN = c[14]; WARN_WEAK = c[15];
        OK = c[16]; OK_WEAK = c[17];
        if (night) {
            FU_TODAY_WEAK = 0xFF2A2413; FU_TODAY_LINE = 0xFF4D3F1D;
            FU_TOMORROW_WEAK = 0xFF13202E; FU_TOMORROW_LINE = 0xFF2B3E52;
        } else {
            FU_TODAY_WEAK = 0xFFFBF1DC; FU_TODAY_LINE = 0xFFE3C793;
            FU_TOMORROW_WEAK = 0xFFE9F1FB; FU_TOMORROW_LINE = 0xFFAEC8E6;
        }
    }

    /** شريط الحالة: تيال في النهاري، وأسود التطبيق في الليلي، وأيقوناته فاتحة في الليلي. */
    public static void statusBar(android.app.Activity a) {
        if (a == null) return;
        android.view.Window w = a.getWindow();
        w.setStatusBarColor(dark ? BG : PRIMARY_DARK);
        if (android.os.Build.VERSION.SDK_INT >= 23) {
            android.view.View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (dark) flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR ^ android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (dark) flags &= ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            else flags |= android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            decor.setSystemUiVisibility(flags);
        }
    }

    /** قراءة التفضيل المحفوظ على الجهاز وتطبيقه — بتتنادى أول ما أي شاشة تفتح. */
    public static void applySaved(Context ctx) {
        boolean night = ctx != null && ctx.getSharedPreferences("clinic", Context.MODE_PRIVATE)
                .getString("theme", "light").contains("dark");
        applyTheme(night);
    }

    public static void save(Context ctx, boolean night) {
        if (ctx != null) {
            ctx.getSharedPreferences("clinic", Context.MODE_PRIVATE).edit()
                    .putString("theme", night ? "dark" : "light").apply();
        }
        applyTheme(night);
    }

    // ---------- المقاسات ----------
    public static final int R = 16;        // --r
    public static final int R_SM = 10;     // --r-sm
    public static final int R_ROW = 14;    // صفوف القوايم
    public static final int R_INPUT = 11;
    public static final int R_BTN = 12;
    public static final int PAGE_PAD = 14; // .view على الموبايل

    /** خلفية شريط (فوق أو تحت): لون السطح + خط 1dp على الحد اللي جنب المحتوى. */
    public static android.graphics.drawable.Drawable bar(Context c, boolean lineAtTop) {
        android.graphics.drawable.GradientDrawable fill = new android.graphics.drawable.GradientDrawable();
        fill.setColor(SURFACE);
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
        edge.setColor(LINE);
        android.graphics.drawable.LayerDrawable layers = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{fill, edge});
        int h = Math.max(1, U.dp(c, 1));
        layers.setLayerHeight(1, h);
        layers.setLayerGravity(1, lineAtTop ? android.view.Gravity.TOP : android.view.Gravity.BOTTOM);
        return layers;
    }

    public static int dp(Context c, int v) { return U.dp(c, v); }

    // ---------- خلفيات ----------

    /** مستطيل بلون ونصف قطر وحدود اختيارية */
    public static GradientDrawable box(int fill, int radiusDp, Context c, int strokeColor) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(c, radiusDp));
        if (strokeColor != 0) g.setStroke(dp(c, 1), strokeColor);
        return g;
    }

    public static GradientDrawable pillBg(Context c, int fill) { return box(fill, 999, c, 0); }

    // ---------- نصوص ----------

    public static TextView text(Context c, String s, float size, int color, boolean bold) {
        return text(c, s, size, color, bold ? 700 : 400);
    }

    /** نفس النص لكن بوزن محدّد من أوزان الصفحة: 400 / 600 / 700 / 800. */
    public static TextView text(Context c, String s, float size, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(U.cairo(c, weight));
        t.setIncludeFontPadding(true);
        return t;
    }

    /** عنوان الصفحة: 1.25rem = 20sp على الشاشات الواسعة، و1.1rem = 17.6sp على الموبايل (زي styles.css) */
    public static TextView pageTitle(Context c, String s) {
        int w = c.getResources().getConfiguration().screenWidthDp;
        return text(c, s, w > 0 && w < 560 ? 17.6f : 20, TEXT, true);
    }

    /** تسمية حقل: 0.82rem = 12.5sp، وزن 600، لون muted */
    public static TextView fieldLabel(Context c, String s) {
        TextView t = text(c, s, 12.5f, MUTED, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(c, 5);
        t.setLayoutParams(lp);
        return t;
    }

    // ---------- كروت ----------

    /** .card: أبيض + حدود 1dp + نصف قطر 16 + حشو 16 + ظل خفيف */
    /** :active { transform: scale(.94) } — 140ms ذهاب وعودة. */
    public static void pressScale(final View v) {
        v.setOnTouchListener(new View.OnTouchListener() {
            @Override public boolean onTouch(View view, android.view.MotionEvent e) {
                switch (e.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN:
                        view.animate().scaleX(0.94f).scaleY(0.94f).setDuration(140).start();
                        break;
                    case android.view.MotionEvent.ACTION_UP:
                    case android.view.MotionEvent.ACTION_CANCEL:
                        view.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                        break;
                    default:
                        break;
                }
                return false;
            }
        });
    }

    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(SURFACE, R, c, LINE));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        // ظلّين في الصفحة (0 1px 2px + 0 8px 24px) — أندرويد بيقربهم بارتفاع 4dp
        l.setElevation(dp(c, 4));
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            int sc = dark ? 0x66000000 : 0x140F1B24;
            l.setOutlineAmbientShadowColor(sc);
            l.setOutlineSpotShadowColor(sc);
        }
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    /** .card + مسافة فوقه 14dp */
    public static LinearLayout.LayoutParams cardLp(Context c) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 14);
        return lp;
    }

    // ---------- أزرار ----------

    public static final int BTN_PRIMARY = 0, BTN_GHOST = 1, BTN_SOFT = 2, BTN_DANGER = 3;

    /** .btn / .btn.ghost / .btn.soft — حشو 10×16، نصف قطر 12، وزن 600، 14.5sp */
    public static TextView button(Context c, String label, int style) {
        return button(c, label, style, false);
    }

    /** .btn.sm — حشو 6×11، نصف قطر 10، 13sp */
    public static TextView smallButton(Context c, String label, int style) {
        return button(c, label, style, true);
    }

    public static TextView button(Context c, String label, int style, boolean small) {
        int fill = PRIMARY, textColor = 0xFFFFFFFF, stroke = 0;
        if (style == BTN_GHOST) { fill = SURFACE; textColor = TEXT; stroke = LINE; }
        else if (style == BTN_SOFT) { fill = PRIMARY_WEAK; textColor = PRIMARY_DARK; }
        else if (style == BTN_DANGER) { fill = DANGER; textColor = 0xFFFFFFFF; }

        TextView t = text(c, label, small ? 13 : 14.5f, textColor, 600);
        t.setBackground(box(fill, small ? R_SM : R_BTN, c, stroke));
        t.setGravity(Gravity.CENTER);
        int h = dp(c, small ? 6 : 10), v = dp(c, small ? 11 : 16);
        t.setPadding(v, h, v, h);
        pressScale(t);
        t.setMinWidth(0);
        t.setMinimumWidth(0);
        t.setMinHeight(0);
        t.setMinimumHeight(0);
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    // ---------- شارات (.pill) ----------

    public static final int PILL_PLAIN = 0, PILL_INFO = 1, PILL_OK = 2, PILL_WARN = 3, PILL_DANGER = 4, PILL_ACCENT = 5;

    public static TextView pill(Context c, String label, int style) {
        int fg = MUTED, bg = SURFACE2;
        if (style == PILL_INFO) { fg = PRIMARY_DARK; bg = PRIMARY_WEAK; }
        else if (style == PILL_OK) { fg = OK; bg = OK_WEAK; }
        else if (style == PILL_WARN) { fg = WARN; bg = WARN_WEAK; }
        else if (style == PILL_DANGER) { fg = DANGER; bg = DANGER_WEAK; }
        else if (style == PILL_ACCENT) { fg = ACCENT; bg = ACCENT_WEAK; }

        TextView t = new TextView(c);
        t.setText(label);
        t.setTextSize(12);
        t.setTextColor(fg);
        t.setTypeface(U.cairo(c, true));
        t.setBackground(pillBg(c, bg));
        int h = dp(c, 9), v = dp(c, 4);
        t.setPadding(h, v, h, v);
        t.setMaxLines(1);
        return t;
    }

    // ---------- حقول ----------

    /** .field input: خلفية surface-2 + حدود line + نصف قطر 11 + حشو 10×12 */
    public static EditText input(Context c, String hint) {
        EditText e = new EditText(c);
        e.setHint(hint);
        e.setSingleLine(true);
        e.setTextSize(15);
        e.setTextColor(TEXT);
        e.setHintTextColor(MUTED);
        e.setBackground(box(SURFACE2, R_INPUT, c, LINE));
        int h = dp(c, 12), v = dp(c, 10);
        e.setPadding(h, v, h, v);
        return e;
    }

    // ---------- صف أفقي ----------

    public static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        l.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return l;
    }

    public static LinearLayout spacer(Context c) {
        LinearLayout l = new LinearLayout(c);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1);
        l.setLayoutParams(lp);
        return l;
    }
}
