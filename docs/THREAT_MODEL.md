# Threat Model (v0.1, Step 0)

This document is updated every step. It states what we try to protect, against whom,
and what we explicitly do **not** protect against.

## Assets

1. Users' physical safety and freedom.
2. Message content and the social graph (who talks to whom, who is in which cell).
3. Meeting information (time and place announcements) before it is public.
4. The developer's safety. The developer works under their own, real GitHub account (decision: private repo, nothing shared until the app is final, delete the repo if in danger, make it public only if safe).

## Adversary

A state that controls domestic ISPs and servers. Assumed capabilities:

- Deep packet inspection, blocking of IPs, domains and protocols, throttling.
- Running or seizing any central server; legal pressure on foreign platforms.
- Infiltrating groups with fake participants.
- Seizing and forensically examining phones; coercing owners to unlock them.
- Traffic analysis on the national network (timing, volume, endpoints).
- Pressuring or deceiving the developer, and tampering with distributed APKs.

## Out of scope (we cannot defend against these)

- Targeted spyware or zero-day exploits on the phone.
- A global passive adversary correlating Tor traffic on both ends.
- Users who reveal information outside the app (screenshots by others, spoken words).
- Physical coercion that forces a user to hand over real credentials.

## Threats and planned mitigations

| Threat | Planned mitigation | Step | Residual risk |
|---|---|---|---|
| Central server seized or blocked | No server; P2P over Tor Onion Services | 3 | Tor itself can be blocked |
| Tor blocked by DPI | Bridges: Snowflake, the user's own fresh bridges (obfs4 or plain, pasted from the Tor Project bot or website), and the built-in obfs4 list as a last resort; tried automatically (direct 45 s, Snowflake 120 s, own bridges 90 s, built-in obfs4) | 3c, 3d done (built-in obfs4 failed in the first test, as Tor's docs predict) | Bridges can be blocked once found; asking Telegram or the website reveals the request; WebTunnel is not supported by the library |
| Network operator sees Tor use | Tor hides destinations, not the use of Tor itself; bridges reduce recognizability | 3a, 3c | Traffic analysis can still flag Tor-like patterns |
| Someone who knows your address checks if you are online | Listener answers only a PING line, 5 s timeout, 8 connections; the real protocol will require authentication | 3b, 4 | Anyone with the address can see presence until step 4 |
| Onion key stolen from the phone | Sealed with a key derived from the PIN vault; file in no-backup folder; removed by wipe | 3b done | Same limits as other keys while unlocked |
| Malicious bridge line pasted into the app | Strict parser: only obfs4 and plain bridges, allowed parameters only, ASCII only, at most 20 lines; sealed with a key from the vault | 3d done | The user must still trust where the lines came from |
| Another app uses the phone's Tor ports | Control port needs a cookie; SOCKS port is local only. Restriction to be revisited | 3a, 3b | Another app on the same phone may use the SOCKS port |
| Message content read in transit | Noise_XX_25519_AESGCM_SHA256 over Tor: mutual authentication, fresh ephemeral keys per connection (forward secrecy per connection); own implementation checked against the 15 official vectors | 4a done, 4c, 5 | Not audited; no post-compromise healing (no Double Ratchet); needs both phones online or an outbox retry |
| Phone seized, locked | PIN lock; data key needs the PIN and the phone's hardware key (Android Keystore / StrongBox); attempt limiter; auto-lock; database encrypted with SQLCipher (key derived from the vault) | 2a, 2b done | Weak PIN, rooted phone can bypass the software limiter, keys are in memory while unlocked, PBKDF2 is not memory-hard |
| Phone seized, coerced unlock | Emergency PIN: destroys the keys and data, then opens an empty profile; panic wipe from Settings or from the PIN screen | 2c done | An informed adversary may not accept an empty app; copies made before the wipe are unaffected; erasing relies on the Keystore deleting the key |
| Screenshots or recent-apps leak | FLAG_SECURE on the only activity | 2a done | Camera pointed at the screen |
| App identified on the phone | Neutral name and icon (activity-alias), no permissions, backups off | 1 (done) | Package name `org.pocketpad.app` and the APK are still findable in system settings |
| Stranger probes the address | Noise IK: the responder answers only a valid first message (needs its chat key, a valid identity proof and an invitation secret or a known contact); everything else gets silence, same as offline. At most 8 connections at once, 20 s read limit | 4c-1, 4c-2 done | Whoever holds the full invitation or a contact can see presence |
| Message length reveals content | Every chat frame is padded to a multiple of 256 bytes (acks and end markers too) | 5a-1 done | Coarse size classes and the timing of messages still show |
| Repeated or reordered messages | Random 16-byte message id (duplicates stored once, always acknowledged); the Noise transport rejects replayed or reordered frames | 5a-1 done | None known |
| Flooding a phone with messages | Only known contacts can send; at most 256 messages per session, 4096 bytes per message, strict frame checks, 8 connections at once | 5a-1 done | A known contact can still send up to the limits repeatedly |
| Message notification leaks information | The notification will say only "New message" (no name, no text) | 5b | The existence and time of a message are visible on the phone |
| Key stays in memory while the background service runs (user-chosen) | Off by default; clear warning; notification action "Lock and stop" and panic wipe erase the key at once | 5b | A seized, running phone can expose the key to a memory attack |
| QR code seen or photographed while shown | The code is shown only on the secure screen (no screenshots), is one-time, expires after 15 minutes; the new contact is marked not compared until the short codes are compared in person | 4d done | A camera or a glance within those minutes copies it |
| Camera permission misuse | Asked only when Scan is pressed; used only on the scan screen; frames are read for a QR code and discarded; the camera is released when the screen closes | 4d done | The permission stays granted until the user removes it in Android settings |
| Invitation photographed or intercepted | One-time secret, 15-minute life, at most 3 open, memory only (forgotten on lock); the inviter marks the new contact as not compared and the short codes are compared in person | 4c-1, 4c-2, 4d | A copy used before the real friend wins; detected only by the in-person comparison |
| Connection redirected to another address (relay) | The responder's onion address is part of the Noise prologue and of the signed identity proof | 4c-1 done | None known |
| Contact impersonation or silently changed key | One identity key per contact; a different key for a known contact is marked KEY_CHANGED and never trusted automatically; short code compared in person | 4b done (policy), 4c (use) | The user must notice and act on the warning |
| Old address brought back (replay) | Address changes are statements signed by the identity with a rising number; stale numbers are refused | 4b done (policy) | Needs the signed statement flow of 4c |
| Stolen or forged identity | Ed25519 key pair made on the phone, private seed sealed in the encrypted database, short ID compared in person | 2b done, 4 | No backup by design; trust depends on the in-person comparison |
| Infiltrators | Invite-only web of trust, minimal metadata | 4, 6, 7 | A trusted member can still leak |
| Tampered APK | Signed releases, published checksum | 8 | Users must verify; no store review |
| Developer identified | Private repo, noreply email, no personal data in files, nothing published until final, delete-and-wipe plan (Manual, "Delete or go public") | 0 | Real account is linked to the project; GitHub/Microsoft keep data and deletion does not guarantee erasure |

## Developer risks (honest list)

- GitHub and Actions belong to Microsoft. They can log IPs and disclose repo contents.
- Using GitHub Secrets for a signing key means GitHub could sign builds in your name.
  Decision deferred to Step 8 (see ARCHITECTURE.md, D9).
- Because the account is real, the repo, commits and builds are tied to the developer's identity.
- Making the repo public publishes the whole history permanently. Check authors and secrets first.
- Deleting the repo does not guarantee that every copy is gone (backups, caches, clones).

## Non-goals

No media or files. No features that facilitate violence or harm to others.
