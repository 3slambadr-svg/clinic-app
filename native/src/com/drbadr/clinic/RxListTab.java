package com.drbadr.clinic;

import android.app.Activity;
import android.graphics.Bitmap;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * تاب الروشتات بالشكل الجديد: يلفّ PrescriptionsTab (نفس ترتيب صفحة الويب)
 * ويوصّله بـ RxRepo والروشتة نفسها (فتح / طباعة / حذف).
 */
public class RxListTab extends Tab {

    private final Activity a;
    private PrescriptionsTab ui;
    private View root;
    private boolean loading;

    public RxListTab(MainActivity host) {
        super(host);
        a = host;
    }

    /** صف الروشتة زي ما الشاشة عايزاه */
    private static final class Row implements PrescriptionsTab.Rx {
        final String id, patientName, dateIso, firstDrug;
        final int count;
        Row(Map<String, Object> m) {
            id = U.s(m, "id");
            String pn = U.s(m, "patientName");
            if (pn.isEmpty()) pn = Store.patientName(U.s(m, "patientId"));
            patientName = pn;
            dateIso = U.s(m, "date");
            List<Map<String, Object>> items = RxPaper.itemsOf(m);
            count = items.size();
            firstDrug = count > 0 ? U.s(items.get(0), "name") : null;
        }
        @Override public String id() { return id; }
        @Override public String patientName() { return patientName; }
        @Override public String dateIso() { return dateIso; }
        @Override public int drugCount() { return count; }
        @Override public String firstDrugName() { return firstDrug; }
    }

    @Override
    public View build() {
        if (root != null) return root;

        ui = new PrescriptionsTab(a, new PrescriptionsTab.Data() {
            @Override public List<PrescriptionsTab.Rx> prescriptions() {
                List<PrescriptionsTab.Rx> out = new ArrayList<>();
                for (Map<String, Object> m : RxRepo.all()) out.add(new Row(m));
                return out;
            }
            @Override public boolean canDelete() { return Store.can("prescribe"); }
        }, new PrescriptionsTab.Actions() {
            @Override public void onNewPrescription() {
                // شاشة الروشتة بشكل الصفحة (RxPage) بدل الشاشة القديمة
                host.showTabContent(new RxFormRoute(host).build());
            }
            @Override public void onOpenPrescription(String rxId) {
                host.showTabContent(new RxFormRoute(host, rxId, "").build());
            }
            @Override public void onPrintPrescription(String rxId) { printRx(rxId); }
            @Override public void onDeletePrescription(String rxId) {
                RxRepo.remove(rxId, new RxRepo.After() {
                    @Override public void done(boolean ok, String error) {
                        if (!ok && error != null) U.toast(a, error);
                        if (ui != null) ui.refresh();
                    }
                });
            }
        });

        root = ui.view();
        return root;
    }

    /** نفس مسار الطباعة القديم: رندر الروشتة كصورة بعدين PrintManager */
    private void printRx(String rxId) {
        Map<String, Object> rx = RxRepo.find(rxId);
        if (rx == null) { U.toast(a, "الروشتة مش موجودة"); return; }
        Map<String, Object> p = Store.patient(U.s(rx, "patientId"));
        if (p == null) {
            p = new java.util.LinkedHashMap<>();
            p.put("name", U.s(rx, "patientName"));
        }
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

    @Override
    public void update() {
        if (ui == null) build();
        if (loading) return;
        // التحميل مرة واحدة لما التاب يتفتح، وبعدها التحديث بيجي من الكاش
        if (RxRepo.loaded()) { ui.refresh(); return; }
        loading = true;
        RxRepo.load(false, new Runnable() {
            @Override public void run() {
                loading = false;
                if (ui != null) ui.refresh();
            }
        });
    }
}
