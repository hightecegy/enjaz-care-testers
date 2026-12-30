package eg.enjaz.next;

import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Writes crash and error traces to Download/إنجاز كير so a failure on a real device leaves evidence. */
public final class CrashLog {

    private static final String DIR = "إنجاز كير";
    private static volatile Context appContext;
    private static volatile String last = "";

    public static String lastText() {
        return last;
    }

    private CrashLog() {}

    public static void install(final Context context) {
        appContext = context.getApplicationContext();
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable error) {
                try {
                    StringWriter sw = new StringWriter();
                    error.printStackTrace(new PrintWriter(sw));
                    write(appContext, "crash-" + stamp(), "app=Enjaz Care 1.65\nthread=" + thread.getName() + "\n" + sw.toString());
                } catch (Throwable ignored) {
                }
                if (previous != null) previous.uncaughtException(thread, error);
            }
        });
    }

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
    }

    public static synchronized void write(Context context, String name, String text) {
        if (context == null) return;
        String fileName = name + ".txt";
        last = fileName + "\n" + (text == null ? "" : text);
        byte[] bytes = (text == null ? "" : text).getBytes(java.nio.charset.Charset.forName("UTF-8"));
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues v = new ContentValues();
                v.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                v.put(MediaStore.Downloads.MIME_TYPE, "text/plain");
                v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + DIR);
                Uri uri = context.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                if (uri != null) {
                    try (OutputStream os = context.getContentResolver().openOutputStream(uri)) {
                        if (os != null) {
                            os.write(bytes);
                            os.flush();
                        }
                    }
                    return;
                }
            }
            File dir = context.getExternalFilesDir(DIR);
            if (dir == null) dir = new File(context.getFilesDir(), DIR);
            if (!dir.exists()) dir.mkdirs();
            try (FileOutputStream out = new FileOutputStream(new File(dir, fileName))) {
                out.write(bytes);
                out.flush();
            }
        } catch (Throwable ignored) {
        }
    }
}
