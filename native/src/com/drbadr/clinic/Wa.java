package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

/**
 * فتح واتساب برسالة جاهزة — نفس قاعدة تطبيق الويب:
 * كل حاجة على واتساب بزنس (com.whatsapp.w4b) ما عدا طلب المستلزمات، بيروح على الواتساب العادي.
 * لو التطبيق المطلوب مش متسطب، بنفتح الرابط العادي اللي بيفتح المتاح.
 */
public class Wa {

    static String digits(String phone) {
        StringBuilder sb = new StringBuilder();
        String p = phone == null ? "" : phone;
        for (int i = 0; i < p.length(); i++) {
            char ch = p.charAt(i);
            if (ch >= '0' && ch <= '9') sb.append(ch);
        }
        String d = sb.toString();
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("0")) d = "20" + d.substring(1);
        else if (d.length() == 10 && d.startsWith("1")) d = "20" + d;
        return d;
    }

    /** بيرجع true لو فتحنا واتساب */
    public static boolean open(Activity a, String phone, String text, boolean business) {
        if (a == null) return false;
        String d = digits(phone);
        if (d.isEmpty()) {
            U.toast(a, "مفيش رقم واتساب");
            return false;
        }
        String url = "https://wa.me/" + d
                + (text == null || text.isEmpty() ? "" : "?text=" + Uri.encode(text));
        Intent direct = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        direct.setPackage(business ? "com.whatsapp.w4b" : "com.whatsapp");
        try {
            a.startActivity(direct);
            return true;
        } catch (Exception ignored) { }
        try {
            a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            return true;
        } catch (Exception e2) {
            U.toast(a, "مفيش واتساب على الجهاز");
            return false;
        }
    }
}
