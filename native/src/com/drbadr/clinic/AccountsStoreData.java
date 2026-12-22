package com.drbadr.clinic;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * AccountsStoreData — the adapter that feeds {@link AccountsTab} (شاشة «الحسابات والمديونيات»)
 * from {@link Store}. It implements exactly the four interfaces AccountsTab declares — Data,
 * Summary, LatePayer, Balance — and adds nothing the screen does not call.
 *
 * <p>Every number is the live page's own rule, ported from his app.js:
 * <pre>
 *   inFollowup(pid)  = a followups doc with patientId = pid and !done && !cancelled
 *   balance(pid)     = Store.balance(pid)     // charges − paid − discounts, already net
 *   debt             = balance &gt; 0.001 AND the patient is NOT in follow-up
 *   totalDebt        = Σ debt                              «إجمالي المديونيات»
 *   patientsWithDebt = count(debt &gt; 0)                     «27 مريض عليه فلوس»
 *   inFollowUp       = count(balance &gt; 0 && in follow-up)  «11 في المتابعة»
 *   overdueCount     = latePayers().size()                 «متأخرين 7 يوم+»
 *   overdueDays      = clinic.overdueDays, default 7       the window, printed twice
 *   monthCollected   = Σ payments whose date is this calendar month   «محصّل الشهر ده»
 *   latePayers       = overdueList(): not in follow-up, balance &gt; 0.001, and
 *                      daysBetween(since, today) &gt;= overdueDays, most days late first,
 *                      where since = the follow-up close date when that is newer than the last
 *                      activity, otherwise the last activity (newest visit / payment / discount)
 *   activityText     = «قفل المتابعة dd/MM/yyyy» when the counter runs from the close date,
 *                      otherwise «آخر حركة dd/MM/yyyy», or «آخر حركة —» with no movement at all
 *   balances         = every patient with |balance| &gt; 0.001, biggest balance first, credit included
 * </pre>
 *
 * <p>Things that must not drift:
 * <ul>
 *   <li>Money comes from Store only — charges / paid / discountTotal / balance. visit.price is
 *       already net, so visit.discount is never subtracted again anywhere.</li>
 *   <li>The late window is the clinic setting, never a constant.</li>
 *   <li>Money is only read with {@code Store.can("accounts")} (admin implies it); without it the
 *       screen gets zeros and empty lists, the way the page hides money from an assistant.</li>
 *   <li>Dates are stored as yyyy-MM-dd; a full timestamp becomes its local date the way the page's
 *       {@code new Date(...)} does, so a payment saved at 23:30 still counts on that day.</li>
 * </ul>
 *
 * <p>Usage: {@code AccountsTab.Data data = new AccountsStoreData();} — build a fresh one per
 * render; it holds no state between calls.
 */
public final class AccountsStoreData implements AccountsTab.Data {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US);
    private static final double EPS = 0.001d;
    private static final int DEFAULT_OVERDUE_DAYS = 7;

    public AccountsStoreData() {
    }

    /* =====================================================================================
       AccountsTab.Data
       ===================================================================================== */

    @Override
    public AccountsTab.Summary summary() {
        Snapshot snap = snapshot();

        long totalDebt = 0L;
        int withDebt = 0;
        int inFollowUp = 0;
        for (String pid : snap.withBalance) {
            double bal = snap.balance(pid);
            if (bal <= EPS) {
                continue;
            }
            if (snap.inFollowUp.contains(pid)) {
                inFollowUp++;
            } else {
                totalDebt += Math.round(bal);
                withDebt++;
            }
        }

        long monthCollected = 0L;
        int monthPayments = 0;
        if (snap.moneyVisible) {
            String month = snap.today.substring(0, 7); // yyyy-MM
            List<Map<String, Object>> pays = Store.get("payments");
            if (pays != null) {
                for (Map<String, Object> p : pays) {
                    String date = isoDate(U.s(p, "date"));
                    if (date.length() >= 7 && date.substring(0, 7).equals(month)) {
                        monthCollected += Math.round(U.n(p, "amount"));
                        monthPayments++;
                    }
                }
            }
        }

        return new Sum(totalDebt, withDebt, inFollowUp, snap.lateOrder.size(),
                snap.window, monthCollected, monthPayments);
    }

    @Override
    public List<AccountsTab.LatePayer> latePayers() {
        Snapshot snap = snapshot();
        List<AccountsTab.LatePayer> out = new ArrayList<>();
        for (String pid : snap.lateOrder) {
            Late row = snap.late.get(pid);
            if (row != null) {
                out.add(row);
            }
        }
        return out;
    }

    @Override
    public List<AccountsTab.Balance> balances() {
        Snapshot snap = snapshot();
        List<AccountsTab.Balance> out = new ArrayList<>();
        for (String pid : snap.balanceOrder) {
            Bal row = snap.balances.get(pid);
            if (row != null) {
                out.add(row);
            }
        }
        return out;
    }

    /* =====================================================================================
       The one pass over Store that the three calls above read from
       ===================================================================================== */

    private Snapshot snapshot() {
        Snapshot s = new Snapshot();
        s.today = LocalDate.now().toString();
        s.window = overdueDays();
        s.moneyVisible = canSeeMoney();
        if (!s.moneyVisible) {
            return s; // no accounts permission: zeros and empty lists, never the clinic's money
        }

        List<Map<String, Object>> patients = Store.get("patients");
        if (patients == null) {
            return s;
        }

        Map<String, List<Map<String, Object>>> visits = byPatient(Store.get("visits"));
        Map<String, List<Map<String, Object>>> pays = byPatient(Store.get("payments"));
        Map<String, List<Map<String, Object>>> discs = byPatient(Store.get("discounts"));

        // inFollowup + followupClosedOn(): the day each patient's follow-up was closed
        Set<String> inFollowUp = new HashSet<>();
        Map<String, String> closedOn = new HashMap<>();
        List<Map<String, Object>> fus = Store.get("followups");
        if (fus != null) {
            for (Map<String, Object> f : fus) {
                String pid = U.s(f, "patientId");
                if (pid.isEmpty()) {
                    continue;
                }
                boolean done = U.b(f, "done");
                boolean cancelled = U.b(f, "cancelled");
                if (!done && !cancelled) {
                    inFollowUp.add(pid); // still following up: not a debt yet
                    continue;
                }
                String at = U.s(f, "cancelledAt");
                if (at.isEmpty()) {
                    at = U.s(f, "doneAt");
                }
                String day = isoDate(at);
                if (day.isEmpty()) {
                    continue;
                }
                String prev = closedOn.get(pid);
                if (prev == null || day.compareTo(prev) > 0) {
                    closedOn.put(pid, day); // newest close wins
                }
            }
        }

        // lastActivity(): newest of visits, payments and discounts
        Map<String, String> lastActivity = new HashMap<>();
        collectLast(lastActivity, visits);
        collectLast(lastActivity, pays);
        collectLast(lastActivity, discs);

        for (Map<String, Object> p : patients) {
            String pid = U.s(p, "id");
            if (pid.isEmpty()) {
                pid = U.s(p, "_id");
            }
            if (pid.isEmpty()) {
                continue;
            }
            double bal = Store.balance(pid);
            if (Math.abs(bal) <= EPS) {
                continue; // the page's rows: |balance| > 0.001
            }
            String name = U.s(p, "name");
            if (name.isEmpty()) {
                name = Store.patientName(pid);
            }
            String phone = digits(U.s(p, "phone"));
            String last = lastActivity.get(pid);
            String closed = closedOn.get(pid);
            boolean closedRunsTheClock = closed != null && (last == null || closed.compareTo(last) > 0);

            s.withBalance.add(pid);
            s.balances.put(pid, new Bal(pid, name, phone, Math.round(bal), bal,
                    last == null ? "—" : DMY.format(LocalDate.parse(last)),
                    bal > EPS && inFollowUp.contains(pid)));

            if (bal > EPS && !inFollowUp.contains(pid)) {
                String since = closedRunsTheClock ? closed : last;
                int days = since == null ? 0 : daysBetween(since, s.today);
                if (days >= s.window) {
                    String activity = closedRunsTheClock
                            ? "قفل المتابعة " + DMY.format(LocalDate.parse(closed))
                            : "آخر حركة " + (last == null ? "—" : DMY.format(LocalDate.parse(last)));
                    s.late.put(pid, new Late(pid, name, phone, Math.round(bal), activity, days));
                    s.lateOrder.add(pid);
                }
            }
        }

        // balances: biggest first (the page's sort); Collections.sort is stable, ties keep patient order
        s.balanceOrder.addAll(s.balances.keySet());
        Collections.sort(s.balanceOrder, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return Double.compare(s.balances.get(b).exact, s.balances.get(a).exact);
            }
        });

        // latePayers: most days late first, like overdueList()
        Collections.sort(s.lateOrder, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return Integer.compare(s.late.get(b).daysLate, s.late.get(a).daysLate);
            }
        });

        s.inFollowUp = inFollowUp;
        return s;
    }

    private static void collectLast(Map<String, String> into,
                                    Map<String, List<Map<String, Object>>> byPid) {
        for (Map.Entry<String, List<Map<String, Object>>> e : byPid.entrySet()) {
            String best = into.get(e.getKey());
            for (Map<String, Object> row : e.getValue()) {
                String d = isoDate(U.s(row, "date"));
                if (d.isEmpty()) {
                    continue;
                }
                if (best == null || d.compareTo(best) > 0) {
                    best = d;
                }
            }
            if (best != null) {
                into.put(e.getKey(), best);
            }
        }
    }

    private static Map<String, List<Map<String, Object>>> byPatient(List<Map<String, Object>> rows) {
        Map<String, List<Map<String, Object>>> out = new HashMap<>();
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> row : rows) {
            String pid = U.s(row, "patientId");
            if (pid.isEmpty()) {
                continue;
            }
            List<Map<String, Object>> list = out.get(pid);
            if (list == null) {
                list = new ArrayList<>();
                out.put(pid, list);
            }
            list.add(row);
        }
        return out;
    }

    /* =====================================================================================
       Clinic setting, permission, dates
       ===================================================================================== */

    /** Money is visible only with the accounts permission; the admin always has it. */
    private static boolean canSeeMoney() {
        return Store.isAdmin() || Store.can("accounts");
    }

    /**
     * The late window: {@code clinic.overdueDays}, else {@code clinic.settings.overdueDays},
     * else {@code me.overdueDays}, else 7 — the page's {@code num(db.settings.overdueDays) || 7}.
     */
    private static int overdueDays() {
        double v = U.n(Store.clinic, "overdueDays");
        if (v <= 0 && Store.clinic != null) {
            Object nested = Store.clinic.get("settings");
            if (nested instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> settings = (Map<String, Object>) nested;
                v = U.n(settings, "overdueDays");
            }
        }
        if (v <= 0) {
            v = U.n(Store.me, "overdueDays");
        }
        return v > 0 ? (int) Math.round(v) : DEFAULT_OVERDUE_DAYS;
    }

    /**
     * The yyyy-MM-dd of a stored date or timestamp, or "" when there is none. A full timestamp
     * becomes its local date, the way the page's {@code new Date(...)} does.
     */
    private static String isoDate(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.length() < 10) {
            return "";
        }
        if (s.length() > 10 && s.charAt(10) == 'T') {
            try {
                return OffsetDateTime.parse(s).atZoneSameInstant(ZoneId.systemDefault())
                        .toLocalDate().toString();
            } catch (RuntimeException ignored) {
                // try the UTC form below
            }
            try {
                return Instant.parse(s).atZone(ZoneId.systemDefault()).toLocalDate().toString();
            } catch (RuntimeException ignored) {
                // fall through to the plain date prefix
            }
        }
        String head = s.substring(0, 10);
        if (head.charAt(4) != '-' || head.charAt(7) != '-') {
            return "";
        }
        return head;
    }

    private static int daysBetween(String fromIso, String toIso) {
        try {
            return (int) ChronoUnit.DAYS.between(LocalDate.parse(fromIso), LocalDate.parse(toIso));
        } catch (RuntimeException e) {
            return 0;
        }
    }

    /** «01005385519» — digits only, like the page's waNumber(). */
    private static String digits(String phone) {
        if (phone == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < phone.length(); i++) {
            char c = phone.charAt(i);
            if (c >= '0' && c <= '9') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /* =====================================================================================
       The snapshot + the row types AccountsTab asks for
       ===================================================================================== */

    private static final class Snapshot {
        String today = "";
        int window = DEFAULT_OVERDUE_DAYS;
        boolean moneyVisible;
        final List<String> withBalance = new ArrayList<>();
        final List<String> balanceOrder = new ArrayList<>();
        final List<String> lateOrder = new ArrayList<>();
        final Map<String, Bal> balances = new HashMap<>();
        final Map<String, Late> late = new HashMap<>();
        Set<String> inFollowUp = new HashSet<>();

        double balance(String pid) {
            Bal b = balances.get(pid);
            return b == null ? 0d : b.exact;
        }
    }

    /** AccountsTab.Summary — the three tiles at the top of الحسابات. */
    private static final class Sum implements AccountsTab.Summary {
        private final long totalDebt;
        private final int patientsWithDebt;
        private final int inFollowUp;
        private final int overdueCount;
        private final int overdueDays;
        private final long monthCollected;
        private final int monthPayments;

        Sum(long totalDebt, int patientsWithDebt, int inFollowUp, int overdueCount,
            int overdueDays, long monthCollected, int monthPayments) {
            this.totalDebt = totalDebt;
            this.patientsWithDebt = patientsWithDebt;
            this.inFollowUp = inFollowUp;
            this.overdueCount = overdueCount;
            this.overdueDays = overdueDays;
            this.monthCollected = monthCollected;
            this.monthPayments = monthPayments;
        }

        @Override
        public long totalDebt() {
            return totalDebt;
        }

        @Override
        public int patientsWithDebt() {
            return patientsWithDebt;
        }

        @Override
        public int inFollowUp() {
            return inFollowUp;
        }

        @Override
        public int overdueCount() {
            return overdueCount;
        }

        @Override
        public int overdueDays() {
            return overdueDays;
        }

        @Override
        public long monthCollected() {
            return monthCollected;
        }

        @Override
        public int monthPayments() {
            return monthPayments;
        }
    }

    /** AccountsTab.LatePayer — one row inside «تنبيه المتأخرين». */
    private static final class Late implements AccountsTab.LatePayer {
        private final String patientId;
        private final String name;
        private final String phone;
        private final long owed;
        private final String activityText;
        private final int daysLate;

        Late(String patientId, String name, String phone, long owed, String activityText, int daysLate) {
            this.patientId = patientId;
            this.name = name;
            this.phone = phone;
            this.owed = owed;
            this.activityText = activityText;
            this.daysLate = daysLate;
        }

        @Override
        public String patientId() {
            return patientId;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String phone() {
            return phone;
        }

        @Override
        public long owed() {
            return owed;
        }

        @Override
        public String activityText() {
            return activityText;
        }

        @Override
        public int daysLate() {
            return daysLate;
        }
    }

    /** AccountsTab.Balance — one row inside «كل الأرصدة». */
    private static final class Bal implements AccountsTab.Balance {
        private final String patientId;
        private final String name;
        private final String phone;
        private final long owed;
        private final double exact;
        private final String lastActivity;
        private final boolean followUpOnly;

        Bal(String patientId, String name, String phone, long owed, double exact,
            String lastActivity, boolean followUpOnly) {
            this.patientId = patientId;
            this.name = name;
            this.phone = phone;
            this.owed = owed;
            this.exact = exact;
            this.lastActivity = lastActivity;
            this.followUpOnly = followUpOnly;
        }

        @Override
        public String patientId() {
            return patientId;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public String phone() {
            return phone;
        }

        @Override
        public long owed() {
            return owed;
        }

        @Override
        public String lastActivity() {
            return lastActivity;
        }

        @Override
        public boolean followUpOnly() {
            return followUpOnly;
        }
    }
}
