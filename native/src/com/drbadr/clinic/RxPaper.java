package com.drbadr.clinic;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * ورقة الروشتة الرسمية — نسخة نيتف من rx-canvas.js
 *
 * بترسم rx_letterhead.jpg (1409×2047) وبتكتب فوقها الاسم والتاريخ والأدوية والملاحظات،
 * بنفس المقاسات والأماكن اللي في تطبيق الويب بالبكسل — عشان الورقة المطبوعة واللي بتتبعت
 * على واتساب تطلع نفس الصورة بالحرف.
 *
 * كل الرسم على الجهاز، مفيش أي حاجة بتطلع على سيرفر.
 */
public class RxPaper {

    /** الروشتة كنص — للنسخ والمشاركة النصية. */
    static String plainText(Map<String, Object> rx) {
        if (rx == null) return "";
        StringBuilder b = new StringBuilder();
        b.append(U.s(rx, "patientName")).append("\n");
        String d = U.s(rx, "date");
        if (!d.isEmpty()) b.append(U.dmy(d)).append("\n");
        Object items = rx.get("items");
        if (items instanceof List) {
            for (Object o : (List<?>) items) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) o;
                b.append("- ").append(U.s(m, "name"));
                String dose = U.s(m, "dose");
                if (!dose.isEmpty()) b.append(" · ").append(dose);
                b.append("\n");
            }
        }
        String notes = U.s(rx, "notes");
        if (!notes.isEmpty()) b.append("\n").append(notes);
        return b.toString();
    }

    public static final int W = 1409;
    public static final int H = 2047;

    static final int INK = 0xFF16232B;
    static final int RULE = 0x8C967E4A;    // rgba(150,126,74,0.55)
    static final int FOOT = 0xFF7A7A7A;

    // نفس أرقام rx-canvas.js
    static final float ROW_L = 330f, ROW_R = 1240f;
    static final float NAME_SIZE = 44f, DOSE_SIZE = 34f, ROW_H = 138f, DOSE_LINE_H = 44f;
    static final float START_Y = 712f, MAX_BLOCK_H = 1010f;

    static Bitmap base;
    static Typeface tfBold, tfReg;

    // ------------------------------------------------------------------ تحميل الورقة

    static synchronized void init(Context c) throws Exception {
        if (base != null && tfBold != null && tfReg != null) return;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        Bitmap b = BitmapFactory.decodeStream(c.getResources().openRawResource(R.drawable.rx_letterhead), null, o);
        if (b == null) throw new Exception("مش قادر أحمّل ورقة الروشتة");
        tfBold = c.getResources().getFont(R.font.cairo_bold);
        tfReg = c.getResources().getFont(R.font.cairo_regular);
        base = b;
    }

    /** مقاسات الورقة الأصلية */
    public static int width() { return W; }
    public static int height() { return H; }

    // ------------------------------------------------------------------ واجهة الرسم

    public interface Pages { void done(List<Bitmap> pages, String error); }

    /** بترسم الروشتة على خلفية التراسل — لازم تتندى من ثريد مش الرئيسي (بتاخد ~100ms للصفحة) */
    public static List<Bitmap> render(Context c, Map<String, Object> rx, Map<String, Object> patient) throws Exception {
        init(c);

        final String pName = U.s(patient, "name");
        final String pAge = U.s(patient, "age");
        final String date = fmtDate(U.s(rx, "date"));
        final String notes = U.s(rx, "notes");

        List<Row> rows = layout(rx);
        List<List<Row>> pages = paginate(rows, MAX_BLOCK_H);
        int total = pages.size();

        Paint drugName = paint(tfBold, NAME_SIZE, INK);
        drugName.setTextSkewX(-0.25f);           // مائل زي italic في الويب
        Paint dose = paint(tfReg, DOSE_SIZE, INK);
        Paint head = paint(tfBold, 46f, INK);
        Paint age = paint(tfBold, 40f, INK);
        Paint foot = paint(tfReg, 28f, FOOT);
        Paint rule = new Paint(Paint.ANTI_ALIAS_FLAG);
        rule.setColor(RULE);
        rule.setStrokeWidth(1.6f);
        rule.setStyle(Paint.Style.STROKE);
        Paint white = new Paint(Paint.ANTI_ALIAS_FLAG);
        white.setColor(0xFFFFFFFF);   // ممحاة الروشتة أبيض ثابت — الورقة مطبوعة على أبيض

        List<Bitmap> out = new ArrayList<>();
        for (int p = 0; p < total; p++) {
            Bitmap bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            Canvas g = new Canvas(bmp);
            g.drawBitmap(base, 0f, 0f, null);

            // ---- الاسم: نمسح النقط المطبوعة الأول، وبعدين نصغّر الخط لو الاسم طويل
            white.setColor(0xFFFFFFFF);
            g.drawRect(700f, 420f, 1142f, 484f, white);
            float nameSize = 46f;
            head.setTextSize(nameSize);
            float maxNameW = 1120f - 700f;          // ميقربش من «السن:» المطبوعة
            float nameW = head.measureText(pName);
            while (nameW > maxNameW && nameSize > 24f) {
                nameSize -= 2f;
                head.setTextSize(nameSize);
                nameW = head.measureText(pName);
            }
            String nameOut = pName;
            while (nameW > maxNameW && nameOut.length() > 1) {
                nameOut = nameOut.substring(0, nameOut.length() - 2) + "…";
                nameW = head.measureText(nameOut);
            }
            head.setTextAlign(Paint.Align.RIGHT);
            g.drawText(nameOut, 1120f, 468f, head);
            head.setTextSize(46f);

            // ---- السن (لو موجود في ملف المريض): نمسح النقط اللي تحت الرقم وبعدين نكتبه
            if (!pAge.isEmpty()) {
                age.setTextAlign(Paint.Align.RIGHT);
                float ageW = age.measureText(pAge);
                g.drawRect(436f - ageW - 10f, 424f, 440f, 484f, white);
                g.drawText(pAge, 436f, 468f, age);
            }

            // ---- التاريخ: نغطي الفراغات المطبوعة ونكتب التاريخ كامل
            g.drawRect(596f, 498f, 596f + 546f, 498f + 98f, white);
            head.setTextAlign(Paint.Align.CENTER);
            g.drawText(ltr(date), 868f, 574f, head);

            // ---- الأدوية: سطر لكل دوا، الاسم من الشمال والجرعة من اليمين وخط رفيع تحتهم
            List<Row> pageRows = pages.get(p);
            if (!pageRows.isEmpty()) {
                float blockH = 0;
                for (Row r : pageRows) blockH += r.h;

                white.setColor(0xEBFFFFFF);      // نفس globalAlpha 0.92
                g.drawRect(ROW_L - 14f, START_Y - 62f, ROW_R + 14f, START_Y - 62f + blockH + 6f, white);

                float y = START_Y;
                for (Row r : pageRows) {
                    drugName.setTextSize(r.nameSize);
                    drugName.setTextAlign(Paint.Align.LEFT);
                    g.drawText(ltr(r.name), ROW_L, y, drugName);

                    if (!r.doseLines.isEmpty()) {
                        dose.setTextAlign(Paint.Align.RIGHT);
                        for (int i = 0; i < r.doseLines.size(); i++) {
                            g.drawText(rtl(r.doseLines.get(i)), ROW_R, y + 34f + i * DOSE_LINE_H, dose);
                        }
                    }

                    int n = Math.max(1, r.doseLines.size());
                    float ry = y + 34f + (n - 1) * DOSE_LINE_H + 30f;
                    g.drawLine(ROW_L, ry, ROW_R, ry, rule);
                    y += r.h;
                }
            }

            // ---- الملاحظات: آخر سطر في آخر صفحة تحت الأدوية
            if (!notes.isEmpty() && p == total - 1) {
                List<String> nl = wrap("ملاحظات: " + notes, ROW_R - ROW_L, dose);
                dose.setTextAlign(Paint.Align.RIGHT);
                for (int i = 0; i < nl.size(); i++) {
                    g.drawText(rtl(nl.get(i)), ROW_R, 1730f - (nl.size() - 1 - i) * DOSE_LINE_H, dose);
                }
            }

            if (total > 1) {
                foot.setTextAlign(Paint.Align.LEFT);
                g.drawText("صفحة " + (p + 1) + " من " + total, 90f, 1752f, foot);
            }

            out.add(bmp);
        }
        return out;
    }

    /** نفس الرسم بس على ثريد خلفي — الواجهة بتستقبل الصفحات جاهزة */
    public static void renderAsync(final Context c, final Map<String, Object> rx,
                                   final Map<String, Object> patient, final Pages cb) {
        Fb.run(new Runnable() {
            @Override public void run() {
                List<Bitmap> pages = null;
                String err = null;
                try {
                    pages = render(c, rx, patient);
                } catch (Exception e) {
                    err = e.getMessage() == null ? "فشل تجهيز الروشتة" : e.getMessage();
                }
                final List<Bitmap> fp = pages;
                final String fe = err;
                Fb.MAIN.post(new Runnable() {
                    @Override public void run() { cb.done(fp, fe); }
                });
            }
        });
    }

    // ------------------------------------------------------------------ الحسابات

    static class Row {
        String name;
        String dose;
        float nameSize;
        List<String> doseLines = new ArrayList<>();
        float h;
    }

    static List<Map<String, Object>> itemsOf(Map<String, Object> rx) {
        List<Map<String, Object>> out = new ArrayList<>();
        Object o = rx == null ? null : rx.get("items");
        if (o instanceof List) {
            for (Object x : (List<?>) o) {
                if (x instanceof Map) {
                    @SuppressWarnings("unchecked") Map<String, Object> m = (Map<String, Object>) x;
                    out.add(m);
                }
            }
        }
        return out;
    }

    static List<Row> layout(Map<String, Object> rx) {
        Paint bold = paint(tfBold, NAME_SIZE, INK);
        Paint reg = paint(tfReg, DOSE_SIZE, INK);
        float availAll = ROW_R - ROW_L;
        List<Row> rows = new ArrayList<>();
        List<Map<String, Object>> items = itemsOf(rx);
        for (int i = 0; i < items.size(); i++) {
            Map<String, Object> it = items.get(i);
            String nm = U.s(it, "name").trim();
            if (nm.isEmpty()) continue;                       // زي الويب: الدوا من غير اسم بيتخطى

            String label = (i + 1) + ". " + nm;
            float size = NAME_SIZE;
            while (size > 26f && measure(bold, size, ltr(label)) > availAll * 0.60f) size -= 2f;
            float nameW = measure(bold, size, ltr(label));
            float doseMax = Math.max(240f, availAll - nameW - 60f);

            Row r = new Row();
            r.name = label;
            r.nameSize = size;
            String d = U.s(it, "dose").trim();
            if (!d.isEmpty()) r.doseLines = wrap(d, doseMax, reg);
            r.h = ROW_H + Math.max(0, r.doseLines.size() - 1) * DOSE_LINE_H;
            rows.add(r);
        }
        return rows;
    }

    static List<List<Row>> paginate(List<Row> rows, float maxH) {
        List<List<Row>> pages = new ArrayList<>();
        List<Row> cur = new ArrayList<>();
        float h = 0;
        for (Row r : rows) {
            if (h + r.h > maxH && !cur.isEmpty()) {
                pages.add(cur);
                cur = new ArrayList<>();
                h = 0;
            }
            cur.add(r);
            h += r.h;
        }
        if (!cur.isEmpty()) pages.add(cur);
        if (pages.isEmpty()) pages.add(new ArrayList<Row>());
        return pages;
    }

    static List<String> wrap(String text, float maxW, Paint p) {
        String t = text == null ? "" : text.trim();
        List<String> lines = new ArrayList<>();
        if (t.isEmpty()) return lines;
        String[] words = t.split("\\s+");
        StringBuilder cur = new StringBuilder();
        for (String w : words) {
            String cand = cur.length() == 0 ? w : cur + " " + w;
            if (cur.length() > 0 && p.measureText(cand) > maxW) {
                lines.add(cur.toString());
                cur.setLength(0);
                cur.append(w);
            } else {
                cur.setLength(0);
                cur.append(cand);
            }
        }
        if (cur.length() > 0) lines.add(cur.toString());
        return lines;
    }

    static float measure(Paint p, float size, String t) {
        p.setTextSize(size);
        return p.measureText(t);
    }

    static Paint paint(Typeface tf, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(tf);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    /** علامة LTR حقيقية: أسماء الأدوية لاتيني وأرقام، فبنثبّت اتجاهها زي g.direction='ltr' في الويب */
    static String ltr(String s) { return "\u202A" + (s == null ? "" : s) + "\u202C"; }

    /** علامة RTL: الجرعة والملاحظات عربي، بنثبّت اتجاهها زي g.direction='rtl' */
    static String rtl(String s) { return "\u200F" + (s == null ? "" : s); }

    /** 2026-12-22 → "22 / 12 / 2026" — نفس fmtDate في rx-canvas.js */
    static String fmtDate(String iso) {
        String t = iso == null ? "" : iso.trim();
        String[] p = t.split("-");
        if (p.length < 3) return t;
        return p[2] + " / " + p[1] + " / " + p[0];
    }

    /** اسم ملف آمن للمشاركة */
    static String safeName(String s) {
        String t = s == null ? "" : s.trim();
        t = t.replaceAll("[\\\\/:*?\"<>|]+", "").replaceAll("\\s+", "-");
        return t.isEmpty() ? "مريض" : t;
    }
}
