/* Manual runtime: language, theme, table of contents, search, code copy and checklists.
 * Works offline, uses no network access and stores only small UI preferences in localStorage. */
(function () {
  'use strict';

  var KEY = 'chpa-manual-v1';
  var LANGS = { fa: 'rtl', ckb: 'rtl', en: 'ltr' };
  var DIGITS = { fa: '۰۱۲۳۴۵۶۷۸۹', ckb: '٠١٢٣٤٥٦٧٨٩', en: '0123456789' };

  /* UI strings that live outside the content blocks. Content itself uses data-l="xx" blocks. */
  var T = {
    skip:        { fa: 'پرش به محتوا', ckb: 'بازدان بۆ ناوەڕۆک', en: 'Skip to content' },
    menu_open:   { fa: 'باز کردن فهرست', ckb: 'کردنەوەی لیست', en: 'Open the menu' },
    theme_quick: { fa: 'تغییر تم', ckb: 'گۆڕینی ڕووکار', en: 'Change theme' },
    brand_sub:   { fa: 'راهنمای ساخت و نگهداری', ckb: 'ڕێنمایی دروستکردن و پاراستن', en: 'Build and maintenance guide' },
    search_ph:   { fa: 'جستجو در فهرست…', ckb: 'گەڕان لە لیست…', en: 'Search the contents…' },
    toc_label:   { fa: 'بخش‌ها', ckb: 'بەشەکان', en: 'Sections' },
    theme_label: { fa: 'تم', ckb: 'ڕووکار', en: 'Theme' },
    lang_label:  { fa: 'زبان', ckb: 'زمان', en: 'Language' },
    auto:        { fa: 'خودکار', ckb: 'خۆکار', en: 'Auto' },
    light:       { fa: 'روشن', ckb: 'ڕووناک', en: 'Light' },
    dark:        { fa: 'تیره', ckb: 'تاریک', en: 'Dark' },
    sfoot:       { fa: 'مرحلهٔ ۴c-1 · مستندات همراه کد به‌روز می‌شوند', ckb: 'قۆناغی ٤c-1 · بەڵگەکان لەگەڵ کۆد نوێ دەکرێنەوە', en: 'Step 4c-1 · docs are updated together with the code' },
    copy:        { fa: 'کپی', ckb: 'کۆپی', en: 'Copy' },
    copied:      { fa: 'کپی شد ✓', ckb: 'کۆپی کرا ✓', en: 'Copied ✓' },
    failed:      { fa: 'کپی نشد', ckb: 'کۆپی نەکرا', en: 'Copy failed' },
    copy_label:  { fa: 'کپی کردن این بلوک کد', ckb: 'کۆپیکردنی ئەم بلۆکی کۆدە', en: 'Copy this code block' },
    reset:       { fa: 'پاک کردن', ckb: 'سڕینەوە', en: 'Clear' },
    of:          { fa: 'از', ckb: 'لە', en: 'of' },
    doc_title:   { fa: 'راهنمای chpa', ckb: 'ڕێنمایی chpa', en: 'chpa manual' }
  };

  var root = document.documentElement;

  function load() {
    try { var o = JSON.parse(localStorage.getItem(KEY) || '{}'); return (o && typeof o === 'object') ? o : {}; }
    catch (e) { return {}; }
  }
  var state = load();
  if (!state.checks || typeof state.checks !== 'object') { state.checks = {}; }
  function save() { try { localStorage.setItem(KEY, JSON.stringify(state)); } catch (e) { /* storage may be blocked */ } }

  var lang = 'fa';
  function digits(n) { var d = DIGITS[lang]; return String(n).replace(/\d/g, function (c) { return d.charAt(+c); }); }
  function tr(key) { return (T[key] && T[key][lang]) || ''; }

  /* ---------- theme ---------- */
  var mq = window.matchMedia ? window.matchMedia('(prefers-color-scheme: dark)') : null;
  var mode = (state.theme === 'light' || state.theme === 'dark') ? state.theme : 'auto';
  var themeBtns = [].slice.call(document.querySelectorAll('[data-theme-btn]'));
  function resolve(m) { return (m === 'light' || m === 'dark') ? m : ((mq && mq.matches) ? 'dark' : 'light'); }
  function applyTheme() {
    root.setAttribute('data-theme', resolve(mode));
    themeBtns.forEach(function (b) { b.setAttribute('aria-pressed', String(b.getAttribute('data-theme-btn') === mode)); });
  }
  function setMode(m) { mode = m; state.theme = m; save(); applyTheme(); }
  themeBtns.forEach(function (b) { b.addEventListener('click', function () { setMode(b.getAttribute('data-theme-btn')); }); });
  var quick = document.getElementById('themeQuick');
  if (quick) { quick.addEventListener('click', function () { setMode(mode === 'auto' ? 'light' : (mode === 'light' ? 'dark' : 'auto')); }); }
  if (mq) {
    var onMq = function () { if (mode === 'auto') { applyTheme(); } };
    if (mq.addEventListener) { mq.addEventListener('change', onMq); } else if (mq.addListener) { mq.addListener(onMq); }
  }
  applyTheme();

  /* ---------- sections, numbering and table of contents ---------- */
  var sections = [].slice.call(document.querySelectorAll('main section[data-title-en]'));
  var toc = document.getElementById('toc');
  var links = [];
  var numEls = [];

  sections.forEach(function (sec, i) {
    [].slice.call(sec.querySelectorAll(':scope > h2')).forEach(function (h2) {
      var b = document.createElement('span');
      b.className = 'n'; b.setAttribute('data-idx', String(i + 1));
      h2.insertBefore(b, h2.firstChild); numEls.push(b);
    });
  });

  function buildToc() {
    if (!toc) { return; }
    toc.textContent = '';
    links = [];
    var lastGroup = null, groupEl = null;
    sections.forEach(function (sec, i) {
      var g = sec.getAttribute('data-group-' + lang) || '';
      if (g !== lastGroup) {
        groupEl = document.createElement('div'); groupEl.className = 'grp'; groupEl.textContent = g;
        toc.appendChild(groupEl); lastGroup = g;
      }
      var a = document.createElement('a'); a.href = '#' + sec.id;
      var n = document.createElement('span'); n.className = 'n'; n.textContent = digits(i + 1);
      var t = document.createElement('span'); t.textContent = sec.getAttribute('data-title-' + lang) || '';
      a.appendChild(n); a.appendChild(t);
      a._key = ['en', 'fa', 'ckb'].map(function (l) { return sec.getAttribute('data-title-' + l) || ''; }).join(' ').toLowerCase()
        + ' ' + (sec.getAttribute('data-k') || '').toLowerCase();
      a._group = groupEl; a._sec = sec;
      toc.appendChild(a); links.push(a);
    });
    filter();
  }

  var q = document.getElementById('q');
  function filter() {
    var v = q ? (q.value || '').trim().toLowerCase() : '';
    links.forEach(function (a) { a.hidden = !!v && a._key.indexOf(v) === -1; });
    [].slice.call(toc.querySelectorAll('.grp')).forEach(function (g) {
      g.hidden = !links.some(function (a) { return a._group === g && !a.hidden; });
    });
    if (current) { setCurrent(current); }
  }
  if (q) { q.addEventListener('input', filter); }

  /* ---------- mobile drawer ---------- */
  var sidebar = document.getElementById('sidebar');
  var scrim = document.getElementById('scrim');
  var menuBtn = document.getElementById('menuBtn');
  function isMobile() { return window.matchMedia && window.matchMedia('(max-width: 900px)').matches; }
  function openSidebar() {
    if (!isMobile() || !sidebar) { return; }
    sidebar.classList.add('open'); scrim.classList.add('open'); menuBtn.setAttribute('aria-expanded', 'true');
  }
  function closeSidebar() {
    if (!sidebar) { return; }
    sidebar.classList.remove('open'); scrim.classList.remove('open');
    if (menuBtn) { menuBtn.setAttribute('aria-expanded', 'false'); }
  }
  if (menuBtn) { menuBtn.addEventListener('click', function () { sidebar.classList.contains('open') ? closeSidebar() : openSidebar(); }); }
  if (scrim) { scrim.addEventListener('click', closeSidebar); }
  if (toc) { toc.addEventListener('click', function (e) { if (e.target.closest && e.target.closest('a')) { closeSidebar(); } }); }
  document.addEventListener('keydown', function (e) {
    var tag = (e.target && e.target.tagName) || '';
    if (e.key === '/' && tag !== 'INPUT' && tag !== 'TEXTAREA' && q) { e.preventDefault(); openSidebar(); q.focus(); }
    if (e.key === 'Escape') { closeSidebar(); }
  });

  /* ---------- highlight the current section ---------- */
  var current = null;
  function setCurrent(id) {
    current = id;
    links.forEach(function (a) {
      if (a.getAttribute('href') === '#' + id) { a.setAttribute('aria-current', 'true'); } else { a.removeAttribute('aria-current'); }
    });
  }
  if ('IntersectionObserver' in window) {
    var io = new IntersectionObserver(function (entries) {
      entries.forEach(function (en) { if (en.isIntersecting) { setCurrent(en.target.id); } });
    }, { rootMargin: '-15% 0px -75% 0px', threshold: 0 });
    sections.forEach(function (s) { io.observe(s); });
  }

  /* ---------- code blocks: comment colors, language tag, copy button ---------- */
  function colorize(code) {
    var lines = code.textContent.split('\n');
    code.textContent = '';
    lines.forEach(function (line, idx) {
      var m = /(^|\s)#.*$/.exec(line);
      if (m) {
        var start = m.index + (m[1] ? m[1].length : 0);
        code.appendChild(document.createTextNode(line.slice(0, start)));
        var sp = document.createElement('span'); sp.className = 'c'; sp.textContent = line.slice(start);
        code.appendChild(sp);
      } else {
        code.appendChild(document.createTextNode(line));
      }
      if (idx < lines.length - 1) { code.appendChild(document.createTextNode('\n')); }
    });
  }
  function copyText(text, done) {
    function fallback() {
      var ta = document.createElement('textarea'); ta.value = text; ta.setAttribute('readonly', '');
      ta.style.position = 'fixed'; ta.style.opacity = '0'; document.body.appendChild(ta); ta.select();
      var ok = false; try { ok = document.execCommand('copy'); } catch (e) { ok = false; }
      document.body.removeChild(ta); done(ok);
    }
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(function () { done(true); }, fallback);
    } else { fallback(); }
  }
  var copyBtns = [];
  [].slice.call(document.querySelectorAll('.codewrap')).forEach(function (wrap) {
    var pre = wrap.querySelector('pre'); if (!pre) { return; }
    var code = pre.querySelector('code') || pre;
    var l = pre.getAttribute('data-lang') || '';
    if (l === 'bash') { colorize(code); }
    if (l) { var tag = document.createElement('span'); tag.className = 'lang'; tag.textContent = l; wrap.appendChild(tag); }
    var btn = document.createElement('button'); btn.type = 'button'; btn.className = 'copy';
    btn.addEventListener('click', function () {
      copyText(code.textContent, function (ok) {
        btn.textContent = tr(ok ? 'copied' : 'failed');
        setTimeout(function () { btn.textContent = tr('copy'); }, 1600);
      });
    });
    wrap.appendChild(btn); copyBtns.push(btn);
  });

  /* ---------- checklists ---------- */
  var refreshers = [];
  [].slice.call(document.querySelectorAll('.cl')).forEach(function (cl) {
    var id = cl.getAttribute('data-cl');
    var inputs = [].slice.call(cl.querySelectorAll('input[type="checkbox"]'));
    var bar = cl.querySelector('.bar i'), count = cl.querySelector('.cl-count'), reset = cl.querySelector('.reset');
    function refresh() {
      var done = inputs.filter(function (i) { return i.checked; }).length;
      if (bar) { bar.style.width = (inputs.length ? Math.round(done * 100 / inputs.length) : 0) + '%'; }
      if (count) { count.textContent = digits(done) + ' ' + tr('of') + ' ' + digits(inputs.length); }
    }
    inputs.forEach(function (inp) {
      var k = id + ':' + inp.getAttribute('data-id');
      inp.checked = state.checks[k] === true;
      inp.addEventListener('change', function () {
        if (inp.checked) { state.checks[k] = true; } else { delete state.checks[k]; }
        save(); refresh();
      });
    });
    if (reset) {
      reset.addEventListener('click', function () {
        inputs.forEach(function (inp) { inp.checked = false; delete state.checks[id + ':' + inp.getAttribute('data-id')]; });
        save(); refresh();
      });
    }
    refreshers.push(refresh);
  });

  /* ---------- language ---------- */
  var langBtns = [].slice.call(document.querySelectorAll('[data-lang-btn]'));
  function applyI18n() {
    [].slice.call(document.querySelectorAll('[data-i18n]')).forEach(function (el) { el.textContent = tr(el.getAttribute('data-i18n')); });
    [].slice.call(document.querySelectorAll('[data-i18n-attr]')).forEach(function (el) {
      el.getAttribute('data-i18n-attr').split(';').forEach(function (pair) {
        var p = pair.split(':'); if (p.length === 2) { el.setAttribute(p[0], tr(p[1])); }
      });
    });
    copyBtns.forEach(function (b) { b.textContent = tr('copy'); b.setAttribute('aria-label', tr('copy_label')); });
    numEls.forEach(function (n) { n.textContent = digits(n.getAttribute('data-idx')); });
    refreshers.forEach(function (r) { r(); });
    document.title = tr('doc_title');
  }
  function setLang(l) {
    if (!LANGS[l]) { l = 'fa'; }
    lang = l;
    root.setAttribute('data-lang', l); root.setAttribute('lang', l); root.setAttribute('dir', LANGS[l]);
    langBtns.forEach(function (b) { b.setAttribute('aria-pressed', String(b.getAttribute('data-lang-btn') === l)); });
    state.lang = l; save();
    applyI18n(); buildToc();
    if (!current && sections.length) { setCurrent(sections[0].id); }
  }
  langBtns.forEach(function (b) { b.addEventListener('click', function () { setLang(b.getAttribute('data-lang-btn')); }); });

  var nav = (navigator.language || '').toLowerCase();
  var guess = nav.indexOf('fa') === 0 ? 'fa' : (nav.indexOf('ckb') === 0 || nav.indexOf('ku') === 0 ? 'ckb' : (nav.indexOf('en') === 0 ? 'en' : 'fa'));
  setLang(LANGS[state.lang] ? state.lang : guess);
})();
