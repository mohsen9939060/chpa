# Changelog

## Step 01b - Private repo workflow (docs only, no code changes)
- Switched to the developer's own GitHub account with a private repo; no anonymous account, no Tor for development.
- Manual and SETUP rewritten: `git` + `gh`, noreply email, first push in four commands.
- Added "Delete or go public" (emergency delete steps and a go-public checklist).
- Threat model and architecture updated to match the decision.

## Step 01 - Android skeleton (unreleased)
- Added the Android project: Kotlin 2.2.10, Jetpack Compose, Gradle 8.13, AGP 8.13.2 (version catalog).
- Neutral app: name "Notes" (or "Calculator"), package `org.pocketpad.app`, adaptive icons in pure XML.
- Three-tab navigation (Chats, Board, Settings) with placeholder screens.
- Persian, Kurdish Sorani and English UI with RTL/LTR switching and the Vazirmatn font.
- Light, dark and follow-system theme generated from the shared design tokens.
- Launcher disguise (name and icon) via two `activity-alias` entries.
- No permissions, no network, backups disabled.
- Workflow now builds with a pinned Gradle version (no wrapper jar in the repo).

## Step 00b - Design system
- Rebuilt `docs/Manual.html` with the supplied reference design, trilingual, with search,
  theme switch, copy buttons and saved checklists.
- Added the shared design system (`tools/assets/`, `docs/DESIGN_SYSTEM.md`).

## Step 00 - Foundation
- Threat model v0.1, architecture decisions, repository layout, build workflow, docs builder.
