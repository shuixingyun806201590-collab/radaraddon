package com.yourname.radaraddon.sonar;

import com.yourname.radaraddon.BreadMissileVsSafety;
import com.yourname.radaraddon.IffRegistry;
import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.block.entity.SonarBlockEntity;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import com.yourname.radaraddon.world.ExistingBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 制导鱼雷只跟声纳锁，不跟火控/机载雷达。
 * 优先本船声纳；没有则取附近已开机且有锁的声纳。
 */
public final class SonarHoming {
	public static final String NBT_SHIP = "sonar_lock_ship";
	public static final String NBT_COORD = "坐标模式";
	public static final String NBT_LOST_SAMPLES = "radaraddon_sonar_lost";
	public static final double SEARCH_RANGE = 96.0;
	public static final int REACQUIRE_AFTER_MISSES = 2;

	private SonarHoming() {}

	public static long findLock(ServerLevel sl, BlockPos from) {
		if (sl == null || from == null) return 0L;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return 0L;
		Vec3 origin = VsShipCache.getBlockWorldPos(sl, from);
		long ownId = shipIdAt(sl, from);
		return pickLock(sl, origin, ownId, SEARCH_RANGE * SEARCH_RANGE, true);
	}

	/** 飞行中按发射舰再抓本船声纳锁（不扫世界 BE）。 */
	public static boolean reacquire(Entity projectile, ServerLevel sl) {
		if (projectile == null || sl == null) return false;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return false;
		long ownId = BreadMissileVsSafety.launchShipId(projectile);
		long ship = pickLock(sl, projectile.position(), ownId, 256.0 * 256.0, ownId > 0L);
		if (ship <= 0L) return false;
		return writeLock(projectile, sl, ship);
	}

	public static void stamp(Entity projectile, ServerLevel sl, BlockPos from) {
		if (projectile == null || sl == null) return;
		long ship = findLock(sl, from);
		if (ship == 0L) return;
		writeLock(projectile, sl, ship);
	}

	public static boolean stampShip(Entity projectile, ServerLevel sl, long ship) {
		if (projectile == null || sl == null || ship <= 0L) return false;
		return writeLock(projectile, sl, ship);
	}

	/**
	 * 有效目标继续刷新；连续两次采样失败才清旧锁并重捕获，兼顾缓存短缺口与真实失锁。
	 */
	public static boolean maintainAim(Entity projectile, ServerLevel sl) {
		if (projectile == null || sl == null) return false;
		CompoundTag nbt = projectile.getPersistentData();
		if (nbt.getLong(NBT_SHIP) <= 0L) {
			return reacquire(projectile, sl);
		}
		if (refreshAim(projectile, sl)) {
			nbt.remove(NBT_LOST_SAMPLES);
			return true;
		}
		int misses = nbt.getInt(NBT_LOST_SAMPLES) + 1;
		nbt.putInt(NBT_LOST_SAMPLES, misses);
		if (misses < REACQUIRE_AFTER_MISSES) return false;
		clearTarget(projectile);
		boolean acquired = reacquire(projectile, sl);
		if (acquired) projectile.getPersistentData().remove(NBT_LOST_SAMPLES);
		return acquired;
	}

	/** 每 tick 把目标点刷新到被锁船体（偏龙骨、尽量留在水里）。 */
	public static boolean refreshAim(Entity projectile, ServerLevel sl) {
		if (projectile == null || sl == null) return false;
		long ship = projectile.getPersistentData().getLong(NBT_SHIP);
		if (ship <= 0L) return false;
		Vec3 aim = aimPoint(sl, ship, projectile);
		if (aim == null) return false;
		CompoundTag nbt = projectile.getPersistentData();
		nbt.putDouble("target_X", aim.x);
		nbt.putDouble("target_Y", aim.y);
		nbt.putDouble("target_Z", aim.z);
		nbt.putDouble("target_x", aim.x);
		nbt.putDouble("target_y", aim.y);
		nbt.putDouble("target_z", aim.z);
		nbt.putBoolean(NBT_COORD, true);
		nbt.putLong("target_ship", ship);
		return true;
	}

	public static Vec3 aimPoint(ServerLevel sl, long shipId, Entity torpedo) {
		var opt = VsShipCache.get(sl, shipId);
		if (opt.isEmpty()) return null;
		VsShipCache.CachedShip t = opt.get();
		Vec3 pred = t.predictedPos(sl.getGameTime());
		double y = pred.y - t.dy() * 0.35;
		if (torpedo != null) {
			y = Math.min(y, torpedo.getY());
		}
		BlockPos probe = BlockPos.containing(pred.x, y, pred.z);
		if (sl.getChunkSource().hasChunk(probe.getX() >> 4, probe.getZ() >> 4)
				&& !sl.getFluidState(probe).is(net.minecraft.tags.FluidTags.WATER)
				&& sl.getBlockState(probe).getBlock() != Blocks.WATER
				&& torpedo != null) {
			y = torpedo.getY();
		}
		return new Vec3(pred.x, y, pred.z);
	}

	private static boolean writeLock(Entity projectile, ServerLevel sl, long ship) {
		Vec3 aim = aimPoint(sl, ship, projectile);
		if (aim == null) return false;
		CompoundTag nbt = projectile.getPersistentData();
		nbt.putLong(NBT_SHIP, ship);
		nbt.putLong("target_ship", ship);
		nbt.putBoolean(NBT_COORD, true);
		nbt.putDouble("target_X", aim.x);
		nbt.putDouble("target_Y", aim.y);
		nbt.putDouble("target_Z", aim.z);
		nbt.putDouble("target_x", aim.x);
		nbt.putDouble("target_y", aim.y);
		nbt.putDouble("target_z", aim.z);
		return true;
	}

	public static void clearTarget(Entity projectile) {
		if (projectile == null) return;
		CompoundTag nbt = projectile.getPersistentData();
		nbt.remove(NBT_SHIP);
		nbt.remove("target_ship");
		nbt.putBoolean(NBT_COORD, false);
		nbt.remove("target_X");
		nbt.remove("target_Y");
		nbt.remove("target_Z");
		nbt.remove("target_x");
		nbt.remove("target_y");
		nbt.remove("target_z");
		nbt.remove(NBT_LOST_SAMPLES);
	}

	private static long pickLock(ServerLevel sl, Vec3 origin, long ownId, double maxNearD, boolean preferOwn) {
		long bestSame = 0L;
		double bestSameD = Double.MAX_VALUE;
		long bestNear = 0L;
		double bestNearD = maxNearD;
		for (var entry : RadarRegistry.getTrackingRadars(sl).entrySet()) {
			BlockPos pos = entry.getKey();
			long shipId = entry.getValue();
			if (shipId <= 0L) continue;
			if (ownId > 0L && (shipId == ownId || IffRegistry.isFriend(sl, ownId, shipId))) continue;
			BlockEntity be = ExistingBlockEntities.get(sl, pos);
			if (!(be instanceof SonarBlockEntity sonar)) continue;
			if (!sonar.isPowered() || !sonar.isLocked() || sonar.getLockedShipId() != shipId) continue;
			Vec3 sp = VsShipCache.getBlockWorldPos(sl, pos);
			double d = origin.distanceToSqr(sp);
			long sonarShip = shipIdAt(sl, pos);
			if (preferOwn && ownId > 0L && sonarShip == ownId) {
				if (d < bestSameD) {
					bestSameD = d;
					bestSame = shipId;
				}
			} else if (d < bestNearD) {
				bestNearD = d;
				bestNear = shipId;
			}
		}
		return bestSame != 0L ? bestSame : bestNear;
	}

	private static long shipIdAt(ServerLevel sl, BlockPos pos) {
		Object ship = VS2ReflectionHelper.getShipManagingPos(sl, pos);
		long id = VS2ReflectionHelper.getShipId(ship);
		return id > 0L ? id : 0L;
	}
}
