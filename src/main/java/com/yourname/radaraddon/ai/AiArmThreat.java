package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.ActiveMissileIndex;
import com.yourname.radaraddon.ActiveMissileSnap;
import com.yourname.radaraddon.AntiRadiationHelper;
import com.yourname.radaraddon.combat.CombatRangeConfig;
import com.yourname.radaraddon.combat.RwrScan;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 反辐射弹来袭判定（PL004-W5 A 段）。只凭"有一枚没丢锁的反辐射弹冲我来"：
 * 不读辐射源索引，不直接读导弹的目标 NBT（朝向判定交给 {@link RwrScan#inboundToSelf}）。
 * <p>
 * 不用 {@link RwrScan#nearestInbound}：它只给最近一枚，可能是挡在前面的普通弹。
 */
public final class AiArmThreat {
	/** 每船最多每 5 拍扫一次。 */
	public static final int SCAN_EVERY = 5;
	/** 预计到达拍数上限（不靠近 / 速度太慢时取这个）。 */
	public static final int ETA_CAP = 600;
	/** 接近速度低于这个（格/拍）视作不靠近。 */
	public static final double MIN_CLOSING = 0.1;

	private static final ConcurrentHashMap<ResourceKey<Level>, ConcurrentHashMap<Long, AiArmThreatMemo>> MEMO =
			new ConcurrentHashMap<>();

	private AiArmThreat() {
	}

	/** @return 最近一枚来袭、未丢锁的反辐射弹；没有返回 null。每船 5 拍内重复调用返回缓存。 */
	public static ArmThreat scan(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel, long now) {
		if (sl == null || ownPos == null || ownShipId == 0L) return null;
		ConcurrentHashMap<Long, AiArmThreatMemo> byShip = MEMO.computeIfAbsent(sl.dimension(), k -> new ConcurrentHashMap<>());
		AiArmThreatMemo memo = byShip.get(ownShipId);
		if (memo != null && now >= memo.at && now - memo.at < SCAN_EVERY) return memo.hit;
		ArmThreat hit = nearest(sl, ownShipId, ownPos, ownVel == null ? Vec3.ZERO : ownVel);
		byShip.put(ownShipId, new AiArmThreatMemo(now, hit));
		return hit;
	}

	static ArmThreat nearest(ServerLevel sl, long ownShipId, Vec3 ownPos, Vec3 ownVel) {
		double hull = RwrScan.hullHalf(sl, ownShipId);
		Entity best = null;
		UUID bestId = null;
		double bestDist = Double.MAX_VALUE;
		for (ActiveMissileSnap snap : ActiveMissileIndex.query(sl, ownPos, CombatRangeConfig.ESM_MISSILE)) {
			if (snap == null || snap.id() == null) continue;
			Entity e = ActiveMissileIndex.resolve(sl, snap.id());
			if (e == null || !e.isAlive() || e.isRemoved()) continue;
			if (!AntiRadiationHelper.isArm(e)) continue;
			if (AntiRadiationHelper.hasLostLock(e)) continue;
			if (!RwrScan.inboundToSelf(sl, ownShipId, ownPos, ownVel, hull, e)) continue;
			double d = e.position().distanceTo(ownPos);
			if (d >= bestDist) continue;
			bestDist = d;
			best = e;
			bestId = snap.id();
		}
		if (best == null) return null;
		Vec3 at = best.position();
		int sector = RwrScan.sector8(Math.toDegrees(Math.atan2(at.z - ownPos.z, at.x - ownPos.x)));
		return new ArmThreat(bestId, bestDist, sector, eta(at, best.getDeltaMovement(), ownPos, ownVel, bestDist));
	}

	/** 按相对接近速度估到达拍数，限 [0, {@link #ETA_CAP}]。 */
	public static int eta(Vec3 missilePos, Vec3 missileVel, Vec3 ownPos, Vec3 ownVel, double dist) {
		if (missilePos == null || ownPos == null || !Double.isFinite(dist)) return ETA_CAP;
		if (dist <= 0.0) return 0;
		double rvx = (missileVel == null ? 0.0 : missileVel.x) - (ownVel == null ? 0.0 : ownVel.x);
		double rvy = (missileVel == null ? 0.0 : missileVel.y) - (ownVel == null ? 0.0 : ownVel.y);
		double rvz = (missileVel == null ? 0.0 : missileVel.z) - (ownVel == null ? 0.0 : ownVel.z);
		double tx = ownPos.x - missilePos.x;
		double ty = ownPos.y - missilePos.y;
		double tz = ownPos.z - missilePos.z;
		double len = Math.sqrt(tx * tx + ty * ty + tz * tz);
		if (len < 1e-6) return 0;
		double closing = (rvx * tx + rvy * ty + rvz * tz) / len;
		if (!(closing > MIN_CLOSING)) return ETA_CAP;
		double ticks = Math.ceil(dist / closing);
		return (int) Math.max(0.0, Math.min(ETA_CAP, ticks));
	}

	public static void releaseShip(long shipId) {
		if (shipId == 0L) return;
		for (ConcurrentHashMap<Long, AiArmThreatMemo> map : MEMO.values()) map.remove(shipId);
	}

	public static void clearDimension(ResourceKey<Level> dim) {
		if (dim == null) return;
		MEMO.remove(dim);
	}

	public static void clearAll() {
		MEMO.clear();
	}
}
