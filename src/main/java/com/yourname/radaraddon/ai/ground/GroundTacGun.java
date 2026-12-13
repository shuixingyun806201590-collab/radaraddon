package com.yourname.radaraddon.ai.ground;

import com.yourname.radaraddon.ai.ground.gun.GroundGunnery;
import com.yourname.radaraddon.ai.ground.tac.GroundGunPort;

/**
 * GV-4 游戏侧：战术层 → GV-3 火控（{@link GroundGunnery}）。建单位时调 {@code GroundGunRegistry.external(船号, true)}，注册表只 tick 不再自己瞄；
 * 火控本身仍由 {@code GroundGunRegistry} 在服务端 tick 末尾 tick。顶层类。
 */
public final class GroundTacGun implements GroundGunPort {
	public final GroundGunnery gunnery;
	/** GV-21 coax: the level this tick (GroundTacUnit.tick sets it), the tank's own hull (its rounds skip it), the MG's dispersion. */
	net.minecraft.server.level.ServerLevel level;
	final long shipId;
	private final java.util.Random rng;

	public GroundTacGun(GroundGunnery gunnery) {
		this(gunnery, 0L);
	}

	public GroundTacGun(GroundGunnery gunnery, long shipId) {
		this.gunnery = gunnery;
		this.shipId = shipId;
		this.rng = new java.util.Random(shipId * 0x9E3779B97F4A7C15L + 77L);
	}

	@Override
	public void aimAt(double[] worldPos, double[] velMps, double radius) {
		gunnery.aimAt(worldPos, velMps, radius);
	}

	@Override
	public void hold() {
		gunnery.hold();
	}

	@Override
	public boolean ready() {
		return gunnery.ready();
	}

	@Override
	public boolean fire() {
		return gunnery.fire();
	}

	@Override
	public int ammo() {
		// A valid navigation-only unit has an adapter but no local backend.
		return gunnery == null ? GroundTacNoGun.INSTANCE.ammo() : gunnery.ammo();
	}

	@Override
	public double aimError() {
		return gunnery.aimError();
	}

	@Override
	public String blockReason() {
		return gunnery == null ? GroundTacNoGun.INSTANCE.blockReason() : gunnery.blockReason();
	}

	@Override
	public boolean coax(double[] worldPos, double[] velMps, double radius, double sigmaDeg, float damage, double range) {
		// CREW-P3 (user 11-18 Q9): the coax is the gun's - quiet while a player gunner holds it
		if (com.yourname.radaraddon.ai.ground.gun.GroundGunHold.held(shipId, level == null ? Long.MIN_VALUE : level.getGameTime())) return false;
		return gunnery != null && GroundCoaxFire.fire(level, gunnery.muzzle(), worldPos, sigmaDeg, damage, range, shipId, rng);
	}

	@Override
	public void loadHe(boolean he) {
		if (gunnery != null) gunnery.loadHe(he);
	}

	@Override
	public double[] muzzleWorld() {
		return gunnery.muzzle();
	}

	@Override
	public boolean limited() {
		return gunnery.limited();
	}

	@Override
	public double heading() {
		return gunnery.gunHeading();
	}
}
