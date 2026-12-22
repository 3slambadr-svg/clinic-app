package com.drbadr.clinic;

import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * قسم المستلزمات: النواقص لكل استور + حساب الاستور (كان عليا / دفعت / يتبقى)
 * + إرسال الطلب على واتساب + تعليم الصنف إنه وصل.
 * نفس منطق تطبيق الويب: الأصناف مش بتتشال لوحدها، وهو اللي بيأكد اللي وصل.
 * الفلوس ورا Store.can("accounts")، والتعديل ورا Store.can("expenses") — زي قواعد فايربيز.
 */
public class SuppliesView {

    private final MainActivity host;
    View root;
    LinearLayout col;

    public SuppliesView(MainActivity h) {
        host = h;
    }

    boolean canMoney() { return Store.can("accounts"); }
    boolean canEdit() { return Store.can("expenses"); }

    public View build() {
        if (root != null) return root;
        ScrollView sc = new ScrollView(host);
        col = new LinearLayout(host);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(U.dp(host, 12), U.dp(host, 8), U.dp(host, 12), U.dp(host, 70));
        sc.addView(col, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root = sc;
        return root;
    }

    public void update() {
        if (col == null) return;
        col.removeAllViews();

        if (!Sup.loaded) {
            TextView t = U.tv(host, Sup.loading ? "بيجيب المستلزمات من السحابة…" : "مفيش بيانات لسه",
                    13, 0xFF5C6B77, false);
            t.setPadding(U.dp(host, 6), U.dp(host, 14), U.dp(host, 6), 0);
            col.addView(t);
            if (!Sup.loading && Sup.err != null && !Sup.err.isEmpty()) {
                col.addView(U.tv(host, "مشكلة: " + Sup.err, 12, 0xFFD92D20, false));
            }
            return;
        }

        header();
        List<Map<String, Object>> stores = Sup.stores();
        if (stores.isEmpty()) {
            LinearLayout card = card();
            card.addView(U.tv(host, "مفيش استورات لسه", 14, 0xFF0F1B24, true));
            card.addView(U.tv(host, "ضيف استور (اسم + رقم واتساب) عشان الأصناف تتقسم عليه والطلب يتبعت له.",
                    12, 0xFF5C6B77, false));
            col.addView(card, cardLp());
        }
        for (Map<String, Object> s : stores) col.addView(storeCard(s), cardLp());
        arrivedCard();
    }

    // ------------------------------------------------------------ الهيدر

    void header() {
        LinearLayout card = card();

        int need = Sup.allPending().size();
        int ordered = Sup.ordered().size();
        int arrived = Sup.arrived().size();

        LinearLayout stats = new LinearLayout(host);
        stats.setOrientation(LinearLayout.HORIZONTAL);
        stats.addView(stat("مطلوب طلبه", String.valueOf(need), "من " + Sup.stores().size() + " استور"));
        stats.addView(stat("اتطلب", String.valueOf(ordered), "مستني يوصل"));
        stats.addView(stat("وصل", String.valueOf(arrived), arrived > 0 ? "في الآخر تحت" : "لسه"));
        card.addView(stats);

        TextView next = U.tv(host, "التنبيه الجاي: " + nextDueText(), 11, 0xFF5C6B77, false);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.topMargin = U.dp(host, 8);
        card.addView(next, nlp);

        LinearLayout btns = new LinearLayout(host);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.topMargin = U.dp(host, 8);
        card.addView(btns, blp);

        Button refresh = btn("تحديث المستلزمات من السحابة", false);
        LinearLayout.LayoutParams rlp2 = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, U.dp(host, 38));
        rlp2.topMargin = U.dp(host, 8);
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                U.toast(host, "بنجدد المستلزمات…");
                Sup.reload(new Runnable() {
                    @Override public void run() { update(); }
                });
            }
        });
        card.addView(refresh, rlp2);

        if (canEdit()) {
            Button add = btn("+ نقص جديد", true);
            add.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { newItemDialog(); }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(host, 42), 1);
            lp.setMarginEnd(U.dp(host, 6));
            btns.addView(add, lp);

            Button addStore = btn("+ استور", false);
            addStore.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { newStoreDialog(); }
            });
            btns.addView(addStore, new LinearLayout.LayoutParams(0, U.dp(host, 42), 1));
        } else {
            card.addView(U.tv(host, "تعديل المستلزمات محتاج صلاحية المصروفات — انت شايف القايمة بس.",
                    12, 0xFF5C6B77, false));
        }

        col.addView(card, cardLp());
    }

    LinearLayout stat(String label, String value, String hint) {
        LinearLayout v = new LinearLayout(host);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        v.setLayoutParams(lp);
        TextView val = U.tv(host, value, 20, 0xFF0F1B24, true);
        val.setGravity(Gravity.CENTER);
        TextView lbl = U.tv(host, label, 11, 0xFF5C6B77, false);
        lbl.setGravity(Gravity.CENTER);
        TextView h = U.tv(host, hint, 10, 0xFF5C6B77, false);
        h.setGravity(Gravity.CENTER);
        v.addView(val);
        v.addView(lbl);
        v.addView(h);
        return v;
    }

    // ------------------------------------------------------------ كارت الاستور

    View storeCard(final Map<String, Object> s) {
        final String sid = U.s(s, "id");
        LinearLayout card = card();

        LinearLayout titleRow = new LinearLayout(host);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = U.tv(host, U.s(s, "name"), 16, 0xFF0F1B24, true);
        titleRow.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView phone = U.tv(host, U.s(s, "phone"), 12, 0xFF5C6B77, false);
        phone.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        titleRow.addView(phone);
        card.addView(titleRow);

        if (canMoney()) {
            LinearLayout money = new LinearLayout(host);
            money.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            mlp.topMargin = U.dp(host, 6);
            money.addView(moneyBlock("كان عليا", Sup.storeOpening(sid), false));
            money.addView(moneyBlock("دفعت", Sup.storePaid(sid), false));
            money.addView(moneyBlock("يتبقى", Sup.storeLeft(sid), Sup.storeLeft(sid) > 0.001));
            card.addView(money, mlp);
        }

        List<Map<String, Object>> pending = Sup.pendingOfStore(sid);
        List<Map<String, Object>> items = Sup.itemsOfStore(sid, true);

        if (canEdit()) {
            if (!pending.isEmpty()) {
                LinearLayout row = new LinearLayout(host);
                row.setOrientation(LinearLayout.HORIZONTAL);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                rlp.topMargin = U.dp(host, 10);
                card.addView(row, rlp);

                Button send = btn("ابعت الطلب (" + pending.size() + ")", true);
                send.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { sendOrder(s); }
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, U.dp(host, 42), 1);
                lp.setMarginEnd(U.dp(host, 6));
                row.addView(send, lp);

                Button sent = btn("تم الإرسال", false);
                sent.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { markSent(s); }
                });
                row.addView(sent, new LinearLayout.LayoutParams(0, U.dp(host, 42), 1));

                Button all = btn("الكل وصل", false);
                all.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { allArrived(s); }
                });
                LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, U.dp(host, 40));
                alp.topMargin = U.dp(host, 6);
                card.addView(all, alp);
            } else {
                TextView none = U.tv(host, "مفيش أصناف مطلوبة", 12, 0xFF5C6B77, false);
                LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                nlp.topMargin = U.dp(host, 8);
                card.addView(none, nlp);
            }
        }

        if (items.isEmpty()) {
            TextView none = U.tv(host, "مفيش نواقص للاستور ده", 12, 0xFF5C6B77, false);
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.topMargin = U.dp(host, 8);
            card.addView(none, nlp);
        }
        for (Map<String, Object> it : items) card.addView(itemRow(it));
        return card;
    }

    LinearLayout moneyBlock(String label, double v, boolean danger) {
        LinearLayout b = new LinearLayout(host);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView l = U.tv(host, label, 11, 0xFF5C6B77, false);
        TextView val = U.tv(host, U.money(v), 13, danger ? 0xFFD92D20 : 0xFF0F1B24, true);
        b.addView(l);
        b.addView(val);
        return b;
    }

    View itemRow(final Map<String, Object> it) {
        LinearLayout row = new LinearLayout(host);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, U.dp(host, 9), 0, U.dp(host, 3));

        int qty = (int) Math.max(1, U.n(it, "qty"));
        StringBuilder sub = new StringBuilder("× " + qty);
        String note = U.s(it, "note");
        if (!note.isEmpty()) sub.append(" · ").append(note);
        String orderedAt = U.s(it, "orderedAt");
        if (orderedAt.length() >= 10) sub.append(" · اتبعت ").append(U.dmy(orderedAt.substring(0, 10)));

        TextView name = U.tv(host, "", 14, 0xFF0F1B24, false);
        U.twoLine(name, U.s(it, "name"), sub.toString());
        row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        TextView pill = U.tv(host, Sup.statusLabel(it), 11, Sup.statusColor(it), true);
        pill.setBackgroundResource(R.drawable.bg_chip);
        pill.setPadding(U.dp(host, 10), U.dp(host, 4), U.dp(host, 10), U.dp(host, 4));
        row.addView(pill);

        if (canEdit() && !"arrived".equals(Sup.statusKey(it))) {
            Button done = btn("وصل", true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    U.dp(host, 58), U.dp(host, 36));
            lp.setMarginStart(U.dp(host, 6));
            done.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { setStatus(it, "arrived", "اتسجل إنه وصل"); }
            });
            row.addView(done, lp);
        }

        row.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { itemActions(it); }
        });
        return row;
    }

    void itemActions(final Map<String, Object> it) {
        if (!canEdit()) return;
        final List<String> opts = new ArrayList<>();
        String st = Sup.statusKey(it);
        if (!"arrived".equals(st)) opts.add("وصل");
        if (!"ordered".equals(st)) opts.add("اتطلب (اتبعت للاستور)");
        if ("ordered".equals(st)) opts.add("رجّعه مطلوب");
        if ("arrived".equals(st)) opts.add("رجّعه مطلوب");

        new android.app.AlertDialog.Builder(host)
                .setTitle(U.s(it, "name"))
                .setItems(opts.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int which) {
                        String c = opts.get(which);
                        if (c.equals("وصل")) setStatus(it, "arrived", "اتسجل إنه وصل");
                        else if (c.startsWith("اتطلب")) setStatus(it, "ordered", "اتسجل «اتطلب»");
                        else if (c.startsWith("رجّعه")) backToNeed(it);
                    }
                })
                .setNegativeButton("إغلاق", null)
                .show();
    }

    void setStatus(final Map<String, Object> it, final String status, final String msg) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("status", status);
        if ("arrived".equals(status)) p.put("arrivedAt", U.isoNow());
        if ("ordered".equals(status)) p.put("orderedAt", U.isoNow());
        Sup.patch("supplies", U.s(it, "id"), p, new Sup.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(host, "متحفظش: " + error); return; }
                U.toast(host, msg);
                update();
            }
        });
    }

    void backToNeed(final Map<String, Object> it) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("status", "need");
        p.put("arrivedAt", "");
        Sup.patch("supplies", U.s(it, "id"), p, new Sup.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) { U.toast(host, "متحفظش: " + error); return; }
                U.toast(host, "رجّعته مطلوب");
                update();
            }
        });
    }

    // ------------------------------------------------------------ واتساب والطلب

    void sendOrder(Map<String, Object> s) {
        List<Map<String, Object>> pending = Sup.pendingOfStore(U.s(s, "id"));
        if (pending.isEmpty()) { U.toast(host, "مفيش أصناف مطلوبة"); return; }
        // طلب المستلزمات بيروح على الواتساب العادي (مش البزنس) — زي الويب بالحرف
        boolean opened = Wa.open(host, U.s(s, "phone"), Sup.message(U.s(s, "id")), false);
        if (opened) U.toast(host, "لو الرسالة اتبعتت، دوس «تم الإرسال»");
    }

    void markSent(final Map<String, Object> s) {
        final List<Map<String, Object>> pending = Sup.pendingOfStore(U.s(s, "id"));
        if (pending.isEmpty()) { U.toast(host, "مفيش أصناف مطلوبة"); return; }
        new android.app.AlertDialog.Builder(host)
                .setTitle("تم الإرسال")
                .setMessage("تحوّل " + pending.size() + " صنف لـ «اتطلب»؟")
                .setPositiveButton("أيوه", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("status", "ordered");
                        p.put("orderedAt", U.isoNow());
                        patchAll(pending, p, 0, "أصناف بقت «اتطلب»");
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    void allArrived(final Map<String, Object> s) {
        final List<Map<String, Object>> items = Sup.itemsOfStore(U.s(s, "id"), true);
        if (items.isEmpty()) return;
        new android.app.AlertDialog.Builder(host)
                .setTitle("الكل وصل")
                .setMessage("تعلّم " + items.size() + " صنف عند " + U.s(s, "name") + " إنهم وصلوا؟")
                .setPositiveButton("أيوه", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface d, int w) {
                        Map<String, Object> p = new LinkedHashMap<>();
                        p.put("status", "arrived");
                        p.put("arrivedAt", U.isoNow());
                        patchAll(items, p, 0, "أصناف اتسجلت واصلة");
                    }
                })
                .setNegativeButton("رجوع", null)
                .show();
    }

    /** بيمشي على الأصناف واحدة واحدة عشان كل صنف يتحفظ لوحده */
    void patchAll(final List<Map<String, Object>> items, final Map<String, Object> data,
                  final int i, final String msg) {
        if (i >= items.size()) {
            U.toast(host, items.size() + " " + msg);
            update();
            return;
        }
        Sup.patch("supplies", U.s(items.get(i), "id"), data, new Sup.After() {
            @Override public void done(boolean ok, String error) {
                if (!ok) {
                    U.toast(host, "وقف عند: " + error);
                    update();
                    return;
                }
                patchAll(items, data, i + 1, msg);
            }
        });
    }

    // ------------------------------------------------------------ نوافذ الإضافة

    void newItemDialog() {
        final List<Map<String, Object>> stores = Sup.stores();
        if (stores.isEmpty()) {
            U.toast(host, "ضيف استور الأول");
            newStoreDialog();
            return;
        }

        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(host, 18), U.dp(host, 8), U.dp(host, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(U.tv(host, "اسم الصنف", 12, 0xFF5C6B77, false));
        final EditText etName = new EditText(host);
        etName.setHint("مثال: قفازات مقاس M");
        etName.setBackgroundResource(R.drawable.bg_field);
        etName.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        box.addView(etName);

        box.addView(U.tv(host, "الكمية", 12, 0xFF5C6B77, false));
        final EditText etQty = new EditText(host);
        etQty.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        etQty.setText("1");
        etQty.setGravity(Gravity.CENTER);
        etQty.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        etQty.setBackgroundResource(R.drawable.bg_field);
        etQty.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        box.addView(etQty);

        box.addView(U.tv(host, "الاستور", 12, 0xFF5C6B77, false));
        final android.widget.Spinner sp = new android.widget.Spinner(host);
        List<String> names = new ArrayList<>();
        for (Map<String, Object> s : stores) names.add(U.s(s, "name"));
        sp.setAdapter(new android.widget.ArrayAdapter<>(host,
                android.R.layout.simple_spinner_dropdown_item, names));
        box.addView(sp);

        box.addView(U.tv(host, "ملاحظات (اختياري)", 12, 0xFF5C6B77, false));
        final EditText etNote = new EditText(host);
        etNote.setBackgroundResource(R.drawable.bg_field);
        etNote.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        box.addView(etNote);

        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(host)
                .setTitle("نقص جديد")
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override public void onShow(android.content.DialogInterface dlg) {
                d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String name = etName.getText().toString().trim();
                        if (name.isEmpty()) { U.toast(host, "اكتب اسم الصنف"); return; }
                        int pos = sp.getSelectedItemPosition();
                        if (pos < 0 || pos >= stores.size()) pos = 0;
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("name", name);
                        rec.put("qty", (double) Math.max(1, U.num(etQty.getText().toString())));
                        rec.put("storeId", U.s(stores.get(pos), "id"));
                        rec.put("note", etNote.getText().toString().trim());
                        rec.put("status", "need");
                        rec.put("createdAt", U.isoNow());
                        d.dismiss();
                        Sup.create("supplies", U.newId("sup"), rec, new Sup.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(host, "متحفظش: " + error); return; }
                                U.toast(host, "الصنف اتضاف للنواقص");
                                update();
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    void newStoreDialog() {
        LinearLayout box = new LinearLayout(host);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(U.dp(host, 18), U.dp(host, 8), U.dp(host, 18), 0);
        box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        box.addView(U.tv(host, "اسم الاستور", 12, 0xFF5C6B77, false));
        final EditText etName = new EditText(host);
        etName.setHint("مثال: ديب دنت");
        etName.setBackgroundResource(R.drawable.bg_field);
        etName.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        box.addView(etName);

        box.addView(U.tv(host, "رقم واتساب", 12, 0xFF5C6B77, false));
        final EditText etPhone = new EditText(host);
        etPhone.setHint("01xxxxxxxxx");
        etPhone.setInputType(android.text.InputType.TYPE_CLASS_PHONE);
        etPhone.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        etPhone.setBackgroundResource(R.drawable.bg_field);
        etPhone.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
        box.addView(etPhone);

        final EditText etOpening = new EditText(host);
        if (canMoney()) {
            box.addView(U.tv(host, "كان عليا (ج.م)", 12, 0xFF5C6B77, false));
            etOpening.setInputType(android.text.InputType.TYPE_CLASS_NUMBER
                    | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
            etOpening.setText("0");
            etOpening.setGravity(Gravity.CENTER);
            etOpening.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            etOpening.setBackgroundResource(R.drawable.bg_field);
            etOpening.setPadding(U.dp(host, 12), U.dp(host, 10), U.dp(host, 12), U.dp(host, 10));
            box.addView(etOpening);
        }

        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(host)
                .setTitle("استور جديد")
                .setView(box)
                .setPositiveButton("حفظ", null)
                .setNegativeButton("إلغاء", null)
                .create();
        d.setOnShowListener(new android.content.DialogInterface.OnShowListener() {
            @Override public void onShow(android.content.DialogInterface dlg) {
                d.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        String name = etName.getText().toString().trim();
                        if (name.isEmpty()) { U.toast(host, "اكتب اسم الاستور"); return; }
                        Map<String, Object> rec = new LinkedHashMap<>();
                        rec.put("name", name);
                        rec.put("phone", etPhone.getText().toString().trim());
                        rec.put("opening", canMoney() ? U.round2(U.num(etOpening.getText().toString())) : 0d);
                        rec.put("createdAt", U.isoNow());
                        d.dismiss();
                        Sup.create("stores", U.newId("st"), rec, new Sup.After() {
                            @Override public void done(boolean ok, String error) {
                                if (!ok) { U.toast(host, "متحفظش: " + error); return; }
                                U.toast(host, "الاستور اتضاف");
                                update();
                            }
                        });
                    }
                });
            }
        });
        d.show();
    }

    // ------------------------------------------------------------ وصل خلاص

    void arrivedCard() {
        List<Map<String, Object>> arrived = Sup.arrived();
        if (arrived.isEmpty()) return;
        LinearLayout card = card();
        card.addView(U.tv(host, "وصل خلاص (" + arrived.size() + ")", 15, 0xFF0F1B24, true));
        for (final Map<String, Object> it : arrived) {
            LinearLayout row = new LinearLayout(host);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, U.dp(host, 8), 0, U.dp(host, 2));

            Map<String, Object> s = Sup.store(U.s(it, "storeId"));
            String sub = "× " + (int) Math.max(1, U.n(it, "qty")) + (s == null ? "" : " · " + U.s(s, "name"));
            TextView name = U.tv(host, "", 14, 0xFF0F1B24, false);
            U.twoLine(name, U.s(it, "name"), sub);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

            if (canEdit()) {
                Button back = btn("رجّعه مطلوب", false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, U.dp(host, 36));
                back.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { backToNeed(it); }
                });
                row.addView(back, lp);
            }
            card.addView(row);
        }
        col.addView(card, cardLp());
    }

    // ------------------------------------------------------------ أدوات صغيرة

    LinearLayout card() {
        LinearLayout c = new LinearLayout(host);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_card);
        c.setPadding(U.dp(host, 14), U.dp(host, 12), U.dp(host, 14), U.dp(host, 12));
        return c;
    }

    LinearLayout.LayoutParams cardLp() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = U.dp(host, 10);
        return lp;
    }

    Button btn(String txt, boolean primary) {
        Button b = new Button(host);
        b.setText(txt);
        b.setTextSize(12);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(U.dp(host, 6), 0, U.dp(host, 6), 0);
        b.setBackgroundResource(primary ? R.drawable.bg_btn_primary : R.drawable.bg_btn_soft);
        b.setTextColor(primary ? 0xFFFFFFFF : 0xFF0F766E);
        return b;
    }

    /** التنبيه: كل أربع وسبت 9 بالليل — زي الويب */
    static String nextDueText() {
        Calendar c = Calendar.getInstance();
        for (int i = 0; i < 8; i++) {
            int dow = c.get(Calendar.DAY_OF_WEEK);
            boolean wed = dow == Calendar.WEDNESDAY;
            boolean sat = dow == Calendar.SATURDAY;
            if ((wed || sat) && (i > 0 || c.get(Calendar.HOUR_OF_DAY) < 21)) {
                String iso = new java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(c.getTime());
                return (wed ? "الأربع" : "السبت") + " " + U.dmy(iso) + " الساعة 9 بالليل";
            }
            c.add(Calendar.DAY_OF_MONTH, 1);
        }
        return "الأربع والسبت الساعة 9 بالليل";
    }
}
