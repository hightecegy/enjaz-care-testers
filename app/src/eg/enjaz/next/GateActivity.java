package eg.enjaz.next;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * الشاشة اللي بتظهر لما التطبيق يبقى متوقف أو محتاج تحديث.
 * مفيش أي حاجة منها ظاهرة في التطبيق غير لما يكون فيه وقفة فعلية.
 */
public class GateActivity extends Activity {

    private LinearLayout box;
    private TextView status;
    private boolean activated = false;
    private boolean enterShown = false;

    private final android.os.Handler tick = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean closing = false;

    /**
     * 1.54: مستمع القرار — أول ما يوصل رد يقول allowed=true البوابة تتقفل فورًا،
     * من غير ما نستنى الفحص الدوري ولا نطلب منه إعادة تشغيل التطبيق.
     */
    private final Switch.Watch watch = new Switch.Watch() {
        @Override public void onVerdict(int st) {
            android.util.Log.i("switch", "gate watcher state=" + st);
            if (st == Switch.OK) closeAndEnter();
        }
    };

    /** فحص دوري: لو السيرفر قال allowed=true وإحنا لسه على الشاشة، نقفلها فورًا. */
    private final Runnable poll = new Runnable() {
        @Override public void run() {
            try {
                // 1.54: refreshNow بيتجاوز فاصل الـ15 ثانية — 3 ثواني فعلية مش 15
                Switch.refreshNow(GateActivity.this);
                if (Switch.state(GateActivity.this) == Switch.OK) { closeAndEnter(); return; }
            } catch (Throwable ignored) {}
            tick.postDelayed(this, 3000);
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);

        if (Switch.state(this) == Switch.OK) { finish(); return; }
        buildUi();
        Switch.addWatcher(watch);
        Switch.refreshNow(this);
        tick.postDelayed(poll, 3000);
    }

    @Override protected void onDestroy() {
        try { Switch.removeWatcher(watch); } catch (Throwable ignored) {}
        try { tick.removeCallbacks(poll); } catch (Throwable ignored) {}
        super.onDestroy();
    }

    @Override protected void onResume() {
        super.onResume();
        // 1.48: أي رجوع للمقدمة بيعيد الفحص — لو التفعيل تم الشاشة تقفل لوحدها
        int st = Switch.state(this);
        android.util.Log.i("switch", "gate resume state=" + st + " activated=" + activated);
        if (st == Switch.OK) { closeAndEnter(); return; }
    }

    /**
     * يقفل البوابة والتطبيق يكمّل عادي. لو البوابة هي جذر المهمة (مفيش شاشة وراها)
     * بيفتح الشاشة الرئيسية على طول — عشان التطبيق مايتقفلش ويحتاج فتح تاني.
     */
    private void closeAndEnter() {
        if (closing) return;
        closing = true;
        boolean root = false;
        try { root = isTaskRoot(); } catch (Throwable ignored) {}
        android.util.Log.i("switch", "gate close state=" + Switch.state(this) + " taskRoot=" + root);
        if (root) enterApp();
        try { finish(); } catch (Throwable ignored) {}
    }

    /**
     * مسار احتياطي: بيفتح التطبيق على شاشته الرئيسية مباشرة، وبيمسح أي حاجة ورا البوابة.
     * (مش بنبدأ من شاشة البداية عشان ما نعيدش دورة الفحص من الأول.)
     */
    private void enterApp() {
        try {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
            startActivity(i);
        } catch (Throwable ignored) {}
        try { finish(); } catch (Throwable ignored) {}
    }

    /** زرار احتياطي بعد نجاح التفعيل — لو الإغلاق التلقائي ما اشتغلش لأي سبب. */
    private void showEnterButton() {
        if (enterShown || box == null) return;
        enterShown = true;
        Button enter = new Button(this);
        enter.setText("ادخل التطبيق");
        enter.setAllCaps(false);
        enter.setTextSize(16f);
        enter.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { enterApp(); }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, 0);
        box.addView(enter, lp);
    }

    /** مفيش خروج بزر الرجوع — الشاشة بتقفل بس لما الحالة تتحل. */
    @Override public void onBackPressed() { }

    private int dp(int v) { return Math.round(getResources().getDisplayMetrics().density * v); }

    private void buildUi() {
        final int mode = Switch.state(this);
        final boolean update = mode == Switch.UPDATE;

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setBackgroundColor(0xFF0E1116);
        root.setPadding(dp(24), dp(40), dp(24), dp(28));
        root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        TextView title = new TextView(this);
        title.setText(update ? "لازم تحدّث التطبيق" : "التطبيق متوقف");
        title.setTextColor(Color.WHITE);
        title.setTextSize(22f);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(title);

        TextView msg = new TextView(this);
        String m = Switch.message(this);
        if (m == null || m.trim().isEmpty()) {
            m = update ? "فيه نسخة أحدث — نزّلها وكمّل شغلك."
                       : "التطبيق متوقف مؤقتًا. ابعت كود الجهاز اللي تحت وادخل كود التفعيل.";
        }
        msg.setText(m);
        msg.setTextColor(0xFFB9C0CC);
        msg.setTextSize(15f);
        msg.setGravity(Gravity.CENTER);
        msg.setPadding(0, dp(14), 0, dp(22));
        root.addView(msg);

        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);

        if (update) {
            Button upd = new Button(this);
            upd.setText("تحديث");
            upd.setAllCaps(false);
            upd.setTextSize(16f);
            upd.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Switch.UPDATE_URL)));
                    } catch (Throwable ignored) {}
                }
            });
            box.addView(upd);
        } else {
            addStoppedUi();
        }

        root.addView(box);
        setContentView(root);
    }

    private void addStoppedUi() {
        final String dev = Switch.deviceCode(this);

        TextView lbl = new TextView(this);
        lbl.setText("كود الجهاز");
        lbl.setTextColor(0xFF7E8797);
        lbl.setTextSize(12f);
        lbl.setGravity(Gravity.CENTER);
        lbl.setPadding(0, 0, 0, dp(6));
        box.addView(lbl);

        TextView code = new TextView(this);
        code.setText(dev);
        code.setTextColor(Color.WHITE);
        code.setTextSize(20f);
        code.setGravity(Gravity.CENTER);
        code.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        code.setLetterSpacing(0.12f);
        code.setTextIsSelectable(true);
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(0xFF1A1F27);
        cbg.setCornerRadius(dp(12));
        cbg.setStroke(dp(1), 0xFF2C333F);
        code.setBackground(cbg);
        code.setPadding(dp(18), dp(14), dp(18), dp(14));

        // 1.52: زرار نسخ جنب الكود — بينقل الكود لوحده من غير أي نص زيادة
        final TextView copied = new TextView(this);
        copied.setTextColor(0xFF3DDC84);
        copied.setTextSize(12f);
        copied.setGravity(Gravity.CENTER);
        copied.setVisibility(View.GONE);

        Button copyBtn = new Button(this);
        copyBtn.setText("نسخ");
        copyBtn.setAllCaps(false);
        copyBtn.setTextSize(14f);
        copyBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm =
                            (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("device", dev));
                    copied.setText("اتنسخ ✓");
                    copied.setVisibility(View.VISIBLE);
                    tick.postDelayed(new Runnable() {
                        @Override public void run() { copied.setVisibility(View.GONE); }
                    }, 2000);
                } catch (Throwable ignored) {}
            }
        });

        LinearLayout codeRow = new LinearLayout(this);
        codeRow.setOrientation(LinearLayout.HORIZONTAL);
        codeRow.setGravity(Gravity.CENTER_VERTICAL);
        codeRow.addView(code);
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.setMargins(dp(8), 0, 0, 0);
        codeRow.addView(copyBtn, blp);

        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(0, 0, 0, dp(4));
        box.addView(codeRow, clp);
        LinearLayout.LayoutParams cpl = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cpl.setMargins(0, 0, 0, dp(18));
        box.addView(copied, cpl);

        final EditText in = new EditText(this);
        in.setHint("كود التفعيل");
        in.setHintTextColor(0xFF6C7583);
        in.setTextColor(Color.WHITE);
        in.setTextSize(17f);
        in.setSingleLine(true);
        in.setGravity(Gravity.CENTER);
        in.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS);
        GradientDrawable ibg = new GradientDrawable();
        ibg.setColor(0xFF161B22);
        ibg.setCornerRadius(dp(12));
        ibg.setStroke(dp(1), 0xFF2C333F);
        in.setBackground(ibg);
        in.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ilp.setMargins(0, 0, 0, dp(14));
        box.addView(in, ilp);

        final Button act = new Button(this);
        act.setText("تفعيل");
        act.setAllCaps(false);
        act.setTextSize(16f);
        act.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                final String c = in.getText() == null ? "" : in.getText().toString().trim();
                if (c.isEmpty()) {
                    if (status != null) status.setText("اكتب كود التفعيل الأول");
                    return;
                }
                act.setEnabled(false);
                if (status != null) {
                    status.setTextColor(0xFFB9C0CC);
                    status.setText("بيفعّل…");
                }
                Switch.activate(GateActivity.this, c, new Switch.Cb() {
                    @Override public void done(final boolean ok, final String msg) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                act.setEnabled(true);
                                if (status != null) {
                                    status.setTextColor(ok ? 0xFF3DDC84 : 0xFFFF6B6B);
                                    status.setText(msg);
                                }
                                if (ok) {
                                    activated = true;
                                    // 1.48: نقفل على طول — من غير أي ضغطة زيادة
                                    int st = Switch.state(GateActivity.this);
                                    android.util.Log.i("switch", "activate done → state=" + st);
                                    if (st == Switch.OK) {
                                        closeAndEnter();
                                    } else {
                                        showEnterButton();
                                        Switch.refresh(GateActivity.this);
                                    }
                                }
                            }
                        });
                    }
                });
            }
        });
        box.addView(act);

        status = new TextView(this);
        status.setTextColor(0xFFFF6B6B);
        status.setTextSize(13f);
        status.setGravity(Gravity.CENTER);
        status.setPadding(0, dp(12), 0, 0);
        box.addView(status);
    }
}
