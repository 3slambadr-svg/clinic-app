package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * يوصّل كروت الرئيسية (HomeCards) ببيانات المخزن وأزرار التطبيق.
 */
public final class HomeData {

    private HomeData() {
    }

    static int statusInt(String st) {
        if ("arrived".equals(st)) return HomeCards.QueueRow.ARRIVED;
        if ("inchair".equals(st)) return HomeCards.QueueRow.IN_CHAIR;
        if ("done".equals(st)) return HomeCards.QueueRow.DONE;
        if ("cancelled".equals(st)) return HomeCards.QueueRow.CANCELLED;
        return HomeCards.QueueRow.BOOKED;
    }

    static Map<String, Object> bookingById(String id) {
        for (Map<String, Object> b : Store.get("bookings")) {
            if (id.equals(U.s(b, "id"))) return b;
        }
        return null;
    }

    static Map<String, Object> followupById(String id) {
        for (Map<String, Object> f : Store.get("followups")) {
            if (id.equals(U.s(f, "id"))) return f;
        }
        return null;
    }

    static void patchBooking(final MainActivity host, String id, Map<String, Object> data) {
        Store.patch("bookings", id, data, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) U.toast(host, "ماتحفظش: " + error);
            }
        });
    }

    static HomeCards.Data data() {
        return new HomeCards.Data() {
            @Override public List<HomeCards.QueueRow> todayQueue() {
                String today = U.todayISO();
                List<HomeCards.QueueRow> out = new ArrayList<>();
                for (Map<String, Object> b : Store.bookingsOn(today)) {
                    String st = U.s(b, "status");
                    if ("done".equals(st) || "cancelled".equals(st)) continue;
                    String pid = U.s(b, "patientId");
                    StringBuilder det = new StringBuilder();
                    String svc = U.s(b, "serviceName");
                    if (!svc.isEmpty()) det.append(svc);
                    double price = U.n(b, "price");
                    if (price > 0) {
                        if (det.length() > 0) det.append(" · ");
                        det.append(U.money(price));
                    }
                    double disc = U.n(b, "discount");
                    if (disc > 0) {
                        if (det.length() > 0) det.append(" · ");
                        det.append("خصم ").append(U.money(disc));
                    }
                    String note = U.s(b, "note");
                    if (!note.isEmpty()) {
                        if (det.length() > 0) det.append(" · ");
                        det.append(note);
                    }
                    out.add(new HomeCards.QueueRow(U.s(b, "id"), U.s(b, "time"),
                            Store.patientName(pid), det.toString(), statusInt(st),
                            U.s(Store.patient(pid), "phone")));
                }
                return out;
            }

            @Override public int doneTodayCount() {
                int n = 0;
                for (Map<String, Object> b : Store.bookingsOn(U.todayISO())) {
                    if ("done".equals(U.s(b, "status"))) n++;
                }
                return n;
            }

            @Override public List<HomeCards.FuRow> upcomingFollowups() {
                String today = U.todayISO();
                String limit = U.addDays(today, 7);
                List<HomeCards.FuRow> out = new ArrayList<>();
                for (Map<String, Object> f : Store.get("followups")) {
                    // الصفحة: db.followups.filter(f => !f.done && !f.cancelled && f.date <= addDays(today,7))
                    // من غير السطر ده كان التطبيق بيعدّ المتابعات المقفولة والملغية كمان (27 بدل 10)
                    // وكان بيوري نفس المريض مرتين: صف مفتوح وصف خلص.
                    if (U.b(f, "done") || U.b(f, "cancelled")) continue;
                    String d = U.s(f, "date");
                    if (d.isEmpty() || d.compareTo(limit) > 0) continue;
                    String pid = U.s(f, "patientId");
                    int every = FollowupsTab.everyOf(f);
                    double b = Store.balance(pid);
                    out.add(new HomeCards.FuRow(U.s(f, "id"), pid, Store.patientName(pid), d,
                            days(today, d), Math.max(0, days(d, today)), U.s(f, "note"),
                            (int) U.n(f, "missedCount"), every, b,
                            Store.charges(pid) > 0.001, U.s(Store.patient(pid), "phone"),
                            FollowupsTab.undoable(f)));
                }
                Collections.sort(out, new Comparator<HomeCards.FuRow>() {
                    @Override public int compare(HomeCards.FuRow a, HomeCards.FuRow b) {
                        if (a.daysFromToday == 0 && b.daysFromToday != 0) return -1;
                        if (b.daysFromToday == 0 && a.daysFromToday != 0) return 1;
                        boolean ap = a.daysFromToday < 0, bp = b.daysFromToday < 0;
                        if (ap != bp) return ap ? -1 : 1;
                        if (ap) return b.dateIso.compareTo(a.dateIso);
                        return a.dateIso.compareTo(b.dateIso);
                    }
                });
                return out;
            }

            @Override public List<HomeCards.OverdueRow> overdueDebts() {
                List<HomeCards.OverdueRow> out = new ArrayList<>();
                if (!Store.can("accounts")) return out;
                // نفس قاعدة الصفحة: اللي في متابعة مش متأخر، ولازم يعدّي overdueDays
                for (ClinicRules.Overdue o : ClinicRules.overdueList()) {
                    out.add(new HomeCards.OverdueRow(o.patientId, o.name, o.balance, o.days));
                }
                Collections.sort(out, new Comparator<HomeCards.OverdueRow>() {
                    @Override public int compare(HomeCards.OverdueRow a, HomeCards.OverdueRow b) {
                        if (a.daysLate != b.daysLate) return b.daysLate - a.daysLate;
                        return Double.compare(b.amount, a.amount);
                    }
                });
                return out;
            }
        };
    }

    static int days(String fromIso, String toIso) {
        try {
            java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US);
            f.setLenient(false);
            long a = f.parse(fromIso).getTime();
            long b = f.parse(toIso).getTime();
            return (int) Math.round((b - a) / 86400000.0);
        } catch (Exception e) {
            return 0;
        }
    }

    /** آخر حركة للمريض: أحدث زيارة أو دفعة، بعدد أيام من النهاردة */
    static int lastActivityDaysAgo(String pid) {
        String last = "";
        for (Map<String, Object> v : Store.visitsOf(pid)) {
            String d = U.s(v, "date");
            if (d.compareTo(last) > 0) last = d;
        }
        for (Map<String, Object> p : Store.paymentsOf(pid)) {
            String d = U.s(p, "date");
            if (d.compareTo(last) > 0) last = d;
        }
        if (last.isEmpty()) return 0;
        return Math.max(0, days(last, U.todayISO()));
    }

    static HomeCards.Listener listener(final MainActivity host) {
        return new HomeCards.Listener() {
            @Override public void onAllBookings() { host.select(MainActivity.T_BOOKINGS); }
            @Override public void onNewBooking() { host.dashboardTab.newBooking(); }

            @Override public void onQueueCheckIn(HomeCards.QueueRow r) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("status", "arrived");
                m.put("arrivedAt", U.isoNow());   // الصفحة بتسجل وقت الوصول
                patchBooking(host, r.id, m);
            }

            @Override public void onQueueInChair(HomeCards.QueueRow r) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("status", "inchair");
                patchBooking(host, r.id, m);
            }

            @Override public void onQueueCheckout(HomeCards.QueueRow r) {
                Map<String, Object> b = bookingById(r.id);
                if (b != null) Dlg.checkout(host, b, null);
            }

            @Override public void onQueueDelete(HomeCards.QueueRow r) {
                BookingOps.confirmDelete(host, r.id, new Runnable() {
                    @Override public void run() { host.dashboardTab.update(); }
                });
            }

            @Override public void onQueueWhatsApp(HomeCards.QueueRow r) {
                Wa.open(host, r.phone, "أهلاً " + r.patientName + "، عيادة " + U.s(Store.clinic, "name") + " 👋", true);
            }

            @Override public void onFollowupAttended(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.attended(f);
            }

            @Override public void onFollowupMissed(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.missed(f);
            }

            @Override public void onFollowupCancel(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.cancel(f);
            }

            @Override public void onFollowupUndo(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.undo(f);
            }

            @Override public void onFollowupEditEvery(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.followupDialog(r.patientId, f);
            }

            @Override public void onFollowupOpen(HomeCards.FuRow r) { PatientActivity.open(host, r.patientId); }

            @Override public void onFollowupWhatsApp(HomeCards.FuRow r) {
                Map<String, Object> f = followupById(r.id);
                if (f != null) host.followupsTab.remind(f);
            }

            @Override public void onOverdueOpen(HomeCards.OverdueRow r) { PatientActivity.open(host, r.patientId); }

            @Override public void onOverdueSeeAll() { host.select(MainActivity.T_ACCOUNTS); }
        };
    }
}
