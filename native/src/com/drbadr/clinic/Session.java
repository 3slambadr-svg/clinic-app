package com.drbadr.clinic;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Iterator;

/** الجلسة: توكن التجديد وبيانات الحساب محفوظة على الجهاز */
public class Session {

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("clinic", Context.MODE_PRIVATE);
    }

    public static void save(Context c) {
        SharedPreferences p = prefs(c);
        p.edit()
                .putString("refresh", Fb.refreshToken)
                .putString("uid", Fb.uid())
                .putString("email", Fb.email())
                .apply();
    }

    public static String refresh(Context c) { return prefs(c).getString("refresh", ""); }
    public static String email(Context c) { return prefs(c).getString("email", ""); }

    public static void clear(Context c) {
        prefs(c).edit().clear().apply();
    }

    /** يرجع true لو فيه جلسة محفوظة اتجددت بنجاح */
    public static boolean restore(Context c) {
        String r = refresh(c);
        if (r == null || r.isEmpty()) return false;
        try {
            Fb.restore(r);
            save(c);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static String permsJson(java.util.Map<String, Object> me) {
        try {
            JSONObject o = new JSONObject();
            Object p = me.get("perms");
            if (p instanceof java.util.Map) {
                @SuppressWarnings("unchecked") java.util.Map<String, Object> m = (java.util.Map<String, Object>) p;
                Iterator<String> it = m.keySet().iterator();
                while (it.hasNext()) {
                    String k = it.next();
                    if (Boolean.TRUE.equals(m.get(k))) o.put(k, true);
                }
            }
            return o.toString();
        } catch (Exception e) {
            return "{}";
        }
    }
}
