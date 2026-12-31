/* إنجاز كير — أدوات المحفوظات: تحديد، حفظ/مشاركة/دمج/طباعة/حذف، بحث وفلتر، عدّاد وإجماليات، طباعة مباشرة */
(function () {
  'use strict';

  var sel = new Set();
  var view = 'main';
  var filter = { q: '', type: 'all', from: '', to: '' };
  var busy = false;

  function $(id) { return document.getElementById(id); }
  function st() { return db.statements || []; }
  function isArchived(x) { return x.archived === true; }
  function archivedCount() { return st().filter(isArchived).length; }
  // فاتورة نفقة الدولة: النوع الصريح، أو فاتورة قديمة اتحفظت ككشف حساب و عليها رقم قرار
  function isStateInv(x) {
    if (!x) return false;
    if (x.type === 'state') return true;
    if (x.type === 'ngq') return false;
    return String(((x.patient || {}).decision) || '').trim() !== '';
  }
  window.enjazIsStateInv = isStateInv;
  function typeLabel(x) {
    if (isStateInv(x)) return 'فاتورة نفقة الدولة';
    return x.type === 'ngq' ? 'غير القادرين' : 'كشف حساب';
  }
  function dayOf(x) {
    if (x.createdAt) return String(x.createdAt).slice(0, 10);
    var log = (db.creationLog || []).find(function (e) { return e.id === x.id; });
    return log ? log.day : '';
  }
  function totalOf(x) {
    return (x.entries || []).reduce(function (s, e) { return s + (Number(e.amount) || 0); }, 0);
  }
  function selectedStatements() {
    var out = [];
    st().forEach(function (x) { if (sel.has(x.id)) out.push(x); });
    return out;
  }
  function pruneSelection() {
    var ids = new Set(st().map(function (x) { return x.id; }));
    sel.forEach(function (id) { if (!ids.has(id)) sel.delete(id); });
  }

  // ---------- filtering ----------

  function visibleStatements() {
    var q = (filter.q || '').trim();
    var list = st().filter(function (x) {
      if (view === 'archive' ? !isArchived(x) : isArchived(x)) return false;
      if (filter.type === 'state') { if (!isStateInv(x)) return false; }
      else if (filter.type !== 'all' && (x.type || 'normal') !== filter.type) return false;
      var d = dayOf(x);
      if (filter.from && d && d < filter.from) return false;
      if (filter.to && d && d > filter.to) return false;
      if (filter.from && !d) return false;
      if (q) {
        var hay = (x.patient.name || '') + ' ' + (x.patient.ticket || '') + ' ' + (x.patient.doctor || '');
        if (hay.indexOf(q) === -1) return false;
      }
      return true;
    });
    return list.reverse();
  }

  function setFilter(key, value) {
    filter[key] = value;
    savedUI();
    var el = $('sp_' + key);
    if (el) { try { el.focus(); } catch (e) {} }
  }

  function clearFilter() {
    filter = { q: '', type: 'all', from: '', to: '' };
    savedUI();
  }

  // ---------- selection ----------

  function toggleSel(id, on) {
    if (on) sel.add(id); else sel.delete(id);
    renderBar();
  }
  function selectAllVisible() {
    visibleStatements().forEach(function (x) { sel.add(x.id); });
    savedUI();
  }
  function clearSel() {
    sel.clear();
    savedUI();
  }

  function renderBar() {
    var bar = $('spBar');
    if (!bar) return;
    var n = sel.size;
    var count = $('spCount');
    if (count) count.textContent = n;
    var barCount = $('spBarCount');
    if (barCount) barCount.textContent = n;
    var clearBtn = $('spClearSel');
    if (clearBtn) clearBtn.disabled = n === 0;
    bar.hidden = n === 0;
    var all = $('spSelAll');
    var vis = visibleStatements();
    if (all) all.textContent = (vis.length && vis.every(function (x) { return sel.has(x.id); })) ? 'إلغاء تحديد الكل' : 'تحديد الكل';
    document.querySelectorAll('[data-sprow]').forEach(function (row) {
      var id = row.getAttribute('data-sprow');
      row.classList.toggle('sp-on', sel.has(id));
      var box = row.querySelector('input[type=checkbox]');
      if (box) box.checked = sel.has(id);
    });
  }

  // ---------- rendering ----------

  savedUI = function () {
    pruneSelection();
    var list = visibleStatements();
    var total = st().length;
    var rows = list.map(function (x) {
      var on = sel.has(x.id);
      return '<div class="row sp-row' + (on ? ' sp-on' : '') + '" data-sprow="' + x.id + '">' +
        '<label class="sp-check"><input type="checkbox" ' + (on ? 'checked' : '') +
        ' onchange="spToggle(\'' + x.id + '\',this.checked)"><span></span></label>' +
        '<div class="sp-info"><b>' + esc(x.patient.name || 'بدون اسم') + '</b>' +
        '<small>' + typeLabel(x) + ' · تذكرة: ' + esc(x.patient.ticket || '—') + ' · ' + esc(x.patient.admit || 'بدون تاريخ') +
        ' · ' + money(totalOf(x)) + ' ج</small></div>' +
        '<div class="sp-rowbtns">' +
        '<button class="alt" onclick="spPrintOne(\'' + x.id + '\')">طباعة</button>' +
        '<button class="alt" onclick="outputSavedStatement(\'' + x.id + '\',true)">حفظ (PDF)</button>' +
        '<button class="alt" onclick="openStatement(\'' + x.id + '\')">فتح</button>' +
        '<button class="alt" onclick="copyStatement(\'' + x.id + '\')">نسخ</button>' +
        '<button class="danger" onclick="deleteStatement(\'' + x.id + '\')">حذف</button>' +
        '</div></div>';
    }).join('');

    $('savedScreen').innerHTML =
      '<section class="card">' +
      '<h2>' + (view === 'archive' ? 'الأرشيف' : 'الكشوف المحفوظة') + '</h2>' +
      '<p class="sub">' + (view === 'archive'
        ? 'كشوف الأرشيف كاملة — ترجّع أي كشف للقائمة.'
        : 'اختار الكشوف، وبعدين احفظ أو شارك أو اطبع.') + '</p>' +
      '<div class="sp-views">' +
      '<button class="' + (view === 'main' ? '' : 'alt') + '" onclick="spView(\'main\')">المحفوظات <b>' + (st().length - archivedCount()) + '</b></button>' +
      '<button class="' + (view === 'archive' ? '' : 'alt') + '" onclick="spView(\'archive\')">الأرشيف <b>' + archivedCount() + '</b></button>' +
      '</div>' +
      '<div class="actions"><button onclick="newStatement()">كشف جديد</button></div>' +
      '<div class="sp-selrow">' +
      '<button class="alt" onclick="spSelectAll()" id="spSelAll">تحديد الكل</button>' +
      '<button class="alt" onclick="spClearSel()" id="spClearSel"' + (sel.size ? '' : ' disabled') + '>إلغاء</button>' +
      '<span class="sp-counter">محدد: <b id="spCount">' + sel.size + '</b></span></div>' +
      '<div class="sp-typerow">' +
      '<label for="sp_type">النوع</label>' +
      '<select id="sp_type" onchange="spFilter(\'type\',this.value)">' +
      '<option value="all"' + (filter.type === 'all' ? ' selected' : '') + '>كل الأنواع</option>' +
      '<option value="normal"' + (filter.type === 'normal' ? ' selected' : '') + '>كشف حساب</option>' +
      '<option value="ngq"' + (filter.type === 'ngq' ? ' selected' : '') + '>غير القادرين</option>' +
      '<option value="state"' + (filter.type === 'state' ? ' selected' : '') + '>فاتورة نفقة الدولة</option>' +
      '</select></div>' +
      '<div id="spBar" class="sp-bar no-print"' + (sel.size ? '' : ' hidden') + '>' +
      '<div class="sp-bar-actions">' +
      '<button onclick="spSaveSelected()">حفظ PDF</button>' +
      '<button class="alt" onclick="spShareSelected()">مشاركة</button>' +
      '<button class="alt" onclick="spPrintSelected()">طباعة</button>' +
      (view === 'main' ? '<button class="alt" onclick="spMergeSelected()">دمج</button>' : '') +
      (view === 'archive'
        ? '<button class="alt" onclick="spUnarchiveSelected()">رجوع</button>'
        : '<button class="alt" onclick="spArchiveSelected()">أرشيف</button>') +
      '<button class="danger" onclick="spDeleteSelected()">حذف</button>' +
      '</div></div>' +
      (list.length ? rows : '<div class="empty">' + (total ? 'مفيش كشوف مطابقة للفلتر' : 'لا توجد كشوف محفوظة بعد') + '</div>') +
      '</section>' +
      '<section class="card"><h3>نسخة احتياطية</h3><p class="hint">الملف فيه بيانات مرضى — احفظه في مكان آمن.</p>' +
      '<div class="actions"><button class="alt" onclick="backup()">تصدير المحفوظات كلها (نسخة واحدة)</button></div>' +
      '<label style="margin-top:18px">استعادة نسخة (استبدال بيانات التطبيق)</label>' +
      '<input type="file" accept="application/json,.json" onchange="restore(this)"></section>';

    renderBar();
    (window.__savedExtras || []).forEach(function (f) { try { f(); } catch (e) { try { console.warn('saved-extra: ' + ((e && e.message) || e)); } catch (x) {} } });
  };

  // ---------- native bridge helpers ----------

  var seq = 0, waits = {};
  window.__pdfDone = function (id, path) { var w = waits[id]; if (w) { delete waits[id]; w.ok(path); } };
  window.__pdfFail = function (id, msg) { var w = waits[id]; if (w) { delete waits[id]; w.bad(new Error(msg || 'pdf')); } };
  window.__saveDone = function (id, shown) { var w = waits[id]; if (w) { delete waits[id]; w.ok(shown); } };
  window.__saveFail = function (id, msg) { var w = waits[id]; if (w) { delete waits[id]; w.bad(new Error(msg || 'save')); } };
  window.__printDone = function (id, tier) { var w = waits[id]; if (w) { delete waits[id]; w.ok(tier); } };
  window.__printFail = function (id, msg) { var w = waits[id]; if (w) { delete waits[id]; w.bad(new Error(msg || 'print')); } };

  function nextId() { seq += 1; return 'sp' + seq; }
  function call(method, args, timeoutMs) {
    return new Promise(function (resolve, reject) {
      if (!window.Enjaz || typeof Enjaz[method] !== 'function') { reject(new Error('no_bridge')); return; }
      var id = nextId();
      var timer = setTimeout(function () { delete waits[id]; reject(new Error('timeout')); }, timeoutMs || 60000);
      waits[id] = {
        ok: function (v) { clearTimeout(timer); resolve(v); },
        bad: function (e) { clearTimeout(timer); reject(e); }
      };
      try { Enjaz[method].apply(Enjaz, [id].concat(args)); }
      catch (e) { clearTimeout(timer); delete waits[id]; reject(e); }
    });
  }

  // ---------- batch report rendering ----------

  var _reportHTML = reportHTML;
  var batchList = null;
  function renderBatch(list, bandLimit) {
    var prev = savedReportSnapshot;
    var html = '';
    for (var i = 0; i < list.length; i++) {
      savedReportSnapshot = list[i];
      html += _reportHTML(bandLimit || 8);
    }
    savedReportSnapshot = prev;
    return html;
  }
  reportHTML = function (bandLimit) {
    if (batchList) return renderBatch(batchList, bandLimit);
    return _reportHTML(bandLimit);
  };

  function sleep(ms) { return new Promise(function (r) { setTimeout(r, ms); }); }
  function nextFrame() { return new Promise(function (r) { (window.requestAnimationFrame || setTimeout)(function () { r(); }); }); }

  function ensureReport() {
    var screen = $('reportScreen');
    if (!screen) { screen = document.createElement('div'); screen.id = 'reportScreen'; document.querySelector('main.wrap').appendChild(screen); }
    if (!$('preview')) { var pv = document.createElement('div'); pv.id = 'preview'; screen.appendChild(pv); }
    screen.hidden = false;
    return screen;
  }

  function renderStatements(list) {
    ensureReport();
    batchList = list;
    $('preview').innerHTML = renderBatch(list, 8);
    try { fitReportBands(); } catch (e) {}
  }

  /** Renders the given statements into the report page and turns that page into a PDF file. */
  async function ensureFonts() {
    try {
      if (!document.fonts || !document.fonts.load) return;
      var specs = ['16px ReportSerif', 'bold 16px ReportSerif', '16px ArabicPrint', 'bold 16px ArabicPrint'];
      await Promise.all(specs.map(function (sp) { return document.fonts.load(sp).catch(function () { return null; }); }));
      await document.fonts.ready;
    } catch (e) {}
  }

  async function pdfOf(list, name) {
    await ensureFonts();
    var screen = $('reportScreen');
    if (!screen || screen.hidden) { show('report'); }
    renderStatements(list);
    await nextFrame();
    await sleep(120);
    try {
      return await call('pdfFromPage', [name], 30000);
    } finally {
      batchList = null;
    }
  }

  function failMsg(e) {
    var m = String((e && e.message) || e);
    if (m === 'no_bridge') return 'الحفظ والمشاركة والطباعة المباشرة متاحة جوه تطبيق أندرويد بس';
    if (m === 'no_host') return 'مفيش IP للطابعة. افتح «إعدادات الطباعة» وحط IP الكيوسيرا';
    if (m === 'timeout') return 'العملية خدت وقت أطول من المتوقع. جرّب تاني';
    return 'تعذر إتمام العملية: ' + m;
  }

  async function run(label, task) {
    if (busy) { toast('في عملية شغالة، استنى لحظة'); return; }
    busy = true;
    toast(label, 60000);
    try {
      await task();
    } catch (e) {
      try { console.warn('sp-error: ' + ((e && e.message) || e)); } catch (x) {}
      toast(failMsg(e), 6000, 'danger');
    } finally {
      busy = false;
    }
  }

  // ---------- actions ----------

  window.spToggle = function (id, on) { toggleSel(id, on); };
  window.spSelectAll = function () { selectAllVisible(); };
  window.spClearSel = function () { clearSel(); };
  window.spFilter = function (k, v) { setFilter(k, v); };
  window.spClearFilter = function () { clearFilter(); };

  window.spSaveSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    return run('جاري حفظ ' + list.length + ' كشف...', async function () {
      var done = 0, failed = 0, lastError = '';
      show('report');
      for (var i = 0; i < list.length; i++) {
        var name = 'كشف-' + (list[i].patient.name || 'بدون اسم');
        try {
          var path = await pdfOf([list[i]], name);
          await call('savePdf', [path, name], 60000);
          try { Enjaz.deletePdf(path); } catch (e) {}
          done += 1;
        } catch (e) {
          failed += 1;
          lastError = String((e && e.message) || e);
        }
        await sleep(220);
      }
      show('saved');
      if (failed) toast('اتحفظ ' + done + ' وفشل ' + failed + '. آخر خطأ: ' + lastError, 8000, 'danger');
      else toast('اتحفظ ' + done + ' كشف في Download/إنجاز كير', 6000);
    });
  };

  window.spShareSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    return run('جاري تجهيز ' + list.length + ' ملف للمشاركة...', async function () {
      var paths = [];
      for (var i = 0; i < list.length; i++) {
        var p = await pdfOf([list[i]], 'كشف-' + (list[i].patient.name || 'بدون اسم'));
        paths.push(p);
        await sleep(150);
      }
      if (!paths.length) throw new Error('مفيش ملفات');
      Enjaz.sharePdfs(JSON.stringify(paths));
      show('saved');
    });
  };

  window.spMergeSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    if (list.length === 1) { toast('المحدد كشف واحد — استخدم «حفظ المحدد»'); return; }
    return run('جاري دمج ' + list.length + ' كشف في ملف واحد...', async function () {
      var name = 'كشوف-مدمجة-' + today();
      var path = await pdfOf(list, name);
      var shown = await call('savePdf', [path, name], 60000);
      toast('اتحفظ ملف واحد فيه ' + list.length + ' كشف: ' + shown, 6000);
      show('saved');
    });
  };

  function spAskCopies() {
    return new Promise(function (resolve) {
      var wrap = document.createElement('div');
      wrap.id = 'spCopies';
      wrap.style.cssText = 'position:fixed;inset:0;z-index:60;background:#0d2b3399;display:flex;align-items:center;justify-content:center;padding:18px';
      wrap.innerHTML = '<div style="background:#fff;border-radius:18px;padding:16px;width:100%;max-width:320px;box-shadow:0 12px 40px #0003">' +
        '<h3 style="margin:0 0 10px;font-size:16px">عدد النسخ</h3>' +
        '<input id="spCopiesIn" type="number" inputmode="numeric" min="1" max="9" step="1" value="1" style="width:100%;min-height:46px;border:1px solid #d8e6e7;border-radius:12px;padding:8px 10px;font-size:20px;text-align:center">' +
        '<div style="display:flex;gap:8px;margin-top:12px"><button id="spCopiesOk" style="flex:1">طباعة</button>' +
        '<button id="spCopiesNo" class="alt" style="flex:1">إلغاء</button></div>' +
        '<p style="margin:8px 0 0;font-size:11px;color:#627d83">النسخ تتطبع في نفس المستند.</p></div>';
      document.body.appendChild(wrap);
      var inp = document.getElementById('spCopiesIn');
      function close(v) { if (wrap.parentNode) wrap.parentNode.removeChild(wrap); resolve(v); }
      document.getElementById('spCopiesOk').onclick = function () {
        var n = parseInt(inp.value, 10);
        if (!(n >= 1)) n = 1;
        if (n > 9) n = 9;
        close(n);
      };
      document.getElementById('spCopiesNo').onclick = function () { close(null); };
      wrap.onclick = function (e) { if (e.target === wrap) close(null); };
      try { inp.focus(); inp.select(); } catch (e) {}
    });
  }

  async function printList(list, copies) {
    var n = copies || 1;
    var host = '', services = 0;
    try { host = window.Enjaz && Enjaz.printerHost ? Enjaz.printerHost() : ''; } catch (e) {}
    try { services = window.Enjaz && Enjaz.printServiceCount ? Enjaz.printServiceCount() : 0; } catch (e) {}
    var name = list.length === 1 ? (list[0].patient.name || 'كشف') : ('كشوف-' + today());
    var path = await pdfOf(list, 'طباعة-' + today());
    if (host) {
      var tier = await call('rawPrint', [path, n], 180000);
      toast('اتبعت للطابعة ' + host + ' — ' + n + ' ' + (n === 1 ? 'نسخة' : 'نسخ') + ' (' + tier + ')', 6000);
      return;
    }
    if (services > 0) {
      await call('printPdf', [path, name, n], 90000);
      toast('اختر الطابعة من شاشة أندرويد — ' + n + ' ' + (n === 1 ? 'نسخة' : 'نسخ'), 5000);
      return;
    }
    toast('مفيش خدمة طباعة متثبتة. حط IP الطابعة في «إعدادات الطباعة» للطباعة المباشرة، أو ثبّت خدمة طباعة', 8000, 'danger');
    show('print');
  }

  window.spPrintOne = function (id) {
    var x = st().find(function (s) { return s.id === id; });
    if (!x) { toast('الكشف غير موجود'); return; }
    return spAskCopies().then(function (n) {
      if (!n) return;
      return run('جاري تجهيز الطباعة...', function () { return printList([x], n); });
    });
  };

  window.spPrintSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    return spAskCopies().then(function (n) {
      if (!n) return;
      return run('جاري تجهيز ' + list.length + ' كشف للطباعة...', function () { return printList(list, n); });
    });
  };

  // «طباعة» في شاشة المعاينة: تسأل عن عدد النسخ. نسخة واحدة = نفس مسار أندرويد القديم بالحرف.
  var _printReport = window.printReport;
  window.printReport = function () {
    return spAskCopies().then(function (n) {
      if (!n) return;
      if (n === 1) { return _printReport ? _printReport() : undefined; }
      return run('جاري تجهيز ' + n + ' نسخة للطباعة...', function () {
        var data;
        try { data = JSON.parse(JSON.stringify(reportData())); } catch (e) { data = reportData(); }
        return printList([data], n);
      });
    });
  };

  window.spView = function (v) {
    view = v === 'archive' ? 'archive' : 'main';
    sel.clear();
    savedUI();
  };

  window.spArchiveSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    var ids = new Set(list.map(function (x) { return x.id; }));
    st().forEach(function (x) { if (ids.has(x.id)) x.archived = true; });
    sel.clear();
    if (persist()) { savedUI(); toast('اتنقل ' + list.length + ' كشف للأرشيف — بياناتهم زي ما هي', 6000); }
  };

  window.spUnarchiveSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    var ids = new Set(list.map(function (x) { return x.id; }));
    st().forEach(function (x) { if (ids.has(x.id)) delete x.archived; });
    sel.clear();
    if (persist()) { savedUI(); toast('رجّعت ' + list.length + ' كشف للقائمة الرئيسية', 6000); }
  };

  window.spDeleteSelected = function () {
    var list = selectedStatements();
    if (!list.length) { toast('حدّد كشف واحد على الأقل'); return; }
    return ask('حذف ' + list.length + ' كشف نهائيًا من المحفوظات؟ مفيش رجوع بعد التأكيد.').then(function (ok) {
      if (!ok) return;
      var ids = new Set(list.map(function (x) { return x.id; }));
      db.statements = st().filter(function (x) { return !ids.has(x.id); });
      sel.clear();
      if (persist()) { savedUI(); toast('اتحذف ' + list.length + ' كشف'); }
    });
  };

  // ---------- report screen: share / save / print the statement on screen ----------

  function currentReportName() {
    try { return (reportData().patient.name || 'كشف') + ''; } catch (e) { return 'كشف'; }
  }

  window.spShareCurrent = function () {
    var data;
    try { data = JSON.parse(JSON.stringify(reportData())); } catch (e) { data = reportData(); }
    return run('جاري تجهيز الكشف للمشاركة...', async function () {
      var name = 'كشف-' + (data.patient && data.patient.name ? data.patient.name : 'بدون اسم');
      var path = await pdfOf([data], name);
      Enjaz.sharePdfs(JSON.stringify([path]));
    });
  };

  window.spSaveCurrent = function () {
    var data;
    try { data = JSON.parse(JSON.stringify(reportData())); } catch (e) { data = reportData(); }
    return run('جاري حفظ الكشف...', async function () {
      var name = 'كشف-' + (data.patient && data.patient.name ? data.patient.name : 'بدون اسم');
      var path = await pdfOf([data], name);
      var shown = await call('savePdf', [path, name], 60000);
      try { Enjaz.deletePdf(path); } catch (e) {}
      toast('اتحفظ في ' + shown, 6000);
    });
  };

  window.spSavePrintPdf = function () {
    var data;
    try { data = JSON.parse(JSON.stringify(reportData())); } catch (e) { data = reportData(); }
    return run('جاري تجهيز PDF للطباعة...', async function () {
      var base = 'كشف-' + (data.patient && data.patient.name ? data.patient.name : 'بدون اسم');
      var path = await pdfOf([data], base);
      var raster = await call('rasterizePdf', [path, base], 120000);
      var shown = await call('savePdf', [raster, base + '-للطباعة'], 60000);
      try { Enjaz.deletePdf(path); Enjaz.deletePdf(raster); } catch (e) {}
      toast('اتحفظ PDF للطباعة (صورة، من غير نص) في ' + shown, 7000);
    });
  };

  function decorateReportScreen() {
    try {
      var actions = document.querySelector('#reportScreen .actions');
      if (!actions) return;
      if (!actions.querySelector('[data-sp-share]')) {
        var share = document.createElement('button');
        share.className = 'alt';
        share.setAttribute('data-sp-share', '1');
        share.textContent = 'مشاركة';
        share.onclick = function () { window.spShareCurrent(); };
        var firstAlt = actions.querySelector('button.alt');
        actions.insertBefore(share, firstAlt || null);
      }
      if (!actions.querySelector('[data-sp-printpdf]')) {
        var pp = document.createElement('button');
        pp.className = 'alt';
        pp.setAttribute('data-sp-printpdf', '1');
        pp.textContent = 'PDF للطباعة';
        pp.onclick = function () { window.spSavePrintPdf(); };
        var saveBtn = null;
        var all = actions.querySelectorAll('button');
        for (var k = 0; k < all.length; k++) {
          if ((all[k].textContent || '').indexOf('حفظ على الجهاز') !== -1) { saveBtn = all[k]; break; }
        }
        if (saveBtn && saveBtn.nextSibling) actions.insertBefore(pp, saveBtn.nextSibling);
        else actions.appendChild(pp);
      }
      var olds = actions.querySelectorAll('button');
      for (var i = 0; i < olds.length; i++) {
        var t = olds[i].textContent || '';
        if (t.indexOf('اختيار PDF محفوظ') !== -1) {
          olds[i].textContent = 'مشاركة ملف PDF محفوظ (قديم)';
          olds[i].setAttribute('data-sp-legacy', '1');
        }
      }
      var sub = document.querySelector('#reportScreen .sub');
      if (sub) sub.textContent = '«مشاركة» تجهّز PDF للكشف اللي على الشاشة وتفتح شير أندرويد. «حفظ على الجهاز» يحفظه في Download/إنجاز كير. «طباعة» تطبع مباشرة لو فيه IP محفوظ، وإلا تفتح شاشة أندرويد.';
    } catch (e) {}
  }

  // save / print from the report screen go through the same safe path
  var _exportPDF = exportPDF;
  exportPDF = function (share) {
    if (share) return _exportPDF(true);
    return window.spSaveCurrent();
  };

  var _printReport = printReport;
  printReport = function () {
    var host = '';
    try { host = window.Enjaz && Enjaz.printerHost ? Enjaz.printerHost() : ''; } catch (e) {}
    if (!host) return _printReport();
    try {
      if (!validateReportPatient()) return;
    } catch (e) {}
    return window.spPrintCurrent();
  };

  window.spPrintCurrent = function () {
    var data;
    try { data = JSON.parse(JSON.stringify(reportData())); } catch (e) { data = reportData(); }
    return run('جاري تجهيز الطباعة...', function () { return printList([data]); });
  };

  // ---------- stats totals ----------

  function totalsCard() {
    var d = today();
    var month = d.slice(0, 7);
    var daySum = 0, dayCount = 0, monthSum = 0, monthCount = 0;
    st().forEach(function (x) {
      var day = dayOf(x);
      if (!day) return;
      if (day === d) { daySum += totalOf(x); dayCount += 1; }
      if (day.slice(0, 7) === month) { monthSum += totalOf(x); monthCount += 1; }
    });
    return '<div class="card"><h3>إجمالي المبالغ</h3><div class="grid">' +
      '<div class="sumcell"><span class="sumlabel">اليوم</span><b class="sumamount">' + money(daySum) + ' ج</b><span class="sumcount">' + dayCount + ' كشف</span></div>' +
      '<div class="sumcell"><span class="sumlabel">هذا الشهر</span><b class="sumamount">' + money(monthSum) + ' ج</b><span class="sumcount">' + monthCount + ' كشف</span></div>' +
      '</div><p class="hint">الإجمالي من الكشوف المحفوظة على الجهاز.</p></div>';
  }
  var _countersUI = countersUI;
  countersUI = function () { return _countersUI() + totalsCard(); };

  // ---------- printing settings screen ----------

  window.printUI = function () {
    var host = '';
    var services = 0;
    try { host = window.Enjaz && Enjaz.printerHost ? Enjaz.printerHost() : ''; } catch (e) {}
    try { services = window.Enjaz && Enjaz.printServiceCount ? Enjaz.printServiceCount() : 0; } catch (e) {}
    $('printScreen').innerHTML = '<section class="card"><h2>الطباعة</h2>' +
      '<p class="sub">بـ IP: طباعة مباشرة. من غيره: شاشة طباعة أندرويد.</p>' +
      '<div class="grid"><div class="wide"><label>IP الطابعة (ممكن IP:port)</label>' +
      '<input id="printerHost" dir="ltr" inputmode="decimal" placeholder="192.168.1.50" value="' + esc(host) + '"></div></div>' +
      '<div class="actions"><button onclick="spSaveHost()">حفظ IP</button>' +
      '<button class="alt" onclick="spTestPrint()">طباعة صفحة تجربة</button>' +
      '<button class="alt" onclick="spClearHost()">مسح IP</button></div>' +
      '<p class="hint">خدمات الطباعة المثبتة على الجهاز: ' + services + (services ? '' : ' — مفيش، والطباعة عبر أندرويد هتكون «حفظ PDF» بس') + '</p>' +
      (services ? '' : '<div class="actions"><button class="alt" onclick="spInstallPrintService()">تثبيت خدمة طباعة (Mopria)</button></div>') +
      '</section>' +
      '<section class="card"><h3>نصيحة</h3><p class="hint">IP الطابعة من بانل الطابعة، ولازم نفس الشبكة.</p></section>';
  };

  window.spSaveHost = function () {
    var v = ($('printerHost') && $('printerHost').value || '').trim();
    if (v && !/^[0-9a-zA-Z\.\-]+(:\d{1,5})?$/.test(v)) { toast('اكتب IP صحيح مثل 192.168.1.50'); return; }
    if (window.Enjaz && Enjaz.setPrinterHost) Enjaz.setPrinterHost(v);
    toast(v ? 'اتحفظ IP الطابعة: ' + v : 'اتمسح IP الطابعة');
  };
  window.spClearHost = function () { if ($('printerHost')) $('printerHost').value = ''; window.spSaveHost(); };
  window.spInstallPrintService = function () { if (window.Enjaz && Enjaz.openPrintServiceStore) Enjaz.openPrintServiceStore(); };
  window.spTestPrint = function () {
    return run('جاري إرسال صفحة تجربة...', async function () {
      var st1 = [{ id: 'test', type: 'normal', patient: { name: 'صفحة تجربة', ticket: '—', admit: today(), leave: '', diagnosis: 'اختبار طباعة', doctor: '', pharmacist: '' }, entries: [], createdAt: new Date().toISOString() }];
      var path = await pdfOf(st1, 'صفحة-تجربة');
      var tier = await call('rawPrint', [path], 120000);
      toast('وصلت للطابعة (' + tier + ')', 6000);
    });
  };

  // ---------- wiring ----------

  var _show = show;
  show = function (t, opts) {
    if (typeof registerScreen === 'function') registerScreen({ id: 'print', label: 'إعدادات الطباعة', icon: 'report', render: function () { try { window.printUI(); } catch (e) {} } });
    _show(t, opts);
    if (t === 'report') decorateReportScreen();
  };

  document.addEventListener('DOMContentLoaded', function () {
    var screen = document.createElement('div');
    screen.id = 'printScreen';
    screen.className = 'screen';
    screen.hidden = true;
    var wrap = document.querySelector('main.wrap');
    if (wrap) wrap.appendChild(screen);
    var css = document.createElement('style');
    css.textContent = '.sp-views{display:flex;gap:8px;margin:12px 0 4px}' +
      '.sp-views button{flex:1;padding:11px 10px;font-size:13px}' +
      '.sp-views b{opacity:.8;font-weight:normal}' +
      '.sp-selrow{display:flex;align-items:center;gap:8px;margin-top:12px}' +
      '#savedScreen{padding-bottom:16px}' +
      '.sp-selrow button{padding:10px 14px;font-size:13px}' +
      '.sp-selrow button[disabled]{opacity:.45}' +
      '.sp-typerow{display:flex;align-items:center;gap:8px;margin:10px 0 8px}' +
      '.sp-typerow label{margin:0;flex:0 0 auto;font-size:12.5px;color:#57716f;font-weight:bold}' +
      '.sp-typerow select{flex:1 1 auto;min-width:0;padding:9px 10px;font-size:13px}' +
      '.sp-counter{margin-inline-start:auto;font-weight:bold;color:var(--teal);font-size:14px}' +
      '.sp-filter{display:flex;gap:8px;flex-wrap:wrap;margin:14px 0 6px}' +
      '.sp-filter input,.sp-filter select{flex:1 1 150px;min-width:120px}' +
      '.sp-date{display:flex;align-items:center;gap:6px;font-size:13px;color:#57716f}' +
      '.sp-row{gap:8px;align-items:flex-start}' +
      '.sp-row.sp-on{background:#eef7f4;border-radius:12px}' +
      '.sp-check{display:flex;align-items:center;justify-content:center;width:34px;height:34px;flex:0 0 34px}' +
      '.sp-check input{width:22px;height:22px;accent-color:var(--teal)}' +
      '.sp-check input:focus,.sp-check input:focus-visible{outline:none!important;box-shadow:none!important}' +
      '.sp-info{flex:1 1 auto;min-width:0}' +
      '.sp-info small{display:block;color:#6c8583;margin-top:4px;line-height:1.7}' +
      '.sp-rowbtns{display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-end;max-width:60%}' +
      '.sp-bar{position:static;background:#eef6f6;border:1px solid var(--line);border-radius:14px;padding:8px 10px;margin:2px 0 10px}' +
      '.sp-bar[hidden]{display:none}' +
      '.sp-bar-top{display:flex;align-items:center;justify-content:space-between;margin-bottom:6px}' +
      '.sp-bar-count{font-weight:bold;color:var(--teal);font-size:13px}' +
      '.sp-bar-hint{font-size:11px;color:#6c8583}' +
      '.sp-bar-actions{display:flex;gap:6px;flex-wrap:wrap}' +
      '.sp-bar-actions button{padding:10px 6px;font-size:12.5px;flex:1 1 30%;min-width:86px;white-space:normal;line-height:1.25;overflow:visible;text-overflow:clip;word-break:keep-all}' +
      '.sumcell{display:flex;flex-direction:column;gap:3px;min-width:0}' +'.sumlabel{font-size:13px;color:var(--muted);line-height:1.2}' +'.sumamount{font-size:clamp(15px,4.4vw,21px);font-weight:bold;line-height:1.25;white-space:nowrap;overflow:visible;text-overflow:clip;direction:rtl;unicode-bidi:plaintext;letter-spacing:0;max-width:100%}' +'.sumcount{font-size:11px;color:var(--muted);line-height:1.2}' +'@media print{.sp-bar{display:none!important}}';
    document.head.appendChild(css);
  });

  // side menu entry
  var _showInit = true;
  var origSide = null;
  function patchMenu() { /* menu order and extras are rendered by renderNav() */ }

  window.spShowLog = function () {
    var text = '';
    try { text = (window.Enjaz && Enjaz.readCrashLog) ? Enjaz.readCrashLog() : ''; } catch (e) { text = ''; }
    if (!text) text = 'مفيش أخطاء من آخر فتحة للتطبيق. الملفات القديمة في مجلد Download/إنجاز كير.';
    var screen = $('printScreen');
    if (!screen) return;
    if (typeof show === 'function') show('print');
    screen.innerHTML = '<section class="card"><h2>سجل الأخطاء</h2>' +
      '<p class="sub">آخر خطأ/انهيار اتسجل على الجهاز. الملفات الكاملة في Download/إنجاز كير.</p>' +
      '<pre dir="ltr" style="white-space:pre-wrap;word-break:break-word;background:#f6f8f8;border-radius:12px;padding:12px;font-size:12px;max-height:60vh;overflow:auto">' + esc(text) + '</pre>' +
      '<div class="actions"><button class="alt" onclick="show(\'saved\')">رجوع للمحفوظات</button></div></section>';
    window.scrollTo(0, 0);
  };
  var mo = new MutationObserver(function () { patchMenu(); });
  document.addEventListener('DOMContentLoaded', function () {
    var links = $('sideLinks');
    if (links) mo.observe(links, { childList: true });
    patchMenu();
  });

  window.addEventListener('error', function (ev) {
    try {
      if (window.Enjaz && Enjaz.logError) {
        Enjaz.logError('JS error: ' + (ev.message || '') + ' @' + (ev.filename || '') + ':' + (ev.lineno || 0) + '\n' + ((ev.error && ev.error.stack) || ''));
      }
    } catch (e) {}
  });
  window.addEventListener('unhandledrejection', function (ev) {
    try {
      if (window.Enjaz && Enjaz.logError) {
        Enjaz.logError('JS promise: ' + String((ev.reason && (ev.reason.stack || ev.reason.message)) || ev.reason));
      }
    } catch (e) {}
  });

  window.spState = function () { return { sel: Array.from(sel), filter: filter }; };
  window.spDebug = function () { return { sel: Array.from(sel), picked: selectedStatements().length, total: st().length, ids: st().map(function (x) { return x.id; }) }; };
})();
