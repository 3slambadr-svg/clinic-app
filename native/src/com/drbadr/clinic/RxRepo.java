package com.drbadr.clinic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * الروشتات والأدوية.
 *
 * Store ما بتحمّلش المجموعتين دول (حدود فايربيز المجانية)، فبنجيبهم هنا مرة واحدة لما التاب يتفتح
 * وبعد كده بنحدّث الكاش على طول بعد أي كتابة — مفيش أي سحب دوري.
 * القراءة والكتابة على نفس مسار تطبيق الويب: clinics/main2/prescriptions و clinics/main2/drugs.
 */
public class RxRepo {

    static final List<Map<String, Object>> RX = new ArrayList<>();
    static final List<Map<String, Object>> DRUGS = new ArrayList<>();

    static volatile boolean loading = false;
    static volatile boolean loaded = false;
    static volatile String err = "";
    static volatile long lastTry = 0;

    public interface After { void done(boolean ok, String error); }

    public static boolean loaded() { return loaded; }
    public static String error() { return err; }

    /**
     * الكاش بتاع الروشتات والأدوية بيتكتب كمان في Store.D — عشان أي شاشة أو محوّل بيقرا
     * Store.get("prescriptions") / Store.get("drugs") يشوف نفس البيانات، مش كاش تاني فاضي.
     */
    static void publish() {
        List<Map<String, Object>> rx;
        List<Map<String, Object>> dr;
        synchronized (RX) { rx = new ArrayList<>(RX); }
        synchronized (DRUGS) { dr = new ArrayList<>(DRUGS); }
        synchronized (Store.D) {
            Store.D.put("prescriptions", rx);
            Store.D.put("drugs", dr);
        }
    }

    // ------------------------------------------------------------------ تحميل

    public static void load(final boolean force, final Runnable done) {
        if (loading) { if (done != null) done.run(); return; }
        if (loaded && !force) { if (done != null) done.run(); return; }
        // ما نلفّش على السحابة في حلقة لو النت قطع: محاولة كل 10 ثواني بالكتير
        if (!force && System.currentTimeMillis() - lastTry < 10000L) { if (done != null) done.run(); return; }

        loading = true;
        lastTry = System.currentTimeMillis();
        Fb.run(new Runnable() {
            @Override public void run() {
                String e = null;
                try {
                    List<Map<String, Object>> rx = Fb.listAll("prescriptions");
                    List<Map<String, Object>> dr = Fb.listAll("drugs");
                    synchronized (RX) { RX.clear(); RX.addAll(rx); }
                    synchronized (DRUGS) { DRUGS.clear(); DRUGS.addAll(dr); }
                    publish();
                    loaded = true;
                    err = "";
                } catch (Exception ex) {
                    e = Fb.errMsg(ex);
                    err = e;
                }
                loading = false;
                final String fe = e;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() { if (done != null) done.run(); }
                });
            }
        });
    }

    /** لو التطبيق عمل تحديث كامل من التوب بار، الروشتات تتجدد معاه (قراءة واحدة زيادة) */
    public static void reloadIfStale(final Runnable done) {
        load(!loaded, done);
    }

    // ------------------------------------------------------------------ قراءة

    public static List<Map<String, Object>> all() {
        List<Map<String, Object>> out;
        synchronized (RX) { out = new ArrayList<>(RX); }
        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(b, "createdAt").compareTo(U.s(a, "createdAt"));
            }
        });
        return out;
    }

    public static List<Map<String, Object>> of(String patientId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : all()) {
            if (patientId != null && patientId.equals(U.s(r, "patientId"))) out.add(r);
        }
        return out;
    }

    public static Map<String, Object> find(String id) {
        if (id == null) return null;
        synchronized (RX) {
            for (Map<String, Object> r : RX) {
                if (id.equals(U.s(r, "id"))) return r;
            }
        }
        return null;
    }

    public static List<String> drugNames() {
        List<String> out = new ArrayList<>();
        synchronized (DRUGS) {
            for (Map<String, Object> d : DRUGS) {
                String n = U.s(d, "name").trim();
                if (!n.isEmpty()) out.add(n);
            }
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static String drugDose(String name) {
        if (name == null) return "";
        String t = name.trim();
        synchronized (DRUGS) {
            for (Map<String, Object> d : DRUGS) {
                if (t.equalsIgnoreCase(U.s(d, "name").trim())) return U.s(d, "dose");
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ كتابة

    /**
     * حفظ روشتة — نفس شكل مستند الويب بالحرف.
     * id جديد = إنشاء (بيتكتب بالمعرّف اللي اتبعت)، وid موجود في الكاش = تعديل.
     */
    public static void save(final String id, Map<String, Object> rec, final After after) {
        if (id == null || id.isEmpty()) {
            if (after != null) after.done(false, "معرّف الروشتة ناقص");
            return;
        }
        if (find(id) == null) {
            final Map<String, Object> data = new LinkedHashMap<>(rec);
            data.put("createdAt", U.isoNow());
            Store.create("prescriptions", id, data, new Store.After() {
                @Override public void done(boolean ok, String error) {
                    if (ok) {
                        Map<String, Object> local = new LinkedHashMap<>(data);
                        local.put("id", id);
                        synchronized (RX) { RX.add(local); }
                        publish();
                        loaded = true;
                    }
                    if (after != null) after.done(ok, error);
                }
            });
        } else {
            Store.patch("prescriptions", id, rec, new Store.After() {
                @Override public void done(boolean ok, String error) {
                    if (ok) {
                        synchronized (RX) {
                            for (Map<String, Object> r : RX) {
                                if (id.equals(U.s(r, "id"))) { r.putAll(rec); break; }
                            }
                        }
                    }
                    if (after != null) after.done(ok, error);
                }
            });
        }
    }

    public static void remove(final String id, final After after) {
        Fb.run(new Runnable() {
            @Override public void run() {
                String e = null;
                try {
                    Fb.delete("prescriptions", id);
                } catch (Exception ex) {
                    e = Fb.errMsg(ex);
                }
                final String fe = e;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe == null) {
                            synchronized (RX) {
                                for (int i = 0; i < RX.size(); i++) {
                                    if (id.equals(U.s(RX.get(i), "id"))) { RX.remove(i); break; }
                                }
                            }
                            publish();
                        }
                        if (after != null) after.done(fe == null, fe);
                    }
                });
            }
        });
    }

    /** أدوية جديدة بتتكتب في القايمة السريعة — نفس اللي تطبيق الويب بيعمله وقت الكتابة */
    public static void rememberDrugs(List<Map<String, Object>> items) {
        for (final Map<String, Object> it : items) {
            final String nm = U.s(it, "name").trim();
            if (nm.isEmpty()) continue;
            boolean known = false;
            synchronized (DRUGS) {
                for (Map<String, Object> d : DRUGS) {
                    if (nm.equalsIgnoreCase(U.s(d, "name").trim())) { known = true; break; }
                }
            }
            if (known) continue;

            final String id = U.newId("dr");
            final Map<String, Object> data = new LinkedHashMap<>();
            data.put("name", nm);
            data.put("dose", U.s(it, "dose").trim());
            synchronized (DRUGS) {
                Map<String, Object> local = new LinkedHashMap<>(data);
                local.put("id", id);
                DRUGS.add(local);
                publish();
            }
            Fb.run(new Runnable() {
                @Override public void run() {
                    try { Fb.create("drugs", id, data); } catch (Exception ignored) { }
                }
            });
        }
    }
}
