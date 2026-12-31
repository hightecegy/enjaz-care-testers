/* «فاتورة نفقة الدولة» — third statement type: department picker, decree data,
   invoice review, portal step and departments settings. Loaded after ngq.js. */
(function () {
  // مفتاحين منفصلين لكل قسم: نوع الكشف (كشف حساب كامل / رفع مباشر) ورفع السيرفر.
  // العناية المركزة والقلبية: كشف حساب كامل + نسخة على السيرفر، الاتنين مع بعض.
  // جراحات وقسطرة قلبية: رفع مباشر من غير سيرفر.
  var DEFAULT_DEPTS = [
    { id: 'd1', name: 'عناية مركزة', server: true, statement: true },
    { id: 'd2', name: 'عناية قلبية', server: true, statement: true },
    { id: 'd3', name: 'جراحات', server: false, statement: false },
    { id: 'd4', name: 'قسطرة قلبية', server: false, statement: false }
  ];
  if (!Array.isArray(db.depts) || !db.depts.length) {
    db.depts = DEFAULT_DEPTS.map(function (x) { return { id: x.id, name: x.name, server: x.server, statement: x.statement }; });
  } else {
    // ترقية الأقسام المحفوظة من 2.0/2.0.1: النوع الافتراضي حسب الاسم
    db.depts.forEach(function (d) {
      if (typeof d.statement !== 'boolean') d.statement = (d.name === 'عناية مركزة' || d.name === 'عناية قلبية');
    });
  }

  // الإعدادات الافتراضية للأقسام: بتتكتب بس لو القسم لسه مالوش قيمة محفوظة،
  // ومش بنلمس أي قسم هو غيّر إعداده بنفسه.
  // ترتيب الأقسام في كل مكان: وحدات العناية الأول، وبعدها الباقي
  var DEPT_ORDER = ['عناية مركزة', 'عناية قلبية', 'جراحات', 'قسطرة قلبية'];
  function deptRank(name) { var i = DEPT_ORDER.indexOf(String(name || '')); return i < 0 ? 99 : i; }
  function sortDepts() {
    (db.depts || []).sort(function (a, b) { return deptRank(a.name) - deptRank(b.name) || String(a.name).localeCompare(String(b.name), 'ar'); });
  }
  window.enjazDeptRank = deptRank;

  if (!db.deptsDefaultsV3) {
    DEFAULT_DEPTS.forEach(function (def) {
      var d = db.depts.filter(function (x) { return x.name === def.name; })[0];
      if (!d) {
        db.depts.push({ id: def.id, name: def.name, server: def.server, statement: def.statement });
        return;
      }
      d.server = def.server;
      d.statement = def.statement;
    });
    db.deptsDefaultsV3 = true;
    sortDepts();
    save();
  } else {
    sortDepts();
  }

  // تصحيح: العناية المركزة والقلبية كانوا محفوظين «سيرفر من غير كشف».
  // بنحوّل بس القسم اللي لسه على الإعداد القديم بالظبط، وأي قسم المستخدم غيّره بنفسه بنسيبه.
  if (!db.deptsDefaultsV4) {
    ['عناية مركزة', 'عناية قلبية'].forEach(function (nm) {
      var d = db.depts.filter(function (x) { return x.name === nm; })[0];
      if (d && d.server === true && d.statement === false) d.statement = true;
    });
    db.deptsDefaultsV4 = true;
    sortDepts();
    save();
  }

  if (!db.deptsDefaultsV2) {
    DEFAULT_DEPTS.forEach(function (def) {
      var d = db.depts.filter(function (x) { return x.name === def.name; })[0];
      if (!d) {
        db.depts.push({ id: def.id, name: def.name, server: def.server, statement: def.statement });
        return;
      }
      if (typeof d.server !== 'boolean') d.server = def.server;
      if (typeof d.statement !== 'boolean') d.statement = def.statement;
    });
    db.deptsDefaultsV2 = true;
    save();
  }
  function save() { try { persist(); } catch (e) { } }
  function deptOf(name) { return (db.depts || []).filter(function (d) { return d.name === name; })[0]; }
  function serverDept(name) { var d = deptOf(name); return !!(d && d.server); }
  function statementDept(name) { var d = deptOf(name); return !d || d.statement !== false; }
  function q(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  // ---------- styles
  var css = document.createElement('style');
  css.textContent =
    '#ngqBar{display:none!important}' +
    '.state-sw{display:grid;grid-template-columns:1fr 1fr 1.3fr;gap:6px;margin:8px 0 10px}' +
    '.state-sw[hidden]{display:none}' +
    '.state-sw button{padding:9px 4px;font-size:11.5px;line-height:1.35;border-radius:10px;white-space:normal;min-height:44px}' +
    '.state-sw .on{background:var(--teal);color:#fff}' +
    '.st-strip{display:flex;flex-wrap:wrap;gap:4px 10px;align-items:center;background:var(--soft);border:1px solid var(--line);border-radius:12px;padding:8px 10px;margin:0 0 10px;font-size:12px;line-height:1.6;color:var(--ink)}' +
    '.st-strip b{color:var(--teal)}' +
    '.st-row{display:flex;justify-content:space-between;gap:10px;padding:7px 0;border-top:1px solid var(--line);font-size:13px}' +
    '.st-row:first-child{border-top:0}.st-row .l{color:var(--muted)}' +
    '.st-row>span{flex:1;min-width:0}' +
    '.st-row>b{flex:none;white-space:nowrap;margin-inline-start:8px}' +
    '.st-code{display:inline-block;background:#e9f5ef;color:#2f6b52;border:1px solid #cfe4d9;border-radius:6px;padding:2px 8px;font-size:11.5px;font-weight:bold;margin-inline-end:6px;direction:ltr;vertical-align:middle;font-family:inherit;cursor:pointer;line-height:1.6}' +
    '.st-code.miss{background:#fdecea;color:#b3261e;border-color:#f5c6c2;direction:rtl;font-weight:normal}' +
    '.st-tot{display:flex;justify-content:space-between;background:var(--soft);border-radius:12px;padding:11px 13px;margin-top:12px;font-weight:bold;font-size:15px}' +
    '.st-sec{margin:16px 0 6px;padding:6px 10px;border-radius:8px;font-size:13px;font-weight:bold;background:#f1e6e0}' +
    '.st-step{display:flex;gap:10px;align-items:flex-start;padding:9px 0;border-top:1px solid var(--line);font-size:13px;line-height:1.6}' +
    '.st-step:first-child{border-top:0}' +
    '.st-step i{flex:none;width:22px;height:22px;border-radius:50%;background:var(--teal);color:#fff;font-style:normal;font-size:12px;display:flex;align-items:center;justify-content:center;font-weight:bold}' +
    '.dept-tile{display:flex;align-items:center;justify-content:space-between;width:100%;background:var(--surface);color:var(--ink);border:1.5px solid var(--teal);border-radius:14px;padding:16px;margin-bottom:10px;font-size:17px;font-weight:bold;text-align:right}' +
    '.dept-tile small{display:block;font-size:11px;font-weight:normal;color:var(--muted);margin-top:4px}' +
    '.dept-tile .ar{color:var(--teal);font-size:20px;line-height:1}' +
    '.state-dept{display:flex;align-items:center;gap:8px;margin:0 0 8px}' +
    '.state-dept[hidden]{display:none}' +
    '.state-dept label{margin:0;font-size:12px;white-space:nowrap;color:var(--muted)}' +
    '.state-dept select{min-height:38px;height:38px;padding:2px 8px;font-size:13px;border-radius:9px;flex:1}' +
    '.dept-line{display:flex;align-items:center;gap:8px;width:100%;background:var(--surface);color:var(--ink);border:1px solid var(--line);border-radius:11px;padding:9px 12px;font-size:12.5px;text-align:right;min-height:40px}' +
    '.dept-line span{color:var(--muted);font-size:11.5px}' +
    '.dept-line b{flex:1;color:var(--teal);font-size:13.5px}' +
    '.dept-line i{font-style:normal;color:var(--muted);font-size:11px;border:1px solid var(--line);border-radius:8px;padding:3px 8px}' +
    '.kind-boxes{display:grid;grid-template-columns:1fr 1fr;gap:8px;margin:6px 0 2px}' +
    '.kind-box{padding:14px 6px;font-size:14px;border-radius:12px;background:var(--soft);color:var(--ink);border:1.5px solid transparent}' +
    '.kind-box.on{background:var(--teal);color:#fff;border-color:var(--teal)}' +
    '.dept-acts{display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-start}' +
    '.dept-acts button{font-size:11px;padding:6px 9px}' +
    '.srv-ico{display:inline-flex;align-items:center;justify-content:center;width:22px;height:22px;min-height:22px;padding:0;border-radius:50%;font-size:13px;font-weight:bold;line-height:1;flex:none;vertical-align:middle;margin-inline-end:6px}' +
    '.srv-ico-ok{background:#e3f4ea;color:#1f7a4d;border:1px solid #bfe3cf}' +
    '.srv-ico-pending{background:#fff3e0;color:#a86a12;border:1px solid #f0d9b0}' +
    '.srv-ico-fail{background:#fdecea;color:#b3261e;border:1px solid #f5c6c2}' +
    '.srv-ico-na{background:#f1f5f4;color:#8a9c9a;border:1px solid #dce8e6}' +
    '.srv-q{display:flex;gap:8px;align-items:center;margin:8px 0 6px}' +
    '.srv-q input{flex:1;min-width:0}' +
    '.srv-q button{flex:none;padding:10px 14px;font-size:12px}' +
    '@media print{.state-sw,.state-dept{display:none!important}}';
  document.head.appendChild(css);

  // ---------- three-way type bar (ngq.js's own two-button bar is hidden)
  function bar() {
    var b = document.getElementById('stateBar');
    if (!b) {
      var host = document.getElementById('patientScreen');
      if (!host) return;
      b = document.createElement('div'); b.id = 'stateBar'; b.className = 'state-sw';
      host.parentNode.insertBefore(b, host);
    }
    var t = draft.type || 'normal';
    if (b.dataset.t === t && b.querySelectorAll('button').length === 3) {
      b.hidden = !(tab === 'patient' || tab === 'deptpick');
      deptRow();
      return;
    }
    b.dataset.t = t;
    b.innerHTML =
      '<button class="alt ' + (t === 'normal' ? 'on' : '') + '" onclick="stateType(\'normal\')">كشف حساب عادي</button>' +
      '<button class="alt ' + (t === 'ngq' ? 'on' : '') + '" onclick="stateType(\'ngq\')">غير القادرين</button>' +
      '<button class="alt ' + (t === 'state' ? 'on' : '') + '" onclick="stateType(\'state\')">فاتورة نفقة الدولة</button>';
    b.hidden = !(tab === 'patient' || tab === 'deptpick');
    deptRow();
  }
  function deptRow() {
    var host = document.getElementById('patientScreen');
    if (!host) return;
    var row = document.getElementById('stateDeptRow');
    if (draft.type !== 'state' || tab !== 'patient') { if (row) row.hidden = true; return; }
    if (!row) {
      row = document.createElement('div'); row.id = 'stateDeptRow'; row.className = 'state-dept';
      host.parentNode.insertBefore(row, host);
    }
    row.hidden = false;
    var cur = draft.patient.dept || '';
    var key = cur + ':' + (db.depts || []).length;
    if (row.dataset.cur !== key) {
      row.innerHTML = '<button type="button" class="dept-line" onclick="stateDeptPicker()">' +
        '<span>القسم</span><b>' + q(cur || 'اختر القسم') + '</b><i>تغيير</i></button>';
      row.dataset.cur = key;
    }
  }
  window.stateType = function (t) {
    draft.type = t; db.lastType = t;
    if (t === 'state' && !draft.patient.dept) draft.patient.dept = (db.depts && db.depts[0] ? db.depts[0].name : '');
    save();
    show('patient'); patientUI();
  };
  window.stateSetDept = function (name) {
    draft.patient.dept = name; draft.type = 'state'; save();
    show('patient'); patientUI();
  };
  window.statePickDept = function (name) {
    draft.type = 'state'; db.lastType = 'state';
    draft.patient.dept = name; save();
    show('patient'); patientUI();
  };

  // ---------- department picker
  function deptpickUI() {
    document.getElementById('deptpickScreen').innerHTML =
      '<section class="card"><h2>فاتورة نفقة الدولة</h2><p class="sub">اختار القسم الأول، وبعدها نفس خطوات الكشف العادي.</p>' +
      '<div class="actions" style="margin:0 0 10px"><button class="alt" onclick="stateAddDept()">+ إضافة قسم جديد</button></div>' +
      (db.depts || []).map(function (d) {
        return '<button class="dept-tile" data-n="' + q(d.name) + '" onclick="statePickDept(this.dataset.n)"><span>' + q(d.name) +
          '<small>' + (d.statement === false ? 'رفع مباشر' : 'كشف حساب') + ' · ' + (d.server ? 'سيرفر' : 'على الجهاز') + '</small></span><span class="ar">‹</span></button>';
      }).join('') +
      '<div class="actions"><button class="alt" onclick="stateAddDept()">+ إضافة قسم جديد</button><button class="alt" onclick="show(\'depts\')">إعدادات الأقسام</button></div></section>';
    bar();
  }

  // ---------- patient screen: normal fields + decree block
  var _patientUI = patientUI;
  patientUI = function () {
    _patientUI();
    if (draft.type !== 'state') { bar(); return; }
    var c = document.querySelector('#patientScreen .patient-card');
    if (!c) { bar(); return; }
    var pill = c.querySelector('.pill');
    if (pill) pill.textContent = 'نفقة الدولة · ' + (draft.patient.dept || 'بدون قسم') + ' · مستشفى قنا العام';
    var h2 = c.querySelector('h2');
    if (h2) h2.textContent = 'بيانات الفاتورة';
    var onlyDecree = !statementDept(draft.patient.dept);
    var g = c.querySelector('.grid');
    if (g && !document.getElementById('stDecree')) {
      g.insertAdjacentHTML('afterbegin',
        '<div class="wide" id="stDecree" style="border:1px solid var(--line);border-radius:12px;padding:10px;background:var(--soft)">' +
        '<div class="grid" style="gap:10px">' +
        '<div><label for="p_dec">رقم القرار</label><input id="p_dec" value="' + q(draft.patient.decision) + '" oninput="draft.patient.decision=this.value;persist()" autocomplete="off"></div>' +
        '<div><label for="p_op">تاريخ الصرف</label><input id="p_op" type="date" value="' + q(draft.patient.opDate) + '" oninput="draft.patient.opDate=this.value;persist()"></div>' +
        '</div></div>');
    }
    if (g && onlyDecree) {
      var st = document.getElementById('stDecree');
      if (st && st.nextSibling) {
        // نخفي كل خانات الكشف العادي، ونسيب رقم القرار والتاريخ بس
        var kids = g.children;
        for (var i = 0; i < kids.length; i++) {
          if (kids[i] !== st) kids[i].style.display = 'none';
        }
      }
      if (h2) h2.textContent = 'فاتورة نفقة الدولة';
    }
    var ac = c.querySelector('.actions');
    if (ac) ac.innerHTML = '<button onclick="show(\'featured\')">التالي: إضافة الأصناف</button>' +
      '<button class="alt" onclick="stateSaveAndNew()">حفظ نهائي وبيان جديد</button>' +
      '<button class="danger ngq-clr" onclick="stateClearForm()">مسح البيانات</button>';
    // استدعاء من السيرفر: سطر لوحده فوق الزراير عشان الصف تحت يفضل زي الكشف العادي بالظبط
    if (ac && !document.getElementById('stRecallRow')) {
      ac.insertAdjacentHTML('beforebegin', '<div class="actions" id="stRecallRow" style="margin:14px 0 0"><button class="alt" onclick="serverPick()">استدعاء من السيرفر</button></div>');
    }
    if (ac && !document.getElementById('stHint')) {
      ac.insertAdjacentHTML('beforebegin', '<p class="hint" id="stHint" style="margin:8px 2px 0">' +
        (onlyDecree
          ? 'القسم ده محتاج رقم القرار وتاريخ العملية والأصناف بس — من غير بيانات كشف.'
          : 'نفس خطوات الكشف العادي + رقم القرار وتاريخ العملية. البيانات دي هي اللي هتتكتب على موقع المجالس.') + '</p>');
    }
    bar();
  };

  // ---------- حفظ نهائي وبيان جديد: نفس الكشف العادي، بس النوع والقسم بيفضلوا
  window.stateSaveAndNew = function () {
    if (draft.type !== 'state') { saveStatement(); return; }
    var dept = (draft.patient || {}).dept || '';
    var ok = saveStatement();
    if (ok !== true) return;
    draft.type = 'state';
    db.lastType = 'state';
    draft.patient.dept = dept;
    try { persist(); } catch (e) { }
    try { patientUI(); } catch (e) { }
  };

  // ---------- مسح بيانات فاتورة نفقة الدولة: كل الخانات والأصناف تفضي، اسم الصيدلي والقسم بيفضلوا
  window.stateClearForm = function () {
    if (draft.type !== 'state') return;
    var p = draft.patient || {};
    var keys = ['decision', 'opDate', 'name', 'ticket', 'admit', 'leave', 'diagnosis', 'doctor'];
    var any = keys.filter(function (k) { return String(p[k] == null ? '' : p[k]).trim() !== ''; });
    var hasItems = !!(draft.entries && draft.entries.length);
    var doClear = function () {
      keys.forEach(function (k) { p[k] = ''; });
      draft.patient = p;
      // الأصناف كمان: الفاتورة تبدأ فاضية
      draft.entries = [];
      draft.sheetNo = 1;
      try { featuredPending = {}; } catch (e) { }
      try { entryEditor = {}; } catch (e) { }
      try { persist(); } catch (e) { }
      try { show('patient'); } catch (e) { }
      try { patientUI(); } catch (e) { }
      toast('اتمسحت البيانات والأصناف — القسم واسم الصيدلي زي ما هما');
    };
    if (!any.length && !hasItems) { doClear(); return; }
    var m = document.getElementById('modal');
    if (!m) { doClear(); return; }
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true"><h3>تمسح بيانات الفاتورة؟</h3>' +
      '<p class="sub">هيتشال: رقم القرار، تاريخ الصرف، اسم المريض، رقم التذكرة، تاريخ الدخول، تاريخ الخروج، التشخيص، الطبيب المعالج' +
      (hasItems ? '، وكل الأصناف المضافة في الفاتورة (' + (draft.entries.length) + ' صنف).' : '.') + '</p>' +
      '<p class="hint">اسم الصيدلي بيفضل زي ما هو، والقسم كمان.</p>' +
      '<div class="actions"><button class="danger" id="stClearYes">امسح البيانات</button><button class="alt" id="stClearNo">إلغاء</button></div></div>';
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('stClearNo').onclick = close;
    document.getElementById('stClearYes').onclick = function () { close(); doClear(); };
  };

  // ---------- entries strip + total label
  var _entriesUI = entriesUI;
  entriesUI = function () {
    _entriesUI();
    if (draft.type !== 'state') return;
    var host = document.getElementById('entriesScreen');
    if (!host) return;
    host.innerHTML = host.innerHTML.replace('إجمالي الكشف', 'إجمالي الفاتورة');
    var acts = host.querySelectorAll('.actions');
    var last = acts.length ? acts[acts.length - 1] : null;
    if (last && last.querySelector('button[onclick*="saveStatement"]')) {
      var canPrint = statementDept(draft.patient.dept); // رفع مباشر مالوش طبع خالص
      last.innerHTML = '<button onclick="stateReview()">التالي: مراجعة الفاتورة</button>' +
        (canPrint ? '<button class="alt" onclick="show(\'report\')">معاينة وطباعة</button>' : '') +
        '<button class="alt" onclick="saveTemporary()">▣ حفظ مؤقت</button>';
    }
    if (!host.querySelector('.st-strip')) {
      host.insertAdjacentHTML('afterbegin', '<div class="st-strip">نفقة الدولة · <b>رقم القرار ' + q(draft.patient.decision || '—') + '</b> · ' + q(draft.patient.dept || '—') + ' · ' + q(arDig(draft.patient.opDate || '')) + '</div>');
    }
  };

  // ---------- review screen
  function reviewUI() {
    var p = draft.patient, es = draft.entries, tot = es.reduce(function (s, x) { return s + x.amount; }, 0);
    var rows = es.map(function (x) {
      var it = (db.catalog || []).filter(function (c) { return c.id === x.itemId; })[0];
      var codeVal = (it && it.stateCode) || x.stateCode || '';
      var chip = '<button type="button" class="st-code' + (codeVal ? '' : ' miss') + '"' +
        ' data-i="' + q(x.id) + '" onclick="stateCodeEdit(this.dataset.i)"' +
        ' title="كود نفقة الدولة — دوس تكتبه">' + (codeVal ? q(codeVal) : 'ناقص') + '</button>';
      return '<div class="st-row"><span>' + chip + q(displayName(x)) + ' <small style="color:var(--muted)">× ' + arDig((x.qtyMilli / 1000)) + ' ' + q(x.unit || '') + '</small></span><b>' + money(x.amount) + '</b></div>';
    }).join('');
    document.getElementById('stateinvScreen').innerHTML =
      '<section class="card"><h2>مراجعة الفاتورة</h2><p class="sub">اللي هيتم إدخاله على موقع المجالس.</p>' +
      '<div class="st-row"><span class="l">اسم المريض</span><b>' + q(p.name || '—') + '</b></div>' +
      '<div class="st-row"><span class="l">رقم القرار</span><b>' + q(p.decision || '—') + '</b></div>' +
      '<div class="st-row"><span class="l">تاريخ العملية</span><b>' + q(p.opDate ? arDig(p.opDate.split('-').reverse().join('/')) : '—') + '</b></div>' +
      '<div class="st-row"><span class="l">القسم</span><b>' + q(p.dept || '—') + (serverDept(p.dept) ? ' <span class="badge" style="background:#e9f5ef;color:#397456">سيرفر</span>' : ' <span class="badge">محلي</span>') + '</b></div>' +
      '</section>' +
      '<section class="card"><h3>الأصناف <span class="badge">' + arDig(es.length) + '</span></h3>' + (rows || '<div class="empty">مفيش أصناف</div>') +
      '<div class="st-tot"><span>إجمالي الفاتورة</span><span>' + money(tot) + ' ج.م</span></div></section>' +
      '<section class="card"><h3>الإدخال على موقع المجالس</h3>' +
      (draft.pulledFrom ? '<div class="notice">الفاتورة دي مستدعاة من السيرفر: قرار ' + arDig(draft.pulledFrom.decree || '—') + ' · ' + q(draft.pulledFrom.department || '') + ' · ' + q(draft.pulledFrom.opDate || '') + ' · ' + arDig(draft.pulledFrom.itemCount || 0) + ' صنف · ' + money(draft.pulledFrom.total) + ' ج.م</div>' : '') +
      '<div class="actions" style="margin-top:4px"><button onclick="portalUpload()">ارفع على موقع المجالس</button><button class="alt" onclick="serverPick()">استدعاء من السيرفر</button></div>' +
      (function () {
        var pt = draft.portal;
        if (!pt) return '<p class="hint">هيتنقل على الموقع بنفسه، صنف صنف، ويقف عند أول مشكلة.</p>';
        return '<p class="hint" style="color:' + (pt.ok ? '#2f6b52' : '#b3261e') + '">' +
          (pt.ok ? 'اتضاف ' + arDig(pt.added) + ' من ' + arDig(pt.total) + ' على الموقع'
                 : 'الرفع وقف: ' + q(pt.error || '') + ' — اتضاف ' + arDig(pt.added) + ' من ' + arDig(pt.total)) +
          '</p>';
      })() + '</section>' +
      '<section class="card"><div class="actions" style="margin-top:0"><button class="alt" onclick="show(\'patient\')">تعديل البيانات</button><button class="alt" onclick="show(\'entries\')">تعديل الأصناف</button><button onclick="saveStateInvoice()">حفظ الفاتورة</button></div></section>';
    bar();
  }
  window.saveStateInvoice = function () {
    var dept = draft.patient.dept || '';
    if (!saveStatement()) return;
    draft.type = 'state'; db.lastType = 'state';
    draft.patient.dept = dept;
    try { persist(); } catch (e) { }
    show('patient'); patientUI();
    toast('اتحفظت الفاتورة — جاهز لفاتورة جديدة');
  };
  window.copyInvoice = function () {
    var p = draft.patient, es = draft.entries, lines = [];
    lines.push('فاتورة نفقة الدولة');
    lines.push('اسم المريض: ' + (p.name || ''));
    lines.push('رقم القرار: ' + (p.decision || ''));
    lines.push('تاريخ العملية: ' + (p.opDate || ''));
    lines.push('القسم: ' + (p.dept || ''));
    es.forEach(function (x, i) { lines.push((i + 1) + ') ' + displayName(x) + ' — ' + (x.qtyMilli / 1000) + ' ' + (x.unit || '') + ' — ' + money(x.amount)); });
    lines.push('الإجمالي: ' + money(es.reduce(function (s, x) { return s + x.amount; }, 0)));
    var txt = lines.join('\n');
    try {
      var ta = document.createElement('textarea'); ta.value = txt; ta.style.position = 'fixed'; ta.style.opacity = '0';
      document.body.appendChild(ta); ta.select(); document.execCommand('copy'); document.body.removeChild(ta);
      toast('اتنسخت بيانات الفاتورة');
    } catch (e) { toast('مش قادر ينسخ — حدد النص من الشاشة'); }
  };
  // ---------- الرفع على موقع المجالس: بيتنفذ جوه التطبيق صنف صنف
  window.portalUpload = function () {
    var p = draft.patient, es = draft.entries || [];
    if (!String(p.decision || '').trim()) { show('patient'); patientWarning('اكتب رقم القرار الأول'); return; }
    if (!es.length) { toast('ضيف صنف واحد على الأقل الأول'); return; }
    if (!String(p.opDate || '').trim()) { show('patient'); patientWarning('اكتب تاريخ العملية الأول'); return; }
    var bad = '';
    es.forEach(function (e) {
      if (bad) return;
      var it = (db.catalog || []).filter(function (c) { return c.id === e.itemId; })[0];
      var code = String((it && it.stateCode) || e.stateCode || '').trim();
      if (!code) bad = 'الصنف «' + (e.name || '') + '» مالوش كود نفقة دولة';
      else if (!(Number(e.qtyMilli) > 0)) bad = 'الصنف «' + (e.name || '') + '» كميته صفر';
      else if (!(Number(e.amount) > 0)) bad = 'الصنف «' + (e.name || '') + '» مبلغه صفر';
    });
    if (bad) { toast(bad + ' — ظبطه الأول ومفيش حاجة اترفعت'); return; }
    var items = es.map(function (e) {
      var it = (db.catalog || []).filter(function (c) { return c.id === e.itemId; })[0];
      return {
        code: String((it && it.stateCode) || e.stateCode || '').trim(),
        name: e.name || '',
        cat: e.cat || 'أدوية',
        qty: (Number(e.qtyMilli) || 0) / 1000,
        price: (Number(e.price) || 0) / 100,     // الموقع بيستقبل جنيهات، والتطبيق مخزّن بالقروش
        amount: (Number(e.amount) || 0) / 100
      };
    });
    var payload = { decree: String(p.decision || '').trim(), date: String(p.opDate || '').trim(), dept: p.dept || '', items: items };
    try {
      if (window.Enjaz && Enjaz.openPortalUpload) {
        draft.portal = null; save();
        Enjaz.openPortalUpload(JSON.stringify(payload));
        toast('بيفتح موقع المجالس ويبدأ الإدخال');
        return;
      }
    } catch (e) { }
    toast('المتصفح جوه التطبيق مش متاح في النسخة دي');
  };

  window.onPortalUpload = function (res) {
    var r = {};
    try { r = JSON.parse(String(res || '{}')) || {}; } catch (e) { return; }
    if (!r.decree) return;
    var rec = { ok: !!r.ok, added: Number(r.added) || 0, total: Number(r.total) || 0, error: String(r.error || ''), at: new Date().toISOString() };
    draft.portal = rec;
    var d = String(r.decree).trim();
    (db.statements || []).forEach(function (x) {
      if (x.type === 'state' && String(x.patient.decision || '').trim() === d) x.portal = rec;
    });
    save();
    if (tab === 'stateinv') reviewUI();
    toast(r.ok ? ('اتضاف ' + arDig(rec.added) + ' من ' + arDig(rec.total) + ' على الموقع') : ('الموقع وقف: ' + (rec.error || 'خطأ')));
  };

  window.openPortal = function () {
    var d = String(draft.patient.decision || '').trim();
    if (!d) { show('patient'); patientWarning('اكتب رقم القرار الأول'); return; }
    try {
      if (window.Enjaz && Enjaz.openPortal) { Enjaz.openPortal(d); return; }
    } catch (e) { }
    toast('المتصفح جوه التطبيق مش متاح في النسخة دي');
  };

  // ---------- departments settings
  function deptsUI() {
    var locked = !isOwnerNow();
    document.getElementById('deptsScreen').innerHTML =
      '<section class="card"><h2>الأقسام</h2><p class="sub">أقسام فاتورة نفقة الدولة، واللي بيتخزن منها على السيرفر.</p>' +
      (db.depts || []).map(function (d) {
        return '<div class="row"><div><b>' + q(d.name) + '</b><small>' + (d.statement === false ? 'رفع مباشر: رقم القرار والتاريخ والأصناف' : 'كشف حساب كامل') + '</small><small>' + (d.server ? 'نسخة على السيرفر كمان' : 'على الجهاز بس') + '</small></div>' +
          '<div style="display:flex;flex-direction:column;gap:6px;align-items:flex-start">' +
          '<label class="hid-toggle" style="margin:0"><input type="checkbox" role="switch"' + (d.statement !== false ? ' checked' : '') + (locked ? ' disabled' : '') + ' data-d="' + q(d.id) + '" onchange="stateToggleDeptStatement(this.dataset.d)"><span class="sw"></span><span>كشف كامل</span></label>' +
          '<label class="hid-toggle" style="margin:0"><input type="checkbox" role="switch"' + (d.server ? ' checked' : '') + (locked ? ' disabled' : '') + ' data-d="' + q(d.id) + '" onchange="stateToggleDept(this.dataset.d)"><span class="sw"></span><span>سيرفر</span></label>' +
          (locked ? '' : '<div class="dept-acts"><button class="alt" data-d="' + q(d.id) + '" onclick="stateEditDept(this.dataset.d)">تعديل</button><button class="danger" data-d="' + q(d.id) + '" onclick="stateDeleteDept(this.dataset.d)">حذف</button></div>') +
          '</div></div>';
      }).join('') +
      (locked ? '' : '<div class="actions"><button onclick="stateAddDept()">+ إضافة قسم</button></div>') +
      (locked
        ? '<p class="hint">الأقسام دي للعرض بس. الإضافة والتعديل والحذف وتشغيل المفاتيح على حساب المالك — سجّل دخول المالك من «فواتير السيرفر».</p>'
        : '<p class="hint">المفتاحين منفصلين ومش بدل بعض: «كشف كامل» يعني بيانات الكشف العادي + رقم القرار، و«سيرفر» يعني تترفع نسخة على السيرفر. العناية المركزة والقلبية شغالين بالاتنين مع بعض. الفواتير بتتحفظ على الجهاز في كل الأحوال، والقسم الجديد بيبدأ كشف كامل من غير سيرفر.</p>') +
      '</section>';
    bar();
  }
  // الأقسام بتتكتب من هنا بس — والقفل بيتحقق منه قبل أي كتابة، مش بمخفي الأزرار
  function deptWriteBlocked() {
    if (isOwnerNow()) return false;
    toast('تعديل الأقسام على حساب المالك بس — سجّل دخول المالك من «فواتير السيرفر»');
    try { deptsUI(); } catch (e) { }
    return true;
  }
  window.stateToggleDept = function (id) {
    if (deptWriteBlocked()) return;
    var d = (db.depts || []).filter(function (x) { return x.id === id; })[0];
    if (d) d.server = !d.server;
    save(); deptsUI();
  };
  window.stateToggleDeptStatement = function (id) {
    if (deptWriteBlocked()) return;
    var d = (db.depts || []).filter(function (x) { return x.id === id; })[0];
    if (d) d.statement = (d.statement === false);
    save(); deptsUI();
  };
  window.stateEditDept = function (id) { if (deptWriteBlocked()) return; deptDialog(id); };
  window.stateAddDept = function () { if (deptWriteBlocked()) return; deptDialog(null); };
  window.stateDeleteDept = function (id) {
    if (deptWriteBlocked()) return;
    var d = (db.depts || []).filter(function (x) { return x.id === id; })[0];
    if (!d) return;
    var m = document.getElementById('modal');
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true">' +
      '<h3>تحذف قسم «' + q(d.name) + '»؟</h3>' +
      '<div class="actions"><button id="dpDelYes" class="danger">حذف</button><button class="alt" id="dpDelNo">إلغاء</button></div>' +
      '</div>';
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('dpDelNo').onclick = close;
    document.getElementById('dpDelYes').onclick = function () {
      if (deptWriteBlocked()) { close(); return; }
      db.depts = (db.depts || []).filter(function (x) { return x.id !== id; });
      try { sortDepts(); } catch (e) { }
      save(); close(); deptsUI(); toast('اتحذف القسم');
    };
  };

  /** نافذة قسم جديد / تعديل قسم: الاسم + مربعين للنوع (كشف حساب / رفع مباشر). */
  function deptDialog(id) {
    var editing = id ? (db.depts || []).filter(function (x) { return x.id === id; })[0] : null;
    var m = document.getElementById('modal');
    var name = editing ? editing.name : '';
    var statement = editing ? editing.statement !== false : true;
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true">' +
      '<h3>' + (editing ? 'تعديل قسم' : 'قسم جديد') + '</h3>' +
      '<label for="dpName">اسم القسم</label>' +
      '<input id="dpName" maxlength="40" value="' + q(name) + '" autocomplete="off">' +
      '<p class="hint" style="margin:12px 0 4px">نوع الكشف — ده منفصل عن مفتاح «سيرفر» اللي في قائمة الأقسام</p>' +
      '<div class="kind-boxes">' +
      '<button type="button" id="dpK1" class="kind-box' + (statement ? ' on' : '') + '">كشف حساب</button>' +
      '<button type="button" id="dpK2" class="kind-box' + (statement ? '' : ' on') + '">رفع مباشر</button>' +
      '</div>' +
      '<div class="actions"><button id="dpSave">حفظ</button><button class="alt" id="dpCancel">إلغاء</button></div>' +
      '</div>';
    var k1 = document.getElementById('dpK1'), k2 = document.getElementById('dpK2');
    k1.onclick = function () { statement = true; k1.classList.add('on'); k2.classList.remove('on'); };
    k2.onclick = function () { statement = false; k2.classList.add('on'); k1.classList.remove('on'); };
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('dpCancel').onclick = close;
    document.getElementById('dpSave').onclick = function () {
      if (deptWriteBlocked()) { close(); return; }
      var nm = String(document.getElementById('dpName').value || '').trim();
      if (!nm) { toast('اكتب اسم القسم'); return; }
      var dup = (db.depts || []).filter(function (d) { return d.name === nm && (!editing || d.id !== editing.id); });
      if (dup.length) { toast('القسم موجود بالفعل'); return; }
      if (editing) { editing.name = nm; editing.statement = statement; }
      else { db.depts.push({ id: 'd' + Date.now().toString(36), name: nm, server: false, statement: statement }); }
      try { sortDepts(); } catch (e) { }
      save(); close(); deptsUI(); toast(editing ? 'اتعدّل القسم' : 'اتضاف القسم');
    };
  }

  // ---------- printing: نفقة الدولة بيطبع نفس تقرير الكشف العادي بالظبط
  // (رقم القرار وتاريخ العملية للفاتورة والمراجعة والموقع بس — مش بيتطبعوا)

  // ---------- saved list: third section + labels
  window.__savedExtras = window.__savedExtras || [];
  window.__savedExtras.push(function () {
    var rows = [].slice.call(document.querySelectorAll('#savedScreen .row'));
    if (!rows.length) return;
    var host = rows[0].parentNode;
    var mine = [];
    rows.forEach(function (r) {
      var id = r.getAttribute('data-sprow');
      var x = id ? db.statements.filter(function (s) { return s.id === id; })[0] : null;
      var isStateRow = !!(x && (window.enjazIsStateInv ? window.enjazIsStateInv(x) : x.type === 'state'));
      if (isStateRow) {
        var small = r.querySelector('small');
        if (small) small.textContent = 'نفقة الدولة · قرار ' + (x.patient.decision || '—') + ' · ' + (x.patient.dept || '—');
        // نفس معلومات شاشة المراجعة: التاريخ والأصناف والإجمالي
        var total = (x.entries || []).reduce(function (s2, e) { return s2 + (Number(e.amount) || 0); }, 0);
        var info = 'تاريخ العملية: ' + (x.patient.opDate ? arDig(x.patient.opDate.split('-').reverse().join('/')) : '—') +
          ' · الأصناف: ' + arDig((x.entries || []).length) +
          ' · الإجمالي: ' + money(total) + ' ج.م';
        var extra = r.querySelector('.st-rowinfo');
        if (!extra) {
          extra = document.createElement('small');
          extra.className = 'st-rowinfo';
          if (small && small.parentNode) small.parentNode.insertBefore(extra, small.nextSibling);
          else { var cell = r.querySelector('div'); if (cell) cell.appendChild(extra); }
        }
        if (extra.parentNode) extra.textContent = info;
        var b = r.querySelector('b');
        if (b) b.textContent = String(x.patient.name || '').trim() || ('فاتورة قرار ' + (x.patient.decision || 'بدون رقم'));
        // أيقونة حالة الرفع على السيرفر + زرار رفع لو لسه مترفعتش
        var up = null;
        try { up = window.enjazUploadState ? enjazUploadState(x) : null; } catch (eU) { up = null; }
        if (up && b && !r.querySelector('.srv-ico')) b.insertAdjacentHTML('beforebegin', window.enjazUploadIcon(x));
        var btns = r.querySelector('.sp-rowbtns');
        if (up && btns && up.k !== 'ok' && up.k !== 'na' && !btns.querySelector('[data-uploadone]')) {
          btns.insertAdjacentHTML('afterbegin', '<button class="alt" data-uploadone="1" onclick="stateUploadOne(\'' + q(x.id) + '\')">' +
            (up.k === 'fail' ? 'إعادة الرفع' : 'ارفع على السيرفر') + '</button>');
        }
        if (x.portal && x.portal.ok) {
          var sEl = r.querySelector('small');
          if (sEl) sEl.textContent = sEl.textContent + ' · مرفوعة ' + arDig(x.portal.added) + '/' + arDig(x.portal.total);
        } else if (x.portal && !x.portal.ok) {
          var sE2 = r.querySelector('small');
          if (sE2) sE2.textContent = sE2.textContent + ' · الرفع وقف';
        }
        // فاتورة «رفع مباشر» مالها طبع خالص: نشيل طباعة و PDF ونسيب فتح ونسخ وحذف
        if (!statementDept(x.patient.dept)) {
          [].slice.call(r.querySelectorAll('button')).forEach(function (btn) {
            var oc = btn.getAttribute('onclick') || '';
            if (oc.indexOf('outputSavedStatement') >= 0 || oc.indexOf('spPrintOne') >= 0) btn.remove();
          });
        }
        mine.push(r);
      }
    });
    if (!mine.length || document.querySelector('#savedScreen .st-sec')) return;
    var h = document.createElement('h3');
    h.className = 'st-sec';
    h.textContent = 'فواتير نفقة الدولة (' + arDig(mine.length) + ')';
    // مكان المجموعة: آخر الشاشة، بعد «كشوف غير القادرين»
    var after = null;
    var heads = document.querySelectorAll('#savedScreen .ngq-sec');
    if (heads.length >= 2) {
      after = heads[1];
      var nx = after.nextElementSibling;
      while (nx && (nx.classList.contains('row') || nx.classList.contains('empty'))) { after = nx; nx = after.nextElementSibling; }
    }
    if (!after) after = rows[rows.length - 1];
    after.parentNode.insertBefore(h, after.nextSibling);
    var anchor = h;
    mine.forEach(function (r) { anchor.after(r); anchor = r; });
    // عناوين المجموعات التانية متحسبش الفواتير
    var hs = document.querySelectorAll('#savedScreen .ngq-sec');
    if (hs.length >= 2) {
      var nNormal = 0, nNgq = 0;
      [].slice.call(document.querySelectorAll('#savedScreen .row')).forEach(function (r) {
        var id = r.getAttribute('data-sprow');
        var x = id ? db.statements.filter(function (s) { return s.id === id; })[0] : null;
        if (!x || (window.enjazIsStateInv ? window.enjazIsStateInv(x) : x.type === 'state')) return;
        if (x.type === 'ngq') nNgq++; else nNormal++;
      });
      hs[0].textContent = 'كشوف حساب عادية (' + arDig(nNormal) + ')';
      hs[1].textContent = 'كشوف غير القادرين (' + arDig(nNgq) + ')';
    }
  });

  // ---------- menu link
  var _renderNav = renderNav;
  renderNav = function () {
    _renderNav();
    try { serverInvNav(); } catch (e) { }
    var sl = document.getElementById('sideLinks');
    if (sl && !document.getElementById('deptsLink')) {
      sl.insertAdjacentHTML('afterbegin', '<button class="alt" id="deptsLink" onclick="$(\'sideMenu\').hidden=true;show(\'depts\')">🏷 الأقسام</button>');
    }
  };

  // ---------- screens
  function ensure(id, label, icon, render) {
    if (!document.getElementById(id + 'Screen')) {
      document.querySelector('main.wrap').insertAdjacentHTML('beforeend', '<div id="' + id + 'Screen" class="screen" hidden></div>');
      registerScreen({ id: id, label: label, icon: icon, menu: true, render: render });
    }
  }
  var _show = show;
  window.show = show = function (t, o) {
    if (t === 'depts') { ensure('depts', 'الأقسام', 'catalog', deptsUI); _show(t, o); deptsUI(); return; }
    if (t === 'stateinv') { ensure('stateinv', 'مراجعة الفاتورة', 'report', reviewUI); _show(t, o); reviewUI(); return; }
    if (t === 'serverinv') { ensure('serverinv', 'فواتير السيرفر', 'saved', serverInvUI); _show(t, o); serverInvUI(); return; }
    _show(t, o);
  };

  // ---------- خطوة واحدة لقدام: مراجعة الفاتورة بعد الأصناف بس
  /** تعديل كود نفقة الدولة من شاشة المراجعة: بيتحفظ على سطر الفاتورة وعلى الصنف نفسه. */
  window.closeModal = function () { var m = document.getElementById('modal'); if (m) { m.hidden = true; m.innerHTML = ''; } };

  // ---------- استدعاء فاتورة من السيرفر وملء الشاشة بيها
  window.serverPick = function () {
    var rows = (db.serverInvoices || []).slice().sort(function (a, b) { return Number(b.savedAt || 0) - Number(a.savedAt || 0); });
    var m = document.getElementById('modal');
    if (!m) return;
    var body;
    if (!rows.length) {
      body = '<div class="empty">مفيش فواتير على السيرفر لسه — افتح «فواتير السيرفر» وحدّث الأول.</div>';
    } else {
      body = srvSearchBox('srvPickDlg', 'srvPickQ', 'ابحث برقم القرار — 14735 أو 2026/14') + rows.map(function (x, i) {
        return '<div class="row" data-dec="' + q(onlyDigits(x.decree)) + '" style="gap:8px"><div><b>' + (window.enjazIcon ? enjazIcon('ok', 'موجودة على السيرفر') : '') + 'قرار ' + arDig(x.decree || '—') + '</b><small>' + q(x.department || '') + ' · ' + q(x.opDate || '') + ' · ' + arDig(x.itemCount || 0) + ' صنف · ' + money(x.total) + ' ج.م</small></div>' +
          '<div><button class="alt" style="font-size:12px;padding:8px 10px" onclick="serverPickDo(' + i + ')">استدعاء</button></div></div>';
      }).join('');
    }
    m.hidden = false;
    m.innerHTML = '<div class="dialog" id="srvPickDlg"><h3>استدعاء فاتورة من السيرفر</h3><p class="sub">اختار الفاتورة اللي عايز ترفعها على الموقع.</p>' + body +
      '<div class="actions"><button class="alt" onclick="closeModal()">إلغاء</button><button class="alt" onclick="serverInvRefresh();closeModal();toast(\'بيحدّث من السيرفر — افتح الشاشة تاني بعد ثانية\')">تحديث القائمة</button></div></div>';
    var qi = document.getElementById('srvPickQ');
    if (qi && qi.value) serverFilterQ(qi);
  };

  async function applyServerInvoice(x) {
    if (!x) return false;
    if ((draft.entries || []).length && !(await ask('الشاشة فيها أصناف بالفعل. استبدالها بأصناف الفاتورة المستدعاة؟'))) return false;
    var done = (db.statements || []).filter(function (st) { return String((st.patient || {}).decision || '') === String(x.decree || '') && st.portal && st.portal.ok; });
    if (done.length && !(await ask('الفاتورة دي (قرار ' + x.decree + ') اترفعت على الموقع من الجهاز ده قبل كده. تحب تستدعيها تاني؟'))) return false;
    var es = (x.items || []).map(function (e) {
      var code = String(e.code || '').trim();
      var it = (db.catalog || []).filter(function (c) { return String(c.stateCode || '') === code; })[0];
      if (!it && code) it = (db.catalog || []).filter(function (c) { return String(c.name || '') === String(e.name || ''); })[0];
      var qty = Number(e.qty) || 0;
      return {
        id: uid(),
        itemId: it ? it.id : ('srv-' + (code || Math.random().toString(36).slice(2))),
        stateCode: code,
        name: e.name || (it && it.name) || '',
        nameEdited: true,
        cat: (it && it.cat) || e.cat || 'أدوية',
        price: Math.round(Number(e.price) || 0),
        unit: e.unit || (it ? unitName(it) : ''),
        qtyMilli: Math.round(qty * 1000),
        amount: Math.round(Number(e.amount) || 0),
        date: x.opDate || today(),
        note: ''
      };
    });
    draft.patient.decision = String(x.decree || '');
    draft.patient.opDate = String(x.opDate || '');
    if (x.department) draft.patient.dept = String(x.department);
    draft.type = 'state'; db.lastType = 'state';
    draft.entries = es;
    draft.pulledFrom = { decree: x.decree || '', department: x.department || '', opDate: x.opDate || '', itemCount: Number(x.itemCount || es.length), total: Number(x.total || 0), at: new Date().toISOString() };
    persist();
    return true;
  }

  function serverRow(id) {
    return (db.serverInvoices || []).filter(function (y) { return String(y.id) === String(id); })[0];
  }

  window.serverRowRecall = async function (id) {
    var x = serverRow(id);
    if (!x) { toast('السجل مش موجود'); return; }
    if (!(await applyServerInvoice(x))) return;
    closeModal();
    show('stateinv');
    toast('اتستدعت فاتورة قرار ' + arDig(x.decree || '') + ' — ' + arDig((x.items || []).length) + ' صنف');
  };

  window.serverRowUpload = async function (id) {
    var x = serverRow(id);
    if (!x) { toast('السجل مش موجود'); return; }
    if (!(await applyServerInvoice(x))) return;
    closeModal();
    if (!(await ask('ترفع فاتورة قرار ' + (x.decree || '') + ' — ' + arDig((x.items || []).length) + ' صنف — على موقع المجالس دلوقتي؟'))) { show('stateinv'); return; }
    show('stateinv');
    portalUpload();
  };

  window.serverPickDo = async function (i) {
    var rows = (db.serverInvoices || []).slice().sort(function (a, b) { return Number(b.savedAt || 0) - Number(a.savedAt || 0); });
    var x = rows[i];
    if (!x) return;
    if (!(await applyServerInvoice(x))) return;
    closeModal();
    show('stateinv');
    toast('اتستدعت فاتورة قرار ' + arDig(x.decree || '') + ' — ' + arDig((x.items || []).length) + ' صنف');
  };

  // ---------- فواتير السيرفر: قراءة فقط، قايمة محفوظة، تحديث لما الشاشة تفتح
  function serverInvNav() {
    var sl = document.getElementById('sideLinks');
    if (!sl || document.getElementById('serverInvLink')) return;
    var b = document.createElement('button');
    b.className = 'alt';
    b.id = 'serverInvLink';
    b.textContent = '☁ فواتير السيرفر';
    b.onclick = function () { var m = document.getElementById('sideMenu'); if (m) m.hidden = true; show('serverinv'); };
    sl.insertBefore(b, sl.firstChild);
  }

  // ---------- بحث برقم القرار: بيقبل جزئي، وبالأرقام بس عشان يشتغل على
  // الشكلين «202641643775» و«2026/14735» (وبيقبل الأرقام العربية كمان)
  var serverQ = {};
  function onlyDigits(v) {
    var t = String(v == null ? '' : v), out = '';
    for (var i = 0; i < t.length; i++) {
      var c = t.charCodeAt(i);
      if (c >= 48 && c <= 57) out += t.charAt(i);
      else if (c >= 1632 && c <= 1641) out += String.fromCharCode(c - 1632 + 48);
      else if (c >= 1776 && c <= 1785) out += String.fromCharCode(c - 1776 + 48);
    }
    return out;
  }
  window.serverFilterQ = function (inp) {
    if (!inp) return 0;
    var sid = inp.getAttribute('data-scope') || '';
    serverQ[sid] = inp.value;
    var scope = document.getElementById(sid);
    if (!scope) return 0;
    var qd = onlyDigits(inp.value);
    var rows = scope.querySelectorAll('[data-dec]');
    var shown = 0;
    for (var i = 0; i < rows.length; i++) {
      var hit = !qd || String(rows[i].getAttribute('data-dec') || '').indexOf(qd) >= 0;
      rows[i].style.display = hit ? '' : 'none';
      if (hit) shown++;
    }
    var none = scope.querySelector('[data-srvempty]');
    if (none) none.hidden = !(rows.length && !shown);
    return shown;
  };
  window.serverClearQ = function (sid, inputId) {
    var inp = document.getElementById(inputId);
    if (inp) { inp.value = ''; serverFilterQ(inp); } else { serverQ[sid] = ''; }
  };
  function srvSearchBox(sid, inputId, ph) {
    return '<div class="srv-q"><input id="' + inputId + '" type="search" data-scope="' + sid + '" placeholder="' + q(ph) + '" value="' + q(serverQ[sid] || '') + '" oninput="serverFilterQ(this)" autocomplete="off">' +
      '<button class="alt" type="button" onclick="serverClearQ(\'' + sid + '\',\'' + inputId + '\')">مسح</button></div>' +
      '<div class="empty" data-srvempty hidden>مفيش فاتورة بالرقم ده</div>';
  }

  function serverInvUI() {
    var host = document.getElementById('serverinvScreen');
    if (!host) return;
    try { serverInvRender(host); } catch (e) {
      host.innerHTML = '<section class="card"><h2>فواتير السيرفر</h2><div class="notice">حصل خطأ في عرض الفواتير: ' +
        q(String(e && e.message ? e.message : e)) + '</div><div class="actions"><button class="alt" onclick="serverInvRefresh()">تحديث</button></div></section>';
    }
  }

  function isOwnerNow() {
    try { return !!(window.Android && Android.ownerStatus && JSON.parse(Android.ownerStatus() || '{}').owner); }
    catch (e) { return false; }
  }
  window.enjazIsOwner = isOwnerNow;

  function serverRowHtml(x) {
    var its = (x.items || []).map(function (e) {
      return '<div class="st-row"><span>' + q(e.name) + (e.code ? ' <small style="color:var(--muted)">كود ' + q(e.code) + '</small>' : '') +
        ' <small style="color:var(--muted)">× ' + arDig(e.qty) + ' ' + q(e.unit || '') + ' — سعر ' + money(e.price) + '</small></span><b>' + money(e.amount) + '</b></div>';
    }).join('');
    return '<div class="row" data-dec="' + q(onlyDigits(x.decree)) + '" style="flex-direction:column;align-items:stretch;gap:6px">' +
      '<div style="display:flex;justify-content:space-between;gap:8px;align-items:center">' +
      '<div><b>' + (window.enjazIcon ? enjazIcon('ok', 'موجودة على السيرفر — قراءة فقط') : '') + 'قرار ' + arDig(x.decree || '—') + '</b><small>' + q(x.department || '') + ' · ' + q(x.opDate || '') + ' · ' + arDig(x.itemCount || 0) + ' صنف</small></div>' +
      '<div style="text-align:left"><b>' + money(x.total) + ' ج.م</b><small>' + (x.savedAt ? arDig(new Date(Number(x.savedAt)).toLocaleDateString('ar-EG')) : '') + '</small></div>' +
      '</div>' +
      '<div style="display:flex;gap:6px;flex-wrap:wrap">' +
      '<button class="alt" style="font-size:12px;padding:8px;flex:1" onclick="serverToggleDetails(\'' + q(x.id || '') + '\',this)">التفاصيل</button>' +
      '<button class="alt" style="font-size:12px;padding:8px;flex:1" onclick="serverRowRecall(\'' + q(x.id || '') + '\')">استدعاء</button>' +
      '<button style="font-size:12px;padding:8px;flex:1" onclick="serverRowUpload(\'' + q(x.id || '') + '\')">ارفع على الموقع</button>' +
      (isOwnerNow() ? '<button class="danger" style="font-size:12px;padding:8px;flex:1" onclick="serverRowDelete(\'' + q(x.id || '') + '\')">حذف</button>' : '') +
      '</div>' +
      '<div' + (serverOpen[String(x.id || '')] ? '' : ' hidden') + ' style="border-top:1px solid var(--line);padding-top:6px">' +
      (x.patient ? '<div class="st-row"><span class="l">المريض</span><b>' + q(x.patient) + '</b></div>' : '') +
      (its || '<div class="empty">مفيش أصناف في السجل ده</div>') +
      '<div class="st-tot"><span>الإجمالي</span><span>' + money(x.total) + ' ج.م</span></div>' +
      '</div></div>';
  }

  function serverInvRender(host) {
    if (!isOwnerNow()) { guestInvRender(host); return; }
    var rows = db.serverInvoices || [];
    var at = Number(db.serverInvoicesAt || 0);
    var err = db.serverInvoicesErr || '';
    var head = '<section class="card"><h2>فواتير السيرفر</h2><p class="sub">الفواتير المرفوعة على السيرفر — قراءة فقط.</p>';
    if (at) {
      var d = new Date(at);
      head += '<p class="hint">آخر قراءة: ' + arDig(d.toLocaleDateString('ar-EG')) + ' ' + arDig(d.toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' })) + '</p>';
    }
    if (err) head += '<div class="notice">مش قادر أوصل للسيرفر دلوقتي' + (rows.length ? ' — دي آخر فواتير اتقرت' : '') + '. ' + q(err) + '</div>';
    if (!rows.length) {
      host.innerHTML = head + '<div class="empty">' + (err ? 'مفيش فواتير محفوظة من قراءة سابقة' : 'مفيش فواتير على السيرفر لسه') + '</div>' +
        '<div class="actions"><button class="alt" onclick="serverInvRefresh()">تحديث</button></div></section>';
      serverInvLoad();
      return;
    }
    var list = rows.slice().sort(function (a, b) { return Number(b.savedAt || 0) - Number(a.savedAt || 0); }).map(serverRowHtml).join('');
    host.innerHTML = head + srvSearchBox('serverinvScreen', 'srvQ', 'ابحث برقم القرار — 14735 أو 2026/14') + list +
      '<div class="actions"><button class="alt" onclick="serverInvRefresh()">تحديث من السيرفر</button>' +
      '<button class="alt" onclick="ownerLoginDlg()">حساب المالك</button></div></section>';
    var qi = document.getElementById('srvQ');
    if (qi && qi.value) serverFilterQ(qi);
    // مرة واحدة: فهرس أرقام القرار للفواتير القديمة
    if (!db.decreeSynced && window.Android && Android.syncDecreeIndex) {
      try { Android.syncDecreeIndex(); } catch (eS) { }
    }
    serverInvLoad();
  }

  window.serverRowDelete = function (id) {
    if (!isOwnerNow()) { toast('الحذف من السيرفر على حساب المالك بس'); return; }
    var x = (db.serverInvoices || []).filter(function (r) { return String(r.id) === String(id); })[0];
    if (!x) { toast('مش لاقي الفاتورة دي'); return; }
    var m = document.getElementById('modal');
    if (!m) return;
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true"><h3>تحذف الفاتورة من السيرفر؟</h3>' +
      '<p class="sub">قرار <b>' + arDig(x.decree || '—') + '</b> · ' + arDig((x.items || []).length) + ' صنف · ' + money(x.total) + ' ج.م' + (x.department ? ' · ' + q(x.department) : '') + '</p>' +
      '<p class="hint">هتتشال من السيرفر خالص مع فهرس رقم القرار. النسخة اللي على الجهاز مش هتتأثر.</p>' +
      '<div class="actions"><button class="danger" id="srvDelYes">حذف من السيرفر</button><button class="alt" id="srvDelNo">إلغاء</button></div></div>';
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('srvDelNo').onclick = close;
    document.getElementById('srvDelYes').onclick = function () {
      if (!window.Android || !Android.deleteInvoice) { toast('الحذف متاح في نسخة أندرويد بس'); return; }
      var btn = document.getElementById('srvDelYes');
      if (btn) { btn.disabled = true; btn.textContent = 'بيحذف…'; }
      try { Android.deleteInvoice(String(x.id || ''), onlyDigits(x.decree)); }
      catch (e) { toast('الحذف مش متاح دلوقتي'); if (btn) { btn.disabled = false; btn.textContent = 'حذف من السيرفر'; } }
    };
  };

  window.onInvoiceDelete = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    var m = document.getElementById('modal');
    if (m && m.querySelector('#srvDelYes')) { m.hidden = true; m.innerHTML = ''; }
    if (!r.ok) { toast('الحذف فشل: ' + String(r.error || 'خطأ') + ' — الفاتورة لسه على السيرفر'); return; }
    db.serverInvoices = (db.serverInvoices || []).filter(function (x) { return String(x.id) !== String(r.id || ''); });
    // لو فيه نسخة محفوظة على الجهاز بنفس رقم القرار، تتعلّم إنها مش على السيرفر
    try {
      var dec = String(r.decree || '');
      (db.statements || []).forEach(function (st) {
        if (st.type !== 'state') return;
        if (onlyDigits((st.patient || {}).decision) !== dec) return;
        st.uploaded = false;
        delete st.uploadedAt;
        st.deletedFromServer = true;
      });
      persist();
    } catch (e) { }
    toast('اتحذفت من السيرفر');
    if (tab === 'serverinv') serverInvUI();
    try { if (tab === 'saved') savedUI(); } catch (e) { }
  };

  // ---------- غير المالك: استدعاء فاتورة واحدة برقم القرار بالظبط، مفيش قايمة
  function guestInvRender(host) {
    var item = (db.serverInvoices || [])[0] || null;
    var err = db.serverInvoicesErr || '';
    host.innerHTML = '<section class="card"><h2>فواتير السيرفر</h2>' +
      '<p class="sub">القايمة بتظهر على حساب المالك بس. اللي معاه رقم القرار بيستدعي فاتورته لوحدها بالرقم بالكامل.</p>' +
      '<div class="srv-q"><input id="guestDecree" type="search" inputmode="numeric" placeholder="رقم القرار بالكامل — مثال 202641643775" value="' + q(db.guestDecree || '') + '" oninput="db.guestDecree=this.value;persist()" autocomplete="off">' +
      '<button type="button" onclick="guestLookup()">استدعاء</button></div>' +
      (err ? '<div class="notice">' + q(err) + '</div>' : '') +
      (item ? serverRowHtml(item) : '<div class="empty">' + (db.guestLookupDone ? 'مفيش فاتورة بالرقم ده' : 'لسه مفيش فاتورة مستدعاة') + '</div>') +
      '<div class="actions"><button class="alt" onclick="guestLookup()">استدعاء بالرقم</button>' +
      '<button class="alt" onclick="ownerLoginDlg()">دخول حساب المالك</button></div></section>';
  }

  window.guestLookup = function () {
    var el = document.getElementById('guestDecree');
    var v = String((el && el.value) || db.guestDecree || '').trim();
    db.guestDecree = v;
    try { persist(); } catch (e) { }
    if (!onlyDigits(v)) { toast('اكتب رقم القرار بالأرقام'); return; }
    if (!window.Android || !Android.lookupInvoice) { toast('الاستدعاء من السيرفر متاح في نسخة أندرويد بس'); return; }
    db.serverInvoicesErr = '';
    db.guestLookupDone = false;
    toast('بيدور على الفاتورة…');
    try { Android.lookupInvoice(v); } catch (e) { toast('الاستدعاء مش متاح دلوقتي'); }
  };

  window.onInvoiceLookup = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    db.guestLookupDone = true;
    if (r.ok && r.item) {
      db.serverInvoices = [r.item];
      db.serverInvoicesAt = Date.now();
      db.serverInvoicesErr = '';
      toast('الفاتورة اتستدعت — ' + arDig((r.item.items || []).length) + ' صنف');
    } else {
      db.serverInvoices = [];
      db.serverInvoicesErr = (r.error === 'notfound') ? '' : String(r.error || 'مش قادر أوصل للسيرفر');
      if (r.error === 'notfound') toast('مفيش فاتورة بالرقم ده');
    }
    try { persist(); } catch (e) { }
    if (tab === 'serverinv') serverInvUI();
  };

  window.onDecreeSync = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    db.decreeSynced = !!r.ok;
    try { persist(); } catch (e) { }
  };

  window.ownerLoginDlg = function () {
    var m = document.getElementById('modal');
    if (!m) return;
    var email = 'hightecegy@gmail.com';
    try {
      var st = JSON.parse((Android.ownerStatus && Android.ownerStatus()) || '{}');
      if (st && st.email) email = st.email;
    } catch (e) { }
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true"><h3>دخول حساب المالك</h3>' +
      '<p class="sub">بإيميل وكلمة سر حساب السيرفر. الدخول مرة واحدة ويفضل محفوظ على الجهاز.</p>' +
      '<label for="ownMail">الإيميل</label><input id="ownMail" type="email" value="' + q(email) + '" autocomplete="username">' +
      '<label for="ownPass" style="margin-top:10px">كلمة السر</label><input id="ownPass" type="password" autocomplete="current-password">' +
      '<div class="actions"><button id="ownGo">دخول</button><button class="alt" id="ownCancel">إلغاء</button></div></div>';
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('ownCancel').onclick = close;
    document.getElementById('ownGo').onclick = function () {
      var e2 = String(document.getElementById('ownMail').value || '').trim();
      var p2 = String(document.getElementById('ownPass').value || '');
      if (!e2 || !p2) { toast('اكتب الإيميل وكلمة السر'); return; }
      if (!window.Android || !Android.ownerSignIn) { toast('الدخول متاح في نسخة أندرويد بس'); return; }
      toast('بيدخل…');
      try { Android.ownerSignIn(e2, p2); } catch (e) { toast('الدخول مش متاح دلوقتي'); }
    };
  };

  window.onOwnerSignIn = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    if (!r.ok) { toast('مش عارف أدخل: ' + String(r.error || 'خطأ')); return; }
    var m = document.getElementById('modal');
    if (m) { m.hidden = true; m.innerHTML = ''; }
    db.serverInvoicesErr = '';
    db.decreeSynced = false;
    toast('دخلت بحساب المالك');
    serverInvRefresh();
  };

  var serverOpen = {};
  window.serverToggleDetails = function (id, btn) {
    try {
      var box = btn && btn.nextElementSibling;
      if (!box) { toast('مش لاقي تفاصيل السجل ده'); return; }
      var willOpen = box.hidden;
      box.hidden = !willOpen;
      serverOpen[String(id)] = willOpen;
      if (willOpen && !box.querySelector('.st-row') && !box.querySelector('.empty')) {
        box.innerHTML = '<div class="empty">مفيش أصناف في السجل ده</div>';
      }
    } catch (e) {
      toast('التفاصيل مش ظاهرة: ' + (e && e.message ? e.message : e));
    }
  };

  var serverInvAsked = false;
  function serverInvLoad() {
    if (serverInvAsked) return;
    if (!window.Android || !Android.listInvoices) {
      db.serverInvoicesErr = 'القراءة من السيرفر متاحة في نسخة أندرويد بس';
      return;
    }
    serverInvAsked = true;
    try { Android.listInvoices(); } catch (e) { serverInvAsked = false; }
  }

  window.serverInvRefresh = function () {
    serverInvAsked = false;
    db.serverInvoicesErr = '';
    serverInvUI();
  };

  window.onInvoiceList = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    if (r.ok) {
      db.serverInvoices = Array.isArray(r.items) ? r.items : [];
      db.serverInvoicesAt = Number(r.at || Date.now());
      db.serverInvoicesErr = '';
    } else {
      db.serverInvoicesErr = String(r.error || 'فشل الاتصال');
    }
    try { persist(); } catch (e) { }
    if (tab === 'serverinv') serverInvUI();
  };

  window.stateCodeEdit = function (entryId) {
    var e = (draft.entries || []).filter(function (x) { return String(x.id) === String(entryId); })[0];
    if (!e) return;
    var it = (db.catalog || []).filter(function (c) { return c.id === e.itemId; })[0];
    var cur = String((it && it.stateCode) || e.stateCode || '');
    var m = document.getElementById('modal');
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true">' +
      '<h3>كود نفقة الدولة</h3>' +
      '<p class="hint" style="margin:0 0 8px">' + q(e.name || '') + '</p>' +
      '<input id="stCodeInput" maxlength="30" autocomplete="off" dir="ltr" value="' + q(cur) + '">' +
      '<p class="hint" style="margin:6px 0 0">الكود بيتحفظ على الصنف في قاعدة الأصناف كمان، مش على الفاتورة بس.</p>' +
      '<div class="actions"><button id="stCodeSave">حفظ</button><button class="alt" id="stCodeCancel">إلغاء</button></div>' +
      '</div>';
    var close = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('stCodeCancel').onclick = close;
    var inp = document.getElementById('stCodeInput');
    try { inp.focus(); } catch (x) { }
    document.getElementById('stCodeSave').onclick = function () {
      var v = String(inp.value || '').trim().slice(0, 30);
      e.stateCode = v;
      if (it) { if (v) it.stateCode = v; else delete it.stateCode; }
      save(); close(); reviewUI();
      toast(v ? 'اتحفظ الكود على الصنف' : 'اتشال الكود');
    };
  };

  window.stateDeptPicker = function () {
    var m = document.getElementById('modal');
    m.hidden = false;
    m.innerHTML = '<div class="dialog" role="dialog" aria-modal="true"><h3>القسم</h3>' +
      (db.depts || []).map(function (d) {
        var on = d.name === (draft.patient.dept || '');
        return '<button type="button" class="dept-tile" style="margin-bottom:8px;padding:12px;font-size:15px;' +
          (on ? 'background:var(--soft)' : '') + '" data-n="' + q(d.name) + '" onclick="statePickDeptFrom(this.dataset.n)">' +
          '<span>' + q(d.name) + '<small>' + (d.statement === false ? 'رفع مباشر' : 'كشف حساب') + '</small></span>' +
          '<span class="ar">' + (on ? '✓' : '‹') + '</span></button>';
      }).join('') +
      '<div class="actions"><button class="alt" id="dpPickClose">إلغاء</button></div></div>';
    var shut = function () { m.hidden = true; m.innerHTML = ''; };
    document.getElementById('dpPickClose').onclick = shut;
  };
  window.statePickDeptFrom = function (name) {
    draft.type = 'state'; db.lastType = 'state';
    draft.patient.dept = name; save();
    var m = document.getElementById('modal');
    if (m) { m.hidden = true; m.innerHTML = ''; }
    if (tab === 'stateinv') { reviewUI(); } else { show('patient'); patientUI(); }
  };

  window.stateReview = function () {
    if (!String(draft.patient.decision || '').trim()) { show('patient'); patientWarning('اكتب رقم القرار الأول'); return; }
    if (!(draft.entries || []).length) { toast('ضيف صنف واحد على الأقل الأول'); return; }
    snapshotCodes();
    show('stateinv');
  };

  // ---------- قسم «رفع مباشر» مالوش بيانات مريض، فمش بنطلب الاسم عند الحفظ
  var _validatePatient = validatePatient;
  validatePatient = function () {
    if (draft.type === 'state') {
      if (!String(draft.patient.decision || '').trim()) { show('patient'); patientWarning('اكتب رقم القرار الأول'); return false; }
      if (!statementDept(draft.patient.dept)) return true;
    }
    return _validatePatient();
  };

  // ---------- كود نفقة الدولة بيتحفظ نسخة منه مع الفاتورة نفسها
  // (تعديل الصنف بعد كده مش بيغيّر فاتورة محفوظة، وحذف الصنف مش بيضيّع الكود)
  function snapshotCodes() {
    (draft.entries || []).forEach(function (e) {
      var it = (db.catalog || []).filter(function (c) { return c.id === e.itemId; })[0];
      if (it) e.stateCode = it.stateCode || '';
    });
  }
  var _addEntry = addEntry;
  addEntry = function () {
    var r = _addEntry();
    if (draft.type === 'state') snapshotCodes();
    return r;
  };
  var _commitFeaturedQuantities = commitFeaturedQuantities;
  commitFeaturedQuantities = function () {
    var r = _commitFeaturedQuantities();
    if (r !== false && draft.type === 'state') snapshotCodes();
    return r;
  };
  var _saveStatement = saveStatement;
  saveStatement = function () {
    if (draft.type === 'state') snapshotCodes();
    return _saveStatement();
  };

  var _saveFeaturedQuantities = saveFeaturedQuantities;
  saveFeaturedQuantities = function () {
    _saveFeaturedQuantities();
    if (draft.type !== 'state') return;
    var e = document.getElementById('featuredError');
    if (e && !e.hidden) return;
    show('entries');
  };

  // ---------- زرار الرجوع في الموبايل: خطوة لورا في مسار الفاتورة، مش قفل التطبيق
  var _enjazBack = window.enjazBack;
  window.enjazBack = function () {
    var m = document.getElementById('modal');
    if (m && !m.hidden) return _enjazBack();
    var pd = document.getElementById('psDialog');
    if (pd && pd.parentNode) return _enjazBack();
    if (draft.type === 'state') {
      if (tab === 'stateinv') { show('entries'); return true; }
      if (tab === 'entries') { show('featured'); return true; }
      if (tab === 'featured') { show('patient'); return true; }
      if (tab === 'patient') {
        var typed = String(draft.patient.decision || '').trim() || String(draft.patient.opDate || '').trim() || (draft.entries || []).length;
        if (!typed) { stateType('normal'); return true; }
        var mm = document.getElementById('modal');
        mm.hidden = false;
        mm.innerHTML = '<div class="dialog" role="dialog" aria-modal="true">' +
          '<p>تسيب فاتورة نفقة الدولة وترجع للكشف العادي؟ اللي كتبته في الفاتورة هيتمسح.</p>' +
          '<div class="actions"><button id="stBkYes" class="danger">سيبها</button><button class="alt" id="stBkNo">إلغاء</button></div></div>';
        var shut = function () { mm.hidden = true; mm.innerHTML = ''; };
        document.getElementById('stBkNo').onclick = shut;
        document.getElementById('stBkYes').onclick = function () {
          shut();
          draft.entries = []; draft.patient.decision = ''; draft.patient.opDate = ''; draft.patient.dept = '';
          try { persist(); } catch (e) { }
          stateType('normal');
        };
        return true;
      }
    }
    return _enjazBack();
  };

  // ---------- المسودة: نوع الكشف والقسم والأصناف بيفضلوا مع بعض في التلات أنواع
  function typeLabel(t) { return t === 'state' ? 'فاتورة نفقة الدولة' : (t === 'ngq' ? 'غير القادرين' : 'كشف حساب عادي'); }
  var _saveTemporary = saveTemporary;
  saveTemporary = function () {
    try { if (draft.type === 'state') snapshotCodes(); } catch (e) { }
    if (!draft.type) draft.type = 'normal';
    db.lastType = draft.type;
    return _saveTemporary();
  };
  // شريط صغير فوق بيانات الكشف بيقول المسودة نوعها إيه وفيه كام صنف وأي قسم
  var __restoredDraft = (typeof draftRestored !== 'undefined') && !!draftRestored;
  function draftStrip() {
    var host = document.getElementById('patientScreen');
    if (!host) return;
    var old = document.getElementById('draftStrip');
    var p = draft.patient || {};
    var items = (draft.entries || []).length;
    var work = items > 0 || String(p.name || '').trim() !== '' || String(p.decision || '').trim() !== '' ||
      String(p.nid || '').trim() !== '' || String(p.ticket || '').trim() !== '';
    if (!work) { if (old) old.remove(); return; }
    var txt = (__restoredDraft ? 'تمت استعادة المسودة — ' : '') + 'المسودة: ' + typeLabel(draft.type) +
      (draft.type === 'state' ? ' · ' + (p.dept || 'بدون قسم') : '') + ' · ' + items + ' صنف' +
      (draft.temporarySavedAt ? ' · محفوظة مؤقتًا' : '');
    if (!old) {
      old = document.createElement('div');
      old.id = 'draftStrip';
      old.className = 'notice';
      old.style.cssText = 'margin:0 0 8px;font-size:12.5px';
      host.insertBefore(old, host.firstChild);
    }
    if (old.textContent !== txt) old.textContent = txt;
    var rn = document.getElementById('restoredDraftNotice');
    if (rn) rn.textContent = 'تمت استعادة المسودة غير النهائية — ' + txt.replace('المسودة: ', '') +
      '. أكمل بياناتك وأصنافك ثم احفظ نهائيًا عند الانتهاء.';
  }
  var _patientUIEnd = patientUI;
  patientUI = function () { _patientUIEnd(); try { draftStrip(); } catch (e) { } };

  // ---------- boot
  if (typeof draft.patient.decision !== 'string') draft.patient.decision = '';
  if (typeof draft.patient.opDate !== 'string') draft.patient.opDate = '';
  if (typeof draft.patient.dept !== 'string') draft.patient.dept = '';
  setInterval(function () { try { bar(); } catch (e) { } try { draftStrip(); } catch (e) { } }, 150);
  bar();
})();
