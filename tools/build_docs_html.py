#!/usr/bin/env python3
"""Build every standalone HTML guide from its source, using one shared design system.

Outputs (all fully offline: inline CSS, inline JS, embedded font, no network access):
  docs/Manual.html        trilingual manual (Kurdish Sorani, Persian, English)
                          source: docs/src/manual.body.html
  docs/html/README.html   single-language page built from README.md
  docs/html/SETUP.html    single-language page built from docs/SETUP.md
  docs/html/USER_GUIDE_FA.html  Persian end-user guide built from docs/USER_GUIDE_FA.md

Shared assets live in tools/assets/ (design.css, manual.js, Vazirmatn-subset.woff2).

Usage (from the project root):
    python3 tools/build_docs_html.py

Dependency on Ubuntu: sudo apt install -y python3-markdown
"""
import base64
import pathlib
import string
import sys

try:
    import markdown
except ImportError:
    sys.exit("Missing dependency. Run: sudo apt install -y python3-markdown")

ROOT = pathlib.Path(__file__).resolve().parent.parent
ASSETS = ROOT / "tools" / "assets"

# Strict offline policy: no network, only inline styles/scripts and data: fonts/images.
CSP = ("default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; "
       "font-src data:; img-src data:; base-uri 'none'; form-action 'none'")

# (source markdown, output html, text direction, language code)
MD_TARGETS = [
    ("README.md", "docs/html/README.html", "ltr", "en"),
    ("docs/SETUP.md", "docs/html/SETUP.html", "rtl", "fa"),
    ("docs/USER_GUIDE_FA.md", "docs/html/USER_GUIDE_FA.html", "rtl", "fa"),
]

THEME_LABELS = {
    "en": ("Auto", "Light", "Dark"),
    "fa": ("خودکار", "روشن", "تیره"),
}

# Early script: applies the saved theme/language before first paint to avoid a flash.
EARLY_JS = (
    "(function(){try{var s=JSON.parse(localStorage.getItem('chpa-manual-v1')||'{}');"
    "var m=s&&s.theme;var d=window.matchMedia&&window.matchMedia('(prefers-color-scheme: dark)').matches;"
    "var r=document.documentElement;r.setAttribute('data-theme',(m==='light'||m==='dark')?m:(d?'dark':'light'));"
    "var L={fa:'rtl',ckb:'rtl',en:'ltr'};if(s&&L[s.lang]&&r.hasAttribute('data-lang')){"
    "r.setAttribute('data-lang',s.lang);r.setAttribute('lang',s.lang);r.setAttribute('dir',L[s.lang]);}"
    "}catch(e){}})();"
)

# Minimal theme-only script for the Markdown pages.
PAGE_JS = """(function(){'use strict';var KEY='chpa-manual-v1',root=document.documentElement;
var st={};try{st=JSON.parse(localStorage.getItem(KEY)||'{}')||{}}catch(e){}
var mq=window.matchMedia?matchMedia('(prefers-color-scheme: dark)'):null;
var mode=(st.theme==='light'||st.theme==='dark')?st.theme:'auto';
var btns=[].slice.call(document.querySelectorAll('[data-theme-btn]'));
function apply(){root.setAttribute('data-theme',mode==='auto'?((mq&&mq.matches)?'dark':'light'):mode);
btns.forEach(function(b){b.setAttribute('aria-pressed',String(b.getAttribute('data-theme-btn')===mode))})}
btns.forEach(function(b){b.addEventListener('click',function(){mode=b.getAttribute('data-theme-btn');st.theme=mode;
try{localStorage.setItem(KEY,JSON.stringify(st))}catch(e){}apply()})});
if(mq&&mq.addEventListener){mq.addEventListener('change',function(){if(mode==='auto')apply()})}apply();})();"""

LOGO_SVG = ('<svg viewBox="0 0 100 100"><path d="M20 20h60a8 8 0 0 1 8 8v32a8 8 0 0 1-8 8H48L30 86V68H20a8 8 0 0 1-8-8V28a8 8 0 0 1 8-8Z" fill="#fff"/></svg>')


def font_face() -> str:
    """Return the @font-face rule with the font embedded as base64."""
    data = base64.b64encode((ASSETS / "Vazirmatn-subset.woff2").read_bytes()).decode("ascii")
    return ('@font-face{font-family:"Vazirmatn";font-weight:100 900;font-style:normal;font-display:swap;'
            f'src:url(data:font/woff2;base64,{data}) format("woff2")}}')


def shared_css() -> str:
    """Return the design-system CSS with the embedded font filled in."""
    return (ASSETS / "design.css").read_text(encoding="utf-8").replace("/*__FONT_FACE__*/", font_face())


MANUAL_TEMPLATE = string.Template("""<!DOCTYPE html>
<html lang="fa" dir="rtl" data-lang="fa">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta http-equiv="Content-Security-Policy" content="$csp">
<meta name="color-scheme" content="light dark">
<title>chpa</title>
<style>
$css
</style>
<script>$early</script>
</head>
<body>
<a class="skip" href="#main" data-i18n="skip">پرش به محتوا</a>

<header class="topbar">
  <button id="menuBtn" type="button" data-i18n-attr="aria-label:menu_open" aria-label="باز کردن فهرست" aria-controls="sidebar" aria-expanded="false">☰</button>
  <b>chpa</b>
  <button id="themeQuick" type="button" data-i18n-attr="aria-label:theme_quick" aria-label="تغییر تم">◐</button>
</header>
<div id="scrim" class="scrim"></div>

<div class="layout">
<aside id="sidebar" class="sidebar">
  <div class="brand">
    <div class="logo" aria-hidden="true">$logo</div>
    <div><b>chpa</b><small data-i18n="brand_sub">راهنمای ساخت و نگهداری</small></div>
  </div>
  <div class="search">
    <input id="q" type="search" data-i18n-attr="placeholder:search_ph;aria-label:search_ph" placeholder="جستجو در فهرست…" aria-label="جستجو در فهرست" autocomplete="off">
    <kbd aria-hidden="true">/</kbd>
  </div>
  <nav id="toc" class="toc" data-i18n-attr="aria-label:toc_label" aria-label="بخش‌ها"></nav>
  <div class="seg c3" role="group" data-i18n-attr="aria-label:lang_label" aria-label="زبان">
    <button type="button" data-lang-btn="ckb" lang="ckb">کوردی</button>
    <button type="button" data-lang-btn="fa" lang="fa">فارسی</button>
    <button type="button" data-lang-btn="en" lang="en">English</button>
  </div>
  <div class="theme" role="group" data-i18n-attr="aria-label:theme_label" aria-label="تم">
    <button type="button" data-theme-btn="auto" data-i18n="auto">خودکار</button>
    <button type="button" data-theme-btn="light" data-i18n="light">روشن</button>
    <button type="button" data-theme-btn="dark" data-i18n="dark">تیره</button>
  </div>
  <div class="sfoot" data-i18n="sfoot">مرحلهٔ ۰</div>
</aside>

<main id="main"><div class="page">
$body
</div></main>
</div>
<script>
$js
</script>
</body>
</html>
""")

PAGE_TEMPLATE = string.Template("""<!DOCTYPE html>
<html lang="$lang" dir="$dir">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover">
<meta http-equiv="Content-Security-Policy" content="$csp">
<meta name="color-scheme" content="light dark">
<title>$title</title>
<style>
$css
</style>
<script>$early</script>
</head>
<body>
<main><div class="page md-body">
<div class="md-head">
  <b>chpa</b>
  <div class="theme" role="group" aria-label="Theme">
    <button type="button" data-theme-btn="auto">$t_auto</button>
    <button type="button" data-theme-btn="light">$t_light</button>
    <button type="button" data-theme-btn="dark">$t_dark</button>
  </div>
</div>
$body
</div></main>
<script>$js</script>
</body>
</html>
""")


def build_manual() -> None:
    """Assemble the trilingual manual from its body source and the shared assets."""
    body = (ROOT / "docs/src/manual.body.html").read_text(encoding="utf-8")
    out = MANUAL_TEMPLATE.substitute(
        csp=CSP, css=shared_css(), early=EARLY_JS, logo=LOGO_SVG, body=body,
        js=(ASSETS / "manual.js").read_text(encoding="utf-8"),
    )
    (ROOT / "docs/Manual.html").write_text(out, encoding="utf-8")
    print("built docs/Manual.html")


def build_page(src: str, dst: str, direction: str, lang: str) -> None:
    """Convert one Markdown file into a standalone page using the shared design."""
    text = (ROOT / src).read_text(encoding="utf-8")
    body = markdown.markdown(text, extensions=["fenced_code", "tables"])
    title = text.splitlines()[0].lstrip("# ").strip()
    auto, light, dark = THEME_LABELS[lang]
    out = PAGE_TEMPLATE.substitute(
        lang=lang, dir=direction, csp=CSP, css=shared_css(), early=EARLY_JS, title=title,
        t_auto=auto, t_light=light, t_dark=dark, body=body, js=PAGE_JS,
    )
    (ROOT / dst).write_text(out, encoding="utf-8")
    print(f"built {dst}")


if __name__ == "__main__":
    build_manual()
    for target in MD_TARGETS:
        build_page(*target)
