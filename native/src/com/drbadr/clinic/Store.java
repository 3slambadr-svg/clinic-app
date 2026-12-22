package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** الذاكرة المحلية: نفس مجموعات تطبيق الويب تحت clinics/main2 */
public class Store {

    public static final String[] COLLS = {
            "patients", "bookings", "visits", "payments", "discounts", "services", "followups"
    };

    static final Map<String, List<Map<String, Object>>> D = new HashMap<>();
    public static Map<String, Object> clinic = new LinkedHashMap<>();
    public static Map<String, Object> me = new LinkedHashMap<>();

    public static volatile boolean ok = true;
    public static volatile boolean busy = false;
    public static volatile String err = "";
    public static volatile long lastSync = 0;

    static final List<Runnable> listeners = new ArrayList<>();

    public static void addListener(Runnable r) {
        synchronized (listeners) { if (!listeners.contains(r)) listeners.add(r); }
    }

    public static void removeListener(Runnable r) {
        synchronized (listeners) { listeners.remove(r); }
    }

    static void fire() {
        List<Runnable> copy;
        synchronized (listeners) { copy = new ArrayList<>(listeners); }
        for (Runnable r : copy) {
            try { r.run(); } catch (Exception ignored) { }
        }
    }

    public static List<Map<String, Object>> get(String coll) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            return l == null ? new ArrayList<Map<String, Object>>() : new ArrayList<>(l);
        }
    }

    // ------------------------------------------------------------ تحميل

    public interface After { void done(boolean success, String error); }

    static String[] collsToLoad() {
        List<String> l = new ArrayList<>();
        l.add("patients");
        l.add("bookings");
        l.add("services");
        l.add("followups");
        // collections الفلوس بتتحمل للمدير بس — توفير في القراءات وحدود فايربيز المجانية
        if (can("accounts")) {
            l.add("visits");
            l.add("payments");
            l.add("discounts");
        }
        return l.toArray(new String[0]);
    }

    public static void refresh(final Runnable after) {
        if (busy) { if (after != null) after.run(); return; }
        busy = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    for (String c : collsToLoad()) {
                        List<Map<String, Object>> l = Fb.listAll(c);
                        synchronized (D) { D.put(c, l); }
                    }
                    Map<String, Object> cl = Fb.getDoc("clinics/" + Fb.CLINIC);
                    if (cl != null) clinic = cl;
                    if (Fb.uid() != null) {
                        Map<String, Object> u = Fb.getDoc("clinics/" + Fb.CLINIC + "/users/" + Fb.uid());
                        if (u != null) me = u;
                    }
                    ok = true;
                    err = "";
                } catch (Exception e) {
                    ok = false;
                    error = Fb.errMsg(e);
                    err = error;
                }
                busy = false;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) lastSync = System.currentTimeMillis();
                        fire();
                        if (after != null) after.run();
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ كتابة

    /** بعد أي كتابة ناجحة: بنحدّث الذاكرة على طول من غير إعادة تحميل كاملة (توفير قراءات) */
    static void applyLocal(String coll, String id, Map<String, Object> data, boolean replace) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            if (l == null) { l = new ArrayList<>(); D.put(coll, l); }
            for (int i = 0; i < l.size(); i++) {
                if (id.equals(U.s(l.get(i), "id"))) {
                    if (replace) l.set(i, data);
                    else l.get(i).putAll(data);
                    return;
                }
            }
            l.add(data);
        }
    }

    public static void create(final String coll, final String id, final Map<String, Object> data, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try { Fb.create(coll, id, data); } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) {
                            Map<String, Object> local = new LinkedHashMap<>(data);
                            local.put("id", id);
                            applyLocal(coll, id, local, true);
                            lastSync = System.currentTimeMillis();
                            fire();
                        }
                        if (after != null) after.done(fe == null, fe);
                    }
                });
            }
        });
    }

    public static void patch(final String coll, final String id, final Map<String, Object> data, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try { Fb.patch(coll, id, data); } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) {
                            applyLocal(coll, id, data, false);
                            fire();
                        }
                        if (after != null) after.done(fe == null, fe);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ صلاحيات

    public static boolean isAdmin() {
        return "admin".equals(U.s(me, "role"));
    }

    public static boolean can(String perm) {
        if (isAdmin()) return true;
        Object p = me.get("perms");
        if (p instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) p;
            return Boolean.TRUE.equals(m.get(perm)) || "true".equals(String.valueOf(m.get(perm)));
        }
        return false;
    }

    public static String myName() {
        String n = U.s(me, "name");
        if (!n.isEmpty()) return n;
        String e = U.s(me, "email");
        return e.isEmpty() ? "حساب" : e;
    }

    // ------------------------------------------------------------ مرضى

    public static Map<String, Object> patient(String id) {
        for (Map<String, Object> p : get("patients")) {
            if (id.equals(U.s(p, "id"))) return p;
        }
        return null;
    }

    public static String patientName(String id) {
        Map<String, Object> p = patient(id);
        return p == null ? "" : U.s(p, "name");
    }

    public static List<Map<String, Object>> patientsSorted() {
        List<Map<String, Object>> l = get("patients");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return l;
    }

    public static List<Map<String, Object>> of(String coll, String pid) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : get(coll)) {
            if (pid.equals(U.s(r, "patientId"))) out.add(r);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        return out;
    }

    public static List<Map<String, Object>> visitsOf(String pid) { return of("visits", pid); }
    public static List<Map<String, Object>> paymentsOf(String pid) { return of("payments", pid); }
    public static List<Map<String, Object>> discountsOf(String pid) { return of("discounts", pid); }

    public static double charges(String pid) {
        double s = 0;
        for (Map<String, Object> v : of("visits", pid)) s += U.n(v, "price");
        return U.round2(s);
    }

    public static double paid(String pid) {
        double s = 0;
        for (Map<String, Object> p : of("payments", pid)) s += U.n(p, "amount");
        return U.round2(s);
    }

    public static double discountTotal(String pid) {
        double s = 0;
        for (Map<String, Object> d : of("discounts", pid)) s += U.n(d, "amount");
        return U.round2(s);
    }

    public static double balance(String pid) {
        return U.round2(charges(pid) - paid(pid) - discountTotal(pid));
    }

    // ------------------------------------------------------------ حجوزات

    public static List<Map<String, Object>> bookingsOn(String date) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> b : get("bookings")) {
            if (date.equals(U.s(b, "date"))) out.add(b);
        }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "time").compareTo(U.s(b, "time"));
            }
        });
        return out;
    }

    public static String statusLabel(String st) {
        if ("arrived".equals(st)) return "وصل / مستني";
        if ("inchair".equals(st)) return "في الكرسي";
        if ("done".equals(st)) return "خلص";
        if ("cancelled".equals(st)) return "ملغي";
        return "محجوز";
    }

    public static int statusColor(String st) {
        if ("arrived".equals(st) || "inchair".equals(st)) return 0xFFB45309;
        if ("done".equals(st)) return 0xFF15803D;
        if ("cancelled".equals(st)) return 0xFFD92D20;
        return 0xFF2563A8;
    }

    // ------------------------------------------------------------ خدمات

    public static List<Map<String, Object>> servicesActive() {
        List<Map<String, Object>> l = new ArrayList<>();
        for (Map<String, Object> s : get("services")) {
            Object act = s.get("active");
            if (Boolean.FALSE.equals(act)) continue;
            l.add(s);
        }
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                double oa = U.n(a, "order"), ob = U.n(b, "order");
                if (oa != ob) return oa < ob ? -1 : 1;
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return l;
    }

    public static List<Map<String, Object>> paymentsSorted() {
        List<Map<String, Object>> l = get("payments");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        return l;
    }

    public static double paidOn(String date) {
        double s = 0;
        for (Map<String, Object> p : get("payments")) {
            if (date.equals(U.s(p, "date"))) s += U.n(p, "amount");
        }
        return U.round2(s);
    }

    public static double paidInMonth(String yyyymm) {
        double s = 0;
        for (Map<String, Object> p : get("payments")) {
            if (U.s(p, "date").startsWith(yyyymm)) s += U.n(p, "amount");
        }
        return U.round2(s);
    }
}
