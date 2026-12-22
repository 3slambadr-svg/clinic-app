package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.DialogInterface;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * شاشة «المتابعة والمستلزمات»:
 *  - المتابعة: المرضى اللي عليهم الدور، بلافتة النهاردة / بكرا / بعد يومين / بعد N أيام / متأخر،
 *    ودوسة على المريض تفتح: حضر (يدخل الطابور) / لم يحضر / رجّعه النهاردة / تعديل الميعاد
 *    (أزرار المدة: كل يوم · يومين · أسبوع · 15 يوم · شهر) / تذكير واتساب / فتح الملف / إلغاء المتابعة.
 *  - المستلزمات: النواقص لكل استور + حساب الاستور + إرسال الطلب على واتساب + تعليم اللي وصل.
 *
 * نفس منطق تطبيق الويب بالحرف (followups / bookings / stores / supplies)، ومفيش سحب دوري:
 * المتابعات من ذاكرة Store، والمستلزمات بتتحمل مرة واحدة أول ما القسم يتفتح (Sup).
 */
public class FollowupsTab extends Tab {

    /** مدد التكرار اللي الدكتور طلبها: كل يوم / يومين / أسبوع / 15 يوم / شهر */
    static final int[] EVERY_OPTS = {1, 2, 7, 15, 30};
    static final int EVERY_DEFAULT = 2;

    static final int MODE_FOLLOW = 0, MODE_SUPPLIES = 1;

    private final Activity a;

    View root;
    FrameLayout body;
    Button segFollow, segSup;
    View fuFrame;
    SuppliesView supView;

    ListView lv;
    MapAdapter ad;
    TextView tvSummary, tvEmpty;
    final List<Map<String, Object>> shown = new ArrayList<>();

    int mode = MODE_FOLLOW;

    public FollowupsTab(MainActivity host) {
        super(host);
        a = host;
    }

    // ------------------------------------------------------------ البناء

    @Override
    public View build() {
        if (root != null) return root;

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);

        // ---------- مفتاح القسمين: المتابعة / المستلزمات
        LinearLayout seg = new LinearLayout(a);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 4));

        segFollow = segBtn("المتابعة");
        segSup = segBtn("المستلزمات");
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, U.dp(a, 42), 1);
        slp.setMarginEnd(U.dp(a, 6));
        seg.addView(segFollow, slp);
        seg.addView(segSup, new LinearLayout.LayoutParams(0, U.dp(a, 42), 1));

        segFollow.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(MODE_FOLLOW); }
        });
        segSup.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setMode(MODE_SUPPLIES); }
        });
        col.addView(seg);

        body = new FrameLayout(a);
        col.addView(body, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        fuFrame = buildFollowups();

        root = col;
        paintSeg();
        setMode(MODE_FOLLOW);
        return root;
    }

    Button segBtn(String txt) {
        Button b = new Button(a);
        b.setText(txt);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackgroundResource(R.drawable.bg_btn_soft);
        b.setTextColor(Skin.PRIMARY_DARK);
        return b;
    }

    void paintSeg() {
        boolean f = mode == MODE_FOLLOW;
        segFollow.setBackgroundResource(f ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
        segFollow.setTextColor(f ? Skin.SURFACE : Skin.PRIMARY_DARK);
        segSup.setBackgroundResource(f ? R.drawable.bg_btn_soft : R.drawable.bg_btn_primary);
        segSup.setTextColor(f ? Skin.PRIMARY_DARK : Skin.SURFACE);
    }

    void setMode(int m) {
        mode = m;
        if (body == null) return;
        body.removeAllViews();
        paintSeg();
        if (m == MODE_FOLLOW) {
            body.addView(fuFrame, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            update();
        } else {
            if (supView == null) {
                supView = new SuppliesView(host);
                supView.build();
            }
            body.addView(supView.build(), new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            supView.update();
            // تحميل مرة واحدة عند أول فتح للقسم — مفيش سحب دوري
            Sup.load(new Runnable() {
                @Override public void run() {
                    if (supView != null) supView.update();
                }
            });
        }
    }

    // ------------------------------------------------------------ قسم المتابعة

    View buildFollowups() {
        FrameLayout frame = new FrameLayout(a);

        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);

        tvSummary = U.tv(a, "", 12, Skin.MUTED, false);
        tvSummary.setPadding(U.dp(a, 16), U.dp(a, 2), U.dp(a, 16), U.dp(a, 6));
        col.addView(tvSummary);

        lv = new ListView(a);
        lv.setDivider(null);
        lv.setPadding(U.dp(a, 12), U.dp(a, 4), U.dp(a, 12), U.dp(a, 80));
        lv.setClipToPadding(false);
        col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        ad = new MapAdapter(a, R.layout.item_followup, shown, new MapAdapter.Binder() {
            @Override public void bind(View row, Map<String, Object> item) { bindRow(row, item); }
        });
        lv.setAdapter(ad);
        lv.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long id) {
                if (pos >= 0 && pos < shown.size()) actions(shown.get(pos));
            }
        });

        tvEmpty = U.tv(a, "مفيش متابعات مسجلة", 13, Skin.MUTED, false);
        tvEmpty.setGravity(Gravity.CENTER);
        tvEmpty.setVisibility(View.GONE);

        Button fab = new Button(a);
        fab.setText("+ متابعة");
        fab.setBackgroundResource(R.drawable.bg_btn_primary);
        fab.setTextColor(Skin.SURFACE);
        fab.setTypeface(Typeface.DEFAULT_BOLD);
        fab.setAllCaps(false);
        fab.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dlg.pickPatient(a, new Dlg.Picked() {
                    @Override public void onPick(String patientId) { followupDialog(patientId, null); }
                });
            }
        });

        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(a, 50));
        flp.gravity = Gravity.BOTTOM | Gravity.START;
        flp.setMargins(U.dp(a, 16), 0, U.dp(a, 16), U.dp(a, 16));

        FrameLayout.LayoutParams emptyLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        emptyLp.topMargin = U.dp(a, 120);

        frame.addView(col, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        frame.addView(tvEmpty, emptyLp);
        frame.addView(fab, flp);
        return frame;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (root == null) return;
        if (mode == MODE_SUPPLIES) {
            if (supView != null) supView.update();
            return;
        }
        if (tvSummary == null) return;

        List<Map<String, Object>> open = new ArrayList<>();
        for (Map<String, Object> f : Store.get("followups")) {
            if (U.b(f, "done") || U.b(f, "cancelled")) continue;
            if (U.s(f, "date").length() < 10) continue;
            open.add(f);
        }
        Collections.sort(open, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> x, Map<String, Object> y) {
                int d = U.s(x, "date").compareTo(U.s(y, "date"));
                if (d != 0) return d;
                return Store.patientName(U.s(x, "patientId")).compareTo(Store.patientName(U.s(y, "patientId")));
            }
        });

        shown.clear();
        shown.addAll(open);

        String today = U.todayISO();
        int due = 0, late = 0;
        for (Map<String, Object> f : open) {
            String d = U.s(f, "date");
            if (d.equals(today)) due++;
            else if (d.compareTo(today) < 0) late++;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(open.size()).append(" متابعة مفتوحة");
        if (due > 0) sb.append(" · ").append(due).append(" النهاردة");
        if (late > 0) sb.append(" · ").append(late).append(" متأخرة");
        tvSummary.setText(open.isEmpty() ? "" : sb.toString());

        tvEmpty.setVisibility(open.isEmpty() ? View.VISIBLE : View.GONE);
        ad.notifyDataSetChanged();
    }

    void bindRow(View row, Map<String, Object> f) {
        String date = U.s(f, "date");
        TextView tvDue = row.findViewById(R.id.tvDue);
        tvDue.setText(dueLabel(date));
        tvDue.setTextColor(date.compareTo(U.todayISO()) < 0 ? Skin.DANGER : Skin.PRIMARY_DARK);
        ((TextView) row.findViewById(R.id.tvDate)).setText(U.dmy(date));

        String pid = U.s(f, "patientId");
        StringBuilder sub = new StringBuilder(everyLabel(everyOf(f)));
        String note = U.s(f, "note");
        if (!note.isEmpty()) sub.append(" · ").append(note);
        int miss = (int) U.n(f, "missedCount");
        if (miss > 0) sub.append(" · غاب ").append(miss).append(" مرة");
        U.twoLine((TextView) row.findViewById(R.id.tvName), Store.patientName(pid), sub.toString());

        TextView tvMoney = row.findViewById(R.id.tvMoney);
        if (Store.can("accounts")) {
            double bal = Store.balance(pid);
            if (bal > 0.001) {
                tvMoney.setVisibility(View.VISIBLE);
                tvMoney.setText(U.money(bal));
                tvMoney.setTextColor(Skin.DANGER);
            } else if (bal < -0.001) {
                tvMoney.setVisibility(View.VISIBLE);
                tvMoney.setText(U.money(-bal));
                tvMoney.setTextColor(Skin.OK);
            } else {
                tvMoney.setVisibility(View.GONE);
            }
        } else {
            tvMoney.setVisibility(View.GONE);
        }
    }

    // ------------------------------------------------------------ إجراءات المتابعة

    void actions(final Map<String, Object> f) {
        final String pid = U.s(f, "patientId");
        final List<String> opts = new ArrayList<>();
        opts.add("حضر — دخل الطابور");
        opts.add("لم يحضر (ينقل لبكره)");
        if (undoable(f)) opts.add("رجّعه النهاردة");
        opts.add("تعديل الميعاد");
        opts.add("تذكير واتساب");
        opts.add("فتح ملف المريض");
        opts.add("إلغاء المتابعة");

        new Sheet.Builder(a)
                .setTitle(Store.patientName(pid) + " · " + U.dmy(U.s(f, "date")))
                .setItems(opts.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        String c = opts.get(which);
                        if (c.startsWith("حضر")) attended(f);
                        else if (c.startsWith("لم يحضر")) missed(f);
                        else if (c.startsWith("رجّعه")) undo(f);
                        else if (c.startsWith("تعديل")) followupDialog(pid, f);
                        else if (c.startsWith("تذكير")) remind(f);
                        else if (c.startsWith("فتح")) PatientActivity.open(a, pid);
                        else cancel(f);
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    static boolean undoable(Map<String, Object> f) {
        return f != null && "missed".equals(U.s(f, "lastAction"))
                && U.todayISO().equals(U.s(f, "missedOn"))
                && U.s(f, "date").compareTo(U.todayISO()) > 0;
    }

    /** حضر: يدخل طابور «مستنيين الدكتور» زي أي حجز، والميعاد الجاي بعد المدة المتكررة */
    void attended(final Map<String, Object> f) {
        final String pid = U.s(f, "patientId");
        final int every = everyOf(f);
        final String today = U.todayISO();

        final Runnable patchFu = new Runnable() {
            @Override public void run() {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("date", U.addDays(today, every));
                p.put("everyDays", (double) every);
                p.put("missedCount", 0d);
                p.put("lastAction", "attended");
                p.put("lastActionAt", U.isoNow());
                Store.patch("followups", U.s(f, "id"), p, new Store.After() {
                    @Override public void done(boolean ok, String error) {
                        if (!ok) U.toast(a, "الميعاد متحدثش: " + error);
                        else U.toast(a, "حضر — الميعاد الجاي " + U.dmy(U.addDays(today, every))
                                + " (" + everyLabel(every) + ") · المتابعة في ملف المريض");
                        update();
                    }
                });
            }
        };

        Map<String, Object> live = liveBookingToday(pid);
        if (live != null) {
            if ("booked".equals(U.s(live, "status"))) {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("status", "arrived");
                p.put("arrivedAt", U.isoNow());
                Store.patch("bookings", U.s(live, "id"), p, new Store.After() {
                    @Override public void done(boolean ok, String error) {
                        // لو حجز الطابور ما اتحدّثش، الميعاد ما بيتحركش: السجل يفضل مكانه
                        if (!ok) { U.toast(a, "حجز الطابور ما اتحدّثش (" + error + ") — الميعاد زي ما هو"); update(); return; }
                        patchFu.run();
                    }
                });
            } else {
                patchFu.run();
            }
            return;
        }

        if (!Store.can("book") && !Store.can("checkin")) {
            // مفيش صلاحية دخول الطابور: الميعاد ما بيتحركش، وبنقولها صريحة
            U.toast(a, "مفيش صلاحية تسجيل حضور — الميعاد زي ما هو، اطلب من المدير يسجله");
            update();
            return;
        }

        Map<String, Object> pat = Store.patient(pid);
        Map<String, Object> svc = followupService();
        Map<String, Object> b = new LinkedHashMap<>();
        b.put("patientId", pid);
        b.put("patientName", Store.patientName(pid));
        b.put("phone", pat == null ? "" : U.s(pat, "phone"));
        b.put("serviceId", svc == null ? "" : U.s(svc, "id"));
        b.put("serviceName", "متابعة");
        b.put("price", svc == null ? 0d : U.round2(U.n(svc, "price")));
        b.put("date", today);
        b.put("time", new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
        b.put("notes", U.s(f, "note"));
        b.put("status", "arrived");
        b.put("arrivedAt", U.isoNow());
        b.put("fromFollowup", U.s(f, "id"));
        b.put("by", Store.myName());
        b.put("createdAt", U.isoNow());

        Store.create("bookings", U.newId("bk"), b, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) U.toast(a, "الحجز في الطابور متسجلش: " + error);
                else U.toast(a, "دخل الطابور — مستني الدكتور");
                patchFu.run();
            }
        });
    }

    Map<String, Object> liveBookingToday(String pid) {
        for (Map<String, Object> b : Store.bookingsOn(U.todayISO())) {
            if (!pid.equals(U.s(b, "patientId"))) continue;
            String st = U.s(b, "status");
            if ("done".equals(st) || "cancelled".equals(st)) continue;
            return b;
        }
        return null;
    }

    Map<String, Object> followupService() {
        for (Map<String, Object> s : Store.get("services")) {
            if ("متابعة".equals(U.s(s, "name").trim())) return s;
        }
        return null;
    }

    /** لم يحضر: الميعاد ينقل لبكره، وكل مرة يتأخر يوم — نفس الويب */
    void missed(final Map<String, Object> f) {
        String today = U.todayISO();
        // ميعاد لسه ما جاءش: الغياب بيتسجل يوم الميعاد — قبل كده كان بيتنقل لبعد يومه
        // والرسالة بتقول «اتنقل لبكره»، فالكلام ما كانش بيوصف اللي حصل.
        if (U.s(f, "date").compareTo(today) > 0) {
            U.toast(a, "الميعاد لسه " + U.dmy(U.s(f, "date")) + " — الغياب بيتسجل يوم الميعاد");
            return;
        }
        String base = today;
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("date", U.addDays(base, 1));
        p.put("missedCount", U.n(f, "missedCount") + 1);
        p.put("lastAction", "missed");
        p.put("lastActionAt", U.isoNow());
        p.put("prevDate", U.s(f, "date"));
        p.put("missedOn", today);
        Store.patch("followups", U.s(f, "id"), p, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(a, "متحفظش: " + error); return; }
                U.toast(a, "ما حضرش — الميعاد بقى " + U.dmy(U.addDays(base, 1))
                        + " · في ملف المريض، ولو حضر النهاردة دوس «رجّعه النهاردة»");
                update();
            }
        });
    }

    void undo(final Map<String, Object> f) {
        // «رجّعه النهاردة» معناها النهاردة: التاريخ القديم لو كان فايت كان بيخفي المريض
        // في ميعاد الأسبوع اللي فات
        final String prev = U.todayISO();
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("date", prev);
        p.put("missedCount", Math.max(0, U.n(f, "missedCount") - 1));
        p.put("lastAction", "restored");
        p.put("lastActionAt", U.isoNow());
        p.put("prevDate", "");
        p.put("missedOn", "");
        Store.patch("followups", U.s(f, "id"), p, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(a, "متحفظش: " + error); return; }
                U.toast(a, "رجّعته تاني — " + U.dmy(prev));
                update();
            }
        });
    }

    void cancel(final Map<String, Object> f) {
        new Sheet.Builder(a)
                .setTitle("إلغاء المتابعة")
                .setMessage("المتابعة مش هتظهر تاني في القايمة. متأكد؟")
                .setPositiveButton("إلغاء المتابعة", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("cancelled", true);
                        p.put("cancelledAt", U.isoNow());
                        Store.patch("followups", U.s(f, "id"), p, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "متحفظش: " + error); return; }
                                U.toast(a, "المتابعة اتلغت");
                                update();
                            }
                        });
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    void remind(Map<String, Object> f) {
        String pid = U.s(f, "patientId");
        Map<String, Object> p = Store.patient(pid);
        String clinic = U.s(Store.clinic, "name");
        if (clinic.isEmpty()) clinic = "العيادة";
        String txt = "أهلاً " + Store.patientName(pid) + "، متابعة من " + clinic
                + " — ميعاد المتابعة " + U.dmy(U.s(f, "date")) + ". لو حابب تحجز كلمنا. شكراً 🙏";
        Wa.open(a, p == null ? "" : U.s(p, "phone"), txt, true);
    }

    // ------------------------------------------------------------ نافذة المتابعة (جديدة / تعديل)

    void followupDialog(final String pid, final Map<String, Object> fu) {
        final boolean isNew = fu == null;
        final int[] every = {isNew ? EVERY_DEFAULT : everyOf(fu)};
        final String[] date = {isNew ? U.addDays(U.todayISO(), every[0]) : U.s(fu, "date")};
        if (date[0].length() < 10) date[0] = U.todayISO();
        final boolean[] manual = {false};

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(a, 18), U.dp(a, 8), U.dp(a, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(U.tv(a, "الميعاد بيتكرر كل قد إيه بعد ما يحضر؟", 12, Skin.MUTED, false));

        // سطر التوضيح بيتعمل قبل أزرار المدة عشان الأزرار تحدّثه
        final TextView hint = U.tv(a, "", 12, Skin.MUTED, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(a, 6);

        final Button[] seg = new Button[EVERY_OPTS.length];
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = U.dp(a, 6);
        box.addView(row, rlp);
        for (int i = 0; i < EVERY_OPTS.length; i++) {
            final int idx = i;
            Button b = new Button(a);
            b.setText(shortEvery(EVERY_OPTS[i]));
            b.setTextSize(11);
            b.setAllCaps(false);
            b.setTypeface(Typeface.DEFAULT_BOLD);
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(a, 40), 1);
            lp.setMarginEnd(i == EVERY_OPTS.length - 1 ? 0 : U.dp(a, 4));
            row.addView(b, lp);
            seg[i] = b;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    every[0] = EVERY_OPTS[idx];
                    if (!manual[0]) date[0] = U.addDays(U.todayISO(), EVERY_OPTS[idx]);
                    paintEvery(seg, every[0], date, hint);
                }
            });
        }

        TextView lblDate = U.tv(a, "تاريخ المتابعة", 12, Skin.MUTED, false);
        LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        llp.topMargin = U.dp(a, 10);
        box.addView(lblDate, llp);

        final Button btnDate = new Button(a);
        btnDate.setText(U.dmy(date[0]));
        btnDate.setAllCaps(false);
        btnDate.setTextSize(14);
        btnDate.setBackgroundResource(R.drawable.bg_field);
        btnDate.setTextColor(Skin.TEXT);
        box.addView(btnDate, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = ymd(date[0]);
                new DatePickerDialog(a, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date[0] = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        manual[0] = true;
                        btnDate.setText(U.dmy(date[0]));
                        paintEvery(seg, every[0], date, hint);
                    }
                }, y[0], y[1], y[2]).show();
            }
        });

        box.addView(hint, hlp);

        box.addView(U.tv(a, "ملاحظات", 12, Skin.MUTED, false));
        final EditText etNote = new EditText(a);
        etNote.setText(isNew ? "" : U.s(fu, "note"));
        etNote.setHint("مثال: مراجعة حشو / فك خيوط");
        etNote.setBackgroundResource(R.drawable.bg_field);
        etNote.setPadding(U.dp(a, 12), U.dp(a, 10), U.dp(a, 12), U.dp(a, 10));
        box.addView(etNote);

        paintEvery(seg, every[0], date, hint);

        final Sheet d = new Sheet.Builder(a)
                .setTitle(isNew ? "متابعة جديدة — " + Store.patientName(pid)
                        : "تعديل المتابعة — " + Store.patientName(pid))
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(Sheet.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String note = etNote.getText().toString().trim();
                        d.dismiss();
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("date", date[0]);
                        rec.put("everyDays", (double) every[0]);
                        rec.put("note", note);
                        if (isNew) {
                            rec.put("patientId", pid);
                            rec.put("done", false);
                            rec.put("cancelled", false);
                            rec.put("createdAt", U.isoNow());
                            Store.create("followups", U.newId("fu"), rec, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    if (!ok) { U.toast(a, "المتابعة متحفظتش: " + error); return; }
                                    U.toast(a, "المتابعة اتسجلت — " + everyLabel(every[0]));
                                    update();
                                }
                            });
                        } else {
                            Store.patch("followups", U.s(fu, "id"), rec, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    if (!ok) { U.toast(a, "متحفظش: " + error); return; }
                                    U.toast(a, "اتظبطت — " + everyLabel(every[0]));
                                    update();
                                }
                            });
                        }
                    }
                });
            }
        });
        d.show();
    }

    static void paintEvery(Button[] seg, int every, String[] date, TextView hint) {
        for (int i = 0; i < seg.length; i++) {
            boolean on = EVERY_OPTS[i] == every;
            seg[i].setBackgroundResource(on ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
            seg[i].setTextColor(on ? Skin.SURFACE : Skin.PRIMARY_DARK);
        }
        hint.setText(everyLabel(every) + " · الميعاد الجاي " + U.dmy(date[0]));
    }

    static int[] ymd(String iso) {
        try {
            return new int[]{Integer.parseInt(iso.substring(0, 4)),
                    Integer.parseInt(iso.substring(5, 7)) - 1,
                    Integer.parseInt(iso.substring(8, 10))};
        } catch (Exception e) {
            java.util.Calendar c = java.util.Calendar.getInstance();
            return new int[]{c.get(java.util.Calendar.YEAR),
                    c.get(java.util.Calendar.MONTH),
                    c.get(java.util.Calendar.DAY_OF_MONTH)};
        }
    }

    // ------------------------------------------------------------ أدوات التاريخ والمدة

    static int everyOf(Map<String, Object> f) {
        int n = (int) U.n(f, "everyDays");
        return n < 1 ? EVERY_DEFAULT : n;
    }

    static String everyLabel(int n) {
        if (n < 1) n = EVERY_DEFAULT;
        if (n == 1) return "كل يوم";
        if (n == 2) return "كل يومين";
        if (n == 7) return "كل أسبوع";
        if (n == 15) return "كل 15 يوم";
        if (n == 30) return "كل شهر";
        return "كل " + n + " أيام";
    }

    static String shortEvery(int n) {
        if (n == 1) return "يوم";
        if (n == 2) return "يومين";
        if (n == 7) return "أسبوع";
        if (n == 15) return "15 يوم";
        if (n == 30) return "شهر";
        return String.valueOf(n);
    }

    /** لافتة الميعاد: النهاردة / بكرا / بعد يومين / بعد N أيام / متأخر */
    static String dueLabel(String iso) {
        String today = U.todayISO();
        int d = daysBetween(today, iso);
        if (d == 0) return "النهاردة";
        if (d == 1) return "بكرا";
        if (d == 2) return "بعد يومين";
        if (d > 2 && d <= 10) return "بعد " + d + " أيام";
        if (d < 0) {
            int n = -d;
            if (n == 1) return "متأخر يوم";
            if (n == 2) return "متأخر يومين";
            return "متأخر " + n + " أيام";
        }
        return U.dmy(iso);
    }

    static int daysBetween(String fromIso, String toIso) {
        try {
            SimpleDateFormat f = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            Date a = f.parse(fromIso);
            Date b = f.parse(toIso);
            if (a == null || b == null) return 0;
            return (int) Math.round((b.getTime() - a.getTime()) / 86400000.0);
        } catch (Exception e) {
            return 0;
        }
    }
}
