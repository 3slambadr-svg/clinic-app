package com.drbadr.clinic;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.pdf.PdfDocument;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.print.PrintManager;
import android.print.pdf.PrintedPdfDocument;

import java.io.FileOutputStream;
import java.util.List;

/**
 * طباعة الروشتة من الموبايل عن طريق خدمة الطباعة في أندرويد (PrintManager).
 *
 * ورق A4 — نفس مقاس الطباعة اللي تطبيق الويب بيطلع عليه (@page A4، هامش 14mm).
 * اللي بيتطبع هو نفس الصورة اللي بتتبعت على واتساب بالبكسل: صورة التراسل اللي رسمها RxPaper،
 * متوسّطة على الورقة ومحافظة على نسبها، وكل صفحة روشتة = صفحة ورق.
 */
public class RxPrint {

    public static void print(Activity a, String jobName, List<Bitmap> pages) {
        if (pages == null || pages.isEmpty()) {
            U.toast(a, "مفيش حاجة تتطبع");
            return;
        }
        PrintManager pm = (PrintManager) a.getSystemService(Context.PRINT_SERVICE);
        if (pm == null) {
            U.toast(a, "الطباعة مش متاحة على الجهاز ده");
            return;
        }
        PrintAttributes attrs = new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(new PrintAttributes.Resolution("300dpi", "300dpi", 300, 300))
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build();
        String name = jobName == null || jobName.trim().isEmpty() ? "روشتة" : jobName.trim();
        pm.print(name, new Adapter(a, pages), attrs);
    }

    static class Adapter extends PrintDocumentAdapter {

        final Context ctx;
        final List<Bitmap> pages;
        PrintAttributes attrs;

        Adapter(Context c, List<Bitmap> pages) {
            this.ctx = c;
            this.pages = pages;
        }

        @Override
        public void onLayout(PrintAttributes oldAttrs, PrintAttributes newAttrs,
                             CancellationSignal signal, LayoutResultCallback callback, Bundle extras) {
            attrs = newAttrs;
            if (signal != null && signal.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder("rx.pdf")
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(pages.size())
                    .build();
            callback.onLayoutFinished(info, !newAttrs.equals(oldAttrs));
        }

        @Override
        public void onWrite(PageRange[] ranges, ParcelFileDescriptor out, CancellationSignal signal,
                            WriteResultCallback callback) {
            PrintedPdfDocument doc = new PrintedPdfDocument(ctx, attrs == null
                    ? new PrintAttributes.Builder()
                        .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                        .build()
                    : attrs);
            FileOutputStream fos = null;
            try {
                Rect content = doc.getPageContentRect();
                float cw = Math.max(1, content.width());
                float ch = Math.max(1, content.height());
                float s = Math.min(cw / RxPaper.W, ch / RxPaper.H);
                float dw = RxPaper.W * s;
                float dh = RxPaper.H * s;
                RectF dest = new RectF((cw - dw) / 2f, (ch - dh) / 2f, (cw + dw) / 2f, (ch + dh) / 2f);

                Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

                for (int i = 0; i < pages.size(); i++) {
                    if (signal != null && signal.isCanceled()) {
                        callback.onWriteCancelled();
                        return;
                    }
                    PdfDocument.Page page = doc.startPage(i + 1);
                    Canvas canvas = page.getCanvas();
                    canvas.drawColor(Color.WHITE);
                    canvas.drawBitmap(pages.get(i), null, dest, p);
                    doc.finishPage(page);
                }

                fos = new FileOutputStream(out.getFileDescriptor());
                doc.writeTo(fos);
                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Exception e) {
                callback.onWriteFailed(e.getMessage() == null ? "فشلت الطباعة" : e.getMessage());
            } finally {
                doc.close();
                try { if (fos != null) fos.close(); } catch (Exception ignored) { }
            }
        }
    }
}
