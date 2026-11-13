package com.yourname.radaraddon.transition;

import com.simibubi.create.content.contraptions.MountedStorage;
import com.simibubi.create.content.contraptions.actors.seat.SeatEntity;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.combat.ShipLostReason;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.transition.rail.RailCarriageContraption;
import com.yourname.radaraddon.transition.rail.RailCarriageEntity;
import com.yourname.radaraddon.transition.rail.RailCarriageState;
import com.yourname.radaraddon.vs2.FarCoordEntityGuard;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.world.LoadedBlocks;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * CVBG-RAIL-1 §3.5: the game side of an install, one step per method (order, checks and rollbacks are
 * {@link TransitionSteps}'s). The ship's cells are read and cleared in the shipyard (2.8e7 coordinates); the carriage
 * appears at the ship's exact world pose and settles onto the rail. Server main thread; top-level class.
 */
public final class InstallPortImpl implements InstallPort {

	private final ServerLevel level;
	private final Object ship;
	private final long shipId;
	private final ShipFacts facts;
	private final boolean targetClear;
	/** The ship's slide rail (shipyard) = the carriage's anchor; the ship's non-air cells; its glue. */
	private final BlockPos anchor;
	private final List<BlockPos> cells;
	private final List<SuperGlueEntity> glue;
	private final List<SeatEntity> seats;
	private final RailCarriageState state;
	private final AABB yardBox;

	private RailCarriageContraption capture;
	private RailCarriageEntity entity;
	private ItemEntityGuard drops;
	private final Set<BlockPos> written = new HashSet<>();
	private final String name;

	InstallPortImpl(ServerLevel level, Object ship, ShipFacts facts, boolean targetClear, BlockPos anchor, List<BlockPos> cells,
			List<SuperGlueEntity> glue, List<SeatEntity> seats, RailCarriageState state, AABB yardBox) {
		this.level = level;
		this.ship = ship;
		this.shipId = VsPhysics.shipId(ship);
		this.facts = facts;
		this.targetClear = targetClear;
		this.anchor = anchor;
		this.cells = cells;
		this.glue = glue;
		this.seats = seats;
		this.state = state;
		this.yardBox = yardBox;
		this.name = facts.name;
	}

	@Override
	public ShipFacts facts() {
		return facts;
	}

	@Override
	public boolean targetVolumeClear() {
		return targetClear;
	}

	@Override
	public void guardBegin() {
		ShipYardCaptureGuard.begin();
		drops = ItemEntityGuard.snapshot(level, yardBox.inflate(2.0));
	}

	@Override
	public void guardEnd() {
		try {
			if (drops != null) {
				drops.removeNew("rail install #" + shipId);
			}
		} finally {
			ShipYardCaptureGuard.end();
		}
	}

	@Override
	public TransitionLedger ledgerSource() {
		return LedgerReader.cells(level, cells, glue.size());
	}

	@Override
	public boolean captureIntoCarriage() {
		RailCarriageContraption c = new RailCarriageContraption();
		List<AABB> boxes = new ArrayList<>();
		for (SuperGlueEntity g : glue) {
			boxes.add(g.getBoundingBox());
		}
		if (!c.fillFromShipyard(level, anchor, cells, boxes)) {
			return false;
		}
		capture = c;
		return true;
	}

	@Override
	public long packetBytes() {
		try {
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			NbtIo.write(capture.writeNBT(true), new DataOutputStream(bytes));
			return bytes.size();
		} catch (java.io.IOException e) {
			throw new IllegalStateException("cannot size the spawn data", e);
		}
	}

	@Override
	public void dropCapture() {
		if (entity == null) {
			capture = null;
		}
	}

	@Override
	public void removeSource() {
		// Create's own removal: storage taken over first (items move into the carriage), then the cells cleared without
		// drops (RAIL-1 §2.1 C3); the glue boxes are already in the carriage, the glue entities go here
		capture.removeBlocksFromWorld(level, BlockPos.ZERO);
		for (SuperGlueEntity g : glue) {
			g.discard();
		}
	}

	@Override
	public TransitionLedger ledgerCarriage() {
		return LedgerReader.carriage(capture);
	}

	@Override
	public boolean spawnCarriage() {
		RailCarriageEntity e = RailCarriageEntity.create(level, capture, state);
		e.setMigrated(name, -1L, -1L, shipId);
		if (!level.addFreshEntity(e)) {
			return false;
		}
		entity = e;
		return true;
	}

	@Override
	public void movePassengersToWorld() {
		for (SeatEntity seat : seats) {
			List<Entity> riders = new ArrayList<>(seat.getPassengers());
			Vec3 world = VsPhysics.pointToWorld(ship, seat.position(), false);
			for (Entity r : riders) {
				r.stopRiding();
				if (world != null && !FarCoordEntityGuard.isLethalWorldPos(world.x, world.y + 0.5, world.z)) {
					r.teleportTo(world.x, world.y + 0.5, world.z);
				}
				VsPhysics.clearShipDrag(r);
			}
			seat.discard();
		}
	}

	@Override
	public boolean deleteShip() {
		// the old ship must hold nothing any more: a cell the scan missed would be deleted with it (refuse -> write back)
		BlockPos lo = BlockPos.containing(yardBox.minX - 1, yardBox.minY - 1, yardBox.minZ - 1);
		BlockPos hi = BlockPos.containing(yardBox.maxX + 1, yardBox.maxY + 1, yardBox.maxZ + 1);
		for (BlockPos p : BlockPos.betweenClosed(lo, hi)) {
			net.minecraft.world.level.block.state.BlockState st = LoadedBlocks.state(level, p);
			if (st == null || !st.isAir()) {
				log("old ship still holds " + st + " at " + p.toShortString() + " after the capture; not deleting it", null);
				return false;
			}
		}
		return VS2ShipOps.deleteShipConfirmed(level, ship, ShipLostReason.DELETED_BY_SHIPYARD);
	}

	@Override
	public boolean shipStillExists() {
		return VsPhysics.shipById(level, shipId) != null;
	}

	@Override
	public void migrateShipKeyedState() {
		ShipYardSavedData data = ShipYardSavedData.get(level);
		Long unclaimed = data.unclaimedSeenSince.remove(shipId);
		Long bay = data.bayProtectUntil.remove(shipId);
		data.setDirty();
		entity.setMigrated(name, unclaimed == null ? -1L : unclaimed, bay == null ? -1L : bay, shipId);
		AABB world = entity.getBoundingBox().inflate(4.0);
		for (Entity e : level.getEntities((Entity) null, world, x -> true)) {
			VsPhysics.clearShipDrag(e);
		}
	}

	@Override
	public void writeBack() {
		written.clear();
		RailCarriageContraption c = capture;
		List<BlockPos> touched = new ArrayList<>();
		for (StructureBlockInfo info : c.getBlocks().values()) {
			BlockPos pos = anchor.offset(info.pos());
			MountedStorage ms = c.railStorage().itemCells().get(info.pos());
			if (level.getBlockState(pos).isAir() || level.getBlockState(pos).getBlock() != info.state().getBlock()) {
				ShipyardBlockWriter.write(level, pos, anchor, info, c.railStorage());
				written.add(pos);
				touched.add(pos);
			} else if ((ms != null && ms.isValid()) || c.railStorage().fluidCells().containsKey(info.pos())) {
				ShipyardBlockWriter.writeStorageOnly(level, pos, info, c.railStorage());
				touched.add(pos);
			}
		}
		for (AABB box : c.glueBoxes()) {
			level.addFreshEntity(new SuperGlueEntity(level, box.move(anchor.getX(), anchor.getY(), anchor.getZ())));
		}
		ShipyardBlockWriter.relight(level, touched);
	}

	@Override
	public void clearWrittenBack() {
		for (BlockPos p : written) {
			ShipyardBlockWriter.clear(level, p);
		}
		ShipyardBlockWriter.relight(level, written);
		written.clear();
	}

	@Override
	public void reconcileRemainder() {
		RailCarriageContraption c = capture;
		List<BlockPos> drop = new ArrayList<>();
		for (StructureBlockInfo info : c.getBlocks().values()) {
			BlockPos pos = anchor.offset(info.pos());
			if (level.getBlockState(pos).getBlock() != info.state().getBlock()) {
				continue;
			}
			MountedStorage ms = c.railStorage().itemCells().get(info.pos());
			com.simibubi.create.content.contraptions.MountedFluidStorage mf = c.railStorage().fluidCells().get(info.pos());
			// every storage this cell has was taken over (or it has none): the carriage holds the cell
			boolean carriageHolds = (ms == null || ms.isValid()) && (mf == null || mf.isValid());
			if (carriageHolds) {
				ShipyardBlockWriter.clear(level, pos);
			} else {
				drop.add(info.pos());                    // the world kept its items: the world keeps the block
			}
		}
		for (BlockPos local : drop) {
			c.getBlocks().remove(local);
			c.railStorage().forget(local);
		}
	}

	@Override
	public void forgetSourceShip() {
		if (entity != null) {
			entity.forgetSource();
		}
		boolean empty = true;
		for (BlockPos p : cells) {
			empty &= level.getBlockState(p).isAir();
		}
		if (empty) {
			PendingShipDeletes.add(level, shipId);
		} else {
			RadarAddonMod.LOGGER.warn("[CVBG] install rollback kept the carriage; old ship #{} still holds blocks the removal never reached", shipId);
		}
	}

	@Override
	public void clearCarriage() {
		if (capture != null) {
			capture.clearAll();
		}
	}

	@Override
	public void discardCarriage() {
		try {
			if (entity != null) {
				entity.markReleased();
				entity.discard();
			}
		} catch (RuntimeException t) {
			RadarAddonMod.LOGGER.error("[CVBG] ship #{}: discarding the carriage threw", shipId, t);
		}
	}

	@Override
	public void log(String message, Throwable cause) {
		try {
			if (cause == null) {
				RadarAddonMod.LOGGER.warn("[CVBG] ship #{}: {}", shipId, message);
			} else {
				RadarAddonMod.LOGGER.error("[CVBG] ship #{}: {}", shipId, message, cause);
			}
		} catch (RuntimeException ignored) {
			// logging must never break a rollback (gate-1 low item)
		}
	}

	RailCarriageEntity entity() {
		return entity;
	}
}
