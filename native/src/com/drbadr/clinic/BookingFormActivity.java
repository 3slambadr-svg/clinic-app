package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * شاشة الحجز: مريض موجود أو جديد، أكتر من خدمة بسعر كل واحدة (وسعر خاص للمريض ده)،
 * خصم وإجمالي بيتحسب لوحده، العنوان، الميعاد، ومتابعة بمدة بتظبط التاريخ الجاي لوحدها.
 * نفس شكل مستند bookings في تطبيق الويب.
 */
public class BookingFormActivity extends BaseActivity {

    /** مدد المتابعة: نفس أرقام الويب FU_EVERY_OPTS */
    static final int[] FU_OPTS = {1, 2, 7, 15, 30};

    String bookingId = null;      // لو بنعدّل حجز موجود
    String pickedPid = null;
    String date = U.todayISO();
    String time = "16:00";

    int fuDays = 0;               // 0 = من غير متابعة
    String fuDate = "";           // التاريخ الجاي
    boolean fuManual = false;     // المستخدم كتب تاريخ بإيده

    TextView tvTitle, tvPatient, tvPatientInfo, tvTotal, tvFuDate;
    EditText etNewName, etNewPhone, etAddress, etDiscount, etNotes;
    LinearLayout llServices, llTotals, rowFuDate;
    Button btnDate, btnTime, btnFuNone;
    final Map<Integer, Button> fuBtns = new LinkedHashMap<>();
    boolean saving = false;

    boolean money() { return Store.can("accounts"); }

    @Override
    protected void onCreate(Bundle b) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        Skin.statusBar(this);
        super.onCreate(b);
        setContentView(R.layout.activity_booking_form);
        ShellChrome.wrap(this, MainActivity.T_BOOKINGS);

        bookingId = getIntent().getStringExtra("bookingId");
        String d0 = getIntent().getStringExtra("date");
        if (d0 != null && d0.length() == 10) date = d0;

        tvTitle = findViewById(R.id.tvTitle);
        tvPatient = findViewById(R.id.tvPatient);
        tvPatientInfo = findViewById(R.id.tvPatientInfo);
        tvTotal = findViewById(R.id.tvTotal);
        tvFuDate = findViewById(R.id.tvFuDate);
        etNewName = findViewById(R.id.etNewName);
        etNewPhone = findViewById(R.id.etNewPhone);
        etAddress = findViewById(R.id.etAddress);
        etDiscount = findViewById(R.id.etDiscount);
        etNotes = findViewById(R.id.etNotes);
        llServices = findViewById(R.id.llServices);
        llTotals = findViewById(R.id.llTotals);
        rowFuDate = findViewById(R.id.rowFuDate);
        btnDate = findViewById(R.id.btnDate);
        btnTime = findViewById(R.id.btnTime);
        btnFuNone = findViewById(R.id.btnFuNone);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        // المساعد: مفيش أي فلوس على الشاشة
        llTotals.setVisibility(money() ? View.VISIBLE : View.GONE);

        findViewById(R.id.btnPickPatient).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickPatient(); }
        });
        findViewById(R.id.btnAddService).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickService(); }
        });

        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = Dlg.ymd(date);
                new DatePickerDialog(BookingFormActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText(U.dmy(date));
                        if (fuDays > 0 && !fuManual) setFuDays(fuDays);
                    }
                }, y[0], y[1], y[2]).show();
            }
        });

        btnTime.setText(U.time12(time));
        btnTime.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int hh = 16, mm = 0;
                String[] parts = time.split(":");
                try { hh = Integer.parseInt(parts[0]); mm = Integer.parseInt(parts[1]); } catch (Exception ignored) { }
                new TimePickerDialog(BookingFormActivity.this, new TimePickerDialog.OnTimeSetListener() {
                    @Override public void onTimeSet(android.widget.TimePicker tp, int h, int m) {
                        time = U.two(h) + ":" + U.two(m);
                        btnTime.setText(U.time12(time));
                    }
                }, hh, mm, false).show();   // 12 ساعة دايمًا
            }
        });

        if (money()) {
            etDiscount.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b1, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b1, int c) { }
                @Override public void afterTextChanged(Editable s) { recalc(); }
            });
        }

        setupFollowup();

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });

        btnDate.setText(U.dmy(date));
        if (bookingId != null) loadBooking(bookingId);
        recalc();
    }

    // ------------------------------------------------------------ المريض

    void pickPatient() {
        Dlg.pickPatient(this, new Dlg.Picked() {
            @Override public void onPick(String pid) {
                pickedPid = pid;
                showPatient();
                Map<String, Object> p = Store.patient(pid);
                if (p != null) {
                    etNewName.setText("");
                    etNewPhone.setText("");
                    etAddress.setText(U.s(p, "address"));
                }
            }
        });
    }

    void showPatient() {
        Map<String, Object> p = pickedPid == null ? null : Store.patient(pickedPid);
        if (p == null) {
            tvPatient.setVisibility(View.GONE);
            tvPatientInfo.setVisibility(View.GONE);
            return;
        }
        tvPatient.setVisibility(View.VISIBLE);
        tvPatient.setText("المريض: " + U.s(p, "name"));

        StringBuilder info = new StringBuilder();
        String phone = U.s(p, "phone");
        if (!phone.isEmpty()) info.append(phone);
        String addr = U.s(p, "address");
        if (!addr.isEmpty()) {
            if (info.length() > 0) info.append(" · ");
            info.append(addr);
        }
        if (money()) {
            double bal = Store.balance(pickedPid);
            if (info.length() > 0) info.append(" · ");
            if (bal > 0.001) info.append("عليه ").append(U.money(bal));
            else if (bal < -0.001) info.append("ليه ").append(U.money(-bal));
            else info.append("حسابه مسدد");
        }
        tvPatientInfo.setText(info.toString());
        tvPatientInfo.setVisibility(info.length() == 0 ? View.GONE : View.VISIBLE);
    }

    // ------------------------------------------------------------ تعديل حجز موجود

    void loadBooking(String id) {
        Map<String, Object> bk = null;
        for (Map<String, Object> x : Store.get("bookings")) {
            if (id.equals(U.s(x, "id"))) { bk = x; break; }
        }
        if (bk == null) { U.toast(this, "مش لاقي الحجز — اقفل وافتح تاني"); finish(); return; }

        tvTitle.setText("تعديل حجز");
        findViewById(R.id.cardFollowup).setVisibility(View.GONE);

        pickedPid = U.s(bk, "patientId");
        date = U.s(bk, "date").isEmpty() ? date : U.s(bk, "date");
        time = U.s(bk, "time").isEmpty() ? time : U.s(bk, "time");
        btnDate.setText(U.dmy(date));
        btnTime.setText(U.time12(time));
        etNotes.setText(U.s(bk, "notes"));
        showPatient();
        if (money()) etDiscount.setText(U.n(bk, "discount") > 0 ? String.valueOf((long) Math.round(U.n(bk, "discount"))) : "");

        Object items = bk.get("items");
        if (items instanceof List) {
            for (Object o : (List<?>) items) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> it = (Map<String, Object>) o;
                addRow(U.s(it, "serviceId"), U.s(it, "name"), U.n(it, "price"), 0);
            }
        }
        Map<String, Object> p = pickedPid == null ? null : Store.patient(pickedPid);
        if (p != null) etAddress.setText(U.s(p, "address"));
    }

    // ------------------------------------------------------------ المتابعة

    void setupFollowup() {
        fuBtns.clear();
        fuBtns.put(0, btnFuNone);
        fuBtns.put(1, findViewById(R.id.btnFu1));
        fuBtns.put(2, findViewById(R.id.btnFu2));
        fuBtns.put(7, findViewById(R.id.btnFu7));
        fuBtns.put(15, findViewById(R.id.btnFu15));
        fuBtns.put(30, findViewById(R.id.btnFu30));

        for (final Map.Entry<Integer, Button> e : fuBtns.entrySet()) {
            e.getValue().setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setFuDays(e.getKey()); }
            });
        }

        findViewById(R.id.btnFuDate).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = Dlg.ymd(fuDate.isEmpty() ? U.addDays(date, 2) : fuDate);
                new DatePickerDialog(BookingFormActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        fuDate = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        fuManual = true;
                        if (fuDays <= 0) fuDays = 2;
                        paintFu();
                    }
                }, y[0], y[1], y[2]).show();
            }
        });
        paintFu();
    }

    /** اختيار مدة: التاريخ الجاي = تاريخ الحجز + المدة (إلا لو المستخدم كتب تاريخ بإيده) */
    void setFuDays(int days) {
        fuDays = days;
        fuManual = false;
        if (days <= 0) {
            fuDate = "";
        } else {
            fuDate = U.addDays(date, days);
        }
        paintFu();
    }

    void paintFu() {
        for (Map.Entry<Integer, Button> e : fuBtns.entrySet()) {
            boolean on = e.getKey() == fuDays;
            Button bt = e.getValue();
            bt.setBackgroundResource(on ? R.drawable.bg_btn_primary : R.drawable.bg_btn_ghost);
            bt.setTextColor(on ? Skin.SURFACE : Skin.TEXT);
            bt.setTypeface(android.graphics.Typeface.DEFAULT, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        }
        boolean has = fuDays > 0 || fuManual;
        rowFuDate.setVisibility(has ? View.VISIBLE : View.GONE);
        if (has && !fuDate.isEmpty()) {
            tvFuDate.setText("الميعاد الجاي: " + U.dayLabel(fuDate) + " · " + U.dmy(fuDate));
        }
    }

    // ------------------------------------------------------------ الخدمات

    final Map<View, Double> listPrices = new LinkedHashMap<>();

    void pickService() {
        final List<Map<String, Object>> svcs = Store.servicesActive();
        final List<String> labels = new ArrayList<>();
        for (Map<String, Object> s : svcs) {
            labels.add(money()
                    ? U.s(s, "name") + " · " + U.num0(U.n(s, "price")) + " ج.م"
                    : U.s(s, "name"));
        }
        labels.add("خدمة بسعر مخصص (اكتب الاسم)");

        new Sheet.Builder(this)
                .setTitle("اختار الخدمة")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == svcs.size()) {
                            customService();
                        } else {
                            Map<String, Object> s = svcs.get(which);
                            double p = money() ? U.n(s, "price") : 0;
                            addRow(U.s(s, "id"), U.s(s, "name"), p, p);
                        }
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void customService() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 18), U.dp(this, 8), U.dp(this, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final EditText name = Dlg.field(this, "اسم الخدمة", "", box);
        final EditText price = money() ? Dlg.field(this, "السعر", "", box) : null;
        if (price != null) {
            price.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        }
        new Sheet.Builder(this)
                .setTitle("خدمة مخصصة")
                .setView(box)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String nm = name.getText().toString().trim();
                        if (nm.isEmpty()) return;
                        addRow("", nm, price == null ? 0 : U.num(price.getText().toString()), 0);
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void addRow(String sid, String name, double price, double listPrice) {
        final View row = getLayoutInflater().inflate(R.layout.item_service_line, llServices, false);
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        row.setTag(sid == null ? "" : sid);
        listPrices.put(row, listPrice);

        final TextView note = row.findViewById(R.id.tvNote);
        final EditText etPrice = row.findViewById(R.id.etPrice);
        if (!money()) {
            etPrice.setVisibility(View.GONE);
            note.setVisibility(View.GONE);
        } else {
            etPrice.setText(price == 0 ? "0" : String.valueOf((long) Math.round(price)));
            etPrice.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int a, int b1, int c) { }
                @Override public void onTextChanged(CharSequence s, int a, int b1, int c) { }
                @Override public void afterTextChanged(Editable s) {
                    paintOverrideNote(row);
                    recalc();
                }
            });
            paintOverrideNote(row);
        }

        row.findViewById(R.id.btnDel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                listPrices.remove(row);
                llServices.removeView(row);
                recalc();
            }
        });

        llServices.addView(row);
        recalc();
    }

    /** سعر مختلف عن القايمة = سعر المريض ده بس (زي الويب) */
    void paintOverrideNote(View row) {
        TextView note = row.findViewById(R.id.tvNote);
        if (!money()) { note.setVisibility(View.GONE); return; }
        Double lp = listPrices.get(row);
        double list = lp == null ? 0 : lp;
        double now = U.num(((EditText) row.findViewById(R.id.etPrice)).getText().toString());
        if (list > 0 && Math.abs(now - list) > 0.001) {
            note.setText("سعر القايمة " + U.money(list) + " — ده سعر المريض ده بس");
            note.setVisibility(View.VISIBLE);
        } else {
            note.setVisibility(View.GONE);
        }
    }

    double gross() {
        double g = 0;
        for (int i = 0; i < llServices.getChildCount(); i++) {
            View row = llServices.getChildAt(i);
            g += U.num(((EditText) row.findViewById(R.id.etPrice)).getText().toString());
        }
        return U.round2(g);
    }

    void recalc() {
        if (!money()) return;
        double g = gross();
        double d = Math.max(0, U.num(etDiscount.getText().toString()));
        double net = Math.max(0, g - d);
        tvTotal.setText(U.money(net));
    }

    // ------------------------------------------------------------ الحفظ

    void save() {
        if (saving) return;
        if (!Store.can("book")) { U.toast(this, "مش ضمن صلاحياتك — الحجز صلاحية المدير"); return; }

        final List<Object> items = new ArrayList<>();
        List<String> names = new ArrayList<>();
        String firstSid = "";
        double g = 0;
        for (int i = 0; i < llServices.getChildCount(); i++) {
            View row = llServices.getChildAt(i);
            String nm = ((TextView) row.findViewById(R.id.tvName)).getText().toString().trim();
            if (nm.isEmpty()) continue;
            double pr = money() ? U.num(((EditText) row.findViewById(R.id.etPrice)).getText().toString()) : 0;
            String sid = row.getTag() == null ? "" : String.valueOf(row.getTag());
            Map<String, Object> it = new LinkedHashMap<>();
            it.put("serviceId", sid);
            it.put("name", nm);
            it.put("price", U.round2(pr));
            items.add(it);
            names.add(nm);
            g += pr;
            if (firstSid.isEmpty() && !sid.isEmpty()) firstSid = sid;
        }

        final String newName = etNewName.getText().toString().trim();
        if (pickedPid == null && newName.isEmpty()) {
            U.toast(this, "اختار مريض أو اكتب اسم مريض جديد");
            return;
        }

        double disc = money() ? Math.max(0, U.num(etDiscount.getText().toString())) : 0;
        double net = U.round2(Math.max(0, g - disc));

        final Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("items", items);
        rec.put("discount", U.round2(disc));
        rec.put("serviceId", firstSid);
        StringBuilder sn = new StringBuilder();
        for (String n : names) { if (sn.length() > 0) sn.append(" + "); sn.append(n); }
        rec.put("serviceName", sn.toString());
        rec.put("price", net);
        rec.put("date", date);
        rec.put("time", time);
        rec.put("notes", etNotes.getText().toString().trim());

        saving = true;

        if (bookingId != null) {
            if (pickedPid != null) {
                rec.put("patientId", pickedPid);
                Map<String, Object> p = Store.patient(pickedPid);
                rec.put("patientName", p == null ? "" : U.s(p, "name"));
                rec.put("phone", p == null ? "" : U.s(p, "phone"));
                syncAddress(pickedPid);
            }
            Store.patch("bookings", bookingId, rec, new Store.After() {
                @Override public void done(boolean ok, String error) {
                    saving = false;
                    if (!ok) { U.toast(BookingFormActivity.this, "التعديل متحفظش: " + error); return; }
                    U.toast(BookingFormActivity.this, "الحجز اتعدل");
                    finish();
                }
            });
            return;
        }

        if (pickedPid != null) {
            Map<String, Object> p = Store.patient(pickedPid);
            rec.put("patientId", pickedPid);
            rec.put("patientName", p == null ? "" : U.s(p, "name"));
            rec.put("phone", p == null ? "" : U.s(p, "phone"));
            syncAddress(pickedPid);
            createBooking(rec);
        } else {
            final String phone = etNewPhone.getText().toString().trim();
            final String addr = etAddress.getText().toString().trim();
            Map<String, Object> pat = new LinkedHashMap<>();
            pat.put("name", newName);
            pat.put("phone", phone);
            pat.put("address", addr);
            pat.put("notes", "");
            pat.put("createdAt", U.isoNow());
            final String pid = U.newId("pat");
            Store.create("patients", pid, pat, new Store.After() {
                @Override public void done(boolean ok, String error) {
                    if (!ok) {
                        saving = false;
                        U.toast(BookingFormActivity.this, "المريض متسجلش: " + error);
                        return;
                    }
                    pickedPid = pid;
                    rec.put("patientId", pid);
                    rec.put("patientName", newName);
                    rec.put("phone", phone);
                    createBooking(rec);
                }
            });
        }
    }

    /** لو العنوان اتغيّر في الحجز، بيتحدّث في ملف المريض كمان — زي الويب */
    void syncAddress(String pid) {
        String addr = etAddress.getText().toString().trim();
        if (addr.isEmpty()) return;
        Map<String, Object> p = Store.patient(pid);
        if (p == null || addr.equals(U.s(p, "address"))) return;
        Map<String, Object> patch = new LinkedHashMap<>();
        patch.put("address", addr);
        Store.patch("patients", pid, patch, null);
    }

    void createBooking(final Map<String, Object> rec) {
        rec.put("status", "booked");
        rec.put("createdAt", U.isoNow());
        rec.put("by", Store.myName());
        final String bid = U.newId("bk");
        Store.create("bookings", bid, rec, new Store.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) {
                    saving = false;
                    U.toast(BookingFormActivity.this, "الحجز متسجلش: " + error);
                    return;
                }
                saveFollowup(bid);
            }
        });
    }

    /** متابعة اختيارية مع الحجز: نفس مستند followups بتاع الويب */
    void saveFollowup(final String bid) {
        if (fuDays <= 0 || fuDate.isEmpty() || pickedPid == null) {
            saving = false;
            U.toast(this, "الحجز اتسجل");
            finish();
            return;
        }
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("patientId", pickedPid);
        f.put("date", fuDate);
        f.put("note", "");
        f.put("everyDays", fuDays);
        f.put("done", false);
        f.put("cancelled", false);
        f.put("createdAt", U.isoNow());
        Store.create("followups", U.newId("fu"), f, new Store.After() {
            @Override public void done(boolean ok, String error) {
                saving = false;
                U.toast(BookingFormActivity.this, ok
                        ? "الحجز اتسجل + متابعة " + U.dmy(fuDate)
                        : "الحجز اتسجل — المتابعة متسجلتش: " + error);
                finish();
            }
        });
    }
}
