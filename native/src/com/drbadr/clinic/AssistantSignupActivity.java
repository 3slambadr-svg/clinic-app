/*
 * ============================================================================
 *  AssistantSignupActivity.java — تسجيل المساعد + حالة «مستني موافقة الدكتور»
 *  عيادة دكتور محمود سعيد بدر · package com.drbadr.clinic
 * ============================================================================
 *
 *  Source of truth: the live page's own code (fetched 22/12/2026), not a mock-up:
 *    app.js  cloudSignupHTML()   the signup body, character for character
 *            cloudSignup handler pass!==pass2 → «كلمتين السر مش زي بعض»;
 *                                signUp + createPendingAssistant;
 *                                auth/email-already-in-use → back to login with the
 *                                typed email+password + its own toast
 *            cloudPendingHTML()  the «حسابك مستني موافقة الدكتور» body
 *            authErrorMsg()      every error sentence
 *    index.html  #lock / .lock-card / .lock-brand / .lock-foot — the chrome both
 *                bodies sit inside (the page swaps #lock-body, it does not
 *                navigate: so this screen keeps the same card and brand header)
 *    styles.css  .lock .lock-card .lock-brand .field .field-row .btn .btn.ghost
 *                .btn.block .btn.sm .hint p{margin:0 0 .6em} [data-theme="dark"]
 *
 *  Measured off a real render of that markup with that stylesheet at 390 px
 *  (card 420 wide): brand 56 tall + 20 under it, intro paragraph 2×21 with 12
 *  under it, each field 72 (label 21 + 5 + input 46) with 12 between them,
 *  primary button 45.5, «رجوع لتسجيل الدخول» 45.5 with 8 above it, foot 18 under
 *  the card. Pending body: 8 top padding, ⏳ 32/51.2 + 6, h2 16.8/21.8 + 6.72,
 *  paragraph 2×21 + 7.87, «خروج» 35 tall with 8 above it, 8 bottom padding.
 *  .field-row is two columns only from 900 px up — on a phone it is one column,
 *  which is why كلمة السر and تأكيد كلمة السر stack here.
 *
 *  CONTRACT
 *  1. package com.drbadr.clinic, plain android.app.Activity, no AndroidX, no
 *     Compose, no resources, no R class, no XML. minSdk 26.
 *  2. Wire it before launching:
 *        AssistantSignupActivity.HOST = ...;
 *        AssistantSignupActivity.CLINIC_NAME = "عيادة دكتور محمود سعيد بدر"; // optional
 *     and add the activity to the manifest.
 *  3. Host does the Firebase Auth REST calls (no SDK). What this screen needs:
 *        signUp(name, email, password)   → POST accounts:signUp (register)
 *        openLogin(email, password)      → back to the login screen (prefilled)
 *        logout()                        → from the pending state
 *     Results come back through the screen:
 *        setBusy(boolean)
 *        showError(String code, String rawMessage)   ← pass Firebase's error code
 *        showAccountCreated(String name)             ← switches to the pending body
 *  4. Assumed from your layer (one swap point each, both at the bottom):
 *        U.cairo(Context, boolean)  → Typeface   (page weights 400/600/700/800
 *                                    collapse to regular / bold here)
 *        Skin.pageTitle is NOT used: neither body on the page has a page-head
 *        title. The card header is .lock-brand h1 = 1.1rem = 17.6 sp at every
 *        width, so it must not grow to 20 sp on tablets.
 *        Colours live in Palette (the page's real light + dark tokens).
 *
 *  The pending body is also exposed as a static builder so the LOGIN screen can
 *  show it in one call when an assistant signs in before the doctor activates
 *  the account (that is the page's enterCloudApp behaviour):
 *        setContentView(AssistantSignupActivity.pendingScreen(this, name, onLogout));
 *
 *  NOT RENDERED: there is no emulator here, so this file was compiled but never
 *  run or screenshotted. The attached PNGs are the page's own markup rendered
 *  with its own stylesheet at 390 px — the reference this code follows.
 * ============================================================================
 */

package com.drbadr.clinic;

import android.app.Activity;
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
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public class AssistantSignupActivity extends BaseActivity {

    /* =====================================================================
     * 1) WHAT THIS SCREEN ASKS THE APP TO DO — implement it in your layer.
     * ===================================================================== */

    public interface Host {
        /** Firebase Auth REST accounts:signUp with the clinic's API key. */
        void signUp(AssistantSignupActivity screen, String name, String email, String password);

        /** «رجوع لتسجيل الدخول» — and the page's email-already-in-use redirect. */
        void openLogin(AssistantSignupActivity screen, String email, String password);

        /** «خروج» on the pending body. */
        void logout(AssistantSignupActivity screen);
    }

    /** Set before startActivity(). */
    public static Host HOST;

    /** Optional: the page prints «عيادة دكتور محمود سعيد بدر»; null keeps that text. */
    public static String CLINIC_NAME;

    /* =====================================================================
     * 2) THE PAGE'S OWN WORDS — do not reword.
     * ===================================================================== */

    private static final String DEFAULT_CLINIC = "عيادة دكتور محمود سعيد بدر";
    private static final String T_SUBTITLE = "إدارة العيادة";
    private static final String T_INTRO =
            "اعمل حسابك بنفس الإيميل اللي الدكتور يعرفه. بعد ما تعمله، الدكتور هيوافق عليك من الإعدادات.";
    private static final String T_NAME = "اسمك";
    private static final String T_EMAIL = "البريد الإلكتروني";
    private static final String T_PASS = "كلمة السر";
    private static final String T_PASS2 = "تأكيد كلمة السر";
    private static final String T_CREATE = "إنشاء حساب مساعد";
    private static final String T_BACK = "رجوع لتسجيل الدخول";
    private static final String T_FOOT =
            "بياناتك محفوظة على جهازك. اعمل نسخة احتياطية من الإعدادات كل فترة.";
    private static final String T_MISMATCH = "كلمتين السر مش زي بعض";
    private static final String T_ALREADY =
            "الإيميل ده معمول بيه حساب قبل كده. دوس دخول بنفس كلمة السر";

    private static final String T_PENDING_TITLE = "حسابك مستني موافقة الدكتور";
    private static final String T_PENDING_BODY_1 = "أهلاً ";
    private static final String T_PENDING_BODY_2 =
            ". الدكتور لازم يوافق على حسابك ويحدد صلاحياتك قبل ما تشوف بيانات العيادة. أول ما يوافق، الصفحة هتفتح لوحدها.";
    private static final String T_LOGOUT = "خروج";
    private static final String T_HOURGLASS = "⏳";

    /* =====================================================================
     * 3) SIZES FROM THE PAGE (rem × 16 px → sp, px → dp)
     * ===================================================================== */

    private static final float TS_BRAND = 17.6f;    // .lock-brand h1  1.1rem
    private static final float TS_SUB = 13.6f;      // .lock-brand p   .85rem
    private static final float TS_LABEL = 13.12f;   // .field > span   .82rem
    private static final float TS_INPUT = 15f;      // body 15px
    private static final float TS_BTN = 14.72f;     // .btn            .92rem
    private static final float TS_SMALL = 13.12f;   // .small          .82rem
    private static final float TS_FOOT = 12.48f;    // .lock-foot      .78rem
    private static final float TS_TOAST = 14.08f;   // .toast          .88rem
    private static final float TS_H2 = 16.8f;       // pending h2      1.05rem
    private static final float TS_EMOJI = 32f;      // pending ⏳      2rem

    private static final float R_CARD = 22f;
    private static final float R_BTN = 12f;
    private static final float R_BTN_SM = 10f;
    private static final float R_INPUT = 11f;
    private static final float R_PILL = 999f;

    private static final int PAD_SCREEN = 24;
    private static final int PAD_CARD_V = 26;
    private static final int PAD_CARD_H = 22;
    private static final int BRAND_LOGO = 56;
    private static final int GAP_BRAND = 12;
    private static final int MB_BRAND = 20;
    private static final int MB_FIELD = 12;
    private static final int MB_LABEL = 5;
    private static final int MB_INTRO = 12;      // the intro <p style="margin-bottom:12px">
    private static final int MT_BACK = 8;        // «رجوع لتسجيل الدخول» margin-top:8px
    private static final int GAP_FOOT = 18;
    private static final int CARD_MAX_W = 420;
    private static final int TOAST_BOTTOM = 76;  // phone rule bottom:calc(76px + safe-area)

    // pending body
    private static final int PENDING_PAD_V = 8;
    private static final int MB_EMOJI = 6;
    private static final int MB_H2 = 7;          // h2 margin-bottom .4em of 16.8 = 6.72
    private static final int MB_PENDING_P = 8;   // p margin-bottom .6em of 13.12 = 7.87
    private static final int MT_LOGOUT = 8;

    private static final float LINE_HEIGHT = 1.36f; // body 1.6 on the page

    /* =====================================================================
     * 4) STATE
     * ===================================================================== */

    private Palette p;
    private boolean busy;

    private FrameLayout root;
    private TextView toast;
    private TextView createButton;
    private EditText nameInput;
    private EditText emailInput;
    private EditText passInput;
    private EditText pass2Input;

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
        super.onCreate(savedInstanceState);
        p = Palette.of(isDarkTheme());
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);

        root = new FrameLayout(this);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(Ui.backdrop(this, p.bg, p.primaryWeak));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.addView(buildSignupContent(), new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        toast = buildToast();
        root.addView(toast, toastParams());

        setContentView(root);
    }

    @Override
    protected void onDestroy() {
        if (toast != null) toast.removeCallbacks(hideToast);
        super.onDestroy();
    }

    /** Dark theme follows the saved app setting; the lead can point this at Skin. */
    private boolean isDarkTheme() {
        return (getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /* =====================================================================
     * 6) THE SIGNUP BODY, TOP TO BOTTOM
     * ===================================================================== */

    private View buildSignupContent() {
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(PAD_SCREEN), dp(PAD_SCREEN), dp(PAD_SCREEN), dp(PAD_SCREEN));

        LinearLayout card = buildCard();
        card.addView(buildBrand());
        card.addView(buildSignupBody());

        content.addView(card, cardParams());
        content.addView(buildFoot(), footParams());
        return content;
    }

    private View buildSignupBody() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);

        TextView intro = text(T_INTRO, TS_SMALL, p.muted, false);
        intro.setLineSpacing(0f, LINE_HEIGHT);
        LinearLayout.LayoutParams introLp = matchWrap();
        introLp.bottomMargin = dp(MB_INTRO);
        body.addView(intro, introLp);

        nameInput = input(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        nameInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        body.addView(field(T_NAME, nameInput));

        emailInput = input(InputType.TYPE_CLASS_TEXT
                | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        emailInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        emailInput.setAutofillHints(View.AUTOFILL_HINT_EMAIL_ADDRESS);
        body.addView(field(T_EMAIL, emailInput));

        passInput = input(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        passInput.setImeOptions(EditorInfo.IME_ACTION_NEXT);
        passInput.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        body.addView(field(T_PASS, passInput));

        pass2Input = input(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pass2Input.setImeOptions(EditorInfo.IME_ACTION_DONE);
        pass2Input.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        pass2Input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override
            public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent event) {
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    submit();
                    return true;
                }
                return false;
            }
        });
        body.addView(field(T_PASS2, pass2Input));

        createButton = button(T_CREATE, TS_BTN, Color.WHITE, p.primary,
                Ui.shade(p.primary, 0.92f), Color.TRANSPARENT, R_BTN, 16, 10);
        createButton.setMinHeight(dp(45));
        createButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                submit();
            }
        });
        body.addView(createButton, matchWrap());

        TextView back = button(T_BACK, TS_BTN, p.text, p.surface, p.surface2, p.line, R_BTN, 16, 10);
        back.setMinHeight(dp(45));
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (HOST != null) HOST.openLogin(AssistantSignupActivity.this, null, null);
            }
        });
        LinearLayout.LayoutParams backLp = matchWrap();
        backLp.topMargin = dp(MT_BACK);
        body.addView(back, backLp);

        return body;
    }

    /* =====================================================================
     * 7) THE PENDING BODY — «حسابك مستني موافقة الدكتور»
     * ===================================================================== */

    /**
     * The page's pending body, for reuse by the login screen too:
     * setContentView(AssistantSignupActivity.pendingScreen(this, name, onLogout)).
     */
    public static View pendingScreen(final Activity host, String assistantName, final Runnable onLogout) {
        final Palette p = Palette.of((host.getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES);
        final Ui ui = new Ui(host);

        FrameLayout root = new FrameLayout(host);
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setBackground(Ui.backdrop(host, p.bg, p.primaryWeak));

        ScrollView scroll = new ScrollView(host);
        scroll.setFillViewport(true);

        LinearLayout content = new LinearLayout(host);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(ui.dp(PAD_SCREEN), ui.dp(PAD_SCREEN), ui.dp(PAD_SCREEN), ui.dp(PAD_SCREEN));

        LinearLayout card = ui.card(p);
        card.addView(ui.brand(p, clinicName()));
        card.addView(pendingBody(host, p, ui, assistantName, onLogout));

        int screenW = host.getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(ui.dp(CARD_MAX_W), screenW - ui.dp(PAD_SCREEN * 2));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.CENTER_HORIZONTAL;
        content.addView(card, cardLp);
        content.addView(ui.foot(p, cardW), ui.footParams(cardW));

        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return root;
    }

    /** Swaps this screen to the pending body, exactly like the page swaps #lock-body. */
    public void showAccountCreated(String assistantName) {
        setBusy(false);
        setContentView(pendingScreen(this, assistantName, new Runnable() {
            @Override
            public void run() {
                if (HOST != null) HOST.logout(AssistantSignupActivity.this);
            }
        }));
    }

    private static View pendingBody(Activity host, Palette p, Ui ui, String assistantName,
                                    final Runnable onLogout) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(0, ui.dp(PENDING_PAD_V), 0, ui.dp(PENDING_PAD_V));

        TextView emoji = ui.text(T_HOURGLASS, TS_EMOJI, p.text, false);
        emoji.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams emojiLp = ui.matchWrap();
        emojiLp.bottomMargin = ui.dp(MB_EMOJI);
        box.addView(emoji, emojiLp);

        TextView title = ui.text(T_PENDING_TITLE, TS_H2, p.text, true);
        title.setGravity(Gravity.CENTER);
        title.setLineSpacing(0f, 1.3f);
        LinearLayout.LayoutParams titleLp = ui.matchWrap();
        titleLp.bottomMargin = ui.dp(MB_H2);
        box.addView(title, titleLp);

        TextView body = ui.text(T_PENDING_BODY_1 + (assistantName == null ? "" : assistantName)
                + T_PENDING_BODY_2, TS_SMALL, p.muted, false);
        body.setGravity(Gravity.CENTER);
        body.setLineSpacing(0f, LINE_HEIGHT);
        LinearLayout.LayoutParams bodyLp = ui.matchWrap();
        bodyLp.bottomMargin = ui.dp(MB_PENDING_P);
        box.addView(body, bodyLp);

        TextView logout = ui.button(T_LOGOUT, TS_SMALL, p.text, p.surface, p.surface2, p.line,
                R_BTN_SM, 11, 6);
        logout.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (onLogout != null) onLogout.run();
            }
        });
        LinearLayout.LayoutParams logoutLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        logoutLp.topMargin = ui.dp(MT_LOGOUT);
        logoutLp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(logout, logoutLp);
        return box;
    }

    /* =====================================================================
     * 8) PUBLIC API — call these when the REST call lands
     * ===================================================================== */

    public void setBusy(boolean busy) {
        this.busy = busy;
        if (createButton != null) {
            createButton.setEnabled(!busy);
            createButton.setAlpha(busy ? 0.5f : 1f);
        }
    }

    /**
     * Pass Firebase's code as it comes back: REST codes (EMAIL_EXISTS, WEAK_PASSWORD,
     * INVALID_EMAIL, TOO_MANY_ATTEMPTS_TRY_LATER, OPERATION_NOT_ALLOWED, …) or the
     * SDK-style auth/* codes — both map to the page's own sentences.
     * EMAIL_EXISTS takes the page's special route: toast + back to login, prefilled.
     */
    public void showError(String code, String rawMessage) {
        setBusy(false);
        if (AuthText.isEmailExists(code)) {
            emailAlreadyUsed();
            return;
        }
        showToast(AuthText.message(code, rawMessage));
    }

    /** The page's email-already-in-use branch: same toast, then login with the typed values. */
    public void emailAlreadyUsed() {
        setBusy(false);
        showToast(T_ALREADY);
        if (HOST != null) {
            HOST.openLogin(this,
                    emailInput == null ? null : emailInput.getText().toString().trim().toLowerCase(Locale.ROOT),
                    passInput == null ? null : passInput.getText().toString());
        }
    }

    public void showToast(String message) {
        if (toast == null || message == null) return;
        toast.setText(message);
        toast.setVisibility(View.VISIBLE);
        toast.setAlpha(0f);
        toast.animate().alpha(1f).setDuration(120).start();
        toast.removeCallbacks(hideToast);
        toast.postDelayed(hideToast, 2600); // app.js toast(): 2600 ms
    }

    /* =====================================================================
     * 9) BEHAVIOUR — the page's cloudSignup handler, step for step
     * ===================================================================== */

    private void submit() {
        if (busy) return;
        String name = nameInput.getText().toString().trim();
        String email = emailInput.getText().toString().trim().toLowerCase(Locale.ROOT);
        String pass = passInput.getText().toString();
        String pass2 = pass2Input.getText().toString();

        // The page marks all four `required`; the browser blocked empty submits,
        // so the page has no wording for them — the field just takes focus.
        if (name.length() == 0) {
            nameInput.requestFocus();
            return;
        }
        if (email.length() == 0) {
            emailInput.requestFocus();
            return;
        }
        if (pass.length() == 0) {
            passInput.requestFocus();
            return;
        }
        if (pass2.length() == 0) {
            pass2Input.requestFocus();
            return;
        }
        // cloudSignup: if (d.pass !== d.pass2) return toast('كلمتين السر مش زي بعض');
        if (!pass.equals(pass2)) {
            showToast(T_MISMATCH);
            return;
        }
        // <input minlength="6"> blocked this in the browser; the page's own sentence
        // for a short password is the weak-password one.
        if (pass.length() < 6) {
            showToast(AuthText.message("auth/weak-password", null));
            return;
        }
        setBusy(true);
        if (HOST == null) {
            setBusy(false);
            return;
        }
        HOST.signUp(this, name, email, pass);
    }

    /* =====================================================================
     * 10) CHROME — card, brand, foot, toast (same as the login screen)
     * ===================================================================== */

    private static String clinicName() {
        return CLINIC_NAME != null && CLINIC_NAME.length() > 0 ? CLINIC_NAME : DEFAULT_CLINIC;
    }

    private LinearLayout buildCard() {
        return new Ui(this).card(p);
    }

    private View buildBrand() {
        return new Ui(this).brand(p, clinicName());
    }

    private View buildFoot() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(CARD_MAX_W), screenW - dp(PAD_SCREEN * 2));
        return new Ui(this).foot(p, cardW);
    }

    private LinearLayout.LayoutParams cardParams() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(CARD_MAX_W), screenW - dp(PAD_SCREEN * 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        return lp;
    }

    private LinearLayout.LayoutParams footParams() {
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int cardW = Math.min(dp(CARD_MAX_W), screenW - dp(PAD_SCREEN * 2));
        return new Ui(this).footParams(cardW);
    }

    private TextView buildToast() {
        TextView t = new TextView(this);
        t.setTextSize(TS_TOAST);
        t.setTextColor(p.toastText);
        t.setTypeface(tf(false));
        t.setGravity(Gravity.CENTER);
        t.setTextDirection(View.TEXT_DIRECTION_RTL);
        t.setBackground(Ui.box(p.toastBg, Color.TRANSPARENT, R_PILL, this));
        t.setPadding(dp(18), dp(10), dp(18), dp(10));
        t.setVisibility(View.GONE);
        t.setElevation(dp(4));
        int screenW = getResources().getDisplayMetrics().widthPixels;
        t.setMaxWidth((int) (screenW * 0.9f));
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
     * 11) SMALL BUILDERS
     * ===================================================================== */

    private int dp(float v) {
        return Ui.dp(this, v);
    }

    private Typeface tf(boolean bold) {
        return U.cairo(this, bold);   // swap point: your font layer
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private TextView text(String s, float sizeSp, int color, boolean bold) {
        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(sizeSp);
        tv.setTextColor(color);
        tv.setTypeface(tf(bold));
        tv.setTextDirection(View.TEXT_DIRECTION_RTL);
        tv.setGravity(Gravity.START);
        tv.setIncludeFontPadding(true);
        return tv;
    }

    private TextView button(String s, float sizeSp, int textColor, int fill, int pressedFill,
                            int stroke, float radiusDp, int padH, int padV) {
        TextView b = text(s, sizeSp, textColor, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
        b.setBackground(Ui.buttonBox(fill, pressedFill, stroke, radiusDp, this));
        b.setClickable(true);
        b.setFocusable(true);
        return b;
    }

    /** .field — label .82rem/600 muted, 5 under it, 12 under the field. */
    private View field(String labelText, EditText control) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        TextView label = text(labelText, TS_LABEL, p.muted, true);
        LinearLayout.LayoutParams labelLp = matchWrap();
        labelLp.bottomMargin = dp(MB_LABEL);
        f.addView(label, labelLp);
        f.addView(control, matchWrap());
        LinearLayout.LayoutParams lp = matchWrap();
        lp.bottomMargin = dp(MB_FIELD);
        f.setLayoutParams(lp);
        return f;
    }

    /** .field input — bg surface-2, hairline, radius 11, padding 10/12, 15 px text. */
    private EditText input(int inputType) {
        EditText e = new EditText(this);
        e.setInputType(inputType);
        e.setTextSize(TS_INPUT);
        e.setTextColor(p.text);
        e.setTypeface(tf(false));
        e.setBackground(Ui.inputBox(p.surface2, p.line, p.surface, p.primary, R_INPUT, this));
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        e.setMinHeight(dp(46));
        e.setTextDirection(View.TEXT_DIRECTION_LTR); // Chrome renders email/password inputs LTR
        e.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        e.setSingleLine(true);
        e.setIncludeFontPadding(true);
        return e;
    }

    /* =====================================================================
     * 12) PALETTE — the page's tokens (light :root, dark [data-theme="dark"])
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
     * 13) SHARED CHROME BUILDER — used by this screen and by pendingScreen()
     * ===================================================================== */

    static final class Ui {
        private final Context c;

        Ui(Context c) {
            this.c = c;
        }

        static int dp(Context c, float v) {
            return Math.round(v * c.getResources().getDisplayMetrics().density);
        }

        int dp(float v) {
            return dp(c, v);
        }

        LinearLayout.LayoutParams matchWrap() {
            return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
        }

        LinearLayout card(Palette p) {
            LinearLayout card = new LinearLayout(c);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setBackground(box(p.surface, p.line, R_CARD, c));
            card.setPadding(dp(PAD_CARD_H), dp(PAD_CARD_V), dp(PAD_CARD_H), dp(PAD_CARD_V));
            card.setElevation(dp(3));
            return card;
        }

        View brand(Palette p, String name) {
            LinearLayout row = new LinearLayout(c);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);

            ImageView logo = new ImageView(c);
            Drawable tile = logo(c);
            if (tile != null) logo.setImageDrawable(tile);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LinearLayout.LayoutParams logoLp =
                    new LinearLayout.LayoutParams(dp(BRAND_LOGO), dp(BRAND_LOGO));
            logoLp.setMarginEnd(dp(GAP_BRAND));
            row.addView(logo, logoLp);

            LinearLayout titles = new LinearLayout(c);
            titles.setOrientation(LinearLayout.VERTICAL);

            TextView h1 = text(name, TS_BRAND, p.text, true);
            h1.setLineSpacing(0f, 1.3f);
            TextView sub = text(T_SUBTITLE, TS_SUB, p.muted, false);
            titles.addView(h1, matchWrap());
            titles.addView(sub, matchWrap());

            row.addView(titles, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            LinearLayout.LayoutParams lp = matchWrap();
            lp.bottomMargin = dp(MB_BRAND);
            row.setLayoutParams(lp);
            return row;
        }

        View foot(Palette p, int cardW) {
            TextView foot = text(T_FOOT, TS_FOOT, p.muted, false);
            foot.setGravity(Gravity.CENTER);
            foot.setLineSpacing(0f, LINE_HEIGHT);
            foot.setMaxWidth(dp(CARD_MAX_W));
            foot.setLayoutParams(footParams(cardW));
            return foot;
        }

        LinearLayout.LayoutParams footParams(int cardW) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    cardW, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.topMargin = dp(GAP_FOOT);
            lp.gravity = Gravity.CENTER_HORIZONTAL;
            return lp;
        }

        TextView text(String s, float sizeSp, int color, boolean bold) {
            TextView tv = new TextView(c);
            tv.setText(s);
            tv.setTextSize(sizeSp);
            tv.setTextColor(color);
            tv.setTypeface(U.cairo(c, bold));
            tv.setTextDirection(View.TEXT_DIRECTION_RTL);
            tv.setGravity(Gravity.START);
            tv.setIncludeFontPadding(true);
            return tv;
        }

        TextView button(String s, float sizeSp, int textColor, int fill, int pressedFill,
                        int stroke, float radiusDp, int padH, int padV) {
            TextView b = text(s, sizeSp, textColor, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(dp(padH), dp(padV), dp(padH), dp(padV));
            b.setBackground(buttonBox(fill, pressedFill, stroke, radiusDp, c));
            b.setClickable(true);
            b.setFocusable(true);
            return b;
        }

        static Drawable box(int fill, int stroke, float radiusDp, Context c) {
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.RECTANGLE);
            g.setColor(fill);
            g.setCornerRadius(radiusDp >= 999f
                    ? 999f * c.getResources().getDisplayMetrics().density : dp(c, radiusDp));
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
            return Color.argb(Color.alpha(color),
                    Math.min(255, Math.round(Color.red(color) * factor)),
                    Math.min(255, Math.round(Color.green(color) * factor)),
                    Math.min(255, Math.round(Color.blue(color) * factor)));
        }

        /** .lock background: radial-gradient(1000px 500px at 80% -10%, --primary-weak, transparent 60%), --bg */
        static Drawable backdrop(final Context c, final int bg, final int tint) {
            return new Drawable() {
                private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

                @Override
                public void draw(Canvas canvas) {
                    canvas.drawColor(bg);
                    float w = getBounds().width();
                    float h = getBounds().height();
                    if (w <= 0 || h <= 0) return;
                    RadialGradient gradient = new RadialGradient(0f, 0f,
                            Math.max(1f, dp(c, 500)),
                            new int[]{tint, tint & 0x00FFFFFF}, new float[]{0f, 0.6f},
                            Shader.TileMode.CLAMP);
                    Matrix m = new Matrix();
                    m.setScale(2f, 1f);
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

        /** logo-tile.png from assets, else a drawable named logo_tile, else nothing. */
        static Drawable logo(Context c) {
            try {
                return Drawable.createFromStream(c.getAssets().open("logo-tile.png"), "logo-tile");
            } catch (Exception ignored) {
                // fall through
            }
            int id = c.getResources().getIdentifier("logo_tile", "drawable", c.getPackageName());
            return id != 0 ? c.getResources().getDrawable(id, c.getTheme()) : null;
        }
    }

    /* =====================================================================
     * 14) ERRORS IN THE PAGE'S WORDING (app.js authErrorMsg), for both the
     *     Firebase REST codes and the SDK-style auth/* codes.
     * ===================================================================== */

    static final class AuthText {
        private AuthText() {
        }

        static boolean isEmailExists(String code) {
            return "EMAIL_EXISTS".equals(code) || "auth/email-already-in-use".equals(code);
        }

        static String message(String code, String raw) {
            String c = code == null ? "" : code;
            if (c.startsWith("auth/")) c = c.substring(5);
            if (c.equals("wrong-password") || c.equals("invalid-credential")
                    || c.equals("INVALID_PASSWORD") || c.equals("INVALID_LOGIN_CREDENTIALS")) {
                return "كلمة السر غلط";
            }
            if (c.equals("user-not-found") || c.equals("EMAIL_NOT_FOUND")) {
                return "الإيميل ده مش مسجل";
            }
            if (c.equals("email-already-in-use") || c.equals("EMAIL_EXISTS")) {
                return "الإيميل ده معمول له حساب بالفعل";
            }
            if (c.equals("invalid-email") || c.equals("INVALID_EMAIL")
                    || c.equals("MISSING_EMAIL")) {
                return "الإيميل مش صحيح";
            }
            if (c.equals("weak-password") || c.equals("WEAK_PASSWORD")) {
                return "كلمة السر ضعيفة (6 حروف على الأقل)";
            }
            if (c.equals("network-request-failed") || c.equals("NETWORK_ERROR")) {
                return "مفيش نت — جرب تاني";
            }
            if (c.equals("too-many-requests") || c.equals("TOO_MANY_ATTEMPTS_TRY_LATER")) {
                return "محاولات كتير — استنى شوية";
            }
            if (c.equals("unauthorized-domain")) {
                return "الدومين مش مصرح بيه في Firebase (Authorized domains)";
            }
            if (c.equals("configuration-not-found") || c.equals("operation-not-allowed")
                    || c.equals("OPERATION_NOT_ALLOWED")) {
                return "تسجيل الدخول بالإيميل لسه مش مفعّل في Firebase — لازم يتفعّل Email/Password من Authentication أولاً";
            }
            if (c.equals("internal-error") || c.equals("INTERNAL_ERROR")) {
                return "مشكلة في إعدادات Firebase — راجع خطوات الإعداد";
            }
            return raw != null && raw.length() > 0 ? raw : "حصل خطأ في تسجيل الدخول";
        }
    }
}
