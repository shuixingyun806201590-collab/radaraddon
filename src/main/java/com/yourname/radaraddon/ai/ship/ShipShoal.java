package com.yourname.radaraddon.ai.ship;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Stop-gap shoal guard of the ship AI (SH-1) until the SH-NAV navigation (route planning, ShipNavGuard) is wired in: the heading the
 * tactics want is kept when the water ahead is deep enough (ShipDepth.DRAFT) along the hull's swept lane, else the nearest heading that is,
 * STEP at a time either way, at reduced speed; nothing clear: astern at BACK_SPEED. The lane: every SAMPLE m from the bow out to LOOK_S s of
 * the speed (at least LOOK_MIN), at the centre line and both beams (BEAM x radius). Unknown water (ShipDepth NaN) blocks within NEAR m of
 * the bow and is let pass further out (it is asked again as the generator cache fills). Top-level class.
 */
final class ShipShoal {
	static final double STEP = Math.toRadians(15), LOOK_MIN = 120, LOOK_S = 25, SAMPLE = 30, BEAM = 0.7, NEAR = 60, BACK_SPEED = -3;
	static final int TRIES = 11;

	private ShipShoal() {
	}

	/** {heading, speed, offset tried (rad), 1 = blocked dead ahead}: the safe version of what the tactics want. */
	static double[] filter(ServerLevel l, Vec3 pos, double radius, double heading, double speed) {
		double look = Math.max(LOOK_MIN, Math.abs(speed) * LOOK_S);
		if (clear(l, pos, radius, heading, look)) return new double[]{heading, speed, 0, 0};
		for (int k = 1; k <= TRIES; k++) {
			for (int s = 1; s >= -1; s -= 2) {
				double off = s * k * STEP, h = heading + off;
				if (clear(l, pos, radius, h, look)) return new double[]{h, speed * Math.max(0.4, Math.cos(off)), off, 0};
			}
		}
		return new double[]{heading, BACK_SPEED, 0, 1};
	}

	static boolean clear(ServerLevel l, Vec3 pos, double radius, double h, double look) {
		double fx = Math.sin(h), fz = Math.cos(h), sx = fz, sz = -fx;
		for (double d = radius * 0.5 + SAMPLE; d <= radius + look; d += SAMPLE) {
			for (int b = -1; b <= 1; b++) {
				double x = pos.x + fx * d + sx * b * BEAM * radius, z = pos.z + fz * d + sz * b * BEAM * radius;
				double depth = ShipDepth.depth(l, x, z);
				if (Double.isNaN(depth) ? d <= radius + NEAR : depth < ShipDepth.DRAFT) return false;
			}
		}
		return true;
	}
}
