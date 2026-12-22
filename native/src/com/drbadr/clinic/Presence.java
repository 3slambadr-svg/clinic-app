package com.drbadr.clinic;

import android.os.Handler;
import android.os.Looper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * نقطة الحضور — نفس فكرة الصفحة (firebase-sync.js: presenceBeat / startPresence):
 * مستند presence/{uid} في clinics/main2 فيه {uid, name, email, online, at}.
 * التطبيق بيكتبه مرة كل دقيقة وهو في المقدمة، ومرة online:false أول ما يروح ورا،
 * عشان شاشة «المستخدمين والصلاحيات» تعرف مين فاتح دلوقتي وآخر ظهور كان إمتى.
 *
 * <p>دقيقة/دقيقة ونص كفاية لعيادة فيها مساعدين، والكتابة مستند واحد صغير — مش refresh.
 */
final class Presence {

    private static final long BEAT_MS = 60_000L;

    private static Handler handler;
    private static Runnable beat;
    private static boolean running;

    private Presence() {
    }

    /** بداية المقدمة: نبضة على طول وبعدها كل دقيقة. */
    static void start() {
        if (running) return;
        String uid = Fb.uid();
        if (uid == null || uid.isEmpty()) return;
        running = true;
        handler = new Handler(Looper.getMainLooper());
        beat = new Runnable() {
            @Override
            public void run() {
                write(true);
                if (handler != null) handler.postDelayed(this, BEAT_MS);
            }
        };
        handler.post(beat);
    }

    /** التطبيق راح ورا: نبضة أخيرة بـ online:false وبنوقف العدّاد. */
    static void stop() {
        if (!running) return;
        running = false;
        if (handler != null && beat != null) handler.removeCallbacks(beat);
        handler = null;
        write(false);
    }

    private static void write(final boolean online) {
        final String uid = Fb.uid();
        if (uid == null || uid.isEmpty()) return;
        final String name = U.s(Store.me, "name");
        final String email = Fb.email() == null ? "" : Fb.email();
        Fb.run(new Runnable() {
            @Override
            public void run() {
                try {
                    Map<String, Object> d = new LinkedHashMap<String, Object>();
                    d.put("uid", uid);
                    d.put("name", name);
                    d.put("email", email);
                    d.put("online", Boolean.valueOf(online));
                    d.put("at", U.isoNow());
                    Fb.patch("presence", uid, d);
                } catch (Exception ignored) {
                    // النبضة مش حرجة: لو فشلت، اللي بعدها بتحاول تاني
                }
            }
        });
    }
}
