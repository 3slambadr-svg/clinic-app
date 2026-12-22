/*
 * BookingsTab.java — شاشة «الحجوزات» (#/bookings)
 *
 * Native Android port of Eslam's live clinic web app screen:
 *   https://3slambadr-svg.github.io/clinic-app/#/bookings
 * Read from the page's own viewBookings() in app.js and its styles.css, and confirmed on the
 * live render at 390px (22/12/2026). Every string below is copied character for character.
 *
 * Plain android.* SDK views only — no AppCompat, no AndroidX, no Material, no R class, no XML.
 * minSdk 26 / targetSdk 34. Typefaces come from the shell's U.cairo(ctx, bold); the page title
 * comes from Skin.pageTitle (see pageTitle() at the bottom — one line to swap if the signature
 * differs).
 *
 * Screen order, top to bottom — exactly viewBookings():
 *   1. page head  «الحجوزات» + «+ حجز جديد»
 *   2. filter bar — only when the screen was opened with a filter («مستنيين الدكتور النهاردة» /
 *      «حجوزات النهاردة» + «عرض كل الأيام»)
 *   3. day card  — «‹ اليوم السابق» · date input 22/12/2026 · «اليوم التالي ›» · «النهاردة» ·
 *      «الثلاثاء، 22 ديسمبر» · search field «بحث بالاسم أو رقم الموبايل» · search-results bar ·
 *      the count pills (محجوز / في الانتظار / خلص / لم يحضر / ملغي)
 *   4. list card — one card per booking (the page hides the table head and the service column
 *      under 560px and turns each row into a bordered card), or the empty state
 *      «مفيش حجوزات في اليوم ده.» with the 34px calendar at 50% opacity.
 *
 * NOTE on one structural difference: the page lets the browser flex-wrap the row cells
 * (time → patient → price → status → actions, each with its own order), so on a 390px phone the
 * price and status ride beside the name and the buttons wrap to the next line. SDK views cannot
 * wrap like that, so the row is pinned to three bands — time + patient + WhatsApp, then
 * price + status at the start, then the action buttons at the far end. Same cells, same order,
 * same sizes, stable at 360dp and up. For a «خلص» row that is exactly what the page renders.
 */

package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class BookingsPage {

    private BookingsPage() {
    }

    /* ══════════════════════════════════════════════════════════════════════════════════════════
     *  DATA CONTRACT — everything this screen reads. No data lives in this file.
     * ══════════════════════════════════════════════════════════════════════════════════════════ */

    public interface Data {
        /** The day on screen, ISO yyyy-MM-dd. The page's state.bookingDate. */
        String dayIso();

        /** True when the screen was opened from a dashboard tile with a filter set. */
        boolean filterActive();

        /** The page's state.bookingFilter: "waiting" («مستنيين الدكتور النهاردة») or "today". */
        String filterKind();

        /** The live search text; the page searches every day, not just the shown one. */
        String query();

        /** The five pills under the search field, counted over the list the page is showing. */
        Counts counts();

        /** The rows, already in the page's order (by time, or by date desc when searching). */
        List<Booking> bookings();

        /** Whether the signed-in user may delete a booking (the page's can('delete')). */
        boolean canDelete();

        /** db.clinic.name — used in the WhatsApp reminder text. */
        String clinicName();
    }

    public interface Counts {
        int booked();

        /** arrived + inchair, printed as «N في الانتظار». */
        int waiting();

        int done();

        /** cancelled with cancelKind == "noshow", printed as «N لم يحضر». */
        int noShow();

        /** cancelled rows that are not no-shows, printed as «N ملغي». */
        int cancelled();
    }

    public interface Booking {
        String id();

        /** "16:00" (may be empty). Printed 12-hour: «4:00 م». */
        String time();

        String patientName();

        /** The booking's own date, ISO yyyy-MM-dd (the WhatsApp text uses it, not the shown day). */
        String dateIso();

        /** Digits only; may be empty — the page then draws no WhatsApp button. */
        String phone();

        /** Free-text booking notes, printed under the phone. May be empty. */
        String notes();

        /** rolledNote(): «متحوّل من 20/12 · اتأجل مرتين», or "". */
        String rollNote();

        /** booked · arrived · inchair · done · cancelled. */
        String status();

        /** cancelled && cancelKind == "noshow" — printed as «لم يحضر». */
        boolean noShow();

        /** b.price, whole pounds; 0 prints «—». */
        long price();

        /** Sum of the booked services; when it is above price the page prints «الخدمات N». */
        long gross();
    }

    /** Every tap on this screen. The lead owns what each one opens or writes. */
    public interface Listener {
        void onNewBooking();

        void onPreviousDay();

        void onNextDay();

        /** «النهاردة». */
        void onToday();

        /** A typed day, already parsed and normalised to ISO yyyy-MM-dd. */
        void onDayPicked(String isoDate);

        /** Search text; "" clears it. */
        void onSearch(String query);

        /** «مسح البحث». */
        void onClearSearch();

        /** «عرض كل الأيام» — drops the dashboard filter. */
        void onClearFilter();

        /** «وصل». */
        void onCheckIn(String bookingId);

        /** «دخل». */
        void onInChair(String bookingId);

        /** «خلص وحساب». */
        void onCheckout(String bookingId);

        /** «إلغاء». */
        void onCancel(String bookingId);

        /** The pencil. */
        void onEdit(String bookingId);

        /** The bin (only when {@link Data#canDelete()}). */
        void onDelete(String bookingId);

        void onWhatsApp(String phone, String text);
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  PALETTE — exact values from the page's styles.css (light + [data-theme="dark"]).
 *  Swap for Skin's colours when Skin exposes them.
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    static final class Palette {
        final int bg, surface, surface2, text, muted, line;
        final int primary, primary2, primaryWeak;
        final int danger, dangerWeak, warn, warnWeak, ok, okWeak;
        final int wa;

        private Palette(int bg, int surface, int surface2, int text, int muted, int line,
                        int primary, int primary2, int primaryWeak,
                        int danger, int dangerWeak, int warn, int warnWeak, int ok, int okWeak,
                        int wa) {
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
            this.warn = warn;
            this.warnWeak = warnWeak;
            this.ok = ok;
            this.okWeak = okWeak;
            this.wa = wa;
        }

        static Palette light() {
            return new Palette(Skin.BG, Skin.SURFACE, Skin.SURFACE2, Skin.TEXT, Skin.MUTED,
                    Skin.LINE, Skin.PRIMARY, Skin.PRIMARY_DARK, Skin.PRIMARY_WEAK,
                    Skin.DANGER, Skin.DANGER_WEAK, Skin.WARN, Skin.WARN_WEAK, Skin.OK, Skin.OK_WEAK,
                    0xFF25D366);
        }

        static Palette dark() {
            return new Palette(0xFF0B1117, 0xFF131C24, 0xFF1A2530, 0xFFE9EFF3, 0xFF9AABB8,
                    0xFF25333F, 0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E,
                    0xFFF97066, 0xFF331A18, 0xFFF5B54A, 0xFF2F2513, 0xFF4ADE80, 0xFF12281A,
                    0xFF1FA855);
        }
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  ENTRY POINT
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    public static View create(Context ctx, Data data, Listener listener) {
        return create(ctx, data, listener, false);
    }

    public static View create(Context ctx, Data data, Listener listener, boolean night) {
        Palette p = night ? Palette.dark() : Palette.light();
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackgroundColor(p.bg);
        // .view padding on the phone: 14px 12px 104px — the 104px bottom belongs to the shell.
        root.setPadding(dp(ctx, 12), dp(ctx, 14), dp(ctx, 12), dp(ctx, 24));

        root.addView(pageHead(ctx, p, listener));
        if (data.filterActive()) {
            root.addView(filterBar(ctx, p, data, listener));
        }
        root.addView(dayCard(ctx, p, data, listener));
        root.addView(listCard(ctx, p, data, listener));
        return root;
    }

/* ── 1. page head ─────────────────────────────────────────────────────────────────────────────
 * .page-head{display:flex; align-items:center; gap:12px; margin-bottom:16px}
 * h1 through Skin.pageTitle (17.6sp under 560dp, 20sp above) · .btn 14.72/600, pad 10/16, r12
 */
    private static View pageHead(Context ctx, Palette p, final Listener l) {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 16);
        head.setLayoutParams(lp);

        head.addView(pageTitle(ctx, "الحجوزات"),
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView btn = primaryButton(ctx, p, "+ حجز جديد", 14.72f, 10, 16, 12);
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onNewBooking();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMarginStart(dp(ctx, 12));
        head.addView(btn, bp);
        return head;
    }

/* ── 2. filter bar (only when opened from a dashboard tile) ───────────────────────────────────
 * .filter-bar{display:flex; gap:8px; flex-wrap:wrap; margin-bottom:12px}
 * .chip{bg --primary-weak, color --primary-2, radius 999, pad 6px 12px, .82rem/700}
 */
    private static View filterBar(Context ctx, Palette p, Data data, final Listener l) {
        LinearLayout bar = new LinearLayout(ctx);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(ctx, 12);
        bar.setLayoutParams(lp);

        String label = "waiting".equals(data.filterKind())
                ? "مستنيين الدكتور النهاردة" : "حجوزات النهاردة";
        bar.addView(chip(ctx, p, label));

        TextView all = ghostButton(ctx, p, "عرض كل الأيام", 13.12f, 6, 11, 10);
        all.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onClearFilter();
            }
        });
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.setMarginStart(dp(ctx, 8));
        bar.addView(all, alp);
        return bar;
    }

/* ── 3. day card ──────────────────────────────────────────────────────────────────────────────
 * .card{padding:16px; radius:16px; border:1px solid --line; background:--surface}
 * row 1: «‹ اليوم السابق» + the date input (170px, dir=ltr, pad 8/10, r10, bg --surface-2)
 * row 2: «اليوم التالي ›» + «النهاردة» (.btn.soft = --primary-weak / --primary-2)
 * row 3: the long date «الثلاثاء، 22 ديسمبر» pushed to the end (.right = margin-inline-start:auto)
 * then the search field (.field), the search-results bar, and the five count pills.
 */
    private static View dayCard(Context ctx, Palette p, final Data data, final Listener l) {
        LinearLayout card = card(ctx, p);

        // row 1 — previous day + the typed date
        LinearLayout r1 = new LinearLayout(ctx);
        r1.setOrientation(LinearLayout.HORIZONTAL);
        r1.setGravity(Gravity.CENTER_VERTICAL);
        r1.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView prev = ghostButton(ctx, p, "‹ اليوم السابق", 13.12f, 6, 11, 10);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onPreviousDay();
            }
        });
        r1.addView(prev);

        // التاريخ: نص عادي بيتضغط ويفتح منتقي تاريخ — مش خانة كتابة.
        // (الخانة كانت بتطلع نقط على الموبايل، والمستخدم مش بيكتب التاريخ بيده.)
        final TextView date = dateField(ctx, p, dmy(data.dayIso()));
        date.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                openDatePicker(ctx, data.dayIso(), l);
            }
        });
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(dp(ctx, 170),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.setMarginStart(dp(ctx, 8));
        r1.addView(date, dlp);
        card.addView(r1);

        // row 2 — next day + today
        LinearLayout r2 = new LinearLayout(ctx);
        r2.setOrientation(LinearLayout.HORIZONTAL);
        r2.setGravity(Gravity.CENTER_VERTICAL);
        r2.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams r2lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = dp(ctx, 8);
        r2.setLayoutParams(r2lp);

        TextView next = ghostButton(ctx, p, "اليوم التالي ›", 13.12f, 6, 11, 10);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onNextDay();
            }
        });
        r2.addView(next);

        TextView today = softButton(ctx, p, "النهاردة", 13.12f, 6, 11, 10);
        today.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onToday();
            }
        });
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.setMarginStart(dp(ctx, 8));
        r2.addView(today, tlp);
        card.addView(r2);

        // row 3 — the long Arabic date, at the far end
        TextView longDate = text(ctx, longDate(data.dayIso()), 13.12f, 400, p.muted);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = dp(ctx, 8);
        longDate.setGravity(Gravity.END);
        card.addView(longDate, llp);

        // search field
        TextView label = text(ctx, "بحث بالاسم أو رقم الموبايل", 13.12f, 600, p.muted);
        LinearLayout.LayoutParams lablp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lablp.topMargin = dp(ctx, 10);
        lablp.bottomMargin = dp(ctx, 5);
        card.addView(label, lablp);

        final EditText search = searchInput(ctx, p, data.query());
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                l.onSearch(v.getText().toString());
                return true;
            }
        });
        card.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // search-results bar
        String q = data.query() == null ? "" : data.query().trim();
        if (!q.isEmpty()) {
            LinearLayout rb = new LinearLayout(ctx);
            rb.setOrientation(LinearLayout.HORIZONTAL);
            rb.setGravity(Gravity.CENTER_VERTICAL);
            rb.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            LinearLayout.LayoutParams rblp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rblp.topMargin = dp(ctx, 8);
            rb.setLayoutParams(rblp);
            List<Booking> found = data.bookings();
            rb.addView(chip(ctx, p, "نتايج البحث في كل الأيام ("
                    + (found == null ? 0 : found.size()) + ")"));
            TextView clear = ghostButton(ctx, p, "مسح البحث", 13.12f, 6, 11, 10);
            clear.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    l.onClearSearch();
                }
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            clp.setMarginStart(dp(ctx, 8));
            rb.addView(clear, clp);
            card.addView(rb);
        }

        // count pills
        Counts c = data.counts();
        LinearLayout pills = new LinearLayout(ctx);
        pills.setOrientation(LinearLayout.HORIZONTAL);
        pills.setGravity(Gravity.CENTER_VERTICAL);
        pills.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = dp(ctx, 10);
        pills.setLayoutParams(plp);
        pills.addView(pill(ctx, p, c.booked() + " محجوز", p.primaryWeak, p.primary2));
        pills.addView(pill(ctx, p, c.waiting() + " في الانتظار", p.warnWeak, p.warn), pillGap(ctx));
        pills.addView(pill(ctx, p, c.done() + " خلص", p.okWeak, p.ok), pillGap(ctx));
        if (c.noShow() > 0) {
            pills.addView(pill(ctx, p, c.noShow() + " لم يحضر", p.dangerWeak, p.danger),
                    pillGap(ctx));
        }
        if (c.cancelled() > 0) {
            pills.addView(pill(ctx, p, c.cancelled() + " ملغي", p.dangerWeak, p.danger),
                    pillGap(ctx));
        }
        card.addView(pills);
        return card;
    }

    private static LinearLayout.LayoutParams pillGap(Context ctx) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(ctx, 6));
        return lp;
    }

/* ── 4. the list card ─────────────────────────────────────────────────────────────────────────
 * <div class="card"> … either the table (thead hidden under 560px, each <tr> becomes a bordered
 * card: padding 10px 12px, radius 14px, margin-bottom 8px, gap 6px 10px) or
 * <div class="empty"> with the 34px calendar at 50% opacity and «مفيش حجوزات في اليوم ده.».
 */
    private static View listCard(Context ctx, Palette p, Data data, final Listener l) {
        LinearLayout card = card(ctx, p);
        List<Booking> list = data.bookings() == null ? new ArrayList<Booking>() : data.bookings();
        String q = data.query() == null ? "" : data.query().trim();

        if (list.isEmpty() && !q.isEmpty()) {
            TextView none = text(ctx, "مفيش حجز بالاسم أو الرقم ده.", 13.12f, 400, p.muted);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.bottomMargin = dp(ctx, 8);
            card.addView(none, nlp);
        }

        if (list.isEmpty()) {
            LinearLayout empty = new LinearLayout(ctx);
            empty.setOrientation(LinearLayout.VERTICAL);
            empty.setGravity(Gravity.CENTER_HORIZONTAL);
            empty.setPadding(dp(ctx, 14), dp(ctx, 34), dp(ctx, 14), dp(ctx, 34));

            IconView cal = new IconView(ctx, Icons.CALENDAR, 34, p.muted, false);
            cal.setAlpha(0.5f); // .empty .big{opacity:.5}
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(ctx, 34), dp(ctx, 34));
            ilp.bottomMargin = dp(ctx, 8);
            empty.addView(cal, ilp);

            TextView msg = text(ctx, "مفيش حجوزات في اليوم ده.", 15f, 400, p.muted);
            msg.setGravity(Gravity.CENTER);
            empty.addView(msg);
            card.addView(empty);
            return card;
        }

        for (Booking b : list) {
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(ctx, 8);
            card.addView(bookingRow(ctx, p, b, data.canDelete(), data.clinicName(), l), rlp);
        }
        return card;
    }

    /** One booking, phone form: time + patient + WhatsApp, then price/status and the actions. */
    private static View bookingRow(Context ctx, Palette p, final Booking b, boolean canDelete,
                                   String clinicName, final Listener l) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(strokeBg(ctx, p.surface, 14, p.line, 1));
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));

        // band 1 — time · patient · WhatsApp
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView time = text(ctx, fmtTime(b.time()), 14.4f, 800, p.text);
        time.setTextDirection(View.TEXT_DIRECTION_LTR);
        time.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        time.setMinWidth(dp(ctx, 48)); // td:nth-child(1){min-width:48px}
        top.addView(time);

        LinearLayout who = new LinearLayout(ctx);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        wlp.setMarginStart(dp(ctx, 10));
        who.setLayoutParams(wlp);

        TextView name = text(ctx, b.patientName(), 14.4f, 700, p.text);
        name.setLineSpacing(0f, 1.6f);
        who.addView(name);
        if (b.phone() != null && !b.phone().trim().isEmpty()) {
            TextView ph = text(ctx, b.phone(), 12f, 400, p.muted);
            ph.setTextDirection(View.TEXT_DIRECTION_LTR);
            ph.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            ph.setGravity(Gravity.START);
            who.addView(ph);
        }
        if (b.notes() != null && !b.notes().trim().isEmpty()) {
            who.addView(text(ctx, b.notes(), 12f, 400, p.muted));
        }
        if (b.rollNote() != null && !b.rollNote().trim().isEmpty()) {
            who.addView(text(ctx, b.rollNote(), 11.52f, 400, p.muted));
        }
        top.addView(who);

        if (b.phone() != null && !b.phone().trim().isEmpty()) {
            View wa = whatsAppButton(ctx, p, b.phone(), bookingWhatsAppText(
                    clinicName, b.patientName(), longDate(b.dateIso()), fmtTime(b.time())), l);
            LinearLayout.LayoutParams walp = new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38));
            walp.setMarginStart(dp(ctx, 6));
            top.addView(wa, walp);
        }
        box.addView(top);

        // band 2 — price (with the «الخدمات N» hint under it) then the status pill, at the start
        LinearLayout mid = new LinearLayout(ctx);
        mid.setOrientation(LinearLayout.HORIZONTAL);
        mid.setGravity(Gravity.CENTER_VERTICAL);
        mid.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        mlp.topMargin = dp(ctx, 6);
        mid.setLayoutParams(mlp);

        LinearLayout priceBox = new LinearLayout(ctx);
        priceBox.setOrientation(LinearLayout.VERTICAL);
        TextView price = text(ctx, b.price() > 0 ? money(b.price()) : "—", 14.4f, 700, p.text);
        price.setTextDirection(View.TEXT_DIRECTION_LTR);
        priceBox.addView(price);
        if (b.price() > 0 && b.gross() > b.price()) {
            priceBox.addView(text(ctx, "الخدمات " + money(b.gross()), 12f, 400, p.muted));
        }
        mid.addView(priceBox);

        Status st = statusOf(b, p);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMarginStart(dp(ctx, 6));
        mid.addView(pill(ctx, p, st.label, st.bg, st.fg), slp);
        box.addView(mid);

        // band 3 — the actions, pushed to the far end (the page's td.actions{margin-inline-start:auto})
        LinearLayout actions = new LinearLayout(ctx);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        String status = b.status() == null ? "booked" : b.status();
        if ("booked".equals(status)) {
            actions.addView(smallButton(ctx, p, "وصل", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    l.onCheckIn(b.id());
                }
            }));
        } else if ("arrived".equals(status)) {
            actions.addView(smallButton(ctx, p, "دخل", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    l.onInChair(b.id());
                }
            }));
        } else if ("inchair".equals(status)) {
            actions.addView(smallButton(ctx, p, "خلص وحساب", true, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    l.onCheckout(b.id());
                }
            }));
        }
        if ("booked".equals(status) || "arrived".equals(status)) {
            actions.addView(gapWrap(ctx, smallButton(ctx, p, "إلغاء", false,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            l.onCancel(b.id());
                        }
                    })));
        }
        actions.addView(gapWrap(ctx, iconButton(ctx, p, Icons.EDIT, 16, "تعديل",
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        l.onEdit(b.id());
                    }
                })));
        if (canDelete) {
            actions.addView(gapWrap(ctx, iconButton(ctx, p, Icons.TRASH, 16, "حذف",
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            l.onDelete(b.id());
                        }
                    })));
        }
        LinearLayout actLine = new LinearLayout(ctx);
        actLine.setOrientation(LinearLayout.HORIZONTAL);
        actLine.setGravity(Gravity.END);
        actLine.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        actLine.addView(actions);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(ctx, 6);
        box.addView(actLine, alp);
        return box;
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  VIEW HELPERS — the ones Skin / U replace
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    /** .card — surface, 1px --line, radius 16, padding 16, and .card + .card{margin-top:14px}. */
    private static LinearLayout card(Context ctx, Palette p) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(strokeBg(ctx, p.surface, 16, p.line, 1));
        card.setPadding(dp(ctx, 16), dp(ctx, 16), dp(ctx, 16), dp(ctx, 16));
        card.setElevation(dp(ctx, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, 14);
        card.setLayoutParams(lp);
        return card;
    }

    /** .chip — --primary-weak bg, --primary-2 text, radius 999, padding 6px 12px, .82rem/700. */
    private static TextView chip(Context ctx, Palette p, String label) {
        TextView c = text(ctx, label, 13.12f, 700, p.primary2);
        c.setGravity(Gravity.CENTER);
        c.setBackground(strokeBg(ctx, p.primaryWeak, 999, Color.TRANSPARENT, 0));
        c.setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), dp(ctx, 6));
        return c;
    }

    /** .pill — radius 999, padding 3px 9px, 11.84px, background and text colour per status. */
    private static TextView pill(Context ctx, Palette p, String label, int bg, int fg) {
        TextView v = text(ctx, label, 11.84f, 400, fg);
        v.setGravity(Gravity.CENTER);
        v.setBackground(strokeBg(ctx, bg, 999, Color.TRANSPARENT, 0));
        v.setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3));
        return v;
    }

    private static TextView text(Context ctx, CharSequence s, float sizeSp, int weight, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        tv.setTypeface(cairo(ctx, weight >= 600));
        tv.setTextColor(color);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    /** The shell's Cairo helper: U.cairo(ctx, bold). */
    private static Typeface cairo(Context ctx, boolean bold) {
        return U.cairo(ctx, bold);
    }

    /** .btn — --primary bg, white, 600, radius 12 (10 for .sm), padding 10/16 (6/11 for .sm). */
    private static TextView primaryButton(Context ctx, Palette p, String label, float sizeSp,
                                          int padV, int padH, int radius) {
        TextView b = text(ctx, label, sizeSp, 600, Color.WHITE);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.primary, radius, Color.TRANSPARENT, 0));
        b.setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .btn.ghost — surface bg, 1px --line border, --text colour, radius 10. */
    private static TextView ghostButton(Context ctx, Palette p, String label, float sizeSp,
                                        int padV, int padH, int radius) {
        TextView b = text(ctx, label, sizeSp, 600, p.text);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.surface, radius, p.line, 1));
        b.setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .btn.soft — --primary-weak bg, --primary-2 text, radius 10. */
    private static TextView softButton(Context ctx, Palette p, String label, float sizeSp,
                                       int padV, int padH, int radius) {
        TextView b = text(ctx, label, sizeSp, 600, p.primary2);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.primaryWeak, radius, Color.TRANSPARENT, 0));
        b.setPadding(dp(ctx, padH), dp(ctx, padV), dp(ctx, padH), dp(ctx, padV));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .btn.sm (primary) or .btn.ghost.sm — the row actions. */
    private static TextView smallButton(Context ctx, Palette p, String label, boolean primary,
                                        View.OnClickListener click) {
        TextView b = primary ? primaryButton(ctx, p, label, 13.12f, 6, 11, 10)
                : ghostButton(ctx, p, label, 13.12f, 6, 11, 10);
        b.setOnClickListener(click);
        return b;
    }

    /** .icon-btn — 28×28 (padding 5–6 + a 16px glyph), radius 10, --text colour. */
    private static View iconButton(Context ctx, Palette p, String pathData, int sizeDp,
                                   String contentDescription, View.OnClickListener click) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, Color.TRANSPARENT, 10, Color.TRANSPARENT, 0));
        b.setPadding(dp(ctx, 6), dp(ctx, 6), dp(ctx, 6), dp(ctx, 6));
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription(contentDescription);
        b.addView(new IconView(ctx, pathData, sizeDp, p.text, false),
                new LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp)));
        b.setOnClickListener(click);
        return b;
    }

    /** .wa-btn — 38px circle, #25d366, the 19px filled WhatsApp glyph in white. */
    private static View whatsAppButton(Context ctx, Palette p, final String phone,
                                       final String message, final Listener l) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER);
        b.setBackground(strokeBg(ctx, p.wa, 999, Color.TRANSPARENT, 0));
        b.setClickable(true);
        b.setFocusable(true);
        b.setContentDescription("تذكير واتساب بالموعد");
        b.addView(new IconView(ctx, Icons.WHATSAPP, 19, Color.WHITE, true),
                new LinearLayout.LayoutParams(dp(ctx, 19), dp(ctx, 19)));
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                l.onWhatsApp(phone, message);
            }
        });
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)));
        return b;
    }

    private static View gapWrap(Context ctx, View v) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(dp(ctx, 6));
        v.setLayoutParams(lp);
        return v;
    }

    /** The day input: dir=ltr, padding 8px 10px, radius 10, --surface-2 bg, 1px --line. */
    /** خانة التاريخ: نص ثابت بشكل الخانة، والضغط بيفتح منتقي تاريخ. */
    private static TextView dateField(Context ctx, Palette p, String value) {
        TextView t = text(ctx, value, 15f, 600, p.text);
        t.setTextDirection(View.TEXT_DIRECTION_LTR);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        t.setBackground(strokeBg(ctx, p.surface2, 10, p.line, 1));
        t.setClickable(true);
        t.setFocusable(true);
        return t;
    }

    /** منتقي تاريخ بسيط — بيرجع ISO للـ Listener. */
    private static void openDatePicker(Context ctx, String iso, final Listener l) {
        int y = 2026, mo = 1, d = 1;
        try {
            y = Integer.parseInt(iso.substring(0, 4));
            mo = Integer.parseInt(iso.substring(5, 7));
            d = Integer.parseInt(iso.substring(8, 10));
        } catch (Exception ignored) {
        }
        new android.app.DatePickerDialog(ctx,
                new android.app.DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker v, int yy, int mm, int dd) {
                        l.onDayPicked(yy + "-" + (mm + 1 < 10 ? "0" : "") + (mm + 1)
                                + "-" + (dd < 10 ? "0" : "") + dd);
                    }
                }, y, mo - 1, d).show();
    }

    /** .field input — padding 10px 12px, radius 11, --surface-2 bg, 1px --line, 15px. */
    private static EditText searchInput(Context ctx, Palette p, String value) {
        EditText e = new EditText(ctx);
        e.setText(value == null ? "" : value);
        e.setHint("اسم المريض أو رقم الموبايل");
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        e.setTypeface(cairo(ctx, false));
        e.setTextColor(p.text);
        e.setHintTextColor(p.muted);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(strokeBg(ctx, p.surface2, 11, p.line, 1));
        e.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
        e.setIncludeFontPadding(true);
        return e;
    }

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

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  FORMATTERS — the page's own dmy() / fmtTime() / fmtDate() / money()
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    /** ar-EG long names, exactly the ones ICU gives the page (weekday, then day, then month). */
    private static final String[] WEEKDAYS = {
            "الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت"};
    private static final String[] MONTHS = {
            "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر",
            "أكتوبر", "نوفمبر", "ديسمبر"};

    /** dmy(iso) → «22/12/2026». */
    static String dmy(String iso) {
        if (iso == null || iso.length() < 10) {
            return "";
        }
        return iso.substring(8, 10) + "/" + iso.substring(5, 7) + "/" + iso.substring(0, 4);
    }

    /** parseDMY() → ISO yyyy-MM-dd, or null when the text is not a real date. */
    static String parseDmy(String text) {
        if (text == null) {
            return null;
        }
        Matcher m = Pattern.compile("^(\\d{1,2})[/\\-.](\\d{1,2})[/\\-.](\\d{4})$")
                .matcher(text.trim());
        if (!m.find()) {
            return null;
        }
        int d = Integer.parseInt(m.group(1));
        int mo = Integer.parseInt(m.group(2));
        int y = Integer.parseInt(m.group(3));
        if (mo < 1 || mo > 12 || d < 1 || d > 31) {
            return null;
        }
        return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d);
    }

    /** fmtDate(iso, {weekday:'long', day:'numeric', month:'long'}) → «الثلاثاء، 22 ديسمبر». */
    static String longDate(String iso) {
        if (iso == null || iso.length() < 10) {
            return "—";
        }
        try {
            int y = Integer.parseInt(iso.substring(0, 4));
            int mo = Integer.parseInt(iso.substring(5, 7));
            int d = Integer.parseInt(iso.substring(8, 10));
            Calendar c = Calendar.getInstance(Locale.US);
            c.clear();
            c.set(y, mo - 1, d, 12, 0, 0);
            int dow = c.get(Calendar.DAY_OF_WEEK); // 1 = Sunday
            // إسلام بيقرا التاريخ أرقام: «الثلاثاء، 22/12/2026» — مش أسماء شهور
            return WEEKDAYS[dow - 1] + "، " + dmy(iso);
        } catch (Exception e) {
            return "—";
        }
    }

    /**
     * fmtTime() → 12-hour with ص/م and a non-breaking space before the marker:
     * "16:00" → «4:00 م» · "09:30" → «9:30 ص» · empty → «—».
     */
    static String fmtTime(String t) {
        if (t == null || t.trim().isEmpty()) {
            return "—";
        }
        String s = t.trim();
        Matcher m = Pattern.compile("^(\\d{1,2}):(\\d{2})").matcher(s);
        if (!m.find()) {
            return s.length() > 5 ? s.substring(0, 5) : s;
        }
        int h = Integer.parseInt(m.group(1)) % 24;
        int h12 = (h % 12 == 0) ? 12 : h % 12;
        return h12 + ":" + m.group(2) + "\u00A0" + (h < 12 ? "ص" : "م");
    }

    /** .money — Western digits, comma grouping, no decimals. */
    static String money(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    /**
     * bookingWaText() from app.js, character for character:
     * «أهلاً {name}، تذكير بموعدك في {clinic} يوم {الأحد، 20 ديسمبر} الساعة {7:34 م}.
     *  لو محتاج تغيّر الموعد كلمنا. شكراً 🙏» — the time part is dropped when there is no time.
     */
    public static String bookingWhatsAppText(String clinicName, String patientName,
                                             String dayLabel, String timeText) {
        StringBuilder sb = new StringBuilder();
        sb.append("أهلاً ").append(patientName == null ? "" : patientName)
                .append("، تذكير بموعدك في ").append(clinicName == null ? "" : clinicName)
                .append(" يوم ").append(dayLabel == null ? "—" : dayLabel);
        if (timeText != null && !timeText.isEmpty() && !"—".equals(timeText)) {
            sb.append(" الساعة ").append(timeText);
        }
        sb.append(". لو محتاج تغيّر الموعد كلمنا. شكراً 🙏");
        return sb.toString();
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  STATUS — the page's own STATUS map plus the no-show override
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    private static final class Status {
        final String label;
        final int bg;
        final int fg;

        Status(String label, int bg, int fg) {
            this.label = label;
            this.bg = bg;
            this.fg = fg;
        }
    }

    private static Status statusOf(Booking b, Palette p) {
        if (b.noShow()) {
            return new Status("لم يحضر", p.dangerWeak, p.danger);
        }
        String s = b.status() == null ? "booked" : b.status();
        if ("arrived".equals(s)) {
            return new Status("وصل / مستني", p.warnWeak, p.warn);
        }
        if ("inchair".equals(s)) {
            return new Status("في الكرسي", p.warnWeak, p.warn);
        }
        if ("done".equals(s)) {
            return new Status("خلص", p.okWeak, p.ok);
        }
        if ("cancelled".equals(s)) {
            return new Status("ملغي", p.dangerWeak, p.danger);
        }
        return new Status("محجوز", p.primaryWeak, p.primary2);
    }

    /** Skin.pageTitle — 17.6sp under 560dp, 20sp above. One line to swap if the signature differs. */
    private static View pageTitle(Context ctx, String title) {
        return Skin.pageTitle(ctx, title);
    }

/* ══════════════════════════════════════════════════════════════════════════════════════════════
 *  ICONS — the page's own path data, verbatim
 * ══════════════════════════════════════════════════════════════════════════════════════════════ */

    private static final class Icons {
        /** edit: <path d="M4 20h4l10-10-4-4L4 16z"/><path d="M14.5 5.5l4 4"/> (16px) */
        static final String EDIT = "M4 20h4l10-10-4-4L4 16z M14.5 5.5l4 4";

        /** trash: <path d="M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13"/> (16px) */
        static final String TRASH = "M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13";

        /**
         * calendar: <rect x="3" y="5" width="18" height="16" rx="2.5"/><path d="M8 3v4M16 3v4M3 10h18"/>
         * The rect is written out as its rounded-rect path (same geometry, same radius 2.5).
         */
        static final String CALENDAR = "M5.5 5H18.5A2.5 2.5 0 0 1 21 7.5V18.5A2.5 2.5 0 0 1 18.5 21"
                + "H5.5A2.5 2.5 0 0 1 3 18.5V7.5A2.5 2.5 0 0 1 5.5 5Z M8 3v4M16 3v4M3 10h18";

        /** The filled WhatsApp glyph the page draws inside .wa-btn (19px). */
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
