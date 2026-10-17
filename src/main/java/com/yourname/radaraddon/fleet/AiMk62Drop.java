package com.yourname.radaraddon.fleet;

import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;

/**
 * AI 空投 MK62。玩家水雷寿命与武装逻辑不走这里。
 */
public final class AiMk62Drop {
	public static final String TAG = "AiAirMk62";
	public static final String EXPIRE = "AiAirExpire";
	public static final String LAND = "AiAirLand";
	public static final String SID = "AiAirSid";
	public static final String LEADX = "AiAirLeadX";
	public static final String LEADZ = "AiAirLeadZ";
	public static final String TGTX = "AiAirTgtX";
	public static final String TGTZ = "AiAirTgtZ";
	public static final int MAX = 40;
	public static final long TTL_TICKS = 20L * 60L * 5L;

	private AiMk62Drop() {
	}

	public static boolean drop(ServerLevel level, BlockPos rack, Vec3 pos, Vec3 dir) {
		return drop(level, rack, pos, dir, 0L, pos == null ? 0.0 : pos.x, pos == null ? 0.0 : pos.z, null);
	}

	public static boolean drop(ServerLevel level, BlockPos rack, Vec3 pos, Vec3 dir, long sid, double leadX,
			double leadZ, Vec3 tgt) {
		if (level == null || pos == null || !Double.isFinite(pos.x) || !Double.isFinite(pos.z)) {
			return false;
		}
		Vec3 leave = dir;
		if (leave == null || leave.lengthSqr() < 0.5) {
			leave = new Vec3(0.0, -1.0, 0.0);
		}
		evictOldest(level);
		Projectile spawned = FleetLaunch.create(level, FleetRound.MK62);
		if (!(spawned instanceof NavalMineEntity mine)) {
			return false;
		}
		BlockPos at = rack == null ? BlockPos.containing(pos) : rack;
		if (!FleetLaunch.spawn(level, mine, at, pos, leave)) {
			return false;
		}
		mine.markRailDrop();
		mine.getPersistentData().putBoolean(TAG, true);
		mine.getPersistentData().putLong(EXPIRE, level.getGameTime() + TTL_TICKS);
		mine.getPersistentData().putLong(SID, sid);
		mine.getPersistentData().putDouble(LEADX, leadX);
		mine.getPersistentData().putDouble(LEADZ, leadZ);
		if (tgt != null && Double.isFinite(tgt.x) && Double.isFinite(tgt.z)) {
			mine.getPersistentData().putDouble(TGTX, tgt.x);
			mine.getPersistentData().putDouble(TGTZ, tgt.z);
		}
		return true;
	}

	public static void probeLand(NavalMineEntity mine, ServerLevel level) {
		if (mine == null || level == null || !mine.getPersistentData().getBoolean(TAG)
				|| mine.getPersistentData().getBoolean(LAND)) {
			return;
		}
		boolean wet = level.getFluidState(mine.blockPosition()).is(net.minecraft.tags.FluidTags.WATER);
		if (!wet && !mine.onGround()) {
			return;
		}
		mine.getPersistentData().putBoolean(LAND, true);
		long sid = mine.getPersistentData().getLong(SID);
		Object him = sid == 0L ? null : VS2ReflectionHelper.getShipById(level, sid);
		if (him == null && sid != 0L) {
			him = VS2ReflectionHelper.getLoadedShipById(level, sid);
		}
		Vec3 tgt = him == null ? null : VS2ReflectionHelper.getShipPos(him);
		Vec3 vel = him == null ? Vec3.ZERO : VS2ReflectionHelper.getShipVelocity(him);
		if (vel == null) {
			vel = Vec3.ZERO;
		}
		double mx = mine.getX();
		double mz = mine.getZ();
		double leadX = mine.getPersistentData().getDouble(LEADX);
		double leadZ = mine.getPersistentData().getDouble(LEADZ);
		double miss = Math.hypot(mx - leadX, mz - leadZ);
		double dist = -1.0;
		double closeRate = 0.0;
		String side = "notgt";
		double tx = 0.0;
		double tz = 0.0;
		if (tgt != null && Double.isFinite(tgt.x) && Double.isFinite(tgt.z)) {
			tx = tgt.x;
			tz = tgt.z;
			double dx = mx - tx;
			double dz = mz - tz;
			dist = Math.hypot(dx, dz);
			double spd = Math.hypot(vel.x, vel.z);
			if (dist > 0.01 && spd >= 0.2) {
				closeRate = -(dx * vel.x + dz * vel.z) / dist;
				if (closeRate > 0.15) {
					side = "close";
				} else if (closeRate < -0.15) {
					side = "open";
				} else {
					side = "abeam";
				}
			} else if (dist >= 0.0) {
				side = "still";
			}
		}
		level.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD, mx, mine.getY() + 1.2, mz, 24, 0.8,
				0.6, 0.8, 0.02);
		if (tgt != null) {
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.HAPPY_VILLAGER, tx, tgt.y + 2.0, tz, 16, 1.2,
					0.4, 1.2, 0.0);
		}
		// #region agent log
		try {
			if (com.yourname.radaraddon.debug.DebugProbe.ON) java.nio.file.Files.writeString(java.nio.file.Path.of("D:/5/debug-a1aecd.log"),
					"{\"sessionId\":\"a1aecd\",\"hypothesisId\":\"P1\",\"runId\":\"land-probe\",\"location\":\"AiMk62Drop.probeLand\",\"message\":\"land\",\"data\":{\"id\":"
							+ mine.getId() + ",\"age\":" + mine.tickCount + ",\"wet\":" + wet + ",\"x\":" + r(mx)
							+ ",\"y\":" + r(mine.getY()) + ",\"z\":" + r(mz) + ",\"tgtX\":" + r(tx) + ",\"tgtZ\":"
							+ r(tz) + ",\"dist\":" + r(dist) + ",\"missLead\":" + r(miss) + ",\"closeRate\":"
							+ r(closeRate) + ",\"side\":\"" + side + "\",\"sid\":" + sid
							+ "},\"timestamp\":" + System.currentTimeMillis() + "}\n",
					java.nio.charset.StandardCharsets.UTF_8,
					java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
		} catch (Throwable ignoredLog) {
		}
		// #endregion
	}

	private static double r(double v) {
		return Math.round(v * 10.0) / 10.0;
	}

	public static boolean falling(NavalMineEntity mine) {
		return mine != null && mine.getPersistentData().getBoolean(TAG) && mine.tickCount < 20;
	}

	public static boolean expired(NavalMineEntity mine, ServerLevel level) {
		if (mine == null || level == null || !mine.getPersistentData().getBoolean(TAG)) {
			return false;
		}
		long until = mine.getPersistentData().getLong(EXPIRE);
		return until > 0L && level.getGameTime() >= until;
	}

	private static void evictOldest(ServerLevel level) {
		NavalMineEntity oldest = null;
		int live = 0;
		for (Entity e : level.getAllEntities()) {
			if (!(e instanceof NavalMineEntity mine) || mine.contact()) {
				continue;
			}
			if (!mine.getPersistentData().getBoolean(TAG)) {
				continue;
			}
			live++;
			if (oldest == null || mine.getPersistentData().getLong(EXPIRE) < oldest.getPersistentData().getLong(EXPIRE)) {
				oldest = mine;
			}
		}
		if (live >= MAX && oldest != null) {
			oldest.discard();
		}
	}
}
