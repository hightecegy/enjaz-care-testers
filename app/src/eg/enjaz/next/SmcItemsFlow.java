package eg.enjaz.next;

import android.os.Handler;
import android.os.Looper;
import android.webkit.ValueCallback;
import android.webkit.WebView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * إدخال أصناف فاتورة نفقة الدولة على موقع المجالس (smc.smcegy.com).
 *
 * المسار (اتأكد منه على الموقع الحقيقي 31 ديسمبر 2026، نسخة الديسكتوب):
 *  - /smc/Decrees: #decreeID + #searchBtn، والنتيجة في #requestTable، والقرار على
 *    /smc/DecreeTreatmentProcedure/Create/&lt;رقم القرار&gt;.
 *  - الأدوية: #drugsBtn («صرف دواء») → #drugsModal: #drugCode + زر «بحث»،
 *    الصف بيظهر في #drugsEditableTableBody بمعرّف tr = كود الدواء، وفيه
 *    input.Quantity و input.TotalSellingPrice و input#dt_&lt;الكود&gt; و textarea.Notes
 *    (وبيتنسخ في #notes_&lt;الكود&gt; عند التغيير)، وبعد كده #addDrugBtn «إضافة»
 *    وبعدهم #finishDrugBtn «حفظ».
 *  - المستلزمات: #itemsBtn («المستلزمات الطبية») → #proceduresModal: #procCode + «بحث»،
 *    الصف tr = كود المستلزم، وفيه input.Quantity و input.ProcPrice (سعر الوحدة)
 *    و input.ProcDate و textarea.Notes، وبعدهم #addProcBtn ثم #finishProcedureBtn.
 *  - التحقق: #decreeTreatmentProcTable على صفحة القرار.
 *
 * القواعد: مفيش حذف ولا تعديل لصف موجود، وأول فشل بيوقف كل حاجة ويقول السبب،
 * ومفيش «تم» قبل ما الصفوف تبان على صفحة القرار.
 */
final class SmcItemsFlow {

    interface Ui {
        void log(String line);

        /** added = عدد الصفوف اللي اتأكدت، total = عدد أصناف الفاتورة. */
        void done(boolean ok, String summary, int added, int total, String error, String reportJson);
    }

    /** صفحة القرار نفسها — بتفتح بالعنوان ده مباشرة. */
    private static final String DECREE_URL = "https://smc.smcegy.com/smc/DecreeTreatmentProcedure/Create/";

    private static final class Step {
        final String js;
        final long wait;
        final String fail;
        final String url;      // لو موجودة: الخطوة دي تنقّل مباشر للعنوان ده بدل تنفيذ JS
        final int expect;      // عدد الصفوف اللي لازم تكون اتزادت على القرار بعد الخطوة دي
        final boolean noResult; // الخطوة دي مش بترجّع قيمة — null منها مش فشل
        final int maxWaitMs;    // أقصى مدة نستنى فيها الشرط (الاستنكاف بيتكرر كل 200 مللي)

        Step(String js, long wait, String fail, String url, int expect, boolean noResult, int maxWaitMs) {
            this.maxWaitMs = maxWaitMs;
            this.js = js;
            this.wait = wait;
            this.fail = fail;
            this.url = url;
            this.expect = expect;
            this.noResult = noResult;
        }
    }

    private final WebView web;
    private final Ui ui;
    private final String decree;
    private final String date;
    private final JSONArray items;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final List<Step> steps = new ArrayList<Step>();
    private final List<String> labels = new ArrayList<String>();

    private int at = 0;
    private int tries = 0;
    private int baseRows = -1;
    private String lastRows = "";
    private int added = 0;
    private boolean running = false;
    private boolean nullRetried = false;
    private int reviewFound = 0;
    private int curItem = -1;
    private int drugSeq = 0;
    private int procSeq = 0;          // الصنف اللي خطواته بتتبني دلوقتي
    private int failedItem = -1;       // الصنف اللي وقف عنده التشغيل
    private String stopReason = "";    // سبب الوقوف
    private final java.util.List<Integer> stepItem = new java.util.ArrayList<Integer>();
    private boolean[] itemDone = new boolean[0];   // الصنف اتأكد إنه نزل قايمة الموقع
    private boolean[] itemOnDecree = new boolean[0]; // الصنف اتلاقى على القرار في المراجعة
    private String[] itemNote = new String[0];
    private boolean reviewRan = false;
    private double invoiceTotal = -1;
    private boolean pendingInvoice = false;
    private final java.util.List<String> reviewMissing = new java.util.ArrayList<String>();

    SmcItemsFlow(WebView w, Ui u, String decreeNo, String opDate, JSONArray items) {
        this.web = w;
        this.ui = u;
        this.decree = decreeNo == null ? "" : decreeNo.trim();
        this.date = opDate == null ? "" : opDate.trim();
        this.items = items == null ? new JSONArray() : items;
    }

    boolean isRunning() {
        return running;
    }

    void start() {
        if (running) return;
        if (decree.isEmpty()) {
            finish(false, "مفيش رقم قرار", 0, 0, "مفيش رقم قرار في الفاتورة");
            return;
        }
        build();
        itemDone = new boolean[items.length()];
        itemOnDecree = new boolean[items.length()];
        itemNote = new String[items.length()];
        reviewRan = false;
        invoiceTotal = -1;
        drugSeq = 0;
        procSeq = 0;
        pendingInvoice = false;
        failedItem = -1;
        stopReason = "";
        SmcLog.info("بدء الإدخال — تاريخ العملية: " + (date.isEmpty() ? "(فاضي)" : date)
                + " — أصناف: " + items.length());
        running = true;
        at = 0;
        tries = 0;
        step();
    }

    private void build() {
        steps.clear();
        labels.clear();

        // 1) رقم القرار في خانته + إرسال البحث — من غير أي لف في الصفحة
        add("كتابة رقم القرار في خانته وإرسال البحث", js(
                "var NUM=" + q(decree) + ";" +
                        "var ins=document.querySelectorAll('input'),inp=null,i,el,k;" +
                        "for(i=0;i<ins.length;i++){el=ins[i];if(el.type==='hidden'||el.offsetParent===null)continue;" +
                        "k=((el.id||'')+' '+(el.name||'')).toLowerCase();" +
                        "if((el.placeholder||'').indexOf('رقم القرار')>=0||el.id==='decreeID'||((k.indexOf('decree')>=0||k.indexOf('قرار')>=0)&&k.indexOf('date')<0&&(el.placeholder||'').indexOf('تاريخ')<0)){inp=el;break;}}" +
                        "if(!inp){" +
                        "var ns=document.querySelectorAll('label,.control-label,.form-label,td,th,div,span'),j,box,e2,m;" +
                        "for(j=0;j<ns.length;j++){var t=(ns[j].textContent||'').replace(/\\s+/g,' ').trim();" +
                        "if(t!=='رقم القرار'&&t!=='رقم القرار *'&&t!=='رقم القرار:')continue;" +
                        "box=ns[j].parentNode;e2=null;" +
                        "for(m=0;m<3&&box&&!e2;m++){e2=box.querySelector?box.querySelector('input:not([type=hidden])'):null;box=box.parentNode;}" +
                        "if(e2){inp=e2;break;}}}" +
                        "if(!inp)return 'missing::مش لاقي خانة «رقم القرار» في الصفحة — افتح صفحة البحث عن قرار ودوس «ابدأ» تاني';" +
                        "set(inp,NUM);" +
                        "if(String(inp.value||'').replace(/\\s/g,'')!==NUM)return 'missing::الخانة رجّعت رقم القرار فاضي بعد الكتابة';" +
                        "var f=inp.form,btn=null,bs,all;" +
                        "if(f){bs=f.querySelectorAll('button,input[type=submit]');for(i=0;i<bs.length;i++){if(bs[i].offsetParent!==null){btn=bs[i];break;}}}" +
                        "if(!btn){all=document.querySelectorAll('button,input[type=submit]');for(i=0;i<all.length;i++){var tx=(all[i].textContent||all[i].value||'');if(tx.indexOf('بحث')>=0){btn=all[i];break;}}}" +
                        "if(btn){btn.click();return 'ok';}" +
                        "if(f&&f.requestSubmit){f.requestSubmit();return 'ok';}" +
                        "if(f){f.submit();return 'ok';}" +
                        "return 'missing::كتبت رقم القرار بس مفيش زرار بحث يبعته';"),
                4000, "كتابة رقم القرار أو إرسال البحث فشل");

        // بنفتح صفحة القرار بالعنوان اللي الموقع بيستخدمه، مش بالدوس على صف نتيجة البحث
        addNav("فتح صفحة القرار " + decree,
                DECREE_URL + decree,
                400, "صفحة القرار مفتوحتش");

        add("التأكد إن صفحة القرار فتحت", js(
                "var url=String(location.href||'');" +
                        "if(document.getElementById('username'))return 'missing::الموقع رجّع صفحة الدخول — سجّل دخولك ودوس «ابدأ» تاني';" +
                        ITEM_ROWS_JS +
                        "if(t)return 'ok:'+rows.length;" +
                        "if(url.indexOf(NUM)>=0)return 'wait';" +
                        // لو العنوان المباشر مرجّعش صفحة القرار: جرّب صف نتيجة البحث (احتياطي بس)
                        "var ls=document.querySelectorAll('a[href]'),i,x=null,tx;" +
                        "for(i=0;i<ls.length;i++){tx=(ls[i].innerText||'').replace(/\\s/g,'');if(tx===NUM){x=ls[i];break;}}" +
                        "if(!x){for(i=0;i<ls.length;i++){if(String(ls[i].href||'').indexOf(NUM)>=0){x=ls[i];break;}}}" +
                        "if(x){x.click();return 'wait';}" +
                        "return 'missing::الصفحة اللي فتحت مش صفحة القرار — العنوان: '+url;").replace("NUM", q(decree)),
                200, "صفحة القرار مش ظاهرة");

        // 1.b) «جارى التنفيذ» بيفتح القرار للصرف (لو ظاهر ومتاح)
        add("جارى التنفيذ", js(
                "var stop=document.getElementById('stopProcessingBtn');" +
                        "if(stop&&stop.offsetParent!==null)return 'ok';" +   // القرار جارى تنفيذه خلاص
                        "var b=document.getElementById('processingBtn');if(!b)return 'ok';" +
                        "if(b.offsetParent===null||b.disabled)return 'ok';" +
                        "b.click();return 'ok';"),
                200, "زرار جارى التنفيذ مش متاح");

        // 1.c) قبل الإضافة: لو الصنف موجود على القرار بنفس المبلغ والتاريخ، نقف ونقول له
        add("التأكد إن الأصناف مش مضافة قبل كده", js(dupCheckJs(items, date, dateDisp())),
                150, "مقدرتش أفحص صفوف القرار قبل الإضافة");

        // 2) الأدوية
        List<Integer> drugs = new ArrayList<Integer>();
        List<Integer> supplies = new ArrayList<Integer>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            if ("مستلزمات طبية".equals(o.optString("cat"))) supplies.add(i);
            else drugs.add(i);
        }

        if (!drugs.isEmpty()) {
            add("فتح شباك «صرف دواء»", js(
                    "var b=document.getElementById('drugsBtn');if(!b)return 'missing::مفيش زرار صرف دواء';b.click();return 'ok';"),
                    250, "شباك الأدوية مش فاتح");
            for (int k = 0; k < drugs.size(); k++) {
                JSONObject o = items.optJSONObject(drugs.get(k));
                addDrug(o, occurrence(items, o, k, drugs), totalSame(items, o), drugs.get(k));
            }
            add("حفظ الأدوية", js(
                    "var g=window.globalDrugList||[];" +
                            "if(g.length<" + drugs.size() + ")return 'missing::قايمة الموقع فيها '+g.length+' من " + drugs.size() + " — مش هدوس حفظ';" +
                            "var m=document.getElementById('drugsModal');if(!m)return 'missing::شباك الأدوية اتقفل قبل الحفظ';" +
                            "var b=m.querySelector('#finishDrugBtn');if(!b)return 'missing::مفيش زرار الحفظ';" +
                            "if(b.disabled)return 'wait';" +
                            "var r=b.getBoundingClientRect();" +
                            "b.click();" +
                            "return 'ok:'+JSON.stringify({disabled:false,at:[Math.round(r.left),Math.round(r.top)],h:Math.round(r.height)});"),
                    400, "حفظ الأدوية فشل — زرار الحفظ مقفول أو مش موجود");
        }

        if (!supplies.isEmpty()) {
            add("فتح شباك «المستلزمات الطبية»", js(
                    "var b=document.getElementById('itemsBtn');if(!b)return 'missing::مفيش زرار المستلزمات الطبية';b.click();return 'ok';"),
                    250, "شباك المستلزمات مش فاتح");
            for (int k = 0; k < supplies.size(); k++) {
                JSONObject o = items.optJSONObject(supplies.get(k));
                addSupply(o, occurrence(items, o, k, supplies), totalSame(items, o), supplies.get(k));
            }
            add("حفظ المستلزمات", js(
                    // بعد إضافة المستلزمات الموقع بيهد جدول النتيجة وبيعيد بناءه والشباك بيقصر،
                    // فبناخد الزرار من الشاشة في اللحظة دي بالذات ونضغط عليه هو نفسه (مش بإحداثيات قديمة)
                    "var g=window.globalProcList||[];" +
                            "if(g.length<" + supplies.size() + ")return 'missing::قايمة الموقع فيها '+g.length+' من " + supplies.size() + " — مش هدوس حفظ';" +
                            "var m=document.getElementById('proceduresModal');if(!m)return 'missing::شباك المستلزمات اتقفل قبل الحفظ';" +
                            "var b=m.querySelector('#finishProcedureBtn');if(!b)return 'missing::مفيش زرار الحفظ';" +
                            "if(b.disabled)return 'wait';" +
                            "var r=b.getBoundingClientRect();" +
                            "b.click();" +
                            "return 'ok:'+JSON.stringify({disabled:false,at:[Math.round(r.left),Math.round(r.top)],h:Math.round(r.height)});"),
                    400, "حفظ المستلزمات فشل — زرار الحفظ مقفول أو مش موجود");
        }

        SmcLog.info("الخطة: " + steps.size() + " خطوة — أدوية: " + drugs.size() + "، مستلزمات: " + supplies.size());

        // 3) نعيد تحميل صفحة القرار ونقرا صفوفها من جديد (الجدول ممكن يكون لسه بيترندر بعد الحفظ)
        addNav("تحديث صفحة القرار بعد الحفظ", DECREE_URL + decree, 400, "صفحة القرار مفتوحتش بعد الحفظ");

        addWait("قراءة صفوف القرار بعد الحفظ", js(rowsJs()), 200, "مقدرتش أقرأ صفوف القرار بعد الحفظ", 6000);
        add("قراءة صفوف القرار مرة تانية", js(rowsJs()), 600, "مقدرتش أقرأ صفوف القرار بعد الحفظ");

        // 4) آخر خطوة: «فاتورة شهرية» — بنسجّل بس اللي بيحصل، ومش بنعتبره خطأ
        add("فاتورة شهرية", js(
                "var bs=document.querySelectorAll('button,input[type=button],input[type=submit],a'),b=null,i,tx;" +
                        "for(i=0;i<bs.length;i++){tx=(bs[i].textContent||bs[i].value||'').replace(/\\s+/g,' ').trim();" +
                        "if(tx.indexOf('فاتورة شهرية')>=0){b=bs[i];break;}}" +
                        "if(!b)return 'info:مفيش زرار «فاتورة شهرية» في الصفحة';" +
                        "b.click();return 'info:دست «فاتورة شهرية»';"),
                300, "زرار فاتورة شهرية");

        // «اضافة فاتورة» بيظهر في صفحة «سجل فاتورة شهرية» — بنستناه في 3 محاولات، ومش بنعتبر غيابه خطأ.
        // ملاحظة: نص الزرار على الموقع «اضافة فاتورة» بالهمزة على الألف العادية، فبنوحّد الألف قبل المقارنة.
        for (int a = 1; a <= 3; a++) {
            final int att = a;
            add("اضافة فاتورة (محاولة " + att + ")", js(
                    "var norm=function(v){return String(v||'').replace(/[\\u0623\\u0625\\u0622]/g,'\\u0627').replace(/\\s+/g,' ').trim();};" +
                            "var bs=document.querySelectorAll('button,input[type=button],input[type=submit],a'),b=null,i;" +
                            "for(i=0;i<bs.length;i++){var t=norm(bs[i].textContent||bs[i].value);" +
                            "if(t.indexOf(norm('اضافة فاتورة'))>=0){b=bs[i];break;}}" +
                            "if(!b)return 'info:محاولة " + att + " — «اضافة فاتورة» لسه مش ظاهر على '+String(location.href||'');" +
                            "var title=null,ins=document.querySelectorAll('input[type=text]');" +
                            "for(i=0;i<ins.length;i++){if((ins[i].value||'')!==''){title=ins[i].value;break;}}" +
                            "b.click();return 'info:محاولة " + att + " — دست «اضافة فاتورة» — عنوان الفاتورة في الخانة: '+(title||'(فاضي — ما كتبتش فيه)');"),
                    400, "اضافة فاتورة");
        }

        add("قراءة إجمالي الفاتورة الشهرية", js(
                "var out=[],ts=document.querySelectorAll('table'),i,r,j;" +
                        "for(i=0;i<ts.length;i++){var rs=ts[i].rows;if(!rs||!rs.length)continue;" +
                        "var hs=[].slice.call(rs[0].cells).map(function(c){return (c.textContent||'').replace(/\\s+/g,' ').trim();});" +
                        "var ci=-1;for(j=0;j<hs.length;j++){if(hs[j].indexOf('قيمة الفاتورة')>=0){ci=j;break;}}" +
                        "if(ci<0)continue;" +
                        "for(r=1;r<rs.length;r++){var cs=rs[r].cells;if(!cs||cs.length<=ci)continue;" +
                        "var v=(cs[ci].textContent||'').replace(/[^0-9.]/g,'');" +
                        "if(v!==''){return 'total:'+v;}}}" +
                        "return 'info:مفيش صف فاتورة بإجمالي لسه';"),
                200, "مقدرتش أقرأ إجمالي الفاتورة الشهرية");

        add("اللي حصل بعد «فاتورة شهرية» و«اضافة فاتورة»", js(
                "var out=[],ts=document.querySelectorAll('table'),i,r;" +
                        "for(i=0;i<ts.length;i++){var rs=ts[i].rows;if(!rs||!rs.length)continue;" +
                        "var head=(rs[0].textContent||'').replace(/\\s+/g,' ');" +
                        "if(head.indexOf('عنوان الفاتورة')>=0){" +
                        "for(r=1;r<rs.length&&r<6;r++){out.push([].slice.call(rs[r].cells).map(function(c){return (c.textContent||'').replace(/\\s+/g,' ').trim();}).join(' | '));}}}" +
                        "var tx=(document.body?document.body.innerText:'').replace(/\\s+/g,' ').trim();" +
                        "return 'info:العنوان: '+String(location.href||'')+' | صفوف جدول الفواتير: '+(out.length?out.join(' || '):'(مفيش صفوف)')+' | أول الصفحة: '+tx.slice(0,180);"),
                400, "مقدرتش أقرأ الصفحة بعد فاتورة شهرية");
    }

    /** رقم المرة لنفس الكود جوه الفاتورة (كود 12 ممكن يتكرر في المستلزمات). */
    private static int occurrence(JSONArray all, JSONObject o, int k, List<Integer> order) {
        String code = o.optString("code").trim();
        int n = 0;
        for (int i = 0; i <= k && i < order.size(); i++) {
            JSONObject x = all.optJSONObject(order.get(i));
            if (x != null && code.equals(x.optString("code").trim())) n++;
        }
        return Math.max(n, 1);
    }

    /** كام مرة الكود ده متكرر في الفاتورة. */
    private static int totalSame(JSONArray all, JSONObject o) {
        String code = o.optString("code").trim();
        int n = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject x = all.optJSONObject(i);
            if (x != null && code.equals(x.optString("code").trim())) n++;
        }
        return Math.max(n, 1);
    }

    private void addDrug(JSONObject o, int seen, int of, int idx) {
        curItem = idx;
        final String code = o.optString("code").trim();
        final String name = o.optString("name");
        final String qty = num(o.optDouble("qty", 0));
        final String total = money(o.optDouble("amount", 0));
        final String disp = dateDisp();
        if (code.isEmpty()) {
            SmcLog.fail("دواء «" + name + "»", "الصنف مالوش كود نفقة دولة في قاعدة الأصناف");
            add("صنف بدون كود: " + name, "return 'missing::الصنف «" + name + "» مالوش كود نفقة دولة';", 0, "كود ناقص");
            return;
        }
        SmcLog.info("دواء: الكود " + code + " — الاسم «" + name + "» — الكمية " + qty
                + " — إجمالي سعر البيع " + total + " — تاريخ الصرف " + (date.isEmpty() ? "(فاضي)" : date));

        drugSeq++;
        add("بحث الدواء " + code, js(searchJs("drugsModal", "drugsEditableTable", "drugCode", code)),
                150, "بحث الدواء " + code + " فشل");

        addWait("فحص صف الدواء " + code, js(pressHelper() + inspectJs(code, "drugsEditableTable", "drugs")),
                150, "مقدرتش أفحص صف الدواء", 5000);

        addWait("تعليم صف الدواء " + code, js(pressHelper() + selectOneJs(code, "drugsEditableTable")),
                150, "صف الدواء مش بيتعلم", 4000);

        add("خانات صف الدواء " + code, js(
                "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                        "var ins=tr.querySelectorAll('input'),a=[],i;" +
                        "for(i=0;i<ins.length;i++){a.push((ins[i].className||ins[i].id||ins[i].type)+'='+String(ins[i].value||''));}" +
                        "var tds=tr.querySelectorAll('td').length;" +
                        "return 'info:'+JSON.stringify({inputs:ins.length,list:a.join(' , '),tds:tds,cls:String(tr.className||'')});"),
                200, "مقدرتش أقرأ خانات صف الدواء");

        String payloadD = payload(code, qty, total, date, "");
        addWrite("كتابة قيم صف الدواء " + code, js(writeJs(payloadD, true)),
                150, "مقدرتش أكتب قيم صف الدواء " + code);
        addWait("قراءة قيم صف الدواء " + code, js(readJs(code, true, qty, total, date, disp)),
                150, "مقدرتش أقرأ قيم صف الدواء " + code, 3000);

        add("قايمة الموقع قبل إضافة الدواء " + code, listJs("drugs"), 100, "مقدرتش أقرأ قايمة الموقع");

        add("إضافة الدواء " + code, js(
                // مفيش دوس على إضافة غير بعد قراءة الصف والتأكد من الكمية والإجمالي والتاريخ
                "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'missing::صف الدواء مش موجود قبل الإضافة';" +
                        "var qi=tr.querySelector('input.Quantity'),ti=tr.querySelector('input.TotalSellingPrice');" +
                        "var dt=tr.querySelector('input.Date')||document.getElementById('dt_" + code + "');" +
                        "if(!qi||!ti)return 'missing::خانات الصف مش موجودة قبل الإضافة';" +
                        "var chk=false;try{chk=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                        "if(!chk&&String(tr.className||'').indexOf('selected')<0)return 'missing::الصف مش متعلّم — مفيش إضافة';" +
                        "var q1=String(qi.value),p1=String(ti.value),d1=String(dt.value);" +
                        "if(q1!==String(" + q(qty) + "))return 'missing::الكمية مش متأكدة قبل الإضافة («'+q1+'»)';" +
                        "if(p1!==String(" + q(total) + "))return 'missing::إجمالي سعر البيع مش متأكد قبل الإضافة («'+p1+'»)';" +
                        "if(d1!==String(" + q(date) + ")&&d1!==String(" + q(disp) + "))return 'missing::تاريخ الصرف مش متأكد قبل الإضافة («'+d1+'»)';" +
                        "var m=document.getElementById('drugsModal');if(!m)return 'missing::شباك الأدوية مقفول';" +
                        "var b=m.querySelector('#addDrugBtn');if(!b)return 'missing::مفيش زرار إضافة';" +
                        "b.click();return 'ok:'+q1+' | '+p1+' | '+d1;"),
                200, "إضافة الدواء " + code + " فشلت");

        addWait("قايمة الموقع بعد إضافة الدواء " + code, listWaitJs("drugs", drugSeq), 100,
                "قايمة الموقع ما كبرتش بعد إضافة الدواء", 4000);

        add("التأكد إن الموقع خد الدواء " + code, js(
                "var g=window.globalDrugList||[];" +
                        "var tr=document.getElementById(" + q(code) + ");" +
                        "var dump=tr?String(tr.outerHTML||'').slice(0,500):'الصف مش موجود';" +
                        "if(g.length<1)return 'missing::الموقع مأضافش الدواء " + code + " — القايمة فاضية — الصف: '+dump;" +
                        "var hit=g[g.length-1];" +
                        "if(String(hit.DRUGID)!==" + q(code) + ")return 'missing::اللي اتضاف في القايمة كوده «'+hit.DRUGID+'» مش «" + code + "» — الصف: '+dump;" +
                        "if(String(hit.DRUGUNITS)!==" + q(qty) + ")return 'missing::الكمية في القايمة «'+hit.DRUGUNITS+'» مش «" + qty + "»';" +
                        "if(String(hit.DECTREATPROCHOSCOST)!==" + q(total) + ")return 'missing::التكلفة في القايمة «'+hit.DECTREATPROCHOSCOST+'» مش «" + total + "»';" +
                        "var fixed='';(function(){if(String(hit.EXECUTIONDATE||'')!==" + q(date) + "){fixed='اتصلح';hit.EXECUTIONDATE=" + q(date) + ";hit.Date=" + q(date) + ";}})();" +
                        "var badge='';(function(){var e=document.getElementById('drugBadge');badge=e?(e.textContent||'').trim():'';})();" +
                        "return 'ok:'+JSON.stringify({units:hit.DRUGUNITS,cost:hit.DECTREATPROCHOSCOST,date:hit.EXECUTIONDATE,n:g.length,badge:badge,dateFix:fixed});"),
                150, "الدواء مش في قائمة الموقع بعد الإضافة");

    }

    private void addSupply(JSONObject o, int seen, int of, int idx) {
        curItem = idx;
        final String code = o.optString("code").trim();
        final String name = o.optString("name");
        final String qty = num(o.optDouble("qty", 0));
        final String price = money(o.optDouble("price", 0));
        final String amount = money(o.optDouble("amount", 0));
        final String disp = dateDisp();
        final String tag = code + (of > 1 ? " (مرة " + seen + " من " + of + ")" : "");
        if (code.isEmpty()) {
            SmcLog.fail("مستلزم «" + name + "»", "الصنف مالوش كود نفقة دولة في قاعدة الأصناف");
            add("صنف بدون كود: " + name, "return 'missing::الصنف «" + name + "» مالوش كود نفقة دولة';", 0, "كود ناقص");
            return;
        }
        SmcLog.info("مستلزم: الكود " + code + " — الاسم «" + name + "» — الكمية " + qty
                + " — سعر الوحدة " + price + " — ملاحظات «" + name + "» — تاريخ الصرف " + (date.isEmpty() ? "(فاضي)" : date));

        procSeq++;
        addWait("التأكد إن شباك المستلزمات فاتح وجدوله موجود", js(procReadyJs()), 150,
                "شباك المستلزمات أو جدوله مش ظاهر", 15000);

        add("بحث المستلزم " + tag, js(searchJs("proceduresModal", "proceduresEditableTable", "procCode", code)),
                150, "بحث المستلزم " + tag + " فشل");

        addWait("فحص صف المستلزم " + tag, js(pressHelper() + inspectJs(code, "proceduresEditableTable", "procedures")),
                150, "صف المستلزم " + tag + " مش ظاهر بعد البحث", 15000);

        addWait("تعليم صف المستلزم " + tag, js(pressHelper() + selectOneJs(code, "proceduresEditableTable")),
                150, "صف المستلزم مش بيتعلم", 4000);

        add("خانات صف المستلزم " + tag, js(
                "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                        "var ins=tr.querySelectorAll('input'),a=[],i;" +
                        "for(i=0;i<ins.length;i++){a.push((ins[i].className||ins[i].id||ins[i].type)+'='+String(ins[i].value||''));}" +
                        "var tds=tr.querySelectorAll('td').length;" +
                        "return 'info:'+JSON.stringify({inputs:ins.length,list:a.join(' , '),tds:tds,cls:String(tr.className||'')});"),
                200, "مقدرتش أقرأ خانات صف المستلزم");

        String payloadP = payload(code, qty, price, date, name);
        addWrite("كتابة قيم صف المستلزم " + tag, js(writeJs(payloadP, false)),
                150, "مقدرتش أكتب قيم صف المستلزم " + tag);
        addWait("قراءة قيم صف المستلزم " + tag, js(readJs(code, false, qty, price, date, disp)),
                150, "مقدرتش أقرأ قيم صف المستلزم " + tag, 3000);

        add("قايمة الموقع قبل إضافة المستلزم " + tag, listJs("proc"), 100, "مقدرتش أقرأ قايمة الموقع");

        add("إضافة المستلزم " + tag, js(
                "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'missing::صف المستلزم مش موجود قبل الإضافة';" +
                        "var qi=tr.querySelector('input.Quantity'),pi=tr.querySelector('input.ProcPrice');" +
                        "var dt=tr.querySelector('input.ProcDate')||tr.querySelector('input.Date');" +
                        "if(!qi||!pi)return 'missing::خانات الصف مش موجودة قبل الإضافة';" +
                        "var chk=false;try{chk=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                        "if(!chk&&String(tr.className||'').indexOf('selected')<0)return 'missing::الصف مش متعلّم — مفيش إضافة';" +
                        "var q1=String(qi.value),p1=String(pi.value),d1=String(dt.value);" +
                        "if(q1!==String(" + q(qty) + "))return 'missing::الكمية مش متأكدة قبل الإضافة («'+q1+'»)';" +
                        "if(p1!==String(" + q(price) + "))return 'missing::سعر الإجراء مش متأكد قبل الإضافة («'+p1+'»)';" +
                        "if(d1!==String(" + q(date) + ")&&d1!==String(" + q(disp) + "))return 'missing::تاريخ الصرف مش متأكد قبل الإضافة («'+d1+'»)';" +
                        "var m=document.getElementById('proceduresModal');if(!m)return 'missing::شباك المستلزمات مقفول';" +
                        "var b=m.querySelector('#addProcBtn');if(!b)return 'missing::مفيش زرار إضافة';" +
                        "b.click();return 'ok:'+q1+' | '+p1+' | '+d1;"),
                200, "إضافة المستلزم " + tag + " فشلت");

        addWait("قايمة الموقع بعد إضافة المستلزم " + tag, listWaitJs("proc", procSeq), 100,
                "قايمة الموقع ما كبرتش بعد إضافة المستلزم", 4000);

        add("التأكد إن الموقع خد المستلزم " + tag, js(
                "var g=window.globalProcList||[];" +
                        "var tr=document.getElementById(" + q(code) + ");" +
                        "var dump=tr?String(tr.outerHTML||'').slice(0,500):'الصف مش موجود';" +
                        "if(g.length<1)return 'missing::الموقع مأضافش المستلزم " + tag + " — القايمة فاضية — الصف: '+dump;" +
                        "var hit=g[g.length-1];" +
                        "if(String(hit.SUBPROCID)!==" + q(code) + ")return 'missing::اللي اتضاف في القايمة كوده «'+hit.SUBPROCID+'» مش «" + code + "» — الصف: '+dump;" +
                        "if(String(hit.DRUGUNITS)!==" + q(qty) + ")return 'missing::الكمية في القايمة «'+hit.DRUGUNITS+'» مش «" + qty + "»';" +
                        "if(String(hit.UNITPRICE)!==" + q(price) + ")return 'missing::سعر الوحدة في القايمة «'+hit.UNITPRICE+'» مش «" + price + "»';" +
                        "var fixed='';(function(){if(String(hit.EXECUTIONDATE||'')!==" + q(date) + "){fixed='اتصلح';hit.EXECUTIONDATE=" + q(date) + ";hit.Date=" + q(date) + ";}})();" +
                        "var cnt=0,i;for(i=0;i<g.length;i++){if(String(g[i].SUBPROCID)===" + q(code) + ")cnt++;}" +
                        "return 'ok:'+JSON.stringify({units:hit.DRUGUNITS,price:hit.UNITPRICE,cost:hit.DECTREATPROCHOSCOST,date:hit.EXECUTIONDATE,n:g.length,sameCode:cnt,dateFix:fixed});"),
                150, "المستلزم مش في قائمة الموقع بعد الإضافة");

    }

    /** فحص خانة التعليم في الصف: مربع dt-checkboxes وتحديد الجدول وقايمة الموقع. */
    private static String inspectJs(String code, String tableId, String listName) {
        String list = "proc".equals(listName) ? "globalProcList" : "globalDrugList";
        String body = tableId + "Body";
        return "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                "var box=window.jQuery?window.jQuery(tr).find('td.dt-checkboxes-cell input.dt-checkboxes').get(0):null;" +
                "var cb=box||tr.querySelector('input[type=checkbox]');" +
                "var sel=0;try{sel=window.jQuery('#" + tableId + "').DataTable().rows({selected:true}).count();}catch(e){}" +
                "var info='';(function(){var e=document.getElementById('" + tableId + "_info');info=e?(e.textContent||'').replace(/\\s+/g,' ').trim():'';})();" +
                "return 'info:'+JSON.stringify({hasDtBox:!!box,boxChecked:!!(box&&box.checked)," +
                "cb:cb?String(cb.outerHTML||'').slice(0,220):'مفيش مربع',sel:sel,info:info," +
                "listN:(window." + list + "||[]).length,cls:String(tr.className||'')," +
                "bodyRows:(document.getElementById('" + body + "')?document.getElementById('" + body + "').rows.length:-1)});";
    }

    /**
     * تعليم الصف في خطوة واحدة: بنجرّب الأربع طرق بالترتيب وبنسيب أول واحدة تنجح.
     * النجاح = checked بتاع المربع اللي زرار الإضافة بيقراه، أو كلاس selected على الصف.
     */
    private static String selectOneJs(String code, String tableId) {
        String body = tableId + "Body";
        return "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                "var box=window.jQuery?window.jQuery(tr).find('td.dt-checkboxes-cell input.dt-checkboxes').get(0):null;" +
                "if(!box)box=tr.querySelector('input[type=checkbox]');" +
                "function isSel(){var c=false;try{c=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                "return c||String(tr.className||'').indexOf('selected')>=0;}" +
                "function out(how){var cnt=0;try{cnt=window.jQuery('#" + tableId + "').DataTable().rows({selected:true}).count();}catch(e){}" +
                "return 'ok:'+JSON.stringify({how:how,checked:!!(box&&box.checked),sel:cnt,cls:String(tr.className||'')});}" +
                "if(isSel())return out('كان متعلّم خلاص');" +
                "try{window.jQuery('#" + tableId + "').DataTable().row(tr).select();}catch(e){}" +
                "if(isSel())return out('row.select');" +
                "if(box){try{box.click();}catch(e){}}" +
                "if(isSel())return out('ضغطة على المربع');" +
                "try{var dt=window.jQuery('#" + tableId + "').DataTable();var idx=window.jQuery('#" + body + " tr').index(tr);" +
                "if(idx>=0)dt.row(idx).select();}catch(e){}" +
                "if(isSel())return out('select بالفهرس');" +
                "if(box){box.checked=true;box.dispatchEvent(new Event('change',{bubbles:true}));}" +
                "if(isSel())return out('علامة مباشرة');" +
                "return 'missing::الصف مش بيتعلم بأي طريقة — كلاسات الصف: '+String(tr.className||'');";
    }

    /**
     * محاولة تعليم واحدة: تدوس مرة واحدة وتقرأ checked اللي زرار الإضافة بيقراه.
     * checked=true → تمام ونكمّل على القيم. غير كده → المحاولة اللي بعدها.
     */
    private static String selectVerifyJs(String code, String tableId, int attempt, boolean last) {
        String body = tableId + "Body";
        String head = "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                "var box=window.jQuery?window.jQuery(tr).find('td.dt-checkboxes-cell input.dt-checkboxes').get(0):null;" +
                "if(!box)box=tr.querySelector('input[type=checkbox]');" +
                // لو الصف متعلّم خلاص ما نلمسوش تاني
                "var already=false;try{already=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                "if(!already)already=String(tr.className||'').indexOf('selected')>=0;" +
                "if(already)return 'ok:'+JSON.stringify({checked:!!(box&&box.checked),clsSel:true,sel:-1,cls:String(tr.className||'')});";
        String press;
        if (attempt == 0) {
            press = "try{window.jQuery('#" + tableId + "').DataTable().row(tr).select();}catch(e){}";
        } else if (attempt == 1) {
            press = "if(box)box.click();";
        } else if (attempt == 2) {
            press = "try{var dt=window.jQuery('#" + tableId + "').DataTable();" +
                    "var idx=window.jQuery('#" + body + " tr').index(tr);if(idx>=0)dt.row(idx).select();}catch(e){}" +
                    "if(box&&!box.checked)box.click();";
        } else {
            press = "if(box){box.checked=true;box.dispatchEvent(new Event('change',{bubbles:true}));}";
        }
        return head + press +
                "var chk=false;try{chk=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                "var cnt=0;try{cnt=window.jQuery('#" + tableId + "').DataTable().rows({selected:true}).count();}catch(e){}" +
                "var cls=String(tr.className||'');" +
                "var clsSel=cls.indexOf('selected')>=0;" +
                "if(chk||clsSel)return 'ok:'+JSON.stringify({checked:chk,clsSel:clsSel,sel:cnt,cls:cls});" +
                (last ? "return 'missing::الصف مش بيتعلم — لا المربع ولا لون الصف — عدد المحدد '+cnt+' — كلاسات الصف: '+cls;"
                       : "return 'next';");
    }

    /** تعليم الصف عن طريق الـ API بتاع الجدول أو ضغطة على input.dt-checkboxes — من غير إحداثيات. */
    private static String selectJs(String code, String tableId, int attempt) {
        String body = tableId + "Body";
        String head = "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';";
        if (attempt == 0) {
            return head + "try{window.jQuery('#" + tableId + "').DataTable().row(tr).select();}catch(e){}return 'ok';";
        }
        if (attempt == 1) {
            return head + "var box=window.jQuery(tr).find('td.dt-checkboxes-cell input.dt-checkboxes').get(0);" +
                    "if(box){box.click();}return 'ok';";
        }
        if (attempt == 2) {
            return head + "try{var dt=window.jQuery('#" + tableId + "').DataTable();" +
                    "var idx=window.jQuery('#" + body + " tr').index(tr);if(idx>=0)dt.row(idx).select();}catch(e){}return 'ok';";
        }
        return head + "var box=window.jQuery(tr).find('td.dt-checkboxes-cell input.dt-checkboxes').get(0)||tr.querySelector('input[type=checkbox]');" +
                "if(box){box.checked=true;box.dispatchEvent(new Event('change',{bubbles:true}));}return 'ok';";
    }

    /** التأكد بنفس اللي زرار الإضافة بيقراه: input[type=checkbox] جوه أول خانة + عدد الصفوف المحددة. */
    private static String verifySelectJs(String code, String tableId, boolean last) {
        return "var tr=document.getElementById(" + q(code) + ");if(!tr)return 'wait';" +
                "var chk=false;try{chk=window.jQuery(tr).find('td:first-child input[type=checkbox]').prop('checked')===true;}catch(e){}" +
                "var cnt=0;try{cnt=window.jQuery('#" + tableId + "').DataTable().rows({selected:true}).count();}catch(e){}" +
                "var info='';(function(){var e=document.getElementById('" + tableId + "_info');info=e?(e.textContent||'').replace(/\\s+/g,' ').trim():'';})();" +
                "if(chk)return 'ok:'+JSON.stringify({checked:chk,sel:cnt,info:info});" +
                (last
                        ? "return 'missing::الصف مش بيتعلم — checked=false وعدد المحدد '+cnt+' — '+info+' — الصف: '+String(tr.outerHTML||'').slice(0,400);"
                        : "return 'next';");
    }

    /**
     * سكربت التعبئة بالشكل الثابت: القيم بتتبعت كـ JSON argument مش متلزّقة في نص السكربت.
     * بيرجّع JSON في كل الحالات، وأي خطأ بيرجع 'ERR:' + النص.
     */
    private static String payload(String code, String qty, String amount, String date, String name) {
        JSONObject o = new JSONObject();
        try {
            o.put("code", code == null ? "" : code);
            o.put("qty", qty == null ? "" : qty);
            o.put("amount", amount == null ? "" : amount);
            o.put("date", date == null ? "" : date);
            o.put("name", name == null ? "" : name);
        } catch (Throwable ignored) {
        }
        return o.toString();
    }

    private static String writeJs(String payloadJson, boolean drug) {
        String qsel = "input.Quantity";
        String tsel = drug ? "input.TotalSellingPrice" : "input.ProcPrice";
        String dsel = drug ? "input.Date" : "input.ProcDate";
        return "try{var v=" + payloadJson + ";" +
                "var tr=document.getElementById(v.code);if(!tr)return 'ERR:no row';" +
                "var q=tr.querySelector('" + qsel + "');" +
                "var t=tr.querySelector('" + tsel + "');" +
                "var d=tr.querySelector('" + dsel + "')" + (drug ? "" : "||tr.querySelector('input.Date')") + ";" +
                "if(!q||!t||!d)return 'ERR:missing input q='+!!q+' t='+!!t+' d='+!!d;" +
                "function put(el,val){el.value=val;el.dispatchEvent(new Event('input',{bubbles:true}));" +
                "el.dispatchEvent(new Event('keyup',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));}" +
                "put(q,v.qty);put(t,v.amount);put(d,v.date);" +
                (drug ? "" : "var n=tr.querySelector('textarea.Notes');if(n){put(n,v.name||'');}") +
                "}catch(e){return 'ERR:'+(e&&e.message?e.message:String(e));}" +
                "'done'";
    }

    /**
     * بحث الصنف: الأول في مربع بحث الجدول نفسه (جوه غلاف الجدول)،
     * ولو الصف مش موجود فيه نجبر بحث الموقع بخانة الكود في الهيدر وبعدها نفضّي الخانة فورًا.
     * الخانة اللي في الهيدر (كود الإجراء الطبي الفرعي / كود الصنف) مش بتتساب مكتوبة أبدًا.
     */
    private static String searchJs(String modalId, String tableId, String codeField, String code) {
        return "var m=document.getElementById('" + modalId + "');if(!m)return 'wait';" +
                "var h=m.querySelector('#" + codeField + "');if(h)h.value='';" +
                "var code=" + q(code) + ";" +
                "var fw=document.getElementById('" + tableId + "_filter');" +
                "var f=fw?fw.querySelector('input'):null;" +
                "if(!f){var w=m.querySelector('.dataTables_wrapper');if(w)f=w.querySelector('.dataTables_filter input');}" +
                "if(f){f.value=code;f.dispatchEvent(new Event('input',{bubbles:true}));" +
                "f.dispatchEvent(new Event('keyup',{bubbles:true}));}" +
                "var tr=document.getElementById(code);" +
                "if(tr&&tr.parentNode)return 'info:الصف ظهر من مربع بحث الجدول — خانة الهيدر ما اتلمستش';" +
                "if(!h)return 'missing::مفيش مربع بحث جوه الجدول ولا خانة كود في الهيدر';" +
                "var bs=m.querySelectorAll('button'),b=null,i;" +
                "for(i=0;i<bs.length;i++){if((bs[i].textContent||'').trim()==='بحث'){b=bs[i];break;}}" +
                "if(!b)return 'missing::مفيش زرار بحث في الشباك';" +
                "if(f){f.value='';f.dispatchEvent(new Event('input',{bubbles:true}));}" +
                "h.value=code;h.dispatchEvent(new Event('input',{bubbles:true}));" +
                "b.click();" +
                "h.value='';" +
                "return 'info:بحث الموقع بالكود وخانة الهيدر اتفضّت بعد البحث';";
    }

    /** قبل ما نضيف: لو القرار فيه بالفعل صف بنفس المبلغ ونفس تاريخ العملية، نوقف ونقول له. */
    private static String dupCheckJs(JSONArray items, String date, String disp) {
        StringBuilder list = new StringBuilder("[");
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String code = o.optString("code").trim();
            if (code.isEmpty()) continue;
            String amt = money(o.optDouble("amount", 0));
            String pr = money(o.optDouble("price", 0));
            if (list.length() > 1) list.append(",");
            list.append("{n:").append(q(code + " — " + o.optString("name"))).append(",a:[")
                .append(q(amt));
            if (!pr.equals(amt)) list.append(",").append(q(pr));
            list.append("]}");
        }
        list.append("]");
        return "var t=document.getElementById('decreeTreatmentProcTable');if(!t)return 'wait';" +
                ITEM_ROWS_JS +
                "var items=" + list + ",hits=[],k,okA,used;" +
                "for(k=0;k<items.length;k++){for(i=0;i<rows.length;i++){okA=false;used='';" +
                "for(j=0;j<items[k].a.length;j++){if(rows[i].indexOf(items[k].a[j])>=0){okA=true;used=items[k].a[j];break;}}" +
                "if(okA&&(rows[i].indexOf(" + q(date) + ")>=0||rows[i].indexOf(" + q(disp) + ")>=0)){" +
                "hits.push(items[k].n+' بمبلغ '+used);break;}}}" +
                "if(hits.length)return 'missing::القرار فيه صف بالفعل بنفس المبلغ ونفس تاريخ العملية — '+hits.join(' ، ')" +
                "+' — مش هضيف نسخة تانية. راجع القرار: لو عايز تضيف برضه، امسح الصف القديم الأول ودوس «ابدأ» تاني';" +
                "return 'ok:'+rows.length;";
    }

    /** شباك المستلزمات بيفتح وجدوله بيترسم بعد الأدوية — بنستنى ظهوره بدل مهلة ثابتة. */
    private static String procReadyJs() {
        return "var m=document.getElementById('proceduresModal');if(!m)return 'wait';" +
                "if(m.offsetHeight<=0)return 'wait';" +
                "var t=document.getElementById('proceduresEditableTable');if(!t)return 'wait';" +
                "var b=t.tBodies&&t.tBodies[0]?t.tBodies[0].rows.length:0;" +
                "return 'info:شباك المستلزمات فاتح — صفوف الجدول: '+b;";
    }

    /** قراءة صفوف الأصناف من صفحة القرار، مع كاش بسيط عشان قراءة فاضية ما تمسحش قراءة ناجحة. */
    private static String rowsJs() {
        return "var t=document.getElementById('decreeTreatmentProcTable');if(!t)return 'wait';" +
                ITEM_ROWS_JS +
                "var out=rows;" +
                "if(!out.length&&window.__decreeRows&&window.__decreeRows.length){out=window.__decreeRows;}" +
                "else{window.__decreeRows=out;}" +
                "if(!out.length)return 'wait';" +   // الجدول لسه بيتعيد بناءه — نستنى بدل ما نقرا فاضي
                "return 'rows:'+JSON.stringify(out);";
    }

    /** صفوف الأصناف الحقيقية على صفحة القرار — من غير الهيدر وصف الإجمالي. */
    private static final String ITEM_ROWS_JS =
            "var t=document.getElementById('decreeTreatmentProcTable');var rows=[];var i,j;" +
            "if(t){for(i=1;i<t.rows.length;i++){" +
            "var cs=[].slice.call(t.rows[i].cells).map(function(c){return (c.textContent||'').replace(/\\s+/g,' ').trim();});" +
            "var txt=cs.join('|');var nm=/[\\u0600-\\u06FF]/.test(txt),mo=false,dt2=false;" +
            "for(j=0;j<cs.length;j++){var sv=cs[j].replace(/,/g,'');" +
            "if(/\\d+(\\.\\d+)?/.test(sv))mo=true;" +
            "if(/\\d{4}-\\d{2}-\\d{2}/.test(cs[j])||/\\d{1,2}\\/\\d{1,2}\\/\\d{4}/.test(cs[j]))dt2=true;}" +
            "if(!nm||!mo||!dt2)continue;rows.push(txt);}}";

    /** قراءة قيم الصف في نداء لوحده — الصف بيتجاب من الصفحة من جديد كل مرة، ومفيش أي عنصر محتفظ بيه. */
    private static String readJs(String code, boolean drug, String qty, String total, String date, String disp) {
        String tsel = drug ? "input.TotalSellingPrice" : "input.ProcPrice";
        String dsel = drug ? "input.Date" : "input.ProcDate";
        return "var tr=document.getElementById(" + q(code) + ");" +
                "if(!tr){var tb=document.querySelector('table tbody tr.selected')||document.querySelector('table tbody tr');" +
                "if(tb&&String(tb.id||'').indexOf('" + code + "')>=0)tr=tb;}" +
                "if(!tr)return 'wait';" +
                "if(!tr.parentNode)return 'wait';" +
                "var q1=tr.querySelector('input.Quantity');" +
                "var t1=tr.querySelector('" + tsel + "');" +
                "var d1=tr.querySelector('" + dsel + "')" + (drug ? "" : "||tr.querySelector('input.Date')") + ";" +
                "if(!q1||!t1||!d1)return 'wait';" +
                "var a=String(q1.value||''),b=String(t1.value||''),c=String(d1.value||'');" +
                "var info='الصف '+String(tr.id||'?')+' — موجود في الصفحة: نعم — كمية '+a+' ، مبلغ '+b+' ، تاريخ '+c;" +
                "if(a!==String(" + q(qty) + "))return 'missing::'+info+' — الكمية مش المطلوب';" +
                "if(b!==String(" + q(total) + "))return 'missing::'+info+' — المبلغ مش المطلوب';" +
                "if(c!==String(" + q(date) + ")&&c!==String(" + q(disp) + "))return 'missing::'+info+' — التاريخ مش المطلوب';" +
                "return 'info:'+info;";
    }

    private static String pressHelper() {
        return "function enjPress(el){if(!el)return;['mousedown','mouseup','click'].forEach(function(n){el.dispatchEvent(new MouseEvent(n,{bubbles:true,cancelable:true,view:window}));});}" +
                "function enjPlus(td){if(!td)return null;var b=td.querySelector('button');if(b)return b;" +
                "var all=td.querySelectorAll('*'),i,t,cl;" +
                "for(i=0;i<all.length;i++){t=(all[i].textContent||'').trim();cl=String(all[i].className||'');" +
                "if(t==='+'||cl.indexOf('fa-plus')>=0||cl.indexOf('dtr-control')>=0||cl.indexOf('plus')>=0)return all[i];}" +
                "return null;}";
    }

    /** قراءة قايمة الموقع اللي زرار الإضافة بيقرأ منها — للّوج. */
    /** قراءة قايمة الموقع، وبتستنى لحد ما العدد يوصل للمتوقع (بدل النوم الثابت). */
    private static String listWaitJs(String which, int expected) {
        String base = listJs(which);
        String var = "proc".equals(which) ? "globalProcList" : "globalDrugList";
        return "var g=window." + var + "||[];if(g.length<" + expected + ")return 'wait';" + base;
    }

    private static String listJs(String which) {
        if ("proc".equals(which)) {
            return js("var g=window.globalProcList||[];var a=[],i;for(i=0;i<g.length;i++){" +
                    "a.push(String(g[i].SUBPROCID)+'|ك='+g[i].DRUGUNITS+'|س='+g[i].UNITPRICE+'|ت='+g[i].DECTREATPROCHOSCOST+'|ي='+(g[i].EXECUTIONDATE||''));}" +
                    "return 'list:'+JSON.stringify({n:g.length,items:a});");
        }
        return js("var g=window.globalDrugList||[];var a=[],i;for(i=0;i<g.length;i++){" +
                "a.push(String(g[i].DRUGID)+'|ك='+g[i].DRUGUNITS+'|س='+g[i].UNITPRICE+'|ت='+g[i].DECTREATPROCHOSCOST+'|ي='+(g[i].EXECUTIONDATE||''));}" +
                "return 'list:'+JSON.stringify({n:g.length,items:a});");
    }

    private void add(String label, String js, long wait, String fail) {
        add(label, js, wait, fail, 0);
    }

    /** خطوة كتابة: مش مهم ترجّع حاجة. */
    private void addWrite(String label, String js, long wait, String fail) {
        labels.add(label);
        steps.add(new Step(js, wait, fail, null, 0, true, 3000));
        stepItem.add(curItem);
    }

    private void add(String label, String js, long wait, String fail, int expect) {
        labels.add(label);
        steps.add(new Step(js, wait, fail, null, expect, false, 3000));
        stepItem.add(curItem);
    }

    /** خطوة بتستنى شرط (بترجّع 'wait') بمهلة محددة — بدل النوم الثابت. */
    private void addWait(String label, String js, long wait, String fail, int maxWaitMs) {
        labels.add(label);
        steps.add(new Step(js, wait, fail, null, 0, false, maxWaitMs));
        stepItem.add(curItem);
    }

    /** خطوة تنقّل مباشر لعنوان معروف على الموقع. */
    private void addNav(String label, String url, long wait, String fail) {
        labels.add(label);
        steps.add(new Step(null, wait, fail, url, 0, false, 6000));
        stepItem.add(curItem);
    }

    private void step() {
        if (!running) return;
        if (at >= steps.size()) {
            finish(true, "خلصت", added, items.length(), null);
            return;
        }
        final Step s = steps.get(at);
        final String label = labels.get(at);
        if (pendingInvoice && label != null && label.startsWith("اضافة فاتورة")) {
            SmcLog.info(label + " — اتخطت: الموقع قال فيه فاتورة معلقة");
            at++;
            step();
            return;
        }
        if (s.url != null) {
            if (tries == 0) ui.log(label);
            SmcLog.step(label, "تنقّل مباشر للعنوان: " + s.url);
            try { android.webkit.CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
            web.loadUrl(s.url);
            tries = 0;
            at++;
            h.postDelayed(new Runnable() {
                public void run() {
                    step();
                }
            }, s.wait);
            return;
        }
        if (tries == 0 && nullRetried) nullRetried = false;
        if (tries == 0) ui.log(label);
        String body = "(function(){try{" + s.js + "}catch(e){return 'missing::خطأ في الصفحة: '+((e&&e.message)?e.message:e);}})();";
        web.evaluateJavascript(helper() + body, new ValueCallback<String>() {
            @Override
            public void onReceiveValue(String raw) {
                String v = unq(raw);
                if ((raw == null || v.isEmpty() || "null".equals(v) || "undefined".equals(v)) && s.noResult) {
                    SmcLog.step(label, "اتنفذت (من غير قيمة راجعة)");
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if ((raw == null || v.isEmpty() || "null".equals(v) || "undefined".equals(v)) && !nullRetried) {
                    nullRetried = true;
                    SmcLog.step(label, "ردّت null — إعادة محاولة واحدة بعد 300 مللي");
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, 300);
                    return;
                }
                if (raw == null || v.isEmpty() || "null".equals(v) || "undefined".equals(v)) {
                    SmcLog.fail(label, "الجافاسكريبت رجّع null — الخطوة ما اتنفذتش");
                    finish(false, "وقفت عند: " + label, added, items.length(),
                            "خطوة «" + label + "» ما اتنفذتش (الجافاسكريبت رجّع null)");
                    return;
                }
                if (v.startsWith("ERR:")) {
                    SmcLog.fail(label, v);
                    finish(false, "وقفت عند: " + label, added, items.length(), v);
                    return;
                }
                if (v.startsWith("missing::")) {
                    SmcLog.fail(label, v.substring(9));
                    finish(false, "وقفت عند: " + label, added, items.length(), v.substring(9));
                    return;
                }
                if (v.startsWith("wait")) {
                    tries++;
                    if (tries * 200 > s.maxWaitMs) {
                        SmcLog.fail(label, "الشرط ما اتحققش في " + s.maxWaitMs + " مللي — " + s.fail);
                        try {
                            web.evaluateJavascript("(function(){try{" +
                                    "var m=document.getElementById('proceduresModal')||document.getElementById('drugsModal');" +
                                    "var t=document.getElementById('proceduresEditableTable')||document.getElementById('drugsEditableTable');" +
                                    "var b=(t&&t.tBodies&&t.tBodies[0])?t.tBodies[0].rows.length:-1;" +
                                    "return 'الشباك: '+(m?(m.offsetHeight>0?'فاتح':'مقفول'):'مش موجود')+' | صفوف الجدول: '+b+' | الصفحة: '+String(location.href||'');" +
                                    "}catch(e){return 'تشخيص فشل: '+e;}})()",
                                    new ValueCallback<String>() {
                                        @Override
                                        public void onReceiveValue(String d) {
                                            SmcLog.info("وقت الوقوف — " + unq(d));
                                        }
                                    });
                        } catch (Throwable ignored) {
                        }
                        finish(false, "وقفت عند: " + label, added, items.length(), s.fail);
                        return;
                    }
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, 200);
                    return;
                }
                if (v.startsWith("info:")) {
                    SmcLog.info(label + " — " + v.substring(5));
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if (v.equals("next")) {
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if (v.startsWith("list:")) {
                    SmcLog.info(label + " — " + v.substring(5));
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if (v.startsWith("rows:")) {
                    lastRows = v.substring(5);
                    SmcLog.step(label, "قرأ الصفوف: " + lastRows);
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if (v.startsWith("total:")) {
                    try {
                        invoiceTotal = Double.parseDouble(v.substring(6).trim());
                    } catch (Throwable ignored) {
                    }
                    SmcLog.info(label + " — إجمالي الفاتورة الشهرية على الموقع: " + v.substring(6));
                    tries = 0;
                    at++;
                    h.postDelayed(new Runnable() {
                        public void run() {
                            step();
                        }
                    }, s.wait);
                    return;
                }
                if (v.startsWith("ok:") || v.startsWith("info:") || v.startsWith("list:")) {
                    int ii = at < stepItem.size() ? stepItem.get(at) : -1;
                    if (ii >= 0 && ii < itemDone.length && label.startsWith("التأكد إن الموقع خد")) itemDone[ii] = true;
                }
                if (v.startsWith("ok:")) {
                    String detail = v.substring(3).trim();
                    try {
                        int n = Integer.parseInt(detail);
                        if (baseRows < 0) baseRows = n;
                        else if (n > baseRows + added) added = n - baseRows;
                        SmcLog.step(label, "تمام — عدد الصفوف على القرار: " + n);
                        if (s.expect > 0 && baseRows >= 0 && n < baseRows + s.expect) {
                            SmcLog.fail(label, "الصفوف على القرار " + n + " والمتوقع " + (baseRows + s.expect));
                            finish(false, "وقفت عند: " + label, added, items.length(),
                                    "الصفوف مش نازلة على القرار — الصفوف " + n + " والمتوقع " + (baseRows + s.expect));
                            return;
                        }
                    } catch (Exception e) {
                        SmcLog.step(label, "تمام (" + detail + ")");
                    }
                } else {
                    SmcLog.step(label, "تمام [" + v + "]");
                }
                try { android.webkit.CookieManager.getInstance().flush(); } catch (Throwable ignored) {}
                tries = 0;
                at++;
                h.postDelayed(new Runnable() {
                    public void run() {
                        step();
                    }
                }, s.wait);
            }
        });
    }

    /** رسالة من الموقع وقت التشغيل: «يوجد فاتورة معلقة» معناها إن الفاتورة اتسجلت خلاص — مفيش دوس تاني. */
    void noteSiteMessage(String msg) {
        if (msg == null) return;
        String m = msg.replace("\u200f", "");
        if (m.contains("فاتورة معلقة") || (m.contains("فاتورة") && m.contains("معلقة"))) {
            if (!pendingInvoice) SmcLog.info("الموقع قال: " + m + " — الفاتورة مسجلة خلاص، مش هدوس «اضافة فاتورة» تاني");
            pendingInvoice = true;
        }
    }

    private void finish(boolean ok, String summary, int addedCount, int total, String error) {
        running = false;
        if (!ok) {
            stopReason = error == null ? "" : error;
            failedItem = (at >= 0 && at < stepItem.size()) ? stepItem.get(at) : -1;
        }
        if (ok) {
            String why = checkRows();
            if (why != null) {
                ok = false;
                error = why;
                stopReason = why;
                failedItem = -1;
            } else {
                reviewRan = true;
                addedCount = reviewFound;
            }
        }
        String detail = reportText();
        SmcLog.info("نتيجة المحاولة: " + (ok ? "تمام" : "وقفت") + " — اتضاف " + addedCount + " من " + total
                + (error == null || error.isEmpty() ? "" : " — السبب: " + error));
        for (String line : detail.split("\n")) {
            if (line != null && !line.trim().isEmpty()) SmcLog.info("تقرير: " + line);
        }
        ui.done(ok, detail, addedCount, total, error, reportJson());
    }

    /** ملخص التقرير للدايلوج: نجح كام، الإجمالي، والأصناف اللي فشلت بس. */
    private String reportJson() {
        try {
            JSONObject r = new JSONObject();
            int okN = 0;
            double sum = 0;
            JSONArray fails = new JSONArray();
            for (int i = 0; i < items.length(); i++) {
                JSONObject o = items.optJSONObject(i);
                if (o == null) continue;
                double amt = itemAmount(o);
                sum += amt;
                boolean done = i < itemOnDecree.length && itemOnDecree[i];
                if (done) {
                    okN++;
                } else {
                    JSONObject f = new JSONObject();
                    f.put("name", o.optString("name"));
                    f.put("code", o.optString("code").trim());
                    f.put("amt", money(amt));
                    f.put("why", itemWhy(i));
                    fails.put(f);
                }
            }
            r.put("ok", okN);
            r.put("total", items.length());
            r.put("sum", money(sum));
            r.put("invoice", invoiceTotal > 0 ? money(invoiceTotal) : "");
            r.put("fails", fails);
            return r.toString();
        } catch (Throwable t) {
            return "{}";
        }
    }

    private double itemAmount(JSONObject o) {
        double amt = o.optDouble("amount", 0);
        if (amt <= 0) amt = o.optDouble("qty", 0) * o.optDouble("price", 0);
        return amt;
    }

    /** سبب قصير لصنف مش متأكد. */
    private String itemWhy(int i) {
        if (i == failedItem && stopReason != null && !stopReason.isEmpty()) return stopReason;
        if (failedItem >= 0 && i > failedItem) return "ماوصلناش ليه";
        if (i < itemDone.length && itemDone[i]) return "نزل قايمة الموقع بس مش ظاهر على القرار";
        return "مش موجود على القرار";
    }

    /** التقرير الكامل — بيتكتب في اللوج سطر لكل صنف. */
    private String reportText() {
        StringBuilder sb = new StringBuilder();
        int okN = 0;
        double sum = 0;
        for (int i = 0; i < items.length(); i++) {
            if (i < itemOnDecree.length && itemOnDecree[i]) okN++;
            JSONObject o = items.optJSONObject(i);
            if (o != null) sum += itemAmount(o);
        }
        sb.append("نجح ").append(okN).append(" من ").append(items.length())
          .append(" — إجمالي الأصناف ").append(money(sum));
        if (invoiceTotal > 0) sb.append(" — إجمالي الفاتورة الشهرية على الموقع ").append(money(invoiceTotal));
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            boolean done = i < itemOnDecree.length && itemOnDecree[i];
            sb.append("\n").append(i + 1).append(") ").append(done ? "✓ نجح" : "✗ فشل")
              .append(" — ").append(o.optString("name"))
              .append(" — كود ").append(o.optString("code").trim())
              .append(" — كمية ").append(num(o.optDouble("qty", 0)))
              .append(" — مبلغ ").append(money(itemAmount(o)))
              .append(" — ").append(date);
            if (done && i < itemNote.length && itemNote[i] != null && !itemNote[i].isEmpty())
                sb.append(" (").append(itemNote[i]).append(")");
            if (!done) sb.append(" — ").append(itemWhy(i));
        }
        if (!reviewRan) sb.append("\n(المراجعة النهائية على القرار ما اتعملتش — التشغيل وقف قبلها)");
        return sb.toString();
    }

    /**
     * المراجعة: بنطابق كل صنف مع صف على القرار (بالمبلغ بسماحية قروش + التاريخ).
     * ولو إجمالي الفاتورة الشهرية على الموقع يساوي مجموع الأصناف، ده لوحده بيثبت إن الكل نزل.
     * بنوقف بس لو مفيش صفوف خالص ومفيش فاتورة بتأكد.
     */
    private String checkRows() {
        reviewFound = 0;
        reviewMissing.clear();
        itemOnDecree = new boolean[items.length()];
        itemNote = new String[items.length()];
        SmcLog.info("اللي اتقرأ من جدول القرار: " + (lastRows == null || lastRows.isEmpty() ? "(فاضي)" : lastRows));
        JSONArray rows = null;
        try {
            rows = new JSONArray(lastRows == null || lastRows.isEmpty() ? "[]" : lastRows);
        } catch (Throwable t) {
            rows = new JSONArray();
        }
        String disp = dateDisp();
        boolean[] used = new boolean[rows.length()];
        java.util.Map<String, Integer> seen = new java.util.HashMap<String, Integer>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String code = o.optString("code").trim();
            double amt = itemAmount(o);
            double alt = o.optDouble("price", 0);
            seen.put(code, (seen.containsKey(code) ? seen.get(code) : 0) + 1);
            String occ = ofCode(code) > 1 ? " — مرة " + seen.get(code) + " من " + ofCode(code) : "";
            int hit = -1;
            for (int r = 0; r < rows.length(); r++) {
                if (used[r]) continue;
                String row = String.valueOf(rows.opt(r));
                if (!rowHasAmount(row, amt) && (alt <= 0 || !rowHasAmount(row, alt))) continue;
                if (!date.isEmpty() && row.indexOf(date) < 0 && (disp.isEmpty() || row.indexOf(disp) < 0)) continue;
                hit = r;
                break;
            }
            if (hit >= 0) {
                used[hit] = true;
                itemOnDecree[i] = true;
                reviewFound++;
                SmcLog.info("مراجعة: ✓ «" + o.optString("name") + "» كود " + code + occ + " — الصف: " + rows.opt(hit));
            } else {
                SmcLog.info("مراجعة: ✗ «" + o.optString("name") + "» كود " + code + occ + " — مفيش صف على القرار بمبلغ " + money(amt));
            }
        }
        // تأكيد تاني: إجمالي الفاتورة الشهرية على الموقع
        double sum = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != null) sum += itemAmount(o);
        }
        if (invoiceTotal > 0 && Math.abs(invoiceTotal - sum) <= 0.10) {
            for (int i = 0; i < itemOnDecree.length; i++) {
                if (!itemOnDecree[i]) {
                    itemOnDecree[i] = true;
                    itemNote[i] = "مؤكد بإجمالي الفاتورة الشهرية";
                    reviewFound++;
                }
            }
            SmcLog.info("إجمالي الفاتورة الشهرية على الموقع " + money(invoiceTotal)
                    + " = مجموع الأصناف " + money(sum) + " — الحفظ مؤكد");
        }
        if (rows.length() == 0 && reviewFound == 0) {
            return "الحفظ ما نزلش على القرار — مفيش صفوف ولا فاتورة شهرية بتأكد";
        }
        return null;
    }

    /** المقارنة بالمبلغ بسماحية قروش قليلة — فرق التقريب بين الأبلكيشن والموقع مش فشل. */
    private static boolean rowHasAmount(String row, double target) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+(?:\\.\\d+)?").matcher(row.replace(",", ""));
        while (m.find()) {
            try {
                double v = Double.parseDouble(m.group());
                if (Math.abs(v - target) <= 0.05) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** كام صنف في الفاتورة بنفس الكود. */
    private int ofCode(String code) {
        int n = 0;
        for (int i = 0; i < items.length(); i++) {
            JSONObject x = items.optJSONObject(i);
            if (x != null && code.equals(x.optString("code").trim())) n++;
        }
        return Math.max(n, 1);
    }

    /** تاريخ العملية بصيغة العرض اللي الموقع بيستعملها: 01/12/2026. */
    private String dateDisp() {
        if (date == null || date.length() != 10 || date.charAt(4) != '-') return "";
        return date.substring(8, 10) + "/" + date.substring(5, 7) + "/" + date.substring(0, 4);
    }

    private static String money(double v) {
        return String.format(java.util.Locale.US, "%.2f", v);
    }

    private String helper() {
        return "if(!window.set){window.set=function(el,v){el.value=v;el.dispatchEvent(new Event('input',{bubbles:true}));el.dispatchEvent(new Event('change',{bubbles:true}));};}";
    }

    private static String q(String s) {
        return JSONObject.quote(s == null ? "" : s);
    }

    private static String num(double d) {
        if (d == Math.rint(d)) return String.valueOf((long) d);
        return String.valueOf(d);
    }

    private static String unq(String raw) {
        if (raw == null) return "";
        String v = raw.trim();
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            try {
                return new JSONArray("[" + v + "]").getString(0);
            } catch (Throwable t) {
                v = v.substring(1, v.length() - 1);
                v = v.replace("\\\"", "\"").replace("\\n", " ");
            }
        }
        return v;
    }

    static String js(String body) {
        return body;
    }
}
