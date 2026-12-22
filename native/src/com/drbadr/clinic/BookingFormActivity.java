package com.drbadr.clinic;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.text.format.DateFormat;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class BookingFormActivity extends Activity {

    String pickedPid = null;
    String date = U.todayISO();
    String time = "16:00";

    TextView tvPatient, tvTotal;
    EditText etNewName, etNewPhone, etAddress, etDiscount, etNotes;
    LinearLayout llServices;
    Button btnDate, btnTime;
    boolean saving = false;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_booking_form);

        tvPatient = findViewById(R.id.tvPatient);
        tvTotal = findViewById(R.id.tvTotal);
        etNewName = findViewById(R.id.etNewName);
        etNewPhone = findViewById(R.id.etNewPhone);
        etAddress = findViewById(R.id.etAddress);
        etDiscount = findViewById(R.id.etDiscount);
        etNotes = findViewById(R.id.etNotes);
        llServices = findViewById(R.id.llServices);
        btnDate = findViewById(R.id.btnDate);
        btnTime = findViewById(R.id.btnTime);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });

        findViewById(R.id.btnPickPatient).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                Dlg.pickPatient(BookingFormActivity.this, new Dlg.Picked() {
                    @Override public void onPick(String pid) {
                        pickedPid = pid;
                        Map<String, Object> p = Store.patient(pid);
                        String nm = p == null ? "" : U.s(p, "name");
                        tvPatient.setVisibility(View.VISIBLE);
                        tvPatient.setText("المريض: " + nm);
                        etNewName.setText("");
                        etNewPhone.setText("");
                        etAddress.setText(p == null ? "" : U.s(p, "address"));
                    }
                });
            }
        });

        findViewById(R.id.btnAddService).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickService(); }
        });

        btnDate.setText(U.dmy(date));
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                int[] y = Dlg.ymd(date);
                new DatePickerDialog(BookingFormActivity.this, new DatePickerDialog.OnDateSetListener() {
                    @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                        date = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                        btnDate.setText(U.dmy(date));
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
                }, hh, mm, DateFormat.is24HourFormat(BookingFormActivity.this)).show();
            }
        });

        etDiscount.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { recalc(); }
        });

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(); }
        });

        recalc();
    }

    void pickService() {
        final List<Map<String, Object>> svcs = Store.servicesActive();
        final List<String> labels = new ArrayList<>();
        for (Map<String, Object> s : svcs) {
            labels.add(U.s(s, "name") + " · " + U.num0(U.n(s, "price")) + " ج.م");
        }
        labels.add("خدمة مخصصة (اكتب الاسم والسعر)");

        new AlertDialog.Builder(this)
                .setTitle("اختار الخدمة")
                .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int which) {
                        if (which == svcs.size()) {
                            customService();
                        } else {
                            Map<String, Object> s = svcs.get(which);
                            addRow(U.s(s, "id"), U.s(s, "name"), U.n(s, "price"));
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
        final EditText name = Dlg.field(this, "اسم الخدمة", "", box);
        final EditText price = Dlg.field(this, "السعر", "", box);
        price.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        new AlertDialog.Builder(this)
                .setTitle("خدمة مخصصة")
                .setView(box)
                .setPositiveButton("إضافة", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        String nm = name.getText().toString().trim();
                        if (nm.isEmpty()) return;
                        addRow("", nm, U.num(price.getText().toString()));
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    void addRow(String sid, String name, double price) {
        final View row = getLayoutInflater().inflate(R.layout.item_service_line, llServices, false);
        ((TextView) row.findViewById(R.id.tvName)).setText(name);
        final EditText etPrice = row.findViewById(R.id.etPrice);
        etPrice.setText(price == 0 ? "0" : String.valueOf((long) Math.round(price)));
        row.setTag(sid == null ? "" : sid);
        etPrice.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { recalc(); }
        });
        row.findViewById(R.id.btnDel).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                llServices.removeView(row);
                recalc();
            }
        });
        llServices.addView(row);
        recalc();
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
        double g = gross();
        double d = Math.max(0, U.num(etDiscount.getText().toString()));
        double net = Math.max(0, g - d);
        tvTotal.setText(U.money(net));
    }

    void save() {
        if (saving) return;
        List<Map<String, Object>> items = new ArrayList<>();
        double g = 0;
        List<String> names = new ArrayList<>();
        String firstSid = "";
        for (int i = 0; i < llServices.getChildCount(); i++) {
            View row = llServices.getChildAt(i);
            String nm = ((TextView) row.findViewById(R.id.tvName)).getText().toString().trim();
            double pr = U.num(((EditText) row.findViewById(R.id.etPrice)).getText().toString());
            if (nm.isEmpty()) continue;
            Map<String, Object> it = new LinkedHashMap<>();
            String sid = row.getTag() == null ? "" : String.valueOf(row.getTag());
            it.put("serviceId", sid);
            it.put("name", nm);
            it.put("price", pr);
            items.add(it);
            names.add(nm);
            g += pr;
            if (firstSid.isEmpty() && !sid.isEmpty()) firstSid = sid;
        }
        if (items.isEmpty()) { U.toast(this, "ضيف خدمة الأول"); return; }

        final String newName = etNewName.getText().toString().trim();
        if (pickedPid == null && newName.isEmpty()) { U.toast(this, "اختار مريض أو اكتب اسم مريض جديد"); return; }

        double disc = Math.max(0, U.num(etDiscount.getText().toString()));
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
        rec.put("status", "booked");
        rec.put("createdAt", U.isoNow());
        rec.put("by", Store.myName());

        saving = true;

        if (pickedPid != null) {
            Map<String, Object> p = Store.patient(pickedPid);
            rec.put("patientId", pickedPid);
            rec.put("patientName", p == null ? "" : U.s(p, "name"));
            rec.put("phone", p == null ? "" : U.s(p, "phone"));
            String addr = etAddress.getText().toString().trim();
            if (!addr.isEmpty() && p != null && !addr.equals(U.s(p, "address"))) {
                Map<String, Object> patch = new LinkedHashMap<>();
                patch.put("address", addr);
                Store.patch("patients", pickedPid, patch, null);
            }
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
                    rec.put("patientId", pid);
                    rec.put("patientName", newName);
                    rec.put("phone", phone);
                    createBooking(rec);
                }
            });
        }
    }

    void createBooking(final Map<String, Object> rec) {
        Store.create("bookings", U.newId("bk"), rec, new Store.After() {
            @Override public void done(boolean ok, String error) {
                saving = false;
                if (!ok) { U.toast(BookingFormActivity.this, "الحجز متسجلش: " + error); return; }
                U.toast(BookingFormActivity.this, "الحجز اتسجل");
                finish();
            }
        });
    }
}
