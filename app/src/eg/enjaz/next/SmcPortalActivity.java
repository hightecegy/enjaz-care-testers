package eg.enjaz.next;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.graphics.Color;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.View;
import android.view.WindowManager;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/**
 * بوابة المستشفيات على موقع المجالس (smc.smcegy.com) جوه التطبيق.
 * نفس طريقة سكان.تك: بيانات الدخول متخزنة مشفّرة، بتتملى لوحدها، والجلسة بتفضل محفوظة
 * مفيش أي تعامل مع الدخول ولا كود التحقق: هو بيدخل بإيده ويفتح صفحة رقم القرار،
 * وبعدها بيدوس «ابدأ» في التطبيق فيكمّل الإدخال من الصفحة اللي هو عليها.
 */
public class SmcPortalActivity extends Activity {

    private static final String HOME = "https://smc.smcegy.com/smc";
    private static final String DECREES = "https://smc.smcegy.com/smc/Decrees";
    private static final String DESKTOP_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private WebView web;
    private String decree = "";
    private String payload = "";
    private boolean flowStarted = false;
    private SmcItemsFlow flow;
    private String lastReportJson = "";
    private Button reportBtn;
    private TextView status;
    private String result = "";
    private boolean finishedOk = false;
    private String dept = "";
    private String opDate = "";
    private int itemsCount = 0;
    private static final String PREFS = "smc_portal";
    private static final String PREF_LAST_URL = "last_url";

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        try { getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable ignored) {}
        decree = getIntent() == null ? "" : String.valueOf(getIntent().getStringExtra("decree") == null ? "" : getIntent().getStringExtra("decree"));
        payload = getIntent() == null ? "" : String.valueOf(getIntent().getStringExtra("items") == null ? "" : getIntent().getStringExtra("items"));
        if (!payload.isEmpty()) {
            try {
                org.json.JSONObject o = new org.json.JSONObject(payload);
                String d = o.optString("decree", "");
                if (!d.isEmpty()) decree = d;
                dept = o.optString("dept", "");
                opDate = o.optString("date", "");
                org.json.JSONArray arr = o.optJSONArray("items");
                itemsCount = arr == null ? 0 : arr.length();
            } catch (Throwable ignored) {
            }
        }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Color.rgb(18, 60, 67));
        bar.setPadding(dp(6), dp(6), dp(6), dp(6));

        bar.addView(btn("رجوع", new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        }));
        TextView title = new TextView(this);
        title.setText("موقع المجالس");
        title.setTextColor(Color.WHITE);
        title.setTextSize(16);
        title.setGravity(android.view.Gravity.CENTER);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        title.setLayoutParams(tp);
        bar.addView(title);
        Button startBtn = btn("ابدأ", new View.OnClickListener() {
            public void onClick(View v) { startUpload(); }
        });
        startBtn.setTextColor(Color.WHITE);
        startBtn.setBackgroundColor(Color.rgb(15, 130, 92));
        bar.addView(startBtn);
        bar.addView(btn("صدّر لوج", new View.OnClickListener() {
            public void onClick(View v) { exportLog(); }
        }));
        root.addView(bar);

        web = new WebView(this);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setLoadWithOverviewMode(true);
        s.setUseWideViewPort(true);
        s.setBuiltInZoomControls(true);
        s.setDisplayZoomControls(false);
        s.setSupportZoom(true);
        s.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        s.setUserAgentString(DESKTOP_UA);
        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(web, true);
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView v, String url, android.graphics.Bitmap icon) {
                forceDesktop();
            }
            @Override public void onPageFinished(WebView v, String url) {
                try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
                forceDesktop();
                try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
                try {
                    if (url != null && url.startsWith("https://smc.smcegy.com")) {
                        getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_LAST_URL, url).apply();
                    }
                } catch (Throwable ignored) {}
                SmcLog.info("الصفحة اللي فتحت: " + url);
            }
        });
        web.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onJsAlert(WebView v, String url, String message, final android.webkit.JsResult result) {
                SmcLog.info("رسالة الموقع: " + (message == null ? "" : message));
                result.confirm();
                try { if (flow != null) flow.noteSiteMessage(message); } catch (Throwable ignored) {}
                return true;
            }
            @Override public boolean onJsConfirm(WebView v, String url, String message, final android.webkit.JsResult result) {
                SmcLog.info("سؤال من الموقع (اتوافق عليه): " + (message == null ? "" : message));
                result.confirm();
                return true;
            }
        });
        root.addView(web, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        status = new TextView(this);
        status.setTextColor(Color.rgb(18, 60, 67));
        status.setTextSize(13);
        status.setPadding(dp(10), dp(6), dp(10), dp(6));
        status.setBackgroundColor(Color.rgb(233, 245, 239));
        status.setText(payload.isEmpty()
                ? "اتصفح الموقع بحساب المستشفى"
                : "دخّل بإيدك، افتح صفحة البحث عن قرار، وبعدين دوس «ابدأ»");
        root.addView(status);

        reportBtn = btn("تقرير الأصناف", new View.OnClickListener() {
            public void onClick(View v) {
                showReportDialog();
            }
        });
        reportBtn.setVisibility(View.GONE);
        root.addView(reportBtn);

        setContentView(root);
        web.loadUrl(HOME);
    }

    /**
     * الموقع بيقول <meta viewport content="width=device-width"> فبيطلع بشكل الموبايل مهما كان الـ UA.
     * هنا بنخلي عرض التخطيط 1280 (نفس عرض الديسكتوب) وبنصغّر العرض عشان يبان زي «Desktop site».
     */
    private void forceDesktop() {
        String js =
            "(function(){function fix(){var h=document.head;if(!h)return false;" +
            "var m=h.querySelector('meta[name=viewport]');" +
            "if(!m){m=document.createElement('meta');m.setAttribute('name','viewport');h.appendChild(m);}" +
            "var sw=(window.screen&&window.screen.width)?window.screen.width:412;" +
            "var sc=Math.round((sw/1280)*1000)/1000;" +
            "var c='width=1280, initial-scale='+sc+', maximum-scale=5, user-scalable=yes';" +
            "if(m.getAttribute('content')!==c)m.setAttribute('content',c);return true;}" +
            "if(!fix()){var n=0,t=setInterval(function(){if(fix()||++n>50)clearInterval(t);},100);}})();";
        try {
            web.evaluateJavascript(js, null);
        } catch (Throwable ignored) {
        }
    }

    private Button btn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(13);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        return b;
    }

    private int dp(int v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics());
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    /** زر «ابدأ»: بيكتب رقم القرار في خانته ويرسل الفورم على طول — من غير ما يلف في الصفحة. */
    private void startUpload() {
        if (flowStarted) { toast("الإدخال بدأ خلاص"); return; }
        String num = decree == null ? "" : decree.trim();
        if (num.isEmpty()) { toast("مفيش رقم قرار في الفاتورة"); return; }
        SmcLog.start(this, num, dept, opDate, itemsCount);
        PortalKeepAliveService.start(this);
        SmcLog.info("دوس «ابدأ» — الصفحة الحالية: " + (web.getUrl() == null ? "" : web.getUrl()));
        status.setText("بكتب رقم القرار " + num + " وبرسل البحث");
        startFlow();
    }

    /** دايلوج التقرير: سطر الملخص + الأصناف اللي فشلت بس. التفصيل الكامل في اللوج. */
    private void showReportDialog() {
        String okS = "0", totS = "0", sumS = "", invS = "";
        java.util.List<String> fails = new java.util.ArrayList<String>();
        try {
            org.json.JSONObject r = new org.json.JSONObject(lastReportJson == null || lastReportJson.isEmpty() ? "{}" : lastReportJson);
            okS = String.valueOf(r.optInt("ok", 0));
            totS = String.valueOf(r.optInt("total", 0));
            sumS = r.optString("sum", "");
            invS = r.optString("invoice", "");
            org.json.JSONArray fa = r.optJSONArray("fails");
            if (fa != null) {
                for (int i = 0; i < fa.length(); i++) {
                    org.json.JSONObject f = fa.optJSONObject(i);
                    if (f == null) continue;
                    fails.add("✗ " + f.optString("name") + " (كود " + f.optString("code") + ") — مبلغ "
                            + f.optString("amt") + " — " + f.optString("why"));
                }
            }
        } catch (Throwable ignored) {
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(18), dp(14), dp(18), dp(8));

        TextView head = new TextView(this);
        head.setText("نجح " + okS + " من " + totS);
        head.setTextSize(20);
        head.setTextColor(Color.rgb(91, 58, 30));
        head.setTypeface(null, android.graphics.Typeface.BOLD);
        box.addView(head);

        if (!sumS.isEmpty()) {
            TextView sum = new TextView(this);
            sum.setText("إجمالي الأصناف: " + sumS + (invS.isEmpty() ? "" : " — إجمالي الفاتورة الشهرية على الموقع: " + invS));
            sum.setTextSize(13);
            sum.setTextColor(Color.rgb(110, 90, 70));
            sum.setPadding(0, dp(4), 0, dp(8));
            box.addView(sum);
        }

        if (fails.isEmpty()) {
            TextView okAll = new TextView(this);
            okAll.setText("✓ كل الأصناف نزلت على القرار");
            okAll.setTextSize(15);
            okAll.setTextColor(Color.rgb(31, 138, 76));
            okAll.setPadding(0, dp(6), 0, dp(4));
            box.addView(okAll);
        } else {
            TextView lbl = new TextView(this);
            lbl.setText("اللي مش نازل:");
            lbl.setTextSize(14);
            lbl.setTextColor(Color.rgb(179, 38, 30));
            lbl.setTypeface(null, android.graphics.Typeface.BOLD);
            lbl.setPadding(0, dp(2), 0, dp(4));
            box.addView(lbl);
            for (int i = 0; i < fails.size(); i++) {
                TextView t = new TextView(this);
                t.setText(fails.get(i));
                t.setTextSize(13);
                t.setTextColor(Color.rgb(120, 40, 35));
                t.setPadding(0, dp(2), 0, dp(2));
                box.addView(t);
            }
        }

        ScrollView sc = new ScrollView(this);
        sc.addView(box);

        new AlertDialog.Builder(this)
                .setTitle("تقرير الأصناف")
                .setView(sc)
                .setPositiveButton("إغلاق", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                    }
                })
                .setNeutralButton("اللوج الكامل", new DialogInterface.OnClickListener() {
                    public void onClick(DialogInterface d, int w) {
                        exportLog();
                    }
                })
                .show();
    }

    /** بيصدّر ملف اللوج ويفتح شير شيت الجهاز. */
    private void exportLog() {
        if (!SmcLog.share(this, "صدّر لوج الرفع")) {
            toast("مفيش لوج لسه — دوس «ابدأ» الأول وبعدها صدّره");
            return;
        }
        SmcLog.info("اتصدّر اللوج من الزرار");
    }

    private void startFlow() {
        if (flowStarted) return;
        flowStarted = true;
        org.json.JSONArray items = new org.json.JSONArray();
        String date = "";
        try {
            org.json.JSONObject o = new org.json.JSONObject(payload);
            items = o.optJSONArray("items") == null ? new org.json.JSONArray() : o.getJSONArray("items");
            date = o.optString("date", "");
        } catch (Throwable ignored) {
        }
        status.setText("بدأ الإدخال — " + items.length() + " صنف");
        flow = new SmcItemsFlow(web, new SmcItemsFlow.Ui() {
            @Override public void log(final String line) {
                runOnUiThread(new Runnable() { public void run() { status.setText(line); } });
            }
            @Override public void done(boolean ok, String summary, int added, int total, String error, String reportJson) {
                finishedOk = ok;
                StringBuilder sb = new StringBuilder();
                sb.append("{\"ok\":").append(ok);
                sb.append(",\"added\":").append(added);
                sb.append(",\"total\":").append(total);
                sb.append(",\"decree\":").append(org.json.JSONObject.quote(decree));
                sb.append(",\"error\":").append(org.json.JSONObject.quote(error == null ? "" : error));
                sb.append(",\"review\":").append(org.json.JSONObject.quote(summary == null ? "" : summary));
                sb.append("}");
                result = sb.toString();
                lastReportJson = reportJson == null ? "" : reportJson;
                PortalKeepAliveService.stop(SmcPortalActivity.this);
                try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
                final String report = (summary == null || summary.isEmpty())
                        ? ("نجح " + added + " من " + total) : summary;
                final String line = ok
                        ? "تم إدخال " + added + " من " + total
                        : "وقفت: " + (error == null ? "" : error) + " (اتضاف " + added + " من " + total + ")";
                final String firstLine = report.indexOf('\n') >= 0 ? report.substring(0, report.indexOf('\n')) : report;
                if (!ok) captureFailurePage();
                runOnUiThread(new Runnable() {
                    public void run() {
                        status.setText(line);
                        if (reportBtn != null) reportBtn.setVisibility(View.VISIBLE);
                        Toast.makeText(SmcPortalActivity.this, firstLine, Toast.LENGTH_LONG).show();
                        showReportDialog();
                    }
                });
            }
        }, decree, date, items);
        flow.start();
    }

    /** بيرجّع نص JS زي ما هو، وبيفكّ أي حروف عربية متشفّرة. */
    private static String unjson(String raw) {
        if (raw == null) return "";
        try {
            return new org.json.JSONArray("[" + raw + "]").getString(0);
        } catch (Throwable t) {
            return raw.replace("\"", "").trim();
        }
    }

    /** بيسجّل الصفحة اللي وقف عليها ورسالة الموقع نفسها لو ظاهرة. */
    private void captureFailurePage() {
        web.evaluateJavascript("(function(){" +
            "var out='الصفحة: '+(location.href||'');" +
            "var sels=['.validation-summary-errors','.field-validation-error','.alert','.alert-danger','.text-danger','.error','.toast-message','#msg','.message'];var seen=[],i,j;" +
            "for(i=0;i<sels.length;i++){var n=document.querySelectorAll(sels[i]);" +
            "for(j=0;j<n.length;j++){var t=(n[j].textContent||'').replace(/\\s+/g,' ').trim();" +
            "if(t&&seen.indexOf(t)<0){seen.push(t);}}}" +
            "if(seen.length)out+=' | رسالة الموقع: '+seen.join(' / ');" +
            "var t=document.getElementById('decreeTreatmentProcTable');var rc=0;" +
            "if(t){for(var ri=1;ri<t.rows.length;ri++){var cs=[].slice.call(t.rows[ri].cells).map(function(c){return (c.textContent||'').replace(/\\s+/g,' ').trim();});" +
            "var tx=cs.join('|'),nm=/[\\u0600-\\u06FF]/.test(tx),mo=false,dt2=false;" +
            "for(var rj=0;rj<cs.length;rj++){var sv=cs[rj].replace(/,/g,'');" +
            "if(/\\d+(\\.\\d+)?/.test(sv))mo=true;" +
            "if(/\\d{4}-\\d{2}-\\d{2}/.test(cs[rj])||/\\d{1,2}\\/\\d{1,2}\\/\\d{4}/.test(cs[rj]))dt2=true;}" +
            "if(nm&&mo&&dt2)rc++;}" +
            "out+=' | صفوف الأصناف على القرار: '+rc;}" +
            "return out;})()",
            new android.webkit.ValueCallback<String>() {
                @Override public void onReceiveValue(String v) {
                    SmcLog.info("مكان الوقوف — " + unjson(v));
                }
            });
    }

    private void finishWithResult() {
        try {
            android.content.Intent out = new android.content.Intent();
            out.putExtra("result", result == null ? "" : result);
            setResult(RESULT_OK, out);
        } catch (Throwable ignored) {
        }
        finish();
    }

    @Override
    public void onBackPressed() {
        if (result != null && !result.isEmpty()) { finishWithResult(); return; }
        if (web != null && web.canGoBack()) { web.goBack(); return; }
        super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        try { PortalKeepAliveService.stop(this); } catch (Throwable ignored) {}
        try { getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); } catch (Throwable ignored) {}
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    /** رجوع للتطبيق: مش بنعمل ريلود للصفحة إلا لو فعلاً فاضية — عشان الجلسة ما تتكسرش. */
    @Override
    protected void onResume() {
        super.onResume();
        try {
            String cur = web == null ? null : web.getUrl();
            if (cur == null || cur.isEmpty() || "about:blank".equals(cur)) {
                String last = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_LAST_URL, HOME);
                web.loadUrl(last == null || last.isEmpty() ? HOME : last);
            } else {
                forceDesktop();
            }
        } catch (Throwable ignored) {}
    }

    @Override
    protected void onPause() {
        try { CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
        super.onPause();
    }
}
