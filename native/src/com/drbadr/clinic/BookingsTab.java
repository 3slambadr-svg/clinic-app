package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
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
    ListView lv;
    MapAdapter ad;
    final List<Map<String, Object>> shown = new ArrayList<>();
    String day = U.todayISO();

    // البحث: بيصفّي الحجوزات اللي في الذاكرة (كل الأيام) — مفيش أي قراءة زيادة من فايربيز
    EditText search;
    LinearLayout dayBar, resBar;
    TextView tvSearchCount;
    Button btnClearSearch;
    boolean searching;

    public BookingsTab(MainActivity host) {
        super(host);
        a = host;
    }

    /** بيتبني مرة واحدة، وبعد كده الشل بيرجع نفس الجذر */
    @Override
    public View build() {
        if (root != null) return root;

        FrameLayout frame = new FrameLayout(a);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        // التركيز الأول على الحاوية نفسها مش على مربع البحث — عشان الكيبورد ميفتحش لوحده
        // أول ما تاب الحجوزات يفتح (زي ما هو الحال في تاب المرضى)
        col.setFocusableInTouchMode(true);

        // ---------- مربع البحث (زي تاب المرضى: أيقونة + حقل + نص إرشادي كـTextView)
        // البحث بيدور في الحجوزات اللي في الذاكرة على كل الأيام — نفس منطق الويب
        FrameLayout searchBox = new FrameLayout(a);
        searchBox.setBackgroundResource(R.drawable.bg_search);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.setMargins(U.dp(a, 10), U.dp(a, 8), U.dp(a, 10), 0);
        col.addView(searchBox, slp);

        search = new EditText(a);
        search.setSingleLine(true);
        search.setTextSize(15);
        search.setBackground(null);
        search.setPadding(U.dp(a, 44), U.dp(a, 10), U.dp(a, 14), U.dp(a, 10));
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        searchBox.addView(search, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView hint = U.tv(a, "ابحث بالاسم أو رقم الموبايل — كل الأيام", 15, 0xFF5C6B77, false);
        FrameLayout.LayoutParams hlp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.gravity = Gravity.CENTER_VERTICAL | Gravity.START;
        hlp.setMarginStart(U.dp(a, 44));
        searchBox.addView(hint, hlp);

        ImageView mag = new ImageView(a);
        mag.setImageResource(R.drawable.ic_search);
        mag.setColorFilter(0xFF5C6B77);
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(U.dp(a, 18), U.dp(a, 18));
        mlp.gravity = Gravity.CENTER_VERTICAL | Gravity.END;
        mlp.setMarginEnd(U.dp(a, 14));
        searchBox.addView(mag, mlp);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void onTextChanged(CharSequence s, int a1, int b1, int c1) { }
            @Override public void afterTextChanged(Editable s) {
                hint.setVisibility(s.length() == 0 ? View.VISIBLE : View.GONE);
                update();
            }
        });
        // زرار «بحث» في الكيبورد بيقفل الكيبورد وبس — النتايج بتتحدث مع كل حرف
        search.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, android.view.KeyEvent ev) {
                hideKeyboard();
                search.clearFocus();
                return true;
            }
        });

        // ---------- شريط نتايج البحث (بيظهر مكان شريط اليوم وقت البحث بس)
        resBar = new LinearLayout(a);
        resBar.setOrientation(LinearLayout.HORIZONTAL);
        resBar.setGravity(Gravity.CENTER_VERTICAL);
        resBar.setPadding(U.dp(a, 12), U.dp(a, 6), U.dp(a, 12), U.dp(a, 2));
        resBar.setVisibility(View.GONE);

        tvSearchCount = U.tv(a, "", 13, 0xFF0F1B24, true);
        btnClearSearch = new Button(a);
        btnClearSearch.setText("مسح البحث");
        btnClearSearch.setTextSize(13);
        btnClearSearch.setBackgroundResource(R.drawable.bg_btn_ghost);
        btnClearSearch.setTextColor(0xFF0F1B24);
        btnClearSearch.setAllCaps(false);
        btnClearSearch.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                search.setText("");   // الـTextWatcher بينده update() ويرجّع شريط اليوم
                hideKeyboard();
                search.clearFocus();
            }
        });

        resBar.addView(tvSearchCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        resBar.addView(btnClearSearch, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(a, 40)));
        col.addView(resBar);

        // ---------- شريط اليوم
        dayBar = new LinearLayout(a);
        dayBar.setOrientation(LinearLayout.HORIZONTAL);
        dayBar.setGravity(Gravity.CENTER_VERTICAL);
        dayBar.setPadding(U.dp(a, 10), U.dp(a, 8), U.dp(a, 10), U.dp(a, 2));

        Button prev = navBtn("›");
        prev.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, -1); update(); }
        });
        Button next = navBtn("‹");
        next.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.addDays(day, 1); update(); }
        });
        tvDay = U.tv(a, "", 16, 0xFF0F1B24, true);
        tvDay.setGravity(Gravity.CENTER);
        tvDay.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { day = U.todayISO(); update(); }
        });

        dayBar.addView(prev, new LinearLayout.LayoutParams(U.dp(a, 44), U.dp(a, 44)));
        dayBar.addView(tvDay, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        dayBar.addView(next, new LinearLayout.LayoutParams(U.dp(a, 44), U.dp(a, 44)));
        col.addView(dayBar);

        // ---------- ملخص اليوم (من غير أي فلوس)
        tvSummary = U.tv(a, "", 12, 0xFF5C6B77, false);
        tvSummary.setPadding(U.dp(a, 16), 0, U.dp(a, 16), U.dp(a, 6));
        col.addView(tvSummary);

        // ---------- القايمة
        lv = new ListView(a);
        lv.setDivider(null);
        lv.setPadding(U.dp(a, 12), U.dp(a, 4), U.dp(a, 12), U.dp(a, 80));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(a, R.layout.item_booking, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) {
                bindRow(row, item);
            }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < shown.size()) actions(shown.get(pos));
            }
        });

        // ---------- «مفيش حجوزات»
        tvEmpty = U.tv(a, "مفيش حجوزات في اليوم ده", 13, 0xFF5C6B77, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setVisibility(View.GONE);

        // ---------- زر حجز جديد
        Button fab = new Button(a);
        fab.setText("+ حجز");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(0xFFFFFFFF);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Intent i = new Intent(a, BookingFormActivity.class);
                i.putExtra("date", day);
                a.startActivity(i);
            }
        });
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(a, 50));
        flp.gravity = Gravity.BOTTOM | Gravity.START;
        flp.setMargins(U.dp(a, 16), 0, U.dp(a, 16), U.dp(a, 16));

        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyLp.topMargin = U.dp(a, 120);

        frame.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(tvEmpty, emptyLp);
        frame.addView(fab, flp);
        root = frame;
        return root;
    }

    Button navBtn(String txt) {
        Button b = new Button(a);
        b.setText(txt);
        b.setTextSize(20);
        b.setBackgroundResource(R.drawable.bg_btn_ghost);
        b.setTextColor(0xFF0F1B24);
        b.setAllCaps(false);
        return b;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (tvDay == null) return;   // لسه ما اتبناش
        tvDay.setText(U.dayLabel(day) + " · " + U.dmy(day));

        String q = query();
        searching = !q.isEmpty();

        // وقت البحث: شريط اليوم وملخصه بيقفوا، ومكانهم بياخده شريط النتايج بالعدد + «مسح البحث»
        dayBar.setVisibility(searching ? View.GONE : View.VISIBLE);
        tvSummary.setVisibility(searching ? View.GONE : View.VISIBLE);
        resBar.setVisibility(searching ? View.VISIBLE : View.GONE);

        List<Map<String, Object>> list = searching ? searchAll(q) : Store.bookingsOn(day);
        shown.clear();
        shown.addAll(list);

        if (searching) {
            tvSearchCount.setText("نتايج البحث في كل الأيام (" + list.size() + ")");
            tvSummary.setText("");
            tvEmpty.setText("مفيش حجز بالاسم أو الرقم ده.");
        } else {
            int booked = 0, waiting = 0, done = 0, cancelled = 0;
            for (Map<String, Object> b : list) {
                String st = U.s(b, "status");
                if ("done".equals(st)) done++;
                else if ("cancelled".equals(st)) cancelled++;
                else if ("arrived".equals(st) || "inchair".equals(st)) waiting++;
                else booked++;
            }
            StringBuilder sb = new StringBuilder();
            sb.append(list.size()).append(" حجز");
            if (waiting > 0) sb.append(" · ").append(waiting).append(" مستني");
            if (booked > 0) sb.append(" · ").append(booked).append(" لسه جاي");
            if (done > 0) sb.append(" · ").append(done).append(" خلص");
            if (cancelled > 0) sb.append(" · ").append(cancelled).append(" ملغي");
            tvSummary.setText(list.isEmpty() ? "" : sb.toString());
            tvEmpty.setText("مفيش حجوزات في اليوم ده");
        }

        tvEmpty.setVisibility(list.isEmpty() ? View.VISIBLE : View.GONE);
        ad.notifyDataSetChanged();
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

            boolean hit = nm.toLowerCase(Locale.US).contains(q);
            if (!hit && phoneSearch) hit = digits(ph).contains(qd);
            if (hit) out.add(b);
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

        new AlertDialog.Builder(a)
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
        new AlertDialog.Builder(a)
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
            new AlertDialog.Builder(a)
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
            box.addView(U.tv(a, "• " + U.s(it, "name") + " — " + U.money(U.n(it, "price")), 13, 0xFF0F1B24, false));
        }
        double disc = U.n(b, "discount");
        if (disc > 0.001) box.addView(U.tv(a, "خصم " + U.money(disc), 12, 0xFF5C6B77, false));

        TextView tvTotal = U.tv(a, "الإجمالي بعد الخصم: " + U.money(price), 15, 0xFF0F1B24, true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.topMargin = U.dp(a, 10);
        box.addView(tvTotal, tlp);

        box.addView(U.tv(a, "المبلغ المدفوع", 12, 0xFF5C6B77, false));
        final EditText etPaid = new EditText(a);
        etPaid.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etPaid.setText(price > 0 ? String.valueOf((long) Math.round(price)) : "");
        etPaid.setBackgroundResource(R.drawable.bg_field);
        etPaid.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        etPaid.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        etPaid.setGravity(Gravity.CENTER);
        box.addView(etPaid);

        box.addView(U.tv(a, "طريقة الدفع", 12, 0xFF5C6B77, false));
        final Spinner sp = new Spinner(a);
        sp.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, METHODS));
        box.addView(sp);

        final AlertDialog d = new AlertDialog.Builder(a)
                .setTitle("خلص — " + U.s(b, "patientName"))
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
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
