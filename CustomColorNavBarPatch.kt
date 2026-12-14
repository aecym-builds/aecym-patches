package app.aecym.muse

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.stringOption
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.instruction.BuilderInstruction35c
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.reference.ImmutableMethodReference

// v20 (20.0.0.10.143) obfuscation. The v17 helper LX/07H;.A0D was inlined into the
// composable; LX/3fX;.A02 is only used as a signature-compatible clone host.
private const val CUSTOMCOLOR_NAV = "Lcom/facebook/aura/tabs/AuraFixedNavBarKt;"
private const val CUSTOMCOLOR_HELPER = "LX/3fX;"
private const val CUSTOMCOLOR_CLONE = "aecymNavCustomColor"
private const val CUSTOMCOLOR_MODIFIER = "LX/6Fz;"
private const val CUSTOMCOLOR_SCOPE = "LX/6e6;"
private const val CUSTOMCOLOR_THEME = "Lcom/facebook/aura/vds/compose/theme/AuraTheme;"
private const val CUSTOMCOLOR_BG = "LX/1fd;"
private const val CUSTOMCOLOR_PADDING = "LX/6vQ;"
private const val CUSTOMCOLOR_SHAPE = "LX/6Ix;"
private const val CUSTOMCOLOR_SHAPE_TYPE = "LX/6HM;"

private object CustomColorNavBar : Fingerprint(
    definingClass = CUSTOMCOLOR_NAV,
    name = "AuraFixedNavBar-XiNizjQ",
    returnType = "V",
    filters = listOf(string("hatch-fixed-nav-bar")),
)

/** v20 equivalent signature of the old LX/07H;.A0D helper (clone host, see MAP.md). */
private object CustomColorBackground : Fingerprint(
    definingClass = CUSTOMCOLOR_HELPER,
    name = "A02",
    returnType = CUSTOMCOLOR_MODIFIER,
    parameters = listOf(CUSTOMCOLOR_SCOPE, CUSTOMCOLOR_MODIFIER, CUSTOMCOLOR_THEME),
)

/** Version-pinned draft. No credentials, networking, storage or global theme changes. */
@Suppress("unused")
val museCustomColorNavBar = patch(
    name = "Floating bottom bar",
    description = "Custom-colour rounded bar with an animated draggable bubble. Grab the bubble, drag and lift to switch tabs. Ported to 20.0.0.10.143 from the device-tried 17.0.0.10.160/17.1.0.28.160 implementation; statically checked against the v20 dex but NOT device-tested. Cosmetic glass look, no backdrop blur.",
    default = true,
) {
    extendWith("moving-lens.mpe")
    compatibleWith(
        Compatibility(
            name = "Muse from Meta",
            packageName = "com.facebook.aura",
            apkFileType = ApkFileType.APK,
            appIconColor = 0x2563EB,
            targets = listOf(AppTarget(version = "20.0.0.10.143", isExperimental = false)),
        ),
    )

    val navbarColor by stringOption(
        key = "navbarColor",
        default = "#8A5CE0",
        title = "Navbar color",
        description = "Choose #RRGGBB. Keyboard violet by default. Fixed 85% opacity. Repatch to change.",
        required = true,
        values = linkedMapOf("Keyboard violet" to "#8A5CE0", "Ocean blue" to "#2563EB", "Emerald" to "#059669", "Rose" to "#E11D48", "Smoky grey" to "#374151"),
        validator = { it != null && Regex("^#[0-9A-Fa-f]{6}$").matches(it) },
    )

    execute {
        val rgb = checkNotNull(navbarColor).removePrefix("#").toLong(16)
        val packedColor = "0x" + java.lang.Long.toHexString((0xD9000000L or rgb) shl 32) + "L"
        val nav = CustomColorNavBar.method
        val original = CustomColorBackground.originalMethod
        val helperClass = CustomColorBackground.classDef
        check(helperClass.methods.none { it.name == CUSTOMCOLOR_CLONE }) { "Tint helper already exists; use an unpatched APK." }
        val implementation = checkNotNull(original.implementation)
        // v20: the v17 helper had 5 registers; the signature-compatible clone host LX/3fX;.A02 has 7.
        check(implementation.registerCount == 7) { "Unexpected background helper register layout (expected 7)." }
        // Keep the theme-colour safety check, adapted: v20 reads colours via AuraTheme.getColors().
        // The clone body below is fully overwritten, so the exact read opcode is not asserted.
        check(classDefBy("Lcom/facebook/aura/vds/compose/theme/AuraColors;")
            .fields.any { it.name == "background" && it.type == "J" }) { "Theme background field missing." }

        val backgroundClass = classDefBy(CUSTOMCOLOR_BG)
        check(backgroundClass.methods.any { it.name == "A03" && it.returnType == CUSTOMCOLOR_MODIFIER &&
            it.parameterTypes.map { p -> p.toString() } == listOf(CUSTOMCOLOR_MODIFIER, "J", CUSTOMCOLOR_SHAPE_TYPE)
        }) { "Expected background modifier utility (LX/1fd;.A03) is missing." }
        check(classDefBy(CUSTOMCOLOR_PADDING).methods.any { it.name == "A05" &&
            it.parameterTypes.map { p -> p.toString() } == listOf(CUSTOMCOLOR_MODIFIER, "F", "F", "F", "F")
        }) { "Expected padding utility (LX/6vQ;.A05) is missing." }
        check(classDefBy(CUSTOMCOLOR_SHAPE).fields.any { it.name == "A00" && it.type == CUSTOMCOLOR_SHAPE_TYPE }) {
            "Expected shape provider (LX/6Ix;.A00) is missing."
        }

        // The v20 nav inlines the background chain instead of calling a helper.
        // Replace the inlined LX/1fd;.A03 background application with a call to our clone.
        val navImpl = checkNotNull(nav.implementation)
        val navCode = navImpl.instructions.toList()
        val bgCalls = navCode.withIndex().filter { (_, instruction) ->
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            instruction.opcode == Opcode.INVOKE_STATIC && reference?.definingClass == CUSTOMCOLOR_BG &&
                reference.name == "A03" &&
                reference.parameterTypes.map { it.toString() } == listOf(CUSTOMCOLOR_MODIFIER, "J", CUSTOMCOLOR_SHAPE_TYPE)
        }
        check(bgCalls.size == 1) { "Expected exactly one inlined tab-bar background call, found ${bgCalls.size}." }
        val (invokeIndex, instruction) = bgCalls.single()
        val invoke = instruction as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
        // v20 35c argc for A03 is 4 (modifier + wide colour + shape); the v17 3-register
        // helper call no longer exists. The injected clone body only reads its modifier
        // parameter, so the other two arguments can be harmless low scratch registers.
        check(invoke.registerCount == 4) { "Unexpected inlined background arity." }
        val modifierRegister = invoke.registerC
        check(modifierRegister <= 15) { "Modifier register out of 35c range." }

        // Copy at patch time from the user's APK. No proprietary app implementation is shipped here.
        // Only the new private-to-this-use clone receives the alpha change; the shared helper is untouched.
        val tinted = MutableMethod(original)
        tinted.setName(CUSTOMCOLOR_CLONE)
        tinted.addInstructions(0, """
            const/high16 v0, 0x41800000
            const/4 v1, 0x0
            const/high16 v2, 0x40c00000
            invoke-static {p1, v0, v1, v0, v2}, $CUSTOMCOLOR_PADDING->A05(${CUSTOMCOLOR_MODIFIER}FFFF)$CUSTOMCOLOR_MODIFIER
            move-result-object p1
            sget-object v0, $CUSTOMCOLOR_SHAPE->A00:$CUSTOMCOLOR_SHAPE_TYPE
            const-wide v1, $packedColor
            invoke-static {p1, v1, v0}, $CUSTOMCOLOR_BG->A03(${CUSTOMCOLOR_MODIFIER}J$CUSTOMCOLOR_SHAPE_TYPE)$CUSTOMCOLOR_MODIFIER
            move-result-object v0
            invoke-static {v0}, Lapp/aecym/muse/glass/MovingLens;->outer(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v0
            check-cast v0, $CUSTOMCOLOR_MODIFIER
            return-object v0
        """)
        helperClass.methods.add(tinted)

        // Move correctly-typed values into three low registers (35c is nibble-only):
        // v0 = Composer (p7), v3 = Modifier, v10 = AuraTheme.INSTANCE.
        // The original A03 call is gone, so these three registers are dead at this point.
        nav.addInstructions(invokeIndex, """
            move-object/from16 v0, p7
            move-object/from16 v3, v$modifierRegister
            sget-object v10, $CUSTOMCOLOR_THEME->INSTANCE:$CUSTOMCOLOR_THEME
        """)
        nav.replaceInstruction(
            invokeIndex + 3,
            BuilderInstruction35c(
                Opcode.INVOKE_STATIC, 3, 0, 3, 10, 0, 0,
                ImmutableMethodReference(CUSTOMCOLOR_HELPER, CUSTOMCOLOR_CLONE,
                    listOf(CUSTOMCOLOR_SCOPE, CUSTOMCOLOR_MODIFIER, CUSTOMCOLOR_THEME), CUSTOMCOLOR_MODIFIER),
            ),
        )

        // Version-pinned shared animated drawing extension. Does not replace any click handlers.
        val lensType = "Lapp/aecym/muse/glass/MovingLens;"
        val navCode2 = nav.implementation!!.instructions.toList()
        fun refAt(index: Int): MethodReference? = (navCode2[index] as? ReferenceInstruction)?.reference as? MethodReference
        val layoutCalls = navCode2.indices.filter { refAt(it)?.let { r ->
            r.definingClass == "Lcom/facebook/aura/tabs/AuraTabLayoutKt;" && r.name == "rememberAuraTabLayout"
        } == true }
        check(layoutCalls.size == 1) { "Expected one tab layout hook" }
        val layoutIndex = layoutCalls.single()
        val layoutRegister = (navCode2[layoutIndex + 1] as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction)?.registerA
            ?: error("Expected layout move-result")
        val compactCalls = navCode2.indices.filter { refAt(it)?.let { r ->
            r.definingClass == CUSTOMCOLOR_NAV && r.name == "compactTabRow"
        } == true }
        check(compactCalls.size == 1) { "Expected one compact tab row" }
        val compactIndex = compactCalls.single()
        val rowRegister = (navCode2[compactIndex + 1] as? com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction)?.registerA
            ?: error("Expected row move-result")
        check(rowRegister <= 15) { "Unexpected row register" }
        // FIXME: the v17 row-layout join anchor LX/3FK;.A01 has no verified v20 equivalent.
        // Anchor on the compactTabRow result instead (rowRegister is v11 in v20).
        val rowHook = compactIndex + 2
        // Verify every reflection-bound cosmetic API before accepting this exact app version.
        for ((type, method) in listOf(
            "LX/6Nn;" to "A01", "LX/6Nn;" to "A03", "LX/0ns;" to "AA8",
            "LX/KBo;" to "invoke", "LX/6LB;" to "A00",
        )) check(classDefBy(type).methods.any { it.name == method }) { "Required cosmetic hook missing: $type $method" }
        check(classDefBy("LX/6LC;").fields.any { it.name == "A00" && it.type == "Landroid/graphics/Canvas;" }) {
            "Native drawing canvas hook missing (LX/6LC;.A00)."
        }
        for ((type, method) in listOf(
            "Landroidx/compose/runtime/ParcelableSnapshotMutableFloatState;" to "AGo",
            "Landroidx/compose/runtime/ParcelableSnapshotMutableFloatState;" to "AgX",
        )) check(classDefBy(type).methods.any { it.name == method }) { "Required float-state hook missing: $type $method" }

        // Descending insertions keep indexes anchored to original code.
        nav.addInstructions(rowHook, """
            invoke-static {v$rowRegister}, $lensType->row(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$rowRegister
            check-cast v$rowRegister, $CUSTOMCOLOR_MODIFIER
        """)
        nav.addInstructions(layoutIndex + 2, "invoke-static/range {v$layoutRegister .. v$layoutRegister}, $lensType->layout(Ljava/lang/Object;)V")
        nav.addInstructions(0, "invoke-static/range {p0 .. p0}, $lensType->root(Ljava/lang/Object;)V")

        // Capture existing slot click callbacks. Never replace original gesture/semantic handlers.
        // v20 combined clickable is LX/6Ei;.A00; still 9 registers, callback at start + 7.
        for (slotName in listOf("FixedTabSlot", "SpaceTabSlot")) {
            val slot = app.morphe.patcher.patch.mutableClassDefBy(CUSTOMCOLOR_NAV).methods.single { it.name == slotName }
            val slotCode = slot.implementation!!.instructions.toList()
            val clickCalls = slotCode.withIndex().filter { (_, instruction) ->
                val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
                reference?.definingClass == "LX/6Ei;" && reference.name == "A00"
            }
            check(clickCalls.size == 1) { "Expected one combined clickable in $slotName" }
            val (index, instruction) = clickCalls.single()
            val range = instruction as? com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
                ?: error("Expected range click arguments in $slotName")
            check(range.registerCount == 9) { "Unexpected click argument count" }
            val callbackRegister = range.startRegister + 7
            slot.addInstructions(index,
                "invoke-static/range {v$callbackRegister .. v$callbackRegister}, $lensType->capture(Ljava/lang/Object;)V")
        }
        // FIXME: the v17 gesture API classes below were not found under the same names in v20
        // (LX/32h;.A53, LX/3Hm;.A52, LX/3CH;.A04/.A05, LX/3As;.A03, LX/3Gx;.ALw).
        // Presence is checked via the reflection layer in MovingLens.java at runtime instead.
    }
}

/** Parameter registers start at (registerCount - parameterCount); composer is parameter 7. */
private fun implementationRegisterCount(implementation: com.android.tools.smali.dexlib2.iface.MethodImplementation,
                                        parameterCount: Int): Int = implementation.registerCount - parameterCount
