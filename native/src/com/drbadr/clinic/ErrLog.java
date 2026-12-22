package com.drbadr.clinic;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/**
 * سجل الأخطاء على الجهاز — نفس فكرة readErrLog في الصفحة: آخر ٢٠ حاجة فشلت،
 * بتتقرا في كارت «سجل الأخطاء» في الإعدادات. بنسجّل من Fb.errMsg، يعني أي مسار
 * بيحوّل خطأ لرسالة عربية بيسيب سطر هنا كمان.
 */
public final class ErrLog {

    private static final String PREF = "clinic_errors";
    private static final String KEY = "rows";
    private static final int MAX = 20;
    private static Context app;

    private ErrLog() { }

    static void init(Context c) {
        if (c != null) app = c.getApplicationContext();
    }

    private static SharedPreferences prefs() {
        return app == null ? null : app.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    /** سطر واحد بصيغة: at|kind|text — مفيش JSON عشان يفضل خفيف. */
    static synchronized void add(String kind, String text) {
        SharedPreferences p = prefs();
        if (p == null) return;
        String clean = text == null ? "" : text.replace("|", "/").replace("\n", " ").trim();
        if (clean.length() == 0) return;
        if (clean.length() > 200) clean = clean.substring(0, 200);
        String row = System.currentTimeMillis() + "|" + (kind == null ? "" : kind) + "|" + clean;
        String old = p.getString(KEY, "");
        List<String> rows = new ArrayList<String>();
        rows.add(row);
        if (old.length() > 0) {
            for (String r : old.split("\n")) {
                if (r.trim().length() == 0) continue;
                if (r.equals(row)) continue;
                rows.add(r);
                if (rows.size() >= MAX) break;
            }
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(rows.get(i));
        }
        p.edit().putString(KEY, sb.toString()).apply();
    }

    static synchronized List<SettingsPage.AppError> list() {
        List<SettingsPage.AppError> out = new ArrayList<SettingsPage.AppError>();
        SharedPreferences p = prefs();
        if (p == null) return out;
        String all = p.getString(KEY, "");
        if (all.length() == 0) return out;
        for (String r : all.split("\n")) {
            if (r.trim().length() == 0) continue;
            String[] parts = r.split("\\|", 3);
            if (parts.length < 3) continue;
            long at = 0L;
            try { at = Long.parseLong(parts[0]); } catch (Exception ignore) { }
            out.add(new SettingsPage.AppError(at, parts[1], parts[2]));
        }
        return out;
    }

    static synchronized int count() {
        return list().size();
    }

    static synchronized void clear() {
        SharedPreferences p = prefs();
        if (p != null) p.edit().remove(KEY).apply();
    }
}
