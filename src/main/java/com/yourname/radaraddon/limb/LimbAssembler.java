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
 * LIMB-1, server: turns the limb in front of a limb base into part entities (the flat crane's {@link CranePartEntity},
 * PL-013 / TK-013 - no VS ship, no VS joint) and puts it back. Same order as the crane assembler (RIG-1): read the cells
 * and lay the limb out ({@link LimbChain}; any error: tell the player, the world is untouched), every part captures its
 * own blocks, only then every part removes them, one part entity per moving segment owned by the base, at rest.
 * Top-level class.
 */
public final class LimbAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private LimbAssembler() {}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.limb_base." + key, args);
	}

	/** Kind of the cell {@code k} in front of the base ({@link LimbChain} codes). */
	static int cell(ServerLevel level, BlockPos base, Direction facing, int k) {
		BlockPos p = base.relative(facing, k);
		if (!level.isLoaded(p)) {
			return LimbChain.END;
		}
		BlockState st = level.getBlockState(p);
		if (st.isAir() || st.getBlock() instanceof LimbBaseBlock || st.getDestroySpeed(level, p) < 0.0F
				|| !BlockMovementChecks.isMovementNecessary(st, level, p) || !BlockMovementChecks.isMovementAllowed(st, level, p)) {
			return LimbChain.END;
		}
		if (st.getBlock() instanceof LimbJointBlock) {
			return LimbJointBlock.along(st, facing.getAxis()) ? LimbChain.JOINT : LimbChain.BAD_JOINT;
		}
		return LimbChain.BLOCK;
	}

	public static LimbAssembly assemble(ServerLevel level, BlockPos base, Direction facing) {
		int[] cells = new int[LimbChain.MAX_CELLS + 1];
		for (int k = 1; k <= cells.length; k++) {
			cells[k - 1] = cell(level, base, facing, k);
			if (cells[k - 1] == LimbChain.END) {
				break;
			}
		}
		LimbChain chain = LimbChain.parse(cells);
		if (!chain.ok()) {
			BlockPos at = base.relative(facing, chain.errorAt);
			return LimbAssembly.failed(switch (chain.error) {
				case LimbChain.JOINT_AXIS -> msg("joint_axis", at.toShortString());
				case LimbChain.TOO_MANY_JOINTS -> msg("too_many_joints", LimbChain.MAX_JOINTS);
				case LimbChain.TOO_LONG -> msg("too_long", LimbChain.MAX_CELLS);
				default -> msg("no_joint", Component.translatable("radaraddon.direction." + facing.getName()));
			});
		}
		// every part captures its own blocks first (nothing leaves the world if one cannot)
		List<CranePartContraption> cons = new ArrayList<>();
		for (int j = 0; j < chain.segments.size(); j++) {
			List<BlockPos> ps = new ArrayList<>();
			for (int k : chain.segments.get(j)) {
				ps.add(base.relative(facing, k));
			}
			CranePartContraption c = new CranePartContraption();
			if (!c.fillFromWorld(level, base.relative(facing, chain.joints[j]), ps)) {
				return LimbAssembly.failed(msg("capture_failed", base.relative(facing, chain.joints[j]).toShortString()));
			}
			cons.add(c);
		}
		for (CranePartContraption c : cons) {
			c.removeBlocksFromWorld(level, BlockPos.ZERO);
		}
		List<UUID> parts = new ArrayList<>();
		for (int j = 0; j < cons.size(); j++) {
			Vec3 anchor = Vec3.atLowerCornerOf(base.relative(facing, chain.joints[j]));
			CranePartEntity e = CranePartEntity.create(level, cons.get(j), anchor);
			e.setOwner(base);
			e.setPose(anchor, CraneRigMath.IDENTITY);
			level.addFreshEntity(e);
			parts.add(e.getUUID());
		}
		LOG.info("[limb] assembled at {} facing {}: {} joints at {}, fixed cells {}", base.toShortString(), facing.getName(),
				parts.size(), java.util.Arrays.toString(chain.joints), chain.fixed.length);
		return new LimbAssembly(parts, chain.joints, msg("assembled", parts.size()));
	}

	/**
	 * Every part back at rest (deepest first). A part whose pivot chunk is not loaded refuses the whole thing (no half
	 * limb) unless {@code force} (the base was broken: whatever is present goes back); a part whose chunk is loaded but
	 * whose entity is gone counts as lost and is skipped.
	 */
	public static LimbAssembly disassemble(ServerLevel level, BlockPos base, Direction facing, List<UUID> parts, int[] joints,
			Map<UUID, CranePartEntity> bound, boolean force) {
		double[][] rest = LimbKinematics.rest(facing.get2DDataValue(), joints);
		CranePartEntity[] present = new CranePartEntity[parts.size()];
		List<String> missing = new ArrayList<>();
		for (int i = 0; i < parts.size() && i < joints.length; i++) {
			UUID id = parts.get(i);
			CranePartEntity e = bound.get(id);
			if (e == null || !e.isAlive()) {
				Entity found = level.getEntity(id);
				e = found instanceof CranePartEntity cp && cp.isAlive() ? cp : null;
			}
			BlockPos pivot = base.relative(facing, joints[i]);
			if (e != null) {
				present[i] = e;
			} else if (!level.isLoaded(pivot)) {
				missing.add(pivot.toShortString());
			} else {
				LOG.warn("[limb] part {} of base {} is gone (pivot {} loaded): skipped", id, base.toShortString(), pivot.toShortString());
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
		return new LimbAssembly(List.of(), new int[0], msg("disassembled"));
	}
}
