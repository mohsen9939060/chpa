# Architecture and Decisions (v0.1, Step 0)

Because there is no Android Studio on the developer machine and all builds run on
GitHub Actions, **simplicity of the build is a security and stability feature**:
fewer plugins and annotation processors mean fewer opaque build failures.

## Decisions

| ID | Decision | Why | Verify before use |
|---|---|---|---|
| D1 | Kotlin 2.2.10, Jetpack Compose (BOM 2025.08.00), MVVM, Coroutines/Flow, AGP 8.13.2, Gradle 8.13 | Standard, small surface. AGP 9 was released but bundles Kotlin and conflicts with KSP-based libraries planned for Step 2, so we stay on the stable 8.13 line | Done in Step 1. AGP, Kotlin and BOM verified on official pages; other androidx versions are checked by the first CI build |
| D2 | DI with **Koin** (not Hilt) | No code generation, fewer build failures without a local IDE | Deferred to Step 2: nothing to inject yet, and fewer dependencies means fewer build failures |
| D3 | Local DB: Room + SQLCipher; its key is the vault `dataKey` (see D13) | Encrypted at rest | Exact SQLCipher artifact and Room integration in Step 2 |
| D4 | Identity: Ed25519 keypair generated on device | No accounts | Library choice in Step 2 |
| D5 | Transport: Tor v3 Onion Service per user, bridges via IPtProxy | No server to seize | Maven coordinates and licenses in Step 3 |
| D6 | 1:1 crypto: an established Double Ratchet implementation (candidate: libsignal) or Noise from a reviewed library | Do not invent crypto | **Open**: libsignal is AGPL; confirm license fit, availability and size in Step 4 |
| D7 | Cells (<= ~20 members): pairwise fan-out over the 1:1 ratchets, not a shared group key | Simpler, per-message forward secrecy, fewer new primitives. Cost: up to 20 sends | Revisit if delivery is too slow |
| D8 | Board: signed events (`id, author, type, payload, timestamp, signature`), gossip sync by exchanging ID sets and fetching missing events | Works offline, no server | Event format fixed in Step 7 |
| D9 | Release signing: decision deferred to Step 8 | Key in GitHub Secrets = trust in GitHub; local signing = more manual work | Compare both in Step 8 |
| D10 | Distribution: private repo on the developer's own account until the app is final; then either public release (APK in the repo's releases) or delete. APK is never auto-checked over clearnet | Developer decision on workflow and risk; an update check outside Tor can expose users | Update flow designed in Step 8 |
| D11 | minSdk 26, no Google Play Services, no analytics SDK | F-Droid compatible | Done: minSdk 26, compileSdk 36, targetSdk 35 |
| D12 | One shared design system for docs and app (`docs/DESIGN_SYSTEM.md`), font Vazirmatn | Consistent UI/UX in Persian, Kurdish Sorani and English | Bundled in the app as static regular and bold instances; confirm the license text before any public release |

## Open decisions for the developer

1. **License.** If libsignal is used, AGPL-3.0 is likely required. Also note that
   F-Droid and community audits need public source, while the repo is private for now.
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

