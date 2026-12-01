# Reverse engineering notes — Google Photos 8.2.1.1030128190

APK analysed: `com.google.android.apps.photos_8.2.1.1030128190-52721946`
(versionCode `52721946`, minSdk 24, targetSdk 37, universal arm64/armeabi/x86/x86_64).

The APK ships 9 dex files (`classes.dex` … `classes9.dex`). Searching every
`AccountManager` method reference gives exactly:

| dex | class | method | call |
|---|---|---|---|
| classes2 | `Lbxem;` | `onReceive(Context,Intent)` | `getAccounts()` |
| classes2 | `Lbxen;` | `onReceive(Context,Intent)` | `getAccounts()` |
| classes2 | `Lbwyk;` | `a(Object)` | `getAccountsByTypeForPackage("com.google", pkg)` |
| classes7 | `Lbvwc;` | `b()Ljava/util/List;` | `getAccountsByType("com.google")` |
| classes7 | `Lbrzc;` | `b(Ljava/lang/Object;)Ljava/lang/Object;` | `getAccountsByType("com.google")` |

## Patched: the two `getAccountsByType("com.google")` sites

Both belong to the same account SDK (logs under the tag `GnpSdk`, classes are
obfuscated and change every release).

### 1. Sync list — `Lbvwc;->b()Ljava/util/List;`

```smali
.method public final b()Ljava/util/List;
    .locals 4
    ...
    invoke-static {p0}, Landroid/accounts/AccountManager;->get(Landroid/content/Context;)Landroid/accounts/AccountManager;
    move-result-object p0
    const-string v0, "com.google"
    invoke-virtual {p0, v0}, Landroid/accounts/AccountManager;->getAccountsByType(Ljava/lang/String;)[Landroid/accounts/Account;
    move-result-object p0                     # <- result register v4 (p0)
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    new-instance v0, Ljava/util/ArrayList;      # v0 dead here, safe as scratch
    array-length v1, p0
    ...
```

Builds `List<String>` of account names, used by the account picker/UI.

### 2. Suspend list — `Lbrzc;->b(Ljava/lang/Object;)Ljava/lang/Object;`

Coroutine state machine (`packed-switch` on `$cid`), `.locals 6`. The relevant
branch:

```smali
    invoke-static {p0}, Landroid/accounts/AccountManager;->get(Landroid/content/Context;)Landroid/accounts/AccountManager;
    move-result-object p0
    const-string p1, "com.google"
    invoke-virtual {p0, p1}, Landroid/accounts/AccountManager;->getAccountsByType(Ljava/lang/String;)[Landroid/accounts/Account;
    move-result-object p0                     # <- result register v4 (p0)
    invoke-virtual {p0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    new-instance p1, Ljava/util/ArrayList;     # v0 dead here, safe as scratch
    array-length v0, p0
    ...
```

Also builds the name list, for callers that use the suspend API (`bvwb;->a(Lcuzp;)`).

Injecting `filterAccounts` right after `move-result-object` makes both paths
return a single-element list, so every consumer (UI, picker, sync selection) only
ever sees the target account.

## Deliberately not patched

- `Lbxem;` / `Lbxen;` `onReceive` read `account_index` from an Intent and index
  into `AccountManager.getAccounts()` (all types). Filtering this array shifts the
  index and breaks the OAuth callback, so it must stay untouched.
- `Lbwyk;` queries `getAccountsByTypeForPackage`. The array is consumed by a
  Flowable chain; the local registers at the call site are live in surrounding
  branches, so a safe scratch register cannot be guaranteed across versions. It
  is an availability check, not the UI list.
- `AccountPicker` / `ChooseAccountActivity` live in the GmsCore (microG) process.
  They cannot be filtered from the Photos APK.

## Register safety of the injection

`filterAccounts(Account[], String) -> Account[]` takes the array plus one local
(`v0`, dead at both sites) and writes the result back into the original destination
register. No `.locals`/`.registers` change, no new parameter, no `p`-alias shift.
The patch refuses to apply if the instruction after `getAccountsByType` is not
`MOVE_RESULT_OBJECT` or if the method has no local register to spare.
