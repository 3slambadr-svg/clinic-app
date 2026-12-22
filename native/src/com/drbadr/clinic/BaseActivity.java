package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;

/**
 * كل الشاشات بتورث منها: بتخلي موارد الـXML (res/values-night) تتبع الوضع المحفوظ،
 * فالكروت والألوان المكتوبة في الليّاوتات بتتقلب مع الثيم زي الكود.
 */
public abstract class BaseActivity extends Activity {
    @Override protected void attachBaseContext(Context base) {
        boolean dark = base != null && base.getSharedPreferences("clinic", Context.MODE_PRIVATE)
                .getString("theme", "light").contains("dark");
        Configuration c = new Configuration(base.getResources().getConfiguration());
        c.uiMode = (c.uiMode & ~Configuration.UI_MODE_NIGHT_MASK)
                | (dark ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO);
        super.attachBaseContext(base.createConfigurationContext(c));
    }
}
