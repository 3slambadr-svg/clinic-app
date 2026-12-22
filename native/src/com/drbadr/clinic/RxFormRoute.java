package com.drbadr.clinic;

import android.app.Activity;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * شاشة «الروشتة» بشكل الصفحة (RxPage) موصولة بالمخزن — جديدة أو تعديل.
 * الحفظ والطباعة والواتساب هنا، والشاشة نفسها بترسم بس.
 */
public class RxFormRoute extends Tab {

    private final Activity a;
    private View root;

    /** "" = روشتة جديدة */
    private final String rxId;
    private final String patientId;

    RxFormRoute(MainActivity host) {
        this(host, "", "");
    }

    RxFormRoute(MainActivity host, String rxId, String patientId) {
        super(host);
        this.a = host;
        this.rxId = rxId == null ? "" : rxId;
        this.patientId = patientId == null ? "" : patientId;
    }

    private Map<String, Object> rec() {
        if (rxId.isEmpty()) return null;
        return RxRepo.find(rxId);
    }

    /* ── البيانات ─────────────────────────────────────────────────────────────────────────── */

    private final class FormData implements RxPage.Data {
        private final Map<String, Object> r = rec();

        @Override public String rxId() { return rxId; }

        @Override public String patientId() {
            String pid = r == null ? "" : U.s(r, "patientId");
            return pid.isEmpty() ? patientId : pid;
        }

        @Override public String patientName() {
            String nm = r == null ? "" : U.s(r, "patientName");
            if (!nm.isEmpty()) return nm;
            return patientId.isEmpty() ? "" : Store.patientName(patientId);
        }

        @Override public String dateIso() {
            String d = r == null ? "" : U.s(r, "date");
            return d.isEmpty() ? U.todayISO() : d;
        }

        @Override public List<RxPage.Item> items() {
            List<RxPage.Item> out = new ArrayList<>();
            if (r == null) return out;
            Object list = r.get("items");
            if (!(list instanceof List)) return out;
            for (Object o : (List<?>) list) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked") final Map<String, Object> m = (Map<String, Object>) o;
                out.add(new RxPage.Item() {
                    @Override public String name() { return U.s(m, "name"); }
                    @Override public String dose() { return U.s(m, "dose"); }
                });
            }
            return out;
        }

        @Override public String notes() { return r == null ? "" : U.s(r, "notes"); }

        @Override public List<RxPage.Patient> patients() {
            List<RxPage.Patient> out = new ArrayList<>();
            for (final Map<String, Object> p : Store.patientsSorted()) {
                out.add(new RxPage.Patient() {
                    @Override public String id() { return U.s(p, "id"); }
                    @Override public String name() { return U.s(p, "name"); }
                    @Override public String phone() { return U.s(p, "phone"); }
                    @Override public double balance() { return Store.balance(U.s(p, "id")); }
                });
            }
            return out;
        }

        @Override public List<RxPage.Drug> drugs() {
            List<RxPage.Drug> out = new ArrayList<>();
            List<String> names = RxRepo.drugNames();
            for (final String n : names) {
                out.add(new RxPage.Drug() {
                    @Override public String name() { return n; }
                    @Override public String dose() { return RxRepo.drugDose(n); }
                });
            }
            return out;
        }
    }

    /* ── الأزرار ──────────────────────────────────────────────────────────────────────────── */

    private final class FormActions implements RxPage.Actions {

        @Override public void onBack() {
            host.select(MainActivity.T_RX);
        }

        @Override public void onSave(RxPage.Draft d) {
            final String id = d.rxId.isEmpty() ? U.newId("rx") : d.rxId;
            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("patientId", d.patientId);
            rec.put("patientName", d.patientName);
            rec.put("date", d.dateIso);
            rec.put("notes", d.notes);
            List<Map<String, Object>> items = new ArrayList<>();
            for (RxPage.Item it : d.items) {
                if (it.name() == null || it.name().trim().isEmpty()) continue;
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", it.name().trim());
                m.put("dose", it.dose() == null ? "" : it.dose().trim());
                items.add(m);
            }
            rec.put("items", items);
            if (rxId.isEmpty()) rec.put("createdAt", U.isoNow());

            RxRepo.save(id, rec, new RxRepo.After() {
                @Override public void done(boolean ok, String error) {
                    if (!ok) { U.toast(a, "الروشتة ماتحفظتش: " + error); return; }
                    U.toast(a, "الروشتة اتحفظت");
                    host.select(MainActivity.T_RX);
                }
            });
        }

        @Override public void onPrint(String id) { printRx(id); }

        @Override public void onWhatsAppImage(String id) { shareImage(id); }

        @Override public void onWhatsAppText(String id) { shareText(id); }

        @Override public void onAddDrug(String name) {
            List<Map<String, Object>> one = new ArrayList<>();
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("name", name);
            d.put("dose", "");
            one.add(d);
            RxRepo.rememberDrugs(one);
            U.toast(a, "اتضاف لقائمة الأدوية");
        }
    }

    /* ── الطباعة والمشاركة ──────────────────────────────────────────────────────────────── */

    private void printRx(String id) {
        Map<String, Object> r = RxRepo.find(id);
        if (r == null) return;
        Map<String, Object> p = Store.patient(U.s(r, "patientId"));
        RxPaper.renderAsync(a, r, p, new RxPaper.Pages() {
            @Override public void done(List<android.graphics.Bitmap> pages, String error) {
                if (error != null || pages == null) { U.toast(a, "الطباعة مش اشتغلت"); return; }
                RxPrint.print(a, "روشتة", pages);
            }
        });
    }

    private void shareImage(String id) {
        Map<String, Object> r = RxRepo.find(id);
        if (r == null) return;
        final Map<String, Object> p = Store.patient(U.s(r, "patientId"));
        RxPaper.renderAsync(a, r, p, new RxPaper.Pages() {
            @Override public void done(List<android.graphics.Bitmap> pages, String error) {
                if (error != null || pages == null) { U.toast(a, "الصورة مش اتجهزت"); return; }
                try {
                    RxShare.sendWhatsApp(a, p, RxShare.writeFiles(a,
                            U.s(p, "name"), pages));
                } catch (Exception e) {
                    U.toast(a, "المشاركة مش اشتغلت");
                }
            }
        });
    }

    private void shareText(String id) {
        Map<String, Object> r = RxRepo.find(id);
        if (r == null) return;
        Map<String, Object> p = Store.patient(U.s(r, "patientId"));
        Wa.open(a, U.s(p, "phone"), waText(r, p), true);
    }

    /** نص الروشتة على واتساب — زي ما الصفحة بتبعت النص. */
    static String waText(Map<String, Object> r, Map<String, Object> p) {
        StringBuilder sb = new StringBuilder();
        sb.append("روشتة ").append(U.s(Store.clinic, "name")).append("\n");
        sb.append("المريض: ").append(U.s(p, "name")).append("\n");
        sb.append("التاريخ: ").append(U.dmy(U.s(r, "date"))).append("\n\n");
        Object list = r.get("items");
        if (list instanceof List) {
            for (Object o : (List<?>) list) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
                String n = U.s(m, "name");
                if (n.isEmpty()) continue;
                sb.append("• ").append(n);
                String dose = U.s(m, "dose");
                if (!dose.isEmpty()) sb.append(" — ").append(dose);
                sb.append("\n");
            }
        }
        String notes = U.s(r, "notes");
        if (!notes.isEmpty()) sb.append("\nملاحظات: ").append(notes);
        return sb.toString();
    }

    /* ── التاب ───────────────────────────────────────────────────────────────────────────── */

    @Override
    public View build() {
        if (root != null) return root;
        root = U.scroll(a, RxPage.create(a, new FormData(), new FormActions(), Skin.dark));
        return root;
    }

    @Override
    public void update() {
        root = U.scroll(a, RxPage.create(a, new FormData(), new FormActions(), Skin.dark));
        host.showTabContent(root);
    }
}
