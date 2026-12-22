package com.drbadr.clinic;

/*
 * SuppliesPage.java، شاشة «مستلزمات العيادة» (#/supplies) للتطبيق الأندرويد النيتف.
 *
 * المصدر الوحيد لكل شكل ولون وحجم وأيقونة: صفحته الحقيقية
 *   https://3slambadr-svg.github.io/clinic-app/
 * مقروءة من styles.css و app.js (viewSupplies ودوال supply و store) ومن معاينة
 * حية 22/12/2026. الترتيب من فوق لتحت زي الصفحة بالحرف، ومافيش عنصر مضاف ولا ملغي.
 * كل رقم هنا منقول حرفيًا من styles.css، وكل أيقونة من نفس مسار الـ SVG اللي في app.js.
 *
 * ── الاستخدام ───────────────────────────────────────────────────────────────
 *   SuppliesTab tab = new SuppliesPage(data, actions);
 *   View screen = tab.build(context);          // ScrollView بحشو .view بتاع الموبايل
 *   View inner  = tab.buildContent(context);   // نفس المحتوى بدون ScrollView،
 *                                              // لو الـ shell بتاعك بيعمل الـ scroll والحشو
 *
 * ── اللي يتستبدل بنداءات Skin ───────────────────────────────────────────────
 *  الدوال اللي تحت علامة SKIN HOOKS (تحت خالص) هي نفسها اللي في Skin:
 *    dp(v)                 → Skin.dp(v)
 *    bg(fill,stroke,r)     → Skin.bg(...)                  (خلفية + حدود + نصف قطر)
 *    card(ctx)             → Skin.card(ctx)                (--surface + --line + 16 + ظل)
 *    text(ctx,…)           → Skin.text(ctx,…)              (خط Cairo 400/600/700/800)
 *    button(ctx,kind,…)    → Skin.btn(ctx, kind, label, icon)
 *    iconButton(ctx,path)  → Skin.iconBtn(ctx, path, sizeDp)
 *    pill(ctx,label,kind)  → Skin.pill(ctx, label, kind)
 *    IconView              → Skin.icon(ctx, path, filled, color, sizeDp)
 *  الألوان الفاتحة في Palette (من :root في styles.css)؛ الوضع الليلي ملك Skin
 *  (توكِنز [data-theme="dark"] في نفس الملف)، مش مكرر هنا.
 *
 * ── ملاحظات مطابقة ─────────────────────────────────────────────────────────
 *  • الصفحة على الموبايل: .page-head h1 = 1.1rem = 17.6sp، مش 20px بتاع الديسكتوب.
 *  • كل الأرقام العربية بأرقام لاتينية زي الصفحة (toLocaleString('en-US')).
 *  • «بكره» و«النهارده» بإملاء الصفحة نفسه، والتواريخ dd/mm/yyyy.
 *  • عناوين الاستورات والأصناف وأرقام التليفونات جاية من البيانات، مفيش ولا قيمة ثابتة.
 *
 * ── تصحيحات النسخة دي ──────────────────────────────────────────────────────
 *  1) واتساب الطلب بقى intent:// بنفس شكل الصفحة (scheme whatsapp + package com.whatsapp)،
 *     بدل https://wa.me مع setPackage — الأخير كان بيقع على المتصفح في إصدارات واتساب
 *     اللي مش مسجلة host wa.me، فيطلع بره التطبيق بدل ما يفتح المحادثة.
 *  2) كل أزرار الأيقونات بقى لها contentDescription بنفس title الصفحة
 *     (إعدادات القسم / تعديل الاستور / مسح الاستور / تعديل / حذف) — الصفحة عندها title.
 */

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SuppliesPage {

    /* =====================================================================
     * عقد البيانات، الشاشة بتقرأ منه بس، ومابتكتبش فيه.
     * ===================================================================== */

    public interface Data {
        /** db.stores، كل استور: الاسم، رقم الواتساب، والرصيد القديم «كان عليا». */
        List<Store> stores();

        /** db.supplies، كل صنف: الاسم، الكمية، الاستور، الملاحظة، الحالة. */
        List<SupplyItem> supplies();

        /** db.storePays، دفعات استور واحد (أي ترتيب، الشاشة بترتبهم بالتاريخ). */
        List<StorePayment> storePays(String storeId);

        /** db.settings.supplyTemplate، نص رسالة الطلب، أو null لاستخدام النص الافتراضي. */
        String orderTemplate();
    }

    public static final class Store {
        public final String id;
        public final String name;
        public final String phone;
        /** «كان عليا»، رصيد قديم عند الاستور، ممكن يكون سالب. */
        public final double opening;

        public Store(String id, String name, String phone, double opening) {
            this.id = id;
            this.name = name;
            this.phone = phone;
            this.opening = opening;
        }
    }

    /** حالة الصنف زي الصفحة: need = مطلوب، ordered = اتطلب، arrived = وصل. */
    public static final String ST_NEED = "need";
    public static final String ST_ORDERED = "ordered";
    public static final String ST_ARRIVED = "arrived";

    public static final class SupplyItem {
        public final String id;
        public final String name;
        public final int qty;
        public final String storeId;
        public final String note;
        /** ST_NEED / ST_ORDERED / ST_ARRIVED، أي قيمة تانية بتتعامل زي need. */
        public final String status;
        /** تاريخ الإرسال ISO (yyyy-mm-dd…) أو null. */
        public final String orderedAt;

        public SupplyItem(String id, String name, int qty, String storeId,
                          String note, String status, String orderedAt) {
            this.id = id;
            this.name = name;
            this.qty = qty;
            this.storeId = storeId;
            this.note = note;
            this.status = status;
            this.orderedAt = orderedAt;
        }
    }

    public static final class StorePayment {
        public final String id;
        public final String storeId;
        public final double amount;
        /** yyyy-mm-dd */
        public final String date;
        public final String note;

        public StorePayment(String id, String storeId, double amount, String date, String note) {
            this.id = id;
            this.storeId = storeId;
            this.amount = amount;
            this.date = date;
            this.note = note;
        }
    }

    /* =====================================================================
     * الأفعال، الشاشة بتستدعيها ومابتعدّلش البيانات بنفسها.
     * ===================================================================== */

    public interface Actions {
        void openSupplySettings();            // زر الترس في رأس الصفحة

        void newSupply();                     // «+ نقص جديد»
        void newStore();                      // «استور جديد» / «+ استور جديد»
        void editStore(String storeId);       // قلم الاستور
        void deleteStore(String storeId);     // سلة الاستور
        void newStorePayment(String storeId); // «+ دفعة»
        void openStorePayments(String storeId); // «الدفعات (n)»
        void markSent(String storeId);        // «تم الإرسال»: المطلوب كله يبقى اتطلب
        void markAllArrived(String storeId);  // «الكل وصل»
        void markArrived(String itemId);      // «وصل»
        void markOrdered(String itemId);      // «اتطلب»
        void moveItem(String itemId);         // «حوّله للتاني»
        void editItem(String itemId);         // قلم الصنف
        void deleteItem(String itemId);       // سلة الصنف
        void clearArrived();                  // «شيل اللي وصل»
        void backToNeed(String itemId);       // «رجّعه مطلوب»
        void assignStore(String itemId);      // «حدد استور»
    }

    /* =====================================================================
     * الحالة الداخلية
     * ===================================================================== */

    private final Data data;
    private final Actions actions;
    private Context ctx;
    private float density = 1f;
    private boolean firstCard = true;
    private ScrollView scroll;
    private final Map<String, View> storeViews = new HashMap<String, View>();

    public SuppliesPage(Data data, Actions actions) {
        this.data = data;
        this.actions = actions;
    }

    /* =====================================================================
     * البناء، نفس ترتيب الصفحة:
     * رأس الصفحة ← كارت التنبيه (لو النهاردة يوم طلب) ← كارت الإحصاءات
     * ← كارت لكل استور ← «وصل خلاص» ← «أصناف من غير استور» ← «الاستورات»
     * ===================================================================== */

    public View build(Context context) {
        buildContent(context);
        ScrollView sv = new ScrollView(context);
        sv.setFillViewport(true);
        sv.setVerticalScrollBarEnabled(false);
        // .view على الموبايل: padding:14px 12px calc(104px + safe-area)
        sv.setPadding(dp(12f), dp(14f), dp(12f), dp(104f));
        sv.setClipToPadding(false);
        sv.addView(content);
        scroll = sv;
        return sv;
    }

    private LinearLayout content;

    public View buildContent(Context context) {
        density = context.getResources().getDisplayMetrics().density;
        ctx = context;
        firstCard = true;
        storeViews.clear();

        LinearLayout root = column(context);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(Palette.BG);
        content = root;

        // 1) رأس الصفحة
        root.addView(buildPageHead(context), withBottom(full(), 16f));

        // 2) كارت «النهاردة يوم طلب المستلزمات»، بيظهر بس يوم الأربع/السبت بعد 9 بالليل
        View banner = buildBanner(context);
        if (banner != null) {
            addCard(root, banner);
        }

        // 3) كارت الإحصاءات + التنبيه الجاي + زر استور جديد
        addCard(root, buildStatsCard(context));

        // 4) كارت لكل استور
        for (Store s : safeStores()) {
            addCard(root, buildStoreCard(context, s));
        }

        // 5) «وصل خلاص»
        View arrived = buildArrivedCard(context);
        if (arrived != null) {
            addCard(root, arrived);
        }

        // 6) «أصناف من غير استور»
        View orphans = buildOrphansCard(context);
        if (orphans != null) {
            addCard(root, orphans);
        }

        // 7) «الاستورات»
        addCard(root, buildStoresCard(context));

        return root;
    }

    /** الرأس: h1 + فراغ + ترس الإعدادات + «+ نقص جديد». */
    private View buildPageHead(Context c) {
        LinearLayout row = row(c);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView h1 = heading(c, "مستلزمات العيادة", 17.6f, Palette.TEXT, W700);
        row.addView(h1, weight1());

        row.addView(ghostIconButton(c, Icons.gear(), 17f, "إعدادات القسم", new Runnable() {
            @Override
            public void run() {
                actions.openSupplySettings();
            }
        }), withStart(wrap(), 12f));

        View add = button(c, "+ نقص جديد", BTN_PRIMARY, null, 0f, false);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.newSupply();
            }
        });
        row.addView(add, withStart(wrap(), 12f));
        return row;
    }

    /** كارت التنبيه، supplyBannerHTML() في الصفحة. */
    private View buildBanner(Context c) {
        if (!supplyDueNow()) {
            return null;
        }
        if (pendingCount() == 0) {
            return null;
        }
        LinearLayout card = card(c);
        card.setBackground(bg(Palette.PRIMARY_WEAK, Palette.PRIMARY, 1f, R_CARD));

        LinearLayout head = row(c);
        head.addView(new IconView(c, Icons.bell(), Palette.TEXT, 18f));
        head.addView(heading(c, "النهاردة يوم طلب المستلزمات", 16.32f, Palette.TEXT, W700),
                withStart(wrap(), 6f));
        card.addView(head, full());

        TextView body = text(c, supplyDueText(), 13.12f, Palette.TEXT, W400);
        card.addView(body, withBottom(withTop(full(), 6f), 10f));

        // زر الكارت في الصفحة بيروح لنفس القسم، هنا بينزل لأول استور عليه نواقص
        View cta = button(c, "افتح النواقص وابعت الطلب", BTN_PRIMARY, null, 0f, false);
        card.addView(cta, wrap());
        cta.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scrollToFirstPendingStore();
            }
        });
        return card;
    }
    /* =====================================================================
     * كارت الإحصاءات: مطلوب طلبه / اتطلب / وصل + «التنبيه الجاي» + نص رسالة واتساب
     * ===================================================================== */

    private View buildStatsCard(Context c) {
        LinearLayout card = card(c);

        List<Store> stores = safeStores();
        List<SupplyItem> all = safeSupplies();
        int pending = 0;
        int ordered = 0;
        int arrived = 0;
        for (SupplyItem it : all) {
            String st = stateOf(it);
            if (ST_ORDERED.equals(st)) {
                ordered++;
            } else if (ST_ARRIVED.equals(st)) {
                arrived++;
            } else {
                pending++;
            }
        }

        LinearLayout stats = row(c);
        stats.addView(statCell(c, "مطلوب طلبه", String.valueOf(pending),
                stores.size() + " استور"), weight1());
        stats.addView(statCell(c, "اتطلب", String.valueOf(ordered),
                "مستني يوصل"), withStart(weight1(), 8f));
        stats.addView(statCell(c, "وصل", String.valueOf(arrived),
                arrived > 0 ? "تقدر تشيلهم" : "لسه"), withStart(weight1(), 8f));
        card.addView(stats, full());
        equalizeHeights(stats);

        // سطر التنبيه الجاي (ساعة 14 في الصفحة)
        LinearLayout next = row(c);
        next.addView(new IconView(c, Icons.clock(), Palette.MUTED, 14f));
        next.addView(text(c, "التنبيه الجاي: " + supplyNextText(), 12.48f, Palette.MUTED, W400),
                withStart(wrap(), 4f));
        card.addView(next, withTop(full(), 8f));

        // سطر رقم الواتساب، نص الصفحة نفسه
        TextView wa = text(c,
                "الرسالة بتفتح في واتساب على رقمك 01552278689 وانت اللي بتدوس إرسال — "
                        + "رقم العيادة مش مستخدم هنا.",
                12.48f, Palette.MUTED, W400);
        card.addView(wa, withTop(full(), 4f));

        LinearLayout acts = row(c);
        acts.addView(button(c, "استور جديد", BTN_SOFT, Icons.plus(), 15f, true), wrap());
        card.addView(acts, withTop(full(), 10f));
        return card;
    }

    /** خلية إحصائية، .sup-stats .stat (padding 8px 10px، val 1.15rem). */
    private View statCell(Context c, String label, String value, String hint) {
        LinearLayout box = column(c);
        box.setBackground(bg(Palette.SURFACE, Palette.LINE, 1f, R_CARD));
        box.setPadding(dp(10f), dp(8f), dp(10f), dp(8f));
        box.setElevation(dp(1f));

        TextView lbl = text(c, label, 12.8f, Palette.MUTED, W400);
        box.addView(lbl, withBottom(full(), 4f));

        TextView val = text(c, value, 18.4f, Palette.TEXT, W800);
        val.setLetterSpacing(-0.027f);
        box.addView(val, full());

        TextView hintView = text(c, hint, 12f, Palette.MUTED, W400);
        box.addView(hintView, full());
        return box;
    }

    /* =====================================================================
     * كارت الاستور، الاسم + قلم/سلة، رقم الواتساب، كان عليا/دفعت/يتبقى،
     * أزرار الطلب والدفعات، وبعدهم أصنافه اللي لسه ما وصلتش.
     * ===================================================================== */

    private View buildStoreCard(Context c, final Store s) {
        LinearLayout card = card(c);
        storeViews.put(s.id, card);

        // (أ) الاسم + تعديل/مسح
        LinearLayout head = row(c);
        head.addView(heading(c, s.name, 16.32f, Palette.TEXT, W700), weight1());

        LinearLayout tools = row(c);
        tools.addView(iconButton(c, Icons.edit(), 16f, "تعديل الاستور", new Runnable() {
            @Override
            public void run() {
                actions.editStore(s.id);
            }
        }), wrap());
        tools.addView(iconButton(c, Icons.trash(), 16f, "مسح الاستور", new Runnable() {
            @Override
            public void run() {
                actions.deleteStore(s.id);
            }
        }), withStart(wrap(), 6f));
        head.addView(tools, wrap());
        card.addView(head, full());

        // (ب) رقم الواتساب، dir=ltr زي الصفحة
        if (s.phone != null && s.phone.trim().length() > 0) {
            TextView phone = text(c, s.phone.trim(), 13.12f, Palette.MUTED, W400);
            phone.setTextDirection(View.TEXT_DIRECTION_LTR);
            phone.setGravity(Gravity.START);
            card.addView(phone, withTop(full(), 2f));
        }

        // (ج) كان عليا / دفعت / يتبقى
        double paid = storePaid(s.id);
        double left = round2(s.opening - paid);
        LinearLayout money = row(c);
        money.addView(moneyCell(c, "كان عليا", s.opening, false, false), weight1());
        money.addView(moneyCell(c, "دفعت", paid, false, false), withStart(weight1(), 8f));
        money.addView(moneyCell(c, "يتبقى", left, left > 0.001, left < -0.001),
                withStart(weight1(), 8f));
        card.addView(money, withTop(full(), 10f));
        equalizeHeights(money);

        // (د) أزرار الاستور
        List<SupplyItem> need = pendingOf(s.id);
        List<SupplyItem> notArrived = notArrivedOf(s.id);
        List<StorePayment> pays = storePaysOf(s.id);

        LinearLayout acts = row(c);
        if (need.size() > 0) {
            final String storeId = s.id;
            View send = button(c, "ابعت الطلب (" + need.size() + ")", BTN_PRIMARY,
                    Icons.whatsapp(), 16f, true);
            send.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sendOrder(s);
                }
            });
            acts.addView(send, wrap());

            View sent = button(c, "تم الإرسال", BTN_SOFT, null, 0f, true);
            sent.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions.markSent(storeId);
                }
            });
            acts.addView(sent, withStart(wrap(), 8f));
        } else {
            acts.addView(text(c, "مفيش أصناف مطلوبة", 13.12f, Palette.MUTED, W400), wrap());
        }

        final String sid = s.id;
        View pay = button(c, "+ دفعة", BTN_GHOST, null, 0f, true);
        pay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.newStorePayment(sid);
            }
        });
        acts.addView(pay, withStart(wrap(), 8f));

        View log = button(c, "الدفعات (" + pays.size() + ")", BTN_GHOST, null, 0f, true);
        log.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.openStorePayments(sid);
            }
        });
        acts.addView(log, withStart(wrap(), 8f));

        if (notArrived.size() > 0) {
            View all = button(c, "الكل وصل", BTN_GHOST, null, 0f, true);
            all.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions.markAllArrived(sid);
                }
            });
            acts.addView(all, withStart(wrap(), 8f));
        }
        card.addView(acts, withTop(full(), 10f));

        // (هـ) أصناف الاستور اللي لسه ما وصلتش
        if (notArrived.size() > 0) {
            LinearLayout list = column(c);
            for (SupplyItem it : notArrived) {
                list.addView(itemRow(c, it, ROW_STORE, null),
                        withTop(full(), list.getChildCount() == 0 ? 0f : 8f));
            }
            card.addView(list, withTop(full(), 10f));
        } else {
            card.addView(text(c, "مفيش نواقص للاستور ده.", 13.12f, Palette.MUTED, W400),
                    withTop(full(), 10f));
        }
        return card;
    }

    /** خلية فلوس، .store-money > div. */
    private View moneyCell(Context c, String label, double value, boolean red, boolean overpaid) {
        LinearLayout box = column(c);
        box.setBackground(bg(Palette.SURFACE2, Palette.LINE, 1f, 12f));
        box.setPadding(dp(10f), dp(8f), dp(10f), dp(8f));
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        TextView lbl = text(c, label, 11.2f, Palette.MUTED, W400);
        box.addView(lbl, withBottom(full(), 3f));

        LinearLayout amount = row(c);
        amount.setGravity(Gravity.CENTER);
        TextView num = text(c, plainMoney(value), 15.2f,
                red ? Palette.DANGER : Palette.TEXT, W700);
        num.setFontFeatureSettings("tnum");
        amount.addView(num, wrap());
        TextView unit = text(c, "ج.م", 9.92f, Palette.MUTED, W600);
        amount.addView(unit, withStart(wrap(), 3f));
        box.addView(amount, full());

        if (overpaid) {
            box.addView(text(c, "دفعت زيادة", 9.92f, Palette.MUTED, W400), full());
        }
        return box;
    }
    /* =====================================================================
     * صف الصنف، .sup-row: الاسم والكمية على سطر، الحالة في بِل، والأزرار تحتها.
     * ===================================================================== */

    private static final int ROW_STORE = 0;
    private static final int ROW_ARRIVED = 1;
    private static final int ROW_ORPHAN = 2;

    private View itemRow(Context c, final SupplyItem it, int mode, String storeName) {
        LinearLayout box = column(c);
        box.setBackground(bg(Palette.SURFACE2, Palette.LINE, 1f, 12f));
        box.setPadding(dp(10f), dp(10f), dp(10f), dp(10f));

        int qty = it.qty > 0 ? it.qty : 1;
        String sub;
        if (mode == ROW_ARRIVED) {
            sub = "× " + qty + (isBlank(storeName) ? "" : " · " + storeName);
        } else if (mode == ROW_ORPHAN) {
            sub = "× " + qty + (isBlank(it.note) ? "" : " · " + it.note);
        } else {
            sub = "× " + qty
                    + (isBlank(it.note) ? "" : " · " + it.note)
                    + (isBlank(it.orderedAt) ? "" : " · اتبعت " + dmy(it.orderedAt));
        }

        LinearLayout line = row(c);
        LinearLayout idBlock = column(c);
        idBlock.addView(text(c, it.name, 14.72f, Palette.TEXT, W700), full());
        idBlock.addView(text(c, sub, 11.52f, Palette.MUTED, W400), withTop(full(), 2f));
        line.addView(idBlock, weight1());

        String st = stateOf(it);
        line.addView(pill(c, stateLabel(st), stateKind(st)), withStart(wrap(), 8f));
        box.addView(line, full());

        LinearLayout acts = row(c);
        if (mode == ROW_ARRIVED) {
            View back = actButton(c, "رجّعه مطلوب", BTN_GHOST, null, 0f);
            back.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions.backToNeed(it.id);
                }
            });
            acts.addView(back, wrap());
            acts.addView(iconButton(c, Icons.trash(), 15f, "حذف", new Runnable() {
                @Override
                public void run() {
                    actions.deleteItem(it.id);
                }
            }), withStart(wrap(), 6f));
        } else if (mode == ROW_ORPHAN) {
            View assign = actButton(c, "حدد استور", BTN_PRIMARY, null, 0f);
            assign.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    actions.assignStore(it.id);
                }
            });
            acts.addView(assign, wrap());
            acts.addView(iconButton(c, Icons.trash(), 15f, "حذف", new Runnable() {
                @Override
                public void run() {
                    actions.deleteItem(it.id);
                }
            }), withStart(wrap(), 6f));
        } else {
            if (!ST_ARRIVED.equals(st)) {
                View arrived = actButton(c, "وصل", BTN_PRIMARY, null, 0f);
                arrived.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.markArrived(it.id);
                    }
                });
                acts.addView(arrived, wrap());
            }
            if (ST_NEED.equals(st)) {
                View ordered = actButton(c, "اتطلب", BTN_SOFT, null, 0f);
                ordered.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.markOrdered(it.id);
                    }
                });
                acts.addView(ordered, withStart(wrap(), 6f));
            }
            if (!ST_ARRIVED.equals(st)) {
                View move = actButton(c, "حوّله للتاني", BTN_GHOST, null, 0f);
                move.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        actions.moveItem(it.id);
                    }
                });
                acts.addView(move, withStart(wrap(), 6f));
            }
            acts.addView(iconButton(c, Icons.edit(), 15f, "تعديل", new Runnable() {
                @Override
                public void run() {
                    actions.editItem(it.id);
                }
            }), withStart(wrap(), 6f));
            acts.addView(iconButton(c, Icons.trash(), 15f, "حذف", new Runnable() {
                @Override
                public void run() {
                    actions.deleteItem(it.id);
                }
            }), withStart(wrap(), 6f));
        }
        box.addView(acts, withTop(full(), 6f));
        return box;
    }

    /* =====================================================================
     * «وصل خلاص (n)»، بيظهر بس لو فيه أصناف واصلة
     * ===================================================================== */

    private View buildArrivedCard(Context c) {
        List<SupplyItem> arrived = new ArrayList<SupplyItem>();
        for (SupplyItem it : safeSupplies()) {
            if (ST_ARRIVED.equals(stateOf(it))) {
                arrived.add(it);
            }
        }
        if (arrived.isEmpty()) {
            return null;
        }

        LinearLayout card = card(c);
        LinearLayout head = row(c);
        head.addView(heading(c, "وصل خلاص (" + arrived.size() + ")", 16.32f, Palette.TEXT, W700),
                weight1());
        View clear = button(c, "شيل اللي وصل", BTN_GHOST, null, 0f, true);
        clear.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.clearArrived();
            }
        });
        head.addView(clear, wrap());
        card.addView(head, full());

        LinearLayout list = column(c);
        for (SupplyItem it : arrived) {
            list.addView(itemRow(c, it, ROW_ARRIVED, storeNameOf(it.storeId)),
                    withTop(full(), list.getChildCount() == 0 ? 0f : 8f));
        }
        card.addView(list, withTop(full(), 10f));
        return card;
    }

    /* =====================================================================
     * «أصناف من غير استور (n)»، أصناف استورها اتشال
     * ===================================================================== */

    private View buildOrphansCard(Context c) {
        List<SupplyItem> orphans = new ArrayList<SupplyItem>();
        for (SupplyItem it : safeSupplies()) {
            if (storeById(it.storeId) == null) {
                orphans.add(it);
            }
        }
        if (orphans.isEmpty()) {
            return null;
        }

        LinearLayout card = card(c);
        card.addView(heading(c, "أصناف من غير استور (" + orphans.size() + ")",
                16.32f, Palette.TEXT, W700), full());
        card.addView(text(c, "دي أصناف كان استورها اتشال — محفوظة زي ما هي، اختار لها "
                + "استور عشان تدخل في رسالة الطلب.", 12.48f, Palette.MUTED, W400),
                withTop(full(), 4f));

        LinearLayout list = column(c);
        for (SupplyItem it : orphans) {
            list.addView(itemRow(c, it, ROW_ORPHAN, null),
                    withTop(full(), list.getChildCount() == 0 ? 0f : 8f));
        }
        card.addView(list, withTop(full(), 10f));
        return card;
    }

    /* =====================================================================
     * «الاستورات (n)»، آخر كارت في الصفحة
     * ===================================================================== */

    private View buildStoresCard(Context c) {
        LinearLayout card = card(c);
        LinearLayout head = row(c);
        head.addView(heading(c, "الاستورات (" + safeStores().size() + ")",
                16.32f, Palette.TEXT, W700), weight1());
        View add = button(c, "+ استور جديد", BTN_SOFT, null, 0f, true);
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.newStore();
            }
        });
        head.addView(add, wrap());
        card.addView(head, full());
        card.addView(text(c, "كل استور ليه رقم واتساب، وبتحدد لكل صنف هتجيبه منين.",
                12.48f, Palette.MUTED, W400), withTop(full(), 6f));
        return card;
    }
    /* =====================================================================
     * الحسابات والصيغ، نفس منطق الصفحة بالحرف (دوال supply و store في app.js)
     * ===================================================================== */

    private List<Store> safeStores() {
        List<Store> list = data.stores();
        return list == null ? Collections.<Store>emptyList() : list;
    }

    private List<SupplyItem> safeSupplies() {
        List<SupplyItem> list = data.supplies();
        return list == null ? Collections.<SupplyItem>emptyList() : list;
    }

    private Store storeById(String id) {
        if (id == null) {
            return null;
        }
        for (Store s : safeStores()) {
            if (id.equals(s.id)) {
                return s;
            }
        }
        return null;
    }

    private String storeNameOf(String storeId) {
        Store s = storeById(storeId);
        return s == null ? null : s.name;
    }

    /** أي حالة غير معروفة بتتعامل زي need، زي supplyState في الصفحة. */
    private static String stateOf(SupplyItem it) {
        String st = it == null ? null : it.status;
        if (ST_ORDERED.equals(st) || ST_ARRIVED.equals(st)) {
            return st;
        }
        return ST_NEED;
    }

    private static String stateLabel(String st) {
        if (ST_ORDERED.equals(st)) {
            return "اتطلب";
        }
        if (ST_ARRIVED.equals(st)) {
            return "وصل";
        }
        return "مطلوب";
    }

    private static int stateKind(String st) {
        if (ST_ORDERED.equals(st)) {
            return PILL_WARN;
        }
        if (ST_ARRIVED.equals(st)) {
            return PILL_OK;
        }
        return PILL_DANGER;
    }

    private int pendingCount() {
        int n = 0;
        for (SupplyItem it : safeSupplies()) {
            if (ST_NEED.equals(stateOf(it))) {
                n++;
            }
        }
        return n;
    }

    private List<SupplyItem> pendingOf(String storeId) {
        List<SupplyItem> out = new ArrayList<SupplyItem>();
        for (SupplyItem it : safeSupplies()) {
            if (eq(it.storeId, storeId) && ST_NEED.equals(stateOf(it))) {
                out.add(it);
            }
        }
        return out;
    }

    private List<SupplyItem> notArrivedOf(String storeId) {
        List<SupplyItem> out = new ArrayList<SupplyItem>();
        for (SupplyItem it : safeSupplies()) {
            if (eq(it.storeId, storeId) && !ST_ARRIVED.equals(stateOf(it))) {
                out.add(it);
            }
        }
        return out;
    }

    /** دفعات الاستور، الأحدث تاريخ أولًا، storePays(). */
    private List<StorePayment> storePaysOf(String storeId) {
        List<StorePayment> list = data.storePays(storeId);
        if (list == null) {
            return Collections.emptyList();
        }
        List<StorePayment> out = new ArrayList<StorePayment>(list);
        Collections.sort(out, new java.util.Comparator<StorePayment>() {
            @Override
            public int compare(StorePayment a, StorePayment b) {
                return str(b.date).compareTo(str(a.date));
            }
        });
        return out;
    }

    private double storePaid(String storeId) {
        double sum = 0d;
        for (StorePayment p : storePaysOf(storeId)) {
            sum += p.amount;
        }
        return round2(sum);
    }

    private static double round2(double v) {
        return Math.round(v * 100d) / 100d;
    }

    /** plainMoney: رقم صحيح بفواصل إنجليزي، (Math.round(v)).toLocaleString('en-US'). */
    public static String plainMoney(double v) {
        return String.format(Locale.US, "%,d", Math.round(v));
    }

    /** dmy: 22/12/2026، نفس دالة الصفحة. */
    public static String dmy(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        String y = iso.substring(0, 4);
        String m = iso.substring(5, 7);
        String d = iso.substring(8, 10);
        return d + "/" + m + "/" + y;
    }

    /** supplyDueNow: يوم الأربع أو السبت بعد 9 بالليل. */
    public static boolean supplyDueNow() {
        return supplyDueAt(Calendar.getInstance());
    }

    /** نفس القاعدة بس بساعة بتتحدد — عشان تتختبر من غير ما نلعب بساعة الجهاز. */
    public static boolean supplyDueAt(Calendar d) {
        int day = d.get(Calendar.DAY_OF_WEEK);
        return (day == Calendar.WEDNESDAY || day == Calendar.SATURDAY)
                && d.get(Calendar.HOUR_OF_DAY) >= 21;
    }

    /** supplyNextText: «الأربع 23/12/2026 الساعة 9 بالليل». */
    public static String supplyNextText() {
        Calendar today = Calendar.getInstance();
        for (int i = 0; i < 8; i++) {
            Calendar x = (Calendar) today.clone();
            x.add(Calendar.DAY_OF_MONTH, i);
            int day = x.get(Calendar.DAY_OF_WEEK);
            boolean wed = day == Calendar.WEDNESDAY;
            boolean sat = day == Calendar.SATURDAY;
            if ((wed || sat) && (i > 0 || today.get(Calendar.HOUR_OF_DAY) < 21)) {
                String date = String.format(Locale.US, "%02d/%02d/%04d",
                        x.get(Calendar.DAY_OF_MONTH), x.get(Calendar.MONTH) + 1,
                        x.get(Calendar.YEAR));
                return (wed ? "الأربع" : "السبت") + " " + date + " الساعة 9 بالليل";
            }
        }
        return "الأربع والسبت الساعة 9 بالليل";
    }

    /** supplyDueText: «محتاج تطلب: ديب دينت 4 · السواحلي 1». */
    private String supplyDueText() {
        List<String> parts = new ArrayList<String>();
        for (Store s : safeStores()) {
            int n = pendingOf(s.id).size();
            if (n > 0) {
                parts.add(s.name + " " + n);
            }
        }
        if (parts.isEmpty()) {
            return "مفيش أصناف مطلوبة";
        }
        StringBuilder b = new StringBuilder("محتاج تطلب: ");
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                b.append(" · ");
            }
            b.append(parts.get(i));
        }
        return b.toString();
    }

    /**
     * للـ shell: شارة «مستلزمات العيادة» في القائمة = عدد النواقص، وبتظهر بس
     * يوم الطلب (الأربع/السبت بعد 9 بالليل)، supplyNavBadgeHTML() في الصفحة.
     */
    public static int navBadgeCount(Data data) {
        if (!supplyDueNow() || data == null || data.supplies() == null) {
            return 0;
        }
        int n = 0;
        for (SupplyItem it : data.supplies()) {
            if (ST_NEED.equals(stateOf(it))) {
                n++;
            }
        }
        return n;
    }

    /* =====================================================================
     * رسالة الطلب + واتساب، supplyMessage/waLink/openWa في الصفحة
     * ===================================================================== */

    public static final String DEFAULT_ORDER_TEMPLATE = "مساء الخير، عايز أطلب:\n{items}\nشكرًا";

    /** نص الطلب: سطر لكل صنف مطلوب «- الاسم × الكمية» في مكان {items}. */
    public String orderMessage(String storeId) {
        StringBuilder lines = new StringBuilder();
        for (SupplyItem it : pendingOf(storeId)) {
            if (lines.length() > 0) {
                lines.append('\n');
            }
            lines.append("- ").append(it.name).append(" × ").append(it.qty > 0 ? it.qty : 1);
        }
        String template = data.orderTemplate();
        template = template == null ? "" : template.trim();
        if (template.length() == 0) {
            template = DEFAULT_ORDER_TEMPLATE;
        }
        if (template.contains("{items}")) {
            return template.replace("{items}", lines.toString()).trim();
        }
        return (template + "\n" + lines).trim();
    }

    /** بيفتح محادثة الاستور على رقمه برسالة الطلب، وانت اللي بتدوس إرسال. */
    private void sendOrder(Store s) {
        if (pendingOf(s.id).isEmpty()) {
            toast(ctx, "مفيش أصناف مطلوبة");
            return;
        }
        if (!openWhatsApp(ctx, s.phone, orderMessage(s.id))) {
            toast(ctx, "مفيش رقم واتساب للاستور ده");
            return;
        }
        toast(ctx, "لو الرسالة اتبعتت، دوس «تم الإرسال»");
    }

    /** waNumber: 01005493199 → 201005493199. */
    public static String waNumber(String phone) {
        if (phone == null) {
            return "";
        }
        String d = phone.replaceAll("[^0-9]", "");
        if (d.length() == 0) {
            return "";
        }
        if (d.startsWith("00")) {
            d = d.substring(2);
        }
        if (d.startsWith("0")) {
            d = "20" + d.substring(1);
        } else if (d.length() == 10 && d.startsWith("1")) {
            d = "20" + d;
        }
        return d;
    }

    /** رابط المتصفح، نفس S.browser_fallback_url في الصفحة. */
    public static String waLink(String phone, String text) {
        String n = waNumber(phone);
        if (n.length() == 0) {
            return "";
        }
        String url = "https://wa.me/" + n;
        if (text != null && text.length() > 0) {
            url += "?text=" + Uri.encode(text);
        }
        return url;
    }

    /**
     * بيفتح واتساب العادي (مش بيزنس) على المحادثة بالرقم، زي WA_PKG.regular في
     * الصفحة لأوامر الاستورات.
     *
     * الصفحة (waLink، سطر 138) على أندرويد بتبني
     *   intent://send?phone=…&text=…#Intent;scheme=whatsapp;package=com.whatsapp;
     *   S.browser_fallback_url=https://wa.me/…;end
     * يعني scheme = whatsapp، مش رابط https. الرابط القديم هنا كان wa.me https مع
     * setPackage("com.whatsapp") — واتساب مش مسجل على host wa.me في كل الإصدارات،
     * فكان بيقع على المتصفح ويطلع بره التطبيق. دلوقتي بنبعت نفس الـ intent بتاع الصفحة،
     * ولو واتساب مش متسطب بنروح لرابط wa.me زي الـ fallback بتاعها.
     */
    public static boolean openWhatsApp(Context c, String phone, String text) {
        String number = waNumber(phone);
        if (number.length() == 0) {
            return false;
        }
        String send = "whatsapp://send?phone=" + number;
        if (text != null && text.length() > 0) {
            send += "&text=" + Uri.encode(text);
        }
        Intent direct = new Intent(Intent.ACTION_VIEW, Uri.parse(send));
        direct.setPackage("com.whatsapp");
        direct.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(direct);
            return true;
        } catch (ActivityNotFoundException ignored) {
            // مفيش واتساب متسطب، بنجرب رابط الويب زي browser_fallback_url
        }
        String url = waLink(phone, text);
        if (url.length() == 0) {
            return false;
        }
        Intent any = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        any.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            c.startActivity(any);
            return true;
        } catch (ActivityNotFoundException ignored) {
            return false;
        }
    }

    /* =====================================================================
     * أدوات صغيرة
     * ===================================================================== */

    private void scrollToFirstPendingStore() {
        if (scroll == null) {
            return;
        }
        for (Store s : safeStores()) {
            if (pendingOf(s.id).isEmpty()) {
                continue;
            }
            View target = storeViews.get(s.id);
            if (target != null) {
                final int y = target.getTop();
                scroll.post(new Runnable() {
                    @Override
                    public void run() {
                        scroll.smoothScrollTo(0, Math.max(0, y - (int) dp(8f)));
                    }
                });
                return;
            }
        }
    }

    private void toast(Context c, String msg) {
        Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    private static String str(String s) {
        return s == null ? "" : s;
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().length() == 0;
    }
    /* =====================================================================
     * ============================ SKIN HOOKS =============================
     * كل اللي تحت ده هو اللي Skin بتاعك بيستبدله. مافيش أي لون أو مقاس
     * مخترع: كل رقم جاي من styles.css، وكل لون من :root.
     * ===================================================================== */

    /** ألوان الصفحة الفاتحة، :root في styles.css حرفيًا. */
    public static final class Palette {
        public static int BG = Skin.BG;
        public static int SURFACE = Skin.SURFACE;
        public static int SURFACE2 = Skin.SURFACE2;
        public static int TEXT = Skin.TEXT;
        public static int MUTED = Skin.MUTED;
        public static int LINE = Skin.LINE;
        public static int PRIMARY = Skin.PRIMARY;
        public static int PRIMARY2 = Skin.PRIMARY_DARK;
        public static int PRIMARY_WEAK = Skin.PRIMARY_WEAK;
        public static int DANGER = Skin.DANGER;
        public static int DANGER_WEAK = Skin.DANGER_WEAK;
        public static int WARN = Skin.WARN;
        public static int WARN_WEAK = Skin.WARN_WEAK;
        public static int OK = Skin.OK;
        public static int OK_WEAK = Skin.OK_WEAK;
        public static int WHITE = Skin.ON_PRIMARY;

        /** تتبع الثيم الحالي — بتتنادى قبل أي بناء للشاشة. */
        public static void refresh() {
            BG = Skin.BG; SURFACE = Skin.SURFACE; SURFACE2 = Skin.SURFACE2;
            TEXT = Skin.TEXT; MUTED = Skin.MUTED; LINE = Skin.LINE;
            PRIMARY = Skin.PRIMARY; PRIMARY2 = Skin.PRIMARY_DARK; PRIMARY_WEAK = Skin.PRIMARY_WEAK;
            DANGER = Skin.DANGER; DANGER_WEAK = Skin.DANGER_WEAK;
            WARN = Skin.WARN; WARN_WEAK = Skin.WARN_WEAK;
            OK = Skin.OK; OK_WEAK = Skin.OK_WEAK;
            WHITE = Skin.ON_PRIMARY;
        }

        private Palette() {
        }
    }

    /** --r: 16px للكروت. */
    private static final float R_CARD = 16f;

    private static final int W400 = 400;
    private static final int W600 = 600;
    private static final int W700 = 700;
    private static final int W800 = 800;

    private static final int BTN_PRIMARY = 0;
    private static final int BTN_SOFT = 1;
    private static final int BTN_GHOST = 2;

    private static final int PILL_DEFAULT = 0;
    private static final int PILL_OK = 1;
    private static final int PILL_WARN = 2;
    private static final int PILL_DANGER = 3;

    /** 1px في الـ CSS = 1dp هنا (الصفحة بتتعرض على الموبايل بواحد CSS px ≈ 1dp). */
    private int dp(float v) {
        return Math.round(v * density);
    }

    /** خلفية + حدود + نصف قطر، Skin.bg(...). */
    private GradientDrawable bg(int fill, int stroke, float strokeWidthDp, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.RECTANGLE);
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeWidthDp > 0f) {
            g.setStroke(Math.max(1, dp(strokeWidthDp)), stroke);
        }
        return g;
    }

    private LinearLayout column(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private LinearLayout row(Context c) {
        LinearLayout v = new LinearLayout(c);
        v.setOrientation(LinearLayout.HORIZONTAL);
        v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }

    /** .card، --surface + 1px --line + 16px + ظل. */
    private LinearLayout card(Context c) {
        LinearLayout v = column(c);
        v.setBackground(bg(Palette.SURFACE, Palette.LINE, 1f, R_CARD));
        v.setPadding(dp(16f), dp(16f), dp(16f), dp(16f));
        v.setElevation(dp(1f));
        return v;
    }

    /** نص، Skin.text(ctx, …) بخط Cairo. */
    private TextView text(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(typeface(weight));
        t.setLineSpacing(0f, 1.6f);
        t.setIncludeFontPadding(true);
        return t;
    }

    /** عنوان، h1/h2/h3: line-height 1.3. */
    private TextView heading(Context c, CharSequence s, float sp, int color, int weight) {
        TextView t = text(c, s, sp, color, weight);
        t.setLineSpacing(0f, 1.3f);
        return t;
    }

    /** أوزان Cairo 400/600/700/800، Skin.typeface(weight). */
    private Typeface typeface(int weight) {
        switch (weight) {
            case W800:
                return Typeface.create("sans-serif-black", Typeface.NORMAL);
            case W700:
                return Typeface.create("sans-serif", Typeface.BOLD);
            case W600:
                return Typeface.create("sans-serif-medium", Typeface.NORMAL);
            default:
                return Typeface.create("sans-serif", Typeface.NORMAL);
        }
    }

    /**
     * .btn، الحجم العادي: padding 10px 16px، 13.8sp/600، نصف قطر 12.
     * .btn.sm، padding 6px 11px، 12.3sp/600، نصف قطر 10.
     */
    private View button(Context c, CharSequence label, int kind, Glyph icon, float iconDp,
                        boolean small) {
        return buttonCore(c, label, kind, icon, iconDp,
                small ? 11f : 16f, small ? 6f : 10f, small ? 13.12f : 14.72f, small ? 10f : 12f);
    }

    /** أزرار صف الصنف، .sup-acts .btn: padding 7px 10px، 12.48sp/600، نصف قطر 10. */
    private View actButton(Context c, CharSequence label, int kind, Glyph icon, float iconDp) {
        return buttonCore(c, label, kind, icon, iconDp, 10f, 7f, 12.48f, 10f);
    }

    private View buttonCore(Context c, CharSequence label, int kind, Glyph icon, float iconDp,
                            float padH, float padV, float textSp, float radius) {
        LinearLayout b = row(c);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);

        int fill;
        int stroke;
        int textColor;
        if (kind == BTN_SOFT) {
            fill = Palette.PRIMARY_WEAK;
            stroke = Palette.PRIMARY_WEAK;
            textColor = Palette.PRIMARY2;
        } else if (kind == BTN_GHOST) {
            fill = Palette.SURFACE;
            stroke = Palette.LINE;
            textColor = Palette.TEXT;
        } else {
            fill = Palette.PRIMARY;
            stroke = Palette.PRIMARY;
            textColor = Palette.WHITE;
        }
        b.setBackground(bg(fill, stroke, 1f, radius));
        b.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));

        if (icon != null) {
            // .btn .ic-svg{margin-inline-end:2px} + gap 6px
            LinearLayout.LayoutParams ilp = wrap();
            ilp.setMarginEnd(dp(6f));
            b.addView(new IconView(c, icon, textColor, iconDp), ilp);
        }
        b.addView(text(c, label, textSp, textColor, W600), wrap());
        return b;
    }

    /** .icon-btn، padding 6px، نصف قطر 10، خلفية شفافة. */
    /** نفس الزر مع title الصفحة (aria/title في app.js) كـ contentDescription. */
    private View iconButton(Context c, Glyph icon, float sizeDp, String label,
                            final Runnable onClick) {
        LinearLayout b = row(c);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setPadding(dp(6f), dp(6f), dp(6f), dp(6f));
        b.setBackground(bg(0x00000000, 0x00000000, 0f, 10f));
        if (label != null && label.length() > 0) {
            b.setContentDescription(label);
        }
        b.addView(new IconView(c, icon, Palette.TEXT, sizeDp), wrap());
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        return b;
    }

    /** .btn.ghost.sm بأيقونة لوحدها، زر الترس في رأس الصفحة: padding 6px 11px، نصف قطر 10. */
    private View ghostIconButton(Context c, Glyph icon, float sizeDp, String label,
                                 final Runnable onClick) {
        LinearLayout b = row(c);
        b.setGravity(Gravity.CENTER);
        b.setClickable(true);
        b.setFocusable(true);
        b.setBackground(bg(Palette.SURFACE, Palette.LINE, 1f, 10f));
        b.setPadding(dp(11f), dp(6f), dp(11f), dp(6f));
        if (label != null && label.length() > 0) {
            b.setContentDescription(label);
        }
        b.addView(new IconView(c, icon, Palette.TEXT, sizeDp), wrap());
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                onClick.run();
            }
        });
        return b;
    }

    /** .pill، 11.84sp، padding 3px 9px، نصف قطر 999. */
    private View pill(Context c, String label, int kind) {
        int fill;
        int color;
        if (kind == PILL_OK) {
            fill = Palette.OK_WEAK;
            color = Palette.OK;
        } else if (kind == PILL_WARN) {
            fill = Palette.WARN_WEAK;
            color = Palette.WARN;
        } else if (kind == PILL_DANGER) {
            fill = Palette.DANGER_WEAK;
            color = Palette.DANGER;
        } else {
            fill = Palette.SURFACE2;
            color = Palette.MUTED;
        }
        TextView t = text(c, label, 11.84f, color, W400);
        t.setBackground(bg(fill, fill, 1f, 999f));
        t.setPadding(dp(9f), dp(3f), dp(9f), dp(3f));
        return t;
    }

    /* ---------------- مساعدات التخطيط ---------------- */

    private LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private LinearLayout.LayoutParams weight1() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
    }

    private LinearLayout.LayoutParams withTop(LinearLayout.LayoutParams p, float topDp) {
        p.topMargin = dp(topDp);
        return p;
    }

    private LinearLayout.LayoutParams withBottom(LinearLayout.LayoutParams p, float bottomDp) {
        p.bottomMargin = dp(bottomDp);
        return p;
    }

    private LinearLayout.LayoutParams withStart(LinearLayout.LayoutParams p, float startDp) {
        p.setMarginStart(dp(startDp));
        return p;
    }

    /** .card + .card{margin-top:14px}، أول كارت بعد رأس الصفحة من غير هامش. */
    private void addCard(LinearLayout parent, View cardView) {
        parent.addView(cardView, firstCard ? full() : withTop(full(), 14f));
        firstCard = false;
    }

    /** خلايا الصف الواحد بنفس الطول، الـ grid في الصفحة بيمددهم. */
    private void equalizeHeights(final LinearLayout strip) {
        strip.post(new Runnable() {
            @Override
            public void run() {
                int max = 0;
                for (int i = 0; i < strip.getChildCount(); i++) {
                    max = Math.max(max, strip.getChildAt(i).getHeight());
                }
                for (int i = 0; i < strip.getChildCount(); i++) {
                    View ch = strip.getChildAt(i);
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) ch.getLayoutParams();
                    if (lp.height != max) {
                        lp.height = max;
                        ch.setLayoutParams(lp);
                    }
                }
            }
        });
    }
    /* =====================================================================
     * الأيقونات، نفس مسارات الـ SVG اللي في app.js بالحرف:
     * viewBox 0 0 24 24، stroke-width 1.7، round cap/join، fill=none (إلا واتساب).
     * لو Skin عندك بيرسم مسارات SVG، استبدل IconView بنداء Skin.icon(...).
     * ===================================================================== */

    /** مسار جاهز + هل بيتلوّن كامل (fill) ولا خط (stroke). */
    public static final class Glyph {
        public final Path path;
        public final boolean filled;

        Glyph(Path path, boolean filled) {
            this.path = path;
            this.filled = filled;
        }
    }

    public static final class Icons {
        private Icons() {
        }

        /** gear: circle cx12 cy12 r3.2 + M12 2.8v2.4M12 18.8v2.4M4.6 7.4l2 1.2M17.4 15.4l2 1.2M4.6 16.6l2-1.2M17.4 8.6l2-1.2 */
        public static Glyph gear() {
            Path p = SvgPath.parse("M12 2.8v2.4M12 18.8v2.4M4.6 7.4l2 1.2M17.4 15.4l2 1.2"
                    + "M4.6 16.6l2-1.2M17.4 8.6l2-1.2");
            p.addCircle(12f, 12f, 3.2f, Path.Direction.CW);
            return new Glyph(p, false);
        }

        /** plus: M12 5v14M5 12h14 */
        public static Glyph plus() {
            return new Glyph(SvgPath.parse("M12 5v14M5 12h14"), false);
        }

        /** edit: M4 20h4l10-10-4-4L4 16z + M14.5 5.5l4 4 */
        public static Glyph edit() {
            return new Glyph(SvgPath.parse("M4 20h4l10-10-4-4L4 16zM14.5 5.5l4 4"), false);
        }

        /** trash: M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13 */
        public static Glyph trash() {
            return new Glyph(SvgPath.parse("M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13"), false);
        }

        /** clock: circle cx12 cy12 r9 + M12 7v5.4l3.4 2 */
        public static Glyph clock() {
            Path p = SvgPath.parse("M12 7v5.4l3.4 2");
            p.addCircle(12f, 12f, 9f, Path.Direction.CW);
            return new Glyph(p, false);
        }

        /** bell: M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18c0-2-3-2-3-8.5 + M10.3 20.5a2 2 0 0 0 3.4 0 */
        public static Glyph bell() {
            return new Glyph(SvgPath.parse("M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18"
                    + "c0-2-3-2-3-8.5M10.3 20.5a2 2 0 0 0 3.4 0"), false);
        }

        /** أيقونة واتساب اللي في waIcon()، نفس المسار المليان. */
        public static Glyph whatsapp() {
            return new Glyph(SvgPath.parse(WA_PATH), true);
        }
    }

    /** WA_PATH من app.js حرفيًا. */
    private static final String WA_PATH =
            "M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197"
                    + ".297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39"
                    + "-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606.134-.133"
                    + ".298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52-.075"
                    + "-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51a12.8 12.8 0 0 0-.57"
                    + "-.01c-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065"
                    + " 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694"
                    + ".625.712.227 1.36.195 1.872.118.571-.085 1.758-.719 2.006-1.413.248-.694"
                    + ".248-1.289.173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87"
                    + " 9.87 0 0 1-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0"
                    + " 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988"
                    + " 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413"
                    + "-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547"
                    + " 4.142 1.588 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005"
                    + "c6.554 0 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413Z";

    /** رسم أيقونة في 24×24، Skin.icon(ctx, path, filled, color, sizeDp). */
    private static final class IconView extends View {
        private final Path path;
        private final boolean filled;
        private final int color;
        private final float sizePx;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        IconView(Context c, Glyph glyph, int color, float sizeDp) {
            super(c);
            this.path = glyph.path;
            this.filled = glyph.filled;
            this.color = color;
            float d = c.getResources().getDisplayMetrics().density;
            this.sizePx = sizeDp * d;
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int s = Math.round(sizePx);
            setMeasuredDimension(s, s);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float scale = sizePx / 24f;
            canvas.save();
            canvas.scale(scale, scale);
            paint.setColor(color);
            if (filled) {
                paint.setStyle(Paint.Style.FILL);
                paint.setStrokeWidth(0f);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.7f);
            }
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }

    /**
     * محوّل مسار SVG إلى Path، يدعم M L H V C S Q T A Z (كبير وصغير) والقيم المتكررة.
     * ده نفس المسار اللي المتصفح بيرسمه، فالأيقونة بتطلع مطابقة.
     */
    static final class SvgPath {
        private final String d;
        private int i;
        private final Path path = new Path();
        private double cx;
        private double cy;
        private double sx;
        private double sy;
        private char cmd;
        private double lastCtrlX;
        private double lastCtrlY;
        private boolean hasCtrl;

        private SvgPath(String d) {
            this.d = d;
        }

        static Path parse(String d) {
            SvgPath p = new SvgPath(d);
            p.run();
            return p.path;
        }

        private void skip() {
            while (i < d.length()) {
                char ch = d.charAt(i);
                if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\r' || ch == '\t') {
                    i++;
                } else {
                    return;
                }
            }
        }

        private boolean atCommand() {
            skip();
            if (i >= d.length()) {
                return false;
            }
            return "MmLlHhVvCcSsQqTtAaZz".indexOf(d.charAt(i)) >= 0;
        }

        private double num() {
            skip();
            int start = i;
            if (i < d.length() && (d.charAt(i) == '+' || d.charAt(i) == '-')) {
                i++;
            }
            while (i < d.length() && Character.isDigit(d.charAt(i))) {
                i++;
            }
            if (i < d.length() && d.charAt(i) == '.') {
                i++;
                while (i < d.length() && Character.isDigit(d.charAt(i))) {
                    i++;
                }
            }
            if (i < d.length() && (d.charAt(i) == 'e' || d.charAt(i) == 'E')) {
                int save = i;
                i++;
                if (i < d.length() && (d.charAt(i) == '+' || d.charAt(i) == '-')) {
                    i++;
                }
                int ds = i;
                while (i < d.length() && Character.isDigit(d.charAt(i))) {
                    i++;
                }
                if (i == ds) {
                    i = save;
                }
            }
            if (i == start) {
                throw new IllegalArgumentException("bad number at " + start);
            }
            return Double.parseDouble(d.substring(start, i));
        }

        private void run() {
            int guard = 0;
            try {
                while (guard++ < 5000) {
                    if (atCommand()) {
                        cmd = d.charAt(i++);
                    } else if (i >= d.length()) {
                        break;
                    }
                    char c = Character.toUpperCase(cmd);
                    boolean rel = Character.isLowerCase(cmd);
                    if (c == 'M') {
                        double x = num();
                        double y = num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        cx = x;
                        cy = y;
                        sx = x;
                        sy = y;
                        path.moveTo((float) cx, (float) cy);
                        cmd = rel ? 'l' : 'L';
                        hasCtrl = false;
                    } else if (c == 'L') {
                        double x = num();
                        double y = num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        cx = x;
                        cy = y;
                        path.lineTo((float) cx, (float) cy);
                        hasCtrl = false;
                    } else if (c == 'H') {
                        double x = num();
                        if (rel) {
                            x += cx;
                        }
                        cx = x;
                        path.lineTo((float) cx, (float) cy);
                        hasCtrl = false;
                    } else if (c == 'V') {
                        double y = num();
                        if (rel) {
                            y += cy;
                        }
                        cy = y;
                        path.lineTo((float) cx, (float) cy);
                        hasCtrl = false;
                    } else if (c == 'C') {
                        double x1 = num();
                        double y1 = num();
                        double x2 = num();
                        double y2 = num();
                        double x = num();
                        double y = num();
                        if (rel) {
                            x1 += cx;
                            y1 += cy;
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        path.cubicTo((float) x1, (float) y1, (float) x2, (float) y2,
                                (float) x, (float) y);
                        lastCtrlX = x2;
                        lastCtrlY = y2;
                        hasCtrl = true;
                        cx = x;
                        cy = y;
                    } else if (c == 'S') {
                        double x2 = num();
                        double y2 = num();
                        double x = num();
                        double y = num();
                        if (rel) {
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        double x1 = hasCtrl ? 2 * cx - lastCtrlX : cx;
                        double y1 = hasCtrl ? 2 * cy - lastCtrlY : cy;
                        path.cubicTo((float) x1, (float) y1, (float) x2, (float) y2,
                                (float) x, (float) y);
                        lastCtrlX = x2;
                        lastCtrlY = y2;
                        hasCtrl = true;
                        cx = x;
                        cy = y;
                    } else if (c == 'Q') {
                        double x1 = num();
                        double y1 = num();
                        double x = num();
                        double y = num();
                        if (rel) {
                            x1 += cx;
                            y1 += cy;
                            x += cx;
                            y += cy;
                        }
                        path.quadTo((float) x1, (float) y1, (float) x, (float) y);
                        lastCtrlX = x1;
                        lastCtrlY = y1;
                        hasCtrl = true;
                        cx = x;
                        cy = y;
                    } else if (c == 'T') {
                        double x = num();
                        double y = num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        double x1 = hasCtrl ? 2 * cx - lastCtrlX : cx;
                        double y1 = hasCtrl ? 2 * cy - lastCtrlY : cy;
                        path.quadTo((float) x1, (float) y1, (float) x, (float) y);
                        lastCtrlX = x1;
                        lastCtrlY = y1;
                        hasCtrl = true;
                        cx = x;
                        cy = y;
                    } else if (c == 'A') {
                        double rx = num();
                        double ry = num();
                        double rot = num();
                        boolean large = num() != 0;
                        boolean sweep = num() != 0;
                        double x = num();
                        double y = num();
                        if (rel) {
                            x += cx;
                            y += cy;
                        }
                        arcTo(rx, ry, rot, large, sweep, x, y);
                        cx = x;
                        cy = y;
                        hasCtrl = false;
                    } else if (c == 'Z') {
                        path.close();
                        cx = sx;
                        cy = sy;
                        hasCtrl = false;
                    } else {
                        return;
                    }
                }
            } catch (RuntimeException ignored) {
                // مسار مش مفهوم، بنرسم اللي اتقرأ لحد هنا بدل ما نكسر الشاشة
            }
        }

        /** قوس SVG (A) → منحنيات cubic، تحويل نقطة-لنقطة لمركز-لنقطة. */
        private void arcTo(double rx, double ry, double rotDeg, boolean large, boolean sweep,
                           double x2, double y2) {
            if (rx == 0 || ry == 0) {
                path.lineTo((float) x2, (float) y2);
                return;
            }
            double phi = Math.toRadians(rotDeg);
            double cosP = Math.cos(phi);
            double sinP = Math.sin(phi);
            double dx2 = (cx - x2) / 2d;
            double dy2 = (cy - y2) / 2d;
            double x1p = cosP * dx2 + sinP * dy2;
            double y1p = -sinP * dx2 + cosP * dy2;
            double rxAbs = Math.abs(rx);
            double ryAbs = Math.abs(ry);
            double lam = (x1p * x1p) / (rxAbs * rxAbs) + (y1p * y1p) / (ryAbs * ryAbs);
            if (lam > 1d) {
                double k = Math.sqrt(lam);
                rxAbs *= k;
                ryAbs *= k;
            }
            double num = rxAbs * rxAbs * ryAbs * ryAbs
                    - rxAbs * rxAbs * y1p * y1p - ryAbs * ryAbs * x1p * x1p;
            double den = rxAbs * rxAbs * y1p * y1p + ryAbs * ryAbs * x1p * x1p;
            double co = den == 0d ? 0d
                    : (large != sweep ? 1d : -1d) * Math.sqrt(Math.max(0d, num / den));
            double cxp = co * rxAbs * y1p / ryAbs;
            double cyp = -co * ryAbs * x1p / rxAbs;
            double cxx = cosP * cxp - sinP * cyp + (cx + x2) / 2d;
            double cyy = sinP * cxp + cosP * cyp + (cy + y2) / 2d;
            double ux = (x1p - cxp) / rxAbs;
            double uy = (y1p - cyp) / ryAbs;
            double vx = (-x1p - cxp) / rxAbs;
            double vy = (-y1p - cyp) / ryAbs;
            double t1 = Math.atan2(uy, ux);
            double dt = Math.atan2(ux * vy - uy * vx, ux * vx + uy * vy);
            if (!sweep && dt > 0) {
                dt -= 2 * Math.PI;
            } else if (sweep && dt < 0) {
                dt += 2 * Math.PI;
            }
            int n = Math.max(1, (int) Math.ceil(Math.abs(dt) / (Math.PI / 2)));
            double step = dt / n;
            double k = 4d / 3d * Math.tan(step / 4d);
            double t = t1;
            double px = cx;
            double py = cy;
            for (int seg = 0; seg < n; seg++) {
                double c1x = px - k * rxAbs * Math.sin(t) * cosP - k * ryAbs * Math.cos(t) * sinP;
                double c1y = py - k * rxAbs * Math.sin(t) * sinP + k * ryAbs * Math.cos(t) * cosP;
                double t2 = t + step;
                double ex = cxx + rxAbs * Math.cos(t2) * cosP - ryAbs * Math.sin(t2) * sinP;
                double ey = cyy + rxAbs * Math.cos(t2) * sinP + ryAbs * Math.sin(t2) * cosP;
                double c2x = ex + k * rxAbs * Math.sin(t2) * cosP + k * ryAbs * Math.cos(t2) * sinP;
                double c2y = ey + k * rxAbs * Math.sin(t2) * sinP - k * ryAbs * Math.cos(t2) * cosP;
                path.cubicTo((float) c1x, (float) c1y, (float) c2x, (float) c2y,
                        (float) ex, (float) ey);
                t = t2;
                px = ex;
                py = ey;
            }
        }
    }
}
