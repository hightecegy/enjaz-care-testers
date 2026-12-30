/* إنجاز كير — تحديث ونشر الأسعار من السيرفر (Firestore)
   القراءة مفتوحة للجميع، والكتابة لحساب الناشر فقط.
   كل المقارنة والدمج محليًا؛ مفيش أي بيانات مرضى بتطلع من الجهاز. */
(function () {
  'use strict';

  var CFG = window.ENJAZ_PRICES_SERVER || null;
  var AUTH_KEY = 'enjaz_prices_auth';
  var STATE_KEY = 'enjaz_prices_state';

  function $(id) { return document.getElementById(id); }
  function esc2(s) {
    return String(s == null ? '' : s).replace(/[&<>"']/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c];
    });
  }
  function configured() { return !!(CFG && CFG.projectId && CFG.apiKey && CFG.docPath); }
  function catalog() { return (db.catalog || []); }

  // ---------- الحالة المحلية ----------

  function state() {
    var s = null;
    try { s = JSON.parse(localStorage.getItem(STATE_KEY) || 'null'); } catch (e) { s = null; }
    if (!s || typeof s !== 'object') s = {};
    if (!s.decisions || typeof s.decisions !== 'object') s.decisions = {};
    return s;
  }
  function saveState(s) {
    try { localStorage.setItem(STATE_KEY, JSON.stringify(s)); } catch (e) {}
  }
  function auth() {
    var a = null;
    try { a = JSON.parse(localStorage.getItem(AUTH_KEY) || 'null'); } catch (e) { a = null; }
    return a && a.refreshToken ? a : null;
  }
  function saveAuth(a) {
    try { if (a) localStorage.setItem(AUTH_KEY, JSON.stringify(a)); else localStorage.removeItem(AUTH_KEY); } catch (e) {}
  }

  // ---------- الشبكة عبر الجسر ----------

  var seq = 0, waits = {};
  window.__httpDone = function (id, code, body) { var w = waits[id]; if (w) { delete waits[id]; w.ok({ code: code, body: body || '' }); } };
  window.__httpFail = function (id, msg) { var w = waits[id]; if (w) { delete waits[id]; w.bad(new Error(msg || 'net')); } };

  function http(method, url, body, token, ctype) {
    return new Promise(function (resolve, reject) {
      if (!window.Enjaz || typeof Enjaz.http !== 'function') { reject(new Error('no_bridge')); return; }
      var id = 'h' + (++seq);
      waits[id] = { ok: resolve, bad: reject };
      try { Enjaz.http(id, method, url, body || '', token || '', ctype || 'application/json'); }
      catch (e) { delete waits[id]; reject(e); }
      setTimeout(function () {
        if (waits[id]) { delete waits[id]; reject(new Error('timeout')); }
      }, 45000);
    });
  }

  function docUrl() {
    return 'https://firestore.googleapis.com/v1/projects/' + encodeURIComponent(CFG.projectId) +
      '/databases/(default)/documents/' + CFG.docPath + '?key=' + encodeURIComponent(CFG.apiKey);
  }

  function parseDoc(r) {
    if (r.code === 404) return null;
    if (r.code !== 200) throw new Error('http_' + r.code);
    var j = JSON.parse(r.body || '{}');
    var f = j.fields || {};
    var v = 0;
    if (f.v) v = Number(f.v.integerValue || f.v.doubleValue || 0) || 0;
    var at = (f.updatedAt && f.updatedAt.stringValue) || '';
    var payload = (f.payload && f.payload.stringValue) || '';
    var items = [];
    if (payload) {
      var p = JSON.parse(payload);
      items = pricesOnlyCatalog(p.catalog || p.items || []);
    }
    var appVc = 0, appVn = '', apkUrl = '';
    if (f.appVc) appVc = Number(f.appVc.integerValue || f.appVc.doubleValue || 0) || 0;
    if (f.appVn) appVn = (f.appVn.stringValue || '');
    if (f.apkUrl) apkUrl = (f.apkUrl.stringValue || '');
    return { v: v, updatedAt: at, items: items, appVc: appVc, appVn: appVn, apkUrl: apkUrl };
  }

  async function pull() {
    var r = await http('GET', docUrl());
    return parseDoc(r);
  }

  // ---------- التوكن ----------

  async function idToken() {
    var a = auth();
    if (!a) return null;
    if (a.idToken && a.exp && a.exp > Date.now() + 60000) return a.idToken;
    var url = 'https://securetoken.googleapis.com/v1/token?key=' + encodeURIComponent(CFG.apiKey);
    var r = await http('POST', url, 'grant_type=refresh_token&refresh_token=' + encodeURIComponent(a.refreshToken), '', 'application/x-www-form-urlencoded');
    if (r.code !== 200) throw new Error('auth_expired');
    var j = JSON.parse(r.body || '{}');
    a.idToken = j.id_token;
    a.refreshToken = j.refresh_token || a.refreshToken;
    a.exp = Date.now() + (Number(j.expires_in || 3600) * 1000);
    saveAuth(a);
    return a.idToken;
  }

  async function signIn(email, password) {
    var url = 'https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=' + encodeURIComponent(CFG.apiKey);
    var body = JSON.stringify({ email: email, password: password, returnSecureToken: true });
    var r = await http('POST', url, body);
    var j = JSON.parse(r.body || '{}');
    if (r.code !== 200) {
      var code = (j.error && j.error.message) || ('http_' + r.code);
      throw new Error(code);
    }
    saveAuth({ email: j.email || email, uid: j.localId, refreshToken: j.refreshToken, idToken: j.idToken, exp: Date.now() + (Number(j.expiresIn || 3600) * 1000) });
    return auth();
  }

  function signOut() { saveAuth(null); }

  // ---------- المقارنة ----------

  function nkey(s) { return String(s == null ? '' : s).trim().replace(/\s+/g, ' '); }

  function compare(local, serverItems) {
    var st = state();
    var byId = {}, byName = {};
    local.forEach(function (x) {
      byId[x.id] = x;
      var k = nkey(x.name);
      (byName[k] = byName[k] || []).push(x);
    });
    var out = { add: [], price: [], conflict: [], twin: [], same: 0, skipped: 0 };
    (serverItems || []).forEach(function (s) {
      if (st.decisions[s.id] === 'different') { out.skipped++; return; }
      var l = byId[s.id];
      if (l) {
        if (nkey(l.name) !== nkey(s.name)) { out.conflict.push({ local: l, server: s }); return; }
        if (Number(l.price) !== Number(s.price) || nkey(unitName(l)) !== nkey(s.unit)) out.price.push({ local: l, server: s });
        else out.same++;
        return;
      }
      var twins = (byName[nkey(s.name)] || []).filter(function (t) { return t.id !== s.id; });
      if (twins.length) { out.twin.push({ local: twins[0], server: s }); return; }
      out.add.push(s);
    });
    return out;
  }

  function summaryText(plan) {
    var parts = [];
    if (plan.add.length) parts.push(plan.add.length + ' صنف جديد');
    if (plan.price.length) parts.push(plan.price.length + ' سعر اتغير');
    if (plan.conflict.length) parts.push(plan.conflict.length + ' تعارض في الاسم');
    if (plan.twin.length) parts.push(plan.twin.length + ' اسم متكرر بكود مختلف');
    if (!parts.length) return 'مفيش أي فرق — نسختك مطابقة للمنشور';
    return parts.join(' · ');
  }

  function fmtAt(iso) {
    if (!iso) return '—';
    try {
      var d = new Date(iso);
      return d.toLocaleDateString('ar-EG', { day: '2-digit', month: '2-digit', year: 'numeric' }) + ' · ' +
        d.toLocaleTimeString('ar-EG', { hour: '2-digit', minute: '2-digit' });
    } catch (e) { return iso; }
  }

  // ---------- الدمج ----------

  function applyPlan(plan, choices) {
    var st = state();
    var next = JSON.parse(JSON.stringify(catalog()));
    var idx = {};
    next.forEach(function (x, i) { idx[x.id] = i; });
    var changed = 0, added = 0, recoded = 0;

    plan.price.forEach(function (p) {
      var i = idx[p.local.id];
      if (i == null) return;
      next[i].price = Number(p.server.price);
      if (p.server.unit && nkey(p.server.unit) !== 'وحدة' && p.server.unit !== 'one unit') next[i].unit = p.server.unit;
      changed++;
    });

    plan.add.forEach(function (s) {
      if (idx[s.id] != null) return;
      next.push({ id: s.id, name: s.name, cat: s.cat, unit: s.unit, price: Number(s.price), ...(s.hidden === true || s.sharp === true ? { hidden: true } : {}) });
      idx[s.id] = next.length - 1;
      added++;
    });

    (plan.conflict || []).forEach(function (c, n) {
      var pick = (choices && choices['c' + n]) || 'different';
      var i = idx[c.local.id];
      if (i == null) return;
      if (pick === 'same') {
        next[i].name = c.server.name;
        next[i].price = Number(c.server.price);
        if (c.server.unit && nkey(c.server.unit) !== 'وحدة' && c.server.unit !== 'one unit') next[i].unit = c.server.unit;
        changed++;
      } else if (pick === 'recode') {
        var newId = c.local.id + '-local-' + Date.now().toString(36).slice(-4);
        next[i].id = newId;
        idx[newId] = i;
        delete idx[c.local.id];
        next.push({ id: c.local.id, name: c.server.name, cat: c.server.cat, unit: c.server.unit, price: Number(c.server.price), ...(c.server.hidden === true || c.server.sharp === true ? { hidden: true } : {}) });
        idx[c.local.id] = next.length - 1;
        added++; recoded++;
      } else {
        st.decisions[c.server.id] = 'different';
      }
    });

    (plan.twin || []).forEach(function (t, n) {
      var pick = (choices && choices['t' + n]) || 'different';
      if (pick === 'same') {
        var i = idx[t.local.id];
        if (i != null) {
          next[i].price = Number(t.server.price);
          if (t.server.unit && nkey(t.server.unit) !== 'وحدة' && t.server.unit !== 'one unit') next[i].unit = t.server.unit;
          changed++;
        }
        st.decisions[t.server.id] = 'same';
      } else {
        st.decisions[t.server.id] = 'different';
      }
    });

    if (next.length > 5000) throw new Error('قاعدة الأصناف تتجاوز ٥٠٠٠ صنف');
    var old = db.catalog;
    db.catalog = next;
    if (typeof persist === 'function' && !persist()) { db.catalog = old; throw new Error('تعذر الحفظ'); }
    saveState(st);
    return { changed: changed, added: added, recoded: recoded };
  }

  // ---------- الشاشة ----------

  var lastPlan = null, lastServer = null, choices = {};

  function screenEl() {
    var s = $('priceSyncScreen');
    if (s) return s;
    s = document.createElement('div');
    s.id = 'priceSyncScreen';
    s.className = 'screen';
    s.hidden = true;
    var wrap = document.querySelector('main.wrap');
    if (wrap) wrap.appendChild(s);
    return s;
  }

  function openScreen() {
    if (typeof show === 'function') { show('priceSync'); return; }
    var s = screenEl(); if (s) s.hidden = false;
    render();
  }

  function headerCard() {
    var st = state();
    var a = auth();
    var line = !configured()
      ? '<p class="notice">السيرفر مش متظبط في النسخة دي.</p>'
      : (st.serverV
        ? '<p class="hint">آخر إصدار منشور: <b>' + esc2(st.serverV) + '</b> · ' + esc2(fmtAt(st.serverAt)) + '</p>'
        : '<p class="hint">لسه محصلش أي تحديث من السيرفر على الجهاز ده.</p>') +
        (st.checkedAt ? '<p class="hint">آخر فحص: ' + esc2(fmtAt(st.checkedAt)) + '</p>' : '');
    return '<section class="card"><h2>الأسعار من السيرفر</h2>' +
      '<p class="sub">التحديث بيجيب الأسعار والأسماء بس — مفيش بيانات مرضى.</p>' +
      line +
      '<div class="actions"><button id="psCheck" onclick="priceSyncCheck()">فحص التحديثات</button>' +
      '<button class="alt" onclick="show(\'catalog\')">قاعدة الأصناف</button></div>' +
      '<div id="psMsg"></div></section>' +
      publishCard(a);
  }

  function publishCard(a) {
    if (!configured()) return '';
    if (!a) {
      return '<section class="card"><h3>نشر الأسعار</h3>' +
        '<p class="hint">النشر لحساب الناشر فقط. سجّل الدخول مرة واحدة، والجهاز هيفضل فاكر الجلسة.</p>' +
        '<label>البريد</label><input id="psEmail" inputmode="email" autocomplete="username" dir="ltr">' +
        '<label style="margin-top:10px">كلمة السر</label><input id="psPass" type="password" autocomplete="current-password" dir="ltr">' +
        '<div class="actions"><button onclick="priceSyncSignIn()">دخول</button></div>' +
        '<div id="psAuthMsg"></div></section>';
    }
    var st = state();
    return '<section class="card"><h3>نشر الأسعار</h3>' +
      '<p class="hint">داخل باسم: <b dir="ltr">' + esc2(a.email || '') + '</b></p>' +
      '<h3 style="margin-top:16px">إصدار التطبيق</h3>' +
      '<p class="hint">اكتب رقم الإصدار ولينكه — التحديث اختياري للمستخدم.</p>' +
      '<label>versionCode</label><input id="psAppVc" inputmode="numeric" dir="ltr" value="' + esc2(st.appVc || curVc()) + '">' +
      '<label style="margin-top:10px">versionName</label><input id="psAppVn" dir="ltr" value="' + esc2(st.appVn || curVn()) + '">' +
      '<label style="margin-top:10px">لينك تحميل الـAPK</label><input id="psApkUrl" dir="ltr" placeholder="https://drive.google.com/..." value="' + esc2(st.apkUrl || '') + '">' +
      '<div class="actions"><button onclick="priceSyncPublish()">مراجعة ونشر</button>' +
      '<button class="alt" onclick="priceSyncSignOut()">خروج</button></div>' +
      '<div id="psPubMsg"></div></section>';
  }

  function render() {
    var s = screenEl();
    s.innerHTML = headerCard();
  }

  function msg(id, html) { var el = $(id); if (el) el.innerHTML = html; }

  function errText(e) {
    var m = String((e && e.message) || e || '');
    if (m === 'no_bridge') return 'التطبيق محتاج يتحدث لدعم السيرفر.';
    if (m === 'timeout') return 'السيرفر ماردش. جرّب تاني وأنت متصل بالنت.';
    if (m === 'auth_expired') return 'الجلسة انتهت. سجّل الدخول تاني.';
    if (m === 'EMAIL_NOT_FOUND' || m === 'INVALID_LOGIN_CREDENTIALS' || m === 'INVALID_PASSWORD') return 'البريد أو كلمة السر غلط.';
    if (m === 'MISSING_PASSWORD') return 'اكتب كلمة السر.';
    if (/^http_/.test(m)) return 'السيرفر رجّع خطأ (' + m.replace('http_', '') + ').';
    return m || 'حصل خطأ غير متوقع.';
  }

  window.priceSyncOpen = openScreen;

  window.priceSyncCheck = async function () {
    if (!configured()) { toast('السيرفر مش متظبط في النسخة دي'); return; }
    var btn = $('psCheck'); if (btn) btn.disabled = true;
    msg('psMsg', '<p class="hint">بيفحص…</p>');
    try {
      var doc = await pull();
      var st = state();
      st.checkedAt = new Date().toISOString();
      if (doc) { st.serverV = doc.v; st.serverAt = doc.updatedAt; }
      saveState(st);
      lastServer = doc;
      updateBell();
      if (!doc) { render(); msg('psMsg', '<p class="notice">مفيش أسعار منشورة على السيرفر لسه.</p>'); return; }
      if (st.appliedV && doc.v <= st.appliedV) {
        render();
        msg('psMsg', '<p class="notice">نسختك محدّثة — مفيش جديد (إصدار ' + esc2(doc.v) + ').</p>');
        return;
      }
      lastPlan = compare(catalog(), doc.items);
      choices = {};
      render();
      msg('psMsg', planCard(lastPlan, doc));
    } catch (e) {
      render();
      msg('psMsg', '<p class="notice">' + esc2(errText(e)) + '</p>');
    } finally {
      if (btn) btn.disabled = false;
    }
  };

  function planCard(plan, doc) {
    var total = plan.add.length + plan.price.length + plan.conflict.length + plan.twin.length;
    if (!total) {
      return '<p class="notice">مفيش فرق بين نسختك وإصدار ' + esc2(doc.v) + '. لو مفيش تعارضات، سجّل إنك محدّث.</p>' +
        '<div class="actions"><button onclick="priceSyncMark()">تمام، نسختي محدّثة</button></div>';
    }
    var h = '<p class="notice">فيه تحديث (إصدار ' + esc2(doc.v) + ' · ' + esc2(fmtAt(doc.updatedAt)) + '):<br><b>' + esc2(summaryText(plan)) + '</b></p>';
    h += '<div class="actions"><button onclick="priceSyncApply()">تطبيق التحديث</button>' +
      '<button class="alt" onclick="priceSyncCancel()">إلغاء</button></div>';
    h += conflictList(plan);
    h += listBlock('أسعار هتتغير', plan.price.map(function (p) {
      return '<div class="row"><div><b>' + esc2(p.local.name) + '</b><small>من ' + esc2(money(p.local.price)) + ' إلى ' + esc2(money(p.server.price)) + ' ج</small></div></div>';
    }));
    h += listBlock('أصناف جديدة', plan.add.map(function (s) {
      return '<div class="row"><div><b>' + esc2(s.name) + '</b><small>' + esc2(s.cat) + ' · ' + esc2(money(s.price)) + ' ج</small></div></div>';
    }));
    h += '<div class="actions" style="margin-top:18px"><button onclick="priceSyncApply()">تطبيق التحديث</button>' +
      '<button class="alt" onclick="priceSyncCancel()">إلغاء</button></div>';
    return h;
  }

  function listBlock(title, rows) {
    if (!rows.length) return '';
    return '<h3 style="margin-top:18px">' + esc2(title) + ' (' + rows.length + ')</h3>' +
      '<div style="max-height:320px;overflow:auto">' + rows.join('') + '</div>';
  }

  function conflictList(plan) {
    var h = '';
    if (plan.conflict.length) {
      h += '<h3 style="margin-top:18px">تعارض في الاسم (' + plan.conflict.length + ')</h3>';
      plan.conflict.forEach(function (c, n) {
        h += '<div class="row" style="flex-wrap:wrap"><div style="flex:1 1 100%">' +
          '<b>الكود ' + esc2(c.local.id) + '</b>' +
          '<small>عندك: ' + esc2(c.local.name) + ' · ' + esc2(money(c.local.price)) + ' ج</small>' +
          '<small>السيرفر: ' + esc2(c.server.name) + ' · ' + esc2(money(c.server.price)) + ' ج</small></div>' +
          '<div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-start">' +
          '<button class="alt" id="cc' + n + 'a" onclick="priceSyncChoice(\'c' + n + '\',\'same\')">نفس الصنف</button>' +
          '<button class="alt" id="cc' + n + 'b" onclick="priceSyncChoice(\'c' + n + '\',\'different\')">مش نفس الصنف</button>' +
          '<button class="alt" id="cc' + n + 'c" onclick="priceSyncChoice(\'c' + n + '\',\'recode\')">غيّر الكود</button>' +
          '</div></div>';
      });
    }
    if (plan.twin.length) {
      h += '<h3 style="margin-top:18px">اسم واحد بكود مختلف (' + plan.twin.length + ')</h3>';
      plan.twin.forEach(function (t, n) {
        h += '<div class="row" style="flex-wrap:wrap"><div style="flex:1 1 100%">' +
          '<b>' + esc2(t.server.name) + '</b>' +
          '<small>عندك بكود ' + esc2(t.local.id) + ' · ' + esc2(money(t.local.price)) + ' ج</small>' +
          '<small>السيرفر بكود ' + esc2(t.server.id) + ' · ' + esc2(money(t.server.price)) + ' ج</small></div>' +
          '<div style="display:flex;gap:6px;flex-wrap:wrap;justify-content:flex-start">' +
          '<button class="alt" id="ct' + n + 'a" onclick="priceSyncChoice(\'t' + n + '\',\'same\')">ده نفس الصنف</button>' +
          '<button class="alt" id="ct' + n + 'b" onclick="priceSyncChoice(\'t' + n + '\',\'different\')">صنف مختلف</button>' +
          '</div></div>';
      });
    }
    return h;
  }

  window.priceSyncChoice = function (key, value) {
    choices[key] = value;
    var n = key.slice(1);
    var prefix = key.charAt(0) === 'c' ? 'cc' : 'ct';
    var letters = key.charAt(0) === 'c' ? ['a', 'b', 'c'] : ['a', 'b'];
    letters.forEach(function (L) {
      var b = $(prefix + n + L);
      if (b) b.className = 'alt';
    });
    var map = { same: 'a', different: 'b', recode: 'c' };
    var btn = $(prefix + n + map[value]);
    if (btn) btn.className = '';
    toast(value === 'same' ? 'هيتاخد اسم وسعر السيرفر' : (value === 'recode' ? 'هيتغير كود صنفك ويفضل محلي' : 'هيفضل زي ما هو ومش هيتسأل تاني'), 2600);
  };

  window.priceSyncApply = async function () {
    if (!lastPlan) return;
    var total = lastPlan.conflict.length + lastPlan.twin.length;
    var answered = 0;
    for (var k in choices) if (choices[k]) answered++;
    if (answered < total) { toast('اختار في كل تعارض الأول'); return; }
    try {
      var res = applyPlan(lastPlan, choices);
      var st = state();
      st.appliedV = lastServer ? lastServer.v : st.appliedV;
      st.serverV = lastServer ? lastServer.v : st.serverV;
      st.serverAt = lastServer ? lastServer.updatedAt : st.serverAt;
      saveState(st);
      lastPlan = null;
      render();
      updateBell();
      msg('psMsg', '<p class="notice">تم تحديث الأسعار: ' + res.changed + ' سعر اتغير · ' + res.added + ' صنف جديد' +
        (res.recoded ? ' · ' + res.recoded + ' صنف اتغيّر كوده' : '') +
        '.<br>الكشوف المحفوظة والمسودة زي ما هي.</p>');
      try { if (typeof savedUI === 'function') savedUI(); } catch (e) {}
      try { if (typeof catalogUI === 'function') catalogUI(); } catch (e) {}
    } catch (e) {
      msg('psMsg', '<p class="notice">' + esc2(errText(e)) + '</p>');
    }
  };

  window.priceSyncMark = function () {
    var st = state();
    st.appliedV = lastServer ? lastServer.v : st.appliedV;
    saveState(st);
    msg('psMsg', '<p class="notice">تمام — سجّلنا إن نسختك على إصدار ' + esc2(st.appliedV || '') + '.</p>');
  };

  window.priceSyncCancel = function () { lastPlan = null; choices = {}; msg('psMsg', ''); render(); };

  window.priceSyncSignIn = async function () {
    var email = ($('psEmail') || {}).value || '';
    var pass = ($('psPass') || {}).value || '';
    if (!email || !pass) { msg('psAuthMsg', '<p class="notice">اكتب البريد وكلمة السر.</p>'); return; }
    msg('psAuthMsg', '<p class="hint">بيدخل…</p>');
    try {
      await signIn(email.trim(), pass);
      render();
      toast('تم الدخول');
    } catch (e) {
      msg('psAuthMsg', '<p class="notice">' + esc2(errText(e)) + '</p>');
    }
  };

  window.priceSyncSignOut = function () { signOut(); render(); toast('خرجت'); };

  window.priceSyncPublish = async function () {
    var box = 'psPubMsg';
    msg(box, '<p class="hint">بيقرا السيرفر…</p>');
    try {
      var token = await idToken();
      if (!token) { render(); return; }
      var doc = await pull();
      var plan = compare(catalog(), doc ? doc.items : []);
      var payload = JSON.stringify({ format: 'enjaz-prices-server', v: 1, catalog: pricesOnlyCatalog(catalog()) });
      var newV = (doc ? doc.v : 0) + 1;
      var appVc = Number(($('psAppVc') || {}).value || 0) || 0;
      var appVn = String(($('psAppVn') || {}).value || '').trim();
      var apkUrl = String(($('psApkUrl') || {}).value || '').trim();
      var appLine = (appVc > 0 && apkUrl)
        ? '<br>إصدار التطبيق: <b>' + esc2(appVn || appVc) + '</b> (كود ' + esc2(appVc) + ') — المستخدم هيشوف إشعار تحديث.'
        : '<br>مفيش إصدار تطبيق جديد هيتبعت.';
      msg(box, '<p class="notice">هتنشر إصدار <b>' + newV + '</b> فيه <b>' + catalog().length + '</b> صنف.<br>' +
        'مقارنة بالسيرفر: ' + esc2(summaryText(plan)) + appLine + '<br>' +
        'أي مستخدم هيلاقي التحديث ده في «فحص التحديثات».</p>' +
        '<div class="actions"><button onclick="priceSyncPublishGo(' + newV + ')">نشر إصدار ' + newV + '</button>' +
        '<button class="alt" onclick="document.getElementById(\'psPubMsg\').innerHTML=\'\'">إلغاء</button></div>');
    } catch (e) {
      msg(box, '<p class="notice">' + esc2(errText(e)) + '</p>');
    }
  };

  window.priceSyncPublishGo = async function (newV) {
    var box = 'psPubMsg';
    msg(box, '<p class="hint">بينشر…</p>');
    try {
      var token = await idToken();
      if (!token) { render(); return; }
      var payload = JSON.stringify({ format: 'enjaz-prices-server', v: 1, catalog: pricesOnlyCatalog(catalog()) });
      var at = new Date().toISOString();
      var fields = {
        v: { integerValue: String(newV) },
        updatedAt: { stringValue: at },
        payload: { stringValue: payload }
      };
      var mask = '&updateMask.fieldPaths=v&updateMask.fieldPaths=updatedAt&updateMask.fieldPaths=payload';
      var appVc = Number(($('psAppVc') || {}).value || 0) || 0;
      var appVn = String(($('psAppVn') || {}).value || '').trim();
      var apkUrl = String(($('psApkUrl') || {}).value || '').trim();
      if (appVc > 0) { fields.appVc = { integerValue: String(appVc) }; mask += '&updateMask.fieldPaths=appVc'; }
      if (appVn) { fields.appVn = { stringValue: appVn }; mask += '&updateMask.fieldPaths=appVn'; }
      if (apkUrl) { fields.apkUrl = { stringValue: apkUrl }; mask += '&updateMask.fieldPaths=apkUrl'; }
      var body = JSON.stringify({ fields: fields });
      var url = docUrl() + mask;
      var r = await http('PATCH', url, body, token);
      if (r.code !== 200) {
        if (r.code === 403) throw new Error('النشر مرفوض: الحساب ده مش حساب الناشر');
        throw new Error('http_' + r.code);
      }
      var st = state();
      st.serverV = newV; st.serverAt = at; st.appliedV = newV; st.checkedAt = at;
      if (appVc > 0) st.appVc = appVc;
      if (appVn) st.appVn = appVn;
      if (apkUrl) st.apkUrl = apkUrl;
      saveState(st);
      msg(box, '<p class="notice">تم النشر — إصدار ' + newV + ' فيه ' + catalog().length + ' صنف.</p>');
      toast('تم النشر');
    } catch (e) {
      msg(box, '<p class="notice">' + esc2(errText(e)) + '</p>');
    }
  };

  // ---------- زر القائمة ----------

  // الشاشة بتتسجل في سجل الشاشات الواحد؛ show() هي اللي بتخفي وتظهر وتظبط التبويب.
  if (typeof registerScreen === 'function') {
    registerScreen({ id: 'priceSync', label: 'الأسعار من السيرفر', icon: 'catalog', menu: true, render: function () { render(); } });
  }

  // ---------- إشعارات جوه التطبيق + تحديث التطبيق نفسه ----------

  function curVc() {
    try { return (window.Enjaz && typeof Enjaz.appVersionCode === 'function') ? Enjaz.appVersionCode() : 0; } catch (e) { return 0; }
  }
  function curVn() {
    try { return (window.Enjaz && typeof Enjaz.appVersionName === 'function') ? Enjaz.appVersionName() : ''; } catch (e) { return ''; }
  }

  function closeDlg() { var o = document.getElementById('psDialog'); if (o && o.parentNode) o.parentNode.removeChild(o); }

  // زرار الرجوع في أندرويد كان بيفتح حوار الخروج من غير ما يقفل حوار التنبيهات،
  // فالحوار كان بيفضل فوق الشاشة. دلوقتي الرجوع يقفل الحوار الأول.
  var _back = window.handleAndroidBack;
  window.handleAndroidBack = function () {
    if (document.getElementById('psDialog')) { closeDlg(); return true; }
    if (typeof _back === 'function') return _back();
    if (typeof requestExit === 'function') { requestExit(); return true; }
    return false;
  };

  function dlg(title, html, buttons) {
    closeDlg();
    var o = document.createElement('div');
    o.id = 'psDialog';
    o.setAttribute('style', 'position:fixed;left:0;right:0;top:0;bottom:0;background:rgba(0,0,0,.45);z-index:99999;display:flex;align-items:center;justify-content:center;padding:18px');
    var btns = buttons.map(function (b, i) {
      return '<button data-i="' + i + '"' + (b.alt ? ' class="alt"' : '') + '>' + esc2(b.label) + '</button>';
    }).join('');
    o.innerHTML = '<div style="background:#fff;border-radius:16px;max-width:430px;width:100%;padding:18px 18px 14px;box-shadow:0 18px 44px rgba(0,0,0,.28);direction:rtl;text-align:right">' +
      '<h2 style="margin:0 0 10px;font-size:19px">' + esc2(title) + '</h2>' +
      '<div style="font-size:15px;line-height:1.8">' + html + '</div>' +
      '<div style="display:flex;gap:8px;margin-top:16px;flex-wrap:wrap">' + btns + '</div></div>';
    document.body.appendChild(o);
    Array.prototype.forEach.call(o.querySelectorAll('button[data-i]'), function (el) {
      el.onclick = function () {
        var i = Number(el.getAttribute('data-i'));
        var b = buttons[i];
        if (b && typeof b.go === 'function') b.go();
      };
    });
    return o;
  }

  function pricesDialog(doc) {
    dlg('فيه تحديث أسعار',
      '<p>الإصدار <b>' + esc2(doc.v) + '</b> · ' + esc2(fmtAt(doc.updatedAt)) + '</p>' +
      '<p>التحديث بيجيب الأسعار والأسماء بس — مفيش بيانات مرضى.</p>',
      [{ label: 'تحديث الأسعار', go: function () { closeDlg(); openScreen(); window.priceSyncCheck(); } },
       { label: 'لاحقًا', alt: true, go: closeDlg }]);
  }

  function appUpdateDialog(doc) {
    dlg('فيه إصدار جديد ' + (doc.appVn || doc.appVc),
      '<p>النسخة اللي عندك: <b>' + esc2(curVn() || curVc()) + '</b>، والجديد: <b>' + esc2(doc.appVn || doc.appVc) + '</b>.</p>' +
      '<p>دوس «تنزيل» — بياناتك بتفضل زي ما هي.</p>',
      [{ label: 'تنزيل', go: function () { closeDlg(); startApkDownload(doc.apkUrl, doc.appVn || ('v' + doc.appVc)); } },
       { label: 'لاحقًا', alt: true, go: closeDlg }]);
  }

  window.__apkDone = function (id, path) {
    dlg('التحديث اتحمّل',
      '<p>دوس «تثبيت» وهيفتح مثبّت أندرويد. بعد التثبيت بياناتك وأسعارك هتفضل زي ما هي.</p>',
      [{ label: 'تثبيت', go: function () { closeDlg(); try { Enjaz.installApk('i1', path); } catch (e) { toast('تعذر فتح المثبّت'); } } },
       { label: 'لاحقًا', alt: true, go: closeDlg }]);
  };
  window.__apkFail = function (id, m) {
    dlg('التحميل ماكملش', '<p>' + esc2(m === 'http_403' ? 'اللينك مش متاح للتحميل المباشر. جرّب تاني أو حمّله من المتصفح.' : ('تعذر تحميل التحديث (' + esc2(m) + ').')) + '</p>',
      [{ label: 'تمام', go: closeDlg }]);
  };
  window.__apkNeedPermission = function () {
    dlg('اسمح بالتثبيت',
      '<p>فعّل «السماح من هذا المصدر» وجرّب تاني.</p>',
      [{ label: 'تمام', go: closeDlg }]);
  };

  function startApkDownload(url, name) {
    if (!window.Enjaz || typeof Enjaz.downloadApk !== 'function') { toast('التحميل جوه التطبيق مش متاح في النسخة دي'); return; }
    dlg('بينزّل التحديث', '<p id="psDlMsg">بيبدأ التحميل…</p>', [{ label: 'إلغاء', alt: true, go: closeDlg }]);
    try { Enjaz.downloadApk('d1', url); }
    catch (e) { msg('psDlMsg', '<p class="notice">تعذر بدء التحميل.</p>'); }
  }

  // ---------- جرس التنبيهات في الهيدر ----------

  function arNum(n) {
    return String(n).replace(/[0-9]/g, function (d) { return '٠١٢٣٤٥٦٧٨٩'.charAt(Number(d)); });
  }

  function pendingItems() {
    var st = state();
    var out = [];
    if (st.serverV && st.serverV > (st.appliedV || 0)) out.push({ kind: 'prices', v: st.serverV });
    if (st.appVc && st.appVc > curVc() && st.apkUrl) out.push({ kind: 'app', vc: st.appVc, vn: st.appVn, url: st.apkUrl });
    return out;
  }

  function updateBell() {
    var b = document.getElementById('psBell');
    if (!b) return;
    var n = pendingItems().length;
    var c = document.getElementById('psBellCount');
    if (c) { c.textContent = n > 9 ? '٩+' : (n > 0 ? arNum(n) : ''); c.hidden = n === 0; }
    b.hidden = false;
  }

  function installBell() {
    if (document.getElementById('psBell')) return;
    var head = document.querySelector('header');
    if (!head) return;
    var css = document.createElement('style');
    css.textContent =
      '@media screen{header{direction:ltr}header .brand{direction:rtl}}' +
      '#psBell{position:absolute;top:10px;left:74px;transform:translateY(-50%);z-index:3;background:#ffffff1f;border:1px solid #ffffff59;border-radius:10px;width:40px;height:34px;padding:0;display:flex;align-items:center;justify-content:center;color:#fff}' +
      '#psBell[hidden]{display:none}' +
      '#psBell svg{width:20px;height:20px;display:block}' +
      '#psBellCount[hidden]{display:none!important}#psBellCount{position:absolute;top:-5px;left:-5px;min-width:18px;height:18px;border-radius:9px;background:#e0492f;color:#fff;font:bold 11px ArabicPrint,Arial,sans-serif;display:flex;align-items:center;justify-content:center;padding:0 4px;box-sizing:border-box}' +
      '@media screen and (max-width:360px){#psBell{width:34px;height:30px;border-radius:9px}#psBell svg{width:17px;height:17px}#psBellCount{min-width:16px;height:16px;font-size:10px}}' +
      '@media print{#psBell{display:none!important}}';
    head.appendChild(css);
    var b = document.createElement('button');
    b.id = 'psBell';
    b.className = 'no-print';
    b.setAttribute('aria-label', 'التنبيهات');
    b.hidden = true;
    b.innerHTML = '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M18 8a6 6 0 1 0-12 0c0 7-3 8-3 8h18s-3-1-3-8"/><path d="M13.7 21a2 2 0 0 1-3.4 0"/></svg><span id="psBellCount">٠</span>';
    b.onclick = function () { window.priceSyncBell(); };
    head.appendChild(b);
    placeBell();
    try {
      window.addEventListener('resize', placeBell);
      window.addEventListener('orientationchange', placeBell);
      if (window.visualViewport) window.visualViewport.addEventListener('resize', placeBell);
      window.addEventListener('load', placeBell);
      setTimeout(placeBell, 60); setTimeout(placeBell, 400); setTimeout(placeBell, 1200);
    } catch (e) {}
    updateBell();
  }

  // الجرس جنب زرار «خروج» على شمال الهيدر، والشعار في النص لوحده.
  function placeBell() {
    var b = document.getElementById('psBell');
    var head = document.querySelector('header');
    if (!b || !head) return;
    var ex = head.querySelector('.exit-button');
    var hr = head.getBoundingClientRect();
    if (ex) {
      var r = ex.getBoundingClientRect();
      if (!r.height) return;
      b.style.left = Math.round(r.right - hr.left + 8) + 'px';
      b.style.top = Math.round(r.top - hr.top + r.height / 2) + 'px';
    }
  }

  window.priceSyncBell = function () {
    var items = pendingItems();
    if (!items.length) {
      dlg('مفيش جديد', '<p>مفيش تحديث أسعار ولا إصدار جديد دلوقتي.</p>', [{ label: 'تمام', go: closeDlg }]);
      return;
    }
    var html = items.map(function (it) {
      if (it.kind === 'prices') {
        return '<div class="row" style="align-items:flex-start"><div><b>تحديث أسعار — إصدار ' + esc2(arNum(it.v)) + '</b>' +
          '<small>أسعار وأسماء الأصناف بس</small></div>' +
          '<button onclick="priceSyncFromBell()">تحديث</button></div>';
      }
      return '<div class="row" style="align-items:flex-start"><div><b>إصدار جديد ' + esc2(it.vn || arNum(it.vc)) + '</b>' +
        '<small>تحميل وتثبيت اختياري</small></div>' +
        '<button onclick="priceSyncAppFromBell()">تنزيل</button></div>';
    }).join('');
    dlg('التنبيهات', html, [{ label: 'إغلاق', alt: true, go: closeDlg }]);
  };

  window.priceSyncFromBell = function () { closeDlg(); openScreen(); window.priceSyncCheck(); };
  window.priceSyncAppFromBell = function () {
    var st = state();
    closeDlg();
    if (st.apkUrl) startApkDownload(st.apkUrl, st.appVn || ('v' + st.appVc));
    else toast('مفيش لينك تحديث');
  };

  var startupDone = false;
  async function startupCheck() {
    if (startupDone || !configured()) return;
    startupDone = true;
    try {
      var doc = await pull();
      if (!doc) return;
      var st = state();
      st.serverV = doc.v; st.serverAt = doc.updatedAt; st.checkedAt = new Date().toISOString();
      if (doc.appVc) st.appVc = doc.appVc;
      if (doc.appVn) st.appVn = doc.appVn;
      if (doc.apkUrl) st.apkUrl = doc.apkUrl;
      saveState(st);
      var needApp = doc.appVc && doc.appVc > curVc() && doc.apkUrl;
      updateBell();
      if (needApp) { appUpdateDialog(doc); return; }
      if (doc.v > (st.appliedV || 0)) pricesDialog(doc);
    } catch (e) { updateBell(); }
  }

  document.addEventListener('DOMContentLoaded', function () {
    screenEl();
    installBell();
    updateBell();
    setTimeout(startupCheck, 1800);
  });
})();
