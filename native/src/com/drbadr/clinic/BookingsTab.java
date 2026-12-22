package com.drbadr.clinic;

import android.app.Activity;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * تاب الحجوزات: حجوزات اليوم واحدة واحدة، مع الحضور (وصل)، دخول الكرسي، «خلص» بالحساب، والإلغاء.
 * وفيه بحث بالاسم أو رقم الموبايل على كل الأيام (زي الويب): بيصفّي اللي في الذاكرة،
 * مفيش أي قراءة زيادة من فايربيز، ولما يبقى فيه بحث شريط اليوم بيقف ومكانه بياخده عدد النتايج + «مسح البحث».
 * نفس منطق تطبيق الويب ونفس شكل مستندات bookings / visits / payments.
 * الفلوس كلها ورا Store.can("accounts") — المساعد بيشوف الأسماء والمواعيد بس.
 */
public class BookingsTab extends Tab {

    static final String[] METHODS = {"كاش", "إنستاباي", "فودافون كاش", "تحويل بنكي"};

    private final Activity a;
    public View root;

    TextView tvDay, tvSummary, tvEmpty;
    TextView tvLongDate;
    LinearLayout pills;
    LinearLayout listBox;
    final List<Map<String, Object>> shown = new ArrayList<>();
    String day = U.todayISO();

    // البحث: بيصفّي الحجوزات اللي في الذاكرة (كل الأيام) — مفيش أي قراءة زيادة من فايربيز
    EditText search;
    LinearLayout dayBar, resBar;
    TextView tvSearchCount;
    TextView btnClearSearch;
    boolean searching;

    public BookingsTab(MainActivity host) {
        super(host);
        a = host;
    }

    /** بيتبني مرة واحدة، وبعد كده الشل بيرجع نفس الجذر */
    @Override
    public View build() {
        if (root != null) return root;

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackgroundColor(Skin.BG);
        // التركيز على الحاوية نفسها مش على مربع البحث — عشان الكيبورد ميفتحش لوحده
        col.setFocusableInTouchMode(true);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        int pad = U.dp(a, Skin.PAGE_PAD);

        // ---------- عنوان الصفحة: «الحجوزات» + «+ حجز جديد» (نفس ترتيب الويب)
        LinearLayout head = Skin.row(a);
        head.setPadding(pad, U.dp(a, 14), pad, 0);
        head.addView(Skin.pageTitle(a, "الحجوزات"));
        head.addView(Skin.spacer(a));
        TextView newBtn = Skin.button(a, "+ حجز جديد", Skin.BTN_PRIMARY);
        newBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                if (!Store.can("book")) { U.toast(a, "مش ضمن صلاحياتك — الحجز صلاحية المدير"); return; }
                Intent i = new Intent(a, BookingFormActivity.class);
                i.putExtra("date", day);
                a.startActivity(i);
            }
        });
        head.addView(newBtn);
        col.addView(head);

        // ---------- الكارت الأول: اليوم + البحث + عدادات الحالة
        LinearLayout card1 = Skin.card(a);
        LinearLayout.LayoutParams c1 = Skin.cardLp(a);
        c1.setMargins(pad, c1.topMargin, pad, 0);
        col.addView(card1, c1);

        // صف اليوم: «اليوم السابق» + التاريخ + «اليوم التالي»
        dayBar = Skin.row(a);
        TextView prev = Skin.smallButton(a, "‹ اليوم السابق", Skin.BTN_GHOST);
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, -1); update(); }
        });
        TextView next = Skin.smallButton(a, "اليوم التالي ›", Skin.BTN_GHOST);
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, 1); update(); }
        });
        tvDay = Skin.smallButton(a, "", Skin.BTN_GHOST);
        tvDay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.todayISO(); update(); }
        });
        LinearLayout.LayoutParams dayLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        dayLp.setMargins(U.dp(a, 6), 0, U.dp(a, 6), 0);
        dayBar.addView(prev);
        dayBar.addView(tvDay, dayLp);
        dayBar.addView(next);
        card1.addView(dayBar);

        // «النهاردة» + التاريخ الطويل
        LinearLayout dayRow2 = Skin.row(a);
        LinearLayout.LayoutParams d2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        d2.topMargin = U.dp(a, 8);
        TextView todayBtn = Skin.smallButton(a, "النهاردة", Skin.BTN_SOFT);
        todayBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.todayISO(); update(); }
        });
        dayRow2.addView(todayBtn);
        dayRow2.addView(Skin.spacer(a));
        tvLongDate = Skin.text(a, "", 12, Skin.MUTED, false);
        dayRow2.addView(tvLongDate);
        card1.addView(dayRow2, d2);

        // حقل البحث: تسمية فوقه زي الويب
        LinearLayout searchWrap = new LinearLayout(a);
        searchWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams sw = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sw.topMargin = U.dp(a, 12);
        searchWrap.addView(Skin.fieldLabel(a, "بحث بالاسم أو رقم الموبايل"));
        search = Skin.input(a, "اسم المريض أو رقم الموبايل");
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void onTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(Editable s) { update(); }
        });
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent ev) {
                hideKeyboard();
                search.clearFocus();
                return true;
            }
        });
        searchWrap.addView(search, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, U.dp(a, 44)));
        card1.addView(searchWrap, sw);

        // شريط نتايج البحث: شارة العدد + «مسح البحث»
        resBar = Skin.row(a);
        resBar.setVisibility(View.GONE);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(a, 10);
        tvSearchCount = Skin.pill(a, "", Skin.PILL_INFO);
        btnClearSearch = Skin.smallButton(a, "مسح البحث", Skin.BTN_GHOST);
        btnClearSearch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                search.setText("");
                hideKeyboard();
                search.clearFocus();
            }
        });
        resBar.addView(tvSearchCount);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMarginStart(U.dp(a, 8));
        resBar.addView(btnClearSearch, clp);
        card1.addView(resBar, rlp);

        // عدادات الحالة: محجوز / في الانتظار / خلص / لم يحضر / ملغي
        pills = Skin.row(a);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = U.dp(a, 10);
        card1.addView(pills, plp);

        // ---------- الكارت الثاني: القايمة
        LinearLayout card2 = Skin.card(a);
        LinearLayout.LayoutParams c2 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        c2.setMargins(pad, U.dp(a, 14), pad, U.dp(a, 14));
        col.addView(card2, c2);

        tvEmpty = Skin.text(a, "مفيش حجوزات في اليوم ده", 13, Skin.MUTED, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setPadding(0, U.dp(a, 24), 0, U.dp(a, 24));
        tvEmpty.setVisibility(View.GONE);
        card2.addView(tvEmpty);

        // القايمة جوه الكارت: صفوف بتتضاف واحدة واحدة، فالكارت بيكبر معاها والشاشة هي اللي بتتحرك
        listBox = new LinearLayout(a);
        listBox.setOrientation(LinearLayout.VERTICAL);
        card2.addView(listBox, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // الشاشة كلها بتتحرك (زي صفحة الويب) — مفيش قايمة بتتحرك لوحدها
        android.widget.ScrollView sv = new android.widget.ScrollView(a);
        sv.setFillViewport(true);
        sv.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root = sv;
        return root;
    }

    void addPill(String label, int style) {
        TextView p = Skin.pill(a, label, style);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(U.dp(a, 6));
        pills.addView(p, lp);
    }

    Button navBtn(String txt) {
        Button b = new Button(a);
        b.setText(txt);
        b.setTextSize(20);
        b.setBackgroundResource(R.drawable.bg_btn_ghost);
        b.setTextColor(Skin.TEXT);
        b.setAllCaps(false);
        return b;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (tvDay == null) return;   // لسه ما اتبناش
        tvDay.setText(U.dmy(day));
        tvLongDate.setText(U.dayLabel(day) + " · " + U.dmy(day));

        String q = query();
        searching = !q.isEmpty();

        // وقت البحث: شريط اليوم والعدادات بيقفوا، ومكانهم بياخده شريط النتايج بالعدد + «مسح البحث»
        dayBar.setVisibility(searching ? View.GONE : View.VISIBLE);
        pills.setVisibility(searching ? View.GONE : View.VISIBLE);
        resBar.setVisibility(searching ? View.VISIBLE : View.GONE);

        List<Map<String, Object>> list = searching ? searchAll(q) : Store.bookingsOn(day);
        shown.clear();
        shown.addAll(list);

        if (searching) {
            tvSearchCount.setText("نتايج البحث في كل الأيام (" + list.size() + ")");
            tvEmpty.setText("مفيش حجز بالاسم أو الرقم ده.");
        } else {
            int booked = 0, waiting = 0, done = 0, cancelled = 0, noShow = 0;
            for (Map<String, Object> b : list) {
                String st = U.s(b, "status");
                if ("cancelled".equals(st) && "noshow".equals(U.s(b, "cancelKind"))) noShow++;
                else if ("done".equals(st)) done++;
                else if ("cancelled".equals(st)) cancelled++;
                else if ("arrived".equals(st) || "inchair".equals(st)) waiting++;
                else booked++;
            }
            // نفس شارات الويب: محجوز / في الانتظار / خلص / لم يحضر / ملغي
            pills.removeAllViews();
            addPill(booked + " محجوز", Skin.PILL_INFO);
            addPill(waiting + " في الانتظار", Skin.PILL_WARN);
            addPill(done + " خلص", Skin.PILL_OK);
            if (noShow > 0) addPill(noShow + " لم يحضر", Skin.PILL_DANGER);
            if (cancelled > 0) addPill(cancelled + " ملغي", Skin.PILL_DANGER);
            tvEmpty.setText("مفيش حجوزات في اليوم ده");
        }

        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);

        // الصفوف بتتبني من الأول كل مرة (العدد صغير — يوم واحد)
        if (listBox != null) {
            listBox.removeAllViews();
            for (int i = 0; i < shown.size(); i++) {
                final Map<String, Object> b = shown.get(i);
                View row = a.getLayoutInflater().inflate(R.layout.item_booking, listBox, false);
                bindRow(row, b);
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { actions(b); }
                });
                listBox.addView(row);
            }
        }
    }

    // ------------------------------------------------------------ البحث

    void hideKeyboard() {
        if (search == null) return;
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) a.getSystemService(Activity.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    String query() {
        if (search == null) return "";
        CharSequence cs = search.getText();
        return cs == null ? "" : cs.toString().trim();
    }

    /** أرقام عربية/فارسية → لاتينية، وبعدها الأرقام بس — عشان البحث بالموبايل يشتغل بأي كتابة */
    static String digits(String s) {
        StringBuilder sb = new StringBuilder();
        if (s == null) return "";
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '٠' && c <= '٩') c = (char) ('0' + (c - '٠'));
            else if (c >= '۰' && c <= '۹') c = (char) ('0' + (c - '۰'));
            if (c >= '0' && c <= '9') sb.append(c);
        }
        return sb.toString();
    }

    /**
     * نفس بحث الويب بالحرف: بالاسم أو رقم الموبايل، على كل الأيام (مش اليوم المعروض بس).
     * بيصفّي اللي في ذاكرة Store — مفيش أي قراءة زيادة من فايربيز.
     * الترتيب وقت البحث: الأحدث تاريخ أول، وبعدين بالوقت.
     */
    List<Map<String, Object>> searchAll(String raw) {
        String q = raw.toLowerCase(Locale.US);
        String qd = digits(q);
        boolean phoneSearch = qd.length() >= 3;

        Map<String, String[]> byId = new HashMap<>();
        for (Map<String, Object> p : Store.get("patients")) {
            byId.put(U.s(p, "id"), new String[]{U.s(p, "name"), U.s(p, "phone")});
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> b : Store.get("bookings")) {
            String[] p = byId.get(U.s(b, "patientId"));
            String nm = U.s(b, "patientName");
            if (nm.isEmpty() && p != null) nm = p[0];
            String ph = p == null ? "" : p[1];
            if (ph.isEmpty()) ph = U.s(b, "phone");

            // نفس قاعدة البحث المشتركة: بتربط «احمد» بـ«أحمد» وبتوحّد أرقام الموبايل
            if (Search.matches(raw, nm, ph)) out.add(b);
        }

        Collections.sort(out, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int d = U.s(b, "date").compareTo(U.s(a, "date"));
                if (d != 0) return d;
                return U.s(a, "time").compareTo(U.s(b, "time"));
            }
        });
        return out;
    }

    void bindRow(View row, Map<String, Object> b) {
        String st = U.s(b, "status");
        ((TextView) row.findViewById(R.id.tvTime)).setText(U.time12(U.s(b, "time")));
        TextView tvSt = row.findViewById(R.id.tvStatus);
        tvSt.setText(Store.statusLabel(st));
        tvSt.setTextColor(Store.statusColor(st));
        // الحالة في شارة مدورة زي الويب (.pill)
        int pillBg = Skin.SURFACE2;
        if ("arrived".equals(st) || "inchair".equals(st)) pillBg = Skin.WARN_WEAK;
        else if ("done".equals(st)) pillBg = Skin.OK_WEAK;
        else if ("cancelled".equals(st)) pillBg = Skin.DANGER_WEAK;
        else pillBg = Skin.PRIMARY_WEAK;
        tvSt.setBackground(Skin.pillBg(a, pillBg));
        tvSt.setPadding(U.dp(a, 9), U.dp(a, 2), U.dp(a, 9), U.dp(a, 2));
        tvSt.setIncludeFontPadding(true);
        TextView tvName = row.findViewById(R.id.tvName);

        String svc = U.s(b, "serviceName");
        String notes = U.s(b, "notes");
        String svcTxt = svc.isEmpty() ? notes : (notes.isEmpty() ? svc : svc + " · " + notes);

        TextView tvMeta = row.findViewById(R.id.tvMeta);
        StringBuilder meta = new StringBuilder();
        // في نتايج البحث الصف بيورّي التاريخ والموبايل — عشان تعرف الحجز من أنهي يوم
        if (searching) {
            meta.append(U.dmy(U.s(b, "date")));
            String ph = U.s(b, "phone");
            if (ph.isEmpty()) {
                Map<String, Object> pp = Store.patient(U.s(b, "patientId"));
                if (pp != null) ph = U.s(pp, "phone");
            }
            if (!ph.isEmpty()) meta.append(" · ").append(ph);
        }
        int n = itemsOf(b).size();
        if (n > 1) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append(n).append(" خدمات");
        }
        if (Store.can("accounts") && U.n(b, "discount") > 0.001) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("خصم ").append(U.num0(U.n(b, "discount")));
        }
        if ("cancelled".equals(st) && "noshow".equals(U.s(b, "cancelKind"))) {
            if (meta.length() > 0) meta.append(" · ");
            meta.append("لم يحضر");
        }
        // الاسم في سطر، والخدمة والتفاصيل في سطر أصغر تحته — نفس الـTextView
        U.twoLine(tvName, U.s(b, "patientName"), meta.length() == 0 ? svcTxt : svcTxt + " · " + meta);

        TextView price = row.findViewById(R.id.tvPrice);
        if (Store.can("accounts")) {
            price.setVisibility(View.VISIBLE);
            price.setText(U.money(U.n(b, "price")));
        } else {
            price.setVisibility(View.GONE);
        }

        boolean dim = "done".equals(st) || "cancelled".equals(st);
        row.setAlpha(dim ? 0.55f : 1f);
    }

    static List<Object> itemsOf(Map<String, Object> b) {
        List<Object> out = new ArrayList<>();
        Object it = b == null ? null : b.get("items");
        if (it instanceof List) {
            for (Object x : (List<?>) it) out.add(x);
        }
        return out;
    }

    // ------------------------------------------------------------ إجراءات الحجز

    void actions(final Map<String, Object> b) {
        final String id = U.s(b, "id");
        final String st = U.s(b, "status");
        final boolean open = !"done".equals(st) && !"cancelled".equals(st);

        List<String> opts = new ArrayList<>();
        if ("booked".equals(st)) opts.add("وصل (تسجيل حضور)");
        if ("arrived".equals(st)) opts.add("دخل الكرسي");
        if (open) opts.add("خلص" + (Store.can("accounts") ? " وحساب" : ""));
        opts.add("تعديل الحجز");
        opts.add("فتح ملف المريض");
        if (open) opts.add("إلغاء الحجز");

        new Sheet.Builder(a)
                .setTitle(U.s(b, "patientName") + " · " + U.time12(U.s(b, "time")))
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String choice = opts.get(which);
                        if (choice.startsWith("وصل")) {
                            Map<String, Object> p = new LinkedHashMap<>();
                            p.put("status", "arrived");
                            p.put("arrivedAt", U.isoNow());
                            patch(id, p, "اتسجل حضوره");
                        } else if (choice.startsWith("دخل الكرسي")) {
                            Map<String, Object> p = new LinkedHashMap<>();
                            p.put("status", "inchair");
                            patch(id, p, "دخل الكرسي");
                        } else if (choice.startsWith("خلص")) {
                            checkout(b);
                        } else if (choice.startsWith("تعديل")) {
                            Intent i = new Intent(a, BookingFormActivity.class);
                            i.putExtra("bookingId", id);
                            a.startActivity(i);
                        } else if (choice.startsWith("فتح ملف")) {
                            PatientActivity.open(a, U.s(b, "patientId"));
                        } else if (choice.startsWith("إلغاء")) {
                            cancel(b);
                        }
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    void patch(String id, Map<String, Object> data, final String okMsg) {
        Store.patch("bookings", id, data, new Store.After() {
            @Override public void done(boolean success, String error) {
                if (!success) { U.toast(a, "متحفظش: " + error); return; }
                if (okMsg != null) U.toast(a, okMsg);
                update();
            }
        });
    }

    /** إلغاء: «لم يحضر» أو «ملغي» — الحجز بيفضل في سجل اليوم زي الويب */
    void cancel(final Map<String, Object> b) {
        new Sheet.Builder(a)
                .setTitle("إلغاء الحجز")
                .setMessage("الحجز هيفضل في سجل اليوم، بس هيخرج من طابور النهاردة.")
                .setPositiveButton("لم يحضر", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("status", "cancelled");
                        p.put("cancelKind", "noshow");
                        p.put("cancelledAt", U.isoNow());
                        p.put("cancelledBy", Store.myName());
                        patch(U.s(b, "id"), p, "اتسجل «لم يحضر»");
                    }
                })
                .setNeutralButton("ملغي", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("status", "cancelled");
                        p.put("cancelKind", "cancelled");
                        p.put("cancelledAt", U.isoNow());
                        p.put("cancelledBy", Store.myName());
                        patch(U.s(b, "id"), p, "الحجز اتلغى");
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    // ------------------------------------------------------------ «خلص» والحساب

    void checkout(final Map<String, Object> b) {
        final String pid = U.s(b, "patientId");
        final double price = U.round2(U.n(b, "price"));

        // مساعد: مفيش أي فلوس على الشاشة — الزيارة بتتسجل والحساب عند المدير
        if (!Store.can("accounts")) {
            new Sheet.Builder(a)
                    .setTitle("خلص الحجز")
                    .setMessage("هيتسجل زيارة بالخدمات. الفلوس والحساب عند المدير.")
                    .setPositiveButton("خلص", new DialogInterface.OnClickListener() {
                        @Override public void onClick(DialogInterface d, int w) {
                            saveVisit(b, 0, 0, "كاش", true);
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
            return;
        }

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 10), U.dp(a, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        List<Object> items = itemsOf(b);
        for (Object o : items) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked") Map<String, Object> it = (Map<String, Object>) o;
            box.addView(U.tv(a, "• " + U.s(it, "name") + " — " + U.money(U.n(it, "price")), 13, Skin.TEXT, false));
        }
        double disc = U.n(b, "discount");
        if (disc > 0.001) box.addView(U.tv(a, "خصم " + U.money(disc), 12, Skin.MUTED, false));

        TextView tvTotal = U.tv(a, "الإجمالي بعد الخصم: " + U.money(price), 15, Skin.TEXT, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = U.dp(a, 10);
        box.addView(tvTotal, tlp);

        box.addView(U.tv(a, "المبلغ المدفوع", 12, Skin.MUTED, false));
        final EditText etPaid = new EditText(a);
        etPaid.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etPaid.setText(price > 0 ? String.valueOf((long) Math.round(price)) : "");
        etPaid.setBackgroundResource(R.drawable.bg_field);
        etPaid.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        etPaid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        etPaid.setGravity(Gravity.CENTER);
        box.addView(etPaid);

        box.addView(U.tv(a, "طريقة الدفع", 12, Skin.MUTED, false));
        final Spinner sp = new Spinner(a);
        sp.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, METHODS));
        box.addView(sp);

        final Sheet d = new Sheet.Builder(a)
                .setTitle("خلص — " + U.s(b, "patientName"))
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View x) {
                        double paid = U.round2(U.num(etPaid.getText().toString()));
                        if (paid < 0) paid = 0;
                        // زي الويب: دفع أكتر من السعر مرفوض لو مفيش عليه فلوس قديمة
                        if (price > 0 && paid > price && Store.balance(pid) <= 0.001) {
                            U.toast(a, "المبلغ أكبر من السعر — راجع الرقم");
                            return;
                        }
                        String method = sp.getSelectedItem() == null ? "كاش" : sp.getSelectedItem().toString();
                        d.dismiss();
                        saveVisit(b, price, paid, method, false);
                    }
                });
            }
        });
        d.show();
    }

    /** بيعمل زيارة بالمبلغ، يقفل الحجز، ويسجل الدفعة لو فيه — نفس منطق الويب */
    void saveVisit(final Map<String, Object> b, final double price, final double paid,
                   final String method, final boolean hideMoney) {
        final String pid = U.s(b, "patientId");
        final String visitId = U.newId("v");

        Map<String, Object> visit = new LinkedHashMap<>();
        visit.put("patientId", pid);
        visit.put("date", U.s(b, "date"));
        visit.put("items", itemsForVisit(b, hideMoney));
        visit.put("discount", hideMoney ? 0d : U.round2(Math.min(U.n(b, "discount"), price)));
        visit.put("serviceId", U.s(b, "serviceId"));
        visit.put("serviceName", U.s(b, "serviceName"));
        visit.put("price", price);
        visit.put("notes", U.s(b, "notes"));
        visit.put("bookingId", U.s(b, "id"));
        visit.put("createdAt", U.isoNow());

        Store.create("visits", visitId, visit, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(a, "الزيارة متسجلتش: " + error); return; }
                Map<String, Object> bp = new LinkedHashMap<>();
                bp.put("status", "done");
                bp.put("doneAt", U.isoNow());
                Store.patch("bookings", U.s(b, "id"), bp, null);
                update();
                if (paid > 0 && !hideMoney) {
                    Map<String, Object> pay = new LinkedHashMap<>();
                    pay.put("patientId", pid);
                    pay.put("amount", paid);
                    pay.put("date", U.s(b, "date"));
                    pay.put("method", method);
                    pay.put("note", "حساب الحجز");
                    pay.put("visitId", visitId);
                    pay.put("by", Store.myName());
                    pay.put("createdAt", U.isoNow());
                    Store.create("payments", U.newId("pay"), pay, new Store.After() {
                        @Override public void done(boolean ok2, String error2) {
                            U.toast(a, ok2 ? "الحجز خلص والفلوس اتسجلت" : "الزيارة اتسجلت بس الدفعة فشلت: " + error2);
                            update();
                        }
                    });
                } else {
                    U.toast(a, hideMoney ? "الحجز خلص — الحساب عند المدير" : "الحجز خلص — اتسجل زيارة");
                }
            }
        });
    }

    /** سطور الزيارة: نفس خدمات الحجز. للمساعد من غير أي أسعار */
    List<Object> itemsForVisit(Map<String, Object> b, boolean hideMoney) {
        List<Object> out = new ArrayList<>();
        for (Object o : itemsOf(b)) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked") Map<String, Object> it = (Map<String, Object>) o;
            Map<String, Object> copy = new LinkedHashMap<>();
            copy.put("serviceId", U.s(it, "serviceId"));
            copy.put("name", U.s(it, "name"));
            copy.put("price", hideMoney ? 0d : U.round2(U.n(it, "price")));
            out.add(copy);
        }
        return out;
    }
}
