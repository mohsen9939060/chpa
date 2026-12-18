# Architecture and Decisions (v0.1, Step 0)

Because there is no Android Studio on the developer machine and all builds run on
GitHub Actions, **simplicity of the build is a security and stability feature**:
fewer plugins and annotation processors mean fewer opaque build failures.

## Decisions

| ID | Decision | Why | Verify before use |
|---|---|---|---|
| D1 | Kotlin 2.2.10, Jetpack Compose (BOM 2025.08.00), MVVM, Coroutines/Flow, AGP 8.13.2, Gradle 8.13 | Standard, small surface. AGP 9 was released but bundles Kotlin and conflicts with KSP-based libraries planned for Step 2, so we stay on the stable 8.13 line | Done in Step 1. AGP, Kotlin and BOM verified on official pages; other androidx versions are checked by the first CI build |
| D2 | DI with **Koin** (not Hilt) | No code generation, fewer build failures without a local IDE | Deferred to Step 2: nothing to inject yet, and fewer dependencies means fewer build failures |
| D3 | Local DB: Room + SQLCipher; its key is the vault `dataKey` (see D13) | Encrypted at rest | Done in 2b: `net.zetetic:sqlcipher-android` with Room 2.x `SupportOpenHelperFactory` (documented integration), KSP |
| D4 | Identity: Ed25519 keypair generated on device, via Google Tink (`tink-android`, raw 32-byte keys, subtle API) | No accounts; Tink is reviewed and avoids native code | Done in 2b; checked against RFC 8032 test vector 1 in CI |
| D5 | Transport: Tor v3 through Briar's `onionwrapper` 0.1.7 with `tor-android` 0.4.9.15 and `lyrebird-android` 0.6.2 (obfs4, meek_lite, snowflake) | The wrapper already manages the Tor process, hidden services and bridges and is used in production by Briar; the version set is copied from Briar's build | Done in 3a. WebTunnel is not listed by the wrapper (unverified). onionwrapper is GPL-3.0-or-later |
| D6 | 1:1 crypto: **Noise XX** (`Noise_XX_25519_AESGCM_SHA256`) over Tor, implemented from the specification and verified with the official vectors; libsignal rejected (see D23) | Decided in step 4 | Done in 4a; the identity binding comes in 4c |
| D7 | Cells (<= ~20 members): pairwise fan-out over the 1:1 ratchets, not a shared group key | Simpler, per-message forward secrecy, fewer new primitives. Cost: up to 20 sends | Revisit if delivery is too slow |
| D8 | Board: signed events (`id, author, type, payload, timestamp, signature`), gossip sync by exchanging ID sets and fetching missing events | Works offline, no server | Event format fixed in Step 7 |
| D9 | Release signing: decision deferred to Step 8 | Key in GitHub Secrets = trust in GitHub; local signing = more manual work | Compare both in Step 8 |
| D10 | Distribution: private repo on the developer's own account until the app is final; then either public release (APK in the repo's releases) or delete. APK is never auto-checked over clearnet | Developer decision on workflow and risk; an update check outside Tor can expose users | Update flow designed in Step 8 |
| D11 | minSdk 26, no Google Play Services, no analytics SDK | F-Droid compatible | Done: minSdk 26, targetSdk 35, compileSdk 37 (required by SQLCipher 4.18.0; above the 36 that AGP 8.13.2 recommends, so the warning is suppressed) |
| D12 | One shared design system for docs and app (`docs/DESIGN_SYSTEM.md`), font Vazirmatn | Consistent UI/UX in Persian, Kurdish Sorani and English | Bundled in the app as static regular and bold instances; confirm the license text before any public release |

## Open decisions for the developer

1. **License.** Decided: AGPL-3.0-or-later (see D18). F-Droid and community audits need public source, while the repo is private for now.
2. **applicationId and app name.** Must not reveal the purpose. Decided in Step 1.

## Planned repository layout

```
chpa/
  app/                 Android app module (from Step 1)
  docs/                Markdown guides, Manual.html, html/, src/ (manual source)
  tools/               Docs builder and shared design assets (tools/assets/)
  .github/workflows/   CI
```

## Layers (from Step 2)

UI (Compose) -> ViewModel -> Domain (use cases) -> Data (Room, crypto, Tor transport).
Crypto and transport sit behind interfaces so they can be tested and replaced.

## Step 1 notes

- **No Gradle wrapper jar** is committed. CI pins Gradle 8.13 through `gradle/actions/setup-gradle`.
  This keeps a binary out of the repo; a wrapper with checksum verification can be added in Step 8.
- **Language and theme** are plain preferences (`ui_prefs`) because they identify nobody. Anything
  sensitive goes to the encrypted database in Step 2.
- **Language switching** wraps the activity context (`LocaleHelper`) instead of using AppCompat, so
  Kurdish Sorani (`ckb`, resource folder `values-b+ckb`) and RTL work on every supported Android version.
- **Disguise** uses two `activity-alias` entries; the system stores which one is enabled.
- **No permissions** are declared. The INTERNET permission is added only in Step 3.
- **GitHub workflow**: plain `git` plus the GitHub CLI (`gh`) over HTTPS, own account, noreply commit email. No SSH keys, no Tor for development.

## Step 2a: PIN vault (D13, D14)

```
masterSecret  random 32 bytes, wrapped by the Android Keystore key (AES-256-GCM, StrongBox if present)
pinKey        PBKDF2-HMAC-SHA-256(PIN, salt, 600000 iterations)
kek           HKDF-SHA-256(ikm = pinKey, salt = masterSecret, info = "chpa/kek/v1")
dataKey       random 32 bytes, stored encrypted with kek (AES-256-GCM); protects all private data
```

- **D13**: opening `dataKey` needs both the PIN and this phone's hardware key. A wrong PIN is detected by the
  GCM tag, so no PIN hash is stored. Changing the PIN only re-encrypts `dataKey` (no database re-encryption).
  Only standard primitives from the Java provider are used (AES-GCM, HMAC, PBKDF2) plus HKDF per RFC 5869.
- **D14**: PBKDF2 is not memory-hard. The hardware key and the attempt limiter are the real protection.
  Upgrade path: Argon2id (libsodium) in a later step; the iteration count is stored per vault.
- The pure Kotlin core (`security/crypto`, `security/vault`) has no Android dependency and is covered by
  13 unit tests, including official test vectors (RFC 5869 HKDF, RFC 7914 PBKDF2).
- The attempt limiter is software-only (wall clock). A rooted attacker can bypass it.
- Vault file: `noBackupFilesDir/vault.bin` (never backed up). Magic `CHPV`, version 1.

## Step 2b notes (D15)

- **Keys for different jobs are separate**: `SubKeys` derives the SQLCipher key and the identity-sealing key from the vault
  `dataKey` with HKDF and different `info` labels.
- **SQLCipher raw key**: the database key is passed as `x'<64 hex>'`, which SQLCipher uses directly (no password stretching,
  because the input is already a random 256-bit key).
- **Identity storage**: one row in the encrypted database: public key and the seed sealed with AES-GCM; the public key is
  part of the authenticated data. The seed is in memory only during a call.
- **Fingerprint**: first 10 bytes of SHA-256(public key) in Base32, shown as `XXXX-XXXX-XXXX-XXXX`.
- **Database lifecycle**: opened after unlock, closed on lock. `AppData.deleteFiles()` is ready for panic wipe (2c).
- **Versions** (verified on official pages): Room 2.8.5, KSP 2.2.10-2.0.2, SQLCipher for Android 4.18.0, Tink 1.21.0.
  Room 3 is deliberately not used. Runtime compatibility of the androidx.sqlite version that Gradle resolves is only
  confirmed by running the app, so test on a phone.
- `exportSchema` is off for version 1; schema export and migrations start with Step 4 (first real schema change).
- **compileSdk 37 on AGP 8.13.2** (found by the first CI build of 2b): SQLCipher 4.18.0 declares a minimum compileSdk of 37.
  Alternatives rejected: an older SQLCipher (unverified runtime match with Room 2.8) and AGP 9 (conflicts with KSP).

## Step 2c: emergency PIN and wipe (D16, D17)

- **D16 Emergency PIN.** The vault has a second slot with its own salt and a verifier encrypted under
  `HKDF(PBKDF2(emergencyPin, salt2), masterSecret, "chpa/duress-kek/v1")`. It proves "this is the emergency PIN" and opens
  nothing. The slot always exists: when unused it holds random bytes of identical sizes (and the first byte of a real AEAD
  blob), and "is it set" is a flag sealed with the data key (`SubKeys.flagsKey`). Unlock always runs the second derivation
  when the real PIN fails, so a wrong PIN and the emergency PIN take equally long.
- **On the emergency PIN**: destroy data and keys, then create a fresh vault with that same PIN and open an empty profile
  (new identity, empty database). The call returns `Success`, like a normal unlock.
- **D17 Wipe = crypto-erase first.** `AppLock.panicWipe()` and the emergency path lock the app, delete the database
  files, delete the vault file, delete the Android Keystore key (so even leftover ciphertext is useless), and then remove
  every file in the app's directories. Panic also clears interface settings.
- **Vault format version 2** adds the emergency slot. Version 1 files (steps 2a/2b) are read and upgraded at the next
  successful unlock.
- The emergency PIN must differ from the real PIN (checked at setup by trying to open the real vault with it).
- Not done on purpose: wipe after N wrong attempts (accidental wipes would be too costly); a "change PIN" screen
  (the design supports it by re-encrypting only the data key).

## Step 3a notes (D18, D19)

- **D18 License: decided, AGPL-3.0-or-later** (free of charge). onionwrapper is GPL-3.0-or-later, so a released app must be
  GPL-compatible. AGPL-3.0 is compatible with GPL-3.0 code and with the AGPL Signal protocol library considered for step 4 (D6).
  `LICENSE` holds the official text; `docs/THIRD_PARTY.md` lists the components.
- **D19 Tor lifecycle.** `TorManager` builds an `AndroidTorWrapper` (Tor runs as a separate process started from the native
  library folder), serializes start and stop on one thread and publishes a `TorUi` state (phase, bootstrap percent, clock-skew
  flag). In 3a Tor starts only when the user presses Connect. A background service and automatic start come with step 5.
- **Binaries**: the `tor-android` and `lyrebird-android` archives are unpacked by a Gradle `Sync` task into
  `build/generated/tor-jniLibs` before every build and packaged with `useLegacyPackaging = true` (files must exist on disk to
  be executed) and `keepDebugSymbols` (stripping can break the Go-built lyrebird). Only `arm64-v8a` and `armeabi-v7a` are packaged.
- **Permissions**: `INTERNET`, `WAKE_LOCK` (library). `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` from the helper library is removed.
- **Local ports** 59050 (SOCKS) and 59051 (control, cookie authentication). Tor state lives in `noBackupFilesDir/tor`,
  so panic wipe covers it (`TorManager.stopAndWait` runs first).
- **Step 3 split**: 3a connection (this), 3b own onion address + local listener + self-test, 3c bridges (obfs4, Snowflake) and UI.

## Step 3b notes (D20)

- **D20 Onion service.** `OnionManager` publishes one ephemeral v3 onion service through the Tor control port
  (`publishHiddenService`). The private key is created by Tor on first use and then sealed with
  `AES-GCM(HKDF(dataKey, "chpa/onion/v1"))` in `noBackupFilesDir/onion.bin`, so the same address returns after every
  restart. The key is kept separate from the identity key on purpose (no key reuse; the address can be replaced
  without changing the identity). Step 4 binds the two by signing the address with the identity.
- **Listener**: `OnionListener` binds only to `127.0.0.1` on a random port; Tor forwards the onion port (7777) to it.
  It reads one line (max 64 bytes), answers `PING <nonce>` with `PONG <nonce>`, drops everything else, times out after 5 s
  and serves at most 8 connections. Self-test: connect to our own address through the Tor SOCKS port using an
  unresolved host name (so nothing is resolved locally) and expect the matching PONG.
- **Why a file and not the database**: avoids a Room migration now; the key moves into the database in step 4 together
  with contacts and a tested migration.
- **Lifecycle**: the service exists only while Tor is connected; losing Tor removes it. Auto-start and background
  operation come with step 5.
- Pure code (`OnionStoreFormat`, `SelfTestProtocol`, `BoundedLineReader`) has 9 unit tests; 36 pure tests pass locally.

## Step 3c notes (D21)

- **D21 Bridges.** The Tor library ships bridge lists per country (`bridges-<type>-<country>`): Snowflake (IR, ZZ, CN, RU, BY, TM),
  obfs4 default and non-default, meek (TM) and vanilla. The app uses `CircumventionProviderFactory`: Snowflake for the chosen
  region, obfs4 non-default for Iran and default obfs4 elsewhere. Lines are passed to Tor with `enableBridges` before the
  network is enabled.
- **Automatic mode** (`BridgePlanner`, pure and unit-tested): direct for 45 s, then Snowflake for up to 120 s, then obfs4. A monitor checks
  every 5 s on the control thread and stops once Tor is connected. Manual modes never switch.
- **Region** (Iran or another country) only selects the list. The first guess follows the interface language; the choice is stored in
  the plain interface preferences and reset by panic wipe.
- **Not offered**: meek (only for Turkmenistan) and WebTunnel (not in the library). **Open work**: user-supplied bridge lines,
  keeping the library (and so the lists) up to date, a test in a really blocking network.
- 41 pure unit tests pass locally.

## Step 3d notes (D22)

- **D22 Own bridges.** The user can paste bridge lines (from `https://t.me/GetBridgesBot` with `/obfs4`, or
  `https://bridges.torproject.org/`; both are official Tor Project channels checked on support.torproject.org). `BridgeLineParser`
  (pure, 13 unit tests) accepts only `[Bridge] [obfs4] IP:PORT [FINGERPRINT] [cert= iat-mode=]` or a plain `IP:PORT FINGERPRINT`,
  with ASCII only and at most 20 lines. Reason: the lines are passed to Tor's control port with `enableBridges`, so injection must be impossible.
- **Storage**: `AES-GCM(HKDF(dataKey, "chpa/bridges/v1"))` in `noBackupFilesDir/bridges.bin`, removed by panic wipe. Saving needs the
  app to be unlocked. After a successful save the clipboard is cleared.
- **Planner**: `BridgeMode.CUSTOM` uses only the user's bridges. In Automatic mode the order is direct (45 s), Snowflake (120 s), the
  user's bridges (90 s, only if saved), built-in obfs4. The built-in obfs4 list is last because Tor's documentation says it is widely
  known and often blocked, and it failed in the first test.
- **Not supported**: WebTunnel (the library lists only obfs4, meek_lite and snowflake as client transports); the app reports it.
  Supporting it would need the separate `webtunnel` client binary.
- 54 pure unit tests pass locally.

## Step 4: contacts and chat, plan and Step 4a notes (D23)

Step 4 is split: **4a** Noise core (done), **4b** contact model and the first real database migration, **4c** invite and handshake
over Tor (replaces the PING listener), **4d** QR code (show and scan).

- **D23 Noise instead of libsignal.** Evidence checked in the official repositories: libsignal's README says use outside Signal is
  unsupported and APIs change without notice (v0.109.1); current builds are published to Signal's own Maven repository, not Maven
  Central; its identity keys are Curve25519, so the Ed25519 identity would have to go. Noise XX fits our model: both phones are
  onion services, delivery is direct, offline delivery is an outbox retry, so each connection gets a fresh handshake (forward secrecy
  per connection). Not given: post-compromise healing and per-message key deletion; a Double Ratchet could be layered later.
- **Suite**: `Noise_XX_25519_AESGCM_SHA256`. AES-GCM because ChaCha20-Poly1305 with an explicit counter nonce is not available
  through the system on Android 8 and 9 (minSdk 26) and Tink's ChaCha20-Poly1305 adds its own random nonce. X25519 comes from Tink
  (`com.google.crypto.tink.subtle.X25519`, whose API was read in Tink's source); AES-GCM, SHA-256 and HMAC from the Java provider.
- **Engine**: `HandshakeState` interprets the 15 basic patterns (N K X NN KN NK KK NX KX XN IN XK IK XX IX) without PSK; the app uses
  XX. All 15 pass the official vectors (cacophony). Extra tests: tampering, wrong prologue, wrong order, replay and reorder, small-order
  public key, size limits, length-prefix framing (2 bytes, max 65535).
- **Identity binding and invite**: see D25 (the contact sessions use IK, not XX; XX stays available in the engine).
- 65 pure unit tests pass locally.

## Step 4b notes (D24)

- **D24 Contact model.** One contact = one Ed25519 identity key + one onion address (+ the pinned Noise static key after the first
  handshake, + a trust level). No multiple devices: it keeps trust and the attack surface small and keeps wipe and the emergency PIN
  honest. A lost phone means a new identity added again in person.
- **Policies (pure, tested)**: `ContactRules` (name cleaned, at most 40 characters, no control characters; 32-byte keys; 56-character onion),
  `ContactPolicy.classify` (NEW, SAME, CHANGED: a changed key is never trusted automatically) and `AddressStatement` (a statement
  "my address is now X, number N" signed by the identity; `AddressUpdatePolicy` accepts it only for the same identity, with a valid
  signature and a number higher than the stored one).
- **Database version 2**: new table `contact` (unique index on `identityKey`). `MIGRATION_1_2` is hand-written SQL that must equal what
  Room generates for `ContactEntity`; Room runs it in one transaction, so a failure leaves version 1 untouched. `exportSchema` stays off
  for now; instrumented migration tests are planned for step 8. The onion key stays in its sealed file (it moves into the database later).
- **UI**: the Chats tab lists contacts (name, short code, trust). Adding contacts needs the invite (4c).
- 74 pure unit tests pass locally; the migration itself can only be proven on a phone (checks m1 to m7 in the manual).

## Step 4c-1 notes (D25)

- **D25 Contact sessions use Noise IK, not XX.** With XX the responder sends its identity block in message 2 before it knows who
  called, so anyone who knew only the onion address would learn the identity key. With IK the initiator already knows the
  responder's chat key (from the invitation or the contact record) and sends its own proof in message 1; the responder answers
  only when everything is valid. A refusal is silence (identical to offline). The engine passes the official IK vectors.
- **Chat key** (`NoiseStaticKey`): derived from the identity seed with HKDF (`chpa/noise-static/v1`); nothing extra is stored.
- **Invitation** (`InviteCodec`): `chpa1:` + Base32 of version(1) | identity(32) | chat key(32) | onion(56) | secret(16) | checksum(4).
  The checksum catches typing mistakes only; it is not a security feature.
- **Identity proof** (`AuthBlock`): identity key(32) | onion(56) | Ed25519 signature(64) over
  `context | role | own chat key | peer chat key | initiator's ephemeral key | onion`. It is bound to the role, both chat keys and the
  session, so it cannot be replayed in another session or toward another peer.
- **Prologue** = `chpa/session/v1/` + responder onion: a connection cannot be redirected to another address.
- **Messages**: initiator `Hello` = kind(INVITE or HELLO) | block | secret (invite only); responder `Reply` = accepted(1) | block.
  Sizes are capped (first message 2048 bytes, reply 1024). Rules in `SessionPolicy`: an invitation is consumed only for a person we do
  not know yet; HELLO needs a known, not-blocked contact whose pinned chat key matches (first contact pins it); our own identity with our own chat key is the self test.
- **Known weakness of IK**: the first message is protected by the responder's long-term chat key, so a later theft of that key lets a
  recorded first message reveal the initiator's identity block. Later messages have forward secrecy.
- **Trust**: the invited friend stores the inviter as VERIFIED (key came from the invitation in person); the inviter stores the friend as
  UNVERIFIED until the short codes are compared. The inviter names the person when creating the invitation.
- The responder needs the data key to look contacts up, so it only answers while the app is unlocked (background operation: step 5).
- 92 pure unit tests pass locally, including full handshakes over loopback sockets (success, one-time use, expiry, stranger, wrong address,
  wrong identity, key mismatch, failure to store, self test).

## Step 4c-2 notes (D26)

- **D26 `SessionHub`** connects the pure protocol to the app. Incoming: the onion listener (`OnionListener`, loopback only, 8 connections at
  most) hands each socket to `SessionHub.handleIncoming`, which runs `SessionHandshake.accept` inside `AppLock.withDataKey`: the identity,
  the chat key (derived per call and wiped afterwards), the signer and the contact list come from the encrypted database. Locked app = silence.
  Outgoing: `dial` opens a SOCKS connection through Tor to an unresolved `<onion>.onion` name and runs `SessionHandshake.connect`.
- **Invitations**: `InviteBook` (memory only, 3 open, 15 minutes, one use, constant-time comparison) is emptied by `AppLock.lock()`.
  The inviter names the invitee at creation. The invited friend stores the inviter as VERIFIED, the inviter stores the friend as UNVERIFIED.
- **Check connection** = a real `HELLO` session; `Reachable` also verifies identity, chat key and address. The first successful HELLO of a
  contact without a pinned chat key pins it.
- **Self test** ("Test: connect to myself") is now a real session from our own identity and chat key; the PING test protocol of step 3b was removed.
- **Events**: `ContactEvents` tells `ContactsViewModel` to reload when the server added a contact.
- **Open work**: exact check of rejected-duplicate behaviour on a real phone, rate limiting beyond the connection cap, answering while
  locked (needs a design for step 5), QR (4d).
- 95 pure unit tests pass locally.

## Step 4d notes (D27)

- **D27 QR codes without Google services.** ZXing core 3.5.3 (Apache-2.0, pure Java) makes and reads the codes; AndroidX CameraX 1.6.2 (verified
  stable on developer.android.com) only delivers camera frames. No ML Kit, no Play Services (F-Droid compatible). The camera permission
  (`CAMERA`, with `uses-feature camera required=false`) is requested only when the user presses "Scan QR code".
- **Payload**: `InviteCodec.toQrText` = the invitation in capital letters, so the QR code uses alphanumeric mode: under 80 modules wide with
  error correction M and a 2-module border. `decode` accepts both cases. The code is drawn on a canvas, black on white in every theme.
- **Scan pipeline**: `ImageAnalysis` (keep only the latest frame) -> brightness plane -> `QrFrameDecoder` (ZXing `QRCodeReader`, TRY_HARDER, QR only) ->
  accepted only if `InviteCodec.decode` succeeds -> the text goes into the "Add by invitation" dialog. Frames are never stored.
- **Verified here with real ZXing** (6 tests): full round trip of an invitation, turned 90 and 180 degrees, a small picture (3 px per module), noise and empty
  frames give nothing, a foreign QR code is read but is not an invitation, capitals give a much smaller code than mixed case.
- **Not verified**: a real camera (focus, light, glare) and the CameraX API surface until the first CI build.
- 101 pure unit tests pass locally.

## Step 5 plan and Step 5a-1 notes (D28, D29)

Step 5 is split: **5a-1** message protocol (done), **5a-2** database version 3 (messages), outbox, chat screen, **5b** background service and notification,
**5c** disappearing messages and "do not store".

- **D28 Message protocol** (`chat` package, pure, 25 tests incl. sockets). Messages travel as transport frames of the same Noise IK session
  (`SessionHandshake` now returns the `NoiseTransport`). Frame = type(1) | message: id(16) | sent time(8) | ttl seconds(4) | body length(2) | UTF-8 body;
  ack: id(16); end marker. **Every frame is padded with zeros to a multiple of 256 bytes**; decoding accepts only canonical padding. Body at most 4096 bytes, plain
  text (no control characters except newline and tab). The sender sends one message, waits for its ack, then sends the next; `ChatReceiver` stores via a
  `MessageSink`, acknowledges duplicates again, stops without an ack when storing fails and accepts at most 256 messages per session.
- **Retry** (`RetryPolicy`): delays 15 s, 30 s, 1, 2, 5, then 10 minutes; a message is given up after 7 days.
- **D29 Background design, decided with the developer**: (a) receiving while locked is a **user-enabled switch, off by default**; while on, the data key stays in
  memory (the UI lock still hides everything) so contacts can be checked and replies signed; the notification action "Lock and stop" and panic wipe clear it. A sealed
  mailbox that works without the key was considered and postponed (new protocol). (b) The notification shows only **"New message"**. (c) Foreground service type
  **`specialUse`** (declared with the matching permission and a manifest property): Android 14+ requires a declared type, and the documented `dataSync` type has a
  time limit on Android 15, which does not fit a connection that must stay up; `remoteMessaging` is meant for moving text messages between a user's own devices.
- 117 pure unit tests pass locally.

