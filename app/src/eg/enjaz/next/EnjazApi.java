package eg.enjaz.next;

import android.content.Context;
import android.content.SharedPreferences;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;

import org.json.JSONArray;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Extra JavaScript bridge for the saved-statements tools (PDF save, share, raw printing). */
public class EnjazApi {

    private final MainActivity activity;

    public EnjazApi(MainActivity activity) {
        this.activity = activity;
    }

    private SharedPreferences prefs() {
        return activity.getSharedPreferences("enjaz_prefs", Context.MODE_PRIVATE);
    }

    private void js(final String code) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    WebView w = activity.getWebView();
                    if (w != null) w.evaluateJavascript(code, null);
                } catch (Throwable ignored) {
                }
            }
        });
    }

    private static String q(String s) {
        return org.json.JSONObject.quote(s == null ? "" : s);
    }


    /** طلب HTTP للواجهة: بيرجع الرد عبر window.__httpDone(id, code, body) أو __httpFail(id, msg). */
    @JavascriptInterface
    public void http(final String id, final String method, final String url,
                     final String body, final String token, final String ctype) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection c = null;
                try {
                    c = (HttpURLConnection) new URL(url).openConnection();
                    String m = (method == null || method.trim().length() == 0) ? "GET" : method.trim().toUpperCase();
                    c.setRequestMethod(m);
                    c.setConnectTimeout(15000);
                    c.setReadTimeout(30000);
                    c.setRequestProperty("Content-Type",
                            (ctype == null || ctype.trim().length() == 0) ? "application/json; charset=utf-8" : ctype);
                    if (token != null && token.trim().length() > 0) {
                        c.setRequestProperty("Authorization", "Bearer " + token.trim());
                    }
                    if (body != null && body.length() > 0) {
                        c.setDoOutput(true);
                        byte[] b = body.getBytes(StandardCharsets.UTF_8);
                        c.setFixedLengthStreamingMode(b.length);
                        OutputStream os = c.getOutputStream();
                        os.write(b);
                        os.flush();
                        os.close();
                    }
                    int code = c.getResponseCode();
                    InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
                    String text = "";
                    if (in != null) {
                        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
                        StringBuilder sb = new StringBuilder();
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                        r.close();
                        text = sb.toString();
                    }
                    js("window.__httpDone&&window.__httpDone(" + q(id) + "," + code + "," + q(text) + ")");
                } catch (Throwable t) {
                    js("window.__httpFail&&window.__httpFail(" + q(id) + "," + q(String.valueOf(t.getMessage())) + ")");
                } finally {
                    if (c != null) c.disconnect();
                }
            }
        }).start();
    }

    /** رقم النسخة المقروء من الـAPK نفسه — مش ثابت في الكود عشان ما يبقاش قديم. */
    @JavascriptInterface
    public String appVersionName() {
        try {
            return String.valueOf(activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName);
        } catch (Throwable t) {
            return "";
        }
    }

    @JavascriptInterface
    public int appVersionCode() {
        try {
            return activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    /** يفتح بوابة المجالس ويبدأ إدخال أصناف الفاتورة على القرار. payload = JSON الفاتورة. */
    @JavascriptInterface
    public void openPortalUpload(final String payload) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    android.content.Intent i = new android.content.Intent(activity, SmcPortalActivity.class);
                    i.putExtra("items", payload == null ? "" : payload);
                    activity.startActivityForResult(i, 401);
                } catch (Throwable t) {
                    // ignore
                }
            }
        });
    }

    /** يفتح بوابة المجالس جوه التطبيق على رقم القرار ده. */
    @JavascriptInterface
    public void openPortal(final String decree) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    android.content.Intent i = new android.content.Intent(activity, SmcPortalActivity.class);
                    i.putExtra("decree", decree == null ? "" : decree);
                    activity.startActivity(i);
                } catch (Throwable t) {
                    // ignore
                }
            }
        });
    }

    @JavascriptInterface
    public String readCrashLog() {
        try {
            return CrashLog.lastText();
        } catch (Throwable t) {
            return "";
        }
    }

    @JavascriptInterface
    public void logError(String message) {
        try {
            CrashLog.write(activity, "js-error-" + System.currentTimeMillis(), message == null ? "" : message);
        } catch (Throwable ignored) {
        }
    }

    @JavascriptInterface
    public void deletePdf(String path) {
        try {
            File f = new File(path);
            if (f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    // ---- settings ----

    @JavascriptInterface
    public String printerHost() {
        return prefs().getString("printer_host", "");
    }

    @JavascriptInterface
    public void setPrinterHost(String host) {
        prefs().edit().putString("printer_host", host == null ? "" : host.trim()).apply();
    }

    @JavascriptInterface
    public int printServiceCount() {
        return PdfTools.printServiceCount(activity);
    }

    @JavascriptInterface
    public void openPrintServiceStore() {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                PdfTools.openPrintServiceStore(activity);
            }
        });
    }

    // ---- pdf generation / save / share ----

    @JavascriptInterface
    public void pdfFromPage(final String cbId, final String name) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    PdfTools.renderToPdf(activity.getWebView(), activity, name, new PdfTools.PdfResult() {
                        @Override
                        public void done(File pdf) {
                            js("__pdfDone(" + q(cbId) + "," + q(pdf.getAbsolutePath()) + ")");
                        }

                        @Override
                        public void failed(String message) {
                            CrashLog.write(activity, "pdf-error-" + System.currentTimeMillis(), "pdf render failed: " + message);
                            js("__pdfFail(" + q(cbId) + "," + q(message) + ")");
                        }
                    });
                } catch (Throwable t) {
                    CrashLog.write(activity, "pdf-error-" + System.currentTimeMillis(), "pdfFromPage: " + t);
                    js("__pdfFail(" + q(cbId) + "," + q(String.valueOf(t.getMessage())) + ")");
                }
            }
        });
    }

    @JavascriptInterface
    public void rasterizePdf(final String cbId, final String path, final String name) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    File src = new File(path);
                    File dst = new File(PdfTools.pdfDir(activity), PdfTools.safeName(name) + "-print.pdf");
                    PdfTools.rasterize(src, dst, 200);
                    js("__pdfDone(" + q(cbId) + "," + q(dst.getAbsolutePath()) + ")");
                } catch (Throwable t) {
                    CrashLog.write(activity, "pdf-error-" + System.currentTimeMillis(), "rasterize: " + t);
                    js("__pdfFail(" + q(cbId) + "," + q(String.valueOf(t.getMessage())) + ")");
                }
            }
        }).start();
    }

    @JavascriptInterface
    public void savePdf(final String cbId, final String path, final String name) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String shown = PdfTools.saveToDownloads(activity, new File(path), name);
                    js("__saveDone(" + q(cbId) + "," + q(shown) + ")");
                } catch (Throwable t) {
                    js("__saveFail(" + q(cbId) + "," + q(String.valueOf(t.getMessage())) + ")");
                }
            }
        }).start();
    }

    @JavascriptInterface
    public void sharePdfs(final String pathsJson) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    JSONArray arr = new JSONArray(pathsJson);
                    List<File> files = new ArrayList<>();
                    for (int i = 0; i < arr.length(); i++) {
                        String p = arr.optString(i, "");
                        if (!p.isEmpty()) files.add(new File(p));
                    }
                    final List<File> list = files;
                    activity.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                PdfTools.share(activity, list, "مشاركة الكشوف");
                            } catch (Throwable t) {
                                js("toast(" + q("تعذر فتح المشاركة") + ")");
                            }
                        }
                    });
                } catch (Throwable t) {
                    js("toast(" + q("تعذر فتح المشاركة") + ")");
                }
            }
        }).start();
    }

    @JavascriptInterface
    public void printPdf(final String cbId, final String path, final String name, final int copies) {
        activity.runOnUiThread(new Runnable() {
            @Override
            public void run() {
                try {
                    File src = new File(path);
                    File out = src;
                    if (copies > 1) {
                        out = new File(src.getParentFile(), PdfTools.safeName(name) + "-x" + copies + ".pdf");
                        PdfTools.withCopies(src, out, copies);
                    }
                    PdfTools.printPdf(activity, out, name);
                    js("__printDone(" + q(cbId) + "," + q("system") + ")");
                } catch (Throwable t) {
                    js("__printFail(" + q(cbId) + "," + q(String.valueOf(t.getMessage())) + ")");
                }
            }
        });
    }

    // ---- raw printing ----

    @JavascriptInterface
    public void rawPrint(final String cbId, final String path, final int copies) {
        final String host = printerHost();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (host == null || host.trim().isEmpty()) {
                        js("__printFail(" + q(cbId) + "," + q("no_host") + ")");
                        return;
                    }
                    String tier = PdfTools.printRaw(new File(path), host, 300, copies);
                    js("__printDone(" + q(cbId) + "," + q(tier) + ")");
                } catch (Throwable t) {
                    js("__printFail(" + q(cbId) + "," + q(String.valueOf(t.getMessage())) + ")");
                }
            }
        }).start();
    }
}
