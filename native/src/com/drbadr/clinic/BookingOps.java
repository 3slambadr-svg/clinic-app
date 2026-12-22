package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.widget.TextView;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * حذف حجز من طابور النهاردة — والحذف بيعمل الصح حسب نوع الصف.
 *
 * <p>تلات حالات، وكل واحدة ليها كلامها في التأكيد عشان يعرف هو بيعمل إيه بالظبط:
 * <ol>
 *   <li>صف جاي من متابعة (الحجز شايل fromFollowup): الحجز يتمسح، والمتابعة ترجع
 *       لقايمة المتابعات مستحقة زي ما كانت — مش بتتمسح معاه.</li>
 *   <li>حجز جديد: يتمسح خالص من الطابور والعدّادات والتقارير.</li>
 *   <li>«مسح نهائي»: يمسح ملف المريض كله بكل اللي معلّق فيه — ده الخيار الخطير،
 *       وبيتقول بالنص كده قبل ما يتعمل.</li>
 * </ol>
 *
 * <p>في كل الحالات: المريض ودفعاته ما بيتلمسوش إلا في «مسح نهائي»، والزيارة اللي
 * اتسجلت من الحجز بتفضل في سجل المريض (هي حساب مش ميعاد) بيتشال منها رقم الحجز بس.
 */
public final class BookingOps {

    private BookingOps() {
    }

    static Map<String, Object> find(String bookingId) {
        for (Map<String, Object> b : Store.get("bookings")) {
            if (bookingId.equals(U.s(b, "id"))) return b;
        }
        return null;
    }

    static Map<String, Object> findFollowup(String followupId) {
        if (followupId == null || followupId.isEmpty()) return null;
        for (Map<String, Object> f : Store.get("followups")) {
            if (followupId.equals(U.s(f, "id"))) return f;
        }
        return null;
    }

    /** المتابعة اللي الحجز ده طلع منها — من fromFollowup على الحجز، أو bookingId على المتابعة. */
    static Map<String, Object> sourceFollowup(Map<String, Object> b) {
        Map<String, Object> f = findFollowup(U.s(b, "fromFollowup"));
        if (f != null) return f;
        String bid = U.s(b, "id");
        for (Map<String, Object> x : Store.get("followups")) {
            if (bid.equals(U.s(x, "bookingId"))) return x;
        }
        return null;
    }

    static boolean fromFollowup(Map<String, Object> b) {
        return sourceFollowup(b) != null;
    }

    static int linkedVisits(String bookingId) {
        int n = 0;
        for (Map<String, Object> v : Store.get("visits")) {
            if (bookingId.equals(U.s(v, "bookingId"))) n++;
        }
        return n;
    }

    /** كلام التأكيد — بيتغيّر حسب نوع الصف. */
    static String confirmText(Map<String, Object> b) {
        String id = U.s(b, "id");
        Map<String, Object> fu = sourceFollowup(b);
        int visits = linkedVisits(id);
        StringBuilder m = new StringBuilder();
        m.append(U.s(b, "patientName")).append(" — ")
                .append(U.dmy(U.s(b, "date"))).append(" · ").append(HomeCards.fmtTime(U.s(b, "time")))
                .append(".\n\n");
        if (fu != null) {
            m.append("الصف ده جاي من متابعة");
            String note = U.s(fu, "note");
            if (!note.isEmpty()) m.append(" (").append(note).append(")");
            m.append(".\nلو مسحته: الحجز يتمسح من الطابور والعدّادات، والمتابعة ترجع لقايمة المتابعات مستحقة زي ما كانت.");
        } else {
            m.append("حجز جديد — هيتمسح خالص: هيخرج من طابور النهاردة، ومن العدّادات، ومن التقارير.");
        }
        if (visits > 0) {
            m.append("\nالزيارة اللي اتسجلت منه بتفضل في سجل المريض — هي حساب، مش ميعاد.");
        }
        m.append("\n\n«مسح نهائي» حاجة تانية: بيمسح ملف المريض كله — بياناته وزياراته ودفعاته وخصوماته ومتابعاته وروشتاته. مش بيترجع.");
        return m.toString();
    }

    /**
     * بيسأل الأول؛ والحذف بيتنفّذ على الدوسة التانية.
     *
     * @param after بيتندّه بعد ما الحذف يخلص — الشاشة بتحدّث نفسها فيه
     */
    /**
     * ترحيل لمرة واحدة: حجوزات قديمة اتعاد استخدامها وملهاش fromFollowup، فسلة الحذف
     * ما بتعرفش ترجّع متابعتها. بيربط بس — مفيش مسح ولا تعديل فلوس، وبيتكرر بأمان.
     * لو فيه أكتر من متابعة محتملة، الحجز بيتساب ويتحسب في skipped (مش تخمين).
     */
    public static int[] linkFollowups() {
        int linked = 0, skipped = 0;
        java.util.List<Map<String, Object>> followups = Store.get("followups");
        java.util.List<Map<String, Object>> bookings = Store.get("bookings");
        if (followups == null || bookings == null) return new int[]{0, 0};
        for (Map<String, Object> b : bookings) {
            if (b == null) continue;
            String bid = U.s(b, "id");
            if (bid.isEmpty() || !U.s(b, "fromFollowup").isEmpty()) continue;
            String pid = U.s(b, "patientId");
            if (pid.isEmpty()) continue;
            String bdate = U.s(b, "date");
            String svc = U.s(b, "serviceName").trim();
            Map<String, Object> match = null;
            int candidates = 0;
            for (Map<String, Object> f : followups) {
                if (!pid.equals(U.s(f, "patientId"))) continue;
                boolean byId = bid.equals(U.s(f, "bookingId"));
                boolean byDate = "متابعة".equals(svc) && bdate.equals(U.s(f, "date"));
                if (byId || byDate) { candidates++; match = f; }
            }
            if (candidates == 0) continue;
            if (candidates > 1) { skipped++; continue; }
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("fromFollowup", U.s(match, "id"));
            Store.patch("bookings", bid, p, null);
            Map<String, Object> fp = new LinkedHashMap<>();
            fp.put("bookingId", bid);
            Store.patch("followups", U.s(match, "id"), fp, null);
            linked++;
        }
        return new int[]{linked, skipped};
    }

    public static void confirmDelete(final Activity a, final String bookingId, final Runnable after) {
        final Map<String, Object> b = find(bookingId);
        if (b == null) return;
        TextView msg = new TextView(a);
        msg.setText(confirmText(b));
        msg.setTextSize(15f);
        msg.setLineSpacing(0f, 1.35f);
        msg.setIncludeFontPadding(true);
        msg.setTextDirection(TextView.TEXT_DIRECTION_RTL);
        msg.setTextColor(Skin.TEXT);
        int pad = (int) (a.getResources().getDisplayMetrics().density * 20);
        msg.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(a)
                .setTitle("حذف الحجز")
                .setView(msg)
                .setPositiveButton("امسح الحجز", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { delete(a, bookingId, after); }
                })
                .setNeutralButton("مسح نهائي للمريض", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) { confirmWipePatient(a, bookingId, after); }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    /** الخيار الخطير: ملف المريض كله. بيسأل تاني باسم المريض وعدد اللي هيمسح. */
    static void confirmWipePatient(final Activity a, final String bookingId, final Runnable after) {
        final Map<String, Object> b = find(bookingId);
        if (b == null) return;
        final String pid = U.s(b, "patientId");
        final String name = U.s(b, "patientName").isEmpty() ? Store.patientName(pid) : U.s(b, "patientName");
        int visits = Store.visitsOf(pid).size();
        int pays = Store.paymentsOf(pid).size();
        int fus = 0;
        for (Map<String, Object> f : Store.get("followups")) if (pid.equals(U.s(f, "patientId"))) fus++;
        int rxs = 0;
        for (Map<String, Object> r : Store.get("prescriptions")) if (pid.equals(U.s(r, "patientId"))) rxs++;
        int books = 0;
        for (Map<String, Object> x : Store.get("bookings")) if (pid.equals(U.s(x, "patientId"))) books++;

        String text = "مسح نهائي لملف " + name + "؟\n\n"
                + "هيتمسح: بيانات المريض، " + books + " حجز، " + visits + " زيارة، " + pays + " دفعة، "
                + fus + " متابعة، " + rxs + " روشتة، وكل الخصومات.\n\n"
                + "مش بيترجع. لو عايز تشيل الحجز بس، اختار «رجوع» وامسح الحجز من الأول.";

        TextView msg = new TextView(a);
        msg.setText(text);
        msg.setTextSize(15f);
        msg.setLineSpacing(0f, 1.35f);
        msg.setIncludeFontPadding(true);
        msg.setTextDirection(TextView.TEXT_DIRECTION_RTL);
        msg.setTextColor(Skin.TEXT);
        int pad = (int) (a.getResources().getDisplayMetrics().density * 20);
        msg.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(a)
                .setTitle("مسح نهائي")
                .setView(msg)
                .setPositiveButton("امسح الملف كله", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        for (Map<String, Object> x : Store.get("bookings")) {
                            if (pid.equals(U.s(x, "patientId"))) Store.remove("bookings", U.s(x, "id"), null);
                        }
                        Store.removePatientDeep(pid, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) U.toast(a, "ماتمسحش: " + error);
                                else U.toast(a, "ملف " + name + " اتمسح");
                                if (after != null) after.run();
                            }
                        });
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    /** الحذف نفسه — من غير سؤال. بيعمل الصح حسب نوع الصف. */
    public static void delete(final Activity a, final String bookingId, final Runnable after) {
        final Map<String, Object> b = find(bookingId);
        final Map<String, Object> fu = b == null ? null : sourceFollowup(b);
        final String bookingDate = b == null ? "" : U.s(b, "date");

        // ١) لو الصف جاي من متابعة: المتابعة ترجع مستحقة الأول، والحجز ما يتمسحش غير لما ترجع فعلًا
        if (fu != null) {
            Map<String, Object> patch = new LinkedHashMap<>();
            if (!bookingDate.isEmpty()) patch.put("date", bookingDate);
            patch.put("done", false);
            patch.put("cancelled", false);
            patch.put("bookingId", "");
            patch.put("lastAction", "");
            patch.put("rolledNote", "");
            final Map<String, Object> fb = b;
            Store.patch("followups", U.s(fu, "id"), patch, new Store.After() {
                @Override public void done(boolean ok, String error) {
                    if (!ok) {
                        // ما ينفعش نقول «رجعت» وهي ما رجعتش، وما ينفعش نمسح الحجز ونسيب المتابعة ضايعة
                        U.toast(a, "المتابعة ما رجعتش للقايمة (" + error + ") — الحجز زي ما هو، جرّب تاني");
                        if (after != null) after.run();
                        return;
                    }
                    finishDelete(a, fb, bookingId, fu, after);
                }
            });
            return;
        }
        finishDelete(a, b, bookingId, null, after);
    }

    /** الحجز نفسه + الزيارات بتفضل — بعد ما المتابعة (لو موجودة) رجعت بنجاح. */
    static void finishDelete(final Activity a, final Map<String, Object> b, final String bookingId,
                             final Map<String, Object> fu, final Runnable after) {

        // ٢) الزيارات بتفضل (حساب)، بس بيتشال منها رقم الحجز
        for (Map<String, Object> v : Store.get("visits")) {
            if (bookingId.equals(U.s(v, "bookingId"))) {
                Map<String, Object> patch = new LinkedHashMap<>();
                patch.put("bookingId", "");
                Store.patch("visits", U.s(v, "id"), patch, null);
            }
        }

        // ٣) الحجز نفسه
        Store.remove("bookings", bookingId, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) U.toast(a, "ماتمسحش: " + error);
                else if (fu != null) U.toast(a, "الحجز اتمسح — والمتابعة رجعت للقايمة");
                else U.toast(a, "الحجز اتحذف");
                if (after != null) after.run();
            }
        });
    }
}
