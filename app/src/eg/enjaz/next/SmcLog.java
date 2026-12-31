package eg.enjaz.next;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * سجل محاولة الرفع على موقع المجالس (smc.smcegy.com).
 *
 * كل سطر بياخد وقته، وبيتكتب على الموبايل في files/logs جوه التطبيق — مفيش سيرفر.
 * الزرار «صدّر لوج» في شاشة الرفع بيبعت الملف لشير شيت الجهاز.
 */
final class SmcLog {

    private static final SimpleDateFormat TS = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US);
    private static final StringBuilder buf = new StringBuilder();

    private static File dir;
    private static File current;
    private static FileOutputStream out;
    private static String attempt = "";

    private SmcLog() {}

    static synchronized void start(Context c, String decree, String dept, String date, int count) {
        close();
        buf.setLength(0);
        attempt = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
        current = new File(dir(c), "enjaz-upload-log-" + attempt + ".txt");
        try {
            out = new FileOutputStream(current, false);
        } catch (Throwable t) {
            out = null;
        }
        line("=== محاولة رفع فاتورة نفقة الدولة ===");
        line("التطبيق: Enjaz Care " + version(c));
        line("الجهاز: " + Build.MANUFACTURER + " " + Build.MODEL
                + " — أندرويد " + Build.VERSION.RELEASE + " (SDK " + Build.VERSION.SDK_INT + ")");
        line("رقم القرار: " + nz(decree));
        line("القسم: " + nz(dept));
        line("تاريخ العملية: " + nz(date));
        line("عدد الأصناف: " + count);
    }

    static synchronized boolean active() {
        return out != null && current != null;
    }

    /** سطر حر — بيتكتب بوقته. */
    static synchronized void line(String text) {
        String row = TS.format(new Date()) + "  " + (text == null ? "" : text) + "\n";
        buf.append(row);
        if (out != null) {
            try {
                out.write(row.getBytes("UTF-8"));
                out.flush();
            } catch (Throwable ignored) {
            }
        }
    }

    /** خطوة ونتيجتها: تمام / مالقاش العنصر / استنى. */
    static synchronized void step(String label, String result) {
        line("خطوة: " + nz(label) + " → " + nz(result));
    }

    static synchronized void fail(String label, String reason) {
        line("فشل: " + nz(label) + " → السبب: " + nz(reason));
    }

    static synchronized void info(String text) {
        line(text);
    }

    /** آخر ملف لوج — للتصدير. */
    static synchronized File file(Context c) {
        if (current != null && current.exists() && current.length() > 0) return current;
        File[] all = dir(c).listFiles();
        if (all == null) return null;
        File newest = null;
        for (File f : all) {
            if (f == null || !f.isFile()) continue;
            if (newest == null || f.lastModified() > newest.lastModified()) newest = f;
        }
        return newest;
    }

    /** بيفتح شير شيت الجهاز على ملف اللوج. بيرجع false لو مفيش لوج. */
    static boolean share(Context c, String title) {
        File f = file(c);
        if (f == null || !f.exists()) return false;
        try {
            Uri uri = LogProvider.uriFor(f);
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.putExtra(Intent.EXTRA_SUBJECT, f.getName());
            send.putExtra(Intent.EXTRA_TEXT, "سجل أخطاء رفع فاتورة نفقة الدولة — Enjaz Care");
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            send.setClipData(ClipData.newRawUri("log", uri));
            Intent chooser = Intent.createChooser(send, title);
            chooser.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(chooser);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static File dir(Context c) {
        if (dir == null) {
            dir = new File(c.getFilesDir(), "logs");
            try {
                dir.mkdirs();
            } catch (Throwable ignored) {
            }
        }
        return dir;
    }

    private static void close() {
        try {
            if (out != null) out.close();
        } catch (Throwable ignored) {
        }
        out = null;
    }

    private static String version(Context c) {
        try {
            return String.valueOf(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName);
        } catch (Throwable t) {
            return "?";
        }
    }

    private static String nz(String s) {
        return s == null || s.trim().isEmpty() ? "(فاضي)" : s.trim();
    }
}
