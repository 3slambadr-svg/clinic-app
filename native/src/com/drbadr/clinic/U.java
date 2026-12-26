package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/** أدوات صغيرة: أرقام، تواريخ 12 ساعة، فلوس، تنسيق */
public class U {

    public static String s(Map<String, Object> m, String k) {
        if (m == null) return "";
        Object v = m.get(k);
        return v == null ? "" : String.valueOf(v);
    }

    public static double n(Map<String, Object> m, String k) {
        if (m == null) return 0;
        Object v = m.get(k);
        if (v == null) return 0;
        if (v instanceof Number) return ((Number) v).doubleValue();
        try { return Double.parseDouble(String.valueOf(v).replace(",", "")); } catch (Exception e) { return 0; }
    }

    public static boolean b(Map<String, Object> m, String k) {
        if (m == null) return false;
        Object v = m.get(k);
        return Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
    }

    public static double num(String txt) {
        if (txt == null) return 0;
        String t = txt.trim().replace(",", "").replace("٫", ".");
        if (t.isEmpty()) return 0;
        try { return Double.parseDouble(t); } catch (Exception e) { return 0; }
    }

    public static double round2(double v) { return Math.round(v * 100.0) / 100.0; }

    public static String todayISO() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    public static String isoNow() {
        // UTC حقيقي: الفورمات كان بياخد وقت الجهاز ويحط وراه Z، فالوقت كان بيطلع
        // متأخر ساعتين في العرض. القاعدة دلوقتي: اللي بنكتبه UTC، واللي بنعرضه محلي.
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    /** ISO (UTC) → مللي، ولو النص مش ISO بيرجع 0. */
    /** عكس isoNow: من مللي إلى نص ISO بنفس الشكل اللي بنكتب بيه. */
    public static String isoFromMillis(long ms) {
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US);
        f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
        return f.format(new java.util.Date(ms));
    }

    public static long isoMillis(String iso) {
        if (iso == null || iso.length() < 19) return 0L;
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            return f.parse(iso.substring(0, 19)).getTime();
        } catch (Exception e) {
            return 0L;
        }
    }

    public static String addDays(String iso, int days) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date d = f.parse(iso);
            Calendar c = Calendar.getInstance();
            c.setTime(d);
            c.add(Calendar.DAY_OF_MONTH, days);
            return f.format(c.getTime());
        } catch (Exception e) { return iso; }
    }

    /** dd/MM/yyyy من تاريخ ISO */
    public static String dmy(String iso) {
        String t = iso == null ? "" : iso;
        if (t.length() < 10) return t;
        return t.substring(8, 10) + "/" + t.substring(5, 7) + "/" + t.substring(0, 4);
    }

    /** "النهاردة" / "بكرا" / التاريخ */
    public static String dayLabel(String iso) {
        String t = todayISO();
        if (t.equals(iso)) return "النهاردة";
        if (addDays(t, 1).equals(iso)) return "بكرا";
        if (addDays(t, -1).equals(iso)) return "امبارح";
        return dmy(iso);
    }

    /** 16:30 → 4:30 م */
    public static String time12(String hhmm) {
        if (hhmm == null || hhmm.trim().isEmpty()) return "—";
        String[] p = hhmm.trim().split(":");
        int h;
        String m;
        try { h = Integer.parseInt(p[0]); m = p.length > 1 ? p[1].substring(0, Math.min(2, p[1].length())) : "00"; }
        catch (Exception e) { return hhmm; }
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return h12 + ":" + m + "\u00A0" + (h < 12 ? "ص" : "م");
    }

    public static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }

    /** 1500.0 → "1,500 ج.م" */
    public static String money(double v) {
        double r = Math.round(v * 100.0) / 100.0;
        String num;
        if (Math.abs(r - Math.rint(r)) < 0.001) {
            num = String.format(Locale.US, "%,d", (long) Math.rint(r));
        } else {
            // الصفحة بتطبع «1,250.5» مش «1,250.50» — toLocaleString بيسقط الأصفار الأخيرة
            num = String.format(Locale.US, "%,.2f", r);
            while (num.endsWith("0")) num = num.substring(0, num.length() - 1);
            if (num.endsWith(".")) num = num.substring(0, num.length() - 1);
        }
        return num + " ج.م";
    }

    /** زي الصفحة: الرقم لوحده LTR و«ج.م» أصغر وباهت جنبه. */
    public static CharSequence moneySpan(Context c, double v, float sizeSp, int color, int unitColor) {
        String full = money(v);
        int cut = full.lastIndexOf(' ');
        String num = cut < 0 ? full : full.substring(0, cut);
        String unit = cut < 0 ? "" : full.substring(cut + 1);
        android.text.SpannableString sb = new android.text.SpannableString(
                '\u2066' + num + '\u2069' + " " + unit);
        int u0 = num.length() + 3;
        sb.setSpan(new android.text.style.RelativeSizeSpan(0.72f), u0, sb.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(unitColor), u0, sb.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    public static String num0(double v) {
        return String.format(Locale.US, "%,d", Math.round(v));
    }

    public static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    public static void toast(Context c, String msg) {
        if (c == null) return;
        Toast t = Toast.makeText(c, msg, Toast.LENGTH_LONG);
        t.show();
    }

    static final Random RND = new Random();

    /** معرّف مستند زي تطبيق الويب: بادئة + وقت + عشوائي */
    public static String newId(String prefix) {
        String alphabet = "abcdefghijklmnopqrstuvwxyz0123456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 8; i++) sb.append(alphabet.charAt(RND.nextInt(alphabet.length())));
        return prefix + "_" + Long.toString(System.currentTimeMillis(), 36) + sb;
    }

    public static String initial(String name) {
        String t = name == null ? "" : name.trim();
        return t.isEmpty() ? "؟" : t.substring(0, 1);
    }

    /** TextView جاهز بشكل موحّد */
    private static final java.util.HashMap<String, Typeface> TFS = new java.util.HashMap<>();

    /** خط Cairo بتاع صفحة الويب، ولو مش موجود نرجع لخط النظام */
    public static Typeface cairo(Context c, boolean bold) {
        return cairo(c, bold ? 700 : 400);
    }

    /** نفس أوزان الصفحة: 400 / 600 / 700 / 800 (الصفحة بتحمّل الأربعة). */
    public static Typeface cairo(Context c, int weight) {
        String k;
        if (weight >= 800) k = "Cairo-ExtraBold";
        else if (weight >= 700) k = "Cairo-Bold";
        else if (weight >= 600) k = "Cairo-SemiBold";
        else k = "Cairo-Regular";
        Typeface t = TFS.get(k);
        if (t != null) return t;
        try {
            if (weight >= 800) {
                // مفيش ملف ExtraBold: بنعمل تقيل صناعي فوق الـBold
                t = Typeface.create(cairo(c, 700), Typeface.BOLD);
            } else {
                String file = weight >= 700 ? "cairo_bold" : weight >= 600 ? "cairo_semibold" : "cairo_regular";
                t = Typeface.createFromAsset(c.getAssets(), "fonts/" + file + ".ttf");
            }
        } catch (Exception e) {
            t = weight >= 600 ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT;
        }
        TFS.put(k, t);
        return t;
    }

    public static TextView tv(Context c, String text, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(cairo(c, bold));
        return t;
    }

    public static int px(Context c, float dp) { return dp(c, dp); }

    /** سطرين في TextView واحد: الاسم بخط كبير، والتفاصيل بخط أصغر رمادي */
    public static void twoLine(TextView t, String main, String sub) {
        String a = main == null ? "" : main;
        String b = sub == null ? "" : sub;
        if (b.isEmpty()) {
            t.setText(a);
            return;
        }
        android.text.SpannableString s = new android.text.SpannableString(a + "\n" + b);
        s.setSpan(new android.text.style.RelativeSizeSpan(0.78f), a.length() + 1, s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new android.text.style.ForegroundColorSpan(Skin.MUTED), a.length() + 1, s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(s);
    }

    /**
     * Scrolls a page-style screen. BookingsPage and the other page-parity screens return a plain
     * vertical LinearLayout with wrap_content height; put inside a MATCH_PARENT host that is taller
     * than the viewport it gets measured with AT_MOST and the last card is squeezed flat.
     */
    public static View scroll(Context c, View inner) {
        android.widget.ScrollView sv = new android.widget.ScrollView(c);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        sv.setVerticalScrollBarEnabled(false);
        sv.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(inner, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT));
        return sv;
    }

    public static View spacer(Context c, int dpHeight) {
        View v = new View(c);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, dp(c, dpHeight)));
        return v;
    }
}
