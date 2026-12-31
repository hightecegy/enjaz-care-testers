/* فحص التحديث: كل ما التطبيق يفتح بيسأل السيرفر عن آخر نسخة. لو أحدث من المثبتة
   بيطلع نافذة «التنبيهات» — إصدار جديد + تحميل وتثبيت اختياري.
   «إغلاق» بيخفيها للجلسة دي بس، وأول ما يفتح تاني بتظهر له تاني لحد ما يحدّث. */
(function () {
  function overlay() { return document.getElementById('updWrap'); }

  function close() {
    var w = overlay();
    if (w && w.parentNode) w.parentNode.removeChild(w);
  }

  var manual = false, manualTimer = null, lastUrl = '';

  function installedText(r) {
    var n = String(r.currentName || '').trim();
    var c = Number(r.current || 0);
    if (n && c) return n + ' (' + c + ')';
    if (n) return n;
    return c ? String(c) : '—';
  }

  function escT(s) { return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }

  function finishManual(r) {
    manual = false;
    if (manualTimer) { clearTimeout(manualTimer); manualTimer = null; }
    var box = document.getElementById('updRes');
    if (!box) return;
    if (!r || !r.ok) {
      box.innerHTML = '<span style="color:#b3261e">مش قادر أوصل للسيرفر — اتأكد من النت وجرب تاني</span>';
      return;
    }
    if (r.newer) {
      lastUrl = String(r.url || '');
      var nm = String(r.versionName || '').trim();
      box.innerHTML = '<span style="color:#126c68;font-weight:bold;cursor:pointer" onclick="updOpenCurrent()">فيه نسخة جديدة ' + escT(nm) +
        ' <span style="font-size:16px;vertical-align:middle">⤓</span></span>';
      return;
    }
    box.innerHTML = '<span style="color:#2f6b52">أنت على آخر إصدار</span>';
  }

  // الفحص اليدوي من «عن البرنامج»
  window.updManual = function () {
    var box = document.getElementById('updRes');
    if (box) box.innerHTML = '<span style="color:#60777a">بيفحص…</span>';
    manual = true;
    if (manualTimer) clearTimeout(manualTimer);
    manualTimer = setTimeout(function () {
      if (manual) finishManual({ ok: false, error: 'timeout' });
    }, 15000);
    try {
      if (window.Android && Android.checkUpdate) { Android.checkUpdate(); return; }
    } catch (e) { }
    finishManual({ ok: false, error: 'no-bridge' });
  };

  window.updOpenCurrent = function () { open(lastUrl); };

  function open(url) {
    var u = String(url || '').trim() || 'https://enjaz-care.pages.dev/get/enjaz';
    try {
      if (window.Android && Android.openExternal) { Android.openExternal(u); return; }
    } catch (e) { }
    try { window.open(u, '_blank'); } catch (e2) { toast('افتح اللينك من المتصفح: ' + u); }
  }

  function render(r) {
    if (overlay()) return;
    var nm = String(r.versionName || '').trim();
    var w = document.createElement('div');
    w.id = 'updWrap';
    w.style.cssText = 'position:fixed;inset:0;background:rgba(0,0,0,.45);z-index:99999;display:flex;align-items:center;justify-content:center;padding:18px';
    w.innerHTML =
      '<div style="background:#fff;border-radius:16px;max-width:330px;width:100%;padding:18px 16px 14px;box-shadow:0 10px 30px rgba(0,0,0,.25);text-align:right">' +
      '<h3 style="margin:0 0 14px;font-size:17px;font-weight:bold;color:#153e42">التنبيهات</h3>' +
      '<p style="margin:0 0 4px;font-size:14px;font-weight:bold;color:#153e42">إصدار جديد ' + (nm ? nm.replace(/[<>&"]/g, '') : '') + '</p>' +
      '<p style="margin:0 0 4px;font-size:12.5px;color:#60777a">تحميل وتثبيت اختياري</p>' +
      '<p style="margin:0 0 14px;font-size:11.5px;color:#8a9c9a">اللي عندك: ' + escT(installedText(r)) + '</p>' +
      '<div style="display:flex;gap:8px">' +
      '<button type="button" class="alt" id="updClose" style="flex:1">إغلاق</button>' +
      '<button type="button" id="updGo" style="flex:1">تنزيل</button>' +
      '</div></div>';
    document.body.appendChild(w);
    document.getElementById('updClose').onclick = function () { close(); };
    document.getElementById('updGo').onclick = function () { open(r.url); };
  }

  window.onUpdateInfo = function (raw) {
    var r = {};
    try { r = JSON.parse(String(raw || '{}')) || {}; } catch (e) { }
    if (manual) { finishManual(r); return; }
    if (!r.ok || !r.newer) return;
    render(r);
  };

  function boot() {
    try { if (window.Android && Android.checkUpdate) Android.checkUpdate(); } catch (e) { }
  }
  if (document.readyState === 'complete') setTimeout(boot, 2000);
  else window.addEventListener('load', function () { setTimeout(boot, 2000); });
})();
