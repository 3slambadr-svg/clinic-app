package com.drbadr.clinic;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * تاب الحجوزات بشكله في صفحة الويب (BookingsPage) موصول بالمخزن وأزرار التطبيق.
 */
public class BookingsRoute extends Tab {

    private final Activity a;
    private BookingsPage page;
    private View root;

    private String day = U.todayISO();

    /** المستخدم غيّر اليوم بنفسه؟ لو لأ، الشاشة بتفضل على «النهاردة» حتى لو التطبيق فتح من امبارح. */
    private boolean dayPicked = false;
    private String query = "";
    private boolean filterActive = false;
    private String filterKind = "";

    public BookingsRoute(MainActivity host) {
        super(host);
        a = host;
    }

    private final class Row implements BookingsPage.Booking {
        final Map<String, Object> m;
        Row(Map<String, Object> m) { this.m = m; }
        @Override public String id() { return U.s(m, "id"); }
        @Override public String time() { return U.s(m, "time"); }
        @Override public String patientName() { return Store.patientName(U.s(m, "patientId")); }
        @Override public String dateIso() { return U.s(m, "date"); }
        @Override public String phone() { return U.s(Store.patient(U.s(m, "patientId")), "phone"); }
        @Override public String notes() { return U.s(m, "note"); }
        @Override public String rollNote() {
            int roll = (int) U.n(m, "rollCount");
            String orig = U.s(m, "origDate");
            if (roll <= 0 || orig.isEmpty()) return "";
            return "متحوّل من " + U.dmy(orig) + " · اتأجل " + (roll == 1 ? "مرة" : roll + " مرات");
        }
        @Override public String status() { return U.s(m, "status"); }
        @Override public boolean noShow() { return "noshow".equals(U.s(m, "cancelKind")); }
        @Override public long price() { return Math.round(U.n(m, "price")); }
        @Override public long gross() {
            double g = 0;
            Object items = m.get("items");
            if (items instanceof List) {
                for (Object o : (List<?>) items) {
                    if (o instanceof Map) g += U.n((Map<String, Object>) o, "price");
                }
            }
            return Math.round(g);
        }
    }

    private List<Map<String, Object>> source() {
        if (!query.isEmpty()) {
            String q = query.trim();
            List<Map<String, Object>> out = new ArrayList<>();
            for (Map<String, Object> b : Store.get("bookings")) {
                String nm = Store.patientName(U.s(b, "patientId"));
                String ph = U.s(Store.patient(U.s(b, "patientId")), "phone");
                if (nm.contains(q) || ph.contains(q)) out.add(b);
            }
            Collections.sort(out, new Comparator<Map<String, Object>>() {
                @Override public int compare(Map<String, Object> x, Map<String, Object> y) {
                    return U.s(y, "date").compareTo(U.s(x, "date"));
                }
            });
            return out;
        }
        List<Map<String, Object>> list = Store.bookingsOn(day);
        if (filterActive) {
            List<Map<String, Object>> f = new ArrayList<>();
            for (Map<String, Object> b : list) {
                String st = U.s(b, "status");
                if ("waiting".equals(filterKind)) {
                    if ("arrived".equals(st) || "inchair".equals(st)) f.add(b);
                } else if (!"cancelled".equals(st)) {
                    f.add(b);
                }
            }
            return f;
        }
        return list;
    }

    @Override
    public View build() {
        if (root != null) return root;
        root = U.scroll(a, BookingsPage.create(a, data(), listener(), Skin.dark));
        return root;
    }

    @Override
    public void update() {
        // لو المستخدم مش اختار يوم بنفسه، «النهاردة» معناها النهاردة فعلاً
        if (!dayPicked) day = U.todayISO();
        View fresh = U.scroll(a, BookingsPage.create(a, data(), listener(), Skin.dark));
        root = fresh;
        host.showTabContent(fresh);
    }

    private BookingsPage.Data data() {
        return new BookingsPage.Data() {
            @Override public String dayIso() { return day; }
            @Override public boolean filterActive() { return filterActive; }
            @Override public String filterKind() { return filterKind; }
            @Override public String query() { return query; }

            @Override public BookingsPage.Counts counts() {
                int booked = 0, waiting = 0, done = 0, noShow = 0, cancelled = 0;
                for (Map<String, Object> b : source()) {
                    String st = U.s(b, "status");
                    if ("booked".equals(st)) booked++;
                    else if ("arrived".equals(st) || "inchair".equals(st)) waiting++;
                    else if ("done".equals(st)) done++;
                    else if ("cancelled".equals(st)) {
                        if ("noshow".equals(U.s(b, "cancelKind"))) noShow++; else cancelled++;
                    }
                }
                final int fb = booked, fw = waiting, fd = done, fn = noShow, fc = cancelled;
                return new BookingsPage.Counts() {
                    @Override public int booked() { return fb; }
                    @Override public int waiting() { return fw; }
                    @Override public int done() { return fd; }
                    @Override public int noShow() { return fn; }
                    @Override public int cancelled() { return fc; }
                };
            }

            @Override public List<BookingsPage.Booking> bookings() {
                List<BookingsPage.Booking> out = new ArrayList<>();
                for (Map<String, Object> b : source()) out.add(new Row(b));
                return out;
            }

            @Override public boolean canDelete() { return Store.can("delete"); }
            @Override public String clinicName() { return U.s(Store.clinic, "name"); }
        };
    }

    private BookingsPage.Listener listener() {
        return new BookingsPage.Listener() {
            @Override public void onNewBooking() {
                Intent i = new Intent(a, BookingFormActivity.class);
                i.putExtra("date", day);
                a.startActivity(i);
            }
            @Override public void onPreviousDay() { dayPicked = true; day = U.addDays(day, -1); filterActive = false; update(); }
            @Override public void onNextDay() { dayPicked = true; day = U.addDays(day, 1); filterActive = false; update(); }
            @Override public void onToday() { dayPicked = false; day = U.todayISO(); filterActive = false; update(); }
            @Override public void onDayPicked(String iso) { if (iso != null && !iso.isEmpty()) { dayPicked = true; day = iso; filterActive = false; update(); } }
            @Override public void onSearch(String q) { query = q == null ? "" : q; update(); }
            @Override public void onClearSearch() { query = ""; update(); }
            @Override public void onClearFilter() { filterActive = false; filterKind = ""; update(); }

            @Override public void onCheckIn(String id) { setStatus(id, "arrived"); }
            @Override public void onInChair(String id) { setStatus(id, "inchair"); }

            @Override public void onCheckout(String id) {
                Map<String, Object> b = find(id);
                if (b != null) Dlg.checkout(a, b, new Runnable() {
                    @Override public void run() { update(); }
                });
            }

            @Override public void onCancel(final String id) {
                new Sheet.Builder(a)
                        .setItems(new String[]{"لم يحضر", "إلغاء الحجز"}, new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                Map<String, Object> m = new LinkedHashMap<>();
                                m.put("status", "cancelled");
                                m.put("cancelKind", w == 0 ? "noshow" : "cancelled");
                                Store.patch("bookings", id, m, afterUpdate());
                            }
                        }).show();
            }

            @Override public void onEdit(String id) {
                Intent i = new Intent(a, BookingFormActivity.class);
                i.putExtra("bookingId", id);
                a.startActivity(i);
            }

            @Override public void onDelete(final String id) {
                new Sheet.Builder(a)
                        .setMessage("تحذف الحجز ده؟")
                        .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                Store.remove("bookings", id, new Store.After() {
                                    @Override public void done(boolean ok, String error) {
                                        if (!ok) U.toast(a, "ماتمسحش: " + error);
                                        update();
                                    }
                                });
                            }
                        })
                        .setNegativeButton("إلغاء", null).show();
            }

            @Override public void onWhatsApp(String phone, String text) { Wa.open(a, phone, text, true); }
        };
    }

    private Map<String, Object> find(String id) {
        for (Map<String, Object> b : Store.get("bookings")) {
            if (id.equals(U.s(b, "id"))) return b;
        }
        return null;
    }

    private void setStatus(String id, String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        // زي الصفحة: وقت الوصول بيتسجل مع الحالة، ووقت الخروج كمان
        if ("arrived".equals(status)) m.put("arrivedAt", U.isoNow());
        if ("done".equals(status)) m.put("doneAt", U.isoNow());
        Store.patch("bookings", id, m, afterUpdate());
    }

    private Store.After afterUpdate() {
        return new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) U.toast(a, "ماتحفظش: " + error);
                update();
            }
        };
    }
}
