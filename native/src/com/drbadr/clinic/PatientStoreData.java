// ═══════════════════════════════════════════════════════════════════════════
//  PatientStoreData - الغلاف بين Store/Fb وشاشة «ملف مريض»
//
//  بيعمل implements PatientActivity.PatientData ويقرا من الـ snapshot اللي في الذاكرة
//  (كل حاجة synchronous، مفيش callbacks). الشاشة نفسها ما اتلمستش.
//
//  قواعد متّفق عليها:
//  • الفلوس محسوبة جاهزة من Store (charges / paid / discountTotal / balance) - مش بتتحسب هنا.
//  • أسماء الحقول زي الويب بالحرف - مفيش أي إعادة تسمية.
//  • التواريخ بتطلع ISO زي ما هي؛ الشاشة هي اللي بتعمل 22/12/2026.
//
//  الموديل (من app.js بتاع الصفحة نفسه):
//  • visits.price هو الصافي بعد الخصم. discount مجرد تسجيل لللي اتخصم، مش بيتخصم تاني.
//  • discounts (الكوليكشن) فيه بس الجزء اللي عدّى إجمالي الخدمة، فمفيش خصم بيتحسب مرتين.
//  • balance = charges - paid - discountTotal، وcharges = مجموع price (صافي).
//
//  «اتدفع» لكل زيارة: الدفعات اللي جاية من فورم الزيارة معاها visitId وبتتقرا مباشرة.
//  الدفعات اللي جاية من فورم الدفعة مالهاش visitId، فالباقي بيتوزّع من الأقدم للأحدث
//  (نفس قاعدة الصفحة: «المدفوع بيتحسب على الأقدم الأول»).
// ═══════════════════════════════════════════════════════════════════════════

package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class PatientStoreData implements PatientActivity.PatientData {

    private final String pid;
    private final Map<String, Object> doc;

    /**
     * @param patientId  المريض
     * @param onRxLoaded لو الروشتات لسه ما اتحملتش، ده بيتنده بعد ما RxRepo يخلص
     *                   (الليد يمرر activity.recreate() مثلاً). ينفع null.
     */
    public PatientStoreData(String patientId, Runnable onRxLoaded) {
        this.pid = patientId == null ? "" : patientId;
        Map<String, Object> p = Store.patient(this.pid);
        this.doc = p == null ? new HashMap<String, Object>() : p;

        // الروشتات بتتحمل مرة واحدة للتطبيق كله؛ لو لسه، نطلبها من غير ما نعلّق الشاشة
        if (!RxRepo.loaded()) {
            RxRepo.load(false, onRxLoaded);
        }
    }

    public PatientStoreData(String patientId) {
        this(patientId, null);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الهوية
    // ═══════════════════════════════════════════════════════════════════════

    public String id() {
        return pid;
    }

    public String name() {
        String n = s(doc, "name");
        return n.length() > 0 ? n : Store.patientName(pid);
    }

    public String phone() {
        return s(doc, "phone");
    }

    public String address() {
        return s(doc, "address");
    }

    public String notes() {
        return s(doc, "notes");
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  الصلاحيات - نفس تقسيم الصفحة: can('accounts') للفلوس، can('delete') للحذف
    // ═══════════════════════════════════════════════════════════════════════

    public boolean canSeeMoney() {
        return Store.isAdmin() || Store.can("accounts");
    }

    public boolean canDelete() {
        return Store.isAdmin() || Store.can("delete");
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  مربعات الفلوس التلاتة
    // ═══════════════════════════════════════════════════════════════════════

    /** صافي آخر زيارة - visits.price صافي أصلاً، مفيش أي خصم يتشال تاني. */
    public double currentVisitNet() {
        Map<String, Object> v = latestVisit();
        return v == null ? 0 : n(v, "price");
    }

    public String currentVisitDate() {
        Map<String, Object> v = latestVisit();
        return v == null ? "" : s(v, "date");
    }

    public double currentVisitDiscount() {
        Map<String, Object> v = latestVisit();
        return v == null ? 0 : n(v, "discount");
    }

    public boolean hasVisits() {
        List<Map<String, Object>> v = visitDocs();
        return v != null && !v.isEmpty();
    }

    /**
     * «متأخر من قبل» - نفس معادلة الصفحة:
     * carried = max(0, min(balance, (charges - آخر زيارة) - paid))
     */
    public double carried() {
        double charges = Store.charges(pid);
        double paid = Store.paid(pid);
        double bal = Store.balance(pid);
        double olderNet = round2(charges - currentVisitNet());
        return Math.max(0, Math.min(bal, round2(olderNet - paid)));
    }

    public double balance() {
        return Store.balance(pid);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  كشف الحساب - كل زيارة بتزوّد، وكل دفعة/خصم بتقلّل، والرصيد بعد كل سطر
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.LedgerLine> ledger() {
        List<PatientActivity.LedgerLine> out = new ArrayList<PatientActivity.LedgerLine>();

        // كل السطور بنفس ترتيب الصفحة: زيارة / دفعة / خصم
        List<Map<String, Object>> lines = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> v : safe(visitDocs())) {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("__kind", Integer.valueOf(PatientActivity.LedgerLine.KIND_VISIT));
            row.put("__src", v);
            lines.add(row);
        }
        for (Map<String, Object> p : safe(paymentDocs())) {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("__kind", Integer.valueOf(PatientActivity.LedgerLine.KIND_PAY));
            row.put("__src", p);
            lines.add(row);
        }
        for (Map<String, Object> d : safe(discountDocs())) {
            Map<String, Object> row = new HashMap<String, Object>();
            row.put("__kind", Integer.valueOf(PatientActivity.LedgerLine.KIND_DISC));
            row.put("__src", d);
            lines.add(row);
        }

        Collections.sort(lines, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                return BY_DATE_ASC.compare(src(a), src(b));
            }
        });

        double running = 0;
        for (Map<String, Object> row : lines) {
            Map<String, Object> m = src(row);
            int kind = ((Integer) row.get("__kind")).intValue();
            double amount;
            String label;
            String sub = null;

            if (kind == PatientActivity.LedgerLine.KIND_VISIT) {
                // price صافي أصلاً. الخصم مش بيتشال هنا تاني - بيسجل بس في السطر الصغير،
                // والجزء اللي عدّى إجمالي الخدمة هو اللي بينزل كسطر خصم من الكوليكشن.
                amount = n(m, "price");
                label = s(m, "serviceName");
                if (label.length() == 0) label = "خدمة";
                running += amount;
                double disc = n(m, "discount");
                if (disc > 0.001) {
                    // نفس سطر .led-sub في الصفحة: الخدمات X - خصم Y
                    sub = "الخدمات " + U.money(round2(amount + disc)) + " - خصم " + U.money(disc);
                }
            } else if (kind == PatientActivity.LedgerLine.KIND_PAY) {
                amount = n(m, "amount");
                String method = s(m, "method");
                String note = s(m, "note");
                // patientLedger: «دفع · » + الطريقة + (« · » + الملاحظة لو فيه)
                if (method.length() == 0) method = "كاش";
                label = "دفع · " + method + (note.length() > 0 ? " · " + note : "");
                running -= amount;
            } else {
                amount = n(m, "amount");
                // patientLedger: من غير ملاحظة -> «خصم»؛ ملاحظة بتبدأ بـ«خصم» -> هي نفسها؛
                // غير كده -> «خصم · » + الملاحظة
                String note = s(m, "reason");
                if (note.length() == 0) {
                    label = "خصم";
                } else if (note.startsWith("خصم")) {
                    label = note;
                } else {
                    label = "خصم · " + note;
                }
                running -= amount;
            }

            out.add(new PatientActivity.LedgerLine(
                    s(m, "date"), label, sub, kind, amount, round2(running)));
        }
        return out;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  تاب الزيارات
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.VisitRow> visits() {
        List<Map<String, Object>> docs = safe(visitDocs());
        Map<String, Double> paidByVisit = visitPaidMap(docs);

        List<PatientActivity.VisitRow> out = new ArrayList<PatientActivity.VisitRow>();
        for (Map<String, Object> v : docs) {
            double price = n(v, "price");          // صافي، زي ما هو في الستور
            double disc = n(v, "discount");
            String service = s(v, "serviceName");
            Double paid = paidByVisit.get(s(v, "id"));
            out.add(new PatientActivity.VisitRow(
                    s(v, "id"),
                    s(v, "date"),
                    service,
                    price,                         // عمود «السعر»
                    paid == null ? 0 : paid.doubleValue(),
                    round2(price + disc),          // «الخدمات» = الصافي + اللي اتخصم
                    disc,
                    s(v, "note")));
        }
        return out;
    }

    /**
     * «اتدفع» لكل زيارة:
     * 1) الدفعات اللي جاية من فورم الزيارة معاها visitId -> بتتحسب على زيارتها مباشرة.
     * 2) الباقي (دفعات فورم الدفعة، من غير visitId) بيتوزّع من الأقدم للأحدث،
     *    وكل زيارة بتاخد على قد سعرها بس - نفس قاعدة الصفحة.
     */
    private Map<String, Double> visitPaidMap(List<Map<String, Object>> newestFirst) {
        Map<String, Double> out = new HashMap<String, Double>();

        double linked = 0;
        for (Map<String, Object> p : safe(paymentDocs())) {
            String visitId = s(p, "visitId");
            if (visitId.length() == 0) continue;
            double amount = n(p, "amount");
            Double had = out.get(visitId);
            out.put(visitId, Double.valueOf(round2((had == null ? 0 : had.doubleValue()) + amount)));
            linked += amount;
        }

        double left = round2(Store.paid(pid) - linked);
        List<Map<String, Object>> oldestFirst = new ArrayList<Map<String, Object>>(newestFirst);
        Collections.sort(oldestFirst, BY_DATE_ASC);
        for (Map<String, Object> v : oldestFirst) {
            if (left <= 0.001) break;
            String id = s(v, "id");
            double price = Math.max(0, n(v, "price"));
            Double had = out.get(id);
            double already = had == null ? 0 : had.doubleValue();
            double room = Math.max(0, round2(price - already));
            double take = Math.min(left, room);
            if (take <= 0.001) continue;
            out.put(id, Double.valueOf(round2(already + take)));
            left = round2(left - take);
        }
        return out;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  تاب المدفوعات
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.PaymentRow> payments() {
        List<PatientActivity.PaymentRow> out = new ArrayList<PatientActivity.PaymentRow>();
        for (Map<String, Object> p : safe(paymentDocs())) {
            String method = s(p, "method");
            out.add(new PatientActivity.PaymentRow(
                    s(p, "id"),
                    s(p, "date"),
                    n(p, "amount"),
                    method.length() == 0 ? "كاش" : method,
                    s(p, "note")));
        }
        return out;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  تاب الخصومات - جدولين: خصومات على زيارات، وخصومات على الملف
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.VisitDiscountRow> visitDiscounts() {
        Map<String, Map<String, Object>> visitById = byId(visitDocs());
        List<PatientActivity.VisitDiscountRow> out = new ArrayList<PatientActivity.VisitDiscountRow>();
        for (Map<String, Object> d : safe(discountDocs())) {
            String visitId = s(d, "visitId");
            if (visitId.length() == 0) continue;

            Map<String, Object> v = visitById.get(visitId);
            String service = v == null ? "" : s(v, "serviceName");
            double price = v == null ? 0 : n(v, "price");
            double amount = n(d, "amount");
            out.add(new PatientActivity.VisitDiscountRow(
                    s(d, "date"), amount, service, round2(price + amount)));
        }
        return out;
    }

    public List<PatientActivity.DiscountRow> discounts() {
        List<PatientActivity.DiscountRow> out = new ArrayList<PatientActivity.DiscountRow>();
        for (Map<String, Object> d : safe(discountDocs())) {
            if (s(d, "visitId").length() > 0) continue;   // دي في الجدول التاني
            out.add(new PatientActivity.DiscountRow(
                    s(d, "id"), s(d, "date"), n(d, "amount"), s(d, "reason")));
        }
        return out;
    }

    public double visitDiscountTotal() {
        double total = 0;
        for (Map<String, Object> d : safe(discountDocs())) {
            if (s(d, "visitId").length() > 0) total += n(d, "amount");
        }
        return round2(total);
    }

    public double discountTotal() {
        return Store.discountTotal(pid);
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  تاب المتابعات
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.FollowUpRow> followUps() {
        List<PatientActivity.FollowUpRow> out = new ArrayList<PatientActivity.FollowUpRow>();
        List<Map<String, Object>> docs = Store.of("followups", pid);
        for (Map<String, Object> f : safe(docs)) {
            int state = PatientActivity.FollowUpRow.STATE_WAITING;
            if (b(f, "done")) state = PatientActivity.FollowUpRow.STATE_DONE;
            else if (b(f, "cancelled")) state = PatientActivity.FollowUpRow.STATE_CANCELLED;

            out.add(new PatientActivity.FollowUpRow(
                    s(f, "date"),
                    s(f, "note"),
                    everyLabel((int) Math.round(n(f, "everyDays"))),
                    (int) Math.round(n(f, "missedCount")),
                    state));
        }
        return out;
    }

    /** «كل يوم» / «كل يومين» / «كل أسبوع» / «كل 15 يوم» / «كل شهر» - زي أزرار المتابعة في التطبيق. */
    private static String everyLabel(int days) {
        if (days <= 1) return "كل يوم";
        if (days == 2) return "كل يومين";
        if (days == 7) return "كل أسبوع";
        if (days == 15) return "كل 15 يوم";
        if (days == 30 || days == 31) return "كل شهر";
        return "كل " + days + " يوم";
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  تاب الروشتات
    // ═══════════════════════════════════════════════════════════════════════

    public List<PatientActivity.RxRow> prescriptions() {
        List<PatientActivity.RxRow> out = new ArrayList<PatientActivity.RxRow>();
        List<Map<String, Object>> docs = RxRepo.of(pid);
        for (Map<String, Object> r : safe(docs)) {
            StringBuilder items = new StringBuilder();
            Object raw = r.get("items");
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (!(o instanceof Map)) continue;
                    @SuppressWarnings("unchecked")
                    Map<String, Object> item = (Map<String, Object>) o;
                    String nm = s(item, "name");
                    if (nm.length() == 0) continue;
                    if (items.length() > 0) items.append(" · ");
                    items.append(nm);
                }
            }
            out.add(new PatientActivity.RxRow(s(r, "id"), s(r, "date"), items.toString()));
        }
        return out;
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  قراءة المستندات
    // ═══════════════════════════════════════════════════════════════════════

    private List<Map<String, Object>> visitDocs() {
        return Store.visitsOf(pid);
    }

    private List<Map<String, Object>> paymentDocs() {
        return Store.paymentsOf(pid);
    }

    private List<Map<String, Object>> discountDocs() {
        return Store.discountsOf(pid);
    }

    /** آخر زيارة: الأحدث بالتاريخ، ولو نفس اليوم الأحدث إنشاءً. */
    private Map<String, Object> latestVisit() {
        List<Map<String, Object>> docs = safe(visitDocs());
        if (docs.isEmpty()) return null;
        Map<String, Object> best = docs.get(0);
        for (Map<String, Object> v : docs) {
            if (BY_DATE_DESC.compare(v, best) < 0) best = v;
        }
        return best;
    }

    private static Map<String, Map<String, Object>> byId(List<Map<String, Object>> docs) {
        Map<String, Map<String, Object>> out = new HashMap<String, Map<String, Object>>();
        for (Map<String, Object> d : safe(docs)) {
            out.put(s(d, "id"), d);
        }
        return out;
    }

    private static List<Map<String, Object>> safe(List<Map<String, Object>> list) {
        return list == null ? Collections.<Map<String, Object>>emptyList() : list;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> src(Map<String, Object> row) {
        Object o = row.get("__src");
        return o instanceof Map ? (Map<String, Object>) o : new HashMap<String, Object>();
    }

    // ═══════════════════════════════════════════════════════════════════════
    //  قراءة الحقول - بتشتغل لو القيمة String أو Number أو Boolean
    // ═══════════════════════════════════════════════════════════════════════

    static String s(Map<String, Object> m, String key) {
        if (m == null) return "";
        Object v = m.get(key);
        return v == null ? "" : String.valueOf(v).trim();
    }

    static double n(Map<String, Object> m, String key) {
        if (m == null) return 0;
        Object v = m.get(key);
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v == null) return 0;
        try {
            return Double.parseDouble(String.valueOf(v).trim());
        } catch (Exception e) {
            return 0;
        }
    }

    static boolean b(Map<String, Object> m, String key) {
        if (m == null) return false;
        Object v = m.get(key);
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v == null) return false;
        String s = String.valueOf(v).trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static final Comparator<Map<String, Object>> BY_DATE_ASC =
            new Comparator<Map<String, Object>>() {
                public int compare(Map<String, Object> a, Map<String, Object> b) {
                    int d = s(a, "date").compareTo(s(b, "date"));
                    return d != 0 ? d : s(a, "createdAt").compareTo(s(b, "createdAt"));
                }
            };

    private static final Comparator<Map<String, Object>> BY_DATE_DESC =
            new Comparator<Map<String, Object>>() {
                public int compare(Map<String, Object> a, Map<String, Object> b) {
                    int d = s(b, "date").compareTo(s(a, "date"));
                    return d != 0 ? d : s(b, "createdAt").compareTo(s(a, "createdAt"));
                }
            };
}
