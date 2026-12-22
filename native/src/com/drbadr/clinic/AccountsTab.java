package com.drbadr.clinic;

/*
 * AccountsTab.java — شاشة «الحسابات والمديونيات» (#/accounts)
 *
 * Native Android port of Eslam's live clinic web app screen:
 *   https://3slambadr-svg.github.io/clinic-app/#/accounts
 * Values (colours, radii, paddings, type sizes, icon path data, strings) are taken from the
 * page's own styles.css / app.js and from the live render at 390px (22/12/2026), not eyeballed.
 *
 * Plain android.* SDK views only — no AppCompat, no AndroidX, no Material. Compiles against API 33.
 *
 * Screen order, top to bottom (identical to the page, nothing added, nothing reordered):
 *   1. page head   «الحسابات والمديونيات»            + button «+ تسجيل دفعة» on the start (left in RTL)
 *   1b. (only when the screen is opened as «مدفوعات النهاردة», the page's state.accFilter==='payments',
 *       which is where the home tile «محصّل النهاردة» lands): the filter bar — chip «مدفوعات النهاردة» +
 *       ghost «عرض الكل» — then the card «مدفوعات النهاردة (N)» with one bordered row per payment
 *       (name, «طريقة الدفع · ملاحظة», green amount pill, trash when can('delete')), the empty line
 *       «مفيش مدفوعات النهاردة.» when there are none, and the footer «إجمالي النهاردة: …».
 *       This section needs {@link TodayPayments} + {@link AccountsActions}; without them the screen
 *       renders exactly as the plain accounts page does.
 *   2. stats3      إجمالي المديونيات (danger) · متأخرين 7 يوم+ (warn) · محصّل الشهر ده (ok)
 *   3. card        «تنبيه المتأخرين» — red border, alert icon on its own line, muted explainer,
 *                  then one bordered row per late patient: avatar, name, «عليه N ج.م · آخر حركة dd/MM/yyyy ·
 *                  متأخر N يوم», then a green WhatsApp circle + teal «سداد».
 *   4. card        «كل الأرصدة» — on the phone the page turns this table into stacked cards
 *                  (thead hidden at <=560px), one card per patient: name, phone, red amount pill
 *                  (plus «بيتابع — مش مديونية» on its own line under the pill for follow-up balances),
 *                  «آخر حركة» date, and WhatsApp / «دفعة» / «ملف» pushed to the end (left in RTL).
 *                  With no balances the page prints the empty state «مفيش أرصدة مفتوحة. كل المرضى مسددين.»
 *
 * The shell (top bar, drawer, bottom bar) is NOT part of this file — the lead's shell owns it.
 * This view is the .view content column only, with the page's own .view padding 14 / 12.
 * The page reserves 104px at the bottom for the fixed bottom bar; the shell adds that.
 *
 * ── Helpers the lead swaps for Skin ───────────────────────────────────────────────────────────
 * Every colour comes from the Palette passed in; every radius, size and font weight comes from
 * the small helpers at the bottom (dp/sp/rounded/stroke/typeface/text/btn/ghostBtn/pill/icon).
 * If Skin.java already has these, replace the helper bodies with Skin calls — nothing else in the
 * file needs to change.
 */

// Add the project's own package line here (e.g. `package com.<lead>.clinicapp;`) above the imports.
// Everything in this file is package-relative, so no other change is needed.

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AccountsTab {

    private AccountsTab() {
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  DATA CONTRACT — everything this screen reads. No placeholder data lives in this file.
     *  The lead's repository implements these from the same Firestore data the web page reads.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public interface Data {
        /** The three summary strips. */
        Summary summary();

        /**
         * «تنبيه المتأخرين» rows: debts with no payment for at least {@link Summary#overdueDays()}
         * days (the clinic setting, 7 by default), most days late first.
         */
        List<LatePayer> latePayers();

        /** «كل الأرصدة» rows: every patient with a balance, biggest first (the page's own order). */
        List<Balance> balances();
    }

    public interface Summary {
        /**
         * «إجمالي المديونيات» — the page sums only debts that are NOT follow-up money:
         * {@code rows.filter(r -> r.bal > 0 && !inFollowup(r.p.id))}. Credits and follow-up
         * balances are left out. Whole pounds.
         */
        long totalDebt();

        /**
         * «27 مريض عليه فلوس» — patients with a debt that is NOT follow-up money
         * (the page counts `rows.filter(r -> r.bal > 0 && !inFollowup(r.p.id))`).
         */
        int patientsWithDebt();

        /** «11 في المتابعة» — follow-up debtors; the page hides this part when it is 0. */
        int inFollowUp();

        /** «متأخرين 7 يوم+» — late-payer count (same rows as {@link #latePayers()}). */
        int overdueCount();

        /** The clinic's own overdue setting, printed in «متأخرين N يوم+». The page defaults to 7. */
        int overdueDays();

        /** «محصّل الشهر ده» — payments collected this calendar month, whole pounds. */
        long monthCollected();

        /** «76 دفعة» — number of payments behind {@link #monthCollected()}. */
        int monthPayments();
    }

    public interface LatePayer {
        /** Patient id, passed straight back to the listener. */
        String patientId();

        /** Patient name exactly as stored («عبد الخالق محمد»). */
        String name();

        /** WhatsApp number as stored, digits only («01005385519»). May be empty. */
        String phone();

        /** Amount still owed, whole pounds. */
        long owed();

        /**
         * The phrase the page prints after the amount, already formatted:
         * «آخر حركة 04/12/2026», or «قفل المتابعة 04/12/2026» when the follow-up was closed
         * on the same day it started, or «آخر حركة —» when there is no movement.
         */
        String activityText();

        /** Days since the last payment («18»). */
        int daysLate();
    }

    public interface Balance {
        String patientId();

        String name();

        /** Digits only; may be empty (the page then shows no phone line). */
        String phone();

        /**
         * Balance in whole pounds. Positive = owed by the patient; negative = credit, which the
         * page prints as a green «له 500 ج.م» pill instead of the red «عليه» pill.
         */
        long owed();

        /** «آخر حركة» date as dd/MM/yyyy, or «—» when there is none. */
        String lastActivity();

        /**
         * True when the balance is follow-up money only — the page then prints
         * «بيتابع — مش مديونية» under the amount instead of counting it as a debt.
         */
        boolean followUpOnly();
    }

    /** Every tap on this screen. The lead owns what each one opens. */
    public interface Listener {
        /** «+ تسجيل دفعة» in the page head. */
        void onRecordPayment();

        /**
         * Green WhatsApp circle on a late row or a balance row. The page opens the clinic's
         * WhatsApp Business chat with the text already in the box, so open it with a message built
         * by {@link #whatsAppReminder(String, String, long)} — and mind the page's two amounts:
         * a «تنبيه المتأخرين» row uses the exact balance, a «كل الأرصدة» row uses the rounded one
         * ({@code Math.round(r.bal)}). The button is drawn only when the patient has a phone number.
         */
        void onWhatsApp(String patientId, String phone);

        /** Teal «سداد» on a late row, or «دفعة» on a balance row. */
        void onPayment(String patientId);

        /** «ملف» on a balance row — opens the patient file. */
        void onOpenFile(String patientId);
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  OPTIONAL CONTRACTS — implement them on the same objects you already pass in; nothing here
     *  is required, and the screen degrades to exactly the plain accounts page without them.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    /**
     * One row of «مدفوعات النهاردة». The page's row is
     * {@code db.payments.filter(p => p.date === today)}, newest {@code createdAt} first.
     */
    public interface TodayPayment {
        /** Payment id, passed straight back to {@link AccountsActions#onDeletePayment}. */
        String paymentId();

        String patientName();

        /** Payment method as stored; the page prints «كاش» when it is empty. */
        String method();

        /** May be empty; the page then prints the method alone. */
        String note();

        /** Amount paid, whole pounds. */
        long amount();
    }

    /**
     * The «مدفوعات النهاردة» view. Implement it on the same object as {@link Data} and pass
     * {@code showTodayPayments = true} to {@link #create(Context, Data, Listener, boolean, boolean)}.
     */
    public interface TodayPayments {
        /** The rows, newest first. */
        List<TodayPayment> todayPayments();

        /** «إجمالي النهاردة» — sum of every payment dated today, follow-ups included. */
        long todayTotal();

        /** {@code can('delete')}: the page draws the trash button only with that permission. */
        boolean canDeletePayments();
    }

    /**
     * The two taps the «مدفوعات النهاردة» view needs. Implement it on the same object as
     * {@link Listener}; the delete button only appears when {@link TodayPayments#canDeletePayments()}.
     */
    public interface AccountsActions {
        /** Trash on a payment row — the page's {@code delPayment}. */
        void onDeletePayment(String paymentId);

        /** «عرض الكل» in the filter bar — the page's {@code clearFilter}, back to the plain screen. */
        void onClearFilter();
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  PALETTE — exact values from the page's styles.css (light + [data-theme="dark"]).
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    static final class Palette {
        final int bg, surface, surface2, text, muted, line;
        final int primary, primary2, primaryWeak;
        final int danger, dangerWeak, dangerLine;
        final int warn, warnWeak, warnLine;
        final int ok, okWeak, okLine;
        final int wa;

        private Palette(int bg, int surface, int surface2, int text, int muted, int line,
                        int primary, int primary2, int primaryWeak,
                        int danger, int dangerWeak, int dangerLine,
                        int warn, int warnWeak, int warnLine,
                        int ok, int okWeak, int okLine, int wa) {
            this.bg = bg;
            this.surface = surface;
            this.surface2 = surface2;
            this.text = text;
            this.muted = muted;
            this.line = line;
            this.primary = primary;
            this.primary2 = primary2;
            this.primaryWeak = primaryWeak;
            this.danger = danger;
            this.dangerWeak = dangerWeak;
            this.dangerLine = dangerLine;
            this.warn = warn;
            this.warnWeak = warnWeak;
            this.warnLine = warnLine;
            this.ok = ok;
            this.okWeak = okWeak;
            this.okLine = okLine;
            this.wa = wa;
        }

        static Palette light() {
            return new Palette(
                    0xFFF4F6F8, // --bg
                    0xFFFFFFFF, // --surface
                    0xFFEEF2F5, // --surface-2
                    0xFF0F1B24, // --text
                    0xFF5C6B77, // --muted
                    0xFFDDE5EA, // --line
                    0xFF0D9488, // --primary
                    0xFF0F766E, // --primary-2
                    0xFFE2F5F2, // --primary-weak
                    0xFFD92D20, // --danger
                    0xFFFDECEA, // --danger-weak
                    0xFFDCA5A3, // .stat.danger border = color-mix(danger 35%, line)
                    0xFFB45309, // --warn
                    0xFFFEF3C7, // --warn-weak
                    0xFFCDAB90, // .stat.warn border = color-mix(warn 40%, line)
                    0xFF15803D, // --ok
                    0xFFE8F6EE, // --ok-weak
                    0xFFA1C7B6, // .stat.ok border = color-mix(ok 30%, line)
                    0xFF25D366  // .wa-btn
            );
        }

        static Palette dark() {
            return new Palette(
                    0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
                    0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E,
                    0xFFF97066, 0xFF331A18, 0xFF6F484D,
                    0xFFF5B54A, 0xFF2F2513, 0xFF786743,
                    0xFF4ADE80, 0xFF12281A, 0xFF306653,
                    0xFF1FA855   // [data-theme=dark] .wa-btn
            );
        }
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  ENTRY POINT
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    /** Light theme. */
    public static View create(Context ctx, Data data, Listener listener) {
        return create(ctx, data, listener, false);
    }

    /**
     * @param night true for the app's dark theme ([data-theme="dark"]); the page keeps every
     *              size, radius and spacing identical and only swaps colours.
     */
    public static View create(Context ctx, Data data, Listener listener, boolean night) {
        return create(ctx, data, listener, night, false);
    }

    /**
     * @param showTodayPayments true only when the screen was opened as «مدفوعات النهاردة»
     *                          (the page's {@code #/accounts?f=payments}, where the home tile
     *                          «محصّل النهاردة» lands). Needs {@link TodayPayments} on {@code data}.
     */
    public static View create(Context ctx, Data data, Listener listener, boolean night,
                              boolean showTodayPayments) {
        Palette p = night ? Palette.dark() : Palette.light();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(p.bg);
        // .view padding on the phone: 14px 12px 104px — the 104px bottom is the shell's bottom bar.
        root.setPadding(dp(ctx, 12), dp(ctx, 14), dp(ctx, 12), dp(ctx, 24));

        Summary s = data.summary();
        root.addView(pageHead(ctx, p, listener));
        if (showTodayPayments && data instanceof TodayPayments) {
            TodayPayments today = (TodayPayments) data;
            root.addView(filterBar(ctx, p, listener));
            root.addView(todayCard(ctx, p, today, listener));
        }
        root.addView(statsRow(ctx, p, s));
        List<LatePayer> late = data.latePayers();
        if (late != null && !late.isEmpty()) {
            root.addView(lateCard(ctx, p, late, s.overdueDays() > 0 ? s.overdueDays() : 7, listener));
        }
        List<Balance> balances = data.balances();
        // The page always prints this card, even when the table body is empty.
        root.addView(balancesCard(ctx, p, balances == null ? new ArrayList<Balance>() : balances,
                listener));
        return root;
    }

/* ── 1. page head ─────────────────────────────────────────────────────────────────────────────
 * .page-head{display:flex; align-items:center; gap:12px; margin-bottom:16px}
 * h1 17.6px/700 (page-head h1 1.1rem on the phone) · .btn 14.72px/600, pad 10/16, r12
 */
    private static View pageHead(Context ctx, Palette p, final Listener l) {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView h1 = text(ctx, "الحسابات والمديونيات", 17.6f, 700, p.text);
        h1.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams hp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(h1, hp);

        TextView btn = primaryButton(ctx, p, "+ تسجيل دفعة", 14.72f, 10, 16, 12);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onRecordPayment();
            }
        });
        LinearLayout.LayoutParams bp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMarginStart(dp(ctx, 12));
        head.addView(btn, bp);

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 16);
        head.setLayoutParams(lp);
        return head;
    }

/* ── 1b. «مدفوعات النهاردة» — the page's accFilter === 'payments' view ────────────────────────
 * .filter-bar{display:flex; align-items:center; gap:8px; margin-bottom:12px}
 * .chip{background:var(--primary-weak); color:var(--primary-2); border-radius:999px;
 *       padding:6px 12px; font-size:.82rem; font-weight:700}
 * then .card > h3 «مدفوعات النهاردة (N)» and one .list-item.list-row per payment.
 */
    private static View filterBar(Context ctx, Palette p, final Listener l) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.bottomMargin = dp(ctx, 12);
        bar.setLayoutParams(blp);

        TextView chip = text(ctx, "مدفوعات النهاردة", 13.12f, 700, p.primary2);
        chip.setGravity(Gravity.CENTER);
        chip.setBackground(strokeBg(ctx, p.primaryWeak, 999, Color.TRANSPARENT, 0));
        chip.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        bar.addView(chip);

        TextView all = ghostButton(ctx, p, "عرض الكل", 13.12f, 6, 11, 10);
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (l instanceof AccountsActions) {
                    ((AccountsActions) l).onClearFilter();
                }
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMarginStart(dp(ctx, 8));
        bar.addView(all, alp);
        return bar;
    }

    private static View todayCard(Context ctx, Palette p, TodayPayments data, final Listener l) {
        List<TodayPayment> rows = data.todayPayments();
        if (rows == null) {
            rows = new ArrayList<TodayPayment>();
        }
        final boolean canDelete = data.canDeletePayments() && l instanceof AccountsActions;

        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(strokeBg(ctx, p.surface, 16, p.line, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        card.setElevation(dp(ctx, 1));

        TextView title = text(ctx, "مدفوعات النهاردة (" + rows.size() + ")", 16.32f, 700, p.text);
        title.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(ctx, 7);
        card.addView(title, tlp);

        if (rows.isEmpty()) {
            TextView none = text(ctx, "مفيش مدفوعات النهاردة.", 13.12f, 400, p.muted);
            card.addView(none);
        } else {
            for (int i = 0; i < rows.size(); i++) {
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) {
                    rlp.topMargin = dp(ctx, 8); // .list-item + .list-item{margin-top:8px}
                }
                card.addView(todayRow(ctx, p, rows.get(i), canDelete, l), rlp);
            }
        }

        // <p class="small" style="margin-top:10px">إجمالي النهاردة: <b>money</b></p>
        LinearLayout foot = new LinearLayout(ctx);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        foot.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        foot.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.topMargin = dp(ctx, 10);
        foot.addView(text(ctx, "إجمالي النهاردة:", 13.12f, 400, p.text));
        LinearLayout money = moneyInline(ctx, p, data.todayTotal(), p.text);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.setMarginStart(dp(ctx, 5));
        foot.addView(money, mlp);
        card.addView(foot, flp);
        return card;
    }

    /** One payment: name + «طريقة الدفع · ملاحظة» on the start, green amount pill + trash on the end. */
    private static View todayRow(Context ctx, Palette p, final TodayPayment row, boolean canDelete,
                                 final Listener l) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setBackground(strokeBg(ctx, p.surface, 14, p.line, 1));
        box.setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));

        LinearLayout who = new LinearLayout(ctx);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView name = text(ctx, row.patientName(), 15.2f, 700, p.text);
        name.setLineSpacing(0f, 1.4f);
        who.addView(name);
        String method = row.method() == null || row.method().trim().isEmpty()
                ? "كاش" : row.method().trim();
        String note = row.note() == null ? "" : row.note().trim();
        TextView detail = text(ctx, method + (note.isEmpty() ? "" : " · " + note), 12.5f, 400,
                p.muted);
        detail.setLineSpacing(0f, 1.4f);
        who.addView(detail);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp.setMarginStart(dp(ctx, 12));
        box.addView(who, wlp);

        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.addView(moneyPill(ctx, p, null, row.amount(), true));
        if (canDelete) {
            LinearLayout trash = new LinearLayout(ctx);
            trash.setGravity(Gravity.CENTER);
            trash.setBackground(strokeBg(ctx, Color.TRANSPARENT, 10, Color.TRANSPARENT, 0));
            trash.setPadding(dp(ctx, 6), dp(ctx, 6), dp(ctx, 6), dp(ctx, 6));
            trash.setClickable(true);
            trash.setFocusable(true);
            trash.setContentDescription("احذف الدفعة");
            trash.addView(new IconView(ctx, Icons.TRASH, 15, p.text, false));
            trash.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    ((AccountsActions) l).onDeletePayment(row.paymentId());
                }
            });
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.setMarginStart(dp(ctx, 6)); // .row-acts{gap:6px}
            acts.addView(trash, tlp);
        }
        box.addView(acts);
        return box;
    }

/* ── 2. the three summary strips ──────────────────────────────────────────────────────────────
 * .grid.stats3{grid-template-columns:repeat(3,minmax(0,1fr)); gap:8px}
 * .stat{padding:10px 9px; border:1px solid; border-radius:16px}
 * .lbl .66rem/400 muted · .val 1.02rem/800 (danger tint: red) · .hint .62rem/400 muted
 */
    private static View statsRow(Context ctx, Palette p, Summary s) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        // .grid has no margin of its own; the next card carries its own 14px.
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        String debtHint = s.patientsWithDebt() + " مريض عليه فلوس"
                + (s.inFollowUp() > 0 ? " · " + s.inFollowUp() + " في المتابعة" : "");
        int overdueDays = s.overdueDays() > 0 ? s.overdueDays() : 7;
        View a = statTile(ctx, p, "إجمالي المديونيات", money(s.totalDebt()), true, debtHint,
                p.dangerWeak, p.dangerLine, p.danger);
        View b = statTile(ctx, p, "متأخرين " + overdueDays + " يوم+",
                String.valueOf(s.overdueCount()), false,
                "محتاجين تنبيه", p.warnWeak, p.warnLine, p.text);
        View c = statTile(ctx, p, "محصّل الشهر ده", money(s.monthCollected()), true,
                s.monthPayments() + " دفعة", p.okWeak, p.okLine, p.text);

        row.addView(a, weightParams(ctx, 0));
        row.addView(b, weightParams(ctx, 8));
        row.addView(c, weightParams(ctx, 8));
        return row;
    }

    private static LinearLayout.LayoutParams weightParams(Context ctx, int startGapDp) {
        // MATCH_PARENT في الطول عشان التلاتة يبقوا بنفس الارتفاع لما نص الكلام ياخد سطرين
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        lp.setMarginStart(dp(ctx, startGapDp));
        return lp;
    }

    /**
     * One strip. {@code withCurrency} prints «25,750 ج.م»; the plain count («15») has no unit.
     * {@code valueColor} is the danger red for the debt tile and the normal text colour otherwise.
     */
    private static View statTile(Context ctx, Palette p, String label, String value,
                                 boolean withCurrency, String hint,
                                 int bg, int border, int valueColor) {
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        t.setBackground(strokeBg(ctx, bg, 16, border, 1));
        t.setElevation(dp(ctx, 1)); // .stat{box-shadow:var(--shadow)}
        t.setPadding(dp(ctx, 9), dp(ctx, 10), dp(ctx, 9), dp(ctx, 10));

        TextView lbl = text(ctx, label, 10.56f, 400, p.muted);
        lbl.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.bottomMargin = dp(ctx, 3);
        t.addView(lbl, llp);

        LinearLayout val = new LinearLayout(ctx);
        val.setOrientation(LinearLayout.HORIZONTAL);
        val.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        val.setBaselineAligned(true); // .stat .val{align-items:baseline}
        // .stat .val{font-weight:800}, but .money{font-weight:700} — a count keeps the 800.
        TextView amount = text(ctx, value, 16.32f, withCurrency ? 700 : 800, valueColor);
        amount.setTextDirection(View.TEXT_DIRECTION_LTR);
        amount.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        amount.setFontFeatureSettings("tnum"); // .money{font-variant-numeric:tabular-nums}
        amount.setLineSpacing(0f, 1.2f);
        val.addView(amount);
        if (withCurrency) {
            TextView cur = text(ctx, "ج.م", 9.92f, 800, p.muted);
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            cp.setMarginStart(dp(ctx, 4)); // .grid.stats3 .val{gap:2px} + small{margin-inline-start:2px}
            val.addView(cur, cp);
        }
        t.addView(val);

        TextView h = text(ctx, hint, 9.92f, 400, p.muted);
        h.setLineSpacing(0f, 1.25f);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = dp(ctx, 2);
        t.addView(h, hlp);
        return t;
    }

/* ── 3. «تنبيه المتأخرين» card ────────────────────────────────────────────────────────────────
 * .card{margin-top:14px; border:1px solid var(--danger); border-radius:16px; padding:16px}
 * h3 16.32px/700 with the 18px alert icon on its own line above it (.ic-svg{display:block})
 * p.small.muted 13.12px/400 · rows = .list-item.acc-item
 */
    private static View lateCard(Context ctx, Palette p, List<LatePayer> rows, int overdueDays,
                                 final Listener l) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(strokeBg(ctx, p.surface, 16, p.danger, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        card.setElevation(dp(ctx, 1));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 14);
        card.setLayoutParams(lp);

        // h3: icon block, then the title under it, both on the start (right) side.
        LinearLayout h3 = new LinearLayout(ctx);
        h3.setOrientation(LinearLayout.VERTICAL);
        h3.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18));
        h3.addView(new IconView(ctx, Icons.ALERT, 18, p.text, false), ilp);
        TextView title = text(ctx, "تنبيه المتأخرين", 16.32f, 700, p.text);
        title.setLineSpacing(0f, 1.3f);
        h3.addView(title);
        LinearLayout.LayoutParams h3lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        h3lp.bottomMargin = dp(ctx, 7);
        card.addView(h3, h3lp);

        TextView note = text(ctx,
                "دي مديونيات عدّى عليها " + overdueDays + " يوم من غير سداد. التنبيه بيتكرر كل "
                        + overdueDays + " يوم لحد السداد.",
                13.12f, 400, p.muted);
        note.setLineSpacing(0f, 1.6f);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.bottomMargin = dp(ctx, 8);
        card.addView(note, nlp);

        for (int i = 0; i < rows.size(); i++) {
            View row = lateRow(ctx, p, rows.get(i), l);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                rlp.topMargin = dp(ctx, 8); // .list-item + .list-item{margin-top:8px}
            }
            card.addView(row, rlp);
        }
        return card;
    }

    /** One late patient: avatar + name + «عليه N ج.م · آخر حركة … · متأخر N يوم», then the buttons. */
    private static View lateRow(Context ctx, Palette p, final LatePayer row, final Listener l) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(strokeBg(ctx, p.surface, 14, p.line, 1));
        box.setPadding(dp(ctx, 12), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12));

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        top.setGravity(Gravity.CENTER_VERTICAL);

        top.addView(avatar(ctx, p, row.name()));

        LinearLayout who = new LinearLayout(ctx);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView name = text(ctx, row.name(), 15.2f, 700, p.text);
        name.setLineSpacing(0f, 1.35f);
        name.setMaxLines(2);
        name.setEllipsize(TextUtils.TruncateAt.END);
        who.addView(name);

        // سطرين متعمدين بدل سطر واحد بيتقطع: المبلغ + المتأخر فوق، وآخر حركة تحت.
        // السطر الواحد كان بيرمي «يوم» لوحدها و«18» على حرف الشمال.
        TextView due = text(ctx, "", 12.5f, 400, p.muted);
        due.setText(dueAmountLine(ctx, p, row.owed(), row.daysLate()));
        due.setMaxLines(1);
        due.setEllipsize(TextUtils.TruncateAt.END);
        due.setLineSpacing(0f, 1.4f);
        who.addView(due);

        TextView act = text(ctx, row.activityText(), 12.5f, 400, p.muted);
        act.setMaxLines(1);
        act.setEllipsize(TextUtils.TruncateAt.END);
        act.setLineSpacing(0f, 1.4f);
        who.addView(act);
        LinearLayout.LayoutParams wlp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp.setMarginStart(dp(ctx, 12));
        top.addView(who, wlp);
        box.addView(top);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        if (hasWhatsApp(row.phone())) {
            actions.addView(whatsAppButton(ctx, p, row.phone(), row.patientId(), l));
        }

        TextView pay = primaryButton(ctx, p, "سداد", 13.12f, 6, 11, 10);
        pay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onPayment(row.patientId());
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMarginStart(dp(ctx, 8));
        actions.addView(pay, plp);

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(ctx, 8);
        box.addView(actions, alp);
        return box;
    }

    /**
     * سطر المبلغ: «عليه 2,400 ج.م · متأخر 18 يوم» — الأحمر للمبلغ والمتأخر، و«ج.م» أصغر وباهت
     * زي <small class="muted"> في الصفحة. آخر حركة بقت في سطر تاني لوحدها.
     */
    private static CharSequence dueAmountLine(Context ctx, Palette p, long owed, int daysLate) {
        String amount = money(owed);
        String s = "عليه " + amount + " ج.م · متأخر " + daysLate + " يوم";
        int dueEnd = "عليه ".length() + amount.length();
        int curEnd = dueEnd + " ج.م".length();
        SpannableString sp = new SpannableString(s);
        sp.setSpan(new ForegroundColorSpan(p.danger), 0, dueEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new StyleSpan(Typeface.BOLD), 0, dueEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // <small> جوّه سطر 12.5px: 12.5 x .8333 = 10.4px
        sp.setSpan(new AbsoluteSizeSpan(Math.round(10.42f), true), dueEnd, curEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new ForegroundColorSpan(p.muted), dueEnd, curEnd,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new ForegroundColorSpan(p.danger), curEnd, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sp.setSpan(new StyleSpan(Typeface.BOLD), curEnd, s.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sp;
    }

/* ── 4. «كل الأرصدة» card ─────────────────────────────────────────────────────────────────────
 * On the phone the page hides thead and turns every <tr> into a bordered card:
 *   tr{display:flex; flex-wrap:wrap; gap:6px 10px; border:1px solid var(--line);
 *      border-radius:14px; padding:10px 12px; margin-bottom:8px}
 *   td1 name 14.4px/700 + phone 12px muted (dir=ltr)
 *   td2 .pill.danger 11.84px  + «بيتابع — مش مديونية» 12px muted
 *   td3 date 12.48px muted, own line
 *   td4 actions pushed to the far end (left in RTL): WhatsApp 38px · «دفعة» · «ملف»
 */
    private static View balancesCard(Context ctx, Palette p, List<Balance> rows, final Listener l) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(strokeBg(ctx, p.surface, 16, p.line, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        card.setElevation(dp(ctx, 1));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 14);
        card.setLayoutParams(lp);

        TextView title = text(ctx, "كل الأرصدة", 16.32f, 700, p.text);
        title.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.bottomMargin = dp(ctx, 7);
        card.addView(title, tlp);

        if (rows.isEmpty()) {
            // <div class="empty"><span class="big">icon('check',34)</span>مفيش أرصدة مفتوحة. كل المرضى مسددين.</div>
            LinearLayout empty = new LinearLayout(ctx);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(dp(ctx, 14), dp(ctx, 34), dp(ctx, 14), dp(ctx, 34));
            View check = new IconView(ctx, Icons.CHECK, 34, p.muted, false);
            check.setAlpha(0.5f); // .empty .big{opacity:.5}
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 34), dp(ctx, 34));
            ilp.bottomMargin = dp(ctx, 8);
            ilp.gravity = Gravity.CENTER_HORIZONTAL;
            empty.addView(check, ilp);
            TextView msg = text(ctx, "مفيش أرصدة مفتوحة. كل المرضى مسددين.", 15f, 400, p.muted);
            msg.setGravity(Gravity.CENTER);
            empty.addView(msg);
            card.addView(empty);
            return card;
        }
        for (Balance b : rows) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(ctx, 8);
            card.addView(balanceRow(ctx, p, b, l), rlp);
        }
        return card;
    }

    private static View balanceRow(Context ctx, Palette p, final Balance b, final Listener l) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(strokeBg(ctx, p.surface, 14, p.line, 1));
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));

        TextView name = text(ctx, b.name(), 14.4f, 700, p.text);
        name.setLineSpacing(0f, 1.6f);
        box.addView(name);

        String phone = b.phone() == null ? "" : b.phone().trim();
        if (!phone.isEmpty()) {
            TextView ph = text(ctx, phone, 12f, 400, p.muted);
            ph.setTextDirection(View.TEXT_DIRECTION_LTR);
            ph.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            ph.setGravity(Gravity.START);
            ph.setLineSpacing(0f, 1.6f);
            box.addView(ph);
        }

        LinearLayout mid = new LinearLayout(ctx);
        mid.setOrientation(LinearLayout.VERTICAL);
        mid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        boolean credit = b.owed() < 0;
        // the page: <span class="pill danger">money</span> / <span class="pill ok">له money</span>
        // .pill{display:inline-flex} — it hugs its text; a vertical LinearLayout would stretch it
        LinearLayout.LayoutParams plp0 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mid.addView(moneyPill(ctx, p, credit ? "له" : null, credit ? -b.owed() : b.owed(), credit), plp0);
        if (!credit && b.followUpOnly()) {
            // <br><small class="muted">بيتابع — مش مديونية</small> — its own line under the pill
            TextView follow = text(ctx, "بيتابع — مش مديونية", 12f, 400, p.muted);
            LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            flp.topMargin = dp(ctx, 2);
            mid.addView(follow, flp);
        }
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(ctx, 6);
        box.addView(mid, mlp);

        TextView date = text(ctx, b.lastActivity(), 12.48f, 400, p.muted);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(ctx, 6);
        box.addView(date, dlp);

        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        actions.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        if (hasWhatsApp(phone)) {
            actions.addView(whatsAppButton(ctx, p, phone, b.patientId(), l));
        }

        TextView pay = primaryButton(ctx, p, "دفعة", 13.12f, 6, 11, 10);
        pay.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onPayment(b.patientId());
            }
        });
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMarginStart(dp(ctx, 8));
        actions.addView(pay, plp);

        TextView file = ghostButton(ctx, p, "ملف", 13.12f, 6, 11, 10);
        file.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onOpenFile(b.patientId());
            }
        });
        LinearLayout.LayoutParams flp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp2.setMarginStart(dp(ctx, 8));
        actions.addView(file, flp2);

        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(ctx, 6);
        box.addView(actions, alp);
        return box;
    }

    /**
     * .pill.danger — bg #fdecea, text #d92d20, radius 999, pad 3px 9px, 11.84px, «3,400 ج.م»;
     * .pill.ok for a credit — green, «له 500 ج.م». The page's money() always carries the «ج.م»
     * small, and .pill{gap:5px} separates the parts.
     */
    private static View moneyPill(Context ctx, Palette p, String prefix, long amount, boolean ok) {
        int color = ok ? p.ok : p.danger;
        LinearLayout pill = new LinearLayout(ctx);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(strokeBg(ctx, ok ? p.okWeak : p.dangerWeak, 999, Color.TRANSPARENT, 0));
        pill.setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3));

        if (prefix != null && !prefix.isEmpty()) {
            pill.addView(text(ctx, prefix, 11.84f, 700, color));
        }
        TextView amountTv = text(ctx, money(amount), 11.84f, 700, color);
        amountTv.setTextDirection(View.TEXT_DIRECTION_LTR);
        amountTv.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        amountTv.setFontFeatureSettings("tnum"); // .money{font-variant-numeric:tabular-nums}
        if (pill.getChildCount() > 0) {
            LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            alp.setMarginStart(dp(ctx, 5)); // .pill{gap:5px}
            pill.addView(amountTv, alp);
        } else {
            pill.addView(amountTv);
        }
        TextView cur = text(ctx, "ج.م", 9.87f, 400, p.muted); // <small> = .8333 x 11.84
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMarginStart(dp(ctx, 5));
        pill.addView(cur, cp);
        return pill;
    }

    /** «1,500 ج.م» inline: the page's money() at the caller's own size. */
    private static LinearLayout moneyInline(Context ctx, Palette p, long amount, int color) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setBaselineAligned(true);
        TextView num = text(ctx, money(amount), 13.12f, 700, color);
        num.setTextDirection(View.TEXT_DIRECTION_LTR);
        num.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        num.setFontFeatureSettings("tnum");
        row.addView(num);
        TextView cur = text(ctx, "ج.م", 10.9f, 400, p.muted); // <small> = .8333 x 13.12
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.setMarginStart(dp(ctx, 3));
        row.addView(cur, cp);
        return row;
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  SMALL VIEW HELPERS — the ones Skin replaces
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    private static final Map<Integer, Typeface> TYPEFACES = new HashMap<>();

    /** Cairo at 400 / 600 / 700 / 800, from assets if the project bundles it, else the system face. */
    private static Typeface typeface(Context ctx, int weight) {
        synchronized (TYPEFACES) {
            Typeface cached = TYPEFACES.get(weight);
            if (cached != null) {
                return cached;
            }
            String asset = weight >= 800 ? "fonts/Cairo-ExtraBold.ttf"
                    : weight >= 700 ? "fonts/Cairo-Bold.ttf"
                    : weight >= 600 ? "fonts/Cairo-SemiBold.ttf"
                    : "fonts/Cairo-Regular.ttf";
            Typeface t = null;
            try {
                t = Typeface.createFromAsset(ctx.getAssets(), asset);
            } catch (Exception ignored) {
                // font not bundled — fall through
            }
            if (t == null) {
                t = Typeface.create("Cairo", weight >= 700 ? Typeface.BOLD : Typeface.NORMAL);
            }
            TYPEFACES.put(weight, t);
            return t;
        }
    }

    private static TextView text(Context ctx, CharSequence s, float sizeSp, int weight, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTypeface(typeface(ctx, weight));
        tv.setTextColor(color);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    /** .btn — bg #0d9488, white, 600, radius 12 (10 for .sm), padding 10/16 (6/11 for .sm). */
    private static TextView primaryButton(Context ctx, Palette p, String label, float sizeSp,
                                          int padV, int padH, int radius) {
        TextView b = text(ctx, label, sizeSp, 600, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.primary, radius, Color.TRANSPARENT, 0));
        b.setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV));
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .btn.ghost — white surface, 1px --line border, text colour, radius 10. */
    private static TextView ghostButton(Context ctx, Palette p, String label, float sizeSp,
                                        int padV, int padH, int radius) {
        TextView b = text(ctx, label, sizeSp, 600, p.text);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.surface, radius, p.line, 1));
        b.setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV));
        b.setMinWidth(0);
        b.setMinHeight(0);
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /**
     * The page's waNumber(): digits only, and the button is not drawn at all when that is empty
     * ({@code if (!waNumber(phone)) return '';}). A row with no phone therefore has no circle.
     */
    private static boolean hasWhatsApp(String phone) {
        if (phone == null) {
            return false;
        }
        for (int i = 0; i < phone.length(); i++) {
            if (Character.isDigit(phone.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    /** .wa-btn — 38px circle, #25d366, 19px filled WhatsApp glyph, white. */
    private static View whatsAppButton(Context ctx, Palette p, final String phone,
                                       final String patientId, final Listener l) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.wa, 999, Color.TRANSPARENT, 0));
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription("تذكير واتساب");
        b.addView(new IconView(ctx, Icons.WHATSAPP, 19, Color.WHITE, true),
                new LinearLayout.LayoutParams(dp(ctx, 19), dp(ctx, 19)));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onWhatsApp(patientId, phone);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38));
        b.setLayoutParams(lp);
        return b;
    }

    /** .avatar-lg — 40×40, radius 12, --primary-weak bg, --primary-2 letter, 800, 15px. */
    private static View avatar(Context ctx, Palette p, String name) {
        TextView a = text(ctx, initial(name), 15f, 800, p.primary2);
        a.setGravity(Gravity.CENTER);
        a.setBackground(strokeBg(ctx, p.primaryWeak, 12, Color.TRANSPARENT, 0));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40));
        a.setLayoutParams(lp);
        return a;
    }

    private static String initial(String name) {
        if (name == null || name.trim().isEmpty()) {
            return "؟"; // the page's initials(): String(name || '؟')
        }
        String t = name.trim();
        return t.substring(0, t.offsetByCodePoints(0, 1));
    }

    /** Solid fill with an optional 1px border, both the page's own radii. */
    private static GradientDrawable strokeBg(Context ctx, int fill, int radiusDp, int stroke,
                                             int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(ctx, radiusDp));
        if (strokeDp > 0) {
            d.setStroke(dp(ctx, strokeDp), stroke);
        }
        return d;
    }

    private static int dp(Context ctx, float value) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                ctx.getResources().getDisplayMetrics()));
    }

    /** «25,750» — Western digits, comma grouping, no decimals (the page's own .money format). */
    private static String money(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    /**
     * The page's WhatsApp reminder template, exactly as app.js builds it for data-text:
     * «أهلاً {name}، تذكير من دكتور محمود سعيد بدر: فيه مبلغ {amount} ج.م متبقي.
     *   لو حابب تحجز أو تسدد كلمنا. شكراً 🙏» — the amount is ungrouped («2400»).
     */
    public static String whatsAppReminder(String clinicName, String patientName, long owed) {
        return "أهلاً " + patientName + "، تذكير من " + clinicName + ": فيه مبلغ "
                + owed + " ج.م متبقي. لو حابب تحجز أو تسدد كلمنا. شكراً 🙏";
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  ICONS — the page's own path data, verbatim
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    private static final class Icons {
        /** alert: M12 3.5 21 20H3z + M12 9.5v5M12 17.4v.1 (line icon, stroke 1.7, 18px) */
        static final String ALERT = "M12 3.5 21 20H3z M12 9.5v5M12 17.4v.1";

        /** check: M20 6.5 9.5 17 4 11.5 (line icon, 34px in the empty state) */
        static final String CHECK = "M20 6.5 9.5 17 4 11.5";

        /** trash: M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13 (line icon, 15px in the row) */
        static final String TRASH = "M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13";

        /** The filled WhatsApp glyph the page uses inside .wa-btn (fill=currentColor, 19px). */
        static final String WHATSAPP =
                "M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15"
                        + "-.197.297-.767.966-.94 1.164-.173.199-.347.223-.644.075-.297-.15-1.255-.463"
                        + "-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059-.173-.297-.018-.458.13-.606"
                        + ".134-.133.298-.347.446-.52.149-.174.198-.298.298-.497.099-.198.05-.371-.025-.52"
                        + "-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51a12.8 12.8 0 0 0"
                        + "-.57-.01c-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479 0 1.462 1.065"
                        + " 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625"
                        + ".712.227 1.36.195 1.872.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289"
                        + ".173-1.413-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1"
                        + "-5.031-1.378l-.361-.214-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51"
                        + "-5.26c.001-5.45 4.436-9.884 9.888-9.884 2.64 0 5.122 1.03 6.988 2.898a9.825"
                        + " 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884m8.413-18.297A11.815"
                        + " 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588"
                        + " 5.945L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0"
                        + " 11.89-5.335 11.893-11.893a11.821 11.821 0 0 0-3.48-8.413Z";

        private Icons() {
        }
    }

    /** Draws one 24×24 path at the given dp size. Replace with Skin.icon() when Skin has one. */
    private static final class IconView extends View {
        private final Path path;
        private final Paint paint;

        IconView(Context ctx, String pathData, int sizeDp, int color, boolean filled) {
            super(ctx);
            path = SvgPath.build(pathData);
            paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(color);
            if (filled) {
                paint.setStyle(Paint.Style.FILL);
            } else {
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.7f); // stroke-width="1.7" in the page's icons
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
            }
            setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float scale = Math.min(getWidth(), getHeight()) / 24f;
            canvas.save();
            canvas.scale(scale, scale);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }

    /**
     * Minimal SVG path-data reader: M/L/H/V/C/S/Q/T/A/Z, absolute and relative, arcs sampled into
     * short line segments. Enough for every icon the page draws, no dependency on AndroidX.
     */
    private static final class SvgPath {

        private static final Pattern TOKEN = Pattern.compile(
                "[AaCcHhLlMmQqSsTtVvZz]|[-+]?(?:\\d*\\.\\d+|\\d+\\.?)(?:[eE][-+]?\\d+)?");

        static Path build(String d) {
            Path p = new Path();
            List<String> t = new ArrayList<>();
            Matcher m = TOKEN.matcher(d);
            while (m.find()) {
                t.add(m.group());
            }
            float cx = 0f;
            float cy = 0f;
            float sx = 0f;
            float sy = 0f;
            float lcx = 0f;
            float lcy = 0f;
            char cmd = 0;
            int i = 0;
            while (i < t.size()) {
                String tok = t.get(i);
                char ch = tok.charAt(0);
                if (Character.isLetter(ch)) {
                    cmd = ch;
                    i++;
                    if (cmd == 'z' || cmd == 'Z') {
                        p.close();
                        cx = sx;
                        cy = sy;
                    }
                    continue;
                }
                switch (cmd) {
                    case 'M':
                    case 'm': {
                        float x = n(t, i);
                        float y = n(t, i + 1);
                        i += 2;
                        if (cmd == 'm') {
                            x += cx;
                            y += cy;
                        }
                        p.moveTo(x, y);
                        cx = x;
                        cy = y;
                        sx = x;
                        sy = y;
                        cmd = (cmd == 'M') ? 'L' : 'l'; // extra pairs after M are line-to
                        break;
                    }
                    case 'L':
                    case 'l': {
                        float x = n(t, i);
                        float y = n(t, i + 1);
                        i += 2;
                        if (cmd == 'l') {
                            x += cx;
                            y += cy;
                        }
                        p.lineTo(x, y);
                        cx = x;
                        cy = y;
                        break;
                    }
                    case 'H':
                    case 'h': {
                        float x = n(t, i);
                        i++;
                        if (cmd == 'h') {
                            x += cx;
                        }
                        p.lineTo(x, cy);
                        cx = x;
                        break;
                    }
                    case 'V':
                    case 'v': {
                        float y = n(t, i);
                        i++;
                        if (cmd == 'v') {
                            y += cy;
                        }
                        p.lineTo(cx, y);
                        cy = y;
                        break;
                    }
                    case 'C':
                    case 'c': {
                        float x1 = n(t, i);
                        float y1 = n(t, i + 1);
                        float x2 = n(t, i + 2);
                        float y2 = n(t, i + 3);
                        float x = n(t, i + 4);
                        float y = n(t, i + 5);
                        i += 6;
                        if (cmd == 'c') {
                            x1 += cx;
                            y1 += cy;
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        lcx = x2;
                        lcy = y2;
                        cx = x;
                        cy = y;
                        break;
                    }
                    case 'S':
                    case 's': {
                        float x2 = n(t, i);
                        float y2 = n(t, i + 1);
                        float x = n(t, i + 2);
                        float y = n(t, i + 3);
                        i += 4;
                        float x1 = 2 * cx - lcx;
                        float y1 = 2 * cy - lcy;
                        if (cmd == 's') {
                            x2 += cx;
                            y2 += cy;
                            x += cx;
                            y += cy;
                        }
                        p.cubicTo(x1, y1, x2, y2, x, y);
                        lcx = x2;
                        lcy = y2;
                        cx = x;
                        cy = y;
                        break;
                    }
                    case 'Q':
                    case 'q': {
                        float qx = n(t, i);
                        float qy = n(t, i + 1);
                        float x = n(t, i + 2);
                        float y = n(t, i + 3);
                        i += 4;
                        if (cmd == 'q') {
                            qx += cx;
                            qy += cy;
                            x += cx;
                            y += cy;
                        }
                        p.quadTo(qx, qy, x, y);
                        lcx = qx;
                        lcy = qy;
                        cx = x;
                        cy = y;
                        break;
                    }
                    case 'A':
                    case 'a': {
                        float rx = n(t, i);
                        float ry = n(t, i + 1);
                        float rot = n(t, i + 2);
                        boolean large = n(t, i + 3) != 0f;
                        boolean sweep = n(t, i + 4) != 0f;
                        float x = n(t, i + 5);
                        float y = n(t, i + 6);
                        i += 7;
                        if (cmd == 'a') {
                            x += cx;
                            y += cy;
                        }
                        arc(p, cx, cy, rx, ry, rot, large, sweep, x, y);
                        cx = x;
                        cy = y;
                        break;
                    }
                    default:
                        i++; // unknown command: skip the token instead of looping forever
                        break;
                }
            }
            return p;
        }

        private static float n(List<String> t, int i) {
            if (i >= t.size()) {
                return 0f;
            }
            try {
                return Float.parseFloat(t.get(i));
            } catch (NumberFormatException e) {
                return 0f;
            }
        }

        /** SVG endpoint arc → sampled polyline (24 segments per π). */
        private static void arc(Path p, float x0, float y0, float rx, float ry, float rotDeg,
                                boolean large, boolean sweep, float x, float y) {
            rx = Math.abs(rx);
            ry = Math.abs(ry);
            if (rx == 0f || ry == 0f || (x0 == x && y0 == y)) {
                p.lineTo(x, y);
                return;
            }
            double phi = Math.toRadians(rotDeg % 360f);
            double cosPhi = Math.cos(phi);
            double sinPhi = Math.sin(phi);
            double dx2 = (x0 - x) / 2.0;
            double dy2 = (y0 - y) / 2.0;
            double x1p = cosPhi * dx2 + sinPhi * dy2;
            double y1p = -sinPhi * dx2 + cosPhi * dy2;
            double lambda = (x1p * x1p) / (rx * rx) + (y1p * y1p) / (ry * ry);
            if (lambda > 1.0) {
                double s = Math.sqrt(lambda);
                rx = (float) (rx * s);
                ry = (float) (ry * s);
            }
            double num = (double) rx * rx * ry * ry - (double) rx * rx * y1p * y1p
                    - (double) ry * ry * x1p * x1p;
            double den = (double) rx * rx * y1p * y1p + (double) ry * ry * x1p * x1p;
            double sign = (large == sweep) ? -1.0 : 1.0;
            double coef = den == 0 ? 0 : sign * Math.sqrt(Math.max(0, num / den));
            double cxp = coef * (rx * y1p / ry);
            double cyp = coef * -(ry * x1p / rx);
            double ccx = cosPhi * cxp - sinPhi * cyp + (x0 + x) / 2.0;
            double ccy = sinPhi * cxp + cosPhi * cyp + (y0 + y) / 2.0;
            double ux = (x1p - cxp) / rx;
            double uy = (y1p - cyp) / ry;
            double vx = (-x1p - cxp) / rx;
            double vy = (-y1p - cyp) / ry;
            double start = Math.atan2(uy, ux);
            double end = Math.atan2(vy, vx);
            double delta = end - start; // AOSP PathParser: signed angle difference, then fix by sweep
            if (!sweep && delta > 0) {
                delta -= 2 * Math.PI;
            } else if (sweep && delta < 0) {
                delta += 2 * Math.PI;
            }
            int steps = Math.max(8, (int) Math.ceil(Math.abs(delta) / (Math.PI / 48)));
            for (int k = 1; k <= steps; k++) {
                double a = start + delta * k / steps;
                double px = ccx + rx * Math.cos(a) * cosPhi - ry * Math.sin(a) * sinPhi;
                double py = ccy + rx * Math.cos(a) * sinPhi + ry * Math.sin(a) * cosPhi;
                p.lineTo((float) px, (float) py);
            }
        }

        private SvgPath() {
        }
    }
}
