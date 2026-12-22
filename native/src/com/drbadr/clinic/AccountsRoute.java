package com.drbadr.clinic;

import android.app.Activity;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * شاشة «الحسابات والمديونيات» بشكل صفحة الويب (AccountsTab) موصولة بالمخزن وأزرار التطبيق.
 * نفس التاب بتاع الشريط السفلي، وبيتقفل على وضع «مدفوعات النهاردة» من كارت «محصّل النهاردة».
 */
public class AccountsRoute extends Tab {

    private final Activity a;
    private View root;

    /** state.accFilter === 'payments' في الصفحة */
    private boolean todayOnly = false;

    public AccountsRoute(MainActivity host) {
        super(host);
        a = host;
    }

    /** يفتح الشاشة على «مدفوعات النهاردة» — اللي بيعمله كارت «محصّل النهاردة» في الرئيسية */
    public void showTodayPayments() {
        todayOnly = true;
        update();
    }

    private void refresh() {
        update();
    }

    /* ── البيانات ─────────────────────────────────────────────────────────────────────────── */

    private final class AccData implements AccountsTab.Data, AccountsTab.TodayPayments {
        private final AccountsStoreData store = new AccountsStoreData();

        @Override public AccountsTab.Summary summary() { return store.summary(); }
        @Override public List<AccountsTab.LatePayer> latePayers() { return store.latePayers(); }
        @Override public List<AccountsTab.Balance> balances() { return store.balances(); }

        @Override public List<AccountsTab.TodayPayment> todayPayments() {
            String today = U.todayISO();
            List<Map<String, Object>> all = new ArrayList<>();
            for (Map<String, Object> p : Store.get("payments")) {
                if (today.equals(U.s(p, "date"))) all.add(p);
            }
            Collections.sort(all, new Comparator<Map<String, Object>>() {
                @Override public int compare(Map<String, Object> x, Map<String, Object> y) {
                    return U.s(y, "createdAt").compareTo(U.s(x, "createdAt"));
                }
            });
            List<AccountsTab.TodayPayment> out = new ArrayList<>();
            for (final Map<String, Object> p : all) {
                out.add(new AccountsTab.TodayPayment() {
                    @Override public String paymentId() { return U.s(p, "id"); }
                    @Override public String patientName() { return Store.patientName(U.s(p, "patientId")); }
                    @Override public String method() { return U.s(p, "method"); }
                    @Override public String note() { return U.s(p, "note"); }
                    @Override public long amount() { return Math.round(U.n(p, "amount")); }
                });
            }
            return out;
        }

        @Override public long todayTotal() {
            String today = U.todayISO();
            double sum = 0;
            for (Map<String, Object> p : Store.get("payments")) {
                if (today.equals(U.s(p, "date"))) sum += U.n(p, "amount");
            }
            return Math.round(sum);
        }

        @Override public boolean canDeletePayments() { return Store.can("delete"); }
    }

    /* ── الأزرار ──────────────────────────────────────────────────────────────────────────── */

    private final class AccListener implements AccountsTab.Listener, AccountsTab.AccountsActions {

        @Override public void onRecordPayment() {
            Dlg.pickPatient(a, new Dlg.Picked() {
                @Override public void onPick(String pid) {
                    Dlg.payment(a, pid, new Runnable() {
                        @Override public void run() { refresh(); }
                    });
                }
            });
        }

        /** نفس نص الصفحة: «أهلاً …، تذكير من …: فيه مبلغ N ج.م متبقي…» — الرقم بالقرش زي ما هو */
        @Override public void onWhatsApp(String patientId, String phone) {
            Map<String, Object> p = Store.patient(patientId);
            String name = p == null ? "" : U.s(p, "name");
            String clinic = U.s(Store.clinic, "name");
            String amount = U.money(Store.balance(patientId));
            String text = "أهلاً " + name + "، تذكير من " + clinic + ": فيه مبلغ " + amount
                    + " ج.م متبقي. لو حابب تحجز أو تسدد كلمنا. شكراً 🙏";
            Wa.open(a, phone, text, true);
        }

        @Override public void onPayment(String patientId) {
            Dlg.payment(a, patientId, new Runnable() {
                @Override public void run() { refresh(); }
            });
        }

        @Override public void onOpenFile(String patientId) {
            PatientActivity.open(a, patientId);
        }

        @Override public void onDeletePayment(final String paymentId) {
            Dlg.builder(a, "حذف الدفعة")
                    .setMessage("الدفعة هتتشال من الحساب. متأكد؟")
                    .setPositiveButton("احذف", new android.content.DialogInterface.OnClickListener() {
                        @Override public void onClick(android.content.DialogInterface d, int w) {
                            Store.remove("payments", paymentId, new Store.After() {
                                @Override public void done(boolean success, String error) {
                                    if (!success) { U.toast(a, "الحذف ماحصلش: " + error); return; }
                                    U.toast(a, "الدفعة اتشالت");
                                    refresh();
                                }
                            });
                        }
                    })
                    .setNegativeButton("إلغاء", null)
                    .show();
        }

        @Override public void onClearFilter() {
            todayOnly = false;
            update();
        }
    }

    /* ── التاب ───────────────────────────────────────────────────────────────────────────── */

    @Override
    public View build() {
        if (root != null) return root;
        root = U.scroll(a, AccountsTab.create(a, new AccData(), new AccListener(), Skin.dark, todayOnly));
        return root;
    }

    @Override
    public void update() {
        View fresh = U.scroll(a, AccountsTab.create(a, new AccData(), new AccListener(), Skin.dark, todayOnly));
        root = fresh;
        host.showTabContent(fresh);
    }
}
