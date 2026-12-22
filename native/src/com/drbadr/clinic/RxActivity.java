package com.drbadr.clinic;

import android.app.Activity;
import android.app.DatePickerDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * شاشة كتابة/تعديل الروشتة.
 *
 * المريض والتاريخ والأدوية والملاحظات، وبعد كده: معاينة، طباعة (A4 من خدمة طباعة أندرويد)،
 * وإرسال على واتساب لرقم المريض اللي في ملفه — والاتنين بيطلعوا نفس الصورة اللي اترسمت.
 * الحفظ بيروح على نفس مجموعة الويب (prescriptions) فالصفحة والتطبيق بيشوفوا بعض.
 */
public class RxActivity extends BaseActivity {

    public static void openNew(Context c) {
        Intent i = new Intent(c, RxActivity.class);
        c.startActivity(i);
    }

    public static void openNew(Context c, String patientId) {
        Intent i = new Intent(c, RxActivity.class);
        i.putExtra("pid", patientId);
        c.startActivity(i);
    }

    public static void open(Context c, String rxId) {
        Intent i = new Intent(c, RxActivity.class);
        i.putExtra("rx", rxId);
        c.startActivity(i);
    }

    String id = "";             // فاضي = روشتة جديدة
    String patientId = "";
    String date = U.todayISO();
    Map<String, Object> current;   // آخر نسخة من اللي في الشاشة (الطباعة والإرسال بيعتمدوا عليها)

    Button btnPatient, btnDate;
    LinearLayout items;
    EditText etNotes;
    TextView tvTitle;
    ImageView btnDel;

    @Override
    protected void onCreate(Bundle b) {
        Skin.applySaved(this);   // الوضع الليلي قبل أي رسم
        Skin.statusBar(this);
        super.onCreate(b);
        setContentView(R.layout.activity_rx);
        ShellChrome.wrap(this, MainActivity.T_RX);

        tvTitle = findViewById(R.id.tvTitle);
        btnPatient = findViewById(R.id.btnPatient);
        btnDate = findViewById(R.id.btnDate);
        items = findViewById(R.id.items);
        etNotes = findViewById(R.id.etNotes);
        btnDel = findViewById(R.id.btnDel);

        findViewById(R.id.btnBack).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        btnPatient.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickPatient(); }
        });
        btnDate.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { pickDate(); }
        });
        findViewById(R.id.btnAddDrug).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                addItem("", "");
                View last = items.getChildAt(items.getChildCount() - 1);
                if (last != null) last.findViewById(R.id.etDrug).requestFocus();
            }
        });
        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { save(null); }
        });
        findViewById(R.id.btnPreview).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { preview(); }
        });
        findViewById(R.id.btnPrint).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { print(); }
        });
        findViewById(R.id.btnWa).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { whatsapp(); }
        });
        btnDel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { confirmDelete(); }
        });

        paintDate();

        Intent in = getIntent();
        String rxId = in == null ? null : in.getStringExtra("rx");
        String pid = in == null ? null : in.getStringExtra("pid");

        if (rxId != null && !rxId.isEmpty()) {
            Map<String, Object> rx = RxRepo.find(rxId);
            if (rx != null) load(rx);
            else openFromCloud(rxId);
        } else {
            tvTitle.setText("روشتة جديدة");
            if (pid != null && !pid.isEmpty()) {
                patientId = pid;
                paintPatient();
            }
            addItem("", "");
        }

        // قايمة الأدوية السريعة بتحتاج تحميل — بتيجي مع نفس قراءة الروشتات
        if (!RxRepo.loaded()) {
            RxRepo.load(false, new Runnable() {
                @Override public void run() { refreshDrugLists(); }
            });
        }
    }

    // ------------------------------------------------------------ تحميل روشتة محفوظة

    void openFromCloud(final String rxId) {
        U.toast(this, "بيحمّل الروشتة…");
        RxRepo.load(true, new Runnable() {
            @Override public void run() {
                Map<String, Object> rx = RxRepo.find(rxId);
                if (rx == null) {
                    U.toast(RxActivity.this, RxRepo.error().isEmpty()
                            ? "الروشتة مش موجودة"
                            : "مش قادر أحمّل الروشتة: " + RxRepo.error());
                    finish();
                    return;
                }
                load(rx);
            }
        });
    }

    void load(Map<String, Object> rx) {
        id = U.s(rx, "id");
        patientId = U.s(rx, "patientId");
        date = U.s(rx, "date");
        if (date.isEmpty()) date = U.todayISO();
        etNotes.setText(U.s(rx, "notes"));

        tvTitle.setText("روشتة " + U.s(rx, "patientName"));
        paintPatient();
        paintDate();

        items.removeAllViews();
        List<Map<String, Object>> its = RxPaper.itemsOf(rx);
        for (Map<String, Object> it : its) addItem(U.s(it, "name"), U.s(it, "dose"));
        if (its.isEmpty()) addItem("", "");

        btnDel.setVisibility(Store.can("delete") ? View.VISIBLE : View.GONE);
    }

    void paintPatient() {
        String n = Store.patientName(patientId);
        if (n.isEmpty() && id != null && !id.isEmpty()) {
            // المرضى ممكن لسه ما اتحمّلوش — نعرض الاسم المحفوظ في الروشتة نفسها
            Map<String, Object> rx = RxRepo.find(id);
            if (rx != null) n = U.s(rx, "patientName");
        }
        btnPatient.setText(n.isEmpty() ? "اختار المريض" : n);
    }

    void paintDate() {
        btnDate.setText(U.dmy(date));
    }

    // ------------------------------------------------------------ المريض والتاريخ

    void pickPatient() {
        Dlg.pickPatient(this, new Dlg.Picked() {
            @Override public void onPick(String pid) {
                patientId = pid;
                paintPatient();
            }
        });
    }

    void pickDate() {
        int[] y = Dlg.ymd(date);
        new DatePickerDialog(this, new DatePickerDialog.OnDateSetListener() {
            @Override public void onDateSet(android.widget.DatePicker dp, int yy, int mm, int dd) {
                date = yy + "-" + U.two(mm + 1) + "-" + U.two(dd);
                paintDate();
            }
        }, y[0], y[1], y[2]).show();
    }

    // ------------------------------------------------------------ الأدوية

    View addItem(String name, String dose) {
        final View row = getLayoutInflater().inflate(R.layout.item_rx_line, items, false);
        final AutoCompleteTextView etDrug = row.findViewById(R.id.etDrug);
        final EditText etDose = row.findViewById(R.id.etDose);
        etDrug.setText(name);
        etDose.setText(dose);

        ArrayAdapter<String> ad = new ArrayAdapter<>(this,
                android.R.layout.simple_dropdown_item_1line, RxRepo.drugNames());
        etDrug.setAdapter(ad);
        etDrug.setThreshold(1);
        etDrug.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> p, View v, int pos, long i) {
                Object o = p.getItemAtPosition(pos);
                if (!(o instanceof String)) return;
                String d = RxRepo.drugDose((String) o);
                if (!d.isEmpty() && etDose.getText().toString().trim().isEmpty()) etDose.setText(d);
            }
        });

        row.findViewById(R.id.btnDelDrug).setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                items.removeView(row);
                if (items.getChildCount() == 0) addItem("", "");
            }
        });

        items.addView(row);
        return row;
    }

    /** لما قايمة الأدوية توصل من السحابة: بنحدّث اقتراحات كل السطور المفتوحة */
    void refreshDrugLists() {
        if (items == null) return;
        List<String> names = RxRepo.drugNames();
        for (int i = 0; i < items.getChildCount(); i++) {
            View row = items.getChildAt(i);
            AutoCompleteTextView et = row.findViewById(R.id.etDrug);
            if (et != null) {
                et.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_dropdown_item_1line, names));
                et.setThreshold(1);
            }
        }
    }

    /** بيجمع اللي في الشاشة في مستند روشتة — أو null لو ناقص حاجة */
    Map<String, Object> collect() {
        if (patientId == null || patientId.isEmpty()) {
            U.toast(this, "اختار المريض");
            return null;
        }
        List<Map<String, Object>> its = new ArrayList<>();
        for (int i = 0; i < items.getChildCount(); i++) {
            View row = items.getChildAt(i);
            String nm = ((EditText) row.findViewById(R.id.etDrug)).getText().toString().trim();
            String ds = ((EditText) row.findViewById(R.id.etDose)).getText().toString().trim();
            if (nm.isEmpty()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", nm);
            m.put("dose", ds);
            its.add(m);
        }
        if (its.isEmpty()) {
            U.toast(this, "ضيف دوا واحد على الأقل");
            return null;
        }
        Map<String, Object> rec = new LinkedHashMap<>();
        rec.put("patientId", patientId);
        rec.put("patientName", Store.patientName(patientId));
        rec.put("date", date);
        rec.put("items", its);
        rec.put("notes", etNotes.getText().toString().trim());
        return rec;
    }

    // ------------------------------------------------------------ الحفظ

    void save(final Runnable after) {
        if (!Store.can("prescribe")) {
            U.toast(this, "كتابة الروشتات مش من صلاحيات الحساب ده");
            return;
        }
        final Map<String, Object> rec = collect();
        if (rec == null) return;

        final boolean isNew = id == null || id.isEmpty();
        final String useId = isNew ? U.newId("rx") : id;
        RxRepo.save(useId, rec, new RxRepo.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) {
                    U.toast(RxActivity.this, "الروشتة متحفظتش: " + error);
                    return;
                }
                id = useId;
                U.toast(RxActivity.this, isNew ? "الروشتة اتحفظت" : "التعديلات اتحفظت");
                if (isNew) {
                    tvTitle.setText("روشتة " + U.s(rec, "patientName"));
                    btnDel.setVisibility(Store.can("delete") ? View.VISIBLE : View.GONE);
                }
                RxRepo.rememberDrugs(RxPaper.itemsOf(rec));
                if (after != null) after.run();
            }
        });
    }

    /** بيجهز الروشتة للطباعة/الإرسال: بيستخدم اللي في الشاشة، ولو مش محفوظة بيحفظها الأول */
    interface Ready { void ready(Map<String, Object> rx); }

    void withRecord(final Ready cb) {
        final Map<String, Object> rec = collect();
        if (rec == null) return;
        current = rec;
        if (id != null && !id.isEmpty()) {
            cb.ready(rec);
            return;
        }
        if (!Store.can("prescribe")) {
            // مساعد من غير صلاحية كتابة: يطبع/يبعت اللي في الشاشة من غير ما يحفظ
            cb.ready(rec);
            return;
        }
        save(new Runnable() {
            @Override public void run() { cb.ready(rec); }
        });
    }

    Map<String, Object> patientOf(Map<String, Object> rx) {
        Map<String, Object> p = Store.patient(U.s(rx, "patientId"));
        if (p != null) return p;
        p = new LinkedHashMap<>();
        p.put("name", U.s(rx, "patientName"));
        return p;
    }

    void render(final RxPaper.Pages cb) {
        withRecord(new Ready() {
            @Override public void ready(Map<String, Object> rx) {
                U.toast(RxActivity.this, "بيجهز الروشتة…");
                RxPaper.renderAsync(RxActivity.this, rx, patientOf(rx), cb);
            }
        });
    }

    // ------------------------------------------------------------ معاينة / طباعة / واتساب

    void preview() {
        render(new RxPaper.Pages() {
            @Override public void done(List<Bitmap> pages, String error) {
                if (error != null) { U.toast(RxActivity.this, error); return; }
                showPreview(pages);
            }
        });
    }

    void print() {
        render(new RxPaper.Pages() {
            @Override public void done(List<Bitmap> pages, String error) {
                if (error != null) { U.toast(RxActivity.this, error); return; }
                String nm = current == null ? "" : U.s(current, "patientName");
                RxPrint.print(RxActivity.this, "روشتة " + nm, pages);
            }
        });
    }

    void whatsapp() {
        render(new RxPaper.Pages() {
            @Override public void done(List<Bitmap> pages, String error) {
                if (error != null) { U.toast(RxActivity.this, error); return; }
                Map<String, Object> rx = current == null ? new LinkedHashMap<String, Object>() : current;
                Map<String, Object> patient = patientOf(rx);
                try {
                    List<android.net.Uri> uris = RxShare.writeFiles(RxActivity.this, U.s(patient, "name"), pages);
                    if (!RxShare.sendWhatsApp(RxActivity.this, patient, uris)) {
                        U.toast(RxActivity.this, "مفيش تطبيق يبعت عليه — نزّل واتساب");
                        return;
                    }
                    if (RxShare.waNumber(U.s(patient, "phone")).isEmpty()) {
                        U.toast(RxActivity.this, "المريض ملوش رقم في ملفه — اختار الشات بنفسك");
                    }
                } catch (Exception e) {
                    U.toast(RxActivity.this, "مش قادر أجهز الصورة: " + e.getMessage());
                }
            }
        });
    }

    void showPreview(final List<Bitmap> pages) {
        ScrollView sv = new ScrollView(this);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(this, 12), U.dp(this, 12), U.dp(this, 12), U.dp(this, 12));
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        sv.addView(box);

        int w = getResources().getDisplayMetrics().widthPixels - U.dp(this, 48);
        int h = Math.round(w * (float) RxPaper.H / (float) RxPaper.W);
        for (Bitmap bmp : pages) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setImageBitmap(bmp);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(w, h);
            lp.bottomMargin = U.dp(this, 8);
            box.addView(iv, lp);
        }

        // «نسخ» جوه المعاينة: بياخد الصفحة زي ما هي ويحطها في الحافظة
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView copy = Skin.button(this, "انسخ الروشتة", Skin.BTN_GHOST);
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    // نص مش صورة: الـURI من غير منح صلاحية قراءة كان هيتلصق فاضي
                    String txt = RxPaper.plainText(current);
                    android.content.ClipboardManager cm = (android.content.ClipboardManager)
                            getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("روشتة", txt));
                    U.toast(RxActivity.this, "الروشتة اتنسخت");
                } catch (Exception e) {
                    U.toast(RxActivity.this, "مش قادر أنسخ على الجهاز ده");
                }
            }
        });
        bar.addView(copy);
        box.addView(bar);

        new Sheet.Builder(this)
                .setTitle("الروشتة جاهزة")
                .setView(sv)
                .setPositiveButton("واتساب", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) { whatsapp(); }
                })
                .setNeutralButton("طباعة", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int i) { print(); }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    // ------------------------------------------------------------ حذف

    void confirmDelete() {
        if (id == null || id.isEmpty()) return;
        new Sheet.Builder(this)
                .setTitle("حذف الروشتة")
                .setMessage("تحذف الروشتة دي؟")
                .setPositiveButton("حذف", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        RxRepo.remove(id, new RxRepo.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(RxActivity.this, "متحذفتش: " + error); return; }
                                U.toast(RxActivity.this, "الروشتة اتمسحت");
                                finish();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }
}
