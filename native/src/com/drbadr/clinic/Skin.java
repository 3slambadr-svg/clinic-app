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
    public static final int BG = 0xFFF4F6F8;
    public static final int SURFACE = 0xFFFFFFFF;
    public static final int SURFACE2 = 0xFFEEF2F5;
    public static final int TEXT = 0xFF0F1B24;
    public static final int MUTED = 0xFF5C6B77;
    public static final int LINE = 0xFFDDE5EA;
    public static final int PRIMARY = 0xFF0D9488;
    public static final int PRIMARY_DARK = 0xFF0F766E;
    public static final int PRIMARY_WEAK = 0xFFE2F5F2;
    public static final int ACCENT = 0xFFC19A3E;
    public static final int ACCENT_WEAK = 0xFFFBF4E3;
    public static final int ACCENT_LINE = 0xFFE7D7AC;
    public static final int DANGER = 0xFFD92D20;
    public static final int DANGER_WEAK = 0xFFFDECEA;
    public static final int WARN = 0xFFB45309;
    public static final int WARN_WEAK = 0xFFFEF3C7;
    public static final int OK = 0xFF15803D;
    public static final int OK_WEAK = 0xFFE8F6EE;

    // ---------- المقاسات ----------
    public static final int R = 16;        // --r
    public static final int R_SM = 10;     // --r-sm
    public static final int R_ROW = 14;    // صفوف القوايم
    public static final int R_INPUT = 11;
    public static final int R_BTN = 12;
    public static final int PAGE_PAD = 14; // .view على الموبايل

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
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** عنوان الصفحة: 1.25rem = 20sp، وزن 700 */
    public static TextView pageTitle(Context c, String s) {
        return text(c, s, 20, TEXT, true);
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
    public static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setBackground(box(SURFACE, R, c, LINE));
        int p = dp(c, 16);
        l.setPadding(p, p, p, p);
        l.setElevation(dp(c, 1));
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

        TextView t = text(c, label, small ? 13 : 14.5f, textColor, true);
        t.setBackground(box(fill, small ? R_SM : R_BTN, c, stroke));
        t.setGravity(Gravity.CENTER);
        int h = dp(c, small ? 6 : 10), v = dp(c, small ? 11 : 16);
        t.setPadding(v, h, v, h);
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
        t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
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
