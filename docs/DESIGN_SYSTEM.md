# Design System (v1)

One visual language for every guide and, from Step 1, for the Android app itself.
It comes from the reference manual supplied by the developer and is the single source
of truth for look and feel.

## Files

| File | Role |
|---|---|
| `tools/assets/design.css` | Tokens and components shared by all pages |
| `tools/assets/manual.js` | Language, theme, contents list, search, copy buttons, checklists |
| `tools/assets/Vazirmatn-subset.woff2` | Embedded font (covers Persian, Kurdish Sorani, Latin) |
| `docs/src/manual.body.html` | Content of `docs/Manual.html` (edit this, not the output) |
| `tools/build_docs_html.py` | Builds `docs/Manual.html` and `docs/html/*.html` |

Rebuild after any change: `python3 tools/build_docs_html.py`.
Vazirmatn is published under the SIL Open Font License; confirm the license text in its
repository before bundling the font in the app.

## Tokens

All colors are HSL custom properties at the top of `design.css`. To retheme, edit only the
`:root` (light) and `:root[data-theme="dark"]` blocks.

| Token | Light | Dark |
|---|---|---|
| `--bg` | hsl(214,60%,97%) | hsl(236,42%,6%) |
| `--surface` | hsl(0,0%,100%) | hsl(232,30%,12%) |
| `--text` | hsl(230,46%,13%) | hsl(228,40%,94%) |
| `--accent` | hsl(24,95%,44%) | hsl(34,100%,60%) |
| `--ok` / `--warn` / `--bad` / `--info` | greens, ambers, reds, blues | lighter variants |

Radii: 12 to 28 px (cards 20, hero 28). Body text: 16 px with 1.95 line height.
Font: Vazirmatn, then Tahoma and system fonts.

## Components

`hero`, `card` and `grid2`, `callout` (`note`, `ok`, `warn`, `bad`), `ol.steps` with `.st`
blocks, `codewrap` with `pre[data-lang]`, `.cl` checklist (progress saved in the browser),
`.flow` diagram, `.tw` table wrapper, `.badge`, `.tag`.

## Rules

1. **Three languages everywhere.** Each text block exists as `data-l="en"`, `data-l="fa"`
   and `data-l="ckb"`. Never ship a page with a missing language.
2. **Logical CSS only** (`inline-start`, `margin-inline`, `text-align:start`) so RTL and LTR
   both work. Code is always left to right.
3. **Offline and tracker-free.** The Content Security Policy blocks all network access.
   No external fonts, scripts or images.
4. Every section needs `id`, `data-title-en|fa|ckb` and `data-group-en|fa|ckb`; the contents
   list and search are generated from them.
5. Keep comments in code and CSS in English.

## For the Android app (Step 1 onward)

Map the HSL tokens to a Material 3 `ColorScheme` (light and dark), use Vazirmatn as the
app typeface, and keep the same radii and spacing. The three languages are Persian,
Kurdish Sorani and English; Kurdish needs the `ckb` locale and RTL layout.
