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

	/** What happened: the part table on success (null otherwise) and what to tell the player. */
	public record Outcome(List<CraneRigPart> parts, Component message) {
		public boolean ok() {
			return parts != null;
		}
	}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.crane_base." + key, args);
	}

	public static Outcome assemble(ServerLevel level, BlockPos base, Direction facing) {
		CraneSearchContraption search = new CraneSearchContraption(base);
		try {
			if (!search.search(level, facing)) {
				return new Outcome(null, msg("no_structure"));
			}
		} catch (AssemblyException e) {
			return new Outcome(null, e.component);
		}
		List<BlockPos> world = search.worldPositions();
		if (world.isEmpty()) {
			return new Outcome(null, msg("no_structure"));
		}
		Map<Long, CraneRigLayout.Node> nodes = new HashMap<>();
		for (BlockPos p : world) {
			nodes.put(p.asLong(), classify(level.getBlockState(p)));
		}
		CraneRigLayout.Result r = CraneRigLayout.layout(nodes, base.asLong(), facing.get3DDataValue());
		if (r.error != CraneRigLayout.OK) {
			return new Outcome(null, layoutError(r));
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
		if (!r.turned.isEmpty()) {
			LOG.info("[crane-rig] turned a reversed telescopic boom round ({} sections) at base {}", r.turned.size(),
					base.toShortString());
		}
		// every part captures its own blocks first
		List<CranePartContraption> cons = new ArrayList<>();
		for (CraneRigLayout.Part part : r.parts) {
			List<BlockPos> ps = new ArrayList<>(part.blocks.size());
			for (long b : part.blocks) {
				ps.add(BlockPos.of(b));
			}
			CranePartContraption c = new CranePartContraption();
			if (!c.fillFromWorld(level, BlockPos.of(part.pivot), ps)) {
				return new Outcome(null, msg("no_structure"));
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
		for (CranePartContraption c : cons) {
			for (SuperGlueEntity g : glue) {
				c.addGlue(g.getBoundingBox());
			}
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
					pivot.subtract(base), part.axis, part.maxSlide, upSign(part)));
		}
		return new Outcome(table, msg("assembled", table.size()));
	}

	/**
	 * Put every part back (deepest first), in the disassembly pose: the slew snapped to the nearest quarter turn, every
	 * other joint at 0 (CraneRigKinematics.restPose; Create's own rule then for what is in the way, as a bearing). A part
	 * whose pivot chunk is not loaded refuses the whole thing (no half crane); one whose chunk is loaded but whose entity
	 * is gone (killed, broken) counts as lost and is skipped. {@code force} (the base was broken): no refusal, whatever is
	 * present goes back.
	 */
	public static Outcome disassemble(ServerLevel level, BlockPos base, Direction facing, List<CraneRigPart> table,
			double slew, Map<UUID, CranePartEntity> bound, boolean force) {
		CraneRigKinematics.Pose[] rest = CraneRigKinematics.restPose(facing.get3DDataValue(), CraneRigPart.rows(table), slew);
		CranePartEntity[] present = new CranePartEntity[table.size()];
		List<String> missing = new ArrayList<>();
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
			} else if (!level.isLoaded(pivot)) {
				missing.add(pivot.toShortString());
			} else {
				LOG.warn("[crane-rig] crane part {} of base {} is gone (pivot {} loaded): skipped", part.id, base.toShortString(),
						pivot.toShortString());
			}
		}
		if (!missing.isEmpty() && !force) {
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
		// everything else, inner crane bases and ordinance_tel blocks included (no second slew level)
		return new CraneRigLayout.Node(CraneRigLayout.PLAIN, 0);
	}

	static Component layoutError(CraneRigLayout.Result r) {
		String at = BlockPos.of(r.errorAt).toShortString();
		return switch (r.error) {
			case CraneRigLayout.EMPTY_JOINT -> msg("empty_joint", at);
			case CraneRigLayout.JOINT_TAKEN -> msg("joint_taken", at);
			case CraneRigLayout.TOO_MANY_PARTS -> msg("too_many_parts", CraneRigLayout.MAX_PARTS);
			default -> msg("no_structure");
		};
	}
}
