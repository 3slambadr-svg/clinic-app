package com.drbadr.clinic;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * متابعة الحجوزات والدفعات الجديدة لحظة بلحظة.
 *
 * الفكرة: الصفحة بتنبّه على الحجز الجديد والدفعة الجديدة، والتطبيق كان بيبعت
 * تنبيهات المديونيات والمستلزمات بس (منبّه يومي الساعة ٩). هنا بنسأل السحابة
 * عن أي مستند createdAt بتاعه أحدث من آخر مرة شفنا فيها، وأول ما نلاقي واحد
 * بنطلع إشعار على طول بنفس كلام الصفحة، وبنحفظه عشان يظهر في قايمة الجرس.
 */
public final class EventWatch {

    static final String PREFS = "clinic_watch";
    static final String K_LAST = "lastSeen";
    static final String K_LIST = "events";
    static final String K_ON = "on";
    static final int MAX_EVENTS = 50;

    private EventWatch() { }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** تشغيل المراقبة — بتتنادى من الشاشة الرئيسية ومن بعد تسجيل الدخول. */
    public static void start(Context c) {
        if (c == null) return;
        try {
            prefs(c).edit().putBoolean(K_ON, true).apply();
            Intent i = new Intent(c, WatchService.class);
            if (android.os.Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Exception ignore) { }
    }

    public static void stop(Context c) {
        if (c == null) return;
        prefs(c).edit().putBoolean(K_ON, false).apply();
        try { c.stopService(new Intent(c, WatchService.class)); } catch (Exception ignore) { }
    }

    public static boolean on(Context c) {
        return c != null && prefs(c).getBoolean(K_ON, false);
    }

    /** وقت آخر حدث شفناه (مللي). أول مرة = دلوقتي، عشان ما ينفجرش إشعارات قديمة. */
    static long lastSeen(Context c) {
        long v = prefs(c).getLong(K_LAST, 0L);
        if (v <= 0L) {
            v = System.currentTimeMillis();
            prefs(c).edit().putLong(K_LAST, v).apply();
        }
        return v;
    }

    static void setLastSeen(Context c, long ms) {
        prefs(c).edit().putLong(K_LAST, ms).apply();
    }

    /** حدث واحد اتحفظ للجرس. */
    static final class Event {
        final String title, body, patientId;
        final long at;
        /** زي الصفحة: كل إشعار ليه مقروء/غير مقروء، والجرس بيعد غير المقروء بس. */
        boolean read;

        Event(String title, String body, String patientId, long at) {
            this.title = title == null ? "" : title;
            this.body = body == null ? "" : body;
            this.patientId = patientId == null ? "" : patientId;
            this.at = at;
        }
    }

    static synchronized void add(Context c, Event e) {
        if (c == null || e == null) return;
        List<Event> all = recent(c);
        all.add(0, e);
        while (all.size() > MAX_EVENTS) all.remove(all.size() - 1);
        JSONArray arr = new JSONArray();
        for (Event x : all) {
            try {
                JSONObject o = new JSONObject();
                o.put("t", x.title);
                o.put("b", x.body);
                o.put("p", x.patientId);
                o.put("at", x.at);
                o.put("r", x.read);
                arr.put(o);
            } catch (Exception ignore) { }
        }
        prefs(c).edit().putString(K_LIST, arr.toString()).apply();
    }

    static synchronized List<Event> recent(Context c) {
        List<Event> out = new ArrayList<Event>();
        if (c == null) return out;
        String raw = prefs(c).getString(K_LIST, "");
        if (raw == null || raw.isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                Event ev = new Event(o.optString("t"), o.optString("b"), o.optString("p"), o.optLong("at"));
                ev.read = o.optBoolean("r", false);
                out.add(ev);
            }
        } catch (Exception ignore) { }
        return out;
    }

    static synchronized void clear(Context c) {
        if (c != null) prefs(c).edit().putString(K_LIST, "").apply();
    }

    /** رقم الجرس = عدد الإشعارات اللي لسه ما اتقريتش (زي الصفحة، مش كل القايمة). */
    static int count(Context c) {
        int n = 0;
        for (Event e : recent(c)) if (!e.read) n++;
        return n;
    }

    /** «علّم الكل مقروء». */
    static synchronized void markAllRead(Context c) {
        if (c == null) return;
        List<Event> all = recent(c);
        boolean changed = false;
        for (Event e : all) { if (!e.read) { e.read = true; changed = true; } }
        if (!changed) return;
        JSONArray arr = new JSONArray();
        for (Event x : all) {
            try {
                JSONObject o = new JSONObject();
                o.put("t", x.title);
                o.put("b", x.body);
                o.put("p", x.patientId);
                o.put("at", x.at);
                o.put("r", x.read);
                arr.put(o);
            } catch (Exception ignore) { }
        }
        prefs(c).edit().putString(K_LIST, arr.toString()).apply();
    }

    static synchronized void markRead(Context c, long at) {
        if (c == null) return;
        List<Event> all = recent(c);
        for (Event e : all) if (e.at == at) e.read = true;
        JSONArray arr = new JSONArray();
        for (Event x : all) {
            try {
                JSONObject o = new JSONObject();
                o.put("t", x.title);
                o.put("b", x.body);
                o.put("p", x.patientId);
                o.put("at", x.at);
                o.put("r", x.read);
                arr.put(o);
            } catch (Exception ignore) { }
        }
        prefs(c).edit().putString(K_LIST, arr.toString()).apply();
    }

    /**
     * بيبص على الحجوزات والدفعات اللي createdAt بتاعها بعد آخر مرة، وبيرجّع الجديد.
     * بيتنادى من الخدمة كل دقيقة، ومن الشاشة الرئيسية أول ما تفتح.
     */
    interface Source {
        List<java.util.Map<String, Object>> list(String coll) throws Exception;
    }

    static List<Event> poll(final Context c) {
        final long since = lastSeen(c);
        // بنسأل على الأحدث من آخر مرة بس — مش بنقرا المجموعة كلها كل تكت
        final String sinceIso = U.isoFromMillis(since <= 0 ? System.currentTimeMillis() - 24L * 60L * 60L * 1000L : since);
        return pollWith(c, new Source() {
            @Override public List<java.util.Map<String, Object>> list(String coll) throws Exception {
                List<java.util.Map<String, Object>> rows = Fb.querySince(coll, sinceIso, 100);
                if (rows == null) rows = new ArrayList<java.util.Map<String, Object>>();
                // لو createdAt مكتوب كطابع زمني (زي الصفحة) مش نص، الفلتر النصي ما بيلقطوش —
                // فبنجيب أحدث ٢٠ كمان ونفلترهم في الكود
                try {
                    for (java.util.Map<String, Object> r : Fb.listRecent(coll, 20)) {
                        if (!rows.contains(r)) rows.add(r);
                    }
                } catch (Exception ignore) { }
                return rows;
            }
        });
    }

    /**
     * نفس المنطق لكن بمصدر بيانات بره — عشان ينفع نتأكد منه بالاختبار من غير شبكة.
     * ملاحظة مقصودة: مفيش أي كتم للحجز أو الدفعة اللي اتسجلت من نفس الجهاز؛
     * إسلام عايز يشوفها وهي بتوصل زي أي حاجة تانية.
     */
    static List<Event> pollWith(Context c, Source src) {
        List<Event> fresh = new ArrayList<Event>();
        if (c == null || src == null) return fresh;
        long since = lastSeen(c);
        long newest = since;

        try {
            for (java.util.Map<String, Object> b : src.list("bookings")) {
                long at = U.isoMillis(U.s(b, "createdAt"));
                if (at <= since || at <= 0) continue;
                String by = U.s(b, "by");
                String pid = U.s(b, "patientId");
                String who = U.s(b, "patientName");
                if (who.isEmpty()) who = Store.patientName(pid);
                String when = U.s(b, "date");
                String time = U.s(b, "time");
                String svc = U.s(b, "serviceName");
                StringBuilder body = new StringBuilder();
                if (!when.isEmpty()) {
                    body.append(when.matches("\\d{4}-\\d{2}-\\d{2}") ? U.dmy(when) : when);
                }
                if (!time.isEmpty()) body.append(body.length() > 0 ? " · " : "").append(time);
                if (!svc.isEmpty()) body.append(body.length() > 0 ? " · " : "").append(svc);
                if (!by.isEmpty()) body.append(body.length() > 0 ? " · " : "").append("سجّله ").append(by);
                fresh.add(new Event("حجز جديد · " + who, body.toString(), pid, at));
                if (at > newest) newest = at;
            }
        } catch (Exception ignore) { }

        try {
            for (java.util.Map<String, Object> p : src.list("payments")) {
                long at = U.isoMillis(U.s(p, "createdAt"));
                if (at <= since || at <= 0) continue;
                String pid = U.s(p, "patientId");
                double amount = U.n(p, "amount");
                String method = U.s(p, "method");
                String by = U.s(p, "by");
                StringBuilder body = new StringBuilder(U.money(amount));
                if (!method.isEmpty()) body.append(" · ").append(method);
                if (!by.isEmpty()) body.append(" · سجّلها ").append(by);
                fresh.add(new Event("دفعة جديدة · " + Store.patientName(pid), body.toString(), pid, at));
                if (at > newest) newest = at;
            }
        } catch (Exception ignore) { }

        if (!fresh.isEmpty()) {
            // الأقدم الأول عشان القايمة تطلع من الجديد للقديم في الآخر
            java.util.Collections.sort(fresh, new java.util.Comparator<Event>() {
                @Override public int compare(Event a, Event b) { return Long.compare(a.at, b.at); }
            });
            for (Event e : fresh) add(c, e);
            setLastSeen(c, newest);
        }
        return fresh;
    }
}
