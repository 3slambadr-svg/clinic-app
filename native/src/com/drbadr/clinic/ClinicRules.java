package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * ClinicRules — القواعد المشتقة من صفحة الويب، في مكان واحد.
 *
 * كل رقم هنا منقول من app.js بتاع الصفحة نفسها (v20261222FA)، مش من التخمين:
 *
 *   patientBalance(pid)  = charges − paid − discounts        app.js:1540
 *                          → عندنا Store.balance(pid) بالحرف، ومفيش أي حساب فلوس هنا.
 *   inFollowup(pid)      = فيه متابعة للمريض ده مش done ومش cancelled   app.js:1543
 *   debtOf(pid)          = balance > 0.001 && !inFollowup ? balance : 0 app.js:1546
 *                          (قاعدة الدكتور: اللي لسه في متابعة مش مديونية لسه)
 *   lastActivity(pid)    = أكبر تاريخ زيارة أو دفعة                     app.js:1602
 *   followupClosedOn(pid)= أكبر يوم اتقفلت فيه متابعة (cancelled/done)  app.js:1552
 *   overdueList()        = مديونيات عدّى عليها win يوم من غير سداد      app.js:1606
 *   overdueDays          = settings.overdueDays || 7                    app.js:1608 / 259
 *   todayBookings()      = حجوزات النهاردة، من غير الملغي               app.js:1623
 *
 * الملف package-private: مش جزء من أي عقد، بس بيتشارك بين الأدابترز عشان قاعدة
 * الفلوس تفضل في مكان واحد. لو الليد عايز يدمجه في حاجة موجودة، مفيش أي API هنا
 * بيتنده من الشاشات.
 */
final class ClinicRules {

    private ClinicRules() {
    }

    /** settings.overdueDays || 7 — الصفحة نفسها بتفترض 7 (app.js:259). */
    private static volatile int overdueDays = 7;

    /**
     * Store مش بيطلّع مستند الإعدادات (settings) — الشل اللي عنده يعرف قيمته.
     * القيمة الافتراضية 7 هي بتاعة الصفحة نفسها، فالسلوك صح لحد ما الدكتور يغيّرها.
     */
    static void setOverdueDays(int days) {
        overdueDays = days > 0 ? days : 7;
    }

    static int overdueDays() {
        return overdueDays;
    }

    // ---------------------------------------------------------------- التواريخ

    /** yyyy-MM-dd في توقيت الجهاز — نفس todayISO() بتاعة الصفحة. */
    static String todayIso() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** daysBetween('2026-12-01','2026-12-22') = 21. */
    static int daysBetween(String fromIso, String toIso) {
        if (fromIso == null || toIso == null || fromIso.length() < 10 || toIso.length() < 10) {
            return 0;
        }
        long a = dayNumber(fromIso);
        long b = dayNumber(toIso);
        return a == Long.MIN_VALUE || b == Long.MIN_VALUE ? 0 : (int) (b - a);
    }

    private static long dayNumber(String iso) {
        try {
            int y = Integer.parseInt(iso.substring(0, 4));
            int m = Integer.parseInt(iso.substring(5, 7));
            int d = Integer.parseInt(iso.substring(8, 10));
            Calendar c = Calendar.getInstance();
            c.clear();
            c.set(y, m - 1, d);
            return c.getTimeInMillis() / 86400000L;
        } catch (Exception e) {
            return Long.MIN_VALUE;
        }
    }

    // ---------------------------------------------------------------- المرضى

    /** المريض لسه في متابعة: مش مديونية لسه (app.js:1543). */
    static boolean inFollowup(String pid) {
        if (pid == null || pid.length() == 0) {
            return false;
        }
        for (Map<String, Object> f : Store.get("followups")) {
            if (f == null) {
                continue;
            }
            if (!pid.equals(str(f, "patientId"))) {
                continue;
            }
            if (!bool(f, "done") && !bool(f, "cancelled")) {
                return true;
            }
        }
        return false;
    }

    /** آخر حركة على الملف: أكبر تاريخ زيارة أو دفعة (app.js:1602). */
    static String lastActivity(String pid) {
        String best = "";
        for (Map<String, Object> v : Store.of("visits", pid)) {
            String d = str(v, "date");
            if (d.compareTo(best) > 0) {
                best = d;
            }
        }
        for (Map<String, Object> p : Store.of("payments", pid)) {
            String d = str(p, "date");
            if (d.compareTo(best) > 0) {
                best = d;
            }
        }
        return best.length() == 0 ? null : best;
    }

    /** أكبر يوم اتقفلت فيه متابعة — من اليوم ده بيبدأ عدّاد المديونية (app.js:1552). */
    static String followupClosedOn(String pid) {
        String best = "";
        for (Map<String, Object> f : Store.get("followups")) {
            if (f == null || !pid.equals(str(f, "patientId"))) {
                continue;
            }
            if (!bool(f, "cancelled") && !bool(f, "done")) {
                continue;
            }
            String ts = str(f, "cancelledAt");
            if (ts.length() == 0) {
                ts = str(f, "doneAt");
            }
            String d = ts.length() >= 10 ? ts.substring(0, 10) : "";
            if (d.compareTo(best) > 0) {
                best = d;
            }
        }
        return best.length() == 0 ? null : best;
    }

    // ---------------------------------------------------------------- الفلوس

    /** مديونية المريض بالقاعدة: مستبعد اللي لسه في متابعة (app.js:1546). */
    static double debtOf(String pid) {
        double bal = Store.balance(pid);
        return (bal > 0.001 && !inFollowup(pid)) ? bal : 0;
    }

    /** مجموع مديونيات العيادة (debtOf لكل المرضى). */
    static double totalDebts() {
        double t = 0;
        for (Map<String, Object> p : Store.get("patients")) {
            t += debtOf(str(p, "id"));
        }
        return round2(t);
    }

    /** عدد اللي عليهم فلوس — balance > 0.001، سواء في متابعة أو لأ (app.js:1869). */
    static int debtorCount() {
        int n = 0;
        for (Map<String, Object> p : Store.get("patients")) {
            if (Store.balance(str(p, "id")) > 0.001) {
                n++;
            }
        }
        return n;
    }

    /** اللي عليهم فلوس ولسه في متابعة (fuDebtors). */
    static int followupDebtors() {
        int n = 0;
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = str(p, "id");
            if (Store.balance(pid) > 0.001 && inFollowup(pid)) {
                n++;
            }
        }
        return n;
    }

    /** إجمالي مديونيات المتابعات (fuDebtTotal). */
    static double followupDebtTotal() {
        double t = 0;
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = str(p, "id");
            if (inFollowup(pid)) {
                double bal = Store.balance(pid);
                if (bal > 0) {
                    t += bal;
                }
            }
        }
        return round2(t);
    }

    /** دفعات يوم معيّن. */
    static List<Map<String, Object>> paymentsOn(String isoDate) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (isoDate == null) {
            return out;
        }
        for (Map<String, Object> p : Store.get("payments")) {
            if (p != null && isoDate.equals(str(p, "date"))) {
                out.add(p);
            }
        }
        return out;
    }

    /** محصّل النهاردة = مجموع دفعات اليوم. */
    static double collectedOn(String isoDate) {
        double t = 0;
        for (Map<String, Object> p : paymentsOn(isoDate)) {
            t += num(p, "amount");
        }
        return round2(t);
    }

    // ---------------------------------------------------------------- المديونيات المتأخرة

    /** صف واحد من overdueList(): المريض، اللي عليه، وعدّى كام يوم. */
    static final class Overdue {
        final String patientId;
        final String name;
        final double balance;
        final int days;

        Overdue(String patientId, String name, double balance, int days) {
            this.patientId = patientId;
            this.name = name;
            this.balance = balance;
            this.days = days;
        }
    }

    /**
     * مديونيات عدّى عليها win يوم من غير سداد (app.js:1606).
     * العدّاد بيبدأ من يوم قفل المتابعة لو ده بعد آخر حركة.
     */
    static List<Overdue> overdueList() {
        String today = todayIso();
        int win = overdueDays();
        List<Overdue> out = new ArrayList<Overdue>();
        for (Map<String, Object> p : Store.get("patients")) {
            String pid = str(p, "id");
            if (pid.length() == 0 || inFollowup(pid)) {
                continue;
            }
            double bal = Store.balance(pid);
            if (bal <= 0.001) {
                continue;
            }
            String last = lastActivity(pid);
            String closed = followupClosedOn(pid);
            String since = (closed != null && (last == null || closed.compareTo(last) > 0)) ? closed : last;
            int days = since == null ? 0 : daysBetween(since, today);
            if (days >= win) {
                out.add(new Overdue(pid, str(p, "name"), bal, days));
            }
        }
        Collections.sort(out, new Comparator<Overdue>() {
            @Override
            public int compare(Overdue a, Overdue b) {
                return b.days - a.days;
            }
        });
        return out;
    }

    // ---------------------------------------------------------------- الحجوزات

    /** حجوزات النهاردة، من غير الملغي (app.js:1623). */
    static List<Map<String, Object>> todayBookings() {
        String today = todayIso();
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> b : Store.get("bookings")) {
            if (b != null && today.equals(str(b, "date")) && !"cancelled".equals(str(b, "status"))) {
                out.add(b);
            }
        }
        return out;
    }

    static int countStatus(List<Map<String, Object>> rows, String status) {
        int n = 0;
        for (Map<String, Object> r : rows) {
            if (status.equals(str(r, "status"))) {
                n++;
            }
        }
        return n;
    }

    // ---------------------------------------------------------------- أدوات

    static String str(Map<String, Object> m, String key) {
        if (m == null) {
            return "";
        }
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v);
    }

    static double num(Map<String, Object> m, String key) {
        if (m == null) {
            return 0;
        }
        Object v = m.get(key);
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean bool(Map<String, Object> m, String key) {
        if (m == null) {
            return false;
        }
        Object v = m.get(key);
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        return "true".equals(String.valueOf(v));
    }

    static double round2(double v) {
        return Math.round(v * 100d) / 100d;
    }

    // ---------------------------------------------------------------- بنود الحجز (recItems)

    /**
     * recItems(x) — بنود الحجز زي الصفحة (app.js:3428):
     * لو فيه items[] نستخدمها، وإلا serviceName + price كبند واحد.
     */
    static List<Map<String, Object>> recItems(Map<String, Object> x) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (x == null) {
            return out;
        }
        Object items = x.get("items");
        if (items instanceof List) {
            for (Object o : (List<?>) items) {
                if (!(o instanceof Map)) {
                    continue;
                }
                @SuppressWarnings("unchecked") Map<String, Object> i = (Map<String, Object>) o;
                Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
                String nm = str(i, "name").trim();
                row.put("name", nm.length() == 0 ? "خدمة" : nm);
                row.put("price", num(i, "price"));
                out.add(row);
            }
            if (!out.isEmpty()) {
                return out;
            }
        }
        String nm = str(x, "serviceName").trim();
        double pr = num(x, "price");
        if (nm.length() == 0 && pr == 0) {
            return out;
        }
        Map<String, Object> row = new java.util.LinkedHashMap<String, Object>();
        row.put("name", nm.length() == 0 ? "خدمة" : nm);
        row.put("price", pr);
        out.add(row);
        return out;
    }

    /** recNamesText: أسماء الخدمات مفصولة بـ « · ». */
    static String itemNames(Map<String, Object> x) {
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> i : recItems(x)) {
            String nm = str(i, "name");
            if (nm.length() == 0) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(" · ");
            }
            sb.append(nm);
        }
        return sb.toString();
    }

    /** recGross: مجموع أسعار البنود. */
    static double gross(Map<String, Object> x) {
        double g = 0;
        for (Map<String, Object> i : recItems(x)) {
            g += num(i, "price");
        }
        return round2(g);
    }

    /** recDiscount: discount لو موجودة، وإلا gross − price (app.js:3435). */
    static double bookingDiscount(Map<String, Object> x) {
        double d = num(x, "discount");
        if (d > 0) {
            return round2(d);
        }
        double g = gross(x);
        double n = round2(num(x, "price"));
        return g - n > 0.001 ? round2(g - n) : 0;
    }

    // ---------------------------------------------------------------- تنسيق

    /** money(n) من غير HTML: 1,200 · 800 · 12.5 (en-US زي الصفحة). */
    static String moneyText(double v) {
        double r = round2(v);
        if (Math.abs(r - Math.rint(r)) < 0.005) {
            return String.format(Locale.US, "%,d", Math.round(r));
        }
        String s = String.format(Locale.US, "%,.2f", r);
        while (s.endsWith("0")) {
            s = s.substring(0, s.length() - 1);
        }
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    /** dmy('2026-12-22') = '22/12/2026' — نفس dmy بتاعة الصفحة. */
    static String dmy(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /** fuEveryOf(f) = max(1, everyDays || 2) — app.js:1641. */
    static int followupEvery(Map<String, Object> f) {
        int n = (int) Math.round(num(f, "everyDays"));
        return n < 1 ? 2 : n;
    }

    /** rolledNote: «متحوّل من 20/12/2026 · اتأجل مرتين» — app.js:3489. */
    static String rollNote(Map<String, Object> b) {
        int n = (int) Math.round(num(b, "rollCount"));
        if (n <= 0) {
            return "";
        }
        String from = dmy(str(b, "origDate"));
        return "متحوّل من " + from + (n > 1 ? " · اتأجل " + n + " مرات" : "");
    }

    /** أرقام الموبايل زي ما الصفحة بتستخدمها في الواتساب: أرقام بس. */
    static String digitsOnly(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** nowStamp: نفس شكل التواريخ اللي التطبيق بيكتب بيها — 2026-12-22T09:05:00.000Z */
    static String nowStamp() {
        return new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                .format(new java.util.Date());
    }
}
