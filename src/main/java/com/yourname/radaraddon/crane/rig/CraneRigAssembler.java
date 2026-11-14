package com.yourname.radaraddon.crane.rig;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.BoomLuffHingeBlock;
import com.yourname.radaraddon.crane.CraneBoomHeadBlock;
import com.yourname.radaraddon.crane.TelescopicBoomBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * RIG-1 (PL-013 flat crane), server: assembles the crane standing on a crane base into part entities and puts it back.
 * Assembly, in this order (RIG-1 card, Fable review 1-3):
 * <ol>
 *   <li>Create's search over the whole crane (glue across joints, base = anchoring block, no forced direction) - only to
 *       learn the block set; that structure is never removed or started;</li>
 *   <li>classify the blocks, lay out the parts ({@link CraneRigLayout}); any error: tell the player, the world is
 *       untouched;</li>
 *   <li>turn reversed booms round in the world;</li>
 *   <li>every part captures its own blocks; every glue box (found with Create's own isGlued rule) goes to every part;</li>
 *   <li>only then every part removes its blocks (Create trims the glue, moves chest contents into the part); the glue
 *       entities are discarded last;</li>
 *   <li>one part entity per part, owned by the base, at rest.</li>
 * </ol>
 * Top-level class.
 */
public final class CraneRigAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private CraneRigAssembler() {}

	/**
	 * What happened: the part table on success (null otherwise), what to tell the player, and on assembly the crane's
	 * glue boxes as built (relative to the base block's corner) for the base to keep.
	 */
	public record Outcome(List<CraneRigPart> parts, Component message, List<AABB> glue) {
		public Outcome(List<CraneRigPart> parts, Component message) {
			this(parts, message, List.of());
		}

		public boolean ok() {
			return parts != null;
		}
	}

	/** The base's front face, in words (11-04: which face the crane goes on). */
	static Component dir(Direction facing) {
		return Component.translatable("radaraddon.direction." + facing.getName());
	}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.crane_base." + key, args);
	}

	/** GAN-2: the gantry base's own wording for a few messages (faces, where to build). */
	static Component gantryMsg(String key, Object... args) {
		return Component.translatable("message.radaraddon.crane_gantry_base." + key, args);
	}

	private static Outcome failed(BlockPos base, Component message, String why) {
		if (CraneRigProbeLog.on()) {
			CraneRigProbeLog.assembleFailed(base, why);
		}
		return new Outcome(null, message);
	}

	public static Outcome assemble(ServerLevel level, BlockPos base, Direction facing) {
		// GAN-2: a gantry base's root travels along its front instead of slewing; its own messages where they differ
		boolean gantry = level.getBlockState(base).getBlock() instanceof CraneGantryBaseBlock;
		int rootKind = gantry ? CraneRigLayout.TRAVEL : CraneRigLayout.ROOT;
		CraneSearchContraption search = new CraneSearchContraption(base);
		try {
			if (!search.search(level, facing)) {
				return failed(base, (gantry ? gantryMsg("no_structure", dir(facing)) : msg("no_structure", dir(facing))), "no structure in front of the base");
			}
		} catch (AssemblyException e) {
			return failed(base, e.component, "Create: " + e.component.getString());
		}
		List<BlockPos> world = search.worldPositions();
		if (world.isEmpty()) {
			return failed(base, (gantry ? gantryMsg("no_structure", dir(facing)) : msg("no_structure", dir(facing))), "no structure in front of the base");
		}
		Map<Long, CraneRigLayout.Node> nodes = new HashMap<>();
		for (BlockPos p : world) {
			nodes.put(p.asLong(), classify(level.getBlockState(p)));
		}
		CraneRigLayout.Result r = CraneRigLayout.layout(nodes, base.asLong(), facing.get3DDataValue(), rootKind);
		if (r.error != CraneRigLayout.OK) {
			return failed(base, layoutError(r, facing), "layout error " + r.error + " at " + BlockPos.of(r.errorAt).toShortString());
		}
		// reversed booms (built before 0a03f46c): turned round in the world, so the parts capture the right states
		for (Map.Entry<Long, int[]> e : r.turned.entrySet()) {
			BlockPos p = BlockPos.of(e.getKey());
			BlockState st = level.getBlockState(p);
			if (TelescopicBoomBlock.isBoom(st)) {
				level.setBlock(p, st.setValue(TelescopicBoomBlock.FACING, Direction.from3DDataValue(e.getValue()[0]))
						.setValue(TelescopicBoomBlock.TIP, e.getValue()[1] == 1), 2 | 16);
			}
		}
		// (the turned sections are counted in the assemble probe line, RIG-P)
		// every part captures its own blocks first
		List<CranePartContraption> cons = new ArrayList<>();
		for (CraneRigLayout.Part part : r.parts) {
			List<BlockPos> ps = new ArrayList<>(part.blocks.size());
			for (long b : part.blocks) {
				ps.add(BlockPos.of(b));
			}
			CranePartContraption c = new CranePartContraption();
			if (!c.fillFromWorld(level, BlockPos.of(part.pivot), ps)) {
				return failed(base, msg("no_structure", dir(facing)), "part " + cons.size() + " could not take its blocks");
			}
			cons.add(c);
		}
		// the glue of the whole crane, by Create's own rule, to every part
		Set<BlockPos> all = new HashSet<>(world);
		Set<SuperGlueEntity> glue = new HashSet<>();
		for (BlockPos p : all) {
			for (Direction d : Direction.values()) {
				if (all.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(level, p, d, glue);
				}
			}
		}
		// 11-04 glue fix: the parts carry no glue (Create would trim it to each part's own blocks on removal and drop it
		// across every joint, so the next assembly stopped at the luff hinge); the base keeps the crane's glue as built
		// and puts it back after the parts (disassemble)
		List<AABB> glueBoxes = new ArrayList<>();
		for (SuperGlueEntity g : glue) {
			glueBoxes.add(g.getBoundingBox().move(-base.getX(), -base.getY(), -base.getZ()));
		}
		// only now: every part takes its blocks out of the world; the glue entities last
		for (CranePartContraption c : cons) {
			c.removeBlocksFromWorld(level, BlockPos.ZERO);
		}
		for (SuperGlueEntity g : glue) {
			g.discard();
		}
		List<CraneRigPart> table = new ArrayList<>();
		for (int i = 0; i < r.parts.size(); i++) {
			CraneRigLayout.Part part = r.parts.get(i);
			BlockPos pivot = BlockPos.of(part.pivot);
			Vec3 anchor = Vec3.atLowerCornerOf(pivot);
			CranePartEntity e = CranePartEntity.create(level, cons.get(i), anchor);
			e.setOwner(base);
			e.setPose(anchor, CraneRigMath.IDENTITY);
			level.addFreshEntity(e);
			table.add(new CraneRigPart(e.getUUID(), part.parent, part.kind, BlockPos.of(part.joint).subtract(base), part.cut,
					pivot.subtract(base), part.axis, part.maxSlide, upSign(part), part.back));
		}
		if (CraneRigProbeLog.on()) {
			int[] counts = new int[r.parts.size()];
			for (int i = 0; i < counts.length; i++) {
				counts[i] = r.parts.get(i).blocks.size();
			}
			Object ship = com.yourname.radaraddon.vs2.VsPhysics.shipAt(level, base);
			CraneRigProbeLog.assembled(base, facing.getName(), ship == null ? -1L : com.yourname.radaraddon.vs2.VsPhysics.shipId(ship),
					world.size(), glue.size(), r.turned.size(), table, counts);
		}
		// one part only: no luff hinge / boom tip / hook reached - most often blocks not glued to what is in front (11-04)
		Component done = table.size() == 1 ? (gantry ? gantryMsg("assembled_root_only", world.size()) : msg("assembled_root_only", world.size()))
				: (gantry ? gantryMsg("assembled", table.size()) : msg("assembled", table.size()));
		return new Outcome(table, withBooms(done, r), List.copyOf(glueBoxes));
	}

	/**
	 * Put every part back (deepest first), in the disassembly pose: the slew snapped to the nearest quarter turn, every
	 * other joint at 0 (CraneRigKinematics.restPose; Create's own rule then for what is in the way, as a bearing). A part
	 * whose pivot chunk is not loaded refuses the whole thing (no half crane); one whose chunk is loaded but whose entity
	 * is gone (killed, broken) counts as lost and is skipped. {@code force} (the base was broken): no refusal, whatever is
	 * present goes back. Then the crane's glue as built ({@code glue}, kept by the base) is put back, turned with the crane
	 * (CraneRigKinematics.restBox) - glue on the parts would come back cut at every joint (11-04).
	 */
	public static Outcome disassemble(ServerLevel level, BlockPos base, Direction facing, List<CraneRigPart> table,
			double slew, Map<UUID, CranePartEntity> bound, boolean force, List<AABB> glue) {
		// GAN-2: a gantry's parts are out along the rail by the travel (review 8: one not found there, in an unloaded chunk,
		// refuses the putting back instead of being left behind as an orphan)
		int travel = !table.isEmpty() && table.get(0).kind == CraneRigLayout.TRAVEL ? (int) Math.round(slew) : 0;
		if (!table.isEmpty() && table.get(0).kind == CraneRigLayout.TRAVEL) {
			// GAN-2 (user 11-05: "瞬间回原位"): a gantry goes back where it was assembled, nothing turned (glue included)
			slew = 0.0;
		}
		CraneRigKinematics.Pose[] rest = CraneRigKinematics.restPose(facing.get3DDataValue(), CraneRigPart.rows(table), slew);
		CranePartEntity[] present = new CranePartEntity[table.size()];
		List<String> missing = new ArrayList<>();
		List<Integer> lost = new ArrayList<>();
		for (int i = 0; i < table.size(); i++) {
			CraneRigPart part = table.get(i);
			CranePartEntity e = bound.get(part.id);
			if (e == null || !e.isAlive()) {
				Entity found = level.getEntity(part.id);
				e = found instanceof CranePartEntity cp && cp.isAlive() ? cp : null;
			}
			BlockPos pivot = base.offset(part.pivotRel);
			if (e != null) {
				present[i] = e;
			} else if (!level.isLoaded(pivot) || !level.isLoaded(pivot.relative(facing, travel))) {
				missing.add(pivot.toShortString());
			} else {
				LOG.warn("[crane-rig] crane part {} of base {} is gone (pivot {} loaded): skipped", part.id, base.toShortString(),
						pivot.toShortString());
				lost.add(i);
			}
		}
		List<Integer> here = new ArrayList<>();
		List<String> anchors = new ArrayList<>();
		for (int i = 0; i < present.length; i++) {
			if (present[i] != null) {
				here.add(i);
				double[] a = rest[i].anchor;
				anchors.add(i + ":" + base.offset((int) a[0], (int) a[1], (int) a[2]).toShortString());
			}
		}
		boolean refused = !missing.isEmpty() && !force;
		if (CraneRigProbeLog.on()) {
			CraneRigProbeLog.disassembled(base, slew, CraneRigKinematics.snapSlew(slew), here, missing, lost, refused, anchors);
		}
		if (refused) {
			return new Outcome(null, msg("parts_missing", String.join(", ", missing)));
		}
		for (int i = present.length - 1; i >= 0; i--) {
			CranePartEntity e = present[i];
			if (e == null) {
				continue;
			}
			double[] a = rest[i].anchor;
			e.snapPose(new Vec3(base.getX() + a[0], base.getY() + a[1], base.getZ() + a[2]), rest[i].q);
			e.setOwner(null);
			e.disassemble();
		}
		for (AABB g : glue) {
			double[] b = CraneRigKinematics.restBox(facing.get3DDataValue(), slew, new double[] {g.minX, g.minY, g.minZ, g.maxX, g.maxY, g.maxZ});
			level.addFreshEntity(new SuperGlueEntity(level, new AABB(b[0], b[1], b[2], b[3], b[4], b[5])
					.move(base.getX(), base.getY(), base.getZ())));
		}
		if (CraneRigProbeLog.on()) {
			CraneRigProbeLog.line("disassemble", base, "glue boxes put back: " + glue.size());
		}
		return new Outcome(List.of(), msg("disassembled"));
	}

	/** RIG-2: luff "up" sign of a laid-out luff part from its own blocks (+1 for any other part). */
	static int upSign(CraneRigLayout.Part part) {
		if (part.kind != CraneRigLayout.LUFF) {
			return 1;
		}
		int[][] blocks = new int[part.blocks.size()][];
		for (int i = 0; i < blocks.length; i++) {
			blocks[i] = CraneRigLayout.unpack(part.blocks.get(i));
		}
		return CraneRigKinematics.luffUpSign(CraneRigLayout.unpack(part.joint), part.axis, blocks);
	}

	static CraneRigLayout.Node classify(BlockState st) {
		if (BoomLuffHingeBlock.isHinge(st)) {
			return new CraneRigLayout.Node(CraneRigLayout.HINGE, BoomLuffHingeBlock.facingOf(st).get3DDataValue());
		}
		if (TelescopicBoomBlock.isBoom(st)) {
			return new CraneRigLayout.Node(TelescopicBoomBlock.isTip(st) ? CraneRigLayout.TIP : CraneRigLayout.SECTION,
					TelescopicBoomBlock.facingOf(st).get3DDataValue());
		}
		if (CraneBoomHeadBlock.hoists(st)) {
			return new CraneRigLayout.Node(CraneRigLayout.HEAD_HOOK, 0);
		}
		if (CraneTrolleyBlock.isTrolley(st)) {
			// GAN-1: travels along its FACING, rides the girder on its SIDE
			return new CraneRigLayout.Node(CraneRigLayout.TROLLEY_BLOCK, CraneTrolleyBlock.facingOf(st).get3DDataValue(),
					CraneTrolleyBlock.sideOf(st).get3DDataValue());
		}
		// everything else, inner crane bases and ordinance_tel blocks included (no second slew level)
		return new CraneRigLayout.Node(CraneRigLayout.PLAIN, 0);
	}

	/**
	 * BOOM-LEN (user 11-12 "接不到 4 节以上"): the assembly message says how many sections each telescopic boom was
	 * recognised with and how far it slides out, so a boom cut short shows at once.
	 */
	static Component withBooms(Component done, CraneRigLayout.Result r) {
		net.minecraft.network.chat.MutableComponent out = done.copy();
		for (CraneRigLayout.Part p : r.parts) {
			if (p.kind == CraneRigLayout.SLIDE) {
				out.append(" ").append(msg("boom", p.maxSlide, p.maxSlide));
			}
		}
		return out;
	}

	static Component layoutError(CraneRigLayout.Result r, Direction facing) {
		String at = BlockPos.of(r.errorAt).toShortString();
		return switch (r.error) {
			case CraneRigLayout.BOOM_TOO_LONG -> msg("boom_too_long", at, CraneRigLayout.MAX_SECTIONS);
			case CraneRigLayout.EMPTY_JOINT -> msg("empty_joint", at);
			case CraneRigLayout.JOINT_TAKEN -> msg("joint_taken", at);
			case CraneRigLayout.TOO_MANY_PARTS -> msg("too_many_parts", CraneRigLayout.MAX_PARTS);
			default -> msg("no_structure", dir(facing));
		};
	}
}
