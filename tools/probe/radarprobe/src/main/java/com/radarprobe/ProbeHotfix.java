package com.radarprobe;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;

/**
 * HF-1: runtime patch for WP-1 on an Early Warning build that does not have it (0.1.5.4 @ a9742c93 and later until
 * fix/blast-world-point is deployed). Early Warning's BlastWorldPoint converts a point through a ship's
 * shipyard->world transform whenever VsPhysics.shipAt names a ship; that lookup falls back to ships' WORLD boxes, so a
 * SAM air burst beside its target was "converted" to a point ~2.7e7 blocks away (probe 11-03: 5 of 30). Here: a point
 * outside the named ship's shipyard box (2 blocks slack) is a world point and is returned unchanged; everything else
 * (real storage points, no ship, no box) is left to the original method. Server thread only; switch: hotfixBlastPoint.
 */
public final class ProbeHotfix {
	public static volatile boolean blastPointOn = true;
	static final AtomicLong CAUGHT = new AtomicLong();
	static final AtomicLong CHECKED = new AtomicLong();
	private static volatile boolean resolved;
	private static volatile Method shipAt;
	private static volatile Method localBounds;
	private static volatile Method shipId;

	private ProbeHotfix() {}

	/** @return the point to use instead of the original result, or null to let Early Warning's method run. */
	public static Vec3 blastPoint(Level level, Vec3 local) {
		if (!blastPointOn || level == null || local == null || level.isClientSide()) return null;
		if (!Double.isFinite(local.x) || !Double.isFinite(local.y) || !Double.isFinite(local.z)) return null;
		if (!resolve()) return null;
		try {
			Object ship = shipAt.invoke(null, level, BlockPos.containing(local));
			if (ship == null) return null;
			CHECKED.incrementAndGet();
			Object box = localBounds.invoke(null, ship);
			if (!(box instanceof AABB yard) || yard.inflate(2.0).contains(local)) return null; // a real storage point
			long n = CAUGHT.incrementAndGet();
			Object id = shipId.invoke(null, ship);
			ProbeWriter.emit(Json.of("hotfix_blast_point").n("n", n).xyz("kept", local.x, local.y, local.z)
					.s("ship", String.valueOf(id)).xyz("yardMin", yard.minX, yard.minY, yard.minZ));
			return local;
		} catch (Throwable t) {
			RadarProbe.LOGGER.warn("[radarprobe] HF-1 blast point check failed, original used: {}", t.toString());
			return null;
		}
	}

	private static synchronized boolean resolve() {
		if (resolved) return shipAt != null;
		resolved = true;
		try {
			ClassLoader cl = ModList.get().getModContainerById("radaraddon").map(c -> c.getMod().getClass().getClassLoader()).orElse(null);
			if (cl == null) return false;
			Class<?> vs = Class.forName("com.yourname.radaraddon.vs2.VsPhysics", true, cl);
			shipAt = vs.getMethod("shipAt", Level.class, BlockPos.class);
			localBounds = vs.getMethod("localBounds", Object.class);
			shipId = vs.getMethod("shipId", Object.class);
			return true;
		} catch (Throwable t) {
			shipAt = null;
			RadarProbe.LOGGER.warn("[radarprobe] HF-1 off: Early Warning VsPhysics not found ({})", t.toString());
			return false;
		}
	}

	static String status() {
		return "hotfixBlastPoint=" + blastPointOn + " checked=" + CHECKED.get() + " caught=" + CAUGHT.get();
	}
}
