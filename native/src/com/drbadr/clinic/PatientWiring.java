package com.drbadr.clinic;

import android.app.Activity;
import android.content.DialogInterface;
import android.graphics.Bitmap;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * يوصّل شاشة ملف المريض (PatientActivity) بالمخزن وبأزرار التطبيق.
 * كل زرار ظاهر في الشاشة لازم يوصل لحاجة — مفيش زرار فاضي.
 */
public final class PatientWiring {

    private PatientWiring() {
    }

    /** بيتنادى من onCreate بتاع الشاشة، والـdataSource مرة واحدة من الشل */
    public static void installSource() {
        if (PatientActivity.dataSource != null) return;
        PatientActivity.dataSource = new PatientActivity.DataSource() {
            @Override public PatientActivity.PatientData load(String id) {
                return new PatientStoreData(id, null);
            }
        };
    }

    public static void bind(final Activity a) {
        installSource();
        PatientActivity.listener = new PatientActivity.ListenerAdapter() {
            @Override public void backToPatients() { a.finish(); }

            @Override public void addVisit(final String pid) {
                VisitDlg.addVisit(a, pid, refresh(a));
            }

            @Override public void addPayment(final String pid) {
                Dlg.payment(a, pid, refresh(a));
            }

            @Override public void addDiscount(final String pid) {
                VisitDlg.addDiscount(a, pid, refresh(a));
            }

            @Override public void editMoney(final String pid) {
                // تعديل الفلوس = كل زيارة ودفعة وخصم على حدة (قبل كده كان بيفتح الأحدث بس)
                final List<Map<String, Object>> visits = Store.visitsOf(pid);
                final List<Map<String, Object>> pays = Store.paymentsOf(pid);
                final List<Map<String, Object>> discs = Store.discountsOf(pid);
                if (visits.isEmpty() && pays.isEmpty() && discs.isEmpty()) {
                    U.toast(a, "مفيش حركات فلوس تتعدل");
                    return;
                }
                List<String> labels = new ArrayList<>();
                final List<String> colls = new ArrayList<>();
                final List<Map<String, Object>> recs = new ArrayList<>();
                for (Map<String, Object> v : visits) {
                    labels.add("زيارة · " + U.dmy(U.s(v, "date")) + " · " + U.money(U.n(v, "price"))
                            + (U.s(v, "serviceName").isEmpty() ? "" : " · " + U.s(v, "serviceName")));
                    colls.add("visits");
                    recs.add(v);
                }
                for (Map<String, Object> p : pays) {
                    labels.add("دفعة · " + U.dmy(U.s(p, "date")) + " · " + U.money(U.n(p, "amount")));
                    colls.add("payments");
                    recs.add(p);
                }
                for (Map<String, Object> d0 : discs) {
                    labels.add("خصم · " + U.dmy(U.s(d0, "date")) + " · " + U.money(U.n(d0, "amount")));
                    colls.add("discounts");
                    recs.add(d0);
                }
                new Sheet.Builder(a)
                        .setTitle("اختار الحركة تعدّلها")
                        .setItems(labels.toArray(new String[0]), new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int which) {
                                VisitDlg.editMovement(a, colls.get(which), recs.get(which), refresh(a));
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }

            @Override public void addFollowUp(final String pid) {
                if (a instanceof MainActivity) {
                    ((MainActivity) a).followupsTab.followupDialog(pid, null);
                } else {
                    U.toast(a, "المتابعة بتتظبط من تاب المتابعات");
                }
            }

            @Override public void newPrescription(String pid) { RxActivity.openNew(a, pid); }

            @Override public void editPatient(String pid) {
                PatientDialog.show(a, pid, new PatientDialog.Listener() {
                    @Override public void onSaved(String id, boolean isNew) { refresh(a).run(); }
                });
            }

            @Override public void deletePatient(final String pid) {
                // الكلام بيقول بالظبط إيه اللي هيتمسح، بأعداد من السجلات — مش كلمة عامة
                int visits = Store.visitsOf(pid).size();
                int pays = Store.paymentsOf(pid).size();
                int fus = 0;
                for (Map<String, Object> f : Store.get("followups")) if (pid.equals(U.s(f, "patientId"))) fus++;
                int rxs = 0;
                for (Map<String, Object> r : Store.get("prescriptions")) if (pid.equals(U.s(r, "patientId"))) rxs++;
                int books = 0;
                for (Map<String, Object> b : Store.get("bookings")) if (pid.equals(U.s(b, "patientId"))) books++;
                int discs = Store.discountsOf(pid).size();
                new Sheet.Builder(a)
                        .setMessage("تمسح ملف " + Store.patientName(pid) + " بالكامل؟\n\n"
                                + visits + " زيارة · " + pays + " دفعة · " + books + " حجز · "
                                + fus + " متابعة · " + rxs + " روشتة · " + discs + " خصم.\n\n"
                                + "ده نهائي ومش بيترجع.")
                        .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface d, int w) {
                                Store.removePatientDeep(pid, new Store.After() {
                                    @Override public void done(boolean ok, String error) {
                                        // مفيش «اتمسح» غير لما كل حاجة تتمسح فعلًا
                                        if (!ok) { U.toast(a, "الملف ماتمسحش بالكامل — " + error); return; }
                                        U.toast(a, error.isEmpty() ? "الملف اتمسح"
                                                : "الملف اتمسح من الجهاز — و" + error);
                                        a.finish();
                                    }
                                });
                            }
                        })
                        .setNegativeButton("إلغاء", null)
                        .show();
            }

            @Override public void openWhatsApp(String pid, String phone) {
                Map<String, Object> p = Store.patient(pid);
                Wa.open(a, phone, "أهلاً " + U.s(p, "name") + "، عيادة " + U.s(Store.clinic, "name") + " 👋", true);
            }

            @Override public void editDiscount(String discountId, String pid) {
                Map<String, Object> rec = null;
                for (Map<String, Object> d : Store.discountsOf(pid)) {
                    if (discountId.equals(U.s(d, "id"))) { rec = d; break; }
                }
                if (rec == null) { U.toast(a, "الخصم مش موجود"); return; }
                VisitDlg.editMovement(a, "discounts", rec, refresh(a));
            }

            @Override public void deleteVisit(final String visitId) { confirmDeleteVisit(a, visitId); }
            @Override public void deletePayment(final String paymentId) { confirmDelete(a, "payments", paymentId, "الدفعة"); }
            @Override public void deleteDiscount(final String discountId) { confirmDelete(a, "discounts", discountId, "الخصم"); }

            @Override public void printPrescription(String rxId) {
                Map<String, Object> rx = RxRepo.find(rxId);
                if (rx == null) { U.toast(a, "الروشتة مش موجودة"); return; }
                Map<String, Object> p = Store.patient(U.s(rx, "patientId"));
                if (p == null) { p = new LinkedHashMap<>(); p.put("name", U.s(rx, "patientName")); }
                final Map<String, Object> patient = p;
                final String who = U.s(rx, "patientName");
                U.toast(a, "بيجهز الروشتة…");
                RxPaper.renderAsync(a, rx, patient, new RxPaper.Pages() {
                    @Override public void done(List<Bitmap> pages, String error) {
                        if (error != null) { U.toast(a, error); return; }
                        RxPrint.print(a, "روشتة " + who, pages);
                    }
                });
            }

            @Override public void openPrescription(String rxId) { RxActivity.open(a, rxId); }
        };
    }

    /** حذف زيارة: لو فيه دفعات مربوطة بيها، بنقول كام وبإجمالي كام، وبنخليه يختار. */
    static void confirmDeleteVisit(final Activity a, final String id) {
        int n = 0;
        double total = 0;
        for (Map<String, Object> p : Store.get("payments")) {
            if (id.equals(U.s(p, "visitId"))) { n++; total += U.n(p, "amount"); }
        }
        if (n == 0) { confirmDelete(a, "visits", id, "الزيارة"); return; }
        new Sheet.Builder(a)
                .setTitle("حذف الزيارة")
                .setMessage("فيه " + n + " دفعة متسجلة على الزيارة دي بإجمالي " + U.money(total) + ".\n\n"
                        + "«امسح الزيارة والدفعات» بيشيلهم معاها. «امسح الزيارة واسيب الدفعات» بيسيبهم في حساب المريض من غير ما يبقوا مربوطين بزيارة.")
                .setPositiveButton("امسح الزيارة والدفعات", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        for (Map<String, Object> p : new java.util.ArrayList<>(Store.get("payments"))) {
                            if (id.equals(U.s(p, "visitId"))) Store.remove("payments", U.s(p, "id"), null);
                        }
                        Store.remove("visits", id, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "ماتمسحتش: " + error); return; }
                                if (a instanceof PatientActivity) ((PatientActivity) a).recreate();
                            }
                        });
                    }
                })
                .setNeutralButton("امسح الزيارة واسيب الدفعات", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        for (Map<String, Object> p : new java.util.ArrayList<>(Store.get("payments"))) {
                            if (id.equals(U.s(p, "visitId"))) {
                                Map<String, Object> patch = new LinkedHashMap<>();
                                patch.put("visitId", "");
                                Store.patch("payments", U.s(p, "id"), patch, null);
                            }
                        }
                        Store.remove("visits", id, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "ماتمسحتش: " + error); return; }
                                if (a instanceof PatientActivity) ((PatientActivity) a).recreate();
                            }
                        });
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    static void confirmDelete(final Activity a, final String coll, final String id, String what) {
        new Sheet.Builder(a)
                .setMessage("تمسح " + what + " دي؟")
                .setPositiveButton("امسح", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface d, int w) {
                        Store.remove(coll, id, new Store.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(a, "ماتمسحش: " + error); return; }
                                if (a instanceof PatientActivity) ((PatientActivity) a).recreate();
                            }
                        });
                    }
                })
                .setNegativeButton("إلغاء", null)
                .show();
    }

    static Runnable refresh(final Activity a) {
        return new Runnable() {
            @Override public void run() {
                if (a instanceof PatientActivity) ((PatientActivity) a).recreate();
            }
        };
    }
}
