# Muse navbar patch port: v17.1.0.28.160 -> v20.0.0.10.143

Static reverse-engineering notes only. No APK was patched, built, pushed or device-tested.
Evidence = jadx decompilation of the already-extracted v20 dex files plus a direct DEX
parser (`/data/user/0/ai.antigem/files/usr/tmp/muse20/work/dexparse.py`) used to confirm
exact dex names, signatures and register counts.

## Headline finding

v20 was rebuilt with a **completely different obfuscation dictionary**. The v17 names
(`LX/3C1;`, `LX/2d4;`, `LX/07H;`, ...) no longer exist. More importantly, the **background
helper `LX/07H;.A0D` was inlined** into `AuraFixedNavBar-XiNizjQ`: there is no static call
whose result can simply be swapped for a cloned helper. The patch therefore has to be
restructured (see "Recommended changes" below). The rest of the nav structure — method
name, `hatch-fixed-nav-bar` tag, `rememberAuraTabLayout`, `compactTabRow`, `FixedTabSlot`,
`SpaceTabSlot`, the 9-register combined-clickable call — is **unchanged**.

## Structural questions (asked explicitly)

| Question | Answer | Evidence |
|---|---|---|
| Same method name `AuraFixedNavBar-XiNizjQ`? | **YES** | dex: `Lcom/facebook/aura/tabs/AuraFixedNavBarKt;->AuraFixedNavBar-XiNizjQ(...)` (classes4.dex). jadx only *displays* it as `m2339AuraFixedNavBarXiNizjQ` with comment `renamed from: AuraFixedNavBar-XiNizjQ`. |
| String `hatch-fixed-nav-bar`? | **YES** | `const-string v2, "hatch-fixed-nav-bar"` in the method, and jadx `681.A00(..., "hatch-fixed-nav-bar")` at line 561 of `AuraFixedNavBarKt.java`. |
| Calls `rememberAuraTabLayout`? | **YES** | `AuraTabLayoutKt.rememberAuraTabLayout(Z,LX/6e6;,I,I)LAuraTabLayout;` at pc 0x0180, `move-result-object v24` (layoutRegister = **v24**). |
| Calls `compactTabRow`? | **YES** | `AuraFixedNavBarKt.compactTabRow(LX/6Fz;I)LX/6Fz;` at pc 0x0286, `move-result-object v11` (rowRegister = **v11**). |
| Defines `FixedTabSlot` / `SpaceTabSlot`? | **YES** | Both methods present in `Lcom/facebook/aura/tabs/AuraFixedNavBarKt;` (classes4.dex). |
| Background helper registerCount (v17 expected 5) | **N/A — helper removed/inlined.** No method with signature `(scope, Modifier, AuraTheme)->Modifier` reads `AuraColors.background`; the nav inlines the chain at pc 0x01a6-0x01c2. Closest signature matches (not called by nav, wrong colour) are `LX/3fX;.A02` (regs=7) and `LX/3fW;.A02` (regs=4), both in classes2.dex — see UNVERIFIED. |
| Invoke call register count (v17 expected 3) | **N/A** — there is no static helper call in the nav. The inlined background call is `LX/1fd;->A03(LX/6Fz;JLX/6HM;)LX/6Fz;` with **35c argc=4** (modifier + wide colour(2 regs) + shape). |
| Click-call register count (v17 expected 9) | **9 — UNCHANGED.** `LX/6Ei;->A00` is `invoke-static/range`, argc=9, start register v9+… in `FixedTabSlot` ( Dex units `0x0977 0x031b 0x0018`: opcode 0x77, argc=0x09, index=795, start=v24). Callback is still `startRegister + 7` (8th argument = second `Function0`, the clickable lambda). `SpaceTabSlot` also has one. |
| rowRegister still <= 15? | **YES** — v11. |
| `AuraColors.background` field (J)? | **YES** — `com.facebook.aura.vds.compose.theme.AuraColors` still declares `public final long background`. `AuraTheme` also still exists. |
| `AuraTabItem.matches(AuraTabRootNavKey)`, `Fixed.tab`, `Space.artifact.itemKey`? | **YES** — unchanged (com.facebook.aura.tabs.AuraTabItem, classes4.dex). |

## v17 -> v20 symbol map

Notation: v20 classes are named by their *dex* name (`LX/...;`). Where jadx prints a
Java-style alias (e.g. `InterfaceC02546Fz`), the dex name is given.

### Named app classes (unchanged unless noted)

| v17 | v20 | Dex | Evidence |
|---|---|---|---|
| `com.facebook.aura.tabs.AuraFixedNavBarKt` | unchanged | classes4.dex | decompiled class header |
| `AuraFixedNavBar-XiNizjQ` | unchanged | classes4.dex | dex method list |
| `hatch-fixed-nav-bar` | unchanged | classes4.dex | const-string in method |
| `rememberAuraTabLayout` (`AuraTabLayoutKt`) | unchanged | classes4.dex | static call pc 0x0180 |
| `compactTabRow` | unchanged | classes4.dex | method + call pc 0x0286 |
| `FixedTabSlot`, `SpaceTabSlot` | unchanged | classes4.dex | method list |
| `com.facebook.aura.vds.compose.theme.AuraColors.background : J` | unchanged | classes4.dex | field decl |
| `AuraTheme`, `AuraColors` | unchanged | multiple | field/method refs |
| `com.facebook.aura.ui.HatchSectionScope` | **NOT FOUND** in v20 dex corpus | - | no class def found; the v17 patch never references it directly — harmless |
| `com.facebook.aura.tabs.AuraTabItem.matches` | unchanged | classes4.dex | bridge/default impl |
| `AuraTabItem$Fixed.tab`, `AuraTabItem$Space.artifact.itemKey` | unchanged | classes4.dex | inner class fields |

### Core Compose types / utilities

| v17 symbol | v20 equivalent | Dex | Evidence |
|---|---|---|---|
| `LX/3C1;` Modifier | `LX/6Fz;` | classes3.dex | `interface ... { A00; then(LX/6Fz;)LX/6Fz; }`, used as modifier param everywhere in nav |
| `LX/2d4;` Compose scope/Composer | `LX/6e6;` | classes3.dex | interface with `AjW`, `A7U`, `Aig`, `AdC`, `Aig`, `ABN`; nav param `r55`/`r49`/`r47` |
| `LX/07H;.A0D(LX/2d4;,LX/3C1;,AuraTheme)LX/3C1;` (reads `AuraColors.background`) | **NO LONGER EXISTS as a called helper** — inlined in nav | - | nav smali pc 0x019e-0x01c2: `6Fz.then(6IC.A02)` -> `1CE.A04(h)` -> `AuraTheme.getColors(...)` -> `1fd.A03(...)` -> `1Cc.A00(...)` -> `6vQ.A05(...)`. See UNVERIFIED for signature-only candidates. |
| `LX/2pC;.A03(LX/3C1;,LX/2bW;,J)LX/3C1;` background | `LX/1fd;.A03(LX/6Fz;,J,LX/6HM;)LX/6Fz;` | classes.dex | `decl_X.1fd.java`: `A03(6Fz r6, long j, 6HM r9) -> r6.then(new 6M7(null, r9, 76C.A00, j))`. **Argument order changed**: v17 (modifier, shape, colour) -> v20 (modifier, colour(J), shape). |
| `LX/2pj;.A0B(LX/3C1;,FFFF)LX/3C1;` (rounded padding 16,0,16,6) | `LX/6vQ;.A05(LX/6Fz;,FFFF)LX/6Fz;` | classes3.dex | `decl_X.6vQ.java`: `A05(modifier, f,f2,f3,f4)` = padding(start,top,end,bottom). Also used at nav pc 0x01bf. |
| `LX/2bJ;.A00:LX/2bJ;` shape provider | `LX/6Ix;.A00:LX/6HM;` | classes3.dex | `decl_X.6Ix.java`: static `A00` = `new C6HM(){ ... toString()="RectangleShape" }` |
| `LX/3FK;.A01` row layout join | **NOT FOUND** (signature/name absent) | - | No `LX/3FK;` class and no `A01` call matching a row-join adjacent to `compactTabRow` in v20. Marked FIXME. |
| `LX/2pJ;.A01` drawBehind | `LX/6Nn;.A01(LX/6Fz;,LX/KBo;)LX/6Fz;` | classes3.dex | `C6Nn.java` A01: `inspectableProperties -> "drawBehind"`, callback type `KBo<? super C6M8, Unit>`. |
| `LX/2pJ;.A03` drawWithContent | `LX/6Nn;.A03(LX/6Fz;,LX/KBo;)LX/6Fz;` | classes3.dex | `C6Nn.java` A03: `inspectableProperties -> "drawWithContent"`, callback `KBo<? super C0ns, Unit>`. |
| `LX/JDM;` / `LX/JDN;` draw function interface | `LX/KBo;` (`R invoke(P1)`) | classes7.dex | `KBo.java`: `interface KBo<P1,R> extends C8n6<R> { R invoke(P1); }` |
| `LX/2la;` DrawScope (size getter `AKf`, `getLayoutDirection`) | `LX/C0ns;` (drawWithContent scope, has `AA8()` = drawContent) / `LX/C6M8;` (drawBehind scope) | classes3.dex | `C6Nn.A01` uses `KBo<C6M8,Unit>`, `A03` uses `KBo<C0ns,Unit>`; `C0ns.java` method `AA8()`. Exact `getSize`/`getLayoutDirection` names **NOT VERIFIED** — FIXME. |
| `LX/2RG;.A9T` drawContent | `LX/C0ns;.AA8()` | classes3.dex | `C0ns.java`: `void AA8();` (drawContent), semantically the only drawContent method. **Best candidate — mark FIXME.** |
| `LX/2kc;.A00(scope)` canvas getter | `LX/C6LB;.A00(LX/6Ia;)Landroid/graphics/Canvas;` | classes3.dex | `C6LB.java`: returns `((C6LC) scope).A00`. Signature differs (takes Compose Canvas `LX/6Ia;`, returns Canvas directly, not a holder). FIXME. |
| `LX/2kj;.A00:Landroid/graphics/Canvas;` | `LX/6LC;.A00:Landroid/graphics/Canvas;` (AndroidCanvas) | classes3.dex | `C6LC.java`: `public Canvas A00`. (`LX/7Bf;` also has `Canvas A00` but is a text-drawing wrapper.) FIXME which is the right target. |
| `androidx.compose.runtime.ParcelableSnapshotMutableFloatState.AFu` getter | `AGo()` | classes3.dex | class file: `public final float AGo()` (reads snapshot) |
| `...Adw(float)` setter | `AgX(float)` | classes3.dex | class file: `public final void AgX(float)` |
| `LX/3GU;.A00` combined clickable | `LX/6Ei;.A00(LX/6Em;,LX/6Bp;,LX/6Fz;,LX/31D;,String;,String;,Function0;,Function0;,Z)LX/6Fz;` | classes3.dex | `AbstractC08466Ei.java` A00 (9 params); call in `FixedTabSlot`/`SpaceTabSlot`, invoke-static/range argc=9 |
| `LX/0ih;` haptic (v17 parameter) | `LX/0ih;` | classes4.dex | unchanged type in nav/slot signatures |

### Gesture / pointer-input APIs (MovingLens grab layer)

All v17 names below are **absent** in v20 (different obfuscation dictionary and newer Compose).
Semantic candidates found in the corpus (all in classes3/classes7.dex):

| v17 | v20 candidate | Confidence | Evidence / caveat |
|---|---|---|---|
| `LX/32h;.A53` awaitPointerEventScope | `LX/Kbo;`-family method — **NOT VERIFIED** | low | `A53` only exists on unrelated `LX/J3L;`. FIXME. |
| `LX/3Hm;.A52` awaitPointerEvent | **NOT VERIFIED** | - | `A52` exists only on unrelated `LX/IGm;/LX/IHF;`. FIXME. |
| `LX/3CH;.A04/.A05` PointerChange consume/isConsumed, fields A08/A0A/A0E/A0F/A0G | `LX/3CH;` class still exists (classes4.dex) but field/method names unverified | low | FIXME. |
| `LX/3As;.A03(LX/1K6;)` layout-node getter | **NOT VERIFIED** | - | FIXME. |
| `LX/3Gx;.ALw` touch slop | **NOT VERIFIED** | - | FIXME. |
| `LX/3Gj;` pointerInput modifier element | **NOT VERIFIED** | - | FIXME. |
| `LX/2M4;` Continuation | **NOT VERIFIED** | - | FIXME. |
| `LX/3ID;.A03`, `LX/2PB;.A02`, `LX/2PI;.A04`, `LX/3BA;.A05` coroutine pointer plumbing | **NOT VERIFIED** | - | FIXME. |
| `androidx.compose.ui.input.pointer.PointerInputEventHandler` | unchanged (androidx name) | high | file present in decompiled corpus |
| `kotlin.Unit`, `kotlin.jvm.functions.Function0` | unchanged | high | present |

`androidx.compose.runtime.ParcelableSnapshotMutableFloatState` constructor `(float)` is unchanged.

### Signature-only candidates for the removed helper (NOT the background helper)

| Candidate | Signature | regs | Why rejected |
|---|---|---|---|
| `LX/3fX;.A02` (classes2.dex) | `(LX/6e6;,LX/6Fz;,AuraTheme;)LX/6Fz;` | 7 | Reads `AuraColors.card` and `AuraShapes.card`, **not** `.background`; not called by nav. Used in port only as a *clone host* because its signature is the exact v20 shape of v17 `A0D`. |
| `LX/3fW;.A02` (classes2.dex) | `(LX/6e6;,LX/6Fz;,AuraTheme;)LX/6Fz;` | 4 | Padding helper (`6vQ.A04(gutterWidth, SpacingXsmallPlusNano)`), not background. |

`AuraFixedNavBarKt.compactTabRow` method still has regs=4; nav method has regs=58;
`AuraFixedNavBar-XiNizjQ` ins=10 (10 parameter registers).

## Recommended changes to the patch logic

1. **Do not look for a static `A0D`-style call in the nav.** Instead:
   - Treat `LX/3fX;.A02` as the clone host (exact signature `(6e6,6Fz,AuraTheme)->6Fz`),
     register count **7** (not 5). Inject the custom smali at index 0 with a leading
     `return-object`; the original body becomes unreachable dead code but is harmless.
   - In the nav, find the single `LX/1fd;->A03(LX/6Fz;JLX/6HM;)LX/6Fz;` call (the inlined
     bar background) and replace that one invocation with a 35c call to
     `LX/3fX;->aecymNavCustomColor(LX/6e6;,LX/6Fz;,AuraTheme;)LX/6Fz;` using the composer,
     the incoming modifier and `AuraTheme.INSTANCE`. Keep the surrounding `1Cc.A00` /
     `6vQ.A05` calls intact.
   - Adapted smali (uses `6vQ.A05` for the 16/0/16/6 padding and `1fd.A03` for the
     custom colour, matching the v17 injected body):
       ```
       const/high16 v0, 0x41800000
       const/4 v1, 0x0
       const/high16 v2, 0x40c00000
       invoke-static {p1, v0, v1, v0, v2}, LX/6vQ;->A05(LX/6Fz;FFFF)LX/6Fz;
       move-result-object p1
       sget-object v0, LX/6Ix;->A00:LX/6HM;
       const-wide v1, <packedColor>
       invoke-static {p1, v1, v0}, LX/1fd;->A03(LX/6Fz;JLX/6HM;)LX/6Fz;
       move-result-object v0
       invoke-static {v0}, Lapp/aecym/muse/glass/MovingLens;->outer(Ljava/lang/Object;)Ljava/lang/Object;
       move-result-object v0
       check-cast v0, LX/6Fz;
       return-object v0
       ```
       (v20 `1fd.A03` takes colour **before** shape, and the wide colour occupies v1+v2.)
2. Keep `layoutCalls` (one), `compactCalls` (one), `rowRegister <= 15` (v11) checks — all pass.
3. `rowHook` (`LX/3FK;.A01`) check cannot be satisfied in v20 — replaced with an anchor on
   the `compactTabRow` call result (`move-result-object v11`) in the ported file, FIXME'd.
4. `LX/6Ei;.A00` combined clickable: argc stays 9 and `callbackRegister = start + 7` stays valid.
5. Cosmetic API verification list: replace float-state `AFu/Adw` with `AGo/AgX`; replace
   `LX/2kj;` with `LX/6LC;`; drop the unverifiable gesture entries into FIXMEs.
6. `MovingLens.java`: replace `X.3C1`->`X.6Fz`, `X.2pJ`->`X.6Nn` (A01/A03), `X.JDM/JDN`->`X.KBo`,
   `X.2la`->`X.C0ns`, `X.2RG.A9T`->`X.C0ns.AA8`, `X.2kc.A00`->`X.C6LB.A00`, `X.2kj.A00`->`X.6LC.A00`,
   float state `AFu/Adw`->`AGo/AgX`, `X.3GU` (patch) -> `X.6Ei`; gesture-layer classes stay FIXME.

## UNVERIFIED (kept as v17 names with // FIXME in outputs)

- `LX/3FK;.A01` row layout join — no v20 equivalent found.
- Exact `LX/2la;` DrawScope size getter (`AKf`) and `getLayoutDirection` names.
- Exact `LX/2kc;`/`LX/2kj;` canvas getter/holder pairing (`6LB`/`6LC` are best candidates).
- `LX/2RG;.A9T` -> `LX/C0ns;.AA8()` (semantically drawContent, name unverified as exact port).
- Gesture layer: `LX/32h;.A53`, `LX/3Hm;.A52`, `LX/3CH;.A04/.A05` + fields, `LX/3As;.A03`,
  `LX/3Gx;.ALw`, `LX/3Gj;`, `LX/2M4;`, `LX/3ID;.A03`, `LX/2PB;.A02`, `LX/2PI;.A04`, `LX/3BA;.A05`.
- `com.facebook.aura.ui.HatchSectionScope` (v20 class def not found; unused by patch).
- The exact injected-clone body is **not device-tested** and depends on `LX/3fX;` remaining
  signature-compatible.

## Files produced

- `MAP.md` — this file.
- `CustomColorNavBarPatch.kt` — ported patch (AppTarget 20.0.0.10.143, isExperimental=false).
- `MovingLens.java` — ported extension.
