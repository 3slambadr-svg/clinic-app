package com.drbadr.clinic;

/*
 * SuppliesDialogs.java — the five dialogs of «مستلزمات العيادة» the native app does not have yet:
 *   نقص جديد / تعديل الصنف  ·  استور جديد / تعديل  ·  دفعة لـ استور  ·  دفعات استور  ·  إعدادات المستلزمات
 *
 * Every string, field, placeholder, hint, toast and the field order come from the live page's own
 * source (app.js version 20261222FA at https://3slambadr-svg.github.io/clinic-app/):
 *   supplyModal 4385 · storeModal 4399 · storePayModal 4418 · storeLogModal 4433 · supplySettingsModal 4455
 *   FORMS.supply 5421 · FORMS.store 5436 · FORMS.storePay 5444 · FORMS.supplySettings 5451
 *   addStorePay 4462 · storePays/storePaid/storeOpening/storeLeft 4193-4199 · SUPPLY_TEMPLATE_DEFAULT 4186
 * Colours, radii, paddings and type sizes are the page's own values from styles.css (.store-money 757,
 * .sup-list 762, .sup-row 763, .field 187, .modal-foot 207). The modal shell, the date field and the
 * select are the same ones ClinicDialogs.java uses, so these five sheets look and behave like the
 * four dialogs the lead has already integrated.
 *
 * WHAT IT READS
 *   The screen's own contract: SuppliesPage.Data (stores / supplies / storePays / orderTemplate).
 *   Nothing new to adapt — SuppliesStoreData already implements it.
 *
 * WHAT IT HANDS BACK
 *   SuppliesDialogs.Listener, one method per save, in the same shape as ClinicDialogs.Listener.
 *   The dialog validates and toasts the page's own validation wording («اكتب اسم الصنف»,
 *   «ضيف استور الأول», «اكتب اسم الاستور», «اكتب المبلغ»). The success toasts belong to the save
 *   handler, because the page shows them after it closes the modal:
 *     supply          «اتضاف للنواقص»        / «الصنف اتعدّل»
 *     store           «الاستور اتضاف»        / «الاستور اتعدّل»
 *     storePay        «الدفعة اتسجلت ومصروفها كمان»
 *     supplySettings  «نص الرسالة اتحفظ»
 *
 * THE STORE PAYMENT WRITES TWO RECORDS, AND THIS FILE WRITES NEITHER
 *   The page's addStorePay (app.js:4462) writes a storePays record and an expenses record in
 *   «خامات ومستلزمات» noted «دفعة لاستور …», linked by supplyPayId / expenseId, and deleting the
 *   payment removes both (ACTIONS.delStorePay 4908, after the confirm «تحذف الدفعة دي والمصروف
 *   اللي اتعمل معاها؟»). onSaveStorePayment and onDeleteStorePayment hand that over to the lead's
 *   flow, so nothing is written twice.
 *
 * HOW THIS FILE IS ORGANISED
 *   1. Data — the supplies screen's contract plus todayIso().
 *   2. Listener + the three drafts.
 *   3. The show() entry points — one per Actions method on the screen.
 *   4. The five bodies, in the page's own order.
 *   5. Shared pieces: the modal shell, date field, select, money spans, formatters.
 *   6. SKIN STUBS — every styling call lives here and nowhere else. Same names and same token
 *      values as ClinicDialogs.Skin, so the lead's swap is the same edit in both files.
 *
 * RTL: every container sets LAYOUT_DIRECTION_RTL, and "start" is used everywhere the page uses
 * inline-start, so the mirroring matches the page.
 */

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.method.DigitsKeyListener;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class SuppliesDialogs {

    private SuppliesDialogs() {
    }

    /* =====================================================================================
     * 1) WHAT THE FIVE DIALOGS READ
     *
     * The supplies screen's own contract, plus the one thing it does not carry: today's date,
     * which the date field starts on. ClinicDialogs.ClinicData has exactly this method for the
     * same reason, so nothing new is being invented here — the lead's adapter needs one line.
     * ===================================================================================== */

    public interface Data extends SuppliesPage.Data {

        /** Today as ISO "2026-12-22" — the page's todayISO(), the same one ClinicDialogs.ClinicData has. */
        String todayIso();
    }

    /* =====================================================================================
     * 2) WHAT THE FIVE DIALOGS HAND BACK
     *
     * One method per save. Same shape as ClinicDialogs.Listener: the dialog collects the form,
     * the listener writes it. Nothing here touches the cloud, the file or the Store.
     * ===================================================================================== */

    public interface Listener {

        /** FORMS.supply — id is "" for «نقص جديد» and the item's id for «تعديل الصنف». */
        void onSaveSupply(SupplyDraft supply);

        /** FORMS.store — id is "" for «استور جديد» and the store's id for «تعديل الاستور». */
        void onSaveStore(StoreDraft store);

        /**
         * FORMS.storePay — the page's addStorePay: one storePays record AND one expense in
         * «خامات ومستلزمات» noted «دفعة لاستور …». Both are the listener's job, written once.
         */
        void onSaveStorePayment(StorePayDraft payment);

        /** ACTIONS.delStorePay — the payment and its expense go together. */
        void onDeleteStorePayment(String paymentId);

        /** FORMS.supplySettings — the order message text; "" means the page's default comes back. */
        void onSaveSupplySettings(String template);

        /** «فعّل تنبيهات الموبايل» — the page asks the browser for notification permission here. */
        void onAskSupplyNotifications();
    }

    /** A Listener with every method empty, for a caller that only handles one of the five. */
    public static class Adapter implements Listener {
        @Override
        public void onSaveSupply(SupplyDraft supply) {
        }

        @Override
        public void onSaveStore(StoreDraft store) {
        }

        @Override
        public void onSaveStorePayment(StorePayDraft payment) {
        }

        @Override
        public void onDeleteStorePayment(String paymentId) {
        }

        @Override
        public void onSaveSupplySettings(String template) {
        }

        @Override
        public void onAskSupplyNotifications() {
        }
    }

    /** «نقص جديد» / «تعديل الصنف». */
    public static final class SupplyDraft {
        /** "" = a new item (the page's addRec), otherwise the item being edited. */
        public final String id;
        public final String name;
        /** Math.max(1, …) — the page's qty rule. */
        public final int qty;
        public final String storeId;
        public final String note;

        public SupplyDraft(String id, String name, int qty, String storeId, String note) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.qty = qty;
            this.storeId = storeId == null ? "" : storeId;
            this.note = note == null ? "" : note;
        }
    }

    /** «استور جديد» / «تعديل الاستور». */
    public static final class StoreDraft {
        /** "" = a new store (the page's addRec), otherwise the store being edited. */
        public final String id;
        public final String name;
        /** Whitespace stripped, like the page's String(d.phone).replace(/\s/g, ''). */
        public final String phone;
        /** «كان عليا» — the old balance at the store, 0 when he leaves it empty. */
        public final double opening;

        public StoreDraft(String id, String name, String phone, double opening) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.phone = phone == null ? "" : phone;
            this.opening = opening;
        }
    }

    /** «دفعة» — one payment to a store. */
    public static final class StorePayDraft {
        public final String storeId;
        public final double amount;
        /** yyyy-mm-dd */
        public final String date;
        public final String note;

        public StorePayDraft(String storeId, double amount, String date, String note) {
            this.storeId = storeId == null ? "" : storeId;
            this.amount = amount;
            this.date = date == null ? "" : date;
            this.note = note == null ? "" : note;
        }
    }

    /* =====================================================================================
     * Strings, exactly as the page has them, his spellings included («مفيش», «اللي»).
     * ===================================================================================== */

    private static final String T_NEW_SUPPLY = "نقص جديد";
    private static final String T_EDIT_SUPPLY = "تعديل الصنف";
    private static final String T_NEW_STORE = "استور جديد";
    private static final String T_EDIT_STORE = "تعديل الاستور";
    private static final String T_PAY_PREFIX = "دفعة لـ ";
    private static final String T_PAYS_PREFIX = "دفعات ";
    private static final String T_SETTINGS = "إعدادات المستلزمات";

    private static final String PH_SUPPLY_NAME = "مثال: قفازات مقاس M";
    private static final String PH_NOTE = "اختياري";
    private static final String PH_STORE_NAME = "مثال: ديب دينت";
    private static final String PH_STORE_PHONE = "01xxxxxxxxx";
    private static final String PH_OPENING = "0";

    private static final String PH_DATE = "16/12/2026";
    private static final String DATE_BAD = "التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026";

    /** app.js:4185 */
    private static final String SUPPLY_EXPENSE_CAT = "خامات ومستلزمات";
    /** app.js:4186 */
    private static final String SUPPLY_TEMPLATE_DEFAULT = "مساء الخير، عايز أطلب:\n{items}\nشكرًا";

    private static final String HINT_STORE_OPENING =
            "«كان عليا» هو رصيدك القديم عند الاستور. أي دفعة بتسجلها من القسم ده بتتحسب في المصروفات لوحدها.";

    private static final String HINT_PAY_EXPENSE =
            "هتتسجل مصروف في «المصروفات» تحت «" + SUPPLY_EXPENSE_CAT + "» — مش محتاج تضيفها بإيدك.";

    private static final String HINT_PAYS_DELETE =
            "لو مسحت دفعة، المصروف اللي اتعمل معاها بيتمسح معاها — مش هيتحسب مرتين.";

    private static final String HINT_TEMPLATE =
            "اكتب {items} في المكان اللي عايز الأصناف تتحط فيه. الأصناف بتتكتب لوحدها سطر لكل واحد: «- الاسم × الكمية».";

    private static final String CONFIRM_DELETE_PAY = "تحذف الدفعة دي والمصروف اللي اتعمل معاها؟";

    /* =====================================================================================
     * 3) ENTRY POINTS — one per Actions method on SuppliesTab
     * ===================================================================================== */

    /** Actions.newSupply — «+ نقص جديد». */
    public static void showNewSupply(Activity activity, Data data, Listener listener) {
        showSupply(activity, data, listener, null);
    }

    /** Actions.editItem(itemId) — the pencil on an item. */
    public static void showEditSupply(Activity activity, Data data, Listener listener, String itemId) {
        showSupply(activity, data, listener, itemId);
    }

    /** Actions.newStore — «استور جديد» / «+ استور جديد» / the «+ استور» inside إعدادات المستلزمات. */
    public static void showNewStore(Activity activity, Data data, Listener listener) {
        showStore(activity, data, listener, null);
    }

    /** Actions.editStore(storeId) — the pencil on a store. */
    public static void showEditStore(Activity activity, Data data, Listener listener, String storeId) {
        showStore(activity, data, listener, storeId);
    }

    /** Actions.newStorePayment(storeId) — «+ دفعة» on a store. */
    public static void showStorePayment(Activity activity, Data data, Listener listener, String storeId) {
        if (findStore(data, storeId) == null) {
            return;   // the page's storePayModal does nothing for a store that is no longer there
        }
        buildAndShow(activity, payTitle(storeName(data, storeId)),
                payBody(activity, data, listener, storeId));
    }

    /** Actions.openStorePayments(storeId) — «الدفعات (n)». */
    public static void showStorePayments(Activity activity, Data data, Listener listener, String storeId) {
        if (findStore(data, storeId) == null) {
            return;   // the page's storeLogModal does nothing for a store that is no longer there
        }
        buildAndShow(activity, paysTitle(storeName(data, storeId)),
                paysBody(activity, data, listener, storeId));
    }

    /** Actions.openSupplySettings — the gear in the page header. */
    public static void showSupplySettings(Activity activity, Data data, Listener listener) {
        buildAndShow(activity, T_SETTINGS, settingsBody(activity, data, listener));
    }

    private static void showSupply(Activity a, Data data, Listener l, String itemId) {
        // The page's supplyModal opens with the stores first: no store at all → «ضيف استور الأول»
        // and straight into «استور جديد» (app.js:4386).
        if (stores(data).isEmpty()) {
            toast(a, "ضيف استور الأول");
            showStore(a, data, l, null);
            return;
        }
        // supplyById(id) returns null for an id that is no longer there, and the page then shows
        // the blank «نقص جديد» form — same here, so a stale id can never edit the wrong item.
        SuppliesPage.SupplyItem item = itemId == null || itemId.isEmpty() ? null : findItem(data, itemId);
        buildAndShow(a, item == null ? T_NEW_SUPPLY : T_EDIT_SUPPLY, supplyBody(a, data, l, item));
    }

    private static void showStore(Activity a, Data data, Listener l, String storeId) {
        SuppliesPage.Store store = storeId == null || storeId.isEmpty() ? null : findStore(data, storeId);
        buildAndShow(a, store == null ? T_NEW_STORE : T_EDIT_STORE, storeBody(a, data, l, store));
    }

    private static String payTitle(String storeName) {
        return T_PAY_PREFIX + storeName;
    }

    private static String paysTitle(String storeName) {
        return T_PAYS_PREFIX + storeName;
    }

    /* =====================================================================================
     * 4) DIALOG 1 — «نقص جديد» / «تعديل الصنف» (the page's supplyModal, app.js:4385)
     *
     *   1 اسم الصنف              placeholder «مثال: قفازات مقاس M»
     *   2 الكمية | الاستور        الكمية starts at 1; the select holds every store, the item's own
     *                            store when it has one, otherwise the first store (the page leaves
     *                            no option selected, so the browser picks the first)
     *   3 ملاحظات                placeholder «اختياري»
     *   4 حفظ · إلغاء
     * ===================================================================================== */

    private static View supplyBody(final Activity a, final Data data, final Listener listener,
                                   final SuppliesPage.SupplyItem item) {
        LinearLayout body = Skin.column(a);

        // 1) اسم الصنف
        final EditText name = Skin.input(a, PH_SUPPLY_NAME);
        name.setText(item == null ? "" : item.name);

        // 2) الكمية | الاستور
        final EditText qty = Skin.input(a, "");
        qty.setInputType(InputType.TYPE_CLASS_NUMBER);
        qty.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        qty.setText(String.valueOf(item == null ? 1 : (item.qty > 0 ? item.qty : 1)));

        final List<SuppliesPage.Store> list = stores(data);
        String[] names = new String[list.size()];
        int selected = 0;
        for (int i = 0; i < list.size(); i++) {
            SuppliesPage.Store s = list.get(i);
            names[i] = s.name;
            if (item != null && s.id.equals(item.storeId)) {
                selected = i;
            }
        }
        final Select store = select(a, names, selected);

        // 3) ملاحظات
        final EditText note = Skin.input(a, PH_NOTE);
        note.setText(item == null ? "" : item.note);

        body.addView(Skin.field(a, "اسم الصنف", name));
        body.addView(Skin.fieldRow(a, Skin.field(a, "الكمية", qty), Skin.field(a, "الاستور", store.view)));
        body.addView(Skin.field(a, "ملاحظات", note));

        // 4) حفظ · إلغاء
        LinearLayout foot = Skin.foot(a);
        TextView save = Skin.btnPrimary(a, "حفظ");
        TextView cancel = Skin.btnGhost(a, "إلغاء");
        foot.addView(save);
        foot.addView(cancel);
        body.addView(foot);

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String value = text(name);
                if (value.isEmpty()) {
                    toast(a, "اكتب اسم الصنف");
                    return;
                }
                // Math.max(1, Number(d.qty) || 1) — an empty box is one, and it never goes below one.
                int count = (int) Math.round(num(text(qty)));
                if (count < 1) {
                    count = 1;
                }
                String storeId = list.isEmpty() ? "" : list.get(store.index()).id;
                listener.onSaveSupply(new SupplyDraft(item == null ? "" : item.id, value, count, storeId, text(note)));
                dismiss(v);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(v);
            }
        });
        return body;
    }

    /* =====================================================================================
     * 5) DIALOG 2 — «استور جديد» / «تعديل الاستور» (the page's storeModal, app.js:4399)
     *
     *   1 اسم الاستور            «مثال: ديب دينت»
     *   2 رقم الواتساب | كان عليا كام   «01xxxxxxxxx» / «0», the phone written LTR like dir="ltr"
     *   3 the hint: «كان عليا» هو رصيدك القديم عند الاستور…
     *   4 حفظ · إلغاء
     * ===================================================================================== */

    private static View storeBody(final Activity a, final Data data, final Listener listener,
                                  final SuppliesPage.Store store) {
        LinearLayout body = Skin.column(a);

        // 1) اسم الاستور
        final EditText name = Skin.input(a, PH_STORE_NAME);
        name.setText(store == null ? "" : store.name);

        // 2) رقم الواتساب | كان عليا كام
        final EditText phone = Skin.input(a, PH_STORE_PHONE);
        phone.setInputType(InputType.TYPE_CLASS_PHONE);
        phone.setTextDirection(View.TEXT_DIRECTION_LTR);
        phone.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);   // dir="ltr" on the page
        phone.setText(store == null ? "" : store.phone);

        final EditText opening = Skin.input(a, PH_OPENING);
        opening.setInputType(InputType.TYPE_CLASS_NUMBER);          // the page's step="1"
        opening.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        opening.setText(store == null ? "" : number(store.opening));

        body.addView(Skin.field(a, "اسم الاستور", name));
        body.addView(Skin.fieldRow(a, Skin.field(a, "رقم الواتساب", phone),
                Skin.field(a, "كان عليا كام", opening)));

        // 3) the hint
        body.addView(Skin.hint(a, HINT_STORE_OPENING));

        // 4) حفظ · إلغاء
        LinearLayout foot = Skin.foot(a);
        TextView save = Skin.btnPrimary(a, "حفظ");
        TextView cancel = Skin.btnGhost(a, "إلغاء");
        foot.addView(save);
        foot.addView(cancel);
        body.addView(foot);

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String value = text(name);
                if (value.isEmpty()) {
                    toast(a, "اكتب اسم الاستور");
                    return;
                }
                // String(d.phone || '').replace(/\s/g, '') and Math.round(Number(d.opening) * 100) / 100
                String tel = text(phone).replaceAll("\\s+", "");
                double owed = round(num(text(opening)));
                listener.onSaveStore(new StoreDraft(store == null ? "" : store.id, value, tel, owed));
                dismiss(v);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(v);
            }
        });
        return body;
    }

    /* =====================================================================================
     * 6) DIALOG 3 — «دفعة لـ NAME» (the page's storePayModal, app.js:4418)
     *
     *   1 المبلغ | التاريخ      التاريخ starts at today, dd/mm/yyyy, the ISO value kept beside it
     *   2 ملاحظات              «اختياري»
     *   3 the hint: هتتسجل مصروف في «المصروفات» تحت «خامات ومستلزمات»…
     *   4 حفظ الدفعة · إلغاء
     * ===================================================================================== */

    private static View payBody(final Activity a, final Data data, final Listener listener,
                                final String storeId) {
        LinearLayout body = Skin.column(a);

        // 1) المبلغ | التاريخ
        final EditText amount = Skin.input(a, "");
        amount.setInputType(InputType.TYPE_CLASS_NUMBER);           // the page's step="1" min="1"
        amount.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        final DateField date = dateField(a, data.todayIso(), "التاريخ");

        // 2) ملاحظات
        final EditText note = Skin.input(a, PH_NOTE);

        body.addView(Skin.fieldRow(a, Skin.field(a, "المبلغ", amount), date.root));
        body.addView(Skin.field(a, "ملاحظات", note));

        // 3) the hint
        body.addView(Skin.hint(a, HINT_PAY_EXPENSE));

        // 4) حفظ الدفعة · إلغاء
        LinearLayout foot = Skin.foot(a);
        TextView save = Skin.btnPrimary(a, "حفظ الدفعة");
        TextView cancel = Skin.btnGhost(a, "إلغاء");
        foot.addView(save);
        foot.addView(cancel);
        body.addView(foot);

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                double value = round(num(text(amount)));
                if (value <= 0) {
                    toast(a, "اكتب المبلغ");
                    return;
                }
                // Nothing is written here: the listener writes the storePays record and its
                // expense together, once (the page's addStorePay).
                listener.onSaveStorePayment(new StorePayDraft(storeId, value, date.iso(), text(note)));
                dismiss(v);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(v);
            }
        });
        return body;
    }

    /* =====================================================================================
     * 7) DIALOG 4 — «دفعات NAME» (the page's storeLogModal, app.js:4433)
     *
     *   1 the three cells: كان عليا · دفعت · يتبقى (red when something is still owed)
     *   2 one line per payment: the amount, then «22/12/2026 · note», with the trash on its own line
     *   3 «مفيش دفعات مسجلة.» when there are none
     *   4 the hint: لو مسحت دفعة، المصروف اللي اتعمل معاها بيتمسح معاها…
     *   5 + دفعة جديدة · قفل
     * ===================================================================================== */

    private static View paysBody(final Activity a, final Data data, final Listener listener,
                                 final String storeId) {
        LinearLayout body = Skin.column(a);

        final LinearLayout host = Skin.column(a);
        body.addView(host);
        renderPays(a, data, listener, storeId, host);

        LinearLayout foot = Skin.foot(a);
        TextView add = Skin.btnPrimary(a, "+ دفعة جديدة");
        TextView close = Skin.btnGhost(a, "قفل");
        foot.addView(add);
        foot.addView(close);
        body.addView(foot);

        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // The page opens «دفعة» over the list and re-renders the list underneath.
                showStorePayment(a, data, new Adapter() {
                    @Override
                    public void onSaveStorePayment(StorePayDraft payment) {
                        listener.onSaveStorePayment(payment);
                        renderPays(a, data, listener, storeId, host);
                    }
                }, storeId);
            }
        });
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(v);
            }
        });
        return body;
    }

    /** The money card + the list + the hint. Rebuilt in place after a payment is added or deleted. */
    private static void renderPays(final Activity a, final Data data, final Listener listener,
                                   final String storeId, final LinearLayout host) {
        host.removeAllViews();
        SuppliesPage.Store store = findStore(data, storeId);
        if (store == null) {
            return;
        }

        // storeOpening / storePaid / storeLeft (app.js:4197-4199)
        List<SuppliesPage.StorePayment> pays = pays(data, storeId);
        double opening = round(store.opening);
        double paid = 0;
        for (int i = 0; i < pays.size(); i++) {
            paid += pays.get(i).amount;
        }
        paid = round(paid);
        double left = round(opening - paid);

        host.addView(moneyCard(a, opening, paid, left));

        if (pays.isEmpty()) {
            host.addView(Skin.smallMuted(a, "مفيش دفعات مسجلة."));
        } else {
            LinearLayout listBox = Skin.column(a, 8);   // .sup-list: gap 8, 10 above
            listBox.setPadding(0, Skin.dp(a, 10), 0, 0);
            for (int i = 0; i < pays.size(); i++) {
                final SuppliesPage.StorePayment pay = pays.get(i);
                listBox.addView(payRow(a, pay, listener, new Runnable() {
                    @Override
                    public void run() {
                        renderPays(a, data, listener, storeId, host);
                    }
                }));
            }
            host.addView(listBox);
        }

        host.addView(Skin.hint(a, HINT_PAYS_DELETE));
    }

    /** `.store-money` — three cells, gap 8, 10 above and 10 below (the modal adds margin-bottom). */
    private static View moneyCard(Activity a, double opening, double paid, double left) {
        LinearLayout card = Skin.equalRow(a, 8);   // .store-money: repeat(3,1fr)
        card.setPadding(0, Skin.dp(a, 10), 0, Skin.dp(a, 10));
        card.addView(moneyCell(a, "كان عليا", opening, false));
        card.addView(moneyCell(a, "دفعت", paid, false));
        card.addView(moneyCell(a, "يتبقى", left, left > 0.001));
        return card;
    }

    private static View moneyCell(Activity a, String label, double value, boolean due) {
        LinearLayout cell = Skin.column(a);
        cell.setBackground(Skin.rounded(a, com.drbadr.clinic.Skin.SURFACE2, com.drbadr.clinic.Skin.LINE, 12));
        int padH = Skin.dp(a, 10);
        cell.setPadding(padH, Skin.dp(a, 8), padH, Skin.dp(a, 8));

        TextView l = Skin.moneyLabel(a, label);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Skin.dp(a, 3);
        cell.addView(l, lp);

        TextView v = new TextView(a);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.2f);            // .95rem
        v.setTypeface(Skin.font(true));
        v.setGravity(Gravity.CENTER);
        v.setText(moneySpan(a, value, due ? com.drbadr.clinic.Skin.DANGER : com.drbadr.clinic.Skin.TEXT, 0.65f, true));   // b small = .62rem
        cell.addView(v);
        return cell;
    }

    /** `.sup-row` — the amount and its line, then the trash on the row under it (.sup-acts). */
    private static View payRow(final Activity a, final SuppliesPage.StorePayment pay,
                               final Listener listener, final Runnable afterDelete) {
        LinearLayout row = Skin.column(a);
        row.setBackground(Skin.rounded(a, com.drbadr.clinic.Skin.SURFACE2, com.drbadr.clinic.Skin.LINE, 12));
        int pad = Skin.dp(a, 10);
        row.setPadding(pad, pad, pad, pad);

        TextView amount = new TextView(a);
        amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.72f);      // .sup-id b = .92rem
        amount.setTypeface(Skin.font(true));
        amount.setGravity(Gravity.START);
        amount.setText(moneySpan(a, pay.amount, com.drbadr.clinic.Skin.TEXT, 0.8f, false));
        row.addView(amount);

        String note = pay.note == null ? "" : pay.note;
        TextView meta = Skin.supMeta(a, dmy(pay.date) + (note.isEmpty() ? "" : " · " + note));
        LinearLayout.LayoutParams metaLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metaLp.topMargin = Skin.dp(a, 2);
        row.addView(meta, metaLp);

        LinearLayout acts = Skin.row(a, 6);
        View trash = Skin.iconButton(a, "trash", 15);
        trash.setContentDescription("حذف الدفعة");
        trash.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // ACTIONS.delStorePay asks first, with exactly this sentence.
                new Sheet.Builder(a)
                        .setMessage(CONFIRM_DELETE_PAY)
                        .setPositiveButton(android.R.string.ok, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                listener.onDeleteStorePayment(pay.id);
                                afterDelete.run();
                            }
                        })
                        .setNegativeButton(android.R.string.cancel, null)
                        .show();
            }
        });
        acts.addView(trash);
        LinearLayout.LayoutParams actsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        actsLp.topMargin = Skin.dp(a, 6);
        row.addView(acts, actsLp);
        return row;
    }

    /* =====================================================================================
     * 8) DIALOG 5 — «إعدادات المستلزمات» (the page's supplySettingsModal, app.js:4455)
     *
     *   1 نص رسالة الطلب         a 6-line box holding the saved text, or the page's default:
     *                            «مساء الخير، عايز أطلب:» / {items} / «شكرًا»
     *   2 the hint: اكتب {items} في المكان اللي عايز الأصناف تتحط فيه…
     *   3 فعّل تنبيهات الموبايل · + استور
     *   4 حفظ · إلغاء
     * ===================================================================================== */

    private static View settingsBody(final Activity a, final Data data, final Listener listener) {
        LinearLayout body = Skin.column(a);

        // 1) نص رسالة الطلب — supplyTemplate() trims, and falls back to the default when empty.
        final EditText template = Skin.textarea(a, "");
        template.setText(templateText(data));
        template.setMinLines(6);                                    // the page's rows="6"

        body.addView(Skin.field(a, "نص رسالة الطلب", template));

        // 2) the hint
        body.addView(Skin.hint(a, HINT_TEMPLATE));

        // 3) فعّل تنبيهات الموبايل · + استور  (the page's .row.wrap with 10 above and below)
        LinearLayout actions = Skin.row(a, 8);
        actions.setPadding(0, Skin.dp(a, 10), 0, Skin.dp(a, 10));
        View bell = Skin.btnSoftSmWithIcon(a, "bell", "فعّل تنبيهات الموبايل");
        TextView plus = Skin.btnGhostSm(a, "+ استور");
        actions.addView(bell);
        actions.addView(plus);
        body.addView(actions);

        bell.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onAskSupplyNotifications();
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // The page opens «استور جديد» over the settings modal and keeps this one open.
                showNewStore(a, data, listener);
            }
        });

        // 4) حفظ · إلغاء
        LinearLayout foot = Skin.foot(a);
        TextView save = Skin.btnPrimary(a, "حفظ");
        TextView cancel = Skin.btnGhost(a, "إلغاء");
        foot.addView(save);
        foot.addView(cancel);
        body.addView(foot);

        save.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onSaveSupplySettings(text(template));
                dismiss(v);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dismiss(v);
            }
        });
        return body;
    }

    /** The page's supplyTemplate(): the saved text trimmed, or the default when it is empty. */
    private static String templateText(Data data) {
        String saved = data == null ? null : data.orderTemplate();
        if (saved == null) {
            return SUPPLY_TEMPLATE_DEFAULT;
        }
        String trimmed = saved.trim();
        return trimmed.isEmpty() ? SUPPLY_TEMPLATE_DEFAULT : trimmed;
    }

    /* =====================================================================================
     * 9) READING THE SCREEN'S DATA
     * ===================================================================================== */

    private static List<SuppliesPage.Store> stores(Data data) {
        List<SuppliesPage.Store> list = data == null ? null : data.stores();
        return list == null ? new ArrayList<SuppliesPage.Store>() : list;
    }

    private static SuppliesPage.Store findStore(Data data, String storeId) {
        if (storeId == null || storeId.isEmpty()) {
            return null;
        }
        List<SuppliesPage.Store> list = stores(data);
        for (int i = 0; i < list.size(); i++) {
            SuppliesPage.Store s = list.get(i);
            if (storeId.equals(s.id)) {
                return s;
            }
        }
        return null;
    }

    private static String storeName(Data data, String storeId) {
        SuppliesPage.Store s = findStore(data, storeId);
        return s == null ? "" : s.name;
    }

    private static SuppliesPage.SupplyItem findItem(Data data, String itemId) {
        List<SuppliesPage.SupplyItem> list = data == null ? null : data.supplies();
        if (list == null || itemId == null || itemId.isEmpty()) {
            return null;
        }
        for (int i = 0; i < list.size(); i++) {
            SuppliesPage.SupplyItem it = list.get(i);
            if (itemId.equals(it.id)) {
                return it;
            }
        }
        return null;
    }

    /**
     * storePays (app.js:4193): newest date first, and among the same day the newest written first.
     * SuppliesPage.StorePayment carries no createdAt, so same-day payments keep the order the
     * screen hands them in — the tie-break the page has is not available here.
     */
    private static List<SuppliesPage.StorePayment> pays(Data data, String storeId) {
        List<SuppliesPage.StorePayment> out = new ArrayList<SuppliesPage.StorePayment>();
        List<SuppliesPage.StorePayment> all = data == null ? null : data.storePays(storeId);
        if (all != null) {
            for (int i = 0; i < all.size(); i++) {
                SuppliesPage.StorePayment p = all.get(i);
                if (p != null && (storeId == null || storeId.equals(p.storeId))) {
                    out.add(p);
                }
            }
        }
        Collections.sort(out, new Comparator<SuppliesPage.StorePayment>() {
            @Override
            public int compare(SuppliesPage.StorePayment x, SuppliesPage.StorePayment y) {
                String a = x.date == null ? "" : x.date;
                String b = y.date == null ? "" : y.date;
                return b.compareTo(a);          // descending, like String(b.date).localeCompare(a.date)
            }
        });
        return out;
    }

    /* =====================================================================================
     * 10) THE MODAL SHELL — the same one ClinicDialogs uses
     *
     * scrim rgba(6,12,18,.5), card on the surface colour, 1px border, 20px top corners, padding
     * 18px, max-height 94% of the screen (the phone rule in styles.css:294), header = title + ✕,
     * and the body scrolls under the header.
     * ===================================================================================== */

    private static void buildAndShow(Activity a, String title, View body) {
        sheet(a, title, body).show();
    }

    private static Dialog sheet(final Activity a, String title, View body) {
        final Dialog dialog = new Dialog(a);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);   // the title lives in our own header row

        LinearLayout card = Skin.column(a);
        card.setBackground(Skin.sheetBg(a));
        int p = Skin.dp(a, 18);
        card.setPadding(p, p, p, p);

        LinearLayout head = Skin.row(a, 10);
        TextView h = Skin.h2(a, title);
        head.addView(h, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = Skin.glyphButton(a, "✕", 17.6f);
        close.setContentDescription("إغلاق");
        head.addView(close);
        card.addView(head);

        MaxHeightScrollView sc = new MaxHeightScrollView(a);
        sc.setMaxHeight((int) (screenHeight(a) * 0.94f) - p * 2 - Skin.dp(a, 40));
        sc.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        card.addView(sc);

        dialog.setContentView(card);
        body.setTag(dialog);   // so a save/cancel button can close its own dialog
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.dimAmount = 0.5f;
            w.setAttributes(lp);
        }

        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        return dialog;
    }

    /** A ScrollView that stops at a given height, the way `.modal-card` stops at 94dvh. */
    private static final class MaxHeightScrollView extends ScrollView {

        private int maxHeight = 0;

        MaxHeightScrollView(Context c) {
            super(c);
        }

        void setMaxHeight(int px) {
            maxHeight = px;
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int spec = heightMeasureSpec;
            if (maxHeight > 0) {
                int mode = MeasureSpec.getMode(heightMeasureSpec);
                int size = MeasureSpec.getSize(heightMeasureSpec);
                if (mode == MeasureSpec.UNSPECIFIED || size > maxHeight) {
                    spec = MeasureSpec.makeMeasureSpec(maxHeight, MeasureSpec.AT_MOST);
                }
            }
            super.onMeasure(widthMeasureSpec, spec);
        }
    }

    private static int screenHeight(Context c) {
        return c.getResources().getDisplayMetrics().heightPixels;
    }

    /** Closes the sheet that owns this button: the sheet tags its body with the Dialog. */
    private static void dismiss(View any) {
        View v = any;
        while (v != null) {
            Object tag = v.getTag();
            if (tag instanceof Dialog) {
                ((Dialog) tag).dismiss();
                return;
            }
            v = v.getParent() instanceof View ? (View) v.getParent() : null;
        }
    }

    private static void toast(Context c, String msg) {
        if (c != null) {
            Toast.makeText(c, msg, Toast.LENGTH_SHORT).show();
        }
    }

    private static String text(TextView v) {
        return v == null || v.getText() == null ? "" : v.getText().toString().trim();
    }

    /* =====================================================================================
     * 11) FORMATTERS — the page's own helpers
     * ===================================================================================== */

    /** The page's num(): strip everything but digits, dot and minus. */
    private static double num(String v) {
        if (v == null) {
            return 0;
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < v.length(); i++) {
            char ch = v.charAt(i);
            if ((ch >= '0' && ch <= '9') || ch == '.' || ch == '-') {
                b.append(ch);
            }
        }
        try {
            return Double.parseDouble(b.toString());
        } catch (Exception e) {
            return 0;
        }
    }

    private static double round(double v) {
        return Math.round(v * 100d) / 100d;
    }

    /** The page's plainMoney(): Latin digits, thousands separators, no currency. */
    private static String plainMoney(double v) {
        return String.format(Locale.US, "%,d", Math.round(v));
    }

    /** The page's money(): plainMoney + « ج.م». */
    private static String money(double v) {
        double r = round(v);
        String n = Math.abs(r - Math.round(r)) < 0.005
                ? String.format(Locale.US, "%,d", Math.round(r))
                : String.format(Locale.US, "%,.2f", r);
        return n + " ج.م";
    }

    /** A value inside a cell: bold number, «ج.م» smaller and muted, exactly like money(). */
    private static CharSequence moneySpan(Context c, double v, int valueColor, float smallFactor, boolean plain) {
        double r = round(v);
        String numText;
        if (plain || Math.abs(r - Math.round(r)) < 0.005) {
            numText = plainMoney(r);                        // plainMoney() — the .store-money cells
        } else {
            numText = String.format(Locale.US, "%,.2f", r); // money() keeps the piastres
        }
        String suffix = " ج.م";
        SpannableString s = new SpannableString(numText + suffix);
        s.setSpan(new ForegroundColorSpan(valueColor), 0, numText.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new RelativeSizeSpan(smallFactor), numText.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new ForegroundColorSpan(com.drbadr.clinic.Skin.MUTED), numText.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** A number typed into a field: no separators, no trailing .0 — like the page's inputs. */
    private static String number(double v) {
        if (Math.abs(v - Math.round(v)) < 0.005) {
            return String.valueOf(Math.round(v));
        }
        return String.valueOf(round(v));
    }

    private static String pad(int n) {
        return n < 10 ? "0" + n : String.valueOf(n);
    }

    /** The page's dmy(): ISO → 22/12/2026. */
    private static String dmy(String iso) {
        String s = iso == null ? "" : iso;
        if (s.length() < 10) {
            return "";
        }
        return s.substring(8, 10) + "/" + s.substring(5, 7) + "/" + s.substring(0, 4);
    }

    /** The page's parseDMY(): day/month/year → ISO, or null when it isn't a real date. */
    private static String parseDmy(String txt) {
        if (txt == null) {
            return null;
        }
        String s = txt.trim();
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            b.append(ch == '-' || ch == '.' ? '/' : ch);
        }
        String[] parts = b.toString().split("/");
        if (parts.length != 3) {
            return null;
        }
        try {
            int d = Integer.parseInt(parts[0].trim());
            int m = Integer.parseInt(parts[1].trim());
            int y = Integer.parseInt(parts[2].trim());
            if (d < 1 || d > 31 || m < 1 || m > 12 || y < 2000 || y > 2100) {
                return null;
            }
            Calendar cal = Calendar.getInstance();
            cal.clear();
            cal.set(y, m - 1, d);
            if (cal.get(Calendar.DAY_OF_MONTH) != d || cal.get(Calendar.MONTH) != m - 1) {
                return null;
            }
            return y + "-" + pad(m) + "-" + pad(d);
        } catch (Exception e) {
            return null;
        }
    }

    /* ---------------------------------------------------------------------------------
     * Date field — «التاريخ». The page's dateFieldHTML: a text box written day/month/year in
     * Latin digits, LTR, with the real ISO value kept beside it. On leaving the box the text is
     * parsed; anything that isn't a real date puts the previous date back and says
     * «التاريخ بالشكل ده: يوم/شهر/سنة مثال 16/12/2026».
     * --------------------------------------------------------------------------------- */
    private static final class DateField {

        LinearLayout root;
        EditText input;
        private String iso;

        /** The value the form saves: whatever is typed if it parses, otherwise the last good date. */
        String iso() {
            String parsed = parseDmy(text(input));
            if (parsed != null) {
                iso = parsed;
            }
            return iso;
        }

        void setIso(String value) {
            iso = value == null ? "" : value;
            input.setText(dmy(iso));
        }
    }

    private static DateField dateField(Activity a, String iso, String label) {
        final DateField f = new DateField();
        f.iso = iso == null ? "" : iso;
        f.input = Skin.input(a, PH_DATE);
        f.input.setInputType(InputType.TYPE_CLASS_NUMBER);
        f.input.setKeyListener(DigitsKeyListener.getInstance("0123456789/-."));
        f.input.setTextDirection(View.TEXT_DIRECTION_LTR);
        f.input.setGravity(Gravity.LEFT | Gravity.CENTER_VERTICAL);   // dir="ltr" on the page
        f.input.setText(dmy(f.iso));
        f.root = Skin.field(a, label, f.input);
        f.input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override
            public void onFocusChange(View v, boolean hasFocus) {
                f.input.setBackground(Skin.inputBg(v.getContext(), hasFocus));
                if (hasFocus) {
                    return;
                }
                String parsed = parseDmy(text(f.input));
                if (parsed == null) {
                    toast(Skin.activityOf(f.input), DATE_BAD);
                    f.input.setText(dmy(f.iso));
                    return;
                }
                f.iso = parsed;
                f.input.setText(dmy(parsed));
            }
        });
        return f;
    }

    /* ---------------------------------------------------------------------------------
     * Select — every <select> in these five screens. The page's select is the browser's own
     * control inside the form box; here the box is drawn the same and the list opens on tap.
     * --------------------------------------------------------------------------------- */
    private static final class Select {

        final TextView view;
        private String[] items;
        private int selected;

        Select(TextView view) {
            this.view = view;
        }

        int index() {
            if (items == null || items.length == 0) {
                return -1;
            }
            return Math.max(0, Math.min(selected, items.length - 1));
        }

        String value() {
            if (items == null || items.length == 0) {
                return "";
            }
            return items[index()];
        }

        void setItems(String[] values, int select) {
            items = values;
            selected = select;
            view.setText(value());
        }
    }

    private static Select select(final Activity a, String[] items, int selected) {
        final Select s = new Select(Skin.inputLike(a, ""));
        s.setItems(items, selected);
        s.view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String[] values = s.items == null ? new String[0] : s.items;
                new Sheet.Builder(a)
                        .setItems(values, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialog, int which) {
                                s.selected = which;
                                s.view.setText(s.value());
                            }
                        })
                        .show();
            }
        });
        return s;
    }

    /* =====================================================================================
     * 12) SKIN STUBS
     *
     * This is the only block in the file that touches styling, and every method here is one
     * helper the lead replaces with the project's Skin.java call. The names and the token values
     * are the same ones ClinicDialogs.Skin uses, so the swap is the same edit in both files:
     *
     *   field()        → the project's form field wrapper        (.field)
     *   fieldRow()     → two fields in one row                   (.field-row — one column on phones)
     *   input()        → a form input                            (.field input)
     *   textarea()     → the multi-line input                     (.field textarea)
     *   inputLike()    → a box that looks like an input           (a <select>)
     *   btnPrimary()   → the teal button                          (.btn)
     *   btnGhost()     → the white button                         (.btn.ghost)
     *   btnGhostSm()   → the small white button                    (.btn.ghost.sm)
     *   btnSoftSmWithIcon() → the soft small button with an icon   (.btn.soft.sm)
     *   icon()         → the app's line icon set                   (icon(name, size))
     *   iconButton()   → an icon on its own tap target              (.icon-btn)
     *   sheetBg()      → the modal card background                  (.modal-card)
     *   moneyLabel()   → a .store-money label                       (.store-money span)
     *   supMeta()      → the small line under a payment             (.sup-id small)
     * ===================================================================================== */

    static final class Skin {

        /* --- radii --- */
        static final float R_SM = 10f;
        static final float R_BTN = 12f;
        static final float R_SHEET = 20f;
        static final float R_INPUT = 11f;

        /* --- type scale: CSS px at 1x, so the same number in sp --- */
        static final float T_BODY = 15f;
        static final float T_SMALL = 13.12f;    // .82rem
        static final float T_SMALL2 = 12.48f;   // .78rem
        static final float T_HINT = 12.48f;     // .hint = .78rem
        static final float T_BTN = 14.72f;      // .92rem
        static final float T_H2 = 16.8f;        // 1.05rem

        static int dp(Context c, float v) {
            return Math.round(v * c.getResources().getDisplayMetrics().density);
        }

        static Activity activityOf(View v) {
            Context c = v.getContext();
            while (c instanceof android.content.ContextWrapper) {
                if (c instanceof Activity) {
                    return (Activity) c;
                }
                c = ((android.content.ContextWrapper) c).getBaseContext();
            }
            return null;
        }

        /** Cairo 400/700 in the real app; the platform falls back if the family is absent. */
        static Typeface font(boolean bold) {
            return Typeface.create("cairo", bold ? Typeface.BOLD : Typeface.NORMAL);
        }

        static GradientDrawable rounded(Context c, int fill, int stroke, float radiusDp) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setColor(fill);
            d.setCornerRadius(dp(c, radiusDp));
            if (stroke != 0) {
                d.setStroke(1, stroke);
            }
            return d;
        }

        static GradientDrawable sheetBg(Context c) {
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.RECTANGLE);
            d.setColor(com.drbadr.clinic.Skin.SURFACE);
            d.setStroke(1, com.drbadr.clinic.Skin.LINE);
            d.setCornerRadii(new float[]{dp(c, R_SHEET), dp(c, R_SHEET), 0, 0, 0, 0,
                    dp(c, R_SHEET), dp(c, R_SHEET)});
            return d;
        }

        static GradientDrawable inputBg(Context c, boolean focused) {
            return rounded(c, focused ? com.drbadr.clinic.Skin.SURFACE : com.drbadr.clinic.Skin.SURFACE2, focused ? com.drbadr.clinic.Skin.PRIMARY : com.drbadr.clinic.Skin.LINE, R_INPUT);
        }

        /* --- layout --- */

        static Stack column(Context c) {
            return new Stack(c, LinearLayout.VERTICAL, 0, false);
        }

        static Stack column(Context c, int gapDp) {
            return new Stack(c, LinearLayout.VERTICAL, gapDp, false);
        }

        static Stack row(Context c, int gapDp) {
            return new Stack(c, LinearLayout.HORIZONTAL, gapDp, false);
        }

        /** Equal columns, like the page's `grid-template-columns:repeat(n,1fr)` — .store-money. */
        static Stack equalRow(Context c, int gapDp) {
            return new Stack(c, LinearLayout.HORIZONTAL, gapDp, true);
        }

        /** `.field` — label above the control, 12px under the whole field. */
        static LinearLayout field(Context c, String label, View control) {
            Stack box = new Stack(c, LinearLayout.VERTICAL, 0, false);
            box.setPadding(0, 0, 0, dp(c, 12));
            TextView l = new TextView(c);
            l.setText(label);
            l.setTextColor(com.drbadr.clinic.Skin.MUTED);
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_SMALL);
            l.setTypeface(font(true));
            l.setPadding(0, 0, 0, dp(c, 5));
            l.setGravity(Gravity.START);
            box.addView(l);
            box.addView(control);
            return box;
        }

        /** `.field-row` — two fields. The page collapses this to one column at ≤900px. */
        static LinearLayout fieldRow(Context c, View a, View b) {
            Stack box = new Stack(c, LinearLayout.VERTICAL, 0, false);
            box.addView(a);
            box.addView(b);
            return box;
        }

        /** `.modal-foot` — equal buttons, 8 apart, 16 above. */
        static LinearLayout foot(Context c) {
            Stack box = new Stack(c, LinearLayout.HORIZONTAL, 8, true);
            box.setPadding(0, dp(c, 16), 0, 0);
            return box;
        }

        /* --- inputs --- */

        static EditText input(Context c, String hint) {
            EditText e = new EditText(c);
            e.setBackground(inputBg(c, false));
            e.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            e.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_BODY);
            e.setTextColor(com.drbadr.clinic.Skin.TEXT);
            e.setHintTextColor(com.drbadr.clinic.Skin.MUTED);
            e.setTypeface(font(false));
            e.setHint(hint);
            e.setSingleLine(true);
            e.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            e.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG);
            e.setMinHeight(dp(c, 44));
            e.setFocusableInTouchMode(true);
            e.setOnFocusChangeListener(new View.OnFocusChangeListener() {
                @Override
                public void onFocusChange(View v, boolean hasFocus) {
                    v.setBackground(inputBg(v.getContext(), hasFocus));
                }
            });
            return e;
        }

        static EditText textarea(Context c, String hint) {
            EditText e = input(c, hint);
            e.setSingleLine(false);
            e.setGravity(Gravity.START | Gravity.TOP);
            e.setMinHeight(dp(c, 74));
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            return e;
        }

        /** A control that looks exactly like an input but isn't typed into (a select). */
        static TextView inputLike(Context c, String text) {
            TextView t = new TextView(c);
            t.setBackground(inputBg(c, false));
            t.setPadding(dp(c, 12), dp(c, 10), dp(c, 12), dp(c, 10));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_BODY);
            t.setTextColor(com.drbadr.clinic.Skin.TEXT);
            t.setTypeface(font(false));
            t.setText(text);
            t.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            t.setMinHeight(dp(c, 44));
            t.setClickable(true);
            return t;
        }

        /* --- text --- */

        static TextView h2(Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_H2);
            t.setTypeface(font(true));
            t.setTextColor(com.drbadr.clinic.Skin.TEXT);
            t.setGravity(Gravity.START);
            return t;
        }

        static TextView hint(Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_HINT);
            t.setTextColor(com.drbadr.clinic.Skin.MUTED);
            t.setTypeface(font(false));
            t.setGravity(Gravity.START);
            return t;
        }

        static TextView smallMuted(Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_SMALL2);
            t.setTextColor(com.drbadr.clinic.Skin.MUTED);
            t.setTypeface(font(false));
            t.setGravity(Gravity.START);
            return t;
        }

        /** `.store-money span` — .7rem, muted, centred, 3 above the value. */
        static TextView moneyLabel(Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.2f);
            t.setTextColor(com.drbadr.clinic.Skin.MUTED);
            t.setTypeface(font(false));
            t.setGravity(Gravity.CENTER);
            return t;
        }

        /** `.sup-id small` — .72rem, muted, 2 under the amount. */
        static TextView supMeta(Context c, String text) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.52f);
            t.setTextColor(com.drbadr.clinic.Skin.MUTED);
            t.setTypeface(font(false));
            t.setGravity(Gravity.START);
            return t;
        }

        /* --- buttons --- */

        private static TextView button(Context c, String text, int bg, int fg, int stroke,
                                       float sizeSp, float padH, float padV, float radius) {
            TextView t = new TextView(c);
            t.setText(text);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
            t.setTypeface(font(true));
            t.setTextColor(fg);
            t.setBackground(rounded(c, bg, stroke, radius));
            t.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            t.setFocusable(true);
            return t;
        }

        /** `.btn` — teal, white text, 14.72sp/600, padding 10×16, radius 12. */
        static TextView btnPrimary(Context c, String text) {
            return button(c, text, com.drbadr.clinic.Skin.PRIMARY, Color.WHITE, 0, T_BTN, 16, 10, R_BTN);
        }

        /** `.btn.ghost` — white with the hairline border. */
        static TextView btnGhost(Context c, String text) {
            return button(c, text, com.drbadr.clinic.Skin.SURFACE, com.drbadr.clinic.Skin.TEXT, com.drbadr.clinic.Skin.LINE, T_BTN, 16, 10, R_BTN);
        }

        /** `.btn.ghost.sm` — 13.12sp/600, padding 6×11, radius 10. */
        static TextView btnGhostSm(Context c, String text) {
            return button(c, text, com.drbadr.clinic.Skin.SURFACE, com.drbadr.clinic.Skin.TEXT, com.drbadr.clinic.Skin.LINE, T_SMALL, 11, 6, R_SM);
        }

        /** `.btn.soft.sm` with a leading icon — «فعّل تنبيهات الموبايل». */
        static LinearLayout btnSoftSmWithIcon(Context c, String iconName, String label) {
            Stack box = new Stack(c, LinearLayout.HORIZONTAL, 6, false);
            box.setBackground(rounded(c, com.drbadr.clinic.Skin.PRIMARY_WEAK, 0, R_SM));
            box.setPadding(dp(c, 11), dp(c, 6), dp(c, 11), dp(c, 6));
            box.setGravity(Gravity.CENTER);
            box.setClickable(true);
            box.setFocusable(true);
            box.addView(icon(c, iconName, 15));
            TextView t = new TextView(c);
            t.setText(label);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, T_SMALL);
            t.setTypeface(font(true));
            t.setTextColor(com.drbadr.clinic.Skin.PRIMARY_DARK);
            box.addView(t);
            return box;
        }

        /** `.icon-btn` — a text glyph button (the modal's ✕). */
        static TextView glyphButton(Context c, String glyph, float sizeSp) {
            TextView t = new TextView(c);
            t.setText(glyph);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
            t.setTextColor(com.drbadr.clinic.Skin.TEXT);
            t.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
            t.setBackground(rounded(c, Color.TRANSPARENT, 0, R_SM));
            t.setGravity(Gravity.CENTER);
            t.setClickable(true);
            return t;
        }

        /**
         * `icon(name, size)` — the app's line icons, 24×24, stroke 1.7, round caps.
         * «trash» is drawn here from the page's own path (app.js:207): M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13.
         * Every other name returns a spacer so the layout never shifts; swap this for the project's
         * icon set. «bell» is the only other one these dialogs ask for, and its path is
         * M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18c0-2-3-2-3-8.5 + M10.3 20.5a2 2 0 0 0 3.4 0.
         */
        static View icon(Context c, String name, float sizeDp) {
            if ("trash".equals(name)) {
                return new TrashIcon(c, dp(c, sizeDp));
            }
            View spacer = new View(c);
            spacer.setLayoutParams(new LinearLayout.LayoutParams(dp(c, sizeDp), dp(c, sizeDp)));
            return spacer;
        }

        /** `.icon-btn` around a line icon — the trash on a payment line. */
        static View iconButton(Context c, String name, float sizeDp) {
            Stack box = new Stack(c, LinearLayout.HORIZONTAL, 0, false);
            box.setPadding(dp(c, 6), dp(c, 6), dp(c, 6), dp(c, 6));
            box.setGravity(Gravity.CENTER);
            box.setClickable(true);
            box.addView(icon(c, name, sizeDp));
            return box;
        }

        /** A vertical/horizontal LinearLayout that applies the page's gaps and fills like flex. */
        static final class Stack extends LinearLayout {

            private final int gapPx;
            private final boolean equalShare;

            Stack(Context c, int orientation, int gapDp, boolean equalShare) {
                super(c);
                this.gapPx = dp(c, gapDp);
                this.equalShare = equalShare;
                setOrientation(orientation);
                setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            }

            @Override
            public void addView(View child) {
                ViewGroup.LayoutParams existing = child.getLayoutParams();
                LinearLayout.LayoutParams lp;
                if (existing instanceof LinearLayout.LayoutParams) {
                    lp = (LinearLayout.LayoutParams) existing;
                } else if (getOrientation() == VERTICAL) {
                    lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                } else if (equalShare) {
                    lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
                } else {
                    lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                }
                addView(child, lp);
            }

            @Override
            public void addView(View child, ViewGroup.LayoutParams params) {
                if (getChildCount() > 0 && gapPx > 0 && params instanceof LinearLayout.LayoutParams) {
                    LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) params;
                    if (getOrientation() == VERTICAL) {
                        lp.topMargin = gapPx;
                    } else {
                        lp.setMarginStart(gapPx);
                    }
                }
                super.addView(child, params);
            }
        }

        /** The page's trash icon, drawn from its own path: 24×24, stroke 1.7, round caps. */
        static final class TrashIcon extends View {

            private final Paint paint = new Paint();
            private final Path path = new Path();
            private final int size;

            TrashIcon(Context c, int sizePx) {
                super(c);
                size = sizePx;
                paint.setColor(com.drbadr.clinic.Skin.TEXT);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                paint.setStrokeWidth(sizePx * 1.7f / 24f);
                paint.setAntiAlias(true);
                float s = sizePx / 24f;
                path.moveTo(4 * s, 7 * s);
                path.lineTo(20 * s, 7 * s);
                path.moveTo(9.5f * s, 7 * s);
                path.lineTo(9.5f * s, 4.5f * s);
                path.lineTo(14.5f * s, 4.5f * s);
                path.lineTo(14.5f * s, 7 * s);
                path.moveTo(6.5f * s, 7 * s);
                path.lineTo(7.5f * s, 20 * s);
                path.lineTo(16.5f * s, 20 * s);
                path.lineTo(17.5f * s, 7 * s);
                setLayoutParams(new LinearLayout.LayoutParams(sizePx, sizePx));
            }

            @Override
            protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
                setMeasuredDimension(size, size);
            }

            @Override
            protected void onDraw(Canvas canvas) {
                canvas.drawPath(path, paint);
            }
        }
    }
}
