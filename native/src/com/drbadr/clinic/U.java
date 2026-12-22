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
        return new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).format(new Date());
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
        return h12 + ":" + m + " " + (h < 12 ? "ص" : "م");
    }

    public static String two(int v) { return v < 10 ? "0" + v : String.valueOf(v); }

    /** 1500.0 → "1,500 ج.م" */
    public static String money(double v) {
        double r = Math.round(v * 100.0) / 100.0;
        String num;
        if (Math.abs(r - Math.rint(r)) < 0.001) {
            num = String.format(Locale.US, "%,d", (long) Math.rint(r));
        } else {
            num = String.format(Locale.US, "%,.2f", r);
        }
        return num + " ج.م";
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
    public static TextView tv(Context c, String text, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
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
        s.setSpan(new android.text.style.ForegroundColorSpan(0xFF5C6B77), a.length() + 1, s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        t.setText(s);
    }

    public static View spacer(Context c, int dpHeight) {
        View v = new View(c);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT, dp(c, dpHeight)));
        return v;
    }
}
