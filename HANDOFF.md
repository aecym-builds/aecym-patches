# Handoff — Aecym Patches

## Latest: Muse 20.0.0.10.143 / bundle-18 (2026-12-14)

- Both Muse patches were ported to Muse 20.0.0.10.143 and published as `bundle-18`
  (`patches-1.0.0.mpp`, `patches-bundle.json` version 1.0.18).
- Account switcher: gate class `AuraRetainedAccountLoginGate` and all four `Z` methods are
  unchanged in v20. The Settings-row extension dex was rebuilt from
  `account-menu-slot.smali` with v20 symbols (`LX/005;->A1D`, `LX/GW4`, `LX/KBq`,
  `LX/6Fz`, `LX/6G0`, `LX/6e6`); injected helper changed from `LX/007;.A1F` to
  `LX/005;.A1D`.
- Floating bottom bar: v20 uses a new obfuscation dictionary and the v17 background
  helper `LX/07H;.A0D` was inlined. The port clones `LX/3fX;.A02` and replaces the
  inlined `LX/1fd;.A03` call. See `docs/MUSE-20-REVERSE-ENGINEERING.md` for the full
  symbol map and the FIXME list (gesture layer is unverified and self-disables at
  runtime if reflection fails; the custom-colour bar still applies).
- Build environment: the Gradle project now pins Morphe plugin 2.3.0 / patcher 2.9.0
  (was 2.1.1/2.5.0, unavailable locally). `muse-20-source.zip` is the reproducible
  source used by `.github/workflows/bundle-18.yml`.
- Verified statically and by applying both patches to the 20.0.0.10.143 APK with
  Morphe Desktop. A signed APK was produced locally at
  `output/Muse-20.0.0.10.143-aecym-patched.apk` (aibridge.jks). Not device-tested.
- Fix after first build: the clone call originally passed wrong-typed registers into
  params typed `LX/6e6;`/`AuraTheme`, which DEX verification would reject at app
  startup. The nav now moves `p7` (Composer), the real Modifier and
  `AuraTheme.INSTANCE` into low registers v0/v3/v10 before the 35c call. Both the
  released .mpp and the delivered APK contain this fix.

## Done

- Repo `aecym-builds/aecym-patches` is reachable again (the earlier 404 was a typo in the owner
  name: `aeycm-builds` instead of `aecym-builds`).
- Google Photos patch source added at `photos-source/`:
  - `patches/.../photos/account/AccountOptOutPatch.kt` — patch + two injections.
  - `patches/.../photos/account/Fingerprints.kt` — exact class/method keys for 8.2.1 plus
    instruction-shape sanity filters.
  - `extensions/extension/.../AccountPolicy.java` — removes listed accounts from the array
    returned by `AccountManager.getAccountsByType("com.google")`.
  - `docs/REVERSE-ENGINEERING.md`, `docs/ACCOUNT-OPT-OUT.md`.
- CI workflow `.github/workflows/gphotos.yml` builds the bundle with the workflow's built-in
  `GITHUB_TOKEN` (`packages: read`) — **no personal PAT is needed**.
- The separate `gphotos-*` releases and workflow were deleted. The patch is now part of the main
  bundle: workflow `.github/workflows/bundle-16.yml`, release **`bundle-16`**
  (`patches-1.0.0.mpp`, 570,303 bytes, verified to contain `AccountOptOutPatchKt` and
  `extensions/photos-account.mpe` alongside the Muse/Reddit patches). Root `patches-bundle.json`
  now points to version 1.0.16 / `bundle-16`.

## Next (exact next step)

1. In Morphe Manager, refresh the repository source `aecym-builds/aecym-patches`, then select
   Google Photos 8.2.1 and tick **Account opt-out**. Alternatively download
   `patches-1.0.0.mpp` from the `bundle-16` release.
2. In Morphe Manager: load the Google Photos `8.2.1.1030128190` (versionCode `52721946`) APK,
   tick **Account opt-out**, type the emails to remove separated by commas, patch, sign, install.
3. Check: removed emails do not appear in the account picker / Back up & sync; microG still lists
   them; other apps still work.
4. Report which part fails (filtering, signing, or backup continuing to upload).

## How to build / test

```bash
gh workflow run bundle-16.yml
# the workflow publishes bundle-16 and updates patches-bundle.json
# -> patches/build/libs/patches.mpp
```

In GitHub Actions: push to `main` touching `photos-source/**` or `.github/workflows/bundle-16.yml`,
or run `Build Aecym Patches 16` manually. It republishes `bundle-16` and commits the updated
`patches-bundle.json`.

## Blockers / unknowns

- **Not device-tested.** No device or APK patching in this environment.
- **No in-app UI.** Removal is chosen in Morphe Manager at patch time. Photos settings is Compose
  (`SettingsActivityV2`), so adding a row there is a separate, larger change.
- **Optional file override** `/sdcard/Android/data/com.google.android.apps.photos/files/removed_accounts.txt`
  may not be writable/readable on newer Android without root; the patch-time list works regardless.
- **Backup switch not implemented.** Removing the account that is currently uploading does not yet
  switch backup to the next allowed account (the agreed behaviour was "switch to next, else off").
- Changes require re-patching to take effect.

## Multi-source compatibility (Loki Patches)

- Verified Loki Patches (`lokesh-sparrow/loki-patches`) also targets Photos 8.2.1.1030128190.
  Its Photos patches touch the account menu, the `NEXUS_PRELOAD` feature predicate and GmsCore
  sign-in; none touch the two account-list methods this patch edits.
- This patch's extension resource is `extensions/photos-account.mpe` (Loki uses
  `extensions/extension.mpe`), so merging both bundles does not collide.
- Removed the `ApkFileType.APK` restriction so the patch is offered for both APK and APKM sources.
- In Morphe Manager: enable Expert mode, select patches from each source tab, confirm the
  multi-source warning.

## Key decisions

- Pinned to Photos 8.2.1.1030128190 only; no compatibility guessing, because the user said they
  will not update the app without asking first.
- Fingerprints key on exact obfuscated class names **plus** the `getAccountsByType` instruction
  shape. If the shape changes, the patch fails loudly instead of silently doing nothing.
- Injection is register neutral: result array plus one dead local in, same array out, written to
  the original result register. No `.locals` / `.registers` edit. Scratch `v0` in `Lbvwc;->b()`,
  `v5` in `Lbrzc;->b(Object)` (coroutine state machine).
- Filtering is fail-open: if no emails are listed, the original array is returned unchanged.
- `Lbxem`/`Lbxen` (`getAccounts()` by index in the OAuth callback) are deliberately not patched —
  filtering that array would shift the index and break authentication.
- GmsCore/microG is not touched; the account stays signed in system-wide.
