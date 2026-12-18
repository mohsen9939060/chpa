# Changelog

## Step 05a-1 - Message protocol (no visible change)
- Chat frames (message, acknowledgement, end) inside the existing Noise session, every frame padded to 256-byte blocks.
- Sender and receiver logic with one-by-one acknowledgements, duplicate handling, per-session limit and strict frame checks.
- Retry schedule (15 s up to 10 min, give up after 7 days). The handshake now hands over its transport keys.
- Decisions recorded for step 5b (user-enabled receiving while locked, generic notification, foreground service type specialUse).
- 22 new tests (117 pure tests pass locally), including full chat sessions over real loopback sockets.

## Step 04d - QR code
- The invitation is shown as a QR code (black on white, secure screen); "Add by invitation" has a "Scan QR code" button.
- ZXing core for making and reading codes, CameraX for camera frames; no Google services. Camera permission asked only when scanning.
- Invitation text in capitals for a compact QR code; only valid invitations are accepted from a scan.
- 6 new tests with the real ZXing (101 pure tests pass locally).

## Step 04c-2 - Add contacts (first two-phone test)
- Chats tab: Create invitation (name the invitee, copy the text), Add by invitation, and Check connection on every contact.
- The onion listener now serves the real session protocol; the PING test of step 3b was removed and "Test: connect to myself" uses a real session.
- `SessionHub` ties identity, contacts, invitations and Tor together; invitations are memory-only and forgotten on lock.
- New contacts appear on both phones: the friend as compared, the inviter's view as not compared yet.
- 6 new unit tests for the invitation book (95 pure tests pass locally).

## Step 04c-1 - Invitation protocol (no visible change)
- Contact sessions use Noise IK (a stranger who only knows the address gets silence); decision recorded as D25.
- Invitation format with checksum, signed identity proof bound to role, both chat keys and the session, one-time secret rules.
- Chat key derived from the identity seed; Base32 decoding; accessors for the temporary key in the Noise engine.
- 18 new tests (92 pure tests pass locally), including handshakes over real loopback sockets. The Noise vectors still pass.

## Step 04b - Contacts and database upgrade
- Database version 2 with a `contact` table and a hand-written migration from version 1 (identity must survive).
- Contact model with validation, trust levels and the rule that a changed identity key is never trusted automatically.
- Signed, numbered address statements (new onion address without changing the identity; no replay of old ones).
- Chats tab now lists contacts (name, short code, trust); no way to add one yet (step 4c).
- 9 new unit tests (74 pure tests pass locally).

## Step 04a - Noise core (no visible change)
- Protocol decision: Noise XX over Tor instead of libsignal (evidence in `docs/ARCHITECTURE.md`, D23).
- Noise engine for the 15 basic patterns with AES-256-GCM, X25519 (Tink) and SHA-256, with length-prefix framing.
- All 15 official test vectors pass, plus tests for tampering, replay, reordering, wrong order, small-order keys and size limits.
- 65 pure unit tests pass locally. Nothing in the user interface changes yet.

## Step 03d - Your own bridges
- New connection method "My own bridges": paste obfs4 or plain bridge lines, checked strictly and stored encrypted.
- Buttons that open the official Tor bridge sources (Telegram bot @GetBridgesBot and bridges.torproject.org).
- Automatic mode now tries the user's bridges after Snowflake and before the built-in obfs4 list.
- Clear message for unsupported lines (WebTunnel); clipboard cleared after saving.
- 13 new unit tests (54 pure tests pass locally). Built-in obfs4 failing in the first test is documented.

## Step 03c - Bridges
- Connection method: Automatic, Direct, Snowflake or obfs4, and a region (Iran or another country) for the built-in bridge lists.
- Automatic mode tries direct (45 s), then Snowflake (up to 120 s), then obfs4; progress text names the bridge in use.
- Changing the method while connected reconnects. Panic wipe resets the choice.
- Pure `BridgePlanner` with 5 unit tests (41 pure tests pass locally).

## Step 03b - Onion address
- Own v3 onion address published through Tor; private key sealed in `onion.bin`, same address after restart.
- Loopback-only listener that answers a PING test; self-test connects to the own address through Tor.
- Settings, Your address: publish, stop, address, "published to the network" status, test result.
- Panic wipe closes the listener before stopping Tor; `onion.bin` is removed with the folder.
- 9 new pure unit tests (36 pure tests pass locally).

## Step 03a - Tor connection
- Tor client via Briar's onionwrapper 0.1.7 (Tor 0.4.9.15, lyrebird 0.6.2); binaries unpacked and packaged by Gradle.
- Settings, Connection: connect and disconnect, bootstrap progress, clock-skew warning.
- Permissions: INTERNET (and WAKE_LOCK from the library); battery-optimization permission removed.
- Panic wipe stops Tor before deleting its folder.
- ABIs limited to arm64-v8a and armeabi-v7a.
- License decided: AGPL-3.0-or-later (free). Added `LICENSE` and `docs/THIRD_PARTY.md`.

## Step 02c - Emergency PIN and panic wipe
- Emergency PIN: destroys keys and data, then opens an empty profile with the same PIN; always-present slot so the
  vault file does not reveal whether it is used; same timing as a wrong PIN.
- Panic wipe from Settings and from the PIN screen (no PIN needed), with a confirmation dialog.
- Wipe destroys the keys first (including the Android Keystore key), then deletes the files.
- Vault format version 2; version 1 files are upgraded automatically at the next unlock.
- 27 pure unit tests pass locally (6 new for the emergency PIN and the format upgrade).
- Docs now use the `$CHPA` variable instead of a fixed project folder; new "Project folder" section.

## Step 02b - Identity and encrypted database
- Identity: Ed25519 key pair created on first unlock (Google Tink); private seed sealed in the database.
- Encrypted local database: Room on SQLCipher, key derived from the vault data key, opened only while unlocked.
- Settings shows "Your ID" (short fingerprint).
- Key separation (`SubKeys`), Base32 and fingerprint helpers; 21 pure unit tests pass locally, Tink tests run in CI.
- Added KSP, Room, SQLCipher and Tink to the build.
- Fix after the first CI run: compileSdk 36 -> 37 (SQLCipher 4.18.0 requirement), warning suppressed for AGP 8.13.2.

## Step 02a - PIN lock and screen protection
- PIN setup (6 to 12 digits) and unlock screen in Persian, Kurdish Sorani and English.
- Key hierarchy: Android Keystore key + PBKDF2 + HKDF protecting a random data key.
- Attempt limiter (waiting time grows from 5 failed attempts), auto-lock when leaving the app (setting).
- FLAG_SECURE: no screenshots or screen recording, hidden in recent apps.
- Pure Kotlin crypto core with 13 unit tests (RFC 5869 and RFC 7914 vectors); CI runs them after the build.
- Persian end-user guide `docs/USER_GUIDE_FA.md` (+ HTML).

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
