# chpa

A text-only, peer-to-peer messenger for Android, designed for people who need to
coordinate peacefully under censorship and surveillance. **Status: Step 4c-1 (invitation protocol written and tested; no screen to add contacts yet). The app locks with a PIN, has an emergency PIN and a panic wipe,
creates an identity, connects to Tor (also through Snowflake and bridges you paste) and publishes its own onion address;
it cannot send messages yet.**

## Read this first

This project has **not** been independently audited. Do not use it in place of
reviewed tools such as **Briar** or **Signal**. If your safety is at risk, use those first.

## Goals

- No central server, no accounts, no phone number or email.
- Peer-to-peer over Tor Onion Services, with bridge support.
- End-to-end encrypted chats, small groups ("cells") and signed announcement boards.
- Local-first: all data stays on the phone, encrypted.
- Zero cost to build and run: free tools and open-source libraries only.
- No analytics, ads, trackers or Google Play Services.

## Non-goals

- No media or files, text only.
- No features that incite violence or harm others.

## Known Limitations

- Not audited. Bugs in cryptography or metadata handling are likely at this stage.
- Tor hides network locations, not the fact that a phone runs Tor or this app.
- A seized and unlocked phone exposes its contents. PIN, Duress PIN and panic wipe
  reduce, but do not remove, this risk.
- Delivery is asynchronous and can be slow, because there is no server to queue messages.
- Infiltrators inside a trusted group can leak what that group sees.

## Documentation

- [Threat model](docs/THREAT_MODEL.md)
- [Architecture and decisions](docs/ARCHITECTURE.md)
- [Setup (Persian)](docs/SETUP.md)
- Source repository is private until the app is final.
- [Design system](docs/DESIGN_SYSTEM.md)
- [Changelog](docs/CHANGELOG.md)
- Trilingual manual: `docs/Manual.html` (Kurdish Sorani, Persian, English)

## License

AGPL-3.0-or-later. See `LICENSE` and `docs/THIRD_PARTY.md`. Copyright belongs to the chpa contributors.

