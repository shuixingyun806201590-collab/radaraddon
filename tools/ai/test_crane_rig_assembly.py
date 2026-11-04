#!/usr/bin/env python3
"""RIG-1 (PL-013 flat crane): source checks of the crane base assembly / disassembly flow against the RIG-1 card
(Fable review 1-12). The partition itself is tested for real in test_crane_rig_layout.py; the Create side needs the game
(in-game items of the card). These checks guard the order and the rules that the review found would otherwise lose
blocks, chest items or glue.
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
J = ROOT / "src/main/java/com/yourname/radaraddon"
RES = ROOT / "src/main/resources"
ASM = (J / "crane/rig/CraneRigAssembler.java").read_text(encoding="utf-8")
SEARCH = (J / "crane/rig/CraneSearchContraption.java").read_text(encoding="utf-8")
BE = (J / "crane/rig/CraneBaseBlockEntity.java").read_text(encoding="utf-8")
BLOCK = (J / "crane/rig/CraneBaseBlock.java").read_text(encoding="utf-8")
PART = (J / "crane/rig/CranePartEntity.java").read_text(encoding="utf-8")
CON = (J / "crane/rig/CranePartContraption.java").read_text(encoding="utf-8")
ROW = (J / "crane/rig/CraneRigPart.java").read_text(encoding="utf-8")
MOD = (J / "RadarAddonMod.java").read_text(encoding="utf-8")
TABS = (J / "RadarAddonCreativeTabs.java").read_text(encoding="utf-8")
PASS = FAIL = 0


def check(cond, msg):
    global PASS, FAIL
    if cond:
        PASS += 1
    else:
        FAIL += 1
        print("FAIL", msg)


def body(src, sig):
    if sig not in src:
        return ""
    return src.split(sig, 1)[1].split("\n\t}\n", 1)[0]


def ordered(src, *marks):
    idx = [src.find(m) for m in marks]
    return all(i >= 0 for i in idx) and idx == sorted(idx)


# ---- 1 / 2: search only ----
check("return pos.equals(base);" in body(SEARCH, "protected boolean isAnchoringBlockAt(BlockPos pos)"),
      "the base is the anchoring block (the search stops there, no ground / hull)")
check("searchMovedStructure(level, base.relative(facing), null)" in SEARCH, "no forced direction (piston semantics)")
asm = body(ASM, "public static Outcome assemble(")
check("search.removeBlocksFromWorld" not in ASM and "search.startMoving" not in ASM, "the search structure is never removed or started")
check("catch (AssemblyException e) {\n\t\t\treturn new Outcome(null, e.component);" in asm, "Create's own failures go to the player as they are")
# ---- order: layout before any world change; capture all, glue, remove all, discard glue, spawn ----
check(ordered(asm, "CraneRigLayout.layout(", "if (r.error != CraneRigLayout.OK) {", "level.setBlock(", "c.fillFromWorld(",
              "SuperGlueEntity.isGlued(level, p, d, glue);", "c.addGlue(g.getBoundingBox());",
              "c.removeBlocksFromWorld(level, BlockPos.ZERO);", "g.discard();", "level.addFreshEntity(e);"),
      "layout (errors leave the world untouched) -> turn reversed booms -> every part captures -> glue -> every part removes -> glue discarded -> parts spawned")
check("for (CranePartContraption c : cons) {\n\t\t\tfor (SuperGlueEntity g : glue) {" in asm, "every glue box goes to every part (Create trims it)")
check("e.setOwner(base);" in asm and "CraneRigMath.IDENTITY" in asm, "parts spawned owned by the base, at rest")
check("2 | 16" in asm and "TelescopicBoomBlock.TIP" in asm, "reversed booms rewritten without neighbour shape updates")
cl = body(ASM, "static CraneRigLayout.Node classify(")
check("CraneRigLayout.HINGE" in cl and "CraneRigLayout.TIP : CraneRigLayout.SECTION" in cl and "CraneRigLayout.HEAD_HOOK" in cl
      and "return new CraneRigLayout.Node(CraneRigLayout.PLAIN, 0);" in cl and "OrdinanceTel" not in cl,
      "classification: hinge / tip / section / head with hook; everything else (inner bases, ordinance_tel) plain")
# ---- disassembly / lifecycle ----
dis = body(ASM, "public static Outcome disassemble(")
check("!level.isLoaded(pivot)" in dis and 'msg("parts_missing"' in dis and "if (!missing.isEmpty() && !force) {" in dis,
      "a part in an unloaded chunk refuses the whole thing (no half crane), unless the base was broken")
check("is gone (pivot {} loaded): skipped" in dis, "a part whose chunk is loaded but whose entity is gone counts as lost")
check("for (int i = present.size() - 1; i >= 0; i--) {" in dis and "e.disassemble();" in dis and "CraneRigMath.IDENTITY" in dis,
      "deepest part first, at rest")
rm = body(BE, "public void remove()")
check("super.remove();" in rm and "CraneRigAssembler.disassemble(sl, worldPosition, parts, boundNow(), true);" in rm
      and "onChunkUnloaded" not in BE, "base broken -> parts back into the world; chunk unload does nothing")
tk = body(BE, "public void tick()")
check("super.tick();" in tk and "e.setPose(Vec3.atLowerCornerOf(worldPosition.offset(p.pivotRel)), CraneRigMath.IDENTITY);" in tk,
      "the base poses its parts in its own tick (after the entities)")
check("isLiveMinecraftLevel" in tk and "isLiveMinecraftLevel" in body(BE, "public void toggle(") and "isLiveMinecraftLevel" in rm,
      "every base entry point checks isLiveMinecraftLevel")
check("return 0.0F;" in body(BE, "public float calculateStressApplied()"), "no stress number until RIG-3")
cp = body(PART, "private void claimOwner()")
check("claimOwner();" in body(PART, "protected void tickContraption()") and "base.bind(this)" in cp and "level.isLoaded(owner)" in cp,
      "parts claim their base in their own tick (any chunk-load order, both sides)")
check("!level.isClientSide()" in cp and "disassemble();" in cp and "warnOnce" in cp, "orphan part (base gone) puts its blocks back")
check("compound.putLong(NBT_OWNER, owner.asLong());" in PART and 'NBT_OWNER = "CraneRigOwner"' in PART, "owner saved and in the spawn data")
sp = body(PART, "public void setPose(")
check("moved > 1.0e-6" in sp, "RIG-0 fix: an unchanged pose no longer dirties the entity data")
check("public boolean fillFromWorld(Level level, BlockPos anchor, Iterable<BlockPos> worldPositions)" in CON
      and "capture(level, at)" in body(CON, "public boolean fillFromWorld(") and "superglue.add(" in body(CON, "public void addGlue("),
      "each part captures its own blocks; glue boxes moved into the part's frame")
check('"CraneRigParts"' in BE and '"CraneRigAssembled"' in BE and 't.putUUID("Id", id);' in ROW, "part table saved")
# ---- block / registry / assets ----
decl = BLOCK.split("public class", 1)[1].split("{", 1)[0]
check("extends DirectionalKineticBlock implements IBE<CraneBaseBlockEntity>" in decl and "OrdinanceTel" not in decl
      and "import com.yourname.radaraddon.ordnance" not in BLOCK,
      "crane base is a Create kinetic block, not an OrdinanceTelBlock")
check("if (!player.getItemInHand(hand).isEmpty()) {\n\t\t\treturn InteractionResult.PASS;" in BLOCK, "empty hand only")
check('"crane_base", com.yourname.radaraddon.crane.rig.CraneBaseBlock::new' in MOD and "CRANE_BASE_BE" in MOD
      and "RadarAddonMod.CRANE_BASE_ITEM" in TABS, "block / item / block entity registered, in the creative tab")
for rel in ("assets/radaraddon/blockstates/crane_base.json", "assets/radaraddon/models/item/crane_base.json",
            "data/radaraddon/loot_tables/blocks/crane_base.json", "data/radaraddon/recipes/crane_base.json"):
    p = RES / rel
    check(p.is_file() and json.loads(p.read_text(encoding="utf-8")) is not None, "asset " + rel)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["block.radaraddon.crane_base", "radaraddon.crane_base.tooltip"] + [
        "message.radaraddon.crane_base." + k for k in ("assembled", "disassembled", "no_structure", "empty_joint", "joint_taken",
                                                     "too_many_parts", "parts_missing")]
    miss = [k for k in keys if k not in d]
    check(not miss, f"{lang}: crane base keys {miss}")
check("net.minecraft.client" not in ASM + SEARCH + BE + BLOCK + PART + CON + ROW, "common classes carry no client classes")

print(f"test_crane_rig_assembly: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
