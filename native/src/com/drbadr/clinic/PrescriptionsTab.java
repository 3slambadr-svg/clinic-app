/*
 * PrescriptionsTab.java — «الروشتات»  (route #/prescriptions)
 *
 * Source of truth for every value below: the live clinic page's own files,
 *   https://3slambadr-svg.github.io/clinic-app/app.js  → function viewPrescriptions()
 *   https://3slambadr-svg.github.io/clinic-app/styles.css  → .page-head .card .list-item
 *                                                            .list-row .who .row-acts
 *                                                            .btn .btn.ghost.sm .icon-btn .empty
 * plus spec.md (tokens, icon paths). Nothing here was eyeballed.
 *
 * WHAT THIS SCREEN IS
 *   Page head («الروشتات» + spacer + «+ روشتة جديدة»), then ONE card that holds either
 *   the rows or the empty state. Each row: 💊 avatar, patient name, «22/12/2026 · 3 دواء ·
 *   أول دواء», then the actions «فتح» «طباعة» and the trash icon-button.
 *   Rows are sorted by date, newest first (the page sorts b.date.localeCompare(a.date)).
 *
 * WHAT THIS FILE DELIBERATELY DOES NOT DO (reuse the app's existing code)
 *   • Printing the prescription like his paper one  → app.js printRx()
 *   • «روشتة على صورة واتساب» / «نص واتساب»        → app.js rxImage() / waRx()
 *   • New / edit prescription screen                → app.js viewPrescription()
 *   This screen only calls back into them through Actions.
 *
 * NO SEARCH ON THIS SCREEN
 *   #/prescriptions has no search field of its own. The search box is the shell's global
 *   topbar search (spec §Shell) and belongs to the shell, not to this tab. Nothing added.
 *
 * NO INNER PADDING ON PURPOSE
 *   Root has no padding: the shell's content area carries the phone `.view` padding
 *   14px 12px 104px (spec §Shell). Page-head carries its own 16dp bottom margin.
 *
 * STYLING SEAM — helpers to swap for Skin calls
 *   card()             → Skin.card(ctx)              surface #ffffff, border 1dp #dde5ea, r16, pad16
 *   cardShadow(v)      → Skin.elevation(v)           CSS 0 1px 2px rgba(15,27,36,.06), 0 8px 24px rgba(15,27,36,.06)
 *   btnPrimary(t)      → Skin.btn(ctx,t)             #0d9488/#fff, 14.72sp w600, pad 10×16, r12
 *   btnGhostSm(t)      → Skin.btnGhostSm(ctx,t)      #fff/#0f1b24, 13.12sp w600, pad 6×11, r10, border #dde5ea
 *   iconBtn(v)         → Skin.iconBtn(ctx,v)         pad 6, r10, no bg, color #0f1b24
 *   h1(t)              → Skin.h1(ctx,t)              page-head h1: 17.6sp w700 on phone (1.1rem), 20sp ≥560dp
 *   text(...)          → Skin.text(...)              Cairo 400/600/700; .95rem body, .82rem small
 *   new IconView(ctx, path, size, color)
 *                      → Skin.icon(ctx,name,size)    line icon, viewBox 24, stroke 1.7, round cap/join
 *   Tokens             → Skin.tokens()   light :root / dark [data-theme=dark] colour pairs
 *   font()             → Skin.font()
 *   dp() / roundRect() → Skin.dp() / Skin.bg()
 *
 * API
 *   new PrescriptionsTab(ctx, data, actions, Tokens.light()).view()   → put in the shell's content area
 *   refresh()          after the store changes (add / edit / delete)
 *   setTokens(Tokens.dark())   when the shell's moon button flips — colours only, same layout
 *
 * ROW BREAKPOINT
 *   The page's own rule: at ≤470px the name takes its own full-width line and the buttons drop
 *   below it, start-aligned (RTL: right). Above 470px avatar | name | buttons sit on one line.
 *   A 390dp phone therefore always gets the stacked row.
 *
 * Add your project's `package` line at the top; the class name matches the file name.
 */

package com.drbadr.clinic;

import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

public final class PrescriptionsTab {

    /* ======================================================================
     * DATA THIS SCREEN READS  (declare once; the lead's model adapts to it)
     * ==================================================================== */

    /** One prescription as the list needs it: db.prescriptions[i] in the web app. */
    public interface Rx {
        /** r.id */
        String id();

        /** r.patientName — shown bold, one line, ellipsized. */
        String patientName();

        /** r.date — ISO "2026-12-22"; the screen renders it as 22/12/2026. */
        String dateIso();

        /** r.items.length — printed as «N دواء» exactly like the page does (no pluralisation). */
        int drugCount();

        /** r.items[0].name — appended after the date and count; null when there are no items. */
        String firstDrugName();
    }

    /** Everything the screen pulls from the store. No sorting or formatting needed from you. */
    public interface Data {
        /** All prescriptions, any order — the screen sorts by date, newest first. */
        List<Rx> prescriptions();

        /** can('delete') — the trash button only appears when this is true, as on the page. */
        boolean canDelete();
    }

    /** Everything the screen hands back. Print and WhatsApp already exist in the app. */
    public interface Actions {
        /** «+ روشتة جديدة» → app.js newPrescription(): nav('prescription', 'new'). */
        void onNewPrescription();

        /** Row «فتح» → app.js openPrescription(): nav('prescription', id). */
        void onOpenPrescription(String rxId);

        /** Row «طباعة» → app.js printRx(id). Reuse the existing printed prescription. */
        void onPrintPrescription(String rxId);

        /** Trash, after the confirm «تحذف الروشتة دي؟» → app.js delPrescription(id). */
        void onDeletePrescription(String rxId);
    }

    /* ======================================================================
     * TOKENS — exact values from the app's stylesheet
     * ==================================================================== */

    /**
     * The two token sets from the app's stylesheet (light = :root, dark = [data-theme="dark"]).
     * Only colours and the shadow change between them; every size, radius and space below is
     * identical in both, exactly like the page. Swap for Skin.tokens() when the lead wires it.
     */
    public static final class Tokens {
        public final int bg, surface, text, muted, line, primary, primary2, primaryWeak, onPrimary;

        private Tokens(int bg, int surface, int text, int muted, int line,
                       int primary, int primary2, int primaryWeak, int onPrimary) {
            this.bg = bg;
            this.surface = surface;
            this.text = text;
            this.muted = muted;
            this.line = line;
            this.primary = primary;
            this.primary2 = primary2;
            this.primaryWeak = primaryWeak;
            this.onPrimary = onPrimary;
        }

        /** :root — bg #f4f6f8, surface #ffffff, text #0f1b24, muted #5c6b77, line #dde5ea. */
        public static Tokens light() {
            return new Tokens(Skin.BG, Skin.SURFACE, Skin.TEXT, Skin.MUTED, Skin.LINE,
                    Skin.PRIMARY, Skin.PRIMARY_DARK, Skin.PRIMARY_WEAK, Skin.SURFACE);
        }

        /** [data-theme="dark"] — bg #0b1117, surface #131c24, text #e9eff3, muted #9aabb8,
         *  line #25333f, primary #2dd4bf, primary-2 #14b8a6, primary-weak #10312e.
         *  .btn keeps white text in dark (the stylesheet has no dark override for it). */
        public static Tokens dark() {
            return new Tokens(0xFF0B1117, 0xFF131C24, 0xFFE9EFF3, 0xFF9AABB8, 0xFF25333F,
                    0xFF2DD4BF, 0xFF14B8A6, 0xFF10312E, Skin.SURFACE);
        }
    }

    private static final float R_CARD = 16f;   // --r
    private static final float R_BTN = 12f;    // .btn
    private static final float R_SM = 10f;     // .btn.sm, .icon-btn
    private static final float R_ROW = 14f;    // .list-item
    private static final float R_AVATAR = 12f; // .avatar-lg

    private static final float FS_BTN = 14.72f;      // .btn font-size .92rem
    private static final float FS_BTN_SM = 13.12f;   // .btn.sm font-size .82rem
    private static final float FS_NAME = 15.2f;      // .list-item .who b  .95rem
    private static final float FS_META = 12.5f;      // .who small (no rule → browser default small of 15px)
    private static final float FS_EMPTY = 15f;       // .empty inherits body 15px
    private static final float FS_H1_NARROW = 17.6f; // .page-head h1 1.1rem under 560px
    private static final float FS_H1_WIDE = 20f;     // .page-head h1 1.25rem

    private static final float LH_BODY = 1.6f;  // body line-height
    private static final float LH_NAME = 1.4f;  // .who b / .who small line-height

    /** Exact icon paths from the app's ICON_PATHS map (viewBox 0 0 24 24, stroke 1.7). */
    private static final String ICON_PILL =
            "M10.6 3.6a5 5 0 0 1 7 7l-7 7a5 5 0 0 1-7-7z" + "M8.5 8.5l7 7";
    private static final String ICON_TRASH =
            "M4 7h16M9.5 7V4.5h5V7M6.5 7l1 13h9l1-13";

    /* ======================================================================
     * STATE
     * ==================================================================== */

    private final Context ctx;
    private final Data data;
    private final Actions actions;

    private final LinearLayout root;   // vertical, no padding — the shell owns .view padding
    private Tokens tok;                  // light or dark, whichever the shell is in
    private LinearLayout card;         // the single .card that holds rows or the empty state

    /** Light theme. Call setTokens(Tokens.dark()) when the shell's moon button flips. */
    public PrescriptionsTab(Context ctx, Data data, Actions actions) {
        this(ctx, data, actions, Tokens.light());
    }

    public PrescriptionsTab(Context ctx, Data data, Actions actions, Tokens tokens) {
        this.ctx = ctx;
        this.data = data;
        this.actions = actions;
        this.tok = tokens == null ? Tokens.light() : tokens;

        root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        build();
    }

    private void build() {
        root.removeAllViews();
        root.setBackgroundColor(tok.bg); // --bg (shell may already paint it)

        LinearLayout head = pageHead();
        LinearLayout.LayoutParams headLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(16); // .page-head margin-bottom:16px
        root.addView(head, headLp);

        card = card();
        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        fillCard();
    }

    /** The tab's view. Hand it to the shell's content area. */
    public View view() {
        return root;
    }

    /** Call after the store changes (add / edit / delete) to rebuild the list. */
    public void refresh() {
        fillCard();
    }

    /** Call when the shell switches theme; colours only, layout is unchanged. */
    public void setTokens(Tokens tokens) {
        this.tok = tokens == null ? Tokens.light() : tokens;
        build();
    }

    /* ======================================================================
     * PAGE HEAD — .page-head : [h1 الروشتات] [spacer] [+ روشتة جديدة]
     * ==================================================================== */

    private LinearLayout pageHead() {
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        head.addView(h1("الروشتات"), wrap());

        View spacer = new View(ctx); // .page-head .spacer{flex:1}
        head.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));

        TextView add = btnPrimary("+ روشتة جديدة");
        add.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onNewPrescription();
            }
        });
        LinearLayout.LayoutParams addLp = wrap();
        addLp.setMarginStart(dp(12)); // .page-head gap:12px
        head.addView(add, addLp);

        return head;
    }

    /* ======================================================================
     * THE CARD — one .card, rows or empty state
     * ==================================================================== */

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        c.setBackground(roundRect(tok.surface, dp(R_CARD), dp(1), tok.line));
        c.setPadding(dp(16), dp(16), dp(16), dp(16)); // .card padding:16px
        cardShadow(c);
        return c;
    }

    private void fillCard() {
        card.removeAllViews();
        List<Rx> list = sorted();
        if (list.isEmpty()) {
            card.addView(emptyState(), new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            View row = rowView(list.get(i));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.topMargin = dp(8); // .list-item + .list-item{margin-top:8px}
            card.addView(row, lp);
        }
    }

    /* ======================================================================
     * ONE ROW — .list-item.list-row
     *   >=470dp: [avatar] [who 1fr] [actions] on one line, gap 12
     *   < 470dp: [avatar][who] then [actions] on its own line, start-aligned (RTL: right)
     * ==================================================================== */

    private View rowView(final Rx rx) {
        boolean oneLine = screenWidthDp() >= 470;

        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(oneLine ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        row.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        row.setBackground(roundRect(tok.surface, dp(R_ROW), dp(1), tok.line));
        row.setPadding(dp(12), dp(12), dp(12), dp(12)); // .list-item padding:12px

        View avatar = avatar();
        LinearLayout who = who(rx);
        LinearLayout acts = actionsRow(rx);

        if (oneLine) {
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.addView(avatar, avatarLp());
            LinearLayout.LayoutParams whoLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            whoLp.setMarginStart(dp(12)); // column-gap 12
            row.addView(who, whoLp);
            LinearLayout.LayoutParams actsLp = wrap();
            actsLp.setMarginStart(dp(12));
            row.addView(acts, actsLp);
        } else {
            LinearLayout line1 = new LinearLayout(ctx);
            line1.setOrientation(LinearLayout.HORIZONTAL);
            line1.setGravity(Gravity.CENTER_VERTICAL);
            line1.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            line1.addView(avatar, avatarLp());
            LinearLayout.LayoutParams whoLp = new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            whoLp.setMarginStart(dp(12));
            line1.addView(who, whoLp);
            row.addView(line1, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout.LayoutParams actsLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            actsLp.topMargin = dp(10); // row-gap 10
            actsLp.gravity = Gravity.START; // justify-content:flex-start
            row.addView(acts, actsLp);
        }
        return row;
    }

    /** .avatar-lg — 40×40, r12, #e2f5f2 bg, #0f766e, weight 800, centred; content 💊. */
    private TextView avatar() {
        // 40x40 comes from the call site (avatarLp) — .avatar-lg width/height
        TextView a = text("💊", 15f, tok.primary2, true, LH_BODY);
        a.setGravity(Gravity.CENTER);
        a.setBackground(roundRect(tok.primaryWeak, dp(R_AVATAR), 0, 0));
        a.setIncludeFontPadding(true);
        return a;
    }

    /** .who — name (bold, 1 line, ellipsized) + meta line (muted, 1 line, ellipsized). */
    private LinearLayout who(Rx rx) {
        LinearLayout w = new LinearLayout(ctx);
        w.setOrientation(LinearLayout.VERTICAL);
        w.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView name = text(nullToEmpty(rx.patientName()), FS_NAME, tok.text, true, LH_NAME);
        name.setMaxLines(1);
        name.setEllipsize(TextUtils.TruncateAt.END);
        w.addView(name, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView meta = text(metaLine(rx), FS_META, tok.muted, false, LH_NAME);
        meta.setMaxLines(1);
        meta.setEllipsize(TextUtils.TruncateAt.END);
        meta.setTextDirection(View.TEXT_DIRECTION_FIRST_STRONG); // unicode-bidi:plaintext
        w.addView(meta, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        return w;
    }

    /** Exactly the page's line: `dmy(date) · N دواء · firstDrugName`. */
    private static String metaLine(Rx rx) {
        StringBuilder sb = new StringBuilder();
        sb.append(dmy(rx.dateIso())).append(" · ").append(rx.drugCount()).append(" دواء");
        String first = rx.firstDrugName();
        if (first != null) sb.append(" · ").append(first);
        return sb.toString();
    }

    /** .row-acts — «فتح» «طباعة» and, with the delete permission, the trash icon-button. */
    private LinearLayout actionsRow(final Rx rx) {
        LinearLayout acts = new LinearLayout(ctx);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView open = btnGhostSm("فتح");
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onOpenPrescription(rx.id());
            }
        });
        acts.addView(open, wrap());

        TextView print = btnGhostSm("طباعة");
        LinearLayout.LayoutParams printLp = wrap();
        printLp.setMarginStart(dp(6)); // .row-acts gap:6px
        print.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                actions.onPrintPrescription(rx.id());
            }
        });
        acts.addView(print, printLp);

        if (data.canDelete()) {
            View del = iconBtn(new IconView(ctx, ICON_TRASH, dp(15), tok.text));
            del.setContentDescription("مسح");
            LinearLayout.LayoutParams delLp = wrap();
            delLp.setMarginStart(dp(6));
            del.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    confirmDelete(rx);
                }
            });
            acts.addView(del, delLp);
        }
        return acts;
    }

    /** The page's own confirm text, then the store delete. Swap for Skin.confirm if you have one. */
    private void confirmDelete(final Rx rx) {
        new Sheet.Builder(ctx)
                .setMessage("تحذف الروشتة دي؟")
                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        actions.onDeletePrescription(rx.id());
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    /* ======================================================================
     * EMPTY STATE — .empty inside the card
     * ==================================================================== */

    private View emptyState() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(dp(14), dp(34), dp(14), dp(34)); // .empty padding:34px 14px

        IconView pill = new IconView(ctx, ICON_PILL, dp(34), tok.muted);
        pill.setAlpha(0.5f); // .empty .big opacity:.5
        LinearLayout.LayoutParams pillLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        pillLp.gravity = Gravity.CENTER_HORIZONTAL;
        pillLp.bottomMargin = dp(8);
        box.addView(pill, pillLp);

        TextView t = text("مفيش روشتات لسه.", FS_EMPTY, tok.muted, false, LH_BODY);
        t.setGravity(Gravity.CENTER);
        box.addView(t, wrap());
        return box;
    }

    /* ======================================================================
     * DATA HELPERS
     * ==================================================================== */

    private List<Rx> sorted() {
        List<Rx> out = new ArrayList<>();
        List<Rx> src = data.prescriptions();
        if (src != null) out.addAll(src);
        // the page: db.prescriptions.slice().sort((a,b) => b.date.localeCompare(a.date))
        Collections.sort(out, new Comparator<Rx>() {
            @Override
            public int compare(Rx a, Rx b) {
                return nullToEmpty(b.dateIso()).compareTo(nullToEmpty(a.dateIso()));
            }
        });
        return out;
    }

    /** app.js dmy(): ISO yyyy-mm-dd → dd/mm/yyyy, "" when it is not a full date. */
    private static String dmy(String iso) {
        String s = iso == null ? "" : iso;
        if (s.length() > 10) s = s.substring(0, 10);
        String[] p = s.split("-");
        return p.length == 3 ? p[2] + "/" + p[1] + "/" + p[0] : "";
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    /* ======================================================================
     * STYLING HELPERS — the seam the lead swaps for Skin
     * ==================================================================== */

    private TextView h1(String s) {
        return text(s, screenWidthDp() < 560 ? FS_H1_NARROW : FS_H1_WIDE, tok.text, true, 1.3f);
    }

    private TextView btnPrimary(String s) {
        TextView t = text(s, FS_BTN, tok.onPrimary, true, LH_BODY);
        t.setGravity(Gravity.CENTER);
        t.setBackground(roundRect(tok.primary, dp(R_BTN), 0, 0));
        t.setPadding(dp(16), dp(10), dp(16), dp(10)); // .btn padding:10px 16px
        t.setMinimumHeight(dp(42));
        return t;
    }

    private TextView btnGhostSm(String s) {
        TextView t = text(s, FS_BTN_SM, tok.text, true, LH_BODY);
        t.setGravity(Gravity.CENTER);
        t.setBackground(roundRect(tok.surface, dp(R_SM), dp(1), tok.line));
        t.setPadding(dp(11), dp(6), dp(11), dp(6)); // .btn.sm padding:6px 11px
        t.setMinimumHeight(dp(31));
        return t;
    }

    private View iconBtn(View icon) {
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER);
        box.setBackground(roundRect(Color.TRANSPARENT, dp(R_SM), 0, 0));
        box.setPadding(dp(6), dp(6), dp(6), dp(6)); // .icon-btn padding:6px
        box.addView(icon, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private TextView text(CharSequence s, float sizeSp, int color, boolean bold, float lineHeight) {
        TextView t = new TextView(ctx);
        if (s != null) t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp);
        t.setTextColor(color);
        t.setTypeface(font(), bold ? Typeface.BOLD : Typeface.NORMAL);
        t.setIncludeFontPadding(true);
        t.setLineSpacing(0f, lineHeight);
        t.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        return t;
    }

    private Typeface font() {
        try {
            return Typeface.createFromAsset(ctx.getAssets(), "fonts/Cairo-Regular.ttf");
        } catch (Exception e) {
            return Typeface.SANS_SERIF;
        }
    }

    private void cardShadow(View v) {
        v.setElevation(dp(1));
    }

    private static GradientDrawable roundRect(int fill, float radius, float strokeWidth, int strokeColor) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) d.setStroke((int) strokeWidth, strokeColor);
        return d;
    }

    private int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                ctx.getResources().getDisplayMetrics()));
    }

    private int screenWidthDp() {
        return ctx.getResources().getConfiguration().screenWidthDp;
    }

    /** .avatar-lg is 40x40 with r12. */
    private LinearLayout.LayoutParams avatarLp() {
        return new LinearLayout.LayoutParams(dp(40), dp(40));
    }

    private static LinearLayout.LayoutParams wrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /* ======================================================================
     * ICONS — the app's exact SVG path data, drawn as a stroked Path.
     * viewBox 0 0 24 24, fill none, stroke currentColor, stroke-width 1.7,
     * stroke-linecap round, stroke-linejoin round.
     * ==================================================================== */

    private static final class IconView extends View {
        private final Path path = new Path();
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int sizePx;

        IconView(Context c, String svgPath, int sizePx, int color) {
            super(c);
            this.sizePx = sizePx;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(sizePx * (1.7f / 24f));
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(color);
            buildPath(svgPath, sizePx, path);
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(sizePx, sizePx);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.drawPath(path, paint);
        }
    }

    /** Minimal SVG path builder: M L H V C A Z, absolute and relative (enough for the app's icons). */
    private static void buildPath(String d, float sizePx, Path out) {
        float s = sizePx / 24f;
        float cx = 0, cy = 0, startX = 0, startY = 0;
        int i = 0;
        char cmd = 'M';
        while (i < d.length()) {
            char ch = d.charAt(i);
            if (ch == ' ' || ch == ',' || ch == '\n' || ch == '\t') {
                i++;
                continue;
            }
            if (Character.isLetter(ch)) {
                cmd = ch;
                i++;
                if (Character.toUpperCase(ch) == 'Z') { // close needs no numbers
                    out.close();
                    cx = startX;
                    cy = startY;
                }
                continue;
            }
            // collect the numbers that belong to this command
            List<Float> n = new ArrayList<>();
            int j = i;
            while (j < d.length()) {
                char c2 = d.charAt(j);
                if (c2 == ' ' || c2 == ',') {
                    j++;
                    continue;
                }
                if (Character.isLetter(c2)) break;
                int from = j;
                if (c2 == '-' || c2 == '+') j++;
                while (j < d.length() && (Character.isDigit(d.charAt(j)) || d.charAt(j) == '.')) j++;
                if (j == from) break;
                n.add(Float.parseFloat(d.substring(from, j)));
            }
            if (j == i) i++; // unknown character: step over it instead of stalling
            i = j > i ? j : i;

            boolean rel = Character.isLowerCase(cmd);
            char up = Character.toUpperCase(cmd);
            if (up == 'M' || up == 'L') {
                for (int k = 0; k + 1 < n.size(); k += 2) {
                    float x = n.get(k) * s, y = n.get(k + 1) * s;
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    if (up == 'M' && k == 0) {
                        out.moveTo(x, y);
                        startX = x;
                        startY = y;
                    } else {
                        out.lineTo(x, y);
                    }
                    cx = x;
                    cy = y;
                }
            } else if (up == 'H') {
                for (int k = 0; k < n.size(); k++) {
                    float x = n.get(k) * s;
                    if (rel) x += cx;
                    out.lineTo(x, cy);
                    cx = x;
                }
            } else if (up == 'V') {
                for (int k = 0; k < n.size(); k++) {
                    float y = n.get(k) * s;
                    if (rel) y += cy;
                    out.lineTo(cx, y);
                    cy = y;
                }
            } else if (up == 'C') {
                for (int k = 0; k + 5 < n.size(); k += 6) {
                    float x1 = n.get(k) * s, y1 = n.get(k + 1) * s;
                    float x2 = n.get(k + 2) * s, y2 = n.get(k + 3) * s;
                    float x = n.get(k + 4) * s, y = n.get(k + 5) * s;
                    if (rel) {
                        x1 += cx; y1 += cy; x2 += cx; y2 += cy; x += cx; y += cy;
                    }
                    out.cubicTo(x1, y1, x2, y2, x, y);
                    cx = x;
                    cy = y;
                }
            } else if (up == 'A') {
                for (int k = 0; k + 6 < n.size(); k += 7) {
                    float rx = n.get(k) * s, ry = n.get(k + 1) * s;
                    boolean largeArc = n.get(k + 3) != 0f;
                    boolean sweep = n.get(k + 4) != 0f;
                    float x = n.get(k + 5) * s, y = n.get(k + 6) * s;
                    if (rel) {
                        x += cx;
                        y += cy;
                    }
                    arcTo(out, cx, cy, rx, ry, x, y, largeArc, sweep);
                    cx = x;
                    cy = y;
                }
            } else if (up == 'Z') {
                out.close();
                cx = startX;
                cy = startY;
            }
        }
    }

    /** Circular-arc approximation (the app's icons only use rx == ry arcs). */
    private static void arcTo(Path out, float x0, float y0, float rx, float ry,
                              float x, float y, boolean largeArc, boolean sweep) {
        float dx2 = (x - x0) / 2f, dy2 = (y - y0) / 2f;
        float d2 = dx2 * dx2 + dy2 * dy2;
        if (d2 == 0f) return;
        float r = (rx + ry) / 2f;
        float r2 = r * r;
        if (d2 > r2) {
            r = (float) Math.sqrt(d2);
            r2 = d2;
        }
        float coef = (largeArc == sweep) ? -1f : 1f;
        float h = (float) Math.sqrt(Math.max(0f, r2 - d2));
        float mx = x0 + dx2, my = y0 + dy2;
        float len = (float) Math.sqrt(d2);
        float ccx = mx + coef * h * (-dy2 / len);
        float ccy = my + coef * h * (dx2 / len);

        float a0 = (float) Math.toDegrees(Math.atan2(y0 - ccy, x0 - ccx));
        float a1 = (float) Math.toDegrees(Math.atan2(y - ccy, x - ccx));
        float delta = a1 - a0;
        if (sweep) {
            while (delta < 0f) delta += 360f;
            if (largeArc && delta < 180f) delta += 360f;
        } else {
            while (delta > 0f) delta -= 360f;
            if (largeArc && delta > -180f) delta -= 360f;
        }
        RectF oval = new RectF(ccx - r, ccy - r, ccx + r, ccy + r);
        out.arcTo(oval, a0, delta, false);
    }
}
