package com.yourname.radaraddon.turret;

import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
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
 * Turns the glued structure standing on a turret ring (1x1 or 2x2..5x5) into one turning {@link CranePartEntity}
 * and puts it back cleanly when stowed. Supports CBC cannons and mod weapons at any position on the turret.
 */
public final class TurretAssembler {
	private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();

	private TurretAssembler() {}

	static Component msg(String key, Object... args) {
		return Component.translatable("message.radaraddon.turret_ring." + key, args);
	}

	/** The turret's integer pivot cell: the block directly above the master ring cell. */
	public static BlockPos pivot(BlockPos ring) {
		return ring.above();
	}

	/** Footprint cells of the ring at {@code ring} (works for 1x1 and 2x2..5x5 rings). */
	public static List<BlockPos> footprint(ServerLevel level, BlockPos ring) {
		BlockState st = level.getBlockState(ring);
		if (st.getBlock() instanceof TurretRingBlock blk) {
			return TurretRingSpec.footprint(ring, blk.ringSize(), blk.facingOf(st));
		}
		return List.of(ring.immutable());
	}

	public static TurretAssembly assemble(ServerLevel level, BlockPos ring) {
		List<com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity> started = List.of();
		List<TurretElevationBlockEntity> settled = settleHubs(level, ring);
		List<BlockPos> fp = footprint(level, ring);
		try {
			TurretSearchContraption preflight = new TurretSearchContraption(ring, fp);
			List<BlockPos> cells = List.of();
			if (preflight.search(level)) {
				cells = preflight.worldPositions();
				started = TurretBearings.prepare(level, ring, cells);
			}
			TurretAssembly result = assembleBody(level, ring, fp);
			if (!result.ok()) {
				TurretBearings.rollback(started);
				restoreHubs(settled, List.of());
			} else {
				restoreHubs(settled, cells);
			}
			return result;
		} catch (AssemblyException | IllegalArgumentException ex) {
			TurretBearings.rollback(started);
			restoreHubs(settled, List.of());
			return TurretAssembly.failed(Component.literal(ex.getMessage() == null ? "Invalid turret bearing structure" : ex.getMessage()));
		} catch (RuntimeException ex) {
			TurretBearings.rollback(started);
			restoreHubs(settled, List.of());
			throw ex;
		}
	}

	static final int HUB_REACH = 8, HUB_HEIGHT = 12;

	private static List<TurretElevationBlockEntity> settleHubs(ServerLevel level, BlockPos ring) {
		List<TurretElevationBlockEntity> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(ring.offset(-HUB_REACH, 1, -HUB_REACH), ring.offset(HUB_REACH, HUB_HEIGHT, HUB_REACH))) {
			if (!level.isLoaded(p) || !(level.getBlockEntity(p) instanceof TurretElevationBlockEntity hub) || !hub.isRunning()) continue;
			if (TurretFrames.ringAt(level, p) != null) continue;
			hub.disassemble();
			if (!hub.isRunning()) {
				out.add(hub);
				LOG.info("[turret] ring {}: elevation hub {} was assembled on its own; put down to join the turret", ring.toShortString(), p.toShortString());
			}
		}
		return out;
	}

	private static void restoreHubs(List<TurretElevationBlockEntity> settled, List<BlockPos> turretCells) {
		for (TurretElevationBlockEntity hub : settled) {
			if (hub.isRemoved() || hub.isRunning() || turretCells.contains(hub.getBlockPos())) continue;
			hub.assemble();
		}
	}

	private static TurretAssembly assembleBody(ServerLevel level, BlockPos ring, List<BlockPos> fp) {
		TurretSearchContraption search = new TurretSearchContraption(ring, fp);
		try {
			if (!search.search(level)) {
				return TurretAssembly.failed(msg("no_structure"));
			}
		} catch (AssemblyException e) {
			return TurretAssembly.failed(e.component);
		}
		List<BlockPos> world = search.worldPositions();
		if (world.isEmpty() && search.cannonCells().isEmpty()) {
			return TurretAssembly.failed(msg("no_structure"));
		}
		for (BlockPos p : world) {
			BlockState st = level.getBlockState(p);
			if (st.getBlock() instanceof TurretRingBlock || st.getBlock() instanceof TurretRingPartBlock) {
				return TurretAssembly.failed(msg("nested", p.toShortString()));
			}
		}
		BlockPos pivot = pivot(ring);
		List<BlockPos> taken = new ArrayList<>(), live = new ArrayList<>();
		for (BlockPos p : world) {
			(TurretRegistry.isLiveBlock(level.getBlockState(p)) ? live : taken).add(p.immutable());
		}
		var host=(TurretRingBlockEntity)level.getBlockEntity(ring);
        var children=new PitchParts(level,pivot,host.groups(),taken,live);
        TurretContraption part = new TurretContraption();
        if (!part.fillFromWorld(level, pivot, taken) && live.isEmpty() && children.empty() && search.cannonCells().isEmpty()) {
			return TurretAssembly.failed(msg(live.isEmpty() ? "no_structure" : "live_only"));
		}
		Set<BlockPos> all = new HashSet<>(world);
        all.addAll(search.cannonCells());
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
		part.removeBlocksFromWorld(level, BlockPos.ZERO);
		for (SuperGlueEntity g : glue) {
			g.discard();
		}
		for (BlockPos p : live) {
			BlockState st = level.getBlockState(p);
			if(host.groupAt(p)==null)part.addStandIn(p, st);
			if (st.hasProperty(TurretRegistry.CARRIED)) {
				level.setBlock(p, st.setValue(TurretRegistry.CARRIED, true), 2 | 16);
			}
		}
		if (!live.isEmpty() || !children.empty() || !search.cannonCells().isEmpty()) {
			part.fitBounds();
		}
		Vec3 anchor = Vec3.atLowerCornerOf(pivot);
		children.spawn(level,ring,anchor,CraneRigMath.IDENTITY,live);
        CranePartEntity e = CranePartEntity.create(level, part, anchor);
		e.setOwner(ring);
		e.setPose(anchor, CraneRigMath.IDENTITY);
		level.addFreshEntity(e);
		LOG.info("[turret] activated at {}: {} blocks, {} live blocks left in place, {} glue boxes, part {}", ring.toShortString(), count, live.size(),
				glueBoxes.size(), e.getUUID());
		return new TurretAssembly(true, e.getUUID(), List.copyOf(glueBoxes), List.copyOf(live), count, msg("activated", count + live.size()), search.cannonCells());
	}

	/**
	 * Assemble a prefabricated glued turret anchored on an inner {@link TurretRotorBlock} (either directly above the
	 * outer ring or nearby on the ground/deck) and snap-dock it onto the outer {@code ring}.
	 */
	/**
	 * Relocate a ground-built prefabricated turret (rotor + glued hull + live blocks with full NBT + CBC cannons + glue)
	 * directly onto {@code ring.above()} in the vehicle's shipyard/world, rotated to match {@code ringFacing}.
	 * Returns the new rotor {@link BlockPos}, or {@code null} if destination cells are obstructed or search failed.
	 */
	@Nullable
	public static BlockPos relocatePrefabTurret(ServerLevel level, BlockPos ring, int size, Direction ringFacing,
			BlockPos rotorPos, List<BlockPos> rotorFp, Direction rotorFacing) {
		TurretSearchContraption search = new TurretSearchContraption(rotorPos, rotorFp, true);
		try {
			if (!search.search(level)) {
				return null;
			}
		} catch (AssemblyException e) {
			return null;
		}
		Set<BlockPos> srcCells = new HashSet<>(search.worldPositions());
		srcCells.addAll(search.cannonCells());
		if (srcCells.size() <= 1) {
			return null;
		}
		int steps = (ringFacing.get2DDataValue() - rotorFacing.get2DDataValue()) & 3;
		net.minecraft.world.level.block.Rotation rot = switch (steps) {
			case 1 -> net.minecraft.world.level.block.Rotation.CLOCKWISE_90;
			case 2 -> net.minecraft.world.level.block.Rotation.CLOCKWISE_180;
			case 3 -> net.minecraft.world.level.block.Rotation.COUNTERCLOCKWISE_90;
			default -> net.minecraft.world.level.block.Rotation.NONE;
		};
		double[] gc = TurretRingSpec.centerOffset(size, rotorFacing);
		double[] tc = TurretRingSpec.centerOffset(size, ringFacing);
		double gcx = rotorPos.getX() + gc[0], gcz = rotorPos.getZ() + gc[1];
		double tcx = ring.getX() + tc[0], tcz = ring.getZ() + tc[1];

		java.util.Map<BlockPos, BlockPos> mapping = new java.util.LinkedHashMap<>();
		for (BlockPos src : srcCells) {
			double rx = src.getX() + 0.5 - gcx;
			double rz = src.getZ() + 0.5 - gcz;
			double nx = switch (steps) {
				case 1 -> -rz;
				case 2 -> -rx;
				case 3 -> rz;
				default -> rx;
			};
			double nz = switch (steps) {
				case 1 -> rx;
				case 2 -> -rz;
				case 3 -> -rx;
				default -> rz;
			};
			int dx = (int) Math.round(tcx + nx - 0.5);
			int dy = ring.getY() + 1 + (src.getY() - rotorPos.getY());
			int dz = (int) Math.round(tcz + nz - 0.5);
			BlockPos dst = new BlockPos(dx, dy, dz);
			if (level.isOutsideBuildHeight(dst) || !level.isLoaded(dst)) {
				return null;
			}
			BlockState existing = level.getBlockState(dst);
			if (!srcCells.contains(dst) && !existing.isAir() && !existing.canBeReplaced()) {
				return null;
			}
			mapping.put(src.immutable(), dst);
		}

		// The rotor's invisible companion cells also need a free destination.
		for (BlockPos cell : TurretRingSpec.footprint(ring.above(), size, ringFacing)) {
			if (!level.isLoaded(cell) || !level.getBlockState(cell).isAir()) return null;
		}
		Set<BlockPos> allSrc = new HashSet<>(srcCells);
		allSrc.addAll(rotorFp);
		Set<SuperGlueEntity> srcGlue = new HashSet<>();
		for (BlockPos p : allSrc) {
			for (Direction d : Direction.values()) {
				if (allSrc.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(level, p, d, srcGlue);
				}
			}
		}

		List<TurretMoveCell> snaps = new ArrayList<>(mapping.size());
		for (var en : mapping.entrySet()) {
			BlockPos src = en.getKey(), dst = en.getValue();
			BlockState st = level.getBlockState(src).rotate(rot);
			net.minecraft.world.level.block.entity.BlockEntity be = level.getBlockEntity(src);
			net.minecraft.nbt.CompoundTag tag = be == null ? null : be.saveWithFullMetadata();
			if (tag != null) {
				tag.putInt("x", dst.getX());
				tag.putInt("y", dst.getY());
				tag.putInt("z", dst.getZ());
			}
			snaps.add(new TurretMoveCell(src, dst, st, tag));
		}

		for (SuperGlueEntity g : srcGlue) {
			g.discard();
		}
		TurretRotorBlock.clearCompanions(level, rotorPos, size, rotorFacing);
		for (TurretMoveCell sn : snaps) {
			level.removeBlockEntity(sn.src());
			level.setBlock(sn.src(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2 | 16 | 32);
		}

		for (TurretMoveCell sn : snaps) {
			level.setBlock(sn.dst(), sn.state(), 2 | 16);
			if (sn.nbt() != null) {
				net.minecraft.world.level.block.entity.BlockEntity newBe = level.getBlockEntity(sn.dst());
				if (newBe != null) {
					newBe.load(sn.nbt());
                    if(newBe instanceof TurretRotorBlockEntity rotor) rotor.groups=PitchGroup.read(sn.nbt(),rot);
					newBe.setChanged();
				}
			}
		}
		int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
		int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
		for (TurretMoveCell sn : snaps) {
			BlockPos d = sn.dst();
			minX = Math.min(minX, d.getX()); minY = Math.min(minY, d.getY()); minZ = Math.min(minZ, d.getZ());
			maxX = Math.max(maxX, d.getX()); maxY = Math.max(maxY, d.getY()); maxZ = Math.max(maxZ, d.getZ());
		}
		level.addFreshEntity(new SuperGlueEntity(level, new AABB(minX, minY, minZ, maxX + 1, maxY + 1, maxZ + 1)));

		BlockPos newRotor = mapping.getOrDefault(rotorPos, ring.above());
		BlockState newRotorState = level.getBlockState(newRotor);
		if (newRotorState.getBlock() instanceof TurretRotorBlock rb) {
			rb.spawnCompanions(level, newRotor, newRotorState);
		}
		return newRotor;
	}

	public static TurretAssembly assembleFromRotor(ServerLevel level, BlockPos ring, BlockPos rotorPos,
			List<BlockPos> rotorFp, Direction rotorFacing, boolean remoteSnap, Vec3 initialAnchor, double[] initialRot) {
		TurretSearchContraption search = new TurretSearchContraption(rotorPos, rotorFp, true);
		try {
			if (!search.search(level)) {
				return TurretAssembly.failed(msg("no_structure"));
			}
		} catch (AssemblyException e) {
			return TurretAssembly.failed(e.component);
		}
		List<BlockPos> world = search.worldPositions();
		if (world.size() <= 1 && search.cannonCells().isEmpty()) {
			return TurretAssembly.failed(msg("no_structure"));
		}
		Set<BlockPos> rotorSet = new HashSet<>(rotorFp);
		for (BlockPos p : world) {
			if (rotorSet.contains(p)) {
				continue;
			}
			BlockState st = level.getBlockState(p);
			if (st.getBlock() instanceof TurretRingBlock || st.getBlock() instanceof TurretRotorBlock
					|| st.getBlock() instanceof TurretRingPartBlock) {
				return TurretAssembly.failed(msg("nested", p.toShortString()));
			}
		}
		List<BlockPos> taken = new ArrayList<>(), live = new ArrayList<>();
		for (BlockPos p : world) {
			if (!remoteSnap && TurretRegistry.isLiveBlock(level.getBlockState(p))) {
				live.add(p.immutable());
			} else {
				taken.add(p.immutable());
			}
		}
		var host=(TurretRingBlockEntity)level.getBlockEntity(ring);
        if(level.getBlockEntity(rotorPos) instanceof TurretRotorBlockEntity rotor){
            if(rotor.turretSlewDps>0)host.turretSlewDps=rotor.turretSlewDps;
            else rotor.turretSlewDps=host.turretSlewDps;
            if(!rotor.groups.isEmpty())host.groups=rotor.groups;
            else rotor.groups=host.groups;
        }
        var children=new PitchParts(level,rotorPos,host.groups(),taken,live);
        TurretContraption part = new TurretContraption();
        if (!part.fillFromWorld(level, rotorPos, taken) && live.isEmpty() && children.empty() && search.cannonCells().isEmpty()) {
			return TurretAssembly.failed(msg(live.isEmpty() ? "no_structure" : "live_only"));
		}
		Set<BlockPos> all = new HashSet<>(world);
        all.addAll(search.cannonCells());
		all.addAll(rotorSet);
		Set<SuperGlueEntity> glue = new HashSet<>();
		for (BlockPos p : all) {
			for (Direction d : Direction.values()) {
				if (all.contains(p.relative(d))) {
					SuperGlueEntity.isGlued(level, p, d, glue);
				}
			}
		}
		// Store glue boxes relative to ring so stowing places them cleanly above the outer ring
		List<AABB> glueBoxes = new ArrayList<>();
		for (SuperGlueEntity g : glue) {
			glueBoxes.add(g.getBoundingBox().move(-rotorPos.getX(), -rotorPos.getY() + 1, -rotorPos.getZ()));
		}
		int count = part.getBlocks().size();
		int rotorSize = level.getBlockState(rotorPos).getBlock() instanceof TurretRotorBlock rb ? rb.ringSize() : 2;
		part.removeBlocksFromWorld(level, BlockPos.ZERO);
		TurretRotorBlock.clearCompanions(level, rotorPos, rotorSize, rotorFacing);
		for (SuperGlueEntity g : glue) {
			g.discard();
		}
		for (BlockPos p : live) {
			BlockState st = level.getBlockState(p);
			if(host.groupAt(p)==null)part.addStandIn(p, st);
			if (st.hasProperty(TurretRegistry.CARRIED)) {
				level.setBlock(p, st.setValue(TurretRegistry.CARRIED, true), 2 | 16);
			}
		}
		if (!live.isEmpty() || !children.empty() || !search.cannonCells().isEmpty()) {
			part.fitBounds();
		}
		children.spawn(level,ring,initialAnchor,initialRot,live);
        CranePartEntity e = CranePartEntity.create(level, part, initialAnchor);
		e.setOwner(ring);
		e.setPose(initialAnchor, initialRot);
		level.addFreshEntity(e);
		LOG.info("[turret] docked {}x{} prefab rotor from {} onto {}: {} blocks, part {}", rotorSize, rotorSize,
				rotorPos.toShortString(), ring.toShortString(), count, e.getUUID());
		Component message = remoteSnap
				? msg("docked", rotorSize, rotorSize, count + live.size())
				: msg("activated", count + live.size());
		return new TurretAssembly(true, e.getUUID(), List.copyOf(glueBoxes), List.copyOf(live), count, message, search.cannonCells());
	}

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
		BlockState placedAtPivot = level.getBlockState(pivot);
		if (placedAtPivot.getBlock() instanceof TurretRotorBlock rb) {
			rb.spawnCompanions(level, pivot, placedAtPivot);
		}
		return new TurretAssembly(true, null, List.of(), List.of(), count, msg("stowed", count), List.of());
	}
}
