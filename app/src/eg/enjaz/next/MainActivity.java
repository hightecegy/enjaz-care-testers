package eg.enjaz.next;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.print.PrintAttributes;
import android.print.PrintManager;
import android.speech.RecognitionListener;
import android.speech.SpeechRecognizer;
import android.util.Base64;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.JsPromptResult;
import android.webkit.JsResult;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import eg.enjaz.next.MainActivity;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;
import org.json.JSONObject;

/* loaded from: classes.dex */
public class MainActivity extends Activity {
    private String backup;
    private String catalogExcel;
    private ValueCallback<Uri[]> chooser;
    private LinearLayout lockCover;
    private String pricesOnly;
    private FrameLayout root;
    private SpeechRecognizer sr;
    private AlertDialog voiceDlg;
    private boolean voiceDone;
    private TextView voiceTv;
    private WebView web;

    WebView getWebView() {
        return this.web;
    }
    private volatile boolean screenCaptureAllowed = false;
    private String voiceAcc = "";
    private int voiceRuns = 0;
    private String voicePart = "";
    private final Handler vh = new Handler(Looper.getMainLooper());
    private final Runnable vEnd = new Runnable() { // from class: eg.enjaz.next.MainActivity.1
        @Override // java.lang.Runnable
        public void run() {
            if (MainActivity.this.voiceDone) {
                return;
            }
            MainActivity.this.finishVoice();
        }
    };
    private int voiceFails = 0;
    private int voiceGen = 0;
    private boolean srBad = false;
    private boolean externalLaunch = false;
    private boolean authenticated = false;
    private boolean authenticating = false;
    private boolean pendingEnable = false;
    private boolean skipResumeAuth = false;

    /* JADX INFO: Access modifiers changed from: package-private */
    /* renamed from: eg.enjaz.next.MainActivity$2, reason: invalid class name */
    /* loaded from: classes.dex */
    public class AnonymousClass2 implements Runnable {
        private final /* synthetic */ Uri val$uri;

        AnonymousClass2(Uri uri) {
            this.val$uri = uri;
        }

        public /* synthetic */ void lambda$0$MainActivity$2(String str) {
            MainActivity.this.web.evaluateJavascript("beginNativeCatalogExcel()", null);
            int i = 0;
            while (i < str.length()) {
                WebView webView = MainActivity.this.web;
                StringBuilder sb = new StringBuilder("appendNativeCatalogExcel(");
                int i2 = 196608 + i;
                sb.append(JSONObject.quote(str.substring(i, Math.min(i2, str.length()))));
                sb.append(")");
                webView.evaluateJavascript(sb.toString(), null);
                i = i2;
            }
            MainActivity.this.web.evaluateJavascript("finishNativeCatalogExcel()", null);
        }

        public /* synthetic */ void lambda$1$MainActivity$2() {
            MainActivity.this.web.evaluateJavascript("receiveNativeCatalogExcel('','','تعذرت قراءة الملف؛ احفظ نسخة في التنزيلات ثم أعد المحاولة')", null);
        }

        @Override // java.lang.Runnable
        public void run() {
            try {
                InputStream openInputStream = MainActivity.this.getContentResolver().openInputStream(this.val$uri);
                ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
                try {
                    byte[] bArr = new byte[16384];
                    int i = 0;
                    while (true) {
                        int read = openInputStream.read(bArr);
                        if (read == -1) {
                            break;
                        }
                        i += read;
                        if (i > 5242880) {
                            throw new IOException();
                        }
                        byteArrayOutputStream.write(bArr, 0, read);
                    }
                    final String encodeToString = Base64.encodeToString(byteArrayOutputStream.toByteArray(), 2);
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            MainActivity.AnonymousClass2.this.lambda$0$MainActivity$2(encodeToString);
                        }
                    });
                } finally {
                    byteArrayOutputStream.close();
                    if (openInputStream != null) {
                        openInputStream.close();
                    }
                }
            } catch (Throwable th2) {
                MainActivity.this.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        MainActivity.AnonymousClass2.this.lambda$1$MainActivity$2();
                    }
                });
            }
        }
    }

    private void readExcel(Uri uri) {
        new Thread(new AnonymousClass2(uri)).start();
    }

    private Intent voiceIntent() {
        Intent intent = new Intent("android.speech.action.RECOGNIZE_SPEECH");
        intent.putExtra("android.speech.extra.LANGUAGE_MODEL", "free_form");
        intent.putExtra("android.speech.extra.LANGUAGE", "ar-EG");
        intent.putExtra("android.speech.extra.PARTIAL_RESULTS", true);
        intent.putExtra("android.speech.extra.MAX_RESULTS", 1);
        intent.putExtra("calling_package", getPackageName());
        intent.putExtra("android.speech.extra.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 1800L);
        intent.putExtra("android.speech.extra.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 1500L);
        intent.putExtra("android.speech.extra.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS", 3000L);
        return intent;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void finishVoice() {
        this.voiceDone = true;
        this.vh.removeCallbacks(this.vEnd);
        String trim = (String.valueOf(this.voiceAcc) + " " + this.voicePart).trim();
        this.voiceAcc = "";
        this.voicePart = "";
        closeVoice();
        if (trim.length() > 0) {
            deliverVoice(trim);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void restartVoice() {
        this.vh.removeCallbacks(this.vEnd);
        this.voicePart = "";
        this.vh.postDelayed(new Runnable() { // from class: eg.enjaz.next.MainActivity.3
            @Override // java.lang.Runnable
            public void run() {
                MainActivity.this.startSession();
            }
        }, 200L);
    }

    private void deliverVoice(String str) {
        this.web.evaluateJavascript("voiceResult(" + JSONObject.quote("item") + "," + JSONObject.quote(str) + ")", null);
    }

    /* loaded from: classes.dex */
    private class MicView extends View {
        MicView(Context context) {
            super(context);
        }

        @Override // android.view.View
        protected void onDraw(Canvas canvas) {
            float width = getWidth() / 24.0f;
            Paint paint = new Paint(1);
            paint.setColor(Color.parseColor("#0f6b66"));
            float f = width * 12.0f;
            canvas.drawCircle(f, f, f, paint);
            paint.setColor(-1);
            float f2 = 3.0f * width;
            canvas.drawRoundRect(new RectF(9.0f * width, 5.0f * width, 15.0f * width, 14.0f * width), f2, f2, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.6f * width);
            paint.setStrokeCap(Paint.Cap.ROUND);
            float f3 = width * 17.5f;
            canvas.drawArc(new RectF(6.5f * width, 8.0f * width, f3, f3), 0.0f, 180.0f, false, paint);
            canvas.drawLine(f, f3, f, width * 20.0f, paint);
        }

        @Override // android.view.View
        protected void onMeasure(int i, int i2) {
            int i3 = (int) (getResources().getDisplayMetrics().density * 54.0f);
            setMeasuredDimension(i3, i3);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void launchIntentVoice() {
        try {
            Intent intent = new Intent("android.speech.action.RECOGNIZE_SPEECH");
            intent.putExtra("android.speech.extra.LANGUAGE_MODEL", "free_form");
            intent.putExtra("android.speech.extra.LANGUAGE", "ar-EG");
            intent.putExtra("android.speech.extra.PROMPT", "قل الصنف وعدد");
            intent.putExtra("android.speech.extra.MAX_RESULTS", 1);
            this.externalLaunch = true;
            startActivityForResult(intent, 301);
        } catch (Exception e) {
            this.externalLaunch = false;
            Toast.makeText(this, "الإدخال الصوتي غير متاح على هذا الهاتف، استخدم ميكروفون الكيبورد", 1).show();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void voiceUi(String str, String str2) {
        try {
            this.web.evaluateJavascript("if(window.voiceUi)voiceUi(" + JSONObject.quote(str) + "," + JSONObject.quote(str2) + ")", null);
        } catch (Exception e) {
        }
    }

    @JavascriptInterface
    public void stopVoice() {
        runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.4
            @Override // java.lang.Runnable
            public void run() {
                if (MainActivity.this.sr == null || MainActivity.this.voiceDone) {
                    return;
                }
                MainActivity.this.finishVoice();
            }
        });
    }

    private void cancelVoice() {
        if (this.sr != null) {
            this.voiceDone = true;
            this.voiceAcc = "";
            this.voicePart = "";
            closeVoice();
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void closeVoice() {
        boolean z = this.sr != null;
        this.vh.removeCallbacks(this.vEnd);
        try {
            if (this.voiceDlg != null) {
                AlertDialog alertDialog = this.voiceDlg;
                this.voiceDlg = null;
                alertDialog.dismiss();
            }
        } catch (Exception e) {
        }
        try {
            if (this.sr != null) {
                SpeechRecognizer speechRecognizer = this.sr;
                this.sr = null;
                speechRecognizer.cancel();
                speechRecognizer.destroy();
            }
        } catch (Exception e2) {
        }
        if (z) {
            voiceUi("end", "");
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void beginVoice() {
        if (Build.VERSION.SDK_INT < 23 || checkSelfPermission("android.permission.RECORD_AUDIO") == 0) {
            listenVoice();
        } else {
            this.externalLaunch = true;
            requestPermissions(new String[]{"android.permission.RECORD_AUDIO"}, 302);
        }
    }

    @Override // android.app.Activity
    public void onRequestPermissionsResult(int i, String[] strArr, int[] iArr) {
        try {
            super.onRequestPermissionsResult(i, strArr, iArr);
        } catch (Throwable t) {
            CrashLog.write(this, "perm-super-" + i, String.valueOf(t));
        }
        try {
            if (i == 302) {
                this.externalLaunch = false;
                boolean granted = iArr != null && iArr.length > 0 && iArr[0] == 0;
                if (!granted) {
                    Toast.makeText(this, "اسمح للتطبيق باستخدام الميكروفون من إعدادات الهاتف، أو اكتب الصنف", 1).show();
                } else {
                    listenVoice();
                }
            }
        } catch (Throwable t) {
            CrashLog.write(this, "perm-" + i, String.valueOf(t));
        }
    }

    private RecognitionListener makeListener(final int i) {
        return new RecognitionListener() { // from class: eg.enjaz.next.MainActivity.5
            @Override // android.speech.RecognitionListener
            public void onBeginningOfSpeech() {
                if (i == MainActivity.this.voiceGen) {
                    MainActivity.this.vh.removeCallbacks(MainActivity.this.vEnd);
                }
            }

            @Override // android.speech.RecognitionListener
            public void onBufferReceived(byte[] bArr) {
            }

            @Override // android.speech.RecognitionListener
            public void onEndOfSpeech() {
            }

            @Override // android.speech.RecognitionListener
            public void onEvent(int i2, Bundle bundle) {
            }

            @Override // android.speech.RecognitionListener
            public void onReadyForSpeech(Bundle bundle) {
                if (i == MainActivity.this.voiceGen) {
                    MainActivity.this.voiceUi("ready", "");
                }
            }

            @Override // android.speech.RecognitionListener
            public void onRmsChanged(float f) {
            }

            @Override // android.speech.RecognitionListener
            public void onPartialResults(Bundle bundle) {
                if (i != MainActivity.this.voiceGen || MainActivity.this.voiceDone) {
                    return;
                }
                ArrayList<String> stringArrayList = bundle.getStringArrayList("results_recognition");
                MainActivity.this.vh.removeCallbacks(MainActivity.this.vEnd);
                if (stringArrayList == null || stringArrayList.size() <= 0) {
                    return;
                }
                MainActivity.this.voicePart = stringArrayList.get(0);
                MainActivity mainActivity = MainActivity.this;
                mainActivity.voiceUi("part", (String.valueOf(mainActivity.voiceAcc) + " " + stringArrayList.get(0)).trim());
            }

            @Override // android.speech.RecognitionListener
            public void onResults(Bundle bundle) {
                if (i != MainActivity.this.voiceGen || MainActivity.this.voiceDone) {
                    return;
                }
                ArrayList<String> stringArrayList = bundle.getStringArrayList("results_recognition");
                if (stringArrayList == null || stringArrayList.size() <= 0 || stringArrayList.get(0).trim().length() <= 0) {
                    if (MainActivity.this.voicePart.length() > 0) {
                        MainActivity mainActivity = MainActivity.this;
                        mainActivity.voiceAcc = (String.valueOf(mainActivity.voiceAcc) + " " + MainActivity.this.voicePart).trim();
                    }
                } else {
                    MainActivity mainActivity2 = MainActivity.this;
                    mainActivity2.voiceAcc = (String.valueOf(mainActivity2.voiceAcc) + " " + stringArrayList.get(0)).trim();
                }
                MainActivity.this.voicePart = "";
                if (MainActivity.this.voiceAcc.length() > 0 && MainActivity.this.voiceRuns < 6) {
                    MainActivity.this.voiceRuns++;
                    MainActivity mainActivity3 = MainActivity.this;
                    mainActivity3.voiceUi("part", mainActivity3.voiceAcc);
                    MainActivity.this.restartVoice();
                    return;
                }
                MainActivity.this.finishVoice();
            }

            @Override // android.speech.RecognitionListener
            public void onError(int i2) {
                if (i != MainActivity.this.voiceGen || MainActivity.this.voiceDone) {
                    return;
                }
                if (MainActivity.this.voiceAcc.length() > 0 || MainActivity.this.voicePart.length() > 0) {
                    MainActivity.this.finishVoice();
                    return;
                }
                if (i2 == 7 || i2 == 6) {
                    MainActivity.this.voiceDone = true;
                    MainActivity.this.closeVoice();
                    Toast.makeText(MainActivity.this, "ما سمعتش حاجة، اضغط وحاول تاني", 1).show();
                } else if (i2 == 9) {
                    MainActivity.this.voiceDone = true;
                    MainActivity.this.closeVoice();
                    Toast.makeText(MainActivity.this, "اسمح للتطبيق باستخدام الميكروفون من إعدادات الهاتف", 1).show();
                } else if (MainActivity.this.voiceFails >= 4) {
                    MainActivity.this.voiceDone = true;
                    MainActivity.this.closeVoice();
                    MainActivity.this.launchIntentVoice();
                } else {
                    MainActivity.this.voiceFails++;
                    MainActivity.this.srBad = true;
                    MainActivity.this.vh.postDelayed(new Runnable() { // from class: eg.enjaz.next.MainActivity.5.1
                        @Override // java.lang.Runnable
                        public void run() {
                            MainActivity.this.startSession();
                        }
                    }, 750L);
                }
            }
        };
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void startSession() {
        if (this.voiceDone) {
            return;
        }
        this.voiceGen++;
        try {
            if (this.sr != null && this.srBad) {
                SpeechRecognizer speechRecognizer = this.sr;
                this.sr = null;
                try {
                    speechRecognizer.cancel();
                    speechRecognizer.destroy();
                } catch (Exception e) {
                }
            }
            this.srBad = false;
            if (this.sr == null) {
                this.sr = SpeechRecognizer.createSpeechRecognizer(this);
            }
            this.sr.setRecognitionListener(makeListener(this.voiceGen));
            this.voicePart = "";
            this.vh.removeCallbacks(this.vEnd);
            if (this.voiceAcc.length() > 0) {
                this.vh.postDelayed(this.vEnd, 2200L);
            }
            this.sr.startListening(voiceIntent());
        } catch (Exception e2) {
            if (this.voiceAcc.length() > 0) {
                finishVoice();
                return;
            }
            int i = this.voiceFails;
            if (i < 4) {
                this.voiceFails = i + 1;
                this.srBad = true;
                this.vh.postDelayed(new Runnable() { // from class: eg.enjaz.next.MainActivity.6
                    @Override // java.lang.Runnable
                    public void run() {
                        MainActivity.this.startSession();
                    }
                }, 750L);
            } else {
                this.voiceDone = true;
                closeVoice();
                launchIntentVoice();
            }
        }
    }

    private void listenVoice() {
        closeVoice();
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            launchIntentVoice();
            return;
        }
        this.voiceDone = false;
        this.voiceAcc = "";
        this.voicePart = "";
        this.voiceRuns = 0;
        this.voiceFails = 0;
        this.srBad = false;
        voiceUi("start", "");
        startSession();
    }

    @Override // android.app.Activity
    protected void onDestroy() {
        closeVoice();
        super.onDestroy();
    }

    /* JADX INFO: Access modifiers changed from: private */
    public String safePdfName(String str) {
        String trim;
        if (str == null) {
            str = "";
        }
        String replaceAll = str.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ");
        while (true) {
            trim = replaceAll.trim();
            if (!trim.endsWith(".")) {
                break;
            }
            replaceAll = trim.substring(0, trim.length() - 1);
        }
        if (trim.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            trim = trim.substring(0, trim.length() - 4).trim();
        }
        if (trim.length() > 100) {
            trim = trim.substring(0, 100).trim();
        }
        return trim.length() == 0 ? "Enjaz-statement" : trim;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public boolean lockEnabled() {
        return getPreferences(0).getBoolean("lock", false);
    }

    private void cover() {
        LinearLayout linearLayout = this.lockCover;
        if (linearLayout != null) {
            linearLayout.setVisibility(0);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void authenticate() {
        if (this.authenticating) {
            return;
        }
        Intent createConfirmDeviceCredentialIntent = ((KeyguardManager) getSystemService("keyguard")).createConfirmDeviceCredentialIntent("Enjaz", "افتح برمز أو كلمة مرور قفل الهاتف");
        if (createConfirmDeviceCredentialIntent != null) {
            this.authenticating = true;
            startActivityForResult(createConfirmDeviceCredentialIntent, 201);
            return;
        }
        if (lockEnabled()) {
            cover();
        } else {
            this.pendingEnable = false;
            this.lockCover.setVisibility(8);
        }
        Toast.makeText(this, "فعّل قفل الشاشة الآمن من إعدادات الهاتف أولًا", 1).show();
    }

    @Override // android.app.Activity
    protected void onPause() {
        super.onPause();
        cancelVoice();
        if (!lockEnabled() || this.authenticating || this.externalLaunch) {
            return;
        }
        this.authenticated = false;
        cover();
    }

    @Override // android.app.Activity
    protected void onResume() {
        super.onResume();
        switchGateShown = false;
        switchCheck();
        if (!lockEnabled() || this.authenticated) {
            return;
        }
        cover();
        if (this.skipResumeAuth) {
            this.skipResumeAuth = false;
        } else {
            if (this.authenticating) {
                return;
            }
            authenticate();
        }
    }

    /* loaded from: classes.dex */
    public class Bridge {
        public Bridge() {
        }

        @JavascriptInterface
        public void uploadInvoice(final String str, final String str2) {
            new Thread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.upload
                @Override // java.lang.Runnable
                public void run() {
                    String uploadJson = InvoiceUploader.uploadJson(MainActivity.this, str, str2);
                    final String str3 = "window.onInvoiceUpload&&window.onInvoiceUpload(" + JSONObject.quote(uploadJson) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.uploadUi
                        @Override // java.lang.Runnable
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(str3, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public String ownerStatus() {
            try {
                return InvoiceUploader.ownerStatus(MainActivity.this);
            } catch (Throwable t) {
                return "{\"owner\":false}";
            }
        }

        @JavascriptInterface
        public void ownerSignIn(final String email, final String password) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String res = InvoiceUploader.ownerSignIn(MainActivity.this, email, password);
                    final String js = "window.onOwnerSignIn&&window.onOwnerSignIn(" + JSONObject.quote(res) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void ownerSignOut() {
            try {
                InvoiceUploader.ownerSignOut(MainActivity.this);
            } catch (Throwable th) {
            }
        }

        @JavascriptInterface
        public void lookupInvoice(final String decree) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String res = InvoiceUploader.lookupJson(MainActivity.this, decree);
                    final String js = "window.onInvoiceLookup&&window.onInvoiceLookup(" + JSONObject.quote(res) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void checkUpdate() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String res = UpdateCheck.checkJson(MainActivity.this);
                    final String js = "window.onUpdateInfo&&window.onUpdateInfo(" + JSONObject.quote(res) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void openExternal(final String url) {
            MainActivity.this.runOnUiThread(new Runnable() {
                @Override
                public void run() {
                    try {
                        Intent it = new Intent(Intent.ACTION_VIEW, Uri.parse(String.valueOf(url)));
                        it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                        MainActivity.this.startActivity(it);
                    } catch (Throwable th) {
                        CrashLog.write(MainActivity.this, "open-external", String.valueOf(th));
                    }
                }
            });
        }

        @JavascriptInterface
        public void deleteInvoice(final String id, final String decree) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String res = InvoiceUploader.deleteJson(MainActivity.this, id, decree);
                    final String js = "window.onInvoiceDelete&&window.onInvoiceDelete(" + JSONObject.quote(res) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void syncDecreeIndex() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String res = InvoiceUploader.syncDecreeJson(MainActivity.this);
                    final String js = "window.onDecreeSync&&window.onDecreeSync(" + JSONObject.quote(res) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void listInvoices() {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    final String listJson = InvoiceUploader.listJson(MainActivity.this);
                    final String js = "window.onInvoiceList&&window.onInvoiceList(" + JSONObject.quote(listJson) + ")";
                    MainActivity.this.runOnUiThread(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                MainActivity.this.web.evaluateJavascript(js, null);
                            } catch (Throwable th) {
                            }
                        }
                    });
                }
            }).start();
        }

        @JavascriptInterface
        public void setBarColor(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.1
                @Override // java.lang.Runnable
                public void run() {
                    try {
                        int parseColor = Color.parseColor(str);
                        MainActivity.this.getWindow().setNavigationBarColor(parseColor);
                        MainActivity.this.getWindow().setStatusBarColor(parseColor);
                    } catch (Exception e) {
                    }
                }
            });
        }

        @JavascriptInterface
        public void startVoice(String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.2
                @Override // java.lang.Runnable
                public void run() {
                    MainActivity.this.beginVoice();
                }
            });
        }

        public /* synthetic */ void lambda$0$MainActivity$Bridge(String str) {
            if (str == null || str.length() > 2000000 || MainActivity.this.pricesOnly != null) {
                return;
            }
            MainActivity.this.pricesOnly = str;
            try {
                MainActivity.this.saveTextDirect(str, "enjaz-prices-only-" + MainActivity.this.stamp() + ".json",
                        "application/json", "تم حفظ ملف الأسعار", "تعذر حفظ ملف الأسعار");
            } catch (Throwable t) {
                CrashLog.write(MainActivity.this, "save-prices", String.valueOf(t));
            } finally {
                MainActivity.this.pricesOnly = null;
            }
        }

        @JavascriptInterface
        public void savePricesOnly(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$Bridge$Ls-K9aeukG7dO08_bS-Pn7YJTwc
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$0$MainActivity$Bridge(str);
                }
            });
        }

        public /* synthetic */ void lambda$1$MainActivity$Bridge(String str) {
            if (str == null || str.length() > 14000000 || MainActivity.this.catalogExcel != null) {
                return;
            }
            MainActivity.this.catalogExcel = str;
            try {
                MainActivity.this.saveBytesDirect(Base64.decode(str, 0),
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "Enjaz-catalog-" + MainActivity.this.stamp() + ".xlsx",
                        "تم حفظ ملف الأصناف", "تعذر حفظ ملف الأصناف");
            } catch (Throwable t) {
                CrashLog.write(MainActivity.this, "save-catalog", String.valueOf(t));
                Toast.makeText(MainActivity.this, "تعذر حفظ ملف الأصناف", 1).show();
            } finally {
                MainActivity.this.catalogExcel = null;
            }
        }

        @JavascriptInterface
        public void saveCatalogExcel(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$Bridge$6-ryU1mIesCPCCpnWQ2JAT625ug
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$1$MainActivity$Bridge(str);
                }
            });
        }

        public /* synthetic */ void lambda$2$MainActivity$Bridge() {
            try {
                Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
                intent.addCategory("android.intent.category.OPENABLE");
                intent.setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
                MainActivity.this.startActivityForResult(intent, 106);
            } catch (Exception e) {
                MainActivity.this.web.evaluateJavascript("receiveNativeCatalogExcel('','','تعذر فتح مدير الملفات')", null);
            }
        }

        @JavascriptInterface
        public void pickCatalogExcel() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$Bridge$LySdV00hy-d6olrM-UHh-Z2auHY
                @Override // java.lang.Runnable
                public final void run() {
                    MainActivity.Bridge.this.lambda$2$MainActivity$Bridge();
                }
            });
        }

        @JavascriptInterface
        public boolean isScreenCaptureAllowed() {
            return MainActivity.this.screenCaptureAllowed;
        }

        @JavascriptInterface
        public void setScreenCaptureAllowed(final boolean z) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.3
                @Override // java.lang.Runnable
                public void run() {
                    MainActivity.this.screenCaptureAllowed = z;
                    if (z) {
                        MainActivity.this.getWindow().clearFlags(8192);
                    } else {
                        MainActivity.this.getWindow().addFlags(8192);
                    }
                    MainActivity.this.web.evaluateJavascript("if(tab==='security')securityUI()", null);
                }
            });
        }

        @JavascriptInterface
        public boolean isLockEnabled() {
            return MainActivity.this.lockEnabled();
        }

        @JavascriptInterface
        public void setLockEnabled(final boolean z) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.4
                @Override // java.lang.Runnable
                public void run() {
                    if (z) {
                        MainActivity.this.pendingEnable = true;
                        MainActivity.this.authenticate();
                    } else {
                        MainActivity.this.getPreferences(0).edit().putBoolean("lock", false).apply();
                        MainActivity.this.authenticated = true;
                        MainActivity.this.lockCover.setVisibility(8);
                        MainActivity.this.web.evaluateJavascript("securityUI()", null);
                    }
                }
            });
        }

        @JavascriptInterface
        public void exportPDF(final boolean z, final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.5
                @Override // java.lang.Runnable
                public void run() {
                    MainActivity.this.exportPdf(z, str);
                }
            });
        }

        @JavascriptInterface
        public void closeApp() {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.6
                @Override // java.lang.Runnable
                public void run() {
                    MainActivity.this.finishAndRemoveTask();
                }
            });
        }

        @JavascriptInterface
        public void printReport(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.7
                @Override // java.lang.Runnable
                public void run() {
                    try {
                        PrintManager printManager = (PrintManager) MainActivity.this.getSystemService("print");
                        PrintAttributes build = new PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4.asLandscape()).setMinMargins(new PrintAttributes.Margins(394, 394, 394, 394)).setColorMode(1).build();
                        String safePdfName = MainActivity.this.safePdfName(str);
                        printManager.print(safePdfName, MainActivity.this.web.createPrintDocumentAdapter(safePdfName), build);
                    } catch (Exception e) {
                        Toast.makeText(MainActivity.this, "تعذر فتح الطباعة على هذا الجهاز", 1).show();
                    }
                }
            });
        }

        @JavascriptInterface
        public void saveBackup(final String str) {
            MainActivity.this.runOnUiThread(new Runnable() { // from class: eg.enjaz.next.MainActivity.Bridge.8
                @Override // java.lang.Runnable
                public void run() {
                    MainActivity.this.backup = str;
                    try {
                        MainActivity.this.saveTextDirect(str, "Enjaz-backup-" + MainActivity.this.stamp() + ".json",
                                "application/json", "تم حفظ النسخة الاحتياطية", "تعذر حفظ النسخة الاحتياطية");
                    } catch (Throwable t) {
                        CrashLog.write(MainActivity.this, "save-backup", String.valueOf(t));
                    } finally {
                        MainActivity.this.backup = null;
                    }
                }
            });
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public void exportPdf(boolean z, String str) {
        if (!z) {
            new Bridge().printReport(str);
            Toast.makeText(this, "اختر حفظ بتنسيق PDF من قائمة الطابعات", 1).show();
        } else {
            Intent intent = new Intent("android.intent.action.OPEN_DOCUMENT");
            intent.addCategory("android.intent.category.OPENABLE");
            intent.setType("application/pdf");
            startActivityForResult(intent, 104);
        }
    }

    /* renamed from: eg.enjaz.next.MainActivity$8, reason: invalid class name */
    /* loaded from: classes.dex */
    class AnonymousClass8 extends WebChromeClient {
        AnonymousClass8() {
        }

        @Override // android.webkit.WebChromeClient
        public boolean onJsConfirm(WebView webView, String str, String str2, final JsResult jsResult) {
            new AlertDialog.Builder(MainActivity.this).setMessage(str2).setPositiveButton("نعم", new DialogInterface.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$mAhA0tB5KhqD_QH3HsUXTHPOvnU
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    jsResult.confirm();
                }
            }).setNegativeButton("إلغاء", new DialogInterface.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$KVKXqkCPqflXmVRxyxmg5cCslTQ
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    jsResult.cancel();
                }
            }).setOnCancelListener(new DialogInterface.OnCancelListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$iGO-AGGtLjLQFsrYG4sgv0nxJis
                @Override // android.content.DialogInterface.OnCancelListener
                public final void onCancel(DialogInterface dialogInterface) {
                    jsResult.cancel();
                }
            }).show();
            return true;
        }

        @Override // android.webkit.WebChromeClient
        public boolean onJsAlert(WebView webView, String str, String str2, final JsResult jsResult) {
            new AlertDialog.Builder(MainActivity.this).setMessage(str2).setPositiveButton("حسنًا", new DialogInterface.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$t9prchHhfLSQyz5YcA8zRZ8I03o
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    jsResult.confirm();
                }
            }).setOnCancelListener(new DialogInterface.OnCancelListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$IPrg6OyIbxAZFVeKkB3cBmQNZ44
                @Override // android.content.DialogInterface.OnCancelListener
                public final void onCancel(DialogInterface dialogInterface) {
                    jsResult.confirm();
                }
            }).show();
            return true;
        }

        @Override // android.webkit.WebChromeClient
        public boolean onJsPrompt(WebView webView, String str, String str2, String str3, final JsPromptResult jsPromptResult) {
            final EditText editText = new EditText(MainActivity.this);
            editText.setText(str3);
            new AlertDialog.Builder(MainActivity.this).setMessage(str2).setView(editText).setPositiveButton("حفظ", new DialogInterface.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$1TkySYxsfns4YWM_4s9lhELcAw4
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    jsPromptResult.confirm(editText.getText().toString());
                }
            }).setNegativeButton("إلغاء", new DialogInterface.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$E4Ia4eawGJWRJ5YUIfRCp3MlwMQ
                @Override // android.content.DialogInterface.OnClickListener
                public final void onClick(DialogInterface dialogInterface, int i) {
                    jsPromptResult.cancel();
                }
            }).setOnCancelListener(new DialogInterface.OnCancelListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$8$_WOEVr-AeKvB-44c_V149UyMgFI
                @Override // android.content.DialogInterface.OnCancelListener
                public final void onCancel(DialogInterface dialogInterface) {
                    jsPromptResult.cancel();
                }
            }).show();
            return true;
        }

        @Override // android.webkit.WebChromeClient
        public boolean onShowFileChooser(WebView webView, ValueCallback<Uri[]> valueCallback, WebChromeClient.FileChooserParams fileChooserParams) {
            if (MainActivity.this.chooser != null) {
                MainActivity.this.chooser.onReceiveValue(null);
            }
            MainActivity.this.chooser = valueCallback;
            try {
                Intent createIntent = fileChooserParams.createIntent();
                createIntent.addCategory("android.intent.category.OPENABLE");
                MainActivity.this.startActivityForResult(createIntent, 101);
                return true;
            } catch (Exception e) {
                MainActivity.this.chooser = null;
                return false;
            }
        }
    }

    private boolean switchGateShown = false;

    /** مستمع قرار مفتاح الإيقاف: أي رد جديد بيتطبّق فورًا. */
    private final Switch.Watch switchWatch = new Switch.Watch() {
        @Override public void onVerdict(int st) {
            if (st != Switch.OK) showSwitchGate();
        }
    };

    private void switchCheck() {
        try {
            Switch.refresh(this);
            if (Switch.state(this) != Switch.OK) showSwitchGate();
        } catch (Throwable ignored) {
        }
    }

    private void showSwitchGate() {
        if (switchGateShown) return;
        switchGateShown = true;
        runOnUiThread(new Runnable() {
            @Override public void run() {
                try {
                    startActivity(new android.content.Intent(MainActivity.this, GateActivity.class));
                } catch (Throwable ignored) {
                }
            }
        });
    }

    @Override // android.app.Activity
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        this.screenCaptureAllowed = true; // TEST BUILD ONLY: capture allowed so the testers can see the screen
        getWindow().setStatusBarColor(Color.rgb(18, 60, 67));
        getWindow().setNavigationBarColor(Color.rgb(18, 60, 67));
        // TEST BUILD ONLY: FLAG_SECURE not set (screenshots allowed)
        WebView webView = new WebView(this);
        this.web = webView;
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setAllowFileAccess(true);
        settings.setAllowContentAccess(true);
        settings.setAllowFileAccessFromFileURLs(false);
        settings.setAllowUniversalAccessFromFileURLs(false);
        settings.setMixedContentMode(1);
        this.web.setWebViewClient(new WebViewClient() { // from class: eg.enjaz.next.MainActivity.7
            @Override // android.webkit.WebViewClient
            public boolean shouldOverrideUrlLoading(WebView webView2, String str) {
                return !str.equals("file:///android_asset/index.html");
            }
        });
        this.web.setWebChromeClient(new AnonymousClass8());
        try {
            CrashLog.install(this);
        } catch (Throwable ignored) {
        }
        try {
            Switch.addWatcher(switchWatch);
            Switch.firstCheckBlocking(this);
        } catch (Throwable ignored) {
        }
        this.web.addJavascriptInterface(new Bridge(), "Android");
        try {
            this.web.addJavascriptInterface(new EnjazApi(this), "Enjaz");
        } catch (Throwable ignored) {
        }
        FrameLayout frameLayout = new FrameLayout(this);
        this.root = frameLayout;
        frameLayout.addView(this.web);
        LinearLayout linearLayout = new LinearLayout(this);
        this.lockCover = linearLayout;
        linearLayout.setOrientation(1);
        this.lockCover.setGravity(17);
        this.lockCover.setBackgroundColor(Color.rgb(18, 60, 67));
        TextView textView = new TextView(this);
        textView.setText("Enjaz مقفل");
        textView.setTextColor(-1);
        textView.setTextSize(25.0f);
        this.lockCover.addView(textView);
        Button button = new Button(this);
        button.setText("فتح برمز الهاتف");
        button.setOnClickListener(new View.OnClickListener() { // from class: eg.enjaz.next.-$$Lambda$MainActivity$qX6IEV1iPxuR_k5b-S-PpYEwJ8U
            @Override // android.view.View.OnClickListener
            public final void onClick(View view) {
                MainActivity.this.lambda$0$MainActivity(view);
            }
        });
        this.lockCover.addView(button);
        this.root.addView(this.lockCover, new FrameLayout.LayoutParams(-1, -1));
        this.lockCover.setVisibility(lockEnabled() ? 0 : 8);
        setContentView(this.root);
        this.web.loadUrl("file:///android_asset/index.html");
    }

    public /* synthetic */ void lambda$0$MainActivity(View view) {
        authenticate();
    }

    /**
     * Result delivery for every startActivityForResult in this app (101 file picker, 102 backup save,
     * 104 old PDF share, 105 catalog export, 106 catalog import, 107 prices export, 201 screen lock,
     * 301 voice input). Every branch tolerates RESULT_CANCELED and a null Intent, and nothing may throw
     * out of here: an exception on this path kills the whole process ("Failure delivering result").
     */
    @Override // android.app.Activity
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        try {
            super.onActivityResult(requestCode, resultCode, data);
        } catch (Throwable t) {
            CrashLog.write(this, "result-super-" + requestCode, String.valueOf(t));
        }
        boolean ok = resultCode == RESULT_OK;
        Uri uri = data == null ? null : data.getData();
        try {
            if (requestCode == 101) {
                ValueCallback<Uri[]> callback = this.chooser;
                this.chooser = null;
                if (callback != null) {
                    Uri[] picked = null;
                    try {
                        picked = WebChromeClient.FileChooserParams.parseResult(resultCode, data);
                    } catch (Throwable t) {
                        picked = null;
                    }
                    callback.onReceiveValue(picked);
                }
                return;
            }
            if (requestCode == 401) {
                String res = data == null ? "" : String.valueOf(data.getStringExtra("result") == null ? "" : data.getStringExtra("result"));
                this.web.evaluateJavascript("window.onPortalUpload&&window.onPortalUpload(" + JSONObject.quote(res) + ")", null);
                return;
            }
            if (requestCode == 301) {
                this.externalLaunch = false;
                if (!ok || data == null) {
                    return;
                }
                ArrayList<String> results = data.getStringArrayListExtra("android.speech.extra.RESULTS");
                if (results == null || results.size() == 0) {
                    return;
                }
                this.web.evaluateJavascript("voiceResult(\"item\"," + JSONObject.quote(results.get(0)) + ")", null);
                return;
            }
            if (requestCode == 201) {
                this.authenticating = false;
                if (!ok) {
                    this.skipResumeAuth = true;
                    this.pendingEnable = false;
                    this.web.evaluateJavascript("if(tab==='security')securityUI()", null);
                    return;
                }
                this.authenticated = true;
                if (this.pendingEnable) {
                    getPreferences(0).edit().putBoolean("lock", true).apply();
                }
                this.pendingEnable = false;
                if (this.lockCover != null) {
                    this.lockCover.setVisibility(8);
                }
                this.web.evaluateJavascript("if(tab==='security')securityUI()", null);
                return;
            }
            if (requestCode == 106) {
                if (!ok || uri == null) {
                    return;
                }
                readExcel(uri);
                return;
            }
            if (requestCode == 104) {
                if (!ok || uri == null) {
                    return;
                }
                Intent share = new Intent("android.intent.action.SEND");
                share.setType("application/pdf");
                share.putExtra("android.intent.extra.STREAM", uri);
                share.setClipData(android.content.ClipData.newRawUri("PDF", uri));
                share.addFlags(1);
                startActivity(Intent.createChooser(share, "مشاركة التقرير"));
                return;
            }
            if (requestCode == 105 || requestCode == 107 || requestCode == 102) {
                // The old "choose where to save" path. Saving now goes straight to Download/إنجاز كير,
                // so this branch only runs if a picker result still arrives; it never assumes data.
                String text = null;
                String mime = "application/json";
                String fileName = "Enjaz-file-" + stamp() + ".json";
                if (requestCode == 102) {
                    text = this.backup;
                } else if (requestCode == 107) {
                    text = this.pricesOnly;
                } else {
                    text = this.catalogExcel;
                    mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
                    fileName = "Enjaz-catalog-" + stamp() + ".xlsx";
                }
                if (requestCode == 105) {
                    this.catalogExcel = null;
                } else if (requestCode == 107) {
                    this.pricesOnly = null;
                } else {
                    this.backup = null;
                }
                if (!ok || uri == null || text == null) {
                    return;
                }
                byte[] bytes;
                try {
                    bytes = requestCode == 105 ? Base64.decode(text, 0) : text.getBytes("UTF-8");
                } catch (Throwable t) {
                    Toast.makeText(this, "تعذر حفظ الملف", 1).show();
                    return;
                }
                try {
                    OutputStream os = getContentResolver().openOutputStream(uri);
                    if (os == null) {
                        throw new IOException("open");
                    }
                    try {
                        os.write(bytes);
                        os.flush();
                    } finally {
                        os.close();
                    }
                    Toast.makeText(this, "تم حفظ الملف", 1).show();
                } catch (Throwable t) {
                    CrashLog.write(this, "result-save-" + requestCode, String.valueOf(t));
                    Toast.makeText(this, "تعذر حفظ الملف", 1).show();
                }
                return;
            }
        } catch (Throwable t) {
            CrashLog.write(this, "result-" + requestCode, "code=" + requestCode + " result=" + resultCode + " data=" + (data == null ? "null" : "present") + "\n" + stack(t));
            Toast.makeText(this, "حصل خطأ غير متوقع، التفاصيل في سجل الأخطاء", Toast.LENGTH_SHORT).show();
        }
    }

    @Override // android.app.Activity
    protected void onNewIntent(Intent intent) {
        try {
            super.onNewIntent(intent);
        } catch (Throwable t) {
            CrashLog.write(this, "new-intent", String.valueOf(t));
        }
    }

    private static String stack(Throwable t) {
        java.io.StringWriter sw = new java.io.StringWriter();
        t.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }

    private String stamp() {
        return new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new java.util.Date());
    }

    private void saveTextDirect(String text, String fileName, String mime, String okMsg, String failMsg) {
        if (text == null) {
            Toast.makeText(this, failMsg, 1).show();
            return;
        }
        try {
            saveBytesDirect(text.getBytes("UTF-8"), mime, fileName, okMsg, failMsg);
        } catch (Throwable t) {
            CrashLog.write(this, "save-text", String.valueOf(t));
            Toast.makeText(this, failMsg, 1).show();
        }
    }

    private void saveBytesDirect(byte[] bytes, String mime, String fileName, String okMsg, String failMsg) {
        try {
            String path = PdfTools.saveBytesToDownloads(this, bytes, mime, fileName);
            Toast.makeText(this, okMsg + "\n" + path, Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            CrashLog.write(this, "save-bytes", String.valueOf(t));
            Toast.makeText(this, failMsg, 1).show();
        }
    }

    @Override // android.app.Activity
    public void onBackPressed() {
        if (this.sr != null) {
            cancelVoice();
        } else if (!lockEnabled() || this.authenticated) {
            this.web.evaluateJavascript("handleAndroidBack()", null);
        } else {
            finishAndRemoveTask();
        }
    }
}
