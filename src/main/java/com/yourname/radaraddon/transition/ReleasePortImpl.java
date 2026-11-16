package com.yourname.radaraddon.transition;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.yourname.radaraddon.RadarAddonMod;
import com.yourname.radaraddon.shipyard.ShipYardCaptureGuard;
import com.yourname.radaraddon.shipyard.ShipYardSavedData;
import com.yourname.radaraddon.transition.rail.CarriageDynamics;
import com.yourname.radaraddon.transition.rail.RailCarriageContraption;
import com.yourname.radaraddon.transition.rail.RailCarriageEntity;
import com.yourname.radaraddon.transition.rail.RailCarriageState;
import com.yourname.radaraddon.transition.rail.RailPath;
import com.yourname.radaraddon.transition.rail.RailPose;
import com.yourname.radaraddon.vs2.VS2ShipOps;
import com.yourname.radaraddon.vs2.VsPhysics;
import com.yourname.radaraddon.combat.ShipLostReason;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/**
 * CVBG-RAIL-1 §3.9: the game side of a release, one step per method (order, checks and rollbacks are
 * {@link TransitionSteps}'s). A new empty VS ship is made at the carriage's anchor; every carriage cell l is written at
 * shipyard B + l with the carriage's own writer, B = the new ship's positionInShip floored, less the structure's centre
 * (so any structure that fits the build height fits; review low item); the ship's first pose puts B + l exactly where
 * the carriage drew l ({@link RailPose#releasePositionInWorld}). The carriage is only read
 * until the commit empties and discards it. Server main thread; top-level class.
 */
final class ReleasePortImpl implements ReleasePort {

	private final ServerLevel level;
	private final RailCarriageEntity entity;
	private final RailCarriageContraption c;
	private final CarriageToShip.Cause cause;
	/** The carriage's pose when the release began: anchor min corner E and rotation q {w, x, y, z}. */
	private final double[] e, q;
	/** World velocity the new ship inherits (along the rail, capped). */
	private final Vec3 vel;

	private Object ship;
	private long newShipId = -1L;
	/** Shipyard base B: carriage cell l goes to B + l. */
	private BlockPos s0;
	private ItemEntityGuard drops;
	private final Set<BlockPos> written = new LinkedHashSet<>();
	private final List<SuperGlueEntity> glueSpawned = new ArrayList<>();

	ReleasePortImpl(ServerLevel level, RailCarriageEntity entity, CarriageToShip.Cause cause) {
		this.level = level;
		this.entity = entity;
		this.c = entity.railContraption();
		this.cause = cause;
		this.e = new double[] {entity.getX(), entity.getY(), entity.getZ()};
		this.q = entity.rotation();
		this.vel = velocity(entity);
	}

	/** v along the rail (arc length, m/s, §3.3) as a world vector; zero while settling or without a readable state. */
	static Vec3 velocity(RailCarriageEntity entity) {
		RailCarriageState st = entity.state();
		RailPath path = st.path;
		if (entity.broken() || path == null || st.mode != RailCarriageState.ON_RAIL || !Double.isFinite(st.v)) {
			return Vec3.ZERO;
		}
		double v = Math.max(-CarriageDynamics.V_DRIVE_MAX, Math.min(CarriageDynamics.V_DRIVE_MAX, st.v));
		double[] t = path.tangent();
		double s = entity.railPitch();
		Vec3 dir = new Vec3(t[0], s, t[2]).normalize();
		return dir.scale(v);
	}

	long newShipId() {
		return newShipId;
	}

	@Override
	public boolean settling() {
		return entity.settling();
	}

	@Override
	public boolean fromShipStillExists() {
		long from = entity.fromShip();
		if (from < 0) {
			return false;
		}
		if (VsPhysics.shipById(level, from) == null) {
			return false;
		}
		RadarAddonMod.LOGGER.error("[CVBG] rail carriage {} came from VS ship #{} which still exists: refusing release (two copies?)",
				entity.getId(), from);
		return true;
	}

	@Override
	public void guardBegin() {
		ShipYardCaptureGuard.begin();
	}

	@Override
	public void guardEnd() {
		try {
			if (drops != null) {
				drops.removeNew("rail release (" + cause + ") -> #" + newShipId);
			}
		} finally {
			ShipYardCaptureGuard.end();
		}
	}

	@Override
	public TransitionLedger ledgerCarriage() {
		return LedgerReader.carriage(c);
	}

	@Override
	public boolean createShip() {
		BlockPos at = BlockPos.containing(e[0] + 0.5, e[1] + 0.5, e[2] + 0.5);
		Object s = VS2ShipOps.createEmptyShipAt(level, at);
		if (s == null) {
			return false;
		}
		ship = s;
		newShipId = VsPhysics.shipId(s);
		Vec3 pis = VS2ShipOps.positionInShip(s);
		if (pis == null || !Double.isFinite(pis.x) || !Double.isFinite(pis.y) || !Double.isFinite(pis.z)) {
			throw new IllegalStateException("new ship #" + newShipId + " has no positionInShip");
		}
		int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
		int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
		for (BlockPos l : c.getBlocks().keySet()) {
			lo[0] = Math.min(lo[0], l.getX());
			lo[1] = Math.min(lo[1], l.getY());
			lo[2] = Math.min(lo[2], l.getZ());
			hi[0] = Math.max(hi[0], l.getX());
			hi[1] = Math.max(hi[1], l.getY());
			hi[2] = Math.max(hi[2], l.getZ());
		}
		BlockPos centre = c.getBlocks().isEmpty() ? BlockPos.ZERO
				: new BlockPos(Math.floorDiv(lo[0] + hi[0], 2), Math.floorDiv(lo[1] + hi[1], 2), Math.floorDiv(lo[2] + hi[2], 2));
		s0 = BlockPos.containing(pis.x, pis.y, pis.z).subtract(centre);
		AABB local = c.bounds == null ? new AABB(BlockPos.ZERO) : c.bounds;
		drops = ItemEntityGuard.snapshot(level, local.move(s0.getX(), s0.getY(), s0.getZ()).inflate(2.0));
		return true;
	}

	@Override
	public void writeShip() {
		written.clear();
		glueSpawned.clear();
		Map<BlockPos, BlockState> wanted = new LinkedHashMap<>();
		// brittle cells after their supports (re-review R1)
		for (StructureBlockInfo info : ShipyardBlockWriter.placementOrder(c.getBlocks().values())) {
			BlockPos pos = s0.offset(info.pos());
			written.add(pos);                       // before the write: a half-written cell is cleared on rollback too
			ShipyardBlockWriter.write(level, pos, s0, info, c.railStorage());
			wanted.put(pos, info.state());
		}
		// an earlier cell's onPlace may have changed a later-written neighbour's state (review H2): restore them
		ShipyardBlockWriter.restoreStates(level, wanted);
		for (AABB box : c.glueBoxes()) {
			SuperGlueEntity g = new SuperGlueEntity(level, box.move(s0.getX(), s0.getY(), s0.getZ()));
			if (level.addFreshEntity(g)) {
				glueSpawned.add(g);
			}
		}
		ShipyardBlockWriter.relight(level, written);
	}

	@Override
	public TransitionLedger ledgerTarget() {
		return LedgerReader.cells(level, written, glueSpawned.size());
	}

	/**
	 * VS's inertia centre of mass counts a block's integer position as its centre; the physics frame writes the
	 * transform from that value + 0.5 (gate-2 review H3, VS core) - so the shipyard point is COM + 0.5.
	 */
	@Override
	public boolean setShipPose() {
		Vec3 raw = VS2ShipOps.centerOfMassInShip(ship);
		if (raw == null || !Double.isFinite(raw.x) || !Double.isFinite(raw.y) || !Double.isFinite(raw.z)) {
			return false;
		}
		Vec3 com = raw.add(0.5, 0.5, 0.5);
		double[] pw = RailPose.releasePositionInWorld(e, q, new double[] {com.x, com.y, com.z},
				new int[] {s0.getX(), s0.getY(), s0.getZ()});
		Quaterniond rot = new Quaterniond(q[1], q[2], q[3], q[0]).normalize();
		return VS2ShipOps.setUnloadedShipPose(ship, new Vec3(pw[0], pw[1], pw[2]), com, rot, vel, Vec3.ZERO);
	}

	@Override
	public void clearShipCells() {
		for (BlockPos p : written) {
			ShipyardBlockWriter.clear(level, p);
		}
		ShipyardBlockWriter.relight(level, written);
		written.clear();
		for (SuperGlueEntity g : glueSpawned) {
			g.discard();
		}
		glueSpawned.clear();
	}

	/**
	 * Delete the new ship now: VS deletes an unloaded ship directly, and an emptied one (mass exactly 0) never loads
	 * (review M1). Queue it only if that fails.
	 */
	@Override
	public void queueDeleteShip() {
		if (newShipId < 0) {
			return;
		}
		boolean gone = false;
		try {
			gone = ship != null && VS2ShipOps.deleteShipConfirmed(level, ship, ShipLostReason.DELETED_BY_SHIPYARD);
		} catch (RuntimeException e) {
			log("deleting the new ship #" + newShipId + " threw; queued", e);
		}
		if (!gone) {
			PendingShipDeletes.add(level, newShipId);
		}
	}

	@Override
	public void migrateToNewShip() {
		String name = entity.shipName();
		if (name != null && !name.isBlank()) {
			VS2ShipOps.setShipSlug(ship, name);
		}
		ShipYardSavedData data = ShipYardSavedData.get(level);
		if (entity.unclaimedSince() >= 0) {
			data.unclaimedSeenSince.put(newShipId, entity.unclaimedSince());
		}
		if (entity.bayProtect() >= 0) {
			data.bayProtectUntil.put(newShipId, entity.bayProtect());
		}
		data.setDirty();
	}

	@Override
	public void dismountPassengers() {
		// seated: stand up where Create puts them (P1-1c re-seats); standing on it: no stale ship drag
		for (Entity p : new ArrayList<>(entity.getPassengers())) {
			p.stopRiding();
		}
		for (Entity x : level.getEntities(entity, entity.getBoundingBox().inflate(2.0), x -> true)) {
			VsPhysics.clearShipDrag(x);
		}
	}

	@Override
	public void clearCarriage() {
		c.clearAll();
	}

	@Override
	public void discardCarriage() {
		try {
			entity.markReleased();
			entity.discard();
		} catch (RuntimeException t) {
			RadarAddonMod.LOGGER.error("[CVBG] rail carriage {}: discard threw", entity.getId(), t);
		}
	}

	@Override
	public void log(String message, Throwable cause) {
		try {
			if (cause == null) {
				RadarAddonMod.LOGGER.warn("[CVBG] rail carriage {} ({}): {}", entity.getId(), this.cause, message);
			} else {
				RadarAddonMod.LOGGER.error("[CVBG] rail carriage {} ({}): {}", entity.getId(), this.cause, message, cause);
			}
		} catch (RuntimeException ignored) {
			// logging must never break a rollback (gate-1 low item); nothing else to do here
		}
	}
}
