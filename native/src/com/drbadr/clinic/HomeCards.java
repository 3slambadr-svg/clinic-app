package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.BidiFormatter;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextDirectionHeuristics;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.PathParser;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * HomeCards — the three cards below the fold on الرئيسية, built to his live web page.
 *
 * <pre>
 *   1. طابور النهاردة      + «كل الحجوزات» + rows + empty state
 *   2. متابعات قريبة (N)   day groups «النهارده (N)» / «بكره (N)», horizontal strip of cards
 *   3. مديونيات متأخرة (N) red border, alert icon, «عرض الكل», up to 6 red pills
 * </pre>
 *
 * Every size, colour, radius and icon path here is copied from the app's own styles.css / app.js
 * (the live page at 3slambadr-svg.github.io/clinic-app), and the phone rules from its ≤560px /
 * ≤900px blocks — that is what the native app shows. No value is eyeballed.
 *
 * Usage from the home screen:
 * <pre>
 *   LinearLayout cards = HomeCards.build(ctx, data, listener);   // 3 cards, 14dp apart
 *   homeScroll.addView(cards);
 *   // later, after a sync:
 *   HomeCards.refresh(cards, data, listener);
 * </pre>
 *
 * The helpers marked SKIN HOOK below are the only place styling is produced: each one encodes one
 * stylesheet rule, so the lead can swap its body for the matching Skin.* call without touching any
 * of the layout code. Text sizes are the stylesheet's px numbers used as sp (15px body, 16.32px h3,
 * 13.12px small button, 10.88px follow-up button, …), which is what the page's 1x CSS px mean here.
 *
 * The only external dependency is androidx.core.graphics.PathParser (in every Android project via
 * AppCompat) so the icons are drawn from the page's exact SVG path data, stroke 1.7, round caps.
 */
public final class HomeCards {

    private HomeCards() {
    }

    /* =====================================================================================
       DATA — the screen reads nothing else. One small interface plus three row types.
       ===================================================================================== */

    /** What the three cards render. No view code reads anything else. */
    public interface Data {

        /** Today's queue, already sorted by time, done and cancelled bookings removed (his page does the same). */
        List<QueueRow> todayQueue();

        /** How many of today's bookings are done — drives the empty state line and the hint under the queue. */
        int doneTodayCount();

        /**
         * Follow-ups that are not done and not cancelled, date &lt;= today+7, sorted exactly like his page:
         * today first, then past dates newest-first, then future dates ascending.
         */
        List<FuRow> upcomingFollowups();

        /** Every patient with an overdue balance, most urgent first. The card shows the first 6 and the total in its title. */
        List<OverdueRow> overdueDebts();
    }

    /** One row of طابور النهاردة. */
    public static final class QueueRow {

        public static final int BOOKED = 0;
        public static final int ARRIVED = 1;
        public static final int IN_CHAIR = 2;
        public static final int DONE = 3;
        public static final int CANCELLED = 4;

        public final String id;
        /** "16:00" — the view formats it as «4:00 م» like the page. */
        public final String time;
        public final String patientName;
        /** «حشو ليزر · 800 ج.م · خصم 50 ج.م» — the page's service/price/discount/notes line. May be empty. */
        public final String detail;
        /** One of BOOKED / ARRIVED / IN_CHAIR / DONE / CANCELLED. */
        public final int status;
        /** WhatsApp number; when empty the WhatsApp icon is not drawn. */
        public final String phone;

        public QueueRow(String id, String time, String patientName, String detail, int status, String phone) {
            this.id = id;
            this.time = time;
            this.patientName = patientName;
            this.detail = detail;
            this.status = status;
            this.phone = phone;
        }
    }

    /** One follow-up card inside متابعات قريبة. */
    public static final class FuRow {

        public final String id;
        public final String patientId;
        public final String patientName;
        /** "2026-12-22" — shown as 22/12 (or 22/12/2026 when the year is not this one), like the page. */
        public final String dateIso;
        /** Days from today: 0 = today, 1 = tomorrow, negative = late. Drives the day badge. */
        public final int daysFromToday;
        /** How late the follow-up is in days; 0 when not late. Rendered as «متأخر N أيام» in red. */
        public final int lateDays;
        /** His free note, e.g. «متابع من 19/12/2026». May be empty. */
        public final String note;
        /** Missed visits; rendered as «غاب N مرة» after the note, like the page. */
        public final int missedCount;
        public final boolean undoable;
        /** Follow-up interval in days: 1 / 2 / 7 / 15 / 30 → «كل يوم» / «كل يومين» / «كل أسبوع» / «كل 15 يوم» / «كل شهر». */
        public final int everyDays;
        /** Patient balance: > 0 → «عليه X ج.م», &lt; 0 → «له X ج.م», 0 + hasCharges → «مسدد», else no pill. */
        public final double balance;
        public final boolean hasCharges;
        public final String phone;

        public FuRow(String id, String patientId, String patientName, String dateIso, int daysFromToday,
                     int lateDays, String note, int missedCount, int everyDays, double balance,
                     boolean hasCharges, String phone, boolean undoable) {
            this.id = id;
            this.patientId = patientId;
            this.patientName = patientName;
            this.dateIso = dateIso;
            this.daysFromToday = daysFromToday;
            this.lateDays = lateDays;
            this.note = note;
            this.missedCount = missedCount;
            this.undoable = undoable;
            this.everyDays = everyDays;
            this.balance = balance;
            this.hasCharges = hasCharges;
            this.phone = phone;
        }
    }

    /** One red pill in مديونيات متأخرة. */
    public static final class OverdueRow {

        public final String patientId;
        public final String patientName;
        public final double amount;
        /** Days past the overdue threshold; rendered as «متأخر N يوم». */
        public final int daysLate;

        public OverdueRow(String patientId, String patientName, double amount, int daysLate) {
            this.patientId = patientId;
            this.patientName = patientName;
            this.amount = amount;
            this.daysLate = daysLate;
        }
    }

    /** Every tap in the three cards. Override only what the screen needs; the rest do nothing. */
    public abstract static class Listener {

        /** «كل الحجوزات» in طابور النهاردة → #/bookings. */
        public void onAllBookings() {
        }

        /** «ضيف حجز» in the queue empty state → new booking. */
        public void onNewBooking() {
        }

        /** «وصل» on a booked row → status arrived. */
        public void onQueueCheckIn(QueueRow row) {
        }

        /** «دخل» on an arrived row → status in chair. */
        public void onQueueInChair(QueueRow row) {
        }

        /** «خلص» on an in-chair row → the checkout modal, then the row leaves the queue. */
        public void onQueueCheckout(QueueRow row) {
        }

        /** The WhatsApp icon on a queue row (greeting text «أهلاً &lt;name&gt;، عيادة &lt;clinic&gt; 👋»). */
        /** الحذف النهائي للحجز — بيتأكد الأول باسم المريض ووقته، وبعدها بيتنفّذ. */
        public void onQueueDelete(QueueRow row) {
        }

        public void onQueueWhatsApp(QueueRow row) {
        }

        /** «حضر» → creates the booking in the queue so the payment is recorded from it. */
        public void onFollowupAttended(FuRow row) {
        }

        /** «لم يحضر» → missed count +1 and the follow-up moves on by its interval. */
        public void onFollowupMissed(FuRow row) {
        }

        /** «إلغاء المتابعة» — ask first, like the page does. */
        public void onFollowupCancel(FuRow row) {
        }

        /** The «كل يومين · تعديل» chip → the interval picker. */
        /** «رجّعه النهاردة» — للمتابعة اللي اتسجلت ما حضرتش (زي شاشة المتابعات). */
        public void onFollowupUndo(FuRow row) {
        }

        public void onFollowupEditEvery(FuRow row) {
        }

        /** «فتح» → the patient file. */
        public void onFollowupOpen(FuRow row) {
        }

        /** The round green button → WhatsApp reminder on the clinic's WhatsApp Business. */
        public void onFollowupWhatsApp(FuRow row) {
        }

        /** A red debt pill → that patient's file. */
        public void onOverdueOpen(OverdueRow row) {
        }

        /** «عرض الكل» → #/accounts. */
        public void onOverdueSeeAll() {
        }
    }

    /* =====================================================================================
       Public API
       ===================================================================================== */

    /** Builds the three cards in page order, 14dp apart, RTL. */
    public static LinearLayout build(Context ctx, Data data, Listener listener) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh(root, data, listener);
        return root;
    }

    /** Rebuilds the cards in place after a sync. */
    public static void refresh(LinearLayout root, Data data, Listener listener) {
        if (root == null || data == null) {
            return;
        }
        Listener l = listener != null ? listener : new Listener() {
        };
        root.removeAllViews();
        root.addView(queueCard(root.getContext(), data, l));
        root.addView(followupCard(root.getContext(), data, l));
        // The page hides the debt card completely when nothing is overdue.
        if (data.overdueDebts() != null && !data.overdueDebts().isEmpty()) {
            root.addView(overdueCard(root.getContext(), data, l));
        }
    }

    /* =====================================================================================
       SKIN HOOKS — one stylesheet rule each. Swap a body for the matching Skin.* call.
       ===================================================================================== */

    /** CSS px → dp. Skin.dp(ctx, v). */
    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    /** Cairo 400/600/700/800. Skin.typeface(weight) — the page loads Cairo from Google Fonts. */
    static Typeface face(int weight) {
        if (weight >= 700) {
            return Typeface.create("sans-serif", Typeface.BOLD);
        }
        if (weight == 600) {
            return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
        return Typeface.create("sans-serif", Typeface.NORMAL);
    }

    /** A text style from the page: size in px→sp, colour, weight. Skin.text(...). */
    static TextView tv(Context c, CharSequence s, float sizePx, int color, int weight) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizePx);
        t.setTextColor(color);
        t.setTypeface(face(weight));
        t.setIncludeFontPadding(true);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }

    /** background + 1px border + radius, i.e. the page's `background / border / border-radius`. Skin.bg(...). */
    static GradientDrawable bg(Context c, int fill, int stroke, float strokePx, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(c, radiusPx));
        if (stroke != 0 && strokePx > 0f) {
            d.setStroke(dp(c, strokePx), stroke);
        }
        return d;
    }

    /* ---- icons: exact SVG path data from the app, viewBox 0 0 24 24, stroke 1.7 ---- */

    private static final String P_CALENDAR_BARS = "M8 3v4M16 3v4M3 10h18";
    private static final String P_ALERT_TRIANGLE = "M12 3.5 21 20H3z";
    private static final String P_ALERT_MARK = "M12 9.5v5M12 17.4v.1";
    /** icon('trash') من app.js:207 — نفس المسار بالحرف. */
    static final String P_TRASH = "M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13";
    private static final String P_CHAT = "M21 11.5a8.5 8.5 0 0 1-12.3 7.6L3.5 21l1.9-5.2A8.5 8.5 0 1 1 21 11.5z";

    /** The WhatsApp glyph the round button uses (fill, not stroke). */
    private static final String P_WA =
            "M17.472 14.382c-.297-.149-1.758-.867-2.03-.967-.273-.099-.471-.148-.67.15-.197.297-.767.966-.94 1.164"
                    + "-.173.199-.347.223-.644.075-.297-.15-1.255-.463-2.39-1.475-.883-.788-1.48-1.761-1.653-2.059"
                    + "-.173-.297-.018-.458.13-.606.134-.133.298-.347.446-.52.149-.174.198-.298.298-.497"
                    + ".099-.198.05-.371-.025-.52-.075-.149-.669-1.612-.916-2.207-.242-.579-.487-.5-.669-.51"
                    + "a12.8 12.8 0 0 0-.57-.01c-.198 0-.52.074-.792.372-.272.297-1.04 1.016-1.04 2.479"
                    + " 0 1.462 1.065 2.875 1.213 3.074.149.198 2.096 3.2 5.077 4.487.709.306 1.262.489 1.694.625"
                    + ".712.227 1.36.195 1.872.118.571-.085 1.758-.719 2.006-1.413.248-.694.248-1.289.173-1.413"
                    + "-.074-.124-.272-.198-.57-.347m-5.421 7.403h-.004a9.87 9.87 0 0 1-5.031-1.378l-.361-.214"
                    + "-3.741.982.998-3.648-.235-.374a9.86 9.86 0 0 1-1.51-5.26c.001-5.45 4.436-9.884 9.888-9.884"
                    + " 2.64 0 5.122 1.03 6.988 2.898a9.825 9.825 0 0 1 2.893 6.994c-.003 5.45-4.437 9.884-9.885 9.884"
                    + "m8.413-18.297A11.815 11.815 0 0 0 12.05 0C5.495 0 .16 5.335.157 11.892c0 2.096.547 4.142 1.588 5.945"
                    + "L.057 24l6.305-1.654a11.882 11.882 0 0 0 5.683 1.448h.005c6.554 0 11.89-5.335 11.893-11.893"
                    + "a11.821 11.821 0 0 0-3.48-8.413Z";

    /** SVG path data → Path. */
    static Path p(String data) {
        Path path = PathParser.createPathFromPathData(data);
        return path != null ? path : new Path();
    }

    /** The page's `<rect …rx>` icons. */
    static Path rect(float x, float y, float w, float h, float r) {
        Path path = new Path();
        path.addRoundRect(new RectF(x, y, x + w, y + h), r, r, Path.Direction.CW);
        return path;
    }

    /** A line icon: viewBox 24×24, stroke 1.7, round caps, drawn at sizePx. Skin.icon(...). */
    static View icon(Context c, int sizePx, int color, Path... paths) {
        final int size = dp(c, sizePx);
        final Path[] ps = paths;
        final int col = color;
        View v = new View(c) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                float s = getWidth() / 24f;
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(1.7f);
                paint.setColor(col);
                paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setStrokeJoin(Paint.Join.ROUND);
                canvas.save();
                canvas.scale(s, s);
                for (Path path : ps) {
                    canvas.drawPath(path, paint);
                }
                canvas.restore();
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        return v;
    }

    /** A sizePx icon centred in a boxPx tap target (the page's `.icon-btn`: 17px icon, 6px padding). */
    static View iconBox(Context c, int sizePx, int boxPx, int color, View.OnClickListener click, Path... paths) {
        FrameLayout box = new FrameLayout(c);
        View ic = icon(c, sizePx, color, paths);
        FrameLayout.LayoutParams ip = new FrameLayout.LayoutParams(dp(c, sizePx), dp(c, sizePx));
        ip.gravity = Gravity.CENTER;
        box.addView(ic, ip);
        box.setLayoutParams(new LinearLayout.LayoutParams(dp(c, boxPx), dp(c, boxPx)));
        if (click != null) {
            box.setOnClickListener(click);
        }
        return box;
    }

    /** The round WhatsApp button: 38px circle #25d366 with the white glyph at 19px. Skin.waButton(...). */
    static View waButton(Context c, View.OnClickListener click) {
        final int size = dp(c, 38);
        final float glyphDp = dp(c, 19);
        final Path glyph = p(P_WA);
        View v = new View(c) {
            private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas canvas) {
                fill.setColor(C_WA);
                canvas.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f, fill);
                float s = glyphDp / 24f;
                canvas.save();
                canvas.translate((getWidth() - 24f * s) / 2f, (getHeight() - 24f * s) / 2f);
                canvas.scale(s, s);
                ink.setColor(Color.WHITE);
                ink.setStyle(Paint.Style.FILL);
                canvas.drawPath(glyph, ink);
                canvas.restore();
            }
        };
        v.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        v.setContentDescription("واتساب");
        v.setOnClickListener(click);
        return v;
    }

    /** Wraps a Runnable as a click listener (no-op when null). */
    static View.OnClickListener tap(final Runnable r) {
        if (r == null) {
            return null;
        }
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                r.run();
            }
        };
    }

    /* =====================================================================================
       Design tokens — exact values from styles.css :root
       ===================================================================================== */

    static int C_SURFACE() { return Skin.SURFACE; }
    static int C_SURFACE_2() { return Skin.SURFACE2; }
    static int C_TEXT() { return Skin.TEXT; }
    static int C_MUTED() { return Skin.MUTED; }
    static int C_LINE() { return Skin.LINE; }
    static int C_PRIMARY() { return Skin.PRIMARY; }
    static int C_PRIMARY_2() { return Skin.PRIMARY_DARK; }
    static int C_PRIMARY_WEAK() { return Skin.PRIMARY_WEAK; }
    static int C_DANGER() { return Skin.DANGER; }
    static int C_DANGER_WEAK() { return Skin.DANGER_WEAK; }
    static int C_WARN() { return Skin.WARN; }
    static int C_WARN_WEAK() { return Skin.WARN_WEAK; }
    static int C_OK() { return Skin.OK; }
    static int C_OK_WEAK() { return Skin.OK_WEAK; }
    static final int C_FU_TODAY = 0xFFA16207;       // --fu-today
    static int C_FU_TODAY_WEAK() { return Skin.FU_TODAY_WEAK; }
    static int C_FU_TODAY_LINE() { return Skin.FU_TODAY_LINE; }
    static int C_FU_TODAY_BG() { return Skin.dark ? 0xFF221D10 : 0xFFFDF7EA; }
    static final int C_FU_TOMORROW = 0xFF2563A8;    // --fu-tomorrow
    static int C_FU_TOMORROW_WEAK() { return Skin.FU_TOMORROW_WEAK; }
    static int C_FU_TOMORROW_LINE() { return Skin.FU_TOMORROW_LINE; }
    static int C_FU_TOMORROW_BG() { return Skin.dark ? 0xFF101A24 : 0xFFF2F7FD; }
    static final int C_WA = 0xFF25D366;             // WhatsApp button green

    /* =====================================================================================
       Small helpers shared by the three cards
       ===================================================================================== */

    private static final DecimalFormat MONEY =
            new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));

    /** «2,400 ج.م» — number LTR + bold, then ج.م at .72em in muted, exactly like the page's money(). */
    static CharSequence money(double v) {
        double rounded = Math.round(v * 100d) / 100d;
        String num = MONEY.format(rounded);
        String wrapped = BidiFormatter.getInstance().unicodeWrap(num, TextDirectionHeuristics.LTR);
        SpannableStringBuilder sb = new SpannableStringBuilder(wrapped);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, wrapped.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(' ');
        int unit = sb.length();
        sb.append("ج.م");
        sb.setSpan(new RelativeSizeSpan(0.72f), unit, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(C_MUTED()), unit, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** «16:00» → «4:00 م», like fmtTime() on the page (12-hour + ص/م, non-breaking space). */
    static String fmtTime(String hhmm) {
        if (TextUtils.isEmpty(hhmm)) {
            return "—";
        }
        String s = hhmm.trim();
        int colon = s.indexOf(':');
        if (colon < 1) {
            return s;
        }
        int h;
        int m;
        try {
            h = Integer.parseInt(s.substring(0, colon));
            m = Integer.parseInt(s.substring(colon + 1, Math.min(s.length(), colon + 3)));
        } catch (NumberFormatException e) {
            return s;
        }
        int h12 = h % 12;
        if (h12 == 0) {
            h12 = 12;
        }
        return h12 + ":" + (m < 10 ? "0" + m : String.valueOf(m)) + '\u00A0' + (h < 12 ? "ص" : "م");
    }

    /**
     * التاريخ اللي بيتعرض في كارت المتابعة. الصفحة بتكتب «22/12» لو السنة دي،
     * لكن د اسلام بيقرا التاريخ أرقام وبضايقته صيغتين في نفس الكارت — فبنكتب dd/MM/yyyy دايمًا.
     */
    static String dm(String iso) {
        if (iso == null || iso.length() < 10) {
            return "—";
        }
        String y = iso.substring(0, 4);
        String mo = iso.substring(5, 7);
        String d = iso.substring(8, 10);
        return d + "/" + mo + "/" + y;
    }

    /** initials(): the first letter of the name. */
    static String initial(String name) {
        String n = name == null ? "" : name.trim();
        return n.isEmpty() ? "؟" : n.substring(0, 1);
    }

    /** fuEveryLabel(). */
    static String everyLabel(int n) {
        int d = Math.max(1, n);
        switch (d) {
            case 1:
                return "كل يوم";
            case 2:
                return "كل يومين";
            case 7:
                return "كل أسبوع";
            case 15:
                return "كل 15 يوم";
            case 30:
                return "كل شهر";
            default:
                return "كل " + d + " أيام";
        }
    }

    /** lateText(). */
    static String lateText(int days) {
        if (days <= 0) {
            return "";
        }
        if (days == 1) {
            return "متأخر يوم";
        }
        if (days == 2) {
            return "متأخر يومين";
        }
        if (days <= 10) {
            return "متأخر " + days + " أيام";
        }
        return "متأخر " + days + " يوم";
    }

    /**
     * A button exactly as the page's `.btn`: padding, radius, colours, and the CSS height
     * (padding × 2 + font × line-height 1.6 + border × 2). Skin.button(...).
     */
    static TextView button(Context c, CharSequence label, int textColor, int fill, int stroke,
                           float radiusPx, float padV, float padH, float sizePx, int weight,
                           View.OnClickListener click) {
        TextView t = tv(c, label, sizePx, textColor, weight);
        t.setGravity(Gravity.CENTER);
        t.setBackground(bg(c, fill, stroke, stroke == 0 ? 0f : 1f, radiusPx));
        t.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        t.setMinimumHeight(dp(c, padV * 2f + sizePx * 1.6f + (stroke == 0 ? 0f : 2f)));
        t.setSingleLine(true);
        if (click != null) {
            t.setOnClickListener(click);
        }
        return t;
    }

    /** The page's `.pill`: 999px radius, .74rem by default. Skin.pill(...). */
    static TextView pill(Context c, CharSequence label, int textColor, int fill, int stroke,
                         float sizePx, int weight, float padV, float padH) {
        TextView t = tv(c, label, sizePx, textColor, weight);
        t.setGravity(Gravity.CENTER);
        t.setBackground(bg(c, fill, stroke, stroke == 0 ? 0f : 1f, 999f));
        t.setPadding(dp(c, padH), dp(c, padV), dp(c, padH), dp(c, padV));
        t.setMinimumHeight(dp(c, padV * 2f + sizePx * 1.6f + (stroke == 0 ? 0f : 2f)));
        t.setSingleLine(true);
        return t;
    }

    /** Card heading: h3 = 1.02rem = 16.32px / 700 / text colour. Skin.h3(...). */
    static TextView heading(Context c, CharSequence s) {
        TextView t = tv(c, s, 16.32f, C_TEXT(), 700);
        t.setLineSpacing(0f, 1.3f);
        return t;
    }

    /** The page's `.card`: surface, 1px #dde5ea, radius 16, padding 16, soft shadow, 14px top gap. Skin.card(...). */
    static LinearLayout card(Context c) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        card.setBackground(bg(c, C_SURFACE(), C_LINE(), 1f, 16f));
        card.setPadding(dp(c, 16), dp(c, 16), dp(c, 16), dp(c, 16));
        card.setElevation(dp(c, 2));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, 14);
        card.setLayoutParams(p);
        return card;
    }

    /** `.row`: horizontal, vertically centred, 10px gap, RTL. */
    static LinearLayout row(Context c) {
        LinearLayout r = new LinearLayout(c);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return r;
    }

    /** The dashed 1px rule above a follow-up card's action row. */
    static View dashedRule(Context c) {
        View v = new View(c);
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(Color.TRANSPARENT);
        d.setStroke(dp(c, 1), C_LINE(), dp(c, 3), dp(c, 3));
        v.setBackground(d);
        return v;
    }

    /** The «كل الحجوزات» / «عرض الكل» ghost button: 13.12px/600, white, 1px line, radius 10, padding 6/11. */
    static TextView ghostSmall(Context c, CharSequence label, View.OnClickListener click) {
        return button(c, label, C_TEXT(), C_SURFACE(), C_LINE(), 10f, 6f, 11f, 13.12f, 600, click);
    }

    /* =====================================================================================
       1 — طابور النهاردة
       ===================================================================================== */

    static View queueCard(Context c, Data data, Listener l) {
        final LinearLayout card = card(c);
        final List<QueueRow> queue = data.todayQueue() != null ? data.todayQueue() : new ArrayList<QueueRow>();
        final int done = data.doneTodayCount();

        LinearLayout head = row(c);
        String title = "طابور النهاردة" + (queue.isEmpty() ? "" : " (" + queue.size() + ")");
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        head.addView(heading(c, title), tp);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMarginStart(dp(c, 10));
        head.addView(ghostSmall(c, "كل الحجوزات", tap(new Runnable() {
            @Override
            public void run() {
                l.onAllBookings();
            }
        })), bp);
        card.addView(head);

        if (queue.isEmpty()) {
            card.addView(queueEmpty(c, done, l), fullWidth(c, 0));
            return card;
        }

        LinearLayout list = new LinearLayout(c);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 10);
        card.addView(list, lp);
        for (int i = 0; i < queue.size(); i++) {
            LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) {
                ip.topMargin = dp(c, 8); // .queue gap:8px
            }
            list.addView(queueItem(c, queue.get(i), l), ip);
        }

        if (done > 0) {
            TextView hint = tv(c, done + " خلصوا النهاردة وخرجوا من الطابور — موجودين في «كل الحجوزات» وفي سجل المريض.",
                    12.48f, C_MUTED(), 400);
            hint.setLineSpacing(0f, 1.5f);
            LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            hp.topMargin = dp(c, 10);
            card.addView(hint, hp);
        }
        return card;
    }

    /** The empty state: 34px calendar at 50%, the line, then the soft «ضيف حجز» button. */
    static View queueEmpty(Context c, int done, Listener l) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(c, 14), dp(c, 34), dp(c, 14), dp(c, 34));

        View ic = icon(c, 34, C_MUTED(), rect(3f, 5f, 18f, 16f, 2.5f), p(P_CALENDAR_BARS));
        ic.setAlpha(0.5f);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(c, 34), dp(c, 34));
        ip.bottomMargin = dp(c, 8);
        box.addView(ic, ip);

        TextView line = tv(c, done > 0 ? "الطابور فاضي — كل اللي النهاردة خلصوا." : "مفيش حجوزات النهاردة لسه.",
                15f, C_MUTED(), 400);
        line.setGravity(Gravity.CENTER);
        box.addView(line);

        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = dp(c, 10);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(button(c, "ضيف حجز", C_PRIMARY_2(), C_PRIMARY_WEAK(), 0, 10f, 6f, 11f, 13.12f, 600,
                tap(new Runnable() {
                    @Override
                    public void run() {
                        l.onNewBooking();
                    }
                })), ap);
        return box;
    }

    /**
     * One queue row at phone width, exactly the ≤560px rules: the time on its own line, then the
     * name (and its service/price line), then the status pill + the action button + WhatsApp,
     * that last row packed to the left like the page does.
     */
    static View queueItem(Context c, final QueueRow r, final Listener l) {
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(bg(c, C_SURFACE(), C_LINE(), 1f, 13f));
        box.setPadding(dp(c, 12), dp(c, 11), dp(c, 12), dp(c, 11));
        if (r.status == QueueRow.DONE) {
            box.setAlpha(0.6f); // .q-item.done
        }

        // .t — 15px/700 in --primary-2, min-width 56px
        TextView time = tv(c, fmtTime(r.time), 15f, C_PRIMARY_2(), 700);
        time.setMinimumWidth(dp(c, 56));
        box.addView(time);

        // .who b — the name, wraps to two lines like the page
        TextView name = tv(c, r.patientName == null ? "" : r.patientName, 15f, C_TEXT(), 700);
        name.setLineSpacing(0f, 1.4f);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.topMargin = dp(c, 10); // .q-item gap:10px
        box.addView(name, np);

        // .who small — service · price · discount · notes, one line, ellipsised
        if (!TextUtils.isEmpty(r.detail)) {
            TextView detail = tv(c, r.detail, 12.5f, C_MUTED(), 400);
            detail.setSingleLine(true);
            detail.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(detail);
        }

        // status pill + action button + WhatsApp, packed at the left (page: margin-inline-start:auto on the pill)
        LinearLayout actions = new LinearLayout(c);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.END);
        actions.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams apl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        apl.topMargin = dp(c, 10);
        box.addView(actions, apl);

        TextView state = pill(c, statusLabel(r.status), statusTextColor(r.status), statusFill(r.status),
                0, 11.84f, 400, 3f, 9f);
        LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spl.setMarginEnd(dp(c, 10));
        actions.addView(state, spl);

        final Runnable action = queueAction(r, l);
        if (action != null) {
            LinearLayout.LayoutParams bpl = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bpl.setMarginEnd(dp(c, 10));
            actions.addView(button(c, queueActionLabel(r.status), Color.WHITE, C_PRIMARY(), 0,
                    10f, 6f, 11f, 13.12f, 600, tap(action)), bpl);
        }
        if (!TextUtils.isEmpty(r.phone)) {
            View wa = iconBox(c, 17, 29, C_TEXT(), tap(new Runnable() {
                @Override
                public void run() {
                    l.onQueueWhatsApp(r);
                }
            }), p(P_CHAT));
            wa.setContentDescription("واتساب");
            actions.addView(wa);
        }
        // سلة الحذف النهائي — نفس أيقونة الصفحة (trash 16) بنفس مكان زر الأيقونات
        View del = iconBox(c, 16, 29, C_MUTED(), tap(new Runnable() {
            @Override
            public void run() {
                l.onQueueDelete(r);
            }
        }), p(P_TRASH));
        del.setContentDescription("حذف الحجز");
        actions.addView(del);
        return box;
    }

    static String queueActionLabel(int status) {
        switch (status) {
            case QueueRow.BOOKED:
                return "وصل";
            case QueueRow.ARRIVED:
                return "دخل";
            case QueueRow.IN_CHAIR:
                return "خلص";
            default:
                return null;
        }
    }

    static Runnable queueAction(final QueueRow r, final Listener l) {
        switch (r.status) {
            case QueueRow.BOOKED:
                return new Runnable() {
                    @Override
                    public void run() {
                        l.onQueueCheckIn(r);
                    }
                };
            case QueueRow.ARRIVED:
                return new Runnable() {
                    @Override
                    public void run() {
                        l.onQueueInChair(r);
                    }
                };
            case QueueRow.IN_CHAIR:
                return new Runnable() {
                    @Override
                    public void run() {
                        l.onQueueCheckout(r);
                    }
                };
            default:
                return null;
        }
    }

    /** STATUS map on the page: محجوز info · وصل / مستني warn · في الكرسي warn · خلص ok · ملغي danger. */
    static String statusLabel(int status) {
        switch (status) {
            case QueueRow.ARRIVED:
                return "وصل / مستني";
            case QueueRow.IN_CHAIR:
                return "في الكرسي";
            case QueueRow.DONE:
                return "خلص";
            case QueueRow.CANCELLED:
                return "ملغي";
            default:
                return "محجوز";
        }
    }

    static int statusFill(int status) {
        switch (status) {
            case QueueRow.ARRIVED:
            case QueueRow.IN_CHAIR:
                return C_WARN_WEAK();
            case QueueRow.DONE:
                return C_OK_WEAK();
            case QueueRow.CANCELLED:
                return C_DANGER_WEAK();
            default:
                return C_PRIMARY_WEAK();
        }
    }

    static int statusTextColor(int status) {
        switch (status) {
            case QueueRow.ARRIVED:
            case QueueRow.IN_CHAIR:
                return C_WARN();
            case QueueRow.DONE:
                return C_OK();
            case QueueRow.CANCELLED:
                return C_DANGER();
            default:
                return C_PRIMARY_2();
        }
    }

    /* =====================================================================================
       2 — متابعات قريبة (N)
       ===================================================================================== */

    static View followupCard(Context c, Data data, Listener l) {
        LinearLayout card = card(c);
        List<FuRow> all = data.upcomingFollowups() != null ? data.upcomingFollowups() : new ArrayList<FuRow>();
        card.addView(heading(c, "متابعات قريبة (" + all.size() + ")"));

        if (all.isEmpty()) {
            TextView none = tv(c, "مفيش متابعات مسجلة.", 13.12f, C_MUTED(), 400);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(c, 8);
            card.addView(none, p);
            return card;
        }

        // one section per follow-up date, in the order the data gives (today, past, future) — fuDayGroups()
        boolean first = true;
        int i = 0;
        while (i < all.size()) {
            String date = all.get(i).dateIso;
            List<FuRow> group = new ArrayList<>();
            int j = i;
            while (j < all.size() && sameDate(all.get(j).dateIso, date)) {
                group.add(all.get(j));
                j++;
            }
            TextView sec = tv(c, groupLabel(group.get(0)) + " (" + group.size() + ")", 12.48f, C_MUTED(), 700);
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            sp.topMargin = dp(c, first ? 10 : 12); // .fu-sec 12px, .fu-sec:first-child 10px
            sp.bottomMargin = dp(c, 2);
            card.addView(sec, sp);
            LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            card.addView(strip(c, group, l), stp);
            first = false;
            i = j;
        }
        // السجل مش بيتمسح: اللي حضر أو ما حضرش بيتنقل لملف المريض — بنقولها صريحة عشان
        // ما يبقاش فيه «راح فين؟» (ده اللي إسلام سأله بالحرف)
        TextView where = tv(c, "اللي حضر أو ما حضرش بيتنقل في ملف المريض تحت «متابعات» — مش بيتمسح، ومن هناك تقدر ترجّعه النهاردة.",
                12.48f, C_MUTED(), 400);
        where.setLineSpacing(0f, 1.5f);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(c, 10);
        card.addView(where, wp);
        return card;
    }

    static boolean sameDate(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** fuDayGroups(): «النهارده», «بكره», otherwise dd/MM plus « · متأخرة» for past dates. */
    static String groupLabel(FuRow r) {
        if (r.daysFromToday == 0) {
            return "النهارده";
        }
        if (r.daysFromToday == 1) {
            return "بكره";
        }
        return dm(r.dateIso) + (r.daysFromToday < 0 ? " · متأخرة" : "");
    }

    /**
     * `.fu-strip` في الصفحة شريط أفقي بكروت بعرض 86% — على تليفون 360dp الكارت يطلع 261dp،
     * والاسم ياخد 89dp بس فيتقطع كلمة كلمة، والكارت اللي جنبه يبان مقطوع من طرف الشاشة
     * (ده اللي د اسلام شافه). فبنعرض نفس الكروت بنفس الترتيب، كارت تحت كارت بعرض الشاشة.
     */
    /**
     * .fu-strip في الصفحة بالحرف: كروت المتابعة في شريط أفقي بيتسحب بالجنب،
     * كل كارت ٨٦٪ من عرض الشاشة وبحد أقصى ٣٤٠dp، والسحب لتحت بيمشي الصفحة عادي.
     * ده اللي إسلام قصده بـ«بالعرض زي صفحة الويب».
     */
    /**
     * «متابعات قريبة» بالطول: كارت تحت كارت بعرض الشاشة، زي ما كانت الأول.
     * (إسلام جرّب الشريط الأفقي وقال ارجعوا بالطول — فده اللي بيمشي.)
     */
    static View strip(Context c, List<FuRow> rows, Listener l) {
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        for (int i = 0; i < rows.size(); i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) p.topMargin = dp(c, 8);   // .queue gap:8px
            col.addView(fuItem(c, rows.get(i), l), p);
        }
        return col;
    }

    /** One follow-up card, exactly as fuCard(): badge, avatar + who, 94px quick column, dashed rule, actions row. */
    static View fuItem(Context c, final FuRow r, final Listener l) {
        final boolean today = r.daysFromToday == 0;
        final boolean tomorrow = r.daysFromToday == 1;
        final int border = today ? C_FU_TODAY_LINE() : tomorrow ? C_FU_TOMORROW_LINE() : C_LINE();
        final int fill = today ? C_FU_TODAY_BG() : tomorrow ? C_FU_TOMORROW_BG() : C_SURFACE();

        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setBackground(bg(c, fill, border, 1f, 16f));
        box.setPadding(dp(c, 14), dp(c, 14), dp(c, 14), dp(c, 12));

        // .fu-badge — own line, on the left of the card
        if (today || tomorrow) {
            TextView badge = tv(c, today ? "النهارده" : "بكره", 10.88f,
                    today ? C_FU_TODAY : C_FU_TOMORROW, 800);
            badge.setBackground(bg(c, today ? C_FU_TODAY_WEAK() : C_FU_TOMORROW_WEAK(), border, 1f, 999f));
            badge.setPadding(dp(c, 10), dp(c, 2), dp(c, 10), dp(c, 2));
            badge.setGravity(Gravity.CENTER);
            // سطر لوحده والشارة على الشمال: .fu-badge{order:-1; margin-inline-start:auto}
            LinearLayout badgeRow = new LinearLayout(c);
            badgeRow.setOrientation(LinearLayout.HORIZONTAL);
            badgeRow.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            badgeRow.setGravity(Gravity.END);
            badgeRow.addView(badge, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout.LayoutParams brp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            brp.bottomMargin = dp(c, 2);
            box.addView(badgeRow, brp);
        }

        // .fu-top — [fu-id (avatar + who)] [fu-quick 94px]
        LinearLayout top = new LinearLayout(c);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.TOP);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = dp(c, (today || tomorrow) ? 8 : 2);
        box.addView(top, tp);

        LinearLayout id = new LinearLayout(c);
        id.setOrientation(LinearLayout.HORIZONTAL);
        id.setGravity(Gravity.TOP);
        id.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView avatar = tv(c, initial(r.patientName), 15f, C_PRIMARY_2(), 800);
        avatar.setGravity(Gravity.CENTER);
        avatar.setBackground(bg(c, C_PRIMARY_WEAK(), 0, 0, 12f));
        LinearLayout.LayoutParams avp = new LinearLayout.LayoutParams(dp(c, 40), dp(c, 40));
        avp.setMarginEnd(dp(c, 10));
        id.addView(avatar, avp);

        LinearLayout who = new LinearLayout(c);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView name = tv(c, r.patientName == null ? "" : r.patientName, 15.2f, C_TEXT(), 700);
        name.setLineSpacing(0f, 1.45f);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        np.bottomMargin = dp(c, 2);
        who.addView(name, np);

        TextView when = tv(c, dm(r.dateIso), 13.12f, C_TEXT(), 700);
        when.setLineSpacing(0f, 1.55f);
        who.addView(when);

        if (r.lateDays > 0) {
            TextView late = tv(c, lateText(r.lateDays), 12.48f, C_DANGER(), 700);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(c, 2);
            who.addView(late, lp);
        }

        CharSequence note = noteText(r);
        if (note != null) {
            TextView nt = tv(c, note, 12.16f, C_MUTED(), 400);
            nt.setLineSpacing(0f, 1.5f);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(c, 1);
            who.addView(nt, lp);
        }

        CharSequence bal = balanceText(r.balance, r.hasCharges);
        if (bal != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(c, 5);
            who.addView(moneyPill(c, bal, r.balance), lp);
        }

        id.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(id, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // .fu-quick — عمود ٩٤px جنب الهوية، أزراره فوق بعض: حضر / لم يحضر / إلغاء المتابعة.
        // (styles.css:477 .fu-item .fu-quick{flex-direction:column;width:94px;flex:0 0 94px})
        LinearLayout quick = new LinearLayout(c);
        quick.setOrientation(LinearLayout.VERTICAL);
        quick.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams qlp = new LinearLayout.LayoutParams(dp(c, 94),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        qlp.setMarginStart(dp(c, 10)); // .fu-top{gap:10px}
        top.addView(quick, qlp);

        TextView attended = button(c, "حضر", C_PRIMARY_2(), C_PRIMARY_WEAK(), 0, 10f, 3f, 4f, 10.88f, 600,
                tap(new Runnable() {
                    @Override
                    public void run() {
                        l.onFollowupAttended(r);
                    }
                }));
        quick.addView(attended, quickColLp(c, 0));

        TextView missed = button(c, "لم يحضر", C_TEXT(), C_SURFACE(), C_LINE(), 10f, 3f, 4f, 10.88f, 600,
                tap(new Runnable() {
                    @Override
                    public void run() {
                        l.onFollowupMissed(r);
                    }
                }));
        quick.addView(missed, quickColLp(c, 5));

        TextView cancel = tv(c, "إلغاء المتابعة", 10.88f, C_MUTED(), 600);
        cancel.setGravity(Gravity.CENTER);
        cancel.setBackground(bg(c, Color.TRANSPARENT, 0, 0, 10f));
        cancel.setPadding(dp(c, 4), dp(c, 3), dp(c, 4), dp(c, 3));
        cancel.setPaintFlags(cancel.getPaintFlags() | Paint.UNDERLINE_TEXT_FLAG);
        cancel.setOnClickListener(tap(new Runnable() {
            @Override
            public void run() {
                l.onFollowupCancel(r);
            }
        }));
        quick.addView(cancel, quickColLp(c, 5));

        // dashed rule + .fu-actions (WhatsApp · فتح · interval chip), packed to the right like the page
        LinearLayout.LayoutParams rule = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 1));
        rule.topMargin = dp(c, 14);
        box.addView(dashedRule(c), rule);

        LinearLayout acts = new LinearLayout(c);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        acts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = dp(c, 12);
        box.addView(acts, alp);

        if (!TextUtils.isEmpty(r.phone)) {
            LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(dp(c, 38), dp(c, 38));
            wp.setMarginEnd(dp(c, 6));
            acts.addView(waButton(c, tap(new Runnable() {
                @Override
                public void run() {
                    l.onFollowupWhatsApp(r);
                }
            })), wp);
        }

        LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        op.setMarginEnd(dp(c, 6));
        acts.addView(ghostSmall(c, "فتح", tap(new Runnable() {
            @Override
            public void run() {
                l.onFollowupOpen(r);
            }
        })), op);

        // «رجّعه النهاردة» — زي شاشة المتابعات، للميعاد اللي اتسجل ما حضرتش
        if (r.undoable) {
            TextView back = pill(c, "رجّعه النهاردة", C_PRIMARY_2(), C_PRIMARY_WEAK(), C_LINE(),
                    11.52f, 700, 2f, 10f);
            back.setOnClickListener(tap(new Runnable() {
                @Override
                public void run() {
                    l.onFollowupUndo(r);
                }
            }));
            acts.addView(back, op);
        }

        TextView every = pill(c, everyLabel(r.everyDays) + " · تعديل", C_MUTED(), C_SURFACE_2(), C_LINE(),
                11.52f, 400, 2f, 10f);
        every.setOnClickListener(tap(new Runnable() {
            @Override
            public void run() {
                l.onFollowupEditEvery(r);
            }
        }));
        acts.addView(every);

        return box;
    }

    /** زر جوّه عمود .fu-quick: بعرض العمود ٩٤px، والمسافة بين الأزرار ٥px لفوق. */
    static LinearLayout.LayoutParams quickColLp(Context c, int topGapDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topGapDp);
        return p;
    }

    /** حصة متساوية في سطر الأزرار (حضر / لم يحضر / إلغاء المتابعة). */
    static LinearLayout.LayoutParams quickLp(Context c, int startGapDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        p.setMarginStart(dp(c, startGapDp));
        return p;
    }

    static LinearLayout.LayoutParams fullWidth(Context c, int topMarginDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = dp(c, topMarginDp);
        return p;
    }

    /** `note` + « · غاب N مرة», or null when the card has neither. */
    static CharSequence noteText(FuRow r) {
        boolean hasNote = !TextUtils.isEmpty(r.note);
        if (!hasNote && r.missedCount <= 0) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (hasNote) {
            sb.append(r.note);
        }
        if (r.missedCount > 0) {
            if (hasNote) {
                sb.append(" · ");
            }
            sb.append("غاب ").append(r.missedCount).append(" مرة");
        }
        return sb.toString();
    }

    /** «عليه X ج.م» / «له X ج.م» / «مسدد» / nothing — the page's payState. */
    static CharSequence balanceText(double balance, boolean hasCharges) {
        if (balance > 0.001) {
            return join("عليه ", money(balance));
        }
        if (balance < -0.001) {
            return join("له ", money(-balance));
        }
        if (hasCharges) {
            return "مسدد";
        }
        return null;
    }

    static CharSequence join(String head, CharSequence tail) {
        SpannableStringBuilder sb = new SpannableStringBuilder(head);
        sb.append(tail);
        return sb;
    }

    /** `.fu-money`: 11.52px/800, radius 999, 1px border, red when he owes, teal when in credit, green when settled. */
    static TextView moneyPill(Context c, CharSequence label, double balance) {
        final int fg;
        final int stroke;
        final int fill;
        if (balance > 0.001) {
            fg = C_DANGER();
            stroke = 0x59D92D20;      // color-mix(danger 35%, transparent)
            fill = Skin.dark ? 0xFF2A1614 : 0xFFFAE6E4;   // color-mix(danger 12%, surface)
        } else if (balance < -0.001) {
            fg = C_PRIMARY_2();
            stroke = 0x590D9488;
            fill = C_SURFACE_2();
        } else {
            fg = C_OK();
            stroke = 0x4D15803D;
            fill = C_SURFACE_2();
        }
        TextView t = tv(c, label, 11.52f, fg, 800);
        t.setMaxLines(1);
        t.setSingleLine(false);
        t.setBackground(bg(c, fill, stroke, 1f, 999f));
        t.setPadding(dp(c, 9), dp(c, 1), dp(c, 9), dp(c, 1));
        return t;
    }

    /* =====================================================================================
       3 — مديونيات متأخرة (N)
       ===================================================================================== */

    static View overdueCard(Context c, Data data, Listener l) {
        final List<OverdueRow> over = data.overdueDebts();
        LinearLayout card = card(c);
        card.setBackground(bg(c, C_SURFACE(), C_DANGER(), 1f, 16f)); // red border

        LinearLayout head = row(c);
        head.addView(icon(c, 18, C_TEXT(), p(P_ALERT_TRIANGLE), p(P_ALERT_MARK)));
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(dp(c, 6));
        head.addView(heading(c, "مديونيات متأخرة (" + over.size() + ")"), tp);
        head.addView(ghostSmall(c, "عرض الكل", tap(new Runnable() {
            @Override
            public void run() {
                l.onOverdueSeeAll();
            }
        })));
        card.addView(head);

        WrapRow wrap = new WrapRow(c, dp(c, 8));
        wrap.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wp.topMargin = dp(c, 10);
        card.addView(wrap, wp);

        int n = Math.min(6, over.size());
        for (int i = 0; i < n; i++) {
            final OverdueRow o = over.get(i);
            SpannableStringBuilder sb = new SpannableStringBuilder(o.patientName + " · ");
            sb.append(money(o.amount));
            sb.append(" · متأخر ").append(String.valueOf(o.daysLate)).append(" يوم");
            TextView chip = pill(c, sb, C_DANGER(), C_DANGER_WEAK(), 0, 12.8f, 400, 6f, 10f);
            chip.setOnClickListener(tap(new Runnable() {
                @Override
                public void run() {
                    l.onOverdueOpen(o);
                }
            }));
            wrap.addView(chip);
        }
        return card;
    }

    /** A wrapping row that lays its children out right-to-left with a fixed gap, like `.wrap` + gap:8px. */
    static final class WrapRow extends ViewGroup {

        private final int gap;

        WrapRow(Context c, int gapPx) {
            super(c);
            this.gap = gapPx;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int limit = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight();
            if (limit <= 0) {
                limit = Integer.MAX_VALUE / 2;
            }
            int lineW = 0;
            int lineH = 0;
            int totalH = 0;
            int maxW = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                child.measure(MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (lineW > 0 && lineW + gap + cw > limit) {
                    totalH += lineH + gap;
                    maxW = Math.max(maxW, lineW);
                    lineW = 0;
                    lineH = 0;
                }
                lineW += (lineW > 0 ? gap : 0) + cw;
                lineH = Math.max(lineH, ch);
            }
            totalH += lineH;
            maxW = Math.max(maxW, lineW);
            setMeasuredDimension(
                    resolveSize(maxW + getPaddingLeft() + getPaddingRight(), widthSpec),
                    resolveSize(totalH + getPaddingTop() + getPaddingBottom(), heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
            int limit = right - left - getPaddingLeft() - getPaddingRight();
            int edge = right - left - getPaddingRight(); // RTL: the first child sits at the right edge
            int x = 0;
            int y = getPaddingTop();
            int lineH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + gap + cw > limit) {
                    y += lineH + gap;
                    x = 0;
                    lineH = 0;
                }
                if (x > 0) {
                    x += gap;
                }
                int childLeft = edge - x - cw;
                child.layout(childLeft, y, childLeft + cw, y + ch);
                x += cw;
                lineH = Math.max(lineH, ch);
            }
        }
    }
}
