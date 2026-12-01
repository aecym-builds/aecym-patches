# Aecym Morphe patches

Morphe patch bundle for apps I patch. Built from the official
[Morphe patches template](https://github.com/MorpheApp/morphe-patches-template)
(GPLv3).

## Patches

### Google Photos — “Account opt-out”

Removes individual Google accounts from Photos only, while keeping them signed
in to microG and every other app.

- Target: `com.google.android.apps.photos` 8.2.1.1030128190.
- Accounts listed in `removed_accounts.txt` (Photos' external files dir) are
  dropped from the account picker and backup screen.
- Filters the two `AccountManager.getAccountsByType("com.google")` paths inside
  the app process (sync list + suspend list).
- Does **not** change the GmsCore/microG account chooser (different app), and
  does not stop the OS sync framework from seeing the other accounts.
- No in-app UI yet, see [docs/ACCOUNT-OPT-OUT.md](docs/ACCOUNT-OPT-OUT.md).

Analysis and exact call sites: [docs/REVERSE-ENGINEERING.md](docs/REVERSE-ENGINEERING.md).

## Build

```bash
./gradlew buildAndroid
```

Output: `patches/build/libs/patches-*.mpp`, applied with Morphe Manager or
Morphe Desktop.

Requires a GitHub PAT with `read:packages` for the Morphe Gradle plugin
(`gpr.user` / `gpr.key` in `~/.gradle/gradle.properties`, or `GITHUB_ACTOR` /
`GITHUB_TOKEN` in CI), plus a Java 21 toolchain and an Android SDK for the
`extensions` module.

## License

GPLv3, see [LICENSE](LICENSE) and [NOTICE](NOTICE).
