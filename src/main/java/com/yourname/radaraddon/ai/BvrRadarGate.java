package com.yourname.radaraddon.ai;

import com.yourname.radaraddon.radar.EchoSightRange;
import com.yourname.radaraddon.sensor.EchoRing;
import com.yourname.radaraddon.sensor.EchoRingCache;
import com.yourname.radaraddon.vs2.VS2ReflectionHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 用已烘焙的 X 波段回波圈决定最远发现距离和射击间隔。不进封存内核。
 */
public final class BvrRadarGate {

	public static final int X_BAND = 3;
	public static final double X_GHZ = 9.5;
	public static final double X_LAMBDA = 0.299792458 / X_GHZ;
	public static final double NO_RING_RANGE = 400.0;
	public static final double SCAN_RANGE = 2500.0;
	public static final int ROUNDS = 15;
	public static final int SLOW_TICKS = 45 * 20;
	public static final int FAST_TICKS = 15 * 20;

	private BvrRadarGate() {}

	public static BvrRadarShot of(@Nullable ServerLevel sl, @Nullable Vec3 from, long targetShipId) {
		if (sl == null || from == null || targetShipId == 0L) return BvrRadarShot.NONE;
		if (!VS2ReflectionHelper.isLiveMinecraftLevel(sl)) return BvrRadarShot.NONE;
		EchoRing ring = EchoRingCache.get(targetShipId);
		if (ring == null || !ring.complete || !ring.radar) return BvrRadarShot.NONE;
		float peak = 0f;
		int base = X_BAND * EchoRing.AZ;
		for (int i = 0; i < EchoRing.AZ; i++) {
			float s = ring.az[base + i];
			if (s > peak) peak = s;
		}
		int meters = EchoSightRange.meters(X_BAND, peak);
		double rMax = meters;
		if (rMax < 1.0) rMax = 48.0;
		float facing = facingSigma(sl, from, targetShipId);
		boolean weak = facing < 0f || peak <= 1.0e-6f || facing < peak * 0.5f;
		float quality = 0f;
		if (peak > 1.0e-6f && facing >= 0f) {
			quality = Mth.clamp(facing / peak, 0f, 1f);
		}
		return new BvrRadarShot(rMax, coolTicks(rMax, weak), true, weak, quality);
	}

	public static int coolTicks(double rMax, boolean weak) {
		double t = (rMax - 600.0) / (2300.0 - 600.0);
		if (t < 0.0) t = 0.0;
		if (t > 1.0) t = 1.0;
		double fast = 45.0 + (15.0 - 45.0) * t;
		double slow = 45.0 + (20.0 - 45.0) * t;
		double sec = weak ? slow : fast;
		if (sec < 15.0) sec = 15.0;
		if (sec > 45.0) sec = 45.0;
		return (int) Math.round(sec * 20.0);
	}

	private static float facingSigma(ServerLevel sl, Vec3 from, long targetShipId) {
		Object ship = VS2ReflectionHelper.getShipById(sl, targetShipId);
		Vec3 pos = ship == null ? null : VS2ReflectionHelper.getShipPos(ship);
		if (ship == null || pos == null) return -1f;
		float bowX = 0f;
		float bowZ = 1f;
		float upX = 0f;
		float upY = 1f;
		float upZ = 0f;
		Vec3 fwd = VS2ReflectionHelper.getShipForward(ship);
		Vec3 up = VS2ReflectionHelper.transformDirectionToWorld(ship, 0, 1, 0);
		if (fwd != null) {
			double h = Math.hypot(fwd.x, fwd.z);
			if (h > 1.0e-4) {
				bowX = (float) (fwd.x / h);
				bowZ = (float) (fwd.z / h);
			}
		}
		if (up != null && up.lengthSqr() > 1.0e-6) {
			double ul = up.length();
			upX = (float) (up.x / ul);
			upY = (float) (up.y / ul);
			upZ = (float) (up.z / ul);
		}
		return EchoRingCache.sigma(targetShipId, from.x, from.y, from.z, pos.x, pos.y, pos.z,
				bowX, bowZ, upX, upY, upZ, X_LAMBDA);
	}
}
