#!/usr/bin/env python3
"""RIG-1/2 (PL-013 flat crane): source checks of the crane base assembly / disassembly flow against the RIG-1 card
(Fable review 1-12), and of RIG-2's joints, sync, save, disassembly pose, render extras and debug command. The partition itself is tested for real in test_crane_rig_layout.py; the Create side needs the game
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
CMD = (J / "crane/rig/CraneRigCommands.java").read_text(encoding="utf-8")
SPIKE = (J / "crane/rig/CraneRigSpike.java").read_text(encoding="utf-8")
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
check("catch (AssemblyException e) {\n\t\t\treturn failed(base, e.component," in asm and "return new Outcome(null, message);" in ASM, "Create's own failures go to the player as they are")
# ---- order: layout before any world change; capture all, glue, remove all, discard glue, spawn ----
check(ordered(asm, "CraneRigLayout.layout(", "if (r.error != CraneRigLayout.OK) {", "level.setBlock(", "c.fillFromWorld(",
              "SuperGlueEntity.isGlued(level, p, d, glue);", "glueBoxes.add(g.getBoundingBox().move(-base.getX(), -base.getY(), -base.getZ()));",
              "c.removeBlocksFromWorld(level, BlockPos.ZERO);", "g.discard();", "level.addFreshEntity(e);"),
      "layout (errors leave the world untouched) -> turn reversed booms -> every part captures -> glue -> every part removes -> glue discarded -> parts spawned")
# 11-04 flip (in game: assembled once, then "joint ... empty" at the luff hinge - Create's removeBlocksFromWorld trims each
# part's glue to its own blocks and drops boxes <= 1.01, so glue across every joint was gone after one disassembly)
check("List.copyOf(glueBoxes)" in asm and "for (CranePartContraption c : cons) {\n\t\t\tfor (SuperGlueEntity g : glue) {" not in asm,
      "the crane's glue as built goes to the base, not into the parts")
dis = body(ASM, "public static Outcome disassemble(")
check(0 <= dis.find("e.disassemble();") < dis.find("for (AABB g : glue) {")
      and "CraneRigKinematics.restBox(facing.get3DDataValue(), slew," in dis and "level.addFreshEntity(new SuperGlueEntity(level, new AABB(" in dis,
      "disassembly: the parts first, then the crane's glue as built, turned with the crane (restBox)")
check('NBT_GLUE = "CraneRigGlue"' in BE and "compound.put(NBT_GLUE, g);" in BE and "compound.contains(NBT_GLUE, Tag.TAG_LIST)" in BE
      and "glue.clear();\n\t\t\tglue.addAll(o.glue());" in BE and BE.count("boundNow(), false, glue)") == 1 and BE.count("boundNow(), true, glue);") == 1,
      "the base keeps the glue (new key CraneRigGlue, server save only), takes it on assembly, hands it to both disassembly paths")
check("e.setOwner(base);" in asm and "CraneRigMath.IDENTITY" in asm, "parts spawned owned by the base, at rest")
check("2 | 16" in asm and "TelescopicBoomBlock.TIP" in asm, "reversed booms rewritten without neighbour shape updates")
cl = body(ASM, "static CraneRigLayout.Node classify(")
check("CraneRigLayout.HINGE" in cl and "CraneRigLayout.TIP : CraneRigLayout.SECTION" in cl and "CraneRigLayout.HEAD_HOOK" in cl
      and "return new CraneRigLayout.Node(CraneRigLayout.PLAIN, 0);" in cl and "OrdinanceTel" not in cl,
      "classification: hinge / tip / section / head with hook; everything else (inner bases, ordinance_tel) plain")
# ---- disassembly / lifecycle ----
dis = body(ASM, "public static Outcome disassemble(")
check("!level.isLoaded(pivot)" in dis and 'msg("parts_missing"' in dis and "boolean refused = !missing.isEmpty() && !force;" in dis and "if (refused) {" in dis,
      "a part in an unloaded chunk refuses the whole thing (no half crane), unless the base was broken")
check("is gone (pivot {} loaded): skipped" in dis, "a part whose chunk is loaded but whose entity is gone counts as lost")
check("for (int i = present.length - 1; i >= 0; i--) {" in dis and "e.disassemble();" in dis
      and "CraneRigKinematics.restPose(facing.get3DDataValue(), CraneRigPart.rows(table), slew)" in dis
      and "e.snapPose(new Vec3(base.getX() + a[0], base.getY() + a[1], base.getZ() + a[2]), rest[i].q);" in dis,
      "deepest part first, in the disassembly pose (RIG-2: slew snapped to a quarter, other joints 0)")
rm = body(BE, "public void remove()")
check("super.remove();" in rm and "CraneRigAssembler.disassemble(sl, worldPosition, facing(), parts, jointValue(0), boundNow(), true, glue);" in rm
      and "onChunkUnloaded" not in BE, "base broken -> parts back into the world; chunk unload does nothing")
check(0 <= rm.find("try {") < rm.find("CraneRigAssembler.disassemble(") < rm.find("} catch (RuntimeException e) {")
      and 'CraneRigProbeLog.error(worldPosition, "putting back (base broken)", e);' in rm,
      "base broken: a throw while putting back is logged in full, not a server crash (11-04 review 1)")
tk = body(BE, "public void tick()")
check("super.tick();" in tk and ordered(tk, "s.step();", "CraneRigKinematics.solve(facing().get3DDataValue(), rows, s.values());",
                                        "e.setPose(new Vec3(worldPosition.getX() + a[0]"),
      "the base poses its parts in its own tick (after the entities): servos, kinematics, then setPose (RIG-2)")
check("isLiveMinecraftLevel" in tk and "isLiveMinecraftLevel" in body(BE, "public void toggle(") and "isLiveMinecraftLevel" in rm,
      "every base entry point checks isLiveMinecraftLevel")
check("return KineticDriveMath.STRESS_IMPACT;" in body(BE, "public float calculateStressApplied()"), "stress: none until RIG-3, from RIG-3 4 SU per RPM like a bearing")
cp = body(PART, "private void claimOwner()")
check("claimOwner();" in body(PART, "protected void tickContraption()") and "base.bind(this)" in cp and "level.isLoaded(owner)" in cp,
      "parts claim their base in their own tick (any chunk-load order, both sides)")
check("!level.isClientSide()" in cp and "disassemble();" in cp and "warnOnce" in cp, "orphan part (base gone) puts its blocks back")
check("compound.putLong(NBT_OWNER, owner.asLong());" in PART and 'NBT_OWNER = "CraneRigOwner"' in PART, "owner saved and in the spawn data")
sp = body(PART, "public void setPose(")
check("moved > 1.0e-6" in sp, "RIG-0 fix: an unchanged pose no longer dirties the entity data")
check("public boolean fillFromWorld(Level level, BlockPos anchor, Iterable<BlockPos> worldPositions)" in CON
      and "capture(level, at)" in body(CON, "public boolean fillFromWorld(") and "addGlue" not in CON + ASM and "superglue" not in CON,
      "each part captures its own blocks; 11-04 flip: the parts carry no glue (Create cut it at every joint on the way back)")
check('"CraneRigParts"' in BE and '"CraneRigAssembled"' in BE and 't.putUUID("Id", id);' in ROW, "part table saved")
# ---- block / registry / assets ----
decl = BLOCK.split("public class", 1)[1].split("{", 1)[0]
# RIG-6 flips the parent (six-way FACING -> HorizontalKineticBlock: a horizontal redstone front, the crane on top)
check("extends HorizontalKineticBlock implements IBE<CraneBaseBlockEntity>" in decl and "OrdinanceTel" not in decl
      and "import com.yourname.radaraddon.ordnance" not in BLOCK,
      "crane base is a Create kinetic block, not an OrdinanceTelBlock")
use = body(BLOCK, "public InteractionResult use(")
check("if (!player.getItemInHand(hand).isEmpty()) {" in use and use.find("return InteractionResult.PASS;") < use.find("withBlockEntityDo(")
      and '"message.radaraddon.crane_base.empty_hand"' in use, "empty hand only; with something else in hand a hint, then PASS (11-04)")
check("player.displayClientMessage(o.message(), false);" in BE, "outcome in the chat (11-04: the action bar line was missed)")
tg = body(BE, "public void toggle(@Nullable ServerPlayer player)")
check(0 <= tg.find("try {") < tg.find("CraneRigAssembler.assemble(sl, worldPosition, facing());") < tg.find("} catch (RuntimeException e) {")
      and "CraneRigProbeLog.error(worldPosition," in tg and 'CraneRigAssembler.msg("internal_error")' in tg
      and "LOG.error(" in body((J / "crane/rig/CraneRigProbeLog.java").read_text(encoding="utf-8"), "public static void error("),
      "an assembler throw is logged in full (ERROR, always) and reported, not a server crash (11-04)")
# ---- 11-04 study of Create's bearing / CBC's cannon mount: the same assembly pattern ----
check("if (!player.mayBuild()) {" in use and "if (player.isShiftKeyDown()) {" in use and "be.requestToggle(sp)" in use
      and "be.toggle(" not in use, "right click as Create's bearing: building rights, sneak passes, assembled on the next tick")
tk2 = body(BE, "public void tick()")
check(tk2.find("if (toggleNextTick && level instanceof ServerLevel sl) {") >= 0
      and tk2.find("if (toggleNextTick && level instanceof ServerLevel sl) {") < tk2.find("CraneRigServo s = servo;"),
      "toggle runs in the block entity's tick, before the assembled check (assembleNextTick)")
check("implements com.simibubi.create.content.contraptions.IDisplayAssemblyExceptions" in BE
      and "lastException = o.ok() ? null : new com.simibubi.create.content.contraptions.AssemblyException(o.message());" in BE
      and "AssemblyException.write(compound, lastException);" in BE and "AssemblyException.read(compound);" in BE
      and "addExceptionToTooltip(tooltip)" in BE, "failure kept for Create's goggles and synced, as on a bearing")
check('msg("assembled_root_only", world.size())' in ASM and 'msg("no_structure", dir(facing))' in ASM,
      "one part only: glue hint; nothing in front: which face is the front (11-04)")
check('"crane_base", com.yourname.radaraddon.crane.rig.CraneBaseBlock::new' in MOD and "CRANE_BASE_BE" in MOD
      and "RadarAddonMod.CRANE_BASE_ITEM" in TABS, "block / item / block entity registered, in the creative tab")
bs = json.loads((RES / "assets/radaraddon/blockstates/crane_base.json").read_text(encoding="utf-8"))
# RIG-6 flips this item (card 4): 8 variants (front x lit), unlit crane_base / lit crane_base_powered, an own model
check(all(v["model"] == "radaraddon:block/crane_base" + ("_powered" if k.endswith("powered=true") else "")
          for k, v in bs["variants"].items()) and len(bs["variants"]) == 8
      and json.loads((RES / "assets/radaraddon/models/block/crane_base.json").read_text(encoding="utf-8"))["parent"] == "block/block",
      "own model (11-04, RIG-6): a Create bearing plate on top, gearbox shaft faces, a redstone lamp front - no longer the turret's look")
for rel in ("assets/radaraddon/blockstates/crane_base.json", "assets/radaraddon/models/item/crane_base.json", "assets/radaraddon/models/block/crane_base.json",
            "data/radaraddon/loot_tables/blocks/crane_base.json", "data/radaraddon/recipes/crane_base.json"):
    p = RES / rel
    check(p.is_file() and json.loads(p.read_text(encoding="utf-8")) is not None, "asset " + rel)
for lang in ("zh_cn", "en_us"):
    d = json.loads((RES / f"assets/radaraddon/lang/{lang}.json").read_text(encoding="utf-8"))
    keys = ["block.radaraddon.crane_base", "radaraddon.crane_base.tooltip"] + [
        "message.radaraddon.crane_base." + k for k in ("assembled", "disassembled", "no_structure", "empty_joint", "joint_taken",
                                                     "too_many_parts", "parts_missing", "assembled_root_only", "empty_hand")] + [
        "radaraddon.direction." + d for d in ("up", "down", "north", "south", "west", "east")]
    miss = [k for k in keys if k not in d]
    check(not miss, f"{lang}: crane base keys {miss}")
check("net.minecraft.client" not in ASM + SEARCH + BE + BLOCK + PART + CON + ROW + CMD, "common classes carry no client classes")

# ---- RIG-2: joints, sync, save, disassembly, render, debug command (card section 4, source checks) ----
rd_pre = body(BE, "protected void read(CompoundTag compound, boolean clientPacket)")
stop = tk.split("} else if (!moving && wasMoving) {", 1)[1].split("}", 1)[0] if "} else if (!moving && wasMoving) {" in tk else ""
check(BE.count("sendData();") == 4 and "sendData();" in body(BE, "private void commanded(String source)")
      and "if (moving && ++syncAge >= SYNC_TICKS) {" in tk and "static final int SYNC_TICKS = 40;" in BE
      and "sendData();" in stop and "setChanged();" in stop and "sendData();" in body(BE, "public void toggle("),
      "sendData only on a command, every 40 ticks while a joint moves, when the joints stop, and on assembly / disassembly")
check("static final int HEARTBEAT_TICKS = 3 * SYNC_TICKS;" in BE
      and "boolean hold = client && ++quietTicks > HEARTBEAT_TICKS && s.moving();" in tk and "if (!hold) {\n\t\t\ts.step();" in tk and "quietTicks = 0;" in rd_pre,
      "client: a moving joint holds after 120 ticks without a packet from its base (review 3)")
sn = body(PART, "public void snapPose(")
check("setPose(anchor, q);" in sn and "prevRot = rot.clone();" in sn and "e.snapPose(" in dis and "snapPose(getAnchorVec(), CraneRigMath.IDENTITY);" in cp
      and "e.setPose(" not in dis, "disassembly and orphan put-back pose with snapPose (previous pose too, review 2)")
rd = body(BE, "protected void read(CompoundTag compound, boolean clientPacket)")
check("mine.resync(got, false);" in rd and "if (clientPacket && !first) {" in rd and "servo = got;" in rd,
      "client read: re-snap rule after the first packet, the first one taken as it is")
check('NBT_JOINTS = "CraneRigJoints"' in BE and 'compound.put(NBT_JOINTS, l);' in BE and 't.putInt("Up", up);' in ROW
      and 't.contains("Up", Tag.TAG_INT) ? t.getInt("Up") : 1' in ROW, "new keys CraneRigJoints and Up only added (Up +1 when missing)")
check("isLiveMinecraftLevel" in body(BE, "private CraneRigServo commandServo(") and "level.isClientSide()" in body(BE, "private CraneRigServo commandServo("),
      "joint commands: server only, live level only")
lt = body(PART, "public void lerpTo(")
check("level.isClientSide() && !owned" in lt and "setPos(x, y, z);" in lt, "lerpTo: the server's position only for a client part no owner posed")
check("upSign(part)" in ASM and "CraneRigKinematics.luffUpSign(" in body(ASM, "static int upSign("), "luff up sign from the part's own blocks at assembly")
RR = (J / "client/CraneRigRenderer.java").read_text(encoding="utf-8")
PR = (J / "client/CranePartRenderer.java").read_text(encoding="utf-8")
CC = (J / "client/CraneCableRenderer.java").read_text(encoding="utf-8")
check("CraneRigRenderer.render(entity, partialTicks, ms, buffers);" in PR and "CraneRigRenderer.cullBox(entity)" in PR,
      "part renderer draws the joint extras after Create's structure, and culls with them")
check("setJoint" not in RR and "servo()" not in RR and "jointValue(c, pt)" in RR and "renderPoint(" in RR,
      "render extras only read the owner's joint values, through the part's interpolated pose")
check("cable(vc, m, be.getLevel(), a, b, origin, sockets);" in CC and CC.count("be.getLevel()") >= 1
      and "static void cable(VertexConsumer vc, Matrix4f m, net.minecraft.world.level.Level level" in CC,
      "old cable renderer: only a Level-lit overload, the old private one calls it")
check('Commands.literal("radar_crane_rig").requires(s -> s.hasPermission(2))' in SPIKE and "CraneRigCommands.jointNode()" in SPIKE
      and "CraneRigCommands.jointsNode()" in SPIKE, "debug commands joint / joints under /radar_crane_rig, permission 2")
NET = "".join(p.read_text(encoding="utf-8") for p in (J / "crane/rig").glob("*.java"))
check("SimpleChannel" not in NET and "NetworkRegistry" not in NET and "PacketDistributor" not in NET, "no new channel or packet")

print(f"test_crane_rig_assembly: {PASS} passed, {FAIL} failed")
sys.exit(1 if FAIL else 0)
