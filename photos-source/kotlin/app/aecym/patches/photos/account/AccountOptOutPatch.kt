package app.aecym.patches.photos.account

import app.aecym.patches.shared.Constants
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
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
 * Call sites are found by content, never by obfuscated class or method name, so
 * the same patch works on every Photos build that still reads the Google
 * account list through `AccountManager.getAccountsByType("com.google")`. Every
 * method that does so is patched and the patch fails loudly when none is found.
 * The scratch register for the email list is chosen per call site from the
 * method's own dead registers instead of being pinned.
 */
@Suppress("unused")
val accountOptOutPatch = bytecodePatch(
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
        var patched = 0

        classDefForEach { def ->
            if (def.methods.none { it.readsGoogleAccounts() }) return@classDefForEach
            val mutableClass = mutableClassDefBy(def)
            mutableClass.methods.toList().forEach { method ->
                if (!method.readsGoogleAccounts()) return@forEach
                patched += method.injectAccountFilter(removed)
            }
        }

        if (patched == 0) {
            throw PatchException(
                "Account opt-out: no AccountManager.getAccountsByType(\"com.google\") call found",
            )
        }
        logger.info("Account opt-out installed at $patched call site(s)")
    }
}

private fun Method.readsGoogleAccounts(): Boolean {
    val instructions = implementation?.instructions ?: return false
    var hasType = false
    var hasCall = false
    for (instruction in instructions) {
        val reference = (instruction as? ReferenceInstruction)?.reference
        if (reference is StringReference && reference.string == "com.google") hasType = true
        if (reference is MethodReference && reference.isAccountsCall()) hasCall = true
    }
    return hasType && hasCall
}

private fun MethodReference.isAccountsCall() =
    definingClass == ACCOUNT_MANAGER && name == GET_ACCOUNTS_BY_TYPE && returnType == ACCOUNT_ARRAY

/** Returns the number of call sites patched in this method. */
private fun MutableMethod.injectAccountFilter(removedAccounts: String): Int {
    val impl = implementation!!
    // Indexes are collected first and patched from the end so earlier ones stay valid.
    val callIndexes = impl.instructions.withIndex()
        .filter { (_, ins) ->
            val ref = (ins as? ReferenceInstruction)?.reference as? MethodReference
            ref != null && ref.isAccountsCall()
        }
        .map { it.index }

    var done = 0
    for (callIndex in callIndexes.asReversed()) {
        val resultInstruction = implementation!!.instructions.elementAt(callIndex + 1)
        if (resultInstruction.opcode != Opcode.MOVE_RESULT_OBJECT) {
            throw PatchException(
                "Expected MOVE_RESULT_OBJECT after getAccountsByType in " +
                    "$definingClass->$name$returnType, found ${resultInstruction.opcode}",
            )
        }
        val resultRegister = (resultInstruction as OneRegisterInstruction).registerA
        val scratch = pickScratchRegister(callIndex + 2, resultRegister)
            ?: throw PatchException(
                "No dead register for the account filter in $definingClass->$name$returnType",
            )

        addInstructions(
            callIndex + 2,
            """
                const-string v$scratch, "${removedAccounts.toSmaliString()}"
                invoke-static {v$resultRegister, v$scratch}, $EXTENSION_CLASS->filterAccounts$FILTER_DESCRIPTOR
                move-result-object v$resultRegister
            """.trimIndent(),
        )
        logger.info(
            "Account opt-out installed in $definingClass->$name$returnType " +
                "(result v$resultRegister, scratch v$scratch)",
        )
        done++
    }
    return done
}

/**
 * A local register (never a parameter) that is not the result register and is
 * dead at [from]: either never touched again, or first touched by a plain write
 * with no branch in between (a branch could skip that write on one path).
 */
private fun MutableMethod.pickScratchRegister(from: Int, resultRegister: Int): Int? {
    val impl = implementation!!
    val instructions = impl.instructions.toList()
    val paramRegisters = parameterTypes.sumOf { if (it.toString() == "J" || it.toString() == "D") 2 else 1 } +
        (if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1)
    val localCount = impl.registerCount - paramRegisters
    for (candidate in 0 until localCount) {
        if (candidate == resultRegister) continue
        if (isDeadFrom(instructions, from, candidate)) return candidate
    }
    return null
}

private fun Instruction.isBranch(): Boolean {
    val n = opcode.name
    return n.startsWith("goto") || n.startsWith("if-") || n.endsWith("-switch") || n == "throw"
}

private fun isDeadFrom(instructions: List<Instruction>, from: Int, register: Int): Boolean {
    for (i in from until instructions.size) {
        val ins = instructions[i]
        val (reads, writes) = ins.registerUse()
        if (register in reads) return false
        if (register in writes) return true
        if (ins.isBranch()) return false
        if (ins.opcode.name.startsWith("return")) return true
    }
    return true
}

private fun Instruction.registerUse(): Pair<Set<Int>, Set<Int>> {
    val reads = mutableSetOf<Int>()
    val writes = mutableSetOf<Int>()
    val sets = opcode.setsRegister()
    val wide = opcode.setsWideRegister()
    when (this) {
        is FiveRegisterInstruction -> {
            val regs = listOf(registerC, registerD, registerE, registerF, registerG).take(registerCount)
            reads.addAll(regs)
        }
        is RegisterRangeInstruction -> for (r in startRegister until startRegister + registerCount) reads.add(r)
        is ThreeRegisterInstruction -> {
            reads.add(registerB); reads.add(registerC)
            if (sets) { writes.add(registerA); if (wide) writes.add(registerA + 1) } else reads.add(registerA)
        }
        is TwoRegisterInstruction -> {
            reads.add(registerB)
            if (sets) { writes.add(registerA); if (wide) writes.add(registerA + 1) } else reads.add(registerA)
        }
        is OneRegisterInstruction -> {
            if (sets) { writes.add(registerA); if (wide) writes.add(registerA + 1) } else reads.add(registerA)
        }
    }
    return reads to writes
}

private fun String.toSmaliString(): String =
    replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
