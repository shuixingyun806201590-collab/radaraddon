package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.RadarRegistry;
import com.yourname.radaraddon.network.AiLockWarnPacket;
import com.yourname.radaraddon.network.RadarAddonNetwork;
import com.yourname.radaraddon.radar.SensorIlluminateIndex;
import com.yourname.radaraddon.sensor.IlluminateKind;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import com.yourname.radaraddon.vs2.VsShipCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * 锁定阶段：照射登记 + 给目标船附近玩家光柱包。不碰 FakeLevel。
 */
public final class AiLockWarnServer {

	public static final double SEND_RANGE = 384.0;

	private AiLockWarnServer() {}

	public static void pulse(ServerLevel level, BlockPos source, long myShipId, long targetShipId,
							 int lockLeft, int lockTotal, boolean active) {
		pulse(level, source, myShipId, targetShipId, null, lockLeft, lockTotal, active);
	}

	public static void pulse(ServerLevel level, BlockPos source, long myShipId, long targetShipId,
							 Vec3 fallbackTgt, int lockLeft, int lockTotal, boolean active) {
		if (level == null || source == null || !VS2ReflectionHelper.isLiveMinecraftLevel(level)) return;
		if (targetShipId == 0L && fallbackTgt == null) return;
		BlockPos key = source.immutable();
		if (targetShipId != 0L && active) {
			RadarRegistry.registerTracking(level, key, targetShipId);
			Vec3 src = VsShipCache.getRadarWorldPos(level, key);
			Vec3 tgt = VsShipCache.get(level, targetShipId).map(VsShipCache.CachedShip::pos).orElse(null);
			if (tgt == null) {
				Object ship = VS2ReflectionHelper.getShipById(level, targetShipId);
				tgt = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
			}
			if (tgt != null && src != null) {
				double heading = Math.toDegrees(Math.atan2(src.z - tgt.z, src.x - tgt.x));
				SensorIlluminateIndex.publish(level, targetShipId, myShipId, IlluminateKind.TRACK, heading, 1.0f);
			}
		} else if (!active) {
			RadarRegistry.unregisterTracking(level, key);
		}
		send(level, key, targetShipId, lockLeft, lockTotal, active, fallbackTgt);
	}

	public static void send(ServerLevel level, BlockPos source, long targetShipId,
							int lockLeft, int lockTotal, boolean active) {
		send(level, source, targetShipId, lockLeft, lockTotal, active, null);
	}

	public static void send(ServerLevel level, BlockPos source, long targetShipId,
							int lockLeft, int lockTotal, boolean active, Vec3 fallbackTgt) {
		if (true) return;
		double cx, cy, cz, dx, dy, dz;
		if (targetShipId != 0L) {
			var opt = VsShipCache.get(level, targetShipId);
			if (opt.isPresent()) {
				var s = opt.get();
				cx = s.pos().x;
				cy = s.pos().y;
				cz = s.pos().z;
				dx = s.dx();
				dy = s.dy();
				dz = s.dz();
			} else {
				Object ship = VS2ReflectionHelper.getShipById(level, targetShipId);
				Vec3 p = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
				if (p == null) {
					if (fallbackTgt == null) return;
					cx = fallbackTgt.x;
					cy = fallbackTgt.y;
					cz = fallbackTgt.z;
					dx = 8;
					dy = 6;
					dz = 8;
				} else {
					cx = p.x;
					cy = p.y;
					cz = p.z;
					dx = 16;
					dy = 12;
					dz = 16;
				}
			}
		} else {
			if (fallbackTgt == null) return;
			cx = fallbackTgt.x;
			cy = fallbackTgt.y;
			cz = fallbackTgt.z;
			dx = 4;
			dy = 6;
			dz = 4;
		}
		AiLockWarnPacket pkt = new AiLockWarnPacket(
				source.immutable(), targetShipId, active, lockLeft, Math.max(1, lockTotal),
				cx, cy, cz, dx, dy, dz);
		RadarAddonNetwork.sendToPlayersNear(level, new Vec3(cx, cy, cz), SEND_RANGE, pkt);
		Vec3 src = VsShipCache.getRadarWorldPos(level, source);
		if (src != null && src.distanceToSqr(cx, cy, cz) > 16.0) {
			RadarAddonNetwork.sendToPlayersNear(level, src, SEND_RANGE, pkt);
		}
	}
}
