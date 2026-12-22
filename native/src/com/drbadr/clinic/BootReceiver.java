package com.drbadr.clinic;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * بعد ما الموبايل يتقفل ويتفتح، أو التطبيق يتحدّث، المراقبة بترجع لوحدها.
 *
 * <p>الخدمة START_STICKY، فالنظام بيرجّعها لو قتلها وهو شغال — لكن بعد ريستارت
 * مفيش حاجة بتشغّلها غير فتح التطبيق. الرسيڤر ده بيسدّ الحلقة: بيشتغل بس لو
 * المراقبة كانت شغالة قبل كده (EventWatch.on)، وبيسيب كل حاجة زي ما هي لو
 * المستخدم قفلها بنفسه.
 */
public class BootReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context c, Intent intent) {
        if (c == null) return;
        String action = intent == null ? "" : String.valueOf(intent.getAction());
        boolean wake = Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || "com.htc.intent.action.QUICKBOOT_POWERON".equals(action);
        if (!wake) return;
        if (!EventWatch.on(c)) return;   // المستخدم مش مشغّل المراقبة — منقربهاش
        try {
            EventWatch.start(c);
        } catch (Exception ignore) {
            // نظام منع تشغيل خدمة من الخلفية في اللحظة دي — التطبيق هيرجّعها أول ما يتفتح
        }
    }
}
