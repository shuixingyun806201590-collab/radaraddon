package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.rig.CranePartContraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import com.yourname.radaraddon.crane.rig.CraneSearchContraption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

/**
 * PL-023 P1, server: turns the glued structure standing on a turret ring into one turning part (the flat crane's
 * {@link CranePartEntity}, TK-013 - no VS ship, no VS joint, no CBC mount) and puts it back. Order as the crane assembler
 * (RIG-1 / TK-016 #1-#6): Create's own search only to learn the block set (the ring is the anchoring block, so the search
 * stops there; unloaded chunks, unmovable blocks and Create's size limit are Create's own refusals - the world is
 * untouched); the part captures its blocks; the glue boxes are noted (the ring keeps them, a part's own glue would be
 * trimmed); only then the blocks leave the world; the glue entities go last. Top-level class.
 */
public final class TurretAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private TurretAssembler() {}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.turret_ring." + key, args);
	}

	/** The turret's pivot cell: the block on top of the ring (the part's anchor; the turret turns about its centre). */
	public static BlockPos pivot(BlockPos ring) {
		return ring.above();
	}

	public static TurretAssembly assemble(ServerLevel level, BlockPos ring) {
		CraneSearchContraption search = new CraneSearchContraption(ring);
		try {
			if (!search.search(level, Direction.UP)) {
				return TurretAssembly.failed(msg("no_structure"));
			}
		} catch (AssemblyException e) {
			return TurretAssembly.failed(e.component);
		}
		List<BlockPos> world = search.worldPositions();
		if (world.isEmpty()) {
			return TurretAssembly.failed(msg("no_structure"));
		}
		for (BlockPos p : world) {
			// never a second ring (no nesting in P1) and never the ring itself
			if (level.getBlockState(p).getBlock() instanceof TurretRingBlock) {
				return TurretAssembly.failed(msg("nested", p.toShortString()));
			}
		}
		BlockPos pivot = pivot(ring);
		CranePartContraption part = new CranePartContraption();
		if (!part.fillFromWorld(level, pivot, world)) {
			return TurretAssembly.failed(msg("no_structure"));
		}
		Set<BlockPos> all = new HashSet<>(world);
		Set<SuperGlueEntity> glue = new HashSet<>();
		for (BlockPos p : all) {
			for (Direction d : Direction.values()) {
				if (all.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(level, p, d, glue);
				}
			}
		}
		List<AABB> glueBoxes = new ArrayList<>();
		for (SuperGlueEntity g : glue) {
			glueBoxes.add(g.getBoundingBox().move(-ring.getX(), -ring.getY(), -ring.getZ()));
		}
		int count = part.getBlocks().size();
		// only now: the blocks leave the world; the glue entities last
		part.removeBlocksFromWorld(level, BlockPos.ZERO);
		for (SuperGlueEntity g : glue) {
			g.discard();
		}
		Vec3 anchor = Vec3.atLowerCornerOf(pivot);
		CranePartEntity e = CranePartEntity.create(level, part, anchor);
		e.setOwner(ring);
		e.setPose(anchor, CraneRigMath.IDENTITY);
		level.addFreshEntity(e);
		LOG.info("[turret] activated at {}: {} blocks, {} glue boxes, part {}", ring.toShortString(), count, glueBoxes.size(), e.getUUID());
		return new TurretAssembly(true, e.getUUID(), List.copyOf(glueBoxes), count, msg("activated", count));
	}

	/**
	 * The turret back as blocks, as built (the caller turned it back to yaw 0; {@code force}: the ring was broken,
	 * whatever is there goes back at once). Blocks shot off the turret (air entries) are dropped from the part first, so
	 * nothing is written over what stands there now. A part that is gone while its chunk is loaded counts as lost; one
	 * whose chunk is not loaded refuses the stow unless forced.
	 */
	public static TurretAssembly disassemble(ServerLevel level, BlockPos ring, @Nullable CranePartEntity part, List<AABB> glue, boolean force) {
		BlockPos pivot = pivot(ring);
		int count = 0;
		if (part == null || !part.isAlive()) {
			if (!level.isLoaded(pivot) && !force) {
				return TurretAssembly.failed(msg("part_missing"));
			}
			LOG.warn("[turret] the part of ring {} is gone (pivot loaded): nothing to put back", ring.toShortString());
		} else {
			part.getContraption().getBlocks().entrySet().removeIf(en -> en.getValue().state().isAir());
			count = part.getContraption().getBlocks().size();
			part.snapPose(Vec3.atLowerCornerOf(pivot), CraneRigMath.IDENTITY);
			part.setOwner(null);
			part.disassemble();
		}
		for (AABB g : glue) {
			level.addFreshEntity(new SuperGlueEntity(level, g.move(ring.getX(), ring.getY(), ring.getZ())));
		}
		LOG.info("[turret] stowed at {}: {} blocks put back, {} glue boxes{}", ring.toShortString(), count, glue.size(), force ? " (ring broken)" : "");
		return new TurretAssembly(true, null, List.of(), count, msg("stowed", count));
	}
}
