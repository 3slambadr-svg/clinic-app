package com.drbadr.clinic;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * تاب «الإعدادات والمستخدمون»: بيانات العيادة، الخدمات والأسعار، والمستخدمين والصلاحيات.
 *
 * نفس منطق صفحة الويب بالحرف:
 *  - بيانات العيادة: المدير بس (قواعد Firestore: تعديل مستند العيادة للمدير).
 *  - الخدمات والأسعار: صلاحية «prices» (نفس بوابة صفحة الويب ونفس قاعدة services).
 *  - المستخدمين والصلاحيات: المدير بس (الموافقة والصلاحيات بيد الأدمن في القواعد).
 *  - كل مبلغ في الشاشة تحت صلاحية، ومفيش أي رقم فلوس بيتعرض لحساب من غير صلاحيته.
 *
 * مفيش سحب دوري: الخدمات من ذاكرة Store اللي بتتحمل عند فتح التطبيق،
 * وقايمة المستخدمين بتتحمل مرة عند فتح التاب أو بزرار «تحديث» (وبتتحدث في الذاكرة بعد أي كتابة).
 */
public class SettingsTab extends Tab {

    // ------------------------------------------------------------ الصلاحيات (زي ALL_PERMS في صفحة الويب)

    static final String[][] PERMS = {
            {"book", "الحجز وتعديل المواعيد"},
            {"checkin", "تسجيل الحضور والانتظار"},
            {"patients", "عرض المرضى وملفاتهم"},
            {"accounts", "الحسابات والمدفوعات والمديونيات"},
            {"reports", "التقارير والأرباح"},
            {"prices", "تعديل الخدمات والأسعار"},
            {"expenses", "المصروفات"},
            {"prescribe", "كتابة الروشتات"},
            {"delete", "حذف البيانات"},
            {"settings", "الإعدادات والمستخدمين"}
    };

    /** نفس ASSISTANT_PERMS: اللي بيتفعّل لوحده لما المدير يوافق على طلب انضمام */
    static final String[] ASSISTANT_DEFAULTS = {"book", "checkin", "patients", "prescribe"};

    static final int PRIMARY = 0, SOFT = 1, GHOST = 2, DANGER = 3;

    // ------------------------------------------------------------ ذاكرة المستخدمين (مش من مجموعات Store)

    static volatile List<Map<String, Object>> users = null;
    static volatile long usersAt = 0;
    static volatile boolean usersLoading = false;
    static volatile String usersErr = "";
    static volatile String usersUid = "";

    View root;
    LinearLayout body;
    LinearLayout gate, cardClinic, cardServices, cardUsers, cardMe;
    TextView gateMsg, tvServicesHint, tvUsersLine, tvMe, tvVersion;
    LinearLayout servicesBox, usersBox;
    EditText etName, etPhone, etAddress, etHours, etOverdue;
    boolean clinicFilled = false;

    public SettingsTab(MainActivity host) {
        super(host);
    }

    // ------------------------------------------------------------ البناء

    @Override
    public View build() {
        if (root != null) return root;

        ScrollView sc = new ScrollView(host);
        sc.setFillViewport(true);
        sc.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sc.setBackgroundColor(0xFFF4F6F8);

        body = new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 16));
        sc.addView(body, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // ---- بوابة الصلاحية
        gate = cardBox();
        gate.addView(U.tv(host, "الإعدادات دي مش لحسابك", 16, 0xFF0F1B24, true));
        gateMsg = U.tv(host, "", 13, 0xFF5C6B77, false);
        gate.addView(gateMsg);

        // ---- بيانات العيادة
        cardClinic = cardBox();
        cardClinic.addView(header("بيانات العيادة", null, null));
        etName = field(cardClinic, "اسم العيادة", "");
        etPhone = field(cardClinic, "التليفون", "");
        etPhone.setTextDirection(View.TEXT_DIRECTION_LTR);
        etPhone.setGravity(Gravity.START);
        etAddress = field(cardClinic, "العنوان", "");
        etHours = field(cardClinic, "المواعيد", "");
        etOverdue = field(cardClinic, "عدد أيام التأخير في المديونيات (افتراضي 7)", "7");
        Button btnSave = button("حفظ بيانات العيادة", PRIMARY);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, U.dp(host, 46));
        slp.topMargin = U.dp(host, 12);
        cardClinic.addView(btnSave, slp);
        btnSave.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { saveClinic(); }
        });

        // ---- الخدمات والأسعار
        cardServices = cardBox();
        Button addSvc = button("+ خدمة", SOFT);
        cardServices.addView(header("الخدمات والأسعار", addSvc, new Runnable() {
            @Override public void run() { serviceDlg(null); }
        }));
        servicesBox = new LinearLayout(host);
        servicesBox.setOrientation(LinearLayout.VERTICAL);
        servicesBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams sbx = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbx.topMargin = U.dp(host, 6);
        cardServices.addView(servicesBox, sbx);
        tvServicesHint = U.tv(host, "تقدر تضيف خدمة بسعر مخصص وقت الحجز أو الزيارة من غير ما تحفظها هنا.",
                12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(host, 8);
        cardServices.addView(tvServicesHint, hlp);

        // ---- المستخدمين والصلاحيات
        cardUsers = cardBox();
        Button reload = button("تحديث", GHOST);
        cardUsers.addView(header("المستخدمين والصلاحيات", reload, new Runnable() {
            @Override public void run() { loadUsers(true); }
        }));
        tvUsersLine = U.tv(host, "", 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams ulp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ulp.topMargin = U.dp(host, 4);
        cardUsers.addView(tvUsersLine, ulp);
        usersBox = new LinearLayout(host);
        usersBox.setOrientation(LinearLayout.VERTICAL);
        usersBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams ubx = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ubx.topMargin = U.dp(host, 4);
        cardUsers.addView(usersBox, ubx);

        // ---- حسابي + الإصدار
        cardMe = cardBox();
        tvMe = U.tv(host, "", 13, 0xFF0F1B24, false);
        cardMe.addView(tvMe);
        tvVersion = U.tv(host, "الإصدار " + MainActivity.VERSION, 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams vlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        vlp.topMargin = U.dp(host, 4);
        cardMe.addView(tvVersion, vlp);

        root = sc;
        update();
        return root;
    }

    // ------------------------------------------------------------ التحديث

    @Override
    public void update() {
        if (body == null) return;

        boolean canSettings = Store.can("settings");
        boolean admin = Store.isAdmin();
        boolean canPrices = Store.can("prices");

        if (!canSettings) {
            gate.setVisibility(View.VISIBLE);
            gateMsg.setText(admin ? "" : "الصفحة دي محتاجة صلاحية «الإعدادات والمستخدمين». لو شغلك محتاجها، قول للدكتور يفعّلها لك من «الإعدادات ← المستخدمين».");
            cardClinic.setVisibility(View.GONE);
            cardServices.setVisibility(View.GONE);
            cardUsers.setVisibility(View.GONE);
            cardMe.setVisibility(View.VISIBLE);
            tvMe.setText(meLine());
            return;
        }

        gate.setVisibility(View.GONE);

        // بيانات العيادة — المدير بس (قواعد السحابة: تعديل العيادة للمدير)
        cardClinic.setVisibility(admin ? View.VISIBLE : View.GONE);
        if (admin && !clinicFilled && !Store.clinic.isEmpty()) {
            etName.setText(U.s(Store.clinic, "name"));
            etPhone.setText(U.s(Store.clinic, "phone"));
            etAddress.setText(U.s(Store.clinic, "address"));
            etHours.setText(U.s(Store.clinic, "hours"));
            etOverdue.setText(U.n(Store.clinic, "overdueDays") > 0
                    ? String.valueOf((long) U.n(Store.clinic, "overdueDays")) : "7");
            clinicFilled = true;
        }

        // الخدمات والأسعار — نفس بوابة صفحة الويب (isAdmin || can('prices'))
        cardServices.setVisibility(canPrices ? View.VISIBLE : View.GONE);
        if (canPrices) renderServices();

        // المستخدمين — المدير بس
        cardUsers.setVisibility(admin ? View.VISIBLE : View.GONE);
        if (admin) {
            renderUsers();
            loadUsers(false);
        }

        tvMe.setText(meLine());
    }

    String meLine() {
        String name = Store.myName();
        String mail = Fb.email() == null ? "" : Fb.email();
        String role = Store.isAdmin() ? "مدير" : "مساعد";
        String perms = Store.isAdmin() ? "كل الصلاحيات" : permsSummary(Store.me);
        StringBuilder b = new StringBuilder();
        b.append(name).append(" · ").append(role);
        if (!mail.isEmpty()) b.append("\n").append(mail);
        b.append("\n").append(perms);
        if (!Store.ok) b.append("\n").append("مشكلة في الاتصال: ").append(Store.err);
        else if (Store.lastSync > 0) b.append("\n").append("آخر تحديث ").append(hm12(Store.lastSync));
        return b.toString();
    }

    // ------------------------------------------------------------ بيانات العيادة

    void saveClinic() {
        if (!Store.isAdmin()) { U.toast(host, "بيانات العيادة للمدير بس"); return; }
        final String name = etName.getText().toString().trim();
        final String phone = etPhone.getText().toString().trim();
        final String address = etAddress.getText().toString().trim();
        final String hours = etHours.getText().toString().trim();
        if (name.isEmpty()) { U.toast(host, "اكتب اسم العيادة"); return; }

        final Map<String, Object> data = new LinkedHashMap<>();
        data.put("name", name);
        data.put("phone", phone);
        data.put("address", address);
        data.put("hours", hours);
        double od;
        try { od = Double.parseDouble(etOverdue.getText().toString().trim()); } catch (Exception e) { od = 0; }
        if (od < 1) od = 7;
        data.put("overdueDays", U.round2(od));

        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try {
                    // مستند العيادة نفسه (مش مجموعة) — بنكتب عليه مباشرة بماسك للحقول
                    StringBuilder url = new StringBuilder(Fb.DOCS + "/clinics/" + Fb.CLINIC);
                    boolean first = true;
                    for (String k : data.keySet()) {
                        url.append(first ? "?" : "&").append("updateMask.fieldPaths=")
                                .append(URLEncoder.encode(k, "UTF-8"));
                        first = false;
                    }
                    JSONObject reqBody = new JSONObject();
                    reqBody.put("fields", Fb.fields(data));
                    Fb.req("PATCH", url.toString(), reqBody.toString(), true, true);
                } catch (Exception e) {
                    error = Fb.errMsg(e);
                }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(host, "متحفظش: " + fe); return; }
                        Store.clinic.putAll(data);
                        Store.fire();
                        U.toast(host, "بيانات العيادة اتحفظت");
                    }
                });
            }
        });
    }

    // ------------------------------------------------------------ الخدمات والأسعار

    void renderServices() {
        servicesBox.removeAllViews();
        List<Map<String, Object>> list = servicesOrdered();
        if (list.isEmpty()) {
            servicesBox.addView(U.tv(host, "مفيش خدمات لسه — دوس «+ خدمة».", 13, 0xFF5C6B77, false));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) servicesBox.addView(divider());
            servicesBox.addView(serviceRow(list.get(i)));
        }
    }

    /** نفس ترتيب صفحة الويب: اللي ليه order الأول وبعديه اللي من غيره */
    List<Map<String, Object>> servicesOrdered() {
        List<Map<String, Object>> list = Store.get("services");
        final Map<String, Integer> pos = new HashMap<>();
        for (int i = 0; i < list.size(); i++) pos.put(U.s(list.get(i), "id"), i);
        Collections.sort(list, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                double ra = svcRank(a, pos), rb = svcRank(b, pos);
                if (ra != rb) return ra < rb ? -1 : 1;
                return U.s(a, "name").compareTo(U.s(b, "name"));
            }
        });
        return list;
    }

    static double svcRank(Map<String, Object> s, Map<String, Integer> pos) {
        Object o = s.get("order");
        Double d = null;
        if (o instanceof Number) d = ((Number) o).doubleValue();
        else if (o != null) {
            try { d = Double.parseDouble(String.valueOf(o).trim()); } catch (Exception ignored) { }
        }
        if (d != null && !d.isInfinite() && !d.isNaN()) return 1000 + d;
        Integer i = pos.get(U.s(s, "id"));
        return 5000 + (i == null ? 0 : i);
    }

    View serviceRow(final Map<String, Object> s) {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(0, U.dp(host, 7), 0, U.dp(host, 7));

        LinearLayout top = new LinearLayout(host);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout nameBox = new LinearLayout(host);
        nameBox.setOrientation(LinearLayout.HORIZONTAL);
        nameBox.setGravity(Gravity.CENTER_VERTICAL);
        nameBox.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView name = U.tv(host, U.s(s, "name"), 15, 0xFF0F1B24, true);
        name.setMaxLines(2);
        nameBox.addView(name);
        if (inactive(s)) nameBox.addView(pill("متوقف", 0xFFEEF2F5, 0xFF5C6B77));
        top.addView(nameBox, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView price = U.tv(host, U.money(U.n(s, "price")), 14, 0xFF0F1B24, true);
        price.setTextDirection(View.TEXT_DIRECTION_LTR);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMarginStart(U.dp(host, 8));
        top.addView(price, plp);
        col.addView(top);

        LinearLayout acts = new LinearLayout(host);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.topMargin = U.dp(host, 6);
        col.addView(acts, alp);

        Button edit = smallBtn("تعديل", GHOST, 0);
        acts.addView(edit);
        edit.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { serviceDlg(s); }
        });

        Button del = smallBtn("مسح", DANGER, 6);
        acts.addView(del);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { deleteService(s); }
        });

        return col;
    }

    void serviceDlg(final Map<String, Object> s) {
        if (!Store.can("prices")) { U.toast(host, "تعديل الأسعار مش من صلاحياتك"); return; }

        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(host, 18), U.dp(host, 6), U.dp(host, 18), 0);

        final EditText name = Dlg.field(host, "اسم الخدمة", s == null ? "" : U.s(s, "name"), box);
        final EditText price = Dlg.field(host, "السعر (ج.م)", s == null ? "" : plainNum(U.n(s, "price")), box);
        price.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        price.setTextDirection(View.TEXT_DIRECTION_LTR);
        price.setGravity(Gravity.START);

        final AlertDialog d = new AlertDialog.Builder(host, R.style.InputDialog)
                .setTitle(s == null ? "خدمة جديدة" : "تعديل خدمة")
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String nm = name.getText().toString().trim();
                        String pr = price.getText().toString().trim();
                        if (nm.isEmpty()) { U.toast(host, "اكتب اسم الخدمة"); return; }
                        if (pr.isEmpty()) { U.toast(host, "اكتب السعر"); return; }
                        double p = U.num(pr);
                        if (p < 0) { U.toast(host, "السعر مش بالسالب"); return; }
                        d.dismiss();
                        Map<String, Object> data = new LinkedHashMap<>();
                        data.put("name", nm);
                        data.put("price", U.round2(p));
                        if (s == null) {
                            data.put("active", true);
                            data.put("order", nextOrder());
                            Store.create("services", U.newId("svc"), data, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    U.toast(host, ok ? "الخدمة اتضافت" : "متحفظتش: " + error);
                                }
                            });
                        } else {
                            Store.patch("services", U.s(s, "id"), data, new Store.After() {
                                @Override public void done(boolean ok, String error) {
                                    U.toast(host, ok ? "الخدمة اتعدلت" : "متحفظتش: " + error);
                                }
                            });
                        }
                    }
                });
            }
        });
        d.show();
    }

    double nextOrder() {
        double max = -1;
        for (Map<String, Object> s : Store.get("services")) {
            Object o = s.get("order");
            double v = -1;
            if (o instanceof Number) v = ((Number) o).doubleValue();
            else if (o != null) { try { v = Double.parseDouble(String.valueOf(o).trim()); } catch (Exception ignored) { } }
            if (v > max) max = v;
        }
        return max + 1;
    }

    void deleteService(final Map<String, Object> s) {
        if (!Store.can("prices")) { U.toast(host, "مسح الخدمات مش من صلاحياتك"); return; }
        new AlertDialog.Builder(host)
                .setTitle("مسح الخدمة")
                .setMessage("تحذف «" + U.s(s, "name") + "» من القائمة؟ الحجوزات القديمة مش بتتأثر.")
                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final String id = U.s(s, "id");
                        Fb.run(new Runnable() {
                            @Override public void run() {
                                String error = null;
                                try { Fb.delete("services", id); } catch (Exception e) { error = Fb.errMsg(e); }
                                final String fe = error;
                                Fb.MAIN.post(new Runnable() {
                                    @Override public void run() {
                                        if (fe != null) { U.toast(host, "متحذفتش: " + fe); return; }
                                        U.toast(host, "الخدمة اتمسحت");
                                        // مسح مش متغطي في Store (مفيش دالة حذف من الذاكرة) فبنعيد التحميل
                                        Store.refresh(null);
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    // ------------------------------------------------------------ المستخدمين

    void loadUsers(final boolean force) {
        if (!Store.isAdmin()) return;
        final String uid = Fb.uid() == null ? "" : Fb.uid();
        boolean sameUser = uid.equals(usersUid);
        boolean fresh = users != null && sameUser
                && System.currentTimeMillis() - usersAt < 10 * 60 * 1000L;
        if (!force && (fresh || usersLoading)) return;
        if (usersLoading) return;

        usersLoading = true;
        usersErr = "";
        if (!sameUser) { users = null; usersUid = uid; }
        Fb.run(new Runnable() {
            @Override public void run() {
                List<Map<String, Object>> got = null;
                String error = null;
                try { got = Fb.listAll("users"); } catch (Exception e) { error = Fb.errMsg(e); }
                final List<Map<String, Object>> fg = got;
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        usersLoading = false;
                        if (fe != null) { usersErr = fe; renderUsers(); return; }
                        users = fg;
                        usersAt = System.currentTimeMillis();
                        renderUsers();
                    }
                });
            }
        });
    }

    void renderUsers() {
        if (usersBox == null) return;
        usersBox.removeAllViews();

        List<Map<String, Object>> list = users;
        if (list == null) {
            if (usersErr != null && !usersErr.isEmpty()) {
                tvUsersLine.setText("مش عارف أقرا المستخدمين: " + usersErr);
                usersBox.addView(U.tv(host, "جرّب زرار «تحديث» فوق، ولو المشكلة فضلت اتأكد من النت.", 12, 0xFF5C6B77, false));
            } else {
                tvUsersLine.setText(usersLoading ? "بنجيب المستخدمين…" : "اضغط «تحديث» تجيب قايمة المستخدمين.");
            }
            return;
        }

        final List<Map<String, Object>> pending = new ArrayList<>();
        final List<Map<String, Object>> rest = new ArrayList<>();
        for (Map<String, Object> u : list) {
            if (isPending(u)) pending.add(u); else rest.add(u);
        }
        Comparator<Map<String, Object>> byName = new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                return userLabel(a).compareTo(userLabel(b));
            }
        };
        Collections.sort(pending, byName);
        Collections.sort(rest, new Comparator<Map<String, Object>>() {
            @Override public int compare(Map<String, Object> a, Map<String, Object> b) {
                int ra = userRank(a), rb = userRank(b);
                if (ra != rb) return ra < rb ? -1 : 1;
                return userLabel(a).compareTo(userLabel(b));
            }
        });

        int assistants = 0;
        for (Map<String, Object> u : list) if (!"admin".equals(U.s(u, "role"))) assistants++;
        StringBuilder line = new StringBuilder();
        line.append(list.size()).append(" حساب · ").append(assistants).append(" مساعد");
        if (!pending.isEmpty()) line.append(" · ").append(pending.size()).append(" طلب انضمام");
        tvUsersLine.setText(line.toString());

        if (!pending.isEmpty()) {
            usersBox.addView(sectionTitle("طلبات انضمام (" + pending.size() + ")"));
            for (int i = 0; i < pending.size(); i++) {
                if (i > 0) usersBox.addView(divider());
                usersBox.addView(userRow(pending.get(i), true));
            }
            usersBox.addView(divider());
        }

        usersBox.addView(sectionTitle("الحسابات"));
        if (rest.isEmpty()) {
            usersBox.addView(U.tv(host, "مفيش حسابات غير حسابك.", 13, 0xFF5C6B77, false));
        }
        for (int i = 0; i < rest.size(); i++) {
            if (i > 0) usersBox.addView(divider());
            usersBox.addView(userRow(rest.get(i), false));
        }

        TextView hint = U.tv(host, "المساعد بيعمل حسابه بنفسه من شاشة الدخول («مساعد جديد؟ اعمل حساب»)، وبعدها بيظهر هنا كطلب انضمام توافق عليه وتحدد صلاحياته. الصلاحيات هي اللي بتحدد كل حاجة بيشوفها أو يعملها.",
                12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.topMargin = U.dp(host, 10);
        usersBox.addView(hint, hlp);
    }

    static boolean isPending(Map<String, Object> u) {
        if ("admin".equals(U.s(u, "role"))) return false;
        if (U.b(u, "active")) return false;
        // لو كان متفعّل قبل كده (ليه صلاحيات) فهو موقوف مش طلب انضمام
        return !hasPerms(u);
    }

    static int userRank(Map<String, Object> u) {
        if ("admin".equals(U.s(u, "role"))) return 0;
        return U.b(u, "active") ? 1 : 2;
    }

    static String userLabel(Map<String, Object> u) {
        String n = U.s(u, "name").trim();
        if (!n.isEmpty()) return n;
        String e = U.s(u, "email").trim();
        if (e.isEmpty()) return "بدون اسم";
        int at = e.indexOf('@');
        return at > 0 ? e.substring(0, at) : e;
    }

    static boolean hasPerms(Map<String, Object> u) {
        Object p = u.get("perms");
        if (!(p instanceof Map)) return false;
        @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) p;
        for (String[] row : PERMS) {
            Object v = m.get(row[0]);
            if (Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v))) return true;
        }
        return false;
    }

    static String permsSummary(Map<String, Object> u) {
        Object p = u.get("perms");
        List<String> on = new ArrayList<>();
        if (p instanceof Map) {
            @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) p;
            for (String[] row : PERMS) {
                Object v = m.get(row[0]);
                if (Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v))) on.add(row[1]);
            }
        }
        if (on.isEmpty()) return "مفيش صلاحيات";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < on.size(); i++) {
            if (i > 0) b.append(" · ");
            b.append(on.get(i));
        }
        return b.toString();
    }

    View userRow(final Map<String, Object> u, final boolean pending) {
        LinearLayout col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        col.setPadding(0, U.dp(host, 8), 0, U.dp(host, 8));

        LinearLayout top = new LinearLayout(host);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView avatar = U.tv(host, U.initial(userLabel(u)), 15, 0xFF0F766E, true);
        avatar.setBackgroundResource(R.drawable.bg_chip);
        avatar.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(U.dp(host, 38), U.dp(host, 38));
        alp.setMarginEnd(U.dp(host, 10));
        top.addView(avatar, alp);

        LinearLayout who = new LinearLayout(host);
        who.setOrientation(LinearLayout.VERTICAL);
        who.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView name = U.tv(host, userLabel(u), 15, 0xFF0F1B24, true);
        name.setMaxLines(1);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        who.addView(name);
        String mail = U.s(u, "email");
        if (!mail.isEmpty()) {
            TextView m = U.tv(host, mail, 12, 0xFF5C6B77, false);
            m.setTextDirection(View.TEXT_DIRECTION_LTR);
            m.setMaxLines(1);
            m.setEllipsize(android.text.TextUtils.TruncateAt.END);
            who.addView(m);
        }
        String created = U.dmy(U.s(u, "createdAt"));
        if (!created.isEmpty() && created.length() >= 10) {
            who.addView(U.tv(host, "اتعمل " + created, 11, 0xFF5C6B77, false));
        }
        top.addView(who, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        String role = U.s(u, "role");
        if ("admin".equals(role)) {
            top.addView(pill("مدير", 0xFFE9F1FB, 0xFF2563A8));
        } else if (pending) {
            top.addView(pill("طلب انضمام", 0xFFFEF3C7, 0xFFB45309));
        } else if (!U.b(u, "active")) {
            top.addView(pill("موقوف", 0xFFFDECEA, 0xFFD92D20));
        } else {
            top.addView(pill("مساعد", 0xFFE2F5F2, 0xFF0F766E));
        }
        col.addView(top);

        if (!"admin".equals(role)) {
            TextView perms = U.tv(host, permsSummary(u), 11, 0xFF5C6B77, false);
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.topMargin = U.dp(host, 4);
            plp.setMarginStart(U.dp(host, 48));
            col.addView(perms, plp);
        }

        LinearLayout acts = new LinearLayout(host);
        acts.setOrientation(LinearLayout.HORIZONTAL);
        acts.setGravity(Gravity.CENTER_VERTICAL);
        acts.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams alp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp2.topMargin = U.dp(host, 6);
        alp2.setMarginStart(U.dp(host, 48));
        col.addView(acts, alp2);

        if ("admin".equals(role)) {
            acts.addView(U.tv(host, "حسابك — كل الصلاحيات", 12, 0xFF5C6B77, false));
            return col;
        }

        if (pending) {
            Button ok = smallBtn("موافقة", PRIMARY, 0);
            acts.addView(ok);
            ok.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { approve(u); }
            });
            Button no = smallBtn("رفض", DANGER, 6);
            acts.addView(no);
            no.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { reject(u); }
            });
            return col;
        }

        Button perms = smallBtn("الصلاحيات", GHOST, 0);
        acts.addView(perms);
        perms.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { permsDlg(u); }
        });

        final boolean on = U.b(u, "active");
        Button toggle = smallBtn(on ? "إيقاف" : "تفعيل", GHOST, 6);
        acts.addView(toggle);
        toggle.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { setActive(u, !on); }
        });

        Button del = smallBtn("مسح", DANGER, 6);
        acts.addView(del);
        del.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { removeUser(u); }
        });

        return col;
    }

    void approve(final Map<String, Object> u) {
        Map<String, Object> perms = new LinkedHashMap<>();
        for (String[] row : PERMS) perms.put(row[0], contains(ASSISTANT_DEFAULTS, row[0]));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("active", true);
        data.put("perms", perms);
        patchUser(u, data, "اتوافق على " + userLabel(u));
    }

    void reject(final Map<String, Object> u) {
        new AlertDialog.Builder(host)
                .setTitle("رفض الطلب")
                .setMessage("ترفض طلب " + userLabel(u) + "؟ مش هيشوف بيانات العيادة، ولو دخل تاني هيطلب انضمام من جديد.")
                .setPositiveButton("رفض", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final String id = U.s(u, "id");
                        Fb.run(new Runnable() {
                            @Override public void run() {
                                String error = null;
                                try { Fb.delete("users", id); } catch (Exception e) { error = Fb.errMsg(e); }
                                final String fe = error;
                                Fb.MAIN.post(new Runnable() {
                                    @Override public void run() {
                                        if (fe != null) { U.toast(host, "مترفضش: " + fe); return; }
                                        dropLocal(id);
                                        U.toast(host, "الطلب اترفض");
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void removeUser(final Map<String, Object> u) {
        if ("admin".equals(U.s(u, "role"))) { U.toast(host, "مينفعش تمسح حساب المدير"); return; }
        new AlertDialog.Builder(host)
                .setTitle("مسح المستخدم")
                .setMessage("تمسح " + userLabel(u) + " من العيادة؟ مش هيشوف بياناتها، ولو دخل تاني هيطلب انضمام من جديد.")
                .setPositiveButton("مسح", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        final String id = U.s(u, "id");
                        Fb.run(new Runnable() {
                            @Override public void run() {
                                String error = null;
                                try { Fb.delete("users", id); } catch (Exception e) { error = Fb.errMsg(e); }
                                final String fe = error;
                                Fb.MAIN.post(new Runnable() {
                                    @Override public void run() {
                                        if (fe != null) { U.toast(host, "متمسحش: " + fe); return; }
                                        dropLocal(id);
                                        U.toast(host, "المستخدم اتمسح");
                                    }
                                });
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void setActive(final Map<String, Object> u, final boolean on) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("active", on);
        patchUser(u, data, on ? "الحساب اتفعّل" : "الحساب اتوقف");
    }

    void permsDlg(final Map<String, Object> u) {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        box.setPadding(U.dp(host, 18), U.dp(host, 4), U.dp(host, 18), U.dp(host, 8));

        final CheckBox[] boxes = new CheckBox[PERMS.length];
        Object p = u.get("perms");
        for (int i = 0; i < PERMS.length; i++) {
            CheckBox cb = new CheckBox(host);
            cb.setText(PERMS[i][1]);
            cb.setTextSize(14);
            cb.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            boolean on = false;
            if (p instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) p;
                Object v = m.get(PERMS[i][0]);
                on = Boolean.TRUE.equals(v) || "true".equals(String.valueOf(v));
            }
            cb.setChecked(on);
            boxes[i] = cb;
            box.addView(cb);
        }

        android.widget.ScrollView sc = new android.widget.ScrollView(host);
        sc.addView(box);
        final AlertDialog d = new AlertDialog.Builder(host, R.style.InputDialog)
                .setTitle("صلاحيات " + userLabel(u))
                .setView(sc)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new DialogInterface.OnShowListener() {
            @Override public void onShow(DialogInterface dlg) {
                d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        Map<String, Object> perms = new LinkedHashMap<>();
                        for (int i = 0; i < PERMS.length; i++) perms.put(PERMS[i][0], boxes[i].isChecked());
                        Map<String, Object> data = new LinkedHashMap<>();
                        data.put("perms", perms);
                        d.dismiss();
                        patchUser(u, data, "الصلاحيات اتحفظت");
                    }
                });
            }
        });
        d.show();
    }

    /** تعديل مستخدم في العيادة: بنكتب على مستنده وبعدها بنحدّث الذاكرة (مفيش إعادة تحميل) */
    void patchUser(final Map<String, Object> u, final Map<String, Object> data, final String okMsg) {
        if (!Store.isAdmin()) { U.toast(host, "ده للمدير بس"); return; }
        final String id = U.s(u, "id");
        Fb.run(new Runnable() {
            @Override public void run() {
                String error = null;
                try { Fb.patch("users", id, data); } catch (Exception e) { error = Fb.errMsg(e); }
                final String fe = error;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() {
                        if (fe != null) { U.toast(host, "متحفظش: " + fe); return; }
                        u.putAll(data);
                        U.toast(host, okMsg);
                        renderUsers();
                    }
                });
            }
        });
    }

    void dropLocal(String id) {
        List<Map<String, Object>> list = users;
        if (list == null) return;
        List<Map<String, Object>> next = new ArrayList<>();
        for (Map<String, Object> u : list) {
            if (!id.equals(U.s(u, "id"))) next.add(u);
        }
        users = next;
        usersAt = System.currentTimeMillis();
        renderUsers();
    }

    // ------------------------------------------------------------ عناصر صغيرة

    static boolean contains(String[] arr, String v) {
        for (String a : arr) if (a.equals(v)) return true;
        return false;
    }

    static boolean inactive(Map<String, Object> s) {
        Object v = s.get("active");
        if (v == null) return false;
        return Boolean.FALSE.equals(v) || "false".equalsIgnoreCase(String.valueOf(v));
    }

    static String plainNum(double v) {
        double r = Math.round(v * 100.0) / 100.0;
        if (Math.abs(r - Math.rint(r)) < 0.001) return String.valueOf((long) Math.rint(r));
        return String.valueOf(r);
    }

    /** 15:05 → 3:05 م */
    static String hm12(long ms) {
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(ms);
        int h = c.get(java.util.Calendar.HOUR_OF_DAY);
        int m = c.get(java.util.Calendar.MINUTE);
        int h12 = h % 12;
        if (h12 == 0) h12 = 12;
        return h12 + ":" + U.two(m) + " " + (h < 12 ? "ص" : "م");
    }

    LinearLayout cardBox() {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setPadding(U.dp(host, 14), U.dp(host, 12), U.dp(host, 14), U.dp(host, 12));
        c.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = U.dp(host, 10);
        body.addView(c, lp);
        return c;
    }

    LinearLayout header(String title, Button action, final Runnable onClick) {
        LinearLayout h = new LinearLayout(host);
        h.setOrientation(LinearLayout.HORIZONTAL);
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView t = U.tv(host, title, 16, 0xFF0F1B24, true);
        h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (action != null) {
            h.addView(action, new LinearLayout.LayoutParams(U.dp(host, 92), U.dp(host, 36)));
            if (onClick != null) {
                action.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { onClick.run(); }
                });
            }
        }
        return h;
    }

    EditText field(LinearLayout parent, String label, String value) {
        TextView t = U.tv(host, label, 12, 0xFF5C6B77, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(host, 8);
        parent.addView(t, lp);
        EditText e = new EditText(host);
        e.setText(value == null ? "" : value);
        e.setTextSize(15);
        e.setBackgroundResource(R.drawable.bg_field);
        e.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        parent.addView(e);
        return e;
    }

    Button button(String text, int kind) {
        Button b = new Button(host);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(kind == PRIMARY ? 15 : 13);
        applyKind(b, kind);
        return b;
    }

    Button smallBtn(String text, int kind, int startMarginDp) {
        Button b = new Button(host);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(12);
        applyKind(b, kind);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(U.dp(host, 12), 0, U.dp(host, 12), 0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(host, 34));
        lp.setMarginStart(U.dp(host, startMarginDp));
        b.setLayoutParams(lp);
        return b;
    }

    void applyKind(Button b, int kind) {
        if (kind == PRIMARY) {
            b.setBackgroundResource(R.drawable.bg_btn_primary);
            b.setTextColor(0xFFFFFFFF);
        } else if (kind == SOFT) {
            b.setBackgroundResource(R.drawable.bg_btn_soft);
            b.setTextColor(0xFF0F766E);
        } else if (kind == DANGER) {
            b.setBackgroundResource(R.drawable.bg_btn_danger);
            b.setTextColor(0xFFFFFFFF);
        } else {
            b.setBackgroundResource(R.drawable.bg_btn_ghost);
            b.setTextColor(0xFF0F1B24);
        }
    }

    TextView pill(String text, int bg, int fg) {
        TextView t = U.tv(host, text, 11, fg, true);
        t.setBackgroundResource(R.drawable.bg_chip);
        t.setBackgroundTintList(android.content.res.ColorStateList.valueOf(bg));
        t.setPadding(U.dp(host, 8), U.dp(host, 2), U.dp(host, 8), U.dp(host, 2));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMarginStart(U.dp(host, 6));
        t.setLayoutParams(lp);
        return t;
    }

    View divider() {
        View v = new View(host);
        v.setBackgroundColor(0xFFDDE5EA);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, U.dp(host, 1)));
        v.setLayoutParams(lp);
        return v;
    }

    TextView sectionTitle(String text) {
        TextView t = U.tv(host, text, 13, 0xFF0F766E, true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = U.dp(host, 10);
        lp.bottomMargin = U.dp(host, 2);
        t.setLayoutParams(lp);
        return t;
    }
}
