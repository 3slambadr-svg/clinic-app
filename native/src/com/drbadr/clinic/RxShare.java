package com.drbadr.clinic;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * إرسال الروشتة على واتساب من الموبايل: بيحفظ نفس الصورة اللي اترسمت (JPEG) ويفتح شات المريض
 * برقمه اللي في ملفه، والصورة مرفقة جوه الرسالة نفسها (ACTION_SEND) — مش محتاج ترفقها بإيدك.
 */
public class RxShare {

    /** بيكتب صفحات الروشتة JPEG في الكاش ويرجّع عناوينها — نفس جودة الويب 0.93 */
    public static List<Uri> writeFiles(Context c, String patientName, List<Bitmap> pages) throws Exception {
        List<Uri> out = new ArrayList<>();
        File dir = RxFilesProvider.dir(c);
        // ننضّف صور المحاولات القديمة عشان الكاش ما يكبرش — بس اللي أقدم من ساعتين
        // (لو لسه في شات واتساب مفتوح على صورة، منمسحهاش من تحت إيده)
        File[] old = dir.listFiles();
        long cut = System.currentTimeMillis() - 2L * 60L * 60L * 1000L;
        if (old != null) {
            for (File f : old) if (f.lastModified() < cut) f.delete();
        }

        String safe = RxPaper.safeName(patientName);
        for (int i = 0; i < pages.size(); i++) {
            String name = "روشتة-" + safe + (pages.size() > 1 ? "-" + (i + 1) : "") + ".jpg";
            File f = new File(dir, name);
            FileOutputStream fos = new FileOutputStream(f);
            try {
                pages.get(i).compress(Bitmap.CompressFormat.JPEG, 93, fos);
                fos.flush();
            } finally {
                try { fos.close(); } catch (Exception ignored) { }
            }
            out.add(RxFilesProvider.uriFor(name));
        }
        return out;
    }

    /** 01001234567 → 201001234567 — نفس waNumber في تطبيق الويب */
    public static String waNumber(String phone) {
        String d = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        if (d.isEmpty()) return "";
        if (d.startsWith("00")) d = d.substring(2);
        if (d.startsWith("0")) d = "20" + d.substring(1);
        else if (d.length() == 10 && d.startsWith("1")) d = "20" + d;
        return d;
    }

    public static String caption(Map<String, Object> patient) {
        String clinic = U.s(Store.clinic, "name");
        if (clinic.isEmpty()) clinic = "العيادة";
        return "روشتة " + clinic + " — " + U.s(patient, "name");
    }

    /**
     * بيفتح واتساب على شات المريض بالصورة مرفقة.
     * بيجرّب واتساب بيزنس الأول (زي الويب) وبعده واتساب العادي، ولو مفيش واتساب بيفتح قائمة المشاركة.
     */
    public static boolean sendWhatsApp(Activity a, Map<String, Object> patient, List<Uri> uris) {
        if (uris == null || uris.isEmpty()) return false;
        String phone = waNumber(U.s(patient, "phone"));

        Intent i = new Intent(uris.size() > 1 ? Intent.ACTION_SEND_MULTIPLE : Intent.ACTION_SEND);
        i.setType("image/jpeg");
        if (uris.size() > 1) {
            i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, new ArrayList<>(uris));
        } else {
            i.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        }
        i.putExtra(Intent.EXTRA_TEXT, caption(patient));
        if (!phone.isEmpty()) i.putExtra("jid", phone + "@s.whatsapp.net");
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);

        String[] pkgs = {"com.whatsapp.w4b", "com.whatsapp"};
        for (String pkg : pkgs) {
            try {
                Intent t = new Intent(i);
                t.setPackage(pkg);
                a.startActivity(t);
                return true;
            } catch (ActivityNotFoundException ignored) {
                // مش منصّب — نجرب اللي بعده
            } catch (Exception ignored) {
            }
        }

        try {
            a.startActivity(Intent.createChooser(new Intent(i), "ابعت الروشتة"));
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
