# Account opt-out — how it works

## What the user sees

Nothing changes by default. Photos lists every account microG provides.

Accounts listed in

```
/sdcard/Android/data/com.google.android.apps.photos/files/removed_accounts.txt
```

are dropped from every account list Photos builds (account picker, Back up &
sync screen). microG is not touched: the account stays signed in to the device
and to other apps.

## Editing the list

One email per line. `#` starts a comment. Missing or empty file = keep all.

```bash
adb shell "mkdir -p /sdcard/Android/data/com.google.android.apps.photos/files"
adb shell "printf 'second@gmail.com\nthird@gmail.com\n' > /sdcard/Android/data/com.google.android.apps.photos/files/removed_accounts.txt"
```

Or edit the same file with MT Manager (root) — no reboot, no app restart: the
file is re-read when its modification time changes, on the next account query.

## Patch mechanics

Two injection points (see docs/REVERSE-ENGINEERING.md), both right after the
`move-result-object` of `AccountManager.getAccountsByType("com.google")`:

```smali
invoke-static {vRESULT}, Lapp/aecym/extension/AccountPolicy;->filterAccounts([Landroid/accounts/Account;)[Landroid/accounts/Account;
move-result-object vRESULT
```

One array in, one array out, same register. Register neutral: no `.locals` or
`.registers` edit, no scratch register, no parameter change.

## Not done yet

- No in-app UI: Photos settings is Compose (`SettingsActivityV2`), adding a row
  is a separate, larger change.
- Removing the account that is currently uploading does not yet switch the
  backup account; the filter only controls what Photos lists and offers.
