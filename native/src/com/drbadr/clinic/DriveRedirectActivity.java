package com.drbadr.clinic;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * الرجوع من متصفح جوجل بعد الموافقة: بياخد الـcode، يبدّله بتوكن، ويفتح التطبيق.
 * الشاشة دي شفافة ومالهاش واجهة — بتقفل نفسها على طول.
 */
public class DriveRedirectActivity extends Activity {

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent data = getIntent();
        String code = data == null || data.getData() == null ? null : data.getData().getQueryParameter("code");
        // مفيش كود (المستخدم لغى أو جوجل رجّعت خطأ): نقفل الشاشة على طول بدل ما تفضل معلّقة
        if (code == null || code.isEmpty()) { finish(); return; }
        // شبكة أمان: لو التبديل علّق لأي سبب، الشاشة تقفل نفسها
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(new Runnable() {
            @Override public void run() {
                if (!isFinishing()) finish();
            }
        }, 20000);
        DriveAuth.finish(this, data, new Runnable() {
            @Override public void run() {
                startActivity(new Intent(DriveRedirectActivity.this, MainActivity.class)
                        .putExtra("tab", MainActivity.T_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                finish();
            }
        });
    }
}
