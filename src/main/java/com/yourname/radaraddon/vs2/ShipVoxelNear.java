package com.yourname.radaraddon.vs2;

import com.yourname.radaraddon.LaunchClearance;
import com.yourname.radaraddon.ShipRigidMotion;
import com.yourname.radaraddon.munitions.WeaponSolids;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

/**
 * RLV-2: "is any collision voxel of this ship within r blocks of these world segments", using the ship's pose of the
 * current game tick (read every call, nothing cached across ticks). Server only; loaded chunks only
 * ({@code getChunkNow}); no block entities. Same solidity rule as {@link WorldShipRayClip#hasCollisionVoxel}.
 *
 * <p>Segment end points are moved into the shipyard once; the scan itself only reads block states. VS ship scaling is
 * assumed 1 (radius is measured in shipyard blocks).
 */
public final class ShipVoxelNear {
	private ShipVoxelNear() {}

	/** The ship's rigid motion of this game tick in blocks/tick and rad/tick; null when the ship is gone. */
	public static ShipRigidMotion motion(Level level, long shipId) {
		Object ship = ship(level, shipId);
		if (ship == null) return null;
		Vec3 c = VsPhysics.worldPos(ship);
		if (c == null) return null;
		Vec3 v = VsPhysics.linearVelocity(ship);
		Vec3 w = VsPhysics.angularVelocity(ship);
		return new ShipRigidMotion(c.x, c.y, c.z, v.x / 20.0, v.y / 20.0, v.z / 20.0, w.x / 20.0, w.y / 20.0, w.z / 20.0);
	}

	/**
	 * @param worldSegs pairs of world points {ax,ay,az,bx,by,bz,...} (see {@link LaunchClearance#segments})
	 * @return true when a solid ship voxel is within {@code radius}; false when the ship is gone/unloaded or not near
	 */
	public static boolean any(Level level, long shipId, double[] worldSegs, double radius) {
		if (!(level instanceof ServerLevel) || worldSegs == null || worldSegs.length < 6) return false;
		Object ship = ship(level, shipId);
		if (ship == null) return false;
		double[] yard = new double[worldSegs.length - worldSegs.length % 6];
		for (int i = 0; i + 2 < yard.length; i += 3) {
			Vec3 p = VsPhysics.pointToLocal(ship, new Vec3(worldSegs[i], worldSegs[i + 1], worldSegs[i + 2]), false);
			if (p == null) return false;
			yard[i] = p.x;
			yard[i + 1] = p.y;
			yard[i + 2] = p.z;
		}
		AABB box = VsPhysics.localBounds(ship);
		Level yardLevel = VsPhysics.shipLevel(level, ship);
		if (!(yardLevel instanceof ServerLevel sl)) return false;
		final AABB bounds = box == null ? null : box.inflate(1.0);
		BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
		return LaunchClearance.anySolidNear((x, y, z) -> {
			if (bounds != null && !bounds.contains(x + 0.5, y + 0.5, z + 0.5)) return false;
			m.set(x, y, z);
			var ch = sl.getChunkSource().getChunkNow(x >> 4, z >> 4);
			if (ch == null) return false;
			BlockState st = ch.getBlockState(m);
			if (st.isAir() || WeaponSolids.passesThrough(st)) return false;
			return !st.getCollisionShape(sl, m, CollisionContext.empty()).isEmpty();
		}, yard, radius);
	}

	/**
	 * RLV-4 client: any loaded ship with a solid voxel within {@code radius} of the round's probe segments (body and
	 * look-ahead relative to that ship, {@link LaunchClearance#segments}). Reads the client level's shipyard blocks
	 * with {@code isLoaded}; nothing is loaded or cached.
	 */
	public static boolean anyShipNearClient(Level level, Vec3 p, Vec3 v, double gravity, double radius) {
		if (level == null || !level.isClientSide() || p == null || v == null || !VsPhysics.isLiveLevel(level)) return false;
		AABB near = new AABB(p, p.add(v.scale(LaunchClearance.LOOKAHEAD_TICKS))).inflate(LaunchClearance.BODY_LEN + radius + 1.0);
		for (Object ship : VsPhysics.allShips(level)) {
			AABB box = VsPhysics.worldBounds(ship);
			if (box == null || !box.inflate(radius + 1.0).intersects(near)) continue;
			Vec3 c = VsPhysics.worldPos(ship);
			Vec3 sv = VsPhysics.linearVelocity(ship);
			Vec3 w = VsPhysics.angularVelocity(ship);
			ShipRigidMotion m = c == null ? null
					: new ShipRigidMotion(c.x, c.y, c.z, sv.x / 20.0, sv.y / 20.0, sv.z / 20.0, w.x / 20.0, w.y / 20.0, w.z / 20.0);
			double[] seg = LaunchClearance.segments(p.x, p.y, p.z, v.x, v.y, v.z, 0.0, gravity, 0.0, m);
			double[] yard = new double[seg.length];
			boolean ok = true;
			for (int i = 0; i + 2 < seg.length; i += 3) {
				Vec3 y = VS2ReflectionHelper.worldPosToShipyard(ship, seg[i], seg[i + 1], seg[i + 2]);
				if (y == null) { ok = false; break; }
				yard[i] = y.x;
				yard[i + 1] = y.y;
				yard[i + 2] = y.z;
			}
			if (!ok) continue;
			BlockPos.MutableBlockPos mp = new BlockPos.MutableBlockPos();
			if (LaunchClearance.anySolidNear((x, y, z) -> {
				mp.set(x, y, z);
				if (!level.isLoaded(mp)) return false;
				BlockState st = level.getBlockState(mp);
				if (st.isAir() || WeaponSolids.passesThrough(st)) return false;
				return !st.getCollisionShape(level, mp, CollisionContext.empty()).isEmpty();
			}, yard, radius)) {
				return true;
			}
		}
		return false;
	}

	private static Object ship(Level level, long shipId) {
		if (level == null || shipId <= 0L || !VsPhysics.isLiveLevel(level)) return null;
		Object ship = VsPhysics.loadedShipById(level, shipId);
		return ship != null ? ship : VsPhysics.shipById(level, shipId);
	}
}
