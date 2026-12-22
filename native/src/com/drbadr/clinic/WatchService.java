package com.drbadr.clinic;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.List;

/**
 * خدمة في المقدمة بتسأل السحابة كل دقيقة: فيه حجز جديد ولا دفعة جديدة؟
 * أول ما تلاقي، بتطلع إشعار على طول بنفس كلام الصفحة. الإشعار الدايم بتاع
 * الخدمة بيقول بصراحة إن التطبيق بيراقب الحجوزات والدفعات — مش بيستخبى.
 */
public class WatchService extends Service {

    static final int NOTIF_ID = 8801;
    static final String CHANNEL_WATCH = "clinic-watch";
    // إسلام طلب دقيقة، مرتين. الرقم ده مقاس مش تقدير (22/12/2026 — 392 مستند في قاعدته):
    // التكت كان ≈ ٤٤ قراءة، و٤٠ منها كانت listRecent(20) × مجموعتين. الفولباك ده مكانش
    // بيلقط حاجة أصلًا (كل createdAt عنده ISO و querySince بتفلتره)، فبقى listRecent(3).
    //   التكت دلوقتي ≈ ٤ قراءات.
    //   دقيقة = 1,440 تكت/يوم ≈ 5,760 قراءة/يوم، والحد المجاني 50,000 قراءة/يوم
    //   (Firestore Spark، بيتصفّر 12 بالليل بتوقيت المحيط الهادي = 10 الصبح عندنا) — يعني
    //   فيه مساحة كبيرة، والدقيقة مش هتخلص الكوتة.
    static final long INTERVAL_MS = 60L * 1000L;

    private Handler handler;
    private Runnable tick;
    private volatile boolean running;

    @Override public void onCreate() {
        super.onCreate();
        handler = new Handler(Looper.getMainLooper());
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!running) {
            running = true;
            startForeground(NOTIF_ID, foreground());
            tick = new Runnable() {
                @Override public void run() {
                    check();
                    if (running) handler.postDelayed(this, INTERVAL_MS);
                }
            };
            handler.post(tick);
        }
        return START_STICKY;
    }

    private Notification foreground() {
        NotificationsTab.Alerts.ensureChannel(this);
        android.app.NotificationManager nm =
                (android.app.NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (android.os.Build.VERSION.SDK_INT >= 26) {
            android.app.NotificationChannel ch = new android.app.NotificationChannel(
                    CHANNEL_WATCH, "مراقبة الحجوزات والدفعات",
                    android.app.NotificationManager.IMPORTANCE_MIN);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        // لو البصمة مفعّلة، الإشعار يفتح شاشة الدخول اللي فيها البوّابة — مش التطبيق على طول
        Intent open = new Intent(this, SecureStore.enabled(this) ? LoginActivity.class : MainActivity.class);
        int flags = android.os.Build.VERSION.SDK_INT >= 23
                ? PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
                : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
        Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL_WATCH)
                : new Notification.Builder(this);
        b.setContentTitle("العيادة بتراقب الحجوزات والدفعات")
                .setContentText("هيوصلك تنبيه أول ما يجي حجز أو دفعة")
                .setSmallIcon(NotificationsTab.Alerts.smallIconFor())
                .setOngoing(true)
                .setContentIntent(pi);
        return b.build();
    }

    private void check() {
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    if (!Session.restore(WatchService.this)) return;
                    final List<EventWatch.Event> fresh = EventWatch.poll(WatchService.this);
                    if (fresh.isEmpty()) return;
                    for (EventWatch.Event e : fresh) {
                        NotificationsTab.Alerts.postEvent(WatchService.this, e.title, e.body, e.patientId);
                    }
                } catch (Exception ignore) { }
            }
        }).start();
    }

    @Override public void onDestroy() {
        running = false;
        if (handler != null && tick != null) handler.removeCallbacks(tick);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
