package com.yourname.radaraddon.limb;

import com.simibubi.create.content.contraptions.BlockMovementChecks;
import com.yourname.radaraddon.crane.rig.CranePartContraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * LIMB-1 / LIMB-2, server: turns the limb in front of a limb base into part entities (the flat crane's
 * {@link CranePartEntity}, PL-013 / TK-013 - no VS ship, no VS joint) and puts it back. Same order as the crane assembler
 * (RIG-1): read the cells and lay the limb out ({@link LimbChain} over {@link LimbWorldCells}; any error: tell the
 * player, the world is untouched), every part captures its own blocks, only then every part removes them, one part
 * entity per moving segment owned by the base, at rest (its anchor block: {@link LimbKinematics#anchorCell}).
 * Top-level class.
 */
public final class LimbAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private LimbAssembler() {}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.limb_base." + key, args);
	}

	/** World position of limb cell (k along, a right, b up) of the base at {@code base} facing {@code facing}. */
	static BlockPos at(BlockPos base, Direction facing, int k, int a, int b) {
		return base.relative(facing, k).relative(facing.getClockWise(), a).above(b);
	}

	/** Kind of a world cell ({@link LimbChain} codes) for a limb facing {@code facing}. */
	static int cell(ServerLevel level, BlockPos p, Direction facing) {
		if (!level.isLoaded(p)) {
			return LimbChain.END;
		}
		BlockState st = level.getBlockState(p);
		if (st.isAir() || st.getBlock() instanceof LimbBaseBlock || st.getDestroySpeed(level, p) < 0.0F
				|| !BlockMovementChecks.isMovementNecessary(st, level, p) || !BlockMovementChecks.isMovementAllowed(st, level, p)) {
			return LimbChain.END;
		}
		if (st.getBlock() instanceof LimbHingeBlock) {
			return LimbJointBlock.along(st, facing) ? LimbChain.JOINT : LimbChain.BAD_JOINT;
		}
		return LimbChain.BLOCK;
	}

	/** The player's message for a chain that did not lay out. */
	static Component error(LimbChain chain, BlockPos base, Direction facing) {
		BlockPos at = base.relative(facing, chain.errorAt);
		return switch (chain.error) {
			case LimbChain.JOINT_AXIS -> msg("joint_axis", at.toShortString());
			case LimbChain.TOO_MANY_JOINTS -> msg("too_many_joints", LimbChain.MAX_JOINTS);
			case LimbChain.TOO_LONG -> msg("too_long", chain.errorAt - 1);
			case LimbChain.BROKEN_HINGE -> msg("broken_hinge", at.toShortString());
			case LimbChain.JOINT_OFF_LINE -> msg("joint_off_line", at.toShortString());
			case LimbChain.TOO_MANY_BLOCKS -> msg("too_many_blocks", LimbChain.MAX_BLOCKS);
			case LimbChain.SEGMENT_GAP -> msg("segment_gap", at.toShortString());
			default -> msg("no_joint", Component.translatable("radaraddon.direction." + facing.getName()));
		};
	}

	public static LimbAssembly assemble(ServerLevel level, BlockPos base, Direction facing) {
		LimbChain chain = LimbChain.parse(new LimbWorldCells(level, base, facing));
		if (!chain.ok()) {
			return LimbAssembly.failed(error(chain, base, facing));
		}
		int f2 = facing.get2DDataValue();
		// every part captures its own blocks first (nothing leaves the world if one cannot)
		List<CranePartContraption> cons = new ArrayList<>();
		List<BlockPos> anchors = new ArrayList<>();
		for (int j = 0; j < chain.cells.size(); j++) {
			List<BlockPos> ps = new ArrayList<>();
			for (int[] c : chain.cells.get(j)) {
				ps.add(at(base, facing, c[0], c[1], c[2]));
			}
			int[] a = LimbKinematics.anchorCell(f2, chain.hinges[j]);
			BlockPos anchor = base.offset(a[0], a[1], a[2]);
			CranePartContraption c = new CranePartContraption();
			if (!c.fillFromWorld(level, anchor, ps)) {
				return LimbAssembly.failed(msg("capture_failed", anchor.toShortString()));
			}
			cons.add(c);
			anchors.add(anchor);
		}
		for (CranePartContraption c : cons) {
			c.removeBlocksFromWorld(level, BlockPos.ZERO);
		}
		List<UUID> parts = new ArrayList<>();
		for (int j = 0; j < cons.size(); j++) {
			Vec3 anchor = Vec3.atLowerCornerOf(anchors.get(j));
			CranePartEntity e = CranePartEntity.create(level, cons.get(j), anchor);
			e.setOwner(base);
			e.setPose(anchor, CraneRigMath.IDENTITY);
			level.addFreshEntity(e);
			parts.add(e.getUUID());
		}
		StringBuilder sizes = new StringBuilder();
		for (int[] h : chain.hinges) {
			sizes.append(sizes.length() == 0 ? "" : ",").append(h[0]).append('/').append(h[3]);
		}
		LOG.info("[limb] assembled at {} facing {}: {} hinges (slice/size {}), fixed cells {}", base.toShortString(), facing.getName(),
				parts.size(), sizes, chain.fixed.length);
		int last = chain.cells.size() - 1;
		int[] foot = last < 0 ? null : LimbLeg.footCell(chain.cells.get(last), chain.hinges[last]);
		return new LimbAssembly(parts, chain.hinges, foot, msg("assembled", parts.size()));
	}

	/**
	 * LIMB-8: segment {@code hinge} (the next hinge's first slice {@code next}; -1: the last segment) read again from the
	 * world (LimbChain#segment) and made one part entity at rest, as #assemble makes each (capture, then remove, then the
	 * entity). The assembly's parts: that one; its foot: the last segment's.
	 */
	public static LimbAssembly assembleSegment(ServerLevel level, BlockPos base, Direction facing, int[] hinge, int next) {
		LimbChain chain = LimbChain.segment(new LimbWorldCells(level, base, facing), hinge, next);
		if (!chain.ok()) {
			return LimbAssembly.failed(error(chain, base, facing));
		}
		int f2 = facing.get2DDataValue();
		List<BlockPos> ps = new ArrayList<>();
		for (int[] c : chain.cells.get(0)) {
			ps.add(at(base, facing, c[0], c[1], c[2]));
		}
		int[] a = LimbKinematics.anchorCell(f2, hinge);
		BlockPos anchor = base.offset(a[0], a[1], a[2]);
		CranePartContraption c = new CranePartContraption();
		if (!c.fillFromWorld(level, anchor, ps)) {
			return LimbAssembly.failed(msg("capture_failed", anchor.toShortString()));
		}
		c.removeBlocksFromWorld(level, BlockPos.ZERO);
		Vec3 av = Vec3.atLowerCornerOf(anchor);
		CranePartEntity e = CranePartEntity.create(level, c, av);
		e.setOwner(base);
		e.setPose(av, CraneRigMath.IDENTITY);
		level.addFreshEntity(e);
		int[] foot = next < 0 ? LimbLeg.footCell(chain.cells.get(0), hinge) : null;
		LOG.info("[limb] segment at {} of base {} put back on ({} blocks)", anchor.toShortString(), base.toShortString(), ps.size());
		return new LimbAssembly(List.of(e.getUUID()), chain.hinges, foot, msg("assembled", 1));
	}

	/**
	 * Every part back at rest (deepest first). A part that cannot be found while the entities of the chunk it stands in
	 * ({@code pose}: the base's current pose, base-relative; null: at rest) or of its rest chunk are not loaded refuses the
	 * whole thing (no half limb; the base keeps those chunks loading, LimbPartChunks - try again) unless {@code force} (the
	 * base was broken: whatever is present goes back). Only a part missing with both chunks' entities loaded is gone and
	 * skipped (LB-2: the rest chunk alone was checked - always loaded on the hull - and a part out over an unloaded ship
	 * chunk was skipped as gone and its blocks lost for good).
	 */
	public static LimbAssembly disassemble(ServerLevel level, BlockPos base, Direction facing, List<UUID> parts, int[][] hinges,
			Map<UUID, CranePartEntity> bound, double[][] pose, boolean force) {
		return disassemble(level, base, facing, parts, hinges, bound, pose, null, force);
	}

	/** As above; segments {@code out} (LIMB-8: in the world already, being edited) are skipped. */
	public static LimbAssembly disassemble(ServerLevel level, BlockPos base, Direction facing, List<UUID> parts, int[][] hinges,
			Map<UUID, CranePartEntity> bound, double[][] pose, @javax.annotation.Nullable boolean[] out, boolean force) {
		int f2 = facing.get2DDataValue();
		double[][] rest = LimbKinematics.rest(f2, hinges);
		CranePartEntity[] present = new CranePartEntity[parts.size()];
		List<String> missing = new ArrayList<>();
		for (int i = 0; i < parts.size() && i < hinges.length; i++) {
			if (out != null && i < out.length && out[i]) {
				continue;
			}
			UUID id = parts.get(i);
			CranePartEntity e = bound.get(id);
			if (e == null || !e.isAlive()) {
				Entity found = level.getEntity(id);
				e = found instanceof CranePartEntity cp && cp.isAlive() ? cp : null;
			}
			int[] a = LimbKinematics.anchorCell(f2, hinges[i]);
			BlockPos pivot = base.offset(a[0], a[1], a[2]);
			BlockPos now = pose != null && i < pose.length ? LimbPartChunks.anchor(base, pose[i]) : pivot;
			if (e != null) {
				present[i] = e;
			} else if (!LimbPartChunks.entitiesLoaded(level, now) || !LimbPartChunks.entitiesLoaded(level, pivot)) {
				missing.add(now.toShortString());
			} else {
				LOG.warn("[limb] part {} of base {} is gone (entities loaded at {} and rest {}): skipped", id, base.toShortString(),
						now.toShortString(), pivot.toShortString());
			}
		}
		if (!missing.isEmpty() && !force) {
			return LimbAssembly.failed(msg("parts_missing", String.join(", ", missing)));
		}
		for (int i = present.length - 1; i >= 0; i--) {
			CranePartEntity e = present[i];
			if (e == null) {
				continue;
			}
			e.snapPose(new Vec3(base.getX() + rest[i][0], base.getY() + rest[i][1], base.getZ() + rest[i][2]), CraneRigMath.IDENTITY);
			e.setOwner(null);
			e.disassemble();
		}
		LOG.info("[limb] put back at {}: {} parts{}", base.toShortString(), present.length, force ? " (base broken)" : "");
		return new LimbAssembly(List.of(), new int[0][], null, msg("disassembled"));
	}
}
