/*
 * ============================================================================
 *  LoginActivity.java — شاشة الدخول (شاشة القفل) — عيادة دكتور محمود سعيد بدر
 * ============================================================================
 *
 *  Matched to the live web app, not eyeballed:
 *    index.html  <div id="lock" class="lock"> ... <div id="lock-body">
 *    app.js      cloudLoginHTML()  — the body the page actually shows him
 *                authErrorMsg()    — every error string below
 *                cloudReset handler + openModal('استرجاع كلمة السر', ...)
 *    styles.css  .lock / .lock-card / .lock-brand / .lock-foot / .field /
 *                .btn / .btn.ghost / .btn.sm / .btn.block / .hint / .row /
 *                .toast / .modal* / [data-theme="dark"]
 *
 *  Element order, top to bottom (RTL), exactly as the page has it:
 *    .lock (centred, 24px padding, radial #e2f5f2 glow at 80% / -10%)
 *      .lock-card (max-width 420, radius 22, 26x22 padding, hairline #dde5ea)
 *        .lock-brand   logo-tile.png 56x56 + h1 «عيادة دكتور محمود سعيد بدر»
 *                      + p «إدارة العيادة»
 *        form
 *          .field «البريد الإلكتروني»  input (bg #eef2f5, radius 11)
 *          .field «كلمة السر»          input (password)
 *          .btn.block «دخول»
 *        .row  «مساعد جديد؟ اعمل حساب»  ·  «نسيت كلمة السر»   (ghost, sm, wrap)
 *        .hint «الدخول بحسابك. لو معاك مساعد جديد، …»
 *      .lock-foot «بياناتك على السحابة، ونسخة بتتعمل من الإعدادات.»
 *
 *  There is deliberately NO «اعمل حساب الدكتور» / «أول مرة؟ اعمل حساب العيادة»
 *  button: his account exists, so #loginFirstRun stays hidden on the page.
 *
 *  WHAT TO DO WITH THIS FILE
 *  1. Add your project's package line at the top (none is assumed here).
 *  2. Set LoginActivity.DATA and LoginActivity.ACTIONS from your app layer
 *     before launching it (they are static so they survive rotation).
 *  3. Replace every LocalSkin.xxx(...) call with your Skin.xxx(...) — the names
 *     are listed below and the stub at the bottom of this file is a working
 *     placeholder you can delete once Skin covers them:
 *       LocalSkin.dp(Context, float)                 → Skin.dp(...)
 *       LocalSkin.typeface(Context, int weight)      → Skin.typeface(...)   Cairo 400/600/700/800
 *       LocalSkin.box(fill, stroke, radius, Context) → Skin.card / Skin.pill
 *       LocalSkin.buttonBox(fill, pressed, stroke, radius, Context) → Skin.button
 *       LocalSkin.inputBox(fill, stroke, focusFill, focusStroke, radius, Context) → Skin.input
 *       LocalSkin.topRounded(fill, stroke, radius, Context) → Skin.sheet
 *       LocalSkin.backdrop(Context, bg, tint)        → Skin.screenBackdrop
 *       LocalSkin.logo(Context)                      → Skin.logo (R.drawable.logo_tile)
 *       LocalSkin.shade(color, factor)               → Skin.shade (pressed state only)
 *     Colours come from Palette below (light + the page's real dark tokens), so
 *     if Skin owns theming, make Palette read Skin's tokens instead.
 *  4. Text is inline in Java on purpose: every string here is the page's own
 *     wording, character for character (including his spelling). Move them to
 *     strings.xml if your project requires it — do not reword them.
 *
 *  KNOWN GAPS (also in the report)
 *  - No Android renderer was available here, so this file was not run or
 *    screenshotted. The attached PNGs are the real page's login screen rendered
 *    from its own stylesheet at 390 and 360 px — the reference to match against.
 *  - The logo is the page's logo-tile.png (attached). LocalSkin.logo() looks for
 *    assets/logo-tile.png, then a drawable named logo_tile, then hides the slot.
 *  - Cairo needs to be in assets/fonts/ (Cairo-Regular/SemiBold/Bold/ExtraBold
 *    .ttf) or come from Skin; otherwise the system sans-serif is used.
 *  - Status bar / edge-to-edge / IME insets are left to your theme (Skin).
 *  - «مساعد جديد؟ اعمل حساب» opens the assistant signup body, which is a
 *    different screen — it is routed out through onNewAssistant().
 * ============================================================================
 */

package com.drbadr.clinic;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.HashMap;
import java.util.Locale;


public class LoginActivity extends BaseActivity {

    /* =====================================================================
     * 1) THE DATA THIS SCREEN READS — implement this in your app layer.
     * ===================================================================== */

    public interface LoginData {
        /**
         * Clinic name in the card header. The page hardcodes this line, so return
         * null (or nothing wired) and DEFAULT_CLINIC below is used — the same text
         * the page prints. Only override it if the app wants the renamed clinic.
         */
        String clinicName();

        /** True when the saved theme is dark (db.settings.theme == "dark"). */
        boolean darkTheme();
    }

    /**
     * What the screen asks the app to do. Nothing here is invented behaviour:
     *   onSignIn        ← the page's cloudLogin handler  (Cloud.signIn)
     *   onForgotPassword← the page's cloudReset handler  (Cloud.resetPassword)
     *   onNewAssistant  ← the page's cloudSignupForm     (the assistant signup body)
     * Report the result back through the screen: setBusy(false) then
     * showError(authError(code, raw)) — or showResetSent() for the reset flow.
     */
    public interface LoginActions {
        void onSignIn(LoginActivity screen, String email, String password);

        void onForgotPassword(LoginActivity screen, String email);

        void onNewAssistant(LoginActivity screen);
    }

    /** Set these before starting the activity (static so rotation keeps them). */
    public static LoginData DATA;
    public static LoginActions ACTIONS;

    /* =====================================================================
     * 2) THE PAGE'S OWN WORDS — do not reword.
     * ===================================================================== */

    private static final String DEFAULT_CLINIC = "عيادة دكتور محمود سعيد بدر";
    private static final String T_SUBTITLE = "إدارة العيادة";
    private static final String T_EMAIL_LABEL = "البريد الإلكتروني";
    private static final String T_PASS_LABEL = "كلمة السر";
    private static final String T_SIGN_IN = "دخول";
    private static final String T_NEW_ASSISTANT = "مساعد جديد؟ اعمل حساب";
    private static final String T_FORGOT = "نسيت كلمة السر";
    private static final String T_LOGIN_HINT =
            "الدخول بحسابك. لو معاك مساعد جديد، يفتح نفس الرابط ويعمل حساب من «مساعد جديد؟ اعمل حساب».";
    private static final String T_FOOT =
            "بياناتك على السحابة، ونسخة بتتعمل من الإعدادات.";
    private static final String T_RESET_TITLE = "استرجاع كلمة السر";
    private static final String T_RESET_BODY = "اكتب إيميلك وهنبعتلك لينك تغيّر منه كلمة السر.";
    private static final String T_RESET_SEND = "ابعت اللينك";
    private static final String T_RESET_CANCEL = "إلغاء";
    private static final String T_RESET_SENT = "لو الإيميل مسجل، اللينك هيوصلك على البريد";
    private static final String T_CLOSE = "✕";

    /* =====================================================================
     * 3) SIZES FROM THE PAGE (rem × 16px → sp, px → dp, radius px → dp)
     * ===================================================================== */

    private static final float TS_BRAND = 17.6f;   // .lock-brand h1  1.1rem
    private static final float TS_SUB = 13.6f;     // .lock-brand p   .85rem
    private static final float TS_LABEL = 13.12f;  // .field > span   .82rem
    private static final float TS_INPUT = 15f;     // body 15px
    private static final float TS_BTN = 14.72f;    // .btn            .92rem
    private static final float TS_BTN_SM = 13.12f; // .btn.sm         .82rem
    private static final float TS_HINT = 12.48f;   // .hint           .78rem
    private static final float TS_FOOT = 12.48f;   // .lock-foot      .78rem
    private static final float TS_TOAST = 14.08f;  // .toast          .88rem
    private static final float TS_MODAL_TITLE = 16.8f; // .modal-head h2 1.05rem
    private static final float TS_MODAL_BODY = 13.12f; // .small         .82rem

    private static final float R_CARD = 22f;       // .lock-card border-radius
    private static final float R_BTN = 12f;        // .btn
    private static final float R_BTN_SM = 10f;     // .btn.sm / .icon-btn
    private static final float R_INPUT = 11f;      // .field input
    private static final float R_SHEET = 20f;      // .modal-card (phone)
    private static final float R_PILL = 999f;      // .toast

    private static final int PAD_SCREEN = 24;      // .lock padding
    private static final int PAD_CARD_V = 26;      // .lock-card padding 26px 22px
    private static final int PAD_CARD_H = 22;
    private static final int GAP_BRAND = 12;       // .lock-brand gap
    private static final int BRAND_LOGO = 56;      // <img width=56 height=56>
    private static final int MB_BRAND = 20;        // .lock-brand margin-bottom
    private static final int MB_FIELD = 12;        // .field margin-bottom
    private static final int MB_LABEL = 5;         // .field > span margin-bottom
    private static final int GAP_BUTTONS = 8;      // that row's inline gap:8px
    private static final int MT_BUTTONS = 10;      // that row's inline margin-top:10px
    private static final int MT_HINT = 12;         // the hint's inline margin-top:12px
    private static final int GAP_FOOT = 18;        // .lock gap between card and foot
    private static final int CARD_MAX_W = 420;     // .lock-card max-width
    private static final int TOAST_BOTTOM = 76;    // phone rule: bottom:calc(76px + safe-area)

    /* =====================================================================
     * 4) STATE + VIEWS
     * ===================================================================== */

    private Palette p;
    private boolean busy;

    private FrameLayout root;
    private TextView toast;
    private TextView signInButton;
    private TextView newAssistantButton;
    private TextView forgotButton;
    private EditText emailInput;
    private EditText passInput;
    private Dialog resetDialog;

    private final Runnable hideToast = new Runnable() {
        @Override
        public void run() {
            if (toast == null) return;
            toast.animate().alpha(0f).setDuration(160).withEndAction(new Runnable() {
                @Override
                public void run() {
                    if (toast != null) toast.setVisibility(View.GONE);
                }
            }).start();
        }
    };

    /* =====================================================================
     * 5) LIFECYCLE
     * ===================================================================== */

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        Skin.statusBar(this);
        // الشاشة دي هي نقطة البداية في المانيفست، فبتتفتح قبل MainActivity:
        // لازم تربط نفسها بالبيانات والأفعال هنا، مش في goLogin.
        if (DATA == null || ACTIONS == null) {
            LoginStoreData bridge = new LoginStoreData();
            DATA = bridge;
            ACTIONS = bridge;
        }
        // No XML theme in this project: pick the platform theme before the
        // window exists, then paint the page's own colours over it.
        final boolean dark = Skin.dark;   // الوضع الليلي من البالِت العام
        setTheme(dark ? android.R.style.Theme_DeviceDefault_NoActionBar
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar);
        super.onCreate(savedInstanceState);

        p = Palette.of(dark);
        applyWindowChrome(dark);

        // البوّابة على أول فتح من الأيقونة: لو البصمة مفعّلة وفيه جلسة محمية،
        // بنسأل قبل ما نعرض فورم كلمة السر خالص.
        if (SecureStore.enabled(this) && SecureStore.hasSession(this)) {
            BioGate.gate(this, new Runnable() {
                @Override public void run() {
                    startActivity(new android.content.Intent(LoginActivity.this, MainActivity.class));
                    finish();
                }
            }, new Runnable() {
                @Override public void run() {
                    // لغى أو فشل: يفضل هنا ويكتب كلمة السر — مش بيدخل التطبيق
                }
            });
        }
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(LocalSkin.backdrop(this, p.bg, p.primaryWeak));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.addView(buildContent(), new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        root.addView(buildToast(), toastParams());
        setContentView(root);
    }

    /**
     * The window and the status bar with the plain platform APIs (this project
     * has no AppCompat). The page has no status bar of its own, so the bar takes
     * the page background and its icons follow the light/dark tokens.
     */
    @SuppressWarnings("deprecation")
    private void applyWindowChrome(boolean dark) {
        // ألوان الشريط مش أساس الشاشة: لو الجهاز/البيئة رفضت، الشاشة تشتغل عادي
        try {
            applyWindowChromeUnsafe(dark);
        } catch (Throwable ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private void applyWindowChromeUnsafe(boolean dark) {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
                | WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
        w.setBackgroundDrawable(new ColorDrawable(p.bg));
        w.setStatusBarColor(p.bg);
        w.setNavigationBarColor(p.bg);
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = w.getInsetsController();
            if (controller != null) {
                int lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                controller.setSystemBarsAppearance(dark ? 0 : lightBars, lightBars);
            }
        } else {
            View decor = w.getDecorView();
            int flags = decor.getSystemUiVisibility();
            int lightBars = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) lightBars |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            flags = dark ? (flags & ~lightBars) : (flags | lightBars);
            decor.setSystemUiVisibility(flags);
        }
    }

    @Override
    protected void onDestroy() {
        if (toast != null) toast.removeCallbacks(hideToast);
        if (resetDialog != null && resetDialog.isShowing()) resetDialog.dismiss();
        resetDialog = null;
        super.onDestroy();
    }

    /* =====================================================================
     * 6) THE SCREEN, TOP TO BOTTOM
     * ===================================================================== */

    private View buildContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(PAD_SCREEN), dp(PAD_SCREEN), dp(PAD_SCREEN), dp(PAD_SCREEN));

        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(CARD_MAX_W), screenW - dp(PAD_SCREEN * 2));

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LocalSkin.box(p.surface, p.line, R_CARD, this));
        card.setPadding(dp(PAD_CARD_H), dp(PAD_CARD_V), dp(PAD_CARD_H), dp(PAD_CARD_V));
        card.setElevation(dp(3)); // CSS 0 1px 2px / 0 8px 24px, softened

        // each builder carries its own margins, so no LayoutParams here
        card.addView(buildBrand());
        card.addView(buildForm());
        card.addView(buildGhostRow());
        card.addView(buildHint());

        LinearLayout.LayoutParams cardLp =
                new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(card, cardLp);

        TextView foot = text(T_FOOT, TS_FOOT, p.muted, 400);
        foot.setGravity(Gravity.CENTER);
        foot.setTextDirection(View.TEXT_DIRECTION_RTL);
        foot.setLineSpacing(0f, LINE_HEIGHT);
        foot.setMaxWidth(dp(CARD_MAX_W));
        LinearLayout.LayoutParams footLp =
                new LinearLayout.LayoutParams(cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(GAP_FOOT);
        footLp.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(foot, footLp);

        return content;
    }

    /** .lock-brand: logo tile, then h1 + p, right to left. */
    private View buildBrand() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        ImageView logo = new ImageView(this);
        Drawable tile = LocalSkin.logo(this);
        if (tile != null) logo.setImageDrawable(tile);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams logoLp = new LinearLayout.LayoutParams(dp(BRAND_LOGO), dp(BRAND_LOGO));
        logoLp.setMarginEnd(dp(GAP_BRAND));
        row.addView(logo, logoLp);

        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);

        String name = DATA != null && DATA.clinicName() != null && DATA.clinicName().length() > 0
                ? DATA.clinicName() : DEFAULT_CLINIC;
        TextView h1 = text(name, TS_BRAND, p.text, 700);
        h1.setLineSpacing(0f, 1.3f); // h1..h4 line-height 1.3
        TextView sub = text(T_SUBTITLE, TS_SUB, p.muted, 400);
        titles.addView(h1, matchWrap());
        titles.addView(sub, matchWrap());

        row.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(MB_BRAND);
        row.setLayoutParams(lp);
        return row;
    }

    /** The page's <form data-form="cloudLogin">: two fields and «دخول». */
    private View buildForm() {
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);

        emailInput = input(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        emailInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        // The page opens with both fields empty (no value attribute) — no prefill here.
        if (Build.VERSION.SDK_INT >= 26) {
            emailInput.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);
        }
        form.addView(field(T_EMAIL_LABEL, emailInput));

        passInput = input(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passInput.setImeOptions(EditorInfo.IME_ACTION_DONE);
        if (Build.VERSION.SDK_INT >= 26) {
            passInput.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        }
        passInput.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submit();
                    return true;
                }
                return false;
            }
        });
        form.addView(field(T_PASS_LABEL, passInput));

        signInButton = button(T_SIGN_IN, TS_BTN, Color.WHITE, p.primary,
                LocalSkin.shade(p.primary, 0.92f), Color.TRANSPARENT, R_BTN, 16, 10);
        signInButton.setMinHeight(dp(45));
        signInButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submit();
            }
        });
        form.addView(signInButton, matchWrap());
        form.setLayoutParams(matchWrap());
        return form;
    }

    /** .row with the two ghost buttons; the page wraps them on a narrow phone. */
    private View buildGhostRow() {
        WrapRow row = new WrapRow(this, dp(GAP_BUTTONS));

        newAssistantButton = button(T_NEW_ASSISTANT, TS_BTN_SM, p.text, p.surface,
                p.surface2, p.line, R_BTN_SM, 11, 6);
        newAssistantButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (ACTIONS != null) ACTIONS.onNewAssistant(LoginActivity.this);
            }
        });
        row.addView(newAssistantButton);

        forgotButton = button(T_FORGOT, TS_BTN_SM, p.text, p.surface,
                p.surface2, p.line, R_BTN_SM, 11, 6);
        forgotButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openResetDialog();
            }
        });
        row.addView(forgotButton);

        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(MT_BUTTONS);
        row.setLayoutParams(lp);
        return row;
    }

    /** The hint paragraph under the buttons. */
    private View buildHint() {
        TextView hint = text(T_LOGIN_HINT, TS_HINT, p.muted, 400);
        hint.setLineSpacing(0f, LINE_HEIGHT);
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(MT_HINT);
        hint.setLayoutParams(lp);
        return hint;
    }

    /* =====================================================================
     * 7) «نسيت كلمة السر» — the page's modal, phone sheet style
     *     (.modal-card: radius 20 20 0 0, padding 18, hairline, scrim .5)
     * ===================================================================== */

    private void openResetDialog() {
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(LocalSkin.topRounded(p.surface, p.line, R_SHEET, this));
        card.setPadding(dp(18), dp(18), dp(18), dp(18));

        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text(T_RESET_TITLE, TS_MODAL_TITLE, p.text, 700);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView close = text(T_CLOSE, TS_BRAND, p.text, 400);
        close.setGravity(Gravity.CENTER);
        close.setPadding(dp(6), dp(6), dp(6), dp(6));
        close.setBackground(LocalSkin.buttonBox(Color.TRANSPARENT, p.surface2,
                Color.TRANSPARENT, R_BTN_SM, this));
        close.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });
        head.addView(close, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams headLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        headLp.bottomMargin = dp(12); // .modal-head margin-bottom
        card.addView(head, headLp);

        TextView body = text(T_RESET_BODY, TS_MODAL_BODY, p.muted, 400);
        body.setLineSpacing(0f, LINE_HEIGHT);
        LinearLayout.LayoutParams bodyLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        bodyLp.bottomMargin = dp(12);
        card.addView(body, bodyLp);

        final EditText mail = input(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        mail.setImeOptions(EditorInfo.IME_ACTION_DONE);
        card.addView(field(T_EMAIL_LABEL, mail));

        LinearLayout foot = new LinearLayout(this);
        foot.setOrientation(LinearLayout.HORIZONTAL);
        TextView send = button(T_RESET_SEND, TS_BTN, Color.WHITE, p.primary,
                LocalSkin.shade(p.primary, 0.92f), Color.TRANSPARENT, R_BTN, 16, 10);
        TextView cancel = button(T_RESET_CANCEL, TS_BTN, p.text, p.surface,
                p.surface2, p.line, R_BTN, 16, 10);
        LinearLayout.LayoutParams halfLp =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        halfLp.setMarginEnd(dp(8));
        foot.addView(send, halfLp);
        foot.addView(cancel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout.LayoutParams footLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        footLp.topMargin = dp(16); // .modal-foot margin-top
        card.addView(foot, footLp);

        send.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String email = mail.getText().toString().trim().toLowerCase(Locale.ROOT);
                if (email.length() == 0) {
                    mail.requestFocus();
                    return;
                }
                if (ACTIONS != null) ACTIONS.onForgotPassword(LoginActivity.this, email);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dialog.dismiss();
            }
        });

        dialog.setContentView(card);
        Window w = dialog.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.BOTTOM);
            w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams attrs = w.getAttributes();
            attrs.dimAmount = 0.5f; // .modal-scrim rgba(6,12,18,.5)
            w.setAttributes(attrs);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }
        resetDialog = dialog;
        dialog.show();
        mail.requestFocus();
    }

    /* =====================================================================
     * 8) PUBLIC API — the app layer calls these when its async work lands
     * ===================================================================== */

    /** Locks «دخول» while the request is in flight (.btn:disabled{opacity:.5}). */
    public void setBusy(boolean busy) {
        this.busy = busy;
        if (signInButton != null) {
            signInButton.setEnabled(!busy);
            signInButton.setAlpha(busy ? 0.5f : 1f);
        }
    }

    /** The page's toast: «كلمة السر غلط», «الإيميل ده مش مسجل», … */
    public void showError(String message) {
        setBusy(false);
        showToast(message);
    }

    /** Reset link sent — the page's wording, then the sheet closes. */
    public void showResetSent() {
        if (resetDialog != null && resetDialog.isShowing()) resetDialog.dismiss();
        showToast(T_RESET_SENT);
    }

    public void showToast(String message) {
        if (toast == null || message == null) return;
        toast.setText(message);
        toast.setVisibility(View.VISIBLE);
        toast.setAlpha(0f);
        toast.animate().alpha(1f).setDuration(120).start();
        toast.removeCallbacks(hideToast);
        toast.postDelayed(hideToast, 2600); // app.js toast(): setTimeout 2600
    }

    /* =====================================================================
     * 9) ERRORS IN THE PAGE'S WORDING — verbatim from app.js authErrorMsg()
     * ===================================================================== */

    public static String authError(String code, String rawMessage) {
        String c = code == null ? "" : code;
        if (c.equals("auth/wrong-password") || c.equals("auth/invalid-credential")) {
            return "كلمة السر غلط";
        }
        if (c.equals("auth/user-not-found")) return "الإيميل ده مش مسجل";
        if (c.equals("auth/email-already-in-use")) return "الإيميل ده معمول له حساب بالفعل";
        if (c.equals("auth/invalid-email")) return "الإيميل مش صحيح";
        if (c.equals("auth/weak-password")) return "كلمة السر ضعيفة (6 حروف على الأقل)";
        if (c.equals("auth/network-request-failed")) return "مفيش نت — جرب تاني";
        if (c.equals("auth/too-many-requests")) return "محاولات كتير — استنى شوية";
        if (c.equals("auth/unauthorized-domain")) {
            return "الدومين مش مصرح بيه في Firebase (Authorized domains)";
        }
        if (c.equals("auth/configuration-not-found") || c.equals("auth/operation-not-allowed")) {
            return "تسجيل الدخول بالإيميل لسه مش مفعّل في Firebase — لازم يتفعّل Email/Password من Authentication أولاً";
        }
        if (c.equals("auth/internal-error")) return "مشكلة في إعدادات Firebase — راجع خطوات الإعداد";
        return rawMessage != null && rawMessage.length() > 0 ? rawMessage : "حصل خطأ في تسجيل الدخول";
    }

    /* =====================================================================
     * 10) BEHAVIOUR
     * ===================================================================== */

    private void submit() {
        if (busy) return;
        String email = emailInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        String pass = passInput.getText().toString();
        // The page marks both inputs `required`, so the browser blocked empty
        // submits before any app code ran. There is no wording of its own to
        // copy, so an empty field just takes focus (no invented message).
        if (email.length() == 0) {
            emailInput.requestFocus();
            return;
        }
        if (pass.length() == 0) {
            passInput.requestFocus();
            return;
        }
        setBusy(true);
        if (ACTIONS == null) {
            setBusy(false);
            return;
        }
        ACTIONS.onSignIn(this, email, pass);
    }

    /* =====================================================================
     * 11) SMALL BUILDERS
     * ===================================================================== */

    /** body line-height 1.6 on the page; Android multiplier ≈ 1.6 / Cairo's 1.17 */
    private static final float LINE_HEIGHT = 1.36f;

    private int dp(float v) {
        return LocalSkin.dp(this, v);
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String s, float sizeSp, int color, int weight) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(LocalSkin.typeface(this, weight));
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    private TextView button(String s, float sizeSp, int textColor, int fill, int pressedFill,
                            int stroke, float radiusDp, int padH, int padV) {
        TextView b = text(s, sizeSp, textColor, 600);
        b.setGravity(Gravity.CENTER);
        b.setTextDirection(View.TEXT_DIRECTION_RTL);
        b.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        b.setBackground(LocalSkin.buttonBox(fill, pressedFill, stroke, radiusDp, this));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .field — label .82rem/600 muted, 5px under it, 12px under the field. */
    private View field(String labelText, EditText control) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        TextView label = text(labelText, TS_LABEL, p.muted, 600);
        LinearLayout.LayoutParams labelLp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        labelLp.bottomMargin = dp(MB_LABEL);
        f.addView(label, labelLp);
        f.addView(control, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams lp =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(MB_FIELD);
        f.setLayoutParams(lp);
        return f;
    }

    /** .field input — bg surface-2, hairline, radius 11, padding 10/12, 15px text. */
    private EditText input(int inputType) {
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setTextSize(TS_INPUT);
        e.setTextColor(p.text);
        e.setTypeface(LocalSkin.typeface(this, 400));
        e.setBackground(LocalSkin.inputBox(p.surface2, p.line, p.surface, p.primary, R_INPUT, this));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setMinHeight(dp(46));
        // Chrome renders email and password inputs LTR whatever the page dir is.
        e.setTextDirection(View.TEXT_DIRECTION_LTR);
        e.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        e.setSingleLine(true);
        e.setIncludeFontPadding(true);
        return e;
    }

    private TextView buildToast() {
        TextView t = new TextView(this);
        t.setTextSize(TS_TOAST);
        t.setTextColor(p.toastText);
        t.setTypeface(LocalSkin.typeface(this, 400));
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setBackground(LocalSkin.box(p.toastBg, Color.TRANSPARENT, R_PILL, this));
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        t.setVisibility(View.GONE);
        t.setElevation(dp(4));
        int screenW = getResources().getDisplayMetrics().widthPixels;
        t.setMaxWidth((int) (screenW * 0.9f)); // .toast max-width:90vw
        return t;
    }

    private FrameLayout.LayoutParams toastParams() {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        lp.bottomMargin = dp(TOAST_BOTTOM);
        lp.leftMargin = dp(12);
        lp.rightMargin = dp(12);
        return lp;
    }

    /* =====================================================================
     * 12) WRAPPING ROW — .row with flex-wrap (the page drops to one button
     *     per line at 360px wide). RTL aware.
     * ===================================================================== */

    private static final class WrapRow extends ViewGroup {
        private final int gap;
        private int[] xs = new int[0];
        private int[] ys = new int[0];

        WrapRow(Context c, int gapPx) {
            super(c);
            this.gap = gapPx;
        }

        @Override
        protected void onMeasure(int widthSpec, int heightSpec) {
            int width = MeasureSpec.getMode(widthSpec) == MeasureSpec.UNSPECIFIED
                    ? getResources().getDisplayMetrics().widthPixels
                    : MeasureSpec.getSize(widthSpec);
            int n = getChildCount();
            if (xs.length < n) {
                xs = new int[n];
                ys = new int[n];
            }
            int x = 0;
            int y = 0;
            int lineHeight = 0;
            for (int i = 0; i < n; i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) {
                    xs[i] = 0;
                    ys[i] = 0;
                    continue;
                }
                child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                if (x > 0 && x + gap + cw > width) {
                    y += lineHeight + gap;
                    x = 0;
                    lineHeight = 0;
                }
                xs[i] = x;
                ys[i] = y;
                x += cw + gap;
                if (ch > lineHeight) lineHeight = ch;
            }
            setMeasuredDimension(width, resolveSize(y + lineHeight, heightSpec));
        }

        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            boolean rtl = getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
            int width = r - l;
            for (int i = 0; i < getChildCount(); i++) {
                View child = getChildAt(i);
                if (child.getVisibility() == GONE) continue;
                int cw = child.getMeasuredWidth();
                int ch = child.getMeasuredHeight();
                int left = rtl ? width - xs[i] - cw : xs[i];
                child.layout(left, ys[i], left + cw, ys[i] + ch);
            }
        }
    }

    /* =====================================================================
     * 13) PALETTE — the page's tokens. Light from :root, dark from
     *     [data-theme="dark"], both read out of styles.css.
     * ===================================================================== */

    static final class Palette {
        final int bg;
        final int surface;
        final int surface2;
        final int text;
        final int muted;
        final int line;
        final int primary;
        final int primaryWeak;
        final int toastBg;
        final int toastText;

        private Palette(String bg, String surface, String surface2, String text, String muted,
                        String line, String primary, String primaryWeak,
                        String toastBg, String toastText) {
            this.bg = Color.parseColor(bg);
            this.surface = Color.parseColor(surface);
            this.surface2 = Color.parseColor(surface2);
            this.text = Color.parseColor(text);
            this.muted = Color.parseColor(muted);
            this.line = Color.parseColor(line);
            this.primary = Color.parseColor(primary);
            this.primaryWeak = Color.parseColor(primaryWeak);
            this.toastBg = Color.parseColor(toastBg);
            this.toastText = Color.parseColor(toastText);
        }

        static Palette of(boolean dark) {
            return dark
                    ? new Palette("#0b1117", "#131c24", "#1a2530", "#e9eff3", "#9aabb8",
                    "#25333f", "#2dd4bf", "#10312e", "#e9eff3", "#0b1117")
                    : new Palette("#f4f6f8", "#ffffff", "#eef2f5", "#0f1b24", "#5c6b77",
                    "#dde5ea", "#0d9488", "#e2f5f2", "#0f1b24", "#ffffff");
        }
    }

    /* =====================================================================
     * 14) LOCAL SKIN — a working stand-in. Delete this block once the real
     *     Skin.java covers the calls listed at the top of the file.
     * ===================================================================== */

    static final class LocalSkin {
        private static final HashMap<Integer, Typeface> FONTS = new HashMap<Integer, Typeface>();

        private LocalSkin() {
        }

        static int dp(Context c, float v) {
            return Math.round(v * c.getResources().getDisplayMetrics().density);
        }

        /** Cairo 400/600/700/800 — assets/fonts, else the platform sans-serif. */
        static Typeface typeface(Context c, int weight) {
            Integer key = Integer.valueOf(weight);
            Typeface cached = FONTS.get(key);
            if (cached != null) return cached;
            String[] candidates;
            if (weight >= 800) {
                candidates = new String[]{"fonts/Cairo-ExtraBold.ttf", "fonts/Cairo-Bold.ttf"};
            } else if (weight >= 700) {
                candidates = new String[]{"fonts/Cairo-Bold.ttf", "fonts/Cairo-SemiBold.ttf"};
            } else if (weight >= 600) {
                candidates = new String[]{"fonts/Cairo-SemiBold.ttf", "fonts/Cairo-Regular.ttf"};
            } else {
                candidates = new String[]{"fonts/Cairo-Regular.ttf"};
            }
            Typeface tf = null;
            for (int i = 0; i < candidates.length && tf == null; i++) {
                try {
                    tf = Typeface.createFromAsset(c.getAssets(), candidates[i]);
                } catch (Exception ignored) {
                    // asset missing — try the next weight down
                }
            }
            if (tf == null) {
                int style = weight >= 600 ? Typeface.BOLD : Typeface.NORMAL;
                tf = Typeface.create("sans-serif", style);
            }
            FONTS.put(key, tf);
            return tf;
        }

        static Drawable box(int fill, int stroke, float radiusDp, Context c) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setColor(fill);
            g.setCornerRadius(radiusDp >= 999f ? 999f * c.getResources().getDisplayMetrics().density
                    : dp(c, radiusDp));
            if (stroke != Color.TRANSPARENT) g.setStroke(Math.max(1, dp(c, 1)), stroke);
            return g;
        }

        static Drawable topRounded(int fill, int stroke, float radiusDp, Context c) {
            float r = dp(c, radiusDp);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setColor(fill);
            g.setCornerRadii(new float[]{r, r, r, r, 0f, 0f, 0f, 0f});
            if (stroke != Color.TRANSPARENT) g.setStroke(Math.max(1, dp(c, 1)), stroke);
            return g;
        }

        static Drawable buttonBox(int fill, int pressedFill, int stroke, float radiusDp, Context c) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_pressed}, box(pressedFill, stroke, radiusDp, c));
            s.addState(new int[]{}, box(fill, stroke, radiusDp, c));
            return s;
        }

        static Drawable inputBox(int fill, int stroke, int focusFill, int focusStroke,
                                 float radiusDp, Context c) {
            StateListDrawable s = new StateListDrawable();
            s.addState(new int[]{android.R.attr.state_focused},
                    box(focusFill, focusStroke, radiusDp, c));
            s.addState(new int[]{}, box(fill, stroke, radiusDp, c));
            return s;
        }

        static int shade(int color, float factor) {
            int a = Color.alpha(color);
            int r = Math.round(Color.red(color) * factor);
            int g = Math.round(Color.green(color) * factor);
            int b = Math.round(Color.blue(color) * factor);
            return Color.argb(a, Math.min(255, r), Math.min(255, g), Math.min(255, b));
        }

        /**
         * .lock background: radial-gradient(1000px 500px at 80% -10%,
         * var(--primary-weak), transparent 60%), var(--bg).
         */
        static Drawable backdrop(final Context c, final int bg, final int tint) {
            return new Drawable() {
                private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                public void draw(Canvas canvas) {
                    canvas.drawColor(bg);
                    float w = getBounds().width();
                    float h = getBounds().height();
                    if (w <= 0 || h <= 0) return;
                    int transparent = tint & 0x00FFFFFF;
                    RadialGradient gradient = new RadialGradient(0f, 0f, Math.max(1f, dp(c, 500)),
                            new int[]{tint, transparent}, new float[]{0f, 0.6f},
                            Shader.TileMode.CLAMP);
                    Matrix m = new Matrix();
                    m.setScale(2f, 1f);            // 1000px wide ellipse
                    m.postTranslate(w * 0.8f, -0.1f * h);
                    gradient.setLocalMatrix(m);
                    paint.setShader(gradient);
                    canvas.drawRect(0f, 0f, w, h, paint);
                }

                @Override
                public void setAlpha(int alpha) {
                }

                @Override
                public void setColorFilter(ColorFilter cf) {
                }

                @Override
                public int getOpacity() {
                    return PixelFormat.TRANSLUCENT;
                }
            };
        }

        /** logo-tile.png — assets first, then a drawable named logo_tile. */
        static Drawable logo(Context c) {
            try {
                return Drawable.createFromStream(c.getAssets().open("logo-tile.png"), "logo-tile");
            } catch (Exception ignored) {
                // fall through to the drawable
            }
            int id = c.getResources().getIdentifier("logo_tile", "drawable", c.getPackageName());
            if (id != 0) {
                return c.getResources().getDrawable(id, c.getTheme());
            }
            return null;
        }
    }
}
