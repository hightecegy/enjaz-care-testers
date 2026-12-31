/* رفع فاتورة نفقة الدولة على السيرفر (Firebase — مشروع enjaz-care-naf-inv).
   الترتيب: الحفظ على الجهاز الأول، وبعده الرفع. لو الرفع فشل الفاتورة بتفضل على
   الجهاز وبتدخل طابور بيتعاد لوحده. مفيش أي حذف من السيرفر هنا خالص. */
(function () {
  if (typeof db === 'undefined' || typeof draft === 'undefined') return;

  db.pendingUploads = Array.isArray(db.pendingUploads) ? db.pendingUploads : [];
  function save() { try { persist(); } catch (e) { } }
  function f(v) { return { stringValue: String(v == null ? '' : v) }; }
  function num(v) { var x = Number(v); return { doubleValue: isFinite(x) ? x : 0 }; }

  function isOwnerNow() {
    try { return !!(window.enjazIsOwner && window.enjazIsOwner()); } catch (e) { return false; }
  }
  function deptOf(name) { return (db.depts || []).filter(function (d) { return d.name === name; })[0]; }
  function serverDept(name) { var d = deptOf(name); return !!(d && d.server); }
  function codeOf(e) {
    var it = (db.catalog || []).filter(function (c) { return c.id === e.itemId; })[0];
    return (it && it.stateCode) || e.stateCode || '';
  }

  // نفس تنضيف المعرّف اللي في جافا، عشان الرد يتربط بالسجل الصح
  function safeId(id) {
    var s = String(id == null ? '' : id).trim(), out = '';
    for (var i = 0; i < s.length && out.length < 120; i++) {
      var c = s.charAt(i);
      out += /[A-Za-z0-9_-]/.test(c) ? c : '-';
    }
    return out || ('inv-' + Date.now());
  }

  function buildDoc(x) {
    var p = x.patient || {};
    var pf = {};
    ['name', 'ticket', 'admit', 'leave', 'diagnosis', 'doctor', 'pharmacist'].forEach(function (k) {
      if (String(p[k] || '').trim()) pf[k] = f(p[k]);
    });
    var items = (x.entries || []).map(function (e) {
      return {
        mapValue: {
          fields: {
            name: f(e.name || ''),
            cat: f(e.cat || ''),
            code: f(codeOf(e)),
            qty: num((Number(e.qtyMilli) || 0) / 1000),
            unit: f(e.unit || ''),
            price: num(e.price),
            amount: num(e.amount)
          }
        }
      };
    });
    var total = (x.entries || []).reduce(function (s, e) { return s + (Number(e.amount) || 0); }, 0);
    var when = new Date(x.updated || x.createdAt || Date.now());
    return JSON.stringify({
      fields: {
        localId: f(x.id),
        department: f(p.dept || ''),
        decree: f(p.decision || ''),
        opDate: f(p.opDate || ''),
        patient: { mapValue: { fields: pf } },
        items: { arrayValue: { values: items } },
        itemCount: { integerValue: String((x.entries || []).length) },
        total: num(total),
        savedAt: { timestampValue: when.toISOString() },
        schema: { integerValue: '1' },
        source: f('enjaz-care-android')
      }
    });
  }

  function pendingOf(id) {
    return db.pendingUploads.filter(function (r) { return r.id === id; })[0];
  }

  function send(rec) {
    if (!window.Android || !Android.uploadInvoice) return false;
    try {
      Android.uploadInvoice(String(rec.id), String(rec.doc));
      return true;
    } catch (e) {
      return false;
    }
  }

  function enqueue(x, ctx) {
    var rec = { id: safeId(x.id), localId: String(x.id), doc: buildDoc(x), at: new Date().toISOString(), tries: 0, ctx: ctx || 'manual' };
    db.pendingUploads = db.pendingUploads.filter(function (r) { return r.id !== rec.id; });
    db.pendingUploads.push(rec);
    save();
    if (!send(rec)) toast('اتحفظت على الجهاز — الرفع على السيرفر مش متاح في النسخة دي');
    return rec;
  }

  function markUploaded(id, ok, why) {
    var s = (db.statements || []).filter(function (x) { return x.id === id; })[0];
    if (!s) return;
    if (ok) { s.uploaded = true; s.uploadedAt = new Date().toISOString(); delete s.uploadError; }
    else { s.uploaded = false; s.uploadError = String(why || ''); }
  }

  // ---------- حالة الرفع لكل فاتورة: مرفوعة / مستنية / فشلت / القسم مالوش سيرفر
  function esc(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function uploadState(s) {
    var p = db.pendingUploads.filter(function (r) { return String(r.localId) === String(s.id); })[0];
    var deptOn = serverDept(((s.patient || {}).dept) || '');
    if (!isOwnerNow() && !p && s.uploaded !== true && s.uploaded !== false) {
      return { k: 'na', why: 'الرفع على السيرفر على حساب المالك بس' };
    }
    if (p) {
      if (Number(p.tries) > 0 && p.lastError) return { k: 'fail', why: 'الرفع على السيرفر فشل: ' + p.lastError };
      return { k: 'pending', why: 'مستنية الرفع على السيرفر' };
    }
    if (s.uploaded === true) {
      return { k: 'ok', why: 'مرفوعة على السيرفر' + (s.uploadedAt ? ' — ' + arDig(new Date(s.uploadedAt).toLocaleString('ar-EG')) : '') };
    }
    if (s.uploaded === false) return { k: 'fail', why: 'الرفع على السيرفر فشل' + (s.uploadError ? ': ' + s.uploadError : '') };
    if (!deptOn) return { k: 'na', why: 'القسم على الجهاز بس — مفيش رفع للسيرفر' };
    return { k: 'pending', why: 'لسه مترفعتش على السيرفر' };
  }
  window.enjazUploadState = uploadState;
  window.enjazWhy = function (btn) { toast(String((btn && btn.getAttribute('data-why')) || '')); };
  window.enjazIcon = function (k, why) {
    var ic = { ok: '✓', pending: '⬆', fail: '!', na: '·' }[k] || '?';
    return '<button type="button" class="srv-ico srv-ico-' + k + '" data-why="' + esc(why) + '" onclick="enjazWhy(this)" aria-label="' + esc(why) + '">' + ic + '</button>';
  };
  window.enjazUploadIcon = function (s) { var st = uploadState(s); return enjazIcon(st.k, st.why); };

  // رفع فاتورة محفوظة بزرار من المحفوظات (بتغطي الفواتير القديمة اللي اتخزنت قبل السيرفر)
  window.stateUploadOne = function (id) {
    var s = (db.statements || []).filter(function (x) { return String(x.id) === String(id); })[0];
    if (!s) { toast('مش لاقي الفاتورة دي'); return; }
    if (!isOwnerNow()) { toast('الرفع على السيرفر على حساب المالك بس'); return; }
    if (!window.Android || !Android.uploadInvoice) { toast('الرفع على السيرفر مش متاح في النسخة دي'); return; }
    enqueue(s, 'manual');
    toast('بيترفع على السيرفر…');
    try { savedUI(); } catch (e) { }
  };

  window.onInvoiceUpload = function (result) {
    var r = {};
    try { r = JSON.parse(String(result || '{}')) || {}; } catch (e) { }
    var rec = pendingOf(r.id) || db.pendingUploads[0];
    if (!rec) return;
    var fromSave = rec.ctx === 'save';
    if (r.ok) {
      db.pendingUploads = db.pendingUploads.filter(function (p) { return p.id !== rec.id; });
      markUploaded(rec.localId, true);
      save();
      toast(fromSave ? 'اتحفظت على الجهاز واترفعت على السيرفر' : 'الفاتورة اترفعت على السيرفر');
    } else {
      rec.tries = (Number(rec.tries) || 0) + 1;
      rec.lastError = String(r.error || '');
      markUploaded(rec.localId, false, rec.lastError);
      save();
      toast(fromSave
        ? 'اتحفظت على الجهاز — الرفع على السيرفر فشل' + (rec.lastError ? ': ' + rec.lastError : '') + ' — هيتعاد لوحده'
        : 'الرفع على السيرفر فشل' + (rec.lastError ? ': ' + rec.lastError : '') + ' — جرّب تاني');
    }
    try { if (tab === 'saved') savedUI(); } catch (e) { }
  };

  window.invoiceUploadNow = function () {
    if (!isOwnerNow()) { toast('الرفع على السيرفر على حساب المالك بس'); return; }
    if (!db.pendingUploads.length) { toast('مفيش فواتير مستنية الرفع'); return; }
    var n = db.pendingUploads.length;
    db.pendingUploads.slice().forEach(function (rec) { send(rec); });
    toast('بيترفع ' + arDig(n) + ' فاتورة…');
  };

  function flush() {
    if (!db.pendingUploads.length) return;
    if (!window.Android || !Android.uploadInvoice) return;
    db.pendingUploads.slice().forEach(function (rec) { send(rec); });
  }

  // الحفظ على الجهاز الأول، وبعده الرفع لو القسم عليه «سيرفر»
  var _saveStatement = saveStatement;
  saveStatement = function () {
    var id = draft.id;
    var isState = draft.type === 'state';
    var dept = (draft.patient || {}).dept || '';
    var ok = _saveStatement();
    if (ok !== true || !isState) return ok;
    var rec = (db.statements || []).filter(function (s) { return s.id === id; })[0];
    if (!rec) return ok;
    if (!isOwnerNow()) {
      toast('اتحفظت على الجهاز — الرفع على السيرفر على حساب المالك بس');
    } else if (serverDept(dept)) {
      var canSend = !!(window.Android && Android.uploadInvoice);
      enqueue(rec, 'save');
      if (canSend) toast('اتحفظت على الجهاز — بيترفع على السيرفر…');
    } else {
      toast('اتحفظت على الجهاز — القسم ده مالوش رفع على السيرفر');
    }
    return ok;
  };

  // سطر في المحفوظات تحت «فواتير نفقة الدولة» لو فيه معلّق
  window.__savedExtras = window.__savedExtras || [];
  window.__savedExtras.push(function () {
    var h = document.querySelector('#savedScreen .st-sec');
    if (!h) return;
    if (!isOwnerNow()) { var bx = document.getElementById('stUploadBox'); if (bx) bx.remove(); return; }
    var box = document.getElementById('stUploadBox');
    if (!db.pendingUploads.length) { if (box) box.remove(); return; }
    if (!box) {
      box = document.createElement('div');
      box.id = 'stUploadBox';
      box.className = 'notice';
      box.style.cssText = 'margin:6px 0 10px;display:flex;gap:8px;align-items:center;justify-content:space-between;flex-wrap:wrap';
      h.parentNode.insertBefore(box, h.nextSibling);
    }
    box.innerHTML = '<span>فيه ' + arDig(db.pendingUploads.length) + ' فاتورة مستنية الرفع على السيرفر</span>' +
      '<button class="alt" style="font-size:12px;padding:7px 10px" onclick="invoiceUploadNow()">ارفعهم دلوقتي</button>';
  });

  setTimeout(flush, 5000);
})();
