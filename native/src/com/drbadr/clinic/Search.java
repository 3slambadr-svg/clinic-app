package com.drbadr.clinic;

import java.util.Locale;

/**
 * بحث واحد لكل شاشات التطبيق: تاب المرضى، بحث التوب بار، بحث الحجوزات، ونافذة اختيار المريض.
 *
 * المشكلة اللي بيحلها: البحث القديم كان بيقارن الحروف زي ما هي، فـ«احمد» مكنتش تلاقي «أحمد»،
 * و«فاطمه» مكنتش تلاقي «فاطمة»، و«عبدالله» مكنتش تلاقي «عبد الله»، والرقم اللي جاي بأرقام
 * عربية (٠١٢) أو من غير الصفر أو بكود الدولة (‎+20) كان بيضيع. الدالة دي بتطبّع الطرفين
 * الأول وبعدين تقارن.
 *
 * القواعد:
 *  - تطبيع الحروف: التشكيل والتطويل بيتشالوا، أ إ آ ٱ → ا، ى و ئ → ي، ؤ → و، ة → ه،
 *    ء لوحدها بتتشال (مسؤول → مسوول)، ک → ك، ی → ي، حروف صغيرة، مسافة واحدة بين الكلمات.
 *  - الأرقام: ٠-٩ و ۰-۹ بتتحوّل لـ 0-9.
 *  - الموبايل: بيتقارن بعد ما الصفر الأول وكود الدولة (20 / 0020) بيتشالوا، فـ01005493199
 *    و 1005493199 و ‎+201005493199 كلهم نفس الرقم.
 *  - الاسم: مطابقة جزئية عادية، ولو مفيش: مطابقة من غير مسافات (عبدالله = عبد الله)،
 *    ولو مفيش: كل كلمة في البحث لازم تكون موجودة في الاسم (الترتيب مش مهم).
 *  - بحث فاضي = مفيش تصفية (بيرجّع true).
 *
 * مفيش أي حاجة من أندرويد هنا، فالكود بيتكومبايل لوحده وبيتستخدم من أي شاشة.
 */
public final class Search {

    private Search() { }

    // ------------------------------------------------------------------ 1) تطبيع النص

    /** نص مطبّع للمقارنة: حروف عربية موحّدة، أرقام لاتينية، حروف صغيرة، مسافة واحدة. */
    public static String norm(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 4);
        boolean lastSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);

            // التشكيل (فتحة، ضمة، شدة…) والألف الخنجرية والتطويل: بيتشالوا
            if (c >= '\u064B' && c <= '\u065F') continue;
            if (c == '\u0670' || c == '\u0640') continue;

            // علامات اتجاه / عرض صفرية
            if (c == '\u200B' || c == '\u200C' || c == '\u200D' || c == '\u200E' || c == '\u200F' || c == '\uFEFF') continue;

            // همزة لوحدها: بتتشال عشان «مسؤول» و«مسوول» يتقابلوا
            if (c == '\u0621') continue;

            // الألف بأشكالها
            if (c == '\u0623' || c == '\u0625' || c == '\u0622' || c == '\u0671') c = '\u0627';
            // الألف المقصورة والياء بأشكالها
            else if (c == '\u0649' || c == '\u0626' || c == '\u06CC') c = '\u064A';
            // الواو بهمزة
            else if (c == '\u0624') c = '\u0648';
            // التاء المربوطة = الهاء
            else if (c == '\u0629') c = '\u0647';
            // الكاف الفارسية
            else if (c == '\u06A9') c = '\u0643';

            // الأرقام العربية والفارسية
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));

            if (Character.isWhitespace(c) || c == '\u00A0') {
                if (b.length() > 0 && !lastSpace) { b.append(' '); lastSpace = true; }
                continue;
            }
            b.append(c);
            lastSpace = false;
        }
        int n = b.length();
        if (n > 0 && b.charAt(n - 1) == ' ') b.setLength(n - 1);
        return b.toString().toLowerCase(Locale.US);
    }

    /** زي norm بس من غير أي مسافات ولا علامات — «عبد الله» و«عبدالله» يبقوا نفس الحاجة. */
    public static String key(String s) {
        String n = norm(s);
        StringBuilder b = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (Character.isLetterOrDigit(c)) b.append(c);
        }
        return b.toString();
    }

    // ------------------------------------------------------------------ 2) الأرقام

    /** الأرقام بس، بأي كتابة: ٠١٢ و ۰۱۲ و 012 كلهم 012. */
    public static String digits(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0660' && c <= '\u0669') c = (char) ('0' + (c - '\u0660'));
            else if (c >= '\u06F0' && c <= '\u06F9') c = (char) ('0' + (c - '\u06F0'));
            if (c >= '0' && c <= '9') b.append(c);
        }
        return b.toString();
    }

    /** الرقم بالمصري: من غير الصفر الأول ومن غير كود الدولة — 01005493199 = 1005493199 = ‎+201005493199. */
    public static String phoneKey(String s) {
        String d = digits(s);
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("20") && d.length() > 10) d = d.substring(2);
        int i = 0;
        while (i < d.length() - 1 && d.charAt(i) == '0') i++;
        return d.substring(i);
    }

    // ------------------------------------------------------------------ 3) المطابقة

    /** البحث بيرجّع true لو البحث فاضي (مفيش تصفية). */
    public static boolean nameHit(String query, String name) {
        String q = norm(query);
        if (q.isEmpty()) return true;
        String n = norm(name);
        if (n.isEmpty()) return false;

        // 1) مطابقة عادية بعد التطبيع
        if (n.contains(q)) return true;

        // 2) من غير مسافات: «عبدالله» تلاقي «عبد الله»
        String qk = key(query);
        if (!qk.isEmpty() && key(name).contains(qk)) return true;

        // 3) كل كلمة في البحث موجودة في الاسم، بأي ترتيب
        String[] parts = q.split(" ");
        if (parts.length > 1) {
            boolean all = true;
            for (int i = 0; i < parts.length; i++) {
                String p = parts[i];
                if (p.isEmpty()) continue;
                if (!n.contains(p)) { all = false; break; }
            }
            if (all) return true;
        }
        return false;
    }

    /** مطابقة موبايل: أقل من 3 أرقام مش بحث رقم (عشان البحث بالاسم ميتلخبطش). */
    public static boolean phoneHit(String query, String phone) {
        String qd = digits(query);
        if (qd.length() < 3) return false;
        String qk = phoneKey(qd);
        String pk = phoneKey(phone);
        if (qk.isEmpty() || pk.isEmpty()) return false;
        if (pk.contains(qk)) return true;
        // لو كتب الرقم كامل والمسجّل ناقص
        return pk.length() >= 7 && qk.contains(pk);
    }

    /** مطابقة صف مريض/حجز: الاسم أو الموبايل. */
    public static boolean matches(String query, String name, String phone) {
        return nameHit(query, name) || phoneHit(query, phone);
    }

    /** مطابقة على كذا حقل (اسم، موبايل، ملاحظات، اسم دواء…) — أي واحد فيهم يكفي. */
    public static boolean any(String query, String... fields) {
        if (norm(query).isEmpty()) return false;
        if (fields == null) return false;
        for (int i = 0; i < fields.length; i++) {
            String f = fields[i];
            if (f == null || f.length() == 0) continue;
            if (nameHit(query, f)) return true;
            if (phoneHit(query, f)) return true;
        }
        return false;
    }
}
