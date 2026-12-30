package eg.enjaz.next;

import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.print.PageRange;
import android.print.PrintAttributes;
import android.print.PrintDocumentAdapter;
import android.print.PrintDocumentInfo;
import android.provider.MediaStore;
import android.webkit.WebView;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** PDF generation, saving, sharing and raw PCL5 printing for Enjaz Care. */
public final class PdfTools {

    private PdfTools() {}

    public static File pdfDir(Context c) {
        File d = new File(c.getCacheDir(), "pdf");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static String safeName(String name) {
        String s = name == null ? "" : name;
        s = s.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1).trim();
        if (s.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) s = s.substring(0, s.length() - 4).trim();
        if (s.length() > 100) s = s.substring(0, 100).trim();
        if (s.length() == 0) s = "Enjaz-statement";
        return s;
    }

    /** Creates a print adapter for the current WebView content. Must be called on the UI thread. */
    public static PrintDocumentAdapter adapterFor(WebView web, String name) {
        return web.createPrintDocumentAdapter(safeName(name));
    }

    public interface PdfResult {
        void done(File pdf);

        void failed(String message);
    }

    /**
     * Renders the current WebView into a PDF file. Everything runs on the UI thread because
     * WebView requires it, and the callbacks are chained instead of blocking.
     */
    public static void renderToPdf(final WebView web, final Context c, final String name, final PdfResult cb) {
        renderToPdf(web, c, name, cb, true);
    }

    /**
     * Renders the WebView into a PDF file without the Android print dialog.
     * onWrite is posted to the main looper (the print framework does not accept it from inside the
     * layout callback), a 20s watchdog retries once and then fails loudly, so the UI never sticks.
     */
    private static void renderToPdf(final WebView web, final Context c, final String name,
                                    final PdfResult cb, final boolean allowRetry) {
        final String safe = safeName(name);
        final File out = new File(pdfDir(c), safe + ".pdf");
        if (out.exists()) out.delete();
        final android.os.Handler ui = new android.os.Handler(android.os.Looper.getMainLooper());
        final boolean[] settled = {false};

        final Runnable watchdog = new Runnable() {
            @Override
            public void run() {
                if (settled[0]) return;
                settled[0] = true;
                CrashLog.write(c, "pdf-timeout-" + System.currentTimeMillis(), "renderToPdf stalled (retry=" + allowRetry + ")");
                if (allowRetry) renderToPdf(web, c, name, cb, false);
                else cb.failed("timeout");
            }
        };
        ui.postDelayed(watchdog, 20000);

        final PrintDocumentAdapter adapter;
        try {
            adapter = web.createPrintDocumentAdapter(safe);
        } catch (Throwable t) {
            if (!settled[0]) { settled[0] = true; ui.removeCallbacks(watchdog); cb.failed("adapter: " + t.getMessage()); }
            return;
        }
        final ParcelFileDescriptor pfd;
        try {
            pfd = ParcelFileDescriptor.open(out,
                    ParcelFileDescriptor.MODE_READ_WRITE | ParcelFileDescriptor.MODE_CREATE | ParcelFileDescriptor.MODE_TRUNCATE);
        } catch (Throwable t) {
            if (!settled[0]) { settled[0] = true; ui.removeCallbacks(watchdog); cb.failed("open: " + t.getMessage()); }
            return;
        }
        final PrintAttributes attrs = printAttributes();
        try {
            adapter.onStart();
            adapter.onLayout(null, attrs, new CancellationSignal(), android.print.EnjazPdfHooks.layout(
                    new android.print.EnjazPdfHooks.LayoutDone() {
                        @Override
                        public void onLayout(PrintDocumentInfo info) {
                            CrashLog.write(c, "pdf-stage-" + System.currentTimeMillis(), "layout ok");
                            ui.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (settled[0]) { closeQuietly(adapter, pfd); return; }
                                    try {
                                        adapter.onWrite(new PageRange[]{PageRange.ALL_PAGES}, pfd, new CancellationSignal(),
                                                android.print.EnjazPdfHooks.write(new android.print.EnjazPdfHooks.WriteDone() {
                                                    @Override
                                                    public void onWritten(PageRange[] pages) {
                                                        if (settled[0]) return;
                                                        settled[0] = true;
                                                        ui.removeCallbacks(watchdog);
                                                        try { adapter.onFinish(); } catch (Throwable ignored) {}
                                                        try { pfd.close(); } catch (Throwable ignored) {}
                                                        if (out.exists() && out.length() > 1000) cb.done(out);
                                                        else cb.failed("empty pdf");
                                                    }

                                                    @Override
                                                    public void onWriteError(String message) {
                                                        if (settled[0]) return;
                                                        settled[0] = true;
                                                        ui.removeCallbacks(watchdog);
                                                        closeQuietly(adapter, pfd);
                                                        cb.failed("write: " + message);
                                                    }
                                                }));
                                    } catch (Throwable t) {
                                        if (settled[0]) return;
                                        settled[0] = true;
                                        ui.removeCallbacks(watchdog);
                                        closeQuietly(adapter, pfd);
                                        cb.failed("write-start: " + t.getMessage());
                                    }
                                }
                            });
                        }

                        @Override
                        public void onLayoutError(String message) {
                            if (settled[0]) return;
                            settled[0] = true;
                            ui.removeCallbacks(watchdog);
                            closeQuietly(adapter, pfd);
                            cb.failed("layout: " + message);
                        }
                    }), null);
        } catch (Throwable t) {
            if (!settled[0]) {
                settled[0] = true;
                ui.removeCallbacks(watchdog);
                closeQuietly(adapter, pfd);
                cb.failed("layout-start: " + t.getMessage());
            }
        }
    }

    private static void closeQuietly(PrintDocumentAdapter adapter, ParcelFileDescriptor pfd) {
        try { adapter.onFinish(); } catch (Throwable ignored) {}
        try { pfd.close(); } catch (Throwable ignored) {}
    }

    public static PrintAttributes printAttributes() {
        return new PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape())
                .setMinMargins(new PrintAttributes.Margins(394, 394, 394, 394))
                .setResolution(new PrintAttributes.Resolution("enjaz200", "200dpi", 200, 200))
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .build();
    }

    /** Sends an already generated PDF to the system print framework. */
    public static void printPdf(Context c, File pdf, String jobName) {
        android.print.PrintManager pm = (android.print.PrintManager) c.getSystemService(Context.PRINT_SERVICE);
        if (pm == null) throw new IllegalStateException("no print manager");
        pm.print(safeName(jobName), new FilePrintAdapter(pdf), printAttributes());
    }

    /** Print adapter that streams a ready PDF file. */
    private static final class FilePrintAdapter extends PrintDocumentAdapter {
        private final File file;

        FilePrintAdapter(File file) {
            this.file = file;
        }

        @Override
        public void onLayout(PrintAttributes oldAttributes, PrintAttributes newAttributes,
                             CancellationSignal cancellationSignal, LayoutResultCallback callback,
                             android.os.Bundle metadata) {
            if (cancellationSignal != null && cancellationSignal.isCanceled()) {
                callback.onLayoutCancelled();
                return;
            }
            PrintDocumentInfo info = new PrintDocumentInfo.Builder(file.getName())
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build();
            callback.onLayoutFinished(info, true);
        }

        @Override
        public void onWrite(PageRange[] pages, ParcelFileDescriptor destination,
                            CancellationSignal cancellationSignal, WriteResultCallback callback) {
            try (InputStream in = new FileInputStream(file);
                 OutputStream out = new FileOutputStream(destination.getFileDescriptor())) {
                copy(in, out);
                callback.onWriteFinished(new PageRange[]{PageRange.ALL_PAGES});
            } catch (Throwable t) {
                callback.onWriteFailed(String.valueOf(t.getMessage()));
            }
        }
    }

    /** Copies a generated PDF into Download/إنجاز كير and returns the display path. */
    public static String saveToDownloads(Context c, File pdf, String name) throws Exception {
        String fileName = safeName(name) + ".pdf";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
            v.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/إنجاز كير");
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("insert");
            try (OutputStream os = c.getContentResolver().openOutputStream(uri);
                 InputStream is = new FileInputStream(pdf)) {
                if (os == null) throw new IOException("open");
                copy(is, os);
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            c.getContentResolver().update(uri, done, null, null);
            return "Download/إنجاز كير/" + fileName;
        }
        File dir = c.getExternalFilesDir("إنجاز كير");
        if (dir == null) dir = new File(c.getFilesDir(), "إنجاز كير");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, fileName);
        try (InputStream is = new FileInputStream(pdf); OutputStream os = new FileOutputStream(out)) {
            copy(is, os);
        }
        return out.getAbsolutePath();
    }

    /** Saves raw bytes into Download/إنجاز كير (app storage before Android 10) and returns the display path. */
    public static String saveBytesToDownloads(Context c, byte[] data, String mime, String fileName) throws Exception {
        if (data == null) throw new IOException("no data");
        String name = fileName == null ? "" : fileName.trim();
        if (name.length() == 0) name = "Enjaz-file";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues v = new ContentValues();
            v.put(MediaStore.Downloads.DISPLAY_NAME, name);
            v.put(MediaStore.Downloads.MIME_TYPE, mime);
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/إنجاز كير");
            v.put(MediaStore.Downloads.IS_PENDING, 1);
            Uri uri = c.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (uri == null) throw new IOException("insert");
            try (OutputStream os = c.getContentResolver().openOutputStream(uri)) {
                if (os == null) throw new IOException("open");
                os.write(data);
                os.flush();
            }
            ContentValues done = new ContentValues();
            done.put(MediaStore.Downloads.IS_PENDING, 0);
            c.getContentResolver().update(uri, done, null, null);
            return "Download/إنجاز كير/" + name;
        }
        File dir = c.getExternalFilesDir("إنجاز كير");
        if (dir == null) dir = new File(c.getFilesDir(), "إنجاز كير");
        if (!dir.exists()) dir.mkdirs();
        File out = new File(dir, name);
        try (OutputStream os = new FileOutputStream(out)) {
            os.write(data);
            os.flush();
        }
        return out.getAbsolutePath();
    }

    private static void copy(InputStream is, OutputStream os) throws IOException {
        byte[] buf = new byte[16384];
        int n;
        while ((n = is.read(buf)) > 0) os.write(buf, 0, n);
        os.flush();
    }

    /** Shares the given generated PDFs through the system share sheet. */
    public static void share(Context c, List<File> files, String title) {
        if (files == null || files.isEmpty()) return;
        ArrayList<Uri> uris = new ArrayList<>();
        for (File f : files) {
            if (f != null && f.exists()) uris.add(PdfProvider.uriFor(c, f));
        }
        if (uris.isEmpty()) return;
        Intent send;
        if (uris.size() == 1) {
            send = new Intent(Intent.ACTION_SEND);
            send.putExtra(Intent.EXTRA_STREAM, uris.get(0));
        } else {
            send = new Intent(Intent.ACTION_SEND_MULTIPLE);
            send.putExtra(Intent.EXTRA_STREAM, uris);
        }
        send.setType("application/pdf");
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        send.setClipData(android.content.ClipData.newRawUri("PDF", uris.get(0)));
        for (int i = 1; i < uris.size(); i++) send.getClipData().addItem(new android.content.ClipData.Item(uris.get(i)));
        Intent chooser = Intent.createChooser(send, title);
        chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        c.startActivity(chooser);
    }

    /** Number of installed print services (discovery plugins) on the device. */
    public static int printServiceCount(Context c) {
        try {
            return c.getPackageManager().queryIntentServices(new Intent("android.printservice.PrintService"), 0).size();
        } catch (Throwable t) {
            return 0;
        }
    }

    public static void openPrintServiceStore(Context c) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=org.mopria.printplugin"));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
        } catch (Throwable ignored) {}
    }

    // ---------- raw PCL5 printing ----------

    private static final int[][] BAYER = {{0, 8, 2, 10}, {12, 4, 14, 6}, {3, 11, 1, 9}, {15, 7, 13, 5}};

    /** Writes A4 pages as 1-bit PCL5 raster. Returns the number of pages. */
    public static int writePcl(File pdf, int dpi, OutputStream out) throws IOException {
        return writePcl(pdf, dpi, out, 1);
    }

    public static int writePcl(File pdf, int dpi, OutputStream out, int copies) throws IOException {
        int wPx = Math.round(210f / 25.4f * dpi);
        int hPx = Math.round(297f / 25.4f * dpi);
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer r = new PdfRenderer(fd);
        try {
            OutputStream d = new BufferedOutputStream(out, 65536);
            String esc = "\u001b";
            d.write((esc + "E").getBytes("US-ASCII"));
            d.write((esc + "&l26A" + esc + "&l0O" + esc + "&l0E").getBytes("US-ASCII"));
            d.write((esc + "*t" + dpi + "R").getBytes("US-ASCII"));
            int n = r.getPageCount();
            int reps = copies < 1 ? 1 : copies;
            int bpl = (wPx + 7) / 8;
            int[] line = new int[wPx];
            for (int cp = 0; cp < reps; cp++)
            for (int p = 0; p < n; p++) {
                Bitmap bm = renderPage(r, p, wPx, hPx);
                d.write((esc + "*p0x0Y" + esc + "*r" + wPx + "S" + esc + "*r" + hPx + "T" + esc + "*r1A").getBytes("US-ASCII"));
                for (int y = 0; y < hPx; y++) {
                    bm.getPixels(line, 0, wPx, 0, y, wPx, 1);
                    byte[] row = new byte[bpl];
                    for (int x = 0; x < wPx; x++) {
                        int col = line[x];
                        int g = (((col >> 16) & 255) * 299 + ((col >> 8) & 255) * 587 + (col & 255) * 114) / 1000;
                        if (g < 250 && g * 16 / 256 < BAYER[y & 3][x & 3]) row[x >> 3] |= (byte) (0x80 >> (x & 7));
                        else if (g < 100) row[x >> 3] |= (byte) (0x80 >> (x & 7));
                    }
                    d.write((esc + "*b" + bpl + "W").getBytes("US-ASCII"));
                    d.write(row);
                }
                d.write((esc + "*rB\f").getBytes("US-ASCII"));
                bm.recycle();
            }
            d.write((esc + "E").getBytes("US-ASCII"));
            d.flush();
            return n * reps;
        } finally {
            try { r.close(); } catch (Throwable ignored) {}
            try { fd.close(); } catch (Throwable ignored) {}
        }
    }

    /** Rewrites a PDF as images only (no text), so any print driver renders it exactly as on screen. */
    public static File rasterize(File src, File dst, int dpi) throws IOException {
        int d = dpi <= 0 ? 200 : dpi;
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer r = new PdfRenderer(fd);
        android.graphics.pdf.PdfDocument doc = new android.graphics.pdf.PdfDocument();
        try {
            int n = r.getPageCount();
            for (int i = 0; i < n; i++) {
                PdfRenderer.Page page = r.openPage(i);
                int wPt = (int) Math.round(page.getWidth() * 72f / 72f);
                int hPt = (int) Math.round(page.getHeight() * 72f / 72f);
                int wPx = Math.max(1, Math.round(page.getWidth() / 72f * d));
                int hPx = Math.max(1, Math.round(page.getHeight() / 72f * d));
                Bitmap bm = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
                bm.eraseColor(Color.WHITE);
                page.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                page.close();
                android.graphics.pdf.PdfDocument.PageInfo info =
                        new android.graphics.pdf.PdfDocument.PageInfo.Builder(wPt, hPt, i + 1).create();
                android.graphics.pdf.PdfDocument.Page out = doc.startPage(info);
                android.graphics.Rect srcRect = new android.graphics.Rect(0, 0, bm.getWidth(), bm.getHeight());
                android.graphics.Rect dstRect = new android.graphics.Rect(0, 0, wPt, hPt);
                out.getCanvas().drawBitmap(bm, srcRect, dstRect, new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                doc.finishPage(out);
                bm.recycle();
            }
            try (OutputStream os = new FileOutputStream(dst)) {
                doc.writeTo(os);
            }
            return dst;
        } finally {
            try { doc.close(); } catch (Throwable ignored) {}
            try { r.close(); } catch (Throwable ignored) {}
            try { fd.close(); } catch (Throwable ignored) {}
        }
    }

    private static Bitmap renderPage(PdfRenderer r, int idx, int wPx, int hPx) {
        Bitmap bm = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
        bm.eraseColor(Color.WHITE);
        PdfRenderer.Page page = r.openPage(idx);
        float pw = page.getWidth(), ph = page.getHeight();
        Matrix m = new Matrix();
        if (pw > ph) {
            float s = Math.min((float) hPx / pw, (float) wPx / ph);
            m.postScale(s, s);
            m.postRotate(90);
            m.postTranslate(ph * s, 0);
        } else {
            float s = Math.min((float) wPx / pw, (float) hPx / ph);
            m.postScale(s, s);
        }
        page.render(bm, null, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
        page.close();
        return bm;
    }

    /** Renders the PDF to PCL5 in a temp file, then sends it to host:9100 (falls back to LPD 515). */
    public static String printRaw(File pdf, String host, int dpi) throws Exception {
        return printRaw(pdf, host, dpi, 1);
    }

    public static String printRaw(File pdf, String host, int dpi, int copies) throws Exception {
        if (host == null || host.trim().isEmpty()) throw new IOException("no host");
        host = host.trim();
        int port = 9100;
        int colon = host.lastIndexOf(':');
        if (colon > 0) {
            try { port = Integer.parseInt(host.substring(colon + 1).trim()); } catch (Throwable ignored) {}
            host = host.substring(0, colon).trim();
        }
        File pcl = new File(pdf.getParentFile(), "print.pcl");
        int pages;
        try (OutputStream os = new FileOutputStream(pcl)) {
            pages = writePcl(pdf, dpi <= 0 ? 300 : dpi, os, copies);
        }
        String tier;
        try {
            send9100(host, port, pcl);
            tier = "9100";
        } catch (Throwable first) {
            lpdPrint(host, pcl);
            tier = "LPD 515";
        }
        pcl.delete();
        return tier + " · " + pages;
    }

    /** Returns a PDF whose pages are repeated `copies` times, so every print path prints N copies. */
    public static File withCopies(File src, File dst, int copies) throws IOException {
        if (copies <= 1) return src;
        final int dpi = 300;
        ParcelFileDescriptor fd = ParcelFileDescriptor.open(src, ParcelFileDescriptor.MODE_READ_ONLY);
        PdfRenderer r = new PdfRenderer(fd);
        android.graphics.pdf.PdfDocument doc = new android.graphics.pdf.PdfDocument();
        try {
            int n = r.getPageCount();
            int pageNo = 0;
            for (int cp = 0; cp < copies; cp++) {
                for (int i = 0; i < n; i++) {
                    PdfRenderer.Page page = r.openPage(i);
                    int wPt = Math.max(1, (int) Math.round(page.getWidth()));
                    int hPt = Math.max(1, (int) Math.round(page.getHeight()));
                    int wPx = Math.max(1, Math.round(page.getWidth() / 72f * dpi));
                    int hPx = Math.max(1, Math.round(page.getHeight() / 72f * dpi));
                    Bitmap bm = Bitmap.createBitmap(wPx, hPx, Bitmap.Config.ARGB_8888);
                    bm.eraseColor(Color.WHITE);
                    page.render(bm, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT);
                    page.close();
                    android.graphics.pdf.PdfDocument.PageInfo info =
                            new android.graphics.pdf.PdfDocument.PageInfo.Builder(wPt, hPt, ++pageNo).create();
                    android.graphics.pdf.PdfDocument.Page outPage = doc.startPage(info);
                    outPage.getCanvas().drawBitmap(bm,
                            new android.graphics.Rect(0, 0, bm.getWidth(), bm.getHeight()),
                            new android.graphics.Rect(0, 0, wPt, hPt),
                            new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
                    doc.finishPage(outPage);
                    bm.recycle();
                }
            }
            try (OutputStream os = new FileOutputStream(dst)) { doc.writeTo(os); }
            return dst;
        } finally {
            try { doc.close(); } catch (Throwable ignored) {}
            try { r.close(); } catch (Throwable ignored) {}
            try { fd.close(); } catch (Throwable ignored) {}
        }
    }

    private static void send9100(String host, int port, File f) throws Exception {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, port), 6000);
            OutputStream os = s.getOutputStream();
            try (InputStream in = new FileInputStream(f)) {
                copy(in, os);
            }
            s.setSoTimeout(3000);
            try { s.getInputStream().read(); } catch (Throwable ignored) {}
        } finally {
            try { s.close(); } catch (Throwable ignored) {}
        }
    }

    private static void lpdPrint(String host, File f) throws Exception {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress(host, 515), 6000);
            s.setSoTimeout(10000);
            java.io.DataInputStream in = new java.io.DataInputStream(s.getInputStream());
            OutputStream os = s.getOutputStream();
            os.write(0x02);
            os.write("lp\n".getBytes("US-ASCII"));
            os.flush();
            int ack = in.read();
            if (ack != 0) throw new IOException("queue " + ack);
            String cf = "H" + host + "\nPenjaz\n";
            byte[] cfb = cf.getBytes("US-ASCII");
            os.write(0x02);
            os.write(String.valueOf(cfb.length).getBytes("US-ASCII"));
            os.write(0x20);
            os.write("cfA001enjaz".getBytes("US-ASCII"));
            os.write(0x0a);
            os.write(cfb);
            os.write(0x00);
            os.flush();
            ack = in.read();
            if (ack != 0) throw new IOException("control " + ack);
            os.write(0x03);
            os.write(String.valueOf(f.length()).getBytes("US-ASCII"));
            os.write(0x20);
            os.write("dfA001enjaz".getBytes("US-ASCII"));
            os.write(0x0a);
            try (InputStream fi = new FileInputStream(f)) {
                copy(fi, os);
            }
            os.write(0x00);
            os.flush();
            ack = in.read();
            if (ack != 0) throw new IOException("data " + ack);
        } finally {
            try { s.close(); } catch (Throwable ignored) {}
        }
    }
}
