package com.drbadr.clinic;

import android.app.Activity;
import android.view.View;

/**
 * تاب «الإعدادات» بشكل صفحة الويب (SettingsPage) موصول بالمخزن.
 * نفس ملف الصفحة المصحح من المراجعة، وبياخد البيانات والأفعال من SettingsStoreData.
 */
public class SettingsRoute extends Tab {

    private final Activity a;
    private View root;
    private SettingsStoreData bridge;

    public SettingsRoute(MainActivity host) {
        super(host);
        a = host;
    }

    private SettingsStoreData bridge() {
        if (bridge == null) bridge = new SettingsStoreData(a);
        return bridge;
    }

    @Override
    public View build() {
        if (root != null) return root;
        // قايمة الموظفين للمدير بس — كل حساب كان بينزّل أسماء وإيميلات وصلاحيات زمايله
        if (Store.isAdmin()) Store.loadUsers(null);
        // الأدوية بتيجي من كاش تاني — لو لسه ما وصلتش بنطلبها، والكارت بيتعاد بناه لما توصل
        if (!RxRepo.loaded() && !RxRepo.loading) {
            RxRepo.load(false, new Runnable() {
                @Override public void run() { Store.fire(); }
            });
        }
        root = U.scroll(a, SettingsPage.build(a, bridge(), bridge()));
        return root;
    }

    @Override
    public void update() {
        View fresh = U.scroll(a, SettingsPage.build(a, bridge(), bridge()));
        root = fresh;
        host.showTabContent(fresh);
    }
}
