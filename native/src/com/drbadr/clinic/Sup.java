package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * بيانات المستلزمات: stores / supplies / storePays — نفس مجموعات تطبيق الويب تحت clinics/main2.
 * Store مش بيحمّل المجموعات دي (مش من مجموعاته)، فبنجيبها مرة واحدة أول ما الشاشة تتفتح،
 * وبعد أي كتابة بنحدّث الذاكرة على طول. مفيش سحب دوري: تحميل عند الفتح + تحديث يدوي بس.
 */
public class Sup {

    public interface After { void done(boolean success, String error); }

    static final String[] COLLS = {"stores", "supplies", "storePays"};

    static final Map<String, List<Map<String, Object>>> D = new LinkedHashMap<>();

    public static volatile boolean loaded = false;
    public static volatile boolean loading = false;
    public static volatile String err = "";

    public static List<Map<String, Object>> get(String coll) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            return l == null ? new ArrayList<Map<String, Object>>() : new ArrayList<>(l);
        }
    }

    // ------------------------------------------------------------ تحميل

    public static void load(final Runnable after) {
        if (loaded || loading) { if (after != null) after.run(); return; }
        loading = true;
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    for (String c : COLLS) {
                        List<Map<String, Object>> l = Fb.listAll(c);
                        synchronized (D) { D.put(c, l); }
                    }
                    loaded = true;
                    err = "";
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                    err = error;
                }
                loading = false;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (after != null) after.run();
                    }
                });
            }
        });
    }

    public static void reload(final Runnable after) {
        loaded = false;
        load(after);
    }

    // ------------------------------------------------------------ كتابة

    static void applyLocal(String coll, String id, Map<String, Object> data, boolean replace) {
        synchronized (D) {
            List<Map<String, Object>> l = D.get(coll);
            if (l == null) { l = new ArrayList<>(); D.put(coll, l); }
            for (int i = 0; i < l.size(); i++) {
                if (id.equals(U.s(l.get(i), "id"))) {
                    if (replace) {
                        Map<String, Object> full = new LinkedHashMap<>(data);
                        full.put("id", id);
                        l.set(i, full);
                    } else {
                        l.get(i).putAll(data);
                    }
                    return;
                }
            }
            Map<String, Object> full = new LinkedHashMap<>(data);
            full.put("id", id);
            l.add(full);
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
                        if (fe == null) { applyLocal(coll, id, data, true); loaded = true; }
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
                        if (fe == null) applyLocal(coll, id, data, false);
                        if (after != null) after.done(fe == null, fe);
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ الاستورات

    public static List<Map<String, Object>> stores() {
        List<Map<String, Object>> l = get("stores");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return l;
    }

    public static Map<String, Object> store(String id) {
        for (Map<String, Object> s : get("stores")) {
            if (id != null && id.equals(U.s(s, "id"))) return s;
        }
        return null;
    }

    public static List<Map<String, Object>> paysOfStore(String storeId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : get("storePays")) {
            if (storeId != null && storeId.equals(U.s(p, "storeId"))) out.add(p);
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

    public static double storePaid(String storeId) {
        double s = 0;
        for (Map<String, Object> p : paysOfStore(storeId)) s += U.n(p, "amount");
        return U.round2(s);
    }

    public static double storeOpening(String storeId) {
        Map<String, Object> s = store(storeId);
        return U.round2(U.n(s, "opening"));
    }

    public static double storeLeft(String storeId) {
        return U.round2(storeOpening(storeId) - storePaid(storeId));
    }

    // ------------------------------------------------------------ النواقص

    public static List<Map<String, Object>> supplies() {
        List<Map<String, Object>> l = get("supplies");
        Collections.sort(l, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return U.s(a, "createdAt").compareTo(U.s(b, "createdAt"));
            }
        });
        return l;
    }

    public static List<Map<String, Object>> itemsOfStore(String storeId, boolean withoutArrived) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> it : supplies()) {
            if (storeId == null || !storeId.equals(U.s(it, "storeId"))) continue;
            if (withoutArrived && "arrived".equals(statusKey(it))) continue;
            out.add(it);
        }
        return out;
    }

    public static List<Map<String, Object>> pendingOfStore(String storeId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> it : supplies()) {
            if (storeId == null || !storeId.equals(U.s(it, "storeId"))) continue;
            if ("need".equals(statusKey(it))) out.add(it);
        }
        return out;
    }

    public static List<Map<String, Object>> allPending() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> it : supplies()) {
            if ("need".equals(statusKey(it))) out.add(it);
        }
        return out;
    }

    public static List<Map<String, Object>> ordered() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> it : supplies()) {
            if ("ordered".equals(statusKey(it))) out.add(it);
        }
        return out;
    }

    public static List<Map<String, Object>> arrived() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> it : supplies()) {
            if ("arrived".equals(statusKey(it))) out.add(it);
        }
        return out;
    }

    public static String statusKey(Map<String, Object> it) {
        String k = U.s(it, "status");
        if ("ordered".equals(k) || "arrived".equals(k)) return k;
        return "need";
    }

    public static String statusLabel(Map<String, Object> it) {
        String k = statusKey(it);
        if ("ordered".equals(k)) return "اتطلب";
        if ("arrived".equals(k)) return "وصل";
        return "مطلوب";
    }

    public static int statusColor(Map<String, Object> it) {
        String k = statusKey(it);
        if ("ordered".equals(k)) return 0xFFB45309;
        if ("arrived".equals(k)) return 0xFF15803D;
        return 0xFFD92D20;
    }

    // ------------------------------------------------------------ رسالة الطلب

    @SuppressWarnings("unchecked")
    public static String template() {
        Object st = Store.clinic == null ? null : Store.clinic.get("settings");
        if (st instanceof Map) {
            String t = U.s((Map<String, Object>) st, "supplyTemplate").trim();
            if (!t.isEmpty()) return t;
        }
        return "مساء الخير، عايز أطلب:\n{items}\nشكرًا";
    }

    public static String message(String storeId) {
        List<Map<String, Object>> items = pendingOfStore(storeId);
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> it = items.get(i);
            if (i > 0) lines.append("\n");
            lines.append("- ").append(U.s(it, "name")).append(" × ")
                    .append((int) Math.max(1, U.n(it, "qty")));
        }
        String t = template();
        if (t.contains("{items}")) return t.replace("{items}", lines.toString()).trim();
        return (t + "\n" + lines).trim();
    }
}
