# Aecym Patches

Account switcher for Muse from Meta (`com.facebook.aura`), plus a Reddit NSFW blocker.
Morphe only offers patches that match the APK version you load.

## Muse 20.0.0.10.143 (bundle-18)

Only the **Account switcher** patch is included. It was ported to Muse 20.0.0.10.143: the gate
class and its four `Z` methods are unchanged in v20, the Settings-row extension dex was rebuilt
with v20 symbols, and the injected helper changed from `LX/007;.A1F` to `LX/005;.A1D`.
The patch applies cleanly with Morphe Desktop and launches on device. Back up app data before use.
For older Muse builds use bundle-17 (18.0) or bundle-7 (17.0).

## Account switcher — Muse 20.0.0.10.143

Muse already contains a full multi-account implementation: parked credentials, an account list and a
stored-token switch. It is disabled by MobileConfig flags. This patch forces the gate that reads
those flags to report enabled, so the existing feature turns on instead of being rebuilt.

Two ways in:

- **Profile:** open the side panel (leading menu button in the tab header, or edge swipe) and tap your
  name/avatar at the top. The account menu expands.
- **Settings:** open Settings and look at the Accounts card. It has an extra row that is the same
  account menu; tap it to expand the list.

Tap another account to switch. **Add account** logs in to a new account and parks the current one.

Switching goes through the app's own `AuraAccounts.switchTo(userId)`, which leaves the current
session, exchanges the stored token and continues the login. It is not two sessions running at once:
only the active account receives pushes and runs network work.

Caveats:

- Accounts must be parked first. With one login there is nothing to switch to, so use **Add account**
  once from the same menu.
- The token exchange is server-side. If Meta rejects it for this account/build, the switch fails and
  the current session is kept. That cannot be fixed client-side.
- Muse has no switcher screen of its own in Settings, so the patch adds the existing account menu as a
  row of the Accounts card there. It is the same composable the side-panel header uses, not a new
  screen; if it ever misbehaves, use the side-panel entry.

## Add or update in Morphe

Use the repository source: https://github.com/aecym-builds/aecym-patches

Update this source in Morphe to get the current bundle. For a local import, download
`patches-1.0.0.mpp` from the latest release. A previously imported local file does not update itself;
import the new file. No uninstall or app-data clearing is needed just to refresh a patch source.

## No APK

No APK is distributed here and the app is never modified on disk by this repository. The account
switcher changes no credentials, networking or storage formats: it only flips booleans the app
already consults.

## License

GPLv3. See LICENSE and NOTICE files and the included source archive.

## Block NSFW content: Reddit 2026.47.0

Hides NSFW posts in Reddit's feeds, keeps "Show mature content" off (also on the account), turns on
safe search and NSFW image blurring, and removes those options from settings. It has no off switch
inside the app. Meant for parental control and for people who never want NSFW on Reddit.

This is a port of [warleysr/reddit-nsfw-blocker](https://github.com/warleysr/reddit-nsfw-blocker)
v1.2.0 (GPLv3, based on Morphe Patches) with Reddit 2026.47.0 added as a target. Credit and the
upstream NOTICE are kept in `reddit/`. It uses its own extension, so it can be selected together with
the official Morphe Reddit patches.

Not device-tested. Every fingerprint anchor was checked against the 2026.47.0 APK's code, but the
patcher itself has not been run on it.
