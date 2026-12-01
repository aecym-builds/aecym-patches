package app.aecym.patches.photos.account

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.Opcode

/**
 * The two account enumeration paths inside Google Photos 8.2.1 that build the
 * list of Google accounts from `AccountManager.getAccountsByType("com.google")`.
 *
 * Both methods contain
 *
 *     const-string  vX, "com.google"
 *     invoke-virtual {v?, vX}, Landroid/accounts/AccountManager;->getAccountsByType(Ljava/lang/String;)[Landroid/accounts/Account;
 *     move-result-object v?
 *
 * The class and method names are R8 output and only valid for the pinned
 * version, so they are used as the primary key. The instruction filters stay as
 * a sanity check: if a future build keeps the names but changes the code, the
 * patch fails instead of silently doing nothing.
 *
 * Sync path: returns `List<String>` of account names, used by the account
 * picker/UI.
 */
@Suppress("unused")
object SyncAccountListFingerprint : Fingerprint(
    definingClass = "Lbvwc;",
    name = "b",
    returnType = "Ljava/util/List;",
    filters = listOf(
        string("com.google"),
        methodCall(
            definingClass = "Landroid/accounts/AccountManager;",
            name = "getAccountsByType",
            returnType = "[Landroid/accounts/Account;",
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
    ),
)

/**
 * Suspend path: same data, delivered through a Kotlin coroutine state machine
 * and returned as `Object`.
 */
@Suppress("unused")
object AsyncAccountListFingerprint : Fingerprint(
    definingClass = "Lbrzc;",
    name = "b",
    returnType = "Ljava/lang/Object;",
    filters = listOf(
        string("com.google"),
        methodCall(
            definingClass = "Landroid/accounts/AccountManager;",
            name = "getAccountsByType",
            returnType = "[Landroid/accounts/Account;",
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
    ),
)
