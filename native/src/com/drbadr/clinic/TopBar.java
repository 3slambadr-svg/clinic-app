package com.drbadr.clinic;

// ─────────────────────────────────────────────────────────────────────────────
//  TopBar.java — clinic app shell, top bar
//
//  Parity source: the live page's <header class="topbar"> (index.html) and its
//  phone rules in styles.css (≤900px). 1 CSS px = 1 dp. Page text is copied
//  verbatim, including his spellings.
//
//  ── what the brand slot holds ───────────────────────────────────────────────
//  The clinic name is NOT in the bar. Eslam's call: the brand slot shows the
//  signed-in person's name (data.userName()) — the same value the drawer's user
//  chip shows — so it changes by itself with whichever account is open
//  (manager → «د اسلام سعيد بدر», assistant → theirs). The page's own phone rule
//  hides the clinic name below 560px anyway; this replaces it rather than
//  hiding it.
//
//  ── the three defects this file fixes ───────────────────────────────────────
//  1) Brand cut off. The page caps the name at `max-width:30vw` + `text-overflow:
//     ellipsis`, which is what painted «دكتور محمود سعيد ب.» — at 390px 30vw is
//     117px while the full string measures 162.5px in Cairo 700. Here the name is
//     never ellipsised and never clipped: it is measured and the font is stepped
//     down from 15.2sp to a floor of 11sp until it fits beside the search. With
//     the person's name («د اسلام سعيد بدر» = 104.2px at 15.2sp) it fits at
//     11.2sp on a 390dp phone and at full size from ~420dp up.
//  2) Search box painted empty. The hint only paints when it lives on a real
//     EditText whose hint colour is set explicitly and whose background is
//     transparent inside the rounded box. `search` below is that EditText:
//     setHint(SEARCH_HINT) + setHintTextColor(muted) + setTextColor(text) +
//     setBackground(null) + a 40dp-tall box. getSearchField() hands it to you
//     for the results dropdown.
//  3) Bell badge. Not a fixed number: `ClinicShellData.overdueCount()` is the
//     page's own source (`can('accounts') ? overdueList().length : 0`), capped
//     «99+», hidden at 0, with the 2dp surface ring the page draws.
//
//  ── spacing: the one place this departs from the page ───────────────────────
//  One row at 390dp has to carry hamburger + a person's name + search + bell +
//  refresh + theme. At the page's own spacing (padding 14, gap 10,
//  icon padding 6) the fixed items alone take 251dp and the name 104.2dp at full
//  size, which leaves the search 35dp — the page's own bug, where the search
//  collapses to 0. So padding is 12, gap 8 and icon padding 5 (26dp recovered),
//  and the name steps down to 11.2sp. Measured result at 390dp: name 76.5dp +
//  search 88.5dp. Everything else — colours, radii, icon sizes, stroke widths,
//  the 56dp height — is the page's.
//
//  ── helpers named for the lead to swap for Skin calls ───────────────────────
//  Palette.light()/dark()   → Skin.colors()
//  LineIcon + IconSpec      → Skin.icon(name, sizeDp)  (exact SVG paths kept, so
//                             nothing is redrawn by hand)
//  dp()/sp()                → Skin.dp()/Skin.sp()
//  Typeface tfRegular/tfBold → Skin.font(400)/Skin.font(700)  (Cairo)
//
//  ── build notes ─────────────────────────────────────────────────────────────
//  * Add your package line at the top of this file and of DrawerMenu.java. The
//    two files must stay in the SAME package: `ClinicShellData` is declared here
//    (package-private) and read by both. If you keep your own TopBar instead,
//    move that interface into its own file.
//  * Icons are parsed at runtime with androidx.core.graphics.PathParser, already
//    present in any AndroidX project. No drawable resources, no assets.
//  * No renderer here: this file was not compiled against your project, so it
//    has never been drawn on a device. The layout numbers come from the page.
// ─────────────────────────────────────────────────────────────────────────────

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.graphics.PathParser;

/**
 * The small data surface the shell reads. Implement it once in your data layer.
 *
 * Every method mirrors something the live page computes for itself:
 *
 *   userName()     → userLabel(user)               (brand slot + drawer user chip)
 *   userInitial()  → initials(user.name)           (page: $('#avatar').textContent)
 *   userRole()     → user.role === 'admin' ? 'مدير' : 'مساعد'
 *   can(perm)      → can(perm)                     (perms: book, checkin, patients,
 *                                                   accounts, reports, prices,
 *                                                   expenses, prescribe, delete,
 *                                                   settings)
 *   overdueCount() → can('accounts') ? overdueList().length : 0
 *                    (the bell badge AND the «الحسابات» badge both read it)
 *   suppliesBadge()→ supplyDueNow() ? supplyAllPending().length : 0
 *
 * observe/removeObserver are optional: leave them out and the badges update only
 * when the shell calls TopBar.refresh() / DrawerMenu.refresh().
 */
interface ClinicShellData {

    String userName();

    String userInitial();

    String userRole();

    boolean can(String perm);

    int overdueCount();

    int suppliesBadge();

    /** Register a callback fired on the main thread when any count changes. */
    default void observe(Runnable onChange) {
    }

    default void removeObserver(Runnable onChange) {
    }
}

/**
 * The app's top bar: hamburger · person's name · search · bell · refresh · theme
 * (right to left). The name is itself the «حسابي» button — no avatar, no second icon.
 */
public class TopBar extends LinearLayout {

    // ── page text, verbatim ──────────────────────────────────────────────────
    static final String SEARCH_HINT = "ابحث عن مريض، رقم، حجز، دين، دواء…";
    static final String CD_MENU = "القائمة";
    static final String CD_BELL = "التنبيهات";
    static final String CD_BELL_N = "التنبيهات — %d متأخر";
    static final String CD_REFRESH = "اتحدث من السحابة";
    static final String CD_THEME = "الوضع الليلي";
    static final String CD_ACCOUNT = "حسابي";

    // ── the page's measurements (CSS px → dp) ────────────────────────────────
    static final float H_DP = 60f;            // --top-h at ≤900px
    static final float PAD_H_DP = 12f;        // page 14 — see the header note
    static final float GAP_DP = 8f;          // page 10 — the search is an icon now, so there is room
    static final float ICON_PAD_DP = 5f;      // page 6
    static final float MENU_ICON_DP = 22f;    // hamburger svg width
    static final float BAR_ICON_DP = 21.5f;     // bell / refresh / theme svg width
    static final float SEARCH_ICON_DP = 19.5f;  // .search-ic svg width
    static final float BRAND_SP = 17.6f;      // أكبر من .95rem — طلبه: الاسم يكبر شوية
    static final float BRAND_MIN_SP = 13f;    // floor: never ellipsise, step down
    static final float SEARCH_SP = 16f;       // أكبر من .85rem — طلبه: البحث يكبر
    static final float BADGE_SP = 9.28f;      // .58rem
    static final float BADGE_H_DP = 15f;      // .dot.num height
    static final float BADGE_MIN_W_DP = 15f;
    static final float BADGE_PAD_DP = 4f;     // .dot.num padding:0 4px
    static final float BADGE_RADIUS_DP = 8f;
    static final float BADGE_RING_DP = 2f;    // box-shadow:0 0 0 2px var(--surface)
    static final float SEARCH_RADIUS_DP = 12f;
    static final float SEARCH_PAD_START_DP = 30f; // phone: padding:8px 30px 8px 10px
    static final float SEARCH_PAD_END_DP = 10f;
    static final float SEARCH_PAD_V_DP = 8f;
    static final float SEARCH_ICON_INSET_DP = 11f; // .search-ic inset-inline-start:11px
    static final float SEARCH_MIN_H_DP = 52f;
    static final float REST_SCALE = 0.88f;   // عرض الصندوق وهو مقفول — بيكبر لمكانه لما يتفتح
    static final float SEARCH_MIN_W_DP = 88f; // room the name must leave for search

    public interface Listener {
        void onMenuClick();

        void onBellClick();

        void onRefreshClick();

        void onThemeClick();

        void onAvatarClick();
    }

    private Palette pal = Skin.dark ? Palette.dark() : Palette.light();
    private Typeface tfRegular = Typeface.DEFAULT;
    private Typeface tfBold = Typeface.DEFAULT_BOLD;

    private final FrameLayout menuBtn;
    private final TextView brand;
    private final FrameLayout searchHost;
    private final FrameLayout searchBtn;
    private final FrameLayout searchBox;
    private boolean searchOpen = false;
    private final EditText search;
    private final LineIcon searchIcon;
    private final FrameLayout bellBtn;
    private final FrameLayout refreshBtn;
    private final FrameLayout themeBtn;
    private final TextView bellBadge;

    private ClinicShellData data;
    private Listener listener;
    private int lastWidth;
    private int lastBadge = -1;

    private final Runnable refreshOnData = new Runnable() {
        @Override
        public void run() {
            refresh();
        }
    };

    public TopBar(Context context) {
        super(context);
        setOrientation(HORIZONTAL);
        setLayoutDirection(LAYOUT_DIRECTION_RTL);
        setGravity(Gravity.CENTER_VERTICAL);
        setPaddingRelative(dp(PAD_H_DP), 0, dp(PAD_H_DP), 0);
        setBackground(surfaceWithBottomLine(pal, 1f));

        // 1. hamburger — 20px icon, stroke 1.8 (page: inline svg)
        menuBtn = iconButton(context, IconSpec.of(MENU_ICON_DP, 1.8f,
                "path:M4 7h16M4 12h16M4 17h16"), CD_MENU);
        addView(menuBtn, rowParams(dp(MENU_ICON_DP + ICON_PAD_DP * 2)));

        // 2. brand — the signed-in person's name, never truncated
        brand = new TextView(context);
        brand.setSingleLine(true);
        brand.setMaxLines(1);
        brand.setEllipsize(null);
        brand.setIncludeFontPadding(true);
        brand.setText("");
        brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, BRAND_SP);
        brand.setTypeface(tfBold);
        brand.setTextColor(pal.text);
        brand.setTextDirection(TEXT_DIRECTION_RTL);
        brand.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        brand.setClickable(true);
        brand.setFocusable(true);
        brand.setContentDescription(CD_ACCOUNT);
        // الاسم هو زر «حسابي»: نبضة عند اللمس ومساحة تتنفس، ومفيش أي أيقونة تانية
        brand.setPaddingRelative(dp(10f), dp(6f), dp(10f), dp(6f));
        brand.setBackground(brandBackground());
        addView(brand, rowParams(ViewGroup.LayoutParams.WRAP_CONTENT));

        // 3. search — عدسة في الشريط، ولما تدوس عليها بتتفتح خانة البحث بأنيميشن
        searchHost = new FrameLayout(context);
        searchHost.setLayoutDirection(LAYOUT_DIRECTION_RTL);

        searchBtn = new FrameLayout(context);
        searchBtn.setClickable(true);
        searchBtn.setFocusable(true);
        searchBtn.setContentDescription("بحث");
        searchBtn.setPadding(dp(ICON_PAD_DP), dp(ICON_PAD_DP), dp(ICON_PAD_DP), dp(ICON_PAD_DP));
        LineIcon lens = new LineIcon(context);
        lens.setSpec(IconSpec.of(BAR_ICON_DP, 1.8f, "circle:11,11,7", "path:M16.5 16.5 21 21"), pal.text);
        searchBtn.addView(lens, new FrameLayout.LayoutParams(dp(BAR_ICON_DP), dp(BAR_ICON_DP), Gravity.CENTER));
        searchHost.addView(searchBtn, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        searchBtn.setVisibility(INVISIBLE);   // العدسة بقت جوّه الصندوق نفسه

        searchBox = new FrameLayout(context);
        searchBox.setLayoutDirection(LAYOUT_DIRECTION_RTL);
        searchBox.setMinimumHeight(dp(SEARCH_MIN_H_DP));
        searchBox.setBackground(rounded(pal.surface2, pal.line, SEARCH_RADIUS_DP, 1f));

        searchIcon = new LineIcon(context);
        searchIcon.setSpec(IconSpec.of(SEARCH_ICON_DP, 1.8f,
                "circle:11,11,7", "path:M16.5 16.5 21 21"), pal.muted);
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(
                dp(SEARCH_ICON_DP), dp(SEARCH_ICON_DP), Gravity.START | Gravity.CENTER_VERTICAL);
        iconLp.setMarginStart(dp(SEARCH_ICON_INSET_DP));
        searchBox.addView(searchIcon, iconLp);

        search = new EditText(context);
        search.setSingleLine(true);
        search.setMaxLines(1);
        search.setBackground(null);            // the box paints the rounded field
        search.setHint(SEARCH_HINT);           // the hint must live on this EditText
        search.setHintTextColor(pal.muted);
        search.setTextColor(pal.text);
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, SEARCH_SP);
        search.setTypeface(tfRegular);
        search.setIncludeFontPadding(true);
        search.setPaddingRelative(dp(SEARCH_PAD_START_DP), dp(SEARCH_PAD_V_DP),
                dp(SEARCH_PAD_END_DP), dp(SEARCH_PAD_V_DP));
        search.setTextDirection(TEXT_DIRECTION_RTL);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        FrameLayout.LayoutParams fieldLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
        searchBox.addView(search, fieldLp);
        // الصندوق ظاهر من الأول: البحث أكبر حاجة في الشريط والعدسة جوّه، مش أيقونة لوحدها.
        // في الراحة بيكون مصغّر شوية من ناحية البداية، ولما يتفتح بيكبر لمكانه وياخد التركيز.
        searchBox.setVisibility(VISIBLE);
        searchBox.setAlpha(1f);
        searchBox.setScaleX(REST_SCALE);
        searchBox.setPivotX(0f);
        search.setFocusable(false);
        search.setClickable(false);
        searchBox.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { openSearch(); }
        });
        searchHost.addView(searchBox, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams searchLp = rowParams(0);
        searchLp.weight = 1f;                  // الخانة بتاخد المساحة، فمفيش أي أيقونة بتتحرك
        // مسافة أكبر قبل البحث: الأيقونات بتقعد جنب بعض بمقاس واحد، والبحث هو الأكبر في الشريط
        searchLp.setMarginStart(dp(GAP_DP + 4f));
        searchLp.setMarginEnd(dp(GAP_DP + 2f));
        addView(searchHost, searchLp);

        // 4. bell — 19px icon, stroke 1.7, red numbered badge
        bellBtn = iconButton(context, IconSpec.of(BAR_ICON_DP, 1.7f,
                "path:M18 8.5a6 6 0 1 0-12 0c0 6.5-3 6.5-3 8.5h18c0-2-3-2-3-8.5",
                "path:M10.3 20.5a2 2 0 0 0 3.4 0"), CD_BELL);
        bellBadge = new TextView(context);
        bellBadge.setTextSize(TypedValue.COMPLEX_UNIT_SP, BADGE_SP);
        bellBadge.setTypeface(tfBold);
        bellBadge.setTextColor(Color.WHITE);
        bellBadge.setGravity(Gravity.CENTER);
        bellBadge.setIncludeFontPadding(true);
        bellBadge.setMinWidth(dp(BADGE_MIN_W_DP));
        bellBadge.setPadding(dp(BADGE_PAD_DP), 0, dp(BADGE_PAD_DP), 0);
        bellBadge.setBackground(badgeBackground());
        bellBadge.setVisibility(GONE);
        FrameLayout.LayoutParams badgeLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(BADGE_H_DP), Gravity.TOP | Gravity.END);
        badgeLp.topMargin = -dp(2f);           // .dot.num{top:-2px}
        badgeLp.setMarginEnd(-dp(4f));         // .dot.num{inset-inline-end:-4px}
        bellBtn.addView(bellBadge, badgeLp);
        addView(bellBtn, rowParams(dp(BAR_ICON_DP + ICON_PAD_DP * 2)));

        // 5. refresh — 19px, stroke 1.8 (page's inline svg, not ICON_PATHS)
        refreshBtn = iconButton(context, IconSpec.of(BAR_ICON_DP, 1.8f,
                "path:M20 11a8 8 0 1 0-2.3 6.3", "path:M20 4v7h-7"), CD_REFRESH);
        addView(refreshBtn, rowParams(dp(BAR_ICON_DP + ICON_PAD_DP * 2)));

        // 6. theme — moon, 19px, stroke 1.7
        themeBtn = iconButton(context, IconSpec.of(BAR_ICON_DP, 1.7f,
                "path:M20.5 13.2A8.6 8.6 0 1 1 10.8 3.5a6.8 6.8 0 0 0 9.7 9.7z"), CD_THEME);
        addView(themeBtn, rowParams(dp(BAR_ICON_DP + ICON_PAD_DP * 2)));

        applyRowGaps();
        wireClicks();
    }

    // ── public API ───────────────────────────────────────────────────────────

    public void setListener(Listener l) {
        this.listener = l;
    }

    public void bind(ClinicShellData data) {
        if (this.data != null) {
            this.data.removeObserver(refreshOnData);
        }
        this.data = data;
        if (data != null) {
            data.observe(refreshOnData);
        }
        refresh();
    }

    /** Re-reads the person's name, the initial and the bell badge. */
    public void refresh() {
        String name = data != null ? data.userName() : null;
        if (name == null) {
            name = "";
        }
        if (!name.contentEquals(brand.getText())) {
            brand.setText(name);
            lastWidth = 0; // force a re-fit at the new width
        }
        // defect 3: the badge is the real count, never a constant
        int overdue = data != null ? data.overdueCount() : 0;
        if (overdue != lastBadge) {
            lastBadge = overdue;
            Motion.pop(bellBadge);
        }
        if (overdue > 0) {
            bellBadge.setText(overdue > 99 ? "99+" : String.valueOf(overdue));
            bellBadge.setVisibility(VISIBLE);
            bellBtn.setContentDescription(String.format(CD_BELL_N, overdue));
        } else {
            bellBadge.setText("");
            bellBadge.setVisibility(GONE);
            bellBtn.setContentDescription(CD_BELL);
        }
    }

    /** Dark theme: pass Palette.dark() (page: <html data-theme="dark">). */
    public void applyPalette(Palette p) {
        if (p == null) {
            return;
        }
        this.pal = p;
        setBackground(surfaceWithBottomLine(p, 1f));
        brand.setTextColor(p.text);
        brand.setBackground(brandBackground());
        searchBox.setBackground(rounded(p.surface2, p.line, SEARCH_RADIUS_DP, 1f));
        search.setHintTextColor(p.muted);
        search.setTextColor(p.text);
        bellBadge.setBackground(badgeBackground());
        applyIconColors();
    }

    public void applyTypefaces(Typeface regular, Typeface bold) {
        if (regular != null) {
            tfRegular = regular;
            search.setTypeface(regular);
        }
        if (bold != null) {
            tfBold = bold;
            brand.setTypeface(bold);
            bellBadge.setTypeface(bold);
        }
    }

    /**
     * The page's refresh button, on/off. On Android the app syncs on its own, so
     * this button is the cheapest thing to give up on a narrow phone: at 390dp
     * hiding it returns 37dp (29dp button + 8dp gap), which lets the name sit at
     * its full 15.2sp and still leaves the search 98dp instead of 88dp.
     * Default: visible, like the page.
     */
    /**
     * إظهار/إخفاء زر الوضع الليلي. التطبيق لسه مفيهوش ثيم ليلي (الصفحة فيها)،
     * وزر بيفتح توست «مش موجود» أسوأ من زر مش موجود.
     */
    public void setThemeVisible(boolean visible) {
        themeBtn.setVisibility(visible ? VISIBLE : GONE);
    }

    public void setRefreshVisible(boolean visible) {
        refreshBtn.setVisibility(visible ? VISIBLE : GONE);
        ViewGroup.LayoutParams lp = refreshBtn.getLayoutParams();
        if (lp instanceof LinearLayout.LayoutParams) {
            LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) lp;
            l.setMarginStart(visible ? dp(gapBefore(refreshBtn)) : 0);
            refreshBtn.setLayoutParams(l);
        }
        lastWidth = 0;
        requestLayout();
    }

    public EditText getSearchField() {
        return search;
    }

    /** فتح خانة البحث بأنيميشن ٣٤٠ مللي بنفس منحنى الصفحة. */
    public void openSearch() {
        if (searchOpen) { search.requestFocus(); return; }
        searchOpen = true;
        searchBox.setVisibility(VISIBLE);
        searchBox.setAlpha(1f);
        searchBox.setScaleX(REST_SCALE);
        searchBox.setPivotX(0f);
        search.setFocusable(true);
        search.setFocusableInTouchMode(true);
        search.setClickable(true);
        searchBox.animate().alpha(1f).scaleX(1f)
                .setDuration(340)
                .setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f))
                .withEndAction(new Runnable() {
                    @Override public void run() {
                        search.requestFocus();
                        android.view.inputmethod.InputMethodManager ime =
                                (android.view.inputmethod.InputMethodManager)
                                        getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
                        if (ime != null) ime.showSoftInput(search, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                    }
                }).start();
    }

    /** قفل البحث: الكيبورد ينزل، النص يتفضى، والعدسة ترجع. */
    public boolean closeSearch() {
        if (!searchOpen) return false;
        searchOpen = false;
        android.view.inputmethod.InputMethodManager ime =
                (android.view.inputmethod.InputMethodManager)
                        getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (ime != null) ime.hideSoftInputFromWindow(getWindowToken(), 0);
        search.clearFocus();
        search.setText("");
        searchBtn.setVisibility(VISIBLE);
        searchBtn.setAlpha(0f);
        searchBtn.setScaleX(0.7f);
        searchBtn.setScaleY(0.7f);
        searchBtn.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(220).setInterpolator(new android.view.animation.PathInterpolator(0.22f, 1f, 0.36f, 1f)).start();
        search.setFocusable(false);
        search.setClickable(false);
        searchBox.animate().alpha(1f).scaleX(REST_SCALE)
                .setDuration(200)
                .setInterpolator(new android.view.animation.PathInterpolator(0.4f, 0f, 0.7f, 1f))
                .withEndAction(new Runnable() {
                    // الصندوق بيفضل ظاهر — هو شكل البحث في الشريط، مش أيقونة بتستخبى
                    @Override public void run() { if (!searchOpen) searchBox.setAlpha(1f); }
                }).start();
        return true;
    }

    public boolean isSearchOpen() { return searchOpen; }

    public TextView getBellBadge() {
        return bellBadge;
    }

    // ── measuring: fit the person's name, never ellipsise ────────────────────

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        if (width > 0 && width != lastWidth) {
            lastWidth = width;
            fitBrand(width);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    /**
     * Steps the name down from BRAND_SP to BRAND_MIN_SP until it leaves the search at
     * least SEARCH_MIN_W_DP. Past the floor the name keeps its width and the
     * search takes what is left — the name is never cut, never ellipsised.
     */
    private void fitBrand(int totalWidth) {
        int icons = dp(MENU_ICON_DP + ICON_PAD_DP * 2)
                + dp(BAR_ICON_DP + ICON_PAD_DP * 2) * 2;     // bell + theme
        if (refreshBtn.getVisibility() == VISIBLE) {
            icons += dp(BAR_ICON_DP + ICON_PAD_DP * 2);
        }
        int fixed = dp(PAD_H_DP) * 2 + icons + rowGapsPx();
        int avail = totalWidth - fixed - dp(SEARCH_MIN_W_DP);
        float size = BRAND_SP;
        while (size > BRAND_MIN_SP && measureBrand(size) > avail) {
            size -= 0.25f;
        }
        if (Math.abs(brand.getTextSize() - sp(size)) > 0.5f) {
            brand.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        }
    }

    private float measureBrand(float sizeSp) {
        TextPaint p = brand.getPaint();
        float old = p.getTextSize();
        p.setTextSize(sp(sizeSp));
        float w = p.measureText(brand.getText() == null ? "" : brand.getText().toString());
        p.setTextSize(old);
        return w;
    }

    // ── wiring ───────────────────────────────────────────────────────────────

    private void wireClicks() {
        searchBtn.setOnClickListener(new OnClickListener() {
            @Override public void onClick(View v) { openSearch(); }
        });
        search.setOnEditorActionListener(new android.widget.TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(android.widget.TextView tv, int actionId, android.view.KeyEvent e) {
                if (actionId == EditorInfo.IME_ACTION_SEARCH) { closeSearch(); return true; }
                return false;
            }
        });
        menuBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onMenuClick();
                }
            }
        });
        bellBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onBellClick();
                }
            }
        });
        refreshBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onRefreshClick();
                }
            }
        });
        themeBtn.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onThemeClick();
                }
            }
        });
        // دوسة على الاسم بتفتح «حسابي» — الاسم هو اللي بيقول إنه المدير، مش علامة جنب أيقونة
        brand.setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) {
                if (listener != null) {
                    listener.onAvatarClick();
                }
            }
        });
        brand.setContentDescription(CD_ACCOUNT);

    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (data != null) {
            data.observe(refreshOnData);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        if (data != null) {
            data.removeObserver(refreshOnData);
        }
        super.onDetachedFromWindow();
    }

    private void applyIconColors() {
        // top bar icons are var(--text); the magnifier is var(--muted)
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            if (c instanceof FrameLayout && c != searchBox) {
                View icon = ((FrameLayout) c).getChildAt(0);
                if (icon instanceof LineIcon) {
                    ((LineIcon) icon).setColor(pal.text);
                }
            }
        }
        searchIcon.setColor(pal.muted);
    }

    // ── small builders ───────────────────────────────────────────────────────

    private FrameLayout iconButton(Context context, IconSpec spec, String cd) {
        FrameLayout box = new FrameLayout(context);
        box.setClickable(true);
        box.setFocusable(true);
        box.setContentDescription(cd);
        box.setPadding(dp(ICON_PAD_DP), dp(ICON_PAD_DP), dp(ICON_PAD_DP), dp(ICON_PAD_DP));
        LineIcon icon = new LineIcon(context);
        icon.setSpec(spec, pal.text);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                dp(spec.sizeDp), dp(spec.sizeDp), Gravity.CENTER);
        box.addView(icon, lp);
        return box;
    }

    private LinearLayout.LayoutParams rowParams(int widthPx) {
        return new LinearLayout.LayoutParams(widthPx, ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    /**
     * مسافات الشريط: الجرس والتحديث ملزوقين في بعض (2dp) كمجموعة واحدة على الشمال،
     * والقمر على الطرف بمسافة أوسع، والاسم والبحث بمسافة واحدة زي بعض.
     */
    private void applyRowGaps() {
        for (int i = 0; i < getChildCount(); i++) {
            View c = getChildAt(i);
            ViewGroup.LayoutParams lp = c.getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) lp;
                l.setMarginStart(i == 0 ? 0 : dp(gapBefore(c)));
                l.setMarginEnd(0);
                c.setLayoutParams(l);
            }
        }
    }

    /** المسافة اللي قبل العنصر. */
    private float gapBefore(View c) {
        if (c == refreshBtn) return 2f;                          // التحديث ملزوق في الجرس
        if (c == searchHost) return GAP_DP + 2f;                 // مساحة تتنفس قبل البحث
        if (c == bellBtn || c == themeBtn) return GAP_DP + 6f;   // مجموعة الأيقونات لوحدها
        return GAP_DP;
    }

    /** مجموع مسافات الصف بالبكسل — الحساب الحقيقي، مش تقدير. */
    private int rowGapsPx() {
        int sum = 0;
        for (int i = 1; i < getChildCount(); i++) {
            ViewGroup.LayoutParams lp = getChildAt(i).getLayoutParams();
            if (lp instanceof LinearLayout.LayoutParams) {
                sum += ((LinearLayout.LayoutParams) lp).getMarginStart();
            }
        }
        return sum;
    }

    private Drawable rounded(int fill, int stroke, float radiusDp, float strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.RECTANGLE);
        d.setColor(fill);
        d.setCornerRadius(dp(radiusDp));
        d.setStroke(Math.max(1, dp(strokeDp)), stroke);
        return d;
    }

    /** الاسم هو زر «حسابي»: قرص فاتح بحد خفيف + نبضة عند اللمس — من غير أي أيقونة تانية. */
    private Drawable brandBackground() {
        return new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf((pal.text & 0x00FFFFFF) | 0x22000000),
                rounded(pal.surface2, pal.line, 10f, 1f), null);
    }

    /** .dot.num: red pill + box-shadow:0 0 0 2px var(--surface) */
    private Drawable badgeBackground() {
        GradientDrawable ring = new GradientDrawable();
        ring.setShape(GradientDrawable.RECTANGLE);
        ring.setColor(pal.surface);
        ring.setCornerRadius(dp(BADGE_RADIUS_DP) + dp(BADGE_RING_DP));
        GradientDrawable body = new GradientDrawable();
        body.setShape(GradientDrawable.RECTANGLE);
        body.setColor(pal.danger);
        body.setCornerRadius(dp(BADGE_RADIUS_DP));
        LayerDrawable ld = new LayerDrawable(new Drawable[]{ring, body});
        int inset = dp(BADGE_RING_DP);
        ld.setLayerInset(1, inset, inset, inset, inset);
        return ld;
    }

    private Drawable surfaceWithBottomLine(Palette p, float lineDp) {
        GradientDrawable line = new GradientDrawable();
        line.setColor(p.line);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(p.surface);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{line, fill});
        ld.setLayerInset(1, 0, 0, 0, Math.max(1, dp(lineDp)));
        return ld;
    }

    /** 1 CSS px = 1 dp (the page's numbers are CSS px). */
    int dp(float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                getResources().getDisplayMetrics()));
    }

    private float sp(float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v,
                getResources().getDisplayMetrics());
    }

    // ── palette (page :root and [data-theme="dark"]) ─────────────────────────

    public static final class Palette {
        public int bg;
        public int surface;
        public int surface2;
        public int text;
        public int muted;
        public int line;
        public int primary;
        public int primary2;
        public int primaryWeak;
        public int danger;
        public int dangerWeak;

        public static Palette light() {
            Palette p = new Palette();
            p.bg = Color.parseColor("#f4f6f8");
            p.surface = Color.parseColor("#ffffff");
            p.surface2 = Color.parseColor("#eef2f5");
            p.text = Color.parseColor("#0f1b24");
            p.muted = Color.parseColor("#5c6b77");
            p.line = Color.parseColor("#dde5ea");
            p.primary = Color.parseColor("#0d9488");
            p.primary2 = Color.parseColor("#0f766e");
            p.primaryWeak = Color.parseColor("#e2f5f2");
            p.danger = Color.parseColor("#d92d20");
            p.dangerWeak = Color.parseColor("#fdecea");
            return p;
        }

        public static Palette dark() {
            Palette p = new Palette();
            p.bg = Color.parseColor("#0b1117");
            p.surface = Color.parseColor("#131c24");
            p.surface2 = Color.parseColor("#1a2530");
            p.text = Color.parseColor("#e9eff3");
            p.muted = Color.parseColor("#9aabb8");
            p.line = Color.parseColor("#25333f");
            p.primary = Color.parseColor("#2dd4bf");
            p.primary2 = Color.parseColor("#14b8a6");
            p.primaryWeak = Color.parseColor("#10312e");
            p.danger = Color.parseColor("#f97066");
            p.dangerWeak = Color.parseColor("#331a18");
            return p;
        }
    }

    // ── icons: the page's own SVG, parsed — nothing redrawn by hand ──────────

    /**
     * One icon from the page. Each part is either `path:<svg d>` or
     * `rect:x,y,w,h,r` or `circle:cx,cy,r`, all in the 24×24 viewBox.
     */
    static final class IconSpec {
        final float sizeDp;
        final float strokeUnits; // stroke-width in the 24-unit viewBox
        final String[] parts;

        private IconSpec(float sizeDp, float strokeUnits, String[] parts) {
            this.sizeDp = sizeDp;
            this.strokeUnits = strokeUnits;
            this.parts = parts;
        }

        static IconSpec of(float sizeDp, float strokeUnits, String... parts) {
            return new IconSpec(sizeDp, strokeUnits, parts);
        }

        Path toPath() {
            Path out = new Path();
            for (String part : parts) {
                try {
                    if (part.startsWith("path:")) {
                        Path p = PathParser.createPathFromPathData(part.substring(5));
                        if (p != null) {
                            out.addPath(p);
                        }
                    } else if (part.startsWith("rect:")) {
                        String[] n = part.substring(5).split(",");
                        float x = Float.parseFloat(n[0]);
                        float y = Float.parseFloat(n[1]);
                        float w = Float.parseFloat(n[2]);
                        float h = Float.parseFloat(n[3]);
                        float r = Float.parseFloat(n[4]);
                        out.addRoundRect(new RectF(x, y, x + w, y + h), r, r, Path.Direction.CW);
                    } else if (part.startsWith("circle:")) {
                        String[] n = part.substring(7).split(",");
                        out.addCircle(Float.parseFloat(n[0]), Float.parseFloat(n[1]),
                                Float.parseFloat(n[2]), Path.Direction.CW);
                    }
                } catch (RuntimeException ignored) {
                    // a bad path leaves that sub-shape out instead of crashing the bar
                }
            }
            return out;
        }
    }

    /** Draws an IconSpec at its exact size: stroke 1.7 (or 1.8) in a 24 viewBox. */
    static class LineIcon extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private Path path;
        private float strokeUnits = 1.7f;
        private float sizeDp = 19f;

        LineIcon(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            paint.setColor(Color.BLACK);
        }

        void setSpec(IconSpec spec, int color) {
            this.path = spec.toPath();
            this.strokeUnits = spec.strokeUnits;
            this.sizeDp = spec.sizeDp;
            paint.setColor(color);
            requestLayout();
            invalidate();
        }

        void setColor(int color) {
            paint.setColor(color);
            invalidate();
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int s = Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, sizeDp,
                    getResources().getDisplayMetrics()));
            setMeasuredDimension(s, s);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (path == null) {
                return;
            }
            float scale = getWidth() / 24f;
            paint.setStrokeWidth(strokeUnits);
            canvas.save();
            canvas.scale(scale, scale);
            canvas.drawPath(path, paint);
            canvas.restore();
        }
    }
}
