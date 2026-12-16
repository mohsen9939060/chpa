# Third-party components and licenses

The project is licensed under **AGPL-3.0-or-later** (see `LICENSE`). It uses the components below.
"Verified" means I read the license in the project's own repository or Maven page; "check" means it is
from memory and must be confirmed before any public release.

| Component | Use | License | Status |
|---|---|---|---|
| Briar onionwrapper | Tor client wrapper | GPL-3.0-or-later | verified (this is why the project is AGPL/GPL) |
| Tor | anonymity network client | 3-clause BSD | check |
| lyrebird | obfs4, meek_lite, Snowflake transports | BSD-style | check |
| dont-kill-me-lib (Briar) | wake lock helper | check | check |
| Google Tink | Ed25519 | Apache-2.0 | check |
| SQLCipher for Android | encrypted database | BSD-style (Zetetic community edition) | check |
| AndroidX (Room, Compose, Navigation, Lifecycle...) | app framework | Apache-2.0 | check |
| Kotlin standard library | language runtime | Apache-2.0 | check |
| Vazirmatn font (subset) | typeface in app and docs | SIL Open Font License 1.1 | check (see `tools/assets/FONT_NOTICE.md`) |
| ZXing core 3.5.3 | making and reading QR codes | Apache-2.0 | verified (LICENSE of the project's repository) |
| AndroidX CameraX 1.6.2 | camera images for the scanner | Apache-2.0 | check |
| Noise test vectors (cacophony) | test data only, in `app/src/test/resources` | check (public test data; confirm the license) | check |
| JUnit 4 | tests only, not shipped | EPL-1.0 | check |

## Why AGPL-3.0-or-later

- onionwrapper is GPL-3.0-or-later, so a released app must be GPL-compatible.
- AGPL-3.0 can be combined with GPL-3.0 code, and also with the AGPL Signal protocol library considered for step 4.
- It is free of charge. It means: anyone who receives the app may get the source, and changes stay open.

## Before a public release

1. Confirm every "check" row above in the project's own repository.
2. Keep the `LICENSE` file and add the license notices of the shipped components (an in-app "Licenses" screen is planned).
3. Source files do not carry per-file license headers yet; they can be added in Step 8.
