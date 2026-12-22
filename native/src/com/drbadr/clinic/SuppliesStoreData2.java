package com.drbadr.clinic;

/*
 * SuppliesStoreData.java — الجسر بين فايرستور وشاشة «مستلزمات العيادة».
 *
 * Implements SuppliesPage.Data. الشاشة نفسها متلمسش.
 *
 * Wiring:
 *     new SuppliesTab(new SuppliesStoreData(context), actions).build(ctx)
 *   أو لو النداء القديم من غير Context:
 *     SuppliesStoreData.init(context);                  // مرة واحدة في Application/Activity
 *     new SuppliesTab(new SuppliesStoreData(), actions).build(ctx)
 *
 * ملاحظة بناء: الملف ده في package com.drbadr.clinic، فـ SuppliesTab لازم يبقى في نفس
 * الـ package (سطر package com.drbadr.clinic; فوقه). النسخة اللي اتسلّمت من SuppliesTab
 * مافيهاش سطر package، فالاتنين مش بيتراكبوا غير لما السطر يتضاف.
 *
 * ---------------------------------------------------------------------------------------
 * FIELD NAMES — taken from his live page's own code (app.js), not guessed:
 *   stores    : id, name, phone, opening, seeded, createdAt
 *   supplies  : id, name, qty, storeId, note, status (need|ordered|arrived), orderedAt,
 *               arrivedAt, createdAt
 *   storePays : id, storeId, amount, date, note, createdAt, expenseId
 *
 * storePays IS written by the page. addStorePay() in app.js does three things at once:
 *   1. addRec('storePays', {storeId, amount, date, note, createdAt})
 *   2. addRec('expenses',  {category:'خامات ومستلزمات', amount, date,
 *                           note:'دفعة لاستور '+name, supplyPayId: <the storePays id>})
 *   3. patchRec('storePays', <id>, {expenseId: <the expense id>})
 * So «دفعت» for a store = sum of its storePays.amount, and «يتبقى» = opening − that.
 *
 * ---------------------------------------------------------------------------------------
 * التصحيح في النسخة دي: orderTemplate()
 *
 * النسخة اللي قبل كده (8383b550) كانت بترجّع null دايمًا، يعني نص رسالة الطلب اللي
 * الدكتور كتبه في «إعدادات المستلزمات» عمره ما كان بيوصل للتطبيق، وكل طلب كان بيطلع
 * بالنص الافتراضي «مساء الخير، عايز أطلب: … شكرًا».
 *
 * نص الرسالة في الصفحة عايش في db.settings.supplyTemplate، وdb.settings إعداد محلي على
 * الجهاز: saveDB() بيكتب localStorage، ومستند العيادة في firebase-sync.js بيقرا
 * name/subtitle/address/phone/hours/expenseCats/overdueDays وبس — مفيش settings جواه.
 * فالمكان الصح للنص في التطبيق هو SharedPreferences، مش حقل جديد في مستند العيادة.
 *
 * شاشة «إعدادات المستلزمات» لازم تكتب في نفس المفتاح بـ saveOrderTemplate(context, text)
 * عشان النص يتنضّف ويتحفظ زي FORMS.supplySettings في الصفحة (trim، والفاضي = الافتراضي).
 */

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class SuppliesStoreData2 implements SuppliesPage.Data {

    /** نفس اسم الحقل في db.settings.supplyTemplate بالصفحة. */
    public static final String PREF_TEMPLATE = "supplyTemplate";
    /** ملف الإعدادات المحلي؛ شاشة الإعدادات تكتب فيه بنفس الاسم. */
    public static final String PREFS = "clinic_prefs";

    private static Context appContext;
    private final Context ctx;

    public SuppliesStoreData2(Context context) {
        this.ctx = context == null ? null : context.getApplicationContext();
    }

    /** للنداء القديم من غير Context؛ لازم init(context) قبل أول رسم. */
    public SuppliesStoreData2() {
        this(appContext);
    }

    public static void init(Context context) {
        appContext = context == null ? null : context.getApplicationContext();
    }

    /** Collection names exactly as the page writes them. */
    private static final String C_STORES = "stores";
    private static final String C_SUPPLIES = "supplies";
    private static final String C_STORE_PAYS = "storePays";

    /* ================================================================ stores */

    @Override
    public List<SuppliesPage.Store> stores() {
        List<SuppliesPage.Store> out = new ArrayList<SuppliesPage.Store>();
        List<Map<String, Object>> rows = Store.get(C_STORES);
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> m : rows) {
            if (m == null) {
                continue;
            }
            out.add(new SuppliesPage.Store(
                    str(m, "id"),
                    str(m, "name"),
                    str(m, "phone"),
                    U.n(m, "opening")));
        }
        return out;
    }

    /* ============================================================== supplies */

    @Override
    public List<SuppliesPage.SupplyItem> supplies() {
        List<SuppliesPage.SupplyItem> out = new ArrayList<SuppliesPage.SupplyItem>();
        List<Map<String, Object>> rows = Store.get(C_SUPPLIES);
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> m : rows) {
            if (m == null) {
                continue;
            }
            int qty = (int) Math.round(U.n(m, "qty"));
            if (qty <= 0) {
                qty = 1;                      // the page reads it as Number(s.qty) || 1
            }
            String status = str(m, "status");
            if (status.length() == 0) {
                status = SuppliesPage.ST_NEED; // the page: (it.status || 'need')
            }
            String orderedAt = str(m, "orderedAt");
            out.add(new SuppliesPage.SupplyItem(
                    str(m, "id"),
                    str(m, "name"),
                    qty,
                    str(m, "storeId"),
                    str(m, "note"),
                    status,
                    orderedAt.length() == 0 ? null : orderedAt));
        }
        return out;
    }

    /* ============================================================ store pays */

    @Override
    public List<SuppliesPage.StorePayment> storePays(String storeId) {
        List<SuppliesPage.StorePayment> out = new ArrayList<SuppliesPage.StorePayment>();
        if (storeId == null) {
            return out;
        }
        List<Map<String, Object>> rows = Store.get(C_STORE_PAYS);
        if (rows == null) {
            return out;
        }
        for (Map<String, Object> m : rows) {
            if (m == null || !storeId.equals(str(m, "storeId"))) {
                continue;
            }
            out.add(new SuppliesPage.StorePayment(
                    str(m, "id"),
                    storeId,
                    U.n(m, "amount"),
                    str(m, "date"),
                    str(m, "note")));
        }
        return out;
    }

    /* ========================================================= order message */

    /**
     * db.settings.supplyTemplate: النص المخصص، أو null لو فاضي
     * (null = الشاشة تستخدم SuppliesPage.DEFAULT_ORDER_TEMPLATE، زي supplyTemplate()
     * في الصفحة اللي بترجّع الافتراضي لما النص فاضي).
     */
    @Override
    public String orderTemplate() {
        Context c = ctx == null ? appContext : ctx;
        if (c == null) {
            return null;
        }
        String t = prefs(c).getString(PREF_TEMPLATE, "");
        if (t == null || t.trim().length() == 0) {
            return null;
        }
        return t;
    }

    /** FORMS.supplySettings: بيتحفظ trimmed، والفاضي بيرجّع الافتراضي في الشاشة. */
    public static void saveOrderTemplate(Context context, String text) {
        Context c = context == null ? appContext : (context.getApplicationContext() == null
                ? context : context.getApplicationContext());
        if (c == null) {
            return;
        }
        prefs(c).edit().putString(PREF_TEMPLATE, text == null ? "" : text.trim()).apply();
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /* ================================================================ helper */

    private static String str(Map<String, Object> m, String key) {
        String s = U.s(m, key);
        return s == null ? "" : s;
    }
}
