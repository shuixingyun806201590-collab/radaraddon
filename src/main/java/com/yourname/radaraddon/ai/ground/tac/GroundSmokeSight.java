package com.yourname.radaraddon.ai.ground.tac;

/**
 * GV-11: a {@link GroundSight} that sees through terrain as {@code base} does and is blocked by the {@link GroundSmokeField} (the smoke test
 * is a few sphere checks, run before the expensive block ray). {@link #terrainOnly()} hands back {@code base}: cover from a threat
 * (break contact) is chosen on terrain, smoke only buys the time to get there. Top-level class; the game wraps {@code GroundTacSight}, the
 * bench its synthetic sight.
 */
public final class GroundSmokeSight implements GroundSight {
	public final GroundSight base;
	public final GroundSmokeField smoke;

	public GroundSmokeSight(GroundSight base, GroundSmokeField smoke) {
		this.base = base;
		this.smoke = smoke;
	}

	@Override
	public double ground(double x, double z) {
		return base.ground(x, z);
	}

	@Override
	public boolean rayClear(double ax, double ay, double az, double bx, double by, double bz) {
		if (smoke.blocks(ax, ay, az, bx, by, bz)) return false;
		return base.rayClear(ax, ay, az, bx, by, bz);
	}

	@Override
	public boolean screened(double ax, double ay, double az, double bx, double by, double bz) {
		return smoke.blocks(ax, ay, az, bx, by, bz);
	}

	@Override
	public GroundSight terrainOnly() {
		return base;
	}
}
