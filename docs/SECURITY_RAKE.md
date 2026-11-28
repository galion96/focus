# Focus: security RAKE (28.11.2026)

Threat model: the user themself, at a weak moment. Rules are set while calm; loosening must be hard
(retype text + optional delay), tightening always allowed.

Axes: VECTOR × LAYER × RESULT. Source: independent read-only code review + tests on emulator and S10+.

| # | Layer | Vector | Result | Sev | TAKE (fix) |
|---|-------|--------|--------|-----|------------|
| 1 | Policy | `testOnly` + USB debugging → `dpm remove-active-admin` / adb install patched build | phone unrestricted | HIGH | drop testOnly; debugging blocked by default while locked, allowed only in unlock window |
| 2 | Policy | Play Store install of a launcher / keyboard / SMS app → lands in neverHide | app never hidden | HIGH | neverHide only from system packages; permitted IMEs = system IMEs; optional strict install block |
| 3 | Policy | new app opened straight from Play "Open" before Home pressed | temporary bypass | HIGH | PACKAGE_ADDED listener in always-running accessibility service + VPN |
| 4 | Browser | iframes / subframes skip whitelist + path rules | bypass | MED | full rule check for frame requests (Sec-Fetch-Dest) |
| 5 | Unlock | select junk text, paste target over it (net change ≈ 0) | unlock w/o typing | MED | any insert > 2 chars = paste |
| 6 | Shorts guard | split-screen, other window focused | Shorts plays | MED | scan all YouTube windows, not just active one |
| 7 | Storage | shared mutable Config across threads | crash (CME) | MED | copy-on-write collections |
| 8 | DNS | own DoH / hardcoded resolvers; TCP DNS dropped; lockdown off | bypass / bug | MED | documented limitation (Chrome hidden, private DNS locked); lockdown TBD |
| 9 | Settings | bloat groups unchecked without unlock | minor loosening | LOW | intentional (not focus-related, lets user fix broken Samsung features) |
| 10 | Browser | raw IP, proxy sites (translate.goog, archive), host:port | bypass | LOW | block IP literals + proxy list when any block rule exists; strip port |
| 11 | System | recovery-mode factory reset | phone wiped + free | LOW | inherent limit |
| 12 | Misc | BootReceiver w/o goAsync, deactivate on UI thread, malformed JSON crash-loop, hiddenByUs saved after hide, apply on every Home | crash / leftover hidden app | LOW | goAsync, background deactivate, safe JSON, save-before-hide, throttle |
| — | Found on device | hiding `diagmonagent` → "keeps stopping" loop | annoyance | — | removed from bloat list |

Speculative / to test on device: Samsung Dual Messenger & Secure Folder, help webviews inside Settings/GMS,
service-worker fetches in the browser.
