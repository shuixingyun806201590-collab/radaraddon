package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.crane.rig.CranePartContraption;
import com.yourname.radaraddon.crane.rig.CranePartEntity;
import com.yourname.radaraddon.crane.rig.CraneRigMath;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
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
        List<com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity> started = List.of();
        try {
            TurretSearchContraption preflight = new TurretSearchContraption(ring);
            if (preflight.search(level)) started = TurretBearings.prepare(level, ring, preflight.worldPositions());
            TurretAssembly result = assembleBody(level, ring);
            if (!result.ok()) TurretBearings.rollback(started);
            return result;
        } catch (AssemblyException | IllegalArgumentException ex) {
            TurretBearings.rollback(started);
            return TurretAssembly.failed(Component.literal(ex.getMessage() == null ? "Invalid turret bearing structure" : ex.getMessage()));
        } catch (RuntimeException ex) {
            TurretBearings.rollback(started);
            throw ex;
        }
    }

    private static TurretAssembly assembleBody(ServerLevel level, BlockPos ring) {
		TurretSearchContraption search = new TurretSearchContraption(ring);
		try {
			if (!search.search(level)) {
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
		// P1b: our live blocks stay in the world; the part gets a stand-in for each (TurretFrames)
		List<BlockPos> taken = new ArrayList<>(), live = new ArrayList<>();
		for (BlockPos p : world) {
			(level.getBlockState(p).is(TurretRegistry.LIVE) ? live : taken).add(p.immutable());
		}
		TurretContraption part = new TurretContraption();
		if (!part.fillFromWorld(level, pivot, taken) && live.isEmpty()) {
			return TurretAssembly.failed(msg(live.isEmpty() ? "no_structure" : "live_only"));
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
		for (BlockPos p : live) {
			BlockState st = level.getBlockState(p);
			part.addStandIn(p, st);
			if (st.hasProperty(TurretRegistry.CARRIED)) {
				// its model is drawn by the stand-in from here on (flag 2 | 16: clients told, no neighbour reactions)
				level.setBlock(p, st.setValue(TurretRegistry.CARRIED, true), 2 | 16);
			}
		}
		if (!live.isEmpty()) {
			part.fitBounds();
		}
		Vec3 anchor = Vec3.atLowerCornerOf(pivot);
		CranePartEntity e = CranePartEntity.create(level, part, anchor);
		e.setOwner(ring);
		e.setPose(anchor, CraneRigMath.IDENTITY);
		level.addFreshEntity(e);
		LOG.info("[turret] activated at {}: {} blocks, {} live blocks left in place, {} glue boxes, part {}", ring.toShortString(), count, live.size(),
				glueBoxes.size(), e.getUUID());
		return new TurretAssembly(true, e.getUUID(), List.copyOf(glueBoxes), List.copyOf(live), count, msg("activated", count + live.size()), search.cannonCells());
	}

	/**
	 * The turret back as blocks, as built (the caller turned it back to yaw 0; {@code force}: the ring was broken,
	 * whatever is there goes back at once). Blocks shot off the turret (air entries) are dropped from the part first, so
	 * nothing is written over what stands there now; so are the stand-ins of {@code live} blocks (P1b). A part that is gone while its chunk is loaded counts as lost; one
	 * whose chunk is not loaded refuses the stow unless forced.
	 */
	public static TurretAssembly disassemble(ServerLevel level, BlockPos ring, @Nullable CranePartEntity part, List<AABB> glue, List<BlockPos> live,
			boolean force) {
		BlockPos pivot = pivot(ring);
		int count = 0;
		if (part == null || !part.isAlive()) {
			if (!level.isLoaded(pivot) && !force) {
				return TurretAssembly.failed(msg("part_missing"));
			}
			LOG.warn("[turret] the part of ring {} is gone (pivot loaded): nothing to put back", ring.toShortString());
		} else {
			// the stand-ins of live blocks go too: the real blocks never left their cells
			Set<BlockPos> standIns = new HashSet<>();
			for (BlockPos p : live) {
				standIns.add(p.subtract(pivot));
			}
			part.getContraption().getBlocks().entrySet().removeIf(en -> en.getValue().state().isAir() || standIns.contains(en.getKey()));
			count = part.getContraption().getBlocks().size();
			part.snapPose(Vec3.atLowerCornerOf(pivot), CraneRigMath.IDENTITY);
			part.setOwner(null);
			part.disassemble();
		}
		for (BlockPos p : live) {
			BlockState st = level.isLoaded(p) ? level.getBlockState(p) : null;
			if (st != null && st.hasProperty(TurretRegistry.CARRIED) && st.getValue(TurretRegistry.CARRIED)) {
				level.setBlock(p, st.setValue(TurretRegistry.CARRIED, false), 2 | 16);
			}
		}
		for (AABB g : glue) {
			level.addFreshEntity(new SuperGlueEntity(level, g.move(ring.getX(), ring.getY(), ring.getZ())));
		}
		LOG.info("[turret] stowed at {}: {} blocks put back, {} glue boxes{}", ring.toShortString(), count, glue.size(), force ? " (ring broken)" : "");
		return new TurretAssembly(true, null, List.of(), List.of(), count, msg("stowed", count), List.of());
	}
}
