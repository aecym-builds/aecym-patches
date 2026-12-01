package app.aecym.patches.photos.account

import app.aecym.patches.shared.Constants
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import java.util.logging.Logger

private const val EXTENSION_CLASS = "Lapp/aecym/extension/AccountPolicy;"
private const val FILTER_DESCRIPTOR =
    "([Landroid/accounts/Account;Ljava/lang/String;)[Landroid/accounts/Account;"
private const val ACCOUNT_MANAGER = "Landroid/accounts/AccountManager;"
private const val GET_ACCOUNTS_BY_TYPE = "getAccountsByType"
private const val ACCOUNT_ARRAY = "[Landroid/accounts/Account;"

private val logger = Logger.getLogger("GooglePhotosAccountOptOut")

/**
 * Drops the accounts listed in the `removedAccounts` option from every account
 * list Photos builds.
 *
 * Accounts stay signed in to microG and to every other app; only Photos stops
 * seeing them.
 *
 * The injection is register neutral in shape: the helper takes the array that
 * `getAccountsByType` already returned plus one dead local for the email list,
 * and returns an array of the same type written back into the original result
 * register. No `.locals` / `.registers` change and no new parameter.
 */
@Suppress("unused")
val accountOptOutPatch = patch(
    name = "Account opt-out",
    description = "Removes selected Google accounts from Photos only. They disappear from " +
        "Photos' account picker and backup screen, but stay signed in to microG and every " +
        "other app.",
    default = true,
) {
    compatibleWith(Constants.COMPATIBILITY_GOOGLE_PHOTOS)

    extendWith("extensions/photos-account.mpe")

    val removedAccountsOption = stringOption(
        key = "removedAccounts",
        default = "",
        title = "Accounts to remove from Photos",
        description = "Google account emails to hide from Photos, separated by commas or " +
            "new lines. Example: second@gmail.com, third@gmail.com. Leave empty to keep " +
            "every account.",
        required = false,
    ) { value -> value == null || value.length <= 2000 }

    execute {
        val removed = removedAccountsOption.value.orEmpty().trim()

        // Scratch register for the email constant: v0 in Lbvwc;->b(), which is
        // dead right after the account array is read. Lbrzc;->b(Object) is a
        // coroutine state machine where v0..v2 are live at that point, so it
        // uses v5.
        SyncAccountListFingerprint.method.injectAccountFilter(removed, scratchRegister = 0)
        AsyncAccountListFingerprint.method.injectAccountFilter(removed, scratchRegister = 5)
    }
}

private fun MutableMethod.injectAccountFilter(removedAccounts: String, scratchRegister: Int) {
    val instructions = implementation!!.instructions
    val callIndex = instructions.indexOfFirst { instruction ->
        val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
        reference != null &&
            reference.definingClass == ACCOUNT_MANAGER &&
            reference.name == GET_ACCOUNTS_BY_TYPE &&
            reference.returnType == ACCOUNT_ARRAY
    }
    if (callIndex < 0) {
        throw PatchException("getAccountsByType call not found in $definingClass->$name$returnType")
    }

    val resultInstruction = getInstruction(callIndex + 1)
    if (resultInstruction.opcode != Opcode.MOVE_RESULT_OBJECT) {
        throw PatchException(
            "Expected MOVE_RESULT_OBJECT after getAccountsByType in " +
                "$definingClass->$name$returnType, found ${resultInstruction.opcode}",
        )
    }
    val resultRegister = (resultInstruction as OneRegisterInstruction).registerA
    if (scratchRegister == resultRegister) {
        throw PatchException(
            "Scratch register v$scratchRegister is the result register in " +
                "$definingClass->$name$returnType",
        )
    }

    addInstructions(
        callIndex + 2,
        """
            const-string v$scratchRegister, "${removedAccounts.toSmaliString()}"
            invoke-static {v$resultRegister, v$scratchRegister}, $EXTENSION_CLASS->filterAccounts$FILTER_DESCRIPTOR
            move-result-object v$resultRegister
        """.trimIndent(),
    )

    logger.info(
        "Account opt-out installed in $definingClass->$name$returnType " +
            "(result v$resultRegister, scratch v$scratchRegister)",
    )
}

private fun String.toSmaliString(): String =
    replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
